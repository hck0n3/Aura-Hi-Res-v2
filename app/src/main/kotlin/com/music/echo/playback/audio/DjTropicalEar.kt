package iad1tya.echo.music.playback.audio

import android.content.Context
import iad1tya.echo.music.sound.SoundFrontend
import iad1tya.echo.music.sound.SoundModels
import org.tensorflow.lite.Interpreter
import timber.log.Timber
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 2416: whether a song is tropical music, as a trained listener hears it: EfficientAT (row 1691), which the app already has, knows
 * «Salsa music» and «Music of Latin America» among the 527 sounds it was taught. It tells a salsa, a merengue or a bachata from everything
 * else, and not from each other. The same numbers as in Aura for PC (`crates/player/src/dj/tropical.rs`).
 *
 * Blocking, never on the main or the audio thread. Each end of a song is heard once and what was heard is kept with its facts (rule 7).
 */
internal object DjTropicalEar {
    private const val FRAMES = SoundModels.EAT_FRAMES
    private const val MELS = SoundFrontend.EfficientAt.N_MELS
    private const val FRAME_SECS = 0.01
    private const val WINDOW_SECS = 0.025

    /** How long it listens at a time, in seconds, and where in an end of a song. */
    private const val SECS = FRAMES * FRAME_SECS + WINDOW_SECS
    private val AT = doubleArrayOf(20.0, 45.0, 70.0)

    /** The sound the model was taught with, and how far apart its Fourier transform looks. */
    private const val TAUGHT_RATE = 32_000.0
    private const val BIN_HZ = TAUGHT_RATE / 1_024.0

    /** Where the model says them, among its 527. */
    private const val LATIN = 248
    private const val SALSA = 249
    private const val CLASSES = 527

    @Volatile
    private var works = true

    /** From 0, not at all, to 1, for the end of a song that starts [fromMs] into [sound]; -1 when it cannot be told. */
    fun listen(context: Context, sound: DjMono, fromMs: Double): Double {
        val starts = AT.map { ((fromMs / 1_000.0 + it) * sound.rate).toInt() }
        if (!works || sound.rate <= 0.0 || starts.last() + (SECS * sound.rate).toInt() + 1 > sound.size) return -1.0
        var model: Interpreter? = null
        return try {
            val map = context.assets.openFd(SoundModels.EFFICIENTAT_ASSET).use { fd ->
                FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
            }
            val ready = Interpreter(map, Interpreter.Options().setNumThreads(1)).also { model = it }
            ready.resizeInput(0, intArrayOf(1, MELS, FRAMES, 1))
            ready.allocateTensors()
            val input = ByteBuffer.allocateDirect(MELS * FRAMES * 4).order(ByteOrder.nativeOrder())
            val said = Array(1) { FloatArray(CLASSES) }
            val front = Front(sound.rate)
            var latin = 0.0
            var salsa = 0.0
            fun sure(logit: Float) = 1.0 / (1.0 + exp(-logit.toDouble())) / AT.size
            for (start in starts) {
                input.rewind()
                input.asFloatBuffer().put(front.mel(sound.samples, start))
                input.rewind()
                ready.runForMultipleInputsOutputs(arrayOf<Any>(input), mapOf<Int, Any>(1 to said))
                latin += sure(said[0][LATIN])
                salsa += sure(said[0][SALSA])
            }
            1.0 - (1.0 - latin) * (1.0 - salsa)
        } catch (t: Throwable) {
            // As [DjTrainedEar.listen]: without it nobody knows, and the rest decides.
            if (t is VirtualMachineError && t !is OutOfMemoryError) throw t
            if (t !is OutOfMemoryError) works = false
            Timber.tag("DjTropicalEar").w("cannot listen: %s", t.javaClass.simpleName)
            -1.0
        } finally {
            runCatching { model?.close() }
        }
    }

    /** What the model is given of a sound at [rate] Hz: how strong each of its bands is every 10 ms. */
    internal class Front(private val rate: Double) {
        private val bins = min((rate / 2.0 / BIN_HZ).toInt(), 512) + 1
        private val long = (WINDOW_SECS * rate).roundToInt()

        /** Of every bin, the wave it looks for within the window. */
        private val waves = Array(bins) { bin ->
            FloatArray(2 * long) { n ->
                val i = n / 2
                val edge = 0.5 - 0.5 * cos(2.0 * PI * i / (long - 1))
                val turn = 2.0 * PI * bin * BIN_HZ * i / rate
                (edge * if (n % 2 == 0) cos(turn) else sin(turn)).toFloat()
            }
        }

        /** Of every bin, how much louder the model hears it: the highs are lifted, as where it was taught. */
        private val gain = DoubleArray(bins) { bin ->
            (1.0 + 0.97 * 0.97 - 2.0 * 0.97 * cos(2.0 * PI * bin * BIN_HZ / TAUGHT_RATE)) * (TAUGHT_RATE / rate) * (TAUGHT_RATE / rate)
        }

        private val bank = SoundFrontend.EfficientAt.melBank()
        private val spans = Array(MELS) { band -> (0 until bins).filter { bank[band][it] > 0.0 }.toIntArray() }

        /** Band after band, each with all of its frames, from sample [start] on. */
        fun mel(samples: ShortArray, start: Int): FloatArray {
            val out = FloatArray(MELS * FRAMES)
            val power = DoubleArray(bins)
            val sound = FloatArray(long)
            for (frame in 0 until FRAMES) {
                val from = start + (frame * FRAME_SECS * rate).roundToInt()
                for (i in 0 until long) sound[i] = samples[from + i] / 32_768f
                for (bin in 0 until bins) {
                    val wave = waves[bin]
                    var re = 0f
                    var im = 0f
                    for (i in 0 until long) {
                        re += sound[i] * wave[2 * i]
                        im += sound[i] * wave[2 * i + 1]
                    }
                    power[bin] = (re * re + im * im) * gain[bin]
                }
                for (band in 0 until MELS) {
                    var sum = 0.0
                    for (bin in spans[band]) sum += power[bin] * bank[band][bin]
                    out[band * FRAMES + frame] = ((ln(sum + 1e-5) + 4.5) / 5.0).toFloat()
                }
            }
            return out
        }
    }
}

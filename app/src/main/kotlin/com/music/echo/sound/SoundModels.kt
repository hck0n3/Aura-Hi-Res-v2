package iad1tya.echo.music.sound

import android.content.Context
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import org.tensorflow.lite.Interpreter

/**
 * Row 1691 («Similitud por sonido»): the two audio models on LiteRT's classic interpreter (CPU, XNNPACK, [THREADS] threads), memory-
 * mapped from the APK (`assets/models/`, stored uncompressed: `noCompress += "tflite"`). Opened by [SoundAnalysisWorker] for one
 * run and closed after it; never on the main thread.
 *
 * - `musicnn.tflite` (ISC, MTG-UPF): input `[1, 187, 96]` log-mel, outputs 0 = `tags` `[1, 50]` (sigmoid), 1 = `embedding` `[1, 200]`.
 * - `efficientat.tflite` (mn05_as, MIT, Florian Schmid): input `[1, 128, T, 1]` (dynamic T, resized to [EAT_FRAMES] once), output
 *   0 = embedding `[1, 480]` (output 1, the 527 AudioSet logits, is not read).
 *
 * [open] returns null where the runtime cannot load (LiteRT ships no 32-bit x86 library: that flavour simply never analyses).
 */
class SoundModels private constructor(private val musicnn: Interpreter, private val eat: Interpreter) : Closeable {

    private val musicnnIn: ByteBuffer = direct(SoundFrontend.Musicnn.PATCH_FRAMES * SoundFrontend.Musicnn.N_MELS)
    private val eatIn: ByteBuffer = direct(SoundFrontend.EfficientAt.N_MELS * EAT_FRAMES)

    init {
        eat.resizeInput(0, intArrayOf(1, SoundFrontend.EfficientAt.N_MELS, EAT_FRAMES, 1))
        eat.allocateTensors()
    }

    class MusicnnOut(val tags: FloatArray, val embedding: FloatArray)

    /** One 3-s patch ([SoundFrontend.Musicnn.patch]). */
    fun musicnn(patch: FloatArray): MusicnnOut {
        fill(musicnnIn, patch)
        val tags = Array(1) { FloatArray(50) }
        val emb = Array(1) { FloatArray(SoundVectors.MUSICNN_DIM) }
        musicnn.runForMultipleInputsOutputs(arrayOf<Any>(musicnnIn), mapOf<Int, Any>(0 to tags, 1 to emb))
        return MusicnnOut(tags[0], emb[0])
    }

    /** One 10-s window's mel ([SoundFrontend.EfficientAt.mel], exactly [EAT_FRAMES] frames). */
    fun efficientAt(mel: FloatArray): FloatArray {
        require(mel.size == SoundFrontend.EfficientAt.N_MELS * EAT_FRAMES)
        fill(eatIn, mel)
        val emb = Array(1) { FloatArray(SoundVectors.EFFICIENTAT_DIM) }
        eat.runForMultipleInputsOutputs(arrayOf<Any>(eatIn), mapOf<Int, Any>(0 to emb))
        return emb[0]
    }

    override fun close() {
        runCatching { musicnn.close() }
        runCatching { eat.close() }
    }

    companion object {
        /** Small on purpose (rule 7): the phone is charging, but it may be in a pocket or under a pillow. */
        const val THREADS = 2

        /** 10 s at 32 kHz with hop 320: the length EfficientAT was trained on. */
        const val EAT_FRAMES = 1000

        const val MUSICNN_ASSET = "models/musicnn.tflite"
        const val EFFICIENTAT_ASSET = "models/efficientat.tflite"

        private fun direct(floats: Int): ByteBuffer = ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder())

        private fun fill(buf: ByteBuffer, data: FloatArray) {
            buf.rewind()
            buf.asFloatBuffer().put(data)
            buf.rewind()
        }

        private fun map(context: Context, asset: String): MappedByteBuffer =
            context.assets.openFd(asset).use { fd ->
                FileInputStream(fd.fileDescriptor).use { input ->
                    input.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }

        /** Both models, or null when the runtime or a model cannot be loaded (logged by the caller as a reason only). */
        fun open(context: Context): SoundModels? {
            var a: Interpreter? = null
            var b: Interpreter? = null
            return try {
                val options = { Interpreter.Options().setNumThreads(THREADS) }
                a = Interpreter(map(context, MUSICNN_ASSET), options())
                b = Interpreter(map(context, EFFICIENTAT_ASSET), options())
                SoundModels(a, b)
            } catch (t: Throwable) {
                // UnsatisfiedLinkError (no library for this ABI) included: the analysis just does not run on this phone.
                // Fresh review: both, also when the second model's resize in `init` is what failed.
                runCatching { a?.close() }
                runCatching { b?.close() }
                if (t is VirtualMachineError && t !is OutOfMemoryError) throw t
                null
            }
        }
    }
}

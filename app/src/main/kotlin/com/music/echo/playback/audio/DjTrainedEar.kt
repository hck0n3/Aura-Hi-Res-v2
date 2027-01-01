package iad1tya.echo.music.playback.audio

import android.content.Context
import org.tensorflow.lite.Interpreter
import timber.log.Timber
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2401 (owner 2027-01-01: «Aura no sincroniza bien los ritmos»): the beats of a song and the first of every bar, as a trained
 * listener hears them: the small model of «Beat This!» (Foscarin, Schlüter and Widmer, ISMIR 2024; code and weights MIT, see
 * THIRD-PARTY-NOTICES.md), `assets/models/beat_this.tflite`, on the LiteRT the app already has. What [DjBeatAnalysis] finds in the
 * levels of a song is its stand-in, where the model cannot run. The same numbers as in Aura for PC (`crates/player/src/dj/ear.rs`).
 *
 * Blocking, never on the main or the audio thread. A song is heard once and what was heard is kept with its facts (rule 7).
 */
object DjTrainedEar {
    private const val ASSET = "models/beat_this.tflite"

    /** What the model takes: this many frames, 20 ms apart, of this many bands each. */
    private const val FRAMES = 750
    private const val MELS = 128
    private const val FRAME_MS = 20.0

    /** Of a sound at 11 kHz, half of what the model was taught with: the window is as long in time, and there is nothing in the bands above. */
    private const val RATE = 11_025.0
    private const val WINDOW = 512
    private const val HOP = RATE * FRAME_MS / 1_000.0

    /** False once it is known that the model cannot run on this phone: then nothing waits for it. */
    @Volatile
    var works = true
        private set

    /**
     * Listens to the first [size] of [samples]. [soon]: somebody waits for it, so with more than one thread. Null when it cannot be done here.
     */
    fun listen(context: Context, samples: ShortArray, size: Int, rate: Double, soon: Boolean): Heard? {
        if (!works) return null
        val mel = mel(samples, size, rate)
        if (mel.isEmpty()) return null
        var model: Interpreter? = null
        return try {
            val threads = if (soon) Runtime.getRuntime().availableProcessors().coerceIn(1, 4) else 1
            val map = context.assets.openFd(ASSET).use { fd ->
                FileInputStream(fd.fileDescriptor).use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
            }
            val ready = Interpreter(map, Interpreter.Options().setNumThreads(threads)).also { model = it }
            val input = ByteBuffer.allocateDirect(FRAMES * MELS * 4).order(ByteOrder.nativeOrder())
            val output = Array(1) { Array(FRAMES) { FloatArray(2) } }
            heard(mel) { part ->
                input.rewind()
                input.asFloatBuffer().put(part)
                input.rewind()
                ready.run(input, output)
                output[0]
            }
        } catch (t: Throwable) {
            // UnsatisfiedLinkError (no library for this ABI) included: the beat is then told from the levels, as before.
            if (t is VirtualMachineError && t !is OutOfMemoryError) throw t
            if (t !is OutOfMemoryError) works = false
            Timber.tag("DjTrainedEar").w("cannot listen: %s", t.javaClass.simpleName)
            null
        } finally {
            runCatching { model?.close() }
        }
    }

    /** [run]: what the model says of [FRAMES] frames, for each of them the beat and the first of a bar. */
    internal fun heard(mel: FloatArray, run: (FloatArray) -> Array<FloatArray>): Heard {
        // The last moment, when a whole number of parts ends just before it, is not worth one more.
        val whole = mel.size / MELS
        val frames = if (whole % FRAMES < 5) max(whole / FRAMES * FRAMES, min(whole, FRAMES)) else whole
        val beats = DoubleArray(frames)
        val ones = DoubleArray(frames)
        val part = FloatArray(FRAMES * MELS)
        var said = 0
        while (said < frames) {
            // The last part looks back as far as it has to, to be whole.
            val from = min(said, max(0, frames - FRAMES))
            // What is missing of a short one goes on as in a mirror: silence would throw it off.
            val there = min(frames - from, FRAMES)
            for (i in 0 until FRAMES) {
                val n = i % (2 * there)
                val frame = from + if (n < there) n else 2 * there - 1 - n
                mel.copyInto(part, i * MELS, frame * MELS, (frame + 1) * MELS)
            }
            val out = run(part)
            for (i in said - from until there) {
                beats[from + i] = out[i][0].toDouble()
                ones[from + i] = out[i][1].toDouble()
            }
            said = from + there
        }
        return Heard(peaks(beats), ones)
    }

    /** Where a beat stands out in what the model says, between its frames. */
    private fun peaks(said: DoubleArray): DoubleArray {
        val around = 3
        val found = ArrayList<Double>()
        for (i in 1 until said.size - 1) {
            val at = said[i]
            if (at <= 0.0 || at <= said[i - 1] || (max(0, i - around)..min(said.size - 1, i + around)).any { said[it] > at }) continue
            val bend = said[i - 1] - 2.0 * at + said[i + 1]
            val off = if (bend < 0.0) 0.5 * (said[i - 1] - said[i + 1]) / bend else 0.0
            found += (i + off) * FRAME_MS
        }
        return found.toDoubleArray()
    }

    /**
     * Where the [beats] fall, in ms of a stretch, and how much each moment of it, [FRAME_MS] long from [onesFromMs] on, is like the
     * first of a bar ([ones]): above 0 when more so than not.
     */
    class Heard(private val beats: DoubleArray, private val ones: DoubleArray, private val onesFromMs: Double = 0.0) {
        /** What was heard from [fromMs] to [toMs], counted from there. */
        fun part(fromMs: Double, toMs: Double): Heard {
            fun frame(ms: Double) = ceil((ms - onesFromMs) / FRAME_MS).coerceIn(0.0, ones.size.toDouble()).toInt()
            val from = frame(fromMs)
            val inside = beats.filter { it >= fromMs && it < toMs }.map { it - fromMs }.toDoubleArray()
            return Heard(inside, ones.copyOfRange(from, max(from, frame(toMs))), onesFromMs + from * FRAME_MS - fromMs)
        }

        /**
         * The beat of the first of [spans], in hops, that keeps one; else that of all of the stretch, with how it moves. [hops] and
         * [hopMs]: of the levels that go with it.
         */
        fun pulse(spans: List<IntRange>, hops: Int, hopMs: Double): DjBeatAnalysis.Pulse? {
            for (span in spans) {
                val from = span.first * hopMs
                val to = (span.last + 1) * hopMs
                val (beat, first) = Run.of(beats, from, to)?.steady() ?: continue
                val (at, bar) = one(first, beat, from, to) { it }
                return DjBeatAnalysis.Pulse(DjBeatAnalysis.Beat(bpm(beat), at, bar, CLEAR), null)
            }
            val every = Run.of(beats, 0.0, Double.MAX_VALUE)?.every() ?: return null
            val bend = DjBend.of(DoubleArray(every.size) { every[it] / hopMs }, hops, hopMs) ?: return null
            // Of the stretch made even.
            val (at, bar) = one(bend.firstMs, bend.beatMs, 0.0, hops * hopMs, bend::real)
            return DjBeatAnalysis.Pulse(DjBeatAnalysis.Beat(bpm(bend.beatMs), at, bar, CLEAR), bend)
        }

        /**
         * Row 2402: the first beat of a stretch, and whether it is known to be the first of a bar: of every four beats from [from] to
         * [to], one is more like it than the other three on the whole, in a song that counts to four. [real]: where in the stretch a
         * moment of the even beat is.
         */
        private fun one(firstMs: Double, beat: Double, from: Double, to: Double, real: (Double) -> Double): Pair<Double, Boolean> {
            val first = firstMs.mod(beat)
            val end = min(to, onesFromMs + ones.size * FRAME_MS) + beat
            val like = ArrayList<Pair<Int, Double>>()
            var n = 0
            while (first + n * beat <= end) {
                val even = first + n * beat
                val frame = ((real(even) - onesFromMs) / FRAME_MS).roundToInt()
                // The model is off by a frame or two.
                val near = max(0, frame - 2)..min(ones.size - 1, frame + 2)
                if (even in from..to && frame >= 0 && !near.isEmpty()) like += n to near.maxOf { ones[it] }.coerceIn(-MOST, MOST)
                n++
            }
            if (like.size < 12) return first to false
            // For every [count] beats, how much like it each is on the whole.
            fun each(count: Int) = List(count) { of -> like.filter { it.first % count == of }.map { it.second }.average() }
            val four = each(4)
            val three = each(3)
            val sorted = four.sortedDescending()
            val sure = sorted[0] - sorted[1] > CLEARLY && sorted[0] - four.average() > three.max() - three.average()
            return if (sure) first + four.indexOf(sorted[0]) * beat to true else first to false
        }

        /** The tempo of a beat this long. A very slow one is counted at twice its beat, as the levels of a song are: the first of its bars still is one. */
        private fun bpm(beatMs: Double): Double = (60_000.0 / beatMs).let { if (it < DjBeatAnalysis.MIN_BPM) 2.0 * it else it }

        private companion object {
            /** As [DjBeatAnalysis.Beat.confidence]: one of these is never doubted. */
            const val CLEAR = 10.0

            /** How much more like the first of a bar one of every four beats is than the next. */
            const val CLEARLY = 0.6

            /** No single beat says more than this. */
            const val MOST = 6.0
        }
    }

    /** Beats in a row ([ms]), each with how many of them it is after the first ([n]): some may have been missed. */
    private class Run(private val n: LongArray, private val ms: DoubleArray) {

        /** How long a beat is and where the first falls, of a song that does not move. */
        fun steady(): Pair<Double, Double>? {
            var at = n.indices.toList()
            var line = through(at)
            fun off(i: Int) = abs(ms[i] - line.second - n[i] * line.first)
            fun spread() = sqrt(at.sumOf { off(it) * off(it) } / at.size)
            repeat(2) {
                val most = max(2.5 * spread(), 30.0)
                at = at.filter { off(it) < most }
                if (at.size < 8) return null
                line = through(at)
            }
            return line.takeIf { spread() < MOST_OFF_MS && at.size >= 0.9 * n.size }
        }

        /** How long a beat is and where the one counted 0 falls, from some of them. */
        private fun through(at: List<Int>): Pair<Double, Double> {
            val middle = at.sumOf { n[it].toDouble() } / at.size
            val mean = at.sumOf { ms[it] } / at.size
            var rise = 0.0
            var run = 0.0
            for (i in at) {
                rise += (n[i] - middle) * (ms[i] - mean)
                run += (n[i] - middle) * (n[i] - middle)
            }
            return rise / run to mean - rise / run * middle
        }

        /** Every beat, the missed ones where those around them say. */
        fun every(): DoubleArray {
            val all = ArrayList<Double>()
            all += ms[0]
            for (i in 1 until n.size) {
                val count = n[i] - n[i - 1]
                for (k in 1..count) all += ms[i - 1] + (ms[i] - ms[i - 1]) * k / count
            }
            return all.toDoubleArray()
        }

        companion object {
            /** Off its place by this much on the whole, a beat was played by hand. */
            private const val MOST_OFF_MS = 22.0

            fun of(all: DoubleArray, from: Double, to: Double): Run? {
                val beats = all.filter { it in from..to }
                if (beats.size < 10) return null
                // How far most of the ones next to each other are apart.
                val gaps = beats.zipWithNext { a, b -> b - a }
                fun like(g: Double) = gaps.filter { abs(it / g - 1.0) < 0.08 }
                val most = gaps.asReversed().maxBy { like(it).size }
                val usual = like(most).sorted().let { it[it.size / 2] }
                if (usual < 250.0 || usual >= 1_600.0) return null
                // From the middle out, each where the ones before it say, for a song that moves.
                val middle = beats.size / 2
                val at = ArrayList<Pair<Long, Double>>()
                at += 0L to beats[middle]
                for (rest in listOf(beats.subList(middle + 1, beats.size), beats.subList(0, middle).asReversed())) {
                    var beat = usual
                    var last = 0L to beats[middle]
                    for (b in rest) {
                        val n = (b - last.second) / beat
                        val whole = n.roundToLong()
                        if (whole != 0L && abs(n - whole) < 0.18 + 0.02 * abs(whole)) {
                            beat += 0.1 * ((b - last.second) / whole - beat)
                            last = last.first + whole to b
                            at += last
                        }
                    }
                }
                at.sortBy { it.first }
                val first = at.first().first
                // Some may have been missed, but most of those there were kept the time of the others.
                if (at.size < 0.5 * (at.last().first - first) || at.size < 0.6 * beats.size) return null
                return Run(LongArray(at.size) { at[it].first - first }, DoubleArray(at.size) { at[it].second })
            }
        }
    }

    /** How strong each of the bands the model knows is, every 20 ms. */
    internal fun mel(samples: ShortArray, size: Int, rate: Double): FloatArray {
        // Torch: a window of 1024 at 22050 Hz, as long as this one, divided by the root of its length.
        val scale = 2.0 / 32.0
        val step = rate / RATE
        val long = (size / step).toInt()
        if (long < WINDOW) return FloatArray(0)
        // As if the sound went on backwards at both ends.
        fun sample(at: Int): Double {
            val last = long - 1
            val n = (if (at < 0) -at else if (at > last) 2 * last - at else at).coerceIn(0, last)
            val x = n * step
            val i = min(x.toInt(), size - 1)
            val a = samples[i].toDouble()
            return (a + (samples[min(i + 1, size - 1)] - a) * (x - i)) / 32_768.0
        }
        val window = DoubleArray(WINDOW) { 0.5 - 0.5 * cos(2.0 * PI * it / WINDOW) }
        val bands = bands()
        val frames = (long / HOP).toInt() + 1
        val out = FloatArray(frames * MELS)
        val re = DoubleArray(WINDOW)
        val im = DoubleArray(WINDOW)
        val strong = DoubleArray(WINDOW / 2 + 1)
        for (frame in 0 until frames) {
            val middle = floor(frame * HOP + 0.5).toInt()
            for (i in 0 until WINDOW) {
                re[i] = window[i] * sample(middle - WINDOW / 2 + i)
                im[i] = 0.0
            }
            fourier(re, im)
            for (bin in strong.indices) strong[bin] = sqrt(re[bin] * re[bin] + im[bin] * im[bin]) * scale
            for (band in 0 until MELS) {
                val parts = bands[band]
                var sum = 0.0
                for (i in parts.second.indices) sum += parts.second[i] * strong[parts.first + i]
                out[frame * MELS + band] = ln1p(1_000.0 * sum).toFloat()
            }
        }
        return out
    }

    /** Slaney's bands from 30 to 11000 Hz, as torch makes them: triangles, not evened out. For each, its first bin and how much of each is in it. */
    private fun bands(): Array<Pair<Int, DoubleArray>> {
        val perMel = 200.0 / 3.0
        val step = ln(6.4) / 27.0
        fun toMel(hz: Double) = if (hz < 1_000.0) hz / perMel else 15.0 + ln(hz / 1_000.0) / step
        fun toHz(mel: Double) = if (mel < 15.0) mel * perMel else 1_000.0 * exp((mel - 15.0) * step)
        val low = toMel(30.0)
        val high = toMel(11_000.0)
        fun edge(n: Int) = toHz(low + (high - low) * n / (MELS + 1))
        return Array(MELS) { m ->
            val from = edge(m)
            val top = edge(m + 1)
            val to = edge(m + 2)
            fun part(bin: Int): Double {
                val hz = bin * RATE / WINDOW
                return min((hz - from) / (top - from), (to - hz) / (to - top))
            }
            val inside = (0..WINDOW / 2).filter { part(it) > 0.0 }
            (inside.firstOrNull() ?: 0) to DoubleArray(inside.size) { part(inside[it]) }
        }
    }

    /** A Fourier transform in place, of a length that is a power of two. */
    private fun fourier(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var len = 2
        while (len <= n) {
            for (k in 0 until len / 2) {
                val angle = -2.0 * PI * k / len
                val c = cos(angle)
                val s = sin(angle)
                for (i in k until n step len) {
                    val o = i + len / 2
                    val x = re[o] * c - im[o] * s
                    val y = re[o] * s + im[o] * c
                    re[o] = re[i] - x
                    im[o] = im[i] - y
                    re[i] += x
                    im[i] += y
                }
            }
            len = len shl 1
        }
    }
}

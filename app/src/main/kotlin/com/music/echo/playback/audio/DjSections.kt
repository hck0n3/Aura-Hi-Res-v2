package iad1tya.echo.music.playback.audio

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Row 2370 («DJ Pro»): where a song changes: the strong part a new one is brought in on, and the end of the phrase the old one
 * leaves at. Row 2391: first its beats are counted as a listener does, from the one of every bar. From the level, the bass and the
 * highs of every hop ([DjAudioProbe]) and the notes of every beat ([DjMono]). The same numbers as in Aura for PC
 * (`crates/player/src/dj/sections.rs`).
 */
object DjSections {
    private const val BEATS = 4

    /** A phrase, in bars. */
    private const val PHRASE = 4

    /** Faster than this, a song is counted at half its beat. */
    const val FASTEST = 140.0

    /**
     * Row 2419: how long after its rhythm has begun a new song takes off at the soonest, in seconds: it is let in about half a mix
     * before, and its drums play by then. And how much later than that it still may.
     */
    internal const val TAKEOFF_AFTER = 14.0
    private const val TAKEOFF_ROOM = 16.0

    /** Row 2419: how much quieter than most of the time each band may be once the rhythm of a song has begun. */
    private const val BEGUN_DB = 5.0

    /** How much quieter than the song is most of the time its music may be, to still be whole. */
    private const val WHOLE_DB = 6.0

    /** A song without a beat is looked at in steps this long. */
    private const val STEP_MS = 500.0

    /** Seconds of each end that are measured, and in which parts of them a beat is looked for: a song may only keep it for a while. */
    const val SECS = 90
    private val ENTER_SPANS = listOf(15 to 90, 30 to 75, 45 to 85, 20 to 60)
    private val EXIT_SPANS = listOf(0 to 90, 30 to 90, 45 to 85, 30 to 70)

    /** The levels of the three bands (dBFS), hop by hop, all as long. [mono]: the same stretch as sound, which starts [monoMs] before them. [heard]: its beats (row 2401). */
    class Bands(val all: FloatArray, val bass: FloatArray, val high: FloatArray, val hopMs: Double, val mono: DjMono? = null, val monoMs: Double = 0.0, val heard: DjTrainedEar.Heard? = null) {
        internal val list = listOf(all, bass, high)

        /** Row 2393: these are the levels of a stretch made even; the sound is as it was played. */
        internal var bend: DjBend? = null

        /** Its beat, at the tempo of all of it and counted from the first of a bar, or null. */
        internal var beat: DjBeatAnalysis.Beat? = null

        /** Without the sound. */
        fun levels() = Bands(all, bass, high, hopMs).also { it.beat = beat }

        internal fun real(ms: Double) = bend?.real(ms) ?: ms

        /** The tempo of a mix around [ms]. */
        internal fun bpmAt(bpm: Double, ms: Double) = bend?.bpm(bpm, ms - DjBeatAnalysis.HALF_MIX_MS, ms + DjBeatAnalysis.HALF_MIX_MS) ?: bpm
    }

    /** [ms]: where the strong part begins. [bpm]: 0 = no steady beat. [figure] (row 2416): what its drums draw from there on ([DjRhythm]), "" = unknown. */
    class Takeoff(val ms: Double, val bpm: Double, val bent: Boolean = false, val figure: String = "")

    /** [solidMs]: until where the music is whole. [phraseMs]: where its last phrase ends, with a beat of [bpm] (0 = none). [figure]: of its drums before it. */
    class Exit(val solidMs: Double, val bpm: Double, val phraseMs: Double, val figure: String = "")

    /**
     * An end of a song with its beat found and counted from the first of a bar ([Bands.beat]). Row 2393: one played by hand is looked at
     * as if its beat had never moved.
     */
    fun entering(b: Bands): Bands = counted(b, ENTER_SPANS)

    fun leaving(b: Bands): Bands = counted(b, EXIT_SPANS)

    private fun counted(b: Bands, spans: List<Pair<Int, Int>>): Bands {
        fun hop(secs: Int) = (secs * 1_000.0 / b.hopMs).toInt()
        val pulse = DjBeatAnalysis.pulse(b.all, b.bass, b.high, b.hopMs, spans.map { (from, to) -> hop(from) until hop(to) }, b.heard) ?: return b
        val bend = pulse.bend
        val even = if (bend == null) b else Bands(bend.even(b.all), bend.even(b.bass), bend.even(b.high), b.hopMs, b.mono, b.monoMs).also { it.bend = bend }
        even.beat = count(even, pulse.beat)
        return even
    }

    /** The beats counted from the first of a bar, at a speed between 70 and 140 of them a minute. */
    internal fun count(b: Bands, beat: DjBeatAnalysis.Beat): DjBeatAnalysis.Beat {
        if (beat.bar && beat.bpm <= FASTEST) return beat // row 2401
        var step = 60_000.0 / beat.bpm
        if (beat.bar) {
            // Two of its bars make one: which of the two comes first is all there is to tell.
            val (one, _) = one(b, 2.0 * step, beat.firstBeatMs)
            return DjBeatAnalysis.Beat(beat.bpm / 2.0, beat.firstBeatMs + one / 2 * 2 * 2.0 * step, true, beat.confidence)
        }
        val first = beat.firstBeatMs.mod(step)
        val firsts = mutableListOf(first)
        if (beat.bpm > FASTEST) {
            // Counted at half its beat, from either of the first two.
            firsts += first + step
            step *= 2.0
        }
        val (at, _) = firsts.map { f -> one(b, step, f).let { (one, score) -> f + one * step to score } }.maxBy { it.second }
        return DjBeatAnalysis.Beat(60_000.0 / step, at, true, beat.confidence)
    }

    /**
     * Which of the first four beats is the first of a bar. The bass falls on it, the snare or the clap on the second and the fourth
     * (or on the third, in a song that is felt at half its beat) and the chords change on it. With how clearly it stands out.
     */
    private fun one(b: Bands, step: Double, first: Double): Pair<Int, Double> {
        val count = max(0.0, (b.all.size * b.hopMs - first) / step - 1.0).toInt()
        if (count < 8 * BEATS) return 0 to 0.0
        fun at(k: Int) = first + k * step
        fun hop(ms: Double) = max(0.0, (ms / b.hopMs)).roundToInt().coerceAtMost(b.all.size)
        fun hit(levels: FloatArray, ms: Double): Double {
            var top = -100.0
            for (i in hop(ms - 30.0) until hop(ms + 80.0)) top = max(top, levels[i].toDouble())
            return top
        }
        val levels = DoubleArray(count) { meanDb(b.all, hop(at(it)), hop(at(it + 1))) }
        val body = common(levels)
        // Where the drums play: a quiet part has no beat to be told by.
        val full = BooleanArray(count) { k ->
            val near = max(0, k - BEATS)..min(count - 1, k + BEATS)
            near.count { levels[it] > body - WHOLE_DB } * 5 > (near.last - near.first + 1) * 3
        }
        if (full.count { it } < 8 * BEATS) full.fill(true)
        fun each(everywhere: Boolean = false, value: (Int) -> Double?) = DoubleArray(BEATS) { beat ->
            var sum = 0.0
            var n = 0
            for (k in beat until count step BEATS) if (everywhere || full[k]) value(k)?.let { sum += it; n++ }
            sum / max(1, n)
        }
        val bass = each(everywhere = true) { hit(b.bass, at(it)) }
        // The bass that comes in on the beat, and not the one that was already there.
        val added = each {
            val from = hop(at(it) - 100.0)
            val to = hop(at(it) - 30.0)
            var before = 0.0
            for (i in from until to) before += b.bass[i]
            max(0.0, 10.0.pow(hit(b.bass, at(it)) / 10.0) - 10.0.pow(before / max(1, to - from) / 10.0))
        }.map { 10.0 * log10(it + 1e-9) }
        val snare = each { hit(b.high, at(it)) }
        val chord = b.mono?.let { mono ->
            val notes = Array(count) { mono.notes(b.real(at(it)) + b.monoMs) }
            each { if (it in 2 until count - 1) 1.0 - likeness(notes[it - 2], notes[it - 1], notes[it], notes[it + 1]) else null }
        } ?: DoubleArray(BEATS) { 1.0 }
        val most = added.max()
        fun score(beat: Int): Double {
            fun after(n: Int) = snare[(beat + n) % BEATS]
            val back = (after(1) + after(3) - after(0) - after(2)) / 2.0
            val half = after(2) - maxOf(after(0), after(1), after(3))
            return 0.5 * (bass[beat] - bass.average()) + 0.5 * max(-8.0, added[beat] - most) + max(back, half).coerceIn(0.0, 4.0) +
                (6.0 * (chord[beat] / max(1e-6, chord.average()) - 1.0)).coerceIn(-3.0, 3.0)
        }
        return (0 until BEATS).map { it to score(it) }.maxBy { it.second }
    }

    /** How alike the notes of two beats and of the two after them are. */
    private fun likeness(a: DoubleArray, b: DoubleArray, c: DoubleArray, d: DoubleArray): Double {
        var both = 0.0
        var before = 0.0
        var after = 0.0
        for (i in a.indices) {
            val x = a[i] + b[i]
            val y = c[i] + d[i]
            both += x * y
            before += x * x
            after += y * y
        }
        return both / (sqrt(before * after) + 1e-9)
    }

    /**
     * Which end of a song, the start or the end, only keeps the tempo of the other: one without a clear beat ([bpmA], [bpmZ]: 0), or
     * the less clear of two that cannot both be right. [head] and [tail]: null = not at hand.
     */
    fun agree(head: Bands?, bpmA: Double, tail: Bands?, bpmZ: Double): Pair<Boolean, Boolean> {
        fun strength(b: Bands?, bpm: Double) = b?.let { DjBeatAnalysis.strength(it.all, it.bass, it.high, it.hopMs, bpm) } ?: 0.0
        fun keeps(b: Bands?, bpm: Double) = strength(b, bpm) >= DjBeatAnalysis.KEEPS_LEAST
        // Row 2393: that of all of an end, and not only of where it is mixed.
        val a = if (bpmA > 0.0) head?.beat?.bpm ?: bpmA else bpmA
        val z = if (bpmZ > 0.0) tail?.beat?.bpm ?: bpmZ else bpmZ
        if (a > 0.0 && z > 0.0) {
            if (head == null || tail == null || !DjBeatAnalysis.clash(a, z)) return false to false
            return if (strength(head, a) >= strength(tail, z)) false to keeps(tail, a) else keeps(head, z) to false
        }
        return (a <= 0.0 && z > 0.0 && keeps(head, z)) to (z <= 0.0 && a > 0.0 && keeps(tail, a))
    }

    /** [b] as [entering] gives it. */
    fun takeoff(b: Bands, beat: DjBeatAnalysis.Beat? = b.beat): Takeoff? {
        val steps = Steps(b, beat)
        val phrase = steps.phrase(start = true)
        val body = steps.body
        // Row 2419: counted from where the rhythm of this song begins, and not from the same second in all of them.
        val begun = (0..(steps.size - steps.around)).firstOrNull { steps.strong(it) }?.let { steps.ms(it) } ?: 0.0
        val starts = (steps.around..(steps.size - steps.around)).filter { !steps.bars || it % PHRASE == phrase }
        fun late(s: Int) = steps.ms(s) >= begun + TAKEOFF_AFTER * 1_000.0
        // The last one, when it begins too near the end of what was measured.
        val first = starts.firstOrNull { late(it) && steps.strong(it) } ?: starts.firstOrNull { late(it) } ?: starts.lastOrNull() ?: return null
        var best = -1
        var top = Double.NEGATIVE_INFINITY
        for (s in starts) {
            val after = (steps.ms(s) - steps.ms(first)) / 1_000.0
            if (after !in 0.0..TAKEOFF_ROOM) continue
            val rise = steps.change(s).sum() / 3.0
            val weak = max(0.0, body - steps.mean(s, s + steps.around)[0])
            val back = if (steps.bars) steps.back(s) / 2.0 else 0.0
            val score = rise + back - 1.5 * weak - 0.2 * after
            if (score >= top) {
                top = score
                best = s
            }
        }
        return if (best < 0) null else Takeoff(b.real(steps.ms(best)), if (beat == null) 0.0 else b.bpmAt(beat.bpm, steps.ms(best)), bent = b.bend != null, figure = figure(b, beat, steps.ms(best), 0))
    }

    /** [b] as [leaving] gives it. */
    fun exit(b: Bands, beat: DjBeatAnalysis.Beat? = b.beat): Exit? {
        val steps = Steps(b, beat)
        val solid = steps.solid ?: return null
        if (beat == null) return Exit(steps.ms(solid), 0.0, 0.0)
        val first = steps.phrase(start = false)
        val phrase = steps.ms(first + (max(solid, first) - first) / PHRASE * PHRASE)
        return Exit(b.real(steps.ms(solid)), b.bpmAt(beat.bpm, phrase), b.real(phrase), figure(b, beat, phrase, -DjRhythm.BARS))
    }

    /** Row 2416: [ms] is the first of a bar of [b], and the figure starts [bars] after it. */
    private fun figure(b: Bands, beat: DjBeatAnalysis.Beat?, ms: Double, bars: Int): String {
        val mono = b.mono ?: return ""
        val step = 15_000.0 / (beat ?: return "").bpm
        return DjRhythm.figure(mono.samples, mono.size, mono.rate) { (b.real(ms + (16 * bars + it) * step) + b.monoMs) / 1_000.0 }
    }

    /** The levels of the three bands in every bar of a song, or in every step of one without a beat. */
    private class Steps(b: Bands, beat: DjBeatAnalysis.Beat?) {
        val bars = beat != null
        private val stepMs = if (beat != null) 60_000.0 / beat.bpm * BEATS else STEP_MS
        private val firstMs = beat?.firstBeatMs?.mod(stepMs) ?: 0.0

        /** What is seen on each side of a change. */
        val around = if (bars) PHRASE else 2 * PHRASE
        private val db = ArrayList<DoubleArray>()
        val size: Int get() = db.size

        init {
            fun at(step: Int) = ((firstMs + step * stepMs) / b.hopMs).roundToInt()
            while (at(size + 1) <= b.all.size) {
                val from = at(size)
                val to = at(size + 1)
                db += DoubleArray(3) { meanDb(b.list[it], from, to) }
            }
        }

        /** What the song holds most of the time. */
        val body: Double = common(DoubleArray(size) { db[it][0] })

        /** Until where the music is whole. */
        val solid: Int? = (if (bars) 1 else BEATS).let { last -> (size downTo last).firstOrNull { mean(it - last, it)[0] >= body - WHOLE_DB } }

        fun ms(step: Int): Double = firstMs + step * stepMs

        fun mean(from: Int, to: Int): DoubleArray {
            val end = min(to, size)
            return DoubleArray(3) { band ->
                var sum = 0.0
                for (i in from until end) sum += db[i][band]
                sum / max(1, end - from)
            }
        }

        private val usual by lazy { DoubleArray(3) { band -> common(DoubleArray(size) { db[it][band] }) } }

        /** Row 2419: whether its rhythm plays from [step] on: its bass, its highs and all of it stay about as strong as most of the time. */
        fun strong(step: Int): Boolean {
            val half = around / 2
            return listOf(step, step + half).all { from -> mean(from, from + half).let { now -> (0 until 3).all { now[it] >= usual[it] - BEGUN_DB } } }
        }

        /** How much every band changes at a step, against the way it was before. */
        fun change(step: Int): DoubleArray {
            val a = mean(max(0, step - around), step)
            val b = mean(step, step + around)
            return DoubleArray(3) { (b[it] - a[it]).coerceIn(-15.0, 15.0) }
        }

        /** How much the bass comes back, in dB, after the bar without it that often ends a phrase. */
        fun back(step: Int): Double {
            if (step < 5 || step >= size) return 0.0
            val before = DoubleArray(4) { db[step - 5 + it][1] }.apply { sort() }
            val back = min((before[1] + before[2]) / 2.0, mean(step, step + 2)[1]) - db[step - 1][1]
            return if (back > 2.5) min(back, 8.0) else 0.0
        }

        /** On which of every four bars its parts begin. [start]: the first bars of the song, and most songs are counted from there. */
        fun phrase(start: Boolean): Int {
            val sizes = DoubleArray(size + 1) { step ->
                if (step >= PHRASE && step + PHRASE <= (solid ?: 0)) sqrt(change(step).sumOf { it * it }) else 0.0
            }
            val sums = DoubleArray(PHRASE)
            for (step in 1 until size) {
                val top = sizes[step] >= sizes[step - 1] && sizes[step] >= sizes[step + 1]
                sums[step % PHRASE] += (if (top) sizes[step] else 0.0) + back(step)
            }
            if (start) sums[max(0, db.indexOfFirst { it[0] > body - 30.0 }) % PHRASE] += FROM_START
            return sums.indices.maxBy { sums[it] }
        }
    }

    /** What counting from the first bar of a song is worth, against the parts that are heard to begin somewhere else. */
    private const val FROM_START = 8.0

    private fun common(levels: DoubleArray): Double = levels.sorted().getOrElse(levels.size * 7 / 10) { -100.0 }

    private fun meanDb(levels: FloatArray, from: Int, to: Int): Double {
        var power = 0.0
        for (i in from until to) power += 10.0.pow(levels[i] / 10.0)
        return 10.0 * log10(max(power / max(1, to - from), 1e-10))
    }
}

/** Row 2391: one end of a song in one channel, at about 11 kHz, for the notes of its beats. */
class DjMono(private val seconds: Double = MOST_SECS) {
    /** Row 2401: the sound itself, [size] samples at [rate] Hz. */
    var samples = ShortArray(0)
        private set
    var size = 0
        private set
    var rate = 0.0
        private set
    private var step = 0
    private var sum = 0.0
    private var held = 0
    private var shape = DoubleArray(0)

    fun feed(buffer: ByteBuffer, isFloat: Boolean, channels: Int, sampleRate: Int) {
        if (step == 0) {
            step = (sampleRate / RATE).roundToInt().coerceAtLeast(1)
            rate = sampleRate.toDouble() / step
            samples = ShortArray((seconds * rate).toInt())
            val length = (NOTE_SECS * rate).toInt()
            shape = DoubleArray(length) { 0.5 - 0.5 * cos(2.0 * PI * it / length) }
        }
        val bytes = if (isFloat) 4 else 2
        var pos = buffer.position()
        val end = buffer.limit()
        while (pos + bytes * channels <= end && size < samples.size) {
            var frame = 0.0
            for (c in 0 until channels) {
                val x = if (isFloat) buffer.getFloat(pos).let { if (it.isFinite()) it.toDouble() else 0.0 } else buffer.getShort(pos) / 32_768.0
                frame += x
                pos += bytes
            }
            sum += frame / channels
            if (++held == step) {
                samples[size++] = (sum / step * 32_767.0).toInt().coerceIn(-32_768, 32_767).toShort()
                sum = 0.0
                held = 0
            }
        }
    }

    /**
     * Row 2422: how loud it is heard from [ms] on, in LUFS: its power, weighted as an ear does (ITU-R BS.1770), over [LOUD_SECS]; 0 = too
     * little of it to say. Of one channel, which is enough to tell one song from another.
     */
    fun loudness(ms: Double): Double {
        val from = max(0.0, ms / 1_000.0 * rate).toInt().coerceAtMost(size)
        val to = min(size, from + (LOUD_SECS * rate).toInt())
        if (to - from < LOUD_LEAST * rate || rate <= 0.0) return 0.0
        // The head, and then the low end nobody hears.
        val k = tan(PI * 1_681.974 / rate)
        val high = 10.0.pow(3.99984 / 20.0)
        val mid = high.pow(0.499667)
        val a0 = 1.0 + k / 0.707175 + k * k
        val head = doubleArrayOf((high + mid * k / 0.707175 + k * k) / a0, 2.0 * (k * k - high) / a0, (high - mid * k / 0.707175 + k * k) / a0, 2.0 * (k * k - 1.0) / a0, (1.0 - k / 0.707175 + k * k) / a0)
        val l = tan(PI * 38.13547 / rate)
        val c0 = 1.0 + l / 0.500327 + l * l
        val low = doubleArrayOf(1.0, -2.0, 1.0, 2.0 * (l * l - 1.0) / c0, (1.0 - l / 0.500327 + l * l) / c0)
        val kept = DoubleArray(4)
        var power = 0.0
        fun through(c: DoubleArray, at: Int, x: Double): Double {
            val y = c[0] * x + kept[at]
            kept[at] = c[1] * x - c[3] * y + kept[at + 1]
            kept[at + 1] = c[2] * x - c[4] * y
            return y
        }
        for (i in from until to) through(low, 2, through(head, 0, samples[i] / 32_768.0)).let { power += it * it }
        // Both channels sound alike.
        power *= 2.0 / (to - from)
        return if (power > 1e-7) min(-0.01, 10.0 * log10(power) - 0.691) else 0.0
    }

    /** How strong each of the twelve notes is within the beat at [ms]. */
    fun notes(ms: Double): DoubleArray {
        val from = max(0.0, (ms + 40.0) / 1_000.0 * rate).toInt().coerceAtMost(size)
        val part = DoubleArray(min(shape.size, size - from)) { samples[from + it] / 32_768.0 * shape[it] }
        val notes = DoubleArray(12)
        for (note in 0 until 48) {
            val k = 2.0 * cos(2.0 * PI * LOWEST_HZ * 2.0.pow(note / 12.0) / rate)
            var a = 0.0
            var b = 0.0
            for (s in part) {
                val next = s + k * a - b
                b = a
                a = next
            }
            notes[note % 12] += sqrt(sqrt(max(0.0, a * a + b * b - k * a * b)))
        }
        val mean = notes.average()
        for (i in notes.indices) notes[i] -= mean
        val whole = sqrt(notes.sumOf { it * it }) + 1e-9
        for (i in notes.indices) notes[i] /= whole
        return notes
    }

    private companion object {
        const val RATE = 11_025.0
        const val MOST_SECS = 100.0
        const val NOTE_SECS = 0.37

        /** Row 2422: this much of a song, in seconds, says how loud it is there, and the least that does. */
        const val LOUD_SECS = 20.0
        const val LOUD_LEAST = 8.0

        /** The C under the middle one, and four octaves from it. */
        const val LOWEST_HZ = 130.813
    }
}

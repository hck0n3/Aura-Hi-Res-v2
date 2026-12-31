package iad1tya.echo.music.playback.audio

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Row 2370 («DJ Pro»): where a song changes: the strong part a new one is brought in on, and the end of the phrase the old one
 * leaves at. From the level, the bass and the highs of every hop ([DjAudioProbe]). The same numbers as in Aura for PC
 * (`crates/player/src/dj/sections.rs`).
 */
object DjSections {
    private const val BEATS = 4

    /** In beats: a change is told from what is this long on each side of it. */
    private const val AROUND = 2 * BEATS
    private const val PHRASE = 4 * BEATS

    /** Where a new song may take off, in seconds of it, and where it is best. */
    private const val TAKEOFF_FROM = 36.0
    private const val TAKEOFF_TO = 72.0
    private const val TAKEOFF_BEST = 46.0

    /** How much quieter than the song is most of the time its music may be, to still be whole. */
    private const val WHOLE_DB = 6.0

    /** A song without a beat is looked at in steps this long. */
    private const val STEP_MS = 500.0

    /** Seconds of each end that are measured, and in which parts of them a beat is looked for: a song may only keep it for a while. */
    const val SECS = 90
    private val ENTER_SPANS = listOf(15 to 90, 30 to 75, 45 to 85, 20 to 60)
    private val EXIT_SPANS = listOf(0 to 90, 30 to 90, 45 to 85, 30 to 70)

    /** The levels of the three bands (dBFS), hop by hop, all as long. */
    class Bands(val all: FloatArray, val bass: FloatArray, val high: FloatArray, val hopMs: Double) {
        internal val list = listOf(all, bass, high)
    }

    /** [ms]: where the strong part begins. [bpm]: 0 = no steady beat. */
    class Takeoff(val ms: Double, val bpm: Double)

    /** [solidMs]: until where the music is whole. [phraseMs]: where its last phrase ends, with a beat of [bpm] (0 = none). */
    class Exit(val solidMs: Double, val bpm: Double, val phraseMs: Double)

    fun enterBeat(b: Bands): DjBeatAnalysis.Beat? = beat(b, ENTER_SPANS)

    fun exitBeat(b: Bands): DjBeatAnalysis.Beat? = beat(b, EXIT_SPANS)

    private fun beat(b: Bands, spans: List<Pair<Int, Int>>): DjBeatAnalysis.Beat? = spans.firstNotNullOfOrNull { (fromSecs, toSecs) ->
        fun hop(secs: Int) = min((secs * 1_000.0 / b.hopMs).toInt(), b.all.size)
        val from = hop(fromSecs)
        val to = hop(toSecs)
        fun part(x: FloatArray) = x.copyOfRange(from, to)
        DjBeatAnalysis.analyse(part(b.bass), hopMs = b.hopMs, allDb = part(b.all), highDb = part(b.high))
            ?.let { DjBeatAnalysis.Beat(it.bpm, it.firstBeatMs + from * b.hopMs, it.bar, it.confidence) }
    }

    fun takeoff(b: Bands, beat: DjBeatAnalysis.Beat?): Takeoff? {
        val steps = Steps(b, beat)
        val phrase = steps.phrase()
        val body = steps.body()
        val every = if (beat != null) BEATS else 1
        var best = -1
        var top = Double.NEGATIVE_INFINITY
        for (s in steps.inside()) {
            val secs = steps.ms(s) / 1_000.0
            if (s % every != phrase % every || secs !in TAKEOFF_FROM..TAKEOFF_TO) continue
            val rise = steps.change(s).sum() / 3.0
            val weak = max(0.0, body - steps.mean(s, s + 2 * AROUND)[0])
            val onPhrase = beat != null && s % PHRASE == phrase
            val score = rise + (if (onPhrase) 2.0 else 0.0) - 1.5 * weak - 0.2 * abs(secs - TAKEOFF_BEST)
            if (score >= top) {
                top = score
                best = s
            }
        }
        return if (best < 0) null else Takeoff(steps.ms(best), beat?.bpm ?: 0.0)
    }

    fun exit(b: Bands, beat: DjBeatAnalysis.Beat?): Exit? {
        val steps = Steps(b, beat)
        val body = steps.body()
        val solid = (steps.size downTo BEATS).firstOrNull { steps.mean(it - BEATS, it)[0] >= body - WHOLE_DB } ?: return null
        if (beat == null) return Exit(steps.ms(solid), 0.0, 0.0)
        val first = steps.phrase()
        return Exit(steps.ms(solid), beat.bpm, steps.ms(first + (max(solid, first) - first) / PHRASE * PHRASE))
    }

    /** The levels of the three bands in every beat of a song. */
    private class Steps(b: Bands, beat: DjBeatAnalysis.Beat?) {
        private val stepMs = if (beat != null) 60_000.0 / beat.bpm else STEP_MS
        private val bar = beat?.bar == true // the first step is the first of a bar
        private val firstMs: Double
        private val db = ArrayList<DoubleArray>()
        val size: Int get() = db.size

        init {
            val whole = if (bar) stepMs * BEATS else stepMs
            val first = beat?.firstBeatMs ?: 0.0
            firstMs = first - floor(first / whole) * whole
            fun at(step: Int) = ((firstMs + step * stepMs) / b.hopMs).roundToInt()
            while (at(size + 1) <= b.all.size) {
                val from = at(size)
                val to = at(size + 1)
                db += DoubleArray(3) { meanDb(b.list[it], from, to) }
            }
        }

        fun ms(step: Int): Double = firstMs + step * stepMs

        fun mean(from: Int, to: Int): DoubleArray {
            val end = min(to, size)
            return DoubleArray(3) { band ->
                var sum = 0.0
                for (i in from until end) sum += db[i][band]
                sum / max(1, end - from)
            }
        }

        /** How much every band changes at a step, against the way it was just before. */
        fun change(step: Int): DoubleArray {
            val a = mean(step - AROUND, step)
            val b = mean(step, step + AROUND)
            return DoubleArray(3) { (b[it] - a[it]).coerceIn(-15.0, 15.0) }
        }

        fun inside(): IntRange = AROUND..(size - AROUND)

        /** Which of the sixteen beats of a phrase of four bars its parts begin on. */
        fun phrase(): Int {
            val sums = DoubleArray(PHRASE)
            for (s in inside()) sums[s % PHRASE] += change(s).sumOf { it * it }
            // First which of the four beats is the one of a bar, from everything that changes on it.
            fun bars(beat: Int) = (0 until 4).sumOf { sums[beat + it * BEATS] }
            var beat = 0
            if (!bar) for (b in 1 until BEATS) if (bars(b) > bars(beat)) beat = b
            var top = beat
            for (n in 1 until 4) if (sums[beat + n * BEATS] > sums[top]) top = beat + n * BEATS
            return top
        }

        /** What the song holds most of the time. */
        fun body(): Double = db.map { it[0] }.sorted().getOrElse(size * 7 / 10) { -100.0 }
    }

    private fun meanDb(levels: FloatArray, from: Int, to: Int): Double {
        var power = 0.0
        for (i in from until to) power += 10.0.pow(levels[i] / 10.0)
        return 10.0 * log10(max(power / max(1, to - from), 1e-10))
    }
}

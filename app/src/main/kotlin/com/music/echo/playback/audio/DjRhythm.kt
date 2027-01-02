package iad1tya.echo.music.playback.audio

import iad1tya.echo.music.playback.DjBeatPlanning
import iad1tya.echo.music.playback.DjGenreTable
import iad1tya.echo.music.playback.DjTrackFactsStore
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Row 2416 (owner 2027-01-01: «que identifique los ritmos»): which rhythms go together: the figure the drums of a song draw in a bar,
 * and whether it is tropical music ([DjTropicalEar]). A DJ keeps two songs together for long only when they are danced alike. The same
 * numbers as in Aura for PC (`crates/player/src/dj/rhythm.rs`).
 */
internal object DjRhythm {
    /** The sixteenths of a bar, and what is heard in each: the bass, the voice of the drums, the highs. */
    private const val STEPS = 16
    private const val BANDS = 3

    /** How many bars a figure is taken from, and the least it takes. */
    const val BARS = 16
    private const val MIN_BARS = 4

    /** Under this, two figures are two rhythms. */
    private const val ALIKE = 0.4

    /** Row 2425: so much more alike from another beat, they are not on the same one. */
    private const val TURNED = 0.18

    /** Over the first it is tropical music, and under the second it is not. */
    private const val TROPICAL = 0.3
    private const val NOT_TROPICAL = 0.1

    /**
     * How strong the strokes of every sixteenth are, 0 to 15 and a hex digit each, band after band, from up to [BARS] bars in a row:
     * [at] says where in the first [size] of [samples], in seconds, each of their sixteenths falls. "" when there are too few.
     */
    fun figure(samples: ShortArray, size: Int, rate: Double, at: (Int) -> Double): String {
        if (at(0) < 0.0 || rate <= 0.0) return ""
        val hop = (rate * 0.01).toInt().coerceAtLeast(1)
        // The filters settle before the first bar.
        val from = ((at(0) - 0.5).coerceAtLeast(0.0) * rate).toInt().coerceAtMost(size)
        val whole = (size - from) / hop
        fun index(sixteenth: Int) = ((at(sixteenth) - from / rate).coerceAtLeast(0.0) * rate / hop).toInt()
        val bars = (1..BARS).takeWhile { index(it * STEPS) <= whole }.count()
        if (bars < MIN_BARS) return ""
        val long = min(index(bars * STEPS) + 8, whole)
        val figure = StringBuilder()
        for (band in 0 until BANDS) {
            val strokes = strokes(samples, from, long, rate, hop, band)
            val sum = DoubleArray(STEPS)
            for (sixteenth in 0 until bars * STEPS) {
                val i = index(sixteenth)
                var most = 0.0
                for (k in max(0, i - 3) until min(i + 5, long)) most = max(most, strokes[k])
                sum[sixteenth % STEPS] += most
            }
            val most = max(1e-9, sum.max())
            sum.forEach { figure.append((15.0 * it / most).roundToInt().digitToChar(16).lowercaseChar()) }
        }
        return figure.toString()
    }

    /** How much louder a band gets at every one of [long] hops. */
    private fun strokes(samples: ShortArray, from: Int, long: Int, rate: Double, hop: Int, band: Int): DoubleArray {
        fun k(hz: Double) = 1.0 - exp(-2.0 * PI * hz / rate)
        val first = k(when (band) { 0 -> 150.0; 1 -> 1_500.0; else -> 2_500.0 })
        val second = k(200.0)
        var a = 0.0
        var b = 0.0
        var c = 0.0
        var d = 0.0
        val levels = DoubleArray(long) { n ->
            var power = 0.0
            for (i in from + n * hop until from + (n + 1) * hop) {
                val x = samples[i] / 32_768.0
                a += first * (x - a)
                b += first * (a - b)
                c += second * (x - c)
                d += second * (c - d)
                val y = when (band) { 0 -> b; 1 -> b - d; else -> x - b }
                power += y * y
            }
            10.0 * log10(power / hop + 1e-7)
        }
        val smooth = DoubleArray(long) { (levels[max(0, it - 1)] + levels[it] + levels[min(long - 1, it + 1)]) / 3.0 }
        return DoubleArray(long) { max(0.0, smooth[min(long - 1, it + 1)] - smooth[max(0, it - 1)]) }
    }

    /** How alike two figures are, from about 0 to 1, each from the beat of its bar that suits best; null when there are not two. */
    fun alike(one: String, other: String): Double? = byBeat(one, other)?.max()

    /** Row 2425: the same [figure], counted from [beats] later. */
    fun turned(figure: String, beats: Int): String =
        if (figure.length != STEPS * BANDS) "" else figure.chunked(STEPS) { val at = 4 * beats.mod(4); it.substring(at) + it.substring(0, at) }.joinToString("")

    /**
     * Row 2425 (owner 2027-01-01: «en las de merengue escuché relajo»): how many beats later [other] has to come in for the drums of both
     * to draw one figure. Many songs, a merengue above all, count to two, and nothing but their drums says which of the two halves of a
     * bar is the first: half a bar apart they stumble over each other with every beat in its place. [bars]: the first of a bar is known
     * in both, give or take that half. Null: they do not say.
     */
    fun turn(one: String, other: String, bars: Boolean): Int? {
        if (bars) return turnBy(one, other, 2)
        val by = byBeat(one, other) ?: return null
        val best = by.indices.maxBy { by[it] }
        val odd = max(by[(best + 1) % 4], by[(best + 3) % 4])
        return best.takeIf { by[best] > ALIKE && by[best] > odd + TURNED }
    }

    /**
     * Row 2425: the same where a bar can begin every [step] beats: two of a song counted as it is, one of a fast merengue, that is
     * counted at half its speed.
     */
    fun turnBy(one: String, other: String, step: Int): Int? {
        val by = byBeat(one, other) ?: return null
        val best = (0 until 4 step step).maxBy { by[it] }
        return if (by[best] > by[0] + TURNED) best else 0
    }

    /** How alike they are with [other] from each of its beats on. */
    private fun byBeat(one: String, other: String): DoubleArray? {
        fun even(figure: String): List<DoubleArray>? {
            if (figure.length != STEPS * BANDS) return null
            val all = figure.map { it.digitToIntOrNull(16)?.toDouble() ?: return null }
            return all.chunked(STEPS) { band ->
                val mean = band.average()
                val spread = sqrt(band.sumOf { (it - mean) * (it - mean) } / STEPS)
                DoubleArray(STEPS) { (band[it] - mean) / (spread + 1e-9) }
            }
        }
        val a = even(one) ?: return null
        val b = even(other) ?: return null
        return DoubleArray(4) { beat ->
            a.indices.sumOf { band -> (0 until STEPS).sumOf { a[band][it] * b[band][(it + 4 * beat) % STEPS] } } / (STEPS * BANDS)
        }
    }

    /**
     * Row 2425: whether both are merengue, as far as anyone knows: their genre says so, or nothing but that they are heard as tropical
     * music, which does not tell one from another. Their drums never stop, and two sets of them are too much however well they meet:
     * those of the new song wait until it takes over (the owner chose it so by ear, 2027-01-02).
     */
    fun oneDrum(out: DjTrackFactsStore.Facts?, outKind: DjGenreTable.Kind, next: DjTrackFactsStore.Facts?, nextKind: DjGenreTable.Kind): Boolean =
        listOf(out to outKind, next to nextKind).all { (facts, kind) ->
            if (kind.style != null) kind.style == "merengue"
            else (kind.family == null || kind.family == "tropical") && facts != null && tropical(facts) >= TROPICAL
        }

    /**
     * Row 2425: whether the first of a bar that was heard in these two can be half a bar away: nothing says that one of them is other
     * music than tropical. Everywhere else it is heard right, and two songs whose drums are more alike half a bar later would have
     * their phrases torn apart.
     */
    fun byHalves(out: DjTrackFactsStore.Facts?, outKind: DjGenreTable.Kind, next: DjTrackFactsStore.Facts?, nextKind: DjGenreTable.Kind): Boolean =
        listOf(out to outKind, next to nextKind).all { (facts, kind) ->
            if (kind.family != null) kind.family == "tropical"
            else (facts?.let { tropical(it) } ?: -1.0).let { it < 0.0 || it >= NOT_TROPICAL }
        }

    /**
     * Whether «DJ Pro» keeps two songs together only for a moment (row 2413), and not for long: what is known of their genre says so, no
     * speed suits both, or they are heard to be danced apart. Where there is no beat to compare, nothing clashes. Two of [oneDrum] are
     * together for long all the same; known to be merengue, whatever is heard.
     */
    fun brief(out: DjTrackFactsStore.Facts?, outKind: DjGenreTable.Kind, next: DjTrackFactsStore.Facts?, nextKind: DjGenreTable.Kind): Boolean {
        if (outKind.brief(nextKind) && !oneDrum(out, outKind, next, nextKind)) return true
        if (out == null || next == null) return false
        fun tempo(vararg bpm: Double) = bpm.firstOrNull { it > 0.0 } ?: 0.0
        val left = tempo(out.exitBpmZ, if (out.keptZ == 1) out.takeBpmA else 0.0, out.bpmZ)
        val came = tempo(next.takeBpmA, if (next.keptA == 1) next.exitBpmZ else 0.0, next.bpmA)
        if (left > 0.0 && came > 0.0 && DjBeatPlanning.stretchRatio(left, came, both = true) == null) return true
        if (outKind.style == "merengue" && nextKind.style == "merengue") return false
        val a = tropical(out)
        val b = tropical(next)
        if (a >= 0.0 && b >= 0.0 && max(a, b) >= TROPICAL && min(a, b) < NOT_TROPICAL) return true
        return (alike(out.leavesZ, next.takesA) ?: 1.0) < ALIKE
    }

    /** What both ends of a song say, or the one that was heard; -1 = nobody knows. */
    private fun tropical(f: DjTrackFactsStore.Facts): Double =
        listOf(f.latinA, f.latinZ).filter { it >= 0.0 }.let { if (it.isEmpty()) -1.0 else it.average() }
}

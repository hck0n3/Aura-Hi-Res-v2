package iad1tya.echo.music.playback.audio

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Row 2393: where a stretch of a song played by hand was at every hop, had its beat never moved. The ones who play it slow down and
 * speed up a little, and then no single tempo holds for a minute. The same numbers as in Aura for PC (`crates/player/src/dj/beats.rs`).
 */
class DjBend private constructor(private val at: DoubleArray, private val hopMs: Double, first: Double, period: Double) {
    /** Row 2401: where the first beat of the stretch made even falls and how long each is, in ms. */
    val firstMs = first * hopMs
    val beatMs = period * hopMs

    /** Row 2401: where what was at [ms] is in the stretch made even. */
    fun evenMs(ms: Double): Double {
        val x = ms / hopMs
        val i = at.binarySearch(x).let { if (it >= 0) it + 1 else -it - 1 }.coerceIn(1, at.size - 1)
        return (i - 1 + (x - at[i - 1]) / (at[i] - at[i - 1])) * hopMs
    }

    /** Where it was, in ms, what is at [ms] of the stretch made even. */
    fun real(ms: Double): Double {
        val x = ms / hopMs
        val i = min(max(x, 0.0).toInt(), at.size - 2)
        return (at[i] + (at[i + 1] - at[i]) * (x - i)) * hopMs
    }

    /** The levels of the stretch made even. */
    fun even(levels: FloatArray): FloatArray = FloatArray(at.size) {
        val x = at[it].coerceIn(0.0, levels.size - 1.0)
        val i = min(x.toInt(), levels.size - 2)
        levels[i] + (levels[i + 1] - levels[i]) * (x - i).toFloat()
    }

    /** The tempo it was played at from [fromMs] to [toMs], for the one ([bpm]) of the stretch made even. */
    fun bpm(bpm: Double, fromMs: Double, toMs: Double): Double {
        val end = (at.size - 1) * hopMs
        val from = fromMs.coerceIn(0.0, end - 1_000.0)
        val to = toMs.coerceIn(1_000.0, end)
        return bpm * (to - from) / (real(to) - real(from))
    }

    companion object {
        /**
         * How far from its place, in hops, a beat is most of the time, at most: strokes that keep no time can be followed too, but
         * never land where the ones around them say.
         */
        private const val MOST_OFF = 1.1

        /** How many beats on each side say where one falls. */
        private const val AROUND = 8

        private const val WINDOW = 1_200
        private const val EVERY = 300

        /** What a change of one hop in the length of the beat costs, from one window to the next. */
        private const val TURN = 0.05

        /** How much a beat out of its place costs, against how strong its stroke is. */
        private const val TIGHT = 300.0

        /** [onset]: the strokes of all the drums, hop by hop. Whether the beat is clear enough is told from the stretch made even. */
        fun follow(onset: DoubleArray, hopMs: Double): DjBend? {
            val beats = beats(onset, hopMs) ?: return null
            return of(DoubleArray(beats.size) { beats[it].toDouble() }, onset.size, hopMs)
        }

        /** Row 2401: from where every beat of a stretch of [hops] was heard, in hops. */
        fun of(beats: DoubleArray, hops: Int, hopMs: Double): DjBend? {
            // Nobody plays every stroke in its place: a beat is where the ones around it say.
            val last = beats.size - 1
            val even = DoubleArray(beats.size) { line(beats, max(0, it - AROUND), min(last, it + AROUND), it.toDouble()) }
            val off = DoubleArray(beats.size) { abs(beats[it] - even[it]) }.apply { sort() }
            if (off[last / 2] > MOST_OFF) return null
            val period = (even[last] - even[0]) / last
            val at = DoubleArray(hops) { hop ->
                val beat = (hop - even[0]) / period
                val i = min(max(beat, 0.0).toInt(), last - 1)
                when {
                    beat > last -> even[last] + (beat - last) * period
                    beat < 0.0 -> even[0] + beat * period
                    else -> even[i] + (beat - i) * (even[i + 1] - even[i])
                }
            }
            return DjBend(at, hopMs, even[0], period)
        }

        /** The line through some of [beats], at [x]. */
        private fun line(beats: DoubleArray, from: Int, to: Int, x: Double): Double {
            val middle = (from + to) / 2.0
            var mean = 0.0
            for (i in from..to) mean += beats[i]
            mean /= to - from + 1
            var rise = 0.0
            var run = 0.0
            for (i in from..to) {
                rise += (i - middle) * (beats[i] - mean)
                run += (i - middle) * (i - middle)
            }
            return mean + rise / run * (x - middle)
        }

        /** The hop of every beat, for a tempo that drifts: first how long it is all along, then the strokes that keep it best. */
        private fun beats(onset: DoubleArray, hopMs: Double): IntArray? {
            val n = onset.size
            val shortest = max(2, (60_000.0 / DjBeatAnalysis.MAX_BPM / hopMs).toInt())
            val longest = (60_000.0 / DjBeatAnalysis.MIN_BPM / hopMs).toInt() + 1
            if (n < 2 * WINDOW || 4 * longest + 3 > WINDOW) return null
            val lags = longest - shortest + 1
            var best = DoubleArray(lags)
            val from = ArrayList<IntArray>()
            val part = DoubleArray(WINDOW)
            for (start in 0..n - WINDOW step EVERY) {
                var mean = 0.0
                for (i in 0 until WINDOW) mean += onset[start + i]
                mean /= WINDOW
                for (i in 0 until WINDOW) part[i] = onset[start + i] - mean
                fun like(lag: Int): Double {
                    var sum = 0.0
                    for (i in 0 until WINDOW - lag) sum += part[i] * part[i + lag]
                    return sum / (WINDOW - lag)
                }
                val all = like(0) + 1e-9
                val like = DoubleArray(4 * longest + 3) { like(it) / all }
                fun near(lag: Int, off: Int): Double {
                    var top = like[lag - off]
                    for (i in lag - off + 1..lag + off) top = max(top, like[i])
                    return top
                }
                val back = IntArray(lags)
                val before = best
                best = DoubleArray(lags) { i ->
                    var top = Double.NEGATIVE_INFINITY
                    for (j in max(0, i - 2)..min(lags - 1, i + 2)) {
                        val came = before[j] - TURN * abs(i - j)
                        if (came > top) {
                            top = came
                            back[i] = j
                        }
                    }
                    val lag = shortest + i
                    top + like[lag] + near(2 * lag, 1) + near(4 * lag, 2)
                }
                from += back
            }
            var at = best.indices.maxBy { best[it] }
            val periods = DoubleArray(from.size)
            for (window in from.indices.reversed()) {
                periods[window] = (shortest + at).toDouble()
                at = from[window][at]
            }
            fun period(hop: Int): Double {
                val x = ((hop - WINDOW / 2.0) / EVERY).coerceIn(0.0, periods.size - 1.0)
                val i = min(x.toInt(), periods.size - 2)
                return periods[i] + (periods[i + 1] - periods[i]) * (x - i)
            }
            val mean = onset.average()
            val spread = sqrt(onset.sumOf { (it - mean) * (it - mean) } / n) + 1e-9
            val score = DoubleArray(n) { onset[it] / spread }
            val before = IntArray(n) { -1 }
            for (hop in 0 until n) {
                val period = period(hop)
                val close = ceil(0.7 * period).toInt()
                if (hop < close) continue
                var top = 0.0
                for (beat in max(0, hop - (1.35 * period).toInt())..hop - close) {
                    val off = ln((hop - beat) / period)
                    val value = score[beat] - TIGHT * off * off
                    if (value > top) {
                        top = value
                        before[hop] = beat
                    }
                }
                score[hop] += top
            }
            var hop = (n - period(n - 1).toInt() until n).maxBy { score[it] }
            val beats = ArrayList<Int>()
            while (hop >= 0) {
                beats += hop
                hop = before[hop]
            }
            return if (beats.size > 2 * AROUND) IntArray(beats.size) { beats[beats.size - 1 - it] } else null
        }
    }
}

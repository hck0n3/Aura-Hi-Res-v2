package iad1tya.echo.music.playback.audio

import iad1tya.echo.music.playback.DjMixPlanning
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Row 1474 («Transición DJ» profesional, punto 4, beat matching): the tempo and the beat grid of a stretch of a song,
 * from its bass level every hop ([DjAudioProbe], time order, dBFS). Run ONCE per song, off the audio and main threads.
 *
 *  1. Onsets: how much the bass level rises from one hop to the next (kicks and bass notes). Row 2101: smoothed over a few
 *     hops ([SMOOTH_HOPS]), so a hit played a few ms early or late still meets the comb.
 *  2. Tempo: the autocorrelation of the onsets over [MIN_BPM]..[MAX_BPM], then a comb (a pulse every period, at every
 *     phase) refines the period to a hundredth of a hop over the whole stretch, and its phase to a tenth. Row 2101: a lag
 *     is scored with its double and its quadruple too (the half bar and the bar), so a syncopated bass line (reggaeton's
 *     dembow, a tumbao) is not read at 3/4 or 2/3 of its beat.
 *  3. Only a steady, clear beat counts ([analyse] returns null otherwise): the comb's best phase must stand
 *     [MIN_PEAK_RATIO] times above its average over all phases, and the two halves of the stretch must agree on the
 *     tempo within [MAX_HALF_DRIFT] (a live, rubato or beatless passage is never stretched).
 *  4. Downbeat: of the four beats of a bar, the one with the most bass (the kick on «one»); [Beat.bar] only when it
 *     stands out by [BAR_MARGIN].
 * Bounded: at most a few hundred thousand interpolations for a minute of audio.
 */
object DjBeatAnalysis {
    const val MIN_BPM = 70.0
    const val MAX_BPM = 180.0
    const val MIN_PEAK_RATIO = 2.0
    const val MAX_HALF_DRIFT = 0.004
    const val BAR_MARGIN = 1.15

    /** Each half searches its own period within this share of the whole one (wider than any drift it must catch). */
    const val HALF_SEARCH = 0.03
    private const val FLOOR_DB = -90.0

    /** Row 2101: the onsets are smoothed by a Gaussian of this half-width (hops), its sigma half of it. */
    const val SMOOTH_HOPS = 3

    /** Fewer hops than this (12 s at 10 ms) are not enough to trust a tempo. */
    const val MIN_HOPS = 1_200

    /**
     * [bpm] the tempo; [firstBeatMs] the first beat at or after the stretch's start (ms from it), a downbeat when [bar];
     * [confidence] the comb's peak ratio. [bent] (row 2393): the song speeds up and slows down, and this is its beat only around there.
     */
    class Beat(val bpm: Double, val firstBeatMs: Double, val bar: Boolean, val confidence: Double, val bent: Boolean = false)

    /**
     * Row 2338: the bass alone says it best; where it is busy or missing (no steady beat in it), all the drums together do:
     * [allDb] and [highDb] are the levels of the whole song and of its highs, hop by hop like [bassDb].
     */
    fun analyse(bassDb: FloatArray, n: Int = bassDb.size, hopMs: Double, allDb: FloatArray? = null, highDb: FloatArray? = null): Beat? {
        if (n < MIN_HOPS || hopMs <= 0.0) return null
        val bass = onsets(bassDb, n)
        val strokes = if (allDb == null || highDb == null || allDb.size < n || highDb.size < n) null else strokes(allDb, bass, highDb, n)
        return find(bass, strokes, bassDb, n, hopMs) ?: strokes?.let { find(it, it, bassDb, n, hopMs) }
    }

    /** Those of all the drums. */
    private fun strokes(allDb: FloatArray, bass: DoubleArray, highDb: FloatArray, n: Int): DoubleArray {
        val all = onsets(allDb, n)
        val high = onsets(highDb, n)
        return DoubleArray(n) { bass[it] + all[it] + high[it] }
    }

    /** Row 2393: the beat of a stretch and, when it moves, how ([bend]): [beat] is then that of the stretch made even. */
    class Pulse(val beat: Beat, val bend: DjBend?)

    /** Row 2393: a beat that never moves stands out this much more at most, for being followed. */
    private const val BETTER = 1.3

    /**
     * Row 2393: the beat of the first of [spans], in hops, that has one. One that slows down and speeds up is followed ([DjBend]), when
     * that tells it clearly better. [heard] (row 2401): the same stretch as somebody who knows heard it, who is believed.
     */
    fun pulse(allDb: FloatArray, bassDb: FloatArray, highDb: FloatArray, hopMs: Double, spans: List<IntRange> = listOf(bassDb.indices), heard: DjTrainedEar.Heard? = null): Pulse? {
        val n = minOf(allDb.size, bassDb.size, highDb.size)
        if (n < MIN_HOPS || hopMs <= 0.0) return null
        if (heard != null) return heard.pulse(spans, n, hopMs)
        fun find(all: FloatArray, bass: FloatArray, high: FloatArray, span: IntRange): Beat? {
            val from = span.first.coerceIn(0, n)
            val to = (span.last + 1).coerceIn(from, n)
            fun part(x: FloatArray) = x.copyOfRange(from, to)
            return analyse(part(bass), hopMs = hopMs, allDb = part(all), highDb = part(high))
                ?.let { Beat(it.bpm, it.firstBeatMs + from * hopMs, it.bar, it.confidence) }
        }
        val steady = spans.firstNotNullOfOrNull { find(allDb, bassDb, highDb, it) }
        val bent = DjBend.follow(strokes(allDb, onsets(bassDb, n), highDb, n), hopMs)?.let { bend ->
            val all = bend.even(allDb)
            val bass = bend.even(bassDb)
            val high = bend.even(highDb)
            val beat = find(all, bass, high, spans.first()) ?: return@let null
            val least = if (steady == null) 0.0 else BETTER * strength(allDb, bassDb, highDb, hopMs, steady.bpm)
            if (strength(all, bass, high, hopMs, beat.bpm) >= least) Pulse(beat, bend) else null
        }
        return bent ?: steady?.let { Pulse(it, null) }
    }

    /**
     * Row 2393: [analyse], for a song that may be played by hand: its tempo and its beats are then those of the end where it is mixed,
     * the first ones or, with [tail], those before the end of its music ([Beat.firstBeatMs] is the last of them), or before, when it
     * goes down by itself and is left sooner (row 2392).
     */
    fun atEdge(bassDb: FloatArray, hopMs: Double, allDb: FloatArray?, highDb: FloatArray?, tail: Boolean, heard: DjTrainedEar.Heard? = null): Beat? {
        if (allDb == null || highDb == null || allDb.size < bassDb.size || highDb.size < bassDb.size) return analyse(bassDb, hopMs = hopMs)
        val pulse = pulse(allDb, bassDb, highDb, hopMs, heard = heard) ?: return null
        val beat = pulse.beat
        val bend = pulse.bend ?: return beat
        if (!tail) return Beat(bend.bpm(beat.bpm, beat.firstBeatMs, beat.firstBeatMs + 2.0 * HALF_MIX_MS), bend.real(beat.firstBeatMs), beat.bar, beat.confidence, bent = true)
        val music = (bassDb.size - DjEdgeAnalysis.relativeTailHops(allDb, bassDb.size)) * hopMs
        val falls = DjEdgeAnalysis.fallsHop(allDb, bassDb.size)
        val left = if (falls < 0) music else falls * hopMs + LEFT_AFTER_MS
        val until = min(max(left, music - DjMixPlanning.FALLS_MOST_MS), music)
        val step = 60_000.0 / beat.bpm * (if (beat.bar) 4 else 1)
        val last = beat.firstBeatMs + floor((until - beat.firstBeatMs) / step) * step
        return Beat(bend.bpm(beat.bpm, until - 2.0 * HALF_MIX_MS, until), bend.real(last), beat.bar, beat.confidence, bent = true)
    }

    /** Row 2393: half of a mix, about: the tempo of a song played by hand is that of where it is mixed. */
    const val HALF_MIX_MS = 8_000.0

    /** Row 2392: how long after a song starts to go down by itself its mix is over, about. */
    private const val LEFT_AFTER_MS = (1.0 - DjMixPlanning.FALLS_AT) * 2.0 * HALF_MIX_MS

    /** Row 2391: how far the strokes of a stretch that fall every [bpm], wherever that is, stand out from the rest; 0 = too short. */
    fun strength(allDb: FloatArray, bassDb: FloatArray, highDb: FloatArray, hopMs: Double, bpm: Double): Double {
        val n = minOf(allDb.size, bassDb.size, highDb.size)
        if (n < MIN_HOPS || bpm <= 0.0 || hopMs <= 0.0) return 0.0
        val all = onsets(allDb, n)
        val bass = onsets(bassDb, n)
        val high = onsets(highDb, n)
        val period = 60_000.0 / bpm / hopMs
        return refine(DoubleArray(n) { all[it] + bass[it] + high[it] }, 0, n, period * (1.0 - STRENGTH_NEAR), period * (1.0 + STRENGTH_NEAR))?.peakRatio ?: 0.0
    }

    private const val STRENGTH_NEAR = 0.004

    /** Row 2391: from this [strength] on, a stretch without a clear beat of its own still keeps that of another part of the song. */
    const val KEEPS_LEAST = 1.4

    /** Row 2391: two beats of one song that cannot both be right: one was read at two thirds or three quarters. */
    fun clash(a: Double, b: Double): Boolean {
        val ratio = max(a, b) / minOf(a, b)
        return listOf(1.5, 4.0 / 3.0).any { abs(ratio / it - 1.0) < 0.02 }
    }

    /** How much a level rises from one hop to the next: kicks, bass notes and strokes. */
    private fun onsets(db: FloatArray, n: Int): DoubleArray {
        val raw = DoubleArray(n)
        for (i in 1 until n) {
            raw[i] = max(0.0, max(db[i].toDouble(), FLOOR_DB) - max(db[i - 1].toDouble(), FLOOR_DB))
        }
        return smooth(raw)
    }

    /** Row 2393: how much stronger the drums must be half a beat away for that to be the beat. */
    private const val OFF_BEAT = 1.05

    /** [strokes]: those of all the drums, which say on which side of a half beat a syncopated bass is. */
    private fun find(onset: DoubleArray, strokes: DoubleArray?, bassDb: FloatArray, n: Int, hopMs: Double): Beat? {
        val lagMin = floor(60_000.0 / MAX_BPM / hopMs).toInt().coerceAtLeast(2)
        val lagMax = (60_000.0 / MIN_BPM / hopMs).toInt() + 1
        if (lagMax * 8 > n) return null
        val mean = onset.average()
        var bestLag = -1
        var bestAcf = 0.0
        fun acf(lag: Int): Double {
            var acc = 0.0
            for (i in 0 until n - lag) acc += (onset[i] - mean) * (onset[i + lag] - mean)
            return acc / (n - lag)
        }
        for (lag in lagMin..lagMax) {
            val acc = acf(lag) + acf(2 * lag) + acf(4 * lag) // row 2101: the beat, the half bar, the bar
            if (acc > bestAcf) {
                bestAcf = acc
                bestLag = lag
            }
        }
        if (bestLag < 0) return null
        val whole = refine(onset, 0, n, bestLag - 1.0, bestLag + 1.0) ?: return null
        if (whole.peakRatio < MIN_PEAK_RATIO) return null
        // Steady: each half on its own finds the same period.
        val span = whole.period * HALF_SEARCH
        val a = refine(onset, 0, n / 2, whole.period - span, whole.period + span) ?: return null
        val b = refine(onset, n / 2, n, whole.period - span, whole.period + span) ?: return null
        if (abs(a.period - b.period) / whole.period > MAX_HALF_DRIFT) return null
        var phase = whole.phase
        if (strokes != null) {
            fun near(at: Double) = (-2..2).maxOf { comb(strokes, 0, n, whole.period, at + it) }
            val other = (phase + whole.period / 2.0).mod(whole.period)
            if (near(other) > OFF_BEAT * near(phase)) phase = other
        }
        // Downbeat: the beat of the bar with the most bass.
        val energy = DoubleArray(4)
        var k = 0
        while (true) {
            val x = phase + k * whole.period
            if (x >= n - 1) break
            val i = x.toInt()
            energy[k % 4] += 10.0.pow(max(bassDb[i].toDouble(), bassDb[i + 1].toDouble()) / 10.0)
            k++
        }
        var top = 0
        for (m in 1 until 4) if (energy[m] > energy[top]) top = m
        var second = 0.0
        for (m in 0 until 4) if (m != top) second = max(second, energy[m])
        val bar = energy[top] >= BAR_MARGIN * second
        val first = phase + (if (bar) top else 0) * whole.period
        return Beat(
            bpm = 60_000.0 / (whole.period * hopMs),
            firstBeatMs = first * hopMs,
            bar = bar,
            confidence = whole.peakRatio,
        )
    }

    /** Row 2101: [x] smoothed by a Gaussian of half-width [SMOOTH_HOPS] (the ends held). */
    private fun smooth(x: DoubleArray): DoubleArray {
        val sigma = SMOOTH_HOPS / 2.0
        val w = DoubleArray(2 * SMOOTH_HOPS + 1) { val d = (it - SMOOTH_HOPS) / sigma; exp(-0.5 * d * d) }
        val total = w.sum()
        return DoubleArray(x.size) { i ->
            var acc = 0.0
            for (j in -SMOOTH_HOPS..SMOOTH_HOPS) acc += x[(i + j).coerceIn(0, x.size - 1)] * w[j + SMOOTH_HOPS]
            acc / total
        }
    }

    private class Fit(val period: Double, val phase: Double, val peakRatio: Double)

    /** The comb's best period in [lo]..[hi] hops and phase over onsets [from, to): coarse, then fine. */
    private fun refine(onset: DoubleArray, from: Int, to: Int, lo: Double, hi: Double): Fit? {
        var best: Fit? = null
        var bestScore = -1.0
        var p = lo
        while (p <= hi) {
            var sum = 0.0
            var count = 0
            var phi = 0.0
            var top = -1.0
            var topPhi = 0.0
            while (phi < p) {
                val s = comb(onset, from, to, p, phi)
                sum += s
                count++
                if (s > top) {
                    top = s
                    topPhi = phi
                }
                phi += 1.0
            }
            if (top > bestScore && count > 0) {
                bestScore = top
                best = Fit(p, topPhi, if (sum > 0.0) top / (sum / count) else 0.0)
            }
            p += 0.05
        }
        val coarse = best ?: return null
        var fineScore = -1.0
        var fineP = coarse.period
        var finePhi = coarse.phase
        var dp = -0.05
        while (dp <= 0.05 + 1e-9) {
            var dphi = -1.0
            while (dphi <= 1.0 + 1e-9) {
                val s = comb(onset, from, to, coarse.period + dp, coarse.phase + dphi)
                if (s > fineScore) {
                    fineScore = s
                    fineP = coarse.period + dp
                    finePhi = coarse.phase + dphi
                }
                dphi += 0.1
            }
            dp += 0.005
        }
        while (finePhi < 0.0) finePhi += fineP
        while (finePhi >= fineP) finePhi -= fineP
        return Fit(fineP, finePhi, coarse.peakRatio)
    }

    /** Mean onset strength on a pulse every [period] hops from [phase] (relative to [from]), linearly interpolated. */
    private fun comb(onset: DoubleArray, from: Int, to: Int, period: Double, phase: Double): Double {
        var x = from + phase
        while (x < from) x += period
        var sum = 0.0
        var count = 0
        while (x < to - 1) {
            val i = x.toInt()
            val f = x - i
            sum += onset[i] * (1.0 - f) + onset[i + 1] * f
            count++
            x += period
        }
        return if (count > 0) sum / count else 0.0
    }
}

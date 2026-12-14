/*
 * storageKey and MIN_COVERAGE are adapted from Levyra-deepsound (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643,
 * app/src/main/java/com/luc4n3x/levyra/player/waveseek/WaveSeekStore.kt (waveSeekStorageKey) and WaveSeekCapture.kt
 * (MINIMUM_COVERAGE). Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * The rest is Aura's (registry row 1201). See THIRD-PARTY-NOTICES.md.
 */
package iad1tya.echo.music.playback.waveseek

import androidx.media3.common.C
import java.util.Base64

/**
 * Registry row 1201: the pure decisions of the waveform bar, for the JVM tests — how a capture becomes the envelope the bar
 * draws, when it is complete enough to keep, which capture belongs to the song on screen, and the cache key.
 */
object WaveSeekRules {

    /** Levyra keeps a capture once 98.5 % of it was heard; the owner asked for «about 98 %». */
    const val MIN_COVERAGE = 0.98f

    /** A capture with sound more than 2 s past the song's end is another song's (or two songs'), never this one's. */
    const val OVERRUN_BINS = 8

    /** The sink runs ahead of the playback clock by its buffer; 30 s is far more than any AudioTrack holds. */
    private const val AHEAD_WINDOW_MS = 30_000L
    private const val BEHIND_WINDOW_MS = 2_000L

    /** The sink is fed ahead of the end, so a retiring player may already hold the next entry's first seconds. */
    private const val NEXT_SONG_OPENING_US = 10_000_000L

    /** The silence detector only learns intros of 1..20 s; a longer "intro" is not trusted as silence. */
    const val MAX_LEAD_SILENCE_MS = 20_000L

    /** [retiringCapture]'s answers. */
    const val NONE = -1
    const val CURRENT = 0
    const val PREVIOUS = 1

    /**
     * True when a capture's newest audio is within the first seconds of a song: the stream a player has just moved to (or,
     * on a player retired at the end of its song, the next queue entry's opening, fed ahead).
     */
    fun isNextSongOpening(lastPositionUs: Long): Boolean =
        lastPositionUs != C.TIME_UNSET && lastPositionUs in 0..NEXT_SONG_OPENING_US

    /**
     * Natural end (AUTO / REPEAT) of a player's song: the previous capture is that song only when the two captures are
     * CONSECUTIVE streams (nothing reached the sink between them) and the newest one is just the next song's opening.
     * Anything else — a stream with nothing heard in between, a newest stream already well in — and nothing is kept.
     */
    fun finishedOnNaturalEnd(previousStream: Long, currentStream: Long, currentLastUs: Long): Boolean =
        previousStream > 0L && currentStream == previousStream + 1 &&
            (currentLastUs == C.TIME_UNSET || isNextSongOpening(currentLastUs))

    /**
     * A crossfade's outgoing player, parked at the end of its song at [positionMs]: which capture is that song. The newest
     * one, when its audio is where that player stands; or, when the newest is just the next entry's opening fed ahead, the
     * one right before it (consecutive streams only), again only when ITS audio is where the player stands. Else [NONE].
     */
    fun retiringCapture(
        currentStream: Long, currentLastUs: Long, currentMaxBin: Int,
        previousStream: Long, previousLastUs: Long, previousMaxBin: Int,
        positionMs: Long, durationMs: Long,
    ): Int {
        if (currentStream > 0L && matchesPlayback(currentLastUs, currentMaxBin, positionMs, durationMs)) {
            // The next entry's opening can only "match" a player that is itself in its first seconds: then it is no
            // song heard to its end anyway, and the 98 % rule drops it.
            return CURRENT
        }
        if (previousStream > 0L && currentStream == previousStream + 1 && isNextSongOpening(currentLastUs) &&
            matchesPlayback(previousLastUs, previousMaxBin, positionMs, durationMs)
        ) {
            return PREVIOUS
        }
        return NONE
    }

    /**
     * The capture the bar shows live for the song the player is on, at [positionMs] (review 2 of row 1201). The newest one
     * when its audio is where the player stands. The one before it only while the player is still on THAT song: the newest
     * is just the next entry's opening fed ahead (consecutive streams) and the older one was fed to its song's end. Right
     * after a skip the newest capture is still empty and the older one is the song left behind: [NONE], a flat bar.
     */
    fun liveCapture(
        currentStream: Long, currentLastUs: Long, currentMaxBin: Int,
        previousStream: Long, previousLastUs: Long, previousMaxBin: Int,
        positionMs: Long, durationMs: Long,
    ): Int {
        val pick = retiringCapture(
            currentStream, currentLastUs, currentMaxBin, previousStream, previousLastUs, previousMaxBin, positionMs, durationMs,
        )
        if (pick == PREVIOUS && previousLastUs / 1_000L < durationMs - BEHIND_WINDOW_MS) return NONE
        return pick
    }

    /**
     * The duration of the queue entry of [mediaId] that just ended, or 0 (review 2 of row 1201): the entry at [endedIndex]
     * first (the one the song ended in), then the first entry of that song whose duration is known. An entry never prepared
     * (the same song earlier in the queue) has no duration yet ([C.TIME_UNSET]) and is passed over.
     */
    fun endedEntryDurationMs(count: Int, endedIndex: Int, mediaId: String, idAt: (Int) -> String?, durationMsAt: (Int) -> Long): Long {
        fun known(i: Int): Long {
            if (idAt(i) != mediaId) return 0L
            val d = durationMsAt(i)
            return if (d == C.TIME_UNSET || d <= 0L) 0L else d
        }
        if (endedIndex in 0 until count) known(endedIndex).let { if (it > 0L) return it }
        for (i in 0 until count) known(i).let { if (it > 0L) return it }
        return 0L
    }

    /** Grid slices that cover [durationMs]. */
    fun binCount(durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        val us = durationMs * 1_000L
        return ((us + WaveSeekBins.BIN_US - 1) / WaveSeekBins.BIN_US).toInt()
    }

    /** Fraction of the song's slices heard. A song longer than the grid can never reach [MIN_COVERAGE]. */
    fun coverage(peaks: ByteArray, durationMs: Long): Float = coverage(peaks, 0, binCount(durationMs))

    /** Fraction of the slices in [from, to) heard; slices past the grid count as not heard. */
    fun coverage(peaks: ByteArray, from: Int, to: Int): Float {
        if (to <= from) return 0f
        var heard = 0
        for (i in maxOf(from, 0) until minOf(to, peaks.size)) if (peaks[i].toInt() != 0) heard++
        return heard.toFloat() / (to - from)
    }

    /** The last slice heard in a copied capture, or -1. */
    fun lastHeardBin(peaks: ByteArray): Int {
        for (i in peaks.indices.reversed()) if (peaks[i].toInt() != 0) return i
        return -1
    }

    /** True when a capture holds sound past this song's end: it cannot be this song's. */
    fun overruns(maxBin: Int, durationMs: Long): Boolean = maxBin >= binCount(durationMs) + OVERRUN_BINS

    /**
     * The slices [from, to) that are the song's known silent head and tail: whole slices inside the first [leadSilenceMs]
     * (at most [MAX_LEAD_SILENCE_MS]) and inside the last [tailSilenceMs] (at most half the song, as the crossfade's own
     * tail memory). Returned as (head end, tail start).
     */
    fun silentEdges(durationMs: Long, leadSilenceMs: Long, tailSilenceMs: Long): Pair<Int, Int> {
        val n = binCount(durationMs)
        if (n <= 0) return 0 to 0
        val leadMs = leadSilenceMs.coerceIn(0L, minOf(MAX_LEAD_SILENCE_MS, durationMs / 2))
        val tailMs = tailSilenceMs.coerceIn(0L, durationMs / 2)
        val headEnd = (leadMs * 1_000L / WaveSeekBins.BIN_US).toInt().coerceIn(0, n)
        val tailStartUs = (durationMs - tailMs) * 1_000L
        val tailStart = ((tailStartUs + WaveSeekBins.BIN_US - 1) / WaveSeekBins.BIN_US).toInt().coerceIn(headEnd, n)
        return headEnd to tailStart
    }

    /**
     * The envelope to KEEP: only once [MIN_COVERAGE] of the song was heard; the few gaps are filled Levyra's way. The song's
     * known silent head and tail ([silentEdges]: the crossfade never plays a silent tail) are left out of that count, and
     * what of them was not heard is drawn as silence (flat bars). [peaks] is not modified.
     */
    fun completeEnvelope(
        peaks: ByteArray,
        maxBin: Int,
        durationMs: Long,
        leadSilenceMs: Long = 0L,
        tailSilenceMs: Long = 0L,
    ): WaveSeekEnvelope? {
        if (durationMs <= 0L || overruns(maxBin, durationMs)) return null
        val n = binCount(durationMs)
        val (headEnd, tailStart) = silentEdges(durationMs, leadSilenceMs, tailSilenceMs)
        if (coverage(peaks, headEnd, tailStart) < MIN_COVERAGE) return null
        val filled = peaks.copyOf()
        val silent = WaveSeekBins.quantize(0f).toByte()
        for (i in (0 until headEnd) + (tailStart until n)) {
            if (i < filled.size && filled[i].toInt() == 0) filled[i] = silent
        }
        val (bucketPeaks, heard) = bucketPeaks(filled, n)
        return WaveSeekEnvelope.measured(WaveSeekEnvelope.filledPeaks(bucketPeaks, heard))
    }

    /** The envelope to SHOW while the song plays the first time: what was heard, flat ([WaveSeekEnvelope.RESTING]) elsewhere. */
    fun liveEnvelope(peaks: ByteArray, maxBin: Int, durationMs: Long): WaveSeekEnvelope? {
        if (durationMs <= 0L || maxBin < 0 || overruns(maxBin, durationMs)) return null
        return WaveSeekEnvelope.measured(bucketPeaks(peaks, binCount(durationMs)).first)
    }

    /** Per-bucket peak (0..1) and whether any slice of the bucket was heard. */
    fun bucketPeaks(peaks: ByteArray, binCount: Int): Pair<FloatArray, BooleanArray> {
        val buckets = WaveSeekEnvelope.BUCKETS
        val out = FloatArray(buckets)
        val heard = BooleanArray(buckets)
        if (binCount <= 0) return out to heard
        for (b in 0 until buckets) {
            val start = (b.toLong() * binCount / buckets).toInt()
            val end = (((b + 1).toLong() * binCount + buckets - 1) / buckets).toInt().coerceAtLeast(start + 1)
            var peak = 0f
            var any = false
            for (i in start until minOf(end, peaks.size)) {
                val level = WaveSeekBins.level(peaks[i])
                if (level >= 0f) {
                    any = true
                    if (level > peak) peak = level
                }
            }
            out[b] = peak
            heard[b] = any
        }
        return out to heard
    }

    /**
     * Is this capture the song the player is playing at [positionMs]? Its newest audio must sit at or just ahead of the
     * playhead (the sink is fed ahead of the clock) and it must not run past the song. Two songs that both covered the
     * opening seconds are told apart by where each one's newest audio is.
     */
    fun matchesPlayback(lastPositionUs: Long, maxBin: Int, positionMs: Long, durationMs: Long): Boolean {
        if (lastPositionUs == C.TIME_UNSET || durationMs <= 0L || positionMs < 0L) return false
        if (overruns(maxBin, durationMs)) return false
        val lastMs = lastPositionUs / 1_000L
        return lastMs >= positionMs - BEHIND_WINDOW_MS && lastMs <= positionMs + AHEAD_WINDOW_MS
    }

    /**
     * Cache key, Levyra's shape with the duration in whole SECONDS: a download and the stream of the same song can differ by
     * a few milliseconds, and the same song must find its envelope either way. Null when there is nothing to key.
     */
    fun storageKey(mediaId: String?, durationMs: Long): String? {
        val cleanId = mediaId?.trim().orEmpty()
        if (cleanId.isBlank() || durationMs <= 0L) return null
        val encodedId = Base64.getUrlEncoder().withoutPadding().encodeToString(cleanId.toByteArray(Charsets.UTF_8))
        return "wave-v1:${durationMs / 1_000L}:$encodedId"
    }
}

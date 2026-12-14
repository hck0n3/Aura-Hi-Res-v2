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

    /**
     * True when a capture's newest audio is within the first seconds of a song: on a player retired at the end of its song,
     * that capture is the next queue entry's opening, and the finished song is the other one. A capture that ends further
     * in is the song itself (even if it was not heard enough to keep): never swapped for an older song's capture.
     */
    fun isNextSongOpening(lastPositionUs: Long): Boolean =
        lastPositionUs != C.TIME_UNSET && lastPositionUs in 0..NEXT_SONG_OPENING_US

    /** Grid slices that cover [durationMs]. */
    fun binCount(durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        val us = durationMs * 1_000L
        return ((us + WaveSeekBins.BIN_US - 1) / WaveSeekBins.BIN_US).toInt()
    }

    /** Fraction of the song's slices heard. A song longer than the grid can never reach [MIN_COVERAGE]. */
    fun coverage(peaks: ByteArray, durationMs: Long): Float {
        val n = binCount(durationMs)
        if (n <= 0) return 0f
        var heard = 0
        for (i in 0 until minOf(n, peaks.size)) if (peaks[i].toInt() != 0) heard++
        return heard.toFloat() / n
    }

    /** The last slice heard in a copied capture, or -1. */
    fun lastHeardBin(peaks: ByteArray): Int {
        for (i in peaks.indices.reversed()) if (peaks[i].toInt() != 0) return i
        return -1
    }

    /** True when a capture holds sound past this song's end: it cannot be this song's. */
    fun overruns(maxBin: Int, durationMs: Long): Boolean = maxBin >= binCount(durationMs) + OVERRUN_BINS

    /** The envelope to KEEP: only once [MIN_COVERAGE] of the song was heard; the few gaps are filled Levyra's way. */
    fun completeEnvelope(peaks: ByteArray, maxBin: Int, durationMs: Long): WaveSeekEnvelope? {
        if (durationMs <= 0L || overruns(maxBin, durationMs)) return null
        if (coverage(peaks, durationMs) < MIN_COVERAGE) return null
        val (bucketPeaks, heard) = bucketPeaks(peaks, binCount(durationMs))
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

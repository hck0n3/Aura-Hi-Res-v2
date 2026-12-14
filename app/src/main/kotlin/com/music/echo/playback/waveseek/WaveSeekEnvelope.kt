/*
 * Adapted from Levyra-deepsound (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643,
 * app/src/main/java/com/luc4n3x/levyra/player/waveseek/WaveSeekEnvelope.kt and WaveSeekCapture.kt (filledPeaks).
 * Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * Modified for Aura Hi-Res (registry row 1201): 200 buckets instead of 512, and the gap filling takes per-bucket
 * "heard" flags instead of Levyra's capture object. See THIRD-PARTY-NOTICES.md.
 */
package iad1tya.echo.music.playback.waveseek

import java.util.Base64
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/** The waveform the bar draws: [BUCKETS] levels in [RESTING]..1, stored as one byte each. */
class WaveSeekEnvelope private constructor(
    private val frozen: FloatArray,
) {
    companion object {
        const val BUCKETS = 200
        const val RESTING = 0.12f
        private const val VERSION = 1
        private const val HEADER_BYTES = 3

        /** [samples] are raw peaks in 0..1 (any length): reduced to [BUCKETS] by peak, then shaped (sqrt) above [RESTING]. */
        fun measured(samples: FloatArray): WaveSeekEnvelope? {
            if (samples.isEmpty()) return null
            val measured = FloatArray(BUCKETS)
            for (index in measured.indices) {
                val start = floor(index.toDouble() * samples.size / BUCKETS).toInt()
                    .coerceIn(0, samples.lastIndex)
                val endExclusive = ceil((index + 1).toDouble() * samples.size / BUCKETS).toInt()
                    .coerceIn(start + 1, samples.size)
                var peak = 0f
                for (sourceIndex in start until endExclusive) {
                    val sample = samples[sourceIndex]
                    if (sample.isFinite()) {
                        peak = maxOf(peak, kotlin.math.abs(sample).coerceIn(0f, 1f))
                    }
                }
                val shaped = RESTING + (1f - RESTING) * sqrt(peak)
                measured[index] = quantize(shaped.coerceIn(RESTING, 1f))
            }
            return WaveSeekEnvelope(measured)
        }

        fun decodeFromString(encoded: String): WaveSeekEnvelope? {
            if (encoded.isBlank()) return null
            return runCatching {
                val bytes = Base64.getDecoder().decode(encoded)
                if (bytes.size != HEADER_BYTES + BUCKETS) return null
                if ((bytes[0].toInt() and 0xff) != VERSION) return null
                val count = ((bytes[1].toInt() and 0xff) shl 8) or (bytes[2].toInt() and 0xff)
                if (count != BUCKETS) return null
                val values = FloatArray(BUCKETS) { index ->
                    (bytes[HEADER_BYTES + index].toInt() and 0xff) / 255f
                }
                WaveSeekEnvelope(values)
            }.getOrNull()
        }

        /**
         * Levyra's gap filling: a bucket never heard takes the straight line between the heard buckets around it (or the
         * nearest one at either end). Used only for a capture that already covers almost the whole song.
         */
        fun filledPeaks(peaks: FloatArray, heard: BooleanArray): FloatArray {
            val result = peaks.copyOf()
            var previousObserved = -1
            var index = 0
            while (index < result.size) {
                if (heard[index]) {
                    previousObserved = index
                    index++
                    continue
                }
                val gapStart = index
                while (index < result.size && !heard[index]) index++
                val nextObserved = index.takeIf { it < result.size } ?: -1
                for (gapIndex in gapStart until index) {
                    result[gapIndex] = when {
                        previousObserved >= 0 && nextObserved >= 0 -> {
                            val fraction = (gapIndex - previousObserved).toFloat() /
                                (nextObserved - previousObserved).toFloat()
                            result[previousObserved] +
                                (result[nextObserved] - result[previousObserved]) * fraction
                        }
                        previousObserved >= 0 -> result[previousObserved]
                        nextObserved >= 0 -> result[nextObserved]
                        else -> 0f
                    }
                }
            }
            return result
        }

        private fun quantize(value: Float): Float =
            (value * 255f).toInt().coerceIn(0, 255) / 255f
    }

    /** A copy of the [BUCKETS] levels. */
    fun levels(): FloatArray = frozen.copyOf()

    fun encodeToString(): String {
        val bytes = ByteArray(HEADER_BYTES + frozen.size)
        bytes[0] = VERSION.toByte()
        bytes[1] = ((frozen.size ushr 8) and 0xff).toByte()
        bytes[2] = (frozen.size and 0xff).toByte()
        frozen.forEachIndexed { index, value ->
            bytes[HEADER_BYTES + index] = (value.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }
        return Base64.getEncoder().encodeToString(bytes)
    }
}

/**
 * Levyra's `bars(count)`, on any level array: [count] bars for the width the bar has. Fewer bars than levels take the peak
 * of their span (a loud moment never disappears); more bars interpolate.
 */
fun waveSeekBars(levels: FloatArray, count: Int): FloatArray = when {
    count <= 0 || levels.isEmpty() -> FloatArray(0)
    count == levels.size -> levels.copyOf()
    count < levels.size -> FloatArray(count) { index ->
        val start = floor(index.toDouble() * levels.size / count).toInt()
            .coerceIn(0, levels.lastIndex)
        val endExclusive = ceil((index + 1).toDouble() * levels.size / count).toInt()
            .coerceIn(start + 1, levels.size)
        var peak = WaveSeekEnvelope.RESTING
        for (sourceIndex in start until endExclusive) {
            peak = maxOf(peak, levels[sourceIndex])
        }
        peak
    }
    else ->FloatArray(count) { index ->
        val position = index.toDouble() * (levels.size - 1) / (count - 1)
        val left = floor(position).toInt()
        val right = ceil(position).toInt().coerceAtMost(levels.lastIndex)
        val fraction = (position - left).toFloat()
        levels[left] + (levels[right] - levels[left]) * fraction
    }
}

package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjOutStyle
import kotlin.math.pow

/** Row 1470: the pure decisions of DjMixEngine.kt, kept apart for unit tests. */
internal object DjMixPlanning {
    /** A lead silence shorter than this is not worth a seek. */
    const val MIN_LEAD_SKIP_MS = 300L

    /** The seek stops this much before the first sound, so the song's first transient is never touched. */
    const val LEAD_SAFETY_MS = 100L

    /** The tail measure starts this long before the fade, so it sees enough of the song to know its level. */
    const val TAIL_ARM_LEAD_MS = 40_000L

    /**
     * Row 1474: the processors run at most about this far ahead of what is heard, so a real end-of-stream has seen at
     * least (what was left to hear when armed) − this. Less is media3 draining the chain for a speed change mid-song.
     */
    const val TAIL_AHEAD_SLACK_MS = 5_000L

    /** Where the incoming song starts for a measured lead silence ([leadMs] -1 = not measured). */
    fun incomingStartMs(leadMs: Long): Long =
        if (leadMs >= MIN_LEAD_SKIP_MS) (leadMs - LEAD_SAFETY_MS).coerceAtMost(DjAudioProbe.MAX_LEAD_SECONDS * 1_000L) else 0L

    /**
     * The tail the crossfade anchors to: the exact silent tail, or the measured music end when that is longer. Row 1476:
     * without an exact reading ([trailingUs] -1) the music end alone is kept only when it is not shorter than the tail
     * already learned for this song ([storedHintMs], 0 = none) — otherwise the memory would flip between the two on
     * every play; -1 then leaves the memory as it is.
     */
    fun anchoredTailUs(trailingUs: Long, relTailMs: Long, storedHintMs: Long): Long = when {
        relTailMs < 0L -> trailingUs
        trailingUs >= 0L -> maxOf(trailingUs, relTailMs * 1_000L)
        relTailMs >= storedHintMs -> relTailMs * 1_000L
        else -> -1L
    }

    /**
     * Row 1479: the incoming song may be stretched only when it is known to play through media3's int16 chain anyway
     * ([hiResA] 0: 16-bit, at most 48 kHz, not on a float route) and «Procesado en 32 bits» is off ([float32Processing]):
     * a stretch would move a float or hi-res song to the 16-bit chain for its whole length.
     */
    fun stretchAllowedFormat(hiResA: Int, float32Processing: Boolean): Boolean = hiResA == 0 && !float32Processing

    /** Row 1480: a queue item's duration is in whole seconds; this covers its rounding. */
    const val ITEM_DURATION_TOLERANCE_MS = 1_500L

    /**
     * Row 1480: the lead silence measured for a song applies only to the same stream — its measured duration
     * [learntMs] against the queue item's [itemSeconds] (whole seconds); either unknown never matches.
     */
    fun sameStream(learntMs: Long, itemSeconds: Int?): Boolean =
        learntMs > 0L && itemSeconds != null && itemSeconds > 0 &&
            kotlin.math.abs(learntMs - itemSeconds * 1_000L) <= ITEM_DURATION_TOLERANCE_MS

    /** Row 1475: under this, a trailing silence read on a player whose speed the engine changed is a drain artefact. */
    const val DRAINED_TRAILING_MAX_US = 2_000_000L

    /**
     * Row 1475: true when the exact trailing silence [trailingUs] must be ignored — the engine changed this song's speed
     * ([speedChanged]: each change drains media3's chain to a mid-song end of stream, where the detector reads about 0),
     * the reading is short, and no measured music end ([relTailMs], -1 = none) backs it.
     */
    fun drainedTrailing(speedChanged: Boolean, trailingUs: Long, relTailMs: Long): Boolean =
        speedChanged && trailingUs in 0L until DRAINED_TRAILING_MAX_US && relTailMs < 0L

    /** Row 1472: a louder incoming song is trimmed by at most this much during the blend. */
    const val MAX_TRIM_DB = 6f

    /** Row 1472: a difference smaller than this is left alone (loudness values are not that exact). */
    const val MIN_TRIM_DB = 1f

    /**
     * Row 1472 (punto 3): how much quieter the incoming song enters so it matches the outgoing one — only when nothing
     * else levels them ([levelled]: Volumen seguro, which brings every song to the same reference, row 912) and both
     * loudness values are real ([unknownDb] is the app's guess for a song without one). Attenuate-only: never louder than
     * the song itself, so never a clip. YouTube convention: a higher value is a louder song.
     */
    fun incomingTrimDb(outLoudnessDb: Double?, inLoudnessDb: Double?, levelled: Boolean, unknownDb: Double): Float {
        if (levelled || outLoudnessDb == null || inLoudnessDb == null) return 0f
        if (outLoudnessDb == unknownDb || inLoudnessDb == unknownDb) return 0f
        val louder = (inLoudnessDb - outLoudnessDb).toFloat()
        return if (louder < MIN_TRIM_DB) 0f else -louder.coerceAtMost(MAX_TRIM_DB)
    }

    /**
     * Row 1472: the incoming song's extra gain at its own fade progress [p]: the full trim while the two songs share the
     * blend, then eased back to 0 dB by its end, so the song settles at its own level without a step.
     */
    fun trimGain(trimDb: Float, p: Float): Float {
        if (trimDb >= 0f) return 1f
        val ease = DjMixCurves.smoothstep((p - 0.5f) / 0.5f)
        return 10f.pow(trimDb * (1f - ease) / 20f)
    }

    /** Row 1473: the echo-out delay without a known tempo (an eighth-note-ish slap that suits most tempos). */
    const val ECHO_FIXED_MS = 375

    /**
     * Row 1473 (punto 5): the echo-out delay — three quarters of a beat for a confident tempo [bpm] (a dotted eighth,
     * the classic DJ echo, so the repeats fall on the groove), else [ECHO_FIXED_MS]. Always within the echo's delay line.
     */
    fun echoDelayMs(bpm: Float): Int {
        if (bpm < 60f || bpm > 200f) return ECHO_FIXED_MS
        return (45_000f / bpm).toInt().coerceIn(DjMixCurves.ECHO_MIN_MS, DjMixCurves.ECHO_MAX_MS)
    }
}

/**
 * Row 1587: the outgoing style of each DJ transition, in memory only. A shuffled cycle of every [DjOutStyle], never the
 * one of the transition before; an abrupt ending always leaves on an echo (row 1473); on an energetic song (a measured
 * tempo of at least [ENERGETIC_BPM]) the clean mix waits for a calmer one. [random] is injected for the tests.
 */
internal class DjStyleRotation(private val random: kotlin.random.Random = kotlin.random.Random.Default) {
    private val bag = ArrayList<DjOutStyle>()
    var last: DjOutStyle? = null
        private set

    fun next(hardEnding: Boolean, energetic: Boolean): DjOutStyle {
        fun ok(s: DjOutStyle) = s != last && (!hardEnding || s.echo) && !(energetic && s == DjOutStyle.CLEAN)
        var pick = bag.firstOrNull { ok(it) }
        if (pick == null) {
            bag.clear()
            bag.addAll(DjOutStyle.values().toList().shuffled(random))
            pick = bag.first { ok(it) }
        }
        bag.remove(pick)
        last = pick
        return pick
    }

    companion object {
        /** Design choice: from about this tempo a song reads as energetic (dance, urban, up-tempo pop). */
        const val ENERGETIC_BPM = 110.0
    }
}

/** Row 1471/1472/1473: what one natural crossfade does on top of the DJ sweep (decided once, at the swap). Row 1587: [style]. */
internal class DjFadePlan(val incomingTrimDb: Float = 0f, val echoDelayMs: Int = 0, val style: DjOutStyle = DjOutStyle.LOW_PASS) {
    fun incomingGain(p: Float): Float = DjMixPlanning.trimGain(incomingTrimDb, p)
}

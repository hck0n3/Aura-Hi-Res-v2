package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjFlavor
import iad1tya.echo.music.playback.audio.DjLive
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjMixShape
import iad1tya.echo.music.playback.audio.DjOutStyle
import kotlin.math.floor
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

    /** Row 2363: where in the mix the full song comes in after a soft start, and the least and the most given up of it. */
    const val LOUD_AT = 0.6
    const val MIN_SOFT_SKIP_MS = 5_000L
    const val MAX_SOFT_SKIP_MS = 16_500L

    /**
     * Row 2363 (owner 2026-12-31, «sí, saltarlas»): how much of a long soft start is given up after [startMs], in whole bars of
     * [bpm] (0 = no beat) so the beats still fall together: the full song ([loudMs], 0 or less = no such start) then comes in
     * where the leaving one goes, and the mix does not sink. [fadeMs] in ms of the new song.
     */
    fun softStartSkipMs(loudMs: Long, startMs: Long, fadeMs: Double, bpm: Double): Long {
        if (loudMs <= 0L) return 0L
        val more = loudMs - startMs - LOUD_AT * fadeMs
        val barMs = if (bpm > 0.0) 240_000.0 / bpm else 0.0
        val most = MAX_SOFT_SKIP_MS.toDouble()
        val whole = if (barMs > 0.0) minOf(Math.round(more / barMs).toDouble(), floor(most / barMs)) * barMs else minOf(more, most)
        return if (whole >= MIN_SOFT_SKIP_MS) Math.round(whole) else 0L
    }

    /**
     * Row 2392: how much before [triggerMs] a mix of [mixMs] starts when the leaving song goes down by itself long before its end
     * ([fallsMs], [DjTrackFactsStore.Facts.fallsZ]): that song is still whole for two thirds of it. As in Aura for PC (`plan.rs`).
     */
    fun fallsEarlierMs(triggerMs: Long, durationMs: Long, fallsMs: Long, mixMs: Long): Long {
        if (fallsMs <= 0L) return 0L
        val early = durationMs - fallsMs - (FALLS_AT * mixMs).toLong()
        return (triggerMs - early).coerceIn(0L, FALLS_MOST_MS).coerceAtMost((triggerMs - CrossfadePlanning.MIN_PREFADE_PLAY_MS).coerceAtLeast(0L))
    }

    const val FALLS_AT = 0.65
    const val FALLS_MOST_MS = 25_000L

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

    /**
     * Owner 2026-12-17: a song that starts on the main player (no crossfade brought it in) has its intro tempo and beat
     * measured there, once. Only where the measure begins on the song's first frame: a start the player flushes its audio
     * chain for and that plays at once ([flushedStart]: a skip, a tap or a new queue; an automatic advance does not
     * flush), from position 0, at natural speed, and only while its intro beats were never measured ([bpmA] < 0 or no
     * facts).
     */
    fun measureIntroOnMainPlayer(flushedStart: Boolean, positionMs: Long, naturalSpeed: Boolean, bpmA: Double?): Boolean =
        flushedStart && positionMs == 0L && naturalSpeed && (bpmA ?: -1.0) < 0.0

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
    fun incomingTrimDb(outLoudnessDb: Double?, inLoudnessDb: Double?, levelled: Boolean, unknownDb: Double, louderDb: Double? = null): Float {
        if (levelled) return 0f
        if (louderDb != null) return trimDb(louderDb) // row 2422: measured where they meet
        if (outLoudnessDb == null || inLoudnessDb == null) return 0f
        if (outLoudnessDb == unknownDb || inLoudnessDb == unknownDb) return 0f
        return trimDb(inLoudnessDb - outLoudnessDb)
    }

    private fun trimDb(louder: Double): Float = if (louder < MIN_TRIM_DB) 0f else -louder.toFloat().coerceAtMost(MAX_TRIM_DB)

    /**
     * Row 1472: the incoming song's extra gain at its own fade progress [p]: the full trim while the two songs share the
     * blend, then eased back to 0 dB by its end, so the song settles at its own level without a step.
     */
    fun trimGain(trimDb: Float, p: Float): Float {
        if (trimDb >= 0f) return 1f
        val ease = DjMixCurves.smoothstep((p - 0.5f) / 0.5f)
        return 10f.pow(trimDb * (1f - ease) / 20f)
    }

    /**
     * About how long every DJ mix at the end of a song lasts when the crossfade is shorter. Row 2364 (owner 2026-12-31, «todas
     * tienen que sonar al mismo volumen y tener la misma duración»): the same for any two songs, and it does not stretch.
     */
    const val MIX_MS = 16_000f

    /** The least a mix lasts when the user changes the song: they are waiting for the new one. */
    const val MIN_MANUAL_MIX_MS = 10_000f

    /**
     * How long the mix out of a song of [songMs] (unknown: 0 or less) lasts: whole bars of the new song at [inBpm] (or of the
     * leaving one at [outBpm], when that is not known), never much of a short song, nor of the next one ([nextMs], 0 when
     * unknown), nor less than the crossfade's [settingMs].
     */
    fun mixMs(settingMs: Float, songMs: Long, inBpm: Double = 0.0, outBpm: Double = 0.0, nextMs: Long = 0L): Float {
        val most = minOf(if (songMs > 0L) songMs / 8f else MIX_MS, if (nextMs > 0L) nextMs / 4f else MIX_MS)
        if (most < MIX_MS) return maxOf(settingMs, most)
        val bpm = if (inBpm > 0.0) inBpm else outBpm
        if (bpm !in 60.0..200.0) return maxOf(settingMs, MIX_MS)
        val barMs = 240_000.0 / bpm
        return maxOf(settingMs, (Math.round(MIX_MS / barMs) * barMs).toFloat())
    }

    /** Row 1473: the echo-out delay without a known tempo (an eighth-note-ish slap that suits most tempos). */
    const val ECHO_FIXED_MS = 375

    /**
     * Row 1473 (punto 5): the echo-out delay — three quarters of a beat for a confident tempo [bpm] (a dotted eighth,
     * the classic DJ echo, so the repeats fall on the groove), else [ECHO_FIXED_MS]. Always within the echo's delay line.
     */
    fun echoDelayMs(bpm: Float): Int = echoDelayMs(bpm, STANDARD_ECHO_BEATS)

    /** Row 2100: the echo-out delay at [beats] of the beat ([DjFlavor.echoBeats]); without a tempo, the same share of [ECHO_FIXED_MS]. */
    fun echoDelayMs(bpm: Float, beats: Float): Int {
        if (bpm < 60f || bpm > 200f) return (ECHO_FIXED_MS * beats / STANDARD_ECHO_BEATS).toInt().coerceIn(DjMixCurves.ECHO_MIN_MS, DjMixCurves.ECHO_MAX_MS)
        return (60_000f * beats / bpm).toInt().coerceIn(DjMixCurves.ECHO_MIN_MS, DjMixCurves.ECHO_MAX_MS)
    }

    /**
     * Row 2101 (owner 2026-12-22): a song's tempo for the echo and its flavour — the reading of the side that meets the mix
     * ([near]: the outgoing song's end, the incoming one's start), else the song's other reading ([far]), else 0. His beta12 log:
     * at the transition the outgoing song's end was never measured yet (it is measured as it plays out) and the incoming one's
     * start only on a later play, so 59 of 60 mixes had no tempo, though most outgoing songs had their start measured. Only
     * where the beat grid is not needed: the grid of one end does not place the other end's beats. Not for [DjPairFit]: a
     * fallback there turned almost every unknown pair into a clash and narrowed the styles (review).
     */
    fun steadyTempo(near: Double?, far: Double?): Double = when {
        (near ?: -1.0) > 0.0 -> near!!
        (far ?: -1.0) > 0.0 -> far!!
        else -> 0.0
    }

    /** Row 1473: three quarters of a beat, the dotted eighth. */
    const val STANDARD_ECHO_BEATS = 0.75f

    /** Row 1588: a loop roll only on a grid measured this close to the song's end (a tempo drifts over minutes). */
    const val ROLL_GRID_REACH_MS = 30_000.0

    /**
     * Row 1588 (loop roll): the beat it starts on, in the outgoing song's media ms, or null when none fits — the first beat
     * of the grid ([anchorMs], the last beat before the end, every [beatMs] before it) at or past [DjMixCurves.LOOP_ROLL_AT]
     * of the outgoing fade ([positionMs] + that share of [durOutMs]), with room for the captured beat and the 2.5-beat roll
     * before the song ends ([durationMs]) and within [ROLL_GRID_REACH_MS] of it.
     */
    fun loopRollStartMs(positionMs: Long, durOutMs: Long, anchorMs: Double, beatMs: Double, durationMs: Long): Double? {
        if (beatMs <= 0.0 || durationMs <= 0L) return null
        val desired = positionMs + DjMixCurves.LOOP_ROLL_AT * durOutMs
        if (anchorMs < desired) return null
        val b = anchorMs - kotlin.math.floor((anchorMs - desired) / beatMs) * beatMs
        if (b + ROLL_SPAN_BEATS * beatMs > durationMs) return null
        if (durationMs - b > ROLL_GRID_REACH_MS) return null
        return b
    }

    /** Row 1588: the captured beat plus its 2.5 beats of repeats. */
    const val ROLL_SPAN_BEATS = 3.5
}

/** Row 2391: how «DJ Pro» mixes two songs, and where in each (its own media ms) the mix starts. Its bars last what the fade really does. [beatMs]: a beat of the old one (row 2412), 0 = unknown. */
internal class DjProMix(val live: DjLive, val outStartMs: Double, val inStartMs: Double, val beatMs: Double = 0.0)

/** Row 1471/1472/1473: what one natural crossfade does on top of the DJ sweep (decided once, at the swap). Row 1587: [style]. */
internal class DjFadePlan(
    val incomingTrimDb: Float = 0f,
    /** Row 2422: how far down a louder leaving song goes to meet the new one, with «DJ Pro». */
    val outgoingDropDb: Float = 0f,
    val echoDelayMs: Int = 0,
    val style: DjOutStyle = DjOutStyle.LOW_PASS,
    /** Row 1588: a loop roll's beat (media ms of the outgoing song, -1 = none) and the beat's length. */
    val rollStartMs: Double = -1.0,
    val rollBeatMs: Double = 0.0,
    /** Row 2100: how this transition plays its effect. */
    val flavor: iad1tya.echo.music.playback.audio.DjFlavor = iad1tya.echo.music.playback.audio.DjFlavor.STANDARD,
    /** Row 2312: the leaving song's beat for [DjOutStyle.GATE], 0 = unknown, and one of its beats in media ms, NaN = unknown. */
    val beatMs: Double = 0.0,
    val beatMediaMs: Double = Double.NaN,
    /** Row 2317: between the repeats of a tape echo, and the new song's beat in its own time (0 = unknown). */
    val tapeMs: Double = 375.0,
    val inBeatMs: Double = 0.0,
    /** Row 2338: the two beats cannot meet: the new song's waits for the old one's to leave ([DjMixShape.apart]). */
    val apart: Boolean = false,
    /** Row 2391: this mix is one of «DJ Pro». */
    val live: DjProMix? = null,
    /** Row 2398: one of the two is soft music, or nobody knows: [DjOutStyle.AIR] and [DjOutStyle.SWIRL] take less. */
    val gentle: Boolean = false,
    /** Row 2405: how long the new song plays unheard before the mix. */
    val leadMs: Long = 0L,
) {
    /**
     * Row 2312: the volumes of this mix ([DjMixShape]), [durOut] long and starting at [positionMs] of the leaving song, or null
     * for the crossfade's own: also when the song has less left than the new one needs to rise ([durIn]).
     */
    fun shape(durOut: Long, durIn: Long, positionMs: Long, fading: Boolean = false): DjMixShape? {
        if (durOut < DjMixShape.MIN_OVERLAP * durIn) return null
        val fxEnd = when (style) {
            DjOutStyle.TAPE_STOP -> DjMixCurves.TAPE_STOP_AT * durOut + DjFlavor.tapeStopMs(DjFlavor.fit(flavor, durOut)).toDouble()
            DjOutStyle.LOOP_ROLL -> rollStartMs - positionMs + DjMixPlanning.ROLL_SPAN_BEATS * rollBeatMs
            else -> 0.0
        }
        val brakeEnd = (fxEnd / durOut).toFloat()
        val latest = if (fading) DjMixShape.FADED else 1f // row 2343: one that fades away by itself leaves room sooner
        val plain = DjMixShape.of(style, durOut, fxEnd)?.copy(voiceAt = DjMixShape.voiceGone(style, brakeEnd).coerceAtMost(latest)) // row 2343
        return if (apart) plain?.apart(DjMixShape.drumsGone(style, brakeEnd).coerceAtMost(latest)) else plain
    }

    fun incomingGain(p: Float): Float = DjMixPlanning.trimGain(incomingTrimDb, p)

    /** Row 2422: so that nothing falls when the new song is left alone. It is not turned up instead: most songs already go as far as they can. */
    fun outgoingGain(p: Float): Float = live?.let { 10.0.pow(outgoingDropDb * it.live.dropped(p) / 20.0).toFloat() } ?: 1f
}

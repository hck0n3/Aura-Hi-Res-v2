package iad1tya.echo.music.playback.audio

/**
 * Row 2100 (owner 2026-12-22, «verifica los efectos de las transiciones DJ, porque los siento repetitivos»). His log (beta12, 60
 * transitions) showed the picker spreading the styles evenly and never repeating one twice in a row, but each style sounded the
 * same every time: the echo always 375 ms with the same repeats (59 of 60 pairs had no steady tempo), the same room for the
 * reverb and the same brake for the tape stop. A DJ plays the same effect differently each time (the delay division, the
 * feedback, the room, how hard the brake). Each transition now carries one of three flavours of its style, never the one that
 * style had the last time. Design choices, not measurements; [STANDARD] is the sound before this row.
 */
data class DjFlavor(
    /** The echo's delay in beats of a known tempo (without one, the same share of `DjMixPlanning.ECHO_FIXED_MS` at 3/4). */
    val echoBeats: Float,
    /** Each echo repeat against the one before. */
    val echoFeedback: Float,
    /** The reverb's room (the comb feedback of [DjReverb]): larger is a longer tail. */
    val reverbFeedback: Float,
    /** The tape stop's length against [DjMixCurves.TAPE_STOP_MS]. */
    val tapeStopScale: Float,
) {
    companion object {
        /** Short and tight: an eighth-note echo with few repeats, a small room, a quick brake. */
        val TIGHT = DjFlavor(echoBeats = 0.5f, echoFeedback = 0.35f, reverbFeedback = 0.82f, tapeStopScale = 0.75f)

        /** The sound before row 2100: a dotted-eighth echo, the row-1588 room and brake. */
        val STANDARD = DjFlavor(echoBeats = 0.75f, echoFeedback = DjMixCurves.ECHO_FEEDBACK, reverbFeedback = DjReverb.FEEDBACK, tapeStopScale = 1f)

        /** Long and deep: a quarter-note echo that trails, a hall, a slow brake. */
        val WIDE = DjFlavor(echoBeats = 1f, echoFeedback = 0.55f, reverbFeedback = 0.89f, tapeStopScale = 1.35f)

        val ALL = listOf(TIGHT, STANDARD, WIDE)

        /** The styles whose sound a flavour changes; the others always use [STANDARD]. */
        fun varies(style: DjOutStyle): Boolean =
            style == DjOutStyle.ECHO || style == DjOutStyle.LOW_PASS_ECHO || style == DjOutStyle.REVERB || style == DjOutStyle.TAPE_STOP ||
                style == DjOutStyle.TAPE_ECHO // row 2317: its delay

        /**
         * Fresh review: the tape stop starts at [DjMixCurves.TAPE_STOP_AT] of the outgoing fade ([fadeOutMs]) and never outlasts it:
         * a longer brake shrinks to the rest of the fade. Row 2313: with less room than the usual brake takes, all shrink with
         * it. Where [WIDE] has no room to be longer than [STANDARD] it plays as [TIGHT].
         */
        fun fit(flavor: DjFlavor, fadeOutMs: Long): DjFlavor {
            val share = (1f - DjMixCurves.TAPE_STOP_AT) * fadeOutMs / DjMixCurves.TAPE_STOP_MS
            // Row 2318: in a long mix the brake takes its share of it, or the song would be gone long before the end.
            val long = maxOf(1f, BRAKE_SHARE * fadeOutMs / DjMixCurves.TAPE_STOP_MS)
            if (share > 1f) return flavor.copy(tapeStopScale = minOf(flavor.tapeStopScale * long, share))
            val scale = if (flavor.tapeStopScale > 1f) TIGHT.tapeStopScale else flavor.tapeStopScale
            return flavor.copy(tapeStopScale = scale * share)
        }

        /**
         * Row 2100 review: two echo delays or two brakes closer than this share sound alike (a slow tempo clamps the long echo to
         * [DjMixCurves.ECHO_MAX_MS]; a short fade cuts the long brake). Design value, not measured.
         */
        const val SOUND_ALIKE = 1.15f

        /** Row 2318: the least a usual brake takes of the mix. Row 2359: was 0.36. */
        const val BRAKE_SHARE = 0.2f

        /** The tape stop's length for [flavor]. */
        fun tapeStopMs(flavor: DjFlavor): Int = Math.round(DjMixCurves.TAPE_STOP_MS * flavor.tapeStopScale)
    }
}

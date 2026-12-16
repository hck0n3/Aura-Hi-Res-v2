package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjAudioProbe

/** Row 1470: the pure decisions of DjMixEngine.kt, kept apart for unit tests. */
internal object DjMixPlanning {
    /** A lead silence shorter than this is not worth a seek. */
    const val MIN_LEAD_SKIP_MS = 300L

    /** The seek stops this much before the first sound, so the song's first transient is never touched. */
    const val LEAD_SAFETY_MS = 100L

    /** The tail measure starts this long before the fade, so it sees enough of the song to know its level. */
    const val TAIL_ARM_LEAD_MS = 40_000L

    /** Where the incoming song starts for a measured lead silence ([leadMs] -1 = not measured). */
    fun incomingStartMs(leadMs: Long): Long =
        if (leadMs >= MIN_LEAD_SKIP_MS) (leadMs - LEAD_SAFETY_MS).coerceAtMost(DjAudioProbe.MAX_LEAD_SECONDS * 1_000L) else 0L

    /** The tail the crossfade anchors to: the exact silent tail, or the measured music end when that is longer. */
    fun anchoredTailUs(trailingUs: Long, relTailMs: Long): Long =
        if (relTailMs >= 0L) maxOf(trailingUs, relTailMs * 1_000L) else trailingUs
}

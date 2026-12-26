package iad1tya.echo.music.playback

import kotlin.math.abs

/**
 * The numbers of the Song → Video change-over (owner 2026-12-26: no cut on phone, TV or PC). The muted video player is
 * brought in step with the song that keeps sounding, and only then the sound passes from one to the other. Row 2284.
 */
internal object VideoSeamPlanning {
    /** How far ahead of the song the video player waits for it; longer on each new try, for a slow seek. */
    const val LEAD_MS = 400L

    /** What a player is first assumed to take from play() to its first sound. */
    const val FIRST_STARTUP_MS = 60L

    /** After play(), until the audio output reports a position to be trusted. */
    const val SETTLE_MS = 400L
    const val READINGS = 5
    const val READING_EVERY_MS = 20L
    const val TRIES = 3

    /** How long a try whose seek had to load again may take to fill. */
    const val REFILL_MS = 3_000L

    /** Nobody hears this much between two copies of the same sound that cross in [FADE_STEPS] steps. */
    const val IN_STEP_MS = 15L

    /** Beyond this the two are not at the same moment of the song (a seek in between). */
    const val SAME_MOMENT_MS = 250L

    const val FADE_STEPS = 10
    const val FADE_STEP_MS = 15L

    fun leadMs(attempt: Int): Long = LEAD_MS * (attempt + 1)

    /** How long until play() so that the first sound comes out when the song reaches [meetMs]. Negative: too late. */
    fun waitMs(meetMs: Long, songMs: Long, speed: Float, startupMs: Long): Long =
        ((meetMs - songMs) / speed).toLong() - startupMs

    /** The startup time the last try showed: ahead of the song ([gapMs] > 0) means it started too early. */
    fun startupMs(assumedMs: Long, gapMs: Long, speed: Float): Long =
        (assumedMs - (gapMs / speed).toLong()).coerceIn(0L, LEAD_MS)

    fun median(gapsMs: List<Long>): Long = gapsMs.sorted()[gapsMs.size / 2]

    fun inStep(gapMs: Long): Boolean = abs(gapMs) <= IN_STEP_MS

    fun sameMoment(gapMs: Long): Boolean = abs(gapMs) <= SAME_MOMENT_MS

    /** The new player's share of the volume; the old one has the rest, so the sum never dips. */
    fun share(step: Int): Float = step.toFloat() / FADE_STEPS
}

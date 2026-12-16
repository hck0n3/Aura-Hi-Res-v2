package iad1tya.echo.music.playback.audio

/**
 * Row 1471 («Transición DJ» profesional, punto 2, «cambio de graves»): the DJ bass swap. During the blend the outgoing
 * song keeps its bass until the middle, then hands it over in a short swap to the incoming one, which held its own
 * bass back until then — the two bass lines are never at full level together («los dos bajos no chocan»).
 *
 * A low shelf at [BASS_SHELF_HZ] on each player's DJ filter ([CrossfadeDjFilterAudioProcessor.bassShelf]): 0 dB is
 * transparent, [BASS_CUT_DB] takes the bass down by 24 dB (−12 dB at the shelf frequency, the kick and bass
 * fundamentals below it). The swap is a smoothstep over [BASS_SWAP_CENTER] ± [BASS_SWAP_HALF_WIDTH] of each side's
 * own fade progress (on the default curve 4 both gains are −3 dB at 0.5): ~1 s of a 6 s fade, a bass swap, not a
 * slow fade of the bass.
 */
object DjMixCurves {
    const val BASS_SHELF_HZ = 150f
    const val BASS_CUT_DB = -24f
    const val BASS_SWAP_CENTER = 0.5f
    const val BASS_SWAP_HALF_WIDTH = 0.08f

    fun smoothstep(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Share of the bass handed over at progress [p]: 0 before the swap, 1 after it. */
    fun bassSwapShare(p: Float): Float =
        smoothstep((p - (BASS_SWAP_CENTER - BASS_SWAP_HALF_WIDTH)) / (2f * BASS_SWAP_HALF_WIDTH))

    /** The outgoing song's bass shelf at its own fade progress [p]: full bass, then cut after the swap. */
    fun outgoingBassShelfDb(p: Float): Float = BASS_CUT_DB * bassSwapShare(p)

    /** The incoming song's bass shelf at its own fade progress [p]: held back, then full bass after the swap. */
    fun incomingBassShelfDb(p: Float): Float = BASS_CUT_DB * (1f - bassSwapShare(p))

    /** Row 1473 (punto 5, echo-out): the echo's delay is kept between these (the delay line holds [ECHO_MAX_MS]). */
    const val ECHO_MIN_MS = 150
    const val ECHO_MAX_MS = 750

    /** Row 1473: each repeat is this much of the one before (about -7 dB), darkened by [ECHO_DAMP_HZ]. */
    const val ECHO_FEEDBACK = 0.45f
    const val ECHO_DAMP_HZ = 2_500f

    /** Row 1473: the repeats' level against the song, and how far the song itself steps back under them. */
    const val ECHO_RETURN = 0.5f
    const val ECHO_DUCK = 0.6f

    /** Row 1473: the outgoing song's echo amount at its own fade progress [p]: none in the first part, full from 0.7. */
    fun echoOutAmount(p: Float): Float = smoothstep((p - 0.4f) / 0.3f)
}

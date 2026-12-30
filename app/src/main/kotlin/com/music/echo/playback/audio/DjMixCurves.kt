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
    const val ECHO_DUCK = 0.45f // row 2345 (was 0.6)

    /**
     * Row 1473: the outgoing song's echo amount at its own fade progress [p]: none at first, full from 0.45. Row 2312: earlier
     * than before (0.4 to 0.7), so the repeats are heard before the song goes away behind them ([DjMixShape.ECHO_CUT]). Row 2326:
     * with the volumes of [DjMixShape] ([shaped]) only once both songs have sounded together.
     */
    fun echoOutAmount(p: Float, shaped: Boolean = false): Float = if (shaped) smoothstep((p - 0.45f) / 0.2f) else smoothstep((p - 0.15f) / 0.3f)

    /**
     * Row 1588 (reverb wash): the outgoing reverb amount at its own fade progress [p] — none at first, full from 0.6, so
     * the song is mostly reverb when its own volume ramp takes it away (the tail fades with the volume, never cut).
     */
    fun reverbOutAmount(p: Float): Float = smoothstep((p - 0.2f) / 0.4f)

    /** Row 1588: the reverb's level against the song, and how far the song itself steps back under it. */
    const val REVERB_RETURN = 0.9f
    const val REVERB_DUCK = 0.7f

    /** Row 1588 (tape stop): it starts at this outgoing progress and lasts [TAPE_STOP_MS]. Row 2313 (owner: «el freno de disco lo quiero
     * más largo»): twice as long (was 1.2 s). Row 2326: once both songs have sounded together. Row 2359 (owner: «está demasiado larga»): later (was 0.5), so shorter too. */
    const val TAPE_STOP_AT = 0.62f
    const val TAPE_STOP_MS = 2_400

    /** Row 1588 (loop roll): it starts on the first beat past this outgoing progress. */
    const val LOOP_ROLL_AT = 0.45f
}

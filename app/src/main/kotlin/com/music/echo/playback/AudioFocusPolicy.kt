package iad1tya.echo.music.playback

/**
 * Pure decision core for AudioFocus changes extracted from
 * [MusicService.handleAudioFocusChange] (HALLAZGO-031, RONDA 3 FASE 1).
 *
 * The service keeps the side effects (pausing, setting volume, the delayed resume coroutine with
 * its cast check, abandoning the focus request); this object only decides WHAT to do for each
 * focus change given a snapshot of the player state, so the decision table can be characterized
 * without a device.
 *
 * The two 031 fixes pinned here:
 *  1. No loss branch abandons the focus request. Abandoning on AUDIOFOCUS_LOSS unregistered the
 *     listener, so when the interruptor (Google dictation, a call, a navigation prompt) released
 *     focus the returning AUDIOFOCUS_GAIN had no registered owner to deliver to, and playback
 *     stayed paused until the user pressed Play. The request is abandoned only on stop/onDestroy.
 *  2. Every loss branch captures the resume intent from playWhenReady, NOT isPlaying. isPlaying
 *     reads false while buffering, silently dropping the intent for a track that was loading.
 */
object AudioFocusPolicy {

    // Mirror the AudioManager constants by value so the core stays Android-free in unit tests.
    const val FOCUS_GAIN = 1
    const val FOCUS_GAIN_TRANSIENT = 2
    const val FOCUS_GAIN_TRANSIENT_MAY_DUCK = 3
    const val FOCUS_LOSS = -1
    const val FOCUS_LOSS_TRANSIENT = -2
    const val FOCUS_LOSS_TRANSIENT_CAN_DUCK = -3

    /**
     * Fraction of the user volume used while ducking under AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK: -26 dB.
     * Row 2240: it was 0.2 (-14 dB, also Android's own duck), too loud to follow a voice message over the music.
     */
    const val DUCK_VOLUME_FACTOR = 0.05f

    /** Row 2240: the music goes down fast (the voice is already talking) and comes back gently. */
    const val DUCK_DOWN_MS = 200L
    const val DUCK_UP_MS = 500L
    const val DUCK_STEP_MS = 25L

    /** The levels of a glide [from] → [to], one every [DUCK_STEP_MS], ending exactly at [to]. */
    fun duckGlide(from: Float, to: Float): List<Float> {
        val steps = ((if (to < from) DUCK_DOWN_MS else DUCK_UP_MS) / DUCK_STEP_MS).toInt()
        return (1..steps).map { if (it == steps) to else from + (to - from) * it / steps }
    }

    /**
     * The state the decision depends on. [wasPlayingBeforeLoss] is the sticky flag that survives a
     * whole interruption burst and is only cleared by an actual resume. [hasAudioFocus] is only
     * needed to pass it through unchanged on unknown focus changes.
     */
    data class Snapshot(
        val hasAudioFocus: Boolean,
        val isPlaying: Boolean,
        val playWhenReady: Boolean,
        val wasPlayingBeforeLoss: Boolean,
        val isMuted: Boolean,
        val userVolume: Float,
    )

    /**
     * The decided effects. [volume] is null when the player volume must not be touched.
     * [abandonFocus] is never true for any focus change: see the object KDoc.
     */
    data class Decision(
        val hasAudioFocus: Boolean,
        val wasPlayingBeforeLoss: Boolean,
        val pause: Boolean,
        val volume: Float?,
        val scheduleResume: Boolean,
        val abandonFocus: Boolean,
    )

    /**
     * Row 1509: the duck still in force after [focusChange], as a factor of the user volume. Row 2240: every player's
     * audio sink multiplies it in, so both songs of a crossfade obey it and no volume writer can undo it. A duck starts on
     * CAN_DUCK, also while paused (a song started under the other app's audio is ducked too), and ends on any gain.
     * Row 1516: a loss that pauses ends it (playback comes back through our own request, whose grant Android never
     * reports here: [MusicService] resets it then), and so does abandoning the focus: a duck never outlives its focus.
     */
    fun duckGain(focusChange: Int, current: Float): Float = when (focusChange) {
        FOCUS_LOSS_TRANSIENT_CAN_DUCK -> DUCK_VOLUME_FACTOR
        FOCUS_GAIN, FOCUS_GAIN_TRANSIENT, FOCUS_GAIN_TRANSIENT_MAY_DUCK -> 1f
        FOCUS_LOSS, FOCUS_LOSS_TRANSIENT -> 1f
        else -> current
    }

    /** Row 1516: the duck after our own focus request: none once it is granted. */
    fun duckGainAfterRequest(granted: Boolean, current: Float): Float = if (granted) 1f else current

    fun decide(focusChange: Int, snapshot: Snapshot): Decision = when (focusChange) {
        FOCUS_GAIN,
        FOCUS_GAIN_TRANSIENT -> Decision(
            hasAudioFocus = true,
            wasPlayingBeforeLoss = snapshot.wasPlayingBeforeLoss,
            pause = false,
            volume = if (snapshot.isMuted) 0f else snapshot.userVolume,
            scheduleResume = snapshot.wasPlayingBeforeLoss && !snapshot.isPlaying,
            abandonFocus = false,
        )

        FOCUS_GAIN_TRANSIENT_MAY_DUCK -> Decision(
            hasAudioFocus = true,
            wasPlayingBeforeLoss = snapshot.wasPlayingBeforeLoss,
            pause = false,
            volume = if (snapshot.isMuted) 0f else snapshot.userVolume,
            scheduleResume = false,
            abandonFocus = false,
        )

        FOCUS_LOSS,
        FOCUS_LOSS_TRANSIENT -> Decision(
            hasAudioFocus = false,
            // OR-sticky, not an overwrite: a burst of notification sounds fires loss/gain pairs
            // back to back, and a second loss landing inside the delayed-resume window finds the
            // player already paused (playWhenReady=false) — overwriting would stomp the intent.
            wasPlayingBeforeLoss = snapshot.playWhenReady || snapshot.wasPlayingBeforeLoss,
            // Owner 2026-12-17 («que se pause»): a song still loading pauses too, or it would start over the call.
            pause = snapshot.playWhenReady,
            volume = null,
            scheduleResume = false,
            abandonFocus = false,
        )

        FOCUS_LOSS_TRANSIENT_CAN_DUCK -> Decision(
            // Row 1714 (owner 2026-12-20, «de repente se baja el volumen»): a duck keeps the focus. Marked lost, every play-state
            // change asked for it again; Android grants that request without telling the listener, so the GAIN that gives the
            // volume back never came and the music stayed at 20 % (and the request took the voice away from the navigation app).
            hasAudioFocus = true,
            wasPlayingBeforeLoss = snapshot.playWhenReady || snapshot.wasPlayingBeforeLoss,
            pause = false,
            volume = null, // row 2240: [duckGain], in the audio sinks
            scheduleResume = false,
            abandonFocus = false,
        )

        else -> Decision(
            hasAudioFocus = snapshot.hasAudioFocus,
            wasPlayingBeforeLoss = snapshot.wasPlayingBeforeLoss,
            pause = false,
            volume = null,
            scheduleResume = false,
            abandonFocus = false,
        )
    }
}

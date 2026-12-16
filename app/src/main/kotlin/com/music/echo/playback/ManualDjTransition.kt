package iad1tya.echo.music.playback

import kotlin.math.PI
import kotlin.math.cos

/**
 * Row 1307 — owner (2026-12-16): «QUE CUANDO CAMBIE DE CANCIÓN NO ENTRE DE GOLPE SINO QUE SIEMPRE HAGA LA TRANSICIÓN
 * DE DJ». The «Transición DJ» (row 1180) only ran at a natural song end; a skip by hand jumped at once and only got the
 * 400 ms volume ramp of [ManualFadeIn]. Now a manual change to ANOTHER song plays a short DJ transition on the same
 * player (no second player per skip, rule 7): the song that leaves fades out while its low-pass closes
 * ([FADE_OUT_MS]), then the seek, then the new song fades in while its high-pass opens ([FADE_IN_MS]).
 *
 * Pure timing and decisions; the runtime is `ManualDjTransitionEngine.kt`.
 */
object ManualDjTransition {

    /** The leaving song: fade to silence with the low-pass closing. Short, so the skip still feels immediate. */
    const val FADE_OUT_MS = 350L

    /** The new song: high-pass opening from 200 Hz to 20 Hz; the volume ramp inside it is [ManualFadeIn.RAMP_MS]. */
    const val FADE_IN_MS = 600L

    /** Loop step of both halves. */
    const val STEP_MS = 25L

    /**
     * Row 1340: how long the fade-in waits, at volume 0, for the new song to sound. Nothing sounds before it is READY, so
     * waiting loses nothing; giving up after [ManualFadeIn.MAX_SILENT_WAIT_MS] put the volume back to 100 % while a song
     * that was not buffered was still loading, and it came in at once. The cap only ends a wait nobody will finish.
     */
    const val MAX_LOAD_WAIT_MS = 30_000L

    /** Keep the new song silent while it does not sound yet, within [MAX_LOAD_WAIT_MS]. */
    fun keepsWaitingForSong(waitedMs: Long, audible: Boolean): Boolean = !audible && waitedMs < MAX_LOAD_WAIT_MS

    /**
     * Whether a manual change gets the DJ transition. Everything else keeps today's behaviour (instant seek, then the
     * plain [ManualFadeIn] ramp where that applies).
     *  - [changesSong]: only a change to ANOTHER song (a restart at 0:00 of the same song is not a transition).
     *  - [crossfadeOn] and [djOn]: the «Transición DJ» switch lives inside the crossfade settings and is only reachable
     *    while the crossfade is on (it also keeps audio offload off, so the filter runs).
     *  - [fidelity]: row 902, «Modo Fidelidad» never fades.
     *  - [video], [casting], [listenTogether], [remote]: the audio is not this player's own song-to-song path.
     *  - [crossfading]: a running crossfade owns both players' volume and filters.
     *  - [audible]: nothing to fade out while paused or buffering.
     *  - [worthFading]: muted or at volume 0 there is nothing to hear.
     */
    fun shouldTransition(
        changesSong: Boolean,
        crossfadeOn: Boolean,
        djOn: Boolean,
        fidelity: Boolean,
        video: Boolean,
        casting: Boolean,
        listenTogether: Boolean,
        remote: Boolean,
        crossfading: Boolean,
        audible: Boolean,
        worthFading: Boolean,
    ): Boolean = changesSong && crossfadeOn && djOn && !fidelity && !video && !casting && !listenTogether &&
        !remote && !crossfading && audible && worthFading

    /** Share of the starting volume left on the leaving song after [elapsedMs]: quarter cosine down to 0. */
    fun fadeOutGain(elapsedMs: Long): Float {
        val p = progress(elapsedMs, FADE_OUT_MS)
        return cos(p * (PI / 2.0).toFloat()).coerceIn(0f, 1f)
    }

    /** Low-pass sweep progress on the leaving song (fed to `CrossfadeDjSweep.lowPassCutoffHz`). */
    fun lowPassProgress(elapsedMs: Long): Float = progress(elapsedMs, FADE_OUT_MS)

    /** Share of the user's volume on the new song after [elapsedMs]: the same ramp as [ManualFadeIn], then full. */
    fun fadeInGain(elapsedMs: Long): Float {
        val step = ((elapsedMs.coerceAtLeast(0L) * ManualFadeIn.STEPS + ManualFadeIn.RAMP_MS - 1) / ManualFadeIn.RAMP_MS)
            .toInt().coerceIn(1, ManualFadeIn.STEPS)
        return ManualFadeIn.stepGain(step)
    }

    /** High-pass sweep progress on the new song (fed to `CrossfadeDjSweep.highPassCutoffHz`). */
    fun highPassProgress(elapsedMs: Long): Float = progress(elapsedMs, FADE_IN_MS)

    /**
     * At the end of the fade-out, the skip still runs only if nothing else changed the song meanwhile: a crossfade
     * swapped players ([samePlayer] false) or another door already moved to another song ([sameSong] false), e.g. a new
     * list started from a screen. Running it then would skip one song too many.
     */
    fun runsPendingChange(samePlayer: Boolean, sameSong: Boolean): Boolean = samePlayer && sameSong

    private fun progress(elapsedMs: Long, totalMs: Long): Float =
        (elapsedMs.coerceAtLeast(0L).toFloat() / totalMs).coerceIn(0f, 1f)
}

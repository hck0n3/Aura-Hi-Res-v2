package iad1tya.echo.music.playback

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Row 1307 — owner (2026-12-16): «QUE CUANDO CAMBIE DE CANCIÓN NO ENTRE DE GOLPE SINO QUE SIEMPRE HAGA LA TRANSICIÓN
 * DE DJ». The «Transición DJ» (row 1180) only ran at a natural song end; a skip by hand jumped at once and only got the
 * 400 ms volume ramp of [ManualFadeIn]. Now a manual change to ANOTHER song plays a DJ transition on the same player
 * (no second player per skip, rule 7): the song that leaves darkens with its low-pass closing and then fades out, then
 * the change, then the new song fades in while its high-pass opens ([FADE_IN_MS]).
 *
 * Row 1360 (owner, beta 2.0.76-beta1: «no hace la transición de DJ … hay corte y luego de golpe inicia»): the filter
 * runs on the decoded audio BEFORE the AudioTrack buffer, the volume acts AFTER it. media3 1.11.1 sizes that buffer at
 * 500 ms of PCM by default (`DefaultAudioTrackBufferSizeProvider.DEFAULT_PCM_BUFFER_DURATION_US`, Aura sets no other),
 * so what is heard at a given moment was filtered [SINK_LATENCY_MS] earlier. The old 350 ms fade-out reached silence
 * before any filtered sample was heard: the sweep was never audible, only a short dip. Now the volume holds while
 * that buffer plays out and then fades over the same span the low-pass took, so the darkening is heard as it fades.
 *
 * Pure timing and decisions; the runtime is `ManualDjTransitionEngine.kt`.
 */
object ManualDjTransition {

    /** Row 1360: AudioTrack buffer between the filter and the speaker (media3 1.11.1 default PCM buffer, 500 ms). */
    const val SINK_LATENCY_MS = 500L

    /** The leaving song: the low-pass closes over this span, and the heard volume fades to silence over it. */
    const val FADE_OUT_MS = 800L

    /** From the tap to the change: the volume holds for [SINK_LATENCY_MS], then fades over [FADE_OUT_MS]. */
    const val OUT_TOTAL_MS = SINK_LATENCY_MS + FADE_OUT_MS

    /** The new song: volume from silence to full while the high-pass opens from 200 Hz to 20 Hz. */
    const val FADE_IN_MS = 1_000L

    /** Loop step of both halves. */
    const val STEP_MS = 25L

    /**
     * Row 1340: how long the fade-in waits, at volume 0, for the new song to sound. Nothing sounds before it is READY, so
     * waiting loses nothing; giving up after [ManualFadeIn.MAX_SILENT_WAIT_MS] put the volume back to 100 % while a song
     * that was not buffered was still loading, and it came in at once. The cap only ends a wait nobody will finish.
     * Row 1361: a new list started from a screen counts its load inside the same cap.
     */
    const val MAX_LOAD_WAIT_MS = 30_000L

    /** Keep the new song silent while it does not sound yet, within [MAX_LOAD_WAIT_MS]. */
    fun keepsWaitingForSong(waitedMs: Long, audible: Boolean): Boolean = !audible && waitedMs < MAX_LOAD_WAIT_MS

    /** Row 1361: keep the old song silent while the new list is still loading, within [MAX_LOAD_WAIT_MS]. */
    fun keepsWaitingForQueue(waitedMs: Long, landed: Boolean): Boolean = !landed && waitedMs < MAX_LOAD_WAIT_MS

    /**
     * Whether a manual change gets the DJ transition. Everything else keeps today's behaviour (instant change, then the
     * plain [ManualFadeIn] ramp where that applies).
     *  - [changesSong]: only a change to ANOTHER song (a restart at 0:00 of the same song is not a transition).
     *  - [djOn]: the user's «Transición DJ» switch. Row 1360: it alone decides; «Transición suave», «Alto rendimiento»
     *    and «Ahorro de datos» no longer do (they are about the second player and its preload, which this does not use),
     *    and the switch is always visible in Ajustes ▸ Reproductor.
     *  - [fidelity]: row 902, «Modo Fidelidad» (bit-perfect) never fades.
     *  - [video], [casting], [listenTogether], [remote]: the audio is not this player's own song-to-song path.
     *  - [crossfading]: a running crossfade owns both players' volume and filters.
     *  - [worthFading]: muted or at volume 0 there is nothing to hear.
     * Row 1360: a paused or loading song no longer refuses it; it only has nothing to fade out ([fadesOut]).
     */
    fun shouldTransition(
        changesSong: Boolean,
        djOn: Boolean,
        fidelity: Boolean,
        video: Boolean,
        casting: Boolean,
        listenTogether: Boolean,
        remote: Boolean,
        crossfading: Boolean,
        worthFading: Boolean,
    ): Boolean = changesSong && djOn && !fidelity && !video && !casting && !listenTogether &&
        !remote && !crossfading && worthFading

    /** Row 1360: only a song that sounds is faded out; otherwise the change runs at once and only the fade-in plays. */
    fun fadesOut(audible: Boolean): Boolean = audible

    /** Share of the starting volume left on the leaving song after [elapsedMs]: held, then a quarter cosine down to 0. */
    fun fadeOutGain(elapsedMs: Long): Float {
        val p = progress(elapsedMs - SINK_LATENCY_MS, FADE_OUT_MS)
        return CrossfadeMath.softLanding(cos(p * (PI / 2.0).toFloat()).coerceIn(0f, 1f), p) // row 1597
    }

    /** Low-pass sweep progress on the leaving song (fed to `CrossfadeDjSweep.lowPassCutoffHz`), heard [SINK_LATENCY_MS] later. */
    fun lowPassProgress(elapsedMs: Long): Float = progress(elapsedMs, FADE_OUT_MS)

    /** Share of the user's volume on the new song after [elapsedMs]: quarter sine from silence to full. */
    fun fadeInGain(elapsedMs: Long): Float {
        val p = progress(elapsedMs, FADE_IN_MS)
        return sin(p * (PI / 2.0).toFloat()).coerceIn(0f, 1f)
    }

    /** High-pass sweep progress on the new song (fed to `CrossfadeDjSweep.highPassCutoffHz`). */
    fun highPassProgress(elapsedMs: Long): Float = progress(elapsedMs, FADE_IN_MS)

    /**
     * At the end of the fade-out, the skip still runs only if nothing else changed the song meanwhile: a crossfade
     * swapped players ([samePlayer] false) or another door already moved to another song ([sameSong] false), e.g. a new
     * list started from a screen. Running it then would skip one song too many. Row 1361: a list the user started
     * ([newQueue]) always starts: dropping it would lose the tap.
     */
    fun runsPendingChange(samePlayer: Boolean, sameSong: Boolean, newQueue: Boolean = false): Boolean =
        newQueue || (samePlayer && sameSong)

    /**
     * Row 1500 (owner, 2.0.76-beta2: «solo la cambie si ya tiene algo precargado, para que la transición se cumpla como
     * algo que nunca se acaba»): a manual change that passed [shouldTransition] (so «Transición DJ» is on, and neither
     * «Modo Fidelidad», video, casting, Listen Together nor remote control is) overlaps two players (the crossfade's)
     * instead of fading out, changing and fading in on one, when:
     *  - [audible]: the song now playing really sounds (a paused or loading song has nothing to keep playing);
     *  - [highPerformance]: «Alto rendimiento» keeps one decoder (weak devices), as for the natural crossfade;
     * Row 1582 (owner, 2.0.76-beta3: «quiero que siempre entre mezclada con la anterior sí o sí»): no network or the offline
     * session (a saved song loads without it) and a fade still running (it is cancelled, ManualCrossfadeEngine.kt) no longer
     * keep the change on one player.
     * Row 1506 (owner: the DJ transition on every change): «Transición suave» no longer decides it (its length is still
     * the one of its slider, default 6 s, which is kept with the switch off), nor does «Ahorro de datos» (nothing is
     * preloaded: only the song the user asked for loads). Row 1501: a new list without its song at once
     * ([Queue.preloadItem] null) overlaps too: the old song keeps playing while the list loads.
     */
    fun overlapsPlayers(
        audible: Boolean,
        highPerformance: Boolean,
    ): Boolean = audible && !highPerformance

    /** media3's `Player.STATE_IDLE`, kept here so this object stays pure. */
    const val STATE_IDLE = 1

    /**
     * Row 1500: the song that was playing keeps playing, untouched, until the new one sounds ([incomingPlayedMs] > 0),
     * then the crossfade runs. Row 1591 (owner 2026-12-16: «la anterior no se para o se queda en silencio, y la
     * transición comienza hasta que cargue la siguiente»): no time limit; a new song that fails undoes the change (row 1592).
     */
    fun releasesHeldOutgoing(incomingPlayedMs: Long): Boolean = incomingPlayedMs > 0L

    /**
     * Row 1500: while the old song is held, a new song that is IDLE and still meant to play (not prepared yet, or its link
     * failing and the player's own recovery retrying it or moving to the next one) is not a pause: the old song keeps
     * playing. A real pause (play-when-ready off) still pauses both.
     */
    fun holdsThroughIncomingIdle(held: Boolean, playWhenReady: Boolean, playbackState: Int): Boolean =
        held && playWhenReady && playbackState == STATE_IDLE

    /**
     * Row 1502: the echo-out of row 1473 is for a song that ENDS during the fade. A manual change leaves a song mid-song:
     * it echoes only when the fade, planned when the new song sounds, really reaches its end ([remainingMs] of it left
     * then, no longer than [fadeMs]). Unknown length: no echo.
     */
    fun reachesTail(remainingMs: Long?, fadeMs: Long): Boolean = remainingMs != null && remainingMs <= fadeMs

    /**
     * Row 1503: a new song that never sounded while the crossfade ran (the old one faded out after the 30 s cap) keeps
     * volume 0 when the crossfade ends, and fades in once it sounds: never a start at full volume.
     */
    fun keepsIncomingSilent(manual: Boolean, incomingSounded: Boolean, stillIncoming: Boolean): Boolean =
        manual && !incomingSounded && stillIncoming

    /**
     * Row 1505 — «Anterior» while a skip is held (the new song does not sound yet): when the song «Anterior» goes to
     * from the new one ([previousIsPlaying]) is the one still playing, the change is undone and that song simply goes
     * on, where it is, without a cut. Otherwise «Anterior» runs on the new player as always.
     */
    fun previousRevertsHeldSkip(newQueue: Boolean, previousIsPlaying: Boolean): Boolean = !newQueue && previousIsPlaying

    /** Row 1509: the held old song's level: the user's volume (0 when muted) times the focus duck in force. */
    fun heldOutgoingVolume(userVolume: Float, muted: Boolean, duckGain: Float): Float = if (muted) 0f else userVolume * duckGain

    /** Row 1507: how close to its end a paused outgoing player counts as parked there (`pauseAtEndOfMediaItems`). */
    const val PARKED_AT_END_MS = 500L

    /**
     * Row 1507: the outgoing player of a crossfade is parked at `pauseAtEndOfMediaItems`: it stays READY and paused at
     * its end, never ENDED, so it counts as gone (its fade is over: nothing is left to play). A pause elsewhere in the song
     * (the user, focus loss) is not. Unknown length: not parked.
     */
    fun outgoingParkedAtEnd(playWhenReady: Boolean, positionMs: Long, durationMs: Long?): Boolean =
        !playWhenReady && durationMs != null && durationMs > 0L && positionMs >= durationMs - PARKED_AT_END_MS

    /**
     * Row 1508: a manual change that is held or blending can be undone by «Anterior» while its old song has not reached
     * its end (a pause of both, by the user, keeps it undoable: the undo keeps that pause).
     */
    fun undoableOutgoing(parkedAtEnd: Boolean): Boolean = !parkedAtEnd

    /**
     * Row 1514: after undoing a manual change, the queue edits made on the new player meanwhile are carried over when the
     * old song is still in it ([indexOfPlaying] >= 0); its index in the copy is the one it had ([heldIndex]) if that
     * still holds it, else the first one.
     */
    fun carriedIndex(copyIds: List<String?>, playingId: String?, heldIndex: Int): Int = when {
        playingId == null -> -1
        copyIds.getOrNull(heldIndex) == playingId -> heldIndex
        else -> copyIds.indexOf(playingId)
    }

    private fun progress(elapsedMs: Long, totalMs: Long): Float =
        (elapsedMs.coerceAtLeast(0L).toFloat() / totalMs).coerceIn(0f, 1f)
}

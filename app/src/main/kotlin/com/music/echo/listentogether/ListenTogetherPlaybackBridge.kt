/*
 * Ported from SimpMusic (GPL-3.0), adapted to this app's player surface.
 *
 * SimpMusic bridges against its own `MediaPlayerHandler` — an object that lives inside its media
 * SERVICE and therefore exists for as long as music can play. This app has one player, the ExoPlayer
 * inside [MusicService], and this bridge now hangs off THE SERVICE for exactly the same reason.
 *
 * 🔴 WHY THAT CHANGED (owner report 2026-09-15: "escuchar juntos no funciona bien", after row 218
 * already fixed the wrong-thread reads): the previous port took its player from the `PlayerConnection`
 * that MainActivity hands over on bind. That seam is the ACTIVITY's, and it decays in four ways the
 * room cannot survive:
 *   1. `PlayerConnection.isPlaying` is `stateIn(lifecycleScope)` — once the Activity is destroyed it
 *      stops emitting, so the host's PLAY/PAUSE was never published again while the screen was off.
 *   2. The guest-resume and host-seek listeners were installed on `connection.player` ONCE, at bind
 *      time. The service rebuilds its ExoPlayer (`_playerFlow`), and after any rebuild both listeners
 *      were sitting on a dead player: seeks stopped publishing and guest resume stopped re-syncing.
 *   3. They were also re-installed on EVERY rebind (onStop→onStart), stacking duplicates, so a seek
 *      was published once per foreground round trip the user had made.
 *   4. `publishTrackChangesAsHost`/`publishPlayPauseAsHost` collected an inner flow inside
 *      `connection.filterNotNull().collect {}` — the outer collector can never resume, so a NEW
 *      PlayerConnection (process death, service restart) was never picked up at all.
 * Rooted in the service, the bridge follows `playerFlow`, keeps exactly one listener on the live
 * player, and is not affected by whether any UI exists.
 *
 * The DECISIONS are SimpMusic's verbatim (play intent decided before loading, playWhenReady not
 * isPlaying, guests may pause and stay paused, queue carried on the same message as the track, the
 * queue republished on its own, buffer barrier answered once the room's track is READY); only the calls
 * into the player differ.
 *
 * The direction of travel is decided entirely by who hosts:
 * - **Host** watches the local player and publishes what it does.
 * - **Guest** watches the room and applies what the host did, and publishes nothing.
 *
 * The [applyingRemote] guard is what stops those two from feeding each other: applying a remote
 * pause makes the local player report "paused", which would otherwise be published straight back
 * to the server as a fresh command.
 */
package iad1tya.echo.music.listentogether

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.djUserPlaybackParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

private const val TAG = "ListenTogetherBridge"

/** Same cadence as [ServerClock]'s own ping — see [ListenTogetherPlaybackBridge.guestPositionHeartbeat]. */
private const val HEARTBEAT_INTERVAL_MS = 15_000L

/**
 * How far the host may drift from its last published anchor before it re-anchors the room. Just above the guests' own dead band
 * ([SyncCorrection.IN_SYNC_MS], 60 ms): a smaller drift would make no guest correct anything, so publishing it is noise.
 */
internal const val HOST_DRIFT_REPUBLISH_MS = 80L

/**
 * Whether a guest realigns to the room on a READY edge or a clock calibration: only while the room plays and the user has not paused
 * this device (its pause stays, row 647), and not for the READY that the previous realign's own jump caused.
 */
internal fun shouldRealignGuest(roomPlaying: Boolean, pausedLocally: Boolean, causedByOwnJump: Boolean): Boolean =
    roomPlaying && !pausedLocally && !causedByOwnJump

/** Minimum time between two realigns triggered by READY edges (coordinator's review value, 2026-11-22). */
internal const val REALIGN_MIN_SPACING_MS = 5_000L

/**
 * When a guest realigns to the room ([ListenTogetherPlaybackBridge] on READY edges and on clock calibration). Synchronized: the READY
 * edges and the calibration arrive on one collector, but leaving the room resets it from another.
 *  - The READY that a realign's own jump causes — whichever trigger made that jump — does not realign again.
 *  - READY edges realign at most every [REALIGN_MIN_SPACING_MS]: after a long stall the jump can land past the little that is buffered,
 *    and each READY would otherwise jump again. The clock calibration is not spaced: it happens once per socket and is the
 *    correction that matters most.
 */
internal class GuestRealignGate(private val minSpacingMs: Long = REALIGN_MIN_SPACING_MS) {
    private var skipNextReady = false
    private var lastRealignAtMs: Long? = null

    @Synchronized
    fun shouldRealign(afterBuffering: Boolean, nowMs: Long, roomPlaying: Boolean, pausedLocally: Boolean): Boolean {
        val causedByOwnJump = afterBuffering && skipNextReady
        if (afterBuffering) skipNextReady = false
        if (!shouldRealignGuest(roomPlaying, pausedLocally, causedByOwnJump)) return false
        val last = lastRealignAtMs
        if (afterBuffering && last != null && nowMs - last < minSpacingMs) return false
        lastRealignAtMs = nowMs
        return true
    }

    /** After a realign: if it jumped, the READY that jump causes is its own and is skipped. */
    @Synchronized
    fun onRealigned(seeked: Boolean) {
        if (seeked) skipNextReady = true
    }

    /** Leaving the room (or becoming host) forgets both, so the next room starts clean. */
    @Synchronized
    fun reset() {
        skipNextReady = false
        lastRealignAtMs = null
    }
}

/** Whether the host, hearing [heardMs] while its last anchor puts the room at [roomMs], should republish its position. */
internal fun hostDriftNeedsRepublish(heardMs: Long, roomMs: Long): Boolean = kotlin.math.abs(heardMs - roomMs) > HOST_DRIFT_REPUBLISH_MS

/** What the guest reacts to. A data class so `distinctUntilChanged` compares every field. */
private data class RoomSnapshot(
    val track: TrackInfo?,
    val isPlaying: Boolean,
    val position: Long,
    val queueIds: List<String>,
    val anchorServerTime: Long,
)

/**
 * Joins a Listen Together room to the local player.
 *
 * Lives as long as the app does (Hilt singleton). [MusicService] attaches itself the moment its
 * player exists and detaches in `onDestroy`; nothing else may hand a player to this class, because
 * anything else would be shorter-lived than the room.
 */
@javax.inject.Singleton
class ListenTogetherPlaybackBridge @javax.inject.Inject constructor(
    private val session: ListenTogetherSession,
) {
    /** The live service, or null while no player exists. Every collector tolerates null. */
    private val serviceFlow = MutableStateFlow<MusicService?>(null)

    /**
     * El tempo que el usuario eligió a mano en «Tempo y tono», guardado mientras la sala ajusta la
     * velocidad para alinearlo. Null = no estamos corrigiendo, así que la velocidad del reproductor
     * ES la suya y se puede volver a leer.
     *
     * Hace falta guardarlo porque el ajuste MULTIPLICA sobre él: sin esto, leer la velocidad del
     * reproductor mientras corregimos devolvería el valor ya recortado y cada corrección se
     * compondría sobre la anterior, alejándose de 1.0 sin volver nunca.
     */
    private var syncUserTempo: Float? = null

    /** Ends the current speed trim once it has closed its gap ([SyncCorrection.trimDurationMs]). Main thread only. */
    private var trimEnd: kotlinx.coroutines.Job? = null

    /** The scope [start] was given; the trim's end is scheduled on it. */
    private var bridgeScope: CoroutineScope? = null

    /** The speed this device had when it entered the room, given back when it leaves ([lockTempoInRoom]). Main thread only. */
    private var tempoBeforeRoom: Float? = null

    /** True while the guest is executing the host's last command; guards the publish loops. */
    private val remoteDepth = java.util.concurrent.atomic.AtomicInteger(0)

    private val applyingRemote: Boolean get() = remoteDepth.get() > 0

    /**
     * Row 744 (P2-6): how many of the room's own player calls are running RIGHT NOW on the main thread. Main thread only.
     *
     * [remoteDepth] spans a whole apply, suspension points included, so a pause the user made on the main thread between two of
     * its hops was taken for the room's own and not remembered as [pausedLocally] — the next apply undid it. The player listener
     * judges by this counter instead: it runs on the main thread, and media3 calls it back synchronously from inside the call
     * that caused it (the same contract MusicService.applyingShuffleOrder relies on), so a callback seen while this is above
     * zero is the room's doing and anything else is the user's.
     */
    private var applyingOnMain = 0

    /** Runs the room's player calls on the main thread, counted in [applyingOnMain]. */
    private suspend fun <T> remoteOnMain(block: suspend () -> T): T =
        withContext(Dispatchers.Main.immediate) {
            applyingOnMain++
            try {
                block()
            } finally {
                applyingOnMain--
            }
        }

    @Volatile
    private var pausedLocally = false

    /** Row 816: every change of [pausedLocally] goes through here, and each one reaches the shared log once (numbers only). */
    private fun setPausedLocally(
        value: Boolean,
        reason: Int,
        service: MusicService?,
    ) {
        if (pausedLocally == value) return
        pausedLocally = value
        Timber.tag(TAG).i(
            pausedLocallyLogLine(value, reason, service?.deliberatePause == true, service?.pausedByPlaybackFailure == true),
        )
    }

    /** Row 796: what a guest off the room's track does about it, with bounded reloads. */
    private val trackGuard = GuestTrackGuard()

    /** Row 821: the room's automatic re-plays of a guest its service paused on a failure, bounded and spaced out. */
    private val failureResume = GuestFailureResumeGuard()

    /** Row 849: shuffle held off while this device is a guest, the user's own given back afterwards. */
    private val shuffleHold = GuestShuffleHold()

    /** Bumped when the guest's track must be looked at again ([recheckGuestTrack]); the bump itself is all [trackRecheck] does. */
    private val guestTrackCheck = MutableStateFlow(0)

    /** The pending delayed bump of [guestTrackCheck]. Main thread only. */
    private var trackRecheck: kotlinx.coroutines.Job? = null

    /** Row 797: which sync decisions reach the shared log. */
    private val syncLogGate = SyncDecisionLogGate()

    /** Row 796: when this guest received the room's current timeline; see [roomPositionNow]. */
    @Volatile
    private var roomReceipt: RoomTimelineReceipt? = null

    /** True while this device, as host, waits paused at a synchronized start: that pause is the room's, not the host pausing it. */
    @Volatile
    private var hostHoldingForStart = false

    /** Set right before this host's own synchronized start: the PLAY edge it causes is not published, the room already plays from it. */
    private val ownSyncStartEdge = java.util.concurrent.atomic.AtomicBoolean(false)

    private var started = false
    private var lastPublishedTrackId: String? = null
    private var lastAppliedTrackId: String? = null
    private var lastAppliedQueueIds: List<String> = emptyList()
    private var lastPublishedQueueIds: List<String> = emptyList()

    /**
     * Whether the room was playing before the command currently being applied.
     *
     * Needed because change_track always says "not playing" — see [watchRoomForGuests].
     */
    private var lastRoomPlaying = false

    // ── What the ONE player listener publishes into the bridge ────────────────────────────────────
    // These replace the Activity-scoped flows the old seam collected. They are updated on the main
    // thread by [playerListener] and read from the collectors below, so no collector ever has to
    // touch the player just to learn whether it is playing.
    private val playIntent = MutableStateFlow(false)
    private val isPlayingNow = MutableStateFlow(false)

    /** Bumped whenever the host's timeline changes, so the queue can be republished on its own. */
    private val timelineRevision = MutableStateFlow(0)

    /** The loaded item's media id and the player's playback state, as the listener last saw them: what the buffer barrier answers from. */
    private val playerReadiness = MutableStateFlow<Pair<String?, Int>>(null to Player.STATE_IDLE)

    /** Bumped each time the player goes from BUFFERING to READY: the moment a guest's audio can actually start. */
    private val readyAfterBuffering = MutableStateFlow(0)

    /** Decides when a READY edge or a clock calibration realigns the guest; see [GuestRealignGate]. */
    private val realignGate = GuestRealignGate()

    /** The player the listener is currently installed on. Main thread only. */
    private var listeningTo: ExoPlayer? = null

    // ─────────────────────────── the service seam ───────────────────────────

    /** Called by [MusicService] once its player exists. Idempotent. */
    fun attachService(service: MusicService) {
        serviceFlow.value = service
    }

    /** Called by [MusicService.onDestroy]. Identity-guarded: a newer service must not be dropped. */
    fun detachService(service: MusicService) {
        if (serviceFlow.value === service) serviceFlow.value = null
    }

    /** Idempotent: callers cannot know whether something else already started it. */
    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        bridgeScope = scope
        Timber.tag(TAG).i("Playback bridge started")
        scope.launch { followPlayer() }
        scope.launch { watchRoomForGuests() }
        scope.launch { guestPositionHeartbeat() }
        scope.launch { hostDriftHeartbeat() }
        scope.launch { realignGuestWhenAudioIsReady() }
        scope.launch { recheckGuestTrack() }
        scope.launch { publishCurrentStateOnJoin() }
        scope.launch { publishStateWhenSomeoneArrives() }
        scope.launch { publishTrackChangesAsHost() }
        scope.launch { publishPlayPauseAsHost() }
        scope.launch { publishQueueAsHost() }
        scope.launch { queueApprovedSuggestions() }
        scope.launch { answerBufferBarrier() }
        scope.launch { holdForSynchronizedStart() }
        scope.launch { lockTempoInRoom() }
        scope.launch { holdShuffleForGuests() }
    }

    /**
     * Keeps exactly ONE listener on whatever player the service currently has.
     *
     * The service rebuilds its ExoPlayer (format changes, offload, secondary players), and a
     * listener left on the old instance is a publisher that has silently stopped. `flatMapLatest`
     * is what makes this a MOVE rather than an accumulation.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followPlayer() {
        serviceFlow
            .flatMapLatest { service -> service?.playerFlow ?: flowOf<ExoPlayer?>(null) }
            .distinctUntilChanged()
            .collect { player -> withContext(Dispatchers.Main.immediate) { attachListener(player) } }
    }

    private fun attachListener(player: ExoPlayer?) {
        val previous = listeningTo
        if (previous === player) return
        previous?.removeListener(playerListener)
        listeningTo = player
        playerReadiness.value = player?.currentMediaItem?.mediaId to (player?.playbackState ?: Player.STATE_IDLE)
        if (player == null) return
        player.addListener(playerListener)
        // Seed, or the first publish after a player swap compares against a stale intent.
        playIntent.value = player.playWhenReady
        if (player.playWhenReady) setPausedLocally(false, PAUSED_LOCALLY_REASON_NONE, serviceFlow.value)
        isPlayingNow.value = player.isPlaying
        timelineRevision.value++
        // A room joined before this player existed, or a rebuilt player, plays at the room's speed too.
        if (session.state.value.inRoom) lockRoomTempo(player)
        // Row 849: and a guest's new player (or the first one) plays the room's order, not a shuffle of it.
        applyGuestShuffle(session.state.value.let { it.inRoom && !it.isHost })
        Timber.tag(TAG).i("Listening to the service player")
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(
            playWhenReady: Boolean,
            reason: Int,
        ) {
            playIntent.value = playWhenReady
            val state = session.state.value
            val roomsOwnCall = applyingOnMain > 0
            if (!roomsOwnCall) {
                // Row 816: only a pause that is not the service giving up on playback keeps this guest out of the room's play.
                val service = serviceFlow.value
                setPausedLocally(
                    guestPausedLocally(playWhenReady, state.inRoom, state.isHost, service?.pausedByPlaybackFailure == true),
                    reason,
                    service,
                )
            }
            // Row 821: the backoff of the room's next automatic re-play counts from this pause.
            if (!playWhenReady && state.inRoom && !state.isHost && serviceFlow.value?.pausedByPlaybackFailure == true) {
                failureResume.onFailurePause(android.os.SystemClock.elapsedRealtime())
            }
            if (!playWhenReady) return
            // Guest-side resume: the local player started playing while we are a guest and the apply
            // loop did NOT cause it — ask the server where the room is. This is what Metrolist's and
            // SimpMusic's managers do (`requestSync` on guest play), and what makes "guests may
            // pause, and stay paused" possible at all.
            if (!state.inRoom || state.isHost || roomsOwnCall) return
            // The user asked for music again: a room track this guest had given up on gets its reloads back (row 796).
            failureResume.reset()
            trackGuard.reset()
            Timber.tag(TAG).i("Guest resumed — asking the server where the room is")
            session.requestSync()
            if (!roomRefusesGuestResume(state.inRoom, state.isHost, state.isPlaying, state.currentTrack != null)) return
            val player = listeningTo ?: return
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                val now = session.state.value
                if (player !== listeningTo || !player.playWhenReady) return@post
                if (!roomRefusesGuestResume(now.inRoom, now.isHost, now.isPlaying, now.currentTrack != null)) return@post
                remoteDepth.incrementAndGet()
                applyingOnMain++
                try {
                    player.pause()
                } finally {
                    applyingOnMain--
                    remoteDepth.decrementAndGet()
                }
                // Row 817: the guest pressed play and the room paused it again; say why instead of doing it silently.
                Timber.tag(TAG).i("Guest play refused: the room is paused")
                serviceFlow.value?.let { context ->
                    runCatching {
                        android.widget.Toast.makeText(
                            context,
                            iad1tya.echo.music.R.string.listen_together_room_paused_host_only,
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            isPlayingNow.value = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val previous = playerReadiness.value.second
            playerReadiness.value = listeningTo?.currentMediaItem?.mediaId to playbackState
            if (previous == Player.STATE_BUFFERING && playbackState == Player.STATE_READY) readyAfterBuffering.value++
        }

        override fun onMediaItemTransition(
            mediaItem: androidx.media3.common.MediaItem?,
            reason: Int,
        ) {
            playerReadiness.value = mediaItem?.mediaId to (listeningTo?.playbackState ?: Player.STATE_IDLE)
            // Row 796: a guest whose player moved off the room's track by itself (an error or offline skip, a synced dislike, the
            // end of the song) is looked at now, not at the next heartbeat. The room's own loads are not: they ARE the room's track.
            val state = session.state.value
            val roomTrackId = state.currentTrack?.id
            if (state.inRoom && !state.isHost && applyingOnMain == 0 && !roomTrackId.isNullOrBlank() && mediaItem?.mediaId != roomTrackId) {
                scheduleTrackRecheck(0L)
            }
        }

        override fun onTimelineChanged(
            timeline: androidx.media3.common.Timeline,
            reason: Int,
        ) {
            timelineRevision.value++
        }

        /** Shuffle changes the order the host publishes ([hostQueueOrder]) without touching the timeline. */
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            timelineRevision.value++
        }

        /**
         * Publishes a seek.
         *
         * Neither the metadata nor the play state changes when the host drags the scrubber, so
         * without this a seek is simply never sent and guests keep playing from wherever they were.
         * Upstream derives it from a progress flow because Desktop runs mpv; on Media3 the player
         * says so itself, which is also what Metrolist does.
         */
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val sameIdLoop = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION && oldPosition.mediaItem?.mediaId != null
            if (reason != Player.DISCONTINUITY_REASON_SEEK && !sameIdLoop) return
            if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) return
            val state = session.state.value
            if (!state.inRoom || !state.isHost || applyingRemote) return
            // Mismo criterio que [safePosition]: se publica lo que se OYE. Este sitio no pasa por
            // ese embudo porque la posición la trae el propio evento de salto.
            val service = serviceFlow.value
            val progress = (newPosition.positionMs - (service?.let { outputLatencyMs(it) } ?: 0))
                .coerceAtLeast(0L)
            Timber.tag(TAG).i("Host publishing SEEK to %d", progress)
            session.sendPlaybackAction(
                action = PlaybackActions.SEEK,
                trackId = "",
                position = progress,
                trackInfo = null,
                // No host-playing flag: a seek or a repeat-one loop is heard at once on the host, so a synchronized start would pause and
                // rewind it (and every guest) one round trip later. The room keeps the old barrier for it, with its clock running.
            )
        }
    }

    // ─────────────────────────── guest: follow the host ───────────────────────────

    private suspend fun watchRoomForGuests() {
        session.state
            // The queue is part of the key: without it a room state that changed ONLY its queue
            // compares equal here and is dropped, so the guest never builds the host's queue at all.
            .map {
                RoomSnapshot(
                    track = it.currentTrack,
                    isPlaying = it.isPlaying,
                    position = it.position,
                    queueIds = it.queue.map { t -> t.id },
                    anchorServerTime = it.lastActionServerTime,
                ) to (it.inRoom && !it.isHost)
            }
            .distinctUntilChanged()
            .collect { (snapshot, shouldFollow) ->
                if (!shouldFollow) {
                    // Salir de la sala (o pasar a ser anfitrión) con la velocidad recortada la
                    // dejaría así para siempre: el ajuste solo se toca desde aquí, y aquí ya no se
                    // entra. Devolverla es parte de apagar la corrección, no un detalle.
                    onMain {
                        restoreUserTempo()
                        trackRecheck?.cancel()
                        trackRecheck = null
                    }
                    setPausedLocally(false, PAUSED_LOCALLY_REASON_NONE, serviceFlow.value)
                    failureResume.reset()
                    trackGuard.reset()
                    roomReceipt = null
                    syncLogGate.reset()
                    realignGate.reset()
                    lastAppliedTrackId = null
                    lastAppliedQueueIds = emptyList()
                    lastRoomPlaying = false
                    return@collect
                }
                val service = serviceFlow.value ?: return@collect
                val (track, isPlaying, position, queueIds, anchorServerTime) = snapshot
                Timber.tag(TAG).i("Room says: playing=%b pos=%d queue=%d", isPlaying, position, queueIds.size)
                remoteDepth.incrementAndGet()
                try {
                    // Rebuild when the track changes OR when the queue behind it does — the queue
                    // can legitimately arrive while the same track keeps playing.
                    val queueChanged = queueIds != lastAppliedQueueIds
                    val trackChanged =
                        track != null && track.id.isNotBlank() && (track.id != lastAppliedTrackId || queueChanged)
                    // The server forces IsPlaying=false on EVERY change_track — protocol default,
                    // not the host pausing. Obeying it pauses the track just loaded, which is why
                    // the guest sat silent on next, prev AND end-of-song alike. Carry the room's
                    // previous intent across the change; a real pause arrives as its own command,
                    // with the track unchanged, and is applied normally.
                    val playing = if (trackChanged && !isPlaying) lastRoomPlaying else isPlaying
                    lastRoomPlaying = playing
                    // Row 796: when this timeline reached this device, for re-applying it later without a server clock.
                    val receipt = roomReceipt
                    if (
                        receipt == null || receipt.trackId != track?.id || receipt.position != position ||
                        receipt.anchorServerTime != anchorServerTime || receipt.playing != playing
                    ) {
                        // Row 821: and its automatic re-plays after a failure pause, and its one notice.
                        failureResume.reset()
                        roomReceipt = RoomTimelineReceipt(track?.id, position, anchorServerTime, playing, android.os.SystemClock.elapsedRealtime())
                        // Row 796: a new room command (another track, a seek, play or pause) gives its track its reloads back.
                        trackGuard.onRoomCommand(track?.id)
                    }
                    // A synchronized start (W2): the room's track loads PAUSED at the start position; the hold starts it on time.
                    val hold = session.state.value.syncStart?.takeIf { syncStartHolds(it, track?.id) }
                    if (trackChanged && track != null) {
                        val sameTrack = track.id == lastAppliedTrackId
                        lastAppliedTrackId = track.id
                        lastAppliedQueueIds = queueIds
                        // Decided BEFORE loading, not corrected afterwards: loading with a hardcoded
                        // playWhenReady=true and letting applyTransport pause it is a race, and the
                        // guest wins it by starting to play in a room the host has paused.
                        // A NEW track still starts where the room is, not at zero: someone joining
                        // a room mid-song must land next to everyone else. Only the same track
                        // being rebuilt (the queue arrived late) keeps the local playhead.
                        val startAt =
                            when {
                                hold != null -> hold.position
                                sameTrack -> onMain { safePosition(service) }
                                // change_track carries position 0, and 0 means "from the top" —
                                // running it through the clock correction turns it into however
                                // long ago the last command was, which can seek past the end.
                                position <= 0L -> 0L
                                else -> capToTrack(session.positionAt(position, playing, anchorServerTime), track)
                            }
                        // Row 616: when the room moved to a track this device ALREADY has loaded further down its own list (the host
                        // pressed next, or the song ended), jump to it in place: ExoPlayer has been pre-buffering it, so it starts at
                        // once instead of being torn down and resolved again (1-3 s later than the host, then a visible catch-up jump).
                        // Row 2101: and when it is already ON the room's song, only the songs around it are edited: loading the list again
                        // cut the music of every guest each time the host's queue changed.
                        val reused = ((hold == null || sameTrack) && remoteOnMain { refreshAroundCurrent(service, track) }) ||
                            !sameTrack && remoteOnMain { advanceInPlace(service, track, queueIds, startAt, playing && !pausedLocally && hold == null) }
                        if (!reused) playTrack(service, track, keepPosition = startAt, playWhenReady = playing && !pausedLocally && hold == null)
                    }
                    applyTransport(service, playing && !pausedLocally, position, track, anchorServerTime, fromRoomCommand = true)
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Failed to apply remote state")
                } finally {
                    remoteDepth.decrementAndGet()
                }
            }
    }

    /**
     * Ronda 2, punto 7 del dueño: "verifica que Escuchar Juntos esté lo mejor posible" — el registro
     * (fila 261) ya documentaba el hueco: el anfitrión solo publica su posición por EVENTOS (cambio de
     * pista, play/pausa, seek). En una canción larga sin ninguno de esos eventos, host e invitado
     * "corren libres" sin que nada los corrija hasta el próximo evento real, y [SyncCorrection] nunca
     * llega a actuar en ese tramo.
     *
     * Solución LOCAL, sin protocolo nuevo (el `.proto` es compartido con Metrolist/SimpMusic — no se
     * inventan mensajes sin coordinarlo con ese servidor de terceros, tal como ya advertía esa fila del
     * registro): cada [HEARTBEAT_INTERVAL_MS] se vuelve a llamar a [applyTransport] con la ÚLTIMA
     * posición/estado conocidos de la sala (sin esperar un evento nuevo) — [session.positionAt] ya
     * extrapola esa posición cruda contra el reloj del servidor, así que cuanto más tiempo pase desde
     * el último evento real, más se corrige el reloj local hacia donde el anfitrión realmente va.
     * Mismo camino de corrección que el evento-driven (SyncCorrection.correct, estiramiento ±2%),
     * ningún mensaje de red nuevo — solo otro disparador para el mismo código.
     *
     * Cadencia moderada (regla de batería, AGENTS.md #7): mismo intervalo que el ping de
     * [ServerClock] (15s). Vive tanto como [start] (mismo scope que las demás corrutinas de la
     * sala), pero cada disparo es barato y no hace nada — ni siquiera calcula una posición corregida
     * — salvo que [ListenTogetherSession.state] diga en ESE momento que se sigue a un anfitrión con
     * la música sonando.
     */
    private suspend fun guestPositionHeartbeat() {
        while (true) {
            delay(HEARTBEAT_INTERVAL_MS)
            val state = session.state.value
            if (!state.inRoom || state.isHost) continue
            val service = serviceFlow.value ?: continue
            if (!state.isPlaying || pausedLocally) continue
            remoteDepth.incrementAndGet()
            try {
                applyTransport(service, state.isPlaying, state.position, state.currentTrack, state.lastActionServerTime)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Heartbeat failed to re-apply room position")
            } finally {
                remoteDepth.decrementAndGet()
            }
        }
    }

    /**
     * A late guest lands where the room IS once its audio can start, not 15 s later on the heartbeat.
     *
     * A guest loads the room's track at the room's position as computed when the command arrived, and then spends the resolve and
     * the start buffer (one to three seconds) getting there: when it starts playing it is that far behind, and the same after a
     * mid-song stall. Likewise a guest that joined before its clock was calibrated used the room's position uncorrected. So on the
     * player's BUFFERING→READY edge, and once when the clock calibrates, the room's last known state goes through [applyTransport]
     * again — the heartbeat's own path, with its own guards (pausedLocally, the wrong track reloaded once, capToTrack, main thread),
     * which only jumps past [SyncCorrection.MAX_TRIM_MS] and trims below it. [GuestRealignGate] keeps a slow network from turning it
     * into a seek loop: the READY a realign's own jump causes is not realigned, and READY edges realign at most every
     * [REALIGN_MIN_SPACING_MS].
     */
    private suspend fun realignGuestWhenAudioIsReady() {
        merge(
            readyAfterBuffering.drop(1).map { true },
            session.clockReadyCount.drop(1).map { false },
        ).collect { afterBuffering ->
            val state = session.state.value
            if (!state.inRoom || state.isHost) return@collect
            if (!realignGate.shouldRealign(afterBuffering, android.os.SystemClock.elapsedRealtime(), state.isPlaying, pausedLocally)) {
                return@collect
            }
            val service = serviceFlow.value ?: return@collect
            remoteDepth.incrementAndGet()
            try {
                val seeked = applyTransport(service, state.isPlaying, state.position, state.currentTrack, state.lastActionServerTime)
                realignGate.onRealigned(seeked)
                Timber.tag(TAG).i("Guest realigned to the room after %s (jumped=%b)", if (afterBuffering) "buffering" else "clock calibration", seeked)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to realign to the room")
            } finally {
                remoteDepth.decrementAndGet()
            }
        }
    }

    /**
     * Row 796: looks at the guest's track again when its player left the room's track by itself, or when [GuestTrackGuard] said to
     * look again later — the heartbeat's own path through [applyTransport], one pass per request, never a loop of its own.
     */
    private suspend fun recheckGuestTrack() {
        guestTrackCheck.drop(1).collect {
            val state = session.state.value
            if (!state.inRoom || state.isHost) return@collect
            val service = serviceFlow.value ?: return@collect
            remoteDepth.incrementAndGet()
            try {
                applyTransport(service, state.isPlaying && !pausedLocally, state.position, state.currentTrack, state.lastActionServerTime)
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to recheck the room's track")
            } finally {
                remoteDepth.decrementAndGet()
            }
        }
    }

    /** Asks [recheckGuestTrack] for one pass in [inMs], replacing any pass still pending. Main thread only. */
    private fun scheduleTrackRecheck(inMs: Long) {
        trackRecheck?.cancel()
        trackRecheck = bridgeScope?.launch {
            delay(inMs)
            guestTrackCheck.update { it + 1 }
        }
    }

    /**
     * The host's side of the heartbeat: re-anchors the room when the host has drifted from what it last told it.
     *
     * The host publishes its position only on events. When its audio starts later than the change_track it published at 0 (a slow
     * resolve), [publishPlayPauseAsHost] already republishes PLAY with the real position on the buffering-to-playing edge; this catches
     * whatever that edge missed (a dip too short for the StateFlow to deliver, a lost send, a tempo other than 1.0×, a send made
     * before the clock was calibrated). It compares what the host HEARS with where its last published anchor says the room is, and
     * only past [HOST_DRIFT_REPUBLISH_MS] sends a PLAY, the same message every resume already sends (Aura's server opens a buffer
     * barrier only on change_track/seek, never on play). Same cadence as the guest's heartbeat; does nothing unless hosting with
     * music playing.
     */
    private suspend fun hostDriftHeartbeat() {
        while (true) {
            delay(HEARTBEAT_INTERVAL_MS)
            val state = session.state.value
            if (!state.inRoom || !state.isHost || applyingRemote) continue
            if (!playIntent.value || !isPlayingNow.value) continue
            val service = serviceFlow.value ?: continue
            // Drift is measured on the server's clock: without it there is nothing to compare against.
            if (session.serverNow() == null) continue
            val anchor = session.lastSentAnchor ?: continue
            val (currentId, heard) = onMain { runCatching { service.player.currentMediaItem?.mediaId }.getOrNull() to safePosition(service) }
            // Only for the track the room knows the host is on; a track change publishes its own anchor.
            if (currentId == null || currentId != lastPublishedTrackId) continue
            val room = session.positionAt(anchor.position, anchor.playing, anchor.serverTime)
            if (!hostDriftNeedsRepublish(heard, room)) continue
            Timber.tag(TAG).i("Host drifted %d ms from the room — republishing PLAY", heard - room)
            session.sendPlaybackAction(
                action = PlaybackActions.PLAY,
                trackId = "",
                position = heard,
                trackInfo = null,
            )
        }
    }

    /**
     * Devuelve la velocidad que el usuario tenía antes de que la sala empezara a corregir.
     *
     * Exactamente su valor, no "más o menos 1.0": `Player.setOffloadEnabled` decide si pedir soporte
     * de cambio de velocidad comparando `speed != 1f`, así que un 1.0000001 residual dejaría el
     * audio offload rechazado para siempre después de una sala — batería perdida sin que nada lo
     * diga.
     */
    private fun restoreUserTempo(player: Player? = null) {
        trimEnd?.cancel()
        trimEnd = null
        val tempo = syncUserTempo ?: return
        syncUserTempo = null
        val target = player ?: runCatching { serviceFlow.value?.player }.getOrNull() ?: return
        if (target.playbackParameters.speed != tempo) {
            target.playbackParameters = target.playbackParameters.withSpeed(tempo)
        }
    }

    /**
     * Row 744 (P2-2): inside a room every device plays at [ROOM_TEMPO]. The protocol, shared with Metrolist, carries no tempo:
     * a host at 1.25× drifted from its own anchor and republished every 15 s, and a guest at 1.25× ran ahead of the room and
     * jumped back on every heartbeat. The speed the user had is given back when the room ends; «Tempo y tono» shows why its
     * speed control is gone meanwhile. Event-driven: runs only when the device enters or leaves a room.
     */
    private suspend fun lockTempoInRoom() {
        session.state
            .map { it.inRoom }
            .distinctUntilChanged()
            .collect { inRoom -> onMain { if (inRoom) lockRoomTempo(listeningTo) else unlockRoomTempo(listeningTo) } }
    }

    /** Row 849 (owner decision B2): only the host decides the order. On each change of role, never on a timer (rule 7). */
    private suspend fun holdShuffleForGuests() {
        session.state
            .map { it.inRoom && !it.isHost }
            .distinctUntilChanged()
            .collect { guest -> onMain { applyGuestShuffle(guest) } }
    }

    /** Main thread only. Without a service the hold waits: [attachListener] applies it to the next player. */
    private fun applyGuestShuffle(guest: Boolean) {
        val service = serviceFlow.value ?: return
        val shuffleOn = runCatching { service.player.shuffleModeEnabled }.getOrNull() ?: return
        val wanted = shuffleHold.onRole(guest, shuffleOn) ?: return
        service.setShuffleForRoom(wanted)
    }

    private fun lockRoomTempo(player: Player?) {
        if (player == null) return
        // Row 1482: a «Transición DJ» stretch still easing back is not the user's tempo (it reads as 1.0).
        if (tempoBeforeRoom == null) {
            tempoBeforeRoom = syncUserTempo
                ?: (serviceFlow.value?.djUserPlaybackParameters(player.playbackParameters) ?: player.playbackParameters).speed
        }
        if (player.playbackParameters.speed != ROOM_TEMPO) player.playbackParameters = player.playbackParameters.withSpeed(ROOM_TEMPO)
    }

    private fun unlockRoomTempo(player: Player?) {
        val tempo = tempoBeforeRoom ?: return
        tempoBeforeRoom = null
        // The room's trim is over with the room: nothing may set the room's speed back after this.
        trimEnd?.cancel()
        trimEnd = null
        syncUserTempo = null
        if (player != null && player.playbackParameters.speed != tempo) {
            player.playbackParameters = player.playbackParameters.withSpeed(tempo)
        }
    }

    /**
     * Row 821: may an automatic path play this guest again after its service paused it on a failure? Says once, when the guest gives
     * up, why it stays paused (shared log, numbers only; and a notice). Main thread only.
     */
    private fun failureResumeMayPlay(service: MusicService): Boolean =
        when (val step = failureResume.decide(android.os.SystemClock.elapsedRealtime(), service.pausedByForegroundRefusal)) {
            is GuestFailureResumeStep.Resume -> true
            GuestFailureResumeStep.Wait, GuestFailureResumeStep.Hold -> false
            is GuestFailureResumeStep.GiveUp -> {
                Timber.tag(TAG).i(guestRetryExhaustedLogLine(step.attempts, step.reason))
                runCatching {
                    android.widget.Toast.makeText(
                        service,
                        iad1tya.echo.music.R.string.listen_together_guest_retry_exhausted,
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
                false
            }
        }

    private suspend fun applyTransport(
        service: MusicService,
        roomPlaying: Boolean,
        position: Long,
        roomTrack: TrackInfo?,
        anchorServerTime: Long,
        fromRoomCommand: Boolean = false,
    ): Boolean = remoteOnMain {
        // A synchronized start (W2) holds this device paused until its start time, whoever asks: [holdForSynchronizedStart] starts it.
        val isPlaying = roomPlaying && !syncStartHolds(session.state.value.syncStart, roomTrack?.id)
        // True only when this call jumped the playhead (SyncAction.Resync): see [realignGuestWhenAudioIsReady].
        var seeked = false
        // Correct the position for however long the command spent in flight; ServerClock falls back
        // to the raw value whenever it is not calibrated yet.
        val player = runCatching { service.player }.getOrNull() ?: return@remoteOnMain false
        // Row 821: a guest its service paused on a failure is played again by the room's automatic paths only a few times, spaced
        // out, and never after a refused foreground start; the room's own commands still apply at once.
        if (!fromRoomCommand && isPlaying && !player.playWhenReady && service.pausedByPlaybackFailure && !failureResumeMayPlay(service)) {
            return@remoteOnMain false
        }
        val localDuration = if (roomTrack != null && player.currentMediaItem?.mediaId == roomTrack.id) player.duration else 0L
        // Row 796: re-applied later (heartbeat, realign, recheck), an uncalibrated clock or a missing anchor no longer means «the
        // room is where its last command was»: see [roomPositionNow].
        val roomPosition = roomPositionNow(
            trackId = roomTrack?.id,
            position = position,
            playing = isPlaying,
            anchorServerTime = anchorServerTime,
            serverNow = session.serverNow(),
            receipt = roomReceipt,
            nowMs = android.os.SystemClock.elapsedRealtime(),
        )
        val corrected = capToTrack(roomPosition, roomTrack, localDuration)
        if (roomTrack != null && roomTrack.id.isNotBlank() && player.currentMediaItem?.mediaId != roomTrack.id) {
            val previous = player.previousMediaItemIndex
            val cameFromRoomTrack = previous != androidx.media3.common.C.INDEX_UNSET && player.getMediaItemAt(previous).mediaId == roomTrack.id
            // A state read before the hop to this thread may be older than the track the room has since moved to: never reload that.
            if (session.state.value.currentTrack?.id != roomTrack.id) return@remoteOnMain false
            // Row 796: bounded reloads, then hold — never a song the room did not choose, and never a reload loop.
            val step = trackGuard.decide(
                roomTrackId = roomTrack.id,
                loadedId = player.currentMediaItem?.mediaId,
                cameFromRoomTrack = cameFromRoomTrack,
                roomPositionMs = roomPosition,
                roomDurationMs = roomTrack.duration,
                roomPlaying = isPlaying,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
            // Row 797: numbers only (rule 4). A reload is bounded per track; a hold is written only when it actually stops the music.
            if (step is GuestTrackStep.Reload) Timber.tag(TAG).i("SYNC_TRACK server=%s step=reload attempt=%d", serverKind(), step.attempt)
            if (step == GuestTrackStep.Hold && player.playWhenReady) Timber.tag(TAG).i("SYNC_TRACK server=%s step=hold", serverKind())
            when (step) {
                is GuestTrackStep.Reload -> playTrack(service, roomTrack, keepPosition = corrected, playWhenReady = isPlaying)
                is GuestTrackStep.Wait -> scheduleTrackRecheck(step.inMs)
                GuestTrackStep.Hold -> if (player.playWhenReady) player.pause()
                GuestTrackStep.OnRoomTrack -> Unit
            }
            return@remoteOnMain false
        }
        // ALCANZAR ESTIRANDO EL TIEMPO, como Sonos / AirPlay 2 — no saltando.
        //
        // 🔴 PETICIÓN DEL DUEÑO (2026-09-17): *"hazlo entonces como lo hace Sonos o AirPlay"*, tras
        // preguntar por qué esto nunca sonaba sincronizado del todo.
        //
        // Antes esto era `if (|error| > 750 ms) seekTo(...)`, y ese umbral no tenía ningún valor
        // bueno: pequeño, saltas a cada rato y cada salto es un corte audible; grande, aceptas hasta
        // tres cuartos de segundo de desfase como normal. El salto era la herramienta equivocada.
        // [SyncCorrection] elige entre tres regímenes y el porqué de cada número está allí.
        //
        // Solo mientras SUENA: con la reproducción parada no hay nada que converger, y tocar la
        // velocidad de un reproductor en pausa no alinea nada.
        if (isPlaying) {
            // Inside a room the base speed is always [ROOM_TEMPO] (row 744, [lockTempoInRoom]): the protocol carries no
            // tempo, so a guest at 1.25× ran ahead of the room and jumped back on every heartbeat.
            val userTempo = ROOM_TEMPO
            // El anfitrión ya publicó lo que OYE, así que aquí se compara contra lo que oigo yo:
            // resto el retardo de mi propia salida. Ver [OutputLatency] — así los dos extremos se
            // compensan solos y el caso "los dos por Bluetooth" no sobrecorrige.
            val errorMs = OutputLatency.syncErrorMs(
                myPositionMs = player.currentPosition,
                hostPositionMs = corrected,
                myLatencyMs = outputLatencyMs(service),
            )
            val action = SyncCorrection.correct(
                errorMs = errorMs,
                targetMs = corrected,
            )
            // Row 797: one line per decision that changes (repeats throttled), numbers only: why this device drifted.
            val label = syncActionLabel(action)
            if (syncLogGate.shouldLog(label, android.os.SystemClock.elapsedRealtime())) {
                Timber.tag(TAG).i(
                    "SYNC_DECISION server=%s drift_ms=%d action=%s speed=%.4f clock=%b anchored=%b",
                    serverKind(),
                    errorMs,
                    label,
                    SyncCorrection.playerSpeed(userTempo, action),
                    session.serverNow() != null,
                    anchorServerTime > 0L,
                )
            }
            trimEnd?.cancel()
            trimEnd = null
            if (action is SyncAction.Resync) {
                service.internalSeek { player.seekTo(action.positionMs) } // row 1180: room sync, not a local user seek
                seeked = true
            }

            val target = SyncCorrection.playerSpeed(userTempo, action)
            // Recordar el tempo del usuario SOLO mientras se corrige; en cuanto deja de corregirse
            // se suelta, para que la próxima lectura vuelva a salir del reproductor.
            syncUserTempo = if (action is SyncAction.Trim) userTempo else null
            // El tono NO se toca: `withSpeed` conserva el `pitch` del usuario, y es lo que hace que
            // el estirado sea inaudible en vez de desafinar la canción.
            if (player.playbackParameters.speed != target) {
                player.playbackParameters = player.playbackParameters.withSpeed(target)
            }
            if (action is SyncAction.Trim) {
                // Back to the normal speed once the gap is closed, not 15 s later at the next heartbeat (row 744).
                val closeMs = SyncCorrection.trimDurationMs(errorMs, action.speed)
                trimEnd = bridgeScope?.launch(Dispatchers.Main.immediate) {
                    delay(closeMs)
                    restoreUserTempo()
                }
            }
        } else {
            restoreUserTempo(player)
        }
        // playWhenReady, not isPlaying: a track that is still buffering reports isPlaying=false
        // while already committed to playing, so comparing against it re-issues play() every tick
        // and, worse, lets a stale pause land on a track that was about to start.
        if (isPlaying && !player.playWhenReady) {
            // A guest whose app has just been opened has never prepared anything, and `play()` on an
            // IDLE player is a no-op that leaves the room playing alone. PlayerConnection.play() used
            // to hide this; the service player has to be told.
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        } else if (!isPlaying && player.playWhenReady) {
            player.pause()
        }
        seeked
    }

    /**
     * Loads the host's track and queue.
     *
     * Built straight from the room's own [TrackInfo] — deliberately NOT by resolving metadata from
     * the catalogue first (the old implementation did that via YouTube.queue and it is what made
     * guests stall on a network round trip per track). The stream itself is still resolved
     * locally by MusicService: the room only ever carries ids.
     */
    private suspend fun playTrack(
        service: MusicService,
        info: TrackInfo,
        keepPosition: Long = 0L,
        playWhenReady: Boolean,
    ) {
        val (ordered, startIndex) = roomPlaybackOrder(info, session.state.value.queue)
        Timber.tag(TAG).i("Guest loading %s at %d of %d playWhenReady=%b", info.id.asLogToken(), startIndex, ordered.size, playWhenReady)

        // Dispatchers.Main is mandatory, not tidiness: Media3 throws if the player is touched off
        // the main thread, and this collector runs on the bridge scope (Default).
        remoteOnMain {
            val items = ordered.map { it.toRoomMediaItem() }
            val player = runCatching { service.player }.getOrNull() ?: return@remoteOnMain
            // La cola de la sala la manda el ANFITRIÓN, así que el servicio tiene que saber que la suya
            // ya no es la que estaba puesta antes. Si no, a cinco canciones del final paginaba la cola
            // anterior del invitado DENTRO de la sala — canciones que el anfitrión nunca puso. Es el mismo
            // agujero que el dueño reportó en Android Auto (2026-09-17); ver `adoptDirectQueue`, que
            // además fija el título en el mismo sitio.
            // A new queue, as adoptExternalQueue and playQueue count it: a radio seed still in flight from before this load then
            // settles as a stale no-op (see MusicService.queueGeneration) instead of trimming the room's upcoming songs.
            service.queueGeneration++
            service.adoptDirectQueue(items = items, title = "Listen Together", startIndex = startIndex)
            player.setMediaItems(items, startIndex, keepPosition.coerceAtLeast(0L))
            // prepare() + the intent decided by the caller, in that order and BEFORE anything can
            // observe the player: `setMediaItems` alone leaves an idle player idle (nothing ever
            // loads), and leaving playWhenReady to be corrected afterwards is the race upstream
            // calls out — the guest wins it and plays in a room the host has paused.
            player.playWhenReady = playWhenReady
            player.prepare()
        }
    }

    /**
     * Row 616: moves the player to [info] WITHOUT rebuilding its list, when the list it already holds is exactly what the room would load
     * from that track on. Returns false (and touches nothing) otherwise, and the caller loads the room's queue as before.
     */
    private fun advanceInPlace(
        service: MusicService,
        info: TrackInfo,
        upcomingIds: List<String>,
        startAt: Long,
        playWhenReady: Boolean,
    ): Boolean {
        val player = runCatching { service.player }.getOrNull() ?: return false
        val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val index = reuseIndexInPlace(have, info.id, upcomingIds, player.currentMediaItemIndex)
        if (index < 0) return false
        player.seekTo(index, startAt.coerceAtLeast(0L))
        player.playWhenReady = playWhenReady
        if (player.playbackState == androidx.media3.common.Player.STATE_IDLE) player.prepare()
        Timber.tag(TAG).i("Guest advanced in place to index %d of %d", index, have.size)
        refreshAroundCurrent(service, info)
        return true
    }

    /**
     * Row 2101: gives the guest the room's list without touching the song it is playing. Returns false (and touches nothing) when the
     * player is not on [info] or has nothing prepared, and the caller loads the room's queue. Main thread only.
     */
    private fun refreshAroundCurrent(
        service: MusicService,
        info: TrackInfo,
    ): Boolean {
        val player = runCatching { service.player }.getOrNull() ?: return false
        if (player.currentMediaItem?.mediaId != info.id) return false
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return false
        val (ordered, startIndex) = roomPlaybackOrder(info, session.state.value.queue)
        val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        val index = player.currentMediaItemIndex
        val upcoming = ordered.drop(startIndex + 1)
        val kept = upcomingToKeep(have.drop(index + 1), upcoming.map { it.id })
        val beforeChanged = have.take(index) != ordered.take(startIndex).map { it.id }
        if (!beforeChanged && kept == upcoming.size && have.size == index + 1 + kept) return true
        val items = ordered.map { it.toRoomMediaItem() }
        service.queueGeneration++
        service.adoptDirectQueue(items = items, title = "Listen Together", startIndex = startIndex)
        if (index + 1 + kept < player.mediaItemCount) player.removeMediaItems(index + 1 + kept, player.mediaItemCount)
        if (kept < upcoming.size) player.addMediaItems(items.drop(startIndex + 1 + kept))
        if (beforeChanged) {
            if (index > 0) player.removeMediaItems(0, index)
            if (startIndex > 0) player.addMediaItems(0, items.take(startIndex))
        }
        Timber.tag(TAG).i("Guest queue updated around the playing song (kept=%d of %d)", kept, upcoming.size)
        return true
    }

    /**
     * A room track as a media item.
     *
     * `musicVideoType` is left NULL on purpose: inside a room every client must be on the same
     * rendition, and for listening together that rendition is audio. Letting it be inferred from a
     * catalogue resolve is what produced video-with-no-sound on the guest in upstream's first
     * attempt — here a null type simply plays as a song.
     */
    private fun TrackInfo.toRoomMediaItem(): androidx.media3.common.MediaItem =
        MediaMetadata(
            id = id,
            title = title.ifBlank { id },
            artists =
                listOf(
                    MediaMetadata.Artist(
                        id = null,
                        name = artist.ifBlank { "" },
                    ),
                ),
            duration = (duration / 1000L).let { if (it > Int.MAX_VALUE) Int.MAX_VALUE else if (it <= 0L) -1 else it.toInt() },
            thumbnailUrl = thumbnail.ifBlank { null },
            album =
                album.takeIf { it.isNotBlank() }?.let {
                    MediaMetadata.Album(id = it, title = it)
                },
        ).toMediaItem()

    // ─────────────────────────── host: publish what we do ───────────────────────────

    /**
     * Publishes what is ALREADY playing the moment we become host.
     *
     * Everything else here reacts to a *change* — a track transition, a play/pause. Someone who
     * was already listening and then opens a room produces neither, so without this the room has
     * no state at all and every guest sits in silence waiting for a command that only arrives if
     * the host happens to touch the transport.
     */
    private suspend fun publishCurrentStateOnJoin() {
        session.state
            // Row 744 (P1-8): and again after every `reconnected` — what the host did while its socket was down never reached
            // the room (a send with no socket is dropped). One emission when a cold-start resume makes this device host.
            .map { (it.inRoom && it.isHost) to it.reconnectRevision }
            .distinctUntilChanged()
            .collect { (isHosting, _) ->
                if (isHosting) {
                    publishSnapshot()
                } else {
                    lastPublishedTrackId = null
                    lastPublishedQueueIds = emptyList()
                }
            }
    }

    /**
     * Re-publishes for a guest who arrives later.
     *
     * The server keeps the room's last known state, but only what the host has told it; a guest
     * approved before the host's first command would otherwise join an empty room.
     */
    private suspend fun publishStateWhenSomeoneArrives() {
        session.state
            .map { it.members.size }
            .distinctUntilChanged()
            .collect { count ->
                val state = session.state.value
                if (state.inRoom && state.isHost && count > 1) publishSnapshot()
            }
    }

    /** Everything the host publishes about the current track, read in ONE main-thread hop. */
    private data class HostSnapshot(
        val id: String,
        val trackInfo: TrackInfo,
        val queue: List<TrackInfo>,
        val queueTitle: String,
        val position: Long,
        val playWhenReady: Boolean,
    )

    /**
     * OWNER REPORT 2026-09-14 (crash "Player is accessed on the wrong thread" + guests hearing
     * nothing): this bridge runs on the manager's Dispatchers.Default scope, and every player read
     * the host made there threw. Wrapped reads silently returned null/empty — the room got no track,
     * no queue and a PAUSE — and the unwrapped playWhenReady poll crashed the app on each change.
     * Media3 players may only be touched on the main thread, so every read goes through here.
     */
    private suspend fun <T> onMain(block: () -> T): T = withContext(Dispatchers.Main.immediate) { block() }

    private suspend fun hostSnapshot(service: MusicService): HostSnapshot? = onMain {
        runCatching {
            val player = service.player
            val item = player.currentMetadata ?: return@runCatching null
            if (item.id.isBlank()) return@runCatching null
            HostSnapshot(
                id = item.id,
                trackInfo = item.toTrackInfo(service),
                queue = hostQueueTracks(service),
                queueTitle = service.queueTitle.orEmpty(),
                position = safePosition(service),
                playWhenReady = player.playWhenReady,
            )
        }.onFailure { Timber.tag(TAG).w(it, "Could not read the host's player") }.getOrNull()
    }

    private suspend fun publishSnapshot() {
        // While this device waits at a synchronized start the room already has this track, and its paused player is not the host's
        // intent: someone arriving now (or this device taking over as host) gets the room's state from the server and starts with
        // everyone.
        if (hostHoldingForStart || session.state.value.syncStart?.started == false) return
        val service = serviceFlow.value ?: return
        val snap = hostSnapshot(service) ?: return
        lastPublishedTrackId = snap.id
        lastPublishedQueueIds = snap.queue.map { it.id }
        session.sendPlaybackAction(
            action = PlaybackActions.CHANGE_TRACK,
            trackId = snap.id,
            position = snap.position,
            trackInfo = snap.trackInfo,
            queue = snap.queue,
            queueTitle = snap.queueTitle,
            hostPlaying = snap.playWhenReady,
        )
        // A second command, because change_track alone does not say whether it is running —
        // the server explicitly sets IsPlaying=false on a track change.
        session.sendPlaybackAction(
            action = if (snap.playWhenReady) PlaybackActions.PLAY else PlaybackActions.PAUSE,
            trackId = "",
            position = snap.position,
            trackInfo = null,
        )
        Timber.tag(TAG).i("Published current state to the room: %s", snap.id.asLogToken())
    }

    /** The host's queue as the room sees it, read off the player timeline. */
    private fun hostQueueTracks(service: MusicService): List<TrackInfo> =
        runCatching {
            val player = service.player
            val count = player.mediaItemCount
            // The room cannot carry a 4000-song radio; the window AROUND the cursor is what the
            // guests actually need to follow along.
            val cursor = player.currentMediaItemIndex
            // In the order the host will PLAY it (row 744): with shuffle on, media3 follows its shuffle order, not the timeline's.
            val timeline = player.currentTimeline
            val shuffle = player.shuffleModeEnabled
            hostQueueOrder(
                count = count,
                cursor = cursor,
                window = HOST_QUEUE_WINDOW,
                next = { i -> timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle) },
                previous = { i -> timeline.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle) },
            ) { i -> player.getMediaItemAt(i).mediaId }
                .mapNotNull { i -> player.getMediaItemAt(i).let { item -> item.toQueueTrackInfo() } }
        }.getOrDefault(emptyList())

    private fun androidx.media3.common.MediaItem.toQueueTrackInfo(): TrackInfo? {
        // The app's own MediaMetadata tag (MediaItemExt.metadata); every item the player builds
        // carries one, and the extension's own null-safety keeps a malformed timeline from
        // killing the host's publishes.
        val meta = this.metadata ?: return null
        return TrackInfo(
            id = meta.id,
            title = meta.title,
            artist = meta.artists.joinToString(", ") { a -> a.name },
            album = meta.album?.title.orEmpty(),
            duration = meta.duration.toLong() * 1000L,
            thumbnail = meta.thumbnailUrl.orEmpty(),
        )
    }

    private fun MediaMetadata.toTrackInfo(service: MusicService): TrackInfo =
        TrackInfo(
            id = id,
            title = title,
            artist = artists.joinToString(", ") { it.name },
            album = album?.title.orEmpty(),
            duration = safeDuration(service).takeIf { it > 0L } ?: (duration.toLong().coerceAtLeast(0L) * 1000L),
            thumbnail = thumbnailUrl.orEmpty(),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun publishTrackChangesAsHost() {
        // The SERVICE's now-playing, not the Activity's: it is updated for every transition
        // (including the crossfade swap path, registry row 96) and it outlives every screen.
        serviceFlow
            .filterNotNull()
            .flatMapLatest { service -> service.currentMediaMetadata }
            .filterNotNull()
            .distinctUntilChanged { old, new -> old.id == new.id }
            .collect { item ->
                val service = serviceFlow.value ?: return@collect
                val state = session.state.value
                if (!state.inRoom || !state.isHost || applyingRemote) return@collect
                if (item.id == lastPublishedTrackId) return@collect
                lastPublishedTrackId = item.id
                Timber.tag(TAG).i("Host publishing track change: %s", item.id.asLogToken())
                val (trackInfo, queue, queueTitle) = onMain {
                    Triple(item.toTrackInfo(service), hostQueueTracks(service), service.queueTitle.orEmpty())
                }
                lastPublishedQueueIds = queue.map { it.id }
                // Read before this change_track replaces it: whether guests carry «playing» over to the new track (lastRoomPlaying).
                val roomWasPlaying = session.lastSentAnchor?.playing != false
                val changeHostPlaying = changeTrackHostPlaying(isPlayingNow.value, playIntent.value, hostHoldingForStart)
                session.sendPlaybackAction(
                    action = PlaybackActions.CHANGE_TRACK,
                    trackId = item.id,
                    position = 0L,
                    trackInfo = trackInfo,
                    queue = queue,
                    queueTitle = queueTitle,
                    // P2-5: whether the host plays it NOW (Aura's server used to force "playing"). When the intent is still settling
                    // this says no, and the PLAY below, which says yes, is what starts the room.
                    hostPlaying = changeHostPlaying,
                )
                // change_track alone leaves the room paused: the server sets IsPlaying=false on
                // every track change. The host's own play state does NOT change when one playing
                // track follows another, so nothing else would ever send this and guests would
                // load each new track and sit there stopped.
                //
                // Whether the host is actually going to play this, decided by WAITING rather
                // than by sampling. Reading playWhenReady inline was wrong twice over: it is
                // false while a next-track buffers, and false again for a moment while the
                // player is rebuilt for a track the host picked from a list — so the PLAY that
                // guests depend on was dropped on exactly the transitions it exists for. A host
                // who is genuinely paused simply never satisfies this and the room stays paused.
                val started =
                    withTimeoutOrNull(PLAY_SETTLE_TIMEOUT_MS) {
                        // playWhenReady, not isPlaying: the intent flips the moment the load path
                        // commits, while audible playback waits for the stream URL to resolve —
                        // which can take longer than any reasonable timeout. Read from the
                        // listener's own flows, so no polling of the player is needed at all.
                        while (!playIntent.value && !isPlayingNow.value) {
                            delay(PLAY_SETTLE_POLL_MS)
                        }
                    } != null
                if (started) {
                    // Row 817: whether the PLAY guests depend on after a track change was sent at all, and what decides a synchronized start.
                    Timber.tag(TAG).i("Host publishing PLAY after track change (changeHostPlaying=%s roomWasPlaying=%b)", changeHostPlaying, roomWasPlaying)
                    session.sendPlaybackAction(
                        action = PlaybackActions.PLAY,
                        trackId = "",
                        position = onMain { safePosition(service) },
                        trackInfo = null,
                        // The PLAY that starts this track: Aura's server starts everyone together on it if the room was paused.
                        hostPlaying = playStartsTogether(changeHostPlaying, roomWasPlaying, isPlayingNow.value),
                    )
                } else {
                    Timber.tag(TAG).i("Host track change: no PLAY, the host did not start it within %d ms", PLAY_SETTLE_TIMEOUT_MS)
                }
            }
    }

    private suspend fun publishPlayPauseAsHost() {
        // No `distinctUntilChanged`: a StateFlow already conflates equal values, and asking for it
        // again is a compile error in this project (the operator is deprecated on StateFlow).
        isPlayingNow
            .collect { isPlaying ->
                // A synchronized start (W2): this host's own start is already the room's. Consumed before any other check: the edge
                // can be collected while startTogether is still applying it, and a flag left set would swallow a later real PLAY.
                if (isPlaying && playIntent.value && ownSyncStartEdge.getAndSet(false)) return@collect
                val service = serviceFlow.value ?: return@collect
                val state = session.state.value
                if (!state.inRoom || !state.isHost || applyingRemote) return@collect
                // A host that merely buffers reports isPlaying=false, indistinguishable from a
                // user pause — and publishing it stops the WHOLE room on one device's hiccup.
                // playWhenReady carries the intent, so a dip where the two disagree is not news.
                val intent = playIntent.value
                if (isPlaying != intent) return@collect
                if (!intent) ownSyncStartEdge.set(false)
                // Its pause at a synchronized start's barrier is the room's, not the host pausing it.
                if (hostHoldingForStart) return@collect
                val position = onMain { safePosition(service) }
                Timber.tag(TAG).i("Host publishing %s", if (intent) "PLAY" else "PAUSE")
                session.sendPlaybackAction(
                    action = if (intent) PlaybackActions.PLAY else PlaybackActions.PAUSE,
                    // Deliberately EMPTY. The server rejects a play/pause whose trackId does
                    // not match the track it is holding ("stale_track") and drops it silently;
                    // sending nothing makes it fill in its own current track, which is always
                    // right.
                    trackId = "",
                    position = position,
                    trackInfo = null,
                )
            }
    }

    /**
     * Republishes the queue whenever the host's own queue changes — upstream's `publishQueueAsHost`.
     *
     * Without it the room only ever learns the queue that rode along with a track change, so
     * everything the host adds mid-song (añadir a la cola, the infinite radio extending itself,
     * reordenar) is invisible until the NEXT song starts, and a guest that reaches the end of the
     * short queue it was given plays on alone.
     */
    private suspend fun publishQueueAsHost() {
        // Same as above: the counter is a StateFlow, so consecutive equal values never arrive twice.
        timelineRevision
            .collect {
                val service = serviceFlow.value ?: return@collect
                val state = session.state.value
                if (!state.inRoom || !state.isHost || applyingRemote) return@collect
                val (queue, title) = onMain { hostQueueTracks(service) to service.queueTitle.orEmpty() }
                if (queue.isEmpty()) return@collect
                val ids = queue.map { it.id }
                // The timeline also changes for reasons the room already knows about (the track
                // change publishes its own queue); only a genuinely different list is news.
                if (ids == lastPublishedQueueIds) return@collect
                lastPublishedQueueIds = ids
                Timber.tag(TAG).i("Host publishing queue of %d track(s)", queue.size)
                session.sendQueue(queue, title)
            }
    }

    /**
     * Row 2101: an approved suggestion joins the host's REAL queue. The server only adds it to the room's copy, which the host's next
     * publish replaces, so approving one played nothing. [publishQueueAsHost] tells the room.
     */
    private suspend fun queueApprovedSuggestions() {
        session.approvedSuggestions.collect { track ->
            val service = serviceFlow.value ?: return@collect
            onMain { service.addToQueue(listOf(track.toRoomMediaItem())) }
            Timber.tag(TAG).i("Approved suggestion added to the queue: %s", track.id.asLogToken())
        }
    }

    // ─────────────────────────── the buffer barrier ───────────────────────────

    /**
     * Answers the barrier for OURSELVES: when the room says it is waiting on this device, report
     * readiness once the ROOM's track is the loaded item and the player is READY with it.
     *
     * This used to answer after 2 s whatever the player was doing, and from `bufferedPercentage` (a
     * share of the whole song, of whatever item was loaded — the previous song still counted). In a
     * synchronized start (Aura's server with W2, [holdForSynchronizedStart]) every device waits paused
     * for these answers and starts together when the last one arrives. In an old-style barrier
     * (Metrolist, an older Aura server or host) the answer changes nothing audible: it only feeds the
     * «Esperando a X» indicator, which the session caps at [BUFFER_WAIT_INDICATOR_MAX_MS]. A device that never gets ready is the
     * server's timeout to release. Driven by the listener's events: nothing is polled while the room
     * waits.
     */
    private suspend fun answerBufferBarrier() {
        var answered: Pair<Int, String>? = null
        combine(
            session.state
                .map { s ->
                    // The track the barrier itself names; the room's current track only when it names none. A buffer_wait can arrive
                    // before the change_track it is about, and answering about the old track would be answering the wrong question.
                    val trackId = s.bufferWaitTrackId.ifBlank { s.currentTrack?.id }
                    Triple(s.bufferWaitRevision, s.inRoom && s.selfUserId.isNotBlank() && s.selfUserId in s.waitingFor, trackId)
                }.distinctUntilChanged(),
            playerReadiness,
        ) { (revision, waitingOnMe, trackId), (loadedId, playbackState) ->
            Triple(waitingOnMe, revision, trackId?.takeIf { bufferBarrierReady(it, loadedId, playbackState) })
        }.collect { (waitingOnMe, revision, readyTrackId) ->
            // The barrier is over (or the room state was reset): the next one is answered whatever its revision.
            if (!waitingOnMe) answered = null
            if (!waitingOnMe || readyTrackId == null) return@collect
            // Keyed by revision AND track: the same barrier answered for one track is still unanswered for another.
            val key = revision to readyTrackId
            if (key == answered) return@collect
            answered = key
            Timber.tag(TAG).i("Buffer barrier: ready on %s", readyTrackId.asLogToken())
            session.reportBufferReady(readyTrackId)
        }
    }

    /**
     * A synchronized start (Aura's rooms with the server change W2). While the room holds a barrier, every device — the host too —
     * waits PAUSED at the start position; when the `play` that closes it names a start time, each one plays at that moment on the
     * server's clock, early by its own output latency so the sound leaves every speaker together (row 262). Without a hold
     * (Metrolist's server, an older Aura server or host) nothing here runs. Driven by the room state: one timer per start, no polling.
     */
    private suspend fun holdForSynchronizedStart() {
        // Sequential: collectLatest cancels and JOINS the previous block before running the next one.
        var pending: SyncStart? = null
        // The service is part of the key: a hold that arrived while no player existed is held (or let go) once one does.
        combine(session.state.map { s -> s.syncStart.takeIf { s.inRoom } }, serviceFlow) { hold, service -> hold to service }
            .distinctUntilChanged()
            .collectLatest { (hold, service) ->
                if (hold == null || hold.started) {
                    val dropped = hold == null && pending != null
                    // Row 816 (C2): whether the hold that let go had been told its start time.
                    val startTimeNamed = (pending?.startAtServerTime ?: 0L) > 0L
                    pending = null
                    // Let go without having started (the start time never came, the room paused, or we left): follow the room as before.
                    if (dropped && service != null) {
                        followRoomAfterHold(service, startTimeNamed)
                    } else {
                        // Over either way: with no player to resume, a host left «holding» would never publish a play or pause again.
                        hostHoldingForStart = false
                    }
                    return@collectLatest
                }
                pending = hold
                service ?: return@collectLatest
                holdAtStart(service, hold)
                if (hold.startAtServerTime <= 0L) return@collectLatest
                val timing = syncStartTiming(hold.startAtServerTime, session.serverNow(), outputLatencyMs(service), hold.position)
                if (timing != null) delay(timing.waitMs)
                if (startTogether(service, hold, timing?.fromPosition)) return@collectLatest
                // Not cancellable: marking the hold as started re-emits it, and the room must still be followed after that.
                withContext(NonCancellable) {
                    pending = null
                    session.markSyncStartStarted(hold)
                    followRoomAfterHold(service, startTimeNamed = hold.startAtServerTime > 0L)
                }
            }
    }

    /** Pauses on the hold's track, at the start position. A device still loading it gets it paused from [watchRoomForGuests]. */
    private suspend fun holdAtStart(
        service: MusicService,
        hold: SyncStart,
    ) = remoteOnMain {
        val player = runCatching { service.player }.getOrNull() ?: return@remoteOnMain
        if (player.currentMediaItem?.mediaId != hold.trackId) return@remoteOnMain
        remoteDepth.incrementAndGet()
        try {
            if (session.state.value.isHost) hostHoldingForStart = true
            if (player.playWhenReady) player.pause()
            if (kotlin.math.abs(player.currentPosition - hold.position) > SyncCorrection.IN_SYNC_MS) {
                service.internalSeek { player.seekTo(hold.position) } // row 1180: room sync, not a local user seek
            }
        } finally {
            remoteDepth.decrementAndGet()
        }
        Timber.tag(TAG).i("Synchronized start: holding %s at %d", hold.trackId.asLogToken(), hold.position)
    }

    /**
     * Plays the held track from [fromPosition], now. False when there was nothing to time ([fromPosition] null) or the player is not on
     * the hold's track, and then the caller follows the room as before. A guest the user paused stays paused (row 647).
     */
    private suspend fun startTogether(
        service: MusicService,
        hold: SyncStart,
        fromPosition: Long?,
    ): Boolean = remoteOnMain {
        val hosting = session.state.value.isHost
        val player = runCatching { service.player }.getOrNull()
        if (fromPosition == null || player == null || player.currentMediaItem?.mediaId != hold.trackId) {
            return@remoteOnMain false
        }
        hostHoldingForStart = false
        // Started from here on, on this thread: whatever applies the room after this line no longer holds the player.
        session.markSyncStartStarted(hold)
        if (!hosting && pausedLocally) return@remoteOnMain true
        remoteDepth.incrementAndGet()
        try {
            if (kotlin.math.abs(player.currentPosition - fromPosition) > SyncCorrection.IN_SYNC_MS) {
                service.internalSeek { player.seekTo(fromPosition) } // row 1180: room sync, not a local user seek
            }
            if (hosting && !player.playWhenReady) ownSyncStartEdge.set(true)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        } finally {
            remoteDepth.decrementAndGet()
        }
        Timber.tag(TAG).i("Synchronized start: playing %s from %d", hold.trackId.asLogToken(), fromPosition)
        true
    }

    /**
     * After a hold that did not start on time: the host plays (that was its intent), a guest takes the room's state as it is — or,
     * when the hold never learnt its start time, asks the room first ([guestAfterHoldRelease], row 816).
     */
    private suspend fun followRoomAfterHold(
        service: MusicService,
        startTimeNamed: Boolean,
    ) {
        val wasHostHolding = hostHoldingForStart
        hostHoldingForStart = false
        val state = session.state.value
        if (wasHostHolding) {
            onMain {
                val player = runCatching { service.player }.getOrNull() ?: return@onMain
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                if (!player.playWhenReady) player.play()
            }
            return
        }
        if (!state.inRoom || state.isHost) return
        val plan = guestAfterHoldRelease(startTimeNamed, state.isPlaying)
        if (plan.askRoom) {
            Timber.tag(TAG).i("Synchronized start let go without a start time — asking the server where the room is")
            session.requestSync()
        }
        if (!plan.applyRoomState) return
        remoteDepth.incrementAndGet()
        try {
            // Row 821: a released hold carries out the room's own command (once per hold), so the failure-resume gate does not apply.
            applyTransport(service, state.isPlaying && !pausedLocally, state.position, state.currentTrack, state.lastActionServerTime, fromRoomCommand = true)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to follow the room after a synchronized start")
        } finally {
            remoteDepth.decrementAndGet()
        }
    }

    /**
     * A track id as it may appear in the SHARED log.
     *
     * Regla 4 del registro de regresiones: nothing about what the user is listening to — titles,
     * artists, IDs — goes into `filesDir/logs/app.log`, because that is the file they hand to someone
     * else from Ajustes ▸ Registros. These three lines used to write the raw videoId.
     *
     * Dropping the id outright would make a room undiagnosable, though: the whole question when two
     * phones disagree is whether they think they are on the SAME track. A truncated SHA-256 answers
     * exactly that and nothing else — the same track yields the same token on the host and on the
     * guest, and the token says nothing about the song to anyone reading the log.
     */
    private fun String.asLogToken(): String =
        runCatching {
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(toByteArray())
            digest.take(3).joinToString("") { b -> "%02x".format(b) }
        }.getOrDefault("?")

    /**
     * La posición que el anfitrión PUBLICA: lo que está oyendo, no lo que decodifica.
     *
     * 🔴 (2026-09-17) Ver [OutputLatency]. Entre el decodificador y el altavoz hay un retardo real —
     * 150-250 ms por Bluetooth — y publicar la posición cruda hace que un invitado por altavoz oiga
     * la música antes que el propio anfitrión. Restar aquí el retardo de MI salida es lo que permite
     * que cada extremo compense lo suyo sin tener que saber nada del otro, y sin un campo nuevo en
     * el protocolo: es otro número en el campo de posición que ya existía.
     *
     * Único embudo a propósito: todos los sitios donde el anfitrión publica una posición pasan por
     * aquí, así que la compensación no se puede olvidar en uno de ellos.
     */
    private fun safePosition(service: MusicService): Long =
        runCatching { service.player.currentPosition - outputLatencyMs(service) }
            .getOrDefault(0L)
            .coerceAtLeast(0L)

    /**
     * Lo que tarda el audio en salir por la salida activa de ESTE aparato.
     *
     * Se resuelve en cada llamada en vez de cachearse: el usuario conecta y desconecta el Bluetooth
     * a mitad de sala, y un valor cacheado dejaría la compensación puesta (o quitada) justo cuando
     * cambia lo único que la justifica.
     */
    private fun outputLatencyMs(context: android.content.Context): Int =
        runCatching {
            OutputLatency.defaultMsFor(
                iad1tya.echo.music.eq.data.EqDeviceProfileStore.currentOutputKey(context),
            )
        }.getOrDefault(0)

    /** Which kind of server the room is on, as the shared log names it. */
    private fun serverKind(): String = if (runCatching { session.isAuraRooms }.getOrDefault(false)) "aura" else "metrolist"

    private fun capToTrack(position: Long, track: TrackInfo?, localDurationMs: Long = 0L): Long {
        val duration = localDurationMs.takeIf { it > 0L } ?: track?.duration ?: 0L
        return if (duration > TRACK_END_MARGIN_MS) position.coerceAtMost(duration - TRACK_END_MARGIN_MS) else position
    }

    private fun safeDuration(service: MusicService): Long =
        runCatching { service.player.duration }.getOrDefault(0L).coerceAtLeast(0L)

    private companion object {
        const val PLAY_SETTLE_TIMEOUT_MS = 2_000L

        /** Poll step for the settle wait; the play intent is edge-triggered, not a suspending wait. */
        const val PLAY_SETTLE_POLL_MS = 50L

        /**
         * Metrolist's own hard-sync threshold (`HARD_SYNC_THRESHOLD_MS`). Below it a seek costs
         * more in stutter than it buys in sync; above it the room is audibly apart.
         */

        /** How much of the host's timeline rides along with a track change. */
        const val HOST_QUEUE_WINDOW = 25

        const val TRACK_END_MARGIN_MS = 500L

        /** Every device's speed inside a room: the protocol shared with Metrolist carries no tempo. */
        const val ROOM_TEMPO = 1f
    }
}


/**
 * Has this device the room's track ready for the buffer barrier? Only when [loadedId] (the player's current item) IS [roomTrackId] and
 * the player is READY with it (media3 reaches READY once the load control's start buffer is in, see MusicService's DefaultLoadControl).
 */
internal fun bufferBarrierReady(roomTrackId: String?, loadedId: String?, playbackState: Int): Boolean =
    !roomTrackId.isNullOrBlank() && loadedId == roomTrackId && playbackState == Player.STATE_READY

/**
 * The list the guest loads and where it starts in it: the room's queue AS THE HOST HAS IT, starting at [current].
 *
 * The host publishes a window around its cursor, so the room's queue carries songs it already played BEFORE the current one. Moving the
 * current track to the front put those played songs right after it, and ExoPlayer's buffer and the service's next-songs preload (both
 * read the items after the current index) prepared a song the room had already left. If [current] is not in the room's queue, it leads
 * and the queue follows, as before.
 */
internal fun roomPlaybackOrder(current: TrackInfo, roomQueue: List<TrackInfo>): Pair<List<TrackInfo>, Int> {
    // Duplicates are KEPT: a song the host queued twice is two items, and dropping one shifts everything after it. Which copy is
    // the current one is settled by the host: [hostQueueOrder] starts its window after any earlier copy of the current song, so
    // the FIRST copy in the room's queue is the host's cursor.
    val queue = roomQueue.filter { it.id.isNotBlank() }
    val index = queue.indexOfFirst { it.id == current.id }
    if (index >= 0) return queue to index
    return listOf(current) + queue to 0
}

/**
 * Row 744 (P1-1/P1-2): the indices of the host's timeline it publishes, in the order the host will PLAY it. [next]/[previous] are the timeline's own walk
 * (`getNextWindowIndex`/`getPreviousWindowIndex` with repeat off, so -1 at either end); with shuffle on that is the shuffle order, and
 * publishing the timeline order instead made every guest load a different next song than the host's. The window:
 * [window] songs before the cursor, the cursor and [window] − 1 after it, starting after any earlier copy of the
 * current song (the protocol carries no cursor index, so in the published list the current song's first copy IS the cursor).
 */
internal fun hostQueueOrder(
    count: Int,
    cursor: Int,
    window: Int,
    next: (Int) -> Int,
    previous: (Int) -> Int,
    idAt: (Int) -> String,
): List<Int> {
    if (cursor !in 0 until count) return emptyList()
    val before = ArrayList<Int>()
    var i = previous(cursor)
    while (i in 0 until count && before.size < window) {
        before.add(i)
        i = previous(i)
    }
    before.reverse()
    val currentId = idAt(cursor)
    val earlierCopy = before.indexOfLast { idAt(it) == currentId }
    val after = ArrayList<Int>()
    i = next(cursor)
    while (i in 0 until count && after.size < window - 1) {
        after.add(i)
        i = next(i)
    }
    return before.drop(earlierCopy + 1) + cursor + after
}

/** Row 2101: how many of the songs a guest [have]s after the playing one already agree with the room's ([want]), from the first on. */
internal fun upcomingToKeep(have: List<String>, want: List<String>): Int = have.zip(want).takeWhile { (mine, room) -> mine == room }.size

/**
 * Row 616: WHICH item of [have] to jump to in place (-1 = none: load the room's queue from scratch). With the same song twice in the list, the copies after
 * [currentIndex] (the guest's playing item) are tried first — the room moving on is the common case — and the one taken is the copy whose
 * following songs agree with the room's. Both lists are compared as the guest loads them ([roomPlaybackOrder]: blank ids dropped, duplicates
 * kept), so a queue with a repeated song is still reused in place.
 */
internal fun reuseIndexInPlace(have: List<String>, trackId: String, roomQueue: List<String>, currentIndex: Int = -1): Int {
    val room = roomQueue.filter { it.isNotBlank() }
    val roomIndex = room.indexOf(trackId)
    val roomUpcoming = if (roomIndex >= 0) room.drop(roomIndex + 1) else room.filter { it != trackId }
    val copies = have.indices.filter { have[it] == trackId }
    val ordered = copies.filter { it > currentIndex } + copies.filter { it <= currentIndex }
    return ordered.firstOrNull { index ->
        val mine = have.drop(index + 1)
        val n = minOf(mine.size, roomUpcoming.size)
        mine.take(n) == roomUpcoming.take(n)
    } ?: -1
}

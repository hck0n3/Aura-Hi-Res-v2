/*
 * Ported from SimpMusic (GPL-3.0), adapted: Hilt injects the persistence scope instead of Koin,
 * and the session token survives process death through this app's DataStore so a room outlives the
 * screen exactly as the previous implementation promised (row 144 of the registry: reconnects
 * must work after the app is backgrounded — the token is the only thing that makes that possible).
 */
package iad1tya.echo.music.listentogether

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.coroutines.CoroutineContext

private const val TAG = "ListenTogetherSession"

/** What the room screen shows as the server version while Aura rooms are "ready" without a socket. */
private const val AURA_ROOMS_VERSION = "aura-rooms"

/** The host said no without a reason: the screens say it in the app's language. */
internal const val JOIN_DECLINED_ERROR = "The host declined"

/** The code leads to no room (never existed, or it ended): the screens say it in the app's language. */
internal const val ROOM_GONE_ERROR = "The room no longer exists"

/** Where the socket is, independent of whether a room has been joined. */
sealed interface ConnectionState {
    data object Disconnected : ConnectionState

    data object Connecting : ConnectionState

    data class Connected(val serverVersion: String) : ConnectionState

    /** Retries are exhausted or the server refused us; the user has to act. */
    data class Failed(val reason: String) : ConnectionState
}

/** One person in the room, as the UI needs them. */
data class RoomMember(
    val userId: String,
    val username: String,
    val isHost: Boolean,
    val isConnected: Boolean,
    /** True while this member has not answered `buffer_ready` for the current track. */
    val isBuffering: Boolean = false,
)

data class PendingJoin(
    val userId: String,
    val username: String,
)

data class PendingSuggestion(
    val suggestionId: String,
    val fromUsername: String,
    val track: TrackInfo,
)

data class ListenTogetherState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    /** Null until a room is created or joined. */
    val roomCode: String? = null,
    val selfUserId: String = "",
    val isHost: Boolean = false,
    val members: List<RoomMember> = emptyList(),
    val joinRequests: List<PendingJoin> = emptyList(),
    val suggestions: List<PendingSuggestion> = emptyList(),
    val currentTrack: TrackInfo? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0L,
    /**
     * The room's queue, in the host's order.
     *
     * Without this a guest only ever knows the *current* track, so the moment it ends they carry
     * on with whatever their own player had queued — which is everyone listening to something
     * different one track later.
     */
    val queue: List<TrackInfo> = emptyList(),
    /** Non-empty while the room is held at the buffer barrier. */
    val waitingFor: List<String> = emptyList(),
    /**
     * Bumped by every `buffer_wait`: a second barrier (another seek) can arrive with the SAME waiting list while the first is still
     * open, and each one needs its own answer.
     */
    val bufferWaitRevision: Int = 0,
    /** The track the last `buffer_wait` named, or "" when it named none: what this device answers about. */
    val bufferWaitTrackId: String = "",
    /**
     * True once the current barrier has been on screen for [BUFFER_WAIT_INDICATOR_MAX_MS]. In an old-style barrier (Metrolist, an older
     * Aura server, an older host) no device pauses and the server does not hold the room's clock, so a long «Esperando a X» would
     * announce a wait nobody hears; the indicator stays as long as it did when every device answered within 2 s. A synchronized start
     * ([syncStart]) is a wait everyone hears, and its indicator never expires.
     */
    val bufferWaitIndicatorExpired: Boolean = false,
    /** The synchronized start this device holds for (Aura's rooms, W2), or null: none announced — always null with older servers. */
    val syncStart: SyncStart? = null,
    /** Server time the last transport command was captured at; 0 when unknown. */
    val lastActionServerTime: Long = 0L,
    /**
     * The code we asked to join and have not heard back about.
     *
     * Joining is not immediate — the host has to approve it — and without this the UI has nothing
     * to show between sending `join_room` and `join_approved` arriving, so a wrong code and a host
     * who simply has not looked at their phone are indistinguishable: both look like nothing
     * happened.
     */
    val pendingJoinCode: String? = null,
    /** Set once and cleared by the UI, so a transient failure cannot wedge the screen. */
    val error: String? = null,
    /** Bumped by every `reconnected`: the host republishes its state after it, since what it did while offline never reached the room. */
    val reconnectRevision: Int = 0,
) {
    val inRoom: Boolean get() = roomCode != null
    val isConnected: Boolean get() = connection is ConnectionState.Connected

    /** Names, not ids — "Waiting for Long" is the only useful phrasing of the barrier. */
    val waitingForNames: List<String>
        get() = if (bufferWaitIndicatorExpired) emptyList() else waitingFor.mapNotNull { id -> members.firstOrNull { it.userId == id }?.username }
}

/** How long the barrier indicator stays on screen: the 2 s within which every device used to answer before row 652. */
internal const val BUFFER_WAIT_INDICATOR_MAX_MS = 2_000L

/** The indicator of barrier [revision] expires, unless a newer barrier replaced it or it already ended. */
internal fun ListenTogetherState.expireBufferWaitIndicator(revision: Int): ListenTogetherState =
    if (bufferWaitRevision != revision || waitingFor.isEmpty()) {
        this
    } else {
        copy(bufferWaitIndicatorExpired = true, members = members.map { it.copy(isBuffering = false) })
    }

/**
 * The room state machine.
 *
 * Consumes [ListenTogetherClient.events] and never touches a frame, which is what keeps it
 * testable without a socket — the playback glue lives in [ListenTogetherPlaybackBridge], a separate
 * object with its own guard flag, exactly as upstream splits them.
 */
class ListenTogetherSession(
    private val client: ListenTogetherClient,
    /**
     * Persists the session token and room code so a room survives the app being backgrounded or
     * killed — the client replays the token as `reconnect` on the next socket. Null disables
     * persistence (tests).
     */
    private val tokenStore: SessionTokenStore? = null,
    dispatcher: CoroutineContext = Dispatchers.Default,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatcher

    private val _state = MutableStateFlow(ListenTogetherState())
    val state: StateFlow<ListenTogetherState> = _state.asStateFlow()

    private val _clockReadyCount = MutableStateFlow(0)

    /** Bumped each time the server clock becomes usable (first pong of a socket): positions computed before it were uncorrected. */
    val clockReadyCount: StateFlow<Int> = _clockReadyCount.asStateFlow()

    private var pump: Job? = null

    /**
     * True from a socket that sent `reconnect` with a stored token until the server's answer: `reconnected` (or any other room
     * message) confirms the room, an error refuses it. Only touched from the event pump, one event at a time.
     */
    private var resumePending = false

    /**
     * A create/join that arrived with no live socket. The old client queued the very same thing as
     * `PendingAction` — the invite deep link (`echomusic://listen?code=…`, handled in
     * MainActivity before any screen exists) and the player dialog's Create/Join buttons (which
     * do NOT gate on a live connection, UI_INVENTORY 5.2) both rely on this; dropping it would
     * turn a cold-start invite into "Not connected" and a silent no-op respectively.
     */
    private var queuedRoomAction: QueuedRoomAction? = null

    private sealed interface QueuedRoomAction {
        data object Create : QueuedRoomAction

        data class Join(val roomCode: String) : QueuedRoomAction
    }

    /** Row 2111: who this host blocked, by name; their requests to join are turned down without asking. */
    var isBlocked: (String) -> Boolean = { false }

    private val _approvedSuggestions = MutableSharedFlow<TrackInfo>(extraBufferCapacity = 16)

    /** Host only: each suggestion the server confirmed as approved, once. The bridge puts it in the queue that really plays. */
    val approvedSuggestions: SharedFlow<TrackInfo> = _approvedSuggestions.asSharedFlow()

    /** The server names an approval twice to the host that made it. Only touched from the event pump. */
    private var lastApprovedSuggestionId: String? = null

    /** Host-side conveniences from settings; both default off, matching the design's toggles. */
    var autoApproveJoins: Boolean = false
    var autoApproveSuggestions: Boolean = false

    /** Opens the socket. Joining a room is a separate, later step. */
    fun connect() {
        if (pump == null) {
            pump = launch { client.events.collect(::onEvent) }
        }
        // Row 2111: a live socket never says «connected» twice, so opening the app again in a live room stayed on «connecting».
        if (client.isConnected) return
        if (client.isAuraRooms && client.roomTarget == null) {
            // Aura's rooms have no lobby socket: a connection only exists once there is a room to create or
            // join. Until then the screen is simply "ready", and createRoom/joinRoom open the real socket.
            _state.update { it.copy(connection = ConnectionState.Connected(AURA_ROOMS_VERSION), error = null) }
            return
        }
        _state.update { it.copy(connection = ConnectionState.Connecting, error = null) }
        client.connect()
    }

    fun disconnect() {
        client.disconnect()
        tokenStore?.clear()
        forgetSentState()
        _state.value = ListenTogetherState()
    }

    /**
     * Row 2111: in Aura's rooms a socket belongs to one room. Once the way into it is over (request cancelled or refused, removed from
     * the room), keeping it open sent the next create or join to THAT room, and let its host still pull this device in.
     */
    private fun endAuraSocket() {
        if (!client.isAuraRooms) return
        client.disconnect()
        _state.update { it.copy(connection = ConnectionState.Connected(AURA_ROOMS_VERSION)) }
    }

    fun createRoom(username: String) =
        launch {
            pendingUsername = username.trim()
            // Row 744: a new room, not the one a stored token would resume; a stale `reconnect` first on its socket would be refused.
            if (!_state.value.inRoom) client.forgetSessionToken()
            if (!_state.value.inRoom && client.roomTarget.let { it != null && it != ListenTogetherClient.RoomTarget.Create }) endAuraSocket()
            if (client.isAuraRooms && !client.isConnected) client.roomTarget = ListenTogetherClient.RoomTarget.Create
            val sent = client.send(MessageTypes.CREATE_ROOM, CreateRoomPayload(username = pendingUsername))
            if (!sent) {
                // Same TOCTOU semantics the old client had (its "Upstream 5.2.81 fix"): queue the
                // action, open the socket if it is down, and flush if it turned out to be up.
                queuedRoomAction = QueuedRoomAction.Create
                maybeOpenSocketAndFlush()
            }
        }

    fun joinRoom(
        roomCode: String,
        username: String,
    ) = launch {
        pendingUsername = username.trim()
        val code = roomCode.trim().uppercase()
        // Row 818 (owner decision B1): only Aura's rooms exist; a Metrolist code or an old invite link is refused here, clearly.
        if (client.isAuraRooms && !RoomCodes.isAuraCode(code)) {
            Timber.tag(TAG).i("Join refused: not an Aura room code (%d characters)", code.length)
            _state.update { it.copy(pendingJoinCode = null, error = RoomCodes.NOT_AURA_CODE_ERROR) }
            return@launch
        }
        // Row 2111: an invite opened while in a room. The same room: nothing to do. Another one: leave this one first.
        val current = _state.value.roomCode
        if (current != null && current.equals(code, ignoreCase = true)) return@launch
        if (current != null) leaveRoom().join()
        if (!_state.value.inRoom) client.forgetSessionToken()
        if (client.roomTarget.let { it != null && it != ListenTogetherClient.RoomTarget.Join(code) }) endAuraSocket()
        _state.update { it.copy(pendingJoinCode = code, error = null) }
        if (client.isAuraRooms && !client.isConnected) client.roomTarget = ListenTogetherClient.RoomTarget.Join(code)
        val sent = client.send(MessageTypes.JOIN_ROOM, JoinRoomPayload(roomCode = code, username = pendingUsername))
        if (!sent) {
            queuedRoomAction = QueuedRoomAction.Join(code)
            maybeOpenSocketAndFlush()
        }
    }

    /**
     * The queued create/join lands here once the socket comes up (or right away, if the race in
     * [maybeOpenSocketAndFlush] resolved while we were setting up). Exactly one attempt —
     * `Connected` is not re-emitted for a resumed socket, and the deep link fires before the app
     * has any UI, so there is nobody to re-ask.
     */
    private fun flushQueuedRoomAction() {
        val action = queuedRoomAction ?: return
        queuedRoomAction = null
        launch {
            when (action) {
                is QueuedRoomAction.Create ->
                    client.send(MessageTypes.CREATE_ROOM, CreateRoomPayload(username = pendingUsername))

                is QueuedRoomAction.Join ->
                    client.send(MessageTypes.JOIN_ROOM, JoinRoomPayload(roomCode = action.roomCode, username = pendingUsername))
            }
        }
    }

    private fun maybeOpenSocketAndFlush() {
        if (client.isConnected) {
            flushQueuedRoomAction()
            return
        }
        if (_state.value.connection is ConnectionState.Connecting) {
            return // The flush is already scheduled on the next Connected event.
        }
        connect()
    }

    /** Gives up on a join that has not been answered. The server needs no message: in Aura's rooms the closed socket says it. */
    fun cancelJoin() {
        // Also drops a queued join: "Cancelar solicitud" must cancel a cold-start invite that is
        // still waiting for the socket, not just one waiting for the host.
        queuedRoomAction = null
        val waiting = _state.value.let { it.pendingJoinCode != null && !it.inRoom }
        _state.update { it.copy(pendingJoinCode = null) }
        if (waiting) endAuraSocket()
    }

    fun leaveRoom() =
        launch {
            client.send(MessageTypes.LEAVE_ROOM, LeaveRoomPayload())
            tokenStore?.clear()
            // The room is over for this device: a later drop must not replay its token (row 744).
            client.forgetSessionToken()
            if (client.isAuraRooms) {
                // One socket per room: leaving ends it, and forgets the room so nothing tries to go back.
                delay(300)
                client.disconnect()
            }
            // The server sends nothing back for leave_room, so the local state is cleared here —
            // waiting for a confirmation that never arrives would leave the room UI on screen.
            forgetSentState()
            _state.update {
                it.copy(
                    roomCode = null,
                    isHost = false,
                    members = emptyList(),
                    joinRequests = emptyList(),
                    suggestions = emptyList(),
                    currentTrack = null,
                    queue = emptyList(),
                    position = 0L,
                    lastActionServerTime = 0L,
                    waitingFor = emptyList(),
                    syncStart = null,
                    connection = if (client.isAuraRooms) ConnectionState.Connected(AURA_ROOMS_VERSION) else it.connection,
                )
            }
        }

    fun approveJoin(userId: String) =
        launch {
            client.send(MessageTypes.APPROVE_JOIN, ApproveJoinPayload(userId = userId))
            _state.update { s -> s.copy(joinRequests = s.joinRequests.filterNot { it.userId == userId }) }
        }

    fun rejectJoin(userId: String) =
        launch {
            client.send(MessageTypes.REJECT_JOIN, RejectJoinPayload(userId = userId))
            _state.update { s -> s.copy(joinRequests = s.joinRequests.filterNot { it.userId == userId }) }
        }

    fun approveSuggestion(suggestionId: String) =
        launch {
            client.send(MessageTypes.APPROVE_SUGGESTION, ApproveSuggestionPayload(suggestionId = suggestionId))
            dropSuggestion(suggestionId)
        }

    fun rejectSuggestion(suggestionId: String) =
        launch {
            client.send(MessageTypes.REJECT_SUGGESTION, RejectSuggestionPayload(suggestionId = suggestionId))
            dropSuggestion(suggestionId)
        }

    fun kickUser(userId: String) =
        launch { client.send(MessageTypes.KICK_USER, KickUserPayload(userId = userId)) }

    fun transferHost(userId: String) =
        launch { client.send(MessageTypes.TRANSFER_HOST, TransferHostPayload(newHostId = userId)) }

    fun suggestTrack(track: TrackInfo) =
        launch { client.send(MessageTypes.SUGGEST_TRACK, SuggestTrackPayload(trackInfo = track)) }

    /**
     * Publishes one transport command to the room. Host only — the server ignores it from a guest.
     *
     * `capturedAtServerTime` is what lets a late-arriving PLAY still land on the right position:
     * the receiver advances [position] by however long the frame spent in flight, measured on the
     * SERVER's clock rather than its own. Sending 0 (an uncalibrated clock) is safe — the receiver
     * treats it as "unknown" and uses the raw position. It is taken here, when the command is issued next to the position it goes
     * with, and the command then waits its turn in [outbox].
     */
    fun sendPlaybackAction(
        action: String,
        trackId: String,
        position: Long,
        trackInfo: TrackInfo?,
        queue: List<TrackInfo> = emptyList(),
        queueTitle: String = "",
        /** Whether the host plays, for the commands that may start a synchronized start; sent to Aura's rooms only. */
        hostPlaying: Boolean? = null,
    ) {
        outbox.offer(
            PlaybackActionPayload(
                action = action,
                trackId = trackId,
                position = position,
                trackInfo = trackInfo,
                hostPlaying = hostPlaying?.takeIf { client.isAuraRooms },
                // Carried on the SAME message as the track deliberately. Sent separately they are
                // two independent sends with no ordering guarantee, and a queue arriving after the
                // track means the guest has already committed to a one-track queue — it then plays
                // its own next song and the room splits one track later.
                queue = queue,
                queueTitle = queueTitle,
                capturedAtServerTime = client.serverNow() ?: 0L,
            ),
        )
    }

    /** Atomic: two sends completing at once must not lose one update (each is computed from the previous anchor). */
    private val sentAnchor = java.util.concurrent.atomic.AtomicReference<SentAnchor?>(null)

    /** Every playback_action, track changes, play/pause, seeks and queues alike, goes out in the order it was issued (P2-5). */
    private val outbox =
        OrderedOutbox<PlaybackActionPayload>(this) { payload ->
            val sent = client.send(MessageTypes.PLAYBACK_ACTION, payload)
            if (sent) {
                sentAnchor.updateAndGet { nextSentAnchor(it, payload.action, payload.position, payload.capturedAtServerTime) }
                payload.trackInfo?.takeIf { payload.action == PlaybackActions.CHANGE_TRACK }?.let { sentTrack = it }
                if (payload.queue.isNotEmpty()) sentQueue = payload.queue
            }
        }

    /** The song and the queue this host last gave the room (no echo comes back to it): what the room holds when the role is handed over. */
    @Volatile
    private var sentTrack: TrackInfo? = null

    @Volatile
    private var sentQueue: List<TrackInfo> = emptyList()

    private fun forgetSentState() {
        sentAnchor.set(null)
        sentTrack = null
        sentQueue = emptyList()
    }

    /**
     * Where the host last told the room it was. Aura's server does not echo a host's own commands back to it (`broadcast(out, a.id)`
     * in docs/worker/rooms), so this is the host's own record of the room's timeline — what [ListenTogetherPlaybackBridge] measures
     * its drift against. Forgotten when the room is left.
     */
    val lastSentAnchor: SentAnchor? get() = sentAnchor.get()

    /** Server wall time now, or null while the clock is not calibrated. */
    fun serverNow(): Long? = client.serverNow()

    /** Whether rooms go to Aura's own server rather than a Metrolist-compatible one: what the shared log says (row 797). */
    val isAuraRooms: Boolean get() = client.isAuraRooms

    /** Publishes the whole queue. Host only; guests take the host's order verbatim. */
    fun sendQueue(
        tracks: List<TrackInfo>,
        queueTitle: String,
    ) {
        outbox.offer(
            PlaybackActionPayload(
                action = PlaybackActions.SYNC_QUEUE,
                queue = tracks,
                queueTitle = queueTitle,
                capturedAtServerTime = client.serverNow() ?: 0L,
            ),
        )
    }

    /** See `ServerClock.positionAt` — corrects a room position for time spent in flight. */
    fun positionAt(
        position: Long,
        isPlaying: Boolean,
        lastActionServerTime: Long = _state.value.lastActionServerTime,
    ): Long = client.positionAt(position, lastActionServerTime, isPlaying)

    /**
     * Asks the server for the room's current state.
     *
     * This is how a guest rejoins the room's timeline after driving its own transport: the server
     * answers `sync_state` with the live position, so pressing play lands where everyone else
     * actually is rather than where this device happened to stop.
     */
    fun requestSync() =
        launch {
            client.send(MessageTypes.REQUEST_SYNC, null)
        }

    /** Answers the buffer barrier for [trackId]; until every member does, nobody hears anything. */
    fun reportBufferReady(trackId: String) =
        launch { client.send(MessageTypes.BUFFER_READY, BufferReadyPayload(trackId = trackId)) }

    /** The bridge started (or let go of) [hold]: it no longer holds anyone. A newer hold that replaced it is left alone. */
    fun markSyncStartStarted(hold: SyncStart) =
        _state.update { s -> if (s.syncStart == hold) s.copy(syncStart = hold.copy(started = true)) else s }

    fun clearError() = _state.update { it.copy(error = null) }

    fun release() {
        client.release()
        pump = null
    }

    private fun dropSuggestion(id: String) =
        _state.update { s -> s.copy(suggestions = s.suggestions.filterNot { it.suggestionId == id }) }

    private fun onEvent(event: ListenTogetherEvent) {
        when (event) {
            is ListenTogetherEvent.Connected -> {
                resumePending = event.resumed
                _state.update { it.copy(connection = ConnectionState.Connected(event.serverVersion)) }
                flushQueuedRoomAction()
            }

            is ListenTogetherEvent.ClockReady -> _clockReadyCount.update { it + 1 }

            is ListenTogetherEvent.Disconnected -> {
                // Row 2111: the late word of a socket this device let go of ([endAuraSocket]): no one is reconnecting it.
                if (event.willRetry && client.isAuraRooms && client.roomTarget == null) return
                // Row 744: a client that gave up holds no token any more; the persisted one goes too, or every app start replays it.
                if (!event.willRetry) tokenStore?.clear()
                _state.update {
                    if (event.willRetry) {
                        it.copy(connection = ConnectionState.Connecting)
                    } else {
                        // Losing the socket loses the room with it; leaving the room UI up would
                        // offer controls that silently do nothing.
                        ListenTogetherState(connection = ConnectionState.Failed(event.reason ?: "Disconnected"))
                    }
                }
            }

            is ListenTogetherEvent.ResumeRefused -> endRefusedResume(event.reason)

            is ListenTogetherEvent.Message -> onMessage(event.type, event.payload)
        }
    }

    private fun onMessage(
        type: String,
        payload: Any?,
    ) {
        // Anything but an error after a resume means the server still has us in the room.
        if (type != MessageTypes.ERROR) resumePending = false
        when (type) {
            MessageTypes.RECONNECTED -> {
                // Row 744 (P1-8): the server took the stored token back. Its state is the room NOW: a guest re-applies it (the bridge
                // follows this state), and the bumped revision makes a host republish what it did while it was offline.
                val p = payload as? ReconnectedPayload ?: return
                val room = p.state
                _state.update {
                    it.copy(
                        roomCode = p.roomCode.ifBlank { room?.roomCode.orEmpty() }.ifBlank { null } ?: it.roomCode,
                        selfUserId = p.userId.ifBlank { it.selfUserId },
                        isHost = p.isHost,
                        pendingJoinCode = null,
                        members = room?.users?.takeIf { u -> u.isNotEmpty() }?.map { u -> u.toMember() } ?: it.members,
                        currentTrack = room?.currentTrack ?: it.currentTrack,
                        isPlaying = room?.isPlaying ?: it.isPlaying,
                        position = room?.position ?: it.position,
                        queue = room?.queue?.ifEmpty { null } ?: it.queue,
                        lastActionServerTime = room?.lastUpdate?.takeIf { t -> t > 0L } ?: it.lastActionServerTime,
                        reconnectRevision = it.reconnectRevision + 1,
                    )
                }
            }

            MessageTypes.ROOM_CREATED -> {
                val p = payload as? RoomCreatedPayload ?: return
                tokenStore?.save(p.sessionToken, p.roomCode)
                _state.update {
                    it.copy(
                        roomCode = p.roomCode,
                        selfUserId = p.userId,
                        isHost = true,
                        // The server sends no member list for a brand-new room: the host is alone
                        // in it, and USER_JOINED carries everyone who arrives afterwards.
                        members = listOf(RoomMember(p.userId, pendingUsername, isHost = true, isConnected = true)),
                    )
                }
            }

            MessageTypes.JOIN_APPROVED -> {
                val p = payload as? JoinApprovedPayload ?: return
                tokenStore?.save(p.sessionToken, p.roomCode)
                // Ask for the current state explicitly: JoinApproved carries whatever the server
                // last heard, which is nothing at all if the host has not issued a command yet.
                launch { client.send(MessageTypes.REQUEST_SYNC, null) }
                _state.update {
                    it.copy(
                        roomCode = p.roomCode,
                        selfUserId = p.userId,
                        isHost = false,
                        pendingJoinCode = null,
                        members = p.state?.users.orEmpty().map { u -> u.toMember() },
                        queue = p.state?.queue.orEmpty(),
                        currentTrack = p.state?.currentTrack,
                        isPlaying = p.state?.isPlaying ?: false,
                        position = p.state?.position ?: 0L,
                        lastActionServerTime = p.state?.lastUpdate?.takeIf { t -> t > 0L } ?: it.lastActionServerTime,
                    )
                }
            }

            MessageTypes.JOIN_REJECTED -> {
                // "rejected" is what Aura's server says when the host gave no reason.
                val reason = (payload as? JoinRejectedPayload)?.reason?.takeUnless { it.isBlank() || it == "rejected" }
                _state.update { it.copy(pendingJoinCode = null, error = reason ?: JOIN_DECLINED_ERROR) }
                endAuraSocket()
            }

            MessageTypes.JOIN_REQUEST -> {
                val p = payload as? JoinRequestPayload ?: return
                if (isBlocked(p.username)) {
                    rejectJoin(p.userId)
                    return
                }
                if (autoApproveJoins) {
                    approveJoin(p.userId)
                    return
                }
                _state.update { s ->
                    if (s.joinRequests.any { it.userId == p.userId }) {
                        s
                    } else {
                        s.copy(joinRequests = s.joinRequests + PendingJoin(p.userId, p.username))
                    }
                }
            }

            MessageTypes.USER_JOINED -> {
                val p = payload as? UserJoinedPayload ?: return
                _state.update { s ->
                    if (s.members.any { it.userId == p.userId }) {
                        s
                    } else {
                        s.copy(members = s.members + RoomMember(p.userId, p.username, isHost = false, isConnected = true))
                    }
                }
            }

            MessageTypes.USER_LEFT -> {
                val p = payload as? UserLeftPayload ?: return
                _state.update { s -> s.copy(members = s.members.filterNot { it.userId == p.userId }) }
            }

            MessageTypes.USER_DISCONNECTED -> {
                val p = payload as? UserDisconnectedPayload ?: return
                _state.update { s -> s.copy(members = s.members.map { if (it.userId == p.userId) it.copy(isConnected = false) else it }) }
            }

            MessageTypes.USER_RECONNECTED -> {
                val p = payload as? UserReconnectedPayload ?: return
                _state.update { s -> s.copy(members = s.members.map { if (it.userId == p.userId) it.copy(isConnected = true) else it }) }
            }

            MessageTypes.HOST_CHANGED -> {
                val p = payload as? HostChangedPayload ?: return
                _state.update { s ->
                    val next =
                        s.copy(
                            isHost = p.newHostId == s.selfUserId,
                            members = s.members.map { it.copy(isHost = it.userId == p.newHostId) },
                        )
                    if (!s.isHost || next.isHost) return@update next
                    // Row 2111: this device led until now, so the room is where IT put it; following the state from before it
                    // hosted (or none) paused the music and loaded another song.
                    val anchor = sentAnchor.get()
                    next.copy(
                        joinRequests = emptyList(),
                        suggestions = emptyList(),
                        currentTrack = sentTrack ?: s.currentTrack,
                        queue = sentQueue.ifEmpty { s.queue },
                        isPlaying = anchor?.playing ?: s.isPlaying,
                        position = anchor?.position ?: s.position,
                        lastActionServerTime = anchor?.serverTime ?: s.lastActionServerTime,
                    )
                }
            }

            MessageTypes.KICKED -> {
                tokenStore?.clear()
                _state.value =
                    ListenTogetherState(
                        connection = _state.value.connection,
                        error = (payload as? KickedPayload)?.reason ?: "Removed from the room",
                    )
                forgetSentState()
                endAuraSocket()
            }

            MessageTypes.BUFFER_WAIT -> {
                val p = payload as? BufferWaitPayload ?: return
                val next =
                    _state.updateAndGet { s ->
                        s.copy(
                            waitingFor = p.waitingFor,
                            bufferWaitRevision = s.bufferWaitRevision + 1,
                            bufferWaitTrackId = p.trackId,
                            bufferWaitIndicatorExpired = false,
                            members = s.members.map { it.copy(isBuffering = it.userId in p.waitingFor) },
                            syncStart = syncStartAfterBufferWait(p, s.bufferWaitRevision + 1),
                        )
                    }
                launch {
                    if (p.syncStart) {
                        // Everyone really waits at this barrier, so «Esperando a X» stays until it ends; only a hold whose start time
                        // never arrived is let go, and the device follows the room as before.
                        delay(SYNC_START_HOLD_MAX_MS)
                        _state.update { s ->
                            val hold = s.syncStart
                            val released =
                                if (hold != null && hold.revision == next.bufferWaitRevision && hold.startAtServerTime == 0L) s.copy(syncStart = null) else s
                            // The server ends every barrier within 10 s; still showing it now means its end never reached this device
                            // (it was cut off and came back), so «Esperando a X» goes too.
                            released.expireBufferWaitIndicator(next.bufferWaitRevision)
                        }
                    } else {
                        delay(BUFFER_WAIT_INDICATOR_MAX_MS)
                        _state.update { it.expireBufferWaitIndicator(next.bufferWaitRevision) }
                    }
                }
            }

            MessageTypes.BUFFER_COMPLETE ->
                _state.update { s ->
                    s.copy(
                        waitingFor = emptyList(),
                        members = s.members.map { it.copy(isBuffering = false) },
                        syncStart = syncStartAfterBufferComplete(s.syncStart),
                    )
                }

            MessageTypes.SYNC_STATE -> {
                val p = payload as? SyncStatePayload ?: return
                _state.update {
                    it.copy(
                        currentTrack = p.currentTrack,
                        isPlaying = p.isPlaying,
                        position = p.position,
                        lastActionServerTime = if (p.lastUpdate > 0L) p.lastUpdate else it.lastActionServerTime,
                        // Only replace the queue when the server actually sent one — sync_state
                        // with an empty queue means "nothing to say", not "the queue is empty".
                        queue = p.queue.ifEmpty { it.queue },
                    )
                }
            }

            MessageTypes.SYNC_PLAYBACK, MessageTypes.PLAYBACK_ACTION -> {
                val p = payload as? PlaybackActionPayload ?: return
                _state.update {
                    it.copy(
                        currentTrack = p.trackInfo ?: it.currentTrack,
                        isPlaying =
                            when (p.action) {
                                PlaybackActions.PAUSE -> false
                                PlaybackActions.PLAY -> true
                                else -> it.isPlaying
                            },
                        position = if (p.action == PlaybackActions.SYNC_QUEUE) it.position else p.position,
                        queue = p.queue.ifEmpty { it.queue },
                        lastActionServerTime = if (p.action == PlaybackActions.SYNC_QUEUE) it.lastActionServerTime else p.capturedAtServerTime,
                        syncStart = syncStartAfterCommand(it.syncStart, p, it.bufferWaitRevision),
                    )
                }
                // The host's own commands are not echoed back to it, but this one is the room's: from now on the room's timeline is the
                // start position at the start time, and that is what the host's drift is measured against.
                if (p.action == PlaybackActions.PLAY && p.startAtServerTime > 0L && _state.value.isHost) {
                    sentAnchor.set(SentAnchor(position = p.position, serverTime = p.startAtServerTime, playing = true))
                }
            }

            MessageTypes.SUGGESTION_RECEIVED -> {
                val p = payload as? SuggestionReceivedPayload ?: return
                val track = p.trackInfo ?: return
                if (autoApproveSuggestions) {
                    approveSuggestion(p.suggestionId)
                    return
                }
                _state.update { s ->
                    if (s.suggestions.any { it.suggestionId == p.suggestionId }) {
                        s
                    } else {
                        s.copy(suggestions = s.suggestions + PendingSuggestion(p.suggestionId, p.fromUsername, track))
                    }
                }
            }

            MessageTypes.SUGGESTION_APPROVED -> {
                val p = payload as? SuggestionApprovedPayload ?: return
                val track = p.trackInfo?.takeIf { it.id.isNotBlank() } ?: return
                if (!_state.value.isHost || p.suggestionId == lastApprovedSuggestionId) return
                lastApprovedSuggestionId = p.suggestionId
                _approvedSuggestions.tryEmit(track)
            }

            MessageTypes.ERROR -> {
                val p = payload as? ErrorPayload ?: return
                // `rate_limited` is about one message, not the session, and showing it would put an
                // alarming banner up for something the user cannot act on.
                if (p.code != "rate_limited") {
                    Timber.tag(TAG).w("Server error %s: %s", p.code, p.message)
                    if (resumePending) {
                        // Row 744: the answer to the stored token's `reconnect` — the room is gone or the token expired.
                        endRefusedResume(p.message.ifBlank { p.code })
                        return
                    }
                    // An error while waiting to be let in ends that wait — most often a bad code.
                    _state.update {
                        it.copy(pendingJoinCode = null, error = p.message.ifBlank { p.code })
                    }
                    if (!_state.value.inRoom) endAuraSocket()
                }
            }
        }
    }

    /**
     * Row 744: the server refused the stored token's resume. Forget the token (store and client), or every later drop and every app
     * start would keep trying to go back to a room that refused us.
     */
    private fun endRefusedResume(error: String) {
        resumePending = false
        queuedRoomAction = null
        tokenStore?.clear()
        client.forgetSessionToken()
        forgetSentState()
        val aura = client.isAuraRooms
        // Aura's rooms are one socket per room: this one leads nowhere now.
        if (aura) client.disconnect()
        _state.value =
            ListenTogetherState(
                connection = if (aura) ConnectionState.Connected(AURA_ROOMS_VERSION) else _state.value.connection,
                error = error,
            )
    }

    /**
     * The name the user typed, kept so ROOM_CREATED can name the host.
     *
     * The server echoes the room code and user id back but not the username it was given, and the
     * host has to appear in their own member list like everyone else.
     */
    private var pendingUsername: String = ""
}

/** A position the host published, the server time it was captured at (0 = clock not calibrated) and whether it was playing. */
data class SentAnchor(
    val position: Long,
    val serverTime: Long,
    val playing: Boolean,
)

/**
 * The anchor after the host sends [action]. A track change counts as NOT playing until the PLAY that follows it (the shared server
 * sets IsPlaying=false on every change_track); a seek keeps whether it was playing; queue updates move nothing.
 */
internal fun nextSentAnchor(
    previous: SentAnchor?,
    action: String,
    position: Long,
    serverTime: Long,
): SentAnchor? =
    when (action) {
        PlaybackActions.PLAY -> SentAnchor(position, serverTime, playing = true)
        PlaybackActions.PAUSE -> SentAnchor(position, serverTime, playing = false)
        PlaybackActions.SEEK -> SentAnchor(position, serverTime, playing = previous?.playing ?: false)
        PlaybackActions.CHANGE_TRACK -> SentAnchor(position, serverTime, playing = false)
        else -> previous
    }

private fun UserInfo.toMember() =
    RoomMember(
        userId = userId,
        username = username,
        isHost = isHost,
        isConnected = isConnected,
    )

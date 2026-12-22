/*
 * The transport half of Listen Together, ported from SimpMusic (which wrote it against Metrolist's
 * server, MetrolistGroup/metroserver, GPL-3.0 — the same licence as this project) so that Aura
 * clients share rooms with Metrolist and SimpMusic clients.
 *
 * Every constant below that names a wire behaviour is read from that server rather than chosen:
 * see the companion object for where each one comes from. Guessing any of them produces a client
 * that connects and then silently never joins.
 */
package iad1tya.echo.music.listentogether

import android.os.SystemClock
import io.ktor.client.HttpClient
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "ListenTogetherClient"

/**
 * What the socket reports upward.
 *
 * Everything above this class reacts to these and never to frames, which is what lets the state
 * machine in the next layer stay platform-free and testable without a socket.
 */
sealed interface ListenTogetherEvent {
    /**
     * The handshake completed and the connection is usable.
     *
     * [resumed] means a `reconnect` was sent with a stored session token — the room may still be
     * the one we were in. It is NOT a promise: the server answers `reconnected` on success and
     * `error` when the token has expired, and only that answer settles it.
     */
    data class Connected(
        val serverVersion: String,
        val compressionEnabled: Boolean,
        val resumed: Boolean,
    ) : ListenTogetherEvent

    /** One decoded protocol message. [payload] is null for types this client does not model. */
    data class Message(
        val type: String,
        val payload: Any?,
    ) : ListenTogetherEvent

    /** The first pong landed, so [ListenTogetherClient.positionAt] now returns corrected values. */
    data object ClockReady : ListenTogetherEvent

    /**
     * The socket is down. [willRetry] false means this client has given up and the user has to
     * rejoin by hand — the retry budget is spent, or the server refused this client outright.
     */
    data class Disconnected(
        val reason: String?,
        val willRetry: Boolean,
    ) : ListenTogetherEvent

    /** The room a held token would resume refused the socket before any handshake (Aura's rooms: it no longer exists). Final. */
    data class ResumeRefused(val reason: String) : ListenTogetherEvent
}

/**
 * Owns one WebSocket to a Listen Together server: the capability handshake, the frame loop, the
 * ping loop that calibrates [ServerClock], and reconnection with a stored session token.
 *
 * It deliberately holds no room state — that belongs to the layer above ([ListenTogetherSession]).
 * The one piece of protocol knowledge it does keep is the session token, because reconnection has
 * to be transparent: it is read out of `room_created` / `join_approved` as those pass through, and
 * replayed on the next connection.
 */
class ListenTogetherClient(
    private val clientVersion: String,
    /**
     * Application identity for the HTTP upgrade request, separate from the protocol capabilities
     * below. Upstream SimpMusic sends one and pins it with a test (`UserAgentHandshakeTest`): a
     * websocket upgrade carrying a bare HTTP-library User-Agent is exactly the shape edge proxies
     * in front of community servers drop, and a dropped upgrade looks from inside the app like a
     * room that simply never connects.
     */
    userAgent: String,
    /**
     * Read on every connection attempt rather than captured once, so changing the server in
     * settings takes effect on the next connect instead of needing the screen to be recreated.
     */
    private val serverUrl: () -> String = { DEFAULT_SERVER_URL },
    /**
     * True when the user chose Aura's own rooms (Ajustes ▸ Escuchar juntos). Read on every attempt like
     * [serverUrl]. Those rooms live on the aura-rooms Worker: JSON text frames, one socket per room, so
     * the address depends on [roomTarget] (create → `/rooms/create`, join → `/rooms/join?code=…`).
     */
    private val auraRooms: () -> Boolean = { false },
    private val auraRoomsUrl: () -> String = { AURA_ROOMS_URL },
    /**
     * MUST be monotonic — [ServerClock] compares it against itself. Android's
     * `SystemClock.elapsedRealtime` also counts deep sleep, which is exactly what a music app
     * needs: a room resumed after the screen was off must not think half an hour of music passed.
     */
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    dispatcher: CoroutineContext = Dispatchers.Default,
) : CoroutineScope {
    override val coroutineContext: CoroutineContext = SupervisorJob() + dispatcher

    private val client: HttpClient =
        HttpClient {
            install(UserAgent) { agent = userAgent }
            install(WebSockets)
        }

    private val serverClock = ServerClock(elapsedRealtime)

    // SUSPEND rather than a dropping overflow policy, and a buffer far larger than any burst the
    // server can produce: losing one protocol frame is a silent desync, which is strictly worse
    // than briefly slowing the reader. The server's own send buffer is 256.
    private val _events = MutableSharedFlow<ListenTogetherEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<ListenTogetherEvent> = _events.asSharedFlow()

    private var codec = MessageCodec(compressionEnabled = true)

    /** Where the next Aura-rooms socket goes. Set by the session right before it connects; null = nowhere to go yet. */
    sealed interface RoomTarget {
        data object Create : RoomTarget

        data class Join(val roomCode: String) : RoomTarget
    }

    @Volatile
    var roomTarget: RoomTarget? = null

    /** True when this client talks to Aura's rooms rather than a Metrolist-compatible server. */
    val isAuraRooms: Boolean get() = auraRooms()
    private var session: DefaultClientWebSocketSession? = null

    /** The frame kind of the CURRENT socket: Aura's rooms use text, Metrolist servers binary. */
    @Volatile
    private var usingText = false
    private var connectionJob: Job? = null
    private var handshake: CompletableDeferred<ServerCapabilities>? = null

    @Volatile
    private var sessionToken: String? = null

    /**
     * True once the server has accepted [sessionToken] in this process: it minted it, or answered its `reconnect`. A token read back
     * from disk ([resumeWith]) is not, so it gets the plain attempt budget, not the room's window: the room behind it may be long
     * gone (row 744).
     */
    @Volatile
    private var tokenConfirmed = false

    /**
     * False on a new socket until its `reconnect` (if any) is on the wire. A room message sent earlier would reach the server from a
     * socket that is not in the room yet, and the error it earns would read as the refusal of the resume (row 744).
     */
    @Volatile
    private var roomMessagesOpen = false
    private var pingSequence = 0L

    /** [elapsedRealtime] of the last frame the current socket received, whatever it was: the liveness watch reads it. */
    @Volatile
    private var lastInboundAt = 0L
    private var reconnectDelay = INITIAL_RECONNECT_DELAY
    private var reconnectAttempts = 0

    /** [elapsedRealtime] when the current run of reconnect attempts began; null while connected. See [ConnectionPolicy.shouldGiveUp]. */
    private var droppedAt: Long? = null
    /** Set when the server tells us retrying cannot help — see [MessageTypes.ERROR] handling. */
    private var fatal = false

    /** True between a completed handshake and the socket going down. */
    val isConnected: Boolean
        get() = session?.isActive == true && handshake?.isCompleted == true

    /** Server wall time now, or null until the first pong has landed. */
    fun serverNow(): Long? = serverClock.now()

    /** See [ServerClock.positionAt]. Falls back to [position] whenever the clock cannot help. */
    fun positionAt(
        position: Long,
        effectiveAtServerTime: Long?,
        isPlaying: Boolean,
    ): Long = serverClock.positionAt(position, effectiveAtServerTime, isPlaying)

    /**
     * Opens the connection, or does nothing if one is already open or opening.
     *
     * Reconnection is automatic from here on; callers do not call this again after a drop.
     */
    fun connect() {
        // A deliberate start by the user, so the attempt budget begins again. The retry path
        // deliberately calls [startConnection] instead of this: routing a retry through here would
        // reset the counter every time and [MAX_RECONNECT_ATTEMPTS] would never be reached — the
        // limit would look implemented and quietly never fire.
        reconnectAttempts = 0
        reconnectDelay = INITIAL_RECONNECT_DELAY
        droppedAt = null
        fatal = false
        startConnection()
    }

    private fun startConnection() {
        if (connectionJob?.isActive == true) {
            Timber.tag(TAG).i("Connect ignored — a connection is already active")
            return
        }
        connectionJob =
            launch {
                try {
                    openAndRun()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Connection error")
                    if (endResumeIfRoomIsGone(e)) return@launch
                }
                // Reached on every close, clean or not — openAndRun returns when the reader stops.
                scheduleReconnect()
            }
    }

    /**
     * Sends one message. Returns false when there is no live socket, which the caller must treat
     * as "not sent" rather than retrying blindly: the reconnect path replays nothing.
     */
    suspend fun send(
        msgType: String,
        payload: Any? = null,
    ): Boolean {
        val live = session ?: return false
        if (!live.isActive) return false
        if (!roomMessagesOpen && msgType != MessageTypes.CLIENT_CAPABILITIES && msgType != MessageTypes.RECONNECT) return false
        return runCatching {
            val bytes = codec.encode(msgType, payload)
            live.send(if (usingText) Frame.Text(bytes.decodeToString()) else Frame.Binary(true, bytes))
            true
        }.getOrElse { e ->
            Timber.tag(TAG).w(e, "Send failed for %s", msgType)
            false
        }
    }

    /** Leaves for good: stops retrying, forgets the session token, closes the socket. */
    fun disconnect() {
        Timber.tag(TAG).i("Disconnecting by request")
        sessionToken = null
        tokenConfirmed = false
        roomTarget = null
        reconnectAttempts = 0
        closeCurrentSocket(connectionJob)
        connectionJob = null
    }

    /**
     * Row 744 (P1-12): hands over the session token a previous process persisted, so the next socket resumes that room with
     * `reconnect`. Nothing happens when this process already holds a token (its own is the newer one). Aura's rooms also need
     * the room's own socket to go to; without its code the token is not used, since a resume sent on any other socket is refused.
     */
    fun resumeWith(
        token: String,
        roomCode: String,
    ) {
        if (sessionToken != null || token.isBlank()) return
        if (auraRooms()) {
            if (roomCode.isBlank()) return
            if (roomTarget == null) roomTarget = RoomTarget.Join(roomCode.trim().uppercase())
        }
        sessionToken = token
        tokenConfirmed = false
    }

    /**
     * Forgets the session token and leaves the socket alone: the room it would resume is over — left, or the server refused the
     * resume. Without this a later drop would replay it, and keep retrying as if still in a room (row 744).
     */
    fun forgetSessionToken() {
        sessionToken = null
        tokenConfirmed = false
    }

    /**
     * Row 744: Aura's rooms answer the upgrade to a room that no longer exists with HTTP 404 (400 for a malformed code), before any
     * handshake, so the server's `no_such_room` never arrives. For a held token that is the final answer to the resume: retrying
     * would only repeat it for the whole room window, and the token would be replayed again on every app start.
     * Row 2091: the same for a code typed by hand, which used to be retried five times (31 s) before a vague failure.
     */
    private suspend fun endResumeIfRoomIsGone(error: Exception): Boolean {
        if (!auraRooms() || roomTarget !is RoomTarget.Join) return false
        val status = ConnectionPolicy.refusedUpgradeStatus(error) ?: return false
        if (!ConnectionPolicy.roomIsGone(status)) return false
        Timber.tag(TAG).w("The room refused the upgrade (HTTP %d) — it is gone, not retrying", status)
        sessionToken = null
        tokenConfirmed = false
        roomTarget = null
        droppedAt = null
        _events.emit(ListenTogetherEvent.ResumeRefused(ROOM_GONE_ERROR))
        return true
    }

    /**
     * Closes the socket but keeps the session token, for a user-requested "Reconnect" on a
     * connection that looks wedged. Cancelling the job skips [scheduleReconnect] (its
     * CancellationException is rethrown, not swallowed), so no stale retry races the fresh
     * [connect] that follows — that connect resets the attempt budget and opens a new socket,
     * which replays the kept token as `reconnect` and the room resumes.
     */
    fun dropSocketKeepToken() {
        Timber.tag(TAG).i("Dropping socket for a manual reconnect (token kept)")
        closeCurrentSocket(connectionJob)
        connectionJob = null
    }

    /**
     * The reference is captured, and let go of, BEFORE the close is scheduled: a `connect()` issued right after (the Reconnect button does exactly that) can
     * already have published a NEW socket, and an unguarded `session?.close(); session = null`
     * in a background coroutine would close that new socket instead — a connection that
     * handshakes and then silently never sends again.
     */
    private fun closeCurrentSocket(job: Job?) {
        val old = session
        // Row 2091: at once, or a message sent right after this would still go out on the room being left.
        session = null
        job?.cancel()
        launch { runCatching { old?.close() } }
    }

    /** Releases the HTTP client too. The instance is unusable afterwards. */
    fun release() {
        disconnect()
        runCatching { client.close() }
        cancel()
    }

    private suspend fun openAndRun() {
        val aura = auraRooms()
        val url =
            if (aura) {
                val target = roomTarget ?: run {
                    // Aura's rooms have no lobby: a socket without a room to create or join would be refused.
                    Timber.tag(TAG).i("Aura rooms: no room to go to, not connecting")
                    fatal = true
                    return
                }
                auraUrl(auraRoomsUrl().ifBlank { AURA_ROOMS_URL }, target)
            } else {
                serverUrl().ifBlank { DEFAULT_SERVER_URL }
            }
        usingText = aura
        codec = MessageCodec(compressionEnabled = !aura, json = aura)
        Timber.tag(TAG).i("Connecting (%s)", if (aura) "aura rooms" else "metrolist-compatible")
        // The URL is never logged: a custom server URL is user data (regla 4 del registro — nada
        // de lo que el usuario tecleó va al app.log que comparte desde Ajustes).
        val live = client.webSocketSession(url)
        roomMessagesOpen = false
        session = live
        lastInboundAt = elapsedRealtime()
        serverClock.reset()
        val pending = CompletableDeferred<ServerCapabilities>()
        handshake = pending

        try {
            coroutineScope {
                val reader = launch { readFrames(live) }

                // The handshake is an ordinary message, so it can only be answered once the reader
                // is running — hence the reader starts first and completes `pending` from there.
                send(
                    MessageTypes.CLIENT_CAPABILITIES,
                    ClientCapabilities(
                        // The server rejects a client that says false, with `unsupported_client`.
                        supportsProtobuf = true,
                        supportsCompression = true,
                        clientVersion = clientVersion,
                        syncStart = aura,
                    ),
                )
                val caps =
                    withTimeoutOrNull(HANDSHAKE_TIMEOUT) { pending.await() }
                        ?: throw IllegalStateException("Handshake timed out after $HANDSHAKE_TIMEOUT")

                // Only narrows: a server that cannot inflate must not be sent gzip. Widening is
                // pointless because the 100-byte threshold already suppresses useless compression.
                if (!aura && !caps.supportsCompression) {
                    Timber.tag(TAG).w("Server reports no compression support — sending uncompressed")
                    codec = MessageCodec(compressionEnabled = false)
                }

                val token = sessionToken
                if (token != null) {
                    Timber.tag(TAG).i("Resuming with stored session token")
                    send(MessageTypes.RECONNECT, ReconnectPayload(sessionToken = token))
                }
                roomMessagesOpen = true

                // A completed handshake is what "connected" means, so the budget refills here and
                // not merely when the socket opens — a server that accepts TCP but never answers
                // must not buy itself unlimited retries.
                reconnectDelay = INITIAL_RECONNECT_DELAY
                reconnectAttempts = 0
                droppedAt = null
                _events.emit(
                    ListenTogetherEvent.Connected(
                        serverVersion = caps.serverVersion,
                        compressionEnabled = caps.supportsCompression,
                        resumed = token != null,
                    ),
                )

                val pinger =
                    launch {
                        pingLoop(
                            onDead = {
                                // Row 744 (P1-9): a half-open socket never ends its read loop by itself. Ending it here takes
                                // the normal path down: the reader stops, this socket closes and scheduleReconnect runs.
                                reader.cancel()
                                runCatching { live.cancel() }
                            },
                        )
                    }
                reader.join()
                pinger.cancel()
            }
        } finally {
            // Identity guards, not bare assignments: a forceReconnect (dropSocketKeepToken) opens
            // the NEXT socket while this finally can still be unwinding on another dispatcher
            // thread, and an unconditional `session = null` / `handshake = null` here would wipe
            // the new connection's references out from under it — the room would handshake, then
            // silently lose the ability to send anything.
            if (session === live) session = null
            if (handshake === pending) handshake = null
            // NonCancellable because this runs on the disconnect() path too, where the job has
            // already been cancelled — and close() is itself a suspend call, so without this it
            // would abort immediately and the close frame would never be sent.
            withContext(NonCancellable) { runCatching { live.close() } }
        }
    }

    private suspend fun readFrames(live: DefaultClientWebSocketSession) {
        for (frame in live.incoming) {
            lastInboundAt = elapsedRealtime()
            // Metrolist's server writes BinaryMessage exclusively and Aura's rooms Text exclusively;
            // anything else is not ours.
            val bytes =
                when {
                    usingText && frame is Frame.Text -> frame.readText().encodeToByteArray()
                    !usingText && frame is Frame.Binary -> frame.readBytes()
                    else -> continue
                }
            // Not `getOrElse { continue }`: Kotlin still forbids break/continue inside a lambda,
            // even an inlined one, so the failure has to be unwrapped before the loop can skip.
            val decoded = runCatching { codec.decode(bytes) }.getOrNull()
            if (decoded == null) {
                Timber.tag(TAG).w("Undecodable frame dropped (%d bytes)", bytes.size)
                continue
            }
            val (type, payloadBytes) = decoded
            // Row 817: which messages reached this device, by TYPE only (rule 4: never the payload). The 15 s pong is left out.
            if (type != MessageTypes.PONG) Timber.tag(TAG).i("Received %s", type.take(MAX_LOGGED_TYPE_CHARS))
            val payload = codec.decodePayload(type, payloadBytes)
            handleMessage(type, payload)
        }
        Timber.tag(TAG).i("Read loop ended; socket closed")
    }

    private suspend fun handleMessage(
        type: String,
        payload: Any?,
    ) {
        when (type) {
            MessageTypes.SERVER_CAPABILITIES -> {
                val caps = payload as? ServerCapabilities
                if (caps == null) {
                    Timber.tag(TAG).w("Malformed server_capabilities")
                    return
                }
                Timber.tag(TAG).i("Handshake complete")
                handshake?.complete(caps)
                // Internal to the handshake; the layer above has no use for it.
                return
            }

            MessageTypes.PONG -> {
                val pong = payload as? PongPayload ?: return
                val firstSample =
                    serverClock.recordPong(
                        clientTime = pong.clientTime,
                        serverReceiveTime = pong.serverReceiveTime,
                        serverSendTime = pong.serverSendTime,
                    )
                if (firstSample) {
                    Timber.tag(TAG).i("Server clock calibrated")
                    _events.emit(ListenTogetherEvent.ClockReady)
                }
                return
            }

            // The token is what makes a drop survivable, so it is captured in passing rather than
            // asked of the layer above — which may not have been listening yet.
            MessageTypes.ROOM_CREATED ->
                (payload as? RoomCreatedPayload)?.let {
                    sessionToken = it.sessionToken
                    tokenConfirmed = true
                    // A drop after this must come back to THIS room (Aura's rooms are one socket per room).
                    if (roomTarget != null) roomTarget = RoomTarget.Join(it.roomCode)
                }
            MessageTypes.JOIN_APPROVED ->
                (payload as? JoinApprovedPayload)?.let {
                    sessionToken = it.sessionToken
                    tokenConfirmed = true
                }
            MessageTypes.RECONNECTED -> if (sessionToken != null) tokenConfirmed = true

            MessageTypes.ERROR -> {
                val error = payload as? ErrorPayload
                Timber.tag(TAG).w("Server error: %s %s", error?.code, error?.message)
                if (error != null && error.code in NON_RECOVERABLE_ERROR_CODES) {
                    Timber.tag(TAG).e("Server rejected this client (%s) — not retrying", error.code)
                    fatal = true
                }
            }

            // A room we can no longer return to: the token is spent either way.
            MessageTypes.KICKED -> sessionToken = null
        }
        _events.emit(ListenTogetherEvent.Message(type, payload))
    }

    /**
     * Feeds [ServerClock] and doubles as a liveness signal.
     *
     * The first few pings are close together because the clock is weighted, not averaged: one
     * sample sets the offset and each later one moves it by at most a quarter, so a room joined
     * during the first seconds would otherwise seek against a barely-calibrated clock. After that
     * the interval opens up — the server's read deadline is 60s and any message refreshes it, so
     * [PING_INTERVAL] is also what keeps an idle room's socket alive.
     *
     * It is also the liveness watch (row 744, P1-9), with no timer of its own: after each steady-cadence ping, if nothing at all
     * came back during the interval, the ping counts as unanswered, and [ConnectionPolicy.MAX_UNANSWERED_PINGS] in a row call
     * [onDead]. The calibration pings are not judged: one second is shorter than a slow network's round trip.
     */
    private suspend fun pingLoop(onDead: () -> Unit) {
        var sent = 0
        var unanswered = 0
        while (true) {
            val sentAt = elapsedRealtime()
            val ok =
                send(
                    MessageTypes.PING,
                    PingPayload(clientTime = sentAt, sequence = ++pingSequence),
                )
            if (!ok) return
            sent++
            val steady = sent > CALIBRATION_PINGS
            delay(if (sent < CALIBRATION_PINGS) CALIBRATION_PING_INTERVAL else PING_INTERVAL)
            if (!steady) continue
            unanswered = ConnectionPolicy.unansweredAfter(unanswered, heardSincePing = lastInboundAt >= sentAt)
            if (ConnectionPolicy.socketLooksDead(unanswered)) {
                Timber.tag(TAG).w("No answer to %d pings in a row — the socket is half-open, reconnecting", unanswered)
                onDead()
                return
            }
        }
    }

    private suspend fun scheduleReconnect() {
        if (fatal) {
            _events.emit(ListenTogetherEvent.Disconnected("Server rejected this client", willRetry = false))
            return
        }

        val now = elapsedRealtime()
        val dropped = droppedAt ?: now.also { droppedAt = it }
        // Row 744 (P2-9): inside a room (a token the server accepted in this process) the attempts are not counted, only the time since
        // the drop.
        val inRoom = sessionToken != null && tokenConfirmed
        if (ConnectionPolicy.shouldGiveUp(inRoom, reconnectAttempts, MAX_RECONNECT_ATTEMPTS, dropped, now)) {
            Timber.tag(TAG).w("Gave up after %d reconnection attempts", reconnectAttempts)
            droppedAt = null
            // The token is dropped with the attempts: a later connect() is a fresh join, not a
            // resume, and replaying a token the server may already have expired would be answered
            // with an error rather than a room.
            sessionToken = null
            tokenConfirmed = false
            _events.emit(
                ListenTogetherEvent.Disconnected(
                    reason = "Could not reconnect after $reconnectAttempts attempts",
                    willRetry = false,
                ),
            )
            return
        }

        reconnectAttempts++
        if (inRoom) {
            Timber.tag(TAG).i("Reconnecting to the room in %s (attempt %d)", reconnectDelay, reconnectAttempts)
        } else {
            Timber.tag(TAG).i("Reconnecting in %s (attempt %d of %d)", reconnectDelay, reconnectAttempts, MAX_RECONNECT_ATTEMPTS)
        }
        _events.emit(ListenTogetherEvent.Disconnected("Connection lost", willRetry = true))
        delay(reconnectDelay)
        reconnectDelay = (reconnectDelay * 2).coerceAtMost(MAX_RECONNECT_DELAY)
        connectionJob = null
        startConnection()
    }

    companion object {
        /**
         * The one public server, run by "Nyx" and already shared by several Metrolist forks — the
         * same default upstream SimpMusic ships. Rooms are only shared by clients pointed at the
         * SAME server, so this default is what makes Aura interoperable with SimpMusic and
         * Metrolist out of the box. Verified alive (HTTP 101 Switching Protocols) 2026-08-30.
         */
        const val DEFAULT_SERVER_URL = "wss://metroserverx.meowery.eu/ws"

        /** Aura's own rooms (docs/worker/rooms). Only reachable by Aura clients; chosen in Ajustes ▸ Escuchar juntos. */
        const val AURA_ROOMS_URL = "wss://aura-rooms.toberto4000.workers.dev"

        /** Longer than any message type of the protocol; a server's type is cut to it before it reaches the log. */
        private const val MAX_LOGGED_TYPE_CHARS = 40

        internal fun auraUrl(
            base: String,
            target: RoomTarget,
        ): String {
            val root = base.trim().trimEnd('/')
            return when (target) {
                RoomTarget.Create -> "$root/rooms/create"
                is RoomTarget.Join -> "$root/rooms/join?code=${target.roomCode.trim().uppercase()}"
            }
        }

        private val HANDSHAKE_TIMEOUT = 10.seconds

        /** metroserver `client.go`: the read deadline is 60s and any inbound message refreshes it. */
        private val PING_INTERVAL = 15.seconds
        private val CALIBRATION_PING_INTERVAL = 1.seconds
        private const val CALIBRATION_PINGS = 3

        private val INITIAL_RECONNECT_DELAY: Duration = 1.seconds
        private val MAX_RECONNECT_DELAY: Duration = 60.seconds

        /**
         * How many times a dropped connection is retried before the user is told, in so many words,
         * that it failed. The delay doubles each time — 1s, 2s, 4s, 8s, 16s — so five attempts span
         * a little over half a minute of genuinely bad network before giving up rather than
         * retrying into a flat battery.
         *
         * Counted attempts, not elapsed time: the budget refills only on a COMPLETED handshake, so
         * a server that accepts the socket and then goes quiet still exhausts it.
         *
         * Only outside a room: with a session token held, [ConnectionPolicy.ROOM_RESUME_WINDOW_MS] decides instead (row 744).
         */
        private const val MAX_RECONNECT_ATTEMPTS = 5

        /**
         * Errors where reconnecting repeats the same rejection. Everything else the server sends —
         * `rate_limited`, `invalid_payload`, `unknown_message_type` — is about one message, not the
         * connection, and must NOT stop retrying.
         */
        private val NON_RECOVERABLE_ERROR_CODES = setOf("unsupported_client")
    }
}

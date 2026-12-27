package iad1tya.echo.music.tvlink

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import iad1tya.echo.music.listentogether.ListenTogetherClient
import iad1tya.echo.music.playback.LocalNetworkAccess
import java.security.KeyPair
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import timber.log.Timber

/**
 * Registry row 907: the two ends of «Iniciar sesión en la TV» over the rooms Worker (docs/worker/rooms, the tvlink routes). The relay
 * only sees [TvLinkCode.relayId] and sealed blobs. Nothing here logs a code, a key, a blob or the session: only HTTP status codes.
 * No retry loop and no polling: the TV keeps ONE socket open while its screen shows the code, and the Worker pushes the session
 * (or «expired», at most 2 minutes later) to it.
 *
 * Row 2311: when the relay fails, the same code works over the Wi-Fi both devices share ([TvLinkLocal]). The device that shows it calls
 * out there from the start, and the phone turns to it only when the relay did not answer for this code.
 */
object TvLinkRelay {
    private const val TAG = "TvLink"

    private val httpBase: String get() = ListenTogetherClient.AURA_ROOMS_URL.replaceFirst("wss://", "https://")

    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private val socketHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    /** This device as the other end will read it, e.g. «samsung SM-S938B». A model name, never the user-given device name. */
    fun thisDevice(): String {
        val maker = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        return TvLinkPayload.deviceLabel(if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model")
    }

    /** [SERVER] = the relay answered that it is failing: the user's connection works, and must not be blamed (row 2308). */
    enum class Failure { NO_LINK, WRONG_CODE, ALREADY_USED, TOO_BIG, SERVER, NETWORK }

    sealed interface Outcome<out T> {
        data class Ok<T>(val value: T) : Outcome<T>
        data class Failed(val why: Failure) : Outcome<Nothing>
    }

    internal fun failureOf(status: Int): Failure = when (status) {
        404 -> Failure.NO_LINK
        409 -> Failure.ALREADY_USED
        413 -> Failure.TOO_BIG
        429, in 500..599 -> Failure.SERVER
        else -> Failure.NETWORK
    }

    /**
     * TV: what a socket that ended says. The relay failing shows as an error status instead of the upgrade ([status]), or as a socket
     * that opens and is cut before the relay confirms the code ([opened] while still Connecting). Anything else is the connection.
     */
    internal fun endedState(last: Receiver.State, opened: Boolean, status: Int?): Receiver.State = when (last) {
        Receiver.State.Connecting ->
            if (opened || (status != null && failureOf(status) == Failure.SERVER)) Receiver.State.ServerDown else Receiver.State.Disconnected
        is Receiver.State.Waiting -> Receiver.State.Disconnected
        else -> last
    }

    /** How long the phone looks on the Wi-Fi after the relay failed that way; null when the relay's answer stands. */
    internal fun nearbyWaitMs(why: Failure): Long? = when (why) {
        Failure.SERVER, Failure.NETWORK -> 12_000L
        // The relay came back after the other device had tried it. A wrong code should not take long to say so.
        Failure.NO_LINK -> 5_000L
        Failure.WRONG_CODE, Failure.ALREADY_USED, Failure.TOO_BIG -> null
    }

    /** Phone: the direct way for one code, open from the moment the relay failed until it is sent, given up or too old. */
    private class Nearby(val code: String, val phone: TvLinkLocal.Phone)

    private var nearby: Nearby? = null

    @Synchronized
    private fun nearbyFor(normalized: String): TvLinkLocal.Phone? = nearby?.takeIf { it.code == normalized && it.phone.isOpen }?.phone

    @Synchronized
    private fun openNearby(context: Context, normalized: String): TvLinkLocal.Phone? {
        nearbyFor(normalized)?.let { return it }
        closeNearby()
        if (!LocalNetworkAccess.isGranted(context)) return null
        // Some phones drop what is sent to the whole network unless an app says it is listening.
        val hearing = runCatching {
            context.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("tvlink")?.apply { acquire() }
        }.getOrNull()
        val release = { runCatching { hearing?.release() }; Unit }
        return runCatching { TvLinkLocal.Phone(normalized, onClosed = release) }
            .onSuccess { nearby = Nearby(normalized, it) }
            .onFailure {
                release()
                Timber.tag(TAG).w("nearby: %s", it.javaClass.simpleName)
            }
            .getOrNull()
    }

    /** Phone: the code is done with, or its screen is gone. With [only], just that one: a newer code may have taken its place. */
    @Synchronized
    fun closeNearby(only: TvLinkLocal.Phone? = null) {
        only?.close()
        if (only != null && nearby?.phone !== only) return
        nearby?.phone?.close()
        nearby = null
    }

    /** Phone: which device is asking for this code. A code typed wrong opens nothing ([Failure.WRONG_CODE] or [Failure.NO_LINK]). */
    suspend fun helloOf(context: Context, normalized: String): Outcome<TvLinkHello> = withContext(Dispatchers.IO) {
        nearbyFor(normalized)?.hello(0)?.let { return@withContext Outcome.Ok(it) }
        val relay = relayHello(normalized)
        // Given up for another code meanwhile: opening here would close the one that took its place.
        ensureActive()
        val wait = (relay as? Outcome.Failed)?.let { nearbyWaitMs(it.why) } ?: return@withContext relay
        val phone = openNearby(context, normalized) ?: return@withContext relay
        val hello = phone.hello(wait)
        ensureActive()
        if (hello != null) return@withContext Outcome.Ok(hello)
        closeNearby(phone)
        relay
    }

    private suspend fun relayHello(normalized: String): Outcome<TvLinkHello> = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$httpBase/tvlink/hello?id=${TvLinkCode.relayId(normalized)}").get().build()
        runCatching {
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) {
                    Timber.tag(TAG).w("hello: http %d", res.code)
                    return@use Outcome.Failed(failureOf(res.code))
                }
                val blob = JSONObject(res.body.string()).optString("hello")
                val hello = TvLinkSeal.open(normalized, TvLinkSeal.HELLO, blob)?.let(TvLinkPayload::parseHello)
                if (hello == null) Outcome.Failed(Failure.WRONG_CODE) else Outcome.Ok(hello)
            }
        }.getOrElse {
            Timber.tag(TAG).w("hello: %s", it.javaClass.simpleName)
            Outcome.Failed(Failure.NETWORK)
        }
    }

    /**
     * Phone: seals [session] with the code and to the TV's key from its hello ([TvLinkSessionSeal]) and hands it to the relay.
     * Ok(true) = the TV opened it and acknowledged at once; Ok(false) = no ack yet, the TV gets it on its reconnect.
     * Over the Wi-Fi when that is how the TV was found, or when the relay fails only now.
     */
    suspend fun send(context: Context, normalized: String, tvPublicKey: ByteArray, session: TvLinkSession): Outcome<Boolean> = withContext(Dispatchers.IO) {
        val tvKey = TvLinkKeys.publicFrom(tvPublicKey) ?: return@withContext Outcome.Failed(Failure.WRONG_CODE)
        val sealed = TvLinkSessionSeal.seal(normalized, tvKey, TvLinkPayload.session(session))
        val direct = nearbyFor(normalized)
        val relay = if (direct == null) relaySend(normalized, sealed) else null
        val why = (relay as? Outcome.Failed)?.why
        if (relay != null && why != Failure.SERVER && why != Failure.NETWORK) return@withContext relay
        val phone = direct ?: openNearby(context, normalized)
        // Only to the device the person said yes to.
        val same = phone?.hello(if (direct == null) 12_000L else 0L)?.publicKey?.contentEquals(tvPublicKey) == true
        val sent = same && phone.send(sealed)
        if (phone != null) closeNearby(phone)
        if (sent) Outcome.Ok(true) else relay ?: Outcome.Failed(Failure.NETWORK)
    }

    private suspend fun relaySend(normalized: String, sealed: String): Outcome<Boolean> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("session", sealed).toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$httpBase/tvlink/send?id=${TvLinkCode.relayId(normalized)}").post(body).build()
        runCatching {
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) {
                    Timber.tag(TAG).w("send: http %d", res.code)
                    return@use Outcome.Failed(failureOf(res.code))
                }
                Outcome.Ok(JSONObject(res.body.string()).optBoolean("delivered"))
            }
        }.getOrElse {
            Timber.tag(TAG).w("send: %s", it.javaClass.simpleName)
            Outcome.Failed(Failure.NETWORK)
        }
    }

    /** TV: one socket while the code is on screen. [stop] it when the screen goes away. */
    class Receiver {
        sealed interface State {
            data object Connecting : State
            data class Waiting(val expiresAt: Long) : State
            data class Received(val session: TvLinkSession) : State
            data object Expired : State
            data object AlreadyUsed : State
            /** Something arrived that does not open with this code: never imported. */
            data object Invalid : State
            data object Disconnected : State
            /** The relay is failing, not this connection (row 2308). */
            data object ServerDown : State
        }

        private val _state = MutableStateFlow<State>(State.Connecting)
        val state: StateFlow<State> = _state.asStateFlow()

        /** A session that arrived one way is never replaced by what the other still says. */
        private fun now(state: State) = _state.update { if (it is State.Received) it else state }

        @Volatile private var socket: WebSocket? = null
        private var calling: TvLinkLocal.Device<TvLinkSession>? = null

        /** [keys] is the pair made for this code: the same one on every reconnect, or the phone's session would not open. */
        fun start(normalized: String, device: String, keys: KeyPair) {
            stop()
            _state.value = State.Connecting
            calling = runCatching {
                TvLinkLocal.Device(
                    normalized = normalized,
                    hello = TvLinkSeal.seal(normalized, TvLinkSeal.HELLO, TvLinkPayload.hello(device, keys.public.encoded)),
                    open = { TvLinkSessionSeal.open(normalized, keys.private, it)?.let(TvLinkPayload::parseSession) },
                    onSession = {
                        // First, so nothing the relay still says replaces what arrived.
                        hangUp()
                        now(State.Received(it))
                    },
                )
            }.onFailure { Timber.tag(TAG).w("nearby: %s", it.javaClass.simpleName) }.getOrNull()
            val request = runCatching {
                Request.Builder().url("${ListenTogetherClient.AURA_ROOMS_URL}/tvlink/wait?id=${TvLinkCode.relayId(normalized)}").build()
            }.getOrNull() ?: run { _state.value = State.Disconnected; return }
            socket = socketHttp.newWebSocket(
                request,
                object : WebSocketListener() {
                    @Volatile private var opened = false

                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        opened = true
                        val hello = TvLinkSeal.seal(normalized, TvLinkSeal.HELLO, TvLinkPayload.hello(device, keys.public.encoded))
                        webSocket.send(JSONObject().put("type", "hello").put("payload", JSONObject().put("hello", hello)).toString())
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (socket !== webSocket) return
                        val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
                        val payload = msg.optJSONObject("payload") ?: JSONObject()
                        when (msg.optString("type")) {
                            "waiting" -> now(State.Waiting(payload.optLong("expiresAt")))
                            "session" -> {
                                val session = TvLinkSessionSeal.open(normalized, keys.private, payload.optString("session"))
                                    ?.let(TvLinkPayload::parseSession)
                                // A blob that does not open with this code and this TV's key is not from the user's phone: never imported.
                                // Only an opened session is acknowledged: the ack is what spends the single use on the relay (queued
                                // before the close that stop() sends next).
                                if (session != null) webSocket.send(JSONObject().put("type", "ack").toString())
                                now(if (session != null) State.Received(session) else State.Invalid)
                            }
                            "expired" -> now(State.Expired)
                            "error" -> if (payload.optString("code") == "already_used") now(State.AlreadyUsed)
                        }
                    }

                    // OkHttp calls onClosed only once both sides have closed: without this answer a socket the relay closed never ended.
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = ended(webSocket, opened, null)

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        Timber.tag(TAG).w("wait: %s", t.javaClass.simpleName)
                        ended(webSocket, opened, response?.code)
                    }
                },
            )
        }

        private fun ended(webSocket: WebSocket, opened: Boolean, status: Int?) {
            if (socket !== webSocket) return
            socket = null
            _state.update { endedState(it, opened, status) }
        }

        /** The code ran out on this side (the Worker says so too, but a dead network would never tell). */
        fun expire() {
            stop()
            now(State.Expired)
        }

        fun stop() {
            calling?.close()
            calling = null
            hangUp()
        }

        private fun hangUp() {
            val s = socket
            socket = null
            s?.close(1000, "bye")
        }
    }
}

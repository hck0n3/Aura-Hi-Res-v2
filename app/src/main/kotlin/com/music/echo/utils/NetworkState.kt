package iad1tya.echo.music.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.core.content.getSystemService
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.AutoOfflineModeKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.playback.PlaybackErrorClassifier
import iad1tya.echo.music.playback.PlaybackOfflineSession
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException

/**
 * 🔴 ¿HAY RED AHORA MISMO? — una sola respuesta para todo el proceso, observable desde Compose.
 *
 * Existe porque [NetworkConnectivityObserver], el observador que ya había, expone un
 * `Channel(CONFLATED).receiveAsFlow()`: eso es de **un solo consumidor**, cada emisión se la lleva
 * uno. Añadirle colectores desde la interfaz le robaría los avisos a quien ya los usa
 * (`LyricsHelper`, `MusicService`, `NetworkReload`), así que el modo sin conexión automático trae su
 * propio callback y un [StateFlow], que sí es para muchos y además tiene valor actual — lo que una
 * pantalla necesita al recomponerse.
 *
 * ── Qué cuenta como "hay red" ─────────────────────────────────────────────────────────────────────
 * Un transporte activo, **sin** exigir `NET_CAPABILITY_VALIDATED`, la misma lectura que
 * [isInternetAvailable]. Y es a propósito: el propio [NetworkConnectivityObserver] tiene escrito por
 * qué (portales cautivos ya firmados, VPN corporativas, IPv6 puro, redes donde la sonda de
 * validación está bloqueada — llevan tráfico perfectamente y nunca reportan VALIDATED). Aquí el
 * error caro es declarar "sin conexión" con red buena, porque eso le esconde su biblioteca en línea;
 * el error barato es lo contrario, que solo deja la pantalla de error que ya existía. Así que se
 * peca de optimista.
 *
 * ── El retardo ────────────────────────────────────────────────────────────────────────────────────
 * Perder la red espera [AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS] y **vuelve a mirar** antes de
 * declararlo; recuperarla es inmediato. El razonamiento está en [AutoOfflinePolicy].
 */
object NetworkState {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _online = MutableStateFlow(true)

    /** true = hay red. Arranca en true: sin haber mirado todavía, lo seguro es NO esconderle nada. */
    val online: StateFlow<Boolean> = _online.asStateFlow()

    // Evidence for the playback offline session (PlaybackOfflineSession) ONLY — never a gate for [online] (row 284 /
    // ronda 9: VPN, IPv6-only and signed-in captive portals carry traffic and never report VALIDATED).
    private val _validated = MutableStateFlow(false)

    /** The default network currently reports `NET_CAPABILITY_VALIDATED`. */
    val validated: StateFlow<Boolean> = _validated.asStateFlow()

    private val _epoch = MutableStateFlow(0L)

    /** Bumped on every `onAvailable` of a default network: lets a caller ask "did the network change since?". */
    val epoch: StateFlow<Long> = _epoch.asStateFlow()

    private val _capsEpoch = MutableStateFlow(0L)

    /** Bumped on every `onCapabilitiesChanged`, AFTER [validated] was re-read for it. */
    val capsEpoch: StateFlow<Long> = _capsEpoch.asStateFlow()

    private val _validatedGains = MutableStateFlow(0L)

    /**
     * Bumped each time the default network becomes VALIDATED (false → true), BEFORE [validated] is set (a reader reads
     * [validated] first, so a `validated` read as true always comes with its gain counted): a gain that a reader not looking at
     * that moment still tells, even if VALIDATED was lost and came back in between (row 1236: a list cover whose retry was in
     * flight).
     */
    val validatedGains: StateFlow<Long> = _validatedGains.asStateFlow()

    private val _lackedInternetEpoch = MutableStateFlow<Long?>(null)

    /**
     * The [epoch] on which the internet did not answer twice in a row (Inicio's feed, or [checkInternet]); null once it does
     * (the feed loads, a song resolves from the network, the check is answered, «Reintentar en línea»). Screens only.
     */
    val lackedInternetEpoch: StateFlow<Long?> = _lackedInternetEpoch.asStateFlow()

    fun noteLackedInternet(epoch: Long?) {
        _lackedInternetEpoch.value = epoch
    }

    private val _internetAnswered = MutableSharedFlow<Long>(extraBufferCapacity = 1)

    /** Emitted with the [epoch] [checkInternet] got an answer on: the same proof ends the player's offline session (MusicService). */
    val internetAnswered: SharedFlow<Long> = _internetAnswered.asSharedFlow()

    private const val TAG = "NetworkState"

    private var internetCheck: Job? = null
    private var internetCheckEpoch = 0L

    /**
     * The screens' own question on a default network Android has not validated (never on a VPN, nor with the automatic mode off
     * or the manual switch on): does the internet answer? Two failures for lack of internet [AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS]
     * apart on the same network set [lackedInternetEpoch]; an answer clears it. One check at a time (one for a newer network
     * replaces the one still asking the old), asked by an event (the app or Inicio seen, its feed failing, a network arriving
     * without validation while the app is seen or losing it, «Reintentar en línea»): never a timer.
     */
    @Synchronized
    fun checkInternet() {
        val asked = _epoch.value
        if (internetCheck?.isActive == true && internetCheckEpoch == asked && !captivePortalOffVpn()) return
        if (PrefsBridge.peek(AutoOfflineModeKey) == false || PrefsBridge.peek(OfflineModeKey) == true) return
        if (!unvalidatedOffVpn()) return
        internetCheck?.cancel()
        internetCheckEpoch = asked
        // Android's own verdict, no request: a captive portal not signed in yet is no internet (its page would answer for it).
        if (captivePortalOffVpn()) {
            if (_lackedInternetEpoch.value != asked) Timber.tag(TAG).i("NET_CHECK epoch=%d result=captive_portal", asked)
            _lackedInternetEpoch.value = asked
            return
        }
        internetCheck = scope.launch {
            var answered = false
            val result = run ask@{
                repeat(2) { attempt ->
                    if (attempt > 0) delay(AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS)
                    val failure = YouTube.visitorData().exceptionOrNull()
                    if (_epoch.value != asked) return@launch
                    // An answer, also one that cannot be read, clears it; a timeout or a cancelled request proves nothing.
                    if (failure !is IOException && failure !is CancellationException) {
                        _lackedInternetEpoch.compareAndSet(asked, null)
                        _internetAnswered.tryEmit(asked)
                        answered = true
                    }
                    if (failure == null || !PlaybackErrorClassifier.isConnectivityCause(failure) || !unvalidatedOffVpn()) {
                        return@ask if (answered) "answered" else "inconclusive"
                    }
                }
                _lackedInternetEpoch.value = asked
                "no_internet"
            }
            Timber.tag(TAG).i("NET_CHECK epoch=%d result=%s", asked, result)
        }
    }

    private var revalidationAskedEpoch = Long.MIN_VALUE
    private var revalidationAskedAtMs = 0L

    /**
     * A request failed for lack of internet while Android still reports the network VALIDATED (data with no coverage, a wifi
     * whose line died): Android is asked to check that network again — its verdict, if it fails, drops VALIDATED and
     * [updateValidation] asks [checkInternet]. Only with the automatic mode on and the manual switch off, never on a VPN, at
     * most once per network ([epoch]) per [PlaybackOfflineSession.PROBE_AFTER_MS]. Called by a failure, never a timer.
     */
    @Synchronized
    fun reportNoInternet() {
        if (PrefsBridge.peek(AutoOfflineModeKey) == false || PrefsBridge.peek(OfflineModeKey) == true) return
        val cm = connectivityManager ?: return
        val network = runCatching { cm.activeNetwork }.getOrNull() ?: return
        val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull() ?: return
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
        val epoch = _epoch.value
        val now = SystemClock.elapsedRealtime()
        if (epoch == revalidationAskedEpoch && now - revalidationAskedAtMs < PlaybackOfflineSession.PROBE_AFTER_MS) return
        revalidationAskedEpoch = epoch
        revalidationAskedAtMs = now
        runCatching { cm.reportNetworkConnectivity(network, false) }
            .onSuccess { Timber.tag(TAG).i("NET_CHECK epoch=%d result=revalidation_asked", epoch) }
    }

    /**
     * «Reintentar en línea»: the screens go back online at once, and the question is asked again. False when Android's own
     * verdict (a captive portal) answered it at once: still no internet, so the player keeps its session too (row 952).
     */
    fun retryInternet(): Boolean {
        _lackedInternetEpoch.value = null
        checkInternet()
        return _lackedInternetEpoch.value == null
    }

    /** The default network is one Android has not validated, off a VPN: only there may «no answer» be read as «no internet». */
    private fun unvalidatedOffVpn(): Boolean {
        val cm = connectivityManager ?: return false
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() ?: return false
        return !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Android found a captive portal on the default network (not signed in yet), off a VPN. */
    private fun captivePortalOffVpn(): Boolean {
        val cm = connectivityManager ?: return false
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull() ?: return false
        return !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
    }

    private var connectivityManager: ConnectivityManager? = null
    private var pendingOffline: Job? = null
    private var started = false

    /** Llamado una vez desde `App.onCreate`. Repetirlo no registra un segundo callback. */
    fun start(context: Context) {
        if (started) return
        started = true
        val cm = context.getSystemService<ConnectivityManager>() ?: return
        connectivityManager = cm
        _online.value = readNow(cm)
        updateValidation(cm)
        // The shared log says what the screens and the player were told, only when it changes (states and counters only).
        scope.launch {
            combine(_online, _validated, _epoch, _lackedInternetEpoch) { online, validated, epoch, lacked ->
                "online=$online validated=$validated epoch=$epoch no_internet=${lacked == epoch}"
            }.distinctUntilChanged().collect { Timber.tag(TAG).i("NET_STATE %s", it) }
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            // Los tres hacen lo mismo — releer y decidir — porque el callback dice "algo cambió" y la
            // verdad está en `readNow`, no en cuál de los tres llegó. Un `onAvailable` de una red sin
            // transporte útil no debe encender nada, y un `onLost` de la wifi mientras quedan datos
            // no debe apagar nada.
            override fun onAvailable(network: Network) {
                _epoch.update { it + 1 }
                refresh()
                if (AppForeground.visible.value) checkInternet()
            }
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                refresh()
                _capsEpoch.update { it + 1 }
            }
            // API 29+: Data Saver / a background restriction blocks the app (activeNetwork reads null, so "no network");
            // lifting it brings no onAvailable, so the unblock counts as a network change of its own.
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                if (!blocked) _epoch.update { it + 1 }
                refresh()
                if (!blocked && AppForeground.visible.value) checkInternet()
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
            .onFailure {
                // Sin callback no hay automático: se queda en "hay red" y el interruptor manual sigue
                // siendo la vía. Nunca al contrario.
                _online.value = true
            }
    }

    private var captivePortal = false

    private fun updateValidation(cm: ConnectivityManager) {
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val lost = _validated.value && !validated
        val gained = !_validated.value && validated
        if (gained) _validatedGains.update { it + 1 }
        _validated.value = validated
        // Android flags a portal a moment after the network arrives: that flag is asked about too (no request is made for it).
        val portal = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
        val portalFound = portal && !captivePortal
        captivePortal = portal
        if (lost || portalFound) checkInternet()
    }

    /** One re-read of the system's state. Also called by the activity when it returns to the foreground: one thread at a time. */
    @Synchronized
    fun refresh() {
        val cm = connectivityManager ?: return
        updateValidation(cm)
        if (readNow(cm)) {
            pendingOffline?.cancel()
            pendingOffline = null
            _online.value = true
            return
        }
        // Ya hay una cuenta atrás en marcha: dejarla correr. Reiniciarla con cada aviso de un aparato
        // que va y viene (los `onLost` en ráfaga de un cambio de red) la haría no llegar nunca.
        if (pendingOffline?.isActive == true) return
        pendingOffline = scope.launch {
            delay(AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS)
            // Segunda lectura: el hueco puede haberse cerrado solo mientras esperábamos.
            if (!readNow(cm)) _online.value = false
        }
    }

    private fun readNow(cm: ConnectivityManager): Boolean {
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
            ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }
}

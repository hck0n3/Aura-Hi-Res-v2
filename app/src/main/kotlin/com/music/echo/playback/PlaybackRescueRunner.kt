package iad1tya.echo.music.playback

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.core.content.getSystemService
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.AudioQuality
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.ProxyEnabledKey
import iad1tya.echo.music.echomusic.updater.checkForUpdate
import iad1tya.echo.music.playback.PlaybackRescue.Facts
import iad1tya.echo.music.playback.PlaybackRescue.Outcome
import iad1tya.echo.music.playback.PlaybackRescue.Step
import iad1tya.echo.music.playback.PlaybackRescue.StepState
import iad1tya.echo.music.utils.BotDetectionMitigator
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PrefsBridge
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.cipher.CipherDeobfuscator
import iad1tya.echo.music.utils.cipher.PlayerJsFetcher
import iad1tya.echo.music.utils.cipher.RemotePlayerConfig
import iad1tya.echo.music.utils.sabr.EjsNTransformSolver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Owner 2026-12-17 («botón de pánico»): runs the plan of [PlaybackRescue]. Only [start] begins a run, and only the screen's
 * button calls it: nothing here runs on its own, on a timer or at startup (AGENTS.md rule 7), and a second run waits
 * [PlaybackRescue.COOLDOWN_MS].
 *
 * Every step is a repair the app already had, run once and bounded by a timeout. Read, never written: the offline switch, the
 * proxy, the account. Never touched: the cookie and the account's session ids (rows 29, 64, 71, 80), the unavailable-songs
 * list (row 327), the song cache and the downloads, the licence. Logs carry step names, states and the test song's id only.
 */
object PlaybackRescueRunner {
    private const val TAG = "PlaybackRescue"

    data class State(
        val running: Boolean = false,
        val steps: Map<Step, StepState> = Step.entries.associateWith { StepState.PENDING },
        val outcome: Outcome? = null,
        val proxyHint: Boolean = false,
        /** The loaded song had stopped on an error and was loaded again. */
        val reloaded: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile
    private var lastRunAtMs: Long? = null

    /** Milliseconds until [start] accepts another run; 0 when it does. */
    fun cooldownLeftMs(): Long = PlaybackRescue.cooldownLeftMs(lastRunAtMs, SystemClock.elapsedRealtime())

    /** The user's tap. False when a run is in flight or the last one was less than [PlaybackRescue.COOLDOWN_MS] ago. */
    @Synchronized
    fun start(context: Context, service: MusicService?): Boolean {
        if (_state.value.running || cooldownLeftMs() > 0L) return false
        lastRunAtMs = SystemClock.elapsedRealtime()
        _state.value = State(running = true)
        val app = context.applicationContext
        scope.launch {
            val outcome = runCatching { runSteps(app, service) }.getOrElse {
                Timber.tag(TAG).w("RESCUE failed error=%s", it.javaClass.simpleName)
                Outcome.WAIT_FOR_FIX
            }
            _state.value = _state.value.copy(
                running = false,
                outcome = outcome,
                proxyHint = PlaybackRescue.showProxyHint(outcome, PrefsBridge.peek(ProxyEnabledKey) == true),
                steps = _state.value.steps.mapValues { (_, s) ->
                    if (s == StepState.PENDING || s == StepState.RUNNING) StepState.SKIPPED else s
                },
            )
            Timber.tag(TAG).i("RESCUE outcome=%s", outcome.name)
        }
        return true
    }

    private fun mark(step: Step, state: StepState) {
        _state.value = _state.value.copy(steps = _state.value.steps + (step to state))
        if (state != StepState.RUNNING) Timber.tag(TAG).i("RESCUE step=%s state=%s", step.name, state.name)
    }

    /**
     * [block] with a deadline that holds even when it is inside a blocking request: the wait ends at [ms], the request is left
     * to finish (or time out) on its own. null = no answer in time, or it threw.
     */
    private suspend fun <T> bounded(ms: Long, block: suspend () -> T): T? {
        val job = scope.async { runCatching { block() }.getOrNull() }
        val result = withTimeoutOrNull(ms) { job.await() }
        if (job.isActive) job.cancel()
        return result
    }

    private suspend fun step(step: Step, ms: Long, block: suspend () -> Boolean): Boolean {
        mark(step, StepState.RUNNING)
        val ok = bounded(ms, block) == true
        mark(step, if (ok) StepState.DONE else StepState.FAILED)
        return ok
    }

    private suspend fun runSteps(context: Context, service: MusicService?): Outcome {
        Timber.tag(TAG).i("RESCUE start service=%b", service != null)

        // 1 · The connection. Read only: the offline switch is the user's.
        mark(Step.CONNECTION, StepState.RUNNING)
        var facts = Facts(
            offlineModeOn = PrefsBridge.peek(OfflineModeKey) == true,
            online = NetworkState.online.value,
            signedIn = YouTube.cookie != null,
        )
        if (!PlaybackRescue.stopsAtConnection(facts)) {
            // The offline banner's «Reintentar en línea»: false is Android's own «no internet here» (a captive portal).
            if (NetworkState.retryInternet()) PlaybackOfflineSession.requestRetryOnline() else facts = facts.copy(online = false)
        }
        if (PlaybackRescue.stopsAtConnection(facts)) {
            mark(Step.CONNECTION, StepState.FAILED)
            return PlaybackRescue.decide(facts)
        }
        mark(Step.CONNECTION, StepState.DONE)

        // 2 · The fix the creator publishes online (the live player configuration).
        step(Step.LIVE_FIX, 25_000L) { RemotePlayerConfig.manualRefresh(context) }

        // 3 · The decoders: cached player code dropped, both WebViews closed. Nothing is built here (rows 330/337).
        step(Step.DECODER, 20_000L) {
            PlayerJsFetcher.invalidateCache()
            CipherDeobfuscator.resetForRescue()
            EjsNTransformSolver.resetForRescue()
            true
        }

        // 4 · A new anonymous session (its own 45 s cooldown). The account's cookie and ids are never written.
        step(Step.SESSION, 20_000L) {
            BotDetectionMitigator.rotateGuestSession()
            true
        }

        // 5 · Links, refusals and retry counters.
        var lastFailedOrLoaded: String? = null
        step(Step.LINKS, 10_000L) {
            YTPlayerUtils.forgetRefusalsForRescue()
            if (service != null) lastFailedOrLoaded = withContext(Dispatchers.Main) { service.forgetLinksForRescue() }
            true
        }

        // 6 · A real song: its link and its first bytes. Nothing is played, cached or marked.
        val testId = PlaybackRescue.testSongId(lastFailedOrLoaded, null, YTPlayerUtils.PLACEHOLDER_VIDEO_ID)
        Timber.tag(TAG).i("RESCUE test id=%s", testId)
        val cm = context.getSystemService<ConnectivityManager>()
        val passed = step(Step.TEST_SONG, 60_000L) {
            if (cm == null) false else withContext(Dispatchers.IO) {
                val data = YTPlayerUtils.playerResponseForPlayback(
                    videoId = testId,
                    audioQuality = AudioQuality.OPUS,
                    connectivityManager = cm,
                    context = context,
                ).getOrNull()
                data != null && YTPlayerUtils.linkPlays(data)
            }
        }
        facts = facts.copy(
            testPassed = passed,
            online = NetworkState.online.value,
            webViewBroken = YTPlayerUtils.webViewBrokenForProcess,
            sessionRefused = YTPlayerUtils.identityRejections.isIdentityShaped,
        )

        // 7 · The loaded song, when it had stopped on an error.
        if (passed && service != null) {
            mark(Step.RELOAD, StepState.RUNNING)
            val reloaded = bounded(10_000L) { withContext(Dispatchers.Main) { service.reloadFailedSongForRescue() } } == true
            _state.value = _state.value.copy(reloaded = reloaded)
            mark(Step.RELOAD, if (reloaded) StepState.DONE else StepState.SKIPPED)
        } else {
            mark(Step.RELOAD, StepState.SKIPPED)
        }

        // 8 · Not fixed: is a newer version out?
        if (!passed && facts.online) {
            mark(Step.UPDATE, StepState.RUNNING)
            val newer = bounded(25_000L) {
                val answer = CompletableDeferred<Boolean?>()
                checkForUpdate(
                    context,
                    onSuccess = { _, isAvailable, _, _, _, _, _, _, _ -> answer.complete(isAvailable) },
                    onError = { answer.complete(null) },
                )
                answer.await()
            }
            facts = facts.copy(updateAvailable = newer == true)
            mark(Step.UPDATE, if (newer == null) StepState.FAILED else StepState.DONE)
        } else {
            mark(Step.UPDATE, StepState.SKIPPED)
        }
        return PlaybackRescue.decide(facts)
    }
}

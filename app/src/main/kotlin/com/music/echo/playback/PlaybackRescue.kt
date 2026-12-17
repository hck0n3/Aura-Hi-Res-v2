package iad1tya.echo.music.playback

/**
 * Owner 2026-12-17 («botón de pánico»: «en caso de que el reproductor deje de sonar presione aquí»): the plan of the playback
 * rescue. The user taps it; every repair the app already has runs once, in [Step] order, and a real song is then asked for
 * (its link and its first bytes, nothing is played). What was learnt becomes [Facts], and [decide] turns them into the one
 * [Outcome] the screen explains in plain words.
 *
 * Pure (no Android, no network): `PlaybackRescueTest` pins every outcome. [PlaybackRescueRunner] runs the steps.
 */
object PlaybackRescue {
    /** The steps, in the order they run and are listed on the screen. */
    enum class Step {
        /** The manual offline switch, the network Android reports and one fresh «is there internet» question. */
        CONNECTION,
        /** The live player configuration the app's creator publishes (the fix that arrives without an update). */
        LIVE_FIX,
        /** The cached player code and the two decoders (rebuilt by the next song, never here). */
        DECODER,
        /** A new anonymous session; the account's sign-in is never touched. */
        SESSION,
        /** The links and refusals remembered for the songs of the queue, and the retry counters. */
        LINKS,
        /** A real song is resolved and its first bytes are asked for. */
        TEST_SONG,
        /** The loaded song, when it had stopped on an error, is loaded again. */
        RELOAD,
        /** Only when the test did not pass: is there a newer version of the app? */
        UPDATE,
    }

    enum class StepState { PENDING, RUNNING, DONE, SKIPPED, FAILED }

    enum class Outcome {
        /** The test song resolved and its bytes came. */
        FIXED,
        /** No network, or one without internet. */
        NO_INTERNET,
        /** The user's own «Modo sin conexión» switch is on: nothing online can play until it is off. */
        OFFLINE_MODE_ON,
        /** Signed in and the session is being refused: signing out and in again is the user's step. */
        SESSION_EXPIRED,
        /** The system WebView failed in a way that lasts until the app is closed. */
        WEBVIEW_NEEDS_RESTART,
        /** The test did not pass and a newer version of the app is out. */
        UPDATE_AVAILABLE,
        /** The test did not pass and nothing here explains it: the creator's fix is on its way. */
        WAIT_FOR_FIX,
    }

    /** What the run learnt. Every field is a state, never a title, a link or an account. */
    data class Facts(
        val offlineModeOn: Boolean = false,
        val online: Boolean = true,
        val testPassed: Boolean = false,
        val webViewBroken: Boolean = false,
        val signedIn: Boolean = false,
        val sessionRefused: Boolean = false,
        val updateAvailable: Boolean = false,
    )

    fun decide(facts: Facts): Outcome = when {
        facts.offlineModeOn -> Outcome.OFFLINE_MODE_ON
        !facts.online -> Outcome.NO_INTERNET
        facts.testPassed -> Outcome.FIXED
        facts.webViewBroken -> Outcome.WEBVIEW_NEEDS_RESTART
        facts.signedIn && facts.sessionRefused -> Outcome.SESSION_EXPIRED
        facts.updateAvailable -> Outcome.UPDATE_AVAILABLE
        else -> Outcome.WAIT_FOR_FIX
    }

    /** Nothing online is tried while the user's offline switch is on or there is no internet: the run ends at [Step.CONNECTION]. */
    fun stopsAtConnection(facts: Facts): Boolean = facts.offlineModeOn || !facts.online

    /** The proxy is the user's own setting and is never changed here; it is only named as something to check. */
    fun showProxyHint(outcome: Outcome, proxyOn: Boolean): Boolean =
        proxyOn && outcome != Outcome.FIXED && outcome != Outcome.OFFLINE_MODE_ON

    /** Rows 944–946 (and the 45 s of BotDetectionMitigator): repairs repeated back to back look automated and fix nothing more. */
    const val COOLDOWN_MS = 2 * 60_000L

    /** Milliseconds left before another run may start; 0 when it may. [lastRunAtMs] null = never ran in this process. */
    fun cooldownLeftMs(lastRunAtMs: Long?, nowMs: Long): Long {
        if (lastRunAtMs == null) return 0L
        val since = nowMs - lastRunAtMs
        return if (since in 0 until COOLDOWN_MS) COOLDOWN_MS - since else 0L
    }

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

    /**
     * The song the test asks for: the last one that failed, else the loaded one, else [fallback]. A local or cloud file has
     * no online link to test, so only an id with the shape of an online one is taken.
     */
    fun testSongId(lastFailed: String?, loaded: String?, fallback: String): String =
        listOf(lastFailed, loaded).firstOrNull { it != null && VIDEO_ID.matches(it) } ?: fallback
}

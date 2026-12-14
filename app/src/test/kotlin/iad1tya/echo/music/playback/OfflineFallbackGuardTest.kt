package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-11-22: «que Aura detecte que no hay internet por cualquier motivo y pase el reproductor y su cola a
 * modo sin conexión, para que la siguiente canción nunca se quede cargando». Source-text checks on purpose: the
 * routing needs a real player, a real loader thread and a real loss of network, none of which runs in a JVM test.
 */
class OfflineFallbackGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }
    private val resolver by lazy { main("playback/StreamResolution.kt") }

    private val onPlayerError by lazy {
        val start = service.indexOf("override fun onPlayerError(error: PlaybackException) {\n        super.onPlayerError(error)")
        assertTrue("onPlayerError not found", start >= 0)
        val end = service.indexOf("\n    }\n", start)
        service.substring(start, end)
    }

    /** Both refusals of the resolver carry the marker cause, so onPlayerError can recognise them through media3's wrapping. */
    @Test
    fun `every offline refusal of the resolver carries its own marker`() {
        assertFalse(
            "a refusal without the marker is classified as a generic I/O error again",
            resolver.contains("getString(R.string.error_offline_not_downloaded),\n                    null,"),
        )
        assertFalse(resolver.contains("getString(R.string.error_offline_not_downloaded),\n                null,"))
        assertTrue(resolver.contains("OfflineRejectionException(directRejection)"))
        assertTrue(resolver.contains("OfflineRejectionException(offlineRejection)"))
    }

    private val rejectionHandler by lazy {
        service.substring(
            service.indexOf("private fun handleOfflineRejection(kind: OfflineRejectionException.Kind, mediaId: String?, error: PlaybackException) {"),
        ).substringBefore("\n    }\n")
    }

    /**
     * An offline refusal is routed BEFORE the retry limit and BEFORE the generic I/O fallthrough (whose handler purges the
     * song's bytes), and its handler never purges, never counts a retry of the song.
     */
    @Test
    fun `an offline refusal goes to the offline skip and never reaches the purge`() {
        val branchStart = onPlayerError.indexOf("handleOfflineRejection(offlineRejection, mediaId, error)")
        val retryLimit = onPlayerError.indexOf("if (mediaId != null && hasExceededRetryLimit(mediaId)) {")
        val generic = onPlayerError.indexOf("handleGenericIOError(mediaId)")
        assertTrue(branchStart > 0)
        assertTrue("before the retry limit", branchStart < retryLimit)
        assertTrue("the offline branch must come before the generic I/O handler", branchStart < generic)
        assertTrue(rejectionHandler.contains("continueWithOfflineQueue(stopIfNothing = kind == OfflineRejectionException.Kind.MANUAL)"))
        assertFalse(rejectionHandler.contains("performAggressiveCacheClear"))
        assertFalse(rejectionHandler.contains("incrementRetryCount"))
        assertFalse(rejectionHandler.contains("handleGenericIOError"))

        val helper = service.substring(service.indexOf("private fun continueWithOfflineQueue(stopIfNothing: Boolean) {"))
            .substringBefore("\n    }\n")
        assertTrue(helper.contains("findNextOfflinePlayableIndex()"))
        assertTrue(helper.contains("skipToOfflinePlayableSong(offlineTargetIndex)"))
        // Row 717 (owner): the manual switch goes on with the offline library and stops only when there is none.
        assertTrue(helper.contains("if (!stopIfNothing) waitOnNetworkError() else if (!extendOfflineQueue(resume = true, force = true)) stopOnError()"))
        assertFalse(helper.contains("performAggressiveCacheClear"))
    }

    // ---- the player's offline session ------------------------------------------------------------------

    @Test
    fun `the resolver refuses at once while the session is on and ends it on a fresh resolve`() {
        assertTrue(resolver.contains("-> OfflineRejectionException.Kind.SESSION"))
        assertTrue(resolver.contains("PlaybackOfflineSession.shouldRejectResolve("))
        val success = resolver.indexOf("StreamHealth.freshResolveCompleted(")
        assertTrue(success > 0)
        assertTrue(resolver.indexOf("noteNetworkResolveSucceeded()", success) in success until success + 300)
    }

    /** Order: only a real CONNECTIVITY failure feeds the session, before the bounded retry. */
    @Test
    fun `connectivity failures with evidence continue with the offline queue`() {
        val networkSession = onPlayerError.indexOf("PlaybackErrorClassifier.isConnectivityFailure(error) && noteOfflineConnectivityFailure(mediaId) -> {")
        val boundedRetry = onPlayerError.indexOf("PlaybackErrorClassifier.isNetworkRelatedError(error) -> {")
        val offline = onPlayerError.indexOf("!isNetworkConnected.value -> {")
        assertTrue(networkSession in 1 until offline)
        assertTrue(offline < boundedRetry)
        assertTrue(onPlayerError.substring(networkSession, offline).contains("continueWithOfflineQueue(stopIfNothing = false)"))
    }

    /**
     * C5: a YouTube-side "no stream" (resolver timeout, cipher, 429) is the unavailable-song verdict as before, never
     * evidence. Review 2026-11-23 (3): a "no stream" whose every client failed for lack of internet is NOT that verdict —
     * the branch steps aside and it takes the connectivity branches.
     */
    @Test
    fun `a no-stream failure never feeds the offline session`() {
        val verdict = "PlaybackErrorClassifier.isNoStreamError(error) && isNetworkConnected.value &&"
        val verdictAt = onPlayerError.indexOf(verdict)
        assertTrue(verdictAt > 0)
        val noStream = onPlayerError.substring(verdictAt).substringBefore("PlaybackErrorClassifier.isAudioRendererError(error) -> {")
        assertTrue(noStream.substringBefore("-> {").contains("!PlaybackErrorClassifier.isConnectivityFailure(error)"))
        assertFalse(noStream.contains("noteOffline"))
        assertFalse(onPlayerError.contains("offline_no_stream"))
        assertFalse("evidence is connectivity only", service.contains("validationLost"))
    }

    /**
     * C2: media3 resolves the next item minutes ahead, so a refusal can surface after its reason stopped holding. The
     * handler re-checks it LIVE and loads the item again (once) instead of skipping; "no network" is only noted when the
     * live check confirms it.
     */
    @Test
    fun `a stale refusal is re-checked live and retried instead of skipped`() {
        assertTrue(rejectionHandler.contains("OfflineRejectionException.Kind.MANUAL -> dataStore.get(OfflineModeKey, false)"))
        assertTrue(rejectionHandler.contains("OfflineRejectionException.Kind.NO_NETWORK -> !systemHasNetwork"))
        assertTrue(rejectionHandler.contains("OfflineRejectionException.Kind.SESSION -> PlaybackOfflineSession.shouldRejectResolve("))
        val stale = rejectionHandler.indexOf("if (!stillHolds && mediaId != null && staleRejectionRetryId != mediaId) {")
        val prepare = rejectionHandler.indexOf("player.prepare()", stale)
        val noted = rejectionHandler.indexOf("if (kind == OfflineRejectionException.Kind.NO_NETWORK) noteOfflineNoNetwork()")
        assertTrue(stale > 0 && prepare > stale)
        assertTrue("the session is only noted after the live check failed to clear it", noted > prepare)
        assertFalse("never resumes a pause", rejectionHandler.contains("player.play()"))
        assertTrue(service.contains("staleRejectionRetryId = null\n            maybeEndOfflineSessionOnReady()"))
    }

    @Test
    fun `entering and leaving are event-driven and say so once`() {
        assertTrue(service.contains("if (!isConnected && !hasLiveInternetConnection()) noteOfflineNoNetwork()"))
        assertTrue(service.contains("Timber.tag(TAG).i(\"OFFLINE_SESSION enter reason=%s\", reason.log)"))
        assertTrue(service.contains("Timber.tag(TAG).i(\"OFFLINE_SESSION exit reason=%s\", how)"))
        assertTrue(service.contains("R.string.offline_session_started") && service.contains("R.string.offline_session_ended"))
        // Leaving re-prepares a waiting queue with the reconnection semantics: only a NETWORK pause is resumed.
        assertTrue(service.contains("if (how != \"resolved\" && waitingForNetworkConnection.value) triggerRetry()"))
        for (values in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$values/strings.xml").readText()
            assertTrue("$values", strings.contains("name=\"offline_session_started\"") && strings.contains("name=\"offline_session_ended\""))
        }
    }

    /** C4: every way back ends the session — no waiting for a false→true edge, no fresh-resolve-only exit. */
    @Test
    fun `every sign of a working network ends the session`() {
        assertTrue(service.contains("if (validated && PlaybackOfflineSession.onNetworkChanged()) onOfflineSessionExited(\"validated\")"))
        // (b) The counters' current value at collection is not an event: a cold start with no network keeps its session.
        assertTrue(service.contains("NetworkState.capsEpoch.drop(1).collect {"))
        assertTrue(service.contains("NetworkState.epoch.drop(1).collect {"))
        assertTrue(service.contains("if (PlaybackOfflineSession.onNetworkChanged()) onOfflineSessionExited(\"network_back\")"))
        val state = main("utils/NetworkState.kt")
        assertTrue("capsEpoch is bumped AFTER validated is re-read", state.contains("refresh()\n                _capsEpoch.update { it + 1 }"))
        // A network item that plays — a cached URL included — proves the internet works.
        val ready = service.substring(service.indexOf("private fun maybeEndOfflineSessionOnReady() {")).substringBefore("\n    }\n")
        // (2) + (f): clears the failures with no session too; O(1) when there is nothing to clear; cache work on IO.
        assertTrue(ready.contains("if (!PlaybackOfflineSession.hasEvidence()) return"))
        assertTrue(ready.contains("withContext(Dispatchers.IO) {"))
        assertTrue(ready.contains("offlinePlayableSource(mediaId, exportedUris) != null"))
        assertTrue(ready.contains("if (playsOffline) return@launch"))
        assertTrue(ready.contains("if (PlaybackOfflineSession.onNetworkWorked()) onOfflineSessionExited(\"network_item_ready\")"))
        // Hard cap: ONE timer, armed with the evidence, never a loop.
        val cap = service.substring(service.indexOf("private fun armOfflineSessionExpiry() {")).substringBefore("\n    }\n")
        assertTrue(cap.contains("offlineSessionExpiryJob?.cancel()"))
        assertTrue(cap.contains("if (PlaybackOfflineSession.expireIfDue(hasLiveInternetConnection())) onOfflineSessionExited(\"expired\")"))
        assertFalse(cap.contains("while"))
        assertTrue(service.substring(service.indexOf("private fun noteOfflineConnectivityFailure(mediaId: String?): Boolean {")).substringBefore("\n    }\n").contains("armOfflineSessionExpiry()"))
    }

    /** C6 + «Reintentar en línea»: the switch turned off and the user end it at once. */
    @Test
    fun `the switch and the user end the session`() {
        assertTrue(service.contains("if (!auto && PlaybackOfflineSession.forceExit()) onOfflineSessionExited(\"auto_off\")"))
        assertTrue(service.contains("else if (!auto) leaveParkedOfflineQueue(\"auto_off\")"))
        assertTrue(service.contains("PlaybackOfflineSession.userRetries.collect { onOfflineSessionExited(\"user_retry\") }"))
        val home = main("ui/screens/OfflineHome.kt")
        assertTrue(home.contains("if (automatic && playbackOffline && online) {"))
        assertTrue(home.contains("PlaybackOfflineSession.requestRetryOnline()"))
        assertTrue(home.contains("R.string.offline_retry_online"))
        // Row 1109: the new design's phone runs the «C · Dial» status group, not the card: its copy of the three cases is pinned
        // too (fresh review), so a later edit cannot drop the session's end there while the card's test stays green.
        val dial = home.substringAfter("private fun OfflineDialStatusGroup(").substringBefore("Column(Modifier.fillMaxWidth())")
        assertTrue(dial.contains("!automatic && showDisable -> OfflineStatusAction(goOnline) { ActionLog.tap(ActionId.OFFHOME_GO_ONLINE); onDisable() }"))
        assertTrue(dial.contains("automatic && playbackOffline && online -> OfflineStatusAction(retry) {"))
        assertTrue(dial.contains("if (iad1tya.echo.music.utils.NetworkState.retryInternet()) {\n                iad1tya.echo.music.playback.PlaybackOfflineSession.requestRetryOnline()"))
        assertTrue(dial.indexOf("automatic && playbackOffline && online") < dial.indexOf("automatic && online -> OfflineStatusAction(retry)"))
        for (values in listOf("values", "values-es")) {
            assertTrue(File(root, "app/src/main/res/$values/strings.xml").readText().contains("name=\"offline_retry_online\""))
        }
    }

    /** Row 284: the automatic mode never writes the owner's switch, and the session is memory only. */
    @Test
    fun `the session never writes the manual offline switch`() {
        val session = main("playback/PlaybackOfflineSession.kt")
        assertFalse("the session is memory only", session.contains("dataStore"))
        assertFalse(session.contains("[OfflineModeKey] ="))
        assertFalse(session.contains(".edit {"))
        assertFalse(service.contains("[OfflineModeKey] = true"))
        assertFalse(service.contains("[OfflineModeKey] = !"))
    }

    /** Ronda 9 / row 284: being online never requires VALIDATED; VALIDATED is only evidence for the session. */
    @Test
    fun `network state still reads online without requiring validation`() {
        val state = main("utils/NetworkState.kt")
        val readNow = state.substring(state.indexOf("private fun readNow("))
        assertFalse(readNow.substringBefore("\n    }\n").contains("VALIDATED"))
    }

    @Test
    fun `one stall timer per buffering episode, from both player callbacks`() {
        val state = service.substring(service.indexOf("override fun onPlaybackStateChanged(\n        @Player.State playbackState: Int,"))
        assertTrue(state.substringBefore("\n    }\n").contains("updateOfflineStallWatchdog()"))
        val pwr = service.substring(service.indexOf("override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {"))
        assertTrue(pwr.substringBefore("\n    }\n").contains("updateOfflineStallWatchdog()"))
        val watchdog = service.substring(service.indexOf("private fun updateOfflineStallWatchdog() {"))
            .substringBefore("\n    }\n")
        assertTrue(watchdog.contains("if (offlineStallJob?.isActive == true) return"))
        assertTrue(watchdog.contains("delay(PlaybackOfflineSession.STALL_TIMEOUT_MS)"))
        assertTrue(watchdog.contains("val evidence = PlaybackOfflineSession.stallHasEvidence(systemHasNetwork)"))
        assertFalse("no polling loop", watchdog.contains("while (") || watchdog.contains("while(true"))
    }

    @Test
    fun `radio, pagination and the URL preload stay off the network during the session`() {
        val radio = main("playback/RadioContinuationEngine.kt")
        assertTrue(radio.contains("if (dataStore.get(OfflineModeKey, false) || PlaybackOfflineSession.isActive || offlineQueueParkedNow()) {"))
        assertTrue(service.contains("!isRepeatTransition &&\n            !PlaybackOfflineSession.isActive &&"))
        assertTrue(service.contains("if (PlaybackOfflineSession.isActive) return@launch"))
    }

    @Test
    fun `the screens read the session through the one offline state`() {
        val ui = main("utils/AutoOfflineMode.kt")
        assertTrue(ui.contains("PlaybackOfflineSession.active.collectAsState()"))
        assertTrue(ui.contains("playbackOffline = playbackOffline"))
    }

    /** A refusal that lands while the user has paused moves on but never resumes the pause. */
    @Test
    fun `the offline skip never resumes a user pause`() {
        val skip = service.substring(service.indexOf("private fun skipToOfflinePlayableSong(index: Int) {")).substringBefore("\n    }\n")
        assertTrue(skip.contains("val resume = player.playWhenReady"))
        assertTrue(skip.contains("if (resume && castConnectionHandler?.isCasting?.value != true) {"))
    }

    /** One ERR_BR line per branch, so the shared log says which recovery ran. Ids only (rule 4). */
    @Test
    fun `every onPlayerError branch logs its ERR_BR line`() {
        val branches = listOf(
            "soft_video", "video_format_retry", "video_unresolvable", "video_to_audio", "retry_limit",
            "no_stream_video", "no_stream_skip", "renderer", "range_416", "corruption_giveup",
            "corruption", "page_reload", "expired_403", "offline_network", "offline_skip", "offline_wait",
            "network_giveup", "network_retry", "generic_io", "auto_skip", "stop",
        )
        for (branch in branches) {
            assertTrue("ERR_BR $branch", onPlayerError.contains("logErrorBranch(\"$branch\", mediaId, error)"))
        }
        assertTrue(rejectionHandler.contains("logErrorBranch(\"offline_rejection_\${kind.name.lowercase()}\", mediaId, error)"))
        assertTrue(rejectionHandler.contains("logErrorBranch(\"offline_rejection_stale_\${kind.name.lowercase()}\", mediaId, error)"))
        val helper = service.substring(service.indexOf("private fun logErrorBranch(")).substringBefore("\n    }\n")
        assertTrue(helper.contains("\"ERR_BR=%s id=%s code=%d connected=%b session=%b validated=%b\""))
        assertTrue(helper.contains("LogRedaction.forLog(mediaId)"))
        assertFalse(helper.contains("error.message"))
    }

    /** The bounded network retry keeps the bytes (a dead link says nothing about audio already on disk). */
    @Test
    fun `the network branches never purge the song bytes`() {
        val start = onPlayerError.indexOf("!isNetworkConnected.value -> {")
        val end = onPlayerError.indexOf("handleGenericIOError(mediaId)")
        assertTrue(start in 1 until end)
        assertFalse(onPlayerError.substring(start, end).contains("performAggressiveCacheClear"))
    }

    /** (3) YTPlayerUtils: every client failure is tallied per call, and only the "all clients failed" dead end reads it. */
    @Test
    fun `the resolver carries a lack of internet out of the all-clients-failed dead end`() {
        val ytp = main("utils/YTPlayerUtils.kt")
        assertTrue(ytp.contains("val clientFailures = ClientFailureTally()"))
        assertTrue("per call, never a shared object field", !ytp.contains("private val clientFailures"))
        for (client in listOf("VIDEO_CLIENT.clientName", "MAIN_CLIENT.clientName", "gateClient.clientName", "client.clientName")) {
            assertTrue(client, ytp.contains("logClientFailure($client, videoId, it); clientFailures.record(it)"))
        }
        val deadEnd = ytp.substring(ytp.indexOf("if (streamPlayerResponse == null) {")).substringBefore("\n        }\n")
        assertTrue(deadEnd.contains("val noInternet = clientFailures.allConnectivity()"))
        assertTrue(deadEnd.contains("cause = noInternet,"))
        assertTrue(ytp.contains("PlaybackErrorClassifier.isConnectivityCause(error)"))
        // A single client call that got ANY response proves the internet works: never reported as "no internet".
        assertEquals(4, Regex(Regex.escape("clientFailures.record(it) }.onSuccess { clientFailures.answered() }")).findAll(ytp).count())
        assertTrue(ytp.contains("return if (!anyAnswered && failed > 0 && connectivity.get() == failed)"))
    }

    /** (1) Never a stall skip while a resolution is in flight (a fresh resolve after a retry, the probe). */
    @Test
    fun `the stall watchdog leaves a resolution in flight alone`() {
        val watchdog = service.substring(service.indexOf("private fun updateOfflineStallWatchdog() {")).substringBefore("\n    }\n")
        val inFlight = watchdog.indexOf("if (audioStreamResolveInFlight.get() > 0) return@launch")
        assertTrue(inFlight > 0)
        assertTrue(inFlight < watchdog.indexOf("PlaybackOfflineSession.stallHasEvidence("))
    }

    /**
     * Rows 705/717 (owner, beta2: «el modo sin conexión no reemplaza la cola por la cola que está disponible sin conexión»):
     * the session REPLACES what comes after the current song and needs the network with what plays offline, tops it up at the
     * end, and gives it back only on real proof the network works.
     */
    @Test
    fun `the session switches the queue to the offline one and gives it back`() {
        val entered = service.substring(service.indexOf("private fun onOfflineSessionEntered(reason: OfflineSessionReason?) {"))
            .substringBefore("\n    }\n")
        assertTrue(entered.contains("if (startOfflineQueueSwap(notify)) return"))
        // C4: the hard cap parks the queue (no notice); every other exit gives it back, before the waiting song is retried.
        val exited = service.substring(service.indexOf("private fun onOfflineSessionExited(how: String) {")).substringBefore("\n    }\n")
        val park = exited.indexOf("if (!parkOfflineQueue()) offlineSessionNoticeShown = false")
        val finish = exited.indexOf("finishOfflineQueue(networkProven = how != \"user_retry\" && how != \"auto_off\")")
        assertTrue(park > 0 && exited.substring(0, park).contains("if (how == \"expired\") {"))
        assertTrue(finish > park && finish < exited.indexOf("triggerRetry()"))
        val finished = service.substring(service.indexOf("private fun finishOfflineQueue(networkProven: Boolean) {")).substringBefore("\n    }\n")
        assertTrue(finished.contains("if (networkProven) {"))
        assertTrue(finished.contains("if (restored) R.string.offline_queue_restored else R.string.offline_session_ended"))
        // With the manual switch on, the network songs would only be refused: the queue stays offline.
        assertTrue(finished.contains("val restored = if (dataStore.get(OfflineModeKey, false)) {"))
        // Never another device's mirror, a Listen Together room or a Cast session (rows 617, 657-664, 681-686).
        val editable = service.substring(service.indexOf("private fun offlineQueueEditable(): Boolean =")).substringBefore("\n\n")
        for (guard in listOf("!inListenRoom", "!onlyShowingMirror", "RemotePlayback.target.value == null", "isCasting?.value != true")) {
            assertTrue(guard, editable.contains(guard))
        }
        // One predicate (rows 666/690) for the kept songs and for the library.
        val memo = service.substring(service.indexOf("private suspend fun offlinePlayableMemo()")).substringBefore("\n    }\n")
        assertTrue(memo.contains("offlinePlayableSource(id, exportedUris, keysBySong) != null"))
        // Applied only to the queue that was read (P1: one more try), one read on IO, no timer, no loop (rule 7).
        val switch = service.substring(service.indexOf("private suspend fun switchQueueToOffline(")).substringBefore("\n    }\n")
        assertTrue(switch.contains("repeat(2) { attempt ->"))
        assertTrue(switch.contains("queueGeneration == generation"))
        assertTrue(switch.contains("withContext(Dispatchers.IO)"))
        assertFalse(switch.contains("delay("))
        // P3: only what needs the network leaves; P6: a seed in flight for this queue is made stale, never a loading queue.
        val apply = service.substring(service.indexOf("private fun applyOfflineSwap(")).substringBefore("\n    }\n")
        assertTrue(apply.contains("val drop = upcomingIndices.filterIndexed { i, _ -> !build.keptFlags[i] }"))
        assertTrue(apply.contains("removeMediaItemsAt(drop)"))
        assertTrue(apply.contains("initialLoadPendingGeneration != queueGeneration"))
        // P2: a queue started during the session switches too.
        val seeded = service.substring(service.indexOf("internal fun seedAfterInitialLoad(generation: Int) {")).substringBefore("\n    }\n")
        assertTrue(seeded.contains("if (PlaybackOfflineSession.isActive) startOfflineQueueSwap(notify = false)"))
        // C3: the same filters as every automatic fill.
        val fill = service.substring(service.indexOf("private suspend fun offlineLibraryFill(")).substringBefore("\n    }\n")
        for (filter in listOf("dislikeStore.snapshot()", "HideExplicitKey", "HideVideoSongsKey", "disliked.artists")) {
            assertTrue(filter, fill.contains(filter))
        }
        // C1: the heard history follows every new current song; the offline skip marks the song it leaves as not heard.
        assertTrue(service.contains("private fun rememberRecentRadioId(id: String?, dedupKey: String? = null) {\n        noteOfflineQueueTransition(id)"))
        val skip = service.substring(service.indexOf("private fun skipToOfflinePlayableSong(index: Int) {")).substringBefore("\n    }\n")
        val mark = skip.indexOf("offlineSkipTargetId = runCatching { player.getMediaItemAt(index).mediaId }.getOrNull()")
        assertTrue(mark > 0 && mark < skip.indexOf("player.seekTo(index, C.TIME_UNSET)"))
        // C5: the top-up counts the songs ahead not heard yet, and runs on each new song while the queue is offline.
        val transition = service.substring(service.indexOf("private fun noteOfflineQueueTransition(newId: String?) {")).substringBefore("\n    }\n")
        assertTrue(transition.contains("if (offlineQueueModeNow()) extendOfflineQueue(resume = false)"))
        val extend = service.substring(service.indexOf("internal fun extendOfflineQueue(resume: Boolean, force: Boolean = false): Boolean {"))
            .substringBefore("\n    }\n")
        assertTrue(extend.contains("!(shuffle && id in shufflePlayedIds)"))
        assertTrue(extend.contains("if (!force && unheardAhead > 1) return false"))
        assertTrue(extend.contains("lastResort = true"))
        assertTrue("never resumes a user pause", extend.contains("player.playWhenReady && player.hasNextMediaItem()"))
        assertFalse(extend.contains("delay("))
        // The end of the queue: more offline songs from the engine that stays off the network (manual switch included).
        val radio = main("playback/RadioContinuationEngine.kt")
        val gate = radio.substringAfter("if (dataStore.get(OfflineModeKey, false) || PlaybackOfflineSession.isActive || offlineQueueParkedNow()) {")
            .substringBefore("return\n")
        assertTrue(gate.contains("extendOfflineQueue(resume = resumeAfterSeed || advanceIntoRadioRequested)"))
        // C4: the probe is a background resolve — never played, so a failure cuts nothing — and real proof leaves the parked
        // queue even with no session to end.
        val probe = service.substring(service.indexOf("private fun probeNetworkForParkedQueue(swap: OfflineQueueSwap) {")).substringBefore("\n    }\n")
        assertTrue(probe.contains("YTPlayerUtils.playerResponseForPlayback("))
        assertTrue(probe.contains("noteOfflineConnectivityFailure(probeId)"))
        assertFalse(probe.contains("seekTo") || probe.contains("addMediaItem") || probe.contains("prepare()"))
        for (proof in listOf(
            "else if (validated) leaveParkedOfflineQueue(\"validated\")",
            "else leaveParkedOfflineQueue(\"network_back\")",
            "else if (offlineQueueParked) scope.launch { leaveParkedOfflineQueue(\"resolved\") }",
            "else leaveParkedOfflineQueue(\"network_item_ready\")",
        )) {
            assertTrue(proof, service.contains(proof))
        }
        for (values in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$values/strings.xml").readText()
            assertTrue(values, strings.contains("name=\"offline_queue_switched\"") && strings.contains("name=\"offline_queue_restored\""))
        }
    }

    /**
     * Rows 950-951 (2.0.70-beta1, items 24-25): Wi-Fi or data connected without internet. The player asks a second opinion of
     * ONE other network song after a lone failure (never one from another network); the screens ask the internet themselves
     * (two failures 2.5 s apart, only on a network Android has not validated, never on a VPN, never with the automatic mode
     * off or the manual switch on, asked by events only); a seek inside the loaded song is no proof of internet.
     */
    @Test
    fun `rows 950-951 - connected without internet, the player and the screens find out`() {
        val second = service.substring(service.indexOf("private fun askOfflineSecondOpinion(failedId: String?) {")).substringBefore("\n    }\n")
        assertTrue(second.contains("if (!PlaybackOfflineSession.shouldAskSecondOpinion(hasLiveInternetConnection())) return"))
        assertTrue(second.contains("NetworkState.epoch.value == askedEpoch"))
        assertTrue(second.contains("noteOfflineConnectivityFailure(probeId)"))
        assertTrue(service.contains("if (hasLiveInternetConnection()) noteOfflineConnectivityFailure(PlaybackOfflineSession.SCREEN_ITEM_ID)"))
        val ready = service.substring(service.indexOf("private fun maybeEndOfflineSessionOnReady() {")).substringBefore("\n    }\n")
        assertTrue("836cac7", ready.contains("if (afterSeek) return"))

        val state = main("utils/NetworkState.kt")
        val check = state.substring(state.indexOf("fun checkInternet() {")).substringBefore("\n    }\n")
        assertTrue(check.contains("if (PrefsBridge.peek(AutoOfflineModeKey) == false || PrefsBridge.peek(OfflineModeKey) == true) return"))
        assertTrue(check.contains("if (!unvalidatedOffVpn()) return"))
        assertTrue(check.contains("repeat(2) { attempt ->"))
        assertTrue(check.contains("delay(AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS)"))
        assertTrue("a timeout proves nothing", check.contains("if (failure !is IOException && failure !is CancellationException) {"))
        assertFalse("never a timer", check.contains("while"))
        val offVpn = state.substring(state.indexOf("private fun unvalidatedOffVpn(): Boolean {")).substringBefore("\n    }\n")
        assertTrue(offVpn.contains("!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)"))
        assertTrue(state.contains("if (AppForeground.visible.value) checkInternet()"))
        assertTrue(main("MainActivity.kt").contains("NetworkState.refresh()\n        // On any tab: a network that arrived without validation while the app was off screen (or before it started) is asked.\n        iad1tya.echo.music.utils.NetworkState.checkInternet()"))
        // The screens read the verdict only on its own network and only while Android has not validated it.
        // Row 1236 seventh review: one formula, shared with the list cover's retry (never copied).
        assertTrue(
            main("utils/AutoOfflineMode.kt").contains(
                "val reachable = AutoOfflinePolicy.reachable(online = online, lackedInternetEpoch = lackedInternetEpoch, epoch = epoch, validated = validated)",
            ),
        )
        assertTrue(main("utils/AutoOfflinePolicy.kt").contains("online && !(lackedInternetEpoch == epoch && !validated)"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("(!isInternetAvailable(context) || (feedLackedInternetEpoch == networkEpoch && !networkValidated))"))
        val home = main("ui/screens/OfflineHome.kt")
        assertTrue(home.contains("} else if (automatic && online) {"))
        assertTrue(home.contains("iad1tya.echo.music.utils.NetworkState.retryInternet()"))
    }

    /**
     * Row 952 (owner 2026-12-06: «el modo sin conexión no se activa automáticamente … y al volver a la conexión no se activa el
     * modo online; quiero eso automáticamente»). One verdict for the player and the screens, in both directions: the player
     * follows the screens' «no internet» and their answer; a stale VALIDATED is reported to Android (rate-limited, never on a
     * VPN); a captive portal is no internet without a request; the session dies with the service; «Continuar sin conexión»
     * with the automatic mode on marks this outage only; and the shared log says what happened, states and counters only.
     */
    @Test
    fun `row 952 - the player and the screens share one verdict, both ways`() {
        val marker = "// The player follows the screens' own verdict"
        assertTrue(service.contains(marker))
        val follow = service.substringAfter(marker).substringBefore("// ...and its answer")
        for (input in listOf("NetworkState.lackedInternetEpoch,", "NetworkState.epoch,", "NetworkState.validated,")) {
            assertTrue(input, follow.contains(input))
        }
        assertTrue(follow.contains("(it[iad1tya.echo.music.constants.AutoOfflineModeKey] ?: true) && !(it[OfflineModeKey] ?: false)"))
        assertTrue(follow.contains("{ lacked, epoch, validated, allowed -> allowed && lacked == epoch && !validated }"))
        assertTrue(follow.contains(".collect { lacking -> if (lacking) noteOfflineInternetCheckFailed() }"))
        assertFalse("rule 7: nothing ticks", follow.contains("delay(") || follow.contains("while"))
        val note = service.substring(service.indexOf("private fun noteOfflineInternetCheckFailed() {")).substringBefore("\n    }\n")
        assertTrue(note.contains("PlaybackOfflineSession.onInternetCheckFailed("))
        assertTrue(note.contains("armOfflineSessionExpiry()"))
        assertTrue(
            service.contains(
                "NetworkState.internetAnswered.collect {\n" +
                    "                if (PlaybackOfflineSession.onNetworkWorked()) onOfflineSessionExited(\"internet_answered\")\n" +
                    "                else leaveParkedOfflineQueue(\"internet_answered\")",
            ),
        )
        val failure = service.substring(service.indexOf("private fun noteOfflineConnectivityFailure(mediaId: String?): Boolean {"))
            .substringBefore("\n    }\n")
        assertTrue(failure.contains("NetworkState.reportNoInternet()"))
        val probe = service.substring(service.indexOf("private fun probeNetworkForParkedQueue(swap: OfflineQueueSwap) {")).substringBefore("\n    }\n")
        assertTrue("the probe that works brings the screens back too", probe.contains("NetworkState.noteLackedInternet(null)"))
        val destroy = service.substringAfter("override fun onDestroy() {").substringBefore("mediaSession.release()")
        assertTrue(destroy.contains("PlaybackOfflineSession.forceExit()"))

        val state = main("utils/NetworkState.kt")
        val check = state.substring(state.indexOf("fun checkInternet() {")).substringBefore("\n    }\n")
        assertTrue(check.contains("_internetAnswered.tryEmit(asked)"))
        assertTrue(check.indexOf("_internetAnswered.tryEmit(asked)") > check.indexOf("if (failure !is IOException && failure !is CancellationException) {"))
        // Android's own verdict on a captive portal comes before any request.
        val portal = check.indexOf("if (captivePortalOffVpn()) {")
        assertTrue(portal > 0 && portal < check.indexOf("YouTube.visitorData()"))
        assertTrue(state.contains("caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)"))
        assertTrue(state.contains("if (lost || portalFound) checkInternet()"))
        // «Reintentar en línea» on a captive portal: the mark comes back in the same frame, so the player's collector never sees
        // it go; the session is only ended when the question is really open again (one verdict for both layers).
        val retry = state.substring(state.indexOf("fun retryInternet(): Boolean {")).substringBefore("\n    }\n")
        assertTrue(retry.contains("_lackedInternetEpoch.value = null\n        checkInternet()\n        return _lackedInternetEpoch.value == null"))
        assertTrue(
            main("ui/screens/OfflineHome.kt").contains(
                "if (iad1tya.echo.music.utils.NetworkState.retryInternet()) {\n" +
                    "                        iad1tya.echo.music.playback.PlaybackOfflineSession.requestRetryOnline()\n" +
                    "                    }",
            ),
        )
        val report = state.substring(state.indexOf("fun reportNoInternet() {")).substringBefore("\n    }\n")
        assertTrue(report.contains("if (PrefsBridge.peek(AutoOfflineModeKey) == false || PrefsBridge.peek(OfflineModeKey) == true) return"))
        assertTrue(report.contains("caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return"))
        assertTrue(report.contains("epoch == revalidationAskedEpoch && now - revalidationAskedAtMs < PlaybackOfflineSession.PROBE_AFTER_MS"))
        assertTrue(report.contains("cm.reportNetworkConnectivity(network, false)"))
        assertFalse("rule 7: one report per failure, never a loop", report.contains("delay(") || report.contains("while"))
        assertTrue(main("viewmodels/HomeViewModel.kt").contains("if (noInternet) iad1tya.echo.music.utils.NetworkState.reportNoInternet()"))
        // F7: states and counters only in the shared log (rule 4).
        assertTrue(state.contains("\"online=\$online validated=\$validated epoch=\$epoch no_internet=\${lacked == epoch}\""))
        assertTrue(state.contains("Timber.tag(TAG).i(\"NET_STATE %s\", it)"))
        assertTrue(check.contains("Timber.tag(TAG).i(\"NET_CHECK epoch=%d result=%s\", asked, result)"))
        assertFalse(state.contains("failure.message") || state.contains("\$failure"))

        // «Continuar sin conexión»: with the automatic mode on, this outage only; the manual switch only with it off (row 284).
        val aura = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(aura.contains("val autoOffline by rememberPreference(iad1tya.echo.music.constants.AutoOfflineModeKey, true)"))
        assertTrue(
            aura.contains(
                "if (autoOffline) iad1tya.echo.music.utils.NetworkState.noteLackedInternet(networkEpoch)\n" +
                    "                                else offlineModePref = true",
            ),
        )
        assertFalse("never the manual switch unconditionally", aura.contains("onClick = { offlineModePref = true },"))
        assertTrue(aura.contains("contentDescription = stringResource(R.string.home_offline_continue),"))
    }

    /**
     * Row 953 (owner 2026-12-06: «la cola se reemplace por lo que está disponible sin conexión, pero que cuando venga el internet
     * vuelva a la anterior como estaba»). The way back keeps the shuffle order it had, survives a process or service death
     * (saved next to the queue, taken back parked), keeps the user's own edits (matched by song id, never a new queue), and with
     * the manual switch on waits parked for it to go off. Rows 705/717 limits (a) and (b).
     */
    @Test
    fun `row 953 - the queue comes back as it was`() {
        fun body(signature: String): String {
            val at = service.indexOf(signature)
            assertTrue("$signature not found", at >= 0)
            return service.substring(at).substringBefore("\n    }\n")
        }
        // Edits: matched by song id; only another generation (a new queue), a mirror, a room or Cast is left alone.
        assertFalse("the strict check that dropped the originals on any edit is gone", service.contains("offlineQueueSwapIntact"))
        val reconcile = body("private fun reconcileOfflineQueueSwap(swap: OfflineQueueSwap): Boolean {")
        assertTrue(reconcile.contains("if (swap.generation != queueGeneration || !offlineQueueEditable()) return false"))
        assertTrue(reconcile.contains("OfflineQueuePlan.reconcile(swap.entries, live)"))
        assertTrue(reconcile.contains("swap.removed.addAll(matched.removed)"))
        for (site in listOf(
            "private fun restoreQueueAfterOffline(): Boolean {",
            "private fun parkOfflineQueue(probe: Boolean = true): Boolean {",
            "private fun startOfflineQueueSwap(notify: Boolean): Boolean {",
        )) {
            assertTrue(site, body(site).contains("reconcileOfflineQueueSwap("))
        }
        assertTrue(service.contains("val swapNow = offlineQueueSwap?.takeIf { reconcileOfflineQueueSwap(it) }"))
        // Shuffle: the order it had, never a new draw, and not re-drawn at the next boundary.
        val restore = body("private fun restoreQueueAfterOffline(): Boolean {")
        assertTrue(restore.contains("heard = if (swap.removed.isEmpty()) swap.heard else swap.heard + swap.removed,"))
        assertTrue(restore.contains("playOrder = if (shuffle) fullPlayOrder() else null,"))
        assertTrue(restore.contains("if (order != null && order.size == player.mediaItemCount) setShuffleOrderAsItWas(order)"))
        val asItWas = body("private fun setShuffleOrderAsItWas(order: IntArray) {")
        assertTrue(asItWas.contains("applyingShuffleOrder = true"))
        assertTrue(asItWas.contains("shuffleOrderStale = false"))
        // Manual switch on when the network returns: kept parked, never probed, back when it goes off.
        val finished = body("private fun finishOfflineQueue(networkProven: Boolean) {")
        assertTrue(finished.contains("val restored = if (dataStore.get(OfflineModeKey, false)) {\n            parkOfflineQueue(probe = false)"))
        assertTrue(body("private fun leaveParkedOfflineQueue(how: String) {")
            .contains("if (offlineQueueSwap?.parked != true || dataStore.get(OfflineModeKey, false)) return"))
        assertTrue(body("private fun probeNetworkForParkedQueue(swap: OfflineQueueSwap) {").contains("if (dataStore.get(OfflineModeKey, false)) return"))
        assertTrue(service.contains(".drop(1)\n                .collect { manual -> if (!manual) onManualOfflineSwitchedOff() }"))
        val manualOff = body("private fun onManualOfflineSwitchedOff() {")
        assertTrue(manualOff.contains("NetworkState.validated.value -> leaveParkedOfflineQueue(\"manual_off\")"))
        assertTrue(manualOff.contains("hasLiveInternetConnection() -> probeNetworkForParkedQueue(swap)"))
        // Saved with the queue (the same save, so the pair belongs together), deleted with it, heard kept by the 10 s checkpoint.
        val save = body("private fun saveQueueToDisk(synchronous: Boolean = false) {")
        assertTrue(save.contains("val swapNow = if (keepSavedSwap) null else offlineQueueSwap?.takeIf { it.generation == queueGeneration }"))
        assertTrue(save.indexOf("if (!keepSavedSwap) writeOfflineSwapFiles(persistSwap, persistSwapProgress, seq)") >
            save.indexOf("writePersistedFileAtomically(PERSISTENT_QUEUE_FILE, persistQueue)"))
        assertTrue(service.contains("runCatching { savePlaybackPositionToDisk() }\n                        if (offlineSwapPersistDirty) saveOfflineSwapToDisk()"))
        assertTrue(body("private fun dropOfflineQueueSwap() {").contains("if (offlineQueueSwap != null) queueDirty = true"))
        val cleared = body("private fun clearPersistedQueueFiles() {")
        assertTrue(cleared.contains("PERSISTENT_OFFLINE_SWAP_FILE") && cleared.contains("PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE"))
        // Review of row 953 (1): a switch saved with ANOTHER queue (two saves out of order, a kill between the two writes) is
        // never taken back — it carries the fingerprint of its queue, checked against the restored one; the saves land in the
        // order they were made, and the delete happens under the lock of the writes.
        assertTrue(save.contains("OfflineQueuePlan.queueFingerprint(persistQueue.items.map { it.id })"))
        assertTrue(save.contains("if (synchronous) writeAll() else scope.launch(queueWriteDispatcher) { writeAll() }"))
        assertTrue(service.contains("private val queueWriteDispatcher = Dispatchers.IO.limitedParallelism(1)"))
        val writeFiles = body("private fun writeOfflineSwapFiles(swap: PersistOfflineSwap?, progress: PersistOfflineSwapProgress?, seq: Long) {")
        assertTrue(writeFiles.indexOf("writeQueueSaveFile(seq) {") in 0 until writeFiles.indexOf("PERSISTENT_OFFLINE_SWAP_FILE).takeIf { it.exists() }?.delete()"))
        // Review of row 953 (4): the final synchronous save (onDestroy, shutdown) is not on queueWriteDispatcher — an older save
        // still queued or running there (queue, originals, progress or delete) never lands after it: every write carries the
        // number of its save, checked under the lock of the writes.
        val ordered = body("private fun writeQueueSaveFile(seq: Long, write: () -> Unit) {")
        assertTrue(ordered.indexOf("synchronized(persistFileWriteLock) {") in 0 until ordered.indexOf("if (seq < queueSaveWrittenSeq) return"))
        assertTrue(ordered.indexOf("queueSaveWrittenSeq = seq") in 0 until ordered.indexOf("write()"))
        assertTrue(save.indexOf("val seq = ++queueSaveSeq") in 0 until save.indexOf("val writeAll: () -> Unit = {"))
        for (file in listOf("PERSISTENT_QUEUE_FILE, persistQueue", "PERSISTENT_AUTOMIX_FILE, persistAutomix", "PERSISTENT_PLAYER_STATE_FILE, persistPlayerState")) {
            assertTrue(file, save.contains("writeQueueSaveFile(seq) { writePersistedFileAtomically($file) }"))
        }
        assertFalse("no unordered write left in the queue save", save.contains("\n                    writePersistedFileAtomically("))
        assertTrue(writeFiles.indexOf("writeQueueSaveFile(seq) {") in 0 until writeFiles.indexOf("writePersistedFileAtomically(PERSISTENT_OFFLINE_SWAP_FILE, swap)"))
        // Review of row 953 (5): the originals count as saved only once written — a failed write is written again by the next
        // queue save (never assumed on disk while only the progress file follows).
        assertTrue(writeFiles.contains("if (swap != null) offlineSwapWriteFailed.set(true)"))
        assertTrue(save.contains("val retrySwapWrite = swapNow != null && offlineSwapWriteFailed.getAndSet(false)"))
        // ...and the 10 s checkpoint takes that full save while one failed (offline the queue may not change for long).
        val retryAt = service.indexOf("} else if (offlineQueueSwap != null && offlineSwapWriteFailed.get()) {\n")
        assertTrue("the checkpoint retries a failed originals write", retryAt >= 0)
        assertTrue(service.indexOf("saveQueueToDisk()", retryAt) in retryAt until service.indexOf("runCatching { savePlaybackPositionToDisk() }", retryAt))
        // Review of row 953 (2): no megabytes per song — the originals are written again only when the switch or its queue
        // changed (or in the last, synchronous save); the 10 s checkpoint writes only the small progress file.
        assertTrue(save.contains("?.takeIf { synchronous || retrySwapWrite || it !== savedOfflineSwap || queueFingerprint != savedOfflineSwapFingerprint }"))
        val checkpoint = body("private fun saveOfflineSwapToDisk() {")
        assertFalse("never the originals per song", checkpoint.contains("offlineSwapSnapshot("))
        assertTrue(checkpoint.contains("val seq = ++queueSaveSeq\n        scope.launch(queueWriteDispatcher) { writeOfflineSwapFiles(null, progress, seq) }"))
        // Read on IO at the restore, taken back parked once the queue landed and the saved index applied; nothing else
        // switches or tops up that queue meanwhile.
        assertTrue(service.contains("read.complete(runCatching { readSavedOfflineSwap(OfflineQueuePlan.queueFingerprint(queue.items.map { it.id })) }.getOrNull())"))
        val readSwap = body("private fun readSavedOfflineSwap(queueFingerprint: Long): SavedOfflineSwap? {")
        assertTrue(readSwap.indexOf("if (saved.queueFingerprint != queueFingerprint) {") in 0 until readSwap.indexOf("val entries = requireNotNull("))
        assertTrue(readSwap.contains("?.takeIf { it.queueFingerprint == saved.queueFingerprint }"))
        val seeded = body("internal fun seedAfterInitialLoad(generation: Int) {")
        assertTrue(seeded.indexOf("adoptSavedOfflineSwap(generation)") in 1 until seeded.indexOf("startOfflineQueueSwap(notify = false)"))
        val adopt = body("private fun adoptSavedOfflineSwap(generation: Int) {")
        assertTrue(adopt.contains("playerStateRestoreDone.first { it }"))
        assertTrue(adopt.contains("val waits = PlaybackOfflineSession.isActive || dataStore.get(OfflineModeKey, false)"))
        assertTrue(adopt.contains("if (parkOfflineQueue(probe = !waits && !validated && hasLiveInternetConnection()) && !waits && validated) {"))
        assertTrue(adopt.contains("leaveParkedOfflineQueue(\"restart\")"))
        // Review of row 953 (3): never assumed on disk at the take-back — the restore's own filters (hidden explicit/videos,
        // Enhanced shuffle duplicates, unavailable songs) may have saved another queue meanwhile, a damaged automix file clears
        // the files: the pair is written again once the switch is back, or a second restart would drop it.
        assertFalse(adopt.contains("savedOfflineSwap = "))
        assertTrue(adopt.indexOf("if (offlineQueueSwap === swap && persistentQueueHint) {\n                    queueDirty = false\n                    saveQueueToDisk()") >
            adopt.indexOf("leaveParkedOfflineQueue(\"restart\")"))
        assertFalse("rule 7: no timer, no loop", adopt.contains("delay(") || adopt.contains("while"))
        assertTrue(body("private fun startOfflineQueueSwap(notify: Boolean): Boolean {").contains("offlineSwapAdoptionPending()) return false"))
        assertTrue(body("internal fun extendOfflineQueue(resume: Boolean, force: Boolean = false): Boolean {").contains("offlineSwapAdoptionPending()) return false"))
        assertTrue("a damaged file restores nothing", readSwap.contains("requireNotNull(OfflineQueuePlan.decodeEntries(saved.entryIds, saved.entryRoles))"))
        // R8 (rows 345/444): the classes keep their names and their own serialVersionUID.
        val rules = File(root, "app/proguard-rules.pro").readText()
        assertTrue(rules.contains("-keep class iad1tya.echo.music.models.PersistOfflineSwap { *; }"))
        assertTrue(rules.contains("-keep class iad1tya.echo.music.models.PersistOfflineSwapProgress { *; }"))
        assertEquals(2, Regex("private const val serialVersionUID: Long = 1L").findAll(main("models/PersistOfflineSwap.kt")).count())
        // HALLAZGO-016: like the queue it belongs to, the saved switch stays on the device (no cloud backup, no transfer).
        for (file in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = File(root, "app/src/main/res/xml/$file").readText()
            for (saved in listOf("persistent_offline_swap.data", "persistent_offline_swap_progress.data")) {
                assertEquals("$file excludes $saved", Regex("path=\"persistent_queue.data\"").findAll(xml).count(), Regex("path=\"$saved\"").findAll(xml).count())
            }
        }
    }

    /** (d) + (e) */
    @Test
    fun `a new item gets its own stale retry and an unblocked network is a network change`() {
        val transition = service.substring(service.indexOf("override fun onMediaItemTransition(")).substringBefore("\n    }\n")
        assertTrue(transition.contains("if (trackChanged) staleRejectionRetryId = null"))
        val state = main("utils/NetworkState.kt")
        assertTrue(state.contains("override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {"))
        assertTrue(state.contains("if (!blocked) _epoch.update { it + 1 }"))
    }
}

package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 983 (owner 2026-12-06, T21): «Modo TV (y todos los aparatos): cuando pongo otra canción cuesta que
 * empiece; optimizar esa parte». Only WHEN the start-up work happens changed; which client, format and URL win did not.
 * Each test pins one of the six parts so a later edit cannot quietly put the wait back.
 */
class StartLatencyGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun read(path: String): String {
        val f = File(repoRoot, path)
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    private fun utils() = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
    private fun service() = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
    private fun coordinator() = read("app/src/main/kotlin/com/music/echo/playback/VideoModeCoordinator.kt")

    private fun body(src: String, start: String): String {
        assertTrue("missing: $start", src.contains(start))
        return src.substringAfter(start).substringBefore("\n    }\n")
    }

    @Test
    fun `part 1 - the extraction starts with player and only its first consumer takes it`() {
        val src = utils()
        val playback = body(src, "suspend fun playerResponseForPlayback(")
        // Row 1453: not started for an id whose extractor links are being refused (NewPipeRefusals.skip) — nobody would take it.
        val start = playback.indexOf("timing.earlyNewPipe = if (NewPipeRefusals.refusedTwice(videoId)) null else startEarlyNewPipe(videoId)")
        assertTrue("started before the visitor wait and /player", start in 0 until playback.indexOf("awaitVisitorDataBriefly()"))
        assertTrue("dropped when the resolve ends", playback.substringAfter("} finally {").contains("timing.earlyNewPipe?.drop()"))

        val early = src.substringAfter("class EarlyNewPipe internal constructor(").substringBefore("\n    }\n")
        assertTrue("first consumer only", early.contains("if (!taken.compareAndSet(false, true)) return null"))
        assertTrue("a taken extraction is never dropped", early.contains("if (!taken.compareAndSet(false, true)) return\n"))
        assertTrue("an adopted one that came back empty after being unwanted is extracted afresh",
            early.contains("return if (streams.isEmpty() && extraction.sawUnwanted) null else streams"))

        // A dropped extraction still running (a preload cancelled by the skip) is adopted by the next resolve of the SAME
        // id instead of a second extraction; another id waits for it, as before.
        val starter = src.substringAfter("private fun startEarlyNewPipe(videoId: String): EarlyNewPipe? = synchronized(newPipeScope) {")
            .substringBefore("\n    }\n")
        assertTrue(starter.contains("dropped == null || !dropped.job.isActive -> EarlyNewPipe(EarlyExtraction(videoId))"))
        val adopt = starter.substringAfter("dropped.videoId == videoId -> {").substringBefore("}")
        assertTrue("adopted once", adopt.contains("droppedNewPipeStillRunning = null"))
        assertTrue("wanted again: breaker and fallback as a fresh one", adopt.contains("dropped.wanted = true"))
        assertTrue(starter.contains("else -> null"))

        // Every consumer that used to extract takes the early one first, then extracts afresh exactly as before.
        assertTrue(body(src, "suspend fun findUrlOrNull(").contains("val newPipeStreams = earlyNewPipe?.take() ?: extractNewPipe(videoId)"))
        assertTrue(body(src, "private suspend fun newPipeAudioRescue(").contains("timing.earlyNewPipe?.take() ?:"))
        assertEquals("one extraction call site", 1, Regex("""NewPipeExtractor\.newPipePlayer\(""").findAll(src).count())

        // Age-gated: NewPipe is skipped for those, so the early job is dropped right after /player answers — outside the
        // AGE GATE block AgeGateRecoveryGuardTest pins.
        val resolve = src.substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")
        val ageDrop = resolve.indexOf("timing?.earlyNewPipe?.drop()")
        assertTrue(ageDrop > resolve.indexOf("wasOriginallyAgeRestricted = isAgeRestrictedFromResponse"))
        assertTrue(ageDrop < resolve.indexOf("AGE GATE (owner 2026-10-19"))
        // Only the AGE_* answers, which skip NewPipe for good: a LOGIN_REQUIRED (bot check, row 945's Huawei) keeps it for
        // the fallback pass or the rescue, which would otherwise extract the same id a second time.
        assertTrue(resolve.contains("if (isAgeRestrictedFromResponse) {\n            timing?.earlyNewPipe?.drop()"))
        assertEquals("one mid-resolve drop", 1, Regex("""timing\?\.earlyNewPipe\?\.drop\(\)""").findAll(resolve).count())
        assertTrue(resolve.contains("skipNewPipe = wasOriginallyAgeRestricted || lastResort, earlyNewPipe = timing?.earlyNewPipe"))
    }

    @Test
    fun `part 1 - the 60 s memo serves the video path only and is forgotten on a failure`() {
        val src = utils()
        assertTrue(src.contains("private const val NEWPIPE_MEMO_MS = 60_000L"))
        assertTrue(src.contains("private const val NEWPIPE_MEMO_MAX = 4"))
        val extract = body(src, "private fun extractNewPipe(")
        assertTrue("successful, still-wanted results only", extract.contains("if (streams.isNotEmpty() && stillWanted())"))
        assertTrue("bounded", extract.contains("while (newPipeMemo.size > NEWPIPE_MEMO_MAX)"))
        // The audio path never reads the memo: an error re-resolve after a 403 must get a fresh URL.
        assertEquals("definition + the two video rungs + the video quality menu's heights (row 1011)", 4, Regex("""newPipeStreamsForVideo\(""").findAll(src).count())
        assertTrue(body(src, "fun availableVideoHeights(").contains("newPipeStreamsForVideo(videoId)"))
        assertTrue(body(src, "fun adaptiveVideoStreamNewPipe(").contains("val streams = newPipeStreamsForVideo(videoId)"))
        assertTrue(body(src, "fun adaptiveVideoStreamNewPipeBroadFormat(").contains("val streams = newPipeStreamsForVideo(videoId)"))
        assertFalse(body(src, "suspend fun findUrlOrNull(").contains("newPipeStreamsForVideo("))
        assertFalse(body(src, "private suspend fun newPipeAudioRescue(").contains("newPipeStreamsForVideo("))
        assertTrue("a NewPipe URL that failed validation", src.contains("if (nAlreadyDecoded) forgetNewPipeStreams(videoId)"))
        val retry = coordinator().substringAfter("MusicService.videoUrlCache.remove(mediaId)").substringBefore("newPipeMuxedVideoIds.remove(mediaId)")
        assertTrue("a failed video format", retry.contains("YTPlayerUtils.forgetNewPipeStreams(mediaId)"))
    }

    @Test
    fun `part 1 - a dropped extraction stays out of the breaker, the failure log and BraveNewPipe`() {
        val np = read("innertube/src/main/kotlin/com/music/innertube/pages/NewPipe.kt")
        val player = np.substringAfter("fun newPipePlayer(videoId: String, stillWanted: () -> Boolean = { true })")
            .substringBefore("\n    }\n")
        assertTrue(player.contains("if (stillWanted()) pipePipeBreaker.recordResult("))
        assertTrue(player.contains("if (stillWanted()) timber.log.Timber.tag(\"RESOLVE_CIPHER\").e("))
        val dropped = player.indexOf("if (!stillWanted()) return emptyList()")
        assertTrue(dropped in 0 until player.indexOf("BraveNewPipeExtractor.newPipePlayer(videoId)"))
    }

    @Test
    fun `part 2 - the track-change video prefetch waits for the first READY, by event`() {
        val src = service()
        val transition = body(src, "override fun onMediaItemTransition(")
        assertTrue(transition.contains("videoCoordinator.prefetchCurrentVideoUrlAfterReady(alreadyReady = player.playbackState == Player.STATE_READY)"))
        assertFalse("no immediate prefetch at the change", transition.contains("videoCoordinator.prefetchCurrentVideoUrl()"))
        val ready = readyBranch(src)
        assertTrue(ready.contains("videoCoordinator.onCurrentTrackReady()"))

        val coord = coordinator()
        val prefetch = coord.substringAfter("internal fun prefetchCurrentVideoUrl() {").substringBefore("service.scope.launch(Dispatchers.IO)")
        assertTrue("every trigger waits while the song starts", prefetch.contains("if (id == prefetchAwaitsReadyId) return"))
        val onReady = body(coord, "internal fun onCurrentTrackReady() {")
        assertTrue(onReady.contains("if (service.player.currentMediaItem?.mediaId == waiting) prefetchCurrentVideoUrl()"))
        for (polling in listOf("delay(", "while (", "launch")) {
            assertFalse("event-driven, no polling: $polling", onReady.contains(polling))
            assertFalse("event-driven, no polling: $polling", body(coord, "internal fun prefetchCurrentVideoUrlAfterReady(").contains(polling))
        }
    }

    @Test
    fun `part 3 - the logged-in metadata is awaited only after the URL and its validation`() {
        val resolve = utils().substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")
        assertTrue(resolve.contains("resolveScope.async(kotlinx.coroutines.Dispatchers.IO) {"))
        assertTrue("not awaited inside the parallel block", resolve.contains("            main to metadataDeferred\n"))
        assertEquals("awaited once", 1, Regex("""metadataDeferred\?\.await\(\)""").findAll(resolve).count())
        val await = resolve.indexOf("metadataDeferred?.await()")
        assertTrue("after the URL step", await > resolve.lastIndexOf("findUrlOrNull("))
        assertTrue("after the validation", await > resolve.lastIndexOf("validateStatus("))
        assertTrue(await < resolve.lastIndexOf("PlaybackData("))
    }

    @Test
    fun `part 4 - the URL check uses the player's connections with its short timeouts`() {
        val src = utils()
        val share = body(src, "fun shareStreamConnections(audioClient: OkHttpClient?) {")
        assertTrue(share.contains("audioClient?.newBuilder()"))
        assertTrue("own User-Agent, out of the fetch log", share.contains("interceptors().clear()"))
        assertTrue(share.contains("connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)"))
        assertTrue(share.contains("readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)"))
        assertTrue(share.contains("callTimeout(5, java.util.concurrent.TimeUnit.SECONDS)"))
        // Row 1491: it answers a LinkCheck (OK / REFUSED / UNKNOWN) now; still one client, the player's.
        val validate = body(src, "private fun validateStatus(url: String, userAgent: String): LinkCheck {")
        assertTrue(validate.contains("val client = playerValidateClient ?: validateHttpClient"))
        assertFalse("HEAD and ranged GET both on that client", validate.contains("validateHttpClient.newCall("))

        val service = service()
        assertTrue(service.contains("iad1tya.echo.music.utils.YTPlayerUtils.shareStreamConnections(audioOkHttpClient)"))
        assertTrue("its DNS reads the service: cleared on destroy",
            body(service, "override fun onDestroy() {").contains("YTPlayerUtils.shareStreamConnections(null)"))
    }

    @Test
    fun `part 5 - the decoder reads the player hash without the 2_8 MB file when the cache is fresh`() {
        val decoder = read("app/src/main/kotlin/com/music/echo/utils/cipher/PipePipeLocalCipherDecoder.kt")
        val data = body(decoder, "override fun getPlayerData(")
        val fresh = data.indexOf("PlayerJsFetcher.freshCachedPlayerHash() ?:")
        assertTrue(fresh in 0 until data.indexOf("PlayerJsFetcher.getPlayerJs(forceRefresh = false)"))
        val fetcher = read("app/src/main/kotlin/com/music/echo/utils/cipher/PlayerJsFetcher.kt")
        val hash = body(fetcher, "fun freshCachedPlayerHash(): String? {")
        assertTrue("same TTL as readFromCache", hash.contains("!in 0..CACHE_TTL_MS"))
        assertTrue("a non-empty player file, by its size", hash.contains("getCacheFile(it).length() > 0L"))
        for (forbidden in listOf("getCacheFile(it).readText", "getPlayerJs(", "downloadPlayerJs(", "writeToCache(", "invalidateCache(")) {
            assertFalse("no player read, download or cache change: $forbidden", hash.contains(forbidden))
        }
    }

    @Test
    fun `part 6 - one START_READY line per song the user started, ids only`() {
        val src = service()
        assertEquals(1, Regex(""""START_READY id=%s ms=%d"""").findAll(src).count())
        val ready = readyBranch(src)
        val log = ready.substringAfter("startReadyPending?.let { (id, atMs) ->")
        assertTrue("once per song", log.indexOf("startReadyPending = null") in 0 until log.indexOf("START_READY"))
        assertTrue(log.contains("iad1tya.echo.music.utils.LogRedaction.forLog(id)"))
        val transition = body(src, "override fun onMediaItemTransition(")
        assertTrue(transition.contains("reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||\n                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED"))
        assertTrue(transition.contains("?.takeIf { userStarted && !onlyShowingMirror && !currentSongWasReady }"))
    }

    @Test
    fun `the next songs preload waits for the song that is starting`() {
        val src = service()
        // The track change does not preload while the new song is still starting; a song already READY preloads at once.
        val advance = body(src, "internal fun applyAutoAdvanceSideEffects() {")
        assertTrue(advance.contains("preloadUpcomingItemsAfterReady(alreadyReady = player.playbackState == Player.STATE_READY)"))
        assertFalse(advance.contains("        preloadUpcomingItems()\n"))
        val after = body(src, "private fun preloadUpcomingItemsAfterReady(alreadyReady: Boolean) {")
        assertTrue(after.contains("preloadAwaitsReadyId = player.currentMediaItem?.mediaId"))
        // Every other trigger waits too, and the song's first READY (an event, no timer) runs it.
        val preload = body(src, "private fun preloadUpcomingItems() {")
        assertTrue(preload.contains("if (preloadAwaitsReadyId != null && player.currentMediaItem?.mediaId == preloadAwaitsReadyId) return"))
        val ready = readyBranch(src)
        assertTrue(ready.contains("if (player.currentMediaItem?.mediaId == waiting) preloadUpcomingItems()"))
        for (forbidden in listOf("delay(", "while (")) assertFalse(forbidden, after.contains(forbidden))
    }

    private fun readyBranch(src: String): String =
        src.substringAfter("override fun onPlaybackStateChanged(\n        @Player.State playbackState: Int,\n    ) {")
            .substringAfter("if (playbackState == Player.STATE_READY) {")
            .substringBefore("\n        }\n")
}

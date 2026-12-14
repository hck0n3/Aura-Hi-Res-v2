package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 937 (owner 2026-12-05): «Modo TV: cuando elijo el modo vídeo le cuesta cargar; quiero que esté bien optimizado para TV
 * en todos los aspectos». On a television the next video's URL is resolved while this one plays (the URL only, never the
 * queue), and the first toggle is pre-resolved with the player open even on a low tier. Phones and tablets keep the old paths.
 */
class TvVideoLoadGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun playback(name: String): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/$name")
        assertTrue("$name se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `the next video is pre-resolved on a tv only, once this one is up and within the url's life`() {
        val coordinator = playback("VideoModeCoordinator.kt")
        val schedule = coordinator.substringAfter("internal fun scheduleNextVideoPrefetch() {").substringBefore("\n    }\n")
        assertTrue(schedule.contains("nextVideoPrefetchJob?.cancel()"))
        assertTrue(
            "phones and tablets return before anything is launched",
            schedule.indexOf("if (!iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) return") in 0 until
                schedule.indexOf("service.scope.launch"),
        )
        assertTrue(
            "never alongside this track's own resolve",
            schedule.contains("service._videoUrl.first { !it.isNullOrEmpty() && service.videoModeMediaId == currentId }"),
        )
        assertTrue("still fresh when the next starts", schedule.contains("duration - service.player.currentPosition - VideoModePlanning.URL_CACHE_TTL_MS"))
        // Review fix: a rebuilt source has no duration yet (the song's own length stands in, neither → no prefetch), and the time
        // left is read again after every wait (a pause stops the clock; it then looks again only once a URL's life has passed).
        assertTrue(schedule.contains("while (service.player.currentMediaItem?.mediaId == currentId) {"))
        val unknown = schedule.indexOf("?: return@launch")
        assertTrue(schedule.contains("val duration = service.player.duration.takeIf { it != C.TIME_UNSET }"))
        assertTrue(schedule.contains("?: service.player.currentMetadata?.duration?.takeIf { it > 0 }?.let { it * 1000L }"))
        assertTrue("an unknown length never fires it", unknown in 0 until schedule.indexOf("prefetchNextVideoUrl()"))
        assertTrue(schedule.contains("if (wait <= 0) {\n                    prefetchNextVideoUrl()\n                    return@launch"))
        assertEquals(1, Regex("""prefetchNextVideoUrl\(\)""").findAll(schedule).count())
        assertTrue(
            "no tight loop while paused (row 899)",
            schedule.contains("delay(if (service.player.isPlaying) wait else maxOf(wait, VideoModePlanning.URL_CACHE_TTL_MS))"),
        )
        // Wired where video starts (after the Cast branch) and where it carries on to another track — nowhere else.
        val enter = coordinator.substringAfter("private fun enterVideoModeInternal(").substringBefore("// NOTE (historical)")
        assertTrue(enter.indexOf("armVideoForCast()") in 0 until enter.indexOf("scheduleNextVideoPrefetch()"))
        val service = playback("MusicService.kt")
        val keep = service.substringAfter("videoCoordinator.stickyVideoPreferred = true").substringBefore("} else if (")
        assertTrue(
            keep.indexOf("videoCoordinator.applyVideoToCurrent(armModeWhenReady = true)") in 0 until
                keep.indexOf("videoCoordinator.scheduleNextVideoPrefetch()"),
        )
        assertEquals(1, Regex("""videoCoordinator\.scheduleNextVideoPrefetch\(\)""").findAll(service).count())
    }

    @Test
    fun `the next video's prefetch only fills the url cache, behind every guard of the current one`() {
        val coordinator = playback("VideoModeCoordinator.kt")
        val prefetch = coordinator.substringAfter("private fun prefetchNextVideoUrl() {").substringBefore("/** Leaves video mode")
        for (guard in listOf(
            "if (!service._videoMode.value || isCastingNow()) return",
            "if (service.dataSaverEnabled) return",
            "ThermalManager.isHot.value) return",
            "service.audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy",
            "if (item.metadata?.isVideoSong != true) return",
            "if (SongModeAvailability.isBlocked(id)) return",
            "if (!prebuildingIds.add(id)) return",
            "speculativeVideoBudget.tryConsume(now)",
            "excludeItags = excludedVideoItags[id].orEmpty()",
        )) {
            assertTrue(guard, prefetch.contains(guard))
        }
        assertTrue(prefetch.contains("MusicService.videoUrlCache[id] = resolved to VideoModePlanning.videoUrlCacheExpiry("))
        assertTrue("the in-flight mark is always released", prefetch.contains("} finally {\n                prebuildingIds.remove(id)"))
        // Review fix: a skip while that prefetch still resolves waits for it and takes its URL, never a second extraction.
        assertTrue(prefetch.contains("nextVideoResolve = id to service.scope.launch(Dispatchers.IO) {"))
        val await = coordinator.substringAfter("private suspend fun awaitNextVideoPrefetch(id: String): ResolvedVideo? {")
            .substringBefore("\n    }\n")
        assertTrue(await.contains("listOfNotNull(nextVideoResolve, currentVideoResolve).filter { it.first == id }.map { it.second }"))
        assertTrue(await.indexOf("job.join()") in 0 until await.indexOf("MusicService.videoUrlCache[id]"))
        assertTrue(
            "read as the cache HIT reads it",
            await.contains("SongModePlanning.cachedVideoUsable(SongModeAvailability.isBlocked(id), id in newPipeMuxedVideoIds)"),
        )
        val live = coordinator.substringAfter("internal fun applyVideoToCurrent(").substringBefore("/** Un formato de video resuelto.")
        assertTrue(
            "only the first try of an id; a retry with another format keeps the ladder",
            live.indexOf("val prefetched = if (attempt == 0) awaitNextVideoPrefetch(id) else null") in 0 until
                live.indexOf("startAttempt = if (walked != null) firstRungAfterSpeculative else attempt,"),
        )
        // The queue and the player are never touched: the soft «Música» exit (row 389) needs a single tracked video item.
        for (banned in listOf("replaceMediaItem", "videoModeItems[", "prepare(", "_videoUrl.value =", "_videoMode.value =")) {
            assertFalse(banned, prefetch.contains(banned))
        }
        // So prebuildNextVideoItem stays unwired: its definition is the only call-shaped mention in the app.
        val mentions = File(repoRoot, "app/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .sumOf { Regex("""prebuildNextVideoItem\(""").findAll(it.readText()).count() }
        assertEquals(1, mentions)
    }

    @Test
    fun `a low tier tv pre-resolves its first toggle only with the player open on an unmetered link`() {
        val coordinator = playback("VideoModeCoordinator.kt")
        val gate = coordinator.substringAfter("if (!service.userHasUsedVideo) {").substringBefore("// Already resolved and still fresh")
        assertTrue(gate.contains("if (!capable && !tvPlayerOpenOnUnmeteredLink()) return"))
        val tv = coordinator.substringAfter("private fun tvPlayerOpenOnUnmeteredLink(): Boolean =").substringBefore("/**")
        assertTrue(tv.contains("service.playerSheetExpanded &&"))
        assertTrue(tv.contains("iad1tya.echo.music.utils.DeviceForm.isTelevision(service) &&"))
        assertTrue(tv.contains("!runCatching { service.connectivityManager.isActiveNetworkMetered }.getOrDefault(true)"))
        // Every other guard of the speculative prefetch still runs before the resolve (rows 247, 389).
        val prefetch = coordinator.substringAfter("internal fun prefetchCurrentVideoUrl() {").substringBefore("service.scope.launch(Dispatchers.IO)")
        assertTrue(prefetch.contains("if (service.dataSaverEnabled) return"))
        assertTrue(prefetch.contains("if (!speculativeVideoBudget.tryConsume(System.currentTimeMillis())) {"))
    }
}

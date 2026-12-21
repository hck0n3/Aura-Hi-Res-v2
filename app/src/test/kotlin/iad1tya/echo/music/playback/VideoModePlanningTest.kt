package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.VideoModePlanning.ApplyAction
import iad1tya.echo.music.playback.VideoModePlanning.ApplySnapshot
import iad1tya.echo.music.utils.DeviceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Characterization locks for the video-mode decision regions (RONDA 3 FASE B paso 2). Every value
 * is the CURRENT behavior of MusicService — the podcast/exported/offline/sticky-video fixes are
 * regression-registry material. Any drift must fail here before it ships.
 */
class VideoModePlanningTest {

    // ── region 1: entry gate ────────────────────────────────────────────────────────────────────

    @Test
    fun `perf mode blocks implicit entries but never an explicit tap or tv-car`() {
        assertFalse(VideoModePlanning.videoEntryAllowed(false, true, false))
        assertTrue(VideoModePlanning.videoEntryAllowed(true, true, false))
        assertTrue(VideoModePlanning.videoEntryAllowed(false, true, true))
        assertTrue(VideoModePlanning.videoEntryAllowed(false, false, false))
    }

    // ── region 2: TV bandwidth-aware height ─────────────────────────────────────────────────────

    @Test
    fun `tv height tiers - 1080 only for a genuinely strong measured link`() {
        assertEquals(1080, VideoModePlanning.bandwidthAwareVideoHeight(8_000_000L))
        assertEquals(1080, VideoModePlanning.bandwidthAwareVideoHeight(50_000_000L))
        assertEquals(720, VideoModePlanning.bandwidthAwareVideoHeight(7_999_999L))
        assertEquals(720, VideoModePlanning.bandwidthAwareVideoHeight(4_000_000L)) // cold synthetic estimate
        assertEquals(480, VideoModePlanning.bandwidthAwareVideoHeight(3_499_999L))
        assertEquals(480, VideoModePlanning.bandwidthAwareVideoHeight(1_500_000L))
        assertEquals(360, VideoModePlanning.bandwidthAwareVideoHeight(1_499_999L))
        assertEquals(360, VideoModePlanning.bandwidthAwareVideoHeight(0L))
    }

    // Registry row 936 (owner 2026-12-05: «en pantallas grandes, vídeo en 1080p FHD»).
    @Test
    fun `a full hd tv on an unmetered link asks for 1080 - metered links and smaller panels keep the table`() {
        // media3 1.11.1 cold Wi-Fi/Ethernet estimates per country group: none of them may keep a Full HD TV below 1080.
        for (cold in listOf(4_300_000L, 3_200_000L, 2_400_000L, 1_700_000L, 860_000L)) {
            assertEquals(1080, VideoModePlanning.tvVideoTargetHeight(cold, metered = false, displayShortSidePx = 1080))
            assertEquals(1080, VideoModePlanning.tvVideoTargetHeight(cold, metered = false, displayShortSidePx = 2160))
        }
        // Metered link: the bandwidth table exactly as before.
        assertEquals(480, VideoModePlanning.tvVideoTargetHeight(2_400_000L, metered = true, displayShortSidePx = 2160))
        assertEquals(1080, VideoModePlanning.tvVideoTargetHeight(8_000_000L, metered = true, displayShortSidePx = 2160))
        // A 720p panel, or a display that could not be read (0): the bandwidth table exactly as before.
        assertEquals(720, VideoModePlanning.tvVideoTargetHeight(4_300_000L, metered = false, displayShortSidePx = 720))
        assertEquals(480, VideoModePlanning.tvVideoTargetHeight(2_400_000L, metered = false, displayShortSidePx = 0))
    }

    @Test
    fun `the coordinator feeds the tv height from the link and the panel - phones keep their own cap`() {
        val src = java.io.File("src/main/kotlin/com/music/echo/playback/VideoModeCoordinator.kt").readText()
        assertTrue(src.contains("return VideoModePlanning.tvVideoTargetHeight(estimate, metered, displayShortSidePx)"))
        assertTrue(src.contains("val metered = activeLinkMetered()"))
        assertTrue(src.contains("val displayShortSidePx = defaultDisplayShortSidePx()"))
        // No reading of the link counts as metered (no 1080 by default without a known Wi-Fi/Ethernet).
        assertTrue(
            src.contains(
                "private fun activeLinkMetered(): Boolean =\n" +
                    "        runCatching { service.connectivityManager.isActiveNetworkMetered }.getOrDefault(true)",
            ),
        )
        assertTrue(src.contains("minOf(mode.physicalWidth, mode.physicalHeight)"))
        // Owner 2026-12-08 (row 936 note): phones/tablets ask the «Calidad de vídeo» height; the TV keeps its own.
        assertTrue(src.contains("get() = if (iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) bandwidthAwareVideoHeight() else phoneVideoHeight()"))
    }

    // Registry row 936 (review): a copy saved in the listen cache while the TV asked 720/480 no longer stands in for 1080.
    @Test
    fun `where the tv asks 1080 only a 1080 listen-cache copy is served - everywhere else any copy`() {
        assertTrue(VideoModePlanning.tvAsksFullHd(metered = false, displayShortSidePx = 1080))
        assertTrue(VideoModePlanning.tvAsksFullHd(metered = false, displayShortSidePx = 2160))
        assertFalse(VideoModePlanning.tvAsksFullHd(metered = true, displayShortSidePx = 2160))
        assertFalse(VideoModePlanning.tvAsksFullHd(metered = false, displayShortSidePx = 720))
        assertFalse(VideoModePlanning.tvAsksFullHd(metered = false, displayShortSidePx = 0))
        // The 1080 itags are exactly the 1080 entries of YTPlayerUtils' avc / VP9 / AV1 height maps.
        val yt = java.io.File("src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt").readText()
        for (entry in listOf("137 to 1080", "248 to 1080", "399 to 1080")) assertTrue(entry, yt.contains(entry))
        for (itag in VideoModePlanning.FULL_HD_VIDEO_ITAGS) {
            assertTrue(VideoModePlanning.listenCacheCopyServes(itag, fullHdOnly = true))
        }
        // 720/480/360 copies (avc, VP9, AV1) and the progressive 22/18: only where the TV does not ask 1080.
        for (smaller in listOf(136, 135, 134, 247, 244, 243, 398, 397, 396, 22, 18)) {
            assertFalse(VideoModePlanning.listenCacheCopyServes(smaller, fullHdOnly = true))
            assertTrue(VideoModePlanning.listenCacheCopyServes(smaller, fullHdOnly = false))
        }
        assertTrue(VideoModePlanning.listenCacheCopyServes(137, fullHdOnly = false))
    }

    @Test
    fun `the cache-first path filters by the tv's height and the passed-over copy is the fallback before giving up`() {
        val src = java.io.File("src/main/kotlin/com/music/echo/playback/VideoModeCoordinator.kt").readText()
        assertTrue(
            src.contains(
                "val fullHdOnly = wouldShowVideo && !snapshot.offlineOnly && !service.dataSaverEnabled && tvAsksFullHd()",
            ),
        )
        assertTrue(src.contains("VideoModePlanning.tvAsksFullHd(activeLinkMetered(), defaultDisplayShortSidePx())"))
        assertTrue(src.contains("VideoModePlanning.diskCopyItag(onDisk, fullHdOnly, chosenHeightOnly, resolvedHeight, deviceCap) ?: return null"))
        assertTrue(src.contains("if ((videoFormatAttempts[id] ?: 0) > 0 || !excludedVideoItags[id].isNullOrEmpty()) return null"))
        assertEquals("a 720 copy never serves a Full HD TV", null, VideoModePlanning.diskCopyItag(listOf(136, 22), true, null, null, 1080))
        assertEquals(137, VideoModePlanning.diskCopyItag(listOf(136, 137), true, null, null, 1080))
        assertTrue(src.contains("videoCopyOnDisk(id, fullHdOnly, chosenHeightOnly)?.let { (diskUrl, muxed) ->"))
        // No stream resolved: the copy on disk plays before the video is marked incompatible for good.
        val failure = src.substringAfter("if (resolved == null) {").substringBefore("markVideoFormatIncompatible(id)")
        assertTrue(failure.contains("val listenCopy = if (fullHdOnly || chosenHeightOnly != null) {"))
        assertTrue(failure.contains("SongModePlanning.cachedVideoUsable(SongModeAvailability.isBlocked(id), it.second)"))
        assertTrue(failure.contains("swapToVideo(id, diskUrl, isMuxed = muxed)"))
        assertTrue(failure.contains("return@withContext"))
        // By default every complete copy still counts (phones, metered links, offline-only, data saver).
        val service = java.io.File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("fun fullyCachedVideoUri(songId: String, acceptItag: (Int) -> Boolean = { true })"))
        assertTrue(service.contains("key.removePrefix(prefix).toIntOrNull()?.let(acceptItag) == true"))
    }

    // ── region 3: tier maxVideoDim ──────────────────────────────────────────────────────────────

    @Test
    fun `tv raises ultra-low cap to 1920 so the 1080 track is never rejected`() {
        assertEquals(1920, VideoModePlanning.maxVideoDimForTier(DeviceTier.ULTRA, true))
        assertEquals(1920, VideoModePlanning.maxVideoDimForTier(DeviceTier.LOW, true))
        assertEquals(1280, VideoModePlanning.maxVideoDimForTier(DeviceTier.ULTRA, false))
        assertEquals(1280, VideoModePlanning.maxVideoDimForTier(DeviceTier.LOW, false))
        assertEquals(1920, VideoModePlanning.maxVideoDimForTier(DeviceTier.MID, false))
        assertEquals(Int.MAX_VALUE, VideoModePlanning.maxVideoDimForTier(DeviceTier.HIGH, false))
    }

    // ── region 4a: URL cache ────────────────────────────────────────────────────────────────────

    @Test
    fun `url cache hit only while the expiry is in the future`() {
        val now = 1_000_000L
        assertEquals("u", VideoModePlanning.cachedVideoUrl("u" to now + 1, now))
        assertNull(VideoModePlanning.cachedVideoUrl("u" to now, now)) // expiry == now is stale
        assertNull(VideoModePlanning.cachedVideoUrl("u" to now - 1, now))
        assertNull(VideoModePlanning.cachedVideoUrl(null, now))
    }

    @Test
    fun `url cache expiry is the 5 minute ttl`() {
        assertEquals(1_300_000L, VideoModePlanning.videoUrlCacheExpiry(1_000_000L))
    }

    // ── region 5: error classification ──────────────────────────────────────────────────────────

    @Test
    fun `video failure when mode on id matches or item tracked`() {
        assertTrue(VideoModePlanning.isVideoFailure("x", true, null, false))
        assertTrue(VideoModePlanning.isVideoFailure("x", false, "x", false))
        assertTrue(VideoModePlanning.isVideoFailure("x", false, null, true))
        assertFalse(VideoModePlanning.isVideoFailure("x", false, "y", false))
        assertFalse(VideoModePlanning.isVideoFailure(null, false, null, true)) // null id never tracked
        assertFalse(VideoModePlanning.isVideoFailure(null, false, "x", false))
    }

    // ── region 4b: download completeness ────────────────────────────────────────────────────────

    @Test
    fun `download cache complete only with a positive known length`() {
        assertTrue(VideoModePlanning.videoDownloadCacheComplete(1L))
        assertFalse(VideoModePlanning.videoDownloadCacheComplete(0L))
        assertFalse(VideoModePlanning.videoDownloadCacheComplete(VideoModePlanning.LENGTH_UNSET))
    }

    // ── region 4c/4d: resolve fallbacks ─────────────────────────────────────────────────────────

    @Test
    fun `height-capped selection retries with the default cap only when it failed`() {
        assertTrue(VideoModePlanning.shouldRetryWithoutHeightCap(1080, null))
        assertTrue(VideoModePlanning.shouldRetryWithoutHeightCap(1080, ""))
        assertFalse(VideoModePlanning.shouldRetryWithoutHeightCap(1080, "url"))
        assertFalse(VideoModePlanning.shouldRetryWithoutHeightCap(null, null)) // phone path: no cap, no retry
    }

    @Test
    fun `muxed flag follows pipewire truth and is cleared by innertube`() {
        assertTrue(VideoModePlanning.muxedFlagAfterResolve(fromPipePipe = true, pipePipeMuxed = true))
        assertFalse(VideoModePlanning.muxedFlagAfterResolve(fromPipePipe = true, pipePipeMuxed = false))
        assertFalse(VideoModePlanning.muxedFlagAfterResolve(fromPipePipe = false, pipePipeMuxed = true))
    }

    // ── region 6: stuck recovery ────────────────────────────────────────────────────────────────

    @Test
    fun `stuck recovery only in idle with url armed and debounce elapsed`() {
        assertTrue(
            VideoModePlanning.stuckVideoShouldReprepare(
                videoModeOn = true, videoUrlPresent = true, playWhenReady = true,
                isStateIdle = true, currentIdMatchesVideoMediaId = true,
                msSinceLastAttempt = 30_000L
            )
        )
        assertFalse(
            VideoModePlanning.stuckVideoShouldReprepare(
                videoModeOn = true, videoUrlPresent = true, playWhenReady = true,
                isStateIdle = true, currentIdMatchesVideoMediaId = true,
                msSinceLastAttempt = 29_999L
            )
        )
        // BUFFERING is a normal rebuffer, NOT stuck (0.6.161).
        assertFalse(
            VideoModePlanning.stuckVideoShouldReprepare(
                videoModeOn = true, videoUrlPresent = true, playWhenReady = true,
                isStateIdle = false, currentIdMatchesVideoMediaId = true,
                msSinceLastAttempt = 60_000L
            )
        )
        assertFalse(
            VideoModePlanning.stuckVideoShouldReprepare(
                videoModeOn = false, videoUrlPresent = true, playWhenReady = true,
                isStateIdle = true, currentIdMatchesVideoMediaId = true,
                msSinceLastAttempt = 60_000L
            )
        )
    }

    // ── region 4e: applyVideoToCurrent tree ─────────────────────────────────────────────────────

    private fun snapshot(
        podcastVideoUrl: String? = null,
        exportedVideoUri: String? = null,
        registeredExportedMissingFile: Boolean = false,
        isHttpOrLocalId: Boolean = false,
        forceExplicit: Boolean = false,
        isVideoSong: Boolean = true,
        offlineOnly: Boolean = false,
        videoDownloaded: Boolean = false,
        cachedUrl: String? = null,
        armModeWhenReady: Boolean = false,
        videoModeOn: Boolean = true,
        muxedFlagForId: Boolean = false,
        offlineCacheUri: String = "echo-cache-video://id",
    ) = ApplySnapshot(
        podcastVideoUrl, exportedVideoUri, registeredExportedMissingFile, isHttpOrLocalId,
        forceExplicit, isVideoSong, offlineOnly, videoDownloaded, cachedUrl,
        armModeWhenReady, videoModeOn, muxedFlagForId, offlineCacheUri
    )

    @Test
    fun `podcast swaps immediately - the only branch with no video-mode gate`() {
        val a = VideoModePlanning.decideApply(snapshot(podcastVideoUrl = "http://pod.mp4", videoModeOn = false))
        assertEquals(ApplyAction.Swap("http://pod.mp4", isMuxed = true, armModeFirst = false), a)
        val b = VideoModePlanning.decideApply(
            snapshot(podcastVideoUrl = "http://pod.mp4", armModeWhenReady = true, videoModeOn = false)
        )
        assertEquals(ApplyAction.Swap("http://pod.mp4", isMuxed = true, armModeFirst = true), b)
    }

    @Test
    fun `exported mp4 swaps when armed or already on - noop when lazily off`() {
        val on = VideoModePlanning.decideApply(snapshot(exportedVideoUri = "file://v.mp4"))
        assertEquals(ApplyAction.Swap("file://v.mp4", isMuxed = true, armModeFirst = false), on)
        val arm = VideoModePlanning.decideApply(
            snapshot(exportedVideoUri = "file://v.mp4", armModeWhenReady = true, videoModeOn = false)
        )
        assertEquals(ApplyAction.Swap("file://v.mp4", isMuxed = true, armModeFirst = true), arm)
        val off = VideoModePlanning.decideApply(snapshot(exportedVideoUri = "file://v.mp4", videoModeOn = false))
        assertEquals(ApplyAction.NoOp, off)
    }

    @Test
    fun `missing exported file disarms with honest toast - never an online resolve`() {
        val toast = VideoModePlanning.decideApply(snapshot(registeredExportedMissingFile = true))
        assertEquals(ApplyAction.DisarmMissingExportedFile(showToast = true), toast)
        val silent = VideoModePlanning.decideApply(
            snapshot(registeredExportedMissingFile = true, videoModeOn = false, armModeWhenReady = false)
        )
        assertEquals(ApplyAction.DisarmMissingExportedFile(showToast = false), silent)
    }

    @Test
    fun `http or local ids and non-video songs disarm silently - explicit tap overrides the song gate`() {
        assertEquals(ApplyAction.DisarmKeepAudio, VideoModePlanning.decideApply(snapshot(isHttpOrLocalId = true)))
        assertEquals(ApplyAction.DisarmKeepAudio, VideoModePlanning.decideApply(snapshot(isVideoSong = false)))
        // forceExplicit passes the song gate and falls through to the resolve path.
        assertEquals(
            ApplyAction.LiveResolve,
            VideoModePlanning.decideApply(snapshot(isVideoSong = false, forceExplicit = true))
        )
    }

    @Test
    fun `offline without the download disarms - toast only when already in video mode`() {
        val toast = VideoModePlanning.decideApply(snapshot(offlineOnly = true, videoDownloaded = false))
        assertEquals(ApplyAction.DisarmOfflineNotDownloaded(showToast = true), toast)
        val lazySilent = VideoModePlanning.decideApply(
            snapshot(offlineOnly = true, videoDownloaded = false, armModeWhenReady = true)
        )
        assertEquals(ApplyAction.DisarmOfflineNotDownloaded(showToast = false), lazySilent)
    }

    @Test
    fun `downloaded video swaps from the cache uri - noop when lazily off`() {
        val on = VideoModePlanning.decideApply(snapshot(videoDownloaded = true))
        assertEquals(ApplyAction.Swap("echo-cache-video://id", isMuxed = false, armModeFirst = false), on)
        val off = VideoModePlanning.decideApply(snapshot(videoDownloaded = true, videoModeOn = false))
        assertEquals(ApplyAction.NoOp, off)
    }

    @Test
    fun `url cache hit swaps with the stored muxed flag - noop when lazily off`() {
        val hit = VideoModePlanning.decideApply(snapshot(cachedUrl = "https://v", muxedFlagForId = true))
        assertEquals(ApplyAction.Swap("https://v", isMuxed = true, armModeFirst = false), hit)
        val off = VideoModePlanning.decideApply(snapshot(cachedUrl = "https://v", videoModeOn = false))
        assertEquals(ApplyAction.NoOp, off)
    }

    @Test
    fun `nothing cached and online - live resolve`() {
        assertEquals(ApplyAction.LiveResolve, VideoModePlanning.decideApply(snapshot()))
    }

    @Test
    fun `branch precedence - podcast beats exported beats missing-file beats http beats song gate`() {
        val a = VideoModePlanning.decideApply(
            snapshot(podcastVideoUrl = "http://pod.mp4", exportedVideoUri = "file://v.mp4", isHttpOrLocalId = true)
        )
        assertTrue(a is ApplyAction.Swap && a.url == "http://pod.mp4")
        val b = VideoModePlanning.decideApply(
            snapshot(exportedVideoUri = "file://v.mp4", registeredExportedMissingFile = true, isHttpOrLocalId = true)
        )
        assertTrue(b is ApplyAction.Swap && b.url == "file://v.mp4")
        val c = VideoModePlanning.decideApply(
            snapshot(registeredExportedMissingFile = true, isHttpOrLocalId = true)
        )
        assertTrue(c is ApplyAction.DisarmMissingExportedFile)
        val d = VideoModePlanning.decideApply(snapshot(isHttpOrLocalId = true, isVideoSong = false))
        assertEquals(ApplyAction.DisarmKeepAudio, d)
    }
}

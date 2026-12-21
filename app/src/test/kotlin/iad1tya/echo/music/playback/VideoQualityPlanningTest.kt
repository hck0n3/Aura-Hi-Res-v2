package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1011 (owner 2026-12-08): the phone's «Calidad de vídeo». The pure heights of [VideoModePlanning] — the one the
 * phone asks ([VideoModePlanning.phoneVideoHeight]), which listen-cache copy serves a chosen height
 * ([VideoModePlanning.listenCacheCopyServes]), the menu's rows, the name on the card's button — and the wiring that feeds them.
 */
class VideoQualityPlanningTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val noCap = Int.MAX_VALUE // HIGH tier: uncapped track selector

    private fun phone(
        chosen: Int = 0,
        bps: Long = 0L,
        metered: Boolean = false,
        dataSaver: Boolean = false,
        screen: Int = 1080,
        dim: Int = noCap,
    ) = VideoModePlanning.phoneVideoHeight(chosen, bps, metered, dataSaver, screen, dim)

    @Test
    fun `the device cap is the tallest 16 by 9 frame its track selector accepts`() {
        assertEquals(2160, VideoModePlanning.heightCapForDim(Int.MAX_VALUE))
        assertEquals(1080, VideoModePlanning.heightCapForDim(1920))
        assertEquals(720, VideoModePlanning.heightCapForDim(1919))
        assertEquals(720, VideoModePlanning.heightCapForDim(1280))
        assertEquals(480, VideoModePlanning.heightCapForDim(1279))
        assertEquals("nothing fits: the smallest", 144, VideoModePlanning.heightCapForDim(100))
        // The phone's tiers (maxVideoDimForTier, isTv = false): ULTRA / LOW 720, MID 1080, HIGH 2160.
        assertEquals(720, VideoModePlanning.heightCapForDim(VideoModePlanning.maxVideoDimForTier(iad1tya.echo.music.utils.DeviceTier.LOW, false)))
        assertEquals(1080, VideoModePlanning.heightCapForDim(VideoModePlanning.maxVideoDimForTier(iad1tya.echo.music.utils.DeviceTier.MID, false)))
        assertEquals(2160, VideoModePlanning.heightCapForDim(VideoModePlanning.maxVideoDimForTier(iad1tya.echo.music.utils.DeviceTier.HIGH, false)))
    }

    @Test
    fun `Auto on mobile data with the data saver keeps the 360 it had, whatever the link measures`() {
        assertEquals(360, VideoModePlanning.PHONE_METERED_HEIGHT)
        for (bps in listOf(0L, 4_000_000L, 50_000_000L)) {
            assertEquals(360, phone(bps = bps, metered = true, dataSaver = true, screen = 2160))
        }
        assertEquals("and never above the device cap", 144, phone(metered = true, dataSaver = true, dim = 400))
    }

    @Test
    fun `Auto on mobile data without the data saver follows the measured link, as YouTube, with no floor`() {
        assertEquals(360, phone(bps = 0L, metered = true, screen = 2160))
        assertEquals(480, phone(bps = 1_500_000L, metered = true, screen = 2160))
        assertEquals(720, phone(bps = 4_000_000L, metered = true, screen = 2160))
        assertEquals(1080, phone(bps = 8_000_000L, metered = true, screen = 2160))
        assertEquals("up to the screen", 720, phone(bps = 50_000_000L, metered = true, screen = 720))
        assertEquals("and the device", 720, phone(bps = 50_000_000L, metered = true, screen = 2160, dim = 1280))
    }

    @Test
    fun `Auto on Wi-Fi never asks below 720 and only a measured fast link raises it to 1080`() {
        assertEquals(720, VideoModePlanning.PHONE_WIFI_FLOOR_HEIGHT)
        // A cold or slow estimate (the table gives 360 / 480 / 720): the 720 floor.
        for (bps in listOf(0L, 1_500_000L, 3_500_000L, 7_999_999L)) assertEquals("$bps", 720, phone(bps = bps, screen = 1440))
        assertEquals("the data saver does not lower Wi-Fi", 720, phone(bps = 0L, dataSaver = true, screen = 1440))
        // ≥ 8 Mbps measured: 1080, never more (bandwidthAwareVideoHeight's ceiling).
        assertEquals(1080, phone(bps = 8_000_000L, screen = 1440))
        assertEquals(1080, phone(bps = 50_000_000L, screen = 2160))
    }

    @Test
    fun `Auto never asks above the screen nor the device`() {
        assertEquals("a 720 screen", 720, phone(bps = 50_000_000L, screen = 720))
        assertEquals("a 1280x800 tablet", 720, phone(bps = 50_000_000L, screen = 800))
        assertEquals("a small screen goes below the floor", 480, phone(bps = 0L, screen = 480))
        assertEquals("ULTRA / LOW phone", 720, phone(bps = 50_000_000L, screen = 2160, dim = 1280))
        // Screen unknown (0): the device cap only.
        assertEquals(1080, phone(bps = 50_000_000L, screen = 0))
        assertEquals(720, phone(bps = 50_000_000L, screen = 0, dim = 1280))
    }

    @Test
    fun `a chosen height wins over the link and the screen, capped by the device only`() {
        assertEquals(1080, phone(chosen = 1080, bps = 0L, metered = true, dataSaver = true, screen = 720))
        assertEquals(480, phone(chosen = 480, bps = 50_000_000L, screen = 2160))
        assertEquals(144, phone(chosen = 144))
        assertEquals(2160, phone(chosen = 2160, screen = 1080))
        assertEquals("above what this phone shows: its cap", 720, phone(chosen = 2160, dim = 1280))
        assertEquals(1080, phone(chosen = 1440, dim = 1920))
    }

    @Test
    fun `a chosen height is served from disk first in that height, or in the one this video gave for it`() {
        // Exactly the height: avc, VP9 and AV1 alike.
        for (itag in listOf(137, 248, 399)) assertTrue("$itag", VideoModePlanning.listenCacheCopyServes(itag, false, wantedHeight = 1080))
        for (itag in listOf(136, 247, 398, 135, 22, 18)) assertFalse("$itag", VideoModePlanning.listenCacheCopyServes(itag, false, wantedHeight = 1080))
        // The video had no 1080 and gave 720 when 1080 was asked: its 720 copies serve, a 480 one does not.
        for (itag in listOf(136, 247, 398, 22, 137)) {
            assertTrue("$itag", VideoModePlanning.listenCacheCopyServes(itag, false, wantedHeight = 1080, resolvedHeight = 720))
        }
        assertFalse(VideoModePlanning.listenCacheCopyServes(135, false, wantedHeight = 1080, resolvedHeight = 720))
        // The muxed 22 / 18 count by their height.
        assertTrue(VideoModePlanning.listenCacheCopyServes(22, false, wantedHeight = 720))
        assertTrue(VideoModePlanning.listenCacheCopyServes(18, false, wantedHeight = 360))
        assertFalse(VideoModePlanning.listenCacheCopyServes(18, false, wantedHeight = 720))
        // An itag of unknown height never stands in for a chosen height (not even with no resolved height).
        assertFalse(VideoModePlanning.listenCacheCopyServes(9999, false, wantedHeight = 720))
        assertFalse(VideoModePlanning.listenCacheCopyServes(9999, false, wantedHeight = 720, resolvedHeight = 720))
        // «Auto» (no chosen height): any copy, as before.
        assertTrue(VideoModePlanning.listenCacheCopyServes(9999, false))
        assertTrue(VideoModePlanning.listenCacheCopyServes(18, false))
    }

    /** Row 1964 (owner 2026-12-21, «Sí, usar el guardado»). */
    @Test
    fun `with no copy of the chosen height, a taller complete one plays instead of a download, never a smaller one`() {
        for (itag in listOf(136, 137, 247, 399, 22)) assertTrue("$itag", VideoModePlanning.tallerCopyServes(itag, 480, deviceCap = 1080))
        for (itag in listOf(135, 134, 18, 9999)) assertFalse("$itag", VideoModePlanning.tallerCopyServes(itag, 480, deviceCap = 1080))
        assertFalse("this phone would show it black", VideoModePlanning.tallerCopyServes(313, 480, deviceCap = 1080))
        fun pick(onDisk: List<Int>, wanted: Int?, resolved: Int? = null) = VideoModePlanning.diskCopyItag(onDisk, false, wanted, resolved, 2160)
        assertEquals("the chosen height itself comes first", 135, pick(listOf(313, 137, 135), 480))
        assertEquals("else the closest taller one: less decoding, less heat", 136, pick(listOf(313, 137, 136, 134), 480))
        assertEquals(null, pick(listOf(134, 18), 480))
        assertEquals("not the muxed one of the same height", 136, pick(listOf(22, 136), 480))
        assertEquals(136, pick(listOf(22, 136), 720))
        assertEquals("«Auto»: any copy, as before", 134, pick(listOf(134, 137), null))
        val coordinator = main("playback/VideoModeCoordinator.kt")
        val copy = coordinator.substringAfter("private fun videoCopyOnDisk(").substringBefore("\n    }\n")
        assertTrue(copy.contains("VideoModePlanning.heightCapForDim(phoneMaxVideoDim())"))
        assertTrue("a refused song audio needs a muxed copy", copy.contains("SongModePlanning.cachedVideoUsable(songRefused, it in MusicService.MUXED_VIDEO_ITAGS)"))
    }

    @Test
    fun `a video already on disk is neither resolved nor pre-loaded from the network, and its first toggle stays instant`() {
        val coordinator = main("playback/VideoModeCoordinator.kt")
        val prefetch = coordinator.substringAfter("internal fun prefetchCurrentVideoUrl() {").substringBefore("speculativeVideoBudget.tryConsume")
        val onDisk = prefetch.substringAfter("if (videoCopyOnDiskNow(id) != null) {").substringBefore("\n        }\n")
        assertTrue(onDisk.contains("service.scheduleInstantVideoPrepare(MusicService.INSTANT_VIDEO_PREPARE_DELAY_MS)"))
        assertTrue(onDisk.trimEnd().endsWith("return"))
        val prepare = main("playback/MusicService.kt").substringAfter("internal fun maybePrepareInstantVideoSwap() {").substringBefore("prepareInstantPlayer(")
        assertTrue(prepare.indexOf("?: diskCopy?.first") in 0 until prepare.indexOf("?: videoUrlCache[id]"))
        // Picking a quality whose copy is the one already playing reloads nothing (no cut for the same picture).
        val pick = coordinator.substringAfter("fun setVideoQuality(height: Int) {").substringBefore("\n    }\n")
        val same = pick.substringAfter("getQueryParameter(\"itag\")) {").substringBefore("applyVideoToCurrent(")
        assertTrue("an earlier pick still resolving never lands over it", same.indexOf("videoSwapGeneration.incrementAndGet()") in 0 until same.indexOf("return@launch"))
        val next = coordinator.substringAfter("private fun prefetchNextVideoUrl() {").substringBefore("speculativeVideoBudget.tryConsume")
        assertTrue("nor is the next one", next.contains("if (videoCopyOnDiskNow(id) != null) return"))
        // The last-resort copy: never one that already broke, and recorded so a failure excludes that very format.
        val lastResort = coordinator.substringAfter("val listenCopy = if (").substringBefore("return@withContext")
        assertTrue(lastResort.contains("itag !in excludedVideoItags[id].orEmpty()") && lastResort.contains("noteDiskCopy(id, diskUrl, muxed)"))
        // A copy evicted while it played does not exclude its format from the network.
        assertTrue(coordinator.contains("val failedItag = if (evictedCopy) null else videoItagForId[mediaId]"))
        // The pre-player from disk keeps the guards the URL resolve had (heat, off screen, a song still starting).
        for (guard in listOf("ThermalManager.isHot.value", "!iad1tya.echo.music.utils.AppForeground.visible.value", "player.playbackState != Player.STATE_READY")) {
            assertTrue(guard, prepare.indexOf(guard) in 0 until prepare.indexOf("?: diskCopy?.first"))
        }
        assertTrue("a broken copy is the format excluded", prepare.contains("videoCoordinator.noteDiskCopy(id, diskUrl, muxed)"))
        assertTrue(coordinator.substringAfter("internal fun noteDiskCopy(").substringBefore("\n    }\n").contains("videoItagForId[id] = it"))
    }

    @Test
    fun `the TV's Full HD rule is unchanged by the chosen height`() {
        for (itag in VideoModePlanning.FULL_HD_VIDEO_ITAGS) assertTrue(VideoModePlanning.listenCacheCopyServes(itag, fullHdOnly = true))
        for (itag in listOf(136, 135, 22, 18, 9999)) assertFalse("$itag", VideoModePlanning.listenCacheCopyServes(itag, fullHdOnly = true))
        // Both rules at once: both must hold.
        assertFalse(VideoModePlanning.listenCacheCopyServes(136, fullHdOnly = true, wantedHeight = 720))
        assertTrue(VideoModePlanning.listenCacheCopyServes(137, fullHdOnly = true, wantedHeight = 1080))
    }

    @Test
    fun `the menu lists only the heights this video has and this device shows, tallest first, once each`() {
        val available = listOf(360, 1080, 720, 2160, 1080, 4320, 999, 144)
        assertEquals(listOf(2160, 1080, 720, 360, 144), VideoModePlanning.videoQualityChoices(available, noCap))
        assertEquals(listOf(720, 360, 144), VideoModePlanning.videoQualityChoices(available, 1280))
        assertEquals(emptyList<Int>(), VideoModePlanning.videoQualityChoices(emptyList(), noCap))
    }

    @Test
    fun `a decoded frame is named by its quality either way up, as YouTube names it`() {
        assertEquals(1080, VideoModePlanning.videoFrameQualityHeight(1920, 1080))
        assertEquals("cinema crop", 1080, VideoModePlanning.videoFrameQualityHeight(1920, 800))
        assertEquals("upright", 1080, VideoModePlanning.videoFrameQualityHeight(800, 1920))
        assertEquals(1080, VideoModePlanning.videoFrameQualityHeight(1440, 1080))
        assertEquals(720, VideoModePlanning.videoFrameQualityHeight(1280, 720))
        assertEquals(2160, VideoModePlanning.videoFrameQualityHeight(3840, 2160))
        assertEquals(480, VideoModePlanning.videoFrameQualityHeight(854, 480))
        assertEquals(360, VideoModePlanning.videoFrameQualityHeight(640, 360))
        assertEquals(144, VideoModePlanning.videoFrameQualityHeight(256, 144))
        assertEquals("no frame yet", 0, VideoModePlanning.videoFrameQualityHeight(0, 720))
        assertEquals(0, VideoModePlanning.videoFrameQualityHeight(1280, 0))
    }

    @Test
    fun `the button and the menu name the heights 4K, 2K, FullHD, HD, else in p`() {
        assertEquals("4K", VideoModePlanning.videoQualityName(2160))
        assertEquals("2K", VideoModePlanning.videoQualityName(1440))
        assertEquals("FullHD", VideoModePlanning.videoQualityName(1080))
        assertEquals("HD", VideoModePlanning.videoQualityName(720))
        assertEquals("480p", VideoModePlanning.videoQualityName(480))
        assertEquals("360p", VideoModePlanning.videoQualityName(360))
        assertEquals("144p", VideoModePlanning.videoQualityName(144))
    }

    @Test
    fun `the phone asks the chosen or Auto height, a chosen one alone is served from disk, the TV keeps its own`() {
        val coordinator = main("playback/VideoModeCoordinator.kt")
        assertTrue(coordinator.contains("get() = if (iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) bandwidthAwareVideoHeight() else phoneVideoHeight()"))
        assertTrue(
            coordinator.contains(
                "return VideoModePlanning.phoneVideoHeight(\n" +
                    "            chosenPhoneVideoHeight(), estimate, activeLinkMetered(), service.dataSaverEnabled, defaultDisplayShortSidePx(),\n" +
                    "            phoneMaxVideoDim(),\n" +
                    "        )",
            ),
        )
        assertTrue(coordinator.contains("private fun chosenPhoneVideoHeight(): Int = chosenVideoHeight ?: service.dataStore.getNonBlocking(VideoQualityHeightKey, 0)"))
        // Only a height the user chose filters the disk copies, and never on the TV, offline-only or with the data saver.
        assertTrue(
            coordinator.contains(
                "val chosenHeightOnly = if (wouldShowVideo && !snapshot.offlineOnly && !service.dataSaverEnabled &&\n" +
                    "            !iad1tya.echo.music.utils.DeviceForm.isTelevision(service) && chosenPhoneVideoHeight() > 0\n" +
                    "        ) {",
            ),
        )
        assertTrue(coordinator.contains("val resolvedHeight = phoneResolvedHeights[id]?.takeIf { it.first == chosenHeightOnly }?.second"))
        // A pick is kept for every video and reloads the one on screen, which stays if the reload finds nothing.
        val pick = coordinator.substringAfter("fun setVideoQuality(height: Int) {").substringBefore("\n    }\n")
        assertTrue(pick.contains("videoQualityStamp++"))
        assertTrue(pick.contains("MusicService.videoUrlCache.clear()"))
        assertTrue(pick.contains("service.dataStore.edit { it[VideoQualityHeightKey] = height }"))
        assertTrue(pick.contains("val keep = !service._videoUrl.value.isNullOrEmpty()"))
        assertTrue(pick.contains("applyVideoToCurrent(swapGeneration = videoSwapGeneration.incrementAndGet(), forceExplicit = true, keepVideoOnFailure = keep)"))
        // The saved choice keeps its key (a renamed key loses the user's setting).
        assertTrue(main("constants/PreferenceKeys.kt").contains("val VideoQualityHeightKey = intPreferencesKey(\"videoQualityHeight\")"))
        // The menu's rows and the button's name come from these functions.
        val sheet = main("ui/newui/AuraVideoQuality.kt")
        assertTrue(sheet.contains("VideoModePlanning.videoQualityChoices(YTPlayerUtils.availableVideoHeights(videoId), playerConnection.phoneMaxVideoDim())"))
        assertTrue(sheet.contains("if (height != chosen) playerConnection.setVideoQuality(height)"))
        assertTrue(sheet.contains("text = VideoModePlanning.videoQualityName(videoHeight),"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("videoQualityHeight = VideoModePlanning.videoFrameQualityHeight(videoSize.width, videoSize.height)"))
    }
}

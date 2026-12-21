package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1840 (owner 2026-12-21, «verifica si se puede acelerar la descarga de los videos», «que las descargas de los
 * mp3 estén aceleradas también», then «varias conexiones a la vez para lo que no está en el teléfono»): what is already on the
 * phone is copied, never fetched again (a watched video, an exported song), and what is not is fetched over three connections,
 * one where a download must stay light.
 */
class FasterDownloadsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val id = "dQw4w9WgXcQ"
    private fun videoKey(itag: Int) = "yt-stream-yt-video-$id-$itag"

    @Test
    fun `a watched video is adopted only as an H264 video-only copy no worse than the network would bring`() {
        // 720p H.264 on Wi-Fi: adopted.
        assertEquals(videoKey(136), ListenCacheAdoption.pickVideoKey(listOf(videoKey(136)), id, minHeight = 720))
        // The tallest wins.
        assertEquals(videoKey(137), ListenCacheAdoption.pickVideoKey(listOf(videoKey(136), videoKey(137)), id, minHeight = 720))
        // Below the network cap: the network download would be better.
        assertNull(ListenCacheAdoption.pickVideoKey(listOf(videoKey(135)), id, minHeight = 720))
        assertEquals(videoKey(134), ListenCacheAdoption.pickVideoKey(listOf(videoKey(134)), id, minHeight = 360))
        // The merged audio under the same prefix, a muxed copy (it carries its own sound) and VP9/AV1: never.
        assertNull(ListenCacheAdoption.pickVideoKey(listOf(videoKey(251), videoKey(140)), id, minHeight = 360))
        assertNull(ListenCacheAdoption.pickVideoKey(listOf(videoKey(22), videoKey(18)), id, minHeight = 360))
        assertNull(ListenCacheAdoption.pickVideoKey(listOf(videoKey(247), videoKey(398)), id, minHeight = 360))
        // Another song's video or the song's audio listen key: never.
        assertNull(ListenCacheAdoption.pickVideoKey(listOf("yt-stream-yt-video-otherSong12-137", "yt-stream-$id-251"), id, minHeight = 360))
    }

    @Test
    fun `every companion video download goes through the adoption, which keeps the guest note and undoes a failed enqueue`() {
        val actions = main("playback/SongDownloadActions.kt")
        assertTrue(actions.contains("downloadUtil.enqueueVideoReusingListenCopy(songId, send)"))
        val util = main("playback/DownloadUtil.kt")
        val reuse = util.substringAfter("fun enqueueVideoReusingListenCopy(").substringBefore("\n    }\n")
        assertTrue("no copy: the enqueue of before, at once", reuse.contains("if (!hasCopy) {\n            enqueue()\n            return"))
        assertTrue(reuse.indexOf("noteGuestDownload(videoKey)") in 0 until reuse.indexOf("ListenCacheAdoption.adoptVideo("))
        assertTrue(reuse.contains("if (adopted && downloads.value[videoKey] == null) runCatching { downloadCache.removeResource(videoKey) }"))
        // The audio adoption of row 505 is untouched (its own guard tests read the same text).
        val adoption = main("playback/ListenCacheAdoption.kt")
        assertTrue(adoption.contains(".setKey(songId)") && adoption.contains("rollback(downloadCache, songId)"))
    }

    @Test
    fun `an export copies a song already on the phone, never a lower quality, and resolves in parallel`() {
        val svc = main("playback/AudioExportService.kt")
        assertTrue(svc.contains("private val EXPORT_CACHE_ITAGS = listOf(774, 251, 141)"))
        assertTrue(svc.contains("private val EXPORT_CACHE_LOW_ITAGS = setOf(139, 140, 171, 249, 250, 599, 600)"))
        assertTrue(svc.contains("if (downloadItag !in EXPORT_CACHE_LOW_ITAGS && OfflineIntegrity.isFullyOnDisk(downloadCache, songId))"))
        assertTrue("cache-only reader", svc.contains("val reader = CacheDataSource(cache, null, 0)"))
        val song = svc.substringAfter("private suspend fun exportSong(").substringBefore("private fun finishJob(")
        assertTrue("the resolve still brings the library row and the cover when they are missing",
            song.contains("if (dbSong != null && knownArtworkUrl != null && copyCompleteAudioCopy(songId, tempSourceFile))"))
        assertTrue("the year lookup runs next to the download", song.indexOf("val yearJob = async(Dispatchers.IO)") in 0 until song.indexOf("val audioJob = async(Dispatchers.IO)"))
        val video = svc.substringAfter("private suspend fun exportVideo(").substringBefore("private suspend fun exportSong(")
        assertTrue(video.contains("val audioUrlJob = async(Dispatchers.IO)") && video.contains("val videoUrlJob = async(Dispatchers.IO)"))
    }

    @Test
    fun `offline downloads use three connections, one where they must stay light, and never re-fetch what is on disk`() {
        val util = main("playback/DownloadUtil.kt")
        assertTrue(util.contains("ParallelDownloaderFactory(\n                CacheDataSource.Factory().setCache(downloadCache).setUpstreamDataSourceFactory(dataSourceFactory),"))
        val parts = util.substringAfter("private fun downloadParts(): Int {").substringBefore("\n    }\n")
        assertTrue("rows 395/1380", parts.contains("if (tier == DeviceTier.ULTRA || tier == DeviceTier.LOW) return 1"))
        assertTrue("row 1715", parts.contains("if (playingNowId != null && runCatching { iad1tya.echo.music.echomusic.isBluetoothHeadphoneConnected(appContext) }.getOrDefault(true)) return 1"))
        assertTrue(parts.contains("return 3"))
        assertTrue("an expiry TIME", util.contains("songUrlCache[mediaId] = streamUrl to (System.currentTimeMillis() + playbackData.streamExpiresInSeconds * 1000L)"))
        assertTrue("each attempt resolves afresh", util.contains("onAttemptStart = { key -> songUrlCache.remove(key) },"))

        val dl = main("playback/ParallelProgressiveDownloader.kt")
        val download = dl.substringAfter("override fun download(progressListener: Downloader.ProgressListener?) {").substringBefore("\n    }\n")
        val onDisk = download.indexOf("if (key != null && cache != null && storedLength > 0 && cache.isCached(key, 0, storedLength)) {")
        assertTrue("rows 505/1715: complete on disk goes straight to Media3, before any resolve or probe",
            onDisk in 0 until download.indexOf("onAttemptStart(key)") && onDisk < download.indexOf("probeLength(uri, key)"))
        assertTrue("row 893: cloud keeps one connection", download.contains("!iad1tya.echo.music.cloud.CloudSongIds.isCloud(key)"))
        assertTrue("a resumed file the fresh stream does not confirm stays sequential", download.contains("(stored == null || stored == probed)"))
        assertTrue("a part never reads outside its range", dl.contains("RangeGuardDataSource(upstreamFactory.createDataSource(), start + size)"))
        assertTrue("parts are waited for on cancel", dl.contains("private fun stopAndWait(futures: List<Future<*>>)"))
        assertTrue("the budget is re-checked mid-download", dl.contains("if (parts() <= 1) {"))
        assertTrue("a failed resolve is not resolved again by the sequential pass", dl.contains("if (!isResolved(key)) throw e"))
    }
}

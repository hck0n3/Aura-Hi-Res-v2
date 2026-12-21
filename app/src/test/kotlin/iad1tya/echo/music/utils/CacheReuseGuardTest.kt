package iad1tya.echo.music.utils

import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import iad1tya.echo.music.utils.coil.CoverRenditions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1960-1963 (owner 2026-12-21: «que las portadas que ya existen en caché sean reutilizadas en todo el reproductor para no
 * consumir más datos, al igual que las canciones o vídeos»): what is already on disk is never downloaded again.
 */
class CacheReuseGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun src(path: String) = File(root, path).also { assertTrue("$path se movió — actualiza este test", it.isFile) }.readText()
    private fun main(path: String) = src("app/src/main/kotlin/com/music/echo/$path")

    private val raw = "https://lh3.googleusercontent.com/AbC-w12_x=w226-h226-l90-rj"

    @Test
    fun `a list cover is served by the player's larger file, the smallest one first`() {
        val list = raw.resize(544, 544)
        val standIns = CoverRenditions.standIns(list, exactSize = false)
        assertFalse("the request itself goes the normal way", list in standIns)
        assertTrue(raw.resize(1200, 1200) in standIns)
        assertTrue(raw.resizePlayerCover(1200) in standIns)
        assertTrue(raw.resizePlayerCover(2048) in standIns)
        assertTrue(standIns.indexOf(raw.resize(1200, 1200)) < standIns.indexOf(raw.resizePlayerCover(2048)))
    }

    @Test
    fun `a screen's raw size is served by the list file`() {
        assertTrue(raw.resize(544, 544) in CoverRenditions.standIns(raw, exactSize = false))
    }

    @Test
    fun `a smaller or lower-quality file never stands in for the player's cover`() {
        assertEquals(listOf(raw.resizePlayerCover(2048)), CoverRenditions.standIns(raw.resizePlayerCover(1200), exactSize = false))
        assertEquals(emptyList<String>(), CoverRenditions.standIns(raw.resizePlayerCover(2048), exactSize = false))
        assertEquals("decoded whole: nothing above 1200 px", emptyList<String>(), CoverRenditions.standIns(raw.resizePlayerCover(1200), exactSize = true))
        assertEquals(listOf(raw.resizePlayerCover(1200)), CoverRenditions.standIns(raw.resize(1200, 1200), exactSize = true))
        assertEquals(
            "the player under Data Saver asks for the list file whole",
            listOf(raw.resize(1200, 1200), raw.resizePlayerCover(1200)),
            CoverRenditions.standIns(raw.resize(544, 544), exactSize = true).filter { it.contains("=w1200") },
        )
        assertFalse(raw.resizePlayerCover(2048) in CoverRenditions.standIns(raw.resize(544, 544), exactSize = true))
    }

    @Test
    fun `the prewarm and the download ask for the list file at its own size, so any larger file serves them`() {
        val prewarm = main("ui/player/Thumbnail.kt").substringAfter("val listUri = artworkUri.listCoverUrl()").substringBefore("var showSeekEffect")
        assertTrue(prewarm.contains(".size(COVER_LIST_BUCKET)"))
        assertTrue("the player's cover is not cut to it", prewarm.contains(".data(coverUri).size(coil3.size.Size.ORIGINAL)"))
        assertTrue(main("playback/DownloadUtil.kt").substringAfter(".data(url.listCoverUrl())").substringBefore(".build()").contains(".size(COVER_LIST_BUCKET)"))
    }

    @Test
    fun `clearing the image cache keeps one file that shows a downloaded song's cover offline`() {
        val list = raw.resize(544, 544)
        val large = raw.resizePlayerCover(1200)
        assertEquals("the larger file stood in for it", listOf(raw, large), ImageCacheCleaner.offlineKeys(raw) { it == large })
        assertEquals("the list file is enough", listOf(raw, list), ImageCacheCleaner.offlineKeys(raw) { it == list || it == large })
        assertEquals(listOf(raw), ImageCacheCleaner.offlineKeys(raw) { false })
    }

    @Test
    fun `an exported song's cover comes from the app's image cache`() {
        val cover = main("playback/AudioExportService.kt").substringAfter("private suspend fun prepareJpegCover(").substringBefore("companion object")
        assertTrue(cover.contains("applicationContext.imageLoader.execute(request)"))
        assertFalse("the bitmap is shared with the memory cache", cover.contains("recycle()"))
        assertFalse(cover.contains("httpClient"))
    }

    @Test
    fun `an image whose other sizes are another picture or unknown is left alone`() {
        for (url in listOf(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
            "https://yt3.ggpht.com/abc=s176-c-k-c0x00ffffff-no-rj",
            "https://yt3.googleusercontent.com/abc=s576",
            "https://lh3.googleusercontent.com/abc=w1200-h544-p-l90-rj",
            "https://i.scdn.co/image/abc",
            "localaudioart://a/abc",
        )) assertEquals(url, emptyList<String>(), CoverRenditions.standIns(url, exactSize = false))
    }

    @Test
    fun `the app's loader looks on disk first and downloads a cover asked twice at once only once`() {
        val loader = main("App.kt").substringAfter("override fun newImageLoader(").substringBefore("companion object {")
        val lookup = loader.indexOf("add(iad1tya.echo.music.utils.coil.CachedCoverFetcher.Factory(network))")
        assertTrue(lookup in 0 until loader.indexOf("add(network)"))
        assertTrue(loader.contains("concurrentRequestStrategy = { coil3.network.DeDupeConcurrentRequestStrategy() }"))
        val fetcher = main("utils/coil/CachedCoverFetcher.kt")
        assertTrue("a stand-in is never downloaded", fetcher.contains("options.copy(networkCachePolicy = CachePolicy.DISABLED)"))
        assertTrue(fetcher.contains("if (onDisk(url)) return null"))
    }

    @Test
    fun `the recognizer's cover goes through the app's loader`() {
        val service = main("recognition/RecognitionForegroundService.kt")
        assertTrue(service.contains("applicationContext.imageLoader.execute(request)"))
        assertFalse(service.contains("openConnection"))
    }

    @Test
    fun `the audio half of video mode is the song's own cache entry`() {
        val resolver = main("playback/StreamResolution.kt")
        val factory = resolver.substringAfter("internal fun MusicService.createDataSourceFactory(): DataSource.Factory {")
        val keyed = factory.indexOf("val dataSpec = songAudioSpec(requested, mediaId)")
        assertTrue("before any cache is read", keyed in 0 until factory.indexOf("downloadCache.getContentMetadata(mediaId)"))
        assertEquals("only to read the key and choose the entry", 2, Regex("""\brequested[.,]""").findAll(factory.substringBefore("var shouldBypassCache")).count())
        val spec = resolver.substringAfter("private fun MusicService.songAudioSpec(").substringBefore("\n}\n")
        assertTrue(spec.contains("if (requested.key?.startsWith(\"yt-video-\") != true) return requested"))
        assertTrue("an older complete copy is not thrown away", spec.contains("if (older && fullyCachedListenUri(mediaId, null) == null) return requested"))
        assertTrue(spec.contains("return audioKeyed(requested, mediaId)"))
    }

    @Test
    fun `a preview reads a complete copy on disk before resolving, and never writes or downloads through it`() {
        val controller = main("ui/screens/playlist/SongPreviewController.kt")
        val start = controller.substringAfter("private fun start(videoId: String) {").substringBefore("private fun startFromNetwork(")
        assertTrue(start.indexOf("cachedSource(videoId)") in 0 until start.indexOf("startFromNetwork(videoId)"))
        assertFalse(start.contains("playerResponseForPlayback"))
        assertTrue(controller.contains("cachedSource = { id -> playerConnection?.service?.cachedPreviewSource(id) }"))
        val source = main("playback/CachedPreviewSource.kt")
        assertEquals("only complete copies", 2, Regex("""OfflineIntegrity\.isFullyOnDisk\(""").findAll(source).count())
        assertTrue(
            "an older lossless copy under the bare id counts too, as in a full replay",
            source.contains("(StreamCacheKeys.keysOf(playerCache.keys, songId) + songId)\n        .firstOrNull { OfflineIntegrity.isFullyOnDisk(playerCache, it) }"),
        )
        assertFalse(source.contains("setUpstreamDataSourceFactory"))
    }

    @Test
    fun `the animated covers never travel in a cloud backup or a device transfer`() {
        val exclude = Regex("""domain="file"\s+path="\./canvas_video" />""")
        assertEquals(1, exclude.findAll(src("app/src/main/res/xml/backup_rules.xml")).count())
        assertEquals(2, exclude.findAll(src("app/src/main/res/xml/data_extraction_rules.xml")).count())
    }
}

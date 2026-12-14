package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.player.playerCoverUrl
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.ui.utils.resize
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 989 — owner 2026-12-06 («las portadas cargadas guardarlas en caché para no volver a gastar más datos»). Each song's
 * cover used to cost three files on a phone: the 544 px list one (mini player, queue, notification), the 1200 px player one at
 * quality 95, and a 1200 px one at quality 90 that nothing showed — read only by the colours, the dynamic theme and the widget,
 * and prewarmed for five songs. Everything that needs only a small bitmap of the song playing now reads the list file, and the
 * prewarm asks only for files something shows.
 */
class CoverOnceGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val art = "https://lh3.googleusercontent.com/abc123=w1200-h1200-p-l90-rj"
    private val video = "https://i.ytimg.com/vi/x/sddefault.jpg"

    @Test
    fun `the list rendition is the very file the notification, the mini player and the Data Saver cover ask for`() {
        assertEquals("https://lh3.googleusercontent.com/abc123=w544-h544-p-l90-rj", art.listCoverUrl())
        for (url in listOf(art, video)) {
            assertEquals("notification (CoilBitmapLoader, 384 px decode)", url.resize(384, 384), url.listCoverUrl())
            assertEquals("mini player and queue (decodeTo = 128)", url.resize(128, 128), url.listCoverUrl())
        }
        assertEquals(playerCoverUrl(art, dataSaver = true, lean = false, windowMinSidePx = 1080f), art.listCoverUrl())
        // Never the player's own file: the player cover keeps its quality.
        assertTrue(playerCoverUrl(art, dataSaver = false, lean = false, windowMinSidePx = 1080f).endsWith("=w1200-h1200-p-l95-rj"))
    }

    @Test
    fun `the notification still asks for the list bucket at 384 px`() {
        val loader = main("utils/CoilBitmapLoader.kt")
        assertTrue(loader.contains("const val MAX_ARTWORK_PX = 384"))
        assertTrue(loader.contains("s.resize(MAX_ARTWORK_PX, MAX_ARTWORK_PX)"))
        assertTrue(main("ui/utils/YouTubeUtils.kt").contains("fun String.listCoverUrl(): String = resize(COVER_LIST_BUCKET, COVER_LIST_BUCKET)"))
    }

    @Test
    fun `the prewarm asks for the list file and the player file, never the unused 1200 px one`() {
        val thumb = main("ui/player/Thumbnail.kt")
        val prewarm = thumb.substringAfter("LaunchedEffect(mediaItems, currentMediaIndex, coverWindowPx, dataSaverForCover, hidePlayerThumbnail) {")
            .substringBefore("\n    }\n")
        assertTrue(prewarm.contains("prewarmIndices(mediaItems.size, currentMediaIndex, if (dataSaverForCover) 0 else PREWARM_AHEAD)"))
        assertTrue(prewarm.contains("val listUri = artworkUri.listCoverUrl()"))
        assertTrue(prewarm.contains(".data(listUri)"))
        assertTrue(prewarm.contains("val coverUri = playerCoverUrl(artworkUri, dataSaverForCover, iad1tya.echo.music.utils.LeanMode.isOn(), coverWindowPx)"))
        assertTrue(prewarm.contains("if (i != currentMediaIndex && !hidePlayerThumbnail && !dataSaverForCover && coverUri != listUri) {"))
        assertFalse(prewarm.contains("resize(1200, 1200)"))
        // The cover itself is untouched.
        assertTrue(thumb.contains("artworkUri = artworkUriToUse?.let { playerCoverUrl(it, dataSaverForCover, lean, coverWindowPx) },"))
    }

    @Test
    fun `the colours, the theme, the widget and the 56 dp lyrics covers read the list file of the song playing`() {
        assertTrue(main("ui/newui/AuraBloom.kt").contains("metadata?.takeIf { it.id == mediaId }?.thumbnailUrl?.listCoverUrl()"))
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("val thumbnailUrl = focus?.url ?: nowPlaying?.thumbnailUrl?.listCoverUrl()"))
        assertTrue(palette.contains("val url = upcoming.thumbnailUrl?.listCoverUrl()"))
        assertTrue(main("ui/tv/TvDesign.kt").contains("rememberTvTint(metadata?.id, metadata?.thumbnailUrl?.listCoverUrl())"))
        assertTrue(main("MainActivity.kt").contains(".data(song.thumbnailUrl.listCoverUrl())"))
        assertTrue(main("playback/MusicService.kt").contains("artworkUri = song?.thumbnailUrl?.listCoverUrl(),"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("model = mediaMetadata?.thumbnailUrl?.listCoverUrl(),"))
        assertTrue(main("ui/newui/AuraLyricsScreen.kt").contains("model = meta.thumbnailUrl?.listCoverUrl(),"))
        assertTrue(main("widget/PlaylistWidgetManager.kt").contains("?.let { loadBitmap(auraSpotifyMosaicFirst(it).listCoverUrl(), 180, listArt = item.listArt) }"))
        assertTrue(main("ui/menu/YouTubePlaylistMenu.kt").contains("model = song.thumbnailUrl?.listCoverUrl(),"))
    }

    @Test
    fun `the blurred player grounds read the list file too`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val ground = player.substringAfter("internal fun rememberAuraGround(").substringBefore("val motion = ")
        assertTrue(ground.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }\n        ?.listCoverUrl()"))
        assertTrue(player.substringAfter("private fun AuraCoverGround(").substringBefore("private fun AuraCoverGroundImage(").contains(".data(url)"))
    }

    @Test
    fun `a download pre-caches the list file the offline colours, theme and widget read`() {
        val download = main("playback/DownloadUtil.kt")
        assertTrue(download.contains(".data(url.listCoverUrl())"))
    }
}

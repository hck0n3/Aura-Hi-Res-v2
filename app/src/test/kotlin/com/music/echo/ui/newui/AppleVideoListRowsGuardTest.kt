package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.tv.TvTrackThumbSize
import iad1tya.echo.music.ui.tv.TvTrackVideoThumbWidth
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 957 (owner 2026-12-05): «En algunas listas en las que Aura solo tiene vídeos se ve horrible cómo se ven los vídeos;
 * quiero que los muestre como los muestra Apple Music. Si hay música y vídeo en una sola lista también al estilo de Apple
 * Music». A video of a list is a row like a song's — a 16:9 thumbnail as tall as the song's cover, title, artist, duration,
 * ⋯ — never a full-width poster nor a square crop of YouTube's 4:3 frame. Phone and TV.
 */
class AppleVideoListRowsGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a video's thumbnail is 16 by 9 and as tall as a song's cover`() {
        assertEquals(1f, auraAppleArtworkRatio(false), 0f)
        assertEquals(16f / 9f, auraAppleArtworkRatio(true), 0f)
        assertEquals(50f, auraAppleArtworkWidth(false).value, 0f)
        assertEquals(50f, auraAppleArtworkWidth(true).value / auraAppleArtworkRatio(true), 0.01f)
        // The hairline starts at the text: after the row's own artwork, or after the slot every row of the list keeps.
        assertEquals(AuraAppleCoverDividerInset, auraAppleDividerInset(false, null))
        assertEquals(AuraAppleVideoArtworkWidth + AuraSpacing.RowInner, auraAppleDividerInset(true, null))
        assertEquals(AuraAppleVideoArtworkWidth + AuraSpacing.RowInner, auraAppleDividerInset(false, AuraAppleVideoArtworkWidth))
        // TV: the same rule on the track row's cover.
        assertEquals(TvTrackThumbSize.value, TvTrackVideoThumbWidth.value / (16f / 9f), 0.01f)
        assertTrue(50.dp < AuraAppleVideoArtworkWidth)
    }

    @Test
    fun `no list draws its videos as full-width posters any more`() {
        for (path in listOf("ui/newui/AuraOnlinePlaylistScreen.kt", "ui/newui/AuraCollectionScreens.kt")) {
            assertFalse(path, main(path).contains("AuraPosterCard("))
        }
        // The card itself stays: the «ver todo» grids of an artist and of a section still use it.
        assertTrue(main("ui/newui/AuraContent.kt").contains("fun AuraPosterCard("))
        assertTrue(main("ui/newui/AuraAlbumGridScreens.kt").contains("AuraPosterCard("))
        assertTrue(main("ui/newui/AuraArtistItemsScreen.kt").contains("AuraPosterCard("))
    }

    @Test
    fun `every list row takes the video's shape, and the wide columns line up`() {
        val row = main("ui/newui/AuraContent.kt").substringAfter("fun AuraSongRow(").substringBefore("fun AuraSongPages(")
        assertTrue(row.contains("artworkSlotWidth: Dp? = null,"))
        assertTrue(row.contains("modifier = (artworkSlotWidth?.let { Modifier.padding(end = maxOf(it - artworkSize, 0.dp)) } ?: Modifier).then(artworkModifier),"))
        for ((path, isVideo) in listOf(
            "ui/newui/AuraOnlinePlaylistScreen.kt" to "songItem.isVideoSong",
            "ui/newui/AuraLocalPlaylistScreen.kt" to "song.song.song.isVideo",
            "ui/newui/AuraLocalPlaylistScreen.kt" to "song.song.isVideo",
            "ui/newui/AuraCollectionScreens.kt" to "videoRow",
            "ui/newui/AuraExternalListScreen.kt" to "song.isVideoSong",
        )) {
            val src = main(path)
            assertTrue("$path: $isVideo", src.contains("artworkSize = auraAppleArtworkWidth($isVideo),"))
            assertTrue("$path: $isVideo", src.contains("artworkRatio = auraAppleArtworkRatio($isVideo),"))
            assertTrue("$path: $isVideo", src.contains("dividerInset = auraAppleDividerInset($isVideo, "))
        }
        // The lists with columns keep one artwork slot on every row when one of them is a video.
        for (path in listOf(
            "ui/newui/AuraOnlinePlaylistScreen.kt", "ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraCollectionScreens.kt",
            "ui/newui/AuraExternalListScreen.kt",
        )) {
            val src = main(path)
            assertTrue(path, src.contains("val artworkSlot = rememberAuraAppleArtworkSlot("))
            assertTrue(path, src.contains("artworkSlotWidth = artworkSlot,"))
        }
    }

    @Test
    fun `a video row keeps everything a song row has, and the lists of videos still open in video mode`() {
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        // One row for songs and videos: duration, ⋯, the like / add-to-list swipe (row 506), the queue swipe (row 348).
        assertEquals(1, Regex("""AuraSongRow\(""").findAll(online).count())
        assertTrue(online.contains("AuraLibrarySwipeActionsBox("))
        assertTrue(online.contains("durationLabel = auraAppleDurationLabel(songItem.duration),"))
        assertTrue(online.contains("onMenuClick = if (inSelectMode || blocked) null else {"))
        assertTrue(online.contains("if (videoPlaylist && !inSelectMode) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)"))
        // «Vídeos exportados»: the same tap (the list shown, in video mode), long press = its menu, no other actions (row 235).
        val collections = main("ui/newui/AuraCollectionScreens.kt")
        assertTrue(collections.contains("val videoRow = videoPosterLayout || song.song.isVideo"))
        assertTrue(collections.contains("if (videoPosterLayout) { ActionLog.tap(ActionId.COLL_VIDEO); playFromFiltered(); return@click }"))
        assertTrue(collections.contains("ActionLog.tap(ActionId.COLL_VIDEO_MENU)"))
        assertTrue(collections.contains("if (inSelectMode) onCheckedChange(!selected) else onSongMenu(song)"))
        assertTrue(collections.contains("enabled = !inSelectMode && !videoPosterLayout,"))
        assertTrue(collections.contains("swipeMediaItem = song.toMediaItem().takeIf { !inSelectMode && !videoPosterLayout },"))
        assertEquals(2, Regex(Regex.escape("if (videoPosterLayout) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)")).findAll(collections).count())
    }

    @Test
    fun `the TV list pages draw a video's row with its 16 by 9 thumbnail`() {
        val col = main("ui/tv/TvCollectionScreens.kt")
        val row = col.substringAfter("internal fun TvTrackRow(").substringBefore("private fun LazyListScope.tvRelatedShelf(")
        assertTrue(row.contains("video: Boolean = false,"))
        assertTrue(row.contains("size = TvTrackVideoThumbWidth, seed = seed, shape = RoundedCornerShape(4.dp), decodeTo = 160, ratio = 16f / 9f)"))
        // A song keeps Spotify's 62 dp cover (TvSpotifySizesGuardTest).
        assertTrue(row.contains("size = TvTrackThumbSize, seed = seed, shape = RoundedCornerShape(4.dp), decodeTo = 160)"))
        assertTrue(col.contains("video = song.isVideoSong,"))
        assertTrue(col.contains("video = song.song.song.isVideo,"))
        assertTrue(col.contains("video = videos || song.song.isVideo,"))
        assertTrue(main("ui/tv/TvArtistItemsScreen.kt").contains("video = song.isVideoSong,"))
        assertTrue(main("ui/tv/TvDesign.kt").contains("internal val TvTrackVideoThumbWidth: Dp = TvTrackThumbSize * (16f / 9f)"))
    }
}

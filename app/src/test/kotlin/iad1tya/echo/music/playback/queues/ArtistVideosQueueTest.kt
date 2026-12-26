package iad1tya.echo.music.playback.queues

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2302 (owner 2026-12-26, TV): «si entro al apartado de videos del artista y reproduzco uno, la cola tiene que seguir con ese
 * apartado». A video of the artist page's videos shelf, or of its grid, started that video's radio.
 */
class ArtistVideosQueueTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun video(id: String, title: String = id, unavailable: Boolean = false) = SongItem(
        id = id, title = title, artists = listOf(Artist("Artist", "UC1")), musicVideoType = "MUSIC_VIDEO_TYPE_OMV", thumbnail = "",
        unavailable = unavailable,
    )

    private fun ids(songs: List<SongItem>) = songs.map { it.id }

    @Test
    fun `row 2302 - the queue is the section as shown, then the rest of its list, each video once`() {
        val shown = listOf(video("a"), video("b"), video("c"))
        val list = listOf(video("b"), video("a"), video("d"), video("e"))
        assertEquals(listOf("a", "b", "c", "d", "e"), ids(ArtistVideosQueue.sectionVideos(shown, shown[1], list)))
    }

    @Test
    fun `row 2302 - without the list the section shown still goes on`() {
        val shown = listOf(video("a"), video("b"), video("c"))
        assertEquals(listOf("a", "b", "c"), ids(ArtistVideosQueue.sectionVideos(shown, shown[0], emptyList())))
    }

    @Test
    fun `row 2302 - the rest keeps the rules of the see-all page and the picked video is always there`() {
        val list = listOf(video("l", "Song (Lyric Video)"), video("u", unavailable = true), video("d"))
        assertEquals(listOf("x", "a", "d"), ids(ArtistVideosQueue.sectionVideos(listOf(video("a")), video("x"), list)))
    }

    @Test
    fun `row 2302 - the TV's videos shelves and grids start that queue, never the radio of the video`() {
        val pick = main("ui/tv/TvVideoPick.kt")
        assertTrue(pick.contains("playerConnection.playQueue(ArtistVideosQueue(title, section.filterIsInstance<SongItem>(), video, more))"))
        val page = main("ui/tv/TvArtistScreen.kt")
        assertTrue(page.contains("if (yt is SongItem && ArtistMusicVideos.isVideosShelf(section.title, section.items)) {"))
        assertTrue(page.contains("scope, playerConnection, section.title, shelf.all, section.moreEndpoint,"))
        val grid = main("ui/tv/TvArtistItemsScreen.kt").substringAfter("internal fun TvArtistSectionGridScreen(")
        assertTrue(grid.contains("if (item is SongItem && ArtistMusicVideos.isVideosShelf(section.title, items)) {"))
        assertTrue(grid.contains("tvPlayArtistVideo(scope, playerConnection, section.title, items, null, section.musicVideos, item)"))
        // The picked video starts at once; its section lands around it.
        val queue = main("playback/queues/ArtistVideosQueue.kt")
        assertTrue(queue.contains("override val preloadItem: MediaMetadata = video.toMediaMetadata()"))
        assertFalse(queue.contains("YouTube.next("))
    }
}

package iad1tya.echo.music.ui.screens.artist

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Registry row 1783 (owner 2026-12-22: «solo videos oficiales, no quiero nada de video lyrics, ni otros videos que no sean oficiales»):
 * every road the artist's videos take to the screen goes through [ArtistMusicVideos.isOfficialVideo] — the behaviour itself is pinned
 * by ArtistMusicVideosTest.
 */
class OfficialVideosGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the page's shelves, the full lists, the built shelf and the search pages keep only music videos`() {
        val videos = main("ui/screens/artist/ArtistMusicVideos.kt")
        assertTrue(videos.contains("val sections = officialShelves(sections)"))
        assertTrue(videos.contains("val apple = apple.filter(::isOfficialVideo)"))
        assertTrue(videos.contains("if (song.musicVideoType == MUSIC_VIDEO_TYPE_UGC) return false"))
        assertTrue(main("viewmodels/ArtistItemsViewModel.kt").contains("officialVideosOnly(distinctReleases("))
        assertTrue(main("viewmodels/ArtistViewModel.kt").contains("iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.isOfficialVideo(v)"))
        assertTrue("no playlist of lyric videos either", videos.contains("withoutLyricsLists(if (isVideosShelf(section.title, section.items))"))
        assertTrue(main("viewmodels/ArtistItemsViewModel.kt").contains("val (releases, others) = baseItems.filterIsInstance<AlbumItem>().partition { ArtistHomonyms.judgedRelease(shelf, it) }"))
        assertTrue(main("ui/screens/artist/ArtistAlbumsGridScreen.kt").contains("v.isVideoSong && ArtistMusicVideos.isOfficialVideo(v) &&"))
    }
}

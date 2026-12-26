package iad1tya.echo.music.dislike

import com.music.innertube.models.Album
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2292 (owner 2026-12-26: «cuando le dé no recomendar lo quite de todos lados… que no quede rastro», except the search). */
class NotRecommendedTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val hidden = NotRecommended(
        artists = setOf("UCgone"),
        artistNames = setOf("gone"),
        albums = setOf("MPREgone"),
        playlists = setOf("PLgone"),
    )

    private fun song(id: String, artist: Artist, album: Album? = null) =
        SongItem(id = id, title = id, artists = listOf(artist), album = album, thumbnail = "")

    @Test
    fun `an artist goes by channel, and by name only without one`() {
        assertTrue(hidden.hidesArtist("UCgone", "Any"))
        assertTrue(hidden.hidesArtist(null, " Gone "))
        assertTrue(hidden.hidesArtist("LAlocal", "GONE"))
        assertFalse("a namesake with a channel of its own stays", hidden.hidesArtist("UCother", "Gone"))
        assertFalse(hidden.hidesArtist(null, null))
    }

    @Test
    fun `songs, albums, playlists and pins of what is hidden go, and nothing else`() {
        val kept = song("kept", Artist("Kept", "UCkept"))
        val byArtist = song("a", Artist("Gone", "UCgone"))
        val byAlbum = song("b", Artist("Kept", "UCkept"), Album("Gone", "MPREgone"))
        assertEquals(listOf(kept), hidden.without(listOf(byArtist, kept, byAlbum)) { hides(it) })
        assertTrue(hidden.hides(AlbumItem(browseId = "MPREx", playlistId = "x", title = "x", artists = listOf(Artist("Gone", "UCgone")), thumbnail = "")))
        assertTrue(hidden.hides(PlaylistItem("PLgone", "x", null, null, null, null, null, null)))
        assertTrue(hidden.hides(LibraryPin(LibraryPinKind.PLAYLIST, "PLgone", "x")))
        assertFalse(hidden.hides(LibraryPin(LibraryPinKind.ALBUM, "MPREx", "x", subtitle = "Kept")))
    }

    @Test
    fun `nothing hidden gives the same list, and a page opened on purpose is never emptied`() {
        val gone = listOf(song("a", Artist("Gone", "UCgone")))
        assertSame(gone, NotRecommended().without(gone) { hides(it) })
        assertTrue(hidden.without(gone) { hides(it) }.isEmpty())
        assertSame(gone, hidden.withoutUnlessAll(gone) { hides(it) })
    }

    @Test
    fun `an own playlist hides at render and selects only what it shows, so nothing hidden is deleted`() {
        val page = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(page.contains("list.filterNot { it.map.id in notRecommendedRows }"))
        assertTrue(page.contains("selection.addAll(rows.map { it.map.id })"))
        assertFalse(page.contains("selection.addAll(songs.map { it.map.id })"))
    }

    @Test
    fun `the library, the history, the queue and Android Auto follow it, and the offline search keeps everything`() {
        for (path in listOf(
            "viewmodels/LibraryViewModels.kt", "viewmodels/AutoPlaylistViewModel.kt", "viewmodels/NovedadesViewModel.kt",
            "playback/MediaLibrarySessionCallback.kt",
        )) assertTrue(path, main(path).contains("withoutNotRecommended { hides(it) }"))
        assertTrue(main("viewmodels/HistoryViewModel.kt").contains("NotRecommended"))
        val queue = main("playback/MusicService.kt")
        assertTrue(queue.contains("i == start || !(isNotRecommendedArtistItem(mi) || isNotRecommendedAlbumItem(mi, startAlbum))"))
        assertTrue(main("App.kt").contains("NotRecommended.follow("))
        assertTrue(main("ui/screens/OfflineHome.kt").contains("rememberOfflineSearchIndex(everything)"))
    }
}

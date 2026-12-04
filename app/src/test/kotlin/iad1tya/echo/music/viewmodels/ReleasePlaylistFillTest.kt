package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Owner 2026-12-04 («que también las busque por medio de listas de la comunidad… para que autocomplete… álbumes o EP»): from a playlist
 * that is the release, a missing track takes only the song that is surely it — never a cover, a karaoke, a live take of a studio track,
 * another length or another song (rows 832/843).
 */
class ReleasePlaylistFillTest {

    private fun track(name: String, seconds: Int) = SpotifyTrack(name = name, artists = listOf(SpotifySimpleArtist(name = "Alex Campos")), durationMs = seconds * 1000)

    private fun song(id: String, title: String, uploader: String, seconds: Int?) =
        SongItem(id = id, title = title, artists = listOf(Artist(uploader, null)), duration = seconds, thumbnail = "")

    private val tracks = listOf(
        track("Al Taller del Maestro", 280),
        track("Sueño de Morir", 300),
        track("Me Vestiste de Fiesta", 250),
        track("Tu Amor por Mi", 260),
    )

    @Test
    fun `each missing track takes the song that is surely it, once`() {
        val songs = listOf(
            song("aaaaaaaaaa1", "Sueño de Morir", "Alex Campos", 303),
            // The artist's upload titled as the release: its length tells the track (± 3 s).
            song("aaaaaaaaaa2", "Lenguaje de Amor", "Alex Campos", 251),
            song("aaaaaaaaaa3", "Tu Amor por Mi - Alex Campos (Karaoke)", "Pistas", 260),
            song("aaaaaaaaaa4", "Tu Amor por Mi", "Otro Artista", 200),
        )
        val filled = ReleasePlaylistFill.assign("Lenguaje de Amor", tracks, listOf(1, 2, 3), songs, emptySet())
        assertEquals(mapOf(1 to "aaaaaaaaaa1", 2 to "aaaaaaaaaa2"), filled.mapValues { it.value.id })
    }

    @Test
    fun `the title track's song is never given to another missing track of a close length`() {
        // Review fix: «Lenguaje de Amor» (238.9 s) and «Eli» (238.2 s) on the album «Lenguaje de Amor»: the artist's song titled
        // «Lenguaje de Amor» is the title track, not «Eli».
        val album = listOf(track("Conocerte Más", 192), track("Lenguaje de Amor", 239), track("Eli", 238), track("Eco", 258))
        val titleSong = song("cccccccccc1", "Lenguaje de Amor", "Alex Campos", 239)
        assertEquals(emptyMap<Int, SongItem>(), ReleasePlaylistFill.assign("Lenguaje de Amor", album, listOf(2), listOf(titleSong), emptySet()))
        assertEquals(
            mapOf(1 to "cccccccccc1"),
            ReleasePlaylistFill.assign("Lenguaje de Amor", album, listOf(1, 2), listOf(titleSong), emptySet()).mapValues { it.value.id },
        )
    }

    @Test
    fun `a song already in the list or one of unknown length is never taken`() {
        val songs = listOf(
            song("bbbbbbbbbb1", "Sueño de Morir", "Alex Campos", 300),
            song("bbbbbbbbbb2", "Me Vestiste de Fiesta", "Alex Campos", null),
        )
        val filled = ReleasePlaylistFill.assign("Lenguaje de Amor", tracks, listOf(1, 2), songs, setOf("bbbbbbbbbb1"))
        assertEquals(emptyMap<Int, SongItem>(), filled)
    }
}

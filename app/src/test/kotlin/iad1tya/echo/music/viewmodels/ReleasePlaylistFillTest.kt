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
    fun `a song titled as the release goes to the one track its length tells, the title track included`() {
        // Review fix: one rule, in UploadedVideoMatch. «Lenguaje de Amor» (239 s) and «Eli» (238 s): the artist's song titled «Lenguaje de
        // Amor» of 239 s may be either — given to neither (never the wrong song). «Manos en Alto» (212 s): no other track as long — its
        // song titled as the release is it.
        val album = listOf(
            track("Conocerte Más", 192), track("Lenguaje de Amor", 239), track("Eli", 238), track("Manos en Alto", 212), track("Eco", 258),
        )
        val songs = listOf(song("cccccccccc1", "Lenguaje de Amor", "Alex Campos", 239), song("cccccccccc2", "Lenguaje de Amor", "Alex Campos", 212))
        assertEquals(
            mapOf(3 to "cccccccccc2"),
            ReleasePlaylistFill.assign("Lenguaje de Amor", album, listOf(1, 2, 3), songs, emptySet()).mapValues { it.value.id },
        )
        // The title track alone at its length: its song titled as the release (within the named tolerance) is it.
        val clear = listOf(track("Conocerte Más", 192), track("Lenguaje de Amor", 245), track("Eco", 258), track("Eli", 230))
        assertEquals(
            mapOf(1 to "cccccccccc3"),
            ReleasePlaylistFill.assign("Lenguaje de Amor", clear, listOf(1), listOf(song("cccccccccc3", "Lenguaje de Amor", "Alex Campos", 250)), emptySet())
                .mapValues { it.value.id },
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

    /**
     * Owner 2026-12-05 («todas las maneras posibles de completarlas»): the artist's own songs, a source album or a playlist give a
     * missing track only the song the strict matching of the searches takes (rows 832/842/843) — a new way to find, nothing looser.
     */
    @Test
    fun `a song found another way is taken only by the strict matching, once`() {
        val pool = listOf(
            song("dddddddddd1", "Sueño de Morir", "Alex Campos", 300),
            // Another song of the artist as long as a track, a track's title by someone else, a take a minute longer.
            song("dddddddddd2", "Como un Niño", "Alex Campos", 250),
            song("dddddddddd3", "Tu Amor por Mi", "Otro Artista", 260),
            song("dddddddddd4", "Al Taller del Maestro (En Vivo)", "Alex Campos", 345),
        )
        val filled = ReleasePlaylistFill.assignStrict(tracks, listOf(0, 1, 2, 3), pool, emptySet(), official = true)
        assertEquals(mapOf(1 to "dddddddddd1"), filled.mapValues { it.value.id })
        // Never a song the list already has.
        assertEquals(emptyMap<Int, SongItem>(), ReleasePlaylistFill.assignStrict(tracks, listOf(1), pool, setOf("dddddddddd1"), official = true))
    }

    @Test
    fun `the artists and albums with most missing tracks are asked first`() {
        assertEquals(listOf("b", "a"), ReleasePlaylistFill.mostMissing(listOf("a", "b", "c", "b", "a", "b"), 2))
        assertEquals(listOf("a", "b"), ReleasePlaylistFill.mostMissing(listOf("a", "b"), 6))
        assertEquals(emptyList<String>(), ReleasePlaylistFill.mostMissing(emptyList<String>(), 2))
    }
}

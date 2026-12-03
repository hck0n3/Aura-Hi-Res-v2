package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.spotify.models.SpotifyImage
import iad1tya.echo.music.spotify.models.SpotifyPlaylist
import iad1tya.echo.music.spotify.models.SpotifyPlaylistOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Owner 2026-12-03: «agrega la playlist que crea Spotify de cada artista, "This Is" + el nombre del artista», in the artist's playlists
 * shelf. Only Spotify's own list with exactly that name; a tap opens it here, never as a YouTube Music playlist.
 */
class ArtistThisIsTest {

    private val spotify = SpotifyPlaylistOwner(id = "spotify", displayName = "Spotify", uri = "spotify:user:spotify")

    private fun playlist(id: String, name: String, owner: SpotifyPlaylistOwner? = spotify, images: List<SpotifyImage> = emptyList()) =
        SpotifyPlaylist(id = id, name = name, owner = owner, images = images)

    private fun ytPlaylist(id: String) = PlaylistItem(id, id, null, null, null, null, null, null)

    private val tile = ArtistThisIs.tileOf(playlist("37i9dQZF1DZ06evO1", "This Is Juanes"))

    @Test
    fun `only Spotify's own list named exactly This Is and the artist`() {
        val found = listOf(
            playlist("u1", "This Is Juanes", owner = SpotifyPlaylistOwner(id = "fan123", displayName = "Fan de Juanes")),
            playlist("s1", "This Is Juanes Radio"),
            playlist("s2", "This Is Juanes"),
        )
        assertEquals("s2", ArtistThisIs.pick(found, "Juanes")?.id)
        assertEquals("accents and case aside", "m1", ArtistThisIs.pick(listOf(playlist("m1", "This Is Maná")), "MANA")?.id)
        assertEquals(
            "owner known by its uri only",
            "w1",
            ArtistThisIs.pick(listOf(playlist("w1", "This Is Marcos Witt", owner = SpotifyPlaylistOwner(uri = "spotify:user:spotify"))), "Marcos Witt")?.id,
        )
        assertNull(ArtistThisIs.pick(found.take(2), "Juanes"))
        assertNull(ArtistThisIs.pick(listOf(playlist("n1", "This Is Juanes", owner = null)), "Juanes"))
        assertNull(ArtistThisIs.pick(listOf(playlist("", "This Is Juanes")), "Juanes"))
        assertNull(ArtistThisIs.pick(found, " "))
    }

    @Test
    fun `the tile carries the Spotify id, the largest image and Spotify as author`() {
        val t = ArtistThisIs.tileOf(
            playlist("abc", "This Is Juanes", images = listOf(SpotifyImage("small", width = 60), SpotifyImage("big", width = 640), SpotifyImage(""))),
        )
        assertEquals("spotify_this_is:abc", t.id)
        assertEquals("This Is Juanes", t.title)
        assertEquals("big", t.thumbnail)
        assertEquals("Spotify", t.author?.name)
        assertEquals("abc", ArtistThisIs.spotifyIdOf(t))
        assertNull(ArtistThisIs.spotifyIdOf(ytPlaylist("VLPL123")))
        assertNull(ArtistThisIs.spotifyIdOf(ytPlaylist("spotify_this_is:")))
    }

    @Test
    fun `the tile goes first in the artist's own playlists shelf, never in a guest one`() {
        val sections = listOf(
            ArtistSection("Featured on", listOf(ytPlaylist("VLf")), null),
            ArtistSection("Playlists", listOf(ytPlaylist("VLp")), null),
        )
        val merged = ArtistThisIs.withTile(sections, tile, "Juanes", "Listas de reproducción")
        assertEquals(listOf("VLf"), merged[0].items.map { it.id })
        assertEquals(listOf(tile.id, "VLp"), merged[1].items.map { it.id })
        assertSame("never twice", merged, ArtistThisIs.withTile(merged, tile, "Juanes", "Listas de reproducción"))

        val named = listOf(
            ArtistSection("Listas de reproducción", listOf(ytPlaylist("VLa")), null),
            ArtistSection("Playlists de Juanes", listOf(ytPlaylist("VLj")), null),
        )
        assertEquals("the shelf that names the artist first", listOf(tile.id, "VLj"), ArtistThisIs.withTile(named, tile, "Juanes", "X")[1].items.map { it.id })
    }

    @Test
    fun `without a playlists shelf the tile gets its own, and without a tile nothing changes`() {
        val sections = listOf(ArtistSection("Álbumes", listOf(AlbumItem("MPREb_1", "OLAK_1", title = "Vida", artists = null, thumbnail = "")), null))
        val merged = ArtistThisIs.withTile(sections, tile, "Juanes", "Listas de reproducción")
        assertEquals(listOf("Álbumes", "Listas de reproducción"), merged.map { it.title })
        assertEquals(listOf(tile.id), merged[1].items.map { it.id })
        assertSame(sections, ArtistThisIs.withTile(sections, null, "Juanes", "Listas de reproducción"))
    }
}

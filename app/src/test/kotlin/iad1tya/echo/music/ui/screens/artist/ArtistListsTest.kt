package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.PlaylistItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.spotify.models.SpotifyPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03, round 2: the artist page's own lists («This Is», «Se incluye en», Apple's playlists, an Apple release) open their
 * song list, never a YouTube Music playlist. Their key travels in the list route as it is, so it may only hold route-safe characters.
 */
class ArtistListsTest {

    private fun ytPlaylist(id: String) = PlaylistItem(id, "Lista", null, null, null, null, null, null)

    @Test
    fun `a key round-trips through its tile and the route, with real Spotify and Apple ids`() {
        val keys = listOf(
            ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "37i9dQZF1DZ06evO4tYhX2"),
            ArtistLists.Key(ArtistLists.Kind.APPLE_PLAYLIST, "mx", "pl.392196559bf949beb47406ea4feb85c3"),
            ArtistLists.Key(ArtistLists.Kind.APPLE_RELEASE, "us", "6832872349"),
            // Round 3: Spotify's «Nada Es Imposible (Live)», built from its songs when YouTube Music has no album of it.
            requireNotNull(ArtistLists.spotifyReleaseKey("7nKA7YfMZhUFzy8ZCAgEX9")),
            // Owner 2026-12-08: a release only Deezer lists, by its Deezer album id.
            requireNotNull(ArtistLists.deezerReleaseKey("51174732")),
        )
        for (key in keys) {
            assertEquals(key, ArtistLists.parseKey(key.value))
            assertTrue(key.value.matches(Regex("[A-Za-z0-9.~\\-]+")))
            val tile = ArtistLists.tile(key, "Juanes Essentials", "Apple Music Pop latino", null)
            assertEquals(key, ArtistLists.keyOf(tile))
            assertTrue(ArtistLists.isListTile(tile))
        }
        assertEquals("sp~-~37i9dQZF1DZ06evO4tYhX2", keys[0].value)
        assertEquals("dz~-~51174732", keys[4].value)
        assertEquals(ArtistLists.Kind.DEEZER_RELEASE, keys[4].kind)
    }

    @Test
    fun `the This Is tile is a Spotify list, a YouTube Music playlist is none, a broken key is nothing`() {
        val thisIs = ArtistThisIs.tileOf(SpotifyPlaylist(id = "37i9dQZF1DZ06evO4tYhX2", name = "This Is Miel San Marcos"))
        assertEquals(ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "37i9dQZF1DZ06evO4tYhX2"), ArtistLists.keyOf(thisIs))
        assertFalse(ArtistLists.isListTile(ytPlaylist("VLPL123")))
        assertNull(ArtistLists.keyOf(ytPlaylist("${ArtistLists.ID_PREFIX}xx~us~1")))
        assertNull(ArtistLists.parseKey("ar~us"))
        assertNull(ArtistLists.parseKey("ar~us~1/2"))
        assertNull(ArtistLists.parseKey("ar~u s~1"))
        assertNull(ArtistLists.parseKey(null))
    }

    @Test
    fun `the lists go first in the artist's playlists shelf, in their order, never twice`() {
        val thisIs = ArtistThisIs.tileOf(SpotifyPlaylist(id = "t1", name = "This Is Juanes"))
        val apple = ArtistLists.tile(ArtistLists.Key(ArtistLists.Kind.APPLE_PLAYLIST, "mx", "pl.1"), "Juanes Essentials", null, null)
        val sections = listOf(ArtistSection("Listas de reproducción", listOf(ytPlaylist("VLx")), null))
        val merged = ArtistLists.withPlaylistTiles(sections, listOf(thisIs, apple), "Juanes", "Listas de reproducción")
        assertEquals(listOf(thisIs.id, apple.id, "VLx"), merged.single().items.map { it.id })
        assertEquals(merged, ArtistLists.withPlaylistTiles(merged, listOf(thisIs, apple), "Juanes", "Listas de reproducción"))
        val none = ArtistLists.withPlaylistTiles(emptyList(), listOf(thisIs, apple), "Juanes", "Listas de reproducción")
        assertEquals("a new shelf holds them when the page has none", listOf(thisIs.id, apple.id), none.single().items.map { it.id })
    }
}

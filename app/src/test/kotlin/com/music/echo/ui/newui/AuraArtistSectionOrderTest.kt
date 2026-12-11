package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner: exploring an artist, "Tu biblioteca" must sit AFTER albums and videos — not
 * under populares, which packed the top of the page.
 */
class AuraArtistSectionOrderTest {

    @Test
    fun librarySitsAfterAlbumsAndVideos() {
        val titles = listOf(
            "Canciones populares",
            "Álbumes",
            "Vídeos",
            "Listas",
        )
        assertEquals(3, artistLibraryInsertIndex(titles))
    }

    @Test
    fun withoutVideosLibrarySitsAfterAlbums() {
        val titles = listOf("Canciones populares", "Albums", "Playlists")
        assertEquals(2, artistLibraryInsertIndex(titles))
    }

    @Test
    fun withoutAlbumsOrVideosLibrarySitsAfterPopulares() {
        val titles = listOf("Top songs", "Similar artists")
        assertEquals(1, artistLibraryInsertIndex(titles))
    }

    @Test
    fun emptyPagePutsLibraryAtTheStart() {
        assertEquals(0, artistLibraryInsertIndex(emptyList()))
    }

    @Test
    fun englishVideoTitleCountsAsVideos() {
        // Singles rank with albums/videos (≤ 5); library sits after the last of them in the list as drawn.
        val titles = listOf("Top songs", "Albums", "Music videos", "Singles")
        assertEquals(4, artistLibraryInsertIndex(titles))
        assertEquals(3, artistLibraryInsertIndex(listOf("Top songs", "Albums", "Music videos", "Playlists")))
    }

    @Test
    fun youtubeSongsShelfCountsAsPopulares() {
        assertTrue(isArtistPopularSectionTitle("Songs"))
        assertTrue(isArtistPopularSectionTitle("Canciones"))
        assertTrue(isArtistPopularSectionTitle("Canciones más escuchadas"))
        assertEquals(0, appleArtistSectionRank("Songs"))
        assertEquals(0, appleArtistSectionRank("Canciones"))
    }

    @Test
    fun appleMusicShelvesTakeApplesPlaces() {
        // Owner 2026-12-03: the shelves Apple Music adds (strings artist_live_albums / artist_appears_on / artist_fans_also_like).
        assertEquals(7, appleArtistSectionRank("Álbumes en vivo"))
        assertEquals(7, appleArtistSectionRank("Live albums"))
        assertEquals(9, appleArtistSectionRank("Aparece en"))
        assertEquals(9, appleArtistSectionRank("Appears on"))
        assertEquals(10, appleArtistSectionRank("A los fans podría gustarles"))
        assertEquals(10, appleArtistSectionRank("Fans might also like"))
        assertEquals(10, appleArtistSectionRank("Puede que también te guste"))
        assertEquals(2, appleArtistSectionRank("Álbumes imprescindibles"))
        assertEquals(4, appleArtistSectionRank("Sencillos y EP"))
        assertEquals(4, appleArtistSectionRank("Singles & EPs"))
        // «reproducción» contains the letters "ep" — must stay a playlists shelf (rank 6), not singles.
        assertEquals(6, appleArtistSectionRank("Listas de reproducción"))
        assertEquals(6, appleArtistSectionRank("Playlists"))
    }

    @Test
    fun phonePutsSinglesRightAfterAlbumsAsAppleMusic() {
        // Apple Music artist page: Top canciones, Último, Álbumes, Sencillos y EP, Videos, Playlists, en vivo,
        // Recopilaciones, Aparece en, similares.
        val titles = listOf(
            "Canciones populares", "Último lanzamiento", "Álbumes", "Vídeos", "Listas", "Sencillos y EP",
            "Álbumes en vivo", "Recopilaciones", "Aparece en", "A los fans podría gustarles",
        )
        assertEquals(listOf(0, 1, 2, 5, 3, 4, 6, 7, 8, 9), auraArtistAppleSectionOrder(titles))
        // YouTube Music's «Sencillos» alone is the singles shelf too — before videos, as Apple.
        assertEquals(listOf(0, 2, 1), auraArtistAppleSectionOrder(listOf("Álbumes", "Vídeos", "Sencillos")))
        val drawn = auraArtistAppleSectionOrder(titles).map { titles[it] }
        assertEquals(
            listOf(
                "Canciones populares", "Último lanzamiento", "Álbumes", "Sencillos y EP", "Vídeos", "Listas",
                "Álbumes en vivo", "Recopilaciones", "Aparece en", "A los fans podría gustarles",
            ),
            drawn,
        )
        assertEquals(drawn.indexOf("Vídeos") + 1, artistLibraryInsertIndex(drawn))
        assertEquals(drawn.indexOf("Álbumes"), auraArtistAppleEssentialsIndex(drawn))
        assertEquals(0, auraArtistAppleEssentialsIndex(listOf("Álbumes", "Vídeos")))
        assertEquals("only top songs: at the end", 1, auraArtistAppleEssentialsIndex(listOf("Canciones populares")))
    }

    @Test
    fun phoneVideoKeepsAppleShareOfTheWidthOnNarrowerPhones() {
        // Row 1069 (review): 342 dp on the 411 dp phone of the screenshot; on a 360 dp phone 342 + the 21 dp margin ran past the screen.
        assertEquals(342f, auraArtistAppleVideoWidth(411.dp).value, 0.01f)
        assertEquals(360f * 342f / 411f, auraArtistAppleVideoWidth(360.dp).value, 0.01f)
        assertTrue("the next one peeks", 21f + auraArtistAppleVideoWidth(360.dp).value + 14f < 360f)
        assertEquals("never above Apple's", 342f, auraArtistAppleVideoWidth(480.dp).value, 0.01f)
        assertEquals("never below today's", 248f, auraArtistAppleVideoWidth(280.dp).value, 0.01f)
        assertEquals(342f * 0.8f, auraArtistAppleCardWidth(AuraContentKind.Video, 0.8f, 411.dp).value, 0.01f)
        assertEquals("covers do not depend on it", 165f, auraArtistAppleCardWidth(AuraContentKind.Album, 1f, 360.dp).value, 0.01f)
    }

    @Test
    fun shelfKeysFollowTheShelfNotItsPosition() {
        val before = artistSectionKeys(listOf("Canciones populares", "Álbumes", "Sencillos", "Aparece en"))
        // Apple's «Álbumes en vivo» arrives late, between Sencillos and Aparece en: no other shelf changes its key.
        val after = artistSectionKeys(listOf("Canciones populares", "Álbumes", "Sencillos", "Álbumes en vivo", "Aparece en"))
        assertEquals(before, after - "álbumes en vivo")
        assertEquals("aparece en", after.last())
        // A repeated title (not expected) still never shares a key.
        val repeated = artistSectionKeys(listOf("Álbumes", " álbumes ", "Álbumes", "álbumes#1"))
        assertEquals(repeated.size, repeated.toSet().size)
    }

    private fun playlist(id: String) = PlaylistItem(id, "Lista $id", null, null, null, null, null, null)
    private fun album(id: String) = AlbumItem(
        browseId = id,
        playlistId = "OLAK_$id",
        title = "Álbum $id",
        artists = null,
        thumbnail = "",
    )
    private fun song(id: String) = SongItem(
        id = id,
        title = "Canción $id",
        artists = emptyList(),
        thumbnail = "",
    )

    @Test
    fun `one Listas shelf gets Featured-on and stray playlists - Aparece en keeps collaborations only`() {
        val playlistsMore = com.music.innertube.models.BrowseEndpoint(browseId = "MPAD_playlists")
        val appearsMore = com.music.innertube.models.BrowseEndpoint(browseId = "MPAD_appears")
        val featuredMore = com.music.innertube.models.BrowseEndpoint(browseId = "MPAD_featured")
        val sections = listOf(
            ArtistSection("Álbumes", listOf(album("own1"), playlist("strayPL")), null),
            ArtistSection("Listas de reproducción", listOf(playlist("ytmPL"), album("guestOnLists")), playlistsMore),
            ArtistSection("Artist playlists", listOf(playlist("ytmPL2")), null),
            ArtistSection("Featured on", listOf(playlist("featPL")), featuredMore),
            ArtistSection("Aparece en", listOf(song("featSong"), playlist("appearsPL")), appearsMore),
        )
        val coalesced = coalesceArtistPlaylistsAndAppearsOn(sections, "Aparece en", "Listas de reproducción")
        val byTitle = coalesced.associate { it.title to it.items.map { item -> item.id } }
        assertEquals(listOf("own1"), byTitle["Álbumes"])
        assertEquals(1, coalesced.count { appleArtistSectionRank(it.title) == 6 || it.items.all { item -> item is PlaylistItem } })
        assertEquals(
            listOf("ytmPL", "ytmPL2", "strayPL", "featPL", "appearsPL").sorted(),
            byTitle.getValue("Listas de reproducción").sorted(),
        )
        assertEquals(playlistsMore, coalesced.single { it.title == "Listas de reproducción" }.moreEndpoint)
        assertEquals(
            listOf("featSong", "guestOnLists").sorted(),
            byTitle.getValue("Aparece en").sorted(),
        )
        assertEquals(appearsMore, coalesced.single { it.title == "Aparece en" }.moreEndpoint)
        assertTrue(coalesced.none { it.title.equals("Featured on", ignoreCase = true) })
        assertTrue(coalesced.none { it.title.equals("Artist playlists", ignoreCase = true) })

        // Mixed Aparece en must not steal Listas' Ver todos when no own playlists shelf had an endpoint.
        val mixedOnly = coalesceArtistPlaylistsAndAppearsOn(
            listOf(ArtistSection("Aparece en", listOf(song("s2"), playlist("p2")), appearsMore)),
            "Aparece en",
            "Listas de reproducción",
        )
        assertEquals(appearsMore, mixedOnly.single { it.title == "Aparece en" }.moreEndpoint)
        assertEquals(null, mixedOnly.single { it.title == "Listas de reproducción" }.moreEndpoint)
    }

    @Test
    fun `auraArtistOnlineSections puts Se incluye en into Listas, not Aparece en`() {
        val included = ArtistLists.tile(
            ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "37i9dQZF1DWUjxqgjSiQ9K"),
            "Éxitos",
            "Spotify",
            null,
        )
        val thisIs = ArtistLists.tile(
            ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "37i9dQZF1DZ06evO4tYhX2"),
            "This Is Juanes",
            "Spotify",
            null,
        )
        val page = listOf(
            ArtistSection("Álbumes", listOf(album("own")), null),
            ArtistSection("Featured on", listOf(playlist("VL1")), null),
            ArtistSection("Aparece en", listOf(song("s1")), null),
        )
        val extras = ArtistExtraSources.Extras(
            liveAlbums = emptyList(),
            appearsOn = listOf(album("guestAlb")),
            similarArtists = emptyList(),
            playlists = listOf(
                ArtistLists.tile(
                    ArtistLists.Key(ArtistLists.Kind.APPLE_PLAYLIST, "mx", "pl.1"),
                    "Essentials",
                    "Apple Music",
                    null,
                ),
            ),
        )
        val online = auraArtistOnlineSections(
            pageSections = page,
            artistExtras = extras,
            thisIsTile = thisIs,
            artistTitle = "Juanes",
            fromYourLibraryTitle = "De tu biblioteca",
            yourLibraryTitle = "Tu biblioteca",
            latestReleaseTitle = "Último lanzamiento",
            latestReleaseDates = null,
            liveAlbumsTitle = "Álbumes en vivo",
            appearsOnTitle = "Aparece en",
            fansAlsoLikeTitle = "A los fans podría gustarles",
            playlistsTitle = "Listas de reproducción",
            spotifyIncludedIn = listOf(included),
        )
        val byTitle = online.associate { it.title to it.items.map { item -> item.id } }
        assertEquals(listOf("s1", "guestAlb"), byTitle["Aparece en"])
        val lists = byTitle.getValue("Listas de reproducción")
        assertTrue(lists.contains(thisIs.id))
        assertTrue(lists.contains(included.id))
        assertTrue(lists.contains("VL1"))
        assertTrue(lists.any { it.startsWith(ArtistLists.ID_PREFIX) && it.contains("pl.1") })
        assertTrue(online.none { it.title.equals("Featured on", ignoreCase = true) })
    }
}

package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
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
        val titles = listOf("Top songs", "Albums", "Music videos", "Singles")
        assertEquals(3, artistLibraryInsertIndex(titles))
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
        assertEquals(8, appleArtistSectionRank("Álbumes en vivo"))
        assertEquals(8, appleArtistSectionRank("Live albums"))
        assertEquals(10, appleArtistSectionRank("Aparece en"))
        assertEquals(10, appleArtistSectionRank("Appears on"))
        assertEquals(13, appleArtistSectionRank("A los fans podría gustarles"))
        assertEquals(13, appleArtistSectionRank("Fans might also like"))
    }

    @Test
    fun phonePutsSinglesRightAfterAlbumsAsAppleMusic() {
        // Row 1069 (owner, beta9): Apple's artist page — Top canciones, Álbumes, Sencillos y EP, Videos musicales, Playlists,
        // Recopilaciones, Aparece en, Artistas similares.
        val titles = listOf(
            "Canciones populares", "Último lanzamiento", "Álbumes", "Vídeos", "Listas", "Sencillos y EP",
            "Álbumes en vivo", "Recopilaciones", "Aparece en", "A los fans podría gustarles",
        )
        assertEquals(listOf(0, 1, 2, 5, 3, 4, 6, 7, 8, 9), auraArtistAppleSectionOrder(titles))
        // YouTube Music's «Sencillos» alone is the singles shelf too.
        assertEquals(listOf(0, 2, 1), auraArtistAppleSectionOrder(listOf("Álbumes", "Vídeos", "Sencillos")))
        // «Tu biblioteca» still goes after albums and videos in the order drawn.
        val drawn = auraArtistAppleSectionOrder(titles).map { titles[it] }
        assertEquals(drawn.indexOf("Vídeos") + 1, artistLibraryInsertIndex(drawn))
        // «Álbumes imprescindibles» right after Top canciones (and Aura's «Último lanzamiento»), before Álbumes.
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
}

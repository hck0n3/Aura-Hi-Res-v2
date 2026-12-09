package iad1tya.echo.music.ui.newui

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.YTItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Row 1029 review (row 319: «el último lanzamiento me miente»): the latest-release card of the new design names the release's
 * type only from the artist's own shelf it sits on; a YouTube `AlbumItem` has no type of its own, so anything unsure is the
 * neutral «Último lanzamiento» (null).
 */
class ArtistReleaseCardKindTest {
    private fun album(id: String, title: String) =
        AlbumItem(browseId = id, playlistId = "PL$id", title = title, artists = null, thumbnail = "https://x/$id.jpg")

    private fun kind(release: YTItem, vararg shelves: Pair<String, List<YTItem>>): AuraContentKind? {
        val titles = listOf("Último lanzamiento") + shelves.map { it.first }
        val items = listOf(listOf(release)) + shelves.map { it.second }
        return artistReleaseCardKind(release, titles, items, skip = 0)
    }

    @Test
    fun `a release on the albums shelf is an album`() {
        val r = album("a1", "Nuevo disco")
        assertEquals(AuraContentKind.Album, kind(r, "Álbumes" to listOf(r)))
        assertEquals(AuraContentKind.Album, kind(r, "Albums" to listOf(album("a0", "Viejo"), r)))
    }

    @Test
    fun `a release on a singles-only shelf is a single, whatever its title`() {
        val r = album("s1", "Canción nueva")
        assertEquals(AuraContentKind.Single, kind(r, "Sencillos" to listOf(r)))
        assertEquals(AuraContentKind.Single, kind(r, "Singles" to listOf(r)))
    }

    @Test
    fun `on a mixed singles and EP shelf only the title decides, else neutral`() {
        val plain = album("m1", "Canción nueva")
        assertNull(kind(plain, "Singles & EPs" to listOf(plain)))
        assertNull(kind(plain, "Sencillos y EP" to listOf(plain)))
        val ep = album("m2", "Verano - EP")
        assertEquals(AuraContentKind.Ep, kind(ep, "Singles & EPs" to listOf(ep)))
        val single = album("m3", "Verano - Single")
        assertEquals(AuraContentKind.Single, kind(single, "Singles & EPs" to listOf(single)))
    }

    @Test
    fun `not on an own release shelf means neutral`() {
        val r = album("n1", "Colaboración")
        assertNull(kind(r))
        assertNull(kind(r, "Aparece en" to listOf(r)))
        assertNull(kind(r, "En vivo" to listOf(r)))
        // The card's own section never counts.
        assertNull(artistReleaseCardKind(r, listOf("Álbumes"), listOf(listOf(r)), skip = 0))
    }
}

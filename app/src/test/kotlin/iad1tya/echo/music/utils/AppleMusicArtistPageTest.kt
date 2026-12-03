package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 («Aparece en», «A los fans podría gustarle» and the live albums from Apple Music). The fixtures are REAL answers
 * fetched on 2026-12-03, trimmed to the fields read: the iTunes artist search for «Marcos Witt» (us) and the public artist pages of
 * Marcos Witt (us store) and Juanes (mx store, Spanish titles).
 */
class AppleMusicArtistPageTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `the page of the artist with exactly that name is the first such iTunes hit, without the tracking query`() {
        val body = fixture("itunes_search_marcos_witt_us.json")
        // Three hits are named exactly «Marcos Witt»: iTunes lists the known one (6557918) first.
        assertEquals("https://music.apple.com/us/artist/marcos-witt/6557918", AppleMusicArtistPage.pickArtistPageUrl(body, "Marcos Witt"))
        assertEquals("https://music.apple.com/us/artist/marcos-witt/6557918", AppleMusicArtistPage.pickArtistPageUrl(body, "MARCOS WITT"))
        assertEquals(
            "https://music.apple.com/us/artist/blest-y-marcos-witt/258842343",
            AppleMusicArtistPage.pickArtistPageUrl(body, "Blest y Marcos Witt"),
        )
        assertNull("a part of a name is not the name", AppleMusicArtistPage.pickArtistPageUrl(body, "Marcos"))
        assertNull(AppleMusicArtistPage.pickArtistPageUrl("<html>503</html>", "Marcos Witt"))
        assertNull(AppleMusicArtistPage.pickArtistPageUrl(body, "  "))
    }

    @Test
    fun `the live albums, appears on and similar artists shelves are read, every other shelf is not`() {
        val page = AppleMusicArtistPage.parse(fixture("artist_marcos_witt_us.html"))
        assertNotNull(page)
        page!!
        assertEquals(9, page.liveAlbums.size)
        assertEquals("25 Concierto Conmemorativo (En Vivo)", page.liveAlbums.first().title)
        assertEquals("444894462", page.liveAlbums.first().appleId)
        assertEquals(2011, page.liveAlbums.first().year)
        // Apple files this live album under its bare title; only its shelf says it is live.
        val poderoso = page.liveAlbums.single { it.title == "Poderoso" }
        assertEquals(1993, poderoso.year)
        assertTrue("the studio Albums shelf is not live", page.liveAlbums.none { it.title == "Eterno" })
        assertEquals("only to tell a studio album apart", listOf("Eterno", "Eterno (Pistas)"), page.studioAlbums.map { it.title })

        assertEquals(8, page.appearsOn.size)
        assertEquals("CanZion Films", page.appearsOn[0].subtitle)
        assertEquals("Miel San Marcos & Daniel Calveti", page.appearsOn[1].subtitle)
        assertNull("an appears-on subtitle is an artist, never a year", page.appearsOn[1].year)

        assertEquals(12, page.similarArtists.size)
        assertEquals("Danilo Montero", page.similarArtists.first().name)
        assertEquals("6558005", page.similarArtists.first().appleId)
    }

    @Test
    fun `a Spanish store page reads the same`() {
        val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_juanes_mx.html")))
        assertEquals(
            listOf("Tr3s Presents Juanes - MTV Unplugged", "La Vida Es un Ratico en Vivo (Edicion 2, Vol.)", "Íntimo - Live Sessions"),
            page.liveAlbums.map { it.title },
        )
        assertEquals(6, page.appearsOn.size)
        assertEquals("Cien (feat. Juanes) - Single", page.appearsOn.first().title)
        assertEquals("Aitana, Alejandro Sanz, Antonio José & Antonio Orozco", page.appearsOn[2].subtitle)
        assertEquals("Maná", page.similarArtists.first().name)
        assertEquals(12, page.similarArtists.size)
    }

    @Test
    fun `a page without the data, or with something else in it, is no Apple data at all`() {
        assertNull(AppleMusicArtistPage.parse("<html><body>Not found</body></html>"))
        assertNull(AppleMusicArtistPage.parse("""<script type="application/json" id="serialized-server-data">{oops</script>"""))
        val noShelves = AppleMusicArtistPage.parse(
            """<script type="application/json" id="serialized-server-data">{"data":[{"data":{"sections":[""" +
                """{"id":"artists_1_default.marker.Albums-SquareLockupSection","items":[{"id":"1","title":"X"}]}]}}]}</script>""",
        )
        assertTrue(noShelves!!.isEmpty)
    }
}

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

    /**
     * Owner 2026-12-03, round 2 («Recopilaciones», «discografía = YouTube + Apple», «el último lanzamiento que diga Apple», «Esenciales»,
     * «Populares en orden real»). REAL answers fetched on 2026-12-03, trimmed to the fields read: Juanes' artist page (mx store), the
     * «Miel San Marcos Essentials» playlist page (us) and the iTunes lookup of «Nada Es Imposible (Deluxe Edition) - Single» (us).
     */
    @Test
    fun `the singles, compilations, playlists, latest release and top songs shelves are read`() {
        val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_juanes_mx_shelves.html")))
        assertEquals(listOf("JuanesTeban", "Vida Cotidiana (Deluxe Version)"), page.studioAlbums.take(2).map { it.title })
        assertEquals(12, page.singles.size)
        assertEquals("Moster Inc. - Single", page.singles.first().title)
        assertEquals(2026, page.singles.first().year)
        assertEquals(7, page.compilations.size)
        assertEquals("25 Aniversario", page.compilations.first().title)
        assertEquals("6825044183", page.compilations.first().appleId)
        assertEquals(2026, page.compilations.first().year)
        assertEquals(
            listOf(
                "Juanes Essentials", "Juanes: vídeos imprescindibles", "Juanes: Hardwired", "Juanes: canciones de amor",
                "Setlist: tour 2026 World de Juanes",
            ),
            page.playlists.map { it.title },
        )
        val essentials = page.playlists.first()
        assertEquals("pl.392196559bf949beb47406ea4feb85c3", essentials.appleId)
        assertEquals("Apple Music Pop latino", essentials.curator)
        assertEquals("https://music.apple.com/mx/playlist/juanes-essentials/pl.392196559bf949beb47406ea4feb85c3", essentials.url)
        val latest = requireNotNull(page.latestRelease)
        assertEquals("6840845194", latest.appleId)
        assertEquals("Moster Inc. - Single", latest.title)
        assertEquals("the card has no year: the one of the same id on the singles shelf", 2026, latest.year)
        // A card whose release is on no other shelf: the year of its date line (the real card's shape, its id changed).
        val html = fixture("artist_juanes_mx_shelves.html")
        val card = "\"featuredContent\":{\"id\":\"6840845194\",\"contentDescriptor\":{\"kind\":\"album\",\"identifiers\":{\"storeAdamID\":\"6840845194\"}"
        assertTrue(card in html)
        val alone = requireNotNull(AppleMusicArtistPage.parse(html.replace(card, card.replace("6840845194", "1"))))
        assertEquals("1", alone.latestRelease?.appleId)
        assertEquals(2026, alone.latestRelease?.year)
        assertEquals(listOf("Amárrame (feat. Juanes)", "Es por Ti", "Besos En Guerra"), page.topSongs.take(3))
    }

    @Test
    fun `an artwork template becomes a sized URL, and the store comes from the page URL`() {
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/a/b.jpg/600x600bb.jpg",
            AppleMusicArtistPage.artworkUrl("https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/a/b.jpg/{w}x{h}{c}.{f}"),
        )
        assertEquals(
            "https://is1-ssl.mzstatic.com/x.png/600x600SC.FPESS05.jpg?l=es-MX",
            AppleMusicArtistPage.artworkUrl("https://is1-ssl.mzstatic.com/x.png/{w}x{h}SC.FPESS05.{f}?l=es-MX"),
        )
        assertNull(AppleMusicArtistPage.artworkUrl(null))
        assertNull(AppleMusicArtistPage.artworkUrl("https://example.com/fixed.jpg"))
        assertEquals("mx", AppleMusicArtistPage.storeOf("https://music.apple.com/mx/artist/juanes/103856"))
        assertEquals("us", AppleMusicArtistPage.storeOf("https://example.com/"))
    }

    @Test
    fun `an Apple playlist page gives its songs with their artists, album and length`() {
        val tracks = requireNotNull(AppleMusicArtistPage.parsePlaylistTracks(fixture("playlist_miel_san_marcos_essentials_us.html")))
        assertEquals(6, tracks.size)
        assertEquals(
            AppleMusicArtistPage.Track("Sobre Él", listOf("Miel San Marcos", "Matt Redman", "Josh Morales"), "Sobre Él - Single", 274019L),
            tracks.first(),
        )
        assertEquals("Nadie Como Tú (feat. Barak) [En Vivo]", tracks[1].title)
        assertNull(AppleMusicArtistPage.parsePlaylistTracks("<html></html>"))
    }

    @Test
    fun `an iTunes release lookup gives the release date and its songs, a song only on video included once`() {
        val release = requireNotNull(AppleMusicArtistPage.parseReleaseLookup(fixture("itunes_lookup_nada_es_imposible_us.json")))
        assertEquals("6832872349", release.appleId)
        assertEquals("Nada Es Imposible (Deluxe Edition) - Single", release.title)
        assertEquals("2026-11-27T08:00:00Z", release.releaseDate)
        // The song and its music video have the same title: one entry.
        assertEquals(listOf("Nada Es Imposible (Live)"), release.tracks.map { it.title })
        assertEquals(274191L, release.tracks.single().durationMs)
        assertEquals(listOf("Planetshakers, Miel San Marcos & Planetshakers Español"), release.tracks.single().artists)
        assertNull(AppleMusicArtistPage.parseReleaseLookup("""{"resultCount":0,"results":[]}"""))
    }
}

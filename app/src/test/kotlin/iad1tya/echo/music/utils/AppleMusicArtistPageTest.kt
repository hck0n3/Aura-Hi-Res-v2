package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // ── Round 4 (owner 2026-12-03): «en Recopilaciones hay 22 álbumes y en Aura solo hay 2; en las listas de Apple Music hay 9, en Aura
    // solo 6». Real answers of 2026-12-03 for Michael Jackson (us store, Apple id 32940), trimmed to the fields read. ──

    @Test
    fun `the artist page says which shelves have a See All page`() {
        val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
        assertEquals(setOf(AppleMusicArtistPage.Shelf.ALBUMS, AppleMusicArtistPage.Shelf.COMPILATIONS), page.seeAll)
        assertEquals(12, page.studioAlbums.size)
        assertEquals(12, page.compilations.size)
        assertEquals(5, page.singles.size)
        assertEquals(3, page.appearsOn.size)
        assertEquals("all nine «Artist Playlists» are on the page itself", 9, page.playlists.size)
        assertEquals("Apple Music Pop", page.playlists.first().curator)
    }

    @Test
    fun `a See All page gives the whole shelf, and says when Apple has more past it`() {
        val compilations = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html")))
        assertEquals(20, compilations.albums.size)
        assertTrue(compilations.hasMore)
        assertEquals("1888275640", compilations.albums.first().appleId)
        assertEquals(2026, compilations.albums.first().year)
        val albums = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html")))
        assertEquals(16, albums.albums.size)
        assertEquals(false, albums.hasMore)
        val playlists = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_playlists_michael_jackson_us.html")))
        assertEquals(9, playlists.playlists.size)
        assertNull("its subtitle there is the description, not the curator", playlists.playlists.first().curator)
        assertNull(AppleMusicArtistPage.parseSeeAll("<html>404</html>"))
    }

    @Test
    fun `the iTunes lookup completes the shelves Apple's See All pages cut at 20, without repeats`() {
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
        val compilations = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html")))
        val albums = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html")))
        val seen = onPage.copy(
            studioAlbums = AppleMusicArtistPage.withSeeAll(onPage.studioAlbums, albums.albums) { it.appleId },
            compilations = AppleMusicArtistPage.withSeeAll(onPage.compilations, compilations.albums) { it.appleId },
        )
        assertEquals(16, seen.studioAlbums.size)
        assertEquals(20, seen.compilations.size)
        val full = AppleMusicArtistPage.completeFromLookup(
            seen,
            setOf(AppleMusicArtistPage.Shelf.COMPILATIONS),
            "32940",
            fixture("itunes_lookup_albums_michael_jackson_us.json"),
        )
        // The 22 «Compilations» Apple shows: the 20 of its See All page and the two only the lookup has — never another edition of a
        // release already there (XSCAPE, Thriller 25) nor another artist's record (We Are The World, Say Say Say, Joyful Jukebox Music).
        assertEquals(22, full.compilations.size)
        assertEquals(
            setOf("1634027113", "1443185003"),
            full.compilations.drop(20).mapTo(HashSet()) { it.appleId },
        )
        assertEquals("The Ultimate Fan Extras Collection", full.compilations[20].title)
        assertEquals(2013, full.compilations[20].year)
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/33/b5/ec/33b5eca6-edff-322c-2283-8905d40d7286/196589307071.jpg/600x600bb.jpg",
            AppleMusicArtistPage.artworkUrl(full.compilations[20].artwork),
        )
        assertEquals("the albums shelf was complete: nothing added there", seen.studioAlbums, full.studioAlbums)
        assertEquals(seen.singles, full.singles)
        assertEquals("nothing overflows: nothing read", seen, AppleMusicArtistPage.completeFromLookup(seen, emptySet(), "32940", "{}"))
        assertEquals("not a lookup answer", seen, AppleMusicArtistPage.completeFromLookup(seen, setOf(AppleMusicArtistPage.Shelf.COMPILATIONS), "32940", "<html>"))
    }

    // ── Owner 2026-12-21 («otro proveedor igual de completo que Apple Music»): a shelf past its See All page's 20 read whole from Apple's
    // catalog (the shape of Apple Music API's «Get a Catalog Artist's Relationship View Directly by Name» example). ──

    private fun viewPage(next: String?, vararg albums: Triple<String, String, String>): String =
        """{"data":[""" + albums.joinToString(",") { (id, name, date) ->
            """{"id":"$id","type":"albums","href":"/v1/catalog/us/albums/$id","attributes":{"name":"$name","artistName":"Other Artist",""" +
                """"releaseDate":"$date","artwork":{"url":"https://is1-ssl.mzstatic.com/image/thumb/a/$id.jpg/{w}x{h}bb.jpg"}}}"""
        } + "]" + (next?.let { ""","next":"$it"""" } ?: "") + "}"

    @Test
    fun `a catalog view page gives its albums in order and the next page, anything else is no answer`() {
        val body = viewPage("/v1/catalog/us/artists/1/view/singles?offset=2", Triple("11", "Uno - Single", "2025-03-01"), Triple("12", "Dos - EP", "2019-01-01"))
        val (albums, next) = requireNotNull(AppleMusicArtistPage.parseView(body, AppleMusicArtistPage.Shelf.SINGLES))
        assertEquals(listOf("11", "12"), albums.map { it.appleId })
        assertEquals("Uno - Single", albums[0].title)
        assertEquals(2025, albums[0].year)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/a/11.jpg/600x600bb.jpg", AppleMusicArtistPage.artworkUrl(albums[0].artwork))
        assertEquals("/v1/catalog/us/artists/1/view/singles?offset=2", next)
        val guest = requireNotNull(AppleMusicArtistPage.parseView(body, AppleMusicArtistPage.Shelf.APPEARS_ON)).first[0]
        assertEquals("Other Artist", guest.subtitle)
        assertEquals(2025, guest.guestYear)
        assertNull(AppleMusicArtistPage.parseView("""{"errors":[{"status":"401"}]}""", AppleMusicArtistPage.Shelf.SINGLES))
        assertNull(AppleMusicArtistPage.parseView("<html>", AppleMusicArtistPage.Shelf.SINGLES))
        assertNull("a next page off the catalog is not followed", AppleMusicArtistPage.parseView(viewPage("https://evil.example/x"), AppleMusicArtistPage.Shelf.SINGLES)?.second)
    }

    @Test
    fun `a shelf past its See All page is read whole from Apple's catalog in Apple's order, and the iTunes lookup is not needed`() = kotlinx.coroutines.runBlocking {
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/michael-jackson-catalog/32940")
        val seeAll = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html")))
        val first = seeAll.albums.first()
        val asked = ArrayList<String>()
        val done = AppleMusicArtistPage.complete(
            onPage,
            null,
            { url ->
                when {
                    url.endsWith("/full-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html"))
                    url.endsWith("/compilation-albums") -> seeAll
                    else -> AppleMusicArtistPage.SeeAllPage(emptyList(), emptyList(), false)
                }
            },
            fetchView = { path ->
                asked += path
                when (path) {
                    "/v1/catalog/us/artists/32940/view/compilation-albums" ->
                        viewPage("/v1/catalog/us/artists/32940/view/compilation-albums?offset=2", Triple("900", "Newest", "2026-12-01"), Triple(first.appleId, first.title, "2026-01-01"))
                    "/v1/catalog/us/artists/32940/view/compilation-albums?offset=2" -> viewPage(null, Triple("901", "Oldest", "1990-01-01"))
                    else -> null
                }
            },
        ) { _, _, _ -> asked += "lookup"; "{}" }
        assertTrue(done.complete)
        assertEquals("both pages of the view, never the iTunes lookup", 2, asked.size)
        assertFalse("lookup" in asked)
        assertEquals(listOf("900", first.appleId, "901"), done.sections.compilations.take(3).map { it.appleId })
        assertEquals("the See All page's others stay, once each", 3 + 19, done.sections.compilations.size)
    }

    @Test
    fun `an empty or short catalog answer is no whole shelf, and a view cut at the page cap keeps what it read`() = kotlinx.coroutines.runBlocking {
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/michael-jackson-empty-catalog/32940")
        val done = AppleMusicArtistPage.complete(
            onPage,
            null,
            { url ->
                when {
                    url.endsWith("/full-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html"))
                    url.endsWith("/compilation-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html"))
                    else -> AppleMusicArtistPage.SeeAllPage(emptyList(), emptyList(), false)
                }
            },
            fetchView = { viewPage(null) },
        ) { _, _, _ -> fixture("itunes_lookup_albums_michael_jackson_us.json") }
        assertEquals("the lookup still fills the shelf", 22, done.sections.compilations.size)
        var n = 0
        val (read, ended) = requireNotNull(
            AppleMusicArtistPage.readView("/v1/catalog/us/artists/1/view/singles", AppleMusicArtistPage.Shelf.SINGLES) {
                n++; viewPage("/v1/catalog/us/artists/1/view/singles?offset=$n", Triple("$n", "S$n", "2020-01-01"))
            },
        )
        assertFalse(ended)
        assertEquals(n, read.size)
        assertNull(AppleMusicArtistPage.readView("/v1/catalog/us/artists/1/view/singles", AppleMusicArtistPage.Shelf.SINGLES) { null })
    }

    @Test
    fun `when Apple's catalog does not answer, the iTunes lookup fills the shelf as before`() = kotlinx.coroutines.runBlocking {
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/michael-jackson-no-catalog/32940")
        val done = AppleMusicArtistPage.complete(
            onPage,
            null,
            { url ->
                when {
                    url.endsWith("/full-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html"))
                    url.endsWith("/compilation-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html"))
                    else -> AppleMusicArtistPage.SeeAllPage(emptyList(), emptyList(), false)
                }
            },
            fetchView = { null },
        ) { _, _, _ -> fixture("itunes_lookup_albums_michael_jackson_us.json") }
        assertTrue(done.complete)
        assertEquals(22, done.sections.compilations.size)
    }

    @Test
    fun `a retry asks again only what went unanswered, and the lookup once every See All page answered`() = kotlinx.coroutines.runBlocking {
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/michael-jackson-retry/32940")
        val asked = ArrayList<String>()
        var compilationsAnswer = false
        suspend fun run(previous: AppleMusicArtistPage.Completed?) = AppleMusicArtistPage.complete(
            onPage,
            previous,
            { url ->
                asked += url.substringAfterLast('/')
                when {
                    url.endsWith("/full-albums") -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_michael_jackson_us.html"))
                    compilationsAnswer -> AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_michael_jackson_us.html"))
                    else -> null // unanswered
                }
            },
        ) { _, _, _ -> asked += "lookup"; fixture("itunes_lookup_albums_michael_jackson_us.json") }
        val first = run(null)
        assertEquals(false, first.complete)
        assertEquals(listOf("full-albums", "compilation-albums"), asked)
        assertEquals("the albums it read are kept", 16, first.sections.studioAlbums.size)
        asked.clear()
        compilationsAnswer = true
        val second = run(first)
        assertEquals("only the page that failed, then the lookup", listOf("compilation-albums", "lookup"), asked)
        assertTrue(second.complete)
        assertEquals(16, second.sections.studioAlbums.size)
        assertEquals(22, second.sections.compilations.size)
    }

    @Test
    fun `when both the albums and the compilations go past 20, a compilation's title sends it to the compilations`() {
        // Frank Sinatra (us, Apple id 171366, real answers of 2026-12-03): both shelves have more than their See All page's 20.
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_frank_sinatra_us.html")))
        val albums = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_albums_frank_sinatra_us.html")))
        val compilations = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_compilations_frank_sinatra_us.html")))
        assertTrue(albums.hasMore && compilations.hasMore)
        val seen = onPage.copy(
            studioAlbums = AppleMusicArtistPage.withSeeAll(onPage.studioAlbums, albums.albums) { it.appleId },
            compilations = AppleMusicArtistPage.withSeeAll(onPage.compilations, compilations.albums) { it.appleId },
        )
        val full = AppleMusicArtistPage.completeFromLookup(
            seen,
            setOf(AppleMusicArtistPage.Shelf.ALBUMS, AppleMusicArtistPage.Shelf.COMPILATIONS),
            "171366",
            fixture("itunes_lookup_albums_frank_sinatra_us.json"),
        )
        val addedCompilations = full.compilations.drop(seen.compilations.size).map { it.title }
        val addedAlbums = full.studioAlbums.drop(seen.studioAlbums.size).map { it.title }
        for (title in listOf("The Essential Frank Sinatra", "Best of Duets", "Sinatra 80th: All the Best", "The Christmas Collection", "Greatest Hits")) {
            assertTrue(title, title in addedCompilations)
        }
        assertEquals("all twelve volumes", 12, addedCompilations.count { it.contains("The Complete Recordings") && it.contains("Vol", ignoreCase = true) })
        for (title in listOf("In the Wee Small Hours", "Songs for Swingin' Lovers!", "September of My Years (Expanded Edition)", "Come Dance With Me!")) {
            assertTrue(title, title in addedAlbums)
        }
        assertTrue("never on both shelves", addedAlbums.none { it in addedCompilations })
        // Review fixes: when only the albums have more, they take what is not surely a compilation; a title that can only be one
        // («The Essential…», «Greatest Hits», «The Columbia Years») still goes to the compilations, after Apple's own.
        val albumsOnly = AppleMusicArtistPage.completeFromLookup(
            seen, setOf(AppleMusicArtistPage.Shelf.ALBUMS), "171366", fixture("itunes_lookup_albums_frank_sinatra_us.json"),
        )
        assertEquals(seen.compilations, albumsOnly.compilations.take(seen.compilations.size))
        val sureCompilations = albumsOnly.compilations.drop(seen.compilations.size).map { it.title }
        assertTrue("The Essential Frank Sinatra" in sureCompilations && "Greatest Hits" in sureCompilations)
        assertTrue(albumsOnly.studioAlbums.none { it.title == "The Essential Frank Sinatra" })
        assertTrue(albumsOnly.studioAlbums.any { it.title == "In the Wee Small Hours" })
        assertTrue("«Classic» is no proof", albumsOnly.studioAlbums.any { it.title == "Classic Sinatra: His Great Performances 1953-1960" })
    }

    @Test
    fun `a title that can only be a compilation is one, a first-person or numbered one is not`() {
        for (title in listOf("Grandes Éxitos", "20 Éxitos de Frank Sinatra", "Serie Platino", "The Essential Frank Sinatra", "Best of Duets", "Antología", "The Columbia Years 1943-1952: The Complete Recordings")) {
            assertTrue(title, AppleMusicArtistPage.isCompilationTitle(title))
        }
        for (title in listOf("Lo Mejor de Mí", "Fórmula, Vol. 2", "Classic Sinatra", "September of My Years", "Platinum")) {
            assertFalse(title, AppleMusicArtistPage.isCompilationTitle(title))
        }
        // Review fix: «lo mejor de» only followed by the artist's own name.
        assertTrue(AppleMusicArtistPage.isCompilationTitle("Lo Mejor de Marcos Witt", "Marcos Witt"))
        assertTrue(AppleMusicArtistPage.isCompilationTitle("Lo Mejor de Los Bukis", "Los Bukis"))
        for (title in listOf("Lo Mejor de Tu Vida", "Lo Mejor de Mis Días", "Lo Mejor de Nuestras Vidas", "Lo Mejor de la Vida", "Lo Mejor de Mí")) {
            assertFalse(title, AppleMusicArtistPage.isCompilationTitle(title, "Cristian Castro"))
        }
    }

    @Test
    fun `without its Apple page the artist's guest records still come from the iTunes lookup of its id`() = kotlinx.coroutines.runBlocking {
        val sections = AppleMusicArtistPage.lookupOnly("https://music.apple.com/us/artist/bad-bunny-no-page/1126808565", "Bad Bunny")
        val asked = ArrayList<String>()
        val done = AppleMusicArtistPage.complete(
            sections,
            null,
            { url -> asked += url; null },
        ) { artistId, _, _ -> asked += "lookup $artistId"; fixture("itunes_lookup_albums_bad_bunny_us.json") }
        assertTrue(done.complete)
        assertEquals("no See All page, one lookup by the id", listOf("lookup 1126808565"), asked)
        val credits = lookupCredits("itunes_lookup_albums_bad_bunny_us.json")
        assertTrue(done.sections.appearsOn.size > 20)
        assertTrue(done.sections.appearsOn.all { !credits.getValue(it.appleId).second.contains("Bad Bunny") })
        assertTrue("no own shelf without the page", done.sections.studioAlbums.isEmpty() && done.sections.singles.isEmpty())
    }

    @Test
    fun `a co-primary credit is a whole primary name, never a guest after feat`() {
        // Real artist lines of iTunes collections (Bad Bunny's lookup, us), seen from 21 Savage.
        val lookup = """{"resultCount":3,"results":[
            {"wrapperType":"artist","artistId":21,"artistName":"21 Savage"},
            {"wrapperType":"collection","artistId":5,"collectionId":1,"artistName":"Farruko, Nicki Minaj & Bad Bunny feat. 21 Savage & Rvssian","collectionName":"Krippy Kush (Remix) [feat. 21 Savage & Rvssian] - Single","releaseDate":"2017-11-17T08:00:00Z"},
            {"wrapperType":"collection","artistId":6,"collectionId":2,"artistName":"21 Savage & Metro Boomin","collectionName":"Savage Mode II","releaseDate":"2020-10-02T07:00:00Z"},
            {"wrapperType":"collection","artistId":7,"collectionId":3,"artistName":"Drake & 21 Savage","collectionName":"Her Loss","releaseDate":"2022-11-04T07:00:00Z"}]}"""
        val none = AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList())
        val all = setOf(AppleMusicArtistPage.Shelf.ALBUMS, AppleMusicArtistPage.Shelf.SINGLES, AppleMusicArtistPage.Shelf.APPEARS_ON)
        val full = AppleMusicArtistPage.completeFromLookup(none, all, "21", lookup)
        assertEquals("a guest record (row 319)", listOf("1"), full.appearsOn.map { it.appleId })
        assertEquals(listOf("3", "2"), full.studioAlbums.map { it.appleId })
        assertTrue(full.singles.isEmpty())
        // Review fix: a name that holds a separator is still one name.
        val wy = """{"resultCount":3,"results":[
            {"wrapperType":"artist","artistId":40,"artistName":"Wisin & Yandel"},
            {"wrapperType":"collection","artistId":41,"collectionId":10,"artistName":"Daddy Yankee, Wisin & Yandel","collectionName":"Si Supieras - Single","releaseDate":"2019-01-01T08:00:00Z"},
            {"wrapperType":"collection","artistId":42,"collectionId":11,"artistName":"Romeo Santos","collectionName":"Noche de Sexo (feat. Wisin & Yandel) - Single","releaseDate":"2011-01-01T08:00:00Z"},
            {"wrapperType":"collection","artistId":43,"collectionId":12,"artistName":"Don Omar feat. Wisin & Yandel","collectionName":"Ella y Yo (Remix) - Single","releaseDate":"2006-01-01T08:00:00Z"},
            {"wrapperType":"collection","artistId":44,"collectionId":13,"artistName":"Aventura (feat. Wisin & Yandel)","collectionName":"All Up 2 You - Single","releaseDate":"2009-01-01T08:00:00Z"}]}"""
        val forWy = AppleMusicArtistPage.completeFromLookup(none, all, "40", wy)
        assertEquals("co-primary with Daddy Yankee", listOf("10"), forWy.singles.map { it.appleId })
        assertEquals("guests (one only after «feat.», one after «(feat.»)", listOf("11", "13", "12"), forWy.appearsOn.map { it.appleId })
    }

    @Test
    fun `a studio album whose title looks like a compilation stays an album when only the albums have more`() {
        // Cristian Castro's studio «Lo Mejor de Mí» (1997) and a «Vol. 2» studio record.
        val lookup = """{"resultCount":3,"results":[
            {"wrapperType":"artist","artistId":7,"artistName":"Cristian Castro"},
            {"wrapperType":"collection","artistId":7,"collectionId":1,"artistName":"Cristian Castro","collectionName":"Lo Mejor de Mí","releaseDate":"1997-01-01T08:00:00Z"},
            {"wrapperType":"collection","artistId":7,"collectionId":2,"artistName":"Cristian Castro","collectionName":"Mi Amigo el Príncipe Vol. 2","releaseDate":"2011-01-01T08:00:00Z"}]}"""
        val none = AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList())
        val albumsOnly = AppleMusicArtistPage.completeFromLookup(none, setOf(AppleMusicArtistPage.Shelf.ALBUMS), "7", lookup)
        assertEquals(listOf("2", "1"), albumsOnly.studioAlbums.map { it.appleId })
        assertTrue(albumsOnly.compilations.isEmpty())
        val both = AppleMusicArtistPage.completeFromLookup(
            none, setOf(AppleMusicArtistPage.Shelf.ALBUMS, AppleMusicArtistPage.Shelf.COMPILATIONS), "7", lookup,
        )
        assertEquals("both have more: the title decides", listOf("2", "1"), both.compilations.map { it.appleId })
    }

    // ── Round 6 (owner 2026-12-03, «haz la 1»): «Aparece en» past Apple's 20 from the same iTunes lookup. Real answers of 2026-12-03. ──

    private fun lookupCredits(name: String): Map<String, Pair<String, String>> {
        val results = kotlinx.serialization.json.Json.parseToJsonElement(fixture(name)).let {
            (it as kotlinx.serialization.json.JsonObject)["results"] as kotlinx.serialization.json.JsonArray
        }
        return results.mapNotNull { element ->
            val o = element as kotlinx.serialization.json.JsonObject
            fun s(key: String) = (o[key] as? kotlinx.serialization.json.JsonPrimitive)?.content
            if (s("wrapperType") != "collection") null else s("collectionId")!! to (s("artistId")!! to s("artistName").orEmpty())
        }.toMap()
    }

    @Test
    fun `the lookup's other artists' records go to Aparece en, a co-primary credit to the artist's own shelves`() {
        // Bad Bunny (us, 1126808565): «Sencillos y EP» and «Aparece en» both past their See All page's 20.
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_bad_bunny_us.html")))
        val singles = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_singles_bad_bunny_us.html")))
        val appears = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_appears_on_albums_bad_bunny_us.html")))
        assertTrue(singles.hasMore && appears.hasMore)
        val seen = onPage.copy(
            singles = AppleMusicArtistPage.withSeeAll(onPage.singles, singles.albums) { it.appleId },
            appearsOn = AppleMusicArtistPage.withSeeAll(onPage.appearsOn, appears.albums) { it.appleId },
        )
        val overflowing = setOf(AppleMusicArtistPage.Shelf.SINGLES, AppleMusicArtistPage.Shelf.APPEARS_ON, AppleMusicArtistPage.Shelf.PLAYLISTS)
        val full = AppleMusicArtistPage.completeFromLookup(seen, overflowing, "1126808565", fixture("itunes_lookup_albums_bad_bunny_us.json"))
        val credits = lookupCredits("itunes_lookup_albums_bad_bunny_us.json")
        val addedAppears = full.appearsOn.drop(seen.appearsOn.size)
        val addedSingles = full.singles.drop(seen.singles.size)
        assertTrue("more than Apple's 20", addedAppears.isNotEmpty())
        assertEquals("Apple's own first, as they were", seen.appearsOn, full.appearsOn.take(seen.appearsOn.size))
        for (album in addedAppears) {
            val (artistId, credit) = credits.getValue(album.appleId)
            assertTrue(album.title, artistId != "1126808565" && !credit.contains("Bad Bunny"))
            assertEquals("the primary artist as its subtitle", credit, album.subtitle)
        }
        assertTrue("guest records never on an own shelf (row 319)", addedSingles.none { credits.getValue(it.appleId).first != "1126808565" && !credits.getValue(it.appleId).second.contains("Bad Bunny") })
        assertTrue("a co-primary single («J Balvin & Bad Bunny») joins his singles", addedSingles.any { credits.getValue(it.appleId).first != "1126808565" })
        val shown = (seen.studioAlbums + seen.singles + seen.liveAlbums + seen.compilations + seen.appearsOn).mapTo(HashSet()) { it.appleId }
        val added = addedAppears + addedSingles
        assertTrue("never one already shown", added.none { it.appleId in shown })
        assertEquals("never twice", added.size, added.distinctBy { it.appleId }.size)
        assertEquals("the albums shelf was complete: nothing added", seen.studioAlbums, full.studioAlbums)
    }

    @Test
    fun `the search page adds the artist's other Apple Music playlists, only when the playlists shelf has more`() = kotlinx.coroutines.runBlocking {
        // Real answers of 2026-12-03: Bad Bunny (us) and Taylor Swift (mx), whose «Artist Playlists» See All pages stop at 20.
        val found = requireNotNull(AppleMusicArtistPage.parseSearchPlaylists(fixture("search_bad_bunny_us.html"), "Bad Bunny"))
        assertTrue(found.all { it.curator!!.startsWith("Apple Music") })
        assertTrue("named after the artist", found.all { it.title.contains("Bad Bunny") })
        assertTrue("«Trap Bunny», «Sad Bunny» are no Bad Bunny playlist", found.none { it.title == "Trap Bunny" || it.title == "Sad Bunny" })
        assertTrue("not curated by Apple Music", found.none { it.title == "Up Next: Bad Bunny" })
        for ((artist, files) in listOf(
            Triple("Bad Bunny", "https://music.apple.com/us/artist/bad-bunny-test/1126808565", "bad_bunny_us") to "Bad Bunny",
            Triple("Taylor Swift", "https://music.apple.com/mx/artist/taylor-swift-test/159260351", "taylor_swift_mx") to "Taylor Swift",
        )) {
            val (name, url, suffix) = artist
            val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_$suffix.html")))
                .copy(pageUrl = url, artistName = files, store = url.split('/')[3])
            val searched = ArrayList<String>()
            val done = AppleMusicArtistPage.complete(
                page,
                null,
                { u -> if (u.endsWith("/playlists")) AppleMusicArtistPage.parseSeeAll(fixture("see_all_playlists_$suffix.html")) else AppleMusicArtistPage.SeeAllPage(emptyList(), emptyList(), false) },
                { store, term -> searched += "$store:$term"; fixture("search_$suffix.html") },
            ) { _, _, _ -> """{"resultCount":0,"results":[]}""" }
            assertTrue(done.complete)
            assertEquals("one search page", listOf("${page.store}:$name"), searched)
            val seeAll = requireNotNull(AppleMusicArtistPage.parseSeeAll(fixture("see_all_playlists_$suffix.html")))
            val shownBefore = AppleMusicArtistPage.withSeeAll(page.playlists, seeAll.playlists) { it.appleId }
            val extra = done.sections.playlists.drop(shownBefore.size)
            assertTrue("$name: playlists the See All page does not show", extra.isNotEmpty())
            assertTrue(extra.none { e -> shownBefore.any { it.appleId == e.appleId } })
        }
        // A playlists shelf that fits on its See All page: no search at all.
        val mj = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_michael_jackson_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/mj-test/32940", artistName = "Michael Jackson")
        var searches = 0
        AppleMusicArtistPage.complete(mj, null, { AppleMusicArtistPage.SeeAllPage(emptyList(), emptyList(), false) }, { _, _ -> searches++; "" }) { _, _, _ -> "{}" }
        assertEquals(0, searches)
    }

    @Test
    fun `a search page's playlists are the artist's only with the whole name at their head, never a longer artist's`() {
        fun playlist(id: String, title: String) =
            """{"contentDescriptor":{"kind":"playlist","identifiers":{"storeAdamID":"$id"}},"titleLinks":[{"title":"$title"}],"subtitleLinks":[{"title":"Apple Music Pop"}]}"""
        val page = """<script type="application/json" id="serialized-server-data">{"data":[{"data":{"sections":[
            {"id":"bubble-section - artist","items":[
              {"contentDescriptor":{"kind":"artist","identifiers":{"storeAdamID":"1"}},"title":"Prince Royce"},
              {"contentDescriptor":{"kind":"artist","identifiers":{"storeAdamID":"2"}},"title":"Prince"}]},
            {"id":"square-section - playlist","items":[
              ${playlist("pl.a", "Prince Essentials")}, ${playlist("pl.b", "Prince Royce: Esenciales")}, ${playlist("pl.c", "Prince: Deep Cuts")},
              ${playlist("pl.d", "Prince’s Purple Rain Set List")}, ${playlist("pl.e", "Princesas del Pop")}, ${playlist("pl.f", "Inspired by Prince")}]}
            ]}}]}</script>"""
        assertEquals(listOf("pl.a", "pl.c", "pl.d"), AppleMusicArtistPage.parseSearchPlaylists(page, "Prince")!!.map { it.appleId })
        assertEquals(listOf("pl.b"), AppleMusicArtistPage.parseSearchPlaylists(page, "Prince Royce")!!.map { it.appleId })
        assertTrue(AppleMusicArtistPage.leadsWithArtist("Selena Essentials", "Selena"))
        assertFalse(AppleMusicArtistPage.leadsWithArtist("Selena Gomez Essentials", "Selena"))
        assertTrue(AppleMusicArtistPage.leadsWithArtist("Juanes: vídeos imprescindibles", "Juanes"))
    }

    @Test
    fun `a lookup at iTunes' 200 is asked again newest first and both are joined`() = kotlinx.coroutines.runBlocking {
        // Drake (us, 271256): 200 collections by default order, 225 with the newest ones.
        val onPage = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_drake_us.html")))
            .copy(pageUrl = "https://music.apple.com/us/artist/drake-test/271256")
        val pages = mapOf(
            "full-albums" to "see_all_full_albums_drake_us.html",
            "singles" to "see_all_singles_drake_us.html",
            "appears-on-albums" to "see_all_appears_on_albums_drake_us.html",
            "playlists" to "see_all_playlists_drake_us.html",
        )
        val asked = ArrayList<Boolean>()
        val done = AppleMusicArtistPage.complete(
            onPage,
            null,
            { url -> pages[url.substringAfterLast('/')]?.let { AppleMusicArtistPage.parseSeeAll(fixture(it)) } },
        ) { _, _, recent ->
            asked += recent
            fixture(if (recent) "itunes_lookup_recent_albums_drake_us.json" else "itunes_lookup_albums_drake_us.json")
        }
        assertTrue(done.complete)
        assertEquals("the default order, then the newest", listOf(false, true), asked)
        val one = AppleMusicArtistPage.completeFromLookup(
            done.sections.copy(appearsOn = done.sections.appearsOn.take(20), singles = onPage.singles),
            done.overflowing, "271256", fixture("itunes_lookup_albums_drake_us.json"),
        )
        assertTrue("the newest ones add «Aparece en» records", done.sections.appearsOn.size > one.appearsOn.size)
        val shownByApple = AppleMusicArtistPage.withSeeAll(
            onPage.appearsOn, AppleMusicArtistPage.parseSeeAll(fixture("see_all_appears_on_albums_drake_us.html"))!!.albums,
        ) { it.appleId }.size
        val added = done.sections.appearsOn.drop(shownByApple)
        assertTrue(added.size > 20)
        val elsewhere = (done.sections.studioAlbums + done.sections.singles).mapTo(HashSet()) { it.appleId }
        assertTrue("never one another shelf shows", added.none { it.appleId in elsewhere })
        assertEquals("never twice", added.size, added.distinctBy { it.appleId }.size)
    }

    /**
     * Row 1069 (owner, beta9: «quiero ese orden y esos tamaños de todos los elementos», Apple Music's artist page). Coldplay's us page
     * fetched on 2026-12-10, trimmed to its «Essential Albums», «Albums» and «More To Hear» shelves.
     */
    @Test
    fun `the essential albums are read with Apple's note and the year another shelf gives them`() {
        val page = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us_essentials.html")))
        assertEquals(
            listOf(
                AppleMusicArtistPage.Essential(
                    "1122775993", "A Rush of Blood to the Head", "In a tiny room in Liverpool, Coldplay created their big bang.", 2002,
                ),
                AppleMusicArtistPage.Essential(
                    "1122782080", "Parachutes", "The stars begin to shine for four doubt-wracked friends.", 2000,
                ),
            ),
            page.essentials,
        )
        // «More To Hear» («Más para escuchar») holds Apple Music radio stations only: nothing Aura can open, never read.
        assertTrue(page.studioAlbums.none { it.appleId.startsWith("ra.") })
        // A page without the shelf has none.
        assertTrue(requireNotNull(AppleMusicArtistPage.parse(fixture("artist_marcos_witt_us.html"))).essentials.isEmpty())
    }

    // Owner 2026-12-16 («el orden de su discografía de Apple Music… sí o sí»): an artist whose first iTunes hit is a namesake, or whom the
    // phone's own store does not have, still gets his Apple page.

    @Test
    fun `the next hit with exactly that name is picked once the first is passed over`() {
        val body = fixture("itunes_search_marcos_witt_us.json")
        assertEquals("6557918", AppleMusicArtistPage.artistIdOf("https://music.apple.com/us/artist/marcos-witt/6557918"))
        assertEquals(
            "https://music.apple.com/us/artist/marcos-witt/1823732922",
            AppleMusicArtistPage.pickArtistPageUrl(body, "Marcos Witt", excluding = setOf("6557918")),
        )
        assertEquals(
            "https://music.apple.com/us/artist/marcos-witt/1889503841",
            AppleMusicArtistPage.pickArtistPageUrl(body, "Marcos Witt", excluding = setOf("6557918", "1823732922")),
        )
        assertNull(
            "no other exact name, never «Marcos Guerra Witt»",
            AppleMusicArtistPage.pickArtistPageUrl(body, "Marcos Witt", excluding = setOf("6557918", "1823732922", "1889503841")),
        )
    }

    @Test
    fun `a store with no artist of that name asks the US one, and a failed search is no answer`() = kotlinx.coroutines.runBlocking {
        val body = fixture("itunes_search_marcos_witt_us.json")
        val asked = ArrayList<String>()
        val found = AppleMusicArtistPage.findArtistPage("Marcos Witt", "MX", emptySet()) { store ->
            asked.add(store)
            AppleMusicArtistPage.SearchAnswer(200, if (store == "us") body else """{"resultCount":0,"results":[]}""")
        }
        assertEquals(listOf("mx", "us"), asked)
        assertEquals("https://music.apple.com/us/artist/marcos-witt/6557918", found?.url)
        // Found in the phone's store: the US one is not asked.
        asked.clear()
        AppleMusicArtistPage.findArtistPage("Marcos Witt", "mx", emptySet()) { store -> asked.add(store); AppleMusicArtistPage.SearchAnswer(200, body) }
        assertEquals(listOf("mx"), asked)
        // Nowhere: no page (a definitive answer); the network failing: null (asked again later).
        val none = AppleMusicArtistPage.findArtistPage("Nadie Así", "mx", emptySet()) { AppleMusicArtistPage.SearchAnswer(200, body) }
        assertNull(none?.url)
        assertNotNull(none)
        assertNull(AppleMusicArtistPage.findArtistPage("Marcos Witt", "mx", emptySet()) { null })
        assertNull(AppleMusicArtistPage.findArtistPage("Marcos Witt", "mx", emptySet()) { AppleMusicArtistPage.SearchAnswer(503, null) })
        // A store iTunes does not serve (400): the US one.
        val served = AppleMusicArtistPage.findArtistPage("Marcos Witt", "zz", emptySet()) { store ->
            AppleMusicArtistPage.SearchAnswer(if (store == "us") 200 else 400, if (store == "us") body else null)
        }
        assertEquals("https://music.apple.com/us/artist/marcos-witt/6557918", served?.url)
    }

    @Test
    fun `row 1332 - one search gives the other exact-name hits, so the namesakes are tried without searching again`() = kotlinx.coroutines.runBlocking {
        val body = fixture("itunes_search_marcos_witt_us.json")
        assertEquals(
            listOf(
                "https://music.apple.com/us/artist/marcos-witt/6557918",
                "https://music.apple.com/us/artist/marcos-witt/1823732922",
                "https://music.apple.com/us/artist/marcos-witt/1889503841",
            ),
            AppleMusicArtistPage.pickArtistPageUrls(body, "Marcos Witt"),
        )
        val found = AppleMusicArtistPage.findArtistPage("Marcos Witt", "us", emptySet()) { AppleMusicArtistPage.SearchAnswer(200, body) }
        assertEquals("https://music.apple.com/us/artist/marcos-witt/6557918", found?.url)
        assertEquals(
            listOf("https://music.apple.com/us/artist/marcos-witt/1823732922", "https://music.apple.com/us/artist/marcos-witt/1889503841"),
            found?.others,
        )
    }
}

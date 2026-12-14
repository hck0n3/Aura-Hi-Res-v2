package iad1tya.echo.music.spotify

import iad1tya.echo.music.spotify.models.SpotifyArtist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03, round 2 («Oyentes mensuales», «Se incluye en», «This Is» precargada, «Populares en orden real», la biografía de
 * Spotify). The fixture is the REAL anonymous-token `queryArtistOverview` answer for Miel San Marcos fetched on 2026-12-03, trimmed to
 * the fields read (8 of its 20 «Discovered on» entries kept, two of them Spotify's `GenericError` placeholders).
 */
class SpotifyArtistInfoTest {

    private fun overview(): JsonObject {
        val text = requireNotNull(javaClass.getResource("/spotify/artist_overview_miel_san_marcos.json")).readText()
        return Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
    }

    @Test
    fun `the artist is the first search hit with exactly that name`() {
        // The real search answer lists two artists named «Miel San Marcos»; the first one is the band.
        val hits = listOf(
            SpotifyArtist(id = "7zpvy5B9gb5KprNUzNCOEE", name = "Miel San Marcos"),
            SpotifyArtist(id = "5SmoAP1TL5vizs2qdWBMl6", name = "Miel San Marcos"),
            SpotifyArtist(id = "6RXroHlPtWzvWow1vrwggt", name = "Josh Morales Miel San Marcos"),
        )
        assertEquals("7zpvy5B9gb5KprNUzNCOEE", SpotifyArtistInfo.pickArtistId(hits, "MIEL SAN MÁRCOS"))
        assertNull(SpotifyArtistInfo.pickArtistId(hits.drop(2), "Miel San Marcos"))
        assertNull(SpotifyArtistInfo.pickArtistId(hits, " "))
    }

    @Test
    fun `monthly listeners, biography, top tracks, This Is and the playlists that include the artist are read`() {
        val info = requireNotNull(SpotifyArtistInfo.parseOverview(overview(), "7zpvy5B9gb5KprNUzNCOEE", "Miel San Marcos"))
        assertEquals(3_004_978L, info.monthlyListeners)
        assertTrue(info.biography!!.startsWith("Miel San Marcos es una de las bandas cristianas"))
        assertEquals(10, info.topTracks.size)
        val first = info.topTracks.first()
        assertEquals("No Hay Lugar Más Alto (En Vivo) [feat. Christine D'clario]", first.name)
        assertEquals(listOf("Miel San Marcos", "Christine D'Clario"), first.artists.map { it.name })
        assertEquals(488_333, first.durationMs)
        assertEquals("Los Muros Caerán", info.topTracks[1].name)

        assertEquals("37i9dQZF1DZ06evO4tYhX2", info.thisIs?.id)
        assertEquals("This Is Miel San Marcos", info.thisIs?.name)
        val included = info.includedIn.map { it.name }
        assertTrue("This Is is not repeated", "This Is Miel San Marcos" !in included)
        // «Featuring» (Spotify's own lists) first, then «Discovered on»; the GenericError entries are skipped.
        assertEquals(listOf("Éxitos Cristianos", "Spotify Singles: Holiday Collection"), included.take(2))
        assertTrue("a «Discovered on» list, trimmed", included.any { it.endsWith("| INTIMIDAD CON DIOS") })
        assertTrue(included.size <= SpotifyArtistInfo.MAX_INCLUDED_IN)
        assertEquals(included.size, included.distinct().size)
        assertTrue(info.includedIn.all { it.images.isNotEmpty() })
    }

    @Test
    fun `monthly listeners are written in full, grouped the way the language groups them`() {
        assertEquals("3.004.978", SpotifyArtistInfo.formatListeners(3_004_978L, java.util.Locale.forLanguageTag("es-ES")))
        assertEquals("3,004,978", SpotifyArtistInfo.formatListeners(3_004_978L, java.util.Locale.US))
        assertEquals("21,418,619", SpotifyArtistInfo.formatListeners(21_418_619L, java.util.Locale.forLanguageTag("es-MX")))
    }

    // ── Round 3: «el último lanzamiento… lo compare de YouTube Music, Apple Music y Spotify». Real anonymous-token answers of 2026-12-03,
    // trimmed to `discography` (`latest` and the first album and single; for Juanes also his 10th album, the one dated to the year). ──

    private fun overviewOf(fixture: String): JsonObject {
        val text = requireNotNull(javaClass.getResource("/spotify/$fixture")) { "missing fixture $fixture" }.readText()
        return Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
    }

    @Test
    fun `the latest release is Spotify's latest card, with its exact day`() {
        val msm = requireNotNull(SpotifyArtistInfo.parseOverview(overview(), "7zpvy5B9gb5KprNUzNCOEE", "Miel San Marcos")?.latestRelease)
        assertEquals("7nKA7YfMZhUFzy8ZCAgEX9", msm.id)
        assertEquals("Nada Es Imposible (Live)", msm.name)
        assertEquals("2026-11-27", msm.releaseDate)
        assertEquals(2026, msm.year)
        assertEquals("https://i.scdn.co/image/ab67616d0000b27327d63063aaafb79e70d9d8b4", msm.artwork)
        val juanes = requireNotNull(SpotifyArtistInfo.parseOverview(overviewOf("artist_overview_juanes.json"), "0UWZUmn7sybxMCqrw9tGa7", "Juanes"))
        assertEquals("Moster Inc.", juanes.latestRelease?.name)
        assertEquals("2026-12-01", juanes.latestRelease?.releaseDate)
    }

    @Test
    fun `without a latest card it is the newest of the first album and the first single`() {
        // Bad Bunny's real answer has no `latest`: the single «Super Bowl LX Halftime Show (Live)» (2026-02-08) is newer than the album
        // «DeBÍ TiRAR MáS FOToS» (2025-01-05).
        val info = requireNotNull(SpotifyArtistInfo.parseOverview(overviewOf("artist_overview_bad_bunny.json"), "4q3ewBCX7sLwd24euuV69X", "Bad Bunny"))
        assertEquals("Super Bowl LX Halftime Show (Live)", info.latestRelease?.name)
        assertEquals("2026-02-08", info.latestRelease?.releaseDate)
        assertEquals("28vAC4dZDuZTEZ2gfM1mWq", info.latestRelease?.id)
    }

    @Test
    fun `a date Spotify only knows to the year has no day`() {
        // Juanes' «P.A.R.C.E. (Deluxe Version)»: `{"day":1,"month":1,"precision":"YEAR","year":2010}` — January 1st is a filler.
        val albums = overviewOf("artist_overview_juanes.json")["discography"]!!.jsonObject["albums"]!!.jsonObject["items"]!!.jsonArray
        val parce = requireNotNull(SpotifyArtistInfo.releaseOf(albums[1].jsonObject["releases"]!!.jsonObject["items"]!!.jsonArray[0]))
        assertEquals("P.A.R.C.E. (Deluxe Version)", parce.name)
        assertNull(parce.releaseDate)
        assertEquals(2010, parce.year)
        assertNull(SpotifyArtistInfo.latestReleaseOf(null))
    }

    @Test
    fun `an answer that is not an artist reads as nothing`() {
        assertNull(SpotifyArtistInfo.parseOverview(JsonObject(emptyMap()), "x", "Miel San Marcos"))
    }

    @Test
    fun `the artist page's Spotify read carries the related artists, in Spotify's order`() {
        // Round 4 («A los fans también les podría interesar» = YouTube Music + Apple Music + Spotify): the same overview, no request more.
        val text = requireNotNull(javaClass.getResource("/discovery/spotify/artist_union_related_bad_bunny.json")).readText()
        val union = Json.parseToJsonElement(text).jsonObject
        val info = requireNotNull(SpotifyArtistInfo.parseOverview(union, "4q3ewBCX7sLwd24euuV69X", "Bad Bunny"))
        assertEquals(listOf("Rauw Alejandro", "J Balvin", "Tainy", "JHAYCO"), info.relatedArtists.map { it.name })
        assertEquals("1mcTU81TzQhprhouKaTkpq", info.relatedArtists.first().spotifyId)
        assertTrue("an answer without them has none", SpotifyArtistInfo.parseOverview(overview(), "x", "Miel San Marcos")!!.relatedArtists.isEmpty())
    }

    @Test
    fun `the Spotify discography is every release of its albums, singles, compilations and popular groups, each once`() {
        // Round 7 («la combinación de los resultados de Spotify, Apple Music y YouTube Music… su discografía completa»): Michael Jackson's
        // REAL anonymous overview of 2026-12-03, trimmed to `discography`: 8 albums, 5 singles, 8 compilations and 5 popular releases, one
        // of them (XSCAPE) also among the albums.
        val discography = SpotifyArtistInfo.discographyOf(overviewOf("artist_discography_michael_jackson.json")["discography"]!!.jsonObject)
        assertEquals(25, discography.size)
        assertEquals(discography.size, discography.distinctBy { it.id }.size)
        assertEquals("Michael: Songs From The Motion Picture", discography.first().name)
        val byName = discography.associateBy { it.name }
        assertEquals("COMPILATION", byName["Scream"]?.kind)
        assertEquals("SINGLE", byName["Thriller (Steve Aoki Midnight Hour Remix)"]?.kind)
        assertEquals("ALBUM", byName["Thriller"]?.kind)
        assertEquals(1982, byName["Thriller"]?.year)
        assertTrue(byName.values.all { it.artwork?.startsWith("https://i.scdn.co/image/") == true })
        assertTrue(SpotifyArtistInfo.discographyOf(null).isEmpty())
    }

    @Test
    fun `Spotify's Aparece en is each record's first release with its primary artists, once`() {
        // The shape of `queryArtistAppearsOn` (relatedContent.appearsOn) as open-source clients read it; not a recorded answer.
        val union = Json.parseToJsonElement(
            """
            {"relatedContent":{"appearsOn":{"totalCount":3,"items":[
              {"releases":{"items":[{"id":"r1","uri":"spotify:album:r1","name":"Tu Fidelidad","type":"ALBUM",
                "date":{"year":2019,"month":5,"day":3,"precision":"DAY"},
                "coverArt":{"sources":[{"url":"https://i.scdn.co/s","width":64},{"url":"https://i.scdn.co/l","width":640}]},
                "artists":{"items":[{"uri":"spotify:artist:a","profile":{"name":"Danilo Montero"}},{"profile":{"name":"Marcos Witt"}}]}}]}},
              {"releases":{"items":[{"id":"r1","uri":"spotify:album:r1","name":"Tu Fidelidad"}]}},
              {"releases":{"items":[]}}
            ]}}}
            """.trimIndent(),
        ).jsonObject
        val appearsOn = SpotifyArtistInfo.appearsOnOf(union)
        assertEquals(1, appearsOn.size)
        assertEquals("r1", appearsOn[0].release.id)
        assertEquals("Tu Fidelidad", appearsOn[0].release.name)
        assertEquals("2019-05-03", appearsOn[0].release.releaseDate)
        assertEquals("https://i.scdn.co/l", appearsOn[0].release.artwork)
        assertEquals(listOf("Danilo Montero", "Marcos Witt"), appearsOn[0].artists)
        assertTrue(SpotifyArtistInfo.appearsOnOf(null).isEmpty())
        assertTrue("the trimmed overview fixture carries none", SpotifyArtistInfo.appearsOnOf(overview()).isEmpty())
    }

    /** One `queryArtistAppearsOn` page (the shape psst reads: `relatedContent.appearsOn` with `totalCount` and `items`). */
    private fun appearsOnPage(total: Int?, ids: List<String>): JsonObject = Json.parseToJsonElement(
        """{"relatedContent":{"appearsOn":{${total?.let { "\"totalCount\":$it," }.orEmpty()}"items":[""" +
            ids.joinToString(",") { id ->
                """{"releases":{"items":[{"id":"$id","uri":"spotify:album:$id","name":"Record $id","type":"ALBUM",""" +
                    """"artists":{"items":[{"profile":{"name":"Guest $id"}}]}}]}}"""
            } + "]}}}",
    ).jsonObject

    @Test
    fun `row 1239 - every page of Spotify's Aparece en is read, 50 at a time, until its totalCount`() = runBlocking {
        // 120 records: three pages (0, 50, 100); the overview's own first records come after them, each once.
        val asked = ArrayList<Int>()
        val read = SpotifyArtistInfo.allAppearsOn(
            preview = SpotifyArtistInfo.appearsOnOf(appearsOnPage(120, listOf("r0", "r1", "extra"))),
        ) { offset ->
            asked += offset
            appearsOnPage(120, (offset until minOf(offset + SpotifyArtistInfo.APPEARS_ON_PAGE, 120)).map { "r$it" })
        }
        val all = read.items
        assertTrue("every page answered", read.complete)
        assertEquals(listOf(0, 50, 100), asked)
        assertEquals(121, all.size)
        assertEquals("Spotify's order first", "r0", all.first().release.id)
        assertEquals("the overview's record no page brought, last", "extra", all.last().release.id)
        assertEquals(all.size, all.distinctBy { it.release.id }.size)
    }

    @Test
    fun `row 1239 - an empty page ends it, an unanswered one keeps what came before, and it stops at the cap`() = runBlocking {
        // No totalCount: pages until an empty one.
        val noTotal = SpotifyArtistInfo.allAppearsOn(emptyList()) { offset ->
            appearsOnPage(null, if (offset < 100) (offset until offset + 50).map { "n$it" } else emptyList())
        }.items
        assertEquals(100, noTotal.size)
        // The second page unanswered (a rejected hash, no network): the first page's records and the overview's.
        val preview = SpotifyArtistInfo.appearsOnOf(appearsOnPage(3, listOf("p1")))
        val partial = SpotifyArtistInfo.allAppearsOn(preview) { offset -> if (offset == 0) appearsOnPage(300, (0 until 50).map { "q$it" }) else null }
        assertEquals(51, partial.items.size)
        // Review M1: that read is not complete — never kept on the phone as final for a day.
        assertFalse(partial.complete)
        // Nothing answered: the overview's records, as before row 1239 (the query Spotify does not serve: final as the overview was).
        assertEquals(SpotifyArtistInfo.AppearsOnRead(preview, complete = true), SpotifyArtistInfo.allAppearsOn(preview) { null })
        // Second review (M-a): the first page unanswered for another reason (a 429, the network) is no «not served»: partial, asked again.
        assertEquals(
            SpotifyArtistInfo.AppearsOnRead(preview, complete = false),
            SpotifyArtistInfo.allAppearsOn(preview, notServed = { false }) { null },
        )
        // Only the first page asks why: a later one unanswered is partial whatever the reason.
        var why = 0
        val later = SpotifyArtistInfo.allAppearsOn(preview, notServed = { why++; true }) { offset ->
            if (offset == 0) appearsOnPage(300, (0 until 50).map { "w$it" }) else null
        }
        assertFalse(later.complete)
        assertEquals(0, why)
        // A huge list stops at the cap (rule 7: each record is one YouTube Music search).
        val asked = ArrayList<Int>()
        val capped = SpotifyArtistInfo.allAppearsOn(emptyList()) { offset ->
            asked += offset
            appearsOnPage(5000, (offset until offset + 50).map { "c$it" })
        }.items
        val max = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.MAX_SPOTIFY_APPEARS_ON
        assertEquals(max, capped.size)
        assertEquals(max / SpotifyArtistInfo.APPEARS_ON_PAGE, asked.size)
    }

    /** One `queryArtistDiscographyAll` page (`discography.all` with `totalCount` and `items[].releases.items[]`); [type] each release's. */
    private fun discographyPage(total: Int?, ids: List<String>, type: String = "ALBUM"): JsonObject = Json.parseToJsonElement(
        """{"discography":{"all":{${total?.let { "\"totalCount\":$it," }.orEmpty()}"items":[""" +
            ids.joinToString(",") { id ->
                """{"releases":{"items":[{"id":"$id","uri":"spotify:album:$id","name":"Release $id","type":"$type",""" +
                    """"date":{"year":"2020","month":"5","day":"1","precision":"DAY"}}]}}"""
            } + "]}}}",
    ).jsonObject

    @Test
    fun `row 1286 - the whole discography is read 50 at a time until its totalCount, then the overview's releases, each once`() = runBlocking {
        val preview = listOf(SpotifyArtistInfo.Release("d0", "Release d0", null, 2020, null, "ALBUM"), SpotifyArtistInfo.Release("own", "Own", null, 2019, null, "SINGLE"))
        val asked = ArrayList<Int>()
        val read = SpotifyArtistInfo.allDiscography(preview) { offset ->
            asked += offset
            discographyPage(120, (offset until minOf(offset + SpotifyArtistInfo.DISCOGRAPHY_PAGE, 120)).map { "d$it" }, type = "SINGLE")
        }
        assertTrue(read.complete)
        assertEquals(listOf(0, 50, 100), asked)
        assertEquals(121, read.releases.size)
        assertEquals("Spotify's order first", "d0", read.releases.first().id)
        assertEquals("SINGLE", read.releases.first().kind)
        assertEquals("2020-05-01", read.releases.first().releaseDate)
        assertEquals("the overview's release no page brought, last", "own", read.releases.last().id)
        assertEquals(read.releases.size, read.releases.distinctBy { it.id }.size)
    }

    @Test
    fun `row 1286 - a refused query keeps today's overview, a later page unanswered is partial, and it stops at the cap`() = runBlocking {
        val preview = listOf(SpotifyArtistInfo.Release("p1", "P1", null, null, null, "ALBUM"))
        // Spotify does not serve the query (412): the overview's releases, as before, final.
        assertEquals(SpotifyArtistInfo.DiscographyRead(preview, complete = true), SpotifyArtistInfo.allDiscography(preview) { null })
        // The first page unanswered for another reason (429, network): the overview's, asked again later.
        assertEquals(SpotifyArtistInfo.DiscographyRead(preview, complete = false), SpotifyArtistInfo.allDiscography(preview, notServed = { false }) { null })
        // A later page unanswered: what came, never kept as final.
        val partial = SpotifyArtistInfo.allDiscography(preview) { offset -> if (offset == 0) discographyPage(300, (0 until 50).map { "q$it" }) else null }
        assertFalse(partial.complete)
        assertEquals(51, partial.releases.size)
        // No totalCount: until an empty page.
        val noTotal = SpotifyArtistInfo.allDiscography(emptyList()) { offset ->
            discographyPage(null, if (offset < 100) (offset until offset + 50).map { "n$it" } else emptyList())
        }
        assertEquals(100, noTotal.releases.size)
        assertTrue(noTotal.complete)
        // The cap (rule 7): never more than iTunes' own lookup bound, the overview's releases included.
        val asked = ArrayList<Int>()
        val capped = SpotifyArtistInfo.allDiscography(preview) { offset ->
            asked += offset
            discographyPage(5000, (offset until offset + 50).map { "c$it" })
        }
        val max = iad1tya.echo.music.utils.AppleMusicArtistPage.LOOKUP_CAP
        assertEquals(max, capped.releases.size)
        assertEquals(max / SpotifyArtistInfo.DISCOGRAPHY_PAGE, asked.size)
        assertTrue(SpotifyArtistInfo.discographyAllOf(null).isEmpty())
    }

    @Test
    fun `row 1286 review - an expired token (401) is refreshed once per read, never for a refused query (412)`() = runBlocking {
        var refreshes = 0
        var used = false
        val mayRefresh = { !used.also { used = true } }
        val refresh: suspend () -> Boolean = { refreshes++; true }
        val expired = Result.failure<String>(Spotify.SpotifyException(401, "expired"))
        val answers = ArrayDeque(listOf(expired, Result.success("page")))
        assertEquals("page", SpotifyArtistInfo.withFreshToken(mayRefresh, refresh) { answers.removeFirst() }.getOrNull())
        assertEquals(1, refreshes)
        // Once per read: a second 401 of the same read is its answer.
        assertTrue(SpotifyArtistInfo.withFreshToken(mayRefresh, refresh) { expired }.isFailure)
        assertEquals(1, refreshes)
        // A refused query (412) or another failure never mints a token.
        var fresh = false
        val once = { !fresh.also { fresh = true } }
        assertEquals(412, (SpotifyArtistInfo.withFreshToken(once, refresh) { Result.failure<String>(Spotify.SpotifyException(412, "refused")) }
            .exceptionOrNull() as Spotify.SpotifyException).statusCode)
        assertEquals(1, refreshes)
        // No token to be had: the first answer stands.
        assertTrue(SpotifyArtistInfo.withFreshToken({ true }, { false }) { expired }.isFailure)
    }
}

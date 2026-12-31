package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.utils.AppleMusicArtistPage
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/**
 * Owner 2026-12-03: «"Aparece en" y "A los fans podría gustarle" con YouTube Music + Apple Music; separa los álbumes en vivo como Apple
 * Music, sin repetirlos». Only items with a YouTube Music match are ever shown; the merge never repeats an item.
 */
class ArtistExtraSourcesTest {

    private fun album(id: String, title: String, year: Int? = null, vararg artists: String) = AlbumItem(
        browseId = id,
        playlistId = "OLAK_$id",
        title = title,
        artists = artists.map { Artist(it, null) }.ifEmpty { null },
        year = year,
        thumbnail = "",
    )

    private fun artist(id: String, name: String) =
        ArtistItem(id = id, title = name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)

    private fun song(id: String) = SongItem(id = id, title = id, artists = emptyList(), thumbnail = "")

    private fun apple(title: String, subtitle: String?) = AppleMusicArtistPage.Album("a_$title", title, subtitle)

    @Test
    fun `a live album is the same release only with the same year, or with no year when both titles say live`() {
        val poderoso = apple("Poderoso", "1993")
        assertTrue(ArtistExtraSources.sameLiveAlbum(poderoso, album("MPREb_1", "Poderoso", 1993)))
        assertTrue("±1 year", ArtistExtraSources.sameLiveAlbum(poderoso, album("MPREb_1", "Poderoso", 1994)))
        assertFalse("the 2025 studio single of the same name", ArtistExtraSources.sameLiveAlbum(poderoso, album("MPREb_2", "Poderoso - Single", 2025)))
        assertFalse("no year and nothing says live", ArtistExtraSources.sameLiveAlbum(poderoso, album("MPREb_1", "Poderoso")))
        val exaltamos = apple("Te Exaltamos (En Vivo)", "1992")
        assertTrue(ArtistExtraSources.sameLiveAlbum(exaltamos, album("MPREb_3", "Te Exaltamos (En Vivo)")))
        assertFalse(ArtistExtraSources.sameLiveAlbum(exaltamos, album("MPREb_4", "Te Exaltaré", 1992)))
    }

    @Test
    fun `Alex Campos' live albums on his own page are matched to Apple's live shelf`() {
        // Owner 2026-12-21 (Apple Music us page and YouTube Music channel, read that day): «El Concierto» is live, and the stores bracket
        // the same title differently. Before, neither was matched: the album stayed in «Álbumes» and a copy was built for «En vivo».
        val concierto = apple("Derroche de Amor - el Concierto (En Vivo)", "2016")
        val ownConcierto = album("MPREb_c", "Derroche de Amor - El Concierto", 2016)
        val studio = album("MPREb_s", "Derroche de Amor", 2015)
        assertEquals(ownConcierto, ArtistExtraSources.pickLiveMatch(concierto, listOf(studio, ownConcierto), null, setOf(ArtistExtraSources.albumKey("Derroche de Amor"))))
        val acustico = apple("Acústico (El Sonido del Silencio)", "2006")
        val ownAcustico = album("MPREb_a", "Acústico - El Sonido del Silencio", 2006)
        assertEquals(ownAcustico, ArtistExtraSources.pickLiveMatch(acustico, listOf(ownAcustico), null))
        assertTrue(ArtistExtraSources.sameRelease(acustico, ownAcustico))
        assertFalse("the studio album is another release", ArtistExtraSources.sameRelease(concierto, studio))
    }

    @Test
    fun `a searched live album must be credited to this artist`() {
        val live = apple("Recordando Otra Vez - En Vivo desde Los Ángeles", "2004")
        val other = album("MPREb_x", "Recordando Otra Vez (En Vivo)", 2004, "Otro Artista")
        val his = album("MPREb_y", "Recordando Otra Vez (En Vivo)", 2004, "Marcos Witt")
        assertEquals(his, ArtistExtraSources.pickLiveMatch(live, listOf(other, his), "Marcos Witt"))
        assertNull(ArtistExtraSources.pickLiveMatch(live, listOf(other), "Marcos Witt"))
        // On the artist's own page the album needs no credit (YouTube Music leaves it out there).
        val own = album("MPREb_z", "Recordando Otra Vez (En Vivo)", 2004)
        assertEquals(own, ArtistExtraSources.pickLiveMatch(live, listOf(own), null))
        assertNull(
            "Apple's title says live, this one does not: it may be the studio album",
            ArtistExtraSources.pickLiveMatch(live, listOf(album("MPREb_s", "Recordando Otra Vez", 2004)), null),
        )
    }

    @Test
    fun `the live release wins over the studio album of the same title and year`() {
        val studio = album("MPREb_studio", "Avivamiento", 2005)
        val live = album("MPREb_live", "Avivamiento (En Vivo)", 2005)
        assertEquals(live, ArtistExtraSources.pickLiveMatch(apple("Avivamiento (En Vivo)", "2005"), listOf(studio, live), null))
        // Apple files it under the bare title: still the one that says live, never the studio album listed first.
        assertEquals(live, ArtistExtraSources.pickLiveMatch(apple("Avivamiento", "2005"), listOf(studio, live), null))
        assertNull(
            "Apple lists the bare title among the studio albums: a bare YouTube Music album is that one",
            ArtistExtraSources.pickLiveMatch(apple("Avivamiento", "2005"), listOf(studio), null, appleStudioKeys = setOf("avivamiento")),
        )
    }

    @Test
    fun `a single of the same title and year is never taken for the live album`() {
        val enciende = apple("Enciende una Luz", "1999")
        val single = album("MPREb_single", "Enciende una Luz - Single", 1999)
        assertNull(ArtistExtraSources.pickLiveMatch(enciende, listOf(single), null))
        val live = album("MPREb_live", "Enciende una Luz (En Vivo)", 1999)
        assertEquals(live, ArtistExtraSources.pickLiveMatch(enciende, listOf(single, live), null))
        assertNull(
            "two different releases of that title and year, none says live: no guess",
            ArtistExtraSources.pickLiveMatch(enciende, listOf(album("MPREb_a", "Enciende una Luz", 1999), album("MPREb_b", "Enciende una Luz (Deluxe)", 1999)), null),
        )
    }

    @Test
    fun `Poderoso of 1993 is the live album and the 2025 single stays a single`() {
        // Real Apple data (Marcos Witt, us, 2026-12-03): «Poderoso» (1993) on the Live Albums shelf, with no live word in its title.
        val poderoso = apple("Poderoso", "1993")
        val album1993 = album("MPREb_pod", "Poderoso", 1993)
        val single2025 = album("MPREb_pods", "Poderoso - Single", 2025)
        assertEquals(album1993, ArtistExtraSources.pickLiveMatch(poderoso, listOf(single2025, album1993), null))
        assertNull(ArtistExtraSources.pickLiveMatch(poderoso, listOf(single2025), null))
        assertNull(ArtistExtraSources.pickLiveMatch(poderoso, listOf(album("MPREb_x", "Poderoso - Single", 1993), album1993), null))
    }

    @Test
    fun `an appears-on release matches on title, liveness and one of its credited artists`() {
        // Real Apple items (Marcos Witt and Juanes pages, 2026-12-03).
        val coritos = apple("Coritos (En Vivo) [feat. Marcos Witt & Ingrid Rosario] - EP", "Miel San Marcos & Daniel Calveti")
        val match = album("MPREb_c", "Coritos (En Vivo)", 2025, "Miel San Marcos", "Daniel Calveti")
        assertEquals(match, ArtistExtraSources.pickAppearsOnMatch(coritos, listOf(album("MPREb_s", "Coritos", 2025, "Miel San Marcos"), match), "Marcos Witt"))
        assertNull(ArtistExtraSources.pickAppearsOnMatch(coritos, listOf(album("MPREb_o", "Coritos (En Vivo)", 2025, "Otro")), "Marcos Witt"))
        val cien = apple("Cien (feat. Juanes) - Single", "Cultura Tres")
        // Row 1221 (sixth review): a joint credit YouTube sends unlinked counts for its FIRST artist, never another part («Jesse & Joy»).
        val cienYt = album("MPREb_cien", "Cien", 2025, "Cultura Tres & Juanes")
        assertEquals(cienYt, ArtistExtraSources.pickAppearsOnMatch(cien, listOf(cienYt), "Juanes"))
        val cienTwo = album("MPREb_cien", "Cien", 2025, "Cultura Tres", "Juanes")
        assertEquals(cienTwo, ArtistExtraSources.pickAppearsOnMatch(cien, listOf(cienTwo), "Juanes"))
        assertNull(ArtistExtraSources.pickAppearsOnMatch(apple("Song - Single", "Joy"), listOf(album("MPREb_jj", "Song", 2025, "Jesse & Joy")), "Juanes"))
        assertNull(ArtistExtraSources.pickAppearsOnMatch(apple("Cien - Single", "Juanes"), listOf(album("MPREb_cj", "Cien", 2025, "Cultura Tres & Juanes")), "Otro"))
        assertTrue("antonio orozco" in ArtistExtraSources.creditNames("Aitana, Alejandro Sanz, Antonio José & Antonio Orozco"))
    }

    @Test
    fun `a similar artist is a real channel with exactly that name`() {
        val candidates = listOf(artist("MPLAxyz", "Maná"), artist("UCrock", "Maná Rock"), artist("UCmana", "MANA"))
        assertEquals("UCmana", ArtistExtraSources.pickArtistMatch("Maná", candidates)?.id)
        assertNull(ArtistExtraSources.pickArtistMatch("Shakira", candidates))
    }

    @Test
    fun `resolve matches live albums on the page first, searches the rest, and reports a failed search`() = runBlocking {
        val appleSections = AppleMusicArtistPage.Sections(
            liveAlbums = listOf(apple("Poderoso", "1993"), apple("Te Exaltamos (En Vivo)", "1992"), apple("Enciende una Luz", "1999")),
            appearsOn = listOf(apple("Bendito Eres (feat. Marcos Witt) - Single", "Alan Villatoro")),
            similarArtists = listOf(
                AppleMusicArtistPage.Artist("1", "Danilo Montero"),
                AppleMusicArtistPage.Artist("2", "Miel San Marcos"),
                AppleMusicArtistPage.Artist("3", "Marco Barrientos"),
            ),
        )
        val sections = listOf(
            ArtistSection("Álbumes", listOf(album("MPREb_pod", "Poderoso", 1993), album("MPREb_et", "Eterno", 2026)), null),
            ArtistSection("A los fans también les podría gustar", listOf(artist("UCmarco", "Marco Barrientos")), null),
        )
        val queries = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = appleSections,
            artistName = "Marcos Witt",
            artistChannelId = "UCwitt",
            sections = sections,
            searchAlbums = { q ->
                queries.add(q)
                when (q) {
                    "Marcos Witt Te Exaltamos (En Vivo)" -> listOf(album("MPREb_te", "Te Exaltamos (En Vivo)", 1992, "Marcos Witt"))
                    "Marcos Witt Enciende una Luz" -> null // the search failed
                    "Alan Villatoro Bendito Eres (feat. Marcos Witt) - Single" ->
                        listOf(album("MPREb_be", "Bendito Eres", 2018, "Alan Villatoro", "Marcos Witt"))
                    else -> emptyList()
                }
            },
            searchArtists = { q ->
                queries.add(q)
                when (q) {
                    "Danilo Montero" -> listOf(artist("UCdanilo", "Danilo Montero"))
                    "Miel San Marcos" -> listOf(artist("UCotro", "Miel San Marcos Kids"))
                    else -> emptyList()
                }
            },
        )
        assertEquals(listOf("MPREb_pod", "MPREb_te"), resolved.extras.liveAlbums.map { it.id })
        assertEquals(listOf("MPREb_be"), resolved.extras.appearsOn.map { it.id })
        assertEquals("only an exact name, and never one the page already has", listOf("UCdanilo"), resolved.extras.similarArtists.map { it.id })
        assertFalse("«Poderoso» was on the page: no search", queries.any { it.contains("Poderoso") })
        assertFalse("«Marco Barrientos» was on the page: no search", "Marco Barrientos" in queries)
        assertFalse("one search failed: not worth remembering", resolved.complete)
    }

    @Test
    fun `merge moves live albums to their own shelf and unions appears-on and similar without repeats`() {
        val poderoso = album("MPREb_pod", "Poderoso", 1993)
        val sections = listOf(
            ArtistSection("Álbumes", listOf(poderoso, album("MPREb_et", "Eterno", 2026)), null),
            ArtistSection("Sencillos", listOf(album("MPREb_pods", "Poderoso", 2025)), null),
            ArtistSection("En vivo solo", listOf(album("MPREb_dup", "Poderoso", 1993)), null),
            ArtistSection("Featured on", listOf(PlaylistItem("VL1", "Lista", null, null, null, null, null, null)), null),
            ArtistSection("Aparece en", listOf(song("s1")), null),
            ArtistSection("A los fans también les podría gustar", listOf(artist("UCa", "A")), null),
        )
        val extras = ArtistExtraSources.Extras(
            liveAlbums = listOf(poderoso),
            appearsOn = listOf(album("MPREb_be", "Bendito Eres", 2018, "Alan Villatoro")),
            similarArtists = listOf(artist("UCa", "A"), artist("UCb", "B")),
        )
        val merged = ArtistExtraSources.merge(sections, extras, "Álbumes en vivo", "Aparece en", "A los fans podría gustarles")
        val byTitle = merged.associate { it.title to it.items.map { item -> item.id } }
        assertEquals(listOf("MPREb_et"), byTitle["Álbumes"])
        assertEquals("the 2025 single is another release", listOf("MPREb_pods"), byTitle["Sencillos"])
        assertFalse("the same release under another id leaves too; an emptied shelf goes", "En vivo solo" in byTitle)
        assertEquals(listOf("MPREb_pod"), byTitle["Álbumes en vivo"])
        assertEquals("a playlists «featured on» shelf is not the guest shelf", listOf("VL1"), byTitle["Featured on"])
        assertEquals(listOf("s1", "MPREb_be"), byTitle["Aparece en"])
        assertEquals("YouTube Music's first, then Apple's, no repeats", listOf("UCa", "UCb"), byTitle["A los fans también les podría gustar"])
        assertFalse("A los fans podría gustarles" in byTitle)
    }

    @Test
    fun `a collaboration the iTunes appears-on shelf already has is neither searched nor shown twice`() = runBlocking {
        // The iTunes / «feat.» «Aparece en» built by ArtistViewModel: one album and one song (other ids than Apple's matches would have).
        val sections = listOf(
            ArtistSection("Aparece en", listOf(album("MPREb_cor", "Coritos", 2025, "Miel San Marcos"), song("Cien (feat. Juanes)")), null),
        )
        val queries = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(),
                appearsOn = listOf(
                    apple("Coritos (En Vivo) [feat. Marcos Witt & Ingrid Rosario] - EP", "Miel San Marcos & Daniel Calveti"),
                    apple("Cien (feat. Juanes) - Single", "Cultura Tres"),
                ),
                similarArtists = emptyList(),
            ),
            artistName = "Marcos Witt",
            artistChannelId = "UCwitt",
            sections = sections,
            searchAlbums = { q -> queries.add(q); emptyList() },
            searchArtists = { q -> queries.add(q); emptyList() },
        )
        assertTrue("nothing searched: $queries", queries.isEmpty())
        assertTrue(resolved.complete)
        // Apple matches cached from an earlier run are still not added next to the same collaboration.
        val merged = ArtistExtraSources.merge(
            sections,
            ArtistExtraSources.Extras(emptyList(), listOf(album("MPREb_corlive", "Coritos (En Vivo)", 2025, "Miel San Marcos")), emptyList()),
            "L",
            "Aparece en",
            "F",
        )
        assertEquals(listOf("MPREb_cor", "Cien (feat. Juanes)"), merged.single().items.map { it.id })
    }

    @Test
    fun `the see-all has what its shelf shows too, once (row 2361)`() {
        val eterno = album("MPREb_et", "Eterno", 2026)
        val list = listOf(eterno, album("MPREb_pod2", "Poderoso", 1993))
        val shelf = listOf(
            eterno, // the same id
            album("MPREb_pod", "Poderoso", 1993), // the same title under another id
            album("MPREb_te", "Te Exaltamos (En Vivo)", 1992),
            PlaylistItem("VLte", "Sus videos", null, null, null, null, null, null),
        )
        assertEquals(listOf("MPREb_et", "MPREb_pod2", "MPREb_te", "VLte"), ArtistExtraSources.withShelf(list, shelf).map { it.id })
        assertSame(list, ArtistExtraSources.withShelf(list, emptyList()))
        assertSame(list, ArtistExtraSources.withShelf(list, listOf(eterno)))
        // An edition or a year of its own is another release (row 612), a live one a year apart is not.
        val editions = listOf(album("MPREb_d", "Eterno (Deluxe)", 2026), album("MPREb_p94", "Poderoso", 1994))
        assertEquals(list + editions, ArtistExtraSources.withShelf(list, editions))
        val live = listOf(album("MPREb_te2", "Te Exaltamos (En Vivo)", 1993))
        assertSame(live, ArtistExtraSources.withShelf(live, listOf(shelf[2])))
    }

    @Test
    fun `a retry keeps what the partial run found, without repeats`() {
        val partial = ArtistExtraSources.Extras(listOf(album("MPREb_a", "A", 1993)), emptyList(), listOf(artist("UCa", "A")))
        val retry = ArtistExtraSources.Extras(emptyList(), listOf(album("MPREb_b", "B", 2018)), listOf(artist("UCb", "B"), artist("UCa", "A")))
        val union = retry + partial
        assertEquals(listOf("MPREb_a"), union.liveAlbums.map { it.id })
        assertEquals(listOf("MPREb_b"), union.appearsOn.map { it.id })
        assertEquals(listOf("UCb", "UCa"), union.similarArtists.map { it.id })
    }

    @Test
    fun `merge creates the shelves the page lacks and leaves the page alone without Apple data`() {
        val sections = listOf(ArtistSection("Álbumes", listOf(album("MPREb_et", "Eterno", 2026)), null))
        assertSame(sections, ArtistExtraSources.merge(sections, null, "L", "A", "F"))
        assertSame(sections, ArtistExtraSources.merge(sections, ArtistExtraSources.Extras.EMPTY, "L", "A", "F"))
        val merged = ArtistExtraSources.merge(
            sections,
            ArtistExtraSources.Extras(emptyList(), listOf(album("MPREb_be", "Bendito Eres", 2018)), listOf(artist("UCb", "B"))),
            "L",
            "A",
            "F",
        )
        assertEquals(listOf("Álbumes", "A", "F"), merged.map { it.title })
    }

    @Test
    fun `Spotify Se incluye en playlists stay out of Aparece en - Apple guest albums still join`() {
        val spotify = listOf(
            ArtistLists.tile(ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "37i9dQZF1DWUjxqgjSiQ9K"), "Éxitos Cristianos", "Spotify", null),
            ArtistLists.tile(ArtistLists.Key(ArtistLists.Kind.SPOTIFY_PLAYLIST, "-", "2saNaj0SzId7Uk4wI5mSHs"), "ADORACIÓN 2026", "Samuel Elias", null),
        )
        val sections = listOf(
            ArtistSection("Featured on", listOf(PlaylistItem("VL1", "Lista", null, null, null, null, null, null)), null),
            ArtistSection("Aparece en", listOf(song("s1")), null),
        )
        val extras = ArtistExtraSources.Extras(emptyList(), listOf(album("MPREb_be", "Bendito Eres", 2018)), emptyList())
        val merged = ArtistExtraSources.merge(sections, extras, "L", "Aparece en", "F", includedIn = spotify)
        val byTitle = merged.associate { it.title to it.items.map { item -> item.id } }
        assertEquals("Aparece en is album/song collaborations only", listOf("s1", "MPREb_be"), byTitle["Aparece en"])
        assertEquals("Featured-on playlists stay for the Listas coalesce", listOf("VL1"), byTitle["Featured on"])
        assertEquals(merged, ArtistExtraSources.merge(merged, null, "L", "Aparece en", "F", includedIn = spotify))
        val alone = ArtistExtraSources.merge(emptyList(), null, "L", "Aparece en", "F", includedIn = spotify)
        assertTrue("Se incluye en alone does not invent Aparece en", alone.isEmpty())
    }

    @Test
    fun `Apple's editorial playlists become list tiles of their store, in Apple's order, every one of them`() {
        // Juanes' «Artist Playlists» in the mx store (real ids, 2026-12-03).
        val playlists = listOf(
            "pl.392196559bf949beb47406ea4feb85c3" to "Juanes Essentials",
            "pl bad" to "Not route-safe",
            "pl.7a830b42d9a64a29995c5d541275ae44" to "Juanes: vídeos imprescindibles",
            "pl.d9ce6dc5de00439e95298e7a8ab046e1" to "Juanes: Hardwired",
            "pl.45ca795a04fd496c8df7c632a3f0f9de" to "Juanes: canciones de amor",
            "pl.31d515452ec9418e92bb05089627e1c1" to "Setlist: tour 2026 World de Juanes",
            "pl.6" to "Seis",
            "pl.7" to "Siete",
        ).map { (id, title) ->
            AppleMusicArtistPage.Playlist(id, title, "Apple Music Pop latino", "https://is1-ssl.mzstatic.com/x.png/{w}x{h}SC.FPESS05.{f}", null)
        }
        val tiles = ArtistExtraSources.playlistTiles(
            AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList(), playlists = playlists, store = "mx"),
        )
        // Round 4 («quiero todas las playlists de Apple Music: allí hay 9, en Aura solo me salen 6»): no cap, only the unsafe one is left out.
        assertEquals("all eight but the one not route-safe", playlists.size - 1, tiles.size)
        assertEquals(listOf("Seis", "Siete"), tiles.takeLast(2).map { it.title })
        assertEquals("Juanes Essentials", tiles.first().title)
        assertEquals("Apple Music Pop latino", tiles.first().author?.name)
        assertEquals("https://is1-ssl.mzstatic.com/x.png/600x600SC.FPESS05.jpg", tiles.first().thumbnail)
        assertEquals(
            ArtistLists.Key(ArtistLists.Kind.APPLE_PLAYLIST, "mx", "pl.392196559bf949beb47406ea4feb85c3"),
            ArtistLists.keyOf(tiles.first()),
        )
        assertTrue(tiles.none { it.title == "Not route-safe" })
    }

    // ── Round 2: «toda su discografía = YouTube + Apple», «Recopilaciones», «el último lanzamiento que diga Apple» ──

    private fun built(appleId: String, title: String, year: Int?) =
        ArtistLists.tile(ArtistLists.Key(ArtistLists.Kind.APPLE_RELEASE, "us", appleId), title, "Miel San Marcos", null, year?.toString())

    @Test
    fun `an Apple release is the same YouTube Music release by title, liveness and year`() {
        // Real titles: Apple's «Nada Es Imposible (Deluxe Edition) - Single» and «Nada Es Imposible (Live) - Single» (2026).
        val deluxe = AppleMusicArtistPage.Album("6832872349", "Nada Es Imposible (Deluxe Edition) - Single", "2026")
        val live = AppleMusicArtistPage.Album("6832602656", "Nada Es Imposible (Live) - Single", "2026")
        val ytStudio = album("MPREb_n", "Nada Es Imposible", 2026, "Planetshakers", "Miel San Marcos")
        val ytLive = album("MPREb_nl", "Nada Es Imposible (Live)", 2026, "Planetshakers", "Miel San Marcos")
        assertTrue(ArtistExtraSources.sameRelease(deluxe, ytStudio))
        assertFalse("a live edition is another release", ArtistExtraSources.sameRelease(deluxe, ytLive))
        assertTrue(ArtistExtraSources.sameRelease(live, ytLive))
        assertFalse("years apart", ArtistExtraSources.sameRelease(deluxe, album("MPREb_old", "Nada Es Imposible", 2019)))
        assertEquals(ytLive, ArtistExtraSources.pickReleaseMatch(live, listOf(ytStudio, ytLive), "Miel San Marcos"))
        assertNull("not credited to the artist", ArtistExtraSources.pickReleaseMatch(live, listOf(album("x", "Nada Es Imposible (Live)", 2026, "Otro")), "Miel San Marcos"))
        assertEquals("Nada Es Imposible (Deluxe Edition)", ArtistExtraSources.displayTitle(deluxe.title))
        assertEquals("Moster Inc.", ArtistExtraSources.displayTitle("Moster Inc. - Single"))
        assertEquals("Single Ladies", ArtistExtraSources.displayTitle("Single Ladies"))
    }

    @Test
    fun `resolve finds Apple's missing releases, builds the one YouTube Music has no album for, and keeps Apple's latest`() = runBlocking {
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(apple("Miel San Marcos 25 Años", "2026"), apple("Pentecostés", "2018")),
            singles = listOf(apple("Dios De Milagros (En Vivo Desde México) - Single", "2026"), apple("Avivamiento (Versión Guatemala) - Single", "2026")),
            compilations = listOf(apple("Lo Mejor", "2015"), apple("Grandes Éxitos", "2010")),
            latestRelease = AppleMusicArtistPage.Album("a_Dios De Milagros (En Vivo Desde México) - Single", "Dios De Milagros (En Vivo Desde México) - Single", null),
        )
        val sections = listOf(
            ArtistSection("Álbumes", listOf(album("MPREb_pen", "Pentecostés", 2018), album("MPREb_lm", "Lo Mejor", 2015)), null),
        )
        val queries = Collections.synchronizedList(ArrayList<String>())
        val builds = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = apple,
            artistName = "Miel San Marcos",
            artistChannelId = "UCmsm",
            sections = sections,
            searchAlbums = { q ->
                queries.add(q)
                when (q) {
                    "Miel San Marcos Miel San Marcos 25 Años" -> listOf(album("MPREb_25", "Miel San Marcos 25 Años", 2026, "Miel San Marcos"))
                    "Miel San Marcos Avivamiento (Versión Guatemala)" -> null // the search failed: nothing built for it
                    else -> emptyList()
                }
            },
            searchArtists = { emptyList() },
            buildRelease = { album ->
                builds.add(album.title)
                ArtistExtraSources.Built(if (album.title.startsWith("Dios")) built(album.appleId, "Dios De Milagros (En Vivo Desde México)", 2026) else null)
            },
            releaseDate = { "2026-08-19T07:00:00Z" },
        )
        assertFalse("«Pentecostés» and «Lo Mejor» are on the page: no search", queries.any { it.contains("Pentecostés") || it.contains("Lo Mejor") })
        assertTrue("searched without the store's « - Single»", "Miel San Marcos Dios De Milagros (En Vivo Desde México)" in queries)
        assertEquals("one search per release, the latest included once", 4, queries.size)
        assertEquals(listOf("MPREb_25"), resolved.extras.albums.map { it.id })
        assertEquals(listOf(built("a_Dios De Milagros (En Vivo Desde México) - Single", "", null).id), resolved.extras.singles.map { it.id })
        assertEquals("the page's own compilation, then nothing for the one with no match", listOf("MPREb_lm"), resolved.extras.compilations.map { it.id })
        assertEquals(resolved.extras.singles.single(), resolved.extras.latest?.item)
        assertEquals("2026-08-19T07:00:00Z", resolved.extras.latest?.releaseDate)
        assertFalse("never built a release whose search failed", builds.any { it.startsWith("Avivamiento") })
        // Round 5 («complétala por medio de Apple Music»): every answered release without an album is built, not only the first.
        assertEquals("every searched release but the matched one and the failed one", queries.size - 2, builds.size)
        assertFalse("a search failed: asked again once", resolved.complete)
    }

    @Test
    fun `merge moves the compilations to their shelf and adds Apple's releases to the album and single shelves at their year`() {
        val lm = album("MPREb_lm", "Lo Mejor", 2015)
        val sections = listOf(
            ArtistSection("Álbumes", listOf(album("MPREb_pen", "Pentecostés", 2018), lm, album("MPREb_old", "Inicio", 2005)), null),
            ArtistSection("Sencillos", listOf(album("MPREb_s1", "Uno", 2025)), null),
        )
        val extras = ArtistExtraSources.Extras(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            albums = listOf(album("MPREb_25", "Miel San Marcos 25 Años", 2026), album("MPREb_mid", "Medio", 2010)),
            singles = listOf(built("6799307691", "Dios De Milagros", 2026), built("1", "Sin año", null)),
            compilations = listOf(lm, built("2", "Grandes Éxitos", 2010)),
        )
        val merged = ArtistExtraSources.merge(sections, extras, "L", "A", "F", albumsTitle = "Álbumes", singlesTitle = "Sencillos y EP", compilationsTitle = "Recopilaciones")
        val byTitle = merged.associate { it.title to it.items.map { item -> item.id } }
        assertEquals(listOf("MPREb_25", "MPREb_pen", "MPREb_mid", "MPREb_old"), byTitle["Álbumes"])
        assertEquals(listOf(extras.singles[0].id, "MPREb_s1", extras.singles[1].id), byTitle["Sencillos"])
        assertEquals(listOf("MPREb_lm", extras.compilations[1].id), byTitle["Recopilaciones"])
        assertFalse("no new shelves when the page has them", "Sencillos y EP" in byTitle)
        val bare = ArtistExtraSources.merge(emptyList(), extras, "L", "A", "F", albumsTitle = "Álbumes", singlesTitle = "Sencillos y EP", compilationsTitle = "Recopilaciones")
        assertEquals(listOf("Recopilaciones", "Álbumes", "Sencillos y EP"), bare.map { it.title })
    }

    @Test
    fun `merge adds a release Apple lists as an album and as a single to one shelf only`() {
        val both = album("MPREb_x", "Equis", 2020)
        val extras = ArtistExtraSources.Extras(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            albums = listOf(both),
            singles = listOf(both, album("MPREb_s", "Ese", 2021)),
        )
        val merged = ArtistExtraSources.merge(emptyList(), extras, "L", "A", "F", albumsTitle = "Álbumes", singlesTitle = "Sencillos y EP")
        val byTitle = merged.associate { it.title to it.items.map { item -> item.id } }
        assertEquals(listOf("MPREb_x"), byTitle["Álbumes"])
        assertEquals(listOf("MPREb_s"), byTitle["Sencillos y EP"])
    }

    private fun juanesShelves() = requireNotNull(
        AppleMusicArtistPage.parse(
            requireNotNull(javaClass.getResource("/apple_music/artist_juanes_mx_shelves.html")) { "missing fixture" }.readText(),
        ),
    )

    @Test
    fun `a studio album Apple also lists among the compilations stays among the albums`() = runBlocking {
        // Real Apple page (Juanes, mx, 2026-12-03): «Loco de Amor (Deluxe Edition)» 2014 and «Mi Sangre» 2004 are on both the «Albums»
        // and the «CompilationAlbums» shelves under the same id; «Mi Sangre» 2005 is a compilation under another id.
        val apple = juanesShelves()
        assertTrue(apple.compilations.any { it.appleId == "1443405858" } && apple.studioAlbums.any { it.appleId == "1443405858" })
        assertEquals(
            listOf("6825044183", "1821208005", "1624809917", "1492138264"),
            ArtistExtraSources.ownCompilations(apple).map { it.appleId },
        )
        val loco = album("MPREb_loco", "Loco de Amor", 2014, "Juanes")
        val sangre = album("MPREb_sangre", "Mi Sangre", 2004, "Juanes")
        val sections = listOf(ArtistSection("Álbumes", listOf(loco, sangre), null))
        val resolved = ArtistExtraSources.resolve(
            apple = apple.copy(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList()),
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = sections,
            searchAlbums = { emptyList() },
            searchArtists = { emptyList() },
        )
        assertFalse(resolved.extras.compilations.any { it.id == loco.id || it.id == sangre.id })
        val merged = ArtistExtraSources.merge(sections, resolved.extras, "L", "A", "F", albumsTitle = "Álbumes", compilationsTitle = "Recopilaciones")
        assertEquals(listOf(loco.id, sangre.id), merged.single { it.title == "Álbumes" }.items.map { it.id }.filter { it == loco.id || it == sangre.id })
    }

    @Test
    fun `a version the other title does not have is another release`() {
        // Real Apple singles (Juanes, mx): «Una Noche Contigo» and «Una Noche Contigo (Versión Cumbia)», both 2025.
        val singles = juanesShelves().singles
        val cumbia = singles.single { it.appleId == "1850557597" }
        val plain = singles.single { it.appleId == "1851298605" }
        val ytPlain = album("MPREb_unc", "Una Noche Contigo", 2025, "Juanes")
        val ytCumbia = album("MPREb_uncc", "Una Noche Contigo (Versión Cumbia)", 2025, "Juanes")
        assertFalse(ArtistExtraSources.sameRelease(cumbia, ytPlain))
        assertTrue(ArtistExtraSources.sameRelease(cumbia, ytCumbia))
        assertTrue(ArtistExtraSources.sameRelease(plain, ytPlain))
        assertFalse(ArtistExtraSources.sameRelease(plain, ytCumbia))
        // Without a year only the version tells an old release apart: «La Camisa Negra (Versión Cumbia)» is not the 2005 song.
        val camisaNoYear = singles.single { it.appleId == "1847708952" }.copy(subtitle = null)
        assertFalse(ArtistExtraSources.sameRelease(camisaNoYear, album("MPREb_cn", "La Camisa Negra", 2005, "Juanes")))
        assertFalse(ArtistExtraSources.sameRelease(AppleMusicArtistPage.Album("1", "Ganas [Remix] - Single", null), album("x", "Ganas", 2025)))
        assertFalse(ArtistExtraSources.sameRelease(AppleMusicArtistPage.Album("1", "Ganas (feat. Otro) - Single", null), album("x", "Ganas", 2019)))
        assertTrue(
            "a guest only one store writes is no other release when both years agree",
            ArtistExtraSources.sameRelease(AppleMusicArtistPage.Album("1", "Ganas (feat. Otro) - Single", "2025"), album("x", "Ganas", 2025)),
        )
        // Edition words are no version.
        assertTrue(ArtistExtraSources.sameRelease(juanesShelves().studioAlbums.single { it.appleId == "1707040796" }, album("y", "Vida Cotidiana", 2023)))
        assertEquals(emptySet<String>(), ArtistExtraSources.versionMarkers("Un Día Normal (20th Anniversary Remastered)"))
        assertEquals(emptySet<String>(), ArtistExtraSources.versionMarkers("Dios De Milagros (En Vivo Desde México) - Single"))
    }

    @Test
    fun `an old release of the same title never becomes the latest one`() = runBlocking {
        // Juanes' real «Latest Release» card is «Moster Inc. - Single» (2026, from the singles shelf). A same-title release of 2019 on the
        // page, or a cumbia single the page only has in its plain version, is not it.
        val apple = juanesShelves()
        assertEquals(2026, apple.latestRelease?.year)
        val old = album("MPREb_old", "Moster Inc.", 2019, "Juanes")
        val queries = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList(), latestRelease = apple.latestRelease),
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = listOf(ArtistSection("Sencillos", listOf(old), null)),
            searchAlbums = { q -> queries.add(q); listOf(old) },
            searchArtists = { emptyList() },
        )
        assertEquals(listOf("Juanes Moster Inc."), queries)
        assertNull(resolved.extras.latest)
        val cumbia = apple.singles.single { it.appleId == "1847708952" }.copy(subtitle = null)
        val camisa = album("MPREb_cn", "La Camisa Negra", 2005, "Juanes")
        val second = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList(), latestRelease = cumbia),
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = listOf(ArtistSection("Sencillos", listOf(camisa), null)),
            searchAlbums = { listOf(camisa) },
            searchArtists = { emptyList() },
        )
        assertNull(second.extras.latest)
    }

    @Test
    fun `another artist's record on a guest shelf is neither the latest release nor one the artist already has`() = runBlocking {
        // Row 319: only the page's own shelves compete. Real Apple items (Juanes, mx): the latest «Moster Inc. - Single» (2026) and the
        // single «La Explosión - Single» (2026); the page's «Aparece en» holds same-title records of another artist.
        val apple = juanesShelves()
        val explosion = apple.singles.single { it.appleId == "6823252838" }
        val guestMoster = album("MPREb_gm", "Moster Inc.", 2026, "Otro Artista")
        val guestExplosion = album("MPREb_ge", "La Explosión", 2026, "Otro Artista")
        val ownMoster = album("MPREb_om", "Moster Inc.", 2026, "Juanes")
        val ownExplosion = album("MPREb_oe", "La Explosión", 2026, "Juanes")
        val queries = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(emptyList(), emptyList(), emptyList(), singles = listOf(explosion), latestRelease = apple.latestRelease),
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = listOf(ArtistSection("Aparece en", listOf(guestMoster, guestExplosion), null)),
            searchAlbums = { q ->
                queries.add(q)
                when (q) {
                    "Juanes Moster Inc." -> listOf(guestMoster, ownMoster)
                    "Juanes La Explosión" -> listOf(guestExplosion, ownExplosion)
                    else -> emptyList()
                }
            },
            searchArtists = { emptyList() },
        )
        assertEquals(setOf("Juanes Moster Inc.", "Juanes La Explosión"), queries.toSet())
        assertEquals(ownMoster, resolved.extras.latest?.item)
        assertEquals(listOf(ownExplosion.id), resolved.extras.singles.map { it.id })
    }

    @Test
    fun `a new artist costs a bounded number of searches, never more than the shared limit at a time`() = runBlocking {
        // Juanes' real page (mx), its live, appears-on and similar shelves filled up to Apple's 12 each, nothing of it on the page.
        val real = juanesShelves()
        fun <T> twelve(items: List<T>, copy: (T, Int) -> T) = (0 until 12).map { i -> copy(items[i % items.size], i) }
        val apple = real.copy(
            liveAlbums = twelve(real.liveAlbums) { a, i -> a.copy(appleId = "live$i", title = "${a.title} $i") },
            appearsOn = twelve(real.appearsOn) { a, i -> a.copy(appleId = "app$i", title = "${a.title} $i") },
            similarArtists = twelve(real.similarArtists) { a, i -> a.copy(appleId = "sim$i", name = "${a.name} $i") },
        )
        val searches = java.util.concurrent.atomic.AtomicInteger()
        val running = java.util.concurrent.atomic.AtomicInteger()
        val peak = java.util.concurrent.atomic.AtomicInteger()
        suspend fun <T> counted(): List<T> {
            searches.incrementAndGet()
            peak.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            kotlinx.coroutines.delay(5)
            running.decrementAndGet()
            return emptyList()
        }
        val builds = java.util.concurrent.atomic.AtomicInteger()
        // The limit the artist page's background matching shares, two of its three permits held by other matching meanwhile.
        val shared = kotlinx.coroutines.sync.Semaphore(3, acquiredPermits = 2)
        val memo = ArtistExtraSources.MatchMemo()
        suspend fun run() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            ArtistExtraSources.resolve(
                apple = apple,
                artistName = "Juanes",
                artistChannelId = "UCjuanes",
                sections = emptyList(),
                searchAlbums = { counted() },
                searchArtists = { counted() },
                buildRelease = { builds.incrementAndGet(); ArtistExtraSources.Built(null) },
                searchLimit = shared,
                memo = memo,
            )
        }
        val resolved = run()
        // Round 4 («quiero que lo complete»): every Apple release, live album, appears-on album and similar artist, at most ONE search each.
        val releases = (listOfNotNull(apple.latestRelease) + apple.singles + apple.studioAlbums + ArtistExtraSources.ownCompilations(apple))
            .distinctBy { it.appleId }
        assertEquals(
            apple.liveAlbums.size + apple.appearsOn.size + apple.similarArtists.size + releases.size,
            searches.get(),
        )
        // Round 5: every release and live album YouTube Music has no album for is built from its songs (none has 4 songs here: no
        // playlist search), each once.
        assertEquals(releases.size + apple.liveAlbums.size, builds.get())
        assertEquals("one search at a time: the shared limit's only free permit", 1, peak.get())
        assertTrue(resolved.complete)
        // Asked again in the session (a resumed run, another visit): what was answered is neither searched nor built again.
        val before = searches.get()
        val builtBefore = builds.get()
        run()
        assertEquals(before, searches.get())
        assertEquals(builtBefore, builds.get())
    }

    @Test
    fun `a run stops searching after failed searches in a row, keeps what it found and resumes from the memo`() = runBlocking {
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            compilations = (1..10).map { AppleMusicArtistPage.Album("c$it", "Grandes Exitos $it", "200$it") },
        )
        val memo = ArtistExtraSources.MatchMemo()
        val asked = Collections.synchronizedList(ArrayList<String>())
        var refusing = true
        suspend fun run() = ArtistExtraSources.resolve(
            apple = apple,
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = emptyList(),
            searchAlbums = { q ->
                asked.add(q)
                val n = q.substringAfterLast(' ').toInt()
                when {
                    n == 1 -> listOf(album("MPREb_c1", "Grandes Exitos 1", 2001, "Juanes"))
                    refusing -> null // 429
                    else -> listOf(album("MPREb_c$n", "Grandes Exitos $n", 2000 + n, "Juanes"))
                }
            },
            searchArtists = { emptyList() },
            searchLimit = kotlinx.coroutines.sync.Semaphore(1),
            memo = memo,
        )
        val first = run()
        assertFalse(first.complete)
        assertEquals(listOf("MPREb_c1"), first.extras.compilations.map { it.id })
        assertEquals("1 answered, then 3 refused in a row: no more searches", 4, asked.size)
        refusing = false
        asked.clear()
        val progress = Collections.synchronizedList(ArrayList<Int>())
        val second = ArtistExtraSources.resolve(
            apple = apple,
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = emptyList(),
            searchAlbums = { q ->
                asked.add(q)
                val n = q.substringAfterLast(' ').toInt()
                listOf(album("MPREb_c$n", "Grandes Exitos $n", 2000 + n, "Juanes"))
            },
            searchArtists = { emptyList() },
            searchLimit = kotlinx.coroutines.sync.Semaphore(1),
            memo = memo,
            onProgress = { progress.add(it.compilations.size) },
        )
        assertTrue(second.complete)
        assertEquals("the answered one is not searched again", 9, asked.size)
        assertFalse(asked.any { it.endsWith(" 1") })
        assertEquals((1..10).map { "MPREb_c$it" }, second.extras.compilations.map { it.id })
        assertEquals("what needs no search at once (the memo's first), then one more each time", (0..10).toList(), progress)
    }

    @Test
    fun `the artist's own YouTube Music releases are matched without a search`() = runBlocking {
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = listOf(apple("En Vivo Desde Bogotá (En Vivo)", "2019")),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(apple("Mi Sangre", "2004")),
            compilations = listOf(apple("Grandes Éxitos", "2010")),
        )
        val catalog = listOf(
            album("MPREb_ms", "Mi Sangre", 2004),
            album("MPREb_ge", "Grandes Exitos", 2010),
            album("MPREb_live", "En Vivo Desde Bogotá (En Vivo)", 2019),
        )
        val asked = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = apple,
            artistName = "Juanes",
            artistChannelId = "UCjuanes",
            sections = listOf(ArtistSection("Álbumes", listOf(album("MPREb_other", "La Vida", 2007)), null)),
            searchAlbums = { asked.add(it); emptyList() },
            searchArtists = { emptyList() },
            ownCatalog = catalog,
        )
        assertTrue(asked.isEmpty())
        assertEquals(listOf("MPREb_ms"), resolved.extras.albums.map { it.id })
        assertEquals(listOf("MPREb_ge"), resolved.extras.compilations.map { it.id })
        assertEquals(listOf("MPREb_live"), resolved.extras.liveAlbums.map { it.id })
    }

    @Test
    fun `the see-all of an own shelf gets the Apple releases it lacks, never twice`() {
        val list = listOf(album("MPREb_25", "Miel San Marcos 25 Años", 2026), album("MPREb_pen", "Pentecostés", 2018))
        val added = listOf(
            album("MPREb_25", "Miel San Marcos 25 Años", 2026),
            built("6799307691", "Pentecostés", 2018), // the same title the list already has
            built("6790549247", "Avivamiento (En Vivo Desde Perú)", 2026),
        )
        assertEquals(list.map { it.id } + added[2].id, ArtistExtraSources.withAdditions(list, added).map { it.id })
        assertSame(list, ArtistExtraSources.withAdditions(list, emptyList()))
        assertEquals(2026, ArtistExtraSources.releaseYear(added[2]))
        assertNull(ArtistExtraSources.releaseYear(PlaylistItem("VL1", "Lista", null, "2026", null, null, null, null)))
    }

    // ── Round 3 («el último lanzamiento… lo compare de YouTube Music, Apple Music y Spotify»): Spotify's latest release on YouTube Music,
    // matched as Apple's is. Real Spotify answers of 2026-12-03 ([SpotifyArtistInfo] fixtures). ──

    private fun spotifyLatest(fixture: String): SpotifyArtistInfo.Release {
        val text = requireNotNull(javaClass.getResource("/spotify/$fixture")) { "missing fixture" }.readText()
        val union = Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
        return requireNotNull(SpotifyArtistInfo.parseOverview(union, "x", "x")?.latestRelease)
    }

    private suspend fun resolveSpotify(
        release: SpotifyArtistInfo.Release,
        artistName: String,
        sections: List<ArtistSection>,
        searchAlbums: suspend (String) -> List<AlbumItem>?,
        buildRelease: suspend () -> ArtistExtraSources.Built? = { ArtistExtraSources.Built(null) },
    ) = ArtistExtraSources.resolveLatest(
        title = release.name,
        year = release.year,
        releaseDate = release.releaseDate ?: release.year?.toString(),
        artistName = artistName,
        sections = sections,
        searchAlbums = searchAlbums,
        buildRelease = buildRelease,
    )

    @Test
    fun `Spotify's latest is the page's own release when it has it, else the searched one, version markers respected`() = runBlocking {
        // Miel San Marcos on Spotify: «Nada Es Imposible (Live)» (2026-11-27). The studio single of the same title is another release.
        val release = spotifyLatest("artist_overview_miel_san_marcos.json")
        val studio = album("MPREb_n", "Nada Es Imposible", 2026, "Planetshakers", "Miel San Marcos")
        val live = album("MPREb_nl", "Nada Es Imposible (Live)", 2026, "Planetshakers", "Miel San Marcos")
        val queries = Collections.synchronizedList(ArrayList<String>())
        val onPage = resolveSpotify(release, "Miel San Marcos", listOf(ArtistSection("Sencillos", listOf(studio, live), null)), { q -> queries.add(q); emptyList() })
        assertEquals(live, onPage.latest?.item)
        assertEquals("2026-11-27", onPage.latest?.releaseDate)
        assertTrue("on the page: no search", queries.isEmpty())
        assertTrue(onPage.complete)
        val searched = resolveSpotify(release, "Miel San Marcos", listOf(ArtistSection("Sencillos", listOf(studio), null)), { q -> queries.add(q); listOf(studio, live) })
        assertEquals(listOf("Miel San Marcos Nada Es Imposible (Live)"), queries)
        assertEquals(live, searched.latest?.item)
    }

    @Test
    fun `a guest record is never Spotify's latest`() = runBlocking {
        // Juanes on Spotify: «Moster Inc.» (2026-12-01; Carlos Vives & Juanes). The page's «Aparece en» holds a same-title record of another
        // artist (row 319): neither the guest shelf nor a search hit credited to someone else counts.
        val release = spotifyLatest("artist_overview_juanes.json")
        val guest = album("MPREb_gm", "Moster Inc.", 2026, "Otro Artista")
        val own = album("MPREb_om", "Moster Inc.", 2026, "Carlos Vives", "Juanes")
        val sections = listOf(ArtistSection("Aparece en", listOf(guest), null))
        val tile = ArtistLists.tile(requireNotNull(ArtistLists.spotifyReleaseKey(release.id)), release.name, "Juanes", release.artwork, "2026")
        val builds = java.util.concurrent.atomic.AtomicInteger()
        val built = resolveSpotify(release, "Juanes", sections, { listOf(guest) }) { builds.incrementAndGet(); ArtistExtraSources.Built(tile) }
        assertEquals("no album of the artist's own: the release built from its songs", tile, built.latest?.item)
        assertEquals(1, builds.get())
        val none = resolveSpotify(release, "Juanes", sections, { listOf(guest) })
        assertNull("none of its songs on YouTube Music: no card from Spotify", none.latest)
        assertTrue(none.complete)
        val found = resolveSpotify(release, "Juanes", sections, { listOf(guest, own) }) { builds.incrementAndGet(); ArtistExtraSources.Built(tile) }
        assertEquals(own, found.latest?.item)
        assertEquals("found: nothing built", 1, builds.get())
    }

    @Test
    fun `an unanswered search leaves Spotify's latest to the next visit, never built`() = runBlocking {
        val builds = java.util.concurrent.atomic.AtomicInteger()
        val resolved = resolveSpotify(spotifyLatest("artist_overview_bad_bunny.json"), "Bad Bunny", emptyList(), { null }) {
            builds.incrementAndGet()
            ArtistExtraSources.Built(null)
        }
        assertNull(resolved.latest)
        assertFalse(resolved.complete)
        assertEquals(0, builds.get())
    }

    // ── Round 4 (owner 2026-12-03): «En "A los fans también les podría interesar" quiero que esos artistas se complementen con los de
    // Apple Music más los de YouTube Music más los de Spotify, sin repetir a ninguno». ──

    @Test
    fun `a slow date of the latest release holds back neither the shelves nor the searches`() = runBlocking {
        val latest = AppleMusicArtistPage.Album("l1", "Eterno", "2026")
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            compilations = listOf(AppleMusicArtistPage.Album("c1", "Grandes Exitos", "2010")),
            latestRelease = latest,
        )
        val searched = kotlinx.coroutines.CompletableDeferred<Unit>()
        val firstProgress = kotlinx.coroutines.CompletableDeferred<ArtistExtraSources.Extras>()
        val resolved = kotlinx.coroutines.withTimeout(5_000) {
            ArtistExtraSources.resolve(
                apple = apple,
                artistName = "Marcos Witt",
                artistChannelId = "UCwitt",
                sections = listOf(ArtistSection("Álbumes", listOf(album("MPREb_et", "Eterno", 2026)), null)),
                searchAlbums = { searched.complete(Unit); listOf(album("MPREb_ge", "Grandes Exitos", 2010, "Marcos Witt")) },
                searchArtists = { emptyList() },
                // iTunes answers only once the search ran: a date asked before queueing the searches would never come.
                releaseDate = { searched.await(); "2026-11-20T08:00:00Z" },
                onProgress = { firstProgress.complete(it) },
            )
        }
        assertEquals("shown at once, before its date", "MPREb_et", firstProgress.await().latest?.item?.id)
        assertNull(firstProgress.await().latest?.releaseDate)
        assertEquals("2026-11-20T08:00:00Z", resolved.extras.latest?.releaseDate)
        assertEquals(listOf("MPREb_ge"), resolved.extras.compilations.map { it.id })
    }

    @Test
    fun `another artist's record is never matched to the artist's own release of the same title`() = runBlocking {
        // Michael Jackson's real «Aparece en» (us, 2026-12-03): Kygo's «Say Say Say» — not his own 1983 «Say Say Say».
        val kygo = AppleMusicArtistPage.Album("1679823778", "Say Say Say (feat. Paul McCartney & Michael Jackson) - Single", "Kygo")
        val own = album("MPREb_sss", "Say Say Say", 1983, "Paul McCartney", "Michael Jackson")
        val kygoYt = album("MPREb_kygo", "Say Say Say", 2023, "Kygo", "Paul McCartney", "Michael Jackson")
        assertNull(ArtistExtraSources.pickAppearsOnMatch(kygo, listOf(own), "Michael Jackson"))
        assertEquals(kygoYt, ArtistExtraSources.pickAppearsOnMatch(kygo, listOf(own, kygoYt), "Michael Jackson"))
        val resolved = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = listOf(kygo), similarArtists = emptyList()),
            artistName = "Michael Jackson",
            artistChannelId = "UCmj",
            sections = emptyList(),
            searchAlbums = { listOf(own) },
            searchArtists = { emptyList() },
            ownCatalog = listOf(own),
        )
        assertTrue("his own release is no «Aparece en» match, catalogue or search", resolved.extras.appearsOn.isEmpty())
        // Even when a match is one of his own releases, «Aparece en» never shows what his own shelves show.
        val merged = ArtistExtraSources.merge(
            listOf(ArtistSection("Sencillos", listOf(own), null)),
            ArtistExtraSources.Extras.EMPTY.copy(appearsOn = listOf(own, kygoYt)),
            "L", "Aparece en", "F",
        )
        assertEquals(listOf("MPREb_kygo"), merged.single { it.title == "Aparece en" }.items.map { it.id })
    }

    @Test
    fun `a resumed run keeps the similar artists an earlier one showed, in the source's order`() {
        val order = listOf("Rauw Alejandro", "Tainy", "Feid", "Eladio Carrión")
        val earlier = listOf(artist("UCtainy", "Tainy"), artist("UCeladio", "Eladio Carrion"))
        // The resumed run: only one found so far (the others still on their way), then one new.
        assertEquals(
            listOf("UCtainy", "UCeladio"),
            ArtistExtraSources.keepingEarlier(order, earlier, listOf(artist("UCtainy", "Tainy"))).map { it.id },
        )
        assertEquals(
            listOf("UCtainy", "UCfeid", "UCeladio"),
            ArtistExtraSources.keepingEarlier(order, earlier, listOf(artist("UCtainy", "Tainy"), artist("UCfeid", "Feid"))).map { it.id },
        )
    }

    @Test
    fun `the similar artists are YouTube Music's, then Apple's, then Spotify's, none twice by id or by name`() {
        val sections = listOf(
            ArtistSection("A los fans también les podría gustar", listOf(artist("UCrauw", "Rauw Alejandro"), artist("UCozuna", "Ozuna")), null),
        )
        val apple = ArtistExtraSources.Extras.EMPTY.copy(
            similarArtists = listOf(artist("UCbalvin", "J Balvin"), artist("UCrauw2", "RAUW ALEJANDRO"), artist("UCfeid", "Feid")),
        )
        val spotify = listOf(artist("UCozuna", "Ozuna"), artist("UCbalvin2", "J Balvín"), artist("UCtainy", "Tainy"), artist("UCfeid", "Feid"))
        val merged = ArtistExtraSources.merge(sections, apple, "L", "A", "F", spotifySimilar = spotify)
        assertEquals(
            listOf("UCrauw", "UCozuna", "UCbalvin", "UCfeid", "UCtainy"),
            merged.single { it.title.startsWith("A los fans") }.items.map { it.id },
        )
        // Spotify's alone (Apple not there yet, or without any): its shelf; with the page's own shelf, joined to it.
        val alone = ArtistExtraSources.merge(emptyList(), null, "L", "A", "F", spotifySimilar = spotify)
        assertEquals(listOf("F"), alone.map { it.title })
        assertEquals(listOf("UCozuna", "UCbalvin2", "UCtainy", "UCfeid"), alone.single().items.map { it.id })
        assertSame("nothing new: the page as it is", sections, ArtistExtraSources.merge(sections, null, "L", "A", "F", spotifySimilar = listOf(artist("UCozuna", "Ozuna"))))
    }

    @Test
    fun `Spotify's related artists are matched on YouTube Music, never one already known nor the artist himself`() = runBlocking {
        val asked = Collections.synchronizedList(ArrayList<String>())
        val progress = Collections.synchronizedList(ArrayList<List<String>>())
        val resolved = ArtistExtraSources.resolveSimilar(
            candidates = listOf(
                "s1" to "Rauw Alejandro", // on the page: no search
                "s2" to "Bad Bunny", // the artist himself: no search
                "s3" to "Tainy",
                "s4" to "J Balvin", // Apple brought him: no search
                "s5" to "Jhayco", // no channel of exactly that name
                "s6" to "Mora", // its channel is one already shown under another name
                "s7" to "Eladio Carrión",
            ),
            memoPrefix = "spotify",
            artistName = "Bad Bunny",
            artistChannelId = "UCbb",
            known = listOf(artist("UCrauw", "Rauw Alejandro"), artist("UCbalvin", "J Balvin")),
            searchArtists = { q ->
                asked.add(q)
                when (q) {
                    "Tainy" -> listOf(artist("UCtainy", "Tainy"))
                    "Jhayco" -> listOf(artist("UCjhay", "JHAYCO Kids"))
                    "Mora" -> listOf(artist("UCrauw", "Mora"))
                    "Eladio Carrión" -> listOf(artist("UCeladio", "Eladio Carrion"))
                    else -> emptyList()
                }
            },
            searchLimit = kotlinx.coroutines.sync.Semaphore(1),
            onProgress = { list -> progress.add(list.map { it.id }) },
        )
        assertEquals(listOf("Tainy", "Jhayco", "Mora", "Eladio Carrión"), asked)
        assertEquals("in Spotify's order", listOf("UCtainy", "UCeladio"), resolved.artists.map { it.id })
        assertEquals(listOf(listOf("UCtainy"), listOf("UCtainy", "UCeladio")), progress)
        assertTrue(resolved.complete)
    }

    // ── Round 5 (owner 2026-12-03): «La discografía… complétala por medio de Apple Music… me meto a Alex Campos y me falta un disco que
    // solo veo en Apple Music. Y si en YouTube un usuario normal lo subió como álbum o como playlist, agrégalo. Así mismo para los demás
    // artistas». ──

    private data class PlaylistCase(
        val appleTitle: String,
        val appleTracks: List<String>,
        val playlist: PlaylistItem,
        val songs: List<SongItem>,
        val accept: Boolean,
    )

    private fun playlistCases(): List<PlaylistCase> {
        val text = requireNotNull(javaClass.getResource("/apple_music/playlists_alex_campos_mx.json")) { "missing fixture" }.readText()
        return Json.parseToJsonElement(text).jsonObject["cases"]!!.jsonArray.map { element ->
            val case = element.jsonObject
            fun str(name: String) = case[name]!!.jsonPrimitive.content
            PlaylistCase(
                appleTitle = str("appleTitle"),
                appleTracks = case["appleTracks"]!!.jsonArray.map { it.jsonPrimitive.content },
                playlist = PlaylistItem(str("playlistId"), str("playlistTitle"), Artist(str("playlistAuthor"), null), null, null, null, null, null),
                songs = case["songs"]!!.jsonArray.mapIndexed { i, song ->
                    SongItem(
                        id = "v$i",
                        title = song.jsonObject["title"]!!.jsonPrimitive.content,
                        artists = song.jsonObject["artists"]!!.jsonArray.map { Artist(it.jsonPrimitive.content, null) },
                        thumbnail = "",
                    )
                },
                accept = case["accept"]!!.jsonPrimitive.content.toBoolean(),
            )
        }
    }

    @Test
    fun `a user's playlist is taken for an Apple release only when it is that release, song by song`() {
        // Real playlists YouTube Music brings for Alex Campos' records, against Apple's own track lists.
        for (case in playlistCases()) {
            assertEquals(case.playlist.title, case.accept, ArtistExtraSources.acceptPlaylist(case.appleTitle, case.appleTracks, "Alex Campos", case.playlist, case.songs))
        }
        val cases = playlistCases().associateBy { it.appleTitle }
        val vida = cases.getValue("VIDA")
        val esencia = cases.getValue("Esencia")
        assertFalse("another record's playlist", ArtistExtraSources.acceptPlaylist("Esencia", esencia.appleTracks, "Alex Campos", vida.playlist, vida.songs))
        assertFalse(
            "another artist's record of the same title",
            ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Marcos Witt", vida.playlist.copy(author = Artist("Otro", null)), vida.songs),
        )
        assertFalse("too few of its songs", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist, vida.songs.take(6)))
        assertFalse("too many: a mix with it inside", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist, vida.songs + vida.songs + vida.songs.map { it.copy(id = "x" + it.id) }))
        assertFalse(
            "a live playlist is not the studio album",
            ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist.copy(title = "Alex Campos - VIDA (En Vivo)"), vida.songs),
        )
        assertFalse("a single is never looked for as a playlist", ArtistExtraSources.acceptPlaylist("Agua - Single", listOf("Agua"), "Alex Campos", vida.playlist, vida.songs.take(1)))
        // Review fixes: liveness rejects only a playlist that contradicts Apple.
        val liveTracks = vida.appleTracks.map { "$it (En Vivo)" }
        val liveTitle = vida.playlist.copy(title = "Alex Campos - VIDA (En Vivo)")
        val liveSongs = vida.songs.map { it.copy(title = "${it.title} (En Vivo)") }
        assertTrue("titled live like Apple, songs just not marked", ArtistExtraSources.acceptPlaylist("VIDA (En Vivo)", liveTracks, "Alex Campos", liveTitle, vida.songs))
        assertTrue(ArtistExtraSources.acceptPlaylist("VIDA (En Vivo)", liveTracks, "Alex Campos", liveTitle, liveSongs))
        assertFalse("the studio playlist is not the live record", ArtistExtraSources.acceptPlaylist("VIDA (En Vivo)", liveTracks, "Alex Campos", vida.playlist, vida.songs))
        assertFalse("live songs under a studio release", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist, liveSongs))
        assertFalse("a live playlist for a studio release", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", liveTitle, vida.songs))
        // Review fix: backing tracks, karaoke, instrumentals, covers… never; and always mostly the artist's songs.
        val pistas = vida.playlist.copy(title = "Alex Campos - VIDA (Pistas)", author = Artist("Pistas Cristianas", null))
        val pistaSongs = vida.songs.map { it.copy(title = "${it.title} (Pista)", artists = listOf(Artist("Pistas Cristianas", null))) }
        assertFalse(ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", pistas, pistaSongs))
        assertFalse("named well, songs say so", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist, vida.songs.map { it.copy(title = "${it.title} (Karaoke Version)") }))
        assertFalse("its title says so", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist.copy(title = "Alex Campos VIDA instrumental"), vida.songs))
        assertFalse(
            "a choir's covers credited to the choir",
            ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", vida.playlist, vida.songs.map { it.copy(artists = listOf(Artist("Coro Unido", null))) }),
        )
        for (title in listOf("Pista Alex Campos", "8D Audio", "Slowed + Reverb", "Nightcore mix", "Homenagem", "Tributo a Alex Campos")) {
            assertTrue(title, ArtistExtraSources.isAltVersion(title))
        }
        assertFalse(ArtistExtraSources.isAltVersion("Te Respiro (En Vivo)"))
        val mix = PlaylistItem("PLmix", "LA MEJOR MUSICA CRISTIANA 2021 - ALEX CAMPOS SUS MEJORES EXITOS", Artist("Música Cristiana Latina", null), null, null, null, null, null)
        assertFalse("a mix whose title is not the record's", ArtistExtraSources.acceptPlaylist("VIDA", vida.appleTracks, "Alex Campos", mix, vida.songs))
    }

    @Test
    fun `an Apple release YouTube Music has no album for comes as a user's playlist, else built, each in its place by Apple's date`() = runBlocking {
        val cases = playlistCases().associateBy { it.appleTitle }
        // Alex Campos' Apple albums (mx, real ids and years); the page shows none of them (YouTube Music has no album of his here).
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = listOf(AppleMusicArtistPage.Album("1887979776", "Tiempo de la Cruz (En Vivo)", "1999")),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(
                AppleMusicArtistPage.Album("1888002401", "Esencia", "2024"),
                AppleMusicArtistPage.Album("1889335282", "VIDA", "2023"),
                AppleMusicArtistPage.Album("6769841397", "Soldados", "2020"),
                AppleMusicArtistPage.Album("1888260127", "Derroche de Amor", "2015"),
            ),
            store = "mx",
        )
        val playlistSearches = Collections.synchronizedList(ArrayList<String>())
        val builds = Collections.synchronizedList(ArrayList<String>())
        val resolved = ArtistExtraSources.resolve(
            apple = apple,
            artistName = "Alex Campos",
            artistChannelId = "UCeG78PCdBK2aOSO-5AEgxpg",
            sections = listOf(ArtistSection("Álbumes", listOf(album("MPREb_other", "Al Taller del Maestro", 2002, "Alex Campos")), null)),
            searchAlbums = { emptyList() },
            searchArtists = { emptyList() },
            searchPlaylists = { q, _ ->
                playlistSearches.add(q)
                // Every case's playlist comes for every search: only the right one may pass.
                cases.values.map { it.playlist }
            },
            playlistSongs = { id -> cases.values.first { it.playlist.id == id }.songs },
            releaseTracks = { album -> cases.values.first { it.appleTitle == album.title }.appleTracks.map(::track) },
            // No official song of any of them here (round 7: a release built from official songs would come first).
            buildRelease = { ArtistExtraSources.Built(null) },
            buildFromUploads = { album ->
                builds.add(album.title)
                ArtistExtraSources.Built(built(album.appleId, album.title, album.year))
            },
        )
        assertEquals(
            "the album's title alone first: one search for each found at once, two for «Derroche de Amor» (title, with the artist; review fix: no featured search when the community ones brought lists worth reading)",
            6, playlistSearches.size,
        )
        assertTrue("the title alone", "Esencia" in playlistSearches)
        assertTrue("then with the artist", "Derroche de Amor Alex Campos" in playlistSearches)
        assertEquals(
            "Esencia, VIDA and Soldados are users' playlists; Derroche de Amor's is a mix: built from its songs",
            listOf(cases.getValue("Esencia").playlist.id, cases.getValue("VIDA").playlist.id, cases.getValue("Soldados").playlist.id, built("1888260127", "", null).id),
            resolved.extras.albums.map { it.id },
        )
        assertEquals("shown with Apple's title", listOf("Esencia", "VIDA", "Soldados"), resolved.extras.albums.take(3).map { it.title })
        // «Tiempo de la Cruz (En Vivo)»: the playlist titled live like Apple, its songs just not marked — taken.
        assertEquals(listOf("Derroche de Amor"), builds)
        assertEquals(listOf(cases.getValue("Tiempo de la Cruz (En Vivo)").playlist.id), resolved.extras.liveLists.map { it.id })
        assertEquals(2023, resolved.extras.years[cases.getValue("VIDA").playlist.id])
        assertTrue(resolved.complete)
        // On the page: by Apple's date among the page's own albums, the live one on the live shelf.
        val merged = ArtistExtraSources.merge(
            listOf(ArtistSection("Álbumes", listOf(album("MPREb_other", "Al Taller del Maestro", 2002, "Alex Campos")), null)),
            resolved.extras, "Álbumes en vivo", "A", "F", albumsTitle = "Álbumes",
        )
        assertEquals(
            listOf("Esencia", "VIDA", "Soldados", "Derroche de Amor", "Al Taller del Maestro"),
            merged.single { it.title == "Álbumes" }.items.map { it.title },
        )
        assertEquals(listOf("Tiempo de la Cruz (En Vivo)"), merged.single { it.title == "Álbumes en vivo" }.items.map { it.title })
    }

    /** Alex Campos' «VIDA» (2023), YouTube Music answering it has no album for it but a user's playlist. */
    private suspend fun resolveVida(
        memo: ArtistExtraSources.MatchMemo?,
        searchPlaylists: suspend (String, Boolean) -> List<PlaylistItem>? = { _, _ -> listOf(playlistCases().first { it.appleTitle == "VIDA" }.playlist) },
        playlistSongs: suspend (String) -> List<SongItem>? = { playlistCases().first { it.appleTitle == "VIDA" }.songs },
        builds: MutableList<String> = ArrayList(),
        apple: AppleMusicArtistPage.Sections = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
            studioAlbums = listOf(AppleMusicArtistPage.Album("1889335282", "VIDA", "2023")), store = "mx",
        ),
        tracks: List<String>? = playlistCases().first { it.appleTitle == "VIDA" }.appleTracks,
    ) = ArtistExtraSources.resolve(
        apple = apple,
        artistName = "Alex Campos",
        artistChannelId = "UCeG78PCdBK2aOSO-5AEgxpg",
        sections = emptyList(),
        searchAlbums = { emptyList() },
        searchArtists = { emptyList() },
        memo = memo,
        searchPlaylists = searchPlaylists,
        playlistSongs = playlistSongs,
        releaseTracks = { tracks?.map(::track) },
        // No official song (round 7: that would come first); the release built with uploads is the last resort.
        buildRelease = { ArtistExtraSources.Built(null) },
        buildFromUploads = { album -> builds.add(album.title); ArtistExtraSources.Built(built(album.appleId, album.title, album.year)) },
    )

    private fun track(title: String) = AppleMusicArtistPage.Track(title, listOf("Alex Campos"), null, null)

    @Test
    fun `a release built from official songs comes before any user's playlist, the playlist before users' uploads`() = runBlocking {
        val vida = playlistCases().first { it.appleTitle == "VIDA" }
        val searched = ArrayList<String>()
        val official = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
                studioAlbums = listOf(AppleMusicArtistPage.Album("1889335282", "VIDA", "2023")), store = "mx",
            ),
            artistName = "Alex Campos",
            artistChannelId = "UCeG78PCdBK2aOSO-5AEgxpg",
            sections = emptyList(),
            searchAlbums = { emptyList() },
            searchArtists = { emptyList() },
            searchPlaylists = { q, _ -> searched += q; listOf(vida.playlist) },
            playlistSongs = { vida.songs },
            releaseTracks = { vida.appleTracks.map(::track) },
            buildRelease = { album -> ArtistExtraSources.Built(built(album.appleId, album.title, album.year)) },
            buildFromUploads = { error("not reached") },
        )
        assertEquals(listOf(built("1889335282", "", null).id), official.extras.albums.map { it.id })
        assertTrue("no playlist search when official songs build it", searched.isEmpty())
        val uploadsBuilt = ArrayList<String>()
        val fromPlaylist = resolveVida(memo = null, builds = uploadsBuilt)
        assertEquals("no official song: the playlist", listOf(vida.playlist.id), fromPlaylist.extras.albums.map { it.id })
        assertTrue("never built with uploads when the playlist is there", uploadsBuilt.isEmpty())
    }

    @Test
    fun `an unanswered playlist search builds nothing, and one release is never shown twice across runs`() = runBlocking {
        val vida = playlistCases().first { it.appleTitle == "VIDA" }
        val memo = ArtistExtraSources.MatchMemo()
        val builds = ArrayList<String>()
        val first = resolveVida(memo, searchPlaylists = { _, _ -> null }, builds = builds) // a 429
        assertFalse(first.complete)
        assertTrue("nothing built while the playlist search is owed", builds.isEmpty() && first.extras.albums.isEmpty())
        val second = resolveVida(memo, builds = builds)
        assertTrue(second.complete)
        assertEquals(listOf(vida.playlist.id), second.extras.albums.map { it.id })
        assertTrue(builds.isEmpty())
        // A run that kept an earlier built list of the same Apple release: the newer playlist stands for it, once.
        val builtEarlier = ArtistExtraSources.Extras.EMPTY.copy(
            albums = listOf(built("1889335282", "VIDA", 2023)),
            appleIds = mapOf(built("1889335282", "VIDA", 2023).id to "1889335282"),
        )
        assertEquals(listOf(vida.playlist.id), (second.extras + builtEarlier).albums.map { it.id })
        assertEquals("another release is kept", 2, (second.extras + builtEarlier.copy(appleIds = mapOf(built("1889335282", "VIDA", 2023).id to "other"))).albums.size)
    }

    @Test
    fun `a compilation is never a user's playlist, it is built from Apple's own songs`() = runBlocking {
        val vida = playlistCases().first { it.appleTitle == "VIDA" }
        val searched = ArrayList<String>()
        val builds = ArrayList<String>()
        // Apple's «Greatest Hits» (a compilation, and by its title): a user's mix of the same hits passes every other check.
        val greatest = AppleMusicArtistPage.Album("c9", "Greatest Hits", "2010")
        val mix = vida.playlist.copy(title = "Alex Campos Greatest Hits")
        val resolved = resolveVida(
            memo = null,
            searchPlaylists = { q, _ -> searched += q; listOf(mix) },
            playlistSongs = { vida.songs },
            builds = builds,
            apple = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
                compilations = listOf(greatest, AppleMusicArtistPage.Album("c10", "Mis Favoritas", "2012")), store = "mx",
            ),
        )
        assertTrue("no playlist search for a compilation", searched.isEmpty())
        assertEquals(listOf("Greatest Hits", "Mis Favoritas"), builds.sorted())
        assertEquals(listOf(built("c9", "", null).id, built("c10", "", null).id), resolved.extras.compilations.map { it.id })
        // Review fix: only what Apple files as a compilation — a studio album whose title only looks like one («Fórmula, Vol. 2») may
        // still be a user's playlist.
        val formula = AppleMusicArtistPage.Album("s2", "Fórmula, Vol. 2", "2014")
        resolveVida(
            memo = null,
            searchPlaylists = { q, _ -> searched += q; emptyList() },
            apple = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
                studioAlbums = listOf(formula), store = "mx",
            ),
        )
        assertEquals("the title alone, with the artist, then featured (the community ones brought no list worth reading)", listOf("Fórmula, Vol. 2", "Fórmula, Vol. 2 Alex Campos", "Fórmula, Vol. 2 Alex Campos"), searched)
    }

    @Test
    fun `the shelves are matched before the releases' fallbacks end`() = runBlocking {
        val buildMayEnd = kotlinx.coroutines.CompletableDeferred<Unit>()
        val shelvesMatched = kotlinx.coroutines.CompletableDeferred<Unit>()
        val resolving = async {
            ArtistExtraSources.resolve(
                apple = AppleMusicArtistPage.Sections(
                    liveAlbums = emptyList(), appearsOn = emptyList(),
                    similarArtists = listOf(AppleMusicArtistPage.Artist("1", "Danilo Montero")),
                    studioAlbums = listOf(AppleMusicArtistPage.Album("a1", "Eterno", "2026")),
                ),
                artistName = "Marcos Witt",
                artistChannelId = "UCwitt",
                sections = emptyList(),
                searchAlbums = { emptyList() },
                searchArtists = { listOf(artist("UCdanilo", "Danilo Montero")) },
                buildRelease = { buildMayEnd.await(); ArtistExtraSources.Built(null) }, // a slow iTunes lookup
                onShelvesMatched = { shelvesMatched.complete(Unit) },
            )
        }
        kotlinx.coroutines.withTimeout(5_000) { shelvesMatched.await() }
        assertFalse("the build is still going on", resolving.isCompleted)
        buildMayEnd.complete(Unit)
        assertEquals(listOf("UCdanilo"), resolving.await().extras.similarArtists.map { it.id })
    }

    @Test
    fun `Apple's latest is ready only once its fallback and its date are done, after the shelves`() = runBlocking {
        val latest = AppleMusicArtistPage.Album("l1", "Eterno - Single", "2026")
        val buildMayEnd = kotlinx.coroutines.CompletableDeferred<Unit>()
        val shelvesMatched = kotlinx.coroutines.CompletableDeferred<Unit>()
        val latestReady = kotlinx.coroutines.CompletableDeferred<ArtistExtraSources.Latest?>()
        var current: ArtistExtraSources.Extras? = null
        val resolving = async {
            ArtistExtraSources.resolve(
                apple = AppleMusicArtistPage.Sections(
                    liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
                    singles = listOf(latest), latestRelease = latest,
                ),
                artistName = "Marcos Witt",
                artistChannelId = "UCwitt",
                sections = emptyList(),
                searchAlbums = { emptyList() },
                searchArtists = { emptyList() },
                buildRelease = { album -> buildMayEnd.await(); ArtistExtraSources.Built(built(album.appleId, "Eterno", 2026)) },
                releaseDate = { "2026-11-20T08:00:00Z" },
                onProgress = { current = it },
                onShelvesMatched = { shelvesMatched.complete(Unit) },
                onLatestReady = { latestReady.complete(current?.latest) },
            )
        }
        kotlinx.coroutines.withTimeout(5_000) { shelvesMatched.await() }
        assertFalse("its built list is still on its way", latestReady.isCompleted)
        buildMayEnd.complete(Unit)
        val ready = kotlinx.coroutines.withTimeout(5_000) { latestReady.await() }
        assertEquals(built("l1", "Eterno", 2026).id, ready?.item?.id)
        assertEquals("dated", "2026-11-20T08:00:00Z", ready?.releaseDate)
        assertTrue(resolving.await().complete)
    }

    @Test
    fun `a co-primary single on the artist's own shelf leaves the guest shelves, the own copy stays`() {
        // Bad Bunny: Apple files «Te Boté (Remix)» (Nio García, Casper Mágico & Bad Bunny) as his single; YouTube Music's «Aparece en»
        // and its «feat.» search bring the same song as a guest one.
        val own = album("MPREb_tb", "Te Boté (Remix)", 2018, "Nio García", "Casper Mágico", "Bad Bunny")
        val guestSong = SongItem(id = "vid_tb", title = "Te Boté (Remix)", artists = listOf(Artist("Nio García", null)), thumbnail = "")
        val sections = listOf(
            ArtistSection("Sencillos", listOf(album("MPREb_x", "Otra", 2019, "Bad Bunny")), null),
            ArtistSection("Aparece en", listOf(guestSong, song("s_other")), null),
        )
        val extras = ArtistExtraSources.Extras.EMPTY.copy(
            singles = listOf(own),
            appearsOn = listOf(album("MPREb_apple", "Te Boté (Remix) [feat. Darell, Nicky Jam & Ozuna] - Single", 2018, "Nio García")),
        )
        val merged = ArtistExtraSources.merge(sections, extras, "L", "Aparece en", "F", singlesTitle = "Sencillos")
        assertEquals(listOf("MPREb_x", "MPREb_tb"), merged.single { it.title == "Sencillos" }.items.map { it.id })
        assertEquals(listOf("s_other"), merged.single { it.title == "Aparece en" }.items.map { it.id })
    }

    @Test
    fun `row 1239 fourth review - what Ver todo adds beyond the shelf follows the shelf's rule, his own singles never`() {
        // Bad Bunny again: the page as drawn has «Te Boté (Remix)» on his Sencillos (Apple's copy, co-lead) and a «feat.» song «Juntos»
        // on «Aparece en». What his «Aparece en» «Ver todo» finds as it is scrolled, or brings back, passes the same rule as merge.
        val own = album("MPREb_tb", "Te Boté (Remix)", 2018, "Nio García", "Casper Mágico", "Bad Bunny")
        val sections = listOf(
            ArtistSection("Sencillos", listOf(album("MPREb_x", "Otra", 2019, "Bad Bunny")), null),
            ArtistSection("Aparece en", listOf(SongItem(id = "vid_j", title = "Juntos", artists = listOf(Artist("Otro", null)), thumbnail = "")), null),
        )
        val drawn = ArtistExtraSources.merge(sections, ArtistExtraSources.Extras.EMPTY.copy(singles = listOf(own)), "L", "Aparece en", "F", singlesTitle = "Sencillos")
        val coLead = album("MPREb_tb2", "Te Boté (Remix)", 2018, "Nio García", "Bad Bunny") // another id of his own single
        val sameId = album("MPREb_tb", "Te Boté", 2018, "Nio García")
        val songShown = album("MPREb_j", "Juntos", 2020, "Otro") // the album of a collaboration the shelf shows as a song
        val guest = album("MPREb_g", "Colaboración", 2021, "Marcos Witt")
        val rule = ArtistExtraSources.GuestShelfRule(drawn)
        assertEquals(listOf(guest), listOf(coLead, sameId, songShown, guest).filter(rule::admits))
        // The very rule merge applies to the stores' guests on the page.
        val merged = ArtistExtraSources.merge(
            drawn, ArtistExtraSources.Extras.EMPTY.copy(appearsOn = listOf(coLead, sameId, songShown, guest)), "L", "Aparece en", "F",
            singlesTitle = "Sencillos",
        )
        assertEquals(listOf("vid_j", "MPREb_g"), merged.single { it.title == "Aparece en" }.items.map { it.id })
        // The backlog's finds through the rule, as the list and the grid take them: an own single found while scrolled is never added.
        assertEquals(listOf(guest), ArtistExtraSources.withAdditions(emptyList(), listOf(coLead, guest).filter(rule::admits)))
    }

    @Test
    fun `row 1239 fifth review - a single the page matched after its shelves were drawn is still his when the list reads the rule again`() {
        // The shelves drawn when «Ver todo» was tapped lack «Te Boté (Remix)»; the page matched it later (the pass pauses while «Ver todo»
        // covers the page: this holds when the list is opened again — the open list is covered by withoutOwnStoreGuests, sixth review).
        val drawn = listOf(
            ArtistSection("Sencillos", listOf(album("MPREb_x", "Otra", 2019, "Bad Bunny")), null),
            ArtistSection("Aparece en", listOf(song("s_other")), null),
        )
        val own = album("MPREb_tb", "Te Boté (Remix)", 2018, "Nio García", "Casper Mágico", "Bad Bunny")
        val found = album("MPREb_tb2", "Te Boté (Remix)", 2018, "Nio García", "Bad Bunny")
        assertTrue("with the snapshot alone it slipped in", ArtistExtraSources.GuestShelfRule(drawn).admits(found))
        val rule = ArtistExtraSources.GuestShelfRule(drawn, ownReleases = listOf(own))
        assertFalse(rule.admits(found))
        assertFalse(rule.admits(own))
        assertTrue(rule.admits(album("MPREb_g", "Colaboración", 2021, "Marcos Witt")))
    }

    @Test
    fun `row 1288 review - a guest tile built from its songs never repeats one of his own releases by its title`() {
        val drawn = listOf(
            ArtistSection("Sencillos", listOf(album("MPREb_tb", "Te Boté (Remix)", 2018, "Nio García", "Bad Bunny")), null),
            ArtistSection("Aparece en", listOf(song("s_other")), null),
        )
        val rule = ArtistExtraSources.GuestShelfRule(drawn)
        val own = ArtistLists.tile(ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, "us", "1")!!, "Te Boté (Remix) - Single", "Nio García", null, "2018")
        assertFalse(rule.admits(own))
        assertTrue(rule.admits(ArtistLists.tile(ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, "us", "2")!!, "Colaboración", "Marcos Witt", null, "2021")))
    }

    @Test
    fun `row 1239 sixth review - a store's own co-lead single cut from the stores' records reaches neither resolve's guests nor the Ver todo queue`() = runBlocking {
        // Bad Bunny, cold first visit: Apple lists «Te Boté (Remix)» as his single AND under «Appears On» (13th, past the page's budget);
        // YouTube Music's page has not got his copy yet. The artist page's steps, called here one by one in its order (the stores'
        // records filtered, then the pass, then the queue); that ArtistViewModel runs them in this order is pinned by
        // AppearsOnCompletionGuardTest, not by this test.
        val guests = (1..12).map { AppleMusicArtistPage.Album("g$it", "Colaboración $it", "Artista $it") }
        // Ninth review: Apple's first 20 singles lack it and the iTunes lookup skips what «Appears On» lists, so his singles hold it
        // only from Spotify (its id, its year); Apple's «Appears On» keeps it with Apple's id and no year. (The same id on both
        // shelves is the eighth review's Drake test.)
        val coLead = AppleMusicArtistPage.Album("1366101540", "Te Boté (Remix) - Single", "Nio García, Casper Mágico & Bad Bunny")
        val last = AppleMusicArtistPage.Album("g13", "Colaboración 13", "Artista 13")
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = guests + coLead + last,
            similarArtists = emptyList(),
            singles = listOf(AppleMusicArtistPage.Album("sp:tb", "Te Boté (Remix)", "2018")),
            store = "us",
        )
        val stores = ArtistExtraSources.withoutOwnStoreGuests(apple, "Bad Bunny")
        assertEquals((guests + last).map { it.appleId }, stores.appearsOn.map { it.appleId })
        val searched = Collections.synchronizedList(ArrayList<String>())
        val search: suspend (String) -> List<AlbumItem>? = { q ->
            searched += q
            when {
                q.startsWith("Nio García") -> listOf(album("MPREb_tb2", "Te Boté (Remix)", 2018, "Nio García", "Bad Bunny"))
                "Colaboración" in q -> q.substringAfterLast(' ').let { n -> listOf(album("MPREb_c$n", "Colaboración $n", 2020, "Artista $n")) }
                else -> emptyList()
            }
        }
        val memo = ArtistExtraSources.MatchMemo()
        val resolved = ArtistExtraSources.resolve(
            apple = stores,
            artistName = "Bad Bunny",
            artistChannelId = "UCbb",
            sections = listOf(ArtistSection("Sencillos", listOf(album("MPREb_x", "Otra", 2019, "Bad Bunny")), null)),
            searchAlbums = search,
            searchArtists = { emptyList() },
            memo = memo,
            appearsBudget = ArtistExtraSources.APPEARS_PAGE_BUDGET,
            onGuestBacklog = { pending ->
                ArtistGuestBacklog.offer("UCbb_sixth", pending, { album -> ArtistExtraSources.matchGuest(album, "us", "Bad Bunny", search, memo) })
            },
        )
        // «Ver todo» opened and scrolled to the end, the pass paused: its queue holds no own release.
        val first = ArtistGuestBacklog.next("UCbb_sixth")
        val (items, _) = ArtistGuestBacklog.goOn("UCbb_sixth", first, emptyList(), { true }, ArtistExtraSources::withAdditions)
        assertEquals(listOf("MPREb_c13"), items.map { it.id })
        assertFalse("never searched as a guest", searched.any { it.startsWith("Nio García") })
        assertFalse(resolved.extras.appearsOn.any { it.id == "MPREb_tb2" })
        assertFalse(ArtistGuestBacklog.hasMore("UCbb_sixth"))
        // A record of that title that does not credit him is another artist's — kept.
        val cover = AppleMusicArtistPage.Album("cv", "Te Boté (Remix)", "Otro Cantante")
        assertEquals(listOf(cover), ArtistExtraSources.withoutOwnStoreGuests(apple.copy(appearsOn = listOf(cover)), "Bad Bunny").appearsOn)
    }

    @Test
    fun `row 1239 eighth review - Apple's own record on both shelves leaves Drake's guests by its id, whatever its credit`() {
        // Apple's artist page writes a two-lead single «4batz & Drake» (no comma) and gives it one id on both shelves.
        val page = requireNotNull(AppleMusicArtistPage.parse(appleFixture("artist_drake_us.html")))
        val actII = page.appearsOn.single { it.appleId == "1734677925" }
        assertEquals("4batz & Drake", actII.subtitle)
        assertNull("Apple's own shelf never dates its «Appears On»", actII.guestYear)
        assertTrue(page.singles.any { it.appleId == "1734677925" })
        val pageOwn = (page.studioAlbums + page.singles + page.compilations + page.liveAlbums + listOfNotNull(page.latestRelease)).map { it.appleId }
        val onPage = ArtistExtraSources.withoutOwnStoreGuests(page, "Drake").appearsOn
        assertTrue(onPage.none { it.appleId == "1734677925" })
        assertEquals(page.appearsOn.filterNot { it.appleId in pageOwn }, onPage)
        // With «See All» read, «We Caa Done» («Popcaan & Drake») is on his singles too, and leaves by its id the same way.
        val singles = AppleMusicArtistPage.withSeeAll(
            page.singles, AppleMusicArtistPage.parseSeeAll(appleFixture("see_all_singles_drake_us.html"))!!.albums,
        ) { it.appleId }
        assertEquals("Popcaan & Drake", page.appearsOn.single { it.appleId == "1661424383" }.subtitle)
        val read = ArtistExtraSources.withoutOwnStoreGuests(page.copy(singles = singles), "Drake").appearsOn
        assertTrue(read.none { it.appleId == "1734677925" || it.appleId == "1661424383" })
        // His guest spots stay («MELTDOWN (feat. Drake)» is Travis Scott's).
        val ownIds = (page.studioAlbums + singles + page.compilations + page.liveAlbums + listOfNotNull(page.latestRelease)).map { it.appleId }
        assertEquals(page.appearsOn.filterNot { it.appleId in ownIds }, read)
        assertTrue(read.any { it.title.startsWith("MELTDOWN") })
        // Tenth review: «See All» not read, «We Caa Done» reaches his singles only from Spotify (its id, its year) — Apple's undated
        // «Popcaan & Drake» copy is his all the same: Apple writes two leads «A & B».
        assertFalse(page.singles.any { it.appleId == "1661424383" })
        val fromSpotify = page.copy(singles = page.singles + AppleMusicArtistPage.Album("sp:wcd", "We Caa Done", "2022"))
        val spotifyOnly = ArtistExtraSources.withoutOwnStoreGuests(fromSpotify, "Drake").appearsOn
        assertTrue(spotifyOnly.none { it.appleId == "1661424383" || it.appleId == "1734677925" })
        assertTrue(spotifyOnly.any { it.title.startsWith("MELTDOWN") })
    }

    @Test
    fun `row 1239 seventh review - across stores, only the very release with him among its leads leaves the guests`() {
        // The records as the stores give them: Apple's «Appears On» shelf (Apple's id, its primary artists «A, B & C», no year) and
        // Spotify's «Se incluye en» (sp: id, its artists joined by «, », its year; never one he is the first artist of). His shelves:
        // Apple's own (dated) and what Spotify or Deezer added (sp: / dz: id, their year).
        fun apple(id: String, title: String, credit: String) = AppleMusicArtistPage.Album(id, title, credit)
        fun spotify(id: String, title: String, credit: String, year: Int) =
            AppleMusicArtistPage.Album(id, title, credit, guestYear = year, leadArtists = credit.split(", "))
        fun kept(artist: String, own: AppleMusicArtistPage.Sections, vararg guests: AppleMusicArtistPage.Album): List<String> =
            ArtistExtraSources.withoutOwnStoreGuests(own.copy(appearsOn = guests.toList()), artist).appearsOn.map { it.appleId }
        fun sections(
            singles: List<AppleMusicArtistPage.Album> = emptyList(),
            compilations: List<AppleMusicArtistPage.Album> = emptyList(),
            liveAlbums: List<AppleMusicArtistPage.Album> = emptyList(),
        ) = AppleMusicArtistPage.Sections(
            liveAlbums = liveAlbums, appearsOn = emptyList(), similarArtists = emptyList(), singles = singles, compilations = compilations,
            store = "us",
        )
        // A remix of his single by other leads (he is only featured): a guest, though Spotify lists the remix among his releases —
        // Apple's shelf line, and iTunes' lookup line that names him after «feat.» (completeFromLookup keeps it, with its date).
        val rvssian = sections(singles = listOf(AppleMusicArtistPage.Album("kk", "Krippy Kush - Single", "2017"), AppleMusicArtistPage.Album("sp:kkr", "Krippy Kush (Remix)", "2017")))
        assertEquals(listOf("1300"), kept("Rvssian", rvssian, apple("1300", "Krippy Kush (Remix) - Single", "Farruko, Nicki Minaj & Bad Bunny")))
        val lookupLine = AppleMusicArtistPage.Album("1302", "Krippy Kush (Remix) - Single", "Farruko, Nicki Minaj & Bad Bunny feat. 21 Savage & Rvssian", guestYear = 2017)
        assertEquals(listOf("1302"), kept("Rvssian", rvssian, lookupLine))
        // Another version is another release even with him among its leads; the very one, dated alike, is his.
        val plain = sections(singles = listOf(AppleMusicArtistPage.Album("kk", "Krippy Kush - Single", "2017")))
        val remix = spotify("sp:kkr2", "Krippy Kush (Remix)", "Farruko, Nicki Minaj, Bad Bunny, Rvssian", 2017)
        val same = spotify("sp:kk2", "Krippy Kush", "Farruko, Rvssian", 2017)
        assertEquals(listOf("sp:kkr2"), kept("Rvssian", plain, remix, same))
        assertEquals(listOf("1301"), kept("Rvssian", plain, apple("1301", "Krippy Kush (Remix) - Single", "Farruko & Rvssian")))
        // His studio «Ven» is not a live «Ven (En Vivo)»; another band's live one is theirs.
        val ven = sections(singles = listOf(AppleMusicArtistPage.Album("ven", "Ven - Single", "2012")))
        assertEquals(listOf("sp:vl"), kept("Marco Antonio Solís", ven, spotify("sp:vl", "Ven (En Vivo)", "Los Bukis, Marco Antonio Solís", 2012)))
        val venLive = sections(liveAlbums = listOf(AppleMusicArtistPage.Album("sp:venl", "Ven (En Vivo)", "2012")))
        assertEquals(listOf("ob"), kept("Marco Antonio Solís", venLive, apple("ob", "Ven (En Vivo)", "Otra Banda")))
        // A generic title: another band's «Grandes Éxitos» is theirs; his «Frente a Frente» of another year is another record.
        val hits = sections(compilations = listOf(
            AppleMusicArtistPage.Album("ge", "Grandes Éxitos", "2005"), AppleMusicArtistPage.Album("ff", "Frente a Frente", "2010"),
        ))
        val theirHits = spotify("sp:ge2", "Grandes Éxitos", "Los Temerarios y Marco Antonio Solís", 2005)
        val oldDuet = spotify("sp:ff2", "Frente a Frente", "Marco Antonio Solís, Los Temerarios", 1992)
        val thisDuet = spotify("sp:ff3", "Frente a Frente", "Los Temerarios, Marco Antonio Solís", 2010)
        // Ninth review: a store holding its own copy of that very release gives it the same id — Apple's undated «Frente a Frente»
        // with another id than his own Apple one (2010) is another record, whatever its credit says (the 1992 duet).
        val appleShelf = apple("ff4", "Frente a Frente", "Marco Antonio Solís & Los Temerarios")
        assertEquals(listOf("sp:ge2", "sp:ff2", "ff4"), kept("Marco Antonio Solís", hits, theirHits, oldDuet, appleShelf, thisDuet))
        // The same for Spotify: its record with another id than the one it added to his shelves is another release.
        val spotifyOwn = sections(compilations = listOf(AppleMusicArtistPage.Album("sp:ff", "Frente a Frente", "2010")))
        assertEquals(listOf("sp:ff3"), kept("Marco Antonio Solís", spotifyOwn, thisDuet))
        // Only Spotify or Deezer gave him the release (Apple's first 20 singles lack it): Apple's undated «Appears On» copy, his name
        // leading it, is his — the case of the sixth review with two ids.
        val deezerOwn = sections(singles = listOf(AppleMusicArtistPage.Album("dz:te", "Te Boté (Remix)", "2018")))
        assertEquals(emptyList<String>(), kept("Bad Bunny", deezerOwn, apple("1366101540", "Te Boté (Remix) - Single", "Nio García, Casper Mágico & Bad Bunny")))
        assertEquals(listOf("1366101541"), kept("Bad Bunny", deezerOwn, apple("1366101541", "Te Boté (Remix) - Single", "Nio García & Casper Mágico")))
    }

    @Test
    fun `row 1239 eleventh review - a Spotify record is searched and matched by its artists each whole`() {
        // Kali Uchis's page: Spotify credits ["Tyler, The Creator", "Kali Uchis"] (not on Apple); YouTube Music only «Tyler, The Creator».
        val record = ArtistExtraSources.withSpotifyAppearsOn(
            AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), store = "us"),
            listOf(
                SpotifyArtistInfo.AppearsOn(
                    SpotifyArtistInfo.Release("tyk", "See You Again", null, 2017, null, "ALBUM"), listOf("Tyler, The Creator", "Kali Uchis"),
                ),
            ),
            "Kali Uchis",
        ).appearsOn.single()
        assertEquals(listOf("Tyler, The Creator", "Kali Uchis"), record.leadArtists)
        assertEquals("Tyler, The Creator See You Again", ArtistExtraSources.appearsQuery(record, "Kali Uchis"))
        val yt = album("MPREb_tyk", "See You Again", 2017, "Tyler, The Creator")
        assertEquals(yt, ArtistExtraSources.pickAppearsOnMatch(record, listOf(yt), "Kali Uchis"))
        // ...the same once kept on the phone and brought back for «Ver todo».
        val back = iad1tya.echo.music.viewmodels.ArtistCompletedData.GuestRecord.of(record).toAlbum()
        assertEquals(record, back)
        assertEquals(yt, ArtistExtraSources.pickAppearsOnMatch(back, listOf(yt), "Kali Uchis"))
        // A copy kept before them (no artists) matches as before, by the line.
        val old = back.copy(leadArtists = null)
        assertEquals("Tyler See You Again", ArtistExtraSources.appearsQuery(old, "Kali Uchis"))
        // Twelfth review: each artist whole, never a piece of one — an artist named «Tyler» is not Tyler, The Creator.
        assertNull(ArtistExtraSources.pickAppearsOnMatch(record, listOf(album("MPREb_t", "See You Again", 2017, "Tyler")), "Kali Uchis"))
        // ...and all of them as one, as the line was: Spotify's ["Wisin", "Yandel"] is YouTube Music's «Wisin & Yandel».
        val duo = AppleMusicArtistPage.Album("sp:wy", "Pam Pam", "Wisin, Yandel", guestYear = 2005, leadArtists = listOf("Wisin", "Yandel"))
        val wy = album("MPREb_wy", "Pam Pam", 2005, "Wisin & Yandel")
        assertEquals(wy, ArtistExtraSources.pickAppearsOnMatch(duo, listOf(wy), "Daddy Yankee"))
        // The page's search and its «Ver todo» remember a Spotify record under one key — the one the published app keeps (thirteenth
        // review: never versioned, so the answers on the phones go on being read).
        val memo = ArtistExtraSources.MatchMemo()
        runBlocking { ArtistExtraSources.matchGuest(record, "us", "Kali Uchis", { listOf(yt) }, memo) }
        assertEquals(yt, memo.lookup(ArtistExtraSources.appearsMemoKey("us", record.appleId))?.match)
        assertEquals("us|appears|sp:tyk", ArtistExtraSources.appearsMemoKey("us", record.appleId))
    }

    @Test
    fun `row 1239 seventh review - an artist is credited by his whole name, and Spotify's names each whole`() {
        // As the stores give them: Spotify's dated records (its artists each whole, never his own first) against his Apple single;
        // Apple's undated «Appears On» line («A & B», «A, B & C») against a single only Spotify or Deezer added to his shelves.
        fun kept(artist: String, single: String, guest: AppleMusicArtistPage.Album): List<String> {
            val ownId = if (guest.appleId.startsWith("sp:")) "own" else "dz:own"
            val own = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(), appearsOn = listOf(guest), similarArtists = emptyList(),
                singles = listOf(AppleMusicArtistPage.Album(ownId, single, "2008")), store = "us",
            )
            return ArtistExtraSources.withoutOwnStoreGuests(own, artist).appearsOn.map { it.appleId }
        }
        fun spotify(title: String, vararg artists: String) =
            AppleMusicArtistPage.Album("sp:x", title, artists.joinToString(", "), guestYear = 2008, leadArtists = artists.toList())
        fun apple(title: String, credit: String) = AppleMusicArtistPage.Album("1", "$title - Single", credit)
        val gone = emptyList<String>()
        val sp = listOf("sp:x")
        val ap = listOf("1")
        // Spotify: his whole name among its artists — «&», «y» or «,» in it or not.
        assertEquals(gone, kept("Wisin & Yandel", "Algo Me Gusta de Ti", spotify("Algo Me Gusta de Ti", "Chris Brown", "Wisin & Yandel", "T-Pain")))
        assertEquals(gone, kept("Jesse & Joy", "Ojalá", spotify("Ojalá", "Alejandro Sanz", "Jesse & Joy")))
        assertEquals(gone, kept("Tyler, The Creator", "See You Again", spotify("See You Again", "Kali Uchis", "Tyler, The Creator")))
        assertEquals(gone, kept("Crosby, Stills & Nash", "Daylight Again", spotify("Daylight Again", "Neil Young", "Crosby, Stills & Nash")))
        // ...never a piece of another artist's name (row 1221).
        assertEquals(sp, kept("Joy", "Ojalá", spotify("Ojalá", "Alejandro Sanz", "Jesse & Joy")))
        assertEquals(sp, kept("Yandel", "Algo Me Gusta de Ti", spotify("Algo Me Gusta de Ti", "Daddy Yankee", "Wisin & Yandel")))
        assertEquals(sp, kept("Earth", "Fantasy", spotify("Fantasy", "The Emotions", "Earth, Wind & Fire")))
        assertEquals(sp, kept("Wind", "Fantasy", spotify("Fantasy", "The Emotions", "Earth, Wind & Fire")))
        assertEquals(sp, kept("Fire", "Fantasy", spotify("Fantasy", "The Emotions", "Earth, Wind & Fire")))
        assertEquals(sp, kept("Crosby, Stills & Nash", "Déjà Vu", spotify("Déjà Vu", "Crosby, Stills, Nash & Young")))
        // Apple's one line: a piece that starts it or follows «,» / «&», whole up to a separator or its end.
        assertEquals(gone, kept("Mau y Ricky", "Desconocidos", apple("Desconocidos", "Mau y Ricky & Camilo")))
        assertEquals(gone, kept("Camilo", "Desconocidos", apple("Desconocidos", "Mau y Ricky & Camilo")))
        assertEquals(gone, kept("Bad Bunny", "Te Boté (Remix)", apple("Te Boté (Remix)", "Nio García, Casper Mágico & Bad Bunny")))
        assertEquals(gone, kept("Bad Bunny", "Tu No Metes Cabra (Remix)", apple("Tu No Metes Cabra (Remix)", "Arcángel & Bad Bunny")))
        assertEquals(gone, kept("Tyler, The Creator", "Find Your Wings", apple("Find Your Wings", "Tyler, The Creator & Kali Uchis")))
        assertEquals(gone, kept("Earth, Wind & Fire", "Fantasy", apple("Fantasy", "The Emotions & Earth, Wind & Fire")))
        assertEquals(gone, kept("Wisin & Yandel", "Algo Me Gusta de Ti", apple("Algo Me Gusta de Ti", "Wisin & Yandel, Chris Brown & T-Pain")))
        // ...never a word inside a piece, nor a guest, nor another list of names.
        assertEquals(ap, kept("Ricky", "Desconocidos", apple("Desconocidos", "Mau y Ricky & Camilo")))
        assertEquals(ap, kept("Crosby, Stills & Nash", "Déjà Vu", apple("Déjà Vu", "Crosby, Stills, Nash & Young")))
        assertEquals(ap, kept("Marco Antonio Solís", "Grandes Éxitos", apple("Grandes Éxitos", "Los Temerarios y Marco Antonio Solís")))
        // Apple's line cannot tell «Jesse & Joy» from two leads (as «Popcaan & Drake»): it counts for Joy — only against Joy's own
        // copy, from another store, of that very release. With no such copy Jesse & Joy's record stays Joy's guest.
        assertEquals(gone, kept("Joy", "Ojalá", apple("Ojalá", "Jesse & Joy")))
        // Eleventh review: Apple names the guests in the title, never in its line — one that names him there is his guest spot, kept
        // though his shelves hold Spotify's copy of it (Spotify lists a guest as an artist).
        assertEquals(ap, kept("Joy", "Ojalá", apple("Ojalá (feat. Joy)", "Jesse & Joy")))
        assertEquals(ap, kept("Fire", "Fantasy", apple("Fantasy (feat. Fire)", "Earth, Wind & Fire")))
        assertEquals(ap, kept("Yandel", "Algo Me Gusta de Ti", apple("Algo Me Gusta de Ti (feat. Yandel)", "Wisin & Yandel, Chris Brown & T-Pain")))
        // Twelfth review: a name of combining marks (Devanagari) is found in «(feat. …)» as a Latin one is.
        assertEquals(ap, kept("शंकर महादेवन", "Breathless", apple("Breathless (feat. शंकर महादेवन)", "Javed Akhtar & शंकर महादेवन")))
        // Row 319 alike: Spotify's release he is a guest on never joins his shelves.
        val singer = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), store = "in")
        val guestSpot = SpotifyArtistInfo.Release("bt", "Breathless (feat. शंकर महादेवन)", null, 2008, null, "SINGLE")
        assertEquals(singer, ArtistExtraSources.withSpotifyReleases(singer, listOf(guestSpot), "शंकर महादेवन"))
        val own = SpotifyArtistInfo.Release("bt2", "Breathless", null, 2008, null, "SINGLE")
        assertEquals(listOf("sp:bt2"), ArtistExtraSources.withSpotifyReleases(singer, listOf(own), "शंकर महादेवन").singles.map { it.appleId })
        // Thirteenth review: a name with brackets is also found without them, as before — «Lisa (BLACKPINK)» is the «LISA» of
        // «(feat. LISA)», «(G)I-DLE» the «i-dle» of «(feat. i-dle)»: another artist's single never joins her shelves from Spotify.
        val lisaGuest = SpotifyArtistInfo.Release("sz", "SG (feat. LISA)", null, 2021, null, "SINGLE")
        assertEquals(singer, ArtistExtraSources.withSpotifyReleases(singer, listOf(lisaGuest), "Lisa (BLACKPINK)"))
        val idleGuest = SpotifyArtistInfo.Release("ig", "Song (feat. i-dle)", null, 2023, null, "SINGLE")
        assertEquals(singer, ArtistExtraSources.withSpotifyReleases(singer, listOf(idleGuest), "(G)I-DLE"))
        assertEquals(ap, kept("Lisa (BLACKPINK)", "SG", apple("SG (feat. LISA)", "DJ Snake, Ozuna & Megan Thee Stallion")))
        assertEquals(listOf("sp:lm"), ArtistExtraSources.withSpotifyReleases(singer, listOf(SpotifyArtistInfo.Release("lm", "LALISA", null, 2021, null, "SINGLE")), "Lisa (BLACKPINK)").singles.map { it.appleId })
        val noCopy = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(), appearsOn = listOf(apple("Ojalá", "Jesse & Joy")), similarArtists = emptyList(),
            singles = listOf(AppleMusicArtistPage.Album("dz:own", "Ojalá (Remix)", "2008")), store = "us",
        )
        assertEquals(ap, ArtistExtraSources.withoutOwnStoreGuests(noCopy, "Joy").appearsOn.map { it.appleId })
    }

    @Test
    fun `a playlist read that got no answer (429, 5xx, network) builds nothing and is asked again`() = runBlocking {
        val vida = playlistCases().first { it.appleTitle == "VIDA" }
        val memo = ArtistExtraSources.MatchMemo()
        val builds = ArrayList<String>()
        val refused = resolveVida(memo, playlistSongs = { null }, builds = builds)
        assertFalse(refused.complete)
        assertTrue(builds.isEmpty() && refused.extras.albums.isEmpty())
        val answered = resolveVida(memo, builds = builds)
        assertEquals(listOf(vida.playlist.id), answered.extras.albums.map { it.id })
        assertTrue(builds.isEmpty())
    }

    @Test
    fun `a playlist that cannot be read is just not that one, never a failure of the network`() = runBlocking {
        val vida = playlistCases().first { it.appleTitle == "VIDA" }
        val gone = vida.playlist.copy(id = "PLdeleted")
        val resolved = resolveVida(
            memo = null,
            searchPlaylists = { _, _ -> listOf(gone, vida.playlist) },
            playlistSongs = { id -> if (id == "PLdeleted") emptyList() else vida.songs },
        )
        assertEquals(listOf(vida.playlist.id), resolved.extras.albums.map { it.id })
        assertTrue("every request answered", resolved.complete)
    }

    @Test
    fun `a release iTunes knows no songs of is asked once and never built`() = runBlocking {
        val memo = ArtistExtraSources.MatchMemo()
        val builds = ArrayList<String>()
        val searched = ArrayList<String>()
        repeat(2) {
            val resolved = resolveVida(memo, searchPlaylists = { q, _ -> searched += q; emptyList() }, builds = builds, tracks = emptyList())
            assertTrue(resolved.complete)
            assertTrue(resolved.extras.albums.isEmpty())
        }
        assertTrue("nothing to compare a playlist with nor to build from", builds.isEmpty() && searched.isEmpty())
    }

    @Test
    fun `a playlist remembered from an earlier run keeps its place by Apple's year`() = runBlocking {
        val memo = ArtistExtraSources.MatchMemo()
        val first = resolveVida(memo)
        val id = first.extras.albums.single().id
        assertEquals(2023, first.extras.years[id])
        val again = resolveVida(memo, searchPlaylists = { _, _ -> error("answered from the memo") })
        assertEquals(id, again.extras.albums.single().id)
        assertEquals(2023, again.extras.years[id])
    }

    // ── Round 7 (owner, beta40): «Alex Campos "Lenguaje de Amor" no aparece… sí aparece en YouTube Music en las listas de la
    // comunidad». Real answers of 2026-12-03 (fixture). ──

    private data class LdaList(val playlist: PlaylistItem, val songs: List<SongItem>)

    private fun lenguajeDeAmor(): Triple<List<String>, List<Long?>, List<LdaList>> {
        val root = Json.parseToJsonElement(
            requireNotNull(javaClass.getResource("/apple_music/playlists_lenguaje_de_amor_alex_campos_mx.json")).readText(),
        ).jsonObject
        val tracks = root["appleTracks"]!!.jsonArray.map { it.jsonObject }
        val lists = root["playlists"]!!.jsonArray.map { it.jsonObject }.map { list ->
            LdaList(
                PlaylistItem(list["id"]!!.jsonPrimitive.content, list["title"]!!.jsonPrimitive.content, Artist(list["author"]!!.jsonPrimitive.content, null), null, null, null, null, null),
                list["songs"]!!.jsonArray.mapIndexed { i, song ->
                    val o = song.jsonObject
                    SongItem(
                        id = "v$i",
                        title = o["title"]!!.jsonPrimitive.content,
                        artists = o["artists"]!!.jsonArray.map { Artist(it.jsonPrimitive.content, null) },
                        duration = o["seconds"]!!.jsonPrimitive.content.toIntOrNull(),
                        thumbnail = "",
                    )
                },
            )
        }
        return Triple(tracks.map { it["title"]!!.jsonPrimitive.content }, tracks.map { it["ms"]!!.jsonPrimitive.content.toLongOrNull() }, lists)
    }

    @Test
    fun `an album YouTube Music dates otherwise is still it when the artist has no other release of that title`() = runBlocking {
        val apple = AppleMusicArtistPage.Album("1889604431", "Lenguaje de Amor", "2010")
        val ytm = album("MPREb_lda", "Lenguaje De Amor", 2023, "Alex Campos")
        assertNull("the year tells releases apart by default", ArtistExtraSources.pickReleaseMatch(apple, listOf(ytm), "Alex Campos"))
        assertEquals(ytm, ArtistExtraSources.pickReleaseMatch(apple, listOf(ytm), "Alex Campos", uniqueTitle = true))
        assertNull(
            "another artist's album of that title",
            ArtistExtraSources.pickReleaseMatch(apple, listOf(album("MPREb_x", "Lenguaje de Amor", 2023, "Otro")), "Alex Campos", uniqueTitle = true),
        )
        assertNull(
            "review fix: the single of that title that came before the album (the album search brings singles too)",
            ArtistExtraSources.pickReleaseMatch(apple, listOf(album("MPREb_single", "Lenguaje de Amor", 2007, "Alex Campos")), "Alex Campos", uniqueTitle = true),
        )
        assertNull(
            "two of that title: which one is not sure",
            ArtistExtraSources.pickReleaseMatch(apple, listOf(ytm, album("MPREb_lda2", "Lenguaje de Amor", 2016, "Alex Campos")), "Alex Campos", uniqueTitle = true),
        )
        // In resolve: unique on Apple → matched; Apple with two «Lenguaje de Amor» → the year decides (no match here).
        suspend fun run(albums: List<AppleMusicArtistPage.Album>) = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), studioAlbums = albums),
            artistName = "Alex Campos",
            artistChannelId = "UCeG78PCdBK2aOSO-5AEgxpg",
            sections = emptyList(),
            searchAlbums = { listOf(ytm) },
            searchArtists = { emptyList() },
        ).extras.albums.map { it.id }
        assertEquals(listOf("MPREb_lda"), run(listOf(apple)))
        assertEquals(emptyList<String>(), run(listOf(apple, AppleMusicArtistPage.Album("99", "Lenguaje de Amor (Deluxe)", "2016"))))
    }

    @Test
    fun `«Lenguaje de Amor» comes from a community list, matched by its songs and their lengths`() {
        val (titles, lengths, lists) = lenguajeDeAmor()
        val (official, user) = lists
        // The artist's own «Álbum Completo» list: every upload titled «Lenguaje de Amor» — only the lengths tell the songs (8 of 11).
        assertEquals(8 to 8, ArtistExtraSources.matchedTracks("Lenguaje de Amor", titles, lengths, official.songs))
        assertTrue(ArtistExtraSources.acceptPlaylist("Lenguaje de Amor", titles, "Alex Campos", official.playlist, official.songs, lengths))
        assertFalse(
            "without Apple's lengths the titles alone don't tell",
            ArtistExtraSources.acceptPlaylist("Lenguaje de Amor", titles, "Alex Campos", official.playlist, official.songs),
        )
        // A user's list without the artist in its title, of another user's uploads: the songs and their lengths decide.
        assertTrue(ArtistExtraSources.playlistMayBe("Lenguaje de Amor", user.playlist))
        assertTrue(ArtistExtraSources.acceptPlaylist("Lenguaje de Amor", titles, "Alex Campos", user.playlist, user.songs, lengths))
        assertFalse(
            "a cover album has other lengths: no credit to the artist, no lengths, no match",
            ArtistExtraSources.acceptPlaylist("Lenguaje de Amor", titles, "Alex Campos", user.playlist, user.songs.map { it.copy(duration = it.duration?.plus(40)) }, lengths),
        )
    }

    @Test
    fun `Lenguaje de Amor with no album and no official song is the community list found by the album's title`() = runBlocking {
        val (titles, lengths, lists) = lenguajeDeAmor()
        val searched = ArrayList<String>()
        val resolved = ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(
                liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
                studioAlbums = listOf(AppleMusicArtistPage.Album("1889604431", "Lenguaje de Amor", "2010")), store = "mx",
            ),
            artistName = "Alex Campos",
            artistChannelId = "UCeG78PCdBK2aOSO-5AEgxpg",
            sections = emptyList(),
            searchAlbums = { emptyList() },
            searchArtists = { emptyList() },
            searchPlaylists = { q, featured ->
                searched += "$q|$featured"
                if (q == "Lenguaje de Amor" && !featured) lists.map { it.playlist } else emptyList()
            },
            playlistSongs = { id -> lists.first { it.playlist.id == id }.songs },
            releaseTracks = { titles.zip(lengths) { t, ms -> AppleMusicArtistPage.Track(t, listOf("Alex Campos"), "Lenguaje de Amor", ms) } },
            buildRelease = { ArtistExtraSources.Built(null) },
            buildFromUploads = { error("the list comes first") },
        )
        assertEquals(listOf("Lenguaje de Amor|false"), searched)
        assertEquals(listOf("Lenguaje de Amor"), resolved.extras.albums.map { it.title })
        assertEquals(2010, resolved.extras.years[resolved.extras.albums.single().id])
    }

    // ── Round 7 («la combinación de los resultados de Spotify, Apple Music y YouTube Music… su discografía completa») ──

    private fun appleFixture(name: String) = requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `Spotify's releases join Apple's shelves only when Apple has none of them`() {
        // REAL data of 2026-12-03: Michael Jackson's Apple shelves read in full (us page, both See All pages, the iTunes lookup) and the
        // 25 releases of his Spotify overview.
        val onPage = requireNotNull(AppleMusicArtistPage.parse(appleFixture("artist_michael_jackson_us.html")))
        val seen = onPage.copy(
            studioAlbums = AppleMusicArtistPage.withSeeAll(
                onPage.studioAlbums,
                requireNotNull(AppleMusicArtistPage.parseSeeAll(appleFixture("see_all_albums_michael_jackson_us.html"))).albums,
            ) { it.appleId },
            compilations = AppleMusicArtistPage.withSeeAll(
                onPage.compilations,
                requireNotNull(AppleMusicArtistPage.parseSeeAll(appleFixture("see_all_compilations_michael_jackson_us.html"))).albums,
            ) { it.appleId },
        )
        val apple = AppleMusicArtistPage.completeFromLookup(
            seen, setOf(AppleMusicArtistPage.Shelf.COMPILATIONS), "32940", appleFixture("itunes_lookup_albums_michael_jackson_us.json"),
        )
        val text = requireNotNull(javaClass.getResource("/spotify/artist_discography_michael_jackson.json")).readText()
        val discography = Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject["discography"]!!.jsonObject
        val merged = ArtistExtraSources.withSpotifyReleases(apple, SpotifyArtistInfo.discographyOf(discography), "Michael Jackson")
        // Only the two releases Apple lacks. Apple's own: «Bad 25th Anniversary» (Apple dates it 1987, Spotify 2012), «Michael Jackson:
        // The Complete Remix Suite» (Apple: «The Complete Remix Suite»), «The Definitive Collection» («…: Michael Jackson»), «Immortal»
        // («Immortal (Music from the Cirque du Soleil Show)»), «Hello World - The Motown Solo Collection» («Hello World: …»).
        assertEquals(
            listOf("XSCAPE - Track by Track Commentary", "Thriller 25 Super Deluxe Edition"),
            merged.studioAlbums.drop(apple.studioAlbums.size).map { it.title },
        )
        assertEquals(apple.studioAlbums, merged.studioAlbums.take(apple.studioAlbums.size))
        assertEquals(apple.singles, merged.singles)
        assertEquals(apple.compilations, merged.compilations)
        assertEquals(apple.liveAlbums, merged.liveAlbums)
        val added = merged.studioAlbums.last()
        assertEquals(ArtistExtraSources.SPOTIFY_ID_PREFIX + "1C2h7mLntPSeVYciMRTF4a", added.appleId)
        assertEquals(2008, added.year)
        assertEquals("Spotify's own cover, as it is", added.artwork, AppleMusicArtistPage.artworkUrl(added.artwork))
        assertSame("no Spotify read: Apple's shelves as they were", apple, ArtistExtraSources.withSpotifyReleases(apple, emptyList(), "Michael Jackson"))
    }

    @Test
    fun `Spotify's Aparece en joins Apple's after it, each record once, never the artist's own`() {
        fun appears(id: String, name: String, vararg artists: String) =
            SpotifyArtistInfo.AppearsOn(SpotifyArtistInfo.Release(id, name, null, 2020, "https://i.scdn.co/$id", "ALBUM"), artists.toList())
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = listOf(AppleMusicArtistPage.Album("a1", "Gloria", "Marcos Witt & Coalo Zamorano")),
            similarArtists = emptyList(),
        )
        val merged = ArtistExtraSources.withSpotifyAppearsOn(
            apple,
            listOf(
                appears("1", "Gloria", "Marcos Witt", "Coalo Zamorano"), // Apple's own copy
                appears("2", "Tu Fidelidad", "Danilo Montero", "Marcos Witt"),
                appears("3", "Mi Disco", "Alex Campos"), // the artist's own record
                appears("4", "Tu Fidelidad", "Danilo Montero"), // the same record twice
                appears("5", "Gloria", "Jesús Adrián Romero"), // another record of that title
                appears("6", " ", "Danilo Montero"),
            ),
            "Alex Campos",
        )
        assertEquals(apple.appearsOn, merged.appearsOn.take(1))
        assertEquals(listOf("sp:2", "sp:5"), merged.appearsOn.drop(1).map { it.appleId })
        assertEquals("Danilo Montero, Marcos Witt", merged.appearsOn[1].subtitle)
        assertEquals("https://i.scdn.co/2", merged.appearsOn[1].artwork)
        assertSame(apple, ArtistExtraSources.withSpotifyAppearsOn(apple, emptyList(), "Alex Campos"))
    }

    @Test
    fun `row 1239 - Apple's and Spotify's Aparece en join without repeats - editions, years, compilations, a soundtrack`() {
        // Fixtures shaped as each store sends them (Apple's es-store credit «Varios artistas», Spotify's «Various Artists»); not recorded.
        fun appears(id: String, name: String, year: Int, kind: String, vararg artists: String) =
            SpotifyArtistInfo.AppearsOn(SpotifyArtistInfo.Release(id, name, null, year, "https://i.scdn.co/$id", kind), artists.toList())
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = listOf(
                AppleMusicArtistPage.Album("a1", "Sonidos de Navidad", "Varios artistas"),
                AppleMusicArtistPage.Album("a2", "Tu Fidelidad", "Danilo Montero & Marcos Witt"),
                AppleMusicArtistPage.Album("a3", "La Pasión (Original Motion Picture Soundtrack)", "Varios artistas"),
                AppleMusicArtistPage.Album("a4", "Alabanzas Eternas", "Danilo Montero"),
            ),
            similarArtists = emptyList(),
        )
        val merged = ArtistExtraSources.withSpotifyAppearsOn(
            apple,
            listOf(
                appears("s1", "Sonidos de Navidad (Edición Deluxe)", 2021, "COMPILATION", "Various Artists"), // Apple's, another edition and year
                appears("s2", "Tu Fidelidad (Deluxe Edition)", 2020, "ALBUM", "Danilo Montero", "Marcos Witt"), // the deluxe of Apple's standard
                appears("s3", "La Pasión (Banda Sonora Original)", 2004, "COMPILATION", "Various Artists"), // the soundtrack, Spotify's title
                // Second review (M-b): a compilation beside a concrete artist's record of the same title is another record (kept; on
                // YouTube Music it is matched only as a compilation of its year, so never as Apple's a4).
                appears("s7", "Alabanzas Eternas", 2018, "COMPILATION", "Various Artists"),
                appears("s4", "Gloria", 2019, "ALBUM", "Jesús Adrián Romero"), // only on Spotify
                appears("s5", "Gloria", 2023, "ALBUM", "Jesús Adrián Romero"), // the same record, re-dated
                appears("s6", "Navidad Juntos", 2022, "COMPILATION", "Various Artists"), // a compilation Apple does not list
            ),
            "Marcos Witt",
        )
        assertEquals(apple.appearsOn, merged.appearsOn.take(4).map { it.copy(guestYear = null) })
        // Review: Apple's compilations take the year of Spotify's copy (a «Various Artists» record is matched only with its year).
        assertEquals(listOf(2021, null, 2004, null), merged.appearsOn.take(4).map { it.guestYear })
        assertEquals(listOf("sp:s7", "sp:s4", "sp:s6"), merged.appearsOn.drop(4).map { it.appleId })
        assertEquals(listOf(2018, 2019, 2022), merged.appearsOn.drop(4).map { it.guestYear })
        // Past the old cap of 15: every Spotify-only record joins (each is matched on YouTube Music like Apple's).
        val many = (1..40).map { appears("m$it", "Colaboración $it", 2020, "SINGLE", "Artista $it") }
        assertEquals(40, ArtistExtraSources.withSpotifyAppearsOn(AppleMusicArtistPage.Sections.EMPTY, many, "Marcos Witt").appearsOn.size)
        assertEquals(AppleMusicArtistPage.LOOKUP_CAP, ArtistExtraSources.MAX_SPOTIFY_APPEARS_ON)
    }

    @Test
    fun `row 1239 review - one record whatever the credits' order, a concrete artist's record kept beside Apple's compilation`() {
        // Fixtures shaped as each store sends them; not recorded.
        fun appears(id: String, name: String, year: Int, vararg artists: String) =
            SpotifyArtistInfo.AppearsOn(SpotifyArtistInfo.Release(id, name, null, year, null, "ALBUM"), artists.toList())
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = listOf(
                AppleMusicArtistPage.Album("a1", "Juntos", "Christine D'Clario & Alex Campos"),
                AppleMusicArtistPage.Album("a2", "Navidad", "Varios artistas"),
            ),
            similarArtists = emptyList(),
        )
        val merged = ArtistExtraSources.withSpotifyAppearsOn(
            apple,
            listOf(
                appears("s1", "Juntos (Deluxe)", 2020, "Alex Campos", "Christine D'Clario"), // Apple's «A & B» as ["B", "A"]
                appears("s2", "Navidad", 2016, "Jesús Adrián Romero"), // his own record of a generic title: not Apple's compilation
                appears("s3", "Navidad", 2019, "Various Artists"), // Apple's compilation: its year joins Apple's copy
                appears("s4", "Uno", 2021, "Redimi2", "Funky"),
                appears("s5", "Uno (Deluxe Edition)", 2022, "Funky", "Redimi2"), // the same record, the other order
                appears("s6", "Juntos", 2018, "Marcos Witt"), // another record of the same title, nobody shared
            ),
            "Danilo Montero",
        )
        assertEquals(listOf("a1", "a2", "sp:s2", "sp:s4", "sp:s6"), merged.appearsOn.map { it.appleId })
        assertEquals(2019, merged.appearsOn[1].guestYear)
    }

    @Test
    fun `row 1239 second review M-b - Spotify's compilation is Apple's only when Apple's is one too, of no year or the same one`() {
        // Fixtures shaped as each store sends them; not recorded.
        fun appears(id: String, year: Int) =
            SpotifyArtistInfo.AppearsOn(SpotifyArtistInfo.Release(id, "Navidad", null, year, null, "COMPILATION"), listOf("Various Artists"))
        fun merged(vararg apple: AppleMusicArtistPage.Album) = ArtistExtraSources.withSpotifyAppearsOn(
            AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = apple.toList(), similarArtists = emptyList()),
            listOf(appears("s1", 2020)),
            "Marcos Witt",
        ).appearsOn
        // A concrete artist's «Navidad» on Apple: Spotify's compilation is another record, kept, and lends it no year.
        val artists = merged(AppleMusicArtistPage.Album("a1", "Navidad", "Jesús Adrián Romero"))
        assertEquals(listOf("a1", "sp:s1"), artists.map { it.appleId })
        assertEquals(listOf(null, 2020), artists.map { it.guestYear })
        // Apple's compilation of 2012 (its lookup dated it): another edition — kept, each with its own year.
        val older = merged(AppleMusicArtistPage.Album("a1", "Navidad", "Varios artistas", guestYear = 2012))
        assertEquals(listOf("a1", "sp:s1"), older.map { it.appleId })
        assertEquals(listOf(2012, 2020), older.map { it.guestYear })
        // Of the same year (±1): one record, Apple's.
        assertEquals(listOf("a1"), merged(AppleMusicArtistPage.Album("a1", "Navidad", "Varios artistas", guestYear = 2019)).map { it.appleId })
        // Undated: Apple's, which takes Spotify's year.
        val undated = merged(AppleMusicArtistPage.Album("a1", "Navidad", "Varios artistas"))
        assertEquals(listOf("a1"), undated.map { it.appleId })
        assertEquals(2020, undated.single().guestYear)
    }

    @Test
    fun `row 1239 second review B1 - the guest list is known whatever the percent-encoding of its params`() {
        // YouTube Music's own params (artist_videos_es.json sends «ggMCCAI%3D»); the route hands them back decoded.
        val list = ArtistSectionBuffer.GuestList("MPADUCa", "ggMIegYIARoCAQI%3D", emptyList())
        assertTrue(list.isList("MPADUCa", "ggMIegYIARoCAQI="))
        assertTrue(list.isList("MPADUCa", "ggMIegYIARoCAQI%3D"))
        assertFalse(list.isList("MPADUCa", "ggMIegYIARoCAQM="))
        assertFalse(list.isList("MPADUCb", "ggMIegYIARoCAQI="))
        assertTrue(ArtistSectionBuffer.GuestList("MPADUCa", null, emptyList()).isList("MPADUCa", "null"))
        assertFalse(ArtistSectionBuffer.GuestList("MPADUCa", null, emptyList()).isList("MPADUCa", "ggM="))
        // Decoded as Navigation does: a «+» stays a «+»; a «%» that is no escape stays.
        assertEquals("a+b=", ArtistSectionBuffer.percentDecoded("a+b%3D"))
        assertEquals("50%zz", ArtistSectionBuffer.percentDecoded("50%zz"))
        assertEquals("Ñ/", ArtistSectionBuffer.percentDecoded("%C3%91%2F"))
        assertFalse(ArtistSectionBuffer.sameParams("a+b", "a b"))
    }

    @Test
    fun `row 1239 review - a Various Artists compilation is matched only of the same year, never without one`() {
        fun guest(year: Int?) = AppleMusicArtistPage.Album("a1", "Navidad", "Varios artistas", guestYear = year)
        val label2012 = album("MPREb_2012", "Navidad", 2012, "Various Artists")
        val label2020 = album("MPREb_2020", "Navidad", 2020, "Various Artists")
        val undated = album("MPREb_x", "Navidad", null, "Various Artists")
        assertEquals(label2020, ArtistExtraSources.pickAppearsOnMatch(guest(2019), listOf(label2012, label2020), "Marcos Witt"))
        assertNull("another label's of another year", ArtistExtraSources.pickAppearsOnMatch(guest(2019), listOf(label2012, undated), "Marcos Witt"))
        assertNull("Apple's own shelf gives no year", ArtistExtraSources.pickAppearsOnMatch(guest(null), listOf(label2020), "Marcos Witt"))
        // A concrete artist's record keeps the rule it had: same title and liveness, credited to its primary artist.
        val juntos = AppleMusicArtistPage.Album("a2", "Juntos", "Alex Campos")
        val hit = album("MPREb_j", "Juntos", null, "Alex Campos")
        assertEquals(hit, ArtistExtraSources.pickAppearsOnMatch(juntos, listOf(hit), "Marcos Witt"))
    }

    @Test
    fun `row 1239 review - the page searches only the first Aparece en records, last, and leaves the rest to its Ver todo`() = runBlocking {
        val guests = (1..15).map { AppleMusicArtistPage.Album("g$it", "Colaboración $it", "Artista $it") }
        val memo = ArtistExtraSources.MatchMemo()
        val known = album("MPREb_g14", "Colaboración 14", 2020, "Artista 14")
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g14"), known) // answered on an earlier visit (kept on the phone)
        memo.put(ArtistExtraSources.appearsMemoKey("mx", "g15"), null) // «not on YouTube Music», kept too
        val order = Collections.synchronizedList(ArrayList<String>())
        val guestsMayGo = kotlinx.coroutines.CompletableDeferred<Unit>()
        val shelvesMatched = kotlinx.coroutines.CompletableDeferred<Unit>()
        var backlog: List<String>? = null
        val resolving = async {
            ArtistExtraSources.resolve(
                apple = AppleMusicArtistPage.Sections(
                    liveAlbums = emptyList(), appearsOn = guests,
                    similarArtists = listOf(AppleMusicArtistPage.Artist("1", "Danilo Montero")), store = "mx",
                ),
                artistName = "Marcos Witt",
                artistChannelId = "UCwitt",
                sections = emptyList(),
                searchAlbums = { q -> order += "album $q"; emptyList() },
                searchArtists = { q -> order += "artist $q"; listOf(artist("UCdanilo", "Danilo Montero")) },
                memo = memo,
                appearsBudget = ArtistExtraSources.APPEARS_PAGE_BUDGET,
                beforeGuests = { guestsMayGo.await() },
                onGuestBacklog = { pending -> backlog = pending.map { it.appleId } },
                onShelvesMatched = { shelvesMatched.complete(Unit) },
            )
        }
        // The other shelves are done without waiting for the guests, and no guest was searched before them.
        kotlinx.coroutines.withTimeout(5_000) { shelvesMatched.await() }
        assertEquals(listOf("artist Danilo Montero"), order.toList())
        guestsMayGo.complete(Unit)
        val resolved = resolving.await()
        assertEquals("the first 12 only", ArtistExtraSources.APPEARS_PAGE_BUDGET, order.count { it.startsWith("album ") })
        assertEquals("Artista 1 Colaboración 1", order[1].removePrefix("album "))
        assertFalse("past the budget: never searched by the page", order.any { it.endsWith("Colaboración 13") })
        assertEquals("the one unanswered past the budget goes to its «Ver todo»", listOf("g13"), backlog)
        assertEquals("a kept answer is shown with no search", listOf(known.id), resolved.extras.appearsOn.map { it.id })
        assertTrue(resolved.complete)
    }

    @Test
    fun `row 1239 third review - the backlog kept on the phone is cut as the pass cuts it, by the guest shelves' titles`() = runBlocking {
        val guests = (1..14).map { AppleMusicArtistPage.Album("g$it", "Colaboración $it", "Artista $it") }
        // YouTube Music's own «Aparece en» shows record 13 (an album) and record 14 (a song) by title; an own shelf with the same title
        // (his «Colaboración 1») takes nothing away.
        val sections = listOf(
            ArtistSection("Álbumes", listOf(album("MPREb_own", "Colaboración 1", 2020)), null),
            ArtistSection(
                "Aparece en",
                listOf(album("MPREb_c13", "Colaboración 13", 2020, "Artista 13"), SongItem(id = "s14", title = "Colaboración 14", artists = emptyList(), thumbnail = "")),
                null,
            ),
        )
        val candidates = ArtistExtraSources.appearsCandidates(guests, sections)
        assertEquals((1..12).map { "g$it" }, candidates.map { it.appleId })
        // The pass never searches nor queues those two: the restored queue ([ArtistViewModel.offerKeptGuestBacklog]) is the same.
        var backlog: List<String>? = null
        val searched = Collections.synchronizedList(ArrayList<String>())
        ArtistExtraSources.resolve(
            apple = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = guests, similarArtists = emptyList(), store = "mx"),
            artistName = "Marcos Witt",
            artistChannelId = "UCwitt",
            sections = sections,
            searchAlbums = { q -> searched += q; emptyList() },
            searchArtists = { emptyList() },
            memo = ArtistExtraSources.MatchMemo(),
            appearsBudget = 10,
            onGuestBacklog = { pending -> backlog = pending.map { it.appleId } },
        )
        assertEquals(listOf("g11", "g12"), backlog)
        assertFalse(searched.any { it.endsWith("Colaboración 13") || it.endsWith("Colaboración 14") })
        assertEquals(guests, ArtistExtraSources.appearsCandidates(guests, sections.take(1)))
    }

    @Test
    fun `row 1239 - a namesake's Spotify profile adds no Aparece en, his own does`() {
        // The identity proof the artist page applies to Spotify before its «Aparece en» is used (row 1221's provenSameArtist).
        fun profile(vararg titles: String) = SpotifyArtistInfo.Info(
            spotifyId = "x", monthlyListeners = null, biography = null, topTracks = emptyList(), thisIs = null, includedIn = emptyList(),
            discography = titles.map { SpotifyArtistInfo.Release(it, it, null, 2020, null, "ALBUM") },
        )
        val own = listOf("Poderoso", "Tu Fidelidad", "Alabanzas a Dios")
        val his = ArtistExtraSources.catalogTitles(profile("Poderoso", "Alabanzas a Dios", "Sana Nuestra Tierra"))
        val namesake = ArtistExtraSources.catalogTitles(profile("Poderoso", "Night Drive", "Neon"))
        assertTrue(ArtistExtraSources.provenSameArtist(his, own, "Marcos Witt"))
        assertFalse("one title in common is chance", ArtistExtraSources.provenSameArtist(namesake, own, "Marcos Witt"))
    }

    @Test
    fun `a Spotify-only release goes to the shelf its type says`() {
        fun release(id: String, name: String, year: Int, kind: String?) = SpotifyArtistInfo.Release(id, name, null, year, null, kind)
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(apple("Vida", "2003"), apple("Vida", "2019")),
        )
        val merged = ArtistExtraSources.withSpotifyReleases(
            apple,
            listOf(
                release("1", "Al Taller del Maestro", 2004, "SINGLE"),
                release("2", "Mis Favoritas", 2015, "COMPILATION"),
                release("3", "Regreso a Casa (En Vivo)", 2012, "ALBUM"),
                release("4", "Derroche de Amor", 2014, "ALBUM"),
                release("5", "Vida", 2019, "ALBUM"), // Apple's second «Vida»
                release("6", "Vida", 2011, "ALBUM"), // a third one, of another year: two of that title at Apple, neither of 2010–2012
                release("7", "Bendito Sea", 2020, "EP"),
            ),
            "Alex Campos",
        )
        assertEquals(listOf("Al Taller del Maestro", "Bendito Sea"), merged.singles.map { it.title })
        assertEquals(listOf("Mis Favoritas"), merged.compilations.map { it.title })
        assertEquals(listOf("Regreso a Casa (En Vivo)"), merged.liveAlbums.map { it.title })
        assertEquals(listOf("Vida", "Vida", "Derroche de Amor", "Vida"), merged.studioAlbums.map { it.title })
        assertEquals("sp:6", merged.studioAlbums.last().appleId)
    }

    @Test
    fun `an edition Apple shows, the same title written otherwise and a guest record are not added from Spotify`() {
        // The real cases of the 2026-12-04 audit (Apple's shelves read in full, Spotify's overview).
        fun release(name: String, year: Int, kind: String) = SpotifyArtistInfo.Release(name, name, null, year, null, kind)
        fun sections(vararg albums: AppleMusicArtistPage.Album) =
            AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), studioAlbums = albums.toList())
        // Taylor Swift (mx): Apple's albums shelf has «…: THE ANTHOLOGY» and «…: The Encore» (2026), not the standard editions.
        val swift = sections(apple("THE TORTURED POETS DEPARTMENT: THE ANTHOLOGY", "2024"), apple("The Life of a Showgirl: The Encore", "2026"))
        val ts = ArtistExtraSources.withSpotifyReleases(
            swift,
            listOf(release("THE TORTURED POETS DEPARTMENT", 2024, "ALBUM"), release("The Life of a Showgirl", 2025, "ALBUM")),
            "Taylor Swift",
        )
        assertSame(swift, ts)
        // Drake (us): «For All The Dogs Scary Hours Edition» on Apple; Spotify's singles hold another artist's «Ya Hit (feat. Drake…)».
        val drake = sections(apple("For All The Dogs Scary Hours Edition", "2023"))
        assertSame(
            drake,
            ArtistExtraSources.withSpotifyReleases(
                drake,
                listOf(release("For All The Dogs", 2023, "ALBUM"), release("Ya Hit (feat. Drake, Travis Scott & Loe Shimmy)", 2026, "SINGLE")),
                "Drake",
            ),
        )
        // Alex Campos (mx): «Acústico (El Sonido del Silencio)» there, «Acústico - El Sonido del Silencio» on Spotify; Frank Sinatra (us): a
        // 2024 remix Apple dates 1984 next to the original.
        val alex = sections(apple("Acústico (El Sonido del Silencio)", "2006"))
        assertSame(alex, ArtistExtraSources.withSpotifyReleases(alex, listOf(release("Acústico - El Sonido del Silencio", 2006, "ALBUM")), "Alex Campos"))
        val sinatra = sections(apple("L.A. Is My Lady", "1984"), apple("L.A. Is My Lady (Deluxe Edition) [2024 Mix]", "1984"))
        assertSame(
            sinatra,
            ArtistExtraSources.withSpotifyReleases(sinatra, listOf(release("L.A. Is My Lady (Deluxe Edition / 2024 Mix)", 2024, "COMPILATION")), "Frank Sinatra"),
        )
        // A release that is only on Spotify is still added: Alex Campos' 2025 single «Te Necesito».
        val added = ArtistExtraSources.withSpotifyReleases(alex, listOf(release("Te Necesito", 2025, "SINGLE")), "Alex Campos")
        assertEquals(listOf("Te Necesito"), added.singles.map { it.title })
    }

    @Test
    fun `a Spotify release another version, year or title tells apart from Apple's is added`() {
        // Review fix: the cases the first merge dropped.
        fun release(name: String, year: Int, kind: String) = SpotifyArtistInfo.Release(name, name, null, year, null, kind)
        fun sections(vararg albums: AppleMusicArtistPage.Album) =
            AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), studioAlbums = albums.toList())
        val apple = sections(apple("Una Noche Contigo", "2018"), apple("Vida", "1995"), apple("Amor Eterno", "2020"))
        val merged = ArtistExtraSources.withSpotifyReleases(
            apple,
            listOf(
                release("Una Noche Contigo (Versión Cumbia)", 2018, "SINGLE"), // another version
                release("Una Noche Contigo (Remix)", 2019, "SINGLE"),
                release("Vida", 2024, "SINGLE"), // a plain title of another year: no reissue
                release("Amor", 2020, "ALBUM"), // a shorter title, not an edition of «Amor Eterno»
            ),
            "Alex Campos",
        )
        assertEquals(listOf("Una Noche Contigo (Versión Cumbia)", "Una Noche Contigo (Remix)", "Vida"), merged.singles.map { it.title })
        assertEquals(listOf("Una Noche Contigo", "Vida", "Amor Eterno", "Amor"), merged.studioAlbums.map { it.title })
        // «with» in a title is no guest credit: John Denver's own «An Evening with John Denver».
        val denver = ArtistExtraSources.withSpotifyReleases(sections(), listOf(release("An Evening with John Denver", 1975, "ALBUM")), "John Denver")
        assertEquals(listOf("An Evening with John Denver"), denver.studioAlbums.map { it.title })
        // The same mix written in the plural is the same release (Michael Jackson's «… Def Mixes) - EP» on Apple).
        val mj = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(),
            singles = listOf(apple("Love Never Felt So Good (David Morales and Eric Kupper Def Mixes) - EP", "2014")),
        )
        assertSame(mj, ArtistExtraSources.withSpotifyReleases(mj, listOf(release("Love Never Felt So Good (David Morales and Eric Kupper Def Mix)", 2014, "SINGLE")), "Michael Jackson"))
    }

    @Test
    fun `a Deezer-only release joins its shelf once, never one Apple or Spotify already has`() {
        // Owner 2026-12-08 («compara todas las fuentes… y ahora Deezer, sin repetir ningún lanzamiento»).
        fun release(id: String, name: String, year: Int?, kind: String?) = SpotifyArtistInfo.Release(id, name, null, year, null, kind)
        val apple = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(apple("Acústico (El Sonido del Silencio)", "2006")),
        )
        val withSpotify = ArtistExtraSources.withSpotifyReleases(apple, listOf(release("sp1", "Te Necesito", 2025, "SINGLE")), "Alex Campos")
        val merged = ArtistExtraSources.withDeezerReleases(
            withSpotify,
            listOf(
                release("1", "Acústico - El Sonido del Silencio", 2006, "ALBUM"), // Apple's, written otherwise
                release("2", "Te Necesito", 2025, "SINGLE"), // Spotify's
                release("3", "Te Necesito", 2025, "EP"), // the same title and year: the same release, as for Spotify's
                release("4", "Lenguaje de Amor", 2010, "ALBUM"),
                release("5", "Lenguaje de Amor", 2010, "ALBUM"), // its explicit / clean twin
                release("6", "Mis Favoritas", 2015, "COMPILATION"),
                release("7", "Regreso a Casa (En Vivo)", 2012, "ALBUM"),
                release("8", "Gloria (feat. Alex Campos)", 2019, "SINGLE"), // another artist's record he is a guest on
                release("9", "Al Taller del Maestro", 2004, null), // no type: an album, as Spotify's
                release("10", "Te Necesito", 2019, "SINGLE"), // a title already listed, Deezer dating it otherwise: the same release
            ),
            "Alex Campos",
        )
        assertEquals(withSpotify.studioAlbums, merged.studioAlbums.take(withSpotify.studioAlbums.size))
        assertEquals(listOf("dz:4", "dz:9"), merged.studioAlbums.drop(withSpotify.studioAlbums.size).map { it.appleId })
        assertEquals(listOf("sp:sp1"), merged.singles.map { it.appleId })
        assertEquals(listOf("dz:6"), merged.compilations.map { it.appleId })
        assertEquals(listOf("dz:7"), merged.liveAlbums.map { it.appleId })
        assertEquals(2010, merged.studioAlbums.first { it.appleId == "dz:4" }.year)
        assertSame("no Deezer read: the shelves as they were", withSpotify, ArtistExtraSources.withDeezerReleases(withSpotify, emptyList(), "Alex Campos"))
        // A Deezer-only release is never read as an Apple list (no iTunes lookup of a Deezer id): its own list reads Deezer's songs.
        assertNull(ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, "us", ArtistExtraSources.DEEZER_ID_PREFIX + "4"))
    }

    // ── Row 1039 (owner 2026-12-09, Funky: «álbumes repetidos y álbumes que no tienen nada que ver con el cantante») ──

    /** Funky's own releases as his YouTube Music page lists them (the real ones of the owner's screenshot). */
    private val funkyOwn = listOf("La Locura", "PARÉNTESIS", "Rewind", "Rojo", "Agua", "Indestructible", "Reset", "Corriendo Para Ganar")

    @Test
    fun `row 1039 - a catalogue found by name completes the page only when it shares titles with the artist's`() {
        // Funky's iTunes catalogue (id 80960663, us store): his.
        assertTrue(ArtistExtraSources.sameArtistCatalog(listOf("Reset", "Indestructible", "UNO", "Especie en Peligro", "Rojo", "La Fiesta - Single"), funkyOwn))
        // The Lithuanian band «Funky»: nothing in common — not his, nothing is added from it.
        assertFalse(ArtistExtraSources.sameArtistCatalog(listOf("Tarp krentančių žvaigždžių", "Dešimties Metų Istorija", "Funkytown"), funkyOwn))
        assertFalse("nothing to compare is no proof", ArtistExtraSources.sameArtistCatalog(emptyList(), funkyOwn))
        assertFalse("nothing to compare is no proof", ArtistExtraSources.sameArtistCatalog(listOf("Reset"), emptyList()))
        // A newcomer with a single or two: one title in common is enough.
        assertTrue(ArtistExtraSources.sameArtistCatalog(listOf("Rojo - Single"), funkyOwn))
        // A big catalogue sharing one title by chance is not.
        assertFalse(ArtistExtraSources.sameArtistCatalog(listOf("Rojo", "Uno", "Dos", "Tres", "Cuatro"), funkyOwn))
        val sections = AppleMusicArtistPage.Sections(
            liveAlbums = listOf(apple("En Vivo", "2019")), appearsOn = listOf(apple("Más", "Redimi2")), similarArtists = emptyList(),
            studioAlbums = listOf(apple("Rojo", "2022")), singles = listOf(apple("La Fiesta - Single", "2020")),
            latestRelease = apple("La Locura, Vol. 1", "2026"), topSongs = listOf("Mi Locura"),
        )
        assertEquals(setOf("Rojo", "La Fiesta - Single", "En Vivo", "La Locura, Vol. 1", "Mi Locura"), ArtistExtraSources.catalogTitles(sections).toSet())
        val stripped = ArtistExtraSources.withoutReleases(sections)
        assertTrue(stripped.studioAlbums.isEmpty() && stripped.singles.isEmpty() && stripped.liveAlbums.isEmpty() && stripped.appearsOn.isEmpty())
        assertNull(stripped.latestRelease)
        assertEquals("its top songs stay (no release added from them)", listOf("Mi Locura"), stripped.topSongs)
    }

    @Test
    fun `row 1039 - Apple's X, Vol 1 is YouTube Music's album X when its songs are there`() {
        assertEquals("La Locura", ArtistExtraSources.withoutFirstVolume("La Locura, Vol. 1"))
        assertEquals("X", ArtistExtraSources.withoutFirstVolume("X Vol. 1"))
        assertEquals("X", ArtistExtraSources.withoutFirstVolume("X (Vol. 1)"))
        assertEquals("En Vivo", ArtistExtraSources.withoutFirstVolume("En Vivo, Vol. 1 - Single"))
        assertNull(ArtistExtraSources.withoutFirstVolume("X, Vol. 2"))
        assertNull(ArtistExtraSources.withoutFirstVolume("Vol. 1"))
        assertNull(ArtistExtraSources.withoutFirstVolume("Revival"))
        // Apple «La Locura, Vol. 1» (2026-01-23, 9 songs, real durations) and YouTube Music's «La Locura» (2026, the same 9 songs).
        val appleTracks = listOf(
            "Mi Locura" to 252000L, "Una Sola" to 219393L, "Tiempo Perfecto" to 157500L, "Plan Plan" to 190154L, "En Pedazos" to 250971L,
            "Libre" to 190820L, "Alma Abrazada" to 189231L, "Fue Tu Amor" to 305625L, "Trascendental" to 160000L,
        ).map { (title, ms) -> AppleMusicArtistPage.Track(title, listOf("Funky"), "La Locura, Vol. 1", ms) }
        fun songsOf(tracks: List<AppleMusicArtistPage.Track>) = tracks.mapIndexed { i, t ->
            SongItem(id = "v$i", title = t.title, artists = listOf(Artist("Funky", null)), duration = ((t.durationMs ?: 0L) / 1000).toInt(), thumbnail = "")
        }
        val volume = apple("La Locura, Vol. 1", "2026")
        val yt = album("MPREb_locura", "La Locura", 2026, "Funky")
        assertTrue(ArtistExtraSources.sameFirstVolume(volume, yt, appleTracks, songsOf(appleTracks)))
        assertFalse("another year", ArtistExtraSources.sameFirstVolume(volume, yt.copy(year = 2024), appleTracks, songsOf(appleTracks)))
        assertFalse("another title", ArtistExtraSources.sameFirstVolume(volume, yt.copy(title = "La Locura 2"), appleTracks, songsOf(appleTracks)))
        val other = appleTracks.mapIndexed { i, t -> t.copy(title = "Otra Canción $i") }
        assertFalse("other songs", ArtistExtraSources.sameFirstVolume(volume, yt, appleTracks, songsOf(other)))
        assertFalse("half of them", ArtistExtraSources.sameFirstVolume(volume, yt, appleTracks, songsOf(appleTracks.take(4))))
        assertFalse("not a first volume", ArtistExtraSources.sameFirstVolume(apple("La Locura", "2026"), yt, appleTracks, songsOf(appleTracks)))
    }

    @Test
    fun `row 1039 - Spotify's backing-track edition is not added`() {
        fun release(name: String, year: Int, kind: String) = SpotifyArtistInfo.Release(name, name, null, year, null, kind)
        val sections = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), studioAlbums = listOf(apple("UNO", "2022")))
        val merged = ArtistExtraSources.withSpotifyReleases(
            sections,
            listOf(release("UNO (Pistas Originales)", 2022, "ALBUM"), release("Rojo (Instrumental)", 2022, "ALBUM"), release("La Pista", 2023, "SINGLE")),
            "Funky",
        )
        assertEquals(listOf("UNO"), merged.studioAlbums.map { it.title })
        assertEquals("«pista» alone is a word of titles", listOf("La Pista"), merged.singles.map { it.title })
        // Deezer's go through the same rule.
        assertEquals(listOf("UNO"), ArtistExtraSources.withDeezerReleases(sections, listOf(release("UNO (Pistas Originales)", 2022, "ALBUM")), "Funky").studioAlbums.map { it.title })
        // Review: a release instrumental by itself (an instrumental pianist's) is his, not an edition of another one: added.
        val pianist = AppleMusicArtistPage.Sections(liveAlbums = emptyList(), appearsOn = emptyList(), similarArtists = emptyList(), studioAlbums = listOf(apple("Hymns", "2019")))
        assertEquals(
            listOf("Hymns", "Instrumental Worship, Vol. 3"),
            ArtistExtraSources.withSpotifyReleases(pianist, listOf(release("Instrumental Worship, Vol. 3", 2021, "ALBUM")), "Some Pianist").studioAlbums.map { it.title },
        )
    }

    // ── Row 1069 (owner, beta9): «Álbumes imprescindibles» as Apple Music shows it, from the Apple page Aura already reads ──

    @Test
    fun `an essential album is shown as the page's own item of it, and one with none is left out`() {
        fun essential(id: String, title: String, year: Int?) = AppleMusicArtistPage.Essential(id, title, "One line.", year)
        val rush = album("MPREb_rush", "A Rush of Blood to the Head", 2002)
        val guestRush = album("MPREb_guest", "A Rush of Blood to the Head", 2002)
        val parachutes = built("1122782080", "Parachutes", 2000)
        val sections = listOf(
            ArtistSection("Álbumes", listOf(rush, parachutes), null),
            ArtistSection("Aparece en", listOf(guestRush), null),
        )
        val essentials = listOf(
            // The page's own album of the same release, never a guest shelf's.
            essential("1122775993", "A Rush of Blood to the Head", 2002),
            // The item that stands for the same Apple release (a built list): by id, whatever its title.
            essential("1122782080", "Parachutes (Remastered)", 2000),
            // Not on the page: no row (nothing is searched, and a row must open something).
            essential("999", "Ghost Stories", 2014),
            // The same release twice: one row.
            essential("1122775993", "A Rush of Blood to the Head", 2002),
        )
        val shown = ArtistExtraSources.essentialItems(essentials, sections, mapOf(parachutes.id to "1122782080"))
        assertEquals(listOf(rush.id, parachutes.id), shown.map { it.first.id })
        assertEquals("One line.", shown.first().second.description)
        // Another release of the same title (another year) is not it.
        assertTrue(
            ArtistExtraSources.essentialItems(
                listOf(essential("1", "A Rush of Blood to the Head", 2012)),
                listOf(ArtistSection("Álbumes", listOf(rush), null)),
                emptyMap(),
            ).isEmpty(),
        )
        assertTrue(ArtistExtraSources.essentialItems(emptyList(), sections, emptyMap()).isEmpty())
    }

    @Test
    fun `an essential with no year never opens a single or an EP of the same title`() {
        // Review fix (Taylor Swift's «1989», «Red», «Fearless»; 8 of Bob Dylan's 9 come with no year).
        val essentials = listOf(
            AppleMusicArtistPage.Essential("1", "1989", null, null),
            AppleMusicArtistPage.Essential("2", "Red", null, null),
        )
        val single1989 = album("MPREb_s1989", "1989", 2024)
        val singleRed = album("MPREb_sred", "Red", 2023)
        val epRed = album("MPREb_epred", "Red - EP", 2012)
        val sections = listOf(
            ArtistSection("Último lanzamiento", listOf(single1989), null),
            ArtistSection("Sencillos y EP", listOf(singleRed), null),
            ArtistSection("Álbumes", listOf(epRed), null),
        )
        assertTrue(ArtistExtraSources.essentialItems(essentials, sections, emptyMap()).isEmpty())
        // The album of that title on the Albums shelf is the one taken.
        val album1989 = album("MPREb_a1989", "1989", 2014)
        val withAlbum = sections + ArtistSection("Álbumes", listOf(album1989), null)
        assertEquals(listOf(album1989.id), ArtistExtraSources.essentialItems(essentials, withAlbum, emptyMap()).map { it.first.id })
        // Apple's own id still finds its release on any own shelf: the same release, not a title guess.
        assertEquals(
            listOf(singleRed.id),
            ArtistExtraSources.essentialItems(essentials, sections, mapOf(singleRed.id to "2")).map { it.first.id },
        )
    }

    @Test
    fun `with no Albums shelf the page reads, an essential matches only by Apple's id`() {
        // Third review: no title match off the Albums shelf — another artist's album on a translated guest shelf, a «Latest release»
        // single, a live or compilations shelf were opened.
        val essentials = listOf(AppleMusicArtistPage.Essential("1", "1989", null, null))
        val guest = album("MPREb_guest1989", "1989", 2015, "Ryan Adams")
        val japaneseGuestOnly = listOf(ArtistSection("参加作品", listOf(guest), null))
        assertTrue(ArtistExtraSources.essentialItems(essentials, japaneseGuestOnly, emptyMap()).isEmpty())
        val latest1989 = album("MPREb_s1989", "1989", 2024)
        val noAlbums = listOf(
            ArtistSection("Latest release", listOf(latest1989), null),
            ArtistSection("Live albums", listOf(album("MPREb_live", "1989 (Live)", 2015)), null),
            ArtistSection("Compilations", listOf(album("MPREb_comp", "1989", 2016)), null),
            ArtistSection("アルバム", listOf(album("MPREb_a1989", "1989", 2014)), null),
        )
        assertTrue(ArtistExtraSources.essentialItems(essentials, noAlbums, emptyMap()).isEmpty())
        // Apple's own id still finds its release on any own shelf: the same release, not a title guess.
        assertEquals(
            listOf(latest1989.id),
            ArtistExtraSources.essentialItems(essentials, noAlbums, mapOf(latest1989.id to "1")).map { it.first.id },
        )
    }

    @Test
    fun `an essential opens the one album of its title without edition parts, and never another record of it`() {
        // Fourth review: an allow list on both sides — only brackets and dash suffixes made of edition words and numbers are dropped.
        fun only(title: String, year: Int?, vararg shelf: AlbumItem) = ArtistExtraSources.essentialItems(
            listOf(AppleMusicArtistPage.Essential("1", title, null, year)),
            listOf(ArtistSection("Albums", shelf.toList(), null)),
            emptyMap(),
        ).map { it.first.id }
        val morningGlory = album("MPREb_mg", "(What's the Story) Morning Glory?", 1995)
        val beHereNow = album("MPREb_bhn", "Be Here Now", 1997)
        assertEquals(
            listOf(morningGlory.id),
            only("(What's the Story) Morning Glory? (Deluxe Edition) [Remastered]", null, beHereNow, morningGlory),
        )
        val kindOfBlue = album("MPREb_kob", "Kind of Blue", 1959)
        assertEquals(listOf(kindOfBlue.id), only("Kind of Blue (Legacy Edition)", 1959, kindOfBlue))
        val thriller = album("MPREb_thr", "Thriller", 1982)
        assertEquals(listOf(thriller.id), only("Thriller (25th Anniversary Edition)", null, thriller))
        assertEquals(listOf(thriller.id), only("Thriller (25º Aniversario)", null, thriller))
        assertEquals(listOf(thriller.id), only("Thriller - Special Edition", 1982, thriller))
        val rumours = album("MPREb_rum", "Rumours", 1977)
        assertEquals(listOf(rumours.id), only("Rumours (Collector's Edition)", null, rumours))
        // The same on the YouTube side: its edition parts are dropped too.
        val abbeyRoad09 = album("MPREb_abbey09", "Abbey Road - Remastered 2009", 1969)
        assertEquals(listOf(abbeyRoad09.id), only("Abbey Road", 1969, abbeyRoad09))
        // A title with «live» in it is the title.
        val liveThroughThis = album("MPREb_ltt", "Live Through This", 1994)
        assertEquals(listOf(liveThroughThis.id), only("Live Through This", 1994, liveThroughThis))
        // The five review cases: each part that is no edition keeps them apart, whatever side it is on.
        assertTrue(only("Red", null, album("MPREb_redtv", "Red (Taylor's Version)", 2021)).isEmpty())
        assertTrue(only("Nevermind", 1991, album("MPREb_nmlive", "Nevermind (Live)", 1991)).isEmpty())
        assertTrue(only("Seal (Deluxe Edition)", 1991, album("MPREb_s94", "Seal", 1994)).isEmpty())
        assertTrue(only("Weezer (Blue Album)", 1994, album("MPREb_wred", "Weezer (Red Album)", 2008)).isEmpty())
        assertTrue(only("Hybrid Theory (Remixed)", 2002, album("MPREb_ht", "Hybrid Theory", 2000)).isEmpty())
        // And every other version on either side: a mix, live, acoustic, sessions, «Taylor's Version», stripped, reimagined.
        val abbeyRoad = album("MPREb_abbey", "Abbey Road", 1969)
        val versions = listOf(
            "Abbey Road (2019 Mix)", "Abbey Road (Live)", "Abbey Road - Live", "Abbey Road (Acoustic)", "Abbey Road (Sessions)",
            "Abbey Road (Stripped)", "Abbey Road (Reimagined)", "Abbey Road (Remastered Version)",
        )
        for (title in versions) {
            assertTrue(title, only(title, null, abbeyRoad).isEmpty())
            assertTrue("YouTube $title", only("Abbey Road", null, album("MPREb_v", title, 1969)).isEmpty())
        }
        assertTrue(only("Fearless (Taylor's Version)", null, album("MPREb_fearless", "Fearless", 2008)).isEmpty())
        // sameRelease, which the discography (row 1039) uses, still tells a 2019 mix from the 1969 album.
        assertFalse(ArtistExtraSources.sameRelease(AppleMusicArtistPage.Album("1", "Abbey Road (2019 Mix)", "2019"), abbeyRoad))
        // Never a similar title; never two years more than one apart, edition or not.
        assertTrue(only("Abbey Road", null, album("MPREb_sessions", "Abbey Road Sessions", 1969)).isEmpty())
        assertTrue(only("Abbey Road", 2019, abbeyRoad).isEmpty())
        assertTrue(only("Abbey Road (50th Anniversary)", 2019, abbeyRoad).isEmpty())
        assertEquals(listOf(abbeyRoad.id), only("Abbey Road (50th Anniversary)", 1970, abbeyRoad))
    }

    @Test
    fun `two albums or more with an essential's title are a doubt, and a doubt drops the row`() {
        // Seal's «Seal (Deluxe Edition)» 1991 and «Seal» 1994; Weezer's self-titled albums.
        fun shown(title: String, year: Int?, vararg shelf: AlbumItem) = ArtistExtraSources.essentialItems(
            listOf(AppleMusicArtistPage.Essential("1", title, null, year)),
            listOf(ArtistSection("Álbumes", shelf.toList(), null)),
            emptyMap(),
        ).map { it.first.id }
        val sealDeluxe91 = album("MPREb_s91", "Seal (Deluxe Edition)", 1991)
        val seal94 = album("MPREb_s94", "Seal", 1994)
        for (title in listOf("Seal", "Seal (Deluxe Edition)")) {
            for (year in listOf(null, 1991, 1994)) assertTrue("$title $year", shown(title, year, sealDeluxe91, seal94).isEmpty())
        }
        assertTrue(shown("Weezer", 1994, album("MPREb_w1", "Weezer", 1994), album("MPREb_w2", "Weezer", 2001)).isEmpty())
        // Weezer's colours are each their own record: one is it, the others are not.
        val colours = listOf("Black", "Teal", "White", "Red", "Green", "Blue")
            .mapIndexed { i, colour -> album("MPREb_w$i", "Weezer ($colour Album)", 2019 - i) }.toTypedArray()
        assertTrue(shown("Weezer (Deluxe Edition)", 2004, *colours).isEmpty())
        assertEquals(listOf("MPREb_w5"), shown("Weezer (Blue Album) [Deluxe Edition]", null, *colours))
        // An album beside an edition of it is a doubt; beside its sessions or demos, it is the one.
        val abbeyRoad = album("MPREb_abbey", "Abbey Road", 1969)
        assertTrue(shown("Abbey Road (Super Deluxe Edition)", null, album("MPREb_abbey09", "Abbey Road (Remastered 2009)", 2009), abbeyRoad).isEmpty())
        val others = listOf("Sessions", "Demos", "Instrumentals", "Outtakes").map { album("MPREb_" + it, "Abbey Road ($it)", 2019) }
        assertEquals(listOf(abbeyRoad.id), shown("Abbey Road (Super Deluxe Edition)", null, *(others + abbeyRoad).toTypedArray()))
        assertTrue(shown("Abbey Road (Super Deluxe Edition)", null, *others.toTypedArray()).isEmpty())
        // One record listed twice (two browse ids, same title, year and artist) is one album: it opens.
        val nevermind = album("MPREb_nm1", "Nevermind", 1991, "Nirvana")
        val nevermindAgain = album("MPREb_nm2", "Nevermind", 1991, "Nirvana")
        assertEquals(listOf(nevermind.id), shown("Nevermind", 1991, nevermind, nevermindAgain))
        assertEquals(listOf(nevermind.id), shown("Nevermind (Remastered)", null, nevermind, nevermindAgain))
    }

    @Test
    fun `the essential albums travel with the extras, and a namesake's page brings none`() {
        val essentials = listOf(AppleMusicArtistPage.Essential("1", "Parachutes", null, 2000))
        val withThem = ArtistExtraSources.Extras.EMPTY.copy(essentials = essentials)
        // A later run without them (the playlists shown first, a partial pass) keeps the earlier ones.
        assertEquals(essentials, (ArtistExtraSources.Extras.EMPTY + withThem).essentials)
        assertEquals(essentials, (withThem + ArtistExtraSources.Extras.EMPTY).essentials)
        val page = AppleMusicArtistPage.Sections.EMPTY.copy(essentials = essentials)
        assertTrue(ArtistExtraSources.withoutReleases(page).essentials.isEmpty())
    }

    // Owner 2026-12-16: «cuando me meto a algunos artistas no tiene el orden de su discografía de Apple Music y eso es una prioridad para mí
    // que se cumpla sí o sí, y que lo demás se autocomplete de las otras plataformas Deezer, Spotify, YouTube Music… sin repetir nada».

    @Test
    fun `the albums shelf follows Apple's order and the other stores' releases fill in by year without repeats`() = runBlocking {
        val alfa = album("MPREb_a", "Alfa", 2020)
        val beta = album("MPREb_b", "Beta", 2018)
        val delta = album("MPREb_d", "Delta", 2010)
        val gamma = album("MPREb_c", "Gamma", 2015) // YouTube Music's alone
        // YouTube Music's own order is not Apple's.
        val sections = listOf(ArtistSection("Álbumes", listOf(beta, alfa, delta, gamma), null))
        val applePage = AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(),
            appearsOn = emptyList(),
            similarArtists = emptyList(),
            studioAlbums = listOf(
                AppleMusicArtistPage.Album("101", "Alfa", "2020"),
                AppleMusicArtistPage.Album("102", "Beta", "2018"),
                AppleMusicArtistPage.Album("104", "Delta", "2010"),
            ),
        )
        val spotify = listOf(
            SpotifyArtistInfo.Release("e", "Épsilon", null, 2012, null, "ALBUM"),
            SpotifyArtistInfo.Release("b", "Beta", null, 2018, null, "ALBUM"), // Apple's: never added twice
        )
        val deezer = listOf(
            SpotifyArtistInfo.Release("z", "Zeta", null, 2022, null, "ALBUM"),
            SpotifyArtistInfo.Release("a", "Alfa", null, 2020, null, "ALBUM"), // Apple's
            SpotifyArtistInfo.Release("e2", "Épsilon", null, 2012, null, "ALBUM"), // Spotify's
        )
        val stores = ArtistExtraSources.withDeezerReleases(
            ArtistExtraSources.withSpotifyReleases(applePage, spotify, "Artista"),
            deezer,
            "Artista",
        )
        assertEquals(listOf("101", "102", "104", "sp:e", "dz:z"), stores.studioAlbums.map { it.appleId })
        val epsilon = album("MPREb_e", "Épsilon", 2012)
        val zeta = album("MPREb_z", "Zeta", 2022)
        val resolved = ArtistExtraSources.resolve(
            apple = stores,
            artistName = "Artista",
            artistChannelId = "UCartista",
            sections = sections,
            searchAlbums = { emptyList() },
            searchArtists = { emptyList() },
            ownCatalog = listOf(epsilon, zeta),
        )
        assertEquals("Apple's own releases only", mapOf("MPREb_a" to 0, "MPREb_b" to 1, "MPREb_d" to 2), resolved.extras.appleAlbumOrder)
        val merged = ArtistExtraSources.merge(sections, resolved.extras, "L", "A", "F", albumsTitle = "Álbumes")
        assertEquals(
            listOf("MPREb_z", "MPREb_a", "MPREb_b", "MPREb_c", "MPREb_e", "MPREb_d"),
            merged.single { it.title == "Álbumes" }.items.map { it.id },
        )
        // A Namesake's Apple page taken away: no Apple order left.
        assertTrue(resolved.extras.withoutSources(apple = true, spotify = false, deezer = false).appleAlbumOrder.isEmpty())
    }

    @Test
    fun `Apple's order is followed even when no store adds anything, and never with fewer than two of Apple's`() {
        val a = album("MPREb_a", "Alfa", 2020)
        val b = album("MPREb_b", "Beta", 2020)
        val yt = album("MPREb_y", "Solo YouTube", null)
        val sections = listOf(
            ArtistSection("Álbumes", listOf(b, yt, a), null),
            ArtistSection("Sencillos", listOf(album("MPREb_s2", "Dos", 2024), album("MPREb_s1", "Uno", 2024)), null),
        )
        val extras = ArtistExtraSources.Extras.EMPTY.copy(
            appleAlbumOrder = mapOf("MPREb_a" to 0, "MPREb_b" to 1),
            appleSingleOrder = mapOf("MPREb_s1" to 0, "MPREb_s2" to 1),
        )
        val merged = ArtistExtraSources.merge(sections, extras, "L", "A", "F", albumsTitle = "Álbumes", singlesTitle = "Sencillos")
        val byTitle = merged.associate { it.title to it.items.map { item -> item.id } }
        assertEquals("one without a year stays right after the item it followed", listOf("MPREb_a", "MPREb_b", "MPREb_y"), byTitle["Álbumes"])
        assertEquals(listOf("MPREb_s1", "MPREb_s2"), byTitle["Sencillos"])
        assertEquals(listOf(b, yt, a), ArtistExtraSources.orderByApple(listOf(b, yt, a), mapOf("MPREb_a" to 0)))
        // Its «Ver todo»: by year, then Apple's order.
        assertEquals(
            listOf("MPREb_a", "MPREb_b", "MPREb_y"),
            ArtistExtraSources.seeAllOrder(listOf(yt, b, a), ArtistExtraSources.appleOrderFor("Álbumes", extras)).map { it.id },
        )
        assertEquals(listOf("MPREb_b", "MPREb_a", "MPREb_y"), ArtistExtraSources.seeAllOrder(listOf(yt, b, a), emptyMap()).map { it.id })
        assertTrue(ArtistExtraSources.appleOrderFor("Aparece en", extras).isEmpty())
    }
}

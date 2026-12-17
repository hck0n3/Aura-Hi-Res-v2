package iad1tya.echo.music.utils.discovery

import iad1tya.echo.music.utils.discovery.DiscoveryParsers.ItunesEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiscoveryRulesTest {

    private val today = LocalDate.of(2026, 12, 3)

    private fun entry(title: String, genre: String?, date: LocalDate?, artist: String = "A") =
        ItunesEntry(appleId = title, isAlbum = true, title = title, artist = artist, genre = genre, releaseDate = date, artworkUrl = null, durationMs = 0)

    @Test
    fun `the same song across services, accents, case and feat aside`() {
        assertEquals(
            DiscoveryRules.songKey("Sexo Nama (feat. De La Rose)", "Anuel AA"),
            DiscoveryRules.songKey("sexo nama", "Anuel AA & De La Rose"),
        )
        assertEquals(DiscoveryRules.fold("Canción"), DiscoveryRules.fold("CANCION"))
        assertEquals("Fuerza Regida", DiscoveryRules.leadArtist("Fuerza Regida, Grand Theft Auto VI"))
    }

    @Test
    fun `a discovery shelf never repeats what Inicio already shows, and hides when fewer than three are left`() {
        val shown = hashSetOf("a|x")
        assertEquals(listOf("b|x", "c|x", "d|x"), DiscoveryRules.claimFresh(listOf("a|x", "b|x", "c|x", "b|x", "d|x"), shown, { it }, min = 3))
        assertTrue(shown.containsAll(listOf("b|x", "c|x", "d|x")))
        assertNull("only one new: hidden", DiscoveryRules.claimFresh(listOf("b|x", "c|x", "e|x"), shown, { it }, min = 3))
        assertTrue("a hidden shelf claims nothing", "e|x" !in shown)
    }

    @Test
    fun `top genres weigh the listening time and skip unknown artists`() {
        val genres = DiscoveryRules.topGenres(
            artistWeights = listOf("Bad Bunny" to 500L, "Feid" to 300L, "Coldplay" to 600L, "Unknown" to 9_000L),
            genreByArtist = mapOf("bad bunny" to "Latin Urban", "feid" to "Latin Urban", "coldplay" to "Alternative"),
        )
        assertEquals(listOf("Latin Urban", "Alternative"), genres)
    }

    @Test
    fun `the week's releases fit the user's genres first and leave out DJ mixes, pre-releases and old ones`() {
        val ranked = DiscoveryRules.rankNewReleases(
            entries = listOf(
                entry("Rock record", "Rock", today.minusDays(1)),
                entry("Mix (DJ Mix)", "Latin Urban", today.minusDays(1)),
                entry("Old", "Latin Urban", today.minusDays(30)),
                entry("Future", "Latin Urban", today.plusDays(10)),
                entry("Urbano", "Latin Urban", today.minusDays(6)),
                entry("Pop in Spanish", "Pop in Spanish", today),
                entry("No date", "Latin Urban", null),
            ),
            topGenres = listOf("Latin Urban", "Pop"),
            today = today,
            limit = 10,
        )
        assertEquals(listOf("Urbano", "Pop in Spanish", "Rock record"), ranked.map { it.title })
    }

    @Test
    fun `iTunes genres map to Spotify's categories, the most specific first`() {
        assertEquals("0JQ5DAqbMKFxXaXKP7zcDp", DiscoveryRules.categoryIdForGenre("Pop Latino"))
        assertEquals("0JQ5DAqbMKFxXaXKP7zcDp", DiscoveryRules.categoryIdForGenre("Latin Urban"))
        assertEquals("0JQ5DAqbMKFDTEtSaS4R92", DiscoveryRules.categoryIdForGenre("Regional Mexican"))
        assertEquals("0JQ5DAqbMKFy0OenPG51Av", DiscoveryRules.categoryIdForGenre("Christian & Gospel"))
        assertEquals("0JQ5DAqbMKFQ00XGBls6ym", DiscoveryRules.categoryIdForGenre("Hip-Hop/Rap"))
        assertEquals("0JQ5DAqbMKFEZPnFQSFB1T", DiscoveryRules.categoryIdForGenre("R&B/Soul"))
        assertEquals("0JQ5DAqbMKFCWjUTdzaG0e", DiscoveryRules.categoryIdForGenre("Indie Pop"))
        assertEquals("0JQ5DAqbMKFEC4WFtoNRpw", DiscoveryRules.categoryIdForGenre("Pop"))
        assertNull(DiscoveryRules.categoryIdForGenre("Soundtrack"))
    }

    /** Registry row 962 (G1): inside a YouTube Music genre / mood, the Spotify category whose lists are shown below. */
    @Test
    fun `a genre or mood page finds Spotify's category of the same name, else of its genre words`() {
        val grid = listOf(
            DiscoveryParsers.SpotifyCategory("relax", "Relajación", null, null),
            DiscoveryParsers.SpotifyCategory("0JQ5DAqbMKFxXaXKP7zcDp", "Música latina", null, null),
            DiscoveryParsers.SpotifyCategory("0JQ5DAqbMKFDXXwE9BDJAr", "Rock", null, null),
        )
        assertEquals("same name, accents and case aside", "relax", DiscoveryRules.categoryForPage("relajacion", grid)?.id)
        assertEquals("by its genre words", "0JQ5DAqbMKFxXaXKP7zcDp", DiscoveryRules.categoryForPage("Latina", grid)?.id)
        assertEquals("0JQ5DAqbMKFDXXwE9BDJAr", DiscoveryRules.categoryForPage("Hard rock", grid)?.id)
        assertNull("the grid lacks that category", DiscoveryRules.categoryForPage("Jazz", grid))
        assertNull("no name and no genre word", DiscoveryRules.categoryForPage("Para el camino", grid))
        assertNull(DiscoveryRules.categoryForPage("", grid))
        assertNull("no grid, no lists", DiscoveryRules.categoryForPage("Rock", emptyList()))
    }

    @Test
    fun `editorial playlists take turns between genres and never repeat`() {
        val latin = DiscoveryParsers.SpotifyCategory("l", "Latina", null, null)
        val pop = DiscoveryParsers.SpotifyCategory("p", "Pop", null, null)
        fun card(id: String) = DiscoveryParsers.SpotifyPlaylistCard(id, id, null, null)
        val out = DiscoveryRules.interleavePlaylists(
            listOf(
                latin to listOf(DiscoveryParsers.SpotifyShelf("a", listOf(card("1"), card("2"), card("3")))),
                pop to listOf(DiscoveryParsers.SpotifyShelf("b", listOf(card("2"), card("4")))),
            ),
            perCategory = 3,
            limit = 4,
        )
        assertEquals(listOf("1", "2", "3", "4"), out.map { it.second.id })
    }

    @Test
    fun `charts merge, a song in both sources climbs and shows once`() {
        val apple = listOf("a|x", "b|x", "c|x")
        val spotify = listOf("c|x", "d|x")
        assertEquals(listOf("c|x", "a|x", "b|x"), DiscoveryRules.mergeCharts(listOf(apple, spotify), { it }, limit = 3))
    }

    @Test
    fun `new to you leaves out known artists, takes turns between seeds and never repeats`() {
        val out = DiscoveryRules.newToYou(
            seeds = listOf(listOf("Rauw Alejandro", "J Balvin", "Feid"), listOf("Feid", "Tainy"), listOf("JHAYCO")),
            nameOf = { it },
            knownArtists = setOf(DiscoveryRules.fold("J Balvin")),
            limit = 4,
        )
        assertEquals(listOf("Rauw Alejandro", "Feid", "JHAYCO", "Tainy"), out)
    }

    @Test
    fun `the discoverer score is 0 for the biggest artists, 100 for the smallest, weighted by listening`() {
        assertEquals(0, DiscoveryRules.discovererScore(listOf(90_000_000L to 10L)))
        assertEquals(100, DiscoveryRules.discovererScore(listOf(5_000L to 10L)))
        assertEquals(50, DiscoveryRules.discovererScore(listOf(316_228L to 1L)))
        val mostlySmall = DiscoveryRules.discovererScore(listOf(90_000_000L to 1L, 5_000L to 9L))!!
        assertTrue(mostlySmall in 85..95)
        assertNull(DiscoveryRules.discovererScore(emptyList()))
    }

    @Test
    fun `the user's genres lead the genre chips, Apple's order after them`() {
        fun g(id: String, title: String) = DiscoveryParsers.AppleGenre(id, title)
        val apple = listOf(g("1", "Acoustic"), g("2", "Hip-Hop/Rap"), g("3", "Latin"), g("4", "Pop"), g("5", "Urbano Latino"))
        val ordered = DiscoveryRules.orderGenres(apple, listOf("Latin", "Pop"))
        assertEquals(listOf("Latin", "Pop", "Acoustic", "Hip-Hop/Rap", "Urbano Latino"), ordered.map { it.title })
        // iTunes calls it «Latin Urban»: the genre sharing a word is chosen.
        assertEquals("Latin", DiscoveryRules.preferredGenre(apple, listOf("Latin Urban"))?.title)
        assertEquals("Hip-Hop/Rap", DiscoveryRules.preferredGenre(apple, listOf("Hip-Hop/Rap", "Latin"))?.title)
        assertNull("no taste, nothing is asked", DiscoveryRules.preferredGenre(apple, emptyList()))
        assertNull(DiscoveryRules.preferredGenre(apple, listOf("Classical")))
        assertEquals(apple, DiscoveryRules.orderGenres(apple, emptyList()))
    }

    @Test
    fun `genre releases keep only the followed artists, every credited artist counts`() {
        // Credit lines as Apple's genre pages gave them on 2026-12-04 (one subtitle link: «A, B & C»).
        val credited = listOf(
            "Alan Jackson & George Strait", "Thelma & James", "Lainey Wilson", "Matt Maeson, Albert Hammond Jr & The Technicolors",
            "Bad Bunny feat. Jhayco", "Beyoncé", "Various Artists",
        )
        val followed = setOf("George Strait", "Thelma & James", "Albert Hammond Jr", "JHAYCO", "Beyonce").mapTo(HashSet(), DiscoveryRules::fold)
        assertEquals(
            listOf("Alan Jackson & George Strait", "Thelma & James", "Matt Maeson, Albert Hammond Jr & The Technicolors", "Bad Bunny feat. Jhayco", "Beyoncé"),
            DiscoveryRules.byFollowedArtists(credited, followed) { it },
        )
        assertEquals("following nobody shows nothing", emptyList<String>(), DiscoveryRules.byFollowedArtists(credited, emptySet()) { it })
        // A followed name is never matched as part of a longer one.
        assertEquals(emptyList<String>(), DiscoveryRules.byFollowedArtists(listOf("Alan Jackson Jr"), setOf(DiscoveryRules.fold("Alan Jackson"))) { it })
    }

    @Test
    fun `credits split only on whole words, a name that starts with feat or ft is kept`() {
        assertEquals("A", DiscoveryRules.leadArtist("A featuring B"))
        assertEquals("A", DiscoveryRules.leadArtist("A feat. B"))
        assertEquals("A", DiscoveryRules.leadArtist("A Ft B"))
        assertEquals("Feathers", DiscoveryRules.leadArtist("Feathers & Bones"))
        assertEquals("Ftisland", DiscoveryRules.leadArtist("Ftisland"))
        val followed = setOf(DiscoveryRules.fold("B"))
        assertEquals(listOf("A featuring B"), DiscoveryRules.byFollowedArtists(listOf("A featuring B", "A featuringB"), followed) { it })
    }

    @Test
    fun `a followed name with its own separator matches next to other credits`() {
        val followed = setOf("Thelma & James", "Tyler, The Creator", "Earth, Wind & Fire", "Lil Nas X").mapTo(HashSet(), DiscoveryRules::fold)
        val credited = listOf(
            "Thelma & James, Other", "Tyler, The Creator & Kali Uchis", "Earth, Wind & Fire feat. X", "Lil Nas X & Billy",
            "Earth, Wind & Water", "Tyler & Kali Uchis",
        )
        assertEquals(credited.take(4), DiscoveryRules.byFollowedArtists(credited, followed) { it })
        // Known and kept (review of 39f91e96): one half of a duo counts as that artist.
        assertEquals(listOf("Thelma & James"), DiscoveryRules.byFollowedArtists(listOf("Thelma & James"), setOf("james")) { it })
    }

    @Test
    fun `the similar-artist seeds are a weighted draw among the top ten, the same for the same seed`() {
        val ranked = (1..20).map { "a$it" }
        val draw = DiscoveryRules.weightedSample(ranked, count = 4, pool = 10, random = kotlin.random.Random(20_000L))
        assertEquals(4, draw.size)
        assertEquals("each once", 4, draw.toSet().size)
        assertTrue("only the first ten", draw.all { it in ranked.take(10) })
        assertEquals("the same seed draws the same", draw, DiscoveryRules.weightedSample(ranked, 4, 10, kotlin.random.Random(20_000L)))
        val draws = (0L until 400L).map { DiscoveryRules.weightedSample(ranked, 4, 10, kotlin.random.Random(it)) }
        assertTrue("not always the same four", draws.toSet().size > 50)
        assertTrue("the first is drawn more than the tenth", draws.count { "a1" in it } > draws.count { "a10" in it })
        assertTrue("the eleventh never", draws.none { "a11" in it })
        // Fewer than asked: all of them; none: none.
        assertEquals(setOf("x", "y"), DiscoveryRules.weightedSample(listOf("x", "y"), 4, 10, kotlin.random.Random(1L)).toSet())
        assertTrue(DiscoveryRules.weightedSample(emptyList<String>(), 4, 10, kotlin.random.Random(1L)).isEmpty())
    }
}

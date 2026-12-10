package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Owner 2026-12-03: the discovery shelves of Inicio. Where they go, the «sin contenido repetido» rule (registry row 928) applied to
 * them, and source guards for what cannot run here (when they load, battery, no playback when a list opens).
 */
class AuraDiscoveryHomeTest {

    @Test
    fun `each shelf goes after the section of its kind, else the nearest one, else before the moods`() {
        val all = listOf(
            HomeSection.KeepListening, HomeSection.NewFromArtists, HomeSection.Mixes, HomeSection.Discover,
            HomeSection.ForgottenFavorites, HomeSection.MonthTop, HomeSection.MoodAndGenres,
        )
        val anchors = auraDiscoveryAnchors(all)
        assertEquals(HomeSection.NewFromArtists, anchors[AuraDiscoveryShelf.RELEASES])
        assertEquals(HomeSection.Mixes, anchors[AuraDiscoveryShelf.EDITORIAL])
        assertEquals(HomeSection.Discover, anchors[AuraDiscoveryShelf.SIMILAR])
        assertEquals(HomeSection.MonthTop, anchors[AuraDiscoveryShelf.CHARTS])

        val few = auraDiscoveryAnchors(listOf(HomeSection.KeepListening, HomeSection.MoodAndGenres))
        assertTrue(AuraDiscoveryShelf.entries.all { few[it] == HomeSection.KeepListening })
        val none = auraDiscoveryAnchors(listOf(HomeSection.MoodAndGenres))
        assertTrue("no section of their kind: drawn before the moods", AuraDiscoveryShelf.entries.all { none[it] == null })
    }

    private fun release(title: String, artist: String) =
        DiscoveryParsers.ItunesEntry(title, true, title, artist, "Pop", LocalDate.of(2026, 12, 1), null, 0)

    @Test
    fun `nothing the feed shows comes back, nothing repeats between shelves, and a short shelf hides`() {
        val feedKeys = setOf(
            iad1tya.echo.music.utils.discovery.DiscoveryRules.songKey("Song A", "X"),
        )
        val charts = DiscoveryRepository.CountryCharts(
            songs = listOf("Song A", "Song B", "Song C", "Song D").map { DiscoveryRepository.ChartSong(it, "X", 0, null) },
            albums = listOf(DiscoveryRepository.ChartAlbum("Album 1", "Y", null)),
        )
        val releases = listOf(release("Song B", "X"), release("R1", "Z"), release("R2", "Z"), release("R3", "Z"))
        val home = buildAuraDiscoveryHome(feedKeys, charts, releases, editorial = null, similar = null)
        assertEquals("the releases claim first", listOf("Song B", "R1", "R2", "R3"), home.releases?.map { it.title })
        assertNull("the chart keeps only C and D: fewer than three, hidden", home.chartSongs)
        assertNull("one album: hidden", home.chartAlbums)
        assertNull(home.editorial)
        assertNull(home.similar)
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the shelves load after Inicio, never in Performance mode or offline, and a list opens without playing`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val discoveryOn = !perfOn && !offlineMode"))
        assertTrue(home.contains("val homeReady = !isLoading && (homePage != null || quickPicks != null)"))
        assertTrue(home.contains("if (discoveryOn && homeReady) discoveryViewModel.loadHome()"))
        assertTrue("one rule for the whole of Inicio", home.contains("buildAuraDiscoveryHome(auraHomeFeedKeys(feed)"))
        assertTrue("TASTE Descubre skips YTM leftover shelves", home.contains("tasteDiscoverOnly = homeMode == AuraHomeMode.TASTE"))
        assertTrue(
            "TASTE Descubre falls back to taste-only similares",
            home.contains("if (!tasteDiscoverOnly)") && home.contains("ytm?.discover.orEmpty().forEach"),
        )
        val shelves = main("ui/newui/AuraDiscoveryShelves.kt")
        val open = shelves.substringAfter("internal fun auraOpenDiscoveryList(").substringBefore("\n}\n")
        assertTrue(open.contains("ArtistListResolver.register(key, title)"))
        assertFalse("opening a list never starts playback", open.contains("playQueue"))
        assertTrue(shelves.contains("DiscoveryRules.claimFresh("))
        val vm = main("viewmodels/DiscoveryViewModel.kt")
        assertTrue("each screen loads once", vm.contains("if (homeStarted) return"))
        val repo = main("utils/discovery/DiscoveryRepository.kt")
        assertTrue("charts and releases once a day", repo.contains("readDaily(context, \"charts.json\"") && repo.contains("readDaily(context, \"releases.json\""))
        for (src in listOf(shelves, vm, repo)) {
            assertFalse("no timer or loop (rule 7)", Regex("""while \(true\)|withFrameNanos|rememberInfiniteTransition|delay\(""").containsMatchIn(src))
        }
    }

    @Test
    fun `TASTE Descubre omits ytm discover and keeps the taste fallback when both exist`() {
        val ytmShelf = List(3) { i ->
            com.music.innertube.models.PlaylistItem("ytm$i", "Chart $i", null, null, null, null, null, null)
        }
        val tasteShelf = List(3) { i ->
            com.music.innertube.models.PlaylistItem("taste$i", "Similar $i", null, null, null, null, null, null)
        }
        val artist = iad1tya.echo.music.db.entities.Artist(
            artist = iad1tya.echo.music.db.entities.ArtistEntity(id = "a1", name = "Seed"),
            songCount = 1,
        )
        val similar = listOf(iad1tya.echo.music.models.SimilarRecommendation(title = artist, items = tasteShelf))
        val ytm = iad1tya.echo.music.viewmodels.YtmHomeShelves(
            forYou = emptyList(),
            listenAgain = emptyList(),
            mixes = emptyList(),
            discover = listOf(ytmShelf),
            usedSections = emptySet(),
        )
        fun feed(tasteOnly: Boolean) = buildAuraHomeFeed(
            sections = listOf(HomeSection.Discover),
            pins = emptyList(),
            ytm = ytm,
            quickPicks = null,
            timeOfDayMix = null,
            aiHeroSongs = null,
            recents = null,
            keepListening = null,
            newFromArtists = null,
            dailyMixes = null,
            genreMix = null,
            similar = similar,
            forgotten = null,
            monthTop = emptyList(),
            accountPlaylists = null,
            community = null,
            homePageSections = null,
            perfOn = false,
            tasteDiscoverOnly = tasteOnly,
        )
        val hybrid = feed(tasteOnly = false)
        assertEquals(listOf(ytmShelf.map { it.id }), hybrid.discoverYt.map { shelf -> shelf.map { it.id } })
        assertTrue(hybrid.discoverLocal.isEmpty())
        val taste = feed(tasteOnly = true)
        assertTrue("TASTE never keeps YTM Descubre noise", taste.discoverYt.isEmpty())
        assertEquals(listOf(tasteShelf.map { it.id }), taste.discoverLocal.map { rec -> rec.items.map { it.id } })
    }
}

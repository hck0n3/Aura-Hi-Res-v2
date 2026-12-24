package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.utils.AppleMusicArtistPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1786 (owner 2026-12-24: «algunos que están en álbumes también están en imprescindibles, en la discografía o en EP… no debe de haber
 * nada repetido», his choice on the card: «Solo el álbum, una vez»). An EP or single named exactly as one of the artist's albums shows
 * once, as the album — on the page and in its Singles & EP «Ver todos». Second message («si un álbum está en imprescindibles no tiene
 * que estar en el apartado de álbumes… tal cual lo de Apple Music»): «Álbumes imprescindibles» shows again, first as on Apple Music, and
 * what it shows leaves the Albums shelf. Another version (a guest, acoustic, live, remix in its name) is another name: it stays. Real data (YouTube Music,
 * 2026-12-24): Lauren Daigle's «How Can It Be» EP (2014, 5 songs), single (2014) and album (2015, 12 songs).
 */
class ArtistReleaseNamedOnceTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun album(id: String, title: String, year: Int?) =
        AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = listOf(Artist("Lauren Daigle", null)), year = year, thumbnail = "")

    private fun ids(items: List<YTItem>) = items.map { it.id }

    private val albums = ArtistSection("Álbumes", listOf(album("LP", "How Can It Be", 2015), album("LP2", "Look Up Child", 2018)), null)

    @Test
    fun `an EP or single named as an album shows once, as the album, and other versions stay`() {
        val singles = ArtistSection(
            "Sencillos y EP",
            listOf(
                album("EP", "How Can It Be", 2014),
                album("S1", "How Can It Be - Single", 2014),
                album("ACO", "How Can It Be (Acoustic)", 2016),
                album("FEAT", "Look Up Child (con Lecrae)", 2019),
                album("NEW", "Thank God I Do", 2023),
            ),
            null,
        )
        val out = ArtistExtraSources.withoutSinglesNamedAsAlbums(listOf(albums, singles))
        assertEquals(listOf("LP", "LP2"), ids(out[0].items))
        assertEquals(listOf("ACO", "FEAT", "NEW"), ids(out[1].items))
    }

    @Test
    fun `review - only of the album's time, and every way the store writes the type`() {
        val singles = ArtistSection(
            "Sencillos y EP",
            listOf(
                album("LATER", "How Can It Be", 2021),
                album("DASH", "How Can It Be – Single", 2015),
                album("PAREN", "How Can It Be (EP)", 2016),
                album("NOYEAR", "Look Up Child", null),
            ),
            null,
        )
        assertEquals(listOf("LATER"), ids(ArtistExtraSources.withoutSinglesNamedAsAlbums(listOf(albums, singles))[1].items))
    }

    @Test
    fun `review - a shelf whose «Ver todos» lists more stays reachable`() {
        val more = com.music.innertube.models.BrowseEndpoint(browseId = "MPADUCa", params = "p")
        val singles = ArtistSection("Singles y EPs", listOf(album("EP", "How Can It Be", 2014)), more)
        assertEquals(singles, ArtistExtraSources.withoutSinglesNamedAsAlbums(listOf(albums, singles))[1])
    }

    @Test
    fun `a Singles shelf left with nothing goes, and a page with no albums is left as it is`() {
        val singles = ArtistSection("Singles y EPs", listOf(album("EP", "how can it be!", 2014)), null)
        assertEquals(listOf("Álbumes"), ArtistExtraSources.withoutSinglesNamedAsAlbums(listOf(albums, singles)).map { it.title })
        val alone = listOf(singles)
        assertTrue(ArtistExtraSources.withoutSinglesNamedAsAlbums(alone) === alone)
    }

    @Test
    fun `an EP filed on the Albums shelf names no album`() {
        val page = listOf(
            ArtistSection("Álbumes", listOf(album("EPA", "Unplugged - EP", 2012)), null),
            ArtistSection("Sencillos", listOf(album("EPS", "Unplugged", 2012)), null),
        )
        assertTrue(ArtistExtraSources.albumNames(page).isEmpty())
    }

    @Test
    fun `second message - Imprescindibles shows again and what it shows leaves the Albums shelf`() {
        val essential = AppleMusicArtistPage.Essential("1", "How Can It Be", null, 2015)
        val shown = listOf<Pair<YTItem, AppleMusicArtistPage.Essential>>(album("LP", "How Can It Be", 2015) to essential)
        assertEquals(listOf("LP2"), ids(ArtistExtraSources.withoutEssentials(albums.items, shown, shelfReachable = false)))
        // The same album under another id (the same title, year and artist) counts as shown too.
        val sameAlbum = listOf<Pair<YTItem, AppleMusicArtistPage.Essential>>(album("LPX", "How Can It Be", 2015) to essential)
        assertEquals(listOf("LP2"), ids(ArtistExtraSources.withoutEssentials(albums.items, sameAlbum, shelfReachable = false)))
        // Every album in Imprescindibles: the shelf goes, unless its «Ver todos» lists more (then it stays reachable).
        val both = shown + (album("LP2", "Look Up Child", 2018) to AppleMusicArtistPage.Essential("2", "Look Up Child", null, 2018))
        assertTrue(ArtistExtraSources.withoutEssentials(albums.items, both, shelfReachable = false).isEmpty())
        assertEquals(albums.items, ArtistExtraSources.withoutEssentials(albums.items, both, shelfReachable = true))
        assertEquals(albums.items, ArtistExtraSources.withoutEssentials(albums.items, emptyList(), shelfReachable = false))
    }

    @Test
    fun `guard - the page, the TV and the Singles «Ver todos» all apply it`() {
        val screen = main("ui/newui/AuraArtistScreen.kt")
        val online = screen.substringAfter("internal fun auraArtistOnlineSections(").substringBefore("return pinLatestArtistRelease(")
        assertTrue(online.contains(".let { ArtistExtraSources.withoutSinglesNamedAsAlbums(it) }"))
        assertTrue(screen.contains("ArtistExtraSources.withoutEssentials(drawn, appleEssentials, shelfReachable = section.moreEndpoint != null)"))
        assertTrue(screen.contains("val appleEssentials = remember(onlineArtistSections, artistExtras) {\n            ArtistExtraSources.essentialItems("))
        assertTrue(screen.contains("if (ownShelf && ArtistExtraSources.isSinglesShelf(section.title)) ArtistExtraSources.albumNames(pageSections) else emptyMap()"))
        val vm = main("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(vm.contains("private fun distinctReleases(") && vm.contains("    val title = MutableStateFlow"))
        val distinct = vm.substringAfter("private fun distinctReleases(").substringBefore("    val title = MutableStateFlow")
        assertTrue(distinct.contains("ArtistExtraSources.withoutAlbumNamesakes(items, albumNames)"))
        assertTrue(main("ui/tv/TvArtistScreen.kt").contains("auraArtistOnlineSections("))
    }
}

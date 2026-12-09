package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards for docs/REGRESSION_REGISTRY.md rows 14, 16/292 and 20 (ArtistItemsViewModel.kt, a shared file).
 * Row 16 already came back once (row 292): these tests make that impossible to repeat silently.
 */
class ArtistItemsRegistryGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val source: String by lazy {
        val f = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt")
        assertTrue("ArtistItemsViewModel.kt se movió: actualiza este test", f.isFile)
        f.readText()
    }

    @Test
    fun `row 14 - the completion cache is keyed by artist AND section, so Albums and Singles never collide`() {
        assertTrue(source.contains("val cacheKey = \"\${artistId ?: \"\"}:\$browseId\""))
    }

    @Test
    fun `row 14 - the Singles and EP section is recognised and completed too`() {
        assertTrue(source.contains("Regex(\"(?i)single|sencillo|\\\\bep\\\\b\").containsMatchIn(pageTitle ?: \"\")"))
    }

    @Test
    fun `rows 16 and 292 - the Albums screen completes against the WHOLE iTunes catalog`() {
        val missingAll = source.substringAfter("val missingAll = itunes").substringBefore("val missing = missingAll")
        // The only allowed EP/Single filter is the one that applies to the Singles screen itself.
        assertTrue(missingAll.contains(".filter { !isSinglesSection || isEpOrSingle(it) }"))
        // Owner 2026-12-08 («EP repetidos donde están todos los álbumes»): the Albums list leaves the EPs/singles to the Singles & EP
        // «Ver todos» ONLY when the artist page has that shelf (singlesShelfIds, filled from YouTube's own shelf). Without it the
        // Albums list stays their only screen and completes them (rows 16 and 292): no other form of the filter is allowed.
        val conditional = ".filter { isSinglesSection || singlesShelfIds.isEmpty() || !isEpOrSingle(it) }"
        assertTrue(missingAll.contains(conditional))
        assertFalse(
            "la pantalla de Álbumes no debe excluir EPs/sencillos (regresión 866b4c8)",
            missingAll.replace(conditional, "").contains("!isEpOrSingle(it)") || missingAll.contains("isEpOrSingle(it) == isSinglesSection"),
        )
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraArtistScreen.kt").readText()
        assertTrue(
            "the Singles shelf ids come only from YouTube's own Singles & EP shelf of the page",
            screen.contains("pageSections.firstOrNull { ArtistExtraSources.isSinglesShelf(it.title) }"),
        )
        assertTrue("el tope de lanzamientos buscados sigue en 80", source.contains("missingReleaseCap: Int = 80"))
    }

    @Test
    fun `row 20 - a truncated upload is not a complete album`() {
        val ok = AlbumQuality(songCount = 12, basicOk = true)
        assertTrue(isComplete(ok, floor = 12))
        assertTrue("60 % del iTunes es suficiente", isComplete(AlbumQuality(songCount = 8, basicOk = true), floor = 13))
        assertFalse("menos del 60 % es un álbum cortado", isComplete(AlbumQuality(songCount = 3, basicOk = true), floor = 13))
        assertFalse("mediana demasiado corta", isComplete(AlbumQuality(songCount = 12, basicOk = false), floor = 12))
        assertFalse("sin sondeo no hay veredicto", isComplete(null, floor = 12))
    }

    @Test
    fun `row 20 - one short track among normal ones marks the album as truncated`() {
        assertTrue(hasTruncatedTrack(listOf(200, 210, 45, 190), median = 200))
        assertFalse("un álbum de temas cortos de verdad no se rechaza", hasTruncatedTrack(listOf(50, 55, 58), median = 55))
    }

    @Test
    fun `row 20 - the merge drops a stale playlist copy once the real album is shown`() {
        val merge = source.substringAfter("private fun mergeDiscography(").substringBefore("fun loadMore()")
        assertTrue(merge.contains("reconKey(item.title) !in albumNorms"))
    }

    @Test
    fun `row 1039 - the artist page (phone and TV) and its Ver todos hide the same namesake albums, held only until the answer`() {
        // Every publish of «Ver todos» goes through the shared answer; the first one holds the possible ones back.
        assertTrue(source.substringAfter("private fun withoutLive(").substringBefore("val title = ").contains("withoutNamesakes(items),"))
        assertTrue(source.contains("if (baseItems.any { it is AlbumItem }) holdNamesakes(baseItems)\n                    itemsPage.value = ItemsPage(items = withoutLive(baseItems)"))
        // Review: the list asks the shared check itself, ends its hold when the albums are decided or the check ended, and puts back
        // what it held through its own filters.
        assertTrue(source.contains("if (name != null) runCatching { ArtistHomonyms.check(id, name, baseItems.filterIsInstance<AlbumItem>()) }"))
        assertTrue(source.contains("ArtistHomonyms.all.combine(ended) { all, done -> done || ArtistHomonyms.settles(baseItems, all[id]) }.first { it }"))
        assertTrue(source.contains("current?.copy(items = distinctReleases(ArtistHomonyms.restore(current.items, baseItems, returning)))"))
        // One iTunes answer per store and session for the page, its lists and «Último lanzamiento».
        assertTrue(source.contains(".map { store -> async { ArtistHomonyms.catalogue(artistName, store, paced = false).orEmpty() } }"))
        // A failing base album that lost to a real one is that one on the artist page too.
        assertTrue(source.contains("AlbumEditions.record(item.browseId, winner)"))
        for (screen in listOf("ui/newui/AuraArtistScreen.kt", "ui/tv/TvArtistScreen.kt")) {
            val text = File(root, "app/src/main/kotlin/com/music/echo/$screen").readText()
            assertTrue(screen, text.contains("viewModel.checkNamesakes(allOnline"))
            assertTrue(screen, text.contains("iad1tya.echo.music.viewmodels.ArtistHomonyms.withoutHidden("))
            assertTrue(screen, text.contains("iad1tya.echo.music.viewmodels.AlbumEditions.withBetterSections("))
            assertTrue(screen, text.contains("viewModel.probeEditions(online"))
        }
        val page = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").readText()
        // The hold always ends in «show»: 8 s after the first albums, with nothing to check, or when the checks end.
        assertTrue(page.contains("kotlinx.coroutines.delay(ArtistHomonyms.HOLD_MS)\n                _namesakeHolding.value = false"))
        assertTrue(page.contains("if (namesakeChecks.get() == 0) _namesakeHolding.value = false"))
        assertTrue(page.contains("if (namesakeChecks.decrementAndGet() == 0) _namesakeHolding.value = false"))
        assertTrue(page.contains("async { ArtistHomonyms.catalogue(name, store, paced = false).orEmpty() }"))
        assertTrue(page.contains("?.let { AlbumEditions.record(album.browseId, it) }"))
    }
}

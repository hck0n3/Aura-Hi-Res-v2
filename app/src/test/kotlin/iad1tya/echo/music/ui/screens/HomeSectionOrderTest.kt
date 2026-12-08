package iad1tya.echo.music.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 432 (owner 2026-10-18): «el apartado de Inicio… que el usuario se sienta identificado, que sienta que esa
 * parte lo conoce muy bien». What is built from the user comes before what is the same for everybody.
 *
 * Updated 2026-12-02 by the owner's order for Inicio («no quiero contenido repetitivo», with the new section list): the
 * quick access (with the pinned playlists) and the «Para ti» hero are drawn above this list, «Top diario», «Canciones del
 * momento», «Reproducido recientemente» and «Tu mix de %s» are no longer shelves of their own, and the order is the owner's.
 * The row-432 rule (personal before generic) is unchanged.
 *
 * Updated 2026-12-06 by row 1001 (owner: «Fijadas en Inicio, nada en Biblioteca»): «Recomendado para ti (IA)» and
 * «Descubrimiento semanal» are no sections any more — they are pinned first in the quick access (`auraHomePins`).
 */
class HomeSectionOrderTest {
    private fun order(
        randomize: Boolean = false,
        seed: Long = 0L,
        tasteOnly: Boolean = false,
        perfOn: Boolean = false,
    ): List<HomeSection> = computeHomeSections(
        randomizeHomeOrder = randomize,
        randomSeed = seed,
        tasteOnlyHome = tasteOnly,
        perfOn = perfOn,
        hasKeepListening = true,
        hasNewFromArtists = true,
        hasMixes = true,
        hasDiscover = true,
        hasForgottenFavorites = true,
        hasMonthTop = true,
        hasPodcasts = true,
        hasAccountPlaylists = true,
        hasCommunity = true,
        homePageSectionIndexes = listOf(2, 5, 6),
        hasMoodAndGenres = true,
    )

    private val personal = listOf(
        HomeSection.KeepListening, HomeSection.NewFromArtists, HomeSection.Mixes, HomeSection.Discover,
        HomeSection.ForgottenFavorites, HomeSection.MonthTop, HomeSection.Podcasts,
        HomeSection.AccountPlaylists,
    )
    private val generic = listOf(
        HomeSection.FromTheCommunity, HomeSection.HomePageSection(2), HomeSection.HomePageSection(5),
        HomeSection.HomePageSection(6), HomeSection.MoodAndGenres,
    )

    @Test
    fun `every personal shelf comes before every generic one`() {
        for (randomize in listOf(false, true)) {
            for (seed in 0L..20L) {
                val sections = order(randomize, seed)
                fun at(s: HomeSection) = sections.indexOf(s).also { assertTrue("$s missing", it >= 0) }
                val lastPersonal = personal.maxOf { at(it) }
                val firstGeneric = generic.minOf { at(it) }
                assertTrue("a generic shelf ($firstGeneric) sits above a personal one ($lastPersonal)", lastPersonal < firstGeneric)
                assertEquals("moods stay last", HomeSection.MoodAndGenres, sections.last())
            }
        }
    }

    @Test
    fun `the default order is the owner's`() {
        assertEquals(
            listOf(
                HomeSection.KeepListening, HomeSection.NewFromArtists, HomeSection.Mixes, HomeSection.Discover,
                HomeSection.ForgottenFavorites, HomeSection.MonthTop,
            ),
            order().take(6),
        )
    }

    @Test
    fun `taste-only keeps the generic shelves out and perf mode keeps only the mixes`() {
        val tasteOnly = order(tasteOnly = true)
        // Owner 2026-12-02: the moods close Inicio even with «Solo mi gusto» on.
        assertEquals(personal + HomeSection.MoodAndGenres, tasteOnly)
        assertEquals(listOf(HomeSection.Mixes), order(perfOn = true))
    }

    /** Owner 2026-12-08: the seasonal playlists, a personal shelf (built from the user's listening), right after «Tus mixes». */
    @Test
    fun `the seasonal shelf follows the mixes, also with taste-only, and stays out in perf mode`() {
        fun seasonal(tasteOnly: Boolean = false, perfOn: Boolean = false) = computeHomeSections(
            randomizeHomeOrder = false, randomSeed = 0L, tasteOnlyHome = tasteOnly, perfOn = perfOn,
            hasKeepListening = true, hasNewFromArtists = true, hasMixes = true, hasDiscover = true,
            hasForgottenFavorites = true, hasMonthTop = true, hasPodcasts = true, hasAccountPlaylists = true,
            hasCommunity = true, homePageSectionIndexes = listOf(2), hasMoodAndGenres = true, hasSeasonal = true,
        )
        for (tasteOnly in listOf(false, true)) {
            val sections = seasonal(tasteOnly = tasteOnly)
            assertEquals(sections.indexOf(HomeSection.Mixes) + 1, sections.indexOf(HomeSection.Seasonal))
            assertEquals(sections.indexOf(HomeSection.Seasonal) + 1, sections.indexOf(HomeSection.Discover))
        }
        assertEquals(listOf(HomeSection.Mixes), seasonal(perfOn = true))
        assertTrue(HomeSection.Seasonal !in order())
    }

    /** Review of the seasonal shelf: it arrives after Inicio is on screen, so with «Orden aleatorio» it must not reshuffle the rest. */
    @Test
    fun `with random order the late seasonal shelf leaves every other shelf where it was`() {
        fun random(seed: Long, seasonal: Boolean, mixes: Boolean = true) = computeHomeSections(
            randomizeHomeOrder = true, randomSeed = seed, tasteOnlyHome = false, perfOn = false,
            hasKeepListening = true, hasNewFromArtists = true, hasMixes = mixes, hasDiscover = true,
            hasForgottenFavorites = true, hasMonthTop = true, hasPodcasts = true, hasAccountPlaylists = true,
            hasCommunity = true, homePageSectionIndexes = listOf(2, 3), hasMoodAndGenres = true, hasSeasonal = seasonal,
        )
        for (seed in 0L..40L) {
            for (mixes in listOf(true, false)) {
                val before = random(seed, seasonal = false, mixes = mixes)
                val after = random(seed, seasonal = true, mixes = mixes)
                assertEquals(before, after - HomeSection.Seasonal)
                val at = after.indexOf(HomeSection.Seasonal)
                val firstGeneric = before.indexOfFirst { it == HomeSection.FromTheCommunity || it is HomeSection.HomePageSection }
                assertEquals(if (mixes) after.indexOf(HomeSection.Mixes) + 1 else firstGeneric, at)
            }
        }
    }
}

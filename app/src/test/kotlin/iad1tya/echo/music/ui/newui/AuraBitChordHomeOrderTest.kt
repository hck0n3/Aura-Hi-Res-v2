package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.ui.screens.HomeSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Registry row 1031: the new design's Inicio follows BitChord's shelf order, every Aura section kept ([auraBitChordHomeOrder]). */
class AuraBitChordHomeOrderTest {
    private val all = listOf(
        HomeSection.KeepListening, HomeSection.NewFromArtists, HomeSection.Mixes, HomeSection.Seasonal, HomeSection.Discover,
        HomeSection.ForgottenFavorites, HomeSection.MonthTop, HomeSection.Podcasts, HomeSection.AccountPlaylists,
        HomeSection.FromTheCommunity, HomeSection.HomePageSection(3), HomeSection.HomePageSection(1), HomeSection.MoodAndGenres,
    )

    @Test
    fun `BitChord's order with the mood shelf after the lead shelf`() {
        assertEquals(
            listOf(
                HomeSection.KeepListening, HomeSection.MoodAndGenres, HomeSection.Mixes, HomeSection.Seasonal, HomeSection.Discover,
                HomeSection.ForgottenFavorites, HomeSection.MonthTop, HomeSection.Podcasts, HomeSection.AccountPlaylists,
                HomeSection.FromTheCommunity, HomeSection.HomePageSection(3), HomeSection.HomePageSection(1), HomeSection.NewFromArtists,
            ),
            auraBitChordHomeOrder(all),
        )
    }

    @Test
    fun `Escuchar de nuevo leads, as BitChord's Recents, whatever order the feed gave`() {
        // Review of row 1031: the docs follow this — the lead shelf IS «Escuchar de nuevo», and the mood shelf comes second.
        val ordered = auraBitChordHomeOrder(all.reversed())
        assertEquals(HomeSection.KeepListening, ordered[0])
        assertEquals(HomeSection.MoodAndGenres, ordered[1])
    }

    @Test
    fun `nothing is added or lost`() {
        assertEquals(all.toSet(), auraBitChordHomeOrder(all).toSet())
        assertEquals(all.size, auraBitChordHomeOrder(all).size)
        assertEquals(emptyList<HomeSection>(), auraBitChordHomeOrder(emptyList()))
        assertEquals(listOf(HomeSection.MoodAndGenres), auraBitChordHomeOrder(listOf(HomeSection.MoodAndGenres)))
        assertEquals(
            listOf(HomeSection.Mixes, HomeSection.MoodAndGenres, HomeSection.NewFromArtists),
            auraBitChordHomeOrder(listOf(HomeSection.NewFromArtists, HomeSection.MoodAndGenres, HomeSection.Mixes)),
        )
    }

    @Test
    fun `the videos go before the community's lists, the feed's shelves or the new releases`() {
        val ordered = auraBitChordHomeOrder(all)
        assertEquals(HomeSection.FromTheCommunity, auraBitChordVideosAnchor(ordered))
        assertEquals(
            HomeSection.NewFromArtists,
            auraBitChordVideosAnchor(listOf(HomeSection.KeepListening, HomeSection.ForgottenFavorites, HomeSection.NewFromArtists)),
        )
        assertNull(auraBitChordVideosAnchor(listOf(HomeSection.KeepListening, HomeSection.MoodAndGenres)))
    }

    @Test
    fun `row 1055 - the week's releases and the country's top go where BitChord appends its new releases and charts`() {
        val ordered = auraBitChordHomeOrder(all)
        val anchors = auraBitChordDiscoveryAnchors(ordered)
        assertEquals(AuraDiscoveryShelf.entries.toSet(), anchors.keys)
        assertEquals(HomeSection.NewFromArtists, anchors[AuraDiscoveryShelf.RELEASES])
        assertNull("the country's top closes Inicio", anchors[AuraDiscoveryShelf.CHARTS])
        // The editorial lists and the similar artists keep their places.
        assertEquals(auraDiscoveryAnchors(ordered)[AuraDiscoveryShelf.EDITORIAL], anchors[AuraDiscoveryShelf.EDITORIAL])
        assertEquals(auraDiscoveryAnchors(ordered)[AuraDiscoveryShelf.SIMILAR], anchors[AuraDiscoveryShelf.SIMILAR])
        // Without «Novedades de tus artistas» the releases go last too, never up after «Escuchar de nuevo».
        val noNew = auraBitChordDiscoveryAnchors(listOf(HomeSection.KeepListening, HomeSection.MoodAndGenres, HomeSection.Mixes))
        assertNull(noNew[AuraDiscoveryShelf.RELEASES])
        assertNull(noNew[AuraDiscoveryShelf.CHARTS])
        // The previous design keeps its anchors.
        assertEquals(HomeSection.MonthTop, auraDiscoveryAnchors(all)[AuraDiscoveryShelf.CHARTS])
        assertEquals(HomeSection.KeepListening, auraDiscoveryAnchors(listOf(HomeSection.KeepListening))[AuraDiscoveryShelf.RELEASES])
    }
}

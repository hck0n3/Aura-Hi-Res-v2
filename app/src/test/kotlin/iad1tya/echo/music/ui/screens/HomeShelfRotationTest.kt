package iad1tya.echo.music.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1678: Inicio's free shelves change order once a day; the fixed ones keep their places. */
class HomeShelfRotationTest {
    private val all = listOf(
        HomeSection.KeepListening, HomeSection.MoodAndGenres, HomeSection.Mixes, HomeSection.Seasonal, HomeSection.Discover,
        HomeSection.ForgottenFavorites, HomeSection.MonthTop, HomeSection.Podcasts, HomeSection.AccountPlaylists,
        HomeSection.FromTheCommunity, HomeSection.HomePageSection(3), HomeSection.NewFromArtists,
    )
    private val fixed = setOf(
        HomeSection.KeepListening, HomeSection.MoodAndGenres, HomeSection.FromTheCommunity, HomeSection.HomePageSection(3),
        HomeSection.NewFromArtists,
    )

    @Test
    fun `the same day gives the same order, nothing added or lost`() {
        val a = HomeShelfRotation.rotate(all, 20_000L)
        assertEquals(a, HomeShelfRotation.rotate(all, 20_000L))
        assertEquals(all.toSet(), a.toSet())
        assertEquals(all.size, a.size)
    }

    @Test
    fun `fixed shelves keep their places and the seasonal shelf stays after the mixes`() {
        for (day in 20_000L until 20_030L) {
            val r = HomeShelfRotation.rotate(all, day)
            for (f in fixed) assertEquals("$f on day $day", all.indexOf(f), r.indexOf(f))
            assertEquals(r.indexOf(HomeSection.Mixes) + 1, r.indexOf(HomeSection.Seasonal))
        }
    }

    @Test
    fun `the free shelves do change from one day to another`() {
        val orders = (20_000L until 20_030L).map { HomeShelfRotation.rotate(all, it) }.toSet()
        assertTrue("rotates over a month", orders.size > 5)
    }

    @Test
    fun `a shelf that arrives later never reorders the others`() {
        val without = all - HomeSection.MonthTop
        val day = 20_123L
        val r1 = HomeShelfRotation.rotate(without, day).filter { HomeShelfRotation.isFree(it) }
        val r2 = HomeShelfRotation.rotate(all, day).filter { HomeShelfRotation.isFree(it) } - HomeSection.MonthTop
        assertEquals(r1, r2)
    }

    @Test
    fun `nothing to rotate leaves the list as it is`() {
        assertEquals(listOf(HomeSection.Mixes), HomeShelfRotation.rotate(listOf(HomeSection.Mixes), 1L))
        assertEquals(emptyList<HomeSection>(), HomeShelfRotation.rotate(emptyList(), 1L))
    }
}

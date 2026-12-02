package iad1tya.echo.music.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02: «Inicio: no quiero contenido repetitivo» + «todo lo que puedas tomar directamente de YouTube Music para el
 * inicio… úsalo». The shelves of the personalised feed are recognised by what they CONTAIN (titles are localised), each id is
 * shown once in the whole Inicio, a shelf left with fewer than three items is hidden, and the feed reloads after four hours.
 */
class HomeFeedRulesTest {
    private val S = YtmItemKind.SONG
    private val A = YtmItemKind.ALBUM
    private val P = YtmItemKind.PLAYLIST
    private val R = YtmItemKind.ARTIST

    private fun shape(vararg items: Pair<YtmItemKind, String>) =
        YtmShelfShape(items.map { it.first }, items.map { it.second })

    private fun songs(n: Int, prefix: String = "v") = shape(*Array(n) { S to "$prefix$it" })

    @Test
    fun `a grid of six or more songs is the songs grid, fewer is not`() {
        assertEquals(YtmShelfRole.SONGS_GRID, ytmShelfRole(songs(6), 0))
        assertEquals(YtmShelfRole.SONGS_GRID, ytmShelfRole(songs(20), 7))
        assertEquals(YtmShelfRole.OTHER, ytmShelfRole(songs(5), 0))
        val withAlbum = shape(*(Array(8) { S to "v$it" } + arrayOf(A to "MPREb_1")))
        assertTrue(ytmShelfRole(withAlbum, 0) != YtmShelfRole.SONGS_GRID)
    }

    @Test
    fun `mixes are a majority of playlists with the mix prefixes`() {
        val mixes = shape(P to "RDTMAK5uy_a", P to "RDAMPLx", P to "RDTMAK5uy_b", P to "PLother")
        assertEquals(YtmShelfRole.MIXES, ytmShelfRole(mixes, 5))
        // Editorial RDCLAK playlists are the same for everybody: not «Tus mixes».
        val editorial = shape(P to "RDCLAK5uy_a", P to "RDCLAK5uy_b", P to "RDCLAK5uy_c")
        assertTrue(ytmShelfRole(editorial, 5) != YtmShelfRole.MIXES)
        val half = shape(P to "RDTMAK5uy_a", P to "PLx", P to "PLy", P to "RDAMPLz")
        assertTrue("half is not a majority", ytmShelfRole(half, 5) != YtmShelfRole.MIXES)
        val plain = shape(P to "PL1", P to "PL2", P to "PL3")
        assertEquals(YtmShelfRole.OTHER, ytmShelfRole(plain, 5))
    }

    @Test
    fun `listen again is a mixed shelf of collections among the first shelves only`() {
        val mixed = shape(A to "MPREb_1", R to "UC1", P to "PL1", S to "v1")
        assertEquals(YtmShelfRole.LISTEN_AGAIN, ytmShelfRole(mixed, 0))
        assertEquals(YtmShelfRole.LISTEN_AGAIN, ytmShelfRole(mixed, YTM_LISTEN_AGAIN_MAX_INDEX))
        assertTrue(ytmShelfRole(mixed, YTM_LISTEN_AGAIN_MAX_INDEX + 1) != YtmShelfRole.LISTEN_AGAIN)
        // A shelf of one kind is not «mixed».
        assertTrue(ytmShelfRole(shape(R to "UC1", R to "UC2", R to "UC3"), 0) != YtmShelfRole.LISTEN_AGAIN)
        // Songs alone are not collections.
        assertTrue(ytmShelfRole(songs(3), 0) != YtmShelfRole.LISTEN_AGAIN)
    }

    @Test
    fun `a majority of albums is a release shelf, never a discover one`() {
        val releases = shape(A to "MPREb_1", A to "MPREb_2", A to "MPREb_3")
        assertEquals(YtmShelfRole.NEW_RELEASES, ytmShelfRole(releases, 6))
        val plan = planYtmHome(listOf(songs(10), releases, shape(R to "UC1", R to "UC2", R to "UC3")))
        assertFalse(1 in plan.discover)
        assertEquals(listOf(2), plan.discover)
    }

    @Test
    fun `the plan takes the first shelf of each role and at most two others for discover`() {
        val feed = listOf(
            songs(20, "q"), // 0 quick picks
            shape(A to "MPREb_1", R to "UC1", P to "PL1"), // 1 listen again
            shape(R to "UC2", R to "UC3", R to "UC4"), // 2 other
            shape(P to "RDTMAK1", P to "RDTMAK2", P to "RDAMPL3"), // 3 mixes
            songs(8, "w"), // 4 a second songs grid: a discover candidate
            shape(P to "PL2", P to "PL3", P to "PL4"), // 5 other
        )
        val plan = planYtmHome(feed)
        assertEquals(0, plan.forYou)
        assertEquals(1, plan.listenAgain)
        assertEquals(3, plan.mixes)
        assertEquals(listOf(2, 4), plan.discover)
        assertEquals(setOf(0, 1, 2, 3, 4), plan.used)
    }

    @Test
    fun `an empty or missing feed plans nothing`() {
        val plan = planYtmHome(emptyList())
        assertNull(plan.forYou)
        assertNull(plan.listenAgain)
        assertNull(plan.mixes)
        assertTrue(plan.discover.isEmpty())
        val noSongs = planYtmHome(listOf(shape(R to "UC1", R to "UC2", R to "UC3")))
        assertNull("no songs grid: «Para ti» falls back to the local picks", noSongs.forYou)
    }

    @Test
    fun `each id is shown once, top to bottom`() {
        val shown = AuraHomeShown()
        assertEquals(listOf("a", "b", "c"), shown.claim(listOf("a", "b", "c")) { it })
        assertEquals(listOf("d", "e", "f"), shown.claim(listOf("a", "d", "e", "f")) { it })
        assertTrue("a" in shown && "f" in shown)
    }

    @Test
    fun `a shelf left with fewer than three is hidden, not refilled, and claims nothing`() {
        val shown = AuraHomeShown()
        shown.claim(listOf("a", "b", "c")) { it }
        assertNull(shown.claim(listOf("a", "b", "x", "y")) { it })
        assertFalse("a hidden shelf leaves its items for the shelves below", "x" in shown)
        assertEquals(listOf("x", "y", "z"), shown.claim(listOf("x", "y", "z")) { it })
    }

    @Test
    fun `duplicates inside one shelf count once and the limit caps what is claimed`() {
        val shown = AuraHomeShown()
        assertEquals(listOf("a", "b"), shown.claim(listOf("a", "a", "b", "c", "d"), limit = 2, min = 1) { it })
        assertFalse("beyond the limit nothing is claimed", "c" in shown)
        assertNull(shown.claim(listOf("a", "a", "a", "b")) { it })
        assertNull(shown.claim(emptyList<String>()) { it })
        assertNull(shown.claim(null as List<String>?) { it })
    }

    @Test
    fun `pins are marked without a size rule`() {
        val shown = AuraHomeShown()
        shown.markAll(listOf("PL1"))
        assertNull(shown.claim(listOf("PL1", "PL2", "PL3")) { it })
        assertEquals(listOf("PL2", "PL3", "PL4"), shown.claim(listOf("PL1", "PL2", "PL3", "PL4")) { it })
    }

    @Test
    fun `the feed is stale after four hours and never before the first load`() {
        val h = 60L * 60 * 1000
        assertFalse(auraHomeFeedIsStale(0L, 100 * h))
        assertFalse(auraHomeFeedIsStale(10 * h, 14 * h))
        assertTrue(auraHomeFeedIsStale(10 * h, 14 * h + 1))
        assertEquals(4 * h, AURA_HOME_FEED_STALE_MS)
    }
}

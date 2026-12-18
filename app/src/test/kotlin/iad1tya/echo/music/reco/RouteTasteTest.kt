package iad1tya.echo.music.reco

import iad1tya.echo.music.eq.audio.OutputCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1677 — taste per kind of output: only the kind, a gentle lean, never a filter. */
class RouteTasteTest {
    private val t0 = 1_700_000_000_000L

    @Test
    fun `each output is one of three kinds, Android Auto is always the car`() {
        assertEquals(RouteTaste.Route.CAR, RouteTaste.routeOf(OutputCategory.CAR, androidAuto = false))
        assertEquals(RouteTaste.Route.CAR, RouteTaste.routeOf(OutputCategory.PHONE_SPEAKER, androidAuto = true))
        assertEquals(RouteTaste.Route.HEADPHONES, RouteTaste.routeOf(OutputCategory.HEADPHONES_WIRED, androidAuto = false))
        assertEquals(RouteTaste.Route.HEADPHONES, RouteTaste.routeOf(OutputCategory.HEADPHONES_BT, androidAuto = false))
        for (other in listOf(OutputCategory.PHONE_SPEAKER, OutputCategory.SPEAKER_BT, OutputCategory.HDMI, OutputCategory.USB_DAC)) {
            assertEquals(other.name, RouteTaste.Route.SPEAKER, RouteTaste.routeOf(other, androidAuto = false))
        }
        assertEquals(listOf("car", "headphones", "speaker"), RouteTaste.Route.values().map { it.key })
    }

    @Test
    fun `plays add up, and past forty both halve so an old habit fades`() {
        var c: RouteTaste.Counts? = null
        repeat(3) { c = RouteTaste.withPlay(c, full = true, now = t0) }
        c = RouteTaste.withPlay(c, full = false, now = t0 + 5)
        assertEquals(RouteTaste.Counts(3, 1, t0 + 5), c)
        var big = RouteTaste.Counts(30, 10, t0)
        big = RouteTaste.withPlay(big, full = true, now = t0)
        assertEquals(RouteTaste.Counts(15, 5, t0), big)
        assertEquals(c, RouteTaste.decode(RouteTaste.encode(c!!)))
        assertNull(RouteTaste.decode("x,1"))
        assertNull(RouteTaste.decode(null))
    }

    @Test
    fun `below three plays an artist leans nothing`() {
        assertNull(RouteTaste.score(1, 1))
        assertEquals(1.0, RouteTaste.score(3, 0)!!, 0.0)
        assertEquals(-1.0, RouteTaste.score(0, 4)!!, 0.0)
        assertEquals(0.5, RouteTaste.score(3, 1)!!, 1e-9)
    }

    @Test
    fun `the lean follows the artist and its style, bounded, and nothing known leans nothing`() {
        val genres = mapOf("marc anthony" to "Salsa y Tropical", "tito nieves" to "Salsa y Tropical", "bad bunny" to "Urbano latino")
        val entries = mapOf(
            "marc anthony" to RouteTaste.Counts(6, 0, t0),
            "tito nieves" to RouteTaste.Counts(1, 0, t0),
            "bad bunny" to RouteTaste.Counts(0, 4, t0),
        )
        val bias = RouteTaste.bias(RouteTaste.Route.CAR, entries, genres)!!
        assertEquals(RouteTaste.Route.CAR, bias.route)
        assertEquals(1.0, bias.lean("Marc Anthony", "Vivir mi vida", null), 1e-9)
        // an artist too new on this route still gets its style's share
        assertEquals(RouteTaste.STYLE_SHARE, bias.lean("Tito Nieves", "x", null), 1e-9)
        assertEquals(-1.0, bias.lean("Bad Bunny", "x", null), 1e-9)
        assertEquals(0.0, bias.lean("Nobody", "x", null), 0.0)
        assertEquals(0.0, bias.lean(null, null, null), 0.0)
        for (a in listOf("Marc Anthony", "Bad Bunny", "Tito Nieves")) assertTrue(kotlin.math.abs(bias.lean(a, "x", null)) <= 1.0)
        assertTrue("a few places at most in the queue", RouteTaste.QUEUE_RANKS <= 3.0)
        assertTrue("a small share of a Home score", RouteTaste.HOME_WEIGHT <= 0.25)
        assertNull(RouteTaste.bias(RouteTaste.Route.SPEAKER, mapOf("a" to RouteTaste.Counts(1, 0, t0)), emptyMap()))
    }

    @Test
    fun `at most three hundred artists per route, the least recently played leave first`() {
        val seen = (1..RouteTaste.MAX_ARTISTS + 1).associate { "car|a$it" to t0 + it }
        assertEquals(setOf("car|a1"), RouteTaste.evicted(seen, RouteTaste.MAX_ARTISTS))
    }
}

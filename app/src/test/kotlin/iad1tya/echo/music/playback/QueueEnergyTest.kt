package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1682 — «Cola con energía suave»: a bounded pass over one smart batch, only on tempos already measured. */
class QueueEnergyTest {
    private fun go(
        items: String,
        tempos: Map<Char, Double>,
        artists: Map<Char, String> = emptyMap(),
        lead: List<String> = emptyList(),
        previous: Double? = null,
        night: Boolean = false,
    ): Pair<String, QueueEnergy.Result<Char>> {
        val r = QueueEnergy.arrange(items.toList(), { tempos[it] }, { artists[it] }, lead, previous, night)
        return r.items.joinToString("") to r
    }

    @Test
    fun `by day the tempo stops jumping`() {
        val (order, r) = go("abcd", mapOf('a' to 90.0, 'b' to 140.0, 'c' to 92.0, 'd' to 138.0))
        assertEquals("acdb", order)
        assertEquals(3, r.moved)
        assertEquals(4, r.known)
    }

    @Test
    fun `at night the slower songs come first`() {
        assertEquals("dcba", go("abcd", mapOf('a' to 140.0, 'b' to 120.0, 'c' to 100.0, 'd' to 80.0), night = true).first)
        // the same tempos: nothing moves
        assertEquals("abc", go("abc", mapOf('a' to 100.0, 'b' to 100.0, 'c' to 100.0), night = true).first)
    }

    @Test
    fun `a song of unknown tempo keeps its exact place`() {
        val (order, _) = go("abxcd", mapOf('a' to 90.0, 'b' to 140.0, 'c' to 92.0, 'd' to 138.0))
        assertEquals("acxbd", order)
        assertEquals('x', order[2])
    }

    @Test
    fun `no song moves more than a few places`() {
        val tempos = "abcdef".mapIndexed { i, c -> c to 200.0 - 10 * i }.toMap()
        val (order, _) = go("abcdef", tempos, night = true)
        assertEquals("dcbafe", order)
        for ((pos, c) in order.withIndex()) assertTrue("$c", kotlin.math.abs("abcdef".indexOf(c) - pos) <= QueueEnergy.MAX_SHIFT)
    }

    @Test
    fun `the artist spacing is never made worse, the seam included`() {
        val tempos = mapOf('a' to 90.0, 'b' to 140.0, 'c' to 92.0, 'd' to 138.0)
        assertEquals("abcd", go("abcd", tempos, mapOf('a' to "x", 'b' to "y", 'c' to "x", 'd' to "y")).first)
        assertEquals("ab", go("ab", mapOf('a' to 140.0, 'b' to 90.0), mapOf('a' to "x", 'b' to "y"), lead = listOf("y")).first)
    }

    @Test
    fun `the song it follows counts, and fewer than two known tempos change nothing`() {
        assertEquals("ba", go("ab", mapOf('a' to 140.0, 'b' to 90.0), previous = 92.0).first)
        val items = listOf('a', 'b')
        val r = QueueEnergy.arrange(items, { if (it == 'a') 120.0 else null }, { null }, emptyList(), 60.0, night = true)
        assertSame(items, r.items)
        assertEquals(0, r.moved)
        assertEquals(1, r.known)
    }

    @Test
    fun `one tempo per song only from steady readings that agree`() {
        assertNull(QueueEnergy.tempoOf(-1.0, -1.0))
        assertNull(QueueEnergy.tempoOf(0.0, 0.0))
        assertEquals(120.0, QueueEnergy.tempoOf(120.0, -1.0)!!, 1e-9)
        assertEquals(121.0, QueueEnergy.tempoOf(120.0, 122.0)!!, 1e-9)
        assertNull("half / double tempo", QueueEnergy.tempoOf(70.0, 140.0))
    }

    @Test
    fun `row 1710 - the genre class is a two-step order, rock and unknown have none`() {
        assertEquals(1.0, QueueEnergy.classStep(DjGenreTable.GenreClass.SOFT)!!, 0.0)
        assertEquals(2.0, QueueEnergy.classStep(DjGenreTable.GenreClass.ENERGETIC)!!, 0.0)
        assertNull(QueueEnergy.classStep(DjGenreTable.GenreClass.ROCK))
        assertNull(QueueEnergy.classStep(DjGenreTable.GenreClass.UNKNOWN))
        assertNull(QueueEnergy.classStep(null))
        // at night the calm one goes first, within the same bounded pass
        val cls = mapOf('a' to DjGenreTable.GenreClass.ENERGETIC, 'b' to DjGenreTable.GenreClass.SOFT)
        val r = QueueEnergy.arrange(listOf('a', 'b'), { QueueEnergy.classStep(cls[it]) }, { null }, emptyList(), null, night = true)
        assertEquals(listOf('b', 'a'), r.items)
    }

    @Test
    fun `night is from ten at night to six in the morning`() {
        assertTrue(QueueEnergy.isNight(22))
        assertTrue(QueueEnergy.isNight(0))
        assertTrue(QueueEnergy.isNight(5))
        assertFalse(QueueEnergy.isNight(6))
        assertFalse(QueueEnergy.isNight(21))
    }
}

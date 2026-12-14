package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueModeTest {
    private val known = setOf("a", "b", "c")
    private fun isKnown(s: String): QueueMode.Companion.Kind? = when {
        s == "?" -> null
        s == "bad" -> QueueMode.Companion.Kind.REJECTED
        s in known -> QueueMode.Companion.Kind.KNOWN
        else -> QueueMode.Companion.Kind.NEW
    }

    @Test
    fun `an artist the user rejected fits neither mode`() {
        assertEquals(listOf("x", "y", "z"), QueueMode.select(listOf("bad", "x", "y", "z"), QueueMode.DISCOVER, 3, ::isKnown))
        assertEquals(listOf("a", "b", "c"), QueueMode.select(listOf("a", "bad", "b", "c"), QueueMode.FAMILIAR, 3, ::isKnown))
    }

    @Test
    fun `blend changes nothing`() {
        val items = listOf("a", "x", "b", "y")
        assertEquals(items, QueueMode.select(items, QueueMode.BLEND, 3, ::isKnown))
    }

    @Test
    fun `familiar keeps the known artists when enough remain`() {
        assertEquals(listOf("a", "b", "c"), QueueMode.select(listOf("a", "x", "b", "y", "c"), QueueMode.FAMILIAR, 3, ::isKnown))
    }

    @Test
    fun `discover keeps the new artists when enough remain`() {
        assertEquals(listOf("x", "y", "z"), QueueMode.select(listOf("a", "x", "b", "y", "z"), QueueMode.DISCOVER, 3, ::isKnown))
    }

    @Test
    fun `a mode never empties the batch - the other kind goes behind`() {
        assertEquals(listOf("a", "x", "y"), QueueMode.select(listOf("x", "a", "y"), QueueMode.FAMILIAR, 3, ::isKnown))
        assertEquals(listOf("a", "b"), QueueMode.select(listOf("a", "b"), QueueMode.DISCOVER, 3, ::isKnown))
    }

    @Test
    fun `an artist nobody can judge fits both modes`() {
        assertEquals(listOf("a", "?", "b"), QueueMode.select(listOf("a", "?", "x", "b"), QueueMode.FAMILIAR, 3, ::isKnown))
        assertEquals(listOf("?", "x", "y"), QueueMode.select(listOf("a", "?", "x", "y"), QueueMode.DISCOVER, 3, ::isKnown))
    }

    @Test
    fun `an unknown stored value is blend`() {
        assertEquals(QueueMode.BLEND, QueueMode.fromPref(null))
        assertEquals(QueueMode.BLEND, QueueMode.fromPref("nonsense"))
        assertEquals(QueueMode.DISCOVER, QueueMode.fromPref("discover"))
    }

    private val now = 1_000_000_000_000L
    private fun listen(artist: String?, listenedMs: Long, ageDays: Long = 0, durationMs: Long = 200_000) =
        QueueMode.Companion.Outcome(artist, now - ageDays * 86_400_000L, listenedMs, durationMs)

    @Test
    fun `songs left to play raise the artist and songs left early lower him`() {
        val out = QueueMode.artistOutcomes(
            List(6) { listen("Kept", 200_000) } + List(6) { listen("Left", 5_000) },
            now,
        )
        assertTrue(out.getValue("kept") > 0.5)
        assertTrue(out.getValue("left") < -0.2)
    }

    @Test
    fun `one listen barely moves an artist`() {
        val one = QueueMode.artistOutcomes(listOf(listen("A", 200_000)), now).getValue("a")
        val many = QueueMode.artistOutcomes(List(10) { listen("A", 200_000) }, now).getValue("a")
        assertEquals(1.0 / 3.0, one, 1e-9)
        assertTrue(many > one)
    }

    @Test
    fun `an old listen weighs less than a recent one`() {
        val recent = QueueMode.artistOutcomes(listOf(listen("A", 200_000)), now).getValue("a")
        val old = QueueMode.artistOutcomes(listOf(listen("A", 200_000, ageDays = 30)), now).getValue("a")
        assertEquals(0.5 / 2.5, old, 1e-9)
        assertTrue(old < recent)
    }

    @Test
    fun `listens without artist or duration are ignored`() {
        assertTrue(QueueMode.artistOutcomes(listOf(listen(null, 10_000), listen(" ", 10_000), listen("A", 10_000, durationMs = 0)), now).isEmpty())
    }
}

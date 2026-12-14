package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueOutcomesTest {
    private val now = 1_000_000_000_000L
    private fun listen(artist: String?, listenedMs: Long, ageDays: Long = 0, durationMs: Long = 200_000) =
        QueueOutcomes.Outcome(artist, now - ageDays * 86_400_000L, listenedMs, durationMs)

    @Test
    fun `songs left to play raise the artist and songs left early lower him`() {
        val out = QueueOutcomes.artistOutcomes(
            List(6) { listen("Kept", 200_000) } + List(6) { listen("Left", 5_000) },
            now,
        )
        assertTrue(out.getValue("kept") > 0.5)
        assertTrue(out.getValue("left") < -0.2)
    }

    @Test
    fun `one listen barely moves an artist`() {
        val one = QueueOutcomes.artistOutcomes(listOf(listen("A", 200_000)), now).getValue("a")
        val many = QueueOutcomes.artistOutcomes(List(10) { listen("A", 200_000) }, now).getValue("a")
        assertEquals(1.0 / 3.0, one, 1e-9)
        assertTrue(many > one)
    }

    @Test
    fun `an old listen weighs less than a recent one`() {
        val recent = QueueOutcomes.artistOutcomes(listOf(listen("A", 200_000)), now).getValue("a")
        val old = QueueOutcomes.artistOutcomes(listOf(listen("A", 200_000, ageDays = 30)), now).getValue("a")
        assertEquals(0.5 / 2.5, old, 1e-9)
        assertTrue(old < recent)
    }

    @Test
    fun `listens without artist or duration are ignored`() {
        assertTrue(QueueOutcomes.artistOutcomes(listOf(listen(null, 10_000), listen(" ", 10_000), listen("A", 10_000, durationMs = 0)), now).isEmpty())
    }
}

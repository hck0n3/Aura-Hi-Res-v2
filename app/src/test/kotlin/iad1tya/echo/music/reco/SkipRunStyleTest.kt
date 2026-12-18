package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1672 (owner 2026-12-18, «Saltos que enseñan más rápido»): two early skips in a row of one known style put it out of the queue. */
class SkipRunStyleTest {
    @Test
    fun `early skips one after another make a run, anything else ends it`() {
        var run = SkipRunStyle.next(emptyList(), "a", earlySkip = true)
        assertEquals(listOf("a"), run)
        run = SkipRunStyle.next(run, "b", earlySkip = true)
        assertEquals(listOf("a", "b"), run)
        // Only the last two count.
        assertEquals(listOf("b", "c"), SkipRunStyle.next(run, "c", earlySkip = true))
        // A song heard to its end, or skipped late, ends the run.
        assertTrue(SkipRunStyle.next(run, "c", earlySkip = false).isEmpty())
    }

    @Test
    fun `two known equal styles put the style out`() {
        assertEquals("reggaeton", SkipRunStyle.excluded(listOf("reggaeton", "reggaeton"), setOf("salsa")))
        assertEquals("reggaeton", SkipRunStyle.excluded(listOf("bachata", "reggaeton", "reggaeton"), emptySet()))
    }

    @Test
    fun `one skip, different styles or an unknown style put nothing out`() {
        assertNull(SkipRunStyle.excluded(listOf("reggaeton"), emptySet()))
        assertNull(SkipRunStyle.excluded(listOf("reggaeton", "bachata"), emptySet()))
        assertNull(SkipRunStyle.excluded(listOf(null, null), emptySet()))
        assertNull(SkipRunStyle.excluded(listOf("reggaeton", null), emptySet()))
        assertNull(SkipRunStyle.excluded(listOf(null, "reggaeton"), emptySet()))
    }

    @Test
    fun `the seed's own style and what the user asked for are never put out`() {
        assertNull(SkipRunStyle.excluded(listOf("salsa", "salsa"), setOf("salsa")))
        assertNull(SkipRunStyle.excluded(listOf("merengue", "merengue"), setOf("salsa", "merengue")))
    }

    @Test
    fun `a style put out keeps its known songs out unless the user asked for it`() {
        val out = setOf("reggaeton")
        assertTrue(SkipRunStyle.keepsOut("reggaeton", out, emptySet()))
        assertFalse(SkipRunStyle.keepsOut("reggaeton", out, setOf("reggaeton")))
        assertFalse(SkipRunStyle.keepsOut("salsa", out, emptySet()))
        // An unknown style never counts against a song.
        assertFalse(SkipRunStyle.keepsOut(null, out, emptySet()))
        assertFalse(SkipRunStyle.keepsOut("reggaeton", emptySet(), emptySet()))
    }

    @Test
    fun `queued songs of a style put out leave, the context's own artists and unknown ones stay`() {
        val queued = listOf(
            SessionStyle.Queued("r1", "reggaeton", ownArtist = false),
            SessionStyle.Queued("r2", "reggaeton", ownArtist = true),
            SessionStyle.Queued("s1", "salsa", ownArtist = false),
            SessionStyle.Queued("u1", null, ownArtist = false),
        )
        assertEquals(setOf("r1"), SkipRunStyle.queuedOut(queued, setOf("reggaeton")))
        assertTrue(SkipRunStyle.queuedOut(queued, emptySet()).isEmpty())
    }
}

package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1470: each song is measured once and kept on disk; unknown fields never break an older or newer file. */
class DjTrackFactsStoreTest {

    @Test
    fun `round trip, unknown keys ignored, broken lines dropped`() {
        val facts = mapOf(
            "abc" to DjTrackFactsStore.Facts(durationMs = 200_000L, leadMs = 640L, relTailMs = 3_500L),
            "hit" to DjTrackFactsStore.Facts(durationMs = 180_000L, relTailMs = 0L, hard = 1),
            "beat" to DjTrackFactsStore.Facts(bpmA = 123.4567, beatA = 412L, barA = 1, bpmZ = 0.0, beatZ = 1_234L, hiResA = 1, loudA = 15_500L),
            "def" to DjTrackFactsStore.Facts(),
        )
        assertEquals(facts, DjTrackFactsStore.decode(DjTrackFactsStore.encode(facts)))
        val text = "xyz\tdur=1000\tfuture=7\tlead=5\n\t\tdur=3\nnoFields\nbad=id\tdur=1"
        val decoded = DjTrackFactsStore.decode(text)
        assertEquals(setOf("xyz"), decoded.keys)
        assertEquals(DjTrackFactsStore.Facts(durationMs = 1000L, leadMs = 5L), decoded["xyz"])
    }

    @Test
    fun `row 2406 - what was called hi-res only for being heard with 32-bit processing is asked again`() {
        fun hiRes(field: String) = DjTrackFactsStore.decode("abc\tdur=1000\t$field").getValue("abc").hiResA
        assertEquals(-1, hiRes("hiResA=1"))
        assertEquals(0, hiRes("hiResA=0"))
        assertEquals(1, hiRes("hiRes=1"))
    }

    @Test
    fun `ids that would break the format are not written, and the file is bounded`() {
        val many = (0 until 500).associate { "id$it" to DjTrackFactsStore.Facts(leadMs = 1L) } + ("a\tb" to DjTrackFactsStore.Facts())
        val text = DjTrackFactsStore.encode(many)
        assertEquals(DjTrackFactsStore.CAP, text.lines().size)
        assertTrue(!text.contains("a\tb\t"))
    }
}

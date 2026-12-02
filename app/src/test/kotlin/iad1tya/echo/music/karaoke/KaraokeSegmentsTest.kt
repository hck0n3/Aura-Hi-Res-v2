package iad1tya.echo.music.karaoke

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-02 (Galaxy Z Fold7, «no tiene suficiente memoria»): the song is separated in pieces, joined without a gap. */
class KaraokeSegmentsTest {

    private fun signal(n: Int, seed: Int) = FloatArray(n) { i -> (((i * 31 + seed) % 997) / 997f) - 0.5f }

    @Test
    fun anIdentitySeparationGivesTheSongBackWhole() {
        val l = signal(100_000, 1)
        val r = signal(100_000, 7)
        var pieces = 0
        val (ol, or) = separateInSegments(l, r, segmentFrames = 30_000, marginFrames = 4_000, fadeFrames = 500,
            cancelled = { false }, progress = { _, _ -> }) { a, b -> pieces++; a.copyOf() to b.copyOf() }
        assertEquals(4, pieces)
        assertArrayEquals(l, ol, 1e-6f) // the crossfade of a value with itself: float rounding only
        assertArrayEquals(r, or, 1e-6f)
    }

    @Test
    fun eachPieceHearsItsContextAndIsBounded() {
        val n = 100_000
        val sizes = ArrayList<Int>()
        separateInSegments(FloatArray(n), FloatArray(n), segmentFrames = 30_000, marginFrames = 4_000, fadeFrames = 500,
            cancelled = { false }, progress = { _, _ -> }) { a, b -> sizes += a.size; a to b }
        // never more than a piece plus its two margins, whatever the song's length
        assertTrue(sizes.all { it <= 30_000 + 2 * 4_000 })
        assertEquals(listOf(34_000, 38_000, 38_000, 14_000), sizes)
    }

    @Test
    fun theSeamCrossfadesFromOnePieceIntoTheNext() {
        val n = 60_000
        var piece = 0
        val (ol, _) = separateInSegments(FloatArray(n), FloatArray(n), segmentFrames = 30_000, marginFrames = 4_000, fadeFrames = 1_000,
            cancelled = { false }, progress = { _, _ -> }) { a, b -> piece++; FloatArray(a.size) { piece.toFloat() } to b }
        assertEquals(1f, ol[28_000], 0f) // first piece before the fade
        assertTrue(ol[29_500] > 1f && ol[29_500] < 2f) // inside the fade
        assertEquals(2f, ol[30_000], 0f) // second piece from the seam on
    }

    @Test(expected = KaraokeCancelled::class)
    fun aCancelledSeparationStopsBeforeTheNextPiece() {
        separateInSegments(FloatArray(10), FloatArray(10), 5, 0, 0, cancelled = { true }, progress = { _, _ -> }) { a, b -> a to b }
    }
}

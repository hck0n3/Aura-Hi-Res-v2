package iad1tya.echo.music.karaoke

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Owner 2026-12-02 («tarda demasiado… que aproveche todos los recursos»): the instrumental plays while the rest of the
 * song is still being made. That is only right if (1) what the segmenter calls final never changes afterwards, and
 * (2) resampling it in parts gives exactly the samples resampling the whole song gives.
 */
class KaraokeProgressiveTest {
    private fun noise(n: Int, seed: Int) = Random(seed).let { r -> FloatArray(n) { r.nextFloat() * 2f - 1f } }

    @Test
    fun `resampling in parts as the input arrives equals resampling the whole input`() {
        for ((inRate, outRate) in listOf(44_100 to 48_000, 44_100 to 96_000, 44_100 to 22_050, 44_100 to 44_100)) {
            val input = noise(200_000, inRate + outRate)
            val r = KaraokeResampler(inRate, outRate)
            val whole = r.process(input)
            val out = FloatArray(whole.size)
            var written = 0
            for (ready in listOf(0, 50, 37_000, 99_999, 150_000, 199_000, 200_000)) {
                // Only the first [ready] samples are there yet: the rest is garbage that must not be read.
                val partial = input.copyOf().also { a -> for (i in ready until a.size) a[i] = 1e9f }
                val target = r.finalOutputs(ready, input.size)
                assertTrue(target >= written)
                r.processRange(partial, input.size, written, target, out, written)
                written = target
            }
            assertEquals(whole.size, written)
            assertArrayEquals("$inRate -> $outRate", whole, out, 0f)
        }
    }

    @Test
    fun `what the segmenter calls final is never changed by a later piece`() {
        val n = 250_000
        val l = noise(n, 1)
        val r = noise(n, 2)
        val finals = mutableListOf<Int>()
        val snapshots = mutableListOf<FloatArray>()
        val (ol, _) = separateInSegments(l, r, segmentFrames = 60_000, marginFrames = 8_000, fadeFrames = 2_000,
            cancelled = { false }, progress = { _, _ -> },
            onFinal = { outL, _, finalUntil -> finals += finalUntil; snapshots += outL.copyOf(finalUntil) },
        ) { a, b ->
            // A "model" whose answer depends on the piece it is given, so seams really blend different values.
            val k = a.size.toFloat()
            FloatArray(a.size) { a[it] * 0.5f + k * 1e-6f } to b.copyOf()
        }
        assertEquals(n, finals.last())
        assertEquals(finals.sorted(), finals)
        snapshots.forEach { snap -> assertArrayEquals(snap, ol.copyOf(snap.size), 0f) }
    }

    /** Owner 2026-12-02 (Fold7: «no hay memoria»): the song lives off the heap; the results must be the same samples. */
    @Test
    fun `off the heap, resampling and separating give exactly the heap results`() {
        for ((inRate, outRate) in listOf(48_000 to 44_100, 44_100 to 48_000, 44_100 to 44_100)) {
            val input = noise(150_000, inRate)
            val r = KaraokeResampler(inRate, outRate)
            val whole = r.process(input)
            val src = SongChannel.OffHeap(input.size).also { it.write(0, input, 0, input.size) }
            val dst = SongChannel.OffHeap(whole.size)
            r.processChannel(src, 0, whole.size, dst, chunk = 7_777)
            assertArrayEquals("$inRate -> $outRate", whole, dst.read(0, whole.size), 0f)
        }
        val n = 120_000
        val l = noise(n, 3)
        val rr = noise(n, 4)
        val model = { a: FloatArray, b: FloatArray -> FloatArray(a.size) { a[it] * 0.5f + a.size * 1e-6f } to b.copyOf() }
        val (heapL, heapR) = separateInSegments(l, rr, 30_000, 4_000, 1_000, { false }, { _, _ -> }) { a, b -> model(a, b) }
        val offL = SongChannel.OffHeap(n)
        val offR = SongChannel.OffHeap(n)
        separateInSegments(
            SongChannel.OffHeap(n).also { it.write(0, l, 0, n) }, SongChannel.OffHeap(n).also { it.write(0, rr, 0, n) },
            offL, offR, 30_000, 4_000, 1_000, { false }, { _, _ -> },
        ) { a, b -> model(a, b) }
        assertArrayEquals(heapL, offL.read(0, n), 0f)
        assertArrayEquals(heapR, offR.read(0, n), 0f)
    }
}

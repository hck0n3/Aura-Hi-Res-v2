package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueReplayTest {
    private fun listen(artist: String, listenedMs: Long, durationMs: Long = 200_000) =
        QueueReplay.Listen(songId = "$artist-$listenedMs", artistName = artist, listenedMs = listenedMs, durationMs = durationMs, queuePicked = true)

    private val listens = listOf(
        listen("kept", 200_000),
        listen("kept", 150_000),
        listen("skipped", 10_000),
        listen("skipped", 20_000),
    )

    @Test
    fun `a score that prefers the kept songs gets 1`() {
        assertEquals(1.0, QueueReplay.pairwiseAccuracy(listens, 0.30) { if (it.artistName == "kept") 1.0 else 0.0 }!!, 1e-9)
    }

    @Test
    fun `a score that prefers the skipped songs gets 0`() {
        assertEquals(0.0, QueueReplay.pairwiseAccuracy(listens, 0.30) { if (it.artistName == "kept") 0.0 else 1.0 }!!, 1e-9)
    }

    @Test
    fun `a score that cannot tell them apart gets one half`() {
        assertEquals(0.5, QueueReplay.pairwiseAccuracy(listens, 0.30) { 0.0 }!!, 1e-9)
    }

    @Test
    fun `a mixed score counts each pair`() {
        val scores = mapOf("kept-200000" to 3.0, "kept-150000" to 1.0, "skipped-10000" to 2.0, "skipped-20000" to 0.0)
        assertEquals(0.75, QueueReplay.pairwiseAccuracy(listens, 0.30) { scores.getValue(it.songId) }!!, 1e-9)
    }

    @Test
    fun `no pair to compare gives null`() {
        assertNull(QueueReplay.pairwiseAccuracy(listens.take(2), 0.30) { 0.0 })
        assertNull(QueueReplay.pairwiseAccuracy(emptyList(), 0.30) { 0.0 })
    }

    @Test
    fun `a listen of unknown duration is left out`() {
        assertNull(QueueReplay.completion(listen("x", 5_000, durationMs = 0)))
        assertNull(QueueReplay.pairwiseAccuracy(listOf(listen("a", 5_000, 0), listen("b", 9_000, 0)), 0.30) { 0.0 })
    }
}

package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 1470 (punto 1): the music end is 30 dB under the song's own body level, not an absolute threshold. */
class DjEdgeAnalysisTest {

    private fun levels(vararg parts: Pair<Int, (Int) -> Float>): FloatArray {
        val out = ArrayList<Float>()
        for ((n, f) in parts) repeat(n) { out.add(f(it)) }
        return out.toFloatArray()
    }

    @Test
    fun `a mastered fade-out ends where it falls 30 dB under the body`() {
        // 30 s at -12 dB, a 10 s fade from -12 to -62 (5 dB/s), 2 s of digital silence.
        val l = levels(3000 to { -12f }, 1000 to { i -> -12f - i * 0.05f }, 200 to { -100f })
        // Body -11.5 (1 dB bins) -> threshold -41.5: the last hop over it is fade hop 589 (-41.45 dB), so the tail is
        // the other 410 fade hops and the 200 silent ones.
        assertEquals(610, DjEdgeAnalysis.relativeTailHops(l, l.size))
    }

    @Test
    fun `a quiet master is judged against its own level`() {
        val l = levels(3000 to { -30f }, 300 to { -55f }, 300 to { -65f })
        // body -29.5 -> -59.5: the -55 dB passage is still music, the -65 dB one is not.
        assertEquals(300, DjEdgeAnalysis.relativeTailHops(l, l.size))
    }

    @Test
    fun `music to the last hop has no tail, and too little audio says nothing`() {
        val l = levels(1000 to { -10f })
        assertEquals(0, DjEdgeAnalysis.relativeTailHops(l, l.size))
        val short = levels(400 to { -10f }, 100 to { -100f })
        assertNull(DjEdgeAnalysis.bodyDb(short, short.size))
        assertEquals(-1, DjEdgeAnalysis.relativeTailHops(short, short.size))
    }
}

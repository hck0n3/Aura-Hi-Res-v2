package iad1tya.echo.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1218, review 2026-12-14: a second tap while the re-rank is rebuilding the taste must not cancel it (the
 * cancelled run cached an empty co-relation and the new one found no baseline: no reorder at all).
 */
class TasteReactGateTest {

    @Test
    fun `taps during the debounce wait restart it`() {
        val gate = TasteReactGate()
        assertTrue(gate.onChange())
        assertTrue(gate.onChange())
        assertFalse(gate.isRunning)
    }

    @Test
    fun `a tap while the re-rank runs never cancels it and makes it run once more`() {
        val gate = TasteReactGate()
        assertTrue(gate.onChange())
        gate.onRunStart()
        assertFalse(gate.followUpPending)
        assertFalse("not cancelled", gate.onChange())
        assertFalse(gate.onChange())
        assertTrue(gate.followUpPending)
        assertTrue("one follow-up", gate.onRunEnd())
        assertFalse(gate.isRunning)
        // the follow-up is an ordinary debounce again
        assertTrue(gate.onChange())
    }

    @Test
    fun `a run with no tap meanwhile ends without a follow-up`() {
        val gate = TasteReactGate()
        gate.onRunStart()
        assertFalse(gate.onRunEnd())
        gate.onRunStart()
        assertFalse("a tap from an earlier run is not carried over", gate.onRunEnd())
    }
}

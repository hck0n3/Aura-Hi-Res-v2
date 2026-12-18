package iad1tya.echo.music.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** Registry row 1680: the time capsule's windows and floors. */
class TimeCapsuleTest {
    @Test
    fun `one year ago is the fifteen days around this date last year`() {
        val (from, to) = TimeCapsule.oneYearAgo(LocalDate.of(2026, 12, 18))
        assertEquals(LocalDate.of(2025, 12, 11).atStartOfDay(), from)
        assertEquals(LocalDate.of(2025, 12, 26).atStartOfDay(), to)
        // A leap day falls back to the 28th.
        assertEquals(LocalDate.of(2027, 2, 21).atStartOfDay(), TimeCapsule.oneYearAgo(LocalDate.of(2028, 2, 29)).first)
    }

    @Test
    fun `last year is the whole last calendar year`() {
        val (from, to) = TimeCapsule.lastYear(LocalDate.of(2026, 1, 3))
        assertEquals(LocalDate.of(2025, 1, 1).atStartOfDay(), from)
        assertEquals(LocalDate.of(2026, 1, 1).atStartOfDay(), to)
    }

    @Test
    fun `a shelf below its floor is hidden, above it at most twenty five`() {
        assertEquals(emptyList<Int>(), TimeCapsule.shelf((1..4).toList(), TimeCapsule.ONE_YEAR_MIN))
        assertEquals((1..5).toList(), TimeCapsule.shelf((1..5).toList(), TimeCapsule.ONE_YEAR_MIN))
        assertEquals(emptyList<Int>(), TimeCapsule.shelf((1..9).toList(), TimeCapsule.YEAR_MIN))
        assertEquals((1..25).toList(), TimeCapsule.shelf((1..40).toList(), TimeCapsule.YEAR_MIN))
    }
}

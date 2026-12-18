package iad1tya.echo.music.stats

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1687 — «Resumen semanal»: when the notice goes out and what it says. */
class WeeklySummaryTest {
    private val sunday = LocalDate.of(2026, 12, 20)

    @Test
    fun `at least ten plays, at most one notice a week`() {
        assertEquals(10, WeeklySummary.MIN_PLAYS)
        assertFalse(WeeklySummary.mayPost(9, null, sunday))
        assertTrue(WeeklySummary.mayPost(10, null, sunday))
        assertFalse("a retry the same day", WeeklySummary.mayPost(50, sunday.toEpochDay(), sunday))
        assertFalse(WeeklySummary.mayPost(50, sunday.minusDays(4).toEpochDay(), sunday))
        assertTrue(WeeklySummary.mayPost(50, sunday.minusDays(5).toEpochDay(), sunday))
        assertTrue(WeeklySummary.mayPost(50, sunday.minusDays(7).toEpochDay(), sunday))
    }

    @Test
    fun `never at night`() {
        assertTrue(WeeklySummary.isQuietHour(8))
        assertFalse(WeeklySummary.isQuietHour(9))
        assertFalse(WeeklySummary.isQuietHour(19))
        assertTrue(WeeklySummary.isQuietHour(22))
        assertTrue(WeeklySummary.isQuietHour(3))
    }

    @Test
    fun `hours from one hour on, minutes below`() {
        val min = 60_000L
        assertEquals("0 min", WeeklySummary.time(-5))
        assertEquals("45 min", WeeklySummary.time(45 * min + 59_000))
        assertEquals("59 min", WeeklySummary.time(59 * min))
        assertEquals("1 h", WeeklySummary.time(60 * min))
        assertEquals("1 h", WeeklySummary.time(89 * min))
        assertEquals("2 h", WeeklySummary.time(90 * min))
        assertEquals("12 h", WeeklySummary.time(12 * 60 * min + 10 * min))
    }

    @Test
    fun `the body names the two most listened artists, with an ellipsis when there were more`() {
        val ms = 12 * 3_600_000L
        assertEquals("12 h · Romeo Santos, Aventura…", WeeklySummary.body(ms, listOf("Romeo Santos", "Aventura", "Prince Royce")))
        assertEquals("12 h · Romeo Santos, Aventura", WeeklySummary.body(ms, listOf("Romeo Santos", " Aventura ", "Aventura", "")))
        assertEquals("12 h · Romeo Santos", WeeklySummary.body(ms, listOf("Romeo Santos")))
        assertEquals("12 h", WeeklySummary.body(ms, emptyList()))
    }
}

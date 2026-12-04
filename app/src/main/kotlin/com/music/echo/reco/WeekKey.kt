package iad1tya.echo.music.reco

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * «Descubrimiento semanal»: which week it is, in the device's local time. A week starts on Monday 00:00 (ISO), so the list
 * is new once per ISO week whatever day the daily run lands on. Pure.
 */
object WeekKey {
    /** ISO week key, e.g. `2026-W49`; the year is the ISO week-based year (2024-12-30 is `2025-W01`). */
    fun of(date: LocalDate): String =
        String.format(Locale.ROOT, "%d-W%02d", date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    /** This week's Monday at 00:00, local wall clock. */
    fun weekStart(now: LocalDateTime): LocalDateTime =
        now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay()

    /** True when the list was never built, or was built before this week's Monday 00:00. */
    fun isStale(lastUpdate: LocalDateTime?, now: LocalDateTime): Boolean =
        lastUpdate == null || lastUpdate.isBefore(weekStart(now))
}

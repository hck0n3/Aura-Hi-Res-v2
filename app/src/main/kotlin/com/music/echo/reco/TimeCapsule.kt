package iad1tya.echo.music.reco

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Row 1680 (owner 2026-12-18, «Cápsula del tiempo: «Hace un año escuchabas…» y «Tus favoritas de 2025» en Inicio»): two Inicio shelves
 * from the local listening history only (`event`; no network).
 *  - «Hace un año escuchabas»: the songs played most in the [WINDOW_DAYS] days either side of this date one year ago; hidden with
 *    fewer than [ONE_YEAR_MIN].
 *  - «Tus favoritas de <año pasado>»: the [SIZE] songs played most in the last calendar year; hidden with fewer than [YEAR_MIN].
 * Each is one bounded read (at most [FETCH] songs, so the filters still leave enough), made once a day. Pure: HomeViewModel reads.
 */
object TimeCapsule {
    /** The owner's window: ±7 days around this date one year ago. */
    const val WINDOW_DAYS = 7L

    /** The owner's floors. */
    const val ONE_YEAR_MIN = 5
    const val YEAR_MIN = 10

    /** The owner's «top 25»; the same length for both shelves. */
    const val SIZE = 25

    /** Songs read at most per shelf, before the «No me gusta» / «No recomendar» and hidden-video filters. Not measured. */
    const val FETCH = 40

    /** [start, end) in local time: from [WINDOW_DAYS] days before this date a year ago to the end of [WINDOW_DAYS] days after it. */
    fun oneYearAgo(today: LocalDate): Pair<LocalDateTime, LocalDateTime> {
        val then = today.minusYears(1)
        return then.minusDays(WINDOW_DAYS).atStartOfDay() to then.plusDays(WINDOW_DAYS + 1).atStartOfDay()
    }

    /** [start, end) in local time: the whole last calendar year. */
    fun lastYear(today: LocalDate): Pair<LocalDateTime, LocalDateTime> =
        LocalDate.of(today.year - 1, 1, 1).atStartOfDay() to LocalDate.of(today.year, 1, 1).atStartOfDay()

    /** The shelf: the first [SIZE] of [songs], or nothing with fewer than [min]. */
    fun <T> shelf(songs: List<T>, min: Int): List<T> = if (songs.size < min) emptyList() else songs.take(SIZE)
}

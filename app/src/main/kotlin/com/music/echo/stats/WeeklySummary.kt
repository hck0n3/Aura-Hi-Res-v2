package iad1tya.echo.music.stats

import java.time.LocalDate

/**
 * Row 1687 (owner 2026-12-18, «Resumen semanal»): when the weekly notice goes out and what it says («12 h · Romeo Santos, Aventura…»).
 * Pure: [WeeklySummaryWorker] reads the week the way Estadísticas does and posts.
 */
object WeeklySummary {
    /** Fewer plays than «Tu año en Aura» asks for ([WrappedBuilder.MIN_PLAYS]): no notice that week. */
    const val MIN_PLAYS = WrappedBuilder.MIN_PLAYS

    /** At most once in this many days (the weekly run, a retry or a late run never post twice in one week). */
    const val MIN_DAYS_BETWEEN = 5L

    /** The names on the notice; «…» when there were more artists. */
    const val MAX_NAMES = 2

    /** Not before 9:00 nor from 22:00 (local): not measured, the usual quiet hours. */
    const val FIRST_HOUR = 9
    const val LAST_HOUR = 22

    fun isQuietHour(hour: Int): Boolean = hour < FIRST_HOUR || hour >= LAST_HOUR

    fun mayPost(plays: Int, lastPostedDay: Long?, today: LocalDate): Boolean =
        plays >= MIN_PLAYS && (lastPostedDay == null || today.toEpochDay() - lastPostedDay >= MIN_DAYS_BETWEEN)

    /** «12 h» (whole hours, rounded) from one hour on, «45 min» below it. */
    fun time(playTimeMs: Long): String {
        val minutes = playTimeMs.coerceAtLeast(0L) / 60_000L
        return if (minutes >= 60L) "${(minutes + 30L) / 60L} h" else "$minutes min"
    }

    /** «12 h · Romeo Santos, Aventura…»: the time, then the most listened artists ([artists], most listened first). */
    fun body(playTimeMs: Long, artists: List<String>): String {
        val names = artists.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val shown = names.take(MAX_NAMES).joinToString(", ") + if (names.size > MAX_NAMES) "…" else ""
        return if (shown.isEmpty()) time(playTimeMs) else time(playTimeMs) + " · " + shown
    }
}

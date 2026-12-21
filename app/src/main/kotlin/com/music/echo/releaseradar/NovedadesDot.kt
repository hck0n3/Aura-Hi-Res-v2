package iad1tya.echo.music.releaseradar

import android.content.Context
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest

/**
 * Owner 2026-12-21 («un punto en la pestaña Novedades cuando hay estrenos sin ver», as Spotify's and YouTube Music's bell): the tab
 * carries a dot while the radar holds a release found AFTER the last visit to Novedades that the user has not seen there yet — one
 * Novedades would draw (not expired, not hidden, not «No recomendar», not already played). Opening Novedades clears it.
 *
 * Battery (rule 7): it follows the radar table only (written by a pass or by a card seen); the heavier «already played» query is
 * read once per such change, never collected (it would run on every play).
 */
object NovedadesDot {
    private const val PREFS = "app_prefs"
    private const val LAST_VISIT_KEY = "novedades_last_visit_ms"

    private var lastVisit: MutableStateFlow<Long>? = null

    private fun lastVisit(context: Context): MutableStateFlow<Long> = synchronized(this) {
        lastVisit ?: MutableStateFlow(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(LAST_VISIT_KEY, 0L),
        ).also { lastVisit = it }
    }

    /** Novedades is on screen (entry and exit, phone and TV): what the radar holds now is no longer news for the tab. */
    fun markVisited(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(LAST_VISIT_KEY, nowMs).apply()
        lastVisit(context).value = nowMs
    }

    /**
     * Pure: whether [rows] hold news for the tab — a release with an album, unseen, found after [lastVisitMs], not expired nor hidden,
     * not retired ([retiredIds]) and not disliked ([disliked]).
     */
    fun hasNews(
        rows: List<ReleaseRadarItem>,
        lastVisitMs: Long,
        retiredIds: Set<String>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        disliked: (ReleaseRadarItem) -> Boolean = { false },
    ): Boolean = rows.any { row ->
        !row.seen && row.playId.isNotBlank() &&
            !ReleaseRadarRetention.isHiddenYt(row) &&
            !ReleaseRadarRetention.isExpired(row, today) &&
            row.fetchedAt.atZone(zone).toInstant().toEpochMilli() > lastVisitMs &&
            row.id !in retiredIds &&
            !disliked(row)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun flow(context: Context, database: MusicDatabase): Flow<Boolean> = combine(
        database.releasesByDateDesc(),
        lastVisit(context),
        DislikeStoreEntryPoint.get(context).disliked.distinctUntilChanged(),
    ) { rows, visit, disliked -> Triple(rows, visit, disliked) }
        .mapLatest { (rows, visit, disliked) ->
            val today = LocalDate.now()
            // Cheap first: no unseen release found after the visit, no dot, and nothing else is read.
            if (!hasNews(rows, visit, emptySet(), today)) return@mapLatest false
            val retired = runCatching { database.retiredReleaseIds().first().toSet() }.getOrDefault(emptySet())
            val names = runCatching { dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
            hasNews(rows, visit, retired, today) { DislikeMatch.isDisliked(disliked, it, names) }
        }
        .distinctUntilChanged()
}

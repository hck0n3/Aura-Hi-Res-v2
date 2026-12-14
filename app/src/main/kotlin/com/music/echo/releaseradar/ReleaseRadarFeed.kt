package iad1tya.echo.music.releaseradar

import android.content.Context
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/** What a radar screen draws: the cumulative list and whether to say «Estás al día». */
data class RadarView(val releases: List<ReleaseRadarItem>, val caughtUp: Boolean) {
    companion object {
        val EMPTY = RadarView(emptyList(), caughtUp = false)
    }
}

/**
 * Row 968: the names (lowercased) of the artists hidden with «No recomendar» that the local artist table knows — the fallback
 * of [DislikeMatch.isDisliked] for a radar row whose artist matched no subscribed artist and so has no `artistId`. Shared by
 * Novedades, the radar notification and Inicio's «Novedades de tus artistas».
 */
internal suspend fun dislikedArtistNames(database: MusicDatabase, disliked: DislikeStore.Disliked): Set<String> =
    disliked.artists.toList().chunked(500)
        .flatMap { database.getArtistEntitiesByIds(it) }
        .mapNotNullTo(HashSet()) { artist -> artist.name.trim().lowercase().takeIf { it.isNotEmpty() } }

/**
 * The radar table as a screen shows it (Novedades and the classic radar screen), with the per-release "seen" writes.
 * Owner 2026-11-23: a release is marked seen when ITS card is shown ([markShown]), no longer every row on entry.
 * Writes are batched (one UPDATE per burst of cards entering the screen, not one per card), and only rows still
 * unseen are touched, so a card shown again writes nothing.
 */
@OptIn(FlowPreview::class)
class ReleaseRadarFeed(
    private val context: Context,
    private val database: MusicDatabase,
    private val scope: CoroutineScope,
) {
    private val shownThisVisit = MutableStateFlow<Set<String>>(emptySet())
    private val pendingSeen = MutableStateFlow<Set<String>>(emptySet())

    // Row 966 (owner 2026-12-06): a release hidden with «No recomendar» leaves at once — even a card shown this visit — and never
    // comes back while it stays hidden (a radar pass may store it again; this filter still drops it). Undone in Ajustes ▸ Ocultos.
    val view: Flow<RadarView> = combine(
        database.releasesByDateDesc(),
        database.retiredReleaseIds(),
        shownThisVisit,
        // Row 968: with the names of the hidden artists, read once per change of the hidden set (a row with no artist id).
        DislikeStoreEntryPoint.get(context).disliked.distinctUntilChanged()
            .map { it to runCatching { dislikedArtistNames(database, it) }.getOrDefault(emptySet()) },
    ) { rows, retired, shown, (disliked, dislikedNames) ->
        // Row 1215 (fifth review): an album is listed once, even if two rows play it ([ReleaseRadarRetention.onePerAlbum]).
        val visible = ReleaseRadarRetention.onePerAlbum(ReleaseRadarRetention.visible(rows, retired.toSet(), shown, LocalDate.now()))
            .filterNot { DislikeMatch.isDisliked(disliked, it, dislikedNames) }
        RadarView(visible, ReleaseRadarRetention.caughtUp(rows, visible, ReleaseRadarWorker.hadReleases(context)))
    }

    init {
        scope.launch(Dispatchers.IO) {
            pendingSeen.debounce(SEEN_WRITE_DEBOUNCE_MS).collect { if (it.isNotEmpty()) flushSeen() }
        }
    }

    /** A release's card (by its playId, the album browseId) is on screen. */
    fun markShown(playId: String) {
        if (playId.isBlank() || playId in shownThisVisit.value) return
        shownThisVisit.update { it + playId }
        pendingSeen.update { it + playId }
    }

    /** The screen left: write what is pending, and let retired releases go on the next visit. */
    fun endVisit() {
        flushSeen()
        shownThisVisit.value = emptySet()
    }

    private fun flushSeen() {
        val ids = pendingSeen.getAndUpdate { emptySet() }
        if (ids.isEmpty()) return
        context.applicationScope.launch(Dispatchers.IO) {
            try {
                database.markReleasesSeen(ids.toList())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Release radar: marking releases seen failed")
            }
        }
    }

    private companion object {
        const val SEEN_WRITE_DEBOUNCE_MS = 500L
    }
}

package iad1tya.echo.music.releaseradar

import android.content.Context
import android.net.ConnectivityManager
import com.music.innertube.YouTube
import dagger.hilt.android.EntryPointAccessors
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.reco.WeeklyDiscoveryPlan
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.privacySafeSummary
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Registry 998 (owner 2026-12-06): «Radar de novedades», ONE fixed-id, read-only list made from the radar table
 * ([RadarPlaylistPlan] decides). It lives in Novedades only: never bookmarked, so it is in neither the Library nor Inicio.
 * Novedades' own cumulative feed (rows 674/675) is only read.
 *
 * Cost (rule 7): checked after every radar pass (once it has wholly ended) and on each entry of Novedades — a row read and a
 * preference read — and built once per Friday week, after a pass of that week. A release's songs are read from the database when
 * its album is stored, else asked of YouTube once and kept by album ([PICKS_KEY]); an album that gave no playable song is asked
 * again after [EMPTY_TTL_MS], one YouTube does not serve after [UNSERVED_TTL_MS]. With «Ahorro de datos» on it waits for Wi-Fi
 * (row 994). Only counts are logged (AGENTS rule 4).
 */
object RadarPlaylist {
    private const val TAG = "RadarPlaylist"

    /** FIXED id of the single list — always looked up by id, never by name. */
    const val PLAYLIST_ID = "AURA_RADAR"

    /** The remembered weeks ([WeeklyDiscoveryPlan.pushHistory]'s format, [RadarPlaylistPlan.historyBatch]). In `app_prefs`. */
    private const val HISTORY_KEY = "release_radar_list_history"

    /**
     * Album id → what YouTube answered for it, in `app_prefs`: `S:<song ids in album order>` (kept while the album is in the
     * radar), `E:<epoch ms>` (no playable song), `X:<epoch ms>` (not served).
     */
    private const val PICKS_KEY = "release_radar_list_picks"

    /** Songs greyed out on release day get another chance after this. */
    private const val EMPTY_TTL_MS = 2L * 24 * 60 * 60 * 1000

    /** An album YouTube does not serve (an answer that was not a network error) is not asked again before this. */
    private const val UNSERVED_TTL_MS = 24L * 60 * 60 * 1000

    /** The radar pass ([ReleaseRadarWorker.LAST_RUN_KEY]) after which a run ended without a new list: not tried again until the next. */
    private const val TRIED_PASS_KEY = "release_radar_list_tried_pass"

    /**
     * When this list was last BUILT (epoch ms), in `app_prefs`. The list's own lastUpdateTime moves with every edit the owner makes
     * since it became editable (2026-12-08): read as «built this week», an edit on Friday before the build would skip the week.
     */
    private const val BUILT_AT_KEY = "release_radar_list_built_at"

    /** The default name this list was last given: a name that differs from it is the owner's rename, which the build keeps. */
    private const val DEFAULT_NAME_KEY = "release_radar_list_default_name"

    /** Network errors in a row that end the run without touching the list: the next pass or entry tries again. */
    private const val MAX_FAILURES_IN_A_ROW = 3

    private val LOCK = Mutex()

    private class NoNetwork : Exception()

    /** For a caller that must not wait (Novedades' entry and its pull: the spinner is the radar's, not this list's). */
    fun launchIfDue(context: Context) {
        context.applicationScope.launch { refreshIfDue(context.applicationContext) }
    }

    suspend fun refreshIfDue(context: Context) {
        try {
            LOCK.withLock { withContext(Dispatchers.IO) { build(context.applicationContext) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: the last list stays, and the next pass tries again.
            Timber.tag(TAG).w("RADAR_LIST failed: %s", privacySafeSummary(e))
        }
    }

    private suspend fun build(context: Context) {
        // Guest mode: as the radar pass (ReleaseRadarWorker.runLocked), never run for the guest.
        if (iad1tya.echo.music.utils.GuestProfile.active) return
        val database = EntryPointAccessors
            .fromApplication(context, ReleaseRadarWorker.ReleaseRadarEntryPoint::class.java)
            .database()
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val now = LocalDateTime.now()
        val lastPassMs = prefs.getLong(ReleaseRadarWorker.LAST_RUN_KEY, 0L)
        val lastPass = if (lastPassMs > 0L) LocalDateTime.ofInstant(Instant.ofEpochMilli(lastPassMs), ZoneId.systemDefault()) else null
        // A pass still writing the table (Apple's step comes after LAST_RUN_KEY): it checks again once it has wholly ended.
        if (ReleaseRadarWorker.passRunning()) return
        val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
        // Installs from before BUILT_AT_KEY: the list's own time, as before, until the first build writes it.
        val builtAtMs = prefs.getLong(BUILT_AT_KEY, 0L)
        val builtAt = if (builtAtMs > 0L) LocalDateTime.ofInstant(Instant.ofEpochMilli(builtAtMs), ZoneId.systemDefault()) else existing?.lastUpdateTime
        if (!RadarPlaylistPlan.isDue(if (existing == null) null else builtAt, lastPass, now)) return
        if (prefs.getLong(TRIED_PASS_KEY, 0L) == lastPassMs) return
        // Row 994: with «Ahorro de datos» on, the album lookups wait for an unmetered network.
        if (context.dataStore.data.first()[DataSaverEnabledKey] == true && metered(context)) return

        val disliked = runCatching { DislikeStoreEntryPoint.get(context).snapshot() }.getOrDefault(DislikeStore.Disliked())
        val dislikedNames = runCatching { dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
        val history = prefs.getString(HISTORY_KEY, null)
        val used = WeeklyDiscoveryPlan.historyIds(history)
        val rows = database.releasesByDateDesc().first()
        val releases = RadarPlaylistPlan.releases(rows, used, { DislikeMatch.isDisliked(disliked, it, dislikedNames) }, now.toLocalDate())

        val picks = HashMap<String, String>()
        prefs.getStringSet(PICKS_KEY, null).orEmpty().forEach { entry ->
            val tab = entry.indexOf('\t')
            if (tab > 0) picks[entry.substring(0, tab)] = entry.substring(tab + 1)
        }
        var requests = 0
        var failuresInARow = 0
        var networkFailed = false
        suspend fun songsOf(ids: List<String>): List<Song> = ids.mapNotNull { database.getSongById(it) }
        // Owner 2026-12-23: a remembered week's release tops the list up only with the songs already at hand (no request, rule 7).
        suspend fun storedTracks(release: ReleaseRadarItem): List<Song> {
            picks[release.playId]?.takeIf { it.startsWith("S:") }?.substring(2)
                ?.let { value -> songsOf(value.split(',').filter { it.isNotBlank() }) }?.takeIf { it.isNotEmpty() }?.let { return it }
            return database.albumWithSongs(release.playId).first()?.songs.orEmpty()
        }
        suspend fun tracks(release: ReleaseRadarItem): List<Song> {
            val nowMs = System.currentTimeMillis()
            val cached = picks[release.playId]
            if (cached != null && cached.length >= 2) {
                val value = cached.substring(2)
                when {
                    cached.startsWith("S:") -> songsOf(value.split(',').filter { it.isNotBlank() }).takeIf { it.isNotEmpty() }?.let { return it }
                    cached.startsWith("E:") -> if (RadarPlaylistPlan.fresh(value.toLongOrNull() ?: 0L, nowMs, EMPTY_TTL_MS)) return emptyList()
                    cached.startsWith("X:") -> if (RadarPlaylistPlan.fresh(value.toLongOrNull() ?: 0L, nowMs, UNSERVED_TTL_MS)) return emptyList()
                }
            }
            // An album the user opened (or saved) is already stored with its songs: no request.
            database.albumWithSongs(release.playId).first()?.songs?.takeIf { it.isNotEmpty() }?.let { return it }
            requests++
            val result = YouTube.album(release.playId)
            val page = result.getOrNull()
            if (page == null) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                if (isNetworkError(error)) {
                    networkFailed = true
                    if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) throw NoNetwork()
                } else {
                    failuresInARow = 0
                    picks[release.playId] = "X:$nowMs"
                }
                return emptyList()
            }
            failuresInARow = 0
            val metas = page.songs.filterNot { it.unavailable }.map { it.toMediaMetadata() }
            if (metas.isEmpty()) {
                picks[release.playId] = "E:$nowMs"
                return emptyList()
            }
            // The rows the list may point to (insert-IGNORE: a song already stored keeps its row).
            database.withTransaction { metas.forEach { insert(it) } }
            picks[release.playId] = "S:" + metas.joinToString(",") { it.id }
            return songsOf(metas.map { it.id })
        }

        val songKey: (Song) -> String = { NoRepeatKey.of(it.song.title, it.artists.firstOrNull()?.name) }
        // Owner 2026-12-23: each release's songs as the walk read them, for the top-up ([RadarPlaylistPlan.topUp]).
        val read = LinkedHashMap<String, List<Song>>()
        val chosen = try {
            RadarPlaylistPlan.fill(
                releases = releases,
                used = used,
                tracks = { release -> RadarPlaylistPlan.ordered(release.title, tracks(release)) { it.song.title }.also { read[release.playId] = it } },
                songId = { it.id },
                songKey = songKey,
                isDisliked = { DislikeMatch.isDisliked(disliked, it) },
            ).let { week ->
                if (week.isEmpty() || week.size >= RadarPlaylistPlan.TARGET) return@let week
                val pool = week.map { (release, _) -> release to read[release.playId].orEmpty() } +
                    RadarPlaylistPlan.earlier(rows, used, { DislikeMatch.isDisliked(disliked, it, dislikedNames) }, now.toLocalDate())
                        .map { release -> release to RadarPlaylistPlan.ordered(release.title, storedTracks(release)) { it.song.title } }
                RadarPlaylistPlan.topUp(week, pool, used, { it.id }, songKey, { DislikeMatch.isDisliked(disliked, it) })
            }
        } catch (e: NoNetwork) {
            Timber.tag(TAG).i("RADAR_LIST no_network releases=%d requests=%d", releases.size, requests)
            null
        } finally {
            savePicks(prefs, picks, rows)
        }
        if (chosen == null) return
        if (chosen.isEmpty()) {
            // No release it has not had yet: last week's list stays. Checked again after the next pass — or at the next entry when a
            // lookup failed for the network (that is not «nothing new»).
            if (!networkFailed) prefs.edit().putLong(TRIED_PASS_KEY, lastPassMs).apply()
            Timber.tag(TAG).i("RADAR_LIST kept_last releases=%d requests=%d network_failed=%b", releases.size, requests, networkFailed)
            return
        }

        // The history first, written to disk before the list is replaced: a crash in between can only lose this week's songs for
        // later weeks, never bring them back.
        val batch = RadarPlaylistPlan.historyBatch(chosen, { it.id }, songKey)
        prefs.edit().putString(HISTORY_KEY, WeeklyDiscoveryPlan.pushHistory(history, batch, RadarPlaylistPlan.HISTORY_WEEKS)).commit()
        val name = context.getString(R.string.radar_playlist_title)
        val lastDefault = prefs.getString(DEFAULT_NAME_KEY, null)
        val renamed = existing != null && lastDefault != null && existing.name != lastDefault
        database.withTransaction {
            if (existing == null) {
                insert(PlaylistEntity(id = PLAYLIST_ID, name = name, lastUpdateTime = now, isEditable = false))
            } else {
                update(existing.copy(name = if (renamed) existing.name else name, lastUpdateTime = now))
            }
            clearPlaylist(PLAYLIST_ID)
            chosen.forEachIndexed { index, (_, song) ->
                insert(PlaylistSongMap(playlistId = PLAYLIST_ID, songId = song.id, position = index))
            }
        }
        prefs.edit()
            .putLong(BUILT_AT_KEY, now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            .putString(DEFAULT_NAME_KEY, name)
            .apply()
        Timber.tag(TAG).i("RADAR_LIST refreshed songs=%d releases=%d requests=%d", chosen.size, releases.size, requests)
    }

    /** Only the albums the radar still holds are kept: the store never grows past the table. */
    private fun savePicks(prefs: android.content.SharedPreferences, picks: Map<String, String>, rows: List<ReleaseRadarItem>) {
        val held = rows.mapTo(HashSet()) { it.playId }
        prefs.edit().putStringSet(PICKS_KEY, picks.filterKeys { it in held }.map { (k, v) -> "$k\t$v" }.toSet()).apply()
    }

    /** A failure on the way (no route, timeout, connection reset), not an answer: ktor's timeouts are IOExceptions too. */
    private fun isNetworkError(e: Throwable?): Boolean = generateSequence(e) { it.cause }.take(8).any { it is java.io.IOException }

    internal fun metered(context: Context): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(true)
}

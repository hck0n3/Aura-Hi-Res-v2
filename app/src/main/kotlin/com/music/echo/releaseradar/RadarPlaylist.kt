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
 * Registry ROWNE5 (owner 2026-12-06): «Radar de novedades», ONE fixed-id, read-only list made from the radar table
 * ([RadarPlaylistPlan] decides). It lives in Novedades only: never bookmarked, so it is in neither the Library nor Inicio.
 * Novedades' own cumulative feed (rows 674/675) is only read.
 *
 * Cost (rule 7): checked after every radar pass and on each entry of Novedades — a row read and a preference read — and built
 * once per Friday week, after a pass of that week. Each release costs one album lookup, ever: the song picked from it is kept
 * by album ([PICKS_KEY]). With «Ahorro de datos» on it waits for Wi-Fi (row 994). Only counts are logged (AGENTS rule 4).
 */
object RadarPlaylist {
    private const val TAG = "RadarPlaylist"

    /** FIXED id of the single list — always looked up by id, never by name. */
    const val PLAYLIST_ID = "AURA_RADAR"

    /** The remembered weeks ([WeeklyDiscoveryPlan.pushHistory]'s format): album ids and song ids. In `app_prefs`. */
    private const val HISTORY_KEY = "release_radar_list_history"

    /** Album id → the song picked from it ("" = the album gave none), so a release is looked up once. In `app_prefs`. */
    private const val PICKS_KEY = "release_radar_list_picks"

    /** The radar pass ([ReleaseRadarWorker.LAST_RUN_KEY]) after which a run ended without a new list: not tried again until the next. */
    private const val TRIED_PASS_KEY = "release_radar_list_tried_pass"

    /** Lookups failing in a row that end the run without touching the list (no network): the next pass tries again. */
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
        val database = EntryPointAccessors
            .fromApplication(context, ReleaseRadarWorker.ReleaseRadarEntryPoint::class.java)
            .database()
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val now = LocalDateTime.now()
        val lastPassMs = prefs.getLong(ReleaseRadarWorker.LAST_RUN_KEY, 0L)
        val lastPass = if (lastPassMs > 0L) LocalDateTime.ofInstant(Instant.ofEpochMilli(lastPassMs), ZoneId.systemDefault()) else null
        val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
        if (!RadarPlaylistPlan.isDue(existing?.lastUpdateTime, lastPass, now)) return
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
        suspend fun pick(release: ReleaseRadarItem): Song? {
            picks[release.playId]?.let { cached ->
                if (cached.isEmpty()) return null
                database.getSongById(cached)?.let { return it }
            }
            requests++
            val page = YouTube.album(release.playId).getOrNull()
            if (page == null) {
                if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) throw NoNetwork()
                return null
            }
            failuresInARow = 0
            val meta = RadarPlaylistPlan.pickTrack(release.title, page.songs.filterNot { it.unavailable }) { it.title }?.toMediaMetadata()
            picks[release.playId] = meta?.id.orEmpty()
            if (meta == null) return null
            // The row the list will point to (insert-IGNORE: a song already stored keeps its row).
            database.withTransaction { insert(meta) }
            return database.getSongById(meta.id)
        }

        val chosen = try {
            RadarPlaylistPlan.fill(
                releases = releases,
                used = used,
                pick = { pick(it) },
                songId = { it.id },
                songKey = { NoRepeatKey.of(it.song.title, it.artists.firstOrNull()?.name) },
                isDisliked = { DislikeMatch.isDisliked(disliked, it) },
            )
        } catch (e: NoNetwork) {
            Timber.tag(TAG).i("RADAR_LIST no_network releases=%d requests=%d", releases.size, requests)
            null
        } finally {
            savePicks(prefs, picks, rows)
        }
        if (chosen == null) return
        if (chosen.isEmpty()) {
            // No release it has not had yet: last week's list stays (it is checked again after the next pass).
            prefs.edit().putLong(TRIED_PASS_KEY, lastPassMs).apply()
            Timber.tag(TAG).i("RADAR_LIST kept_last releases=%d requests=%d", releases.size, requests)
            return
        }

        val name = context.getString(R.string.radar_playlist_title)
        database.withTransaction {
            if (existing == null) {
                insert(PlaylistEntity(id = PLAYLIST_ID, name = name, lastUpdateTime = now, isEditable = false))
            } else {
                update(existing.copy(name = name, lastUpdateTime = now))
            }
            clearPlaylist(PLAYLIST_ID)
            chosen.forEachIndexed { index, (_, song) ->
                insert(PlaylistSongMap(playlistId = PLAYLIST_ID, songId = song.id, position = index))
            }
        }
        val batch = chosen.map { (release, _) -> release.playId } + chosen.map { (_, song) -> song.id }
        prefs.edit().putString(HISTORY_KEY, WeeklyDiscoveryPlan.pushHistory(history, batch, RadarPlaylistPlan.HISTORY_WEEKS)).apply()
        Timber.tag(TAG).i("RADAR_LIST refreshed songs=%d releases=%d requests=%d", chosen.size, releases.size, requests)
    }

    /** Only the albums the radar still holds are kept: the store never grows past the table. */
    private fun savePicks(prefs: android.content.SharedPreferences, picks: Map<String, String>, rows: List<ReleaseRadarItem>) {
        val held = rows.mapTo(HashSet()) { it.playId }
        prefs.edit().putStringSet(PICKS_KEY, picks.filterKeys { it in held }.map { (k, v) -> "$k\t$v" }.toSet()).apply()
    }

    private fun metered(context: Context): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(true)
}

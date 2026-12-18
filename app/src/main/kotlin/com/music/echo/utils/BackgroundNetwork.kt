package iad1tya.echo.music.utils

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.ListenBrainzTokenKey
import iad1tya.echo.music.constants.UseListenBrainzTasteKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber

/**
 * Row 994 (owner 2026-12-06: «…si no los usuarios que utilizan datos se quedarán sin su plan o recarga rápido»): the periodic
 * background refreshes (Release Radar, «Recomendado para ti», «Descubrimiento semanal», the ListenBrainz taste, the YouTube Music
 * and Spotify syncs) only needed «a network». With «Ahorro de datos» on they wait for an unmetered one (Wi-Fi); with it off,
 * nothing changes. So do the cold-start kicks that stand in for a missed daily run; the manual «refresh now» runs keep any
 * network: the user asked for them.
 */
object BackgroundNetwork {
    /** The switch as [follow] last read it; null until then (the first moments of a cold start). */
    @Volatile
    private var dataSaver: Boolean? = null

    /** What one periodic schedule call asks for, from ONE read of the switch (constraint and policy always agree). */
    class Periodic(val networkType: NetworkType, val policy: ExistingPeriodicWorkPolicy)

    /**
     * Before [follow] has read the switch, a start-up call must not overwrite what the last session scheduled (it may be Wi-Fi
     * only) with «any network»: KEEP. [follow] re-asserts every job with UPDATE as soon as it knows, as every start did before.
     */
    fun periodic(): Periodic {
        val on = dataSaver
        return Periodic(
            networkTypeFor(on == true),
            if (on == null) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE,
        )
    }

    /** For a caller that has just read the switch itself (the cold-start kicks run before [follow] may have). */
    fun networkTypeFor(dataSaverOn: Boolean): NetworkType = if (dataSaverOn) NetworkType.UNMETERED else NetworkType.CONNECTED

    /**
     * Mirrors the switch and (re)schedules the periodic jobs with it, and moves a cold-start kick still waiting to the new network
     * rule: once at start, then only when the switch changes (event-driven, no polling). A DataStore failure is retried a few times,
     * as the PrefsBridge collector does (`App.kt`, C3). Never returns while it follows; call it from the main process, on IO.
     */
    suspend fun follow(context: Context) {
        val app = context.applicationContext
        var attempt = 0
        while (true) {
            val failure = runCatching {
                app.dataStore.data
                    .map { it[DataSaverEnabledKey] ?: false }
                    .distinctUntilChanged()
                    .collect { on -> apply(app, on) }
            }.exceptionOrNull() ?: break
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            attempt++
            Timber.w("BACKGROUND_NETWORK follow failed (attempt %d/%d): %s", attempt, 5, privacySafeSummary(failure))
            if (attempt >= 5) break
            kotlinx.coroutines.delay(5_000L)
        }
    }

    private suspend fun apply(app: Context, on: Boolean) {
        dataSaver = on
        schedule("release radar") { iad1tya.echo.music.releaseradar.ReleaseRadarWorker.schedule(app) }
        schedule("release alerts") { iad1tya.echo.music.releaseradar.ReleaseAlertWorker.schedule(app) }
        schedule("recommended") { iad1tya.echo.music.reco.AutoRecoPlaylistWorker.schedule(app) }
        schedule("weekly discovery") { iad1tya.echo.music.reco.WeeklyDiscoveryWorker.schedule(app) }
        schedule("sound analysis") { iad1tya.echo.music.sound.SoundAnalysisWorker.schedule(app) } // Row 1691
        schedule("listenbrainz") {
            val prefs: Preferences = app.dataStore.data.first()
            if (prefs[UseListenBrainzTasteKey] == true && !prefs[ListenBrainzTokenKey].isNullOrBlank()) {
                iad1tya.echo.music.reco.ListenBrainzTasteWorker.schedule(app)
            }
        }
        schedule("ytm sync") { YtmAutoSyncWorker.scheduleFromPrefs(app) }
        schedule("spotify sync") { iad1tya.echo.music.spotifyimport.SpotifyAutoSyncWorker.scheduleFromPrefs(app) }
        // A kick queued under the other rule and still waiting: replaced by the same kick under this one (a run already going is left).
        val type = networkTypeFor(on)
        schedule("recommended catch-up") {
            if (waiting(app, iad1tya.echo.music.reco.AutoRecoPlaylistWorker.CATCH_UP_TAG)) {
                iad1tya.echo.music.reco.AutoRecoPlaylistWorker.catchUp(app, type, ExistingWorkPolicy.REPLACE)
            }
        }
        schedule("weekly catch-up") {
            if (waiting(app, iad1tya.echo.music.reco.WeeklyDiscoveryWorker.CATCH_UP_TAG)) {
                iad1tya.echo.music.reco.WeeklyDiscoveryWorker.catchUp(app, type, ExistingWorkPolicy.REPLACE)
            }
        }
    }

    private fun waiting(app: Context, tag: String): Boolean =
        WorkManager.getInstance(app).getWorkInfosByTag(tag).get().any { it.state == WorkInfo.State.ENQUEUED }

    private suspend fun schedule(job: String, block: suspend () -> Unit) {
        runCatching { block() }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Timber.w("Background work (%s) not rescheduled: %s", job, it.javaClass.simpleName)
        }
    }
}

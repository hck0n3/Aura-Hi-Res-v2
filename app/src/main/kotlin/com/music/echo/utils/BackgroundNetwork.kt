package iad1tya.echo.music.utils

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.ListenBrainzTokenKey
import iad1tya.echo.music.constants.UseListenBrainzTasteKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber

/**
 * Row ROWND4B (owner 2026-12-06: «…si no los usuarios que utilizan datos se quedarán sin su plan o recarga rápido»): the periodic
 * background refreshes (Release Radar, «Recomendado para ti», «Descubrimiento semanal», the ListenBrainz taste, the YouTube Music
 * and Spotify syncs) only needed «a network». With «Ahorro de datos» on they wait for an unmetered one (Wi-Fi); with it off,
 * nothing changes. So do the cold-start kicks that stand in for a missed daily run; the manual «refresh now» runs keep any
 * network: the user asked for them.
 */
object BackgroundNetwork {
    /** The switch as [follow] last read it; null until then (the first moments of a cold start). */
    @Volatile
    private var dataSaver: Boolean? = null

    fun networkType(): NetworkType = networkTypeFor(dataSaver == true)

    /** For a caller that has just read the switch itself (the cold-start kicks run before [follow] may have). */
    fun networkTypeFor(dataSaverOn: Boolean): NetworkType = if (dataSaverOn) NetworkType.UNMETERED else NetworkType.CONNECTED

    /**
     * Before [follow] has read the switch, a start-up call must not overwrite what the last session scheduled (it may be Wi-Fi
     * only) with «any network»: KEEP. [follow] re-asserts every job with UPDATE as soon as it knows, as every start did before.
     */
    fun policy(): ExistingPeriodicWorkPolicy =
        if (dataSaver == null) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE

    /**
     * Mirrors the switch and (re)schedules the periodic jobs with it: once at start, then only when the switch changes
     * (event-driven, no polling). Never returns; call it from the main process's application scope, on IO.
     */
    suspend fun follow(context: Context) {
        val app = context.applicationContext
        app.dataStore.data
            .map { it[DataSaverEnabledKey] ?: false }
            .distinctUntilChanged()
            .collect { on ->
                dataSaver = on
                schedule("release radar") { iad1tya.echo.music.releaseradar.ReleaseRadarWorker.schedule(app) }
                schedule("recommended") { iad1tya.echo.music.reco.AutoRecoPlaylistWorker.schedule(app) }
                schedule("weekly discovery") { iad1tya.echo.music.reco.WeeklyDiscoveryWorker.schedule(app) }
                schedule("listenbrainz") {
                    val prefs: Preferences = app.dataStore.data.first()
                    if (prefs[UseListenBrainzTasteKey] == true && !prefs[ListenBrainzTokenKey].isNullOrBlank()) {
                        iad1tya.echo.music.reco.ListenBrainzTasteWorker.schedule(app)
                    }
                }
                schedule("ytm sync") { YtmAutoSyncWorker.scheduleFromPrefs(app) }
                schedule("spotify sync") { iad1tya.echo.music.spotifyimport.SpotifyAutoSyncWorker.scheduleFromPrefs(app) }
            }
    }

    private suspend fun schedule(job: String, block: suspend () -> Unit) {
        runCatching { block() }.onFailure {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Timber.w("Background work (%s) not rescheduled: %s", job, it.javaClass.simpleName)
        }
    }
}

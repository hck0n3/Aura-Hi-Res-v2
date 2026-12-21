package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.releaseradar.RadarView
import iad1tya.echo.music.releaseradar.ReleaseRadarFeed
import iad1tya.echo.music.releaseradar.ReleaseRadarWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ReleaseRadarViewModel
@Inject
constructor(
    private val database: MusicDatabase,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    // Read the already-pruned radar table directly (newest first). ReleaseRadarWorker's weekly
    // wipe/prune already enforces "this week only", so filtering again here by fetchedAt >=
    // currentWindowStart() was redundant AND emptied the screen whenever the last successful fetch
    // landed outside the current Friday window (once-per-install seed, or a Doze-deferred worker) —
    // i.e. the "Release Radar always empty" bug for a user who does follow artists.
    // Owner 2026-11-23 (rows 674/675): the same cumulative list as the Novedades tab (this screen is where the radar
    // notification lands), and a release is marked seen when its row is shown, not every row on opening.
    private val radarFeed = ReleaseRadarFeed(context, database, viewModelScope)
    // Row 970 (#8) on this screen too: null until the database's first answer, so «Aún no hay novedades» does not flash on entry.
    private val radarView: StateFlow<RadarView?> =
        radarFeed.view.stateIn(viewModelScope, SharingStarted.Lazily, null)
    val releases: StateFlow<List<ReleaseRadarItem>> =
        radarView.map { it?.releases.orEmpty() }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val caughtUp: StateFlow<Boolean> =
        radarView.map { it?.caughtUp == true }.stateIn(viewModelScope, SharingStarted.Lazily, false)
    val loaded: StateFlow<Boolean> =
        radarView.map { it != null }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    private val _refreshing = MutableStateFlow(false)

    /** A radar pass started here is running: an empty list is not «no releases» yet. */
    val refreshing: StateFlow<Boolean> = _refreshing

    fun markReleaseShown(playId: String) = radarFeed.markShown(playId)

    fun endRadarVisit() = radarFeed.endVisit()

    private var pass: Job? = null

    /**
     * Row 968 (data audit 2026-12-06): the radar pass in the foreground, as on Novedades — the WorkManager run this screen
     * enqueued was cancelled before finishing (owner 2026-12-01, 6 of 6 in the shared log). It runs in the app's scope (leaving
     * does not stop it) under the pass lock (never two at once), and never notifies: this is the screen the notification opens.
     * [automatic]: only if the radar is still stale once the lock is taken.
     */
    fun refresh(automatic: Boolean = false) {
        if (pass?.isActive == true) return
        _refreshing.value = true
        pass = viewModelScope.launch { ReleaseRadarWorker.runInForeground(context, automatic) }
        val started = pass
        viewModelScope.launch {
            try {
                started?.join()
                // Room re-reads the rows the pass wrote a moment after it returns: wait for that answer (a pass that wrote nothing
                // gives none, so at most a second), or the first fill shows «Aún no hay novedades» between the spinner and the list.
                withTimeoutOrNull(RADAR_SETTLE_MS) { radarView.drop(1).first() }
            } finally {
                // A pass started meanwhile (a tap within that second) keeps its own spinner.
                if (pass === started) _refreshing.value = false
            }
        }
    }

    private companion object {
        const val RADAR_SETTLE_MS = 1_000L
    }

    init {
        // Row 32: staleness-gated refresh on entry (6 h gate on LAST_RUN_KEY → battery/thermal safe). Heals a stale list when
        // MIUI reaps the weekly Friday worker; the weekly drop is left untouched. `releases` is a Room Flow, so newly fetched
        // rows appear live — no leave/re-enter needed.
        if (ReleaseRadarWorker.isStale(context)) refresh(automatic = true)
    }
}

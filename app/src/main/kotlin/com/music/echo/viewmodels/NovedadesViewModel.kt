package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ChartsPage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.MyTopFilter
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.playlistimport.MusicRequestRanking
import iad1tya.echo.music.reco.AffinityEngine
import iad1tya.echo.music.reco.TasteProfile
import iad1tya.echo.music.releaseradar.AppleReleases
import iad1tya.echo.music.releaseradar.OwnPages
import iad1tya.echo.music.releaseradar.RadarPlaylist
import iad1tya.echo.music.releaseradar.RadarView
import iad1tya.echo.music.releaseradar.ReleaseRadarFeed
import iad1tya.echo.music.releaseradar.ReleaseRadarRetention
import iad1tya.echo.music.releaseradar.ReleaseRadarWorker
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.utils.filterSongsToTasteArtists
import iad1tya.echo.music.utils.filterToSubscribedArtists
import iad1tya.echo.music.utils.filterToTasteArtists
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.SubscribedArtistKeys
import iad1tya.echo.music.utils.tasteArtistKeys
import java.time.LocalDate
import java.time.ZoneOffset
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import timber.log.Timber
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NovedadesViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val dislikeStore: DislikeStore,
) : ViewModel() {

    // Owner (2026-10-13): Novedades showed artists he does not follow. The radar table is now seeded by
    // ReleaseRadarWorker from FOLLOWED artists only (and wiped once on this update), so the rows are read as is.
    // Owner (2026-11-23, row 674): the radar is cumulative — a release stays until it was seen here AND played, for
    // at most 60 days (ReleaseRadarFeed / ReleaseRadarRetention).
    private val radarFeed = ReleaseRadarFeed(context, database, viewModelScope)
    // Row 970: null until the database's first answer, so the screens can tell "not read yet" from "empty" ([loaded]).
    private val radarView: StateFlow<RadarView?> =
        radarFeed.view.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val radarReleases: StateFlow<List<ReleaseRadarItem>> =
        radarView.map { it?.releases.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Nothing left to show although the radar has had releases: «Estás al día». */
    val radarCaughtUp: StateFlow<Boolean> =
        radarView.map { it?.caughtUp == true }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Registry 998: «Radar de novedades» (null until it is first built) and its songs, for the card at the top. */
    val radarPlaylist: StateFlow<Playlist?> =
        database.playlist(RadarPlaylist.PLAYLIST_ID).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val radarPlaylistSongs: StateFlow<List<Song>> =
        // Owner 2026-12-15: a song known to be unavailable is not shown (a download still plays, so it stays).
        combine(database.playlistSongs(RadarPlaylist.PLAYLIST_ID), iad1tya.echo.music.utils.UnavailableSongs.ids) { rows, hidden ->
            iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(rows.map { it.song }, hidden)
        }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** A release's card is on screen (by its playId): this, not opening the tab, marks it seen. */
    fun markReleaseShown(playId: String) = radarFeed.markShown(playId)

    /** Novedades left the screen: a release seen and played meanwhile goes on the next visit, not under the finger. */
    fun endRadarVisit() = radarFeed.endVisit()

    // The day «Próximamente» was last filtered for: today's date was read only when the tables changed, so on a screen left open
    // past midnight a card whose day came stayed until something else was written. The screens report each new day ([onDayChanged]).
    private val dayTick = MutableStateFlow(LocalDate.now().toEpochDay())

    /** The screen's date turned (midnight on an open Novedades, or it came back on another day): «Próximamente» is filtered again. */
    fun onDayChanged(day: LocalDate) {
        dayTick.value = day.toEpochDay()
    }

    // Owner 2026-12-03: Apple Music's announced releases too; an Apple card another source already shows is not drawn twice.
    private val upcomingOrNull: StateFlow<List<UpcomingReleaseEntity>?> =
        combine(database.upcomingReleases(), database.releasesByDateDesc(), dayTick) { upcoming, radar, _ ->
            // Row 1215 (fifth review): by key and by the title without a guest credit («Instagram (feat. X)» is Spotify's «Instagram»).
            AppleReleases.visibleUpcoming(upcoming, LocalDate.now(), AppleReleases.releasedDays(radar))
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val upcoming: StateFlow<List<UpcomingReleaseEntity>> =
        upcomingOrNull.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Row 970 (screen audit #8): the radar and «Próximamente» have both been read from the database once. Before that the lists
     * are only the starting values above, which looked like an empty radar: «Aún no hay novedades» flashed on a cold entry.
     */
    val loaded: StateFlow<Boolean> =
        combine(radarView, upcomingOrNull) { radar, upcoming -> radar != null && upcoming != null }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    // Row 571 marked EVERY row seen on entry. Owner 2026-11-23 (row 675): `seen` now decides when a release leaves
    // the cumulative radar, so a release is marked seen only when its own card is shown (markReleaseShown).

    /** The first [onScreenEntered] of this view model happened (the «Próximamente» scan runs once per view model, as before). */
    private var entered = false

    /**
     * Every entry of the tab, phone and TV (row 968, data audit 2026-12-06). Switching tabs keeps this view model alive, so the
     * 6 h check that ran in `init` ran once per process: a radar opened at 9:00 never refreshed again that day. The screens call
     * this on each entry PAST their offline return (no pass while offline). Owner 2026-12-01: the WorkManager run was cancelled
     * before finishing (6 of 6 in the shared log), so a stale radar refreshes in the foreground, like a pull.
     */
    fun onScreenEntered() {
        val first = !entered
        entered = true
        if (ReleaseRadarWorker.isStale(context)) refreshRadar(automatic = true) else if (first) refresh()
        // Row 2355: between two passes, only the subscriptions not read yet (followed since, here or on another device).
        if (!refreshRunsRadar) viewModelScope.launch { OwnPages.readNew(context) }
        // Row 1215: a «No disponible aún» card whose album its artist's page already lists leaves now, not at the next 6 h pass
        // (a radar refresh under way asks once its pass ended).
        if (!refreshRunsRadar) viewModelScope.launch { ReleaseRadarWorker.checkDueUpcoming(context) }
        // Registry 998: a «Radar de novedades» the last pass could not build (Wi-Fi only with «Ahorro de datos») is built now.
        RadarPlaylist.launchIfDue(context)
    }

    /**
     * Pull-to-refresh, done BY THE USER: the feeds as before AND the radar itself (the classic radar screen had a refresh button that ran the radar
     * worker; this tab only reloaded the YouTube feeds, so the followed-artists radar could not be refreshed by hand). The pass runs in
     * the foreground (owner 2026-12-01), [_isRefreshing] keeps repeated pulls from stacking, and the entry refresh stays behind its 6 h gate.
     */
    fun refreshByUser() = refreshRadar(automatic = false)

    // Row 970 (screen audit #9): a pull made while the entry refresh ran was dropped (`if (_isRefreshing.value) return`): the
    // spinner stopped and, when that refresh was only the «Próximamente» scan, the radar was never asked. A running radar pass now
    // answers the pull (its spinner stays on); a running scan gives way to the full refresh, which scans again.
    private var refreshJob: Job? = null
    private var refreshRunsRadar = false
    private var refreshToken = 0

    private fun refreshRadar(automatic: Boolean) {
        if (_isRefreshing.value && refreshRunsRadar) return
        launchRefresh(runsRadar = true) {
            // Row 968: the pass itself runs in the app's scope; leaving the screen only stops this wait.
            ReleaseRadarWorker.runInForeground(context, automatic)
            withContext(Dispatchers.IO) { loadFeeds() }
            // Row 1215: what the pass still left as «No disponible aún» is looked for on its artist's page (a pull asks again at once).
            ReleaseRadarWorker.checkDueUpcoming(context, force = !automatic)
        }
    }

    fun refresh() {
        if (_isRefreshing.value) return
        launchRefresh(runsRadar = false) { withContext(Dispatchers.IO) { loadFeeds() } }
    }

    private fun launchRefresh(runsRadar: Boolean, work: suspend () -> Unit) {
        val previous = refreshJob
        val token = ++refreshToken
        refreshRunsRadar = runsRadar
        _isRefreshing.value = true
        refreshJob = viewModelScope.launch {
            try {
                previous?.cancelAndJoin()
                work()
            } finally {
                // Only the latest refresh clears the spinner: a scan that gave way must not stop the one replacing it.
                if (token == refreshToken) {
                    _isRefreshing.value = false
                    refreshRunsRadar = false
                }
            }
        }
    }

    /** Row 1215: «Ir al artista» on a card — back here, that card is looked for on the artist's page again at once. */
    fun onUpcomingArtistOpened(item: UpcomingReleaseEntity) = ReleaseRadarWorker.forgetDueCheck(context, item.id)

    fun togglePresave(item: UpcomingReleaseEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = !item.presaved
            database.setUpcomingPresaved(item.id, next)
        }
    }

    // Owner 2026-10-29: «en Novedades solo quiero lo que tenga que ver con los estrenos de los artistas suscritos o
    // seguidos». The radar (followed artists, see above) and «Próximamente» (the followed artists' announced releases) are
    // the only sources left, so the YouTube new-albums, charts and library calls this screen used to make are gone with the
    // shelves they fed — fewer requests per visit, and nothing here that is not about a followed artist.
    private suspend fun loadFeeds() {
        scanUpcoming()
    }

    private suspend fun scanUpcoming() {
        // Row 968: a Spotify card whose day passed goes also without Spotify (logged out, dead cookie); it used to wait for a
        // scan that never ran. A card presaved by the user waits for the radar pass that saves its album (DAO query).
        // Row 1217: by the user's date, not the instant — a card's epoch is its day's start in UTC, so west of UTC the instant passed it
        // the evening BEFORE its release and the card went while still upcoming.
        database.prunePastUpcoming(AppleReleases.pruneBefore(LocalDate.now()))
        // Row 968: the token is loaded, or refreshed from the stored session, as the radar pass does; after a cold start the
        // one in memory was null and the 401 was swallowed, so this scan did nothing.
        if (!ReleaseRadarWorker.spotifyTokenReady(context)) return
        val today = LocalDate.now()
        val existing = database.upcomingReleases().first().associateBy { it.id }
        val semaphore = Semaphore(4)
        // Only the first 12 followed artists were ever scanned. Each scan now asks the next page of [UPCOMING_SCAN_ARTISTS]
        // (the same cost per scan as before) from where the last one ended, so every followed artist comes round in turn.
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val offset = prefs.getInt(UPCOMING_SCAN_OFFSET_KEY, 0)
        val page = runCatching { Spotify.myArtists(limit = UPCOMING_SCAN_ARTISTS, offset = offset).getOrThrow() }.getOrNull() ?: return
        val next = ReleaseRadarRetention.nextPageOffset(offset, page.rawCount, page.total)
        val followed = page.items
        if (followed.isEmpty()) {
            prefs.edit().putInt(UPCOMING_SCAN_OFFSET_KEY, next).apply()
            return
        }
        val scanned = coroutineScope {
            followed.map { artist ->
                async {
                    semaphore.withPermit {
                        val disco = runCatching { Spotify.artistDiscography(artist.id).getOrThrow() }
                            .getOrNull() ?: return@withPermit null
                        disco.mapNotNull { album ->
                            val date = runCatching {
                                album.releaseDate?.take(10)?.let { LocalDate.parse(it) }
                            }.getOrNull() ?: return@mapNotNull null
                            val id = album.id.ifBlank { "${artist.id}|${album.name}" }
                            val prev = existing[id]
                            // Row 1216: a card already stored takes the date Spotify gives now (out early, or moved), so it leaves
                            // «Próximamente» on the real day instead of waiting for the old one; only future releases are added.
                            if (!date.isAfter(today) && prev == null) return@mapNotNull null
                            UpcomingReleaseEntity(
                                id = id,
                                artistId = artist.id,
                                artistName = artist.name,
                                title = album.name,
                                releaseEpochMs = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
                                artworkUri = album.images.firstOrNull()?.url ?: prev?.artworkUri,
                                youtubeBrowseId = prev?.youtubeBrowseId,
                                presaved = prev?.presaved == true,
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        val rows = scanned.filterNotNull().flatten()
        if (rows.isNotEmpty()) database.upsertUpcomingReleases(rows)
        // A page no discography answered (Spotify's rate limit, no network) is asked again next time instead of being skipped.
        if (scanned.any { it != null }) prefs.edit().putInt(UPCOMING_SCAN_OFFSET_KEY, next).apply()
    }

    private companion object {
        /** Followed artists per «Próximamente» scan (the 12 the scan always took, now a different 12 each time). */
        const val UPCOMING_SCAN_ARTISTS = 12

        /** `app_prefs`: where the next scan's page of followed Spotify artists starts. */
        const val UPCOMING_SCAN_OFFSET_KEY = "novedades_upcoming_scan_offset"
    }
}

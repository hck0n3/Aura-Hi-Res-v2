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
import iad1tya.echo.music.constants.SpotifyAccessTokenKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.playlistimport.MusicRequestRanking
import iad1tya.echo.music.reco.AffinityEngine
import iad1tya.echo.music.reco.TasteProfile
import iad1tya.echo.music.releaseradar.AppleReleases
import iad1tya.echo.music.releaseradar.RadarView
import iad1tya.echo.music.releaseradar.ReleaseRadarFeed
import iad1tya.echo.music.releaseradar.ReleaseRadarWorker
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.utils.dataStore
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
    private val radarView: StateFlow<RadarView> =
        radarFeed.view.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RadarView.EMPTY)
    val radarReleases: StateFlow<List<ReleaseRadarItem>> =
        radarView.map { it.releases }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Nothing left to show although the radar has had releases: «Estás al día». */
    val radarCaughtUp: StateFlow<Boolean> =
        radarView.map { it.caughtUp }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** A release's card is on screen (by its playId): this, not opening the tab, marks it seen. */
    fun markReleaseShown(playId: String) = radarFeed.markShown(playId)

    /** Novedades left the screen: a release seen and played meanwhile goes on the next visit, not under the finger. */
    fun endRadarVisit() = radarFeed.endVisit()

    // Owner 2026-12-03: Apple Music's announced releases too; an Apple card another source already shows is not drawn twice.
    val upcoming: StateFlow<List<UpcomingReleaseEntity>> =
        database.upcomingReleases()
            .map { AppleReleases.visibleUpcoming(it, LocalDate.now()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    init {
        // Owner 2026-12-01: the WorkManager run was cancelled before finishing (6 of 6 in the shared log), so a stale radar
        // now refreshes in this screen's scope, like a pull.
        if (ReleaseRadarWorker.isStale(context)) refreshByUser() else refresh()
        // Row 571 marked EVERY row seen on entry. Owner 2026-11-23 (row 675): `seen` now decides when a release leaves
        // the cumulative radar, so a release is marked seen only when its own card is shown (markReleaseShown).
    }

    /**
     * Pull-to-refresh, done BY THE USER: the feeds as before AND the radar itself (the classic radar screen had a refresh button that ran the radar
     * worker; this tab only reloaded the YouTube feeds, so the followed-artists radar could not be refreshed by hand). The pass runs in
     * this scope (owner 2026-12-01), [_isRefreshing] keeps repeated pulls from stacking, and the entry refresh stays behind its 6 h gate.
     */
    fun refreshByUser() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                ReleaseRadarWorker.runInForeground(context)
                withContext(Dispatchers.IO) { loadFeeds() }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun refresh() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                withContext(Dispatchers.IO) { loadFeeds() }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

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
        val token = context.dataStore.data.first()[SpotifyAccessTokenKey].orEmpty()
        if (token.isBlank()) return
        val today = LocalDate.now()
        val existing = database.upcomingReleases().first().associateBy { it.id }
        val semaphore = Semaphore(4)
        val followed = runCatching {
            val page = Spotify.myArtists(limit = 20, offset = 0).getOrThrow()
            page.items
        }.getOrDefault(emptyList())
        if (followed.isEmpty()) return
        val rows = coroutineScope {
            followed.take(12).map { artist ->
                async {
                    semaphore.withPermit {
                        val disco = runCatching { Spotify.artistDiscography(artist.id).getOrThrow() }
                            .getOrDefault(emptyList())
                        disco.mapNotNull { album ->
                            val date = runCatching {
                                album.releaseDate?.take(10)?.let { LocalDate.parse(it) }
                            }.getOrNull() ?: return@mapNotNull null
                            if (!date.isAfter(today)) return@mapNotNull null
                            val id = album.id.ifBlank { "${artist.id}|${album.name}" }
                            val prev = existing[id]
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
            }.awaitAll().flatten()
        }
        database.prunePastUpcoming(System.currentTimeMillis())
        if (rows.isNotEmpty()) database.upsertUpcomingReleases(rows)
    }
}

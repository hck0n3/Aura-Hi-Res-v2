package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.items as lazyGridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.carousel.HorizontalCenteredHeroCarousel
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.HomeRichLayoutKey
import iad1tya.echo.music.constants.HomeHybridDefault
import iad1tya.echo.music.constants.HomeHybridKey
import iad1tya.echo.music.constants.HomeTasteOnlyKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.RandomizeHomeOrderKey
import iad1tya.echo.music.constants.ShowSpeedDialKey
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubePlaylistQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.reco.AutoRecoPlaylistWorker
import iad1tya.echo.music.reco.SeasonalShelf
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.PlaylistMenu
import iad1tya.echo.music.ui.menu.SavedExternalListMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.utils.SavedExternalLists
import iad1tya.echo.music.ui.screens.CommunityPlaylistCard
import iad1tya.echo.music.ui.screens.DownloadedOnlyView
import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.ui.screens.NetworkReload
import iad1tya.echo.music.ui.screens.computeHomeSections
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.anySyncActive
import iad1tya.echo.music.utils.isInternetAvailable
import iad1tya.echo.music.constants.AiRecommendedPlaylistKey
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.viewmodels.DiscoveryViewModel
import iad1tya.echo.music.viewmodels.HomeViewModel
import iad1tya.echo.music.viewmodels.SeasonalHomeViewModel
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Inicio — "Interfaz nueva"
 *
 * A second PRESENTATION of the existing Home. It holds the same [HomeViewModel], reads the same flows,
 * calls the same `playerConnection` / `navController` / `menuState` actions, and orders its shelves with
 * the same [computeHomeSections] the classic Home uses — one copy, so one fix.
 *
 * ## What the render defines and what the inventory defines
 * The render draws three things: a `BUENAS NOCHES / Inicio` header, a row of cover cards, and a
 * `RECOMENDADO PARA TI · IA` list of song rows. That is the LANGUAGE, not the content: the classic Home
 * has up to eighteen conditional shelves and the inventory lists every one of them. So every shelf is
 * here, expressed in that language — a tracked mono section rule, then either a shelf of [AuraCoverCard]
 * or a column of [AuraSongRow].
 *
 * ## What this screen deliberately does NOT draw
 * The mini player and the bottom navigation bar in the render's Inicio belong to the app SKELETON
 * (`MainActivity` draws them over every destination). Drawing them here would double them.
 *
 * ## Surfaces reused as-is
 * `CommunityPlaylistCard`, `MoodAndGenresButton` and `DownloadedOnlyView` are called verbatim. They are
 * separate surfaces (the offline home is its own inventory section) and the community card owns a real
 * database transaction — re-skinning it would mean a second copy of that write. They keep their classic
 * look inside the new Home; that is a reported, deliberate trade.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AuraHomeScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") snackbarHostState: SnackbarHostState,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val syncUtils = LocalSyncUtils.current
    val syncState by syncUtils.syncState.collectAsState()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    // Owner 2026-12-15: a song known to be unavailable is shown nowhere on Inicio (a download still plays, so it stays).
    val hiddenSongIds by iad1tya.echo.music.utils.UnavailableSongs.ids.collectAsState()
    val quickPicksAll by viewModel.quickPicks.collectAsState()
    val quickPicks = remember(quickPicksAll, hiddenSongIds) { quickPicksAll?.let { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it, hiddenSongIds) } }
    val forgottenFavoritesAll by viewModel.forgottenFavorites.collectAsState()
    val forgottenFavorites = remember(forgottenFavoritesAll, hiddenSongIds) { forgottenFavoritesAll?.let { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it, hiddenSongIds) } }
    val keepListening by viewModel.keepListening.collectAsState()
    val similarRecommendationsAll by viewModel.similarRecommendations.collectAsState()
    val similarRecommendations = remember(similarRecommendationsAll, hiddenSongIds) { similarRecommendationsAll?.map { it.copy(items = iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(it.items, hiddenSongIds)) } }
    val accountPlaylists by viewModel.accountPlaylists.collectAsState()
    val homePageAll by viewModel.homePage.collectAsState()
    val homePage = remember(homePageAll, hiddenSongIds) { iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(homePageAll, hiddenSongIds) }
    val explorePage by viewModel.explorePage.collectAsState()
    val dailyMixesAll by viewModel.dailyMixes.collectAsState()
    val dailyMixes = remember(dailyMixesAll, hiddenSongIds) {
        dailyMixesAll?.map { mix -> mix.copy(items = mix.items.filterNot { (it.recommendation as? com.music.innertube.models.SongItem)?.id in hiddenSongIds }) }
    }
    val recentlyPlayedAll by viewModel.recentlyPlayed.collectAsState()
    val recentlyPlayed = remember(recentlyPlayedAll, hiddenSongIds) { recentlyPlayedAll?.let { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it, hiddenSongIds) } }
    val monthTopAll by viewModel.monthTop.collectAsState()
    val monthTop = remember(monthTopAll, hiddenSongIds) { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(monthTopAll, hiddenSongIds) }
    // Row 1680: the time capsule («Hace un año escuchabas», «Tus favoritas de <año>»).
    val oneYearAgoAll by viewModel.oneYearAgo.collectAsState()
    val oneYearAgo = remember(oneYearAgoAll, hiddenSongIds) { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(oneYearAgoAll, hiddenSongIds) }
    val lastYearFavoritesAll by viewModel.lastYearFavorites.collectAsState()
    val lastYearFavorites = remember(lastYearFavoritesAll, hiddenSongIds) {
        lastYearFavoritesAll?.let { it.copy(songs = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it.songs, hiddenSongIds)) }
    }
    val ytmShelvesAll by viewModel.ytmShelves.collectAsState()
    val ytmShelves = remember(ytmShelvesAll, hiddenSongIds) {
        ytmShelvesAll?.let { y ->
            if (hiddenSongIds.isEmpty()) y else y.copy(
                forYou = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(y.forYou, hiddenSongIds),
                listenAgain = iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(y.listenAgain, hiddenSongIds),
                mixes = iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(y.mixes, hiddenSongIds),
                discover = y.discover.map { iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(it, hiddenSongIds) },
            )
        }
    }
    val timeOfDayMixAll by viewModel.timeOfDayMix.collectAsState()
    val timeOfDayMix = remember(timeOfDayMixAll, hiddenSongIds) { timeOfDayMixAll?.let { it.copy(songs = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it.songs, hiddenSongIds)) } }
    val aiRecommendedSongsAll by viewModel.aiRecommendedSongs.collectAsState()
    val aiRecommendedSongs = remember(aiRecommendedSongsAll, hiddenSongIds) { aiRecommendedSongsAll?.let { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it, hiddenSongIds) } }
    val weeklyDiscoverySongsAll by viewModel.weeklyDiscoverySongs.collectAsState()
    val weeklyDiscoverySongs = remember(weeklyDiscoverySongsAll, hiddenSongIds) { weeklyDiscoverySongsAll?.let { iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it, hiddenSongIds) } }
    val communityPlaylists by viewModel.communityPlaylists.collectAsState()
    val newFromArtists by viewModel.newFromArtists.collectAsState()
    val genreMixAll by viewModel.genreMix.collectAsState()
    val genreMix = remember(genreMixAll, hiddenSongIds) { genreMixAll?.let { it.copy(songs = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(it.songs, hiddenSongIds)) } }
    val pinnedPodcasts by viewModel.pinnedPodcasts.collectAsState()
    val speedDialItems by viewModel.speedDialItems.collectAsState()
    val selectedChip by viewModel.selectedChip.collectAsState()
    val isChipLoading by viewModel.isChipLoading.collectAsState()
    val chipError by viewModel.chipError.collectAsState()
    val accountName by viewModel.accountName.collectAsState()

    val isLoading by viewModel.isLoading.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val hasPlayHistory by viewModel.hasPlayHistory.collectAsState()
    // The feed's failure for lack of internet is evidence only on the network it happened on, and until that one is VALIDATED.
    val feedLackedInternetEpoch by viewModel.feedLackedInternetEpoch.collectAsState()
    val networkEpoch by iad1tya.echo.music.utils.NetworkState.epoch.collectAsState()
    val networkValidated by iad1tya.echo.music.utils.NetworkState.validated.collectAsState()

    val perfOn by rememberPreference(HighPerformanceModeKey, false)
    // 🔴 SIN CONEXIÓN = el interruptor manual **o** el automático cuando no hay red (punto 4 del
    // dueño, 2026-09-17). `offlineModePref` se queda porque el botón "continuar sin conexión" de más
    // abajo lo ESCRIBE; para decidir qué dibujar se usa `offlineMode`, que es el efectivo.
    var offlineModePref by rememberPreference(OfflineModeKey, false)
    val autoOffline by rememberPreference(iad1tya.echo.music.constants.AutoOfflineModeKey, true)
    val offlineState = rememberOfflineState()
    val offlineMode = offlineState.offline
    val (randomizeHomeOrder) = rememberPreference(RandomizeHomeOrderKey, false)
    val (showSpeedDial) = rememberPreference(ShowSpeedDialKey, true)
    val (tasteOnlyHome, onTasteOnlyHomeChange) = rememberPreference(HomeTasteOnlyKey, true)
    val (homeHybrid, onHomeHybridChange) = rememberPreference(HomeHybridKey, HomeHybridDefault)
    // «Solo mi gusto» / «Híbrido» / «Todo»: needed before the section list so TASTE can drop YTM Descubre noise.
    val homeMode = AuraHomeMode.of(tasteOnlyHome, homeHybrid)
    // ── "Inicio enriquecido" (HomeRichLayoutKey) ──────────────────────────────────────────────────
    // The SAME preference, with the SAME meaning, that the classic Home reads to size its editorial
    // cards (HomeScreen.kt:818-820 — rich = GridThumbnailHeight × 1.25, compact = GridThumbnailHeight).
    // Its description promises "carátulas más grandes […] desactívalo para volver al estilo compacto de
    // cuadritos"; the classic Home was its only read site, so with the new Home on it changed nothing.
    // This Home sizes its shelves by card WIDTH rather than height, so the same 1.25 ratio is applied
    // there: rich keeps the render's editorial widths, compact divides every one of them by 1.25. One
    // scale for every shelf, so no shelf can be left behind at one setting.
    val (homeRichLayout) = rememberPreference(HomeRichLayoutKey, true)
    // ── "Tamaño de la celda de la cuadrícula" (GridItemsSizeKey) ──────────────────────────────────
    // The classic Home sizes its shelves with `currentGridThumbnailHeight()` (HomeScreen.kt:837), i.e.
    // 128 dp at Grande and 104 dp at Pequeño, so under the new Home the control silently stopped moving
    // Inicio while it still moved the ~13 classic grids, the Novedades tab (AuraSearchTabs.kt:600) and
    // now Biblioteca (AuraLibraryTabs.kt) — one setting, half the app following it. It folds into the
    // same width scale rather than becoming a second one, so the two controls compose instead of
    // fighting: `SmallGridThumbnailHeight / GridThumbnailHeight` is exactly the ratio the classic Home
    // shrinks by.
    // Capped at a big phone's width: on an unfolded foldable / tablet the shelves keep PHONE-sized cards and
    // simply show more of them per row. Scaling the cards by the window made them 2× bigger there — the
    // "todo gigante" the owner reported (2026-10-15), and a Home that did not look like the phone's.
    val screenWidth = auraWindowInfo().configWidthDp.dp.coerceAtMost(AURA_HOME_REFERENCE_MAX_WIDTH)
    // Match the exact width calculation from AuraArtistItemsScreen (GridCells.Fixed(2) with 14.dp gap)
    val twoColumnWidth = (screenWidth - AuraSpacing.Gutter * 2 - 14.dp) / 2
    val referenceScale = twoColumnWidth / 156.dp

    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    // Owner 2026-12-08 («que las carátulas de los videos y de las canciones y los artistas sigan este tamaño»): the new design
    // (Ajustes ▸ Apariencia, phone and tablet) draws every card at one fixed size, in one row; «Inicio enriquecido» and the
    // grid size still scale it (1 at their defaults). Off, or on a TV / car screen: exactly the previous Inicio.
    val (newDesignOn) = rememberPreference(iad1tya.echo.music.constants.AuraNewDesignKey, iad1tya.echo.music.constants.AuraNewDesignDefault)
    val newHomeScale: Float? = if (newDesignOn && !rememberIsTvOrCar()) {
        auraNewHomeUserScale(homeRichLayout, gridItemSize)
    } else null
    val newHome = newHomeScale != null
    // Row 1055: BitChord's order, lead rows, card width and type are for the phone (compact width, not landscape).
    // The hero ([rememberAuraHomeHeroPlan]) also runs on tablet / unfolded foldable; landscape phone still keeps the previous Inicio.
    val homeWindow = auraWindowInfo()
    val phoneBitChord = newHome && homeWindow.widthClass == AuraWidthClass.Compact && !homeWindow.isCompactHeight
    // Row 1133: on a wide pane the new design's cards follow the sizing rule (AuraWideSizing.kt); a phone keeps 150 dp.
    val homeWidePane = auraWideSizingPaneDp()
    val cardScale = if (newHomeScale != null) {
        auraNewHomeCardWidth(AuraContentKind.Album, newHomeScale, homeWidePane) / AuraAlbumShelfWidth
    } else {
        referenceScale * (if (homeRichLayout) 1.35f else 1f / 1.25f) *
            (if (gridItemSize == GridItemSize.BIG) 1.15f else 104f / 128f)
    }
    val musicVideosAll by viewModel.musicVideos.collectAsState()
    val musicVideos = remember(musicVideosAll, hiddenSongIds) { musicVideosAll?.let { iad1tya.echo.music.utils.UnavailableSongs.visibleSongs(it, hiddenSongIds) } }
    // «Ocultar vídeos» turned on after the videos loaded hides the shelf at once (nothing reloads).
    val hideVideoSongs by rememberPreference(iad1tya.echo.music.constants.HideVideoSongsKey, false)
    // The shelf is asked for only while this Inicio draws it — the TV's Inicio shares the view model and never does.
    // Keyed on «Ocultar vídeos» too, so turning it off loads the shelf that was skipped while it was on.
    androidx.compose.runtime.DisposableEffect(newHome, hideVideoSongs) {
        viewModel.setMusicVideosShelfShown(newHome)
        onDispose { viewModel.setMusicVideosShelfShown(false) }
    }
    // Row 1141: «De la comunidad» is asked for by the Inicio that draws it (only in «Todo»), also after a switch or a restore.
    LaunchedEffect(tasteOnlyHome) { viewModel.setCommunityShelfShown(!tasteOnlyHome) }

    val pullRefreshState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    // Row 1031: the new design's frosted top bar and top blur (row 1026), BitChord's tab thresholds.
    val homeChrome = rememberAuraTopChromeScroll(listState)
    // Row 1140: the album page's gate — a real blur on a narrow pane whatever the Liquid Glass switch says.
    val fadeHaze = if (newHome) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    var randomSeed by rememberSaveable { mutableLongStateOf(System.currentTimeMillis()) }
    var forgottenExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isRefreshing) {
        if (isRefreshing) randomSeed = System.currentTimeMillis()
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val scrollToTop =
        backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

    LaunchedEffect(scrollToTop?.value) {
        if (scrollToTop?.value == true) {
            listState.animateScrollToItem(0)
            backStackEntry?.savedStateHandle?.set("scrollToTop", false)
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { lastVisibleIndex ->
                val len = listState.layoutInfo.totalItemsCount
                // Lean mode (registry 395): the Performance mode keeps the Home to four short shelves, so "the last item is
                // near" is always true and every pass asked for another YouTube page whose shelves are hidden anyway.
                if (!perfOn && lastVisibleIndex != null && lastVisibleIndex >= len - 3) {
                    viewModel.loadMoreYouTubeItems(homePage?.continuation)
                }
            }
    }

    NetworkReload(
        onReload = { if (homePage == null && quickPicks.isNullOrEmpty()) viewModel.refresh() },
    )

    if (selectedChip != null) {
        BackHandler { viewModel.toggleChip(selectedChip) }
    }

    // Mood-active mode: identical hook to the classic Home — one source of truth (selectedChip) covers
    // activate and every deactivate path.
    LaunchedEffect(selectedChip) {
        val chip = selectedChip
        if (chip != null) {
            playerConnection.setActiveMood(params = chip.endpoint?.params, title = chip.title)
        } else {
            playerConnection.setActiveMood(null, null)
        }
    }

    // Owner 2026-12-02: back on Inicio more than four hours after the last load, the feed shelves reload. One check per
    // resume, no timer (rule 7).
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.reloadFeedIfStale()
        onPauseOrDispose { }
    }

    // Row 1678 (owner 2026-12-18, «Inicio que no se repite»): each return to Inicio is a new visit (each item counts once as shown),
    // the free shelves rotate by today's date, and what was shown often and never touched is read once per visit (off the main thread).
    var homeDay by remember { mutableLongStateOf(java.time.LocalDate.now().toEpochDay()) }
    var homeVisit by remember { mutableStateOf(0) }
    // Fresh review: the last set read in this process, so the first frame of a return is already in that order (no reorder after).
    var sunkIds by remember { mutableStateOf(iad1tya.echo.music.reco.HomeImpressions.lastSunk) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        iad1tya.echo.music.reco.HomeImpressions.newVisit()
        homeDay = java.time.LocalDate.now().toEpochDay()
        homeVisit++
        onPauseOrDispose { }
    }
    LaunchedEffect(homeVisit) {
        sunkIds = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.HomeImpressions.sunkNow(context) }
    }
    // Row 1678: a song that starts while Inicio is on screen was played from it.
    LaunchedEffect(mediaMetadata?.id) { iad1tya.echo.music.reco.HomeImpressions.tapped(context, mediaMetadata?.id) }
    // Row 1678 (fresh review): this visit's record of what its shelves really showed (only what was on screen counts).
    val homeSeen = remember(homeVisit) { AuraHomeSeenSink(context) { listState.isScrollInProgress } }

    // Owner 2026-12-03: the «Tu año en Aura» chip of the chips row, while the recap banner's window is open (hidden banner or not).
    val wrappedChipYear = rememberAuraWrappedChipYear()
    val (aiRecsEnabled) = rememberPreference(AiRecommendedPlaylistKey, true)
    val aiSongs = if (aiRecsEnabled) aiRecommendedSongs else null
    val (weeklyEnabled) = rememberPreference(iad1tya.echo.music.constants.WeeklyDiscoveryKey, true)
    val weeklySongs = if (weeklyEnabled) weeklyDiscoverySongs else null
    val weeklyReady = !weeklySongs.isNullOrEmpty()
    val aiReady = !aiSongs.isNullOrEmpty()
    val pins = remember(speedDialItems, showSpeedDial, weeklyReady, aiReady) { auraHomePins(speedDialItems, showSpeedDial, weeklyReady, aiReady) }
    // Owner 2026-12-08: the season's playlists (loaded below, once Inicio's own shelves are there).
    val seasonalViewModel: SeasonalHomeViewModel = hiltViewModel()
    val seasonalShelf by seasonalViewModel.shelf.collectAsState()
    val homeSections = remember(
        randomizeHomeOrder, randomSeed, tasteOnlyHome, homeMode, perfOn, ytmShelves, keepListening, newFromArtists, dailyMixes,
        genreMix, similarRecommendations, forgottenFavorites, monthTop, pinnedPodcasts, accountPlaylists,
        communityPlaylists, homePage?.sections, explorePage?.moodAndGenres, seasonalShelf, newHome, homeDay, timeOfDayMix,
        oneYearAgo, lastYearFavorites,
    ) {
        val used = ytmShelves?.usedSections.orEmpty()
        // TASTE («Solo mi gusto»): Descubre is only the taste fallback («Similares a…»), never YTM leftover shelves.
        val hasDiscover = if (homeMode == AuraHomeMode.TASTE) {
            !similarRecommendations.isNullOrEmpty()
        } else {
            ytmShelves?.discover.orEmpty().any { it.isNotEmpty() } || !similarRecommendations.isNullOrEmpty()
        }
        computeHomeSections(
            randomizeHomeOrder = randomizeHomeOrder,
            randomSeed = randomSeed,
            tasteOnlyHome = tasteOnlyHome,
            perfOn = perfOn,
            hasKeepListening = !ytmShelves?.listenAgain.isNullOrEmpty() || keepListening.orEmpty().any { it !is Song },
            hasNewFromArtists = !newFromArtists.isNullOrEmpty(),
            hasMixes = !ytmShelves?.mixes.isNullOrEmpty() || !dailyMixes.isNullOrEmpty() || genreMix != null,
            hasDiscover = hasDiscover,
            hasForgottenFavorites = !forgottenFavorites.isNullOrEmpty(),
            hasMonthTop = monthTop.isNotEmpty(),
            hasPodcasts = pinnedPodcasts.isNotEmpty(),
            hasAccountPlaylists = false,
            hasCommunity = !communityPlaylists.isNullOrEmpty(),
            homePageSectionIndexes = homePage?.sections.orEmpty().indices.filter { it !in used },
            hasMoodAndGenres = explorePage?.moodAndGenres != null,
            hasSeasonal = !seasonalShelf?.playlists.isNullOrEmpty(),
            hasDayMix = !timeOfDayMix?.songs.isNullOrEmpty(),
            hasOneYearAgo = oneYearAgo.isNotEmpty(),
            hasLastYearFavorites = !lastYearFavorites?.songs.isNullOrEmpty(),
        ).let { sections ->
            // Row 1031 (owner 2026-12-09): the new design follows BitChord's order; «Orden aleatorio» still shuffles it.
            if (newHome && !randomizeHomeOrder) auraBitChordHomeOrder(sections) else sections
        }.let { sections ->
            // Row 1678: the free shelves change order once a day; «Orden aleatorio» keeps its own.
            if (randomizeHomeOrder) sections else iad1tya.echo.music.ui.screens.HomeShelfRotation.rotate(sections, homeDay)
        }
    }

    // Owner 2026-12-02 («no quiero contenido repetitivo»): ONE «already shown» set for the whole Inicio, filled in the order
    // the screen draws — pins, the hero, then each section. Every song / album / playlist / artist appears once; a shelf
    // left with fewer than three items is hidden (see [buildAuraHomeFeed]).
    val feed = remember(
        homeSections, pins, ytmShelves, quickPicks, timeOfDayMix, aiRecommendedSongs, recentlyPlayed,
        keepListening, newFromArtists, dailyMixes, genreMix, similarRecommendations, forgottenFavorites, monthTop,
        accountPlaylists, communityPlaylists, homePage?.sections, perfOn, seasonalShelf, homeMode, sunkIds,
        oneYearAgo, lastYearFavorites,
    ) {
        buildAuraHomeFeed(
            sections = homeSections,
            pins = pins,
            ytm = ytmShelves,
            quickPicks = quickPicks,
            timeOfDayMix = timeOfDayMix,
            aiHeroSongs = aiRecommendedSongs,
            recents = recentlyPlayed,
            keepListening = keepListening,
            newFromArtists = newFromArtists,
            dailyMixes = dailyMixes,
            genreMix = genreMix,
            similar = similarRecommendations,
            forgotten = forgottenFavorites,
            monthTop = monthTop,
            accountPlaylists = accountPlaylists,
            community = communityPlaylists,
            homePageSections = homePage?.sections,
            perfOn = perfOn,
            seasonal = seasonalShelf?.playlists,
            tasteDiscoverOnly = homeMode == AuraHomeMode.TASTE,
            sunk = sunkIds,
            oneYearAgo = oneYearAgo,
            lastYearFavorites = lastYearFavorites?.songs,
        )
    }
    // Fresh review 2: a new feed moves the shelves without a scroll; they look again once it settles.
    LaunchedEffect(homeSeen, feed) { homeSeen.layoutChanged() }
    val heroCarouselSongs = feed.hero
    // Row 1025: the new design's «Top Picks» (BitChord's) open on the first release of «Novedades de tus artistas», which then
    // leaves that shelf (Inicio repeats nothing, row 928). Null in the previous design.
    val topPickRelease = if (newHome && !heroCarouselSongs.isNullOrEmpty()) feed.newFromArtists?.firstOrNull() else null
    // Once per change of the videos or of the feed, never per recomposition.
    val videosShown = remember(musicVideos, feed, newHome, hideVideoSongs) {
        if (newHome && !hideVideoSongs) auraHomeMusicVideos(musicVideos, feed) else null
    }

    // ── Owner 2026-12-03: the discovery shelves (Apple Music / Spotify / YouTube Music) ──────────────────────────
    // Asked for only once Inicio's own shelves are there (they never wait for these), never in Performance mode (lean Inicio,
    // registry 395) nor offline. Drawn after the section of their kind, under the same «already shown» rule as the feed.
    val discoveryViewModel: DiscoveryViewModel = hiltViewModel()
    // Phone, foldable and tablet only, like Buscar and Estadísticas: never on a car head unit or a box without a touchscreen.
    val discoveryTvOrCar = rememberIsTvOrCar()
    val discoveryOn = !perfOn && !offlineMode && !discoveryTvOrCar
    val homeReady = !isLoading && (homePage != null || quickPicks != null)
    LaunchedEffect(discoveryOn, homeReady) {
        if (discoveryOn && homeReady) discoveryViewModel.loadHome()
    }
    // Row 1054 (owner 2026-12-09): BitChord's other Top Picks cards (mood, «& Similar Artists», featured artist, New Release Mix,
    // discovery). Built once a day (row 1621), off the main thread, only once Inicio's own shelves are there, and only in the new
    // design on a phone (`phoneBitChord`, the owner's scope: not a tablet, an unfolded foldable nor landscape) with its top row
    // drawn; never with Ahorro de datos, in Performance mode nor offline — then the row stays as it was.
    val topPicksDataSaver by rememberPreference(DataSaverEnabledKey, false)
    val topPicksExtrasOn = phoneBitChord && !perfOn && !offlineMode && !topPicksDataSaver && !heroCarouselSongs.isNullOrEmpty()
    val topPicksRow by AuraTopPicksSource.row.collectAsState()
    val topPicksExtras = topPicksRow.takeIf { topPicksExtrasOn }
    // Row 1621 (owner 2026-12-18): asked on every return to Inicio, so a new day renews it; its retries run only while Inicio is in
    // view, each with the feed's mixes as they are then.
    val topPicksMixes = androidx.compose.runtime.rememberUpdatedState(feed.mixesYt.orEmpty())
    androidx.lifecycle.compose.LifecycleResumeEffect(topPicksExtrasOn, homeReady) {
        val loading = if (topPicksExtrasOn && homeReady) {
            scope.launch { AuraTopPicksSource.load(context, database) { topPicksMixes.value } }
        } else {
            null
        }
        onPauseOrDispose { loading?.cancel() }
    }
    // The seasonal shelf, like the discovery shelves: once a day, after Inicio's own shelves, never in Performance mode nor offline.
    // Asked again on every return to Inicio: a failed load is retried and a new day brings its season.
    val seasonalOn = !perfOn && !offlineMode
    androidx.lifecycle.compose.LifecycleResumeEffect(seasonalOn, homeReady) {
        if (seasonalOn && homeReady) seasonalViewModel.load()
        onPauseOrDispose { }
    }
    // «Solo mi gusto» / «Híbrido» / «Todo» (AuraHomeMode): the country's top and the week's releases only outside «Solo mi gusto».
    val discoveryTrendsOn = discoveryOn && homeMode.showsTrends
    // The mode the «Gusto + tendencias» chip was turned on from, so a second tap goes back to it (owner 2026-12-03).
    var hybridChipFrom by rememberSaveable { mutableStateOf<String?>(null) }
    // Left «Híbrido» some other way (Ajustes): the chip no longer knows where it came from.
    LaunchedEffect(homeMode) { if (homeMode != AuraHomeMode.HYBRID) hybridChipFrom = null }
    LaunchedEffect(discoveryTrendsOn, homeReady) {
        if (discoveryTrendsOn && homeReady) discoveryViewModel.loadHomeTrends()
    }
    val discoveryCharts by discoveryViewModel.charts.collectAsState()
    val discoveryReleases by discoveryViewModel.releases.collectAsState()
    val discoveryEditorial by discoveryViewModel.editorial.collectAsState()
    val discoverySimilar by discoveryViewModel.similar.collectAsState()
    val discoveryCountry = discoveryViewModel.countryName.collectAsState().value.orEmpty()
    val discoveryHome = remember(feed, discoveryCharts, discoveryReleases, discoveryEditorial, discoverySimilar, discoveryTrendsOn) {
        buildAuraDiscoveryHome(auraHomeFeedKeys(feed), discoveryCharts.takeIf { discoveryTrendsOn },
            discoveryReleases.takeIf { discoveryTrendsOn }, discoveryEditorial, discoverySimilar)
    }
    // Row 1055: the new design puts the week's releases and the country's top where BitChord puts its new releases and charts.
    val discoveryAnchors = remember(homeSections, phoneBitChord) {
        if (phoneBitChord) auraBitChordDiscoveryAnchors(homeSections) else auraDiscoveryAnchors(homeSections)
    }
    val chartQueueTitle = stringResource(R.string.discovery_country_top)
    val discoveryWorking by discoveryViewModel.working.collectAsState()
    val discoveryActions = AuraDiscoveryActions(
        playChartSong = { song ->
            discoveryViewModel.findSong(AuraDiscoveryTapKeys.chartSong(song), song.title, song.artist, song.durationMs) {
                playerConnection.playQueue(YouTubeQueue.radio(it))
            }
        },
        playChart = { songs ->
            discoveryViewModel.findChart(AuraDiscoveryTapKeys.CHART_ALL, songs) { matched ->
                playerConnection.playQueue(ListQueue(title = chartQueueTitle, items = matched.map { it.toMediaItem() }))
            }
        },
        openChartAlbum = { album ->
            discoveryViewModel.findAlbum(
                AuraDiscoveryTapKeys.chartAlbum(album), album.title, album.artist, appleReleaseId = null,
                onAlbum = { navController.navigateOnce("album/$it") },
                onReleaseList = { key -> auraOpenDiscoveryList(navController, key, album.title, album.artworkUrl) },
            )
        },
        openRelease = { entry ->
            if (entry.isAlbum) {
                discoveryViewModel.findAlbum(
                    AuraDiscoveryTapKeys.release(entry), entry.title, entry.artist, appleReleaseId = entry.appleId,
                    onAlbum = { navController.navigateOnce("album/$it") },
                    onReleaseList = { key -> auraOpenDiscoveryList(navController, key, entry.title, entry.artworkUrl) },
                )
            } else {
                discoveryViewModel.findSong(AuraDiscoveryTapKeys.release(entry), entry.title, entry.artist, entry.durationMs) {
                    playerConnection.playQueue(YouTubeQueue.radio(it))
                }
            }
        },
        openPlaylist = { playlist -> auraOpenSpotifyList(navController, playlist) },
        playSimilar = { pick -> playerConnection.playQueue(YouTubeQueue.radio(pick.song.toMediaMetadata())) },
        similarMenu = { pick ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            menuState.show {
                YouTubeSongMenu(song = pick.song, navController = navController, onDismiss = menuState::dismiss)
            }
        },
    )

    // ── Shared item actions (the SAME lambdas the classic Home installs) ──────────────────────────

    val playSong: (Song) -> Unit = { song ->
        ActionLog.tap(ActionId.HOME_SONG)
        if (song.id == mediaMetadata?.id) playerConnection.togglePlayPause()
        else playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))
    }
    val songMenu: (Song) -> Unit = { song ->
        ActionLog.tap(ActionId.HOME_SONG_MENU)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
        }
    }
    val openYtItem: (YTItem) -> Unit = { item ->
        ActionLog.tap(ActionId.HOME_ITEM)
        iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.id) // Row 1678
        when (item) {
            is SongItem -> playerConnection.playQueue(
                YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
            )

            is AlbumItem -> navController.navigateOnce("album/${item.id}")
            is ArtistItem -> navController.navigateOnce("artist/${item.id}")
            is PlaylistItem -> {
                val external = SavedExternalLists.keyOf(item)
                // Pinned Home playlists may be local (UUID) or YouTube browse ids.
                if (external != null) auraOpenDiscoveryList(navController, external, item.title, item.thumbnail)
                else scope.launch {
                    val local = withContext(Dispatchers.IO) {
                        database.playlist(item.id).first()
                            ?: database.playlistByBrowseId(item.id).first()
                    }
                    if (local != null) {
                        navController.navigateOnce("local_playlist/${local.id}")
                    } else {
                        navController.navigateOnce("online_playlist/${item.id}")
                    }
                }
            }
        }
    }
    val ytItemMenu: (YTItem) -> Unit = { item ->
        ActionLog.tap(ActionId.HOME_ITEM_MENU)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                is PlaylistItem -> {
                    val external = SavedExternalLists.keyOf(item)
                    val local by database.playlist(item.id).collectAsState(initial = null)
                    val byBrowse by database.playlistByBrowseId(item.id).collectAsState(initial = null)
                    val saved = local ?: byBrowse
                    if (external != null) {
                        SavedExternalListMenu(external, item.title, item.thumbnail, menuState::dismiss)
                    } else if (saved != null) {
                        PlaylistMenu(
                            playlist = saved,
                            coroutineScope = scope,
                            onDismiss = menuState::dismiss,
                        )
                    } else {
                        YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
                    }
                }
            }
        }
    }
    val playAllSongs: (String, List<Song>) -> Unit = { title, songs -> auraPlayAllSongs(playerConnection, title, songs) }
    // Owner 2026-12-08: «desde que toque la playlist se empieza a reproducir».
    val playSeasonalList: (YTItem) -> Unit = { item ->
        if (item is PlaylistItem) {
            ActionLog.tap(ActionId.HOME_SEASONAL)
            iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.id) // Row 1678 (fresh review)
            auraPlaySeasonalList(playerConnection, item)
        }
    }
    // «Aleatorio» of the quick-access block (UI_INVENTORY §10, the five-dot button): «Mezcla de tu gusto». Owner 2026-10-20
    // («lo vuelvo a tocar y repite el contenido… no me gusta que salga nada repetido»): each tap builds a FRESH queue from the
    // user's library weighted by their taste and never contains what an earlier tap already served or played
    // ([HomeViewModel.buildTasteMix] / TasteMixPlanner). Only a library too small to mix falls back to the old pick
    // (`getRandomItem`: one song + its radio). Tapping it WHILE it is picking cancels the pending pick — the contract the
    // inventory records. The view model clears `isRandomizing` in a `finally`, so a cancelled pick cannot leave the tile
    // spinning.
    val isRandomizing by viewModel.isRandomizing.collectAsState()
    val tasteMixCount by viewModel.tasteMixCount.collectAsState()
    val tasteMixFallback by viewModel.tasteMixFallback.collectAsState()
    var surpriseJob by remember { mutableStateOf<Job?>(null) }
    val onSurprise: () -> Unit = {
        ActionLog.tap(ActionId.HOME_QUICK_SURPRISE)
        val running = surpriseJob
        if (running != null && running.isActive) {
            running.cancel()
        } else {
            surpriseJob = scope.launch {
                val mix = viewModel.buildTasteMix(currentSongId = mediaMetadata?.id)
                if (mix != null) {
                    playerConnection.playQueue(mix.queue)
                    viewModel.commitTasteMix(mix)
                } else {
                    viewModel.getRandomItem()?.let { openYtItem(it) }
                }
            }
        }
    }

    if (offlineMode) {
        // Offline mode ON: the downloaded-only home replaces the whole body, exactly as in the classic
        // Home. It is its own inventory section (10.1) and is reused verbatim.
        // Row 897: its song rows and covers draw the TV remote's ring (the scope does nothing on touch).
        iad1tya.echo.music.ui.utils.AuraTvFocusScope {
            DownloadedOnlyView(navController = navController, automatic = offlineState.automatic, accountPill = true)
        }
        return
    }

    // Row 1042 (owner 2026-12-09, «como la de Levyra»): on a phone the new design opens on «Tu sonido de hoy» (AuraHomeHero.kt),
    // which takes the large heading's place and draws the chips row on its photo; null everywhere else (Inicio as before).
    val heroPlan = rememberAuraHomeHeroPlan(enabled = newHome, songs = heroCarouselSongs)
    val heroChrome = remember { AuraHomeHeroChrome() }
    // Chips de estado de ánimo de YouTube (dynamic text; only when YouTube returns chips), led by the «Tu año en Aura»
    // chip while the recap's window is open (owner 2026-12-03, «así como lo muestra Spotify»).
    val chips = homePage?.chips.orEmpty()
    val showChips = chips.isNotEmpty() || wrappedChipYear != null || discoveryOn
    val moodChips: LazyListScope.() -> Unit = {
        wrappedChipYear?.let { year ->
            item(key = "aura_home_chip_wrapped", contentType = "aura_home_chip_wrapped") {
                AuraHomeMoodChip(
                    text = stringResource(R.string.wrapped_year_title),
                    selected = true,
                    // Row 1123 (owner 2026-12-13, «B · Portada y negro»): on a phone the chips are solid pills.
                    solid = phoneBitChord,
                    onClick = {
                        ActionLog.tap(ActionId.HOME_WRAPPED_CHIP)
                        navController.navigateOnce("wrapped/${WrappedBuilder.yearArg(year)}")
                    },
                )
            }
        }
        // Owner 2026-12-03: «que salga la opción para cambiar a donde sale todo más mi gusto. Y si la vuelvo a
        // tocar se desactive». The «Híbrido» mode of Ajustes (same keys); a mood chip stays as it is.
        if (discoveryOn) {
            item(key = "aura_home_chip_hybrid", contentType = "aura_home_chip_hybrid") {
                AuraHomeMoodChip(
                    text = stringResource(R.string.home_hybrid_chip),
                    selected = homeMode == AuraHomeMode.HYBRID,
                    solid = phoneBitChord,
                    onClick = {
                        ActionLog.tap(ActionId.HOME_HYBRID_CHIP)
                        val from = AuraHomeMode.entries.firstOrNull { it.name == hybridChipFrom }
                        val target = auraHybridChipToggle(homeMode, from)
                        hybridChipFrom = if (target == AuraHomeMode.HYBRID) homeMode.name else null
                        onTasteOnlyHomeChange(target.tasteOnly)
                        onHomeHybridChange(target.hybrid(homeHybrid))
                    },
                )
            }
        }
        items(chips, key = { it.title }) { chip ->
            AuraHomeMoodChip(
                text = chip.title,
                selected = selectedChip == chip,
                onClick = { ActionLog.tap(ActionId.HOME_CHIP); viewModel.toggleChip(chip) },
                solid = phoneBitChord,
            )
        }
    }

    // Row 1158: the bloom reads the track in its own scope (AuraHomeBloomGround), so a track change no longer recomposes this
    // whole screen; the rows that show what is playing read it in their own items, as before.
    AuraHomeBloomGround(trackId = { mediaMetadata?.id }) {
        PullToRefreshBox(
            state = pullRefreshState,
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            indicator = {
                AuraPullRefreshIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = if (newHome) Modifier.padding(top = auraTopBarHeight()) else Modifier,
                )
            },
        ) { AuraBitChordHomeScope(enabled = newHome, phone = phoneBitChord) { CompositionLocalProvider(LocalAuraHomeSeen provides homeSeen) {
            LazyColumn(
                state = listState,
                contentPadding = if (newHome) {
                    auraBitChordHomeContentPadding(LocalPlayerAwareWindowInsets.current.asPaddingValues())
                } else {
                    LocalPlayerAwareWindowInsets.current.asPaddingValues()
                },
                // TV/car: keep the D-pad's place vertically the same way the classic Home does
                // (`HomeScreen.kt:1137`). No-op on touch.
                modifier = Modifier.fillMaxSize().auraTopFadeSource(fadeHaze).tvFocusRestorer(),
            ) {
                // ── Why every item carries `animateItem()` ────────────────────────────────────────
                // The shelves of this screen arrive ASYNCHRONOUSLY (quickPicks, homePage, dailyMixes,
                // explorePage each land at their own time) and `computeHomeSections` reorders them, so
                // the list inserts and moves whole blocks while the user is watching. Without a
                // placement animation each of those is a hard cut, which is most of why the screen felt
                // cheap on launch. `animateItem()`'s defaults are the same
                // `spring(dampingRatio = NoBouncy, stiffness = MediumLow)` AuraMotion.standard() is —
                // plus the IntOffset visibility threshold a placement spec needs — and are what the
                // classic Home already uses in its 34 call sites, so this decides nothing new.
                // Every item below has a stable `key`; animateItem does nothing without one.
                item(key = "aura_home_header", contentType = "aura_home_header") {
                    // Row 349 (owner 2026-10-08, C2 decision 5): the app's wordmark is back on Inicio — the
                    // classic top bar showed it, the Aura header showed only «Inicio». "Hi-Res" wears the
                    // cover-driven accent, so the logo moves with the artwork like the rest of the screen.
                    val wordmarkAura = stringResource(R.string.app_name_aura)
                    val wordmarkHiRes = stringResource(R.string.app_name_hi_res)
                    val wordmarkAccent = AuraPalette.Teal
                    val wordmark = remember(wordmarkAura, wordmarkHiRes, wordmarkAccent) {
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(wordmarkAura)
                            append(" ")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = wordmarkAccent))
                            append(wordmarkHiRes)
                            pop()
                        }
                    }
                    // Row 1042: «Tu sonido de hoy» (the same wordmark and greeting, the account's first name in the accent); its ▶
                    // plays the quick picks as one queue, the day's artist first, as their «Reproducir todo» does.
                    if (heroPlan != null) {
                        val heroTitle = stringResource(R.string.home_hero_title)
                        AuraHomeHero(
                            plan = heroPlan,
                            wordmark = wordmark,
                            greeting = auraGreeting(),
                            name = remember(accountName) { auraFirstName(accountName)?.uppercase() },
                            chips = if (showChips) moodChips else null,
                            chrome = heroChrome,
                            onPlay = { playAllSongs(heroTitle, heroPlan.queue) },
                            modifier = Modifier.animateItem(),
                            // Row 1123 (owner 2026-12-13, «B · Portada y negro»): on a phone, the taller photo and the big title.
                            portada = phoneBitChord,
                        )
                    // Row 1031: the new design's large heading (BitChord's Home / Explorar): the wordmark, «Inicio», the greeting.
                    } else if (newHome) {
                        AuraBitChordHomeTitle(
                            title = stringResource(R.string.home),
                            wordmark = wordmark,
                            greeting = auraGreetingFor(accountName),
                            modifier = Modifier.animateItem(),
                        )
                    } else {
                    AuraScreenHeader(
                        modifier = Modifier.animateItem(),
                        label = auraGreetingFor(accountName),
                        title = "$wordmarkAura $wordmarkHiRes",
                        styledTitle = wordmark,
                        // The global top bar is no longer drawn on this route (it was a second, opaque
                        // header stacked over this one). Its four actions — Escuchar juntos, Historial,
                        // Modo sin conexión and Cuenta — live here now; see [LocalAuraTopActions].
                        trailing = { AuraTopActions() },
                        collapseTrailing = true,
                        // Row 579: the unfolded buttons in the glass capsule Biblioteca already has (owner 2026-10-31).
                        glassActions = true,
                    )
                    }
                }

                // Row 910: «Tu año en Aura» in December and the first days of January, until the user hides it. Owner 2026-12-03
                // («que lo muestre así como lo muestra Spotify»): the recap banner opens Inicio, right under the greeting.
                // Row 1107 (owner 2026-12-12, «C · Revista»): the new design on a phone shows it as a panel of figures, after
                // the quick-access selector (the item below that one, same key; never both).
                if (selectedChip == null && !phoneBitChord) {
                    item(key = "aura_home_wrapped", contentType = "aura_home_wrapped") {
                        AuraWrappedHomeCard(
                            navController = navController,
                            modifier = Modifier
                                .animateItem()
                                // Row 1031 (review): the new design's 16 dp gutter, as every shelf of Inicio.
                                .padding(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter, vertical = 4.dp),
                        )
                    }
                }

                // HALLAZGO-028: post-login library sync used to run with zero UI feedback.
                item(key = "aura_home_sync_status", contentType = "aura_home_sync_status") {
                    AnimatedVisibility(
                        visible = anySyncActive(syncState),
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                        modifier = Modifier.animateItem(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter, vertical = 8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.5.dp,
                                color = AuraPalette.Teal,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.home_syncing_library),
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGroundMuted,
                            )
                        }
                    }
                }

                // 🔴 PEDIR MÚSICA (dueño, 2026-09-17: *"el apartado de pedir música lo quiero en el
                // apartado de inicio, así como YouTube Music, y una apariencia a ese estilo también"*).
                //
                // Va ARRIBA, justo debajo del saludo y antes de los estantes, que es donde YouTube
                // Music lo pone: es una invitación a empezar, y debajo de tres carruseles dejaría de
                // serlo. Solo en línea, porque sin red no hay catálogo del que sacar nada y una
                // tarjeta que no puede responder es peor que no estar. La forma (tarjeta aquí, campo y
                // sugerencias en una hoja) está razonada en [AuraMusicRequestCard].
                if (!offlineMode) {
                    item(key = "aura_home_music_request", contentType = "aura_home_music_request") {
                        AuraMusicRequestCard(
                            // Row 1031: BitChord's glass bar in the new design.
                            bitChordBar = newHome,
                            // Row 1123: on a phone, a row on the ground with the round glass sparkle.
                            portada = phoneBitChord,
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter, vertical = 4.dp),
                        )
                    }
                }

                // ACCESO RÁPIDO (owner 2026-10-19: «el diseño de Inicio lo sigo viendo muy básico»; sexta ronda: «esos cuatro
                // botones… la colocación sea más bonita»): the four places the user goes back to, one tap from the greeting,
                // like Spotify and YouTube Music open — now RIGHT UNDER «Pedir música» (they were after the mood chips, so the
                // button and its four siblings never read as one block) and hidden while a mood chip's own page is open. See
                // [AuraQuickAccess].
                if (selectedChip == null) {
                    item(key = "aura_home_quick_access", contentType = "aura_home_quick_access") {
                        // Row 1031 (owner 2026-12-09): the new design's four quick buttons are a row of glass pills.
                        if (newHome) {
                            AuraBitChordQuickPills(
                                navController = navController,
                                surprising = isRandomizing,
                                onSurprise = onSurprise,
                                tasteMixCount = tasteMixCount,
                                tasteMixFallback = tasteMixFallback,
                                pins = pins,
                                onPinClick = openYtItem,
                                onPinLongClick = ytItemMenu,
                                // Row 1123 (owner 2026-12-13, «B · Portada y negro»): on a phone, colour tiles (Top with the cover of
                                // «Lo más escuchado este mes», already loaded here), Sorpréndeme's row and the pins as covers.
                                // Row 1236 third review: one cover, the first (no 2×2 of four).
                                portada = phoneBitChord,
                                topCovers = if (phoneBitChord) {
                                    remember(monthTop) { monthTop.mapNotNull { song -> song.thumbnailUrl?.takeIf { it.isNotBlank() } }.take(1) }
                                } else emptyList(),
                                modifier = Modifier
                                    .animateItem()
                                    .padding(top = 4.dp, bottom = 6.dp),
                            )
                        } else {
                        AuraQuickAccess(
                            navController = navController,
                            surprising = isRandomizing,
                            onSurprise = onSurprise,
                            tasteMixCount = tasteMixCount,
                            tasteMixFallback = tasteMixFallback,
                            // Owner 2026-12-02: the playlists pinned to Inicio («Fijadas en inicio») join this block.
                            pins = pins,
                            onPinClick = openYtItem,
                            onPinLongClick = ytItemMenu,
                            modifier = Modifier
                                .animateItem()
                                .padding(top = AURA_QUICK_TILE_GAP),
                        )
                        }
                    }
                }

                // Row 1107 (owner 2026-12-12, «C · Revista»): «Tu año en Aura» as a panel of figures under the quick access,
                // with the same window, threshold, actions and ✕ as the banner above (which the phone no longer draws); row 1123
                // («B · Portada y negro») draws it as a colour card.
                if (selectedChip == null && phoneBitChord) {
                    item(key = "aura_home_wrapped", contentType = "aura_home_wrapped") {
                        AuraWrappedHomeCard(
                            navController = navController,
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 4.dp),
                            panel = true,
                        )
                    }
                }

                // The chips row ([moodChips]); row 1042: on the hero's photo instead while the hero shows.
                if (showChips && heroPlan == null) {
                    item(key = "aura_home_chips", contentType = "aura_home_chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .animateItem()
                                .padding(top = 10.dp)
                                .tvFocusRestorer(),
                            content = moodChips,
                        )
                    }
                }

                // Audit phase 2 (2026-12-17): the chip only becomes «selected» once its page arrives, so the skeleton and
                // the error used to be hidden exactly while they mattered (first tap on a slow or failing network).
                if (isChipLoading) {
                    item(key = "aura_home_chip_loading", contentType = "aura_home_chip_loading") {
                        ShimmerHost(modifier = Modifier.animateItem()) {
                            AuraHomeShelfSkeleton(cardScale = cardScale)
                            repeat(4) { AuraDetailSkeletonRow() }
                        }
                    }
                }
                chipError?.let { message ->
                    item(key = "aura_home_chip_error", contentType = "aura_home_chip_error") {
                        AuraTechnicalText(
                            text = message,
                            color = AuraPalette.OnGroundMuted,
                            modifier = Modifier
                                .animateItem()
                                .padding(
                                    horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter,
                                    vertical = 16.dp,
                                ),
                        )
                    }
                }
                if (selectedChip != null) {
                    homePage?.sections.orEmpty().forEachIndexed { index, sectionData ->
                        item(key = "aura_mood_section_$index", contentType = "aura_mood_section") {
                            val sectionSongs = sectionData.items.filterIsInstance<SongItem>()
                            val isSongsOnly = sectionData.items.isNotEmpty() &&
                                sectionData.items.all { it is SongItem }
                            val preferVideoShelf = sectionSongs.any { it.isVideoSong }
                            Column(Modifier.animateItem()) {
                                AuraSectionHeader(
                                    title = sectionData.title,
                                    label = sectionData.label,
                                    onPlayAll = if (sectionSongs.isNotEmpty()) {
                                        { auraPlayAllYtSongs(playerConnection, sectionData.title, sectionSongs) }
                                    } else null,
                                )
                                if (isSongsOnly && !preferVideoShelf) {
                                    val songRows = sectionSongs.distinctBy { it.id }.take(8)
                                    val songRow: @Composable (Int) -> Unit = { index ->
                                        val song = songRows[index]
                                        val dbSong by remember(song.id) { database.song(song.id) }.collectAsState(initial = null)
                                        AuraSongRow(
                                            title = song.title,
                                            subtitle = song.artists.joinToString { it.name },
                                            thumbnailUrl = song.thumbnail,
                                            seed = song.id,
                                            isActive = song.id == mediaMetadata?.id,
                                            isPlaying = isPlaying,
                                            explicit = song.explicit,
                                            playedInShuffle = (dbSong?.song?.totalPlayTime ?: 0L) > 0L,
                                            onClick = {
                                                ActionLog.tap(ActionId.HOME_SPEED_DIAL_SONG)
                                                if (song.id == mediaMetadata?.id) {
                                                    playerConnection.togglePlayPause()
                                                } else {
                                                    playerConnection.playQueue(
                                                        YouTubeQueue.radio(song.toMediaMetadata()),
                                                    )
                                                }
                                            },
                                            onLongClick = { ytItemMenu(song) },
                                            onMenuClick = { ytItemMenu(song) },
                                        )
                                    }
                                    // Owner 2026-12-08: in the new design four rows a page, the rest one swipe away (as an artist's top songs).
                                    if (newHome) {
                                        AuraSongPages(itemCount = songRows.size, itemContent = songRow)
                                    } else {
                                        AuraRowsInColumns(
                                            count = songRows.size,
                                            modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = AuraSpacing.SectionGap),
                                            row = songRow,
                                        )
                                    }
                                } else {
                                    AuraGroupedYtItemShelves(
                                        items = sectionData.items,
                                        cardScale = cardScale,
                                        newHomeScale = newHomeScale,
                                        isPlaying = isPlaying,
                                        activeId = mediaMetadata?.id,
                                        activeAlbumId = mediaMetadata?.album?.id,
                                        onClick = openYtItem,
                                        onLongClick = ytItemMenu,
                                    )
                                }
                            }
                        }
                    }
                } else {

                // Apple Music style: Hero carousel "Para ti" — right under the quick access, before every other shelf (it was
                // drawn after them, so Inicio opened on a plain shelf instead of on its hero). Owner 2026-12-02: the songs grid of
                // the personalised feed first; then the local picks, the time-of-day mix, the AI list and, with nothing else, what
                // was played recently (row 405: Inicio never opens without its hero).
                if (!heroCarouselSongs.isNullOrEmpty()) {
                    item(key = "aura_quick_picks", contentType = "aura_quick_picks") {
                        AuraHomeShownEffect(homeVisit, heroCarouselSongs.map { it.id })
                        val heroIsRecents = feed.heroKind == AuraHeroKind.RECENTS
                        val forYouTitle = when (feed.heroKind) {
                            AuraHeroKind.RECENTS -> stringResource(R.string.home_recently_played)
                            AuraHeroKind.TIME_OF_DAY -> auraDayMixTitle(timeOfDayMix, feed.heroDayMixLabel)
                            else -> stringResource(R.string.home_for_you)
                        }
                        val distinctQuickPicks = remember(heroCarouselSongs) { heroCarouselSongs.distinctBy { it.id } }
                        val carouselWidth = (auraWindowInfo().configWidthDp.dp * 0.58f).coerceIn(220.dp, 340.dp)
                        Column(Modifier.animateItem()) {
                            if (newHome) {
                                // Row 1025 (owner 2026-12-09): «reemplaza mi carrusel grande del inicio por el de BitChord,
                                // clónalo» — BitChord's «Top Picks» row, fed by this same hero (AuraTopPicks.kt).
                                AuraTopPicksShelf(
                                    title = forYouTitle,
                                    release = topPickRelease,
                                    songs = distinctQuickPicks,
                                    activeId = mediaMetadata?.id,
                                    isPlaying = isPlaying,
                                    onReleaseClick = openYtItem,
                                    onReleaseLongClick = ytItemMenu,
                                    onPlayList = { playAllSongs(forYouTitle, heroCarouselSongs) },
                                    onSongClick = playSong,
                                    onSongLongClick = songMenu,
                                    // Row 1031: BitChord's «Top Picks for You» over the generic «Para ti»; the recents and the
                                    // mix of the moment keep their own names.
                                    heading = if (heroIsRecents || feed.heroKind == AuraHeroKind.TIME_OF_DAY) null else stringResource(R.string.home_bc_top_picks),
                                    extras = topPicksExtras,
                                    // Row 1054 (reviews): the last card tapped wins (a newer tap cancels the pending fetch), fetched on
                                    // the app's scope so leaving Inicio does not drop it, for 15 s at most; dropped if the user started
                                    // another queue, song or place in it meanwhile, or controls another device; played on the main thread.
                                    onPlayExtra = { pick, shown ->
                                        ActionLog.tap(ActionId.HOME_ITEM)
                                        AuraTopPicksSource.tap(
                                            scope = context.applicationScope,
                                            remote = { iad1tya.echo.music.devicesync.RemotePlayback.active },
                                            moment = {
                                                AuraTopPicksSource.TapMoment(
                                                    generation = playerConnection.service.queueGeneration,
                                                    mediaId = playerConnection.player.currentMediaItem?.mediaId,
                                                    index = playerConnection.player.currentMediaItemIndex,
                                                )
                                            },
                                            fetch = { AuraTopPicksSource.queue(pick, shown, database) },
                                            play = { playerConnection.playQueue(it) },
                                        )
                                    },
                                )
                            } else {
                            Spacer(Modifier.height(AuraSpacing.SectionGap))
                            AuraSectionHeader(
                                title = forYouTitle,
                                // The feed's own shelf name («Quick picks») is not repeated: nothing on Inicio says where it comes from.
                                label = if (heroIsRecents || feed.heroKind == AuraHeroKind.TIME_OF_DAY || feed.heroFromFeed) null else stringResource(R.string.quick_picks),
                                accent = AuraPalette.Teal,
                                onPlayAll = { playAllSongs(forYouTitle, heroCarouselSongs) },
                            )
                            AuraQuickPicksCarousel(
                                songs = distinctQuickPicks,
                                itemWidth = carouselWidth,
                                activeId = mediaMetadata?.id,
                                isPlaying = isPlaying,
                                onClick = playSong,
                                onLongClick = songMenu,
                            )
                            }
                        }
                    }
                }

                // «Videos musicales» (owner 2026-12-08: «que en inicio hayan videos musicales»), new design only. Loaded with the
                // rest of Inicio ([HomeViewModel.musicVideos]); nothing already on Inicio is repeated. Row 1031: drawn where
                // BitChord draws its «Recommended music videos» — after the forgotten favorites, before the community's lists
                // and the feed's other shelves ([auraBitChordVideosAnchor]); was right under the hero.
                val videosAnchor = auraBitChordVideosAnchor(homeSections)
                fun musicVideosShelf() { if (newHomeScale != null && videosShown != null) {
                    item(key = "aura_home_music_videos", contentType = "aura_home_music_videos") {
                        val videosTitle = stringResource(R.string.home_bc_recommended_videos)
                        val videoScale = auraNewHomeCardWidth(AuraContentKind.Video, newHomeScale, homeWidePane) /
                            auraTypeVisual(AuraContentKind.Video).shelfWidth
                        Column(Modifier.animateItem()) {
                            // No «Reproducir todo» here: a tap plays one video (TvShellGuardTest counts Inicio's eight).
                            AuraSectionHeader(title = videosTitle)
                            AuraShelf {
                                items(videosShown, key = { it.id }) { video ->
                                    AuraTypedYtCoverCard(
                                        item = video,
                                        cardScale = videoScale,
                                        isActive = video.id == mediaMetadata?.id,
                                        isPlaying = isPlaying,
                                        onClick = { openYtItem(video) },
                                        onLongClick = { ytItemMenu(video) },
                                    )
                                }
                            }
                        }
                    }
                } }

                // Cold home: onboarding/import done but never played — taste shelves stay empty on purpose.
                val tasteShelvesEmpty = quickPicks.isNullOrEmpty() &&
                    dailyMixes.isNullOrEmpty() &&
                    similarRecommendations.isNullOrEmpty() &&
                    recentlyPlayed.isNullOrEmpty() &&
                    keepListening.isNullOrEmpty() &&
                    forgottenFavorites.isNullOrEmpty()
                if (!isLoading && !hasPlayHistory && tasteShelvesEmpty) {
                    item(key = "aura_home_cold_empty", contentType = "aura_home_cold_empty") {
                        Column(
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .padding(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter, vertical = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(AuraPalette.SurfaceFill)
                                    .border(1.dp, AuraPalette.SurfaceLine, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                AuraIconGlyph(
                                    icon = AuraIcons.Music,
                                    contentDescription = null,
                                    size = 28.dp,
                                    tint = AuraPalette.Teal,
                                )
                            }
                            Text(
                                text = stringResource(R.string.home_cold_empty_title),
                                // Row 1055: BitChord's empty-feed message (Common.kt `MessageState`, bodyLarge).
                                style = if (phoneBitChord) androidx.compose.material3.MaterialTheme.typography.bodyLarge else AuraType.ContentSection,
                                color = AuraPalette.OnGround,
                            )
                            Text(
                                text = stringResource(R.string.home_cold_empty_hint),
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGroundMuted,
                                modifier = Modifier.auraReadableWidth(),
                            )
                        }
                    }
                }

                homeSections.forEach { section ->
                    if (section == videosAnchor) musicVideosShelf()
                    // «Estado de ánimo y géneros» closes Inicio: the discovery shelves with no section of their kind go before it.
                    // Row 1031: in the new design it follows the lead shelf (BitChord's Find Your Mood), so they go last.
                    if (discoveryOn && section == HomeSection.MoodAndGenres && !newHome) {
                        auraDiscoveryHomeItems(null, discoveryAnchors, discoveryHome, cardScale, discoveryCountry, discoveryActions, discoveryWorking, songPages = newHome)
                    }
                    when (section) {
                        // «Seguir escuchando»: the feed's listen-again shelf, or the albums / artists played lately.
                        HomeSection.KeepListening -> {
                            val listenAgain = feed.keepListeningYt
                            if (listenAgain != null) {
                                item(key = "aura_keep_listening", contentType = "aura_keep_listening") {
                                    AuraHomeShownEffect(homeVisit, listenAgain.map { it.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(if (newHome) R.string.home_bc_listen_again else R.string.keep_listening))
                                        // Row 1055: BitChord's lead shelf (HomeScreen.kt `RecentShelf`): rows, four to a column.
                                        if (phoneBitChord) {
                                            AuraSongPages(itemCount = listenAgain.size, seenIds = listenAgain.map { it.id }) { index ->
                                                val item = listenAgain[index]
                                                val visual = auraTypeVisual(item)
                                                AuraSongRow(
                                                    title = item.title,
                                                    subtitle = if (item is ArtistItem) {
                                                        iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item)
                                                    } else auraYtSubtitle(item),
                                                    thumbnailUrl = item.thumbnail,
                                                    seed = item.id,
                                                    artworkShape = visual.shape,
                                                    artworkRatio = visual.ratio,
                                                    artworkSize = auraBitChordLeadArtSize(visual),
                                                    artworkModifier = if (item is AlbumItem) Modifier.auraSharedAlbumCoverElement(item.id) else Modifier,
                                                    typeChip = visual.label.takeIf { visual.badgeShowsLabel },
                                                    generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },
                                                    listArt = item is PlaylistItem,
                                                    isActive = item.id == mediaMetadata?.id || item.id == mediaMetadata?.album?.id,
                                                    isPlaying = isPlaying,
                                                    explicit = item.explicit,
                                                    onClick = { openYtItem(item) },
                                                    onLongClick = { ytItemMenu(item) },
                                                    onMenuClick = { ytItemMenu(item) },
                                                )
                                            }
                                        } else AuraGroupedYtItemShelves(
                                            items = listenAgain,
                                            cardScale = cardScale,
                                            newHomeScale = newHomeScale,
                                            isPlaying = isPlaying,
                                            activeId = mediaMetadata?.id,
                                            activeAlbumId = mediaMetadata?.album?.id,
                                            onClick = openYtItem,
                                            onLongClick = ytItemMenu,
                                        )
                                    }
                                }
                            } else {
                                feed.keepListeningLocal?.let { items ->
                                    item(key = "aura_keep_listening", contentType = "aura_keep_listening") {
                                        AuraHomeShownEffect(homeVisit, items.map { it.id })
                                        val klTitle = stringResource(if (newHome) R.string.home_bc_listen_again else R.string.keep_listening)
                                        Column(Modifier.animateItem()) {
                                            // Albums, playlists and artists only (no single songs): nothing to «play all».
                                            AuraSectionHeader(title = klTitle)
                                            val klGroups = remember(items) {
                                                items.groupedByAuraKind { auraContentKind(it) }
                                            }
                                            val showKlLabels = klGroups.size > 1
                                            // Row 1055: BitChord's lead shelf (HomeScreen.kt `RecentShelf`): rows, four to a column.
                                            if (phoneBitChord) {
                                                AuraSongPages(itemCount = items.size, seenIds = items.map { it.id }) { index ->
                                                    val item = items[index]
                                                    val visual = auraTypeVisual(item)
                                                    AuraSongRow(
                                                        title = auraLocalTitle(item),
                                                        subtitle = if (item is Artist) {
                                                            iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item.id, item.artist.name, null)
                                                        } else {
                                                            auraLocalSubtitle(item)
                                                        },
                                                        thumbnailUrl = if (item is Artist) iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist) else auraLocalThumbnail(item),
                                                        seed = item.id,
                                                        artworkShape = visual.shape,
                                                        artworkRatio = visual.ratio,
                                                        artworkSize = auraBitChordLeadArtSize(visual),
                                                        typeChip = visual.label.takeIf { visual.kind == AuraContentKind.Video },
                                                        explicit = (item as? Song)?.song?.explicit == true ||
                                                            (item as? Album)?.album?.explicit == true,
                                                        isActive = item.id == mediaMetadata?.id,
                                                        isPlaying = isPlaying,
                                                        onClick = {
                                                            iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.id) // Row 1678
                                                            when (item) {
                                                                is Song -> playSong(item)
                                                                is Album -> navController.navigateOnce("album/${item.id}")
                                                                is Artist -> navController.navigateOnce("artist/${item.id}")
                                                                else -> Unit
                                                            }
                                                        },
                                                    )
                                                }
                                            } else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                klGroups.forEach { (kind, group) ->
                                                    if (showKlLabels) {
                                                        AuraSectionLabel(
                                                            text = auraTypeLabel(kind).uppercase(),
                                                            modifier = Modifier.padding(
                                                                start = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter,
                                                                end = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter,
                                                                top = 10.dp,
                                                            ),
                                                        )
                                                    }
                                                    AuraShelf {
                                                        items(group, key = { it.id }) { item ->
                                                            val visual = auraTypeVisual(item)
                                                            AuraCoverCard(
                                                                title = auraLocalTitle(item),
                                                                // Row 997: under an artist, its monthly listeners (none: no line).
                                                                subtitle = if (item is Artist) {
                                                                    iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item.id, item.artist.name, null)
                                                                } else {
                                                                    auraLocalSubtitle(item)
                                                                },
                                                                explicit = (item as? Song)?.song?.explicit == true ||
                                                                    (item as? Album)?.album?.explicit == true,
                                                                thumbnailUrl = if (item is Artist) iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist) else auraLocalThumbnail(item),
                                                                seed = item.id,
                                                                width = newHomeScale?.let { auraNewHomeCardWidth(visual.kind, it, homeWidePane) }
                                                                    ?: (visual.shelfWidth * cardScale),
                                                                ratio = visual.ratio,
                                                                shape = visual.shape,
                                                                isActive = item.id == mediaMetadata?.id,
                                                                isPlaying = isPlaying,
                                                                onClick = {
                                                                    iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.id) // Row 1678
                                                                    when (item) {
                                                                        is Song -> playSong(item)
                                                                        is Album -> navController.navigateOnce("album/${item.id}")
                                                                        is Artist -> navController.navigateOnce("artist/${item.id}")
                                                                        else -> Unit
                                                                    }
                                                                },
                                                                badge = if (visual.kind == AuraContentKind.Video) {
                                                                    {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .align(Alignment.TopStart)
                                                                                .padding(8.dp)
                                                                                .clip(AuraShapes.Pill)
                                                                                .background(AuraPalette.Ground.copy(alpha = 0.72f))
                                                                                .padding(horizontal = 7.dp, vertical = 4.dp),
                                                                        ) {
                                                                            Row(
                                                                                verticalAlignment = Alignment.CenterVertically,
                                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                                            ) {
                                                                                AuraIconGlyph(
                                                                                    icon = visual.icon,
                                                                                    contentDescription = visual.label,
                                                                                    size = 11.dp,
                                                                                    tint = AuraPalette.Teal,
                                                                                )
                                                                                Text(
                                                                                    text = visual.label,
                                                                                    style = AuraType.QualityBadge,
                                                                                    color = AuraPalette.Teal,
                                                                                    maxLines = 1,
                                                                                    overflow = AuraDefaultOverflow,
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                } else null,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // «Novedades de tus artistas»: the radar's releases not heard yet; a card opens the release, as in Novedades.
                        HomeSection.NewFromArtists -> {
                            (if (topPickRelease != null) {
                                feed.newFromArtists?.filter { it.id != topPickRelease.id }?.takeIf { it.isNotEmpty() }
                            } else {
                                feed.newFromArtists
                            })?.let { releases ->
                                item(key = "aura_new_from_artists", contentType = "aura_new_from_artists") {
                                    AuraHomeShownEffect(homeVisit, releases.map { it.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(R.string.home_new_from_artists))
                                        AuraShelf {
                                            items(releases, key = { it.id }) { album ->
                                                AuraTypedYtCoverCard(
                                                    item = album,
                                                    cardScale = cardScale,
                                                    isActive = album.id == mediaMetadata?.album?.id,
                                                    isPlaying = isPlaying,
                                                    onClick = { openYtItem(album) },
                                                    onLongClick = { ytItemMenu(album) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // «Tus mixes»: the feed's mixes shelf, or up to three local mixes (the daily mixes and the genre mix).
                        HomeSection.Mixes -> {
                            // Row 1054: a mix the Top Picks row shows as a card is not repeated here (row 928).
                            val topPickMixIds = AuraTopPicksSource.mixIds(topPicksExtras)
                            val feedMixes = if (topPickMixIds.isEmpty()) feed.mixesYt else feed.mixesYt?.filter { it.id !in topPickMixIds }?.takeIf { it.isNotEmpty() }
                            if (feedMixes != null) {
                                item(key = "aura_mixes", contentType = "aura_mixes") {
                                    AuraHomeShownEffect(homeVisit, feedMixes.map { it.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(if (newHome) R.string.home_bc_mixed_for_you else R.string.home_your_mixes))
                                        AuraGroupedYtItemShelves(
                                            items = feedMixes,
                                            cardScale = cardScale,
                                            newHomeScale = newHomeScale,
                                            isPlaying = isPlaying,
                                            activeId = mediaMetadata?.id,
                                            activeAlbumId = mediaMetadata?.album?.id,
                                            onClick = openYtItem,
                                            onLongClick = ytItemMenu,
                                        )
                                    }
                                }
                            } else {
                                feed.localMixes.forEach { localMix ->
                                    val mix = localMix.daily
                                    val genreShelf = localMix.genre
                                    if (mix != null) {
                                        item(key = "aura_daily_mix_${localMix.dailyIndex}", contentType = "aura_daily_mix") {
                                            AuraHomeShownEffect(homeVisit, mix.items.map { it.recommendation.id })
                                            val title = stringResource(R.string.home_daily_mix, localMix.dailyIndex + 1)
                                            val seedLine = stringResource(
                                                R.string.daily_discover_because_you_listen_to,
                                                "${mix.seed.title} • ${mix.seed.artists.joinToString(", ") { it.name }}",
                                            )
                                            Column(Modifier.animateItem()) {
                                                AuraSectionHeader(
                                                    title = title,
                                                    label = seedLine,
                                                    onPlayAll = {
                                                        auraPlayAllYtSongs(playerConnection, title, mix.items.map { it.recommendation })
                                                    },
                                                )
                                                val mixSongs = mix.items.map { it.recommendation }.filterIsInstance<SongItem>()
                                                if (newHome && mixSongs.size == mix.items.size) {
                                                    AuraSongPages(itemCount = mixSongs.size, seenIds = mixSongs.map { it.id }) { index ->
                                                        val yt = mixSongs[index]
                                                        AuraSongRow(
                                                            title = yt.title,
                                                            subtitle = yt.artists.joinToString { it.name },
                                                            thumbnailUrl = yt.thumbnail,
                                                            seed = yt.id,
                                                            isActive = yt.id == mediaMetadata?.id,
                                                            isPlaying = isPlaying,
                                                            explicit = yt.explicit,
                                                            onClick = {
                                                                playerConnection.playQueue(
                                                                    YouTubeQueue(yt.endpoint ?: WatchEndpoint(videoId = yt.id), yt.toMediaMetadata()),
                                                                )
                                                            },
                                                            onLongClick = if (perfOn) null else ({ ytItemMenu(yt) }),
                                                            onMenuClick = { ytItemMenu(yt) },
                                                        )
                                                    }
                                                } else AuraShelf {
                                                    items(mix.items, key = { it.recommendation.id }) { entry ->
                                                        val yt = entry.recommendation
                                                        AuraTypedYtCoverCard(
                                                            item = yt,
                                                            cardScale = cardScale,
                                                            isActive = yt.id == mediaMetadata?.id ||
                                                                yt.id == mediaMetadata?.album?.id,
                                                            isPlaying = isPlaying,
                                                            onClick = {
                                                                when (yt) {
                                                                    is SongItem -> {
                                                                        playerConnection.playQueue(
                                                                            YouTubeQueue(
                                                                                yt.endpoint
                                                                                    ?: WatchEndpoint(videoId = yt.id),
                                                                                yt.toMediaMetadata(),
                                                                            ),
                                                                        )
                                                                    }
                                                                    else -> openYtItem(yt)
                                                                }
                                                            },
                                                            onLongClick = if (perfOn) null else ({ ytItemMenu(yt) }),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else if (genreShelf != null) {
                                        item(key = "aura_genre_mix", contentType = "aura_genre_mix") {
                                            AuraHomeShownEffect(homeVisit, genreShelf.songs.map { it.id })
                                            val mix = genreShelf
                                            val mixTitle = stringResource(R.string.home_genre_mix, mix.genre)
                                            Column(Modifier.animateItem()) {
                                                AuraSectionHeader(
                                                    title = mixTitle,
                                                    onPlayAll = { playAllSongs(mixTitle, mix.songs) },
                                                )
                                                if (newHome) {
                                                    AuraHomeLocalSongPages(
                                                        songs = mix.songs.distinctBy { it.id },
                                                        activeId = mediaMetadata?.id,
                                                        isPlaying = isPlaying,
                                                        onClick = playSong,
                                                        onLongClick = songMenu,
                                                    )
                                                } else AuraShelf {
                                                    items(mix.songs.distinctBy { it.id }, key = { it.id }) { song ->
                                                        AuraSongShelfCard(
                                                            song = song,
                                                            cardScale = cardScale,
                                                            isActive = song.id == mediaMetadata?.id,
                                                            isPlaying = isPlaying,
                                                            onClick = { playSong(song) },
                                                            onLongClick = { songMenu(song) },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Owner 2026-12-08: the season's playlists; a tap plays the list at once, a long press opens its usual menu.
                        HomeSection.Seasonal -> {
                            val lists = feed.seasonal
                            val season = seasonalShelf?.season
                            if (lists != null && season != null) {
                                item(key = "aura_seasonal", contentType = "aura_seasonal") {
                                    AuraHomeShownEffect(homeVisit, lists.map { it.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(auraSeasonTitle(season)))
                                        AuraGroupedYtItemShelves(
                                            items = lists,
                                            cardScale = cardScale,
                                            newHomeScale = newHomeScale,
                                            isPlaying = isPlaying,
                                            activeId = mediaMetadata?.id,
                                            activeAlbumId = mediaMetadata?.album?.id,
                                            onClick = playSeasonalList,
                                            onLongClick = ytItemMenu,
                                        )
                                    }
                                }
                            }
                        }

                        // «Descubre»: up to two other feed shelves, or up to two «Similares a…» rows.
                        HomeSection.Discover -> {
                            if (feed.discoverYt.isNotEmpty()) {
                                item(key = "aura_discover", contentType = "aura_discover") {
                                    AuraHomeShownEffect(homeVisit, feed.discoverYt.flatten().map { it.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(R.string.home_discover))
                                        feed.discoverYt.forEach { shelf ->
                                            AuraGroupedYtItemShelves(
                                                items = shelf,
                                                cardScale = cardScale,
                                                newHomeScale = newHomeScale,
                                                isPlaying = isPlaying,
                                                activeId = mediaMetadata?.id,
                                                activeAlbumId = mediaMetadata?.album?.id,
                                                onClick = openYtItem,
                                                onLongClick = ytItemMenu,
                                            )
                                        }
                                    }
                                }
                            } else {
                                feed.discoverLocal.forEachIndexed { index, recommendation ->
                                    item(key = "aura_similar_$index", contentType = "aura_similar") {
                                        AuraHomeShownEffect(homeVisit, recommendation.items.map { it.id })
                                        // Only offer a destination that exists — a song with no album falls
                                        // back to its artist; with neither, the header is not clickable.
                                        val similarDest: String? = when (val t = recommendation.title) {
                                            is Song -> t.album?.id?.let { "album/$it" }
                                                ?: t.artists.firstOrNull()?.id?.let { "artist/$it" }

                                            is Album -> "album/${t.id}"
                                            is Artist -> "artist/${t.id}"
                                            is Playlist -> null
                                        }
                                        Column(Modifier.animateItem()) {
                                            AuraSectionHeader(
                                                // Row 1031: BitChord's «Similar a …» in the new design.
                                                title = if (newHome) {
                                                    stringResource(R.string.home_bc_similar_to, recommendation.title.title)
                                                } else stringResource(R.string.similar_to),
                                                label = if (newHome) null else recommendation.title.title,
                                                onClick = similarDest?.let { d -> { navController.navigate(d) } },
                                                onPlayAll = {
                                                    auraPlayAllYtSongs(playerConnection, recommendation.title.title, recommendation.items)
                                                },
                                                leading = {
                                                    AuraCover(
                                                        thumbnailUrl = recommendation.title.thumbnailUrl,
                                                        size = 34.dp,
                                                        seed = recommendation.title.id,
                                                        shape = if (recommendation.title is Artist) CircleShape
                                                        else AuraShapes.Artwork,
                                                    )
                                                },
                                            )
                                            AuraGroupedYtItemShelves(
                                                items = recommendation.items,
                                                cardScale = cardScale,
                                                newHomeScale = newHomeScale,
                                                isPlaying = isPlaying,
                                                activeId = mediaMetadata?.id,
                                                activeAlbumId = mediaMetadata?.album?.id,
                                                onClick = openYtItem,
                                                onLongClick = ytItemMenu,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Row 1679: the time-of-day mix under its day's name, when the hero did not take it.
                        HomeSection.DayMix -> {
                            feed.dayMix?.let { songs ->
                                item(key = "aura_day_mix", contentType = "aura_day_mix") {
                                    AuraHomeShownEffect(homeVisit, songs.map { it.id })
                                    val dayMixTitle = auraDayMixTitle(timeOfDayMix, feed.dayMixLabel)
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = dayMixTitle,
                                            onPlayAll = { playAllSongs(dayMixTitle, songs) },
                                        )
                                        if (newHome) {
                                            AuraHomeLocalSongPages(
                                                songs = songs,
                                                activeId = mediaMetadata?.id,
                                                isPlaying = isPlaying,
                                                onClick = playSong,
                                                onLongClick = songMenu,
                                            )
                                        } else AuraShelf {
                                            items(songs, key = { it.id }) { song ->
                                                AuraSongShelfCard(
                                                    song = song,
                                                    cardScale = cardScale,
                                                    isActive = song.id == mediaMetadata?.id,
                                                    isPlaying = isPlaying,
                                                    onClick = { playSong(song) },
                                                    onLongClick = { songMenu(song) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HomeSection.ForgottenFavorites -> {
                            feed.forgotten?.let { favorites ->
                                item(key = "aura_forgotten_favorites", contentType = "aura_forgotten_favorites") {
                                    AuraHomeShownEffect(homeVisit, favorites.map { it.id })
                                    val title = stringResource(R.string.forgotten_favorites)
                                    val distinctFavorites = remember(favorites) { favorites.distinctBy { it.id } }
                                    val visibleFavorites = if (forgottenExpanded) {
                                        distinctFavorites
                                    } else {
                                        distinctFavorites.take(8)
                                    }
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = title,
                                            onClick = if (distinctFavorites.size > 8) {
                                                { forgottenExpanded = !forgottenExpanded }
                                            } else {
                                                null
                                            },
                                            onPlayAll = { playAllSongs(title, favorites) },
                                            // Row 1031 (review): open, the new design's heading says «Ver menos», not «Ver todo».
                                            actionLabel = if (forgottenExpanded) stringResource(R.string.novedades_see_less) else null,
                                        )
                                        val songRows = visibleFavorites
                                        val songRow: @Composable (Int) -> Unit = { index ->
                                            val originalSong = songRows[index]
                                            val song by remember(originalSong.id) { database.song(originalSong.id) }
                                                .collectAsState(initial = originalSong)
                                            val current = song ?: originalSong
                                            AuraSongRow(
                                                title = current.song.title,
                                                subtitle = current.artists.joinToString { it.name },
                                                thumbnailUrl = current.song.thumbnailUrl,
                                                seed = current.id,
                                                isActive = current.id == mediaMetadata?.id,
                                                isPlaying = isPlaying,
                                                liked = current.song.liked,
                                                explicit = current.song.explicit,
                                                inLibrary = current.song.inLibrary != null,
                                                downloadId = current.id,
                                                format = current.format,
                                                playedInShuffle = current.song.totalPlayTime > 0L,
                                                swipeMediaItem = current.toMediaItem(),
                                                onClick = { playSong(current) },
                                                onLongClick = { songMenu(current) },
                                                onMenuClick = { songMenu(current) },
                                            )
                                        }
                                        // Owner 2026-12-08: in the new design four rows a page, the rest one swipe away (as an artist's top songs).
                                        if (newHome) {
                                            AuraSongPages(itemCount = songRows.size, seenIds = songRows.map { it.id }, itemContent = songRow)
                                        } else {
                                            AuraRowsInColumns(
                                                count = songRows.size,
                                                // Row 1678 (fresh review): the rows drawn (8 until «Ver todo»), not the whole list.
                                                modifier = rememberAuraHomeSeen(songRows, rows = true) { songRows.map { it.id } }
                                                    .padding(horizontal = AuraSpacing.Gutter, vertical = AuraSpacing.SectionGap),
                                                row = songRow,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // «En repetición» (row 1673; it was «Lo más escuchado este mes», which replaced «Top diario» and «Canciones del momento»).
                        HomeSection.MonthTop -> {
                            feed.monthTop?.let { shown ->
                                item(key = "aura_home_month_top", contentType = "aura_home_month_top") {
                                    AuraHomeShownEffect(homeVisit, shown.map { it.id })
                                    val monthTitle = stringResource(R.string.home_on_repeat)
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = monthTitle,
                                            onPlayAll = { playAllSongs(monthTitle, shown) },
                                        )
                                        val playMonthTop: (Song) -> Unit = { song ->
                                            ActionLog.tap(ActionId.HOME_MONTH_TOP_SONG)
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = monthTitle,
                                                    items = shown.map { it.toMediaItem() },
                                                    startIndex = shown.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                                                ),
                                            )
                                        }
                                        if (newHome) {
                                            AuraHomeLocalSongPages(
                                                songs = shown,
                                                activeId = mediaMetadata?.id,
                                                isPlaying = isPlaying,
                                                onClick = playMonthTop,
                                                onLongClick = songMenu,
                                            )
                                        } else AuraShelf {
                                            items(shown, key = { it.id }) { song ->
                                                AuraSongShelfCard(
                                                    song = song,
                                                    cardScale = cardScale,
                                                    isActive = song.id == mediaMetadata?.id,
                                                    isPlaying = isPlaying,
                                                    onClick = { playMonthTop(song) },
                                                    onLongClick = { songMenu(song) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Row 1680 (owner 2026-12-18, «Cápsula del tiempo»): a tap plays the shelf in its order from that song.
                        HomeSection.OneYearAgo, HomeSection.LastYearFavorites -> {
                            val capsule = if (section == HomeSection.OneYearAgo) feed.oneYearAgo else feed.lastYearFavorites
                            val year = lastYearFavorites?.year
                            if (capsule != null && (section == HomeSection.OneYearAgo || year != null)) {
                                item(key = "aura_capsule_${section.id}", contentType = "aura_capsule") {
                                    AuraHomeShownEffect(homeVisit, capsule.map { it.id })
                                    val capsuleTitle = if (section == HomeSection.OneYearAgo) {
                                        stringResource(R.string.home_one_year_ago)
                                    } else {
                                        stringResource(R.string.home_year_favorites, year ?: 0)
                                    }
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = capsuleTitle,
                                            onPlayAll = { playAllSongs(capsuleTitle, capsule) },
                                        )
                                        val playCapsule: (Song) -> Unit = { song ->
                                            ActionLog.tap(ActionId.HOME_SONG)
                                            playerConnection.playQueue(
                                                ListQueue(
                                                    title = capsuleTitle,
                                                    items = capsule.map { it.toMediaItem() },
                                                    startIndex = capsule.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                                                ),
                                            )
                                        }
                                        if (newHome) {
                                            AuraHomeLocalSongPages(
                                                songs = capsule,
                                                activeId = mediaMetadata?.id,
                                                isPlaying = isPlaying,
                                                onClick = playCapsule,
                                                onLongClick = songMenu,
                                            )
                                        } else AuraShelf {
                                            items(capsule, key = { it.id }) { song ->
                                                AuraSongShelfCard(
                                                    song = song,
                                                    cardScale = cardScale,
                                                    isActive = song.id == mediaMetadata?.id,
                                                    isPlaying = isPlaying,
                                                    onClick = { playCapsule(song) },
                                                    onLongClick = { songMenu(song) },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Tus podcasts (fijados)
                        HomeSection.Podcasts -> {
                            if (pinnedPodcasts.isNotEmpty()) {
                                item(key = "aura_home_podcasts", contentType = "aura_home_podcasts") {
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(R.string.home_your_podcasts))
                                        AuraShelf {
                                            items(pinnedPodcasts, key = { it.id }) { show ->
                                                val visual = auraTypeVisual(AuraContentKind.Podcast)
                                                AuraCoverCard(
                                                    title = show.title,
                                                    thumbnailUrl = show.artworkUrl,
                                                    seed = show.id,
                                                    width = visual.shelfWidth * cardScale,
                                                    ratio = visual.ratio,
                                                    shape = visual.shape,
                                                    onClick = {
                                                        ActionLog.tap(ActionId.HOME_PODCAST)
                                                        navController.navigate(
                                                            "podcasts?feedUrl=" +
                                                                java.net.URLEncoder.encode(show.feedUrl, "UTF-8"),
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HomeSection.AccountPlaylists -> Unit

                        HomeSection.FromTheCommunity -> {
                            feed.community?.let { playlists ->
                                item(key = "aura_community", contentType = "aura_community") {
                                    AuraHomeShownEffect(homeVisit, playlists.map { it.playlist.id })
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(title = stringResource(R.string.from_the_community))
                                        // Row 1678 (fresh review): the lists at least half inside the row count as shown.
                                        val communityState = rememberLazyListState()
                                        LazyRow(
                                            state = communityState,
                                            contentPadding = PaddingValues(horizontal = if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter),
                                            horizontalArrangement = Arrangement.spacedBy(if (newHome) 14.dp else 16.dp),
                                            modifier = Modifier
                                                .padding(top = if (newHome) 0.dp else AuraSpacing.SectionGap, bottom = if (newHome) AURA_BITCHORD_SHELF_BOTTOM else 0.dp)
                                                .then(rememberAuraHomeSeen(communityState, { communityState.isScrollInProgress }) { communityState.auraSeenKeys() })
                                                .tvFocusRestorer(),
                                        ) {
                                            items(playlists, key = { it.playlist.id }) { item ->
                                                CommunityPlaylistCard(
                                                    item = item,
                                                    onClick = {
                                                        ActionLog.tap(ActionId.HOME_COMMUNITY)
                                                        iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.playlist.id) // Row 1678
                                                        navController.navigate(
                                                            "online_playlist/${item.playlist.id.removePrefix("VL")}",
                                                        )
                                                    },
                                                    onSongClick = { song ->
                                                        iad1tya.echo.music.reco.HomeImpressions.tapped(context, item.playlist.id) // Row 1678
                                                        playerConnection.playQueue(
                                                            YouTubeQueue(
                                                                song.endpoint ?: WatchEndpoint(videoId = song.id),
                                                                song.toMediaMetadata(),
                                                            ),
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        is HomeSection.HomePageSection -> {
                            val shelfItems = feed.rawSections[section.index]
                            val sectionData = homePage?.sections?.getOrNull(section.index)
                            if (shelfItems != null && sectionData != null) {
                                item(key = "aura_yt_section_${section.index}", contentType = "aura_yt_section") {
                                    AuraHomeShownEffect(homeVisit, shelfItems.map { it.id })
                                    val sectionSongs = shelfItems.filterIsInstance<SongItem>()
                                    val isSongsOnly = shelfItems.all { it is SongItem }
                                    // Video tracks need the 16:9 typed shelf — not the compact song rows.
                                    val preferVideoShelf = sectionSongs.any { it.isVideoSong }
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = sectionData.title,
                                            label = sectionData.label,
                                            onClick = sectionData.endpoint?.let { endpoint ->
                                                {
                                                    when {
                                                        endpoint.browseId == "FEmusic_moods_and_genres" ->
                                                            navController.navigate("mood_and_genres")

                                                        endpoint.params != null ->
                                                            navController.navigate(
                                                                "youtube_browse/${endpoint.browseId}?params=${endpoint.params}",
                                                            )

                                                        else ->
                                                            navController.navigate("browse/${endpoint.browseId}")
                                                    }
                                                }
                                            },
                                            onPlayAll = if (sectionSongs.isNotEmpty()) {
                                                { auraPlayAllYtSongs(playerConnection, sectionData.title, sectionSongs) }
                                            } else null,
                                        )
                                        if (isSongsOnly && !preferVideoShelf) {
                                            val songRows = sectionSongs.distinctBy { it.id }.take(8)
                                            val songRow: @Composable (Int) -> Unit = { index ->
                                                val song = songRows[index]
                                                val dbSong by remember(song.id) { database.song(song.id) }.collectAsState(initial = null)
                                                AuraSongRow(
                                                    title = song.title,
                                                    subtitle = song.artists.joinToString { it.name },
                                                    thumbnailUrl = song.thumbnail,
                                                    seed = song.id,
                                                    isActive = song.id == mediaMetadata?.id,
                                                    isPlaying = isPlaying,
                                                    explicit = song.explicit,
                                                    playedInShuffle = (dbSong?.song?.totalPlayTime ?: 0L) > 0L,
                                                    onClick = {
                                                        ActionLog.tap(ActionId.HOME_VIDEO_SONG)
                                                        if (song.id == mediaMetadata?.id) {
                                                            playerConnection.togglePlayPause()
                                                        } else {
                                                            playerConnection.playQueue(
                                                                YouTubeQueue.radio(song.toMediaMetadata()),
                                                            )
                                                        }
                                                    },
                                                    onLongClick = { ytItemMenu(song) },
                                                    onMenuClick = { ytItemMenu(song) },
                                                )
                                            }
                                            // Owner 2026-12-08: in the new design four rows a page, the rest one swipe away (as an artist's top songs).
                                            if (newHome) {
                                                AuraSongPages(itemCount = songRows.size, seenIds = songRows.map { it.id }, itemContent = songRow)
                                            } else {
                                                AuraRowsInColumns(
                                                    count = songRows.size,
                                                    // Row 1678 (fresh review): the rows drawn, once on screen.
                                                    modifier = rememberAuraHomeSeen(songRows, rows = true) { songRows.map { it.id } }
                                                        .padding(horizontal = AuraSpacing.Gutter, vertical = AuraSpacing.SectionGap),
                                                    row = songRow,
                                                )
                                            }
                                        } else {
                                            // Mixed artists / videos / albums / songs: group by kind so
                                            // 16:9 and squares never share one grid (owner: desorden + huecos).
                                            AuraGroupedYtItemShelves(
                                                items = shelfItems,
                                                cardScale = cardScale,
                                                newHomeScale = newHomeScale,
                                                isPlaying = isPlaying,
                                                activeId = mediaMetadata?.id,
                                                activeAlbumId = mediaMetadata?.album?.id,
                                                onClick = openYtItem,
                                                onLongClick = ytItemMenu,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HomeSection.MoodAndGenres -> {
                            explorePage?.moodAndGenres?.let { moodAndGenres ->
                                item(key = "aura_mood_and_genres", contentType = "aura_mood_and_genres") {
                                    Column(Modifier.animateItem()) {
                                        AuraSectionHeader(
                                            title = stringResource(if (newHome) R.string.home_bc_find_your_mood else R.string.mood_and_genres),
                                            onClick = { ActionLog.tap(ActionId.HOME_MOODS); navController.navigate("mood_and_genres") },
                                        )
                                        AuraShelf {
                                            items(moodAndGenres, key = { it.title }) {
                                                AuraGenreCoverCard(
                                                    label = it.title,
                                                    width = AuraAlbumShelfWidth * cardScale,
                                                    onClick = {
                                                        ActionLog.tap(ActionId.HOME_MOOD)
                                                        navController.navigate(
                                                            "youtube_browse/${it.endpoint.browseId}?params=${it.endpoint.params}",
                                                        )
                                                    },
                                                    imageUrl = rememberAuraGenreArtUrl(it),
                                                    color = Color(it.stripeColor),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Owner 2026-12-03: the discovery shelves that belong right after this section ([auraDiscoveryAnchors]).
                    if (discoveryOn) {
                        auraDiscoveryHomeItems(section, discoveryAnchors, discoveryHome, cardScale, discoveryCountry, discoveryActions, discoveryWorking, songPages = newHome)
                    }
                }
                if (videosAnchor == null) musicVideosShelf()
                if (discoveryOn && (newHome || HomeSection.MoodAndGenres !in homeSections)) {
                    auraDiscoveryHomeItems(null, discoveryAnchors, discoveryHome, cardScale, discoveryCountry, discoveryActions, discoveryWorking, songPages = newHome)
                }

                // Initial load: shimmer shelves instead of a bare "CARGANDO…" label. Once any
                // section is on screen, pull-to-refresh covers further loads — no cheap footer.
                if (isLoading && homeSections.isEmpty()) {
                    item(key = "aura_home_skeleton", contentType = "aura_home_skeleton") {
                        ShimmerHost(modifier = Modifier.animateItem()) {
                            AuraHomeShelfSkeleton(cardScale = cardScale)
                            AuraHomeShelfSkeleton(cardScale = cardScale)
                            repeat(5) { AuraDetailSkeletonRow() }
                        }
                    }
                }

                } // selectedChip == null — normal home shelves

                item(key = "aura_home_bottom_spacer", contentType = "aura_home_bottom_spacer") {
                    Spacer(
                        Modifier
                            .animateItem()
                            .height(30.dp),
                    )
                }
            }
        } } }

        // No internet + the network home never loaded: offer to continue offline (downloads only).
        if (!isLoading && homePage == null &&
            (!isInternetAvailable(context) || (feedLackedInternetEpoch == networkEpoch && !networkValidated))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind { drawRect(AuraPalette.GroundDrawn) }
                    // Row 1131: the deep ground over the whole panel, as on the page under it.
                    .auraGroundDepthPlate { AuraPalette.GroundDrawn }
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_offline_no_internet),
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                )
                Text(
                    text = stringResource(R.string.home_offline_downloads_hint),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.auraReadableWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        // Drawn at the render's pill height, touched at 48 dp — see the sort chip in
                        // AuraLibraryTabs for the same treatment.
                        .minimumInteractiveComponentSize()
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.PlayButtonGradient)
                        .auraClickableInternal(
                            // With "que se ponga solo" on: this outage only (in memory, it ends by itself when the internet
                            // answers or the network changes); the manual switch is written only with it off.
                            onClick = {
                                if (autoOffline) iad1tya.echo.music.utils.NetworkState.noteLackedInternet(networkEpoch)
                                else offlineModePref = true
                            },
                            contentDescription = stringResource(R.string.home_offline_continue),
                        )
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.home_offline_continue),
                        style = AuraType.Chip,
                        color = AuraPalette.OnAccent,
                    )
                }
            }
            }
        }

        // Row 1031: BitChord's top blur and frosted bar over Inicio (row 1026 components). The big heading owns «Inicio» at
        // rest; the bar's title comes in once the list leaves its top (hidden while the actions are unfolded, so they fit).
        if (newHome) {
            AuraTopFadeBlur(
                hazeState = fadeHaze,
                pageColor = { AuraPalette.PageGroundDrawn },
                // Row 1042: with the hero, full once its own row has scrolled away (not over the whole tall photo).
                topFadeAlpha = rememberAuraHomeHeroTopFade(listState, heroPlan != null, heroChrome, homeChrome.topFadeAlpha),
                modifier = Modifier.align(Alignment.TopCenter),
                phoneDetail = auraDetailTopFadeOn(),
            )
            // Row 1042: while the hero shows, the bar (and its account pill) comes in once the hero's own row has scrolled away.
            AuraHomeHeroBarGate(
                listState = listState,
                hero = heroPlan != null,
                chrome = heroChrome,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                AuraBitChordHomeTopBar(
                    scrolled = homeChrome.scrolled,
                )
            }
        }
    }
}

/**
 * Row 1158: Inicio's ground with the bloom of [trackId]. The ambient bloom is resolved ONCE PER TRACK (AuraBloomCache), never
 * per frame — thermal gate. Read here, in this small scope, a new track recomposes only this ground; [content] is skipped.
 */
@Composable
private fun AuraHomeBloomGround(trackId: () -> String?, content: @Composable BoxScope.() -> Unit) {
    val bloom = rememberAuraBloom(trackId())
    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 1f),
        content = content,
    )
}

// ── The feed of Inicio, deduped top to bottom ─────────────────────────────────────────────────────────────────

/** What the «Para ti» hero shows: the feed's songs grid / local picks / the AI list, the time-of-day mix, or the recents. */
internal enum class AuraHeroKind { FOR_YOU, TIME_OF_DAY, AI, RECENTS }

/** One local mix of «Tus mixes»: a daily mix ([daily], its index for the title) or the genre mix ([genre]). */
internal class AuraLocalMix(
    val daily: iad1tya.echo.music.viewmodels.DailyMix?,
    val dailyIndex: Int,
    val genre: iad1tya.echo.music.models.GenreMix?,
)

/** Every shelf of Inicio after the one «already shown» set: null / empty = not drawn. */
internal class AuraHomeFeed(
    val hero: List<Song>?,
    val heroKind: AuraHeroKind,
    /** The hero is the personalised feed's own song grid (its source name is not shown). */
    val heroFromFeed: Boolean = false,
    val keepListeningYt: List<YTItem>?,
    val keepListeningLocal: List<LocalItem>?,
    val newFromArtists: List<AlbumItem>?,
    val mixesYt: List<YTItem>?,
    val localMixes: List<AuraLocalMix>,
    val discoverYt: List<List<YTItem>>,
    val discoverLocal: List<iad1tya.echo.music.models.SimilarRecommendation>,
    val forgotten: List<Song>?,
    val monthTop: List<Song>?,
    val accountPlaylists: List<PlaylistItem>?,
    val community: List<iad1tya.echo.music.viewmodels.CommunityPlaylistItem>?,
    val rawSections: Map<Int, List<YTItem>>,
    /** The quick access's pins, claimed first: kept so the discovery shelves do not repeat them either ([auraHomeFeedKeys]). */
    val pins: List<YTItem> = emptyList(),
    /** Owner 2026-12-08: the season's playlists ([SeasonalHomeViewModel]). */
    val seasonal: List<PlaylistItem>? = null,
    /** Row 1679: the time-of-day mix as its own shelf, under its day's name. */
    val dayMix: List<Song>? = null,
    /** Row 1679 (fresh review): the names read from the songs the hero / [dayMix] show ([iad1tya.echo.music.reco.DayMixName.named]). */
    val heroDayMixLabel: iad1tya.echo.music.reco.DayMixName.Label? = null,
    val dayMixLabel: iad1tya.echo.music.reco.DayMixName.Label? = null,
    /** Row 1680: «Hace un año escuchabas» and «Tus favoritas de <año pasado>». */
    val oneYearAgo: List<Song>? = null,
    val lastYearFavorites: List<Song>? = null,
)

/** Local mixes «Tus mixes» shows at most (one in perf mode, as the old daily-mix cap). */
private const val AURA_LOCAL_MIXES_MAX = 3

/** Rows «En repetición» shows (row 1673: the whole shelf; it was 12 as «Lo más escuchado este mes»). */
private const val AURA_MONTH_TOP_SHOWN = iad1tya.echo.music.reco.OnRepeat.SIZE

/**
 * Row 1001 (owner 2026-12-06): «El Descubrimiento semanal y Recomendados por IA lo quiero pineado en el Inicio, solo allí» —
 * «Fijadas en Inicio, nada en Biblioteca». The Inicio pins ([pinned], oldest first) with those two lists FIRST (weekly, then
 * AI), each only while its switch is on and it has songs ([weeklyReady], [aiReady]). With «Mostrar accesos fijados» off
 * ([showPinned]) the user's own pins hide but these two stay: they took the place of the two sections Inicio had for them,
 * which that switch never hid. Shared by the Aura Inicio and the TV Inicio. Pure.
 */
internal fun auraHomePins(pinned: List<YTItem>, showPinned: Boolean, weeklyReady: Boolean, aiReady: Boolean): List<YTItem> {
    val lists = listOfNotNull(
        pinned.firstOrNull { it.id == iad1tya.echo.music.reco.WeeklyDiscoveryWorker.PLAYLIST_ID }?.takeIf { weeklyReady },
        pinned.firstOrNull { it.id == AutoRecoPlaylistWorker.PLAYLIST_ID }?.takeIf { aiReady },
    )
    val own = if (showPinned) pinned.filterNot { it.id in iad1tya.echo.music.reco.AuraListHomePin.IDS } else emptyList()
    return lists + own
}

/**
 * «Reproducir todo» of an Inicio shelf of library [songs]: the shelf as its own queue, one row per song. Shared by the Aura
 * Inicio and the TV Inicio.
 */
internal fun auraPlayAllSongs(playerConnection: PlayerConnection, title: String, songs: List<Song>) {
    val items = songs.distinctBy { it.id }.map { it.toMediaItem() }
    if (items.isNotEmpty()) playerConnection.playQueue(ListQueue(title = title, items = items))
}

/**
 * «Reproducir todo» of an Inicio shelf of YouTube [items]: its songs, in order, as their own queue (nothing when it holds
 * none). Shared by the Aura Inicio and the TV Inicio.
 */
internal fun auraPlayAllYtSongs(playerConnection: PlayerConnection, title: String, items: List<YTItem>) {
    val queue = items.filterIsInstance<SongItem>().map { it.toMediaMetadata().toMediaItem() }
    if (queue.isNotEmpty()) playerConnection.playQueue(ListQueue(title = title, items = queue))
}

/**
 * Owner 2026-12-08 («desde que toque la playlist se empieza a reproducir»): a list of the seasonal shelf plays from its first song,
 * its page read by the queue itself. Shared by the Aura Inicio and the TV Inicio.
 */
internal fun auraPlaySeasonalList(playerConnection: PlayerConnection, playlist: PlaylistItem) {
    playerConnection.playQueue(YouTubePlaylistQueue(playlistId = playlist.id, playlistTitle = playlist.title))
}

/** The seasonal shelf's title. Shared by the Aura Inicio and the TV Inicio. */
internal fun auraSeasonTitle(season: SeasonalShelf.Season): Int = when (season) {
    SeasonalShelf.Season.NEW_YEAR -> R.string.home_season_new_year
    SeasonalShelf.Season.WINTER -> R.string.home_season_winter
    SeasonalShelf.Season.VALENTINE -> R.string.home_season_valentine
    SeasonalShelf.Season.HOLY_WEEK -> R.string.home_season_holy_week
    SeasonalShelf.Season.SPRING -> R.string.home_season_spring
    SeasonalShelf.Season.MOTHERS_DAY -> R.string.home_season_mothers_day
    SeasonalShelf.Season.SUMMER -> R.string.home_season_summer
    SeasonalShelf.Season.AUTUMN -> R.string.home_season_autumn
    SeasonalShelf.Season.CHRISTMAS -> R.string.home_season_christmas
}

/**
 * Owner 2026-12-02 («no quiero contenido repetitivo»): Inicio is claimed top to bottom against ONE «already shown» set
 * ([AuraHomeShown]) — first the pinned playlists of the quick access, then the hero, then each section in [sections] order.
 * Each id appears once; a shelf left with fewer than three items is hidden, never refilled with what was already shown.
 * The feed's shelves go first and the local ones are their fallback. The user's own collections (pins, account playlists)
 * are deduped but never hidden for their size. Pure list work: no I/O, no clock.
 *
 * [tasteDiscoverOnly] (AuraHomeMode.TASTE / «Solo mi gusto»): «Descubre» skips YouTube Music's leftover shelves and keeps
 * only the taste fallback («Similares a…»), so trends/community noise never fills that section when hybrid is off.
 */
internal fun buildAuraHomeFeed(
    sections: List<HomeSection>,
    pins: List<YTItem>,
    ytm: iad1tya.echo.music.viewmodels.YtmHomeShelves?,
    quickPicks: List<Song>?,
    timeOfDayMix: iad1tya.echo.music.viewmodels.TimeOfDayMix?,
    aiHeroSongs: List<Song>?,
    recents: List<Song>?,
    keepListening: List<LocalItem>?,
    newFromArtists: List<AlbumItem>?,
    dailyMixes: List<iad1tya.echo.music.viewmodels.DailyMix>?,
    genreMix: iad1tya.echo.music.models.GenreMix?,
    similar: List<iad1tya.echo.music.models.SimilarRecommendation>?,
    forgotten: List<Song>?,
    monthTop: List<Song>,
    accountPlaylists: List<PlaylistItem>?,
    community: List<iad1tya.echo.music.viewmodels.CommunityPlaylistItem>?,
    homePageSections: List<com.music.innertube.pages.HomePage.Section>?,
    perfOn: Boolean,
    seasonal: List<PlaylistItem>? = null,
    tasteDiscoverOnly: Boolean = false,
    /** Row 1678: shown often and never touched ([iad1tya.echo.music.reco.HomeImpressions]): last in their shelf, never hidden. */
    sunk: Set<String> = emptySet(),
    /** Row 1680: the time capsule's two shelves. */
    oneYearAgo: List<Song>? = null,
    lastYearFavorites: List<Song>? = null,
): AuraHomeFeed {
    val shown = iad1tya.echo.music.viewmodels.AuraHomeShown()
    shown.sunk = sunk
    shown.markAll(pins.map { it.id })

    // Row 1679 (fresh review): the mix as a shelf shows it — what is not on Inicio yet, named from those songs (only Christian ones
    // under «alabanza»), then claimed as before.
    // Fresh review 2: once the hero or the shelf shows the mix, it is not shown again (under «alabanza» only the Christian songs are
    // claimed, so the rest must not make a second shelf of the same day and part of the day).
    var dayMixClaimed = false
    fun claimDayMix(): iad1tya.echo.music.reco.DayMixName.Named<Song>? {
        if (dayMixClaimed) return null
        val mix = timeOfDayMix ?: return null
        val named = iad1tya.echo.music.reco.DayMixName.named(mix.slot, mix.songs.filter { it.id !in shown }.distinctBy { it.id }) { it.id }
        return shown.claim(named.songs) { it.id }?.let { dayMixClaimed = true; iad1tya.echo.music.reco.DayMixName.Named(named.label, it) }
    }

    var heroKind = AuraHeroKind.FOR_YOU
    var heroDayMix: iad1tya.echo.music.reco.DayMixName.Named<Song>? = null
    val heroFeed = shown.claim(ytm?.forYou) { it.id }
    val hero = heroFeed
        ?: shown.claim(quickPicks) { it.id }
        ?: claimDayMix()?.also { heroKind = AuraHeroKind.TIME_OF_DAY; heroDayMix = it }?.songs
        ?: shown.claim(aiHeroSongs) { it.id }?.also { heroKind = AuraHeroKind.AI }
        // Row 405: Inicio never opens without its hero, so the last resort shows even one or two recent songs.
        ?: shown.claim(recents, min = 1) { it.id }?.also { heroKind = AuraHeroKind.RECENTS }

    var keepYt: List<YTItem>? = null
    var keepLocal: List<LocalItem>? = null
    var newReleases: List<AlbumItem>? = null
    var mixesYt: List<YTItem>? = null
    val localMixes = ArrayList<AuraLocalMix>()
    val discoverYt = ArrayList<List<YTItem>>()
    val discoverLocal = ArrayList<iad1tya.echo.music.models.SimilarRecommendation>()
    var forgottenShown: List<Song>? = null
    var monthTopShown: List<Song>? = null
    var accountShown: List<PlaylistItem>? = null
    var communityShown: List<iad1tya.echo.music.viewmodels.CommunityPlaylistItem>? = null
    var seasonalShown: List<PlaylistItem>? = null
    var dayMixShown: iad1tya.echo.music.reco.DayMixName.Named<Song>? = null
    var oneYearAgoShown: List<Song>? = null
    var lastYearShown: List<Song>? = null
    val raw = HashMap<Int, List<YTItem>>()

    for (section in sections) {
        when (section) {
            HomeSection.KeepListening -> {
                keepYt = shown.claim(ytm?.listenAgain) { it.id }
                if (keepYt == null) keepLocal = shown.claim(keepListening?.filter { it !is Song }) { it.id }
            }
            // Owner 2026-12-02: a single new release of an artist the user follows is still shown (min 1).
            HomeSection.NewFromArtists -> newReleases = shown.claim(newFromArtists, min = 1) { it.id }
            HomeSection.Mixes -> {
                mixesYt = shown.claim(ytm?.mixes) { it.id }
                if (mixesYt == null) {
                    val cap = if (perfOn) 1 else AURA_LOCAL_MIXES_MAX
                    dailyMixes.orEmpty().forEachIndexed { i, mix ->
                        if (localMixes.size >= cap) return@forEachIndexed
                        shown.claim(mix.items) { it.recommendation.id }
                            ?.let { localMixes += AuraLocalMix(mix.copy(items = it), i, null) }
                    }
                    if (genreMix != null && localMixes.size < cap) {
                        shown.claim(genreMix.songs) { it.id }
                            ?.let { localMixes += AuraLocalMix(null, 0, genreMix.copy(songs = it)) }
                    }
                }
            }
            // Claimed after every other shelf (below): it arrives late, and must not take lists from a shelf already on screen.
            HomeSection.Seasonal -> Unit
            // Row 1679: what the hero did not take of the time-of-day mix (all of it is already shown when the mix is the hero).
            HomeSection.DayMix -> dayMixShown = claimDayMix()
            HomeSection.Discover -> {
                if (!tasteDiscoverOnly) {
                    ytm?.discover.orEmpty().forEach { shelf -> shown.claim(shelf) { it.id }?.let { discoverYt += it } }
                }
                if (discoverYt.isEmpty()) {
                    similar.orEmpty().forEach { rec ->
                        if (discoverLocal.size >= iad1tya.echo.music.viewmodels.YTM_DISCOVER_MAX) return@forEach
                        shown.claim(rec.items) { it.id }?.let { discoverLocal += rec.copy(items = it) }
                    }
                }
            }
            HomeSection.ForgottenFavorites -> forgottenShown = shown.claim(forgotten) { it.id }
            HomeSection.MonthTop -> monthTopShown = shown.claim(monthTop, limit = AURA_MONTH_TOP_SHOWN) { it.id }
            HomeSection.OneYearAgo -> oneYearAgoShown = shown.claim(oneYearAgo) { it.id }
            HomeSection.LastYearFavorites -> lastYearShown = shown.claim(lastYearFavorites) { it.id }
            HomeSection.Podcasts -> Unit
            HomeSection.AccountPlaylists -> accountShown = shown.claim(accountPlaylists, min = 1) { it.id }
            HomeSection.FromTheCommunity -> communityShown = shown.claim(community) { it.playlist.id }
            is HomeSection.HomePageSection -> homePageSections?.getOrNull(section.index)
                ?.let { s -> shown.claim(s.items) { it.id } }
                ?.let { raw[section.index] = it }
            HomeSection.MoodAndGenres -> Unit
        }
    }
    if (HomeSection.Seasonal in sections) seasonalShown = shown.claim(seasonal) { it.id }
    return AuraHomeFeed(
        hero = hero,
        heroKind = heroKind,
        heroFromFeed = heroFeed != null,
        keepListeningYt = keepYt,
        keepListeningLocal = keepLocal,
        newFromArtists = newReleases,
        mixesYt = mixesYt,
        localMixes = localMixes,
        discoverYt = discoverYt,
        discoverLocal = discoverLocal,
        forgotten = forgottenShown,
        monthTop = monthTopShown,
        accountPlaylists = accountShown,
        community = communityShown,
        rawSections = raw,
        pins = pins,
        seasonal = seasonalShown,
        dayMix = dayMixShown?.songs,
        heroDayMixLabel = heroDayMix?.label,
        dayMixLabel = dayMixShown?.label,
        oneYearAgo = oneYearAgoShown,
        lastYearFavorites = lastYearShown,
    )
}

/**
 * Row 1679 (owner 2026-12-18, «Mixes del día con nombre»): «Viernes por la noche: dembow», «Domingo por la mañana: alabanza en calma»,
 * or just «Viernes por la noche» when no style is clear; with too few plays in the slot, the old «Mix de la mañana / tarde / noche».
 */
@Composable
internal fun auraDayMixTitle(
    mix: iad1tya.echo.music.viewmodels.TimeOfDayMix?,
    /** Fresh review: read from the songs the shelf shows ([AuraHomeFeed.heroDayMixLabel], [AuraHomeFeed.dayMixLabel]). */
    label: iad1tya.echo.music.reco.DayMixName.Label?,
): String {
    if (label == null) return stringResource(
        when (mix?.bucket) {
            0 -> R.string.home_mix_morning
            1 -> R.string.home_mix_afternoon
            else -> R.string.home_mix_night
        },
    )
    val locale = java.util.Locale.getDefault()
    val weekday = label.day.getDisplayName(java.time.format.TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) }
    val slot = stringResource(
        when (label.part) {
            iad1tya.echo.music.reco.DayMixName.Part.MORNING -> R.string.home_day_mix_morning
            iad1tya.echo.music.reco.DayMixName.Part.AFTERNOON -> R.string.home_day_mix_afternoon
            iad1tya.echo.music.reco.DayMixName.Part.NIGHT -> R.string.home_day_mix_night
            iad1tya.echo.music.reco.DayMixName.Part.LATE_NIGHT -> R.string.home_day_mix_late_night
        },
        weekday,
    )
    val word = when {
        label.praise -> stringResource(R.string.home_day_mix_praise)
        label.style != null -> iad1tya.echo.music.reco.MusicStyle.displayName(label.style)
        else -> return slot
    }
    return stringResource(R.string.home_day_mix_named, slot, if (label.calm) stringResource(R.string.home_day_mix_calm, word) else word)
}

/**
 * Row 1678: the items a counted shelf of Inicio holds, registered once per [visit] (never per frame). Fresh review: they count as
 * shown only once the shelf reports them on screen ([rememberAuraHomeSeen]), not all of them when the shelf is composed.
 */
@Composable
internal fun AuraHomeShownEffect(visit: Int, ids: List<String>) {
    val seen = LocalAuraHomeSeen.current
    LaunchedEffect(visit, ids, seen) { seen?.countable(ids) }
}

/**
 * Row 1678 (fresh review): what Inicio really showed in one visit. An id a counted shelf holds ([AuraHomeShownEffect]) counts once a
 * shelf reports it on screen ([rememberAuraHomeSeen]); both sets live in memory for the visit and each id is handed once to
 * [iad1tya.echo.music.reco.HomeImpressions], which writes once, [iad1tya.echo.music.reco.HomeImpressions.WRITE_DELAY_MS] after the
 * last change. Main thread only.
 */
internal class AuraHomeSeenSink(private val context: android.content.Context, val outerScrolling: () -> Boolean) {
    /** Fresh review 2: bumped when Inicio's layout moves without a scroll (a new feed, the TV hero folding); shelves look again. */
    var layoutEpoch by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun layoutChanged() {
        layoutEpoch++
    }

    private val countable = HashSet<String>()
    private val seen = HashSet<String>()
    private val counted = HashSet<String>()

    fun countable(ids: Collection<String>) {
        if (countable.addAll(ids)) flush()
    }

    fun seen(ids: Collection<String>) {
        if (seen.addAll(ids)) flush()
    }

    private fun flush() {
        val fresh = iad1tya.echo.music.reco.HomeImpressions.toCount(countable, seen, counted)
        if (fresh.isEmpty()) return
        counted += fresh
        iad1tya.echo.music.reco.HomeImpressions.shown(context, fresh)
    }
}

/** Row 1678 (fresh review): the visit's [AuraHomeSeenSink] on Inicio (phone and TV); null anywhere else, where shelves report nothing. */
internal val LocalAuraHomeSeen = androidx.compose.runtime.compositionLocalOf<AuraHomeSeenSink?> { null }

/** Where a shelf sits: its live coordinates in a plain field (never a state written per frame), and once, that it was placed. */
private class AuraHomeSeenPlace {
    var coords: androidx.compose.ui.layout.LayoutCoordinates? = null
    var placed by mutableStateOf(false)
}

/**
 * Row 1678 (fresh review): the modifier of an Inicio shelf that reports what it really shows. [visibleIds] (the items at least half
 * inside the shelf, [iad1tya.echo.music.reco.HomeImpressions.mostlyVisible]) is read only once nothing scrolls (neither Inicio nor the
 * shelf, [scrolling]) and while the shelf itself is at least half on screen, so the cards off to the side and a shelf Inicio only
 * prepared below the fold never count. Nothing per frame: it reads again when a scroll stops or what the shelf lays out changes
 * ([key]: its content). Outside Inicio it is a plain [Modifier].
 */
@Composable
internal fun rememberAuraHomeSeen(
    key: Any?,
    scrolling: () -> Boolean = { false },
    /** Fresh review 2: a block of song rows ([AuraRowsInColumns]): only its rows on screen count, not the whole block. */
    rows: Boolean = false,
    visibleIds: () -> List<String>,
): Modifier {
    val sink = LocalAuraHomeSeen.current ?: return Modifier
    val place = remember { AuraHomeSeenPlace() }
    // The block's outer width from which AuraRowsInColumns lays two columns (its gutters are inside this modifier).
    val density = androidx.compose.ui.platform.LocalDensity.current
    val twoColumnsPx = with(density) { (AURA_ROWS_TWO_COLUMNS_MIN_WIDTH + AuraSpacing.Gutter * 2).toPx() }
    // The rows block's own vertical padding (it comes after this modifier), outside every row's band.
    val rowsPadPx = with(density) { AuraSpacing.SectionGap.toPx() }
    LaunchedEffect(sink, key) {
        // Fresh review 2: read once things settle — after a scroll stops, the shelf's own layout changes, or Inicio moves without a
        // scroll ([AuraHomeSeenSink.layoutEpoch]); a new change cancels the pending look. Never per frame.
        snapshotFlow {
            if (!place.placed || sink.outerScrolling() || scrolling()) {
                null
            } else {
                // The epoch travels with the ids: a move alone (same ids) must still emit (snapshotFlow drops equal values).
                sink.layoutEpoch to visibleIds()
            }
        }.collectLatest { look ->
            val ids = look?.second
            if (ids.isNullOrEmpty()) return@collectLatest
            kotlinx.coroutines.delay(AURA_HOME_SEEN_SETTLE_MS)
            val coords = place.coords ?: return@collectLatest
            val onScreen = when {
                rows -> coords.auraVisibleRowIds(ids, twoColumnsPx, rowsPadPx)
                coords.auraHalfOnScreen() -> ids
                else -> emptyList()
            }
            if (onScreen.isNotEmpty()) sink.seen(onScreen)
        }
    }
    return remember(place) {
        Modifier.onPlaced {
            place.coords = it
            if (!place.placed) place.placed = true
        }
    }
}

/** Fresh review 2: how long a shelf waits after a change before it looks (the TV hero folds in TV_FOCUS_ENTER_MS = 300 ms). */
private const val AURA_HOME_SEEN_SETTLE_MS = 500L

/** Fresh review 2: of [ids] (one per row of an [AuraRowsInColumns] block, in order), those whose row is at least half on screen. */
private fun androidx.compose.ui.layout.LayoutCoordinates.auraVisibleRowIds(ids: List<String>, twoColumnsPx: Float, padPx: Float): List<String> {
    if (!isAttached || size.height <= 0) return emptyList()
    val bounds = boundsInWindow()
    if (bounds.width <= 0f || bounds.height <= 0f) return emptyList()
    val columns = if (size.width >= twoColumnsPx) 2 else 1
    return iad1tya.echo.music.reco.HomeImpressions.visibleRowIndexes(
        ids.size, columns, positionInWindow().y + padPx, size.height - 2 * padPx, bounds.top, bounds.bottom,
    ).mapNotNull { ids.getOrNull(it) }
}

/** At least half of this layout's height inside the window, after its parents' clips (Inicio's list). */
private fun androidx.compose.ui.layout.LayoutCoordinates.auraHalfOnScreen(): Boolean {
    if (!isAttached || size.height <= 0) return false
    val bounds = boundsInWindow()
    return bounds.width > 0f && bounds.height * 2 >= size.height
}

private fun androidx.compose.foundation.lazy.LazyListState.auraSeenItems(): List<androidx.compose.foundation.lazy.LazyListItemInfo> {
    val info = layoutInfo
    return info.visibleItemsInfo.filter {
        iad1tya.echo.music.reco.HomeImpressions.mostlyVisible(it.offset, it.size, info.viewportStartOffset, info.viewportEndOffset)
    }
}

/** Row 1678 (fresh review): the String keys (Inicio's shelves key their cards by id) of the items at least half inside this row. */
internal fun androidx.compose.foundation.lazy.LazyListState.auraSeenKeys(): List<String> = auraSeenItems().mapNotNull { it.key as? String }

/** Row 1678 (fresh review): the indexes of the items at least half inside this row (its pages or columns of song rows). */
internal fun androidx.compose.foundation.lazy.LazyListState.auraSeenIndexes(): List<Int> = auraSeenItems().map { it.index }

/** Row 1678 (fresh review): [auraSeenKeys] of a sideways grid (the two-row shelves). */
internal fun androidx.compose.foundation.lazy.grid.LazyGridState.auraSeenKeys(): List<String> {
    val info = layoutInfo
    return info.visibleItemsInfo.filter {
        iad1tya.echo.music.reco.HomeImpressions.mostlyVisible(it.offset.x, it.size.width, info.viewportStartOffset, info.viewportEndOffset)
    }.mapNotNull { it.key as? String }
}

// ── Home-local pieces ─────────────────────────────────────────────────────────────────────────────

/**
 * Mixed YT shelves (Similar / Home sections): group by kind so videos, songs, albums and artists
 * never share one DoubleRow grid — mixed cell heights left huge empty gaps between cards.
 */
@Composable
internal fun AuraGroupedYtItemShelves(
    items: List<YTItem>,
    cardScale: Float,
    isPlaying: Boolean,
    activeId: String?,
    activeAlbumId: String?,
    onClick: (YTItem) -> Unit,
    onLongClick: (YTItem) -> Unit,
    modifier: Modifier = Modifier,
    /** Row 348: the ▶ on an album's cover (see [AuraCoverCard.onPlay]). Null = none, as Inicio. */
    onPlay: ((AlbumItem) -> Unit)? = null,
    /**
     * Owner 2026-12-08: the new Inicio's scale ([auraNewHomeCardWidth]); null = the previous design. With it every card has its
     * fixed size, every shelf is one row, and songs are pages of four rows that slide sideways ([AuraSongPages]).
     */
    newHomeScale: Float? = null,
) {
    val groups = remember(items) { items.groupedByAuraKind { auraContentKind(it) } }
    val showGroupLabels = groups.size > 1
    // Row 1133: the sizing rule's card width on a wide pane of the new design (0 = phone sizes).
    val widePane = auraWideSizingPaneDp()
    BoxWithConstraints(modifier = modifier) {
    val paneWidth = maxWidth
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        groups.forEach { (kind, group) ->
            if (group.isEmpty()) return@forEach
            if (showGroupLabels) {
                // Row 1031: on the new design's Inicio, on BitChord's 16 dp gutter like its shelves.
                val labelGutter = if (LocalAuraBitChordHome.current) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
                AuraSectionLabel(
                    text = auraTypeLabel(kind).uppercase(),
                    modifier = Modifier.padding(
                        start = labelGutter,
                        end = labelGutter,
                        top = 10.dp,
                    ),
                )
            }
            val visual = auraTypeVisual(kind)
            val baseScale = when {
                newHomeScale != null -> auraNewHomeCardWidth(kind, newHomeScale, widePane) / visual.shelfWidth
                kind == AuraContentKind.Video -> cardScale * 1.12f
                else -> cardScale
            }
            // Row 522 (owner 2026-10-29, Galaxy Tab S12 Ultra: «lo mismo pasa en la pantalla de inicio»): a shelf of five
            // albums or artists drew five phone-sized cards and left 40 % of a tablet row empty. On a wide pane the cards
            // of a SHORT shelf grow (up to 1.5×) until the row fills; a phone and a long shelf are exactly as before.
            // Owner 2026-12-08: the new design keeps every card at its one size (150 / 248 dp), on a tablet too.
            val shelfBoost = if (newHomeScale != null) 1f else when (kind) {
                AuraContentKind.Album, AuraContentKind.Ep, AuraContentKind.Single,
                AuraContentKind.Playlist, AuraContentKind.Artist, AuraContentKind.Podcast,
                -> auraWideShelfBoost(group.size, paneWidth, visual.shelfWidth * baseScale)
                else -> 1f
            }
            val scale = baseScale * shelfBoost
            val newHomeSongs = if (newHomeScale != null && kind == AuraContentKind.Song) group.filterIsInstance<SongItem>() else null
            when {
                // Row 1678 (fresh review): on Inicio, the ids of its rows, so only the pages on screen count as shown.
                newHomeSongs != null && newHomeSongs.size == group.size -> CompositionLocalProvider(
                    LocalAuraSongPagesSeenIds provides newHomeSongs.map { it.id },
                ) {
                    AuraSongPages(itemCount = newHomeSongs.size) { index ->
                        val song = newHomeSongs[index]
                        AuraSongRow(
                            title = song.title,
                            subtitle = song.artists.joinToString { it.name },
                            thumbnailUrl = song.thumbnail,
                            seed = song.id,
                            isActive = song.id == activeId,
                            isPlaying = isPlaying,
                            explicit = song.explicit,
                            onClick = { onClick(song) },
                            onLongClick = { onLongClick(song) },
                            onMenuClick = { onLongClick(song) },
                        )
                    }
                }
                kind == AuraContentKind.Album || kind == AuraContentKind.Ep || kind == AuraContentKind.Single ||
                    kind == AuraContentKind.Playlist || kind == AuraContentKind.Artist || kind == AuraContentKind.Podcast
                -> {
                    if (group.size >= 4 && newHomeScale == null) {
                        val w = visual.shelfWidth * scale
                        AuraDoubleRowShelf(
                            rowHeight = auraShelfCardStackHeight(w, visual.ratio),
                            itemCount = group.size,
                            cardWidth = w,
                        ) {
                            lazyGridItems(group, key = { it.id }) { item ->
                                AuraTypedYtCoverCard(
                                    item = item,
                                    cardScale = scale,
                                    isActive = item.id == activeId || item.id == activeAlbumId,
                                    isPlaying = isPlaying,
                                    onClick = { onClick(item) },
                                    onLongClick = { onLongClick(item) },
                                    // Ronda 5: transición hero, solo álbum, solo desde Inicio.
                                    imageModifier = if (item is AlbumItem) {
                                        Modifier.auraSharedAlbumCoverElement(item.id)
                                    } else Modifier,
                                    onPlay = if (item is AlbumItem && onPlay != null) ({ onPlay(item) }) else null,
                                )
                            }
                        }
                    } else {
                        AuraShelf {
                            items(group, key = { it.id }) { item ->
                                AuraTypedYtCoverCard(
                                    item = item,
                                    cardScale = scale,
                                    isActive = item.id == activeId || item.id == activeAlbumId,
                                    isPlaying = isPlaying,
                                    onClick = { onClick(item) },
                                    onLongClick = { onLongClick(item) },
                                    imageModifier = if (item is AlbumItem) {
                                        Modifier.auraSharedAlbumCoverElement(item.id)
                                    } else Modifier,
                                    onPlay = if (item is AlbumItem && onPlay != null) ({ onPlay(item) }) else null,
                                )
                            }
                        }
                    }
                }
                else -> {
                    AuraShelf {
                        items(group, key = { it.id }) { item ->
                            AuraTypedYtCoverCard(
                                item = item,
                                cardScale = scale,
                                isActive = item.id == activeId || item.id == activeAlbumId,
                                isPlaying = isPlaying,
                                onClick = { onClick(item) },
                                onLongClick = { onLongClick(item) },
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * How much a SHORT shelf's cards grow on a wide pane so the row fills (1 = unchanged). 1 on a phone/fold (under
 * [AURA_WIDE_SHELF_MIN_WIDTH]) and for a shelf that already fills the pane; at most [AURA_WIDE_SHELF_MAX_BOOST]. Pure, for test.
 */
internal fun auraWideShelfBoost(
    itemCount: Int,
    availableWidth: androidx.compose.ui.unit.Dp,
    cardWidth: androidx.compose.ui.unit.Dp,
    gap: androidx.compose.ui.unit.Dp = AuraSpacing.ShelfItemGap,
    gutter: androidx.compose.ui.unit.Dp = AuraSpacing.Gutter,
): Float {
    if (itemCount <= 0 || cardWidth <= 0.dp || availableWidth < AURA_WIDE_SHELF_MIN_WIDTH) return 1f
    val fill = (availableWidth - gutter * 2 + gap) / ((cardWidth + gap) * itemCount)
    return fill.coerceIn(1f, AURA_WIDE_SHELF_MAX_BOOST)
}

internal val AURA_WIDE_SHELF_MIN_WIDTH = 800.dp
internal const val AURA_WIDE_SHELF_MAX_BOOST = 1.5f

/** Owner 2026-12-08 (his screenshot): the new Inicio's cards at 100 % — square covers and artists 150 dp, 16:9 videos 248 dp. */
internal val AURA_NEW_HOME_COVER_WIDTH = 150.dp
internal val AURA_NEW_HOME_VIDEO_WIDTH = 248.dp
internal val AURA_NEW_HOME_ARTIST_WIDTH = 150.dp

/**
 * The new Inicio's «Videos musicales»: the loaded [videos] minus every song Inicio already shows ([auraHomeFeedKeys], the same
 * title-and-artist rule as the discovery shelves); hidden (null) with fewer than three left, as every other shelf.
 */
internal fun auraHomeMusicVideos(videos: List<SongItem>?, feed: AuraHomeFeed): List<SongItem>? {
    if (videos.isNullOrEmpty()) return null
    val shown = auraHomeFeedKeys(feed)
    return videos
        .filterNot { iad1tya.echo.music.utils.discovery.DiscoveryRules.songKey(it.title, it.artists.firstOrNull()?.name.orEmpty()) in shown }
        .takeIf { it.size >= 3 }
}

/**
 * The new Inicio's card width for [kind] at [userScale] («Inicio enriquecido» × the grid size, 1 at their defaults). Row 1133: on a
 * pane [paneWidthDp] of 600 dp or more, the sizing rule's shelf width ([auraWideShelfCardWidth]) times the same [userScale];
 * under it (and by default, 0) the phone's fixed sizes. Pure.
 */
internal fun auraNewHomeCardWidth(kind: AuraContentKind, userScale: Float, paneWidthDp: Float = 0f): androidx.compose.ui.unit.Dp =
    (auraWideShelfCardWidth(paneWidthDp, kind) ?: when (kind) {
        AuraContentKind.Video -> AURA_NEW_HOME_VIDEO_WIDTH
        AuraContentKind.Artist -> AURA_NEW_HOME_ARTIST_WIDTH
        else -> AURA_NEW_HOME_COVER_WIDTH
    }) * userScale

/** The new Inicio's user scale: «Inicio enriquecido» off shrinks by 1.25, «Pequeño» grid size by 104/128; 1 at their defaults. Pure. */
internal fun auraNewHomeUserScale(homeRichLayout: Boolean, gridItemSize: GridItemSize): Float =
    (if (homeRichLayout) 1f else 1f / 1.25f) * (if (gridItemSize == GridItemSize.BIG) 1f else 104f / 128f)

/** The card scale that draws [item] at the new Inicio's size for its kind ([auraNewHomeCardWidth]) through [AuraTypedYtCoverCard]. */
internal fun auraNewHomeCardScale(item: YTItem, userScale: Float, paneWidthDp: Float = 0f): Float =
    auraNewHomeCardWidth(auraContentKind(item), userScale, paneWidthDp) / auraTypeVisual(item).shelfWidth

/**
 * Owner 2026-12-09 («que el contenido cuando accedo a [un artista] se vea igual de premium que el inicio… así mismo… cuando
 * entro en un género»): the new Inicio's scale for the pages that follow its sizes — the same switch (Ajustes ▸ Apariencia),
 * the same two settings and the same TV / car rule as Inicio. Null = the previous design (those pages exactly as before).
 */
@Composable
internal fun rememberAuraNewHomeScale(): Float? {
    val (newDesignOn) = rememberPreference(iad1tya.echo.music.constants.AuraNewDesignKey, iad1tya.echo.music.constants.AuraNewDesignDefault)
    val (homeRichLayout) = rememberPreference(HomeRichLayoutKey, true)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val isTvOrCar = rememberIsTvOrCar()
    return if (newDesignOn && !isTvOrCar) auraNewHomeUserScale(homeRichLayout, gridItemSize) else null
}

/** The render's horizontal shelf: gutter-aligned, 8 px gaps, sitting under a section rule. */
@Composable
internal fun AuraShelf(
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val (listState, fling) = rememberAuraShelfFlingBehavior()
    // Row 1678 (fresh review): on Inicio, the cards at least half inside the row count as shown (no-op elsewhere).
    val seen = rememberAuraHomeSeen(listState, { listState.isScrollInProgress }) { listState.auraSeenKeys() }
    // Row 1025: the new design's artist page lays its shelves out as BitChord's ([LocalAuraShelfMetrics]); null = Inicio's.
    // Row 1031: the new design's Inicio too ([LocalAuraBitChordHome]), with BitChord's 26 dp under each shelf.
    val metrics = LocalAuraShelfMetrics.current ?: auraBitChordHomeShelfMetrics()
    val bottom = if (LocalAuraBitChordHome.current) AURA_BITCHORD_SHELF_BOTTOM else 0.dp
    LazyRow(
        state = listState,
        flingBehavior = fling,
        contentPadding = PaddingValues(horizontal = metrics?.gutter ?: AuraSpacing.Gutter),
        horizontalArrangement = Arrangement.spacedBy(metrics?.gap ?: AuraSpacing.ShelfItemGap),
        // TV/car: the classic Home carries this on all 20 of its scrollers (e.g. `HomeScreen.kt:1214`),
        // so the D-pad returns to the card it left instead of dropping focus when a shelf scrolls
        // sideways. One call here covers every shelf of this screen. No-op on touch.
        modifier = modifier
            .padding(top = metrics?.top ?: AuraSpacing.SectionGap)
            .padding(bottom = bottom)
            .then(seen)
            .passVerticalToParent(listState)
            .tvFocusRestorer(),
        content = content,
    )
}

/**
 * The bottom-weighted scrim the hero text sits on, so a white title stays legible on a pale cover.
 * Held at file scope and not built inside the item: a carousel holds several items at once and this
 * would otherwise be a fresh [Brush] per item per composition, which is exactly the kind of allocation
 * the standing heat/battery gate exists to stop. The stops are the classic hero's
 * (`HomeScreen.kt:1596-1602`) unchanged.
 */
private val AuraHeroScrim: Brush = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.7f)),
)

/**
 * "Para ti" — the masked hero carousel, restored.
 *
 * ## Why this is not an [AuraShelf]
 * The first cut of this screen drew "Para ti" as a flat [AuraShelf] of [AuraSongShelfCard]s. That is a
 * different COMPONENT, not a smaller one: a plain `LazyRow` has no centring, no snap, and above all no
 * mask — and the mask is the whole effect. `maskClip`/`maskBorder` are what make the card at the edge
 * of the viewport squeeze and the centred one open out as you scroll; that deformation is what the
 * owner means by "el carrusel de antes". So the classic component comes back verbatim
 * (`HomeScreen.kt:1518-1650`) and only its MEASUREMENTS and COLOURS become the redesign's:
 * `168.dp * cardScale` square instead of `(maxWidth*0.5f)` × 260.dp, [AuraShapes.Card] instead of
 * `shapes.extraLarge`, [AuraPalette.SurfaceLine] instead of `outlineVariant`.
 *
 * ## The re-key is load-bearing, not decoration
 * `HorizontalCenteredHeroCarousel` is experimental and lays out BLANK when `pageCount` changes under a
 * live `CarouselState` — and the hero list re-emits (local picks, then the feed or the enrichment) two or three times after
 * first paint, so the count DOES change while the user is looking at it. `key(songs.size)` rebuilds a
 * fresh `CarouselState` on every size change, which is the only reason the shelf is not intermittently
 * empty. Do not "simplify" it away; the classic Home carries the same guard for the same reason.
 *
 * The text is drawn OVER the image (that is why the item needs no height beyond its own square) on the
 * same bottom-weighted scrim the classic hero uses, so a white title stays legible on a pale cover.
 *
 * Size: the call site passes a larger editorial width (~208 dp × cardScale) than the first Aura cut
 * (168 dp) so "Para ti" reads as a hero, not another shelf of postage stamps. Do not shrink it back
 * without an owner ask — that was the "Inicio no se siente premium" complaint.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun AuraQuickPicksCarousel(
    songs: List<Song>,
    itemWidth: androidx.compose.ui.unit.Dp,
    activeId: String?,
    isPlaying: Boolean,
    onClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Read once for the whole carousel instead of once per item: the value is identical for every item
    // and this keeps the per-item composable call count down (standing heat gate).
    val isTvOrCar = rememberIsTvOrCar()
    // Row 877: the same window reading and height line (`isCompactHeight`, 480 dp) as the wide shell.
    val window = auraWindowInfo()
    val screenHeightDp = window.heightDp.toInt()
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        // Wide pane (an unfolded foldable, a tablet) and not a phone turned on its side (needs height too — the
        // same rule as the rest of the wide chrome). Owner 2026-10-18, fourth round: *«el carrusel en modo plegable no me
        // gusta; quiero el mismo carrusel que cuando no está plegado, pero adaptado al plegable»*. So it is the SAME
        // carousel — the same masked, rounded cards of the same size, the same dots — and only the arrangement adapts:
        // on a wide pane the multi-browse strategy lays several of those cards across the width (the large ones first,
        // the next ones peeking smaller), where the phone's hero strategy centres ONE large card.
        //
        // Fifth round, 2026-10-19: *«el carrusel está muy pequeño en modo plegable»*. The large card used to be the phone's
        // 340 × 260 dp inside a 700–900 dp window. [auraWideHeroCardSize] makes it follow the pane (about 46 % of its width
        // and a taller card, capped by the window's height) so two large cards and the smaller ones peeking fill the row.
        val wide = maxWidth >= AURA_WIDE_HERO_MIN_WIDTH && !window.isCompactHeight
        val wideSize = if (wide) auraWideHeroCardSize(maxWidth, screenHeightDp) else null
        key(songs.size) {
            val carouselState = rememberCarouselState { songs.size }
            val card: @Composable androidx.compose.material3.carousel.CarouselItemScope.(Int) -> Unit = { index ->
                // The item count and the list are read from the same composition, but a carousel that is
                // mid-recomposition can still ask for an index the new list no longer has.
                val originalSong = songs.getOrNull(index)
                if (originalSong != null) {
                    AuraHeroCarouselCard(
                        originalSong = originalSong,
                        activeId = activeId,
                        isPlaying = isPlaying,
                        isTvOrCar = isTvOrCar,
                        // The ring goes BEFORE maskClip so it draws OUTSIDE the carousel's clip.
                        shapeModifier = Modifier
                            .maskClip(AuraShapes.Card)
                            .maskBorder(BorderStroke(1.dp, AuraPalette.SurfaceLine), AuraShapes.Card),
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                }
            }
            // Row 1678 (fresh review): on Inicio, the card the carousel rests on counts as shown (no-op elsewhere).
            // Fresh review 2: on a wide pane the multi-browse carousel shows several large cards side by side; all of them count.
            val largeCards = if (wideSize != null) {
                ((maxWidth - AuraSpacing.Gutter * 2 + 8.dp) / (wideSize.width + 8.dp)).toInt().coerceAtLeast(1)
            } else 1
            val seen = rememberAuraHomeSeen(songs, { carouselState.isScrollInProgress }) {
                songs.drop(carouselState.currentItem).take(largeCards).map { it.id }
            }
            val carouselModifier = modifier
                .then(seen)
                .fillMaxWidth()
                .padding(top = AuraSpacing.SectionGap)
                .height(wideSize?.height ?: 260.dp)
                // TV/car: hand focus back to the hero the D-pad last stood on when it re-enters, so the
                // ring does not drop to the container root while the carousel scrolls. No-op on touch.
                .tvFocusRestorer()
            Column {
                if (wide) {
                    HorizontalMultiBrowseCarousel(
                        state = carouselState,
                        preferredItemWidth = wideSize?.width ?: itemWidth,
                        itemSpacing = 8.dp,
                        contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                        modifier = carouselModifier,
                        content = card,
                    )
                } else {
                    HorizontalCenteredHeroCarousel(
                        state = carouselState,
                        preferredItemWidth = itemWidth,
                        itemSpacing = 8.dp,
                        contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                        modifier = carouselModifier,
                        content = card,
                    )
                }
                AuraCarouselDots(count = songs.size, current = carouselState.currentItem)
            }
        }
    }
}

/**
 * One card of the hero carousel (phone and wide): the cover, the bottom scrim, the playing bars, the "⋯" and the
 * title and artist drawn over the image. Owner 2026-10-18: the title and the artist show IN FULL (two lines each) — one
 * line cut «Como Quiero (Remix)» and «Christian Ponce, Lizzy Parra, Ander Bock» with an ellipsis.
 *
 * [shapeModifier] carries what differs between the two carousels (the Material mask clip + border, or a plain clip +
 * border) and sits where the original put them: after the TV focus ring, before the background.
 */
@Composable
private fun AuraHeroCarouselCard(
    originalSong: Song,
    activeId: String?,
    isPlaying: Boolean,
    isTvOrCar: Boolean,
    shapeModifier: Modifier,
    onClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val song by remember(originalSong.id) { database.song(originalSong.id) }.collectAsState(initial = originalSong)
    val current = song ?: originalSong
    val isActive = current.id == activeId
    val placeholder = remember(current.id) { AuraPalette.coverPlaceholder(current.id) }
    Box(
        modifier = modifier
            .fillMaxSize()
            // TV/car: the ring goes BEFORE the clip so it draws OUTSIDE it — placed after, the stroke is cut down to
            // a sliver. It observes the clickable's own focus below. Row 826: a separate `.focusable()` in front of the
            // clickable took the D-pad focus itself, so OK never reached the clickable and the card did nothing.
            .tvFocusable(isTvOrCar, AuraShapes.Card, scaleFocused = 1f)
            .then(shapeModifier)
            .background(placeholder)
            .combinedClickable(
                onClick = { onClick(current) },
                // What tapping does, spoken by TalkBack (the title, as every other Home card).
                onClickLabel = current.song.title,
                onLongClick = { onLongClick(current) },
            ),
    ) {
        current.song.thumbnailUrl?.let { url ->
            AsyncImage(
                // Decode for the larger hero frame (~208 dp); 640 keeps edges sharp without the full-res heat of a
                // 1280 source on every carousel item. Lean mode (registry 395): 320 px is plenty for a 1-2 GB phone.
                model = if (iad1tya.echo.music.utils.LeanMode.isOn()) url.resize(320, 320) else url.resize(640, 640),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuraHeroScrim),
        )
        if (isActive && isPlaying) {
            AuraPlayingBars(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            )
        }
        // "Los tres puntos": the song's menu one tap away, not only behind a long press.
        // 48 dp touch target around the same 32 dp disc (the disc stays 8 dp from the corner).
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClick = { onLongClick(current) },
                    onClickLabel = stringResource(R.string.more_options),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.Ground.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconGlyph(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    size = 18.dp,
                    tint = AuraPalette.OnGround,
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        ) {
            Text(
                text = current.song.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = current.artists.joinToString { it.name },
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/**
 * The page dots under the hero carousel: a sliding window of at most [AURA_DOTS_VISIBLE] dots (a 20-song
 * carousel does not draw 20), the current one a wide teal pill, its neighbours small, the ends smaller still
 * to say "there is more that way". Width animates with a spring; nothing here runs per frame.
 */
@Composable
private fun AuraCarouselDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    val visible = minOf(count, AURA_DOTS_VISIBLE)
    val first = (current - visible / 2).coerceIn(0, count - visible)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in first until first + visible) {
            val selected = i == current
            val atEdge = count > visible && (i == first && first > 0 || i == first + visible - 1 && first + visible < count)
            val width by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (selected) 18.dp else if (atEdge) 4.dp else 6.dp,
                animationSpec = androidx.compose.animation.core.spring(),
                label = "aura_hero_dot_width",
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = width, height = if (atEdge) 4.dp else 6.dp)
                    .clip(CircleShape)
                    .background(if (selected) AuraPalette.Teal else AuraPalette.OnGround.copy(alpha = 0.28f)),
            )
        }
    }
}

private const val AURA_DOTS_VISIBLE = 5

/** Owner 2026-12-08: a list of local songs in the new Inicio — four rows a page, the rest one swipe away ([AuraSongPages]). */
@Composable
private fun AuraHomeLocalSongPages(
    songs: List<Song>,
    activeId: String?,
    isPlaying: Boolean,
    onClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
) {
    AuraSongPages(itemCount = songs.size, seenIds = songs.map { it.id }) { index ->
        val song = songs[index]
        AuraSongRow(
            title = song.song.title,
            subtitle = song.artists.joinToString { it.name },
            thumbnailUrl = song.song.thumbnailUrl,
            seed = song.id,
            isActive = song.id == activeId,
            isPlaying = isPlaying,
            liked = song.song.liked,
            explicit = song.song.explicit,
            inLibrary = song.song.inLibrary != null,
            downloadId = song.id,
            format = song.format,
            playedInShuffle = song.song.totalPlayTime > 0L,
            swipeMediaItem = song.toMediaItem(),
            onClick = { onClick(song) },
            onLongClick = { onLongClick(song) },
            onMenuClick = { onLongClick(song) },
        )
    }
}

/** A local [Song] as a shelf card — videos use 16:9 (same language as artist shelves). */
@Composable
internal fun AuraSongShelfCard(
    song: Song,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardScale: Float = 1f,
    onLongClick: (() -> Unit)? = null,
) {
    val visual = auraTypeVisual(song)
    AuraCoverCard(
        title = song.song.title,
        subtitle = song.artists.joinToString { it.name },
        explicit = song.song.explicit,
        thumbnailUrl = song.song.thumbnailUrl,
        seed = song.id,
        width = visual.shelfWidth * cardScale,
        ratio = visual.ratio,
        shape = visual.shape,
        isActive = isActive,
        isPlaying = isPlaying,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        badge = if (visual.kind == AuraContentKind.Video) {
            {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f))
                        .padding(horizontal = 7.dp, vertical = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AuraIconGlyph(
                            icon = visual.icon,
                            contentDescription = visual.label,
                            size = 11.dp,
                            tint = AuraPalette.Teal,
                        )
                        Text(
                            text = visual.label,
                            style = AuraType.QualityBadge,
                            color = AuraPalette.Teal,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
        } else null,
    )
}

/** "BUENOS DÍAS / BUENAS TARDES / BUENAS NOCHES" — the render's greeting rule. New UI string. */
@Composable
private fun auraGreeting(): String = remember(LocalTime.now().hour) {
    when (LocalTime.now().hour) {
        in 5..11 -> "BUENOS DÍAS"
        in 12..19 -> "BUENAS TARDES"
        else -> "BUENAS NOCHES"
    }
}

/**
 * The greeting with the account's first name after it («BUENAS TARDES, ROBERTO») when there is one. Owner 2026-10-19: Inicio
 * "se siente básico" — a screen that greets by name is the cheapest way to make it feel like THEIRS. It never invents one:
 * a guest, an empty name or an e-mail address keep the plain greeting. Drawn only; nothing here reaches a log.
 */
@Composable
private fun auraGreetingFor(accountName: String?): String {
    val greeting = auraGreeting()
    val first = remember(accountName) { auraFirstName(accountName) }
    return if (first != null) "$greeting, ${first.uppercase()}" else greeting
}

/** The first word of the account name, or null when there is no real name to use. */
internal fun auraFirstName(accountName: String?): String? {
    val first = accountName?.trim()?.substringBefore(' ')?.trim().orEmpty()
    if (first.isEmpty() || first.contains('@') || first.equals("Guest", ignoreCase = true)) return null
    return first
}

@Composable
internal fun AuraTypedYtCoverCard(
    item: YTItem,
    cardScale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    fillBleed: Boolean = true,
    /** Ver [AuraCoverCard.imageModifier]. */
    imageModifier: Modifier = Modifier,
    /** Localized text for the type pill; when set it is shown for every kind (Novedades). Null = unchanged. */
    typeLabel: String? = null,
    /** See [AuraCoverCard.onPlay] (row 348): the ▶ on the cover. Null = none. */
    onPlay: (() -> Unit)? = null,
    /** Registry 979: the artist-page shelf the card is on, which decides a list's cover ([auraArtistShelfCover]). Null = its id. */
    artistShelf: AuraArtistShelfKind? = null,
    squareArtists: Boolean = false,
    /** Row 1298: false where a cover must not grow into the page it opens (Buscar, row 1024). */
    heroCover: Boolean = true,
) {
    // Premium identity from [auraTypeVisual]: Apple release sizes + YTM 16:9 videos / soft playlists.
    val visual = auraTypeVisual(item)
    val showsLabel = visual.badgeShowsLabel || typeLabel != null
    val label = typeLabel ?: visual.label
    val width = visual.shelfWidth * cardScale
    val density = androidx.compose.ui.platform.LocalDensity.current
    val decodeTo = with(density) { (width.toPx() * 1.5f).toInt().coerceIn(128, 512) }
    // Registry 961: the generated cover writes the name at its foot, so the type pill goes to the top-left corner.
    // Registry 979: on an artist's page its shelf decides instead («Aparece en» keeps YouTube's artwork).
    val generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) }?.copy(badgeTopStart = true)
        .let { byId -> if (artistShelf == null) byId else auraArtistShelfCover(item, artistShelf)?.copy(badgeTopStart = true) }
    AuraCoverCard(
        title = item.title,
        // Row 997: under an artist, its monthly listeners (none: no line).
        subtitle = if (item is ArtistItem) iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item) else auraYtSubtitle(item),
        explicit = item.explicit,
        // Owner 2026-12-16 («que en todo lado cargue las miniaturas»): an artist card YouTube sent without a photo asks its
        // channel, as the search results do (row 1241); every other card shows YouTube's artwork as before.
        thumbnailUrl = if (item is ArtistItem) iad1tya.echo.music.utils.rememberSearchArtistPhoto(item) else item.thumbnail,
        seed = item.id,
        width = width,
        ratio = visual.ratio,
        shape = if (squareArtists && item is ArtistItem) AuraShapes.Artwork else visual.shape,
        isActive = isActive,
        isPlaying = isPlaying,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        // Row 1298: a caller's own cover modifier (Inicio's Ronda 5 album hero) is kept; otherwise the item's own origin.
        imageModifier = if (heroCover && imageModifier === Modifier) Modifier.auraSharedYtItemCover(item) else imageModifier,
        fillBleed = fillBleed,
        decodeTo = decodeTo,
        onPlay = onPlay,
        generated = generated,
        // Row 1236: a YouTube list's own picture — its 2×2 collage drawn as its first cover, framed or not.
        listArt = item is PlaylistItem,
        badge = {
            badge?.invoke(this)
            // Hybrid badge: videos/EP/Single show a YTM text pill; albums/playlists/artists
            // stay icon-only so Apple-scale art is not covered in chrome.
            Box(
                modifier = Modifier
                    .align(
                        if (visual.kind == AuraContentKind.Video || generated != null) Alignment.TopStart
                        else Alignment.BottomStart,
                    )
                    .padding(8.dp)
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.Ground.copy(alpha = 0.72f))
                    .padding(
                        horizontal = if (showsLabel) 7.dp else 6.dp,
                        vertical = if (showsLabel) 4.dp else 6.dp,
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AuraIconGlyph(
                        icon = visual.icon,
                        contentDescription = label,
                        size = 11.dp,
                        tint = if (visual.kind == AuraContentKind.Video) AuraPalette.Teal
                        else AuraPalette.OnGround,
                    )
                    if (showsLabel) {
                        Text(
                            text = label,
                            style = AuraType.QualityBadge,
                            color = if (visual.kind == AuraContentKind.Video) AuraPalette.Teal
                            else AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
            }
        },
    )
}

private fun auraYtSubtitle(item: YTItem): String? {
    // Apple-style under-title: artist / year only — type lives on the badge, not repeated here.
    return when (item) {
        is SongItem -> item.artists.joinToString { it.name }.takeIf { it.isNotBlank() }
        is AlbumItem -> listOfNotNull(
            item.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() },
            item.year?.toString(),
        ).joinToString(" · ").takeIf { it.isNotBlank() }
        is PlaylistItem -> item.author?.name
        is ArtistItem -> null
    }
}

private fun auraLocalTitle(item: LocalItem): String = when (item) {
    is Song -> item.song.title
    is Album -> item.album.title
    is Artist -> item.artist.name
    is Playlist -> item.playlist.name
}

private fun auraLocalSubtitle(item: LocalItem): String? = when (item) {
    is Song -> item.artists.joinToString { it.name }
    is Album -> item.artists.joinToString { it.name }
    else -> null
}

private fun auraLocalThumbnail(item: LocalItem): String? = when (item) {
    is Song -> item.song.thumbnailUrl
    is Album -> item.album.thumbnailUrl
    is Artist -> item.artist.thumbnailUrl
    is Playlist -> item.playlist.thumbnailUrl
}

/** Initial / mood-chip loading: cover shelf placeholders matching typed album width. Also reused by
 *  AuraNovedadesScreen for its own initial-load skeleton — same shelf shape, so `internal`. */
@Composable
internal fun AuraHomeShelfSkeleton(cardScale: Float) {
    val cover = 156.dp * cardScale
    // Row 1031 (review): inside the new design's Inicio, its 16 dp gutter; elsewhere (Novedades, the previous design) Aura's.
    val gutter = if (LocalAuraBitChordHome.current) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = AuraSpacing.SectionTop),
    ) {
        Spacer(
            Modifier
                .padding(horizontal = gutter)
                .width(160.dp)
                .height(22.dp)
                .clip(AuraShapes.Pill)
                .background(AuraPalette.SurfaceFill),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(AuraSpacing.ShelfItemGap),
            modifier = Modifier
                .padding(horizontal = gutter, vertical = AuraSpacing.SectionGap),
        ) {
            repeat(3) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Spacer(
                        Modifier
                            .size(cover)
                            .clip(AuraShapes.Artwork)
                            .background(AuraPalette.SurfaceFill),
                    )
                    Spacer(
                        Modifier
                            .width(cover * 0.85f)
                            .height(13.dp)
                            .clip(AuraShapes.Pill)
                            .background(AuraPalette.SurfaceFill),
                    )
                    Spacer(
                        Modifier
                            .width(cover * 0.55f)
                            .height(11.dp)
                            .clip(AuraShapes.Pill)
                            .background(AuraPalette.SurfaceFill),
                    )
                }
            }
        }
    }
}

/**
 * The year of the «Tu año en Aura» chip of Inicio's chips row: the recap banner's own window ([WrappedBuilder.homeCardYear]) and
 * data threshold ([WrappedBuilder.hasEnough], as [AuraWrappedHomeCard]), but kept while the user has hidden the banner. One COUNT
 * and one SUM on the local database when Inicio opens in those weeks; nothing the rest of the year. Null = no chip.
 */
@Composable
private fun rememberAuraWrappedChipYear(): Int? {
    val database = LocalDatabase.current
    val year = remember { WrappedBuilder.homeCardYear(java.time.LocalDate.now(), dismissedYear = null) }
    val enough by androidx.compose.runtime.produceState(initialValue = false, year) {
        if (year == null) return@produceState
        val range = ListeningStats.year(year)
        value = withContext(Dispatchers.IO) {
            runCatching {
                val plays = database.statsPlayCountInRange(range.startStored, range.endStored)
                WrappedBuilder.hasEnough(plays, database.statsPlayTimeInRange(range.startStored, range.endStored) / 60_000L)
            }.getOrDefault(false)
        }
    }
    return year?.takeIf { enough }
}

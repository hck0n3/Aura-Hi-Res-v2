package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.utils.searchRouteArg
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.TextAutoSize
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.HomeRichLayoutKey
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.releaseradar.AppleReleases
import iad1tya.echo.music.releaseradar.RadarPlaylist
import iad1tya.echo.music.releaseradar.ReleaseRadarMatching
import iad1tya.echo.music.releaseradar.ReleaseRadarRetention
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.utils.claimUnique
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.viewmodels.DiscoveryViewModel
import iad1tya.echo.music.viewmodels.NovedadesViewModel
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.minimumInteractiveComponentSize

/**
 * Novedades — the «New» tab of the new interface.
 *
 * Owner 2026-10-20: *«la parte de novedades no me gusta, cómo se ve muy básico; o no sé si es la manera en
 * cómo está distribuida las cosas allí, muy sencillo»*. It was a header and seven identical shelves of cover
 * cards: nothing said which release was the freshest, nothing said how new each one was, and on an unfolded
 * foldable the same phone shelves just stretched. Now:
 *
 *  · a HERO for the freshest release (large cover on a glass plate tinted with THAT cover's own colours, type
 *    label, artist, age pill, «E», Reproducir / Abrir / ⋯);
 *  · type filters (Todo · Álbumes · Sencillos y EP · Canciones · Próximamente) that only appear when they have
 *    something behind them;
 *  · every shelf with a real title and «Ver todo» (expands it in place into a multi-column grid);
 *  · «Hoy» / «Ayer» / «Esta semana» / «Este mes» pills where the data HAS a date (the radar rows do; YouTube's
 *    «new albums» only carry a year, so those get nothing rather than a guessed label);
 *  · on a wide window the hero sits beside its text and «Más estrenos» is the same multi-browse carousel as
 *    Inicio's, the grids take as many columns as the pane fits.
 *
 * NOTHING of the data changed: same view-model flows, same first-seen de-duplication across shelves (row 141),
 * same follow-only radar (row 366) and «Lo más nuevo» filtered with the whole taste (row 431).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraNovedadesScreen(
    navController: NavController,
    viewModel: NovedadesViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val radar by viewModel.radarReleases.collectAsState()
    val radarCaughtUp by viewModel.radarCaughtUp.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val loaded by viewModel.loaded.collectAsState()
    val radarList by viewModel.radarPlaylist.collectAsState()
    val radarListSongs by viewModel.radarPlaylistSongs.collectAsState()
    // «Hoy» / «Ayer» and «Próximamente» by today's date, which turns at midnight on an open Novedades and on every resume.
    val today = rememberNovedadesToday()
    LaunchedEffect(today) { viewModel.onDayChanged(today) }
    // Row 675: a release seen and played during this visit stays on screen until Novedades is left. Owner 2026-12-02 (Back
    // returns exactly where it was): opening an album on top is not leaving — the visit ends only once this entry is off the
    // back stack (Back from Novedades, another tab), so a release heard from its album page is retired on the NEXT visit.
    val visitEntryId = (LocalLifecycleOwner.current as? NavBackStackEntry)?.id
    // Owner 2026-12-21: on screen, what the radar holds is no longer news for the tab's dot (entry and exit).
    DisposableEffect(Unit) {
        iad1tya.echo.music.releaseradar.NovedadesDot.markVisited(context)
        onDispose { iad1tya.echo.music.releaseradar.NovedadesDot.markVisited(context) }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (novedadesVisitEnds(visitEntryId, navController.currentBackStack.value.map { it.id })) viewModel.endRadarVisit()
        }
    }
    // Row 675: a release is seen when ITS card is on screen (SeenWhenVisible), not when a lazy list precomposes it.
    val markShown: (String) -> Unit = viewModel::markReleaseShown
    val (homeRichLayout) = rememberPreference(HomeRichLayoutKey, true)
    val cardScale = if (homeRichLayout) 1f else 1f / 1.25f
    // Row 1032 (owner 2026-12-09, beta6 «Aura = BitChord»: Novedades as BitChord's Explore — big title, frosted bar, top blur, its
    // shelf headings, sizes and grids). Null = the previous design, TV or car: exactly as before.
    val newHomeScale = rememberAuraNewHomeScale()
    val bitChord = newHomeScale != null
    // Row 1130 (owner 2026-12-13, Novedades «A · Portada y negro»; replaces row 1116's «C · Dial»): the phone in the new design only
    // (Buscar's gate) — never the TV, the car, a tablet, a foldable or a phone held sideways, which keep everything as before.
    val portadaPhone = rememberAuraSearchDialPhone()

    val radarAlbums = remember(radar) {
        radar.mapNotNull { r ->
            val browse = r.playId.ifBlank { return@mapNotNull null }
            AlbumItem(
                browseId = browse,
                playlistId = "",
                title = r.title,
                artists = listOf(Artist(name = r.artist, id = r.artistId.ifEmpty { null })),
                year = runCatching { r.releaseDate.year }.getOrNull(),
                thumbnail = r.artworkUri ?: "",
                description = NovedadesShelves.typeHint(r.type),
            )
        }
    }
    // Only the radar rows carry an exact date (Spotify's): the age pill is drawn for those and for nobody else.
    // Row 970 (screen audit #11): the YouTube fallback's date is 1 January of its year, a placeholder — counted from it, the
    // pill said «Hoy» / «Esta semana» / «Este mes» all January. Those rows get no pill (their year is still shown).
    val ages: Map<String, ReleaseAge> = remember(radar, today) {
        buildMap<String, ReleaseAge> {
            radar.forEach { r ->
                if (r.playId.isBlank() || r.source == ReleaseRadarRetention.SOURCE_YT) return@forEach
                NovedadesShelves.ageOf(r.releaseDate.toLocalDate(), today)?.let { put(r.playId, it) }
            }
        }
    }
    // Row 1052: the release date under each card of the new design — the exact day where the row has one (the age pill's rule), the
    // year on the YouTube fallback's rows.
    val dates: Map<String, String> = remember(radar) {
        val format = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
        buildMap<String, String> {
            radar.forEach { r ->
                if (r.playId.isBlank() || containsKey(r.playId)) return@forEach
                put(r.playId, if (r.source == ReleaseRadarRetention.SOURCE_YT) r.releaseDate.year.toString() else r.releaseDate.format(format))
            }
        }
    }
    // One or two releases past the first 8 would be a shelf too short to be drawn: they stay with the first ones.
    val heroRaw = radarAlbums.distinctBy { it.id }
        .let { all -> if (all.size - 8 in 1 until NovedadesShelves.MIN_SHELF_ITEMS) all else all.take(8) }
    // First-seen id wins across every shelf so the same album/song never repeats in Novedades.
    val unique = remember(
        heroRaw, radarAlbums, upcoming,
    ) {
        val seen = linkedSetOf<String>()
        NovedadesUnique(
            hero = seen.claimUnique(heroRaw) { it.id },
            radarAlbums = seen.claimUnique(radarAlbums) { it.id },
            upcoming = seen.claimUnique(upcoming) { it.id },
        )
    }

    val allShelvesEmpty = with(unique) {
        hero.isEmpty() && radarAlbums.isEmpty() && upcoming.isEmpty()
    }

    // Type filters. Which ones are offered depends on what the lists really contain.
    val visibleFilters = remember(unique) {
        val albumKinds = (unique.hero + unique.radarAlbums).map { auraContentKind(it) }
        NovedadesShelves.visibleFilters(
            hasAlbums = albumKinds.any { it == AuraContentKind.Album },
            hasSinglesAndEps = albumKinds.any { it == AuraContentKind.Single || it == AuraContentKind.Ep },
            hasSongs = false,
            hasUpcoming = unique.upcoming.isNotEmpty(),
        )
    }
    var selectedFilter by rememberSaveable { mutableStateOf(NovedadesFilter.All) }
    val filter = if (selectedFilter in visibleFilters) selectedFilter else NovedadesFilter.All
    val filtered = filter != NovedadesFilter.All
    val shown = remember(unique, filter) { unique.filteredBy(filter) }
    // Owner 2026-12-21: under each «Próximamente» card, its artist's latest release already out (to hear while it arrives).
    val latestByCard = remember(shown.upcoming, radar) { NovedadesShelves.latestBefore(shown.upcoming, radar) }
    val openLatest: (ReleaseRadarItem) -> Unit = { navController.navigate("album/${it.playId}") }
    // Row 1052: the new design's rows by type — every release after the featured one, in the radar's order.
    val kindRows = remember(shown) { NovedadesShelves.byKind(shown.hero.drop(1) + shown.radarAlbums) { auraContentKind(it) } }
    // One shelf at a time is expanded into its grid by «Ver todo».
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }

    val pullRefreshState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    // Row 348: re-tapping the Novedades tab scrolls back to the top, like Inicio.
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    val bloom = rememberAuraBloom(mediaMetadata?.id)

    val openYt: (YTItem) -> Unit = { item ->
        when (item) {
            is SongItem -> playerConnection.playQueue(
                YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
            )
            is AlbumItem -> navController.navigate("album/${item.id}")
            is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
            is ArtistItem -> navController.navigate("artist/${item.id}")
        }
    }
    val ytMenu: (YTItem) -> Unit = { item ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(item, navController, menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(item, navController, menuState::dismiss, dropArtistToo = true)
                is PlaylistItem -> YouTubePlaylistMenu(
                    playlist = item,
                    coroutineScope = scope,
                    onDismiss = menuState::dismiss,
                )
                else -> {}
            }
        }
    }
    val playAlbum: (AlbumItem) -> Unit = { album -> novedadesPlayRelease(album, scope, context, playerConnection) }

    // 🔴 SIN CONEXIÓN (punto 4 del dueño, 2026-09-17). Novedades es 100 % red — estrenos, próximos
    // lanzamientos, lo más escuchado — así que aquí no hay una versión local que enseñar: lo honesto
    // es decirlo y prometer que vuelve solo, en vez de siete estantes vacíos o siete errores. Es la
    // única de las cuatro pantallas sin cuerpo local, y por eso no usa [DownloadedOnlyView].
    val offlineState = rememberOfflineState()
    if (offlineState.offline) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .auraScreenBackground(bloom, intensity = 1f),
        ) {
            val offlineInsets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Row 1032: BitChord's bar keeps clear of the status bar itself.
                    .padding(if (bitChord) auraBitChordContentPadding(offlineInsets, 0.dp) else offlineInsets),
            ) {
                if (bitChord) {
                    // Row 1151 (review): no bar to clear any more — the title right under the status bar, as Buscar's.
                    Spacer(Modifier.height(auraTabContentTop()))
                    AuraBitChordPageTitle(stringResource(R.string.tab_novedades), bottom = 14.dp)
                } else {
                AuraScreenHeader(
                    title = stringResource(R.string.tab_novedades),
                    trailing = { AuraTopActions() },
                    collapseTrailing = true,
                    glassActions = true,
                )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = AuraSpacing.Gutter),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Row 1130: on the «Portada» phone too, the same two lines straight on the black.
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(
                            if (offlineState.automatic) R.string.offline_auto_title else R.string.offline_mode,
                        ),
                        style = AuraType.SheetTitle,
                        color = AuraPalette.OnGround,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.offline_auto_novedades),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        textAlign = TextAlign.Center,
                    )
                    }
                }
            }
        }
        return
    }

    // Row 968 (data audit 2026-12-06): every entry of the tab checks whether the radar is stale (6 h) — it ran once per process
    // from the view model's init, which tab switches keep alive. Past the offline return: no pass while offline.
    LaunchedEffect(Unit) { viewModel.onScreenEntered() }

    // Owner 2026-12-03: «Lanzamientos por género», from Apple Music's genre pages for the content country. Like Inicio's discovery
    // shelves: not in Performance mode, nor on a car head unit or a box without a touchscreen; offline returned above.
    val discoveryViewModel: DiscoveryViewModel = hiltViewModel()
    val perfOn by rememberPreference(HighPerformanceModeKey, false)
    val genresOn = !perfOn && !rememberIsTvOrCar()
    LaunchedEffect(genresOn) { if (genresOn) discoveryViewModel.loadGenres() }
    // A pull to refresh asks Apple again when it failed before (a no-op once the genres and their releases are there).
    LaunchedEffect(isRefreshing) { if (genresOn && isRefreshing) discoveryViewModel.loadGenres() }
    // Only collected while the section can show: these flows watch the followed artists in the database (rule 7).
    val genres = if (genresOn) discoveryViewModel.genres.collectAsState().value else null
    val genre by discoveryViewModel.genre.collectAsState()
    val genreReleases = if (genresOn) discoveryViewModel.genreReleases.collectAsState().value else null
    // Row 968 (#8): a followed artist's release the radar shows above is not drawn again in the genre shelf.
    val radarKeys = remember(radar) {
        radar.filter { it.playId.isNotBlank() }.mapTo(HashSet()) { ReleaseRadarMatching.dedupeKey(it.artist, it.title) }
    }
    val genreShown = remember(genreReleases, radarKeys) { NovedadesShelves.withoutRadarReleases(genreReleases, radarKeys) }
    val discoveryWorking by discoveryViewModel.working.collectAsState()
    val genreFailed by discoveryViewModel.genreFailed.collectAsState()
    val genreCountry = discoveryViewModel.countryName.collectAsState().value.orEmpty()
    val openGenreAlbum: (DiscoveryRepository.GenreItem) -> Unit = { item ->
        discoveryViewModel.findAlbum(
            AuraDiscoveryTapKeys.genreAlbum(item), item.title, item.artist, appleReleaseId = item.appleId,
            onAlbum = { navController.navigateOnce("album/$it") },
            onReleaseList = { key -> auraOpenDiscoveryList(navController, key, item.title, item.artworkUrl) },
        )
    }
    val playGenreSong: (DiscoveryRepository.GenreItem) -> Unit = { item ->
        discoveryViewModel.findSong(AuraDiscoveryTapKeys.genreSong(item), item.title, item.artist, item.durationMs) {
            playerConnection.playQueue(YouTubeQueue.radio(it))
        }
    }

    // Row 877: the same window reading and height line (`isCompactHeight`, 480 dp) as the wide shell.
    val window = auraWindowInfo()
    val screenHeightDp = window.heightDp.toInt()
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 1f),
    ) {
        val paneWidth = maxWidth
        // Row 1133: the new design's pane width for the sizing rule (AuraWideSizing.kt); 0 = phone sizes.
        val widePane = auraWideSizingPaneDp()
        // Same rule as Inicio's carousel: a wide pane that is not a phone on its side.
        val wide = paneWidth >= AURA_WIDE_HERO_MIN_WIDTH && !window.isCompactHeight
        val shelfScale = if (wide) cardScale * 1.15f else cardScale
        // Row 1130: «A · Portada y negro» (a compact window under 600 dp can still be «wide» from 560 dp: that one keeps the wide layout).
        val portada = portadaPhone && !wide
        val layout = NovedadesShelfLayout(
            paneWidth = paneWidth,
            // Row 1032: «Ver todo» opens BitChord's library grid (140 dp cards, 2 to 5 across).
            // Row 1133: on a wide pane, the sizing rule's columns of covers.
            columns = auraWideGridColumns(widePane, AuraWideItem.Cover)
                ?: if (bitChord) auraBitChordLibraryGrid(paneWidth - AURA_BITCHORD_GUTTER * 2).first else auraSeeAllColumns(paneWidth),
            filtered = filtered,
            expandedKey = expandedKey,
            onToggle = { k -> expandedKey = if (expandedKey == k) null else k },
            bitChord = bitChord,
            portada = portada,
        )
        // Row 1032: BitChord's top chrome over the list.
        // Row 1140: the album page's gate — a real blur on a narrow pane whatever the Liquid Glass switch says.
        val topFadeHaze = if (bitChord) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null
        // Row 1130: with a featured release the «Portada» phone opens on its photo, from the screen's top edge, with the title and the
        // filters over it; the top blur is off over the photo at rest and full once the title's row has scrolled away (Inicio B's rule).
        val portadaTop = portada && shown.hero.isNotEmpty()
        val portadaChrome = remember { AuraHomeHeroChrome() }
        val novedadesTopFade = rememberAuraHomeHeroTopFade(listState, portadaTop, portadaChrome) { 1f }
        val selectFilter: (NovedadesFilter) -> Unit = { f ->
            ActionLog.tap(ActionId.NOV_FILTER)
            selectedFilter = f
            expandedKey = null
        }
        val novedadesTitle = stringResource(R.string.tab_novedades)
        val portadaHead: @Composable () -> Unit = {
            NovedadesPortadaTitle(novedadesTitle)
            if (visibleFilters.size > 1) {
                NovedadesPortadaFilters(filters = visibleFilters, selected = filter, onSelect = selectFilter)
            }
        }
        val activeId = mediaMetadata?.id
        val activeAlbumId = mediaMetadata?.album?.id
        val seeAll = stringResource(R.string.novedades_see_all)
        val seeLess = stringResource(R.string.novedades_see_less)
        // The shelf builders run in a non-composable scope, so every title is resolved here.
        val moreReleasesTitle = stringResource(R.string.novedades_more_releases)
        val recentTitle = stringResource(R.string.novedades_recent_releases)
        val comingSoonTitle = stringResource(R.string.novedades_coming_soon)
        val kindTitles = mapOf(
            AuraContentKind.Album to stringResource(R.string.albums),
            AuraContentKind.Ep to stringResource(R.string.novedades_row_eps),
            AuraContentKind.Single to stringResource(R.string.novedades_row_singles),
        )
        // Row 1052: Apple Music's large release rows — two covers across a phone and the next one peeking (Inicio's 150 dp card is
        // its regular size), at the user's Inicio scale; «Ver todo» lays the same cards out in BitChord's grid.
        // Row 1130: «A · Portada y negro»'s 150 dp covers on the black (Inicio's regular card), at the user's Inicio scale.
        // Row 1133 review: on a wide pane of the new design, the sizing rule's cover (N + 30 % across the pane).
        val kindCardWidth = auraWideShelfItemWidthDp(auraWideSizingPaneDp(), AuraWideItem.Cover)?.dp
            ?: ((if (portada) AURA_NEW_HOME_COVER_WIDTH else NOVEDADES_ROW_CARD) * (newHomeScale ?: 1f) * auraSmallPhoneScale(auraWideSizingPaneDp()))

        PullToRefreshBox(
            state = pullRefreshState,
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refreshByUser,
            indicator = {
                AuraPullRefreshIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                )
            },
        ) {
            val insetPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
            LazyColumn(
                state = listState,
                // Row 1151 (review): no bar over the list any more — it starts right under the status bar.
                contentPadding = if (bitChord) auraBitChordContentPadding(insetPadding, auraTabContentTop()) else insetPadding,
                // Row 897: the remote comes back to the shelf it left.
                modifier = Modifier.fillMaxSize().auraTopFadeSource(topFadeHaze, noBar = true).tvFocusRestorer(),
            ) {
                // Row 1130: over the «Portada» photo the title is part of the featured release's item (below).
                if (!portadaTop) item(key = "aura_novedades_header", contentType = "aura_novedades_header") {
                    if (bitChord) {
                        // Row 1032: BitChord's Explore heading — 8 dp above, 14 dp under.
                        AuraBitChordPageTitle(stringResource(R.string.tab_novedades), bottom = 14.dp)
                    } else {
                    AuraScreenHeader(
                        title = stringResource(R.string.tab_novedades),
                        trailing = { AuraTopActions() },
                        collapseTrailing = true,
                        glassActions = true,
                    )
                    }
                }

                // Ronda 5 (premium UX, dueño): la pantalla no tenía NINGÚN estado de carga — mientras
                // loadFeeds() corre (isRefreshing pasa a true al entrar, en onScreenEntered(), antes de
                // cualquier pull-to-refresh manual) no había nada debajo del header. Mismo patrón que
                // Inicio (isLoading && homeSections.isEmpty()): shimmer solo en la carga EN FRÍO, nunca
                // sobre un refresh que ya tiene contenido que mostrar mientras llega el nuevo.
                // Row 970 (screen audit #8): also until the database's first answer — the view model's starting values are
                // empty lists, which looked like an empty radar and flashed «Aún no hay novedades» on a cold entry.
                if (isRefreshing && allShelvesEmpty || !loaded && allShelvesEmpty) {
                    item(key = "aura_novedades_skeleton", contentType = "aura_novedades_skeleton") {
                        ShimmerHost(modifier = Modifier.animateItem()) {
                            NovedadesHeroSkeleton()
                            AuraHomeShelfSkeleton(cardScale = cardScale)
                            repeat(3) { AuraDetailSkeletonRow() }
                        }
                    }
                }

                // Nothing to show and nothing loading: say so, and offer the retry the pull gesture also gives.
                if (!isRefreshing && allShelvesEmpty && loaded) {
                    item(key = "aura_novedades_empty", contentType = "aura_novedades_empty") {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.auraReadableWidth()) {
                            // Row 674: every release the radar had is seen and played (or too old) — not "never loaded".
                            if (radarCaughtUp) {
                                AuraEmpty(text = stringResource(R.string.novedades_caught_up))
                            } else {
                                AuraEmpty(
                                    text = stringResource(R.string.release_radar_empty),
                                    secondary = stringResource(R.string.novedades_empty_hint),
                                )
                            }
                            // Review of row 1130: solid on the «Portada» phone (glass only on what floats).
                            CompositionLocalProvider(LocalAuraSearchSolid provides (portada || LocalAuraSearchSolid.current)) {
                                AuraChip(
                                    text = stringResource(R.string.retry),
                                    selected = false,
                                    // Row 968: the same as the pull — the radar pass too, not only the «Próximamente» scan.
                                    onClick = { ActionLog.tap(ActionId.NOV_RETRY); viewModel.refreshByUser() },
                                )
                            }
                        }
                    }
                }

                // Row 1130: over the «Portada» photo the filters are part of the featured release's item (below).
                if (visibleFilters.size > 1 && !portadaTop) {
                    item(key = "aura_novedades_filters", contentType = "aura_novedades_filters") {
                        if (portada) {
                            // Row 1130 («A · Portada y negro»): solid pills with their icons — the same filters, only those with
                            // something behind them, the same tap.
                            NovedadesPortadaFilters(
                                filters = visibleFilters,
                                selected = filter,
                                onSelect = selectFilter,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        } else {
                        // Owner 2026-12-12 («igualar detalles con Inicio»): Inicio's chip label on a phone (AuraChip, row 1055).
                        AuraBitChordHomeScope(enabled = bitChord, phone = !window.isCompactHeight && window.widthClass == AuraWidthClass.Compact) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = if (bitChord) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 6.dp).tvFocusRestorer(),
                        ) {
                            items(visibleFilters.size, key = { visibleFilters[it].name }) { i ->
                                val f = visibleFilters[i]
                                AuraChip(
                                    text = stringResource(f.labelRes()),
                                    selected = f == filter,
                                    onClick = { selectFilter(f) },
                                )
                            }
                        }
                        }
                        }
                    }
                }

                // Registry 998: «Radar de novedades», this week's list of the followed artists' releases (not under a type filter).
                // Row 1130: on the «Portada» phone it comes right under the featured release (called again after the hero item).
                val weekList = radarList
                val radarListItem: LazyListScope.() -> Unit = { if (weekList != null && radarListSongs.isNotEmpty() && !filtered) {
                    item(key = "aura_novedades_radar_list", contentType = "aura_novedades_radar_list") {
                        val listTitle = stringResource(R.string.radar_playlist_title)
                        if (portada) {
                            // Row 1130 («A · Portada y negro»): a row between thin separators — its cover, the row opens the list,
                            // the accent ▶ plays it all, › says it opens.
                            NovedadesPortadaRadarRow(
                                title = listTitle,
                                subtitle = stringResource(R.string.radar_playlist_subtitle),
                                onOpen = {
                                    ActionLog.tap(ActionId.NOV_RADAR_LIST_OPEN)
                                    navController.navigate("local_playlist/${RadarPlaylist.PLAYLIST_ID}")
                                },
                                onPlayAll = {
                                    ActionLog.tap(ActionId.NOV_RADAR_LIST_PLAY)
                                    auraPlayAllSongs(playerConnection, listTitle, radarListSongs)
                                },
                                cover = {
                                    AuraCover(
                                        thumbnailUrl = weekList.thumbnails.firstOrNull(),
                                        size = NOVEDADES_PORTADA_RADAR_COVER,
                                        seed = weekList.id,
                                        generated = auraGeneratedCoverFor(weekList.playlist),
                                    )
                                },
                                modifier = Modifier.animateItem(),
                            )
                        } else {
                        // Row 1031 (review): BitChord's shelf heading in the new design (the one Inicio draws, with its cover,
                        // «Ver todo» and «Reproducir todo»); the previous design keeps Aura's.
                        CompositionLocalProvider(LocalAuraBitChordHome provides bitChord) { AuraSectionHeader(
                            title = listTitle,
                            label = stringResource(R.string.radar_playlist_subtitle),
                            onClick = {
                                ActionLog.tap(ActionId.NOV_RADAR_LIST_OPEN)
                                navController.navigate("local_playlist/${RadarPlaylist.PLAYLIST_ID}")
                            },
                            onPlayAll = {
                                ActionLog.tap(ActionId.NOV_RADAR_LIST_PLAY)
                                auraPlayAllSongs(playerConnection, listTitle, radarListSongs)
                            },
                            leading = {
                                AuraCover(
                                    thumbnailUrl = weekList.thumbnails.firstOrNull(),
                                    size = 56.dp,
                                    seed = weekList.id,
                                    generated = auraGeneratedCoverFor(weekList.playlist),
                                )
                            },
                            modifier = Modifier.animateItem(),
                        ) }
                        }
                    }
                } }
                if (!portada) radarListItem()

                val hero = shown.hero.firstOrNull()
                if (hero != null) {
                    item(key = "aura_novedades_hero", contentType = "aura_novedades_hero") {
                        // Owner 2026-12-08 («desde algo de Apple Music no puedo ir al artista»): an artist the user does not
                        // follow has no id here; it is looked up by name, as the menu's «Ver artista» does.
                        val onHeroArtist: (() -> Unit)? = hero.artists?.firstOrNull()?.let { artist ->
                            val route = artist.id?.let { "artist/$it" }
                                ?: artist.name.takeIf { it.isNotBlank() }
                                    ?.let { "search/${searchRouteArg(it)}" }
                            route?.let { r -> { navController.navigate(r) } }
                        }
                        val onHeroPlay: () -> Unit = {
                            if (hero.id == activeAlbumId) playerConnection.togglePlayPause() else playAlbum(hero)
                        }
                        SeenWhenVisible(hero.id, markShown) {
                            // Row 1052: the new design on a phone leads with Apple Music's featured release; the wide pane keeps
                            // the hero with the cover beside its text.
                            if (bitChord && !wide) {
                                NovedadesFeatured(
                                    album = hero,
                                    age = ages[hero.id],
                                    date = dates[hero.id],
                                    paneWidth = paneWidth,
                                    isActive = hero.id == activeAlbumId,
                                    isPlaying = isPlaying,
                                    onPlay = onHeroPlay,
                                    onOpen = { openYt(hero) },
                                    onArtist = onHeroArtist,
                                    onMenu = { ytMenu(hero) },
                                    portadaHead = if (portadaTop) portadaHead else null,
                                )
                            } else {
                            NovedadesHero(
                                album = hero,
                                age = ages[hero.id],
                                wide = wide,
                                paneWidth = paneWidth,
                                isActive = hero.id == activeAlbumId,
                                isPlaying = isPlaying,
                                onPlay = onHeroPlay,
                                onOpen = { openYt(hero) },
                                onArtist = onHeroArtist,
                                onMenu = { ytMenu(hero) },
                            )
                            }
                        }
                    }
                }
                if (portada) radarListItem()

                if (bitChord && !wide) {
                    // Row 1052 (owner 2026-12-09, Apple Music's «Novedades», phone only — the wide pane keeps its carousel): after
                    // the featured release, one row per type (Álbumes · EP · Sencillos) of large covers with their release date; «Ver
                    // todo» opens the row as a grid. No row is hidden for being short (`minItems = 1`): one or two make a grid row.
                    kindRows.forEach { (kind, albums) ->
                        novedadesShelf(
                            layout = layout,
                            key = "kind_${kind.name}",
                            title = kindTitles[kind] ?: moreReleasesTitle,
                            count = albums.size,
                            minItems = 1,
                            itemKey = { albums[it].id },
                            seeAllLabel = seeAll,
                            seeLessLabel = seeLess,
                        ) { index, width ->
                            SeenWhenVisible(albums[index].id, markShown) {
                                NovedadesReleaseCard(
                                    album = albums[index],
                                    width = width ?: kindCardWidth,
                                    age = ages[albums[index].id],
                                    date = dates[albums[index].id],
                                    isActive = albums[index].id == activeAlbumId,
                                    isPlaying = isPlaying,
                                    onOpen = openYt,
                                    onMenu = ytMenu,
                                    twoLineTitle = portada,
                                )
                            }
                        }
                    }
                } else {
                    val heroRest = shown.hero.drop(1)
                    val heroRestCarousel: (@Composable () -> Unit)? =
                        if (wide && heroRest.size >= NovedadesShelves.MIN_SHELF_ITEMS) {
                            val carousel: @Composable () -> Unit = {
                                NovedadesWideCarousel(
                                    albums = heroRest,
                                    paneWidth = paneWidth,
                                    screenHeightDp = screenHeightDp,
                                    ages = ages,
                                    activeAlbumId = activeAlbumId,
                                    isPlaying = isPlaying,
                                    onOpen = { openYt(it) },
                                    onMenu = { ytMenu(it) },
                                    onShown = markShown,
                                )
                            }
                            carousel
                        } else {
                            null
                        }
                    novedadesShelf(
                        layout = layout,
                        key = "hero_rest",
                        title = moreReleasesTitle,
                        count = heroRest.size,
                        minItems = 1,
                        itemKey = { heroRest[it].id },
                        seeAllLabel = seeAll,
                        seeLessLabel = seeLess,
                        carouselOverride = heroRestCarousel,
                    ) { index, width ->
                        SeenWhenVisible(heroRest[index].id, markShown) {
                            NovedadesYtCard(
                                item = heroRest[index],
                                width = width,
                                cardScale = shelfScale,
                                newHomeScale = newHomeScale,
                                age = ages[heroRest[index].id],
                                isActive = heroRest[index].id == activeAlbumId,
                                isPlaying = isPlaying,
                                onOpen = openYt,
                                onMenu = ytMenu,
                            )
                        }
                    }

                    novedadesShelf(
                        layout = layout,
                        key = "recent",
                        title = recentTitle,
                        count = shown.radarAlbums.size,
                        itemKey = { shown.radarAlbums[it].id },
                        seeAllLabel = seeAll,
                        seeLessLabel = seeLess,
                        // Row 1032: one row, as every BitChord shelf.
                        twoRowsHeight = if (bitChord) null else auraShelfCardStackHeight(auraTypeVisual(AuraContentKind.Album).shelfWidth * shelfScale),
                    ) { index, width ->
                        SeenWhenVisible(shown.radarAlbums[index].id, markShown) {
                            NovedadesYtCard(
                                item = shown.radarAlbums[index],
                                width = width,
                                cardScale = shelfScale,
                                newHomeScale = newHomeScale,
                                age = ages[shown.radarAlbums[index].id],
                                isActive = shown.radarAlbums[index].id == activeAlbumId,
                                isPlaying = isPlaying,
                                onOpen = openYt,
                                onMenu = ytMenu,
                            )
                        }
                    }
                }
                // 🔴 "Playlists actualizadas" FUERA (punto 9 del dueño, 2026-09-17: *"eliminar la
                // categoría de 'playlists actualizadas' para evitar contenido repetido. Mantener
                // únicamente la sección de novedades"*). Era la única sección de Novedades que no
                // hablaba de lanzamientos: listas que YouTube marca como "actualizadas" y que ya
                // aparecen en Inicio, así que en la práctica repetía contenido de otra pestaña.
                if (portada) {
                    // Row 1130 («A · Portada y negro»): «Próximamente» as rows between thin separators — status, title, artist and
                    // date, «Guardar» and the artist on the right; the row itself is still no button (row 969).
                    novedadesPortadaUpcoming(
                        layout = layout,
                        key = "coming_soon",
                        title = comingSoonTitle,
                        releases = shown.upcoming,
                        seeAllLabel = seeAll,
                        seeLessLabel = seeLess,
                    ) { item ->
                        NovedadesPortadaUpcomingRow(
                            item = item,
                            today = today,
                            latest = latestByCard[item.id],
                            onLatest = openLatest,
                            onPresave = { viewModel.togglePresave(item) },
                            onArtist = upcomingArtistRoute(item)?.let { route -> { viewModel.onUpcomingArtistOpened(item); navController.navigate(route) } },
                        )
                    }
                } else {
                novedadesShelf(
                    layout = layout,
                    key = "coming_soon",
                    title = comingSoonTitle,
                    count = shown.upcoming.size,
                    minItems = 1,
                    itemKey = { shown.upcoming[it].id },
                    seeAllLabel = seeAll,
                    seeLessLabel = seeLess,
                ) { index, width ->
                    val item = shown.upcoming[index]
                    UpcomingCard(
                        item = item,
                        today = today,
                        latest = latestByCard[item.id],
                        onLatest = openLatest,
                        // Row 1032: BitChord's 150 dp card in the new design.
                        width = width ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Album, it, widePane) }
                            ?: (auraTypeVisual(AuraContentKind.Album).shelfWidth * shelfScale),
                        onPresave = { viewModel.togglePresave(item) },
                        onArtist = upcomingArtistRoute(item)?.let { route -> { viewModel.onUpcomingArtistOpened(item); navController.navigate(route) } },
                    )
                }
                }

                // Owner 2026-12-03: after the followed artists' releases, the country's new releases by genre (the user's first).
                if (genresOn && !filtered) {
                    auraGenreReleasesItems(
                        genres = genres,
                        selected = genre,
                        releases = genreShown,
                        countryName = genreCountry,
                        // Row 1032: 150 dp cards in the new design; row 1130: «A · Portada y negro»'s 128 dp covers.
                        // Row 1133: on a wide pane, the sizing rule's cover (the cards are 150 dp × this scale).
                        cardScale = if (portada) NOVEDADES_PORTADA_GENRE_COVER / 150.dp * (newHomeScale ?: 1f)
                        else newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Album, it, widePane) / 150.dp } ?: shelfScale,
                        working = discoveryWorking,
                        onGenre = discoveryViewModel::selectGenre,
                        openAlbum = openGenreAlbum,
                        playSong = playGenreSong,
                        allShownAbove = NovedadesShelves.allShownAbove(genreReleases, genreShown),
                        failed = genreFailed,
                        bitChord = bitChord, // Row 1031 (review): BitChord's heading and 16 dp gutter in the new design.
                        portada = portada,
                    )
                }
            }
        }
        // Row 1032: BitChord's top chrome — the blur over the list's top edge (always on, as on its Explore page). Row 1151: no
        // frosted bar any more (no account pill, Inicio alone has it; row 1037: no title came in on scroll), so the strip covers the
        // status bar and its run only.
        if (bitChord) {
            AuraTopFadeBlur(
                hazeState = topFadeHaze,
                pageColor = { AuraPalette.PageGroundDrawn },
                // Row 1130: none over the «Portada» photo at rest; everywhere else always full, as before.
                topFadeAlpha = novedadesTopFade,
                modifier = Modifier.align(Alignment.TopCenter),
                phoneDetail = auraDetailTopFadeOn(),
                noBar = true,
            )
        }
    }
}

private data class NovedadesUnique(
    val hero: List<AlbumItem>,
    val radarAlbums: List<AlbumItem>,
    val upcoming: List<UpcomingReleaseEntity>,
) {
    /** The same lists after the type filter. [NovedadesFilter.All] is the identity. */
    fun filteredBy(which: NovedadesFilter): NovedadesUnique {
        if (which == NovedadesFilter.All) return this
        fun <T : YTItem> List<T>.keep(): List<T> = this.filter { NovedadesShelves.matches(which, auraContentKind(it)) }
        return NovedadesUnique(
            hero = hero.keep(),
            radarAlbums = radarAlbums.keep(),
            upcoming = if (which == NovedadesFilter.Upcoming) upcoming else emptyList(),
        )
    }
}

private fun NovedadesFilter.labelRes(): Int = when (this) {
    NovedadesFilter.All -> R.string.filter_all
    NovedadesFilter.Albums -> R.string.filter_albums
    NovedadesFilter.SinglesAndEps -> R.string.novedades_filter_singles
    NovedadesFilter.Songs -> R.string.filter_songs
    NovedadesFilter.Upcoming -> R.string.novedades_coming_soon
}

@Composable
private fun ReleaseAge.label(): String = stringResource(
    when (this) {
        ReleaseAge.Today -> R.string.today
        ReleaseAge.Yesterday -> R.string.yesterday
        ReleaseAge.ThisWeek -> R.string.this_week
        ReleaseAge.ThisMonth -> R.string.novedades_this_month
    },
)

// ── Shelves ───────────────────────────────────────────────────────────────────────────────────────

/** What every shelf of the screen needs to know about the pane and the user's choices. */
private class NovedadesShelfLayout(
    val paneWidth: Dp,
    val columns: Int,
    val filtered: Boolean,
    val expandedKey: String?,
    val onToggle: (String) -> Unit,
    /** Row 1032: the new design's BitChord shelves (SectionHeader, 26 dp foot, 16 dp gutter, 12/20 dp grid). */
    val bitChord: Boolean = false,
    /** Row 1130: «A · Portada y negro» on the phone — Inicio B's 21 sp section titles over the rows. */
    val portada: Boolean = false,
)

/**
 * One shelf: a real title with «Ver todo» and either the carousel the shelf always was or — expanded, filtered
 * or too short to scroll — a multi-column grid whose rows are LAZY items of the page (a 60-card grid composes
 * only the rows on screen).
 *
 * [card] draws the item at an index; [width] is null in the carousel (the card keeps its own shelf width) and the
 * cell width in the grid. [onSeeAll] replaces the in-place expansion when a shelf has a screen of its own.
 * [minItems] is [NovedadesShelves.MIN_SHELF_ITEMS] unless the shelf is one the owner never wants hidden.
 */
private fun LazyListScope.novedadesShelf(
    layout: NovedadesShelfLayout,
    key: String,
    title: String,
    count: Int,
    itemKey: (Int) -> Any,
    seeAllLabel: String,
    seeLessLabel: String,
    minItems: Int = NovedadesShelves.MIN_SHELF_ITEMS,
    twoRowsHeight: Dp? = null,
    onSeeAll: (() -> Unit)? = null,
    carouselOverride: (@Composable () -> Unit)? = null,
    card: @Composable (index: Int, width: Dp?) -> Unit,
) {
    // Ver [NovedadesShelves]: un estante con una sola tarjeta no es variedad, es una sección rota
    // con un encabezado que promete más de lo que hay.
    // With a type filter on, a short result is still the answer to what was asked: nothing is hidden.
    if (count < (if (layout.filtered) 1 else minItems)) return
    val expanded = layout.expandedKey == key
    val asGrid = NovedadesShelves.asGrid(layout.filtered, expanded, count)
    val headerKey = "aura_novedades_$key"
    // «Ver todo» only where there is something more to see: a carousel to open, an open grid to close, or
    // the shelf's own destination.
    val action: Pair<String, () -> Unit>? = when {
        onSeeAll != null -> seeAllLabel to onSeeAll
        expanded -> seeLessLabel to { layout.onToggle(key) }
        !asGrid -> seeAllLabel to { layout.onToggle(key) }
        else -> null
    }
    // Row 1032: BitChord's SectionHeader («Ver todo» in titleSmall, primary) and its 26 dp shelf foot.
    val header: @Composable () -> Unit = {
        if (layout.bitChord) {
            AuraBitChordShelfHeader(
                title = title,
                action = action?.first,
                actionDescription = action?.let { "${it.first} · $title" },
                onAction = action?.second,
                // Row 1130: the 21 sp title with the same «Ver todo» / «Ver menos».
                titleStyle = if (layout.portada) auraPortadaSectionTitle() else null,
            )
        } else {
            NovedadesShelfHeader(title = title, action = action)
        }
    }
    val foot = AURA_BC_SHELF_FOOT
    if (!asGrid) {
        item(key = headerKey, contentType = "aura_novedades") {
            Column(if (layout.bitChord) Modifier.padding(bottom = foot) else Modifier) {
                header()
                when {
                    carouselOverride != null -> carouselOverride()
                    twoRowsHeight != null -> AuraDoubleRowShelf(rowHeight = twoRowsHeight, itemCount = count) {
                        items(count, key = itemKey) { card(it, null) }
                    }
                    // Row 1032: BitChord's row (16 dp gutter, 14 dp between cards, right under its heading) on these shelves
                    // only — «Lanzamientos por género» keeps its own Aura heading and chips, so not the whole list.
                    else -> CompositionLocalProvider(
                        LocalAuraShelfMetrics provides if (layout.bitChord) AuraBitChordShelfMetrics else null,
                    ) {
                        AuraShelf {
                            items(count, key = itemKey) { card(it, null) }
                        }
                    }
                }
            }
        }
        return
    }
    item(key = headerKey, contentType = "aura_novedades_grid_header") {
        header()
    }
    // Row 1032: BitChord's libraryGrid — 16 dp gutter, 12 dp between cards, 20 dp between rows.
    val gap = if (layout.bitChord) AURA_BC_GRID_SPACING else AuraSpacing.ShelfItemGap
    val rowGap = if (layout.bitChord) AURA_BC_GRID_ROW_GAP else gap
    val gutter = if (layout.bitChord) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
    val columns = layout.columns
    val cell = (layout.paneWidth - gutter * 2 - gap * (columns - 1)) / columns
    // Row 970 (screen audit #13): every card, no longer the first 60 — with a filter on, the rest could not be reached (nor
    // marked seen). The rows are lazy items: only those on screen are composed.
    items(
        NovedadesShelves.rowCount(count, columns),
        key = { "${headerKey}_row_$it" },
        contentType = { "aura_novedades_grid_row" },
    ) { row ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = gutter,
                    end = gutter,
                    top = if (row == 0) (if (layout.bitChord) 4.dp else AuraSpacing.SectionGap) else rowGap,
                    bottom = if (layout.bitChord && (row + 1) * columns >= count) foot else 0.dp,
                ),
        ) {
            for (col in 0 until columns) {
                val index = row * columns + col
                Box(Modifier.width(cell)) {
                    if (index < count) card(index, cell)
                }
            }
        }
    }
}

/** The section title with its «Ver todo» / «Ver menos» pill. */
@Composable
private fun NovedadesShelfHeader(
    title: String,
    action: Pair<String, () -> Unit>?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AuraSpacing.Gutter, end = 10.dp, top = AuraSpacing.SectionTop),
    ) {
        Text(
            text = title,
            style = AuraType.ContentSection,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        if (action != null) {
            val (label, onClick) = action
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                    .auraTvRing(AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(onClick = onClick, contentDescription = "$label · $title")
                    .padding(start = 12.dp, end = 8.dp),
            ) {
                Text(
                    text = label,
                    style = AuraType.Chip,
                    color = AuraPalette.Teal,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                AuraIconGlyph(
                    icon = AuraIcons.ChevronRight,
                    contentDescription = null,
                    size = 16.dp,
                    tint = AuraPalette.Teal,
                )
            }
        }
    }
}

// ── Cards ─────────────────────────────────────────────────────────────────────────────────────────

/** Half of a card on screen counts as seen: a hero taller than a phone held sideways is never fully visible. */
private const val SEEN_MIN_FRACTION_VISIBLE = 0.5f

/**
 * Row 675 (review): a release is seen when its card is really ON screen. A lazy list also composes the next card
 * ahead of time (prefetch), so composition alone over-counted. The callback runs on layout changes, not per frame.
 */
@Composable
internal fun SeenWhenVisible(id: String, onShown: (String) -> Unit, content: @Composable () -> Unit) {
    // Row 970 (screen audit #1): keyed by the release. The callback reports a box going from hidden to visible, so a slot
    // whose release changed in place (the hero, the grid rows keyed by row number) never reported the new one.
    key(id) {
        Box(Modifier.onVisibilityChanged(minFractionVisible = SEEN_MIN_FRACTION_VISIBLE) { if (it) onShown(id) }) {
            content()
        }
    }
}

/** A YouTube item as a shelf / grid card, with the age pill and the «E» where the data has them. */
@Composable
private fun NovedadesYtCard(
    item: YTItem,
    width: Dp?,
    cardScale: Float,
    age: ReleaseAge?,
    isActive: Boolean,
    isPlaying: Boolean,
    onOpen: (YTItem) -> Unit,
    onMenu: (YTItem) -> Unit,
    newHomeScale: Float? = null,
) {
    val visual = auraTypeVisual(item)
    // In a grid the card takes the cell's width exactly; in a carousel its own shelf width.
    // Row 1032: in the new design the carousel card is the new Inicio's (BitChord's 150 dp cover / 248 dp video).
    // Row 1133: on a wide pane of the new design, the sizing rule's card ([auraWideSizingPaneDp]).
    val scale = if (width != null) width / visual.shelfWidth else newHomeScale?.let { auraNewHomeCardScale(item, it, auraWideSizingPaneDp()) } ?: cardScale
    AuraTypedYtCoverCard(
        item = item,
        cardScale = scale,
        typeLabel = novedadesTypeLabel(visual.kind),
        isActive = isActive,
        isPlaying = isPlaying,
        onClick = { ActionLog.tap(ActionId.NOV_OPEN); onOpen(item) },
        onLongClick = { ActionLog.tap(ActionId.NOV_MENU); onMenu(item) },
        badge = {
            // A video already carries its own pill at the top-left corner.
            // The «E» is drawn before the title by AuraTypedYtCoverCard (explicit = item.explicit): not a second one here.
            NovedadesCoverBadges(
                age = age.takeIf { visual.kind != AuraContentKind.Video },
                explicit = false,
            )
        },
    )
}

/** Row 1052: a type row's card in the new design (Inicio's regular one is [AURA_NEW_HOME_COVER_WIDTH]). */
private val NOVEDADES_ROW_CARD = 170.dp

/**
 * Row 1052 (owner 2026-12-09, Apple Music's «Novedades»): a release in its type's row or «Ver todo» grid — BitChord's shelf card
 * (12 dp corners, title, artist) with the release date under it. The row's title says the type, so the cover carries only the
 * age pill; tap opens, long press opens the same menu («No recomendar» included) as every Novedades card.
 */
@Composable
private fun NovedadesReleaseCard(
    album: AlbumItem,
    width: Dp,
    age: ReleaseAge?,
    date: String?,
    isActive: Boolean,
    isPlaying: Boolean,
    onOpen: (YTItem) -> Unit,
    onMenu: (YTItem) -> Unit,
    /** Row 1130 («A · Portada y negro»): the title may take two lines (Aura's own cover card), so a name is never cut. */
    twoLineTitle: Boolean = false,
) {
    Column(Modifier.width(width)) {
        CompositionLocalProvider(LocalAuraBitChordHome provides !twoLineTitle) {
            AuraCoverCard(
                title = album.title,
                subtitle = album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() },
                explicit = album.explicit,
                thumbnailUrl = album.thumbnail,
                seed = album.id,
                width = width,
                isActive = isActive,
                isPlaying = isPlaying,
                onClick = { ActionLog.tap(ActionId.NOV_OPEN); onOpen(album) },
                onLongClick = { ActionLog.tap(ActionId.NOV_MENU); onMenu(album) },
                badge = { NovedadesCoverBadges(age = age, explicit = false) },
            )
        }
        if (date != null) {
            Text(
                text = date,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** Owner 2026-11-22: every release card says, in words, whether it is a single, an EP or an album. */
@Composable
internal fun novedadesTypeLabel(kind: AuraContentKind): String? = when (kind) {
    AuraContentKind.Single -> stringResource(R.string.novedades_type_single)
    AuraContentKind.Ep -> stringResource(R.string.novedades_type_ep)
    AuraContentKind.Album -> stringResource(R.string.novedades_type_album)
    else -> null
}

/** The age pill (top-left) and the «E» (bottom-right) drawn over a cover. */
@Composable
private fun BoxScope.NovedadesCoverBadges(age: ReleaseAge?, explicit: Boolean) {
    if (age != null) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(AuraShapes.Pill)
                .background(AuraPalette.Ground.copy(alpha = 0.72f))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(
                text = age.label(),
                style = AuraType.QualityBadge,
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                // A narrow card or grid cell: «Esta semana» shrinks to fit instead of being cut.
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = AuraType.QualityBadge.fontSize),
            )
        }
    }
    if (explicit) {
        val description = stringResource(R.string.explicit)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(AuraPalette.Ground.copy(alpha = 0.72f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
                .semantics { contentDescription = description },
        ) {
            Text(
                text = "E",
                style = AuraType.QualityBadge,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

@Composable
private fun UpcomingCard(
    item: UpcomingReleaseEntity,
    today: LocalDate,
    width: Dp,
    onPresave: () -> Unit,
    onArtist: (() -> Unit)? = null,
    latest: ReleaseRadarItem? = null,
    onLatest: (ReleaseRadarItem) -> Unit = {},
) {
    val date = remember(item.releaseEpochMs) {
        LocalDate.ofInstant(Instant.ofEpochMilli(item.releaseEpochMs), ZoneOffset.UTC)
            .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }
    // Asked again when the day turns: «Próximamente · 13 dic» becomes «No disponible aún» on its day.
    val status = key(today) { upcomingStatusLabel(item) }
    Column {
        AuraCoverCard(
            title = item.title,
            subtitle = "${item.artistName} · $date",
            thumbnailUrl = item.artworkUri,
            seed = item.id,
            width = width,
            // Row 969 (owner's decision 2026-12-06): the card itself is not a button — nothing is out yet to open, and the old tap
            // did nothing on almost every card (no YouTube Music album known). «Guardar al estrenarse» below is its action.
            onClick = null,
            badge = {
                // Owner 2026-12-03: «Próximamente · fecha» until it is out; out and not on YouTube Music yet, «No disponible aún».
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = status,
                        style = AuraType.QualityBadge,
                        color = AuraPalette.Teal,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            },
        )
        // Owner 2026-12-12 («demasiado separado… hazlas como botones o algo más estético que vaya con el diseño de Apple Music»): one
        // row of compact glass buttons under the card, as the release page's (row 1030): «Guardar» (white once saved, with its
        // tick) and the artist as a round button. The full action stays in what a screen reader announces.
        // A narrow card (small grid, Inicio without its scale) keeps the icon alone: the full action is what is announced.
        val labelFits = width - (if (onArtist != null) UPCOMING_TOUCH_SIZE + 8.dp else 0.dp) >= UPCOMING_LABEL_MIN_WIDTH
        UpcomingButtons(
            item = item,
            showLabel = labelFits,
            onPresave = onPresave,
            onArtist = onArtist,
            modifier = Modifier
                .width(width)
                .padding(top = 6.dp),
        )
        if (latest != null) UpcomingLatestLink(latest, onLatest, Modifier.width(width))
    }
}

/**
 * Owner 2026-12-21: the artist's latest release already out ([NovedadesShelves.latestBefore]) — said as «Su último estreno», never as
 * a single of the announced record (that cannot be proven without its track list); the tap opens it.
 */
@Composable
private fun UpcomingLatestLink(latest: ReleaseRadarItem, onOpen: (ReleaseRadarItem) -> Unit, modifier: Modifier = Modifier) {
    val text = stringResource(R.string.novedades_latest_release, latest.title)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Pill)
            .clickable(onClickLabel = text, role = Role.Button) { ActionLog.tap(ActionId.NOV_OPEN); onOpen(latest) },
    ) {
        AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 16.dp, tint = AuraPalette.Teal)
        Spacer(Modifier.width(4.dp))
        Text(
            text = text,
            style = AuraType.RowSubtitle,
            color = AuraPalette.Teal,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
    }
}

/**
 * The «Próximamente» buttons: «Guardar» (white with its tick once saved) and the artist as a round button. Shared by the card and,
 * row 1130, «A · Portada y negro»'s rows ([solid] fills, a compact «Guardar» that does not stretch, [buttonSize] to the eye, 48 dp
 * to the touch, one over the other when [stacked]).
 */
@Composable
private fun UpcomingButtons(
    item: UpcomingReleaseEntity,
    showLabel: Boolean,
    onPresave: () -> Unit,
    onArtist: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fillPresave: Boolean = true,
    solid: Boolean = false,
    buttonSize: Dp = UPCOMING_BUTTON_SIZE,
    stacked: Boolean = false,
) {
    val presaveAction = stringResource(if (item.presaved) R.string.action_presaved else R.string.action_presave)
    val ink = if (item.presaved) Color.Black else AuraPalette.OnGround
    // The new design's glass veil; the previous design's plain fill and line (as the album page's buttons). Row 1130: «A · Portada y
    // negro» keeps glass for the account pill, the mini player and the bar only — its buttons are solid.
    val glass = auraBitChordChrome()
    val veil = if (solid) {
        Modifier.background(AuraSearchSolidFill)
    } else if (glass) {
        Modifier.auraRimButton(CircleShape)
    } else {
        Modifier.background(AuraPalette.SurfaceFill).border(1.dp, AuraPalette.SurfaceLine, CircleShape)
    }
    val presave: @Composable (Modifier) -> Unit = { weight ->
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = weight
                .minimumInteractiveComponentSize()
                .height(buttonSize)
                .clip(CircleShape)
                .then(if (item.presaved) Modifier.background(Color.White) else veil)
                .clickable(onClickLabel = presaveAction, role = Role.Button) { ActionLog.tap(ActionId.NOV_PRESAVE); onPresave() }
                .semantics { contentDescription = presaveAction }
                .padding(horizontal = 10.dp),
        ) {
            Icon(
                imageVector = if (item.presaved) AuraIcons.Check else AuraIcons.Plus,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(16.dp),
            )
            if (showLabel) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(if (item.presaved) R.string.saved else R.string.save),
                    style = MaterialTheme.typography.labelMedium,
                    color = ink,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
    }
    // Owner 2026-12-08 («contenido generado por Apple Music no puedo ir al artista desde allí»): the card stays no button
    // (row 969), the artist is reachable from under it.
    val artist: @Composable () -> Unit = {
        if (onArtist != null) {
            val artistAction = stringResource(R.string.go_to_artist)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(buttonSize)
                    .clip(CircleShape)
                    .then(veil)
                    .clickable(onClickLabel = artistAction, role = Role.Button) {
                        ActionLog.tap(ActionId.NOV_UPCOMING_ARTIST)
                        onArtist()
                    },
            ) {
                Icon(
                    imageVector = AuraIcons.Artist,
                    contentDescription = artistAction,
                    tint = AuraPalette.OnGround,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
    if (stacked) {
        Column(horizontalAlignment = Alignment.End, modifier = modifier) {
            presave(Modifier)
            artist()
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier,
        ) {
            presave(if (fillPresave) Modifier.weight(1f) else Modifier)
            artist()
        }
    }
}

/** The «Próximamente» card's buttons: 40 dp to the eye, each still a 48 dp touch target. */
private val UPCOMING_BUTTON_SIZE = 40.dp
private val UPCOMING_TOUCH_SIZE = 48.dp

/** The narrowest «Guardar» button that still shows its word next to the icon (a 150 dp card; narrower, the icon alone). */
private val UPCOMING_LABEL_MIN_WIDTH = 94.dp

/**
 * Where «Ir al artista» of a «Próximamente» card goes: an Apple card carries the Aura (YouTube Music) artist it was found for, so its
 * page; a Spotify card carries a Spotify id, so a search by the artist's name. Null when it names no artist.
 */
internal fun upcomingArtistRoute(item: UpcomingReleaseEntity): String? = when {
    iad1tya.echo.music.releaseradar.AppleReleases.isAppleUpcoming(item) && item.artistId.isNotBlank() -> "artist/${item.artistId}"
    item.artistName.isNotBlank() -> "search/${searchRouteArg(item.artistName)}"
    else -> null
}

/**
 * Owner 2026-12-03: what a «Próximamente» card says — «Próximamente · 4 dic» while its day is ahead; once it is out, «No disponible aún»
 * on an Apple Music card (YouTube Music does not have it yet) and just the date on another source's. Shared with the TV Novedades.
 */
@Composable
internal fun upcomingStatusLabel(item: UpcomingReleaseEntity): String {
    val day = LocalDate.ofInstant(Instant.ofEpochMilli(item.releaseEpochMs), ZoneOffset.UTC)
    if (AppleReleases.showsNotAvailableYet(item, LocalDate.now())) return stringResource(R.string.novedades_not_available_yet)
    val short = remember(day) { day.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) }
    if (!day.isAfter(LocalDate.now())) return short
    // Owner 2026-12-21 (Spotify's countdown): how many days are left, «Mañana · 22 dic» / «En 5 días · 26 dic».
    val daysLeft = ChronoUnit.DAYS.between(LocalDate.now(), day)
    if (daysLeft == 1L) return stringResource(R.string.novedades_upcoming_tomorrow, short)
    return stringResource(R.string.novedades_upcoming_in_days, daysLeft.toInt(), short)
}

/**
 * Today's date for the Novedades screens (phone and TV): one wait until the next midnight while the screen is open — if it ends on
 * the same date (the clock or time zone moved back) it waits again — and a fresh read on every resume (a wait does not count while
 * the phone sleeps). The same wait as Inicio's hero (`rememberAuraHomeHeroPlan`); never a poll.
 */
@Composable
internal fun rememberNovedadesToday(): LocalDate {
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LaunchedEffect(day) {
        var today = LocalDate.now().toEpochDay()
        while (today == day) {
            val now = LocalDateTime.now()
            delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(1L))
            today = LocalDate.now().toEpochDay()
        }
        day = today
    }
    LifecycleResumeEffect(Unit) {
        day = LocalDate.now().toEpochDay()
        onPauseOrDispose { }
    }
    return LocalDate.ofEpochDay(day)
}

// ── Hero ──────────────────────────────────────────────────────────────────────────────────────────

private val NovedadesHeroShape = RoundedCornerShape(24.dp)

/** Phone: the cover never grows past this; wide: the cover beside the text. */
private val NOVEDADES_HERO_PHONE_COVER_MAX = 320.dp
private val NOVEDADES_HERO_WIDE_COVER = 240.dp
private val NOVEDADES_HERO_PADDING = 18.dp

/**
 * The hero's «Reproducir»: the whole release as its own queue, the same album-radio path the classic NewReleaseScreen and the
 * radar's ▶ use. Radar rows have no playlist id, so it is resolved on the tap (one request per tap, never per frame); a failure
 * says so instead of doing nothing. Shared by the Aura Novedades and the TV Novedades.
 */
internal fun novedadesPlayRelease(album: AlbumItem, scope: CoroutineScope, context: Context, playerConnection: PlayerConnection) {
    scope.launch(Dispatchers.IO) {
        val playlistId = album.playlistId.ifBlank {
            YouTube.album(album.id).onFailure { reportException(it) }.getOrNull()?.album?.playlistId.orEmpty()
        }
        withContext(Dispatchers.Main) {
            if (playlistId.isBlank()) {
                Toast.makeText(context, context.getString(R.string.error_unknown), Toast.LENGTH_SHORT).show()
            } else {
                playerConnection.playQueue(
                    YouTubeAlbumRadio(playlistId, contextId = ShuffleContexts.album(album.id)),
                )
            }
        }
    }
}

/**
 * The freshest release, large. A glass plate over the page: the cover itself, decoded tiny and stretched, is the
 * soft backdrop (a 48 px bitmap scaled up IS a blur — no RenderEffect to re-run while the list scrolls), a wash
 * in the COVER'S OWN colours (the same extraction the player and the album page use, once per cover, cached) and
 * the page's ground under the text so it stays legible on any cover. Decorative colours only: the text keeps the
 * app's ink.
 */
@Composable
private fun NovedadesHero(
    album: AlbumItem,
    age: ReleaseAge?,
    wide: Boolean,
    paneWidth: Dp,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onArtist: (() -> Unit)?,
    onMenu: () -> Unit,
) {
    val lean = rememberLeanMode()
    val context = LocalContext.current
    val coverUrl = album.thumbnail
    val coverKey = remember(coverUrl) { AuraCoverFocus.keyOf(coverUrl) }
    LaunchedEffect(coverKey) {
        if (coverUrl.isNotBlank()) AuraBloomCache.ensure(context, coverKey, coverUrl)
    }
    val entry = AuraBloomCache.entry(coverKey)
    // Row 1028: in the new design the wash is the cover's flat TIDAL tone, not its previous colours.
    val flatTone = if (AuraPalette.FlatGround) entry?.flatGround else null
    val tint = flatTone ?: entry?.ground ?: AuraPalette.GroundRaised
    val glow = flatTone ?: entry?.accentSeed ?: AuraPalette.Teal

    val kind = auraContentKind(album)
    val typeLabel = stringResource(
        when (kind) {
            AuraContentKind.Single -> R.string.novedades_type_single
            AuraContentKind.Ep -> R.string.novedades_type_ep
            else -> R.string.novedades_type_album
        },
    )
    val kicker = "${stringResource(R.string.novedades_new_label)} · $typeLabel".uppercase(Locale.ROOT)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter)
            .padding(top = AuraSpacing.SectionGap)
            .clip(NovedadesHeroShape)
            .background(AuraPalette.GroundRaised.copy(alpha = 0.6f))
            .border(1.dp, AuraPalette.SurfaceLine, NovedadesHeroShape),
    ) {
        if (coverUrl.isNotBlank() && !lean) {
            AuraStableCoverImage(
                url = coverUrl,
                contentScale = ContentScale.Crop,
                decodeTo = 48,
                seed = album.id,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.55f),
            )
        }
        // The cover's colours as a wash, then the page's ground rising under the text.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(Brush.linearGradient(listOf(glow.copy(alpha = 0.32f), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        listOf(tint.copy(alpha = 0.25f), AuraPalette.Ground.copy(alpha = 0.72f)),
                    ),
                ),
        )

        val cover: @Composable (Dp) -> Unit = { size ->
            AuraCover(
                thumbnailUrl = coverUrl,
                size = size,
                seed = album.id,
                shape = AuraShapes.Artwork,
                decodeTo = if (lean) 512 else 720,
                modifier = Modifier
                    .auraTvRing(AuraShapes.Artwork)
                    .auraClickableInternal(onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() }, contentDescription = album.title),
            )
        }
        val info: @Composable (Modifier) -> Unit = { modifier ->
            NovedadesHeroInfo(
                album = album,
                kicker = kicker,
                age = age,
                isActive = isActive,
                isPlaying = isPlaying,
                onPlay = onPlay,
                onOpen = onOpen,
                onArtist = onArtist,
                onMenu = onMenu,
                modifier = modifier,
            )
        }

        if (wide) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(NOVEDADES_HERO_PADDING),
            ) {
                cover(NOVEDADES_HERO_WIDE_COVER)
                info(Modifier.weight(1f))
            }
        } else {
            val inner = paneWidth - AuraSpacing.Gutter * 2 - NOVEDADES_HERO_PADDING * 2
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(NOVEDADES_HERO_PADDING),
            ) {
                cover(minOf(inner, NOVEDADES_HERO_PHONE_COVER_MAX))
                info(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun NovedadesHeroInfo(
    album: AlbumItem,
    kicker: String,
    age: ReleaseAge?,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onArtist: (() -> Unit)?,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artistLine = album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AuraSectionLabel(text = kicker, color = AuraPalette.Teal)
        // Registry 978: the «E» sits at the start of the title, as in every list (it was in the date row).
        AuraBadgedTitle(
            text = album.title,
            badge = if (album.explicit) ({ AuraExplicitBadge() }) else null,
            style = AuraType.SheetTitle,
            color = AuraPalette.OnGround,
            maxLines = 3,
        )
        if (artistLine != null) {
            Text(
                text = artistLine,
                style = AuraType.PlayerArtist,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = if (onArtist != null) {
                    Modifier
                        .auraTvRing(AuraShapes.Pill)
                        .clip(AuraShapes.Pill)
                        .auraClickableInternal(onClick = onArtist, contentDescription = artistLine)
                } else {
                    Modifier
                },
            )
        }
        // Date chip and year: only what the data has.
        val year = album.year
        if (age != null || year != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                if (age != null) {
                    Box(
                        modifier = Modifier
                            .clip(AuraShapes.Pill)
                            .background(AuraPalette.Teal.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = age.label(),
                            style = AuraType.QualityBadge,
                            color = AuraPalette.Teal,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                        )
                    }
                }
                if (year != null) {
                    AuraTechnicalText(text = year.toString(), color = AuraPalette.OnGroundMuted)
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
        ) {
            AuraDetailActionButton(
                icon = if (isActive && isPlaying) AuraIcons.Pause else AuraIcons.Play,
                label = stringResource(if (isActive && isPlaying) R.string.pause else R.string.play),
                onClick = { ActionLog.tap(ActionId.NOV_PLAY); onPlay() },
                accent = true,
                modifier = Modifier.weight(1f).auraTvRing(AuraShapes.Pill),
            )
            AuraDetailActionButton(
                icon = AuraIcons.Album,
                label = stringResource(R.string.open),
                onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() },
                accent = false,
                modifier = Modifier.weight(1f).auraTvRing(AuraShapes.Pill),
            )
            AuraDetailCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = { ActionLog.tap(ActionId.NOV_DETAIL_MENU); onMenu() },
                modifier = Modifier.auraTvRing(CircleShape, scaleFocused = 1.06f),
            )
        }
    }
}

/**
 * Row 1052 (owner 2026-12-09, «siempre manteniendo la estética de Apple Music»): the new design's featured release on a phone, as
 * Apple Music's «Novedades» leads — its kind, title and artist over a large cover, then its date and the same Reproducir / Abrir / ⋯
 * and artist link as [NovedadesHero]. The wide pane keeps [NovedadesHero].
 */
@Composable
private fun NovedadesFeatured(
    album: AlbumItem,
    age: ReleaseAge?,
    date: String?,
    paneWidth: Dp,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onArtist: (() -> Unit)?,
    onMenu: () -> Unit,
    /**
     * Row 1130: «A · Portada y negro» on the phone draws [NovedadesPortadaFeatured] instead, with this (the title and the filters)
     * over its photo.
     */
    portadaHead: (@Composable () -> Unit)? = null,
) {
    if (portadaHead != null) {
        NovedadesPortadaFeatured(
            album = album,
            age = age,
            date = date,
            isActive = isActive,
            isPlaying = isPlaying,
            onPlay = onPlay,
            onOpen = onOpen,
            onArtist = onArtist,
            onMenu = onMenu,
            head = portadaHead,
        )
        return
    }
    val lean = rememberLeanMode()
    val typeLabel = novedadesTypeLabel(auraContentKind(album)) ?: stringResource(R.string.novedades_type_album)
    val kicker = "${stringResource(R.string.novedades_new_label)} · $typeLabel".uppercase(Locale.ROOT)
    val artistLine = album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }
    val inner = paneWidth - AURA_BITCHORD_GUTTER * 2
    // A phone held sideways is not «wide» (its height is compact): its cover keeps the hero's cap, centred as the hero's was.
    val coverSize = if (paneWidth < AURA_WIDE_HERO_MIN_WIDTH) inner else minOf(inner, NOVEDADES_HERO_PHONE_COVER_MAX)
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 4.dp, bottom = AURA_BC_SHELF_FOOT),
    ) {
        // Owner 2026-12-12 («igualar detalles con Inicio»): Inicio's strapline over a title (AuraHomeHero, BitChord's bodyMedium).
        Text(text = kicker, style = AuraType.RowSubtitle, color = AuraPalette.Teal, maxLines = 1, overflow = AuraDefaultOverflow)
        AuraBadgedTitle(
            text = album.title,
            badge = if (album.explicit) ({ AuraExplicitBadge() }) else null,
            style = AuraType.SheetTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (artistLine != null) {
            Text(
                text = artistLine,
                style = AuraType.PlayerArtist,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = if (onArtist != null) {
                    Modifier
                        .auraTvRing(AuraShapes.Pill)
                        .clip(AuraShapes.Pill)
                        .auraClickableInternal(onClick = onArtist, contentDescription = artistLine)
                } else {
                    Modifier
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        AuraCover(
            thumbnailUrl = album.thumbnail,
            size = coverSize,
            seed = album.id,
            shape = auraBitChordCardShape(),
            decodeTo = if (lean) 512 else 720,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .auraTvRing(AuraShapes.Artwork)
                .auraClickableInternal(onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() }, contentDescription = album.title),
        )
        listOfNotNull(age?.label(), date).joinToString(" · ").takeIf { it.isNotBlank() }?.let { line ->
            // Owner 2026-12-12: the date in Inicio's row type, as the release cards under it, not the monospace line.
            AuraTechnicalText(text = line, color = AuraPalette.OnGroundMuted, style = AuraType.RowSubtitle, modifier = Modifier.padding(top = 6.dp))
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            AuraDetailActionButton(
                icon = if (isActive && isPlaying) AuraIcons.Pause else AuraIcons.Play,
                label = stringResource(if (isActive && isPlaying) R.string.pause else R.string.play),
                onClick = { ActionLog.tap(ActionId.NOV_PLAY); onPlay() },
                accent = true,
                modifier = Modifier.weight(1f).auraTvRing(AuraShapes.Pill),
            )
            AuraDetailActionButton(
                icon = AuraIcons.Album,
                label = stringResource(R.string.open),
                onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() },
                accent = false,
                modifier = Modifier.weight(1f).auraTvRing(AuraShapes.Pill),
            )
            AuraDetailCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = { ActionLog.tap(ActionId.NOV_DETAIL_MENU); onMenu() },
                modifier = Modifier.auraTvRing(CircleShape, scaleFocused = 1.06f),
            )
        }
    }
}

/** The hero's cold-load placeholder: same plate, no content. */
@Composable
private fun NovedadesHeroSkeleton() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter)
            .padding(top = AuraSpacing.SectionGap)
            .height(300.dp)
            .clip(NovedadesHeroShape)
            .background(AuraPalette.SurfaceFill),
    )
}

// ── «A · Portada y negro» (row 1130) ──────────────────────────────────────────────────────────────

/** Row 1130: how much of the window's height the featured release's photo takes (mock17: 500 of 780 px, as Inicio B's 470). */
private const val NOVEDADES_PORTADA_SHARE = 500f / 780f

/** Row 1130: the covers of the «Radar de novedades» row, of a «Próximamente» row and of «Lanzamientos por género» (mock17). */
private val NOVEDADES_PORTADA_RADAR_COVER = 52.dp
private val NOVEDADES_PORTADA_ROW_COVER = 60.dp
private val NOVEDADES_PORTADA_GENRE_COVER = 128.dp

/** Row 1130: «Próximamente» shows this many rows until «Ver todo» (as «C · Dial» did, row 1116). */
private const val NOVEDADES_PORTADA_UPCOMING_ROWS = 3

/** Row 1130: from this font scale a «Próximamente» row puts its buttons under the text, so no word is cut. */
private const val NOVEDADES_PORTADA_STACK_FONT_SCALE = 1.3f

/** Row 1130: Inicio B's section title (`AuraHomePortadaQuickAccess`'s «Fijadas en inicio»): 21 sp, extra bold. */
@Composable
internal fun auraPortadaSectionTitle(): TextStyle =
    AuraType.ContentSection.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold)

/** The type filters' icons: «Todo», albums, singles and «Próximamente» (the app has no calendar icon: the timer). */
private fun NovedadesFilter.filterIcon(): Int = when (this) {
    NovedadesFilter.All -> R.drawable.grid_view
    NovedadesFilter.Albums -> R.drawable.album
    NovedadesFilter.SinglesAndEps -> R.drawable.music_note
    NovedadesFilter.Songs -> R.drawable.music_note
    NovedadesFilter.Upcoming -> R.drawable.timer
}

/**
 * «Novedades» on the bar's line over the photo, at the page's gutter (row 1151: no account pill on this tab, Inicio alone has it); the
 * title scrolls away with the photo (row 1037).
 */
@Composable
private fun NovedadesPortadaTitle(title: String) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AuraTopBarContentHeight),
    ) {
        Text(
            text = AnnotatedString(title),
            style = AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            // Review of row 1130: the pill's room leaves ~220 dp at a large font on a 360 dp phone; shrink rather than cut.
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = AuraType.ScreenTitle.fontSize),
            modifier = Modifier
                .padding(horizontal = AURA_BITCHORD_GUTTER)
                .semantics { heading() },
        )
    }
}

/** The type filters as solid pills with their icons (Inicio B's mood chips): the chosen one in the accent, a Tab each. */
@Composable
private fun NovedadesPortadaFilters(
    filters: List<NovedadesFilter>,
    selected: NovedadesFilter,
    onSelect: (NovedadesFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        items(filters.size, key = { filters[it].name }) { i ->
            val f = filters[i]
            AuraHomeMoodChip(
                text = stringResource(f.labelRes()),
                selected = f == selected,
                onClick = { onSelect(f) },
                solid = true,
                icon = f.filterIcon(),
            )
        }
    }
}

/**
 * «Radar de novedades · Nueva cada viernes» between two thin separators: the list's cover, the row opens the list, the accent ▶
 * plays it all (the same two actions as the shelf heading it replaces), the › says the row opens.
 */
@Composable
private fun NovedadesPortadaRadarRow(
    title: String,
    subtitle: String,
    onOpen: () -> Unit,
    onPlayAll: () -> Unit,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playAll = stringResource(R.string.play_all)
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 10.dp, bottom = 6.dp),
    ) {
        AuraDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .auraClickableInternal(onClick = onOpen, contentDescription = title)
                .heightIn(min = AuraSpacing.MinTouchTarget)
                .padding(vertical = 12.dp),
        ) {
            cover()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = subtitle,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
            // The mock's 32 dp accent disc in a 48 dp touch target.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(AuraSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .auraClickableInternal(onClick = onPlayAll, contentDescription = playAll)
                    .auraButtonName(playAll),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Teal),
                ) {
                    AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 16.dp, tint = AuraPalette.OnAccent)
                }
            }
            AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGroundMuted)
        }
        AuraDivider()
    }
}

/**
 * The featured release in «A · Portada y negro» (Inicio B's photo): its cover full-bleed from the screen's top edge, faded into the
 * black, with [head] (the title and the filters) over its top and, at its foot, «NUEVO · TIPO», the «E» and the title big, «Artista ›»,
 * «edad · fecha» and Reproducir / Pausa (white) · Abrir · ⋯ (solid) — the same actions, logs and artist link as [NovedadesFeatured],
 * whose phone layout it replaces on the «Portada» phone. Tapping the photo opens the release, as the cover did. Static: no blur, no
 * motion, the same cover request as the featured cover before (720 px, 512 in Modo ligero).
 */
@Composable
private fun NovedadesPortadaFeatured(
    album: AlbumItem,
    age: ReleaseAge?,
    date: String?,
    isActive: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onArtist: (() -> Unit)?,
    onMenu: () -> Unit,
    head: @Composable () -> Unit,
) {
    val lean = rememberLeanMode()
    val photoHeight = (auraWindowInfo().heightDp * NOVEDADES_PORTADA_SHARE).dp
    val statusBar = auraTopBarHeight() - AuraTopBarContentHeight
    val typeLabel = novedadesTypeLabel(auraContentKind(album)) ?: stringResource(R.string.novedades_type_album)
    val kicker = "${stringResource(R.string.novedades_new_label)} · $typeLabel".uppercase(Locale.ROOT)
    val artistLine = album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Inicio B's pull: the item starts at the screen's top edge, under the status bar (row 1151: the list's own top).
            .auraHomeHeroPullUp(auraTabContentTop()),
    ) {
        if (album.thumbnail.isNotBlank()) {
            AuraStableCoverImage(
                url = album.thumbnail,
                contentScale = ContentScale.Crop,
                decodeTo = if (lean || iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.DataSaverEnabledKey, false).value) 512 else 1200,
                seed = album.id,
                // Review of row 1131: on the deep ground (darker further down) the photo's foot dissolves into it, as Inicio B's.
                modifier = Modifier.matchParentSize().then(if (AuraPalette.FlatGround) Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE) else Modifier),
            )
        }
        // Darker under the status bar so its icons read over any cover; clear in the middle; the black rising under the text.
        Box(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val ground = AuraPalette.GroundDrawn
                    // Review of row 1131: on the deep ground only the status bar's stop (the photo's foot dissolves instead).
                    val fade = if (AuraPalette.FlatGround) {
                        Brush.verticalGradient(0f to ground.copy(alpha = 0.45f), 0.26f to Color.Transparent)
                    } else {
                        Brush.verticalGradient(
                            0f to ground.copy(alpha = 0.45f),
                            0.26f to Color.Transparent,
                            0.4f to Color.Transparent,
                            0.72f to ground.copy(alpha = 0.7f),
                            1f to ground,
                        )
                    }
                    onDrawBehind { drawRect(fade) }
                },
        )
        // The photo opens the release (the cover did); the title, filters and buttons on top keep their own taps.
        Box(
            Modifier
                .matchParentSize()
                .auraClickableInternal(onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() }, contentDescription = album.title)
                .auraButtonName(album.title)
                // Review of row 1130: TalkBack reads the title, filters and buttons first, the photo's own tap after them.
                .semantics { traversalIndex = 1f },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = photoHeight),
        ) {
            Spacer(Modifier.height(statusBar))
            head()
            Spacer(Modifier.weight(1f))
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 24.dp, bottom = 8.dp),
            ) {
                Text(
                    text = kicker,
                    style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                    color = AuraPalette.OnGround.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (album.explicit) {
                        AuraExplicitBadge(size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    // Inicio B's big title: 40 sp in up to two lines, smaller only when it does not fit.
                    Text(
                        text = album.title,
                        style = AuraType.ScreenTitle.copy(
                            fontSize = 40.sp,
                            lineHeight = 1.05.em,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-0.035).em,
                        ),
                        color = AuraPalette.OnGround,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 40.sp),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (artistLine != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = if (onArtist != null) {
                            Modifier
                                .heightIn(min = AuraSpacing.MinTouchTarget)
                                .clip(AuraShapes.Pill)
                                .auraClickableInternal(onClick = onArtist, contentDescription = artistLine)
                        } else {
                            Modifier
                        },
                    ) {
                        Text(
                            text = artistLine,
                            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                            color = AuraPalette.OnGround,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (onArtist != null) {
                            AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 16.dp, tint = AuraPalette.OnGroundMuted)
                        }
                    }
                }
                listOfNotNull(age?.label(), date).joinToString(" · ").takeIf { it.isNotBlank() }?.let { line ->
                    Text(
                        text = line,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 10.dp),
                ) {
                    val playLabel = stringResource(if (isActive && isPlaying) R.string.pause else R.string.play)
                    NovedadesPortadaButton(
                        icon = if (isActive && isPlaying) AuraIcons.Pause else AuraIcons.Play,
                        label = playLabel,
                        description = playLabel,
                        primary = true,
                        onClick = { ActionLog.tap(ActionId.NOV_PLAY); onPlay() },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val openLabel = stringResource(R.string.open)
                    NovedadesPortadaButton(
                        icon = AuraIcons.Album,
                        label = openLabel,
                        description = openLabel,
                        primary = false,
                        onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    NovedadesPortadaButton(
                        icon = AuraIcons.More,
                        label = null,
                        description = stringResource(R.string.more_options),
                        primary = false,
                        onClick = { ActionLog.tap(ActionId.NOV_DETAIL_MENU); onMenu() },
                    )
                }
            }
        }
    }
}

/**
 * A button of the featured release in «A · Portada y negro»: white with dark ink for the main one, solid (no glass) for the others;
 * [label] null = a round button with the icon alone, named by [description]. 40 dp to the eye, 48 dp to the touch.
 */
@Composable
internal fun NovedadesPortadaButton(
    icon: ImageVector,
    label: String?,
    description: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = if (primary) Color.Black else AuraPalette.OnGround
    val shape = if (label == null) CircleShape else AuraShapes.Pill
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .auraClickableInternal(onClick = onClick, contentDescription = description)
            .then(if (label == null) Modifier.auraButtonName(description) else Modifier),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 40.dp)
                .widthIn(min = 40.dp)
                .clip(shape)
                .background(if (primary) Color.White else AuraSearchSolidFill)
                .padding(horizontal = if (label == null) 0.dp else 16.dp),
        ) {
            AuraIconGlyph(icon = icon, contentDescription = null, size = 18.dp, tint = ink)
            if (label != null) {
                Spacer(Modifier.width(7.dp))
                Text(
                    text = label,
                    style = AuraType.Chip.copy(fontWeight = FontWeight.Bold),
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = AuraType.Chip.fontSize),
                )
            }
        }
    }
}

/**
 * «Próximamente» in «A · Portada y negro»: Inicio B's 21 sp title with «Ver todo» / «Ver menos» and its releases as rows between
 * thin separators. The first [NOVEDADES_PORTADA_UPCOMING_ROWS] until «Ver todo», every row under the «Próximamente» filter — as the
 * shelf's carousel and grid before. Each row is a lazy item.
 */
private fun LazyListScope.novedadesPortadaUpcoming(
    layout: NovedadesShelfLayout,
    key: String,
    title: String,
    releases: List<UpcomingReleaseEntity>,
    seeAllLabel: String,
    seeLessLabel: String,
    row: @Composable (item: UpcomingReleaseEntity) -> Unit,
) {
    if (releases.isEmpty()) return
    val expanded = layout.expandedKey == key
    val all = layout.filtered || expanded || releases.size <= NOVEDADES_PORTADA_UPCOMING_ROWS
    val shown = if (all) releases else releases.take(NOVEDADES_PORTADA_UPCOMING_ROWS)
    val action: Pair<String, () -> Unit>? = when {
        expanded -> seeLessLabel to { layout.onToggle(key) }
        !all -> seeAllLabel to { layout.onToggle(key) }
        else -> null
    }
    val headerKey = "aura_novedades_$key"
    item(key = headerKey, contentType = "aura_novedades_portada_label") {
        AuraBitChordShelfHeader(
            title = title,
            action = action?.first,
            actionDescription = action?.let { "${it.first} · $title" },
            onAction = action?.second,
            titleStyle = auraPortadaSectionTitle(),
        )
    }
    items(
        shown.size,
        key = { "${headerKey}_${shown[it].id}" },
        contentType = { "aura_novedades_portada_upcoming" },
    ) { index ->
        Column(
            Modifier.padding(
                start = AURA_BITCHORD_GUTTER,
                end = AURA_BITCHORD_GUTTER,
                bottom = if (index == shown.lastIndex) AURA_BC_SHELF_FOOT else 0.dp,
            ),
        ) {
            if (index == 0) AuraDivider()
            row(shown[index])
            AuraDivider()
        }
    }
}

/**
 * One «Próximamente» release in «A · Portada y negro»: cover, the status in the accent («Próximamente · 19 dic» / «No disponible
 * aún»), title, artist and date; «Guardar» ↔ «Guardado» over the artist's button on the right (under the text, side by side, from a
 * 130 % font). The row is no button (row 969).
 */
@Composable
private fun NovedadesPortadaUpcomingRow(
    item: UpcomingReleaseEntity,
    today: LocalDate,
    onPresave: () -> Unit,
    onArtist: (() -> Unit)?,
    latest: ReleaseRadarItem? = null,
    onLatest: (ReleaseRadarItem) -> Unit = {},
) {
    val date = remember(item.releaseEpochMs) {
        LocalDate.ofInstant(Instant.ofEpochMilli(item.releaseEpochMs), ZoneOffset.UTC)
            .format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
    }
    // Asked again when the day turns, as the card's pill.
    val status = key(today) { upcomingStatusLabel(item) }
    val below = LocalDensity.current.fontScale >= NOVEDADES_PORTADA_STACK_FONT_SCALE
    val buttons: @Composable (Modifier) -> Unit = { modifier ->
        UpcomingButtons(
            item = item,
            showLabel = true,
            onPresave = onPresave,
            onArtist = onArtist,
            modifier = modifier,
            fillPresave = false,
            solid = true,
            buttonSize = 34.dp,
            stacked = !below,
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AuraCover(thumbnailUrl = item.artworkUri, size = NOVEDADES_PORTADA_ROW_COVER, seed = item.id)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = status,
                    style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold),
                    color = AuraPalette.Teal,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = item.title,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                if (item.artistName.isNotBlank()) {
                    Text(
                        text = item.artistName,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
                Text(
                    text = date,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundFaint,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            if (!below) {
                Spacer(Modifier.width(8.dp))
                buttons(Modifier)
            }
        }
        if (below) buttons(Modifier.align(Alignment.End).padding(top = 6.dp))
        if (latest != null) UpcomingLatestLink(latest, onLatest, Modifier.padding(start = NOVEDADES_PORTADA_ROW_COVER + 12.dp))
    }
}

// ── Wide carousel ─────────────────────────────────────────────────────────────────────────────────

private val NovedadesCarouselScrim: Brush = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.7f)),
)

/**
 * «Más estrenos» on a wide pane: Inicio's carousel (registry 447, 461) — the multi-browse strategy lays several
 * masked, rounded cards of the same size across the width, the next ones peeking smaller — with the release's
 * title and artist over its cover. The re-key on the count is the guard Inicio documents: a CarouselState laid out
 * for another count renders blank.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun NovedadesWideCarousel(
    albums: List<AlbumItem>,
    paneWidth: Dp,
    screenHeightDp: Int,
    ages: Map<String, ReleaseAge>,
    activeAlbumId: String?,
    isPlaying: Boolean,
    onOpen: (AlbumItem) -> Unit,
    onMenu: (AlbumItem) -> Unit,
    onShown: (String) -> Unit,
) {
    val size = auraWideHeroCardSize(paneWidth, screenHeightDp)
    key(albums.size) {
        val state = rememberCarouselState { albums.size }
        HorizontalMultiBrowseCarousel(
            state = state,
            preferredItemWidth = size.width,
            itemSpacing = 8.dp,
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AuraSpacing.SectionGap)
                .height(size.height),
        ) { index ->
            val album = albums.getOrNull(index)
            // Row 970 (screen audit #1): keyed by the release, like the shelves, so the seen callback reports a new one.
            if (album != null) key(album.id) {
                val age = ages[album.id]
                val placeholder = remember(album.id) { AuraPalette.coverPlaceholder(album.id) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onVisibilityChanged(minFractionVisible = SEEN_MIN_FRACTION_VISIBLE) { if (it) onShown(album.id) }
                        .auraTvRing(AuraShapes.Card)
                        .maskClip(AuraShapes.Card)
                        .maskBorder(BorderStroke(1.dp, AuraPalette.SurfaceLine), AuraShapes.Card)
                        .background(placeholder)
                        .combinedClickable(
                            onClick = { ActionLog.tap(ActionId.NOV_OPEN); onOpen(album) },
                            onClickLabel = album.title,
                            onLongClick = { ActionLog.tap(ActionId.NOV_MENU); onMenu(album) },
                        ),
                ) {
                    if (album.thumbnail.isNotBlank()) {
                        AuraStableCoverImage(
                            url = album.thumbnail,
                            contentScale = ContentScale.Crop,
                            decodeTo = 640,
                            seed = album.id,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(Modifier.fillMaxSize().background(NovedadesCarouselScrim))
                    if (album.id == activeAlbumId && isPlaying) {
                        AuraPlayingBars(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp),
                        )
                    }
                    NovedadesCoverBadges(age = age, explicit = album.explicit)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 12.dp),
                    ) {
                        Text(
                            text = album.title,
                            style = AuraType.RowTitle,
                            color = AuraPalette.OnGround,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                        )
                        listOfNotNull(novedadesTypeLabel(auraContentKind(album)), album.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() })
                            .joinToString(" · ").takeIf { it.isNotBlank() }?.let {
                            Text(
                                text = it,
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGroundMuted,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Row 675 + owner 2026-12-02: the Novedades visit ends when its entry has left the back stack, not when a screen opens on top. */
internal fun novedadesVisitEnds(entryId: String?, backStackIds: List<String>): Boolean =
    entryId == null || entryId !in backStackIds

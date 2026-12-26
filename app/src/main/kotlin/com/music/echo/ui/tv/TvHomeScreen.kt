package iad1tya.echo.music.ui.tv

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.HomeHybridDefault
import iad1tya.echo.music.constants.HomeHybridKey
import iad1tya.echo.music.constants.ShowSpeedDialKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.newui.AuraHeroKind
import iad1tya.echo.music.ui.newui.AuraHomeMode
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraMusicRequestCard
import iad1tya.echo.music.ui.newui.AuraWrappedHomeCard
import iad1tya.echo.music.ui.newui.auraPlayAllSongs
import iad1tya.echo.music.ui.newui.auraHomePins
import iad1tya.echo.music.ui.newui.auraPlayAllYtSongs
import iad1tya.echo.music.ui.newui.auraPlaySeasonalList
import iad1tya.echo.music.ui.newui.auraSeasonTitle
import iad1tya.echo.music.ui.newui.buildAuraHomeFeed
import iad1tya.echo.music.ui.newui.rememberAuraPinnedCovers
import iad1tya.echo.music.ui.screens.DownloadedOnlyView
import iad1tya.echo.music.ui.screens.HomeSection
import iad1tya.echo.music.ui.screens.NetworkReload
import iad1tya.echo.music.ui.screens.computeHomeSections
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.HomeViewModel
import iad1tya.echo.music.viewmodels.SeasonalHomeViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Inicio on the TV (the reference's Inicio): the focused card's artwork fills the upper right of the screen, faded into the
 * ground, with its title, kind and description at the top left; below, one titled shelf after another. The shelves are the
 * Aura Inicio's own ([buildAuraHomeFeed] over the same [HomeViewModel], the same «already shown» rule and the same section
 * order), so the TV shows the same feed as the phone, and every card plays, opens and long-presses into the same menus.
 */
@Composable
internal fun TvHomeScreen(
    navController: NavController,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val scope = rememberCoroutineScope()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val quickPicks by viewModel.quickPicks.collectAsState()
    val forgottenFavorites by viewModel.forgottenFavorites.collectAsState()
    val keepListening by viewModel.keepListening.collectAsState()
    val similarRecommendations by viewModel.similarRecommendations.collectAsState()
    val accountPlaylists by viewModel.accountPlaylists.collectAsState()
    val homePage by viewModel.homePage.collectAsState()
    val explorePage by viewModel.explorePage.collectAsState()
    val dailyMixes by viewModel.dailyMixes.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val monthTop by viewModel.monthTop.collectAsState()
    val oneYearAgo by viewModel.oneYearAgo.collectAsState() // Row 1680
    val lastYearFavorites by viewModel.lastYearFavorites.collectAsState()
    val ytmShelves by viewModel.ytmShelves.collectAsState()
    val timeOfDayMix by viewModel.timeOfDayMix.collectAsState()
    val aiRecommendedSongs by viewModel.aiRecommendedSongs.collectAsState()
    val weeklyDiscoverySongs by viewModel.weeklyDiscoverySongs.collectAsState()
    val communityPlaylists by viewModel.communityPlaylists.collectAsState()
    val newFromArtists by viewModel.newFromArtists.collectAsState()
    val genreMix by viewModel.genreMix.collectAsState()
    val pinnedPodcasts by viewModel.pinnedPodcasts.collectAsState()
    val speedDialItems by viewModel.speedDialItems.collectAsState()
    val selectedChip by viewModel.selectedChip.collectAsState()
    val isRandomizing by viewModel.isRandomizing.collectAsState()

    val perfOn by rememberPreference(HighPerformanceModeKey, false)
    val offlineState = rememberOfflineState()
    // Owner 2026-12-18 (no switches): the smart daily order always (no «Orden aleatorio»), and Inicio always taste-based (no «Todo»).
    val randomizeHomeOrder = false
    val (showSpeedDial) = rememberPreference(ShowSpeedDialKey, true)
    val tasteOnlyHome = true
    val (homeHybrid) = rememberPreference(HomeHybridKey, HomeHybridDefault)
    val homeMode = AuraHomeMode.of(tasteOnlyHome, homeHybrid)
    LaunchedEffect(tasteOnlyHome) { viewModel.setCommunityShelfShown(!tasteOnlyHome) }
    val topSize by rememberPreference(TopSize, "50")
    var randomSeed by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }

    // The Aura Inicio's own effects: reload when the network returns or the feed is stale, a mood chip drives the radio,
    // Back clears a mood chip, more of the feed near the end.
    NetworkReload(onReload = { if (homePage == null && quickPicks.isNullOrEmpty()) viewModel.refresh() })
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.reloadFeedIfStale()
        onPauseOrDispose { }
    }
    // Row 1678 (owner 2026-12-18, «Inicio que no se repite»), as on the phone: a new visit on each return, the free shelves rotate by
    // today's date, and what was shown often and never touched is read once per visit, off the main thread.
    val context = androidx.compose.ui.platform.LocalContext.current
    var homeDay by remember { mutableStateOf(java.time.LocalDate.now().toEpochDay()) }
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
        sunkIds = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { iad1tya.echo.music.reco.HomeImpressions.sunkNow(context) }
    }
    LaunchedEffect(mediaMetadata?.id) { iad1tya.echo.music.reco.HomeImpressions.tapped(context, mediaMetadata?.id) }
    LaunchedEffect(selectedChip) {
        val chip = selectedChip
        if (chip != null) playerConnection.setActiveMood(params = chip.endpoint?.params, title = chip.title)
        else playerConnection.setActiveMood(null, null)
    }
    if (selectedChip != null) BackHandler { viewModel.toggleChip(selectedChip) }

    // Owner 2026-12-18: both generated lists always on, no switch.
    val aiSongs = aiRecommendedSongs
    val weeklySongs = weeklyDiscoverySongs
    val weeklyReady = !weeklySongs.isNullOrEmpty()
    val aiReady = !aiSongs.isNullOrEmpty()
    val pins = remember(speedDialItems, showSpeedDial, weeklyReady, aiReady) { auraHomePins(speedDialItems, showSpeedDial, weeklyReady, aiReady) }
    val pinCovers = rememberAuraPinnedCovers(pins)
    // Row 2263: the cover peeking out of each quick card, each a different one when there is.
    val database = LocalDatabase.current
    val likedCovers by remember(database) { database.latestLikedCovers(TV_QUICK_PLACES) }.collectAsState(initial = emptyList())
    val downloadedCovers by remember(database) { database.latestDownloadedCovers(TV_QUICK_PLACES) }.collectAsState(initial = emptyList())
    val quickCovers = remember(likedCovers, downloadedCovers, monthTop, quickPicks) {
        tvQuickCovers(listOf(likedCovers, downloadedCovers, monthTop.map { it.song.thumbnailUrl }, quickPicks.orEmpty().map { it.song.thumbnailUrl }))
    }
    // Owner 2026-12-08: the season's playlists, as on the phone: once Inicio's own shelves are there, never in Performance mode
    // nor offline.
    val seasonalViewModel: SeasonalHomeViewModel = hiltViewModel()
    val seasonalShelf by seasonalViewModel.shelf.collectAsState()
    val seasonalOn = !perfOn && !offlineState.offline && (homePage != null || quickPicks != null)
    androidx.lifecycle.compose.LifecycleResumeEffect(seasonalOn) {
        if (seasonalOn) seasonalViewModel.load()
        onPauseOrDispose { }
    }
    val homeSections = remember(
        randomizeHomeOrder, randomSeed, tasteOnlyHome, homeMode, perfOn, ytmShelves, keepListening, newFromArtists, dailyMixes,
        genreMix, similarRecommendations, forgottenFavorites, monthTop, pinnedPodcasts, accountPlaylists,
        communityPlaylists, homePage?.sections, explorePage?.moodAndGenres, seasonalShelf, homeDay, timeOfDayMix,
        oneYearAgo, lastYearFavorites,
    ) {
        val used = ytmShelves?.usedSections.orEmpty()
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
            hasAccountPlaylists = !accountPlaylists.isNullOrEmpty(),
            hasCommunity = !communityPlaylists.isNullOrEmpty(),
            homePageSectionIndexes = homePage?.sections.orEmpty().indices.filter { it !in used },
            hasMoodAndGenres = explorePage?.moodAndGenres != null,
            hasSeasonal = !seasonalShelf?.playlists.isNullOrEmpty(),
            hasDayMix = !timeOfDayMix?.songs.isNullOrEmpty(),
            hasOneYearAgo = oneYearAgo.isNotEmpty(),
            hasLastYearFavorites = !lastYearFavorites?.songs.isNullOrEmpty(),
        ).let { sections ->
            // Row 1678: the free shelves change order once a day; «Orden aleatorio» keeps its own.
            if (randomizeHomeOrder) sections else iad1tya.echo.music.ui.screens.HomeShelfRotation.rotate(sections, homeDay)
        }
    }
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

    // Row 2262: the first cards with artwork, whatever their shelf, for a hero shelf that is empty or still loading.
    val spareTiles = remember(feed, kinds) {
        sequence<TvTile> {
            feed.hero?.forEach { yield(it.toTvTile(kinds)) }
            feed.keepListeningYt?.forEach { yield(it.toTvTile(kinds)) }
            feed.keepListeningLocal?.forEach { yield(it.toTvTile(kinds)) }
            feed.mixesYt?.forEach { yield(it.toTvTile(kinds)) }
            feed.newFromArtists?.forEach { yield(it.toTvTile(kinds)) }
            feed.discoverYt.forEach { shelf -> shelf.forEach { yield(it.toTvTile(kinds)) } }
            feed.rawSections.values.forEach { shelf -> shelf.forEach { yield(it.toTvTile(kinds)) } }
            feed.pins.forEach { yield(it.toTvTile(kinds)) }
        }.filter { !it.artworkUrl.isNullOrBlank() }.take(TV_BACKDROP_SPARES).toList()
    }
    val heroSeed = feed.hero?.firstOrNull()?.toTvTile(kinds) ?: spareTiles.firstOrNull()

    if (offlineState.offline) {
        // The downloaded-only Inicio, exactly as the Aura Inicio shows it (UI_INVENTORY §10.1), with the remote's ring.
        Box(Modifier.fillMaxSize().tvGround()) {
            // Fainter than online: this Inicio's list runs over the picture.
            TvHomeBackdrop(rememberUpdatedState(heroSeed), spareTiles, strength = 0.45f)
            AuraTvFocusScope {
                DownloadedOnlyView(navController = navController, automatic = offlineState.automatic, ownGround = false)
            }
        }
        return
    }

    // «Mezcla de tu gusto» (UI_INVENTORY §10): the same view-model calls as the Aura quick access; a second press cancels.
    var surpriseJob by remember { mutableStateOf<Job?>(null) }
    val onSurprise: () -> Unit = {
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
                    viewModel.getRandomItem()?.let { actions.openYt(it) }
                }
            }
        }
    }

    // The hero follows the focused card, once it has rested there (no image per card while running along a shelf).
    // The focused card, WRITTEN by the cards and READ only by the backdrop and the hero below: a D-pad move recomposes those
    // two, never the whole screen.
    // Inicio is never bare (owner 2026-12-05: «el Inicio está sin fondo hasta que paso por la sección de Para ti»): until the
    // remote rests on a card, the first card of the hero shelf, whatever its kind — and a newer feed's first card, while the
    // remote still has not chosen one. Both kept across navigation: back on Inicio, the card the remote left, from the first frame.
    val focus = rememberSaveable(stateSaver = TvFocusTileSaver) { mutableStateOf(heroSeed) }
    var chosen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(heroSeed) {
        if (heroSeed != null && !chosen) focus.value = heroSeed
    }
    val listState = rememberLazyListState()
    // The hero folds by the FOCUS, never by the scroll: folding it by the list's own scroll resized the list, which scrolled it
    // back, which unfolded it again — Inicio shook up and down while it loaded (owner 2026-12-04). Written by focus callbacks only.
    var listFocused by remember { mutableStateOf(false) }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    // Saved: coming back to Inicio, the hero is as it was when the remote left the list.
    var heroOpen by rememberSaveable { mutableStateOf(true) }
    val heroRow: (String) -> Modifier = { key ->
        Modifier.onFocusChanged { if (it.hasFocus) focusedRow = key else if (focusedRow == key) focusedRow = null }
    }
    // Owner 2026-12-26 («Tu año» cut in half in Inicio): no row is ever left cut above the focused one ([tvWholeRow]). The heights
    // are plain fields, read only while a focus move scrolls the list.
    val density = LocalDensity.current
    val head = remember { TvHomeHead() }
    val currentHasChips by rememberUpdatedState(!homePage?.chips.isNullOrEmpty())
    val wholeRow: (String, Boolean) -> Modifier = { key, isTop ->
        Modifier.tvWholeRow(
            density = density,
            above = {
                when {
                    key == "tv_home_chips" -> head.wrapped
                    key == "tv_home_quick" || isTop -> head.wrapped + if (currentHasChips) head.chips else 0
                    else -> 0
                }
            },
            // The list's height once the hero has folded or opened for this row, never one of its animation.
            viewport = { head.page - if (isTop) with(density) { TvHomeHeroHeight.roundToPx() } else 0 },
        )
    }
    val endRoom = remember { mutableStateOf(48.dp) }
    val listPadding = remember { TvEndPadding(endRoom) }
    LaunchedEffect(density) {
        snapshotFlow {
            val info = listState.layoutInfo
            val rows = info.visibleItemsInfo
            if (rows.isEmpty() || rows.last().index != info.totalItemsCount - 1) null
            else tvEndRoom(info.viewportSize.height, rows.asReversed().map { it.size })
        }.collect { room -> if (room != null) endRoom.value = with(density) { room.toDp() } }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index to listState.layoutInfo.totalItemsCount }
            .collect { (last, total) ->
                if (!perfOn && last != null && last >= total - 2) viewModel.loadMoreYouTubeItems(homePage?.continuation)
            }
    }
    LaunchedEffect(Unit) {
        // A refresh re-rolls the randomized order, as on the phone.
        viewModel.isRefreshing.collect { if (it) randomSeed = System.currentTimeMillis() }
    }

    val shelfReady = !feed.hero.isNullOrEmpty() || homePage != null || !keepListening.isNullOrEmpty()
    memory.RestoreFocus(ready = shelfReady)
    // The tab pressed again: back to the top, the remote on the first row (the chips, the first mood shelf or «Acceso rápido» —
    // whichever the list starts with).
    memory.ScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    val topKey = when {
        !homePage?.chips.isNullOrEmpty() -> "tv_home_chips"
        selectedChip != null -> "tv_mood_" + homePage?.sections.orEmpty().indexOfFirst { it.items.isNotEmpty() }
        else -> "tv_home_quick"
    }
    // Focus away from the list (top bar, a menu, the player) keeps the hero as it was. Only a focus move rewrites it: a first row
    // that changes while loading (the chips arriving) never folds the hero by itself.
    val currentTopKey by rememberUpdatedState(topKey)
    LaunchedEffect(Unit) {
        snapshotFlow { listFocused to focusedRow }.collect { (inList, row) ->
            if (inList) heroOpen = row == "tv_home_wrapped" || row == currentTopKey
        }
    }
    // «Reproducir todo» of a shelf: the Aura Inicio's own calls ([auraPlayAllSongs], [auraPlayAllYtSongs]).
    val playAllSongs: (String, List<Song>) -> () -> Unit = { title, songs ->
        { ActionLog.tap(ActionId.TV_HOME_PLAY_ALL); auraPlayAllSongs(playerConnection, title, songs) }
    }
    val playAllYt: (String, List<YTItem>) -> (() -> Unit)? = { title, items ->
        val play: () -> Unit = { ActionLog.tap(ActionId.TV_HOME_PLAY_ALL); auraPlayAllYtSongs(playerConnection, title, items) }
        play.takeIf { items.any { it is SongItem } }
    }

    val ytShelf: LazyListScope.(String, String, List<YTItem>, (() -> Unit)?, (() -> Unit)?) -> Unit = { key, title, list, seeAll, playAll ->
        item(key = key, contentType = TV_HOME_SHELF) {
            TvShelf(
                title = title,
                onPlayAll = playAll,
                modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).tvTop(memory, key == topKey).then(heroRow(key)).then(wholeRow(key, key == topKey)),
            ) {
                items(list.distinctBy { it.id }, key = { it.id }) { yt ->
                    val tile = yt.toTvTile(kinds)
                    TvCard(
                        tile = tile,
                        memory = memory,
                        active = yt.id == mediaMetadata?.id || yt.id == mediaMetadata?.album?.id,
                        onFocused = { focus.value = tile; chosen = true },
                        onClick = {
                            // Owner 2026-12-08: a list of the seasonal shelf starts playing at once; every other card opens.
                            if (key == TV_SEASONAL_KEY && yt is PlaylistItem) {
                                ActionLog.tap(ActionId.TV_HOME_SEASONAL)
                                iad1tya.echo.music.reco.HomeImpressions.tapped(context, yt.id) // Row 1678 (fresh review)
                                auraPlaySeasonalList(playerConnection, yt)
                            } else {
                                ActionLog.tap(ActionId.TV_HOME_ITEM)
                                iad1tya.echo.music.reco.HomeImpressions.tapped(context, yt.id) // Row 1678
                                actions.openYt(yt)
                            }
                        },
                        onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuYt(yt) },
                    )
                }
                if (seeAll != null) item(key = "see_all") { TvSeeAllCard(onClick = seeAll) }
            }
            iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, list.map { it.id })
        }
    }
    val songShelf: LazyListScope.(String, String, List<Song>, (() -> Unit)?) -> Unit = { key, title, songs, seeAll ->
        item(key = key, contentType = TV_HOME_SHELF) {
            TvShelf(
                title = title,
                onPlayAll = playAllSongs(title, songs),
                modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).tvTop(memory, key == topKey).then(wholeRow(key, key == topKey)),
            ) {
                items(songs.distinctBy { it.id }, key = { it.id }) { song ->
                    val tile = song.toTvTile(kinds)
                    TvCard(
                        tile = tile,
                        memory = memory,
                        active = song.id == mediaMetadata?.id,
                        onFocused = { focus.value = tile; chosen = true },
                        onClick = { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openLocal(song) },
                        onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuLocal(song) },
                    )
                }
                if (seeAll != null) item(key = "see_all") { TvSeeAllCard(onClick = seeAll) }
            }
            iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, songs.map { it.id })
        }
    }

    // Row 1679 (fresh review): the hero that is the day's mix says its name, as on the phone.
    val forYouTitle = if (feed.heroKind == AuraHeroKind.TIME_OF_DAY) {
        iad1tya.echo.music.ui.newui.auraDayMixTitle(timeOfDayMix, feed.heroDayMixLabel)
    } else {
        stringResource(if (feed.heroKind == AuraHeroKind.RECENTS) R.string.home_recently_played else R.string.home_for_you)
    }
    val requestTile = TvTile(
        key = "tv_quick_request",
        title = stringResource(R.string.music_request_label),
        subtitle = stringResource(R.string.music_request_card_subtitle),
        artworkUrl = null,
    )
    val likedTitle = stringResource(R.string.liked)
    val downloadedTitle = stringResource(R.string.offline)
    val topTitle = stringResource(R.string.my_top)
    val surpriseTitle = stringResource(R.string.home_quick_surprise_hint)
    val pinnedLabel = stringResource(R.string.speed_dial)
    val keepTitle = stringResource(R.string.keep_listening)
    val newFromTitle = stringResource(R.string.home_new_from_artists)
    val mixesTitle = stringResource(R.string.home_your_mixes)
    val seasonalTitle = seasonalShelf?.season?.let { stringResource(auraSeasonTitle(it)) }
    val discoverTitle = stringResource(R.string.home_discover)
    val similarTitle = stringResource(R.string.similar_to)
    val forgottenTitle = stringResource(R.string.forgotten_favorites)
    val dayMixTitle = iad1tya.echo.music.ui.newui.auraDayMixTitle(timeOfDayMix, feed.dayMixLabel) // Row 1679
    val monthTitle = stringResource(R.string.home_on_repeat)
    val oneYearAgoTitle = stringResource(R.string.home_one_year_ago) // Row 1680
    val lastYearTitle = stringResource(R.string.home_year_favorites, lastYearFavorites?.year ?: 0)
    val podcastsTitle = stringResource(R.string.home_your_podcasts)
    val accountTitle = stringResource(R.string.your_youtube_playlists)
    val communityTitle = stringResource(R.string.from_the_community)
    val moodsTitle = stringResource(R.string.mood_and_genres)
    val dailyMixTitles = feed.localMixes.map { mix ->
        if (mix.daily != null) stringResource(R.string.home_daily_mix, mix.dailyIndex + 1)
        else stringResource(R.string.home_genre_mix, mix.genre?.genre.orEmpty())
    }
    val topSubtitle = pluralStringResource(R.plurals.n_song, topSize.toIntOrNull() ?: 50, topSize.toIntOrNull() ?: 50)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .onSizeChanged { head.page = it.height },
    ) {
        TvHomeBackdrop(focus, spareTiles)
        // Away from the first row the hero folds away (Android TV's immersive list): a 540 dp screen shows more shelves.
        // Shown while the remote is on «Tu año en Aura» or on the first row ([topKey]).
        val heroHeight = animateDpAsState(if (heroOpen) TvHomeHeroHeight else 0.dp, tween(TV_FOCUS_ENTER_MS, easing = TvEase), label = "tvHeroHeight")
        // Inicio's colour is its backdrop's own wash (row 940), never a second one from the playing cover on top of it.
        // Row 1678 (fresh review): only what this visit's shelves really showed counts ([AuraHomeSeenSink]).
        val homeSeen = remember(homeVisit) { iad1tya.echo.music.ui.newui.AuraHomeSeenSink(context) { listState.isScrollInProgress } }
        // Fresh review 2: the hero folding or a new feed moves the shelves without a scroll; they look again once it settles.
        LaunchedEffect(homeSeen, heroOpen, feed) { homeSeen.layoutChanged() }
        CompositionLocalProvider(iad1tya.echo.music.ui.newui.LocalAuraHomeSeen provides homeSeen) { Column(Modifier.fillMaxSize()) {
            TvHomeHero(focus, Modifier.tvFoldedHeight(TvHomeHeroHeight) { heroHeight.value })
            LazyColumn(
                state = listState,
                contentPadding = listPadding,
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { listFocused = it.hasFocus }
                    // First time on Inicio the remote lands on the first row; afterwards on the card it left.
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                // «Tu año en Aura» like Spotify's Wrapped (owner 2026-12-03): the Aura Inicio's own banner (December 1 – January 16,
                // nothing otherwise), the FIRST row under the hero, centred and at most TvWrappedMaxWidth wide; the remote reaches it.
                // Its rule and actions, drawn as a TV banner (row 963: TV buttons and focus, not the phone's hero).
                item(key = "tv_home_wrapped") {
                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxWidth().onSizeChanged { head.wrapped = it.height }.padding(horizontal = TvSpacing.Edge).then(heroRow("tv_home_wrapped")).then(wholeRow("tv_home_wrapped", true)),
                    ) {
                        AuraTvFocusScope {
                            AuraWrappedHomeCard(
                                navController = navController,
                                modifier = Modifier
                                    .widthIn(max = TvWrappedMaxWidth)
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                banner = { modifier, year, onStart, onDismiss -> TvWrappedHomeBanner(year, onStart, onDismiss, modifier) },
                            )
                        }
                    }
                }

                homePage?.chips?.takeIf { it.isNotEmpty() }?.let { chips ->
                    item(key = "tv_home_chips") {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
                            modifier = Modifier.onSizeChanged { head.chips = it.height }.padding(bottom = 12.dp).focusRestorer().tvTop(memory, topKey == "tv_home_chips").then(heroRow("tv_home_chips")).then(wholeRow("tv_home_chips", true)),
                        ) {
                            items(chips, key = { it.title }) { chip ->
                                TvChip(
                                    text = chip.title,
                                    selected = selectedChip == chip,
                                    onClick = { ActionLog.tap(ActionId.TV_HOME_CHIP); viewModel.toggleChip(chip) },
                                )
                            }
                        }
                    }
                }

                if (selectedChip != null) {
                    // A mood chip's own page: the feed sections YouTube returned for it.
                    homePage?.sections.orEmpty().forEachIndexed { index, section ->
                        if (section.items.isNotEmpty()) {
                            ytShelf("tv_mood_$index", section.title, section.items, null, playAllYt(section.title, section.items))
                        }
                    }
                    return@LazyColumn
                }

                // Acceso rápido, right under the chips (row 2263, owner 2026-12-24, design A): one row of poster cards — «Pedir
                // música», the Aura Inicio's four places and the playlists pinned to Inicio.
                item(key = "tv_home_quick") {
                    val quick = buildList<TvQuickEntry> {
                        add(TvQuickEntry(TvTile("tv_quick_liked", likedTitle, null, null, icon = AuraIcons.HeartFilled), TvPosters.Liked.copy(coverUrl = quickCovers[0])) {
                            ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("auto_playlist/liked")
                        })
                        add(TvQuickEntry(TvTile("tv_quick_downloaded", downloadedTitle, null, null, icon = AuraIcons.Downloaded), TvPosters.Downloaded.copy(coverUrl = quickCovers[1])) {
                            ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("auto_playlist/downloaded")
                        })
                        add(TvQuickEntry(TvTile("tv_quick_top", topTitle, topSubtitle, null, icon = AuraIcons.Music), TvPosters.Top.copy(coverUrl = quickCovers[2])) {
                            ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("top_playlist/$topSize")
                        })
                        add(
                            TvQuickEntry(
                                TvTile("tv_quick_surprise", stringResource(R.string.shuffle), surpriseTitle, null, icon = AuraIcons.Shuffle),
                                TvPosters.Shuffle.copy(coverUrl = quickCovers[3]),
                                active = isRandomizing,
                            ) { ActionLog.tap(ActionId.TV_HOME_SURPRISE); onSurprise() },
                        )
                        pins.forEach { pin ->
                            add(
                                TvQuickEntry(
                                    tile = pin.toTvTile(kinds).copy(key = "pin_" + pin.id, subtitle = pinnedLabel, generated = pinCovers[pin.id]),
                                    onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuYt(pin) },
                                ) { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openYt(pin) },
                            )
                        }
                    }
                    // A plain Row, not a lazy one: «Pedir música»'s card runs the request (its pause and its music coming in) and
                    // must not leave the composition while the remote is at the other end of the row.
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(TvPosterGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRestorer()
                            .tvTop(memory, topKey == "tv_home_quick")
                            .then(heroRow("tv_home_quick"))
                            .then(wholeRow("tv_home_quick", topKey == "tv_home_quick"))
                            // The scroll is the focus group the restorer above needs; a second one between them breaks it.
                            .horizontalScroll(rememberScrollState())
                            .padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = TvSpacing.ShelfGap + 8.dp),
                    ) {
                        // «Pedir música» (UI_INVENTORY §10; T9, owner 2026-12-06: «tiene que estar adecuada a la interfaz de TV»):
                        // the first card of the row, twice as wide; OK opens its full-screen page.
                        AuraMusicRequestCard(
                            modifier = Modifier.onFocusChanged { if (it.isFocused) { focus.value = requestTile; chosen = true } },
                            tv = true,
                        )
                        quick.forEach { entry ->
                            TvQuickTile(
                                tile = entry.tile,
                                look = entry.look,
                                memory = memory,
                                active = entry.active,
                                onFocused = { focus.value = entry.heroTile; chosen = true },
                                onClick = entry.onClick,
                                onLongClick = entry.onLongClick,
                            )
                        }
                    }
                }

                feed.hero?.takeIf { it.isNotEmpty() }?.let { hero ->
                    songShelf("tv_home_hero", forYouTitle, hero, null)
                }

                for (section in homeSections) {
                    when (section) {
                        HomeSection.KeepListening -> {
                            feed.keepListeningYt?.let { ytShelf("tv_keep_yt", keepTitle, it, null, null) }
                            feed.keepListeningLocal?.let { local ->
                                item(key = "tv_keep_local", contentType = TV_HOME_SHELF) {
                                    TvShelf(title = keepTitle, modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).then(wholeRow("tv_keep_local", false))) {
                                        items(local, key = { it.id }) { li ->
                                            val tile = li.toTvTile(kinds)
                                            TvCard(
                                                tile = tile,
                                                memory = memory,
                                                onFocused = { focus.value = tile; chosen = true },
                                                onClick = { ActionLog.tap(ActionId.TV_HOME_ITEM); iad1tya.echo.music.reco.HomeImpressions.tapped(context, li.id); actions.openLocal(li) },
                                                onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuLocal(li) },
                                            )
                                        }
                                    }
                                    iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, local.map { it.id })
                                }
                            }
                        }
                        HomeSection.NewFromArtists -> feed.newFromArtists?.let { ytShelf("tv_new_from", newFromTitle, it, null, null) }
                        HomeSection.Mixes -> {
                            feed.mixesYt?.let { ytShelf("tv_mixes_yt", mixesTitle, it, null, null) }
                            feed.localMixes.forEachIndexed { i, mix ->
                                val title = dailyMixTitles.getOrNull(i) ?: mixesTitle
                                mix.daily?.let { daily ->
                                    val items = daily.items.map { it.recommendation }
                                    ytShelf("tv_daily_mix_$i", title, items, null, playAllYt(title, items))
                                }
                                mix.genre?.let { genre -> songShelf("tv_genre_mix_$i", title, genre.songs, null) }
                            }
                        }
                        HomeSection.Seasonal -> feed.seasonal?.let { lists ->
                            seasonalTitle?.let { title -> ytShelf(TV_SEASONAL_KEY, title, lists, null, null) }
                        }
                        HomeSection.Discover -> {
                            feed.discoverYt.forEachIndexed { i, shelf -> ytShelf("tv_discover_$i", discoverTitle, shelf, null, null) }
                            feed.discoverLocal.forEachIndexed { i, rec ->
                                ytShelf("tv_similar_$i", "$similarTitle ${rec.title.title}", rec.items, null, playAllYt(rec.title.title, rec.items))
                            }
                        }
                        HomeSection.DayMix -> feed.dayMix?.let { songShelf("tv_day_mix", dayMixTitle, it, null) }
                        HomeSection.ForgottenFavorites -> feed.forgotten?.let { songShelf("tv_forgotten", forgottenTitle, it, null) }
                        HomeSection.MonthTop -> feed.monthTop?.let { songShelf("tv_month_top", monthTitle, it, null) }
                        HomeSection.OneYearAgo -> feed.oneYearAgo?.let { songShelf("tv_one_year_ago", oneYearAgoTitle, it, null) }
                        HomeSection.LastYearFavorites -> feed.lastYearFavorites?.let { songShelf("tv_last_year", lastYearTitle, it, null) }
                        HomeSection.Podcasts -> if (pinnedPodcasts.isNotEmpty()) {
                            item(key = "tv_podcasts", contentType = TV_HOME_SHELF) {
                                TvShelf(title = podcastsTitle, modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).then(wholeRow("tv_podcasts", false))) {
                                    items(pinnedPodcasts, key = { it.id }) { show ->
                                        val tile = TvTile(show.id, show.title, show.author, show.artworkUrl)
                                        TvCard(
                                            tile = tile,
                                            memory = memory,
                                            onFocused = { focus.value = tile; chosen = true },
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_HOME_ITEM)
                                                navController.navigate(
                                                    "podcasts?feedUrl=" + java.net.URLEncoder.encode(show.feedUrl, "UTF-8"),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        HomeSection.AccountPlaylists -> feed.accountPlaylists?.let { lists ->
                            ytShelf("tv_account", accountTitle, lists, {
                                ActionLog.tap(ActionId.TV_HOME_SEE_ALL)
                                navController.navigate("account")
                            }, null)
                        }
                        HomeSection.FromTheCommunity -> feed.community?.let { community ->
                            ytShelf("tv_community", communityTitle, community.map { it.playlist }, null, null)
                        }
                        is HomeSection.HomePageSection -> feed.rawSections[section.index]?.let { sectionItems ->
                            val title = homePage?.sections?.getOrNull(section.index)?.title.orEmpty()
                            ytShelf("tv_yt_section_${section.index}", title, sectionItems, null, playAllYt(title, sectionItems))
                        }
                        HomeSection.MoodAndGenres -> explorePage?.moodAndGenres?.takeIf { it.isNotEmpty() }?.let { moods ->
                            item(key = "tv_moods", contentType = "tv_moods") {
                                Column(Modifier.padding(bottom = TvSpacing.ShelfGap).then(wholeRow("tv_moods", false))) {
                                    TvSectionTitle(moodsTitle, Modifier.padding(bottom = 12.dp))
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
                                        modifier = Modifier.focusRestorer(),
                                    ) {
                                        items(moods, key = { it.title }) { mood ->
                                            TvChip(
                                                text = mood.title,
                                                selected = false,
                                                onClick = {
                                                    ActionLog.tap(ActionId.TV_HOME_CHIP)
                                                    navController.navigate(
                                                        "youtube_browse/${mood.endpoint.browseId}?params=${mood.endpoint.params}",
                                                    )
                                                },
                                            )
                                        }
                                        item(key = "all_moods") {
                                            TvChip(
                                                text = stringResource(R.string.novedades_see_all),
                                                selected = false,
                                                onClick = { ActionLog.tap(ActionId.TV_HOME_SEE_ALL); navController.navigate("mood_and_genres") },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } }
    }
}

/** Inicio's hero, at its full height (folded to 0 when the list leaves the top). */
internal val TvHomeHeroHeight = 200.dp

/** The px heights of Inicio's page and of the rows over «Acceso rápido» (0: not there). Plain fields: nothing is drawn from them. */
private class TvHomeHead {
    var page: Int = 0
    var wrapped: Int = 0
    var chips: Int = 0
}

/** Only a bottom padding, read while the list measures: a new [room] never recomposes Inicio. */
private class TvEndPadding(private val room: State<Dp>) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateTopPadding(): Dp = 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateBottomPadding(): Dp = room.value
}

/** 982 (T19): the slot type all of Inicio's shelves share, so a shelf scrolled away is reused by another shelf only. */
private const val TV_HOME_SHELF = "tv_home_shelf"

/** The seasonal shelf's key: its cards play their list instead of opening it (owner 2026-12-08). */
private const val TV_SEASONAL_KEY = "tv_seasonal"

/**
 * Inicio's focused card across navigation: what the backdrop and the hero draw of it (its glyph is drawn by the card only).
 * Row 1236 fifth review: with its [TvTile.listArt], so a list's backdrop comes back cut; a state saved before it reads false.
 */
internal val TvFocusTileSaver = listSaver<TvTile?, Any?>(
    save = { tile ->
        if (tile == null) {
            emptyList()
        } else {
            listOf(tile.key, tile.title, tile.subtitle, tile.artworkUrl, tile.round, tile.description, tile.listArt)
        }
    },
    restore = {
        TvTile(
            key = it[0] as String,
            title = it[1] as String,
            subtitle = it[2] as String?,
            artworkUrl = it[3] as String?,
            round = it[4] as Boolean,
            description = it[5] as String?,
            listArt = it.getOrNull(6) as? Boolean ?: false,
        )
    },
)

/**
 * The backdrop of Inicio: the focused card's artwork once the focus rests ([rememberTvDebounced]), over its colours; reads the
 * focus HERE. Row 2262 (owner 2026-12-24: «el Inicio nunca se tiene que quedar sin ningún fondo»): an artwork is painted only once
 * it has loaded, the one before stays until then, and with none painted yet the [fallbacks], what is playing and the last visit's
 * artwork are tried in turn; under them, Aura's own colours ([TvBackdrop]'s wash).
 */
@Composable
private fun TvHomeBackdrop(focus: State<TvTile?>, fallbacks: List<TvTile>, strength: Float = 1f) {
    val context = LocalContext.current
    val focused = rememberTvDebounced(focus.value)?.backdropArt()
    val playing = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value?.thumbnailUrl
    var painted by remember { mutableStateOf(TvHomeArt.painted) }
    // The one of the visit before is drawn at once, but only counts once it has loaded again (it may have left the cache).
    var verified by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var redraw by remember { mutableIntStateOf(0) }
    // Back online: what could not be loaded is asked again.
    var attempt by remember { mutableIntStateOf(0) }
    NetworkReload(onReload = { attempt++ })
    val spare = remember(fallbacks, playing) {
        fallbacks.mapNotNull { it.backdropArt() } + listOfNotNull(playing?.takeIf { it.isNotBlank() }?.let { TvBackdropArt(it) })
    }
    // The spare ones only count while nothing has loaded: a feed growing afterwards never restarts the focused card's load.
    LaunchedEffect(focused, attempt, if (verified) null else spare) {
        val last = if (painted == null) withContext(Dispatchers.IO) { TvHomeArt.saved(context) } else null
        for (art in tvBackdropCandidates(focused, painted.takeIf { verified }, listOfNotNull(painted) + spare + listOfNotNull(last))) {
            if (verified && art == painted) break
            if (tvBackdropLoads(context, art)) {
                if (broken && art == painted) redraw++
                broken = false
                painted = art
                verified = true
                TvHomeArt.keep(context, art)
                break
            }
            if (art == painted) broken = true
        }
    }
    // Dimmed inside the bleed: a layer outside it would cut the part under the top bar.
    val place = Modifier.tvBleedUnderTopBar().then(if (strength < 1f) Modifier.graphicsLayer { alpha = strength } else Modifier)
    key(redraw) {
        TvBackdrop(url = painted?.url, modifier = place, wash = true, listArt = painted?.listArt == true)
    }
}

/** The artwork Inicio last painted: for its first frame when the remote comes back, and (saved) for the next cold start. */
private object TvHomeArt {
    var painted: TvBackdropArt? = null
        private set

    fun keep(context: Context, art: TvBackdropArt) {
        painted = art
        prefs(context).edit().putString("url", art.url).putBoolean("listArt", art.listArt).apply()
    }

    fun saved(context: Context): TvBackdropArt? =
        prefs(context).getString("url", null)?.let { TvBackdropArt(it, prefs(context).getBoolean("listArt", false)) }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("tv_home_backdrop", Context.MODE_PRIVATE)
}

/** Artworks of the feed kept at hand for a backdrop whose own card has none. */
private const val TV_BACKDROP_SPARES = 6

/** The hero text of Inicio, following the same rested focus; reads the focus HERE. */
@Composable
private fun TvHomeHero(focus: State<TvTile?>, modifier: Modifier) {
    val heroTile = rememberTvDebounced(focus.value)
    TvHero(tile = heroTile, modifier = modifier)
}

/** Title, kind and description of the focused card, at the top left (the reference's «Smooth Jazz 2000»). */
@Composable
internal fun TvHero(tile: TvTile?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth(0.55f)
            .padding(start = TvSpacing.Edge, top = 24.dp, end = 24.dp),
    ) {
        if (tile == null) return@Column
        Text(tile.title, style = TvType.Hero, color = TvColors.OnGround, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!tile.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(tile.subtitle, style = TvType.Label, color = TvColors.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!tile.description.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(tile.description, style = TvType.Body, color = TvColors.OnGroundMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The last card of a shelf whose phone header opens a full list («ver todo»). */
@Composable
internal fun TvSeeAllCard(onClick: () -> Unit) {
    TvCard(
        tile = TvTile(key = "tv_see_all", title = stringResource(R.string.novedades_see_all), subtitle = null, artworkUrl = null, icon = AuraIcons.ChevronRight),
        onClick = onClick,
    )
}

/** Inicio's places with a cover peeking out: the covers asked for each, so four different ones can be found. */
private const val TV_QUICK_PLACES = 4

/** One cover per place, in order: its first one no other place took yet, else its first; null without covers. Pure, for test. */
internal fun tvQuickCovers(places: List<List<String?>>): List<String?> {
    val taken = mutableSetOf<String>()
    return places.map { covers ->
        val own = covers.filterNot { it.isNullOrBlank() }
        (own.firstOrNull { it !in taken } ?: own.firstOrNull())?.also { taken += it }
    }
}

/** One quick card of Inicio: its colours (none: its whole cover), and what OK and the long press do. */
private class TvQuickEntry(
    val tile: TvTile,
    val look: TvPosterLook? = null,
    val active: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
) {
    /** What the hero and the backdrop show while the remote is on it: a place takes the cover peeking out of its card. */
    val heroTile: TvTile get() = if (look == null) tile else tile.copy(artworkUrl = look.coverUrl)
}

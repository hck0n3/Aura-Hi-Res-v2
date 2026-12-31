package iad1tya.echo.music.ui.tv

import com.music.innertube.pages.HomePage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.ui.player.PlayingSongCover
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.CanvasThumbnailAnimationKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.ui.newui.AuraCoverFocus
import iad1tya.echo.music.ui.newui.AuraHomeHeroLoop
import iad1tya.echo.music.ui.newui.AuraHomeHeroPlan
import iad1tya.echo.music.ui.newui.AuraTopPickExtra
import iad1tya.echo.music.ui.newui.AuraTopPicksSource
import iad1tya.echo.music.ui.newui.auraGreetingFor
import iad1tya.echo.music.ui.newui.rememberAuraGenreArtUrl
import iad1tya.echo.music.ui.newui.rememberAuraHomeHeroPlan
import iad1tya.echo.music.ui.newui.style
import iad1tya.echo.music.ui.newui.titleRes
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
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
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberPowerSaveMode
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
    var moodTarget by remember { mutableStateOf<TvMoodMove?>(null) }
    if (selectedChip != null) BackHandler { moodTarget = TvMoodMove(null, homePage); viewModel.toggleChip(selectedChip) }

    // Owner 2026-12-18: both generated lists always on, no switch.
    val aiSongs = aiRecommendedSongs
    val weeklySongs = weeklyDiscoverySongs
    val weeklyReady = !weeklySongs.isNullOrEmpty()
    val aiReady = !aiSongs.isNullOrEmpty()
    val pins = remember(speedDialItems, showSpeedDial, weeklyReady, aiReady) { auraHomePins(speedDialItems, showSpeedDial, weeklyReady, aiReady) }
    val pinCovers = rememberAuraPinnedCovers(pins)
    val database = LocalDatabase.current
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
    // «Tu sonido de hoy»: the day's artist is Inicio's own backdrop while the remote is on the first page.
    val heroPlan = rememberAuraHomeHeroPlan(enabled = !offlineState.offline, songs = quickPicks)
    val dayTile = heroPlan?.let { TvTile(key = TV_HOME_TOP, title = it.leadName.orEmpty(), subtitle = null, artworkUrl = it.photo, round = true) }
    val heroSeed = dayTile ?: feed.hero?.firstOrNull()?.toTvTile(kinds) ?: spareTiles.firstOrNull()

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
    // The tab pressed again: back to the top, the remote on the first page.
    memory.ScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // A mood opens its shelves on the pages below: the remote goes to the first one, and Back returns it to the moods.
    val moodShelf = remember { FocusRequester() }
    val moodTiles = remember { FocusRequester() }
    val moodPages = homePage?.sections.orEmpty().count { it.items.isNotEmpty() }
    val moodRow = if (homePage?.chips.isNullOrEmpty()) 1 else 2
    LaunchedEffect(moodTarget, selectedChip, homePage) {
        // The chip changes first and its page just after: until then the shelves are still the ones of [TvMoodMove.from].
        val move = moodTarget ?: return@LaunchedEffect
        val opening = move.chip != null
        if (move.chip != selectedChip || move.from === homePage || (opening && moodPages == 0)) return@LaunchedEffect
        listState.animateScrollToItem(if (opening) moodRow else moodRow - 1)
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (tvRequestFocus(if (opening) moodShelf else moodTiles)) {
                moodTarget = null
                return@LaunchedEffect
            }
            delay(50)
        }
        moodTarget = null
    }
    // «Reproducir todo» of a shelf: the Aura Inicio's own calls ([auraPlayAllSongs], [auraPlayAllYtSongs]).
    val playAllSongs: (String, List<Song>) -> () -> Unit = { title, songs ->
        { ActionLog.tap(ActionId.TV_HOME_PLAY_ALL); auraPlayAllSongs(playerConnection, title, songs) }
    }
    val playAllYt: (String, List<YTItem>) -> (() -> Unit)? = { title, items ->
        val play: () -> Unit = { ActionLog.tap(ActionId.TV_HOME_PLAY_ALL); auraPlayAllYtSongs(playerConnection, title, items) }
        play.takeIf { items.any { it is SongItem } }
    }

    val firstMood = "tv_mood_" + homePage?.sections.orEmpty().indexOfFirst { it.items.isNotEmpty() }
    val ytShelf: LazyListScope.(String, String, List<YTItem>, (() -> Unit)?, (() -> Unit)?) -> Unit = { key, title, list, seeAll, playAll ->
        item(key = key, contentType = TV_HOME_SHELF) {
            TvPage(listState, key, hero = { TvHomeHero(focus) }) { TvShelf(
                title = title,
                onPlayAll = playAll,
                modifier = if (key == firstMood) Modifier.focusRequester(moodShelf).focusGroup() else Modifier,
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
            } }
            iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, list.map { it.id })
        }
    }
    val songShelf: LazyListScope.(String, String, List<Song>, (() -> Unit)?) -> Unit = { key, title, songs, seeAll ->
        item(key = key, contentType = TV_HOME_SHELF) {
            TvPage(listState, key, hero = { TvHomeHero(focus) }) { TvShelf(
                title = title,
                onPlayAll = playAllSongs(title, songs),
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
            } }
            iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, songs.map { it.id })
        }
    }

    // Row 1679 (fresh review): the hero that is the day's mix says its name, as on the phone.
    val forYouTitle = if (feed.heroKind == AuraHeroKind.TIME_OF_DAY) {
        iad1tya.echo.music.ui.newui.auraDayMixTitle(timeOfDayMix, feed.heroDayMixLabel)
    } else {
        stringResource(if (feed.heroKind == AuraHeroKind.RECENTS) R.string.home_recently_played else R.string.home_for_you)
    }
    val likedTitle = stringResource(R.string.home_pill_liked)
    val downloadedTitle = stringResource(R.string.offline)
    val topTitle = stringResource(R.string.my_top)
    val shuffleTitle = stringResource(R.string.shuffle)
    val pinnedLabel = stringResource(R.string.speed_dial)
    val madeForYou = stringResource(R.string.aura_top_pick_made_for_you)
    val moodForYou = stringResource(R.string.aura_top_pick_mood_for_you)
    val discoveryTitle = stringResource(R.string.aura_top_pick_discovery_station)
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
    val moodsPageTitle = stringResource(R.string.home_bc_find_your_mood)
    val seeAllTitle = stringResource(R.string.novedades_see_all)
    val dailyMixTitles = feed.localMixes.map { mix ->
        if (mix.daily != null) stringResource(R.string.home_daily_mix, mix.dailyIndex + 1)
        else stringResource(R.string.home_genre_mix, mix.genre?.genre.orEmpty())
    }
    val places = listOf(
        TvPlace("home_liked", likedTitle, AuraIcons.HeartFilled, TvPlaces.Liked) { ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("auto_playlist/liked") },
        TvPlace("home_top", topTitle, AuraIcons.Music, TvPlaces.Top) { ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("top_playlist/$topSize") },
        TvPlace("home_downloaded", downloadedTitle, AuraIcons.Downloaded, TvPlaces.Downloaded) {
            ActionLog.tap(ActionId.TV_HOME_QUICK); navController.navigate("auto_playlist/downloaded")
        },
        TvPlace("home_shuffle", shuffleTitle, AuraIcons.Shuffle, TvPlaces.Shuffle, busy = isRandomizing) { ActionLog.tap(ActionId.TV_HOME_SURPRISE); onSurprise() },
    )

    // «Destacados para ti», as on the phone's row (row 1054): asked for once Inicio's own shelves are there, never with Ahorro de datos,
    // in Performance mode nor offline.
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val picksOn = !perfOn && !dataSaver && !feed.hero.isNullOrEmpty()
    val picksReady = homePage != null || quickPicks != null
    val pickMixes = rememberUpdatedState(feed.mixesYt.orEmpty())
    androidx.lifecycle.compose.LifecycleResumeEffect(picksOn, picksReady) {
        val loading = if (picksOn && picksReady) scope.launch { AuraTopPicksSource.load(context, database) { pickMixes.value } } else null
        onPauseOrDispose { loading?.cancel() }
    }
    val pickRow by AuraTopPicksSource.row.collectAsState()
    val pickMixIds = AuraTopPicksSource.mixIds(pickRow.takeIf { picksOn })
    val playPick: (AuraTopPickExtra, String) -> Unit = { pick, shown ->
        ActionLog.tap(ActionId.TV_HOME_ITEM)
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
    }
    val heroCovers = feed.hero.orEmpty().mapNotNull { it.song.thumbnailUrl?.takeIf(String::isNotBlank) }.distinct()
    val fillers = rememberSaveable { IntArray(1) }
    val picks = buildList {
        feed.newFromArtists?.firstOrNull()?.let { release ->
            val tile = release.toTvTile(kinds)
            add(
                TvPick(
                    key = "pick_release", title = tile.title, label = tile.subtitle, tile = tile,
                    onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuYt(release) },
                ) { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openYt(release) },
            )
        }
        pickRow.takeIf { picksOn }.orEmpty().forEachIndexed { index, extra ->
            when (extra) {
                AuraTopPickExtra.Station -> add(
                    TvPick(key = extra.key, title = forYouTitle, label = madeForYou, look = TvPlaces.Shuffle, faces = heroCovers.take(2)) {
                        ActionLog.tap(ActionId.TV_HOME_PLAY_ALL); auraPlayAllSongs(playerConnection, forYouTitle, feed.hero.orEmpty())
                    },
                )
                is AuraTopPickExtra.Mood -> {
                    val title = stringResource(extra.mood.titleRes())
                    val colour = tvGroundOf(extra.mood.style().background)
                    add(
                        TvPick(
                            key = extra.key, title = title, label = moodForYou, look = TvPosterLook(colour, tvShade(colour, 0.6f)),
                            faces = heroCovers.drop(2).take(2),
                        ) { playPick(extra, title) },
                    )
                }
                is AuraTopPickExtra.Similar -> {
                    val title = stringResource(R.string.aura_top_pick_and_similar, extra.artist.name)
                    add(TvPick(key = extra.key, title = title, label = madeForYou, look = tvMoodLook(index), faces = extra.images) { playPick(extra, title) })
                }
                is AuraTopPickExtra.Featured -> add(
                    TvPick(
                        key = extra.key, title = extra.artist.name, label = extra.artist.audience,
                        tile = TvTile(extra.key, extra.artist.name, null, extra.artist.photo),
                    ) { playPick(extra, extra.artist.name) },
                )
                is AuraTopPickExtra.NewReleaseMix -> add(
                    TvPick(key = extra.key, title = extra.mix.title, label = madeForYou, tile = extra.mix.toTvTile(kinds)) { playPick(extra, extra.mix.title) },
                )
                is AuraTopPickExtra.Discovery -> add(
                    TvPick(
                        key = extra.key, title = discoveryTitle, label = madeForYou, look = TvPlaces.Downloaded, faces = heroCovers.drop(4).take(2),
                    ) { playPick(extra, discoveryTitle) },
                )
            }
        }
        // A few pinned lists sit here; from [TV_PINS_OWN_SHELF] on they have a shelf of their own.
        if (pins.size < TV_PINS_OWN_SHELF) {
            pins.forEach { pin ->
                add(
                    TvPick(
                        key = "pin_" + pin.id, title = pin.title, label = pinnedLabel, tile = pin.toTvTile(kinds).copy(generated = pinCovers[pin.id]),
                        onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuYt(pin) },
                    ) { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openYt(pin) },
                )
            }
        }
        // The row is never half empty.
        // A song already shown stays when more cards arrive: the remote may be on it.
        fillers[0] = maxOf(fillers[0], TV_LARGE_CARDS_PER_ROW - size)
        feed.hero.orEmpty().distinctBy { it.id }.take(fillers[0]).forEach { song ->
            val tile = song.toTvTile(kinds)
            add(
                TvPick(
                    key = "pick_" + song.id, title = tile.title, label = tile.subtitle, tile = tile, active = song.id == mediaMetadata?.id,
                    onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuLocal(song) },
                ) { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openLocal(song) },
            )
        }
    }
    val dayTitle = stringResource(R.string.home_hero_title)
    val dayQueue = heroPlan?.queue.orEmpty().ifEmpty { feed.hero.orEmpty() }
    val accountName by viewModel.accountName.collectAsState()
    val greeting = auraGreetingFor(accountName)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvDownTo(memory.music) { listState.firstVisibleItemIndex == 0 }
            .tvGround(),
    ) {
        TvHomeBackdrop(focus, spareTiles, dayPlan = heroPlan)
        // Inicio's colour is its backdrop's own wash (row 940), never a second one from the playing cover on top of it.
        // Row 1678 (fresh review): only what this visit's shelves really showed counts ([AuraHomeSeenSink]).
        val homeSeen = remember(homeVisit) { iad1tya.echo.music.ui.newui.AuraHomeSeenSink(context) { listState.isScrollInProgress } }
        // Fresh review 2: a new feed moves the shelves without a scroll; they look again once it settles.
        LaunchedEffect(homeSeen, feed) { homeSeen.layoutChanged() }
        CompositionLocalProvider(iad1tya.echo.music.ui.newui.LocalAuraHomeSeen provides homeSeen, LocalTvLargeCards provides true) {
            // One shelf at a time, each a page as tall as the list ([TvPage]): nothing is ever left half cut.
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    // First time on Inicio the remote lands on the first row; afterwards on the card it left.
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                item(key = TV_HOME_TOP) {
                    TvHomeTop(
                        listState = listState,
                        itemKey = TV_HOME_TOP,
                        navController = navController,
                        greeting = greeting,
                        plan = heroPlan,
                        onPlay = if (dayQueue.isEmpty()) {
                            null
                        } else {
                            { ActionLog.tap(ActionId.HOME_HERO_PLAY); auraPlayAllSongs(playerConnection, dayTitle, dayQueue) }
                        },
                        places = places,
                        picks = picks,
                        picksLoading = !picksReady,
                        memory = memory,
                        // Not a card: the backdrop goes on following the day's artist, also when it arrives or changes later.
                        onFocused = { heroSeed?.let { focus.value = it }; chosen = false },
                    )
                }

                homePage?.chips?.takeIf { it.isNotEmpty() }?.let { chips ->
                    item(key = "tv_home_chips") {
                        TvPage(listState, "tv_home_chips", hero = { TvHomeHero(focus) }) {
                            TvTilePage(
                                moodsPageTitle, chips.size,
                                // Moved on before the answer: it no longer pulls the remote back.
                                Modifier.focusRequester(moodTiles).onFocusChanged { if (!it.hasFocus && moodTarget?.chip != null && moodTarget?.chip != selectedChip) moodTarget = null },
                            ) { index, tile ->
                                val chip = chips[index]
                                TvColourCard(
                                    title = chip.title,
                                    look = tvMoodLook(index),
                                    selected = selectedChip == chip,
                                    modifier = tile.tvRemembers(memory, "mood_" + chip.title),
                                    onFocused = { focus.value = TvTile("mood_" + chip.title, chip.title, null, null); chosen = true },
                                    onClick = {
                                        ActionLog.tap(ActionId.TV_HOME_CHIP)
                                        moodTarget = if (selectedChip != chip) TvMoodMove(chip, homePage) else null
                                        viewModel.toggleChip(chip)
                                    },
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

                if (pins.size >= TV_PINS_OWN_SHELF) {
                    item(key = "tv_home_pins", contentType = TV_HOME_SHELF) {
                        TvPage(listState, "tv_home_pins", hero = { TvHomeHero(focus) }) {
                            TvShelf(title = pinnedLabel) {
                                items(pins, key = { it.id }) { pin ->
                                    val tile = pin.toTvTile(kinds).copy(key = "pin_" + pin.id, generated = pinCovers[pin.id])
                                    TvCard(
                                        tile = tile,
                                        memory = memory,
                                        onFocused = { focus.value = tile; chosen = true },
                                        onClick = { ActionLog.tap(ActionId.TV_HOME_ITEM); actions.openYt(pin) },
                                        onLongClick = { ActionLog.tap(ActionId.TV_HOME_ITEM_MENU); actions.menuYt(pin) },
                                    )
                                }
                            }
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
                                    TvPage(listState, "tv_keep_local", hero = { TvHomeHero(focus) }) { TvShelf(title = keepTitle) {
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
                                    } }
                                    iad1tya.echo.music.ui.newui.AuraHomeShownEffect(homeVisit, local.map { it.id })
                                }
                            }
                        }
                        HomeSection.NewFromArtists -> feed.newFromArtists?.let { ytShelf("tv_new_from", newFromTitle, it, null, null) }
                        HomeSection.Mixes -> {
                            // A mix «Destacados para ti» shows is not repeated here (row 928), as on the phone.
                            feed.mixesYt?.filter { it.id !in pickMixIds }?.takeIf { it.isNotEmpty() }?.let { ytShelf("tv_mixes_yt", mixesTitle, it, null, null) }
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
                                TvPage(listState, "tv_podcasts", hero = { TvHomeHero(focus) }) { TvShelf(title = podcastsTitle) {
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
                                } }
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
                                TvPage(listState, "tv_moods", hero = { TvHomeHero(focus) }) {
                                    TvTilePage(moodsTitle, moods.size + 1) { index, tile ->
                                        val mood = moods.getOrNull(index)
                                        if (mood == null) {
                                            TvColourCard(
                                                title = seeAllTitle,
                                                look = TvPlaces.Shuffle,
                                                modifier = tile.tvRemembers(memory, "tv_all_moods"),
                                                onFocused = { focus.value = TvTile("tv_all_moods", moodsTitle, null, null); chosen = true },
                                                onClick = { ActionLog.tap(ActionId.TV_HOME_SEE_ALL); navController.navigate("mood_and_genres") },
                                            )
                                        } else {
                                            val art = rememberAuraGenreArtUrl(mood)
                                            TvColourCard(
                                                title = mood.title,
                                                look = tvGenreLook(mood.stripeColor),
                                                covers = listOfNotNull(art),
                                                listArt = true,
                                                modifier = tile.tvRemembers(memory, "genre_" + mood.title),
                                                onFocused = { focus.value = TvTile("genre_" + mood.title, mood.title, null, art, listArt = true); chosen = true },
                                                onClick = {
                                                    ActionLog.tap(ActionId.TV_HOME_CHIP)
                                                    navController.navigate(
                                                        "youtube_browse/${mood.endpoint.browseId}?params=${mood.endpoint.params}",
                                                    )
                                                },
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
        TvMoreHint(listState, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = TvPageFoot), down = true)
    }
}

/** A page of coloured tiles, two rows of five and more to the right; [tile] draws the one at an index with its size. */
@Composable
private fun TvTilePage(title: String, count: Int, modifier: Modifier = Modifier, tile: @Composable (Int, Modifier) -> Unit) {
    TvSectionTitle(title, Modifier.padding(bottom = 4.dp))
    val inset = with(LocalDensity.current) { TvLargeRowInset.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(inset) { TvWholeSpec(inset) }) {
        LazyHorizontalGrid(
            rows = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(TvLargeCardGap),
            verticalArrangement = Arrangement.spacedBy(TvLargeCardGap),
            contentPadding = PaddingValues(TvLargeRowInset),
            modifier = Modifier
                .padding(horizontal = TvSpacing.Edge - TvLargeRowInset)
                .fillMaxWidth()
                .height(TvHomeTileHeight * 2 + TvLargeCardGap + TvLargeRowInset * 2)
                .then(modifier)
                .focusRestorer(),
        ) {
            items(count) { tile(it, Modifier.size(TvHomeTileWidth, TvHomeTileHeight)) }
        }
    }
}

private val TvHomeTileWidth = 161.6.dp
private val TvHomeTileHeight = 96.dp

/** Where the remote goes once Inicio shows [chip]'s shelves (null: its own again) in place of [from]. */
private class TvMoodMove(val chip: HomePage.Chip?, val from: HomePage?)

/** The first page of Inicio, and the key of the day's artist behind it. */
private const val TV_HOME_TOP = "tv_home_top"

/** From this many pinned lists on, they fill a shelf of their own. */
private const val TV_PINS_OWN_SHELF = 4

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
private fun TvHomeBackdrop(focus: State<TvTile?>, fallbacks: List<TvTile>, strength: Float = 1f, dayPlan: AuraHomeHeroPlan? = null) {
    val context = LocalContext.current
    // Row 2380: nothing until a song's cover is found, so the picture before stays instead of a stretched frame.
    val focused = rememberTvSongTile(rememberTvDebounced(focus.value))?.backdropArt()
    val playing = PlayingSongCover.of(LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value)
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
        for (art in tvBackdropCandidates(focused, painted.takeIf { verified }, listOfNotNull(painted) + spare + listOfNotNull(last)).flatMap(::tvBackdropSteps)) {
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
        TvBackdrop(painted?.url, place, widthFraction = 0.8f, heightFraction = 1f, wash = true, listArt = painted?.listArt == true) {
            // Row 2305: the day's artist moves over their own picture only, and stands still once the remote is on a card.
            if (dayPlan != null && painted?.url == dayPlan.photo) TvDayLoop(dayPlan, onFirstPage = focus.value?.key == TV_HOME_TOP)
        }
    }
}

/**
 * Row 2305 (owner 2026-12-26: «en Tu sonido de hoy, si la portada es animada, también allí se anima, para todas las plataformas»):
 * the loop behind Inicio's first page, behind the TV player's own Canvas gates (row 987), never while the player is a video's.
 */
@Composable
private fun TvDayLoop(plan: AuraHomeHeroPlan, onFirstPage: Boolean) {
    val canvasSwitch by rememberPreference(CanvasThumbnailAnimationKey, false)
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val videoMode = LocalPlayerConnection.current?.videoMode?.collectAsState()?.value == true
    AuraHomeHeroLoop(
        plan = plan,
        allowed = canvasSwitch && !rememberDeviceThrottle() && !rememberPowerSaveMode() && !dataSaver && !videoMode,
        inView = onFirstPage && !AuraCoverFocus.playerExpanded,
        atRest = onFirstPage,
        modifier = Modifier.fillMaxSize(),
    )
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

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName("tv_home_backdrop"),
        Context.MODE_PRIVATE,
    )
}

/** Artworks of the feed kept at hand for a backdrop whose own card has none. */
private const val TV_BACKDROP_SPARES = 6

/** The hero text of Inicio, following the same rested focus; reads the focus HERE. */
@Composable
private fun TvHomeHero(focus: State<TvTile?>) {
    val heroTile = rememberTvDebounced(focus.value)
    TvHero(tile = heroTile)
}

/** Title, kind and description of the focused card, at the top left (the reference's «Smooth Jazz 2000»). */
@Composable
internal fun TvHero(tile: TvTile?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth(0.62f)
            .padding(start = TvSpacing.Edge, top = 12.dp, end = 24.dp, bottom = 12.dp),
    ) {
        if (tile == null) return@Column
        TvFitText(tile.title, TvType.Page.copy(fontSize = 48.sp), Modifier.weight(1f, fill = false), min = 18.sp, lines = 3)
        if (!tile.subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            TvFitText(tile.subtitle, TvType.Label, lines = 2)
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

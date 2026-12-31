package iad1tya.echo.music.ui.tv

import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ShowArtistDescriptionKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.artistAbout
import iad1tya.echo.music.ui.newui.artistGeneratedAbout
import iad1tya.echo.music.ui.newui.artistBioSourceRes
import iad1tya.echo.music.ui.newui.artistSectionKeys
import iad1tya.echo.music.ui.newui.artistOwnLibrarySongsRoute
import iad1tya.echo.music.ui.newui.auraArtistOnlineSections
import iad1tya.echo.music.ui.newui.auraArtistOpenSectionAll
import iad1tya.echo.music.ui.newui.auraArtistOpenThisIs
import iad1tya.echo.music.ui.newui.auraArtistShelfCover
import iad1tya.echo.music.ui.newui.auraArtistShelfKind
import iad1tya.echo.music.ui.newui.auraArtistRadioQueue
import iad1tya.echo.music.ui.newui.rememberArtistAppleMusicVideos
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.ArtistViewModel

/**
 * One shelf of the TV artist page: its place in the Aura section list ([index]), the section, the [items] it draws and [all] its
 * de-duplicated items (its «ver todos»).
 */
private class TvArtistShelf(val index: Int, val section: ArtistSection, val items: List<YTItem>, val all: List<YTItem>)

/**
 * The artist page on the TV (the reference): on the LEFT the name, the listeners line, the buttons (the big play,
 * Siguiendo / Seguir, shuffle, radio, more), «Acerca de» and the chips (Todo + each section of the page); on the RIGHT the
 * page's shelves (row 2384). The same [ArtistViewModel] as the phone: the follow toggle, YouTube's play / shuffle / radio
 * endpoints, the Aura page's sections and each section's «ver todo» (YouTube's own list, or the discography reconciliation)
 * are the phone's calls.
 */
@Composable
internal fun TvArtistScreen(
    navController: NavController,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val artistPage = viewModel.artistPage
    val libraryArtist by viewModel.libraryArtist.collectAsState()
    val subscribed by viewModel.isSubscribed.collectAsState()
    val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
    val artistPageLibrarySongs by viewModel.artistPageLibrarySongs.collectAsState()
    val artistPageLibraryName by viewModel.artistPageLibraryName.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val fullArtistId by viewModel.fullArtistId.collectAsState()
    val ownAboutPage by viewModel.ownAboutPage.collectAsState()
    val libraryAlbums by viewModel.libraryAlbums.collectAsState()
    // Row 2332: an artist of the user's own files shows those files, and a button to the whole artist.
    val ownFiles = iad1tya.echo.music.localmedia.isLocalArtistId(viewModel.artistId)
    val latestReleaseDates by viewModel.latestReleaseDates.collectAsState()
    val fallbackBio by viewModel.fallbackBio.collectAsState()
    val fallbackBioSettled by viewModel.fallbackBioSettled.collectAsState()
    // The page's background matching runs only while it is on screen (covered by another page or in the background: paused).
    androidx.lifecycle.compose.LifecycleStartEffect(viewModel) {
        viewModel.setOnScreen(true)
        onStopOrDispose { viewModel.setOnScreen(false) }
    }
    val artistExtras by viewModel.artistExtras.collectAsState()
    val spotifyLatest by viewModel.spotifyLatest.collectAsState()
    val thisIsTile by viewModel.thisIsTile.collectAsState()
    val includedInTiles by viewModel.includedInTiles.collectAsState()
    val spotifySimilar by viewModel.spotifySimilar.collectAsState()
    val dislikedArtists by viewModel.dislikedArtists.collectAsState()
    val spotifyInfo by viewModel.spotifyInfo.collectAsState()
    val popularRanking by viewModel.popularRanking.collectAsState()
    val showArtistDescription by rememberPreference(ShowArtistDescriptionKey, defaultValue = true)
    val showMonthlyListeners by rememberPreference(ShowMonthlyListenersKey, defaultValue = true)
    var chip by rememberSaveable { mutableIntStateOf(0) }
    var aboutExpanded by rememberSaveable { mutableStateOf(false) }

    val name = artistPage?.artist?.title ?: libraryArtist?.artist?.name ?: ""
    val portrait = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
    // The Aura artist page's shelves, built by the same function ([auraArtistOnlineSections]): Apple Music's live albums,
    // appears on and similar artists, Spotify's «This Is», one shelf per title, Apple's order and «Último lanzamiento» pinned.
    // The TV draws no local «Tu biblioteca» shelf (its door is a button); YouTube Music's own library shelf is left out too (row 965).
    val fromYourLibraryTitle = stringResource(R.string.from_your_library)
    val yourLibraryTitle = stringResource(R.string.your_library)
    val latestReleaseTitle = stringResource(R.string.latest_release)
    val liveAlbumsTitle = stringResource(R.string.artist_live_albums)
    val appearsOnTitle = stringResource(R.string.artist_appears_on)
    val fansAlsoLikeTitle = stringResource(R.string.artist_fans_also_like)
    val playlistsTitle = stringResource(R.string.playlists)
    val albumsTitle = stringResource(R.string.albums)
    val singlesTitle = stringResource(R.string.artist_singles_eps)
    val compilationsTitle = stringResource(R.string.compilations)
    val musicVideosTitle = stringResource(R.string.artist_music_videos)
    val appleMusicVideos = rememberArtistAppleMusicVideos(viewModel.artistId)
    // Exact release dates for «Último lanzamiento», as the Aura artist page asks for them.
    LaunchedEffect(name) { viewModel.loadLatestReleaseDates(name) }
    // Row 1039: a namesake's albums are not shown, as on the phone's page and in «Ver todos».
    val namesakeAnswers by viewModel.namesakeAnswers.collectAsState()
    val namesakeHolding by viewModel.namesakeHolding.collectAsState()
    val betterEditions by viewModel.betterEditions.collectAsState()
    val allOnlineSections = remember(
        artistPage?.sections, artistExtras, spotifyLatest, thisIsTile, latestReleaseDates, fromYourLibraryTitle, yourLibraryTitle,
        latestReleaseTitle, liveAlbumsTitle, appearsOnTitle, fansAlsoLikeTitle, playlistsTitle, includedInTiles,
        albumsTitle, singlesTitle, compilationsTitle, popularRanking, spotifySimilar, appleMusicVideos, musicVideosTitle,
        dislikedArtists,
    ) {
        auraArtistOnlineSections(
            pageSections = ArtistMusicVideos.withAppleVideos(
                artistPage?.sections.orEmpty(), appleMusicVideos, artistPage?.artist?.title.orEmpty(), musicVideosTitle,
            ),
            artistExtras = artistExtras,
            thisIsTile = thisIsTile,
            spotifyIncludedIn = includedInTiles,
            artistTitle = artistPage?.artist?.title,
            fromYourLibraryTitle = fromYourLibraryTitle,
            yourLibraryTitle = yourLibraryTitle,
            latestReleaseTitle = latestReleaseTitle,
            latestReleaseDates = latestReleaseDates,
            liveAlbumsTitle = liveAlbumsTitle,
            appearsOnTitle = appearsOnTitle,
            fansAlsoLikeTitle = fansAlsoLikeTitle,
            playlistsTitle = playlistsTitle,
            albumsTitle = albumsTitle,
            singlesTitle = singlesTitle,
            compilationsTitle = compilationsTitle,
            popularRanking = popularRanking,
            spotifyLatest = spotifyLatest,
            spotifySimilar = spotifySimilar,
            dislikedArtists = dislikedArtists,
        )
    }
    // Row 1039 (review): checked on the shelves as drawn, the stores' releases included; an album that failed the quality check opens
    // its better edition when one was found ([iad1tya.echo.music.viewmodels.AlbumEditions]).
    LaunchedEffect(allOnlineSections) { viewModel.checkNamesakes(allOnlineSections, artistPage?.artist?.title) }
    val onlineSections = remember(allOnlineSections, namesakeAnswers, namesakeHolding, betterEditions) {
        iad1tya.echo.music.viewmodels.AlbumEditions.withBetterSections(
            iad1tya.echo.music.viewmodels.ArtistHomonyms.withoutHidden(
                allOnlineSections, namesakeAnswers[viewModel.artistId], namesakeHolding, artistPage?.artist?.title,
            ),
            betterEditions,
        )
    }
    // Row 1039 (review): the albums known to fail the quality check are looked at as on the phone, so a lone 8-clip bundle opens its real
    // album; the shelves below still keep the first of two editions (no rank: row 932's repeated ids stay out the same way).
    LaunchedEffect(onlineSections) { viewModel.probeEditions(onlineSections) }
    // Keyed by title, as on the Aura page: a shelf that arrives late does not take over the others' keys.
    val sectionKeys = remember(onlineSections) { artistSectionKeys(onlineSections.map { it.title }) }
    val sections = remember(onlineSections) {
        val drawn = ArtistDiscography.shelves(onlineSections.map { it.items })
        onlineSections.mapIndexedNotNull { index, section ->
            drawn[index].takeIf { it.isNotEmpty() }?.let { TvArtistShelf(index, section, it, ArtistDiscography.dedupe(section.items)) }
        }
    }
    // Row 2383: a bio only, never Aura's sentence, which names streaming songs (row 2332).
    val ownBio = rememberTvArtistWebBio(
        fullArtistId, ownAboutPage, enabled = showArtistDescription, languageTag = remember { iad1tya.echo.music.utils.resolveAppLanguageTag(context) },
    )
    val about = if (ownFiles) {
        ownAboutPage?.takeIf { showArtistDescription }?.let { artistAbout(it, ownBio) }
    } else if (artistPage != null && showArtistDescription) {
        artistAbout(artistPage, fallbackBio) ?: artistGeneratedAbout(artistPage, fallbackBioSettled)
    } else {
        null
    }
    val aboutTitle = stringResource(R.string.about_artist)
    val aboutSource = about?.webBio?.let { stringResource(artistBioSourceRes(it.source)) }
    // Owner 2026-12-03: the bio offered in the app's language, as on the phone.
    val aboutTranslation = iad1tya.echo.music.ui.newui.rememberAboutTranslation(about?.translatableText, about?.webBio?.language)
    // A list tile («This Is», Apple's or Spotify's lists, an Apple release) opens its list through the Aura page's own call, without
    // playing; it has no YouTube menu.
    val openItem: (YTItem) -> Unit = { yt ->
        if (!auraArtistOpenThisIs(navController, viewModel.artistId, yt)) actions.openYt(yt)
    }
    val playing = isPlaying && mediaMetadata?.artists?.any { it.id == viewModel.artistId } == true
    memory.RestoreFocus(ready = artistPage != null || libraryArtist != null || hasFailed)

    // The chips jump to their shelf, as Spotify's do (Todo = the top): one list, never a filter that hides the rest.
    val shelvesState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val wash = rememberTvCoverTint(portrait)
    // Each shelf's place, by its key: a chip's OK takes the remote to its shelf too.
    val shelfPlaces = remember { HashMap<String, TvMusicTarget>() }
    val focusedChip = remember { intArrayOf(-1) }
    // The chips' row: once the remote has left it, a chip no longer pulls it to its shelf.
    val chips = remember { TvMusicTarget() }
    val openChip: (String, Int, Job) -> Unit = { shelfKey, position, scroll ->
        scope.launch {
            scroll.join()
            repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
                if (!chips.hasFocus || focusedChip[0] != position || shelfPlaces[shelfKey]?.request() == true) return@launch
                delay(50)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvDownTo(memory.music)
            .tvGround(),
    ) {
        // Spotify's artist page (photos 34b09746, 246e0c50): the artist's photo fills the upper LEFT of the screen and fades into
        // the ground to the right and to the bottom, behind the name, the bio and the buttons.
        TvBackdrop(
            url = portrait,
            widthFraction = TV_ARTIST_BANNER_WIDTH_FRACTION,
            heightFraction = TV_ARTIST_BANNER_HEIGHT_FRACTION,
            fromStart = true,
            modifier = Modifier.tvBleedUnderTopBar(),
        )
        Row(Modifier.fillMaxSize().tvCoverWash(wash)) {
            // ── LEFT: who it is and what to do ──
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier
                    .fillMaxWidth(TV_ARTIST_LEFT_FRACTION)
                    .fillMaxHeight()
                    .tvBesideMusic(memory, chips)
                    .padding(start = TvSpacing.Edge, end = 4.dp, top = 12.dp),
            ) {
                TvFitText(name, TvType.Title, lines = 2)
                // Row 997: «489 M oyentes mensuales» (behind «Oyentes mensuales»); else the subscribers, named as such.
                val meta = iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(artistPage)?.takeIf { showMonthlyListeners }
                    ?.let { stringResource(R.string.artist_monthly_listeners, it) }
                    ?: artistPage?.subscriberCountText?.takeIf { it.isNotBlank() }?.let { "$it ${stringResource(R.string.subscribers)}" }
                if (!meta.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(meta, style = TvType.Body, color = TvColors.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Owner-approved «Oyentes mensuales»: Spotify's, as on the phone (behind the same setting); nothing when unknown.
                spotifyInfo?.monthlyListeners?.takeIf { showMonthlyListeners }?.let { count ->
                    Text(
                        stringResource(
                            R.string.artist_spotify_monthly_listeners,
                            SpotifyArtistInfo.formatListeners(count, LocalConfiguration.current.locales[0]),
                        ),
                        style = TvType.Body,
                        color = TvColors.OnGround,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(14.dp))
                // The big play first (and the first focus), «Siguiendo», shuffle, radio and more; they wrap to a second row
                // when the column is narrow.
                val playEndpoint = artistPage?.artist?.playEndpoint
                    ?: artistPage?.artist?.shuffleEndpoint
                    ?: artistPage?.artist?.radioEndpoint
                val canPlay = playEndpoint != null || allLibrarySongs.isNotEmpty()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (canPlay) {
                        TvPlayButton(
                            playing = playing,
                            contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                            playIcon = AuraIcons.Play,
                            pauseIcon = AuraIcons.Pause,
                            modifier = Modifier.focusRequester(memory.fallback),
                            place = memory.play,
                            onClick = {
                                ActionLog.tap(ActionId.TV_ART_PLAY)
                                when {
                                    playing -> playerConnection.togglePlayPause()
                                    playEndpoint != null -> playerConnection.playQueue(YouTubeQueue(playEndpoint))
                                    // Offline / a library-only artist: their songs in the library.
                                    else -> playerConnection.playQueue(
                                        ListQueue(title = name, items = allLibrarySongs.map { it.toMediaItem() }),
                                    )
                                }
                            },
                        )
                    }
                    TvPillButton(
                        text = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe),
                        icon = if (subscribed) AuraIcons.Check else AuraIcons.Plus,
                        active = subscribed,
                        // Without a play button, the first focus lands here.
                        modifier = if (canPlay) Modifier else Modifier.focusRequester(memory.fallback),
                        onClick = { ActionLog.tap(ActionId.TV_ART_FOLLOW); viewModel.toggleSubscription() },
                    )
                    artistPage?.artist?.shuffleEndpoint?.let { endpoint ->
                        TvCircleButton(
                            icon = AuraIcons.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            onClick = { ActionLog.tap(ActionId.TV_ART_SHUFFLE); playerConnection.playQueue(YouTubeQueue(endpoint)) },
                        )
                    }
                    artistPage?.artist?.radioEndpoint?.let { endpoint ->
                        TvCircleButton(
                            icon = AuraIcons.Radio,
                            contentDescription = stringResource(R.string.radio),
                            onClick = {
                                ActionLog.tap(ActionId.TV_ART_RADIO)
                                artistPage?.artist?.let { artist ->
                                    playerConnection.playQueue(auraArtistRadioQueue(context, endpoint, artist, onlineSections, emptyList()))
                                }
                            },
                        )
                    }
                    artistPage?.artist?.let { item ->
                        TvCircleButton(
                            icon = AuraIcons.More,
                            contentDescription = stringResource(R.string.more_options),
                            onClick = {
                                ActionLog.tap(ActionId.TV_ART_MENU)
                                menuState.show { YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss) }
                            },
                        )
                    }
                }
                fullArtistId?.let { full ->
                    Spacer(Modifier.height(12.dp))
                    TvPillButton(
                        text = stringResource(R.string.own_view_full_artist),
                        onClick = { ActionLog.tap(ActionId.TV_ART_FULL); navController.navigateOnce("artist/$full") },
                    )
                }
                if (artistPageLibrarySongs.isNotEmpty() && !ownFiles) {
                    Spacer(Modifier.height(12.dp))
                    // Row 965: «Tu biblioteca» on an artist (liked songs only), shown only when there are some.
                    TvPillButton(
                        text = stringResource(R.string.your_library),
                        icon = AuraIcons.Library,
                        onClick = {
                            ActionLog.tap(ActionId.TV_ART_LIBRARY)
                            navController.navigate(artistOwnLibrarySongsRoute(viewModel.artistId, artistPageLibraryName))
                        },
                    )
                }
                if (hasFailed && artistPage == null && !ownFiles) {
                    Spacer(Modifier.height(12.dp))
                    TvPillButton(
                        text = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.TV_ART_RETRY); viewModel.fetchArtistsFromYTM() },
                    )
                }
                // Owner 2026-12-31 («abajo del artista hay un espacio… ahí se pueden agregar esas cosas», his photo): the bio and the
                // buttons of the page's shelves share what is left of the column, all of them in sight. They scroll when they are many
                // or the bio is unfolded; the play and its row never give way.
                val leftScroll = rememberScrollState()
                val leftStep = with(LocalDensity.current) { 120.dp.toPx() }
                var bioHeight by remember { mutableIntStateOf(0) }
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .tvEdgeFade(leftScroll)
                        .verticalScroll(leftScroll)
                        .padding(top = 14.dp, end = 8.dp, bottom = 20.dp),
                ) {
                    if (about != null) {
                        TvAboutCard(
                            title = aboutTitle,
                            text = aboutTranslation.text ?: about.plainText,
                            footnote = aboutSource.takeIf { aboutExpanded },
                            expanded = aboutExpanded,
                            foldedLines = TV_ARTIST_ABOUT_LINES,
                            onClick = { ActionLog.tap(ActionId.TV_ART_ABOUT); aboutExpanded = !aboutExpanded },
                            // An unfolded bio taller than the column is read with Up and Down before the remote leaves it.
                            modifier = Modifier
                                .onSizeChanged { bioHeight = it.height }
                                .onPreviewKeyEvent { event ->
                                    val by = when {
                                        !aboutExpanded || event.type != KeyEventType.KeyDown -> 0f
                                        event.key == Key.DirectionDown && leftScroll.value + leftScroll.viewportSize < bioHeight -> leftStep
                                        event.key == Key.DirectionUp && leftScroll.value > 0 -> -leftStep
                                        else -> 0f
                                    }
                                    if (by != 0f) scope.launch { leftScroll.animateScrollBy(by) }
                                    by != 0f
                                },
                        )
                        iad1tya.echo.music.ui.newui.TvAboutTranslationLine(aboutTranslation)
                    }
                    if (sections.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.tvMusic(chips),
                        ) {
                            TvChip(
                                text = stringResource(R.string.filter_all),
                                selected = chip == 0,
                                modifier = Modifier.tvFirstSong(chips, chip == 0),
                                onClick = {
                                    ActionLog.tap(ActionId.TV_ART_CHIP)
                                    chip = 0
                                    scope.launch { shelvesState.animateScrollToItem(0) }
                                },
                            )
                            sections.forEachIndexed { i, shelf ->
                                key(sectionKeys[shelf.index]) {
                                    TvChip(
                                        text = shelf.section.title,
                                        selected = chip == i + 1,
                                        modifier = Modifier.tvFirstSong(chips, chip == i + 1).onFocusChanged { if (it.isFocused) focusedChip[0] = i },
                                        onClick = {
                                            ActionLog.tap(ActionId.TV_ART_CHIP)
                                            chip = i + 1
                                            // Each shelf is one item of the list on the right, in the chips' order.
                                            val scroll = scope.launch { shelvesState.animateScrollToItem(i) }
                                            openChip(sectionKeys[shelf.index], i, scroll)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── RIGHT: the shelves ──
            Column(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = shelvesState,
                    contentPadding = PaddingValues(top = 12.dp, bottom = 48.dp),
                    modifier = Modifier.fillMaxSize().tvEdgeFade(shelvesState, Orientation.Vertical).tvMusic(memory.music).focusRestorer(),
                ) {
                    if (ownFiles) {
                        ownShelf(
                            "albums", context.getString(R.string.albums), libraryAlbums, kinds, memory,
                            active = mediaMetadata?.album?.id,
                            onClick = { actions.openLocal(it) },
                            onMenu = { actions.menuLocal(it) },
                        )
                        ownShelf(
                            "songs", context.getString(R.string.songs), allLibrarySongs, kinds, memory,
                            active = mediaMetadata?.id,
                            onClick = { song ->
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = name,
                                        items = allLibrarySongs.map { it.toMediaItem() },
                                        startIndex = allLibrarySongs.indexOf(song).coerceAtLeast(0),
                                    ),
                                )
                            },
                            onMenu = { actions.menuLocal(it) },
                            onSeeAll = { navController.navigate("artist/${viewModel.artistId}/songs") },
                        )
                    }
                    sections.forEach { shelf ->
                        val section = shelf.section
                        val sectionItems = shelf.items
                        val coverShelf = auraArtistShelfKind(section)
                        item(key = "section_" + sectionKeys[shelf.index]) {
                            Column(Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                                TvFitText(
                                    text = section.title,
                                    style = TvType.Shelf,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 10.dp),
                                )
                                TvLazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
                                    contentPadding = PaddingValues(start = 8.dp, end = TvSpacing.Edge, top = 8.dp, bottom = 8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .tvMusic(shelfPlaces.getOrPut(sectionKeys[shelf.index]) { TvMusicTarget() })
                                        .focusRestorer(),
                                ) {
                                    items(sectionItems, key = { it.id }) { yt ->
                                        TvCard(
                                            // Registry 979: the shelf decides a list's cover, as on the phone.
                                            tile = yt.toTvTile(kinds).copy(
                                                generated = auraArtistShelfCover(yt, coverShelf),
                                                ownFrame = ArtistMusicVideos.isVideosShelf(section.title, section.items),
                                            ),
                                            memory = memory,
                                            active = yt.id == mediaMetadata?.id || yt.id == mediaMetadata?.album?.id,
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_ART_ITEM)
                                                // Owner-approved «Videos musicales»: a music video plays in video mode.
                                                // Owner 2026-12-26: a videos shelf goes on with its other videos.
                                                if (yt is SongItem && ArtistMusicVideos.isVideosShelf(section.title, section.items)) {
                                                    tvPlayArtistVideo(
                                                        scope, playerConnection, section.title, shelf.all, section.moreEndpoint,
                                                        ArtistMusicVideos.isMusicVideosShelf(section), yt,
                                                    )
                                                } else {
                                                    openItem(yt)
                                                }
                                            },
                                            onLongClick = {
                                                ActionLog.tap(ActionId.TV_ART_ITEM_MENU)
                                                if (!ArtistLists.isListTile(yt)) actions.menuYt(yt)
                                            },
                                        )
                                    }
                                    item(key = "see_all") {
                                        TvSeeAllCard(
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_ART_SEE_ALL)
                                                // The Aura artist page's «ver todos», the same function (AuraArtistScreen.kt).
                                                auraArtistOpenSectionAll(
                                                    navController = navController,
                                                    artistId = viewModel.artistId,
                                                    section = section,
                                                    sectionIndex = shelf.index,
                                                    sectionItems = shelf.all,
                                                    artistExtras = artistExtras,
                                                    liveAlbumsTitle = liveAlbumsTitle,
                                                    onYtItemClick = openItem,
                                                    compilationsTitle = compilationsTitle,
                                                    pageSections = onlineSections,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (artistPage == null && !hasFailed) {
                        item(key = "loading") { TvMessage(stringResource(R.string.tv_loading)) }
                    }
                }
            }
        }
    }
}

/** Lines of the folded bio: the shelves' buttons under it stay in sight. */
private const val TV_ARTIST_ABOUT_LINES = 2

/** Row 2332: what the user has of the artist in their own files. */
private fun <T : LocalItem> LazyListScope.ownShelf(
    key: String,
    title: String,
    items: List<T>,
    kinds: TvKinds,
    memory: TvFocusMemory,
    active: String?,
    onClick: (T) -> Unit,
    onMenu: (T) -> Unit,
    onSeeAll: (() -> Unit)? = null,
) {
    if (items.isEmpty()) return
    item(key = "own_$key") {
        Column(Modifier.padding(bottom = TvSpacing.ShelfGap)) {
            TvFitText(text = title, style = TvType.Shelf, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
            TvLazyRow(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
                contentPadding = PaddingValues(start = 8.dp, end = TvSpacing.Edge, top = 8.dp, bottom = 8.dp),
                modifier = Modifier.fillMaxWidth().focusRestorer(),
            ) {
                items(items, key = { it.id }) { item ->
                    TvCard(
                        tile = item.toTvTile(kinds),
                        memory = memory,
                        active = item.id == active,
                        onClick = { ActionLog.tap(ActionId.TV_ART_ITEM); onClick(item) },
                        onLongClick = { ActionLog.tap(ActionId.TV_ART_ITEM_MENU); onMenu(item) },
                    )
                }
                if (onSeeAll != null) item(key = "see_all") { TvSeeAllCard(onClick = { ActionLog.tap(ActionId.TV_ART_SEE_ALL); onSeeAll() }) }
            }
        }
    }
}

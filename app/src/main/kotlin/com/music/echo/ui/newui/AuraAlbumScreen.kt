package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.utils.rememberLeanMode
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.compose.currentBackStackEntryAsState
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AlbumCanvasEnabledKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.LinkSegment
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.SelectionSongMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.player.CanvasArtworkPlayer
import iad1tya.echo.music.ui.screens.rememberAlbumCanvas
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ShareLinks
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberPerfGatedBoolean
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlbumViewModel
import java.util.Locale
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Álbum — "Interfaz nueva"
 *
 * The `album/{albumId}` route. This is the screen the redesigned player hands the user to when the
 * title line is tapped, so it is one of the two the owner meets first after the player.
 *
 * ## Same data, same actions
 * Everything comes from the SAME [AlbumViewModel] the classic `ui/screens/AlbumScreen.kt` uses, behind
 * the same `NavBackStackEntry`: the album, the other versions, the "novedades para ti" shelf, the
 * description (YouTube ▸ Wikipedia ▸ Apple, resolved in the ViewModel) and the two terminal states.
 * Every action is the classic lambda, verbatim:
 *  · Reproducir / Pausar → `getAutomix(playlistId)` + `LocalAlbumRadio(albumWithSongs)`, built from the
 *    RAW album so track order is preserved (the displayed list is liked-first).
 *  · Aleatorio → [rememberShuffleMemoryPrompt] on the `"AL:" + albumId` context, unplayed-first opener,
 *    `startShuffled = true` — the same no-repeat memory the classic button writes, so the two skins
 *    share one memory.
 *  · Guardar → `AlbumEntity.toggleLike()` + `downloadSongsIfAutoOnLike`.
 *  · The row ⋯ / long-press ⋯ / header ⋯ / selection ⋯ open `SongMenu`, `AlbumMenu`,
 *    `SelectionSongMenu` and `YouTubeAlbumMenu` — the classic sheets, unmodified.
 *
 * ## Canvas
 * The animated album artwork is content, not decoration. [rememberAlbumCanvas] and
 * [CanvasArtworkPlayer] are the classic ones, behind the same two gates (`AlbumCanvasEnabledKey`
 * through `rememberPerfGatedBoolean`, forced off by Ahorro de datos).
 *
 * ## What the redesign adds, and why it is not an invention
 *  · The hero PARALLAXES and fades on scroll. The classic header only had a static negative tuck under
 *    the app bar; the redesign draws no Material bar, so the tuck has nothing to hide behind and the
 *    motion replaces it. It is a `graphicsLayer` read — draw phase, no recomposition, no allocation.
 *  · The title appears in the top bar once the hero is scrolled away. The classic album bar computed
 *    `transparentAppBar` and never used it, so the album title vanished entirely while scrolling.
 *  · The download state of the whole album is DRAWN. The classic screen computes exactly this value
 *    (`downloadState`, from the same `DownloadUtil.downloads` flow) and never renders it; the number
 *    here is that flow, not a guess.
 *
 * @param scrollBehavior accepted so the host can call this with the classic screen's parameters. The
 *   redesign draws no Material `TopAppBar`, so nothing consumes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraAlbumScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    // Row 1049 (owner 2026-12-09, beta8: albums, EPs and singles «tal cual como se muestran en BitChord»), reversing row 1044 for this
    // page only: the new design (phone, tablet, foldable) draws it as BitChord's release page again (row 1030, LocalAuraBitChordRelease).
    if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {
            AuraAlbumScreen(navController, scrollBehavior, viewModel)
        }
        return
    }
    val bitChordRelease = LocalAuraBitChordRelease.current
    val context = LocalContext.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val openArtist = rememberOpenArtist(navController)
    val playerConnection = LocalPlayerConnection.current ?: return
    val isTvOrCar = rememberIsTvOrCar()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val playlistId by viewModel.playlistId.collectAsState()
    val albumWithSongs by viewModel.albumWithSongs.collectAsState()
    val otherVersions by viewModel.otherVersions.collectAsState()
    val releasesForYou by viewModel.releasesForYou.collectAsState()
    val moreFromArtist by viewModel.moreFromArtist.collectAsState()
    val moreFromArtistLink by viewModel.moreFromArtistLink.collectAsState()
    val youMightAlsoLike by viewModel.youMightAlsoLike.collectAsState()
    val appearsOn by viewModel.appearsOn.collectAsState()
    val fullAlbumId by viewModel.fullAlbumId.collectAsState()
    val description by viewModel.description.collectAsState()
    val descriptionRuns by viewModel.descriptionRuns.collectAsState()
    val descriptionFromApple by viewModel.descriptionFromApple.collectAsState()
    val descriptionWikipediaUrl by viewModel.descriptionWikipediaUrl.collectAsState()
    val criticReview by viewModel.criticReview.collectAsState()
    val descriptionLanguage by viewModel.descriptionLanguage.collectAsState()
    val appleInfo by viewModel.appleInfo.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val notFound by viewModel.notFound.collectAsState()
    val radarType by viewModel.radarType.collectAsState()
    val youTubeType by viewModel.youTubeType.collectAsState()
    val headerPreview by viewModel.headerPreview.collectAsState()
    var albumPreviewShown by remember { mutableStateOf(false) }
    // Row 1039 (review 3): an album of clips opens its better edition in its place; the page stays loading meanwhile (review 4: tried again
    // whenever this page is back on top; while the swap cannot happen the page shows its album).
    val betterEdition by viewModel.betterEdition.collectAsState()
    val lookingForBetterEdition by viewModel.lookingForBetterEdition.collectAsState()
    val swapping = rememberAlbumSwap(navController, viewModel.albumId, betterEdition)
    // Row 1262: this page took a bundle's place («Ver la otra» opens that one as itself), or its full edition came late («Abrir»).
    val openedInsteadOf by viewModel.openedInsteadOf.collectAsState()
    val lateEdition by viewModel.lateEdition.collectAsState()

    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    // Ahorro de datos, exactly as the classic screen reads it: video songs hidden and the album canvas
    // off while it is ON, both user preferences left untouched underneath.
    val dataSaverEnabled by rememberPreference(key = DataSaverEnabledKey, defaultValue = false)
    val hideVideoSongsPref by rememberPreference(key = HideVideoSongsKey, defaultValue = false)
    val hideVideoSongs = if (dataSaverEnabled) true else hideVideoSongsPref
    val albumCanvasEnabledPref by rememberPerfGatedBoolean(
        key = AlbumCanvasEnabledKey,
        defaultValue = false,
    )
    val powerSave = iad1tya.echo.music.utils.rememberPowerSaveMode()
    val albumCanvasEnabled = if (dataSaverEnabled || powerSave) false else albumCanvasEnabledPref

    val canvasArtwork = rememberAlbumCanvas(
        albumTitle = albumWithSongs?.album?.title,
        artistName = albumWithSongs?.artists?.firstOrNull()?.name,
        firstSongTitle = albumWithSongs?.songs?.firstOrNull()?.song?.title,
    )

    // The DISPLAY list: the classic filters plus liked-first, and then `distinctBy { it.id }`.
    // The distinct is not cosmetic — every row of this list is keyed by its song id, and a repeated key
    // is the crash that shipped in 0.6.148-beta1. The classic screen keys by the same id without the
    // guard, so this is strictly safer and identical whenever the ids were already unique.
    // Owner 2026-12-15: a song known to be unavailable is not shown (a download still plays, so it stays).
    val hiddenSongIds by iad1tya.echo.music.utils.UnavailableSongs.ids.collectAsState()
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val filteredSongs = remember(albumWithSongs, hideExplicit, hideVideoSongs, hiddenSongIds, notRecommended) {
        var songs = albumWithSongs?.songs ?: emptyList()
        if (hideExplicit) songs = songs.filter { !it.song.explicit }
        if (hideVideoSongs) songs = songs.filter { !it.song.isVideo }
        songs = iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(songs, hiddenSongIds)
        // Owner 2026-12-26: a song with an artist marked «No recomendar»; an album of theirs, opened on purpose, stays whole.
        songs = notRecommended.withoutUnlessAll(songs) { hides(it) }
        // Album / EP / single lists stay in disc order (Apple). liked-first is a playlist habit
        // and would reprint the same cover-list with shuffled numbers.
        songs.distinctBy { it.id }
    }
    val albumShuffleContextId = albumWithSongs?.let { ShuffleContexts.album(it.album.id) }
    val albumPlayedSet = rememberPlayedShuffleSet(albumShuffleContextId)
    val albumSourceRoute = rememberAlbumQueueSourceRoute(viewModel.albumId)

    // Wide pane only: the genre column. The genre is the ARTIST's (on-device GenreCache), never guessed.
    val trackGenres = rememberAuraTrackGenres(
        remember(filteredSongs) { filteredSongs.mapNotNull { it.artists.firstOrNull()?.name } },
    )
    val showGenreColumn = remember(trackGenres, filteredSongs) {
        trackGenres.anyKnown(filteredSongs) { song -> song.artists.map { it.name } }
    }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }
    if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    LaunchedEffect(filteredSongs) {
        val present = filteredSongs.mapTo(HashSet()) { it.id }
        selection.retainAll { it in present }
    }

    // The whole-album download state, from the same flow the classic screen collects.
    val downloadUtil = LocalDownloadUtil.current
    var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }
    LaunchedEffect(albumWithSongs) {
        val songs = albumWithSongs?.songs?.map { it.id }
        if (songs.isNullOrEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = if (songs.all { downloads[it]?.state == Download.STATE_COMPLETED }) {
                Download.STATE_COMPLETED
            } else if (
                songs.all {
                    downloads[it]?.state == Download.STATE_QUEUED ||
                        downloads[it]?.state == Download.STATE_DOWNLOADING ||
                        downloads[it]?.state == Download.STATE_COMPLETED
                }
            ) {
                Download.STATE_DOWNLOADING
            } else {
                Download.STATE_STOPPED
            }
        }
    }

    val listState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own (the hero's parallax follows it there).
    val headerListState = rememberLazyListState()
    // Opens on the cover, never scrolled past it (see AuraOpenAtTop).
    AuraOpenAtTop(listState)
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    // Fila 360: this screen wears ITS cover's colours (not the song playing) while it is shown.
    val screenCover = albumWithSongs?.album?.thumbnailUrl
    AuraCoverFocusEffect(screenCover)
    val bloom = rememberAuraBloomForCover(screenCover, mediaMetadata?.id)

    val insets = LocalPlayerAwareWindowInsets.current
    val bottomClearance = insets
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

    val album = albumWithSongs.takeUnless { lookingForBetterEdition || swapping }
    val cloudPage = remember(album) { album?.songs.orEmpty().any { it.id.isCloudSongId() } }
    // Row 1040: «Lo que dijo la crítica» is read once the album is on screen (the TV has its own page and never asks).
    val criticAlbum = album?.takeIf { it.songs.isNotEmpty() }
    // Row 1205 (review 2): at screen level, not in the foot's list item: the item leaves composition when scrolled away and would
    // come back with no page, its shelf popping in above «Seguir escuchando» again.
    val footerPage = rememberFooterPage<iad1tya.echo.music.db.entities.Song>(if (bitChordRelease) album?.songs.orEmpty() else emptyList()) {
        it.asFooterSong()
    }
    LaunchedEffect(criticAlbum?.album?.id) {
        criticAlbum?.let { viewModel.loadCriticReview(it.album.title, it.artists.firstOrNull()?.name) }
    }
    // Row 1030: BitChord's top blur samples this page's list; the download button sits in the top bar's pill.
    // Row 1064: on the phone a real blur whatever the Liquid Glass switch says, as the artist and the lists.
    val fadeHaze = if (bitChordRelease) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null
    var showReleaseDownloadSheet by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.45f),
    ) {
        // Wide pane (an unfolded foldable, a tablet): the cover on the left and the title / actions on its right,
        // songs right below — instead of a stacked hero that pushed the track list off the first screen.
        val wideTop = maxWidth >= AURA_WIDE_HERO_MIN_WIDTH
        // Row 876 (plan, phase 1 item 4): a pane wide enough for two columns keeps the phone header (hero + header) in a
        // left column that stays in view, and the songs and shelves scroll on their own in the right one. Only once the
        // album is there: the skeleton, the error and «no longer available» keep the single column.
        val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf { album != null && album.songs.isNotEmpty() }
        val heroListState = if (headerWidth != null) headerListState else listState
        // Row 1070: on the release page the header YouTube's first answer gave is drawn while the songs are read; row 1039's wait for
        // a better edition never starts it, but keeps it once it is on screen. Its buttons are disabled until the album is here.
        // Single column only: two columns exist only once the songs are here, so a wide pane would move it into the left one.
        val singleColumn = rememberAuraDetailHeaderWidth() == null
        val preview = headerPreview.takeIf { bitChordRelease && singleColumn && (albumPreviewShown || !(lookingForBetterEdition || swapping)) }
        SideEffect { if (preview != null) albumPreviewShown = true }
        AuraDetailColumns(
            headerWidth = headerWidth,
            listState = listState,
            headerListState = headerListState,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
                .auraTopFadeSource(fadeHaze),
            // Top = 0: the hero is full-bleed and scrolls under the status bar. See AuraDetailChrome
            // for why the redesigned pushed screens never consume the 64 dp app-bar reserve.
            contentPadding = PaddingValues(bottom = bottomClearance + 56.dp),
            header = {
            if (album != null && album.songs.isNotEmpty()) {
                // One header, two placements: centred under the full-bleed hero (phone) or beside the cover (wide).
                val albumHeader: @Composable (Boolean) -> Unit = { startAligned ->
                    AuraAlbumHeader(
                        startAligned = startAligned,
                        album = album,
                        radarType = radarType,
                        youTubeType = youTubeType,
                        filteredSongs = filteredSongs,
                        playlistId = playlistId,
                        isPlaying = isPlaying,
                        isCurrentAlbum = mediaMetadata?.album?.id == album.album.id,
                        downloadState = downloadState,
                        description = description,
                        descriptionRuns = descriptionRuns,
                        descriptionFromApple = descriptionFromApple,
                        descriptionWikipediaUrl = descriptionWikipediaUrl,
                        criticReview = criticReview,
                        descriptionLanguage = descriptionLanguage,
                        appleInfo = appleInfo,
                        isTvOrCar = isTvOrCar,
                        onOpenArtist = { artistId -> openArtist(artistId) {} },
                        onToggleSave = { auraToggleAlbumSaved(album, database, coroutineScope, context) },
                        canvasPrimaryUrl = canvasArtwork?.animated,
                        canvasFallbackUrl = canvasArtwork?.videoUrl,
                        canvasEnabled = albumCanvasEnabled,
                    )
                }

                if (bitChordRelease) {
                    // Row 1030: BitChord's release header (sleeve, title, credit, meta, actions, «Acerca de») in one item.
                    item(key = "aura_album_release_header", contentType = "aura_album_release_header") {
                        albumHeader(false)
                    }
                } else if (wideTop && headerWidth == null) {
                    item(key = "aura_album_hero", contentType = "aura_album_wide_top") {
                        val lean = rememberLeanMode()
                        AuraWideTop(
                            thumbnailUrl = album.album.thumbnailUrl,
                            seed = album.album.thumbnailUrl,
                            lean = lean,
                            coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Album, album.album.id),
                            coverOverlay = if (albumCanvasEnabled &&
                                (canvasArtwork?.animated != null || canvasArtwork?.videoUrl != null)
                            ) {
                                {
                                    CanvasArtworkPlayer(
                                        primaryUrl = canvasArtwork?.animated,
                                        fallbackUrl = canvasArtwork?.videoUrl,
                                        // Row 523 (owner 2026-10-29: «las portadas animadas de los álbumes solo se reproducen
                                        // cuando doy play, eso no me gusta en los álbumes»): on the album's own page the cover
                                        // moves whenever it is on screen; the player still waits for the app to be in the
                                        // foreground and stops when the item leaves the screen.
                                        isPlaying = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else null,
                        ) { albumHeader(true) }
                    }
                } else {
                    item(key = "aura_album_hero", contentType = "aura_album_hero") {
                        AuraAlbumHero(
                            thumbnailUrl = album.album.thumbnailUrl,
                            albumId = album.album.id,
                            canvasPrimaryUrl = canvasArtwork?.animated,
                            canvasFallbackUrl = canvasArtwork?.videoUrl,
                            canvasEnabled = albumCanvasEnabled,
                            isPlaying = isPlaying,
                            listState = heroListState,
                            blurMovingMedia = headerWidth == null,
                        )
                    }

                    item(key = "aura_album_header", contentType = "aura_album_header") {
                        albumHeader(false)
                    }
                }
            }
            },
        ) {
            if (album != null && album.songs.isNotEmpty()) {
                val late = lateEdition?.takeIf { it.second > 0 && it.first.browseId != album.album.id }
                val other = openedInsteadOf
                if (late != null || other != null) {
                    item(key = "aura_album_edition_notice", contentType = "aura_album_edition_notice") {
                        if (late != null) {
                            AlbumEditionNotice(
                                text = stringResource(R.string.album_full_edition_available, late.second),
                                action = stringResource(R.string.album_full_edition_open),
                                onAction = {
                                    ActionLog.tap(ActionId.ALBUM_EDITION_OPEN)
                                    navController.navigateOnce("album/${late.first.browseId}")
                                },
                                modifier = Modifier.animateItem(),
                            )
                        } else if (other != null) {
                            AlbumEditionNotice(
                                text = stringResource(R.string.album_full_edition_opened),
                                action = stringResource(R.string.album_full_edition_see_other),
                                onAction = {
                                    ActionLog.tap(ActionId.ALBUM_EDITION_OTHER)
                                    navController.navigateOnce("album/$other?asIs=true")
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
                fullAlbumId?.let { full ->
                    item(key = "aura_album_full", contentType = "aura_album_edition_notice") {
                        AlbumEditionNotice(
                            text = stringResource(R.string.own_only_yours),
                            action = stringResource(R.string.own_view_full_album),
                            onAction = {
                                ActionLog.tap(ActionId.ALBUM_FULL_OPEN)
                                navController.navigateOnce("album/$full")
                            },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                if (filteredSongs.isNotEmpty()) {
                    if (!bitChordRelease) item(key = "aura_album_songs_label", contentType = "aura_album_songs_label") {
                        AuraSectionHeader(
                            title = stringResource(R.string.songs),
                            modifier = Modifier.animateItem(),
                        )
                    }

                    itemsIndexed(
                        items = filteredSongs,
                        key = { _, song -> song.id },
                    ) { index, song ->
                        val selected = song.id in selection
                        val onCheckedChange: (Boolean) -> Unit = { checked ->
                            if (checked) selection.add(song.id) else selection.remove(song.id)
                        }

                        var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }
                        AddToPlaylistDialog(
                            isVisible = showAddToPlaylistDialog,
                            songIdsForMembership = listOf(song.id),
                            onGetSong = { listOf(song.id) },
                            onDismiss = { showAddToPlaylistDialog = false },
                        )

                        AuraLibrarySwipeActionsBox(
                            modifier = Modifier.animateItem(),
                            enabled = !inSelectMode,
                            liked = song.song.liked,
                            onToggleLike = {
                                val toggled = song.song.toggleLike()
                                database.query {
                                    update(toggled)
                                    syncUtils.likeSong(toggled)
                                }
                            },
                            onAddToPlaylist = { showAddToPlaylistDialog = true },
                        ) {
                        AuraAppleListRowFrame(
                            showDivider = index < filteredSongs.lastIndex,
                            dividerInset = AuraAppleAlbumDividerInset,
                        ) {
                            AuraAlbumTrackRow(
                                trackNumber = auraAppleTrackNumber(
                                    albumOrderIds = album.songs.map { it.id },
                                    songId = song.id,
                                    fallbackIndex = index,
                                ),
                                title = song.song.title,
                                // The artist is under EVERY title now (owner: «quién la canta», as Apple Music);
                                // auraAppleAlbumSubtitle's «omit when it matches the album» no longer applies.
                                subtitle = song.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
                                genre = trackGenres.of(song.artists.map { it.name }),
                                showGenreColumn = showGenreColumn,
                                isActive = song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                liked = song.song.liked,
                                explicit = song.song.explicit,
                                downloadId = song.id,
                                playedInShuffle = song.song.totalPlayTime > 0L || song.id in albumPlayedSet,
                                durationSeconds = song.song.duration.takeIf { it > 0 },
                                selected = selected.takeIf { inSelectMode },
                                onSelectedChange = if (inSelectMode) onCheckedChange else null,
                                onClick = {
                                    ActionLog.tap(ActionId.ALBUM_SONG)
                                    when {
                                        inSelectMode -> onCheckedChange(!selected)
                                        song.id == mediaMetadata?.id -> playerConnection.togglePlayPause()
                                        else -> {
                                            playerConnection.service.getAutomix(playlistId)
                                            playerConnection.playQueue(
                                                LocalAlbumRadio(
                                                    album,
                                                    startIndex = album.songs
                                                        .indexOfFirst { it.id == song.id }
                                                        .coerceAtLeast(0),
                                                    contextId = albumShuffleContextId,
                                                    sourceRoute = albumSourceRoute,
                                                ),
                                            )
                                        }
                                    }
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ALBUM_SONG_SELECT)
                                    if (!inSelectMode) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        inSelectMode = true
                                        onCheckedChange(true)
                                    }
                                },
                                onMenuClick = if (inSelectMode) null else {
                                    {
                                        menuState.show {
                                            SongMenu(
                                                originalSong = song,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.tvFocusable(
                                    isTvOrCar,
                                    AuraShapes.Highlight,
                                    scaleFocused = 1f,
                                ),
                            )
                        }
                        }
                    }
                }

                val versions = otherVersions.distinctBy { it.id }
                if (versions.isNotEmpty()) {
                    item(key = "aura_album_versions_label", contentType = "aura_album_versions_label") {
                        if (bitChordRelease) {
                            AuraBitChordSectionHeading(
                                title = stringResource(R.string.other_versions),
                                onShowAll = null,
                                modifier = Modifier.animateItem().padding(top = 22.dp),
                            )
                        } else {
                            AuraSectionHeader(
                                title = stringResource(R.string.other_versions),
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    item(key = "aura_album_versions_row", contentType = "aura_album_versions_row") {
                        AuraDetailShelf(modifier = Modifier.animateItem()) {
                            itemsIndexed(
                                items = versions,
                                key = { position, _ -> "aura_album_version_$position" },
                            ) { _, item ->
                                AuraTypedYtCoverCard(
                                    item = item,
                                    cardScale = if (bitChordRelease) auraReleaseShelfCardScale(item) else 1f,
                                    isActive = mediaMetadata?.album?.id == item.id,
                                    isPlaying = isPlaying,
                                    onClick = {
                                        ActionLog.tap(ActionId.ALBUM_OTHER_VERSION)
                                        // Row 1039 (review 3): another version picked by hand opens as itself (review 5: in its route).
                                        navController.navigateOnce("album/${item.id}?asIs=true")
                                    },
                                    onLongClick = {
                                        ActionLog.tap(ActionId.ALBUM_OTHER_VERSION_MENU)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.show {
                                            YouTubeAlbumMenu(
                                                albumItem = item,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                                asIs = true,
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .animateItem()
                                        .tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                                )
                            }
                        }
                    }
                }

                // YouTube's own «More from …» shelf can land in releasesForYou too: what «Más de <artista>» shows at the end
                // is not drawn here as well (that shelf wins, not this one).
                val fromArtistIds = moreFromArtist.mapTo(HashSet()) { it.id }
                val releases = releasesForYou.distinctBy { it.id }.filter { it.id !in fromArtistIds }
                if (releases.isNotEmpty()) {
                    auraAlbumRelatedShelf(
                        key = "releases",
                        titleRes = R.string.more_to_listen,
                        items = releases,
                        navController = navController,
                        playerConnection = playerConnection,
                        haptic = haptic,
                        menuState = menuState,
                        coroutineScope = coroutineScope,
                        isTvOrCar = isTvOrCar,
                        mediaMetadata = mediaMetadata,
                        isPlaying = isPlaying,
                    )
                }

                val related = notRecommended.without(youMightAlsoLike) { hides(it) }.distinctBy { it.id }
                    .filter { item -> item.id != albumWithSongs?.album?.id }
                if (related.isNotEmpty()) {
                    auraAlbumRelatedShelf(
                        key = "also_like",
                        titleRes = R.string.album_you_might_also_like,
                        items = related,
                        navController = navController,
                        playerConnection = playerConnection,
                        haptic = haptic,
                        menuState = menuState,
                        coroutineScope = coroutineScope,
                        isTvOrCar = isTvOrCar,
                        mediaMetadata = mediaMetadata,
                        isPlaying = isPlaying,
                        squareArtists = true,
                    )
                }

                val featuredOn = notRecommended.without(appearsOn) { hides(it) }.distinctBy { it.id }
                if (featuredOn.isNotEmpty()) {
                    auraAlbumRelatedShelf(
                        key = "appears_on",
                        titleRes = R.string.appears_on,
                        items = featuredOn,
                        navController = navController,
                        playerConnection = playerConnection,
                        haptic = haptic,
                        menuState = menuState,
                        coroutineScope = coroutineScope,
                        isTvOrCar = isTvOrCar,
                        mediaMetadata = mediaMetadata,
                        isPlaying = isPlaying,
                    )
                }

                // Owner 2026-12-03: «Más de <artista>» closes the page, like Spotify; its header opens the artist's discography.
                val fromArtist = moreFromArtist.distinctBy { it.id }
                    .filter { album -> album.id != albumWithSongs?.album?.id }
                if (fromArtist.isNotEmpty()) {
                    val link = moreFromArtistLink
                    auraAlbumRelatedShelf(
                        key = "from_artist",
                        titleRes = if (link?.artistName.isNullOrBlank()) R.string.more_from_artist else R.string.more_from_artist_named,
                        titleArg = link?.artistName?.takeIf { it.isNotBlank() },
                        onSeeAll = link?.let { l ->
                            {
                                ActionLog.tap(ActionId.ALBUM_MORE_FROM_ARTIST_ALL)
                                openArtistDiscography(navController, l)
                            }
                        },
                        items = fromArtist,
                        navController = navController,
                        playerConnection = playerConnection,
                        haptic = haptic,
                        menuState = menuState,
                        coroutineScope = coroutineScope,
                        isTvOrCar = isTvOrCar,
                        mediaMetadata = mediaMetadata,
                        isPlaying = isPlaying,
                    )
                }
                // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»): the foot always ends with suggestions.
                if (bitChordRelease && album.songs.isNotEmpty()) {
                    item(key = "aura_album_suggested", contentType = "aura_album_suggested") {
                        AuraSuggestedFooter(
                            ofCloud = cloudPage,
                            footerPage = footerPage,
                            withOnline = !album.album.isLocal && versions.isEmpty() && releases.isEmpty() && related.isEmpty() && featuredOn.isEmpty() &&
                                fromArtist.isEmpty(),
                            excludeIds = setOf(album.album.id),
                            navController = navController,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            } else if (notFound) {
                // Terminal NOT_FOUND: the album is gone from YouTube. Deliberately NO retry — the
                // classic screen makes the same distinction, because retrying a deleted album can only
                // fail and the generic "check your connection" would send the user hunting a problem
                // that does not exist.
                item(key = "aura_album_not_found", contentType = "aura_album_not_found") {
                    Column {
                        Spacer(Modifier.height(auraStatusBarPadding() + 72.dp))
                        AuraEmpty(text = stringResource(R.string.album_no_longer_available))
                    }
                }
            } else if (hasFailed) {
                item(key = "aura_album_error", contentType = "aura_album_error") {
                    Column {
                        Spacer(Modifier.height(auraStatusBarPadding() + 72.dp))
                        AuraDetailErrorState(
                            message = stringResource(R.string.couldnt_load_album),
                            onRetry = viewModel::load,
                        )
                    }
                }
            } else {
                item(key = "aura_album_skeleton", contentType = "aura_album_skeleton") {
                    Column {
                        if (preview != null) {
                            AuraAlbumPreviewHeader(preview, onOpenArtist = { artistId -> navController.navigateOnce("artist/$artistId") })
                        } else {
                            Spacer(Modifier.height(auraStatusBarPadding() + 56.dp))
                        }
                        ShimmerHost { repeat(8) { AuraDetailSkeletonRow() } }
                    }
                }
            }
        }

        // Row 1030 review (row 876's rule, AGENTS rule 7): the animated sleeve sits under BitChord's top blur strip (and in
        // two columns its header never scrolls away), so a blur there would re-blur every canvas frame. While the moving
        // sleeve's header is the first item of its list, the strip wears BitChord's plain gradient instead (null state).
        val releaseMovingSleeve = bitChordRelease && albumCanvasEnabled &&
            (canvasArtwork?.animated != null || canvasArtwork?.videoUrl != null)
        val sleeveList = if (headerWidth != null) headerListState else listState
        val sleeveUnderStrip by remember(sleeveList) { derivedStateOf { sleeveList.firstVisibleItemIndex == 0 } }

        // ── Barra superior ────────────────────────────────────────────────────────────────────────
        AuraDetailTopBar(
            listState = listState,
            title = album?.album?.title.orEmpty(),
            // While loading, the skeleton's shimmer sits under the strip too (rule 7, as the artist page).
            topFadeHaze = if (releaseMovingSleeve && sleeveUnderStrip || bitChordRelease && album == null) null else fadeHaze,
            inSelectMode = inSelectMode,
            selectionCount = selection.size,
            onBack = { if (inSelectMode) onExitSelectionMode() else navController.navigateUp() },
            selectionActions = {
                Checkbox(
                    checked = selection.size == filteredSongs.size && selection.isNotEmpty(),
                    onCheckedChange = {
                        if (selection.size == filteredSongs.size) {
                            selection.clear()
                        } else {
                            selection.clear()
                            selection.addAll(filteredSongs.map { it.id })
                        }
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = AuraPalette.Teal,
                        uncheckedColor = AuraPalette.OnGroundDisabled,
                        checkmarkColor = AuraPalette.OnAccent,
                    ),
                )
                AuraIconButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    enabled = selection.isNotEmpty(),
                    onClick = {
                        ActionLog.tap(ActionId.ALBUM_SELECTION_MENU)
                        menuState.show {
                            SelectionSongMenu(
                                songSelection = selection.mapNotNull { songId ->
                                    filteredSongs.find { it.id == songId }
                                },
                                onDismiss = menuState::dismiss,
                                clearAction = onExitSelectionMode,
                            )
                        }
                    },
                    size = 20.dp,
                )
            },
            actions = {
                if (album != null) {
                    if (bitChordRelease) {
                        AuraIconButton(
                            icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                            contentDescription = stringResource(R.string.download_or_export_title),
                            tint = if (downloadState == Download.STATE_COMPLETED) AuraPalette.Teal else AuraPalette.OnGround,
                            onClick = { ActionLog.tap(ActionId.ALBUM_DOWNLOAD); showReleaseDownloadSheet = true },
                            size = 20.dp,
                        )
                    }
                    // Row 1980: an album of the phone's or the cloud's files has no address to share.
                    if (!album.album.isLocal) AuraIconButton(
                        icon = AuraIcons.Share,
                        contentDescription = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.ALBUM_SHARE)
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND)
                                .apply {
                                    type = "text/plain"
                                    putExtra(
                                        android.content.Intent.EXTRA_TEXT,
                                        ShareLinks.albumShareText(
                                            album.album.playlistId,
                                            album.album.id,
                                            album.album.title,
                                            album.artists.map { it.name },
                                        ),
                                    )
                                }
                            context.startActivity(
                                android.content.Intent.createChooser(intent, null),
                            )
                        },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.more_options),
                        onClick = {
                            ActionLog.tap(ActionId.ALBUM_MENU)
                            menuState.show {
                                AlbumMenu(
                                    originalAlbum = Album(album.album, album.artists),
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                    sourceRoute = albumSourceRoute,
                                )
                            }
                        },
                        size = 20.dp,
                    )
                }
            },
        )
    }

    if (showReleaseDownloadSheet && album != null) {
        val downloadItems = remember(album.songs) { album.songs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = album.album.title,
            offlineState = downloadState,
            onDismiss = { showReleaseDownloadSheet = false },
        )
    }
}

// ── Hero ──────────────────────────────────────────────────────────────────────────────────────────

/**
 * The full-bleed cover, its canvas video and the scrim that hands the image over to the ground.
 *
 * The parallax is a DRAW-phase read: `listState`'s offset is sampled inside [graphicsLayer], so the
 * hero translates and fades without recomposing anything, which is what keeps a scrolling album off
 * the thermal budget.
 *
 * A wide pane (see [AURA_WIDE_HERO_MIN_WIDTH], measured on the CONTENT pane so a narrow split-screen still behaves
 * like a phone) does not use this hero at all: the screen draws [AuraWideTop] (AuraWideHero.kt) — cover on the
 * left, title and actions on its right — because a full-width square hero on a foldable or a TV eats the screen.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
internal fun AuraAlbumHero(
    thumbnailUrl: String?,
    albumId: String?,
    canvasPrimaryUrl: String?,
    canvasFallbackUrl: String?,
    canvasEnabled: Boolean,
    isPlaying: Boolean,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    /** Seed of the placeholder gradient when there is no image (the album uses its own thumbnail url). */
    seed: String? = thumbnailUrl,
    /**
     * A local playlist's first four covers: drawn as a full-bleed 2×2 mosaic instead of one image, so a playlist wears the
     * album page's hero (owner 2026-10-18: «las portadas de las listas… las quiero como se muestran las de los álbumes»).
     */
    mosaic: List<String?>? = null,
    /** Drawn over the finished hero (a playlist's ✎ button). */
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    /**
     * `false` in the two-column header (registry row 876), where the hero stays in view while the songs scroll: the
     * progressive blur is dropped while the canvas video plays, as [AuraWideTop] never had one. A still cover keeps it.
     */
    blurMovingMedia: Boolean = true,
    /** A list YouTube Music or Aura made (registry 961): its generated cover, drawn instead of [mosaic] / [thumbnailUrl]'s image. */
    generated: AuraGeneratedCover? = null,
    /**
     * With [generated] (row 1044): the list's own padding does not already hold the status bar, so the frame's colour runs under
     * it (the same flag as [AuraFramedHeaderCard]'s `statusBarInset`).
     */
    frameStatusBarInset: Boolean = true,
    /**
     * With [generated] (row 1044, re-review): the page's top bar is opaque right now (selection mode: its dark glass plate covers
     * the status bar), so the status-bar icons stay the app's light ones even over a light frame.
     */
    frameTopBarOpaque: Boolean = false,
    /** Row 1236: [thumbnailUrl] is a list's own picture ([AuraCover]'s `listArt`). */
    listArt: Boolean = LocalAuraListArt.current,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Hoisted: inside the inner Box the closest implicit receiver is BoxScope, not
        // BoxWithConstraintsScope, so `maxWidth` cannot be reached there without an explicit receiver.
        val heroWidth = maxWidth
        // The parallax, a draw-phase read shared by the hero and the layer drawn over it (the ✎).
        val parallax = Modifier.graphicsLayer {
            val scrolled = if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                size.height
            }
            translationY = scrolled * 0.35f
            alpha = (1f - scrolled / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
        }
        if (generated != null) {
            AuraWholeFrameHero(
                generated = generated,
                artUrl = thumbnailUrl,
                seed = seed ?: generated.title,
                heroWidth = heroWidth,
                listState = listState,
                statusBarInset = frameStatusBarInset,
                topBarOpaque = frameTopBarOpaque,
                overlay = overlay,
            )
            return@BoxWithConstraints
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(parallax)
                // Fila 355: dissolves into the page instead of ending on a line (AuraHeroFade.kt).
                .auraHeroDissolve(),
        ) {
            // 🔴 EL MISMO CRISTAL QUE LA PORTADA DE ARTISTA (dueño, 2026-09-17, punto 8:
            // *"aplicar el mismo estilo y efecto de cristal borroso que tienen las portadas de los
            // artistas a las portadas de los álbumes"*).
            //
            // Es la receta de `AuraArtistHero`, literal: la capa de medios es la FUENTE del haze y una
            // banda de 200 dp la muestrea con `progressive`, así que el radio CRECE hacia abajo en vez
            // de ser uniforme con la opacidad en rampa — esa diferencia es la que se ve "como cristal".
            //
            // Aquí decía *"un degradado, nunca un desenfoque: un blur a pantalla completa es lo que
            // prohíbe el contrato térmico"*. Ese contrato se respeta igual y por el mismo motivo que en
            // la de artista: el desenfoque **no** es a pantalla completa, se queda en una banda de
            // 200 dp para que su coste no crezca con el alto de la portada, mientras el oscurecido
            // — que es solo color — dispone del 70 % para subir. Una rampa corta obliga a una pendiente
            // de opacidad fuerte, y una pendiente fuerte ES el borde visible que se intenta evitar.
            //
            // El canvas (vídeo de fondo) queda DENTRO de la fuente a propósito: así se desenfoca
            // también, que es justo lo que la primera versión de la de artista no podía hacer y por lo
            // que había que saltarse el efecto mientras el vídeo sonaba.
            val heroHaze = remember { HazeState() }
            // Lean mode (registry 395): no blur sampling, a smaller decode — the hero keeps its scrim and its dissolve.
            val lean = rememberLeanMode()
            // Row 1383: the «light effects» tier drops the hero band's blur too (the scrim and the dissolve stay).
            val heroBlurOff = lean || iad1tya.echo.music.utils.rememberAuraLightTier()
            Box(modifier = Modifier.fillMaxSize().then(if (heroBlurOff) Modifier else Modifier.hazeSource(heroHaze))) {
                if (mosaic != null && mosaic.size >= 2) {
                    Column(Modifier.fillMaxSize()) {
                        repeat(2) { rowIndex ->
                            Row(Modifier.weight(1f)) {
                                repeat(2) { columnIndex ->
                                    val index = rowIndex * 2 + columnIndex
                                    AuraCover(
                                        thumbnailUrl = mosaic.getOrNull(index),
                                        size = heroWidth / 2,
                                        seed = "$seed#$index",
                                        shape = androidx.compose.ui.graphics.RectangleShape,
                                        decodeTo = if (lean) 256 else 512,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    AuraCover(
                        thumbnailUrl = thumbnailUrl,
                        size = heroWidth,
                        // Ronda 5: destino de la transición hero — ver AuraSharedTransition.kt.
                        modifier = if (albumId != null) {
                            Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Album, albumId)
                        } else Modifier,
                        seed = seed,
                        shape = androidx.compose.ui.graphics.RectangleShape,
                        decodeTo = if (lean) 640 else 1200,
                        ratio = 1f,
                        listArt = listArt,
                    )
                }

                if (canvasEnabled && (canvasPrimaryUrl != null || canvasFallbackUrl != null)) {
                    CanvasArtworkPlayer(
                        primaryUrl = canvasPrimaryUrl,
                        fallbackUrl = canvasFallbackUrl,
                        // HALLAZGO-059 made this follow the music; row 523 (owner 2026-10-29: «solo se reproducen cuando doy
                        // play, eso no me gusta en los álbumes») reverts it HERE ONLY: the album's own page is the one place
                        // the cover is the content. The full player (Thumbnail) still pauses with the music, and
                        // CanvasArtworkPlayer already stops with the app in the background.
                        isPlaying = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // El desenfoque progresivo. 200 dp y radio 32 dp, los valores del original.
            // Owner 2026-12-11: same as the artist — the cover is sharp at rest; the crystal band comes in once it scrolls.
            val coverBlurOn by remember(listState) {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .align(Alignment.BottomCenter)
                    .then(
                        if (heroBlurOff) {
                            Modifier
                        } else if (!blurMovingMedia && canvasEnabled && (canvasPrimaryUrl != null || canvasFallbackUrl != null)) {
                            // Row 876: a hero that never scrolls away must not re-blur every canvas frame (rule 7).
                            Modifier
                        } else if (!coverBlurOn) {
                            Modifier
                        } else {
                            Modifier.hazeEffect(heroHaze) {
                                blurRadius = 32.dp
                                // Row 1156: sampled at a third of the resolution, like the shell's glass (without noise: row 1063's mosaic at
                                // that scale).
                                noiseFactor = 0f
                                inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
                                progressive = HazeProgressive.verticalGradient(
                                    startIntensity = 0f,
                                    endIntensity = 1f,
                                )
                            }
                        },
                    ),
            )

            // El oscurecido, en una caja APARTE y MÁS ALTA que el desenfoque — ver el comentario de
            // arriba: es el detalle que más se nota.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroWidth * 0.7f)
                    .align(Alignment.BottomCenter)
                    .drawWithCache {
                        val scrim = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)),
                        )
                        onDrawBehind { drawRect(scrim) }
                    },
            )
        }
        // Row 1044 (review): drawn OVER the dissolving hero, not inside it — its mask took the bottom 45 % of whatever it held,
        // and with it the ✎ «Cambiar portada» (≈5 % opacity at the foot): changing a list's cover was practically hidden.
        // Re-review: gone (no tap, no TalkBack node) once the parallax has faded it to a quarter — a boolean derived from the
        // scroll, so the page recomposes when it flips, never per frame.
        val heroPx = with(LocalDensity.current) { heroWidth.toPx() }
        val overlayLive by remember(listState, heroPx) {
            derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < heroPx * AURA_HERO_OVERLAY_LIVE }
        }
        if (overlay != null && overlayLive) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(parallax),
                content = overlay,
            )
        }
    }
}

/**
 * Row 1044 (owner 2026-12-09: «así como muestra los marcos de Spotify en pantalla completa de sus playlists, así mismo las quiero»;
 * review: the dissolve and the blur must not take the frame's own content): a list that wears the frame opens on it the width of
 * the page and WHOLE — photo, name, mark and ✎ at full opacity, never under the dissolve, the blur or the scrim. The frame's flat
 * colour runs up under the status bar and the top bar (so the mark and the name never sit under them) and, below the square,
 * fades into the page: the hero still has no end line (row 355), but the fade happens under the frame, not over it.
 * No blur, no offscreen layer: cheaper than the photo hero.
 */
@Composable
private fun AuraWholeFrameHero(
    generated: AuraGeneratedCover,
    artUrl: String?,
    seed: String,
    heroWidth: androidx.compose.ui.unit.Dp,
    listState: LazyListState,
    statusBarInset: Boolean,
    topBarOpaque: Boolean,
    overlay: (@Composable BoxScope.() -> Unit)?,
) {
    val groundArgb = remember(generated.frameKey, generated.title) { AuraFrameColours.ground(generated.frameKey ?: generated.title) }
    val ground = Color(groundArgb)
    val lean = rememberLeanMode()
    // Re-review: the square slides down at the parallax rate (0.35) while the title, the count and the buttons come up at the
    // list's, so its foot reaches them after AURA_WHOLE_FRAME_FADE / 0.35 of scroll. The frame is opaque to its foot (the
    // photo hero dissolves its last 45 %), so it is faded out by then — or by 60 % of the square, whichever comes first:
    // nothing opaque ever slides under the info block.
    val fadeOutPx = with(LocalDensity.current) {
        minOf(heroWidth.toPx() * 0.6f, AURA_WHOLE_FRAME_FADE.toPx() / AURA_HERO_PARALLAX)
    }
    val frameAlpha: (Float) -> Float = { scrolled -> (1f - scrolled / fadeOutPx).coerceIn(0f, 1f) }
    // The ✎ leaves with the frame (no tap or TalkBack node once it is faint); a boolean, so the page recomposes when it flips.
    val overlayLive by remember(listState, fadeOutPx) {
        derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < fadeOutPx * AURA_HERO_OVERLAY_LIVE }
    }
    // A light frame (black ink) under the status bar: dark status-bar icons while it is mostly shown there.
    if (statusBarInset && AuraFrameColours.ink(groundArgb) == android.graphics.Color.BLACK) {
        val frameUnderStatusBar by remember(listState, fadeOutPx) {
            derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < fadeOutPx * 0.5f }
        }
        // Not while the top bar's dark plate covers the status bar (selection mode): the clock would vanish on it.
        AuraDarkStatusBarIcons(dark = frameUnderStatusBar && !topBarOpaque)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        // The strip and the square move at the parallax rate; the fade strip below stays with the list, only fading.
        // Re-review: drawn ABOVE the fade strip (zIndex), which comes later in the Column — the square slides down over it,
        // so the fade stays under the frame and never covers its foot (photo, name, ✎) while scrolling.
        Column(
            modifier = Modifier
                .zIndex(1f)
                .fillMaxWidth()
                .graphicsLayer {
                    val scrolled = auraHeroScrolled(listState, fadeOutPx)
                    translationY = scrolled * AURA_HERO_PARALLAX
                    alpha = frameAlpha(scrolled)
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ground)
                    .then(if (statusBarInset) Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)) else Modifier)
                    // The top bar's height, as in [AuraFramedHeaderCard].
                    .height(56.dp),
            )
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                AuraCover(
                    thumbnailUrl = artUrl,
                    size = heroWidth,
                    seed = seed,
                    shape = androidx.compose.ui.graphics.RectangleShape,
                    decodeTo = if (lean) 640 else 1200,
                    ratio = 1f,
                    generated = generated,
                )
                // Read only when there is an overlay: no scroll subscription on a frame without ✎.
                if (overlay != null && overlayLive) overlay(this)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AURA_WHOLE_FRAME_FADE)
                .graphicsLayer { alpha = frameAlpha(auraHeroScrolled(listState, fadeOutPx)) }
                .background(
                    Brush.verticalGradient(
                        *heroDissolveStops(1f).map { (at, mask) -> at to ground.copy(alpha = mask.alpha) }.toTypedArray(),
                    ),
                ),
        )
    }
}

/** How far the list has scrolled past the top of its first item (the header); [past] once that item has left. */
private fun auraHeroScrolled(listState: LazyListState, past: Float): Float =
    if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else past

/** The heroes' parallax rate: the cover moves down this share of the scroll. */
private const val AURA_HERO_PARALLAX = 0.35f

/**
 * Row 1044: the overlay (✎) stays in the page — tappable, read by TalkBack — while its hero is above 25 % opacity (re-review:
 * a button nobody can see any more must not take a tap); the share of the fade-out scroll after which it leaves.
 */
private const val AURA_HERO_OVERLAY_LIVE = 0.75f

/**
 * Row 1044 (re-review): dark status-bar icons over a light frame (yellow, orange, coral, lime, teal, blue, pink — the frames
 * whose ink is black; white icons there read at 1.3–2.8 : 1). The app sets light icons once (MainActivity, dark-only design);
 * this flips them only while [dark] and puts the app's light icons back when [dark] flips, the page leaves or the player sheet is
 * expanded over it (its haze source is the overlays' then; with no glass, the player cannot be told apart, so nothing changes).
 */
@Composable
private fun AuraDarkStatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val playerSheet = LocalPlayerSheetHazeState.current
    val playerUp = playerSheet == null || LocalOverlayHazeState.current === playerSheet
    val want = dark && !playerUp && !view.isInEditMode
    DisposableEffect(view, want) {
        val window = view.context.auraFindActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (!want || controller == null) {
            onDispose { }
        } else {
            // Counted, not saved-and-restored: two framed lists composed at once (one opening over the other) must not
            // hand the icons back in the wrong order. With no request left, the app's own value (light icons: dark-only design).
            AuraDarkStatusBarRequests.count++
            controller.isAppearanceLightStatusBars = true
            onDispose {
                AuraDarkStatusBarRequests.count = (AuraDarkStatusBarRequests.count - 1).coerceAtLeast(0)
                if (AuraDarkStatusBarRequests.count == 0) controller.isAppearanceLightStatusBars = false
            }
        }
    }
}

/** Pages asking for dark status-bar icons right now (main thread only: composition and its effects). */
private object AuraDarkStatusBarRequests {
    var count = 0
}

private tailrec fun android.content.Context.auraFindActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.auraFindActivity()
    else -> null
}

/** Row 1044: how far below the whole frame its colour fades into the page. */
internal val AURA_WHOLE_FRAME_FADE = 72.dp

// ── Cabecera ──────────────────────────────────────────────────────────────────────────────────────

/**
 * «Aleatorio» of an album: the shared [rememberShuffleMemoryPrompt] on the `"AL:"` context over the RAW album (never the
 * liked-first display list). Shared by this header and the TV album (ui/tv), so the two can never shuffle differently.
 */
@Composable
internal fun rememberAuraAlbumShuffle(
    album: iad1tya.echo.music.db.entities.AlbumWithSongs,
    playlistId: String,
): () -> Unit {
    val playerConnection = LocalPlayerConnection.current
    val albumShuffleContextId = ShuffleContexts.album(album.album.id)
    val albumPlayedForStart = rememberPlayedShuffleSet(albumShuffleContextId)
    val albumSourceRoute = rememberAlbumQueueSourceRoute(album.album.id)
    return rememberShuffleMemoryPrompt(
        contextId = albumShuffleContextId,
        playedCount = album.songs.count {
            it.id in albumPlayedForStart
        },
        totalCount = album.songs.size,
    ) { resetMemory ->
        if (playerConnection == null) return@rememberShuffleMemoryPrompt
        playerConnection.service.getAutomix(playlistId)
        // The RAW album, never the liked-first display list: shuffling a biased list stays biased.
        // Still a LocalAlbumRadio, so YouTube's album-radio continuation (what plays AFTER the album)
        // survives and the no-repeat memory is added on top of it.
        val seed = ShuffleContexts.seedPlayedIds(
            resetMemory = resetMemory,
            songIds = album.songs.map { it.id },
            shufflePlayed = albumPlayedForStart,
            playTimeMs = { id -> album.songs.firstOrNull { it.id == id }?.song?.totalPlayTime ?: 0L },
        )
        val (unheard, heard) = if (resetMemory) {
            album.songs to emptyList()
        } else {
            album.songs.partition { it.id !in seed }
        }
        val openerId = (unheard.ifEmpty { heard }).randomOrNull()?.id
        playerConnection.playQueue(
            LocalAlbumRadio(
                albumWithSongs = album,
                startIndex = openerId
                    ?.let { id -> album.songs.indexOfFirst { it.id == id } }
                    ?.coerceAtLeast(0)
                    ?: 0,
                contextId = albumShuffleContextId,
                startShuffled = true,
                seedPlayedIds = seed,
                sourceRoute = albumSourceRoute,
            ),
        )
    }
}

/** «Guardar» of an album: the bookmark toggle, and liking it also downloads it (download-on-like). Shared with the TV album. */
internal fun auraToggleAlbumSaved(
    album: iad1tya.echo.music.db.entities.AlbumWithSongs,
    database: iad1tya.echo.music.db.MusicDatabase,
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
) {
    val willLike = album.album.bookmarkedAt == null
    database.query { update(album.album.toggleLike()) }
    // Liking an album also downloads it — the classic mirror of
    // download-on-like for a single song.
    if (willLike) {
        scope.launch {
            iad1tya.echo.music.utils.downloadSongsIfAutoOnLike(
                context,
                album.songs,
            )
        }
    }
}

/**
 * Title, artist(s), the technical meta line, the three actions and the "Acerca de" block.
 *
 * Every action is passed in or built from the classic call, and the shuffle is the shared
 * [rememberShuffleMemoryPrompt] on the `"AL:"` context — see the file KDoc for why the prefix is not
 * `"PL:"` (the startup orphan prune deletes `PL:%` contexts with no playlist row).
 */
@Composable
private fun AuraAlbumHeader(
    album: iad1tya.echo.music.db.entities.AlbumWithSongs,
    radarType: String?,
    youTubeType: String?,
    filteredSongs: List<iad1tya.echo.music.db.entities.Song>,
    playlistId: String,
    isPlaying: Boolean,
    isCurrentAlbum: Boolean,
    downloadState: Int,
    description: String?,
    descriptionRuns: List<com.music.innertube.models.Run>?,
    descriptionFromApple: Boolean,
    /** Row 1040: the Wikipedia article «Acerca de» was taken from (its credit line opens it); null when it is not Wikipedia's. */
    descriptionWikipediaUrl: String?,
    /** Row 1040: «Lo que dijo la crítica» under «Acerca de»; null: no card. */
    criticReview: iad1tya.echo.music.utils.AlbumCriticReview?,
    descriptionLanguage: String?,
    appleInfo: iad1tya.echo.music.utils.AppleMusicAlbumPage.Info?,
    isTvOrCar: Boolean,
    onOpenArtist: (String) -> Unit,
    onToggleSave: () -> Unit,
    modifier: Modifier = Modifier,
    /** Wide layout: text starts at the left of the column beside the cover instead of centring under it. */
    startAligned: Boolean = false,
    /** Row 1030: the animated cover plays inside BitChord's sleeve (the release page only). */
    canvasPrimaryUrl: String? = null,
    canvasFallbackUrl: String? = null,
    canvasEnabled: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    // The unified download button (owner 2026-10-19): one entry for offline / MP3 / video, and for a whole album
    // it asks «todas o elegir» before anything is downloaded. The ⋮ menu keeps every download action it had.
    var showDownloadSheet by remember { mutableStateOf(false) }

    val albumShuffleContextId = ShuffleContexts.album(album.album.id)
    val albumPlayedForStart = rememberPlayedShuffleSet(albumShuffleContextId)
    val onShuffleClick = rememberAuraAlbumShuffle(album, playlistId)
    val rememberedSourceRoute = rememberAlbumQueueSourceRoute(album.album.id)

    if (LocalAuraBitChordRelease.current) {
        AuraAlbumReleaseHeader(
            album = album,
            radarType = radarType,
            youTubeType = youTubeType,
            playlistId = playlistId,
            isPlaying = isPlaying,
            isCurrentAlbum = isCurrentAlbum,
            downloadState = downloadState,
            description = description,
            descriptionRuns = descriptionRuns,
            descriptionFromApple = descriptionFromApple,
            descriptionWikipediaUrl = descriptionWikipediaUrl,
            criticReview = criticReview,
            descriptionLanguage = descriptionLanguage,
            appleInfo = appleInfo,
            onOpenArtist = onOpenArtist,
            onToggleSave = onToggleSave,
            onShuffleClick = onShuffleClick,
            playedCount = album.songs.count { it.id in albumPlayedForStart },
            canvasPrimaryUrl = canvasPrimaryUrl,
            canvasFallbackUrl = canvasFallbackUrl,
            canvasEnabled = canvasEnabled,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (startAligned) 0.dp else AuraSpacing.Gutter),
        horizontalAlignment = if (startAligned) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Text(
            text = album.album.title,
            style = AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            textAlign = if (startAligned) androidx.compose.ui.text.style.TextAlign.Start
            else androidx.compose.ui.text.style.TextAlign.Center,
        )

        val singleArtist = album.artists.singleOrNull()
        if (singleArtist != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.ALBUM_ARTIST); onOpenArtist(singleArtist.id) },
                        contentDescription = singleArtist.name,
                    )
                    .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                AuraCover(
                    thumbnailUrl = singleArtist.thumbnailUrl,
                    size = 28.dp,
                    seed = singleArtist.id,
                    shape = CircleShape,
                    decodeTo = 128,
                )
                Text(
                    text = singleArtist.name,
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // "ÁLBUM · 2019 · 12 CANCIONES · 48:31" — the classic meta line, as the redesign's technical
        // type. The track word is the app's own plural (the classic literal was English "Tracks").
        val totalSeconds = remember(album) { album.songs.sumOf { it.song.duration } }
        val releaseType = albumReleaseType(album, radarType, youTubeType)
        val metaLine = listOfNotNull(
            stringResource(albumTypeLabelRes(releaseType)),
            album.album.year?.toString(),
            pluralStringResource(R.plurals.n_song, album.songs.size, album.songs.size),
            makeTimeString(totalSeconds * 1000L),
        ).joinToString(" · ").uppercase(Locale.ROOT)

        AuraTechnicalText(text = metaLine)
        // Owner 2026-12-03: Apple Music's exact release date on its own line, and its ℗ line under it, when Apple knows the album. The
        // meta line keeps the year: with the date in it, the track count and the duration were cut at 360 dp.
        appleReleaseDateText(appleInfo)?.let { date ->
            AuraTechnicalText(text = date, modifier = Modifier.padding(top = 2.dp))
        }
        appleInfo?.copyright?.let { copyright ->
            AuraTechnicalText(text = copyright, modifier = Modifier.padding(top = 2.dp))
        }
        // Owner 2026-12-03: informative only — what APPLE's catalogue offers this album in, never what Aura plays.
        appleAudioLabel(appleInfo)?.let { label ->
            AuraTechnicalText(text = label, color = AuraPalette.Teal, modifier = Modifier.padding(top = 2.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            if (album.album.explicit) {
                // Same «E» badge as the rows (Apple); the tick of the whole-album download follows it.
                AuraExplicitBadge()
            }
            // The whole-album download state. Real data: the same DownloadUtil flow every row's tick
            // reads. The classic screen computes this value and never draws it.
            when (downloadState) {
                Download.STATE_COMPLETED -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AuraIconGlyph(
                        icon = AuraIcons.Download,
                        contentDescription = null,
                        size = 14.dp,
                        tint = AuraPalette.Teal,
                    )
                    AuraTechnicalText(
                        text = stringResource(R.string.filter_downloaded).uppercase(Locale.ROOT),
                        color = AuraPalette.Teal,
                    )
                }

                Download.STATE_DOWNLOADING -> AuraTechnicalText(
                    text = stringResource(R.string.downloading).uppercase(Locale.ROOT),
                    color = AuraPalette.OnGroundFaint,
                )

                else -> Unit
            }
        }

        // "Aleatorio mejorado · X/Y reproducidas" — the shared chip, which hides itself when the
        // feature is off.
        EnhancedShuffleChip(
            playedCount = album.songs.count {
                it.id in albumPlayedForStart
            },
            total = album.songs.size,
            modifier = Modifier.padding(top = 10.dp),
            glass = auraBitChordChrome(),
        )

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuraDetailCircleButton(
                icon = if (album.album.bookmarkedAt != null) AuraIcons.HeartFilled else AuraIcons.Heart,
                contentDescription = if (album.album.bookmarkedAt != null) {
                    stringResource(R.string.saved)
                } else {
                    stringResource(R.string.save)
                },
                tint = if (album.album.bookmarkedAt != null) AuraPalette.Teal else AuraPalette.OnGround,
                onClick = { ActionLog.tap(ActionId.ALBUM_SAVE); onToggleSave() },
                modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
            )

            AuraDetailCircleButton(
                icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                contentDescription = stringResource(R.string.download_or_export_title),
                tint = if (downloadState == Download.STATE_COMPLETED) AuraPalette.Teal else AuraPalette.OnGround,
                onClick = { ActionLog.tap(ActionId.ALBUM_DOWNLOAD); showDownloadSheet = true },
                modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
            )

            AuraDetailActionButton(
                icon = if (isPlaying && isCurrentAlbum) AuraIcons.Pause else AuraIcons.Play,
                label = if (isPlaying && isCurrentAlbum) {
                    stringResource(R.string.pause)
                } else {
                    stringResource(R.string.play)
                },
                accent = true,
                onClick = {
                    ActionLog.tap(ActionId.ALBUM_PLAY)
                    if (isPlaying && isCurrentAlbum) {
                        playerConnection.player.pause()
                    } else if (isCurrentAlbum) {
                        // Review C3: through PlayerConnection, so it reaches the controlled device like the mini player does.
                        playerConnection.play()
                    } else {
                        playerConnection.service.getAutomix(playlistId)
                        // RAW album in disc order. MusicService.playQueue re-applies hide-explicit /
                        // hide-video, so the Play button matches the numbered list.
                        playerConnection.playQueue(
                            LocalAlbumRadio(album, contextId = albumShuffleContextId, sourceRoute = rememberedSourceRoute),
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
            )

            AuraDetailCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle_label),
                onClick = { ActionLog.tap(ActionId.ALBUM_SHUFFLE); onShuffleClick() },
                modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
            )
        }

        Spacer(Modifier.height(20.dp))

        // "Acerca de este álbum". Row 1205 (owner 2026-12-14, «Los álbumes tiene información genérica»): only a text written about
        // this album; without one there is no block (the sentence made up from its title, artist and song count is gone).
        val fetchedAbout = descriptionRuns?.takeIf { it.isNotEmpty() }?.joinToString("") { it.text } ?: description
        // Owner 2026-12-03: a fetched description not in the app's language is offered translated.
        val translation = rememberAboutTranslation(fetchedAbout, descriptionLanguage)
        if (!fetchedAbout.isNullOrBlank()) Column(Modifier.fillMaxWidth()) {
            AuraSectionLabel(text = stringResource(R.string.about_album).uppercase(Locale.ROOT))
            Spacer(Modifier.height(6.dp))
            AuraDetailDescription(
                text = if (translation.showsTranslation) translation.text.orEmpty() else description ?: fetchedAbout,
                runs = descriptionRuns?.takeUnless { translation.showsTranslation }?.map {
                    LinkSegment(text = it.text, url = it.navigationEndpoint?.urlEndpoint?.url)
                },
            )
            // Owner 2026-12-03: Apple Music's editor notes say where they come from, like the artist page's web bio.
            if (descriptionFromApple) {
                Text(
                    text = stringResource(R.string.album_description_source_apple),
                    style = AuraType.NavLabel,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            descriptionWikipediaUrl?.let { AlbumWikipediaSourceLine(it) }
            AboutTranslationLine(translation)
        }
        criticReview?.let { review ->
            Spacer(Modifier.height(16.dp))
            AuraSectionLabel(text = stringResource(R.string.album_critics_title).uppercase(Locale.ROOT))
            Spacer(Modifier.height(6.dp))
            AlbumCriticsCard(review)
        }

        if (album.artists.size > 1) {
            Spacer(Modifier.height(14.dp))
            val byLabel = stringResource(R.string.by_text)
            val accent = AuraPalette.Teal
            val byLine = remember(album.artists, byLabel, accent) {
                buildAnnotatedString {
                    append(byLabel)
                    append(" ")
                    album.artists.forEachIndexed { index, artist ->
                        withLink(LinkAnnotation.Clickable(artist.id) { onOpenArtist(artist.id) }) {
                            withStyle(SpanStyle(color = accent)) { append(artist.name) }
                        }
                        if (index != album.artists.lastIndex) append(", ")
                    }
                }
            }
            Text(
                text = byLine,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(6.dp))
    }

    if (showDownloadSheet) {
        val downloadItems = remember(album.songs) { album.songs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = album.album.title,
            offlineState = downloadState,
            onDismiss = { showDownloadSheet = false },
        )
    }
}

/**
 * Row 1030: the album / EP / single as BitChord's release header — the sleeve (with the animated cover when it is on), the
 * title, the artists (each one a link), «Álbum · 2019 · 12 canciones · 48:31», Aura's lines under it (Apple's date and ℗,
 * the audio label, «E», the download state), Shuffle · Play · Save, «Aleatorio mejorado», then «Acerca de» with its
 * translation and Apple's source line. Download, Share and ⋯ are in the top bar's pill.
 */
@Composable
private fun AuraAlbumReleaseHeader(
    album: iad1tya.echo.music.db.entities.AlbumWithSongs,
    radarType: String?,
    youTubeType: String?,
    playlistId: String,
    isPlaying: Boolean,
    isCurrentAlbum: Boolean,
    downloadState: Int,
    description: String?,
    descriptionRuns: List<com.music.innertube.models.Run>?,
    descriptionFromApple: Boolean,
    /** Row 1040: the Wikipedia article «Acerca de» was taken from (its credit line opens it); null when it is not Wikipedia's. */
    descriptionWikipediaUrl: String?,
    /** Row 1040: «Lo que dijo la crítica» under «Acerca de»; null: no card. */
    criticReview: iad1tya.echo.music.utils.AlbumCriticReview?,
    descriptionLanguage: String?,
    appleInfo: iad1tya.echo.music.utils.AppleMusicAlbumPage.Info?,
    onOpenArtist: (String) -> Unit,
    onToggleSave: () -> Unit,
    onShuffleClick: () -> Unit,
    playedCount: Int,
    canvasPrimaryUrl: String?,
    canvasFallbackUrl: String?,
    canvasEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val albumShuffleContextId = ShuffleContexts.album(album.album.id)
    val rememberedSourceRoute = rememberAlbumQueueSourceRoute(album.album.id)
    val releaseType = albumReleaseType(album, radarType, youTubeType)
    val totalSeconds = remember(album) { album.songs.sumOf { it.song.duration } }
    val meta = listOfNotNull(
        stringResource(albumTypeLabelRes(releaseType)),
        album.album.year?.toString(),
        pluralStringResource(R.plurals.n_song, album.songs.size, album.songs.size),
        makeTimeString(totalSeconds * 1000L),
    ).joinToString(" · ")
    val single = album.artists.singleOrNull()
    // Every artist stays one tap away: one = the whole line, several = each name is its own link.
    val credit = remember(album.artists) {
        if (album.artists.size <= 1) {
            album.artists.firstOrNull()?.name?.let { AnnotatedString(it) }
        } else {
            buildAnnotatedString {
                album.artists.forEachIndexed { index, artist ->
                    withLink(LinkAnnotation.Clickable(artist.id) { ActionLog.tap(ActionId.ALBUM_ARTIST); onOpenArtist(artist.id) }) {
                        append(artist.name)
                    }
                    if (index != album.artists.lastIndex) append(", ")
                }
            }
        }
    }
    val saved = album.album.bookmarkedAt != null
    val playingThis = isPlaying && isCurrentAlbum
    // Row 1205: only a text written about this album, never the sentence made up from its title, artist and song count.
    val fetchedAbout = descriptionRuns?.takeIf { it.isNotEmpty() }?.joinToString("") { it.text } ?: description
    val translation = rememberAboutTranslation(fetchedAbout, descriptionLanguage)
    Column(modifier.fillMaxWidth()) {
        AuraBitChordReleaseHeader(
            title = album.album.title,
            credit = credit,
            onCredit = single?.let { artist -> { ActionLog.tap(ActionId.ALBUM_ARTIST); onOpenArtist(artist.id) } },
            // Several artists: the line wraps, so no later name (and its link) is cut by the ellipsis.
            creditWraps = album.artists.size > 1,
            meta = meta,
            topPadding = auraReleaseHeaderTop(),
            sleeveModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Album, album.album.id),
            sleeve = { side ->
                AuraReleaseSleeveCover(
                    thumbnailUrl = album.album.thumbnailUrl,
                    side = side,
                    seed = album.album.thumbnailUrl,
                    overlay = if (canvasEnabled && (canvasPrimaryUrl != null || canvasFallbackUrl != null)) {
                        {
                            // Row 523: on the album's own page the animated cover moves whenever it is on screen.
                            CanvasArtworkPlayer(
                                primaryUrl = canvasPrimaryUrl,
                                fallbackUrl = canvasFallbackUrl,
                                isPlaying = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else null,
                )
            },
            extras = {
                appleReleaseDateText(appleInfo)?.let { date ->
                    AuraTechnicalText(text = date, modifier = Modifier.padding(top = 2.dp))
                }
                appleInfo?.copyright?.let { copyright ->
                    AuraTechnicalText(text = copyright, modifier = Modifier.padding(top = 2.dp))
                }
                appleAudioLabel(appleInfo)?.let { label ->
                    AuraTechnicalText(text = label, color = AuraPalette.Teal, modifier = Modifier.padding(top = 2.dp))
                }
                if (album.album.explicit || downloadState != Download.STATE_STOPPED) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        if (album.album.explicit) AuraExplicitBadge()
                        when (downloadState) {
                            Download.STATE_COMPLETED -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                AuraIconGlyph(icon = AuraIcons.Download, contentDescription = null, size = 14.dp, tint = AuraPalette.Teal)
                                AuraTechnicalText(
                                    text = stringResource(R.string.filter_downloaded).uppercase(Locale.ROOT),
                                    color = AuraPalette.Teal,
                                )
                            }

                            Download.STATE_DOWNLOADING -> AuraTechnicalText(
                                text = stringResource(R.string.downloading).uppercase(Locale.ROOT),
                                color = AuraPalette.OnGroundFaint,
                            )

                            else -> Unit
                        }
                    }
                }
            },
            actions = {
                AuraReleaseCircle(
                    icon = AuraIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle_label),
                    onClick = { ActionLog.tap(ActionId.ALBUM_SHUFFLE); onShuffleClick() },
                )
                AuraReleasePill(
                    icon = if (playingThis) AuraIcons.Pause else AuraIcons.Play,
                    label = stringResource(if (playingThis) R.string.pause else R.string.play),
                    filled = true,
                    onClick = {
                        ActionLog.tap(ActionId.ALBUM_PLAY)
                        if (playingThis) {
                            playerConnection.player.pause()
                        } else if (isCurrentAlbum) {
                            playerConnection.play()
                        } else {
                            playerConnection.service.getAutomix(playlistId)
                            playerConnection.playQueue(LocalAlbumRadio(album, contextId = albumShuffleContextId, sourceRoute = rememberedSourceRoute))
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                AuraReleaseCircle(
                    icon = if (saved) AuraIcons.Check else AuraIcons.Plus,
                    contentDescription = stringResource(if (saved) R.string.remove_from_library else R.string.add_to_library),
                    onClick = { ActionLog.tap(ActionId.ALBUM_SAVE); onToggleSave() },
                )
            },
            below = {
                EnhancedShuffleChip(
                    playedCount = playedCount,
                    total = album.songs.size,
                    modifier = Modifier.padding(top = 12.dp),
                )
            },
            // Row 1134: on a wide pane «Acerca de» sits beside the sleeve, under the title (Apple Music's album page).
            about = { wide ->
                if (!wide && !fetchedAbout.isNullOrBlank()) AuraReleaseAboutTitle(stringResource(R.string.about_album))
                // Row 1147: beside the sleeve it is never shorter than the loading header's reserved room, so the buttons stay put.
                Box {
                    if (wide) AuraReleaseWideAboutRoom()
                    Column(Modifier.fillMaxWidth().padding(horizontal = if (wide) 0.dp else AuraReleaseAboutGutter)) {
                        if (!fetchedAbout.isNullOrBlank()) AuraDetailDescription(
                            text = if (translation.showsTranslation) translation.text.orEmpty() else description ?: fetchedAbout,
                            runs = descriptionRuns?.takeUnless { translation.showsTranslation }?.map {
                                LinkSegment(text = it.text, url = it.navigationEndpoint?.urlEndpoint?.url)
                            },
                        )
                        if (descriptionFromApple) {
                            Text(
                                text = stringResource(R.string.album_description_source_apple),
                                style = AuraType.NavLabel,
                                color = AuraPalette.OnGroundMuted,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                        descriptionWikipediaUrl?.let { AlbumWikipediaSourceLine(it) }
                        AboutTranslationLine(translation)
                    }
                }
            },
        )
        criticReview?.let { review ->
            Spacer(Modifier.height(16.dp))
            AuraReleaseAboutTitle(stringResource(R.string.album_critics_title))
            AlbumCriticsCard(review, Modifier.padding(horizontal = AuraReleaseAboutGutter))
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** Row 1040: «Fuente: Wikipedia (CC BY-SA)» under a description taken from Wikipedia (the artist page's line); a tap opens the article. */
@Composable
private fun AlbumWikipediaSourceLine(url: String) {
    val uriHandler = LocalUriHandler.current
    Text(
        text = stringResource(R.string.artist_bio_source_wikipedia),
        style = AuraType.NavLabel,
        color = AuraPalette.OnGroundMuted,
        modifier = Modifier
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { runCatching { uriHandler.openUri(url) } }
            .tvFocusable(rememberIsTvOrCar(), AuraShapes.Pill, scaleFocused = 1f)
            .padding(top = 2.dp),
    )
}

/** Row 1262: one line on the album page — what happened with its full edition — and its action, in the accent colour. */
@Composable
internal fun AlbumEditionNotice(text: String, action: String, onAction: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = buildAnnotatedString {
            append(text)
            append(" · ")
            withStyle(SpanStyle(color = AuraPalette.Teal)) { append(action) }
        },
        style = AuraType.NavLabel,
        color = AuraPalette.OnGroundMuted,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onAction)
            .tvFocusable(rememberIsTvOrCar(), AuraShapes.Pill, scaleFocused = 1f),
    )
}

/**
 * Row 1040: «Lo que dijo la crítica» — the score line («Metacritic · 90/100»), the quote (offered in the app's language like
 * «Acerca de»), its critic and publication, and Wikipedia's credit; a tap on the credit opens the article.
 */
@Composable
private fun AlbumCriticsCard(review: iad1tya.echo.music.utils.AlbumCriticReview, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    val translation = rememberAboutTranslation(review.quote, review.edition)
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AuraPalette.CardFill)
            .padding(14.dp),
    ) {
        if (review.scoreSource != null && review.score != null) {
            Text(
                text = "${review.scoreSource} · ${review.score}",
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        translation.text?.let { quote ->
            Text(
                text = stringResource(R.string.album_critics_quote, quote),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGround,
            )
            if (review.critic != null && review.publication != null) {
                Text(
                    text = stringResource(R.string.album_critics_byline, review.critic, review.publication),
                    style = AuraType.NavLabel,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            AboutTranslationLine(translation)
        }
        val accent = AuraPalette.Teal
        Text(
            text = buildAnnotatedString {
                append(stringResource(R.string.album_critics_credit))
                append(" · ")
                withStyle(SpanStyle(color = accent)) { append(stringResource(R.string.album_critics_open_article)) }
            },
            style = AuraType.NavLabel,
            color = AuraPalette.OnGroundMuted,
            modifier = Modifier
                .padding(top = 8.dp)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { runCatching { uriHandler.openUri(review.url) } }
                .tvFocusable(rememberIsTvOrCar(), AuraShapes.Pill, scaleFocused = 1f),
        )
    }
}

/** Owner 2026-12-03: Apple Music's exact release date of the album in the app's locale, short («21 oct 2022»); null without one. */
@Composable
internal fun appleReleaseDateText(info: iad1tya.echo.music.utils.AppleMusicAlbumPage.Info?): String? {
    val date = info?.releaseDate ?: return null
    val locale = LocalConfiguration.current.locales[0]
    return remember(date, locale) { date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) }
}

/** «En Apple Music: Hi-Res Lossless · Dolby Atmos» when Apple offers the album so; null otherwise. */
@Composable
internal fun appleAudioLabel(info: iad1tya.echo.music.utils.AppleMusicAlbumPage.Info?): String? {
    val highlights = info?.badges?.highlights?.takeIf { it.isNotEmpty() } ?: return null
    return stringResource(R.string.album_apple_audio_label, highlights.joinToString(" · "))
}

/** Row 710: the album page's type (Sencillo/EP/Álbum), shared with the classic AlbumScreen. */
internal fun albumReleaseType(
    album: iad1tya.echo.music.db.entities.AlbumWithSongs,
    radarType: String?,
    youTubeType: String? = null,
): String =
    iad1tya.echo.music.releaseradar.ReleaseRadarMatching
        .albumPageType(radarType, album.album.songCount, album.album.title, youTubeType)

/**
 * Row 1070: [AuraAlbumReleaseHeader]'s sleeve, title, credit and year from YouTube's first answer ([AlbumViewModel.headerPreview]) while
 * the songs are read; Shuffle · Play · Save are drawn disabled (nothing to play or save yet). The real header replaces it.
 */
@Composable
private fun AuraAlbumPreviewHeader(album: com.music.innertube.models.AlbumItem, onOpenArtist: (String) -> Unit) {
    AuraBitChordReleaseHeader(
        title = album.title,
        credit = album.artists?.joinToString { it.name }?.let { AnnotatedString(it) },
        onCredit = album.artists?.singleOrNull()?.id?.let { id -> { ActionLog.tap(ActionId.ALBUM_ARTIST); onOpenArtist(id) } },
        creditWraps = (album.artists?.size ?: 0) > 1,
        meta = album.year?.toString().orEmpty(),
        topPadding = auraReleaseHeaderTop(),
        sleeve = { side -> AuraReleaseSleeveCover(thumbnailUrl = album.thumbnail, side = side, seed = album.thumbnail) },
        // Row 1298: the cover also lands here while the songs are read (with the rich motion only: Ronda 5 never had it).
        sleeveModifier = if (LocalAuraRichMotion.current) Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Album, album.id) else Modifier,
        // Review: without a year the meta line is skipped; its room (the 4 dp and one labelMedium line) is kept, so the
        // buttons do not move when the real header's «Álbum · 2019 · 12 canciones · 48:31» arrives.
        extras = if (album.year == null) {
            {
                Spacer(Modifier.height(4.dp))
                Text(text = " ", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        } else null,
        actions = {
            AuraReleaseCircle(icon = AuraIcons.Shuffle, contentDescription = stringResource(R.string.shuffle_label), onClick = {}, enabled = false)
            AuraReleasePill(
                icon = AuraIcons.Play,
                label = stringResource(R.string.play),
                filled = true,
                onClick = {},
                modifier = Modifier.weight(1f),
                enabled = false,
            )
            AuraReleaseCircle(icon = AuraIcons.Plus, contentDescription = stringResource(R.string.add_to_library), onClick = {}, enabled = false)
        },
        // Row 1147: on a wide pane «Acerca de» sits between the extras and the buttons; its collapsed room is kept empty here so
        // Shuffle · Play · Save and the sleeve beside them do not jump when the real header arrives (row 1070).
        about = { wide -> if (wide) AuraReleaseWideAboutRoom() },
    )
}

/**
 * Row 1147: the room the collapsed «Acerca de» takes beside the sleeve — two lines of the release About text and its
 * «Mostrar más» line, as [AuraDetailDescription] lays them out on a release page — drawn invisibly and silent for TalkBack.
 * The loading header shows only this; the real one draws its About over it, so it is never shorter.
 */
@Composable
private fun AuraReleaseWideAboutRoom() {
    Column(Modifier.alpha(0f).clearAndSetSemantics {}) {
        Text(
            text = " \n ",
            style = androidx.compose.material3.MaterialTheme.typography.bodyLarge
                .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
        Text(
            text = " ",
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

internal fun albumTypeLabelRes(releaseType: String): Int = when (releaseType) {
    iad1tya.echo.music.releaseradar.ReleaseRadarMatching.TYPE_SINGLE -> R.string.novedades_type_single
    iad1tya.echo.music.releaseradar.ReleaseRadarMatching.TYPE_EP -> R.string.novedades_type_ep
    else -> R.string.album_text
}

// ── Piezas compartidas con AuraArtistScreen ───────────────────────────────────────────────────────

/**
 * The floating top bar of a redesigned DETAIL screen: back, the title once the hero is gone, and the
 * screen's actions. In selection mode it becomes the count + "seleccionar todo" + the selection ⋯,
 * which is what the classic `TopAppBar` does on Álbum.
 *
 * The plate behind it only appears once there is content under it, so the hero opens edge to edge.
 *
 * [pinTitleOnScroll]: playlists keep search in the scrolling header (owner preference). Passing
 * false leaves only the floating back control — no sticky black title plate on scroll.
 */
@Composable
internal fun AuraDetailTopBar(
    listState: LazyListState,
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    inSelectMode: Boolean = false,
    selectionCount: Int = 0,
    selectionActions: (@Composable () -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
    // Search / other modes that need a solid plate before the hero has scrolled away.
    forceOpaque: Boolean = false,
    pinTitleOnScroll: Boolean = true,
    /** Row 1030: the page's own haze source for BitChord's top blur (album / playlist pages of the new design only). */
    topFadeHaze: dev.chrisbanes.haze.HazeState? = null,
) {
    // Row 1030: an album / playlist page of the new design wears BitChord's floating bar over its top blur.
    if (LocalAuraBitChordRelease.current) {
        // Owner 2026-12-11: like Inicio — blur none over the cover at rest; full once the header (cover) scrolls away.
        val coverFade = rememberAuraTopChromeScroll(listState)
        AuraReleaseTopChrome(
            title = title,
            onBack = onBack,
            topFadeHaze = topFadeHaze,
            modifier = modifier,
            inSelectMode = inSelectMode,
            selectionCount = selectionCount,
            selectionActions = selectionActions,
            actions = actions,
            // Row 1030 review: while there is no header (a list still loading, or its error), the bar shows the name.
            showTitle = forceOpaque,
            topFadeAlpha = coverFade.topFadeAlpha,
        )
        return
    }
    // A threshold cross, not a per-pixel read: this recomposes twice per scroll, not per frame.
    val scrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 220
        }
    }
    val showChrome = inSelectMode || forceOpaque || (pinTitleOnScroll && scrolled)

    // Glass for the detail title bar (owner directive 2026-08-29 + UNIFICATION 2026-08-31): the
    // same haze recipe the shell's nav bar/mini pill/global TopAppBar use — the ONE glass
    // technique verified translucent on Samsung One UI 8.5. UNIFIED CONTRACT: always sampling
    // while the plate is visible (showChrome), like the chrome — the row-196 crash came from the
    // descendant pattern over a mutating source, and that whole path is gone (source never
    // unmounts now, the lib carries the Samsung shader fix); the SimpMusic production pattern.
    // shellGlass IS the surface (0b1151e lesson): with a source the plate stays transparent.
    // No source (glass off, sub-API-31, previews) keeps the exact opaque Ground
    // plate that shipped before — byte-identical fallback.
    val shellHazeState = LocalShellHazeState.current
    // Row 1065 (review): only the plate's opacity is animated; the page's tone is read while drawing, so it eases with the ground.
    val plateAlpha by animateFloatAsState(
        targetValue = if (showChrome && shellHazeState == null) 0.88f else 0f,
        animationSpec = AuraMotion.color(),
        label = "auraDetailBarPlate",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            // AUDIT P3 (2026-08-31): the detail bar is a DESCENDANT of the haze source — in haze
            // 1.7.2 the descendant filter is a silent no-op (nothing draws) and with the plate
            // transparent the owner saw the title floating over raw content. The opaque plate
            // now paints UNDER the glass: renders when the glass can't. showChrome gates it as
            // before (transparent when the hero is edge-to-edge).
            .drawBehind { drawRect(AuraPalette.PageGroundDrawn.copy(alpha = plateAlpha)) }
            .then(
                if (showChrome && shellHazeState != null) {
                    Modifier.detailShellGlass(shellHazeState)
                } else {
                    Modifier
                },
            )
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        // Row 1024: BitChord's floating controls — the back circle and ONE pill holding the actions, both 44 dp of glass.
        val bitChord = auraBitChordChrome()
        AuraDetailBackButton(onClick = { ActionLog.tap(ActionId.ALBUM_BACK); onBack() }, glass = bitChord)
        Text(
            text = if (inSelectMode) {
                pluralStringResource(R.plurals.n_selected, selectionCount, selectionCount)
            } else {
                title
            },
            style = AuraType.SheetTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                // The title belongs to the hero until the hero is gone; fading it in the draw phase
                // keeps the whole bar out of the scroll's recomposition path.
                // Row 1044 (row 1037's rule): in the new design no title comes in on scroll — only «N seleccionadas» and a
                // list's name while it has no header.
                .graphicsLayer {
                    alpha = if (showChrome && (!bitChord || inSelectMode || forceOpaque)) 1f else 0f
                },
        )
        if (inSelectMode) {
            selectionActions?.invoke()
        } else if (bitChord && actions != null) {
            Box(contentAlignment = Alignment.Center) {
                // The pill DRAWS 44 dp tall; the buttons over it keep their 48 dp touch target.
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(vertical = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2)
                        .auraTopControlGlass(AuraShapes.Pill),
                )
                Row(verticalAlignment = Alignment.CenterVertically) { actions() }
            }
        } else {
            actions?.invoke()
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.auraAlbumRelatedShelf(
    key: String,
    titleRes: Int,
    items: List<YTItem>,
    navController: NavController,
    playerConnection: iad1tya.echo.music.playback.PlayerConnection,
    haptic: androidx.compose.ui.hapticfeedback.HapticFeedback,
    menuState: iad1tya.echo.music.ui.component.MenuState,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
    isTvOrCar: Boolean,
    mediaMetadata: iad1tya.echo.music.models.MediaMetadata?,
    isPlaying: Boolean,
    titleArg: String? = null,
    onSeeAll: (() -> Unit)? = null,
    squareArtists: Boolean = false,
) {
    item(key = "aura_album_${key}_label", contentType = "aura_album__label") {
        val heading = if (titleArg != null) stringResource(titleRes, titleArg) else stringResource(titleRes)
        if (LocalAuraBitChordRelease.current) {
            // Row 1030: BitChord's shelf heading, 22 dp under what precedes it.
            AuraBitChordSectionHeading(title = heading, onShowAll = onSeeAll, modifier = Modifier.animateItem().padding(top = 22.dp))
        } else {
            AuraSectionHeader(
                title = heading,
                onClick = onSeeAll,
                modifier = Modifier.animateItem(),
            )
        }
    }
    item(key = "aura_album_${key}_row", contentType = "aura_album__row") {
        AuraDetailShelf(modifier = Modifier.animateItem()) {
            itemsIndexed(
                items = items,
                key = { position, _ -> "aura_album_${key}_$position" },
            ) { _, item ->
                AuraTypedYtCoverCard(
                    item = item,
                    cardScale = if (LocalAuraBitChordRelease.current) auraReleaseShelfCardScale(item) else 1f,
                    isActive = mediaMetadata?.album?.id == item.id || mediaMetadata?.id == item.id,
                    isPlaying = isPlaying,
                    squareArtists = squareArtists,
                    onClick = {
                        ActionLog.tap(ActionId.ALBUM_RELATED)
                        when (item) {
                            is AlbumItem -> navController.navigateOnce("album/${item.id}")
                            is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                            is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
                            // AUDIT FIX (2026-09-04): was `Unit` — a SONG card in the related
                            // shelves ("Más para escuchar" / "Aparece en") did nothing on tap
                            // (only long-press worked). Play it immediately, the same pattern
                            // the Home recommendation cards already use.
                            is SongItem -> playerConnection.playQueue(
                                YouTubeQueue(
                                    item.endpoint ?: WatchEndpoint(videoId = item.id),
                                    item.toMediaMetadata(),
                                ),
                            )
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.ALBUM_RELATED_MENU)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            when (item) {
                                is AlbumItem -> YouTubeAlbumMenu(
                                    albumItem = item,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                                is ArtistItem -> YouTubeArtistMenu(
                                    artist = item,
                                    onDismiss = menuState::dismiss,
                                )
                                is PlaylistItem -> YouTubePlaylistMenu(
                                    playlist = item,
                                    coroutineScope = coroutineScope,
                                    onDismiss = menuState::dismiss,
                                )
                                is SongItem -> YouTubeSongMenu(
                                    song = item,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .animateItem()
                        .tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                )
            }
        }
    }
}

/**
 * «Ver todo» of «Más de <artista>» (owner 2026-12-03): the artist page's own «Ver todos» of their discography shelf
 * ([auraArtistOpenSectionAll]: YouTube Music's list, or the discography reconciled with iTunes); the artist page when that page
 * has no album shelf. Shared by the Aura album page and the TV one.
 */
internal fun openArtistDiscography(navController: NavController, link: iad1tya.echo.music.viewmodels.AlbumViewModel.MoreFromArtistLink) {
    val section = link.section
    if (section == null) {
        navController.navigateOnce("artist/${link.artistId}")
        return
    }
    auraArtistOpenSectionAll(
        navController = navController,
        artistId = link.artistId,
        section = section,
        sectionIndex = link.sectionIndex,
        sectionItems = section.items,
        artistExtras = null,
        liveAlbumsTitle = "",
        onYtItemClick = { item -> if (item is AlbumItem) navController.navigateOnce("album/${item.id}") },
        // The index is the album page's copy of the artist's sections, not the artist page's reordered one: its own key.
        bufferKey = "album_${link.sectionIndex}",
    )
}

/** The redesign's horizontal shelf: gutter-aligned, 11 dp gaps, D-pad focus restored. */
@Composable
internal fun AuraDetailShelf(
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    // Row 1030: BitChord's shelf on a release page — 16 dp in, 14 dp apart, right under its heading.
    val release = LocalAuraBitChordRelease.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = if (release) AuraReleaseRowGutter else AuraSpacing.Gutter),
        horizontalArrangement = Arrangement.spacedBy(if (release) 14.dp else AuraSpacing.ShelfItemGap),
        modifier = modifier
            .padding(top = if (release) 0.dp else AuraSpacing.SectionGap)
            .tvFocusRestorer(),
        content = content,
    )
}

/**
 * YouTube Music / Apple Music hybrid: **two rows** that scroll sideways so many albums / EPs /
 * videos never bury the page in a tall basic grid. [rowHeight] is one card stack (cover + title).
 */
@Composable
internal fun AuraDoubleRowShelf(
    rowHeight: Dp,
    modifier: Modifier = Modifier,
    /**
     * How many items [content] emits, when the caller knows it. Under
     * [AURA_SHELF_MIN_ITEMS_FOR_TWO_ROWS] the shelf drops to ONE row instead of reserving a second one
     * that cannot be filled. `null` keeps two rows — for callers that cannot count what they emit.
     */
    itemCount: Int? = null,
    /**
     * The width of one card, when the caller knows it. With [itemCount] it lets a WIDE pane (a tablet) choose one row over two
     * when two would leave the right half of the screen empty — see [auraShelfRows].
     */
    cardWidth: Dp? = null,
    content: LazyGridScope.() -> Unit,
) {
    val gap = AuraSpacing.ShelfItemGap
    val gridState = rememberLazyGridState()
    val fling = rememberSnapFlingBehavior(lazyGridState = gridState)
    // Row 1678 (fresh review): on Inicio, the cards at least half inside the grid count as shown (no-op elsewhere).
    val seen = rememberAuraHomeSeen(gridState, { gridState.isScrollInProgress }) { gridState.auraSeenKeys() }
    BoxWithConstraints(modifier = modifier) {
        val rows = auraShelfRows(itemCount, maxWidth, cardWidth, gap, AuraSpacing.Gutter)
        LazyHorizontalGrid(
            rows = GridCells.Fixed(rows),
            state = gridState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(AuraSpacing.ShelfItemGap),
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .padding(top = AuraSpacing.SectionGap)
                .height(rowHeight * rows + if (rows > 1) gap else 0.dp)
                .then(seen)
                .passVerticalToParent(gridState)
                .tvFocusRestorer(),
            content = content,
        )
    }
}

/**
 * Row 522 (owner 2026-10-29, Galaxy Tab S12 Ultra: «sobra del lado derecho… reordenar el contenido para dispositivos de gran
 * tamaño»): a two-row shelf fills COLUMN by column, so ten albums made five columns and the right 40 % of a 1 300 dp pane stayed
 * empty. On a pane that fits more than [AURA_SHELF_WIDE_COLUMNS] cards, two rows are kept only while they still fill at least
 * [AURA_SHELF_FILL] of the width; otherwise the shelf is ONE row, which scrolls sideways if it needs to. A phone or a fold (up
 * to [AURA_SHELF_WIDE_COLUMNS] cards across) is exactly what it was. Pure, for test.
 */
internal fun auraShelfRows(itemCount: Int?, availableWidth: Dp, cardWidth: Dp?, gap: Dp, gutter: Dp): Int {
    if (itemCount != null && itemCount < AURA_SHELF_MIN_ITEMS_FOR_TWO_ROWS) return 1
    if (itemCount == null || cardWidth == null || cardWidth <= 0.dp) return 2
    val fit = (availableWidth - gutter * 2 + gap) / (cardWidth + gap)
    if (fit <= AURA_SHELF_WIDE_COLUMNS) return 2
    val columnsWithTwoRows = (itemCount + 1) / 2
    return if (columnsWithTwoRows >= fit * AURA_SHELF_FILL) 2 else 1
}

internal const val AURA_SHELF_WIDE_COLUMNS = 3.5f
internal const val AURA_SHELF_FILL = 0.8f

/**
 * How many items a two-row shelf needs before the second row earns its height.
 *
 * A [AuraDoubleRowShelf] fills COLUMN BY COLUMN, so a short section does not spread out — it leaves
 * the bottom half of the shelf empty. That is the owner's report about the pinned-to-Home shelf
 * ("abajo de lo que fijo queda un súper espacio inutilizado"): one pinned playlist drew one card and
 * an equally tall hole under it, because the shelf reserved `rowHeight × 2 + gap` regardless.
 *
 * Four is the number the typed Home shelves already used inline (`group.size >= 4`, AuraHomeScreen):
 * four items are exactly two full columns, so at four and above nothing visible is empty, and under
 * four a single row shows the same cards with no hole beneath them.
 */
internal const val AURA_SHELF_MIN_ITEMS_FOR_TWO_ROWS = 4

/** Stack height for [AuraTypedYtCoverCard] / [AuraCoverCard] (cover + fixed 2-line title + subtitle). */
internal fun auraShelfCardStackHeight(cardWidth: Dp, ratio: Float = 1f): Dp =
    // 10 spacer + ~36 title (2×18sp) + ~18 subtitle + 8 column vertical padding + slack for glyph
    // metrics / font scale — must stay ≥ AuraCoverCard's fixed text blocks or the year clips.
    cardWidth / ratio + 80.dp

/** Reproducir / Pausar. [accent] draws the gradient — the one full-colour element on a screen. */
@Composable
internal fun AuraDetailActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    accent: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(AuraShapes.Pill)
            .then(
                if (accent && auraBitChordChrome()) {
                    // Row 1044: the main button as accent glass in the new design.
                    Modifier.auraAccentGlassButton(AuraShapes.Pill)
                } else if (accent) {
                    Modifier.background(AuraPalette.PlayButtonGradient)
                } else if (auraBitChordChrome()) {
                    // Row 1024: BitChord's light veil + glass rim in the new design.
                    Modifier.auraRimButton(AuraShapes.Pill)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                },
            )
            .auraClickableInternal(onClick = onClick, contentDescription = label),
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 19.dp,
            tint = if (accent) AuraPalette.OnAccent else AuraPalette.OnGround,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = AuraType.Chip,
            color = if (accent) AuraPalette.OnAccent else AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** A 48 dp `SurfaceFill` circle with a hairline — Guardar and Aleatorio on the album header. */
@Composable
internal fun AuraDetailCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = AuraPalette.OnGround,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .then(
                // Row 1024: BitChord's light veil + glass rim in the new design.
                if (auraBitChordChrome()) {
                    Modifier.auraRimButton(CircleShape)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, CircleShape)
                },
            )
            .auraClickableInternal(onClick = onClick, contentDescription = contentDescription)
            .auraButtonName(contentDescription),
        contentAlignment = Alignment.Center,
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 20.dp,
            tint = tint,
        )
    }
}

/**
 * The "Acerca de" text with its Mostrar más / Mostrar menos toggle and YouTube's inline links.
 *
 * `ui/component/ExpandableText` is deliberately not reused: it paints itself with
 * `MaterialTheme.colorScheme.onSurfaceVariant`, and these screens draw the redesign's near-black
 * ground WITHOUT installing a matching Material theme — so for a user running the beta in the light
 * theme that classic text would be dark ink on a dark ground. Same `R.string.show_more` /
 * `R.string.show_less` labels, same collapse behaviour, same links.
 */
@Composable
internal fun AuraDetailDescription(
    text: String,
    modifier: Modifier = Modifier,
    runs: List<LinkSegment>? = null,
    collapsedMaxLines: Int = 3,
    /** Row 1029: the artist page of the new design passes BitChord's About text (16 sp, medium). */
    textStyle: androidx.compose.ui.text.TextStyle = AuraType.RowSubtitle,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var hasOverflow by rememberSaveable { mutableStateOf(false) }
    // Row 1030: BitChord's «About» text on a release page — bodyLarge Medium, two lines, the toggle in labelLarge.
    val release = LocalAuraBitChordRelease.current
    val collapsedLines = if (release) 2 else collapsedMaxLines
    val uriHandler = LocalUriHandler.current
    val accent = AuraPalette.Teal

    val annotated: AnnotatedString = remember(text, runs, accent) {
        if (runs.isNullOrEmpty()) {
            AnnotatedString(text)
        } else {
            buildAnnotatedString {
                runs.forEach { segment ->
                    val url = segment.url
                    if (url != null) {
                        withLink(LinkAnnotation.Clickable(url) { uriHandler.openUri(url) }) {
                            withStyle(SpanStyle(color = accent)) { append(segment.text) }
                        }
                    } else {
                        append(segment.text)
                    }
                }
            }
        }
    }

    Column(modifier) {
        Text(
            text = annotated,
            // Row 1030 review: the toggle's 48 dp touch area hangs over the last line; the description's links are hit first.
            modifier = if (release) Modifier.zIndex(1f) else Modifier,
            style = if (release) {
                androidx.compose.material3.MaterialTheme.typography.bodyLarge
                    .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            } else textStyle,
            color = AuraPalette.OnGroundMuted,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = AuraDefaultOverflow,
            onTextLayout = { result -> if (!expanded) hasOverflow = result.hasVisualOverflow },
        )
        if (hasOverflow || expanded) {
            Text(
                text = stringResource(if (expanded) R.string.show_less else R.string.show_more),
                style = if (release) androidx.compose.material3.MaterialTheme.typography.labelLarge else AuraType.Chip,
                color = AuraPalette.Teal,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .padding(top = if (release) 0.dp else 4.dp)
                    // Row 1030 review: BitChord's small toggle keeps its look with a 48 dp touch area.
                    .then(if (release) Modifier.auraReleaseTouchHeight() else Modifier)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.ALBUM_DESCRIPTION); expanded = !expanded },
                        contentDescription = null,
                    )
                    .then(if (release) Modifier.wrapContentHeight() else Modifier)
                    .padding(vertical = if (release) 4.dp else 8.dp, horizontal = if (release) 0.dp else 4.dp),
            )
        }
    }
}

/** Terminal failure with a retry — the classic "no se pudo cargar" block, in the new language. */
@Composable
internal fun AuraDetailErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 32.dp),
    ) {
        Text(
            text = message,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGroundMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 3,
            overflow = AuraDefaultOverflow,
        )
        Spacer(Modifier.height(14.dp))
        AuraDetailActionButton(
            icon = AuraIcons.Repeat,
            label = stringResource(R.string.retry),
            accent = false,
            onClick = { ActionLog.tap(ActionId.ALBUM_RETRY); onRetry() },
            modifier = Modifier.width(180.dp),
        )
    }
}

/**
 * The skeleton row of a detail screen. Drawn inside the app's own [ShimmerHost] — only the shapes are
 * Aura's, because the classic `ListItemPlaceHolder` paints Material surfaces that would stamp pale
 * rectangles across the near-black ground.
 */
@Composable
internal fun AuraDetailSkeletonRow(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AuraSpacing.RowInner),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
    ) {
        Spacer(
            Modifier
                .size(50.dp)
                .clip(AuraShapes.Artwork)
                .background(AuraPalette.SurfaceFill),
        )
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Spacer(
                Modifier
                    .width(170.dp)
                    .height(13.dp)
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.SurfaceFill),
            )
            Spacer(
                Modifier
                    .width(110.dp)
                    .height(11.dp)
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.SurfaceFill),
            )
        }
    }
}

/**
 * Row 1039 (review 4): opens [better] (the better edition of the album page of [albumId]) in that page's place as soon as the page is
 * the one on top — tried again whenever the top entry changes (a page pushed over it while it was loading, a predictive back gesture
 * given up). True while the page waits for that swap (it shows its loading state); false when the swap is not possible now — the
 * page then shows the album it has, never an endless skeleton. Review 5: swapped only once that entry is RESUMED — a predictive back
 * gesture holds it at STARTED, so the page never turns into another album mid-gesture. Review 6: the loading state only while the
 * swap can happen now (on top and RESUMED) or has happened; while the entry waits at STARTED (split screen, a share sheet, a
 * permission prompt) the page shows its album. Review 7: only once that entry has been RESUMED — an entering one stays at STARTED for
 * its enter animation and keeps the loading state, so a bundle whose better edition is known never flashes before the swap.
 */
@Composable
internal fun rememberAlbumSwap(navController: NavController, albumId: String, better: com.music.innertube.models.AlbumItem?): Boolean {
    val top by navController.currentBackStackEntryAsState()
    val entry = top
    val onTop = isAlbumPage(entry?.destination?.route, entry?.arguments?.getString("albumId"), albumId)
    val resumed = if (entry == null) {
        false
    } else {
        entry.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    }
    var swapped by remember(better) { mutableStateOf(false) }
    var wasResumed by remember { mutableStateOf(false) }
    LaunchedEffect(onTop && resumed) { if (onTop && resumed) wasResumed = true }
    LaunchedEffect(better, onTop && resumed) {
        if (better != null && onTop && resumed && !swapped) swapped = navController.replaceAlbum(albumId, better.browseId)
    }
    return better != null && (swapped || (onTop && (resumed || !wasResumed)))
}

/**
 * Row 1039 (review 8): the «Reproduciendo desde» page a queue started on this album page carries — [AlbumEditions.asIsSourceRoute]
 * when the page (its own back-stack entry, phone and TV) was opened as itself, so the player, the queue and the source line open
 * the album that is playing, also after a restart; null otherwise.
 */
@Composable
internal fun rememberAlbumQueueSourceRoute(albumId: String): String? {
    val args = (androidx.lifecycle.compose.LocalLifecycleOwner.current as? androidx.navigation.NavBackStackEntry)?.arguments
    return if (args?.getString("asIs") == "true" && args.getString("albumId") == albumId) {
        iad1tya.echo.music.viewmodels.AlbumEditions.asIsSourceRoute(albumId)
    } else {
        null
    }
}

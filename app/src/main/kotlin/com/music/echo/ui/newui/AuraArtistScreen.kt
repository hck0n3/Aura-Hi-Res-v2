package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.ui.component.DefaultDialog
import androidx.compose.material3.TextButton
import android.widget.Toast
import iad1tya.echo.music.applicationScope
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberLeanMode
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.ArtistSection
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.Run
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.artistvideo.ArtistVideo
import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.ShowArtistBackgroundVideoKey
import iad1tya.echo.music.constants.ShowArtistDescriptionKey
import iad1tya.echo.music.constants.ShowArtistSubscriberCountKey
import iad1tya.echo.music.constants.ShowArtistVideoKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.cloud.BestSourcePolicy
import iad1tya.echo.music.cloud.CloudArtistLibrary
import iad1tya.echo.music.cloud.CloudAudioFiles
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.component.LinkSegment
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.MenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.ui.screens.artist.ArtistPopularOrder
import iad1tya.echo.music.ui.screens.artist.ArtistThisIs
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberPerfGatedBoolean
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.ArtistViewModel
import iad1tya.echo.music.viewmodels.ArtistReleaseBuilds
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * # Artista — "Interfaz nueva"
 *
 * The `artist/{artistId}` route. The redesigned player's ARTIST line lands here, so together with
 * `AuraAlbumScreen` this is the pair the owner reaches first after the player itself.
 *
 * ## Same data, same actions
 * One [ArtistViewModel], the classic one, behind the same `NavBackStackEntry`. That matters more here
 * than anywhere else: the ViewModel resolves a locally-created artist row ("LA########") to its real
 * YouTube channel by name, caches the page in memory and on disk, and appends the "Aparece en" and
 * "Videos oficiales" sections asynchronously. None of that is re-implemented — this screen only draws
 * `artistPage`, `libraryArtist`, `allLibrarySongs`, `libraryAlbums`, `artistVideoUrl`
 * and `hasFailed`.
 *
 * The local/online decision is the classic `showLocal` rule verbatim: a REAL local artist, or a
 * generated-id row whose channel could not be resolved, opens on the library view; everything else
 * opens on the YouTube page.
 *
 * ## Everything the classic screen offers
 *  · Suscribirse / Suscrito — the same `database.transaction` (update or insert + `toggleLike`), which
 *    is what keeps the YouTube subscription sync working.
 *  · Radio and Aleatorio from the page's own endpoints; when the screen is LOCAL, Aleatorio becomes
 *    the "AR:" Aleatorio-mejorado shuffle over the artist's FULL local catalogue (`allLibrarySongs`,
 *    never a 4-row page of the catalogue), with the same unplayed-first opener and `startShuffled = true`.
 *  · Escuchar juntos: a guest hides Radio and Aleatorio, exactly as today.
 *  · Suscriptores / oyentes mensuales / descripción — each behind its own existing setting.
 *  · El vídeo de fondo del artista y el vídeo pequeño, behind `ShowArtistBackgroundVideoKey` /
 *    `ShowArtistVideoKey` plus Modo alto rendimiento, the thermal gate and the foreground gate.
 *  · Every section header keeps its "ver todos" — YouTube's `moreEndpoint` when there is one, and
 *    otherwise the already-loaded items through `ArtistSectionBuffer`.
 *  · Every ⋯ and long-press opens the classic `SongMenu` / `AlbumMenu` / `YouTube*Menu` sheets.
 *  · Copiar enlace, the error + Reintentar state and the loading skeleton.
 *
 * ## Keys
 * Section rows are keyed by POSITION (`section index` + `row index`), never by item id: the same song
 * or album legitimately appears in two sections of one artist page ("Canciones populares" and
 * "Aparece en"), and an id-keyed row would then be a duplicate key in a single `LazyColumn` — the
 * crash class that shipped in 0.6.148-beta1.
 *
 * @param scrollBehavior accepted for parity with the classic screen's signature; the redesign draws no
 *   Material `TopAppBar`, so nothing consumes it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AuraArtistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val isTvOrCar = rememberIsTvOrCar()
    // Owner 2026-12-09: in the new design the artist's shelves take the new Inicio's sizes and distribution (one row of
    // 150 / 248 dp cards, songs in pages of four). Null = the previous design, unchanged.
    val newHomeScale = rememberAuraNewHomeScale()
    // Row 1025 (owner 2026-12-09): «cuando me meta a un artista el diseño de cómo muestra el contenido sea tal cual este (diseño y
    // distribución) menos los diseños de las portadas»: the new design lays the page out as BitChord's artist page under Aura's own
    // header and cover — Shuffle · Play · Subscribe, the latest release as a card, the songs four to a column, the shelves, and
    // «Acerca de» with the counts last. Same switch and TV / car rule as [newHomeScale].
    // Row 1044 (owner 2026-12-09, «estos estilos me gustan más… adapta esos diseños al nuevo estilo con el cristal líquido»):
    // the new design draws the page as before rows 1025 / 1029 — name, counts, «Acerca de», Suscrito · Radio · Aleatorio —
    // with BitChord's glass on its buttons and chips, and keeps the new Inicio's shelf sizes ([newHomeScale], row 1021).
    val bitChord = false

    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.isInRoom == true && !listenTogetherManager.isHost

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val artistPage = viewModel.artistPage
    val libraryArtist by viewModel.libraryArtist.collectAsState()
    val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
    // Row 894: a song the artist has on the phone AND in the cloud plays its best copy (BestSourcePolicy); every copy stays listed.
    val bestTwinOf = remember(allLibrarySongs) { BestSourcePolicy.bestTwins(allLibrarySongs.map(::bestSourceCandidate)) }
    // Owner 2026-12-06 (row 965): the online page's «Tu biblioteca» = the artist's liked songs only.
    val artistPageLibrarySongs by viewModel.artistPageLibrarySongs.collectAsState()
    val artistPageLibraryName by viewModel.artistPageLibraryName.collectAsState()
    val libraryAlbums by viewModel.libraryAlbums.collectAsState()
    val cloudAlbums by viewModel.cloudAlbums.collectAsState()
    val fullArtistId by viewModel.fullArtistId.collectAsState()
    val ownAboutPage by viewModel.ownAboutPage.collectAsState()
    val artistVideoUrl by viewModel.artistVideoUrl.collectAsState()
    val artistVideoSong by viewModel.artistVideoSong.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val latestReleaseDates by viewModel.latestReleaseDates.collectAsState()
    val expandedPopularSongs by viewModel.expandedPopularSongs.collectAsState()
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
    val editionQuality by viewModel.editionQuality.collectAsState()
    // Owner-approved «Populares en orden real»: the popular songs (YouTube Music's full list) in Spotify's / Apple's order.
    val popularRanking by viewModel.popularRanking.collectAsState()
    val orderedPopularSongs = remember(expandedPopularSongs, popularRanking) {
        ArtistPopularOrder.reorder(expandedPopularSongs, popularRanking)
    }

    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
    val showArtistDescription by rememberPreference(ShowArtistDescriptionKey, defaultValue = true)
    val showArtistSubscriberCount by rememberPreference(ShowArtistSubscriberCountKey, defaultValue = true)
    val showMonthlyListeners by rememberPreference(ShowMonthlyListenersKey, defaultValue = true)

    // The three gates the classic screen ANDs together, kept term for term: the user's setting (through
    // Modo alto rendimiento), the OS thermal report, and app foreground — the ArtistVideo ExoPlayer does
    // not self-pause off-screen, so leaving composition is what releases it.
    val deviceThrottle = rememberDeviceThrottle()
    val appInForeground = rememberIsAppInForeground()
    val powerSave = iad1tya.echo.music.utils.rememberPowerSaveMode()
    val showArtistVideo = rememberPerfGatedBoolean(ShowArtistVideoKey, defaultValue = true).value &&
        !deviceThrottle && appInForeground && !powerSave
    val showArtistBackgroundVideo =
        rememberPerfGatedBoolean(ShowArtistBackgroundVideoKey, defaultValue = true).value &&
            !deviceThrottle && appInForeground && !powerSave

    var showLocal by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(libraryArtist, artistPage, hasFailed) {
        val artist = libraryArtist?.artist
        val isYtId = viewModel.artistId.startsWith("UC") || (artist?.isYouTubeArtist == true)
        if (isYtId) {
            // Online artist: only fall back to local if online fetch failed and we have local songs
            showLocal = artistPage == null && hasFailed && allLibrarySongs.isNotEmpty()
        } else {
            // Pure local artist or non-YouTube ID: show local unless online page was resolved
            showLocal = artist != null && (artist.isLocal || (artistPage == null && hasFailed))
        }
    }
    // Row 2383: a bio only, never Aura's sentence, which names streaming songs (row 2332).
    val ownBio = iad1tya.echo.music.ui.tv.rememberTvArtistWebBio(
        fullArtistId, ownAboutPage, enabled = showArtistDescription, languageTag = remember { iad1tya.echo.music.utils.resolveAppLanguageTag(context) },
    )
    val ownAbout = ownAboutPage?.takeIf { showLocal && showArtistDescription }?.let { artistAbout(it, ownBio) }

    val listState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own (the hero's parallax follows it there).
    val headerListState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    // Fila 360: this screen wears ITS cover's colours (not the song playing) while it is shown.
    val screenCover = (artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl)
    AuraCoverFocusEffect(screenCover)
    val bloom = rememberAuraBloomForCover(screenCover, mediaMetadata?.id)

    val insets = LocalPlayerAwareWindowInsets.current
    val bottomClearance = insets
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

    val artistName = artistPage?.artist?.title ?: libraryArtist?.artist?.name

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
    val filteredLibrarySongsYt = remember(artistPageLibrarySongs, hideExplicit) {
        if (hideExplicit) artistPageLibrarySongs.filter { !it.song.explicit } else artistPageLibrarySongs
    }
    // YouTube artist view: "Tu biblioteca" is drawn only when the artist has liked songs.
    val showedLocalLibraryPreview = !showLocal && filteredLibrarySongsYt.isNotEmpty()
    // Exact release dates for «Último lanzamiento» (one iTunes lookup per artist per session, only from
    // this screen — the classic screen has no such card and never pays for it).
    LaunchedEffect(artistName) {
        artistName?.let { viewModel.loadLatestReleaseDates(it) }
    }
    // Row 1039: a namesake's albums YouTube Music filed under this channel are not shown (the same answer as «Ver todos»).
    val namesakeAnswers by viewModel.namesakeAnswers.collectAsState()
    val namesakeHolding by viewModel.namesakeHolding.collectAsState()
    val betterEditions by viewModel.betterEditions.collectAsState()
    val allOnlineArtistSections = remember(
        artistPage?.sections,
        fromYourLibraryTitle,
        yourLibraryTitle,
        latestReleaseTitle,
        latestReleaseDates,
        artistExtras,
        spotifyLatest,
        liveAlbumsTitle,
        appearsOnTitle,
        fansAlsoLikeTitle,
        thisIsTile,
        playlistsTitle,
        includedInTiles,
        albumsTitle,
        singlesTitle,
        compilationsTitle,
        popularRanking,
        spotifySimilar,
        appleMusicVideos,
        musicVideosTitle,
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
    LaunchedEffect(allOnlineArtistSections) { viewModel.checkNamesakes(allOnlineArtistSections, artistPage?.artist?.title) }
    val onlineArtistSections = remember(allOnlineArtistSections, namesakeAnswers, namesakeHolding, betterEditions) {
        iad1tya.echo.music.viewmodels.AlbumEditions.withBetterSections(
            iad1tya.echo.music.viewmodels.ArtistHomonyms.withoutHidden(
                allOnlineArtistSections, namesakeAnswers[viewModel.artistId], namesakeHolding, artistPage?.artist?.title,
            ),
            betterEditions,
        )
    }
    // Owner 2026-12-22 («sin repetir nada»): an album the streaming shelves already show is not listed again as the cloud's.
    val cloudAlbumsToShow = remember(cloudAlbums, onlineArtistSections) {
        CloudArtistLibrary.albumsNotShown(
            cloudAlbums,
            onlineArtistSections.flatMap { it.items }.filterIsInstance<com.music.innertube.models.AlbumItem>().map { it.title },
        ) { it.album.title }
    }
    val onlineSectionKeys = remember(onlineArtistSections) { artistSectionKeys(onlineArtistSections.map { it.title }) }
    // Row 1039: of two albums with the same title and year, the shelf shows the better edition (probed once, only those).
    LaunchedEffect(onlineArtistSections) { viewModel.probeEditions(onlineArtistSections) }
    val editionRank: (com.music.innertube.models.AlbumItem) -> Int =
        remember(editionQuality) { { album -> iad1tya.echo.music.viewmodels.editionRank(editionQuality[album.browseId]) } }
    val onlineShelfItems = remember(onlineArtistSections, editionRank) {
        iad1tya.echo.music.ui.screens.artist.ArtistDiscography.shelves(onlineArtistSections.map { it.items }, editionRank)
    }

    // The Apple-Music background clip. HOISTED out of the hero on purpose: the header needs the same
    // answer, because the classic screen hides the SMALL artist video whenever the big background video
    // is the one on screen, and that condition cannot be evaluated from inside the hero. One lookup, on
    // IO, re-issued only when the artist or the setting changes — the same call the classic header makes.
    var backgroundVideoUrl by remember(artistName) { mutableStateOf<String?>(null) }
    LaunchedEffect(artistName, showArtistBackgroundVideo) {
        if (artistName != null && showArtistBackgroundVideo) {
            withContext(Dispatchers.IO) {
                backgroundVideoUrl = AppleMusicArtistBackgroundProvider.getByArtistName(artistName)
            }
        }
    }

    // One menu opener for every YouTube item type, so a section, a shelf and a row can never disagree
    // about which sheet an item gets.
    val openYtMenu: (YTItem) -> Unit = { item ->
        // A list tile («This Is», Apple's or Spotify's lists, an Apple release) is no YouTube Music playlist: none of that menu applies.
        if (!ArtistLists.isListTile(item)) menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(
                    song = item,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )

                is AlbumItem -> YouTubeAlbumMenu(
                    albumItem = item,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )

                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)

                is PlaylistItem -> YouTubePlaylistMenu(
                    playlist = item,
                    coroutineScope = coroutineScope,
                    onDismiss = menuState::dismiss,
                )
            }
        }
    }

    val onYtItemClick: (YTItem) -> Unit = click@{ item ->
        // Owner 2026-12-03, round 2: a list tile opens its list, without playing anything.
        if (auraArtistOpenThisIs(navController, viewModel.artistId, item)) return@click
        when (item) {
            is SongItem -> playerConnection.playQueue(
                YouTubeQueue(WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
            )

            is AlbumItem -> navController.navigateOnce("album/${item.id}")
            is ArtistItem -> navController.navigateOnce("artist/${item.id}")
            is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
        }
    }

    // Row 1025: BitChord closes the artist page with «Acerca de» and, under it, the counts (each behind its own setting, as
    // in the header of the previous design), 28 dp under the last shelf. Nothing to show = nothing drawn.
    // Row 1118 («B · Editorial», phone): the same «Acerca de» closes the editorial page, with its big heading and the bio in larger
    // type; the counts are not repeated there (they are the figures under the name).
    val bitChordAbout: @Composable (Boolean) -> Unit = { editorial ->
        val about = ownAbout ?: artistPage?.takeIf { !showLocal && showArtistDescription }
            ?.let { artistAbout(it, fallbackBio) ?: artistGeneratedAbout(it, fallbackBioSettled) }
        val subscribers = artistPage?.subscriberCountText?.takeIf { !editorial && showArtistSubscriberCount && it.isNotBlank() }
        val monthly = if (showMonthlyListeners && !editorial) iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(artistPage) else null
        val spotifyMonthly = if (showMonthlyListeners && !editorial) spotifyInfo?.monthlyListeners else null
        // Review fix (row 1043): while the bio's sources are still asked (12 s at most, [ArtistViewModel.fallbackBioSettled]),
        // «Acerca de» shows loading lines, never its title over the counts alone.
        val aboutLoading = about == null && artistPage != null && !showLocal && showArtistDescription && !fallbackBioSettled
        if (about != null || aboutLoading || subscribers != null || monthly != null || spotifyMonthly != null) {
            val aboutGutter = if (editorial) AuraSpacing.Gutter else AURA_BITCHORD_GUTTER
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (editorial) 0.dp else AURA_BITCHORD_ABOUT_TOP, start = aboutGutter, end = aboutGutter),
            ) {
                if (editorial) {
                    AuraArtistEditorialHeading(
                        title = stringResource(R.string.about_artist),
                        onShowAll = null,
                        gutter = 0.dp,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                } else Text(
                    text = stringResource(R.string.about_artist),
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                )
                if (aboutLoading) {
                    ShimmerHost(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        for (fraction in listOf(1f, 0.6f)) {
                            Spacer(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .height(13.dp)
                                    .clip(AuraShapes.Pill)
                                    .background(AuraPalette.SurfaceFill),
                            )
                        }
                    }
                }
                if (about != null) {
                    val webBio = about.webBio
                    // Owner 2026-12-03: offered in the app's language («Traducido del inglés · Ver original»).
                    val translation = rememberAboutTranslation(about.translatableText, webBio?.language)
                    AuraDetailDescription(
                        text = if (translation.showsTranslation) translation.text.orEmpty() else about.text,
                        runs = about.runs?.takeUnless { translation.showsTranslation }?.map {
                            LinkSegment(
                                text = it.text,
                                url = it.navigationEndpoint?.urlEndpoint?.url,
                            )
                        },
                        collapsedMaxLines = 2,
                        // Row 1029: BitChord's About text (bodyLarge, medium). Row 1118: larger in the editorial page (16 sp).
                        textStyle = if (editorial) {
                            AuraType.MenuLabel.copy(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            AuraType.MenuLabel.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                        },
                    )
                    // Attribution of the web bio: Wikipedia's text is CC BY-SA.
                    if (webBio != null) {
                        Text(
                            text = stringResource(artistBioSourceRes(webBio.source)),
                            style = AuraType.NavLabel,
                            color = AuraPalette.OnGroundMuted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    AboutTranslationLine(translation)
                }
                if (subscribers != null || monthly != null || spotifyMonthly != null) {
                    Spacer(Modifier.height(if (about != null || aboutLoading) 12.dp else 4.dp))
                    // Row 1029: BitChord's stat chips, stacked, 12 dp above the page's end.
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        subscribers?.let {
                            AuraBitChordStatChip(icon = AuraBitChordSubscribersIcon, text = "$it ${stringResource(R.string.subscribers)}")
                        }
                        monthly?.let {
                            AuraBitChordStatChip(icon = AuraBitChordListenersIcon, text = stringResource(R.string.artist_monthly_listeners, it))
                        }
                        spotifyMonthly?.let { count ->
                            AuraBitChordStatChip(
                                icon = AuraBitChordListenersIcon,
                                text = stringResource(
                                    R.string.artist_spotify_monthly_listeners,
                                    SpotifyArtistInfo.formatListeners(count, LocalConfiguration.current.locales[0]),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.45f),
    ) {
        // Fila 497 (dueño 2026-10-21, Galaxy Tab desplegada: «la portada del artista no se ve bien; quiero el estilo de las
        // playlist y los álbumes»): in a wide pane the portrait was cropped into a 320 dp banner. Wide now takes the SAME top
        // as an album / playlist ([AuraWideTop]: the square cover on the left, name and actions on its right); a narrow pane
        // (a folded foldable, a phone, a split screen) keeps the full-bleed hero exactly as it was.
        val wideTop = maxWidth >= AURA_WIDE_HERO_MIN_WIDTH
        val isKnownArtist = libraryArtist != null || artistPage != null
        // Row 876 (plan, phase 1 item 4): a pane wide enough for two columns keeps the phone header (hero, name, stats,
        // «Acerca de», buttons) in a left column that stays in view, and the songs and shelves scroll on their own in the
        // right one. Only once there is an artist to show: the skeleton and the error keep the single column (they are
        // emitted by the header part, which then is the whole page).
        val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf { isKnownArtist || showLocal }
        val heroListState = if (headerWidth != null) headerListState else listState
        // Row 1029: BitChord's photo is never taller than 60 % of the screen; its foot and the top blur settle into the page's colour,
        // which each of them reads itself (review 4: read here, its ease on a cover change recomposed the whole page 16 times).
        val photoMaxHeight = maxHeight * AURA_BITCHORD_PHOTO_MAX_SCREEN
        // Battery (rule 7): the top blur re-samples the list whenever something in it redraws, so it only runs over a still page.
        // Any video on the page (the background one over the photo, the small one beside the name) or the loading shimmer → no
        // haze source at all; a playing row's bars → see [AuraArtistTopFade]. There BitChord's own stand-in (the eased
        // page-colour fade, AuraTopFadeBlur with no haze state) takes its place.
        // Row 1064 (owner, beta9: the blur at the top «no debería quitarse» on scroll): on the phone the new design keeps BitChord's
        // top blur over the list. At rest the hero's own band (row 1050) is the blur; this one comes in over the band's own height.
        val heroTopFade = !bitChord && auraDetailTopFadeOn() && !wideTop && headerWidth == null
        val topFadeHaze = if (bitChord || heroTopFade) rememberAuraTopFadeHazeState(phoneDetail = heroTopFade) else null
        val pageAnimates = (showArtistBackgroundVideo && backgroundVideoUrl != null) ||
            (showArtistVideo && artistVideoUrl != null && artistPage?.artist?.radioEndpoint != null) ||
            (artistPage == null && !showLocal)
        val topFadeBlurState = topFadeHaze?.takeUnless { pageAnimates }
        // What on the page can wear the «playing» bars: its songs and releases (the online sections), and this artist's own
        // songs (the library and local blocks, matched like those blocks).
        val pageItemIds = remember(onlineArtistSections) { onlineArtistSections.flatMapTo(HashSet()) { s -> s.items.map { it.id } } }
        val playingHere: () -> Boolean = {
            isPlaying && mediaMetadata?.let { m ->
                m.id in pageItemIds || m.album?.id in pageItemIds ||
                    m.artists.any { it.id == viewModel.artistId || (artistName != null && it.name == artistName) }
            } == true
        }
        // Row 1069 (owner, beta9): on a phone the new design takes Apple Music's order and sizes under the header
        // (AuraArtistAppleLayout.kt); tablets and wide panes keep the new Inicio's. Null = not this layout.
        val artistApple = newHomeScale?.takeIf { !wideTop && headerWidth == null }
        // Row 1118 (owner 2026-12-12, «B · Editorial»): on a phone (a compact window, not landscape) the page under Apple's order
        // takes the editorial layout — lower photo, huge name, the counts as figures under it, labelled buttons, numbered top songs,
        // big headings and «Acerca de» last ([AuraArtistAppleLayout.kt]). Tablets, wide panes, landscape, the TV and car keep theirs.
        val editorialWindow = auraWindowInfo()
        val artistEditorial = artistApple != null &&
            editorialWindow.widthClass == AuraWidthClass.Compact && !editorialWindow.isCompactHeight
        // Review fix: the page's width (a single column on a phone), so a video card never runs past a narrow screen.
        val applePaneWidth = maxWidth
        val appleSectionOrder = remember(onlineArtistSections, artistApple != null) {
            if (artistApple != null) auraArtistAppleSectionOrder(onlineArtistSections.map { it.title }) else onlineArtistSections.indices.toList()
        }
        val appleEssentials = remember(onlineArtistSections, artistExtras) {
            ArtistExtraSources.essentialItems(
                artistExtras?.essentials.orEmpty(), onlineArtistSections, artistExtras?.appleIds.orEmpty(),
            )
        }
        val appleEssentialsIndex = remember(appleSectionOrder, onlineArtistSections) {
            auraArtistAppleEssentialsIndex(appleSectionOrder.map { onlineArtistSections[it].title })
        }
        val essentialAlbumsTitle = stringResource(R.string.artist_essential_albums)
        // Row 1025: the new design's shelves take BitChord's spacing (16 dp margins, 14 dp gaps); null = as before.
        CompositionLocalProvider(LocalAuraShelfMetrics provides if (bitChord) AuraBitChordShelfMetrics else null) {
        AuraDetailColumns(
            headerWidth = headerWidth,
            listState = listState,
            headerListState = headerListState,
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
                .auraTopFadeSource(topFadeBlurState),
            contentPadding = PaddingValues(bottom = bottomClearance + 56.dp),
            header = {
            if (!isKnownArtist && !showLocal && hasFailed) {
                item(key = "aura_artist_error", contentType = "aura_artist_error") {
                    Column {
                        Spacer(Modifier.height(auraStatusBarPadding() + 72.dp))
                        AuraDetailErrorState(
                            message = stringResource(R.string.couldnt_load_artist),
                            onRetry = { viewModel.fetchArtistsFromYTM() },
                        )
                    }
                }
            } else if (!isKnownArtist && !showLocal) {
                item(key = "aura_artist_skeleton", contentType = "aura_artist_skeleton") {
                    // Row 1298 second review: a page a cover's press opened shows that cover's picture where the photo will be
                    // (the phone's single column), wearing the destination the photo takes over — row 1070's way for albums.
                    val opening = auraHeroOpening(AuraSharedHeroKind.Artist)?.takeIf { !wideTop && rememberAuraDetailHeaderWidth() == null }
                    Column {
                        if (opening != null) {
                            AuraArtistOpeningPhoto(opening, ratio = if (artistEditorial) AURA_ARTIST_EDITORIAL_PHOTO_RATIO else 1f)
                        } else {
                            Spacer(Modifier.height(auraStatusBarPadding() + 56.dp))
                        }
                        ShimmerHost { repeat(8) { AuraDetailSkeletonRow() } }
                    }
                }
            } else {
                // The small artist video, only when the big background video is NOT the
                // one on screen — the classic condition, so the two never play at once.
                val smallArtistVideo: @Composable () -> Unit = {
                    if (showArtistVideo &&
                        !(showArtistBackgroundVideo && backgroundVideoUrl != null)
                    ) {
                        val url = artistVideoUrl
                        val radioEndpoint = artistPage?.artist?.radioEndpoint
                        if (url != null && radioEndpoint != null) {
                            ArtistVideo(
                                videoUrl = url,
                                modifier = Modifier
                                    .size(45.dp)
                                    .clip(AuraShapes.Artwork),
                                onClick = {
                                    ActionLog.tap(ActionId.ART_VIDEO)
                                    val watchEndpoint = artistVideoSong?.endpoint
                                        ?: radioEndpoint
                                    playerConnection.playQueue(YouTubeQueue(watchEndpoint))
                                },
                            )
                        }
                    }
                }
                // One header, two placements: under the full-bleed hero (narrow) or beside the cover (wide).
                val artistHeader: @Composable (Boolean) -> Unit = { startAligned ->
                    // Row 1050 (owner 2026-12-09): under the hero, the new design centres the name and the counts in BitChord's
                    // release-header type (AuraBitChordReleaseHeader); the wide top keeps its start-aligned header.
                    val centred = !startAligned && auraBitChordChrome()
                    // Row 1118 («B · Editorial», phone): the huge name sits up on the photo's foot (when there is a photo), the counts
                    // as figures under it, then the labelled buttons; «Acerca de» moves to the end of the page.
                    val editorial = artistEditorial && !startAligned
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (editorial && (screenCover != null || backgroundVideoUrl != null)) {
                                    Modifier.auraArtistEditorialLift(AURA_ARTIST_EDITORIAL_NAME_LIFT)
                                } else Modifier,
                            )
                            .padding(horizontal = if (startAligned) 0.dp else if (bitChord) AURA_BITCHORD_HEADER_GUTTER else AuraSpacing.Gutter),
                    ) {
                        // Row 1029: in the new design's narrow page the name (and the small video) sit on BitChord's photo instead.
                        if (editorial) AuraArtistEditorialName(
                            name = artistName ?: stringResource(R.string.unknown_artist),
                            leading = smallArtistVideo,
                        ) else if (!bitChord || startAligned) Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (centred) {
                                Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                            } else Arrangement.spacedBy(10.dp),
                            modifier = if (centred) Modifier.fillMaxWidth() else Modifier,
                        ) {
                            smallArtistVideo()
                            Text(
                                text = artistName ?: stringResource(R.string.unknown_artist),
                                style = if (centred) MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center) else AuraType.ScreenTitle,
                                color = AuraPalette.OnGround,
                                maxLines = 2,
                                overflow = AuraDefaultOverflow,
                                modifier = Modifier.weight(1f, fill = !centred),
                            )
                        }

                        // Row 1025: in the new design the counts close the page, under «Acerca de» ([bitChordAbout]).
                        if (editorial) {
                            // Row 1118: the same counts, each behind its own setting and with its own number, as big figures; only
                            // the ones this artist has.
                            val subscribersFigure = artistPage?.subscriberCountText
                                ?.takeIf { showArtistSubscriberCount && it.isNotBlank() }
                                ?.let { AuraArtistEditorialFigure(it, stringResource(R.string.subscribers)) }
                            val monthlyFigure = if (showMonthlyListeners) {
                                iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(artistPage)?.let { count ->
                                    AuraArtistEditorialFigure(
                                        count,
                                        auraArtistEditorialFigureLabel(stringResource(R.string.artist_monthly_listeners, count), count),
                                    )
                                }
                            } else null
                            val spotifyFigure = if (showMonthlyListeners) {
                                spotifyInfo?.monthlyListeners?.let { listeners ->
                                    val count = SpotifyArtistInfo.formatListeners(listeners, LocalConfiguration.current.locales[0])
                                    AuraArtistEditorialFigure(
                                        count,
                                        auraArtistEditorialFigureLabel(stringResource(R.string.artist_spotify_monthly_listeners, count), count),
                                    )
                                }
                            } else null
                            AuraArtistEditorialFigures(
                                figures = listOfNotNull(subscribersFigure, monthlyFigure, spotifyFigure),
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        } else if (!bitChord && centred) {
                            // Row 1050: the counts as the release header's credit and meta lines, centred; same settings and texts.
                            val subscribers = artistPage?.subscriberCountText?.takeIf { showArtistSubscriberCount && it.isNotBlank() }
                            val listeners = if (showMonthlyListeners) {
                                listOfNotNull(
                                    iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(artistPage)
                                        ?.let { stringResource(R.string.artist_monthly_listeners, it) },
                                    spotifyInfo?.monthlyListeners?.let { count ->
                                        stringResource(
                                            R.string.artist_spotify_monthly_listeners,
                                            SpotifyArtistInfo.formatListeners(count, LocalConfiguration.current.locales[0]),
                                        )
                                    },
                                )
                            } else emptyList()
                            if (subscribers != null) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "$subscribers ${stringResource(R.string.subscribers)}",
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp),
                                    color = AuraPalette.OnGroundMuted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = AuraDefaultOverflow,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            listeners.forEach { line ->
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AuraPalette.OnGroundMuted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = AuraDefaultOverflow,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else if (!bitChord) FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                        ) {
                            if (showArtistSubscriberCount) {
                                artistPage?.subscriberCountText
                                    ?.takeIf { it.isNotBlank() }
                                    ?.let { subscribers ->
                                        AuraArtistStatChip(
                                            icon = AuraIcons.People,
                                            text = "$subscribers ${stringResource(R.string.subscribers)}",
                                        )
                                    }
                            }
                            if (showMonthlyListeners) {
                                // Row 997: «489 M oyentes mensuales», the cards' own wording.
                                iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(artistPage)
                                    ?.let { monthly ->
                                        AuraArtistStatChip(
                                            icon = AuraIcons.Equalizer,
                                            text = stringResource(R.string.artist_monthly_listeners, monthly),
                                        )
                                    }
                                // Owner-approved «Oyentes mensuales»: Spotify's, from the artist's Spotify page; nothing when unknown.
                                spotifyInfo?.monthlyListeners?.let { count ->
                                    AuraArtistStatChip(
                                        icon = AuraIcons.Equalizer,
                                        text = stringResource(
                                            R.string.artist_spotify_monthly_listeners,
                                            SpotifyArtistInfo.formatListeners(count, LocalConfiguration.current.locales[0]),
                                        ),
                                    )
                                }
                            }
                        }

                        // Row 1118: the editorial page draws «Acerca de» last, after the shelves ([bitChordAbout]).
                        if (!editorial) if (!bitChord && !showLocal && showArtistDescription && artistPage != null) {
                            val about = artistAbout(artistPage, fallbackBio) ?: artistGeneratedAbout(artistPage, fallbackBioSettled)
                            if (about != null) {
                                val webBio = about.webBio
                                // Owner 2026-12-03: offered in the app's language («Traducido del inglés · Ver original»).
                                val translation = rememberAboutTranslation(about.translatableText, webBio?.language)
                                Spacer(Modifier.height(16.dp))
                                AuraSectionLabel(
                                    text = stringResource(R.string.about_artist).uppercase(Locale.ROOT),
                                )
                                Spacer(Modifier.height(6.dp))
                                AuraDetailDescription(
                                    text = if (translation.showsTranslation) translation.text.orEmpty() else about.text,
                                    runs = about.runs?.takeUnless { translation.showsTranslation }?.map {
                                        LinkSegment(
                                            text = it.text,
                                            url = it.navigationEndpoint?.urlEndpoint?.url,
                                        )
                                    },
                                )
                                // Attribution of the web bio: Wikipedia's text is CC BY-SA.
                                if (webBio != null) {
                                    Text(
                                        text = stringResource(artistBioSourceRes(webBio.source)),
                                        style = AuraType.NavLabel,
                                        color = AuraPalette.OnGroundMuted,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                AboutTranslationLine(translation)
                            }
                        }

                        if (!bitChord || startAligned) Spacer(Modifier.height(18.dp))

                        // Enhanced Shuffle over the artist's FULL local catalogue (the local page, never a guest). "AR:" + the
                        // local row id, NOT "PL:": the startup orphan prune wipes every "PL:%"
                        // context with no playlist row, so a PL:-namespaced artist would forget
                        // its no-repeat memory on every launch. Nothing prunes "AR:%".
                        // Row 1025: built here, once, so the new design's Shuffle circle starts the very same shuffle.
                        val onArtistShuffleClick: (() -> Unit)? = if (showLocal && allLibrarySongs.isNotEmpty() && !isGuest) {
                            val artistShuffleContextId = libraryArtist?.id?.let { "AR:$it" }
                            val playedForStart = rememberPlayedShuffleSet(artistShuffleContextId)
                            rememberShuffleMemoryPrompt(
                                contextId = artistShuffleContextId,
                                playedCount = allLibrarySongs.count { it.id in playedForStart },
                                totalCount = allLibrarySongs.size,
                            ) { resetMemory ->
                                // Row 894: one copy per song, the best one.
                                val playable = allLibrarySongs.filter { it.id !in bestTwinOf }
                                val shuffledSongs = if (resetMemory) {
                                    playable.shuffled()
                                } else {
                                    val (unheard, heard) =
                                        playable.partition { it.id !in playedForStart }
                                    unheard.shuffled() + heard.shuffled()
                                }
                                if (shuffledSongs.isNotEmpty()) {
                                    playerConnection.playQueue(
                                        ListQueue(
                                            title = libraryArtist?.artist?.name
                                                ?: context.getString(R.string.unknown_artist),
                                            items = shuffledSongs.map { it.toMediaItem() },
                                            contextId = artistShuffleContextId,
                                            // Shuffle MODE on: pre-scrambling alone left the icon
                                            // off and the order frozen.
                                            startShuffled = true,
                                        ),
                                    )
                                }
                            }
                        } else null

                        // Row 1025's «Reproducir» of the local page (the artist's songs in order). Row 1044 (review): hoisted out of
                        // the BitChord row so the page's own row shows it too in the new design — it existed only there.
                        val localPlay: (() -> Unit)? = if (showLocal && allLibrarySongs.isNotEmpty() && !isGuest) {
                            fun() {
                                ActionLog.tap(ActionId.ART_PLAY)
                                // Row 894: one copy per song, the best one — the same list the shuffle plays.
                                val playable = allLibrarySongs.filter { it.id !in bestTwinOf }
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = libraryArtist?.artist?.name ?: context.getString(R.string.unknown_artist),
                                        items = playable.map { it.toMediaItem() },
                                    ),
                                )
                            }
                        } else null

                        if (bitChord) {
                            // Row 1025: BitChord's Shuffle · Play · Subscribe. Shuffle = the page's shuffle (YouTube's, or the
                            // local Aleatorio mejorado above); Play = Aura's artist radio (his popular songs first, as before),
                            // or on the local page the artist's songs in order; Subscribe = the same toggle. A guest of «Escuchar
                            // juntos» sees Shuffle and Play dimmed and untappable (the previous design hides them).
                            val subscribed by viewModel.isSubscribed.collectAsState()
                            val shuffleEndpoint = artistPage?.artist?.shuffleEndpoint?.takeIf { !showLocal && !isGuest }
                            val radioEndpoint = artistPage?.artist?.radioEndpoint?.takeIf { !showLocal && !isGuest }
                            val bitChordShuffle: (() -> Unit)? = shuffleEndpoint?.let { endpoint ->
                                fun() {
                                    ActionLog.tap(ActionId.ART_SHUFFLE)
                                    playerConnection.playQueue(YouTubeQueue(endpoint))
                                }
                            } ?: onArtistShuffleClick
                            val bitChordPlay: (() -> Unit)? = radioEndpoint?.let { endpoint ->
                                fun() {
                                    ActionLog.tap(ActionId.ART_RADIO)
                                    artistPage?.artist?.let { artist ->
                                        playerConnection.playQueue(
                                            auraArtistRadioQueue(context, endpoint, artist, onlineArtistSections, orderedPopularSongs),
                                        )
                                    }
                                }
                            } ?: localPlay
                            AuraBitChordArtistActions(
                                onShuffle = bitChordShuffle,
                                onPlay = bitChordPlay,
                                playLabel = stringResource(if (radioEndpoint != null) R.string.radio else R.string.play),
                                subscribed = subscribed,
                                onSubscribe = {
                                    ActionLog.tap(ActionId.ART_SUBSCRIBE)
                                    viewModel.toggleSubscription()
                                },
                                centered = !startAligned,
                            )
                        } else if (editorial) {
                            // Row 1118: Radio · Aleatorio · Suscribirme with their names — the same actions, endpoints and logs as
                            // the row below, in the mockup's order. A guest of «Escuchar juntos» gets no Radio nor Aleatorio, as
                            // today; the local page has Reproducir · Aleatorio (Aleatorio mejorado) · Suscribirme.
                            val subscribed by viewModel.isSubscribed.collectAsState()
                            val actions = if (!showLocal && !isGuest) {
                                listOfNotNull(
                                    artistPage?.artist?.radioEndpoint?.let { radioEndpoint ->
                                        AuraArtistEditorialAction(AuraIcons.Radio, stringResource(R.string.radio), accent = true) {
                                            ActionLog.tap(ActionId.ART_RADIO)
                                            artistPage?.artist?.let { artist ->
                                                playerConnection.playQueue(
                                                    auraArtistRadioQueue(context, radioEndpoint, artist, onlineArtistSections, orderedPopularSongs),
                                                )
                                            }
                                        }
                                    },
                                    artistPage?.artist?.shuffleEndpoint?.let { shuffleEndpoint ->
                                        AuraArtistEditorialAction(AuraIcons.Shuffle, stringResource(R.string.shuffle), accent = false) {
                                            ActionLog.tap(ActionId.ART_SHUFFLE)
                                            playerConnection.playQueue(YouTubeQueue(shuffleEndpoint))
                                        }
                                    },
                                )
                            } else if (onArtistShuffleClick != null) {
                                listOfNotNull(
                                    localPlay?.let { AuraArtistEditorialAction(AuraIcons.Play, stringResource(R.string.play), accent = true, onClick = it) },
                                    AuraArtistEditorialAction(
                                        AuraIcons.Shuffle,
                                        stringResource(R.string.shuffle),
                                        accent = localPlay == null,
                                        onClick = onArtistShuffleClick,
                                    ),
                                )
                            } else emptyList()
                            // Row 1608 (owner 2026-12-17): «No recomendar» on a YouTube artist — warns first (the player's
                            // warning, row 1604), then hides the artist for good and takes back its likes, albums and follow.
                            var dropLiked by remember { mutableStateOf<Int?>(null) }
                            val dropId = viewModel.artistId.takeIf { it.startsWith("UC") && !isGuest }
                            // Row 2010 (owner 2026-12-22): lit while the artist is hidden; the same button then undoes it.
                            val notRecommended by remember(dropId) {
                                iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).disliked.map { dropId != null && dropId in it.artists }
                            }.collectAsState(initial = false)
                            val hiddenText = stringResource(R.string.do_not_recommend_artist_done)
                            val undoneText = stringResource(R.string.do_not_recommend_undone)
                            AuraArtistEditorialActions(
                                actions = actions,
                                subscribed = subscribed,
                                onSubscribe = {
                                    ActionLog.tap(ActionId.ART_SUBSCRIBE)
                                    viewModel.toggleSubscription()
                                },
                                onDoNotRecommend = dropId?.let { id ->
                                    {
                                        if (notRecommended) {
                                            ActionLog.tap(ActionId.ART_DO_NOT_RECOMMEND_UNDO)
                                            context.applicationScope.launch {
                                                iad1tya.echo.music.dislike.ArtistDrop.undo(
                                                    iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context), database, id,
                                                )
                                            }
                                            Toast.makeText(context, undoneText, Toast.LENGTH_SHORT).show()
                                        } else {
                                            ActionLog.tap(ActionId.ART_DO_NOT_RECOMMEND)
                                            coroutineScope.launch {
                                                dropLiked = iad1tya.echo.music.dislike.ArtistDrop.likedSongCount(database, id, artistName.orEmpty())
                                            }
                                        }
                                    }
                                },
                                notRecommended = notRecommended,
                            )
                            if (dropId != null) dropLiked?.let { liked ->
                                DefaultDialog(
                                    onDismiss = { dropLiked = null },
                                    title = { Text(text = stringResource(R.string.do_not_recommend)) },
                                    content = {
                                        Text(
                                            text = stringResource(R.string.do_not_recommend_artist_desc) + ". " +
                                                pluralStringResource(R.plurals.do_not_recommend_drop_artist, liked, liked, artistName.orEmpty()),
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.padding(horizontal = 18.dp),
                                        )
                                    },
                                    buttons = {
                                        TextButton(onClick = { dropLiked = null }) {
                                            Text(text = stringResource(android.R.string.cancel))
                                        }
                                        TextButton(
                                            onClick = {
                                                ActionLog.tap(ActionId.ART_DO_NOT_RECOMMEND_CONFIRM)
                                                dropLiked = null
                                                val name = artistName.orEmpty()
                                                context.applicationScope.launch {
                                                    val store = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context)
                                                    store.dislikeArtist(dropId)
                                                    iad1tya.echo.music.dislike.ArtistDrop.apply(database, dropId, name) { store }
                                                }
                                                Toast.makeText(context, hiddenText, Toast.LENGTH_LONG).show()
                                            },
                                        ) {
                                            Text(text = stringResource(android.R.string.ok))
                                        }
                                    },
                                )
                            }
                        } else Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (startAligned) Modifier.widthIn(max = 560.dp) else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val subscribed by viewModel.isSubscribed.collectAsState()
                            AuraDetailActionButton(
                                icon = if (subscribed) AuraIcons.Check else AuraIcons.Plus,
                                label = stringResource(
                                    if (subscribed) R.string.subscribed else R.string.subscribe,
                                ),
                                accent = false,
                                onClick = {
                                    // Same toggleLike as the classic screen (live YouTube call +
                                    // `confirmArtistUnsubscribed` write-back), now routed through the
                                    // ViewModel so the state shown and the row toggled cannot disagree.
                                    ActionLog.tap(ActionId.ART_SUBSCRIBE)
                                    viewModel.toggleSubscription()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                            )

                            if (!showLocal && !isGuest) {
                                artistPage?.artist?.radioEndpoint?.let { radioEndpoint ->
                                    AuraDetailActionButton(
                                        icon = AuraIcons.Radio,
                                        label = stringResource(R.string.radio),
                                        accent = true,
                                        onClick = {
                                            ActionLog.tap(ActionId.ART_RADIO)
                                            artistPage?.artist?.let { artist ->
                                                playerConnection.playQueue(
                                                    auraArtistRadioQueue(context, radioEndpoint, artist, onlineArtistSections, orderedPopularSongs),
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                                    )
                                }
                                artistPage?.artist?.shuffleEndpoint?.let { shuffleEndpoint ->
                                    AuraDetailActionButton(
                                        icon = AuraIcons.Shuffle,
                                        label = stringResource(R.string.shuffle),
                                        accent = false,
                                        onClick = {
                                            ActionLog.tap(ActionId.ART_SHUFFLE)
                                            playerConnection.playQueue(YouTubeQueue(shuffleEndpoint))
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                                    )
                                }
                            } else if (onArtistShuffleClick != null) {
                                // Row 1044 (review): the local page's «Reproducir» (ART_PLAY), which the new design had only in
                                // BitChord's row, keeps its place in the page's own row: Suscrito · Reproducir · Aleatorio, with
                                // Reproducir the primary as Radio is on the online page. The previous design keeps Suscrito · Aleatorio.
                                val ownRowPlay = localPlay?.takeIf { auraBitChordChrome() }
                                if (ownRowPlay != null) {
                                    AuraDetailActionButton(
                                        icon = AuraIcons.Play,
                                        label = stringResource(R.string.play),
                                        accent = true,
                                        onClick = ownRowPlay,
                                        modifier = Modifier
                                            .weight(1f)
                                            .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                                    )
                                }
                                AuraDetailActionButton(
                                    icon = AuraIcons.Shuffle,
                                    label = stringResource(R.string.shuffle),
                                    accent = ownRowPlay == null,
                                    onClick = onArtistShuffleClick,
                                    modifier = Modifier
                                        .weight(1f)
                                        .tvFocusable(isTvOrCar, AuraShapes.Pill, scaleFocused = 1f),
                                )
                            }
                        }
                    }
                }

                if (wideTop && headerWidth == null) {
                    item(key = "aura_artist_hero", contentType = "aura_artist_wide_top") {
                        val lean = rememberLeanMode()
                        val portrait = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
                        val clip = backgroundVideoUrl
                        AuraWideTop(
                            thumbnailUrl = portrait,
                            seed = portrait ?: artistName,
                            lean = lean,
                            coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),
                            // The Apple-Music background clip plays over the cover square: nothing the hero had is lost.
                            coverOverlay = if (showArtistBackgroundVideo && clip != null) {
                                {
                                    ArtistVideo(
                                        videoUrl = clip,
                                        modifier = Modifier.fillMaxSize(),
                                        onClick = { },
                                    )
                                }
                            } else null,
                        ) { artistHeader(true) }
                    }
                } else if (bitChord) {
                    // Row 1029 (owner, beta6: the artist's header is BitChord's too): its photo and name, then its action row.
                    // Aura's background video plays over the photo; the small artist video sits beside the name.
                    item(key = "aura_artist_hero", contentType = "aura_artist_bitchord_hero") {
                        val clip = backgroundVideoUrl
                        AuraBitChordArtistHeader(
                            thumbnailUrl = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl,
                            seed = artistName,
                            name = artistName ?: stringResource(R.string.unknown_artist),
                            maxPhotoHeight = photoMaxHeight,
                            canvas = if (showArtistBackgroundVideo && clip != null) {
                                {
                                    ArtistVideo(
                                        videoUrl = clip,
                                        modifier = Modifier.fillMaxSize(),
                                        onClick = { },
                                    )
                                }
                            } else null,
                            leading = smallArtistVideo,
                            photoModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),
                        )
                    }

                    item(key = "aura_artist_header", contentType = "aura_artist_header") {
                        artistHeader(false)
                    }
                } else {
                    item(key = "aura_artist_hero", contentType = "aura_artist_hero") {
                        AuraArtistHero(
                            thumbnailUrl = artistPage?.artist?.thumbnail
                                ?: libraryArtist?.artist?.thumbnailUrl,
                            artistName = artistName,
                            backgroundVideoUrl = backgroundVideoUrl,
                            showBackgroundVideo = showArtistBackgroundVideo,
                            listState = heroListState,
                            blurMovingMedia = headerWidth == null,
                            topBlur = auraBitChordChrome(),
                            ratio = if (artistEditorial) AURA_ARTIST_EDITORIAL_PHOTO_RATIO else 1f,
                            photoModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),
                            openingPicture = auraHeroOpening(AuraSharedHeroKind.Artist)?.picture,
                        )
                    }

                    item(key = "aura_artist_header", contentType = "aura_artist_header") {
                        artistHeader(false)
                    }
                }
            }
            },
        ) {
            if (isKnownArtist || showLocal) {
                if (showLocal) {
                    fullArtistId?.let { full ->
                        item(key = "aura_artist_full", contentType = "aura_artist_full") {
                            AlbumEditionNotice(
                                text = stringResource(R.string.own_only_yours),
                                action = stringResource(R.string.own_view_full_artist),
                                onAction = {
                                    ActionLog.tap(ActionId.ART_FULL_OPEN)
                                    navController.navigateOnce("artist/$full")
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    // Full local catalogue for play/queue; the shelf preview is only for what we DRAW.
                    val filteredLibrarySongs = if (hideExplicit) {
                        allLibrarySongs.filter { !it.song.explicit }
                    } else {
                        allLibrarySongs
                    }
                    // Row 894: «En tu móvil» and «En tu nube» apart when the artist has songs in both (online songs of the
                    // library keep «Canciones», never «En tu móvil»); one «Canciones» otherwise.
                    // The queue is the whole list with one copy per song, the best (BestSourcePolicy).
                    val bySource = filteredLibrarySongs.groupBy { BestSourcePolicy.sourceOf(it.id) }
                    val phoneSongs = bySource[BestSourcePolicy.Source.PHONE].orEmpty()
                    val cloudSongs = bySource[BestSourcePolicy.Source.CLOUD].orEmpty()
                    val onlineSongs = bySource[BestSourcePolicy.Source.ONLINE].orEmpty()
                    val songSections = if (cloudSongs.isNotEmpty() && phoneSongs.isNotEmpty()) {
                        listOfNotNull(
                            Triple("_phone", R.string.artist_source_phone, phoneSongs),
                            Triple("_cloud", R.string.artist_source_cloud, cloudSongs),
                            onlineSongs.takeIf { it.isNotEmpty() }?.let { Triple("_online", R.string.songs, it) },
                        )
                    } else {
                        listOf(Triple("", R.string.songs, filteredLibrarySongs))
                    }
                    val filteredIds = filteredLibrarySongs.mapTo(HashSet()) { it.id }
                    val playQueue = filteredLibrarySongs.filter { bestTwinOf[it.id]?.let(filteredIds::contains) != true }
                    if (filteredLibrarySongs.isNotEmpty()) songSections.forEach { (keySuffix, titleRes, sectionSongs) ->
                        item(key = "aura_artist_local_songs_label$keySuffix", contentType = "aura_artist_local_songs_label") {
                            val openSongs = {
                                ActionLog.tap(ActionId.ART_SONGS)
                                navController.navigate("artist/${viewModel.artistId}/songs")
                            }
                            if (bitChord) {
                                AuraBitChordSectionHeading(
                                    title = stringResource(titleRes),
                                    onShowAll = openSongs,
                                    modifier = Modifier.animateItem().padding(top = AURA_BITCHORD_SHELF_TOP),
                                )
                            } else if (artistEditorial) {
                                // Row 1118: the editorial page's big heading, «Ver todo» at its end (the same list).
                                AuraArtistEditorialHeading(title = stringResource(titleRes), onShowAll = openSongs, modifier = Modifier.animateItem())
                            } else AuraSectionHeader(
                                title = stringResource(titleRes),
                                onClick = openSongs,
                                chevronAfterTitle = artistApple != null,
                                modifier = Modifier.animateItem(),
                                detailPage = true,
                            )
                        }
                        item(key = "aura_artist_local_songs_pages$keySuffix", contentType = "aura_artist_local_songs_pages") {
                            AuraArtistSongBlock(
                                bitChord = bitChord,
                                itemCount = sectionSongs.size,
                                modifier = Modifier.animateItem(),
                            ) { index ->
                                val song = sectionSongs[index]
                                AuraArtistLibrarySongRow(
                                    song = song,
                                    allSongs = playQueue,
                                    playId = bestTwinOf[song.id]?.takeIf(filteredIds::contains) ?: song.id,
                                    artistName = libraryArtist?.artist?.name
                                        ?: context.getString(R.string.unknown_artist),
                                    mediaMetadataId = mediaMetadata?.id,
                                    isPlaying = isPlaying,
                                    isTvOrCar = isTvOrCar,
                                    navController = navController,
                                    playerConnection = playerConnection,
                                    menuState = menuState,
                                    haptic = haptic,
                                    bitChord = bitChord,
                                )
                            }
                        }
                    }

                    val filteredLibraryAlbums = if (hideExplicit) {
                        libraryAlbums.filter { !it.album.explicit }
                    } else {
                        libraryAlbums
                    }
                    if (filteredLibraryAlbums.isNotEmpty()) {
                        item(key = "aura_artist_local_albums_label", contentType = "aura_artist_local_albums_label") {
                            val openAlbums = {
                                ActionLog.tap(ActionId.ART_ALBUMS)
                                navController.navigate("artist/${viewModel.artistId}/albums")
                            }
                            if (bitChord) {
                                AuraBitChordSectionHeading(
                                    title = stringResource(R.string.albums),
                                    onShowAll = openAlbums,
                                    modifier = Modifier.animateItem().padding(top = AURA_BITCHORD_SHELF_TOP),
                                )
                            } else if (artistEditorial) {
                                AuraArtistEditorialHeading(
                                    title = stringResource(R.string.albums),
                                    onShowAll = openAlbums,
                                    modifier = Modifier.animateItem(),
                                )
                            } else AuraSectionHeader(
                                title = stringResource(R.string.albums),
                                onClick = openAlbums,
                                chevronAfterTitle = artistApple != null,
                                modifier = Modifier.animateItem(),
                                detailPage = true,
                            )
                        }
                        item(key = "aura_artist_local_albums_row", contentType = "aura_artist_local_albums_row") {
                            // Same scale as the artist's video cards, like the online album shelves below.
                            // New design: the new Inicio's album size, in one row as its shelves. Row 1069: Apple's on a phone.
                            val albumW = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Album, it, applePaneWidth) }
                                ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Album, it, auraWideSizingPaneDp()) }
                                ?: AuraAlbumShelfWidth * 1.2f
                            val albumCard: @Composable (Int) -> Unit = { position ->
                                val album = filteredLibraryAlbums[position]
                                AuraCoverCard(
                                    title = album.album.title,
                                    subtitle = album.artists.joinToString { it.name }
                                        .takeIf { it.isNotBlank() },
                                    explicit = album.album.explicit,
                                    thumbnailUrl = album.album.thumbnailUrl,
                                    seed = album.id,
                                    width = albumW,
                                    isActive = mediaMetadata?.album?.id == album.id,
                                    isPlaying = isPlaying,
                                    onClick = { ActionLog.tap(ActionId.ART_ALBUM); navController.navigateOnce("album/${album.id}") },
                                    onLongClick = {
                                        ActionLog.tap(ActionId.ART_ALBUM_MENU)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.show {
                                            AlbumMenu(
                                                originalAlbum = album,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .tvFocusable(
                                            isTvOrCar,
                                            AuraShapes.Highlight,
                                            scaleFocused = 1f,
                                        ),
                                )
                            }
                            if (newHomeScale != null) {
                                AuraShelf(modifier = Modifier.animateItem()) {
                                    items(
                                        count = filteredLibraryAlbums.size,
                                        key = { position -> "aura_artist_local_album_$position" },
                                    ) { position -> albumCard(position) }
                                }
                            } else {
                                AuraDoubleRowShelf(
                                    rowHeight = auraShelfCardStackHeight(albumW),
                                    itemCount = filteredLibraryAlbums.size,
                                    cardWidth = albumW,
                                    modifier = Modifier.animateItem(),
                                ) {
                                    items(
                                        count = filteredLibraryAlbums.size,
                                        key = { position -> "aura_artist_local_album_$position" },
                                    ) { position -> albumCard(position) }
                                }
                            }
                        }
                    }
                } else {
                    // Popular → albums → videos, then "Tu biblioteca". Putting the local list under
                    // populares packed the top of the page (owner: ruins the layout). Never instead of
                    // populares. A tap plays this liked list (`filteredLibrarySongsYt`). YTM's own
                    // "From your library" shelf is always filtered out (row 965: only liked songs here).
                    val showLibrarySection = showedLocalLibraryPreview
                    // Row 1069: a position in the order drawn ([appleSectionOrder]).
                    val libraryInsertIndex = if (showLibrarySection) {
                        artistLibraryInsertIndex(appleSectionOrder.map { onlineArtistSections[it].title })
                    } else {
                        -1
                    }

                    var libraryPreviewAdded = false

                    if (onlineArtistSections.isEmpty() && showLibrarySection) {
                        auraArtistLibraryPreviewItems(
                            songs = filteredLibrarySongsYt,
                            allSongs = filteredLibrarySongsYt,
                            artistName = libraryArtist?.artist?.name
                                ?: context.getString(R.string.unknown_artist),
                            headerTitle = yourLibraryTitle,
                            artistId = viewModel.artistId,
                            matchName = artistPageLibraryName,
                            cloudAlbums = cloudAlbumsToShow,
                            mediaMetadataId = mediaMetadata?.id,
                            isPlaying = isPlaying,
                            isTvOrCar = isTvOrCar,
                            navController = navController,
                            playerConnection = playerConnection,
                            menuState = menuState,
                            haptic = haptic,
                            bitChord = bitChord,
                            apple = artistApple != null,
                            editorial = artistEditorial,
                        )
                        libraryPreviewAdded = true
                    }

                    if (artistPage == null && !showLocal) {
                        item(key = "aura_artist_online_loading", contentType = "aura_artist_online_loading") {
                            Column(Modifier.padding(top = 16.dp)) {
                                ShimmerHost { repeat(3) { AuraDetailSkeletonRow() } }
                            }
                        }
                    }

                    // Row 1025: BitChord pulls the newest release out of the shelves as a card, right under the actions.
                    // Here: Aura's own «Último lanzamiento» (one release, [pinLatestArtistRelease]) — drawn as that card,
                    // and not again as a shelf.
                    val topReleaseIndex = if (bitChord) {
                        onlineArtistSections.indices.firstOrNull { index ->
                            isArtistLatestSectionTitle(onlineArtistSections[index].title) && onlineShelfItems[index].size == 1
                        } ?: -1
                    } else {
                        -1
                    }
                    if (topReleaseIndex >= 0) {
                        val release = onlineShelfItems[topReleaseIndex].first()
                        val releaseKind = artistReleaseCardKind(
                            release = release,
                            titles = onlineArtistSections.map { it.title },
                            // The sections' own items: the drawn shelves (onlineShelfItems) drop what the card already shows.
                            shelves = onlineArtistSections.map { it.items },
                            skip = topReleaseIndex,
                        )
                        item(key = "aura_artist_top_release", contentType = "aura_artist_top_release") {
                            AuraBitChordTopReleaseCard(
                                title = release.title,
                                // Row 1029: BitChord's lines — the year above the title, «Sencillo / EP / Álbum reciente» under it,
                                // only when the shelf it sits on says so; otherwise the neutral «Último lanzamiento» (row 319).
                                topLine = (release as? AlbumItem)?.year?.toString(),
                                bottomLine = stringResource(
                                    when (releaseKind) {
                                        AuraContentKind.Single -> R.string.artist_recent_single
                                        AuraContentKind.Ep -> R.string.artist_recent_ep
                                        AuraContentKind.Album -> R.string.artist_recent_album
                                        else -> R.string.latest_release
                                    },
                                ),
                                thumbnailUrl = release.thumbnail,
                                seed = release.id,
                                onClick = {
                                    ActionLog.tap(ActionId.ART_SECTION_ITEM)
                                    onYtItemClick(release)
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ART_SECTION_ITEM_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    openYtMenu(release)
                                },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }

                    // Row 1069: Apple Music's «Álbumes imprescindibles» ([appleEssentials]), after its top songs / latest release.
                    val essentialAlbumItems = {
                        auraArtistAppleEssentialItems(
                            essentials = appleEssentials,
                            title = essentialAlbumsTitle,
                            onClick = { item ->
                                ActionLog.tap(ActionId.ART_SECTION_ITEM)
                                onYtItemClick(item)
                            },
                            onLongClick = { item ->
                                ActionLog.tap(ActionId.ART_SECTION_ITEM_MENU)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                openYtMenu(item)
                            },
                            editorial = artistEditorial,
                        )
                    }
                    appleSectionOrder.forEachIndexed { position, sectionIndex ->
                        val section = onlineArtistSections[sectionIndex]
                        if (position == appleEssentialsIndex) essentialAlbumItems()
                        if (position == libraryInsertIndex && !libraryPreviewAdded) {
                            auraArtistLibraryPreviewItems(
                                songs = filteredLibrarySongsYt,
                                allSongs = filteredLibrarySongsYt,
                                artistName = libraryArtist?.artist?.name
                                    ?: context.getString(R.string.unknown_artist),
                                headerTitle = yourLibraryTitle,
                                artistId = viewModel.artistId,
                                matchName = artistPageLibraryName,
                                cloudAlbums = cloudAlbumsToShow,
                                mediaMetadataId = mediaMetadata?.id,
                                isPlaying = isPlaying,
                                isTvOrCar = isTvOrCar,
                                navController = navController,
                                playerConnection = playerConnection,
                                menuState = menuState,
                                haptic = haptic,
                                bitChord = bitChord,
                                apple = artistApple != null,
                                editorial = artistEditorial,
                            )
                            libraryPreviewAdded = true
                        }
                        val sectionAll = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.dedupe(section.items, editionRank)
                        // Row 1786 (owner 2026-12-24): in Apple Music's order «Álbumes imprescindibles» comes first, so what it shows
                        // leaves the Albums shelf (its «Ver todos» still lists the whole discography).
                        val sectionItems = onlineShelfItems[sectionIndex].let { drawn ->
                            if (ArtistExtraSources.isAlbumsShelf(section.title)) {
                                ArtistExtraSources.withoutEssentials(drawn, appleEssentials, shelfReachable = section.moreEndpoint != null)
                            } else {
                                drawn
                            }
                        }
                        if (sectionItems.isEmpty()) return@forEachIndexed
                        if (sectionIndex == topReleaseIndex) return@forEachIndexed
                        val sectionKey = "aura_artist_section_${onlineSectionKeys[sectionIndex]}"
                        val coverShelf = auraArtistShelfKind(section)

                        item(key = "${sectionKey}_label", contentType = "aura_artist_section__label") {
                            // The "ver todos" affordance is ALWAYS offered: YouTube's own "more"
                            // endpoint when there is one, otherwise the already-loaded items in a
                            // grid through ArtistSectionBuffer — the classic rule.
                            val openSectionAll = {
                                ActionLog.tap(ActionId.ART_SECTION_MORE)
                                auraArtistOpenSectionAll(
                                    navController = navController,
                                    artistId = viewModel.artistId,
                                    section = section,
                                    sectionIndex = sectionIndex,
                                    sectionItems = sectionAll,
                                    artistExtras = artistExtras,
                                    liveAlbumsTitle = liveAlbumsTitle,
                                    onYtItemClick = onYtItemClick,
                                    compilationsTitle = compilationsTitle,
                                    pageSections = onlineArtistSections,
                                )
                            }
                            if (bitChord) {
                                // Row 1025: BitChord's heading, 22 dp above each shelf. Row 1029: its top songs follow the
                                // action row and the release card straight on (their own 22 dp foot), with no shelf gap.
                                AuraBitChordSectionHeading(
                                    title = section.title,
                                    onShowAll = openSectionAll,
                                    modifier = Modifier.animateItem().padding(
                                        top = if (isArtistPopularSectionTitle(section.title)) 0.dp else AURA_BITCHORD_SHELF_TOP,
                                    ),
                                )
                            } else if (artistEditorial) {
                                // Row 1118: every shelf under a big heading with «Ver todo» at its end (the same «ver todos»).
                                AuraArtistEditorialHeading(title = section.title, onShowAll = openSectionAll, modifier = Modifier.animateItem())
                            } else AuraSectionHeader(
                                title = section.title,
                                onClick = openSectionAll,
                                chevronAfterTitle = artistApple != null,
                                modifier = Modifier.animateItem(),
                                detailPage = true,
                            )
                        }

                        // Populares / top songs → Apple Music 4-row pages (swipe L–R).
                        // Other audio tracks on this page stay a vertical list (no horizontal pager).
                        // Videos / albums / EPs / playlists stay typed cover shelves.
                        // Queue is still the WHOLE section, not the visible page.
                        if (
                            sectionItems.all { it is SongItem } &&
                            sectionItems.none { (it as SongItem).isVideoSong }
                        ) {
                            val sectionSongs =
                                if (isArtistPopularSectionTitle(section.title) &&
                                    expandedPopularSongs.isNotEmpty()
                                ) {
                                    orderedPopularSongs
                                } else {
                                    sectionItems.filterIsInstance<SongItem>()
                                }
                            if (isArtistPopularSectionTitle(section.title) || newHomeScale != null) {
                                item(key = "${sectionKey}_pages", contentType = "aura_artist_section__pages") {
                                    AuraArtistSongBlock(
                                        bitChord = bitChord,
                                        itemCount = sectionSongs.size,
                                        modifier = Modifier.animateItem(),
                                        // Row 1118: the editorial page numbers its popular songs.
                                        numbered = artistEditorial && isArtistPopularSectionTitle(section.title),
                                    ) { index ->
                                        val song = sectionSongs[index]
                                        AuraArtistYtSongRow(
                                            song = song,
                                            sectionSongs = sectionSongs,
                                            sectionTitle = section.title,
                                            mediaMetadataId = mediaMetadata?.id,
                                            isPlaying = isPlaying,
                                            isTvOrCar = isTvOrCar,
                                            playerConnection = playerConnection,
                                            onMenu = { openYtMenu(song) },
                                            haptic = haptic,
                                            bitChord = bitChord,
                                        )
                                    }
                                }
                            } else {
                                items(
                                    count = sectionSongs.size,
                                    key = { position ->
                                        "${sectionKey}_song_$position"
                                    },
                                ) { index ->
                                    val song = sectionSongs[index]
                                    Box(
                                        modifier = Modifier
                                            .animateItem()
                                            .padding(horizontal = AuraSpacing.Gutter),
                                    ) {
                                        AuraArtistYtSongRow(
                                            song = song,
                                            sectionSongs = sectionSongs,
                                            sectionTitle = section.title,
                                            mediaMetadataId = mediaMetadata?.id,
                                            isPlaying = isPlaying,
                                            isTvOrCar = isTvOrCar,
                                            playerConnection = playerConnection,
                                            onMenu = { openYtMenu(song) },
                                            haptic = haptic,
                                        )
                                    }
                                }
                            }
                        } else {
                            item(key = "${sectionKey}_shelf", contentType = "aura_artist_section__shelf") {
                                val videoHeavy = sectionItems.any { it is SongItem && it.isVideoSong }
                                if (sectionItems.all { it is ArtistItem }) {
                                    // Owner 2026-12-06 (row 974) + 2026-12-10: similar artists as a sideways row of
                                    // square covers (like the other shelves), name and audience under each.
                                    AuraShelf(modifier = Modifier.animateItem()) {
                                        items(
                                            count = sectionItems.size,
                                            key = { position ->
                                                "${sectionKey}_card_$position"
                                            },
                                        ) { position ->
                                            val item = sectionItems[position] as ArtistItem
                                            AuraSimilarArtistCard(
                                                item = item,
                                                width = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Artist, it, applePaneWidth) }
                                                    ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Artist, it, auraWideSizingPaneDp()) }
                                                    ?: AuraAlbumShelfWidth * 1.2f,
                                                onClick = {
                                                    ActionLog.tap(ActionId.ART_SECTION_GRID_ITEM)
                                                    onYtItemClick(item)
                                                },
                                                onLongClick = {
                                                    ActionLog.tap(ActionId.ART_SECTION_GRID_ITEM_MENU)
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    openYtMenu(item)
                                                },
                                                modifier = Modifier.tvFocusable(
                                                    isTvOrCar,
                                                    AuraShapes.Highlight,
                                                    scaleFocused = 1f,
                                                ),
                                                round = false,
                                            )
                                        }
                                    }
                                } else if (videoHeavy) {
                                    // YTM-style: one row of large full-bleed 16:9 cards (not a cramped 2×N stamp grid).
                                    AuraShelf(modifier = Modifier.animateItem()) {
                                        items(
                                            count = sectionItems.size,
                                            key = { position ->
                                                "${sectionKey}_card_$position"
                                            },
                                        ) { position ->
                                            val item = sectionItems[position]
                                            AuraTypedYtCoverCard(
                                                item = item,
                                                cardScale = artistApple?.let { auraArtistAppleCardScale(item, it, applePaneWidth) }
                                                    ?: newHomeScale?.let { auraNewHomeCardScale(item, it, auraWideSizingPaneDp()) } ?: 1.2f,
                                                artistShelf = coverShelf,
                                                isActive = when (item) {
                                                    is SongItem -> mediaMetadata?.id == item.id
                                                    is AlbumItem -> mediaMetadata?.album?.id == item.id
                                                    else -> false
                                                },
                                                isPlaying = isPlaying,
                                                onClick = {
                                                    ActionLog.tap(ActionId.ART_SECTION_ITEM)
                                                    if (item is SongItem && ArtistMusicVideos.isMusicVideosShelf(section)) {
                                                        // Owner-approved «Videos musicales»: a music video plays in video mode.
                                                        val videos = sectionItems.filterIsInstance<SongItem>()
                                                        playArtistMusicVideo(coroutineScope, playerConnection, item.id) {
                                                            playerConnection.playQueue(
                                                                ListQueue(
                                                                    title = section.title,
                                                                    items = videos.map { it.toMediaItem() },
                                                                    startIndex = videos.indexOfFirst { it.id == item.id }.coerceAtLeast(0),
                                                                ),
                                                            )
                                                        }
                                                    } else if (item is SongItem && sectionItems.all { it is SongItem }) {
                                                        if (item.id == mediaMetadata?.id) {
                                                            playerConnection.togglePlayPause()
                                                        } else {
                                                            val sectionSongs = sectionItems.filterIsInstance<SongItem>()
                                                            playerConnection.playQueue(
                                                                ListQueue(
                                                                    title = section.title,
                                                                    items = sectionSongs.map { it.toMediaItem() },
                                                                    startIndex = sectionSongs
                                                                        .indexOfFirst { it.id == item.id }
                                                                        .coerceAtLeast(0),
                                                                ),
                                                            )
                                                        }
                                                    } else {
                                                        onYtItemClick(item)
                                                    }
                                                },
                                                onLongClick = {
                                                    ActionLog.tap(ActionId.ART_SECTION_ITEM_MENU)
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    openYtMenu(item)
                                                },
                                                modifier = Modifier.tvFocusable(
                                                    isTvOrCar,
                                                    AuraShapes.Highlight,
                                                    scaleFocused = 1f,
                                                ),
                                            )
                                        }
                                    }
                                } else {
                                // Keep scale in ONE place: rowHeight must use the same scaled width as
                                // AuraTypedYtCoverCard, or the year under the cover is clipped (owner report).
                                // Same scale as the artist's 16:9 video cards (1.2f above): a square cover
                                // is sized off the video card's height, so both shelves line up (owner
                                // directive 2026-09-13: disc/song covers as tall as the video thumbnails).
                                val albumCardScale = 1.2f
                                val cardW = AuraAlbumShelfWidth * albumCardScale
                                val releaseCard: @Composable (Int) -> Unit = { position ->
                                    val item = sectionItems[position]
                                    AuraTypedYtCoverCard(
                                        item = item,
                                        cardScale = artistApple?.let { auraArtistAppleCardScale(item, it, applePaneWidth) }
                                            ?: newHomeScale?.let { auraNewHomeCardScale(item, it, auraWideSizingPaneDp()) } ?: albumCardScale,
                                        artistShelf = coverShelf,
                                        isActive = when (item) {
                                            is SongItem -> mediaMetadata?.id == item.id
                                            is AlbumItem -> mediaMetadata?.album?.id == item.id
                                            else -> false
                                        },
                                        isPlaying = isPlaying,
                                        onClick = {
                                            ActionLog.tap(ActionId.ART_SECTION_GRID_ITEM)
                                            if (item is SongItem && sectionItems.all { it is SongItem }) {
                                                if (item.id == mediaMetadata?.id) {
                                                    playerConnection.togglePlayPause()
                                                } else {
                                                    val sectionSongs = sectionItems.filterIsInstance<SongItem>()
                                                    playerConnection.playQueue(
                                                        ListQueue(
                                                            title = section.title,
                                                            items = sectionSongs.map { it.toMediaItem() },
                                                            startIndex = sectionSongs
                                                                .indexOfFirst { it.id == item.id }
                                                                .coerceAtLeast(0),
                                                        ),
                                                    )
                                                }
                                            } else {
                                                onYtItemClick(item)
                                            }
                                        },
                                        onLongClick = {
                                            ActionLog.tap(ActionId.ART_SECTION_GRID_ITEM_MENU)
                                            haptic.performHapticFeedback(
                                                HapticFeedbackType.LongPress,
                                            )
                                            openYtMenu(item)
                                        },
                                        modifier = Modifier
                                            .tvFocusable(
                                                isTvOrCar,
                                                AuraShapes.Highlight,
                                                scaleFocused = 1f,
                                            ),
                                    )
                                }
                                val releaseKey = { position: Int -> "${sectionKey}_card_$position" }
                                if (newHomeScale != null) {
                                    // New design: one row, as the new Inicio's shelves.
                                    AuraShelf(modifier = Modifier.animateItem()) {
                                        items(count = sectionItems.size, key = releaseKey) { position -> releaseCard(position) }
                                    }
                                } else {
                                // Albums / EPs / Singles / playlists: two sideways rows (Apple + YTM).
                                AuraDoubleRowShelf(
                                    rowHeight = auraShelfCardStackHeight(cardW),
                                    itemCount = sectionItems.size,
                                    cardWidth = cardW,
                                    modifier = Modifier.animateItem(),
                                ) {
                                    items(count = sectionItems.size, key = releaseKey) { position -> releaseCard(position) }
                                }
                                }
                                }
                            }
                        }
                    }
                    if (appleEssentialsIndex >= onlineArtistSections.size) essentialAlbumItems()
                    if (onlineArtistSections.isNotEmpty() && libraryInsertIndex >= onlineArtistSections.size && !libraryPreviewAdded) {
                        auraArtistLibraryPreviewItems(
                            songs = filteredLibrarySongsYt,
                            allSongs = filteredLibrarySongsYt,
                            artistName = libraryArtist?.artist?.name
                                ?: context.getString(R.string.unknown_artist),
                            headerTitle = yourLibraryTitle,
                            artistId = viewModel.artistId,
                            matchName = artistPageLibraryName,
                            cloudAlbums = cloudAlbumsToShow,
                            mediaMetadataId = mediaMetadata?.id,
                            isPlaying = isPlaying,
                            isTvOrCar = isTvOrCar,
                            navController = navController,
                            playerConnection = playerConnection,
                            menuState = menuState,
                            haptic = haptic,
                            bitChord = bitChord,
                            apple = artistApple != null,
                            editorial = artistEditorial,
                        )
                        libraryPreviewAdded = true
                    }
                }
                // Row 1118: the editorial page ends on «Acerca de» too (its counts are already under the name).
                if (bitChord || artistEditorial) {
                    item(key = "aura_artist_about", contentType = "aura_artist_about") {
                        bitChordAbout(artistEditorial)
                    }
                } else if (ownAbout != null) {
                    // Row 2383: an artist of the user's own files closes with it on every layout.
                    item(key = "aura_artist_about", contentType = "aura_artist_about") { bitChordAbout(true) }
                }
            }
        }
        }

        val shareAction: @Composable () -> Unit = {
            AuraIconButton(
                icon = AuraIcons.Share,
                contentDescription = stringResource(R.string.share),
                onClick = {
                    ActionLog.tap(ActionId.ART_SHARE)
                    val artistId = viewModel.artistPage?.artist?.id
                        ?: viewModel.artistId
                    val link = iad1tya.echo.music.utils.ShareLinks.artistShareText(
                        artistId,
                        viewModel.artistPage?.artist?.title,
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, link)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                },
                size = 20.dp,
            )
        }
        if (heroTopFade) {
            val stripPx = with(LocalDensity.current) { (auraTopBarHeight() + FadeRun).toPx() }
            val heroTopFadeAlpha = remember(listState, stripPx) {
                derivedStateOf {
                    if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / stripPx).coerceIn(0f, 1f)
                }
            }
            AuraArtistTopFade(
                hazeState = topFadeBlurState,
                topFadeAlpha = { heroTopFadeAlpha.value },
                playingHere = playingHere,
                modifier = Modifier.align(Alignment.TopCenter),
                phoneDetail = true,
            )
        }
        if (bitChord) {
            // Row 1029: BitChord's top chrome over the artist (MainActivity.kt): the scroll edge blurs in once 55 % of the header
            // has gone and is whole 30 % later; the floating back circle and the actions pill, and no centred title, as BitChord's
            // artwork pages. Two columns: their header stays in view, so the edge follows the songs from their first pixel.
            val chrome = rememberAuraTopChromeScroll(
                listState = listState,
                scrolledAfter = AuraDetailTitleDrop,
                fadeStart = if (headerWidth == null) AURA_ARTIST_TOP_FADE_START else 0f,
                fadeRamp = if (headerWidth == null) AURA_ARTIST_TOP_FADE_RAMP else 1f,
            )
            AuraArtistTopFade(
                hazeState = topFadeBlurState,
                topFadeAlpha = chrome.topFadeAlpha,
                playingHere = playingHere,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            AuraFrostedTopBar(
                title = null,
                scrolled = chrome.scrolled,
                onBack = { ActionLog.tap(ActionId.ALBUM_BACK); navController.navigateUp() },
                modifier = Modifier.align(Alignment.TopCenter),
                actions = { shareAction() },
            )
        } else AuraDetailTopBar(
            listState = listState,
            title = artistName.orEmpty(),
            onBack = navController::navigateUp,
            actions = shareAction,
            // Row 1064 (review): under the top blur no plate stacks on it after 220 px; the new design shows no title there anyway.
            pinTitleOnScroll = !heroTopFade,
        )
    }
}

/**
 * Row 1029 review 3 (battery, rule 7): the artist page's top blur, but never while a row of the page wears the animated
 * «playing» bars ([playingHere]: read here, so a play / pause or a track change recomposes this leaf, not the page) — the
 * blur would re-sample the list on every frame of them; BitChord's page-colour fade stands in. The page's tone is read here too
 * (review 4), so its ease on a cover change recomposes this leaf only.
 */
@Composable
private fun AuraArtistTopFade(
    hazeState: HazeState?,
    topFadeAlpha: () -> Float,
    playingHere: () -> Boolean,
    modifier: Modifier = Modifier,
    /** Row 1064 (review): the new design's phone page, whose blur does not wait for the Liquid Glass switch. */
    phoneDetail: Boolean = false,
) {
    AuraTopFadeBlur(
        hazeState = hazeState?.takeUnless { playingHere() },
        pageColor = { AuraPalette.PageGroundDrawn },
        topFadeAlpha = topFadeAlpha,
        modifier = modifier,
        phoneDetail = phoneDetail,
    )
}

/**
 * Row 1298 second review: the provisional photo of an artist page a cover's press opened, while the artist loads — the tapped
 * picture as that cover asked for it, on the box the photo will have ([AuraArtistHero]: full width, [ratio], its dissolve) and
 * with the destination of its flight, which the photo takes over when it arrives.
 */
@Composable
private fun AuraArtistOpeningPhoto(opening: AuraHeroOrigin.Flight, ratio: Float) {
    val picture = opening.picture ?: return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val photoWidth = maxWidth
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .auraSharedOpeningElement(opening)
                .auraHeroDissolve(),
        ) {
            AuraCover(
                thumbnailUrl = picture.url,
                size = photoWidth,
                seed = picture.url,
                shape = RectangleShape,
                decodeTo = picture.decodeTo,
                ratio = ratio,
                listArt = picture.listArt,
            )
        }
    }
}

// ── Hero ──────────────────────────────────────────────────────────────────────────────────────────

/**
 * The artist's full-bleed portrait, its Apple-Music background video and the scrim that hands the
 * image over to the ground.
 *
 * [backgroundVideoUrl] is resolved by the CALLER, not here: the header has to know the same answer in
 * order to hide the small artist video while this clip is playing, so a single hoisted lookup feeds
 * both and a second [AppleMusicArtistBackgroundProvider] call is never issued.
 *
 * The parallax is a DRAW-phase read of the list offset inside [graphicsLayer]: the hero translates and
 * fades without recomposing, which is what keeps scrolling an artist off the thermal budget.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
private fun AuraArtistHero(
    thumbnailUrl: String?,
    artistName: String?,
    backgroundVideoUrl: String?,
    showBackgroundVideo: Boolean,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    /**
     * `false` in the two-column header (registry row 876), where the hero stays in view while the songs scroll: the
     * progressive blur is dropped while the background video plays, as [AuraWideTop] never had one. A still portrait keeps it.
     */
    blurMovingMedia: Boolean = true,
    /**
     * Row 1050 (owner 2026-12-09, «que lo borroso de abajo solo esté en la parte de arriba»; BitChord's release header in 5.png):
     * the new design's progressive blur runs down from the top edge, under the status bar and the top bar, instead of up from
     * the foot; the foot keeps the scrim and the dissolve. The same band and the same gates (Modo ligero, [blurMovingMedia]).
     */
    topBlur: Boolean = false,
    /** Row 1118: width ÷ height of the photo — the square of always, or the editorial page's lower one. */
    ratio: Float = 1f,
    /**
     * Row 1298 review: on the photo's whole box, before its parallax and its dissolve — the artist's circle grows into it with
     * its video, its glass and its dissolve (the shared bounds cross-fade the circle out and the photo in, no broken frame).
     */
    photoModifier: Modifier = Modifier,
    /**
     * Row 1298 third review: the picture of the cover whose press opened the page ([auraHeroOpening]), null otherwise. It stays over
     * the photo until the photo's own picture is on screen: the provisional photo hands over without the empty gradient between.
     */
    openingPicture: AuraHeroOrigin.Picture? = null,
) {
    if (thumbnailUrl == null && backgroundVideoUrl == null) {
        // No portrait and no video: leave the status-bar clearance the top bar needs and nothing else,
        // exactly as the classic header does when `thumbnail == null`.
        Spacer(modifier.height(auraStatusBarPadding() + 56.dp))
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Hoisted: inside the inner Box the closest implicit receiver is BoxScope, not
        // BoxWithConstraintsScope, so `maxWidth` cannot be reached there without an explicit receiver.
        val heroWidth = maxWidth
        // Fila 497: only a NARROW pane gets this full-bleed hero; a wide one is drawn by [AuraWideTop] (the caller).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .then(photoModifier)
                .graphicsLayer {
                    val scrolled = if (listState.firstVisibleItemIndex == 0) {
                        listState.firstVisibleItemScrollOffset.toFloat()
                    } else {
                        size.height
                    }
                    translationY = scrolled * 0.35f
                    alpha = (1f - scrolled / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
                // Fila 355: dissolves into the page instead of ending on a line (AuraHeroFade.kt).
                .auraHeroDissolve(),
        ) {
            // ── El cristal de la parte baja de la portada, como lo hace SimpMusic ─────────────
            // Orden del dueño (2026-09-16): *"lo quiero exactamente como lo hace SimpMusic, ya que lo
            // hace como si fuera un cristal, tiene un buen efecto"*.
            //
            // Mi primera versión (de esta misma mañana) NO podía dar ese efecto, y conviene dejar
            // escrito por qué, porque el fallo era de forma y no de ajuste:
            //
            //  1. Dibujaba una SEGUNDA COPIA de la portada, desenfocada entera, y la borraba hacia
            //     arriba con una máscara. Eso mezcla una imagen nítida con una borrosa; no desenfoca lo
            //     que hay debajo. SimpMusic desenfoca la CAPA VIVA.
            //  2. Por eso yo tenía que SALTARME el efecto mientras sonaba el vídeo de fondo — una copia
            //     fija bajo un vídeo en movimiento se ve mal. El suyo desenfoca el vídeo también, y esa
            //     es buena parte de lo que se ve "como cristal".
            //  3. El desenfoque era UNIFORME con la opacidad en rampa. El suyo es un desenfoque
            //     PROGRESIVO: el radio crece hacia abajo. No es lo mismo y se nota.
            //
            // Esto es su receta, con la misma librería y la misma versión que Aura ya trae
            // (haze 1.7.2): la capa de medios es la FUENTE, y una banda abajo la muestrea con
            // `progressive`.
            val heroHaze = remember { HazeState() }
            // Lean mode (registry 395): no blur sampling, a smaller decode — the hero keeps its scrim and its dissolve.
            val lean = rememberLeanMode()
            // Row 1383: the «light effects» tier drops the hero band's blur too (the scrim and the dissolve stay).
            val heroBlurOff = lean || iad1tya.echo.music.utils.rememberAuraLightTier()
            Box(modifier = Modifier.fillMaxSize().then(if (heroBlurOff) Modifier else Modifier.hazeSource(heroHaze))) {
                // Row 1298 third review: once the photo's own picture is on screen, the press's picture leaves for good.
                var photoShown by remember { mutableStateOf(false) }
                AuraCover(
                    thumbnailUrl = thumbnailUrl,
                    size = heroWidth,
                    seed = thumbnailUrl ?: artistName,
                    shape = RectangleShape,
                    decodeTo = if (lean) 640 else 1200,
                    ratio = ratio,
                    onShown = if (openingPicture != null) ({ photoShown = true }) else null,
                    overlay = if (openingPicture != null && !photoShown) ({ AuraHeroOpeningPicture(openingPicture, Modifier.fillMaxSize()) }) else null,
                )

                val videoUrl = backgroundVideoUrl
                if (videoUrl != null && showBackgroundVideo) {
                    ArtistVideo(
                        videoUrl = videoUrl,
                        modifier = Modifier.fillMaxSize(),
                        onClick = { },
                    )
                }
            }

            // El desenfoque progresivo. 200 dp y radio 32 dp, los valores del original.
            // Row 1050: with [topBlur], the band of BitChord's top blur (the bar's height + FadeRun), hardest along the top edge.
            // Owner 2026-12-11: that top band stays off until the cover scrolls; the foot crystal (topBlur false) stays.
            val coverBlurOn by remember(listState, topBlur) {
                derivedStateOf {
                    !topBlur || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                }
            }
            val topBlurStripPx = with(LocalDensity.current) { (auraTopBarHeight() + FadeRun).toPx() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (topBlur) auraTopBarHeight() + FadeRun else 200.dp)
                    .align(if (topBlur) Alignment.TopCenter else Alignment.BottomCenter)
                    .graphicsLayer {
                        if (!topBlur) return@graphicsLayer
                        val scrolled = if (listState.firstVisibleItemIndex == 0) {
                            listState.firstVisibleItemScrollOffset.toFloat()
                        } else {
                            topBlurStripPx
                        }
                        alpha = (scrolled / topBlurStripPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    }
                    .then(
                        if (heroBlurOff) {
                            Modifier
                        } else if (!blurMovingMedia && backgroundVideoUrl != null && showBackgroundVideo) {
                            // Row 876: a hero that never scrolls away must not re-blur every video frame (rule 7).
                            Modifier
                        } else if (topBlur && !coverBlurOn) {
                            Modifier
                        } else {
                            Modifier.hazeEffect(heroHaze) {
                                blurRadius = 32.dp
                                // Row 1156: sampled at a third of the resolution, like the shell's glass (without noise: row 1063's mosaic at
                                // that scale).
                                noiseFactor = 0f
                                inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
                                progressive = HazeProgressive.verticalGradient(
                                    startIntensity = if (topBlur) 1f else 0f,
                                    endIntensity = if (topBlur) 0f else 1f,
                                )
                            }
                        },
                    ),
            )

            // El oscurecido va en una caja APARTE y MÁS ALTA, que es el detalle que más se nota y el
            // que yo tenía al revés (mi desenfoque era más alto que el degradado). El razonamiento es
            // del propio SimpMusic: el desenfoque se queda en 200 dp para que su coste no crezca,
            // mientras el color dispone del 70 % de la portada para subir. Una rampa corta obliga a una
            // pendiente de opacidad fuerte, y una pendiente fuerte ES el borde visible que se intenta
            // evitar.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroWidth / ratio * 0.7f)
                    .align(Alignment.BottomCenter)
                    .drawWithCache {
                        val scrim = Brush.verticalGradient(
                            colors = listOf(Color.Transparent, AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)),
                        )
                        onDrawBehind { drawRect(scrim) }
                    },
            )
        }
    }
}

/** «Ver todo» of an artist's «Tu biblioteca» (phone and TV): the liked-only list, matched with the section's [matchName] (row 965). */
internal fun artistOwnLibrarySongsRoute(artistId: String, matchName: String): String =
    "artist/$artistId/songs?ownLibrary=true&matchName=${android.net.Uri.encode(matchName)}"

private fun LazyListScope.auraArtistLibraryPreviewItems(
    songs: List<Song>,
    allSongs: List<Song>,
    artistName: String,
    headerTitle: String,
    artistId: String,
    matchName: String,
    /** Owner 2026-12-22: the artist's albums in the cloud that no streaming shelf of the page shows already. */
    cloudAlbums: List<iad1tya.echo.music.db.entities.Album>,
    mediaMetadataId: String?,
    isPlaying: Boolean,
    isTvOrCar: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    menuState: MenuState,
    haptic: HapticFeedback,
    /** Row 1025: the new design's BitChord heading and song columns. */
    bitChord: Boolean = false,
    /** Row 1069: Apple Music's heading (the new design on a phone). */
    apple: Boolean = false,
    /** Row 1118: the editorial page's big heading and numbered rows (owner's «B · Editorial»). */
    editorial: Boolean = false,
) {
    if (songs.isEmpty()) return
    item(key = "aura_artist_library_preview_label", contentType = "aura_artist_library_preview_label") {
        // Row 965: the full list behind this section is the same liked-only list, matched with the same name.
        val openAll = { navController.navigate(artistOwnLibrarySongsRoute(artistId, matchName)) }
        if (bitChord) {
            AuraBitChordSectionHeading(
                title = headerTitle,
                onShowAll = openAll,
                modifier = Modifier.animateItem().padding(top = AURA_BITCHORD_SHELF_TOP),
            )
        } else if (editorial) {
            AuraArtistEditorialHeading(title = headerTitle, onShowAll = openAll, modifier = Modifier.animateItem())
        } else AuraSectionHeader(
            title = headerTitle,
            onClick = { navController.navigate(artistOwnLibrarySongsRoute(artistId, matchName)) },
            chevronAfterTitle = apple,
            modifier = Modifier.animateItem(),
            detailPage = true,
        )
    }
    item(key = "aura_artist_library_preview_pages", contentType = "aura_artist_library_preview_pages") {
        AuraArtistSongBlock(
            bitChord = bitChord,
            itemCount = songs.size,
            modifier = Modifier.animateItem(),
            numbered = editorial,
        ) { index ->
            AuraArtistLibrarySongRow(
                song = songs[index],
                allSongs = allSongs,
                artistName = artistName,
                mediaMetadataId = mediaMetadataId,
                isPlaying = isPlaying,
                isTvOrCar = isTvOrCar,
                navController = navController,
                playerConnection = playerConnection,
                menuState = menuState,
                haptic = haptic,
                bitChord = bitChord,
            )
        }
    }
    if (cloudAlbums.isEmpty()) return
    item(key = "aura_artist_cloud_albums_label", contentType = "aura_artist_library_preview_label") {
        val title = stringResource(R.string.artist_cloud_albums)
        if (bitChord) {
            AuraBitChordSectionHeading(title = title, onShowAll = null, modifier = Modifier.animateItem().padding(top = AURA_BITCHORD_SHELF_TOP))
        } else if (editorial) {
            AuraArtistEditorialHeading(title = title, onShowAll = null, modifier = Modifier.animateItem())
        } else AuraSectionHeader(
            title = title,
            modifier = Modifier.animateItem(),
            detailPage = true,
        )
    }
    item(key = "aura_artist_cloud_albums_row", contentType = "aura_artist_local_albums_row") {
        AuraShelf(modifier = Modifier.animateItem()) {
            items(count = cloudAlbums.size, key = { position -> "aura_artist_cloud_album_$position" }) { position ->
                val album = cloudAlbums[position]
                AuraCoverCard(
                    title = album.album.title,
                    subtitle = album.album.year?.toString(),
                    thumbnailUrl = album.album.thumbnailUrl,
                    seed = album.id,
                    width = AuraAlbumShelfWidth * 1.2f,
                    badge = { AuraSourceBadge(cloud = true) },
                    onClick = { ActionLog.tap(ActionId.ART_ALBUM); navController.navigateOnce("album/${album.id}") },
                    onLongClick = {
                        ActionLog.tap(ActionId.ART_ALBUM_MENU)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show { AlbumMenu(originalAlbum = album, navController = navController, onDismiss = menuState::dismiss) }
                    },
                    modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                )
            }
        }
    }
}

/**
 * Row 1025: an artist's song block — BitChord's columns of four (at most [AURA_BITCHORD_MAX_TOP_SONGS] drawn; «Ver todo» has
 * them all, and a tap plays the whole section) in the new design, [AuraSongPages] otherwise.
 */
@Composable
private fun AuraArtistSongBlock(
    bitChord: Boolean,
    itemCount: Int,
    modifier: Modifier = Modifier,
    /** Row 1118: a big teal number before each row (the editorial page); the same pages, so every song stays a swipe away. */
    numbered: Boolean = false,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (bitChord) {
        AuraBitChordSongColumns(
            itemCount = minOf(itemCount, AURA_BITCHORD_MAX_TOP_SONGS),
            modifier = modifier,
            itemContent = itemContent,
        )
    } else if (numbered) {
        AuraSongPages(itemCount = itemCount, modifier = modifier) { index ->
            AuraArtistEditorialNumbered(number = index + 1) { itemContent(index) }
        }
    } else {
        AuraSongPages(itemCount = itemCount, modifier = modifier, itemContent = itemContent)
    }
}

@Composable
private fun AuraArtistLibrarySongRow(
    song: Song,
    allSongs: List<Song>,
    artistName: String,
    // Row 894: the copy that plays when this row is tapped (its best twin on another source, or itself).
    playId: String = song.id,
    mediaMetadataId: String?,
    isPlaying: Boolean,
    isTvOrCar: Boolean,
    navController: NavController,
    playerConnection: PlayerConnection,
    menuState: MenuState,
    haptic: HapticFeedback,
    /** Row 1029: BitChord's compact row (48 dp cover, 7 dp corners) in the new design's song columns. */
    bitChord: Boolean = false,
) {
    AuraSongRow(
        title = song.song.title,
        subtitle = song.artists.joinToString { it.name },
        thumbnailUrl = song.song.thumbnailUrl,
        seed = song.id,
        artworkSize = if (bitChord) AURA_BITCHORD_ROW_ART else 50.dp,
        artworkShape = if (bitChord) AuraBitChordRowArtShape else AuraShapes.Artwork,
        isActive = song.id == mediaMetadataId,
        isPlaying = isPlaying,
        liked = song.song.liked,
        explicit = song.song.explicit,
        inLibrary = false,
        downloadId = song.id,
        format = song.format,
        // Owner 2026-12-22: which of the artist's songs are the cloud's.
        typeChip = if (song.id.isCloudSongId()) stringResource(R.string.source_badge_cloud) else null,
        playedInShuffle = song.song.totalPlayTime > 0L,
        onClick = {
            ActionLog.tap(ActionId.ART_LIBRARY_SONG)
            if (song.id == mediaMetadataId || playId == mediaMetadataId) {
                playerConnection.togglePlayPause()
            } else {
                playerConnection.playQueue(
                    ListQueue(
                        title = artistName,
                        items = allSongs.map { it.toMediaItem() },
                        startIndex = allSongs.indexOfFirst { it.id == playId }.coerceAtLeast(0),
                    ),
                )
            }
        },
        onLongClick = {
            ActionLog.tap(ActionId.ART_LIBRARY_SONG_MENU)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )
            }
        },
        onMenuClick = {
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )
            }
        },
        modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
    )
}

@Composable
private fun AuraArtistYtSongRow(
    song: SongItem,
    sectionSongs: List<SongItem>,
    sectionTitle: String,
    mediaMetadataId: String?,
    isPlaying: Boolean,
    isTvOrCar: Boolean,
    playerConnection: PlayerConnection,
    onMenu: () -> Unit,
    haptic: HapticFeedback,
    /** Row 1029: BitChord's compact row (48 dp cover, 7 dp corners) in the new design's song columns. */
    bitChord: Boolean = false,
) {
    val database = LocalDatabase.current
    val dbSong by remember(song.id) { database.song(song.id) }.collectAsState(initial = null)
    AuraSongRow(
        title = song.title,
        subtitle = song.artists.joinToString { it.name },
        thumbnailUrl = song.thumbnail,
        seed = song.id,
        artworkSize = if (bitChord) AURA_BITCHORD_ROW_ART else 50.dp,
        artworkShape = if (bitChord) AuraBitChordRowArtShape else AuraShapes.Artwork,
        isActive = song.id == mediaMetadataId,
        isPlaying = isPlaying,
        liked = dbSong?.song?.liked == true,
        explicit = song.explicit,
        inLibrary = dbSong?.song?.inLibrary != null,
        downloadId = song.id,
        format = dbSong?.format,
        playedInShuffle = (dbSong?.song?.totalPlayTime ?: 0L) > 0L,
        onClick = {
            ActionLog.tap(ActionId.ART_TOP_SONG)
            if (song.id == mediaMetadataId) {
                playerConnection.togglePlayPause()
            } else {
                playerConnection.playQueue(
                    ListQueue(
                        title = sectionTitle,
                        items = sectionSongs.map { it.toMediaItem() },
                        startIndex = sectionSongs.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                    ),
                )
            }
        },
        onLongClick = {
            ActionLog.tap(ActionId.ART_TOP_SONG_MENU)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onMenu()
        },
        onMenuClick = onMenu,
        modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
    )
}

/**
 * Apple Music / YTM artist-page order for YouTube shelves. Aura's "Tu biblioteca" is NOT a
 * YouTube shelf: [artistLibraryInsertIndex] draws it after albums and videos so the top of
 * the page (populares + discs + videos) stays uncluttered. Do not hide populares to put
 * library in that slot.
 */
internal fun appleArtistSectionRank(title: String): Int {
    val t = title.trim().lowercase()
    // Apple Music artist page order (music.apple.com): Top Songs → Latest → Essentials → Albums →
    // Singles & EPs → Music Videos → Playlists → Live → Compilations → Appears On → Similar Artists.
    // «More To Hear» (radio) and «More To See» (Apple posts) are not openable in Aura — not ranked here.
    return when {
        isArtistPopularSectionTitle(title) -> 0
        isArtistLatestSectionTitle(title) -> 1
        t.contains("essential") || t.contains("imprescind") -> 2
        t.contains("album") && !t.contains("live") && !t.contains("compilation") &&
            !t.contains("en vivo") && !t.contains("recopil") -> 3
        t.contains("álbum") && !t.contains("vivo") && !t.contains("recopil") -> 3
        // Playlists before singles: «Listas de reproducción» contains the letters "ep" inside
        // «reproducción» and must not rank as Singles & EP.
        t.contains("playlist") || t.contains("lista") -> 6
        t.contains("single") || t.contains("sencillo") || titleHasEpToken(t) -> 4
        t.contains("video") || t.contains("vídeo") -> 5
        t.contains("live") || t.contains("en vivo") -> 7
        t.contains("compilation") || t.contains("recopil") -> 8
        t.contains("appear") || t.contains("aparece") || t.contains("featuring") -> 9
        t.contains("similar") || t.contains("also like") || t.contains("fans might") ||
            t.contains("artistas similares") || t.contains("podría gustar") || t.contains("podria gustar") ||
            t.contains("también te guste") || t.contains("tambien te guste") -> 10
        else -> 50
    }
}

/** Whole-token «ep» / «eps» (Singles & EPs), never a substring inside another word. */
private fun titleHasEpToken(titleLower: String): Boolean =
    EP_TOKEN_LOWER.containsMatchIn(titleLower)

internal fun isArtistLatestSectionTitle(title: String): Boolean {
    val t = title.trim().lowercase()
    return t.contains("latest") || t.contains("último") || t.contains("ultimo lanz")
}

/**
 * Owner-approved «Radio de artista mejorada»: the artist page's radio ([ArtistRadioShaper]) seeded with the page's popular songs
 * ([popular]: «Populares» in Spotify's / Apple's order; else the page's popular shelf) and its similar artists' shelf («A los fans
 * también les podría interesar»: YouTube Music + Apple Music + Spotify). Shared by the Aura artist page and the TV one.
 */
internal fun auraArtistRadioQueue(
    context: android.content.Context,
    endpoint: WatchEndpoint,
    artist: ArtistItem,
    sections: List<ArtistSection>,
    popular: List<SongItem>,
): YouTubeQueue = iad1tya.echo.music.playback.queues.ArtistRadioShaper.queue(
    context = context,
    endpoint = endpoint,
    artistId = artist.id,
    artistName = artist.title,
    popular = popular.ifEmpty {
        sections.firstOrNull { isArtistPopularSectionTitle(it.title) && it.items.all { item -> item is SongItem } }
            ?.items.orEmpty().filterIsInstance<SongItem>()
    },
    similarArtists = sections.firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is ArtistItem } }
        ?.items.orEmpty().filterIsInstance<ArtistItem>(),
)

internal fun isArtistPopularSectionTitle(title: String): Boolean {
    val t = title.trim().lowercase()
    if (t == "songs" || t == "canciones") return true
    return t.contains("top song") ||
        t.contains("popular song") ||
        t.contains("canciones populares") ||
        t.contains("canciones más populares") ||
        t.contains("canciones mas populares") ||
        t.contains("canciones más escuchadas") ||
        t.contains("canciones mas escuchadas") ||
        t.contains("canciones más reproducid") ||
        t.contains("canciones mas reproducid") ||
        t.contains("top track")
}

/** Videos are rank 5. "Tu biblioteca" is inserted after the last section at or below this rank. */
internal const val ARTIST_LIBRARY_AFTER_MAX_RANK = 5

/**
 * Index in [sectionTitles] at which to draw Aura's local "Tu biblioteca" preview: after
 * populares, latest, essentials, albums, singles and videos (the last title whose
 * [appleArtistSectionRank] is ≤ [ARTIST_LIBRARY_AFTER_MAX_RANK]). Playlists /
 * similar stay below it. Empty list → 0.
 */
internal fun artistLibraryInsertIndex(sectionTitles: List<String>): Int {
    var lastAbove = -1
    sectionTitles.forEachIndexed { i, title ->
        if (appleArtistSectionRank(title) <= ARTIST_LIBRARY_AFTER_MAX_RANK) lastAbove = i
    }
    return lastAbove + 1
}

/**
 * The online artist page's shelves, in the order the Aura artist page draws them: YouTube Music's sections with Apple Music's
 * live albums / appears on / similar artists ([ArtistExtraSources.merge]) and Spotify's «This Is» tile ([ArtistThisIs.withTile])
 * joined in, one shelf per title, YouTube Music's own library mirror always left out (owner 2026-12-06, row 965: «Tu biblioteca»
 * of an artist is only his likes, Aura's own shelf; YouTube's mirrors the account's library), ranked like
 * Apple Music and «Último lanzamiento» pinned ([pinLatestArtistRelease]). Shared by the Aura artist page and the TV one.
 *
 * Owner 2026-12-10: every playlist (YTM + This Is + Apple + Se incluye en + Featured-on) lives in ONE Listas shelf;
 * «Aparece en» keeps only album/song collaborations ([coalesceArtistPlaylistsAndAppearsOn]).
 */
internal fun auraArtistOnlineSections(
    pageSections: List<ArtistSection>,
    artistExtras: ArtistExtraSources.Extras?,
    thisIsTile: PlaylistItem?,
    artistTitle: String?,
    fromYourLibraryTitle: String,
    yourLibraryTitle: String,
    latestReleaseTitle: String,
    latestReleaseDates: ArtistLatestRelease.DateIndex?,
    liveAlbumsTitle: String,
    appearsOnTitle: String,
    fansAlsoLikeTitle: String,
    playlistsTitle: String,
    spotifyIncludedIn: List<PlaylistItem> = emptyList(),
    albumsTitle: String = "",
    singlesTitle: String = "",
    compilationsTitle: String = "",
    popularRanking: ArtistPopularOrder.Ranking? = null,
    spotifyLatest: ArtistExtraSources.Latest? = null,
    spotifySimilar: List<com.music.innertube.models.ArtistItem> = emptyList(),
    dislikedArtists: Set<String> = emptySet(),
): List<ArtistSection> {
    val seenTitles = linkedSetOf<String>()
    // Owner 2026-12-03: Apple Music's live albums / appears on / similar artists, matched on YouTube Music, joined in here only.
    // Round 2 + 2026-12-10: Apple's editorial playlists and Spotify's «Se incluye en» join the ONE playlists shelf with This Is
    // and Featured-on lists; «Aparece en» is album/song collaborations only; compilations / missing albums and singles join theirs.
    val merged = ArtistExtraSources.merge(
        pageSections,
        artistExtras,
        liveAlbumsTitle,
        appearsOnTitle,
        fansAlsoLikeTitle,
        includedIn = emptyList(),
        albumsTitle = albumsTitle,
        singlesTitle = singlesTitle,
        compilationsTitle = compilationsTitle,
        spotifySimilar = spotifySimilar,
    ).let { coalesceArtistPlaylistsAndAppearsOn(it, appearsOnTitle, playlistsTitle) }
        // Row 1786 (owner 2026-12-24): an EP or single named as one of his albums shows once, as the album.
        .let { ArtistExtraSources.withoutSinglesNamedAsAlbums(it) }
        // Owner 2026-12-17: an artist with «No recomendar» never shows among «Fans también escuchan» (YouTube, Apple or Spotify's).
        .let { sections ->
            if (dislikedArtists.isEmpty()) {
                sections
            } else {
                val hidden = iad1tya.echo.music.dislike.DislikeStore.Disliked(artists = dislikedArtists)
                sections.map { section ->
                    if (section.items.isNotEmpty() && section.items.all { it is ArtistItem }) {
                        section.copy(items = section.items.filterNot { it.id in dislikedArtists })
                    } else {
                        // Owner 2026-12-26: nor any song or release with one of them.
                        section.copy(items = section.items.filterNot { iad1tya.echo.music.dislike.DislikeMatch.byDislikedArtist(hidden, it) })
                    }
                }
            }
        }
        .let {
            ArtistLists.withPlaylistTiles(
                it,
                listOfNotNull(thisIsTile) + artistExtras?.playlists.orEmpty() + spotifyIncludedIn,
                artistTitle,
                playlistsTitle,
            )
        }
    val ranked = merged.filter { section ->
        val title = section.title.trim()
        if (title.isEmpty() || section.items.isEmpty()) return@filter false
        if (isArtistLibrarySectionTitle(title, yourLibraryTitle, fromYourLibraryTitle)) return@filter false
        val key = title.lowercase()
        seenTitles.add(key)
    }.sortedBy { appleArtistSectionRank(it.title) }.map { section ->
        // Owner-approved «Populares en orden real»: the popular songs in Spotify's (else Apple's) order.
        val songs = section.items.filterIsInstance<SongItem>()
        if (popularRanking == null || !isArtistPopularSectionTitle(section.title) || songs.size != section.items.size ||
            songs.any { it.isVideoSong }
        ) {
            section
        } else {
            section.copy(items = ArtistPopularOrder.reorder(songs, popularRanking))
        }
    }.map { section ->
        if (section.items.isNotEmpty() && section.items.all { it is ArtistItem }) {
            section.copy(title = fansAlsoLikeTitle)
        } else {
            section
        }
    }
    return pinLatestArtistRelease(ranked, latestReleaseTitle, latestReleaseDates, artistExtras?.latest, spotifyLatest)
}

/**
 * Owner 2026-12-10: gather every playlist into one Listas shelf and keep «Aparece en» as album/song collaborations only.
 * Moves playlist tiles that sat on guest shelves (Featured on / Aparece en) or at the end of Álbumes / other release shelves,
 * and guest albums/songs that sat on Listas, into the right shelf — nothing is dropped (UI_INVENTORY). Keeps each shelf's
 * YouTube Music [ArtistSection.moreEndpoint] on the rebuilt Listas / «Aparece en» so «Ver todos» still paginates.
 */
internal fun coalesceArtistPlaylistsAndAppearsOn(
    sections: List<ArtistSection>,
    appearsOnTitle: String,
    playlistsTitle: String,
): List<ArtistSection> {
    val movedPlaylists = LinkedHashMap<String, PlaylistItem>()
    val movedGuests = LinkedHashMap<String, YTItem>()
    var appearsMore: com.music.innertube.models.BrowseEndpoint? = null
    var playlistsMore: com.music.innertube.models.BrowseEndpoint? = null
    var playlistsShelfTitle: String? = null
    fun takePlaylist(item: PlaylistItem) {
        movedPlaylists.putIfAbsent(item.id, item)
    }
    fun takeGuest(item: YTItem) {
        if (item is AlbumItem || item is SongItem) movedGuests.putIfAbsent(item.id, item)
    }
    fun isPlaylistsShelf(section: ArtistSection): Boolean {
        if (isArtistGuestSectionTitle(section.title)) return false
        if (section.items.isEmpty()) return false
        if (section.items.all { it is PlaylistItem }) return true
        return appleArtistSectionRank(section.title) == 6
    }
    val kept = ArrayList<ArtistSection>()
    for (section in sections) {
        when {
            isArtistGuestSectionTitle(section.title) -> {
                var hasRelease = false
                var hasList = false
                for (item in section.items) {
                    when (item) {
                        is PlaylistItem -> {
                            takePlaylist(item)
                            hasList = true
                        }
                        is AlbumItem, is SongItem -> {
                            takeGuest(item)
                            hasRelease = true
                        }
                        else -> Unit
                    }
                }
                // Collaboration shelves keep «Ver todos» for Aparece en; playlist-only guests (Featured on) for Listas.
                if (hasRelease && appearsMore == null) appearsMore = section.moreEndpoint
                if (hasList && !hasRelease && playlistsMore == null) playlistsMore = section.moreEndpoint
            }
            isPlaylistsShelf(section) -> {
                var hasList = false
                for (item in section.items) {
                    when (item) {
                        is PlaylistItem -> {
                            takePlaylist(item)
                            hasList = true
                        }
                        is AlbumItem, is SongItem -> takeGuest(item)
                        else -> Unit
                    }
                }
                if (hasList) {
                    if (playlistsShelfTitle == null) playlistsShelfTitle = section.title
                    if (playlistsMore == null) playlistsMore = section.moreEndpoint
                }
            }
            else -> {
                val rest = ArrayList<YTItem>()
                for (item in section.items) {
                    if (item is PlaylistItem) takePlaylist(item) else rest += item
                }
                if (rest.isNotEmpty()) kept += section.copy(items = rest)
            }
        }
    }
    var out: List<ArtistSection> = kept
    if (movedGuests.isNotEmpty()) {
        out = out + ArtistSection(title = appearsOnTitle, items = movedGuests.values.toList(), moreEndpoint = appearsMore)
    }
    if (movedPlaylists.isNotEmpty()) {
        out = out + ArtistSection(
            title = playlistsShelfTitle ?: playlistsTitle,
            items = movedPlaylists.values.toList(),
            moreEndpoint = playlistsMore,
        )
    }
    return out
}

/**
 * Owner 2026-12-03, round 2: a list tile of the artist page («This Is», «Se incluye en», Apple's playlists, an Apple release) OPENS its
 * song list at once — what was preloaded shows straight away, the rest fills in there ([iad1tya.echo.music.viewmodels.ArtistListResolver])
 * — and never starts playback («que cuando el usuario entre no empiece a reproducir»). False for any other item. Shared by the Aura artist
 * page, the TV one and the «Ver todo» grids.
 */
internal fun auraArtistOpenThisIs(navController: NavController, artistId: String, item: YTItem): Boolean {
    val key = ArtistLists.keyOf(item) ?: return false
    iad1tya.echo.music.viewmodels.ArtistListResolver.register(key, item.title)
    iad1tya.echo.music.viewmodels.ArtistListResolver.registerCover(key, item.thumbnail)
    navController.navigate(
        "artist/$artistId/items?browseId=${ArtistSectionBuffer.PLAYLIST_BUFFER_BROWSE_ID}&params=${key.value}",
    )
    return true
}

/**
 * A section's «Ver todos» on the artist page: YouTube Music's own list when there is one, the discography reconciled with iTunes
 * for an album shelf, else the loaded items in a grid. Shared by the Aura artist page and the TV one (each logs its own tap).
 */
internal fun auraArtistOpenSectionAll(
    navController: NavController,
    artistId: String,
    section: ArtistSection,
    sectionIndex: Int,
    sectionItems: List<YTItem>,
    artistExtras: ArtistExtraSources.Extras?,
    liveAlbumsTitle: String,
    onYtItemClick: (YTItem) -> Unit,
    compilationsTitle: String = "",
    /** The buffered discography's cache key suffix; another page's shelves (the album page's) pass their own, so they never collide. */
    bufferKey: String = sectionIndex.toString(),
    /** Every shelf of the artist page: its Singles & EP «Ver todos» completes those releases, not the Albums one. */
    pageSections: List<ArtistSection> = emptyList(),
) {
    // Row 2361 (owner 2026-12-31): «Ver todos» lists everything, what the page shows included: the shelf's own items, the «Álbumes en
    // vivo» and «Recopilaciones», and Apple's albums / singles the page added to that shelf.
    val ownShelf = section.title != liveAlbumsTitle && section.title != compilationsTitle && !isArtistGuestSectionTitle(section.title)
    ArtistSectionBuffer.liveAlbumsArtistId = artistId
    ArtistSectionBuffer.liveAlbums = (artistExtras?.liveAlbums.orEmpty() + artistExtras?.compilations.orEmpty().filterIsInstance<AlbumItem>())
        .takeIf { sectionItems.any { item -> item is AlbumItem } && ownShelf }
        .orEmpty()
    ArtistSectionBuffer.appleAdditions = ArtistExtraSources.additionsFor(section.title, artistExtras).takeIf { ownShelf }.orEmpty()
    ArtistSectionBuffer.appleOrder = ArtistExtraSources.appleOrderFor(section.title, artistExtras).takeIf { ownShelf }.orEmpty()
    // Row 1286: the list these additions go with — another list of his (or this one opened without them) reads the page's own. Review:
    // by its browse id AND params (his Albums and Singles share the browse id).
    ArtistSectionBuffer.additionsKnown = artistExtras != null
    ArtistSectionBuffer.shelfBrowseId = section.moreEndpoint?.browseId ?: "${ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID}_$bufferKey"
    ArtistSectionBuffer.shelfParams = section.moreEndpoint?.params
    // Row 1239 (owner, beta 19: «"Aparece en"… autocompletes de verdad»): the «Aparece en» «Ver todo» opened on YouTube Music's own list
    // also shows the Apple / Spotify records the page added to the shelf, and is no discography. Review D1: those records go with that
    // list only ([ArtistSectionBuffer.GuestList]) — never into his own lists. The records the page left unmatched come as it is scrolled
    // ([ArtistGuestBacklog]).
    val guestShelf = isArtistGuestSectionTitle(section.title)
    val guestMore = section.moreEndpoint?.takeIf { guestShelf }
    if (guestMore != null) {
        val storeGuests = artistExtras?.appearsOn.orEmpty().mapTo(HashSet()) { it.id }
        ArtistSectionBuffer.noteGuestList(
            artistId,
            ArtistSectionBuffer.GuestList(
                guestMore.browseId, guestMore.params, sectionItems.filter { it.id in storeGuests }, ArtistExtraSources.isRecordsGuestShelf(section),
                pageSections,
            ),
        )
    }
    // Row 1786: his albums' names, for his Singles & EP «Ver todos» (an EP or single named as one shows once, as the album).
    ArtistSectionBuffer.albumNames =
        if (ownShelf && ArtistExtraSources.isSinglesShelf(section.title)) ArtistExtraSources.albumNames(pageSections) else emptyMap()
    ArtistSectionBuffer.singlesShelf = pageSections.firstOrNull { ArtistExtraSources.isSinglesShelf(it.title) }
        // Only a shelf with albums of its own: its «Ver todos» is the one that completes the EPs and singles.
        ?.takeIf { singles -> ownShelf && ArtistExtraSources.isAlbumsShelf(section.title) && singles.items.any { it is AlbumItem } }
        ?.let { singles -> singles.items + ArtistExtraSources.additionsFor(singles.title, artistExtras) }
        .orEmpty()
    // Songs apart: the list has them under other video ids. The live albums and compilations the page moved to their own shelf are his too.
    ArtistSectionBuffer.shelfShown =
        (if (ArtistMusicVideos.isVideosShelf(section.title, sectionItems)) sectionItems else sectionItems.filterNot { it is SongItem }) +
            ArtistSectionBuffer.liveAlbums.takeIf { ArtistExtraSources.isAlbumsShelf(section.title) }.orEmpty()
    ArtistSectionBuffer.shelfViewCounts = sectionItems.filterIsInstance<SongItem>()
        .mapNotNull { song -> song.viewCountText?.takeIf { it.isNotBlank() }?.let { song.id to it } }.toMap()
    val more = section.moreEndpoint
    if (more != null) {
        navController.navigate(
            "artist/$artistId/items" +
                "?browseId=${more.browseId}&params=${more.params}",
        )
    } else if (
        // An Apple release built from its songs (round 2) is no album: it reaches the list as an addition, not as a base item.
        sectionItems.all { it is AlbumItem || ArtistLists.isListTile(it) } && sectionItems.any { it is AlbumItem } &&
        // The live and guest shelves are not this artist's discography: the iTunes completion of that
        // route would add his studio albums to them. They open the plain grid (owner 2026-12-03).
        ownShelf
    ) {
        // Ronda 2, punto 9 del dueño: Álbumes/Singles sin moreEndpoint
        // (frecuente, no solo en artistas grandes) caían al grid crudo de
        // ArtistSectionBuffer sin pasar nunca por el motor de reconciliación
        // con iTunes — la discografía se veía incompleta. Misma ruta que SÍ
        // dispara ese motor, con un browseId centinela para que el
        // ViewModel lea del buffer en vez de llamar a YouTube.artistItems.
        ArtistSectionBuffer.open(section.title, sectionItems.filterIsInstance<AlbumItem>())
        // Suffixed with the section index: the ViewModel's discography
        // cache keys by artistId+browseId, and two buffered sections for
        // the SAME artist (e.g. Albums AND Singles, both without a
        // moreEndpoint) must not collide onto one shared cache entry — see
        // the "Key by artist AND browse" comment in ArtistItemsViewModel.
        navController.navigate(
            "artist/$artistId/items" +
                "?browseId=${ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID}_$bufferKey",
        )
    } else {
        // A shelf holding only the «This Is» tile opens it.
        val gridItems = sectionItems.takeUnless { items -> items.all { ArtistThisIs.spotifyIdOf(it) != null } }.orEmpty()
        if (gridItems.isEmpty()) {
            sectionItems.firstOrNull()?.let(onYtItemClick)
        } else {
            // Row 1239 (third review): an «Aparece en» grid with what it found as it was scrolled, until the page's next pass shows it.
            // Fourth review: only what the page's guest-shelf rule admits, here and as it is scrolled.
            val guestSections = pageSections.takeIf { ArtistExtraSources.isRecordsGuestShelf(section) }
            val guestFinds = guestSections?.let { ArtistViewModel.guestFindsOf(artistId, ArtistViewModel.guestRuleOf(artistId, it)) }.orEmpty()
            ArtistSectionBuffer.open(
                section.title,
                ArtistExtraSources.withAdditions(gridItems, guestFinds),
                musicVideos = ArtistMusicVideos.isMusicVideosShelf(section),
                guestSections = guestSections,
            )
            // Row 1239 (review): an «Aparece en» grid goes on with the records its page left unmatched, as it is scrolled.
            if (ArtistExtraSources.isRecordsGuestShelf(section) && ArtistGuestBacklog.hasMore(artistId)) {
                ArtistSectionBuffer.continuation = ArtistGuestBacklog.MORE
            } else if (ArtistExtraSources.isRecordsGuestShelf(section)) {
                // Row 1288: its records' matching over, it goes on with those answered «none», built from their songs as it is scrolled.
                ArtistViewModel.offerGuestBuilds(artistId)
                if (ArtistReleaseBuilds.hasMore(ArtistReleaseBuilds.guestList(artistId))) ArtistSectionBuffer.continuation = ArtistReleaseBuilds.MORE
            }
            navController.navigate("artist_section_buffer")
        }
    }
}

/** What «Acerca de» shows: [text] (or YouTube Music's [runs], with their links) and the web bio it came from, if any. */
internal class ArtistAbout(
    val text: String,
    val runs: List<Run>?,
    val webBio: iad1tya.echo.music.utils.ArtistBioFallback.Bio?,
    /** Owner 2026-12-09: Aura's own sentence ([artistGeneratedAbout]), already in the app's language. */
    val generated: Boolean = false,
) {
    /** The text as the reader sees it (YouTube Music's runs joined, links aside): what is translated. */
    val plainText: String get() = runs?.takeIf { it.isNotEmpty() }?.joinToString("") { it.text } ?: text

    /** What is offered translated: never Aura's own sentence. */
    val translatableText: String? get() = plainText.takeUnless { generated }
}

/**
 * «Acerca de» of an online artist: YouTube Music's own bio first; the web one (Wikipedia, [fallbackBio]) only when it
 * sent none. Null when there is nothing to show. Shared by the Aura artist page and the TV one.
 * Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): a blank bio of YouTube Music is none.
 */
internal fun artistAbout(page: ArtistPage, fallbackBio: iad1tya.echo.music.utils.ArtistBioFallback.Bio?): ArtistAbout? {
    if (iad1tya.echo.music.utils.ArtistBioFallback.hasOwnBio(page)) {
        return ArtistAbout(page.description.orEmpty(), page.descriptionRuns?.takeIf { runs -> runs.any { it.text.isNotBlank() } }, null)
    }
    val webBio = fallbackBio?.takeIf { it.text.isNotBlank() } ?: return null
    return ArtistAbout(webBio.text, null, webBio)
}

/**
 * The titles of the artist's popular songs YouTube Music lists first on the page (its first song shelf), up to [max], each once.
 * Review fix (row 1043): songs only, never its videos, and without the upload's «(Official Video)» tags ([LyricsQuery.cleanTitle]).
 */
internal fun artistPopularSongTitles(page: ArtistPage, max: Int = 3): List<String> =
    page.sections.firstOrNull { it.items.firstOrNull() is SongItem }?.items.orEmpty()
        .filterIsInstance<SongItem>()
        .filterNot { it.isVideoSong }
        .map { iad1tya.echo.music.lyrics.LyricsQuery.cleanTitle(it.title.trim()) }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .take(max)

/**
 * Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): when no source has a bio ([settled]: every one was asked), a
 * sentence built from the page itself — the artist's name and its popular songs — in the app's language. Null while the sources
 * are still asked, or without a name (the section is then not drawn).
 */
@Composable
internal fun artistGeneratedAbout(page: ArtistPage, settled: Boolean): ArtistAbout? {
    val name = page.artist.title.trim()
    if (!settled || name.isEmpty()) return null
    val context = LocalContext.current
    val songs = artistPopularSongTitles(page)
    val text = if (songs.isEmpty()) {
        stringResource(R.string.artist_about_generated, name)
    } else {
        stringResource(
            R.string.artist_about_generated_songs,
            name,
            songs.joinToString(", ") { context.getString(R.string.artist_about_song_quote, it) },
        )
    }
    return ArtistAbout(text, null, null, generated = true)
}

/** The source line under a web bio: Wikipedia's text is CC BY-SA; round 2: «Fuente: Spotify». */
internal fun artistBioSourceRes(source: iad1tya.echo.music.utils.ArtistBioFallback.Source): Int = when (source) {
    iad1tya.echo.music.utils.ArtistBioFallback.Source.WIKIPEDIA -> R.string.artist_bio_source_wikipedia
    iad1tya.echo.music.utils.ArtistBioFallback.Source.SPOTIFY -> R.string.artist_bio_source_spotify
    iad1tya.echo.music.utils.ArtistBioFallback.Source.APPLE_MUSIC -> R.string.album_description_source_apple
}

/**
 * Pins «Último lanzamiento» at rank 1. The choice is [ArtistLatestRelease.pick] — see there for the owner
 * report this fixes (a guest appearance or an alphabetical tie-break used to win). [dates] is the iTunes
 * release-date index for this artist when it has loaded; null keeps the choice on YouTube's own shelf order.
 */
internal fun pinLatestArtistRelease(
    sections: List<ArtistSection>,
    latestTitle: String,
    dates: ArtistLatestRelease.DateIndex? = null,
    // Round 2 («que el último lanzamiento sea el que diga Apple»): Apple's latest, matched on YouTube Music or built from its songs.
    appleLatest: ArtistExtraSources.Latest? = null,
    // Round 3 («lo compare de YouTube Music, Apple Music y Spotify… el que tiene la fecha más reciente»): Spotify's latest, matched the
    // same way; the newest of the three dates takes the card ([ArtistLatestRelease.newestSource]).
    spotifyLatest: ArtistExtraSources.Latest? = null,
): List<ArtistSection> {
    if (sections.any { isArtistLatestSectionTitle(it.title) }) return sections
    val albums = ArrayList<AlbumItem>()
    val candidates = ArrayList<ArtistLatestRelease.Candidate>()
    sections.forEach { section ->
        val rank = appleArtistSectionRank(section.title)
        val guest = isArtistGuestSectionTitle(section.title)
        section.items.filterIsInstance<AlbumItem>().forEachIndexed { position, album ->
            albums.add(album)
            candidates.add(
                ArtistLatestRelease.Candidate(
                    title = album.title,
                    year = album.year,
                    shelfRank = rank,
                    shelfPosition = position,
                    guestShelf = guest,
                    releaseDate = dates?.dateOf(
                        iad1tya.echo.music.viewmodels.reconKey(album.title),
                        fromSinglesShelf = rank == 4,
                    ),
                ),
            )
        }
    }
    val picked = ArtistLatestRelease.pick(candidates, dates?.newest)
    fun datedOf(other: ArtistExtraSources.Latest?) =
        other?.let { ArtistLatestRelease.Dated(it.releaseDate, ArtistExtraSources.releaseYear(it.item)) }
    val latest: YTItem = when (
        ArtistLatestRelease.newestSource(
            youTube = picked?.let { ArtistLatestRelease.Dated(candidates[it].releaseDate, candidates[it].year) },
            apple = datedOf(appleLatest),
            spotify = datedOf(spotifyLatest),
        )
    ) {
        ArtistLatestRelease.Source.YOUTUBE_MUSIC -> picked?.let { albums[it] }
        ArtistLatestRelease.Source.APPLE_MUSIC -> appleLatest?.item
        ArtistLatestRelease.Source.SPOTIFY -> spotifyLatest?.item
        null -> null
    } ?: return sections
    return (listOf(
        ArtistSection(title = latestTitle, items = listOf(latest), moreEndpoint = null),
    ) + sections).sortedBy { appleArtistSectionRank(it.title) }
}

/**
 * Row 1029 review: what the latest-release card may call [release] («Álbum / Sencillo / EP reciente»), or null for the neutral
 * «Último lanzamiento». A YouTube artist page's `AlbumItem` carries no type (no description, its «Single • 2024» subtitle is not
 * kept), so its title alone would call every single an album — the lie of row 319. The type comes from the artist's OWN shelf the
 * release also sits on ([shelves] / [titles], [skip] = the latest-release section itself): the Albums shelf → album; a «Singles»
 * shelf → single; a mixed «Singles & EP» shelf → EP or single only when the title says it. Anything else (a guest, live or
 * compilation shelf, an Apple / Spotify release built from its songs, not on any shelf) → null.
 */
internal fun artistReleaseCardKind(
    release: YTItem,
    titles: List<String>,
    shelves: List<List<YTItem>>,
    skip: Int,
): AuraContentKind? {
    val shelf = titles.indices.firstOrNull { index ->
        index != skip && shelves.getOrNull(index).orEmpty().any { it.id == release.id }
    } ?: return null
    val title = titles[shelf]
    val album = release as? AlbumItem ?: return null
    return when {
        ArtistExtraSources.isAlbumsShelf(title) -> AuraContentKind.Album
        !ArtistExtraSources.isSinglesShelf(title) -> null
        auraLooksLikeEp(album) -> AuraContentKind.Ep
        auraLooksLikeSingle(album) -> AuraContentKind.Single
        // The shelf names no EP («Singles», «Sencillos»): all it holds are singles.
        !EP_TOKEN_ANY_CASE.containsMatchIn(title) -> AuraContentKind.Single
        else -> null
    }
}

/**
 * The LazyColumn identity of each artist-page shelf: its title, case aside — not its position, so a shelf that arrives late (Apple
 * Music's, «Aparece en», «Último lanzamiento») does not take over the keys, and the place restored on the way back, of the shelves after
 * it. The shelves are already one per title; a repeated title still gets a key of its own.
 */
internal fun artistSectionKeys(titles: List<String>): List<String> {
    val seen = HashSet<String>()
    return titles.mapIndexed { index, title ->
        val base = title.trim().lowercase()
        var key = base
        var suffix = index
        while (!seen.add(key)) key = "$base#${suffix++}"
        key
    }
}

/** «Aparece en» / "Appears on" / "Featuring" — other artists' releases this one only guests on. */
internal fun isArtistGuestSectionTitle(title: String): Boolean {
    val t = title.trim().lowercase()
    return t.contains("aparece") || t.contains("appear") || t.contains("featuring") ||
        t.contains("featured") || t.contains("colabor")
}

/**
 * YouTube Music often injects a "From your library" / "De tu biblioteca" shelf on artist pages.
 * Aura draws [R.string.your_library] from the liked songs after albums/videos, and only that (row 965):
 * YouTube's shelf mirrors the account's library, so it never shows.
 */
private fun isArtistLibrarySectionTitle(
    title: String,
    yourLibrary: String,
    fromYourLibrary: String,
): Boolean {
    val t = title.trim().lowercase()
    if (t.isEmpty()) return false
    if (t == yourLibrary.trim().lowercase()) return true
    if (t == fromYourLibrary.trim().lowercase()) return true
    if (t == "from your library" || t == "your library") return true
    if (t == "de tu biblioteca" || t == "tu biblioteca") return true
    // Loose match: any YTM shelf whose title is clearly the library mirror.
    if (t.contains("biblioteca") && (t.contains("tu") || t.contains("your") || t.startsWith("de "))) {
        return true
    }
    if (t.contains("library") && (t.contains("your") || t.startsWith("from "))) {
        return true
    }
    return false
}

/** "1,2 M suscriptores" / "3,4 M oyentes mensuales" — the two header stats, each behind its setting. */
@Composable
private fun AuraArtistStatChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(
                // Row 1044: BitChord's glass (its StatChip's) in the new design.
                if (auraBitChordChrome()) {
                    Modifier.auraTopControlGlass(AuraShapes.Pill)
                } else {
                    Modifier
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                },
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 15.dp,
            tint = AuraPalette.Teal,
        )
        Text(
            text = text,
            style = AuraType.Chip,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** Row 894: what [BestSourcePolicy] compares of a library song (phone, cloud or online by its id). */
private fun bestSourceCandidate(song: Song) = BestSourcePolicy.Candidate(
    id = song.id,
    title = song.song.title,
    artists = song.artists.map { it.name },
    durationSeconds = song.song.duration,
    lossless = CloudAudioFiles.isLosslessMime(song.format?.mimeType),
)

// Owner 2026-12-21 (fluidity): compiled once, not on every item of every list or shelf.
private val EP_TOKEN_LOWER = Regex("""(^|[^a-z0-9áéíóúüñ])eps?([^a-z0-9áéíóúüñ]|$)""")
private val EP_TOKEN_ANY_CASE = Regex("""(?i)(^|[^\p{L}])eps?([^\p{L}]|$)""")

package iad1tya.echo.music.ui.tv

import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.compose.BackHandler
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import coil3.request.crossfade
import coil3.request.ImageRequest
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import iad1tya.echo.music.models.MediaMetadata
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.navigation.NavController
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.constants.CanvasThumbnailAnimationKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.EnableSpotifyCanvasKey
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.devicesync.RemotePlayback
import iad1tya.echo.music.extensions.toggleRepeatMode
import iad1tya.echo.music.listentogether.RoomRole
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SongModeAvailability
import iad1tya.echo.music.playback.SongModePlanning
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalLyricsInactiveAlpha
import iad1tya.echo.music.ui.component.LocalLyricsInk
import iad1tya.echo.music.ui.component.LocalLyricsTextScale
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberBottomSheetState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraCoverFocus
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSmartMixNowPlaying
import iad1tya.echo.music.ui.newui.PlayerMenuHost
import iad1tya.echo.music.ui.newui.QueueHost
import iad1tya.echo.music.ui.newui.rememberSmartMixSource
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.player.CanvasArtworkPlaybackCache
import iad1tya.echo.music.ui.player.CanvasArtworkPlayer
import iad1tya.echo.music.ui.player.InlineLyricsView
import iad1tya.echo.music.ui.player.KeepScreenOnWhilePlayerExpandedEffect
import iad1tya.echo.music.ui.player.PlayerVideoSurface
import iad1tya.echo.music.ui.player.PlayingSongCover
import iad1tya.echo.music.ui.player.canvasLookupOverNetwork
import iad1tya.echo.music.ui.player.canvasLookupWithoutNetwork
import iad1tya.echo.music.ui.player.canvasStorefront
import iad1tya.echo.music.ui.theme.AppFontFamily
import iad1tya.echo.music.ui.utils.LocalDeviceForm
import iad1tya.echo.music.ui.utils.ShowMediaInfo
import iad1tya.echo.music.ui.utils.tvModalFocusGroup
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.AppForeground
import iad1tya.echo.music.utils.DeviceFormFactor
import iad1tya.echo.music.utils.PrefsBridge
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberPowerSaveMode
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive

/** How far the player rises as it opens (and sinks as it closes), with its fade. */
private val TvPlayerRise = 48.dp

/** D-pad seek step on the focused progress bar. */
internal const val TV_SEEK_STEP_MS = 10_000L

/**
 * The player of the TV shell (the reference's «now playing»), hosted by `MainActivity` in place of the phone's sheet. It reads
 * the SAME [BottomSheetState] (so «play», video mode, PiP and every automatic expand keep working) but draws nothing while
 * the sheet rests collapsed — the top bar's now-playing chip is the way in — and the full-screen player when it opens.
 *
 * The effects the phone player ran for as long as it was composed run here, always (the phone player is not composed on the
 * TV): the automix top-up, the sheet's expanded state mirrored into the service, «keep the screen on» while the player is up
 * and while a video plays — and, on a real television or a box without a touchscreen, while anything plays, on every screen
 * of the shell.
 */
@Composable
internal fun TvPlayerHost(
    state: BottomSheetState,
    navController: NavController,
    playerFocus: FocusRequester,
    topBarFocus: FocusRequester,
    onClosed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val automix by playerConnection.service.automixItems.collectAsState()
    val videoMode by playerConnection.videoMode.collectAsState()

    // Same automix top-up the phone player runs (an effect, never in the composition body).
    LaunchedEffect(canSkipNext, automix) {
        if (!canSkipNext && automix.isNotEmpty() && !playerConnection.service.automixDefersToContinuation()) {
            playerConnection.service.addNextUnheardAutomix()
        }
    }
    // Mirror the sheet's expanded state into the service, exactly as the phone player does.
    DisposableEffect(state.isExpanded) {
        playerConnection.setPlayerSheetExpanded(state.isExpanded)
        AuraCoverFocus.playerExpanded = state.isExpanded
        onDispose {
            playerConnection.setPlayerSheetExpanded(false)
            AuraCoverFocus.playerExpanded = false
        }
    }
    KeepScreenOnWhilePlayerExpandedEffect(
        isExpanded = state.isExpanded,
        isPlaying = isPlaying,
        currentMediaId = mediaMetadata?.id,
    )
    val view = LocalView.current
    val context = LocalContext.current
    val noTouchscreen = remember(context) {
        !context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
    }
    val realTv = LocalDeviceForm.current?.detected == DeviceFormFactor.TV || noTouchscreen
    DisposableEffect(videoMode, isPlaying, realTv) {
        view.keepScreenOn = videoMode && isPlaying || realTv && isPlaying
        onDispose { view.keepScreenOn = false }
    }

    val open by remember(state) { derivedStateOf { !state.isCollapsed && !state.isDismissed } }
    // Closed, the remote goes back to the page's songs or cards, never to the first control of the page.
    val currentOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(state) { snapshotFlow { open }.drop(1).collect { if (!it) currentOnClosed() } }
    if (open) {
        BackHandler { state.collapseSoft() }
        TvNowPlaying(
            state = state,
            navController = navController,
            playerFocus = playerFocus,
            topBarFocus = topBarFocus,
            modifier = modifier.graphicsLayer {
                // Draw-phase read: the open/close fade (and Spotify's short rise) never recomposes the player per frame.
                val progress = state.progress.coerceIn(0f, 1f)
                alpha = progress
                translationY = (1f - progress) * TvPlayerRise.toPx()
            },
        )
    }
}

@Composable
private fun TvNowPlaying(
    state: BottomSheetState,
    navController: NavController,
    playerFocus: FocusRequester,
    topBarFocus: FocusRequester,
    modifier: Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val playbackState by playerConnection.playbackState.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()
    val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val isMuted by playerConnection.isMuted.collectAsState()
    val videoMode by playerConnection.videoMode.collectAsState()
    val videoUrl by playerConnection.videoUrl.collectAsState()
    val songBlockedIds by SongModeAvailability.blocked.collectAsState()
    val disliked by playerConnection.currentSongDisliked.collectAsState()

    val listenTogetherManager = LocalListenTogetherManager.current
    val roleState = listenTogetherManager?.role?.collectAsState(initial = RoomRole.NONE)
    val isGuest = (roleState?.value ?: RoomRole.NONE) == RoomRole.GUEST

    // Cast and «another of my devices is playing» (row 537): the same flows and the same orders as the phone player.
    val castHandler = remember(playerConnection) { runCatching { playerConnection.service.castConnectionHandler }.getOrNull() }
    val castingReal by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castPositionReal by castHandler?.castPosition?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val castDurationReal by castHandler?.castDuration?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val castIsPlayingReal by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }
    val remoteTarget by RemotePlayback.target.collectAsState()
    val remoteActive = remoteTarget != null
    val remotePosition by RemotePlayback.position.collectAsState()
    val remoteDuration by RemotePlayback.duration.collectAsState()
    val remotePlaying by RemotePlayback.playing.collectAsState()
    val isCasting = castingReal || remoteActive
    val castPosition = if (remoteActive) remotePosition else castPositionReal
    val castDuration = if (remoteActive) remoteDuration else castDurationReal
    val castIsPlaying = if (remoteActive) remotePlaying else castIsPlayingReal
    val effectiveIsPlaying = if (isCasting) castIsPlaying else isPlaying

    // Shuffle with the no-repeat memory question, the same prompt the phone player asks.
    val queueWindows by playerConnection.queueWindows.collectAsState()
    val shuffleContextId = remember(queueWindows) { playerConnection.shuffleContextId }
    val shuffleQueueIds = remember(queueWindows) { queueWindows.mapNotNull { it.mediaItem.metadata?.id } }
    val shufflePlayedIds = rememberPlayedShuffleSet(shuffleContextId)
    val smartMixSource = rememberSmartMixSource(queueWindows)
    val onShuffleWithMemory = rememberShuffleMemoryPrompt(
        contextId = shuffleContextId,
        playedCount = shuffleQueueIds.count { it in shufflePlayedIds },
        totalCount = shuffleQueueIds.size,
    ) { resetMemory ->
        // A smart mix's suggestions leave first: shuffled, they would be counted as the list's own.
        SmartMix.removeSuggestions(playerConnection.player, smartMixSource?.songIds)
        playerConnection.shuffleLiveQueue(resetMemory)
    }
    val scope = rememberCoroutineScope()
    val openArtist = iad1tya.echo.music.ui.newui.rememberOpenArtist(navController)

    // Position: ticked by time only while this screen is up, playing and the app is on screen (rule 7); every second in
    // «Modo alto rendimiento», as the Aura player does (row 334). Written here, read ONLY by the progress bar (through the
    // providers below), so a tick recomposes the bar and its two times, never the whole player.
    val highPerfMode by rememberPreference(HighPerformanceModeKey, false)
    val positionState = remember { mutableLongStateOf(playerConnection.player.currentPosition) }
    val durationState = remember { mutableLongStateOf(playerConnection.player.duration) }
    val appInForeground = rememberIsAppInForeground()
    LaunchedEffect(isPlaying, isCasting, highPerfMode, appInForeground) {
        if (!isCasting && isPlaying && appInForeground) {
            while (isActive) {
                positionState.longValue = playerConnection.player.currentPosition
                durationState.longValue = playerConnection.player.duration
                delay(if (highPerfMode) 1000L else 500L)
            }
        }
    }
    LaunchedEffect(playbackState, mediaMetadata?.id) {
        if (!isCasting) {
            positionState.longValue = playerConnection.player.currentPosition
            durationState.longValue = playerConnection.player.duration
        }
    }
    LaunchedEffect(isCasting, castPosition, castDuration) {
        if (isCasting) {
            positionState.longValue = castPosition
            if (castDuration > 0) durationState.longValue = castDuration
        }
    }
    val positionProvider: () -> Long = { positionState.longValue }
    val durationProvider: () -> Long = { durationState.longValue.let { if (it == C.TIME_UNSET) 0L else it } }
    fun seekTo(ms: Long) {
        ActionLog.tap(ActionId.PLR_SEEK)
        val target = ms.coerceIn(0L, durationProvider().coerceAtLeast(0L))
        when {
            remoteActive -> RemotePlayback.seekTo(target)
            castingReal -> castHandler?.seekTo(target)
            else -> playerConnection.player.seekTo(target)
        }
        positionState.longValue = target
    }

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    // «Información»: the artist panel of Spotify on TV ([TvArtistInfoPanel]), over the player until Back.
    var infoOpen by rememberSaveable { mutableStateOf(false) }
    var djOpen by remember { mutableStateOf(false) } // row 2376
    val djTransition by rememberPreference(iad1tya.echo.music.constants.CrossfadeDjTransitionKey, false)
    val djProSaved by rememberPreference(iad1tya.echo.music.constants.CrossfadeDjProKey, false)
    val djPro = djProSaved && iad1tya.echo.music.constants.DJ_PRO_OFFERED // row 2399
    val showVideo = videoMode && !videoUrl.isNullOrEmpty()
    // Until the video's first frame (the phone player's rule, row 148) the photo stays over the picture: turning video on, or
    // the next video of a list, never shows black or the last frame frozen. A warm decoder may have drawn before the listener.
    var videoFrameShown by remember(videoUrl) { mutableStateOf(false) }
    DisposableEffect(playerConnection.player, videoUrl) {
        val p = playerConnection.player
        videoFrameShown = p.videoSize.width > 0
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                videoFrameShown = true
            }
            // media3 reports an unknown (0) size when the video renderer stops: the next track plays as audio while its video loads.
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoFrameShown = videoSize.width > 0
            }
        }
        p.addListener(listener)
        onDispose { p.removeListener(listener) }
    }
    // The video is on its way — resolving, or buffering before its first frame: the phone's spinner over the photo (Thumbnail).
    // Never while the sound plays on with no picture to wait for, so it cannot spin on its own for the whole song.
    val videoLoading = videoMode && !isCasting &&
        (!showVideo || !videoFrameShown && playbackState == Player.STATE_BUFFERING)
    // One surface at a time: a video closes the lyrics (as the phone player does).
    LaunchedEffect(showVideo) { if (showVideo) showLyrics = false }
    if (showLyrics) BackHandler { showLyrics = false }
    // Row 1675: opening the lyrics of the playing song is a soft like.
    var lyricsOpenSeen by remember { mutableStateOf(showLyrics) }
    LaunchedEffect(showLyrics) {
        // Review: only the moment the user opens them — not the lyrics left open when the screen is rebuilt.
        if (showLyrics && !lyricsOpenSeen) mediaMetadata?.let { m ->
            iad1tya.echo.music.reco.SoftLikeLog.record(
                context, m.id, iad1tya.echo.music.reco.SoftLikeLog.Source.LYRICS, m.artists.firstOrNull()?.id, m.artists.firstOrNull()?.name,
            )
        }
        lyricsOpenSeen = showLyrics
    }

    // Owner 2026-12-08: the video's chrome fades out after TvVideoChrome.HIDE_AFTER_MS without a key (TvVideoChrome). One wait per
    // key press, nothing polled; with anything over the video, paused, or the player closing, it shows at once.
    val touchscreen = remember(context) {
        context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)
    }
    val chromeArmed = tvVideoChromeArmed(
        videoShown = showVideo && videoFrameShown,
        playing = effectiveIsPlaying,
        playerOpen = state.isExpanded,
        overlayOpen = showLyrics || queueOpen || infoOpen || djOpen || menuState.isVisible || bottomSheetPageState.isVisible ||
            TvVideoChrome.shellOverlayOpen,
        touchscreen = touchscreen,
    )
    LaunchedEffect(chromeArmed) {
        if (!chromeArmed) {
            TvVideoChrome.hidden = false
            return@LaunchedEffect
        }
        snapshotFlow { TvVideoChrome.presses.intValue }.collectLatest {
            delay(TvVideoChrome.HIDE_AFTER_MS)
            TvVideoChrome.hidden = true
        }
    }
    DisposableEffect(Unit) { onDispose { TvVideoChrome.reset() } }
    if (TvVideoChrome.hidden) BackHandler { TvVideoChrome.show() }
    val chromeAlpha = animateFloatAsState(if (TvVideoChrome.hidden) 0f else 1f, tween(TV_VIDEO_CHROME_FADE_MS), label = "tvVideoChrome")

    // The ground (Spotify on TV, owner 2026-12-03: «no quiero el color, quiero la portada del artista»): the ARTIST's photo
    // full-bleed behind the player, the song's cover when the artist has none.
    val artistPhoto = rememberTvArtistPhoto(mediaMetadata?.artists?.firstOrNull()?.id)
    val backdropUrl = artistPhoto ?: PlayingSongCover.of(mediaMetadata)
    // Spotify's Canvas (owner 2026-12-05: «mira cómo actúa Spotify con los fondos y sus animaciones Canvas»): the song's short
    // loop full-bleed over the photo while the player is up, found by the phone player's own lookups and behind its own switch
    // and gates («Canvas (lienzo)», heat, battery saver; see below for «Modo alto rendimiento»). Never in video
    // mode, under the lyrics, «Información» or the queue (all of them cover it), nor while casting; never on Inicio (a second
    // video decoder there would heat the TV for a background). Row 987: nor with «Ahorro de datos» on (the album page's rule).
    // Owner 2026-12-06 («que salga en la TV siempre»): on the TV «Modo alto rendimiento» does not turn it off — as video mode
    // on TV/car — so the switch itself, heat and battery saver decide (App.applyTvCanvasOnV1 turns the switch on once on TVs).
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val canvasSwitch by rememberPreference(CanvasThumbnailAnimationKey, false)
    val canvasAllowed = canvasSwitch && !rememberDeviceThrottle() && !rememberPowerSaveMode()
    val canvasWanted = canvasAllowed && !videoMode && !showLyrics && !infoOpen && !queueOpen && !isCasting && !dataSaver
    val canvasStorefront = remember { canvasStorefront() }
    val spotifyCanvas by rememberPreference(EnableSpotifyCanvasKey, false)
    var canvas by remember(mediaMetadata?.id) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(mediaMetadata?.id, canvasWanted) {
        if (!canvasWanted) return@LaunchedEffect
        val id = mediaMetadata?.id ?: return@LaunchedEffect
        playerConnection.playbackState.first { it == Player.STATE_READY }
        val item = playerConnection.player.currentMediaItem?.takeIf { it.mediaId == id } ?: return@LaunchedEffect
        canvas = CanvasArtworkPlaybackCache.get(id)
            ?: canvasLookupWithoutNetwork(item, context.applicationContext).let { cheap ->
                cheap.artwork ?: run {
                    AppForeground.visible.first { it }
                    canvasLookupOverNetwork(item, context.applicationContext, canvasStorefront, spotifyCanvas, true, cheap)
                }
            }
    }

    // The play button gets the remote when the player opens (bounded, only at entry).
    LaunchedEffect(Unit) {
        snapshotFlow { state.isExpanded }.first { it }
        repeat(20) {
            if (tvRequestFocus(playerFocus)) return@LaunchedEffect
            delay(50)
        }
    }

    val meta = mediaMetadata
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(TvColors.Ground)
            .tvVideoChromeKeys(),
    ) {
        val maxH = maxHeight
        if (!showVideo) TvPlayerBackdrop(url = backdropUrl)
        canvas?.takeIf { canvasWanted }?.let { TvPlayerCanvas(it, playing = isPlaying) }
        if (showVideo) {
            PlayerVideoSurface(
                playerConnection = playerConnection,
                modifier = Modifier.fillMaxSize(),
                fillCrop = true,
                videoUrl = videoUrl,
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = chromeAlpha.value }
                    .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))),
            )
            if (!videoFrameShown) TvPlayerBackdrop(url = backdropUrl)
        }
        // Over the photo and over the video alike: «Letra» can be opened while the video plays.
        if (showLyrics) Box(Modifier.fillMaxSize().background(TvColors.Ground.copy(alpha = TV_LYRICS_VEIL_ALPHA)))

        Column(
            modifier = Modifier
                .fillMaxSize()
                // Owner 2026-12-08: faded out with the video's chrome, never removed (the focus stays on its button).
                .graphicsLayer { alpha = chromeAlpha.value }
                .padding(top = TvTopBarHeight, start = TvSpacing.Edge, end = TvSpacing.Edge, bottom = TvSpacing.Edge)
                // The player is the only thing the remote can walk inside while it is up; Up from its top leaves for the
                // top bar (the screen under the player never takes the focus, see `tvBlockFocusWhile`).
                .focusProperties {
                    onExit = {
                        if (requestedFocusDirection == FocusDirection.Up) {
                            cancelFocusChange()
                            runCatching { topBarFocus.requestFocus() }
                        }
                    }
                }
                .focusGroup(),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (showLyrics && meta != null) {
                    // White, bigger, and the lines not being sung brighter than on the phone (row 935).
                    CompositionLocalProvider(
                        LocalLyricsInk provides TvColors.OnGround,
                        LocalLyricsInactiveAlpha provides TV_LYRICS_INACTIVE_ALPHA,
                        LocalLyricsTextScale provides TV_LYRICS_TEXT_SCALE,
                    ) {
                        InlineLyricsView(
                            mediaMetadata = meta,
                            showLyrics = true,
                            positionProvider = { if (isCasting) castPosition else null },
                        )
                    }
                }
                if (videoLoading && !showLyrics) {
                    CircularProgressIndicator(color = TvColors.OnGround, modifier = Modifier.align(Alignment.Center))
                }
            }
            if (meta == null) return@Column

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                AuraCover(
                    thumbnailUrl = PlayingSongCover.of(meta),
                    size = TvPlayerCoverSize,
                    seed = meta.id,
                    shape = RoundedCornerShape(6.dp),
                    decodeTo = TV_CARD_DECODE_PX,
                    brandWhenMissing = true,
                )
                Spacer(Modifier.width(24.dp))
                Column(Modifier.weight(1f)) {
                    TvFitText(
                        text = meta.title,
                        style = TvType.PlayerTitle,
                        lines = 2,
                    )
                    TvFitText(
                        text = meta.artists.joinToString { it.name },
                        style = TvType.PlayerArtist,
                    )
                    // «Mezcla inteligente»: the playing song is a suggestion not yet in the list.
                    val mixSource = smartMixSource
                    if (mixSource != null && mixSource.isPending(meta) && !isGuest) {
                        AuraSmartMixNowPlaying(
                            source = mixSource,
                            meta = meta,
                            scope = scope,
                            tv = true,
                            modifier = Modifier.padding(top = 12.dp),
                            onBeforeLeave = { tvRequestFocus(playerFocus) },
                        )
                    }
                }
                Spacer(Modifier.width(24.dp))
                // «No me gusta» lives on the phone player's surface only (its menu does not repeat it), so the TV keeps it here.
                TvCircleButton(
                    icon = AuraIcons.ThumbDown,
                    contentDescription = stringResource(R.string.action_dislike),
                    active = disliked,
                    onClick = { ActionLog.tap(ActionId.PLR_DISLIKE); playerConnection.toggleDislikeCurrentSong() },
                )
                Spacer(Modifier.width(12.dp))
                val liked = currentSong?.song?.liked == true
                TvPillButton(
                    text = stringResource(if (liked) R.string.saved else R.string.save),
                    icon = if (liked) AuraIcons.Check else AuraIcons.Plus,
                    active = liked,
                    onClick = { ActionLog.tap(ActionId.PLR_LIKE); playerConnection.toggleLike() },
                )
            }

            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TvPlayButton(
                    playing = if (isGuest) !isMuted else effectiveIsPlaying,
                    contentDescription = when {
                        isGuest -> stringResource(if (isMuted) R.string.unmute else R.string.mute)
                        effectiveIsPlaying -> stringResource(R.string.pause)
                        else -> stringResource(R.string.play)
                    },
                    playIcon = AuraIcons.Play,
                    pauseIcon = AuraIcons.Pause,
                    modifier = Modifier.focusRequester(playerFocus),
                    onClick = {
                        ActionLog.tap(ActionId.PLR_PLAY)
                        // The phone player's four branches: guest = mute, casting = the other device, ENDED = restart.
                        when {
                            isGuest -> playerConnection.toggleMute()
                            isCasting -> if (castIsPlaying) {
                                if (remoteActive) RemotePlayback.pause() else castHandler?.pause()
                            } else {
                                if (remoteActive) RemotePlayback.play() else castHandler?.play()
                            }
                            playbackState == Player.STATE_ENDED -> {
                                playerConnection.player.seekTo(0, 0)
                                playerConnection.player.playWhenReady = true
                            }
                            else -> playerConnection.togglePlayPause()
                        }
                    },
                )
                Spacer(Modifier.width(18.dp))
                TvProgressBar(
                    positionMs = positionProvider,
                    durationMs = durationProvider,
                    enabled = !isGuest,
                    onSeek = ::seekTo,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TvCircleButton(
                    icon = AuraIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.previous),
                    enabled = canSkipPrevious && !isGuest,
                    onClick = { ActionLog.tap(ActionId.PLR_PREV); playerConnection.seekToPrevious() },
                )
                TvCircleButton(
                    icon = AuraIcons.SkipNext,
                    contentDescription = stringResource(R.string.next),
                    enabled = canSkipNext && !isGuest,
                    onClick = { ActionLog.tap(ActionId.PLR_NEXT); playerConnection.seekToNext() },
                )
                TvCircleButton(
                    icon = AuraIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle),
                    active = shuffleModeEnabled && !isGuest,
                    onClick = {
                        ActionLog.tap(ActionId.PLR_SHUFFLE)
                        when {
                            isGuest -> iad1tya.echo.music.listentogether.explainGuestShuffleLocked(context)
                            shuffleModeEnabled -> playerConnection.player.shuffleModeEnabled = false
                            else -> onShuffleWithMemory()
                        }
                    },
                )
                TvCircleButton(
                    icon = AuraIcons.Repeat,
                    contentDescription = stringResource(R.string.repeat),
                    active = repeatMode != Player.REPEAT_MODE_OFF,
                    onClick = { ActionLog.tap(ActionId.PLR_REPEAT); playerConnection.player.toggleRepeatMode() },
                    badge = if (repeatMode == Player.REPEAT_MODE_ONE) {
                        {
                            Text(
                                text = "1",
                                style = TvType.Time.copy(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold),
                                color = AuraPalette.Teal,
                                modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 9.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
                Spacer(Modifier.weight(1f))
                TvDjButton(transition = djTransition || djProSaved, pro = djPro, onClick = { ActionLog.tap(ActionId.TV_PLR_DJ); djOpen = true }) // row 2376
                TvPillButton(
                    text = stringResource(R.string.lyrics),
                    icon = AuraIcons.Lyrics,
                    active = showLyrics,
                    onClick = { ActionLog.tap(ActionId.TV_PLR_LYRICS); showLyrics = !showLyrics },
                )
                TvPillButton(
                    text = stringResource(R.string.queue),
                    icon = AuraIcons.Queue,
                    onClick = { ActionLog.tap(ActionId.TV_PLR_QUEUE); queueOpen = true },
                )
                // «Vídeo» on the same terms as the phone player's chip; in video it switches back to the song.
                val hasVideo = (meta.hasCompatibleVideo &&
                    SongModePlanning.offerSongOption(videoMode, meta.isVideoSong, meta.id in songBlockedIds)) ||
                    !meta.podcastVideoUrl.isNullOrEmpty()
                if (hasVideo) {
                    TvPillButton(
                        text = stringResource(if (videoMode) R.string.music else R.string.video),
                        icon = if (videoMode) AuraIcons.Music else AuraIcons.Video,
                        active = videoMode,
                        onClick = { ActionLog.tap(ActionId.PLR_VIDEO); playerConnection.toggleVideoMode() },
                    )
                }
                TvPillButton(
                    text = stringResource(R.string.information),
                    icon = AuraIcons.Artist,
                    onClick = { ActionLog.tap(ActionId.TV_PLR_INFO); infoOpen = true },
                )
                // Everything else the phone player and its menu offer (sleep timer, equalizer, speed, add to a list,
                // download, share, «Ir a» artist / album, ambient mode, audio output…): the SAME merged menu.
                TvCircleButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = {
                        ActionLog.tap(ActionId.TV_PLR_MORE)
                        menuState.show {
                            PlayerMenuHost(
                                mediaMetadata = meta,
                                navController = navController,
                                playerBottomSheetState = state,
                                onShowDetailsDialog = {
                                    menuState.dismiss()
                                    bottomSheetPageState.show { ShowMediaInfo(meta.id) }
                                },
                                onDismiss = menuState::dismiss,
                            )
                        }
                    },
                )
            }
        }

        if (showVideo && meta != null) {
            TvVideoTitleCard(
                meta = meta,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer { alpha = 1f - chromeAlpha.value },
            )
        }

        if (djOpen) TvDjMenu(onDismiss = { djOpen = false })

        if (infoOpen && meta != null) {
            TvArtistInfoPanel(
                meta = meta,
                onClose = { infoOpen = false },
                onGoToArtist = { id ->
                    infoOpen = false
                    openArtist(id) { state.collapseSoft() }
                },
                // The song's format sheet the button opened before (nothing is lost).
                onSongDetails = { bottomSheetPageState.show { ShowMediaInfo(meta.id) } },
            )
        }

        // «Fila de reproducción»: the phone's queue sheet (reorder, remove, radio, lyrics, its own menu), opened over the
        // player and gone again once it closes, so its hidden bar never takes the remote.
        if (queueOpen) {
            val queueState = rememberBottomSheetState(
                dismissedBound = 0.dp,
                expandedBound = maxH,
                collapsedBound = 0.dp,
            )
            LaunchedEffect(queueState) {
                queueState.expandSoft()
                // Closed once the sheet is back down after it started to rise — whether it reached the top first or a Back
                // turned it round mid-way (the opening animation never has to finish).
                snapshotFlow { queueState.isCollapsed }.first { !it }
                snapshotFlow { queueState.isCollapsed }.first { it }
                queueOpen = false
            }
            QueueHost(
                state = queueState,
                // Modal for the remote: the focus goes into the queue and the D-pad stays there until Back closes it.
                modifier = Modifier.tvModalFocusGroup(),
                playerBottomSheetState = state,
                navController = navController,
                background = TvColors.Ground,
                onBackgroundColor = TvColors.OnGround,
                textBackgroundColor = TvColors.OnGround,
                textButtonColor = TvColors.OnGround,
                iconButtonColor = AuraPalette.OnAccent,
                pureBlack = false,
                showInlineLyrics = showLyrics,
                onToggleLyrics = { showLyrics = !showLyrics },
                onMore = {
                    menuState.show {
                        PlayerMenuHost(
                            mediaMetadata = meta,
                            navController = navController,
                            playerBottomSheetState = state,
                            onShowDetailsDialog = {
                                meta?.id?.let { id ->
                                    menuState.dismiss()
                                    bottomSheetPageState.show { ShowMediaInfo(id) }
                                }
                            },
                            onDismiss = menuState::dismiss,
                        )
                    }
                },
            )
        }
    }
}

/**
 * The player's ground: [url] (the artist's photo, else the cover) full-bleed, a plain decoded image — never a blur — under two
 * flat gradients that keep the white text legible (darker at the bottom, where the controls are, and towards the left, where
 * the title is), crossfaded over [TV_BACKDROP_FADE_MS] once per change. Decoded at a 16:9 size, enough for a full-screen
 * background on a TV and no more.
 */
@Composable
private fun TvPlayerBackdrop(url: String?) {
    val context = LocalContext.current
    Crossfade(
        targetState = url,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvPlayerBackdrop",
        modifier = Modifier.fillMaxSize(),
    ) { shown ->
        if (shown != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(tvScreenPicture(shown))
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    TvPlayerScrims()
}

/**
 * Seamless scrims (eased stops, the ground at zero alpha for «transparent»): the top keeps the bar legible, the bottom the
 * controls, the left the title. Over the photo, and over the song's Canvas ([TvPlayerCanvas]).
 */
@Composable
private fun TvPlayerScrims() {
    val shade = TvColors.Ground
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    *(
                        tvEasedStops(0f, 0.3f, shade.copy(alpha = 0.6f), shade.copy(alpha = 0.1f)) +
                            tvEasedStops(0.45f, 1f, shade.copy(alpha = 0.1f), shade.copy(alpha = 0.9f))
                        ).toTypedArray(),
                ),
            ),
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(*tvEasedStops(0f, 0.6f, shade.copy(alpha = 0.5f), TvGroundClear).toTypedArray())),
    )
}

/**
 * What plays, at the bottom left of a video once its controls have faded out (owner 2026-12-24, with a photo: «a donde quiero que
 * salga el título solo cuando uno esté reproduciendo video»; 2026-12-26: «discreto, más pequeño, más abajo y más pegado a la
 * izquierda», design «Portada pequeña»): a small cover, the title and the artist in the corner, no box, over a soft shade. The
 * title is never cut: a long one takes another line. Only drawn: it never takes the remote, and the screen reader has the
 * player's own title.
 */
@Composable
private fun TvVideoTitleCard(meta: MediaMetadata, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = modifier
            .clearAndSetSemantics { }
            .width(TvVideoTitleShadeWidth)
            .heightIn(min = TvVideoTitleShadeHeight)
            .drawWithCache {
                // A quarter of an ellipse from the corner: a circle as wide as the box, flattened to its height.
                val corner = Offset(0f, size.height)
                val shade = Brush.radialGradient(
                    0f to Color.Black.copy(alpha = 0.72f),
                    0.63f to Color.Black.copy(alpha = 0.35f),
                    1f to Color.Transparent,
                    center = corner,
                    radius = size.width,
                )
                onDrawBehind {
                    scale(scaleX = 1f, scaleY = size.height / size.width, pivot = corner) {
                        drawRect(shade, topLeft = Offset(0f, size.height - size.width), size = Size(size.width, size.width))
                    }
                }
            }
            .padding(start = 20.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.widthIn(max = TvVideoTitleCardWidth)) {
            AuraCover(
                thumbnailUrl = PlayingSongCover.of(meta),
                size = 34.dp,
                seed = meta.id,
                shape = RoundedCornerShape(6.dp),
                decodeTo = TV_CARD_DECODE_PX,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(meta.title, style = TvType.VideoTitle, color = TvColors.OnGround)
                Text(
                    text = meta.artists.joinToString { it.name },
                    style = TvType.VideoArtist,
                    color = TvColors.OnGround.copy(alpha = 0.75f),
                )
            }
        }
    }
}

/** The widest the video's title gets before it takes another line, and the shade behind it (owner's choice of 2026-12-26). */
private val TvVideoTitleCardWidth = 320.dp
private val TvVideoTitleShadeWidth = 520.dp
private val TvVideoTitleShadeHeight = 150.dp

/** How long the video's chrome takes to fade out or back in (TvVideoChrome). */
private const val TV_VIDEO_CHROME_FADE_MS = 400

/** Pixels asked for the player's full-screen background: 16:9, as the TV. */
internal const val TV_PLAYER_BACKDROP_WIDTH_PX = 1920
internal const val TV_PLAYER_BACKDROP_HEIGHT_PX = 1080

/** Row 2380: a photo behind the whole screen, as large as the screen (it was stretched from 800 px on a TV). */
internal fun tvScreenPicture(url: String): String {
    if (PrefsBridge.peek(DataSaverEnabledKey) == true) return url.resize(TV_PLAYER_BACKDROP_WIDTH_PX, TV_PLAYER_BACKDROP_HEIGHT_PX)
    val square = "=w$TV_PLAYER_BACKDROP_WIDTH_PX-h$TV_PLAYER_BACKDROP_WIDTH_PX-"
    return url.resizePlayerCover(TV_PLAYER_BACKDROP_WIDTH_PX).replace(square, "=w$TV_PLAYER_BACKDROP_WIDTH_PX-h$TV_PLAYER_BACKDROP_HEIGHT_PX-")
}

/**
 * The song's Canvas full-bleed over the photo: [CanvasArtworkPlayer] (muted, paused with the music and off screen, fades in on
 * its first frame), and from that frame the player's scrims over it, so the white text stays legible on any loop. Until then —
 * or if the loop never plays — the photo keeps its own scrims only.
 */
@Composable
private fun TvPlayerCanvas(artwork: CanvasArtwork, playing: Boolean) {
    var ready by remember(artwork) { mutableStateOf(false) }
    val scrims = animateFloatAsState(if (ready) 1f else 0f, tween(TV_BACKDROP_FADE_MS), label = "tvCanvasScrims")
    CanvasArtworkPlayer(
        primaryUrl = artwork.animated,
        fallbackUrl = artwork.videoUrl,
        isPlaying = playing,
        modifier = Modifier.fillMaxSize(),
        onFirstFrame = { ready = true },
    )
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = scrims.value }) { TvPlayerScrims() }
}

/**
 * The full-width progress bar with the elapsed time under its start and «-remaining» under its end. It takes the remote:
 * focused, ← / → seek [TV_SEEK_STEP_MS] back or forward.
 */
@Composable
private fun TvProgressBar(
    positionMs: () -> Long,
    durationMs: () -> Long,
    enabled: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val position = positionMs()
    val duration = durationMs()
    val fraction = tvProgressFraction(position, duration)
    Column(modifier = modifier) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .onPreviewKeyEvent { event ->
                    if (!enabled || durationMs() <= 0L || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> { onSeek(positionMs() - TV_SEEK_STEP_MS); true }
                        Key.DirectionRight -> { onSeek(positionMs() + TV_SEEK_STEP_MS); true }
                        else -> false
                    }
                }
                .focusable(enabled = enabled, interactionSource = interaction),
        ) {
            val track = if (focused) 6.dp else 4.dp
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(track)
                    .clip(RoundedCornerShape(50))
                    .background(TvColors.OnGround.copy(alpha = 0.25f)),
            )
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(track)
                    .clip(RoundedCornerShape(50))
                    .background(if (focused) TvColors.OnGround else AuraPalette.Teal),
            )
            if (focused) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(Modifier.size(16.dp).clip(CircleShape).background(TvColors.OnGround))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(makeTimeString(position), style = TvType.Time, color = TvColors.OnGroundMuted)
            Spacer(Modifier.weight(1f))
            Text("-" + makeTimeString(tvRemainingMs(position, duration)), style = TvType.Time, color = TvColors.OnGroundMuted)
        }
    }
}

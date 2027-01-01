package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.utils.searchRouteArg
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeSource
import android.content.res.Configuration
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalIsInPipMode
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.EnableLyricsThumbnailPlayPauseKey
import iad1tya.echo.music.constants.ExportedFileUrisKey
import iad1tya.echo.music.constants.ExportedSongIdsKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import iad1tya.echo.music.constants.ExportingSongIdsKey
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.PlayerBackgroundStyle
import iad1tya.echo.music.constants.PlayerBackgroundStyleKey
import iad1tya.echo.music.constants.PlayerButtonsStyle
import iad1tya.echo.music.constants.QueuePeekHeight
import iad1tya.echo.music.constants.SafeVolumeEnabledKey
import iad1tya.echo.music.constants.ShowCodecOnPlayerKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.extensions.SwipeGesture
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.extensions.toggleRepeatMode
import iad1tya.echo.music.listentogether.RoomRole
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.rememberResolvedAlbum
import iad1tya.echo.music.playback.AudioExportService
import iad1tya.echo.music.playback.PendingDeferredDownloads
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SongModeAvailability
import iad1tya.echo.music.playback.SongModePlanning
import iad1tya.echo.music.playback.VideoModePlanning
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.playback.removeSongDownloads
import iad1tya.echo.music.playback.videoDownloadMediaId
import iad1tya.echo.music.ui.component.BottomSheet
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.component.BottomSheetVisuals
import iad1tya.echo.music.ui.component.CAST_TOUCH_TARGET
import iad1tya.echo.music.devicesync.RemotePlayback
import iad1tya.echo.music.ui.component.CastButton
import iad1tya.echo.music.ui.component.rememberCastPickerOpener
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.ListDialog
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.PlayerProgressSlider
import iad1tya.echo.music.ui.component.rememberBottomSheetState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.player.CanvasArtworkPlaybackCache
import iad1tya.echo.music.ui.player.rememberCanvasAnimationEnabled
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.player.InlineLyricsView
import iad1tya.echo.music.ui.player.PlayerVideoSurface
import iad1tya.echo.music.ui.player.Thumbnail
import iad1tya.echo.music.ui.player.ThumbnailHost
import iad1tya.echo.music.ui.player.TIDAL_COVER_SHADOW_ROOM
import iad1tya.echo.music.ui.player.tidalCoverLift
import iad1tya.echo.music.ui.player.HideStatusBarOnFullscreenEffect
import iad1tya.echo.music.ui.player.KeepScreenOnWhilePlayerExpandedEffect
import iad1tya.echo.music.ui.player.rememberPlayerButtonColors
import iad1tya.echo.music.ui.player.rememberPlayerButtonsStyle
import iad1tya.echo.music.ui.player.rememberSwipeLyricsEnabled
import iad1tya.echo.music.ui.player.swipeLyricsGestureArmed
import iad1tya.echo.music.ui.player.swipeLyricsToChangeSong
import iad1tya.echo.music.ui.screens.equalizer.axion.AxionEqViewModel
import iad1tya.echo.music.ui.utils.ShowMediaInfo
import iad1tya.echo.music.ui.utils.ShowOffsetDialog
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.rememberIsWideShell
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.exportedFileUriExists
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.parseExportedFileUriMap
import iad1tya.echo.music.utils.shareSong
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.needsOnlineBrowseResolution
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveOnlineAlbumBrowseId
import iad1tya.echo.music.utils.resolveOnlineArtistBrowseId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.net.URLEncoder
import kotlin.math.roundToInt

/**
 * # "Interfaz nueva" — Reproductor
 *
 * The player, composed through [BottomSheetPlayerHost]. The classic player shapes it once stood beside
 * were deleted (audit D-002 and the classic-interface removal of 2026-12-02).
 *
 * ## What this file is and is not
 * It is **presentation only**. Every action below routes through the SAME `PlayerConnection` /
 * `DownloadService` / `navController` calls the classic player used — there is one copy of the
 * behaviour, so one place to fix a bug.
 *
 * ## NOTHING DELEGATES ANY MORE — the wide shape is here
 * This file used to hand `isLandscape || isWideLayout` straight to `BottomSheetPlayer` (the classic player, deleted in audit D-002). That is the
 * complaint this round answers: *"al girar el móvil, el diseño nuevo desaparece"*. Rotating a phone
 * tore down this entire subtree and put the classic sheet — with the classic `MiniPlayer` and its
 * Liquid-Glass pill — on screen mid-song, and TV / car / tablet never saw the redesign at all.
 *
 * Video mode had already come back from that list for the same reason (a canvas dragged the classic
 * shape in during PORTRAIT playback). Now the rest follows.
 *
 * **There is exactly ONE body.** [AuraPlayerShape] reads every flow, every preference and every effect
 * once, declares the header / artwork / controls as three local content blocks, and then only chooses
 * how to ARRANGE them:
 *
 * | window | arrangement |
 * |---|---|
 * | vertical | one column — cabecera, portada, controles, barra del motor (byte for byte what ships) |
 * | ancho (`>= 600 dp`) y sin letra | three parts — COLA VIVA on the left ([AuraWideQueuePane]), then the now-playing pane: cabecera, portada, controles, barra del motor |
 * | ancho con la LETRA abierta, o apaisado bajo 600 dp | two panes — letra/portada on the left, cabecera + controles + barra del motor on the right |
 * | apaisado REAL + vídeo | fullscreen video with auto-hiding transport ([AuraImmersiveVideo], §2.8) |
 *
 * Because it is one body, rotating cannot restart, reseek or rebuild anything: no effect is keyed on
 * the orientation, the `BottomSheetState` is hoisted by the caller, and `showInlineLyrics` /
 * `isFullScreen` are `rememberSaveable`. Only the arrangement changes.
 *
 * ## Distinción `isLandscape` vs `isWideLayout` (deliberada, no colapsada)
 * They are different questions and the project keeps them apart on purpose (`ui/utils/TvUi.kt`):
 *  · `isWideLayout` is *"is this WINDOW at least 600 dp wide"* — REACTIVE, from the real current
 *    window, so folding a foldable or entering split-screen flips it live. A phone in LANDSCAPE is
 *    ~900 dp wide, so it is wide: that is not an accident, it is the same rule the classic wide player
 *    uses (Player.kt:3020), and it is why a rotated phone gets the queue column too.
 *  · `isLandscape` is only the orientation, and it is what routes VIDEO — the classic player is
 *    explicit that video must pick its path by real orientation and never by width (Player.kt:2747).
 *    It also keeps the two-pane shape alive for a landscape window UNDER 600 dp (split-screen,
 *    free-form), which is wide-ish but has no room for three parts.
 *  · Neither of them is [rememberIsTvOrCar], which is a question about the INPUT DEVICE (a remote).
 *    That one, and only that one, lights the D-pad focus ring.
 *
 * Width is not the whole layout question either: the now-playing pane checks its own HEIGHT
 * ([AURA_WIDE_COVER_MIN_PANE_HEIGHT]) before it spends any of it on a cover, because a landscape phone
 * and a landscape tablet are equally "wide" and one of them has half the height.
 *
 * ## TV y coche
 * Every interactive element in every arrangement carries [tvFocusable]; the queue column carries
 * `tvFocusRestorer().focusGroup()` and the now-playing pane `focusGroup()`, so the D-pad crosses
 * between the two panes cleanly and the ring survives a row scrolling out of composition. When the
 * player opens, focus is driven onto play/pause with the classic latch-and-retry. `tvFocusable` returns
 * its receiver unchanged off TV, so a phone pays nothing for any of it.
 *
 * ## Thermal / battery
 * No per-frame shader and no full-screen live blur. The ambient bloom is NOT the fixed brand wash any
 * more: [rememberAuraBloom] extracts it from the artwork, so there IS a palette extraction — bounded
 * to exactly one per TRACK. That cost is one 100×100 Coil request (the same request, and the same
 * memory-cache slot, the dynamic theme already uses, so it is usually a cache hit and no decode at
 * all) plus one [androidx.palette.graphics.Palette] pass on a background dispatcher, at most one in
 * flight per media id and memoised in [AuraBloomCache] afterwards. [AuraBloomColors.Brand] is now only
 * the fallback for a track whose cover yields nothing. The DRAW side is unchanged: three cached
 * radial gradients, no `Modifier.blur`, nothing recomputed per frame — including the ~1 s dissolve
 * between two tracks' blooms, which runs entirely in the draw phase.
 *
 * The collapsed mini player does blur one 128×128 cover per track ([AuraMiniPlayer]); that is a small
 * still image, not a backdrop sample. The position ticker is the classic one (500 ms, 1 s in
 * High-Performance Mode).
 */
/**
 * Height a wide player's now-playing pane needs before a cover is worth drawing in it.
 *
 * The pane has to fit, in order: the header (~48 dp), the dense controls block — title, artist, the
 * technical chips, the timeline, the timecodes, the transport and the quick-access row, ~300 dp at the
 * default font scale — the engine status bar (~46 dp), and only then a cover. 520 dp leaves ~125 dp for
 * the cover at the smallest window that clears the bar; every real tablet, TV and unfolded foldable is
 * far above it and gets a large one. A phone in landscape (~380 dp of usable height) is below it and
 * gets the controls whole instead of a cover squeezed to nothing.
 *
 * `internal` rather than private so it can be pinned by a test rather than restated.
 */
internal val AURA_WIDE_COVER_MIN_PANE_HEIGHT = 520.dp

/**
 * Portrait height — already net of the status bar and of the docked queue bar — under which the
 * controls block is drawn A SIZE DOWN instead of at full size.
 *
 * The portrait column used to hand `controlsContent(false)` — full size, always — to every phone, and
 * let the cover's `weight(1f)` absorb whatever was left. That works while there IS something left. It
 * stops working on a short window, and the shortest window on an ordinary phone is the one the owner
 * reported: Android's CLASSIC THREE-BUTTON navigation bar takes ~48 dp that gestures take ~24 dp for,
 * and the collapsed queue bar is sized off that inset, so the same phone gives this column ~24 dp less
 * height with the three buttons on. Past the point where the cover has no height left to give, the
 * squeeze lands on whatever is below it.
 *
 * The budget, at the default font scale: the full-size controls block — título, artista, chips
 * técnicos, línea de tiempo, transporte con el botón de 92 dp y la fila de accesos rápidos — is ~345 dp,
 * the header ~48 dp, and a cover is not a cover under ~160 dp. 560 dp is those three. Below it the
 * DENSE block (~270 dp, the same controls a size down — the one the wide shape already uses) buys the
 * cover back the ~75 dp difference, which is the "compactar" half of the fix: the interface steps up
 * and resizes as a whole instead of crushing one row.
 *
 * `internal` rather than private so it can be pinned by a test rather than restated.
 */
internal val AURA_PORTRAIT_FULL_CONTROLS_MIN_HEIGHT = 560.dp

/**
 * **WHICH SIZE.** Pure, so the rule is pinned by a test instead of restated in a comment — the same
 * discipline as [auraUsesWideShape] and [auraShowsQueueColumn].
 *
 * @param availableHeight the portrait column's height with the status bar and the docked queue bar
 *   already paid for — i.e. the height the header, the cover and the controls actually share.
 */
internal fun auraUsesDensePortraitControls(availableHeight: Dp): Boolean =
    availableHeight < AURA_PORTRAIT_FULL_CONTROLS_MIN_HEIGHT

/**
 * **WHICH SHAPE.** Pure, so the rule can be pinned by a test instead of restated in a comment — the same
 * discipline as [iad1tya.echo.music.ui.player.playerHoldsScreenOn] and
 * [iad1tya.echo.music.ui.player.swipeLyricsGestureArmed].
 *
 * Term for term the classic player's own rule (`useWidePlayer`, Player.kt:2757). Each term is one a
 * refactor can silently drop, and each drop is a shipped bug:
 *  · dropping [isLandscape] sends a rotated phone back to the portrait column — a 900×400 window drawing
 *    a portrait player, which is the shape of the original complaint in reverse;
 *  · dropping [isWideLayout] leaves a tablet or a TV (both often reporting PORTRAIT) on the phone shape;
 *  · dropping [videoSurfaceVisible] routes a WIDE PORTRAIT window with video into the landscape
 *    fullscreen video path, changing which surface lifecycle runs (registry #43).
 *
 * @param videoSurfaceVisible video mode is on AND a URL has resolved — the mode alone is not enough,
 *   because the artwork slot is still drawing its loading state in the window between the two.
 */
internal fun auraUsesWideShape(
    isLandscape: Boolean,
    isWideLayout: Boolean,
    videoSurfaceVisible: Boolean,
): Boolean = isLandscape || (isWideLayout && !videoSurfaceVisible)

/**
 * Whether the wide shape gets its THIRD part — the live queue column.
 *
 * Width buys it; the lyrics take it away, because a split-screen lyrics view needs the whole left pane
 * and not a third of it. Same condition as the classic wide player (Player.kt:3020).
 */
internal fun auraShowsQueueColumn(
    isWideLayout: Boolean,
    showInlineLyrics: Boolean,
): Boolean = isWideLayout && !showInlineLyrics

@Composable
fun AuraPlayer(
    state: BottomSheetState,
    navController: NavController,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    LocalPlayerConnection.current ?: return
    AuraPlayerShape(
        state = state,
        navController = navController,
        pureBlack = pureBlack,
        modifier = modifier,
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AuraPlayerShape(
    state: BottomSheetState,
    navController: NavController,
    pureBlack: Boolean,
    modifier: Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val database = LocalDatabase.current
    val openLibraryArtist = rememberOpenArtist(navController)
    val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val menuState = LocalMenuState.current
    val bottomSheetPageState = LocalBottomSheetPageState.current
    val coroutineScope = rememberCoroutineScope()

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val currentSong by playerConnection.currentSong.collectAsState(initial = null)
    val currentLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val playbackState by playerConnection.playbackState.collectAsState()
    val repeatMode by playerConnection.repeatMode.collectAsState()
    val shuffleModeEnabled by playerConnection.shuffleModeEnabled.collectAsState()

    // ── Aleatorio SIN REPETIR, desde el propio reproductor (petición del dueño 2026-09-15) ────────
    // The shuffle toggle already starts the no-repeat session when the live queue has an Enhanced
    // Shuffle context — what it could not do is ASK. Turning it on always continued the current lap
    // (or silently reset a finished one), so «empezar de cero sin repetir ninguna canción» was only
    // reachable by going back to the list's own Shuffle button. The prompt is the SAME composable the
    // list screens use ([rememberShuffleMemoryPrompt]), so the two can never drift; the queue's
    // context and its played set are read here so the question is about the queue that is playing.
    val queueWindowsForShuffle by playerConnection.queueWindows.collectAsState()
    val shuffleContextId = remember(queueWindowsForShuffle) { playerConnection.shuffleContextId }
    val shuffleQueueIds = remember(queueWindowsForShuffle) {
        queueWindowsForShuffle.mapNotNull { it.mediaItem.metadata?.id }
    }
    val shufflePlayedIds = rememberPlayedShuffleSet(shuffleContextId)
    val smartMixSource = rememberSmartMixSource(queueWindowsForShuffle)
    // Row 2090: whether the split pane has a next song to show under its controls. Derived: a track change alone recomposes nothing.
    val playingWindowIndex = playerConnection.currentWindowIndex.collectAsState()
    val paneHasNext by remember(queueWindowsForShuffle) {
        derivedStateOf { playingWindowIndex.value in 0 until queueWindowsForShuffle.lastIndex }
    }
    val onShuffleWithMemory = rememberShuffleMemoryPrompt(
        contextId = shuffleContextId,
        playedCount = shuffleQueueIds.count { it in shufflePlayedIds },
        totalCount = shuffleQueueIds.size,
    ) { resetMemory ->
        // The service owns both answers: continue = seed from the memory, start over = wipe it first
        // and suppress this activation's seed read (the DELETE is still in flight).
        // A smart mix's suggestions leave first: shuffled, they would be counted as the list's own.
        SmartMix.removeSuggestions(playerConnection.player, smartMixSource?.songIds)
        playerConnection.shuffleLiveQueue(resetMemory)
    }

    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val isAdvancingIntoRadio by playerConnection.isAdvancingIntoRadio.collectAsState()
    val isMuted by playerConnection.isMuted.collectAsState()
    // "No me gusta" is now a button ON the player, not only a row inside the merged menu. Same flow the
    // menu reads (AuraPlayerMenu.kt:146) and the same flow the classic like/dislike pill reads
    // (Player.kt:2006) — one source of truth, so the surfaced button and the menu row can never disagree.
    val disliked by playerConnection.currentSongDisliked.collectAsState()
    val automix by playerConnection.service.automixItems.collectAsState()
    val currentFormatEntity by remember(database, mediaMetadata?.id) { database.format(mediaMetadata?.id) }.collectAsState(initial = null)
    val downloadUtil = LocalDownloadUtil.current
    val download by remember(downloadUtil, mediaMetadata?.id) { downloadUtil.getDownload(mediaMetadata?.id ?: "") }
        .collectAsState(initial = null)
    val videoCompanionDownload by remember(downloadUtil, mediaMetadata?.id) {
        downloadUtil.getDownload(mediaMetadata?.id?.let { videoDownloadMediaId(it) } ?: "")
    }.collectAsState(initial = null)
    val liveDownloadProgressState = downloadUtil.liveProgress.collectAsState()
    val liveDownloadProgress by liveDownloadProgressState
    val downloadsPaused by downloadUtil.downloadsPaused.collectAsState()
    val pendingDownloadIds by PendingDeferredDownloads.pendingIds.collectAsState()
    val liveExportProgress by AudioExportService.liveProgress.collectAsState()
    val (exportingSongIds) = rememberPreference(ExportingSongIdsKey, "")
    val (exportedSongIds) = rememberPreference(ExportedSongIdsKey, "")
    val (exportedVideoIds) = rememberPreference(ExportedVideoIdsKey, "")

    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsState(initial = RoomRole.NONE)
    val listenTogetherRole = listenTogetherRoleState?.value ?: RoomRole.NONE
    val isListenTogetherGuest = listenTogetherRole == RoomRole.GUEST

    // "Reproduciendo desde …". [Thumbnail] used to print this (plus the Listen Together banner) as its own
    // two-line header above the cover; that header is now CLASSIC-only (Thumbnail.kt), because on this shape
    // it ate ~60 dp of the artwork slot and squashed the cover into a rectangle. The FACTS it carried are not
    // lost — they move into the empty centre of this header, in the new UI's own type.
    val queueTitle by playerConnection.queueTitle.collectAsState()
    // Row 995 (owner 2026-12-06): the page of the list the queue was started from, yours or not, so that line opens it.
    val (topSize) = rememberPreference(TopSize, "50")
    // Two indexed Room reads when the queue changes (a list deleted since, a saved YouTube list), never polled.
    val sourceRoute by produceState<String?>(null, queueWindowsForShuffle, topSize) {
        value = PlayerPlaylistRoute.sourceRoute(
            playerConnection.sourceRoute, playerConnection.sourceContextId, topSize, PlayerPlaylistRoute.DatabaseLookup(database),
        )
    }

    val castHandler = remember(playerConnection) {
        runCatching { playerConnection.service.castConnectionHandler }.getOrNull()
    }
    val castingReal by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castPositionReal by castHandler?.castPosition?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val castDurationReal by castHandler?.castDuration?.collectAsState() ?: remember { mutableLongStateOf(0L) }
    val castIsPlayingReal by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }
    // Row 537 (owner 2026-10-30, «como lo hace Spotify»): when ANOTHER of the user's devices is playing and this one is silent, THIS
    // player shows and controls that playback exactly like it does for Cast — same timeline, same buttons, no second set of
    // controls. The remote's flows take the place of the cast ones below; every `isCasting` branch of this screen then just works.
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
    fun outsidePlay() { if (remoteActive) RemotePlayback.play() else castHandler?.play() }
    fun outsidePause() { if (remoteActive) RemotePlayback.pause() else castHandler?.pause() }
    fun outsideSeek(ms: Long) { if (remoteActive) RemotePlayback.seekTo(ms) else castHandler?.seekTo(ms) }

    val highPerfMode by rememberPreference(HighPerformanceModeKey, false)
    // Only term of the CLASSIC video gate that is not already read here (Player.kt:1944). Read
    // unconditionally, like every other preference in this body, so the composable call order never shifts.
    // It is ALSO the D-pad gate: [tvFocusable] is a no-op (returns the receiver unchanged) while false,
    // so every ring below costs a phone exactly nothing.
    val isTvOrCar = rememberIsTvOrCar()
    // Owner 2026-12-08 («quiero este diseño sí o sí… y que en apariencia me permita volver al diseño anterior»): the new
    // player design, Ajustes ▸ Apariencia. Narrow windows only — a wide window (tablet, open foldable), a TV or car screen keeps
    // this player exactly as it is.
    val (newDesignOn) = rememberPreference(
        iad1tya.echo.music.constants.AuraNewDesignKey,
        iad1tya.echo.music.constants.AuraNewDesignDefault,
    )
    // Row 1196 (owner 2026-12-13): «Letra bajo la portada», the SimpMusic-style lyrics card under the new design's controls.
    val (lyricsUnderCover) = rememberPreference(
        iad1tya.echo.music.constants.LyricsUnderCoverKey,
        iad1tya.echo.music.constants.LyricsUnderCoverDefault,
    )
    // «Comentarios» (the queue bar's switch of the same name): in the new design its row moves into the ⋯ menu.
    val (showCommentButton) = rememberPreference(iad1tya.echo.music.constants.ShowCommentButtonKey, defaultValue = false)

    // ── QUÉ FORMA ─────────────────────────────────────────────────────────────────────────────────
    // Read unconditionally and branch only at the ARRANGEMENT, never around a `remember` or an effect —
    // that is what makes rotation free of playback consequences. See the KDoc for why the two terms are
    // kept apart instead of collapsed into "not portrait".
    val configuration = LocalConfiguration.current
    // Owner 2026-10-15: in a wide window the expanded player may be a RIGHT PANE (Spotify's split view). Then the
    // shape must follow the width of ITS pane, not the window's — a 340 dp pane drawing the three-part wide shape
    // would be a queue column and a cover side by side in a phone's width. Everything below reads these two.
    val widePlayerMode = LocalAuraWidePlayerMode.current
    val inSplitPane = widePlayerMode?.split == true
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE && !inSplitPane
    val isWideLayout = rememberIsWideShell() && !inSplitPane

    // TV / coche: land the D-pad on play/pause when the player opens, the same latch-and-retry the
    // classic player uses (Player.kt:425) — Material3 gives a remote no initial focus, so without this
    // the ring has nothing to draw on and the player is unusable until the user guesses a direction.
    val playFocusRequester = remember { FocusRequester() }
    var transportFocusLanded by remember { mutableStateOf(false) }
    LaunchedEffect(state.isExpanded, isTvOrCar) {
        if (isTvOrCar && state.isExpanded) {
            transportFocusLanded = false
            repeat(40) {
                if (transportFocusLanded) return@LaunchedEffect
                runCatching { playFocusRequester.requestFocus() }
                delay(50)
            }
        }
    }

    // ── "Estilo de los botones del reproductor" (PlayerButtonsStyleKey) ───────────────────────────
    // The row lives in Ajustes ▸ Apariencia and is reachable with the new UI on (AuraSettingsScreen
    // navigates to the SAME "settings/appearance" screen), so a transport that ignored it would be a
    // control the user can change that does nothing. The colours come from the CLASSIC derivation —
    // [rememberPlayerButtonColors] — not from a second copy: `overDarkBackground = true` because this
    // shape always paints over [AuraPalette.Ground], a near-black.
    val playerButtonsStyle = rememberPlayerButtonsStyle()
    val classicButtonColors = rememberPlayerButtonColors(
        style = playerButtonsStyle,
        overDarkBackground = true,
        useDarkTheme = true,
    )
    // DEFAULT means "the app's default look", which for THIS shape is the render's gradient button and
    // teal accents — mapping DEFAULT to the classic white/black pair would silently repaint the new
    // player's identity. PRIMARY / TERTIARY take the theme colours the classic transport uses, so
    // picking either one visibly changes this transport too.
    val isDefaultButtons = playerButtonsStyle == PlayerButtonsStyle.DEFAULT
    val transportAccent: Color =
        if (isDefaultButtons) AuraPalette.Teal else classicButtonColors.textButtonColor
    val playButtonFill: Brush =
        if (isDefaultButtons) AuraPalette.PlayButtonGradient
        else SolidColor(classicButtonColors.textButtonColor)
    val playButtonInk: Color =
        if (isDefaultButtons) AuraPalette.OnAccent else classicButtonColors.iconButtonColor

    // ── Position / duration (same ticker the classic player uses) ─────────────────────────────────
    val positionState = remember { mutableLongStateOf(0L) }
    val durationState = remember { mutableLongStateOf(0L) }
    // D3 (premium scrubber): the BUFFERED extent, ticked by the same loop. Read once per tick as a
    // plain Long in state — the slider's Canvas draws it, so no recomposition per tick.
    val bufferedState = remember { mutableLongStateOf(0L) }
    var position by positionState
    var duration by durationState
    var buffered by bufferedState
    var sliderPosition by remember { mutableStateOf<Long?>(null) }
    var lastManualSeekTime by remember { mutableLongStateOf(0L) }
    // Owner 2026-12-21: the chapters of a long video, asked once per song (VideoChapterLookup).
    val chapters by produceState(emptyList<com.music.innertube.models.VideoChapter>(), mediaMetadata?.id, mediaMetadata?.duration) {
        value = emptyList()
        value = iad1tya.echo.music.chapters.VideoChapterLookup.chaptersFor(mediaMetadata?.id, mediaMetadata?.duration ?: -1)
    }

    // Battery/heat (audit 2026-10-20): this ticker is driven by delay(), not by frames, so Compose's paused frame clock
    // does NOT stop it — the player is composed on every screen, and it kept polling the ExoPlayer twice a second through
    // every hour of screen-off listening for a scrubber nobody could see. It now runs only while the app is on screen, and
    // reads once on the way back in (the loop reads BEFORE it sleeps) so the scrubber never shows a stale position.
    val appInForeground = rememberIsAppInForeground()
    LaunchedEffect(isPlaying, isCasting, highPerfMode, appInForeground) {
        if (!isCasting && isPlaying && appInForeground) {
            while (isActive) {
                if (sliderPosition == null) {
                    position = playerConnection.player.currentPosition
                    duration = playerConnection.player.duration
                    buffered = playerConnection.player.bufferedPosition
                }
                delay(if (highPerfMode) 1000L else 500L)
            }
        }
    }
    // Owner directive 2026-09-13: "si ya está en caché la canción completa, que la barra muestre que
    // está cargada en su totalidad". ExoPlayer's bufferedPosition only covers what it loaded into
    // memory; a song whose bytes are all on disk (download or listen cache) is fully available, so the
    // scrubber paints it 100 % loaded. Checked once per track, off the main thread.
    var songFullyCached by remember { mutableStateOf(false) }
    LaunchedEffect(mediaMetadata?.id) {
        val id = mediaMetadata?.id
        songFullyCached = false
        if (id != null) {
            songFullyCached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                playerConnection.service.isSongFullyCached(id)
            }
        }
    }
    LaunchedEffect(playbackState, mediaMetadata?.id) {
        if (!isCasting) {
            position = playerConnection.player.currentPosition
            duration = playerConnection.player.duration
            buffered = playerConnection.player.bufferedPosition
        }
    }
    LaunchedEffect(isCasting, castPosition, castDuration) {
        if (isCasting && sliderPosition == null) {
            if (System.currentTimeMillis() - lastManualSeekTime > 1500) {
                position = castPosition
                if (castDuration > 0) duration = castDuration
            }
        }
    }
    // C4 (row 334): `effectivePosition` is read INSIDE controlsContent (below), not here. Read here, every
    // 500 ms position tick recomposed this whole ~1,800-line player — mounted on every screen while music
    // plays, even collapsed. Same pattern as the classic Player.kt.

    // Same automix top-up the classic player runs (kept as an effect, never in the composition body).
    LaunchedEffect(canSkipNext, automix) {
        if (!canSkipNext && automix.isNotEmpty() && !playerConnection.service.automixDefersToContinuation()) {
            playerConnection.service.addNextUnheardAutomix()
        }
    }

    // Mirror the sheet's expanded state into the service, exactly as the classic player does.
    DisposableEffect(state.isExpanded) {
        playerConnection.setPlayerSheetExpanded(state.isExpanded)
        // Fila 360: the open player always shows the colours of what is playing.
        AuraCoverFocus.playerExpanded = state.isExpanded
        onDispose {
            playerConnection.setPlayerSheetExpanded(false)
            AuraCoverFocus.playerExpanded = false
        }
    }
    // Row 1028: from the first pixel the sheet leaves its collapsed bound (or while the split pane is open) the palette is the
    // song's — cut in one write by [AuraPalette.apply], not eased, so the drag never recolours the app 16 times; the page keeps
    // its ground. Collected, not read in this body, so the drag never recomposes the player.
    LaunchedEffect(state, inSplitPane) {
        snapshotFlow { !state.isCollapsed }.collect { open ->
            AuraCoverFocus.playerCoversPage = open && !inSplitPane
            AuraCoverFocus.playerBesidePage = open && inSplitPane
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            AuraCoverFocus.playerCoversPage = false
            AuraCoverFocus.playerBesidePage = false
        }
    }

    // "Mantener la pantalla encendida cuando el reproductor está expandido" (Ajustes ▸ Reproductor).
    // The row is ungated and reachable with this UI on, and its only consumer was the classic sheet —
    // so in PORTRAIT the switch did nothing and only started working once the phone was rotated into
    // the classic shape. The CLASSIC mechanism is reused, not re-implemented: the window flag, the
    // predicate and the release-on-every-exit rule are the same [KeepScreenOnWhilePlayerExpandedEffect]
    // the classic player now calls (ui/player/PlayerAppearancePrefs.kt).
    //
    // `isPlaying` (the local player), not `effectiveIsPlaying`: while casting, playback is on the other
    // device and this screen has no reason to stay lit — which is also what the classic player does.
    // Independent of the video keep-screen-on further down: that one is a per-VIEW flag
    // (`View.keepScreenOn`), this one a WINDOW flag, so neither can clear the other's.
    KeepScreenOnWhilePlayerExpandedEffect(
        isExpanded = state.isExpanded,
        isPlaying = isPlaying,
        currentMediaId = mediaMetadata?.id,
    )

    // ── Codec / bit depth / sample rate, read off the live track (never invented) ──────────────────
    val isCrossfading by playerConnection.isCrossfading.collectAsState()
    var currentAudioFormat by remember { mutableStateOf<Format?>(null) }
    DisposableEffect(playerConnection, isCrossfading) {
        val target = playerConnection.player
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                currentAudioFormat = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO }
                    ?.getTrackFormat(0)
            }
        }
        target.addListener(listener)
        currentAudioFormat = target.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO }?.getTrackFormat(0)
        onDispose { target.removeListener(listener) }
    }
    // "Mostrar códec en el reproductor" (ShowCodecOnPlayerKey, default OFF) governs the format read-out
    // in BOTH players. It covers everything derived from the decoder's Format — the `FLAC · 24 BIT ·
    // 96 kHz` chips AND the quality badge, which is just the same bit depth / sample rate stated as a
    // verdict. Turning it off in Ajustes must silence all of it, or the switch is a half-dead control.
    val showCodecOnPlayer by rememberPreference(ShowCodecOnPlayerKey, false)
    val techInfo = remember(currentAudioFormat, currentFormatEntity, showCodecOnPlayer) {
        if (!showCodecOnPlayer) AuraTechInfo(emptyList(), isHiRes = false)
        else auraTechnicalInfo(currentAudioFormat, currentFormatEntity?.codecs, currentFormatEntity?.sampleRate, currentFormatEntity?.bitrate)
    }
    // Owner 2026-12-09 («ahí donde dirá vista previa dará todos los detalles de la canción, los que ya da Aura»): the new
    // design's centre label always shows the stream's details; «Mostrar códec» keeps governing the previous design's read-out.
    val newDesignTechInfo = remember(currentAudioFormat, currentFormatEntity) {
        auraTechnicalInfo(currentAudioFormat, currentFormatEntity?.codecs, currentFormatEntity?.sampleRate, currentFormatEntity?.bitrate)
    }
    // Owner 2026-12-02: the quality badge's tap opens/closes the detail (format + EQ / V.SEGURO) under it.
    var showQualityDetail by rememberSaveable { mutableStateOf(false) }

    // ── Canvas presence, for the "CANVAS ▸ EN MOVIMIENTO" badge of the render ──────────────────────
    // The badge describes the canvas [Thumbnail] is drawing, so it asks THE canvas gate — the same
    // [rememberCanvasAnimationEnabled] that decides whether CanvasArtworkPlayer runs at all. It used to
    // keep a private copy of the condition (wrong default, plus a data-saver term the real gate never
    // had), which let the label claim a canvas that was not playing. A label that lies is a placebo.
    val canvasEnabled = rememberCanvasAnimationEnabled()
    var canvasAvailable by remember(mediaMetadata?.id) { mutableStateOf(false) }
    LaunchedEffect(mediaMetadata?.id, canvasEnabled) {
        canvasAvailable = false
        val id = mediaMetadata?.id ?: return@LaunchedEffect
        if (!canvasEnabled) return@LaunchedEffect
        // The canvas cache is a plain map (not snapshot-aware) filled by an async fetch. Ten cheap reads
        // spread over ~6 s per TRACK — not per frame — is all it takes to notice it landed.
        repeat(10) {
            if (CanvasArtworkPlaybackCache.get(id) != null) {
                canvasAvailable = true
                return@LaunchedEffect
            }
            delay(600)
        }
    }

    // ── Lyrics / fullscreen ───────────────────────────────────────────────────────────────────────
    var showInlineLyrics by rememberSaveable { mutableStateOf(false) }
    var isFullScreen by rememberSaveable { mutableStateOf(false) }
    val enableLyricsThumbnailPlayPause by rememberPreference(EnableLyricsThumbnailPlayPauseKey, false)
    val swipeLyrics = rememberSwipeLyricsEnabled()
    // "Recortar las portadas" — read once here for the lyrics-mode cover below, the same key every
    // classic renderer reads (Thumbnail.kt:341, Items.kt:1371/1453/1546, MiniPlayer.kt:857).
    val cropAlbumArt by rememberPreference(iad1tya.echo.music.constants.CropAlbumArtKey, false)

    // "Ocultar la barra de estado en pantalla completa" — SAME effect the classic player runs
    // (PlayerAppearancePrefs.kt), so this shape's own fullscreen lyrics mode obeys the switch instead
    // of ignoring the insets controller entirely. `&& showInlineLyrics` because the flag is
    // rememberSaveable and only the lyrics header can set it: the switch's own description says "while
    // the fullscreen LYRICS mode is active", and the bar must come back when the lyrics close.
    HideStatusBarOnFullscreenEffect(isFullScreen = isFullScreen && showInlineLyrics)

    // `isFullScreen` is a LYRICS mode: only the lyrics header can set it, and the queue sheet (which now
    // owns the queue / audio-output / lyrics buttons) is not composed while it is on. Closing the lyrics
    // without clearing it therefore left a player with no queue bar and no way to bring it back — the exact
    // dead end de-duplicating the two rows would otherwise have created. One state, one meaning.
    LaunchedEffect(showInlineLyrics) {
        if (!showInlineLyrics) isFullScreen = false
    }

    // ── VÍDEO EN VERTICAL ─────────────────────────────────────────────────────────────────────────
    // This shape now owns portrait video instead of delegating it. Everything the delegation used to
    // provide is provided here, from the classic player, verbatim:
    //  · the surface itself — the SAME [PlayerVideoSurface] (one implementation, one TextureView
    //    contract), never a second copy;
    //  · the single-surface rule — the mini binds while the sheet is collapsed (in which case this
    //    expanded content is not composed at all) and MainActivity's overlay owns it in PiP;
    //  · keep-screen-on while a video is actually PLAYING (Player.kt:388);
    //  · closing the lyrics when video starts (Player.kt:907) — one surface at a time.
    val videoMode by playerConnection.videoMode.collectAsState()
    // Row 2120: where the song on screen comes from. Null while this player mirrors another device: its copy is not what plays.
    // An export counts only while its file is there, the player's own rule (StreamResolution): a deleted one streams again.
    val (exportedFileUris) = rememberPreference(ExportedFileUrisKey, "")
    // Taken as there until the disk answers, so an exported song's line does not change in front of the user.
    val exportedUri = remember(mediaMetadata?.id, exportedFileUris) {
        mediaMetadata?.id?.takeIf { !it.isCloudMediaId() }?.let { parseExportedFileUriMap(exportedFileUris)[it] }
    }
    var exportedFileHere by remember(exportedUri) { mutableStateOf(exportedUri != null) }
    LaunchedEffect(exportedUri) {
        if (exportedUri != null) exportedFileHere = withContext(Dispatchers.IO) { exportedFileUriExists(context, exportedUri) }
    }
    val playingSource = remember(
        mediaMetadata?.id, remoteActive, castingReal, videoMode, download?.state, videoCompanionDownload?.state, exportedFileHere,
        exportedVideoIds,
    ) {
        mediaMetadata?.id?.takeIf { !remoteActive }?.let { id ->
            // Cast: the TV plays its own stream, not this device's copy.
            auraPlayingSource(
                id = id,
                videoMode = videoMode,
                songOnDevice = !castingReal && (download?.state == Download.STATE_COMPLETED || exportedFileHere),
                videoOnDevice = !castingReal && (videoCompanionDownload?.state == Download.STATE_COMPLETED ||
                    exportedFileHere && exportedVideoIds.split(',').any { it.trim() == id }),
            )
        }
    }
    val videoUrl by playerConnection.videoUrl.collectAsState()
    val inPipMode = LocalIsInPipMode.current
    // Both terms, like the classic player's `onImmersiveVideo`: the mode can be on while the URL is
    // still resolving, and in that window [Thumbnail] already draws its own loading state.
    val showVideoSurface = videoMode && !videoUrl.isNullOrEmpty()

    // ── LA FORMA, resuelta ────────────────────────────────────────────────────────────────────────
    // Term for term the classic player's own rule (Player.kt:2757): `isRealLandscape || (isWideLayout
    // && !inVideoMode)`. The video carve-out is not cosmetic — a WIDE PORTRAIT window (an unfolded
    // foldable, a tablet held upright) with video on must stay on the portrait path, because that is
    // where this shape hosts the surface in its artwork slot; routing it into the landscape fullscreen
    // path would change which surface lifecycle runs for no gain (registry #43).
    val useWideShape = auraUsesWideShape(
        isLandscape = isLandscape,
        isWideLayout = isWideLayout,
        videoSurfaceVisible = showVideoSurface,
    )
    // «Pantalla completa» where the screen cannot be turned (AuraVideoFullScreen.inPlace): the same full-screen video, upright.
    // While «Pantalla completa» lasts it holds through the next song's resolve (no URL yet): the surface just waits.
    val immersiveVideo = (useWideShape || AuraVideoFullScreen.inPlace) &&
        (showVideoSurface || (AuraVideoFullScreen.locked && videoMode))
    AuraVideoFullScreenRelease(videoOn = videoMode && !isCasting, collapsed = state.isCollapsed)
    // F-012 (owner 2026-11-22): «Fondo animado a pantalla completa en horizontal», off by default (registry #48).
    val immersiveCanvasOnRotate by rememberPreference(iad1tya.echo.music.constants.ImmersiveCanvasOnRotateKey, false)
    // Not with the sheet collapsed (the body stays composed then) — but kept through the open/close animation, so the view
    // does not swap with the wide shape mid-gesture; lyrics (inline or full screen) win.
    val immersiveCanvasWanted = isLandscape && immersiveCanvasOnRotate && canvasEnabled && !showVideoSurface && !inPipMode &&
        !showInlineLyrics && !state.isCollapsed
    // Entering the view, [Thumbnail] (in the wide shape) finds the canvas as always; the player notices it in the cache
    // (not snapshot state) with a map read every 600 ms for the rest of THIS song — no network — so a slow lookup still
    // brings the view. While the view is up Thumbnail is off screen, so the player looks the NEXT song's canvas up itself
    // (Thumbnail.kt `canvasLookupWithoutNetwork` / `canvasLookupOverNetwork`), never both at once, and the previous canvas
    // holds until it answers.
    val immersiveCanvasStorefront = remember { iad1tya.echo.music.ui.player.canvasStorefront() }
    val immersiveSpotifyCanvas by rememberPreference(iad1tya.echo.music.constants.EnableSpotifyCanvasKey, false)
    var immersiveCanvasCached by remember(mediaMetadata?.id) { mutableStateOf<iad1tya.echo.music.canvas.CanvasArtwork?>(null) }
    var immersiveCanvasFound by remember(mediaMetadata?.id) { mutableStateOf<iad1tya.echo.music.canvas.CanvasArtwork?>(null) }
    var immersiveCanvasLookupDone by remember(mediaMetadata?.id) { mutableStateOf(false) }
    val immersiveCanvasHeld = remember { arrayOfNulls<iad1tya.echo.music.canvas.CanvasArtwork>(1) }
    // The composition does not see the app leaving the screen (its frame clock pauses first), so these read the
    // process-wide flag: nothing is held across a screen-off, and nothing below starts a read or the provider chain while
    // it is off.
    LaunchedEffect(Unit) {
        iad1tya.echo.music.utils.AppForeground.visible.collect { visible -> if (!visible) immersiveCanvasHeld[0] = null }
    }
    LaunchedEffect(mediaMetadata?.id, immersiveCanvasWanted) {
        if (!immersiveCanvasWanted) return@LaunchedEffect
        val id = mediaMetadata?.id ?: return@LaunchedEffect
        while (true) {
            iad1tya.echo.music.utils.AppForeground.visible.first { it }
            CanvasArtworkPlaybackCache.get(id)?.let {
                immersiveCanvasCached = it
                return@LaunchedEffect
            }
            delay(600)
        }
    }
    LaunchedEffect(mediaMetadata?.id, immersiveCanvasWanted) {
        if (!immersiveCanvasWanted) return@LaunchedEffect
        if (immersiveCanvasHeld[0] == null) return@LaunchedEffect
        val id = mediaMetadata?.id ?: return@LaunchedEffect
        // By id, not blindly «the current item»: during a crossfade hand-over the two can disagree for a moment.
        val player = playerConnection.player
        val item = player.currentMediaItem?.takeIf { it.mediaId == id }
            ?: (0 until player.mediaItemCount).firstNotNullOfOrNull { i ->
                player.getMediaItemAt(i).takeIf { it.mediaId == id }
            }
        immersiveCanvasFound = if (item == null) {
            null
        } else {
            CanvasArtworkPlaybackCache.get(id)
                ?: iad1tya.echo.music.ui.player.canvasLookupWithoutNetwork(item, context.applicationContext).let { cheap ->
                    cheap.artwork ?: run {
                        iad1tya.echo.music.utils.AppForeground.visible.first { it }
                        // The screen went off meanwhile and the hold was dropped: the wide shape (and Thumbnail's own
                        // lookup) takes over, so this one must not run as well.
                        if (immersiveCanvasHeld[0] == null) return@LaunchedEffect
                        iad1tya.echo.music.ui.player.canvasLookupOverNetwork(
                            item, context.applicationContext, immersiveCanvasStorefront, immersiveSpotifyCanvas, true, cheap,
                        )
                    }
                }
        }
        immersiveCanvasLookupDone = true
    }
    // Row 2385: the artist's loop fills the screen only for a song without a cover, as in [Thumbnail].
    val immersiveFrameOnly = immersiveCanvasWanted && iad1tya.echo.music.ui.player.isVideoFrameCover(mediaMetadata?.thumbnailUrl)
    val immersiveSongCover = iad1tya.echo.music.ui.player.rememberVideoSongCover(
        albumId = mediaMetadata?.album?.id?.takeIf { immersiveFrameOnly },
        artistId = mediaMetadata?.artists?.firstOrNull()?.id?.takeIf { immersiveFrameOnly },
        song = mediaMetadata?.takeIf { immersiveFrameOnly },
    )
    val immersiveCanvasNow = (immersiveCanvasFound ?: immersiveCanvasCached)
        ?.takeIf { iad1tya.echo.music.ui.player.canvasMayCover(it, mediaMetadata?.thumbnailUrl, immersiveSongCover) }
    val immersiveCanvasArtwork = when {
        !immersiveCanvasWanted -> {
            immersiveCanvasHeld[0] = null
            null
        }
        immersiveCanvasNow != null -> immersiveCanvasNow.also { immersiveCanvasHeld[0] = it }
        immersiveCanvasHeld[0] == null -> null
        !immersiveCanvasLookupDone -> immersiveCanvasHeld[0]
        // Still looking for the cover that decides whether the artist's loop goes over it: the hold stays.
        immersiveCanvasFound != null && immersiveFrameOnly && (immersiveSongCover == iad1tya.echo.music.ui.player.VideoSongCover.Pending ||
            immersiveSongCover == iad1tya.echo.music.ui.player.VideoSongCover.Searching) -> immersiveCanvasHeld[0]
        else -> {
            immersiveCanvasHeld[0] = null
            null
        }
    }

    // ── EL DISEÑO NUEVO (owner 2026-12-08) ────────────────────────────────────────────────────────
    // The PHONE's portrait shape and, since row 1998 (owner 2026-12-22, option «B · La página manda»), the split pane beside a
    // page: its header keeps the full-view and minimize buttons there (rows 390-391) and its bottom row the download and search.
    // A wide window (tablet, unfolded foldable — whose wide shape turns off while a video shows, so the design would flip with
    // the video), the wide shape, the full-screen video and the full-screen canvas stay as they are. With the lyrics
    // open the design stays: its header then carries the lyrics' own controls (close, full screen, lyrics menu); only the
    // full-screen lyrics overlay draws its own screen.
    val newDesignPortrait = newDesignOn && !isTvOrCar && !isWideLayout && !useWideShape && !immersiveVideo &&
        immersiveCanvasArtwork == null
    val newDesignPlayer = newDesignPortrait && !isFullScreen
    // Row 1304 (owner 2026-12-14, «Todo lo anterior + listas»): the mini's cover grows into this artwork while the sheet rises
    // ([AuraMiniCoverHero]); null — the sheet's fade, as before — off this design's phone portrait with a song's own cover.
    val miniHero = rememberAuraMiniCoverHero(
        state = state,
        newDesignPortrait = newDesignPortrait && !inSplitPane,
        videoMode = videoMode,
        videoSong = mediaMetadata?.isVideoSong == true,
        canvas = canvasEnabled,
        lyrics = showInlineLyrics || isFullScreen,
        tvOrCar = isTvOrCar,
    )
    // Owner 2026-12-09 (registry 1020): a WIDE portrait window (open foldable) playing a video keeps the previous layout, but with
    // the switch on its video card takes his reference's size and place (see [NEW_DESIGN_WIDE_VIDEO_WIDTH]). It is the vertical
    // branch (the wide shape steps aside while a video shows, [auraUsesWideShape]); lyrics and PiP keep their own slot.
    val newDesignWideVideo = newDesignOn && !isTvOrCar && isWideLayout && !useWideShape && !inSplitPane && !immersiveVideo &&
        showVideoSurface && !showInlineLyrics && !inPipMode

    // Published by the fullscreen video so the pinned Cast button follows its tap-to-hide controls,
    // exactly as the classic player's `immersiveControlsVisible` does. Lives in the BODY, not in the
    // branch, so it is not a `remember` that appears and disappears with the orientation.
    var immersiveControlsVisible by remember { mutableStateOf(true) }
    // Hoisted for the same reason: the wide arrangements' controls column scrolls when the window is
    // too short, and its position must not be a state that only exists while rotated.
    val wideControlsScroll = rememberScrollState()
    // Row 1196: the portrait page's scroll down to the lyrics card, hoisted for the same reason (the full-screen lyrics take the
    // branch away and must give the card back where it was), and whether those full-screen lyrics were opened from the card.
    val lyricsCardScroll = rememberScrollState()
    var lyricsFullFromCard by rememberSaveable { mutableStateOf(false) }
    // Row 1209 (owner 2026-12-14, tablet: «NO ME SALEN LAS LETRAS DEBAJO DE LA PORTADA»): the same card in the large-screen player —
    // the split pane here, the wide shape with the cover on top of the controls in its branch. Same switches as the phone's card
    // (the new design and «Letra bajo la portada»), never TV / car, never with the lyrics or a video already in the cover's slot.
    val largeLyricsCardWanted = newDesignOn && lyricsUnderCover && !isTvOrCar && !showInlineLyrics && !showVideoSurface
    val splitLyricsCardShown = largeLyricsCardWanted && inSplitPane
    val openLyricsFullFromCard: () -> Unit = {
        lyricsFullFromCard = true
        showInlineLyrics = true
        isFullScreen = true
    }
    var lyricsOpenSeen by remember { mutableStateOf(showInlineLyrics) }
    LaunchedEffect(showInlineLyrics) {
        if (!showInlineLyrics) lyricsFullFromCard = false
        // Row 1675: opening the lyrics of the playing song is a soft like (the card under the cover only peeks: it does not count).
        // Review: only the moment the user opens them — not the lyrics left open when the screen is rebuilt.
        if (showInlineLyrics && !lyricsOpenSeen) mediaMetadata?.let { m ->
            iad1tya.echo.music.reco.SoftLikeLog.record(
                context, m.id, iad1tya.echo.music.reco.SoftLikeLog.Source.LYRICS, m.artists.firstOrNull()?.id, m.artists.firstOrNull()?.name,
            )
        }
        lyricsOpenSeen = showInlineLyrics
    }
    // Review: the player opens on its cover again, never on the card it was left scrolled to.
    LaunchedEffect(state.isCollapsed) {
        if (state.isCollapsed) lyricsCardScroll.scrollTo(0)
    }
    // The card's lyrics only peek in: their automatic translation runs here, in the player's scope, so it is not cancelled
    // when the card scrolls away (Lyrics.kt, LyricsPeek).
    val lyricsCardPeek = remember(coroutineScope) { iad1tya.echo.music.ui.component.LyricsPeek(coroutineScope) }
    // Review 2: a translation left running for one song never outlives it (its result would mark the next one as translated).
    // Keyed on the AUDIBLE song (the lyrics' song during a crossfade), collected here: no recomposition.
    LaunchedEffect(playerConnection) {
        playerConnection.lyricsMediaMetadata
            .map { it?.id }
            .distinctUntilChanged()
            .collect { iad1tya.echo.music.lyrics.LyricsTranslationHelper.cancelForOtherSong(it) }
    }

    val keepScreenOnView = LocalView.current
    DisposableEffect(videoMode, isPlaying) {
        keepScreenOnView.keepScreenOn = videoMode && isPlaying
        onDispose { keepScreenOnView.keepScreenOn = false }
    }
    LaunchedEffect(showVideoSurface) {
        if (showVideoSurface && showInlineLyrics) showInlineLyrics = false
    }


    // ── "Añadir a playlist" ───────────────────────────────────────────────────────────────────────
    // The SAME dialog the merged menu opens (AuraPlayerMenu.kt:174) with the SAME `onGetSong` body,
    // including the `withTransaction` — the song row must be committed before the dialog inserts the
    // ON DELETE CASCADE map row, or the map insert fails for a song that is not in the library yet.
    //
    // Declared in the BODY, next to the sleep-timer dialog, and never inside `controlsContent`: that
    // block is invoked from three different arrangements, so a `rememberSaveable` living inside it would
    // be destroyed and recreated by a rotation and the open dialog would vanish mid-gesture.
    var showChoosePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showSelectArtistDialog by rememberSaveable { mutableStateOf(false) }
    // Owner 2026-11-22: the same chooser, opened from «Suscribirme» with several artists, subscribes instead of navigating.
    var selectArtistToFollow by rememberSaveable { mutableStateOf(false) }
    var showSongPlaylistChooser by rememberSaveable { mutableStateOf(false) }
    // A chooser belongs to the song it was opened for. Its rows come from the live song, so when the song changes under it a tap
    // meant for one artist (or list) would land on the next song's: it closes instead.
    var chooserSongId by rememberSaveable { mutableStateOf<String?>(null) }
    // Review of row 1035: the artists' chooser opened from the cover's ⭐ asks «¿Dejar de seguir a …?» before a «Suscrito» chip
    // unfollows (following stays one tap). Opened from the chip or the ⋮ menu it is unchanged.
    var chooserFromStar by rememberSaveable { mutableStateOf(false) }
    val chooserIsCurrent = chooserSongId != null && chooserSongId == mediaMetadata?.id
    LaunchedEffect(chooserIsCurrent) {
        if (!chooserIsCurrent) {
            showSelectArtistDialog = false
            selectArtistToFollow = false
            chooserFromStar = false
            showSongPlaylistChooser = false
        }
    }
    // The channel each artist of THIS song resolved to on a tap, so its chip then reads that channel's state.
    val followChannelIds = remember(mediaMetadata?.id) { mutableStateMapOf<String, String>() }
    // Row 1666 (owner 2026-12-18: «me salen como si no estuviera suscrito»): an artist the song carries without its channel id
    // reads, live, the FOLLOWED channel of exactly that name, so «Suscrito» shows (and a tap acts on that channel) as on its page,
    // also when the account's sync marks it followed while the song plays.
    LaunchedEffect(mediaMetadata?.id) {
        val artists = mediaMetadata?.artists.orEmpty()
        for (artist in artists) {
            if (artist.name.isBlank() || PlayerArtistFollow.isChannelId(artist.id)) continue
            val key = PlayerArtistFollow.key(artist)
            launch {
                // Owner 2026-12-21 (registro31): a channel the user already confirmed for this spelling of the name.
                val alias = withContext(Dispatchers.IO) { PlayerArtistAlias.get(context, artist.name) }
                if (alias != null && followChannelIds[key] == null) followChannelIds[key] = alias
            }
            launch {
                database.followedChannelIdByName(artist.name.trim()).collect { followedId ->
                    if (followedId != null && followChannelIds[key] == null) followChannelIds[key] = followedId
                }
            }
        }
    }
    val followInFlight = remember { mutableSetOf<String>() }
    // Row 646: a channel found by NAME is confirmed before subscribing — the name match is coarse (M.I.A. → «mia»).
    var pendingFollow by remember { mutableStateOf<PendingPlayerFollow?>(null) }
    // Row 1035: the artist (and the song) whose «¿Dejar de seguir a …?» the cover's ⭐ opened.
    var pendingUnfollow by remember { mutableStateOf<Pair<String, MediaMetadata.Artist>?>(null) }
    var pendingDrop by remember { mutableStateOf<PlayerArtistDrop?>(null) }
    // Row 1607 (owner 2026-12-17): the 👎 asks «No me gusta» (the song) or «No recomendar» (the artist); the song it asked for.
    var dislikeChoiceFor by remember { mutableStateOf<String?>(null) }
    // Row 1604: the song's first artist with a YouTube channel id — the only ids recommendations and the account know.
    val dropArtistOf: (MediaMetadata) -> MediaMetadata.Artist? = { m ->
        if (m.id.isLocalMediaId() || currentSong?.song?.isLocal == true) null
        else m.artists.firstOrNull { it.id?.startsWith("UC") == true }
    }
    // Row 1604: counts the artist's likes, then opens the warning (only if the song is still the one asked for).
    val askArtistDrop: (MediaMetadata, MediaMetadata.Artist) -> Unit = { m, artist ->
        val artistId = artist.id.orEmpty()
        coroutineScope.launch {
            val liked = iad1tya.echo.music.dislike.ArtistDrop.likedSongCount(database, artistId, artist.name)
            if (mediaMetadata?.id == m.id) pendingDrop = PlayerArtistDrop(m.id, artistId, artist.name, liked)
        }
    }
    LaunchedEffect(mediaMetadata?.id) {
        pendingFollow = null
        pendingUnfollow = null
        pendingDrop = null
        dislikeChoiceFor = null
    }
    val followArtistFromPlayer: (MediaMetadata.Artist, Boolean) -> Unit = { artist, shownFollowed ->
        ActionLog.tap(ActionId.PLR_SUBSCRIBE)
        val key = PlayerArtistFollow.key(artist)
        val songId = mediaMetadata?.id
        if (songId != null && followInFlight.add(key)) {
            val notFound = context.getString(R.string.external_link_not_found)
            val searchFailed = context.getString(R.string.couldnt_load_artist)
            val appContext = context.applicationContext
            val channelIds = followChannelIds
            // Application scope: the player can fold away right after the tap, and the tap must still land.
            context.applicationScope.launch(Dispatchers.Main) {
                try {
                    when (val found = resolvePlayerArtistChannel(artist, channelIds[key])) {
                        is PlayerArtistFollow.Resolution.Known -> {
                            channelIds[key] = found.channelId
                            database.toggleFollowIfStillShown(found.channelId, artist.name, shownFollowed)
                        }
                        // Already followed: just show it. Otherwise nothing is subscribed until the user confirms. A channel that
                        // is only the first search result (not the exact name) is never taken as this artist's silently: the
                        // chip would read «Suscrito» and its next tap would unsubscribe that other channel.
                        is PlayerArtistFollow.Resolution.ByName ->
                            if (database.isPlayerArtistFollowed(found.channel.id)) {
                                if (found.exact) channelIds[key] = found.channel.id
                                // Owner 2026-12-21 (registro31: «dice que no los encuentra pero sí estoy suscrito»): followed under
                                // another name — asked, never taken silently (its «Suscrito» chip would then unfollow that channel).
                                else pendingFollow = PendingPlayerFollow(songId, key, found.channel, alreadyFollowed = true, artistName = artist.name)
                            } else {
                                pendingFollow = PendingPlayerFollow(songId, key, found.channel)
                            }
                        PlayerArtistFollow.Resolution.NotFound ->
                            Toast.makeText(appContext, notFound, Toast.LENGTH_SHORT).show()
                        // Offline or a failed request: «no se pudo cargar… revisa tu conexión», not «no existe».
                        PlayerArtistFollow.Resolution.SearchFailed ->
                            Toast.makeText(appContext, searchFailed, Toast.LENGTH_SHORT).show()
                    }
                } finally {
                    followInFlight.remove(key)
                }
            }
        }
    }
    // Row 860: the player ⋮ menu's «Suscribirme / Suscrito» goes through this door — the chip's tap, channels and chooser.
    val latestFollowArtist by rememberUpdatedState(followArtistFromPlayer)
    val followDoor = remember(mediaMetadata?.id, followChannelIds) {
        PlayerFollowDoor(
            songId = mediaMetadata?.id,
            channelIdOf = { artist -> followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) } },
            follow = { artist, shownFollowed -> latestFollowArtist(artist, shownFollowed) },
            chooseArtistToFollow = { songId ->
                chooserFromStar = false
                chooserSongId = songId
                selectArtistToFollow = true
                showSelectArtistDialog = true
            },
        )
    }
    var showDownloadOrExportDialog by rememberSaveable { mutableStateOf(false) }
    val downloadChooserMeta = mediaMetadata
    // Row 348 (C2 audit, UI_INVENTORY §20.1): «Exportar como MP3» OFF means the download button just
    // downloads — the classic player honoured it, the Aura chooser opened regardless.
    val (enableExportAsMp3) = rememberPreference(iad1tya.echo.music.constants.EnableExportAsMp3Key, true)
    val downloadDirectly: () -> Unit = {
        downloadChooserMeta?.let { meta ->
            database.transaction { insert(meta) }
            enqueueSongDownloads(
                context,
                meta.id,
                meta.title,
                isVideoSong = meta.isVideoSong,
                deferWhileLiveVideo = videoMode,
            )
            iad1tya.echo.music.reco.SoftLikeLog.record(
                context, meta.id, iad1tya.echo.music.reco.SoftLikeLog.Source.DOWNLOAD,
                meta.artists.firstOrNull()?.id, meta.artists.firstOrNull()?.name,
            ) // row 1675
        }
    }
    if (showDownloadOrExportDialog && downloadChooserMeta != null) {
        // The unified download sheet (owner 2026-10-19): the same three outputs as the chooser it replaces (sin conexión ·
        // MP3 · vídeo), now shared with the album / list buttons; a single song skips the «todas o elegir» step.
        AuraDownloadSheet(
            songs = listOf(downloadChooserMeta.toAuraDownloadItem()),
            title = downloadChooserMeta.title,
            // Row 505: the REAL state. It was hard-wired to STOPPED, so the sheet never knew the song was already
            // downloaded (no «Quitar descarga», no notice) — and the button itself removed the download on the spot.
            offlineState = download?.state
                ?: if (downloadChooserMeta.id in pendingDownloadIds) Download.STATE_QUEUED else Download.STATE_STOPPED,
            onDismiss = { showDownloadOrExportDialog = false },
            deferOfflineWhileLiveVideo = videoMode,
        )
    }
    if (showSelectArtistDialog && chooserIsCurrent && selectArtistToFollow) {
        val artists = mediaMetadata?.artists.orEmpty().filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }
        // Stays open: each row shows its own «Suscrito» and flips in place, so several can be followed in one visit.
        // Owner 2026-12-13: the ⋯ menu's glass slab (row 498), like every other floating window.
        val artistSlab = rememberAuraPanelSkin().darkGround
        ListDialog(onDismiss = { showSelectArtistDialog = false; selectArtistToFollow = false; chooserFromStar = false }) {
            itemsIndexed(items = artists, key = { _, it -> "${it.id}_${it.name}" }) { index, artist ->
                val followed by rememberPlayerArtistFollowed(
                    database,
                    followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .then(
                            if (artistSlab) {
                                Modifier
                                    .padding(horizontal = 20.dp)
                                    .fillMaxWidth()
                                    .auraGlassSegment(first = index == 0, last = index == artists.lastIndex)
                                    .heightIn(min = AuraGlassRowMinHeight)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = artist.name,
                        style = auraMenuRowLabel(),
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier
                            .weight(1f)
                            // Owner 2026-12-21 (registro31: «si toco el nombre de ellos no me deja ir»): the name opens the artist,
                            // as in the «Ver artista» chooser; the chip keeps subscribing.
                            .clickable {
                                ActionLog.tap(ActionId.PLR_ARTIST_PICK)
                                showSelectArtistDialog = false
                                selectArtistToFollow = false
                                chooserFromStar = false
                                coroutineScope.launch {
                                    val browseId = if (needsOnlineBrowseResolution(artist.id)) {
                                        withContext(Dispatchers.IO) { resolveOnlineArtistBrowseId(artist.name, artist.id) }
                                    } else {
                                        artist.id
                                    }
                                    if (!browseId.isNullOrBlank()) {
                                        navController.navigateOnce("artist/$browseId")
                                    } else {
                                        navController.navigate("search/${searchRouteArg(artist.name)}")
                                    }
                                    state.collapseAfterNavigate()
                                }
                            }
                            .padding(vertical = 12.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    AuraChip(
                        text = stringResource(if (followed) R.string.subscribed else R.string.subscribe),
                        selected = followed,
                        onClick = {
                            val songId = chooserSongId
                            if (followed && chooserFromStar && songId != null) pendingUnfollow = songId to artist
                            else followArtistFromPlayer(artist, followed)
                        },
                        // Row 836: a plain tap only. `firstTap` fires on any lift inside the chip, so a scroll or swipe that
                        // ended on it subscribed the account.
                        firstTap = false,
                    )
                }
            }
        }
    } else if (showSelectArtistDialog && chooserIsCurrent) {
        val artists = mediaMetadata?.artists.orEmpty().filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }
        val artistSlab = rememberAuraPanelSkin().darkGround
        // Row 1139 (owner 2026-12-13, «que ese submenú me diga si estoy o no suscrito»): new design, each row also shows the follow
        // chooser's own chip — the same local follow state (no request per row) and the same tap; a tap on the name still opens it.
        val followChips = newDesignOn && !isTvOrCar
        ListDialog(onDismiss = { showSelectArtistDialog = false }) {
            itemsIndexed(items = artists, key = { _, it -> "${it.id}_${it.name}" }) { index, artist ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .then(
                            if (artistSlab) {
                                Modifier
                                    .padding(horizontal = 20.dp)
                                    .fillMaxWidth()
                                    .auraGlassSegment(first = index == 0, last = index == artists.lastIndex)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        )
                        .clickable {
                            ActionLog.tap(ActionId.PLR_ARTIST_PICK)
                            showSelectArtistDialog = false
                            coroutineScope.launch {
                                val browseId = if (needsOnlineBrowseResolution(artist.id)) {
                                    withContext(Dispatchers.IO) {
                                        resolveOnlineArtistBrowseId(artist.name, artist.id)
                                    }
                                } else {
                                    artist.id
                                }
                                if (!browseId.isNullOrBlank()) {
                                    navController.navigateOnce("artist/$browseId")
                                } else {
                                    navController.navigate(
                                        "search/${searchRouteArg(artist.name)}"
                                    )
                                }
                                state.collapseAfterNavigate()
                            }
                        }
                        .heightIn(min = AuraGlassRowMinHeight)
                        // Same row height as the follow chooser's (its 48 dp chip + 4 dp).
                        .padding(horizontal = 16.dp, vertical = if (followChips) 4.dp else 8.dp),
                ) {
                    Text(
                        text = artist.name,
                        style = auraMenuRowLabel(),
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                    if (followChips) {
                        val followed by rememberPlayerArtistFollowed(
                            database,
                            followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) },
                        )
                        Spacer(Modifier.width(12.dp))
                        AuraChip(
                            text = stringResource(if (followed) R.string.subscribed else R.string.subscribe),
                            selected = followed,
                            onClick = {
                                val songId = chooserSongId
                                if (followed && chooserFromStar && songId != null) pendingUnfollow = songId to artist
                                else followArtistFromPlayer(artist, followed)
                            },
                            // Row 836: a plain tap only, as the follow chooser's chip.
                            firstTap = false,
                        )
                    }
                }
            }
        }
    }
    // Owner 2026-11-22: «Ir a la lista» with the song in several of your playlists asks which. Live, so a list the song
    // leaves while this is open drops out of it.
    if (showSongPlaylistChooser && chooserIsCurrent) {
        val playlistsSongId = chooserSongId.orEmpty()
        val songPlaylists by remember(playlistsSongId) { database.playlistsContainingSong(playlistsSongId) }
            .collectAsState(initial = emptyList())
        // Row 1139: the ⋯ menu's glass slab rows, as the artists' chooser (row 1127).
        val playlistSlab = rememberAuraPanelSkin().darkGround
        val usersPlaylists = PlayerPlaylistRoute.usersPlaylists(songPlaylists)
        ListDialog(onDismiss = { showSongPlaylistChooser = false }) {
            items(items = PlayerPlaylistRoute.usersPlaylists(songPlaylists), key = { it.id }) { playlist ->
                Text(
                    text = playlist.name,
                    style = if (playlistSlab) auraMenuRowLabel() else AuraType.MenuLabel,
                    color = AuraPalette.OnGround,
                    modifier = Modifier
                        .then(
                            if (playlistSlab) {
                                Modifier
                                    .padding(horizontal = 20.dp)
                                    .fillMaxWidth()
                                    .auraGlassSegment(
                                        first = playlist.id == usersPlaylists.firstOrNull()?.id,
                                        last = playlist.id == usersPlaylists.lastOrNull()?.id,
                                    )
                                    .heightIn(min = AuraGlassRowMinHeight)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        )
                        .clickable {
                            ActionLog.tap(ActionId.PLR_PLAYLIST_PICK)
                            showSongPlaylistChooser = false
                            navController.navigateOnce(PlayerPlaylistRoute.route(playlist.id))
                            state.collapseAfterNavigate()
                        }
                        .wrapContentHeight(Alignment.CenterVertically)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
    // Row 1607 (owner 2026-12-17): «al presionar el botón no me gusta … salgan las dos opciones a elegir … con su explicación».
    mediaMetadata?.takeIf { it.id == dislikeChoiceFor }?.let { m ->
        val artist = dropArtistOf(m)
        DefaultDialog(
            onDismiss = { dislikeChoiceFor = null },
            title = { Text(text = stringResource(R.string.dislike_choice_title)) },
            buttons = {
                TextButton(onClick = { dislikeChoiceFor = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        ) {
            DislikeChoiceRow(
                icon = AuraIcons.ThumbDown,
                title = stringResource(R.string.action_dislike),
                description = stringResource(R.string.dislike_choice_song_desc),
            ) {
                dislikeChoiceFor = null
                playerConnection.toggleDislikeCurrentSong()
            }
            if (artist != null) {
                DislikeChoiceRow(
                    icon = AuraIcons.Block,
                    title = stringResource(R.string.do_not_recommend),
                    description = stringResource(R.string.dislike_choice_artist_desc, artist.name),
                ) {
                    dislikeChoiceFor = null
                    ActionLog.tap(ActionId.PLR_DO_NOT_RECOMMEND)
                    askArtistDrop(m, artist)
                }
            }
        }
    }
    // Row 1604 (owner 2026-12-17): «No recomendar» warns first, then hides the artist from recommendations for good and takes
    // back its likes, saved albums and subscription in Aura and on the account (dislike/ArtistDrop.kt, the Novedades drop).
    pendingDrop?.takeIf { it.songId == mediaMetadata?.id }?.let { drop ->
        DefaultDialog(
            onDismiss = { pendingDrop = null },
            title = { Text(text = stringResource(R.string.do_not_recommend)) },
            content = {
                Text(
                    text = stringResource(R.string.do_not_recommend_artist_desc) + ". " +
                        pluralStringResource(R.plurals.do_not_recommend_drop_artist, drop.likedCount, drop.likedCount, drop.artistName),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            },
            buttons = {
                TextButton(onClick = { pendingDrop = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.PLR_DO_NOT_RECOMMEND_CONFIRM)
                        pendingDrop = null
                        context.applicationScope.launch {
                            val store = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context)
                            store.dislikeArtist(drop.artistId)
                            iad1tya.echo.music.dislike.ArtistDrop.apply(database, drop.artistId, drop.artistName) { store }
                        }
                    },
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
        )
    }
    // Row 1035 (owner 2026-12-09): a followed artist's ⭐ asks first; «Dejar de seguir» is the chip's own tap (Aura and the account).
    pendingUnfollow?.takeIf { it.first == mediaMetadata?.id }?.let { (_, artist) ->
        DefaultDialog(
            onDismiss = { pendingUnfollow = null },
            title = { Text(text = stringResource(R.string.player_unsubscribe_confirm, artist.name)) },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.PLR_UNSUBSCRIBE_CANCEL); pendingUnfollow = null }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.PLR_UNSUBSCRIBE_CONFIRM)
                        pendingUnfollow = null
                        followArtistFromPlayer(artist, true)
                    },
                ) {
                    Text(text = stringResource(R.string.player_unsubscribe))
                }
            },
        ) {}
    }
    // Row 646: «¿Suscribirte a <canal>?» with the channel's own name and picture, for a channel found by name only.
    pendingFollow?.takeIf { it.songId == mediaMetadata?.id }?.let { pending ->
        DefaultDialog(
            onDismiss = { pendingFollow = null },
            title = {
                Text(
                    text = if (pending.alreadyFollowed) stringResource(R.string.player_follow_same_artist, pending.channel.title)
                    else stringResource(R.string.player_subscribe_confirm, pending.channel.title),
                )
            },
            buttons = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.PLR_SUBSCRIBE_CANCEL)
                        pendingFollow = null
                        // Not that channel: the artist's search, where the right one can be found and followed.
                        if (pending.alreadyFollowed) {
                            navController.navigate("search/${searchRouteArg(pending.artistName)}")
                            state.collapseAfterNavigate()
                        }
                    },
                ) {
                    Text(text = stringResource(if (pending.alreadyFollowed) R.string.player_follow_same_artist_no else android.R.string.cancel))
                }
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.PLR_SUBSCRIBE_CONFIRM)
                        pendingFollow = null
                        followChannelIds[pending.key] = pending.channel.id
                        // Already followed: the chip only learns which channel this artist is, kept for its next songs.
                        if (pending.alreadyFollowed) PlayerArtistAlias.put(context, pending.artistName, pending.channel.id)
                        else context.applicationScope.launch(Dispatchers.Main) {
                            database.toggleFollowIfStillShown(pending.channel.id, pending.channel.title, shownFollowed = false)
                        }
                    },
                ) {
                    Text(text = stringResource(if (pending.alreadyFollowed) R.string.player_follow_same_artist_yes else R.string.subscribe))
                }
            },
        ) {
            AsyncImage(
                model = pending.channel.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape),
            )
        }
    }
    AddToPlaylistDialog(
        isVisible = showChoosePlaylistDialog,
        // The song being added, so the picker can mark the lists that already have it (owner
        // request 2026-09-15). Known without any work here — it is what is playing.
        songIdsForMembership = mediaMetadata?.id?.let { listOf(it) },
        onGetSong = {
            val meta = mediaMetadata
            if (meta == null) {
                emptyList()
            } else {
                database.withTransaction { insert(meta) }
                listOf(meta.id)
            }
        },
        onDismiss = { showChoosePlaylistDialog = false },
    )

    // ── The audio-output picker ───────────────────────────────────────────────────────────────────
    // NOT opened from here any more. It has exactly ONE owner in this shape: the queue bar
    // ([AuraQueueBar], AuraQueue.kt), which is on screen at the bottom of the player the whole time the
    // player is expanded. This player used to draw a second speaker button, ~40 dp above the first one,
    // wired to a second copy of the same [AudioDeviceBottomSheet] — "no quiero botones repetidos".
    //
    // Owner 2026-12-08: the new design does not draw that bar; its output button sits at the top right of the player, so
    // the sheet opens from here then — still from ONE button on screen.
    var showNewDesignAudioOutput by remember { mutableStateOf(false) }
    if (showNewDesignAudioOutput) {
        // Owner 2026-12-09: with the outputs, «Ecualizador» and «Sonido» (no longer in this design's ⋯) and, while this device is
        // paired, «Mis dispositivos»' controls. Only the new design's speaker opens this sheet.
        iad1tya.echo.music.echomusic.AudioDeviceBottomSheet(
            onDismiss = { showNewDesignAudioOutput = false },
            extras = {
                AuraPlayerOutputExtras(
                    navController = navController,
                    playerBottomSheetState = state,
                    onDismiss = { showNewDesignAudioOutput = false },
                )
            },
        )
    }
    // Likewise the bar's «Comentarios»: in the new design a row of the ⋯ menu opens the same sheet.
    var showNewDesignComments by rememberSaveable { mutableStateOf(false) }
    if (showNewDesignComments) {
        iad1tya.echo.music.ui.screens.CommentSheet(
            videoId = mediaMetadata?.id ?: "",
            onDismiss = { showNewDesignComments = false },
        )
    }
    // Row 1152 (owner 2026-12-13, «no quiero nada repetido en ese menú que ya se muestre en el reproductor»): whether the
    // cover's «Letra» / ⭐ and the header's «Canción | Vídeo» are drawn right now, so the ⋯ menu leaves out their rows then.
    var newDesignCoverButtonsDrawn by remember { mutableStateOf(false) }
    var newDesignPillDrawn by remember { mutableStateOf(false) }

    // ── Queue sheet ───────────────────────────────────────────────────────────────────────────────
    val dismissedBound = QueuePeekHeight +
        WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
    val queueSheetState = rememberBottomSheetState(
        dismissedBound = dismissedBound,
        expandedBound = state.expandedBound,
        collapsedBound = dismissedBound + 1.dp,
        initialAnchor = 1,
    )

    // ── "Fondo del reproductor" (PlayerBackgroundStyleKey) ────────────────────────────────────────
    // The ground of this sheet, its queue sheet and the mini pill is the ONE layer the seven values own
    // — see [rememberAuraGround]. It used to be `auraScreenBackground(bloom)`, i.e. the DEFAULT recipe
    // hard-coded, which left six of the seven inert (APPLE_MUSIC among them, the value App.kt seeds on
    // every fresh install). Nothing above this layer reads the style.
    //
    // AMOLED needs no term here any more either: "Negro puro" moves [AuraPalette.Ground] itself
    // (AuraPalette.kt), so the sheet, the queue and every other new screen go black together instead of
    // the queue alone — which is what made dragging the queue up and down flip between two grounds in
    // one gesture.
    val ground = rememberAuraGround(mediaMetadata?.id, iad1tya.echo.music.ui.player.PlayingSongCover.of(mediaMetadata))
    // Owner 2026-12-02 («reproductor estilo Tidal»): the ground no longer beats with the music. The rhythm
    // capture (Visualizer + a per-frame smoothing loop while expanded) fed only that pulse, so it is gone
    // with it; the colours are unchanged and the drift is calmer ([AURA_PLAYER_GROUND_MOTION]).

    // DESTRUCTIVE GESTURE, PRESERVED VERBATIM: dragging the sheet below the dismiss threshold stops
    // playback and wipes the queue + automix. Identical to the classic player (Player.kt:1550). One body for the sheet's
    // own drag and for a drag down that the lyrics card's scrolling page hands over (row 1196 review).
    val dismissPlayerSheet: () -> Unit = {
        ActionLog.tap(ActionId.MINI_DISMISS)
        // Row 733 (audit P22B): snapshot the queue BEFORE the wipe so «Cola cerrada · Deshacer» can put it back.
        // Not offered in remote-control mirror mode nor to a Listen Together guest — see DismissedQueueUndoRule.canOffer.
        iad1tya.echo.music.playback.DismissedQueueUndo.capture(playerConnection.service)
        // Audit R1: the queue ends here — a radio seed still in flight must not land in whatever is played next.
        playerConnection.service.queueGeneration++
        playerConnection.service.clearAutomix()
        playerConnection.player.stop()
        playerConnection.player.clearMediaItems()
    }
    // Row 1196: the lyrics card's scrolling page hands the drags it cannot use to the player sheet and the queue. Review 2: it
    // lives HERE, outside the sheet's content (which leaves composition at the collapsed rest), so a drag it handed over always
    // ends through the sheet — fling and dismiss included — and nothing is left half way when the page or the card goes.
    val lyricsCardScrollConnection = remember(state, queueSheetState) {
        AuraPlayerScrollConnection(state, queueSheetState, coroutineScope, onDismiss = { dismissPlayerSheet() }) {
            state.isExpanded && !queueSheetState.isExpanded
        }
    }
    DisposableEffect(lyricsCardScrollConnection) {
        onDispose { lyricsCardScrollConnection.letGo() }
    }

    BottomSheet(
        state = state,
        modifier = modifier,
        background = {
            // Row 1139 (owner 2026-12-13, «no se ven de cristal translúcido, son de un color sólido»): a window opened from the
            // player blurs the player's haze source, which held only what is drawn OVER this ground; where nothing is drawn haze
            // fills with the glass' opaque background colour, so a short window over the lower half was a solid slab. The ground
            // is a source of the same state too, under the content (zIndex -1). New design only (not TV / car).
            val groundHaze = LocalPlayerSheetHazeState.current?.takeIf { newDesignOn && !isTvOrCar }
            AuraGroundLayer(
                ground,
                // Split pane: the ground stays inside the player's CARD. Left full-pane it tinted the status-bar strip
                // above the card while the frame was still translucent — the flash at the top of the flip (owner 2026-10-20).
                modifier = (if (groundHaze != null) Modifier.hazeSource(groundHaze, zIndex = -1f) else Modifier).then(
                    if (widePlayerMode != null && widePlayerMode.split) {
                        Modifier.clip(AuraSplitPaneCardShape(widePlayerMode.cardTopInset, widePlayerMode.cardBottomInset))
                    } else {
                        Modifier
                    },
                ),
                // Row 1028: the song playing's own flat tone, also beside a page that wears its own (split pane).
                base = AuraPalette.PlayerGround,
                motion = AURA_PLAYER_GROUND_MOTION,
                // Row 1065 (review): the split pane's card too, now that the page beside it and the frame fade on every frame.
                drawnBase = if (newDesignOn && !isTvOrCar) { { AuraPalette.PlayerGroundDrawn } } else null,
                // Row 1022: any width (not TV / car) — the app's flat colour is the wide player's ground too.
                recipe = auraNewDesignGroundRecipe(newDesignOn && !isTvOrCar, ground.style, ground.recipe),
            )
        },
        // The destructive gesture: [dismissPlayerSheet] above (stops playback, wipes the queue + automix).
        onDismiss = dismissPlayerSheet,
        // Row 1304: the mini's cover flying into the artwork (null: the fade, as before).
        overlay = if (miniHero != null) {
            {
                AuraMiniCoverFlight(
                    hero = miniHero,
                    queue = queueSheetState,
                    url = mediaMetadata?.thumbnailUrl,
                    seed = mediaMetadata?.id,
                    fallbackUrl = youtubeCoverOrFallback(mediaMetadata?.id, null),
                )
            }
        } else null,
        contentWidth = widePlayerMode?.takeIf { it.split }?.paneWidth ?: Dp.Unspecified,
        collapsedContent = {
            // Was the CLASSIC [MiniPlayer] verbatim — which is why Liquid Glass kept appearing inside
            // the new player: the classic mini reads MiniPlayerBackgroundStyleKey, and the one-time
            // high-tier migration in App.kt:810-822 had set that key to LIQUID_GLASS. [AuraMiniPlayer]
            // is the render's `.mi` pill and samples no glass at all. Same position/duration state,
            // same single-video-surface contract.
            // Owner 2026-12-05: the pill keeps its glass for as long as it shows during the sheet drag. Derived, so
            // this content recomposes twice per gesture, not once per frame (HALLAZGO-027).
            val miniGlassLive by remember(state) { derivedStateOf { BottomSheetVisuals.miniAlpha(state.progress) > 0f } }
            // Row 1156: the fold slide of the new design's phone pill; derived, so it flips twice per slide, not per frame.
            val miniGlassMoving by remember(state) { derivedStateOf { state.slidingToFoldRest } }
            AuraMiniPlayer(
                positionState = positionState,
                durationState = durationState,
                shouldBindVideoSurface = state.isCollapsed && !LocalIsInPipMode.current,
                // Mismo criterio que la superficie de vídeo: mientras la hoja está expandida esta
                // píldora es una franja invisible arriba, y sus gestos no deben existir. Ver
                // [AuraMiniPlayer.gesturesEnabled].
                gesturesEnabled = state.isCollapsed,
                glassLive = miniGlassLive,
                glassMoving = { miniGlassMoving },
                coverHero = miniHero,
            )
        },
    ) {
        // ── LOS TRES BLOQUES DEL REPRODUCTOR, DECLARADOS UNA SOLA VEZ ─────────────────────────────
        // PLAYER-SHEET HAZE SOURCE (owner 2026-08-31: "la transparencia tiene que ver la parte de
        // atrás DEL REPRODUCTOR"): this Box is what an overlay menu opened FROM the player must
        // sample — not the NavHost under it (which left Home visible behind the glass: the "no
        // lógica" the owner reported). Marked as a haze source when MainActivity provided
        // LocalPlayerSheetHazeState; overlay hosts read it via LocalOverlayHazeState (player
        // source first, shell source as the fallback for menus over normal screens).
        val playerSheetHazeSource = LocalPlayerSheetHazeState.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (playerSheetHazeSource != null) {
                        Modifier.haze(playerSheetHazeSource)
                    } else {
                        Modifier
                    },
                ),
        ) {
        // Cabecera, portada y controles are local content blocks, exactly as the classic player keeps
        // its `controlsContent` (Player.kt:1525). Every arrangement below CALLS them; none re-draws
        // them. That is what makes "el mismo reproductor, girado" true rather than a claim: there is no
        // landscape copy of the transport that can drift from the portrait one, and adding a control
        // adds it to every device class at once.
        //
        // They capture the state read above. They are NOT `remember`ed — a remembered composable lambda
        // would pin the captured values to the composition that created it.

        // GESTURE: swipe UP anywhere on the player body drags the queue sheet open. Mirrors the classic
        // implementation (Player.kt:3459) — only clearly-upward drags are claimed, so the parent sheet's
        // own downward collapse/dismiss still works. Hoisted to a val so BOTH arrangements carry it: it
        // used to live on the portrait Column, i.e. rotating lost it.
        val openQueueOnSwipeUp = Modifier.pointerInput(queueSheetState, state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    if (overSlop < 0f && state.isExpanded && !isFullScreen && !queueSheetState.isExpanded) {
                        change.consume()
                        queueSheetState.dispatchRawDelta(overSlop)
                    }
                }
                if (drag != null) {
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPointerInputChange(drag)
                    verticalDrag(drag.id) { change ->
                        velocityTracker.addPointerInputChange(change)
                        queueSheetState.dispatchRawDelta(change.positionChange().y)
                        change.consume()
                    }
                    queueSheetState.performFling(-velocityTracker.calculateVelocity().y, null)
                }
            }
        }

        // One door for every navigation that starts in the player (album, artist, playlist). Owner 2026-10-18:
        // «que la exploración sea lo más lógica posible». Going to the page you are ALREADY on used to push a
        // second copy of it, so Back needed two presses to leave; now the player just folds away over it.
        // (Hoisted 2026-12-08 so the new design's header and menu share it with the controls.)
        val navigateFromPlayer: (String) -> Unit = { route ->
            navController.navigateOnce(route)
            state.collapseAfterNavigate()
        }
        // The player's one way to an artist: the artist line (controls) and the new design's header photo (owner 2026-12-08),
        // and each photo of its fanned-out artists (owner 2026-12-09).
        val openArtistPage: (MediaMetadata.Artist) -> Unit = { artist ->
            coroutineScope.launch {
                val browseId = if (needsOnlineBrowseResolution(artist.id)) {
                    withContext(Dispatchers.IO) {
                        resolveOnlineArtistBrowseId(artist.name, artist.id)
                    }
                } else {
                    artist.id
                }
                if (!browseId.isNullOrBlank()) {
                    navigateFromPlayer("artist/$browseId")
                } else {
                    navController.navigate(
                        "search/${searchRouteArg(artist.name)}"
                    )
                    state.collapseAfterNavigate()
                }
            }
        }
        val goToArtistOf: (MediaMetadata) -> Unit = { meta ->
            val named = meta.artists.filter { it.name.isNotBlank() }
            if (named.size > 1) {
                chooserSongId = meta.id
                showSelectArtistDialog = true
            } else if (named.isNotEmpty()) {
                openArtistPage(named.first())
            }
        }
        // «Ir a la lista» with several of your lists: the chooser, tied to its song (the chip and the new design's menu).
        val openSongPlaylistChooser: (MediaMetadata) -> Unit = { meta ->
            chooserSongId = meta.id
            showSongPlaylistChooser = true
        }

        // The lyrics' own menu (offset, provider…), from either design's header while the lyrics are open.
        val openLyricsMenu: () -> Unit = {
            ActionLog.tap(ActionId.PLR_LYRICS_MENU)
            mediaMetadata?.let { meta ->
                menuState.show {
                    iad1tya.echo.music.ui.menu.LyricsMenu(
                        lyricsProvider = { currentLyrics },
                        songProvider = { currentSong?.song },
                        mediaMetadataProvider = { meta },
                        onDismiss = menuState::dismiss,
                        onShowOffsetDialog = {
                            bottomSheetPageState.show {
                                ShowOffsetDialog(songProvider = { currentSong?.song })
                            }
                        },
                    )
                }
            }
        }

        // ── Cabecera ──────────────────────────────────────────────────────────────────────────────
        // The full-view / split flip and the chevron: one body for both designs' headers (row 1998).
        val playerPaneButtons: @Composable () -> Unit = {
            if (widePlayerMode != null) {
                // Owner 2026-10-15 (Spotify, top-left of the player): flips between the split pane and the
                // full-screen player. Remembered (AuraWidePlayerSplitKey).
                AuraIconButton(
                    icon = if (widePlayerMode.split) AuraIcons.FullView else AuraIcons.SplitView,
                    contentDescription = if (widePlayerMode.split) {
                        stringResource(R.string.cd_player_full_view)
                    } else {
                        stringResource(R.string.cd_player_split_view)
                    },
                    onClick = widePlayerMode.onToggle,
                    size = 20.dp,
                    tint = AuraPalette.OnGround.copy(alpha = 0.6f),
                    // Row 513 (owner 2026-10-29, unfolded: «el botón de arriba a la izquierda para el reproductor en
                    // pantalla completa falla»): the header sits inside the sheet's own drag and the queue's swipe-up,
                    // so a plain clickable is cancelled by the slightest roll of the thumb — the same «hay que tocarlo
                    // varias veces» as play/pause (rows 372/396). It fires on lift, like them.
                    firstTap = true,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
            }
            AuraIconButton(
                icon = AuraIcons.ChevronDown,
                contentDescription = stringResource(R.string.cd_minimize_player),
                onClick = { state.collapseSoft() },
                size = 22.dp,
                tint = AuraPalette.OnGround.copy(alpha = 0.6f),
                firstTap = true,
                // D-pad: a remote cannot drag the sheet down, so this is the ONLY way off the player
                // on a TV. It has to be reachable and it has to show the ring.
                modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
            )
        }
        val headerContent: @Composable (Modifier) -> Unit = { headerModifier ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = headerModifier,
            ) {
                playerPaneButtons()
                // The centre of the header carries what [Thumbnail]'s own portrait header used to carry for
                // this shape — "Reproduciendo desde <álbum / cola>" and the Listen Together banner — plus the
                // hi-res badge. Two single lines of technical type instead of two lines of `titleMedium`
                // inside the artwork slot, so the cover gets the height back (see report 4).
                Column(
                    // Reserve space for pinned top-right Cast (~48dp, matches its touch target) so long
                    // album titles never run under the icon. Cast stays TopEnd overlay (owner rule);
                    // hidden with inline lyrics so this spacer only matters when Cast can show.
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp, end = if (showInlineLyrics) 4.dp else CAST_TOUCH_TARGET),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Owner 2026-12-02 («reproductor estilo Tidal»): ONE tappable quality badge for every track (it used to
                    // be `◆ HI-RES`, above CD only). The tap shows what used to be on screen all the time — the format
                    // read-out (moved from the row under the title) and EQ / V.SEGURO (moved from between the times).
                    techInfo.badge?.let { badge ->
                        val toggleQualityDetail = {
                            ActionLog.tap(ActionId.PLR_QUALITY_BADGE)
                            showQualityDetail = !showQualityDetail
                        }
                        AuraTechnicalText(
                            text = badge,
                            color = if (techInfo.isHiRes) AuraPalette.Teal else AuraPalette.OnGroundMuted,
                            modifier = Modifier
                                .tvFocusable(isTvOrCar, RoundedCornerShape(8.dp))
                                // Rows 372/396: fires on lift even if the thumb rolls; the clickable keeps the semantics.
                                .unstealableClick(toggleQualityDetail)
                                .clickable(role = Role.Button, onClick = toggleQualityDetail)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AuraPalette.OnGround.copy(alpha = 0.08f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        AnimatedVisibility(
                            visible = showQualityDetail,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            AuraQualityDetail(techInfo.chips)
                        }
                    }
                    // Row 995 (owner 2026-12-06): with the queue started from a list, the line names that list and opens it.
                    // Not while this player mirrors another device (row 537): this device's queue is not what is shown.
                    val sourceDoor = sourceRoute?.takeIf {
                        PlayerPlaylistRoute.sourceDoorShown(listenTogetherRole != RoomRole.NONE, remoteActive, queueTitle)
                    }
                    // A live session outranks the queue title: it is state the user can act on.
                    val contextLine = when (listenTogetherRole) {
                        RoomRole.HOST -> "ESCUCHA COMPARTIDA · ANFITRIÓN"
                        RoomRole.GUEST -> "ESCUCHA COMPARTIDA"
                        else -> (if (sourceDoor != null) queueTitle else (mediaMetadata?.album?.title ?: queueTitle))?.takeIf { it.isNotBlank() }
                    }
                    if (contextLine != null) {
                        val openSource = {
                            ActionLog.tap(ActionId.PLR_SOURCE_LIST)
                            sourceDoor?.let { navController.navigateOnce(it) }
                            state.collapseAfterNavigate()
                        }
                        AuraTechnicalText(
                            text = contextLine,
                            color = if (listenTogetherRole != RoomRole.NONE) AuraPalette.Violet
                            else AuraPalette.OnGroundFaint,
                            // No padding: the line keeps its size with or without the door (the header never moves under the cover).
                            modifier = if (sourceDoor == null) Modifier else Modifier
                                .tvFocusable(isTvOrCar, RoundedCornerShape(8.dp))
                                .unstealableClick(openSource)
                                .clickable(role = Role.Button, onClick = openSource),
                        )
                    }
                    // Row 2120: the song's source, a line of its own so a list's name never loses its room (nor its tap) to it.
                    playingSource?.let { AuraPlayingSourceLine(it, AuraType.Technical, AuraPalette.OnGroundFaint) }
                    // Row 537: above the cover — «Sonando en <dispositivo> · Continuar aquí». The timeline and the buttons below
                    // already control that device; this brings the playback to THIS one, from the same second.
                    remoteTarget?.let { remote ->
                        AuraTechnicalText(
                            text = stringResource(
                                R.string.device_sync_remote_chip,
                                remote.deviceName.ifBlank { "—" },
                            ).uppercase(),
                            color = AuraPalette.Teal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { ActionLog.tap(ActionId.PLR_CONTINUE_HERE); RemotePlayback.continueHere() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    // Row 734: a running sleep timer shows here with its countdown; a tap turns it off or extends it.
                    AuraSleepTimerChip(visible = state.isExpanded)
                    // Row 795: while it goes on with offline music only (the session or the manual switch); a tap explains it.
                    AuraOfflinePlaybackChip(playsHere = !isCasting)
                }
                if (showInlineLyrics) {
                    // §2.1 — the lyrics header controls only exist while the lyrics are open.
                    AuraIconButton(
                        icon = AuraIcons.Lyrics,
                        contentDescription = stringResource(R.string.cd_lyrics_full_screen),
                        onClick = { ActionLog.tap(ActionId.PLR_LYRICS_FULL); isFullScreen = !isFullScreen },
                        firstTap = true,
                        size = 20.dp,
                        tint = if (isFullScreen) AuraPalette.Teal else AuraPalette.OnGround.copy(alpha = 0.6f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    // The lyrics menu door stays ONLY while the lyrics are open. In the normal view the
                    // pinned top-right Cast owns that corner — the old "Más opciones" button sat directly
                    // behind it (owner request: remove it, leave only Cast). The player menu survives the
                    // removal: the queue header's "Más opciones" (Queue.kt) and the queue bar's more
                    // button (QueueHost onMore below) both still open it.
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.cd_lyrics_menu),
                        onClick = openLyricsMenu,
                        firstTap = true,
                        size = 22.dp,
                        tint = AuraPalette.OnGround.copy(alpha = 0.6f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
            }
        }

        // Owner 2026-12-03 («como Spotify»): «Acerca del artista» under the lyrics here and in the full-screen lyrics (not on a TV
        // or car screen); its card opens the artist page like the player's other doors out.
        val lyricsFooter: (@Composable () -> Unit)? = if (isTvOrCar) {
            null
        } else {
            {
                AuraLyricsFooter(onOpenArtist = { id ->
                    openLibraryArtist(id) { state.collapseAfterNavigate() }
                })
            }
        }

        // ── Portada / letra. THE ARTWORK AREA IS THE CLASSIC [Thumbnail] ──────────────────────────
        // Canvas is content, not decoration: [Thumbnail] is the composable that hosts the animated
        // canvas (CanvasArtworkPlayer), the cover carousel, the double-tap seek with its
        // accumulating multiplier, the centre double-tap play/pause, the seek overlay, the
        // rotating cover, the hidden-thumbnail placeholder and the playback-error retry. Rebuilding
        // it would have meant rebuilding ~55 gestures; reusing it keeps every one of them.
        //
        // `isLandscape` is handed to [Thumbnail] in the wide arrangements: it is that composable's own
        // parameter for "this slot is short and wide" and it changes the cover sizing AND drops the
        // status-bar padding it adds in portrait. The wide arrangement below passes it; portrait does
        // not, which is exactly what the classic player does (`isLandscape = true` at Player.kt:3061).
        val artworkContent: @Composable (Modifier) -> Unit = { artworkModifier ->
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier = artworkModifier
                    // GESTURE, restored from the classic player (Player.kt:3336 portrait / :3051 and
                    // :3077 wide): while the LYRICS are full screen the artwork slot swipes to change
                    // song. The Aura shape never had it — in portrait either. It is armed by the same
                    // `isFullScreen` term the classic uses, and in that state this slot is drawing the
                    // lyrics, so it does not fight the cover carousel's own horizontal drag.
                    .SwipeGesture(
                        enabled = isFullScreen,
                        onSwipeRight = { if (!isListenTogetherGuest) { ActionLog.tap(ActionId.PLR_SWIPE_PREV); playerConnection.seekToPrevious() } },
                        onSwipeLeft = { if (!isListenTogetherGuest) { ActionLog.tap(ActionId.PLR_SWIPE_NEXT); playerConnection.seekToNext() } },
                    )
                    // Row 1304: where the mini's cover lands (the slot's centred square), hidden while it flies.
                    .then(miniHero?.playerSlot() ?: Modifier),
            ) {
                if (showInlineLyrics) {
                    // Owner 2026-10-13 ("las letras: no funciona el botón de pantalla completa"): while the
                    // full-screen overlay below is up it draws its OWN lyrics view, so this slot must not
                    // compose a second one (two lyric tickers under one screen = needless heat/battery).
                    if (!isFullScreen) {
                        Box(Modifier.fillMaxSize().padding(horizontal = AuraSpacing.Gutter)) {
                            AuraLyricsInk(playerFace = newDesignPortrait) {
                                InlineLyricsView(
                                    mediaMetadata = mediaMetadata,
                                    showLyrics = true,
                                    positionProvider = { sliderPosition ?: if (isCasting) castPosition else null },
                                    footer = lyricsFooter,
                                )
                            }
                        }
                    }
                    if (isFullScreen && enableLyricsThumbnailPlayPause) {
                        // §2.1 — the 56 dp cover doubles as play/pause while the lyrics are full screen.
                        AuraArtwork(
                            size = 56.dp,
                            placeholderSeed = mediaMetadata?.id,
                            modifier = Modifier
                                .padding(AuraSpacing.Gutter)
                                .clip(AuraShapes.Artwork)
                                // A Listen Together guest cannot pause the room from the cover (keyed so a later role change restarts it).
                                .pointerInput(isListenTogetherGuest) {
                                    detectTapGestures { if (!isListenTogetherGuest) playerConnection.togglePlayPause() }
                                },
                        ) {
                            AuraStableCoverImage(
                                url = mediaMetadata?.thumbnailUrl?.listCoverUrl(),
                                // "Recortar las portadas" (CropAlbumArtKey, default OFF), as every
                                // classic renderer does — Thumbnail.kt:341 is the counterpart of this
                                // very cover. Hard-coded Crop here was one of the three new-UI sites
                                // that ignored the switch. HALLAZGO-057: VIDEO covers always fill
                                // the frame regardless of the preference.
                                contentScale = if (cropAlbumArt || mediaMetadata?.isVideoSong == true) ContentScale.Crop else ContentScale.Fit,
                                decodeTo = null,
                                seed = mediaMetadata?.id,
                                brandWhenMissing = true,
                                brandSmall = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                } else if (showVideoSurface) {
                    // The video takes the artwork slot and NOTHING else moves: the header, the title
                    // block, the whole new transport and the new mini stay exactly where they are, so
                    // turning video on no longer swaps the entire player (and with it, the glass).
                    // In PiP the fullscreen overlay in MainActivity owns the one surface — binding a
                    // second TextureView here is what used to freeze the picture on PiP exit.
                    // The way OUT of video is the SAME quick-access button that is the way in, a few dp
                    // below and lit teal — not a second copy pinned to this corner. Two toggles for one
                    // preference, both on screen at once, is the complaint this round is about.
                    if (!inPipMode) {
                        // Keep the cover over the TextureView until the first decoded frame so A/V
                        // swap does not flash black while the muxed stream is still preparing.
                        val hasFirstVideoFrame = rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)
                        // Owner 2026-12-08: the quality the card's button names — the decoded frame's, so it never lies.
                        var videoQualityHeight by remember(videoUrl) { mutableStateOf(0) }
                        DisposableEffect(playerConnection.player, videoUrl, mediaMetadata?.id) {
                            val p = playerConnection.player
                            videoQualityHeight = VideoModePlanning.videoFrameQualityHeight(p.videoSize.width, p.videoSize.height)
                            val listener = object : Player.Listener {
                                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                                    videoQualityHeight = VideoModePlanning.videoFrameQualityHeight(videoSize.width, videoSize.height)
                                }
                            }
                            p.addListener(listener)
                            onDispose { p.removeListener(listener) }
                        }
                        Box(
                            // Registry 1020: on a wide window the card sits right under the header, so the slot wraps it.
                            modifier = if (newDesignWideVideo) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            // Owner 2026-12-08 (his photo): the video in a rounded 16:9 card, its quality and «Pantalla completa»
                            // in the top corner.
                            // Owner 2026-12-09 (registry 1020, his phone / open-foldable references): with the new design the card
                            // is a FRACTION of the width, centred where the cover sits, and wears the cover's own corners.
                            val newDesignVideoCard = newDesignPortrait || newDesignWideVideo
                            val videoCardShape = if (newDesignVideoCard) {
                                RoundedCornerShape(NEW_DESIGN_VIDEO_COVER_RADIUS * AuraPalette.coverCorners.scale)
                            } else AuraShapes.PlayerArtwork
                            Box(
                                Modifier
                                    .fillMaxWidth(
                                        when {
                                            newDesignPortrait -> NEW_DESIGN_VIDEO_WIDTH
                                            newDesignWideVideo -> NEW_DESIGN_WIDE_VIDEO_WIDTH
                                            else -> 1f
                                        },
                                    )
                                    .aspectRatio(16f / 9f)
                                    // The cover's own measured Tidal shadow (Thumbnail.kt, registry 1020).
                                    .then(if (newDesignVideoCard) Modifier.tidalCoverLift(videoCardShape) else Modifier)
                                    .clip(videoCardShape)
                                    .background(Color.Black),
                            ) {
                                PlayerVideoSurface(
                                    playerConnection = playerConnection,
                                    modifier = Modifier.fillMaxSize(),
                                    videoUrl = videoUrl,
                                )
                                if (!hasFirstVideoFrame) {
                                    AuraStableCoverImage(
                                        url = mediaMetadata?.thumbnailUrl,
                                        // HALLAZGO-057: this overlay covers the VIDEO surface — the
                                        // video's own thumbnail always fills the slot (Crop).
                                        contentScale = if (cropAlbumArt || mediaMetadata?.isVideoSong == true) ContentScale.Crop else ContentScale.Fit,
                                        decodeTo = null,
                                        seed = mediaMetadata?.id,
                                        brandWhenMissing = true,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                AuraVideoCardButtons(
                                    playerConnection = playerConnection,
                                    videoHeight = videoQualityHeight,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                                )
                            }
                        }
                    }
                } else {
                    // Read when called, never here: a read here recomposed this whole artwork block on every move
                    // of the scrubber (sliderPosition changes per drag event).
                    val sliderPositionProvider = remember { { sliderPosition } }
                    Thumbnail(
                        sliderPositionProvider = sliderPositionProvider,
                        modifier = Modifier.nestedScroll(state.preUpPostDownNestedScrollConnection),
                        isPlayerExpanded = { state.isExpanded },
                        // [Thumbnail]'s own "this slot is short and wide" parameter — it centres the
                        // cover vertically, drops the portrait status-bar padding and re-runs its size
                        // maths for a landscape slot. Passed for exactly the shapes the classic player
                        // passes it for (Player.kt:3061 / :3099), so the cover is not a portrait square
                        // squashed sideways.
                        isLandscape = useWideShape,
                        isListenTogetherGuest = isListenTogetherGuest,
                        // Owner 2026-12-08: the new design's cover is TIDAL's — square, 24 dp side margins, slight rounding.
                        tidalCover = newDesignPortrait,
                        // THIS is what makes the artwork and the canvas appear at all. [Thumbnail] used to
                        // hide its whole cover/carousel/canvas block whenever the background style was
                        // APPLE_MUSIC and the layout was not landscape — a rule that belongs to the CLASSIC
                        // portrait player, which paints the cover full-screen as its background. This shape
                        // paints `auraScreenBackground(bloom)` and no full-screen cover, so inheriting that
                        // rule left an empty weight(1f) box at the shipped default (App.kt:604 seeds
                        // APPLE_MUSIC on every fresh install). Declaring the host fixes it for ALL SEVEN
                        // style values at once instead of special-casing one.
                        host = ThumbnailHost.OPAQUE_DARK,
                        // P22A: the error card's next step («Ver música sin conexión», «Iniciar sesión») leaves the player
                        // through the same door as every other navigation that starts here.
                        onPlaybackErrorNavigate = { route ->
                            navController.navigateOnce(route)
                            state.collapseAfterNavigate()
                        },
                    )
                    // Canvas animates in Thumbnail; no on-screen "CANVAS EN MOVIMIENTO" badge (owner).
                    val coverMeta = mediaMetadata
                    if (newDesignPlayer && coverMeta != null) {
                        // Row 1035 (owner 2026-12-09): «Letra» and the artist's ⭐ on the cover (the song's cover only: the
                        // video card and the open lyrics take this branch's place). The ⭐ reads the song's artists as the chip
                        // does (review of row 1035): all followed = filled «Suscrito», some = half «Suscrito a N de M», none =
                        // outline «Suscribirme». One artist: follow, or «¿Dejar de seguir a …?»; several: the chip's dialog,
                        // each with its state, whose «Suscrito» asks the same question when opened from here.
                        val coverArtists = coverMeta.artists.filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }
                        val firstArtist = coverArtists.firstOrNull()
                        val coverFollowedEach = coverArtists.map { artist ->
                            androidx.compose.runtime.key(PlayerArtistFollow.key(artist)) {
                                rememberPlayerArtistFollowed(
                                    database,
                                    followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) },
                                ).value
                            }
                        }
                        val coverStar = PlayerArtistFollow.several(coverFollowedEach)
                        val firstFollowed = coverFollowedEach.firstOrNull() == true
                        // «Portada giratoria» clips the cover to a turning clover: the circles move inside it (Thumbnail's own key).
                        val rotatingCover by iad1tya.echo.music.utils.rememberPerfGatedBoolean(
                            iad1tya.echo.music.constants.RotatingThumbnailKey,
                            defaultValue = false,
                        )
                        AuraCoverCornerButtons(
                            coverRadius = NEW_DESIGN_VIDEO_COVER_RADIUS * AuraPalette.coverCorners.scale,
                            clover = rotatingCover,
                            star = if (firstArtist == null) null else coverStar,
                            lyricsLabel = stringResource(R.string.queue_tab_lyrics),
                            starLabel = when (coverStar) {
                                PlayerArtistFollow.Several.ALL -> stringResource(R.string.subscribed)
                                PlayerArtistFollow.Several.SOME -> stringResource(
                                    R.string.player_artists_some_subscribed,
                                    coverFollowedEach.count { it },
                                    coverFollowedEach.size,
                                )
                                PlayerArtistFollow.Several.NONE -> stringResource(R.string.subscribe)
                            },
                            onLyrics = {
                                ActionLog.tap(ActionId.PLR_COVER_LYRICS)
                                showInlineLyrics = true
                            },
                            onStar = {
                                ActionLog.tap(ActionId.PLR_COVER_STAR)
                                when {
                                    firstArtist == null -> Unit
                                    coverArtists.size > 1 -> {
                                        followDoor.chooseArtistToFollow(coverMeta.id)
                                        chooserFromStar = true
                                    }
                                    firstFollowed -> pendingUnfollow = coverMeta.id to firstArtist
                                    else -> followArtistFromPlayer(firstArtist, false)
                                }
                            },
                            onDrawn = { newDesignCoverButtonsDrawn = it },
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }
        }

        // The download button of the quick row and, in the split pane, of the new design's bottom row (row 1998): one body.
        val downloadButton: @Composable (MediaMetadata, Dp, Color, Boolean, Modifier) -> Unit = { meta, glyph, ink, interactive, modifier ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.sizeIn(
                    minWidth = AuraSpacing.MinTouchTarget,
                    minHeight = AuraSpacing.MinTouchTarget,
                ),
            ) {
                // Row 893: a cloud song is the user's own file, but it downloads like an online one (it is not on the phone).
                val isLocalTrack = meta.id.isLocalMediaId() || currentSong?.song?.isLocal == true
                val isPhoneTrack = isLocalTrack && !meta.id.isCloudMediaId()
                val isVideo = meta.isVideoSong
                val songId = meta.id
                val audioDl = download
                val videoDl = videoCompanionDownload
                val isExporting = exportingSongIds.split(',').any { it.trim() == songId }
                val isExported = exportedSongIds.split(',').any { it.trim() == songId } ||
                    exportedVideoIds.split(',').any { it.trim() == songId }
                val downloadDeferred = songId in pendingDownloadIds
                val downloadActive = !isPhoneTrack && !downloadsPaused && (
                    audioDl?.state == Download.STATE_QUEUED ||
                        audioDl?.state == Download.STATE_DOWNLOADING ||
                        (isVideo && (
                            videoDl?.state == Download.STATE_QUEUED ||
                                videoDl?.state == Download.STATE_DOWNLOADING
                            ))
                    )
                val downloadHeld = !isPhoneTrack && (
                    downloadDeferred ||
                        (downloadsPaused && (
                            (audioDl != null &&
                                audioDl.state != Download.STATE_COMPLETED &&
                                audioDl.state != Download.STATE_FAILED) ||
                                (isVideo && videoDl != null &&
                                    videoDl.state != Download.STATE_COMPLETED &&
                                    videoDl.state != Download.STATE_FAILED)
                            ))
                    )
                val downloadBusy = downloadActive || downloadDeferred
                val downloadDone = isPhoneTrack ||
                    audioDl?.state == Download.STATE_COMPLETED
                val liveAudioPct by remember(liveDownloadProgressState, songId) {
                    derivedStateOf { liveDownloadProgressState.value[songId] }
                }
                val liveVideoPct by remember(liveDownloadProgressState, songId) {
                    derivedStateOf { liveDownloadProgressState.value[videoDownloadMediaId(songId)] }
                }
                val downloadProgressFraction = run {
                    val audioPct = liveAudioPct
                        ?: audioDl?.percentDownloaded
                        ?: -1f
                    val videoPct = if (isVideo) {
                        liveVideoPct
                            ?: videoDl?.percentDownloaded
                            ?: -1f
                    } else {
                        -1f
                    }
                    when {
                        isVideo && audioPct >= 0f && videoPct >= 0f ->
                            ((audioPct + videoPct) / 2f / 100f).coerceIn(0f, 1f)
                        audioPct >= 0f -> (audioPct / 100f).coerceIn(0f, 1f)
                        isVideo && videoPct >= 0f -> (videoPct / 100f).coerceIn(0f, 1f)
                        else -> null
                    }
                }
                val exportProgressFraction = liveExportProgress[songId]
                    ?.takeIf { it >= 0f }
                    ?.let { (it / 100f).coerceIn(0f, 1f) }
                val isActivelyTransferring = downloadActive || isExporting
                val isDeferredOnly = downloadDeferred && !downloadActive
                val progressFraction = when {
                    isExporting -> exportProgressFraction
                    downloadActive -> downloadProgressFraction
                    else -> null
                }
                val doneChrome = downloadDone || (isExported && !isActivelyTransferring && !isDeferredOnly)
                AuraIconButton(
                    icon = AuraIcons.Download,
                    contentDescription = stringResource(
                        if (doneChrome) R.string.filter_downloaded else R.string.action_download,
                    ),
                    onClick = {
                        ActionLog.tap(ActionId.PLR_DOWNLOAD)
                        when {
                            isPhoneTrack -> Unit
                            isExporting -> Unit
                            // Row 505 (owner 2026-10-29: «toco el botón de descargar por error o por capricho en una
                            // canción ya descargada, que me avise»): a tap on a song that is downloading, held, or
                            // already downloaded (offline, MP3 or video) used to REMOVE the download on the spot,
                            // silently. It now opens the sheet, which says what exists and in which lists the song
                            // is, and removes only after a confirmation.
                            downloadBusy || downloadDone || downloadHeld || isExported ->
                                showDownloadOrExportDialog = true
                            !enableExportAsMp3 -> downloadDirectly()
                            else -> showDownloadOrExportDialog = true
                        }
                    },
                    firstTap = true,
                    interactive = interactive,
                    size = glyph,
                    tint = if (doneChrome) transportAccent
                    else if (isDeferredOnly) AuraPalette.Teal.copy(alpha = 0.85f)
                    else ink,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
                if (isActivelyTransferring) {
                    // Ring hugs the glyph (~28 dp). MinTouchTarget (48 dp) is the hit box
                    // on the parent, not the spinner — a 48 dp halo dwarfed the row.
                    val downloadRing = glyph + 8.dp
                    if (progressFraction != null) {
                        CircularProgressIndicator(
                            progress = { progressFraction },
                            modifier = Modifier.size(downloadRing),
                            strokeWidth = 2.dp,
                            color = AuraPalette.Teal,
                            trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                        )
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(downloadRing),
                            strokeWidth = 2.dp,
                            color = AuraPalette.Teal,
                            trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                        )
                    }
                }
            }
        }
        val openQuickSearch: () -> Unit = {
            // Compact Spotlight-style panel (owner 2026-10-18); it grows with the results and stays above the keyboard.
            bottomSheetPageState.show(spotlight = true) {
                AuraPlayerQuickSearchContent(
                    navController = navController,
                    onDismiss = bottomSheetPageState::dismiss,
                    onBrowseAway = {
                        bottomSheetPageState.dismiss()
                        state.collapseAfterNavigate()
                    },
                    isListenTogetherGuest = isListenTogetherGuest,
                )
            }
        }

        // ── Controles: título, datos técnicos, línea de tiempo, transporte y accesos rápidos ──────
        // ONE block for every device class. [dense] only shrinks: a landscape phone has ~360 dp of
        // height for the whole right column, so the same controls are drawn a size down rather than
        // dropped. Nothing is conditional on the shape except size — no control exists in one
        // arrangement and not another.
        val controlsContent: @Composable (Boolean) -> Unit = { dense ->
            val effectivePosition = if (isCasting) castPosition else position
            val meta = mediaMetadata
            // Owner 2026-12-09 (registry 1020): the new design's portrait branch hands in Tidal's measured gaps; null elsewhere.
            val tidal = LocalAuraTidalLayout.current
            if (meta != null) {
                // ── Título y artista ──────────────────────────────────────────────────────────────
                val resolvedAlbum = rememberResolvedAlbum(
                    songId = meta.id,
                    initial = meta.album,
                    dbAlbumId = null,
                    dbAlbumName = null,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // "Deslizar en la letra para cambiar de canción" (SwipeLyricsKey) — the same
                        // gesture the classic player now attaches to ITS title/artist block. This block
                        // stays on screen while the lyrics are full screen, which is exactly the area
                        // the switch's description names.
                        .swipeLyricsToChangeSong(
                            enabled = swipeLyricsGestureArmed(
                                swipeLyricsEnabled = swipeLyrics,
                                lyricsVisible = showInlineLyrics,
                                lyricsFullScreen = isFullScreen,
                                isListenTogetherGuest = isListenTogetherGuest,
                            ),
                            onPrevious = { ActionLog.tap(ActionId.PLR_SWIPE_PREV); if (canSkipPrevious) playerConnection.seekToPrevious() },
                            onNext = { ActionLog.tap(ActionId.PLR_SWIPE_NEXT); if (canSkipNext) playerConnection.seekToNext() },
                        )
                        // Tidal: title, timeline and times start where the cover does (Thumbnail's 24 dp margins).
                        .padding(horizontal = if (tidal != null) TidalPlayerMetrics.SideMargin else AuraSpacing.Gutter, vertical = 0.dp),
                ) {
                    // 14 → 8 dp: the height goes to the TIDAL-sized cover above.
                    if (tidal == null) Spacer(Modifier.height(if (dense) 6.dp else 8.dp))
                    // TIDAL-STYLE TITLE ROW (owner 2026-09-13): title and artist left-aligned, the like
                    // heart on the right — where TIDAL puts "Agregar a Mi colección".
                    // Owner 2026-10-09 ("el me gusta del corazón lo veo desalineado"): the reveal state and
                    // the two navigations are hoisted above the row so the artist chips can open UNDER it.
                    val hasArtists = meta.artists.any { it.name.isNotBlank() }
                    val goToAlbumFromArtists: () -> Unit = {
                        resolvedAlbum?.let { album ->
                            coroutineScope.launch {
                                // Row 1039 (review 4): a known better edition is the page on top, so the check compares with it (review 6: the album the
                                // playing queue was started from opens as itself).
                                val browseId = if (needsOnlineBrowseResolution(album.id)) {
                                    val query = listOfNotNull(
                                        album.title.takeIf { it.isNotBlank() },
                                        meta.artists.joinToString(" ") { it.name }
                                            .takeIf { it.isNotBlank() },
                                    ).joinToString(" ")
                                    withContext(Dispatchers.IO) {
                                        resolveOnlineAlbumBrowseId(query, album.takeIf { meta.id.isCloudMediaId() }, meta.artists.map { it.name })?.let(iad1tya.echo.music.viewmodels.AlbumEditions::openId)
                                    }
                                } else {
                                    iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute)
                                }
                                if (!browseId.isNullOrBlank()) {
                                    navigateFromPlayer("album/$browseId")
                                } else if (album.title.isNotBlank()) {
                                    navController.navigate(
                                        "search/${searchRouteArg(album.title)}"
                                    )
                                    state.collapseAfterNavigate()
                                }
                            }
                        }
                    }
                    val goToArtist: () -> Unit = { goToArtistOf(meta) }
                                        val titleRowLiked = currentSong?.song?.liked == true
                    val heartGlyph = if (dense) 24.dp else 26.dp
                    val heartSongId = mediaMetadata?.id
                    val heartOnPhone = heartSongId != null &&
                        !heartSongId.isCloudMediaId() &&
                        (heartSongId.isLocalMediaId() || currentSong?.song?.isLocal == true)
                    val heartTransferring = heartSongId != null && !heartOnPhone && !downloadsPaused && (
                        download?.state == Download.STATE_QUEUED ||
                            download?.state == Download.STATE_DOWNLOADING
                        )
                    val heartLivePercent by remember(liveDownloadProgressState, heartSongId) {
                        derivedStateOf { heartSongId?.let { liveDownloadProgressState.value[it] } }
                    }
                    val heartDownloadFill = auraLikeDownloadFill(
                        transferring = heartTransferring,
                        livePercent = heartLivePercent,
                        downloadPercent = download?.percentDownloaded,
                    )
                    // Owner 2026-12-09 (registry 1035): «todo lo que marqué lo quiero a la misma altura, para que el nombre de la
                    // canción tenga más espacio para mostrarse» — the ❤ and the «+» sit on the ARTIST line (below), so the title
                    // line takes the column's whole width. Drawn here once; placed on the artist line, or at the row's end when
                    // the song has no artist line.
                    val artistLineButtons = newDesignPlayer && meta.artists.any { it.name.isNotBlank() }
                    // Review of row 1035: on the artist line the touch boxes keep 48 dp across but only the line's band in
                    // height — up to the title line (TIDAL_TITLE_TO_ARTIST) and down to the timeline's touch box (the gap
                    // TIDAL leaves, smaller on a short window or with a large font) — so a tap on the end of a long title, on
                    // its «E» or on the timeline is never taken by the ❤ or the «+».
                    val artistBandReach = minOf(TIDAL_TITLE_TO_ARTIST, tidal?.titleToSlider ?: 3.dp)
                    val artistBandTouch = (with(LocalDensity.current) { AuraType.NewDesignPlayerArtist.lineHeight.toDp() } + artistBandReach * 2)
                        .coerceAtLeast(heartGlyph)
                    val newDesignLikeAndAdd: @Composable (Modifier) -> Unit = { touchBox ->
                        // Owner 2026-12-09 (registry 1020): the heart (the like) BEFORE Tidal's «+», and the «+» opens
                        // «Añadir a playlist» — the ⋯ menu row's own action. Both move by the same optical offset, so
                        // their spacing stays the 48 dp touch targets'.
                        // Row 1603 (owner 2026-12-17): «No me gusta» visible, left of the heart, outline thumb that fills
                        // when active — the call and the live flow the ⋯ menu row used (that row is gone: nothing repeated, row 1152).
                        AuraIconButton(
                            icon = if (disliked) AuraIcons.ThumbDownFilled else AuraIcons.ThumbDown,
                            contentDescription = stringResource(R.string.action_dislike),
                            onClick = {
                                ActionLog.tap(ActionId.PLR_DISLIKE)
                                // Row 1607: undoing never asks; a song with an artist to hide asks which one is meant.
                                if (!disliked && dropArtistOf(meta) != null) dislikeChoiceFor = meta.id
                                else playerConnection.toggleDislikeCurrentSong()
                            },
                            firstTap = true,
                            size = heartGlyph,
                            tint = if (disliked) transportAccent else tidalInk(1f),
                            modifier = Modifier
                                .offset(x = auraHeartOpticalOffset(heartGlyph).first)
                                .then(touchBox)
                                .tvFocusable(isTvOrCar, CircleShape),
                        )
                        AuraLikeHeartButton(
                            liked = titleRowLiked,
                            downloadFill = heartDownloadFill,
                            downloaded = download?.state == Download.STATE_COMPLETED,
                            songId = mediaMetadata?.id,
                            contentDescription = stringResource(R.string.action_like),
                            onClick = { ActionLog.tap(ActionId.PLR_LIKE); playerConnection.toggleLike() },
                            firstTap = true,
                            size = heartGlyph,
                            fillTint = transportAccent,
                            emptyTint = tidalInk(1f),
                            modifier = Modifier
                                .offset(
                                    x = auraHeartOpticalOffset(heartGlyph).first,
                                    y = auraHeartOpticalOffset(heartGlyph).second,
                                )
                                .then(touchBox)
                                .tvFocusable(isTvOrCar, CircleShape),
                        )
                        AuraIconButton(
                            icon = AuraIcons.Plus,
                            contentDescription = stringResource(R.string.add_to_playlist),
                            onClick = { ActionLog.tap(ActionId.PLR_ADD_PLAYLIST); showChoosePlaylistDialog = true },
                            firstTap = true,
                            size = heartGlyph,
                            tint = tidalInk(1f),
                            modifier = Modifier
                                .offset(x = auraHeartOpticalOffset(heartGlyph).first)
                                .then(touchBox)
                                .tvFocusable(isTvOrCar, CircleShape),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        // Tidal: a song without artists does not move the timeline under it (the minimum), and a larger font
                        // grows the row instead of clipping the artist line (registry 870; the layout counts it too).
                        modifier = Modifier.fillMaxWidth().then(if (tidal != null) Modifier.heightIn(min = TIDAL_TITLE_ROW_HEIGHT) else Modifier),
                    ) {
                    Column(modifier = Modifier.weight(1f)) {
                    // Owner 2026-12-09 (registry 1020): Tidal's solid «E» right after an explicit title (new design only).
                    val titleExplicitBadge = newDesignPlayer && meta.explicit
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = meta.title,
                        style = if (newDesignPlayer) AuraType.NewDesignPlayerTitle else AuraType.PlayerTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier
                            // The badge follows the text's own end: the title takes only its width, up to what the badge leaves.
                            .then(if (titleExplicitBadge) Modifier.weight(1f, fill = false) else Modifier.fillMaxWidth())
                            .basicMarquee(
                                iterations = if (iad1tya.echo.music.utils.LeanMode.isOn()) 0 else Int.MAX_VALUE, // lean mode: a still title (registry 395)
                                initialDelayMillis = 1200,
                                repeatDelayMillis = 1800,
                                velocity = 30.dp,
                            )
                            // D-pad: «ver álbum» is a real destination and on a remote the title IS the
                            // button. The ring sits ABOVE the clickable so it observes that focus stop.
                            .tvFocusable(isTvOrCar, RoundedCornerShape(8.dp))
                            .combinedClickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                role = Role.Button,
                                onClick = {
                                    ActionLog.tap(ActionId.PLR_TITLE)
                                    resolvedAlbum?.let { album ->
                                        coroutineScope.launch {
                                            // Row 1039 (review 4): a known better edition is the page on top, so the check compares with it (review 6: the album the
                                            // playing queue was started from opens as itself).
                                            val browseId = if (needsOnlineBrowseResolution(album.id)) {
                                                val query = listOfNotNull(
                                                    album.title.takeIf { it.isNotBlank() },
                                                    meta.artists.joinToString(" ") { it.name }
                                                        .takeIf { it.isNotBlank() },
                                                ).joinToString(" ")
                                                withContext(Dispatchers.IO) {
                                                    resolveOnlineAlbumBrowseId(query, album.takeIf { meta.id.isCloudMediaId() }, meta.artists.map { it.name })?.let(iad1tya.echo.music.viewmodels.AlbumEditions::openId)
                                                }
                                            } else {
                                                iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute)
                                            }
                                            if (!browseId.isNullOrBlank()) {
                                                navController.navigateOnce("album/$browseId")
                                                state.collapseAfterNavigate()
                                            } else if (album.title.isNotBlank()) {
                                                navController.navigate(
                                                    "search/${searchRouteArg(album.title)}"
                                                )
                                                state.collapseAfterNavigate()
                                            }
                                        }
                                    }
                                },
                                // GESTURE: long-press copies the title (same string, same Toast).
                                onLongClick = {
                                    ActionLog.tap(ActionId.PLR_TITLE_COPY)
                                    val label = context.getString(R.string.copied_title)
                                    clipboardManager.setPrimaryClip(ClipData.newPlainText(label, meta.title))
                                    Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                                },
                            ),
                    )
                    if (titleExplicitBadge) {
                        // Measured on the owner's Tidal screenshot: an 18 dp white square, a dark «E», 7 dp after the title.
                        Spacer(Modifier.width(7.dp))
                        AuraExplicitBadge(
                            size = 18.dp,
                            ink = AuraPalette.OnGround,
                            letter = AuraPalette.PlayerGround,
                            solid = true,
                        )
                    }
                    }
                    if (meta.artists.any { it.name.isNotBlank() }) {
                        // Tidal: 7 dp between the title's line and the artist's.
                        if (tidal != null) Spacer(Modifier.height(TIDAL_TITLE_TO_ARTIST))
                        val artistText = meta.artists.joinToString(", ") { it.name }
                        // 🔴 Petición del dueño (2026-09-17): *"al tocar donde salen los nombres de
                        // los artistas, debe aparecer justo debajo la opción de ir directamente al
                        // álbum"*.
                        //
                        // Tocar los nombres **revela** las acciones en vez de navegar directo. Y el
                        // «Ir al artista» entra en esa misma fila a propósito: era lo que este toque
                        // hacía hasta ahora, y dejarlo fuera habría cambiado una función por otra en vez
                        // de añadir la que pidió. La navegación al álbum es **la misma** que el título ya
                        // tenía (resolver el browseId en línea si hace falta, y caer a la búsqueda si no
                        // resuelve): extraída a una lambda para que no existan dos implementaciones que
                        // se separen en el peldón que menos se prueba.
                        //
                        // `remember(meta.id)` y no un `remember` suelto: la fila se cierra sola al cambiar
                        // de canción. Si no, quedaría abierta apuntando al álbum de la canción anterior.
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = artistText,
                            style = if (newDesignPlayer) AuraType.NewDesignPlayerArtist else AuraType.PlayerArtist,
                            // Tidal's artist ink, measured (registry 1020) — not the app-wide muted step, which moves.
                            color = if (newDesignPlayer) TidalPlayerMetrics.MutedInk else AuraPalette.OnGroundMuted,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier
                                // The names stop before the ❤ (new design); alone on the line otherwise, as before.
                                .weight(1f)
                                .basicMarquee(
                                    iterations = if (iad1tya.echo.music.utils.LeanMode.isOn()) 0 else Int.MAX_VALUE, // lean mode: a still title (registry 395)
                                    initialDelayMillis = 1200,
                                    repeatDelayMillis = 1800,
                                    velocity = 30.dp,
                                )
                                .tvFocusable(isTvOrCar, RoundedCornerShape(8.dp))
                                .combinedClickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() },
                                    role = Role.Button,
                                    onClick = {
                                        ActionLog.tap(ActionId.PLR_ARTISTS)
                                        // The actions are always under the title now (owner 2026-12-02): the name opens the artist.
                                        if (meta.artists.any { it.name.isNotBlank() }) goToArtist()
                                    },
                                    // GESTURE: long-press copies the artist.
                                    onLongClick = {
                                        ActionLog.tap(ActionId.PLR_ARTIST_COPY)
                                        val label = context.getString(R.string.copied_artist)
                                        clipboardManager.setPrimaryClip(ClipData.newPlainText(label, artistText))
                                        Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                                    },
                                ),
                        )
                        if (artistLineButtons) {
                            // Zero height on the line, the touch boxes centred on it: they reach invisibly into the gaps above
                            // and below (never past them), so the artist line (and the TIDAL row height under it) does not grow.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.height(0.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true),
                            ) { newDesignLikeAndAdd(Modifier.height(artistBandTouch)) }
                        }
                        }
                    }
                    }
                    if (newDesignPlayer) {
                        // No artist line to sit on: the pair stays at the row's end, centred on the title as before.
                        if (!artistLineButtons) newDesignLikeAndAdd(Modifier)
                    } else AuraLikeHeartButton(
                        liked = titleRowLiked,
                        downloadFill = heartDownloadFill,
                        downloaded = download?.state == Download.STATE_COMPLETED,
                        songId = mediaMetadata?.id,
                        contentDescription = stringResource(R.string.action_like),
                        onClick = { ActionLog.tap(ActionId.PLR_LIKE); playerConnection.toggleLike() },
                        firstTap = true,
                        size = heartGlyph,
                        fillTint = transportAccent,
                        emptyTint = AuraPalette.OnGround.copy(alpha = 0.85f),
                        // Optical alignment (see [auraHeartOpticalOffset]): the 48 dp touch target is kept,
                        // only where the glyph lands moves — onto the cover/timeline edge and the centre
                        // of the title+artist block.
                        modifier = Modifier
                            .offset(
                                x = auraHeartOpticalOffset(heartGlyph).first,
                                y = auraHeartOpticalOffset(heartGlyph).second,
                            )
                            .tvFocusable(isTvOrCar, CircleShape),
                    )
                    }
                    // The artist actions open BELOW the title row, not inside it: inside, the row grew and
                    // the CenterVertically heart slid down to the middle of the chips (owner 2026-10-09).
                    // Owner 2026-10-20: a video whose song audio YouTube Music refuses cannot go back to «Canción» — pressing
                    // it only brings the error — so while it plays as video the toggle is not offered (SongModePlanning).
                    val songBlockedIds by SongModeAvailability.blocked.collectAsState()
                    val hasVideo = (meta.hasCompatibleVideo &&
                        SongModePlanning.offerSongOption(videoMode, meta.isVideoSong, meta.id in songBlockedIds)) ||
                        !meta.podcastVideoUrl.isNullOrEmpty()
                    // Owner 2026-12-08: the new design has no row here — the same actions are rows of its ⋯ menu. Row 1998: in the
                    // split pane it keeps this row (he uses it there), with what the pane's header no longer has room for: the
                    // running sleep timer, the offline notice, «Vídeo / Música» and the comments (on with their switch).
                    if (hasArtists && !newDesignPlayer || newDesignPlayer && inSplitPane) {
                        // Owner 2026-12-02: «que siempre estén visibles» — ir al artista, ir al álbum, suscribirme y, cuando la canción
                        // está en una de tus listas, ir a la lista. The row no longer waits for a tap on the artist line.
                        run {
                            // Owner 2026-12-02: «todas esas las quiero en una sola fila, no quiero doble fila porque arruina el diseño».
                            // ONE line that scrolls sideways: up to four chips do not fit a phone's width, and a plain Row would
                            // squeeze the last one out of sight.
                            val actionsScroll = rememberScrollState()
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(actionsScroll),
                            ) {
                                if (newDesignPlayer) {
                                    AuraSleepTimerChip(visible = state.isExpanded)
                                    AuraOfflinePlaybackChip(playsHere = !isCasting)
                                    if (hasVideo) {
                                        AuraChip(
                                            text = stringResource(if (videoMode) R.string.music else R.string.video),
                                            selected = false,
                                            onClick = { ActionLog.tap(ActionId.PLR_VIDEO); playerConnection.toggleVideoMode() },
                                            firstTap = true,
                                            rowScroll = actionsScroll,
                                        )
                                    }
                                }
                                // «Mezcla inteligente»: the playing song is a suggestion not yet in the list — first in this same row.
                                val mixSource = smartMixSource
                                if (mixSource != null && mixSource.isPending(meta) && !isListenTogetherGuest) {
                                    AuraSmartMixNowPlaying(source = mixSource, meta = meta, scope = coroutineScope, tv = false, rowScroll = actionsScroll)
                                }
                                // El álbum solo cuando hay uno que resolver: un chip que no lleva a
                                // ningún sitio es el placebo que este repo prohíbe.
                                if (resolvedAlbum != null) {
                                    AuraChip(
                                        text = stringResource(R.string.view_album),
                                        selected = false,
                                        onClick = {
                                            ActionLog.tap(ActionId.PLR_VIEW_ALBUM)
                                            goToAlbumFromArtists()
                                        },
                                        firstTap = true,
                                        rowScroll = actionsScroll,
                                    )
                                }
                                if (hasArtists) AuraChip(
                                    text = stringResource(R.string.go_to_artist),
                                    selected = false,
                                    onClick = {
                                        ActionLog.tap(ActionId.PLR_VIEW_ARTIST)
                                        goToArtist()
                                    },
                                    firstTap = true,
                                    rowScroll = actionsScroll,
                                )
                                // Owner 2026-12-01: «la acción de suscribirme siempre la quiero visible en el reproductor» (this row is now
                                // always shown, owner 2026-12-02).
                                // Owner 2026-11-22: «Suscribirme» from the player, the same tap as the artist page's button.
                                // One artist toggles here and the chip shows «Suscrito»; several open the chooser.
                                val followable = meta.artists.filter { it.name.isNotBlank() }.distinctBy { it.id to it.name }
                                if (followable.size == 1) {
                                    val artist = followable.single()
                                    val followed by rememberPlayerArtistFollowed(
                                        database,
                                        followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) },
                                    )
                                    AuraChip(
                                        text = stringResource(if (followed) R.string.subscribed else R.string.subscribe),
                                        selected = followed,
                                        onClick = { followArtistFromPlayer(artist, followed) },
                                        // Row 836: a plain tap only (see the chooser row above).
                                        firstTap = false,
                                    )
                                } else if (followable.isNotEmpty()) {
                                    // The chip says what the chooser will show: «Suscrito» when all are followed, «Suscrito a N
                                    // de M» when some, «Suscribirme» when none.
                                    val followedEach = followable.map { artist ->
                                        androidx.compose.runtime.key(PlayerArtistFollow.key(artist)) {
                                            rememberPlayerArtistFollowed(
                                                database,
                                                followChannelIds[PlayerArtistFollow.key(artist)] ?: artist.id?.takeIf { PlayerArtistFollow.isChannelId(it) },
                                            ).value
                                        }
                                    }
                                    val several = PlayerArtistFollow.several(followedEach)
                                    AuraChip(
                                        text = when (several) {
                                            PlayerArtistFollow.Several.ALL -> stringResource(R.string.subscribed)
                                            PlayerArtistFollow.Several.SOME -> stringResource(
                                                R.string.player_artists_some_subscribed,
                                                followedEach.count { it },
                                                followedEach.size,
                                            )
                                            PlayerArtistFollow.Several.NONE -> stringResource(R.string.subscribe)
                                        },
                                        selected = several == PlayerArtistFollow.Several.ALL,
                                        onClick = {
                                            ActionLog.tap(ActionId.PLR_SUBSCRIBE_PICK)
                                            chooserFromStar = false
                                            chooserSongId = meta.id
                                            selectArtistToFollow = true
                                            showSelectArtistDialog = true
                                        },
                                        firstTap = true,
                                        rowScroll = actionsScroll,
                                    )
                                }
                                // Owner 2026-11-22 (replaces the 2026-10-18 rule of row 445): «Ir a la lista» only while the song is
                                // in one of YOUR playlists, wherever it plays from. One list opens it; several ask which.
                                // The row is always shown (owner 2026-12-02): one Room flow per song, no polling.
                                val songPlaylists by remember(meta.id) { database.playlistsContainingSong(meta.id) }
                                    .collectAsState(initial = emptyList())
                                when (val door = PlayerPlaylistRoute.door(songPlaylists)) {
                                    PlayerPlaylistRoute.Door.None -> Unit
                                    is PlayerPlaylistRoute.Door.Open -> AuraChip(
                                        text = stringResource(R.string.go_to_playlist),
                                        selected = false,
                                        onClick = {
                                            ActionLog.tap(ActionId.PLR_GO_PLAYLIST)
                                            navigateFromPlayer(door.route)
                                        },
                                        firstTap = true,
                                        rowScroll = actionsScroll,
                                    )
                                    is PlayerPlaylistRoute.Door.Choose -> AuraChip(
                                        text = stringResource(R.string.go_to_playlist),
                                        selected = false,
                                        onClick = {
                                            ActionLog.tap(ActionId.PLR_GO_PLAYLIST)
                                            openSongPlaylistChooser(meta)
                                        },
                                        firstTap = true,
                                        rowScroll = actionsScroll,
                                    )
                                }
                                if (newDesignPlayer && showCommentButton) {
                                    AuraChip(
                                        text = stringResource(R.string.comments),
                                        selected = false,
                                        onClick = { ActionLog.tap(ActionId.QBAR_COMMENTS); showNewDesignComments = true },
                                        firstTap = true,
                                        rowScroll = actionsScroll,
                                    )
                                }
                            }
                        }
                    }

                    // ── Vídeo / crossfade chips ───────────────────────────────────────────────────
                    // Owner 2026-12-02: the format read-out (FLAC · 24 BIT · 96 kHz) moved behind the quality
                    // badge in the header ([AuraQualityDetail]). The crossfade chip is NOT codec data — the
                    // classic player shows it independently of "mostrar códec" — so it keeps its own condition.
                    // Owner 2026-12-08: in the new design «Vídeo» is a row of the ⋯ menu and the crossfade the centre label.
                    if (!newDesignPlayer && (isCrossfading || hasVideo)) {
                        Spacer(Modifier.height(if (dense) 6.dp else 10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hasVideo) {
                                // "MusicVideoToggleChip" replacement
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (videoMode) AuraPalette.Teal else AuraPalette.OnGround.copy(alpha = 0.12f))
                                        .clickable { ActionLog.tap(ActionId.PLR_VIDEO); playerConnection.toggleVideoMode() }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // Owner report 2026-09-13: "en modo video, para cambiar a música solo
                                        // se ve un parche blanco". The ON state painted a hard-coded WHITE
                                        // glyph + label on the cover-driven accent, which is often a light
                                        // colour — white on near-white. OnAccent is the accent's own
                                        // contrast ink (the play button uses it), so the label always reads.
                                        AuraIconGlyph(
                                            icon = if (videoMode) AuraIcons.Music else AuraIcons.Video,
                                            contentDescription = null,
                                            size = 14.dp,
                                            tint = if (videoMode) AuraPalette.OnAccent else AuraPalette.OnGroundFaint
                                        )
                                        Text(
                                            text = stringResource(if (videoMode) R.string.music else R.string.video).uppercase(),
                                            style = AuraType.Timecode.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (videoMode) AuraPalette.OnAccent else AuraPalette.OnGroundFaint
                                        )
                                    }
                                }
                            }
                            if (isCrossfading) {
                                // Same string resource the classic crossfade chip uses — never retyped,
                                // never re-cased at runtime.
                                AuraTechnicalText(
                                    text = stringResource(R.string.crossfading),
                                    color = AuraPalette.Blue,
                                )
                            }
                        }
                    }

                    // ── Barra de progreso + tiempos ───────────────────────────────────────────────
                    // "Estilo de la barra de progreso" (DEFAULT / ONDULADO / SQUIGGLY / FINO) is a live
                    // control here: this is the SAME [PlayerProgressSlider] the classic player calls, and
                    // that composable is the only place SliderStyleKey/SquigglySliderKey are read. There is
                    // no second timeline to keep in sync, so the setting cannot go quiet in one UI.
                    AuraChapterLine(
                        chapters = chapters,
                        positionMs = { sliderPosition ?: if (isCasting) castPosition else positionState.longValue },
                        canSeek = !isListenTogetherGuest,
                        onSeek = { ms ->
                            if (isCasting) {
                                lastManualSeekTime = System.currentTimeMillis()
                                outsideSeek(ms)
                            } else {
                                playerConnection.player.seekTo(ms)
                            }
                            position = ms
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(tidal?.titleToSlider ?: if (dense) 6.dp else 14.dp))
                    PlayerProgressSlider(
                        // D-pad: Material's Slider shows no focus affordance on a remote, so without the
                        // ring a TV user cannot tell the timeline is selected. Same shape the classic
                        // player rings it with (Player.kt:2132). Once focused, D-pad left/right seeks.
                        // Tidal (registry 1020): the thumb's centre runs from 26 dp to 26 dp off the window's sides (x 68 and
                        // 1011 of 1080), so the 8 dp thumb overhangs the 24 dp column by 2 dp each side.
                        modifier = Modifier
                            .then(if (tidal != null) Modifier.auraBleedHorizontal(TIDAL_SLIDER_BLEED) else Modifier)
                            .tvFocusable(isTvOrCar, RoundedCornerShape(12.dp)),
                        value = (sliderPosition ?: effectivePosition).toFloat(),
                        valueRange = 0f..(if (duration == C.TIME_UNSET) 0f else duration.toFloat()),
                        onValueChange = { sliderPosition = it.toLong() },
                        onValueChangeFinished = {
                            ActionLog.tap(ActionId.PLR_SEEK)
                            sliderPosition?.let {
                                if (isCasting) {
                                    lastManualSeekTime = System.currentTimeMillis()
                                    outsideSeek(it)
                                } else {
                                    playerConnection.player.seekTo(it)
                                }
                                position = it
                            }
                            sliderPosition = null
                        },
                        enabled = !isListenTogetherGuest,
                        colors = auraSliderColors(),
                        isPlaying = effectiveIsPlaying,
                        // Owner 2026-10-09: the played part in the cover's colours, flowing on the shared
                        // 15 fps ambient clock while playing ([AuraTimelinePaint]). Disabled timelines
                        // (Listen Together guest) keep the grey disabled colours.
                        // Owner 2026-12-09 (registry 1020): the new design's DEFAULT style is Tidal's solid white bar instead
                        // (`tidalColors`), which paints no gradient and reads no clock; its other styles keep the gradient.
                        activeTrackPaint = remember(effectiveIsPlaying) { AuraTimelinePaint(animated = effectiveIsPlaying) },
                        tidalColors = if (newDesignPlayer) auraTidalSliderColors() else null,
                        // Row 1224 review: the bar bleeds TIDAL_SLIDER_BLEED past the column and the times sit as much inside it,
                        // so the waveform rail is drawn 2 × that in from the slider's sides to start and end where the times do.
                        waveformRailInset = if (tidal != null) TIDAL_SLIDER_BLEED * 2 else 0.dp,
                        // D3: buffered extent of the timeline (0 when unknown). The scrub haptic is
                        // NOT wired here on purpose — MainActivity's global haptics layer already
                        // ticks CLOCK_TICK on every drag (audit finding: no double-buzz).
                        // Owner 2026-10-15: *"cuando cambio la canción la barra es alta antes de que
                        // empiece y luego se vuelve a reducir"*. This used to be `null` while the
                        // duration is unknown (every track change), and `null` makes the DEFAULT style
                        // draw Material's NATIVE track — a different, thicker rail — until the duration
                        // arrives and the 10 dp [BufferedSliderTrack] takes over. Never null here: 0f
                        // ("nothing buffered yet") keeps ONE rail for the whole life of the screen.
                        bufferedFraction = if (songFullyCached && !isCasting) {
                            1f
                        } else if (duration > 0) {
                            (buffered.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                    )
                    // Tidal (registry 1020): «00:08» / «05:06» in a small proportional face at 60 % white (TidalPlayerMetrics.MutedInk), the label centred
                    // between them; the row sits where Tidal's does (offset, a draw-free placement shift) and its text starts
                    // where the bar's does (x 70 / 1009 of 1080: 2 dp inside the 24 dp column).
                    val timeStyle = if (newDesignPlayer) AuraType.NewDesignTimecode else AuraType.Timecode
                    val timeColor = if (newDesignPlayer) TidalPlayerMetrics.MutedInk else AuraPalette.OnGroundFaint
                    val timeText: (Long) -> String = if (newDesignPlayer) ::auraTidalTime else ::makeTimeString
                    // Review 2026-12-09: in the portrait layout the row is the whole band from the slider's touch box down to
                    // the transport (its gap included), so the centre label's touch target can fill it without reaching
                    // into the slider's or play's. The whole band moves to Tidal's place (`timesShift`, a placement offset), so the
                    // label's touch target always covers its text and a tap on it never reaches the slider (review 2026-12-09).
                    val timesTextShift = Modifier
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (tidal != null) Modifier.offset(y = tidal.timesShift) else Modifier)
                            .then(
                                if (tidal != null) {
                                    Modifier.height(tidal.timesHeight + tidal.timesToTransport).padding(horizontal = TIDAL_SLIDER_BLEED)
                                } else Modifier,
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = if (tidal != null) Alignment.Top else if (newDesignPlayer) Alignment.CenterVertically else Alignment.Top,
                    ) {
                        AuraTechnicalText(
                            text = timeText(sliderPosition ?: effectivePosition),
                            style = timeStyle,
                            color = timeColor,
                            modifier = timesTextShift,
                        )
                        // TIDAL-STYLE CENTRE LABEL: the engine status that used to take a whole row under
                        // the player now sits between the times, so the cover gets that height back.
                        // Owner 2026-12-02: with a quality badge it lives behind the badge instead; without one
                        // ("mostrar códec" off) it stays here, so it is never lost.
                        if (newDesignPlayer) {
                            // Owner 2026-12-08: the new design's centre slot — the crossfade while it runs, else the stream's
                            // quality (its tap opens the read-out and EQ / V.SEGURO under the times), else EQ / V.SEGURO.
                            // Owner 2026-12-09 (registry 1020): Tidal's label («96 KBPS AAC») — everything Aura knows about the
                            // stream ([auraStreamQualityLabel]) as small upper-case text at the times' size and colour, one line
                            // that ellipsizes, no pill.
                            val centreLabel = newDesignTechInfo.streamLabel
                            val centreModifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)
                            if (isCrossfading) {
                                AuraTechnicalText(
                                    text = stringResource(R.string.crossfading),
                                    color = AuraPalette.Blue,
                                    style = timeStyle,
                                    modifier = centreModifier.then(timesTextShift),
                                )
                            } else if (centreLabel != null) {
                                val toggleCentreDetail: () -> Unit = {
                                    ActionLog.tap(ActionId.PLR_QUALITY_BADGE)
                                    showQualityDetail = !showQualityDetail
                                }
                                // The touch target: the band's full height (portrait) and at least 48 dp wide, the text unchanged.
                                Box(
                                    contentAlignment = Alignment.TopCenter,
                                    modifier = centreModifier
                                        .then(if (tidal != null) Modifier.fillMaxHeight() else Modifier)
                                        .widthIn(min = 48.dp)
                                        .unstealableClick(toggleCentreDetail)
                                        .clickable(role = Role.Button, onClick = toggleCentreDetail),
                                ) {
                                    AuraTechnicalText(
                                        text = centreLabel,
                                        color = timeColor,
                                        style = timeStyle,
                                        modifier = timesTextShift,
                                    )
                                }
                            } else if (!dense) {
                                val eqOn = rememberEqEnabledReadOnly()
                                val safeVolumeOn by rememberPreference(SafeVolumeEnabledKey, true)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = timesTextShift) {
                                    AuraEngineStat(label = "EQ", value = if (eqOn) "ON" else "OFF", on = eqOn)
                                    AuraEngineStat(label = "V.SEGURO", value = if (safeVolumeOn) "ON" else "OFF", on = safeVolumeOn)
                                }
                            }
                        } else if (!dense && techInfo.badge == null) {
                            val eqOn = rememberEqEnabledReadOnly()
                            val safeVolumeOn by rememberPreference(SafeVolumeEnabledKey, true)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                AuraEngineStat(label = "EQ", value = if (eqOn) "ON" else "OFF", on = eqOn)
                                AuraEngineStat(label = "V.SEGURO", value = if (safeVolumeOn) "ON" else "OFF", on = safeVolumeOn)
                            }
                        }
                        AuraTechnicalText(
                            text = if (duration != C.TIME_UNSET) timeText(duration) else "",
                            style = timeStyle,
                            color = timeColor,
                            modifier = timesTextShift,
                        )
                    }
                    if (newDesignPlayer) {
                        // The format read-out (and EQ / V.SEGURO) the centre label opens, under the times.
                        AnimatedVisibility(
                            visible = showQualityDetail && newDesignTechInfo.streamLabel != null,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            // Tidal's band above already holds the gap to the transport: keep the same gap under the read-out.
                            Box(
                                Modifier.fillMaxWidth().then(if (tidal != null) Modifier.padding(bottom = tidal.timesToTransport) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                AuraQualityDetail(newDesignTechInfo.chips)
                            }
                        }
                    }
                }

                // ── Transporte ────────────────────────────────────────────────────────────────────
                // Tidal: the times' band above already ends at the transport (it holds this gap).
                Spacer(Modifier.height(if (tidal != null) 0.dp else if (dense) 6.dp else 12.dp))
                // Owner 2026-12-09 (registry 1020): the new design's transport is TIDAL's, measured on his screenshots —
                // five equal slots whose centres are 70.6 dp apart (29 dp side padding on a 411 dp phone, [TIDAL_TRANSPORT_SIDE]
                // of the width), Tidal's glyphs (play a bare 34 dp triangle, skips 21 dp solid, shuffle / repeat thin and muted).
                val tidalTransport = newDesignPlayer
                val tidalSideGlyph = if (dense) 22.dp else 25.dp
                val skipGlyph = if (tidalTransport) tidalSideGlyph else if (dense) 30.dp else 34.dp
                val playDiameter = if (tidalTransport) (if (dense) 56.dp else 64.dp) else if (dense) 58.dp else 92.dp
                val playGlyph = if (tidalTransport) (if (dense) 32.dp else 37.dp) else playDiameter * 0.48f
                val canPrev = canSkipPrevious && !isListenTogetherGuest
                val canNext = canSkipNext && !isListenTogetherGuest
                val prevTint = if (tidalTransport) tidalSkipInk(canPrev) else AuraPalette.OnGround.copy(alpha = 0.9f)
                val nextTint = if (tidalTransport) tidalSkipInk(canNext) else AuraPalette.OnGround.copy(alpha = 0.9f)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // TIDAL-STYLE TRANSPORT: shuffle · previous · play · next · repeat spread edge to edge.
                    horizontalArrangement = Arrangement.SpaceBetween,
                    // Registry row 396: a thumb that rolls past the touch slop on play / next used to hand the gesture
                    // to the sheet's drag and cancel the tap («los botones no responden al primer toque»).
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = tidal?.transportSidePadding ?: if (tidalTransport) 29.dp else AuraSpacing.Gutter)
                        .shieldTapsFromAncestorDrags(),
                ) {
                    AuraTransportSlot(tidalTransport) {
                    AuraIconButton(
                        icon = if (tidalTransport) AuraIcons.TidalShuffle else AuraIcons.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        onClick = {
                            ActionLog.tap(ActionId.PLR_SHUFFLE)
                            if (isListenTogetherGuest) {
                                // Row 848: greyed for a guest, but a tap says why instead of doing nothing.
                                iad1tya.echo.music.listentogether.explainGuestShuffleLocked(context)
                            } else if (shuffleModeEnabled) {
                                // OFF (toggle). Reshuffle = turn on again → beginShuffleSession.
                                playerConnection.player.shuffleModeEnabled = false
                            } else {
                                // ON: ask «continuar o empezar de cero» when this queue's context has
                                // memory; with no memory (or Aleatorio mejorado off) it starts the
                                // anti-repeat session straight away, exactly as it did before.
                                onShuffleWithMemory()
                            }
                        },
                        firstTap = true,
                        size = if (tidalTransport) tidalSideGlyph else if (dense) 22.dp else 24.dp,
                        tint = when {
                            isListenTogetherGuest && tidalTransport -> tidalInk(TIDAL_DISABLED_ALPHA)
                            isListenTogetherGuest -> AuraPalette.OnGroundFaint.copy(alpha = AuraPalette.OnGroundFaint.alpha * 0.35f)
                            shuffleModeEnabled -> transportAccent
                            // Tidal's thin shuffle / repeat ink, measured (registry 1020).
                            tidalTransport -> tidalInk(TIDAL_SIDE_ALPHA)
                            else -> AuraPalette.OnGroundFaint
                        },
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    }
                    AuraTransportSlot(tidalTransport) {
                    AuraIconButton(
                        icon = if (tidalTransport) AuraIcons.TidalSkipPrevious else AuraIcons.SkipPrevious,
                        contentDescription = stringResource(R.string.previous),
                        onClick = { ActionLog.tap(ActionId.PLR_PREV); playerConnection.seekToPrevious() },
                        enabled = canPrev,
                        firstTap = true,
                        size = skipGlyph,
                        tint = prevTint,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    }
                    AuraTransportSlot(tidalTransport) {
                    AuraPlayButton(
                        diameter = playDiameter,
                        playIcon = if (tidalTransport) AuraIcons.TidalPlay else AuraIcons.Play,
                        pauseIcon = if (tidalTransport) AuraIcons.TidalPause else AuraIcons.Pause,
                        glyphSize = playGlyph,
                        // TV / coche: this is where the D-pad lands when the player opens. The latch is
                        // set from the button's OWN focus event rather than from a live `hasFocus`, so a
                        // user who D-pads away inside the retry window is not yanked back (the classic
                        // player's `transportFocusLanded`, Player.kt:430).
                        modifier = Modifier
                            .focusRequester(playFocusRequester)
                            .onFocusChanged { if (it.isFocused) transportFocusLanded = true }
                            .tvFocusable(isTvOrCar, CircleShape),
                        isPlaying = if (isListenTogetherGuest) !isMuted else effectiveIsPlaying,
                        contentDescription = when {
                            isListenTogetherGuest ->
                                if (isMuted) stringResource(R.string.unmute) else stringResource(R.string.mute)
                            effectiveIsPlaying -> stringResource(R.string.pause)
                            else -> stringResource(R.string.play)
                        },
                        onClick = {
                            ActionLog.tap(ActionId.PLR_PLAY)
                            when {
                                // Same three branches the classic transport has: guest = mute,
                                // casting = the remote device, ENDED = restart, otherwise play/pause.
                                isListenTogetherGuest -> playerConnection.toggleMute()
                                isCasting -> if (castIsPlaying) outsidePause() else outsidePlay()
                                playbackState == Player.STATE_ENDED -> {
                                    playerConnection.player.seekTo(0, 0)
                                    playerConnection.player.playWhenReady = true
                                }
                                else -> playerConnection.togglePlayPause()
                            }
                        },
                        // TIDAL: no disc behind play/pause — the glyph alone, in the ground's ink.
                        fill = if (dense && !tidalTransport) playButtonFill else SolidColor(Color.Transparent),
                        ink = if (dense && !tidalTransport) playButtonInk else AuraPalette.OnGround,
                        // Registry row 473: the shield above does NOT make a plain clickable reliable (it cancels it on
                        // any MOVE between down and up); the tap must be the button's own gesture.
                        firstTap = true,
                    )
                    }
                    AuraTransportSlot(tidalTransport) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isAdvancingIntoRadio) {
                            // Round 3 owner report: Next at the end of a finite queue kicks off a real
                            // network round trip (radio seed) with nothing else acknowledging the tap, so
                            // it looked frozen. This spinner is the only change — the tap itself and its
                            // timing are untouched.
                            CircularProgressIndicator(
                                modifier = Modifier.size(if (dense) 22.dp else 24.dp),
                                color = AuraPalette.OnGround.copy(alpha = 0.9f),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            AuraIconButton(
                                icon = if (tidalTransport) AuraIcons.TidalSkipNext else AuraIcons.SkipNext,
                                contentDescription = stringResource(R.string.next),
                                onClick = { ActionLog.tap(ActionId.PLR_NEXT); playerConnection.seekToNext() },
                                enabled = canNext,
                                firstTap = true,
                                size = skipGlyph,
                                tint = nextTint,
                                modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                            )
                        }
                    }
                    }
                    AuraTransportSlot(tidalTransport) {
                    Box(contentAlignment = Alignment.Center) {
                        AuraIconButton(
                            icon = if (tidalTransport) AuraIcons.TidalRepeat else AuraIcons.Repeat,
                            contentDescription = stringResource(R.string.repeat),
                            onClick = { ActionLog.tap(ActionId.PLR_REPEAT); playerConnection.player.toggleRepeatMode() },
                            enabled = !isListenTogetherGuest,
                            firstTap = true,
                            size = if (tidalTransport) tidalSideGlyph else if (dense) 22.dp else 24.dp,
                            // Tidal draws repeat as muted as shuffle (measured ~50 % white on both).
                            tint = if (repeatMode != Player.REPEAT_MODE_OFF) transportAccent
                            else if (tidalTransport) tidalInk(TIDAL_SIDE_ALPHA) else AuraPalette.OnGroundDisabled,
                            modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                        )
                        if (repeatMode == Player.REPEAT_MODE_ONE) {
                            // The render draws ONE repeat glyph, but the control has THREE states —
                            // mark "repetir una" so it stays distinguishable from "repetir todo".
                            AuraTechnicalText(
                                text = "1",
                                color = transportAccent,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                            )
                        }
                    }
                    }
                }

                // ── Accesos rápidos ───────────────────────────────────────────────────────────────
                // DE-DUPLICATED BY OWNER. This row used to draw five buttons, three of which the queue
                // bar below it ([AuraQueueBar]) already draws with IDENTICAL wiring while the player is
                // expanded — speaker → the same [AudioDeviceBottomSheet], letra → the same
                // `showInlineLyrics` toggle (it is literally passed down as `onToggleLyrics`), cola → the
                // same `queueSheetState.expandSoft()`. Those three now live ONLY in the queue bar. What is
                // left here is what nothing else on this screen owns: like, descarga, búsqueda.
                //
                // FIVE: like, no me gusta, añadir a playlist, descargar, lupa. Biblioteca removed by
                // owner (still in [AuraPlayerMenu]); lupa is the more useful fifth slot.
                // Ecualizador / Vídeo live in [AuraQueueBar]'s bottom row instead.
                //
                // COMPARTIR, el sexto (dueño, 2026-09-17: *"en el reproductor en pantalla completa
                // necesito el botón de compartir"*, con la condición expresa de *"no vayas a dañar el
                // diseño del reproductor ni dañar la estética agregando el botón"*). Por eso entra AQUÍ
                // y no como chrome nuevo: es un glifo más, del mismo tamaño, con el mismo tinte y el
                // mismo foco de TV que los otros cinco, en una fila que ya reparte el ancho sola
                // (SpaceEvenly) — no hay color nuevo, ni fondo nuevo, ni nada que se mueva de sitio.
                // Compartir seguía existiendo solo dentro del menú “Más”, a dos toques.
                Spacer(Modifier.height(if (dense) 2.dp else 6.dp))
                val liked = currentSong?.song?.liked == true
                val quickAccessGlyph = if (dense) 20.dp else 22.dp
                val isLocalTrack = meta.id.isLocalMediaId() || currentSong?.song?.isLocal == true
                // Owner 2026-12-08: the new design has no quick row — its buttons are rows of the ⋯ menu, share is in the bottom row.
                if (!newDesignPlayer) Row(
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    // "No me gusta" — the SAME call the menu row makes, and the same live flow behind it.
                    //
                    // ACTIVE STATE: [AuraIcons] pairs `Heart` with a filled `HeartFilled`, but `ThumbDown`
                    // has no filled twin. Rather than introduce a second dislike silhouette — the classic
                    // pill swaps to Material's `Icons.Filled.ThumbDown`, which is a different drawing
                    // weight from this icon set — the "filled" state is the accent-filled disc this UI
                    // already uses for an active control ([AuraBarButton], AuraQueue.kt), plus the accent
                    // tint every other stateful button in this row uses. One glyph, two unmistakable
                    // states, and the glyph stays identical to the menu row this shortcuts.
                    AuraIconButton(
                        icon = AuraIcons.ThumbDown,
                        contentDescription = stringResource(R.string.action_dislike),
                        onClick = { ActionLog.tap(ActionId.PLR_DISLIKE); playerConnection.toggleDislikeCurrentSong() },
                        firstTap = true,
                        size = quickAccessGlyph,
                        tint = if (disliked) transportAccent else AuraPalette.OnGround.copy(alpha = 0.7f),
                        modifier = Modifier
                            .tvFocusable(isTvOrCar, CircleShape)
                            .then(
                                if (disliked) Modifier.background(
                                    transportAccent.copy(alpha = 0.16f),
                                    CircleShape,
                                ) else Modifier,
                            ),
                    )
                    AuraIconButton(
                        icon = AuraIcons.PlaylistAdd,
                        contentDescription = stringResource(R.string.add_to_playlist),
                        onClick = { ActionLog.tap(ActionId.PLR_ADD_PLAYLIST); showChoosePlaylistDialog = true },
                        firstTap = true,
                        size = quickAccessGlyph,
                        tint = AuraPalette.OnGround.copy(alpha = 0.7f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    // Same 5-slot row always: hiding download on local files made like/search jump.
                    // Done state = the playlist tick (tray+arrow, teal), never a different glyph.
                    downloadButton(meta, quickAccessGlyph, AuraPalette.OnGround.copy(alpha = 0.7f), true, Modifier)
                    AuraIconButton(
                        icon = AuraIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        onClick = {
                            ActionLog.tap(ActionId.PLR_SEARCH)
                            openQuickSearch()
                        },
                        firstTap = true,
                        size = quickAccessGlyph,
                        tint = AuraPalette.OnGround.copy(alpha = 0.7f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    // Row 893: no link for a cloud song; owner 2026-12-21: the `else` below shares its FILE (CloudShare).
                    if (!meta.id.isCloudMediaId()) AuraIconButton(
                        icon = AuraIcons.Share,
                        contentDescription = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.PLR_SHARE)
                            coroutineScope.launch {
                                // Mismo cuerpo que el menú “Más” (local → exportado → enlace): una sola
                                // implementación, para que no acaben compartiendo cosas distintas.
                                shareSong(
                                    context = context,
                                    songId = meta.id,
                                    title = meta.title,
                                    artists = meta.artists.map { it.name },
                                    isLocalTrack = isLocalTrack,
                                    isExported = exportedSongIds.split(',').any { it.trim() == meta.id } ||
                                        exportedVideoIds.split(',').any { it.trim() == meta.id },
                                    isExportedVideo = exportedVideoIds.split(',').any { it.trim() == meta.id },
                                    album = meta.album?.title.orEmpty(),
                                    thumbnailUrl = meta.thumbnailUrl.orEmpty(),
                                    hasVideo = meta.isVideoSong,
                                )
                            }
                        },
                        firstTap = true,
                        size = quickAccessGlyph,
                        tint = AuraPalette.OnGround.copy(alpha = 0.7f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    ) else AuraIconButton(
                        // Owner 2026-12-21: a cloud song is shared as its file (WhatsApp…), never a link.
                        icon = AuraIcons.Share,
                        contentDescription = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.PLR_SHARE)
                            iad1tya.echo.music.cloud.CloudShare.share(context, meta.id)
                        },
                        firstTap = true,
                        size = quickAccessGlyph,
                        tint = AuraPalette.OnGround.copy(alpha = 0.7f),
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
            }
        }

        // ── EL DISEÑO NUEVO (owner 2026-12-08): cabecera, menú ⋯ y fila de abajo ────────────────────
        // Composed only while [newDesignPlayer] holds, so the previous design pays nothing for them (no receiver, no photo).

        // The «Vídeo / Música» rule of the ⋯ row, shared with the header's «Canción | Vídeo» pill (owner 2026-12-09).
        val newDesignOffersVideo: @Composable (MediaMetadata) -> Boolean = { meta ->
            val songBlockedIds by SongModeAvailability.blocked.collectAsState()
            (meta.hasCompatibleVideo &&
                SongModePlanning.offerSongOption(videoMode, meta.isVideoSong, meta.id in songBlockedIds)) ||
                !meta.podcastVideoUrl.isNullOrEmpty()
        }

        // «Reproduciendo desde»: in the bottom row, or without its label in the split pane's header (row 1998).
        val newDesignFrom: @Composable (interactive: Boolean, labelled: Boolean) -> Unit = { interactive, labelled ->
            val remote = remoteTarget
            if (remote != null) {
                // Row 537: «Sonando en <dispositivo>»; a tap brings the playback to this device, from the same second.
                val continueHere: () -> Unit = {
                    ActionLog.tap(ActionId.PLR_CONTINUE_HERE)
                    RemotePlayback.continueHere()
                }
                AuraTechnicalText(
                    text = stringResource(R.string.device_sync_remote_chip, remote.deviceName.ifBlank { "—" }).uppercase(),
                    color = AuraPalette.Teal,
                    modifier = if (interactive) Modifier.clickable(role = Role.Button, onClick = continueHere) else Modifier,
                )
            } else {
                // The previous header's line, the same rules: a live session first, else the list the queue started
                // from (a tap opens it), else the album or the queue's title.
                val fromDoor = sourceRoute?.takeIf {
                    PlayerPlaylistRoute.sourceDoorShown(listenTogetherRole != RoomRole.NONE, remoteActive, queueTitle)
                }
                val fromLine = when (listenTogetherRole) {
                    RoomRole.HOST -> "ESCUCHA COMPARTIDA · ANFITRIÓN"
                    RoomRole.GUEST -> "ESCUCHA COMPARTIDA"
                    else -> (if (fromDoor != null) queueTitle else (mediaMetadata?.album?.title ?: queueTitle))
                        ?.takeIf { it.isNotBlank() }
                }
                // Row 2120 (owner 2026-12-23): the song's source is a line of its own under the list's name. With a large system font
                // three lines do not fit the strip: the caption gives way, never the name or the source.
                val source = playingSource
                if (fromLine != null || source != null) {
                    val density = LocalDensity.current
                    val tightLine = with(density) { TidalPlayerMetrics.BottomTightLineHeight.toDp() }
                    val captionFits = fromLine == null || source == null || tightLine * 3 <= TidalPlayerMetrics.BottomTextRoom
                    // Two lines at the largest font sizes: both shrink to the strip's (or the pane header's) height, none is cut.
                    val room = if (labelled) TidalPlayerMetrics.BottomTextRoom else TidalPlayerMetrics.Circle
                    val fit = if (source == null) 1f else (room / (tightLine * 2)).coerceAtMost(1f)
                    val textSize = TidalPlayerMetrics.BottomTextSize * fit
                    val lineHeight = if (source == null) TidalPlayerMetrics.BottomLineHeight else TidalPlayerMetrics.BottomTightLineHeight * fit
                    val openFrom: () -> Unit = {
                        ActionLog.tap(ActionId.PLR_SOURCE_LIST)
                        fromDoor?.let { navController.navigateOnce(it) }
                        state.collapseAfterNavigate()
                    }
                    val inRoom = listenTogetherRole != RoomRole.NONE
                    Column(
                        modifier = if (fromDoor == null || !interactive) Modifier else Modifier
                            .unstealableClick(openFrom)
                            .clickable(role = Role.Button, onClick = openFrom),
                    ) {
                        if (labelled && !inRoom && captionFits) {
                            Text(
                                text = stringResource(R.string.tv_playing_from),
                                style = AuraType.RowSubtitle.copy(
                                    fontSize = textSize,
                                    lineHeight = lineHeight,
                                ),
                                color = TidalPlayerMetrics.MutedInk,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                        if (fromLine != null) Text(
                            text = fromLine,
                            style = AuraType.RowSubtitle.copy(
                                fontSize = textSize,
                                lineHeight = lineHeight,
                            ),
                            color = if (inRoom) AuraPalette.Violet else AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                        )
                        if (source != null) {
                            AuraPlayingSourceLine(
                                playing = source,
                                style = AuraType.RowSubtitle.copy(fontSize = textSize, lineHeight = lineHeight),
                                color = TidalPlayerMetrics.MutedInk,
                            )
                        }
                    }
                }
            }
        }

        // The ⋯ row's Cast picker (gms; null on foss or with «Google Cast» off), composed with the player so its request outlives the menu.
        val openCastPicker = if (newDesignPlayer) rememberCastPickerOpener() else null
        // Row 1998: the pane's bottom row holds seven 48 dp buttons only from [AURA_PANE_SEVEN_BUTTONS_MIN] on. A narrower one leaves
        // «Letra» to the cover's own and, while the cover does not draw it, gives it the search's place (search is then in the ⋯ menu).
        val paneSevenButtons = (widePlayerMode?.paneWidth ?: 0.dp) >= AURA_PANE_SEVEN_BUTTONS_MIN
        val paneLyricsForSearch = inSplitPane && !paneSevenButtons && !newDesignCoverButtonsDrawn

        // Cabecera, TIDAL's (owner 2026-12-09, measured: [TidalPlayerMetrics]): the artists' round photos on the left (they open
        // the artist, as the artist line does), «Canción | Vídeo» in the middle when the song has its video, and the output
        // picker in its circle at the right edge (Cast is in the ⋯ menu). Row 1998: in the split pane the photos' and the pill's place
        // is the full-view and minimize buttons and what is playing from (the artist line and the chips row open the artists, and
        // «Vídeo / Música» is a chip there), Cast keeps its corner and the speaker is in the bottom row.
        val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->
            androidx.compose.foundation.layout.BoxWithConstraints(modifier = headerModifier) {
            val headerMeta = mediaMetadata
            val headerArtists = headerMeta?.artists.orEmpty().count { it.name.isNotBlank() }
            // The pill only while the song offers its video (the ⋯ row's rule). On a narrow header the stack folds to one photo
            // and «+N» so that at least the pill's icons fit between it and the speaker (owner review 2026-12-09: nothing overlaps).
            val pillShown = headerMeta != null && !showInlineLyrics && newDesignOffersVideo(headerMeta) && !inSplitPane
            val stackPhotos = artistStackPhotos(maxWidth, headerArtists, pillShown)
            // Owner 2026-12-09: with the artists fanned out only they are seen; the pill and the speaker fade out under the fan
            // and back once it folds (one short fade, read in the layer, nothing per frame at rest).
            var artistsOpen by remember { mutableStateOf(false) }
            val behindFan = animateFloatAsState(if (artistsOpen) 0f else 1f, AuraMotion.float, label = "aura-header-behind-fan")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(TidalPlayerMetrics.Circle)) {
                val meta = mediaMetadata
                val named = meta?.artists.orEmpty().filter { it.name.isNotBlank() }
                if (inSplitPane) {
                    // Also with the lyrics open (the bottom row's «Letra» closes them): the pane is always minimized from here.
                    playerPaneButtons()
                    Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                        if (!showInlineLyrics) newDesignFrom(true, false)
                    }
                    // Cast's place, pinned over this corner.
                    if (!showInlineLyrics && openCastPicker != null) Spacer(Modifier.width(TidalPlayerMetrics.Circle))
                } else if (showInlineLyrics) {
                    // The lyrics close where the photo was (the previous design closed them from the queue bar's «Letra»).
                    AuraIconButton(
                        icon = AuraIcons.ChevronDown,
                        contentDescription = stringResource(R.string.cd_close_lyrics),
                        onClick = { ActionLog.tap(ActionId.QBAR_LYRICS); showInlineLyrics = false },
                        firstTap = true,
                        size = 22.dp,
                        tint = AuraPalette.OnGround.copy(alpha = 0.6f),
                    )
                } else if (meta != null && named.isNotEmpty()) {
                    // One photo opens the artist; several stack (two and «+N») and fan out, and each photo opens its artist.
                    // The library's photo, else one artist-page read per artist per run (cached) — never per frame.
                    AuraArtistBubbles(
                        artists = named,
                        onOpenSingle = {
                            ActionLog.tap(ActionId.PLR_ARTISTS)
                            goToArtistOf(meta)
                        },
                        // The fan logs its own taps (PLR_ARTISTS to open it, PLR_ARTIST_PICK for a photo).
                        onOpen = { artist -> openArtistPage(artist) },
                        maxPhotos = stackPhotos,
                        onExpandedChange = { artistsOpen = it },
                    )
                }
                if (!inSplitPane) Spacer(Modifier.weight(1f))
                if (showInlineLyrics) {
                    // The previous header's lyrics controls: full screen and the lyrics menu.
                    AuraIconButton(
                        icon = AuraIcons.Lyrics,
                        contentDescription = stringResource(R.string.cd_lyrics_full_screen),
                        onClick = { ActionLog.tap(ActionId.PLR_LYRICS_FULL); isFullScreen = !isFullScreen },
                        firstTap = true,
                        size = 20.dp,
                        tint = if (isFullScreen) AuraPalette.Teal else AuraPalette.OnGround.copy(alpha = 0.6f),
                    )
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.cd_lyrics_menu),
                        onClick = openLyricsMenu,
                        firstTap = true,
                        size = 22.dp,
                        tint = AuraPalette.OnGround.copy(alpha = 0.6f),
                    )
                }
                // The app's audio-output picker (it lived on the queue bar, which this design does not draw). Owner 2026-12-09:
                // always the speaker, «indicando que allí solo hay cosas de sonido»; its sheet marks the output in use.
                val outputLabel = stringResource(R.string.cd_audio_output)
                val openOutput: () -> Unit = {
                    ActionLog.tap(ActionId.QBAR_OUTPUT)
                    showNewDesignAudioOutput = true
                }
                // Owner 2026-12-18: once, on the first open of the player, a bubble under the speaker says «Transición DJ» is there
                // and the speaker glows three times (a finite animation, only while the bubble shows).
                val (djHintShown, setDjHintShown) = rememberPreference(iad1tya.echo.music.constants.DjSpeakerHintShownKey, false)
                var djHintVisible by remember { mutableStateOf(false) }
                val djHintGlow = remember { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(state.isExpanded, djHintShown, isTvOrCar, inSplitPane) {
                    if (state.isExpanded && !djHintShown && !isTvOrCar && !inSplitPane) {
                        setDjHintShown(true)
                        djHintVisible = true
                        repeat(3) {
                            djHintGlow.animateTo(1f, androidx.compose.animation.core.tween(450))
                            djHintGlow.animateTo(0f, androidx.compose.animation.core.tween(450))
                        }
                        delay(4_000)
                        djHintVisible = false
                    }
                }
                LaunchedEffect(state.isExpanded) { if (!state.isExpanded) djHintVisible = false }
                if (djHintVisible) {
                    androidx.compose.ui.window.Popup(
                        alignment = Alignment.TopEnd,
                        offset = androidx.compose.ui.unit.IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { (TidalPlayerMetrics.Circle + 8.dp).roundToPx() }),
                        onDismissRequest = { djHintVisible = false },
                    ) {
                        Text(
                            text = stringResource(if (iad1tya.echo.music.constants.DJ_PRO_OFFERED) R.string.crossfade_dj_speaker_hint else R.string.crossfade_dj_speaker_hint_one),
                            style = AuraType.MiniArtist,
                            color = AuraPalette.OnGround,
                            maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 220.dp)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                                .background(AuraPalette.GroundDrawn.copy(alpha = 0.92f))
                                .clickable { djHintVisible = false }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                // Row 1998: in the split pane the speaker is in the bottom row.
                if (!inSplitPane) Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .graphicsLayer { alpha = behindFan.value }
                        .size(TidalPlayerMetrics.Circle)
                        .clip(CircleShape)
                        .background(tidalCircleFill, CircleShape)
                        .drawBehind { if (djHintGlow.value > 0f) drawCircle(AuraPalette.Teal.copy(alpha = 0.55f * djHintGlow.value)) }
                        .unstealableClick(openOutput)
                        .clickable(role = Role.Button, onClickLabel = outputLabel, onClick = openOutput)
                        .auraButtonName(outputLabel),
                ) {
                    androidx.compose.material3.Icon(
                        painter = painterResource(R.drawable.speaker_apple),
                        contentDescription = null,
                        tint = AuraPalette.OnGround,
                        // 24 dp: the speaker's glyph is then 14 x 19 dp, TIDAL's 37 x 51 px.
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            // «Canción | Vídeo» (owner 2026-12-09, YouTube Music's pill): top centre, only while the song offers its video (the
            // ⋯ row's rule); the same switch as that row, which stays. It keeps clear of the artists and of the speaker,
            // icons only, and is not drawn when the screen leaves no room for it.
            if (pillShown) {
                AuraHeaderPill(
                    leftReserved = if (headerArtists > 0) artistStackWidth(headerArtists, stackPhotos) else 0.dp,
                    videoMode = videoMode,
                    onPick = { video ->
                        if (video != videoMode) {
                            ActionLog.tap(ActionId.PLR_VIDEO)
                            playerConnection.toggleVideoMode()
                        }
                    },
                    onDrawn = { newDesignPillDrawn = it },
                    modifier = Modifier.fillMaxWidth().height(TidalPlayerMetrics.Circle).graphicsLayer { alpha = behindFan.value },
                )
            }
            }
        }

        // Menú ⋯: everything this design leaves off its screen, playback first, then the song's own actions.
        val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{
            val meta = mediaMetadata ?: return@extras AuraPlayerMenuExtras(emptyList(), emptyList(), playsHere = !isCasting)
            val offersVideo = newDesignOffersVideo(meta)
            val playback = mutableListOf<AuraPlayerMenuRow>()
            // Row 1998: in the split pane the header, the chips row and the bottom row show most of these already (row 1152: nothing
            // repeated).
            // Row 1152 (owner 2026-12-13): no row for what the player shows — «Letra» only while the cover's own is not drawn (the
            // video card, a cover too small for it) and the lyrics are closed (their header closes them); «Vídeo / Música» only
            // while the header's «Canción | Vídeo» is not drawn.
            if (!newDesignCoverButtonsDrawn && !showInlineLyrics && !inSplitPane) playback += AuraPlayerMenuRow(AuraIcons.Lyrics, stringResource(R.string.queue_tab_lyrics), active = showInlineLyrics, atHand = true) {
                ActionLog.tap(ActionId.QBAR_LYRICS)
                showInlineLyrics = !showInlineLyrics
            }
            if (offersVideo && !newDesignPillDrawn && !inSplitPane) {
                playback += AuraPlayerMenuRow(
                    icon = if (videoMode) AuraIcons.Music else AuraIcons.Video,
                    label = stringResource(if (videoMode) R.string.music else R.string.video),
                    active = videoMode,
                    atHand = true,
                ) {
                    ActionLog.tap(ActionId.PLR_VIDEO)
                    playerConnection.toggleVideoMode()
                }
            }
            if (openCastPicker != null && (!inSplitPane || showInlineLyrics)) {
                // Owner 2026-12-09: Cast left the header for this row; the same picker as the button (it logs CAST_BUTTON).
                playback += AuraPlayerMenuRow(AuraIcons.Cast, stringResource(R.string.google_cast), active = castingReal, onClick = openCastPicker)
            }
            if (!inSplitPane || paneLyricsForSearch) playback += AuraPlayerMenuRow(AuraIcons.Search, stringResource(R.string.search), more = true) {
                ActionLog.tap(ActionId.PLR_SEARCH)
                openQuickSearch()
            }
            if (showCommentButton && !inSplitPane) {
                playback += AuraPlayerMenuRow(ImageVector.vectorResource(R.drawable.chat_msg), stringResource(R.string.comments), more = true) {
                    ActionLog.tap(ActionId.QBAR_COMMENTS)
                    showNewDesignComments = true
                }
            }
            if (widePlayerMode != null && !inSplitPane) {
                // Owner 2026-10-15: the split pane / full-screen flip (the previous header's top-left button, which the pane keeps).
                playback += AuraPlayerMenuRow(
                    icon = if (widePlayerMode.split) AuraIcons.FullView else AuraIcons.SplitView,
                    label = stringResource(if (widePlayerMode.split) R.string.cd_player_full_view else R.string.cd_player_split_view),
                    more = true,
                ) { widePlayerMode.onToggle() }
            }
            // The chevron's minimize. The split-aware collapse never minimizes the split pane (row 390), whose header has the chevron,
            // so the row is not offered there; SplitPlayerNavigationGuardTest keeps the chevron as the one plain collapse.
            if (!inSplitPane) playback += AuraPlayerMenuRow(AuraIcons.ChevronDown, stringResource(R.string.cd_minimize_player), more = true) { state.collapseAfterNavigate() }

            val song = mutableListOf<AuraPlayerMenuRow>()
            val mixSource = smartMixSource
            if (mixSource != null && mixSource.isPending(meta) && !isListenTogetherGuest && !inSplitPane) {
                // «Mezcla inteligente» (the chip that opened the previous design's row under the title).
                if (mixSource.canAdd) {
                    song += AuraPlayerMenuRow(AuraIcons.Plus, stringResource(R.string.smart_mix_add, mixSource.name), atHand = true) {
                        ActionLog.tap(ActionId.PLR_SMART_MIX_ADD)
                        addSmartMixSuggestion(coroutineScope, context, database, mixSource, meta)
                    }
                }
                song += AuraPlayerMenuRow(AuraIcons.ThumbDown, stringResource(R.string.smart_mix_remove), atHand = true) {
                    ActionLog.tap(ActionId.PLR_SMART_MIX_REMOVE)
                    removeSmartMixSuggestion(coroutineScope, context, playerConnection.player, mixSource)
                }
            }
            // «No me gusta» is the 👎 next to the ❤ (row 1603: not repeated here).
            // Row 1604 (owner 2026-12-17): «No recomendar» — the song's first artist with an id, online songs only. Asks first.
            val dropArtist = dropArtistOf(meta)
            if (dropArtist != null) {
                song += AuraPlayerMenuRow(AuraIcons.Block, stringResource(R.string.do_not_recommend)) {
                    ActionLog.tap(ActionId.PLR_DO_NOT_RECOMMEND)
                    askArtistDrop(meta, dropArtist)
                }
            }
            // «Añadir a una lista» is the «+» next to the ❤ (row 1152: not repeated here).
            // The download button's own rules (the quick row's, row 505): a song that is downloading, held, downloaded or
            // exported opens the sheet that says so; otherwise «Exportar como MP3» off downloads straight away.
            val phoneTrack = (meta.id.isLocalMediaId() || currentSong?.song?.isLocal == true) && !meta.id.isCloudMediaId()
            if (!phoneTrack && !inSplitPane) {
                val audioDl = download
                val videoDl = videoCompanionDownload
                val isVideo = meta.isVideoSong
                val exporting = exportingSongIds.split(',').any { it.trim() == meta.id }
                val exported = exportedSongIds.split(',').any { it.trim() == meta.id } ||
                    exportedVideoIds.split(',').any { it.trim() == meta.id }
                val deferred = meta.id in pendingDownloadIds
                val active = !downloadsPaused && (
                    audioDl?.state == Download.STATE_QUEUED || audioDl?.state == Download.STATE_DOWNLOADING ||
                        (isVideo && (videoDl?.state == Download.STATE_QUEUED || videoDl?.state == Download.STATE_DOWNLOADING))
                    )
                val held = deferred || (downloadsPaused && (
                    (audioDl != null && audioDl.state != Download.STATE_COMPLETED && audioDl.state != Download.STATE_FAILED) ||
                        (isVideo && videoDl != null && videoDl.state != Download.STATE_COMPLETED && videoDl.state != Download.STATE_FAILED)
                    ))
                val done = audioDl?.state == Download.STATE_COMPLETED
                // The quick row's display, as it was: the same glyph, teal when done, a softer teal while queued, and a
                // ring (with its percentage when known) while it downloads or exports.
                val transferring = active || exporting
                val queuedOnly = deferred && !active
                val doneChrome = done || (exported && !transferring && !queuedOnly)
                val fraction = when {
                    exporting -> liveExportProgress[meta.id]?.takeIf { it >= 0f }?.let { (it / 100f).coerceIn(0f, 1f) }
                    active -> {
                        val audioPct = liveDownloadProgress[meta.id] ?: audioDl?.percentDownloaded ?: -1f
                        val videoPct = if (isVideo) {
                            liveDownloadProgress[videoDownloadMediaId(meta.id)] ?: videoDl?.percentDownloaded ?: -1f
                        } else -1f
                        when {
                            isVideo && audioPct >= 0f && videoPct >= 0f -> ((audioPct + videoPct) / 2f / 100f).coerceIn(0f, 1f)
                            audioPct >= 0f -> (audioPct / 100f).coerceIn(0f, 1f)
                            isVideo && videoPct >= 0f -> (videoPct / 100f).coerceIn(0f, 1f)
                            else -> null
                        }
                    }
                    else -> null
                }
                song += AuraPlayerMenuRow(
                    icon = AuraIcons.Download,
                    label = stringResource(
                        when {
                            doneChrome -> R.string.filter_downloaded
                            transferring -> R.string.downloading
                            else -> R.string.action_download
                        },
                    ),
                    active = doneChrome,
                    atHand = true,
                    tint = if (queuedOnly) AuraPalette.Teal.copy(alpha = 0.85f) else null,
                    trailing = if (!transferring) null else {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (fraction != null) {
                                    AuraTechnicalText(text = "${(fraction * 100).toInt()} %", color = AuraPalette.Teal)
                                    CircularProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = AuraPalette.Teal,
                                        trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = AuraPalette.Teal,
                                        trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
                                    )
                                }
                            }
                        }
                    },
                ) {
                    ActionLog.tap(ActionId.PLR_DOWNLOAD)
                    when {
                        exporting -> Unit
                        active || deferred || done || held || exported -> showDownloadOrExportDialog = true
                        !enableExportAsMp3 -> downloadDirectly()
                        else -> showDownloadOrExportDialog = true
                    }
                }
            }
            // «Ir a la lista» while the song is in one of YOUR playlists (owner 2026-11-22): one opens it, several ask which.
            val songPlaylists by remember(meta.id) { database.playlistsContainingSong(meta.id) }
                .collectAsState(initial = emptyList())
            if (!inSplitPane) when (val door = PlayerPlaylistRoute.door(songPlaylists)) {
                PlayerPlaylistRoute.Door.None -> Unit
                is PlayerPlaylistRoute.Door.Open -> song += AuraPlayerMenuRow(AuraIcons.Library, stringResource(R.string.go_to_playlist)) {
                    ActionLog.tap(ActionId.PLR_GO_PLAYLIST)
                    navigateFromPlayer(door.route)
                }
                is PlayerPlaylistRoute.Door.Choose -> song += AuraPlayerMenuRow(AuraIcons.Library, stringResource(R.string.go_to_playlist)) {
                    ActionLog.tap(ActionId.PLR_GO_PLAYLIST)
                    openSongPlaylistChooser(meta)
                }
            }
            AuraPlayerMenuExtras(playback = playback, song = song, playsHere = !isCasting, coverButtons = newDesignCoverButtonsDrawn)
        }

        // The full player menu, from the queue bar's ⋯ (and, in the new design, from its bottom row's).
        val openPlayerMenuFromPlayer: () -> Unit = {
            menuState.show {
                PlayerMenuHost(
                    mediaMetadata = mediaMetadata,
                    navController = navController,
                    playerBottomSheetState = state,
                    onShowDetailsDialog = {
                        mediaMetadata?.id?.let { id ->
                            // Dismiss the menu BEFORE opening the page: with the menu
                            // composing on top of the page (z-order fix 2026-09-04), leaving
                            // it open would keep the menu's panel over the info page during
                            // its fade-out — the info page must land on top.
                            menuState.dismiss()
                            bottomSheetPageState.show { ShowMediaInfo(id) }
                        }
                    },
                    onDismiss = menuState::dismiss,
                    followDoor = followDoor,
                    fromPlayer = true,
                    playerExtras = if (newDesignPlayer) newDesignMenuExtras else null,
                )
            }
        }

        // Fila de abajo, where the queue bar was: the queue, «Reproduciendo desde», share and ⋯. [interactive] is the bar's
        // own rule — the strip sits, invisible, over the top of the expanded queue, and must not take those taps.
        val newDesignBar: @Composable (Boolean, () -> Unit) -> Unit = { interactive, openQueue ->
            val sharePlaying: (MediaMetadata) -> Unit = { meta ->
                ActionLog.tap(ActionId.PLR_SHARE)
                if (!meta.id.isCloudMediaId()) coroutineScope.launch {
                    // The quick row's own call (local → exported → link): one implementation.
                    shareSong(
                        context = context,
                        songId = meta.id,
                        title = meta.title,
                        artists = meta.artists.map { it.name },
                        isLocalTrack = meta.id.isLocalMediaId() || currentSong?.song?.isLocal == true,
                        isExported = exportedSongIds.split(',').any { it.trim() == meta.id } ||
                            exportedVideoIds.split(',').any { it.trim() == meta.id },
                        isExportedVideo = exportedVideoIds.split(',').any { it.trim() == meta.id },
                        album = meta.album?.title.orEmpty(),
                        thumbnailUrl = meta.thumbnailUrl.orEmpty(),
                        hasVideo = meta.isVideoSong,
                    )
                } else {
                    iad1tya.echo.music.cloud.CloudShare.share(context, meta.id)
                }
            }
            if (!inSplitPane) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    // TIDAL's row (owner 2026-12-09, [TidalPlayerMetrics]): 48 dp circles 24 dp from the edges, centred 35 dp over the
                    // navigation inset.
                    .padding(start = TidalPlayerMetrics.SideMargin, end = TidalPlayerMetrics.SideMargin, bottom = TidalPlayerMetrics.BottomLift)
                    .wrapContentHeight(Alignment.CenterVertically),
            ) {
                AuraIconButton(
                    icon = AuraIcons.Queue,
                    contentDescription = stringResource(R.string.cd_open_queue),
                    onClick = { ActionLog.tap(ActionId.QBAR_QUEUE); openQueue() },
                    // 26 dp: the glyph's three lines are then 14 dp tall, TIDAL's 36 px.
                    size = 26.dp,
                    interactive = interactive,
                    firstTap = true,
                    modifier = Modifier.size(TidalPlayerMetrics.Circle).background(tidalCircleFill, CircleShape),
                )
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = TidalPlayerMetrics.BottomTextStart, end = TidalPlayerMetrics.BottomTextStart),
                ) {
                    newDesignFrom(interactive, true)
                }
                val meta = mediaMetadata
                // Row 893: a cloud song has no link to share; owner 2026-12-21: it shares its FILE instead (CloudShare).
                if (meta != null) {
                    AuraIconButton(
                        icon = AuraIcons.Share,
                        contentDescription = stringResource(R.string.share),
                        onClick = { sharePlaying(meta) },
                        // 23 dp: the glyph is then 18 dp, TIDAL's 47 px.
                        size = 23.dp,
                        tint = AuraPalette.OnGround,
                        interactive = interactive,
                        firstTap = true,
                        modifier = Modifier.size(TidalPlayerMetrics.Circle).background(tidalCircleFill, CircleShape),
                    )
                    Spacer(Modifier.width(TidalPlayerMetrics.CircleGap))
                }
                AuraIconButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = { ActionLog.tap(ActionId.QBAR_MORE); openPlayerMenuFromPlayer() },
                    // 20 dp: the three dots then span 14 dp, TIDAL's 36 px.
                    size = 20.dp,
                    tint = AuraPalette.OnGround,
                    interactive = interactive,
                    firstTap = true,
                    modifier = Modifier.size(TidalPlayerMetrics.Circle).background(tidalCircleFill, CircleShape),
                )
            }
            // Row 1998 (the mockup he chose): the pane's header names the list, so its row keeps what the previous one had, seven (six in
            // a narrow pane) to its width, none under 48 dp.
            else Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = auraPaneRowSidePadding(widePlayerMode?.paneWidth ?: 0.dp))
                    .padding(bottom = TidalPlayerMetrics.BottomLift)
                    .wrapContentHeight(Alignment.CenterVertically),
            ) {
                val fill = tidalCircleFill
                val cell = Modifier
                    .weight(1f)
                    .height(AuraSpacing.MinTouchTarget)
                    .drawBehind { drawCircle(fill, radius = minOf(size.width / 2f - 1.dp.toPx(), 20.dp.toPx())) }
                val button: @Composable (ImageVector, Int, Dp, Color, () -> Unit) -> Unit = { icon, label, glyph, tint, onClick ->
                    AuraIconButton(
                        icon = icon,
                        contentDescription = stringResource(label),
                        onClick = onClick,
                        size = glyph,
                        tint = tint,
                        interactive = interactive,
                        firstTap = true,
                        modifier = cell,
                    )
                }
                button(AuraIcons.Queue, R.string.cd_open_queue, 24.dp, AuraPalette.OnGround) { ActionLog.tap(ActionId.QBAR_QUEUE); openQueue() }
                button(ImageVector.vectorResource(R.drawable.speaker_apple), R.string.cd_audio_output, 22.dp, AuraPalette.OnGround) {
                    ActionLog.tap(ActionId.QBAR_OUTPUT)
                    showNewDesignAudioOutput = true
                }
                if (paneSevenButtons || paneLyricsForSearch) button(AuraIcons.Lyrics, R.string.queue_tab_lyrics, 20.dp, if (showInlineLyrics) AuraPalette.Teal else AuraPalette.OnGround) {
                    ActionLog.tap(ActionId.QBAR_LYRICS)
                    showInlineLyrics = !showInlineLyrics
                }
                mediaMetadata?.let { downloadButton(it, 20.dp, AuraPalette.OnGround, interactive, cell) }
                if (!paneLyricsForSearch) button(AuraIcons.Search, R.string.search, 20.dp, AuraPalette.OnGround) { ActionLog.tap(ActionId.PLR_SEARCH); openQuickSearch() }
                mediaMetadata?.let { button(AuraIcons.Share, R.string.share, 20.dp, AuraPalette.OnGround) { sharePlaying(it) } }
                button(AuraIcons.More, R.string.more_options, 18.dp, AuraPalette.OnGround) { ActionLog.tap(ActionId.QBAR_MORE); openPlayerMenuFromPlayer() }
            }
        }

        // ── LA DISPOSICIÓN ────────────────────────────────────────────────────────────────────────
        // The ONLY thing that changes with the window. Each branch calls the same three blocks above;
        // none of them re-declares a control, a gesture or a preference read.
        // The play/pause of the two full-screen overlays (video and, F-012, canvas): one lambda, so a guest still mutes and
        // a remote / Cast device still gets the order (RemotePlaybackGuardTest counts this routing).
        val immersivePlayPause: () -> Unit = {
            when {
                isListenTogetherGuest -> playerConnection.toggleMute()
                isCasting -> if (castIsPlaying) outsidePause() else outsidePlay()
                else -> playerConnection.togglePlayPause()
            }
        }
        when {
            // 1) LANDSCAPE REAL + VÍDEO → pantalla completa (§2.8). Routed by the REAL orientation, not
            //    by width, for the same reason the classic player does it (Player.kt:2747): the video
            //    surface has two orientation-specific paths and the wide/width rule must not silently
            //    change which one runs. A WIDE PORTRAIT window with video therefore keeps the portrait
            //    shape and its in-slot surface.
            immersiveVideo -> {
                AuraImmersiveVideo(
                    // A Listen Together GUEST does not pause the room — the button mutes, and it must
                    // SAY so and SHOW the mute state, exactly like the main transport a few hundred
                    // lines up. Passing `effectiveIsPlaying` here would have drawn a pause glyph on a
                    // button that mutes: a control that lies about what it does.
                    isPlaying = if (isListenTogetherGuest) !isMuted else effectiveIsPlaying,
                    playPauseDescription = when {
                        isListenTogetherGuest ->
                            if (isMuted) stringResource(R.string.unmute) else stringResource(R.string.mute)
                        effectiveIsPlaying -> stringResource(R.string.pause)
                        else -> stringResource(R.string.play)
                    },
                    canSkipPrevious = canSkipPrevious && !isListenTogetherGuest,
                    canSkipNext = canSkipNext && !isListenTogetherGuest,
                    isTvOrCar = isTvOrCar,
                    inPipMode = inPipMode,
                    title = mediaMetadata?.title,
                    artist = mediaMetadata?.artists
                        ?.filter { it.name.isNotBlank() }
                        ?.joinToString(", ") { it.name }
                        ?.takeIf { it.isNotBlank() },
                    playButtonFill = playButtonFill,
                    playButtonInk = playButtonInk,
                    onPrevious = { ActionLog.tap(ActionId.PLR_VIDEO_PREV); playerConnection.seekToPrevious() },
                    onNext = { ActionLog.tap(ActionId.PLR_VIDEO_NEXT); playerConnection.seekToNext() },
                    onPlayPause = { ActionLog.tap(ActionId.PLR_VIDEO_PLAY); immersivePlayPause() },
                    onExitVideo = { ActionLog.tap(ActionId.PLR_VIDEO_EXIT); playerConnection.toggleVideoMode() },
                    onControlsVisibilityChanged = { immersiveControlsVisible = it },
                )
            }

            immersiveCanvasArtwork != null -> {
                AuraImmersiveCanvas(
                    primaryUrl = immersiveCanvasArtwork.animated,
                    fallbackUrl = immersiveCanvasArtwork.videoUrl,
                    canvasPlaying = isPlaying,
                    isPlaying = if (isListenTogetherGuest) !isMuted else effectiveIsPlaying,
                    playPauseDescription = when {
                        isListenTogetherGuest ->
                            if (isMuted) stringResource(R.string.unmute) else stringResource(R.string.mute)
                        effectiveIsPlaying -> stringResource(R.string.pause)
                        else -> stringResource(R.string.play)
                    },
                    canSkipPrevious = canSkipPrevious && !isListenTogetherGuest,
                    canSkipNext = canSkipNext && !isListenTogetherGuest,
                    isTvOrCar = isTvOrCar,
                    playButtonFill = playButtonFill,
                    playButtonInk = playButtonInk,
                    onPrevious = { ActionLog.tap(ActionId.PLR_CANVAS_PREV); playerConnection.seekToPrevious() },
                    onNext = { ActionLog.tap(ActionId.PLR_CANVAS_NEXT); playerConnection.seekToNext() },
                    onPlayPause = { ActionLog.tap(ActionId.PLR_CANVAS_PLAY); immersivePlayPause() },
                    onControlsVisibilityChanged = { immersiveControlsVisible = it },
                )
            }

            // 2) ANCHO / APAISADO → dos o tres partes.
            //
            //    `isWideLayout` (>= 600 dp of WINDOW width) buys the third part: the live queue column.
            //    A phone in landscape is ~900 dp wide and therefore IS wide — that is deliberate and is
            //    what the classic player does too (Player.kt:3020). The narrower case that survives is a
            //    landscape window under 600 dp (split-screen, free-form): portada a la izquierda,
            //    controles a la derecha, sin cola — there is no room for three.
            //
            //    Con la LETRA abierta the queue column stands down in both, exactly as classic does, so
            //    the lyrics get the full left pane instead of a third of it.
            useWideShape -> {
                // BoxWithConstraints, not a guess: WIDTH buys the queue column, but only HEIGHT can pay
                // for it, and width alone cannot tell the two cases apart — a phone in landscape and a
                // tablet in landscape are equally "wide" and one of them has half the height. One
                // subcomposition per player composition; nothing per frame.
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(
                            WindowInsets.systemBars.only(
                                WindowInsetsSides.Horizontal + WindowInsetsSides.Top,
                            ),
                        )
                        // The collapsed queue bar is drawn over this on exactly the same condition as in
                        // portrait, and its height is sheet-derived — pad by the sheet's own bound or the
                        // bottom of the layout sits under the bar (the classic bug fixed at
                        // Player.kt:2994). Applied BEFORE the constraints are read, so `maxHeight` below
                        // is the height the panes really get.
                        .padding(bottom = queueSheetState.collapsedBound)
                        .then(openQueueOnSwipeUp),
                ) {
                    // ── EL ÚNICO CANJE DE ESTA FORMA, DICHO EN VOZ ALTA ───────────────────────────
                    // Three parts need ~520 dp of height ([AURA_WIDE_COVER_MIN_PANE_HEIGHT]). A tablet,
                    // a TV, a car head unit and an unfolded foldable all clear that. A PHONE in
                    // landscape does not: ~380 dp once the system bars and the queue bar are paid for.
                    //
                    // The classic wide player runs three parts there anyway, and the arithmetic makes its
                    // cover — `weight(1f, fill = false)`, Player.kt:3048 — resolve to nothing. So on a
                    // rotated phone the classic shape shows a queue column, NO cover at all, and a
                    // transport pushed past the bottom edge. A 0 dp cover is not "keeping the cover":
                    // [Thumbnail] is where the cover carousel, the double-tap seek and its multiplier,
                    // the canvas, the rotating cover, the hidden-thumbnail placeholder and the
                    // playback-error retry live, and none of them survive a slot with no height.
                    //
                    // So a short wide window keeps the ARTWORK and stands the queue column down. Nothing
                    // becomes unreachable: the queue bar under the player opens the full queue sheet,
                    // which carries strictly more than the column does (reordenar, deslizar para quitar,
                    // selección múltiple, las pestañas LETRA y RELACIONADOS). This is the one place this
                    // shape deliberately differs from the classic wide player.
                    // Hoisted: `maxHeight` belongs to this BoxWithConstraints and is out of reach inside the Row/Column scopes.
                    val paneTallEnoughForCover = maxHeight >= AURA_WIDE_COVER_MIN_PANE_HEIGHT
                    val showQueuePane = auraShowsQueueColumn(isWideLayout, showInlineLyrics) &&
                        paneTallEnoughForCover
                    // Row 1209: with the cover on top of the controls (a tablet or an open foldable, not a rotated phone) the
                    // now-playing pane scrolls on into the lyrics card, as the phone's page does.
                    val wideLyricsCardShown = largeLyricsCardWanted && showQueuePane
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (showQueuePane) {
                            AuraWideQueuePane(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(start = AuraSpacing.Gutter, end = 10.dp),
                            )
                        } else {
                            artworkContent(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(start = AuraSpacing.Gutter, end = 8.dp),
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(if (showQueuePane) 1.7f else 1f)
                                .fillMaxHeight()
                                // TV / coche: group the now-playing pane so D-pad directional search
                                // moves cleanly between it and the queue column instead of jumping
                                // across the two panes.
                                .focusGroup(),
                        ) {
                            headerContent(Modifier.fillMaxWidth().padding(horizontal = 8.dp))
                            // Owner 2026-10-15 (foldable, lyrics open): the left pane is the lyrics, and the right
                            // pane left its whole top half EMPTY — "habiendo espacio para que se vea la portada".
                            // The cover goes back above the title there. It is a still cover on purpose, not a second
                            // [Thumbnail]: the carousel, the canvas and every cover gesture belong to the one
                            // [Thumbnail] that is not composed while the lyrics take its slot, and two of them would
                            // fight over the same state. Same height guard as the queue shape, so a short window
                            // keeps its controls whole instead of a cover squeezed to nothing.
                            val coverBesideLyrics = showInlineLyrics && !isFullScreen && !showQueuePane &&
                                paneTallEnoughForCover
                            if (coverBesideLyrics) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(1f, matchHeightConstraintsFirst = true)
                                            .clip(AuraShapes.Card)
                                            .background(AuraPalette.coverPlaceholder(mediaMetadata?.id)),
                                    ) {
                                        AuraStableCoverImage(
                                            url = iad1tya.echo.music.ui.player.PlayingSongCover.of(mediaMetadata),
                                            contentScale = if (cropAlbumArt || mediaMetadata?.isVideoSong == true) {
                                                ContentScale.Crop
                                            } else {
                                                ContentScale.Fit
                                            },
                                            decodeTo = 800,
                                            seed = mediaMetadata?.id,
                                            modifier = Modifier.fillMaxSize(),
                                            fallbackUrl = youtubeCoverOrFallback(mediaMetadata?.id, null),
                                            brandWhenMissing = mediaMetadata != null,
                                        )
                                    }
                                }
                            } else if (wideLyricsCardShown) {
                                AuraLyricsCardPage(
                                    sheet = state,
                                    queue = queueSheetState,
                                    scroll = lyricsCardScroll,
                                    connection = lyricsCardScrollConnection,
                                    mediaMetadata = mediaMetadata,
                                    positionProvider = { sliderPosition ?: if (isCasting) castPosition else null },
                                    peek = lyricsCardPeek,
                                    onOpenFullScreen = openLyricsFullFromCard,
                                    cardPadding = PaddingValues(start = AuraSpacing.Gutter, end = AuraSpacing.Gutter, top = 8.dp, bottom = 24.dp),
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                ) {
                                    // The same now-playing pane as below (cover on top, then the controls and the engine bar).
                                    artworkContent(
                                        Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .padding(horizontal = AuraSpacing.Gutter),
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.fillMaxWidth().verticalScroll(wideControlsScroll),
                                    ) {
                                        controlsContent(true)
                                        Spacer(Modifier.height(6.dp))
                                        AuraEngineStatusBar()
                                    }
                                }
                            } else if (showQueuePane) {
                                // Cover ON TOP of the controls — the balanced now-playing pane, not a
                                // huge cover beside a thin column jammed against the screen edge. The
                                // height guard above is what makes this `weight` safe.
                                artworkContent(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = AuraSpacing.Gutter),
                                )
                                Spacer(Modifier.height(6.dp))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            // The controls + engine bar scroll TOGETHER rather than clip. On a window
                            // tall enough for all of it the scroll never engages and this measures
                            // exactly like a plain Column; on a short one the engine bar is one flick
                            // away instead of cut off the bottom edge.
                            if (!wideLyricsCardShown) Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.fillMaxWidth().verticalScroll(wideControlsScroll),
                            ) {
                                controlsContent(true)
                                Spacer(Modifier.height(6.dp))
                                AuraEngineStatusBar()
                            }
                            if (!showQueuePane && !coverBesideLyrics) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 3) VERTICAL — la forma que ya se envía, sin un solo cambio de estructura.
            else -> {
                // BoxWithConstraints, same reason as the wide branch: the density decision needs the
                // height this column REALLY gets, and that is only known after the docked queue bar is
                // paid for. Applied BEFORE the constraints are read, so `maxHeight` below is the truth
                // and not the window height. One subcomposition per player composition, nothing per
                // frame.
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
                        .padding(bottom = queueSheetState.collapsedBound)
                        .then(openQueueOnSwipeUp),
                ) {
                    // The status bar is still inside `maxHeight` — the header pays it itself, below —
                    // so it comes off here before the budget is compared. Without this the same phone
                    // would be judged ~24-48 dp taller than the column the controls actually get.
                    val statusBar = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
                    val denseControls = auraUsesDensePortraitControls(maxHeight - statusBar)
                    // Owner 2026-12-09 (registry 1020): the new design places the cover and every control where TIDAL does, as
                    // fractions of the window (this box starts at the window's top; the docked bar below it is `collapsedBound`).
                    // Review 2026-12-09: the text blocks at the user's font scale (sp → dp), so a larger font moves the
                    // timeline down instead of clipping the artist line; at 1.0 they are Tidal's 51 / 15 dp.
                    val tidalDensity = LocalDensity.current
                    val tidalLayout = if (newDesignPlayer) {
                        val transportHeight = if (denseControls) 56.dp else 64.dp
                        val titleRowHeight = with(tidalDensity) {
                            AuraType.NewDesignPlayerTitle.lineHeight.toDp() + TIDAL_TITLE_TO_ARTIST + AuraType.NewDesignPlayerArtist.lineHeight.toDp()
                        }
                        val timesLineHeight = with(tidalDensity) { AuraType.NewDesignTimecode.lineHeight.toDp() }
                        if (inSplitPane) {
                            auraPanePlayerLayout(
                                paneWidth = maxWidth,
                                bodyHeight = maxHeight,
                                headerBottom = statusBar + TidalPlayerMetrics.HeaderTop + TidalPlayerMetrics.Circle,
                                coverRoom = TIDAL_COVER_SHADOW_ROOM,
                                transportHeight = transportHeight,
                                // Row 1998: with the chips row under the artist (AuraChip: 26 dp around its line).
                                titleRowHeight = auraPaneTitleRowHeight(tidalDensity),
                                timesLineHeight = timesLineHeight,
                                lyricsOpen = showInlineLyrics,
                                canFillSpare = paneHasNext || lyricsUnderCover && !showVideoSurface,
                                video = showVideoSurface,
                            )
                        } else {
                            auraTidalPlayerLayout(
                                windowWidth = maxWidth,
                                windowHeight = maxHeight + queueSheetState.collapsedBound,
                                bodyHeight = maxHeight,
                                coverRoom = TIDAL_COVER_SHADOW_ROOM,
                                transportHeight = transportHeight,
                                titleRowHeight = titleRowHeight,
                                timesLineHeight = timesLineHeight,
                            )
                        }
                    } else null
                    // Row 1196 (owner 2026-12-13, «letra por letra abajo de la portada… tal cual como lo hace SimpMusic»): with
                    // «Letra bajo la portada» the page scrolls on past the controls into the lyrics card, as SimpMusic's does. The
                    // page keeps this box's height, so the cover and the controls sit exactly where they did. Not while the lyrics
                    // already hold the cover's slot (one lyrics clock, row 369) nor while a video plays there (one surface).
                    val lyricsCardShown = tidalLayout != null && lyricsUnderCover && !showInlineLyrics && !showVideoSurface
                    if (tidalLayout != null) {
                        // Row 2090: a tall split pane's rest holds the next songs; after the last one the lyrics card rises into it (on
                        // screen from the start, so its lyrics are live without a scroll).
                        val lyricsCardRaised = if (inSplitPane && lyricsCardShown && !paneHasNext) tidalLayout.spareHeight else 0.dp
                        val lyricsCardPageHeight = maxHeight - lyricsCardRaised
                        val lyricsCardRevealPx = if (lyricsCardRaised > 0.dp) 0 else with(LocalDensity.current) { AURA_LYRICS_CARD_REVEAL.roundToPx() }
                        // The card's lyrics (and their clock) only once a good part of the card is on screen, the player is fully
                        // open (not during its opening slide) and the queue is at rest — so the queue's LETRA tab does not run
                        // beside them. Review: a gesture they carry is never cut — while a finger is on the page, the page is
                        // scrolling or the queue follows the drag, lyrics that were in stay in (`lyricsCardHeld`).
                        val lyricsCardSeen by remember(state, queueSheetState, lyricsCardRevealPx) {
                            derivedStateOf {
                                auraLyricsCardSeen(lyricsCardScroll.value, lyricsCardRevealPx) && state.isExpanded &&
                                    queueSheetState.isCollapsed && !queueSheetState.contentWarm
                            }
                        }
                        val lyricsCardBusy by remember(lyricsCardScrollConnection) {
                            derivedStateOf {
                                lyricsCardScrollConnection.pressed || lyricsCardScroll.isScrollInProgress ||
                                    lyricsCardScrollConnection.queueFollows
                            }
                        }
                        var lyricsCardHeld by remember { mutableStateOf(false) }
                        LaunchedEffect(lyricsCardSeen, lyricsCardBusy) {
                            lyricsCardHeld = lyricsCardBusy && (lyricsCardSeen || lyricsCardHeld)
                        }
                        val lyricsCardLive = lyricsCardSeen || lyricsCardHeld
                        Column(
                            modifier = if (lyricsCardShown) {
                                Modifier.fillMaxSize()
                                    .auraTrackPagePress(lyricsCardScrollConnection)
                                    .nestedScroll(lyricsCardScrollConnection)
                                    .verticalScroll(lyricsCardScroll)
                            } else Modifier.fillMaxSize(),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = if (lyricsCardShown) {
                                    Modifier.fillMaxWidth().height(lyricsCardPageHeight)
                                } else Modifier.fillMaxSize(),
                            ) {
                                Spacer(Modifier.height(tidalLayout.slotTop))
                                // The one part that gives way (review 2026-12-09): the cover slot takes at most Tidal's height and
                                // only what the controls leave, so the read-out the centre label opens or a large font shrinks the
                                // cover instead of pushing the transport under the docked bar.
                                artworkContent(Modifier.weight(1f, fill = false).heightIn(max = tidalLayout.slotHeight).fillMaxWidth())
                                Spacer(Modifier.height(tidalLayout.coverToTitle))
                                CompositionLocalProvider(LocalAuraTidalLayout provides tidalLayout) {
                                    controlsContent(denseControls)
                                }
                                // Never scrolled by itself: every drag stays the page's, the queue's and the sheet's (rows 390, 1196).
                                if (tidalLayout.spareHeight > lyricsCardRaised) {
                                    AuraWideQueuePane(
                                        upNextOnly = true,
                                        scrollable = false,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(tidalLayout.spareHeight)
                                            .padding(horizontal = AuraSpacing.Gutter),
                                    )
                                }
                            }
                            if (lyricsCardShown) {
                                AuraPlayerLyricsCard(
                                    live = lyricsCardLive,
                                    mediaMetadata = mediaMetadata,
                                    positionProvider = { sliderPosition ?: if (isCasting) castPosition else null },
                                    peek = lyricsCardPeek,
                                    onOpenFullScreen = {
                                        lyricsFullFromCard = true
                                        showInlineLyrics = true
                                        isFullScreen = true
                                    },
                                    modifier = Modifier.padding(
                                        start = TidalPlayerMetrics.SideMargin,
                                        end = TidalPlayerMetrics.SideMargin,
                                        top = 8.dp,
                                        bottom = 24.dp,
                                    ),
                                )
                            }
                        }
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (newDesignPlayer) {
                            newDesignHeader(
                                Modifier
                                    .fillMaxWidth()
                                    // Row 1196 review: over the scrolled page the header gets the player's ground (read in draw).
                                    .then(if (lyricsCardShown) Modifier.auraLyricsCardHeaderScrim { lyricsCardScroll.value } else Modifier)
                                    .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                                    .padding(start = TidalPlayerMetrics.SideMargin, end = TidalPlayerMetrics.SideMargin, top = TidalPlayerMetrics.HeaderTop),
                            )
                        } else headerContent(
                            Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                                .padding(horizontal = 8.dp),
                        )
                        if (newDesignWideVideo) {
                            // Owner 2026-12-09 (his open-foldable reference): the video right under the header, a small gap, then
                            // the title — not centred in a stretched slot.
                            Spacer(Modifier.height(NEW_DESIGN_WIDE_VIDEO_GAP))
                            artworkContent(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(NEW_DESIGN_WIDE_VIDEO_GAP))
                            controlsContent(denseControls)
                        } else if (splitLyricsCardShown && tidalLayout == null) {
                            // Row 1209: the split pane's page scrolls on into the lyrics card; the header above stays.
                            AuraLyricsCardPage(
                                sheet = state,
                                queue = queueSheetState,
                                scroll = lyricsCardScroll,
                                connection = lyricsCardScrollConnection,
                                mediaMetadata = mediaMetadata,
                                positionProvider = { sliderPosition ?: if (isCasting) castPosition else null },
                                peek = lyricsCardPeek,
                                onOpenFullScreen = openLyricsFullFromCard,
                                cardPadding = PaddingValues(start = AuraSpacing.Gutter, end = AuraSpacing.Gutter, top = 8.dp, bottom = 24.dp),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            ) {
                                artworkContent(Modifier.weight(1f).fillMaxWidth())
                                controlsContent(denseControls)
                            }
                        } else if (tidalLayout == null) {
                            artworkContent(Modifier.weight(1f).fillMaxWidth())
                            controlsContent(denseControls)
                        }
                        // Engine status now lives between the timeline's times (TIDAL-style centre label).
                    }
                }
            }
        }

        // FULL-SCREEN LYRICS (owner 2026-10-13: the header button "no funciona"). `isFullScreen` used to
        // flip a flag that only hid the queue bar — the redesigned container [AuraLyricsScreen] existed but
        // nothing ever composed it, so tapping the button changed nothing visible. It is drawn here, over the
        // whole player, only while the lyrics are open AND the flag is on; closing returns to the inline
        // lyrics (`isFullScreen = false`), and the LaunchedEffect above also clears it if the lyrics close.
        if (isFullScreen && showInlineLyrics && !immersiveVideo) {
            AuraLyricsScreen(
                navController = navController,
                // Row 1196: opened from the lyrics card, closing goes back to the card, not to the lyrics in the cover's slot.
                onClose = {
                    isFullScreen = false
                    if (lyricsFullFromCard) {
                        lyricsFullFromCard = false
                        showInlineLyrics = false
                    }
                },
                // Consumes taps on empty areas so they never fall through to the player drawn underneath.
                modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } },
                positionProvider = { sliderPosition ?: if (isCasting) castPosition else null },
                lyricsFooter = lyricsFooter,
                playerFace = newDesignPortrait,
            )
        }

        // CAST: pinned top-right (owner). Hidden while inline lyrics are open — the lyrics pane owns
        // that corner; Cast must not float over the text. Also gated on immersiveControlsVisible so
        // fullscreen video tap-to-hide stays a clean view. Not in the new design (owner 2026-12-09: «quítalo del
        // reproductor, que quede en el menú de los tres puntos»): its ⋯ menu has the row ([openCastPicker]).
        // Row 1998: the split pane keeps it in its corner (the mockup he chose), on the line of the new header's buttons.
        if ((!newDesignPlayer || inSplitPane) &&
            !LocalIsInPipMode.current &&
            !queueSheetState.isExpanded &&
            immersiveControlsVisible &&
            !showInlineLyrics
        ) {
            CastButton(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .windowInsetsPadding(
                        WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.End)
                    )
                    // REAL touch target (owner report: the button needed several taps, and a missed tap
                    // leaked to the gestures underneath — it even changed the song). The clickable inside
                    // [CastButton] is now a 48 dp circle (Android's minimum touch target; it was bumped
                    // from 22 dp to 40 dp once already and still wasn't enough) — the outer box below MUST
                    // match it, or Compose clips hit-testing to the smaller outer bounds and only the
                    // centre answers again, same failure mode as the original 22 dp bug.
                    // 8 dp end + 48 dp box = 56 dp from the screen edge, which the header's 48 dp end
                    // reservation (see the title Column's padding, kept in step with this) still clears
                    // exactly; 0 dp vertical keeps the 48 dp box inside the 48 dp header so it never spills
                    // onto the artwork's swipe-to-skip.
                    // Registry 424: 64 dp now (was 48 — fifth report). It grows 8 dp UP (into the status-bar inset,
                    // which nothing else answers in) and 8 dp down, so the icon stays exactly where it was and the
                    // 48 dp header does not spill further onto the artwork's swipe-to-skip.
                    .offset(y = if (newDesignPlayer) 2.dp else (-8).dp)
                    .padding(start = 0.dp, end = 0.dp, top = 0.dp, bottom = 0.dp)
                    .size(CAST_TOUCH_TARGET)
                    // Owner 2026-10-15 (third report): the button sits INSIDE the sheet's vertical drag
                    // detector, which claims any touch whose finger rolls past the touch slop and cancels
                    // the click. The shield (see [shieldTapsFromAncestorDrags]) is an ancestor of the
                    // button's clickable, so it consumes the gesture after the button saw it: the tap
                    // fires even if the thumb drifts, and the sheet does not start dragging from here.
                    .shieldTapsFromAncestorDrags(),
                tintColor = AuraPalette.OnGround,
            )
        }

        // `!immersiveVideo` as well as `!isFullScreen`: the collapsed queue bar would otherwise sit on
        // top of the fullscreen video's own bottom transport — the same reason the classic player hides
        // it there (Player.kt:3401). In PORTRAIT video the bar deliberately stays, because that shape
        // keeps the whole player and only swaps the artwork slot.
        if (!isFullScreen && !immersiveVideo && immersiveCanvasArtwork == null) {
            QueueHost(
                state = queueSheetState,
                playerBottomSheetState = state,
                navController = navController,
                background = AuraPalette.Ground,
                onBackgroundColor = AuraPalette.OnGround,
                textBackgroundColor = AuraPalette.OnGround,
                textButtonColor = AuraPalette.OnGround,
                iconButtonColor = AuraPalette.OnAccent,
                pureBlack = pureBlack,
                showInlineLyrics = showInlineLyrics,
                // The queue sheet is part of "the player surface", so it takes the same style — it was
                // being handed the parameter's DEFAULT while the player drew something else.
                playerBackground = ground.style,
                onToggleLyrics = { showInlineLyrics = !showInlineLyrics },
                onMore = openPlayerMenuFromPlayer,
                followDoor = followDoor,
                newDesignBar = if (newDesignPlayer) newDesignBar else null,
                // The queue's ground is the player's: plain with «Predeterminado» in the new design, as the player's.
                newDesignGround = newDesignPortrait,
            )
        }
        }
    }
}

// ── VÍDEO A PANTALLA COMPLETA (APAISADO) ──────────────────────────────────────────────────────────

/**
 * §2.8 of the inventory — *"Reproductor > vídeo a pantalla completa (apaisado)"* — in the redesign's
 * language, and the reason rotating a video no longer swaps in the classic sheet.
 *
 * ## Why this exists rather than "just show the wide layout with a video in the cover slot"
 * Landscape is where users actually watch. The classic shape hides the system bars, crops the picture
 * edge to edge, and reduces to four controls that get out of the way — anything else is a video with a
 * player pasted on top of it. This reproduces that behaviour term for term (Player.kt:2761-2900):
 *
 *  · **`fillCrop = true`** on the SAME [PlayerVideoSurface] — one implementation, one TextureView
 *    contract. Video in this app is a DEDICATED ExoPlayer and nothing here touches the main one; the
 *    only call it makes about video is [onExitVideo], which flips `videoMode`.
 *  · **The single-surface rule.** In PiP the top-level overlay in `MainActivity` owns the surface, so
 *    this composable binds nothing — attaching a second TextureView is what used to freeze the picture
 *    on PiP exit (registry #43).
 *  · **System bars hidden and always restored.** Deliberately NOT gated on "Ocultar la barra de estado
 *    en pantalla completa": that switch scopes itself to the fullscreen LYRICS, and the classic video
 *    branch does not read it either. `onDispose` shows them unconditionally — a user left without a
 *    status bar cannot recover without killing the app.
 *  · **Tap toggles the controls; they auto-hide after 3.5 s.** The timer is NOT keyed on `isPlaying`,
 *    because a rebuffering HD video would otherwise restart it forever and they would never hide.
 *
 * ## TV y coche
 * A remote cannot tap hidden controls back, so on [isTvOrCar] they **never** auto-hide, ANY D-pad key
 * re-shows them (the handler returns `false`, so the key still performs its normal focus navigation),
 * and focus is driven onto play/pause on entry. Every button carries the ring.
 *
 * ## Thermal / battery
 * Nothing per frame: one surface, one spring fade, one 3.5 s coroutine that ends. No blur, no ambient
 * backdrop — the picture covers the screen, so there is nothing to paint behind it.
 */
@Composable
private fun AuraImmersiveVideo(
    isPlaying: Boolean,
    playPauseDescription: String,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    isTvOrCar: Boolean,
    inPipMode: Boolean,
    title: String?,
    artist: String?,
    playButtonFill: Brush,
    playButtonInk: Color,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    onExitVideo: () -> Unit,
    onControlsVisibilityChanged: (Boolean) -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val videoUrl by playerConnection.videoUrl.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val view = LocalView.current
    AuraVideoFullScreenExit()

    DisposableEffect(Unit) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        runCatching {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose { runCatching { controller?.show(WindowInsetsCompat.Type.systemBars()) } }
    }

    var controlsVisible by remember { mutableStateOf(true) }
    val publishVisibility by rememberUpdatedState(onControlsVisibilityChanged)
    LaunchedEffect(controlsVisible) { publishVisibility(controlsVisible) }
    DisposableEffect(Unit) { onDispose { publishVisibility(true) } }

    LaunchedEffect(controlsVisible, inPipMode, isTvOrCar) {
        if (controlsVisible && !inPipMode && !isTvOrCar) {
            delay(3500)
            controlsVisible = false
        }
    }

    val playFocus = remember { FocusRequester() }
    LaunchedEffect(isTvOrCar, controlsVisible) {
        if (isTvOrCar && controlsVisible) {
            repeat(10) {
                runCatching { playFocus.requestFocus() }
                delay(50)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent {
                if (isTvOrCar && it.type == KeyEventType.KeyDown) controlsVisible = true
                false
            }
            .pointerInput(inPipMode) {
                detectTapGestures { if (!inPipMode) controlsVisible = !controlsVisible }
            },
    ) {
        if (!inPipMode) {
            PlayerVideoSurface(
                playerConnection = playerConnection,
                modifier = Modifier.fillMaxSize(),
                // Upright (AuraVideoFullScreen.inPlace) the whole 16:9 picture, letterboxed; turned, it fills the screen.
                fillCrop = !AuraVideoFullScreen.inPlace,
                videoUrl = videoUrl,
            )
            if (!rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)) {
                AsyncImage(
                    model = mediaMetadata?.thumbnailUrl,
                    contentDescription = null,
                    contentScale = if (AuraVideoFullScreen.inPlace) ContentScale.Fit else ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // The fullscreen TextureView can swallow taps, so a transparent layer over it keeps
            // tap-to-toggle reliable. Same device as the classic branch (Player.kt:2821).
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) { detectTapGestures { controlsVisible = !controlsVisible } },
            )
        }

        if ((inPipMode || controlsVisible) && title != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = title,
                    style = AuraType.RowTitle,
                    color = Color.White,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                if (artist != null) {
                    Text(
                        text = artist,
                        style = AuraType.RowSubtitle,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !inPipMode,
            enter = fadeIn(animationSpec = AuraMotion.float),
            exit = fadeOut(animationSpec = AuraMotion.float),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    // Absorb taps that land in the control band (and its gaps) so a near-miss on a
                    // button does not fall through to the video and hide the controls.
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                AuraIconButton(
                    icon = AuraIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.previous),
                    onClick = onPrevious,
                    enabled = canSkipPrevious,
                    size = 32.dp,
                    firstTap = true,
                    tint = Color.White,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
                AuraPlayButton(
                    isPlaying = isPlaying,
                    contentDescription = playPauseDescription,
                    onClick = onPlayPause,
                    diameter = 56.dp,
                    firstTap = true,
                    fill = playButtonFill,
                    ink = playButtonInk,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .tvFocusable(isTvOrCar, CircleShape),
                )
                AuraIconButton(
                    icon = AuraIcons.SkipNext,
                    contentDescription = stringResource(R.string.next),
                    onClick = onNext,
                    enabled = canSkipNext,
                    size = 32.dp,
                    firstTap = true,
                    tint = Color.White,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
                // The way OUT of video. Names the DESTINATION — "Música" — exactly like the classic
                // affordance, whose glyph is literally `music_note` while video is on.
                // Owner 2026-10-20: not offered for a video whose song audio is refused (it would only error).
                val songBlockedIds by SongModeAvailability.blocked.collectAsState()
                val exitId = playerConnection.mediaMetadata.collectAsState().value?.id
                if (exitId == null || exitId !in songBlockedIds) {
                    AuraIconButton(
                        icon = AuraIcons.Video,
                        contentDescription = stringResource(R.string.music),
                        onClick = onExitVideo,
                        size = 26.dp,
                        tint = AuraPalette.Teal,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
            }
        }
    }
}

/**
 * F-012 (owner 2026-11-22, registry #48): the classic player's «Fondo animado a pantalla completa en horizontal» in the
 * Aura shape — only the canvas, full bleed, with previous / play / next that hide after 3.5 s and come back on a tap.
 * The same overlay as [AuraImmersiveVideo], without the video surface, the system-bar hiding or the way out of video.
 */
@Composable
private fun AuraImmersiveCanvas(
    primaryUrl: String?,
    fallbackUrl: String?,
    canvasPlaying: Boolean,
    isPlaying: Boolean,
    playPauseDescription: String,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    isTvOrCar: Boolean,
    playButtonFill: Brush,
    playButtonInk: Color,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    onControlsVisibilityChanged: (Boolean) -> Unit,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    val publishVisibility by rememberUpdatedState(onControlsVisibilityChanged)
    LaunchedEffect(controlsVisible) { publishVisibility(controlsVisible) }
    DisposableEffect(Unit) { onDispose { publishVisibility(true) } }

    LaunchedEffect(controlsVisible, isTvOrCar) {
        if (controlsVisible && !isTvOrCar) {
            delay(3500)
            controlsVisible = false
        }
    }

    val playFocus = remember { FocusRequester() }
    LaunchedEffect(isTvOrCar, controlsVisible) {
        if (isTvOrCar && controlsVisible) {
            repeat(10) {
                runCatching { playFocus.requestFocus() }
                delay(50)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent {
                if (isTvOrCar && it.type == KeyEventType.KeyDown) controlsVisible = true
                false
            },
    ) {
        iad1tya.echo.music.ui.player.CanvasArtworkPlayer(
            primaryUrl = primaryUrl,
            fallbackUrl = fallbackUrl,
            isPlaying = canvasPlaying,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) { detectTapGestures { controlsVisible = !controlsVisible } },
        )

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(animationSpec = AuraMotion.float),
            exit = fadeOut(animationSpec = AuraMotion.float),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.35f))
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                AuraIconButton(
                    icon = AuraIcons.SkipPrevious,
                    contentDescription = stringResource(R.string.previous),
                    onClick = onPrevious,
                    enabled = canSkipPrevious,
                    size = 32.dp,
                    firstTap = true,
                    tint = Color.White,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
                AuraPlayButton(
                    isPlaying = isPlaying,
                    contentDescription = playPauseDescription,
                    onClick = onPlayPause,
                    diameter = 56.dp,
                    firstTap = true,
                    fill = playButtonFill,
                    ink = playButtonInk,
                    modifier = Modifier
                        .focusRequester(playFocus)
                        .tvFocusable(isTvOrCar, CircleShape),
                )
                AuraIconButton(
                    icon = AuraIcons.SkipNext,
                    contentDescription = stringResource(R.string.next),
                    onClick = onNext,
                    enabled = canSkipNext,
                    size = 32.dp,
                    firstTap = true,
                    tint = Color.White,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
            }
        }
    }
}

// ── EL FONDO DEL REPRODUCTOR ES TUYO ──────────────────────────────────────────────────────────────

/**
 * "Fondo del reproductor" ([PlayerBackgroundStyleKey]), the SEVEN values, made real in this shape.
 *
 * ## What was wrong
 * `AuraPortraitPlayer` hard-coded its ground (`auraScreenBackground(bloom)`), `AuraQueue` took a
 * `playerBackground` parameter and carried `@Suppress("UNUSED_PARAMETER")` on it, and the Apariencia row
 * carried a subtitle saying the new portrait player "keeps its own ambient background". Six of the seven
 * values did nothing — including [PlayerBackgroundStyle.APPLE_MUSIC], which `App.kt:604` SEEDS on every
 * fresh install, so the shipped default value of the setting was one the new player did not honour.
 *
 * ## The rule these implement
 * **El fondo del reproductor es tuyo; lo que va encima es de Aura.** The seven values own exactly ONE
 * layer — the ground of the player surface (this sheet, its queue sheet and the mini pill). The header,
 * the `Thumbnail(host = OPAQUE_DARK)` artwork slot, the title block, the transport, the quick-access row
 * and the engine bar are untouched by every one of them.
 *
 * ## The contrast budget, and why the styles are tints rather than full-bleed covers
 * Because nothing above the ground moves, the redesign's ink does not move either: the player draws text
 * at [AuraPalette.OnGroundMuted] (55 %), [AuraPalette.OnGroundFaint] (50 %) and, in the queue,
 * [AuraPalette.OnGroundGhost] (48 %) — steps calibrated against `#060A12`. The classic player solves this
 * by switching its text to full white whenever the ground becomes artwork; that is exactly the "layer
 * above" this rule forbids. So the ground carries a budget instead:
 *
 *  · **Flat (uniform) artwork — the blurred cover — is capped at [AURA_COVER_ALPHA] = 10 %.** That is the
 *    same alpha the render fills [AuraPalette.SurfaceLine] with, so the brightest imaginable cover (a
 *    uniformly white sleeve) can lift the ground no further than `SurfaceLine` over `Ground` — which is
 *    literally `colorScheme.surfaceContainerHigh` in this app's own theme (ui/theme/Theme.kt), a surface
 *    it already prints text on. Measured at that worst case the 55 % step reads 5.2:1, the 50 % step
 *    4.6:1 and the 48 % ghost step 4.3:1 (it is 4.55:1 on the bare ground). Every real cover is darker
 *    than white, so every real case sits between those and today's values.
 *  · **Localised artwork — gradients that fade to transparent — follows the ambient bloom's own
 *    0.24–0.32 ceiling**, because that is the level the shipped [PlayerBackgroundStyle.DEFAULT] ground
 *    has always drawn at and the design it was signed off on.
 *
 * ## The thermal budget
 *  · The artwork COLOURS are free: they are the ones [AuraBloomCache] already extracts once per track
 *    for the bloom. No style adds a decode, a `Palette` pass or a cache.
 *  · The blurred cover is the cheap glass this app already ships (`MiniPlayer.kt`,
 *    `PlayerBackgroundStyle.BLUR`): ONE 128×128 decode per track under `Modifier.blur`, guarded by
 *    `Build.VERSION.SDK_INT >= S`. It is a small still image in a cached layer, never a backdrop sample.
 *  · The two moving styles read their phase INSIDE a draw lambda over brushes built in
 *    `drawWithCache` — draw invalidation only, no recomposition and no per-frame allocation — and they
 *    stop dead under Performance Mode, thermal throttling or a LOW hardware tier, exactly like the
 *    classic player's own backgrounds (Player.kt:1015).
 *  · A sheet's ground slot is not composed while the sheet is collapsed (`BottomSheet.kt`), so the
 *    motion only runs while the player is actually open.
 */
@Immutable
internal data class AuraGroundRecipe(
    /** Multiplier on the ambient bloom, 0 = no bloom. */
    val bloom: Float = 0f,
    /** Blurred-cover alpha as a fraction of [AURA_COVER_ALPHA]; 0 = no cover. */
    val cover: Float = 0f,
    val coverBlur: Dp = 34.dp,
    val coverSaturation: Float = 1f,
    val coverScale: Float = 1f,
    /** Slow rotation of the (already blurred, already cached) cover layer. */
    val spin: Boolean = false,
    /** Vertical artwork gradient, alpha at the TOP edge; fades to nothing. 0 = none. */
    val wash: Float = 0f,
    /** Two artwork lobes. [drift] moves them; false draws the same two, still. */
    val lobes: Float = 0f,
    val drift: Boolean = false,
    /** The frosted film + top hairline of the glass look. Shares the flat budget with [cover]. */
    val film: Float = 0f,
)

/**
 * Owner 2026-12-02 («reproductor estilo Tidal»: the ground moved and beat with the music; Tidal's is almost
 * still): the full-screen player keeps this fraction of the ambient movement — the bloom lobes travel and
 * breathe this much, and the drifting lobes / turning mesh take 1/this as long per cycle. Colours untouched.
 */
internal const val AURA_PLAYER_GROUND_MOTION = 0.35f

/**
 * Owner 2026-12-08 (the new player design: «fondo liso teñido de la portada»): the new design paints only the cover-tinted
 * ground — no bloom, no lobes, no blurred cover, nothing moving. Owner 2026-12-09 («las sombras que generaba Aura antes en las
 * portadas elimínalas en la portada del reproductor de pantalla completa y solo deja el nuevo sombreado de TIDAL»): that now holds
 * for EVERY «Fondo del reproductor», not only «Predeterminado» — the other styles' glow / blurred cover read as the old shade around
 * the cover. The setting keeps working in the previous design, which is untouched. Pure, for test.
 */
internal fun auraNewDesignGroundRecipe(
    newDesign: Boolean,
    style: PlayerBackgroundStyle,
    recipe: AuraGroundRecipe,
): AuraGroundRecipe = if (newDesign) AuraGroundRecipe() else recipe

/** A [motion]-scaled cycle: slower movement, same loop. Pure, for test. */
internal fun auraGroundMotionPeriodMs(baseMs: Int, motion: Float): Int =
    (baseMs / motion.coerceIn(0.1f, 1f)).toInt()

/**
 * The flat white-equivalent ceiling any style may add to the ground. See the KDoc above.
 *
 * `internal` so `AuraPlayerGroundTest` can pin the claim rather than restate the number.
 */
internal const val AURA_COVER_ALPHA = 0.10f

/** Everything the ground layers need, resolved once per (style, track, thermal state). */
@Stable
internal class AuraGround internal constructor(
    val style: PlayerBackgroundStyle,
    internal val recipe: AuraGroundRecipe,
    internal val bloom: AuraBloomState,
    internal val artwork: AuraBloomColors,
    internal val coverUrl: String?,
)

/**
 * Resolves the ground for the current track. Call ONCE per surface; it already contains
 * [rememberAuraBloom], so a caller must not resolve the bloom a second time.
 *
 * @param styleOverride the style the CALLER has already decided on, for two different reasons. The queue
 *   sheet passes what the player handed it, so the two halves of the player surface can never read the
 *   preference at two different instants and disagree. The mini pill passes its OWN key
 *   ([iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey], AuraShell.kt) — a separate control from
 *   the player's, exactly as in the classic app — so for the pill this is not "the same value, resolved
 *   once" but "a different value entirely". Null re-reads [PlayerBackgroundStyleKey], which is what the
 *   player itself does. Everything downstream (the local-media pin, the API-31 cover gate, the thermal
 *   gate) applies identically whichever way the style arrived.
 */
@Composable
internal fun rememberAuraGround(
    mediaId: String?,
    thumbnailUrl: String?,
    styleOverride: PlayerBackgroundStyle? = null,
): AuraGround {
    val bloom = rememberAuraBloom(mediaId)
    val context = LocalContext.current

    // Read unconditionally, decide afterwards — the same discipline as the rest of this file.
    val storedStyle by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        // Row 353 (owner 2026-10-08): the full-screen player wears the Inicio look by default —
        // «Predeterminado» = cover-tinted ground + the animated cover-colour bloom. App.kt moves stored
        // values to it once (applyPlayerBgHomeLookV1).
        defaultValue = PlayerBackgroundStyle.DEFAULT,
    )
    val stylePref = styleOverride ?: storedStyle
    val highPerfMode by rememberPreference(HighPerformanceModeKey, false)
    val deviceThrottle = rememberDeviceThrottle()
    val rawTierLow = remember {
        DeviceCapabilities.tier(context) == DeviceTier.LOW
    }

    // A local file has no remote cover to extract from, and the classic player pins it to DEFAULT for
    // exactly that reason (Player.kt:344). Same rule, so the two shapes agree on what a local track gets.
    val isLocalMedia = mediaId?.isLocalMediaId() == true
    val style = if (isLocalMedia) PlayerBackgroundStyle.DEFAULT else stylePref

    // `Modifier.blur` is a no-op below API 31 — drawing an UNBLURRED cover there would be a different
    // style, not a degraded one, so the cover is dropped and the recipe substitutes a colour wash.
    //
    // Lean mode (registry 395): the blurred cover is a full-screen RenderEffect (34-46 dp), and the queue draws a
    // SECOND one under the expanded player. With the Performance mode on the cover is dropped, and the recipe's own
    // degradation (a colour wash + the bloom, already how a local track looks) takes its place.
    val coverUrl = thumbnailUrl
        ?.takeIf { it.isNotEmpty() && !isLocalMedia && !highPerfMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
        ?.listCoverUrl()

    val motion = !(highPerfMode || deviceThrottle || rawTierLow)
    val recipe = remember(style, coverUrl != null, motion) {
        auraGroundRecipe(style, hasCover = coverUrl != null, motion = motion)
    }
    val artwork = AuraBloomCache.get(mediaId)
    return remember(style, recipe, bloom, artwork, coverUrl) {
        AuraGround(style, recipe, bloom, artwork, coverUrl)
    }
}

/**
 * What each of the seven draws.
 *
 * `hasCover` false (a local track, no artwork yet, or API < 31) swaps a cover for a colour wash, so a
 * style is never silently the same as DEFAULT — it keeps its own shape, drawn from the artwork colours
 * the bloom cache already holds.
 */
internal fun auraGroundRecipe(
    style: PlayerBackgroundStyle,
    hasCover: Boolean,
    motion: Boolean,
): AuraGroundRecipe = when (style) {
    // The redesign's own ambient bloom — three soft lobes in the top band. Unchanged, and now named:
    // it is what "Predeterminado / Seguir el tema" gives you.
    PlayerBackgroundStyle.DEFAULT -> AuraGroundRecipe(bloom = 1f)

    // A coloured sky: one vertical gradient from the artwork's dominant hue at the top edge down to the
    // bare ground. No cover, no bloom, no motion — the cheapest of the seven (one cached brush).
    PlayerBackgroundStyle.GRADIENT -> AuraGroundRecipe(wash = 0.32f)

    // The classic "Desenfoque": the cover itself, blurred, plus a half-strength bloom so the colour
    // still reads at the 10 % flat ceiling. Without a cover it degrades to a wash + that same bloom.
    PlayerBackgroundStyle.BLUR ->
        if (hasCover) AuraGroundRecipe(cover = 1f, coverBlur = 34.dp, bloom = 0.45f)
        else AuraGroundRecipe(wash = 0.24f, bloom = 0.45f)

    // Two artwork lobes that drift across the sheet on a ~28 s cycle. The one style whose identity IS
    // the movement, so when motion is denied it draws the same two lobes standing still rather than
    // pretending: a still glow is honest, a still glow labelled "animado" while claiming to move is not.
    PlayerBackgroundStyle.GLOW_ANIMATED -> AuraGroundRecipe(lobes = 0.30f, drift = motion)

    // Apple Music–like full-bleed blur + wash. Wash strength aligned to BitChord's
    // FullArtworkBlurBackdrop top scrim (~0.34) so bright sleeves stay legible.
    // Adapted from kushagrasinghx/BitChord@06b658585891248bb7dafa117000b22540a96673 (GPL-3.0).
    PlayerBackgroundStyle.APPLE_MUSIC ->
        if (hasCover) AuraGroundRecipe(cover = 0.7f, coverBlur = 46.dp, wash = 0.34f, bloom = 1f)
        else AuraGroundRecipe(wash = 0.34f, bloom = 1f)

    // BitChord mesh colours on Aura's cover ground: saturation ×1.35 (`Color.tuned`), scale past the
    // edges, and a one-shot settle spin (not a forever orbit) when motion is allowed.
    // Adapted from kushagrasinghx/BitChord@06b658585891248bb7dafa117000b22540a96673 (GPL-3.0).
    PlayerBackgroundStyle.LIVE_MESH ->
        if (hasCover) AuraGroundRecipe(
            cover = 0.9f, coverBlur = 40.dp, coverSaturation = 1.35f, coverScale = 1.5f,
            spin = motion, bloom = 0.5f,
        )
        else AuraGroundRecipe(lobes = 0.26f, drift = motion, bloom = 0.5f)

    // Frosted, NOT backdrop-sampled. The glass engine has no renderer under this flag (its Apariencia
    // row is SHOWN but disabled, saying so — AppearanceSettings.kt:1315) and a live full-screen sample is
    // the one thing the thermal contract rules out outright — so this is the same still, blurred cover
    // under the render's own white film and top hairline. It is a real, distinct ground; it is not the
    // Liquid Glass shader.
    PlayerBackgroundStyle.LIQUID_GLASS ->
        if (hasCover) AuraGroundRecipe(cover = 0.55f, coverBlur = 52.dp, film = 0.45f)
        else AuraGroundRecipe(wash = 0.18f, film = 0.45f)
}

/**
 * The mini pill's version of a recipe.
 *
 * The pill is a different surface: 64 dp tall, always on screen, and its ink is full-alpha
 * [AuraPalette.OnGround] over its own 45 % scrim rather than the sheet's 48–55 % steps. Three rules
 * follow from that shape, and one from the names:
 *
 *  · **The bloom is dropped.** Three soft lobes inside a 64 dp pill is a flat wash, not an ambient
 *    bloom; it would only darken the pill for no visible gain.
 *  · **A cover is drawn at full strength or not at all.** The sheet's per-style cover alphas exist to
 *    stay under the sheet's 10 % flat ceiling ([AURA_COVER_ALPHA]); the pill passes `coverCeiling = 1f`
 *    and leans on its scrim instead, so a fractional alpha here would only mean "a fainter cover".
 *  · **Motion is dropped.** The pill is always on screen — on every tab, during every scroll,
 *    behind the expanded player. Its ground must never own a per-frame writer; `drift` and `spin`
 *    are the sheet's, not the pill's. (HALLAZGO-059.)
 *  · **Each name gets to mean what it says.** "Predeterminado / Seguir el tema" is the theme's own
 *    opaque ground ([AuraPalette.GroundRaised], which follows the AMOLED switch) — it brings NO artwork
 *    layer, which is exactly the flat `.mi` the render draws. "Desenfoque" is the blurred cover. Those
 *    two used to be the same pill 4 dp of blur apart, i.e. the second one did nothing; a style that
 *    brings no ground of its own no longer inherits a cover to make up the difference.
 *
 * Legibility of the ground this leaves under "Predeterminado", measured with `contrastRatio` and pinned
 * in `AuraAppearanceTest`: title 14.8:1 and artist 5.4:1 on the brand ground, 15.9:1 and 5.5:1 on
 * AMOLED. That is strictly better than the cover ground it replaces, which bottoms out at 2.7:1 / 1.8:1
 * under a white sleeve — the reason the cover is now something you ask for rather than the default.
 *
 * Cost: unchanged where a cover is drawn (the same one 128×128 decode per track), and one decode
 * CHEAPER under "Predeterminado", which no longer asks for a cover at all.
 */
internal fun auraPillRecipe(recipe: AuraGroundRecipe): AuraGroundRecipe = recipe.copy(
    bloom = 0f,
    cover = if (recipe.cover > 0f) 1f else 0f,
    // HALLAZGO-059 guardian: the pill is on screen on every tab, during every scroll, behind the
    // expanded player — drift/spin here would invalidate its draw every frame, forever. Motion is
    // the sheet's (it only lives while expanded); the pill draws the same layers still.
    drift = false,
    spin = false,
)

/**
 * Paints [ground]. Put it in a sheet's `background` slot, or behind a screen's content.
 *
 * @param intensity global dimmer, the same knob `auraScreenBackground` takes: the render dims the ground
 *   on the denser surfaces (the queue at .45), and a style must dim with it rather than shout over it.
 * @param base the opaque fill everything is drawn on. The pill stands on [AuraPalette.GroundRaised].
 * @param coverCeiling the flat artwork budget for THIS surface — [AURA_COVER_ALPHA] for the full-height
 *   surfaces, whose ink is the redesign's 48–55 % alpha steps. The pill passes 1f because its ink is
 *   full-alpha [AuraPalette.OnGround] over its own [scrim], which is the budget it has always had.
 * @param scrim black drawn OVER everything, the classic BLUR style's own device for keeping light text
 *   on a bright cover. 0 on the full-height surfaces, where the ceiling above does that job instead.
 */
@Composable
internal fun AuraGroundLayer(
    ground: AuraGround,
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    base: Color = AuraPalette.Ground,
    /**
     * Bottom tone of the two-tone cover ground (owner 2026-10-09). Defaults to [AuraPalette.GroundBottom]
     * when [base] is the screen ground, and to [base] itself otherwise (the pill's raised ground is flat).
     */
    baseBottom: Color = if (base == AuraPalette.Ground) AuraPalette.GroundBottom else base,
    recipe: AuraGroundRecipe = ground.recipe,
    coverCeiling: Float = AURA_COVER_ALPHA,
    scrim: Float = 0f,
    /** How much of the ambient movement this surface keeps, 0f..1f (1 = unchanged). See [AURA_PLAYER_GROUND_MOTION]. */
    motion: Float = 1f,
    /**
     * Row 1047: the flat fill read while drawing ([AuraPalette.PlayerGroundDrawn], the new design's player), in its own layer:
     * the song change's colour ease redraws only this rect on every frame, nothing recomposes. Null: [base], as before.
     */
    drawnBase: (() -> Color)? = null,
) {
    val i = intensity.coerceIn(0f, 1f)
    // One brush per (top, bottom) — not per frame, not per recomposition of the rhythm buckets.
    val baseBrush = remember(base, baseBottom) {
        if (base == baseBottom) null else auraGroundBrush(base, baseBottom)
    }
    // Row 1131: the new design's deep ground on the player and its queue (only they pass [drawnBase]; the mini pill does not).
    // Row 1148: painted from the cached layer of [AuraDeepGroundElement] (the tone still read while drawing); the plain fill under
    // it is skipped there, so a frame with something animating above costs one blit instead of four passes.
    val deepTone = remember(drawnBase) { drawnBase?.let { tone -> { if (AuraPalette.FlatGround) tone() else null } } }
    Box(
        modifier.fillMaxSize().then(if (drawnBase != null) Modifier.graphicsLayer() else Modifier).drawBehind {
            if (baseBrush != null) {
                drawRect(baseBrush)
            } else if (drawnBase == null || !AuraPalette.FlatGround) {
                drawRect(drawnBase?.invoke() ?: base)
            }
        }.then(if (baseBrush == null && deepTone != null) AuraDeepGroundElement(deepTone) else Modifier),
    ) {
        val cover = ground.coverUrl
        if (recipe.cover > 0f && cover != null) {
            AuraCoverGround(url = cover, recipe = recipe, alpha = coverCeiling * recipe.cover * i, motion = motion)
        }
        if (recipe.wash > 0f) {
            Box(Modifier.fillMaxSize().auraArtworkWash(ground.artwork, recipe.wash * i))
        }
        if (recipe.lobes > 0f) {
            AuraLobeGround(colors = ground.artwork, alpha = recipe.lobes * i, drift = recipe.drift, motion = motion)
        }
        if (recipe.bloom > 0f) {
            Box(Modifier.fillMaxSize().auraBloom(ground.bloom, recipe.bloom * i, motion))
        }
        if (recipe.film > 0f) {
            Box(Modifier.fillMaxSize().auraGlassFilm(AURA_COVER_ALPHA * recipe.film * i))
        }
        if (scrim > 0f) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = scrim)) })
        }
    }
}

/**
 * ONE 128×128 decode per track, blurred once, drawn at [alpha].
 *
 * The list rendition ([listCoverUrl]): the very file the mini player, the queue, the notification and the bloom's
 * own extraction already downloaded, so the blurred ground never costs a download of its own.
 */
@Composable
private fun AuraCoverGround(url: String, recipe: AuraGroundRecipe, alpha: Float, motion: Float) {
    val context = LocalContext.current
    val request = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .size(128, 128)
            .allowHardware(false)
            .crossfade(false)
            .build()
    }
    val filter = remember(recipe.coverSaturation) {
        if (recipe.coverSaturation == 1f) null
        else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(recipe.coverSaturation) })
    }
    if (recipe.spin) {
        // BitChord settle-then-rest (MeshGradient continuous=false): one ~8 s drift keyed on the
        // cover URL, then still. `rotationZ` transforms an already-rendered blurred layer.
        // Row 899: holds where it is while music is paused / motion reduced.
        val turn by rememberAuraSettlePhase(
            settleKey = url,
            running = rememberMusicLoopRuns(),
            periodMs = auraGroundMotionPeriodMs(8_000, motion),
        )
        AuraCoverGroundImage(request, filter, alpha, recipe) { turn * 360f }
    } else {
        AuraCoverGroundImage(request, filter, alpha, recipe) { 0f }
    }
}

@Composable
private fun AuraCoverGroundImage(
    request: ImageRequest,
    filter: ColorFilter?,
    alpha: Float,
    recipe: AuraGroundRecipe,
    angle: () -> Float,
) {
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        colorFilter = filter,
        alpha = alpha,
        modifier = Modifier
            .fillMaxSize()
            // Read in the LAYER block, so a turning mesh invalidates the layer's transform and nothing
            // else. `.blur` sits inside it: the blurred result is what gets scaled and rotated.
            .graphicsLayer {
                scaleX = recipe.coverScale
                scaleY = recipe.coverScale
                rotationZ = angle()
            }
            .blur(recipe.coverBlur),
    )
}

/**
 * The vertical artwork wash: the track's dominant hue at the top edge, gone by two thirds down.
 *
 * One `Brush` per (size, colours, alpha) inside `drawWithCache`, then one rect per frame. `.copy(alpha)`
 * on a bloom colour keeps the hue and replaces the bloom's own alpha — the colours in [AuraBloomColors]
 * are already normalised by the bloom's extractor ([AuraCoverMix]: one Oklab lightness band for every
 * hue, white as soft light, black as a dark lobe), so a black-and-white sleeve stays neutral and a
 * blown-out one cannot flare.
 */
private fun Modifier.auraArtworkWash(colors: AuraBloomColors, alpha: Float): Modifier = drawWithCache {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0f) return@drawWithCache onDrawBehind { }
    val brush = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to colors.topLeft.copy(alpha = a),
            0.42f to colors.topRight.copy(alpha = a * 0.55f),
            0.78f to colors.center.copy(alpha = a * 0.14f),
            1f to Color.Transparent,
        ),
    )
    onDrawBehind { drawRect(brush) }
}

/**
 * Two artwork lobes. [drift] moves them on a ~28 s cycle; otherwise they stand still.
 *
 * HALLAZGO-060: the lobes used to be shaded as two GIANT radial-gradient fills on every frame
 * (radius = max(w,h)×0.72 → a ~20 MP gradient evaluation per lobe on a QHD+ panel), the fill-rate
 * cost of the GLOW_ANIMATED style. Same remedy as the bloom (HALLAZGO-055): each lobe is
 * rasterized ONCE per artwork into a capped bitmap ([AuraLobeRaster], remembered here so it
 * survives recomposition) and every frame after that is two texture blits positioned by the
 * drift phase — read inside `onDrawBehind`, so drifting invalidates DRAW only and allocates
 * nothing per frame.
 */
@Composable
private fun AuraLobeGround(colors: AuraBloomColors, alpha: Float, drift: Boolean, motion: Float) {
    val raster = remember { AuraLobeRaster() }
    if (drift) {
        // Row 899: the drift stops where it is while the music is paused (or motion is reduced) and goes on from there.
        val phase by rememberAuraLoopPhase(running = rememberMusicLoopRuns(), periodMs = auraGroundMotionPeriodMs(28_000, motion))
        Box(Modifier.fillMaxSize().auraLobes(raster, colors, alpha) { phase })
    } else {
        Box(Modifier.fillMaxSize().auraLobes(raster, colors, alpha) { 0f })
    }
}

/**
 * HALLAZGO-060: per-composition raster cache for the two lobe bitmaps, keyed by artwork colours.
 * The drawWithCache block re-runs on every recomposition of the ground layer (rhythm bucket
 * crossings, several per second while music plays), so the bitmaps must live OUTSIDE it — the
 * same lesson the bloom raster learned. Draw phase only (single UI thread), no synchronization.
 */
private class AuraLobeRaster {
    private var keyColors: AuraBloomColors? = null
    private var first: ImageBitmap? = null
    private var second: ImageBitmap? = null

    fun imagesFor(colors: AuraBloomColors): Pair<ImageBitmap, ImageBitmap> {
        val f = first
        val s = second
        if (f != null && s != null && keyColors == colors) return f to s
        val newFirst = rasterizeAuraLobe(colors.topLeft)
        val newSecond = rasterizeAuraLobe(colors.topRight)
        keyColors = colors
        first = newFirst
        second = newSecond
        return newFirst to newSecond
    }
}

/**
 * HALLAZGO-060: diameter of one lobe raster, in px. The lobe is a single soft radial gradient —
 * as low-frequency as they come — so the same cap the bloom uses costs no visible fidelity and
 * keeps each bitmap around ~4 MB even when the blit upscales it to a QHD+ sheet.
 */
private const val AURA_LOBE_RASTER_DIM = 1080

/** Renders one full-strength lobe (radial gradient, colour → transparent) into a square bitmap. */
private fun rasterizeAuraLobe(color: Color): ImageBitmap {
    val dim = AURA_LOBE_RASTER_DIM
    val radius = dim / 2f
    val image = ImageBitmap(dim, dim)
    CanvasDrawScope().draw(
        Density(1f),
        LayoutDirection.Ltr,
        Canvas(image),
        Size(dim.toFloat(), dim.toFloat()),
    ) {
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = Offset(radius, radius),
                radius = radius,
            ),
            topLeft = Offset.Zero,
            size = Size(dim.toFloat(), dim.toFloat()),
        )
    }
    return image
}

private fun Modifier.auraLobes(
    raster: AuraLobeRaster,
    colors: AuraBloomColors,
    alpha: Float,
    phase: () -> Float,
): Modifier = drawWithCache {
    val a = alpha.coerceIn(0f, 1f)
    val w = size.width
    val h = size.height
    if (a <= 0f || w <= 0f || h <= 0f) return@drawWithCache onDrawBehind { }

    // Cache lookup (rasterizes only on an artwork change); alpha is applied at draw time below,
    // so an intensity change can never invalidate the bitmaps.
    val (first, second) = raster.imagesFor(colors)
    val radius = maxOf(w, h) * 0.72f
    val dstDim = (radius * 2f).toInt()
    val dst = IntSize(dstDim, dstDim)

    onDrawBehind {
        val p = phase()
        val twoPi = 2f * kotlin.math.PI.toFloat()
        // Two circles of the same period, a third of a turn apart, so they never coincide and never
        // fully leave the sheet. sin/cos of one float: the whole per-frame cost besides the two blits.
        val x1 = w * (0.28f + 0.22f * kotlin.math.sin(twoPi * p))
        val y1 = h * (0.24f + 0.16f * kotlin.math.cos(twoPi * p))
        val x2 = w * (0.76f - 0.20f * kotlin.math.sin(twoPi * (p + 0.33f)))
        val y2 = h * (0.34f + 0.18f * kotlin.math.cos(twoPi * (p + 0.33f)))
        translate(x1 - radius, y1 - radius) {
            drawImage(first, dstSize = dst, alpha = a)
        }
        translate(x2 - radius, y2 - radius) {
            drawImage(second, dstSize = dst, alpha = a * 0.85f)
        }
    }
}

/**
 * The frosted film of the glass style: the render's own white wash, brightest at the top edge, plus the
 * 1 dp hairline that reads as the lip of a pane. Shares the flat budget with the cover under it, so the
 * two together stay inside [AURA_COVER_ALPHA].
 */
private fun Modifier.auraGlassFilm(alpha: Float): Modifier = drawWithCache {
    val a = alpha.coerceIn(0f, 1f)
    if (a <= 0f) return@drawWithCache onDrawBehind { }
    val sheen = Brush.verticalGradient(
        colorStops = arrayOf(
            0f to Color.White.copy(alpha = a),
            0.5f to Color.White.copy(alpha = a * 0.45f),
            1f to Color.White.copy(alpha = a * 0.2f),
        ),
    )
    val hairline = 1.dp.toPx()
    onDrawBehind {
        drawRect(sheen)
        drawRect(color = AuraPalette.SurfaceLine, size = Size(size.width, hairline))
    }
}

// ── Engine status bar ─────────────────────────────────────────────────────────────────────────────

/**
 * `EQ ON · V.SEGURO ON · −1.0 dBFS` — the render's engine bar, reporting the REAL engine state.
 *
 * The ceiling is only shown as `−1.0 dBFS` while Safe Volume is on, because that is the only time the
 * limiter runs (`SuperpoweredBridge.cpp:482`, `AudioGain.kt:56`). With Safe Volume off there is no
 * limiter, so the bar says so instead of printing a number that is not true.
 *
 * Read-only: the EQ flag comes from the `echo_eq_prefs` file the EQ view model owns. Nothing here
 * writes to it, so opening the new player can never change a sound setting.
 */
@Composable
private fun AuraEngineStatusBar(modifier: Modifier = Modifier) {
    val eqEnabled = rememberEqEnabledReadOnly()
    val safeVolume by rememberPreference(SafeVolumeEnabledKey, true)

    Column(modifier.fillMaxWidth()) {
        AuraDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AuraSpacing.Gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            AuraEngineStat(label = "EQ", value = if (eqEnabled) "ON" else "OFF", on = eqEnabled)
            AuraEngineStat(label = "V.SEGURO", value = if (safeVolume) "ON" else "OFF", on = safeVolume)
            AuraTechnicalText(text = if (safeVolume) "−1.0 dBFS" else "SIN LÍMITE")
        }
    }
}

/**
 * What the header's quality badge reveals (owner 2026-12-02, «reproductor estilo Tidal»): the format read-out
 * (`FLAC · 24 BIT · 96 kHz`, moved from the row under the title) and the EQ / V.SEGURO status (moved from between
 * the times). Same texts, colours and read-only sources as before — only where they live changed.
 */
@Composable
private fun AuraQualityDetail(chips: List<AuraTechChip>) {
    val eqOn = rememberEqEnabledReadOnly()
    val safeVolumeOn by rememberPreference(SafeVolumeEnabledKey, true)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        if (chips.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                chips.forEach { chip ->
                    AuraTechnicalText(
                        text = chip.text,
                        color = if (chip.highlight) AuraPalette.Teal else AuraPalette.OnGroundFaint,
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AuraEngineStat(label = "EQ", value = if (eqOn) "ON" else "OFF", on = eqOn)
            AuraEngineStat(label = "V.SEGURO", value = if (safeVolumeOn) "ON" else "OFF", on = safeVolumeOn)
        }
    }
}

@Composable
private fun AuraEngineStat(label: String, value: String, on: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        AuraTechnicalText(text = label)
        AuraTechnicalText(
            text = value,
            color = if (on) AuraPalette.Teal else AuraPalette.OnGroundDisabled,
        )
    }
}

/**
 * Reactive, READ-ONLY view of the equalizer's own on/off flag, taken from the view model that OWNS it.
 *
 * This used to open `echo_eq_prefs` and its `"enabled"` key by hand — a second read path onto a file
 * whose schema belongs to [AxionEqViewModel]. Two paths onto one key drift: rename the key, add a
 * per-output override, change the default, and the engine bar keeps reporting the old answer while the
 * EQ screen reports the new one. There is now ONE reader — [AxionEqViewModel.enabled] — and this bar
 * consumes it like any other consumer.
 *
 * Still strictly read-only: nothing here calls a mutator, so opening the new player cannot change a
 * sound setting. Constructing the view model is side-effect-free for audio by design — its `init` only
 * reconciles the Auto-EQ chip and deliberately does NOT re-apply the EQ (AxionEqViewModel.kt:210).
 */
@Composable
private fun rememberEqEnabledReadOnly(): Boolean {
    val eqViewModel: AxionEqViewModel = hiltViewModel()
    val enabled by eqViewModel.enabled.collectAsState()
    return enabled
}

// ── Seek bar ──────────────────────────────────────────────────────────────────────────────────────

/**
 * The new player's tint for the SHARED timeline ([PlayerProgressSlider]).
 *
 * Only the colours are the render's; the shape is whichever of the four styles the user picked in
 * Ajustes. There is deliberately no Aura-specific seek bar: a fifth, preference-blind timeline is
 * exactly what made "Estilo de la barra de progreso" a dead control while the new UI was on.
 *
 * The DISABLED colours are deliberately different from the enabled ones. A Listen Together guest cannot
 * seek (`enabled = !isListenTogetherGuest`); painting the disabled timeline in full teal made it look
 * live and silently swallow every touch — a timeline that lies. The classic player greys its slider out,
 * so this one does too: the track drops to the disabled foreground step and the thumb goes with it.
 */
@Composable
internal fun auraSliderColors(): SliderColors = SliderDefaults.colors(
    activeTrackColor = AuraPalette.Teal,
    activeTickColor = AuraPalette.Teal,
    thumbColor = AuraPalette.Teal,
    inactiveTrackColor = AuraPalette.TrackEmpty,
    inactiveTickColor = AuraPalette.TrackEmpty,
    disabledActiveTrackColor = AuraPalette.OnGroundDisabled,
    disabledActiveTickColor = AuraPalette.OnGroundDisabled,
    disabledInactiveTrackColor = AuraPalette.TrackEmpty.copy(alpha = 0.06f),
    disabledInactiveTickColor = AuraPalette.TrackEmpty.copy(alpha = 0.06f),
    disabledThumbColor = AuraPalette.OnGroundDisabled,
)

/**
 * The new design's TIDAL bar (registry 1020), sampled on the owner's five screenshots: the played part and the thumb solid
 * white (255 on every background), the rest white at 15 % (rail 135 over 114, 98 over 70, 128 over 105, 89 over 61). A guest's
 * disabled timeline keeps the greys above.
 */
@Composable
internal fun auraTidalSliderColors(): SliderColors = SliderDefaults.colors(
    activeTrackColor = tidalInk(1f),
    activeTickColor = tidalInk(1f),
    thumbColor = tidalInk(1f),
    inactiveTrackColor = tidalInk(TIDAL_REST_ALPHA),
    inactiveTickColor = tidalInk(TIDAL_REST_ALPHA),
    disabledActiveTrackColor = AuraPalette.OnGroundDisabled,
    disabledActiveTickColor = AuraPalette.OnGroundDisabled,
    disabledInactiveTrackColor = AuraPalette.TrackEmpty.copy(alpha = 0.06f),
    disabledInactiveTickColor = AuraPalette.TrackEmpty.copy(alpha = 0.06f),
    disabledThumbColor = AuraPalette.OnGroundDisabled,
)

/** The rest of TIDAL's rail: white at 15 % ((135 − 114) / (255 − 114) and the like on all five screenshots). */
internal const val TIDAL_REST_ALPHA = 0.15f

// TIDAL's inks, measured on the owner's five screenshots as (peak − ground) / (255 − ground). EXPLICIT white on purpose: the
// app-wide muted steps (OnGroundMuted / Faint / Ghost) are tuned for contrast outside the player and move; the new design must
// not. The artist line, the times and the centre label use [TidalPlayerMetrics.MutedInk] (60 %), row 1019's muted text: their
// glyph peaks read 55–57 % here, the anti-aliased edge of the same ink.

/** Thin shuffle / repeat while off: 51 % (187 over 115, 164 over 70, 160 over 61 — the same on all five). */
internal const val TIDAL_SIDE_ALPHA = 0.51f

/** A skip that cannot skip (his second screenshot's «siguiente»): 25 % (118 over 70, 145 over 107). */
internal const val TIDAL_DISABLED_ALPHA = 0.25f

/** [AuraIconButton] dims a disabled glyph to 35 % of its tint; Tidal's dimmed skip is [TIDAL_DISABLED_ALPHA] in all. */
private const val AURA_ICON_DISABLED_DIM = 0.35f

/** The new design's ink: Tidal's white (as [TidalPlayerMetrics.MutedInk]; the flat ground keeps it readable, row 1022). */
internal fun tidalInk(alpha: Float): Color = Color.White.copy(alpha = alpha)

/** Tidal's solid skips: full ink, or [TIDAL_DISABLED_ALPHA] once [AuraIconButton]'s own disabled dimming is applied. */
internal fun tidalSkipInk(enabled: Boolean): Color =
    tidalInk(if (enabled) 1f else TIDAL_DISABLED_ALPHA / AURA_ICON_DISABLED_DIM)

// ── Title-row heart ───────────────────────────────────────────────────────────────────────────────

/** Row 1607: one choice of the 👎 — icon, name and what it does, the whole row a tap. */
@Composable
private fun DislikeChoiceRow(icon: ImageVector, title: String, description: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        androidx.compose.material3.Icon(imageVector = icon, contentDescription = null, tint = AuraPalette.OnGround, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = AuraPalette.OnGround)
            Text(text = description, style = MaterialTheme.typography.bodyMedium, color = AuraPalette.OnGround.copy(alpha = 0.7f))
        }
    }
}

/** Row 1604: the «No recomendar» confirmation's target — shown only while [songId] is still the playing song. */
private data class PlayerArtistDrop(val songId: String, val artistId: String, val artistName: String, val likedCount: Int)

/**
 * Where the title-row heart has to move to LOOK aligned (owner 2026-10-09: *"el me gusta del corazón lo
 * veo desalineado"*). Two measured causes, neither visible in the layout bounds:
 *  · **Vertical.** `AuraIcons.heartPath` spans y 6.76…20.5 of its 24-unit viewport (lobes' arc centres at
 *    y 11.06, radius 4.3; tip at 20.5): its visual centre is [HEART_VISUAL_CENTER_Y], 1.63 units BELOW the
 *    box centre. Centred on the title+artist block it sat ~1.8 dp low at 26 dp.
 *  · **Horizontal.** The 48 dp touch box centres the 26 dp glyph (11 dp inset) and the drawing itself
 *    stops at x 20.46 of 24 (stroke included): the heart's visible edge sat ~15 dp inside the content edge
 *    the cover and the timeline end on.
 *
 * Returns the (x, y) offset for the button: x pushes the glyph's visible edge onto the content edge (the
 * 48 dp touch target overhangs into the 21 dp gutter, still entirely on screen), y lifts the glyph by its
 * off-centre. Pure, for test.
 */
internal fun auraHeartOpticalOffset(glyph: Dp, touchTarget: Dp = AuraSpacing.MinTouchTarget): Pair<Dp, Dp> {
    val boxInset = ((touchTarget - glyph) / 2).coerceAtLeast(0.dp)
    val sideBearing = glyph * ((AURA_ICON_VIEWPORT - HEART_VISUAL_RIGHT) / AURA_ICON_VIEWPORT)
    val lift = glyph * ((HEART_VISUAL_CENTER_Y - AURA_ICON_VIEWPORT / 2f) / AURA_ICON_VIEWPORT)
    return Pair(boxInset + sideBearing, -lift)
}

// ── The new design's TIDAL geometry (owner 2026-12-09, registry 1020) ────────────────────────────────────────────────────────
// «Quiero que en el reproductor en pantalla completa todo sea igual hasta esos mínimos detalles.» Measured on his five TIDAL
// screenshots (1080 × 2520 px at 420 dpi = 411 × 960 dp, status bar included, same phone as his Aura). Vertical positions are
// FRACTIONS of the window height, horizontal ones of its width, so another phone scales the same picture.

/** Cover top: y 538 of 2520 (the cover is the window width minus Thumbnail's 24 dp margins: x 64–1017 of 1080 = 363 dp). */
internal const val TIDAL_COVER_TOP = 538f / 2520f

/** Cap top of the title: y 1739. */
internal const val TIDAL_TITLE_CAP_TOP = 1739f / 2520f

/** Centre of the progress track: y 1969 (rows 1964–1974). */
internal const val TIDAL_TRACK_CENTRE = 1969f / 2520f

/** Centre of the time labels' digits: y 2025–2046. */
internal const val TIDAL_TIMES_CENTRE = 2035.5f / 2520f

/** Centre of the transport row: y 2202. */
internal const val TIDAL_TRANSPORT_CENTRE = 2202f / 2520f

/** Side padding of the five equal transport slots: centres x 169 … 911 → slots of 185.5 px from x 76.25. */
internal const val TIDAL_TRANSPORT_SIDE = 76.25f / 1080f

/** Phone video card: x 80–1000 of 1080 on his reference (85.3 % of the width), centred where the cover sits. */
internal const val NEW_DESIGN_VIDEO_WIDTH = 0.853f

/** Open-foldable video card: x 249–1718 of 1968 (74.7 % of the width). */
internal const val NEW_DESIGN_WIDE_VIDEO_WIDTH = 0.747f

/** Gap above and below the open-foldable video card (≈ 40 px under the header, ≈ 72 px to the title glyphs at 2.625 px/dp). */
internal val NEW_DESIGN_WIDE_VIDEO_GAP = 15.dp

/** The cover's corner at the shipped default (ThumbnailCornerRadiusKey 3 → Thumbnail's `cornerRadius * 2`), scaled like it. */
internal val NEW_DESIGN_VIDEO_COVER_RADIUS = 6.dp

// Heights of OUR blocks, from AuraType's new-design styles (Google Sans Flex: ascent 0.966 em, descent 0.286, cap 0.716):
private val TIDAL_TITLE_CAP_INSET = 4.8.dp      // 19 sp title, 24 sp line: ascent − cap height
private val TIDAL_TITLE_TO_ARTIST = 7.dp        // title cap top y 1739 → artist glyph top y 1817 (78 px = 29.7 dp)
// Title line 24 + 7 gap + artist line 20 at font scale 1.0. Registry 1035: the ❤ and «+» now centre on the ARTIST line at zero
// layout height; their touch boxes (48 dp across) reach only into this gap above and `titleToSlider` below, so this height and the
// timeline's place are unchanged.
internal val TIDAL_TITLE_ROW_HEIGHT = 51.dp
private val TIDAL_SLIDER_BLEED = 2.dp           // the bar and the times reach 2 dp past / sit 2 dp inside the 24 dp column
private val TIDAL_SLIDER_HEIGHT = 48.dp         // Material's slider: its 48 dp touch height, the track centred
internal val TIDAL_TIMES_HEIGHT = 15.dp         // 11.5 sp labels, 15 sp line, at font scale 1.0
private val TIDAL_TIMES_DIGIT_CENTRE = 7.1.dp   // ascent − half the digit height
private val TIDAL_AFTER_TRANSPORT = 6.dp        // controlsContent's spacer after the transport
private val TIDAL_MIN_GAP = 4.dp
private val TIDAL_MIN_COVER_GAP = 16.dp
private val TIDAL_TIMES_MAX_SHIFT = 12.dp

/** Where the new design's blocks go (see [auraTidalPlayerLayout]). A data class: the CompositionLocal compares it by value. */
@Immutable
internal data class AuraTidalPlayerLayout(
    /** From the window's top to the cover slot (the cover minus its shadow room). */
    val slotTop: Dp,
    /** The cover plus its shadow room above and below. */
    val slotHeight: Dp,
    val coverToTitle: Dp,
    val titleToSlider: Dp,
    /** How far the time labels move from right under the slider's touch box to Tidal's place (negative = up). */
    val timesShift: Dp,
    /** The time labels' line (15 dp at font scale 1.0, more with a larger font). */
    val timesHeight: Dp,
    val timesToTransport: Dp,
    val transportSidePadding: Dp,
    /** Row 2090, the split pane only: the room under the controls for the queue or the lyrics card; 0 = none. */
    val spareHeight: Dp = 0.dp,
)

/** Handed to `controlsContent` by the portrait branch while the new design shows; null everywhere else. */
internal val LocalAuraTidalLayout = androidx.compose.runtime.compositionLocalOf<AuraTidalPlayerLayout?> { null }

/**
 * Pure, for test. Every block at its TIDAL fraction of [windowHeight]; if the window is too short for the stack under the cover
 * to end above the docked bar ([bodyHeight] is where it starts), the stack moves up and the cover gives way (it keeps its top).
 */
internal fun auraTidalPlayerLayout(
    windowWidth: Dp,
    windowHeight: Dp,
    bodyHeight: Dp,
    coverRoom: Dp,
    transportHeight: Dp,
    /** The title + artist block as the user's font scale draws it ([TIDAL_TITLE_ROW_HEIGHT] at 1.0; never less). */
    titleRowHeight: Dp = TIDAL_TITLE_ROW_HEIGHT,
    /** The time labels' line as the user's font scale draws it ([TIDAL_TIMES_HEIGHT] at 1.0; never less). */
    timesLineHeight: Dp = TIDAL_TIMES_HEIGHT,
): AuraTidalPlayerLayout {
    val titleRow = maxOf(TIDAL_TITLE_ROW_HEIGHT, titleRowHeight)
    val timesHeight = maxOf(TIDAL_TIMES_HEIGHT, timesLineHeight)
    val coverTop = windowHeight * TIDAL_COVER_TOP
    val titleTopIdeal = windowHeight * TIDAL_TITLE_CAP_TOP - TIDAL_TITLE_CAP_INSET
    val sliderTop = windowHeight * TIDAL_TRACK_CENTRE - TIDAL_SLIDER_HEIGHT / 2
    val timesTop = windowHeight * TIDAL_TIMES_CENTRE - TIDAL_TIMES_DIGIT_CENTRE
    val transportTop = windowHeight * TIDAL_TRANSPORT_CENTRE - transportHeight / 2
    val titleToSlider = maxOf(TIDAL_MIN_GAP, sliderTop - (titleTopIdeal + titleRow))
    val sliderBottom = titleTopIdeal + titleRow + titleToSlider + TIDAL_SLIDER_HEIGHT
    val timesShift = (timesTop - sliderBottom).coerceIn(-TIDAL_TIMES_MAX_SHIFT, TIDAL_TIMES_MAX_SHIFT)
    val timesToTransport = maxOf(
        TIDAL_MIN_GAP + timesShift.coerceAtLeast(0.dp),
        transportTop - (sliderBottom + timesHeight),
    )
    val stackBottom = sliderBottom + timesHeight + timesToTransport + transportHeight + TIDAL_AFTER_TRANSPORT
    val titleTop = titleTopIdeal - (stackBottom - bodyHeight).coerceAtLeast(0.dp)
    // The slot's shadow room below the cover must end above the title too, so the narrower gap is never under it.
    val coverGap = maxOf(TIDAL_MIN_COVER_GAP, coverRoom)
    val coverSize = minOf(windowWidth - TidalPlayerMetrics.SideMargin * 2, titleTop - coverGap - coverTop).coerceAtLeast(0.dp)
    val slotTop = (coverTop - coverRoom).coerceAtLeast(0.dp)
    val slotHeight = coverSize + coverRoom * 2
    return AuraTidalPlayerLayout(
        slotTop = slotTop,
        slotHeight = slotHeight,
        coverToTitle = (titleTop - (slotTop + slotHeight)).coerceAtLeast(0.dp),
        titleToSlider = titleToSlider,
        timesShift = timesShift,
        timesHeight = timesHeight,
        timesToTransport = timesToTransport,
        transportSidePadding = windowWidth * TIDAL_TRANSPORT_SIDE,
    )
}

/**
 * Row 2090 (owner 2026-12-22, tablet and foldable: «lo quiero todo sin espacio»): the split pane is as narrow as a phone at any height,
 * so its blocks follow each other from [headerBottom] down instead of standing at TIDAL's fractions of the height. The cover takes the
 * pane's width, or the height the controls leave. What is left over is never a hole: from [AURA_PANE_SPARE_MIN] on it goes to the next
 * songs (or, after the last one, to the lyrics card), the open lyrics take all of it, and a smaller rest is shared between the blocks.
 * Pure, for test.
 */
internal fun auraPanePlayerLayout(
    paneWidth: Dp,
    /** The room above the docked row of buttons. */
    bodyHeight: Dp,
    headerBottom: Dp,
    coverRoom: Dp,
    transportHeight: Dp,
    titleRowHeight: Dp,
    timesLineHeight: Dp,
    lyricsOpen: Boolean,
    /** Whether there is a next song, or a lyrics card, for the room left; without either the blocks share it. */
    canFillSpare: Boolean = true,
    /** A 16:9 card holds the cover's place: only its own height is taken. */
    video: Boolean = false,
): AuraTidalPlayerLayout {
    val timesHeight = maxOf(TIDAL_TIMES_HEIGHT, timesLineHeight)
    val coverTop = headerBottom + AURA_PANE_COVER_TOP_GAP
    val controls = titleRowHeight + TIDAL_MIN_GAP + TIDAL_SLIDER_HEIGHT + timesHeight + AURA_PANE_TIMES_GAP + transportHeight + TIDAL_AFTER_TRANSPORT
    val artHeight = if (video) paneWidth * NEW_DESIGN_VIDEO_WIDTH * 9f / 16f else paneWidth - TidalPlayerMetrics.SideMargin * 2
    val coverSize = minOf(artHeight, bodyHeight - coverTop - coverRoom - controls).coerceAtLeast(0.dp)
    val rest = (bodyHeight - coverTop - coverSize - coverRoom - controls).coerceAtLeast(0.dp)
    val spare = if (!lyricsOpen && canFillSpare && rest >= AURA_PANE_SPARE_MIN) rest else 0.dp
    // Over the cover, under it, over the timeline, over the transport and under it.
    val share = if (lyricsOpen || spare > 0.dp) 0.dp else rest / 5
    val slotTop = (if (lyricsOpen) headerBottom else coverTop + share - coverRoom).coerceAtLeast(0.dp)
    return AuraTidalPlayerLayout(
        slotTop = slotTop,
        slotHeight = if (lyricsOpen) (bodyHeight - controls - slotTop).coerceAtLeast(0.dp) else coverSize + coverRoom * 2,
        coverToTitle = share,
        titleToSlider = TIDAL_MIN_GAP + share,
        timesShift = -AURA_PANE_TIMES_LIFT,
        timesHeight = timesHeight,
        timesToTransport = AURA_PANE_TIMES_GAP + share,
        transportSidePadding = paneWidth * TIDAL_TRANSPORT_SIDE,
        spareHeight = spare,
    )
}

/** The split pane's title, artist and chips rows (AuraChip: 26 dp around its line) at the user's font scale. */
@Composable
private fun auraPaneTitleRowHeight(density: androidx.compose.ui.unit.Density): Dp = with(density) {
    maxOf(
        TIDAL_TITLE_ROW_HEIGHT,
        AuraType.NewDesignPlayerTitle.lineHeight.toDp() + TIDAL_TITLE_TO_ARTIST + AuraType.NewDesignPlayerArtist.lineHeight.toDp(),
    ) + maxOf(AuraSpacing.MinTouchTarget, AuraType.Chip.lineHeight.toDp() + 26.dp)
}

/** Everything written under the split pane's cover, for the pane's width ([auraWidePlayerPaneWidth]): 114 dp at font scale 1.0. */
@Composable
internal fun auraPaneTextHeight(density: androidx.compose.ui.unit.Density): Dp =
    auraPaneTitleRowHeight(density) + maxOf(TIDAL_TIMES_HEIGHT, with(density) { AuraType.NewDesignTimecode.lineHeight.toDp() })

/** The least room worth filling under the split pane's controls: a heading and most of two songs. */
internal val AURA_PANE_SPARE_MIN = 120.dp
private val AURA_PANE_COVER_TOP_GAP = 8.dp
private val AURA_PANE_TIMES_GAP = 8.dp
private val AURA_PANE_TIMES_LIFT = 8.dp         // under Material's 48 dp slider box, as TIDAL's on a phone

/** TIDAL's time labels: two-digit minutes («00:08», «05:06»), hours only when there are some. */
internal fun auraTidalTime(ms: Long): String {
    if (ms < 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(java.util.Locale.ROOT, "%02d:%02d", m, s)
}

/**
 * TIDAL's centre label under the timeline («96 KBPS AAC»), owner 2026-12-09: EVERYTHING Aura already says about the playing
 * stream, on one line in Tidal's style — the quality tier of the badge (`MAX` / `CD`), the codec under the badge's own name
 * ([auraQualityBadge]: `AAC`, `MP3`, `OPUS`, `FLAC`…), then the read-out's chips (`24 BIT`, `96 kHz`) and the bitrate «Información
 * de la canción» shows (`FormatEntity.bitrate / 1000`, «Kbps»). Upper case, joined like the read-out. Only what is known; null
 * when nothing is. Pure, for test.
 */
internal fun auraStreamQualityLabel(codec: String?, bits: Int?, rateText: String?, bitrateBps: Int?, badge: String?): String? {
    val parts = listOfNotNull(
        badge?.takeIf { it == "MAX" || it == "CD" },
        auraQualityBadge(codec, bits = null, rate = null, hiRes = false),
        bits?.let { "$it BIT" },
        rateText,
        bitrateBps?.takeIf { it > 0 }?.let { "${it / 1000} KBPS" },
    )
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.uppercase(java.util.Locale.ROOT) }
}

/**
 * One button of the transport row. [equalSlots] (the new design, registry 1020): five slots of equal width, so the centres
 * are evenly spaced as on Tidal however wide the play button is. false: the button straight into the row, exactly as before.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.AuraTransportSlot(
    equalSlots: Boolean,
    content: @Composable () -> Unit,
) {
    if (equalSlots) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
    } else {
        content()
    }
}

private const val AURA_ICON_VIEWPORT = 24f

/** Visual centre (y) of the heart drawing in its 24-unit viewport — 12 since the glyph itself was centred (row 363). */
internal const val HEART_VISUAL_CENTER_Y = 12f

/** Right edge of the stroked heart in its viewport: 19.51 + half the 1.9 stroke. */
internal const val HEART_VISUAL_RIGHT = 20.46f

// ── Technical data ────────────────────────────────────────────────────────────────────────────────

internal class AuraTechChip(val text: String, val highlight: Boolean)

internal class AuraTechInfo(
    val chips: List<AuraTechChip>,
    val isHiRes: Boolean,
    val badge: String? = null,
    /** The new design's centre label under the timeline ([auraStreamQualityLabel]). */
    val streamLabel: String? = null,
)

/**
 * Derives `FLAC · 24 BIT · 96 kHz` from what the engine actually reports.
 *
 * A chip is emitted ONLY when the value is known. Bit depth in particular is only known once the
 * decoder reports a PCM encoding — for a still-compressed track it is omitted rather than guessed, and
 * the `MAX` badge only lights when the depth or the rate really exceeds CD.
 */
internal fun auraTechnicalInfo(
    format: Format?,
    dbCodecs: String?,
    dbSampleRate: Int?,
    dbBitrate: Int? = null,
): AuraTechInfo {
    val codec = (format?.sampleMimeType?.substringAfter("audio/") ?: dbCodecs)
        ?.substringBefore('.')
        ?.uppercase()
        ?.takeIf { it.isNotBlank() }

    val bits = when (format?.pcmEncoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        C.ENCODING_PCM_32BIT -> 32
        C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    val rate = format?.sampleRate?.takeIf { it > 0 } ?: dbSampleRate?.takeIf { it > 0 }
    val hiResRate = rate != null && rate > 48_000
    val rateText = rate?.let {
        if (it % 1000 == 0) "${it / 1000} kHz"
        else String.format(java.util.Locale.ROOT, "%.1f kHz", it / 1000f)
    }

    val hiRes = (bits != null && bits >= 24) || hiResRate

    val chips = buildList {
        codec?.let { add(AuraTechChip(it, highlight = false)) }
        bits?.let { add(AuraTechChip("$it BIT", highlight = it >= 24)) }
        rateText?.let { add(AuraTechChip(it, highlight = hiResRate)) }
    }
    val badge = auraQualityBadge(codec, bits, rate, hiRes)
    return AuraTechInfo(chips, hiRes, badge, auraStreamQualityLabel(codec, bits, rateText, dbBitrate, badge))
}

/** Codecs that carry the source bit for bit; only these can be called "CD". */
private val AURA_LOSSLESS_CODECS = setOf("FLAC", "ALAC", "RAW", "WAV")

/**
 * Owner 2026-12-02 («reproductor estilo Tidal»): ONE quality badge for every track, not only above CD.
 * `MAX` = the old `◆ HI-RES` verdict (more than 16 bit or more than 48 kHz); `CD` = lossless at a KNOWN 16 bit and
 * 44.1–48 kHz; anything else says its codec (`OPUS`, `AAC`, `MP3`, or `FLAC` when the depth is not reported yet) rather
 * than claim a tier it cannot prove. Null only when nothing at all is known. Pure, for test.
 */
internal fun auraQualityBadge(codec: String?, bits: Int?, rate: Int?, hiRes: Boolean): String? = when {
    hiRes -> "MAX"
    codec in AURA_LOSSLESS_CODECS && bits == 16 && rate != null && rate in 44_100..48_000 -> "CD"
    codec == null -> null
    codec.startsWith("MP4A") -> "AAC"
    codec == "MPEG" -> "MP3"
    else -> codec
}

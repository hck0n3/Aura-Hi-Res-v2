

package iad1tya.echo.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import iad1tya.echo.music.extensions.SwipeGesture
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CropAlbumArtKey
import iad1tya.echo.music.constants.HidePlayerThumbnailKey
import iad1tya.echo.music.constants.PlayerBackgroundStyle
import iad1tya.echo.music.constants.PlayerBackgroundStyleKey
import iad1tya.echo.music.constants.PlayerHorizontalPadding
import iad1tya.echo.music.constants.RotatingThumbnailKey
import iad1tya.echo.music.constants.SwipeThumbnailKey
import iad1tya.echo.music.constants.ThumbnailCornerRadiusKey
import iad1tya.echo.music.constants.UseNewPlayerDesignKey
import iad1tya.echo.music.constants.ThumbnailCornerRadius
import iad1tya.echo.music.listentogether.RoomRole
// The motion grammar of the redesigned interface. Imported by the ONE host-gated animation below; the
// classic paths in this file never reach it.
import iad1tya.echo.music.ui.newui.AuraMotion
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.constants.CanvasThumbnailAnimationKey
import iad1tya.echo.music.canvas.TidalCanvasProvider
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.rememberIsWideLayout
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import iad1tya.echo.music.applecanvas.AppleMusicCanvasProvider
import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider
import java.util.Locale


@Immutable
data class ThumbnailDimensions(
    val itemWidth: Dp,
    val containerSize: Dp,
    val thumbnailSize: Dp,
    val cornerRadius: Dp
)


@Immutable
data class MediaItemsData(
    val items: List<MediaItem>,
    val currentIndex: Int
)


// `internal`, not private, only so ThumbnailDimensionsTest can pin the two clamps (the #50 width cap
// and the slot-height cap). Nothing outside this file calls it.
@Stable
internal fun calculateThumbnailDimensions(
    containerWidth: Dp,
    containerHeight: Dp = containerWidth,
    horizontalPadding: Dp = PlayerHorizontalPadding,
    cornerRadius: Dp = ThumbnailCornerRadius,
    isLandscape: Boolean = false,
    /**
     * Upper bound for the ARTWORK only (#50 — "todo lo pone gigante" on an unfolded foldable). Portrait sized
     * the cover as the FULL container width minus padding with no ceiling, so a ~700-930dp-wide window grew a
     * ~650-880dp square. [Dp.Unspecified] (the default) keeps the old uncapped behaviour, so ordinary phones
     * are byte-for-byte unchanged; the caller passes a real value only when [rememberIsWideLayout] is true.
     *
     * Only [thumbnailSize] is capped — [itemWidth] stays the full container width, so the horizontal pager's
     * page size and snapping are untouched and the smaller cover simply centers inside its page.
     */
    maxThumbnailSize: Dp = Dp.Unspecified
): ThumbnailDimensions {

    val rawSize = if (isLandscape) {
        minOf(containerWidth, containerHeight) - (horizontalPadding * 2)
    } else {
        containerWidth - (horizontalPadding * 2)
    }
    // `isSpecified`, NOT `!= Dp.Unspecified`: Dp.Unspecified is Dp(Float.NaN), and NaN equality is exactly the
    // kind of thing that silently flips behaviour depending on how the value class generates equals. Compose
    // ships isSpecified/isUnspecified for this reason — use them.
    val effectiveSize = if (maxThumbnailSize.isSpecified) {
        rawSize.coerceAtMost(maxThumbnailSize)
    } else {
        rawSize
    }
    return ThumbnailDimensions(
        itemWidth = containerWidth,
        containerSize = containerWidth,
        thumbnailSize = effectiveSize,
        cornerRadius = cornerRadius * 2
    )
}

/**
 * Largest the player artwork is allowed to get on a wide screen (#50). Roughly a comfortable phone-sized
 * cover; beyond this the square stops being "the album art" and becomes a wall. Deliberately a CAP and not a
 * scale factor — the complaint was that things get too BIG, so nothing here ever makes the cover larger.
 */
private val WIDE_MAX_THUMBNAIL_SIZE = 420.dp

/**
 * Row 522 (owner 2026-10-29, Galaxy Tab S12 Ultra: «cuando está en esta pantalla puedes hacer la portada más grande de lo que
 * se está reproduciendo»): from this window width (dp) the 420 dp ceiling above is lifted and the cover takes the whole height
 * of its slot (still never wider than the pane). A foldable's unfolded window is ~700–930 dp, so it keeps the #50 ceiling.
 */
internal const val TABLET_COVER_MIN_WINDOW_DP = 1000

/**
 * Breathing room left around the artwork of an [ThumbnailHost.OPAQUE_DARK] host when its slot is SHORTER
 * than it is wide, so the elevation below has somewhere to fall. Classic hosts never see it.
 */
private val OPAQUE_DARK_COVER_INSET = 8.dp

/**
 * Side margin of the new player's cover — TIDAL's now-playing proportions (owner directive 2026-09-13):
 * a near edge-to-edge square with a thin margin, instead of the classic 32 dp inset.
 */
private val TIDAL_COVER_SIDE_PADDING = 24.dp

/**
 * Row 521 → 532 (owner 2026-10-29/30). The cover must read as lifted in front of the ground, but a BLACK shadow cannot show on this
 * near-black ground (#060A12) and the stacked-rectangle version banded and looked ugly. The owner picked option **F** from a
 * side-by-side of six (2026-10-30): three smooth, GPU-drawn parts, no stacked layers, no blur or render effect:
 *  · a LIGHT RIM — a 1 dp stroke brighter at the top-left and fading to nearly nothing at the bottom-right, so the edge exists on a
 *    dark cover too;
 *  · a SHORT soft shadow just below the cover ([COVER_LIFT_ELEVATION]);
 *  · a soft GLOW in the cover's own colour ([COVER_GLOW_ELEVATION], tinted with the colour [AuraBloomCache] already extracted for
 *    the ambient wash — no extra decode). Until that colour exists, or on API < 28 where the platform ignores shadow colours, only
 *    the rim and the short shadow show.
 * Platform shadows are drawn once with the cover; nothing is sampled per frame (AGENTS rule 7).
 */
private val COVER_LIFT_ELEVATION = 4.dp
private val COVER_GLOW_ELEVATION = 12.dp
private const val COVER_GLOW_ALPHA = 0.50f

/**
 * Row 538 (owner 2026-10-30, on a regular phone: «se ve un recuadro abajo, la sombra se ve cuadrada, tiene que ser degradada para que
 * no se vea el corte»). On a phone the cover takes the WHOLE height of its slot, and a shadow is drawn OUTSIDE the cover: the slot
 * (the carousel and the animated-content container around it) clips whatever leaves it, so the glow ended in a straight line under
 * the cover. A tablet or an unfolded foldable has spare height, which is why it only showed on regular phones. The cover now leaves
 * this much room above and below it, and the glow's elevation ([COVER_GLOW_ELEVATION]) fits inside it, so the shadow fades out
 * before the clip instead of being cut by it.
 */
private val COVER_SHADOW_ROOM = 14.dp
// Row 560 (owner 2026-10-31: «la orilla de las portadas casi no se nota… que se vea un poco más por encima, que no se vea plana, unida
// con la interfaz»; the shadow itself stays as it is). Three changes, all drawn once with the cover (nothing is sampled per frame):
//  · the rim is 1.5 dp and brighter (top-left 0.55 instead of 0.30) and it ends in a thin DARK line at the bottom-right, so the edge
//    also separates a light cover from a light ground;
//  · a sheen over the artwork — light falling on the top third, a little shade on the bottom fifth — which is what makes a flat
//    picture read as an object with thickness;
//  · both follow the cover's own rounded shape, so the corners are not squared off.
private val COVER_RIM_WIDTH = 1.5.dp
private val COVER_RIM_BRUSH = androidx.compose.ui.graphics.Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.30f)),
)

private fun Modifier.coverLift(shape: androidx.compose.ui.graphics.Shape, glow: Color?): Modifier =
    this
        .then(
            if (glow != null) {
                Modifier.shadow(
                    COVER_GLOW_ELEVATION, shape, clip = false,
                    ambientColor = glow.copy(alpha = COVER_GLOW_ALPHA), spotColor = glow.copy(alpha = COVER_GLOW_ALPHA),
                )
            } else Modifier
        )
        .shadow(COVER_LIFT_ELEVATION, shape, clip = false)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val sheen = androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.14f),
                0.33f to Color.Transparent,
                0.80f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.16f),
            )
            onDrawWithContent {
                drawContent()
                drawOutline(outline, sheen)
            }
        }
        .border(COVER_RIM_WIDTH, COVER_RIM_BRUSH, shape)

/**
 * Scale the artwork of an [ThumbnailHost.OPAQUE_DARK] host starts from when the track changes, before it
 * settles back to 1 through [iad1tya.echo.music.ui.newui.AuraMotion.standard]. 3.5 % — a settle, not a pop.
 */
private const val OPAQUE_DARK_COVER_SETTLE_FROM = 0.965f


@Stable
private fun getMediaItems(
    player: Player,
    swipeThumbnail: Boolean
): MediaItemsData {
    val timeline = player.currentTimeline
    val currentIndex = player.currentMediaItemIndex
    val shuffleModeEnabled = player.shuffleModeEnabled
    
    val currentMediaItem = try {
        player.currentMediaItem
    } catch (e: Exception) { null }
    
    val previousMediaItem = if (swipeThumbnail && !timeline.isEmpty) {
        val previousIndex = timeline.getPreviousWindowIndex(
            currentIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled
        )
        if (previousIndex != C.INDEX_UNSET) {
            try { player.getMediaItemAt(previousIndex) } catch (e: Exception) { null }
        } else null
    } else null

    val nextMediaItem = if (swipeThumbnail && !timeline.isEmpty) {
        val nextIndex = timeline.getNextWindowIndex(
            currentIndex,
            Player.REPEAT_MODE_OFF,
            shuffleModeEnabled
        )
        if (nextIndex != C.INDEX_UNSET) {
            try { player.getMediaItemAt(nextIndex) } catch (e: Exception) { null }
        } else null
    } else null

    val items = listOfNotNull(previousMediaItem, currentMediaItem, nextMediaItem)
    val currentMediaIndex = items.indexOf(currentMediaItem)

    return MediaItemsData(items, currentMediaIndex)
}


// The queue window is a fixed [prev, current, next] slice, so two adjacent slots can hold the SAME song
// (e.g. a song queued twice in a row). Keying LazyHorizontalGrid items by mediaId alone then yields a
// duplicate key and Compose crashes ("Key ... was already used"). Folding the (stable) window index into
// the key guarantees uniqueness while staying stable across recompositions.
@Stable
private fun thumbnailItemKey(index: Int, item: MediaItem): String =
    "${index}_${item.mediaId.ifEmpty { "unknown_${item.hashCode()}" }}"


@Stable
@Composable
private fun getTextColor(playerBackground: PlayerBackgroundStyle): Color {
    return when (playerBackground) {
        PlayerBackgroundStyle.DEFAULT -> MaterialTheme.colorScheme.onBackground
        PlayerBackgroundStyle.BLUR, PlayerBackgroundStyle.GRADIENT, PlayerBackgroundStyle.GLOW_ANIMATED, PlayerBackgroundStyle.APPLE_MUSIC, PlayerBackgroundStyle.LIVE_MESH, PlayerBackgroundStyle.LIQUID_GLASS -> Color.White
    }
}


object CanvasArtworkPlaybackCache {
    private const val defaultMaxSize = 256
    private val map = LinkedHashMap<String, CanvasArtwork>(defaultMaxSize, 0.75f, true)
    @Volatile private var maxSize = defaultMaxSize

    @Synchronized
    fun get(mediaId: String): CanvasArtwork? {
        if (maxSize <= 0) return null
        return map[mediaId]
    }

    @Synchronized
    fun put(mediaId: String, artwork: CanvasArtwork) {
        val limit = maxSize
        if (limit <= 0) return
        if (mediaId.isBlank()) return
        map[mediaId] = artwork
        while (map.size > limit) {
            val it = map.entries.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun setMaxSize(value: Int) {
        maxSize = value.coerceAtLeast(0)
        if (maxSize == 0) {
            map.clear()
            return
        }
        while (map.size > maxSize) {
            val it = map.entries.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            } else {
                break
            }
        }
    }
}

/**
 * What the HOST layout paints behind [Thumbnail]. **The host decides, not this composable.**
 *
 * The cover/canvas block used to be hidden by a rule written here — `playerBackground == APPLE_MUSIC &&
 * !isLandscape` — as if that were a property of the SETTING. It is not: it is a property of the CLASSIC
 * portrait layout, which under Apple Music style draws the cover full-screen as its own background
 * (Player.kt:1255-1332), so a square cover card in front of it would be a cover on a cover. Any other
 * host that does not do that inherited a blank hole.
 *
 *  · [CLASSIC] — the thirteen classic shapes. Byte-for-byte the historical behaviour: the cover hides
 *    itself in portrait under APPLE_MUSIC, and the text colour follows [getTextColor].
 *  · [OPAQUE_DARK] — a host that paints its own opaque dark ground and NEVER draws the artwork
 *    full-screen behind the player (the "Interfaz nueva" portrait player, whose ground is the ambient
 *    bloom over [iad1tya.echo.music.ui.newui.AuraPalette.Ground]). The artwork and the canvas are
 *    therefore always drawn here, at every one of the seven [PlayerBackgroundStyle] values, and the
 *    text is light-on-dark — [PlayerBackgroundStyle.DEFAULT] resolves to `onBackground`, which on a
 *    light theme would be near-black ink on a near-black ground.
 */
enum class ThumbnailHost { CLASSIC, OPAQUE_DARK }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Thumbnail(
    sliderPositionProvider: () -> Long?,
    modifier: Modifier = Modifier,
    isPlayerExpanded: () -> Boolean = { true },
    isLandscape: Boolean = false,
    isListenTogetherGuest: Boolean = false,
    /** See [ThumbnailHost]. The default keeps every classic call site unchanged. */
    host: ThumbnailHost = ThumbnailHost.CLASSIC,
    /** The error card's next step (an app route). Null: the card offers «Reintentar» only. */
    onPlaybackErrorNavigate: ((String) -> Unit)? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    // #50 — cap the cover on big screens ONLY. Width-based (never [rememberIsTvOrCar]): this is a pure layout
    // question, and using the D-pad gate here would light the TV focus ring on a wide phone (registry #12/#26).
    val isWideLayout = rememberIsWideLayout()
    // Row 522: a TABLET window (Galaxy Tab S12 Ultra ~1 600 dp wide) is not an unfolded foldable: the 420 dp ceiling below was
    // made for the fold (#50) and left a small cover in a huge pane. See [TABLET_COVER_MIN_WINDOW_DP].
    val isTabletWindow = iad1tya.echo.music.ui.newui.auraWindowInfo().configWidthDp >= TABLET_COVER_MIN_WINDOW_DP

    
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val error by playerConnection.error.collectAsState()
    val queueTitle by playerConnection.queueTitle.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()

    
    
    val swipeThumbnailPref by rememberPreference(SwipeThumbnailKey, true)
    val swipeThumbnail = swipeThumbnailPref && !isListenTogetherGuest
    val hidePlayerThumbnail by rememberPreference(HidePlayerThumbnailKey, false)
    val cropAlbumArt by rememberPreference(CropAlbumArtKey, false)
    val playerBackground by rememberEnumPreference(
        key = PlayerBackgroundStyleKey,
        defaultValue = PlayerBackgroundStyle.GRADIENT
    )
    val thumbnailCornerRadius by rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 3f)
    // "Inspirado en Apple Music" (UseNewPlayerDesignKey == false). In the classic player this flips the
    // whole layout; in the new UI (OPAQUE_DARK host) it must ONLY restyle the cover — never buttons —
    // per owner rule. See [appleMusicCoverStyle] below.
    val useNewPlayerDesign by rememberPreference(UseNewPlayerDesignKey, defaultValue = true)
    val appleMusicCoverStyle = host == ThumbnailHost.OPAQUE_DARK && !useNewPlayerDesign

    // The host owns BOTH of these; see [ThumbnailHost].
    val classicTextColor = getTextColor(playerBackground)
    val textBackgroundColor = when (host) {
        ThumbnailHost.CLASSIC -> classicTextColor
        ThumbnailHost.OPAQUE_DARK -> Color.White
    }
    // "Does the host already paint the artwork full-screen behind me?" — only the CLASSIC portrait
    // layout ever does, and only under Apple Music style.
    val coverDrawnByHost = host == ThumbnailHost.CLASSIC &&
        playerBackground == PlayerBackgroundStyle.APPLE_MUSIC &&
        !isLandscape

    
    val thumbnailLazyGridState = rememberLazyGridState()
    
    
    val mediaItemsData by remember(
        playerConnection.player.currentMediaItemIndex,
        playerConnection.player.shuffleModeEnabled,
        swipeThumbnail,
        mediaMetadata
    ) {
        derivedStateOf {
            getMediaItems(playerConnection.player, swipeThumbnail)
        }
    }
    
    val mediaItems = mediaItemsData.items
    val currentMediaIndex = mediaItemsData.currentIndex

    
    val thumbnailSnapLayoutInfoProvider = remember(thumbnailLazyGridState) {
        ThumbnailSnapLayoutInfoProvider(
            lazyGridState = thumbnailLazyGridState,
            positionInLayout = { layoutSize, itemSize ->
                (layoutSize / 2f - itemSize / 2f)
            },
            velocityThreshold = 500f
        )
    }

    
    val currentItem by remember { derivedStateOf { thumbnailLazyGridState.firstVisibleItemIndex } }
    val itemScrollOffset by remember { derivedStateOf { thumbnailLazyGridState.firstVisibleItemScrollOffset } }
    // Swipe/snap already slid the cover in; skip OPAQUE_DARK settle so it doesn't snap-shrink vs distance scale.
    // Also skip animateScrollToItem after a swipe — re-animating the grid onto the same index caused the
    // post-swipe cover flicker the owner reported.
    var suppressCoverSettle by remember { mutableStateOf(false) }
    // Owner 2026-12-01: «cuando estoy en aleatorio y cambio las canciones, a veces va para adelante y se anima como si fuera
    // atrás». The direction compared list indexes; with shuffle «next» is often a lower index. It now follows the play order
    // (shuffle-aware, wrapping like repeat-all), and the index only when the jump is neither. Decided IN the composition that
    // changes the song (plain holders, not state), so the AnimatedContent below starts with the right side — a LaunchedEffect
    // ran one frame late and the first slide still used the previous direction.
    val directionLast = remember { intArrayOf(playerConnection.player.currentMediaItemIndex, 1) } // [last index, direction]
    val directionLastId = remember { arrayOf(mediaMetadata?.id) }
    val transitionDirection = run {
        val newId = mediaMetadata?.id
        if (newId != directionLastId[0]) {
            val p = playerConnection.player
            val tl = p.currentTimeline
            val newIndex = p.currentMediaItemIndex
            val lastIndex = directionLast[0]
            directionLast[1] = when {
                tl.isEmpty || lastIndex !in 0 until tl.windowCount -> if (newIndex >= lastIndex) 1 else -1
                tl.getNextWindowIndex(lastIndex, Player.REPEAT_MODE_ALL, p.shuffleModeEnabled) == newIndex -> 1
                tl.getPreviousWindowIndex(lastIndex, Player.REPEAT_MODE_ALL, p.shuffleModeEnabled) == newIndex -> -1
                p.shuffleModeEnabled -> 1
                else -> if (newIndex >= lastIndex) 1 else -1
            }
            directionLast[0] = newIndex
            directionLastId[0] = newId
        }
        directionLast[1]
    }

    
    LaunchedEffect(itemScrollOffset) {
        if (!thumbnailLazyGridState.isScrollInProgress || !swipeThumbnail || itemScrollOffset != 0 || currentMediaIndex < 0) return@LaunchedEffect

        if (currentItem > currentMediaIndex && canSkipNext) {
            suppressCoverSettle = true
            playerConnection.seekToNextOrStartRadio()
        } else if (currentItem < currentMediaIndex && canSkipPrevious) {
            suppressCoverSettle = true
            iad1tya.echo.music.devicesync.RemotePlayback.previousOrLocal { playerConnection.player.seekToPreviousMediaItem() }
        }
    }

    
    LaunchedEffect(mediaMetadata, canSkipPrevious, canSkipNext) {
        val index = maxOf(0, currentMediaIndex)
        if (index >= 0 && index < mediaItems.size) {
            try {
                if (suppressCoverSettle) {
                    thumbnailLazyGridState.scrollToItem(index)
                    suppressCoverSettle = false
                } else {
                    thumbnailLazyGridState.animateScrollToItem(index)
                }
            } catch (e: Exception) {
                thumbnailLazyGridState.scrollToItem(index)
                suppressCoverSettle = false
            }
        }
    }

    LaunchedEffect(playerConnection.player.currentMediaItemIndex) {
        val index = mediaItemsData.currentIndex
        if (index >= 0 && index != currentItem) {
            thumbnailLazyGridState.scrollToItem(index)
        }
    }

    
    // Cache audit H4 (HALLAZGO-037): this used to enqueue EVERY cover in the queue at 1200 px on
    // each queue change — a burst of N full-size downloads when only the next few will be seen.
    // Prewarm a small window ahead of the current song; distant covers load on scroll (the disk
    // cache serves repeats). Keyed on currentMediaIndex too so the window slides with the song.
    LaunchedEffect(mediaItems, currentMediaIndex) {
        for (i in prewarmIndices(mediaItems.size, currentMediaIndex, PREWARM_AHEAD)) {
            val artworkUri = mediaItems[i].mediaMetadata.artworkUri?.toString()?.resize(1200, 1200) ?: continue
            val request = ImageRequest.Builder(context)
                .data(artworkUri)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
            SingletonImageLoader.get(context).enqueue(request)
        }
    }

    
    var showSeekEffect by remember { mutableStateOf(false) }
    var seekDirection by remember { mutableStateOf("") }

    val videoModeOn by playerConnection.videoMode.collectAsState()
    val videoUrl by playerConnection.videoUrl.collectAsState()
    // Casting a video: the picture is on the TV and this device resolves no stream, so "no URL yet" is
    // the normal state here, not a load in progress.
    val castingVideo by (
        playerConnection.service.castConnectionHandler?.isCasting
            ?: kotlinx.coroutines.flow.MutableStateFlow(false)
        ).collectAsState()

    // NOTE: the Android back gesture must NOT exit video (the user wants it to just minimize the player,
    // keeping video mode on) — so there is intentionally no BackHandler here.

    Box(
        // fillMaxSize is REQUIRED: the only steady-state child below is a matchParentSize Box (the cover +
        // carousel), which by definition does NOT contribute to this Box's own measured size. Without an
        // explicit size, in normal audio playback (video spinner / seek overlay absent) this Box has no
        // size-contributing child and, with minHeight=0 from the parent, collapses to 0×0 — so the
        // LazyHorizontalGrid gets 0 height and the cover/carousel vanish on most devices. All call sites
        // pass a parent with a bounded max height (Box(weight(1f)) portrait / landscape), so fillMaxSize is
        // safe (no unbounded-height risk). Matches upstream, which sizes the cover child directly.
        modifier = modifier.fillMaxSize()
    ) {
        // The video itself is rendered by the player's IMMERSIVE (portrait) / FULLSCREEN (landscape) branch,
        // NEVER here — so this Thumbnail never attaches a second TextureView to the single player (which would
        // fight the immersive surface during the video↔song crossfade). While the stream is still resolving
        // (no URL yet), show a spinner over the still-visible cover; once it's ready the immersive branch
        // takes over (and this Thumbnail isn't composed there at all).
        if (videoModeOn && videoUrl.isNullOrEmpty() && !castingVideo) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(2f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            AnimatedVisibility(
                visible = error != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .padding(32.dp)
                    .align(Alignment.Center),
            ) {
                error?.let { playbackError ->
                    PlaybackError(
                        error = playbackError,
                        retry = playerConnection.player::prepare,
                        onNavigate = onPlaybackErrorNavigate,
                    )
                }
            }

        
        // When the HOST paints the cover full-screen as the background (classic portrait + Apple Music
        // style) the square cover card is hidden — the user wants a single full-screen animation, NOT a
        // full-screen one plus a square cover in front. Every other host draws the artwork here, always;
        // see [ThumbnailHost] for why this is the host's call and not this composable's.
        AnimatedVisibility(
            // The cover/canvas stays visible here (the spinner overlays it while resolving). The actual video
            // is shown by the immersive/fullscreen branch, which crossfades in over this cover.
            visible = error == null && !coverDrawnByHost,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .fillMaxSize()
                // OPAQUE_DARK hosts lay this block out BELOW their own inset-padded header, so a second
                // status-bar pad would push the artwork down and shrink it for nothing.
                .then(
                    if (!isLandscape && host == ThumbnailHost.CLASSIC) Modifier.statusBarsPadding()
                    else Modifier
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (isLandscape) Arrangement.Center else Arrangement.Top
            ) {
                
                // CLASSIC-only. This header is two lines of `titleMedium` plus 16 dp of padding — ~60 dp
                // taken off the top of the artwork slot. The classic portrait player has that height to
                // spare; an OPAQUE_DARK host does not (its slot is a `weight(1f)` box between a title
                // block, a transport row, a quick-access row, an engine bar and the queue bar), so the
                // square below was being clamped into a rectangle by it. The two facts it states —
                // "reproduciendo desde …" and the Listen Together banner — are drawn by that host's own
                // header instead (AuraPlayer.kt), so nothing is lost; only the classic layout keeps them
                // here, byte-for-byte.
                if (!isLandscape && host == ThumbnailHost.CLASSIC) {
                    ThumbnailHeader(
                        queueTitle = queueTitle,
                        albumTitle = mediaMetadata?.album?.title,
                        textColor = textBackgroundColor
                    )
                }
                
                
                BoxWithConstraints(
                    contentAlignment = Alignment.Center,
                    modifier = if (isLandscape) {
                        Modifier.weight(1f, false)
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    
                    val dimensions = remember(
                        maxWidth, maxHeight, isLandscape, thumbnailCornerRadius, isWideLayout, isTabletWindow, host,
                        appleMusicCoverStyle,
                    ) {
                        calculateThumbnailDimensions(
                            containerWidth = maxWidth,
                            containerHeight = maxHeight,
                            // TIDAL-SIZED COVER (owner directive 2026-09-13): the new player's cover
                            // runs almost edge to edge like TIDAL's now-playing screen. Classic keeps 32 dp.
                            // Every new-player cover style gets TIDAL's margin — the owner's Galaxy runs the
                            // Apple Music cover style, which still fell back to the classic 32 dp (320 dp cover).
                            horizontalPadding = if (host == ThumbnailHost.OPAQUE_DARK) {
                                TIDAL_COVER_SIDE_PADDING
                            } else {
                                PlayerHorizontalPadding
                            },
                            cornerRadius = thumbnailCornerRadius.dp,
                            isLandscape = isLandscape,
                            // The slot's OWN HEIGHT is a cap for every host.
                            //
                            // The PORTRAIT branch of calculateThumbnailDimensions sizes the square off the
                            // WIDTH alone and ignores the height it was given (landscape already does
                            // `minOf(width, height)`). Where the slot is shorter than it is wide,
                            // `Modifier.size(thumbnailSize)` is coerced by the incoming max-height
                            // constraint, so the "square" is measured as a wide RECTANGLE: the artwork
                            // (`ContentScale.Fit` by default) is fitted by height and the leftover
                            // left/right bars are painted with the backdrop plate, with the user's corner
                            // radius rounding the rectangle instead of the cover.
                            //
                            // That is every OPAQUE_DARK host (the new player spends its height on a title
                            // block, a transport, a quick row, an engine bar and the queue bar) — but it is
                            // NOT a new-player-only problem, which is why this is no longer a host
                            // privilege: the CLASSIC portrait slot is short in split-screen / multi-window
                            // portrait, on foldable cover screens, and on any phone once Ajustes ▸ Tamaño
                            // de pantalla / fuente shrinks the dp height (the controls column is fixed dp,
                            // so the slot loses height faster than the cover loses width) — and classic
                            // spends ~60 dp of the slot on ThumbnailHeader, so it clamps SOONER than the
                            // new player would at equal size.
                            //
                            // `calculateThumbnailDimensions` only ever coerces DOWN, so wherever the slot
                            // is tall enough — the normal tall-phone case — the value is byte-for-byte
                            // what it was and the classic player is untouched. `maxHeight` is Dp.Infinity
                            // if a caller is ever unbounded, and `coerceAtMost(Dp.Infinity)` is a no-op.
                            maxThumbnailSize = run {
                                // TIDAL-SIZED COVER (owner 2026-09-13, measured on the Galaxy: 320 dp vs
                                // TIDAL's ~352 dp): the new player's cover uses the slot's full height —
                                // the 8 dp elevation inset was what kept it height-capped below TIDAL's size.
                                // Row 538: the new player's cover leaves room for its shadow (see [COVER_SHADOW_ROOM]).
                                val slotCap = if (host == ThumbnailHost.OPAQUE_DARK) {
                                    (maxHeight - COVER_SHADOW_ROOM * 2).coerceAtLeast(0.dp)
                                } else {
                                    maxHeight
                                }
                                // #50 unchanged: on a wide screen the 420 dp ceiling still applies — it is
                                // now simply the SMALLER of the two caps, because a 420 dp square in a
                                // 300 dp-tall slot letterboxes exactly the same way.
                                if (isWideLayout && !isTabletWindow) minOf(WIDE_MAX_THUMBNAIL_SIZE, slotCap) else slotCap
                            }
                        )
                    }

                    
                    val onSeekCallback = remember {
                        { direction: String, showEffect: Boolean ->
                            seekDirection = direction
                            showSeekEffect = showEffect
                        }
                    }
                    
                    
                    AnimatedContent(
                        targetState = Pair(playerConnection.player.currentMediaItem, transitionDirection),
                        transitionSpec = {
                            val forward = targetState.second >= 0
                            val inOffset = if (forward) { w: Int -> (w * 0.85f).toInt() } else { w: Int -> (-w * 0.85f).toInt() }
                            val outOffset = if (forward) { w: Int -> (-w * 0.85f).toInt() } else { w: Int -> (w * 0.85f).toInt() }
                            (slideInHorizontally(animationSpec = androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialOffsetX = inOffset) + fadeIn(androidx.compose.animation.core.tween(280)))
                                .togetherWith(
                                    slideOutHorizontally(animationSpec = androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing), targetOffsetX = outOffset) + fadeOut(androidx.compose.animation.core.tween(220))
                                )
                        },
                        modifier = (if (isLandscape) {
                            Modifier.size(dimensions.thumbnailSize + (PlayerHorizontalPadding * 2))
                        } else {
                            Modifier.fillMaxSize()
                        }).SwipeGesture(
                            enabled = isPlayerExpanded() && swipeThumbnail,
                            onSwipeLeft = { if (!isListenTogetherGuest && canSkipNext) playerConnection.seekToNextOrStartRadio() },
                            onSwipeRight = { if (!isListenTogetherGuest && canSkipPrevious) iad1tya.echo.music.devicesync.RemotePlayback.previousOrLocal { playerConnection.player.seekToPreviousMediaItem() } },
                        ),
                        contentAlignment = Alignment.Center,
                        label = "ThumbnailDirectionalSlide",
                    ) { (item, _) ->
                        if (item != null) {
                            ThumbnailItem(
                                item = item,
                                itemKey = item.mediaId,
                                dimensions = dimensions,
                                hidePlayerThumbnail = hidePlayerThumbnail,
                                cropAlbumArt = cropAlbumArt || appleMusicCoverStyle,
                                textBackgroundColor = textBackgroundColor,
                                layoutDirection = layoutDirection,
                                onSeek = onSeekCallback,
                                playerConnection = playerConnection,
                                context = context,
                                lazyGridState = thumbnailLazyGridState,
                                isLandscape = isLandscape,
                                isListenTogetherGuest = isListenTogetherGuest,
                                currentMediaId = mediaMetadata?.id,
                                currentMediaThumbnail = mediaMetadata?.thumbnailUrl,
                                currentIsVideoSong = mediaMetadata?.isVideoSong == true,
                                playerBackground = playerBackground,
                                host = host,
                                appleMusicCoverStyle = appleMusicCoverStyle,
                                suppressCoverSettle = suppressCoverSettle,
                                onCoverSettleSuppressed = { suppressCoverSettle = false },
                            )
                        }
                    }
                }
            }
        }

        
        }

        LaunchedEffect(showSeekEffect) {
            if (showSeekEffect) {
                delay(1000)
                showSeekEffect = false
            }
        }

        AnimatedVisibility(
            visible = showSeekEffect,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            SeekEffectOverlay(seekDirection = seekDirection)
        }
    }
}


@Composable
private fun ThumbnailHeader(
    queueTitle: String?,
    albumTitle: String?,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRoleState = listenTogetherManager?.role?.collectAsState(initial = RoomRole.NONE)
    val isListenTogetherGuest = listenTogetherRoleState?.value == RoomRole.GUEST
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 48.dp)
        ) {
            
            if (listenTogetherRoleState?.value != RoomRole.NONE) {
                Text(
                    text = if (listenTogetherRoleState?.value == RoomRole.HOST) "Hosting Listen Together" else "Listening Together",
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor
                )
            } else {
                Text(
                    text = stringResource(R.string.now_playing),
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor
                )
            }
            val playingFrom = albumTitle ?: queueTitle 
            androidx.compose.animation.AnimatedContent(
                targetState = playingFrom,
                transitionSpec = { androidx.compose.animation.fadeIn() togetherWith androidx.compose.animation.fadeOut() },
                label = "NowPlayingAnimation"
            ) { text ->
                if (!text.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleMedium,
                        color = textColor.copy(alpha = 0.8f),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee()
                    )
                }
            }
        }

        // CAST: the cast button moved OUT of this header — it is now pinned to the TOP-RIGHT of the whole
        // expanded player (Player.kt, over the sheet content) so it stays visible in EVERY layout (lyrics,
        // Apple-Music canvas, landscape, wide/TV split), not just when this portrait header is composed.
    }
}


/**
 * THE condition under which an animated canvas cover plays. One definition, shared by everything that
 * draws a canvas AND by anything that *claims* one is playing.
 *
 * A label about the canvas must never be able to contradict the canvas: the "CANVAS ▸ EN MOVIMIENTO"
 * badge of the new player used to gate on its own, differently-defaulted copy of
 * [CanvasThumbnailAnimationKey] plus a data-saver term this gate has never had, so the badge could
 * appear with no canvas behind it (and vanish with one playing). Both now call this.
 *
 * Terms, and why:
 *  · [CanvasThumbnailAnimationKey] — the user's switch. Default **false**; it is opt-in.
 *    `rememberPerfGatedBoolean` additionally forces it off in High-Performance Mode.
 *  · `rememberDeviceThrottle()` — anti-overheating: the OS reporting MODERATE+ thermal stops the video.
 *    Always false below API 29 / while cool, so a cool device is byte-identical.
 *  · [RotatingThumbnailKey] — the rotating cover and the canvas are the same surface; the canvas yields.
 *  · `rememberPowerSaveMode()` — owner 2026-11-22: with the phone's battery saver on, no animated cover plays.
 */
@Composable
internal fun rememberCanvasAnimationEnabled(): Boolean {
    val canvasPref by iad1tya.echo.music.utils.rememberPerfGatedBoolean(
        CanvasThumbnailAnimationKey,
        defaultValue = false,
    )
    val rotatingThumbnail by iad1tya.echo.music.utils.rememberPerfGatedBoolean(
        RotatingThumbnailKey,
        defaultValue = false,
    )
    val deviceThrottle = iad1tya.echo.music.utils.rememberDeviceThrottle()
    val powerSave = iad1tya.echo.music.utils.rememberPowerSaveMode()
    return canvasPref && !deviceThrottle && !rotatingThumbnail && !powerSave
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThumbnailItem(
    item: MediaItem,
    itemKey: Any,
    dimensions: ThumbnailDimensions,
    hidePlayerThumbnail: Boolean,
    cropAlbumArt: Boolean,
    textBackgroundColor: Color,
    layoutDirection: LayoutDirection,
    onSeek: (String, Boolean) -> Unit,
    playerConnection: iad1tya.echo.music.playback.PlayerConnection,
    context: android.content.Context,
    lazyGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    isLandscape: Boolean = false,
    isListenTogetherGuest: Boolean = false,
    currentMediaId: String? = null,
    currentMediaThumbnail: String? = null,
    /** HALLAZGO-057: is the CURRENT song a video? Video covers always fill their frame. */
    currentIsVideoSong: Boolean = false,
    playerBackground: PlayerBackgroundStyle = PlayerBackgroundStyle.DEFAULT,
    /** See [ThumbnailHost]. The default keeps every classic call site unchanged. */
    host: ThumbnailHost = ThumbnailHost.CLASSIC,
    /**
     * New UI only: "Inspirado en Apple Music" restyles the cover (fuller, no card chrome) and must
     * not change transport/buttons. Classic hosts ignore this.
     */
    appleMusicCoverStyle: Boolean = false,
    suppressCoverSettle: Boolean = false,
    onCoverSettleSuppressed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val rotatingThumbnail by iad1tya.echo.music.utils.rememberPerfGatedBoolean(RotatingThumbnailKey, defaultValue = false)
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val isCurrentItem = item.mediaId == currentMediaId
    val isOpaqueDark = host == ThumbnailHost.OPAQUE_DARK
    // The colour the ambient wash already extracted for this cover (snapshot-aware: appears when the extraction lands).
    val coverGlow = if (isOpaqueDark) iad1tya.echo.music.ui.newui.AuraBloomCache.accentSeed(item.mediaId) else null
    
    // HALLAZGO-059: the old code created an InfiniteTransition for EVERY ThumbnailItem
    // unconditionally; with rotation off (the default) each carousel item still ticked the
    // UI animation clock every frame (target 0f, but an infinite transition never stops).
    // Create it only for the one item that can actually rotate.
    val rotation: Float = if (rotatingThumbnail && isCurrentItem && isPlaying) {
        rememberInfiniteTransition(label = "ThumbnailRotation").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(20000, easing = LinearEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart
            ),
            label = "Rotation"
        ).value
    } else {
        0f
    }

    // 🔴 OWNER ORDER (2026-09-16): *"la función de búsqueda progresiva siempre esté activada, sí o sí"*.
    // Progressive seek is what makes a second and third tap on the same side jump further than the first,
    // so holding a double-tap actually travels through a long track. It was behind a switch that defaulted
    // to OFF, which meant almost nobody ever felt it. It is now simply how the player behaves, and its
    // toggle is gone from Ajustes ▸ Reproductor rather than left there doing nothing.
    val incrementalSeekSkipEnabled = true
    var skipMultiplier by remember { mutableIntStateOf(1) }
    var lastTapTime by remember { mutableLongStateOf(0L) }
    // The double-tap detector below starts once (pointerInput(Unit)): it must read the CURRENT guest role and
    // seek callback, or a user who joined a room as a guest later could still pause or seek from the cover.
    val currentIsListenTogetherGuest by rememberUpdatedState(isListenTogetherGuest)
    val currentOnSeek by rememberUpdatedState(onSeek)

    val canvasThumbnailAnimation = rememberCanvasAnimationEnabled()

    // High-Performance Mode: skip the Apple-Music dynamic zoom/fade cover transition entirely and keep the
    // solid/instant path (covers stay full-size, full-alpha). Mirrors the perf-mode "no cover crossfade" rule.
    val highPerfMode by rememberPreference(iad1tya.echo.music.constants.HighPerformanceModeKey, false)

    // ── The settle (OPAQUE_DARK only) ─────────────────────────────────────────────────────────────
    // One spring, once per track change, on ONE element: the cover comes in 3.5 % small and settles. The
    // value is read inside `graphicsLayer` below, i.e. at DRAW time, so it invalidates a render layer and
    // never the composition — no per-frame recomposition, no allocation while it runs. The `Animatable` is
    // remembered for CLASSIC hosts too (composable call order must not depend on the host) but nothing ever
    // starts it there, so it stays at 1f and the classic layer maths is term-for-term what it was.
    val coverSettle = remember(item.mediaId) { Animatable(1f) }
    val dataSaverForCover by rememberPreference(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    // Settle snap (0.965→1) on every track change stacked with Coil decode and read as cover flicker.
    // Keep the Animatable for call-order stability; do not animate it.
    LaunchedEffect(item.mediaId, isCurrentItem, isOpaqueDark, highPerfMode, suppressCoverSettle) {
        if (suppressCoverSettle) onCoverSettleSuppressed()
    }

    // The artwork plate. `surfaceVariant` comes from the APP theme, which on a light theme is a pale grey —
    // fine behind the classic player, a bright rectangle behind a cover that is floating on a near-black
    // ground. Same reason `textBackgroundColor` is forced to white for this host.
    val artworkBackdrop = when (host) {
        ThumbnailHost.CLASSIC -> MaterialTheme.colorScheme.surfaceVariant
        ThumbnailHost.OPAQUE_DARK -> Color.White.copy(alpha = 0.06f)
    }

    Box(
        modifier = modifier
            .then(
                if (isLandscape) {
                    Modifier.size(dimensions.thumbnailSize + (PlayerHorizontalPadding * 2))
                } else {
                    Modifier
                        .width(dimensions.itemWidth)
                        .fillMaxSize()
                }
            )
            .padding(
                horizontal = when {
                    appleMusicCoverStyle -> 4.dp
                    isOpaqueDark -> TIDAL_COVER_SIDE_PADDING
                    else -> PlayerHorizontalPadding
                },
            )
            .graphicsLayer {
                // Apple-Music style: the further a cover is from the viewport center, the more it shrinks and
                // fades — so as songs change (grid scrolls the new cover to center) the artwork zooms in +
                // crossfades. Gated OFF in perf mode (highPerfMode) to keep the instant, no-transform path.
                if (!highPerfMode) {
                    val layoutInfo = lazyGridState.layoutInfo
                    val visibleItem = layoutInfo.visibleItemsInfo.find { it.key == itemKey }
                    if (visibleItem != null) {
                        val center = layoutInfo.viewportEndOffset / 2f
                        val itemCenter = visibleItem.offset.x + (visibleItem.size.width / 2f)
                        val distance = kotlin.math.abs(itemCenter - center)
                        val fraction = (distance / visibleItem.size.width.toFloat()).coerceIn(0f, 1f)

                        val targetScale = androidx.compose.ui.util.lerp(1f, 0.85f, fraction)
                        scaleX = targetScale
                        scaleY = targetScale
                        alpha = androidx.compose.ui.util.lerp(1f, 0.3f, fraction)
                    }
                }
                // MULTIPLIES the carousel's own distance scale rather than replacing it, so the settle and
                // the swipe never fight over the same property. Stays at 1f for CLASSIC hosts.
                if (isOpaqueDark) {
                    val settle = coverSettle.value
                    scaleX *= settle
                    scaleY *= settle
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { offset ->
                        if (currentIsListenTogetherGuest) return@detectTapGestures

                        // Center band → play/pause; the left/right halves keep the incremental seek.
                        if (offset.x in (size.width * 0.35f)..(size.width * 0.65f)) {
                            playerConnection.togglePlayPause()
                            return@detectTapGestures
                        }

                        val currentPosition = playerConnection.player.currentPosition
                        val duration = playerConnection.player.duration

                        val now = System.currentTimeMillis()
                        if (incrementalSeekSkipEnabled && now - lastTapTime < 1000) {
                            skipMultiplier++
                        } else {
                            skipMultiplier = 1
                        }
                        lastTapTime = now

                        val skipAmount = 5000 * skipMultiplier

                        val isLeftSide = (layoutDirection == LayoutDirection.Ltr && offset.x < size.width / 2) ||
                                (layoutDirection == LayoutDirection.Rtl && offset.x > size.width / 2)

                        if (isLeftSide) {
                            playerConnection.player.seekTo((currentPosition - skipAmount).coerceAtLeast(0))
                            currentOnSeek(context.getString(R.string.seek_backward_dynamic, skipAmount / 1000), true)
                        } else {
                            playerConnection.player.seekTo((currentPosition + skipAmount).coerceAtMost(duration))
                            currentOnSeek(context.getString(R.string.seek_forward_dynamic, skipAmount / 1000), true)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        // One shape for the clip, the elevation and the hairline — three outlines that disagreed would show
        // as a halo offset from the corner. Identical to the expression that used to be inline in `clip`,
        // so the "rotating cover" setting still swaps in its clover for both hosts.
        val coverShape = if (rotatingThumbnail) {
            MaterialShapes.Clover8Leaf.toShape()
        } else {
            RoundedCornerShape(dimensions.cornerRadius)
        }
        Box(
            modifier = Modifier
                .size(dimensions.thumbnailSize)
                .graphicsLayer {
                    rotationZ = rotation
                }
                // OPAQUE_DARK only: the cover reads as a CARD lifted off the ground instead of a picture
                // pasted onto it. TWO parts, because on this ground one of them alone would not carry it:
                //  · the elevation is a real one and is a BLACK shadow, so it only reads where the ambient
                //    bloom lifts the ground above [AuraPalette.Ground] (#060A12) — which is most of the
                //    artwork slot, since the bloom band covers the top ~52 % of the screen, but not all of
                //    it, and not at all under a pure-black setting;
                //  · the hairline is what guarantees the edge EVERYWHERE, including over pure black and
                //    for a cover whose own border is dark. It is the trick dark premium UIs use.
                // `border` wraps `clip`, so it strokes ON TOP of the clipped artwork.
                // The CORNER RADIUS is deliberately NOT touched: it is the user's own setting
                // ("Radio de las esquinas de la portada", presets 0/8/16/24/32/40 → doubled), and
                // overriding it here would make that control dead in the new player.
                .then(
                    // Row 532 (option F): the same lift for the card style and for «Inspirado en Apple Music».
                    if (isOpaqueDark) Modifier.coverLift(coverShape, coverGlow) else Modifier
                )
                .clip(coverShape)
                .graphicsLayer {
                    rotationZ = -rotation
                }
        ) {
            if (hidePlayerThumbnail) {
                HiddenThumbnailPlaceholder(
                    textBackgroundColor = textBackgroundColor,
                    backdrop = artworkBackdrop,
                )
            } else {
                val artworkUriToUse = if (item.mediaId == currentMediaId && !currentMediaThumbnail.isNullOrBlank()) {
                    currentMediaThumbnail
                } else {
                    item.mediaMetadata.artworkUri?.toString()
                }

                // HALLAZGO-057: VIDEO covers always fill their frame (Crop). A 4:3 video
                // thumbnail Fit inside the square player cover shows letterbox bars around it
                // plus the backdrop plate — the owner wants every video cover to fill its
                // carátula. Album art keeps honouring "Recortar las portadas" (default OFF).
                val isVideoCover = item.metadata?.isVideoSong == true ||
                    (item.mediaId == currentMediaId && currentIsVideoSong)

                // DATA SAVER (audit 2026-09-13): a 1200 px cover is several times the bytes of a 544 px
                // one; with the switch ON the player requests the smaller rendition.
                // Lean mode (registry 395): 800 px (the lean player bucket) instead of 1200.
                val coverPx = if (dataSaverForCover) 544 else if (iad1tya.echo.music.utils.LeanMode.isOn()) 800 else 1200
                ThumbnailImage(
                    artworkUri = artworkUriToUse?.resize(coverPx, coverPx),
                    cropArtwork = cropAlbumArt || isVideoCover,
                    backdrop = artworkBackdrop
                )
            }
            
            // The rotating-cover / thermal / perf-mode terms all live in rememberCanvasAnimationEnabled().
            if (canvasThumbnailAnimation && item.mediaId == currentMediaId) {
                var canvasArtwork by remember(item.mediaId) { mutableStateOf<CanvasArtwork?>(null) }
                var canvasFetchInFlight by remember(item.mediaId) { mutableStateOf(false) }
                val storefront = remember { canvasStorefront() }
                // "Canvas de Spotify" (EnableSpotifyCanvasKey, Ajustes ▸ Apariencia). Read HERE and not
                // only in the classic player: this resolver is the one the NEW appearance runs, because
                // AuraPlayer draws its artwork through this very [Thumbnail]. Without it the switch was
                // a placebo for anyone on the new interface — on, off, same three providers.
                val enableSpotifyCanvas by iad1tya.echo.music.utils.rememberPreference(
                    iad1tya.echo.music.constants.EnableSpotifyCanvasKey,
                    defaultValue = false,
                )

                // Battery/radio (audit 2026-10-20): the lookup below is up to a dozen provider searches for a song
                // without a motion cover, and a LaunchedEffect keeps running while the activity is stopped — so with the
                // player left open and the screen off, every track change woke the radio for artwork nobody could see.
                // It waits for the app to be on screen (the key restarts it on return, for whatever is playing then).
                val canvasInForeground = iad1tya.echo.music.ui.utils.rememberIsAppInForeground()
                val memoContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
                LaunchedEffect(item.mediaId, canvasInForeground) {
                    CanvasArtworkPlaybackCache.get(item.mediaId)?.let { cached ->
                        canvasArtwork = cached
                        return@LaunchedEffect
                    }

                    // F-012 (owner 2026-11-22): the lookup moved, unchanged, to [canvasLookupWithoutNetwork] /
                    // [canvasLookupOverNetwork] so the Aura player's full-screen canvas runs the same one while this
                    // composable is off screen. The foreground gate stays here, in front of the network.
                    val cheap = canvasLookupWithoutNetwork(item, memoContext)
                    if (cheap.artwork != null) {
                        canvasArtwork = cheap.artwork
                        return@LaunchedEffect
                    }

                    if (!canvasInForeground) return@LaunchedEffect
                    // (No «already in flight» guard here: an effect never overlaps itself, and a run cancelled mid-fetch because the app left the
                    // screen would have left the flag set and blocked the retry on return.)
                    canvasFetchInFlight = true
                    canvasArtwork = canvasLookupOverNetwork(item, memoContext, storefront, enableSpotifyCanvas, canvasInForeground, cheap)
                    canvasFetchInFlight = false
                }

                canvasArtwork?.let { artwork ->
                    CanvasArtworkPlayer(
                        primaryUrl = artwork.animated,
                        fallbackUrl = artwork.videoUrl,
                        isPlaying = isPlaying,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}


/**
 * F-012 (owner 2026-11-22): what [ThumbnailItem]'s canvas effect knew WITHOUT the network — the album memo (row 523)
 * and the shared cache (Worker function 3). Moved here unchanged so the Aura player's full-screen canvas can ask too.
 * [CanvasCheapLookup.artwork] non-null = found (already put in [CanvasArtworkPlaybackCache]).
 */
internal class CanvasCheapLookup(
    val artwork: CanvasArtwork?,
    val memoKey: String?,
    val memo: CanvasAlbumMemo.Answer?,
)

internal suspend fun canvasLookupWithoutNetwork(item: MediaItem, memoContext: android.content.Context): CanvasCheapLookup {
    // Row 523: one answer per ALBUM, shared by every song of it and kept across restarts.
    val memoKey = CanvasAlbumMemo.key(
        artist = item.mediaMetadata.artist?.toString(),
        album = (item.metadata?.album?.title ?: item.mediaMetadata.albumTitle)?.toString(),
        song = item.mediaMetadata.title?.toString(),
    )
    val memo = memoKey?.let { CanvasAlbumMemo.lookup(memoContext, it) }
    if (memo is CanvasAlbumMemo.Answer.Hit) {
        timber.log.Timber.tag("CANVAS").i("CANVAS_MEMO hit (no lookup)")
        CanvasArtworkPlaybackCache.put(item.mediaId, memo.artwork)
        return CanvasCheapLookup(memo.artwork, memoKey, memo)
    }

    // Function 3 of the Worker plan: before searching, ask the shared cache (1.5 s at most; no answer = the chain as before).
    if (memoKey != null && memo == null) {
        iad1tya.echo.music.edge.EdgeClient.canvasLookup(memoContext, memoKey)?.let { shared ->
            timber.log.Timber.tag("CANVAS").i("CANVAS_SHARED hit (no lookup)")
            CanvasAlbumMemo.remember(memoContext, memoKey, shared)
            CanvasArtworkPlaybackCache.put(item.mediaId, shared)
            return CanvasCheapLookup(shared, memoKey, memo)
        }
    }
    return CanvasCheapLookup(null, memoKey, memo)
}

/** F-012: the provider chain of [ThumbnailItem]'s canvas effect, moved here unchanged. Returns (and caches) what it found. */
internal suspend fun canvasLookupOverNetwork(
    item: MediaItem,
    memoContext: android.content.Context,
    storefront: String,
    enableSpotifyCanvas: Boolean,
    canvasInForeground: Boolean,
    cheap: CanvasCheapLookup,
): CanvasArtwork? {
    val memoKey = cheap.memoKey
    val memo = cheap.memo

    // Overall cap: a slow/hanging canvas provider used to leave canvasFetchInFlight stuck
    // true forever (had to leave/re-enter to retry). The timeout guarantees it resets.
    var lookupAnswered = false
    val fetched = if (memo is CanvasAlbumMemo.Answer.None) {
        timber.log.Timber.tag("CANVAS").i("CANVAS_MEMO none (no lookup)")
        null
    } else withTimeoutOrNull(8000L) { withContext(Dispatchers.IO) {
        val metadata = item.metadata
        val albumName = (metadata?.album?.title ?: item.mediaMetadata.albumTitle)?.toString()
        val duration = metadata?.duration
        
        val songTitleRaw = item.mediaMetadata.title?.toString() ?: ""
        val artistNameRaw = item.mediaMetadata.artist?.toString() ?: ""
        
        val songTitle = normalizeCanvasSongTitle(songTitleRaw)
        val artistName = normalizeCanvasArtistName(artistNameRaw)
        
        timber.log.Timber.d("CanvasFetch: Song='$songTitle' (raw='$songTitleRaw'), Artist='$artistName' (raw='$artistNameRaw'), Album='$albumName'")
        
        // SPOTIFY CANVAS FIRST — the same order and the same reason as the classic
        // player (Player.kt:726): with the toggle on and a session present, the official
        // Canvas is the richest source. It only ever ADDS a source; on no session, no
        // match or no video the resolver returns null and the Tidal/Apple chain below
        // runs exactly as it did before.
        val spotifyCanvas = if (enableSpotifyCanvas) {
            runCatching {
                resolveSpotifyCanvas(songTitle, artistName, duration ?: 0)
            }.getOrNull()
        } else {
            null
        }

        // Row 562: the FIRST credited artist too (the album page searches by the album's artist; a song with guests
        // carries a longer credit line that the providers do not match).
        val firstArtist = normalizeCanvasArtistName(CanvasAlbumMemo.firstArtist(artistNameRaw))
        (spotifyCanvas ?: linkedSetOf(
            songTitle to artistName,
            songTitleRaw to artistName,
            songTitle to artistNameRaw,
            songTitleRaw to artistNameRaw,
            songTitle to firstArtist,
        ).filter { (s, a) -> s.isNotBlank() && a.isNotBlank() }
            .firstNotNullOfOrNull { (s, a) ->
                
                
                if (!albumName.isNullOrBlank()) {
                    AppleMusicCanvasProvider.getByAlbumArtist(
                        album = albumName,
                        artist = a,
                        storefront = storefront
                    )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }?.let { return@firstNotNullOfOrNull it }
                }

                TidalCanvasProvider.getBySongArtist(
                    song = s,
                    artist = a,
                    album = albumName
                )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
                    ?: AppleMusicCanvasProvider.getBySongArtist(
                        song = s,
                        artist = a,
                        album = albumName,
                        storefront = storefront
                    )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
            }).also { lookupAnswered = true }
    } }


    val requestedArtist = item.mediaMetadata.artist?.toString() ?: ""
    val requestedTitle = item.mediaMetadata.title?.toString() ?: ""
    
    val validatedBySong = fetched?.let { artwork ->
        val resultArtist = artwork.artist
        val resultName = artwork.name
        
        
        val artistMatches = if (resultArtist != null && requestedArtist.isNotBlank()) {
            val normalizedResult = normalizeCanvasArtistName(resultArtist)
            val normalizedRequested = normalizeCanvasArtistName(requestedArtist)
            resultArtist.contains(requestedArtist, ignoreCase = true) || 
            requestedArtist.contains(resultArtist, ignoreCase = true) ||
            normalizedResult.contains(normalizedRequested, ignoreCase = true) ||
            normalizedRequested.contains(normalizedResult, ignoreCase = true)
        } else true

        
        
        
        
        // Row 578: the SAME album the lookup searched with. The lookup falls back to the song entity's album when the
        // media item carries none; validating against the item's field alone left this blank for those songs, the check
        // then compared the ALBUM-level cover's name with the SONG title, rejected it, and the player stayed still on an
        // album whose page animates (the page validates by artist only).
        val requestedAlbum = (item.metadata?.album?.title ?: item.mediaMetadata.albumTitle)?.toString() ?: ""
        val canvasAlbumName = artwork.albumName
        val canvasSongName = artwork.name

        val titleMatches = when {
            
            canvasAlbumName != null && requestedAlbum.isNotBlank() -> {
                val normalizedCanvasAlbum = normalizeCanvasSongTitle(canvasAlbumName)
                val normalizedRequestedAlbum = normalizeCanvasSongTitle(requestedAlbum)
                canvasAlbumName.contains(requestedAlbum, ignoreCase = true) ||
                requestedAlbum.contains(canvasAlbumName, ignoreCase = true) ||
                normalizedCanvasAlbum.contains(normalizedRequestedAlbum, ignoreCase = true) ||
                normalizedRequestedAlbum.contains(normalizedCanvasAlbum, ignoreCase = true)
            }
            
            canvasSongName != null && requestedTitle.isNotBlank() -> {
                val normalizedCanvasSong = normalizeCanvasSongTitle(canvasSongName)
                val normalizedRequestedTitle = normalizeCanvasSongTitle(requestedTitle)
                val normalizedRequestedAlbum = if (requestedAlbum.isNotBlank()) normalizeCanvasSongTitle(requestedAlbum) else ""
                canvasSongName.contains(requestedTitle, ignoreCase = true) ||
                requestedTitle.contains(canvasSongName, ignoreCase = true) ||
                normalizedCanvasSong.contains(normalizedRequestedTitle, ignoreCase = true) ||
                normalizedRequestedTitle.contains(normalizedCanvasSong, ignoreCase = true) ||
                (requestedAlbum.isNotBlank() && (
                    canvasSongName.contains(requestedAlbum, ignoreCase = true) ||
                    requestedAlbum.contains(canvasSongName, ignoreCase = true) ||
                    normalizedCanvasSong.contains(normalizedRequestedAlbum, ignoreCase = true) ||
                    normalizedRequestedAlbum.contains(normalizedCanvasSong, ignoreCase = true)
                ))
            }
            
            else -> true
        }

        if (artistMatches && titleMatches) {
            artwork
        } else {
            timber.log.Timber.d("CanvasFetch: Validation failed artistMatch=$artistMatches, titleMatches=$titleMatches for '${artwork.name}' by '${artwork.artist}'")
            null
        }
    }
    
    // Row 598 — the album page's own search, as a second chance. The song-level chain above found nothing (or its check rejected
    // it), but the page of this album may well find it: it searches by ALBUM, over four spellings, with TIDAL as a fallback. Both call the
    // same function, so from here on «the page animates and the player does not» cannot happen for the same album and first artist.
    var albumRetryRan = false
    val validated = validatedBySong ?: run {
        val albumForPage = (item.metadata?.album?.title ?: item.mediaMetadata.albumTitle)?.toString().orEmpty()
        val artistForPage = CanvasAlbumMemo.firstArtist(item.mediaMetadata.artist?.toString())
        // Not while the album is already remembered as «none» (that answer is kept 20 minutes): one retry per album, not one per song.
        if (albumForPage.isBlank() || artistForPage.isBlank() || !canvasInForeground || memo is CanvasAlbumMemo.Answer.None) {
            null
        } else {
            albumRetryRan = true
            val viaAlbum = withTimeoutOrNull(14_000L) {
                iad1tya.echo.music.ui.screens.resolveAlbumCanvas(
                    albumTitle = albumForPage,
                    artistName = artistForPage,
                    firstSongTitle = item.mediaMetadata.title?.toString(),
                    storefront = storefront,
                )
            }
            timber.log.Timber.tag("CANVAS").i("CANVAS_ALBUM_RETRY found=%b", viaAlbum != null)
            viaAlbum
        }
    }

    // The chain ANSWERED (it did not time out): keep the album's answer for its other songs.
    // A cover the providers DID return but this check rejected is not «there is none» (row 578): remembering it as none
    // froze the player for 20 minutes while the album page, which accepts it, kept animating.
    if (memoKey != null && memo == null && lookupAnswered && (validated != null || fetched == null || albumRetryRan)) {
        CanvasAlbumMemo.remember(memoContext, memoKey, validated)
        // Function 3: what this search found helps everyone else (the cache refuses anything off-key or off-host).
        if (validated != null) iad1tya.echo.music.edge.EdgeClient.canvasShare(memoContext, memoKey, validated)
    }

    // Fallback: when no per-song/album canvas passed validation, use the artist's
    // motion backdrop (same logic as Player.kt ~747-755) so the player still shows
    // a moving background. Cached inside AppleMusicArtistBackgroundProvider (24 h).
    val finalArtwork = validated ?: run {
        val a = requestedArtist
        if (a.isNotBlank()) {
            val artistUrl = runCatching {
                withContext(Dispatchers.IO) {
                    AppleMusicArtistBackgroundProvider.getByArtistName(a, storefront)
                }
            }.getOrNull()
            if (!artistUrl.isNullOrBlank()) {
                CanvasArtwork(artist = a, animated = artistUrl, videoUrl = artistUrl)
            } else null
        } else null
    }

    if (finalArtwork != null) {
        CanvasArtworkPlaybackCache.put(item.mediaId, finalArtwork)
    }
    return finalArtwork
}

/** The storefront the canvas providers are asked in: the device country, else «us» (the rule [ThumbnailItem] always used). */
internal fun canvasStorefront(): String {
    val country = Locale.getDefault().country
    return if (country.length == 2) country.lowercase(Locale.ROOT) else "us"
}

@Composable
private fun HiddenThumbnailPlaceholder(
    textBackgroundColor: Color,
    /** The plate behind the glyph. The caller resolves it from the host; see [ThumbnailHost]. */
    backdrop: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdrop),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_launcher_nobg),
            contentDescription = stringResource(R.string.hide_player_thumbnail),
            tint = textBackgroundColor.copy(alpha = 0.7f),
            modifier = Modifier.size(120.dp)
        )
    }
}


@Composable
private fun ThumbnailImage(
    artworkUri: String?,
    cropArtwork: Boolean,
    /**
     * What shows around a cover that is not square (with "Recortar las portadas" off, the default, the
     * image is `Fit`, so this plate is visible). The caller resolves it from the host — see [ThumbnailHost];
     * `MaterialTheme.colorScheme.surfaceVariant`, which used to be hard-coded here, is an APP-theme colour
     * and comes out pale grey behind the always-dark new player.
     */
    backdrop: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdrop)
    ) {
        fun upgradeYoutube(raw: String): String {
            // For YouTube VIDEO thumbnails the passed url is sddefault (640×480) — pixelated as a big player
            // cover. Start from hqdefault (480x360, guaranteed to exist) instead of maxresdefault which can 
            // sometimes return a 120x90 gray placeholder instead of 404ing.
            return if (raw.contains("ytimg.com") || raw.contains("img.youtube.com")) {
                raw.replace(
                    Regex("(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.(jpg|webp)"),
                    "hqdefault.$2",
                )
            } else raw
        }

        var currentUrl by remember(artworkUri) {
            mutableStateOf(artworkUri?.let(::upgradeYoutube))
        }

        if (currentUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(currentUrl)
                    .size(coil3.size.Size.ORIGINAL)
                    // Lean mode (registry 395): no cross-fade (it keeps two full-size bitmaps alive while it runs).
                    .crossfade(!iad1tya.echo.music.utils.LeanMode.isOn())
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .networkCachePolicy(CachePolicy.ENABLED)
                    .build(),
                contentDescription = null,
                contentScale = if (cropArtwork) ContentScale.Crop else ContentScale.Fit,
                error = painterResource(R.drawable.ic_launcher_nobg),
                fallback = painterResource(R.drawable.ic_launcher_nobg),
                onError = {
                    val url = currentUrl
                    if (url != null) {
                        currentUrl = when {
                            url.contains("maxresdefault") -> url.replace("maxresdefault", "sddefault")
                            url.contains("sddefault") -> url.replace("sddefault", "hqdefault")
                            url.contains("hqdefault") -> url.replace("hqdefault", "mqdefault")
                            url.contains("mqdefault") -> url.replace("mqdefault", "default")
                            else -> null
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            androidx.compose.foundation.Image(
                painter = painterResource(R.drawable.ic_launcher_nobg),
                contentDescription = null,
                contentScale = if (cropArtwork) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** How many songs ahead of the current one the player cover prewarm reaches (see [prewarmIndices]). */
const val PREWARM_AHEAD = 4

/**
 * Cache audit H4 (HALLAZGO-037): index window for the player cover prewarm. The current song
 * plus the next [ahead] songs, clamped to the queue; an unknown index (indexOf == -1) coerces
 * to the nearest valid position. Pure decision — the queue read stays at the call site.
 */
fun prewarmIndices(queueSize: Int, currentIndex: Int, ahead: Int): List<Int> {
    if (queueSize <= 0 || ahead < 0) return emptyList()
    val start = currentIndex.coerceIn(0, queueSize - 1)
    val end = minOf(start + ahead, queueSize - 1)
    return (start..end).toList()
}


@Composable
private fun SeekEffectOverlay(
    seekDirection: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = seekDirection,
        color = Color.White,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .padding(8.dp)
    )
}

internal fun normalizeCanvasSongTitle(raw: String): String {
    val stripped =
        raw
            .replace(Regex("\\s*\\[[^]]*]"), "")
            .replace(
                Regex(
                    "\\s*\\((?:feat\\.?|ft\\.?|featuring|with)\\b[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(
                Regex(
                    "\\s*\\((?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(
                Regex(
                    "\\s*-\\s*(?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)\\b.*$",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(Regex("\\s+"), " ")
            .trim()

    return stripped
        .trim('-')
        .replace(Regex("\\s+"), " ")
        .trim()
}

internal fun normalizeCanvasArtistName(raw: String): String {
    val first =
        raw
            .split(
                Regex(
                    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
                    RegexOption.IGNORE_CASE,
                ),
                limit = 2,
            ).firstOrNull().orEmpty()

    return first.replace(Regex("\\s+"), " ").trim()
}

/**
 * SPOTIFY CANVAS resolver (SimpMusic LyricsCanvasRepositoryImpl.getCanvas parity): resolve the
 * track through Spotify's searchTracks query and fetch its official Canvas — the short vertical
 * video the Spotify app loops behind the player. Returns null (never throws) on no session, no
 * match, or no canvas so the caller's existing Apple/Tidal chain takes over unchanged.
 *
 * Network cost is bounded: one search + one canvaz POST per track, ONLY while the user has the
 * opt-in toggle on — and zero when there is no sp_dc session (the client short-circuits).
 */
internal suspend fun resolveSpotifyCanvas(
    songTitle: String,
    artistName: String,
    durationSeconds: Int,
): iad1tya.echo.music.canvas.CanvasArtwork? {
    val personalToken = iad1tya.echo.music.spotify.SpotifyMediaClient.personalToken() ?: return null
    val clientToken = iad1tya.echo.music.spotify.SpotifyMediaClient.clientToken() ?: return null

    val query = "$songTitle $artistName".trim().ifBlank { return null }
    val match = iad1tya.echo.music.spotify.SpotifyMediaClient.searchTrack(
        query = query,
        durationSeconds = durationSeconds.takeIf { it > 0 },
        personalToken = personalToken,
        clientToken = clientToken,
    ) ?: return null

    val canvas = iad1tya.echo.music.spotify.SpotifyMediaClient.getCanvas(
        trackId = match.trackId,
        personalToken = personalToken,
        clientToken = clientToken,
    ) ?: return null

    // Only playable video canvases are useful here (SimpMusic: isVideo = url.contains(".mp4"));
    // anything else (e.g. a still) is left to the existing providers.
    if (!canvas.canvasUrl.contains(".mp4")) return null

    return iad1tya.echo.music.canvas.CanvasArtwork(
        name = songTitle,
        artist = artistName,
        animated = canvas.canvasUrl,
        videoUrl = canvas.canvasUrl,
        static = canvas.thumbUrl,
    )
}

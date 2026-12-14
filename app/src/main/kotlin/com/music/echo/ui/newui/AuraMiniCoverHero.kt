package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.ui.component.BottomSheetState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Row 1304 (owner 2026-12-14, «Todo lo anterior + listas», effect 4 of 4): the full player opens FROM the mini player's cover —
 * the cover grows from the pill into the player's artwork while the sheet rises, and shrinks back into the pill when it falls.
 *
 * Only the new design's phone portrait player with a song's cover ([auraMiniCoverHeroOn]); anywhere else the sheet keeps its
 * fade, exactly as before. Nothing here composes, lays out or draws while the sheet rests (collapsed or expanded): the flying
 * cover is composed with the sheet's content and never at the expanded rest ([iad1tya.echo.music.ui.component.BottomSheet]'s
 * `overlay`), and its place and size follow [BottomSheetState.progress] in the layer, read at draw time (HALLAZGO-027).
 *
 * Both ends are measured in the sheet's own coordinates, which the sheet's slide does not move: the mini's cover (top of the
 * sheet) and the player's artwork slot (the cover is the slot's centred square, as [AuraCoverCornerButtons] places it). So the
 * cover lands exactly where each one draws. The real covers hide only while the flying one draws ([flying]), and it draws only
 * if its picture was on screen while the sheet was still at (or next to) an end ([armed]): a picture that is not ready yet
 * leaves that gesture with today's fade, never an empty frame or a cover that pops in half way.
 *
 * Row 1304 review: the hide (the mini's cover, the player's artwork) and the show (the flying cover) read the SAME snapshot
 * state ([flying]: armed, the sheet's rests, the queue's rest), so a change redraws all three together; what is not observable
 * (where the covers are laid out, whether the artwork is whole on the page) is checked once, when the flight arms, in the
 * flying cover's placement ([settle]). The flight starts from the progress it armed at ([auraMiniHeroReach]): it takes over
 * exactly where the real cover is, with no jump. A new song or a queue that is not at rest ends it at once.
 */
@Stable
class AuraMiniCoverHero internal constructor(private val state: BottomSheetState) {
    // Plain fields: their positions are read live at draw time; nothing recomposes when they are set.
    private var anchor: LayoutCoordinates? = null
    private var mini: LayoutCoordinates? = null
    private var miniShape: CornerBasedShape? = null
    private var slot: LayoutCoordinates? = null
    private var laidSide = 0

    /** Row 1304 review: the player's queue sheet ([AuraMiniCoverFlight]); the cover flies only while it rests (never over it). */
    private var queue: BottomSheetState? = null

    /** The last place drawn: a cover in the air never vanishes for a frame its ends cannot be measured in. */
    private var lastFrame: AuraMiniHeroFrame? = null

    /** The artwork slot's size: the flying cover is laid out at the slot's cover side, so it changes only when the slot does. */
    private var slotSize by mutableStateOf(IntSize.Zero)

    /** The player cover's corner: Thumbnail's `ThumbnailCornerRadiusKey × 2` ([rememberAuraMiniCoverHero]). */
    internal var playerCorner by mutableStateOf(6.dp)

    /** See the class: set when the flying cover's picture is shown near an end, cleared when the flight leaves. */
    var armed by mutableStateOf(false)
        private set

    /** Row 1304 review: the sheet's progress when it armed — the flight starts there, on the real cover. */
    private var armedAt by mutableFloatStateOf(0f)

    /** Row 1304 review: the flying cover's picture of this song is on screen ([pictureShown]). */
    private var shown by mutableStateOf(false)

    /** Row 1304 review: this gesture keeps the fade (the picture came half way, or the queue was not at rest). */
    private var declined by mutableStateOf(false)

    /**
     * Whether the flying cover draws now (and so the mini's cover and the player's artwork do not). Snapshot state only, read by
     * all three at draw time: the hide and the show change in the same frame.
     */
    fun flying(): Boolean = armed && !state.isCollapsed && !state.isExpanded && queueAtRest()

    private fun queueAtRest(): Boolean = queue?.let { auraMiniHeroQueueRests(it.isCollapsed, it.contentWarm) } ?: false

    // The artwork scrolled (part) out of the page (the lyrics card below it, row 1196): no flight, the cover would cross the header.
    private fun slotWhole(): Boolean {
        val anchor = anchor ?: return false
        val slot = slot ?: return false
        val whole = anchor.localBoundingBoxOf(slot, clipBounds = false)
        val seen = anchor.localBoundingBoxOf(slot, clipBounds = true)
        return seen.width >= whole.width - 1f && seen.height >= whole.height - 1f
    }

    /** On the mini's cover ([AuraMiniPlayer]): where it is, its corner, and hidden while the flying cover stands in for it. */
    fun miniCover(shape: CornerBasedShape): Modifier = Modifier
        .onPlaced {
            mini = it
            miniShape = shape
        }
        .drawWithContent { if (!flying()) drawContent() }

    /** On the player's artwork slot: where the cover lands, hidden (with the buttons over it) while the flying cover is in the air. */
    fun playerSlot(): Modifier = Modifier
        .onPlaced {
            slot = it
            if (it.size != slotSize) slotSize = it.size
        }
        .drawWithContent { if (!flying()) drawContent() }

    internal fun place(coordinates: LayoutCoordinates) {
        anchor = coordinates
    }

    internal fun join(queue: BottomSheetState) {
        this.queue = queue
    }

    internal fun leave() {
        newPicture()
        anchor = null
        laidSide = 0
        lastFrame = null
    }

    /** Row 1304 review: another song — the flight ends at once (the real covers come back) and waits for its own picture. */
    internal fun newPicture() {
        armed = false
        shown = false
        declined = false
    }

    internal fun pictureShown() {
        shown = true
    }

    /**
     * Row 1304 review: from the flying cover's placement. A queue that is not at rest ends the flight for this gesture; a picture
     * shown at (or next to) an end arms it once the covers are laid out, anywhere else the gesture keeps the fade. The progress is
     * read only until that is decided: an armed or declined flight places nothing per frame.
     */
    internal fun settle() {
        if (!queueAtRest()) {
            if (armed) armed = false
            if (!declined) declined = true
            return
        }
        if (armed || declined || !shown) return
        val progress = state.progress
        if (!auraMiniHeroArms(progress)) {
            declined = true
            return
        }
        // Not laid out yet (the artwork's first placement): its size arriving re-measures this cover, which decides then.
        if (!ready()) return
        armedAt = progress
        armed = true
    }

    private fun ready(): Boolean =
        laidSide > 0 && anchor?.isAttached == true && mini?.isAttached == true && slot?.isAttached == true && slotWhole()

    internal fun side(density: Density): Int {
        val size = slotSize
        val side = with(density) {
            auraMiniHeroCoverSide(
                widthPx = size.width,
                heightPx = size.height,
                sideMarginPx = TidalPlayerMetrics.SideMargin.toPx(),
                shadowRoomPx = iad1tya.echo.music.ui.player.TIDAL_COVER_SHADOW_ROOM.toPx(),
            )
        }
        laidSide = side
        return side
    }

    internal fun frame(density: Density, side: Float): AuraMiniHeroFrame? {
        if (!flying()) return null
        val measured = measure(density, side)
        if (measured != null) lastFrame = measured
        return measured ?: lastFrame
    }

    private fun measure(density: Density, side: Float): AuraMiniHeroFrame? {
        if (side <= 0f) return null
        val anchor = anchor?.takeIf { it.isAttached } ?: return null
        val from = anchor.localBoundingBoxOf(mini?.takeIf { it.isAttached } ?: return null, clipBounds = false)
        val to = anchor.localBoundingBoxOf(slot?.takeIf { it.isAttached } ?: return null, clipBounds = false)
        return auraMiniHeroFrame(
            progress = auraMiniHeroReach(state.progress, armedAt),
            fromLeft = from.left,
            fromTop = from.top,
            fromSide = from.width,
            toLeft = to.center.x - side / 2f,
            toTop = to.center.y - side / 2f,
            toSide = side,
            fromCorner = miniShape?.topStart?.toPx(from.size, density) ?: 0f,
            toCorner = with(density) { playerCorner.toPx() },
        )
    }
}

/**
 * Row 1304: the holder when the flight applies ([auraMiniCoverHeroOn]), else null. The player sits outside MainActivity's
 * provider of [LocalAuraRichMotion], so the switch's terms are read here, once for the one player (row 1098), every read first
 * and never behind a short-circuit (stable call count).
 */
@Composable
internal fun rememberAuraMiniCoverHero(
    state: BottomSheetState,
    newDesignPortrait: Boolean,
    videoMode: Boolean,
    videoSong: Boolean,
    canvas: Boolean,
    lyrics: Boolean,
    tvOrCar: Boolean,
): AuraMiniCoverHero? {
    val lean = iad1tya.echo.music.utils.rememberLeanMode()
    val reducedMotion = iad1tya.echo.music.utils.rememberReducedMotion()
    val rotatingCover by iad1tya.echo.music.utils.rememberPerfGatedBoolean(
        iad1tya.echo.music.constants.RotatingThumbnailKey,
        defaultValue = false,
    )
    val hiddenCover by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.HidePlayerThumbnailKey, false)
    val coverCorner by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.ThumbnailCornerRadiusKey, 3f)
    val dataSaver by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    val error by (LocalPlayerConnection.current?.error ?: NoPlaybackError).collectAsState()
    val hero = remember(state) { AuraMiniCoverHero(state) }
    SideEffect { hero.playerCorner = (coverCorner * 2f).dp }
    return hero.takeIf {
        auraMiniCoverHeroOn(
            rich = auraRichMotion(lean = lean, reducedMotion = reducedMotion, tvOrCar = tvOrCar),
            newDesignPortrait = newDesignPortrait,
            videoMode = videoMode,
            videoSong = videoSong,
            rotatingCover = rotatingCover,
            canvas = canvas,
            hiddenCover = hiddenCover,
            lyrics = lyrics,
            error = error != null,
            dataSaver = dataSaver,
        )
    }
}

private val NoPlaybackError: StateFlow<androidx.media3.common.PlaybackException?> = MutableStateFlow(null)

/**
 * The flying cover, in [iad1tya.echo.music.ui.component.BottomSheet]'s `overlay`: the song's cover laid out once at the
 * player's cover size and moved / scaled / rounded in its layer.
 */
@Composable
internal fun BoxScope.AuraMiniCoverFlight(
    hero: AuraMiniCoverHero,
    /** Row 1304 review: the player's queue sheet — the cover never flies over it while it is open or moving. */
    queue: BottomSheetState,
    url: String?,
    seed: String?,
    fallbackUrl: String?,
) {
    DisposableEffect(hero, queue) {
        hero.join(queue)
        onDispose { hero.leave() }
    }
    // Row 1304 review: a new song mid-flight ends the flight in the same frame (applied before that frame is drawn).
    DisposableEffect(hero, seed) { onDispose { hero.newPicture() } }
    Box(Modifier.fillMaxSize().onPlaced { hero.place(it) }) {
        AuraStableCoverImage(
            url = url,
            contentScale = ContentScale.Crop,
            decodeTo = AuraRichMotionValues.MINI_HERO_DECODE_PX,
            seed = seed,
            fallbackUrl = fallbackUrl,
            onShown = { hero.pictureShown() },
            modifier = Modifier
                .layout { measurable, _ ->
                    val side = hero.side(this)
                    val placeable = measurable.measure(Constraints.fixed(side, side))
                    layout(side, side) {
                        hero.settle()
                        placeable.place(0, 0)
                    }
                }
                .graphicsLayer {
                    val frame = hero.frame(this, size.width)
                    if (frame == null) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    alpha = 1f
                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = frame.x
                    translationY = frame.y
                    scaleX = frame.scale
                    scaleY = frame.scale
                    shape = RoundedCornerShape(frame.cornerInLayer)
                    clip = true
                },
        )
    }
}

/** Row 1304: whether the mini's cover flies into the player (see [AuraMiniCoverHero]). Pure, for test. */
internal fun auraMiniCoverHeroOn(
    rich: Boolean,
    newDesignPortrait: Boolean,
    videoMode: Boolean,
    videoSong: Boolean,
    rotatingCover: Boolean,
    canvas: Boolean,
    hiddenCover: Boolean,
    lyrics: Boolean,
    error: Boolean,
    /** Rows 989/993 («ahorrar datos al máximo»): the flying cover's own picture is one more request; with Data Saver, none. */
    dataSaver: Boolean,
): Boolean = rich && newDesignPortrait && !videoMode && !videoSong && !rotatingCover && !canvas && !hiddenCover && !lyrics && !error &&
    !dataSaver

/** Whether a picture shown at [progress] may start the flight: at or next to an end, never half way. Pure, for test. */
internal fun auraMiniHeroArms(progress: Float): Boolean =
    progress <= AuraRichMotionValues.MINI_HERO_ARM_EDGE || progress >= 1f - AuraRichMotionValues.MINI_HERO_ARM_EDGE_PLAYER

/** Row 1304 review: the queue rests (closed and not opening): the same rest the player's lyrics card waits for (AuraPlayer.kt). */
internal fun auraMiniHeroQueueRests(collapsed: Boolean, warm: Boolean): Boolean = collapsed && !warm

/**
 * Row 1304 review, pure, for test: how far along its way the cover is (0 = the mini's, 1 = the player's) at [progress], for a
 * flight armed at [armedAt]: it starts there on the real cover (no jump) and still lands on the other end exactly.
 */
internal fun auraMiniHeroReach(progress: Float, armedAt: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    val reach = if (armedAt >= 0.5f) p / armedAt else (p - armedAt) / (1f - armedAt)
    return reach.coerceIn(0f, 1f)
}

/** The player cover's side in its slot (px): Thumbnail's TIDAL square, as [AuraCoverCornerButtons] measures it. Pure, for test. */
internal fun auraMiniHeroCoverSide(widthPx: Int, heightPx: Int, sideMarginPx: Float, shadowRoomPx: Float): Int =
    max(0f, min(widthPx - sideMarginPx * 2f, heightPx - shadowRoomPx * 2f)).roundToInt()

/** Where the flying cover is: its layer's offset, its scale (it is laid out at the player's size) and its corner in the layer. */
internal data class AuraMiniHeroFrame(val x: Float, val y: Float, val scale: Float, val cornerInLayer: Float)

/** Pure, for test: the cover at [progress] of the sheet (0 = the mini's cover, 1 = the player's), all in px. */
internal fun auraMiniHeroFrame(
    progress: Float,
    fromLeft: Float,
    fromTop: Float,
    fromSide: Float,
    toLeft: Float,
    toTop: Float,
    toSide: Float,
    fromCorner: Float,
    toCorner: Float,
): AuraMiniHeroFrame {
    val p = progress.coerceIn(0f, 1f)
    fun mix(a: Float, b: Float) = a + (b - a) * p
    val side = mix(fromSide, toSide)
    val scale = if (toSide > 0f) side / toSide else 1f
    return AuraMiniHeroFrame(
        x = mix(fromLeft, toLeft),
        y = mix(fromTop, toTop),
        scale = scale,
        cornerInLayer = if (scale > 0f) mix(fromCorner, toCorner) / scale else 0f,
    )
}

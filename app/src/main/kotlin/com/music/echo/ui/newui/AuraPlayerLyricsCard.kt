package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.component.LocalLyricsPeek
import iad1tya.echo.music.ui.component.LyricsPeek
import iad1tya.echo.music.ui.player.InlineLyricsView
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * «Letra bajo la portada» — owner 2026-12-13 (registry row 1196): «que actúe como actúa SimpMusic cuando pone las letras
 * llenándose letra por letra abajo de la portada, así tal cual como lo hace SimpMusic».
 *
 * Adapted from maxrave-dev/SimpMusic@0659635 (GPL-3.0), composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/
 * player/content/NowPlayingContentSpotify.kt: its now-playing page scrolls on below the cover and the controls into a card
 * that holds the lyrics in a box of a fixed 300 dp, with «Lyrics» on the left of its header and a button to the full-screen
 * lyrics on the right. Here the card is the new design's surface (the info cards' fill and hairline, [AuraLyricsFooter]) and
 * its lyrics are the player's own view ([InlineLyricsView]), so they follow the user's lyrics style — the «SimpMusic» one
 * (row 1195) fills letter by letter.
 */

/** SimpMusic's lyrics box: `Modifier.height(300.dp)`. */
internal val AURA_LYRICS_CARD_HEIGHT = 300.dp

/**
 * Review (row 1196): how far the page must have scrolled before the card's lyrics come in — the card's top gap, its header and
 * half its box, i.e. a good part of the card on screen, not the first pixel.
 */
internal val AURA_LYRICS_CARD_REVEAL: Dp = 8.dp + 48.dp + AURA_LYRICS_CARD_HEIGHT / 2

/** The page's first 48 dp of scroll fade the header's scrim in. */
internal val AURA_LYRICS_CARD_SCRIM_FADE: Dp = 48.dp

/** Whether enough of the card is on screen for its lyrics: [scrollPx] of page scroll against [revealPx]. */
internal fun auraLyricsCardSeen(scrollPx: Int, revealPx: Int): Boolean = scrollPx >= revealPx

/**
 * The card. [live] false keeps its size and draws no lyrics, so nothing ticks while it is scrolled away, the sheet is folded or
 * the queue covers it. Its lyrics only PEEK IN ([peek]): they never keep the screen on and their leaving does not cancel a
 * translation (see [LyricsPeek]).
 */
@Composable
internal fun AuraPlayerLyricsCard(
    live: Boolean,
    mediaMetadata: MediaMetadata?,
    positionProvider: () -> Long?,
    peek: LyricsPeek,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AuraShapes.Card)
            .background(AuraPalette.OnGround.copy(alpha = 0.06f))
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(bottom = 12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
        ) {
            Text(
                text = stringResource(R.string.lyrics),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AuraIconButton(
                icon = AuraIcons.Fullscreen,
                contentDescription = stringResource(R.string.cd_lyrics_full_screen),
                onClick = { ActionLog.tap(ActionId.PLR_LYRICS_CARD_FULL); onOpenFullScreen() },
                tint = AuraPalette.OnGround.copy(alpha = 0.7f),
            )
        }
        Box(modifier = Modifier.fillMaxWidth().height(AURA_LYRICS_CARD_HEIGHT)) {
            if (live) {
                CompositionLocalProvider(LocalLyricsPeek provides peek) {
                    AuraLyricsInk(playerFace = true) {
                        InlineLyricsView(
                            mediaMetadata = mediaMetadata,
                            showLyrics = true,
                            positionProvider = positionProvider,
                        )
                    }
                }
            }
        }
    }
}


/**
 * Review (row 1196): the header stays put over the scrolling page (as SimpMusic's top bar does), so once the page moves it
 * gets the player's ground behind it and a short fade below, read while DRAWING from [scrollPx] (no recomposition per frame).
 */
internal fun Modifier.auraLyricsCardHeaderScrim(scrollPx: () -> Int): Modifier = drawBehind {
    val alpha = (scrollPx() / AURA_LYRICS_CARD_SCRIM_FADE.toPx()).coerceIn(0f, 1f)
    if (alpha <= 0f) return@drawBehind
    val ground = AuraPalette.PlayerGroundDrawn.copy(alpha = alpha)
    drawRect(ground)
    val fade = 24.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(listOf(ground, Color.Transparent), startY = size.height, endY = size.height + fade),
        topLeft = Offset(0f, size.height),
        size = Size(size.width, fade),
    )
}

/**
 * The drags the scrolling player cannot use itself, kept exactly as the body had them before it scrolled. At the top, a pull
 * DOWN still drags the player down and ends exactly as the sheet's own drag does: released, through
 * [BottomSheetState.performFling] with [onDismiss] (so past the bottom threshold it still DISMISSES: stop + clear the queue);
 * cut short, as the sheet's `onDragCancel`. At the bottom, a push UP still opens the queue (`openQueueOnSwipeUp` in AuraPlayer.kt, which a scrolling
 * child no longer lets through). [pressed] and [queueFollows] are state, so the card stays composed while a gesture it carries
 * is still running.
 *
 * Review 2 (row 1196): this object lives in the player, OUTSIDE the sheet's content, because that content leaves composition
 * when the sheet reaches its collapsed rest (BottomSheet.kt: `if (!state.isCollapsed || …)`) — and with it the gesture carrying
 * a drag down, whose fling then never comes (a detached drag node reports no stop). So while the sheet follows such a drag it
 * holds its content ([BottomSheetState.contentHeld]); and whatever ends the gesture — a fling, a touch that goes up without one,
 * the page leaving composition, a new touch — the sheet and the queue are settled here, never left half way.
 */
@Stable
internal class AuraPlayerScrollConnection(
    private val sheet: BottomSheetState,
    private val queue: BottomSheetState,
    private val scope: CoroutineScope,
    private val onDismiss: () -> Unit,
    private val queueMayOpen: () -> Boolean,
) : NestedScrollConnection {
    /** A finger is on the page. */
    var pressed by mutableStateOf(false)
        private set

    /** The queue is following this gesture (from the first leftover push up to the fling that settles it). */
    var queueFollows by mutableStateOf(false)
        private set

    private var sheetFollows = false

    /** The sheet is following this gesture and holds its content for it; [sheetStartedExpanded] is where it started. */
    private var sheetHeld = false
    private var sheetStartedExpanded = false

    /** A new touch: whatever the last gesture left following (its fling never came) is settled first. */
    fun onPress() {
        pressed = true
        settleCutShort()
    }

    /**
     * The finger went up, or the page left composition. A fling normally ends the gesture within a frame or two
     * ([onPreFling]); if none came, the gesture was cut short and is settled here.
     */
    fun onRelease() {
        pressed = false
        scope.launch {
            repeat(3) { withFrameNanos { } }
            if (!pressed) settleCutShort()
        }
    }

    /** The player itself is leaving: nothing may stay held. */
    fun letGo() {
        queueFollows = false
        sheetFollows = false
        releaseSheet()
    }

    private fun holdSheet() {
        if (sheetHeld) return
        sheetHeld = true
        sheetStartedExpanded = sheet.isExpanded
        sheet.contentHeld = true
    }

    private fun releaseSheet() {
        if (!sheetHeld) return
        sheetHeld = false
        sheet.contentHeld = false
    }

    /** A gesture that ended without its fling: the queue settles where it is; the sheet as its own `onDragCancel` does. */
    private fun settleCutShort() {
        if (queueFollows) {
            queueFollows = false
            queue.performFling(0f, null)
        }
        if (sheetHeld) {
            sheetFollows = false
            if (!sheet.holdRestWhileFollowing) {
                sheet.snapTo(sheet.collapsedBound)
            } else if (sheetStartedExpanded) {
                sheet.expandSoft()
            } else {
                sheet.snapToCollapsed()
            }
            releaseSheet()
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (queueFollows) {
            queue.dispatchRawDelta(available.y)
            return available
        }
        if (sheet.isExpanded && available.y < 0) sheetFollows = false
        return if (sheetFollows && available.y < 0) {
            holdSheet()
            sheet.dispatchRawDelta(available.y)
            available
        } else {
            Offset.Zero
        }
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        // Review 3: only a finger hands a drag over. A mouse wheel or a trackpad also arrives as UserInput, but with no press,
        // release or fling to end it, so it would leave the sheet held (or the queue half way): it only scrolls the page, as
        // the body did nothing with it before the page scrolled.
        if (!pressed && !queueFollows && !sheetFollows) return Offset.Zero
        if (available.y < 0f && !sheetFollows && queueMayOpen()) {
            queueFollows = true
            queue.dispatchRawDelta(available.y)
            return available
        }
        if (!sheetFollows) sheetFollows = consumed.y == 0f && available.y > 0
        return if (sheetFollows) {
            holdSheet()
            sheet.dispatchRawDelta(available.y)
            available
        } else {
            Offset.Zero
        }
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (queueFollows) {
            queueFollows = false
            queue.performFling(-available.y, null)
            return available
        }
        if (sheetFollows) {
            // The sheet's own `onDragEnd`: the same fling, the same dismiss, the anchor saved (collapse/expand/dismiss).
            sheet.performFling(-available.y, onDismiss)
            releaseSheet()
            return available
        }
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        sheetFollows = false
        return Velocity.Zero
    }
}

/** Tells [connection] when a finger is on the page; only watches (consumes nothing), so every gesture under it is unchanged. */
internal fun Modifier.auraTrackPagePress(connection: AuraPlayerScrollConnection): Modifier = pointerInput(connection) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        connection.onPress()
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
            } while (event.changes.any { it.pressed })
        } finally {
            connection.onRelease()
        }
    }
}

/**
 * Row 1209 (owner 2026-12-14, tablet / open foldable: «NO ME SALEN LAS LETRAS DEBAJO DE LA PORTADA»): the large-screen player —
 * the split pane and the wide shape with the cover on top of the controls — gets the phone's page (row 1196): it keeps the height
 * of this box, so the cover and the controls sit exactly where they did, and scrolls on into the lyrics card. The header stays
 * above this box (its scroll clips the page). The same rules as the phone's page: the card's lyrics (and their clock) only with a
 * good part of it on screen, the player fully open and the queue at rest; a gesture they carry is never cut; the drags the page
 * cannot use go to the sheet and the queue through [connection].
 */
@Composable
internal fun AuraLyricsCardPage(
    sheet: BottomSheetState,
    queue: BottomSheetState,
    scroll: ScrollState,
    connection: AuraPlayerScrollConnection,
    mediaMetadata: MediaMetadata?,
    positionProvider: () -> Long?,
    peek: LyricsPeek,
    onOpenFullScreen: () -> Unit,
    cardPadding: PaddingValues,
    modifier: Modifier = Modifier,
    page: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier = modifier) {
        val pageHeight = maxHeight
        val revealPx = with(LocalDensity.current) { AURA_LYRICS_CARD_REVEAL.roundToPx() }
        val seen by remember(sheet, queue, scroll, revealPx) {
            derivedStateOf {
                auraLyricsCardSeen(scroll.value, revealPx) && sheet.isExpanded &&
                    queue.isCollapsed && !queue.contentWarm
            }
        }
        val busy by remember(connection, scroll) {
            derivedStateOf { connection.pressed || scroll.isScrollInProgress || connection.queueFollows }
        }
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(seen, busy) {
            held = busy && (seen || held)
        }
        Column(
            modifier = Modifier.fillMaxSize()
                .auraTrackPagePress(connection)
                .nestedScroll(connection)
                .verticalScroll(scroll),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().height(pageHeight),
                content = page,
            )
            AuraPlayerLyricsCard(
                live = seen || held,
                mediaMetadata = mediaMetadata,
                positionProvider = positionProvider,
                peek = peek,
                onOpenFullScreen = onOpenFullScreen,
                modifier = Modifier.padding(cardPadding),
            )
        }
    }
}

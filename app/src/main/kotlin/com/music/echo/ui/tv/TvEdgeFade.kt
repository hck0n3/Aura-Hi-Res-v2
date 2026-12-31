package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.dp

/** Over how much of an edge a row dissolves: the PC's shelves. */
internal val TvEdgeFade = 40.dp

/** The same for a list that moves up: short, so the title of the row on top stays bright. */
internal val TvEdgeFadeUp = 14.dp

/** Room kept around a row for the focused card's pop, which goes a little past the row. */
private val TvEdgeFadeBleed = 30.dp

/** How much each edge dissolves (0 = not at all, 1 = whole): only the side with more to see, growing with what is hidden there. Pure. */
internal fun tvEdgeFades(hiddenBefore: Int, hiddenAfter: Int, fade: Float): Pair<Float, Float> =
    (hiddenBefore / fade).coerceIn(0f, 1f) to (hiddenAfter / fade).coerceIn(0f, 1f)

/** Upwards, a row that starts right at the edge has nothing cut: its title stays bright. */
private fun hiddenBefore(state: LazyListState, across: Boolean): Int =
    if (across && state.firstVisibleItemIndex > 0) Int.MAX_VALUE else state.firstVisibleItemScrollOffset

private fun hiddenAfter(info: LazyListLayoutInfo): Int {
    val last = info.visibleItemsInfo.lastOrNull() ?: return 0
    return if (last.index < info.totalItemsCount - 1) Int.MAX_VALUE else last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
}

/**
 * Owner 2026-12-31: what leaves a TV row dissolves, as on the PC, instead of being cut in a straight line. Read in the draw phase:
 * nothing is redrawn unless the row moves, and a row that fits is drawn as it is.
 */
internal fun Modifier.tvEdgeFade(state: LazyListState, orientation: Orientation = Orientation.Horizontal): Modifier = drawWithContent {
    val across = orientation == Orientation.Horizontal
    dissolveEdges(across, hiddenBefore(state, across), hiddenAfter(state.layoutInfo))
}

/** The same for a column that scrolls up and down. Goes before its `verticalScroll`. */
internal fun Modifier.tvEdgeFade(state: ScrollState): Modifier = drawWithContent {
    dissolveEdges(across = false, hiddenBefore = state.value, hiddenAfter = state.maxValue - state.value)
}

private fun ContentDrawScope.dissolveEdges(across: Boolean, hiddenBefore: Int, hiddenAfter: Int) {
    val fade = (if (across) TvEdgeFade else TvEdgeFadeUp).toPx()
    val (start, end) = tvEdgeFades(hiddenBefore, hiddenAfter, fade)
    if (start == 0f && end == 0f) {
        drawContent()
        return
    }
    val bleed = TvEdgeFadeBleed.toPx()
    val room = if (across) Rect(0f, -bleed, size.width, size.height + bleed) else Rect(-bleed, 0f, size.width + bleed, size.height)
    val length = if (across) size.width else size.height
    drawIntoCanvas { it.saveLayer(room, Paint()) }
    drawContent()
    fun erase(from: Float, to: Float, colors: List<Color>) = drawRect(
        brush = if (across) Brush.horizontalGradient(colors, from, to) else Brush.verticalGradient(colors, from, to),
        topLeft = if (across) Offset(from, room.top) else Offset(room.left, from),
        size = if (across) Size(to - from, room.height) else Size(room.width, to - from),
        blendMode = BlendMode.DstOut,
    )
    if (start > 0f) erase(0f, fade, listOf(Color.Black.copy(alpha = start), Color.Transparent))
    if (end > 0f) erase(length - fade, length, listOf(Color.Transparent, Color.Black.copy(alpha = end)))
    drawIntoCanvas { it.restore() }
}

/** The TV's row of buttons or cards: a [LazyRow] whose ends dissolve ([tvEdgeFade]). */
@Composable
internal fun TvLazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: LazyListScope.() -> Unit,
) = LazyRow(
    modifier = modifier.tvEdgeFade(state),
    state = state,
    horizontalArrangement = horizontalArrangement,
    contentPadding = contentPadding,
    content = content,
)

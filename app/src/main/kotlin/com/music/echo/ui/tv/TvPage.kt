package iad1tya.echo.music.ui.tv

import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.composed
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import iad1tya.echo.music.ui.newui.AuraIcons
import kotlin.math.abs

// The TV pages of the owner's design of 2026-12-26 («Como en la PC», row 2288): glass controls, six whole cards per row, one shelf
// at a time, names written in full. Glass here is two still gradients (AGENTS rule 7: no backdrop is sampled).

/** Six whole cards across the 960 dp design screen: 6 × 132 + 5 × 16 = 960 − 2 × [TvSpacing.Edge]. */
internal val TvLargeCardWidth: Dp = 132.dp
internal val TvLargeCardGap: Dp = 16.dp
internal const val TV_LARGE_CARDS_PER_ROW = 6

/** Room around a row for the focused card's pop, narrower than [TvLargeCardGap] so no neighbour's edge shows in it. */
internal val TvLargeRowInset: Dp = 8.dp

/** A large card's name: two or three lines in the same height, so every card of a row is equally tall. */
internal val TvLargeCardTitleHeight: Dp = 34.dp

/** Whether the shelves and cards inside are the large ones, six whole per row. */
internal val LocalTvLargeCards = staticCompositionLocalOf { false }

/** Focus scrolling that never leaves the focused item cut: nothing while it is whole, else the shortest way, [marginPx] from the edge. */
internal class TvWholeSpec(private val marginPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        size + marginPx * 2 > containerSize -> offset - (containerSize - size).coerceAtLeast(0f) / 2f
        offset < marginPx -> offset - marginPx
        offset + size + marginPx > containerSize -> offset + size + marginPx - containerSize
        else -> 0f
    }
}

/** How visible an item of a list is: whole, it is drawn; cut by an edge, it fades out ([TV_WHOLE_FADE] of its size). Pure, for test. */
internal fun tvWholeAlpha(offset: Int, size: Int, viewportStart: Int, viewportEnd: Int): Float {
    if (size <= 0 || size > viewportEnd - viewportStart) return 1f
    val hidden = maxOf(viewportStart - offset, offset + size - viewportEnd, 0)
    return (1f - hidden / (size * TV_WHOLE_FADE)).coerceIn(0f, 1f)
}

internal const val TV_WHOLE_FADE = 0.2f

/** Draws the row [key] of [state] only while it is whole on screen, read in the layer. */
internal fun Modifier.tvWholeOnly(state: LazyListState, key: Any): Modifier = this.graphicsLayer {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
    alpha = tvWholeAlpha(item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset)
}

/** [tvWholeOnly] for a grid's cell. */
internal fun Modifier.tvWholeOnly(state: LazyGridState, key: Any): Modifier = this.graphicsLayer {
    val info = state.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
    alpha = tvWholeAlpha(item.offset.y, item.size.height, info.viewportStartOffset, info.viewportEndOffset)
}

/** [tvWholeOnly] for a row whose list is not at hand (the shared menus): drawn only while none of its ancestors cuts it. */
internal fun Modifier.tvWholeInView(): Modifier = composed {
    val alpha = remember { mutableFloatStateOf(1f) }
    this
        .onGloballyPositioned {
            val top = it.localToRoot(Offset.Zero).y
            val height = it.localToRoot(Offset(0f, it.size.height.toFloat())).y - top
            val seen = it.boundsInRoot().height
            alpha.floatValue = if (height <= 0f) 1f else (1f - (height - seen - 1f).coerceAtLeast(0f) / (height * TV_WHOLE_FADE)).coerceIn(0f, 1f)
        }
        .graphicsLayer { this.alpha = alpha.floatValue }
}

/** The focus inside asks the list around for the WHOLE of this row, never only for the focused card. */
internal fun Modifier.tvBringWhole(): Modifier = this then TvBringWholeElement

private data object TvBringWholeElement : ModifierNodeElement<TvBringWholeNode>() {
    override fun create() = TvBringWholeNode()
    override fun update(node: TvBringWholeNode) = Unit
    override fun InspectorInfo.inspectableProperties() {
        name = "tvBringWhole"
    }
}

private class TvBringWholeNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        bringIntoView {
            if (isAttached && childCoordinates.isAttached && boundsProvider() != null) {
                Rect(Offset.Zero, requireLayoutCoordinates().size.toSize())
            } else {
                null
            }
        }
    }
}

/**
 * One page of a TV list, as tall as the list: [hero] above, one shelf below it. Moving to another shelf brings its whole page, so
 * no row is ever left half cut; a page fades as it leaves.
 */
@Composable
internal fun LazyItemScope.TvPage(
    state: LazyListState,
    key: Any,
    modifier: Modifier = Modifier,
    hero: @Composable () -> Unit,
    shelf: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillParentMaxSize()
            .tvBringWhole()
            .graphicsLayer {
                val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@graphicsLayer
                alpha = (1f - abs(item.offset) / (item.size * TV_PAGE_FADE)).coerceIn(0f, 1f)
            },
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) { hero() }
        shelf()
        Spacer(Modifier.height(TvPageFoot))
    }
}

/** A page is gone once it has moved this share of its height. */
private const val TV_PAGE_FADE = 0.45f

/** Kept free under a page's shelf: a TV's safe margin. */
internal val TvPageFoot: Dp = 14.dp

/** «There is more this way»: a small glass arrow, down ([list]) or to the right (a row). Never a control. */
@Composable
internal fun TvMoreHint(state: LazyListState, modifier: Modifier = Modifier, down: Boolean = false) {
    val more by remember(state) { derivedStateOf { state.canScrollForward } }
    if (!more) return
    Box(contentAlignment = Alignment.Center, modifier = modifier.size(28.dp).tvGlass(CircleShape)) {
        Icon(
            AuraIcons.ChevronRight,
            contentDescription = null,
            tint = TvColors.OnGround,
            modifier = Modifier.size(18.dp).rotate(if (down) 90f else 0f),
        )
    }
}

/** «Cristal transparente» on the TV: a slanted sheen and a bright edge over whatever is behind, both still. */
internal fun Modifier.tvGlass(shape: Shape, ground: Color = TvGlass.Clear): Modifier = this
    .clip(shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val sheen = Brush.linearGradient(
            0f to TvGlass.SheenTop,
            0.5f to TvGlass.SheenMiddle,
            1f to TvGlass.SheenFoot,
            start = Offset.Zero,
            end = Offset(size.width * 0.5f, size.height),
        )
        val edge = Brush.verticalGradient(listOf(TvGlass.EdgeTop, TvGlass.EdgeFoot))
        val line = Stroke(2.dp.toPx())
        onDrawBehind {
            drawOutline(outline, ground)
            drawOutline(outline, sheen)
            drawOutline(outline, edge, style = line)
        }
    }

/** A name written in full: it gets smaller, down to [min], until it fits its lines and its room. Never more lines than words, so no word is broken in two. */
@Composable
internal fun TvFitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = TvColors.OnGround,
    min: TextUnit = 9.sp,
    lines: Int = 1,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = AnnotatedString(text),
        style = style.copy(lineHeight = 1.12.em, lineBreak = LineBreak.Heading),
        color = color,
        maxLines = lines.coerceAtMost(text.trim().split(' ').size),
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        modifier = modifier,
    )
}

/** The small accent line over a page's title («BUENAS TARDES», «RECIÉN SALIDO», «ESTADO DE ÁNIMO»). */
@Composable
internal fun TvKicker(text: String, modifier: Modifier = Modifier, color: Color = TvColors.Kicker) {
    TvFitText(text.uppercase(), TvType.Kicker, modifier, color)
}

/** A page's tint over its ground, from the top corner: its own colour, read in the draw phase only. */
internal fun Modifier.tvColourPage(ground: () -> Color): Modifier = this.drawWithCache {
    val color = ground()
    val bar = TvTopBarHeight.toPx()
    val full = Size(size.width, size.height + bar)
    val slope = Brush.linearGradient(
        *tvEasedStops(0f, 0.9f, tvShade(color, 0.45f), tvShade(color, 0.86f)).toTypedArray(),
        start = Offset(0f, -bar),
        end = Offset(full.width * 0.8f, size.height),
    )
    val light = Brush.radialGradient(
        *tvEasedStops(0f, 1f, color.copy(alpha = 0.9f), color.copy(alpha = 0f)).toTypedArray(),
        center = Offset(full.width * 0.85f, -bar),
        radius = full.width * 0.7f,
    )
    onDrawBehind {
        drawRect(slope, topLeft = Offset(0f, -bar), size = full)
        drawRect(light, topLeft = Offset(0f, -bar), size = full)
    }
}

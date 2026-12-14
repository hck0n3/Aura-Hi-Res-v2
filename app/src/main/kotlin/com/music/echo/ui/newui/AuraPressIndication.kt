package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Row 1300 (owner 2026-12-14, «Todo lo anterior + listas», effect 2 of 4): cards, buttons and rows sink a little under the
 * finger and spring back. The app's own press feedback ([base], the ripple) stays exactly as it was, and sinks with them.
 * Only a press moves it (never focus: the TV ring is its own). Nothing runs until a finger goes down, and the spring settles
 * by itself.
 *
 * Review of row 1300: the sink is a LAYER the node places its content in ([AuraPressSinkNode]), not a draw of its own. A node
 * that is itself a `DrawModifierNode` is the only one Compose draws (ui 1.13.0 `LayoutNodeDrawScope.draw`: `drawDirect` on it,
 * no walk over its delegates), so the delegated ripple never drew. With a layout delegate, this clickable's own draw nodes —
 * the ripple — are drawn inside that layer (`NodeCoordinator.head`: a layout node's draw belongs to the coordinator it wraps):
 * one picture, ripple and content, sinking together. The layer also carries the clickable's touch handling, so it sinks
 * around the point the finger went down on ([PressInteraction.Press.pressPosition]): that point does not move, and a finger
 * that stays on it never leaves the target (row 825's lesson: a sink must not cancel a tap near an edge).
 *
 * Second review: that point is turned into the pivot INSIDE the layer, against the layer's own size, never against a size
 * remembered from an earlier measure. The indication is created lazily (no caller interaction source: foundation 1.13.0
 * `AbstractClickableNode.initializeIndicationAndInteractionSourceIfNeeded`, called from the down event itself), so on an
 * element's first touch this node is born inside that event, before any measure: the layer it places is laid out before the
 * first frame that scales, and its block reads the press then. A press it never hears (born after the event went out) does
 * not sink at all.
 */
internal class AuraPressIndication(private val base: IndicationNodeFactory) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        AuraPressNode(interactionSource, base.create(interactionSource))

    override fun equals(other: Any?): Boolean = other is AuraPressIndication && other.base == base

    override fun hashCode(): Int = base.hashCode() * 31 + 1300
}

/**
 * Row 1300: [base] with the press sink when [rich] ([LocalAuraRichMotion]); [base] itself otherwise, or when it is not a node
 * factory (nothing to wrap: today's look).
 */
internal fun auraPressIndication(base: Indication, rich: Boolean): Indication =
    if (rich && base is IndicationNodeFactory && base !is AuraPressIndication) AuraPressIndication(base) else base

/**
 * Pure, for test. The scale of a [widthPx] × [heightPx] surface [progress] of the way into a press: it sinks
 * [AuraRichMotionValues.PRESS_SINK_FRACTION] of its size, but never more than [AuraRichMotionValues.PRESS_SINK_MAX_DP] on its
 * long side, so a full-width row moves as little as a card's edge does.
 */
internal fun auraPressScale(widthPx: Float, heightPx: Float, density: Float, progress: Float): Float {
    val longSide = maxOf(widthPx, heightPx)
    if (longSide <= 0f || progress <= 0f) return 1f
    val sink = minOf(AuraRichMotionValues.PRESS_SINK_FRACTION, AuraRichMotionValues.PRESS_SINK_MAX_DP * density / longSide)
    return 1f - sink * progress
}

private class AuraPressNode(
    interactionSource: InteractionSource,
    base: DelegatableNode,
) : DelegatingNode() {
    init {
        delegate(AuraPressSinkNode(interactionSource))
        delegate(base)
    }
}

/** Row 1300: places the clickable's content (its ripple included) in a layer that sinks while a finger is down. */
private class AuraPressSinkNode(private val interactionSource: InteractionSource) : Modifier.Node(), LayoutModifierNode {
    private val progress = Animatable(0f)

    // Where the finger went down, in the content's own pixels: the sink's still point. A key press comes at the content's centre,
    // or at Offset.Zero before any pointer event reached it (foundation 1.13.0 `centerOffset`): the centre then ([auraPressPivot]).
    private var pressAt by mutableStateOf(Offset.Zero)

    private val sink: GraphicsLayerScope.() -> Unit = {
        val s = auraPressScale(size.width, size.height, density, progress.value)
        // Against the layer's own size, read here: right on the first touch too, when no measure came before the press.
        transformOrigin = auraPressPivot(pressAt, IntSize(size.width.roundToInt(), size.height.roundToInt()))
        scaleX = s
        scaleY = s
    }

    override fun onAttach() {
        coroutineScope.launch {
            val presses = mutableListOf<PressInteraction.Press>()
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> presses += interaction
                    is PressInteraction.Release -> presses -= interaction.press
                    is PressInteraction.Cancel -> presses -= interaction.press
                    else -> return@collect
                }
                if (interaction is PressInteraction.Press) pressAt = interaction.pressPosition
                val target = if (presses.isEmpty()) 0f else 1f
                launch { progress.animateTo(target, AuraMotion.press()) }
            }
        }
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.placeWithLayer(0, 0, layerBlock = sink) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = measurable.maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = measurable.maxIntrinsicHeight(width)
}

/**
 * Pure, for test: the sink's still point — where the finger went down, as a fraction of the size. The centre when [size] is
 * empty or the press carries no usable position: [Offset.Zero] is what a key press reports before any pointer event (second
 * review: it used to pivot a keyboard press on the top-left corner).
 */
internal fun auraPressPivot(pressPosition: Offset, size: IntSize): TransformOrigin =
    if (size.width <= 0 || size.height <= 0 || pressPosition == Offset.Zero || !pressPosition.isValid()) {
        TransformOrigin.Center
    } else {
        TransformOrigin(
            (pressPosition.x / size.width).coerceIn(0f, 1f),
            (pressPosition.y / size.height).coerceIn(0f, 1f),
        )
    }

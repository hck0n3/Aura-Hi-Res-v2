package iad1tya.echo.music.ui.newui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/*
 * Row 1032 (review, battery rule 7): BitChord's top blur ([AuraTopFadeBlur]) samples the page it floats over. A «sonando» bars
 * indicator that scrolls up under the strip changes every frame while music plays, and the blur would be redone on each of
 * those frames. The page's list marks itself as the blur's source ([auraTopFadeSource] adds [AuraTopFadeSourceElement]); an
 * animation inside it watches whether it sits under the strip ([auraTopFadeCoverWatch]) and holds still while it does — it is
 * blurred there anyway. Outside a blurred page nothing is found and nothing changes. The check runs on layout position
 * changes only (a scroll), never per frame while the page is still.
 */

private object AuraTopFadeSourceKey

/** Marks the list a top blur samples; [AuraTopFadeCoverNode] finds it and measures against its top. */
internal object AuraTopFadeSourceElement : ModifierNodeElement<AuraTopFadeSourceNode>() {
    override fun create(): AuraTopFadeSourceNode = AuraTopFadeSourceNode()
    override fun update(node: AuraTopFadeSourceNode) = Unit
    override fun hashCode(): Int = AuraTopFadeSourceKey.hashCode()
    override fun equals(other: Any?): Boolean = other === this
}

/** Row 1151 (review): the same mark on a tab with no frosted bar, whose strip covers the status bar and its run only. */
internal object AuraTopFadeSourceNoBarElement : ModifierNodeElement<AuraTopFadeSourceNode>() {
    override fun create(): AuraTopFadeSourceNode = AuraTopFadeSourceNode(noBar = true)
    override fun update(node: AuraTopFadeSourceNode) = Unit
    override fun hashCode(): Int = AuraTopFadeSourceKey.hashCode() + 1
    override fun equals(other: Any?): Boolean = other === this
}

internal class AuraTopFadeSourceNode(
    /** Row 1151 (review): the strip over this list has no bar in it ([AuraTopFadeBlur]'s `noBar`). */
    val noBar: Boolean = false,
) : Modifier.Node(), TraversableNode, LayoutAwareModifierNode {
    override val traverseKey: Any get() = AuraTopFadeSourceKey

    /** The list's own coordinates, read live when a watched animation moves. */
    var coordinates: LayoutCoordinates? = null
        private set

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }
}

/**
 * Calls [onCovered] with true when this element's top is under the top blur's strip (status bar + bar + its run; row 1151: the
 * status bar and its run alone on a tab with no bar), false when it
 * leaves it or is not on a blurred page. Called only when the answer flips.
 */
internal fun Modifier.auraTopFadeCoverWatch(onCovered: (Boolean) -> Unit): Modifier =
    this.then(AuraTopFadeCoverElement(onCovered))

private class AuraTopFadeCoverElement(val onCovered: (Boolean) -> Unit) : ModifierNodeElement<AuraTopFadeCoverNode>() {
    override fun create(): AuraTopFadeCoverNode = AuraTopFadeCoverNode(onCovered)
    override fun update(node: AuraTopFadeCoverNode) {
        node.onCovered = onCovered
    }
    override fun hashCode(): Int = onCovered.hashCode()
    override fun equals(other: Any?): Boolean = other is AuraTopFadeCoverElement && other.onCovered === onCovered
}

private class AuraTopFadeCoverNode(
    var onCovered: (Boolean) -> Unit,
) : Modifier.Node(), GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var covered = false

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val sourceNode = findNearestAncestor(AuraTopFadeSourceKey) as? AuraTopFadeSourceNode
        val source = sourceNode?.coordinates
        val now = if (source == null || !source.isAttached || !coordinates.isAttached) {
            false
        } else {
            val view = currentValueOf(LocalView)
            val statusTop = ViewCompat.getRootWindowInsets(view)
                ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top ?: 0
            val strip = statusTop + with(currentValueOf(LocalDensity)) {
                (if (sourceNode?.noBar == true) FadeRun else AuraTopBarContentHeight + FadeRun).toPx()
            }
            source.localPositionOf(coordinates, Offset.Zero).y < strip
        }
        if (now != covered) {
            covered = now
            onCovered(now)
        }
    }

    override fun onDetach() {
        covered = false
    }
}

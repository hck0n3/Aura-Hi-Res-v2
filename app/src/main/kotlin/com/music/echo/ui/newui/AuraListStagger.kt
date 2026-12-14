package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Row 1302 (owner 2026-12-14, «Todo lo anterior + listas», effect 3 of 4): when a page opens, its rows and tiles come in one
 * after the other. Decoration over a page that is already there, never a wait: every row is composed, measured and placed on
 * its first frame; only the first [AuraRichMotionValues.STAGGER_MAX_ITEMS] of the FIRST batch that comes in (cached rows on the
 * first frame, or the songs when they arrive) fade and rise into place, [AuraRichMotionValues.STAGGER_STEP_MS] apart. Rows that
 * come in later (scrolling, the next page of a list, coming back with Atrás) are simply there. Nothing runs once they have
 * settled.
 */
@Stable
internal class AuraStaggerScope(
    private val played: MutableState<Boolean>,
    private val frames: CoroutineScope,
) {
    private var next = 0
    private var closing = false

    /** The place of a row that comes in now in the entrance, or -1 when the entrance is over (or full). */
    fun claim(): Int {
        if (played.value) return -1
        if (!closing) {
            closing = true
            // The batch is what comes in with the first row and on the next frame; then the entrance is over for this page.
            frames.launch {
                withFrameNanos { }
                withFrameNanos { }
                played.value = true
            }
        }
        val order = next++
        return auraStaggerOrder(order)
    }
}

/** Pure, for test: a row's place in the entrance, or -1 past [AuraRichMotionValues.STAGGER_MAX_ITEMS]. */
internal fun auraStaggerOrder(claimed: Int): Int = if (claimed in 0 until AuraRichMotionValues.STAGGER_MAX_ITEMS) claimed else -1

/** Pure, for test: how long the row at [order] waits before it comes in. */
internal fun auraStaggerDelayMs(order: Int): Long = order.coerceAtLeast(0) * AuraRichMotionValues.STAGGER_STEP_MS

/** Row 1302: the page's entrance; null = none (the rich motion is off, or this is not a page that has one). */
internal val LocalAuraStagger = staticCompositionLocalOf<AuraStaggerScope?> { null }

/** Row 1302: once per page (its back-stack entry), so coming back to it never plays the entrance again. */
@Composable
internal fun rememberAuraStagger(enabled: Boolean): AuraStaggerScope? {
    val played = rememberSaveable { mutableStateOf(false) }
    val frames = rememberCoroutineScope()
    val scope = remember(played, frames) { AuraStaggerScope(played, frames) }
    // Review of row 1302: a page shown without the entrance (the switch off: battery saver, «Quitar animaciones», lean mode)
    // has had its entrance — the switch coming on later (the saver ends, Atrás back to it) never flashes its rows away.
    if (!enabled && !played.value) SideEffect { played.value = true }
    return scope.takeIf { enabled }
}

/** Row 1302: on a row or a tile; a no-op outside a page with an entrance. */
@Composable
internal fun Modifier.auraStaggerIn(): Modifier {
    val scope = LocalAuraStagger.current ?: return this
    return this.then(AuraStaggerElement(scope))
}

private data class AuraStaggerElement(val scope: AuraStaggerScope) : ModifierNodeElement<AuraStaggerNode>() {
    override fun create() = AuraStaggerNode(scope)

    override fun update(node: AuraStaggerNode) {
        node.scope = scope
    }
}

private class AuraStaggerNode(var scope: AuraStaggerScope) : Modifier.Node(), LayoutModifierNode {
    /** Null = not part of the entrance: placed as it always was, without a layer. */
    private var progress: MutableFloatState? = null

    // A node asks for its place once in its life: a lazy list reusing it, or a row coming back on screen, never replays.
    private var claimed = false

    // It left in the middle of its entrance and was settled: placed without the layer again when it comes back.
    private var settled = false

    override fun onAttach() {
        if (claimed) {
            if (settled) {
                settled = false
                invalidateMeasurement()
            }
            return
        }
        claimed = true
        val order = scope.claim()
        if (order < 0) return
        val anim = mutableFloatStateOf(0f)
        progress = anim
        coroutineScope.launch {
            delay(auraStaggerDelayMs(order))
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = AuraRichMotionValues.STAGGER_STIFFNESS),
            ) { value, _ -> anim.floatValue = value }
        }
    }

    // Review of row 1302: a row that leaves in the middle of its entrance (a fling, the lazy list taking its node back) has its
    // coroutine cancelled; it ends where the entrance would have — fully shown — never frozen invisible or half faded.
    override fun onDetach() = settle()

    override fun onReset() = settle()

    private fun settle() {
        val anim = progress ?: return
        anim.floatValue = 1f
        progress = null
        settled = true
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        val anim = progress
        val rise = AuraRichMotionValues.STAGGER_RISE_DP * density
        return layout(placeable.width, placeable.height) {
            if (anim == null) {
                placeable.place(0, 0)
            } else {
                // Read in the layer block: each frame of the entrance updates the layer only (no measure, no recomposition).
                placeable.placeWithLayer(0, 0) {
                    val p = anim.value
                    alpha = p
                    translationY = (1f - p) * rise
                }
            }
        }
    }
}

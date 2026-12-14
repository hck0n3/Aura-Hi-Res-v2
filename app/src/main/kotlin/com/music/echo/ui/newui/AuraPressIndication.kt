package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.launch

/**
 * Row 1300 (owner 2026-12-14, «Todo lo anterior + listas», effect 2 of 4): cards, buttons and rows sink a little under the
 * finger and spring back. The app's own press feedback ([base], the ripple) stays exactly as it was and this only scales
 * what it draws, IN THE DRAW PHASE: the touch target never shrinks under a still finger (row 825's lesson). Only a press
 * moves it (never focus: the TV ring is its own). Nothing runs until a finger goes down, and the spring settles by itself.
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
    private val interactionSource: InteractionSource,
    base: DelegatableNode,
) : DelegatingNode(), DrawModifierNode {
    private val progress = Animatable(0f)

    init {
        delegate(base)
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
                val target = if (presses.isEmpty()) 0f else 1f
                launch { progress.animateTo(target, AuraMotion.press()) { invalidateDraw() } }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = auraPressScale(size.width, size.height, density, progress.value)
        if (s == 1f) drawContent() else scale(s) { this@draw.drawContent() }
    }
}

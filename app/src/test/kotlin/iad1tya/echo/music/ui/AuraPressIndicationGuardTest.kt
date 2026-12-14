package iad1tya.echo.music.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.IntSize
import iad1tya.echo.music.ui.newui.AuraPressIndication
import iad1tya.echo.music.ui.newui.auraPressIndication
import iad1tya.echo.music.ui.newui.auraPressPivot
import iad1tya.echo.music.ui.newui.auraPressScale
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1300 (owner 2026-12-14): cards, buttons and rows sink a little under the finger and spring back — around the finger, so a
 * tap near an edge is never cancelled (row 825), with the ripple sinking with them; on the browsing pages only (not Ajustes, the equalizer, the bars or the player); only with the
 * rich motion (row 1298's switch), today's ripple otherwise.
 */
class AuraPressIndicationGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val ripple = object : IndicationNodeFactory {
        override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
        override fun equals(other: Any?): Boolean = other === this
        override fun hashCode(): Int = 7
    }

    @Test
    fun `a card sinks 4 percent and a wide row at most 6 dp`() {
        assertEquals(1f, auraPressScale(300f, 300f, 2f, 0f), 0f)
        // A 150 dp card at density 2: 4 % (6 dp is exactly 4 % of 150 dp).
        assertEquals(0.96f, auraPressScale(300f, 300f, 2f, 1f), 1e-4f)
        // A 150 × 180 dp card: its long side caps it at 6 dp.
        assertEquals(1f - 12f / 360f, auraPressScale(300f, 360f, 2f, 1f), 1e-4f)
        // A 100 dp button: 4 %.
        assertEquals(0.96f, auraPressScale(200f, 200f, 2f, 1f), 1e-4f)
        // A 400 dp row: 6 dp of 400 = 1.5 %.
        assertEquals(1f - 6f / 400f, auraPressScale(800f, 128f, 2f, 1f), 1e-4f)
        // Half way into the press: half the sink.
        assertEquals(0.98f, auraPressScale(200f, 200f, 2f, 0.5f), 1e-4f)
        assertEquals(1f, auraPressScale(0f, 0f, 2f, 1f), 0f)
    }

    @Test
    fun `the ripple is kept as it is without the rich motion`() {
        assertSame(ripple, auraPressIndication(ripple, rich = false))
        val wrapped = auraPressIndication(ripple, rich = true)
        assertTrue(wrapped is AuraPressIndication)
        assertSame("never wrapped twice", wrapped, auraPressIndication(wrapped, rich = true))
        assertEquals(wrapped, auraPressIndication(ripple, rich = true))
    }

    @Test
    fun `the sink follows presses only and wraps the ripple`() {
        val press = main("ui/newui/AuraPressIndication.kt")
        assertTrue(press.contains("is PressInteraction.Press -> presses += interaction"))
        assertFalse("focus is the TV ring's", press.contains("FocusInteraction"))
        assertTrue(press.contains("delegate(base)"))
        assertTrue(press.contains("progress.animateTo(target, AuraMotion.press())"))
    }

    @Test
    fun `the ripple is still drawn - review of row 1300`() {
        // ui 1.13.0 LayoutNodeDrawScope.draw: a node that IS a DrawModifierNode is drawn alone, its delegates never are. The
        // press node must not be one, or the delegated ripple disappears (the first version did exactly that).
        val node = AuraPressIndication(ripple).create(MutableInteractionSource())
        assertTrue(node is DelegatingNode)
        assertFalse("the ripple delegate would never draw", node is DrawModifierNode)
        assertFalse("its sink is a delegate, not the node itself", node is LayoutModifierNode)
        val press = main("ui/newui/AuraPressIndication.kt")
        val pressNode = press.substringAfter("private class AuraPressNode(").substringBefore("\n}\n")
        assertTrue(pressNode.contains(") : DelegatingNode() {"))
        assertFalse(pressNode.contains("DrawModifierNode") || pressNode.contains("fun ContentDrawScope.draw()"))
        assertTrue(pressNode.contains("delegate(AuraPressSinkNode(interactionSource))\n        delegate(base)"))
        // The sink is a layer the content — the ripple included — is placed in, never a draw of its own.
        val sink = press.substringAfter("private class AuraPressSinkNode(").substringBefore("\n}\n")
        assertTrue(sink.contains(": Modifier.Node(), LayoutModifierNode {"))
        assertTrue(sink.contains("placeable.placeWithLayer(0, 0, layerBlock = sink)"))
        assertFalse(sink.contains("DrawModifierNode"))
        assertFalse("no draw-phase copy of the content", press.contains("drawContent()"))
    }

    @Test
    fun `it sinks around the finger, so a tap near an edge is never cancelled - row 825`() {
        assertEquals(TransformOrigin(0.25f, 0.5f), auraPressPivot(Offset(50f, 100f), IntSize(200, 200)))
        assertEquals("an edge stays an edge", TransformOrigin(1f, 0f), auraPressPivot(Offset(200f, 0f), IntSize(200, 200)))
        assertEquals("clamped", TransformOrigin(0f, 1f), auraPressPivot(Offset(-5f, 250f), IntSize(200, 200)))
        assertEquals("not measured yet: the centre", TransformOrigin.Center, auraPressPivot(Offset(50f, 50f), IntSize.Zero))
        val sink = main("ui/newui/AuraPressIndication.kt").substringAfter("private class AuraPressSinkNode(").substringBefore("\n}\n")
        // Second review: the press is kept as it came and turned into the pivot inside the layer, against the layer's own size —
        // never against a size from an earlier measure (on an element's first touch the node is born in the down event, unmeasured).
        assertTrue(sink.contains("if (interaction is PressInteraction.Press) pressAt = interaction.pressPosition"))
        assertTrue(sink.contains("transformOrigin = auraPressPivot(pressAt, IntSize(size.width.roundToInt(), size.height.roundToInt()))"))
        assertFalse("no size remembered from a measure", sink.contains("measured"))
    }

    @Test
    fun `a key press sinks around the centre, never the top-left corner`() {
        // foundation 1.13.0: a key press is PressInteraction.Press(centerOffset), Offset.Zero before any pointer event.
        assertEquals(TransformOrigin.Center, auraPressPivot(Offset.Zero, IntSize(200, 120)))
        assertEquals("after a pointer event: the centre itself", TransformOrigin.Center, auraPressPivot(Offset(100f, 60f), IntSize(200, 120)))
        assertEquals(TransformOrigin.Center, auraPressPivot(Offset.Unspecified, IntSize(200, 120)))
        assertEquals("a finger near the corner keeps its corner", TransformOrigin(0.01f, 0.025f), auraPressPivot(Offset(2f, 3f), IntSize(200, 120)))
    }

    @Test
    fun `only the browsing pages provide it, from the one switch`() {
        val hero = main("ui/newui/AuraSharedTransition.kt").substringAfter("fun ProvideNavSharedTransition(").substringBefore("\n}\n")
        assertTrue(hero.contains("val rich = LocalAuraRichMotion.current"))
        assertTrue(hero.contains("LocalIndication provides indication,"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        for (route in listOf("composable(\"settings\") {", "composable(\"settings/equalizer\") {", "composable(Screens.Search.route) {")) {
            val block = nav.substringAfter(route).substringBefore("    composable(")
            assertFalse(route, block.contains("ProvideNavSharedTransition"))
        }
        // The bottom bar and the player are not inside the NavHost; nothing else in the app provides LocalIndication.
        assertFalse(main("ui/newui/AuraShell.kt").contains("LocalIndication provides"))
        assertFalse(main("MainActivity.kt").contains("LocalIndication provides"))
    }
}

package iad1tya.echo.music.ui

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import iad1tya.echo.music.ui.newui.AuraPressIndication
import iad1tya.echo.music.ui.newui.auraPressIndication
import iad1tya.echo.music.ui.newui.auraPressScale
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1300 (owner 2026-12-14): cards, buttons and rows sink a little under the finger and spring back — drawn only, never
 * the touch target (row 825); on the browsing pages only (not Ajustes, the equalizer, the bars or the player); only with the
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
    fun `the sink is drawn, follows presses only and wraps the ripple`() {
        val press = main("ui/newui/AuraPressIndication.kt")
        assertTrue(press.contains("if (s == 1f) drawContent() else scale(s) { this@draw.drawContent() }"))
        assertFalse("never the layout or a layer that moves the touch target", press.contains("graphicsLayer") || press.contains("LayoutModifierNode"))
        assertTrue(press.contains("is PressInteraction.Press -> presses += interaction"))
        assertFalse("focus is the TV ring's", press.contains("FocusInteraction"))
        assertTrue(press.contains("delegate(base)"))
        assertTrue(press.contains("progress.animateTo(target, AuraMotion.press())"))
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

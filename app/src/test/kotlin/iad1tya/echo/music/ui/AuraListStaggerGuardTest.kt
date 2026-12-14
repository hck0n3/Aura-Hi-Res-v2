package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraRichMotionValues
import iad1tya.echo.music.ui.newui.auraStaggerDelayMs
import iad1tya.echo.music.ui.newui.auraStaggerOrder
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1302 (owner 2026-12-14): rows and tiles come in one after the other when a page opens — decoration over a page that is
 * already drawn, never a wait; the first batch only, eight rows at most, once per page; never on Inicio or Buscar; only with
 * the rich motion (row 1298's switch).
 */
class AuraListStaggerGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `eight rows at most, 30 ms apart`() {
        assertEquals(8, AuraRichMotionValues.STAGGER_MAX_ITEMS)
        assertEquals(0, auraStaggerOrder(0))
        assertEquals(7, auraStaggerOrder(7))
        assertEquals(-1, auraStaggerOrder(8))
        assertEquals(0L, auraStaggerDelayMs(0))
        assertEquals(30L, auraStaggerDelayMs(1))
        assertEquals(210L, auraStaggerDelayMs(7))
        assertEquals("the whole entrance starts within a quarter of a second", true, auraStaggerDelayMs(AuraRichMotionValues.STAGGER_MAX_ITEMS - 1) < 250L)
    }

    @Test
    fun `every row is placed at once and only its layer moves`() {
        val stagger = main("ui/newui/AuraListStagger.kt")
        assertTrue(stagger.contains("placeable.place(0, 0)"))
        assertTrue(stagger.contains("placeable.placeWithLayer(0, 0) {\n                    val p = anim.value"))
        assertFalse("never a delay before the row is composed or measured", stagger.contains("LaunchedEffect"))
        // Once per page (its back-stack entry), and only the batch that comes in with the first row.
        assertTrue(stagger.contains("val played = rememberSaveable { mutableStateOf(false) }"))
        assertTrue(stagger.contains("if (played.value) return -1"))
        assertTrue(stagger.contains("withFrameNanos { }\n                withFrameNanos { }\n                played.value = true"))
    }

    @Test
    fun `a row that leaves mid-entrance ends shown and never replays - review of row 1302`() {
        val stagger = main("ui/newui/AuraListStagger.kt")
        val node = stagger.substringAfter("private class AuraStaggerNode(").substringBefore("\n}\n")
        // Reused or reattached: it never asks for a place again.
        assertTrue(node.contains("if (claimed) {"))
        assertTrue(node.indexOf("claimed = true") in 0 until node.indexOf("val order = scope.claim()"))
        // Detached or reset in the middle: settled fully shown and placed without the layer when it comes back.
        assertTrue(node.contains("override fun onDetach() = settle()"))
        assertTrue(node.contains("override fun onReset() = settle()"))
        assertTrue(node.contains("anim.floatValue = 1f\n        progress = null\n        settled = true"))
        assertTrue(node.contains("settled = false\n                invalidateMeasurement()"))
    }

    @Test
    fun `a page shown without the entrance never plays it later - review of row 1302`() {
        val stagger = main("ui/newui/AuraListStagger.kt")
        val remembered = stagger.substringAfter("internal fun rememberAuraStagger(").substringBefore("\n}\n")
        assertTrue(remembered.contains("if (!enabled && !played.value) SideEffect { played.value = true }"))
        assertTrue(remembered.contains("return scope.takeIf { enabled }"))
    }

    @Test
    fun `the browsing pages have it, Inicio and Buscar do not`() {
        val hero = main("ui/newui/AuraSharedTransition.kt").substringAfter("fun ProvideNavSharedTransition(").substringBefore("\n}\n")
        assertTrue(hero.contains("val entrance = rememberAuraStagger(enabled = rich && stagger)"))
        assertTrue(hero.contains("LocalAuraStagger provides entrance,"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        val home = nav.substringAfter("composable(Screens.Home.route) {").substringBefore("    composable(")
        assertTrue(home.contains("ProvideNavSharedTransition(sharedTransitionScope, this, stagger = false) {"))
        val search = nav.substringAfter("composable(Screens.Search.route) {").substringBefore("    composable(")
        assertFalse(search.contains("ProvideNavSharedTransition"))
    }

    @Test
    fun `rows and cards take part, a nested row never twice`() {
        val content = main("ui/newui/AuraContent.kt")
        val songRow = content.substringAfter("fun AuraSongRow(").substringBefore("fun AuraSongPages(")
        assertEquals(1, songRow.split("auraStaggerIn()").size - 1)
        val albumRow = content.substringAfter("fun AuraAlbumTrackRow(").substringBefore("\n}\n")
        assertEquals(2, albumRow.split("modifier = modifier.auraStaggerIn(),").size - 1)
        assertTrue(content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n").contains("modifier = modifier.auraStaggerIn()"))
        assertFalse("BitChord's row is drawn inside the two above", main("ui/newui/AuraBitChordRelease.kt").contains("auraStaggerIn"))
    }
}

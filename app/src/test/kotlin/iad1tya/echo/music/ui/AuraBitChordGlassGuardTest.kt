package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1023 — owner 2026-12-09: «todo donde Aura tenga efecto cristal va a ser reemplazado por el estilo del cristal de
 * BitChord» and «las dos barras, la del mini reproductor y la de abajo, como las de BitChord con las opciones de Aura».
 *
 * Pinned as source text: the glass is BitChord's FIXED tint in the new design only (not TV / car, not a custom «Fondo»), the
 * full-screen player keeps its cover glass (windows switch only while it is closed), the haze is sampled at reduced scale,
 * the new bars keep Aura's tabs, callbacks, log codes, row-825 nearest-cell routing, TalkBack roles and the band height
 * MainActivity measures, the selection pill's frame loop stops at rest, the mini keeps its video thumbnail, its row-939
 * offset/clip pairing and its touch gates, and the previous design's code paths are still there.
 */
class AuraBitChordGlassGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the fixed glass is BitChord's, only in the new design, and the player keeps its cover glass`() {
        val fixed = main("ui/newui/AuraFixedGlass.kt")
        assertTrue(fixed.contains("val Tint = Color(0xFF121212)"))
        assertTrue(fixed.contains("val Container = Color(0xFF0D0D0F)"))
        assertTrue(fixed.contains("val WindowFill = Color(0xFF1C1C1E)"))
        assertTrue("menus and sheets of the open player keep their look", fixed.contains("val windowsOn: Boolean\n        get() = on && !AuraCoverFocus.playerExpanded"))
        // Battery: the haze is sampled at a third of the resolution, the liquid glass is recorded at the reduced scale.
        assertTrue(fixed.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)"))
        assertTrue(fixed.contains("const val HAZE_INPUT_SCALE = 0.33f"))
        assertTrue(fixed.contains("backdropScale = scale,"))
        assertTrue("API < 31 keeps the haze / plate fallback", fixed.contains("if (!isGlassSupported()) return this"))

        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("SideEffect { AuraFixedGlass.on = flatNewDesign && customRoles.surface == null }"))
        // The player reads CoverGlassTint / WindowGlassTint directly: those still follow the cover.
        val coverGlass = palette.substringAfter("val CoverGlassTint").substringBefore("\n    val ")
        assertFalse(coverGlass.contains("AuraFixedGlass"))

        val glass = main("ui/newui/AuraGlass.kt")
        assertTrue(glass.contains("get() = if (AuraFixedGlass.on) AuraFixedGlass.Container else AuraPalette.CoverGlassTint ?: AuraPalette.GroundRaised"))
        assertTrue(glass.contains("if (AuraFixedGlass.on) return auraFixedHazeStyle()"))
        assertTrue(main("ui/component/GlassEffect.kt").contains("(if (AuraFixedGlass.on) AuraFixedGlass.Tint else AuraPalette.CoverGlassTint) ?: Color.Black"))
    }

    @Test
    fun `the new bars route only in the new design and the previous bars are still there`() {
        val shell = main("ui/newui/AuraShell.kt")
        val bar = shell.substringAfter("fun AuraNavigationBar(").substringBefore("private fun AuraNavIndicator(")
        assertTrue(bar.contains("if (AuraFixedGlass.on) {\n        AuraNewDesignNavigationBar("))
        assertTrue("the previous bar is intact below the branch", bar.contains("liquidPill.animateToValue(selectedIndex.toFloat())"))
        val capsule = shell.substringAfter("fun AuraWideNavCapsule(")
        assertTrue(capsule.contains("if (AuraFixedGlass.on) {\n        AuraNewDesignWideCapsule(items, isSelected, onItemClick, modifier, glassPaused)"))
        assertTrue(capsule.contains("liquidGlassInteractive("))
    }

    @Test
    fun `the new bottom bar keeps Aura's tabs, callbacks, routing, accessibility and height`() {
        val bars = main("ui/newui/AuraNewDesignBars.kt")
        val bar = bars.substringAfter("internal fun AuraNewDesignNavigationBar(").substringBefore("internal fun RowScope.AuraNewDesignTab(")
        assertTrue("MainActivity measures this band", bar.contains(".height(AuraNavBarHeight)"))
        assertTrue(bar.contains("Spacer(Modifier.height(bottomInset))"))
        assertTrue("row 825", bar.contains("auraNavCellAt(up.position.x - rowStart, cells)"))
        assertTrue(bar.contains("if (down.isConsumed || up.isConsumed) return@awaitEachGesture"))
        assertTrue(bar.contains("latestOnItemClick(screen, latestIsSelected(screen))"))
        assertTrue("log codes", bar.contains("onClick = { auraNavTap(screen); onItemClick(screen, selected) },"))
        assertTrue("Ajustes", bar.contains("onClick = onSettingsClick,"))
        assertTrue("row 939: tint while sliding with the sheet", bar.contains("Modifier.background(shellGlassTint)"))
        assertTrue("drag across the tabs ticks", bar.contains("haptics.performHapticFeedback("))
        val tab = bars.substringAfter("internal fun RowScope.AuraNewDesignTab(")
        assertTrue(tab.contains("role = Role.Tab"))
        assertTrue(tab.contains("this.selected = selected"))
        assertTrue(tab.contains("text = label"))
        assertTrue("the click sits outside the clip (row 825)", tab.indexOf(".clickable(") < tab.indexOf(".clip(AuraShapes.Pill)"))
    }

    @Test
    fun `the selection pill runs a frame loop only while it moves`() {
        val pill = main("ui/newui/AuraGlassSelectionPill.kt")
        assertTrue(pill.contains("if (!tick(dt, now / 1e9)) break"))
        assertTrue(pill.contains("if (running) return"))
        assertTrue(pill.contains("return !settled"))
    }

    @Test
    fun `the mini keeps its video thumbnail, its gestures and its pairing`() {
        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("private fun Modifier.pointerInputSwipe(")
        assertTrue(mini.contains("val wideVideoThumb = newDesignOn && !isTvOrCar && videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface"))
        assertEquals(2, mini.split(".offset { IntOffset(offsetX.value.roundToInt(), 0) }\n                .clip(pillShape)").size - 1)
        assertTrue("no hit target on the expanded sheet's strip (row 372)", mini.contains(".auraPressObserver(enabled = gesturesEnabled && glassLive)"))
        assertTrue(mini.contains("Modifier.auraFixedHaze(pillHazeState, auraFixedHazeStyle(thin = true))"))
        assertTrue("previous design untouched", mini.contains("else -> Modifier.border(1.dp, AuraPalette.SurfaceLine, pillShape)"))
        assertTrue(mini.contains("else Modifier.padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),"))
        val observer = main("ui/newui/AuraNewDesignBars.kt").substringAfter("internal fun Modifier.auraPressObserver(")
            .substringBefore("\n}\n")
        assertTrue("observes, never consumes", observer.contains("PointerEventPass.Initial"))
        assertFalse(observer.contains("consume()"))
    }
}

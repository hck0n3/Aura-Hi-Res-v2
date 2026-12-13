package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1027 — owner 2026-12-09: «el mini reproductor y la barra de abajo exactamente igual al de BitChord, clonarlo hasta con
 * sus mismos iconos y comportamiento».
 *
 * Pinned as source text: the new design's tabs draw BitChord's glyphs (Aura's tabs, Escuchar juntos on Material's Rounded
 * Groups); the glass bar folds on BitChord's OnScrollDown rule (50 dp in one direction, nothing consumed, a flip per threshold
 * and never per frame) only where it is allowed (new design phone with the bar shown, Buscar included since row 1051; not
 * wide, TV or car);
 * the scroll reaches it from the pages' container only; the player sheet's rest follows the fold through the new design's
 * branch alone and holds its progress only there; the folded row takes touches on its two side strips only (row 825's rule)
 * so the middle stays the mini's; the folded mini drops its skip buttons and keeps every other button with its first-tap and
 * TV focus; and the previous design's paths are untouched.
 */
class AuraBitChordBarsFoldGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the new design's tabs draw BitChord's glyphs and keep Aura's tabs and log codes`() {
        val icons = main("ui/newui/AuraBitChordBarIcons.kt")
        assertTrue(icons.contains("Screens.Home -> AuraBitChordBarIcons.Home"))
        assertTrue(icons.contains("Screens.Novedades -> AuraBitChordBarIcons.Explore"))
        assertTrue(icons.contains("Screens.Radio -> AuraIcons.Radio"))
        assertTrue(icons.contains("Screens.Library -> AuraBitChordBarIcons.Library"))
        assertTrue(icons.contains("Screens.Search -> AuraBitChordBarIcons.Search"))
        assertTrue(icons.contains("Screens.ListenTogether -> Icons.Rounded.Groups"))
        assertTrue(icons.contains("Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0)"))
        val bars = main("ui/newui/AuraNewDesignBars.kt")
        assertFalse("the new design's bar and capsule no longer draw the previous glyphs", bars.contains("icon = auraNavIcon(screen)"))
        assertEquals(2, Regex("""icon = auraNewDesignNavIcon\(screen\),""").findAll(bars).count())
        // The previous design keeps its own glyphs.
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("internal fun auraNavIcon(screen: Screens): ImageVector = when (screen) {"))
        // The folded circles log the same codes as the tabs.
        val folded = bars.substringAfter("private fun AuraNewDesignFoldedBar(").substringBefore("private fun RowScope.AuraFoldSide(")
        assertTrue(folded.contains("auraNavTap(inlineTab)"))
        assertTrue(folded.contains("auraNavTap(searchTab)"))
        assertTrue(folded.contains("onItemClick(inlineTab, isSelected(inlineTab))"))
        assertTrue(folded.contains("onItemClick(searchTab, isSelected(searchTab))"))
    }

    @Test
    fun `the fold follows BitChord's scroll rule, consumes nothing and flips at most once per threshold`() {
        val fold = main("ui/newui/AuraNavFold.kt")
        assertTrue(fold.contains("internal val AURA_NAV_FOLD_THRESHOLD: Dp = 50.dp"))
        val conn = fold.substringAfter("class AuraNavFoldScrollConnection(").substringBefore("\n}\n")
        assertFalse("nothing is consumed: the page scrolls as before", conn.contains("return available"))
        assertEquals(2, Regex("""return Offset\.Zero""").findAll(conn).count())
        assertTrue("not allowed, or no glass bar: it only resets", conn.contains("if (!AuraNavFold.allowed || !AuraNavFold.glassBar) {"))
        assertTrue(conn.contains("if ((accumulated > 0f && delta < 0f) || (accumulated < 0f && delta > 0f)) delta else accumulated + delta"))
        assertTrue(conn.contains("AuraNavFold.accumulated <= -thresholdPx && !AuraNavFold.inline"))
        assertTrue(conn.contains("AuraNavFold.accumulated >= thresholdPx && AuraNavFold.inline"))
        // The accumulator is a plain field (no recomposition per scroll frame); only `inline` is snapshot state.
        assertTrue(fold.contains("internal var accumulated = 0f"))
        assertTrue(fold.contains("val folded: Boolean get() = inline && allowed && glassBar"))
        assertEquals("a disallowed bar, or one without glass, is expanded", 2, Regex("""if \(!value\) expand\(\)""").findAll(fold).count())
        assertTrue(fold.contains("private var glassBarState by mutableStateOf(false)"))
    }

    @Test
    fun `MainActivity allows the fold on the new design's phone bar, Buscar included, from the pages only`() {
        val main = main("MainActivity.kt")
        // Row 1051 (owner 2026-12-09: «su comportamiento en todas las pantallas es igual que la de BitChord»): BitChord's bar
        // folds on every page, so Buscar and its results fold too.
        assertTrue(main.contains("val navFoldAllowed = newDesignPhone && !auraWideBottom && !tvShell && navBarShown &&\n                    maxWidth >= iad1tya.echo.music.ui.newui.AURA_NAV_FOLD_MIN_WIDTH"))
        assertFalse(main.substringAfter("val navFoldAllowed =").substringBefore("\n                val ").contains("inAuraSearchRoute"))
        // Review 4: the folded mini's play box is never squeezed — the narrowest window the bar folds in holds both folded sides,
        // the pill's start padding, the 16:9 video cover at 48 dp (row 1045's 64 dp mini), the Cast glyph, the 48 dp play box and
        // three 8 dp gaps.
        val needed = 2 * (28f + 48f + 14f) + 12f + 48f * 16f / 9f + 18f + 48f + 3 * 8f
        val minWidth = Regex("""internal val AURA_NAV_FOLD_MIN_WIDTH: Dp = (\d+)\.dp""").find(main("ui/newui/AuraNavFold.kt"))!!.groupValues[1].toFloat()
        assertTrue("$minWidth < $needed", minWidth >= needed)
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("internal val AURA_MINI_TALL_ART: Dp = 48.dp"))
        assertTrue(shell.contains("foldedAccessory -> 8.dp"))
        assertTrue(shell.contains("start = 12.dp,\n                            end = if (foldedAccessory) 0.dp else 8.dp,"))
        assertTrue(shell.contains("end = if (foldedAccessory) 0.dp else 8.dp,"))
        assertTrue(shell.contains("size = 18.dp,\n                    tint = AuraPalette.Teal,"))
        assertTrue(main.contains("iad1tya.echo.music.ui.newui.AuraNavFold.allowed = navFoldAllowed"))
        // Written before the sheet's rest reads it.
        assertTrue(main.indexOf("val navFoldAllowed =") < main.indexOf("val playerBottomSheetState = rememberBottomSheetState("))
        // The glass bar mode too (not by the bar during layout). Row 1051 (owner 2026-12-09: «que la barra y el mini reproductor
        // nunca pierdan el cristal … y las animaciones sí o sí»): always on the new design's phone on API 31+, no Liquid Glass
        // switch in between; the owner's later decision keeps the Modo alto rendimiento's veto («salvo si tú enciendes el Modo
        // rendimiento: entonces barra opaca para ahorrar batería»). The Liquid Glass preferences still feed glassEffectConfig.
        assertTrue(main.contains("val navGlassBar = newDesignPhone && !auraWideBottom && !tvShell && !highPerfMode &&\n                    iad1tya.echo.music.ui.component.isGlassSupported()"))
        assertFalse(main.contains("val (navGlassGlobal) = rememberPreference("))
        assertFalse(main.contains("val (navGlassInteractive) = rememberPreference("))
        assertTrue(main.contains("val (liquidGlassGlobalEnabled) = rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = false)"))
        assertTrue(main.contains("val (liquidGlassNavBarEnabled) = rememberPreference(LiquidGlassNavBarEnabledKey, defaultValue = true)"))
        assertTrue(main.contains("val (liquidGlassInteractive) = rememberPreference(LiquidGlassInteractiveKey, defaultValue = false)"))
        assertTrue(main.indexOf("AuraNavFold.glassBar = navGlassBar") < main.indexOf("val playerBottomSheetState = rememberBottomSheetState("))
        assertFalse("one writer", main("ui/newui/AuraNewDesignBars.kt").contains("AuraNavFold.glassBar ="))
        assertEquals(1, Regex("""Modifier\.nestedScroll\(navFoldScroll\)""").findAll(main).count())
        // A recreated activity (rotation) starts expanded, as BitChord's remembered connection does.
        val create = main.substringAfter("override fun onCreate(savedInstanceState: Bundle?) {").take(1500)
        assertTrue(create.contains("iad1tya.echo.music.ui.newui.AuraNavFold.expand()"))
        assertTrue(main.contains(".then(if (newDesignPhone) Modifier.nestedScroll(navFoldScroll) else Modifier)"))
        val fold = main.indexOf("Modifier.nestedScroll(navFoldScroll)")
        val topBar = main.lastIndexOf(".nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)", fold)
        assertTrue("on the pages' container, beside the top bar's scroll", topBar >= 0 && fold - topBar < 400)
        assertTrue("the NavHost's own modifier", main.lastIndexOf("NavHost(", fold) == main.indexOf("NavHost("))
        assertTrue(main.substring(fold).take(500).contains("navigationBuilder("))
    }

    @Test
    fun `the sheet's rest follows the fold in the new design's phone branch only`() {
        val main = main("MainActivity.kt")
        val rest = main.substringAfter("val playerBottomSheetState = rememberBottomSheetState(").substringBefore("expandedBound = maxHeight,")
        assertTrue(rest.contains("if (newDesignPhone && !tvShell && navBarShown) {"))
        assertTrue(rest.contains("iad1tya.echo.music.ui.newui.auraNewDesignMiniRest("))
        assertTrue("the previous design keeps its rest", rest.contains("MiniPlayerBottomSpacing +\n                                MiniPlayerHeight"))
        assertTrue(main.contains("holdRestWhileFollowing = newDesignPhone && !auraWideBottom && !tvShell,"))
        val fold = main("ui/newui/AuraNavFold.kt")
        assertTrue(fold.contains("folded -> 0.dp"))
        // Row 1045: the 64 dp mini fills its slot, glass bar or not; the slot rests 7 dp above the band (8 dp to the capsule).
        assertTrue(fold.contains("internal fun auraNewDesignMiniRest(folded: Boolean): Dp = when {"))
        assertTrue(fold.contains("else -> MiniPlayerHeight + AURA_NEW_DESIGN_MINI_GAP"))
        assertTrue(fold.contains("internal val AURA_NEW_DESIGN_MINI_GAP: Dp = 7.dp"))
        val sheet = main("ui/component/BottomSheet.kt")
        assertTrue("off by default: every other sheet as before", sheet.contains("holdRestWhileFollowing: Boolean = false,"))
        assertTrue(sheet.contains("if (holdRestWhileFollowing && followingCollapsedBound) {"))
        // Row 473's mark is still cleared on every exit (TapReliabilityGuardTest), and so is the running slide.
        assertTrue(sheet.contains("if (followingRun[0] === run) followingRun[0] = null"))
    }

    @Test
    fun `the folded row takes touches on its side strips only and keeps TalkBack's tab roles`() {
        val bars = main("ui/newui/AuraNewDesignBars.kt")
        assertTrue(bars.contains("internal val AuraFoldGutter: Dp = 28.dp"))
        assertTrue(bars.contains("internal val AuraFoldCircle: Dp = 48.dp"))
        assertTrue(bars.contains("internal val AuraFoldSpacing: Dp = 14.dp"))
        val folded = bars.substringAfter("private fun AuraNewDesignFoldedBar(").substringBefore("private fun RowScope.AuraFoldSide(")
        // With a mini the middle of the folded row is the mini's: the band takes no touches, only the side strips do.
        assertEquals(1, Regex("""pointerInput""").findAll(folded).count())
        assertTrue(folded.contains("if (hasMini) {\n                        Modifier\n                    } else {\n                        Modifier.pointerInput(Unit) {"))
        // Row 825 (a)(2): with nothing playing the whole band routes a stray tap to the nearer circle, never to the page below.
        val band = folded.substringAfter("Modifier.pointerInput(Unit) {").substringBefore("if (hasMini) {\n                Row(")
        assertTrue(band.contains("awaitFirstDown(requireUnconsumed = false)"))
        assertTrue(band.contains("if (down.isConsumed || up.isConsumed) return@awaitEachGesture"))
        assertTrue(band.contains("viewConfiguration.touchSlop"))
        assertTrue(band.contains("if (up.position.x < size.width / 2f) latestOnInline() else latestOnSearch()"))
        assertTrue(folded.contains(".height(AuraNavBarHeight)"))
        assertTrue(folded.contains("Spacer(Modifier.height(bottomInset))"))
        val side = bars.substringAfter("private fun RowScope.AuraFoldSide(").substringBefore("private fun AuraFoldTabCircle(")
        assertTrue(side.contains(".width(AuraFoldGutter + AuraFoldCircle + AuraFoldSpacing)"))
        assertTrue(side.contains("awaitFirstDown(requireUnconsumed = false)"))
        assertTrue(side.contains("if (down.isConsumed || up.isConsumed) return@awaitEachGesture"))
        assertTrue(side.contains("viewConfiguration.touchSlop"))
        // Review 2: during the fold / unfold transition the outgoing bar takes no touch (consumed on the Initial pass).
        val entry = bars.substringAfter("internal fun AuraNewDesignNavigationBar(").substringBefore("private fun AuraNewDesignExpandedBar(")
        assertTrue(entry.contains("val leaving = isFolded != AuraNavFold.folded"))
        assertTrue(entry.contains("Box(modifier = if (leaving) Modifier.auraSwallowTouches() else Modifier) {"))
        // Owner 2026-12-11: shrink / grow with the same spring as the mini gutter — not fade-only (ugly without a mini).
        assertTrue(entry.contains("SizeTransform(clip = false)"))
        assertTrue(entry.contains("scaleIn(initialScale = if (folding) 0.92f else 1.04f"))
        assertTrue(entry.contains("scaleOut(targetScale = if (folding) 1.04f else 0.92f"))
        // Row 1159: still the mini gutter's spring (NavigationBarAnimationSpec), both now StiffnessMediumLow.
        assertTrue(entry.contains("Spring.StiffnessMediumLow"))
        assertFalse(entry.contains("Spring.StiffnessLow"))
        val swallow = bars.substringAfter("private fun Modifier.auraSwallowTouches(): Modifier = pointerInput(Unit) {").substringBefore("\n}\n")
        assertTrue(swallow.contains("awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }"))
        val circle = bars.substringAfter("private fun AuraFoldTabCircle(").substringBefore("\n}\n")
        assertTrue(circle.contains("role = Role.Tab"))
        assertTrue(circle.contains("this.selected = selected"))
        assertTrue("the click is outside the round clip (row 825)", circle.indexOf(".clickable(") < circle.indexOf(".clip(CircleShape)"))
        assertTrue("row 939: the glass gives way while the bar slides", circle.contains("if (glassMoving) {"))
    }

    @Test
    fun `the folded mini drops its skip buttons only and keeps its other buttons and the previous design's glyphs`() {
        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
        assertTrue(mini.contains("val glassAccessory = fixedGlass && widePillMode == null && AuraNavFold.glassBar"))
        assertTrue(mini.contains("val foldedAccessory = glassAccessory && AuraNavFold.folded"))
        // Review 4: the skips are dropped folded and come back only once the pill has widened again.
        // Row 1045 (owner 2026-12-09, BitChord's buttons): next keeps this gate; previous also leaves the new design's phone mini.
        assertEquals(1, Regex("""if \(widePillMode\?\.miniCompact != true && miniSkipsRoom\) \{""").findAll(mini).count())
        assertEquals(1, Regex("""if \(widePillMode\?\.miniCompact != true && miniSkipsRoom && !bitChordTransport\) \{""").findAll(mini).count())
        assertTrue(mini.contains("derivedStateOf { !foldedAccessory && miniGutter <= AuraBarGutter - AuraFloatingInset + 1.dp }"))
        assertTrue(mini.contains("foldedAccessory -> AuraFoldGutter + AuraFoldCircle + AuraFoldSpacing - AuraFloatingInset"))
        // Owner 2026-12-11: beside the wide nav capsule the mini fills the same 64 dp glass (no 4 dp inset).
        assertTrue(mini.contains("bitChordTransport -> AURA_MINI_TALL_INSET"))
        assertTrue(mini.contains("widePillMode != null -> 0.dp"))
        assertTrue(mini.contains("else -> AURA_MINI_BAR_INSET"))
        // The previous design, TV and car keep Aura's glyphs.
        assertTrue(mini.contains("icon = if (fixedGlass) AuraBitChordBarIcons.SkipPrevious else AuraIcons.SkipPrevious,"))
        assertTrue(mini.contains("icon = if (fixedGlass) AuraBitChordBarIcons.SkipNext else AuraIcons.SkipNext,"))
        assertTrue(mini.contains("effectiveIsPlaying -> if (fixedGlass) Icons.Rounded.Pause else AuraIcons.Pause"))
        assertTrue(mini.contains("else -> if (fixedGlass) Icons.Rounded.PlayArrow else AuraIcons.Play"))
        assertTrue(mini.contains("} else Modifier.padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),"))
        assertTrue(mini.contains("else -> 11.dp"))
        assertTrue(mini.contains("else -> 25.dp"))
    }
}

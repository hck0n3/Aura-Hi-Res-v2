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
 * Pinned as source text: the glass and the bars are BitChord's in the new design only (not TV / car), known from the first
 * frame; a custom «Superficie / paneles» colour only replaces the fixed tint; the full-screen player and Buscar keep their
 * windows' look; the haze is sampled at reduced scale and the liquid glass at the existing glass's resolution scale; the
 * new bars keep Aura's tabs, callbacks, log codes, row-825 nearest-cell routing, TalkBack roles and the band height
 * MainActivity measures; the indicator lands on its first placement and the selection pill's frame loop always stops; the
 * mini keeps its video thumbnail, its row-939 offset/clip pairing and its buttons' hit coordinates (no press scale over
 * them); and the previous design's code paths are still there.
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
        assertTrue(fixed.contains("val FixedTint = Color(0xFF121212)"))
        assertTrue(fixed.contains("val FixedContainer = Color(0xFF0D0D0F)"))
        assertTrue(fixed.contains("val FixedWindowFill = Color(0xFF1C1C1E)"))
        // A custom «Superficie / paneles» colour replaces the tint only.
        assertTrue(fixed.contains("val Tint: Color get() = surfaceOverride ?: FixedTint"))
        assertTrue(fixed.contains("val Container: Color get() = surfaceOverride ?: FixedContainer"))
        assertTrue(fixed.contains("val WindowFill: Color get() = surfaceOverride ?: FixedWindowFill"))
        assertTrue(
            "menus and sheets of the open player and of Buscar keep their look",
            fixed.contains("val windowsOn: Boolean\n        get() = on && !AuraCoverFocus.playerExpanded && !inSearch"),
        )
        // Battery: the haze is sampled at a third of the resolution, the liquid glass at the existing glass's scale.
        assertTrue(fixed.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)"))
        assertTrue(fixed.contains("const val HAZE_INPUT_SCALE = 0.33f"))
        assertTrue(fixed.contains("val scale = glassResolutionScale(config.blurRadius)"))
        assertTrue(fixed.contains("backdropScale = scale,"))
        assertTrue("API < 31 keeps the haze / plate fallback", fixed.contains("if (!isGlassSupported()) return this"))
        assertFalse("no uncalled public control glass to shadow AuraBitChordChrome's private rim", fixed.contains("fun Modifier.auraGlassRim("))

        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("iad1tya.echo.music.ui.newui.AuraFixedGlass.inSearch = inAuraSearchRoute"))

        val palette = main("ui/newui/AuraPalette.kt")
        // Written during composition, not in a SideEffect: the first frame already has it. Not gated on a custom surface.
        assertTrue(palette.contains("if (AuraFixedGlass.on != flatNewDesign) AuraFixedGlass.on = flatNewDesign"))
        assertTrue(palette.contains("val fixedSurface = if (flatNewDesign) customRoles.surface else null"))
        assertFalse(palette.contains("SideEffect { AuraFixedGlass.on"))
        // The player reads CoverGlassTint / WindowGlassTint directly: those still follow the cover.
        val coverGlass = palette.substringAfter("val CoverGlassTint").substringBefore("\n    val ")
        assertFalse(coverGlass.contains("AuraFixedGlass"))

        val glass = main("ui/newui/AuraGlass.kt")
        assertTrue(glass.contains("get() = if (AuraFixedGlass.on) AuraFixedGlass.Container else AuraPalette.CoverGlassTint ?: AuraPalette.GroundRaised"))
        assertTrue(glass.contains("if (AuraFixedGlass.on) return auraFixedHazeStyle()"))
        assertTrue(main("ui/component/GlassEffect.kt").contains("(if (AuraFixedGlass.on) AuraFixedGlass.Tint else AuraPalette.CoverGlassTint) ?: Color.Black"))
    }

    /**
     * Row 1046 (replaces row 1041's fixed charcoal) — owner 2026-12-09, with the avatar menu and the full-screen player's ⋯
     * menu: «no los quiero en un tono, lo quiero con el mismo estilo y transparencia que tiene el del reproductor, para que sin
     * importar en qué tono esté se vea igual de bien». Every window wears the player menu's glass, its tint included: no
     * fixed tone anywhere in a window's plate or glass.
     */
    @Test
    fun `every window wears the player menu's glass, its tint included`() {
        val fixed = main("ui/newui/AuraFixedGlass.kt")
        assertTrue(
            "outside the open player only the haze sampling scale differs (battery)",
            fixed.contains("val windowGlassOn: Boolean\n        get() = on && !AuraCoverFocus.playerExpanded\n"),
        )
        // BitChord's solid-looking 0.80 frost is no window's any more: only the Stats shuffle button (not a window) keeps it.
        val frostUsers = File(root, "app/src/main/kotlin/com/music/echo").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AuraFixedGlass.kt" && it.readText().contains("auraFixedWindowFrostStyle(") }
            .map { it.name }.toList()
        assertEquals(listOf("AuraStatsScreen.kt"), frostUsers)
        val stats = main("ui/newui/AuraStatsScreen.kt").substringAfter("private fun AuraStatsShuffleButton(").substringBefore("\n}\n")
        assertTrue(stats.contains("val bitChordFrost = AuraFixedGlass.windowsOn"))
        assertTrue(stats.contains("AuraFixedGlass.WindowFill.copy(alpha = AuraFixedGlass.WINDOW_FROST_ALPHA)"))
        assertTrue(stats.contains("if (bitChordFrost) Modifier.auraFixedHaze(shellHazeState, auraFixedWindowFrostStyle())"))
        assertTrue(fixed.contains("const val WINDOW_FROST_ALPHA = 0.80f"))

        val palette = main("ui/newui/AuraPalette.kt")
        val plate = palette.substringAfter("val FloatingWindowPlate: Color").substringBefore("\n    /**")
        assertTrue(
            "the player menu's plate, tint and alpha, for every window",
            plate.contains("get() = WindowGlassTint.copy(alpha = if (roleOverrides.surface != null) 0.92f else FLOATING_WINDOW_PLATE_ALPHA)"),
        )
        assertFalse("no fixed tone in the plate", plate.contains("AuraFixedGlass"))
        // The tint is the ground of the screen behind (the page's flat tone outside the player, the song's inside), not a literal.
        val tint = palette.substringAfter("val WindowGlassTint: Color").substringBefore("\n    /**")
        // Row 1023's rule (a custom «Superficie / paneles» colour replaces only the tint) holds with AMOLED on too: in the new
        // design the user's surface is read BEFORE GroundRaised, whose AMOLED branch would otherwise give near-black windows.
        assertTrue(tint.contains("get() = (AuraFixedGlass.surfaceOverride ?: GroundRaised).let { ground ->"))
        assertFalse("no fixed tone, only the user's own colour", tint.contains("AuraFixedGlass.WindowFill") || tint.contains("FixedWindowFill"))
        assertFalse(tint.contains("Color(0x"))
        val raised = palette.substringAfter("val GroundRaised: Color").substringBefore("\n    /**")
        assertTrue("the other grounds keep AMOLED first", raised.indexOf("pureBlackGround -> AmoledGroundRaised") in 0 until raised.indexOf("roleOverrides.surface != null"))

        val glass = main("ui/newui/AuraGlass.kt")
        val style = glass.substringAfter("fun floatingWindowGlassStyle(): HazeStyle {").substringBefore("\n}\n")
        assertTrue("the player menu's tint for every window", style.contains("val tint = AuraPalette.WindowGlassTint\n"))
        assertFalse("no fixed tone in the glass", style.contains("AuraFixedGlass"))
        assertTrue(style.contains("fallbackTint = HazeTint(AuraPalette.FloatingWindowPlate),"))
        assertFalse("no early return to another recipe", style.contains("return auraFixed"))
        // No window paints a tone of its own: the fixed charcoal is only the floating fills' and the Stats button's.
        val charcoalUsers = File(root, "app/src/main/kotlin/com/music/echo").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AuraFixedGlass.kt" && it.readText().contains("AuraFixedGlass.WindowFill") }
            .map { it.name }.sorted().toList()
        assertEquals(listOf("AuraPalette.kt", "AuraStatsScreen.kt"), charcoalUsers)
        assertEquals(
            listOf(
                "get() = (if (AuraFixedGlass.windowsOn) AuraFixedGlass.WindowFill else CoverGlassTint)",
                "get() = if (AuraFixedGlass.windowsOn) AuraFixedGlass.WindowFill else WindowGlassTint",
            ),
            palette.lines().filter { it.contains("AuraFixedGlass.WindowFill") }.map { it.trim() },
        )
        // Every window host paints that plate with that glass on top.
        for (host in listOf("ui/component/BottomSheetMenu.kt", "ui/component/BottomSheetPage.kt", "ui/newui/AuraInWindowDialog.kt", "ui/newui/AuraGlassMenu.kt")) {
            val src = main(host)
            assertTrue("$host paints the window plate", src.contains("FloatingWindowPlate)\n"))
            assertTrue("$host draws the window glass", src.contains(".floatingWindowGlass("))
        }
        assertTrue(style.contains("val alpha = if (lean) maxOf(AuraPalette.WindowGlassAlpha, FLOATING_WINDOW_LEAN_ALPHA) else AuraPalette.WindowGlassAlpha"))
        assertTrue(style.contains("blurRadius = if (lean) 8.dp else FLOATING_WINDOW_BLUR_DP.dp,"))
        assertTrue(style.contains("noiseFactor = 0.12f,"))
        // Battery: still sampled at a third of the resolution (row 1063: auraFixedHaze drops the noise that scale turns into a mosaic).
        assertTrue(glass.contains("if (AuraFixedGlass.windowGlassOn) return auraFixedHaze(state, floatingWindowGlassStyle())"))
        // The menus overlay the shell's haze source (a sibling of it), so the glass blurs the screen behind them.
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("Modifier.shellHazeSource(shellHazeState)"))
        assertTrue(activity.contains("iad1tya.echo.music.ui.newui.LocalOverlayHazeState provides if (playerBottomSheetState.isExpanded) {"))
        // Structure, not text order: the menu host lies AFTER the source's Box block closes (a sibling, never a descendant,
        // which haze 1.7.2 would silently not blur).
        val sourceAt = activity.indexOf("Modifier.shellHazeSource(shellHazeState)")
        val boxAt = activity.lastIndexOf("Box(", sourceAt)
        val argsEnd = matchingClose(activity, boxAt + "Box".length, '(', ')')
        assertTrue("the source modifier is on this Box", sourceAt in boxAt..argsEnd)
        val bodyOpen = activity.indexOf('{', argsEnd)
        assertTrue("the Box's content lambda follows its arguments", activity.substring(argsEnd + 1, bodyOpen).isBlank())
        val bodyEnd = matchingClose(activity, bodyOpen, '{', '}')
        assertTrue("the NavHost is inside the source", activity.indexOf("NavHost(", bodyOpen) in bodyOpen..bodyEnd)
        val menuAt = activity.indexOf("BottomSheetMenu(")
        assertTrue("one menu host", menuAt >= 0 && activity.indexOf("BottomSheetMenu(", menuAt + 1) < 0)
        assertTrue("the menu host is outside the source's block", menuAt > bodyEnd)
    }

    /**
     * Row 1046 — owner 2026-12-09, Inicio's «Pedir música» bar: «no me gusta como sale el acrílico, quiero que salga como el
     * que sale en el reproductor». The bar is the player menu's card: the window plate under the slab's wash and hairline,
     * not the top controls' fixed tint and rim. It sits inside the shell's haze source, so it never samples it (row 196).
     */
    @Test
    fun `the Pedir musica bar wears the player menu card's glass`() {
        val bar = main("ui/newui/AuraBitChordHome.kt")
            .substringAfter("internal fun AuraBitChordRequestBar(").substringBefore("private val AURA_BITCHORD_REQUEST_HEIGHT")
        assertTrue(
            bar.contains(
                ".clip(AuraShapes.Pill)\n            .background(AuraPalette.FloatingWindowPlate)\n" +
                    "            .background(AuraPalette.SurfaceFill)\n            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)\n",
            ),
        )
        assertFalse("not the top controls' fixed tint and rim", bar.contains("auraTopControlGlass"))
        assertFalse("no fixed tone", bar.contains("AuraFixedGlass"))
        assertFalse("no sampling from inside the haze source", bar.contains("haze") || bar.contains("Haze") || bar.contains("floatingWindowGlass"))
        // The player menu's card is that same wash and hairline.
        val slab = main("ui/newui/AuraGlassSlab.kt").substringAfter("internal fun AuraGlassSlab(").substringBefore("\n}\n")
        assertTrue(slab.contains(".background(AuraPalette.SurfaceFill)"))
        assertTrue(slab.contains("Modifier.border(1.dp, AuraPalette.SurfaceLine, shape)"))
        // Same entrance, same sheet: only the new design's Inicio draws the bar.
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("bitChordBar = newHome,"))
    }

    /**
     * Row 1063 — owner 2026-12-10, with the full-screen player's ⋯ menu and Inicio's «Pedir música» sheet: «en el otro flotante
     * se ve raro con una textura rara, y quiero que todos se vean igual de bonitos, como el menú flotante del reproductor».
     * Haze draws its noise inside the reduced-scale layer and magnifies it by 1/scale before the layer is scaled back up, so at
     * the windows' 0.33 sampling the noise became ~9 px squares. Outside the player the window glass keeps the 0.33 sampling
     * (battery) without the noise; the player menu's full-scale glass keeps its fine noise; every window goes through that one
     * modifier, never a haze of its own.
     */
    @Test
    fun `the windows' reduced-scale glass draws no magnified noise`() {
        val glass = main("ui/newui/AuraGlass.kt")
        val node = glass.substringAfter("fun Modifier.floatingWindowGlass(state: HazeState?): Modifier {").substringBefore("\n}\n")
        val lines = node.lines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(
            listOf(
                "if (state == null) return this",
                "if (AuraFixedGlass.windowGlassOn) return auraFixedHaze(state, floatingWindowGlassStyle())",
                "return hazeChild(state = state, style = floatingWindowGlassStyle())",
            ),
            lines,
        )
        // The reduced scale is what auraFixedHaze samples at, and there it draws no noise.
        val fixed = main("ui/newui/AuraFixedGlass.kt")
        val reduced = fixed.substringAfter("fun Modifier.auraFixedHaze(").substringBefore("\n\n")
        assertTrue(reduced.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)\n        noiseFactor = 0f\n"))
        // The player menu's recipe itself is untouched: same noise, blur, alphas and below-API-31 plate.
        val style = glass.substringAfter("fun floatingWindowGlassStyle(): HazeStyle {").substringBefore("\n}\n")
        assertTrue(style.contains("noiseFactor = 0.12f,"))
        assertTrue(style.contains("blurRadius = if (lean) 8.dp else FLOATING_WINDOW_BLUR_DP.dp,"))
        assertTrue(style.contains("fallbackTint = HazeTint(AuraPalette.FloatingWindowPlate),"))
        // No window samples the screen with a haze of its own (only the Stats button's own frost, which has no noise).
        for (host in listOf("ui/component/BottomSheetMenu.kt", "ui/component/BottomSheetPage.kt", "ui/newui/AuraInWindowDialog.kt", "ui/newui/AuraGlassMenu.kt")) {
            val src = main(host)
            assertFalse("$host has no haze of its own", src.contains("hazeChild(") || src.contains("hazeEffect(") || src.contains("auraFixedHaze("))
        }
        assertTrue(main("ui/newui/AuraFixedGlass.kt").substringAfter("fun auraFixedWindowFrostStyle(").substringBefore("\n}\n").contains("noiseFactor = 0f,"))
        // «Pedir música» opens in that in-window host on the phone's new design.
        val request = main("ui/newui/AuraMusicRequest.kt")
        assertTrue(request.contains("if (premium && overlayHazeState != null) {\n        AuraInWindowDialog("))
    }

    /**
     * Row 1063, extended (same order): every other haze the new design samples at a reduced scale — the bars, the mini pill,
     * shellGlass — had the same mosaic (auraFixedHazeStyle sets no noise, so haze's 0.15 default applied). The rule lives in the
     * one reduced-scale modifier, and no haze anywhere is sampled below full scale with noise: every `inputScale =` sits in a
     * hazeEffect block that also sets `noiseFactor = 0f`, and nothing reaches haze's Auto scale.
     */
    @Test
    fun `no reduced-scale haze keeps a non-zero noise`() {
        val sources = File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        var blocks = 0
        for (file in sources) {
            val src = file.readText()
            assertFalse("${file.name}: no Auto input scale (it picks 1/3 on its own)", src.contains("HazeInputScale.Auto"))
            var at = src.indexOf("inputScale =")
            while (at >= 0) {
                val call = src.lastIndexOf("hazeEffect(", at)
                assertTrue("${file.name}: inputScale outside a hazeEffect block", call >= 0)
                val open = src.indexOf('{', src.indexOf('(', call))
                val close = matchingClose(src, open, '{', '}')
                assertTrue("${file.name}: inputScale is in the hazeEffect block", at in open..close)
                val block = src.substring(open, close).lines().map { it.trim() }
                assertTrue("${file.name}: a reduced-scale haze draws no noise", "noiseFactor = 0f" in block)
                blocks++
                at = src.indexOf("inputScale =", at + 1)
            }
        }
        // auraFixedHaze and the frosted top bar: the two reduced-scale hazes there are today.
        assertEquals(2, blocks)
        // The bars and the mini sample through auraFixedHaze (so without noise), their tint, alphas and blur unchanged.
        val bars = main("ui/newui/AuraNewDesignBars.kt")
        // Owner 2026-12-11: nav bars use the same thin frost as the mini (bar was darker at REGULAR_ALPHA).
        assertEquals(2, bars.split("Modifier.auraFixedHaze(hazeState, auraFixedHazeStyle(thin = true))").size - 1)
        assertTrue(main("ui/newui/AuraShell.kt").contains("Modifier.auraFixedHaze(pillHazeState, auraFixedHazeStyle(thin = true))"))
        val fixed = main("ui/newui/AuraFixedGlass.kt")
        val material = fixed.substringAfter("fun auraFixedHazeStyle(thin: Boolean = false): HazeStyle {").substringBefore("\n}\n")
        assertTrue(material.contains("tints = listOf(HazeTint(container.copy(alpha = if (thin) AuraFixedGlass.THIN_ALPHA else AuraFixedGlass.REGULAR_ALPHA))),"))
        assertTrue(material.contains("blurRadius = AuraFixedGlass.MaterialBlur,"))
        assertTrue(material.contains("fallbackTint = HazeTint(container),"))
        // The full-scale hazes keep theirs: the player menu's window glass and the old design's shell glass.
        val glass = main("ui/newui/AuraGlass.kt")
        assertTrue(glass.contains("return hazeChild(state = state, style = floatingWindowGlassStyle())"))
        assertTrue(glass.substringAfter("fun shellGlassStyle(): HazeStyle {").substringBefore("\n}\n").contains("noiseFactor = 0.12f,"))
    }

    /** Index of the bracket that closes the one at [open], skipping comments, strings and char literals. */
    private fun matchingClose(src: String, open: Int, opener: Char, closer: Char): Int {
        assertEquals(opener, src[open])
        var depth = 0
        var i = open
        while (i < src.length) {
            val ch = src[i]
            when {
                src.startsWith("//", i) -> i = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                src.startsWith("/*", i) -> i = src.indexOf("*/", i) + 1
                src.startsWith("\"\"\"", i) -> i = src.indexOf("\"\"\"", i + 3) + 2
                ch == '"' -> {
                    i++
                    while (src[i] != '"') i += if (src[i] == '\\') 2 else 1
                }
                ch == '\'' -> i = src.indexOf('\'', i + if (src[i + 1] == '\\') 2 else 1)
                ch == opener -> depth++
                ch == closer -> if (--depth == 0) return i
            }
            i++
        }
        error("no closing $closer")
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
        // A drag the gesture block lost (it restarts when the glass pauses) still lets the pill go.
        val bar = main("ui/newui/AuraNewDesignBars.kt").substringAfter("internal fun AuraNewDesignNavigationBar(")
            .substringBefore("internal fun RowScope.AuraNewDesignTab(")
        val drag = bar.substringAfter(".pointerInput(glassPill) {")
        assertTrue(drag.contains("} finally {\n                                if (holding) {\n                                    holding = false\n                                    pill.release(currentSelectedIndex)"))
        // The plain indicator lands on its first placement instead of springing in from x = 0.
        assertTrue(bar.contains("pillOffset.snapTo(pillTargetPx)"))
        assertTrue(bar.contains("} else if (pillPlaced) {"))
    }

    @Test
    fun `the mini keeps its video thumbnail, its gestures and its pairing`() {
        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("private fun Modifier.pointerInputSwipe(")
        assertTrue(mini.contains("val wideVideoThumb = newDesignOn && !isTvOrCar && videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface"))
        assertEquals(2, mini.split(".offset { IntOffset(offsetX.value.roundToInt(), 0) }\n                .clip(pillShape)").size - 1)
        // Known from the first frame (not the SideEffect-written flag), the same two values as AuraFixedGlass.on.
        assertTrue(mini.contains("val fixedGlass = newDesignOn && !isTvOrCar"))
        // No press scale layered over the buttons: it would move their hit coordinates (row 825's unstealableClick).
        assertFalse(mini.contains("auraPressObserver"))
        assertFalse(mini.contains("AURA_MINI_PRESS_SCALE"))
        assertTrue(mini.contains("Modifier.auraFixedHaze(pillHazeState, auraFixedHazeStyle(thin = true))"))
        assertTrue("without glass, the same fixed container as the bar", mini.contains("} else if (fixedGlass) {"))
        assertTrue(mini.contains("Modifier.background(AuraFixedGlass.Container)"))
        assertTrue("previous design untouched", mini.contains("Modifier.background(AuraPalette.SurfaceFill)"))
        assertTrue("previous design untouched", mini.contains("else -> Modifier.border(1.dp, AuraPalette.SurfaceLine, pillShape)"))
        assertTrue(mini.contains("else Modifier.padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),"))
    }
}

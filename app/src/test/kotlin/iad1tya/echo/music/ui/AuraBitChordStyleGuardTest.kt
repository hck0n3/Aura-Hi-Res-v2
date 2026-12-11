package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1024 (owner 2026-12-09): «quiero … la misma tipografía de exploración [de BitChord]; no en el reproductor estilo Tidal; lo
 * quiero en todo lado menos en el reproductor … hasta las animaciones; la búsqueda de Aura déjamela como está». Only with the new
 * design (Ajustes ▸ Apariencia); off, on TV and in the car everything is as before.
 *
 * Pinned as source text (no Android SDK here): what the new design changes, and that what it must not change stays as it is.
 */
class AuraBitChordStyleGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Inter is bundled with its licence and draws each weight one cut lighter, like BitChord`() {
        assertTrue(File(root, "app/src/main/res/font/inter_variable.ttf").isFile)
        assertTrue("google_sans_flex sigue ahí para el diseño anterior", File(root, "app/src/main/res/font/google_sans_flex.ttf").isFile)
        val notices = File(root, "THIRD-PARTY-NOTICES.md").readText()
        assertTrue(notices.contains("## Inter typeface — SIL Open Font License 1.1"))
        assertTrue(notices.contains("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007"))
        val type = main("ui/theme/Type.kt")
        assertTrue(type.contains("listOf(100 to 100, 200 to 200, 300 to 300, 400 to 400, 500 to 400, 600 to 500, 700 to 600, 800 to 700, 900 to 800)"))
        assertTrue(type.contains("FontVariation.weight(drawn),") && type.contains("FontVariation.Setting(\"opsz\", opticalSize),"))
        assertTrue(type.contains("val AuraInterText = auraInterFamily(14f)") && type.contains("val AuraInterDisplay = auraInterFamily(32f)"))
        // The previous face is untouched.
        assertTrue(type.contains("val AppFontFamily = FontFamily(Font(R.font.google_sans_flex))"))
        // Top-level vals initialise in file order: the Inter scale copies AppTypography, so it must come after it.
        assertTrue(type.indexOf("val AuraInterTypography = Typography(") > type.indexOf("val AppTypography = Typography("))
    }

    @Test
    fun `Material's scale in the new design is BitChord's`() {
        val type = main("ui/theme/Type.kt").substringAfter("val AuraInterTypography = Typography(")
        for (style in listOf(
            "displayLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp)",
            "headlineLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp)",
            "headlineMedium = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp)",
            "titleLarge = TextStyle(fontFamily = AuraInterDisplay, fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp)",
            "titleMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp)",
            "bodyLarge = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp)",
            "bodyMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp)",
            "labelMedium = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp)",
            "labelSmall = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp)",
        )) assertTrue(style, type.contains(style))
    }

    @Test
    fun `only the new design on a phone wears it, and off it is today's type`() {
        val theme = main("ui/theme/Theme.kt")
        assertTrue(theme.contains("interFace: Boolean = false,"))
        assertTrue(theme.contains("typography = if (interFace) AuraInterTypography else AppTypography,"))
        assertTrue(theme.contains("CompositionLocalProvider(LocalAuraInterFace provides interFace, content = content)"))
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("val newDesignPhone = newDesignOn && !iad1tya.echo.music.ui.utils.rememberIsTvOrCar()"))
        assertTrue(activity.contains("interFace = newDesignPhone,"))
        val auraType = main("ui/newui/AuraType.kt")
        assertTrue(auraType.contains("val LocalAuraInterFace = staticCompositionLocalOf { false }"))
        assertTrue(auraType.contains("internal fun auraInterInForce(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current"))
        assertTrue(auraType.contains("private fun face(inter: TextStyle, today: TextStyle): TextStyle = if (auraInterInForce()) inter else today"))
        // Without the new type the keep wrapper is the content itself, nothing around it.
        assertTrue(auraType.contains("if (!LocalAuraInterFace.current) {\n        content()\n        return\n    }"))
        // Today's styles are still Google Sans Flex.
        val today = auraType.substringAfter("internal object AuraTodayType {").substringBefore("\n}\n")
        assertFalse(today.contains("AuraInter"))
        assertTrue(Regex("fontFamily = AppFontFamily,").findAll(today).count() >= 15)
    }

    @Test
    fun `the Inter styles keep today's line heights, which size the rows, tiles and cards`() {
        val inter = main("ui/newui/AuraType.kt").substringAfter("private object AuraInterType {").substringBefore("\n}\n")
        // Rows 870 / 877 measure slots from these: the Inter copies must not change a line height.
        for (style in listOf("RowTitle", "RowSubtitle", "MiniTitle", "MiniArtist", "MenuLabel", "Chip", "NavLabel")) {
            val line = inter.lines().first { it.contains("val $style = AuraTodayType.$style.copy(") }
            assertFalse("$style keeps its size and line height", line.contains("lineHeight") || line.contains("fontSize"))
        }
        // Row 1056 (owner 2026-12-09, «los tamaños de letras … igual en todo lado … para que coincida»): the card title is
        // BitChord's titleMedium, exactly RowTitle's 16 sp on its 20 sp line; its line height sizes only its own card's text.
        assertTrue(inter.contains("val CoverTitle = AuraTodayType.CoverTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.05.sp)"))
        val today = main("ui/newui/AuraType.kt").substringAfter("internal object AuraTodayType {")
        assertTrue(today.substringAfter("val RowTitle = TextStyle(").substringBefore(")").contains("fontSize = 16.sp,\n        lineHeight = 20.sp,"))
        // The screen title is BitChord's displayLarge.
        assertTrue(inter.contains("fontWeight = FontWeight.W800, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp)"))
    }

    @Test
    fun `Inter's 34 sp screen title shrinks to fit rather than cut a title today's face fitted`() {
        val type = main("ui/newui/AuraType.kt")
        assertTrue(type.contains("minFontSize = AuraTodayType.ScreenTitle.fontSize * 0.85f,"))
        assertTrue(type.contains("maxFontSize = AuraInterType.ScreenTitle.fontSize,"))
        val header = main("ui/newui/AuraContent.kt").substringAfter("fun AuraScreenHeader(").substringBefore("if (label != null)")
        assertTrue(header.contains("maxLines = 1,"))
        assertTrue(header.contains("autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,"))
    }

    @Test
    fun `the full-screen player, its menu and queue, and Buscar keep today's type`() {
        val hosts = main("ui/newui/NewUiHosts.kt")
        assertTrue(hosts.contains("AuraKeepTodayFace {\n    AuraPaletteSync()\n    AuraPlayer("))
        assertTrue(hosts.contains("AuraKeepTodayFace {\n    // Row 897: the menu's own rows draw the TV remote's focus ring (nothing on touch).\n    AuraTvFocusScope {\n        AuraPlayerMenu("))
        assertTrue(hosts.contains("AuraKeepTodayFace {\n    AuraQueue("))
        assertTrue(hosts.contains("AuraKeepTodayFace {\n    AuraTvFocusScope { AuraSearchScreen(navController = navController, pureBlack = pureBlack) }"))
        assertTrue(hosts.contains("AuraKeepTodayFace {\n    AuraTvFocusScope { AuraSearchResultScreen(navController = navController, pureBlack = pureBlack) }"))
        val auraType = main("ui/newui/AuraType.kt")
        assertTrue(auraType.contains("typography = if (keep) AppTypography else MaterialTheme.typography,"))
        // The TIDAL player's own two styles never change.
        assertTrue(auraType.contains("val NewDesignPlayerTitle = AuraTodayType.NewDesignPlayerTitle"))
        assertTrue(auraType.contains("val NewDesignPlayerArtist = AuraTodayType.NewDesignPlayerArtist"))
        // A menu, page or dialog opened from the expanded player or from Buscar (search_input, search/{query}) keeps it too.
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("derivedStateOf { iad1tya.echo.music.ui.newui.isAuraSearchRoute(currentRoute) }"))
        // The literal in isAuraSearchRoute is Buscar's real route.
        assertTrue(main("ui/screens/Screens.kt").contains("route = \"search_input\""))
        assertTrue(main("ui/newui/AuraPageMotion.kt").contains("route == \"search_input\" || route?.startsWith(\"search/\") == true"))
        assertTrue(main("ui/screens/NavigationBuilder.kt").contains("route = \"search/{query}\","))
        assertTrue(activity.contains("AuraKeepTodayFace(keep = playerBottomSheetState.isExpanded || inAuraSearchRoute) {\n                    BottomSheetPage("))
        assertTrue(activity.contains("AuraKeepTodayFace(keep = playerBottomSheetState.isExpanded || inAuraSearchRoute) {\n                    iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraOverlayHost)"))
        // Every Inter style answers to the keep scope (the mini lines too: the download sheet uses them inside the player).
        assertFalse(auraType.contains("appFace("))
        assertEquals(0, Regex("""@ReadOnlyComposable get\(\) = (?!face\()""").findAll(auraType).count())
        assertTrue(Regex("""@ReadOnlyComposable get\(\) = face\(""").findAll(auraType).count() >= 15)
    }

    @Test
    fun `pages move like BitChord in the new design only - tabs swap, pushed pages fade 180 ms`() {
        val motion = main("ui/newui/AuraPageMotion.kt")
        assertTrue(motion.contains("const val AURA_PAGE_FADE_MS = 180"))
        assertTrue(motion.contains("if (this == TabSwap) EnterTransition.None else fadeIn(tween(AURA_PAGE_FADE_MS))"))
        assertTrue(motion.contains("if (this == TabSwap) ExitTransition.None else fadeOut(tween(AURA_PAGE_FADE_MS))"))
        assertTrue(motion.contains("!on -> null"))
        // Buscar keeps its transitions exactly as before, into it and out of it.
        assertTrue(motion.contains("isAuraSearchRoute(fromRoute) || isAuraSearchRoute(toRoute) -> null"))
        // The slide is still the default; lean mode still wins over both.
        val nav = main("ui/component/AuraNavMotion.kt")
        assertTrue(nav.contains("else page?.enter() ?: (fadeIn() + slideInHorizontally { if (forward) it else -it })"))
        assertTrue(nav.contains("else page?.exit() ?: (fadeOut() + slideOutHorizontally { if (forward) -it else it })"))
        assertTrue(nav.contains("fun enter(forward: Boolean, page: AuraPageMotion? = null)"))
        // The four NavHost transitions pass it, only for the new design on a phone (the TV branch comes first anyway).
        val activity = main("MainActivity.kt")
        assertEquals(
            4,
            Regex(Regex.escape("page = iad1tya.echo.music.ui.newui.auraPageMotion(\n                                                newDesignPhone, auraTabRoutes, initialState.destination.route, targetState.destination.route,"))
                .findAll(activity).count(),
        )
        assertTrue(activity.contains("val auraTabRoutes = remember(tabTransitionOrder) { tabTransitionOrder.map { it.route } }"))
    }

    @Test
    fun `buttons, chips and top controls wear BitChord's glass in the new design, layout chrome still skips KeepTodayFace`() {
        val chrome = main("ui/newui/AuraBitChordChrome.kt")
        // Layout chrome: new design, outside KeepTodayFace (player / Buscar typography scopes).
        assertTrue(chrome.contains("internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current"))
        // Owner 2026-12-11: crystal glass follows the new-design switch even inside KeepTodayFace (Buscar included).
        assertTrue(chrome.contains("internal fun auraBitChordGlass(): Boolean = LocalAuraInterFace.current"))
        // BitChord's numbers: 44 dp controls, fixed #121212 / #FAFAFA tint at 40 %, 0.5 dp hairline at 10 %, 7 % veil.
        assertTrue(chrome.contains("internal val AuraTopControlSize = 44.dp"))
        assertTrue(chrome.contains("if (AuraPalette.OnGround.luminance() > 0.5f) Color(0xFF121212) else Color(0xFFFAFAFA)"))
        assertTrue(chrome.contains("private const val GLASS_TINT_ALPHA = 0.4f"))
        assertTrue(chrome.contains("private val GlassEdgeWidth = 0.5.dp"))
        assertTrue(chrome.contains("private const val RIM_FILL_ALPHA = 0.07f"))
        // Battery (AGENTS 7): nothing is sampled; the rim is a stroke, off before Android 12 and in Modo ligero.
        assertFalse(chrome.contains("hazeChild"))
        assertFalse(chrome.contains("drawBackdrop"))
        assertTrue(chrome.contains("if (!isGlassSupported() || rememberLeanMode()) return this"))
        // Each call site keeps today's surface in its else branch.
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(album.contains("AuraDetailBackButton(onClick = { ActionLog.tap(ActionId.ALBUM_BACK); onBack() }, glass = bitChord)"))
        // The pill draws 44 dp but the buttons over it keep their 48 dp touch target (no height cap on them).
        assertTrue(album.contains(".padding(vertical = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2)\n                        .auraTopControlGlass(AuraShapes.Pill),"))
        assertTrue(album.contains("Row(verticalAlignment = Alignment.CenterVertically) { actions() }"))
        assertFalse(album.contains(".height(AuraTopControlSize)"))
        assertEquals(2, Regex("""auraRimButton\(""").findAll(album).count())
        assertEquals(2, Regex("""auraRimButton\(""").findAll(main("ui/newui/AuraCollectionScreens.kt")).count())
        val back = main("ui/newui/AuraDetailChrome.kt").substringAfter("fun AuraDetailBackButton(")
        assertTrue(back.contains("glass: Boolean = false,"))
        assertTrue(back.contains("tint = if (glass) AuraPalette.OnGround else AuraPalette.OnGroundMuted,"))
        val chip = main("ui/newui/AuraPrimitives.kt").substringAfter("fun AuraChip(").substringBefore("\n}\n")
        assertTrue(chip.contains("val crystal = auraBitChordGlass()"))
        // The glass fades with the fill's spring, read at draw time — it does not pop with `selected`.
        assertTrue(chip.contains("val glassAlpha by transition.animateFloat(\n        transitionSpec = { AuraMotion.color() },"))
        assertTrue(chip.contains("Modifier.auraTopControlGlass(AuraShapes.Pill, alpha = { glassAlpha })"))
        assertFalse(chip.contains("crystal && !selected"))
        assertTrue(chrome.contains("val a = alpha().coerceIn(0f, 1f)"))
        assertTrue(chip.contains("if (glass) AuraPalette.SurfaceFill else Color.White.copy(alpha = 0.08f)"))
        assertTrue(chip.contains("Modifier.border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)"))
        // KeepTodayFace still wraps the player / Buscar for typography; chips use auraBitChordGlass (Buscar included).
        assertTrue(main("ui/newui/NewUiHosts.kt").contains("AuraKeepTodayFace"))
    }
}

package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1140 (owner 2026-12-13: «Cuando me desplazo en la página de un artista hacia abajo está el blur … Así mismo lo
 * quiero en todas las páginas: Inicio, Novedades, Radio, Biblioteca»): the tabs' top blur takes the album page's gate
 * ([auraDetailTopFadeOn]: a real blur on a narrow pane of the new design whatever the Liquid Glass switch says; Modo ligero and
 * Android < 12 keep the page-colour fade) and its tint ([AuraPalette.PageGroundDrawn]). Over the «Portada» photos and the
 * Library's covers it stays off at rest (rows 1123 / 1130); no title comes in on scroll (row 1037); Novedades, Radio and
 * Biblioteca carry no account pill (row 1151: Inicio alone has it). Source guards (no Android SDK in the unit job).
 */
class AuraTabTopBlurGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    /** The call [name] that starts at or after [from], up to its closing parenthesis on its own line at the call's indent. */
    private fun call(src: String, name: String, from: Int = 0): String {
        val at = src.indexOf("$name(", from)
        assertTrue("$name( not found", at >= 0)
        val indent = at - src.lastIndexOf('\n', at) - 1
        val end = src.indexOf("\n" + " ".repeat(indent) + ")", at)
        assertTrue("$name( not closed", end > at)
        return src.substring(at, end)
    }

    /** Each tab: its haze state line, and the scroll rule of its strip. */
    private val tabs = mapOf(
        "ui/newui/AuraHomeScreen.kt" to Pair(
            "val fadeHaze = if (newHome) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null",
            "topFadeAlpha = rememberAuraHomeHeroTopFade(listState, heroPlan != null, heroChrome, homeChrome.topFadeAlpha),",
        ),
        "ui/newui/AuraNovedadesScreen.kt" to Pair(
            "val topFadeHaze = if (bitChord) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null",
            "topFadeAlpha = novedadesTopFade,",
        ),
        "ui/screens/LiveRadioScreen.kt" to Pair(
            "val topFadeHaze = rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn())",
            "topFadeAlpha = { 1f },",
        ),
        "ui/newui/AuraLibraryTabs.kt" to Pair(
            "val topFadeHaze = if (bitChordTitle != null) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null",
            "topFadeAlpha = hubTopFade,",
        ),
    )

    @Test
    fun `every tab blurs and tints its top like the album page`() {
        // The album's own call, the reference.
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("pageColor = { AuraPalette.PageGroundDrawn }, topFadeAlpha = topFadeAlpha, phoneDetail = auraDetailTopFadeOn())"))
        for ((path, rule) in tabs) {
            val src = main(path)
            assertTrue(path, src.contains(rule.first))
            assertEquals(path, 1, count(src, "AuraTopFadeBlur("))
            val strip = call(src, "AuraTopFadeBlur")
            assertTrue(path, strip.contains("pageColor = { AuraPalette.PageGroundDrawn },"))
            assertTrue(path, strip.contains("phoneDetail = auraDetailTopFadeOn(),"))
            assertTrue(path, strip.contains(rule.second))
            assertFalse(path, src.contains("pageColor = { AuraPalette.GroundDrawn },"))
        }
    }

    @Test
    fun `the gate is the album's and keeps the battery fallbacks`() {
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("internal fun auraDetailTopFadeOn(): Boolean = auraBitChordChrome() && auraPaneWidthDp().dp < AURA_WIDE_HERO_MIN_WIDTH"))
        assertTrue(bar.contains("(LocalShellHazeState.current != null || phoneDetail) && isGlassSupported() && !rememberLeanMode()"))
        assertTrue(bar.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)"))
        assertTrue(bar.contains("val visible by remember { derivedStateOf { currentAlpha() > 0f } }"))
    }

    @Test
    fun `the photos stay clear at rest, no bar and no title come in, the page starts under the status bar`() {
        val hero = main("ui/newui/AuraHomeHero.kt").substringAfter("internal fun rememberAuraHomeHeroTopFade(").substringBefore("\n}\n")
        assertTrue(hero.contains("return if (hero) heroFade else fallback"))
        assertTrue(main("ui/newui/AuraNovedadesScreen.kt").contains("rememberAuraHomeHeroTopFade(listState, portadaTop, portadaChrome) { 1f }"))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("rememberAuraHomeHeroTopFade(listState, heroCovers.isNotEmpty(), heroTopFadeChrome) { 1f }"))
        // Row 1151 (review): no account pill, so no frosted bar over these tabs at all (nor its title); the list starts right
        // under the status bar (the big title's own 8 dp above it, as Buscar's) and the strip covers the status bar and its run only.
        for (path in listOf("ui/newui/AuraNovedadesScreen.kt", "ui/screens/LiveRadioScreen.kt", "ui/newui/AuraLibraryTabs.kt")) {
            val src = main(path)
            assertFalse(path, src.contains("AuraFrostedTopBar("))
            assertFalse(path, src.contains("auraTopBarContentPadding()"))
            assertTrue(path, src.contains("auraTabContentTop()"))
            assertTrue(path, call(src, "AuraTopFadeBlur").contains("noBar = true,"))
            assertTrue(path, src.contains(".auraTopFadeSource(topFadeHaze, noBar = true)"))
        }
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("fun auraTabContentTop(): Dp = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()"))
        assertTrue(bar.contains(".height(if (noBar) auraTabContentTop() + FadeRun else auraTopBarHeight() + FadeRun)"))
        assertTrue(bar.contains(".height(inset + if (noBar) FadeRun else ScrimHeight)"))
        // The «sonando» bars hold still only under the shorter strip (rule 7, AuraTopFadeQuiet.kt).
        assertTrue(main("ui/newui/AuraTopFadeQuiet.kt").contains("(if (sourceNode?.noBar == true) FadeRun else AuraTopBarContentHeight + FadeRun).toPx()"))
        // The «Portada» photo and the Library's covers still start at the screen's top edge, pulled up by the list's own top.
        assertTrue(main("ui/newui/AuraNovedadesScreen.kt").contains(".auraHomeHeroPullUp(auraTabContentTop()),"))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("pullUp = insetPadding.calculateTopPadding() + auraTabContentTop(),"))
    }
}

package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 («los cortes en el fondo del diseño no pueden ser posibles»), photos of Inicio and the album page: a darker
 * rectangle behind the now-playing chip ending in a hard vertical edge at ~40 % of the width. Root cause: the TV screens are
 * laid out BELOW the top bar and painted their ground only there; under the bar the window's darker colour showed, except
 * where the faded artwork (which runs up under the bar) covered it — so the band ended exactly at the artwork's left side.
 * Every TV page now paints its ground from the top of the screen.
 */
class TvGroundGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `every TV page paints its ground up under the top bar`() {
        val design = main("ui/tv/TvDesign.kt")
        assertTrue(design.contains("internal fun Modifier.tvGround(): Modifier = this.drawBehind {"))
        assertTrue(design.contains("drawRect(color = TvColors.Ground, topLeft = Offset(0f, -bar), size = Size(size.width, size.height + bar))"))
        for (screen in listOf(
            "TvHomeScreen.kt", "TvLibraryScreen.kt", "TvSearchScreens.kt", "TvNovedadesScreen.kt", "TvCollectionScreens.kt", "TvArtistScreen.kt",
            "TvArtistItemsScreen.kt", "TvWrappedScreen.kt",
        )) {
            val src = main("ui/tv/$screen")
            assertTrue(screen, src.contains(".tvGround()"))
            assertFalse("$screen: a ground that stops under the bar", src.contains(".background(TvColors.Ground)"))
        }
    }

    @Test
    fun `the grounds are Spotify's neutral near-black and grey`() {
        // Owner 2026-12-03: «que los fondos oscuros en modo TV sean igual que los de Spotify» (sampled on his photos).
        assertTrue(TvColors.Ground.red == TvColors.Ground.green && TvColors.Ground.green == TvColors.Ground.blue)
        assertTrue(TvColors.GroundRaised.red == TvColors.GroundRaised.green && TvColors.GroundRaised.green == TvColors.GroundRaised.blue)
        val design = main("ui/tv/TvDesign.kt")
        assertTrue(design.contains("val Ground = Color(0xFF121212)"))
        assertTrue(design.contains("val GroundRaised = Color(0xFF333333)"))
        for (f in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty().filter { it.extension == "kt" && it.name != "TvDesign.kt" }) {
            assertFalse("${f.name}: a ground colour outside TvDesign.kt", Regex("""Color\(0x[0-9A-Fa-f]{8}\)""").containsMatchIn(f.readText()))
        }
    }

    @Test
    fun `the top bar has no plate of its own, never a band`() {
        // The TV guide (2026-12-03): the bar's 2-stop gradient was a band of its own; the top fade lives in the backdrop.
        val shell = main("ui/tv/TvShell.kt")
        val bar = shell.substringAfter("internal fun TvTopBar(").substringBefore("Layout(")
        assertTrue(bar.contains(".fillMaxWidth()"))
        assertFalse(bar.contains(".background("))
        assertTrue(bar.contains(".padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = TvTopBarTopInset)"))
    }

    @Test
    fun `the faded artwork reaches the ground on every side, with eased stops`() {
        val components = main("ui/tv/TvComponents.kt")
        val backdrop = components.substringAfter("internal fun TvBackdrop(").substringBefore("internal fun <T> rememberTvDebounced(")
        assertTrue(backdrop.contains("tvEasedStops(0.2f, 0.7f, TvColors.Ground, TvGroundClear)"))
        assertTrue(backdrop.contains("tvEasedStops(0.45f, 1f, TvGroundClear, TvColors.Ground)"))
        assertTrue(backdrop.contains("tvEasedStops(0f, 0.35f, TvColors.Ground.copy(alpha = 0.85f), TvGroundClear)"))
        assertFalse("never Color.Transparent in a TV scrim", backdrop.contains("Color.Transparent"))
        // Smoothstep: no kink at either end, monotone in between.
        val stops = tvEasedStops(0.2f, 0.7f, TvColors.Ground, TvGroundClear)
        assertEquals(TV_SCRIM_STEPS + 1, stops.size)
        assertEquals(0.2f, stops.first().first, 0.0001f)
        assertEquals(0.7f, stops.last().first, 0.0001f)
        assertEquals(1f, stops.first().second.alpha, 0.001f)
        assertEquals(0f, stops.last().second.alpha, 0.001f)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.second.alpha <= a.second.alpha + 1e-4f && b.first > a.first })
    }
}

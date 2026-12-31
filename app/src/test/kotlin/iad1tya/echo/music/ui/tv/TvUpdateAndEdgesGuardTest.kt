package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.echomusic.updater.UpdateBannerRules
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.Phase
import iad1tya.echo.music.ui.newui.AuraPalette
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2373 to 2375 (owner 2026-12-31): the TV's update card takes the remote, and no window of the TV is see-through. */
class TvUpdateAndEdgesGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @After
    fun phoneWindows() { AuraPalette.solidWindows = false }

    @Test
    fun `the card holds the remote while it asks, never while it downloads`() {
        assertEquals(setOf(Phase.WAITING, Phase.DOWNLOADING), Phase.entries.filterNot(UpdateBannerRules::takesRemote).toSet())
        assertTrue(UpdateBannerRules.keyMeantForPage(1_000L, 1_200L))
        assertFalse(UpdateBannerRules.keyMeantForPage(1_000L, 1_600L))
        val banner = main("echomusic/updater/UpdateBanner.kt")
        assertTrue(banner.contains("if (takesRemote) TvUpdateWindow(phase, onBack = { leftWithBack = true }, card = card) else card(null)"))
        assertTrue(banner.contains("LaunchedEffect(phase) { iad1tya.echo.music.ui.tv.tvLandOn(primary) }"))
    }

    @Test
    fun `every window is solid on the TV and keeps its glass on the phone`() {
        AuraPalette.solidWindows = true
        assertEquals(1f, AuraPalette.FloatingWindowPlate.alpha, 0f)
        AuraPalette.solidWindows = false
        assertTrue(AuraPalette.FloatingWindowPlate.alpha < 1f)
        assertEquals(1f, TvGlass.Menu.alpha, 0f)
        assertTrue(main("ui/utils/DeviceFormUi.kt").contains("val solid = DeviceFormResolution.usesTvShell(state.form)"))
    }

    @Test
    fun `the new version's notes leave room for the buttons and are read with the remote`() {
        val sheet = main("echomusic/changelog/WhatsNewAfterUpdateSheet.kt")
        assertTrue(sheet.contains("if (rememberIsTvOrCar()) minOf(420f, auraWindowInfo().heightDp - 310f).coerceAtLeast(120f).dp else 420.dp"))
        assertTrue(sheet.contains("Key.DirectionDown -> if (notesScroll.canScrollForward) step else 0f"))
    }

    /** Row 2374. */
    @Test
    fun `what leaves a row of the TV dissolves instead of being cut`() {
        assertEquals("a row that fits, or at rest", 0f to 0f, tvEdgeFades(0, 0, 80f))
        assertEquals(0.5f to 1f, tvEdgeFades(40, Int.MAX_VALUE, 80f))
        // The rows of whole large cards have an arrow instead (TvLargeRow).
        val plain = File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.extension == "kt" }
            .flatMap { file -> Regex("(?<!Tv)LazyRow\\(").findAll(file.readText()).map { file.name } }.sorted().toList()
        assertEquals(listOf("TvComponents.kt", "TvEdgeFade.kt"), plain)
    }
}

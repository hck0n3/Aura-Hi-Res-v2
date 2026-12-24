package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 2223 — owner 2026-12-24: «solo quiero un flotante que diga ver en el reproductor; que el flotante siempre sea de liquid glass
 * como la barra del reproductor». After a request plays, its page and its sheet show a floating pill that opens the player.
 */
class MusicRequestOpenPlayerPillTest {

    private fun src(name: String) = File("src/main/kotlin/com/music/echo/ui/newui/$name").readText()

    @Test
    fun `the pill wears the mini player's glass over the page's own layer and opens the player`() {
        val pill = src("AuraMusicRequestOpenPlayer.kt")
        // The bars' policy: always liquid glass, save the Modo alto rendimiento (row 1051).
        assertTrue(pill.contains("val config = LocalGlassEffectConfig.current.auraBarsGlass()"))
        assertTrue(pill.contains("AuraFixedGlass.on -> Modifier.auraFixedLiquidGlass(shape = AuraShapes.Pill, config = config, backdrop = backdrop)"))
        assertTrue(pill.contains("stringResource(R.string.music_request_open_player)"))

        val page = src("AuraMusicRequestPortada.kt")
        assertTrue(page.contains(".then(if (docked) Modifier.layerBackdrop(pageBackdrop) else Modifier)"))
        assertTrue(page.contains("if (docked && !fieldFocused && playing != null) {"))
        assertTrue(page.contains("backdrop = pageBackdrop,"))
        // The pill is a sibling of the recorded column, never inside it (row 281): it comes after the column closes.
        val column = page.indexOf(".then(if (docked) Modifier.layerBackdrop(pageBackdrop) else Modifier)")
        val dockedField = page.indexOf(".onSizeChanged { dockedHeight = it.height }")
        val pillAt = page.indexOf("AuraMusicRequestOpenPlayerPill(")
        assertTrue(column in 0 until dockedField && dockedField < pillAt)

        val sheet = src("AuraMusicRequest.kt")
        assertTrue(sheet.contains("val openPlayerShown = onOpenPlayer != null && !tv && last != null && !working && playing != null"))
        assertTrue(sheet.contains(".then(if (openPlayerShown) Modifier.layerBackdrop(sheetBackdrop) else Modifier)"))
        assertTrue(sheet.contains("onOpenPlayer = { onDismiss(); PlayerOpenRequest.request() })"))

        for (dir in listOf("values", "values-es")) {
            assertTrue(File("src/main/res/$dir/echo_strings.xml").readText().contains("name=\"music_request_open_player\""))
        }
    }
}

package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 521 / 532 — the player's cover is lifted off the ground by the owner's chosen look, option F (2026-10-30): a light
 * rim, a short soft shadow and a glow in the cover's own colour. Smooth platform shadows; no stacked layers, no blur.
 */
class CoverShadowGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val source: String
        get() = File(root, "app/src/main/kotlin/com/music/echo/ui/player/Thumbnail.kt").readText()

    private fun dp(s: String, name: String) = Regex("val $name = (\\d+(?:\\.\\d+)?)\\.dp").find(s)!!.groupValues[1].toFloat()

    /**
     * Owner 2026-12-02 («quiero que la portada se vea exacto como las de Tidal, su estilo, sombreado, todo»): the rim, the sheen and
     * the coloured glow of rows 532/560 are gone; one soft, deep, DARK platform shadow lifts the cover, as Tidal draws it.
     */
    @Test
    fun `the cover wears the single soft dark Tidal shadow, with no blur or render effect`() {
        val s = source
        assertTrue(s.contains("private fun Modifier.coverLift("))
        assertEquals("tarjeta y estilo Apple Music comparten un único punto de uso", 1, Regex("Modifier\\.coverLift\\(coverShape\\)").findAll(s).count())
        val fn = s.substring(s.indexOf("private fun Modifier.coverLift("), s.indexOf("private fun Modifier.coverLift(") + 600)
        assertTrue("batería/calor: sombra de plataforma, nada de desenfoque", !fn.contains(".blur(") && !fn.contains("RenderEffect"))
        assertTrue("una sola sombra oscura", fn.contains("ambientColor = Color.Black") && fn.contains("spotColor = Color.Black"))
        assertTrue("sin filo ni brillo encima de la portada", !fn.contains(".border(") && !fn.contains("drawOutline"))
        assertTrue("sombra suave, no un recuadro (≤ 24 dp)", dp(s, "COVER_SHADOW_ELEVATION") <= 24f)
    }

    @Test
    fun `the cover leaves room for its shadow so the slot never clips it into a square edge (row 538)`() {
        val s = source
        val room = dp(s, "COVER_SHADOW_ROOM")
        val shadow = dp(s, "COVER_SHADOW_ELEVATION")
        assertTrue("la sombra cabe en el margen reservado", shadow <= room)
        assertTrue(s.contains("val slotCap = (maxHeight - COVER_SHADOW_ROOM * 2).coerceAtLeast(0.dp)"))
        // Owner 2026-12-02: the song-change container must not clip the glow either.
        assertTrue(s.contains(".using(androidx.compose.animation.SizeTransform(clip = false))"))
    }
}

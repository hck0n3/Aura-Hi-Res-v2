package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Fila 355 (dueño 2026-10-08): "no me gusta cómo se ve el corte al final de las portadas". */
class AuraHeroFadeTest {

    @Test
    fun `the hero is opaque at the top and fully transparent at the very bottom`() {
        val stops = heroDissolveStops(HERO_DISSOLVE_FRACTION)
        assertEquals(0f, stops.first().first, 0f)
        assertEquals(1f, stops.first().second.alpha, 0f)
        assertEquals(1f, stops.last().first, 1e-6f)
        assertEquals(0f, stops.last().second.alpha, 1e-6f)
        // Stays opaque until the dissolve starts, then only ever gets more transparent.
        assertEquals(1f - HERO_DISSOLVE_FRACTION, stops[1].first, 1e-6f)
        assertEquals(1f, stops[1].second.alpha, 1e-6f)
        stops.toList().zipWithNext().forEach { (a, b) ->
            assertTrue(b.first >= a.first)
            assertTrue(b.second.alpha <= a.second.alpha + 1e-6f)
        }
    }

    @Test
    fun `every full-bleed hero dissolves instead of ending on a flat colour`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        listOf("AuraArtistScreen.kt", "AuraAlbumScreen.kt", "AuraOnlinePlaylistScreen.kt").forEach { name ->
            val text = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/$name").readText()
            assertTrue("$name: hero must use auraHeroDissolve()", text.contains(".auraHeroDissolve()"))
            assertTrue(
                "$name: the hero scrim must not end on an opaque flat Ground (that was the visible cut)",
                !text.contains("colors = listOf(Color.Transparent, AuraPalette.Ground),"),
            )
        }
    }

    /** Row 1029 review 2: the new design's BitChord artist header ends on an opaque scrim stop, so it must dissolve too. */
    @Test
    fun `the BitChord artist header dissolves into the page from where its scrim starts`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        val text = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordArtist.kt").readText()
        val header = text.substringAfter("internal fun AuraBitChordArtistHeader(").substringBefore("\n}\n")
        assertTrue(header.contains(".auraHeroDissolve(fadeFraction = AURA_BITCHORD_HEADER_DISSOLVE)"))
        // The dissolve sits on the photo's own box, so the scrim and the video under it dissolve with it.
        assertTrue(header.indexOf(".auraHeroDissolve(") < header.indexOf("AuraCover("))
        // It covers the whole scrim ramp (the scrim starts 45 % down): fraction ≥ 0.55.
        val fraction = Regex("""AURA_BITCHORD_HEADER_DISSOLVE = ([0-9.]+)f""").find(text)!!.groupValues[1].toFloat()
        assertTrue(fraction >= 0.55f && fraction <= 1f)
    }
}

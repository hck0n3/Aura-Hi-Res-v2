package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1022 — owner 2026-12-09: «investigues las paletas de colores que utiliza TIDAL para cambiar con las portadas y los
 * reemplaces en Aura» and «los mismos colores que maneja el reproductor en pantalla completa ahora sean esos mismos colores
 * para todo Aura»: with the new design, every screen wears the song playing's flat TIDAL-like ground, the player's own.
 *
 * Pinned as source text: where the flat ground is computed (once per cover, off the main thread), that the new design follows
 * the song playing and not the screen's cover, that the ground is flat, that the screens drop the bloom only then, that the
 * player gets it through [AuraPalette.Ground] untouched, and that the previous design and the TV keep their path.
 */
class AuraFlatGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the flat ground is extracted once per cover, off the main thread, with the bloom's own decode`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        val extract = bloom.substringAfter("internal suspend fun extractAuraBloom(").substringBefore("fun Modifier.auraBloom(")
        assertTrue(extract.contains("val flatGround = withContext(Dispatchers.Default) {"))
        assertTrue(extract.contains("AuraFlatGround.groundArgb(pixels)"))
        assertTrue(extract.contains("flatGround = Color(flatGround),"))
        assertTrue(bloom.contains("val flatGround: Color? = null,"))
    }

    @Test
    fun `new design only, not on TV or car - it follows the song playing and the ground is flat`() {
        val palette = main("ui/newui/AuraPalette.kt")
        val sync = palette.substringAfter("fun AuraPaletteSync() {").substringBefore("internal const val GROUND_TRANSITION_MS")
        assertTrue(sync.contains("val newDesignOn by rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)"))
        assertTrue(sync.contains("val isTvOrCar = rememberIsTvOrCar()"))
        assertTrue(sync.contains("val flatNewDesign = newDesignOn && !isTvOrCar"))
        assertTrue("row 360 stays for the previous design", sync.contains("val focus = if (flatNewDesign) null else AuraCoverFocus.active"))
        assertTrue(sync.contains("else if (flatNewDesign) entry.flatGround ?: Color(AuraFlatGround.FALLBACK_ARGB)"))
        assertTrue("AMOLED and a custom Fondo still win", sync.contains("if (entry == null || pureBlack || customRoles.background != null) null"))
        assertTrue("the previous design keeps its own ground", sync.contains("else entry.ground ?: auraArtworkGround(entry.accentSeed)"))
        assertTrue("flat: bottom == top", sync.contains("if (artworkGround == null || flatNewDesign) artworkGround else artworkEntry?.groundBottom ?: artworkGround"))
        assertTrue(sync.contains("flatGround = flatNewDesign && artworkGround != null,"))
        assertTrue("the 1 s ease on a track change is kept", sync.contains("animate = true,"))
        assertTrue(palette.contains("val FlatGround: Boolean get() = flatCoverGround"))
    }

    @Test
    fun `the screens are that one flat colour, the player reads the same ground, the TV never reads it`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        assertTrue(bloom.contains(".auraBloom(colors, intensity, followsFlatGround = true)"))
        assertTrue("faded in the cache block, not per frame", bloom.contains("val a = intensity.coerceIn(0f, 1f) * (if (followsFlatGround) AuraPalette.ScreenBloom else 1f)"))
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue("the chrome glass is a step of the flat colour", palette.contains("else if (flatCoverGround) WindowGlassTint"))
        assertTrue(main("ui/newui/AuraShell.kt").contains("if (flatPill) AuraGroundRecipe() else auraPillRecipe(ground.recipe)"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("    base: Color = AuraPalette.Ground,"))
        assertTrue(player.contains("baseBottom: Color = if (base == AuraPalette.Ground) AuraPalette.GroundBottom else base,"))
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            val src = it.readText()
            assertFalse(it.name, src.contains("AuraFlatGround") || src.contains("FlatGround") || src.contains("flatGround"))
        }
    }
}

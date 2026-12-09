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
 * Pinned as source text: where the flat ground is computed (once per cover, off the main thread, bounded, only when the new
 * design asks for it), that it follows the song playing only while it is really in force, that the ground is flat, that the
 * screens and the pill fade their bloom with the ground's ease, that the chrome glass keeps the rows 341/417 ceiling, that the
 * player (any width) gets it through [AuraPalette.Ground], and that the previous design and the TV keep their path.
 */
class AuraFlatGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the flat ground is extracted once per cover, off the main thread, bounded, and only when asked`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        val extract = bloom.substringAfter("internal suspend fun extractAuraBloom(").substringBefore("fun Modifier.auraBloom(")
        assertTrue("off by default (the TV wash never pays for it)", extract.contains("    withFlatGround: Boolean = false,"))
        assertTrue(extract.contains("val flatGround = if (!withFlatGround) null else withContext(Dispatchers.Default) {"))
        assertTrue("≤ MAX_SAMPLES pixels", extract.contains("val stride = AuraFlatGround.sampleStep(width, height)"))
        assertTrue("one row buffer, no per-pixel allocation", extract.contains("bitmap.getPixels(row, 0, width, 0, y, width, 1)"))
        assertTrue(extract.contains("AuraFlatGround.groundArgb(samples, n)"))
        assertTrue(extract.contains("flatGround = flatGround?.let { Color(it) },"))
        assertTrue(bloom.contains("val flatGround: Color? = null,"))
        assertTrue(bloom.contains("extractAuraBloom(context, thumbnailUrl, withFlatGround = flatGroundWanted)"))
        assertTrue(main("ui/tv/TvComponents.kt").contains("extractAuraBloom(context, art.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX))"))
    }

    @Test
    fun `new design only, not on TV or car - it follows the song playing only while the flat ground is in force`() {
        val palette = main("ui/newui/AuraPalette.kt")
        val sync = palette.substringAfter("fun AuraPaletteSync() {").substringBefore("internal const val GROUND_TRANSITION_MS")
        assertTrue(sync.contains("val newDesignOn by rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)"))
        assertTrue(sync.contains("val isTvOrCar = rememberIsTvOrCar()"))
        assertTrue(sync.contains("val flatNewDesign = newDesignOn && !isTvOrCar"))
        assertTrue(sync.contains("SideEffect { AuraBloomCache.flatGroundWanted = flatNewDesign }"))
        // Row 1028 (owner 2026-12-09, «el fondo… negro… solo cuando no está reproduciendo nada, o cuando no está dentro de algún
        // artista/playlist/EP/single»): the flat colour's cover is the page's own (artist, album, playlist) else the song
        // playing's, and with neither the new design is BitChord's black instead of going back to the previous colours. These
        // lines replace row 1022's song-only versions (`ensureFlat(context, playingId, playingUrl)`, `playingEntry`,
        // `flatEntry != null && …`); everything else row 1022 pins here is unchanged.
        assertTrue(sync.contains("val pageCover = if (flatNewDesign) AuraCoverFocus.active?.takeIf { it.page } else null"))
        assertTrue(sync.contains("val flatKey = pageCover?.key ?: playingId"))
        assertTrue(sync.contains("val flatUrl = pageCover?.url ?: playingUrl"))
        assertTrue(sync.contains("AuraBloomCache.ensureFlat(context, flatKey, flatUrl)"))
        assertTrue(sync.contains("val flatEntry = if (flatNewDesign) flatSource?.takeIf { it.flatGround != null } ?: heldFlatEntry[0] else null"))
        assertTrue("AMOLED and a custom Fondo still win", sync.contains("val flatInForce = flatNewDesign && !pureBlack && customRoles.background == null"))
        assertTrue("nothing to show: BitChord's black", sync.contains("if (flatInForce && entry == null) BitChordPageBlack"))
        assertTrue(palette.contains("internal val BitChordPageBlack = Color(0xFF000000)"))
        assertTrue("no darker step under black", palette.contains("if (flatCoverGround && it == BitChordPageBlack) AmoledGroundRaised"))
        // Row 1028 («ya no quiero nada de los anteriores colores»): outside the open player the accents, the ink and the
        // timeline are that flat tone too; the open player keeps the previous recipe of the song playing.
        assertTrue(sync.contains("val flatTone = if (flatInForce && !AuraCoverFocus.playerExpanded) artworkEntry?.flatGround else null"))
        assertTrue(sync.contains("flatTone != null -> AuraAccent.fromFlatTone(flatTone, ground)"))
        assertTrue(sync.contains("val inkSeed = flatTone ?: artworkSeed"))
        assertTrue(sync.contains("if (flatTone != null) return@remember null"))
        assertTrue(palette.contains("return AuraAccent(primary = accent, secondary = accent, tertiary = accent)"))
        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(novedades.contains("val flatTone = if (AuraPalette.FlatGround) entry?.flatGround else null"))
        assertTrue(novedades.contains("val glow = flatTone ?: entry?.accentSeed ?: AuraPalette.Teal"))
        assertTrue("row 360 stays whenever the flat colour is not in force", sync.contains("val focus = if (flatInForce) null else AuraCoverFocus.active"))
        assertTrue(sync.contains("val artworkEntry = if (flatInForce) flatEntry else cachedEntry ?: if (wantsCover && !gaveUp) heldEntry[0] else null"))
        assertTrue(sync.contains("else if (flatInForce) entry.flatGround ?: Color(AuraFlatGround.FALLBACK_ARGB)"))
        assertTrue(sync.contains("if (entry == null || pureBlack || customRoles.background != null) null"))
        assertTrue("the previous design keeps its own ground", sync.contains("else entry.ground ?: auraArtworkGround(entry.accentSeed)"))
        assertTrue("flat: bottom == top", sync.contains("if (artworkGround == null || flatInForce) artworkGround else artworkEntry?.groundBottom ?: artworkGround"))
        assertTrue(sync.contains("flatGround = flatInForce,"))
        assertTrue("the 1 s ease on a track change is kept", sync.contains("animate = true,"))
        assertTrue(palette.contains("val FlatGround: Boolean get() = flatCoverGround"))
    }

    @Test
    fun `the screens and the pill fade to the flat colour, the chrome glass keeps its ceiling, the player reads the same ground`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        assertTrue(bloom.contains(".auraBloom(colors, intensity, followsFlatGround = true)"))
        assertTrue("faded in the cache block, not per frame", bloom.contains("val a = intensity.coerceIn(0f, 1f) * (if (followsFlatGround) AuraPalette.ScreenBloom else 1f)"))
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue("rows 341/417 ceiling on the flat glass", palette.contains("else if (flatCoverGround) flatGlassTintOf(WindowGlassTint, NavInactive)"))
        assertTrue(palette.contains("while ((glass.luminance() > COVER_GLASS_MAX_LUMINANCE || navTooFaint()) && steps++ < 48) {"))
        assertTrue("the raised step goes darker on the flat ground", palette.contains("if (flatCoverGround) Color.Black.copy(alpha = FLAT_RAISED_SHADE).compositeOver(it)"))
        assertTrue("the glass eases with the ground", palette.contains("val from = fromCoverGlass ?: return target"))
        assertTrue("row 341 outside the player", palette.contains("flatTextAlphasOn(roles.onBackground ?: artworkInk ?: BrandOnGround, artworkGround)"))
        assertTrue(palette.contains("val Default = AuraTextAlphas(muted = 0.58f, faint = 0.55f, ghost = 0.54f)"))
        assertTrue(palette.contains("internal const val FLAT_TEXT_MIN_CONTRAST = 4.5f"))
        assertTrue(palette.contains("roleOverrides.onSurfaceVariant ?: OnGround.copy(alpha = textAlphas.muted)"))
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("val pillFade = if (flatPillStyle) AuraPalette.ScreenBloom else 1f"))
        assertTrue(shell.contains("if (pillFlat) AuraGroundRecipe() else auraPillRecipe(ground.recipe)"))
        assertTrue(shell.contains("scrim = if (pillHasArtwork) 0.45f * pillFade else 0f,"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("    base: Color = AuraPalette.Ground,"))
        assertTrue(player.contains("baseBottom: Color = if (base == AuraPalette.Ground) AuraPalette.GroundBottom else base,"))
        assertTrue("wide windows too", player.contains("recipe = auraNewDesignGroundRecipe(newDesignOn && !isTvOrCar, ground.style, ground.recipe),"))
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            val src = it.readText()
            assertFalse(it.name, src.contains("AuraFlatGround") || src.contains("FlatGround") || src.contains("flatGround"))
        }
    }
}

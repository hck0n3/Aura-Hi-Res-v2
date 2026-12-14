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
 * design asks for it), that it follows the song playing only while it is really in force, that the palette's ground is ONE flat
 * colour (row 1131: the grounds paint their depth, light and grain over it — [AuraDeepGroundGuardTest]), that the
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
        assertTrue(bloom.contains("extractAuraBloom(context, thumbnailUrl, withFlatGround = flatGroundWanted, listArt = AuraCoverFocus.isListArt(mediaId))"))
        // Row 1236 fourth review: the TV wash passes its list flag, still never the flat ground.
        assertTrue(main("ui/tv/TvComponents.kt").contains("extractAuraBloom(context, art.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX), listArt = listArt, onStoredPicture = { standIn = true })"))
        assertFalse(main("ui/tv/TvComponents.kt").contains("withFlatGround"))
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
        // Row 1028 review (2nd, replacing the 1st review's `pageCover` gated on `playerCoversPage`): the page keeps its own cover
        // under and beside the player; what follows the song from the first frame the player shows (sheet not collapsed, or the
        // split pane) is the PALETTE — ink, accents, timeline, raised step — and that switch is cut in one write, never eased
        // (no whole-app 16-step recolour during the sheet's drag, no page accents on the open player).
        // Owner 2026-12-11: browsing an album/playlist/EP/artist keeps that page's cover colours even while another song
        // plays; Inicio and the fullscreen player still follow the song ([LoadedSongGroundGuardTest]).
        assertTrue(sync.contains("val pageCover = if (flatNewDesign) AuraCoverFocus.screen?.takeIf { it.page } else null"))
        assertFalse(sync.contains("songHasNoColour"))
        assertTrue(sync.contains("val playerShown = flatInForce && (AuraCoverFocus.playerCoversPage || AuraCoverFocus.playerBesidePage)"))
        assertTrue(sync.contains("playerShown = playerShown,"))
        assertTrue(palette.contains("val switched = Snapshot.withoutReadObservation { playerShownNow } != playerShown"))
        assertTrue(palette.contains("val ease = animate && !switched"))
        assertTrue(palette.contains("if (!ease && transition < 1f) transition = 1f"))
        assertTrue(sync.contains("val flatKey = pageCover?.key ?: playingId"))
        assertTrue(sync.contains("val flatUrl = pageCover?.url ?: playingUrl"))
        assertTrue(sync.contains("val flatEntry = rememberAuraFlatEntry(AURA_FLAT_PAGE, flatKey, flatUrl, flatNewDesign)"))
        assertTrue(sync.contains("val songFlatEntry = rememberAuraFlatEntry(AURA_FLAT_SONG, playingId, playingUrl, flatNewDesign)"))
        assertTrue(sync.contains("AuraBloomCache.ensureFlat(context, key, url)"))
        // Row 1028 review (2nd): the hold and the 4 s give-up are ONE per role for every AuraPaletteSync copy (they replace the
        // per-copy `heldFlatEntry` / `flatGaveUp` remembers this guard pinned before), so no copy paints another colour.
        assertTrue(sync.contains("return if (enabled) AuraFlatHold.resolve(role, cover, flatSource) else null"))
        assertTrue(sync.contains("if (AuraBloomCache.entry(key)?.flatGround == null) AuraFlatHold.giveUp(role, cover)"))
        assertTrue(palette.contains("internal object AuraFlatHold {"))
        assertFalse("no per-copy hold any more", sync.contains("heldFlatEntry") || sync.contains("flatGaveUp"))
        assertTrue("AMOLED and a custom Fondo still win", sync.contains("val flatInForce = flatNewDesign && !pureBlack && customRoles.background == null"))
        assertTrue("nothing to show: BitChord's black", sync.contains("if (flatInForce && entry == null) BitChordPageBlack"))
        assertTrue(palette.contains("internal val BitChordPageBlack = Color(0xFF000000)"))
        assertTrue("no darker step under black", palette.contains("if (flatCoverGround && it == BitChordPageBlack) AmoledGroundRaised"))
        // Row 1028 («ya no quiero nada de los anteriores colores»): the accents, the ink and the timeline are always the flat tone
        // in force — the open player included (review: never the previous recipe in the new design); they ease with the ground.
        assertTrue(sync.contains("val flatTone = if (flatInForce) artworkEntry?.flatGround else null"))
        assertTrue(palette.contains("if (ease && groundMoves && flatGround && (accentTarget != next || fromAccent != null)) {"))
        assertTrue("one accent per step, not per frame", palette.contains("accent = if (next >= 1f) accentTarget else AuraAccent.mix(from, accentTarget, next)"))
        // Row 1028 review: the player (and its queue) paint the song playing's tone, also beside a page in a split pane, and the
        // ink / accents / text steps read on both grounds there.
        assertTrue(sync.contains("val playerGround = if (flatInForce) songFlatEntry?.flatGround ?: BitChordPageBlack else null"))
        assertTrue(sync.contains("val pageGround = if (flatInForce) flatEntry?.flatGround ?: BitChordPageBlack else null"))
        assertTrue("2nd review: the split pane's other ground is the page's", sync.contains("val besideGround = if (AuraCoverFocus.playerBesidePage) pageGround else null"))
        assertTrue(sync.contains("val ground = if (besideGround != null && besideGround.luminance() > screenGround.luminance()) besideGround else screenGround"))
        assertTrue(palette.contains(".atLeast(besideGround?.let { flatTextAlphasOn(roles.onBackground ?: artworkInk ?: BrandOnGround, it) })"))
        assertTrue(palette.contains("get() = playerGroundTarget?.let { eased(fromPlayerGround, it) } ?: Ground"))
        val playerSrc = main("ui/newui/AuraPlayer.kt")
        assertTrue(playerSrc.contains("                base = AuraPalette.PlayerGround,\n                motion = AURA_PLAYER_GROUND_MOTION,"))
        assertTrue(playerSrc.contains("snapshotFlow { !state.isCollapsed }.collect { open ->"))
        assertTrue(playerSrc.contains("AuraCoverFocus.playerCoversPage = open && !inSplitPane"))
        assertTrue(playerSrc.contains("AuraCoverFocus.playerBesidePage = open && inSplitPane"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("base = AuraPalette.PlayerGround,"))
        // Row 1028 review (2nd): the PAGES keep their own ground under and beside the player — the fill every screen paints, and
        // the detail pages' own plates and scrims — while a screen inside the player (its lyrics) paints the song's.
        assertTrue(sync.contains("pageGround = pageGround,"))
        assertTrue(palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it) } ?: Ground"))
        val bloomSrc = main("ui/newui/AuraBloom.kt")
        assertTrue(bloomSrc.contains("    val topColor = AuraPalette.PageGround\n    val bottomColor = AuraPalette.PageGroundBottom"))
        assertTrue(bloomSrc.contains(".then(if (onPlayer) Modifier.auraPlayerGroundFill(smoothPlayerGround) else Modifier.auraGroundFill())"))
        // Row 1047: the song's ground on the unquantised ease, read while drawing.
        // Row 1148: read while drawing (no longer in the cache block, which rebuilt on every frame of the ease).
        assertTrue(bloomSrc.contains("if (!deep) drawRect(if (smooth) AuraPalette.PlayerGroundDrawn else AuraPalette.PlayerGround)"))
        assertTrue(bloomSrc.contains("return if (smooth) AuraPalette.PlayerGroundDrawn else top"))
        assertTrue(main("ui/newui/AuraLyricsScreen.kt").contains(".auraScreenBackground(bloom, intensity = 0.55f, onPlayer = true),"))
        // Row 1065 (review, owner's «se notan los cuadros»): the scrims, strips and plates over the page read its tone WHILE DRAWING,
        // on the same per-frame ease as the ground under them — no step against it, no recomposition.
        listOf("AuraArtistScreen.kt", "AuraAlbumScreen.kt", "AuraOnlinePlaylistScreen.kt").forEach { name ->
            val page = main("ui/newui/$name")
            assertTrue(name, page.contains("colors = listOf(Color.Transparent, AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)),"))
            assertFalse(name, page.contains("AuraPalette.Ground.copy(alpha = HERO_SCRIM_ALPHA)"))
            assertFalse(name, page.contains("AuraPalette.PageGround.copy("))
        }
        // The artist page's tone is read by its leaves since row 1029 review 4 (the top fade, the header's foot while drawing).
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("        pageColor = { AuraPalette.PageGroundDrawn },"))
        assertTrue(main("ui/newui/AuraBitChordArtist.kt").contains("val pageColor = AuraPalette.PageGroundDrawn"))
        assertTrue(main("ui/newui/AuraAlbumScreen.kt").contains(".drawBehind { drawRect(AuraPalette.PageGroundDrawn.copy(alpha = plateAlpha)) }"))
        // Release pages (row 1030) are drawn by their own top chrome: its strip and the type chip keep the page's tone too.
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("pageColor = { AuraPalette.PageGroundDrawn }, topFadeAlpha = topFadeAlpha, phoneDetail = auraDetailTopFadeOn())"))
        assertTrue(release.contains(".drawBehind { drawRect(AuraPalette.PageGroundDrawn.copy(alpha = 0.78f)) }"))
        assertFalse(release.contains("pageColor = { AuraPalette.GroundDrawn },"))
        assertTrue(sync.contains("flatTone != null -> AuraAccent.fromFlatTone(flatTone, ground)"))
        assertTrue(sync.contains("val inkSeed = flatTone ?: artworkSeed"))
        assertTrue(sync.contains("if (flatTone != null) return@remember null"))
        assertTrue(palette.contains("return AuraAccent(primary = accent, secondary = accent, tertiary = accent)"))
        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(novedades.contains("val flatTone = if (AuraPalette.FlatGround) entry?.flatGround else null"))
        assertTrue(novedades.contains("val glow = flatTone ?: entry?.accentSeed ?: AuraPalette.Teal"))
        assertTrue("row 360 stays whenever the flat colour is not in force", sync.contains("val focus = if (flatInForce) null else AuraCoverFocus.active"))
        assertTrue(sync.contains("val artworkEntry = if (flatInForce) (if (playerShown) songFlatEntry else flatEntry) else cachedEntry ?: if (wantsCover && !gaveUp) heldEntry[0] else null"))
        assertTrue(sync.contains("else if (flatInForce) entry.flatGround ?: Color(AuraFlatGround.FALLBACK_ARGB)"))
        assertTrue(sync.contains("if (entry == null || pureBlack || customRoles.background != null) null"))
        assertTrue("the previous design keeps its own ground", sync.contains("else entry.ground ?: auraArtworkGround(entry.accentSeed)"))
        // Row 1131: still the palette's data — the deep ground's gradient is painted over the tone, not a second colour here.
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

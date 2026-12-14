package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.saveable.SaverScope
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-05 (row 940): «Modo TV: el Inicio está muy apagado; si pones fondos hazlo más pro con degradados, que no se vea
 * solo el recorte de la imagen tosco. Los fondos del Inicio de la nada desaparecen … el Inicio está sin fondo hasta que paso por
 * la sección de Para ti». Root cause: Inicio's focus started at null and only the cards wrote it — the first one being «Para ti»;
 * a card without artwork crossfaded the backdrop to nothing; the picture ended on the flat ground. Inicio now starts on the hero
 * shelf's first card, keeps the last artwork, and the picture dissolves into the artwork's own colours, painted once. The song's
 * Canvas plays in the TV player only.
 */
class TvHomeBackdropGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Inicio has its backdrop and hero before the remote reaches a card, and never loses them by itself`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        // Seeded from the hero shelf, whatever its kind; a newer feed's first card while the remote has chosen none.
        assertTrue(home.contains("val heroSeed = feed.hero?.firstOrNull()?.toTvTile(kinds)"))
        assertTrue(home.contains("if (heroSeed != null && !chosen) focus.value = heroSeed"))
        assertFalse("the focus never starts empty again", home.contains("mutableStateOf<TvTile?>(null)"))
        // Review: «chosen» is its own flag, never «the focus equals the seed» (the remote on the first card would be moved by a
        // newer feed); every card that writes the focus sets it.
        assertFalse(home.contains("seeded"))
        val cardWrites = home.lines().filter { it.contains("onFocused") && it.contains("focus.value = ") }
        assertTrue(cardWrites.isNotEmpty())
        assertTrue(cardWrites.joinToString("\n"), cardWrites.all { it.contains("; chosen = true }") })
        // Review: both kept across navigation, so coming back draws the card the remote left from the first frame, never the
        // seed and then a jump to the restored card.
        assertTrue(home.contains("val focus = rememberSaveable(stateSaver = TvFocusTileSaver) { mutableStateOf(heroSeed) }"))
        assertTrue(home.contains("var chosen by rememberSaveable { mutableStateOf(false) }"))
        // A card without artwork keeps the one behind it.
        assertTrue(home.contains("LaunchedEffect(heroTile?.artworkUrl) { heroTile?.artworkUrl?.let { lastArt = it } }"))
        assertTrue(home.contains("TvBackdrop(url = heroTile?.artworkUrl ?: lastArt, modifier = Modifier.tvBleedUnderTopBar(), wash = true, listArt = backdropListArt)"))
        // Row 1236 fourth review: a list card's own picture is its first cover on the backdrop and in the wash, as on the card.
        assertTrue(home.contains("val backdropListArt = if (heroTile?.artworkUrl != null) heroTile.listArt else lastListArt"))
        assertTrue(home.contains("LaunchedEffect(heroTile?.artworkUrl, heroTile?.listArt) { if (heroTile?.artworkUrl != null) lastListArt = heroTile.listArt }"))
        // The hero still reads the same focus (the fold, row of TvHomeHeroFoldGuardTest, is untouched).
        assertTrue(home.contains("TvHomeHero(focus, Modifier.tvFoldedHeight(TvHomeHeroHeight) { heroHeight.value })"))
    }

    @Test
    fun `the focused card survives navigation with what the backdrop and the hero draw`() {
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any) = true
        }
        val tile = TvTile(key = "k", title = "t", subtitle = null, artworkUrl = "https://a/b", round = true, description = "d")
        val saved = with(TvFocusTileSaver) { scope.save(tile) }
        assertNotNull(saved)
        assertEquals(tile, TvFocusTileSaver.restore(saved!!))
        // Row 1236 fifth review: a list card keeps its cut across navigation; a state saved before the flag existed still loads.
        val list = TvTile(key = "l", title = "t", subtitle = null, artworkUrl = "https://yt3.ggpht.com/abc=s576", description = null, listArt = true)
        val savedList = with(TvFocusTileSaver) { scope.save(list) }
        assertEquals(list, TvFocusTileSaver.restore(savedList!!))
        assertEquals(true, TvFocusTileSaver.restore(savedList)?.listArt)
        val older = listOf("k", "t", null, "https://a/b", true, "d")
        assertEquals(tile, TvFocusTileSaver.restore(older))
        assertEquals(false, TvFocusTileSaver.restore(older)?.listArt)
        // No card yet: nothing saved, so the screen starts again from the seed.
        assertNull(with(TvFocusTileSaver) { scope.save(null) })
    }

    @Test
    fun `the wash is the artwork's colours painted once, and the picture dissolves into it`() {
        val components = main("ui/tv/TvComponents.kt")
        val backdrop = components.substringAfter("internal fun TvBackdrop(").substringBefore("internal fun <T> rememberTvDebounced(")
        assertTrue(backdrop.contains("if (wash) TvCoverWash(url, listArt, washAgain)"))
        // The same fades cut the picture's own alpha over the wash (a layer of its own), and cover it elsewhere as before.
        assertTrue(backdrop.contains("Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)"))
        assertTrue(backdrop.contains("val fade = if (wash) BlendMode.DstOut else BlendMode.SrcOver"))
        assertTrue(backdrop.contains("drawRect(toContent, blendMode = fade)") && backdrop.contains("drawRect(toBottom, blendMode = fade)"))
        // The top fade runs the full width over the wash, at the picture's height; its stops are remembered (no rebuild per move).
        assertTrue(backdrop.contains("val topStops = remember { tvEasedStops(0f, 0.35f, TvColors.Ground.copy(alpha = 0.85f), TvGroundClear) }"))
        assertTrue(backdrop.contains("endY = size.height * heightFraction"))
        // One extraction per artwork, outside the shared cache (browsing must not push the playing song's colours out).
        val wash = components.substringAfter("private fun TvCoverWash(")
        assertTrue(wash.contains("extractAuraBloom(context, art.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX), listArt = listArt, onStoredPicture = { standIn = true })"))
        assertFalse(components.contains("AuraBloomCache"))
        // Painted once into a small bitmap per size, drawn as one image; nothing on the ambient clock.
        assertTrue(wash.contains("val raster = tvWashRaster(shown, size)"))
        assertTrue(wash.contains("onDrawBehind { drawImage(raster, dstSize = target) }"))
        assertFalse(components.contains("AuraAmbientMotion") || components.contains("auraBloom("))
        assertEquals(256, TV_WASH_RASTER_PX)
        assertTrue(main("ui/newui/AuraBloom.kt").contains("internal suspend fun extractAuraBloom("))
        // Only Inicio's backdrop washes: the album, list, artist and Novedades backdrops are as they were (their pages keep the
        // playing / own cover's tint of the 2.0.70-beta1, `Modifier.tvCoverWash`).
        val washers = File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()
            .filter { it.extension == "kt" && it.readText().contains("wash = true") }
            .map { it.name }
        assertEquals(listOf("TvHomeScreen.kt"), washers)
        // Merged with that branch: Inicio has ONE colour, this one; never the playing cover's tint painted over it.
        val home = main("ui/tv/TvHomeScreen.kt")
        assertFalse(home.contains(".tvCoverWash(") || home.contains("rememberTvPlayingTint()"))
    }

    @Test
    fun `the song's Canvas plays in the TV player only, behind its switch, heat and battery saver`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("val canvasWanted = canvasAllowed && !videoMode && !showLyrics && !infoOpen && !queueOpen && !isCasting"))
        // Owner 2026-12-06 (row 987, «que salga en la TV siempre»): the switch, heat and battery saver gate it; «Modo alto
        // rendimiento» does not on the TV (as video mode on TV/car).
        assertTrue(player.contains("val canvasAllowed = canvasSwitch && !rememberDeviceThrottle() && !rememberPowerSaveMode()"))
        assertTrue(player.contains("val canvasSwitch by rememberPreference(CanvasThumbnailAnimationKey, false)"))
        val app = main("App.kt")
        assertTrue(app.contains("if (iad1tya.echo.music.utils.DeviceForm.isTelevision(this)) {\n            p[iad1tya.echo.music.constants.CanvasThumbnailAnimationKey] = true"))
        assertTrue(app.indexOf("applyPerformanceClassSeedV1(p)") < app.indexOf("applyTvCanvasOnV1(p, settings)"))
        assertTrue(player.contains("canvas?.takeIf { canvasWanted }?.let { TvPlayerCanvas(it, playing = isPlaying) }"))
        // The phone player's own lookups (no network while the app is off screen) and its own loop player.
        assertTrue(player.contains("CanvasArtworkPlaybackCache.get(id)"))
        assertTrue(player.contains("canvasLookupWithoutNetwork(item, context.applicationContext)"))
        assertTrue(player.contains("AppForeground.visible.first { it }"))
        // The scrims go over the loop from its first frame, so the text stays legible.
        assertTrue(player.contains("onFirstFrame = { ready = true },"))
        assertTrue(player.contains("Box(Modifier.fillMaxSize().graphicsLayer { alpha = scrims.value }) { TvPlayerScrims() }"))
        // The photo stays the ground under it (TvPlayerBackdropGuardTest).
        assertTrue(player.contains("if (!showVideo) TvPlayerBackdrop(url = backdropUrl)"))
        // Never a second video decoder for a background anywhere else on the TV.
        val canvasUsers = File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()
            .filter { it.extension == "kt" && it.readText().contains("CanvasArtworkPlayer(") }
            .map { it.name }
        assertEquals(listOf("TvNowPlaying.kt"), canvasUsers)
        // The phone's loop player only gained an optional callback.
        val loop = main("ui/player/CanvasArtworkPlayer.kt")
        assertTrue(loop.contains("onFirstFrame: (() -> Unit)? = null,"))
        assertTrue(loop.contains("isVideoReady = true\n                    currentOnFirstFrame?.invoke()"))
    }

    /**
     * Row 987 (owner 2026-12-06, T20: «las canciones en modo TV, si tienen portada animada, ponlas de fondo así como cuando
     * pones un vídeo»): the TV player's Canvas also stays off with «Ahorro de datos», as the album page's does — no loop and no
     * lookup over the network; every other gate of row 940 stays.
     */
    @Test
    fun `the TV player's Canvas stays off with Ahorro de datos, lookup included`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("val dataSaver by rememberPreference(DataSaverEnabledKey, false)"))
        assertTrue(
            player.contains(
                "val canvasWanted = canvasAllowed && !videoMode && !showLyrics && !infoOpen && !queueOpen && !isCasting && !dataSaver",
            ),
        )
        // The lookup (and its network) only runs while the Canvas is wanted.
        assertTrue(player.contains("LaunchedEffect(mediaMetadata?.id, canvasWanted) {\n        if (!canvasWanted) return@LaunchedEffect"))
        // On every TV now: the lookup and its loop wait for the chosen song to be ready, never competing with its start.
        val lookup = player.substringAfter("LaunchedEffect(mediaMetadata?.id, canvasWanted) {").substringBefore("canvasLookupOverNetwork(")
        assertTrue(lookup.indexOf("playerConnection.playbackState.first { it == Player.STATE_READY }") in 0 until lookup.indexOf("CanvasArtworkPlaybackCache.get(id)"))
    }
}

package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-10-19 (fifth round): «el carrusel está muy pequeño en modo plegable» and «el diseño de Inicio lo sigo viendo muy
 * básico». The numbers behind the wide carousel, the first-name greeting, the quick-access columns, and source guards for the
 * wiring (there is no Android SDK in the unit job, so what cannot be rendered is pinned as text).
 */
class AuraHomeLayoutTest {

    @Test
    fun `the unfolded carousel shows at least four covers and follows the pane`() {
        for ((pane, window) in listOf(700 to 700, 841 to 700, 904 to 760, 1100 to 800, 1280 to 800)) {
            val size = auraWideHeroCardSize(pane.dp, window)
            // Large cards that fit the row; the medium and small strips of the multi-browse layout add the 4th cover.
            val large = (pane - 32f) / size.width.value
            assertTrue("at $pane dp only ${large} large cards fit", large >= 3.0f)
            assertTrue("at $pane dp the card ${size.width.value} is too small to be a cover", size.width.value >= 200f)
        }
        val narrow = auraWideHeroCardSize(841.dp, 700)
        val wider = auraWideHeroCardSize(1100.dp, 700)
        assertTrue("the card grows with the pane (until its cap)", wider.width.value >= narrow.width.value)
    }

    @Test
    fun `the card stays inside its bounds on every window`() {
        for (pane in listOf(560, 645, 700, 841, 1000, 1280, 1600)) {
            for (window in listOf(480, 600, 700, 900)) {
                val size = auraWideHeroCardSize(pane.dp, window)
                assertTrue("width $pane/$window", size.width.value in 200f..300f)
                assertTrue("height $pane/$window = ${size.height.value}", size.height.value in 220f..330f)
                val cap = maxOf(window * AURA_WIDE_HERO_MAX_HEIGHT_FRACTION, 220f)
                assertTrue("a short window never gets a card taller than ${cap}: ${size.height.value}", size.height.value <= cap + 0.01f)
            }
        }
    }

    @Test
    fun `the greeting uses the first name only when there is a real one`() {
        assertEquals("Roberto", auraFirstName("Roberto Pérez"))
        assertEquals("María", auraFirstName("  María  "))
        assertNull(auraFirstName(null))
        assertNull(auraFirstName(""))
        assertNull(auraFirstName("   "))
        assertNull(auraFirstName("Guest"))
        assertNull(auraFirstName("guest"))
        assertNull("an e-mail address is not a name", auraFirstName("alguien@correo.com"))
    }

    @Test
    fun `quick access is two columns on a phone and an unfolded foldable, and one row of four only on a really wide pane`() {
        assertEquals(2, auraQuickAccessColumns(360.dp - 42.dp))
        assertEquals(2, auraQuickAccessColumns(430.dp - 42.dp))
        assertEquals(2, auraQuickAccessColumns(841.dp - 42.dp))
        assertEquals(4, auraQuickAccessColumns(1000.dp - 42.dp))
        assertEquals(4, auraQuickAccessColumns(1100.dp))
    }

    // ── source guards ─────────────────────────────────────────────────────────────────────────────────────────────

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Inicio opens on the quick access and the hero, before the podcasts`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val quick = home.indexOf("key = \"aura_home_quick_access\"")
        val hero = home.indexOf("key = \"aura_quick_picks\"")
        val podcasts = home.indexOf("key = \"aura_home_podcasts\"")
        assertTrue(quick > 0 && hero > 0 && podcasts > 0)
        assertTrue("el acceso rápido va primero", quick < hero)
        assertTrue("el héroe va antes que los podcasts", hero < podcasts)
        assertTrue(home.contains("AuraQuickAccess("))
        // Owner 2026-12-02 («no quiero contenido repetitivo»): «Reproducido recientemente» is no longer a shelf of its own
        // (the hero falls back to it, row 405, and «Seguir escuchando» covers what was played lately).
        assertFalse(home.contains("key = \"aura_home_recent\""))
        assertTrue("row 405: with nothing better the hero shows the recents", home.contains("?: shown.claim(recents, min = 1) { it.id }?.also { heroKind = AuraHeroKind.RECENTS }"))
    }

    @Test
    fun `quick access reaches the user's own places and the shuffle button cancels while it loads`() {
        val layout = main("ui/newui/AuraHomeLayout.kt")
        for (route in listOf("auto_playlist/liked", "auto_playlist/downloaded", "top_playlist/")) {
            assertTrue("falta $route", layout.contains(route))
        }
        assertTrue(layout.contains("AuraIcons.Shuffle"))
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue("pulsarlo mientras carga cancela la elección (UI_INVENTORY §10)", home.contains("running.cancel()"))
        assertTrue(home.contains("viewModel.getRandomItem()"))
        // The counts are read in the block, so a finished download does not recompose the whole Home. Row 855: the
        // «Descargado» count is the list's own rows (song.isDownloaded), not Media3's download index.
        assertTrue(layout.contains("remember(database) { database.downloadedSongCounts() }.collectAsState(initial = DownloadedSongCounts.EMPTY)"))
        assertFalse(home.contains("LocalDownloadUtil"))
        assertFalse(home.contains("downloadedSongCounts"))
    }

    @Test
    fun `song rows of Inicio go through the two-column helper and the greeting carries the first name`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        // Row 1001 (owner 2026-12-06): the AI list's rows left Inicio (it is pinned in the quick access now): four blocks → three.
        assertEquals("los tres bloques de filas de canciones", 3, Regex("AuraRowsInColumns\\(").findAll(home).count())
        assertTrue(main("ui/newui/AuraHomeLayout.kt").contains("AURA_ROWS_TWO_COLUMNS_MIN_WIDTH"))
        assertTrue(home.contains("auraGreetingFor(accountName)"))
    }

    /**
     * Owner 2026-12-08: the new Inicio (Ajustes ▸ Apariencia, on by default, never on a TV or car screen) draws each of those
     * three blocks as pages of four rows that slide sideways, as an artist's top songs. The previous design keeps its
     * two-column helper — the count above — so turning the switch off gives back exactly the previous Inicio.
     */
    @Test
    fun `in the new design the song blocks are pages of four, and the previous design keeps the two columns`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val newHomeScale: Float? = if (newDesignOn && !rememberIsTvOrCar()) {"))
        val paged = Regex("""if \(newHome\) \{\s*AuraSongPages\(itemCount = songRows\.size, (seenIds = songRows\.map \{ it\.id \}, )?itemContent = songRow\)\s*\} else \{\s*AuraRowsInColumns\(""")
        assertEquals("the same three blocks, each with both paths", 3, paged.findAll(home).count())
        // Every card at one size and one row; the previous sizes untouched when the switch is off.
        assertEquals(150.dp, auraNewHomeCardWidth(AuraContentKind.Album, 1f))
        assertEquals(150.dp, auraNewHomeCardWidth(AuraContentKind.Artist, 1f))
        assertEquals(248.dp, auraNewHomeCardWidth(AuraContentKind.Video, 1f))
        assertTrue(home.contains("if (group.size >= 4 && newHomeScale == null) {"))
        // «Videos musicales»: loaded by the view model with the rest of Inicio, never asked for while composing.
        assertTrue(home.contains("val videosShown = remember(musicVideos, feed, newHome, hideVideoSongs) {\n        if (newHome && !hideVideoSongs) auraHomeMusicVideos(musicVideos, feed) else null"))
        // Asked for only while this Inicio draws the shelf (the TV's Inicio shares the view model and never asks).
        assertTrue(home.contains("viewModel.setMusicVideosShelfShown(newHome)"))
        // Every song list of the new Inicio pages by four, the country's top included; no card grows on a tablet.
        assertEquals(3, Regex(Regex.escape("discoveryActions, discoveryWorking, songPages = newHome)")).findAll(home).count())
        assertTrue(main("ui/newui/AuraDiscoveryShelves.kt").contains("if (songPages) {\n                                AuraSongPages(itemCount = songs.size)"))
        assertTrue(home.contains("val shelfBoost = if (newHomeScale != null) 1f else when (kind) {"))
        assertFalse(home.contains("YouTube.search("))
        val vm = main("viewmodels/HomeViewModel.kt")
        assertTrue(vm.contains("if (!lean && musicVideosWanted()) launch(Dispatchers.IO) { loadMusicVideosOnce(hideExplicit) }"))
        assertTrue(vm.contains("musicVideosShelfShown.value && !context.dataStore.get(HideVideoSongsKey, false)"))
        assertFalse("the screen's rule, not the device's", vm.contains("DeviceForm.isTvOrCar(context)"))
        assertTrue("a video shelf holds videos only", vm.contains(".filter { it.isVideoSong }"))
        assertTrue(vm.contains("if (!musicVideosLoading.compareAndSet(false, true)) return"))
    }

    @Test
    fun `the new strings exist in English and Spanish`() {
        assertTrue(res("values/echo_strings.xml").contains("name=\"home_quick_surprise_hint\""))
        assertTrue(res("values-es/echo_strings.xml").contains("name=\"home_quick_surprise_hint\""))
    }

    /**
     * Row 459 (2026-10-19) deduped every shelf against the hero only, and a shelf that would lose everything KEPT its list.
     * Owner 2026-12-02 («no quiero contenido repetitivo») changed that rule on purpose: one «already shown» set for the whole
     * Inicio, filled top to bottom, and a shelf left with fewer than three items is hidden, never refilled with duplicates.
     * What row 459 also protects stays: Historial is not repeated, and the AI list never shows twice (the hero claims it first).
     */
    @Test
    fun `Historial is not repeated in the quick access and no shelf repeats what is already on Inicio`() {
        val layout = main("ui/newui/AuraHomeLayout.kt")
        assertFalse("el historial ya está en las acciones de la cabecera", layout.contains("navigate(\"history\")"))
        assertFalse("the per-pair dedupe that brought duplicates back is gone", layout.contains("auraDedupedAgainst"))
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val shown = iad1tya.echo.music.viewmodels.AuraHomeShown()"))
        assertTrue("the pins of the quick access are claimed first", home.contains("shown.markAll(pins.map { it.id })"))
        val heroClaim = home.indexOf("val heroFeed = shown.claim(ytm?.forYou)")
        assertTrue("the hero is claimed before every section", heroClaim > 0 && heroClaim < home.indexOf("for (section in sections)"))
        // Row 1001 (owner 2026-12-06): the AI list is no shelf any more (it is pinned first in the quick access), so it cannot show twice.
        assertFalse("la lista IA ya no es un estante de Inicio", home.contains("HomeSection.AiRecommended") || home.contains("aiShown"))
        assertFalse(home.contains("auraDedupedAgainst") || home.contains("heroIds"))
        val vm = main("viewmodels/HomeViewModel.kt")
        assertFalse("no `ifEmpty` fallback that shows a duplicate again", vm.contains(".ifEmpty { picks }") || vm.contains(".ifEmpty { keep }") || vm.contains(".ifEmpty { mix.songs }"))
    }

    @Test
    fun `a deduped shelf is shorter, and hidden when fewer than three are left`() {
        val shown = iad1tya.echo.music.viewmodels.AuraHomeShown()
        shown.markAll(listOf("a", "b"))
        assertEquals(listOf("c", "d", "e"), shown.claim(listOf("a", "c", "d", "e")) { it })
        assertNull("only one left: hidden, not refilled", shown.claim(listOf("a", "b", "c", "f")) { it })
    }

    @Test
    fun `Pedir musica and the four tiles are drawn by ONE piece and Pedir musica sits right above them, before the mood chips`() {
        val layout = main("ui/newui/AuraHomeLayout.kt")
        val invite = layout.substringAfter("internal fun AuraHomeInviteCard(").substringBefore("private fun AuraBlockCard(")
        val tile = layout.substringAfter("private fun AuraQuickTileCard(")
        // Same construction: neither draws its own plate/block, both go through AuraBlockCard (so they cannot drift apart).
        assertTrue("Pedir música usa la pieza compartida", invite.contains("AuraBlockCard("))
        assertTrue("las baldosas usan la pieza compartida", tile.contains("AuraBlockCard("))
        assertFalse(invite.contains(".background("))
        assertFalse(tile.contains(".background("))
        val block = layout.substringAfter("private fun AuraBlockCard(").substringBefore("private fun AuraQuickTileCard(").substringBefore("internal fun AuraQuickAccess(")
        // Row 1131 (owner 2026-12-13, «C · Profundo con textura»): the card's fill is the tonal card fill (white 7 % off the deep ground).
        for (piece in listOf(".background(AuraPalette.CardFill)", "AuraShapes.Card", "rememberAuraTileTone(", "tvFocusable(", "AuraPalette.SurfaceLine")) {
            assertTrue("la pieza compartida usa $piece", block.contains(piece))
        }
        // The owner's design (screenshot of 2026-10-20): the gradient block fills the card's WHOLE height, with no rounded inner square.
        assertTrue(
            "el bloque de degradado ocupa toda la altura de la tarjeta",
            block.contains(".width(AURA_QUICK_TILE_HEIGHT)") && block.contains(".fillMaxHeight()") && block.contains(".background(toneOf.block)"),
        )
        assertFalse("sin cuadrito redondeado dentro de la baldosa", block.contains("RoundedCornerShape("))
        assertTrue("el botón principal no lleva un borde de acento", !invite.contains("Teal.copy"))
        // The entrance keeps its action: it opens the sheet, shows the spinner while it works and speaks its label.
        val request = main("ui/newui/AuraMusicRequest.kt").substringAfter("fun AuraMusicRequestCard(").substringBefore("if (sheetOpen)")
        assertTrue(request.contains("AuraHomeInviteCard("))
        assertTrue(request.contains("onClick = { sheetOpen = true }"))
        assertTrue(request.contains("loading = state is MusicRequestUiState.Working"))
        assertTrue(request.contains("contentDescription = stringResource(R.string.music_request_label)"))
        // In Inicio the four tiles come straight after the button, and before the mood chips.
        val home = main("ui/newui/AuraHomeScreen.kt")
        val ask = home.indexOf("key = \"aura_home_music_request\"")
        val quick = home.indexOf("key = \"aura_home_quick_access\"")
        val chips = home.indexOf("key = \"aura_home_chips\"")
        assertTrue(ask > 0 && quick > ask && chips > quick)
    }

    @Test
    fun `the four tiles are equal horizontal cards with a fixed height and the whole name on two lines`() {
        val layout = main("ui/newui/AuraHomeLayout.kt")
        val block = layout.substringAfter("private fun AuraBlockCard(").substringBefore("private fun AuraQuickTileCard(").substringBefore("internal fun AuraQuickAccess(")
        val tile = layout.substringAfter("private fun AuraQuickTileCard(")
        // Row 877: one height for every tile, the fixed 72 dp at 100 %, growing with large font instead of clipping.
        assertTrue(block.contains("val tileHeight = auraQuickTileHeight()") && block.contains(".height(tileHeight)"))
        assertTrue(
            layout.substringAfter("internal fun auraQuickTileHeight(): Dp").substringBefore("\n}\n").contains(
                "maxOf(AURA_QUICK_TILE_HEIGHT, AuraType.MiniTitle.lineHeight.toDp() * 2 + AuraType.MiniArtist.lineHeight.toDp() + AURA_QUICK_TILE_TEXT_PAD)",
            ),
        )
        assertFalse("ningún alto fijo queda en la tarjeta", block.contains(".height(AURA_QUICK_TILE_HEIGHT)") || block.contains(".size(AURA_QUICK_TILE_HEIGHT)"))
        // The Inicio-without-internet tiles are drawn like these: the same height, the same full-height block.
        val offline = main("ui/screens/OfflineHome.kt").substringAfter("private fun OfflineTileCard(").substringBefore("\n}\n")
        assertTrue(offline.contains(".height(auraQuickTileHeight())"))
        assertTrue(offline.contains(".width(AURA_QUICK_TILE_HEIGHT)\n                .fillMaxHeight()"))
        assertFalse("ningún alto fijo en las baldosas sin conexión", offline.contains(".height(AURA_QUICK_TILE_HEIGHT)") || offline.contains(".size(AURA_QUICK_TILE_HEIGHT)"))
        val type = main("ui/newui/AuraType.kt")
        fun lineHeightSp(style: String) = Regex("""\blineHeight = (\d+)\.sp""")
            .find(type.substringAfter("val $style = TextStyle(").substringBefore(")"))?.groupValues?.get(1)?.toFloat()
            ?: error("$style.lineHeight not found")
        assertEquals(
            "at 100 % the tile is the 72 dp it always was",
            AURA_QUICK_TILE_HEIGHT.value,
            lineHeightSp("MiniTitle") * 2 + lineHeightSp("MiniArtist") + AURA_QUICK_TILE_TEXT_PAD.value,
        )
        assertTrue("el nombre completo en dos líneas", tile.contains("titleMaxLines = 2"))
        assertTrue(layout.substringAfter("internal fun AuraQuickAccess(").contains("modifier = Modifier.weight(1f)"))
        assertTrue("sobran huecos con un Spacer para que la última fila conserve el ancho", layout.contains("repeat(columns - rowTiles.size)"))
        assertTrue("baldosa horizontal: el bloque a la izquierda, nombre y cuenta al lado", AURA_QUICK_TILE_HEIGHT.value in 64f..84f && block.contains("Row("))
    }

    @Test
    fun `each shortcut wears its own cover-driven tone, built once from the three accent inks`() {
        val layout = main("ui/newui/AuraHomeLayout.kt")
        // Fila 499 (dueño 2026-10-21: «mejora la mezcla y las tonalidades de colores de los botones»): five blocks, five tones.
        val tones = layout.substringAfter("internal fun rememberAuraTileTone(").substringBefore("internal fun AuraHomeInviteCard(")
        for (ink in listOf("AuraPalette.Teal", "AuraPalette.Blue", "AuraPalette.Violet")) {
            assertTrue("el tono sale de $ink (la portada)", tones.contains(ink))
        }
        assertTrue("se construye UNA vez por cambio de portada", tones.contains("remember(index, a, b, c)"))
        assertTrue("sin animación por fotograma", !tones.contains("animate") && !tones.contains("infiniteTransition"))
        for (i in 1..4) assertTrue("la baldosa $i lleva su tono", layout.contains("tone = $i"))
        assertTrue("Pedir música es el tono 0", layout.substringAfter("internal fun AuraHomeInviteCard(").substringBefore("private fun AuraBlockCard(").contains("tone = 0"))
    }
}

package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1049 (owner 2026-12-09, beta8; new design only, switch off / TV / car unchanged):
 * (1) albums, EPs and singles «tal cual como se muestran en BitChord» — the album page is BitChord's release page again (row 1030);
 * (2) YouTube Music lists and his own lists keep the big cover header (row 1044), and «siempre se vea en pantalla completa pero sin
 *     el marco» — no frame on a list's page;
 * (3) «que los colores de los marcos… sean de la paleta… del reproductor en pantalla completa: que siempre salgan de colores» — the
 *     frames take only the player's TIDAL tones.
 * The redirect and the list headers are also pinned in AuraBitChordReleaseGuardTest, AuraOwnLayoutGlassGuardTest and
 * AuraFramedEverywhereGuardTest.
 */
class AuraReleaseAndFrameToneGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the album page is BitChord's release page in the new design, behind the gate`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        val entry = album.substringAfter("fun AuraAlbumScreen(").substringBefore("val bitChordRelease = LocalAuraBitChordRelease.current")
        assertTrue(entry.contains("if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {"))
        assertTrue(entry.contains("CompositionLocalProvider(LocalAuraBitChordRelease provides true) {\n            AuraAlbumScreen(navController, scrollBehavior, viewModel)"))
        // Every Aura function of the album is in the release path: header actions, «Acerca de», the critics card, the bar's
        // download / share / ⋯, «Otras versiones» opening as itself, the as-is queue route.
        val header = album.substringAfter("private fun AuraAlbumReleaseHeader(").substringBefore("\nprivate fun AlbumWikipediaSourceLine(")
        for (id in listOf("ALBUM_SHUFFLE", "ALBUM_PLAY", "ALBUM_SAVE", "ALBUM_ARTIST")) {
            assertTrue(id, header.contains("ActionLog.tap(ActionId.$id)"))
        }
        assertTrue(header.contains("sourceRoute = rememberedSourceRoute"))
        assertTrue(header.contains("criticReview?.let { review ->") && header.contains("AlbumWikipediaSourceLine(it)"))
        assertTrue(header.contains("EnhancedShuffleChip("))
        assertTrue(album.contains("if (bitChordRelease) {\n                        AuraIconButton(") && album.contains("showReleaseDownloadSheet = true"))
        for (id in listOf("ALBUM_SHARE", "ALBUM_MENU", "ALBUM_OTHER_VERSION", "ALBUM_OTHER_VERSION_MENU")) {
            assertTrue(id, album.contains("ActionLog.tap(ActionId.$id)"))
        }
        assertTrue(album.contains("navController.navigateOnce(\"album/\${item.id}?asIs=true\")"))
        // The gate is still the new design outside TV / car / player / Buscar.
        assertTrue(main("ui/newui/AuraBitChordChrome.kt").contains(
            "internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current",
        ))
    }

    @Test
    fun `list pages keep the big cover header and never draw the frame in the new design`() {
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        val onlineHero = online.substringAfter("if (newDesignHero && listState != null) {").substringBefore("} else if (generated != null) {")
        assertTrue(onlineHero.contains("AuraAlbumHero(") && onlineHero.contains("thumbnailUrl = playlist.thumbnail,"))
        assertFalse(onlineHero.contains("generated"))

        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val localHero = local.substringAfter("if (generated != null && !newDesignHero) {").substringBefore("\n                info(false)")
        assertTrue(localHero.contains("AuraFramedHeaderCard("))
        val hero = localHero.substringAfter("} else AuraAlbumHero(")
        assertFalse(hero.contains("generated"))
        assertTrue(hero.contains("onClick = coverEditor.onEditCoverClick,"))
        assertTrue(local.contains("val newDesignHero = auraBitChordChrome()"))
        for (page in listOf(online, local)) {
            assertFalse(page.contains("frameTopBarOpaque = ") || page.contains("frameStatusBarInset = "))
        }

        // Review: the wide header (landscape phone, open foldable, tablet) draws no frame either in the new design; the old
        // design keeps it (and the ✎ clearance on its frame), the ✎ stays over the plain cover / mosaic.
        val onlineWide = online.substringAfter("if (wide) {\n            AuraWideTop(").substringBefore("} else {")
        assertTrue(onlineWide.contains("generated = if (auraBitChordChrome()) null else auraGeneratedCoverFor(playlist),"))
        assertFalse(onlineWide.contains("generated = auraGeneratedCoverFor(playlist),"))
        assertTrue(local.contains("val headerFrame = if (auraBitChordChrome()) null else generated"))
        val cover = local.substringAfter("val cover: @Composable BoxScope.(Dp) -> Unit = { coverSize ->").substringBefore("\n    }\n")
        assertTrue(cover.contains("headerFrame != null -> AuraCover(") && cover.contains("generated = headerFrame.copy(buttonBottomEnd = editable),"))
        assertFalse("only headerFrame frames the header's cover", cover.contains("generated != null") || cover.contains("generated.copy"))
        assertTrue("the ✎ over the plain cover", cover.contains("onClick = coverEditor.onEditCoverClick,"))
        assertTrue(local.contains("coverContent = { cover(AURA_WIDE_TOP_COVER) },"))
    }

    @Test
    fun `the player's palette gives a coloured tone for every hue, readable in white`() {
        val tones = IntArray(12) { AuraFlatGround.toneArgb(it * 30f) }
        assertEquals("twelve different tones", 12, tones.toSet().size)
        for (tone in tones) {
            val hex = Integer.toHexString(tone)
            val (saturation, lightness) = AuraFlatGround.saturationAndLightness(tone)
            assertTrue("$hex never grey", saturation >= AuraFlatGround.MIN_SATURATION - 0.02f)
            assertTrue("$hex within the player's lightness", lightness <= AuraFlatGround.MAX_LIGHTNESS + 0.01f)
            // TIDAL's chroma (max − min = 43 on both measured grounds), within a unit of rounding.
            assertTrue(hex, AuraFlatGround.hlc(tone)[2] * 255f in 40f..44f)
            assertTrue(hex, AuraFlatGround.whiteContrast(tone) >= AuraFlatGround.MIN_WHITE_CONTRAST)
        }
    }

    @Test
    fun `frames take only those tones in the new design, the vivid ones elsewhere`() {
        assertEquals(AuraFrameColours.tidalGrounds.toList(), List(12) { AuraFlatGround.toneArgb(it * 30f) })
        assertEquals(AuraFrameColours.tidalGround("PLabc"), AuraFrameColours.tidalGround("PLabc"))
        assertEquals(
            "every tone is used",
            AuraFrameColours.tidalGrounds.toSet(),
            (0 until 600).map { AuraFrameColours.tidalGround("LPlist$it") }.toSet(),
        )
        for (ground in AuraFrameColours.tidalGrounds) {
            assertEquals("white name and mark", 0xFFFFFFFF.toInt(), AuraFrameColours.ink(ground))
            assertTrue(AuraFrameColours.contrast(0xFFFFFFFF.toInt(), ground) >= 4.5)
        }
        val art = main("ui/newui/AuraFramedCover.kt").substringAfter("internal fun AuraFramedArt(").substringBefore("\n}\n")
        assertTrue(art.contains("val tidalTones = LocalAuraInterFace.current"))
        assertTrue(art.contains("if (tidalTones) AuraFrameColours.tidalGround(colourKey) else AuraFrameColours.ground(colourKey)"))
        // LocalAuraInterFace is the new design outside TV and car.
        assertTrue(main("MainActivity.kt").contains("val newDesignPhone = newDesignOn && !iad1tya.echo.music.ui.utils.rememberIsTvOrCar()"))
        assertTrue(main("MainActivity.kt").contains("interFace = newDesignPhone,"))
    }
}

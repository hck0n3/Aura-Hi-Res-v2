package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.devicesync.LibrarySyncCore
import java.io.File
import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry ROWL4A — owner 2026-12-06: «haz un rediseño más premium para las portadas de todas las playlists que genera YouTube
 * Music y las que genera Aura, ambas con el mismo estilo nuevo». Which lists wear the generated cover (and which keep theirs),
 * the id that marks Aura's own lists without breaking device sync, the legibility of the name on the cover's colour, and the
 * wiring on every screen that draws a list's cover (source guards: no Android SDK in the unit job).
 */
class AuraGeneratedCoverGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `YouTube Music's own lists are the RD ones, browse id or not`() {
        for (id in listOf("RDTMAK5uy_abc", "RDAMPLxyz", "RDCLAK5uy_editorial", "RDAMVMradio", "RDEMmix", "VLRDCLAK5uy_editorial")) {
            assertEquals(id, AuraCoverOrigin.YouTubeMusic, auraYtListOrigin(id))
        }
        for (id in listOf("PLabc123", "VLPLabc123", "OLAK5uy_album", "SPOTIFY_37i9dQ", "LPabcdefgh", "", null)) {
            assertNull(id, auraYtListOrigin(id))
        }
    }

    @Test
    fun `Aura's lists wear it, the user's own and the automatic ones keep their cover`() {
        assertEquals(AuraCoverOrigin.Aura, auraLocalListOrigin("AURA_AI_RECS", null, null))
        assertEquals(AuraCoverOrigin.Aura, auraLocalListOrigin("AURA_WEEKLY", null, null))
        assertEquals(AuraCoverOrigin.Aura, auraLocalListOrigin(PlaylistEntity.generateAuraPlaylistId(), null, null))
        // A saved copy of a YouTube Music mix keeps being one.
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraLocalListOrigin("LPabcdefgh", "RDCLAK5uy_x", "https://lh3.googleusercontent.com/a=w544"))
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraLocalListOrigin("LPabcdefgh", "VLRDCLAK5uy_x", null))
        // The user's own list, a synced PL list, the Spotify copies and Me gusta / Descargado (row 458's mosaic): unchanged.
        assertNull(auraLocalListOrigin("LPabcdefgh", null, null))
        assertNull(auraLocalListOrigin("LPabcdefgh", "PLabc", null))
        assertNull(auraLocalListOrigin("SPOTIFY_LIKED_SONGS", null, null))
        assertNull(auraLocalListOrigin(PlaylistEntity.LIKED_PLAYLIST_ID, null, null))
        assertNull(auraLocalListOrigin(PlaylistEntity.DOWNLOADED_PLAYLIST_ID, null, null))
        // A cover the user chose (local crop or custom YouTube upload) always wins.
        assertNull(auraLocalListOrigin("AURA_WEEKLY", null, "content://com.echomusic.music.provider/cover.jpg"))
        assertNull(auraLocalListOrigin("LPabcdefgh", "RDCLAK5uy_x", "https://yt3.ggpht.com/studio_square_thumbnail/x"))
    }

    @Test
    fun `an Aura list keeps the own-list id shape, so device sync still treats it as the user's list`() {
        repeat(200) {
            val id = PlaylistEntity.generateAuraPlaylistId()
            assertTrue(id, PlaylistEntity.isAuraPlaylistId(id))
            assertTrue("sync reads it as a device list, never as a YouTube browse id: $id", LibrarySyncCore.isOwnPlaylistId(id))
        }
        for (id in listOf("LPabcdefgh", "LPAURAXYZW", "LPAur_abcd", "LPAurabcd", "LP_LIKED", "AURA_AI_RECS", "PLAurabcdef")) {
            assertFalse(id, PlaylistEntity.isAuraPlaylistId(id))
        }
    }

    @Test
    fun `the name is legible on the cover's colour, whatever the hue`() {
        for (hue in 0 until 360 step 15) {
            for (chroma in listOf(0.0, 0.08, 0.20)) {
                val seed = Oklab.fromLch(0.72, chroma, hue.toDouble())
                val top = AuraGeneratedCoverTones.top(seed)
                assertTrue(abs(Oklab.lightness(top) - AuraGeneratedCoverTones.TOP_L) < 0.01)
                assertTrue("hue $hue chroma $chroma: ${contrastOnWhite(top)}", contrastOnWhite(top) >= 4.5)
            }
        }
    }

    private fun contrastOnWhite(argb: Int): Double {
        fun channel(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        val y = 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
        return 1.05 / (y + 0.05)
    }

    @Test
    fun `every screen that draws a list's cover draws the generated one`() {
        val content = main("ui/newui/AuraContent.kt")
        val cover = content.substringAfter("fun AuraCover(").substringBefore("\n}\n")
        assertTrue(cover.contains("if (generated != null) {") && cover.contains("AuraGeneratedArt(cover = generated"))
        assertTrue("the frame keeps the Apple edge (row 385)", cover.contains(".auraArtworkEdge(shape)"))
        assertTrue(content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n").contains("generated = generated,"))
        assertTrue(content.substringAfter("fun AuraSongRow(").substringBefore("\n}\n").contains("generated = generated,"))
        val ytCard = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraTypedYtCoverCard(").substringBefore("\n}\n")
        assertTrue(ytCard.contains("generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },"))
        assertTrue(main("ui/newui/AuraSearchSuggestions.kt").contains("generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },"))
        assertTrue(main("ui/newui/AuraSearchSuggestions.kt").contains("generated = auraGeneratedCoverFor(item.playlist),"))
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("generated = auraGeneratedCoverFor(playlist),"))
        assertTrue("the full-bleed hero is written under, not on", online.contains("generated = auraGeneratedCoverFor(playlist)?.copy(lettering = false),"))
        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(local.contains("val generated = auraGeneratedCoverFor(playlist.playlist)"))
        assertTrue(local.contains("generated = generated?.copy(lettering = false),"))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("generated = auraGeneratedCoverFor(playlist.playlist),"))
        assertTrue(main("ui/newui/AuraLibraryPins.kt").contains("generated = resolved.playlist?.let { auraGeneratedCoverFor(it.playlist) },"))
        val tiles = main("ui/tv/TvTiles.kt")
        assertTrue(tiles.contains("generated = auraGeneratedCoverFor(this),"))
        assertTrue(tiles.contains("generated = auraGeneratedCoverFor(playlist),"))
        val tv = main("ui/tv/TvComponents.kt")
        assertEquals("TvCard and TvQuickTile", 2, Regex("generated = tile\\.generated,").findAll(tv).count())
        val pages = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(pages.contains("generated = auraGeneratedCoverFor(current),"))
        assertTrue(pages.contains("generated = auraGeneratedCoverFor(current.playlist),"))
    }

    @Test
    fun `the automatic lists keep row 458's mosaic and Aura's saved lists carry the mark`() {
        assertFalse(main("ui/newui/AuraCollectionScreens.kt").contains("auraGeneratedCoverFor"))
        for (path in listOf("playlistimport/AiPlaylistGenerator.kt", "viewmodels/WrappedViewModel.kt")) {
            assertTrue(path, main(path).contains("id = PlaylistEntity.generateAuraPlaylistId(),"))
        }
        assertEquals(2, Regex("id = PlaylistEntity\\.generateAuraPlaylistId\\(\\),").findAll(main("viewmodels/MusicRequestViewModel.kt")).count())
    }

    @Test
    fun `colours are read once per artwork, off the main thread, never in lean mode`() {
        val src = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue(src.contains("extractAuraBloom(context, fetchUrl)"))
        assertTrue(src.contains("private val decodes = Semaphore(PARALLEL)"))
        assertTrue(src.contains("if (value != null || lean || key == null) return@produceState"))
        assertTrue("brushes built once, not per frame", src.contains(".drawWithCache {"))
        assertFalse("YouTube's name is not written on the cover (rows 815, 867, 868)", src.contains("R.string.youtube"))
    }
}

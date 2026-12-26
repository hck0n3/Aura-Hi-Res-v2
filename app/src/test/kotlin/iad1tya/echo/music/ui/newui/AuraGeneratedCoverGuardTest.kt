package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.devicesync.LibrarySyncCore
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 961 — owner 2026-12-06: «haz un rediseño más premium para las portadas de todas las playlists que genera YouTube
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

    // Row 1002 replaced this file's gradient with the «marco»: its ink's legibility is AuraFramedCoverGuardTest's.

    @Test
    fun `every screen that draws a list's cover draws the generated one`() {
        val content = main("ui/newui/AuraContent.kt")
        val cover = content.substringAfter("fun AuraCover(").substringBefore("\n}\n")
        assertTrue(cover.contains("if (generated != null) {") && cover.contains("AuraGeneratedArt(cover = generated"))
        assertTrue("the frame keeps the Apple edge (row 385)", cover.contains(".auraArtworkEdge(shape)"))
        assertTrue(content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n").contains("generated = generated,"))
        assertTrue(content.substringAfter("fun AuraSongRow(").substringBefore("\n}\n").contains("generated = generated,"))
        val ytCard = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraTypedYtCoverCard(").substringBefore("\n}\n")
        assertTrue(ytCard.contains("val generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) }?.copy(badgeTopStart = true)"))
        assertTrue(ytCard.contains("generated = generated,"))
        assertTrue(main("ui/newui/AuraSearchSuggestions.kt").contains("generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },"))
        assertTrue(main("ui/newui/AuraSearchSuggestions.kt").contains("generated = auraGeneratedCoverFor(item.playlist),"))
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        // Row 1080: the release page's sleeve never draws the frame (row 1049(2)); the previous design's covers keep it.
        assertTrue(online.contains("generated = if (auraBitChordChrome()) null else auraGeneratedCoverFor(playlist),"))
        assertFalse(online.substringAfter("AuraReleaseSleeveCover(").substringBefore(")").contains("generated"))
        // Row 1002: the phone's list pages draw it whole (name and mark) as a card, no longer under the full-bleed hero.
        assertTrue(online.contains("val generated = auraGeneratedCoverFor(playlist)") && online.contains("AuraFramedHeaderCard(statusBarInset = false) { side ->"))
        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(local.contains("val generated = auraGeneratedCoverFor(playlist.playlist)"))
        assertTrue(local.contains("AuraFramedHeaderCard(\n") && local.contains("content = cover,"))
        assertFalse(online.contains("lettering = false") || local.contains("lettering = false"))
        // Owner 2026-12-12 («Portada limpia solo en la lista»): Listas' rows in the new design show the list's own cover; the grid, the previous design, TV and car keep the frame.
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("generated = if (appleList && viewType == LibraryViewType.LIST) null else auraGeneratedCoverFor(playlist.playlist)?.copy(badgeTopStart = pinned),"))
        assertTrue(main("ui/newui/AuraLibraryPins.kt").contains("generated = auraGeneratedCoverFor(resolved),"))
        val tiles = main("ui/tv/TvTiles.kt")
        assertTrue(tiles.contains("generated = auraGeneratedCoverFor(this),"))
        assertTrue(tiles.contains("generated = auraGeneratedCoverFor(playlist),"))
        val tv = main("ui/tv/TvComponents.kt")
        assertEquals("TvCard", 1, Regex("generated = tile\\.generated,").findAll(tv).count())
        assertEquals("a card of «Destacados para ti»", 1, Regex("generated = tile\\.generated,").findAll(main("ui/tv/TvHomeTop.kt")).count())
        val pages = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(pages.contains("generated = auraGeneratedCoverFor(current),"))
        assertTrue(pages.contains("generated = auraGeneratedCoverFor(current.playlist),"))
    }

    private fun ytList(id: String, thumbnail: String? = "https://lh3.googleusercontent.com/a=w544") = PlaylistItem(
        id = id, title = "Mix", author = null, songCountText = null, thumbnail = thumbnail,
        playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
    )

    @Test
    fun `a list known only by its id - Inicio's pins - wears it too`() {
        AuraSavedLists.marks = AuraListMarks()
        // Inicio's pins are PlaylistItems; one pinned from the library menu carries the LOCAL id (HomeViewModel.speedDialItems).
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("RDCLAK5uy_editorial"))?.origin)
        assertEquals(AuraCoverOrigin.Aura, auraGeneratedCoverFor(ytList("AURA_WEEKLY"))?.origin)
        assertEquals(AuraCoverOrigin.Aura, auraGeneratedCoverFor(ytList(PlaylistEntity.generateAuraPlaylistId()))?.origin)
        assertEquals("row 1005: a community list", AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLabc123"))?.origin)
        assertNull(auraGeneratedCoverFor(ytList("LPabcdefgh")))
        assertNull("a cover the user chose wins", auraGeneratedCoverFor(ytList("AURA_WEEKLY", "content://com.echomusic.music.provider/c.jpg")))
        // Saved copies of an RD list are pinned by their local id: the library row is read, on phone and TV alike.
        val covers = main("ui/newui/AuraGeneratedCover.kt").substringAfter("internal fun rememberAuraPinnedCovers(").substringBefore("\n}\n")
        assertTrue(covers.contains("withContext(Dispatchers.IO)") && covers.contains("database.playlist(pin.id).first()"))
        assertTrue("row 1005: read again once the marks are", covers.contains("val covers by produceState(byId, lists, marksLoaded) {"))
        assertTrue(main("ui/newui/AuraHomeLayout.kt").contains("val pinCovers = rememberAuraPinnedCovers(pins)"))
        assertTrue(main("ui/newui/AuraHomeLayout.kt").contains("generated = pinCovers[pin.id],"))
        val tvHome = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tvHome.contains("val pinCovers = rememberAuraPinnedCovers(pins)") && tvHome.contains("generated = pinCovers[pin.id])"))
    }

    @Test
    fun `Biblioteca's pins wear it in both views, saved or not`() {
        val rdPin = AuraResolvedPin(LibraryPin(LibraryPinKind.PLAYLIST, "RDCLAK5uy_editorial", "Mix"), null, null, null)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(rdPin)?.origin)
        // Row 1005: a community list pinned without saving it, once the library's marks are read.
        val communityPin = AuraResolvedPin(LibraryPin(LibraryPinKind.PLAYLIST, "PLabc", "x"), null, null, null)
        AuraSavedLists.marks = AuraListMarks(loaded = false)
        assertNull(auraGeneratedCoverFor(communityPin))
        AuraSavedLists.marks = AuraListMarks()
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(communityPin)?.origin)
        AuraSavedLists.marks = AuraListMarks(imported = setOf("PLabc"))
        assertNull("an imported copy", auraGeneratedCoverFor(communityPin))
        AuraSavedLists.marks = AuraListMarks()
        assertNull(auraGeneratedCoverFor(AuraResolvedPin(LibraryPin(LibraryPinKind.ALBUM, "RDalbum", "x"), null, null, null)))
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        val listRow = tabs.substringAfter("val pinListRow:").substringBefore("// Row 875")
        assertTrue("the list view, not only the grid", listRow.contains("generated = auraGeneratedCoverFor(r),"))
    }

    @Test
    fun `the card's own badges and buttons never cover the name or the mark`() {
        val ytCard = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraTypedYtCoverCard(").substringBefore("\n}\n")
        assertTrue("the type pill leaves the foot", ytCard.contains("if (visual.kind == AuraContentKind.Video || generated != null) Alignment.TopStart"))
        assertTrue("the pin of Listas", main("ui/newui/AuraLibraryTabs.kt").contains("badge = if (pinned) {"))
        val grid = main("ui/newui/AuraSearchWide.kt").substringAfter("internal fun AuraSearchGridCard(").substringBefore("// ── The split")
        assertTrue("the type badge of Buscar a lo ancho", grid.contains("generated = entry.generated?.copy(badgeTopStart = true),"))
        // Row 1049 (review): the frame of the wide header / old design's card is `headerFrame` (none in the new design); it tells
        // the frame about the ✎.
        assertTrue("the ✎ of the wide header", main("ui/newui/AuraLocalPlaylistScreen.kt").contains("generated = headerFrame.copy(buttonBottomEnd = editable),"))
        // Row 1208 (owner 2026-12-14): the frame writes no name, so nothing of it can sit under the ✎ (AuraFramedCoverGuardTest).
        assertFalse(main("ui/newui/AuraFramedCover.kt").contains("text = cover.title"))
        // The ✎ (8 + 36 dp).
        assertTrue(AURA_GENERATED_BUTTON_CLEAR > 8.dp + 36.dp)
    }

    @Test
    fun `the user's own lists never draw Aura's mark`() {
        assertTrue(main("db/entities/PlaylistEntity.kt").contains(".first { !isAuraPlaylistId(it) }"))
        repeat(2000) { assertFalse(PlaylistEntity.isAuraPlaylistId(PlaylistEntity.generatePlaylistId())) }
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
    fun `every generated cover is drawn as the frame, which decodes nothing for its colour`() {
        // Row 1002 replaced the gradient (and its palette reads) with the «marco» for every list.
        val src = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue(src.contains("AuraFramedArt(cover = cover, artUrl = artUrl, seed = seed, frame = frame, decodeTo = decodeTo, modifier = modifier)"))
        assertFalse(src.contains("extractAuraBloom"))
        assertFalse("YouTube's name is not written on the cover (rows 815, 867, 868)", src.contains("R.string.youtube"))
    }
}

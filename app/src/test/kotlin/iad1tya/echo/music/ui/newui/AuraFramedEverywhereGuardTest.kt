package iad1tya.echo.music.ui.newui

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.db.entities.PlaylistEntity
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1002 — owner 2026-12-06: «Todos los estilos de las listas que yo cree más las que crea YouTube Music las quiero con
 * los marcos que te pedí; ¿por qué no todas salen así?» and «Cuando entre dentro de las playlist quiero que siempre mantenga el
 * mismo diseño con marcos»; asked, «Aparece en» → «Con marco también», plus «Las que crea Aura» and «Guardadas de otras
 * personas». Who wears the «marco», that every generated cover is drawn as it, the saved lists known on every screen, the small
 * covers keeping the mark, and the list pages drawing it whole (source guards: no Android SDK in the unit job).
 */
class AuraFramedEverywhereGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun ytList(
        id: String,
        author: String? = null,
        thumbnail: String? = "https://lh3.googleusercontent.com/a=w544",
        runs: List<String>? = null,
        editable: Boolean = false,
    ) = PlaylistItem(
        id = id, title = "Lista", author = author?.let { Artist(name = it, id = null) }, songCountText = null,
        thumbnail = thumbnail, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null, isEditable = editable,
        subtitleRuns = runs,
    )

    private val none = AuraListMarks()

    @Test
    fun `YouTube Music's lists - RD and the PL ones its channel publishes - and the saved ones wear it`() {
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("PLeditorial", author = "YouTube Music"), none)?.origin)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("VLPLcharts", author = "YouTube"), none)?.origin)
        assertEquals("PLcharts", auraGeneratedCoverFor(ytList("VLPLcharts", author = "YouTube"), none)?.frameKey)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("RDCLAK5uy_x"), none)?.origin)
        // On Inicio and the artist's page the author is the subtitle's FIRST run («Playlist», an artist): any run counts.
        val homeCard = ytList("PLhome", author = "Playlist", runs = listOf("Playlist", " • ", "YouTube Music"))
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(homeCard, none)?.origin)
        // Row 1005 (owner 2026-12-07): someone else's list (a community list) wears the frame, saved or not.
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLfan", author = "Playlist", runs = listOf("Playlist", " • ", "Alguien")), none)?.origin)
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLtheirs", author = "Alguien"), none)?.origin)
        assertNull("not a podcast (MPSP…) nor an album list", auraGeneratedCoverFor(ytList("MPSPPLshow", author = "Alguien"), none))
        assertNull(auraGeneratedCoverFor(ytList("OLAK5uy_album", author = "Alguien"), none))
        val saved = AuraListMarks(framed = setOf("PLtheirs"))
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLtheirs", author = "Alguien"), saved)?.origin)
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("VLPLtheirs"), saved)?.origin)
        // Never over a cover uploaded by hand (row 1005: the creator's or the user's, Aura cannot tell), nor a Spotify/Apple artwork.
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", thumbnail = "https://yt3.ggpht.com/studio_square_thumbnail/x"), saved))
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", thumbnail = "https://yt3.ggpht.com/studio_square_thumbnail/x"), none))
        // Row 1005: no community frame before the library's marks are read (it would come and go over the user's ✎ cover).
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", author = "Alguien"), AuraListMarks(loaded = false)))
        assertNull(auraGeneratedCoverFor(ytList("PLmine", editable = true, thumbnail = "https://yt3.ggpht.com/studio_square_thumbnail/x"), none))
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", thumbnail = "https://i.scdn.co/image/x"), saved))
        assertFalse(auraYtMusicAuthor(null))
        assertFalse(auraYtMusicAuthor("Playlist"))
    }

    @Test
    fun `a local cover chosen with the pencil and an imported copy are respected on every screen`() {
        // The ✎ cover stayed local (its upload failed): the library row has it, the YouTube card does not.
        val custom = AuraListMarks(framed = setOf("PLmine"), custom = setOf("PLmine"))
        assertNull(auraGeneratedCoverFor(ytList("PLmine", editable = true), custom))
        assertNull(auraGeneratedCoverFor(ytList("RDCLAK5uy_x"), AuraListMarks(custom = setOf("RDCLAK5uy_x"))))
        // A Migration copy: an editable list of the account, marked by its YouTube id and its library id.
        val imported = AuraListMarks(imported = setOf("PLcopy", "LPabcdefgh"))
        assertNull(auraGeneratedCoverFor(ytList("PLcopy", editable = true), imported))
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLmine", editable = true), imported)?.origin)
        fun entity(id: String, browseId: String?) = PlaylistEntity(id = id, name = "L", browseId = browseId, isEditable = true)
        assertNull(auraGeneratedCoverFor(entity("LPabcdefgh", "PLcopy"), setOf("LPabcdefgh", "PLcopy")))
        assertNull("marked by its library id too", auraGeneratedCoverFor(entity("LPcopyabcd", null), setOf("LPcopyabcd")))
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(entity("LPmineabcd", null), setOf("LPcopyabcd"))?.origin)
    }

    @Test
    fun `saved lists of other people and Aura's lists wear it in the library, imports and automatic lists do not`() {
        fun list(id: String, browseId: String? = null, editable: Boolean = true, thumb: String? = null) =
            auraGeneratedCoverFor(PlaylistEntity(id = id, name = "L", browseId = browseId, isEditable = editable, thumbnailUrl = thumb))
        assertEquals(AuraCoverOrigin.Frame, list("LPabcdefgh", browseId = "PLtheirs", editable = false)?.origin)
        assertEquals(AuraCoverOrigin.Aura, list(PlaylistEntity.generateAuraPlaylistId())?.origin)
        assertEquals(AuraCoverOrigin.Aura, list("AURA_AI_RECS", editable = false)?.origin)
        for (id in listOf("SPOTIFY_PLAYLIST_37i9dQ", "SPOTIFY_LIKED_SONGS", PlaylistEntity.LIKED_PLAYLIST_ID, PlaylistEntity.DOWNLOADED_PLAYLIST_ID)) {
            assertNull(id, list(id))
        }
        assertNull("a ✎ cover wins", list("LPabcdefgh", browseId = "PLtheirs", editable = false, thumb = "content://x/cover.jpg"))
        assertNull("a local list nobody saved from YouTube and the user cannot edit", list("LPabcdefgh", editable = false))
    }

    @Test
    fun `the parsers keep the author and add every subtitle run`() {
        val innertube = File(root, "innertube/src/main/kotlin/com/music/innertube")
        for (page in listOf("pages/HomePage.kt", "pages/ArtistPage.kt", "pages/ArtistItemsPage.kt")) {
            val src = File(innertube, page).readText()
            assertTrue(page, src.contains("subtitleRuns = renderer.subtitle?.runs?.map { it.text },"))
        }
        // HomeViewModel's community filter reads author: the first run, unchanged.
        assertTrue(File(innertube, "pages/HomePage.kt").readText().contains("name = renderer.subtitle?.runs?.firstOrNull()?.text ?: return null,"))
        assertTrue(File(innertube, "models/YTItem.kt").readText().contains("val subtitleRuns: List<String>? = null,"))
    }

    @Test
    fun `only Migration's copies of another service's lists are marked, before the insert and never fatally`() {
        val migration = main("ui/screens/migration/MigrationViewModel.kt").substringAfter("private suspend fun createLocalMirror(").substringBefore("\n    }\n")
        val mark = migration.indexOf("it[ImportedPlaylistIdsKey] = it[ImportedPlaylistIdsKey].orEmpty() + localId + ytmPlaylistId")
        assertTrue(mark >= 0)
        assertTrue("written before the row", mark < migration.indexOf("database.withTransaction { insert(entity) }"))
        assertTrue("a failed write never aborts the import", migration.contains("runCatching {") && migration.contains(".onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }"))
        // The user's own lists brought back (selective migration, a .jrpl file) keep the frame: nothing marks them.
        assertFalse(main("playlistimport/JrPlaylistImporter.kt").contains("ImportedPlaylistIdsKey"))
        assertFalse(main("viewmodels/BackupRestoreViewModel.kt").contains("ImportedPlaylistIdsKey"))
        assertEquals(
            "only createLocalMirror writes the mark",
            listOf("ui/screens/migration/MigrationViewModel.kt"),
            File(root, "app/src/main/kotlin/com/music/echo").walkTopDown()
                .filter { it.isFile && it.extension == "kt" && it.readText().contains("it[ImportedPlaylistIdsKey] =") }
                .map { it.relativeTo(File(root, "app/src/main/kotlin/com/music/echo")).invariantSeparatorsPath }.toList(),
        )
        assertTrue(main("constants/PreferenceKeys.kt").contains("val ImportedPlaylistIdsKey = stringSetPreferencesKey(\"imported_playlist_ids\")"))
    }

    @Test
    fun `every generated cover is drawn as the frame, and a small one keeps the mark`() {
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        val art = generated.substringAfter("internal fun AuraGeneratedArt(").substringBefore("\n}\n")
        assertTrue(art.contains("AuraFramedArt(cover = cover, artUrl = artUrl, seed = seed, frame = frame, decodeTo = decodeTo, modifier = modifier)"))
        assertFalse("no second style left", art.contains("drawWithCache") || art.contains("if (cover.origin"))
        val framed = main("ui/newui/AuraFramedCover.kt")
        assertTrue(framed.contains("val mark = cover.lettering"))
        assertTrue(framed.contains("if (mark) {\n            Image(\n                painter = painterResource(R.drawable.ic_launcher_aura_mono),"))
        // Row 1206 (owner 2026-12-14: «NO LAS QUIERO CON TEXTO ADENTRO»): no name at any size, it is written outside.
        assertFalse("no name inside the frame", framed.contains("BasicText(") || framed.contains("text = cover.title"))
        // «Aparece en» wears it (row 979 had left it alone).
        assertTrue(framed.contains("AuraArtistShelfKind.Guest, AuraArtistShelfKind.Playlists ->"))
    }

    @Test
    fun `the saved lists are known on every screen from one light query, worked off the main thread`() {
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue(generated.contains("internal fun auraGeneratedCoverFor(playlist: PlaylistItem, marks: AuraListMarks = AuraSavedLists.marks)"))
        assertTrue("snapshot state, so a screen redraws when it changes", generated.contains("var marks: AuraListMarks by mutableStateOf(AuraListMarks(loaded = false))"))
        val sync = generated.substringAfter("internal fun AuraSavedListsSync()").substringBefore("\n}\n")
        assertTrue(sync.contains("combine(database.savedOnlinePlaylists(), imported)"))
        assertTrue(sync.contains(".flowOn(Dispatchers.Default)") && sync.contains(".distinctUntilChanged()"))
        val dao = main("db/DatabaseDao.kt")
        assertTrue(
            "the playlist table only: no song-map join, so adding songs does not re-run it",
            dao.contains("@Query(\"SELECT * FROM playlist WHERE browseId IS NOT NULL AND bookmarkedAt IS NOT NULL\")\n    fun savedOnlinePlaylists(): Flow<List<PlaylistEntity>>"),
        )
        assertTrue("started once at the root, phone and TV", main("MainActivity.kt").contains("iad1tya.echo.music.ui.newui.AuraSavedListsSync()"))
    }

    @Test
    fun `inside a list the phone draws the frame whole, square, under the bar once`() {
        val framed = main("ui/newui/AuraFramedCover.kt")
        val card = framed.substringAfter("internal fun AuraFramedHeaderCard(").substringBefore("\n}\n")
        assertTrue(card.contains("val side = minOf(maxWidth, AURA_WIDE_TOP_COVER)") && card.contains(".size(side)") && card.contains("content(side)"))
        assertTrue(card.contains("if (statusBarInset) Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)) else Modifier"))
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        // Row 1044 (owner 2026-12-09: «así como muestra los marcos de Spotify en pantalla completa de sus playlists, así mismo las
        // quiero para las de YouTube Music»): the new design draws the frame as the full-bleed hero first; the card stays for the
        // previous design.
        val phoneHeader = online.substringAfter("val generated = auraGeneratedCoverFor(playlist)\n            if (newDesignHero && listState != null) {")
        assertTrue(phoneHeader.substringBefore("} else if (generated != null) {").contains("AuraAlbumHero("))
        // Row 1049 (owner 2026-12-09, beta8: «se ve horrible… siempre se vea en pantalla completa pero sin el marco»): that hero
        // never draws the frame — the list's plain cover. The previous design's card below is unchanged.
        assertFalse("no frame on the new design's list page", phoneHeader.substringBefore("} else if (generated != null) {").contains("generated"))
        val localPhone = main("ui/newui/AuraLocalPlaylistScreen.kt").substringAfter("val newDesignHero = auraBitChordChrome()")
            .substringBefore("\n                info(false)")
        assertTrue(localPhone.contains("if (generated != null && !newDesignHero) {\n                    AuraFramedHeaderCard("))
        assertFalse("no frame on the new design's list page", localPhone.substringAfter("} else AuraAlbumHero(").contains("generated"))
        val phone = phoneHeader.substringAfter("} else if (generated != null) {").substringBefore("} else {")
        assertTrue(phone.contains("AuraFramedHeaderCard(statusBarInset = false) { side ->") && phone.contains("size = side,") && phone.contains("generated = generated,"))
        // The local list's padding drops the top exactly when it has songs: the card holds the bar then.
        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(local.contains("} else if (playlist?.let { it.songCount > 0 || it.playlist.remoteSongCount != 0 } == true) {"))
        assertTrue(local.contains("statusBarInset = playlist.songCount > 0 || playlist.playlist.remoteSongCount != 0,\n                        content = cover,"))
    }

    @Test
    fun `the artist's see-all grids follow the page and the TV, and a saved list of De la comunidad wears it`() {
        assertNull("an album never", auraArtistShelfCover(
            com.music.innertube.models.AlbumItem(browseId = "MPRE1", playlistId = "OLAK1", title = "Disco", artists = null, thumbnail = "https://i.ytimg.com/x.jpg"),
            AuraArtistShelfKind.Guest,
        ))
        assertTrue(main("ui/newui/AuraArtistItemsScreen.kt").contains("val coverShelf = remember(title, pageItems) { auraArtistShelfKind(ArtistSection(title, pageItems, null)) }"))
        assertTrue(main("ui/newui/AuraAlbumGridScreens.kt").contains("val coverShelf = remember(title, items) { auraArtistShelfKind(ArtistSection(title, items, null)) }"))
        for (path in listOf("ui/newui/AuraArtistItemsScreen.kt", "ui/newui/AuraAlbumGridScreens.kt")) {
            assertTrue(path, main(path).contains("coverShelf = coverShelf,"))
        }
        assertTrue(main("ui/tv/TvArtistItemsScreen.kt").contains("auraArtistShelfCover(yt, coverShelf)"))
        val community = main("ui/screens/HomeScreen.kt").substringAfter("fun CommunityPlaylistCard(").substringBefore("\n}\n")
        assertTrue(community.contains("val framed = iad1tya.echo.music.ui.newui.auraGeneratedCoverFor(item.playlist)"))
        assertTrue(community.contains("generated = framed,") && community.contains("} else Column(modifier = Modifier.fillMaxSize()) {"))
        assertTrue("the Aura Home draws that card", main("ui/newui/AuraHomeScreen.kt").contains("CommunityPlaylistCard("))
    }
}

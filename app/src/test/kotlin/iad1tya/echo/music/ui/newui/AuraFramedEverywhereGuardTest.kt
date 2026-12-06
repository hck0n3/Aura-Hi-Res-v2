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
 * Registry ROWNE8 — owner 2026-12-06: «Todos los estilos de las listas que yo cree más las que crea YouTube Music las quiero con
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

    private fun ytList(id: String, author: String? = null, thumbnail: String? = "https://lh3.googleusercontent.com/a=w544") =
        PlaylistItem(
            id = id, title = "Lista", author = author?.let { Artist(name = it, id = null) }, songCountText = null,
            thumbnail = thumbnail, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
        )

    @Test
    fun `YouTube Music's lists - RD and the PL ones its channel publishes - and the saved ones wear it`() {
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("PLeditorial", author = "YouTube Music"), emptySet())?.origin)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("VLPLcharts", author = "YouTube"), emptySet())?.origin)
        assertEquals("PLcharts", auraGeneratedCoverFor(ytList("VLPLcharts", author = "YouTube"), emptySet())?.frameKey)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("RDCLAK5uy_x"), emptySet())?.origin)
        // Someone else's list: only once it is saved in the library (by its YouTube id, with or without VL).
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", author = "Alguien"), emptySet()))
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLtheirs", author = "Alguien"), setOf("PLtheirs"))?.origin)
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("VLPLtheirs"), setOf("PLtheirs"))?.origin)
        // Never over a cover the user uploaded, nor a Spotify/Apple artwork.
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", thumbnail = "https://yt3.ggpht.com/studio_square_thumbnail/x"), setOf("PLtheirs")))
        assertNull(auraGeneratedCoverFor(ytList("PLtheirs", thumbnail = "https://i.scdn.co/image/x"), setOf("PLtheirs")))
        assertFalse(auraYtMusicAuthor(null))
        assertFalse(auraYtMusicAuthor("Playlist"))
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
    fun `every generated cover is drawn as the frame, and a small one keeps the mark`() {
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        val art = generated.substringAfter("internal fun AuraGeneratedArt(").substringBefore("\n}\n")
        assertTrue(art.contains("AuraFramedArt(cover = cover, artUrl = artUrl, seed = seed, frame = frame, decodeTo = decodeTo, modifier = modifier)"))
        assertFalse("no second style left", art.contains("drawWithCache") || art.contains("if (cover.origin"))
        val framed = main("ui/newui/AuraFramedCover.kt")
        assertTrue(framed.contains("val mark = cover.lettering"))
        assertTrue(framed.contains("if (mark) {\n            Image(\n                painter = painterResource(R.drawable.ic_launcher_aura_mono),"))
        assertTrue("the name only where it is legible", framed.contains("val lettering = cover.lettering && frame >= AURA_GENERATED_TEXT_MIN"))
        // «Aparece en» wears it (row 979 had left it alone).
        assertTrue(framed.contains("AuraArtistShelfKind.Guest, AuraArtistShelfKind.Playlists ->"))
    }

    @Test
    fun `the saved lists are known on every screen from one light query`() {
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue(generated.contains("internal fun auraGeneratedCoverFor(playlist: PlaylistItem, saved: Set<String> = AuraSavedLists.framed)"))
        assertTrue("snapshot state, so a screen redraws when it changes", generated.contains("var framed: Set<String> by mutableStateOf(emptySet())"))
        val sync = generated.substringAfter("internal fun AuraSavedListsSync()").substringBefore("\n}\n")
        assertTrue(sync.contains("database.savedOnlinePlaylists()") && sync.contains(".distinctUntilChanged()"))
        val dao = main("db/DatabaseDao.kt")
        assertTrue(
            "the playlist table only: no song-map join, so adding songs does not re-run it",
            dao.contains("@Query(\"SELECT * FROM playlist WHERE browseId IS NOT NULL AND bookmarkedAt IS NOT NULL\")\n    fun savedOnlinePlaylists(): Flow<List<PlaylistEntity>>"),
        )
        assertTrue("started once at the root, phone and TV", main("MainActivity.kt").contains("iad1tya.echo.music.ui.newui.AuraSavedListsSync()"))
    }

    @Test
    fun `inside a list the phone draws the frame whole`() {
        val framed = main("ui/newui/AuraFramedCover.kt")
        val card = framed.substringAfter("internal fun AuraFramedHeaderCard(").substringBefore("\n}\n")
        assertTrue(card.contains(".size(AURA_WIDE_TOP_COVER)") && card.contains("WindowInsets.systemBars.only(WindowInsetsSides.Top)"))
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        val phone = online.substringAfter("val generated = auraGeneratedCoverFor(playlist)\n            if (generated != null) {").substringBefore("} else {")
        assertTrue(phone.contains("AuraFramedHeaderCard {") && phone.contains("generated = generated,"))
        assertTrue(main("ui/newui/AuraLocalPlaylistScreen.kt").contains("if (generated != null) {\n                    AuraFramedHeaderCard { cover(AURA_WIDE_TOP_COVER) }"))
    }

    @Test
    fun `Aparece en's see-all grid on the phone and a saved list of De la comunidad wear it too`() {
        assertNull("an album never", auraArtistShelfCover(
            com.music.innertube.models.AlbumItem(browseId = "MPRE1", playlistId = "OLAK1", title = "Disco", artists = null, thumbnail = "https://i.ytimg.com/x.jpg"),
            AuraArtistShelfKind.Guest,
        ))
        assertTrue(main("ui/newui/AuraArtistItemsScreen.kt").contains("auraArtistShelfKind(ArtistSection(title, pageItems, null)) == AuraArtistShelfKind.Guest"))
        assertTrue(main("ui/newui/AuraAlbumGridScreens.kt").contains("auraArtistShelfKind(ArtistSection(title, items, null)) == AuraArtistShelfKind.Guest"))
        for (path in listOf("ui/newui/AuraArtistItemsScreen.kt", "ui/newui/AuraAlbumGridScreens.kt")) {
            assertTrue(path, main(path).contains("appearsOn = appearsOn,"))
        }
        val community = main("ui/screens/HomeScreen.kt").substringAfter("fun CommunityPlaylistCard(").substringBefore("\n}\n")
        assertTrue(community.contains("val framed = iad1tya.echo.music.ui.newui.auraGeneratedCoverFor(item.playlist)"))
        assertTrue(community.contains("generated = framed,") && community.contains("} else Column(modifier = Modifier.fillMaxSize()) {"))
        assertTrue("the Aura Home draws that card", main("ui/newui/AuraHomeScreen.kt").contains("CommunityPlaylistCard("))
    }
}

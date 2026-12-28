package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-11-23 (registry row 673): «En tu biblioteca» on an artist's page = only the songs he LIKED and the songs
 * in HIS playlists. The old query (`artistLibraryOrLikedSongs`) also listed the YouTube-library / Spotify-import
 * `inLibrary` stamp, downloads, device files and any playlist row (even a list only opened). No Android SDK in the
 * unit job, so the wiring is pinned as source text.
 */
class ArtistPageLibrarySongsGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun query(dao: String, fn: String) = dao.substringBefore("fun $fn(").substringAfterLast("@Query(")

    @Test
    fun `the artist page query keeps only likes`() {
        // Owner 2026-12-06 (row 965, replaces 2026-12-01's «me gusta, descargado o exportado MP3» and the same day's «me gusta
        // más las descargadas a MP3»): «solo se tiene que rellenar si le he dado me gusta … de lo contrario no tiene que haber
        // nada allí» — a download or an exported MP3 without a like no longer counts.
        val q = query(main("db/DatabaseDao.kt"), "artistPageLibrarySongs")
        val where = q.substringAfter("WHERE").substringBefore("ORDER BY")
        assertTrue(where.contains("song.liked = 1"))
        for (gone in listOf("inLibrary IS NOT NULL", "playlist_song_map", "song.isLocal", "song.isDownloaded")) {
            assertFalse("vuelve a contar $gone", where.contains(gone))
        }
        // No exported MP3s added on top, in the section nor in its «Ver todo».
        for (path in listOf("viewmodels/ArtistViewModel.kt", "viewmodels/LibraryViewModels.kt", "utils/ExportedSongsOnDevice.kt")) {
            assertFalse("$path vuelve a sumar los MP3 exportados", main(path).contains("withExportedOfArtist"))
        }
        val section = main("viewmodels/ArtistViewModel.kt").substringAfter("val artistPageLibrarySongs = ").substringBefore(".stateIn(")
        assertTrue(section.contains("database.artistPageLibrarySongs(artistId, name)\n                .map { songs ->"))
        // Same name bridging as before (YouTube channel id vs local LA######## row).
        assertTrue(where.contains("OR (:artistName != '' AND LOWER(artist.name) = LOWER(:artistName))"))
    }

    @Test
    fun `the old broad query is untouched for the artist menu and the library`() {
        val q = query(main("db/DatabaseDao.kt"), "artistLibraryOrLikedSongs")
        for (kept in listOf("song.inLibrary IS NOT NULL", "song.isDownloaded = 1", "song.isLocal = 1", "EXISTS (SELECT 1 FROM playlist_song_map")) {
            assertTrue("falta $kept", q.contains(kept))
        }
        assertEquals(2, Regex("""artistLibraryOrLikedSongs\(""").findAll(main("ui/menu/ArtistMenu.kt")).count())
        assertTrue(main("viewmodels/LibraryViewModels.kt").contains("database.artistLibraryOrLikedSongs("))
    }

    @Test
    fun `only the online section reads the narrow list, the local and offline page keep the broad one`() {
        val vm = main("viewmodels/ArtistViewModel.kt")
        assertTrue(vm.contains("database.artistPageLibrarySongs(artistId, name)"))
        assertTrue(vm.contains("database.artistLibraryOrLikedSongs(artistId, name)"))
        val screen = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(screen.contains("val artistPageLibrarySongs by viewModel.artistPageLibrarySongs.collectAsState()"))
        assertTrue(screen.contains("if (hideExplicit) artistPageLibrarySongs.filter { !it.song.explicit } else artistPageLibrarySongs"))
        // showLocal (device-files artist / offline fallback) still decides and plays from the broad catalogue.
        assertTrue(screen.contains("showLocal = artistPage == null && hasFailed && allLibrarySongs.isNotEmpty()"))
        assertTrue(screen.contains("allLibrarySongs.filter { !it.song.explicit }"))
        // Row 140/146: the section is still placed after albums and videos — row 1069: in the order the page draws its shelves.
        assertTrue(screen.contains("artistLibraryInsertIndex(appleSectionOrder.map { onlineArtistSections[it].title })"))
        assertTrue(screen.contains("appleSectionOrder.forEachIndexed { position, sectionIndex ->") && screen.contains("if (position == libraryInsertIndex && !libraryPreviewAdded) {"))
    }

    @Test
    fun `the section's full list is the same narrow list, every other way in keeps the wide one`() {
        val screen = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(screen.contains("onClick = { navController.navigate(artistOwnLibrarySongsRoute(artistId, matchName)) },"))
        // Row 965: «Ver todo» matches with the section's own name (an artist with no row under this id listed nothing there).
        assertTrue(screen.contains("\"artist/\$artistId/songs?ownLibrary=true&matchName=\${android.net.Uri.encode(matchName)}\""))
        assertEquals(3, Regex("""matchName = artistPageLibraryName,""").findAll(screen).count())
        assertTrue(main("viewmodels/ArtistViewModel.kt").contains("val artistPageLibraryName: StateFlow<String> = libraryMatchName"))
        // The local / offline page's «Canciones» opens the wide list.
        assertTrue(screen.contains("navController.navigate(\"artist/\${viewModel.artistId}/songs\")"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("route = \"artist/{artistId}/songs?ownLibrary={ownLibrary}&matchName={matchName}\""))
        assertTrue(nav.substringAfter("navArgument(\"matchName\")").substringBefore("}").contains("defaultValue = \"\""))
        assertTrue(nav.contains("matchName = backStackEntry.arguments?.getString(\"matchName\").orEmpty(),"))
        assertTrue(nav.substringAfter("navArgument(\"ownLibrary\")").substringBefore("}").contains("defaultValue = false"))
        val vm = main("viewmodels/LibraryViewModels.kt").substringAfter("class ArtistSongsViewModel").substringBefore("class LibraryMixViewModel")
        assertTrue(vm.contains("private val ownLibrary = savedStateHandle.get<Boolean>(\"ownLibrary\") ?: false"))
        assertTrue(vm.contains("(if (ownLibrary) database.artistPageLibrarySongs(artistId, name) else database.artistLibraryOrLikedSongs(artistId, name))"))
        assertTrue(vm.contains("private val matchName = savedStateHandle.get<String>(\"matchName\").orEmpty()"))
        assertTrue(vm.contains("artist.map { matchName.ifBlank { it?.artist?.name.orEmpty() } }.distinctUntilChanged(),"))
        // Same video rule as the section: «Ocultar vídeos» or Data Saver.
        assertTrue(vm.contains("(it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)"))
    }

    @Test
    fun `YouTube's own library shelf never shows on the artist page, phone or TV`() {
        // Row 965: with no likes YouTube Music's «De tu biblioteca» (the account's library) came back on the phone and always
        // showed on the TV. Now the shelf builder shared by both drops it without a condition.
        val screen = main("ui/newui/AuraArtistScreen.kt")
        val fn = screen.substringAfter("internal fun auraArtistOnlineSections(").substringBefore("return pinLatestArtistRelease(")
        assertFalse(fn.contains("showedLocalLibraryPreview"))
        assertTrue(fn.contains("if (isArtistLibrarySectionTitle(title, yourLibraryTitle, fromYourLibraryTitle)) return@filter false"))
        assertFalse(main("ui/tv/TvArtistScreen.kt").contains("showedLocalLibraryPreview"))
        // Row 140/146: Aura's own shelf still only with songs, after albums and videos.
        assertTrue(screen.contains("val showedLocalLibraryPreview = !showLocal && filteredLibrarySongsYt.isNotEmpty()"))
        assertTrue(screen.substringAfter("private fun LazyListScope.auraArtistLibraryPreviewItems(").substringBefore("item(").contains("if (songs.isEmpty()) return"))
    }

    @Test
    fun `the TV «Tu biblioteca» button shows only with liked songs`() {
        val tv = main("ui/tv/TvArtistScreen.kt")
        assertTrue(tv.contains("val artistPageLibrarySongs by viewModel.artistPageLibrarySongs.collectAsState()"))
        val button = tv.substringAfter("if (artistPageLibrarySongs.isNotEmpty() && !ownFiles) {").substringBefore("if (hasFailed && artistPage == null && !ownFiles) {")
        assertTrue(button.contains("text = stringResource(R.string.your_library)"))
        assertTrue(button.contains("navController.navigate(artistOwnLibrarySongsRoute(viewModel.artistId, artistPageLibraryName))"))
        assertFalse(tv.contains("if (allLibrarySongs.isNotEmpty()) {"))
    }
}

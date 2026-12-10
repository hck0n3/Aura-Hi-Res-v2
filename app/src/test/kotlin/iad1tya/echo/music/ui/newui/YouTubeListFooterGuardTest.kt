package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1066 (owner 2026-12-10, beta9 D): «Al final de cada lista de YouTube Music quiero también los contenidos que ofrecen las
 * que están importadas, así como el final de las de Spotify y las de Apple Music». On the phone the YouTube Music list ends with the foot
 * of row 975: «Quizá te interese» (the author's other lists, then YouTube Music's related items, nothing lost) and «Artistas destacados»;
 * read only once reached and while seen; TV, two columns and search keep the previous foot.
 */
class YouTubeListFooterGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `1066 - the phone page ends with the Spotify and Apple foot, keeping YouTube Music's related items and their menus`() {
        val screen = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        val foot = screen.substringAfter("val listFooter = viewModel.footer.takeIf { footerDesign && !isTvOrCar && headerWidth == null }")
            .substringBefore("item(key = \"aura_op_tail\"")
        assertTrue("the old design, TV, car and two columns keep the old foot", foot.length < screen.length)
        // The route opens this page on every phone, with the new design switch on or off: the gate is the new design's own
        // (on a phone, outside the player and Buscar), read in composition, outside the list.
        assertTrue(screen.contains("val footerDesign = auraBitChordChrome()"))
        assertTrue(main("ui/newui/AuraBitChordChrome.kt")
            .contains("internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current"))
        assertTrue(foot.contains("val shelfItems = if (listFooter == null) relatedItems else {"))
        assertTrue(foot.contains("footerState.ownLists.filterNot { own -> relatedItems.any { it is PlaylistItem && it.id == own.id } } + relatedItems"))
        assertTrue(foot.contains("val shelfTitle = if (listFooter != null) R.string.album_you_might_also_like else R.string.you_might_also_like"))
        assertTrue(foot.contains("if (shelfItems.isNotEmpty() && !isSearching) {"))
        assertTrue(foot.contains("items = shelfItems,"))
        // Hiding is losing: the related cards keep their taps and long-press menus.
        assertTrue(foot.contains("ActionLog.tap(ActionId.OPL_RELATED)") && foot.contains("ActionLog.tap(ActionId.OPL_RELATED_MENU)"))
        // Review: read only once the whole list is in (like aura_xl_footer): each page, the «more» load or the first load re-ran
        // load(), reordering the artists on screen and cancelling their photo requests. By id: a like that only reorders reads nothing.
        val featured = foot.substringAfter("if (listFooter != null && !isSearching && !isLoading && !isLoadingMore && !hasMorePages) {")
        assertTrue(featured.length < foot.length)
        assertTrue(featured.contains("val footerSongs = remember(songs) { songs.sortedBy { it.id } }"))
        assertTrue(featured.contains("LaunchedEffect(footerSongs) { listFooter.load(footerSongs, currentPlaylist.author?.id) }"))
        assertFalse(screen.contains("LaunchedEffect(songs) { listFooter.load("))
        assertTrue(screen.contains("val hasMorePages by viewModel.hasMorePages.collectAsState()"))
        assertTrue(featured.contains("FeaturedArtistsSection("))
        // Its requests only while the list is seen (its ON_START … ON_STOP), as row 975's.
        assertTrue(screen.contains("viewModel.footer.shown.value = listVisible"))
        assertTrue(screen.contains("onDispose { viewModel.footer.shown.value = false }"))
    }

    @Test
    fun `1066 - the author's lists are one request per author and session, never the open list, and never on TV`() {
        val vm = main("viewmodels/OnlinePlaylistViewModel.kt")
        // Every write of the cursor updates its state (also the background loader's this@….continuation), declared before init.
        assertTrue(vm.contains("private set(value) {\n            field = value\n            _hasMorePages.value = value != null\n        }"))
        assertTrue(vm.indexOf("private val _hasMorePages = MutableStateFlow(false)") in 0 until vm.indexOf("var continuation: String? = null"))
        assertTrue(vm.indexOf("var continuation: String? = null") < vm.indexOf("    init {"))
        assertTrue(vm.contains("val footer = ExternalListFooter(context, database, null, null, viewModelScope, youTubeListId = playlistId)"))
        val footer = main("viewmodels/ExternalListFooter.kt")
        assertTrue(footer.contains("val key = key ?: return loadCreatorLists()"))
        val creator = footer.substringAfter("private suspend fun loadCreatorLists() {").substringBefore("\n    }\n")
        assertTrue(creator.contains("creatorId?.takeIf { it.startsWith(\"UC\") } ?: return"))
        assertTrue(creator.contains("creatorLists[creator] ?: run {"))
        assertTrue(creator.indexOf("shown.first { it }") in 0 until creator.indexOf("YouTube.artist(creator)"))
        assertTrue(creator.contains("capped(creatorLists)[creator] = it"))
        assertTrue(creator.contains("creatorListsOf(lists, youTubeListId)"))
        // A photo request cancelled by a reload is not a failure (it would wait a minute before being asked again).
        val photo = footer.substringAfter("private suspend fun photoOf(").substringBefore("\n    }\n")
        assertTrue(photo.contains("YouTube.artist(id).getOrElse { if (it is CancellationException) throw it else null }"))
        assertFalse(photo.contains("YouTube.artist(id).getOrNull()"))
        assertTrue(footer.contains("import kotlinx.coroutines.CancellationException"))
        // The TV page shares the view model but never reaches the foot: no request there.
        assertFalse(main("ui/tv/TvCollectionScreens.kt").contains("footer.load("))
    }
}

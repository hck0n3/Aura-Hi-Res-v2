package iad1tya.echo.music.utils

import iad1tya.echo.music.ui.screens.artist.ArtistLists
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1006 (owner 2026-12-07): Spotify and Apple Music playlists saved to Biblioteca as shortcuts that read the list again. */
class SavedExternalListsTest {

    private val spotify = SavedExternalList("sp~-~37i9dQZF1DZ06evO4tYhX2", "Se incluye", "https://i.scdn.co/image/x", 10L)
    private val apple = SavedExternalList("ap~us~pl.123", "Esenciales", null, 20L)

    @Test
    fun `only Spotify and Apple playlists are saved, never an album of another platform`() {
        assertTrue(SavedExternalLists.canSave(ArtistLists.parseKey(spotify.key)))
        assertTrue(SavedExternalLists.canSave(ArtistLists.parseKey(apple.key)))
        assertFalse(SavedExternalLists.canSave(ArtistLists.parseKey("ar~us~123")))
        assertFalse(SavedExternalLists.canSave(ArtistLists.parseKey("sr~-~abc")))
        assertFalse(SavedExternalLists.canSave(null))
    }

    @Test
    fun `saving toggles, newest first, and survives a round trip`() {
        val one = SavedExternalLists.toggled(emptyList(), spotify)
        val two = SavedExternalLists.toggled(one, apple)
        assertEquals(listOf(apple, spotify), two)
        assertEquals(two, SavedExternalLists.parse(SavedExternalLists.encode(two)))
        assertEquals(listOf(apple), SavedExternalLists.toggled(two, spotify.copy(title = "otro")))
    }

    @Test
    fun `a broken or foreign entry is skipped, never fatal`() {
        assertEquals(emptyList<SavedExternalList>(), SavedExternalLists.parse("{not json"))
        assertEquals(emptyList<SavedExternalList>(), SavedExternalLists.parse(null))
        val json = """[{"k":"ar~us~1","t":"Disco"},{"t":"sin clave"},{"k":"sp~-~abc","t":"L"},{"k":"sp~-~abc","t":"L"}]"""
        assertEquals(listOf(SavedExternalList("sp~-~abc", "L")), SavedExternalLists.parse(json))
    }

    @Test
    fun `the list page offers Guardar on phone and TV and Biblioteca shows the saved ones`() {
        fun main(path: String) = File("src/main/kotlin/com/music/echo/$path").readText()
        val phone = main("ui/newui/AuraExternalListScreen.kt")
        assertTrue(phone.contains("val savedKey = viewModel.listKey?.takeIf { SavedExternalLists.canSave(it) }"))
        assertTrue(phone.contains("onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SAVE); onToggleSave() },"))
        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        assertTrue(tv.contains("val savedKey = viewModel.listKey?.takeIf { SavedExternalLists.canSave(it) }"))
        val library = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(library.contains("items(shownExternal, key = { \"aura_saved_external_\${it.key}\" }) { saved ->"))
        assertTrue("opened live, from its platform", library.contains("auraOpenDiscoveryList(navController, key, saved.title, saved.coverUrl)"))
        assertTrue("none offline: it needs the network", library.contains("offlineLibrary -> emptyList()"))
        // Owner 2026-12-08: the long press opens the list's menu (was a bare «Quitar de la biblioteca» dialog), which keeps that action.
        val open = "menuState.show { SavedExternalListMenu(key, saved.title, saved.coverUrl, menuState::dismiss) }"
        assertTrue("a list its platform took down can still be taken out", library.contains(open))
        assertTrue(main("ui/menu/SavedExternalListMenu.kt").contains("SavedExternalListsStore.toggle(context, saved)"))
        assertTrue("never «Canciones» nor a song's cover", phone.contains("savedEntry ?: SavedExternalList(key.value, title, viewModel.listCover, System.currentTimeMillis()),"))
        assertTrue(phone.contains("savedKey != null && title.isNotBlank() -> false"))
        assertTrue(tv.contains("savedEntry ?: SavedExternalList(key.value, title, viewModel.listCover, System.currentTimeMillis()),"))
        val tvLibrary = main("ui/tv/TvLibraryScreen.kt")
        assertTrue("the TV library shows them too", tvLibrary.contains("tvWithSavedExternal(libraryItems, shownExternal, pins)"))
        assertTrue(tvLibrary.contains("items(\n                    gridItems,\n                    key = { if (it is LocalItem) it.javaClass.simpleName + it.id else \"saved_external_\" + (it as SavedExternalList).key },"))
        assertTrue("and the same menu", tvLibrary.contains(open))
    }

    @Test
    fun `a saved list pinned to Inicio is known by its tile, nothing else is`() {
        val spotifyKey = ArtistLists.parseKey(spotify.key)!!
        assertEquals(spotifyKey, SavedExternalLists.keyOf(ArtistLists.tile(spotifyKey, spotify.title, null, spotify.coverUrl)))
        val appleKey = ArtistLists.parseKey(apple.key)!!
        assertEquals(appleKey, SavedExternalLists.keyOf(ArtistLists.tile(appleKey, apple.title, null, null)))
        assertNull("a release is not a saved list", SavedExternalLists.keyOf(ArtistLists.tile(ArtistLists.parseKey("ar~us~123")!!, "Disco", null, null)))
        assertNull("a YouTube list", SavedExternalLists.keyOf(ArtistLists.tile(spotifyKey, "x", null, null).copy(id = "PLabc")))
    }
}

package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.AlbumEntity
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.ui.newui.AuraResolvedPin
import iad1tya.echo.music.ui.newui.withoutHiddenWeeklyPin
import iad1tya.echo.music.ui.tv.tvPinnedFirst
import iad1tya.echo.music.ui.tv.tvWithSavedExternal
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 955 (owner 2026-12-05): «Las listas de Descubrimiento semanal y Recomendaciones por IA las quiero fijadas de forma automática en
 * el apartado de Biblioteca». Delegated decisions: pinned ONCE (unpinned by the user = stays unpinned), the AI one only once its opt-in is
 * ON, and the TV Library shows the pins too.
 *
 * SUPERSEDED for these two lists by row 1001 (owner 2026-12-06: «Fijadas en Inicio, nada en Biblioteca»): the Library auto-pin is gone
 * and any Library pin of these two lists is taken out at every cold start; they are pinned in Inicio instead (`AuraListHomePinGuardTest`). What stays: the weekly pin
 * follows its setting, the TV puts the pins first, and the two lists do not travel to other devices.
 */
class LibraryAutoPinGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val weekly = LibraryPin(LibraryPinKind.PLAYLIST, "AURA_WEEKLY", "Descubrimiento semanal", local = true)
    private fun pin(id: String, kind: LibraryPinKind = LibraryPinKind.PLAYLIST) = LibraryPin(kind, id, id, pinnedAt = 1L)

    @Test
    fun `the weekly pin follows its setting - off hides it, on brings it back`() {
        val resolved = listOf(
            AuraResolvedPin(weekly, null, null, null),
            AuraResolvedPin(pin("AURA_AI_RECS"), null, null, null),
            AuraResolvedPin(pin("AURA_WEEKLY", LibraryPinKind.ALBUM), null, null, null),
        )
        assertEquals(resolved, withoutHiddenWeeklyPin(resolved, weeklyShown = true))
        assertEquals(listOf("P:AURA_AI_RECS", "A:AURA_WEEKLY"), withoutHiddenWeeklyPin(resolved, weeklyShown = false).map { it.key })
    }

    @Test
    fun `the TV Library puts the pins first, in the pin order, without repeating anything`() {
        val mix = Playlist(PlaylistEntity(id = "own", name = "own"), 0, emptyList())
        val weeklyList = Playlist(PlaylistEntity(id = "AURA_WEEKLY", name = "w", isEditable = false), 30, emptyList())
        val yt = Playlist(PlaylistEntity(id = "row9", name = "yt", browseId = "VLPLx"), 3, emptyList())
        val album = Album(AlbumEntity(id = "MPREb_1", title = "al", songCount = 1, duration = 1))
        val artist = Artist(ArtistEntity(id = "UC1", name = "ar"), 4)
        val all = listOf(mix, weeklyList, yt, album, artist)
        val pins = listOf(pin("UC1", LibraryPinKind.ARTIST), weekly, pin("PLx"), pin("gone"))
        assertEquals(listOf(artist, weeklyList, yt, mix, album), tvPinnedFirst(all, pins))
        // Another chip: only its own kind moves up.
        assertEquals(listOf(weeklyList, yt, mix), tvPinnedFirst(listOf(mix, weeklyList, yt), pins))
        assertSame(all, tvPinnedFirst(all, emptyList()))
    }

    @Test
    fun `the TV Library puts a pinned Spotify or Apple Music list among the pins, in the pin order`() {
        val mix = Playlist(PlaylistEntity(id = "own", name = "own"), 0, emptyList())
        val yt = Playlist(PlaylistEntity(id = "row9", name = "yt", browseId = "VLPLx"), 3, emptyList())
        val spotify = SavedExternalList("sp~-~abc", "S")
        val apple = SavedExternalList("ap~us~pl.1", "A")
        val pins = listOf(pin("sp~-~abc", LibraryPinKind.EXTERNAL_LIST), pin("PLx"), pin("ap~us~gone", LibraryPinKind.EXTERNAL_LIST))
        val items = tvPinnedFirst(listOf(mix, yt), pins)
        assertEquals(listOf(spotify, yt, mix, apple), tvWithSavedExternal(items, listOf(apple, spotify), pins))
        // Not pinned (or pinned as another kind): after the library's items, as before.
        assertEquals(listOf(mix, yt, apple, spotify), tvWithSavedExternal(listOf(mix, yt), listOf(apple, spotify), listOf(pin("sp~-~abc"))))
    }

    @Test
    fun `row 1001 - the workers no longer pin in the Library and take any pin of the list out at every cold start`() {
        for (file in listOf("reco/WeeklyDiscoveryWorker.kt", "reco/AutoRecoPlaylistWorker.kt")) {
            val w = main(file)
            assertTrue("$file: no Library auto-pin any more", !w.contains("autoPinOnce"))
            val kick = w.substringAfter("suspend fun enqueueIfStale(context: Context) {")
            val drop = kick.indexOf("LibraryPinsStore.dropPin(context, LibraryPin.keyOf(LibraryPinKind.PLAYLIST, PLAYLIST_ID))")
            // Owner 2026-12-18: the lists have no switch any more, so the pin is taken out at every cold start, unconditionally.
            assertTrue("$file: taken out at every cold start", drop >= 0)
        }
        val pins = main("utils/LibraryPins.kt")
        assertTrue(!pins.contains("fun autoPinOnce(") && !pins.contains("fun autoPinnedOnce("))
        val drop = pins.substringAfter("suspend fun dropPin(").substringBefore("fun updateDetached(")
        // By id, whoever pinned it (row 955 or the user by hand): no mark is read.
        assertTrue("a plain read first: nothing to take out, nothing written", drop.contains("if (LibraryPins.parse(context.dataStore.data.first()[LibraryPinsKey]).none { it.key == key }) return"))
        assertTrue("one atomic read-modify-write", drop.contains("update(context) { current -> LibraryPins.without(current, key) }"))
        assertTrue("row 955's mark is no longer read", !pins.contains("LibraryAutoPinnedKey") && !main("constants/LibraryPinKeys.kt").contains("libraryAutoPinnedV1\")"))
    }

    @Test
    fun `the phone hub hides the weekly pin with its setting and the TV grid draws the pins first`() {
        val hub = main("ui/newui/AuraLibraryTabs.kt")
        // Owner 2026-12-18: «Descubrimiento semanal» always on, no switch: its pin always shows.
        assertTrue(hub.contains("    val weeklyShown = true\n"))
        assertFalse(hub.contains("WeeklyDiscoveryKey"))
        assertTrue(hub.contains("withoutHiddenWeeklyPin(resolveLibraryPins(pins, playlists, albums, artists), weeklyShown)"))
        val tv = main("ui/tv/TvLibraryScreen.kt")
        assertTrue(tv.contains("val pins by rememberLibraryPins()"))
        assertTrue(tv.contains("remember(filter, playlists, albums, artists, pins) {\n        tvPinnedFirst("))
        // Neither generated list travels to other devices (they are rebuilt on each one): the sync's list rows leave them out.
        assertTrue(main("db/DatabaseDao.kt").contains("AND id NOT IN ('LP_LIKED', 'LP_DOWNLOADED', 'AURA_AI_RECS', 'AURA_WEEKLY')"))
    }
}

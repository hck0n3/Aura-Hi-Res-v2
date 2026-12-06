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
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 955 (owner 2026-12-05): «Las listas de Descubrimiento semanal y Recomendaciones por IA las quiero fijadas de forma automática en
 * el apartado de Biblioteca». Delegated decisions: pinned ONCE (unpinned by the user = stays unpinned), the AI one only once its opt-in is
 * ON, and the TV Library shows the pins too.
 *
 * SUPERSEDED for these two lists by row ROWNE4 (owner 2026-12-06: «Fijadas en Inicio, nada en Biblioteca»): the Library auto-pin is gone
 * and the pin it made is taken back once; they are pinned in Inicio instead (`AuraListHomePinGuardTest`). What stays: the weekly pin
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
    fun `row ROWNE4 takes back once only the pin Aura made, and never a later one`() {
        val mine = listOf(weekly.copy(pinnedAt = 5L), pin("a"))
        val (gone, done) = LibraryPins.withoutAutoPinned(mine, setOf("P:AURA_WEEKLY", "P:AURA_AI_RECS"), weekly.key)
        assertEquals(listOf("P:a"), gone.map { it.key })
        assertEquals("the key leaves the mark: undone once", setOf("P:AURA_AI_RECS"), done)
        // Not in the mark (pinned by the user, or already undone): untouched.
        val (same, sameDone) = LibraryPins.withoutAutoPinned(mine, emptySet(), weekly.key)
        assertSame(mine, same)
        assertTrue(sameDone.isEmpty())
    }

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
    fun `row ROWNE4 - the workers no longer pin in the Library and take back the old pin at every cold start`() {
        for (file in listOf("reco/WeeklyDiscoveryWorker.kt", "reco/AutoRecoPlaylistWorker.kt")) {
            val w = main(file)
            assertTrue("$file: no Library auto-pin any more", !w.contains("autoPinOnce"))
            val kick = w.substringAfter("suspend fun enqueueIfStale(context: Context) {")
            val drop = kick.indexOf("LibraryPinsStore.dropAutoPinned(context, LibraryPin.keyOf(LibraryPinKind.PLAYLIST, PLAYLIST_ID))")
            assertTrue("$file: taken back before the switch's early return", drop >= 0 && drop < kick.indexOf(") return"))
        }
        val pins = main("utils/LibraryPins.kt")
        assertTrue(!pins.contains("fun autoPinOnce(") && !pins.contains("fun autoPinnedOnce("))
        val drop = pins.substringAfter("suspend fun dropAutoPinned(").substringBefore("fun updateDetached(")
        assertTrue("pin and mark in one atomic edit", drop.contains("context.dataStore.edit { prefs ->"))
        assertTrue("a plain read first: nothing to undo, nothing written", drop.contains("if (key !in context.dataStore.data.first()[LibraryAutoPinnedKey].orEmpty()) return"))
        assertTrue(main("constants/LibraryPinKeys.kt").contains("stringSetPreferencesKey(\"libraryAutoPinnedV1\")"))
    }

    @Test
    fun `the phone hub hides the weekly pin with its setting and the TV grid draws the pins first`() {
        val hub = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(hub.contains("val (weeklyShown) = rememberPreference(WeeklyDiscoveryKey, true)"))
        assertTrue(hub.contains("withoutHiddenWeeklyPin(resolveLibraryPins(pins, playlists, albums, artists), weeklyShown)"))
        val tv = main("ui/tv/TvLibraryScreen.kt")
        assertTrue(tv.contains("val pins by rememberLibraryPins()"))
        assertTrue(tv.contains("remember(filter, playlists, albums, artists, pins) {\n        tvPinnedFirst("))
        // Neither generated list travels to other devices (they are rebuilt on each one): the sync's list rows leave them out.
        assertTrue(main("db/DatabaseDao.kt").contains("AND id NOT IN ('LP_LIKED', 'LP_DOWNLOADED', 'AURA_AI_RECS', 'AURA_WEEKLY')"))
    }
}

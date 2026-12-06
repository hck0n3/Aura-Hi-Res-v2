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
 * Row ROWL1B (owner 2026-12-05): «Las listas de Descubrimiento semanal y Recomendaciones por IA las quiero fijadas de forma automática en
 * el apartado de Biblioteca». Delegated decisions: pinned ONCE (unpinned by the user = stays unpinned), the AI one only once its opt-in is
 * ON, and the TV Library shows the pins too.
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
    fun `a generated list is pinned at the head once, and an unpin is respected`() {
        val mine = listOf(pin("a"), pin("b"))
        val (pinned, done) = LibraryPins.autoPinnedOnce(mine, emptySet(), weekly, now = 99L)
        assertEquals(listOf("P:AURA_WEEKLY", "P:a", "P:b"), pinned.map { it.key })
        assertEquals(99L, pinned.first().pinnedAt)
        assertEquals(setOf("P:AURA_WEEKLY"), done)
        // The user unpins it: the next run (the daily check, a cold start, next Monday) does not bring it back.
        val unpinned = LibraryPins.without(pinned, weekly.key)
        val (again, doneAgain) = LibraryPins.autoPinnedOnce(unpinned, done, weekly)
        assertSame(unpinned, again)
        assertEquals(done, doneAgain)
    }

    @Test
    fun `a list the user already pinned is only marked, and a full list pins and marks nothing`() {
        val mine = listOf(pin("a"), weekly.copy(pinnedAt = 5L))
        val (same, done) = LibraryPins.autoPinnedOnce(mine, emptySet(), weekly)
        assertEquals(mine, same)
        assertEquals(setOf("P:AURA_WEEKLY"), done)
        val full = (1..LibraryPins.MAX_PINS).map { pin("p$it") }
        val (stillFull, notDone) = LibraryPins.autoPinnedOnce(full, emptySet(), weekly)
        assertSame(full, stillFull)
        assertTrue("pinned once there is room", notDone.isEmpty())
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
    fun `the two workers pin after the list exists, the AI one only past its opt-in`() {
        val w = main("reco/WeeklyDiscoveryWorker.kt")
        val refresh = w.substringAfter("private suspend fun refresh(").substringBefore("private suspend fun youTubeRelated(")
        assertTrue(refresh.indexOf("LibraryPinsStore.autoPinOnce(applicationContext, libraryPin(name))") > refresh.indexOf("database.withTransaction {"))
        val kick = w.substringAfter("suspend fun enqueueIfStale(context: Context) {")
        assertTrue(kick.indexOf("if (existing?.bookmarkedAt != null) LibraryPinsStore.autoPinOnce(") > kick.indexOf("[WeeklyDiscoveryKey] == false) return"))
        val show = w.substringAfter("suspend fun showInLibrary(").substringBefore("suspend fun enqueueIfStale(")
        val reBookmark = show.indexOf("database.withTransaction { update(existing.copy(bookmarkedAt = bookmarkedAt)) }")
        assertTrue("on: back in the Library first, then pinned", reBookmark >= 0 && show.indexOf("if (shown) LibraryPinsStore.autoPinOnce(context, libraryPin(existing.name))") > reBookmark)
        assertTrue("no early return skips the pin of a list already in the Library", !show.contains("if (bookmarkedAt == existing.bookmarkedAt) return"))

        val ai = main("reco/AutoRecoPlaylistWorker.kt")
        assertTrue(ai.contains("if (prefs[AiRecommendedPlaylistKey] != true) return@withContext Result.success()"))
        val aiRefresh = ai.substringAfter("private suspend fun refresh(").substringBefore("private suspend fun buildTasteFallback(")
        assertTrue(aiRefresh.indexOf("LibraryPinsStore.autoPinOnce(context, libraryPin())") > aiRefresh.indexOf("database.withTransaction {"))
        val aiKick = ai.substringAfter("suspend fun enqueueIfStale(context: Context) {")
        assertTrue(aiKick.indexOf("if (existing?.bookmarkedAt != null) LibraryPinsStore.autoPinOnce(context, libraryPin())") > aiKick.indexOf("[AiRecommendedPlaylistKey] != true) return"))

        val pins = main("utils/LibraryPins.kt")
        assertTrue("pin and mark in one atomic edit", pins.substringAfter("suspend fun autoPinOnce(").substringBefore("fun updateDetached(").contains("context.dataStore.edit { prefs ->"))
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

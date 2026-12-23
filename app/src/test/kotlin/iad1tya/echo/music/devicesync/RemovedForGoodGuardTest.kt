package iad1tya.echo.music.devicesync

import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Row 2113: what the user deletes on one paired device is deleted on the others, and no account brings it back. */
class RemovedForGoodGuardTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun source(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the deleted listens wait on disk until they are in the ledger`() {
        val plays = RemovedPlays.of(folder.root)
        val at = LocalDateTime.of(2026, 12, 22, 10, 0, 5, 999_000_000)
        plays.one("a", at)
        plays.one("a", at)
        plays.one("b", at)
        assertEquals(2, plays.load().size)
        assertEquals("the key the sync gave that listen", LibrarySyncCore.playKey("a", at.toEpochSecond(java.time.ZoneOffset.UTC)), plays.load().first())
        val told = RemovedPlays.of(folder.root).load()
        plays.one("c", at)
        plays.forget(told)
        assertEquals("one deleted meanwhile is still to be told", 1, plays.load().size)
        plays.all(at)
        assertEquals("everything covers each one", 1, plays.load().size)
        plays.forget(plays.load())
        assertEquals(emptyList<String>(), plays.load())
    }

    @Test
    fun `both ways of deleting the History tell it, once the rows are gone`() {
        for ((path, deletion, told) in listOf(
            Triple("ui/menu/SongMenu.kt", "delete(event)", "RemovedPlays.of(context.filesDir).one(event.songId, event.timestamp)"),
            Triple("ui/screens/settings/PrivacySettings.kt", "clearListenHistory()", "RemovedPlays.of(context.filesDir).all("),
        )) {
            val s = source(path)
            assertTrue(path, s.indexOf(deletion) in 0 until s.indexOf(told))
        }
        assertTrue(source("devicesync/LibrarySyncAndroid.kt").contains("RemovedPlays.of(context.filesDir))"))
        assertTrue(source("devicesync/LibrarySyncAdapter.kt").contains("database.syncDeletePlay("))
    }

    @Test
    fun `what the account had, lost and has again was saved again on YouTube, and comes back once`() {
        val store = AccountLost(folder.root, "me")
        fun read(vararg has: String, here: List<String> = listOf("a", "b"), removed: Set<String> = setOf("x"), sure: Boolean = false) =
            store.note("albums", here, removed, has.toSet(), sure)
        read("a", "b", "x")
        assertEquals("an account nobody told: it stays out", emptySet<String>(), read("a", "b", "x"))
        read("a", "b")
        assertEquals("gone there too", setOf("x"), store.lost("albums"))
        assertEquals("saved again", setOf("x"), read("a", "b", "x"))
        assertEquals("until it is really here", setOf("x"), read("a", "b", "x"))
        store.back("albums", listOf("x"))
        assertEquals("a second removal is held back like the first", emptySet<String>(), read("a", "b", "x"))
        read("a", "b")
        read("a", "b", removed = emptySet())
        assertEquals("neither here nor removed: forgotten", emptySet<String>(), store.lost("albums"))
        assertEquals("another account", emptySet<String>(), AccountLost(folder.root, "other").lost("albums"))
    }

    @Test
    fun `a save still on its way to the account is not a loss, so its removal does not come back`() {
        val store = AccountLost(folder.root, "me")
        // A saved x and it is here, not on the account yet.
        store.note("songs:PL1", here = listOf("a", "x"), removed = emptySet(), has = setOf("a"))
        assertEquals(emptySet<String>(), store.lost("songs:PL1"))
        // The save lands and A removes it; this read is made before the removal lands.
        assertEquals(emptySet<String>(), store.note("songs:PL1", here = listOf("a"), removed = setOf("x"), has = setOf("a", "x")))
        assertEquals(emptySet<String>(), store.lost("songs:PL1"))
        // It lands. Only now is it gone from there, and only saving it again brings it back.
        store.note("songs:PL1", here = listOf("a"), removed = setOf("x"), has = setOf("a"))
        assertEquals(setOf("x"), store.note("songs:PL1", here = listOf("a"), removed = setOf("x"), has = setOf("a", "x")))
    }

    @Test
    fun `an empty or halved read proves nothing, and the songs of a deleted list are forgotten`() {
        val store = AccountLost(folder.root, "me")
        val all = listOf("a", "b", "c")
        store.note("songs:PL1", all, emptySet(), all.toSet())
        store.note("songs:PL1", all, emptySet(), emptySet())
        store.note("songs:PL1", all, emptySet(), setOf("a"))
        assertEquals(emptySet<String>(), store.lost("songs:PL1"))
        store.note("songs:PL1", all, emptySet(), emptySet(), sure = true)
        assertEquals("unless YouTube's own count agrees", all.toSet(), store.lost("songs:PL1"))
        store.prune(setOf("albums"))
        assertEquals(emptySet<String>(), store.lost("songs:PL1"))
    }

    @Test
    fun `every whole look at the account is noted, and what comes back is told`() {
        val sync = source("utils/SyncUtils.kt")
        assertTrue("one account, one profile", sync.contains("AccountPush.accountTag()?.let {") && sync.contains("GuestProfile.dir(context.filesDir), \"account_lost\")"))
        assertTrue(sync.substringAfter("private suspend fun savedOnAccount(").substringBefore("\n    }\n").contains("noteLostAlbums(ids)"))
        for (told in listOf("back(LIVE_ALBUMS, listOf(album.id))", "back(LIVE_PLAYLISTS, listOf(playlist.id))", "back(LOST_SONGS + browseId, remoteIds)")) assertTrue(told, sync.contains(told))
        assertTrue("the songs only once they are written", sync.indexOf("back(LOST_SONGS + browseId, remoteIds)") > sync.indexOf("database.clearPlaylist(playlistId)"))
        assertTrue("the ledger is read once per change, not once per list", source("devicesync/LibrarySyncAndroid.kt").contains("removedOnDisk?.takeIf { it.first == stamp }?.second"))
    }

    @Test
    fun `no YouTube pull brings back what another device removed`() {
        val sync = source("utils/SyncUtils.kt")
        fun body(name: String) = sync.substringAfter("private suspend fun $name(").substringBefore("\n    private suspend fun ")
        assertTrue(body("executeSyncLikedSongs").contains("songs.filterNot { removed.song(it.id) && hadBefore?.contains(it.id) != false }"))
        val albums = body("executeSyncLikedAlbums")
        assertTrue(albums.indexOf("removed.album(album.id) && album.id !in lost) return@forEach") in 0 until albums.indexOf("YouTube.album("))
        val lists = body("syncSavedPlaylistsPage")
        assertTrue(lists.indexOf("removed.list(playlist.id) && playlist.id !in lost) continue") in 0 until lists.indexOf("database.insert(playlistEntity)"))
        assertTrue("with the app closed too", sync.contains("LibrarySyncAndroid.removedOnDevices(context)"))
        assertTrue(source("devicesync/LibrarySyncAndroid.kt").contains("RemovedOnDevices.of(LibraryLedgerStore(file).load())"))
        val songs = body("executeSyncPlaylist")
        assertTrue("never one that is here, nor one added again on YouTube", songs.contains("it.id !in lost && it.id !in localIds && (removed.member("))
        assertTrue(songs.indexOf("removed.member(browseId, it.id) || removed.member(playlistId, it.id)") in 0 until songs.indexOf("val remoteIds = songs.map { it.id }"))
    }
}

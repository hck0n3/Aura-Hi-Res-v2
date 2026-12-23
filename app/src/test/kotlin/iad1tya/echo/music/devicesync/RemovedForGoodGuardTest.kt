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

    private val none = emptySet<String>()

    @Test
    fun `what the account had, lost and has again was saved again on YouTube, and comes back once`() {
        val store = AccountLost(folder.root, "me")
        fun read(vararg has: String, removed: Set<String> = setOf("x")) = store.note("albums", listOf("a", "b"), removed, has.toSet())
        read("a", "b", "x")
        assertEquals("an account nobody told: it stays out", none, read("a", "b", "x"))
        read("a", "b")
        assertEquals("one read may be an old copy", none, read("a", "b", "x"))
        read("a", "b")
        assertEquals(none, read("a", "b", "x"))
        assertEquals("two in a row: saved again", setOf("x"), read("a", "b", "x"))
        assertEquals("until it is really here", setOf("x"), store.savedAgain("albums"))
        store.back("albums", listOf("x"))
        read("a", "b", "x")
        assertEquals("a second removal is held back like the first", none, read("a", "b", "x"))
        assertEquals("another account", none, AccountLost(folder.root, "other").savedAgain("albums"))
    }

    /** Reads [has] three times: what would come back, however often the pull runs. */
    private fun AccountLost.reads(here: List<String>, removed: Set<String>, vararg has: String): Set<String> =
        (1..3).flatMapTo(HashSet()) { note("songs:PL1", here, removed, has.toSet()) }

    @Test
    fun `a save still on its way to the account is not a loss, so its removal does not come back`() {
        val store = AccountLost(folder.root, "me")
        val x = setOf("x")
        store.reads(listOf("a", "x"), none, "a") // A saved x and it is here, not on the account yet.
        assertEquals("landed, removed on A, the removal not landed", none, store.reads(listOf("a"), x, "a", "x"))
        store.reads(listOf("a"), x, "a")
        assertEquals("gone from there; saved again there", x, store.reads(listOf("a"), x, "a", "x"))
    }

    @Test
    fun `something lost, added again in Aura and removed again does not come back`() {
        val store = AccountLost(folder.root, "me")
        val x = setOf("x")
        store.reads(listOf("a", "x"), none, "a", "x")
        store.reads(listOf("a"), x, "a") // removed, and the account knows: lost
        store.reads(listOf("a", "x"), none, "a") // he adds it again in Aura; the save has not landed
        assertEquals("landed, removed again, the removal not landed", none, store.reads(listOf("a"), x, "a", "x"))
    }

    @Test
    fun `something deleted on YouTube first and saved there again comes back`() {
        val store = AccountLost(folder.root, "me")
        val x = setOf("x")
        store.reads(listOf("a", "x"), none, "a", "x")
        store.reads(listOf("a", "x"), none, "a") // gone there, still here
        store.reads(listOf("a"), x, "a") // and then here
        assertEquals(x, store.reads(listOf("a"), x, "a", "x"))
    }

    @Test
    fun `an empty or halved read proves nothing, and the songs of a deleted list are forgotten`() {
        val store = AccountLost(folder.root, "me")
        val here = listOf("a", "b", "c"); val x = setOf("x")
        fun again(): Set<String> {
            store.note("songs:PL1", here, x, here.toSet() + x)
            return store.note("songs:PL1", here, x, here.toSet() + x)
        }
        store.note("songs:PL1", here, x, here.toSet() + x)
        store.note("songs:PL1", here, x, none)
        store.note("songs:PL1", here, x, setOf("a"))
        assertEquals(none, again())
        store.note("songs:PL1", here, x, none, sure = true)
        assertEquals("unless YouTube's own count agrees", x, again())
        store.prune(setOf("albums"))
        assertEquals(none, store.savedAgain("songs:PL1"))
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
        assertTrue(albums.indexOf("removed.album(album.id) && album.id !in again) return@forEach") in 0 until albums.indexOf("YouTube.album("))
        val lists = body("syncSavedPlaylistsPage")
        assertTrue(lists.indexOf("removed.list(playlist.id) && playlist.id !in again) continue") in 0 until lists.indexOf("database.insert(playlistEntity)"))
        assertTrue("with the app closed too", sync.contains("LibrarySyncAndroid.removedOnDevices(context)"))
        assertTrue(source("devicesync/LibrarySyncAndroid.kt").contains("RemovedOnDevices.of(LibraryLedgerStore(file).load())"))
        val songs = body("executeSyncPlaylist")
        assertTrue("never one that is here, nor one added again on YouTube", songs.contains("it.id !in again && it.id !in localIds && (removed.member("))
        assertTrue(songs.indexOf("removed.member(browseId, it.id) || removed.member(playlistId, it.id)") in 0 until songs.indexOf("val remoteIds = songs.map { it.id }"))
    }
}

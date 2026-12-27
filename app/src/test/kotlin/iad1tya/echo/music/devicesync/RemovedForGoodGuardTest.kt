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
        assertTrue(source("devicesync/LibrarySyncAndroid.kt").contains("RemovedPlays.of(context.filesDir), FollowTaps.of(context.filesDir))"))
        assertTrue(source("devicesync/LibrarySyncAdapter.kt").contains("database.syncDeletePlay("))
    }

    private val none = emptySet<String>()
    private val kept = emptyMap<String, Long>()
    private val x1 = mapOf("x" to 1L)
    private val x2 = mapOf("x" to 2L)
    private var clock = 0L

    /** A whole read of the list, each one well after the one before. */
    private fun AccountLost.read(here: List<String>, removed: Map<String, Long>, vararg has: String, after: Long = 3_600_000L, sure: Boolean = false): Set<String> {
        clock += after
        return note("songs:PL1", here, removed, has.toSet(), sure, clock)
    }

    /** What would come back however often the pull runs. */
    private fun AccountLost.reads(here: List<String>, removed: Map<String, Long>, vararg has: String): Set<String> =
        (1..3).flatMapTo(HashSet()) { read(here, removed, *has) }

    @Test
    fun `what the account had, lost and has again was saved again on YouTube, and comes back once`() {
        val store = AccountLost(folder.root, "me")
        val a = listOf("a")
        assertEquals("an account nobody told: it stays out", none, store.reads(a, x1, "a", "x"))
        store.read(a, x1, "a")
        assertEquals("one read may be an old copy", none, store.read(a, x1, "a", "x"))
        assertEquals("and so may two seconds apart", none, store.read(a, x1, "a", "x", after = 5_000))
        store.read(a, x1, "a")
        assertEquals("it was an old copy", none, store.read(a, x1, "a", "x"))
        assertEquals("a later read agrees: saved again", setOf("x"), store.read(a, x1, "a", "x"))
        assertEquals("until it is really here", setOf("x"), store.savedAgain("songs:PL1", x1, clock))
        assertEquals("not for another removal", none, store.savedAgain("songs:PL1", x2, clock))
        store.back("songs:PL1", listOf("x"))
        assertEquals("once", none, store.reads(a, x1, "a", "x"))
        assertEquals("another account", none, AccountLost(folder.root, "other").savedAgain("songs:PL1", x1, clock))
    }

    @Test
    fun `a save still on its way to the account is not a loss, so its removal does not come back`() {
        val store = AccountLost(folder.root, "me")
        store.reads(listOf("a", "x"), kept, "a") // A saved x and it is here, not on the account yet.
        assertEquals("landed, removed on A, the removal not landed", none, store.reads(listOf("a"), x1, "a", "x"))
        store.reads(listOf("a"), x1, "a")
        assertEquals("gone from there; saved again there", setOf("x"), store.reads(listOf("a"), x1, "a", "x"))
    }

    @Test
    fun `something lost, added again in Aura and removed again does not come back, read in between or not`() {
        for (readWhileBack in listOf(true, false)) {
            val store = AccountLost(folder.newFolder(), "me")
            store.reads(listOf("a", "x"), kept, "a", "x")
            store.reads(listOf("a"), x1, "a") // removed, and the account knows: lost
            if (readWhileBack) store.reads(listOf("a", "x"), kept, "a") // added again in Aura; the save has not landed
            assertEquals("landed, removed again, the removal not landed ($readWhileBack)", none, store.reads(listOf("a"), x2, "a", "x"))
            store.reads(listOf("a"), x2, "a")
            assertEquals("landed; saved again there ($readWhileBack)", setOf("x"), store.reads(listOf("a"), x2, "a", "x"))
        }
    }

    @Test
    fun `something deleted on YouTube first and saved there again comes back`() {
        val store = AccountLost(folder.root, "me")
        store.reads(listOf("a", "x"), kept, "a", "x")
        store.reads(listOf("a", "x"), kept, "a") // gone there, still here
        store.reads(listOf("a"), x1, "a") // and then here
        assertEquals(setOf("x"), store.reads(listOf("a"), x1, "a", "x"))
    }

    @Test
    fun `an empty or halved read proves nothing, and the songs of a deleted list are forgotten`() {
        val store = AccountLost(folder.root, "me")
        val here = listOf("a", "b", "c")
        store.read(here, x1, "a", "b", "c", "x")
        store.read(here, x1)
        store.read(here, x1, "a")
        assertEquals("nothing was lost", none, store.reads(here, x1, "a", "b", "c", "x"))
        store.read(here, x1, sure = true)
        store.read(here, x1, "a", "b", "c", "x")
        assertEquals("a cut read brings nothing back", none, store.read(here, x1, "x"))
        assertEquals("YouTube's own count agreed that it was empty", setOf("x"), store.read(here, x1, "a", "b", "c", "x"))
        store.prune(setOf("albums"))
        assertEquals(none, store.savedAgain("songs:PL1", x1, clock))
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

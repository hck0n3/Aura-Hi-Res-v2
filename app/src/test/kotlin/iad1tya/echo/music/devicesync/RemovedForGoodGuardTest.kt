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
    fun `no YouTube pull brings back what another device removed`() {
        val sync = source("utils/SyncUtils.kt")
        fun body(name: String) = sync.substringAfter("private suspend fun $name(").substringBefore("\n    private suspend fun ")
        assertTrue(body("executeSyncLikedSongs").contains("songs.filterNot { removed.song(it.id) && hadBefore?.contains(it.id) != false }"))
        val albums = body("executeSyncLikedAlbums")
        assertTrue(albums.indexOf("removed.album(album.id)) return@forEach") in 0 until albums.indexOf("YouTube.album("))
        val lists = body("syncSavedPlaylistsPage")
        assertTrue(lists.indexOf("removed.list(playlist.id)) continue") in 0 until lists.indexOf("database.insert(playlistEntity)"))
        assertTrue("with the app closed too", sync.contains("LibrarySyncAndroid.removedOnDevices(context)"))
        assertTrue(source("devicesync/LibrarySyncAndroid.kt").contains("RemovedOnDevices.of(LibraryLedgerStore(ledgerFile(context, roomDir(group))).load())"))
        val songs = body("executeSyncPlaylist")
        assertTrue("never one that is here, nor one added again on YouTube", songs.contains("it.id !in lost && it.id !in localIds && (removed.member("))
        assertTrue(songs.indexOf("removed.member(browseId, it.id) || removed.member(playlistId, it.id)") in 0 until songs.indexOf("val remoteIds = songs.map { it.id }"))
    }
}

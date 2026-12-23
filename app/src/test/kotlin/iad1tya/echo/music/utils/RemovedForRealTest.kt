package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 2103, owner 2026-12-22: «verifica que todo lo que yo elimine de Aura y de YouTube o de mi cuenta sí se elimine de verdad». */
class RemovedForRealTest {
    private fun src(path: String): String {
        val roots = listOf("src/main/kotlin/com/music/echo", "app/src/main/kotlin/com/music/echo")
        return roots.map { File(it, path) }.first { it.exists() }.readText()
    }

    @Test
    fun `something is gone only after the account had it and two whole reads miss it`() {
        val first = AccountLiveSync.removals(seen = null, missingBefore = emptySet(), now = setOf("a", "b", "c"))
        assertTrue(first.gone.isEmpty())
        val second = AccountLiveSync.removals(first.seen, first.waiting, setOf("b", "c"))
        assertTrue("one read is not proof", second.gone.isEmpty())
        assertEquals(setOf("a"), second.waiting)
        val third = AccountLiveSync.removals(second.seen, second.waiting, setOf("b", "c"))
        assertEquals(setOf("a"), third.gone)
        assertEquals(setOf("b", "c"), third.seen)
    }

    @Test
    fun `what one read skipped and the next one has is not removed`() {
        val second = AccountLiveSync.removals(setOf("a", "b", "c"), emptySet(), setOf("b", "c"))
        val third = AccountLiveSync.removals(second.seen, second.waiting, setOf("a", "b", "c"))
        assertTrue(third.gone.isEmpty() && third.waiting.isEmpty())
    }

    @Test
    fun `an empty or halved list is not believed, however often it repeats`() {
        val seen = (1..10).map { "s$it" }.toSet()
        for (left in listOf(emptySet(), setOf("s1", "s2"))) {
            var r = AccountLiveSync.Removals(emptySet(), seen, emptySet())
            repeat(20) {
                r = AccountLiveSync.removals(r.seen, r.waiting, left)
                assertTrue("$left", r.gone.isEmpty() && r.seen == seen)
            }
            assertTrue("a cut read is not the first of the two looks", AccountLiveSync.removals(r.seen, r.waiting, seen - "s3").gone.isEmpty())
        }
        val refused = AccountLiveSync.removals(seen, setOf("s3"), setOf("s1", "s2"))
        assertTrue("nothing waits, so the list is not read again every few minutes", refused.gone.isEmpty() && refused.waiting.isEmpty())
        assertTrue("one of three is less than half", AccountLiveSync.removals(setOf("a", "b", "c"), setOf("a", "b"), setOf("c")).gone.isEmpty())
        assertTrue(AccountLiveSync.removals(seen, seen, emptySet()).gone.isEmpty())
        assertTrue(AccountLiveSync.removals(seen, seen, setOf("s1", "s2")).gone.isEmpty())
        assertTrue(AccountLiveSync.removals(null, emptySet(), emptySet()).gone.isEmpty())
    }

    @Test
    fun `albums, lists and their songs leave only where the library download is on`() {
        val sync = src("utils/SyncUtils.kt")
        val pass = sync.substringAfter("private suspend fun executeAccountRefresh()").substringBefore("\n    }\n")
        val gate = pass.indexOf("if (!isLibraryPullOn()) return@withContext")
        assertTrue(gate > pass.indexOf("refreshLikes()"))
        assertTrue(gate in 0 until pass.indexOf("dropAlbumsRemovedOnAccount()") && gate < pass.indexOf("dropPlaylistsRemovedOnAccount()"))
        assertTrue(sync.substringAfter("private suspend fun dropSongsRemovedOnAccount(").substringBefore("val stampBefore").contains("!isLibraryPullOn()"))
        assertTrue(sync.substringAfter("private suspend fun isLibraryPullOn()").take(200).contains("isSyncEnabled() && context.dataStore.get(YtmAutoSyncFreqDaysKey"))
    }

    @Test
    fun `an album leaves by its own column`() {
        val body = src("utils/SyncUtils.kt").substringAfter("private suspend fun dropAlbumsRemovedOnAccount()").substringBefore("\n    }\n")
        assertTrue(body.contains("database.syncSetAlbumSaved(it.id, null)") && !body.contains(".copy("))
    }

    @Test
    fun `the refresh on screen spares mobile data`() {
        assertEquals(AccountLiveSync.EVERY_MS, AccountLiveSync.nextLookMs(metered = false, dataSaver = false))
        assertEquals(AccountLiveSync.EVERY_METERED_MS, AccountLiveSync.nextLookMs(metered = true, dataSaver = false))
        assertEquals(null, AccountLiveSync.nextLookMs(metered = true, dataSaver = true))
        assertEquals("Wi-Fi", AccountLiveSync.EVERY_MS, AccountLiveSync.nextLookMs(metered = false, dataSaver = true))
        assertTrue(src("MainActivity.kt").contains("AccountLiveSync.nextLookMs("))
    }

    @Test
    fun `what the account had and lost is never uploaded again`() {
        assertTrue(src("utils/SyncUtils.kt").contains(".filterNot { it.id in heldBefore }"))
        assertTrue(src("utils/SyncUtils.kt").contains("HashSet(remoteIds + refused)"))
        assertTrue(src("utils/SyncUtils.kt").contains("lookAgain(LIVE_LIBRARY, keep.map { it.id })"))
        val upload = src("utils/LibraryUploadSync.kt")
        assertTrue(upload.contains("SyncUtils.likesHeldOnAccount(context)") && upload.contains("SyncUtils.heldOnAccount(context, SyncUtils.LIVE_ALBUMS)"))
    }

    @Test
    fun `a removal is written down before it is sent and never dropped to make room`() {
        val edits = src("utils/RemotePlaylistEdits.kt")
        assertTrue(edits.indexOf("AccountPush.queueInOrder(asked") in 0 until edits.indexOf("val notRemoved = order.withLock"))
        assertTrue(src("utils/AccountPush.kt").contains("takeIf { entries.size > MAX_PENDING } ?: return"))
    }

    @Test
    fun `views are not songs`() {
        assertEquals(null, AccountLiveSync.countOf("0 views"))
        assertEquals(null, AccountLiveSync.countOf("1.200 visualizaciones"))
        assertEquals(25, AccountLiveSync.countOf("25 canciones"))
    }

    @Test
    fun `a list deleted or un-saved in Aura is not brought back by a stale list`() {
        assertTrue(AccountPushPolicy.restoreSuppressed(AccountPushPolicy.Op.PLAYLIST_DELETE, 0L, 1L))
        assertEquals(AccountPushPolicy.Op.PLAYLIST_SAVE.group, AccountPushPolicy.Op.PLAYLIST_DELETE.group)
        assertTrue(src("utils/SyncUtils.kt").contains("if (AccountPush.suppressesRemotePlaylistSave(playlist.id)) continue"))
    }

    @Test
    fun `a song the account did not remove from a list is retried, and an undo drops the retry`() {
        val edits = src("utils/RemotePlaylistEdits.kt")
        assertTrue(edits.contains("retryLater(browseId, notRemoved)"))
        assertTrue(edits.contains("AccountPush.dropPlaylistSongRemoval(browseId, map.songId)") && edits.contains("if (stillThere) return@withLock"))
        assertEquals("song" to "entry", PlaylistLocalRemovals.split(PlaylistLocalRemovals.entry("song", "entry")))
        assertEquals("song" to null, PlaylistLocalRemovals.split(PlaylistLocalRemovals.entry("song", null)))
    }

    @Test
    fun `removing from the library never depends on the menu staying open`() {
        for (path in listOf("ui/menu/SelectionSongsMenu.kt", "ui/menu/YouTubeSelectionSongMenu.kt", "ui/menu/YouTubeSongMenu.kt")) {
            assertFalse(path, src(path).contains("YouTube.toggleSongLibrary("))
            assertTrue(path, src(path).contains("AccountPushPolicy.Op.LIBRARY_REMOVE"))
        }
    }

    @Test
    fun `leaving the library tells the account about the like it drops`() {
        val library = src("db/entities/SongEntity.kt").substringAfter("fun toggleLibrary(")
        assertTrue(library.contains("if (inLibrary != null && liked)") && library.contains("Op.SONG_UNLIKE"))
    }

    @Test
    fun `an answer that says it failed is a failure`() {
        val file = listOf("innertube", "../innertube").map { File(it, "src/main/kotlin/com/music/innertube/YouTube.kt") }.first { it.exists() }.readText()
        assertTrue(file.contains("checkDone(innerTube.deletePlaylist("))
        assertTrue(file.contains("checkDone(innerTube.removeFromPlaylist("))
    }

    @Test
    fun `what is removed on the account leaves Aura also with paired devices`() {
        val sync = src("utils/SyncUtils.kt")
        assertTrue(sync.contains("else dropSongsRemovedOnAccount(operation.browseId, operation.playlistId)"))
        for (start in listOf("private suspend fun dropAlbumsRemovedOnAccount()", "private suspend fun dropPlaylistsRemovedOnAccount()")) {
            val body = sync.substringAfter(start).substringBefore("\n    }\n")
            assertFalse(start, body.contains("libraryOwnedByDevices"))
            assertTrue(start, body.contains("!justSaved(") && body.contains("Op.PLAYLIST_SAVE"))
        }
    }
}

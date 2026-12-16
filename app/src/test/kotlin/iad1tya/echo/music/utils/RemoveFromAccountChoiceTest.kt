package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.utils.RemotePlaylistEdits.SongRemoval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Registry row 1440 (owner 2026-12-16): «cada vez que borro algo de las listas, que me pregunte si también quiero borrarlo de
 * YouTube; no me pregunta y solo lo borra de Aura». Songs leaving the user's own list on his account are asked about, the
 * answer really reaches the account (or really stays in Aura), and the guest profile never writes to the account.
 */
class RemoveFromAccountChoiceTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    private val own = PlaylistEntity(id = "LP1", name = "x", browseId = "PL1", isEditable = true)

    @Test
    fun `only the user's own list on the signed-in account is asked about`() {
        assertEquals(SongRemoval.ASK, RemotePlaylistEdits.songRemoval(own, accountWritesAllowed = true))
        // Signed out or the guest profile: the account is never touched.
        assertEquals(SongRemoval.APP_ONLY, RemotePlaylistEdits.songRemoval(own, accountWritesAllowed = false))
        // No account copy.
        assertEquals(SongRemoval.APP_ONLY, RemotePlaylistEdits.songRemoval(own.copy(browseId = null), true))
        assertEquals(SongRemoval.APP_ONLY, RemotePlaylistEdits.songRemoval(null, true))
        // Someone else's list cannot be edited on the account.
        assertEquals(SongRemoval.APP_ONLY, RemotePlaylistEdits.songRemoval(own.copy(isEditable = false), true))
        // Aura's own copy of a Spotify list: kept equal to the app by the upload pass (row 833).
        assertEquals(SongRemoval.ACCOUNT, RemotePlaylistEdits.songRemoval(own.copy(id = "SPOTIFY_abc"), true))
    }

    @Test
    fun `a song removed only from Aura stays out until the local list has it again`() {
        // Row 1441 changed the shape (entry ids, pruning by the account copy); the rule of row 1440 is the same.
        val remote = listOf("a" to null, "b" to null, "c" to null)
        assertEquals(setOf("b"), PlaylistLocalRemovals.stillHidden(setOf("a", "b"), listOf("a" to null, "c" to null), remote))
        assertTrue(PlaylistLocalRemovals.stillHidden(emptySet(), listOf("a" to null), remote).isEmpty())
    }

    @Test
    fun `row 1441 - a hidden song the account no longer has is forgotten`() {
        val stored = setOf("a", PlaylistLocalRemovals.entry("b", "svB"), "gone", PlaylistLocalRemovals.entry("x", "svGone"))
        val remote = listOf("a" to "svA", "b" to "svB", "x" to "svX")
        assertEquals(setOf("a", "b|svB"), PlaylistLocalRemovals.stillHidden(stored, emptyList(), remote))
    }

    @Test
    fun `row 1441 - one of two copies of the same song stays out on its own`() {
        val stored = setOf(PlaylistLocalRemovals.entry("a", "sv2"))
        // The local list still has the other copy (sv1): the removed copy stays hidden.
        val local = listOf("a" to "sv1")
        val remote = listOf("a" to "sv1", "a" to "sv2")
        val hidden = PlaylistLocalRemovals.stillHidden(stored, local, remote)
        assertEquals(stored, hidden)
        assertFalse(PlaylistLocalRemovals.isHidden(hidden, "a", "sv1"))
        assertTrue(PlaylistLocalRemovals.isHidden(hidden, "a", "sv2"))
        // «Deshacer» puts that very entry back: forgotten.
        assertTrue(PlaylistLocalRemovals.stillHidden(stored, local + ("a" to "sv2"), remote).isEmpty())
        // Without an entry id every copy is left out (the old rule).
        assertTrue(PlaylistLocalRemovals.isHidden(setOf("a"), "a", "sv1"))
        assertEquals("a", PlaylistLocalRemovals.entry("a", null))
    }

    @Test
    fun `row 1441 - the stored set is capped and keeps what was just added`() {
        val capped = PlaylistLocalRemovals.capped(setOf("o1", "o2", "o3"), listOf("n1", "n2"), max = 3)
        assertEquals(3, capped.size)
        assertTrue(capped.containsAll(listOf("n1", "n2")))
        assertEquals(setOf("n1"), PlaylistLocalRemovals.capped(setOf("n1"), listOf("n1"), max = 3))
    }

    @Test
    fun `row 1441 - adding and pruning are one step each and the deleted list is forgotten`() {
        val removals = main("utils/PlaylistLocalRemovals.kt")
        for (fn in listOf("fun add(", "fun reconcile(", "fun forgetList(")) {
            assertTrue(fn, removals.substringBefore(fn).trimEnd().endsWith("@Synchronized"))
        }
        assertFalse("keepOnly wrote back a stale snapshot", removals.contains("fun keepOnly("))
        for (path in listOf("ui/menu/PlaylistMenu.kt", "ui/newui/AuraLocalPlaylistScreen.kt")) {
            assertTrue(path, main(path).contains("iad1tya.echo.music.utils.PlaylistLocalRemovals.forgetList(context, "))
        }
    }

    @Test
    fun `the sync leaves hidden songs out and forgets the ones added back`() {
        val sync = main("utils/SyncUtils.kt")
        val hidden = sync.indexOf("val hiddenLocally = PlaylistLocalRemovals.reconcile(")
        assertTrue(hidden > 0)
        assertTrue(sync.contains("localRows.map { it.song.id to it.map.setVideoId },"))
        assertTrue(sync.contains("fetched.map { it.id to it.setVideoId },"))
        assertTrue(sync.contains("val songs = if (hiddenLocally.isEmpty()) fetched else fetched.filterNot { PlaylistLocalRemovals.isHidden(hiddenLocally, it.id, it.setVideoId) }"))
        // Row 1441: pruned against a COMPLETE read only (row 840), and before the comparison and the rebuild.
        assertTrue(sync.indexOf("if (page.songsContinuation != null) {") in 0 until hidden)
        assertTrue(hidden < sync.indexOf("val remoteIds = songs.map { it.id }"))
        assertTrue(hidden < sync.indexOf("database.clearPlaylist(playlistId)"))
    }

    @Test
    fun `app only never reaches the account, and the guest profile never does`() {
        val edits = main("utils/RemotePlaylistEdits.kt")
        val gate = edits.indexOf("if (!alsoOnAccount || GuestProfile.active) {")
        assertTrue(gate > 0)
        assertTrue(gate < edits.indexOf("val notRemoved = order.withLock { remove(browseId, maps) }"))
        assertTrue(edits.contains("PlaylistLocalRemovals.add(it, localPlaylistId, maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) })"))
        // A removal the account did not complete is said, not only logged.
        assertTrue(edits.contains("R.string.remove_from_account_failed"))
    }

    @Test
    fun `row 1441 - what the account did not remove stays out of the next sync`() {
        val edits = main("utils/RemotePlaylistEdits.kt")
        val incomplete = edits.substringAfter("if (notRemoved.isNotEmpty() && appContext != null) {").substringBefore("Toast.makeText")
        assertTrue(incomplete.contains("PlaylistLocalRemovals.add(appContext, localPlaylistId, notRemoved)"))
        val failed = edits.substringAfter("if (accountAsked && appContext != null) {").substringBefore("Toast.makeText")
        assertTrue(failed.contains("PlaylistLocalRemovals.add(appContext, localPlaylistId, maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) })"))
        // The toast only follows an account call: «Solo de Aura» or an error before it never says the account failed.
        assertTrue(edits.indexOf("accountAsked = true") < edits.indexOf("val notRemoved = order.withLock { remove(browseId, maps) }"))
        assertFalse(edits.contains("if (alsoOnAccount && appContext != null) {"))
        val remove = edits.substringAfter("private suspend fun remove(browseId: String, maps: List<PlaylistSongMap>): List<String> {")
        assertTrue(remove.contains("notRemoved += PlaylistLocalRemovals.entry(map.songId, null)"))
        assertTrue(remove.contains("notRemoved += PlaylistLocalRemovals.entry(map.songId, setVideoId)"))
    }

    @Test
    fun `row 1442 - the answer acts on the rows as they are now`() {
        val a = PlaylistSongMap(id = 1, playlistId = "LP1", songId = "a", position = 0, setVideoId = "sv1")
        val b = PlaylistSongMap(id = 2, playlistId = "LP1", songId = "b", position = 1)
        // Unchanged list: the same rows.
        assertEquals(listOf(a, b), RemotePlaylistEdits.currentRows(listOf(a, b), listOf(a, b)))
        // A rebuild re-inserted everything with new ids and positions (and filled b's entry id).
        val a2 = a.copy(id = 7, position = 1)
        val b2 = b.copy(id = 8, position = 0, setVideoId = "svB")
        assertEquals(listOf(a2, b2), RemotePlaylistEdits.currentRows(listOf(a, b), listOf(b2, a2)))
        // An old id now holding another song is not taken.
        val reused = PlaylistSongMap(id = 1, playlistId = "LP1", songId = "z", position = 0)
        assertEquals(listOf(a2), RemotePlaylistEdits.currentRows(listOf(a), listOf(reused, a2)))
        // Gone from the list: nothing to remove.
        assertTrue(RemotePlaylistEdits.currentRows(listOf(a), listOf(reused)).isEmpty())
        // Two copies: each asked row takes its own.
        val c1 = PlaylistSongMap(id = 3, playlistId = "LP1", songId = "c", position = 2)
        val c2 = PlaylistSongMap(id = 4, playlistId = "LP1", songId = "c", position = 3)
        assertEquals(listOf(c1.copy(id = 9), c2.copy(id = 10)), RemotePlaylistEdits.currentRows(listOf(c1, c2), listOf(c1.copy(id = 9), c2.copy(id = 10))))
    }

    @Test
    fun `row 1442 - the open question holds the sync off and its answer re-reads the rows`() {
        val dialog = main("ui/component/RemoveFromAccountDialog.kt")
        val ask = dialog.substringAfter("RemotePlaylistEdits.SongRemoval.ASK -> {").substringBefore("pending = maps")
        // Row 1444 changed how it is stamped (only the time); the rule of row 1442 is the same.
        assertTrue(ask.contains("withContext(Dispatchers.IO) { database.setPlaylistLastUpdateTime(it.id, stamp, onlyIf = null) }"))
        assertTrue(dialog.contains("val rows = RemotePlaylistEdits.currentRows(maps, current)"))
        assertTrue(dialog.contains("answer(maps, false)") && dialog.contains("answer(maps, true)"))
        assertFalse(dialog.substringAfter("pending?.let { maps ->").substringBefore("return { maps ->").contains("latestOnRemove("))
        // The swipe removes the row it is handed, not the one it captured.
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(screen.contains("swipeRemoval?.invoke(maps.firstOrNull(), alsoOnAccount)"))
        val delete = screen.substringAfter("fun deleteFromPlaylist(alsoOnAccount: Boolean, target: PlaylistSongMap) {").substringBefore("coroutineScope.launch {")
        assertFalse(delete.contains("currentItem.map"))
    }

    @Test
    fun `row 1444 - the stamp touches only the time, cancel puts it back, and the answer outlives the menu`() {
        val dao = main("db/DatabaseDao.kt")
        assertTrue(dao.contains("@Query(\"UPDATE playlist SET lastUpdateTime = :at WHERE id = :id AND (:onlyIf IS NULL OR lastUpdateTime = :onlyIf)\")"))
        assertTrue(dao.contains("suspend fun setPlaylistLastUpdateTime(id: String, at: java.time.LocalDateTime?, onlyIf: java.time.LocalDateTime?)"))
        val dialog = main("ui/component/RemoveFromAccountDialog.kt")
        // The question no longer writes back the whole row it read (a rename or picture landing meanwhile stayed reverted).
        assertFalse(dialog.contains("database.update("))
        val cancel = dialog.substringAfter("ActionLog.tap(ActionId.PLSONG_REMOVE_CANCEL)").substringBefore("latestOnCancel()")
        assertTrue(cancel.contains("stamped?.let { (previous, stamp) ->"))
        assertTrue(cancel.contains("context.applicationScope.launch(Dispatchers.IO) { database.setPlaylistLastUpdateTime(playlistId, previous, onlyIf = stamp) }"))
        val answer = dialog.substringAfter("val answer: (List<PlaylistSongMap>, Boolean) -> Unit = { maps, alsoOnAccount ->").substringBefore("pending?.let { maps ->")
        assertTrue(answer.contains("context.applicationScope.launch(Dispatchers.Main) {"))
        assertFalse(answer.contains("scope.launch {"))
        assertTrue(dialog.contains("import iad1tya.echo.music.applicationScope"))
    }

    @Test
    fun `row 1443 - deleting his own list on the account does not also un-save it`() {
        val menu = main("ui/menu/PlaylistMenu.kt")
        assertTrue(menu.contains("if (playlist.playlist.bookmarkedAt != null && !playlist.playlist.isEditable) {"))
        for (path in listOf("ui/menu/PlaylistMenu.kt", "ui/newui/AuraLocalPlaylistScreen.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("if (listBrowseId != null && ytBrowseId == null) {"))
            assertTrue(path, src.contains("R.string.delete_playlist_sign_in_note"))
        }
        for (dir in listOf("values", "values-es")) {
            assertTrue(dir, res("$dir/strings.xml").contains("<string name=\"delete_playlist_sign_in_note\">"))
        }
    }

    @Test
    fun `every song removal path goes through the question`() {
        for (path in listOf("ui/menu/SongMenu.kt", "ui/menu/SelectionSongsMenu.kt", "ui/newui/AuraLocalPlaylistScreen.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("iad1tya.echo.music.ui.component.rememberPlaylistSongRemover("))
            assertTrue(path, Regex("""RemotePlaylistEdits\.removeInBackground\([^\n]*alsoOnAccount, context\)""").containsMatchIn(src))
            assertFalse("$path: a removal that skips the answer", Regex("""removeInBackground\((this|database), (listOf\([a-zA-Z.]+\)|songPosition)\)""").containsMatchIn(src))
        }
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        // «Cancelar» on a swipe puts the row back; the undo only reaches the account when the removal did.
        assertTrue(screen.contains("coroutineScope.launch { dismissBoxState.reset() }"))
        assertTrue(screen.substringAfter("if (alsoOnAccount) {").substringBefore("} else {").contains("restoreInBackground"))
    }

    @Test
    fun `deleting a whole list asks about the account only when signed in, and un-saves a list someone else owns`() {
        for (path in listOf("ui/menu/PlaylistMenu.kt", "ui/newui/AuraLocalPlaylistScreen.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("val ytBrowseId = listBrowseId?.takeIf { accountWritesAllowed }"))
        }
        assertTrue(main("ui/menu/PlaylistMenu.kt").contains("if (playlist.playlist.isEditable) context.applicationScope.launch(Dispatchers.IO) {"))
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(screen.contains("if (ownList) context.applicationScope.launch(Dispatchers.IO) {"))
        assertTrue(screen.contains("if (alsoDeletedRemotely && !it.playlist.isEditable && it.playlist.bookmarkedAt != null) update(it.playlist.toggleLike())"))
    }

    @Test
    fun `the question is in English and Spanish and logs its three buttons`() {
        val keys = listOf("remove_from_account_title", "remove_from_account_body", "remove_app_only", "remove_app_and_account", "remove_from_account_failed")
        for (dir in listOf("values", "values-es")) {
            val xml = res("$dir/strings.xml")
            for (key in keys) assertTrue("$dir: $key", xml.contains("<string name=\"$key\">"))
        }
        val dialog = main("ui/component/RemoveFromAccountDialog.kt")
        for (id in listOf("PLSONG_REMOVE_APP_ONLY", "PLSONG_REMOVE_ALSO_ACCOUNT", "PLSONG_REMOVE_CANCEL")) {
            assertTrue(id, dialog.contains("ActionLog.tap(ActionId.$id)"))
        }
        // The guest profile and a signed-out session are never asked (and never write to the account).
        assertTrue(dialog.contains("!GuestProfile.active && \"SAPISID\" in parseCookieString(innerTubeCookie)"))
    }
}

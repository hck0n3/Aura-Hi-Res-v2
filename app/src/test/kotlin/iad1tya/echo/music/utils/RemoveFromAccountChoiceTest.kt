package iad1tya.echo.music.utils

import iad1tya.echo.music.db.entities.PlaylistEntity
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
        assertEquals(setOf("b"), PlaylistLocalRemovals.stillHidden(setOf("a", "b"), listOf("a", "c")))
        assertTrue(PlaylistLocalRemovals.stillHidden(emptySet(), listOf("a")).isEmpty())
    }

    @Test
    fun `the sync leaves hidden songs out and forgets the ones added back`() {
        val sync = main("utils/SyncUtils.kt")
        val hidden = sync.indexOf("val hiddenLocally = PlaylistLocalRemovals.hidden(context, playlistId, localIds)")
        assertTrue(hidden > 0)
        assertTrue(sync.contains("val songs = if (hiddenLocally.isEmpty()) fetched else fetched.filter { it.id !in hiddenLocally }"))
        // Filtered before the comparison and the rebuild, pruned right before the rebuild.
        assertTrue(hidden < sync.indexOf("val remoteIds = songs.map { it.id }"))
        val prune = sync.indexOf("PlaylistLocalRemovals.keepOnly(context, playlistId, hiddenLocally)")
        assertTrue(prune > hidden && prune < sync.indexOf("database.clearPlaylist(playlistId)"))
    }

    @Test
    fun `app only never reaches the account, and the guest profile never does`() {
        val edits = main("utils/RemotePlaylistEdits.kt")
        val gate = edits.indexOf("if (!alsoOnAccount || GuestProfile.active) {")
        assertTrue(gate > 0)
        assertTrue(gate < edits.indexOf("val complete = order.withLock { remove(browseId, maps) }"))
        assertTrue(edits.contains("PlaylistLocalRemovals.add(it, localPlaylistId, maps.map { m -> m.songId })"))
        // A removal the account did not complete is said, not only logged.
        assertTrue(edits.contains("R.string.remove_from_account_failed"))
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

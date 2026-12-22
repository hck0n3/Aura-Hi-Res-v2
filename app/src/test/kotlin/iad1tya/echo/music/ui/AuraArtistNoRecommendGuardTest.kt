package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1608 (owner 2026-12-17): the artist page offers «No recomendar» after Suscribirme, and it warns before it acts. */
class AuraArtistNoRecommendGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the round button follows Suscribirme and the page warns before hiding the artist`() {
        val layout = main("ui/newui/AuraArtistAppleLayout.kt")
        val actions = layout.substringAfter("internal fun AuraArtistEditorialActions(").substringBefore("private fun AuraArtistEditorialButton(")
        assertTrue(actions.contains("onDoNotRecommend: (() -> Unit)? = null,"))
        assertTrue(actions.indexOf("checked = subscribed, showIcon = showIcon)") < actions.indexOf("AuraIconGlyph(icon = AuraIcons.Block"))
        val screen = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(screen.contains("val dropId = viewModel.artistId.takeIf { it.startsWith(\"UC\") && !isGuest }"))
        val dialog = screen.substringAfter("if (dropId != null) dropLiked?.let { liked ->").substringBefore("} else Row(")
        assertTrue(dialog.contains("R.plurals.do_not_recommend_drop_artist"))
        assertTrue(dialog.contains("dislikeArtist(dropId)"))
        assertTrue(dialog.contains("ArtistDrop.apply(database, dropId, name)"))
    }

    @Test
    fun `2010 the same button is lit while the artist is hidden and undoes it`() {
        val layout = main("ui/newui/AuraArtistAppleLayout.kt")
        val actions = layout.substringAfter("internal fun AuraArtistEditorialActions(").substringBefore("private fun AuraArtistEditorialButton(")
        assertTrue(actions.contains("if (notRecommended) AuraPalette.Teal else AuraSearchSolidFill"))
        assertTrue(actions.contains("AuraIcons.Block, blockLabel, notRecommended, onDoNotRecommend"))
        val screen = main("ui/newui/AuraArtistScreen.kt")
        val button = screen.substringAfter("onDoNotRecommend = dropId?.let { id ->").substringBefore("if (dropId != null) dropLiked?.let")
        assertTrue(button.indexOf("if (notRecommended) {") in 0 until button.indexOf("ArtistDrop.undo("))
        assertTrue(button.indexOf("ArtistDrop.undo(") < button.indexOf("dropLiked ="))
        assertTrue(button.contains("notRecommended = notRecommended,"))
        assertTrue(screen.contains("disliked.map { dropId != null && dropId in it.artists }"))
    }

    @Test
    fun `2010 what it takes is saved first, and every undo gives it back`() {
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("ArtistDrop.apply(database, dropId, name) { store }"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("ArtistDrop.apply(database, drop.artistId, drop.artistName) { store }"))
        val drop = main("dislike/ArtistDrop.kt")
        val apply = drop.substringAfter("suspend fun apply(").substringBefore("suspend fun undo(")
        // Saved chunk by chunk, each right before it is taken: a drop cut short never records what it left in place.
        for (chunk in apply.split("val keys = step {").drop(1)) {
            assertTrue(chunk.indexOf("remember(ArtistDropRecord(") in 0 until chunk.indexOf("localToggleLike()"))
        }
        assertTrue(apply.contains("if (undos[artistId] != undosBefore) null else AccountPush.queueInOrder(take())"))
        val undo = drop.substringAfter("suspend fun undo(").substringBefore("suspend fun resume(")
        assertTrue(undo.indexOf("store.startArtistUndo(artistId)") in 0 until undo.indexOf("giveBack("))
        assertTrue(undo.indexOf("awaitAccount(store)") in 0 until undo.indexOf("giveBack("))
        assertTrue(undo.indexOf("giveBack(") < undo.indexOf("sendBack("))
        assertTrue(drop.substringAfter("suspend fun resume(").substringBefore("giveBack(").contains("if (!awaitAccount(store)) return@withContext"))
        assertTrue(drop.contains("db.toggleArtistFollow(artistId, fallback = null, shownFollowed = false, localOnly = !toSend.followed)"))
        assertTrue(main("utils/ArtistFollowToggle.kt").contains("if (localOnly) it.localToggleLike() else it.toggleLike("))
        // Never waits for the network with the lock held: nothing is sent inside a locked step.
        assertTrue(drop.substringAfter("val keys = lock.withLock {").substringBefore("queued\n            }").contains("queueInOrder("))
        assertTrue(drop.contains("if (!AccountPush.sendQueued(keys)) return\n"))
        assertTrue(drop.contains("store.forgetLikedOnAccount(record.songs.keys)"))
        val app = main("App.kt")
        assertTrue("only in the main process", app.indexOf("DEFAULT PROCESS ONLY") in 0 until app.indexOf("ArtistDrop.resume("))
        // Row 835: what is still to be sent never reaches another account, and waits when there is none.
        val send = drop.substringAfter("private suspend fun sendBack(")
        assertTrue(send.indexOf("val account = AccountPush.accountTag() ?: return") in 0 until send.indexOf("queueInOrder("))
        assertTrue(send.indexOf("if (!ArtistDropRecord.sameAccount(record.account, account)) {") in 0 until send.indexOf("queueInOrder("))
        assertTrue(main("utils/AccountPush.kt").substringAfter("class AccountPushWorker(").contains("ArtistDrop.resume("))
        assertTrue(main("devicesync/LibrarySyncAdapter.kt").contains("dislikes.editArtistDrop(id) { r -> r?.takeIf { it.step != ArtistDropRecord.Step.TAKEN } }"))
        for (file in listOf("ui/menu/YouTubeArtistMenu.kt", "ui/newui/AuraSearchDetailPane.kt", "ui/screens/settings/HiddenItemsScreen.kt")) {
            assertTrue(file, main(file).contains("ArtistDrop.undo(store, "))
        }
        val sync = main("utils/SyncUtils.kt")
        assertTrue(sync.contains("if (song.id in beingRestored || AccountPush.currentSongRatingOp(song.id) == AccountPushPolicy.Op.SONG_LIKE) return@forEach"))
        assertTrue(sync.contains(".filterNot { it.id in beingRestored || AccountPush.currentSongRatingOp(it.id) == AccountPushPolicy.Op.SONG_LIKE }"))
    }
}

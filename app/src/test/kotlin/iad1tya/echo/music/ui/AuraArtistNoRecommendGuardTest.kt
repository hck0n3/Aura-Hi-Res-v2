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
        for (file in listOf("ui/newui/AuraArtistScreen.kt", "ui/newui/AuraPlayer.kt")) {
            val code = main(file)
            assertTrue(file, code.indexOf("ArtistDrop.remembering(store") in 0 until code.indexOf("ArtistDrop.apply(database"))
        }
        val drop = main("dislike/ArtistDrop.kt")
        val remembering = drop.substringAfter("suspend fun remembering(").substringBefore("suspend fun undo(")
        assertTrue(remembering.indexOf("store.rememberArtistDrop(") in 0 until remembering.indexOf("drop()\n"))
        val undo = drop.substringAfter("suspend fun undo(")
        // The mark goes at once, before waiting for a drop still running; the account comes after Aura and the record.
        assertTrue(undo.indexOf("store.undislikeArtist(artistId)") in 0 until undo.indexOf("lock.withLock"))
        assertTrue(undo.contains("db.toggleArtistFollow(artistId, fallback = null, shownFollowed = false)"))
        assertTrue(undo.indexOf("store.forgetArtistDrop(artistId)") in 0 until undo.indexOf("AccountPush.sendInOrder"))
        for (file in listOf("ui/menu/YouTubeArtistMenu.kt", "ui/newui/AuraSearchDetailPane.kt", "ui/screens/settings/HiddenItemsScreen.kt")) {
            assertTrue(file, main(file).contains("ArtistDrop.undo(store, "))
        }
        val sync = main("utils/SyncUtils.kt")
        assertTrue(sync.contains("if (AccountPush.currentSongRatingOp(song.id) == AccountPushPolicy.Op.SONG_LIKE) return@forEach"))
        assertTrue(sync.contains(".filterNot { AccountPush.currentSongRatingOp(it.id) == AccountPushPolicy.Op.SONG_LIKE }"))
    }
}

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
}

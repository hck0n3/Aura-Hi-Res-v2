package iad1tya.echo.music.ui.tv

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 2376: «Transición DJ» or «DJ Pro», one press away on the TV player, and never both. */
class TvDjMenuGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }

    private fun tv(file: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/$file").readText().replace("\r\n", "\n")

    @Test
    fun `the TV player has its own button and one mode turns the other off`() {
        val player = tv("TvNowPlaying.kt")
        assertTrue(player.contains("TvDjButton(transition = djTransition || djProSaved, pro = djPro,"))
        assertTrue(player.contains("if (djOpen) TvDjMenu(onDismiss = { djOpen = false })"))
        assertTrue("the video's controls stay while it is open", player.contains("infoOpen || djOpen ||"))
        val menu = tv("TvDjMenu.kt")
        assertTrue(menu.contains("saveDj(on); saveDjPro(false)") && menu.contains("saveDjPro(on); saveDj(false)"))
        assertTrue("a solid window in the middle", menu.contains("TvMenuPanel(visible = true, onDismiss = onDismiss, centred = true"))
    }
}

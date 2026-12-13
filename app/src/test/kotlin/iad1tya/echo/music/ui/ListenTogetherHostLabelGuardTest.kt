package iad1tya.echo.music.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 1142: a guest sees «Anfitrión» on the host's row; only the host reads «Eres el anfitrión». */
class ListenTogetherHostLabelGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun `the host badge depends on who is looking`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/ListenTogetherScreen.kt").readText()
        // Both member lists: the list (wide, old design) and the bubbles (the new design's upright phone).
        assertTrue(src.split("if (member.userId == currentUserId) R.string.listen_together_you_are_host else R.string.host_label,").size == 3)
        assertTrue(!src.contains("text = stringResource(R.string.listen_together_you_are_host)"))
        val about = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/AboutScreen.kt").readText()
        val ytm = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/YtmSyncScreen.kt").readText()
        // The sync starts off on a fresh install (GoogleSyncDefaults.autoSyncFreqDays): no text claims «every 3 days» by default.
        for (text in listOf(about, ytm)) {
            assertTrue(!text.contains("cada 3 días por defecto"))
            assertTrue(!text.contains("sola cada 3 días."))
            assertTrue(!text.contains("se actualiza sola cada 3 días"))
        }
    }
}

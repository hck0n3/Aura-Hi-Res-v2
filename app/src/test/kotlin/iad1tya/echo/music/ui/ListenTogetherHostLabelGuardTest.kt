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
        assertTrue(src.contains("if (member.userId == currentUserId) R.string.listen_together_you_are_host else R.string.host_label,"))
    }
}

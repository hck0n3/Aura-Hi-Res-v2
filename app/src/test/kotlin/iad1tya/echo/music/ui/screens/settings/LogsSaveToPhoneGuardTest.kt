package iad1tya.echo.music.ui.screens.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2200 (owner 2026-12-23): Ajustes ▸ Registros can save the log as a .txt in the phone's Downloads, next to
 * Share, with the same bundle Share sends, and Share/Copy stay.
 */
class LogsSaveToPhoneGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val screen by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/LogsScreen.kt")
            .also { assertTrue("LogsScreen.kt se movió", it.isFile) }.readText()
    }

    @Test
    fun `save button sits next to share and copy`() {
        assertTrue(screen.contains("ActionId.LOGS_SAVE"))
        assertTrue(screen.contains("ActionId.LOGS_SHARE"))
        assertTrue(screen.contains("ActionId.LOGS_COPY"))
        assertTrue(screen.contains("R.string.logs_save_phone"))
    }

    @Test
    fun `saves the full bundle into Downloads as plain text`() {
        val save = screen.substringAfter("private fun saveAllLogsToDownloads")
        assertTrue(save.contains("AppLogger.buildFullShareBundle"))
        assertTrue(save.contains("MediaStore.Downloads.EXTERNAL_CONTENT_URI"))
        assertTrue(save.contains("\"text/plain\""))
        assertTrue(save.contains("IS_PENDING, 0"))
    }

    @Test
    fun `older phones get the system save dialog and every save has a new name`() {
        assertTrue(screen.contains("ActivityResultContracts.CreateDocument(\"text/plain\")"))
        assertTrue(screen.contains("\"Aura-registro-\""))
        assertTrue(screen.contains("yyyy-MM-dd_HH-mm-ss"))
    }
}

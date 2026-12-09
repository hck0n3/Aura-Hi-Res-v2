package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1053 (owner, beta7, new design): «Cuando minimizo la app y quiero volver a ella no está donde la dejé, por ejemplo
 * cuando tengo el reproductor en pantalla completa». The same service reuses its PlayerConnection on return, so nothing moves the
 * sheet; a NEW one (Android stopped the service, or the process, while the app was away) connects before its saved queue lands,
 * and MainActivity's connection effect dismissed the open player, which then came back as the mini (PLAYLIST_CHANGED →
 * collapseSoft). A sheet restored open with the screen also starts its slide at 0, where `isDismissed` reads true.
 */
class PlayerSheetReturnGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val effect by lazy {
        main("MainActivity.kt").substringAfter("val sheetForConnection by androidx.compose.runtime.rememberUpdatedState(playerBottomSheetState)")
            .substringBefore("// Row 770:")
    }

    @Test
    fun `the connection effect waits for the saved queue before dismissing the sheet, not on TV`() {
        assertTrue(effect.startsWith("\n                LaunchedEffect(playerConnection) {"))
        val wait = effect.indexOf(
            "if (player.currentMediaItem == null && !tvShell) {\n" +
                "                        connection.service.playerStateRestoreDone.first { it }\n" +
                "                    }",
        )
        val dismiss = effect.indexOf("sheetForConnection.dismiss()")
        assertTrue(wait > 0)
        assertTrue(dismiss > wait)
        // The decision reads the sheet after the wait (the remembered one may have been replaced meanwhile).
        assertEquals(0, Regex("""playerBottomSheetState\.""").findAll(effect).count())
    }

    @Test
    fun `a sheet restored open or collapsed is not collapsed while it slides up from 0`() {
        assertTrue(
            effect.contains(
                "if (sheetForConnection.isDismissed && (tvShell || sheetForConnection.anchor == " +
                    "iad1tya.echo.music.ui.component.dismissedAnchor)) {\n" +
                    "                            sheetForConnection.collapseSoft()",
            ),
        )
        // With no song, a sheet restored open (still at 0, reading dismissed) is dismissed too, or the full player stays empty.
        assertTrue(
            effect.contains(
                "if (!sheetForConnection.isDismissed ||\n" +
                    "                            !tvShell && sheetForConnection.anchor != iad1tya.echo.music.ui.component.dismissedAnchor\n" +
                    "                        ) {\n" +
                    "                            sheetForConnection.dismiss()",
            ),
        )
        val sheet = main("ui/component/BottomSheet.kt")
        assertTrue(sheet.contains("    val anchor: Int\n        get() = readAnchor()"))
        assertTrue(sheet.contains("readAnchor = { previousAnchor },"))
        // The anchor is the saved one (survives the activity being recreated or the process killed).
        assertTrue(sheet.contains("var previousAnchor by rememberSaveable {"))
    }

    @Test
    fun `the restore signal the effect waits on is bounded and always completes`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("val playerStateRestoreDone = MutableStateFlow(false)"))
        assertTrue(service.contains("}.invokeOnCompletion { playerStateRestoreDone.value = true }"))
        assertTrue(service.contains("if (!playerStateRestoreLaunched) playerStateRestoreDone.value = true"))
        assertTrue(service.contains("withTimeoutOrNull(RESTORE_STATE_WAIT_MS) {"))
    }

    @Test
    fun `the same service on return keeps its PlayerConnection, so the effect does not run again`() {
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("if (existing != null && existing.service === service.service) {"))
    }
}

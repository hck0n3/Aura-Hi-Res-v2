package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1714 (owner 2026-12-20, «usuarios reportan que de repente se baja el volumen»): a duck (focus -3) keeps the focus,
 * and the volume a duck left behind comes back when our own focus request is granted (Android never reports that grant).
 */
class FocusDuckRestoreGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a duck keeps the focus and a granted request gives the volume back`() {
        val policy = main("playback/AudioFocusPolicy.kt")
        val duck = policy.substringAfter("FOCUS_LOSS_TRANSIENT_CAN_DUCK -> Decision(").substringBefore("abandonFocus = false,")
        assertTrue(duck.contains("hasAudioFocus = true,"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (decision.volume != null) focusVolumeDucked = focusChange == AudioFocusPolicy.FOCUS_LOSS_TRANSIENT_CAN_DUCK"))
        val request = service.substringAfter("private fun requestAudioFocus(): Boolean {").substringBefore("private fun abandonAudioFocus()")
        val granted = request.indexOf("hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED")
        val restore = request.indexOf("if (hasAudioFocus && focusVolumeDucked) {")
        assertTrue(granted in 0 until restore)
        assertTrue(request.contains("player.volume = (if (isMuted.value) 0f else playerVolume.value) * sleepFadeGain"))
    }
}

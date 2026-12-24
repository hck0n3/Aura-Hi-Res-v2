package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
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
        val request = service.substringAfter("private fun requestAudioFocus(): Boolean {").substringBefore("private fun abandonAudioFocus()")
        val granted = request.indexOf("hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED")
        val restore = request.indexOf("setFocusDuck(AudioFocusPolicy.duckGainAfterRequest(hasAudioFocus, focusDuckGain)) // rows 1516, 1714")
        assertTrue(granted in 0 until restore)
    }

    /**
     * Row 2240 (owner 2026-12-24, «Aura sigue sonando muy fuerte para distinguir el audio que quiero escuchar»): Aura, not
     * Android, lowers the music under another app's audio, far enough to follow a voice, in every player's sink.
     */
    @Test
    fun `row 2240 - Aura ducks the music itself, at least 20 dB, in every sink`() {
        assertTrue("20 dB or more", AudioFocusPolicy.DUCK_VOLUME_FACTOR <= 0.1f)
        assertTrue("still heard, not muted", AudioFocusPolicy.DUCK_VOLUME_FACTOR > 0f)
        val service = main("playback/MusicService.kt")
        val setup = service.substringAfter("private fun setupAudioFocusRequest() {").substringBefore("\n    }\n")
        assertTrue("without it Android ducks alone and never tells Aura", setup.contains(".setWillPauseWhenDucked(true)"))
        assertTrue(service.contains("private fun sinkGain(): Float = speakerVolumeCapGain * focusDuckLevel"))
        assertTrue(service.contains("if (!wasDucked) decision.volume?.let { player.volume = it * sleepFadeGain }"))
        val abandon = service.substringAfter("private fun abandonAudioFocus() {").substringBefore("\n    }\n")
        assertTrue(abandon.contains("setFocusDuck(1f)"))
    }

    @Test
    fun `row 2240 - a permanent loss fades out before the pause and never takes the focus back meanwhile`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (focusChange == AudioFocusPolicy.FOCUS_LOSS && player.isPlaying) fadeOutThenPauseForFocus() else pauseForFocus()"))
        val fade = service.substringAfter("private fun fadeOutThenPauseForFocus() {").substringBefore("\n    }\n")
        val pause = fade.indexOf("if (player.playWhenReady) pauseForFocus()")
        assertTrue(fade.indexOf("glideFocusDuck(0f)") in 0 until pause)
        assertTrue("the level comes back after the pause", fade.indexOf("endFocusFade()") > pause)
        assertTrue("a returning focus cancels it", service.contains("if (gain == focusDuckGain && !focusLossFading) return"))
        assertTrue(service.contains("if (focusLossFading) return false // row 2240"))
        assertTrue("a user pause ends the fade", service.contains("wasPlayingBeforeAudioFocusLoss = false\n                if (focusLossFading) endFocusFade()"))
        assertTrue("a play never starts silent", service.contains("if (hasAudioFocus && focusDuckLevel < 1f) endFocusFade()"))
    }

    @Test
    fun `row 2240 - the glide moves one way and ends exactly at its target`() {
        val duck = AudioFocusPolicy.DUCK_VOLUME_FACTOR
        val down = AudioFocusPolicy.duckGlide(1f, duck)
        assertEquals(duck, down.last(), 0f)
        assertEquals(down.sortedDescending(), down)
        val up = AudioFocusPolicy.duckGlide(duck, 1f)
        assertEquals(1f, up.last(), 0f)
        assertEquals(up.sorted(), up)
        assertTrue("down faster than up", down.size < up.size)
    }
}

package iad1tya.echo.music.playback

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 1693 (owner 2026-12-18): on the lock screen the heart never takes the «next» (or «previous») button's place. */
class LockScreenSkipSlotsGuardTest {

    @Test
    fun `the session reserves both skip places`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val svc = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        val build = svc.substringAfter(".Builder(this, player, mediaLibrarySessionCallback)").substringBefore(".build()")
        assertTrue(build.contains("putBoolean(androidx.media3.session.MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)"))
        assertTrue(build.contains("putBoolean(androidx.media3.session.MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)"))
    }
}

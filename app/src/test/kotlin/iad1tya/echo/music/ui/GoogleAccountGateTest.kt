package iad1tya.echo.music.ui

import iad1tya.echo.music.utils.googleAccountMissing
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-26: «necesito que sea obligatorio el inicio de sesión en Google, sí o sí». */
class GoogleAccountGateTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `only a signed-in owner or a guest gets in`() {
        assertTrue(googleAccountMissing(null, guest = false))
        assertTrue(googleAccountMissing("", guest = false))
        assertTrue("a visitor's cookie is not an account", googleAccountMissing("VISITOR_INFO1_LIVE=x", guest = false))
        assertFalse(googleAccountMissing("SID=a; SAPISID=b", guest = false))
        assertFalse("the guest has no account", googleAccountMissing("", guest = true))
    }

    @Test
    fun `the gate wraps the app, inside the licence`() {
        val activity = main("MainActivity.kt")
        val licence = activity.indexOf("LicenseGate {")
        val gate = activity.indexOf("iad1tya.echo.music.ui.screens.GoogleAccountGate {")
        assertTrue(licence in 0 until gate)
        assertTrue(activity.substring(gate).lineSequence().drop(1).first().trim() == "echomusicApp(")
    }

    @Test
    fun `the player refuses on its own, for the notification, the car and the widgets`() {
        val service = main("playback/MusicService.kt")
        val body = service.substringAfter("override fun onPlayWhenReadyChanged(")
        val refuse = body.indexOf("if (playWhenReady && refuseSignedOutPlayback()) return")
        assertTrue(refuse in 0 until body.indexOf("skipNotRecommendedArtist()"))
        assertTrue("signing out stops the music", service.contains("if (missing && player.playWhenReady) refuseSignedOutPlayback()"))
        assertTrue("also what is casting", service.contains("if (missing) pauseEveryOutput()"))
    }

    @Test
    fun `a guest needs the owner's account`() {
        assertTrue(main("ui/screens/GoogleAccountGate.kt").contains("if (!context.ownerHasGoogleAccount()) GuestProfile.switchTo(context, guest = false)"))
    }

    @Test
    fun `a cookie typed by hand is stored only once YouTube accepts it`() {
        val login = main("ui/screens/YouTubeLoginActivity.kt")
        assertTrue(login.contains("tryCompleteWithCookie(input.text.toString().trim(), typed = true)"))
        assertTrue(login.contains("if (!typed) applicationScope.launch {"))
        assertEquals("the only place that stores it", 1, Regex(Regex.escape("it[InnerTubeCookieKey] = sessionCookie")).findAll(login).count())
    }

    @Test
    fun `a stored session that could not be decrypted is still an account`() {
        assertTrue(main("utils/DataStore.kt").contains(".let { it.isNullOrEmpty() || SecretCrypto.decryptOrNull(it)?.let { opened -> !isLoggedCookie(opened) } == true }"))
        assertTrue(main("ui/screens/GoogleAccountGate.kt").contains("context.confirmGoogleAccountMissing(cookie)"))
        assertTrue(main("playback/MusicService.kt").contains(".map { confirmGoogleAccountMissing(it) }"))
    }
}

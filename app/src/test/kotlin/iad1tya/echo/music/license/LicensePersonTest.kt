package iad1tya.echo.music.license

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2296: a license is counted by person (three devices, or two people with one each). */
class LicensePersonTest {
    private fun main(path: String) = File("src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the tags are the ones Aura PC computes`() {
        val tags = LicensePerson.tags("KEY-1", "Ana@Example.com ", "123||", "@ana")
        // The same three values as crates/license/src/person.rs.
        assertEquals(
            listOf("c82f2e3a6808ebf881d977101793394e", "23d7e6c42e0e981311eea3a071612966", "566a86d70c90624cb904a0cfb0d37372"),
            tags,
        )
        assertNotEquals(tags, LicensePerson.tags("KEY-2", "Ana@Example.com ", "123||", "@ana"))
    }

    @Test
    fun `what Google does not say is nobody's name`() {
        assertEquals(emptyList<String>(), LicensePerson.tags("KEY-1", null, "undefined", " "))
        assertEquals(1, LicensePerson.tags("KEY-1", "null", "", "@ana").size)
    }

    @Test
    fun `the server's answers about sharing`() {
        for (reason in listOf("shared", "people_limit")) {
            assertEquals(LicenseStatus.DEVICE_SHARED, LicenseStatusParser.parse("""{"status":"device_mismatch","reason":"$reason"}"""))
        }
        assertEquals(LicenseStatus.DEVICE_MISMATCH, LicenseStatusParser.parse("""{"status":"device_mismatch","reason":"device_limit"}"""))
        assertEquals(3, LicenseStatusParser.ownDevices("""{"status":"active","email_ok":true,"devices":3}"""))
        assertTrue(LicenseStatusParser.sharedNow("""{"status":"active","email_ok":true,"devices":1,"shared":true}"""))
        assertTrue(LicenseStatusParser.canShareMaster("""{"status":"active","master":true,"can_share":true}"""))
        // A server from before this rule, and garbage.
        for (body in listOf("""{"status":"active","email_ok":true}""", """{"status":"active","master":true}""", "<html>")) {
            assertEquals(1, LicenseStatusParser.ownDevices(body))
            assertFalse(LicenseStatusParser.sharedNow(body))
            assertFalse(LicenseStatusParser.canShareMaster(body))
        }
    }

    @Test
    fun `whoever got a master key is not offered to pass it on, and nothing is sent before the place is kept`() {
        val manager = main("license/LicenseManager.kt")
        assertTrue(manager.contains("(!isMasterKey(context) || prefs(context).getBoolean(KEY_MASTER_CAN_SHARE, false))"))
        assertTrue(manager.contains("if (isMasterKey(context)) return@withContext mayShare(context)"))
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(screen.contains("if (LicenseManager.mayShare(context)) {"))
        val send = screen.substringAfter("val send = { mine: Boolean ->")
        assertTrue(send.indexOf("if (!mine && !LicenseManager.share(context)) {") in 0 until send.indexOf("TvLinkRelay.send("))
    }

    @Test
    fun `whoever has more devices is told before any of them stops`() {
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(screen.contains("info.ownDevices > 1 -> phase = confirm(ownDevices = info.ownDevices)"))
        assertTrue(screen.contains("ActionLog.tap(ActionId.TVLINK_SHARE_CONFIRM); send(false)"))
        assertTrue(main("license/LicenseGate.kt").contains("if (LicenseManager.blockedByShare(context)) DeviceSharedScreen("))
    }
}

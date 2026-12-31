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
    fun `a brand channel is the same person as the account behind it`() {
        val personal = LicensePerson.tags("KEY-1", null, "123||", null)
        val brand = LicensePerson.tags("KEY-1", null, "777||123", null)
        assertEquals(1, personal.size)
        assertEquals(2, brand.size)
        assertTrue(brand.containsAll(personal))
    }

    @Test
    fun `whoever is turned away by a shared license can enter another key or another account`() {
        val gate = main("license/LicenseGate.kt").substringAfter("DeviceSharedScreen(")
        assertTrue(gate.contains("onSubscribe = { openCheckout = true; showEntry = true }"))
        assertTrue(gate.contains("onHaveSubscription = { openCheckout = false; showEntry = true }"))
        val screen = main("license/LicenseScreens.kt").substringAfter("fun DeviceSharedScreen(").substringBefore("fun DeviceBlockedScreen(")
        assertTrue(screen.contains("YouTubeLoginActivity::class.java"))
        assertFalse(screen.contains("openGumroad("))
    }

    @Test
    fun `no device stops for a code that is gone, nor is the license sent to a code replaced meanwhile`() {
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        val send = screen.substringAfter("val send = { mine: Boolean ->")
        assertTrue(send.indexOf("TvLinkRelay.helloOf(context, p.code)") in 0 until send.indexOf("LicenseManager.share(context)"))
        val ask = screen.substringAfter("val askToShare = {")
        assertTrue(ask.indexOf("if (replaced()) return@launch") in 0 until ask.indexOf("send(false)"))
        assertTrue(screen.contains("val replaced = { latestCode != initialCode || phase !is SendPhase.Checking || TvLinkCode.normalize(input) != p.code }"))
    }

    @Test
    fun `the server's answers about sharing`() {
        for (reason in listOf("shared", "people_limit")) {
            assertEquals(LicenseStatus.DEVICE_SHARED, LicenseStatusParser.parse("""{"status":"device_mismatch","reason":"$reason"}"""))
        }
        assertEquals(LicenseStatus.DEVICE_MISMATCH, LicenseStatusParser.parse("""{"status":"device_mismatch","reason":"device_limit"}"""))
        assertEquals(3, LicenseStatusParser.ownDevices("""{"status":"active","email_ok":true,"devices":3}"""))
        assertTrue(LicenseStatusParser.sharedNow("""{"status":"active","email_ok":true,"devices":1,"shared":true}"""))
        // A server from before this rule, and garbage.
        for (body in listOf("""{"status":"active","email_ok":true}""", """{"status":"active","master":true}""", "<html>")) {
            assertEquals(1, LicenseStatusParser.ownDevices(body))
            assertFalse(LicenseStatusParser.sharedNow(body))
        }
    }

    @Test
    fun `a master key is never passed on by QR, and nothing is sent before the place is kept`() {
        val manager = main("license/LicenseManager.kt")
        assertTrue(manager.replace(Regex("\\s+"), " ").contains("fun mayShare(context: Context): Boolean = storedKey(context) != null && !isMasterKey(context) && !iad1tya.echo.music.utils.GuestProfile.active"))
        assertTrue(manager.contains("if (!mayShare(context)) return@withContext false"))
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(screen.contains("if (LicenseManager.mayShare(context)) {"))
        val send = screen.substringAfter("val send = { mine: Boolean ->")
        assertTrue(send.indexOf("if (!mine && !LicenseManager.share(context)) {") in 0 until send.indexOf("TvLinkRelay.send("))
    }

    @Test
    fun `reading the QR is enough, and what the license lacks is asked on the phone, once (row 2306)`() {
        val manager = main("license/LicenseManager.kt")
        val needs = manager.substringAfter("suspend fun needsPurchaseEmail(").substringBefore("\n    }\n")
        assertTrue(needs.contains("if (!mayShare(context)) return@withContext false"))
        assertTrue(needs.contains("!info.masterKey && !info.emailVerified"))
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(screen.contains("ActionLog.tap(ActionId.TVLINK_SEND); sendMine()"))
        assertTrue(screen.contains("if (needed) phase = confirm(emailFor = true) else send(true)"))
        assertTrue("sent without the email means without the old one either", screen.contains("licenseEmail = if (withoutEmail) \"\" else LicenseManager.purchaseIdentity(context)"))
        assertTrue(screen.substringAfter("ActionLog.tap(ActionId.TVLINK_EMAIL_SKIP)").substringBefore("send(true)").contains("withoutEmail = mine"))
        assertTrue("the key alone never takes the email away", manager.contains("if (email != null || !sameKey) saveEmail("))
        // The receiver: refused as a device of nobody, it asks again with the account of the same QR.
        assertTrue(screen.contains("if (waitsForAccount) tellLicense(if (ok) activate() else license!!)"))
    }

    @Test
    fun `whoever has more devices is told before any of them stops`() {
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(screen.contains("info.ownDevices > 1 -> phase = confirm(ownDevices = info.ownDevices)"))
        assertTrue(screen.contains("ActionLog.tap(ActionId.TVLINK_SHARE_CONFIRM); send(false)"))
        assertTrue(main("license/LicenseGate.kt").contains("if (LicenseManager.blockedWhy(context) != null) DeviceSharedScreen("))
        assertTrue(main("license/LicenseManager.kt").contains("?: LicenseStatus.DEVICE_SHARED.takeIf { blockedByShare(context) }"))
    }

    /** Owner 2026-12-26: «solo tres dispositivos, siempre del mismo dueño, que no se pueda compartir a menos que se ingrese manualmente». */
    @Test
    fun `row 2310 - a license read from a QR stays with the account it came with, a typed one does not`() {
        assertTrue(LicensePerson.another(listOf("a", "b"), listOf("c")))
        assertFalse("one name in common", LicensePerson.another(listOf("a", "b"), listOf("c", "b")))
        assertFalse("nobody signed in yet", LicensePerson.another(listOf("a"), emptyList()))
        assertFalse("a guest", LicensePerson.another(listOf("a"), null))
        assertFalse("nobody known yet", LicensePerson.another(emptyList(), listOf("c")))
        val manager = main("license/LicenseManager.kt")
        assertTrue(manager.contains("if (!isMasterKey(context) || !p.getBoolean(KEY_BY_QR, false) || person.isNullOrEmpty()) return false"))
        assertTrue("the first account that signs in, when the phone did not say", manager.contains("putStringSet(KEY_OWNER, owner + person)"))
        val stored = manager.substringAfter("suspend fun verifyStoredDetailed(")
        assertTrue("before the server gives it a place", stored.indexOf("heldByAnother(") in 0 until stored.indexOf("backend.verifyDetailed("))
        assertTrue("typing the key forgets the QR", manager.contains("sent = qrOwner != null,") && manager.contains("putBoolean(KEY_BY_QR, byQr)"))
        assertTrue(main("ui/screens/settings/TvLinkScreens.kt").contains("licenseOwner = if (mine) LicenseManager.ownerTags(context) else emptyList(),"))
    }

    @Test
    fun `row 2310 - full says full, never asks for an email, and only devices activated since are counted`() {
        assertEquals(LicenseStatus.DEVICE_FULL, LicenseStatusParser.parse("""{"status":"device_mismatch","reason":"full"}"""))
        val manager = main("license/LicenseManager.kt")
        assertTrue(manager.contains("counted = !before)"))
        assertTrue("only when the server says it counts", manager.contains("putBoolean(KEY_COUNTED, result.counted)"))
        assertTrue(LicenseStatusParser.counted("""{"status":"active","master":true,"counted":true}"""))
        assertFalse(LicenseStatusParser.counted("""{"status":"active","master":true}"""))
        val full = main("license/LicenseScreens.kt").substringAfter("LicenseStatus.DEVICE_FULL -> {").substringBefore("LicenseStatus.OTHER_ACCOUNT")
        assertFalse(full.contains("correo"))
    }

    @Test
    fun `row 2380 - a master key takes four devices of one person and a paid license stays at three`() {
        assertEquals(4, LicensePerson.MASTER_DEVICES)
        assertEquals(3, LicensePerson.DEVICES)
        assertTrue(main("license/LicenseManager.kt").contains("if (isMasterKey(context)) LicensePerson.MASTER_DEVICES else LicensePerson.DEVICES"))
        assertTrue(main("license/LicenseScreens.kt").contains("ya está en \${LicensePerson.MASTER_DEVICES} equipos"))
        assertTrue(main("ui/screens/settings/TvLinkScreens.kt").contains("R.string.tvlink_send_mine_desc, LicenseManager.ownDeviceLimit(context)"))
    }

    @Test
    fun `a QR ties a master key only where it is new or already came by QR`() {
        assertTrue(LicensePerson.tiedByQr(sent = true, knownMaster = false, wasByQr = false))
        assertTrue(LicensePerson.tiedByQr(sent = true, knownMaster = true, wasByQr = true))
        assertFalse("typed here, or older than the rule", LicensePerson.tiedByQr(sent = true, knownMaster = true, wasByQr = false))
        assertFalse("typed by hand lifts it", LicensePerson.tiedByQr(sent = false, knownMaster = true, wasByQr = true))
    }
}

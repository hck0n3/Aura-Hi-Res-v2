package iad1tya.echo.music.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 2372 (owner 2026-12-31): the TV asked to sign in again a day later. A sign-in lasts until the person signs out. */
class SessionKeptGuardTest {
    private fun main(path: String) =
        listOf(File("src/main/kotlin/com/music/echo/$path"), File("app/src/main/kotlin/com/music/echo/$path")).first { it.isFile }.readText()

    @Test
    fun `a TV with a license stored never goes back to the first QR`() {
        val gate = main("ui/screens/settings/TvLinkScreens.kt").substringAfter("fun TvFirstRunSetupGate(").substringBefore("val form =")
        assertTrue(gate.contains("|| LicenseManager.hasStoredKey(context))"))
        val evaluate = main("license/LicenseManager.kt").substringAfter("suspend fun evaluate(")
        assertTrue("a Keystore still starting is waited for", evaluate.substringBefore("val from =").contains("awaitStoredKey(context)"))
        assertTrue(evaluate.contains("LicenseLogic.keepRefusal(isMasterKey(context), lastResolvedState(context), outcome,"))
    }

    @Test
    fun `a Keystore that fails once neither replaces the key nor signs out`() {
        val secrets = main("utils/EncryptedSecrets.kt")
        assertTrue(secrets.contains("keyStore.getKey(KEY_ALIAS, null)"))
        assertFalse(secrets.contains("keyStore.getEntry("))
        assertFalse("one failure must not last the whole process", secrets.contains("keystoreReady: Boolean by lazy"))
        assertTrue(main("App.kt").contains("applicationContext.reopenEncryptedSecrets()"))
        assertTrue(main("utils/DataStore.kt").contains("?.let { opened -> !isLoggedCookie(opened) } == true"))
    }

    @Test
    fun `what Google renews is stored in the session it belongs to`() {
        assertTrue(main("App.kt").contains("if (isSameSession(it[InnerTubeCookieKey], renewed)) it[InnerTubeCookieKey] = renewed"))
    }
}

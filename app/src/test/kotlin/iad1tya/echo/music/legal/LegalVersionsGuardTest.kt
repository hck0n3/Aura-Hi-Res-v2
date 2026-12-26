package iad1tya.echo.music.legal

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04: everyone accepts the Terms again on version 5 (the information translation and the privacy policy v8). 2026-12-26, version 6: the license is counted by person.
 * The constant that re-shows the acceptance screen and the version the document states must be the same number, and a
 * re-acceptance must keep the build of the first one (WelcomeFlow's marker of an install that predates the welcome).
 */
class LegalVersionsGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun text(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun constant(source: String, name: String): Int =
        Regex("""const val $name = (\d+)""").find(source)?.groupValues?.get(1)?.toInt() ?: error("$name not found")

    @Test
    fun `the terms are version 6, in the constant and in the document`() {
        val version = constant(text("app/src/main/kotlin/com/music/echo/legal/TermsInfo.kt"), "TERMS_VERSION")
        assertEquals(6, version)
        val header = text("app/src/main/assets/legal/TERMINOS_Y_CONDICIONES.md").lines().first { it.startsWith("**Versión de los Términos:") }
        assertEquals("**Versión de los Términos: 6** · **Fecha de entrada en vigor: 26 de diciembre de 2026**", header)
    }

    @Test
    fun `the policy version constant is the one both policy documents and their in-app copies state`() {
        val version = constant(text("app/src/main/kotlin/com/music/echo/legal/PrivacyPolicyInfo.kt"), "POLICY_VERSION")
        assertEquals(10, version)
        for (path in listOf("PRIVACIDAD.md", "app/src/main/assets/legal/PRIVACIDAD.md")) {
            assertTrue(path, text(path).contains("**Versión:** $version · **Fecha de entrada en vigor:** 26 de diciembre de 2026"))
        }
        for (path in listOf("PRIVACY_POLICY.md", "app/src/main/assets/legal/PRIVACY_POLICY.md")) {
            assertTrue(path, text(path).contains("**Version:** $version · **Effective date:** December 26, 2026"))
        }
    }

    @Test
    fun `the policy notice is owed to earlier readers only, never to a fresh install`() {
        val current = PrivacyPolicyInfo.POLICY_VERSION
        assertEquals("a first acceptance reads the current policy", current, LegalNotices.policySeenOnAcceptance(0, 0))
        assertEquals("a re-acceptance keeps what was read", 0, LegalNotices.policySeenOnAcceptance(4, 0))
        assertEquals(7, LegalNotices.policySeenOnAcceptance(4, 7))
        assertTrue(LegalNotices.policyNoticeOwed(0))
        assertTrue(LegalNotices.policyNoticeOwed(current - 1))
        assertEquals(false, LegalNotices.policyNoticeOwed(current))
        val screens = text("app/src/main/kotlin/com/music/echo/legal/TermsScreens.kt")
        val accept = screens.indexOf("p[PrivacyPolicySeenVersionKey] = LegalNotices.policySeenOnAcceptance(")
        assertTrue("the seen version is decided before the new acceptance is written", accept in 0 until screens.indexOf("p[TermsAcceptedVersionKey] = TermsInfo.TERMS_VERSION"))
        val main = text("app/src/main/kotlin/com/music/echo/MainActivity.kt")
        assertTrue(main.contains("if (policyNoticeOwed && !welcomeWillShow && !showWelcomeDialog) {"))
        assertTrue(main.contains("onRead = { navController.navigate(\"settings/privacy_policy\") },"))
    }

    @Test
    fun `a re-acceptance keeps the build of the first acceptance`() {
        assertEquals(1100, LegalNotices.firstAcceptanceBuild(stored = 1100, current = 1250))
        assertEquals(1250, LegalNotices.firstAcceptanceBuild(stored = 0, current = 1250))
        val screens = text("app/src/main/kotlin/com/music/echo/legal/TermsScreens.kt")
        assertTrue(screens.contains("p[TermsAcceptedAppVersionKey] = LegalNotices.firstAcceptanceBuild("))
    }
}

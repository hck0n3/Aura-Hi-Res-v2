package iad1tya.echo.music.legal

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04: everyone accepts the Terms again on version 5 (the information translation and the privacy policy v8).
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
    fun `the terms are version 5, in the constant and in the document`() {
        val version = constant(text("app/src/main/kotlin/com/music/echo/legal/TermsInfo.kt"), "TERMS_VERSION")
        assertEquals(5, version)
        val header = text("app/src/main/assets/legal/TERMINOS_Y_CONDICIONES.md").lines().first { it.startsWith("**Versión de los Términos:") }
        assertEquals("**Versión de los Términos: 5** · **Fecha de entrada en vigor: 4 de diciembre de 2026**", header)
    }

    @Test
    fun `a re-acceptance keeps the build of the first acceptance`() {
        assertEquals(1100, LegalNotices.firstAcceptanceBuild(stored = 1100, current = 1250))
        assertEquals(1250, LegalNotices.firstAcceptanceBuild(stored = 0, current = 1250))
        val screens = text("app/src/main/kotlin/com/music/echo/legal/TermsScreens.kt")
        assertTrue(screens.contains("p[TermsAcceptedAppVersionKey] = LegalNotices.firstAcceptanceBuild("))
    }
}

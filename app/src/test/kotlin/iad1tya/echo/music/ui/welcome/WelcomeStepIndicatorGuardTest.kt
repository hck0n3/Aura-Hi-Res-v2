package iad1tya.echo.music.ui.screens.welcome

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1143 (owner 2026-12-13, first-launch suggestions): the new look's step indicator («Paso N de M», one dash per step
 * this build shows) and the welcome tour's texts as the app is today. There is no Compose runtime in the unit job, so the wiring
 * is pinned as source text.
 */
class WelcomeStepIndicatorGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the indicator counts the licence only where the build shows it, and draws nothing that moves`() {
        val indicator = main("ui/screens/welcome/WelcomeStepIndicator.kt")
        assertTrue(indicator.contains("WelcomeFlow.stepsShown(licenceShown = BuildConfig.REQUIRE_SUBSCRIPTION)"))
        assertTrue(indicator.contains("stringResource(R.string.welcome_step_of, number, steps.size)"))
        assertFalse(Regex("""animate\w*\(|rememberInfiniteTransition|withFrameNanos|LaunchedEffect""").containsMatchIn(indicator))
        // The licence is drawn by license/ (out of bounds): counted, never drawn on.
        File(root, "app/src/main/kotlin/com/music/echo/license").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            assertFalse(it.name, it.readText().contains("WelcomeStepIndicator"))
        }
        val res = File(root, "app/src/main/res")
        assertTrue(File(res, "values/welcome_strings.xml").readText().contains("<string name=\"welcome_step_of\">Step %1\$d of %2\$d</string>"))
        assertTrue(File(res, "values-es/welcome_strings.xml").readText().contains("<string name=\"welcome_step_of\">Paso %1\$d de %2\$d</string>"))
    }

    @Test
    fun `each step of the new look shows its own number, and only the new look`() {
        // Terms: only a fresh install's own acceptance is step 1; a new terms version shown to everybody carries none.
        val terms = main("legal/TermsScreens.kt").substringAfter("private fun TermsPortada(").substringBefore("\n}\n")
        assertTrue(terms.contains("if (rememberWelcomeOwed()) WelcomeStepIndicator(WelcomeFlow.Step.TERMS)"))
        val owed = main("ui/screens/welcome/WelcomeStepIndicator.kt").substringAfter("internal fun rememberWelcomeOwed(): Boolean {")
        assertTrue(owed.contains("return WelcomeFlow.showWelcome("))
        // Permissions, Conecta and Listo: inside their rememberWelcomePortada() branch, before its `return`.
        mapOf(
            "ui/screens/welcome/WelcomePermissionsScreen.kt" to "WelcomeStepIndicator(WelcomeFlow.Step.PERMISSIONS)",
            "ui/screens/welcome/WelcomeConnectScreen.kt" to "WelcomeStepIndicator(WelcomeFlow.Step.CONNECT)",
        ).forEach { (path, call) ->
            val src = main(path)
            assertEquals(path, 1, Regex(Regex.escape(call)).findAll(src).count())
            val branch = src.substringAfter("if (rememberWelcomePortada()) {").substringBefore("\n        return\n    }")
            assertTrue(path, branch.contains(call))
        }
        val done = main("ui/screens/welcome/WelcomeConnectScreen.kt").substringAfter("fun WelcomeDoneScreen(")
        val doneBranch = done.substringAfter("if (rememberWelcomePortada()) {").substringBefore("\n        return\n    }")
        assertTrue(doneBranch.contains("WelcomeStepIndicator(WelcomeFlow.Step.DONE)"))
        assertEquals(1, Regex("""WelcomeStepIndicator\(WelcomeFlow\.Step\.DONE\)""").findAll(done).count())
    }

    @Test
    fun `the tour names today's bar, and with the new design the account on the left and the new player`() {
        val tour = main("ui/screens/WelcomeDialog.kt")
        // The tabs and their order are the bar's own (Screens.NewUiMainScreens, MainActivity's navigationItems).
        assertTrue(main("ui/screens/Screens.kt").contains("val NewUiMainScreens = listOf(Home, Novedades, Radio, Library, Search)"))
        assertFalse(tour.contains("Inicio · Buscar · Biblioteca"))
        assertEquals("both looks", 2, Regex("""Barra inferior: Inicio · Novedades · Radio · Biblioteca · Buscar\.""").findAll(tour).count())
        // Row 1135: with the new design the account pill sits top LEFT, the other buttons behind its arrow.
        val where = tour.substringAfter("title = \"Dónde está todo\",").substringBefore("WelcomeTourPage(")
        assertTrue(where.contains("newDesignBody = \"Barra inferior: Inicio · Novedades · Radio · Biblioteca · Buscar. En Inicio, arriba a la izquierda, el \" +"))
        assertTrue(where.contains("Reconocer, Escuchar juntos, Historial y Sin conexión"))
        // The new player: Cast left the corner for the ⋯ menu (owner 2026-12-09), the speaker is in the header.
        val player = tour.substringAfter("title = \"Reproductor\",").substringBefore("WelcomeTourPage(")
        val newPlayer = player.substringAfter("newDesignBody = ")
        assertFalse(newPlayer.contains("arriba a la derecha"))
        assertTrue(newPlayer.contains("Compartir y ⋯, con Letras, Cast (versión con Google)"))
        // The body shown follows the same gate as the new look.
        assertTrue(tour.contains("val current = pages[page].let { if (portada && it.newDesignBody != null) it.copy(body = it.newDesignBody) else it }"))
        // Inicio is not empty before the first play when the user follows artists (HomeViewModel's cold home).
        assertFalse(tour.contains("vacío hasta la primera escucha"))
    }
}

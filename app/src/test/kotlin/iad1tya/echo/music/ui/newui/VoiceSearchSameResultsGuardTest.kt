package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1085 (owner 2026-12-12): «cuando busco por voz los resultados que me entrega no son los mismos que cuando
 * busco por texto ni el mismo diseño». A spoken query fills the field and is answered by the live panel, as typed text.
 */
class VoiceSearchSameResultsGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root")
    }

    private val voice by lazy {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/ui/newui/AuraSearchScreen.kt")
        assertTrue("AuraSearchScreen.kt se movió — actualiza este test", f.isFile)
        f.readText().substringAfter("val voice = rememberAuraVoiceSearch(").substringBefore("BackHandler(")
    }

    @Test
    fun `a spoken query stays in the live panel like a typed one`() {
        val result = voice.substringAfter("onResult = { spoken ->").substringBefore("},")
        assertTrue(result.contains("query = TextFieldValue(spoken, TextRange(spoken.length))"))
        assertTrue(result.contains("searchActive = true"))
        assertFalse("la voz no abre la pantalla de resultados", result.contains("onSearch("))
    }
}

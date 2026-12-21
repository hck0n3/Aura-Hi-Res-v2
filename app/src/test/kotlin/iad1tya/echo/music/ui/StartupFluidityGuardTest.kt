package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.upgradeAuraYoutubeCover
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1795 and 1796 — owner 2026-12-21 («…quiero la mejor experiencia en todos los dispositivos»): the background work is
 * scheduled off the main thread on every tier, and the per-item regular expressions are compiled once.
 */
class StartupFluidityGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    /** The body of [name] up to the next top-level declaration (good enough for these small functions). */
    private fun body(source: String, name: String): String =
        source.substringAfter(name).substringBefore("\n}\n").substringBefore("\nfun ").substringBefore("\ninternal fun ")
            .substringBefore("\nprivate fun ")

    @Test
    fun `row 1795 - the non-critical work never runs inline on the main thread`() {
        val app = main("App.kt")
        val start = app.substringAfter("override fun onCreate() {").substringBefore("// ── DEFAULT PROCESS ONLY, FROM HERE DOWN")
        assertTrue(start.contains("applicationScope.launch(Dispatchers.Default) {\n            if (lowTier) kotlinx.coroutines.delay(3000)\n            scheduleNonCriticalWork()\n        }"))
        assertEquals("one call, inside the launch", 1, Regex("""scheduleNonCriticalWork\(\)""").findAll(start).count())
    }

    @Test
    fun `row 1796 - no regular expression is compiled per item`() {
        val files = mapOf(
            "ui/utils/YouTubeUtils.kt" to listOf("fun String.resizePlayerCover(", "fun String.resize("),
            "ui/newui/AuraContent.kt" to listOf("fun upgradeAuraYoutubeCover("),
            "ui/newui/AuraContentType.kt" to listOf("fun auraLooksLikeSingle("),
            "ui/newui/AuraSearchSuggestions.kt" to listOf("fun auraLooksLikeEp("),
            "ui/newui/AuraArtistScreen.kt" to listOf("fun titleHasEpToken("),
        )
        for ((file, functions) in files) {
            val source = main(file)
            for (fn in functions) {
                val b = body(source, fn)
                assertFalse("$file $fn", b.contains("Regex(") || b.contains(".toRegex()"))
            }
        }
        val library = main("ui/newui/AuraLibraryTabs.kt")
        assertFalse(library.contains("""replace(Regex("\\p{Mn}+"), "")"""))
    }

    @Test
    fun `row 1796 - the hoisted patterns give the same URLs`() {
        assertEquals(
            "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            "https://i.ytimg.com/vi/abc/maxresdefault.jpg".resize(544, 544),
        )
        assertEquals(
            "https://i.ytimg.com/vi/abc/hqdefault.webp",
            upgradeAuraYoutubeCover("https://i.ytimg.com/vi/abc/sddefault.webp"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/abc=w1000-h1000-p-l95-rj",
            "https://lh3.googleusercontent.com/abc=s120".resizePlayerCover(1000),
        )
        assertEquals("https://example.com/x.jpg", upgradeAuraYoutubeCover("https://example.com/x.jpg"))
    }
}

package iad1tya.echo.music.utils.cipher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 992 (Huawei, 2026-12-06): the shared log said only `preprocess: TypeError` and `usable for neither`, and
 * nothing named the WebView. These pin the three diagnostics without letting a challenge value into the log.
 */
class CipherDiagnosticsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String) = File(root, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    @Test
    fun `the header names the system WebView and never fails because of it`() {
        val src = read("app/src/main/kotlin/com/music/echo/utils/DiagnosticHeader.kt")
        assertTrue(src.contains("appendLine(\"WebView  : \${runCatching { webViewLine() }.getOrDefault(\"unknown\")}\")"))
        assertTrue(src.contains("android.webkit.WebView.getCurrentWebViewPackage() ?: return \"unknown\""))
        assertTrue("the line after it keeps its format", src.contains("\"Locale   : app=\${field { resolveAppLanguageTag(context) }} \" +"))
    }

    @Test
    fun `only the preprocess error carries the message, capped at 80 chars`() {
        val page = read("app/src/main/assets/solver/yt.solver.page.html")
        assertTrue(page.contains("String(e.message).slice(0, 80)"))
        assertTrue(page.contains("EjsBridge.onSolverError('preprocess: ' + _errDetail(e));"))
        // A solve error can carry the challenge or its answer: it stays name-only.
        val solve = page.substringAfter("function solve(id, kind, value)")
        assertTrue(solve.contains("EjsBridge.onSolveError(id, kind, _errText(e));"))
        assertFalse(solve.contains("_errDetail"))
    }

    @Test
    fun `the usable-for-neither line names the player hash`() {
        val src = read("app/src/main/kotlin/com/music/echo/utils/cipher/CipherDeobfuscator.kt")
        assertTrue(src.contains("\"CipherWebView usable for neither sig nor n-transform (player hash %s)\", hash)"))
    }
}

package iad1tya.echo.music.utils.potoken

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1542 — coordinator 2026-12-16, for the WEB_REMIX last resort (row 1543): BotGuard fingerprints the real engine, and
 * Metrolist (BotGuardPoTokenMinter.kt:64-66) notes that tokens minted under an agent claiming another engine are refused by
 * googlevideo after about 1 MB. The PO token WebView used to claim a truncated Windows Chrome 131; it keeps its own agent now,
 * for the view and for its BotGuard requests. [NO VERIFICADO] on device.
 */
class PoTokenWebViewAgentGuardTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    @Test
    fun `the PO token WebView keeps its own agent for the view and its requests`() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/potoken/PoTokenWebView.kt").readText()
        assertFalse("no agent forced on the view", src.contains("userAgentString ="))
        assertFalse("no fake desktop Chrome", src.contains("Chrome/131"))
        assertTrue(src.contains("private val userAgent: String = webView.settings.userAgentString"))
        assertTrue(src.contains("\"User-Agent\" to userAgent,"))
    }
}

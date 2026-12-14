package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1089 (owner 2026-12-12, «Aura no responde» out of nowhere): a swallowed foreground-service exception on an
 * unrecognised stack must never leave the main thread dead (an ANR on the next touch); there it takes the normal crash path.
 */
class CrashHandlerMainThreadGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root")
    }

    @Test
    fun `an unrecognised FGS exception on the main thread is not swallowed into a dead looper`() {
        val src = File(repoRoot, "app/src/main/kotlin/com/music/echo/utils/CrashHandler.kt").readText()
        val fgs = src.substringAfter("throwable is android.app.ForegroundServiceStartNotAllowedException) {")
            .substringBefore("if (isRestoring && throwable.isConnectionClosed())")
        assertTrue(fgs.contains("if (isSurvivable(throwable)) {\n                surviveOnMainThread(thread)\n                return\n            }"))
        assertTrue(fgs.contains("if (thread !== android.os.Looper.getMainLooper().thread) return"))
        assertFalse("no bare return after the survivable check", fgs.contains("surviveOnMainThread(thread)\n            return\n"))
    }
}

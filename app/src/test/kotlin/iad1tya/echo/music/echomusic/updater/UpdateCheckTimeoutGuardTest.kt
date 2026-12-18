package iad1tya.echo.music.echomusic.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1667 (owner 2026-12-18: «el actualizador solo se queda buscando y no da respuesta de nada»). Every request of the
 * update check has a connect and a read timeout, so a stalled connection ends in «No se pudo buscar actualizaciones» instead of
 * an endless «Buscando».
 */
class UpdateCheckTimeoutGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    @Test
    fun `every request of the update check has a timeout`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/echomusic/updater/echomusicupdater.kt")
            .also { assertTrue("echomusicupdater.kt moved: update this test", it.isFile) }.readText()
        assertFalse("no request without a timeout", src.contains(".openStream()"))
        assertTrue(src.contains("private const val UPDATE_CHECK_TIMEOUT_MS = 10_000"))
        assertTrue(src.contains("connection.connectTimeout = UPDATE_CHECK_TIMEOUT_MS"))
        assertTrue(src.contains("connection.readTimeout = UPDATE_CHECK_TIMEOUT_MS"))
        // releases/latest, the changelog, the skipped releases, the probe by tag and the beta list.
        assertEquals(5, Regex("""readUpdateUrl\("https://""").findAll(src).count())
        // A failed check still ends on the error message.
        assertTrue(src.contains("status = EchoUpdateStatus.Error(context.getString(R.string.cant_check_updates))"))
    }
}

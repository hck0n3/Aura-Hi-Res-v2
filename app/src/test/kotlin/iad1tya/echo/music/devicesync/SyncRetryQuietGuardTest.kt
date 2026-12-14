package iad1tya.echo.music.devicesync

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1276 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura…»): offline or with the
 * Worker down, the sync socket counted its backoff down once a second (a state change, the engine's collector and the settings
 * screen woken each time) and kept retrying with no network at all.
 */
class SyncRetryQuietGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun client(): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/devicesync/DeviceSyncClient.kt")
        assertTrue("DeviceSyncClient.kt se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    private fun backoff() = client().substringAfter("val wait = (2 shl attempt.coerceAtMost(5)).coerceAtMost(60)").substringBefore("fun reconnectNow()")

    @Test
    fun `the backoff is one wait with one state, not a per-second countdown`() {
        val b = backoff()
        assertEquals("one Retrying per wait", 1, Regex("""Connection\.Retrying\(""").findAll(b).count())
        assertTrue(b.contains("state.value = DeviceSyncHub.Connection.Retrying(wait)"))
        assertTrue(b.contains("withTimeoutOrNull(wait * 1_000L) { wake.receive() }"))
        assertFalse("no countdown loop", b.contains("downTo"))
        assertFalse(b.contains("withTimeoutOrNull(1_000)"))
    }

    @Test
    fun `no attempt starts without a network and the wait for one is event driven`() {
        val b = backoff()
        val net = b.indexOf("iad1tya.echo.music.utils.NetworkState.online.first { it }")
        assertTrue("waits for a network after the backoff, before the next attempt", net > b.indexOf("withTimeoutOrNull(wait * 1_000L)"))
        assertFalse(b.contains("delay("))
    }

    @Test
    fun `the owner's ping and the backoff curve stay as they were`() {
        val c = client()
        assertTrue(c.contains(".pingInterval(25, TimeUnit.SECONDS)"))
        assertTrue(c.contains("val wait = (2 shl attempt.coerceAtMost(5)).coerceAtMost(60)"))
    }
}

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
    fun `no attempt starts without a network and the state is chosen before the one wait`() {
        val b = backoff()
        val gate = b.indexOf("if (net.online.value || net.validated.value) {")
        assertTrue("the network is read once, before any wait", gate in 0 until b.indexOf("withTimeoutOrNull("))
        // Second review: one wait per attempt (the network wait used to come AFTER a full backoff: twice the pause, and
        // «Reintentando…» shown offline half the time).
        assertEquals("one backoff-length wait per branch", 2, Regex("""withTimeoutOrNull\(wait \* 1_000L\)""").findAll(b).count())
        val offline = b.substringAfter("} else {").substringBefore("\n            }\n        }\n")
        assertTrue(offline.contains("state.value = DeviceSyncHub.Connection.WaitingForNetwork"))
        assertFalse("offline never says Retrying", offline.contains("Connection.Retrying("))
        assertFalse(b.contains("delay("))
    }

    @Test
    fun `the wait for a network can always end without a network event`() {
        val b = backoff()
        val offline = b.substringAfter("state.value = DeviceSyncHub.Connection.WaitingForNetwork")
        assertTrue(offline.contains("withTimeoutOrNull(wait * 1_000L) {"))
        assertTrue("a validated link (BT/USB tether) counts", offline.contains(
            "combine(net.online, net.validated) { online, validated -> online || validated }.filter { it }.map { },",
        ))
        assertTrue("the user coming back ends it", offline.contains("wake.receiveAsFlow(),"))
        assertFalse("no unbounded wait for the network", b.contains("NetworkState.online.first { it }"))
    }

    @Test
    fun `the status names no frozen seconds`() {
        val ui = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/settings/integrations/DeviceSyncSettings.kt").readText()
        assertTrue(ui.contains("is DeviceSyncHub.Connection.Retrying -> stringResource(R.string.device_sync_status_retrying)\n"))
        assertTrue(ui.contains("DeviceSyncHub.Connection.WaitingForNetwork -> stringResource(R.string.device_sync_status_waiting_network)"))
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            val xml = File(root, "app/src/main/res/$dir/echo_strings.xml").readText()
            val retrying = xml.substringAfter("<string name=\"device_sync_status_retrying\">").substringBefore("</string>")
            assertFalse("$dir: no seconds placeholder", retrying.contains("%"))
            assertTrue("$dir: waiting-for-network text", xml.contains("<string name=\"device_sync_status_waiting_network\">"))
        }
    }

    @Test
    fun `the owner's ping and the backoff curve stay as they were`() {
        val c = client()
        assertTrue(c.contains(".pingInterval(25, TimeUnit.SECONDS)"))
        assertTrue(c.contains("val wait = (2 shl attempt.coerceAtMost(5)).coerceAtMost(60)"))
    }
}

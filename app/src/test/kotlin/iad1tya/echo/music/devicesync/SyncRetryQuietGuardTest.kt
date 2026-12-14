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
        val gate = b.indexOf("if (!woken && !iad1tya.echo.music.utils.NetworkState.online.value) {")
        assertTrue("checks for a network after the backoff, before the next attempt", gate > b.indexOf("withTimeoutOrNull(wait * 1_000L) { wake.receive() }"))
        assertTrue("says so instead of a frozen countdown", b.indexOf("state.value = DeviceSyncHub.Connection.WaitingForNetwork") > gate)
        assertFalse(b.contains("delay("))
    }

    @Test
    fun `the wait for a network can always end without a network event`() {
        val b = backoff()
        // Review fix: `online` reads false on a Bluetooth/USB tether that has internet; a wait only a network event could end
        // left sync off for good there. The user coming back (wake) or another backoff of the same length also ends it.
        assertTrue(b.contains("val woken = withTimeoutOrNull(wait * 1_000L) { wake.receive() } != null"))
        val netWait = b.substringAfter("state.value = DeviceSyncHub.Connection.WaitingForNetwork")
        assertTrue(netWait.contains("withTimeoutOrNull(wait * 1_000L) {"))
        assertTrue(netWait.contains("merge(iad1tya.echo.music.utils.NetworkState.online.filter { it }.map { }, wake.receiveAsFlow()).first()"))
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

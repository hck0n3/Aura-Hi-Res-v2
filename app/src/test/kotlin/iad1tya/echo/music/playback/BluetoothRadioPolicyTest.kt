package iad1tya.echo.music.playback

import android.media.AudioDeviceInfo
import iad1tya.echo.music.playback.audio.BluetoothRadioPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2341 — owner (2026-12-28): «a veces en Aura de Android, si está por Bluetooth, hace cortes en el audio». */
class BluetoothRadioPolicyTest {

    @Test
    fun `no Wi-Fi lock while the music plays over Bluetooth on Android 14 and newer`() {
        listOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
            AudioDeviceInfo.TYPE_HEARING_AID,
        ).forEach {
            assertFalse("type $it", BluetoothRadioPolicy.holdsWifiLock(34, it))
            assertFalse("type $it", BluetoothRadioPolicy.holdsWifiLock(36, it))
        }
    }

    @Test
    fun `before Android 14 the lock still guards the network with the screen off`() {
        assertTrue(BluetoothRadioPolicy.holdsWifiLock(33, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(BluetoothRadioPolicy.holdsWifiLock(29, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
    }

    @Test
    fun `any other output keeps it, wireless Android Auto and an unknown one included`() {
        listOf(
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BUS,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX, AudioDeviceInfo.TYPE_HDMI, null,
        ).forEach { assertTrue("type $it", BluetoothRadioPolicy.holdsWifiLock(36, it)) }
    }

    @Test
    fun `it reaches both locks, on every player and on every change of output`() {
        val service = source("MusicService.kt")
        // ExoPlayer holds its own Wi-Fi lock in WAKE_MODE_NETWORK: dropping only Aura's would change nothing.
        assertEquals("the mode is decided in one place", 1, Regex("WAKE_MODE_NETWORK else").findAll(service).count())
        assertFalse(service.contains(".setWakeMode(C.WAKE_MODE_NETWORK)"))
        assertTrue("a new player starts in the current mode", service.contains(".setWakeMode(playerWakeMode())"))
        val refresh = service.substringAfter("private fun refreshWifiLockForOutput(").substringBefore("\n    }\n")
        assertTrue(refresh.contains("playbackKeepAlive.setWifiLockWanted(wanted)"))
        assertTrue(refresh.contains("player.setWakeMode(playerWakeMode())"))
        assertTrue(refresh.contains("listOfNotNull(secondaryPlayer, fadingPlayer, instantVideoPlayer)"))
        for (hook in listOf(
            "override fun onAudioDevicesAdded(", "override fun onAudioDevicesRemoved(",
            "fun setPreferredAudioDevice(deviceId: Int?)", "override fun onAudioTrackInitialized(",
            "override fun onIsPlayingChanged(isPlaying: Boolean) {\n        heardSoFarMs()",
        )) {
            assertTrue(hook, service.contains(hook))
            val end = if (hook.startsWith("fun ") || hook.contains("heardSoFarMs")) "\n    }\n" else "\n        }\n"
            assertTrue(hook, service.substringAfter(hook).substringBefore(end).contains("refreshWifiLockForOutput("))
        }
    }

    @Test
    fun `the CPU stays awake over Bluetooth`() {
        val keepAlive = source("PlaybackKeepAlive.kt")
        val setter = keepAlive.substringAfter("fun setWifiLockWanted(").substringBefore("\n    }\n")
        assertTrue(setter.contains("releaseWifiLock()"))
        assertFalse("only the Wi-Fi lock is let go", setter.contains("releaseInternal") || setter.contains(".release()"))
        val acquire = keepAlive.substringAfter("private fun acquire(").substringBefore("\n    }\n")
        assertTrue(acquire.indexOf("wl.acquire(") in 0 until acquire.indexOf("if (wifiLockWanted) acquireWifiLock(reason)"))
        assertTrue(source("MusicService.kt").contains("else C.WAKE_MODE_LOCAL"))
    }

    private fun source(name: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val f = File(root, "app/src/main/kotlin/com/music/echo/playback/$name")
        assertTrue("$name moved: update this test", f.isFile)
        return f.readText()
    }
}

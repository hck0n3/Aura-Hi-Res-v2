package iad1tya.echo.music.playback.audio

import android.media.AudioDeviceInfo
import android.os.Build

/**
 * Row 2340: whether playback holds a Wi-Fi lock. A held lock makes Android turn Wi-Fi power save off (CDD 7.4.2), so the
 * Wi-Fi radio never dozes; phones share the 2.4 GHz band, and often the antenna, between Wi-Fi and Bluetooth, and the
 * music going to the headphones loses its air time. From Android 14 every lock only acts with the app in front and the
 * screen on (HIGH_PERF is treated as LOW_LATENCY), so over Bluetooth it protects nothing: the network has a 200 s buffer.
 * Before Android 14 the lock still keeps the network awake with the screen off, and it stays.
 */
internal object BluetoothRadioPolicy {

    /** @param deviceType an `AudioDeviceInfo.TYPE_*`, or null when the output is not known. */
    fun holdsWifiLock(sdkInt: Int, deviceType: Int?): Boolean =
        sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || deviceType !in BLUETOOTH_MEDIA

    private val BLUETOOTH_MEDIA = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )
}

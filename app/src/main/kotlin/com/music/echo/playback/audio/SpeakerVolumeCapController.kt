package iad1tya.echo.music.playback.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import iad1tya.echo.music.eq.audio.OutputCategory
import iad1tya.echo.music.eq.audio.OutputClassifier
import timber.log.Timber

/**
 * Row 1229 — follows the SYSTEM music volume and the output, and hands [onGain] the gain that keeps the phone's own
 * speaker at the level of the 80 % index ([SpeakerVolumeCap]). Always on: no switch, and «Modo Fidelidad» does not
 * pause it (the speaker is not a bit-perfect target).
 *
 * Event-driven only (AGENTS.md rule 7): the volume broadcast (the same one [LowVolumeLoudness] and the volume sheet
 * listen to) and the service's audio-device callback ([onOutputChanged]). Nothing polls, nothing runs per buffer.
 * Main thread only.
 *
 * «Speaker» is the route [OutputClassifier.detect] calls [OutputCategory.PHONE_SPEAKER] — the same test the speaker
 * bass protection and the psychoacoustic bass use (row 919): any connected wired, USB, Bluetooth, LE Audio, hearing-aid,
 * HDMI, line or dock output wins over the speaker, so with anything connected the gain is 1.
 *
 * Below Android 9 there is no per-index dB figure (`getStreamVolumeDb`), so there is no honest way to know the cut: the
 * gain stays 1 and one INFO line says so.
 */
class SpeakerVolumeCapController(
    private val context: Context,
    private val onGain: (Float) -> Unit,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var registered = false
    private var lastGain = Float.NaN
    private var lastLog: String? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            val stream = intent?.getIntExtra(LowVolumeLoudness.EXTRA_VOLUME_STREAM_TYPE, -1) ?: -1
            if (stream == AudioManager.STREAM_MUSIC) recompute()
        }
    }

    /** Registers the volume broadcast (once) and publishes the first gain. */
    fun start() {
        if (!registered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            registered = runCatching {
                ContextCompat.registerReceiver(
                    context,
                    volumeReceiver,
                    IntentFilter(LowVolumeLoudness.VOLUME_CHANGED_ACTION),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }.isSuccess
        }
        recompute()
    }

    /** The output changed (headphones in or out, Bluetooth connected): each output has its own volume index. */
    fun onOutputChanged() {
        recompute()
    }

    fun release() {
        if (registered) runCatching { context.unregisterReceiver(volumeReceiver) }
        registered = false
        SpeakerVolumeCap.publishAttenuating(false)
    }

    private fun recompute() {
        val onSpeaker = OutputClassifier.detect(context) == OutputCategory.PHONE_SPEAKER
        val cutDb = if (onSpeaker) speakerCutDb() else 0.0
        val gain = SpeakerVolumeCap.gainFor(cutDb)
        log(onSpeaker, if (gain < 1f) cutDb else 0.0)
        SpeakerVolumeCap.publishAttenuating(gain < 1f)
        if (gain == lastGain) return
        lastGain = gain
        onGain(gain)
    }

    private fun speakerCutDb(): Double {
        val am = audioManager ?: return 0.0
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return 0.0
        val index = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val min = runCatching { am.getStreamMinVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val cap = SpeakerVolumeCap.capIndex(min, max)
        if (index <= cap) return 0.0
        return SpeakerVolumeCap.attenuationDb(index, cap, speakerDb(am, index), speakerDb(am, cap))
    }

    private fun speakerDb(am: AudioManager, index: Int): Double? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            null
        } else {
            runCatching {
                am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).toDouble()
            }.getOrNull()
        }

    /** One INFO line per change of state (route, cut), never per block. Privacy (rule 4): a boolean and a number. */
    private fun log(onSpeaker: Boolean, cutDb: Double) {
        val line = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            "SPEAKER_CAP unavailable api=${Build.VERSION.SDK_INT} (no volume curve)"
        } else {
            "SPEAKER_CAP speaker=$onSpeaker cutDb=${SpeakerVolumeCap.roundedDb(cutDb)}"
        }
        if (line == lastLog) return
        lastLog = line
        Timber.tag(TAG).i("%s", line)
    }

    private companion object {
        const val TAG = "SpeakerVolumeCap"
    }
}

package iad1tya.echo.music.playback.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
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
 * listen to), the service's audio-device callback and in-app output picker ([onOutputChanged]) and, on Android 13+, the
 * platform's playback-configuration callback (a player starting, stopping or changing device). Nothing polls, nothing
 * runs per buffer. Main thread only.
 *
 * «Speaker» is where media really goes, not what is connected (review of row 1229): [routedDeviceType] is the service's
 * own answer — the output picked in the app's device sheet while it is connected, else the platform's media route
 * (`getAudioDevicesForAttributes(USAGE_MEDIA)`, Android 13+, the same call row 918 makes), so «Este teléfono» picked in
 * the system output switcher with Bluetooth headphones or a car still connected counts as the speaker. Only when that is
 * unknown (Android 12 and older, nothing picked in the app) the connected outputs decide, by the row 919 priority
 * ([OutputClassifier.route]) minus Bluetooth SCO: an HFP-only watch or headset carries calls, never media.
 *
 * The cut is measured at the system's music index only while the system's media route ([systemRouteIsSpeaker]) is the
 * speaker too: that index belongs to the system route's device (review 2, [SpeakerVolumeCap.speakerIndex]). With the
 * speaker picked in the app while Bluetooth or a cable holds the system route, the speaker is taken at its loudest index.
 *
 * Below Android 9 there is no per-index dB figure (`getStreamVolumeDb`), so there is no honest way to know the cut: the
 * gain stays 1 and one INFO line says so.
 */
class SpeakerVolumeCapController(
    private val context: Context,
    private val routedDeviceType: () -> Int?,
    private val onGain: (Float) -> Unit,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private var registered = false
    private var playbackCallbackRegistered = false
    private var lastGain = Float.NaN
    private var casting = false
    private var lastLog: String? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            val stream = intent?.getIntExtra(LowVolumeLoudness.EXTRA_VOLUME_STREAM_TYPE, -1) ?: -1
            if (stream == AudioManager.STREAM_MUSIC) recompute()
        }
    }

    /** The output switcher moves media without adding or removing a device: a player's configuration changes then. */
    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            recompute()
        }
    }

    /** Registers the volume broadcast and the playback callback (once) and publishes the first gain. */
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
        if (!playbackCallbackRegistered && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            playbackCallbackRegistered = runCatching { audioManager?.registerAudioPlaybackCallback(playbackCallback, null) }
                .isSuccess && audioManager != null
        }
        recompute()
    }

    /** The output changed (headphones in or out, Bluetooth connected, a device picked in the app): each output has its own volume index. */
    fun onOutputChanged() {
        recompute()
    }

    /** Cast started or stopped: while casting the music plays on the cast device, not on this phone's speaker. */
    fun onCastingChanged(casting: Boolean) {
        this.casting = casting
        recompute()
    }

    fun release() {
        if (registered) runCatching { context.unregisterReceiver(volumeReceiver) }
        registered = false
        if (playbackCallbackRegistered) runCatching { audioManager?.unregisterAudioPlaybackCallback(playbackCallback) }
        playbackCallbackRegistered = false
        SpeakerVolumeCap.publishOnSpeakerRoute(false)
        SpeakerVolumeCap.publishGain(1f)
    }

    private fun recompute() {
        val systemOnSpeaker = systemRouteIsSpeaker()
        val onSpeaker = runCatching { routedDeviceType() }.getOrNull()?.let { SpeakerVolumeCap.isPhoneSpeaker(it) } ?: systemOnSpeaker
        val cutDb = if (onSpeaker) speakerCutDb(systemOnSpeaker) else 0.0
        val gain = SpeakerVolumeCap.gainFor(cutDb)
        log(onSpeaker, if (gain < 1f) cutDb else 0.0)
        SpeakerVolumeCap.publishOnSpeakerRoute(onSpeaker && !casting && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        SpeakerVolumeCap.publishGain(gain)
        if (gain == lastGain) return
        lastGain = gain
        onGain(gain)
    }

    /** Where the system sends media, and so whose index `getStreamVolume(STREAM_MUSIC)` is. */
    private fun systemRouteIsSpeaker(): Boolean {
        val am = audioManager ?: return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { am.getAudioDevicesForAttributes(MEDIA_ATTRIBUTES).firstOrNull()?.type }.getOrNull()
                ?.let { return SpeakerVolumeCap.isPhoneSpeaker(it) }
        }
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val candidates = outputs.filter { it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            .mapNotNull { d -> OutputClassifier.categoryOf(context, d)?.let { OutputClassifier.Candidate(d.type, it) } }
        return OutputClassifier.route(candidates) == OutputCategory.PHONE_SPEAKER
    }

    private fun speakerCutDb(systemOnSpeaker: Boolean): Double {
        val am = audioManager ?: return 0.0
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return 0.0
        val systemIndex = runCatching { am.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val max = runCatching { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val min = runCatching { am.getStreamMinVolume(AudioManager.STREAM_MUSIC) }.getOrNull() ?: return 0.0
        val index = SpeakerVolumeCap.speakerIndex(systemIndex, max, systemOnSpeaker)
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
        val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}

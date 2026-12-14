package iad1tya.echo.music.playback.audio

import android.media.AudioDeviceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Row 1229 — owner (2026-12-14): on the device's own speaker, with nothing connected, the music never gets louder than
 * the system volume bar at 80 % sounds on that device, while the bar keeps showing whatever the user set (up to 100 %).
 * Always on, no switch. Pure maths here (JVM-tested); [SpeakerVolumeCapController] reads the platform and the audio
 * sink of every player (MusicService.createRenderersFactory) multiplies the gain into the volume it sets on its
 * AudioTrack ([SinkVolume]): applied at the mixer, AFTER the AudioTrack's buffer, so it lands with the system volume step
 * instead of 250-750 ms later (review of row 1229), on every route the sink has, offload included.
 *
 * The level of a volume index is the platform's own figure for the phone speaker
 * (`AudioManager.getStreamVolumeDb(STREAM_MUSIC, index, TYPE_BUILTIN_SPEAKER)`, Android 9+): the cut is exactly the dB
 * the system adds between the 80 % index and the current one, so the sum of the two is the 80 % level. Nothing here is
 * a guessed curve: without both figures (Android 8, an unreadable or non-finite value) the cut is 0.
 */
object SpeakerVolumeCap {

    /** The loudest position of the system bar the speaker may sound at (owner: «Mejor que sea al 80 %»). */
    const val CAP_PERCENT = 80

    /**
     * The 80 % index: the HIGHEST index whose position `(index - min) / (max - min)` is at most [CAP_PERCENT] %
     * (integer floor, no rounding up). 15 steps → 12 (exactly 80 %), 16 → 12 (75 %; 13 would be 81.25 %), 25 → 20,
     * 150 → 120. A range that is empty or inverted returns [maxIndex]: no index is above it, so nothing is cut.
     */
    fun capIndex(minIndex: Int, maxIndex: Int): Int {
        if (maxIndex <= minIndex) return maxIndex
        return minIndex + (maxIndex - minIndex) * CAP_PERCENT / 100
    }

    /**
     * How many dB to take off (>= 0): `indexDb - capDb` while [index] is above [capIndex], else 0. 0 as well when either
     * figure is missing or not finite (a muted 80 % index reads -infinity: no cut rather than silence), or when the
     * platform's curve does not rise between the two indices (a flat or fixed-volume output).
     */
    fun attenuationDb(index: Int, capIndex: Int, indexDb: Double?, capDb: Double?): Double {
        if (index <= capIndex) return 0.0
        if (indexDb == null || capDb == null || !indexDb.isFinite() || !capDb.isFinite()) return 0.0
        return (indexDb - capDb).coerceAtLeast(0.0)
    }

    /**
     * The speaker index to measure the cut at (review 2 of row 1229). `getStreamVolume(STREAM_MUSIC)` is the index of the
     * device the SYSTEM sends media to; when Aura plays on the speaker while the system route is another device (the
     * app's own device sheet with Bluetooth or a cable connected, Samsung's separate app sound) that index is the other
     * device's, and there is no public way to read the speaker's. Then the honest bound is the worst case, the speaker at
     * [maxIndex]: it can never pass the 80 % level, at the cost of sounding quieter than that if its own index is lower.
     */
    fun speakerIndex(systemIndex: Int, maxIndex: Int, systemRouteIsSpeaker: Boolean): Int =
        if (systemRouteIsSpeaker) systemIndex else maxIndex

    /** The phone's own speaker as a routed media device (the safe variant included). */
    fun isPhoneSpeaker(deviceType: Int): Boolean =
        deviceType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || deviceType == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE

    /** Linear gain for a cut of [attenuationDb] dB: 1 at 0 dB, never above 1, never negative or NaN. */
    fun gainFor(attenuationDb: Double): Float {
        if (!attenuationDb.isFinite() || attenuationDb <= 0.0) return 1f
        return 10.0.pow(-attenuationDb / 20.0).toFloat().coerceIn(0f, 1f)
    }

    /** What the audio thread may use: a NaN or out-of-range gain reads as 1 (pass-through), never above 1. */
    fun sanitize(gain: Float): Float = if (gain.isNaN() || gain >= 1f) 1f else gain.coerceAtLeast(0f)

    /** The cut rounded to 0.1 dB, for the log line (no user data: a number). */
    fun roundedDb(attenuationDb: Double): Double = (attenuationDb * 10.0).roundToInt() / 10.0

    /** A gain change reaches full scale (1 → 0) in this time; a 3 dB step (1 → 0.71) in about 15 ms. */
    const val RAMP_MS = 50L

    /**
     * One sink's AudioTrack volume: what the player asked for ([onRequested], `player.volume` — the user's slider, mute,
     * fades, crossfade ramps, sleep timer: every writer reaches the sink through the renderer) times the cap. Playback
     * thread only. The cap moves toward its target at most 1 / [RAMP_MS] of full scale per millisecond of the calls'
     * own clock ([onTick]); [onStart] (before the track plays) and the very first call jump straight to it.
     */
    class SinkVolume {
        private var requested = 1f
        private var applied = 1f
        private var lastTickMs = Long.MIN_VALUE

        /** The player's volume reached the sink: the volume to hand to the AudioTrack (the cap rides on it). */
        fun onRequested(volume: Float): Float {
            requested = volume
            return requested * applied
        }

        /** The track is about to play: nothing is sounding, so the cap goes straight to [capGain]. Null = unchanged. */
        fun onStart(capGain: Float): Float? {
            val target = sanitize(capGain)
            if (target == applied) return null
            applied = target
            return requested * applied
        }

        /** A call of the playback thread at [nowMs]: the volume to re-apply while the cap moves, null when it does not. */
        fun onTick(capGain: Float, nowMs: Long): Float? {
            val target = sanitize(capGain)
            val elapsed = if (lastTickMs == Long.MIN_VALUE) RAMP_MS else (nowMs - lastTickMs).coerceIn(0L, RAMP_MS)
            lastTickMs = nowMs
            if (target == applied) return null
            val step = elapsed.toFloat() / RAMP_MS
            val next = if (target < applied) maxOf(target, applied - step) else minOf(target, applied + step)
            if (next == applied) return null
            applied = next
            return requested * applied
        }
    }

    private val onSpeakerRouteState = MutableStateFlow(false)

    /**
     * True while Aura's music plays on the phone's own speaker (not while casting) and the cap can act there (Android 9+).
     * It follows the ROUTE only, never the volume (review 4): the offload veto keys on it, so a volume key crossing 80 %
     * never resets the renderer mid-song; only a change of output does, and that already re-routes the track.
     * Process-wide so the offload gate (MusicService) and the line under the offload switch (PlayerSettings) read the
     * same value; written only by [SpeakerVolumeCapController].
     */
    val onSpeakerRoute: StateFlow<Boolean> = onSpeakerRouteState.asStateFlow()

    internal fun publishOnSpeakerRoute(on: Boolean) {
        onSpeakerRouteState.value = on
    }

    private val gainState = MutableStateFlow(1f)

    /**
     * The cap's gain (1 = no cut), for the players outside the service's sink: the song preview and the ringtone preview
     * multiply it into their own `volume`, which media3 also sets on their AudioTrack. Written only by
     * [SpeakerVolumeCapController]; 1 while the service is not running.
     */
    val gain: StateFlow<Float> = gainState.asStateFlow()

    internal fun publishGain(value: Float) {
        gainState.value = sanitize(value)
    }
}

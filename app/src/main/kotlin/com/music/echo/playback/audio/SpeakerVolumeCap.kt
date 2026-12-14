package iad1tya.echo.music.playback.audio

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Row 1229 — owner (2026-12-14): on the device's own speaker, with nothing connected, the music never gets louder than
 * the system volume bar at 80 % sounds on that device, while the bar keeps showing whatever the user set (up to 100 %).
 * Always on, no switch. Pure maths here (JVM-tested); [SpeakerVolumeCapController] reads the platform and
 * [SpeakerVolumeCapAudioProcessor] applies the gain.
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

    /** Linear gain for a cut of [attenuationDb] dB: 1 at 0 dB, never above 1, never negative or NaN. */
    fun gainFor(attenuationDb: Double): Float {
        if (!attenuationDb.isFinite() || attenuationDb <= 0.0) return 1f
        return 10.0.pow(-attenuationDb / 20.0).toFloat().coerceIn(0f, 1f)
    }

    /** What the audio thread may use: a NaN or out-of-range gain reads as 1 (pass-through), never above 1. */
    fun sanitize(gain: Float): Float = if (gain.isNaN() || gain >= 1f) 1f else gain.coerceAtLeast(0f)

    /** The cut rounded to 0.1 dB, for the log line (no user data: a number). */
    fun roundedDb(attenuationDb: Double): Double = (attenuationDb * 10.0).roundToInt() / 10.0

    private val attenuatingState = MutableStateFlow(false)

    /**
     * True while the cap is turning the speaker down. Process-wide so the offload gate (MusicService) and the reason the
     * offload switch shows (PlayerSettings) read the same value; written only by [SpeakerVolumeCapController].
     */
    val attenuating: StateFlow<Boolean> = attenuatingState.asStateFlow()

    internal fun publishAttenuating(on: Boolean) {
        attenuatingState.value = on
    }
}

package iad1tya.echo.music.playback.audio

import kotlin.math.log10
import kotlin.math.pow

/**
 * Owner 2026-12-21: «Necesito que el volumen lo pueda nivelar igual para todas las canciones, sin la necesidad de
 * volumen seguro … quiero que se mantenga el volumen actual de Aura en todas las canciones, sin distorsionar: todas
 * las que suenan bajito las niveles al volumen actual, sin subirle el volumen a las que ya suenan fuerte».
 *
 * With «Volumen seguro» off, a quiet song is raised to [TARGET_LOUDNESS_DB] and a song already at or above it plays
 * exactly as before (never lowered, never raised). The gain goes through the same native stage as Volumen seguro, in
 * front of the true-peak limiter (-1 dBTP, row 911), so the raised peaks are limited, never clipped.
 *
 * Loudness values use the YouTube `loudnessDb` convention of [iad1tya.echo.music.eq.audio.effectiveLoudnessDb]:
 * higher is louder, and a song without a known loudness gets the app's default (7 dB), which is above the target, so
 * an unknown song is never raised.
 */
object UpwardLeveling {

    /** The level quiet songs are raised to: the loud songs in the owner's shared log (registro31) sit at 6.1-6.9. */
    const val TARGET_LOUDNESS_DB = 6.0

    /** The same ceiling as Volumen seguro's makeup (row 152) and the native stage (x4). */
    const val MAX_BOOST_DB = 12.0

    /** The boost (dB, >= 0) a song of [loudnessDb] gets. */
    fun boostDb(loudnessDb: Double): Double = (TARGET_LOUDNESS_DB - loudnessDb).coerceIn(0.0, MAX_BOOST_DB)

    /** The song's loudness once raised: what the listener hears relative to the other songs. */
    fun levelledLoudnessDb(loudnessDb: Double): Double = loudnessDb + boostDb(loudnessDb)

    /**
     * The linear boost for a song whose Volumen seguro gain (normalization x makeup, `-loudnessDb` held within
     * +-12 dB) is [safeGain]. Exact for every loudness: past +12 dB the boost is 0 either way, and below -12 dB both
     * reach the same [MAX_BOOST_DB]. A gain that is not positive (or NaN) gets unity.
     */
    fun boostFromSafeVolumeGain(safeGain: Float): Float {
        if (!(safeGain > 0f)) return 1f
        val loudnessDb = -20.0 * log10(safeGain.toDouble())
        return 10.0.pow(boostDb(loudnessDb) / 20.0).toFloat()
    }
}

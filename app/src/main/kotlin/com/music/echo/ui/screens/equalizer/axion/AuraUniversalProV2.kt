package iad1tya.echo.music.ui.screens.equalizer.axion

import androidx.datastore.preferences.core.MutablePreferences
import iad1tya.echo.music.constants.AutoHeadroomEnabledKey
import iad1tya.echo.music.constants.DeEsserEnabledKey
import iad1tya.echo.music.constants.FidelityModeKey
import iad1tya.echo.music.constants.Float32ProcessingEnabledKey
import iad1tya.echo.music.constants.GlueCompressorEnabledKey
import iad1tya.echo.music.constants.HighFrequencyRestorationKey
import iad1tya.echo.music.constants.LoudnessCompensationEnabledKey
import iad1tya.echo.music.constants.LoudnessCompensationIntensityKey
import iad1tya.echo.music.constants.OutputDitherEnabledKey
import iad1tya.echo.music.constants.SafeVolumeEnabledKey
import iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey
import iad1tya.echo.music.constants.StereoWidthKey
import iad1tya.echo.music.constants.TidalSimulationEnabledKey
import iad1tya.echo.music.constants.VirtualBassEnabledKey
import iad1tya.echo.music.eq.data.ParametricEQBand
import iad1tya.echo.music.eq.data.SavedEQProfile

/**
 * Row 1228 (owner 2026-12-14): «Aura Universal Pro v2», his profile in «Míos» — the 10-band curve of his screenshot (every band
 * «Auto», preamp 0.0 dB) and the Sound settings that go with it. The ONE source of both: App.migrateUniversalProV2Defaults20261214
 * applies them to everyone once, and AxionEqViewModel.applySavedProfile writes [applySoundSettings] when this profile is picked.
 */
object AuraUniversalProV2 {
    const val ID = "aura_universal_pro_v2"
    const val NAME = "Aura Universal Pro v2"
    const val PREAMP_DB = 0.0f

    val gains: FloatArray get() = floatArrayOf(3.0f, 2.0f, 0.2f, -1.0f, -0.9f, 0.1f, 0.5f, 1.1f, 0.9f, 2.2f)
    val qs: FloatArray get() = floatArrayOf(1.10f, 1.40f, 1.40f, 1.30f, 1.50f, 1.40f, 1.50f, 1.60f, 1.80f, 0.90f)
    val types: IntArray get() = IntArray(gains.size) { GRAPHIC_TYPE_AUTO }

    fun bands(): List<ParametricEQBand> = buildEqBands(gains, types, qs)

    /** The profile as it sits in «Míos» (custom, so the chip lists it). */
    fun profile(): SavedEQProfile = SavedEQProfile(
        id = ID,
        name = NAME,
        deviceModel = "Equalizer",
        bands = bands(),
        preamp = PREAMP_DB.toDouble(),
        isCustom = true,
        isActive = true,
    )

    /** Ajustes ▸ Sonido as in his screenshot, plus Firma Tidal and De-esser on (his answer). */
    fun applySoundSettings(p: MutablePreferences) {
        p[SafeVolumeEnabledKey] = false
        p[AutoHeadroomEnabledKey] = false
        p[SpeakerBassProtectEnabledKey] = true
        p[LoudnessCompensationEnabledKey] = true
        p[LoudnessCompensationIntensityKey] = 1f
        p[VirtualBassEnabledKey] = true
        p[StereoWidthKey] = 1f
        p[GlueCompressorEnabledKey] = false
        p[FidelityModeKey] = false
        p[HighFrequencyRestorationKey] = true
        p[Float32ProcessingEnabledKey] = false
        p[OutputDitherEnabledKey] = true
        p[TidalSimulationEnabledKey] = true
        p[DeEsserEnabledKey] = true
    }
}

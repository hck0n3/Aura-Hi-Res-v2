package iad1tya.echo.music.eq.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.constants.AudioEnhanceEnabledKey
import iad1tya.echo.music.constants.AuraSignatureToneEnabledKey
import iad1tya.echo.music.constants.AutoHeadroomEnabledKey
import iad1tya.echo.music.constants.DeEsserDefault
import iad1tya.echo.music.constants.DeEsserEnabledKey
import iad1tya.echo.music.constants.FidelityModeKey
import iad1tya.echo.music.constants.Float32ProcessingDefault
import iad1tya.echo.music.constants.Float32ProcessingEnabledKey
import iad1tya.echo.music.constants.GlueCompressorDefault
import iad1tya.echo.music.constants.GlueCompressorEnabledKey
import iad1tya.echo.music.constants.JrBassEnhanceAmountKey
import iad1tya.echo.music.constants.JrBassEnhanceEnabledKey
import iad1tya.echo.music.constants.JrDialogueAmountKey
import iad1tya.echo.music.constants.JrDialogueEnabledKey
import iad1tya.echo.music.constants.JrExciterAmountKey
import iad1tya.echo.music.constants.JrExciterEnabledKey
import iad1tya.echo.music.constants.JrHrtfEnabledKey
import iad1tya.echo.music.constants.JrLoudnessEnabledKey
import iad1tya.echo.music.constants.JrMbCompEnabledKey
import iad1tya.echo.music.constants.JrStereoWidthEnabledKey
import iad1tya.echo.music.constants.JrStereoWidthKey
import iad1tya.echo.music.constants.LoudnessCompensationDefault
import iad1tya.echo.music.constants.LoudnessCompensationEnabledKey
import iad1tya.echo.music.constants.LoudnessCompensationIntensityDefault
import iad1tya.echo.music.constants.LoudnessCompensationIntensityKey
import iad1tya.echo.music.constants.OutputDitherEnabledKey
import iad1tya.echo.music.constants.SafeVolumeEnabledKey
import iad1tya.echo.music.constants.SpatialAudioEnabledKey
import iad1tya.echo.music.constants.SpatialAudioProfileKey
import iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey
import iad1tya.echo.music.constants.StereoWidthKey
import iad1tya.echo.music.constants.TidalSimulationEnabledKey
import iad1tya.echo.music.constants.VirtualBassDefault
import iad1tya.echo.music.constants.VirtualBassEnabledKey
import iad1tya.echo.music.eq.audio.SpatialAudioProfile
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.flow.first

/**
 * Snapshot of the global sound-effect toggles + levels (Aura signature, bass, exciter, multiband comp,
 * stereo width, dialogue, HRTF, loudness, low-quality enhance). Lets an EQ profile carry the effects so
 * activating it restores them, and so they're included when a profile is exported. Booleans are 1f/0f.
 */
object SoundEffectsSnapshot {

    /** Reads the current effect settings into a portable map (matches the JrDsp defaults). */
    suspend fun capture(context: Context): Map<String, Float> {
        val p = context.dataStore.data.first()
        fun bool(k: androidx.datastore.preferences.core.Preferences.Key<Boolean>, def: Boolean) =
            if (p[k] ?: def) 1f else 0f
        fun flt(k: androidx.datastore.preferences.core.Preferences.Key<Float>, def: Float) = p[k] ?: def
        return mapOf(
            "audioEnhance" to bool(AudioEnhanceEnabledKey, false),
            "auraSignature" to bool(AuraSignatureToneEnabledKey, true),
            "loudness" to bool(JrLoudnessEnabledKey, false),
            "hrtf" to bool(JrHrtfEnabledKey, false),
            "bassEnabled" to bool(JrBassEnhanceEnabledKey, false),
            "bassAmount" to flt(JrBassEnhanceAmountKey, 0.28f),
            "exciterEnabled" to bool(JrExciterEnabledKey, false),
            "exciterAmount" to flt(JrExciterAmountKey, 0.15f),
            "mbComp" to bool(JrMbCompEnabledKey, false),
            "stereoEnabled" to bool(JrStereoWidthEnabledKey, false),
            "stereoWidth" to flt(JrStereoWidthKey, 1.0f),
            "dialogueEnabled" to bool(JrDialogueEnabledKey, false),
            "dialogueAmount" to flt(JrDialogueAmountKey, 0.35f),
            // Owner 2026-12-01: «que todo lo que guarde el perfil lleve todos los ajustes del ecualizador, más todo lo que esté
            // y no esté activado en el apartado de ecualizador y en el apartado de sonido». Each default is the one its reader
            // uses (MusicService collectors / SoundSettings / AxionEqScreen), so a snapshot of an untouched install is exact.
            "tidalSignature" to bool(TidalSimulationEnabledKey, true),
            "deEsser" to bool(DeEsserEnabledKey, DeEsserDefault),
            "safeVolume" to bool(SafeVolumeEnabledKey, true),
            "autoHeadroom" to bool(AutoHeadroomEnabledKey, false),
            "speakerProtect" to bool(SpeakerBassProtectEnabledKey, false),
            "lowVolumeLoudness" to bool(LoudnessCompensationEnabledKey, LoudnessCompensationDefault),
            "lowVolumeLoudnessIntensity" to flt(LoudnessCompensationIntensityKey, LoudnessCompensationIntensityDefault),
            "smallSpeakerBass" to bool(VirtualBassEnabledKey, VirtualBassDefault),
            "soundStereoWidth" to flt(StereoWidthKey, 1f),
            "glueCompressor" to bool(GlueCompressorEnabledKey, GlueCompressorDefault),
            "fidelityMode" to bool(FidelityModeKey, false),
            "float32" to bool(Float32ProcessingEnabledKey, Float32ProcessingDefault),
            "outputDither" to bool(OutputDitherEnabledKey, true),
            // The EQ screen's spatial audio switch and its profile (an enum, stored by position).
            "spatialAudio" to bool(SpatialAudioEnabledKey, false),
            "spatialProfile" to (
                runCatching { SpatialAudioProfile.valueOf(p[SpatialAudioProfileKey] ?: "") }.getOrNull()
                    ?: SpatialAudioProfile.WIDE_SURROUND
                ).ordinal.toFloat(),
        )
    }

    /** Writes a previously-captured map back to the live settings (the DSP collectors apply it). */
    suspend fun apply(context: Context, e: Map<String, Float>) {
        if (e.isEmpty()) return
        context.dataStore.edit { p ->
            fun b(name: String, k: androidx.datastore.preferences.core.Preferences.Key<Boolean>) {
                e[name]?.let { p[k] = it > 0.5f }
            }
            fun f(name: String, k: androidx.datastore.preferences.core.Preferences.Key<Float>) {
                e[name]?.let { p[k] = it }
            }
            b("audioEnhance", AudioEnhanceEnabledKey)
            b("auraSignature", AuraSignatureToneEnabledKey)
            b("loudness", JrLoudnessEnabledKey)
            b("hrtf", JrHrtfEnabledKey)
            b("bassEnabled", JrBassEnhanceEnabledKey)
            f("bassAmount", JrBassEnhanceAmountKey)
            b("exciterEnabled", JrExciterEnabledKey)
            f("exciterAmount", JrExciterAmountKey)
            b("mbComp", JrMbCompEnabledKey)
            b("stereoEnabled", JrStereoWidthEnabledKey)
            f("stereoWidth", JrStereoWidthKey)
            b("dialogueEnabled", JrDialogueEnabledKey)
            f("dialogueAmount", JrDialogueAmountKey)
            // A profile saved before 2026-12-01 has none of these: its Sound settings are left as they are.
            b("tidalSignature", TidalSimulationEnabledKey)
            b("deEsser", DeEsserEnabledKey)
            b("safeVolume", SafeVolumeEnabledKey)
            b("autoHeadroom", AutoHeadroomEnabledKey)
            b("speakerProtect", SpeakerBassProtectEnabledKey)
            b("lowVolumeLoudness", LoudnessCompensationEnabledKey)
            f("lowVolumeLoudnessIntensity", LoudnessCompensationIntensityKey)
            b("smallSpeakerBass", VirtualBassEnabledKey)
            f("soundStereoWidth", StereoWidthKey)
            b("glueCompressor", GlueCompressorEnabledKey)
            b("fidelityMode", FidelityModeKey)
            b("float32", Float32ProcessingEnabledKey)
            b("outputDither", OutputDitherEnabledKey)
            b("spatialAudio", SpatialAudioEnabledKey)
            e["spatialProfile"]?.let { SpatialAudioProfile.entries.getOrNull(it.toInt()) }?.let { p[SpatialAudioProfileKey] = it.name }
        }
    }
}

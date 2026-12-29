package iad1tya.echo.music.ui.screens.equalizer.axion

import android.content.Context
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.constants.HighFrequencyRestorationKey
import iad1tya.echo.music.eq.data.FACTORY_PRESET_MATCH_TOLERANCE_DB
import iad1tya.echo.music.eq.data.ParametricEQBand
import iad1tya.echo.music.eq.data.SavedEQProfile
import iad1tya.echo.music.eq.data.SoundEffectsSnapshot
import iad1tya.echo.music.playback.audio.ProfileFidelityField
import iad1tya.echo.music.utils.dataStore
import kotlin.math.abs

/**
 * Row 1228 (owner 2026-12-14): «Aura Universal Pro v2», his profile (shown in «Preajustes audiófilos», row 1270) — the 10-band
 * curve of his screenshot (every band «Auto», preamp 0.0 dB) and the Sound settings that go with it. The ONE source of both:
 * App.migrateUniversalProV2Defaults20261214 applies them to everyone once, and AxionEqViewModel.applySavedProfile writes
 * [applySoundSettings] when this profile is picked. The settings also travel inside the profile ([effects]), so «EQ por
 * dispositivo» and an exported/imported copy bring them too.
 */
object AuraUniversalProV2 {
    const val ID = "aura_universal_pro_v2"
    const val NAME = "Aura Universal Pro v2"
    const val PREAMP_DB = 0.0f

    val gains: FloatArray get() = floatArrayOf(3.0f, 2.0f, 0.2f, -1.0f, -0.9f, 0.1f, 0.5f, 1.1f, 0.9f, 2.2f)
    val qs: FloatArray get() = floatArrayOf(1.10f, 1.40f, 1.40f, 1.30f, 1.50f, 1.40f, 1.50f, 1.60f, 1.80f, 0.90f)
    val types: IntArray get() = IntArray(gains.size) { GRAPHIC_TYPE_AUTO }

    fun bands(): List<ParametricEQBand> = buildEqBands(gains, types, qs)

    /** The profile as it is stored (custom, so [profileIn] and «EQ por dispositivo» find it; row 1270: «Míos» does not list it). */
    fun profile(): SavedEQProfile = SavedEQProfile(
        id = ID,
        name = NAME,
        deviceModel = "Equalizer",
        bands = bands(),
        preamp = PREAMP_DB.toDouble(),
        isCustom = true,
        isActive = true,
        effects = effects,
    )

    /**
     * Row 1234 (owner 2026-12-14): what its chip in «Preajustes audiófilos» applies — its stored copy (a custom profile that «Míos»
     * no longer lists, row 1270), or [profile] when there is none.
     */
    fun profileIn(customProfiles: List<SavedEQProfile>): SavedEQProfile =
        customProfiles.firstOrNull { it.id == ID } ?: profile()

    /**
     * Row 1270 (owner): the «Míos» lists and counts without it — it shows once, under «Preajustes audiófilos». Its stored copy
     * stays: active profile, [profileIn], «EQ por dispositivo» and the backup check still find it.
     */
    fun mine(customProfiles: List<SavedEQProfile>): List<SavedEQProfile> = customProfiles.filter { it.id != ID }

    /** Row 2340: a stored copy from before it still says «Headroom automático» off; it plays with today's [effects]. */
    fun withCurrentEffects(profile: SavedEQProfile): SavedEQProfile =
        if (profile.id == ID) profile.copy(effects = effects) else profile

    /**
     * Row 2340: the saved profiles whose snapshot turns «Headroom automático» off — it was off for everyone, not chosen — with it
     * on, so picking one or its «EQ por dispositivo» output does not bring the ducking back. Snapshots without it stay as they are.
     */
    fun withAutoHeadroomOn(profiles: List<SavedEQProfile>): List<SavedEQProfile> =
        profiles.filter { (it.effects["autoHeadroom"] ?: 1f) <= 0.5f }
            .map { it.copy(effects = it.effects + ("autoHeadroom" to 1f)) }

    /** Row 1234: its preset chips show selected by the rule of the «Míos» chips — every band within 0.5 dB of [gains]. */
    fun matches(bandGains: FloatArray): Boolean {
        val g = gains
        return bandGains.size == g.size && bandGains.indices.all { abs(bandGains[it] - g[it]) < FACTORY_PRESET_MATCH_TOLERANCE_DB }
    }

    /**
     * Ajustes ▸ Sonido as in his screenshot, plus Firma Tidal and De-esser on (his answer), as the profile's own snapshot: the
     * names [SoundEffectsSnapshot] and [ProfileFidelityField] read, 1f = on. 13 of his 14 settings: the snapshot has no entry for
     * «Recuperar agudos» (and eq/ stays closed), so that one is [applyHighFrequencyRestoration].
     */
    val effects: Map<String, Float> = mapOf(
        "safeVolume" to 0f,
        "autoHeadroom" to 1f, // row 2340 (owner 2026-12-29): no more bass ducking the voice; was off
        "speakerProtect" to 1f,
        "lowVolumeLoudness" to 1f,
        "lowVolumeLoudnessIntensity" to 1f,
        "smallSpeakerBass" to 1f,
        "soundStereoWidth" to 1f,
        "glueCompressor" to 0f,
        "fidelityMode" to 0f,
        "float32" to 0f,
        "outputDither" to 1f,
        "tidalSignature" to 1f,
        "deEsser" to 1f,
    )

    /** All 14 of his Sound settings: the profile's snapshot through the app's own appliers, then «Recuperar agudos». */
    suspend fun applySoundSettings(context: Context) {
        SoundEffectsSnapshot.apply(context, effects)
        ProfileFidelityField.apply(context, effects)
        applyHighFrequencyRestoration(context)
    }

    /** «Recuperar agudos» ON: the one setting of his that the profile's snapshot cannot carry. */
    suspend fun applyHighFrequencyRestoration(context: Context) {
        context.dataStore.edit { it[HighFrequencyRestorationKey] = true }
    }

    // Row 1253 (owner 2026-12-14: «el nuevo preset debe aplicarse después de la actualización sí o sí … Ya si el usuario lo cambia
    // después no hay problema»).

    /** Written to `echo_eq_prefs` with the defaults, so a backup made after them carries it and its restore is respected. */
    const val APPLIED_MARKER = "universal_pro_v2_applied"

    /** Why the defaults are applied at this start: "update" (this version's once), "restore" (old EQ restored), null = not. */
    fun applyReason(updateApplied: Boolean, restorePending: Boolean): String? = when {
        !updateApplied -> "update"
        restorePending -> "restore"
        else -> null
    }

    /**
     * True when a restore wrote EQ files ([restoredFiles], `<name>.xml`) from a backup made before these defaults: neither its
     * `echo_eq_prefs` carries [APPLIED_MARKER] nor its `nanosonic_eq_profiles` holds this profile (backups of the builds of row 1228,
     * which saved the profile but had no marker yet). A restore with no EQ file changes no EQ.
     */
    fun restoredEqPredatesDefaults(restoredFiles: Set<String>, eqPrefsXml: String?, profilesXml: String?): Boolean {
        if (restoredFiles.none { it in RESTORED_EQ_FILES }) return false
        if (eqPrefsXml?.contains("name=\"$APPLIED_MARKER\"") == true) return false
        if (profilesXml?.contains(ID) == true) return false
        return true
    }

    private val RESTORED_EQ_FILES = setOf("echo_eq_prefs.xml", "nanosonic_eq_profiles.xml", "eq_device_profiles.xml")

    /**
     * Whether the «EQ por dispositivo» assignments move to it: always on the update; after a restore only when the backup brought
     * `eq_device_profiles` ([deviceProfilesRestored]), since otherwise they are the ones the user chose on this device.
     */
    fun movesDeviceAssignments(reason: String, deviceProfilesRestored: Boolean): Boolean =
        reason == "update" || deviceProfilesRestored

    /**
     * The `eq_device_profiles` entries that assign a saved profile to an output («EQ por dispositivo»): String values, except the
     * Auto-EQ correction lines (`autoeq:<output>`, also Strings). Those not already on this profile, so the defaults move them to it:
     * otherwise the next output callback plays the old profile over them.
     */
    fun deviceAssignmentsToMove(all: Map<String, *>): List<String> =
        all.filter { (key, value) -> value is String && value != ID && !key.startsWith("autoeq:") }.keys.toList()
}

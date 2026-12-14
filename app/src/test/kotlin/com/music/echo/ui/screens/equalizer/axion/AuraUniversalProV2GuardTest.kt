package iad1tya.echo.music.ui.screens.equalizer.axion

import androidx.datastore.preferences.core.mutablePreferencesOf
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
import iad1tya.echo.music.constants.VirtualBassDefault
import iad1tya.echo.music.constants.VirtualBassEnabledKey
import iad1tya.echo.music.eq.data.EqConstants
import iad1tya.echo.music.eq.data.FactoryPreset
import iad1tya.echo.music.eq.data.FilterType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1228 (owner 2026-12-14): «Quiero esta nueva ecualización con el preamp a 0.0 dB predeterminada para todos los usuarios por
 * default después de la actualización y también quiero todos estos ajustes aplicados en sonido por default activados después de la
 * actualización. Quiero que al activar el nuevo perfil de ecualización que vas a crear también active todos esos apartados de
 * sonido.» Name «Aura Universal Pro v2», in «Míos», Firma Tidal and De-esser on, the equalizer zone (eq/) left closed.
 */
class AuraUniversalProV2GuardTest {
    private val root: java.io.File by lazy {
        generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .firstOrNull { java.io.File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        java.io.File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun res(path: String): String =
        java.io.File(root, "app/src/main/res/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val app: String by lazy { main("App.kt") }

    @Test
    fun `the profile is the owner's screenshot - id, name, gains, Q, Auto types and preamp 0_0`() {
        val v2 = AuraUniversalProV2
        assertEquals("aura_universal_pro_v2", v2.ID)
        assertEquals("Aura Universal Pro v2", v2.NAME)
        assertEquals(0.0f, v2.PREAMP_DB, 0f)
        assertEquals(listOf(3.0f, 2.0f, 0.2f, -1.0f, -0.9f, 0.1f, 0.5f, 1.1f, 0.9f, 2.2f), v2.gains.toList())
        assertEquals(listOf(1.10f, 1.40f, 1.40f, 1.30f, 1.50f, 1.40f, 1.50f, 1.60f, 1.80f, 0.90f), v2.qs.toList())
        // His Q are those of «Aura Universal Pro»; only the gains and the preamp are new.
        assertEquals(FactoryPreset.AURA_UNIVERSAL_PRO.qs!!.toList(), v2.qs.toList())
        assertEquals(List(EqConstants.BAND_COUNT) { GRAPHIC_TYPE_AUTO }, v2.types.toList())

        val bands = v2.bands()
        assertEquals(EqConstants.BAND_COUNT, bands.size)
        bands.forEachIndexed { i, b ->
            assertEquals(EqConstants.FREQUENCIES[i], b.frequency, 0.0)
            assertEquals(v2.gains[i].toDouble(), b.gain, 1e-6)
            assertEquals(v2.qs[i].toDouble(), b.q, 1e-6)
            assertEquals(GRAPHIC_TYPE_AUTO, graphicTypeCodeOf(i, b.filterType))
        }
        assertEquals(FilterType.LSC, bands.first().filterType)
        assertEquals(FilterType.HSC, bands.last().filterType)

        val profile = v2.profile()
        assertEquals(v2.ID, profile.id)
        assertEquals(v2.NAME, profile.name)
        assertEquals(0.0, profile.preamp, 0.0)
        assertTrue("a custom profile, so «Míos» lists it", profile.isCustom)
        assertEquals(bands, profile.bands)
        // «Míos» = the custom profiles except the live one.
        assertTrue(main("ui/screens/equalizer/axion/AxionEqViewModel.kt").contains("profiles.filter { it.isCustom && it.id != \"echo_tuning\" }"))
    }

    @Test
    fun `the Sound settings are the owner's values, and only those`() {
        val p = mutablePreferencesOf()
        AuraUniversalProV2.applySoundSettings(p)
        assertEquals(false, p[SafeVolumeEnabledKey])
        assertEquals(false, p[AutoHeadroomEnabledKey])
        assertEquals(true, p[SpeakerBassProtectEnabledKey])
        assertEquals(true, p[LoudnessCompensationEnabledKey])
        assertEquals(1f, p[LoudnessCompensationIntensityKey])
        assertEquals(true, p[VirtualBassEnabledKey])
        assertEquals(1f, p[StereoWidthKey])
        assertEquals(false, p[GlueCompressorEnabledKey])
        assertEquals(false, p[FidelityModeKey])
        assertEquals(true, p[HighFrequencyRestorationKey])
        assertEquals(false, p[Float32ProcessingEnabledKey])
        assertEquals(true, p[OutputDitherEnabledKey])
        assertEquals(true, p[TidalSimulationEnabledKey])
        assertEquals(true, p[DeEsserEnabledKey])
        assertEquals(14, p.asMap().size)
    }

    @Test
    fun `the one-shot migration writes the profile, the live EQ, its mirror and the Sound settings, stamped on success`() {
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val UniversalProV2Defaults20261214AppliedKey = booleanPreferencesKey(\"universal_pro_v2_defaults_20261214_applied\")"))
        val m = app.substringAfter("private suspend fun migrateUniversalProV2Defaults20261214(").substringBefore("\n    }\n")
        assertTrue(m.contains("if (settings[iad1tya.echo.music.constants.UniversalProV2Defaults20261214AppliedKey] == true) return"))
        assertTrue(m.contains("val v2 = iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2"))
        // The live EQ the DSP plays (echo_tuning, its Auto-EQ stage kept) and the profile in «Míos», made active.
        assertTrue(m.contains("id = \"echo_tuning\","))
        assertTrue(m.contains("bands = v2.bands(),"))
        assertTrue(m.contains("autoBands = previous?.autoBands ?: emptyList(),"))
        assertTrue(m.contains("preamp = v2.PREAMP_DB.toDouble(),"))
        assertTrue(m.contains("eqRepo.saveProfile(live)"))
        assertTrue(m.contains("eqRepo.saveProfile(v2.profile())"))
        assertTrue(m.contains("eqRepo.setUnsavedProfile(live)"))
        assertTrue(m.contains("eqRepo.setActiveProfile(v2.ID)"))
        // The echo_eq_prefs mirror the EQ screen reads: EQ on, graphic, preamp 0.0, gains, Q, types.
        assertTrue(m.contains("getSharedPreferences(\"echo_eq_prefs\", Context.MODE_PRIVATE)"))
        assertTrue(m.contains("putBoolean(\"enabled\", true)"))
        assertTrue(m.contains("putString(\"eq_mode\", iad1tya.echo.music.eq.data.EqMode.GRAPHIC.name)"))
        assertTrue(m.contains("putFloat(\"preampDb\", v2.PREAMP_DB)"))
        assertTrue(m.contains("gains.forEachIndexed { i, g -> putFloat(\"band24_\$i\", g) }"))
        assertTrue(m.contains("qs.forEachIndexed { i, q -> putFloat(\"gq_\$i\", q) }"))
        assertTrue(m.contains("types.forEachIndexed { i, t -> putInt(\"gtype_\$i\", t) }"))
        assertTrue(m.contains("}.commit()"))
        // The Sound settings and the flag in one edit, after the EQ writes; the flag only on success.
        val edit = m.substringAfter("dataStore.edit { p ->")
        assertTrue(edit.contains("v2.applySoundSettings(p)\n                p[iad1tya.echo.music.constants.UniversalProV2Defaults20261214AppliedKey] = true"))
        assertTrue(m.indexOf("eqRepo.setActiveProfile(v2.ID)") < m.indexOf("dataStore.edit { p ->"))
        assertTrue(m.contains("}.onFailure { reportException(it) }.getOrDefault(false)"))
        assertTrue(m.contains("Timber.i(\"UNIVERSAL_PRO_V2_DEFAULTS applied\")"))
    }

    @Test
    fun `the migration runs once per start, after every older EQ and Sound defaults writer`() {
        val call = "        migrateUniversalProV2Defaults20261214(settings)\n"
        assertEquals(1, Regex("""migrateUniversalProV2Defaults20261214\(settings\)""").findAll(app).count())
        val at = app.indexOf(call)
        assertTrue("it is called", at >= 0)
        for (earlier in listOf(
            "        applySeedDefaults(p, settings)\n",
            "        migrateAudioDefaultsV2(settings)\n",
            "        migrateEqPreampDefaultV6(settings)\n",
            "        migrateAuraHiResV2CurveV2(settings)\n",
            "        migrateRetiredPresetsToV3(settings)\n",
            "        migrateAudioDefaults20260913(settings)\n",
            "        migratePreampDefault20260925(settings)\n",
            "        migrateSoundProtectionsOff20261006(settings)\n",
            "        migrateGlueCompressorOff20261124(settings)\n",
            "        applyAuraReferenciaSeedV1(settings, ",
            "                    applySafeVolumeDefaultOn(p, settings)\n",
            "        migrateUniversalProDefaults20261201(settings)\n",
        )) {
            val i = app.indexOf(earlier)
            assertTrue("$earlier is still called", i >= 0)
            assertTrue("$earlier must run before the v2 defaults", i < at)
        }
    }

    @Test
    fun `picking the profile writes the same Sound settings, and only this profile does`() {
        val vm = main("ui/screens/equalizer/axion/AxionEqViewModel.kt")
        val apply = vm.substringAfter("fun applySavedProfile(profile: SavedEQProfile) {").substringBefore("\n    }\n")
        assertTrue(apply.contains("if (profile.id == AuraUniversalProV2.ID) context.dataStore.edit { AuraUniversalProV2.applySoundSettings(it) }"))
        // After the profile's own snapshot, so its values are the last word.
        assertTrue(apply.indexOf("ProfileFidelityField.apply(context, profile.effects)") < apply.indexOf("AuraUniversalProV2.applySoundSettings"))
        // The chip of «Míos» is what calls it.
        assertTrue(main("ui/screens/equalizer/axion/AxionEqScreen.kt").contains("onApplyProfile = { viewModel.applySavedProfile(it) },"))
        // Two callers in the whole app: the migration and the profile pick.
        val callers = java.io.File(root, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> Regex("""applySoundSettings\((p|it)\)""").findAll(f.readText()).map { f.name }.toList() }
            .toList()
        assertEquals(listOf("App.kt", "AxionEqViewModel.kt"), callers.sorted())
    }

    @Test
    fun `the descriptions that state a default say the truth`() {
        // Volumen seguro now ships OFF: its description no longer says «Activado por defecto».
        val es = res("values-es/sound_texts_strings.xml")
        val en = res("values/sound_texts_strings.xml")
        assertTrue(es.contains("con un limitador suave.</string>"))
        assertTrue(en.contains("with a soft limiter.</string>"))
        // «Graves para altavoces pequeños» now ships ON, and its one default constant says so.
        assertTrue(VirtualBassDefault)
        assertTrue(res("values-es/strings.xml").contains("ni en Modo Fidelidad. Activado por defecto.</string>"))
        assertTrue(res("values/strings.xml").contains("or in Fidelity mode. On by default.</string>"))
    }
}

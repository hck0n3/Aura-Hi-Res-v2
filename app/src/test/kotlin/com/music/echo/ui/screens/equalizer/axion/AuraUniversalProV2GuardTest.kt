package iad1tya.echo.music.ui.screens.equalizer.axion

import iad1tya.echo.music.constants.VirtualBassDefault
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
    fun `the Sound settings are the owner's values, carried by the profile, and all 14 are applied`() {
        val v2 = AuraUniversalProV2
        // Off: Volumen seguro, Headroom automático, Compresor suave, Modo Fidelidad, 32 bits. On: Proteger el altavoz, Graves y
        // agudos a volumen bajo (100 %), Graves para altavoces pequeños, Dither, Firma Tidal, De-esser. Ancho estéreo 100 %.
        val expected = mapOf(
            "safeVolume" to 0f, "autoHeadroom" to 0f, "speakerProtect" to 1f, "lowVolumeLoudness" to 1f,
            "lowVolumeLoudnessIntensity" to 1f, "smallSpeakerBass" to 1f, "soundStereoWidth" to 1f, "glueCompressor" to 0f,
            "fidelityMode" to 0f, "float32" to 0f, "outputDither" to 1f, "tidalSignature" to 1f, "deEsser" to 1f,
        )
        assertEquals(expected, v2.effects)
        // The profile carries them, so «EQ por dispositivo» and an exported/imported copy bring them too.
        assertEquals(expected, v2.profile().effects)
        // Each name is the one the app's own appliers write to the right key (read only: eq/ stays closed).
        val snapshot = main("eq/data/SoundEffectsSnapshot.kt").substringAfter("suspend fun apply(context: Context, e: Map<String, Float>) {")
        for (line in listOf(
            "b(\"safeVolume\", SafeVolumeEnabledKey)", "b(\"autoHeadroom\", AutoHeadroomEnabledKey)",
            "b(\"speakerProtect\", SpeakerBassProtectEnabledKey)", "b(\"lowVolumeLoudness\", LoudnessCompensationEnabledKey)",
            "f(\"lowVolumeLoudnessIntensity\", LoudnessCompensationIntensityKey)", "b(\"smallSpeakerBass\", VirtualBassEnabledKey)",
            "f(\"soundStereoWidth\", StereoWidthKey)", "b(\"glueCompressor\", GlueCompressorEnabledKey)",
            "b(\"float32\", Float32ProcessingEnabledKey)", "b(\"outputDither\", OutputDitherEnabledKey)",
            "b(\"tidalSignature\", TidalSimulationEnabledKey)", "b(\"deEsser\", DeEsserEnabledKey)",
        )) assertTrue(line, snapshot.contains(line))
        val fidelity = main("playback/audio/ProfileFidelityField.kt")
        assertTrue(fidelity.contains("private const val NAME = \"fidelityMode\""))
        assertTrue(fidelity.contains("context.dataStore.edit { it[FidelityModeKey] = value > 0.5f }"))
        // The 14th, «Recuperar agudos», has no snapshot entry: written on its own.
        assertTrue("snapshot has no entry for it", !main("eq/data/SoundEffectsSnapshot.kt").contains("HighFrequencyRestorationKey"))
        val src = main("ui/screens/equalizer/axion/AuraUniversalProV2.kt")
        val apply = src.substringAfter("suspend fun applySoundSettings(context: Context) {").substringBefore("\n    }\n")
        assertTrue(apply.contains("SoundEffectsSnapshot.apply(context, effects)"))
        assertTrue(apply.contains("ProfileFidelityField.apply(context, effects)"))
        assertTrue(apply.contains("applyHighFrequencyRestoration(context)"))
        val hfr = src.substringAfter("suspend fun applyHighFrequencyRestoration(context: Context) {").substringBefore("\n    }\n")
        assertTrue(hfr.contains("context.dataStore.edit { it[HighFrequencyRestorationKey] = true }"))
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
        // The Sound settings after the EQ writes, then the flag: only when everything before it succeeded.
        assertTrue(m.contains("v2.applySoundSettings(applicationContext)\n            dataStore.edit { it[iad1tya.echo.music.constants.UniversalProV2Defaults20261214AppliedKey] = true }"))
        assertTrue(m.indexOf("eqRepo.setActiveProfile(v2.ID)") < m.indexOf("v2.applySoundSettings(applicationContext)"))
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
        assertTrue(apply.contains("if (profile.id == AuraUniversalProV2.ID) AuraUniversalProV2.applySoundSettings(context)"))
        // Its own snapshot (13 settings) goes through the general path, like any saved profile's.
        assertTrue(apply.contains("SoundEffectsSnapshot.apply(context, profile.effects)"))
        // After the profile's own snapshot, so its values are the last word.
        assertTrue(apply.indexOf("ProfileFidelityField.apply(context, profile.effects)") < apply.indexOf("AuraUniversalProV2.applySoundSettings"))
        // The chip of «Míos» is what calls it.
        assertTrue(main("ui/screens/equalizer/axion/AxionEqScreen.kt").contains("onApplyProfile = { viewModel.applySavedProfile(it) },"))
        // Two callers in the whole app: the migration and the profile pick.
        val callers = java.io.File(root, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> Regex("""applySoundSettings\((applicationContext|context)\)""").findAll(f.readText()).map { f.name }.toList() }
            .toList()
        assertEquals(listOf("App.kt", "AxionEqViewModel.kt"), callers.sorted())
    }

    @Test
    fun `assigned in EQ por dispositivo, it brings «Recuperar agudos» too, once per assignment change`() {
        val service = main("playback/MusicService.kt")
        val eq = service.substringAfter("private fun applyEqForCurrentOutput() {").substringBefore("\n    }\n")
        // The other 13 come with the profile's snapshot, as for any assigned profile.
        assertTrue(eq.contains("iad1tya.echo.music.eq.data.SoundEffectsSnapshot.apply(this@MusicService, profile.effects)"))
        // The 14th through the same function as the migration and the chip, only when output → profile changed: device
        // callbacks repeat with the same profile, and they must not rewrite the setting each time.
        assertTrue(service.contains("private var lastOutputProfileAssignment: Pair<String, String?>? = null"))
        assertTrue(eq.contains("val assignmentChanged = (key to profile?.id) != lastOutputProfileAssignment\n            lastOutputProfileAssignment = key to profile?.id"))
        assertTrue(eq.contains("lastOutputProfileAssignment = null\n                applyDeviceAutoEq(key, releaseOnly = true)"))
        assertTrue(eq.contains("if (assignmentChanged && profile.id == iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.ID) {\n                    iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.applyHighFrequencyRestoration(this@MusicService)"))
        // Decided before the first suspension point, on the service's Main scope.
        assertTrue(eq.indexOf("lastOutputProfileAssignment = key to profile?.id") < eq.indexOf("eqProfileRepository.setUnsavedProfile(profile)"))
        val callers = java.io.File(root, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> Regex("""applyHighFrequencyRestoration\((this@MusicService|context)\)""").findAll(f.readText()).map { f.name }.toList() }
            .toList()
        assertEquals(listOf("AuraUniversalProV2.kt", "MusicService.kt"), callers.sorted())
    }

    @Test
    fun `the descriptions that state a default say the truth`() {
        // Volumen seguro now ships OFF: its description no longer says «Activado por defecto».
        val es = res("values-es/sound_texts_strings.xml")
        val en = res("values/sound_texts_strings.xml")
        assertTrue(es.contains("con un limitador suave.</string>"))
        assertTrue(en.contains("with a soft limiter.</string>"))
        // Acerca de (row 713, honest texts) said the same, twice.
        val about = main("ui/screens/settings/AboutScreen.kt")
        assertTrue(about.contains("\"Volumen Seguro\", \"Iguala el volumen entre canciones:"))
        assertTrue(about.contains("Se enciende y se apaga en Ajustes ▸ Sonido."))
        assertTrue(about.contains("de fábrica vienen encendidos el ecualizador (perfil «Aura Universal Pro v2») y varios ajustes de Sonido"))
        assertTrue(!about.contains("Volumen Seguro viene encendido"))
        // «Graves para altavoces pequeños» now ships ON, and its one default constant says so.
        assertTrue(VirtualBassDefault)
        assertTrue(res("values-es/strings.xml").contains("ni en Modo Fidelidad. Activado por defecto.</string>"))
        assertTrue(res("values/strings.xml").contains("or in Fidelity mode. On by default.</string>"))
    }
}

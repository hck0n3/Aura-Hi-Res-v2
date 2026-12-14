package iad1tya.echo.music.ui.screens.equalizer.axion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1253 (owner 2026-12-14): «Recuerda: el nuevo preset debe aplicarse después de la actualización sí o sí, con todo lo que tiene
 * que estar por default. Ya si el usuario lo cambia después no hay problema.» His log: the row 1228 defaults were applied, then a
 * local restore brought back his old EQ files (`echo_eq_prefs`, `nanosonic_eq_profiles`, `eq_device_profiles`) and nothing applied
 * them again (the stamp lives in the settings DataStore, which a backup never carries).
 */
class AuraUniversalProV2ReapplyGuardTest {
    private val root: java.io.File by lazy {
        generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .firstOrNull { java.io.File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        java.io.File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val v2 = AuraUniversalProV2

    // A pre-v2 echo_eq_prefs (his old «Aura Universal Pro», preamp +2.0) and profile list, as Android writes them.
    private val oldEqPrefs = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="enabled" value="true" />
    <float name="preampDb" value="2.0" />
</map>"""
    private val oldProfiles = """<map>
    <string name="eq_profiles">[{&quot;id&quot;:&quot;echo_tuning&quot;,&quot;name&quot;:&quot;JR Tuning&quot;}]</string>
    <string name="active_profile_id">echo_tuning</string>
</map>"""

    @Test
    fun `this update applies it once more, a restore of an older EQ again, otherwise nothing`() {
        assertEquals("update", v2.applyReason(updateApplied = false, restorePending = false))
        assertEquals("update", v2.applyReason(updateApplied = false, restorePending = true))
        assertEquals("restore", v2.applyReason(updateApplied = true, restorePending = true))
        assertNull(v2.applyReason(updateApplied = true, restorePending = false))
    }

    @Test
    fun `a restore redoes only what the backup brought - the assignments only with eq_device_profiles`() {
        assertTrue(v2.movesDeviceAssignments("update", deviceProfilesRestored = false))
        assertTrue(v2.movesDeviceAssignments("update", deviceProfilesRestored = true))
        assertTrue(v2.movesDeviceAssignments("restore", deviceProfilesRestored = true))
        assertFalse("assignments chosen on this device after the update stay", v2.movesDeviceAssignments("restore", deviceProfilesRestored = false))
    }

    @Test
    fun `a backup from before it is applied over, one made after it is respected`() {
        val all = setOf("echo_eq_prefs.xml", "nanosonic_eq_profiles.xml", "eq_device_profiles.xml", "echomusic_settings.xml")
        // His case: the old EQ came back.
        assertTrue(v2.restoredEqPredatesDefaults(all, oldEqPrefs, oldProfiles))
        // Made after these defaults: the marker they write to echo_eq_prefs travels in the backup.
        val marked = oldEqPrefs.replace("</map>", "    <boolean name=\"${v2.APPLIED_MARKER}\" value=\"true\" />\n</map>")
        assertFalse(v2.restoredEqPredatesDefaults(all, marked, oldProfiles))
        // Made by the row 1228 builds (profile saved, no marker yet).
        val withV2 = oldProfiles.replace("echo_tuning&quot;,&quot;name", "${v2.ID}&quot;,&quot;name")
        assertFalse(v2.restoredEqPredatesDefaults(all, oldEqPrefs, withV2))
        // No EQ file restored: the EQ did not change.
        assertFalse(v2.restoredEqPredatesDefaults(emptySet(), null, null))
        assertFalse(v2.restoredEqPredatesDefaults(setOf("echomusic_settings.xml"), null, null))
        // Only the per-device assignments came back: they can switch away from it, and nothing says they are newer.
        assertTrue(v2.restoredEqPredatesDefaults(setOf("eq_device_profiles.xml"), null, null))
    }

    @Test
    fun `the per-device assignments move to it, the Auto-EQ corrections and switches do not`() {
        val prefs = mapOf(
            "__phone__" to "echo_tuning",
            "bt:Buds" to "custom_1",
            "wired" to v2.ID,
            "autoeq:bt:Buds" to "Buds line",
            "autoeq_offered:bt:Buds" to true,
            "__auto_apply_enabled__" to true,
            "__autoeq_max_boost_db__" to 6f,
        )
        assertEquals(listOf("__phone__", "bt:Buds"), v2.deviceAssignmentsToMove(prefs))
        assertEquals(emptyList<String>(), v2.deviceAssignmentsToMove(emptyMap<String, Any>()))
        // The only other String-valued entries of eq_device_profiles are the Auto-EQ lines, under this prefix (read only: eq/ is closed).
        val store = main("eq/data/EqDeviceProfileStore.kt")
        assertTrue(store.contains("private const val PREFS = \"eq_device_profiles\""))
        assertTrue(store.contains("private const val AUTOEQ_PREFIX = \"autoeq:\""))
        assertEquals(2, Regex("""putString\(""").findAll(store).count())
        assertTrue(store.contains("if (profileId == null) remove(deviceKey) else putString(deviceKey, profileId)"))
        assertTrue(store.contains("putString(AUTOEQ_PREFIX + deviceKey, line)"))
    }

    @Test
    fun `the migration - new stamp, restore flag, marker, device assignments, one stamp edit, reason in the log`() {
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val UniversalProV2Defaults20261215AppliedKey = booleanPreferencesKey(\"universal_pro_v2_defaults_20261215_applied\")"))
        assertTrue(keys.contains("val UniversalProV2ReapplyAfterRestoreKey = booleanPreferencesKey(\"universal_pro_v2_reapply_after_restore\")"))
        assertTrue(keys.contains("val UniversalProV2RestoredDeviceProfilesKey = booleanPreferencesKey(\"universal_pro_v2_restored_device_profiles\")"))
        val m = main("App.kt").substringAfter("private suspend fun migrateUniversalProV2Defaults20261214(").substringBefore("\n    }\n")
        assertTrue(m.contains(
            "val restorePending = settings[iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey] == true\n" +
                "        val reason = iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.applyReason(\n" +
                "            updateApplied = settings[iad1tya.echo.music.constants.UniversalProV2Defaults20261215AppliedKey] == true,\n" +
                "            restorePending = restorePending,\n" +
                "        ) ?: return\n",
        ))
        assertFalse("the old stamp alone no longer skips it", m.contains("UniversalProV2Defaults20261214AppliedKey] == true) return"))
        assertTrue(m.contains("putBoolean(v2.APPLIED_MARKER, true)\n            }.commit()"))
        // A restore brings only EQ files: the assignments move only when it brought them, the Sound settings only on the update.
        assertTrue(m.contains(
            "            if (v2.movesDeviceAssignments(reason, settings[iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey] == true)) {\n" +
                "                val devicePrefs = applicationContext.getSharedPreferences(\"eq_device_profiles\", Context.MODE_PRIVATE)\n" +
                "                val moved = v2.deviceAssignmentsToMove(devicePrefs.all)\n" +
                "                if (moved.isNotEmpty()) devicePrefs.edit().apply { moved.forEach { putString(it, v2.ID) } }.commit()\n" +
                "            }\n" +
                "            if (reason == \"update\") v2.applySoundSettings(applicationContext)\n",
        ))
        assertEquals(1, Regex("""v2\.applySoundSettings\(""").findAll(m).count())
        // The restore flags go only when this start read them (a restore during it is applied on the next one).
        assertTrue(m.contains(
            "            dataStore.edit {\n" +
                "                it[iad1tya.echo.music.constants.UniversalProV2Defaults20261214AppliedKey] = true\n" +
                "                it[iad1tya.echo.music.constants.UniversalProV2Defaults20261215AppliedKey] = true\n" +
                "                if (restorePending) {\n" +
                "                    it.remove(iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey)\n" +
                "                    it.remove(iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey)\n" +
                "                }\n" +
                "            }\n" +
                "            Timber.i(\"UNIVERSAL_PRO_V2_DEFAULTS applied reason=\$reason\")\n",
        ))
        // Order: EQ, its mirror with the marker, the device assignments, the Sound settings, then the stamp (only on success).
        val order = listOf("eqRepo.setActiveProfile(v2.ID)", "putBoolean(v2.APPLIED_MARKER, true)", "devicePrefs.edit()",
            "v2.applySoundSettings(applicationContext)", "it.remove(iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey)")
        order.zipWithNext().forEach { (a, b) -> assertTrue("$a before $b", m.indexOf(a) in 0 until m.indexOf(b)) }
        // The marker is the only new key the migration writes to echo_eq_prefs, and nobody else writes it.
        val writers = java.io.File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("APPLIED_MARKER") }.map { it.name }.toList().sorted()
        assertEquals(listOf("App.kt", "AuraUniversalProV2.kt"), writers)
    }

    @Test
    fun `the restore flags a backup from before it, before writing the EQ files, never from the settings file`() {
        val vm = main("viewmodels/BackupRestoreViewModel.kt")
        val applyPrefs = vm.substringAfter("// ---- 3b.").substringBefore("cleanupRestoreTemps(")
        assertTrue(applyPrefs.contains(
            "                    if (v2.restoredEqPredatesDefaults(\n" +
                "                            prefsTemps.keys,\n" +
                "                            prefsTemps[\"echo_eq_prefs.xml\"]?.readText(),\n" +
                "                            prefsTemps[\"nanosonic_eq_profiles.xml\"]?.readText(),\n" +
                "                        )\n" +
                "                    ) {\n" +
                "                        withContext(kotlinx.coroutines.NonCancellable) {\n" +
                "                            context.dataStore.edit {\n" +
                "                                it[iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey] = true\n" +
                "                                it[iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey] =\n" +
                "                                    (it[iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey] == true) ||\n" +
                "                                        \"eq_device_profiles.xml\" in prefsTemps\n",
        ))
        // Review 2: in its own runCatching (a WARN without user data), so failing there never stops the XMLs from being restored;
        // a second restore before the next start keeps «the backup brought eq_device_profiles».
        assertTrue(applyPrefs.contains(
            "                }.onFailure { Timber.tag(\"RESTORE\").w(\"Universal Pro v2 restore check failed (\${it.javaClass.simpleName})\") }\n" +
                "                runCatching {\n" +
                "                    // EQ presets etc.",
        ))
        // From the extracted temp files, before the write loop: a write failing halfway still gets it re-applied.
        val flag = applyPrefs.indexOf("v2.restoredEqPredatesDefaults(")
        assertTrue(flag >= 0)
        assertTrue("before the files are written", flag < applyPrefs.indexOf("prefsTemps.forEach { (fileName, temp) ->"))
        assertTrue(flag < applyPrefs.indexOf("Restored \${prefsTemps.size} EQ/appearance pref file(s)"))
        assertFalse(applyPrefs.contains("settingsTemp"))
        // The three EQ files it looks at are the ones the backup carries.
        val whitelist = vm.substringAfter("private val EQ_APPEARANCE_PREFS = listOf(").substringBefore("\n        )")
        for (name in listOf("\"nanosonic_eq_profiles\"", "\"echo_eq_prefs\"", "\"eq_device_profiles\"")) assertTrue(name, whitelist.contains(name))
        // And the profile list is the one EQProfileRepository writes, under that name.
        assertTrue(main("eq/data/EQProfileRepository.kt").contains("\"nanosonic_eq_profiles\","))
    }

    @Test
    fun `MusicService's first output callback waits for this start's EQ defaults, bounded`() {
        val app = main("App.kt")
        assertTrue(app.contains("        val eqStartupDefaultsDone = kotlinx.coroutines.CompletableDeferred<Unit>()\n"))
        // Completed right after the defaults, and in a finally so a start that threw before them never leaves it open.
        assertTrue(app.contains("        migrateUniversalProV2Defaults20261214(settings)\n        eqStartupDefaultsDone.complete(Unit)\n"))
        assertTrue(app.contains(
            "        applicationScope.launch {\n" +
                "            try {\n" +
                "                initializeSettings()\n" +
                "            } finally {\n" +
                "                eqStartupDefaultsDone.complete(Unit)",
        ))
        val service = main("playback/MusicService.kt")
        val eq = service.substringAfter("private fun applyEqForCurrentOutput() {").substringBefore("\n    }\n")
        val wait = "kotlinx.coroutines.withTimeoutOrNull(3_000) { iad1tya.echo.music.App.eqStartupDefaultsDone.await() }"
        assertTrue(eq.contains("        scope.launch {\n            // Row 1253"))
        val at = eq.indexOf(wait)
        assertTrue("it waits", at >= 0)
        // Review 2: a timeout is logged once, without user data, so «no se aplicó» can be read in app.log.
        assertTrue(eq.contains(
            "            if ($wait == null &&\n" +
                "                !eqStartupWaitTimeoutLogged\n" +
                "            ) {\n" +
                "                eqStartupWaitTimeoutLogged = true\n" +
                "                Timber.tag(TAG).w(\"EQ_DEVICE_PROFILE startup defaults not done after 3s\")\n",
        ))
        assertTrue(service.contains("    private var eqStartupWaitTimeoutLogged = false\n"))
        // Before it reads the output and its assignment, and before every write.
        for (later in listOf("store.currentOutputKey(this@MusicService)", "store.assignedProfileId(this@MusicService, key)",
            "eqProfileRepository.setActiveProfile(profile.id)", "applyDeviceAutoEq(key")) {
            assertTrue(later, at < eq.indexOf(later))
        }
        // No suspension between reading and writing the output → profile pair (row 1228).
        val pair = eq.substring(eq.indexOf("val key = store.currentOutputKey"), eq.indexOf("lastOutputProfileAssignment = key to profile?.id"))
        assertFalse(pair.contains("await") || pair.contains("withContext") || pair.contains("delay("))
    }
}

package iad1tya.echo.music.backup

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-13: «Revisa todo lo que tenga que ver con copias de seguridad y copias de seguridad en la nube; no quiero placebos
 * allí». Source guards for the defects that audit found (registry rows 1175 onwards), where the code needs Android to run.
 */
class BackupAuditGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `row 1175 - a restore keeps this device's own settings`() {
        val reseed = main("App.kt").substringAfter("private fun reseedAfterRestoreIfNeeded() {").substringBefore("\n    }\n")
        assertTrue("an older version's marker is still removed", reseed.contains("POST_RESTORE_REINIT_FLAG).delete()"))
        for (word in listOf("dataStore", "SeedVersionKey", "VisitorDataKey", "ProxyEnabledKey")) {
            assertFalse("the restore must not touch $word on this device", reseed.contains(word))
        }
        val restore = main("viewmodels/BackupRestoreViewModel.kt").substringAfter("fun restore(").substringBefore("private fun dbFileIntegrityOk(")
        assertFalse("the restore no longer asks for a re-seed", restore.contains("POST_RESTORE_REINIT_FLAG"))
    }

    @Test
    fun `row 1176 - an empty library never writes a copy, so rotation never pushes the good ones out`() {
        val worker = main("backup/AutoBackupWorker.kt")
        val check = worker.indexOf("MusicDatabaseEntryPoint.get(ctx).hasAnySong()")
        assertTrue("the worker asks whether the library has anything", check >= 0)
        assertTrue(worker.contains("if (hasSongs != true) {"))
        val skip = worker.substringAfter("if (hasSongs != true) {").substringBefore("\n        }\n")
        assertTrue("a skipped run returns before anything is written", skip.contains("return@withContext Result.success()"))
        assertTrue("before the file is created", check < worker.indexOf("dir.createFile("))
        assertTrue("and before anything is rotated out", check < worker.indexOf("AutoBackupPolicy.toDelete("))
    }

    @Test
    fun `row 1177 - choosing the folder again while the copy is on makes a copy now`() {
        val worker = main("backup/AutoBackupWorker.kt")
        val once = worker.substringAfter("fun runOnce(context: Context) {").substringBefore("\n        }\n")
        assertTrue(once.contains("OneTimeWorkRequestBuilder<AutoBackupWorker>()"))
        assertTrue("same constraints as the periodic copy (rule 7)", once.contains(".setRequiresBatteryNotLow(true)") && once.contains(".setRequiresStorageNotLow(true)"))
        assertTrue(once.contains("enqueueUniqueWork(NOW_WORK_NAME, ExistingWorkPolicy.REPLACE, request)"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertTrue(screen.contains("if (enabled && runNow) iad1tya.echo.music.backup.AutoBackupWorker.runOnce(context)"))
        val picked = screen.substringAfter("rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->").substringBefore("\n        }\n")
        assertTrue("only a re-pick while it is on: a fresh periodic work already runs at once", picked.contains("runNow = autoBackupEnabled)"))
    }

    /** Row 1178: the copy holds song.db and the EQ/density prefs only (row 15), so no text may promise the settings back. */
    @Test
    fun `row 1178 - no text promises settings a restore never brings back`() {
        val res = File(root, "app/src/main/res")
        val es = File(res, "values-es/welcome_strings.xml").readText()
        val en = File(res, "values/welcome_strings.xml").readText()
        assertTrue(es.contains("<string name=\"welcome_connect_restore_desc\">Recupera tu biblioteca y tus ecualizaciones desde una copia de Aura.</string>"))
        assertTrue(en.contains("<string name=\"welcome_connect_restore_desc\">Bring back your library and your equalizer presets from an Aura backup.</string>"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertFalse("«tus datos» promised everything", screen.contains("Crea una copia de seguridad ZIP manual de tus datos"))
        assertTrue(screen.contains("no lleva tus demás ajustes, tu sesión ni tu licencia"))
        // What the texts describe is what the archive holds: the database and the EQ/appearance whitelist, never settings.
        val viewModel = main("viewmodels/BackupRestoreViewModel.kt")
        val whitelist = viewModel.substringAfter("private val EQ_APPEARANCE_PREFS = listOf(").substringBefore(")")
        assertTrue(whitelist.contains("\"nanosonic_eq_profiles\""))
        assertFalse(viewModel.substringAfter("object LibraryBackupZip {").substringBefore("fun restore(").contains("ZipEntry(SETTINGS_FILENAME"))
    }
}

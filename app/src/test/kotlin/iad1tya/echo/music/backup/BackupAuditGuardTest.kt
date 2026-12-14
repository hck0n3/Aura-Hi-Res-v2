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
    fun `row 1176 - the copy is measured on the user's own library, before anything is written or rotated`() {
        val worker = main("backup/AutoBackupWorker.kt")
        assertFalse("review: the raw song table keeps every played song after a wipe", worker.contains("hasAnySong()"))
        val check = worker.indexOf("MusicDatabaseEntryPoint.get(ctx).librarySize()")
        assertTrue("the worker measures the library", check >= 0)
        val empty = worker.substringAfter("if (size == 0) {").substringBefore("\n        }\n")
        assertTrue("an empty library writes nothing and says so", empty.contains("AutoBackupLastEmptyKey") && empty.contains("return"))
        val unreadable = worker.substringAfter("if (size == null) {").substringBefore("\n        }\n")
        assertTrue("an unreadable library has its own status", unreadable.contains("AutoBackupLastDbFailedKey") && unreadable.contains("return"))
        assertFalse("not the folder's «choose it again»", unreadable.contains("markFailed"))
        assertTrue("before the file is created", check < worker.indexOf("dir.createFile("))
        assertTrue("and before anything is rotated out", check < worker.indexOf("AutoBackupPolicy.toDelete("))
        assertTrue(
            "a shrunk library never rotates the last full copy out",
            worker.contains("AutoBackupPolicy.protecting(AutoBackupPolicy.toDelete(files.mapNotNull { it.name }), anchor)"),
        )
        assertTrue(worker.contains("val anchor = if (shrunk) prefs[AutoBackupAnchorKey] else null"))
        val saved = worker.substringAfter("if (!shrunk) {").substringBefore("\n            }\n")
        assertTrue("only a full copy becomes the new anchor", saved.contains("AutoBackupLastFullSizeKey] = size") && saved.contains("AutoBackupAnchorKey]"))
        val dao = main("db/DatabaseDao.kt").substringBefore("suspend fun librarySize(): Int").substringAfterLast("@Query(")
        for (part in listOf("liked = 1", "inLibrary IS NOT NULL", "FROM playlist WHERE bookmarkedAt IS NOT NULL", "FROM artist WHERE bookmarkedAt IS NOT NULL", "FROM album")) {
            assertTrue("the library size counts $part", dao.contains(part))
        }
        // The settings row tells each outcome apart (AutoBackupPolicy.status, tested in AutoBackupReviewPolicyTest).
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        for (status in listOf("DB_FAILED -> stringResource(R.string.auto_backup_db_failed)", "EMPTY -> stringResource(R.string.auto_backup_skipped_empty)", "OK_SHRUNK -> stringResource(")) {
            assertTrue(screen.contains(status))
        }
        val res = File(root, "app/src/main/res")
        for (locale in listOf("values", "values-es")) {
            val strings = File(res, "$locale/strings.xml").readText()
            for (name in listOf("auto_backup_db_failed", "auto_backup_skipped_empty", "auto_backup_last_ok_shrunk")) {
                assertTrue("$locale has $name", strings.contains("<string name=\"$name\">"))
            }
        }
    }

    @Test
    fun `row 1177 - choosing the folder again while the copy is on makes a copy now`() {
        val worker = main("backup/AutoBackupWorker.kt")
        val once = worker.substringAfter("fun runOnce(context: Context) {").substringBefore("\n        }\n")
        assertTrue(once.contains("OneTimeWorkRequestBuilder<AutoBackupWorker>()"))
        assertTrue("same constraints as the periodic copy (rule 7)", once.contains(".setRequiresBatteryNotLow(true)") && once.contains(".setRequiresStorageNotLow(true)"))
        assertTrue("review: a second re-pick never cancels a copy half written", once.contains("enqueueUniqueWork(NOW_WORK_NAME, ExistingWorkPolicy.KEEP, request)"))
        assertTrue("review: one run at a time", worker.contains("runLock.withLock { copyOnce(ctx) }"))
        val recent = worker.substringAfter("private suspend fun copyOnce(ctx: Context) {").substringBefore("MusicDatabaseEntryPoint.get(ctx).librarySize()")
        assertTrue("review: none right after a copy to the same folder", recent.contains("AutoBackupPolicy.writtenRecently(lastOk, System.currentTimeMillis())"))
        assertTrue(recent.contains("prefs[AutoBackupLastOkFolderKey] == prefs[AutoBackupFolderKey]"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertTrue(screen.contains("if (enabled && runNow) iad1tya.echo.music.backup.AutoBackupWorker.runOnce(context)"))
        val picked = screen.substringAfter("rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->").substringBefore("\n        }\n")
        assertTrue("only a re-pick while it is on: a fresh periodic work already runs at once", picked.contains("runNow = autoBackupEnabled)"))
    }

    /** Row 1178: the copy holds song.db and the EQ/density prefs only (row 15): the texts name exactly that, never the settings. */
    @Test
    fun `row 1178 - no text promises settings a restore never brings back`() {
        val res = File(root, "app/src/main/res")
        val es = File(res, "values-es/welcome_strings.xml").readText()
        val en = File(res, "values/welcome_strings.xml").readText()
        // Review: the copy also carries echomusic_settings.xml (the screen scale, DensityScaler), so the texts say so.
        assertTrue(es.contains("<string name=\"welcome_connect_restore_desc\">Recupera tu biblioteca, tus ecualizaciones y el tamaño de la pantalla desde una copia de Aura.</string>"))
        assertTrue(en.contains("<string name=\"welcome_connect_restore_desc\">Bring back your library, your equalizer presets and the screen size from an Aura backup.</string>"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertFalse("«tus datos» promised everything", screen.contains("Crea una copia de seguridad ZIP manual de tus datos"))
        assertTrue(screen.contains("tus ecualizaciones y el tamaño de la pantalla; no lleva tus demás ajustes, tu sesión ni tu licencia"))
        // What the texts describe is what the archive holds: the database and the EQ/appearance whitelist, never settings.
        val viewModel = main("viewmodels/BackupRestoreViewModel.kt")
        val whitelist = viewModel.substringAfter("private val EQ_APPEARANCE_PREFS = listOf(").substringBefore(")")
        assertTrue(whitelist.contains("\"nanosonic_eq_profiles\""))
        assertTrue("the screen size the texts name", whitelist.contains("\"echomusic_settings\""))
        assertFalse(viewModel.substringAfter("object LibraryBackupZip {").substringBefore("fun restore(").contains("ZipEntry(SETTINGS_FILENAME"))
    }
}

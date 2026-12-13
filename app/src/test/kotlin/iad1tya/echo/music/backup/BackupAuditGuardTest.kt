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
}

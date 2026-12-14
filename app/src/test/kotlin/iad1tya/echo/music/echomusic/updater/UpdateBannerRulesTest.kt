package iad1tya.echo.music.echomusic.updater

import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.Download
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.FileCheck
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.Phase
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.RunState
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-14 («que se actualice estilo Levyra … y que deje posponer las actualizaciones»): the floating update card's
 * rules — «Posponer» for one day unless a newer release appears, the card's phase from the shared WorkManager run, the
 * «Novedades» sheet only after an update, and the pre-update copy's names.
 */
class UpdateBannerRulesTest {
    private val day = UpdateBannerRules.POSTPONE_MS
    private val at = 1_800_000_000_000L

    @Test
    fun `postponing hides the same release for a day, then it shows again`() {
        assertEquals("one day, the owner's choice", 24L * 60 * 60 * 1000, day)
        assertTrue(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", at, at))
        assertTrue(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", at, at + day - 1))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", at, at + day))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", at, at + 3 * day))
    }

    @Test
    fun `a strictly newer release shows at once, even inside the day`() {
        assertFalse(UpdateBannerRules.isPostponed("v2.0.73", "v2.0.72", at, at + 1))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72-beta20", "v2.0.72-beta19", at, at + 1))
        assertFalse("the stable outranks its own beta", UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72-beta19", at, at + 1))
        // The same release written differently is the same release.
        assertTrue(UpdateBannerRules.isPostponed("v2.0.72", "2.0.72", at, at + 1))
    }

    @Test
    fun `nothing postponed, or a clock set back, never hides the card`() {
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", "", at, at))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", null, at, at))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", 0L, at))
        assertFalse(UpdateBannerRules.isPostponed("v2.0.72", "v2.0.72", at, at - 1))
    }

    @Test
    fun `WorkManager states map to the card's download`() {
        assertEquals(RunState.RUNNING, UpdateBannerRules.runStateOf("RUNNING"))
        assertEquals(null, UpdateBannerRules.runStateOf("SOMETHING_NEW"))
        // Every state WorkManager has is known here.
        for (name in listOf("ENQUEUED", "RUNNING", "SUCCEEDED", "FAILED", "BLOCKED", "CANCELLED")) {
            assertTrue(name, UpdateBannerRules.runStateOf(name) != null)
        }
        assertEquals("no run for this release", Download.None, UpdateBannerRules.downloadOf(null, 0f, null, null))
        assertEquals(Download.None, UpdateBannerRules.downloadOf(RunState.CANCELLED, 0.4f, null, null))
        assertEquals(Download.Waiting, UpdateBannerRules.downloadOf(RunState.ENQUEUED, 0f, null, null))
        assertEquals(Download.Waiting, UpdateBannerRules.downloadOf(RunState.BLOCKED, 0f, null, null))
        assertEquals(Download.Running(0.37f), UpdateBannerRules.downloadOf(RunState.RUNNING, 0.37f, null, null))
        assertEquals(Download.Running(1f), UpdateBannerRules.downloadOf(RunState.RUNNING, 1.4f, null, null))
        assertEquals(Download.Done("/x/a.apk"), UpdateBannerRules.downloadOf(RunState.SUCCEEDED, 1f, "/x/a.apk", null))
        assertEquals("a finished run with no file is not ready", Download.None, UpdateBannerRules.downloadOf(RunState.SUCCEEDED, 1f, null, null))
        assertEquals(Download.Failed(signature = true), UpdateBannerRules.downloadOf(RunState.FAILED, 0f, null, "signature"))
        assertEquals(Download.Failed(signature = false), UpdateBannerRules.downloadOf(RunState.FAILED, 0f, null, null))
    }

    @Test
    fun `phases follow the download, the file check and the install step`() {
        assertEquals(Phase.AVAILABLE, UpdateBannerRules.phaseOf(Download.None, FileCheck.PENDING, Step.NONE))
        assertEquals(Phase.WAITING, UpdateBannerRules.phaseOf(Download.Waiting, FileCheck.PENDING, Step.NONE))
        assertEquals(Phase.DOWNLOADING, UpdateBannerRules.phaseOf(Download.Running(0.5f), FileCheck.PENDING, Step.NONE))
        val done = Download.Done("/x/a.apk")
        assertEquals("still being checked", Phase.DOWNLOADING, UpdateBannerRules.phaseOf(done, FileCheck.PENDING, Step.NONE))
        assertEquals(Phase.READY, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.NONE))
        assertEquals(Phase.FAILED_DOWNLOAD, UpdateBannerRules.phaseOf(done, FileCheck.WRONG_VERSION, Step.NONE))
        assertEquals(Phase.FAILED_SIGNATURE, UpdateBannerRules.phaseOf(done, FileCheck.SIGNATURE, Step.NONE))
        assertEquals(Phase.PERMISSION, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.PERMISSION))
        assertEquals(Phase.BACKING_UP, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.BACKING_UP))
        assertEquals(Phase.BACKUP_FAILED, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.BACKUP_FAILED))
        assertEquals(Phase.INSTALLING, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.INSTALLING))
        assertEquals(Phase.FAILED_BLOCKED, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.BLOCKED))
        assertEquals("an install step never applies to a file that failed its check", Phase.FAILED_SIGNATURE, UpdateBannerRules.phaseOf(done, FileCheck.SIGNATURE, Step.INSTALLING))
        assertEquals(Phase.FAILED_SIGNATURE, UpdateBannerRules.phaseOf(Download.Failed(true), FileCheck.PENDING, Step.NONE))
        assertEquals(Phase.FAILED_DOWNLOAD, UpdateBannerRules.phaseOf(Download.Failed(false), FileCheck.PENDING, Step.NONE))
    }

    @Test
    fun `downloaded bytes for the progress line`() {
        assertEquals(50L, UpdateBannerRules.downloadedBytes(0.5f, 100L))
        assertEquals(0L, UpdateBannerRules.downloadedBytes(0.5f, 0L))
        assertEquals(100L, UpdateBannerRules.downloadedBytes(2f, 100L))
    }

    @Test
    fun `the Novedades sheet only after an update, never on a fresh install`() {
        assertTrue(UpdateBannerRules.whatsNewDue(lastOpenedVersionCode = 1178, currentVersionCode = 1179))
        assertTrue(UpdateBannerRules.whatsNewDue(955, 1179))
        assertFalse("fresh install", UpdateBannerRules.whatsNewDue(-1, 1179))
        assertFalse(UpdateBannerRules.whatsNewDue(0, 1179))
        assertFalse("same build", UpdateBannerRules.whatsNewDue(1179, 1179))
        assertFalse("an older build over a newer key", UpdateBannerRules.whatsNewDue(1180, 1179))
    }

    @Test
    fun `note lines drop markdown, blanks and repeats`() {
        val lines = UpdateBannerRules.noteLines(
            listOf("1. **Letras correctas:** solo la de la canción.", "", "  ", "- `Cola` [inteligente](https://x)", "1. **Letras correctas:** solo la de la canción.", "---"),
        )
        assertEquals(listOf("1. Letras correctas: solo la de la canción.", "Cola inteligente"), lines)
        assertEquals(12, UpdateBannerRules.noteLines((1..30).map { "item $it" }).size)
    }

    @Test
    fun `only the newest pre-update copy is kept, never another file`() {
        val name = UpdateBannerRules.backupFileName("20261214120000")
        assertEquals("Aura_antes_de_actualizar_20261214120000.backup", name)
        assertTrue(UpdateBannerRules.isPreUpdateBackup(name))
        assertTrue(UpdateBannerRules.isPreUpdateBackup("Aura_antes_de_actualizar_20261214120000 (1).backup"))
        assertFalse("the automatic copies are not ours", UpdateBannerRules.isPreUpdateBackup("Aura_auto_20261214120000.backup"))
        val folder = listOf(name, "Aura_antes_de_actualizar_20261201000000.backup", "Aura_auto_20261214120000.backup", "mine.zip")
        assertEquals(listOf("Aura_antes_de_actualizar_20261201000000.backup"), UpdateBannerRules.backupsToDelete(folder, keep = name))
    }

    @Test
    fun `the signature failure marker is the worker's`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .first { java.io.File(it, "settings.gradle.kts").isFile }
        val worker = java.io.File(root, "app/src/main/kotlin/com/music/echo/echomusic/updater/downloadmanager/UpdateDownloadWorker.kt").readText()
        assertTrue(worker.contains("const val FAILURE_SIGNATURE = \"${UpdateBannerRules.SIGNATURE_FAILURE}\""))
        assertTrue(worker.contains("\"file_path\" to apk.absolutePath"))
        assertTrue(worker.contains("setProgress(workDataOf(\"progress\" to progress / 100f))"))
    }
}

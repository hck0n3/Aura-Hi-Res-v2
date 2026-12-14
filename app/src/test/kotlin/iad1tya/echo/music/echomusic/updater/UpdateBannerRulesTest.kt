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
        // Row 1244 review: an unanswered session offers «Instalar» again instead of «Instalando…» forever.
        assertEquals(Phase.INSTALL_STALLED, UpdateBannerRules.phaseOf(done, FileCheck.OK, Step.STALLED))
        assertTrue("a short, one-off wait", UpdateBannerRules.INSTALL_STALL_MS in 1_000L..10_000L)
        assertEquals("an install step never applies to a file that failed its check", Phase.FAILED_SIGNATURE, UpdateBannerRules.phaseOf(done, FileCheck.SIGNATURE, Step.INSTALLING))
        assertEquals(Phase.FAILED_SIGNATURE, UpdateBannerRules.phaseOf(Download.Failed(true), FileCheck.PENDING, Step.NONE))
        assertEquals(Phase.FAILED_DOWNLOAD, UpdateBannerRules.phaseOf(Download.Failed(false), FileCheck.PENDING, Step.NONE))
    }

    @Test
    fun `a session is stalled only while it waits for the user, never while it installs`() {
        assertTrue(UpdateBannerRules.installStalled(awaitingUser = true, sessionMoved = false, progress = 0.8f))
        assertFalse("no confirmation was asked: a silent install in progress", UpdateBannerRules.installStalled(false, false, 0.8f))
        // Sixth review: Android 12/12L parses BEFORE sending the session to the user, so a session waiting there reads 0.9;
        // only the movement Android reports after a confirmation tells it is installing.
        assertTrue("Android 12: waiting at 0.9", UpdateBannerRules.installStalled(true, false, 0.9f))
        assertFalse("confirmed: its progress was published again", UpdateBannerRules.installStalled(true, true, 0.9f))
        assertFalse("confirmed: the session turned active", UpdateBannerRules.installStalled(true, true, 0.8f))
        assertFalse("the session is gone (installed or answered)", UpdateBannerRules.installStalled(true, false, null))
        assertTrue(UpdateBannerRules.installing(0.85f))
        assertFalse(UpdateBannerRules.installing(0.8f))
        // Answers only count for the session the card waits for (the ABORTED of an abandoned one is ignored).
        assertTrue(UpdateBannerRules.resultApplies(resultSessionId = 42, currentSessionId = 42))
        assertFalse(UpdateBannerRules.resultApplies(41, 42))
        assertFalse("no session pending", UpdateBannerRules.resultApplies(42, -1))
        // Only a session that waits may be abandoned; one the system is installing never (fourth review).
        assertTrue(UpdateBannerRules.mayAbandon(active = false, progress = 0.8f))
        assertFalse(UpdateBannerRules.mayAbandon(active = true, progress = 0.8f))
        assertFalse(UpdateBannerRules.mayAbandon(active = false, progress = 0.9f))
        // Fifth review: never committed (Aura died while writing it: still active, progress 0) — an orphan, abandonable.
        assertTrue(UpdateBannerRules.mayAbandon(active = true, progress = 0f))
        assertTrue(UpdateBannerRules.mayAbandon(active = true, progress = 0.5f))
        // Sixth review: on Android 12/12L a session waiting for the user is (inactive, 0.9), like a confirmed one on 12–13.
        // The card's own knowledge (Android asked to confirm it, nothing moved since) or a stale mark lets it go there...
        assertTrue(UpdateBannerRules.mayAbandon(active = false, progress = 0.9f, waitingForUser = true, waitsParsed = true))
        assertTrue(UpdateBannerRules.mayAbandon(active = false, progress = 0.9f, stale = true, waitsParsed = true))
        assertFalse("12: fresh and not known to wait", UpdateBannerRules.mayAbandon(false, 0.9f, waitsParsed = true))
        // ...seventh review: but never an ACTIVE session (confirmed on Android 14), however old or «waiting» it looks.
        assertFalse("14: confirmed, active again", UpdateBannerRules.mayAbandon(active = true, progress = 0.8f, waitingForUser = true, stale = true))
        assertFalse(UpdateBannerRules.mayAbandon(active = true, progress = 0.9f, waitingForUser = true, stale = true, waitsParsed = true))
        // Age alone never frees one past the point where Android waits for the user (0.9 = confirmed on 10–11 and 13–14).
        assertFalse("13: confirmed, inactive at 0.9", UpdateBannerRules.mayAbandon(active = false, progress = 0.9f, stale = true, waitsParsed = false))
        assertFalse("12: past its wait point", UpdateBannerRules.mayAbandon(active = false, progress = 0.95f, stale = true, waitsParsed = true))
        // Eighth review: what the card knows of THIS session (Android asked to confirm it, no movement since) frees it on any
        // version and at any progress — a version that waits after parsing like 12 (15/16 not read) never dead-ends. A
        // confirmed session shows movement, so the card never calls it waiting (waitingSession = -1): protected as above.
        assertTrue("15/16: waits at 0.9 like 12", UpdateBannerRules.mayAbandon(active = false, progress = 0.9f, waitingForUser = true, waitsParsed = false))
        assertTrue(UpdateBannerRules.mayAbandon(active = false, progress = 0.95f, waitingForUser = true, waitsParsed = true))
        assertFalse("not known to wait: protected", UpdateBannerRules.mayAbandon(active = false, progress = 0.9f, waitingForUser = false, waitsParsed = false))
    }

    @Test
    fun `a session is stale by build, boot or monotonic age, never by the wall clock`() {
        val hour = 60L * 60L * 1000L
        val now = UpdateBannerRules.SessionMark(versionCode = 1000, boot = 7, elapsedMs = 5 * hour)
        fun stale(mark: UpdateBannerRules.SessionMark?, createdAgo: Long? = null) = UpdateBannerRules.sessionStale(mark, now, createdAgo, hour)
        assertFalse("same build, same boot, 59 min", stale(UpdateBannerRules.SessionMark(1000, 7, 5 * hour - (hour - 60_000L))))
        assertTrue("same build, same boot, 1 h", stale(UpdateBannerRules.SessionMark(1000, 7, 4 * hour)))
        assertTrue("committed by an older build: predates this install", stale(UpdateBannerRules.SessionMark(999, 7, 5 * hour - 1)))
        assertFalse("a newer build's mark (downgrade) is not «older»", stale(UpdateBannerRules.SessionMark(1001, 7, 5 * hour - 1)))
        assertTrue("another boot: no install carries on across a reboot", stale(UpdateBannerRules.SessionMark(1000, 6, 5 * hour - 1)))
        // Boot count unknown: the monotonic clock alone — lower than at the commit means a reboot; otherwise it can only
        // under-count (protects longer, never less).
        assertTrue(stale(UpdateBannerRules.SessionMark(1000, -1, 6 * hour)))
        assertFalse(stale(UpdateBannerRules.SessionMark(1000, -1, 5 * hour - 1)))
        // No mark (data cleared, or an earlier build's mark without these fields): only Android's creation time.
        assertFalse(stale(null))
        assertFalse(stale(null, createdAgo = hour - 1))
        assertTrue(stale(null, createdAgo = hour))
        assertFalse("a clock set back", stale(null, createdAgo = -5_000L))
        assertTrue(stale(UpdateBannerRules.SessionMark(0, -1, 0L), createdAgo = hour))
    }

    @Test
    fun `only movement after the confirm answer counts, never Android 12's earlier 0,9 delivered late`() {
        // 10–11, 13–14: nothing parsed before asking; the confirmed pass publishes 0.9 once.
        assertFalse(UpdateBannerRules.sessionMovedAfterConfirm(installingPublishes = 0, parsedAtPending = false, reactivated = false))
        assertTrue(UpdateBannerRules.sessionMovedAfterConfirm(1, parsedAtPending = false, reactivated = false))
        // 12/12L: the first pass already published 0.9 — before the answer, or (race) after it: it never counts.
        assertFalse("first 0.9, early or late", UpdateBannerRules.sessionMovedAfterConfirm(1, parsedAtPending = true, reactivated = false))
        assertTrue("the confirmed pass publishes it again", UpdateBannerRules.sessionMovedAfterConfirm(2, parsedAtPending = true, reactivated = false))
        // 14: active again after going inactive.
        assertTrue(UpdateBannerRules.sessionMovedAfterConfirm(0, parsedAtPending = false, reactivated = true))
    }

    @Test
    fun `the system installer opens on a failure only with the card on screen and Aura in front`() {
        assertTrue(UpdateBannerRules.openInstallerOnFailure(cardVisible = true, resumed = true))
        assertFalse("postponed or hidden", UpdateBannerRules.openInstallerOnFailure(cardVisible = false, resumed = true))
        assertFalse("Aura in the background (Android 8–9: over another app)", UpdateBannerRules.openInstallerOnFailure(cardVisible = true, resumed = false))
    }

    @Test
    fun `with a shrunk library no earlier pre-update copy is ever deleted, whatever its content looks like`() {
        // Eighth review (row 1176): no guess about a file's content (a cloud provider reporting size 0, a stream with no size,
        // a copy that may be cut) can delete a copy — only its name and the library's size decide.
        val keep = "Aura_antes_de_actualizar_20261214120000.backup"
        val maybeCut = "Aura_antes_de_actualizar_20261213120000.backup"
        val good = "Aura_antes_de_actualizar_20261201000000.backup"
        val partial = UpdateBannerRules.partialBackupName("Aura_antes_de_actualizar_20261212000000.backup")
        val folder = listOf(keep, maybeCut, good, partial, "mine.zip")
        // Ninth review: shrunk deletes NOTHING, not even a `.part` — it may be the newest complete copy (Android closed Aura
        // while it was being renamed or copied to its final name, next to a cut file with the final name).
        assertEquals("shrunk: nothing goes", emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = keep, shrunk = true))
        val killedMidCopy = listOf("Aura_antes_de_actualizar_20261210000000.backup", "Aura_antes_de_actualizar_20261210000000.backup.part")
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(killedMidCopy, keep = "Aura_antes_de_actualizar_20261214000000.backup", shrunk = true))
        assertEquals("not shrunk: every earlier copy goes after a good one", listOf(maybeCut, good, partial), UpdateBannerRules.backupsToDelete(folder, keep = keep))
        assertFalse("never the new copy", keep in UpdateBannerRules.backupsToDelete(folder, keep = keep))
        assertFalse("never another file", "mine.zip" in UpdateBannerRules.backupsToDelete(folder, keep = keep))
    }

    @Test
    fun `rotation after a copy - verified, unverified, shrunk with and without the last full copy`() {
        val b = (1..4).map { UpdateBannerRules.backupFileName("2026120${it}120000") }
        val p = b.map(UpdateBannerRules::partialBackupName)
        val folder = listOf(b[0], b[1], p[1], b[2], p[3], "mine.zip")
        // Verified, not shrunk: every older copy and part goes.
        assertEquals(listOf(b[0], b[1], p[1], p[3]), UpdateBannerRules.backupsToDelete(folder, keep = b[2]))
        // Unverified (or failed), eleventh review: the newest three stamps stay (a copy with its part), older ones go...
        assertEquals(listOf(b[0]), UpdateBannerRules.backupsToDelete(folder, keep = b[2], verified = false, alsoKeep = setOf(p[3])))
        // ...but never the last full copy, nor anything newer than it.
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = b[2], verified = false, anchor = b[0], alsoKeep = setOf(p[3])))
        assertEquals(listOf(b[0]), UpdateBannerRules.backupsToDelete(folder, keep = b[2], verified = false, anchor = b[1], alsoKeep = setOf(p[3])))
        // Shrunk with the last full copy known (row 1176): it stays, and so does everything newer than it — a later copy or
        // part may hold a bigger library that was never verified; only older files go...
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = b[2], shrunk = true, anchor = b[0]))
        assertEquals(listOf(b[0]), UpdateBannerRules.backupsToDelete(folder, keep = b[2], shrunk = true, anchor = b[1]))
        // ...plus, after a verified copy, the previous verified copy of the shrunk library (one copy, not one per update).
        assertEquals(listOf(b[1]), UpdateBannerRules.backupsToDelete(folder, keep = b[2], shrunk = true, anchor = b[0], previousShrunk = b[1]))
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = b[2], shrunk = true, verified = false, anchor = b[0], previousShrunk = b[1], alsoKeep = setOf(p[3])))
        // Shrunk with none known: nothing at all.
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = b[2], shrunk = true))
        // Shrunk with a last full copy this folder does not hold (another folder chosen since, or deleted): nothing either.
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder - b[0], keep = b[2], shrunk = true, anchor = b[0]))
        // Not shrunk: the anchor is no reason to keep anything.
        assertTrue(b[0] in UpdateBannerRules.backupsToDelete(folder, keep = b[2], anchor = b[0]))
    }

    @Test
    fun `the install's own system UI starts only with the card in front, and a fresh copy is reused for the same release`() {
        assertTrue(UpdateBannerRules.cardInFront(cardVisible = true, resumed = true))
        assertFalse("the player or another screen over the card", UpdateBannerRules.cardInFront(cardVisible = false, resumed = true))
        assertFalse("another app in front", UpdateBannerRules.cardInFront(cardVisible = true, resumed = false))
        val at = 1_000_000L
        assertTrue(UpdateBannerRules.reuseBackup(backupDoneFor = "v2.0.70", version = "v2.0.70", doneAtMs = at, nowMs = at + 60_000L))
        assertFalse(UpdateBannerRules.reuseBackup("v2.0.69", "v2.0.70", at, at + 60_000L))
        assertFalse(UpdateBannerRules.reuseBackup(null, "v2.0.70", at, at + 60_000L))
        // Eleventh review: only for a few minutes — hours later the library is copied as it is then.
        assertTrue(UpdateBannerRules.reuseBackup("v2.0.70", "v2.0.70", at, at + UpdateBannerRules.REUSE_WINDOW_MS))
        assertFalse(UpdateBannerRules.reuseBackup("v2.0.70", "v2.0.70", at, at + UpdateBannerRules.REUSE_WINDOW_MS + 1))
        assertFalse("a clock that went back (another boot)", UpdateBannerRules.reuseBackup("v2.0.70", "v2.0.70", at, at - 1))
    }

    @Test
    fun `a finished part goes only once its byte copy is verified by size`() {
        assertEquals(UpdateBannerRules.CopyCheck.VERIFIED, UpdateBannerRules.copyCheck(written = 4096L, sourceSize = 4096L))
        assertEquals("cut or wrong size: the target goes, the part stays", UpdateBannerRules.CopyCheck.FAILED, UpdateBannerRules.copyCheck(1000L, 4096L))
        assertEquals("nothing written (or the copy threw)", UpdateBannerRules.CopyCheck.FAILED, UpdateBannerRules.copyCheck(-1L, 4096L))
        assertEquals(UpdateBannerRules.CopyCheck.FAILED, UpdateBannerRules.copyCheck(0L, 0L))
        assertEquals("no size to compare: the part stays", UpdateBannerRules.CopyCheck.UNVERIFIED, UpdateBannerRules.copyCheck(4096L, 0L))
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
    fun `the owed Novedades survive an offline start and are dropped for another build`() {
        assertTrue(UpdateBannerRules.whatsNewShow(pendingCode = 1179, currentVersionCode = 1179))
        assertFalse("nothing owed", UpdateBannerRules.whatsNewShow(0, 1179))
        assertFalse("owed for an older build", UpdateBannerRules.whatsNewShow(1178, 1179))
        assertTrue("a newer build was installed meanwhile", UpdateBannerRules.whatsNewStale(1178, 1179))
        assertTrue("a downgrade", UpdateBannerRules.whatsNewStale(1180, 1179))
        assertFalse(UpdateBannerRules.whatsNewStale(1179, 1179))
        assertFalse(UpdateBannerRules.whatsNewStale(0, 1179))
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
        // Row 1176: a library under half its last copied size deletes no earlier copy.
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder, keep = name, shrunk = true))
        // Sixth review: a copy is written under a temporary name, and nothing else ending in .part is ever ours. Ninth review:
        // a `.part` left behind may be complete, so it goes only after a good copy with a library that did not shrink.
        val partial = UpdateBannerRules.partialBackupName("Aura_antes_de_actualizar_20261210000000.backup")
        assertEquals("Aura_antes_de_actualizar_20261210000000.backup.part", partial)
        assertTrue(UpdateBannerRules.isPartialBackup(partial))
        assertFalse("a finished copy is not partial", UpdateBannerRules.isPreUpdateBackup(partial))
        assertFalse(UpdateBannerRules.isPartialBackup("mine.part"))
        assertEquals(emptyList<String>(), UpdateBannerRules.backupsToDelete(folder + partial + "mine.part", keep = name, shrunk = true))
        assertEquals(listOf("Aura_antes_de_actualizar_20261201000000.backup", partial), UpdateBannerRules.backupsToDelete(folder + partial + "mine.part", keep = name))
        assertTrue(UpdateBannerRules.libraryShrunk(librarySize = 40, lastFullSize = 100))
        assertFalse(UpdateBannerRules.libraryShrunk(60, 100))
        assertFalse("no reference yet", UpdateBannerRules.libraryShrunk(1, 0))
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

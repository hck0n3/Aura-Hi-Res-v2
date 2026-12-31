package iad1tya.echo.music.echomusic.updater

/**
 * Pure rules of the floating update card and of the «Novedades» sheet shown after an update (owner 2026-12-14: «que se
 * actualice estilo Levyra … y que deje posponer las actualizaciones»). No Android here, so every decision is unit-tested.
 */
object UpdateBannerRules {

    /** «Posponer» hides the card for one day (owner's choice). */
    const val POSTPONE_MS = 24L * 60L * 60L * 1000L

    /**
     * Is the card for [offeredTag] hidden by a «Posponer»? Only while the postponed release is the same one (or a newer one
     * was not published since) and less than a day has passed. A STRICTLY newer release shows at once. A clock set back
     * before the postponement (negative elapsed time) does not keep the card hidden.
     */
    fun isPostponed(offeredTag: String, postponedTag: String?, postponedAtMs: Long, nowMs: Long): Boolean {
        if (postponedTag.isNullOrBlank() || postponedAtMs <= 0L) return false
        if (UpdateApkFiles.isNewerRelease(offeredTag, postponedTag)) return false
        return nowMs - postponedAtMs in 0L until POSTPONE_MS
    }

    /** WorkManager's states of the download run, by name (WorkInfo.State), so these rules need no Android. */
    enum class RunState { ENQUEUED, RUNNING, SUCCEEDED, FAILED, BLOCKED, CANCELLED }

    fun runStateOf(name: String): RunState? = RunState.entries.firstOrNull { it.name == name }

    /** What the card shows for the download of the offered release. */
    sealed interface Download {
        /** No run for this release, or a cancelled one: the card offers «Actualizar». */
        data object None : Download
        /** Queued or retrying (no network yet, or a backoff after a failed attempt). */
        data object Waiting : Download
        data class Running(val fraction: Float) : Download
        data class Done(val filePath: String) : Download
        data class Failed(val signature: Boolean) : Download
    }

    /**
     * Maps the run of the offered release to the card. [state] null = WorkManager has no run with this release's tag (the
     * caller filters by [UpdateApkFiles.versionTag], rows 121/452). A finished run with no file path is not «ready».
     */
    fun downloadOf(state: RunState?, progress: Float, filePath: String?, failure: String?): Download = when (state) {
        null, RunState.CANCELLED -> Download.None
        RunState.ENQUEUED, RunState.BLOCKED -> Download.Waiting
        RunState.RUNNING -> Download.Running(progress.coerceIn(0f, 1f))
        RunState.SUCCEEDED -> if (filePath.isNullOrBlank()) Download.None else Download.Done(filePath)
        RunState.FAILED -> Download.Failed(signature = failure == SIGNATURE_FAILURE)
    }

    /** The finished file, checked with ApkVersionInspector.installGate: pending, installable, not this release, not ours. */
    enum class FileCheck { PENDING, OK, WRONG_VERSION, SIGNATURE }

    /** Where the card's own install flow is, once the file is installable. */
    enum class Step { NONE, PERMISSION, BACKING_UP, BACKUP_FAILED, INSTALLING, STALLED, BLOCKED }

    /** What the card shows: Disponible → Descargando → Lista → (Permiso) → Copia → Instalando, or an error. */
    enum class Phase {
        AVAILABLE, WAITING, DOWNLOADING, READY, PERMISSION, BACKING_UP, BACKUP_FAILED, INSTALLING, INSTALL_STALLED,
        FAILED_DOWNLOAD, FAILED_SIGNATURE, FAILED_BLOCKED,
    }

    /** The install steps only apply to a file that passed the check; a file still being checked reads as the end of the download. */
    fun phaseOf(download: Download, check: FileCheck, step: Step): Phase = when (download) {
        Download.None -> Phase.AVAILABLE
        Download.Waiting -> Phase.WAITING
        is Download.Running -> Phase.DOWNLOADING
        is Download.Failed -> if (download.signature) Phase.FAILED_SIGNATURE else Phase.FAILED_DOWNLOAD
        is Download.Done -> when (check) {
            FileCheck.PENDING -> Phase.DOWNLOADING
            FileCheck.WRONG_VERSION -> Phase.FAILED_DOWNLOAD
            FileCheck.SIGNATURE -> Phase.FAILED_SIGNATURE
            FileCheck.OK -> when (step) {
                Step.NONE -> Phase.READY
                Step.PERMISSION -> Phase.PERMISSION
                Step.BACKING_UP -> Phase.BACKING_UP
                Step.BACKUP_FAILED -> Phase.BACKUP_FAILED
                Step.INSTALLING -> Phase.INSTALLING
                Step.STALLED -> Phase.INSTALL_STALLED
                Step.BLOCKED -> Phase.FAILED_BLOCKED
            }
        }
    }

    /** TV: the phases that ask something, or are installing, hold the remote; a download goes on while the user uses the page. */
    fun takesRemote(phase: Phase): Boolean = phase != Phase.WAITING && phase != Phase.DOWNLOADING

    /** TV: a key pressed this soon after the card took the remote was aimed at the page. */
    fun keyMeantForPage(openedAt: Long, now: Long): Boolean = now - openedAt < 600L

    /** Same value as UpdateDownloadWorker.FAILURE_SIGNATURE (pinned by UpdateBannerRulesTest). */
    const val SIGNATURE_FAILURE = "signature"

    /** Bytes downloaded so far, for «12,3 de 46,0 MB»; 0 when the size is unknown. */
    fun downloadedBytes(fraction: Float, totalBytes: Long): Long =
        if (totalBytes <= 0L) 0L else (totalBytes * fraction.coerceIn(0f, 1f).toDouble()).toLong()

    /**
     * Row 1244 (review): back in Aura while the card still says «Instalando…» and no answer came (the system's confirmation
     * left with Home, or never opened because Aura was in the background): after this wait the card looks at the session once
     * ([installStalled]). One delay per return to the app, never a poll; long enough for a confirmed install to show progress.
     */
    const val INSTALL_STALL_MS = 8_000L

    /**
     * Android's session progress (AOSP PackageInstallerSession.computeProgressLocked, Android 10–14): the client's part is
     * 0.8 (the commit sets it), parsing the APK adds 0.1 (mInternalProgress 0.5 × 0.2). So 0.9 = parsed, and parsing runs
     * when the system installs — on Android 12/12L also BEFORE it may ask the user to confirm (sixth review, see [mayAbandon]).
     */
    private const val SESSION_WRITTEN = 0.8f

    fun installing(progress: Float): Boolean = progress > SESSION_WRITTEN + 0.01f

    /**
     * Row 1244: «La instalación no terminó» only when Android asked the user to confirm ([awaitingUser]), the session did
     * not move on since ([sessionMoved]) and it still exists ([progress] null = gone: installed, or finished with an answer
     * of its own). Sixth review: the progress LEVEL no longer decides — on Android 12/12L a session waiting for the user is
     * already at 0.9 (parsed before the silent-update throttle sends it to the user). What tells a confirmed session is the
     * movement Android reports after the confirmation: on 10–14 the install pass parses again and publishes its progress
     * (computeProgressLocked(forcePublish = true)), and on 14 the session also turns active again.
     */
    fun installStalled(awaitingUser: Boolean, sessionMoved: Boolean, progress: Float?): Boolean =
        awaitingUser && !sessionMoved && progress != null

    /**
     * Whether one of Aura's own sessions may be abandoned (a new «Instalar», «Posponer»). Abandoning one the system is
     * installing could break the install the user just confirmed (fourth review), so by its state alone a session is
     * protected once it was committed and is moving: past 0.8 (parsed: installing; AOSP 10–14 read), or active at 0.8
     * (committed and not yet sent to the user; on Android 14 also confirmed, which reactivates it). On Android 12–13 a
     * confirmed session stays INACTIVE and is protected only by reaching 0.9.
     * Below 0.8 it was never committed: an orphan left by a process that died while writing, still «active» because only
     * close() deactivates it (fifth review) — abandonable. Waiting for the user is (inactive, 0.8) on 10–11 and 13–14, but
     * (inactive, 0.9) on Android 12/12L ([waitsParsed]), the same state as a confirmed install there (sixth review).
     * Two things settle that, and neither ever touches an ACTIVE session (seventh review: active at 0.8 is a confirmed
     * one on Android 14; Android deactivates every session it sends to the user):
     * - [waitingForUser]: the card got Android's «confirm» answer for THIS session and saw no movement since
     *   ([sessionMovedAfterConfirm]) — on ANY version and at any progress (eighth review: a version that, like 12, waits
     *   after parsing — 15/16 are not read — must not loop between «Android tiene pendiente…» and «Instalar»); a confirmed
     *   session shows movement (10–14: the parsed progress published again; 14: active again) and stays protected; on
     *   11–12 an abandon after the confirmed install was handed over is ignored by the system anyway («Ignoring abandon
     *   after commit relinquished control»). Widening [waitsParsed] to every API ≥ 31 instead would free confirmed
     *   sessions on 13–14, where (inactive, 0.9) means confirmed;
     * - [stale] ([sessionStale]): the session predates this build, or was committed in an earlier boot, or longer ago than
     *   the system's longest verifier wait — and only while it is still at the point where Android waits for the user
     *   (0.9 on 12/12L, 0.8 elsewhere): nothing the card knew says it waits, so a session past that point is a confirmed one.
     */
    fun mayAbandon(
        active: Boolean,
        progress: Float,
        waitingForUser: Boolean = false,
        stale: Boolean = false,
        waitsParsed: Boolean = false,
    ): Boolean {
        if (!(installing(progress) || (active && progress >= COMMITTED))) return true
        if (active) return false
        if (waitingForUser) return true
        return stale && progress <= (if (waitsParsed) PARSED else SESSION_WRITTEN) + 0.01f
    }

    /** The session progress once committed (the client's part, 0.8, complete). */
    private const val COMMITTED = SESSION_WRITTEN - 0.01f

    /** The session progress once the system parsed the APK (0.8 + 0.5 × 0.2). */
    private const val PARSED = 0.9f

    /** Where and when Aura committed a session: its own build, the device's boot count and the time since that boot. */
    data class SessionMark(val versionCode: Int, val boot: Int, val elapsedMs: Long)

    /**
     * Seventh review of row 1244: a session that is no install in progress, measured without the wall clock (a clock moved
     * forward must not age a session, one moved back must not keep it forever). [mark] null = Aura has no mark for that
     * session (data cleared, or committed by a build before this rule): then only its creation time ([createdAgoMs],
     * Android's own SessionInfo.getCreatedMillis) can tell. A session from an OLDER build than [now] predates the current
     * package install; one from another boot was not carried on by anything (an install in progress lives in the
     * system's memory, the session file outlives it); otherwise its age since the commit on the device's monotonic clock.
     * An unknown boot count (-1) falls back on that clock alone: lower now than at the commit = a reboot happened, and
     * after a reboot it can only UNDER-count, which protects the session a little longer, never less.
     */
    fun sessionStale(mark: SessionMark?, now: SessionMark, createdAgoMs: Long?, staleAfterMs: Long): Boolean {
        if (mark != null && mark.versionCode in 1 until now.versionCode) return true
        if (mark == null || mark.elapsedMs <= 0L) return createdAgoMs != null && createdAgoMs >= staleAfterMs
        if (mark.boot >= 0 && now.boot >= 0 && mark.boot != now.boot) return true
        if (now.elapsedMs < mark.elapsedMs) return true
        return now.elapsedMs - mark.elapsedMs >= staleAfterMs
    }

    /**
     * Seventh review of row 1244: did the session move on after Android asked the user to confirm it? Android publishes the
     * parsed progress (0.9) once per install pass (computeProgressLocked(forcePublish = true)); on Android 12/12L the first
     * pass already parsed BEFORE asking ([parsedAtPending], read from the system when the «confirm» answer arrived), so
     * that first 0.9 can reach Aura after the answer and must not count. A confirmation shows as one more 0.9 than were
     * due before the answer, or (Android 14) as the session turning active again after it went inactive ([reactivated]).
     */
    fun sessionMovedAfterConfirm(installingPublishes: Int, parsedAtPending: Boolean, reactivated: Boolean): Boolean =
        reactivated || installingPublishes > (if (parsedAtPending) 1 else 0)

    /**
     * A session's answer that would open the system installer screen (any failure but «closed» or «blocked») only does so
     * while the card is on screen (sixth review) and Aura is in front (seventh review: on Android 8–9 a failure in the
     * background would put the installer over another app); otherwise the card just goes back to «Instalar».
     */
    fun openInstallerOnFailure(cardVisible: Boolean, resumed: Boolean): Boolean = cardInFront(cardVisible, resumed)

    /**
     * Tenth review of row 1244: the card is on screen and Aura is in front. Nothing of the install's own system UI — the
     * session commit (Android may ask to confirm, or close Aura to install), its confirmation screen, the installer
     * fallback — starts otherwise: never over the player, another screen or another app.
     */
    fun cardInFront(cardVisible: Boolean, resumed: Boolean): Boolean = cardVisible && resumed

    /**
     * Tenth/eleventh reviews of row 1244: the next «Instalar» of [version] reuses the copy just written for it
     * ([backupDoneFor], at [doneAtMs] on the monotonic clock) instead of writing another whole ZIP (rule 7) — only within
     * [REUSE_WINDOW_MS] of it (an «Instalar» hours later must copy the library as it is then), and the caller also checks
     * that the copy is still there.
     */
    fun reuseBackup(backupDoneFor: String?, version: String, doneAtMs: Long, nowMs: Long): Boolean =
        backupDoneFor != null && backupDoneFor == version && nowMs - doneAtMs in 0L..REUSE_WINDOW_MS

    const val REUSE_WINDOW_MS = 5L * 60L * 1000L

    /** Row 1244 (third review): an answer counts only for the session the card is waiting for. */
    fun resultApplies(resultSessionId: Int, currentSessionId: Int): Boolean = currentSessionId > 0 && resultSessionId == currentSessionId

    /** The «Novedades» sheet after an update: only when the app was opened before (never a fresh install) on an older build. */
    fun whatsNewDue(lastOpenedVersionCode: Int, currentVersionCode: Int): Boolean =
        lastOpenedVersionCode > 0 && lastOpenedVersionCode < currentVersionCode

    /** The sheet is owed while the stored pending build is THIS build (it survives an offline first start). */
    fun whatsNewShow(pendingCode: Int, currentVersionCode: Int): Boolean = pendingCode > 0 && pendingCode == currentVersionCode

    /** A pending build that is not this one (a newer build was installed meanwhile, or a downgrade) is dropped. */
    fun whatsNewStale(pendingCode: Int, currentVersionCode: Int): Boolean = pendingCode > 0 && pendingCode != currentVersionCode

    /**
     * The changelog as short plain lines for the card and the sheet: markdown marks removed, blank and repeated lines dropped,
     * at most [max]. Adapted from LUC4N3X/Levyra-deepsound@5428924 (GPL-3.0-only), `levyraUpdateNoteLines`.
     */
    fun noteLines(items: List<String>, max: Int = 12): List<String> = items.asSequence()
        .map { it.trim() }
        .map { raw ->
            raw.replace(Regex("^#{1,6}\\s*"), "")
                .replace(Regex("^[-*•]+\\s*"), "")
                .replace(Regex("\\*\\*([^*]+)\\*\\*")) { it.groupValues[1] }
                .replace(Regex("`([^`]+)`")) { it.groupValues[1] }
                .replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)")) { it.groupValues[1] }
                .replace("**", "")
                .trim()
        }
        .filter { line -> line.isNotBlank() && line.any { it.isLetterOrDigit() } }
        .distinct()
        .take(max)
        .toList()

    /** Name of the copy written right before installing; sortable, never matching the automatic copies' names. */
    private const val BACKUP_PREFIX = "Aura_antes_de_actualizar_"
    private const val BACKUP_SUFFIX = ".backup"
    private val BACKUP_NAME = Regex("^Aura_antes_de_actualizar_\\d{14}(?: \\(\\d+\\))?\\.backup$")

    /**
     * [stamp] = yyyyMMddHHmmss. Twelfth review of row 1244: new names use UTC (a daylight-saving change, a trip or a fixed
     * clock no longer makes a newer copy look older); names written before in local time keep the same format and parse
     * alike. A one-time mix of both orders by up to a few hours, which is harmless: the largest copy is always kept.
     */
    fun backupFileName(stamp: String): String = BACKUP_PREFIX + stamp + BACKUP_SUFFIX

    fun isPreUpdateBackup(name: String): Boolean = BACKUP_NAME.matches(name)

    /** The yyyyMMddHHmmss stamp of a pre-update copy or its `.part` (sortable as text); null for any other name. */
    fun backupStamp(name: String): String? {
        val base = name.removeSuffix(PARTIAL_SUFFIX)
        if (!isPreUpdateBackup(base)) return null
        return base.substring(BACKUP_PREFIX.length, BACKUP_PREFIX.length + 14)
    }

    /**
     * Sixth review: the SAF and Android 8–9 copies are written under this temporary name and renamed when complete, so a
     * copy cut short (Android may close Aura in the middle of the ZIP) never looks like the newest pre-update copy.
     */
    const val PARTIAL_SUFFIX = ".part"

    fun partialBackupName(name: String): String = name + PARTIAL_SUFFIX

    /** A temporary copy left by a write that never finished (only of this name pattern). */
    fun isPartialBackup(name: String): Boolean =
        name.endsWith(PARTIAL_SUFFIX) && isPreUpdateBackup(name.removeSuffix(PARTIAL_SUFFIX))

    /** Ninth review: the byte copy of a finished `.part` to its final name, judged by what was written and the source's size. */
    enum class CopyCheck {
        /** Nothing or the wrong amount written: the target goes, the complete `.part` stays. */
        FAILED,
        /** Same size as the source reports: the `.part` may go. */
        VERIFIED,
        /** Written, but the provider reports no size to compare with: kept as the copy, and the `.part` stays too. */
        UNVERIFIED,
    }

    fun copyCheck(written: Long, sourceSize: Long): CopyCheck = when {
        written <= 0L -> CopyCheck.FAILED
        sourceSize <= 0L -> CopyCheck.UNVERIFIED
        written == sourceSize -> CopyCheck.VERIFIED
        else -> CopyCheck.FAILED
    }

    /**
     * Twelfth review of row 1244: which of Aura's pre-update files go after a write, as the «Copia automática» keeps its
     * copies ([iad1tya.echo.music.backup.AutoBackupPolicy.KEEP], row 1176) — one simple rule for the SAF folder, MediaStore
     * and Android 8–9, whatever the library did. [files]: every file in the folder with the size the folder reports for it
     * (0 = unknown); only names of this pattern are ever deleted. A copy and its `.part` (same stamp) count as one.
     * Kept:
     * - the [BACKUP_KEEP] newest stamps that have a finished copy;
     * - the LARGEST file of a stamp that has a finished copy (the copy, or the complete `.part` next to a copy cut short)
     *   with its stamp — a ZIP's size follows the library's, so the biggest library survives a shrink, a wipe, a reinstall
     *   or lost settings with no stored size; an unknown size (0) never counts. Thirteenth review: a `.part` with no copy
     *   next to it (it may be an export cut short) never takes this place from a finished copy;
     * - the [anchor] (the last full copy, if known and present), [biggest] (fourteenth review: the copy of the largest
     *   library ever copied, by song count — on a provider with no sizes the only thing that knows it), [keep] and
     *   [alsoKeep], with their stamps;
     * - at most [ORPHAN_PARTS_KEEP] `.part` files with no finished copy next to them: the largest of them first (a
     *   provider whose copies always fail leaves only those), then the newest.
     * [finished] false (the write made no finished copy): no finished copy and no `.part` with one goes — only orphan `.part`
     * files beyond those kept, so a provider whose copies always fail does not pile them up.
     */
    fun backupsToDelete(
        files: Map<String, Long>,
        keep: String,
        anchor: String? = null,
        alsoKeep: Set<String> = emptySet(),
        finished: Boolean = true,
        biggest: String? = null,
    ): List<String> {
        val ours = files.keys.filter { backupStamp(it) != null }
        val withCopy = ours.filter(::isPreUpdateBackup).map { backupStamp(it)!! }.toSet()
        val orphans = ours.filter { isPartialBackup(it) && backupStamp(it) !in withCopy }
        // Equal sizes: the newest.
        fun largestOf(names: List<String>) = names.filter { (files[it] ?: 0L) > 0L }
            .maxWithOrNull(compareBy<String>({ files.getValue(it) }, { backupStamp(it)!! + "|" + it }))
        val largestCopy = largestOf(ours - orphans.toSet())
        val largestOrphan = largestOf(orphans)
        val keptStamps = withCopy.sortedDescending().take(BACKUP_KEEP).toSet() +
            (listOfNotNull(largestCopy, anchor?.takeIf { it in files }, biggest?.takeIf { it in files }) + keep + alsoKeep).mapNotNull(::backupStamp)
        val orphansKept = (listOfNotNull(largestOrphan) + orphans.sortedByDescending { backupStamp(it)!! + "|" + it })
            .distinct().take(ORPHAN_PARTS_KEEP).toSet()
        return ours.filter { n ->
            when {
                n == keep || n in alsoKeep -> false
                n in orphans -> n !in orphansKept
                !finished -> false
                else -> backupStamp(n) !in keptStamps
            }
        }
    }

    /** How many pre-update copies stay: the same as the automatic copies (row 1176). */
    const val BACKUP_KEEP = iad1tya.echo.music.backup.AutoBackupPolicy.KEEP

    /** How many `.part` files with no finished copy next to them stay (each may be the only complete copy of its moment). */
    const val ORPHAN_PARTS_KEEP = 3

    /**
     * Row 1176's rule, the same as the automatic copies' ([iad1tya.echo.music.backup.AutoBackupPolicy.isShrunk]). Twelfth
     * review: it no longer decides any deletion ([backupsToDelete] keeps the largest copy instead); it only keeps a shrunk
     * library's copy from becoming the reference (the last full copy, [UpdateBackup]'s anchor).
     */
    fun libraryShrunk(librarySize: Int, lastFullSize: Int): Boolean =
        iad1tya.echo.music.backup.AutoBackupPolicy.isShrunk(librarySize, lastFullSize)

    /**
     * Row 1176: whether the copy just written ([copy], null = none) becomes the reference — the last full copy (anchor) and
     * its library size. Thirteenth review: any finished copy of a library that did not shrink, verified or not; on a provider
     * that reports no size (its copies are never verified, and no copy can be the «largest») this is what keeps the
     * biggest library's copy, with its complete `.part` in the same stamp.
     */
    fun becomesReference(copy: String?, shrunk: Boolean): Boolean = copy != null && !shrunk

    /**
     * Fourteenth review of row 1244: whether the copy just written ([copy], null = none) is the copy of the largest library
     * Aura has copied ([librarySize] songs against the stored [biggestSize]). The reference moves to any copy that did not
     * shrink below half (1200 of 2000 does not), so on a provider with no sizes this name is what keeps the 2000-song copy.
     */
    fun becomesBiggest(copy: String?, librarySize: Int, biggestSize: Int): Boolean = copy != null && librarySize >= biggestSize
}

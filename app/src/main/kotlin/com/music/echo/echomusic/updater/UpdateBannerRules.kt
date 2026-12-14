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

    /** Android's session progress: up to 0.8 the APK is written and the session waits; above it, the system is installing. */
    private const val SESSION_WRITTEN = 0.8f

    fun installing(progress: Float): Boolean = progress > SESSION_WRITTEN + 0.01f

    /**
     * Row 1244 (third review): «La instalación no terminó» only when Android asked the user to confirm ([awaitingUser]), the
     * session did not move on since ([sessionMoved]: active or progressing) and it still exists and waits ([progress] null =
     * gone: installed, or finished with an answer of its own).
     */
    fun installStalled(awaitingUser: Boolean, sessionMoved: Boolean, progress: Float?): Boolean =
        awaitingUser && !sessionMoved && progress != null && !installing(progress)

    /**
     * Only a session the system is not installing may be abandoned (fourth review of row 1244). Aura reports no write
     * progress and the commit sets the session to 0.8, so below 0.8 it was never committed — an orphan left by a process that
     * died while writing, still «active» because only close() deactivates it (fifth review): abandonable. Protected: past 0.8
     * (installing, Android 10–11), or active at 0.8 (confirmed and installing, Android 12+). A session waiting for the user's
     * confirmation (not active, 0.8) stays abandonable.
     */
    fun mayAbandon(active: Boolean, progress: Float): Boolean = !(installing(progress) || (active && progress >= COMMITTED))

    /** The session progress once committed (the client's part, 0.8, complete). */
    private const val COMMITTED = SESSION_WRITTEN - 0.01f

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

    /** [stamp] = yyyyMMddHHmmss. */
    fun backupFileName(stamp: String): String = BACKUP_PREFIX + stamp + BACKUP_SUFFIX

    fun isPreUpdateBackup(name: String): Boolean = BACKUP_NAME.matches(name)

    /**
     * Only the newest pre-update copy is kept: every OTHER file of that name pattern goes, never a file of any other name.
     * [shrunk] (row 1176): the library is under half its last copied size, so nothing earlier is deleted.
     */
    fun backupsToDelete(names: List<String>, keep: String, shrunk: Boolean = false): List<String> =
        if (shrunk) emptyList() else names.filter { it != keep && isPreUpdateBackup(it) }

    /** Row 1176's rule, the same as the automatic copies' ([iad1tya.echo.music.backup.AutoBackupPolicy.isShrunk]). */
    fun libraryShrunk(librarySize: Int, lastFullSize: Int): Boolean =
        iad1tya.echo.music.backup.AutoBackupPolicy.isShrunk(librarySize, lastFullSize)
}

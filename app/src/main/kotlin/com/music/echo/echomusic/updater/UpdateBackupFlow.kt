package iad1tya.echo.music.echomusic.updater

/**
 * Row 1244 (tenth review): the write-then-rotate of the pre-update copy in a folder, without Android, so the WHOLE path —
 * temporary name, rename or byte copy, check, and which files go — is run by tests against a fake folder. [UpdateBackup]
 * gives it the «Copia automática» folder (SAF) or Android 8–9's Downloads/Aura (files); MediaStore keeps its own path.
 */
object UpdateBackupFlow {

    /** What [write] needs from a folder. Names are what the folder really holds (a provider may add « (1)»). */
    interface Folder {
        fun names(): List<String>

        /** Creates an empty file; its real name, or null. */
        fun create(name: String): String?

        /** Writes the library ZIP into [name]; false if it threw. */
        fun export(name: String): Boolean

        /** Renames [from] to [to]; the real new name, or null when the folder cannot (or did not). */
        fun rename(from: String, to: String): String?

        /** Copies [from]'s bytes into [to]; the bytes written, or -1 if it threw. */
        fun copy(from: String, to: String): Long

        /** The size the folder reports, 0 when it reports none. */
        fun size(name: String): Long

        fun delete(name: String)

        /** Whether [name] is still in the folder (eleventh review: a copy is reused only if it is). */
        fun exists(name: String): Boolean
    }

    /**
     * [copy]: the copy's name, null when none was made. [verified]: renamed, or byte-copied with the same size the folder
     * reports for the finished ZIP — only then may older copies go, and only then does it become the new reference.
     */
    data class Result(val copy: String?, val verified: Boolean)

    /**
     * Writes the copy as `<name>.part`, then gives it its final name (rename, else a byte copy checked by
     * [UpdateBannerRules.copyCheck]) and rotates ([UpdateBannerRules.backupsToDelete], twelfth review: the newest copies,
     * the largest one, [anchor] (the last full copy) and [biggest] (the largest library's copy)): never the copy just made, never the complete `.part` kept with an
     * unverified or failed one; after a failed one (no finished copy) no finished copy goes, only surplus orphan `.part`s.
     */
    fun write(folder: Folder, name: String, anchor: String?, biggest: String? = null): Result {
        val part = folder.create(UpdateBannerRules.partialBackupName(name)) ?: return Result(null, false)
        if (!folder.export(part)) {
            folder.delete(part)
            return Result(null, false)
        }
        val renamed = folder.rename(part, name)
        val result: Result
        val kept: Set<String>
        if (renamed != null) {
            result = Result(renamed, verified = true)
            kept = setOf(renamed)
        } else {
            val target = folder.create(name)
            val check = if (target == null) {
                UpdateBannerRules.CopyCheck.FAILED
            } else {
                UpdateBannerRules.copyCheck(folder.copy(part, target), folder.size(part))
            }
            when (check) {
                UpdateBannerRules.CopyCheck.VERIFIED -> {
                    folder.delete(part)
                    result = Result(target, verified = true)
                    kept = setOf(target!!)
                }
                UpdateBannerRules.CopyCheck.UNVERIFIED -> {
                    result = Result(target, verified = false)
                    kept = setOfNotNull(target, part)
                }
                UpdateBannerRules.CopyCheck.FAILED -> {
                    if (target != null) folder.delete(target)
                    result = Result(null, verified = false)
                    kept = setOf(part)
                }
            }
        }
        val keep = result.copy ?: part
        // The sizes the folder reports (metadata only, no file is read): the largest copy is never rotated out.
        val files = folder.names().associateWith { if (UpdateBannerRules.backupStamp(it) != null) folder.size(it) else 0L }
        val gone = UpdateBannerRules.backupsToDelete(files, keep, anchor, kept, finished = result.copy != null, biggest = biggest)
        gone.forEach { folder.delete(it) }
        return result
    }
}

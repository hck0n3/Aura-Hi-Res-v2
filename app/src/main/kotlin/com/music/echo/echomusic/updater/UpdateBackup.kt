package iad1tya.echo.music.echomusic.updater

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import iad1tya.echo.music.backup.AutoBackupFolderKey
import iad1tya.echo.music.constants.UpdateBackupAnchorKey
import iad1tya.echo.music.constants.UpdateBackupLargestNameKey
import iad1tya.echo.music.constants.UpdateBackupLargestSizeKey
import iad1tya.echo.music.constants.UpdateBackupLastSizeKey
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.utils.CrashHandler
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The library copy written right before an update is installed (owner 2026-12-14). It is the SAME ZIP as Ajustes ▸ Copia de
 * seguridad ([BackupRestoreViewModel.LibraryBackupZip], row 908: song.db + the EQ/appearance whitelist, never the session nor
 * the licence), and it always lands where «Importar ▸ Importar desde archivo local» can pick it: the «Copia automática» folder
 * when one was chosen, otherwise the public Downloads/Aura folder (row 1244 review: a copy in the app's private storage could
 * not be restored from the app, died with an uninstall and swelled Android's own backup).
 * An empty or unreadable library writes nothing. Twelfth review: the folder keeps the newest copies, the largest one and the
 * last full one, like the «Copia automática» (row 1176; which files go is [UpdateBannerRules.backupsToDelete]), whatever
 * the library did. Never while a restore runs (row 19).
 */
object UpdateBackup {

    /**
     * [RESTORING]: a restore is copying song.db; installing now would kill the process in the middle of it.
     * [WRITTEN]: a verified copy. [WRITTEN_UNVERIFIED]: a copy exists but its provider reports no size to check it (its
     * complete `.part` stays next to it) — installing goes on. Either may be reused for the next «Instalar» of the same
     * version for a few minutes while it is still there ([lastCopyStillThere], eleventh review).
     */
    enum class Outcome { WRITTEN, WRITTEN_UNVERIFIED, SKIPPED, FAILED, RESTORING }

    private const val TAG = "UpdateBackup"
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
    private const val MIME = "application/octet-stream"
    /** The public folder the copy goes to without «Copia automática» (Downloads/Aura). */
    const val PUBLIC_SUBDIR = "Aura"

    /** Eleventh review of row 1244: how to tell that the copy the last [beforeInstall] wrote is still where it was put. */
    @Volatile
    private var lastCopy: (() -> Boolean)? = null

    @Volatile
    private var lastCopyAt = 0L

    /** Row 2303: a copy written minutes ago is this install's too (rule 7, and repeated taps never push older copies out). */
    suspend fun freshCopy(): Boolean =
        android.os.SystemClock.elapsedRealtime() - lastCopyAt in 0L..UpdateBannerRules.REUSE_WINDOW_MS && lastCopyStillThere()

    /** Whether the copy the last [beforeInstall] wrote in this run of the app is still there (IO: lists or queries its folder). */
    suspend fun lastCopyStillThere(): Boolean = withContext(Dispatchers.IO) {
        val check = lastCopy ?: return@withContext false
        runCatching { check() }.getOrDefault(false)
    }

    /** Row 19: a restore is copying song.db (the card checks it before every install, with or without a copy). */
    fun restoreRunning(): Boolean = CrashHandler.isRestoring

    /**
     * Row 1244 (third review): on Android 8–9 the public Downloads folder needs the storage permission, which only the MP3
     * export asks for; without it the copy goes to Aura's own Downloads folder (Android/data/…/Download/Aura, no permission,
     * reachable from the file picker on those versions) instead of failing on every update.
     */
    fun usesAppFolder(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED

    suspend fun beforeInstall(context: Context): Outcome = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        if (CrashHandler.isRestoring) return@withContext Outcome.RESTORING
        lastCopy = null
        // Guest mode: the guest's library never lands in, nor rotates, the owner's backup folder.
        if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext Outcome.SKIPPED
        // The first build of this card kept its copy in the app's private storage: nothing could restore it from there.
        runCatching { File(ctx.filesDir, "update_backup").deleteRecursively() }
        val size = try {
            MusicDatabaseEntryPoint.get(ctx).librarySize()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (size == null) {
            Timber.tag(TAG).w("library unreadable; no copy before the update")
            return@withContext Outcome.FAILED
        }
        if (size == 0) {
            Timber.tag(TAG).i("library empty; no copy before the update")
            return@withContext Outcome.SKIPPED
        }
        // Twelfth review: UTC, so a clock change never makes a newer copy look older ([UpdateBannerRules.backupFileName]).
        val name = UpdateBannerRules.backupFileName(LocalDateTime.now(ZoneOffset.UTC).format(STAMP))
        // Fourteenth review: unreadable settings (an IOException) mean «the copy failed», never a crash before installing.
        val prefs = try {
            ctx.dataStore.data.first()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            Timber.tag(TAG).w("copy before the update: settings unreadable (%s)", e.javaClass.simpleName)
            return@withContext Outcome.FAILED
        }
        val shrunk = UpdateBannerRules.libraryShrunk(size, prefs[UpdateBackupLastSizeKey] ?: 0)
        val folder = prefs[AutoBackupFolderKey]?.takeIf { it.isNotBlank() }
            ?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it)) }.getOrNull() }
            ?.takeIf { it.isDirectory && it.canWrite() }
        val anchor = prefs[UpdateBackupAnchorKey]?.takeIf { it.isNotBlank() }
        val biggest = prefs[UpdateBackupLargestNameKey]?.takeIf { it.isNotBlank() }
        val biggestSize = prefs[UpdateBackupLargestSizeKey] ?: 0
        val target: UpdateBackupFlow.Folder? = folder?.let { SafFolder(ctx, it) }
            ?: if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) legacyFolder(ctx) else null
        fun writeTo(target: UpdateBackupFlow.Folder?) = when {
            target != null -> UpdateBackupFlow.write(target, name, anchor, biggest)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> writeMediaStore(ctx, name, anchor, biggest)
            else -> UpdateBackupFlow.Result(null, false)
        }
        val first = writeTo(target)
        // Row 2303: a chosen folder that fails (full, unplugged) is not the end of it: Downloads/Aura before giving up.
        val elsewhere = first.copy == null && folder != null
        val used = if (!elsewhere) target else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) legacyFolder(ctx) else null
        val result = if (elsewhere) writeTo(used) else first
        // Row 1176: only a copy of a library that did not shrink becomes the new reference (size and name), so the last full
        // copy keeps being protected while the library is shrunk. Twelfth review: «shrunk» decides nothing else. Thirteenth:
        // an unverified copy too (UpdateBannerRules.becomesReference) — its complete `.part` is kept with it.
        // Fourteenth review: and the copy of the largest library copied so far (song count) is remembered apart.
        val reference = UpdateBannerRules.becomesReference(result.copy, shrunk)
        val newBiggest = UpdateBannerRules.becomesBiggest(result.copy, size, biggestSize)
        if ((reference || newBiggest) && result.copy != null) {
            // The copy is already written: a failure to remember it (disk full right after the ZIP) never stops the install.
            try {
                ctx.dataStore.edit {
                    if (reference) {
                        it[UpdateBackupLastSizeKey] = size
                        it[UpdateBackupAnchorKey] = result.copy
                    }
                    if (newBiggest) {
                        it[UpdateBackupLargestSizeKey] = size
                        it[UpdateBackupLargestNameKey] = result.copy
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                Timber.tag(TAG).w("copy before the update: its reference could not be saved (%s)", e.javaClass.simpleName)
            }
        }
        result.copy?.let { copy ->
            lastCopyAt = android.os.SystemClock.elapsedRealtime()
            lastCopy = if (used != null) {
                { used.exists(copy) }
            } else {
                { mediaStoreHas(ctx, copy) }
            }
        }
        val outcome = when {
            result.copy == null -> Outcome.FAILED
            result.verified -> Outcome.WRITTEN
            else -> Outcome.WRITTEN_UNVERIFIED
        }
        Timber.tag(TAG).i("copy before the update: %s (chosen folder=%b, shrunk=%b)", outcome, folder != null && !elsewhere, shrunk)
        outcome
    }

    /**
     * Sixth review of row 1244: written under a temporary name and renamed once the ZIP is complete — Android may close Aura
     * in the middle of it, and a cut copy must never be the newest one. Seventh review: a provider that cannot rename gets
     * the finished bytes copied (no second export, rule 7). Tenth review: the whole write-and-rotate is
     * [UpdateBackupFlow.write], run by tests; this only adapts the «Copia automática» folder to it.
     */
    private class SafFolder(private val ctx: Context, private val dir: DocumentFile) : UpdateBackupFlow.Folder {
        private val files = HashMap<String, DocumentFile>()

        private fun file(name: String): DocumentFile? = files[name] ?: runCatching { dir.findFile(name) }.getOrNull()

        override fun names(): List<String> = runCatching {
            dir.listFiles().filter { it.isFile }.mapNotNull { f -> f.name?.also { files[it] = f } }
        }.getOrDefault(emptyList())

        override fun create(name: String): String? {
            val f = runCatching { dir.createFile(MIME, name) }.getOrNull() ?: return null
            val real = runCatching { f.name }.getOrNull() ?: name
            files[real] = f
            return real
        }

        override fun export(name: String): Boolean {
            val f = file(name) ?: return false
            return runCatching { BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), f.uri) }.isSuccess
        }

        override fun rename(from: String, to: String): String? {
            val f = file(from) ?: return null
            if (!runCatching { f.renameTo(to) }.getOrDefault(false)) return null
            val real = runCatching { f.name }.getOrNull() ?: to
            files.remove(from)
            files[real] = f
            return real
        }

        override fun copy(from: String, to: String): Long {
            val source = file(from) ?: return -1L
            val target = file(to) ?: return -1L
            return runCatching {
                val resolver = ctx.contentResolver
                (resolver.openInputStream(source.uri) ?: throw java.io.IOException("no source")).use { input ->
                    (resolver.openOutputStream(target.uri) ?: throw java.io.IOException("no target")).use { input.copyTo(it) }
                }
            }.getOrDefault(-1L)
        }

        // The size the provider reports for the finished file, when it reports one (some report 0).
        override fun size(name: String): Long = runCatching { file(name)?.length() ?: 0L }.getOrDefault(0L)

        override fun delete(name: String) {
            file(name)?.let { f -> runCatching { f.delete() } }
            files.remove(name)
        }

        override fun exists(name: String): Boolean =
            runCatching { dir.findFile(name)?.let { it.exists() && it.isFile } == true }.getOrDefault(false)
    }

    /** Android 8–9's Downloads/Aura (or Aura's own Downloads folder, [usesAppFolder]) as plain files. */
    private class FileFolder(private val ctx: Context, val dir: File) : UpdateBackupFlow.Folder {
        override fun names(): List<String> = dir.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()

        override fun create(name: String): String? = runCatching {
            if (!dir.isDirectory && !dir.mkdirs()) throw java.io.IOException("no folder")
            val f = File(dir, name)
            if (!f.createNewFile()) throw java.io.IOException("exists")
            name
        }.getOrNull()

        override fun export(name: String): Boolean =
            runCatching { BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), Uri.fromFile(File(dir, name))) }.isSuccess

        // Same folder: an atomic rename.
        override fun rename(from: String, to: String): String? =
            if (runCatching { File(dir, from).renameTo(File(dir, to)) }.getOrDefault(false)) to else null

        override fun copy(from: String, to: String): Long = runCatching {
            File(dir, from).inputStream().use { input -> File(dir, to).outputStream().use { input.copyTo(it) } }
        }.getOrDefault(-1L)

        override fun size(name: String): Long = File(dir, name).length()

        override fun delete(name: String) {
            runCatching { File(dir, name).delete() }
        }

        override fun exists(name: String): Boolean = File(dir, name).isFile
    }

    /** Downloads/Aura on Android 10+ (MediaStore, no permission): IS_PENDING until the ZIP is complete, so always verified. */
    private fun writeMediaStore(ctx: Context, name: String, anchor: String?, biggest: String?): UpdateBackupFlow.Result {
        val resolver = ctx.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + PUBLIC_SUBDIR + "/"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return UpdateBackupFlow.Result(null, false)
        val written = runCatching {
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        }
        if (written.isFailure) {
            runCatching { resolver.delete(uri, null, null) }
            return UpdateBackupFlow.Result(null, false)
        }
        val keep = runCatching {
            resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: name
        runCatching {
            // Only rows this app wrote are visible to it here (and only those it may delete): the user's own files are safe.
            // Twelfth review: with the size MediaStore records (0 when unknown), so the largest copy is never rotated out.
            val rows = ArrayList<Pair<Long, String>>()
            val sizes = LinkedHashMap<String, Long>()
            resolver.query(
                collection,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE),
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                arrayOf(relativePath, "Aura_antes_de_actualizar_%"),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    rows.add(c.getLong(0) to c.getString(1))
                    sizes[c.getString(1)] = if (c.isNull(2)) 0L else c.getLong(2)
                }
            }
            val gone = UpdateBannerRules.backupsToDelete(sizes, keep, anchor, biggest = biggest).toSet()
            rows.filter { it.second in gone }.forEach { (id, _) ->
                runCatching { resolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null) }
            }
        }
        return UpdateBackupFlow.Result(keep, verified = true)
    }

    /** Whether Downloads/Aura holds a copy of this name that Aura wrote (Android 10+: only its own rows are visible). */
    private fun mediaStoreHas(ctx: Context, name: String): Boolean = runCatching {
        ctx.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(Environment.DIRECTORY_DOWNLOADS + "/" + PUBLIC_SUBDIR + "/", name),
            null,
        )?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    /** Android 8–9: the public Downloads/Aura, or Aura's own Downloads folder without the storage permission ([usesAppFolder]). */
    @Suppress("DEPRECATION")
    internal fun legacyFolder(ctx: Context): UpdateBackupFlow.Folder? {
        val base = if (usesAppFolder(ctx)) {
            ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        return FileFolder(ctx, File(base, PUBLIC_SUBDIR))
    }

    internal fun legacyDir(ctx: Context): File? = (legacyFolder(ctx) as? FileFolder)?.dir
}

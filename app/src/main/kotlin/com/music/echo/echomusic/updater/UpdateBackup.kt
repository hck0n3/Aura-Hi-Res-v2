package iad1tya.echo.music.echomusic.updater

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.datastore.preferences.core.edit
import androidx.documentfile.provider.DocumentFile
import iad1tya.echo.music.backup.AutoBackupEnabledKey
import iad1tya.echo.music.backup.AutoBackupFolderKey
import iad1tya.echo.music.constants.UpdateBackupLastSizeKey
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.utils.CrashHandler
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The library copy written right before an update is installed (owner 2026-12-14). It is the SAME ZIP as Ajustes ▸ Copia de
 * seguridad ([BackupRestoreViewModel.LibraryBackupZip], row 908: song.db + the EQ/appearance whitelist, never the session nor
 * the licence), and it always lands where «Importar ▸ Importar desde archivo local» can pick it: the «Copia automática» folder
 * when that is on, otherwise the public Downloads/Aura folder (row 1244 review: a copy in the app's private storage could
 * not be restored from the app, died with an uninstall and swelled Android's own backup).
 * An empty or unreadable library writes nothing; a library under half its last copied size (row 1176) is copied but the
 * earlier pre-update copies are kept; otherwise only the newest pre-update copy stays. Never while a restore runs (row 19).
 */
object UpdateBackup {

    /** [RESTORING]: a restore is copying song.db; installing now would kill the process in the middle of it. */
    enum class Outcome { WRITTEN, SKIPPED, FAILED, RESTORING }

    private const val TAG = "UpdateBackup"
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
    private const val MIME = "application/octet-stream"
    /** The public folder the copy goes to without «Copia automática» (Downloads/Aura). */
    const val PUBLIC_SUBDIR = "Aura"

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
        val name = UpdateBannerRules.backupFileName(LocalDateTime.now().format(STAMP))
        val prefs = ctx.dataStore.data.first()
        val shrunk = UpdateBannerRules.libraryShrunk(size, prefs[UpdateBackupLastSizeKey] ?: 0)
        val folder = if (prefs[AutoBackupEnabledKey] == true) {
            prefs[AutoBackupFolderKey]?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it)) }.getOrNull() }
                ?.takeIf { it.isDirectory && it.canWrite() }
        } else {
            null
        }
        val outcome = if (folder != null) writeToFolder(ctx, folder, name, shrunk) else writePublic(ctx, name, shrunk)
        // Row 1176: a shrunk library never becomes the new reference, so the last full copy keeps being protected.
        if (outcome == Outcome.WRITTEN && !shrunk) ctx.dataStore.edit { it[UpdateBackupLastSizeKey] = size }
        Timber.tag(TAG).i("copy before the update: %s (chosen folder=%b, shrunk=%b)", outcome, folder != null, shrunk)
        outcome
    }

    /**
     * Sixth review of row 1244: written under a temporary name ([UpdateBannerRules.partialBackupName]) and renamed once the
     * ZIP is complete — Android may close Aura in the middle of it, and a cut copy must never be the newest one.
     * Seventh review: a provider that cannot rename gets the finished bytes copied to the final name (no second export of
     * the library, rule 7), checked by size before the temporary file goes; a copy cut short there has no ZIP end record
     * and is removed by the next copy ([UpdateBannerRules.zipComplete]). Earlier copies go only after a good one.
     */
    private fun writeToFolder(ctx: Context, dir: DocumentFile, name: String, shrunk: Boolean): Outcome {
        val part = runCatching { dir.createFile(MIME, UpdateBannerRules.partialBackupName(name)) }.getOrNull() ?: return Outcome.FAILED
        if (runCatching { BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), part.uri) }.isFailure) {
            runCatching { part.delete() }
            return Outcome.FAILED
        }
        val file = if (runCatching { part.renameTo(name) }.getOrDefault(false)) part else copyFinished(ctx, dir, part, name)
        if (file == null) return Outcome.FAILED
        val keep = runCatching { file.name }.getOrNull() ?: name
        runCatching {
            val files = dir.listFiles().filter { it.isFile }
            val names = files.mapNotNull { it.name }
            val incomplete = files.filter { f ->
                val n = f.name ?: return@filter false
                n != keep && UpdateBannerRules.isPreUpdateBackup(n) && !zipComplete(ctx, f.uri)
            }.mapNotNull { it.name }.toSet()
            val gone = UpdateBannerRules.backupsToDelete(names, keep, shrunk, incomplete).toSet()
            files.filter { f -> f.name?.let { it in gone } == true }.forEach { it.delete() }
        }
        return Outcome.WRITTEN
    }

    /**
     * The finished [part] copied byte for byte to [name]; null (both removed) when the copy failed or is not the same size.
     * A copy cut short by Android closing Aura keeps the final name until the next copy removes it ([zipComplete]).
     */
    private fun copyFinished(ctx: Context, dir: DocumentFile, part: DocumentFile, name: String): DocumentFile? {
        val target = runCatching { dir.createFile(MIME, name) }.getOrNull()
        val copied = target != null && runCatching {
            val resolver = ctx.contentResolver
            val written = (resolver.openInputStream(part.uri) ?: throw java.io.IOException("no source")).use { input ->
                (resolver.openOutputStream(target.uri) ?: throw java.io.IOException("no target")).use { input.copyTo(it) }
            }
            // The size the provider reports for the finished file, when it reports one (some report 0).
            val source = part.length()
            written > 0L && (source <= 0L || written == source)
        }.getOrDefault(false)
        runCatching { part.delete() }
        if (!copied) {
            target?.let { runCatching { it.delete() } }
            return null
        }
        return target
    }

    /** Whether the file at [uri] ends with a finished ZIP's end record (reads its last 22 bytes only). */
    private fun zipComplete(ctx: Context, uri: Uri): Boolean = runCatching {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch -> UpdateBannerRules.zipComplete(readTail(ch)) }
        } ?: true
    }.getOrDefault(true)

    private fun readTail(ch: java.nio.channels.FileChannel): ByteArray {
        val size = ch.size()
        if (size < UpdateBannerRules.ZIP_END_LENGTH) return ByteArray(0)
        val buf = java.nio.ByteBuffer.allocate(UpdateBannerRules.ZIP_END_LENGTH)
        var pos = size - UpdateBannerRules.ZIP_END_LENGTH
        while (buf.hasRemaining()) {
            val n = ch.read(buf, pos)
            if (n <= 0) break
            pos += n
        }
        return if (buf.hasRemaining()) ByteArray(0) else buf.array()
    }

    /** Downloads/Aura: MediaStore on Android 10+ (no permission); before it the public folder, or Aura's own one ([usesAppFolder]). */
    private fun writePublic(ctx: Context, name: String, shrunk: Boolean): Outcome =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) writeMediaStore(ctx, name, shrunk) else writeLegacyPublic(ctx, name, shrunk)

    private fun writeMediaStore(ctx: Context, name: String, shrunk: Boolean): Outcome {
        val resolver = ctx.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/" + PUBLIC_SUBDIR + "/"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return Outcome.FAILED
        val written = runCatching {
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        }
        if (written.isFailure) {
            runCatching { resolver.delete(uri, null, null) }
            return Outcome.FAILED
        }
        val keep = runCatching {
            resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: name
        runCatching {
            // Only rows this app wrote are visible to it here (and only those it may delete): the user's own files are safe.
            val rows = ArrayList<Pair<Long, String>>()
            resolver.query(
                collection,
                arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
                "${MediaStore.Downloads.RELATIVE_PATH} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                arrayOf(relativePath, "Aura_antes_de_actualizar_%"),
                null,
            )?.use { c -> while (c.moveToNext()) rows.add(c.getLong(0) to c.getString(1)) }
            val gone = UpdateBannerRules.backupsToDelete(rows.map { it.second }, keep, shrunk).toSet()
            rows.filter { it.second in gone }.forEach { (id, _) ->
                runCatching { resolver.delete(android.content.ContentUris.withAppendedId(collection, id), null, null) }
            }
        }
        return Outcome.WRITTEN
    }

    @Suppress("DEPRECATION")
    private fun writeLegacyPublic(ctx: Context, name: String, shrunk: Boolean): Outcome {
        val base = if (usesAppFolder(ctx)) {
            ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return Outcome.FAILED
        } else {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
        val dir = File(base, PUBLIC_SUBDIR)
        val target = File(dir, name)
        // Sixth review: a temporary name, renamed once complete (same folder: an atomic rename), as in [writeToFolder].
        val partial = File(dir, UpdateBannerRules.partialBackupName(name))
        val written = runCatching {
            if (!dir.isDirectory && !dir.mkdirs()) throw java.io.IOException("no folder")
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), Uri.fromFile(partial))
            if (!partial.renameTo(target)) throw java.io.IOException("rename failed")
        }
        if (written.isFailure) {
            runCatching { partial.delete() }
            return Outcome.FAILED
        }
        val names = dir.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        val incomplete = names.filter { n ->
            n != name && UpdateBannerRules.isPreUpdateBackup(n) &&
                !runCatching { java.io.FileInputStream(File(dir, n)).channel.use { UpdateBannerRules.zipComplete(readTail(it)) } }.getOrDefault(true)
        }.toSet()
        UpdateBannerRules.backupsToDelete(names, keep = name, shrunk = shrunk, incomplete = incomplete).forEach { runCatching { File(dir, it).delete() } }
        return Outcome.WRITTEN
    }
}

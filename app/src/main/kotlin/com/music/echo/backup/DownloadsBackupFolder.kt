package iad1tya.echo.music.backup

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.echomusic.updater.UpdateBackup
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.File

/**
 * Row 2303: Downloads/Aura, where the automatic copies go without a chosen folder (or when that one fails), so that they need
 * nothing from the user, nor a folder picker, which many TVs lack. The same place as the copies before an update.
 */
object DownloadsBackupFolder {
    private const val MIME = "application/octet-stream"
    private val STAMP = Regex("\\d{14}")

    /**
     * Row 2373: a TV with no file picker, or with the one of Android TV that only says there is none (its stub answers the intent, so
     * nothing is thrown).
     */
    fun noFilePicker(ctx: Context, action: String): Boolean {
        if (!iad1tya.echo.music.utils.DeviceForm.isTelevision(ctx)) return false
        val picker = Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").resolveActivity(ctx.packageManager) ?: return true
        return "frameworkpackagestubs" in picker.packageName
    }

    /**
     * Writes the library ZIP (only what [choice] picks, row 2373) as [name]; the name it really got, or null when it could not
     * (nothing is left then).
     */
    fun write(ctx: Context, name: String, choice: BackupChoice? = null): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return writeMediaStore(ctx, name, choice)
        if (choice != null) {
            val dir = UpdateBackup.legacyDir(ctx) ?: return null
            val part = File(dir, "$name.part")
            val done = runCatching {
                dir.mkdirs()
                BackupRestoreViewModel.LibraryBackupZip.writeParts(ctx, MusicDatabaseEntryPoint.get(ctx), Uri.fromFile(part), choice)
            }.isSuccess && part.renameTo(File(dir, name))
            if (!done) part.delete()
            return name.takeIf { done }
        }
        val folder = UpdateBackup.legacyFolder(ctx) ?: return null
        val part = folder.create("$name.part") ?: return null
        val done = if (folder.export(part)) folder.rename(part, name) else null
        if (done == null) folder.delete(part)
        return done
    }

    fun names(ctx: Context): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rows(ctx).map { it.second } else UpdateBackup.legacyFolder(ctx)?.names().orEmpty()

    /** The copies here that a restore can open, the newest first: for a device with no file picker (row 2373). */
    fun copies(ctx: Context): List<Pair<String, Uri>> {
        val all = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rows(ctx).map { (id, name) -> name to ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id) }
        } else {
            UpdateBackup.legacyDir(ctx)?.listFiles()?.filter { it.isFile }?.map { it.name to Uri.fromFile(it) }.orEmpty()
        }
        return all.filter { it.first.endsWith(".backup") }.sortedByDescending { STAMP.find(it.first)?.value.orEmpty() }
    }

    fun delete(ctx: Context, names: Set<String>): Int {
        if (names.isEmpty()) return 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return rows(ctx).filter { it.second in names }.count { (id, _) ->
                runCatching { ctx.contentResolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id), null, null) }
                    .getOrDefault(0) > 0
            }
        }
        val folder = UpdateBackup.legacyFolder(ctx) ?: return 0
        names.forEach(folder::delete)
        return names.size
    }

    /** IS_PENDING until the ZIP is complete: a copy cut short is never seen as one. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeMediaStore(ctx: Context, name: String, choice: BackupChoice?): String? {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath())
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri: Uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return null
        val written = runCatching {
            if (choice != null) BackupRestoreViewModel.LibraryBackupZip.writeParts(ctx, MusicDatabaseEntryPoint.get(ctx), uri, choice)
            else BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), uri)
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        }
        if (written.isFailure) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        return runCatching {
            resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: name
    }

    /** Only the files this install wrote are visible here. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun rows(ctx: Context): List<Pair<Long, String>> = runCatching {
        ctx.contentResolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
            "${MediaStore.Downloads.RELATIVE_PATH} = ?",
            arrayOf(relativePath()),
            null,
        )?.use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
        }
    }.getOrNull().orEmpty()

    private fun relativePath() = Environment.DIRECTORY_DOWNLOADS + "/" + UpdateBackup.PUBLIC_SUBDIR + "/"
}

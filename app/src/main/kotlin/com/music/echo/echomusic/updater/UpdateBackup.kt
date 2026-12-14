package iad1tya.echo.music.echomusic.updater

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import iad1tya.echo.music.backup.AutoBackupEnabledKey
import iad1tya.echo.music.backup.AutoBackupFolderKey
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
 * the licence). With «Copia automática» on it goes to the folder the user chose (restorable from «Importar desde archivo
 * local»); otherwise to the app's private storage. Only the newest pre-update copy is kept. An empty or unreadable library
 * writes nothing, so a good copy is never replaced by an empty one.
 */
object UpdateBackup {

    enum class Outcome { WRITTEN, SKIPPED, FAILED }

    private const val TAG = "UpdateBackup"
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")

    suspend fun beforeInstall(context: Context): Outcome = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        if (CrashHandler.isRestoring) return@withContext Outcome.SKIPPED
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
        val folder = if (prefs[AutoBackupEnabledKey] == true) {
            prefs[AutoBackupFolderKey]?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it)) }.getOrNull() }
                ?.takeIf { it.isDirectory && it.canWrite() }
        } else {
            null
        }
        val outcome = if (folder != null) writeToFolder(ctx, folder, name) else writePrivate(ctx, name)
        Timber.tag(TAG).i("copy before the update: %s (chosen folder=%b)", outcome, folder != null)
        outcome
    }

    private fun writeToFolder(ctx: Context, dir: DocumentFile, name: String): Outcome {
        val file = runCatching { dir.createFile("application/octet-stream", name) }.getOrNull() ?: return Outcome.FAILED
        val written = runCatching {
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), file.uri)
        }
        if (written.isFailure) {
            runCatching { file.delete() }
            return Outcome.FAILED
        }
        val keep = runCatching { file.name }.getOrNull() ?: name
        runCatching {
            val files = dir.listFiles().filter { it.isFile }
            val gone = UpdateBannerRules.backupsToDelete(files.mapNotNull { it.name }, keep).toSet()
            files.filter { f -> f.name?.let { it in gone } == true }.forEach { it.delete() }
        }
        return Outcome.WRITTEN
    }

    private fun writePrivate(ctx: Context, name: String): Outcome {
        val dir = File(ctx.filesDir, "update_backup")
        if (!dir.isDirectory && !dir.mkdirs()) return Outcome.FAILED
        val target = File(dir, name)
        val written = runCatching {
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), Uri.fromFile(target))
        }
        if (written.isFailure) {
            target.delete()
            return Outcome.FAILED
        }
        val names = dir.listFiles()?.filter { it.isFile }?.map { it.name }.orEmpty()
        UpdateBannerRules.backupsToDelete(names, keep = name).forEach { runCatching { File(dir, it).delete() } }
        return Outcome.WRITTEN
    }
}

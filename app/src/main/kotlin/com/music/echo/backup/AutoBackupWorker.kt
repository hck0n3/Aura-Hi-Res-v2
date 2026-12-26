package iad1tya.echo.music.backup

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.documentfile.provider.DocumentFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.utils.CrashHandler
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Registry row 908: «Copia automática» on/off (off by default). New keys: never rename them. */
val AutoBackupEnabledKey = booleanPreferencesKey("auto_backup_enabled")

/** [AutoBackupFrequency] by name; weekly when unset. */
val AutoBackupFrequencyKey = stringPreferencesKey("auto_backup_frequency")

/** The SAF tree the user picked (a persisted read/write grant). */
val AutoBackupFolderKey = stringPreferencesKey("auto_backup_folder")

/** When the last automatic copy was written, and when the last one failed (epoch ms; 0 = never). */
val AutoBackupLastOkKey = longPreferencesKey("auto_backup_last_ok")
val AutoBackupLastFailedKey = longPreferencesKey("auto_backup_last_failed")

/** Row 1176 (review), new keys (never rename them): the library could not be read; the library was empty (nothing written). */
val AutoBackupLastDbFailedKey = longPreferencesKey("auto_backup_last_db_failed")
val AutoBackupLastEmptyKey = longPreferencesKey("auto_backup_last_empty")

/** The last FULL copy (the anchor rotation never deletes while the library is shrunk): its library size, file name and time. */
val AutoBackupLastFullSizeKey = intPreferencesKey("auto_backup_last_full_size")
val AutoBackupAnchorKey = stringPreferencesKey("auto_backup_anchor")
val AutoBackupAnchorAtKey = longPreferencesKey("auto_backup_anchor_at")

/** The folder the last written copy went to: the «written minutes ago» skip only holds for that same folder. */
val AutoBackupLastOkFolderKey = stringPreferencesKey("auto_backup_last_ok_folder")

/** The newest copy was written over a library under half the anchor's ([AutoBackupPolicy.isShrunk]). */
val AutoBackupShrunkKey = booleanPreferencesKey("auto_backup_shrunk")

/**
 * Registry row 908: writes the SAME ZIP as Ajustes ▸ Copia de seguridad ▸ «Copia de seguridad local»
 * ([BackupRestoreViewModel.LibraryBackupZip]: song.db + the EQ/appearance whitelist, never the session DataStore nor license/,
 * see [BackupExclusions]) into the folder the user chose, and keeps the newest [AutoBackupPolicy.KEEP]. Restoring one is the
 * existing «Importar desde archivo local» (BackupRestoreViewModel.restore, unchanged).
 *
 * Rule 7: WorkManager only, never a loop — once a day or a week, with the battery and storage not low. One attempt per run: a
 * folder that went away is reported on the settings row, not retried in the background.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val prefs = ctx.dataStore.data.first()
        if (prefs[AutoBackupEnabledKey] != true) return@withContext Result.success()
        // Guest mode: the guest's library never replaces the owner's copies.
        if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext Result.success()
        // A restore closes the database and restarts the app (row 19): never snapshot in that window.
        if (CrashHandler.isRestoring) return@withContext Result.success()
        // Row 1177 (review): one run at a time (the folder re-pick's once-run next to a periodic one), and none right after a copy.
        runLock.withLock { copyOnce(ctx) }
        Result.success()
    }

    private suspend fun copyOnce(ctx: Context) {
        val prefs = ctx.dataStore.data.first()
        val lastOk = prefs[AutoBackupLastOkKey] ?: 0L
        if (AutoBackupPolicy.writtenRecently(lastOk, System.currentTimeMillis()) &&
            lastOk >= (prefs[AutoBackupLastFailedKey] ?: 0L) &&
            prefs[AutoBackupLastOkFolderKey] == prefs[AutoBackupFolderKey]
        ) {
            Timber.tag(TAG).i("copy written minutes ago; this run skipped")
            return
        }
        // Row 1176 (review): measured on the user's OWN library (likes, saved songs, lists, artists, albums), not the raw song
        // table, which keeps every played song after a wipe. Rotation keeps only the newest KEEP, so copies of an emptied library
        // would push every good copy out: an empty library writes nothing, and a shrunk one keeps the last full copy aside.
        val size = try {
            MusicDatabaseEntryPoint.get(ctx).librarySize()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (size == null) {
            Timber.tag(TAG).w("library unreadable; copy skipped, older copies kept")
            ctx.dataStore.edit { it[AutoBackupLastDbFailedKey] = System.currentTimeMillis() }
            return
        }
        if (size == 0) {
            Timber.tag(TAG).w("library empty; copy skipped, older copies kept")
            ctx.dataStore.edit { it[AutoBackupLastEmptyKey] = System.currentTimeMillis() }
            return
        }
        val dir = prefs[AutoBackupFolderKey]?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it)) }.getOrNull() }
        if (dir == null || !dir.isDirectory || !dir.canWrite()) {
            Timber.tag(TAG).w("folder not writable; copy skipped")
            markFailed(ctx)
            return
        }
        val name = AutoBackupPolicy.fileName(LocalDateTime.now())
        val file = runCatching { dir.createFile("application/octet-stream", name) }.getOrNull()
        if (file == null) {
            Timber.tag(TAG).w("could not create the copy file")
            markFailed(ctx)
            return
        }
        val written = runCatching {
            BackupRestoreViewModel.LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), file.uri)
        }
        if (written.isFailure) {
            Timber.tag(TAG).w("copy failed: %s", written.exceptionOrNull()?.javaClass?.simpleName)
            runCatching { file.delete() }
            markFailed(ctx)
            return
        }
        val shrunk = AutoBackupPolicy.isShrunk(size, prefs[AutoBackupLastFullSizeKey] ?: 0)
        val anchor = if (shrunk) prefs[AutoBackupAnchorKey] else null
        val removed = runCatching {
            val files = dir.listFiles().filter { it.isFile }
            val gone = AutoBackupPolicy.protecting(AutoBackupPolicy.toDelete(files.mapNotNull { it.name }), anchor).toSet()
            files.filter { f -> f.name?.let { it in gone } == true }.count { it.delete() }
        }.getOrDefault(0)
        val now = System.currentTimeMillis()
        ctx.dataStore.edit {
            it[AutoBackupLastOkKey] = now
            prefs[AutoBackupFolderKey]?.let { folder -> it[AutoBackupLastOkFolderKey] = folder }
            it[AutoBackupShrunkKey] = shrunk
            if (!shrunk) {
                it[AutoBackupLastFullSizeKey] = size
                it[AutoBackupAnchorKey] = runCatching { file.name }.getOrNull() ?: name
                it[AutoBackupAnchorAtKey] = now
            }
        }
        Timber.tag(TAG).i("copy written, %d old copies removed, shrunk=%b", removed, shrunk)
    }

    private suspend fun markFailed(ctx: Context) {
        ctx.dataStore.edit { it[AutoBackupLastFailedKey] = System.currentTimeMillis() }
    }

    companion object {
        private const val TAG = "AutoBackup"
        const val WORK_NAME = "auto_backup"
        const val NOW_WORK_NAME = "auto_backup_now"
        private val runLock = kotlinx.coroutines.sync.Mutex()

        /** On = (re)schedule at [frequency] (UPDATE keeps the cadence in step with the setting); off = cancel. */
        /** The copies of the account in use, if it wants them: safe on every start, the next one keeps its date. */
        suspend fun scheduleFromPrefs(context: Context) {
            val prefs = context.dataStore.data.first()
            if (prefs[AutoBackupEnabledKey] != true) return
            schedule(context, true, prefs[AutoBackupFrequencyKey].toEnum(AutoBackupFrequency.WEEKLY))
        }

        fun schedule(context: Context, enabled: Boolean, frequency: AutoBackupFrequency) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.days, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        /**
         * Row 1177: one copy now, with the same constraints. Choosing the folder again (what the «failed» row asks for) only
         * UPDATEs the periodic work, whose next run can be a week away, so the row kept saying the copy failed.
         */
        fun runOnce(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .build()
            val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}

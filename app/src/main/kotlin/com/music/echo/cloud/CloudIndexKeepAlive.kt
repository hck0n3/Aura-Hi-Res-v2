package iad1tya.echo.music.cloud

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.YtmSyncWorker
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import timber.log.Timber

/**
 * Owner 2026-12-22 («la sincronización de las nubes tiene que continuar en segundo plano»): while an index runs
 * ([CloudLibraryIndexer.index]), a foreground job with a silent progress notification keeps the app's process (and the
 * rclone daemon it started) from being frozen or stopped when the user leaves the app or locks the screen.
 *
 * The job never starts an index nor the daemon itself: it only holds the process up while an index of this process runs
 * or waits ([CloudLibraryIndexer.wanted]), and ends with them. An index cut short anyway (the process was killed) leaves
 * its [mark]: the next time the user opens the app it goes on as an automatic one ([CloudLibraryIndexer.indexIfStale]),
 * with the reads it had saved kept.
 *
 * Logs: the exception class only.
 */
object CloudIndexKeepAlive {
    private const val TAG = "Cloud"
    private const val WORK_NAME = "cloud_index_keep_alive"
    private const val MARK_FILE = "index.unfinished"
    private const val USER_RUN = "user"

    /**
     * Called by every index before it waits for the one running. A job already holding the process stays (it lasts while
     * any index is wanted); one that is ending is followed by this one, never cut.
     */
    fun start(context: Context) {
        runCatching {
            val request = OneTimeWorkRequestBuilder<CloudIndexWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }.onFailure { Timber.tag(TAG).w("cloud: keep-alive not started (%s)", CloudLogLabel.of(it)) }
    }

    /**
     * An index began: if the process dies before [clear], the app resumes it when opened. One the user asked for starts
     * the count of resumes again; an automatic one (a resume among them) keeps it.
     */
    fun mark(context: Context, userAsked: Boolean) {
        runCatching {
            val file = markFile(context)
            if (userAsked) file.writeText("0 $USER_RUN") else if (!file.isFile) file.writeText("0")
        }
    }

    /** The resume number [count] of the index cut short (the mark keeps whether the user had started it). */
    fun resumed(context: Context, count: Int) {
        runCatching { markFile(context).writeText(if (userRun(context)) "$count $USER_RUN" else count.toString()) }
    }

    /** The index cut short was one the user started (not the daily automatic one): its resume reads all it has left. */
    fun userRun(context: Context): Boolean =
        runCatching { markFile(context).takeIf(File::isFile)?.readText()?.trim()?.endsWith(" $USER_RUN") }.getOrNull() == true

    /** The index ended (done, or failed for a reason a new try would meet again). */
    fun clear(context: Context) {
        runCatching { markFile(context).delete() }
    }

    /** Null: no index was cut short. Otherwise how many times it was resumed already. */
    fun resumes(context: Context): Int? =
        runCatching { markFile(context).takeIf(File::isFile)?.readText()?.trim() }.getOrNull()
            ?.let { it.substringBefore(' ').toIntOrNull() ?: 0 }

    /**
     * Returns once the user has the app open: at once when an activity of it is on screen, otherwise when one starts (a
     * system callback, no polling). A process Android started in the background for a job just waits here.
     */
    suspend fun awaitAppOnScreen(context: Context) {
        val app = context.applicationContext as? Application ?: return
        suspendCancellableCoroutine { cont ->
            val once = AtomicBoolean(false)
            val callbacks = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    app.unregisterActivityLifecycleCallbacks(this)
                    if (once.compareAndSet(false, true)) cont.resume(Unit)
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
            // Registered first, then looked: an activity started in between is not missed.
            app.registerActivityLifecycleCallbacks(callbacks)
            cont.invokeOnCancellation { app.unregisterActivityLifecycleCallbacks(callbacks) }
            if (onScreen()) {
                app.unregisterActivityLifecycleCallbacks(callbacks)
                if (once.compareAndSet(false, true)) cont.resume(Unit)
            }
        }
    }

    private fun onScreen(): Boolean = runCatching {
        val state = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(state)
        state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }.getOrDefault(false)

    private fun markFile(context: Context) = File(RcloneConfigFiles.dir(context).apply { mkdirs() }, MARK_FILE)
}

class CloudIndexWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface CloudIndexEntryPoint {
        fun cloudIndexer(): CloudLibraryIndexer
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(null)

    @OptIn(FlowPreview::class)
    override suspend fun doWork(): Result {
        val indexer = EntryPointAccessors.fromApplication(applicationContext, CloudIndexEntryPoint::class.java).cloudIndexer()
        // Nothing of this process to keep up (the index already ended, or this job was re-run after the process died:
        // that index resumes when the user opens the app, never from here).
        if (indexer.wanted.value == 0) return Result.success()
        // Android may refuse a foreground start from the background: the index then goes on as before, unprotected.
        val foreground = try {
            setForeground(foregroundInfo(indexer.progress.value))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("cloud: index not kept in the foreground (%s)", CloudLogLabel.of(e))
            false
        }
        coroutineScope {
            // Only the foreground notification is updated: WorkManager takes it away when this job ends.
            val updates = if (!foreground) null else launch {
                indexer.progress.filterNotNull()
                    .sample(NOTIFICATION_EVERY_MS)
                    .collect { progress ->
                        runCatching {
                            applicationContext.getSystemService<NotificationManager>()
                                ?.notify(NOTIFICATION_ID, notification(progress))
                        }
                    }
            }
            indexer.wanted.first { it == 0 }
            updates?.cancel()
        }
        return Result.success()
    }

    private fun foregroundInfo(progress: CloudLibraryIndexer.Progress?): ForegroundInfo {
        val notification = notification(progress)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(progress: CloudLibraryIndexer.Progress?): android.app.Notification {
        val ctx = applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService<NotificationManager>()
            if (nm?.getNotificationChannel(YtmSyncWorker.SYNC_CHANNEL_ID) == null) {
                nm?.createNotificationChannel(
                    NotificationChannel(
                        YtmSyncWorker.SYNC_CHANNEL_ID,
                        ctx.getString(R.string.sync_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply { setShowBadge(false) },
                )
            }
        }
        val text = when (progress?.step) {
            Step.LISTING -> ctx.getString(R.string.cloud_import_listing, progress.folders, progress.songs)
            Step.READING -> ctx.getString(R.string.cloud_import_reading, progress.read, progress.toRead)
            Step.ONLINE -> ctx.getString(R.string.cloud_import_online, progress.read, progress.toRead)
            Step.SAVING, null -> ctx.getString(R.string.cloud_import_saving)
        }
        val counted = progress != null && progress.toRead > 0 && (progress.step == Step.READING || progress.step == Step.ONLINE)
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, NOTIFICATION_ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(ctx, YtmSyncWorker.SYNC_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aura)
            .setContentTitle(ctx.getString(R.string.cloud_sync_notification_title))
            .setContentText(text)
            .setProgress(if (counted) progress!!.toRead else 0, if (counted) progress!!.read else 0, !counted)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private companion object {
        const val TAG = "Cloud"
        const val NOTIFICATION_ID = 0x5C11

        /** At most one notification update this often (each is a system call): the import counts, not frame by frame. */
        const val NOTIFICATION_EVERY_MS = 2_000L
    }
}

private typealias Step = CloudLibraryIndexer.Step

package iad1tya.echo.music.echomusic.updater

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LastUpdateNotifiedTagKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Weekly background worker that checks GitHub for a newer release and posts a notification when one
 * is found. Reuses [checkForUpdate] so the "is there an update" decision stays in one place (and the
 * no-subscription build's gate is respected — it reports no update). Notifies once per version via
 * [LastUpdateNotifiedTagKey] so the same pending update isn't re-announced every week.
 *
 * Gated by the user's two Settings > Updates switches ([getAutoUpdateCheckSetting] and
 * [getUpdateNotificationsSetting]): with either off the run is a no-op.
 */
class UpdateCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            // Honor the two user switches in Settings > Updates. Without these guards the worker checked
            // and notified every 6 hours no matter what the user had turned off. Scheduling is untouched:
            // the periodic work stays enqueued and simply does nothing while the settings are off, so
            // re-enabling them takes effect without rescheduling.
            if (!getAutoUpdateCheckSetting(applicationContext)) {
                return@withContext Result.success()
            }
            if (!getUpdateNotificationsSetting(applicationContext)) {
                return@withContext Result.success()
            }

            val deferred = CompletableDeferred<Pair<Boolean, String>>()
            var checkFailed = false
            checkForUpdate(
                applicationContext,
                onSuccess = { tag, isAvailable, _, _, _, _, _, _, _ ->
                    deferred.complete(isAvailable to tag)
                },
                onError = { checkFailed = true; deferred.complete(false to "") },
            )
            val (available, tag) = deferred.await()
            // A check that completed and found nothing newer clears the flag and the notification an earlier run left.
            if (!available && !checkFailed) {
                saveUpdateAvailableState(applicationContext, false)
                runCatching { NotificationManagerCompat.from(applicationContext).cancel(NOTIFICATION_ID) }
                iad1tya.echo.music.utils.AuraNotices.remove(applicationContext, iad1tya.echo.music.utils.AuraNotices.ID_UPDATE)
            }
            if (available && tag.isNotBlank()) saveUpdateAvailableState(applicationContext, true, tag)

            if (available && tag.isNotBlank()) {
                val last = applicationContext.dataStore.get(LastUpdateNotifiedTagKey, "")
                if (tag != last) {
                    postNotification(tag)
                    // The floating card tells it when Aura opens: no capsule on top of it.
                    iad1tya.echo.music.utils.AuraNotices.post(
                        applicationContext,
                        iad1tya.echo.music.utils.AuraNotice(
                            id = iad1tya.echo.music.utils.AuraNotices.ID_UPDATE,
                            kind = iad1tya.echo.music.utils.AuraNotice.Kind.UPDATE,
                            title = "Actualización disponible",
                            body = "Aura Hi-Res Player $tag",
                            route = iad1tya.echo.music.utils.NotificationTapIntents.ROUTE_UPDATE,
                            announced = true,
                        ),
                    )
                    applicationContext.dataStore.edit { it[LastUpdateNotifiedTagKey] = tag }
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e // Row 2053: Android stopped the work (it reschedules it itself); not a failed check.
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Update check failed")
            Result.retry()
        }
    }

    private fun postNotification(tag: String) {
        val context = applicationContext
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                CHANNEL_ID,
                "Actualizaciones de la app",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            nm.createNotificationChannel(channel)
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_UPDATE, true)
            iad1tya.echo.music.utils.NotificationTapIntents.sign(applicationContext, this)
            putExtra(MainActivity.EXTRA_UPDATE_TAG, tag)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pending = PendingIntent.getActivity(context, NOTIFICATION_ID, launchIntent, flags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_aura)
            .setContentTitle("Actualización disponible")
            .setContentText("Aura Hi-Res Player $tag ya está disponible. Toca para actualizar.")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setTimeoutAfter(iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val TAG = "UpdateCheckWorker"
        private const val WORK_NAME = "update_check_weekly"
        private const val CHANNEL_ID = "app_updates"
        private const val NOTIFICATION_ID = 2003

        /**
         * Schedule the background update check every 6 hours so a new release is announced promptly
         * (this app ships frequently — a weekly cadence meant updates could go unnoticed for days).
         * UPDATE (not KEEP) so existing installs adopt the faster cadence instead of staying on the old
         * weekly timer. First check runs 1 hour after install/update so it doesn't fire during first-run
         * onboarding. This only changes how often we CHECK for updates — nothing about subscriptions.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}

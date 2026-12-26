package iad1tya.echo.music.stats

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.WeeklySummaryLastDayKey
import iad1tya.echo.music.constants.statToPeriod
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.ui.screens.OptionStats
import iad1tya.echo.music.utils.NotificationTapIntents
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/**
 * Row 1687 (owner 2026-12-18): «Resumen semanal: un aviso a la semana tipo «Tu semana en Aura» con tus artistas y tus horas (se puede
 * apagar)». Sunday evening: the last 7 days as Estadísticas opens on them (chip «1 semana», the same [ListeningStats.summarize]), one
 * notification «12 h · Romeo Santos, Aventura…» whose tap opens Estadísticas. Local data only (no network). Nothing for the guest, with
 * «Resumen semanal» off, without permission to notify (never asked for here), or with fewer than [WeeklySummary.MIN_PLAYS] plays.
 */
class WeeklySummaryWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    /** Hilt entry point so a plain CoroutineWorker can reach the singleton [MusicDatabase]. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WeeklySummaryEntryPoint {
        fun database(): MusicDatabase
    }

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (iad1tya.echo.music.utils.GuestProfile.active) return Result.success()
        // Owner 2026-12-18: always on, no switch; only Android's own notification permission decides.
        if (!canNotify(context)) return Result.success()
        // A run the phone held back into the night waits for the morning (one cheap retry an hour, nothing read before it).
        if (WeeklySummary.isQuietHour(LocalDateTime.now().hour)) return Result.retry()
        return try {
            val today = LocalDate.now()
            val lastDay = context.dataStore.data.first()[WeeklySummaryLastDayKey]
            val database = EntryPointAccessors
                .fromApplication(context.applicationContext, WeeklySummaryEntryPoint::class.java)
                .database()
            // Estadísticas' default chip (the last 7 days, open-ended), read the way its «Tus hábitos» reads it.
            val from = statToPeriod(OptionStats.CONTINUOUS, 0)
            val to = ListeningStats.ALL_TIME.endStored
            val (plays, songs) = statsInput(
                database.statsPlaysInRange(from, to),
                database.statsSongsInRange(from, to),
                database.statsSongArtistsInRange(from, to),
                iad1tya.echo.music.dislike.NotRecommended.read(iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context), database),
            )
            val summary = ListeningStats.summarize(
                range = ListeningStats.Range(ListeningStats.fromStored(from), ListeningStats.fromStored(to)),
                plays = plays,
                songs = songs,
            )
            if (!WeeklySummary.mayPost(summary.plays, lastDay, today)) {
                Timber.tag(TAG).i("WEEKLY_SUMMARY skipped plays=%d", summary.plays)
                return Result.success()
            }
            if (post(context, WeeklySummary.body(summary.playTimeMs, summary.topArtists.map { it.name }))) {
                context.dataStore.edit { it[WeeklySummaryLastDayKey] = today.toEpochDay() }
                Timber.tag(TAG).i("WEEKLY_SUMMARY posted plays=%d minutes=%d", summary.plays, summary.minutes)
            }
            Result.success()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("WEEKLY_SUMMARY failed: %s", privacySafeSummary(e))
            Result.success()
        }
    }

    companion object {
        private const val TAG = "WeeklySummaryWorker"
        private const val WORK_NAME = "weekly_summary"
        private const val CHANNEL_ID = "weekly_summary"
        private const val NOTIFICATION_ID = iad1tya.echo.music.utils.TemporaryNotices.WEEKLY_SUMMARY_ID

        /** Android 13+ permission and the app's notifications switched on in the system; never asked for here. */
        fun canNotify(context: Context): Boolean =
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()

        /**
         * Weekly, aligned to the next Sunday 19:00 local time (no flex: with one, WorkManager shifts the first run by interval − flex,
         * a week late — fresh review). No network: only the
         * phone's own history is read. KEEP: a start does not push the next Sunday back.
         */
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<WeeklySummaryWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInitialDelay(initialDelayToSundayEvening(), TimeUnit.MILLISECONDS)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private fun post(context: Context, body: String): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.weekly_summary_setting_title),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
            val pending = NotificationTapIntents.open(
                context = context,
                route = NotificationTapIntents.ROUTE_STATS,
                requestCode = NOTIFICATION_ID,
                noticeId = iad1tya.echo.music.utils.AuraNotices.ID_WEEK,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_aura)
                .setContentTitle(context.getString(R.string.weekly_summary_title))
                .setContentText(body)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setTimeoutAfter(iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            iad1tya.echo.music.utils.AuraNotices.post(
                context,
                iad1tya.echo.music.utils.AuraNotice(
                    id = iad1tya.echo.music.utils.AuraNotices.ID_WEEK,
                    kind = iad1tya.echo.music.utils.AuraNotice.Kind.WEEK,
                    title = context.getString(R.string.weekly_summary_title),
                    body = body,
                    route = NotificationTapIntents.ROUTE_STATS,
                ),
            )
            return true
        }

        /** Milliseconds from now until the next Sunday at 19:00 local time. */
        private fun initialDelayToSundayEvening(): Long {
            val zone = ZoneId.systemDefault()
            val now = LocalDateTime.now(zone)
            var next = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).withHour(19).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusWeeks(1)
            return (next.atZone(zone).toInstant().toEpochMilli() - now.atZone(zone).toInstant().toEpochMilli()).coerceAtLeast(0L)
        }
    }
}

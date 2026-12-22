package iad1tya.echo.music.releaseradar

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.android.EntryPointAccessors
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import iad1tya.echo.music.utils.NotificationTapIntents
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * Row 1686 (owner 2026-12-18): «Aviso de lanzamientos: notificación cuando sale algo nuevo de tus artistas favoritos (una vez al día,
 * se puede apagar)». Once a day: the radar pass (the same detection as Novedades, only the artists he follows, at most once every 6 h
 * by its own gate) and then ONE notification naming the artists of the releases not announced yet («Nuevo de Romeo Santos y 2 más»);
 * the tap opens the radar. The radar's own notification now asks for this one ([runSoon]), so there is one kind of release notice.
 * Nothing for the guest, with «Avisos de lanzamientos» off, or without permission to notify (it never asks for it).
 */
class ReleaseAlertWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (iad1tya.echo.music.utils.GuestProfile.active) return Result.success()
        // Owner 2026-12-18: always on, no switch; only Android's own notification permission decides.
        if (!canNotify(context)) return Result.success()
        // Fresh review (rule 7): the daily radar pass only on an unmetered network; on mobile data it announces what the weekly radar
        // and Novedades already found, so the radar's traffic stays what it was.
        if (!inputData.getBoolean(KEY_ANNOUNCE_ONLY, false) && !activeNetworkMetered(context)) {
            runCatching { ReleaseRadarWorker.Pass(context).run(automatic = true) }.onFailure {
                if (it is kotlin.coroutines.cancellation.CancellationException) throw it
                Timber.tag(TAG).w("RELEASE_ALERT radar pass failed: %s", privacySafeSummary(it))
            }
        }
        announce(context)
        return Result.success()
    }

    companion object {
        private const val TAG = "ReleaseAlertWorker"
        private const val WORK_NAME = "release_alerts_daily"
        private const val WORK_NAME_NOW = "release_alerts_now"
        private const val KEY_ANNOUNCE_ONLY = "announce_only"
        private const val WORK_NAME_MORNING = "release_alerts_morning"

        private fun activeNetworkMetered(context: Context): Boolean = runCatching {
            androidx.core.net.ConnectivityManagerCompat.isActiveNetworkMetered(
                context.getSystemService(android.net.ConnectivityManager::class.java),
            )
        }.getOrDefault(true)

        /**
         * Fresh review: news found in the quiet hours (the Friday 08:00 radar, a late pass) is announced when they end, not dropped:
         * one waiting announce-only run at 09:05 (KEEP joins one already waiting).
         */
        private fun deferToMorning(context: Context) {
            val zone = ZoneId.systemDefault()
            val now = LocalDateTime.now(zone)
            var next = now.withHour(ReleaseAlerts.FIRST_HOUR).withMinute(5).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = (next.atZone(zone).toInstant().toEpochMilli() - now.atZone(zone).toInstant().toEpochMilli()).coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<ReleaseAlertWorker>()
                .setInputData(workDataOf(KEY_ANNOUNCE_ONLY to true))
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_MORNING, ExistingWorkPolicy.KEEP, request)
        }

        /** The radar's channel and id: a user who silenced «Release radar» in Android's settings keeps it silenced. */
        private const val CHANNEL_ID = "release_radar"
        private const val NOTIFICATION_ID = iad1tya.echo.music.utils.TemporaryNotices.RELEASE_ALERT_ID

        /** One announcement at a time (the daily run and a [runSoon] after a radar pass). */
        private val ANNOUNCE_LOCK = Mutex()

        /** Android 13+ permission and the app's notifications switched on in the system; never asked for here. */
        fun canNotify(context: Context): Boolean =
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled()

        /** Daily, aligned to the next 10:00 local time; [iad1tya.echo.music.utils.BackgroundNetwork] re-schedules it with «Ahorro de datos». */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(network.networkType)
                .setRequiresBatteryNotLow(true)
                .build()
            // Fresh review: no flex — with one, WorkManager runs the first time at delay + (interval − flex), i.e. 07:00, in the quiet hours.
            val request = PeriodicWorkRequestBuilder<ReleaseAlertWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInitialDelay(initialDelayToNextMorning(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, network.policy, request)
        }

        /** After a radar pass found new releases: announce them (no network, no new pass); KEEP joins one already waiting. */
        fun runSoon(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReleaseAlertWorker>()
                .setInputData(workDataOf(KEY_ANNOUNCE_ONLY to true))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_NOW, ExistingWorkPolicy.KEEP, request)
        }

        /** Posts the day's notification, if there is news and none went out today. Counts only in the log (rule 4). */
        suspend fun announce(context: Context): Unit = ANNOUNCE_LOCK.withLock {
            if (iad1tya.echo.music.utils.GuestProfile.active || !canNotify(context)) return
            val today = LocalDate.now()
            if (ReleaseAlerts.isQuietHour(LocalDateTime.now().hour)) return deferToMorning(context)
            val prefs = context.getSharedPreferences(ReleaseAlerts.PREFS, Context.MODE_PRIVATE)
            // Owner 2026-12-21: what «Guardar al estrenarse» saved is told on its own, not held by the one-a-day rule below (he asked for it).
            try {
                announceSaved(context, prefs, today)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                // The day's «Nuevo de…» still goes.
                Timber.tag(TAG).w("RELEASE_SAVED failed: %s", privacySafeSummary(e))
            }
            if (!ReleaseAlerts.mayPostToday(prefs.getLong(ReleaseAlerts.KEY_LAST_POSTED_DAY, Long.MIN_VALUE), today)) return
            try {
                val database = EntryPointAccessors
                    .fromApplication(context.applicationContext, ReleaseRadarWorker.ReleaseRadarEntryPoint::class.java)
                    .database()
                val announced = ReleaseAlerts.readAnnounced(prefs.getStringSet(ReleaseAlerts.KEY_ANNOUNCED, null).orEmpty(), today)
                // What Novedades shows (not expired, not retired), without «No recomendar» (album, song or artist, also by name).
                val disliked = runCatching { DislikeStoreEntryPoint.get(context).snapshot() }.getOrDefault(DislikeStore.Disliked())
                val dislikedNames = runCatching { dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
                val rows = ReleaseRadarRetention.visible(
                    rows = database.releasesByDateDesc().first(),
                    retiredIds = database.retiredReleaseIds().first().toSet(),
                    shownThisVisit = emptySet(),
                    today = today,
                ).filterNot { DislikeMatch.isDisliked(disliked, it, dislikedNames) }
                val picked = ReleaseAlerts.pick(
                    rows.map {
                        ReleaseAlerts.Candidate(
                            id = it.id,
                            artistId = it.artistId,
                            artistName = it.artist,
                            title = it.title,
                            releaseDate = it.releaseDate.toLocalDate(),
                            yearOnly = it.source == ReleaseRadarRetention.SOURCE_YT,
                            seen = it.seen,
                            albumId = it.playId,
                            cover = it.artworkUri,
                        )
                    },
                    announced.keys,
                    today,
                )
                if (picked.isEmpty()) return
                val names = ReleaseAlerts.artistNames(picked, favoriteRank(database))
                val title = ReleaseAlerts.title(names) ?: return
                if (!post(context, title, ReleaseAlerts.body(picked), ReleaseAlerts.tapRoute(picked), ReleaseAlerts.cover(picked, title.first))) return
                prefs.edit()
                    .putStringSet(ReleaseAlerts.KEY_ANNOUNCED, ReleaseAlerts.writeAnnounced(announced, picked.map { it.id }, today))
                    .putLong(ReleaseAlerts.KEY_LAST_POSTED_DAY, today.toEpochDay())
                    .apply()
                Timber.tag(TAG).i("RELEASE_ALERT posted releases=%d artists=%d", picked.size, names.size)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w("RELEASE_ALERT failed: %s", privacySafeSummary(e))
            }
        }

        /** The release a presave just saved: kept for [announceSaved], which runs now (quiet hours defer it to the morning). */
        fun recordSaved(context: Context, saved: List<ReleaseAlerts.Saved>) {
            if (saved.isEmpty()) return
            val prefs = context.getSharedPreferences(ReleaseAlerts.PREFS, Context.MODE_PRIVATE)
            synchronized(SAVED_LOCK) {
                val stored = prefs.getStringSet(ReleaseAlerts.KEY_SAVED_PENDING, null).orEmpty()
                prefs.edit().putStringSet(ReleaseAlerts.KEY_SAVED_PENDING, stored + saved.map(ReleaseAlerts::encodeSaved)).apply()
            }
            runSoon(context)
        }

        private val SAVED_LOCK = Any()

        /**
         * «Ya salió y está en tu Biblioteca»: one notification for what «Guardar al estrenarse» saved — one album opens that album, several
         * open the library. The entries go once posted (or once too old, [ReleaseAlerts.SAVED_KEEP_DAYS]).
         */
        private suspend fun announceSaved(context: Context, prefs: android.content.SharedPreferences, today: LocalDate) {
            val stored = synchronized(SAVED_LOCK) { prefs.getStringSet(ReleaseAlerts.KEY_SAVED_PENDING, null).orEmpty() }
            if (stored.isEmpty()) return
            val saved = ReleaseAlerts.readSaved(stored, today)
            val cover = saved.firstOrNull()?.let { first ->
                runCatching {
                    EntryPointAccessors
                        .fromApplication(context.applicationContext, ReleaseRadarWorker.ReleaseRadarEntryPoint::class.java)
                        .database().album(first.albumId).first()?.album?.thumbnailUrl
                }.getOrNull()
            }
            val posted = saved.isEmpty() || postSaved(context, saved, cover)
            if (!posted) return
            synchronized(SAVED_LOCK) {
                val now = prefs.getStringSet(ReleaseAlerts.KEY_SAVED_PENDING, null).orEmpty()
                prefs.edit().putStringSet(ReleaseAlerts.KEY_SAVED_PENDING, now - stored).apply()
            }
            if (saved.isNotEmpty()) Timber.tag(TAG).i("RELEASE_SAVED posted albums=%d first=%s", saved.size, saved.first().albumId)
        }

        private fun postSaved(context: Context, saved: List<ReleaseAlerts.Saved>, cover: String?): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            createChannel(context)
            val one = saved.singleOrNull()
            val title = if (one != null) {
                context.getString(R.string.release_saved_title_one, one.title)
            } else {
                context.getString(R.string.release_saved_title_more, saved.size)
            }
            val body = if (one != null) {
                context.getString(R.string.release_saved_body_one, one.artist)
            } else {
                saved.map { it.title }.filter { it.isNotEmpty() }.take(3).joinToString(" · ")
            }
            val route = if (one != null) NotificationTapIntents.albumRoute(one.albumId) else NotificationTapIntents.ROUTE_LIBRARY
            val noticeId = "saved:${saved.first().albumId}"
            val pending = NotificationTapIntents.open(
                context = context,
                route = route,
                requestCode = SAVED_NOTIFICATION_ID,
                noticeId = noticeId,
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_aura)
                .setContentTitle(title)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setTimeoutAfter(iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS)
            if (body.isNotEmpty()) builder.setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            NotificationManagerCompat.from(context).notify(SAVED_NOTIFICATION_ID, builder.build())
            iad1tya.echo.music.utils.AuraNotices.post(
                context,
                iad1tya.echo.music.utils.AuraNotice(
                    id = noticeId,
                    kind = iad1tya.echo.music.utils.AuraNotice.Kind.SAVED,
                    title = title,
                    body = body,
                    route = route,
                    image = cover,
                ),
            )
            return true
        }

        /** «Guardar al estrenarse»'s notice: its own id, so it never replaces the day's «Nuevo de…». */
        private const val SAVED_NOTIFICATION_ID = iad1tya.echo.music.utils.TemporaryNotices.RELEASE_SAVED_ID

        private fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                android.app.NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.release_radar_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
        }

        /** His most played artists of the last 90 days: id and lower-case name → rank (0 = most played). */
        private suspend fun favoriteRank(database: MusicDatabase): Map<String, Int> = runCatching {
            val from = LocalDateTime.now().minusDays(ReleaseAlerts.FAVORITES_DAYS).toInstant(ZoneOffset.UTC).toEpochMilli()
            val top = database.mostPlayedArtists(from, limit = ReleaseAlerts.MAX_FAVORITES).first()
            val out = HashMap<String, Int>()
            top.forEachIndexed { index, artist ->
                out.putIfAbsent(artist.artist.id, index)
                artist.artist.name.trim().lowercase().takeIf { it.isNotEmpty() }?.let { out.putIfAbsent(it, index) }
            }
            out
        }.getOrDefault(emptyMap())

        private fun post(context: Context, title: ReleaseAlerts.Title, body: String, route: String, cover: String?): Boolean {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    android.app.NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.release_radar_channel_name),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ),
                )
            }
            val text = when {
                title.second != null -> context.getString(R.string.release_alert_title_two, title.first, title.second)
                title.more > 0 -> context.getString(R.string.release_alert_title_more, title.first, title.more)
                else -> context.getString(R.string.release_alert_title_one, title.first)
            }
            val noticeId = "release:${LocalDate.now().toEpochDay()}"
            // Row 230: the tap opens what this notification names ([ReleaseAlerts.tapRoute]).
            val pending = NotificationTapIntents.open(
                context = context,
                route = route,
                requestCode = NOTIFICATION_ID,
                noticeId = noticeId,
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_aura)
                .setContentTitle(text)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setTimeoutAfter(iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS)
            if (body.isNotEmpty()) builder.setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
            iad1tya.echo.music.utils.AuraNotices.post(
                context,
                iad1tya.echo.music.utils.AuraNotice(
                    id = noticeId,
                    kind = iad1tya.echo.music.utils.AuraNotice.Kind.RELEASE,
                    title = text,
                    body = body,
                    route = route,
                    image = cover,
                ),
            )
            return true
        }

        /** Milliseconds from now until the next 10:00 local time. */
        private fun initialDelayToNextMorning(): Long {
            val zone = ZoneId.systemDefault()
            val now = LocalDateTime.now(zone)
            var next = now.withHour(10).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return (next.atZone(zone).toInstant().toEpochMilli() - now.atZone(zone).toInstant().toEpochMilli()).coerceAtLeast(0L)
        }
    }
}

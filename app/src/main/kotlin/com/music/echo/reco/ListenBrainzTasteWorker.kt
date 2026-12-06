package iad1tya.echo.music.reco

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import iad1tya.echo.music.constants.ListenBrainzTokenKey
import iad1tya.echo.music.constants.UseListenBrainzTasteKey
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Refreshes the cached ListenBrainz taste map ([ListenBrainzTasteSource]) at most once a day, plus once right when
 * the switch goes ON. No-op unless the switch is ON and a ListenBrainz token is set. The only place that data is
 * fetched: the recommendation path never touches the network. Same scheduling shape as the removed Last.fm worker.
 */
class ListenBrainzTasteWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.dataStore.data.first()
            val enabled = prefs[UseListenBrainzTasteKey] ?: false
            val token = prefs[ListenBrainzTokenKey].orEmpty()
            if (enabled && token.isNotBlank()) {
                ListenBrainzTasteSource.fetchAndCache(applicationContext, token)
            } else {
                // Switch OFF, or the token is gone (cleared, or unreadable after a Keystore reset): no stale map in use
                // and no daily wake-up for nothing. Checked again under the switch/token lock, so a token saved
                // meanwhile keeps the runs it just queued.
                ListenBrainzTasteSource.stopIfIdle(applicationContext)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e // stopped by cancel() or replaced by a newer run: not a failure
        } catch (e: Exception) {
            // Best-effort: never crash or retry-storm; the next daily run tries again. Class name only (no URL/user).
            Timber.tag(TAG).w("ListenBrainz taste refresh failed: %s", e.javaClass.simpleName)
            Result.success()
        }
    }

    companion object {
        private const val TAG = "ListenBrainzTasteWorker"
        private const val WORK_NAME = "listenbrainz_taste_daily"
        private const val WORK_NAME_NOW = "listenbrainz_taste_now"

        /** Daily run (network, battery not low — row 329). [ExistingPeriodicWorkPolicy.UPDATE] keeps one item. */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(network.networkType)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<ListenBrainzTasteWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, network.policy, request)
        }

        /** One run as soon as there is network (switch turned ON, or a new token while it is ON); replaces one in flight. */
        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<ListenBrainzTasteWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_NOW, ExistingWorkPolicy.REPLACE, request)
        }

        /** Switch turned OFF: drop both the daily and any pending immediate run. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME_NOW)
        }
    }
}

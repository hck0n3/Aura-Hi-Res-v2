package iad1tya.echo.music.localmedia

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.FFmpegKitConfig
import com.antonkarpenko.ffmpegkit.ReturnCode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.utils.privacySafeSummary
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The integrated loudness ffmpeg's `ebur128` prints in its summary («    I:         -14.3 LUFS»), as dB over the -14 LUFS
 * every other loudness here is told against. Null when there is none, or for a file that is only silence.
 *
 * A quiet song is never told as quieter than its peaks have room for: raised past full scale, the limiter would turn it
 * down at every bass note and up again after it, waves of volume inside the song (owner, 2026-12-27).
 */
internal fun measuredLoudnessFrom(log: String): Double? {
    fun last(what: Regex) = what.findAll(log).lastOrNull()?.groupValues?.get(1)?.toDoubleOrNull()
    val lufs = last(Regex("""(?m)\bI:\s*(-?\d+(?:\.\d+)?) LUFS"""))?.takeIf { it > QuietestMeasuredLufs && it < 10 } ?: return null
    val peak = last(Regex("""(?m)\bPeak:\s*(-?\d+(?:\.\d+)?) dBFS""")) ?: 0.0
    return (lufs - ReferenceLufs).coerceAtLeast((peak + PeakRoomDb).coerceAtMost(0.0))
}

private const val ReferenceLufs = -14.0

/** The limiter's ceiling is -1 dBTP, and a sample peak can be a little under the true one. */
private const val PeakRoomDb = 2.0
private const val QuietestMeasuredLufs = -50.0

/**
 * Row 2322 (chosen by the owner, 2026-12-27: «Volumen parejo en tus archivos»): the phone's own songs that carry no
 * ReplayGain are listened to once with ffmpeg and their loudness kept in `format.measuredLoudnessDb`, which
 * `effectiveLoudnessDb` already read and nothing filled (row 791). The next play starts level with the rest.
 *
 * Rule 7: only while charging, one song at a time on a background thread, never while music plays, with battery saver
 * or on a hot phone; at most [RunBudgetMs] a run. A song that cannot be measured is remembered and not tried again.
 */
class LocalLoudnessWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface LoudnessEntryPoint {
        fun database(): MusicDatabase
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!running.tryLock()) return@withContext Result.success()
        val priority = Process.getThreadPriority(Process.myTid())
        try {
            // ffmpeg decodes on the thread that calls it, and the threads it starts take this priority.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            measure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w("LOCAL_LOUDNESS run failed: %s", privacySafeSummary(e))
        } catch (_: LinkageError) {
            Timber.w("LOCAL_LOUDNESS not available on this device")
        } finally {
            Process.setThreadPriority(priority)
            running.unlock()
        }
        Result.success()
    }

    private suspend fun measure() {
        if (!allowed()) return
        val database = EntryPointAccessors.fromApplication(applicationContext, LoudnessEntryPoint::class.java).database()
        val refusedFile = File(applicationContext.noBackupFilesDir, "local_loudness_refused.txt")
        val refused = runCatching { refusedFile.readLines().toHashSet() }.getOrDefault(HashSet())
        val waiting = database.localSongsWithoutLoudness().filter { !it.id.isCloudSongId() && it.key !in refused }
        if (waiting.isEmpty()) return
        val end = SystemClock.elapsedRealtime() + RunBudgetMs
        var measured = 0
        var failed = 0
        for (song in waiting) {
            if (isStopped || SystemClock.elapsedRealtime() >= end || !allowed()) break
            val loudness = loudnessOf(song.id)
            if (loudness != null) {
                database.setMeasuredLoudness(song.id, loudness)
                measured++
            } else if (exists(song.id)) {
                // A song on a card that is out now is not a song that can't be measured.
                runCatching { refusedFile.appendText(song.key + "\n") }
                failed++
            }
        }
        // Counts only (AGENTS rule 4).
        Timber.i("LOCAL_LOUDNESS measured=%d failed=%d waiting=%d", measured, failed, waiting.size - measured - failed)
        if (SystemClock.elapsedRealtime() >= end) goOn(applicationContext)
    }

    private fun loudnessOf(id: String): Double? {
        val input = FFmpegKitConfig.getSafParameterForRead(applicationContext, Uri.parse(id)) ?: return null
        val session = FFmpegKit.executeWithArguments(
            arrayOf(
                "-hide_banner", "-nostats", "-threads", "1", "-t", LongestSeconds.toString(), "-i", input,
                "-map", "0:a:0", "-af", "ebur128=framelog=quiet:peak=sample", "-f", "null", "-",
            ),
        )
        return if (ReturnCode.isSuccess(session.returnCode)) measuredLoudnessFrom(session.allLogsAsString.orEmpty()) else null
    }

    private fun exists(id: String): Boolean =
        runCatching { applicationContext.contentResolver.openFileDescriptor(Uri.parse(id), "r")?.use { true } }.getOrNull() ?: false

    private fun allowed(): Boolean {
        val audio = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.isMusicActive == true) return false
        val power = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        if (power.isPowerSaveMode) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || power.currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE
    }

    companion object {
        private val running = Mutex()
        private const val WorkName = "local_loudness"
        private const val MoreWorkName = "local_loudness_more"

        /** Under WorkManager's ten minutes. Chosen, not measured. */
        private const val RunBudgetMs = 8 * 60_000L

        /** Of a mix or a recorded concert, the first part says enough. Chosen, not measured. */
        private const val LongestSeconds = 20 * 60

        private val whileCharging get() = Constraints.Builder().setRequiresCharging(true).build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WorkName,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<LocalLoudnessWorker>(1, TimeUnit.HOURS).setConstraints(whileCharging).build(),
            )
        }

        /** The library did not fit in this run: another one in a minute, still only while charging. */
        private fun goOn(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                MoreWorkName,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<LocalLoudnessWorker>()
                    .setConstraints(whileCharging)
                    .setInitialDelay(1, TimeUnit.MINUTES)
                    .build(),
            )
        }
    }
}

/** A song of the phone with no loudness of any kind; [key] stops being the same when its file is another one. */
data class LocalSongWithoutLoudness(val id: String, val contentLength: Long) {
    val key: String get() = "$contentLength $id"
}

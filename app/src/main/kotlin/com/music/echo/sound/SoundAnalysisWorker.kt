package iad1tya.echo.music.sound

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.media3.datasource.cache.SimpleCache
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.PauseListenHistoryKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.di.DownloadCache
import iad1tya.echo.music.di.PlayerCache
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.privacySafeSummary
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Row 1691 (owner 2026-12-18, «Similitud por sonido»; «Sí, la combinación completa»): learns what songs sound like, on the phone,
 * so the infinite queue can favour songs that sound like what he likes ([SoundVectors], `MusicService.orderedByTaste`).
 *
 * Always on, no switch (owner). Only while CHARGING and on a network (Wi-Fi or mobile data; Wi-Fi only with «Ahorro de datos»
 * on, as every background job since row 994: [iad1tya.echo.music.utils.BackgroundNetwork]). WorkManager stops the run as soon as
 * either goes. Each run, at most [MAX_SONGS_PER_RUN] songs, one at a time, [SoundModels.THREADS] threads: first the songs he heard
 * to their end or liked, then the candidates the infinite queue saw recently ([SoundStore.PENDING_FILE]). Nothing while «Pausar
 * historial de escucha» is on, under battery saver, at a severe thermal state, with «Alto rendimiento» or on a low-end phone (the
 * rule-7 checks of the DJ analysis, `djAnalysisAllowed`), checked again before every song. A song fully downloaded or cached is
 * read from there; the rest download the first [SoundClipSource.CLIP_SECONDS] s ([SoundClipSource]).
 *
 * The log carries counts only (AGENTS rule 4); a failed song is never named.
 */
class SoundAnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SoundAnalysisEntryPoint {
        fun database(): MusicDatabase

        @PlayerCache
        fun playerCache(): SimpleCache

        @DownloadCache
        fun downloadCache(): SimpleCache
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("SOUND run failed: %s", privacySafeSummary(e))
        }
        Result.success()
    }

    private fun allowed(highPerformance: Boolean): Boolean {
        if (highPerformance) return false
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        ) return false
        val tier = DeviceCapabilities.tier(applicationContext)
        return tier != DeviceTier.LOW && tier != DeviceTier.ULTRA
    }

    private suspend fun run() {
        val ctx = applicationContext
        val prefs = ctx.dataStore.data.first()
        if (prefs[PauseListenHistoryKey] == true) return
        val highPerformance = prefs[HighPerformanceModeKey] == true
        if (!allowed(highPerformance)) return
        SoundClipSource.deleteLeftovers(ctx)

        val entryPoint = EntryPointAccessors.fromApplication(ctx, SoundAnalysisEntryPoint::class.java)
        val database = entryPoint.database()
        val storeFile = SoundStore.entriesFile(ctx)
        val tasteFile = SoundStore.tasteFile(ctx)
        val pendingFile = SoundStore.pendingFile(ctx)
        val now = System.currentTimeMillis()

        // Liked songs are «liked» in the sound taste too: each one enters the log once.
        val taste = SoundStore.readTaste(tasteFile)
        val inLog = taste.mapTo(HashSet()) { it.id }
        val liked = runCatching {
            database.likedSongs(SongSortType.CREATE_DATE, descending = true).first().take(LIKED_READ).map { it.id }
        }.getOrDefault(emptyList())
        val newLikes = liked.filter { it !in inLog }
        SoundStore.appendTaste(tasteFile, newLikes.reversed().map { SoundVectors.Event(it, heard = true) }, now)

        val stored = SoundStore.readEntries(storeFile)
        val known = stored.mapTo(HashSet()) { it.id }
        val pending = SoundStore.readPending(pendingFile)
        val plan = SoundPlan.plan(
            tasteNewestFirst = SoundStore.readTaste(tasteFile).asReversed().filter { it.heard }.map { it.id },
            liked = liked,
            pending = pending,
            known = known,
            max = MAX_SONGS_PER_RUN,
        )
        // LRU: a stored song he heard or liked again is «used» now.
        val used = taste.takeLast(SoundVectors.TASTE_EVENTS).mapTo(HashSet()) { it.id } + newLikes
        val touched = stored.map { if (it.id in used) it.touched(now) else it }

        if (plan.isEmpty()) {
            if (touched.any { it.id in used }) SoundStore.writeEntries(storeFile, SoundVectors.merged(touched, emptyList()))
            return
        }
        val models = SoundModels.open(ctx)
        if (models == null) {
            Timber.tag(TAG).i("SOUND run skipped: models unavailable on this device")
            return
        }
        val added = ArrayList<SoundVectors.Entry>()
        val done = HashSet<String>()
        var fromCache = 0
        var failed = 0
        var stopped = false
        try {
            for (id in plan) {
                if (isStopped || !allowed(highPerformance)) {
                    stopped = true
                    break
                }
                val duration = runCatching { database.getSongById(id)?.song?.duration }.getOrNull()?.takeIf { it > 0 }
                val clip = try {
                    SoundClipSource.clip(ctx, id, duration, entryPoint.downloadCache(), entryPoint.playerCache())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                done += id
                val entry = clip?.let { SoundAnalyzer.analyse(models, id, it, System.currentTimeMillis()) }
                if (entry == null) failed++ else {
                    added += entry
                    if (clip?.fromCache == true) fromCache++
                }
                if (clip?.fromCache != true) delay(GAP_BETWEEN_SONGS_MS)
            }
        } finally {
            models.close()
            // Saved even when the run is stopped (charger or network gone): what was analysed is kept.
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching {
                    val merged = SoundVectors.merged(touched, added)
                    SoundStore.writeEntries(storeFile, merged)
                    SoundStore.removePending(pendingFile, done)
                    Timber.tag(TAG).i(
                        "SOUND run analysed=%d cached=%d failed=%d planned=%d store=%d stopped=%b",
                        added.size, fromCache, failed, plan.size, merged.size, stopped || isStopped,
                    )
                }
            }
        }
    }

    companion object {
        private const val TAG = "SoundAnalysis"
        private const val WORK_NAME = "sound_analysis"

        /** Songs analysed per run at most. Chosen, not measured. */
        const val MAX_SONGS_PER_RUN = 40

        /** Liked songs read per run (newest likes). Chosen, not measured. */
        const val LIKED_READ = 50

        /** A pause between two downloaded clips (the source is asked one song at a time). Chosen, not measured. */
        const val GAP_BETWEEN_SONGS_MS = 2_000L

        /** How often a run is offered while the constraints hold. Chosen, not measured. */
        const val PERIOD_HOURS = 4L

        /** Charging + a network ([iad1tya.echo.music.utils.BackgroundNetwork]: Wi-Fi only with «Ahorro de datos» on). */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiredNetworkType(network.networkType)
                .build()
            val request = PeriodicWorkRequestBuilder<SoundAnalysisWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, network.policy, request)
        }
    }
}

/** Row 1691: one clip through the two models, averaged over its windows ([SoundFrontend.windowStarts]). */
object SoundAnalyzer {
    fun analyse(models: SoundModels, id: String, clip: SoundClipSource.Clip, nowMs: Long): SoundVectors.Entry? {
        val starts = SoundFrontend.windowStarts(clip.seconds)
        if (starts.isEmpty()) return null
        val x16 = SoundFrontend.Resampler.resample(clip.samples, clip.sampleRate, SoundFrontend.Musicnn.SAMPLE_RATE)
        val x32 = SoundFrontend.Resampler.resample(clip.samples, clip.sampleRate, SoundFrontend.EfficientAt.SAMPLE_RATE)
        val logMel = SoundFrontend.Musicnn.logMel(x16)
        val tags = ArrayList<FloatArray>()
        val mEmb = ArrayList<FloatArray>()
        val eEmb = ArrayList<FloatArray>()
        val windowSamples = SoundFrontend.WINDOW_SECONDS * SoundFrontend.EfficientAt.SAMPLE_RATE
        for (s in starts) {
            val frame0 = SoundFrontend.patchStartFrame(s)
            for (k in 0 until SoundFrontend.PATCHES_PER_WINDOW) {
                val patch = SoundFrontend.Musicnn.patch(logMel, frame0 + k * SoundFrontend.Musicnn.PATCH_FRAMES) ?: continue
                val out = models.musicnn(patch)
                tags += out.tags
                mEmb += out.embedding
            }
            // The last window ends at the clip's end: rounding of the resampled length must not push it one sample past it.
            val from = minOf(Math.round(s * SoundFrontend.EfficientAt.SAMPLE_RATE).toInt(), x32.size - windowSamples)
            if (from >= 0) {
                eEmb += models.efficientAt(SoundFrontend.EfficientAt.mel(x32, from, windowSamples))
            }
        }
        if (mEmb.isEmpty() || eEmb.isEmpty()) return null
        return SoundVectors.Entry(
            id = id,
            atMs = nowMs,
            tags = SoundVectors.topIndices(SoundVectors.mean(tags, 50)),
            musicnn = SoundVectors.quantize(SoundVectors.mean(mEmb, SoundVectors.MUSICNN_DIM)),
            eat = SoundVectors.quantize(SoundVectors.mean(eEmb, SoundVectors.EFFICIENTAT_DIM)),
        )
    }
}

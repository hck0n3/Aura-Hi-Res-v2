package iad1tya.echo.music.sound

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.media.AudioManager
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
import iad1tya.echo.music.reco.SongMap
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.isLocalMediaId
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
 * Second fresh review: never while music plays (`AudioManager.isMusicActive`, checked before every song); a failed resolve keeps the
 * song waiting and three in a row end the run ([SoundPlan.ResolveStreak]). Logs start with «SOUND bg». Third fresh review: a song a
 * run ends without a result gets a soft attempt and goes to the end of the plan; the third makes it failed
 * ([SoundPlan.withSoftAttempts]); YouTube's verdict counts only right after a song that downloaded and analysed fine.
 *
 * Fresh review: a song proven unanalysable ([SoundPlan.songUnavailable], nothing decodable, under 10 s, NaN) waits 7 days, then 30
 * ([SoundPlan.withFailures]); songs of his own files or cloud are
 * never planned; on a metered network the clips stop at [SoundPlan.METERED_BYTES_PER_DAY] a day; «Borrar historial de escucha» in
 * the middle of a run leaves nothing written back ([SoundStore.generation]).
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
            if (inputData.getString(KEY_MODE) == MODE_SONG_MAP) runSongMap() else run()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("SOUND bg run failed: %s", privacySafeSummary(e))
        }
        Result.success()
    }

    private suspend fun allowed(highPerformance: Boolean): Boolean {
        if (highPerformance) return false
        // Fresh review: «Pausar historial de escucha» turned on in the middle of a run stops it before the next song.
        if (applicationContext.dataStore.data.first()[PauseListenHistoryKey] == true) return false
        // Second fresh review: never alongside playback (Aura's or another app's). The stream resolution shares state with the
        // player (extractor breaker and memo, hedge delay, visitorData), and it saves battery and heat.
        val audio = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.isMusicActive == true) return false
        val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        ) return false
        val tier = DeviceCapabilities.tier(applicationContext)
        return tier != DeviceTier.LOW && tier != DeviceTier.ULTRA
    }

    /**
     * Row 1907 (owner: «se entrena de noche, cargando y con Wi-Fi o sin red, con el mismo trabajador»): its own periodic work of this
     * worker ([scheduleSongMap]: charging, no network needed, as it uses none), at night ([TimeOfDayTaste] bucket 2, the app's own
     * night), never with the history paused, music playing, battery saver or a hot phone, at most once per
     * [SongMap.TRAIN_EVERY_MS]. It stops if music starts or the work is stopped. Counts only in the log.
     */
    private suspend fun runSongMap() {
        val ctx = applicationContext
        if (ctx.dataStore.data.first()[PauseListenHistoryKey] == true) return
        if (iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(java.time.LocalTime.now().hour) != 2) return
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio?.isMusicActive == true) return
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isPowerSaveMode == true) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
        ) return
        val now = System.currentTimeMillis()
        val last = SongMap.trainedAt(ctx)
        if (last in 1..now && now - last < SongMap.TRAIN_EVERY_MS) return
        val database = EntryPointAccessors.fromApplication(ctx, SoundAnalysisEntryPoint::class.java).database()
        // After «Volver a los valores de fábrica», nothing heard before it ([SongMap.forgetBefore], the history's clock).
        val from = SongMap.forgetBefore(ctx)
        val plays = database.recentPlaysForMap(SongMap.MAX_PLAYS)
            .filter { it.timestamp >= from && !it.songId.isLocalMediaId() }
            .map { SongMap.Play(it.songId, it.timestamp, it.playTime) }
        val zone = java.time.ZoneId.systemDefault()
        // The history's clock is the local time written as UTC ([iad1tya.echo.music.stats.ListeningStats.storedMillis]); the skips' is real.
        val skips = iad1tya.echo.music.reco.QuickSkipLog.read(ctx).map {
            SongMap.Skip(
                it.songId,
                iad1tya.echo.music.stats.ListeningStats.storedMillis(java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it.atMs), zone)),
            )
        }.filter { it.atMs >= from && !it.songId.isLocalMediaId() }
        val vocab = SongMap.vocabulary(plays, skips)
        val artistOf = vocab.chunked(900).flatMap { database.syncSongRows(it) }
            .mapNotNull { row -> SongMap.artistKey(row.artist)?.let { row.id to it } }.toMap()
        val trained = SongMap.train(plays, skips, artistOf, shouldStop = { isStopped || audio?.isMusicActive == true })
        if (trained == null) {
            Timber.tag(TAG).i("SONG_MAP not trained plays=%d stopped=%b", plays.size, isStopped || audio?.isMusicActive == true)
            return
        }
        val stored = SongMap.store(ctx, trained, now, from)
        Timber.tag(TAG).i("SONG_MAP trained songs=%d plays=%d stored=%b", trained.size, plays.size, stored)
    }

    /** A network that reaches the internet: without one, a failure says nothing about the song. */
    private fun online(): Boolean {
        val cm = applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun run() {
        val ctx = applicationContext
        val gen = SoundStore.generation()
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
        val failedFile = SoundStore.failedFile(ctx)
        val budgetFile = SoundStore.budgetFile(ctx)
        val now = System.currentTimeMillis()
        val isLocal: (String) -> Boolean = { it.isLocalMediaId() }

        // Liked songs are «liked» in the sound taste too: each one enters the log once. Never a song of his own files or cloud.
        val inLog = SoundStore.readTaste(tasteFile).mapTo(HashSet()) { it.id }
        val liked = runCatching {
            database.likedSongs(SongSortType.CREATE_DATE, descending = true).first().take(LIKED_READ).map { it.id }
        }.getOrDefault(emptyList()).filterNot(isLocal)
        val newLikes = liked.filter { it !in inLog }
        SoundStore.appendTaste(tasteFile, newLikes.reversed().map { SoundVectors.Event(it, heard = true) }, now)

        // Fresh review: only the events the taste reads ([SoundVectors.TASTE_EVENTS]); an older song the store forgot stays forgotten.
        val recent = SoundStore.readTaste(tasteFile).takeLast(SoundVectors.TASTE_EVENTS)
        val stored = SoundStore.readEntries(storeFile)
        val known = stored.mapTo(HashSet()) { it.id }
        val pending = SoundStore.readPending(pendingFile)
        val failures = SoundStore.readFailures(failedFile)
        val blocked = SoundPlan.blocked(failures, now)
        val softTried = SoundPlan.softAttempted(failures, now)
        val plan = SoundPlan.plan(
            tasteNewestFirst = recent.asReversed().filter { it.heard }.map { it.id },
            pending = pending,
            known = known,
            blocked = blocked,
            softTried = softTried,
            isLocal = isLocal,
            max = MAX_SONGS_PER_RUN,
        )
        // LRU: a stored song in the taste's events is «used» now.
        val used = recent.mapTo(HashSet()) { it.id }
        val touched = stored.map { if (it.id in used) it.touched(now) else it }
        // Waiting songs that will never be planned (his own files, or waiting for their retry) leave the list.
        val done = pending.filterTo(HashSet()) { isLocal(it) || it in blocked }

        if (plan.isEmpty()) {
            if (touched.any { it.id in used }) SoundStore.writeEntriesIf(storeFile, SoundVectors.merged(touched, emptyList()), gen)
            SoundStore.removePending(pendingFile, done, gen)
            return
        }
        val models = SoundModels.open(ctx)
        if (models == null) {
            Timber.tag(TAG).i("SOUND bg run skipped: models unavailable on this device")
            return
        }
        val zone = java.util.TimeZone.getDefault()
        val day = SoundPlan.dayOf(now, zone.getOffset(now))
        var meteredUsed = SoundStore.meteredUsed(budgetFile, day)
        val added = ArrayList<SoundVectors.Entry>()
        val failedNow = ArrayList<String>()
        var fromCache = 0
        var transient = 0
        var resolveFailed = 0
        var stopped = false
        var overBudget = false
        // Second fresh review: a failed resolve keeps the song waiting; three in a row end the run ([SoundPlan.ResolveStreak]).
        val streak = SoundPlan.ResolveStreak()
        // Third fresh review: the previous song's clip was downloaded (2xx) and analysed: the only proof a verdict is about the song.
        var previousOk = false
        // Third fresh review: songs this run ended without a result; the third such run makes a song failed.
        val softNow = ArrayList<String>()
        try {
            for (id in plan) {
                if (isStopped || !allowed(highPerformance)) {
                    stopped = true
                    break
                }
                val duration = runCatching { database.getSongById(id)?.song?.duration }.getOrNull()?.takeIf { it > 0 }
                val outcome = try {
                    SoundClipSource.clip(ctx, id, duration, entryPoint.downloadCache(), entryPoint.playerCache()) { want ->
                        SoundPlan.fits(meteredUsed, want)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SoundClipSource.Outcome(SoundClipSource.Kind.TRANSIENT)
                }
                if (outcome.metered && outcome.bytes > 0) {
                    meteredUsed += outcome.bytes
                    SoundStore.addMetered(budgetFile, day, outcome.bytes)
                }
                // Fresh review: a model that throws stops nothing but this song (it stays waiting); a clip under 10 s or a model
                // giving NaN/∞ (analyse returns null) fails the song.
                var modelThrew = false
                val entry = outcome.clip?.let { clip ->
                    try {
                        SoundAnalyzer.analyse(models, id, clip, System.currentTimeMillis())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        modelThrew = true
                        null
                    }
                }
                val resolveFailure = outcome.kind == SoundClipSource.Kind.RESOLVE_FAILED
                val songVerdict = resolveFailure && SoundPlan.songUnavailable(outcome.contentLevel, previousOk)
                val isOnline = online()
                // Fourth fresh review: a stalled or cut download and a model error count like a failed resolve.
                streak.onSong(
                    analysed = entry != null,
                    noResult = resolveFailure || outcome.kind == SoundClipSource.Kind.TRANSIENT || modelThrew,
                    online = isOnline,
                )
                previousOk = entry != null && outcome.clip?.fromCache == false
                when {
                    entry != null -> {
                        added += entry
                        done += id
                        if (outcome.clip?.fromCache == true) fromCache++
                    }
                    outcome.kind == SoundClipSource.Kind.OVER_BUDGET -> {
                        overBudget = true
                        break
                    }
                    // No network, or the run was stopped: nothing is said about the song and nothing is counted.
                    isStopped || !isOnline -> transient++
                    // YouTube's verdict on the song, right after a song that downloaded and analysed fine: failed now.
                    songVerdict -> {
                        failedNow += id
                        done += id
                        resolveFailed++
                    }
                    // No link or nothing served (the session's or YouTube's as likely as the song's), a broken or stalled connection,
                    // a throwing clip source or model: it stays waiting, one soft attempt more, and goes to the end of the next plans.
                    resolveFailure || outcome.kind == SoundClipSource.Kind.TRANSIENT || modelThrew -> {
                        softNow += id
                        if (resolveFailure) resolveFailed++ else transient++
                    }
                    // Nothing decodable from a clip that was there, under 10 s, or NaN.
                    else -> {
                        failedNow += id
                        done += id
                    }
                }
                if (streak.stop) {
                    stopped = true
                    break
                }
                if (outcome.clip?.fromCache != true) delay(GAP_BETWEEN_SONGS_MS)
            }
        } finally {
            models.close()
            // Saved even when the run is stopped (charger or network gone): what was analysed is kept. Nothing when «Borrar
            // historial de escucha» ran meanwhile.
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching {
                    val merged = SoundVectors.merged(touched, added)
                    val written = SoundStore.writeEntriesIf(storeFile, merged, gen)
                    val analysedIds = added.mapTo(HashSet()) { it.id }
                    // Fourth fresh review: a record past its retry whose song nothing plans any more leaves before the cap.
                    val live = recent.mapTo(HashSet()) { it.id } + pending
                    // Fifth fresh review: one time for the three steps, so the second cap still sees this run's soft records as new.
                    val end = System.currentTimeMillis()
                    val kept = SoundPlan.pruned(failures, end, live)
                    SoundStore.writeFailuresIf(
                        failedFile,
                        SoundPlan.withFailures(
                            SoundPlan.withSoftAttempts(SoundPlan.withoutFailures(kept, analysedIds), softNow, end),
                            failedNow,
                            end,
                        ),
                        gen,
                    )
                    SoundStore.removePending(pendingFile, done, gen)
                    Timber.tag(TAG).i(
                        "SOUND bg run analysed=%d cached=%d failed=%d soft=%d transient=%d resolveFailed=%d planned=%d store=%d " +
                            "stopped=%b overBudget=%b resolveStreak=%b kept=%b",
                        added.size, fromCache, failedNow.size, softNow.size, transient, resolveFailed, plan.size, merged.size, stopped || isStopped,
                        overBudget, streak.stop, written,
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

        private const val SONG_MAP_WORK_NAME = "song_map_training"
        private const val KEY_MODE = "mode"
        private const val MODE_SONG_MAP = "song_map"

        /** Row 1907: the sessions' map ([runSongMap]): charging only (it needs no network), checked at night. */
        fun scheduleSongMap(context: Context) {
            val request = PeriodicWorkRequestBuilder<SoundAnalysisWorker>(PERIOD_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .setInputData(androidx.work.Data.Builder().putString(KEY_MODE, MODE_SONG_MAP).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(SONG_MAP_WORK_NAME, androidx.work.ExistingPeriodicWorkPolicy.KEEP, request)
        }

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
                // Fresh review: a patch the model turned into NaN or ∞ is left out.
                if (!SoundVectors.finite(out.tags) || !SoundVectors.finite(out.embedding)) continue
                tags += out.tags
                mEmb += out.embedding
            }
            // The last window ends at the clip's end: rounding of the resampled length must not push it one sample past it.
            val from = minOf(Math.round(s * SoundFrontend.EfficientAt.SAMPLE_RATE).toInt(), x32.size - windowSamples)
            if (from >= 0) {
                models.efficientAt(SoundFrontend.EfficientAt.mel(x32, from, windowSamples)).takeIf { SoundVectors.finite(it) }?.let { eEmb += it }
            }
        }
        if (mEmb.isEmpty() || eEmb.isEmpty()) return null
        val m = SoundVectors.mean(mEmb, SoundVectors.MUSICNN_DIM)
        val e = SoundVectors.mean(eEmb, SoundVectors.EFFICIENTAT_DIM)
        // A mean can still overflow to ∞; such a song is not stored.
        if (!SoundVectors.finite(m) || !SoundVectors.finite(e)) return null
        return SoundVectors.Entry(
            id = id,
            atMs = nowMs,
            tags = SoundVectors.topIndices(SoundVectors.mean(tags, 50)),
            musicnn = SoundVectors.quantize(m),
            eat = SoundVectors.quantize(e),
        )
    }
}

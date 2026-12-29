

package iad1tya.echo.music

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.music.innertube.models.YouTubeLocale
import com.music.kugou.KuGou
import iad1tya.echo.music.constants.*
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.di.ApplicationScope
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.toInetSocketAddress
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.CrashHandler
import iad1tya.echo.music.utils.cipher.CipherDeobfuscator
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.isLoggedCookie
import iad1tya.echo.music.utils.localeAwareContext
import iad1tya.echo.music.utils.migrateEncryptedSecrets
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.shouldRecoverLibrarySyncOnStart
import iad1tya.echo.music.utils.shouldSyncOnCookieChange
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import timber.log.Timber
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.net.Proxy
import java.util.Locale
import javax.inject.Inject

/**
 * HALLAZGO-061: process-scoped coroutine access from any Context. The login completion must run
 * here (NOT in the LoginScreen's composition scope) so it survives the user leaving the screen
 * during the silent validation window — a composition-scoped launch was cancelled on disposal
 * and the library syncs never got enqueued.
 */
val Context.applicationScope: CoroutineScope
    get() = (applicationContext as App).applicationScope

@HiltAndroidApp
class App : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {

    override fun attachBaseContext(base: Context) {
        // Every Google account has its own library: the files of the one that just signed in go into place before anything is opened.
        if (isDefaultProcess(base.packageName)) iad1tya.echo.music.utils.AccountProfiles.resume(base.dataDir)
        // Guest mode: the profile is chosen before any database, DataStore or preference is opened.
        iad1tya.echo.music.utils.GuestProfile.init(base)
        // Row 1669: what a restore brought of what Aura learned goes into place before any of it is opened (the owner's only).
        if (!iad1tya.echo.music.utils.GuestProfile.active) {
            runCatching {
                iad1tya.echo.music.backup.LearnedBackup.applyPending(
                    java.io.File(base.dataDir, iad1tya.echo.music.backup.LearnedBackup.PENDING_DIR),
                    java.io.File(base.dataDir, "shared_prefs"),
                    base.filesDir,
                )
            }
        }
        super.attachBaseContext(localeAwareContext(base))
    }

    /**
     * WorkManager on-demand initialization fallback.
     *
     * Normally WorkManager is booted by androidx.startup's `InitializationProvider` (it IS in the merged
     * manifest — nothing removes it). But content providers are installed ONLY in the app's default process
     * and only when the process is not in restricted-backup mode, while [onCreate] runs in EVERY process:
     * `:crash` (CrashActivity) and `:phoenix` (ProcessPhoenix's restart trampoline). In those processes the
     * initializer never ran, and `WorkManager.getInstance()` threw
     * "WorkManager is not initialized properly … your Application does not implement Configuration.Provider",
     * which [scheduleNonCriticalWork] then swallowed into a log line.
     *
     * Implementing this interface is the supported on-demand-initialization path: `getInstance()` can now
     * initialize itself from any process/state instead of throwing. The configuration is deliberately the
     * DEFAULT one — identical to what `WorkManagerInitializer` builds — so behaviour in the default process
     * is bit-for-bit unchanged. NOTE: no custom WorkerFactory here on purpose; this project does NOT depend
     * on `androidx.hilt:hilt-work` and none of its workers are `@HiltWorker` — they are plain
     * `CoroutineWorker`s that reach singletons through Hilt `EntryPoints`, so the default factory is correct.
     */
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    // Same @Singleton the MusicService DSP observes — used once at startup to seed the default EQ tuning.
    // dagger.Lazy so App member-injection does NOT eagerly construct it on the MAIN thread (its init reads +
    // JSON-parses the saved profiles). We warm it off-main in onCreate instead; the DSP observer collects a
    // StateFlow, so a slightly-later first emission is fine.
    @Inject
    lateinit var eqProfileRepository: dagger.Lazy<iad1tya.echo.music.eq.data.EQProfileRepository>

    // dagger.Lazy so App member-injection does NOT construct DownloadUtil (and, transitively, the two
    // @PlayerCache/@DownloadCache SimpleCache singletons) on the MAIN thread. Each SimpleCache constructor
    // synchronously scans its whole cache dir — the ~1-minute cold-start freeze. We force construction OFF the
    // main thread in onCreate, so the Activity's later @Inject DownloadUtil gets the ready singleton cheaply.
    @Inject
    lateinit var downloadUtilLazy: dagger.Lazy<iad1tya.echo.music.playback.DownloadUtil>

    @Inject
    lateinit var syncUtils: SyncUtils

    // Row 881: dagger.Lazy so member injection does not build the scanner (and the database) on the main thread.
    @Inject
    lateinit var localLibraryAutoScan: dagger.Lazy<iad1tya.echo.music.localmedia.LocalLibraryAutoScan>

    override fun onCreate() {
        super.onCreate()

        // Guest mode: every request runs signed out (the owner's cookie stays stored, untouched); back in the owner's
        // profile, the last guest's files are deleted.
        if (iad1tya.echo.music.utils.GuestProfile.active) {
            YouTube.signedOutOnly = true
        } else {
            applicationScope.launch(Dispatchers.IO) { iad1tya.echo.music.utils.GuestProfile.discardGuestData(this@App) }
        }

        // Durable push of the user's own taps (unlike, "No me gusta", un-save, library removal) to their
        // account: remember the context and, off the main thread, re-arm the retry if something is pending.
        iad1tya.echo.music.utils.AccountPush.init(this)
        iad1tya.echo.music.devicesync.FollowTaps.install(filesDir)

        // Seed the process-wide image-cache-size mirror synchronously from a cheap SharedPreferences copy
        // (NOT DataStore) so newImageLoader() — which Coil invokes lazily on the main thread at first image
        // load — can read it without a blocking DataStore read. The authoritative DataStore value re-seeds
        // this (and refreshes the SharedPreferences copy) once initializeSettings() runs; see below.
        seedImageCacheSizeMirror(this)


        // BETA-042 BOOT DIAGNOSTICS (owner reports 2026-09-05: Spotify/micro/cache keep
        // "siguiend igual" after BETA-041). One snapshot at every cold start so the app.log
        // the owner shares already has the version, permissions and capabilities the first
        // reply needs. Values only, no user data, regola 4 AGENTS.
        // Off the main thread (registry 395): it does a blocking DataStore read (disk + Keystore decrypt) and a
        // PackageManager query, on the path to the first frame, for the sake of one log line. On a slow phone that is
        // tens of milliseconds of a frozen splash; the line only moves a few ms later in app.log.
        applicationScope.launch(Dispatchers.IO) { logBootDiagnostics() }
        // Phase A of the Worker plan: install the last good signed config, refresh it at most every 6 h. With no address set
        // (the default) this contacts nothing.
        applicationScope.launch(Dispatchers.IO) { runCatching { iad1tya.echo.music.edge.EdgeClient.start(this@App) } }

        // NOTE: do NOT add a destructive deleteDatabase("song.db") on startup. The Room schema has
        // complete migration coverage (see MusicDatabase), so wiping the DB only erases the user's
        // history/stats/playlists/downloads. The old one-time `cleared_db_v5` wipe was removed.


        CrashHandler.install(this)

        // ¿Hay red? Una sola respuesta para todo el proceso, y desde el arranque, porque el modo sin
        // conexión automático (punto 4 del dueño) la lee desde la interfaz. Registrar el callback aquí
        // y no en cada pantalla evita tener cuatro observadores diciendo lo mismo.
        NetworkState.start(this)

        // Deterministic safety net for the media3 ForegroundServiceStartNotAllowedException crash (async
        // notification-bitmap startForeground on the main looper, which the MediaSessionService.Listener
        // doesn't catch). Installed right after CrashHandler so it's the inner guard for that one exception
        // family, while everything else still reaches CrashHandler.
        iad1tya.echo.music.utils.MainThreadCrashGuard.install()


        CipherDeobfuscator.initialize(this)

        // LOCAL CIPHER TIER for PipePipe (SimpMusic v2.0.0 model): register Aura's own decoder so
        // sig/n challenges are solved on-device first; on any gap it throws and PipePipe falls
        // through to its server → BravePipe, keeping the extraction chain alive through rotations.
        iad1tya.echo.music.utils.cipher.PipePipeLocalCipherDecoder.initialize(this)
        com.music.innertube.NewPipeExtractor.localDecoderRegistrar =
            { iad1tya.echo.music.utils.cipher.PipePipeLocalCipherDecoder.reRegister() }

        if (iad1tya.echo.music.BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
        iad1tya.echo.music.utils.AppLogger.plant(this)
        // Row 508: the animated-cover module reports its token / HTTP outcomes (status words and counts only) to the shared log.
        iad1tya.echo.music.canvas.AppleCanvasDiagnostics.sink = { Timber.tag("CANVAS").i(it) }

        // Scrobbling (Last.fm): load the API credentials once at startup so the settings-screen login and the
        // ScrobbleManager can talk to Last.fm. Keys come from BuildConfig (embedded, as Last.fm keys are meant
        // to be). No network happens here — scrobbling stays fully opt-in and only runs once the user connects.
        iad1tya.echo.music.utils.lastfm.LastFM.initialize(
            apiKey = iad1tya.echo.music.BuildConfig.LASTFM_API_KEY,
            secret = iad1tya.echo.music.BuildConfig.LASTFM_SECRET,
        )

        // HALLAZGO-053: Android 14+ refuses Visualizer init (ERROR_NO_INIT, -3) without
        // RECORD_AUDIO. The hub gates its attach on the live permission state; wire that state
        // here so the EQ meter can show the "grant microphone" hint instead of a throw storm.
        iad1tya.echo.music.ui.newui.AuraVisualizerHub.recordAudioGrantedProvider = {
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        }

        applicationScope.launch {
            try {
                initializeSettings()
            } finally {
                eqStartupDefaultsDone.complete(Unit) // row 1253: also when it threw before the EQ defaults
            }
            observeSettingsChanges()
        }

        // Non-critical background scheduling (weekly Release Radar + weekly app-update check). On genuinely weak
        // (LOW-tier) devices, DEFER it a few seconds so it doesn't compete with first-frame work on cold start —
        // it still runs, just after the UI is up. The tier check is the cached, cheap CPU/RAM signal (NO
        // DataStore/disk read on the main-thread cold-start path).
        // Owner 2026-12-21 («la mejor experiencia en todos los dispositivos»): off the main thread on EVERY tier, as the LOW path
        // already ran it. On MID/HIGH it used to run inline here: the first WorkManager.getInstance (its whole
        // initialisation), the radar's SharedPreferences file read from disk and a dozen enqueue calls, all before
        // the first frame. WorkManager and SharedPreferences are thread-safe; nothing below waits for it.
        val lowTier = iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        applicationScope.launch(Dispatchers.Default) {
            if (lowTier) kotlinx.coroutines.delay(3000)
            scheduleNonCriticalWork()
        }

        // ── DEFAULT PROCESS ONLY, FROM HERE DOWN ──────────────────────────────────────────────────────
        // onCreate runs in EVERY process: `:crash` (CrashActivity) and `:phoenix` (the restart trampoline),
        // both throwaway and both alive for seconds. Everything below is heavyweight startup work that a
        // throwaway process must never do, and one item is outright unsafe there:
        //
        //   downloadUtilLazy.get() constructs the @PlayerCache and @DownloadCache SimpleCache singletons.
        //   media3 guards a cache directory against a second instance only WITHIN a process (a static set
        //   of locked dirs), so nothing stopped `:crash`/`:phoenix` from opening the SAME cache dirs and
        //   the SAME StandaloneDatabaseProvider while the still-running main process held them — two
        //   writers on one cache index. That risks a corrupted index, i.e. downloads and cached songs
        //   going missing or failing to play, precisely at the moment the app is already crashing.
        //
        // The rest is waste with a real cost the owner tracks: a full scan of both cache dirs, a native
        // .so load, a network refresh and two never-ending Flow collectors — battery and heat spent by a
        // process that is about to die. scheduleNonCriticalWork() above keeps its own identical guard.
        if (!isDefaultProcess()) return

        applicationScope.launch(Dispatchers.IO) { iad1tya.echo.music.utils.AccountProfiles.identify(this@App) }

        // HALLAZGO-060 (diferido de la fila 178) + auditoría de latencia de entrada: un ÚNICO colector
        // de proceso publica cada emisión del DataStore de ajustes en PrefsBridge, para que las ~640
        // semillas de rememberPreference y las lecturas calientes del servicio lean sin runBlocking.
        // Primero de la zona de proceso por defecto a propósito: cuanto antes llegue la primera emisión
        // (disco + descifrado memoizado de EncryptedSecretsDataStore), antes deja de bloquear Main la
        // semilla. Es el único colector infinito nuevo y vive solo en el proceso por defecto (el guard
        // de arriba lo excluye de :crash/:phoenix — la razón documentada en el bloque anterior).
        // C3: a single DataStore failure used to end this collector for the life of the process (hot reads
        // then serve frozen settings) with nothing in app.log. Bounded retry, logged without the message.
        // The last published snapshot is kept on purpose: nulling it would push Main back onto
        // runBlocking reads (row 56 ANR).
        applicationScope.launch(Dispatchers.IO) {
            var attempt = 0
            while (true) {
                val failure = runCatching {
                    applicationContext.dataStore.data.collect {
                        iad1tya.echo.music.utils.PrefsBridge.publish(it)
                        resetImageLoaderIfLeanWasStale()
                    }
                }.exceptionOrNull() ?: break
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                attempt++
                Timber.w(
                    "PREFS_BRIDGE collector failed (attempt %d/%d): %s",
                    attempt, 5, iad1tya.echo.music.utils.privacySafeSummary(failure),
                )
                if (attempt >= 5) break
                kotlinx.coroutines.delay(5_000L)
            }
        }

        // Owner 2026-10-06 — the songs known to be unavailable (hidden from lists, never queued). One small
        // SharedPreferences read, off the main thread; until it lands nothing is hidden (fail-open).
        applicationScope.launch(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.utils.UnavailableSongs.init(applicationContext) }
        }

        // Owner 2026-12-26: what is marked «No recomendar» is hidden from every list ([NotRecommended.live]).
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                iad1tya.echo.music.dislike.NotRecommended.follow(
                    iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(this@App),
                    MusicDatabaseEntryPoint.get(this@App),
                )
            }
        }

        // Row 990: move the covers out of cacheDir here, off the main thread, before the first image needs them.
        applicationScope.launch(Dispatchers.IO) { if (imageCacheSizeMb() != 0) imageDiskCacheDir() }

        // Best-effort background refresh of the self-healing player configs (owner-hosted JSON). Idempotent
        // and network-optional: on failure the app keeps its built-in hardcoded configs. Never throws. Lets
        // a YouTube cipher rotation be fixed by publishing one config, with no app update.
        applicationScope.launch(Dispatchers.IO) {
            // Load any previously-fetched configs from disk FIRST (off the main thread now — it reads + parses a
            // JSON cache), so a cached config resolves on the first stream extraction even offline; then refresh.
            iad1tya.echo.music.utils.cipher.RemotePlayerConfig.loadCache(applicationContext)
            iad1tya.echo.music.utils.cipher.RemotePlayerConfig.refresh(applicationContext)

            // Same self-healing pattern for song recognition: load any cached override first (so it's
            // active on the first recognition even offline), then refresh. Inert until the owner
            // publishes shazam_recognition_config.json — cures a Shazam rotation with no app update.
            iad1tya.echo.music.recognition.RemoteRecognitionConfig.loadCache(applicationContext)
            iad1tya.echo.music.recognition.RemoteRecognitionConfig.refresh(applicationContext)
        }

        // HALLAZGO-013 (2026-08-25): migración one-time y nunca destructiva — las credenciales que
        // el DataStore de ajustes guardaba en plaintext (cookie de Google, sp_dc de Spotify, sesión
        // de Last.fm, tokens menores) se cifran en reposo con una clave Keystore ligada al
        // dispositivo. Lecturas/escrituras siguen siendo transparentes (EncryptedSecretsDataStore)
        // y settings.preferences_pb no viaja en ningún backup, así que no hay nada que perder. Sin
        // Keystore disponible (raro) esto es un no-op y los valores siguen en plaintext.
        applicationScope.launch(Dispatchers.IO) {
            runCatching { applicationContext.migrateEncryptedSecrets() }
        }

        // Cold-start freeze fix: force the two @PlayerCache/@DownloadCache SimpleCache singletons (via DownloadUtil,
        // which depends on both) OFF the main thread here, BEFORE the Activity's @Inject DownloadUtil forces them
        // during its onCreate. Each SimpleCache constructor synchronously scans its whole cache dir; done here the
        // scan runs on IO and the Activity gets the ready @Singleton cheaply. Warm the EQ repo (reads+parses saved
        // profiles) off-main too. Best-effort; never throws.
        applicationScope.launch(Dispatchers.IO) {
            runCatching { downloadUtilLazy.get() }
            runCatching { eqProfileRepository.get() }
            // ONE-SHOT ORPHAN PURGE (2026-09-04): every beta before the stable-videoId cache key
            // wrote listen bytes under `yt-stream-o-XXXX-<itag>` with the ROTATING stream id —
            // unreachable forever (the reader now keys on the real videoId), invisible to the
            // "En caché" list and un-evictable under the default unlimited setting. A real
            // videoId is EXACTLY 11 chars; the o-XXXX ids are ~26. One pass, one flag, never again.
            runCatching {
                if (dataStore.data.first()[iad1tya.echo.music.constants.StreamCacheOrphanPurgeAppliedKey] != true) {
                    val downloadUtil = downloadUtilLazy.get()
                    val orphans = downloadUtil.playerCache.keys.filter { key ->
                        iad1tya.echo.music.playback.StreamCacheKeys.isLegacyRotatingKey(key)
                    }
                    if (orphans.isNotEmpty()) {
                        orphans.forEach { runCatching { downloadUtil.playerCache.removeResource(it) } }
                        android.util.Log.i(
                            "App",
                            "StreamCache orphan purge: removed ${orphans.size} legacy yt-stream-o-* keys",
                        )
                    }
                    dataStore.edit { it[iad1tya.echo.music.constants.StreamCacheOrphanPurgeAppliedKey] = true }
                }
            }
        }

        // Preload the native Superpowered bridge off the main thread so the later CustomEqualizerAudioProcessor
        // init{} System.loadLibrary is a cheap no-op instead of a main-thread dlopen during the first player build.
        applicationScope.launch(Dispatchers.Default) {
            runCatching { System.loadLibrary("superpowered-bridge") }
        }

        // Import Android's own record of why previous processes died (API 30+). When the system kills the
        // app — low memory, ANR, native crash, an OEM battery manager — NO Java throwable is thrown, so
        // CrashHandler never runs and `last_crash.txt` stays empty: exactly the "se cerró sola, sin error"
        // report with nothing to diagnose. This reads getHistoricalProcessExitReasons once per start and
        // mirrors the new records into logs/exit_reasons.txt (visible + shareable in Ajustes ▸ Registros).
        // On IO and never throws; a no-op below API 30 and in the `:crash`/`:phoenix` processes.
        applicationScope.launch(Dispatchers.IO) {
            iad1tya.echo.music.utils.ExitReasonReporter.collect(applicationContext)
        }

        // Keep the song-cache-size mirror (read by AppModule.providePlayerCache without a blocking DataStore read)
        // in sync with the authoritative DataStore value: the first emission seeds it, later changes refresh the
        // SharedPreferences copy for the next process start. Default -1 == unlimited, matching providePlayerCache.
        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[MaxSongCacheSizeKey] ?: DEFAULT_SONG_CACHE_SIZE_MB }
                .distinctUntilChanged()
                // Best-effort, matching the sibling startup coroutines: a DataStore read error must not crash
                // the process — just report it and stop mirroring for this session.
                .catch { reportException(it) }
                .collect { updateSongCacheSizeMirror(this@App, it) }
        }

        // Row 881: the local library follows MediaStore changes (event-driven, debounced; only for local-music users).
        applicationScope.launch(Dispatchers.IO) { runCatching { localLibraryAutoScan.get().ensureStarted() } }
        // Row 2010: finish an undone «No recomendar» that was cut short (reads one setting; nothing else when there is none).
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                iad1tya.echo.music.dislike.ArtistDrop.resume(
                    iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(this@App),
                    MusicDatabaseEntryPoint.get(this@App),
                )
            }
        }
    }

    /**
     * Schedules the non-critical periodic work: the weekly Release Radar check + one-time seed, and the weekly
     * app-update check. Idempotent (unique periodic work, UPDATE policy; the seed is once-per-install), so it is
     * safe to call every start. Extracted so perf-mode can defer it off the cold-start critical path (see onCreate).
     */
    private fun scheduleNonCriticalWork() {
        // Only the default process schedules. `App.onCreate` also runs in `:crash` and `:phoenix`, which are
        // throwaway processes: they have no androidx.startup provider (see [workManagerConfiguration]) and
        // they die within seconds. Booting a SECOND WorkManagerImpl there — plain `work-runtime` is not
        // multi-process aware — would have it contend with the real one on the same Room DB for nothing.
        // The default process still calls this on every start, so nothing is skipped for the user.
        if (!isDefaultProcess()) return

        // Row 994: «Ahorro de datos» on = the periodic refreshes below wait for Wi-Fi. This re-schedules them once the switch is
        // read, and again only when it changes (until then the calls below keep what the last session scheduled).
        applicationScope.launch(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.utils.BackgroundNetwork.follow(this@App) }
                .onFailure { onScheduleFailed(it, "Failed to follow Data Saver for background work") }
        }

        // Schedule the weekly Release Radar check (aligned to the next Friday morning).
        // Safe to call every start: it uses a unique periodic work item with UPDATE policy.
        runCatching { iad1tya.echo.music.releaseradar.ReleaseRadarWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule Release Radar worker") }
        // Seed the radar ONCE per install so a fresh install isn't empty before the first Friday drop.
        // NOT on every launch: the real Release Radar only refreshes weekly (the periodic worker above).
        runCatching { iad1tya.echo.music.releaseradar.ReleaseRadarWorker.seedOnceIfNeeded(this) }
            .onFailure { onScheduleFailed(it, "Failed to seed Release Radar") }
        // Row 1686: «Avisos de lanzamientos», a daily check (a no-op with the switch off, for the guest or without notification permission).
        runCatching { iad1tya.echo.music.releaseradar.ReleaseAlertWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule release alerts worker") }
        // Row 1687: «Resumen semanal», Sunday evening, local data only (a no-op with the switch off, for the guest or without permission).
        runCatching { iad1tya.echo.music.stats.WeeklySummaryWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule weekly summary worker") }
        // Row 1691: «Similitud por sonido», always on: only while charging and on a network (a no-op with listening history paused).
        runCatching { iad1tya.echo.music.sound.SoundAnalysisWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule sound analysis worker") }
        // Row 1907: his sessions' map, trained by the same worker at night while charging (no network needed).
        runCatching { iad1tya.echo.music.sound.SoundAnalysisWorker.scheduleSongMap(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule song map training") }

        // Owner 2026-12-04: Last.fm out of the code. The taste import's worker is gone: drop the work items older versions queued,
        // and the user's Last.fm artist map they cached (the keys stay declared; only the stored values go).
        runCatching {
            androidx.work.WorkManager.getInstance(this).cancelUniqueWork("lastfm_taste_daily")
            androidx.work.WorkManager.getInstance(this).cancelUniqueWork("lastfm_taste_now")
        }.onFailure { onScheduleFailed(it, "Failed to cancel the old Last.fm taste work") }
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                val cache = iad1tya.echo.music.constants.LastFmTasteCacheKey
                val fetchedAt = iad1tya.echo.music.constants.LastFmTasteFetchedAtKey
                val stored = dataStore.data.first()
                if (stored[cache] != null || stored[fetchedAt] != null) {
                    dataStore.edit {
                        it.remove(cache)
                        it.remove(fetchedAt)
                    }
                }
            }.onFailure { onScheduleFailed(it, "Failed to clear the old Last.fm taste cache") }
        }
        // ListenBrainz taste import (opt-in): keep its daily work queued only while the switch is ON (a switch restored ON
        // from a backup would otherwise never refresh). UPDATE policy: one item, safe every start.
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                val prefs = dataStore.data.first()
                if (
                    prefs[iad1tya.echo.music.constants.UseListenBrainzTasteKey] == true &&
                    !prefs[iad1tya.echo.music.constants.ListenBrainzTokenKey].isNullOrBlank()
                ) {
                    iad1tya.echo.music.reco.ListenBrainzTasteWorker.schedule(this@App)
                }
            }.onFailure { onScheduleFailed(it, "Failed to schedule ListenBrainz taste worker") }
        }

        // Schedule the daily "Recomendado para ti (IA)" playlist refresh (opt-in; the worker no-ops unless
        // its toggle is ON). Idempotent unique periodic work with UPDATE policy — safe every start.
        runCatching { iad1tya.echo.music.reco.AutoRecoPlaylistWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule AI recommended playlist worker") }
        // If the opt-in is ON and the playlist is stale/missing (OEM Doze often delays the daily
        // PeriodicWork), kick a one-shot now so recommendations don't freeze for days.
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                iad1tya.echo.music.reco.AutoRecoPlaylistWorker.enqueueIfStale(this@App)
            }.onFailure { onScheduleFailed(it, "Failed to refresh stale AI recommended playlist") }
        }
        // «Descubrimiento semanal»: daily check, a no-op until the list is from an earlier week; plus the same cold-start kick.
        runCatching { iad1tya.echo.music.reco.WeeklyDiscoveryWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule weekly discovery worker") }
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                iad1tya.echo.music.reco.WeeklyDiscoveryWorker.enqueueIfStale(this@App)
            }.onFailure { onScheduleFailed(it, "Failed to refresh stale weekly discovery playlist") }
        }

        // Schedule the weekly app-update check (notifies once per new version when one is found).
        runCatching { iad1tya.echo.music.echomusic.updater.UpdateCheckWorker.schedule(this) }
            .onFailure { onScheduleFailed(it, "Failed to schedule update-check worker") }

        // Whole-library YouTube Music sync (likes, playlists, subscriptions, upload). Cadence lives
        // in DataStore (default every 3 days). Re-asserted every start so a missed schedule after
        // an OEM kill or a first-run default actually exists in WorkManager, not only on the screen.
        // IO: scheduleFromPrefs reads DataStore via runBlocking — never on the main thread.
        applicationScope.launch(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.utils.YtmAutoSyncWorker.scheduleFromPrefs(this@App) }
                .onFailure { onScheduleFailed(it, "Failed to schedule YouTube Music library sync") }
            runCatching { iad1tya.echo.music.spotifyimport.SpotifyAutoSyncWorker.scheduleFromPrefs(this@App) }
                .onFailure { onScheduleFailed(it, "Failed to schedule Spotify auto-sync") }
            // Row 2293: the queue is the phone's, and another account turning its own copies off took these out of it.
            runCatching { iad1tya.echo.music.backup.AutoBackupWorker.scheduleFromPrefs(this@App) }
                .onFailure { onScheduleFailed(it, "Failed to schedule the automatic backup") }
        }
    }

    /**
     * A scheduling failure must never be a silent, permanently-dead feature again. [scheduleNonCriticalWork]
     * already re-runs on every app start (so the next launch retries by itself — no retry loop is added
     * here), but a failure used to exist only as a logcat line nobody reads. Route it through
     * [reportException] as well so it lands in the crash reporter / AppLogger and is actually visible.
     */
    private fun onScheduleFailed(t: Throwable, message: String) {
        Timber.e(t, message)
        reportException(t)
    }

    /**
     * True only in the app's main process. `:crash` (CrashActivity) and `:phoenix` (ProcessPhoenix) run the
     * same [App] class but are short-lived helpers. Falls back to `/proc/self/cmdline` below API 28, where
     * [getProcessName] does not exist; if the name cannot be determined we assume the default process, which
     * preserves the previous (always-schedule) behaviour.
     */
    private fun isDefaultProcess(appPackage: String = packageName): Boolean {
        val name =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching { getProcessName() }.getOrNull()
            } else {
                runCatching {
                    java.io.File("/proc/self/cmdline").readText().trim { it <= ' ' }
                }.getOrNull()
            }
        return name.isNullOrEmpty() || name == appPackage
    }

    /**
     * Best-effort memory-pressure relief for weak boxes (1-2 GB Android-TV / car units): under memory pressure,
     * drop Coil's in-RAM image cache so the process survives instead of being killed. GATED to perf-mode /
     * LOW-tier devices — on CAPABLE devices this is a no-op (nothing changes: their warm image cache is kept).
     * The LOW-tier check is cached & cheap and short-circuits before the perf-mode flag read. Never throws.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // The process may be killed next: get the buffered log lines to disk now (registry row 731).
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            iad1tya.echo.music.utils.AppLogger.flush()
        }
        // Owner 2026-12-03 (an OutOfMemoryError): the discovery and artist-list session caches are network answers read again on
        // demand; under real pressure (matched by value, as MusicService.onTrimMemory does) they go.
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            iad1tya.echo.music.utils.discovery.DiscoveryRepository.trimMemory()
            iad1tya.echo.music.viewmodels.ArtistListResolver.trimMemory(
                writeMatches = level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                    level == android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                    level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
            )
            // 2026-12-05 (low-end devices): the album, artist and playlist pages' session copies that only make the next visit faster.
            iad1tya.echo.music.viewmodels.AlbumViewModel.trimMemory()
            iad1tya.echo.music.viewmodels.ArtistViewModel.trimMemory()
            iad1tya.echo.music.viewmodels.OnlinePlaylistViewModel.trimMemory()
        }
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            // Respond on EVERY device, not just LOW-tier ones: the old gate meant a capable phone
            // ignored TRIM_MEMORY_RUNNING_CRITICAL entirely — the system asks for memory, the app frees
            // nothing, and the next step is the Low-Memory-Killer taking the process mid-song with no
            // dialog and no report (owner report).
            // But CRITICAL is a FOREGROUND callback: wiping the whole cache there throws away the cover
            // that is on screen, and re-decoding it (plus the queue thumbnails) allocates megabytes
            // WHILE the system is already critical — which invites the very kill we are avoiding. So a
            // capable device HALVES the cache; only a LOW-tier one clears it outright.
            val constrained =
                iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW ||
                    iad1tya.echo.music.utils.LeanMode.isOn()
            runCatching {
                val cache = SingletonImageLoader.get(this).memoryCache
                when {
                    constrained -> cache?.clear()
                    level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ->
                        cache?.trimToSize((cache.size / 2).coerceAtLeast(0L))
                    else -> Unit
                }
            }
        }
    }

    private suspend fun initializeSettings() {
        reseedAfterRestoreIfNeeded()
        val settings = dataStore.data.first()
        // Re-seed the image-cache-size mirror from the authoritative committed value (same 2048 fallback as
        // newImageLoader) and refresh the SharedPreferences copy so the next cold start seeds correctly. This
        // reuses the settings read above — no extra IO. StorageSettings updates the mirror synchronously on a
        // size change right before it resets the ImageLoader (see StorageSettings.kt).
        // If the cheap SharedPreferences seed used at cold start differed from the authoritative committed value
        // (first launch after update, or after a restore), the ImageLoader may have already been built with the
        // stale size — rebuild it once so the user's chosen disk-cache size (incl. 0 = disabled) takes effect this
        // session, not only the next one.
        val authoritativeImageCacheSize = settings[MaxImageCacheSizeKey] ?: DEFAULT_IMAGE_CACHE_SIZE_MB
        val imageCacheMirrorWasStale = imageCacheSizeMb() != authoritativeImageCacheSize
        updateImageCacheSizeMirror(this@App, authoritativeImageCacheSize)
        if (imageCacheMirrorWasStale) {
            runCatching { SingletonImageLoader.reset() }
        }
        // Seed the song-cache-size mirror synchronously from the authoritative committed value (reuses the
        // settings read above — no extra IO). On first launch after this update / after a device restore the
        // mirror is empty, so without this providePlayerCache would fall back to -1 (unlimited) and ignore the
        // user's configured size limit. Seeding it here (and the missing-key fallback in songCacheSizeMb) makes
        // the SimpleCache honor the configured limit from this session on.
        updateSongCacheSizeMirror(this@App, settings[MaxSongCacheSizeKey] ?: DEFAULT_SONG_CACHE_SIZE_MB)
        // 0.6.160: LocalAudioArtFetcher used to return MediaStore loadThumbnail BEFORE reading ID3 APIC,
        // so Coil disk-cached blank/generic glyphs for localaudioart: URIs. Drop those entries once so
        // upgraded installs re-decode the real embedded cover (same URI, different bytes).
        // 0.6.164: also bust caches after switching to encoded localaudioart://a/… models (#apic2).
        if (settings[iad1tya.echo.music.constants.LocalAudioArtApicV2AppliedKey] != true) {
            runCatching {
                val loader = SingletonImageLoader.get(this@App)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            runCatching {
                dataStore.edit {
                    it[iad1tya.echo.music.constants.LocalAudioArtApicV1AppliedKey] = true
                    it[iad1tya.echo.music.constants.LocalAudioArtApicV2AppliedKey] = true
                }
            }.onFailure { reportException(it) }
        } else if (settings[iad1tya.echo.music.constants.LocalAudioArtApicV1AppliedKey] != true) {
            runCatching {
                val loader = SingletonImageLoader.get(this@App)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            }
            runCatching {
                dataStore.edit { it[iad1tya.echo.music.constants.LocalAudioArtApicV1AppliedKey] = true }
            }.onFailure { reportException(it) }
        }
        // ── One-time default seeds & migrations ──────────────────────────────────────────────────────────────
        // Previously ~13 helpers each ran their own dataStore.edit{} (a startup write-storm that serialized behind
        // the DataStore actor and blocked main-thread reads; migratePlaybackDefaults even wrote on EVERY launch).
        // They are coalesced into single transactions here, each gated so an already-migrated device does ZERO
        // writes. Ordering, keys/values, guard flags and the two-phase "mark done only if applied" semantics are
        // preserved exactly (in one transaction the value+flag are atomic, which is strictly stronger). Cross-batch
        // reads that a prior migration wrote (e.g. HighPerformanceModeKey chained through perf-mode migrations) all
        // read the SHARED MutablePreferences `p`, matching the old commit-then-read chaining. The two migrations
        // with non-DataStore side effects stay SEPARATE: migrateAudioDefaultsV2 + migrateEqPreampDefaultV3
        // (EQ repo + echo_eq_prefs, two-phase on seed success / default bump) keep their position BETWEEN
        // the batches so Safe Volume's forced-ON still lands AFTER them,
        // and migrateLegacyIcon (PackageManager) runs last.

        // Batch A — every pure-DataStore seed/migration that runs BEFORE migrateAudioDefaultsV2, in original order.
        val seedStored = settings[iad1tya.echo.music.constants.SeedVersionKey]
        val seedLegacyApplied = settings[iad1tya.echo.music.constants.JrDefaultsAppliedKey] == true
        val batchAPending =
            iad1tya.echo.music.viewmodels.shouldReseed(seedStored, seedLegacyApplied, CURRENT_SEED_VERSION) ||
            seedStored == null ||
            settings[iad1tya.echo.music.constants.CanvasDefaultOnAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.HighPerfModeSeedAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PerfModeReseedV2AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PerfModeCapabilityV3AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.MiniPlayerDefaultBgAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.ThemeSystemDefaultAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.ThemeSystemOnlyV2AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PlaybackDefaultsV2AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PlaybackDefaultsV3AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PlaybackDefaultsV4AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PlaybackDefaultsV5AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.CrossfadeDefault9AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.Defaults0127AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.LiquidGlassHighTierV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.LiquidGlassInteractiveHighTierV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.MiniPlayerGlassUndoV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.MiniPlayerBlurDefaultV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.MiniPlayerGlowDefaultV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.MiniPlayerClassicGlassDefaultV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.Defaults0130CurveAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.Defaults0132GaplessOffAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.CrossfadeCurve1To4AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.LyricsBlurDefaultOnV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.LyricsEsLatamAutoTranslateV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.EnableExportAsMp3DefaultOnV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.AddToPlaylistLastUpdatedDefaultV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.ThemeAccentRepairV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PlayerBgHomeLookV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.TvCanvasOnV1AppliedKey] != true ||
            settings[iad1tya.echo.music.constants.PerformanceClassSeededKey] == null
        if (batchAPending) {
            runCatching {
                dataStore.edit { p ->
                    applySeedDefaults(p, settings)
                    applyCanvasDefaultOn(p, settings)
                    applyHighPerformanceModeSeed(p, settings)
                    // AFTER HighPerformanceModeSeed: undoes the over-aggressive force-ON (TV + ~4 GB phones).
                    applyPerfModeReseedV2(p, settings)
                    // AFTER PerfModeReseedV2: re-enables perf-mode on genuinely WEAK TV/car boxes it turned OFF.
                    applyPerfModeCapabilityV3(p, settings)
                    applyMiniPlayerDefaultBg(p, settings)
                    applyThemeSystemDefault(p, settings)
                    applyThemeSystemOnlyV2(p, settings)
                    applyPlaybackDefaults(p, settings)
                    applyLyricsBlurDefaultOnV1(p, settings)
                    applyLyricsEsLatamAutoTranslateV1(p, settings)
                    applyEnableExportAsMp3DefaultOnV1(p, settings)
                    applyAddToPlaylistLastUpdatedDefaultV1(p, settings)
                    // LAST, and reading `p` rather than `settings`, on purpose: applyPlaybackDefaults
                    // above is what writes LIQUID_GLASS into the mini-player key, so on the launch
                    // where BOTH run, the pre-edit snapshot still says DEFAULT and an undo reading
                    // `settings` would miss exactly the case it exists for.
                    applyMiniPlayerGlassUndoV1(p, settings)
                    // AFTER glass undo: historical Desenfoque (BLUR) default…
                    applyMiniPlayerBlurDefaultV1(p, settings)
                    // …then launch default Brillo animado (GLOW_ANIMATED) for unset/BLUR/DEFAULT.
                    applyMiniPlayerGlowDefaultV1(p, settings)
                    // Classic order: Liquid Glass on supported devices, Seguir el tema otherwise.
                    // AFTER glow so upgrades that still sit on GLOW_ANIMATED get the glass default.
                    applyMiniPlayerClassicGlassDefaultV1(p, settings)
                    // AFTER every seed (a fresh install seeds APPLE_MUSIC above): the Inicio look.
                    applyPlayerBgHomeLookV1(p, settings)
                    // Row 898: LAST and reading `p`, so the one-time tier seeds above count as already written.
                    applyPerformanceClassSeedV1(p)
                    // Row 987: AFTER the tier seeds above, which turn «Canvas (lienzo)» off on a low-tier TV.
                    applyTvCanvasOnV1(p, settings)
                }
            }.onFailure { reportException(it) }
        }

        // SEPARATE (EQ repo + echo_eq_prefs side effects, own two-phase commit on seed success).
        migrateAudioDefaultsV2(settings)
        // SEPARATE (same EQ side effects): bumps the seeded 0.0 preamp to the +3 dB default (owner
        // request, HALLAZGO-046). MUST run after migrateAudioDefaultsV2 so the seed exists first.
        migrateEqPreampDefaultV3(settings)
        // SEPARATE (same EQ side effects): lowers the +3 dB preamp default to the owner's final
        // +2 dB pick (2026-08-26). MUST run after migrateEqPreampDefaultV3 so a bump V3 just
        // applied is settled on +2 in the same launch.
        migrateEqPreampDefaultV4(settings)
        // SEPARATE (same EQ side effects): raises the +2.0 dB preamp default to the owner's
        // 2026-09-05 pick of +2.3 dB (Aura Hi-Res v2 directive). MUST run after
        // migrateEqPreampDefaultV4 so the V4 chain settling an install on +2.0 continues on
        // to +2.3 in the same launch.
        migrateEqPreampDefaultV5(settings)
        // SEPARATE (same EQ side effects): owner order 2026-09-16 settles the preamp on the single house
        // value (+2.2 dB) and rescues the installs that Safe Volume's old reset had left at 0.0. MUST run
        // after migrateEqPreampDefaultV5 so an install that chain just settled on +2.3 continues to +2.2
        // in the same launch.
        migrateEqPreampDefaultV6(settings)
        // SEPARATE (same EQ side effects): owner directive 2026-09-13 replaces the "Aura Hi-Res v2"
        // curve. MUST run after the V2 seed so a fresh install's seeded curve is already the new one.
        migrateAuraHiResV2CurveV2(settings)
        // SEPARATE (same EQ side effects): fila 357 — owner 2026-10-08 retired thirteen presets and made
        // "Aura Hi-Res v3" the default; an EQ still sitting on a retired curve moves to v3, once.
        migrateRetiredPresetsToV3(settings)
        // SEPARATE, LAST of the audio defaults: owner directive 2026-09-13 forces crossfade 8 s + preamp
        // +2.2 dB once for everyone, after every older writer so none of them can undo it.
        migrateAudioDefaults20260913(settings)
        // SEPARATE, LAST WORD on the preamp: owner directive 2026-09-25 raises it to +2.5 dB for everyone.
        // MUST run after migrateAudioDefaults20260913 so its +2.2 write can't undo this one.
        migratePreampDefault20260925(settings)
        // SEPARATE: owner order 2026-10-06 — phone-speaker protection and auto headroom OFF, once.
        migrateSoundProtectionsOff20261006(settings)
        // SEPARATE, LAST WORD on the crossfade length: fila 362 (owner 2026-10-09) — 6 s for everyone, once,
        // after every older writer (8 s directives) so none of them can undo it.
        migrateCrossfade6s20261009(settings)
        // SEPARATE, LAST WORD on the crossfade: owner 2026-12-17 — the smooth transition, 8 s, ON for everyone, once.
        migrateCrossfadeSmooth8s20261217(settings)
        // SEPARATE: owner 2026-12-18 — «Transición DJ» OFF for everyone, once, even if saved ON.
        migrateCrossfadeDjOff20261218(settings)
        // SEPARATE: row 799 (owner decision H16, 2026-11-24) — the glue compressor OFF once, even if saved ON.
        migrateGlueCompressorOff20261124(settings)

        // Establish, at most ONCE per install, where this data came from — and clean up after a
        // platform restore before anything is allowed to act on the restored rows. Must run before
        // batch B, which uses the answer to decide whether Aura may write to a Google account.
        //
        // The guard flag lives in the DataStore, which the backup rules exclude, so a restored install
        // arrives without it and this block runs again on the new phone. That is deliberate: that
        // launch is the only one that can tell the artist markers apart from this device's own.
        val originAlreadyResolved =
            settings[iad1tya.echo.music.constants.InstallOriginResolvedV1Key] == true
        val installOrigin = if (originAlreadyResolved) {
            // Already classified on an earlier launch. Nothing here re-runs, and the conservative
            // value is the one that forces no defaults.
            iad1tya.echo.music.utils.InstallOrigin.UPDATED
        } else {
            classifyInstallOrigin().also { origin ->
                Timber.i("Install origin: $origin")
                if (origin == iad1tya.echo.music.utils.InstallOrigin.RESTORED) {
                    untrustRestoredArtistMarkers()
                }
                runCatching {
                    dataStore.edit {
                        it[iad1tya.echo.music.constants.InstallOriginResolvedV1Key] = true
                        // Row 678: in the SAME transaction as the flag. Written later, a process death in between
                        // would make the next start classify this install as UPDATED and turn sync ON for a fresh one.
                        applyGoogleSyncDefaultsV1(it, origin == iad1tya.echo.music.utils.InstallOrigin.FRESH)
                    }
                }.onFailure { reportException(it) }
            }
        }

        // Row 912: a fresh install starts on «Aura Referencia» instead of the v3 seed written above, once.
        applyAuraReferenciaSeedV1(settings, installOrigin == iad1tya.echo.music.utils.InstallOrigin.FRESH)

        // Batch B — pure-DataStore migrations that MUST run AFTER migrateAudioDefaultsV2 (Safe Volume forced ON
        // wins over it). Both are two-phase in the original; in one transaction value+flag are written atomically,
        // so the flag is still never set without the value being applied.
        val batchBPending =
            settings[iad1tya.echo.music.constants.SafeVolumeDefaultOnAppliedKey] != true ||
            settings[iad1tya.echo.music.constants.InfinitePlaybackForcedOnKey] != true ||
            settings[iad1tya.echo.music.constants.SessionRefreshedFor104Key] != true ||
            settings[iad1tya.echo.music.constants.LyricsAppleDefaultFor104Key] != true ||
            settings[iad1tya.echo.music.constants.YtmUploadOptInV1AppliedKey] != true
        if (batchBPending) {
            // Only a genuinely blank slate counts as fresh. A RESTORED install is somebody moving
            // phones, not somebody setting Aura up, and must not have account writes switched on.
            val freshInstall = installOrigin == iad1tya.echo.music.utils.InstallOrigin.FRESH
            runCatching {
                dataStore.edit { p ->
                    applySafeVolumeDefaultOn(p, settings)
                    applyInfinitePlaybackOn(p, settings)
                    applySessionRefreshFor104(p, settings)
                    applyLyricsAppleDefaultFor104(p, settings)
                    applyLibraryUploadOptInV1(p, settings, freshInstall)
                }
            }.onFailure { reportException(it) }
        }
        // Row 678: before tryAutoSync below, which reads these values. Already done above on the launch that
        // classifies the install; this covers installs classified on an earlier launch (they get the old defaults).
        if (settings[iad1tya.echo.music.constants.GoogleSyncDefaultsV1AppliedKey] != true) {
            val freshInstall = installOrigin == iad1tya.echo.music.utils.InstallOrigin.FRESH
            runCatching {
                dataStore.edit { p -> applyGoogleSyncDefaultsV1(p, freshInstall) }
            }.onFailure { reportException(it) }
        }

        // Row 1210 (owner 2026-12-14): lrc.red first, then the word-by-word providers, then the rest — also on an order
        // saved from «Prioridad de proveedores», once. Which providers are on (their own switches) is not touched.
        if (settings[iad1tya.echo.music.constants.LyricsProviderOrderWordFirstV1AppliedKey] != true) {
            runCatching {
                dataStore.edit { p ->
                    val saved = p[iad1tya.echo.music.constants.LyricsProviderOrderKey].orEmpty()
                    if (saved.isNotBlank()) {
                        p[iad1tya.echo.music.constants.LyricsProviderOrderKey] =
                            iad1tya.echo.music.lyrics.LyricsProviderRegistry.wordFirstOrder(saved)
                    }
                    p[iad1tya.echo.music.constants.LyricsProviderOrderWordFirstV1AppliedKey] = true
                }
            }.onFailure { reportException(it) }
        }
        // Owner 2026-12-21: SimpMusic first, then the rest from best to worst — also on a saved order, once.
        if (settings[iad1tya.echo.music.constants.LyricsProviderOrderSimpMusicFirstV1AppliedKey] != true) {
            runCatching {
                dataStore.edit { p ->
                    val saved = p[iad1tya.echo.music.constants.LyricsProviderOrderKey].orEmpty()
                    if (saved.isNotBlank()) {
                        p[iad1tya.echo.music.constants.LyricsProviderOrderKey] =
                            iad1tya.echo.music.lyrics.LyricsProviderRegistry.wordFirstOrder(saved)
                    }
                    p[iad1tya.echo.music.constants.LyricsProviderOrderSimpMusicFirstV1AppliedKey] = true
                }
            }.onFailure { reportException(it) }
        }

        // SEPARATE (PackageManager component toggling; only acts when the removed Legacy Icon was enabled).
        // Owner 2026-12-01: «Aura Universal Pro» + his Sound settings for everyone, once, after every older audio migration.
        migrateUniversalProDefaults20261201(settings)
        // Row 2340 (owner 2026-12-29): «Headroom automático» ON once, after every older writer that turns it off.
        migrateAutoHeadroomOn20261229(settings)
        // Row 1228 (owner 2026-12-14): «Aura Universal Pro v2» + his Sound settings for everyone, once. MUST run after
        // migrateUniversalProDefaults20261201 and every older EQ/Sound writer so none of them can undo it.
        migrateUniversalProV2Defaults20261214(settings)
        eqStartupDefaultsDone.complete(Unit)

        migrateLegacyIcon(settings)
        val locale = Locale.getDefault()
        val languageTag = locale.language

        YouTube.locale = YouTubeLocale(
            // Forcing "es" blanks out locale.country, so derive the region from the real device locale
            // (systemRegionCode) — otherwise everyone fell back to "US" for explore/charts.
            gl = settings[ContentCountryKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.country.takeIf { it in CountryCodeToName }
                ?: iad1tya.echo.music.utils.systemRegionCode().uppercase().takeIf { it in CountryCodeToName }
                ?: "US",
            hl = settings[ContentLanguageKey]?.takeIf { it != SYSTEM_DEFAULT }
                ?: locale.language.takeIf { it in LanguageCodeToName }
                ?: languageTag.takeIf { it in LanguageCodeToName }
                ?: "en"
        )

        if (languageTag == "zh-TW") {
            KuGou.useTraditionalChinese = true
        }

        if (settings[ProxyEnabledKey] == true) {
            val username = settings[ProxyUsernameKey].orEmpty()
            val password = settings[ProxyPasswordKey].orEmpty()
            val type = settings[ProxyTypeKey].toEnum(defaultValue = Proxy.Type.HTTP)

            if (username.isNotEmpty() || password.isNotEmpty()) {
                if (type == Proxy.Type.HTTP) {
                    YouTube.proxyAuth = Credentials.basic(username, password)
                } else {
                    Authenticator.setDefault(object : Authenticator() {
                        override fun getPasswordAuthentication(): PasswordAuthentication =
                            PasswordAuthentication(username, password.toCharArray())
                    })
                }
            }
            try {
                settings[ProxyUrlKey]?.let {
                    YouTube.proxy = Proxy(type, it.toInetSocketAddress())
                    // Registry row 864: on Android 17 a LAN proxy without ACCESS_LOCAL_NETWORK fails every request, as if
                    // offline. Own launch: the check may resolve DNS. No address in the log (rule 4).
                    applicationScope.launch(Dispatchers.IO) {
                        if (iad1tya.echo.music.playback.LocalNetworkAccess.proxyNeedsPermission(this@App, it)) {
                            Timber.w("PROXY_LAN_BLOCKED local network permission not granted")
                            iad1tya.echo.music.playback.ActionNotices.postWhenShown(
                                iad1tya.echo.music.playback.ActionNotices.Kind.LAN_PROXY_NEEDS_PERMISSION,
                            ) { iad1tya.echo.music.playback.LocalNetworkAccess.proxyNeedsPermission(this@App, it) }
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@App, getString(R.string.failed_to_parse_proxy), Toast.LENGTH_SHORT).show()
                }
                reportException(e)
            }
        }

        // Default OFF: discovery browses (home/explore/new releases) load via the reliable guest
        // context. With it ON + a signed-in account, YouTube Music often returns an empty/limited
        // catalog for those feeds, so "Sugerencias"/"Álbum" looked broken only while logged in.
        // Account-specific calls (library, liked, playlists, artists) force setLogin=true regardless,
        // so they keep working. Users can still turn it on in Settings.
        YouTube.useLoginForBrowse = settings[UseLoginForBrowse] ?: false
        YouTube.ipVersion = settings[IpVersionKey]?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO

        // UseLoginForBrowse ON at cold start + signed in: run the same full sync path as manual
        // "Sincronizar todo" (includes LibraryUploadSync when includeUpload=true).
        // OWNER REPORT 2026-09-14 ("cada vez que entro a la app está sincronizando"): this ran the
        // whole library pull on EVERY cold start, ignoring the cadence the user picked. It now goes
        // through tryAutoSync, which honours that cadence (and "off").
        if (YouTube.useLoginForBrowse && !settings[InnerTubeCookieKey].isNullOrBlank()) {
            syncUtils.tryAutoSync()
        }

        // HALLAZGO-061: stuck-state recovery. Signed-in cookie but the liked-songs sync stamp was
        // never written = the login completion got cancelled before it enqueued the library syncs
        // (the exact state the owner's v2.0.11 log showed). Heal it once at cold start; after the
        // first completed sync the stamp is > 0 and this is a no-op forever.
        // Row 678: deliberately NOT gated on the download-sync switch. It only finishes the one-off pull the user
        // triggered by signing in (LoginScreen runs it whatever the switch says), so a fresh install whose login pull
        // was cancelled still gets its library; once the stamp is > 0 it never runs again.
        if (shouldRecoverLibrarySyncOnStart(isLoggedCookie(settings[InnerTubeCookieKey]), syncUtils.lastLikedSyncTimeMs())) {
            Timber.d("Cold start: logged-in account never synced its library, enqueueing recovery syncs (HALLAZGO-061)")
            syncUtils.syncLibraryAfterLogin()
        }

        val channel = NotificationChannel(
            "updates",
            getString(R.string.update_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.update_channel_desc)
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    /**
     * Row 1175: a restore never brings settings (row 15: the copy holds song.db and the EQ/appearance prefs, and an old copy's
     * settings.preferences_pb is never applied), so the settings here are this device's own. Re-seeding them, dropping
     * visitorData and switching the proxy off after every restore reset the user's crossfade, skip silence, dark mode, grid,
     * player and lyrics styles and proxy. Only a marker an older version left behind is removed.
     */
    private fun reseedAfterRestoreIfNeeded() {
        java.io.File(filesDir, iad1tya.echo.music.viewmodels.BackupRestoreViewModel.POST_RESTORE_REINIT_FLAG).delete()
    }

    /**
     * Seeds Aura Hi-Res Player's preferred defaults (player look, Spanish language) when the stored
     * seed version is older than [CURRENT_SEED_VERSION]. Version-gated (not per-feature booleans) so
     * an upgrade re-applies this version's defaults once. A restore never re-seeds: it keeps this
     * device's settings (row 1175). Pre-SeedVersion installs (legacy boolean guard set) are treated as seed v1
     * and simply recorded, so existing users' manual changes are NOT clobbered on upgrade.
     */
    private fun applySeedDefaults(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        val stored = settings[iad1tya.echo.music.constants.SeedVersionKey]
        val legacyApplied = settings[iad1tya.echo.music.constants.JrDefaultsAppliedKey] == true
        if (!iad1tya.echo.music.viewmodels.shouldReseed(stored, legacyApplied, CURRENT_SEED_VERSION)) {
            // Record the migration of a pre-SeedVersion install so we don't recompute every launch.
            if (stored == null) {
                p[iad1tya.echo.music.constants.SeedVersionKey] = CURRENT_SEED_VERSION
            }
            return
        }
        // E2: a LOW-capability device (by RAM/cores/perf-class, not brand) gets the heavy visuals OFF by
        // default on a FRESH install so it runs smooth/cool out of the box. Only affects defaults — the user
        // can still enable everything, and existing installs (already past this seed) are untouched.
        val lowEndDevice =
            iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        run {
            // "Inspirado en Apple Music" player. The toggle is ON when UseNewPlayerDesign == false AND
            // the player background is APPLE_MUSIC — seeding LIVE_MESH before made the switch *look* on
            // but not actually apply (it only kicked in after a manual off→on). Seed APPLE_MUSIC so it
            // works from first launch.
            p[iad1tya.echo.music.constants.PlayerBackgroundStyleKey] =
                iad1tya.echo.music.constants.PlayerBackgroundStyle.APPLE_MUSIC.name
            // Mini-player: Liquid Glass on glass-eligible devices, Seguir el tema otherwise (classic).
            // New UI remaps LIQUID_GLASS → GLOW_ANIMATED on the pill.
            val glassEligibleSeed = runCatching {
                iad1tya.echo.music.ui.component.isGlassEligible(this@App)
            }.getOrDefault(false)
            p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                if (glassEligibleSeed) {
                    iad1tya.echo.music.constants.PlayerBackgroundStyle.LIQUID_GLASS.name
                } else {
                    iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name
                }
            if (glassEligibleSeed) {
                p[iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey] = true
            }
            p[iad1tya.echo.music.constants.UseNewPlayerDesignKey] = false
            p[iad1tya.echo.music.constants.HidePlayerSliderKey] = true

            // Lyrics: Apple Music v2 animation + glow + blur on by default.
            p[iad1tya.echo.music.constants.LyricsAnimationStyleKey] =
                iad1tya.echo.music.constants.LyricsAnimationStyle.APPLE_V2.name
            p[iad1tya.echo.music.constants.LyricsGlowEffectKey] = true
            p[iad1tya.echo.music.constants.AppleMusicLyricsBlurKey] = true

            // Visuals: artist video + artist background video, and the cover "canvas"
            // animations (player + album) — ON by default on MID/HIGH; OFF by default on LOW-tier devices (E2)
            // so a fresh install on a weak phone is smooth and cool. Seeded ONLY when the key is still unset, so
            // a later seed-version bump never overrides a choice the user has made (and existing installs keep
            // their current values). The user can always toggle them in Settings.
            if (p[iad1tya.echo.music.constants.CanvasThumbnailAnimationKey] == null) {
                p[iad1tya.echo.music.constants.CanvasThumbnailAnimationKey] = !lowEndDevice
            }
            if (p[iad1tya.echo.music.constants.AlbumCanvasEnabledKey] == null) {
                p[iad1tya.echo.music.constants.AlbumCanvasEnabledKey] = !lowEndDevice
            }
            if (p[iad1tya.echo.music.constants.ShowArtistVideoKey] == null) {
                p[iad1tya.echo.music.constants.ShowArtistVideoKey] = !lowEndDevice
            }
            if (p[iad1tya.echo.music.constants.ShowArtistBackgroundVideoKey] == null) {
                p[iad1tya.echo.music.constants.ShowArtistBackgroundVideoKey] = !lowEndDevice
            }

            // High-Performance Mode: auto-ON ONLY on genuinely LOW-tier phones. NOT on Android TV: a television
            // is the premium large-screen experience (1080p video, home carousels, high-res covers) and perf-mode
            // would disable video mode + strip carousels. A genuinely weak TV box can still enable it manually.
            // Seeded only when unset, so a manual choice is never clobbered. When on it routes every
            // visual/decode/memory gate through the LOW path and disables video mode (audio only).
            if (p[iad1tya.echo.music.constants.HighPerformanceModeKey] == null) {
                p[iad1tya.echo.music.constants.HighPerformanceModeKey] = lowEndDevice
            }

            // Hide video songs is OFF by default (show video music too); only YouTube Shorts are
            // hidden by default.
            p[iad1tya.echo.music.constants.HideVideoSongsKey] = false
            p[iad1tya.echo.music.constants.HideYoutubeShortsKey] = true

            // Playback defaults (owner order, 0.6.127): smooth transition (crossfade) ON at 5s with curve 7
            // "Respiro profundo (pausa marcada)". Aligned with the CrossfadeRespiro5 forced migration and
            // migrateAudioDefaultsV2 — every crossfade-default writer must agree or ordering undoes it.
            p[iad1tya.echo.music.constants.CrossfadeEnabledKey] = true
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 5f
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4

            // Appearance follows the SYSTEM theme by default (user request): light/dark AUTO and the
            // system dynamic (Material You) colour theme ON — so a fresh install has ONLY the automatic
            // system theme selected, not a manual colour. The accent below is DefaultThemeColor, which is
            // exactly what the UI reads as "no manual colour picked".
            p[iad1tya.echo.music.constants.DarkModeKey] =
                iad1tya.echo.music.ui.screens.settings.DarkMode.AUTO.name
            // pureBlack MUST be false here: with darkMode=AUTO, leaving pureBlack=true lit up BOTH the
            // "Follow system" and "AMOLED" cards at once (they're independent in the UI). "System theme
            // only" means AUTO + no pure-black.
            p[iad1tya.echo.music.constants.PureBlackKey] = false
            // Seeded ONLY when still unset (same null-guard as the visual keys above), so a seed-version
            // bump or a restore never wipes a palette / dynamic-theme choice the user already made.
            if (p[iad1tya.echo.music.constants.DynamicThemeKey] == null) {
                p[iad1tya.echo.music.constants.DynamicThemeKey] = true
            }
            // The accent MUST be DefaultThemeColor: the whole appearance UI treats "accent ==
            // DefaultThemeColor" as "no manual colour picked" (AppearanceSettings.isUsingCustomColor gates
            // the dynamic-theme switch on it, ThemeScreen marks the selected swatch with it, and
            // echomusicTheme only turns on Material You when it matches). Seeding the old 0xFF36C5E0
            // literal meant the app permanently looked like the user had picked a custom colour: the
            // dynamic-theme switch never rendered and every swatch showed unselected. The legacy literal is
            // treated as "not a user choice" and corrected; any other stored colour is left untouched.
            // PURE null-guard: repairing the legacy literal is the one-time ThemeAccentRepairV1 block's job.
            // Doing it here too would re-fire on every future seed-version bump and silently overwrite a
            // user who genuinely picks that colour from the palette.
            if (p[iad1tya.echo.music.constants.SelectedThemeColorKey] == null) {
                p[iad1tya.echo.music.constants.SelectedThemeColorKey] =
                    iad1tya.echo.music.ui.theme.DefaultThemeColor.toArgb()
            }

            // Smaller library grid thumbnails (playlists/albums/artists) so the grid looks tidier.
            p[iad1tya.echo.music.constants.GridItemsSizeKey] =
                iad1tya.echo.music.constants.GridItemSize.SMALL.name

            // Spanish LATAM default, only if the user hasn't explicitly chosen a language.
            val current = p[iad1tya.echo.music.constants.AppLanguageKey]
            if (current == null || current == SYSTEM_DEFAULT) {
                p[iad1tya.echo.music.constants.AppLanguageKey] = "es-419"
            }
            p[iad1tya.echo.music.constants.SeedVersionKey] = CURRENT_SEED_VERSION
            // Keep legacy flags consistent for any code still reading them.
            p[iad1tya.echo.music.constants.JrDefaultsAppliedKey] = true
            p[iad1tya.echo.music.constants.SpanishDefaultAppliedKey] = true
        }
    }

    /**
     * Flip the cover "canvas" animations (player + album) OFF for existing installs too, once — they
     * were previously seeded ON. Gated by its own flag so it never disturbs anything else and never
     * repeats; users who want them can turn them back on (and the flag keeps that choice).
     */
    private fun applyThemeSystemDefault(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        // User request: appearance should start following the SYSTEM theme. Apply once (even on installs that
        // had the old forced-dark default), then remember so the user's later choice is respected.
        if (settings[iad1tya.echo.music.constants.ThemeSystemDefaultAppliedKey] == true) return
        p[iad1tya.echo.music.constants.DarkModeKey] =
            iad1tya.echo.music.ui.screens.settings.DarkMode.AUTO.name
        p[iad1tya.echo.music.constants.ThemeSystemDefaultAppliedKey] = true
    }

    /**
     * One-time (v2): force the clean "system theme only" state for EVERYONE on this update. The earlier
     * seed/migration could leave darkMode=AUTO together with pureBlack=true, which lit up BOTH the
     * "Follow system" and "AMOLED" cards at once. This resets to AUTO + pureBlack OFF + dynamic ON so the
     * user lands on the new system theme with exactly one selection. Runs once (own flag); afterwards the
     * user's later theme choices are respected.
     */
    private fun applyThemeSystemOnlyV2(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.ThemeSystemOnlyV2AppliedKey] == true) return
        p[iad1tya.echo.music.constants.DarkModeKey] =
            iad1tya.echo.music.ui.screens.settings.DarkMode.AUTO.name
        p[iad1tya.echo.music.constants.PureBlackKey] = false
        p[iad1tya.echo.music.constants.DynamicThemeKey] = true
        p[iad1tya.echo.music.constants.ThemeSystemOnlyV2AppliedKey] = true
    }

    /**
     * One-time: apply the requested playback defaults for EVERYONE on this update — smooth transition
     * (crossfade) ON at 9s, skip silence ON, and skip silence instantly ON. Runs once (own flag);
     * afterwards the user's later choices are respected.
     */
    private fun applyPlaybackDefaults(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        // V2 — initial playback defaults (once).
        if (settings[iad1tya.echo.music.constants.PlaybackDefaultsV2AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeEnabledKey] = true
            p[iad1tya.echo.music.constants.PlaybackDefaultsV1AppliedKey] = true
            p[iad1tya.echo.music.constants.PlaybackDefaultsV2AppliedKey] = true
        }
        // V3 — re-apply ONCE for existing users: 12 s + EQUAL-POWER crossfade (the old default was the
        // dip-prone LINEAR curve at 10 s, the "baja y de la nada sube" the user reported).
        if (settings[iad1tya.echo.music.constants.PlaybackDefaultsV3AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 12f
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 1
            p[iad1tya.echo.music.constants.PlaybackDefaultsV3AppliedKey] = true
        }
        // V4 — user asked for 10 s transitions; keep the EQUAL-POWER curve (no mid dip, chosen over
        // strict-linear). Re-apply ONCE for existing users (V3 had set 12 s).
        if (settings[iad1tya.echo.music.constants.PlaybackDefaultsV4AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 10f
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 1
            p[iad1tya.echo.music.constants.PlaybackDefaultsV4AppliedKey] = true
        }
        // V5 — smooth transition ("transición suave", EQUAL-POWER curve) ON. Re-apply ONCE for everyone.
        if (settings[iad1tya.echo.music.constants.PlaybackDefaultsV5AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeEnabledKey] = true
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 9f
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 1
            p[iad1tya.echo.music.constants.PlaybackDefaultsV5AppliedKey] = true
        }
        // V6 — best crossfade default is 9 s (equal-power). One-time, FRESH key so it re-applies even
        // for existing users whose V5 / AudioDefaultsV2 flags already landed the old 13 s value. Only
        // move users still on that previous 13 s DEFAULT; anyone who chose their own duration keeps it.
        // (Reads the pre-migration `settings` snapshot, exactly as before — NOT `p`.)
        if (settings[iad1tya.echo.music.constants.CrossfadeDefault9AppliedKey] != true) {
            if (settings[iad1tya.echo.music.constants.CrossfadeDurationKey] == 13f) {
                p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 9f
            }
            p[iad1tya.echo.music.constants.CrossfadeDefault9AppliedKey] = true
        }

        // Owner order (0.6.127): transition = 5s + curve 7 "Respiro profundo (pausa marcada)", FORCED
        // for EVERYONE once on this update ("sí o sí" — deliberately overwrites prior values; the user
        // can still change both in Ajustes afterwards and their choice then wins forever). Placed LAST
        // among the crossfade writers in this batch so it always has the final word; the fresh-install
        // seed and migrateAudioDefaultsV2 are aligned to the same values so ordering can't undo it.
        if (settings[iad1tya.echo.music.constants.Defaults0127AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 5f
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4
            p[iad1tya.echo.music.constants.SponsorBlockEnabledKey] = true
            p[iad1tya.echo.music.constants.PreventDuplicateTracksInQueueKey] = true
            p[iad1tya.echo.music.constants.Defaults0127AppliedKey] = true
        }

        // OWNER DIRECTIVE (2026-09-05): "APARTE LA DURACIÓN DEL DESVANECIMIENTO LA QUIERO EN 8
        // SEGUNDOS POR DEFECTO EN LA TRANSICIÓN DEL AUDIO" — 8 s crossfade duration, applied ONCE
        // for everyone on this update (the same "sí o sí" contract as Defaults0127 above; the
        // owner can still change it in Ajustes afterwards and that choice wins forever). Placed
        // AFTER Defaults0127 so it has the final word on this update; curve 4 stays untouched.
        if (settings[iad1tya.echo.music.constants.CrossfadeDefault8AppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeDurationKey] = 8f
            p[iad1tya.echo.music.constants.CrossfadeDefault8AppliedKey] = true
        }

        // Owner order (0.6.127): HIGH-tier (gama alta) glass-eligible devices get Liquid Glass ON — the
        // global "Activar Liquid Glass" switch AND the mini-player background — once per install.
        // isGlassEligible already encodes the hard safety gates (API 31+, not TV/car, Performance Mode
        // off, capable tier); we additionally require the HIGH tier per the owner's wording. Evaluated
        // on this device's current hardware; if not eligible the flag still sets (no re-evaluation churn)
        // and the user can always enable it by hand in Ajustes ▸ Apariencia ▸ Liquid Glass (Beta).
        if (settings[iad1tya.echo.music.constants.LiquidGlassHighTierV1AppliedKey] != true) {
            val glassHigh = runCatching {
                iad1tya.echo.music.ui.component.isGlassEligible(this@App) &&
                    iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this@App) ==
                    iad1tya.echo.music.utils.DeviceTier.HIGH
            }.getOrDefault(false)
            if (glassHigh) {
                p[iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey] = true
                // Do NOT write MiniPlayerBackgroundStyleKey here — owner default is Desenfoque (BLUR),
                // and forcing LIQUID_GLASS onto the mini was the complaint MiniPlayerGlassUndoV1 undoes.
            }
            p[iad1tya.echo.music.constants.LiquidGlassHighTierV1AppliedKey] = true
        }

        // 🔴 ORDEN DEL DUEÑO (2026-09-17): en gama alta, Liquid Glass Y "Cristal interactivo" encendidos
        // de fábrica, "para que tenga la mejor experiencia visual".
        //
        // CLAVE FRESCA a propósito: la de arriba ya está marcada en todo el que actualizó desde 0.6.127,
        // así que colgar esto de ella no se ejecutaría nunca. Misma lección que MiniPlayerGlassUndoV1.
        //
        // Se escriben las DOS claves. El maestro también, aunque la migración de arriba ya lo encendiera
        // en su día: quien la pasó en un teléfono de gama media y hoy está en uno de gama alta tiene el
        // flag puesto y el maestro apagado, y escribir solo el interactivo le dejaría un ajuste encendido
        // que no dibuja nada (la fila depende del maestro). Los tres interruptores por componente ya
        // vienen en `true` por defecto, así que con estos dos basta para que se vea.
        //
        // MISMO test que la migración de arriba, reutilizado literalmente en vez de reescrito: dos
        // definiciones de "gama alta" acabarían encendiendo una cosa y no la otra.
        if (settings[iad1tya.echo.music.constants.LiquidGlassInteractiveHighTierV1AppliedKey] != true) {
            val glassHigh = runCatching {
                iad1tya.echo.music.ui.component.isGlassEligible(this@App) &&
                    iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this@App) ==
                    iad1tya.echo.music.utils.DeviceTier.HIGH
            }.getOrDefault(false)
            if (glassHigh) {
                p[iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey] = true
                p[iad1tya.echo.music.constants.LiquidGlassInteractiveKey] = true
            }
            // El flag se marca SIEMPRE, también cuando el teléfono no es de gama alta: si no, cada
            // arranque volvería a evaluar la capacidad del dispositivo y a escribir en DataStore para
            // nada. Y marcarlo NO le cierra la puerta a nadie — el interruptor sigue en
            // Ajustes ▸ Apariencia ▸ Liquid Glass y lo que el usuario elija manda desde ese momento.
            p[iad1tya.echo.music.constants.LiquidGlassInteractiveHighTierV1AppliedKey] = true
        }

        // Owner order (0.6.130): the forced Respiro profundo default (0.6.127) has a BY-DESIGN -12dB
        // center valley that the owner hears as an unwanted gap between songs. His described shape —
        // both songs audible TOGETHER, outgoing lowering while the incoming rises, no space — is curve
        // 4 "Ascenso". Forced once; the 5s duration and every other 0.6.127 default stay untouched.
        if (settings[iad1tya.echo.music.constants.Defaults0130CurveAppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4
            p[iad1tya.echo.music.constants.Defaults0130CurveAppliedKey] = true
        }

        // Owner order (0.6.132): gapless same-album bypass OFF — every auto-advance gets the blend.
        if (settings[iad1tya.echo.music.constants.Defaults0132GaplessOffAppliedKey] != true) {
            p[iad1tya.echo.music.constants.CrossfadeGaplessKey] = false
            p[iad1tya.echo.music.constants.Defaults0132GaplessOffAppliedKey] = true
        }

        // Owner 2026-12-17: «Suave (igual potencia)» (curve 1) left the list — its gains are curve 4's. Whoever has it
        // stored moves to curve 4 «Cruce natural» once. Reads `p` (not `settings`) so the older writers above that put a
        // 1 into this same batch on a fresh install are moved too.
        if (settings[iad1tya.echo.music.constants.CrossfadeCurve1To4AppliedKey] != true) {
            if (p[iad1tya.echo.music.constants.CrossfadeCurveKey] == 1) p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4
            p[iad1tya.echo.music.constants.CrossfadeCurve1To4AppliedKey] = true
        }

        // 0.6.136 — repair the accent seeded by older builds. Every install up to 0.6.135 stored the
        // literal 0xFF36C5E0, which the appearance UI reads as "the user picked a custom colour": the
        // dynamic-theme switch never rendered and no palette swatch ever showed as selected. Correcting it
        // inside applySeedDefaults alone was DEAD CODE for upgrades (that function early-returns once the
        // stored seed version equals the current one), and bumping the seed version would re-apply every
        // other seeded default over the user's own choices. Hence a FRESH one-time key — the project rule
        // for forced default migrations. Only the exact legacy literal is touched; a real user colour is
        // left alone.
        if (settings[iad1tya.echo.music.constants.ThemeAccentRepairV1AppliedKey] != true) {
            val legacySeededAccent = 0xFF36C5E0.toInt()
            if (settings[iad1tya.echo.music.constants.SelectedThemeColorKey] == legacySeededAccent) {
                p[iad1tya.echo.music.constants.SelectedThemeColorKey] =
                    iad1tya.echo.music.ui.theme.DefaultThemeColor.toArgb()
            }
            p[iad1tya.echo.music.constants.ThemeAccentRepairV1AppliedKey] = true
        }
    }

    /**
     * One-time (V2): force the requested AUDIO DEFAULTS for EVERYONE on this update — EQ ON + house
     * preset + preamp, crossfade 5 s equal-power ("transición suave"), and Safe Volume ON. The seeded
     * house curve follows the owner's latest directive: 2026-09-05 seeds "Aura Hi-Res v2"
     * ("Aura Hi-Res v2", retired by fila 357 — fresh installs now seed [iad1tya.echo.music.eq.data.FactoryPreset.AURA_HI_RES_V3]) + preamp +2.3 dB; until 2026-09-04 the
     * seed was "Aura Hi-Res" (+2.0 dB, owner pick of 2026-08-26; before that "Audiophile"). Gated by
     * a FRESH key ([AudioDefaultsV2AppliedKey]) so it re-applies even for users whose per-feature flags were
     * already set by the brief 0.6.75/0.6.76 builds (a single EqAudiophileDefault boolean could only ever
     * apply ONCE per install, so bumping the version alone did NOT re-apply it — this new-key block fixes that).
     * Afterwards the user's own choices win. The EQ write hits BOTH the DSP source of truth (the injected
     * [eqProfileRepository] @Singleton the MusicService observer collects) AND the EQ screen's own prefs mirror
     * (echo_eq_prefs), matching exactly the profile the EQ ViewModel builds (id "echo_tuning", GRAPHIC bands).
     */
    private suspend fun migrateAudioDefaultsV2(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.AudioDefaultsV2AppliedKey] == true) return
        // Playback prefs (best-effort): crossfade 9 s equal-power ON, Safe Volume ON (default flipped to ON;
        // migrateSafeVolumeDefaultOn also forces it for users who already passed this gated migration).
        runCatching {
            dataStore.edit { p ->
                p[iad1tya.echo.music.constants.CrossfadeEnabledKey] = true
                // Aligned with the CrossfadeRespiro5 forced default (owner order, 0.6.127): this block
                // runs AFTER batch A on fresh installs, so mismatched values here would silently undo it.
                // 8 s (owner directive 2026-09-05, re-affirmed 2026-09-13): this seed runs AFTER the batch
                // that writes CrossfadeDefault8, so its old 5 s silently put every fresh install back on 5 s.
                // Fila 362: fresh installs start on the 6 s owner default.
                p[iad1tya.echo.music.constants.CrossfadeDurationKey] = iad1tya.echo.music.constants.CrossfadeDefaultSeconds
                p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4
                p[iad1tya.echo.music.constants.SafeVolumeEnabledKey] = true
            }
        }.onFailure { reportException(it) }
        val seeded = runCatching {
            // Never clobber an EQ the user already tuned. If echo_eq_prefs or the profile repo already
            // has content, only stamp the one-shot flag so later updates stay hands-off.
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasExistingPrefs = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") }
            val hasExistingProfiles = runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (hasExistingPrefs || hasExistingProfiles) {
                return@runCatching true
            }
            // Owner request 2026-09-05 (Aura Hi-Res v2 directive): fresh installs boot with the NEW
            // "Aura Hi-Res v2" house curve active (fila 357: now FactoryPreset.AURA_HI_RES_V3, so its
            // chip shows selected in the EQ grid). The 2026-08-26..09-04 seed was AURA_HI_RES; existing
            // installs are protected by the AudioDefaultsV2AppliedKey gate above, which returns before
            // this line for them, so only a device with NO EQ state at all lands here.
            // Fila 357: the house default is now "Aura Hi-Res v3" (owner 2026-10-08).
            val gains = iad1tya.echo.music.eq.data.FactoryPreset.AURA_HI_RES_V3.gains
            val bands = iad1tya.echo.music.ui.screens.equalizer.axion.buildEqBands(gains, IntArray(gains.size))
            val profile = iad1tya.echo.music.eq.data.SavedEQProfile(
                id = "echo_tuning",
                name = "JR Tuning",
                deviceModel = "Equalizer",
                bands = bands,
                autoBands = emptyList(),
                preamp = iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB.toDouble(),
                isCustom = false,
                isActive = true,
            )
            // DSP source of truth: MusicService collects combine(activeProfile, unsavedProfile){ unsaved ?: active }.
            eqRepo.saveProfile(profile)
            eqRepo.setUnsavedProfile(profile)
            eqRepo.setActiveProfile(profile.id)
            // EQ-screen UI mirror so the enabled toggle / sliders / preamp reflect the seeded Aura Hi-Res v2 tuning.
            val ed = eqPrefs.edit()
            ed.putBoolean("enabled", true)
            ed.putFloat("preampDb", iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB)
            gains.forEachIndexed { i, g -> ed.putFloat("band24_$i", g) }
            ed.apply()
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        // Only mark the one-time migration done when the seed actually succeeded, so a transient failure
        // (IO error / disk full / serialization) retries on the next launch instead of being silently
        // marked complete and leaving the EQ partially seeded forever.
        if (seeded) {
            dataStore.edit { it[iad1tya.echo.music.constants.AudioDefaultsV2AppliedKey] = true }
        }
    }

    /**
     * One-time (V3, HALLAZGO-046): raise the EQ preamp default from 0.0 to +3.0 dB (owner request) for
     * everyone still on the seeded default. Runs AFTER [migrateAudioDefaultsV2] so the seed it bumps
     * already exists on fresh installs (both writers agree on +3 — ordering cannot undo it). Users who
     * chose their own preamp (anything != 0.0) keep it. Writes BOTH the DSP source of truth (the profile
     * repo — [iad1tya.echo.music.playback.MusicService.currentEqPreampDb] prefers the profile over the
     * mirror) AND the `echo_eq_prefs` mirror the EQ screen reads, mirroring migrateAudioDefaultsV2.
     * Two-phase: the flag is only stamped when the write succeeded, so a failure retries next launch.
     * While NO EQ state exists yet (the V2 seed has not landed) it also retries instead of stamping,
     * so it can never race the seed into a half-applied EQ.
     */
    private suspend fun migrateEqPreampDefaultV3(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.EqPreampDefault3DbAppliedKey] == true) return
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val storedPreamp = eqPrefs.getFloat("preampDb", Float.NaN)
            if (!(storedPreamp.isNaN() || storedPreamp == 0.0f)) return@runCatching true
            // Repo first: the effective profile (unsaved ?: active) wins over the prefs mirror at runtime.
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && effective.preamp == 0.0) {
                val raised = effective.copy(preamp = 3.0)
                eqRepo.saveProfile(raised)
                eqRepo.setUnsavedProfile(raised)
                eqRepo.setActiveProfile(raised.id)
            }
            eqPrefs.edit().putFloat("preampDb", 3.0f).apply()
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.EqPreampDefault3DbAppliedKey] = true }
        }
    }

    /**
     * One-time (V4, owner request 2026-08-26): lower the EQ preamp default from +3.0 to +2.0 dB — the
     * owner tested +3 and wants the stock experience at +2. Runs AFTER [migrateEqPreampDefaultV3] so
     * an install V3 just raised to +3 settles on +2 in the same launch (both writers agree on +2 —
     * ordering cannot undo it). "Exactly +3.0" is treated as "still on the old default", the same
     * convention V3 used for 0.0; users who chose any other preamp keep it. Writes BOTH the DSP
     * source of truth (the profile repo — MusicService.currentEqPreampDb prefers the profile over the
     * mirror) AND the `echo_eq_prefs` mirror the EQ screen reads. Two-phase like V3: the flag is only
     * stamped on success, and while NO EQ state exists yet it retries instead of stamping.
     */
    private suspend fun migrateEqPreampDefaultV4(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.EqPreampDefault2DbAppliedKey] == true) return
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val storedPreamp = eqPrefs.getFloat("preampDb", Float.NaN)
            if (!(storedPreamp.isNaN() || storedPreamp == 3.0f)) return@runCatching true
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && effective.preamp == 3.0) {
                val lowered = effective.copy(preamp = 2.0)
                eqRepo.saveProfile(lowered)
                eqRepo.setUnsavedProfile(lowered)
                eqRepo.setActiveProfile(lowered.id)
            }
            eqPrefs.edit().putFloat("preampDb", 2.0f).apply()
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.EqPreampDefault2DbAppliedKey] = true }
        }
    }

    /**
     * One-time (V5, owner request 2026-09-05 — Aura Hi-Res v2 directive): raise the EQ preamp default
     * from +2.0 to +2.3 dB. Runs AFTER [migrateEqPreampDefaultV4] so the V3→V4 chain that settles an
     * install on +2.0 continues on to +2.3 in the same launch (all writers agree on +2.3 — ordering
     * cannot undo it). "Exactly +2.0" is treated as "still on the old default", the same convention the
     * V3/V4 migrations used for 0.0/+3.0; users who chose any other preamp keep it. Writes BOTH the DSP
     * source of truth (the profile repo — MusicService.currentEqPreampDb prefers the profile over the
     * mirror) AND the `echo_eq_prefs` mirror the EQ screen reads, mirroring V3/V4. Two-phase like V3/V4:
     * the flag is only stamped on success, and while NO EQ state exists yet it retries instead of
     * stamping.
     */
    private suspend fun migrateEqPreampDefaultV5(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.EqPreampDefault23DbAppliedKey] == true) return
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val storedPreamp = eqPrefs.getFloat("preampDb", Float.NaN)
            if (!(storedPreamp.isNaN() || storedPreamp == 2.0f)) return@runCatching true
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && effective.preamp == 2.0) {
                val raised = effective.copy(preamp = 2.3)
                eqRepo.saveProfile(raised)
                eqRepo.setUnsavedProfile(raised)
                eqRepo.setActiveProfile(raised.id)
            }
            eqPrefs.edit().putFloat("preampDb", 2.3f).apply()
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.EqPreampDefault23DbAppliedKey] = true }
        }
    }

    /**
     * One-time (V6, owner order 2026-09-16: *"el preamp quiero que esté +2.2 dB, y a veces cuando reviso
     * está en 0.0 dB"*): settle every install on [EqConstants.DEFAULT_PREAMP_DB], the single place the
     * house preamp is now written down.
     *
     * The "a veces" was real and it was ours. The value lived in four disagreeing places: the EQ screen
     * defaulted to +2.2, this migration chain walked it +2.2 → +3.0 → +2.0 → +2.3, and
     * `MusicService.resetEqPreamp` wrote 0.0 over it on every Safe Volume ON → OFF. Which number he found
     * depended on which had spoken last. That reset now lands on the house value instead, and this brings
     * the already-affected installs back.
     *
     * Two stored values count as "not chosen by the user" and are migrated: +2.3 (the V5 default this
     * replaces) and 0.0 (what the reset wrote). Any other preamp is a deliberate choice and is kept —
     * same convention as V3/V4/V5. Runs AFTER [migrateEqPreampDefaultV5] so an install the V4→V5 chain
     * just settled on +2.3 continues to +2.2 in the same launch. Two-phase like the others: the flag is
     * stamped only on success, and while no EQ state exists yet it retries instead of stamping.
     */
    private suspend fun migrateEqPreampDefaultV6(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.EqPreampDefault22DbAppliedKey] == true) return
        val house = iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val storedPreamp = eqPrefs.getFloat("preampDb", Float.NaN)
            val migratable = storedPreamp.isNaN() || storedPreamp == 2.3f || storedPreamp == 0.0f
            if (!migratable) return@runCatching true
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && (effective.preamp == 2.3 || effective.preamp == 0.0)) {
                val settled = effective.copy(preamp = house.toDouble())
                eqRepo.saveProfile(settled)
                eqRepo.setUnsavedProfile(settled)
                eqRepo.setActiveProfile(settled.id)
            }
            eqPrefs.edit().putFloat("preampDb", house).apply()
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.EqPreampDefault22DbAppliedKey] = true }
        }
    }

    /**
     * One-time (owner directive 2026-09-13: "la duración de transición por defecto sí o sí a 8 segundos y el
     * preamp en +2.2 dB, a todo el que le llegue esta actualización"). Forces BOTH for everyone once — the
     * same "sí o sí" contract as Defaults0127 / CrossfadeDefault8 — writing the preamp into the DSP source of
     * truth (profile repo) and the `echo_eq_prefs` mirror. The user can change either afterwards and that
     * choice then stands. Two-phase: the flag is stamped only when the write succeeded.
     */
    private suspend fun migrateAudioDefaults20260913(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.AudioDefaults20260913AppliedKey] == true) return
        val crossfadeOk = runCatching {
            dataStore.edit { it[iad1tya.echo.music.constants.CrossfadeDurationKey] = 8f }
        }.onFailure { reportException(it) }.isSuccess
        val preampOk = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            eqPrefs.edit().putFloat("preampDb", 2.2f).apply()
            val eqRepo = eqProfileRepository.get()
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && effective.preamp != 2.2) {
                val updated = effective.copy(preamp = 2.2)
                eqRepo.saveProfile(updated)
                eqRepo.setUnsavedProfile(updated)
                eqRepo.setActiveProfile(updated.id)
            }
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (crossfadeOk && preampOk) {
            dataStore.edit { it[iad1tya.echo.music.constants.AudioDefaults20260913AppliedKey] = true }
        }
    }

    /**
     * One-time (owner 2026-12-17, stable 2.0.76: «por default la transición suave esté sí o sí para todos los que reciban
     * la actualización en 8 segundos»): the «Transición suave» switch ON and
     * [iad1tya.echo.music.constants.CrossfadeDefaultSeconds] for everyone, once. The curve each user chose is kept.
     * Changing them afterwards in Ajustes wins.
     */
    private suspend fun migrateCrossfadeSmooth8s20261217(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.CrossfadeSmooth8sStableAppliedKey] == true) return
        runCatching {
            dataStore.edit {
                it[iad1tya.echo.music.constants.CrossfadeEnabledKey] = true
                it[iad1tya.echo.music.constants.CrossfadeDurationKey] = iad1tya.echo.music.constants.CrossfadeDefaultSeconds
                it[iad1tya.echo.music.constants.CrossfadeSmooth8sStableAppliedKey] = true
            }
        }.onFailure { reportException(it) }
    }

    /**
     * One-time (owner 2026-12-18: «La transición dj tiene que estar desactivada por default … para todos los usuarios en la futura
     * actualización»): «Transición DJ» OFF for everyone, once. Turning it on afterwards (Ajustes or the speaker's sheet) wins.
     */
    private suspend fun migrateCrossfadeDjOff20261218(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.CrossfadeDjOff20261218AppliedKey] == true) return
        runCatching {
            dataStore.edit {
                it[iad1tya.echo.music.constants.CrossfadeDjTransitionKey] = false
                it[iad1tya.echo.music.constants.CrossfadeDjOff20261218AppliedKey] = true
            }
        }.onFailure { reportException(it) }
    }

    /**
     * One-time (fila 362, owner 2026-10-09: *"el fundido cruzado lo quiero por default en 6 segundos"*): the
     * crossfade length goes to [iad1tya.echo.music.constants.CrossfadeDefaultSeconds] for everyone ONCE — same
     * "sí o sí" contract as the 8 s directive (CrossfadeDefault8) it replaces. The on/off switch and the curve
     * are untouched; changing the length afterwards in Ajustes wins forever.
     */
    private suspend fun migrateCrossfade6s20261009(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.CrossfadeDefault6AppliedKey] == true) return
        runCatching {
            dataStore.edit {
                it[iad1tya.echo.music.constants.CrossfadeDurationKey] =
                    iad1tya.echo.music.constants.CrossfadeDefaultSeconds
                it[iad1tya.echo.music.constants.CrossfadeDefault6AppliedKey] = true
            }
        }.onFailure { reportException(it) }
    }

    /**
     * One-time (owner directive 2026-09-25: "el preamp lo quiero en +2.5db por default activado"). Forces
     * the EQ preamp to [iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB] (+2.5 dB) for EVERYONE
     * once — same "sí o sí" contract as [migrateAudioDefaults20260913], run AFTER it so this is the last
     * word on the preamp value. Writes both the DSP source of truth (profile repo) and the
     * `echo_eq_prefs` mirror the EQ screen reads. Does NOT touch the EQ's own on/off switch — a user who
     * turned the whole equalizer off keeps it off, same restraint every preamp migration before this one
     * (V3..V6) already used; "activado" here means the preamp VALUE takes effect, not that the equalizer
     * itself gets force-enabled. The user can change the preamp afterwards and that choice then stands.
     */
    private suspend fun migratePreampDefault20260925(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.PreampDefault25DbAppliedKey] == true) return
        val house = iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            eqPrefs.edit().putFloat("preampDb", house).apply()
            val eqRepo = eqProfileRepository.get()
            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && effective.preamp != house.toDouble()) {
                val updated = effective.copy(preamp = house.toDouble())
                eqRepo.saveProfile(updated)
                eqRepo.setUnsavedProfile(updated)
                eqRepo.setActiveProfile(updated.id)
            }
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.PreampDefault25DbAppliedKey] = true }
        }
    }

    /**
     * One-time (owner order 2026-10-06: *"en la parte del sonido quiero desactivado por default proteger el
     * altavoz del teléfono y headroom automático"*). Both read defaults are now OFF, but a read default does
     * nothing for an install that already SAVED true — his own log shows `autoHeadroom=true` — so both are
     * written OFF exactly once. Afterwards the switches in Ajustes ▸ Sonido are his again.
     */
    private suspend fun migrateSoundProtectionsOff20261006(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.SoundProtectionsOff20261006AppliedKey] == true) return
        runCatching {
            dataStore.edit {
                it[iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey] = false
                it[iad1tya.echo.music.constants.AutoHeadroomEnabledKey] = false
                it[iad1tya.echo.music.constants.SoundProtectionsOff20261006AppliedKey] = true
            }
        }.onFailure { reportException(it) }
    }

    /**
     * One-time (row 799, owner decision H16 2026-11-24): the glue compressor's default became OFF in row 712, but a
     * read default does nothing for an install that SAVED it ON, so it is written OFF exactly once. Afterwards the
     * switch in Ajustes ▸ Sonido is the user's again.
     */
    private suspend fun migrateGlueCompressorOff20261124(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.GlueCompressorOff20261124AppliedKey] == true) return
        val wasOn = settings[iad1tya.echo.music.constants.GlueCompressorEnabledKey] ?: iad1tya.echo.music.constants.GlueCompressorDefault
        runCatching {
            dataStore.edit {
                it[iad1tya.echo.music.constants.GlueCompressorEnabledKey] = false
                it[iad1tya.echo.music.constants.GlueCompressorOff20261124AppliedKey] = true
            }
            Timber.i("GLUE_COMPRESSOR_OFF_ONCE was_on=%b", wasOn)
        }.onFailure { reportException(it) }
    }

    /**
     * One-time (owner directive 2026-09-13): the "Aura Hi-Res v2" house curve changed. Anyone whose live
     * EQ is STILL exactly the previous v2 curve (the seed or a tap on its chip) moves to the new curve, in
     * BOTH the DSP source of truth (profile repo) and the `echo_eq_prefs` mirror the EQ screen reads. Any
     * other EQ — a user-tuned curve, another preset — is left untouched. Two-phase like V3..V5: the flag
     * is only stamped on success, and while no EQ state exists yet it retries instead of stamping.
     */
    private suspend fun migrateAuraHiResV2CurveV2(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.AuraHiResV2Curve20260913AppliedKey] == true) return
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val previous = iad1tya.echo.music.eq.data.AURA_HI_RES_V2_PREVIOUS_GAINS
            // Fila 357: the v2 preset is retired; an EQ still on its oldest curve goes straight to v3.
            val current = iad1tya.echo.music.eq.data.FactoryPreset.AURA_HI_RES_V3.gains
            fun isPrevious(gains: List<Float>) = gains.size == previous.size &&
                gains.indices.all { kotlin.math.abs(gains[it] - previous[it]) < 0.05f }

            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && isPrevious(effective.bands.map { it.gain.toFloat() })) {
                val moved = effective.copy(
                    bands = effective.bands.mapIndexed { i, band -> band.copy(gain = current[i].toDouble()) },
                )
                eqRepo.saveProfile(moved)
                eqRepo.setUnsavedProfile(moved)
                eqRepo.setActiveProfile(moved.id)
            }
            val mirrored = previous.indices.map { eqPrefs.getFloat("band24_$it", Float.NaN) }
            if (isPrevious(mirrored)) {
                val ed = eqPrefs.edit()
                current.forEachIndexed { i, g -> ed.putFloat("band24_$i", g) }
                ed.apply()
            }
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.AuraHiResV2Curve20260913AppliedKey] = true }
        }
    }

    /**
     * One-time (fila 357, owner 2026-10-08): *"de los presets quiero que elimines todos los que digan Aura
     * Hi-Res, exceptuando Aura Hi-Res v3 … y de predeterminado dejas Aura Hi-Res v3"*. An EQ whose live curve is
     * STILL exactly one of the retired presets ([iad1tya.echo.music.eq.data.RETIRED_PRESET_GAINS] — including
     * the old house curves "Aura Hi-Res" and "Aura Hi-Res v2") moves to v3, in BOTH the DSP source of truth
     * (profile repo) and the `echo_eq_prefs` mirror the EQ screen reads. A user-tuned curve or a preset that
     * still exists is left untouched. Same two-phase contract as [migrateAuraHiResV2CurveV2]: stamped only on
     * success, and while no EQ state exists yet it retries instead of stamping.
     */
    private suspend fun migrateRetiredPresetsToV3(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.RetiredPresetsToV3AppliedKey] == true) return
        val applied = runCatching {
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            val eqRepo = eqProfileRepository.get()
            val hasAnyEqState = eqPrefs.contains("enabled") || eqPrefs.contains("preampDb") ||
                eqPrefs.all.keys.any { it.startsWith("band") } ||
                runCatching { eqRepo.getAllProfiles().isNotEmpty() }.getOrDefault(false)
            if (!hasAnyEqState) return@runCatching false
            val target = iad1tya.echo.music.eq.data.FactoryPreset.AURA_HI_RES_V3.gains
            fun isRetired(gains: List<Float>) =
                iad1tya.echo.music.eq.data.isRetiredPresetCurve(gains.toFloatArray())

            val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
            if (effective != null && isRetired(effective.bands.map { it.gain.toFloat() })) {
                val moved = effective.copy(
                    bands = effective.bands.mapIndexed { i, band -> band.copy(gain = target[i].toDouble()) },
                )
                eqRepo.saveProfile(moved)
                eqRepo.setUnsavedProfile(moved)
                eqRepo.setActiveProfile(moved.id)
            }
            val mirrored = target.indices.map { eqPrefs.getFloat("band24_$it", Float.NaN) }
            if (isRetired(mirrored)) {
                val ed = eqPrefs.edit()
                target.forEachIndexed { i, g -> ed.putFloat("band24_$i", g) }
                ed.apply()
            }
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (applied) {
            dataStore.edit { it[iad1tya.echo.music.constants.RetiredPresetsToV3AppliedKey] = true }
        }
    }

    /**
     * Owner 2026-12-01, confirmed the same day («esto lo confirmo»: it overwrites everyone's EQ and Sound settings once):
     * «crea un nuevo perfil de ecualizador de 10 bandas llamado Aura Universal Pro … estos ajustes de sonido sí o sí tienen que
     * estar por default con el nuevo perfil, en la nueva actualización tiene que aplicarse para todos». Once, for every
     * install (update, restore or fresh):
     *  - EQ on, graphic mode, the Universal Pro gains + per-band Q, preamp +2.0 dB — in BOTH the DSP source of truth (profile
     *    repo, id "echo_tuning" as [migrateAudioDefaultsV2] seeds it) and the `echo_eq_prefs` mirror the EQ screen reads;
     *  - ON: Firma Tidal, De-esser, Volumen seguro, Proteger altavoz, Graves y agudos a volumen bajo at full intensity,
     *    Graves para altavoces pequeños, Compresor suave;
     *  - OFF («lo que no mencioné»): Headroom automático, Modo Fidelidad, 32 bits, Dither; Ancho estéreo back to neutral.
     * An Auto-EQ correction stage is left as it is (it stacks on top). Stamped only on success, so a failure retries.
     */
    private suspend fun migrateUniversalProDefaults20261201(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.UniversalProDefaults20261201AppliedKey] == true) return
        val applied = runCatching {
            val preset = iad1tya.echo.music.eq.data.FactoryPreset.AURA_UNIVERSAL_PRO
            val qs = preset.qs!!
            val preamp = preset.preamp!!
            val types = IntArray(preset.gains.size) { iad1tya.echo.music.ui.screens.equalizer.axion.GRAPHIC_TYPE_AUTO }
            val bands = iad1tya.echo.music.ui.screens.equalizer.axion.buildEqBands(preset.gains, types, qs)
            val eqRepo = eqProfileRepository.get()
            val previous = runCatching { eqRepo.getAllProfiles().firstOrNull { it.id == "echo_tuning" } }.getOrNull()
            val profile = iad1tya.echo.music.eq.data.SavedEQProfile(
                id = "echo_tuning",
                name = previous?.name ?: "JR Tuning",
                deviceModel = "Equalizer",
                bands = bands,
                autoBands = previous?.autoBands ?: emptyList(),
                preamp = preamp.toDouble(),
                isCustom = false,
                isActive = true,
            )
            eqRepo.saveProfile(profile)
            eqRepo.setUnsavedProfile(profile)
            eqRepo.setActiveProfile(profile.id)
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            eqPrefs.edit().apply {
                putBoolean("enabled", true)
                putString("eq_mode", iad1tya.echo.music.eq.data.EqMode.GRAPHIC.name)
                putFloat("preampDb", preamp)
                preset.gains.forEachIndexed { i, g -> putFloat("band24_$i", g) }
                qs.forEachIndexed { i, q -> putFloat("gq_$i", q) }
                types.forEachIndexed { i, t -> putInt("gtype_$i", t) }
            }.commit()
            dataStore.edit { p ->
                p[iad1tya.echo.music.constants.TidalSimulationEnabledKey] = true
                p[iad1tya.echo.music.constants.DeEsserEnabledKey] = true
                p[iad1tya.echo.music.constants.SafeVolumeEnabledKey] = true
                p[iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey] = true
                p[iad1tya.echo.music.constants.LoudnessCompensationEnabledKey] = true
                p[iad1tya.echo.music.constants.LoudnessCompensationIntensityKey] = 1f
                p[iad1tya.echo.music.constants.VirtualBassEnabledKey] = true
                p[iad1tya.echo.music.constants.GlueCompressorEnabledKey] = true
                p[iad1tya.echo.music.constants.AutoHeadroomEnabledKey] = false
                p[iad1tya.echo.music.constants.FidelityModeKey] = false
                p[iad1tya.echo.music.constants.Float32ProcessingEnabledKey] = false
                p[iad1tya.echo.music.constants.OutputDitherEnabledKey] = false
                p[iad1tya.echo.music.constants.StereoWidthKey] = 1f
                p[iad1tya.echo.music.constants.UniversalProDefaults20261201AppliedKey] = true
            }
            Timber.i("UNIVERSAL_PRO_DEFAULTS applied")
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (!applied) Timber.w("UNIVERSAL_PRO_DEFAULTS not applied; retrying next start")
    }

    /**
     * Row 2340 — owner 2026-12-29: the bass must not duck the voice, playing somewhat quieter instead. «Headroom automático» ON
     * once for every install, in the saved profiles' snapshots too; afterwards the switch is the user's again. A headphone's
     * automatic correction holds a preamp computed with it off, so it is computed again or the peak would be cut twice (row 915).
     */
    private suspend fun migrateAutoHeadroomOn20261229(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.AutoHeadroomOn20261229AppliedKey] == true) return
        runCatching {
            val eqRepo = eqProfileRepository.get()
            iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2
                .withAutoHeadroomOn(eqRepo.getAllProfiles()).forEach { eqRepo.saveProfile(it) }
            if (settings[iad1tya.echo.music.constants.AutoHeadroomEnabledKey] != true) {
                val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
                val correction = iad1tya.echo.music.eq.autoeq.AutoEqDeviceCorrection
                val base = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
                val bands = base?.bands.orEmpty()
                val stage = correction.readState(eqPrefs).owner
                    ?.takeIf { correction.correctionFor(applicationContext, it, bands, true) != null }
                    ?.let { correction.sync(applicationContext, it, bands, autoHeadroomOn = true, force = true) }
                if (stage != null && base != null && eqPrefs.getBoolean("enabled", false)) {
                    eqRepo.setUnsavedProfile(base.copy(autoBands = stage.autoBands, preamp = stage.preampDb.toDouble()))
                }
            }
            dataStore.edit {
                it[iad1tya.echo.music.constants.AutoHeadroomEnabledKey] = true
                it[iad1tya.echo.music.constants.AutoHeadroomOn20261229AppliedKey] = true
            }
            Timber.i("AUTO_HEADROOM_ON applied")
        }.onFailure { reportException(it) }
    }

    /**
     * Row 1228 — owner 2026-12-14: «Quiero esta nueva ecualización con el preamp a 0.0 dB predeterminada para todos los usuarios por
     * default después de la actualización y también quiero todos estos ajustes aplicados en sonido por default activados después de
     * la actualización». Once, for every install (update, restore or fresh), after [migrateUniversalProDefaults20261201]:
     *  - «Aura Universal Pro v2» ([AuraUniversalProV2]) saved as a custom profile (a profile with the same id is overwritten; it
     *    shows in «Preajustes audiófilos», not in «Míos», row 1270) and made the
     *    active profile; the live EQ (`echo_tuning`, as the EQ screen writes it after picking the chip) gets its curve, Q, «Auto»
     *    filter types and preamp 0.0 dB, and the `echo_eq_prefs` mirror the same, EQ on, graphic mode;
     *  - his Sound settings ([AuraUniversalProV2.applySoundSettings]; the profile also carries them as its snapshot).
     * An Auto-EQ correction stage is left as it is (it stacks on top). Stamped only on success, so a failure retries.
     * Row 1253 (owner: «sí o sí»): once more on this update (20261215 stamp, also where 20261214 is set), and again on the start
     * after a restore of EQ files from before it ([AuraUniversalProV2.restoredEqPredatesDefaults]); «EQ por dispositivo»
     * assignments move to it, or the next output callback would play the old profile. After a restore only the EQ part, and the
     * assignments only when the backup brought them. [eqStartupDefaultsDone] holds MusicService's first output callback until here.
     */
    private suspend fun migrateUniversalProV2Defaults20261214(settings: androidx.datastore.preferences.core.Preferences) {
        val restorePending = settings[iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey] == true
        val reason = iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.applyReason(
            updateApplied = settings[iad1tya.echo.music.constants.UniversalProV2Defaults20261215AppliedKey] == true,
            restorePending = restorePending,
        ) ?: return
        val applied = runCatching {
            val v2 = iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2
            val gains = v2.gains
            val qs = v2.qs
            val types = v2.types
            val eqRepo = eqProfileRepository.get()
            val previous = runCatching { eqRepo.getAllProfiles().firstOrNull { it.id == "echo_tuning" } }.getOrNull()
            val live = iad1tya.echo.music.eq.data.SavedEQProfile(
                id = "echo_tuning",
                name = previous?.name ?: "JR Tuning",
                deviceModel = "Equalizer",
                bands = v2.bands(),
                autoBands = previous?.autoBands ?: emptyList(),
                preamp = v2.PREAMP_DB.toDouble(),
                isCustom = false,
                isActive = true,
            )
            eqRepo.saveProfile(live)
            eqRepo.saveProfile(v2.profile())
            eqRepo.setUnsavedProfile(live)
            eqRepo.setActiveProfile(v2.ID)
            val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
            eqPrefs.edit().apply {
                putBoolean("enabled", true)
                putString("eq_mode", iad1tya.echo.music.eq.data.EqMode.GRAPHIC.name)
                putFloat("preampDb", v2.PREAMP_DB)
                gains.forEachIndexed { i, g -> putFloat("band24_$i", g) }
                qs.forEachIndexed { i, q -> putFloat("gq_$i", q) }
                types.forEachIndexed { i, t -> putInt("gtype_$i", t) }
                putBoolean(v2.APPLIED_MARKER, true)
            }.commit()
            // A restore brings back only EQ files (never the settings DataStore, row 15): it redoes only what it brought.
            if (v2.movesDeviceAssignments(reason, settings[iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey] == true)) {
                val devicePrefs = applicationContext.getSharedPreferences("eq_device_profiles", Context.MODE_PRIVATE)
                val moved = v2.deviceAssignmentsToMove(devicePrefs.all)
                if (moved.isNotEmpty()) devicePrefs.edit().apply { moved.forEach { putString(it, v2.ID) } }.commit()
            }
            if (reason == "update") v2.applySoundSettings(applicationContext)
            dataStore.edit {
                it[iad1tya.echo.music.constants.UniversalProV2Defaults20261214AppliedKey] = true
                it[iad1tya.echo.music.constants.UniversalProV2Defaults20261215AppliedKey] = true
                if (restorePending) {
                    it.remove(iad1tya.echo.music.constants.UniversalProV2ReapplyAfterRestoreKey)
                    it.remove(iad1tya.echo.music.constants.UniversalProV2RestoredDeviceProfilesKey)
                }
            }
            Timber.i("UNIVERSAL_PRO_V2_DEFAULTS applied reason=$reason")
            true
        }.onFailure { reportException(it) }.getOrDefault(false)
        if (!applied) Timber.w("UNIVERSAL_PRO_V2_DEFAULTS not applied; retrying next start")
    }

    /**
     * Row 912 (owner request 2026-11-27, plan point 2 of docs/plan/AUDIO_INVESTIGACION_2026-11-27.md): a FRESH install
     * starts on «Aura Referencia». Only an EQ that is still exactly the "Aura Hi-Res v3" curve [migrateAudioDefaultsV2]
     * seeded moments earlier moves, in BOTH the DSP source of truth (profile repo) and the `echo_eq_prefs` mirror; the
     * preamp and the on/off switch are not touched. An update or a restore only gets the flag stamped, so nobody who
     * already has the app hears a different sound. On a fresh install the flag is stamped only on success.
     */
    private suspend fun applyAuraReferenciaSeedV1(
        settings: androidx.datastore.preferences.core.Preferences,
        freshInstall: Boolean,
    ) {
        if (settings[iad1tya.echo.music.constants.AuraReferenciaSeedV1AppliedKey] == true) return
        val done = if (!freshInstall) {
            true
        } else {
            runCatching {
                val eqPrefs = applicationContext.getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
                val eqRepo = eqProfileRepository.get()
                val seeded = iad1tya.echo.music.eq.data.FactoryPreset.AURA_HI_RES_V3.gains
                val target = iad1tya.echo.music.eq.data.FactoryPreset.AURA_REFERENCIA.gains
                fun isSeed(gains: List<Float>) = gains.size == seeded.size &&
                    gains.indices.all { kotlin.math.abs(gains[it] - seeded[it]) < 0.05f }

                val effective = eqRepo.unsavedProfile.value ?: eqRepo.activeProfile.value
                val moved = effective != null && isSeed(effective.bands.map { it.gain.toFloat() })
                if (moved && effective != null) {
                    val updated = effective.copy(
                        bands = effective.bands.mapIndexed { i, band -> band.copy(gain = target[i].toDouble()) },
                    )
                    eqRepo.saveProfile(updated)
                    eqRepo.setUnsavedProfile(updated)
                    eqRepo.setActiveProfile(updated.id)
                }
                val mirrored = seeded.indices.map { eqPrefs.getFloat("band24_$it", Float.NaN) }
                if (isSeed(mirrored)) {
                    val ed = eqPrefs.edit()
                    target.forEachIndexed { i, g -> ed.putFloat("band24_$i", g) }
                    ed.apply()
                }
                Timber.i("AURA_REFERENCIA_SEED fresh=true moved=%b", moved)
                true
            }.onFailure { reportException(it) }.getOrDefault(false)
        }
        if (done) {
            dataStore.edit { it[iad1tya.echo.music.constants.AuraReferenciaSeedV1AppliedKey] = true }
        }
    }

    /**
     * Force infinite playback (auto-radio at the end of an album/playlist/queue, and endless continuation when
     * you open an artist's top songs) ON for everyone — the owner wants endless playback always active. Fresh
     * key so it re-applies once even for users who had turned [AutoLoadMoreKey] off.
     */
    private fun applyInfinitePlaybackOn(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.InfinitePlaybackForcedOnKey] == true) return
        // Value + flag are written atomically in the shared transaction, so the flag is never set without the
        // value being applied (a failed commit rolls back both and it retries on the next launch).
        p[iad1tya.echo.music.constants.AutoLoadMoreKey] = true
        p[iad1tya.echo.music.constants.InfinitePlaybackForcedOnKey] = true
    }

    /**
     * Force "Safe Volume" (Volumen Seguro) ON for EVERYONE on this update — new installs and existing users,
     * including anyone who had previously turned it OFF (owner wants it on unconditionally). Fresh key so it
     * re-applies once even though [SafeVolumeEnabledKey] may already be set (a versionCode bump or a set flag
     * alone would NOT re-run it). This is a one-time FORCE, not a lock: afterwards the user can still toggle
     * Safe Volume off in Settings and their choice sticks. Runs AFTER migrateAudioDefaultsV2 (which used to set
     * Safe Volume OFF) so this ON write wins on the same launch.
     */
    private fun applySafeVolumeDefaultOn(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.SafeVolumeDefaultOnAppliedKey] == true) return
        // Value + flag written atomically (see applyInfinitePlaybackOn). Runs AFTER migrateAudioDefaultsV2 so
        // this forced-ON wins on the same launch.
        p[iad1tya.echo.music.constants.SafeVolumeEnabledKey] = true
        p[iad1tya.echo.music.constants.SafeVolumeDefaultOnAppliedKey] = true
    }

    /**
     * 0.6.104 FIX D (#28.3): one-time on this update, DROP the persisted YouTube session tokens
     * (visitorData + dataSyncId) so a FRESH one is fetched on next use. A stale/poisoned persisted
     * visitorData/dataSyncId caused poToken/player 403s for some users ("won't play; clearing app data
     * fixes it"). Fresh flag key so it runs exactly once (a set flag / versionCode bump alone won't re-run).
     * PRESERVES InnerTubeCookieKey (the login) — only the browse/session tokens are cleared, mirroring the
     * post-restore refresh path. Value(s) + flag written atomically in the shared batch-B transaction.
     */
    private fun applySessionRefreshFor104(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.SessionRefreshedFor104Key] == true) return
        // Only refresh visitorData — it is re-fetched automatically when null (observeSettingsChanges).
        // DO NOT clear DataSyncIdKey: it is derived ONLY at login and is NEVER re-fetched, so clearing it left
        // logged-in users with a null session id → poToken/resolve failed → "no reproduce nada" (0.6.104 P0).
        p.remove(iad1tya.echo.music.constants.VisitorDataKey)
        // NEVER remove InnerTubeCookieKey (login) or DataSyncIdKey (login-derived, not re-fetchable).
        p[iad1tya.echo.music.constants.SessionRefreshedFor104Key] = true
    }

    /**
     * One-time (FRESH key): make the Apple Music lyric style (APPLE_V2) the default for EVERYONE on 0.6.104
     * (the user asked for it as the default). Forced once, still user-toggleable afterwards — mirrors the
     * SafeVolume default-on migration. Value + flag written atomically in the shared batch-B transaction.
     */
    private fun applyLyricsAppleDefaultFor104(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.LyricsAppleDefaultFor104Key] == true) return
        p[iad1tya.echo.music.constants.LyricsAnimationStyleKey] =
            iad1tya.echo.music.constants.LyricsAnimationStyle.APPLE_V2.name
        p[iad1tya.echo.music.constants.LyricsAppleDefaultFor104Key] = true
    }

    /**
     * Work out whether this process woke up on a genuinely blank slate, on this device's own data, or
     * on data Android restored from ANOTHER device — see
     * [iad1tya.echo.music.utils.InstallOriginClassifier] for the reasoning and for why `song.db` stays
     * inside the backup rules.
     *
     * `firstInstallTime == lastUpdateTime` used to be the whole test, and it is TRUE on a restored
     * install: the APK really is the first one installed on the new phone. That made a phone transfer
     * look like somebody setting Aura up from scratch and switched writing-to-your-Google-account ON
     * for them, which contradicts the whole point of the opt-in.
     *
     * Two extra signals close it. A SharedPreferences marker (in a file the backup rules INCLUDE, so
     * it travels with the restore, unlike the DataStore) and, for the cohort that has never run a build
     * carrying that marker, the presence of songs in a database that should be empty.
     *
     * Falls back to [InstallOrigin.UPDATED] — the conservative side, no forced defaults, no trust — if
     * anything cannot be read.
     */
    private suspend fun classifyInstallOrigin(): iad1tya.echo.music.utils.InstallOrigin = runCatching {
        val neverUpdated = packageManager.getPackageInfo(packageName, 0)
            .let { it.firstInstallTime == it.lastUpdateTime }
        val prefs = getSharedPreferences(INSTALL_MARKER_PREFS, MODE_PRIVATE)
        val markerSeen = prefs.getBoolean(INSTALL_MARKER_KEY, false)
        val hasExistingLibrary = if (neverUpdated && !markerSeen) {
            // Only worth asking in the one case the marker cannot answer. Never on the hot path of an
            // ordinary launch.
            runCatching {
                withContext(Dispatchers.IO) { MusicDatabaseEntryPoint.get(this@App).hasAnySong() }
            }.getOrDefault(false)
        } else {
            false
        }
        // Leave the marker behind for every future launch AND for whatever device this data is
        // restored onto next.
        if (!markerSeen) prefs.edit().putBoolean(INSTALL_MARKER_KEY, true).apply()
        iad1tya.echo.music.utils.InstallOriginClassifier
            .classify(neverUpdated, markerSeen, hasExistingLibrary)
    }.getOrDefault(iad1tya.echo.music.utils.InstallOrigin.UPDATED)

    /**
     * A database that Android restored from another device carries artist markers written against an
     * account whose credentials did NOT travel with it (the DataStore holding the cookie is excluded
     * from the backup rules on purpose). Those markers are therefore claims about, and instructions
     * aimed at, an account this install cannot identify — and `unfollowedByUserAt` + `ytmSyncedAt` is
     * the shape the uploader turns into real `subscribeChannel(id, false)` calls, 50 per pass.
     *
     * So a restored database is detached from its account exactly as a logout would detach it: the two
     * account-scoped columns go, `bookmarkedAt` and `followedByUserAt` stay, so the user still gets
     * their library and their own follows on the new phone.
     */
    private suspend fun untrustRestoredArtistMarkers() {
        runCatching {
            withContext(Dispatchers.IO) {
                MusicDatabaseEntryPoint.get(this@App).clearArtistAccountSyncMarkers()
            }
        }.onSuccess {
            Timber.i("Restored install: artist account-sync markers cleared (they belong to another account)")
        }.onFailure {
            Timber.w(it, "Restored install: could not clear the artist account-sync markers")
        }
    }

    /**
     * One-time (V1, FRESH key): establish an EXPLICIT value for the library-upload master switch
     * ([iad1tya.echo.music.constants.YtmUploadSyncKey]), which is the switch that lets Aura WRITE to
     * the user's real YouTube Music account (create playlists, subscribe to channels, mirror likes).
     *
     * The tension this resolves. The owner asked for playlist sync to happen by default, without being
     * asked ("que ahora las playlist que haga no pregunte si las quiero sincronizar con youtube music,
     * que eso ya lo haga por default"), and that is right for anyone setting the app up now — the sync
     * screen is the first thing they configure and nothing has happened behind their back. But this
     * release ships to paying customers who installed a version that never touched their Google
     * account. Tapping "update" is not consent to start writing to it, and the result (new playlists,
     * new channel subscriptions) is invisible to them until they open YouTube. So:
     *
     *   fresh install  -> ON   (the owner's default, for people who are choosing Aura right now)
     *                           — OFF since row 678 (owner 2026-11-23: Google sync off on new installs)
     *   updated install-> OFF  (nobody is enrolled into remote writes by the act of updating;
     *                           the same switch is one tap away in Ajustes ▸ Sincronización)
     *
     * A FRESH flag key is mandatory: a set flag or a versionCode bump alone will not re-run a
     * migration, and the switch previously had an implicit `?: true` default rather than a stored
     * value — which is exactly why every reader now falls back to FALSE and relies on this.
     * One-time only: whatever the user picks afterwards sticks.
     */
    private fun applyLibraryUploadOptInV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
        freshInstall: Boolean,
    ) {
        if (settings[iad1tya.echo.music.constants.YtmUploadOptInV1AppliedKey] == true) return
        p[iad1tya.echo.music.constants.YtmUploadSyncKey] = iad1tya.echo.music.utils.LibraryUploadOptIn
            .decide(stored = settings[iad1tya.echo.music.constants.YtmUploadSyncKey], freshInstall = freshInstall)
        p[iad1tya.echo.music.constants.YtmUploadOptInV1AppliedKey] = true
    }

    /**
     * Row 678 (owner 2026-11-23), one-time (FRESH key): Google account sync OFF by default on a NEW install.
     * Writes an explicit download-sync switch and automatic-sync cadence once per install — fresh: off / 0;
     * any other install: what it already ran on where nothing was stored (see [iad1tya.echo.music.utils.GoogleSyncDefaults]).
     * A stored choice is never overwritten. The upload switch follows the same order through
     * [iad1tya.echo.music.utils.LibraryUploadOptIn.decide].
     */
    private fun applyGoogleSyncDefaultsV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        freshInstall: Boolean,
    ) {
        // Both the flag and the stored values are read from the live transaction `p`: the classification launch already
        // wrote them in its own edit, and a switch flipped since the `settings` snapshot still wins.
        if (p[iad1tya.echo.music.constants.GoogleSyncDefaultsV1AppliedKey] == true) return
        p[YtmSyncKey] = iad1tya.echo.music.utils.GoogleSyncDefaults
            .downloadSync(stored = p[YtmSyncKey], freshInstall = freshInstall)
        p[iad1tya.echo.music.constants.YtmAutoSyncFreqDaysKey] = iad1tya.echo.music.utils.GoogleSyncDefaults
            .autoSyncFreqDays(stored = p[iad1tya.echo.music.constants.YtmAutoSyncFreqDaysKey], freshInstall = freshInstall)
        p[iad1tya.echo.music.constants.GoogleSyncDefaultsV1AppliedKey] = true
    }

    /**
     * One-time (V1, FRESH key): seed the standard-layout lyrics blur ON. The default lyric style is
     * APPLE_V2 (seeded in [applySeedDefaults]), and its Apple-style blur is gated on
     * [iad1tya.echo.music.constants.LyricsStandardBlurKey] — the always-visible "standard lyrics blur"
     * toggle in Appearance — which defaults FALSE, so the advertised blur was invisible by default.
     * A fresh flag key is required (a set flag or versionCode bump alone won't re-run a migration).
     * One-time only: afterwards the user's own toggle choice sticks.
     */
    private fun applyLyricsBlurDefaultOnV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.LyricsBlurDefaultOnV1AppliedKey] == true) return
        p[iad1tya.echo.music.constants.LyricsStandardBlurKey] = true
        p[iad1tya.echo.music.constants.LyricsBlurDefaultOnV1AppliedKey] = true
    }

    /**
     * One-shot: auto-translate lyrics ON + target Español Latinoamérica. Also moves the UI language
     * from bare "es" (España) to "es-419" when the user never picked something else.
     * Does not overwrite an explicit non-English translate target or AutoTranslate=false.
     */
    private fun applyLyricsEsLatamAutoTranslateV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.LyricsEsLatamAutoTranslateV1AppliedKey] == true) return
        val translateLang = p[iad1tya.echo.music.constants.TranslateLanguageKey]
        if (translateLang == null || translateLang.equals("en", ignoreCase = true)) {
            p[iad1tya.echo.music.constants.TranslateLanguageKey] = "es-419"
        }
        if (p[iad1tya.echo.music.constants.AutoTranslateLyricsKey] == null) {
            p[iad1tya.echo.music.constants.AutoTranslateLyricsKey] = true
        }
        val appLang = p[iad1tya.echo.music.constants.AppLanguageKey]
        if (appLang == null || appLang == SYSTEM_DEFAULT || appLang.equals("es", ignoreCase = true)) {
            p[iad1tya.echo.music.constants.AppLanguageKey] = "es-419"
        }
        p[iad1tya.echo.music.constants.LyricsEsLatamAutoTranslateV1AppliedKey] = true
    }

    /** One-shot: show «Exportar como MP3» in menus by default (explicit false is preserved). */
    private fun applyEnableExportAsMp3DefaultOnV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.EnableExportAsMp3DefaultOnV1AppliedKey] == true) return
        // Force ON once for this update so the menu appears without digging in Storage settings.
        p[iad1tya.echo.music.constants.EnableExportAsMp3Key] = true
        p[iad1tya.echo.music.constants.EnableExportAsMp3DefaultOnV1AppliedKey] = true
    }

    /**
     * One-time (V1, FRESH key): default the Add-to-playlist dialog sort to LAST_UPDATED descending —
     * recently-added-to playlists first — for EVERYONE, including installs that already have
     * addToPlaylistSortType persisted (a set flag or versionCode bump alone won't re-run a migration).
     * Enum prefs are stored as their String name (see rememberEnumPreference). One-time only: the sort
     * header inside the dialog stays functional, so the user's later choice sticks.
     */
    private fun applyAddToPlaylistLastUpdatedDefaultV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.AddToPlaylistLastUpdatedDefaultV1AppliedKey] == true) return
        p[iad1tya.echo.music.constants.AddToPlaylistSortTypeKey] =
            iad1tya.echo.music.constants.PlaylistSortType.LAST_UPDATED.name
        p[iad1tya.echo.music.constants.AddToPlaylistSortDescendingKey] = true
        p[iad1tya.echo.music.constants.AddToPlaylistLastUpdatedDefaultV1AppliedKey] = true
    }

    private fun applyMiniPlayerDefaultBg(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        // The mini-player was seeded with a dynamic (APPLE_MUSIC) background, which forces white text that is
        // illegible in light mode. Reset the mini-player background to DEFAULT once so its text is the
        // readable gray (onSurface). Runs once; the user can pick a dynamic mini background again later.
        if (settings[iad1tya.echo.music.constants.MiniPlayerDefaultBgAppliedKey] == true) return
        p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
            iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name
        p[iad1tya.echo.music.constants.MiniPlayerDefaultBgAppliedKey] = true
    }

    /**
     * 0.6.148 — undo the mini-player half of the 0.6.127 high-tier Liquid Glass order, once.
     *
     * The redesign's mini pill used to ignore [iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey]
     * entirely (it followed the PLAYER background), which is why nobody noticed that the 0.6.127 order
     * had written LIQUID_GLASS into it, unasked, on every HIGH-tier eligible device. Now that the pill
     * honours the key — that is the whole point of restoring the control — that stored value would
     * reappear on screen on the first launch after this update, and it is precisely the look the owner
     * complained about twice.
     *
     * Narrow by construction: it fires ONLY on the exact value the migration wrote, writes ONLY the
     * mini-player key, and leaves the global glass switch alone. Anyone who wants the frosted pill can
     * pick it again in Ajustes ▸ Apariencia ▸ Mini reproductor — a control this same release brings
     * back — and that later choice is never touched again.
     *
     * Reads [p], not [settings]: see the call site.
     */
    private fun applyMiniPlayerGlassUndoV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.MiniPlayerGlassUndoV1AppliedKey] == true) return
        // This undo exists for ONE reason: the owner objected twice to liquid glass appearing on the mini
        // player without him asking for it, and the Aura pill reads MiniPlayerBackgroundStyleKey, so a
        // stored LIQUID_GLASS would hand it straight back. (It used to also require NEW_UI_SWITCH_VISIBLE,
        // true in every build since 0.6.150; that constant went with the classic interface.)
        if (p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] ==
            iad1tya.echo.music.constants.PlayerBackgroundStyle.LIQUID_GLASS.name
        ) {
            p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name
        }
        p[iad1tya.echo.music.constants.MiniPlayerGlassUndoV1AppliedKey] = true
    }

    /**
     * Owner order: mini-player default = Desenfoque (BLUR) on API 31+.
     *
     * Only rewrites DEFAULT (and the LIQUID_GLASS value the high-tier order used to force) so a
     * deliberate pick of another dynamic style is never clobbered. Below API 31 blur is a no-op —
     * leave DEFAULT there. Flag stamped on every build so the migration never re-fires.
     */
    private fun applyMiniPlayerBlurDefaultV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.MiniPlayerBlurDefaultV1AppliedKey] == true) return
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val current = p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey]
            if (current == null ||
                current == iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name ||
                current == iad1tya.echo.music.constants.PlayerBackgroundStyle.LIQUID_GLASS.name
            ) {
                p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                    iad1tya.echo.music.constants.PlayerBackgroundStyle.BLUR.name
            }
        }
        p[iad1tya.echo.music.constants.MiniPlayerBlurDefaultV1AppliedKey] = true
    }

    /**
     * Launch order: mini-player default = Brillo animado ([PlayerBackgroundStyle.GLOW_ANIMATED]).
     * Rewrites only unset / DEFAULT / BLUR (the previous factory default) so a deliberate pick of
     * another style is never clobbered.
     */
    private fun applyMiniPlayerGlowDefaultV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.MiniPlayerGlowDefaultV1AppliedKey] == true) return
        val current = p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey]
        if (current == null ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.BLUR.name
        ) {
            p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                iad1tya.echo.music.constants.PlayerBackgroundStyle.GLOW_ANIMATED.name
        }
        p[iad1tya.echo.music.constants.MiniPlayerGlowDefaultV1AppliedKey] = true
    }

    /**
     * Classic mini-player look: [PlayerBackgroundStyle.LIQUID_GLASS] when [isGlassEligible], else
     * [PlayerBackgroundStyle.DEFAULT] ("Seguir el tema").
     *
     * Only rewrites factory-ish values (unset / DEFAULT / BLUR / GLOW_ANIMATED / LIQUID_GLASS) so a
     * deliberate LIVE_MESH (etc.) pick survives. Enables the global Liquid Glass switch when applying
     * glass — otherwise the mini style alone is inert (`GlassEffectConfig.globalEnabled`).
     *
     * New UI's pill remaps LIQUID_GLASS → GLOW_ANIMATED so this does not resurrect the frosted-pill
     * complaint on the redesign.
     */
    private fun applyMiniPlayerClassicGlassDefaultV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.MiniPlayerClassicGlassDefaultV1AppliedKey] == true) return
        val eligible = runCatching {
            iad1tya.echo.music.ui.component.isGlassEligible(this@App)
        }.getOrDefault(false)
        val current = p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey]
        val rewritable = current == null ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.BLUR.name ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.GLOW_ANIMATED.name ||
            current == iad1tya.echo.music.constants.PlayerBackgroundStyle.LIQUID_GLASS.name
        if (rewritable) {
            if (eligible) {
                p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                    iad1tya.echo.music.constants.PlayerBackgroundStyle.LIQUID_GLASS.name
                p[iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey] = true
            } else {
                p[iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey] =
                    iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name
            }
        }
        p[iad1tya.echo.music.constants.MiniPlayerClassicGlassDefaultV1AppliedKey] = true
    }

    /**
     * Row 353 (owner 2026-10-08): *"cuando el mini reproductor lo pasamos a pantalla completa… quiero que
     * sean los mismos colores de Inicio y dinámicos, con los colores de la portada"*. «Predeterminado» IS the
     * Inicio ground — the cover-tinted ground plus the animated cover-colour bloom (AuraBloom) — so the player
     * is moved to it once. The style picker stays: anyone can choose another background afterwards.
     */
    private fun applyPlayerBgHomeLookV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.PlayerBgHomeLookV1AppliedKey] == true) return
        p[iad1tya.echo.music.constants.PlayerBackgroundStyleKey] =
            iad1tya.echo.music.constants.PlayerBackgroundStyle.DEFAULT.name
        p[iad1tya.echo.music.constants.PlayerBgHomeLookV1AppliedKey] = true
    }

    /**
     * Row 898 (plan phase 7): once per install, the performance class (Entrada / Equilibrada / Premium, from the same
     * tier the seeds above use) fills ONLY the switches that were never written; it never overwrites. The class it used
     * is recorded under its own new key.
     */
    private fun applyPerformanceClassSeedV1(p: androidx.datastore.preferences.core.MutablePreferences) {
        if (p[iad1tya.echo.music.constants.PerformanceClassSeededKey] != null) return
        val classes = iad1tya.echo.music.utils.PerformanceClasses
        val cls = classes.effective(
            classes.fromTier(iad1tya.echo.music.utils.DeviceCapabilities.tier(this)),
            classes.parseChoice(p[iad1tya.echo.music.constants.PerformanceClassChoiceKey]),
        )
        // Glass is never seeded here: the two high-tier glass seeds above already decided it with their own test, and an
        // absent glass key (Performance mode was on when they ran) must not turn into glass ON later (HighTierGlassDefaultTest).
        classes.write(p, classes.untouchedOnly(classes.seedValues(classes.seedFor(cls, glassCapable = false)), classes.presentIn(p)))
        p[iad1tya.echo.music.constants.PerformanceClassSeededKey] = cls.name
    }

    private fun applyCanvasDefaultOn(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        // User request: ALL canvas/lienzo toggles enabled. Force them ON once (even for installs that had
        // the previous default-OFF migration), then remember it so the user's later choice is respected.
        if (settings[iad1tya.echo.music.constants.CanvasDefaultOnAppliedKey] == true) return
        // E2: this one-time "canvas ON" push must respect device tier — on LOW-capability phones keep the
        // heavy cover-canvas OFF by default (otherwise it re-enabled the very decoders E2 keeps off on weak
        // devices, right after seedDefaultsIfNeeded had defaulted them off on a fresh install).
        val lowEndDevice =
            iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        p[iad1tya.echo.music.constants.CanvasThumbnailAnimationKey] = !lowEndDevice
        p[iad1tya.echo.music.constants.AlbumCanvasEnabledKey] = !lowEndDevice
        p[iad1tya.echo.music.constants.CanvasDefaultOnAppliedKey] = true
    }

    /**
     * One-time (fresh key): auto-enable High-Performance Mode for EXISTING users on genuinely LOW-tier phones,
     * so a weak device that predates the toggle gets the lean path on this update. NOT on TV (the television
     * gets the full premium experience — see [migratePerfModeReseedV2]). Only sets it when still unset (a
     * capable phone that never had the key is left OFF); afterwards the user's manual choice wins.
     */
    private fun applyHighPerformanceModeSeed(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.HighPerfModeSeedAppliedKey] == true) return
        val forcePerf =
            iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        // Reads the SHARED `p` so it sees any HighPerformanceModeKey applySeedDefaults just wrote (matching the
        // old commit-then-read chain across these perf-mode migrations).
        if (p[iad1tya.echo.music.constants.HighPerformanceModeKey] == null) {
            p[iad1tya.echo.music.constants.HighPerformanceModeKey] = forcePerf
        }
        p[iad1tya.echo.music.constants.HighPerfModeSeedAppliedKey] = true
    }

    /**
     * One-time (fresh key): corrects the earlier OVER-aggressive High-Performance Mode auto-enable. The old
     * ~4300 MB LOW threshold plus the TV/car force turned perf-mode ON on capable ~4 GB phones and on televisions,
     * which strips the home carousels and disables video mode (audio only). This turns perf-mode OFF for:
     *   - ALL televisions (the TV is the premium large-screen experience: 1080p video + carousels + covers), and
     *   - capable phones (tier != LOW under the corrected threshold) that are currently forced ON.
     * It NEVER enables perf-mode: a genuinely low-end phone that has it ON keeps it. The user can still toggle it
     * manually afterwards (e.g. re-enable it on a very weak TV box). Runs once, gated by a fresh key.
     */
    private fun applyPerfModeReseedV2(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.PerfModeReseedV2AppliedKey] == true) return
        val isTelevision = iad1tya.echo.music.utils.DeviceForm.isTelevision(this)
        val genuinelyLow =
            iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        val current = p[iad1tya.echo.music.constants.HighPerformanceModeKey]
        if (isTelevision) {
            // TV = full experience, regardless of RAM tier (1080p video, carousels, high-res covers).
            p[iad1tya.echo.music.constants.HighPerformanceModeKey] = false
        } else if (current == true && !genuinelyLow) {
            // Capable phone wrongly forced into the lean path → restore the full home (carousels).
            p[iad1tya.echo.music.constants.HighPerformanceModeKey] = false
        }
        p[iad1tya.echo.music.constants.PerfModeReseedV2AppliedKey] = true
    }

    /**
     * One-time (fresh key): CAPABILITY RE-ENABLE. [migratePerfModeReseedV2] forced High-Performance Mode OFF on
     * ALL televisions to give capable TVs the premium large-screen experience — but that also stripped perf-mode
     * from genuinely WEAK Android-TV boxes / car head-units, sending them back down the heavy path. This corrects
     * that regression: for genuinely LOW-tier devices (by RAM/cores/perf-class, NOT brand) whose High-Performance
     * Mode is NOT currently true, set it TRUE. Capable devices (tier != LOW — capable phones AND TVs) are never
     * touched, so they keep their carousels + video. It NEVER disables perf-mode. Runs once, AFTER
     * migratePerfModeReseedV2 (so it wins on the same launch for LOW-tier TV boxes the reseed just turned off).
     */
    /**
     * Row 987 (owner 2026-12-06, «que salga en la TV siempre»): the TV player's Canvas background. Once, on a TV, «Canvas
     * (lienzo)» is turned on — the low-tier seeds (applyCanvasDefaultOn, the ENTRY performance class) had turned it off without
     * the owner choosing it; turning it off by hand afterwards is respected. Phones and car head units are not touched.
     */
    private fun applyTvCanvasOnV1(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.TvCanvasOnV1AppliedKey] == true) return
        if (iad1tya.echo.music.utils.DeviceForm.isTelevision(this)) {
            p[iad1tya.echo.music.constants.CanvasThumbnailAnimationKey] = true
        }
        p[iad1tya.echo.music.constants.TvCanvasOnV1AppliedKey] = true
    }

    private fun applyPerfModeCapabilityV3(
        p: androidx.datastore.preferences.core.MutablePreferences,
        settings: androidx.datastore.preferences.core.Preferences,
    ) {
        if (settings[iad1tya.echo.music.constants.PerfModeCapabilityV3AppliedKey] == true) return
        val genuinelyLow =
            iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW
        // Read the CURRENT value from the SHARED `p` (not the pre-migration `settings` snapshot) so we react to
        // what applyPerfModeReseedV2 just wrote earlier in this same transaction.
        // Limit to genuinely-weak TV boxes / car head units — exactly what V2 wrongly forced OFF. A LOW-tier
        // PHONE with the flag false almost always means the user deliberately opted out (to keep
        // carousels/canvas/crossfade), so don't clobber that choice; only repair the boxes V2 regressed.
        if (genuinelyLow &&
            iad1tya.echo.music.utils.DeviceForm.isTvOrCar(this) &&
            p[iad1tya.echo.music.constants.HighPerformanceModeKey] != true
        ) {
            p[iad1tya.echo.music.constants.HighPerformanceModeKey] = true
        }
        p[iad1tya.echo.music.constants.PerfModeCapabilityV3AppliedKey] = true
    }

    /**
     * The "Legacy Icon" option was removed. Users who had it enabled only have the now-deleted
     * `MainActivityLegacy` launcher alias active, so re-enable the default `MainActivityAlias`
     * (and disable the static one) to keep their home-screen icon working. Runs once.
     */
    private suspend fun migrateLegacyIcon(settings: androidx.datastore.preferences.core.Preferences) {
        if (settings[iad1tya.echo.music.constants.EnableLegacyIconKey] != true) return
        runCatching {
            val pm = packageManager
            pm.setComponentEnabledSetting(
                ComponentName(this, "iad1tya.echo.music.MainActivityAlias"),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            pm.setComponentEnabledSetting(
                ComponentName(this, "iad1tya.echo.music.MainActivityStatic"),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }.onFailure { Timber.e(it, "migrateLegacyIcon: failed to reset launcher alias") }
        dataStore.edit { it[iad1tya.echo.music.constants.EnableLegacyIconKey] = false }
    }

    private fun observeSettingsChanges() {
        // Bind the Spotify lyrics/Canvas client to the app context (same attach pattern as above) so
        // its static-object call sites (the lyrics provider, the player's canvas resolver) can read the
        // sp_dc session without DI. Inert until the user turns the toggles on.
        runCatching { iad1tya.echo.music.spotify.SpotifyMediaClient.attach(this) }

        // DIAGNOSTICS: keep the shared-log header's settings snapshot current, and write the per-launch
        // header once the first real values are in hand.
        //
        // A settings COLLECTOR rather than a one-shot read in initializeSettings, because the value the
        // owner needs is the one in force when the fault happened: a user who turns crossfade off and
        // then crashes must not send a header claiming it was on. distinctUntilChanged means this only
        // wakes when one of these six actually changes, so it costs nothing while music plays.
        //
        // `loggedIn` is a BOOLEAN derived from the cookie and the cookie itself never leaves this lambda
        // — the owner needs to know whether an account is attached, never which one.
        applicationScope.launch(Dispatchers.IO) {
            var headerWritten = false
            dataStore.data
                .map {
                    iad1tya.echo.music.utils.DiagnosticHeader.Settings(
                        crossfadeEnabled = it[iad1tya.echo.music.constants.CrossfadeEnabledKey] ?: false,
                        crossfadeSeconds = it[iad1tya.echo.music.constants.CrossfadeDurationKey] ?: iad1tya.echo.music.constants.CrossfadeDefaultSeconds,
                        // Row 585: always ON since 2026-12-18 (owner: no switch; MusicService.enhancedShuffleHint is fixed true).
                        enhancedShuffle = true,
                        safeVolume = it[iad1tya.echo.music.constants.SafeVolumeEnabledKey] ?: true,
                        audioOffload = it[iad1tya.echo.music.constants.AudioOffload] ?: false,
                        loggedIn = !it[InnerTubeCookieKey].isNullOrBlank(),
                    )
                }
                .distinctUntilChanged()
                .collect { snapshot ->
                    iad1tya.echo.music.utils.DiagnosticHeader.updateSettings(snapshot)
                    if (!headerWritten) {
                        headerWritten = true
                        iad1tya.echo.music.utils.AppLogger.logSessionHeader(applicationContext)
                    }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[VisitorDataKey] }
                .distinctUntilChanged()
                .collect { visitorData ->
                    YouTube.visitorData = visitorData?.takeIf { it != "null" }
                        ?: YouTube.visitorData().getOrNull()?.also { newVisitorData ->
                            dataStore.edit { settings ->
                                settings[VisitorDataKey] = newVisitorData
                            }
                        }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[DataSyncIdKey] }
                .distinctUntilChanged()
                .collect { dataSyncId ->
                    YouTube.dataSyncId = dataSyncId?.let {
                        it.takeIf { !it.contains("||") }
                            ?: it.takeIf { it.endsWith("||") }?.substringBefore("||")
                            ?: it.substringAfter("||")
                    }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            // HALLAZGO-061: the cookie persisting is NOT the same as the login completing — the
            // completion that enqueues the library syncs can still be cancelled afterwards. Watch
            // the logged-out -> logged-in EDGE here (process scope, never cancelled) and enqueue
            // the syncs on the transition, so the library fills even if the LoginScreen is gone.
            // #182: the predicate also fires on a logged-in -> logged-in change with a different
            // cookie (account switch A -> B), which used to leave the library pinned to the
            // previous account. The first emission is just the persisted cookie replayed at
            // startup: skip it, the cold-start recovery below handles that case with its
            // never-synced check instead.
            var previousCookie: String? = null
            var firstEmission = true
            dataStore.data
                .map { it[InnerTubeCookieKey] }
                .distinctUntilChanged()
                .collect { cookie ->
                    try {
                        YouTube.cookie = cookie
                    } catch (e: Exception) {
                        Timber.e(e, "Could not parse cookie. Clearing existing cookie.")
                        forgetAccount(this@App)
                    }
                    if (!firstEmission && shouldSyncOnCookieChange(previousCookie, cookie)) {
                        Timber.d("Cookie watcher: new logged-in session detected, enqueueing library syncs (HALLAZGO-061)")
                        syncUtils.syncLibraryAfterLogin()
                    }
                    firstEmission = false
                    previousCookie = cookie
                }
        }



        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { Triple(it[ContentCountryKey], it[ContentLanguageKey], it[AppLanguageKey]) }
                .distinctUntilChanged()
                .collect { (contentCountry, contentLanguage, appLanguage) ->
                    // Mirror the chosen app language to SharedPreferences so attachBaseContext can
                    // apply it at next cold start without a crash-prone blocking DataStore read.
                    getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
                        // No explicit in-app language => follow the device/system locale, not a
                        // forced "es". resolveAppLanguageTag() resolves SYSTEM_DEFAULT live to the
                        // real device locale, which also keeps search gl/hl on the device locale.
                        .putString(iad1tya.echo.music.utils.appLanguageMirrorKey(), appLanguage?.takeUnless { it == SYSTEM_DEFAULT } ?: SYSTEM_DEFAULT)
                        .apply()
                    val systemLocale = android.content.res.Resources.getSystem().configuration.locales[0] // audit phase 5: not the overwritten default
                    val effectiveAppLocale = appLanguage
                        ?.takeUnless { it == SYSTEM_DEFAULT }
                        ?.let { Locale.forLanguageTag(it) }
                        ?: systemLocale

                    YouTube.locale = YouTubeLocale(
                        gl = contentCountry?.takeIf { it != SYSTEM_DEFAULT }
                            ?: effectiveAppLocale.country.takeIf { it in CountryCodeToName }
                            ?: systemLocale.country.takeIf { it in CountryCodeToName }
                            ?: "US",
                        hl = contentLanguage?.takeIf { it != SYSTEM_DEFAULT }
                            ?: effectiveAppLocale.toLanguageTag().takeIf { it in LanguageCodeToName }
                            ?: effectiveAppLocale.language.takeIf { it in LanguageCodeToName }
                            ?: "en"
                    )
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { prefs ->
                    Pair(prefs[UseLoginForBrowse] ?: false, !prefs[InnerTubeCookieKey].isNullOrBlank())
                }
                .distinctUntilChanged()
                .drop(1)
                .collect { (enabled, loggedIn) ->
                    YouTube.useLoginForBrowse = enabled
                    if (enabled && loggedIn) {
                        // Toggle ON while signed in: refresh account library (upload pass included).
                        syncUtils.performFullSync()
                    }
                }
        }

        applicationScope.launch(Dispatchers.IO) {
            dataStore.data
                .map { it[IpVersionKey] }
                .distinctUntilChanged()
                .collect { ipVersion ->
                    YouTube.ipVersion = ipVersion?.toEnum(defaultValue = IpVersion.AUTO) ?: IpVersion.AUTO
                }
        }
    }

    /** Lean flag the current ImageLoader was built with (null = not built yet). Guarded by [imageLoaderLeanLock]. */
    private var imageLoaderBuiltLean: Boolean? = null
    private val imageLoaderLeanLock = Any()

    /**
     * Same idea as `imageCacheMirrorWasStale` in [initializeSettings]: a loader built before PrefsBridge's first
     * emission read LeanMode.isOn() = false. Called right after every emission is published (the first one, and
     * «Modo rendimiento» toggled while the app is open); if the flag the loader was built with differs, reset it once
     * so the rebuilt loader reads the real value.
     */
    private fun resetImageLoaderIfLeanWasStale() {
        val stale = synchronized(imageLoaderLeanLock) {
            val built = imageLoaderBuiltLean
            (built != null && built != iad1tya.echo.music.utils.LeanMode.isOn()).also { if (it) imageLoaderBuiltLean = null }
        }
        if (stale) runCatching { SingletonImageLoader.reset() }
    }

    /** True once this process has dealt with the old cacheDir/coil. Guarded by [imageDiskCacheDirLock]. */
    @Volatile
    private var imageDiskCacheDirMoved = false
    private val imageDiskCacheDirLock = Any()

    /**
     * Row 990 (owner 2026-12-06, data saving): the covers' disk cache lives in filesDir/coil, not cacheDir/coil —
     * Android empties cacheDir when storage runs low and every cover was then downloaded again (same reason as the
     * song cache and the animated covers, CanvasVideoCache). The old folder is MOVED once (a rename on the same
     * volume, no copy) so nobody re-downloads; if it cannot be moved, the old one is deleted off the main thread and
     * the cache starts empty. Called before any DiskCache opens the folder; main process only (row 98).
     */
    private fun imageDiskCacheDir(): java.io.File {
        val dir = filesDir.resolve("coil")
        if (imageDiskCacheDirMoved) return dir
        synchronized(imageDiskCacheDirLock) {
            if (!imageDiskCacheDirMoved) {
                runCatching {
                    val legacy = cacheDir.resolve("coil")
                    if (legacy.exists() && (dir.exists() || !legacy.renameTo(dir))) {
                        applicationScope.launch(Dispatchers.IO) { runCatching { legacy.deleteRecursively() } }
                    }
                }
                imageDiskCacheDirMoved = true
            }
        }
        return dir
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // Default the image cache to a large size (2 GB on disk, half the app's RAM in memory) so
        // artwork loads instantly and isn't re-downloaded; the user can still lower it in settings.
        // Read from a process-wide mirror instead of a main-thread runBlocking DataStore read (P46/H4).
        // The mirror is seeded at startup and updated SYNCHRONOUSLY by StorageSettings right before it
        // calls SingletonImageLoader.reset(), so a size change still rebuilds the loader with the fresh value.
        val cacheSize = imageCacheSizeMb()
        // Weak (LOW-tier) device: much smaller in-RAM image cache (15% vs 40%) so a low-RAM box doesn't thrash
        // decoding artwork (+ no fade below). Uses the CACHED device tier (cheap, non-blocking) instead
        // of a main-thread DataStore read, so newImageLoader never blocks the main thread (P46/H4). The loader is
        // built once at process start. The lean switch (row 395) takes the same path; LeanMode.isOn() is the
        // non-blocking snapshot read (false before its first emission, i.e. the normal path — if that first
        // emission says otherwise, resetImageLoaderIfLeanWasStale() rebuilds the loader once).
        val lean = synchronized(imageLoaderLeanLock) {
            iad1tya.echo.music.utils.LeanMode.isOn().also { imageLoaderBuiltLean = it }
        }
        val perfMode = iad1tya.echo.music.utils.DeviceCapabilities.tier(this) == iad1tya.echo.music.utils.DeviceTier.LOW ||
            lean
        // A television keeps the full look but the small in-RAM share (owner 2026-12-05: a TV closing while Inicio loads).
        val memCachePercent = if (perfMode || iad1tya.echo.music.utils.DeviceForm.isTelevision(this)) 0.15 else 0.40
        // Row 1278: the share is of the NORMAL per-app heap class. With largeHeap (the manifest) Coil's maxSizePercent reads
        // largeMemoryClass (read in its 3.6.3 bytecode: ContextsKt.totalAvailableMemoryBytes), so 40% of a 512 MB large heap came to ~205 MB of covers;
        // without largeHeap Coil reads memoryClass, which is what this uses (256 MB if unreadable: Coil's own fallback).
        val heapClassMb = runCatching { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).memoryClass }.getOrDefault(256)
        return ImageLoader.Builder(this).apply {
            // Perf mode: no fade animation on image load. RGB_565 (half the memory) only reaches the software decodes — the
            // requests with allowHardware(false); every other cover is a HARDWARE bitmap on API 26+
            // (Coil's default), which RGB_565 never applies to (row 1278).
            if (perfMode) {
                crossfade(false)
                allowRgb565(true)
            } else {
                crossfade(250)
            }
            allowHardware(true)

            components {
                // Render embedded cover art for local audio files (content://media/.../audio/media/{id}).
                // Local MP3/FLAC covers: map private-scheme strings to LocalAudioArtModel BEFORE Coil's
                // String→Uri mapper can mangle nested content:// URIs, then fetch APIC/folder art.
                // (share_log: FileNotFoundException "No content provider: localaudioart:content://…")
                add(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.StringMapper())
                add(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.CoilUriMapper())
                add(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.ModelKeyer())
                add(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.ModelFetcherFactory())
                add(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.Factory())
                // Row 1960: a cover on disk in another size serves before the network, and one cover asked by several places at once
                // (mini player, notification, colours) is downloaded once: Coil's default runs every one of those requests.
                @OptIn(coil3.annotation.ExperimentalCoilApi::class)
                val network = coil3.network.okhttp.OkHttpNetworkFetcherFactory(
                    concurrentRequestStrategy = { coil3.network.DeDupeConcurrentRequestStrategy() },
                )
                add(iad1tya.echo.music.utils.coil.CachedCoverFetcher.Factory(network))
                add(network)
            }

            memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes((memCachePercent * heapClassMb * 1024L * 1024L).toLong())
                    .build()
            }
            // Row 1278: with the activity gone (TRIM_MEMORY_UI_HIDDEN) Coil shrinks its memory cache to half and gives the full
            // size back at the next onActivityStarted (its own AndroidSystemCallbacks; the default 1.0 did nothing).
            memoryCacheMaxSizePercentWhileInBackground(0.5)
            if (cacheSize == 0) {
                diskCachePolicy(CachePolicy.DISABLED)
            } else {
                diskCache {
                    DiskCache.Builder()
                        .directory(imageDiskCacheDir())
                        .maxSizeBytes(cacheSize * 1024 * 1024L)
                        .build()
                }
            }
        }.build()
    }

    companion object {
        /**
         * Row 1253: completed once this start's EQ defaults ([migrateUniversalProV2Defaults20261214]) ran, or failed, so
         * MusicService's first output callback cannot write an old per-device profile over them (it waits for this, bounded).
         */
        val eqStartupDefaultsDone = kotlinx.coroutines.CompletableDeferred<Unit>()

        /** Bump when adding a new one-time default set so it re-seeds for everyone (and after restore). */
        const val CURRENT_SEED_VERSION = 6

        /**
         * Process-wide mirror of [MaxImageCacheSizeKey] so [newImageLoader] reads the image-cache size
         * WITHOUT a main-thread blocking DataStore read (P46/H4). It is:
         *  - seeded synchronously at process start from a cheap SharedPreferences copy ([seedImageCacheSizeMirror]),
         *  - re-seeded from the authoritative DataStore value once settings load (in initializeSettings), and
         *  - updated synchronously by StorageSettings right BEFORE SingletonImageLoader.reset() so the rebuilt
         *    ImageLoader reads the just-committed size ([updateImageCacheSizeMirror]).
         * The default matches newImageLoader's historical `?: 2048` fallback exactly.
         */
        const val DEFAULT_IMAGE_CACHE_SIZE_MB = 2048
        private const val IMAGE_CACHE_MIRROR_PREFS = "image_loader_prefs"
        private const val IMAGE_CACHE_MIRROR_KEY = "max_image_cache_size_mb"

        /**
         * "Aura has already run on the data you are looking at."
         *
         * MUST stay INCLUDED in `res/xml/backup_rules.xml` and `res/xml/data_extraction_rules.xml` —
         * unlike the DataStore and the licence prefs, which are excluded. Its whole job is to TRAVEL
         * with a platform restore, so that a first-ever APK install which nonetheless finds this flag
         * can recognise itself as restored rather than fresh. Excluding it silently reopens the hole.
         * Holds nothing sensitive: one boolean.
         */
        private const val INSTALL_MARKER_PREFS = "aura_install_marker"
        private const val INSTALL_MARKER_KEY = "install_seen"

        @Volatile
        private var imageCacheSizeMbMirror: Int = DEFAULT_IMAGE_CACHE_SIZE_MB

        /** Non-blocking read of the image-cache-size mirror (in MB), used by [newImageLoader]. */
        fun imageCacheSizeMb(): Int = imageCacheSizeMbMirror

        /**
         * Synchronously set the image-cache-size mirror (in-memory + a cheap SharedPreferences copy used to
         * seed the mirror on the next cold start). StorageSettings MUST call this right BEFORE
         * SingletonImageLoader.reset() so the rebuilt ImageLoader reads the just-committed size — this replaces
         * the former main-thread runBlocking DataStore read inside newImageLoader().
         */
        fun updateImageCacheSizeMirror(context: Context, sizeMb: Int) {
            imageCacheSizeMbMirror = sizeMb
            runCatching {
                context.applicationContext
                    .getSharedPreferences(IMAGE_CACHE_MIRROR_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(IMAGE_CACHE_MIRROR_KEY, sizeMb)
                    .apply()
            }
        }

        /** Seed the mirror synchronously at process start from the SharedPreferences copy (no DataStore blocking). */
        private fun seedImageCacheSizeMirror(context: Context) {
            imageCacheSizeMbMirror = runCatching {
                context.applicationContext
                    .getSharedPreferences(IMAGE_CACHE_MIRROR_PREFS, Context.MODE_PRIVATE)
                    .getInt(IMAGE_CACHE_MIRROR_KEY, DEFAULT_IMAGE_CACHE_SIZE_MB)
            }.getOrDefault(DEFAULT_IMAGE_CACHE_SIZE_MB)
        }

        /**
         * Process-wide SharedPreferences mirror of [MaxSongCacheSizeKey] so [AppModule.providePlayerCache] reads
         * the song-cache size WITHOUT a main-thread blocking DataStore read (mirrors the image-cache-size pattern
         * above). Default -1 == unlimited (NoOpCacheEvictor), matching providePlayerCache's historical `?: -1`.
         * Seeded + kept fresh reactively in [onCreate] (collect of the key's flow).
         */
        const val DEFAULT_SONG_CACHE_SIZE_MB = -1
        private const val SONG_CACHE_MIRROR_PREFS = "player_cache_prefs"
        private const val SONG_CACHE_MIRROR_KEY = "max_song_cache_size_mb"

        /** Non-blocking read of the song-cache-size mirror (in MB, -1 = unlimited), used by providePlayerCache. */
        fun songCacheSizeMb(context: Context): Int = runCatching {
            val prefs = context.applicationContext
                .getSharedPreferences(SONG_CACHE_MIRROR_PREFS, Context.MODE_PRIVATE)
            if (prefs.contains(SONG_CACHE_MIRROR_KEY)) {
                // Mirror present (steady state): cheap non-blocking read, no DataStore access.
                prefs.getInt(SONG_CACHE_MIRROR_KEY, DEFAULT_SONG_CACHE_SIZE_MB)
            } else {
                // First launch after this update (or after a device restore): the mirror hasn't been
                // seeded yet. Falling through to the default (-1 = unlimited) here would build the
                // SimpleCache with NoOpCacheEvictor even when the user configured a size limit. Do ONE
                // blocking DataStore read of the authoritative value ONLY in this unseeded case, then
                // seed the mirror so every subsequent launch hits the non-blocking path above.
                val authoritative = kotlinx.coroutines.runBlocking {
                    context.applicationContext.dataStore.data.first()[MaxSongCacheSizeKey]
                        ?: DEFAULT_SONG_CACHE_SIZE_MB
                }
                updateSongCacheSizeMirror(context, authoritative)
                authoritative
            }
        }.getOrDefault(DEFAULT_SONG_CACHE_SIZE_MB)

        /** Synchronously update the song-cache-size mirror SharedPreferences copy (read at the next process start). */
        fun updateSongCacheSizeMirror(context: Context, sizeMb: Int) {
            runCatching {
                context.applicationContext
                    .getSharedPreferences(SONG_CACHE_MIRROR_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(SONG_CACHE_MIRROR_KEY, sizeMb)
                    .apply()
            }
        }

        /**
         * Detach the YouTube account. THE single choke point: both logout buttons ("mantener datos"
         * and "borrar datos"), every account switch (all four `navigate("login")` entry points are
         * gated on being signed OUT, so a switch must pass through a logout first) and the collector
         * that gives up on an unparseable cookie all land here.
         */
        suspend fun forgetAccount(context: Context) {
            Timber.d("forgetAccount: Starting logout process")

            // Row 716: follow/unfollow taps still waiting in the per-channel queue belong to THIS account; dropped
            // before the session goes, so none of them is ever sent with the next account's cookie.
            iad1tya.echo.music.db.entities.ArtistEntity.dropPendingAccountCalls()
            // Row 835: the same for the like / library / save mailbox and its retry.
            iad1tya.echo.music.utils.AccountPush.forgetAccount()
            // Row 2102: and what its lists held.
            iad1tya.echo.music.utils.SyncUtils.forgetAccountLists(context)

            // Cut every artist row loose from the account BEFORE the credentials go, so a process death
            // mid-logout can never leave account-scoped markers next to a signed-out (or, worse, a
            // re-signed-in) app.
            //
            // Without this, "cerrar sesión (mantener datos)" cleared nothing in the database at all: it
            // removes six DataStore keys and stops. An artist the user unfollowed on account A stays in
            // the pending-UNSUBSCRIBE shape forever (the live unsubscribe fires but never clears the
            // markers, and the only consumer that does is the upload pass, which is OFF by default for
            // every existing customer). Sign into account B, turn the switch on, and the queue flushes
            // `subscribeChannel(id, false)` against B — 50 channels a pass — for artists B's owner never
            // unfollowed, irreversibly and invisibly until they open YouTube.
            //
            // `bookmarkedAt` and `followedByUserAt` are deliberately left alone: the first IS the
            // library that "mantener datos" promises to keep, and dropping the second would silently
            // lose the follows that had not been pushed up yet. `followedByUserAt` is NOT
            // account-neutral though — markArtistsSubscribedOnYtm copies it from the attached account's
            // remote list — so what stops it reaching the NEXT account is the upload-switch revocation
            // a few lines below. See ArtistSyncPolicy.afterAccountDetached for the full reasoning.
            // Best-effort: a database problem must never strand the user in a half-logged-out state.
            runCatching {
                withContext(Dispatchers.IO) {
                    MusicDatabaseEntryPoint.get(context).clearArtistAccountSyncMarkers()
                }
            }.onSuccess {
                Timber.d("forgetAccount: Artist account-sync markers cleared")
            }.onFailure {
                Timber.w(it, "forgetAccount: Could not clear the artist account-sync markers")
            }

            Timber.d("forgetAccount: Clearing DataStore preferences")
            context.dataStore.edit { settings ->
                settings.remove(InnerTubeCookieKey)
                settings.remove(VisitorDataKey)
                settings.remove(DataSyncIdKey)
                settings.remove(AccountNameKey)
                settings.remove(AccountEmailKey)
                settings.remove(AccountChannelHandleKey)
                // REVOKE the library-upload consent along with the session. The switch authorises Aura
                // to WRITE to a Google account; the consent was given for the account being detached
                // here, and it does not transfer to the next one.
                //
                // Without this line, "cerrar sesión (mantener datos)" left the switch ON while
                // `clearArtistAccountSyncMarkers` deliberately KEEPS `followedByUserAt` (see
                // ArtistSyncPolicy.afterAccountDetached — dropping it would destroy follows that were
                // never pushed). Every one of account A's follows therefore survived as a pending
                // SUBSCRIBE, and the first sync after signing into account B pushed them: hundreds of
                // `subscribeChannel(id, true)` calls against an account whose owner never followed any
                // of them, invisible until they open YouTube and permanent in their recommendations.
                // That is the owner's own original complaint ("me aparecen muchas suscripciones de
                // cantantes que no sigo") aimed at a different account.
                //
                // An EXPLICIT false, not a `remove`: `applyLibraryUploadOptInV1` decides `stored ?:
                // freshInstall`, so an absent key could be re-defaulted ON, and on a fresh install it
                // WAS ON without the user ever being asked (OFF since row 678, but the explicit false must
                // not depend on that default). A stored false survives that unconditionally.
                // The new account's owner turns it on themselves in Ajustes ▸ Sincronización — which is
                // exactly what ArtistSyncPolicy.afterAccountDetached claims, and now actually holds.
                //
                // This does NOT weaken the live requirement: `ArtistEntity.toggleLike`,
                // `SongEntity.toggleLike` and `LibraryUploadSync.flushPendingUnsubscribes` never read
                // this switch, so a follow/unfollow/like the user taps while signed in still reaches
                // the account immediately.
                settings[iad1tya.echo.music.constants.YtmUploadSyncKey] =
                    iad1tya.echo.music.utils.LibraryUploadOptIn.onAccountDetached()
            }
            Timber.d("forgetAccount: DataStore preferences cleared")
            // Row 991: the online lists kept on the phone and in memory («Me gusta» and other private ones) go with the account —
            // after its email is gone, so a repair pass still running keeps nothing more (OnlinePlaylistViewModel.keep).
            iad1tya.echo.music.viewmodels.OnlinePlaylistViewModel.trimMemory()
            runCatching {
                withContext(Dispatchers.IO) {
                    iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
                        .removeAll(iad1tya.echo.music.viewmodels.OnlinePlaylistKept.PREFIX)
                }
            }

            
            Timber.d("forgetAccount: Clearing YouTube object auth state")
            // Never log auth values (cookie/visitorData/dataSyncId) — just whether they were present.
            Timber.d("forgetAccount: Before - hadCookie=${YouTube.cookie != null}")
            YouTube.cookie = null
            YouTube.visitorData = null
            YouTube.dataSyncId = null
            // Row 2102: again now that nothing reads as this account, for a refresh that finished while it was closing.
            iad1tya.echo.music.utils.SyncUtils.forgetAccountLists(context)
            Timber.d("forgetAccount: After - auth cleared")

            
            Timber.d("forgetAccount: Clearing WebView CookieManager")
            withContext(Dispatchers.Main) {
                android.webkit.CookieManager.getInstance().apply {
                    removeAllCookies { removed ->
                        Timber.d("forgetAccount: CookieManager.removeAllCookies callback: removed=$removed")
                    }
                    flush()
                }
            }
            Timber.d("forgetAccount: Logout process complete")
        }
    }

    /**
     * BETA-042: one snapshot at every cold start so the app.log the owner shares already
     * has the version, permissions and capabilities the first reply needs. Values only —
     * no user data (regola 4 AGENTS).
     */
    private fun logBootDiagnostics() {
        val msg = "BootDiag v=" + BuildConfig.VERSION_NAME +
            " code=" + BuildConfig.VERSION_CODE +
            " flavor=" + BuildConfig.FLAVOR +
            " build=" + BuildConfig.BUILD_TYPE +
            " perm.audio=" + (androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED) +
            " perm.notif=" + (androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED) +
            " speech=" + android.speech.SpeechRecognizer.isRecognitionAvailable(this) +
            // BETA-043: dataSaver is the #1 video-mystery suspect (the owner asked "no sé cómo
            // comprobar si está funcionando el ahorro de datos" the same day video "broke" — if
            // he turned it ON to test it, it filters video songs from every queue and the chip
            // vanishes: reads exactly as "ya no reproduce los videos"). Same one-shot DataStore
            // first() read the other seeds here use; App.onCreate already tolerates it.
            " dataSaver=" + runCatching {
                kotlinx.coroutines.runBlocking {
                    dataStore.data.first()[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false
                }
            }.getOrDefault(false)
        Timber.tag("BootDiag").i(msg)
    }
}

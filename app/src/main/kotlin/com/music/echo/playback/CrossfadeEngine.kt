package iad1tya.echo.music.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.SQLException
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import coil3.imageLoader
import com.google.common.util.concurrent.MoreExecutors
import com.music.innertube.PlaybackMetricsSession
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.android.AndroidEntryPoint
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AudioNormalizationKey
import iad1tya.echo.music.constants.AudioOffload
import iad1tya.echo.music.constants.AudioQualityKey
import iad1tya.echo.music.constants.AutoDownloadOnLikeKey
import iad1tya.echo.music.constants.AutoSkipNextOnErrorKey
import iad1tya.echo.music.constants.CrossfadeCurveKey
import iad1tya.echo.music.constants.CrossfadeDurationKey
import iad1tya.echo.music.constants.CrossfadeEnabledKey
import iad1tya.echo.music.constants.CrossfadeGaplessKey
import iad1tya.echo.music.constants.DisableLoadMoreWhenRepeatAllKey
import iad1tya.echo.music.constants.DiscordActivityNameKey
import iad1tya.echo.music.constants.DiscordActivityTypeKey
import iad1tya.echo.music.constants.DiscordAdvancedModeKey
import iad1tya.echo.music.constants.DiscordButton1TextKey
import iad1tya.echo.music.constants.DiscordButton1VisibleKey
import iad1tya.echo.music.constants.DiscordButton2TextKey
import iad1tya.echo.music.constants.DiscordButton2VisibleKey
import iad1tya.echo.music.constants.DiscordStatusKey
import iad1tya.echo.music.constants.DiscordTokenKey
import iad1tya.echo.music.constants.DiscordUseDetailsKey
import iad1tya.echo.music.constants.EnableDiscordRPCKey
import iad1tya.echo.music.constants.EnableLastFMScrobblingKey
import iad1tya.echo.music.constants.ExportedFileUrisKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HistoryDuration
import iad1tya.echo.music.constants.IpVersionKey
import iad1tya.echo.music.constants.LastFMUseNowPlaying
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleLike
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleRepeatMode
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleShuffle
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleStartRadio
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.PauseListenHistoryKey
import iad1tya.echo.music.constants.PauseOnMute
import iad1tya.echo.music.constants.PersistentQueueKey
import iad1tya.echo.music.constants.PersistentShuffleAcrossQueuesKey
import iad1tya.echo.music.constants.PlayerVolumeKey
import iad1tya.echo.music.constants.PreventDuplicateTracksInQueueKey
import iad1tya.echo.music.constants.PreviousQueueOfferKey
import iad1tya.echo.music.constants.RememberShuffleAndRepeatKey
import iad1tya.echo.music.constants.RepeatModeKey
import iad1tya.echo.music.constants.ResumeOnBluetoothConnectKey
import iad1tya.echo.music.constants.SafeVolumeEnabledKey
import iad1tya.echo.music.constants.ScrobbleDelayPercentKey
import iad1tya.echo.music.constants.ScrobbleDelaySecondsKey
import iad1tya.echo.music.constants.ScrobbleMinSongDurationKey
import iad1tya.echo.music.constants.ShowLyricsKey
import iad1tya.echo.music.constants.ShuffleModeKey
import iad1tya.echo.music.constants.ShufflePlaylistFirstKey
import iad1tya.echo.music.constants.SimilarContent
import iad1tya.echo.music.constants.SkipSilenceInstantKey
import iad1tya.echo.music.constants.SkipSilenceKey
import iad1tya.echo.music.constants.SpatialAudioEnabledKey
import iad1tya.echo.music.constants.SpatialAudioProfileKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.EnhancedShuffleContextEntity
import iad1tya.echo.music.db.entities.EnhancedShufflePlayedEntity
import iad1tya.echo.music.db.entities.Event
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.db.entities.LyricsEntity
import iad1tya.echo.music.db.entities.RelatedSongMap
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.di.DownloadCache
import iad1tya.echo.music.di.PlayerCache
import iad1tya.echo.music.eq.EqualizerService
import iad1tya.echo.music.eq.audio.CustomEqualizerAudioProcessor
import iad1tya.echo.music.eq.audio.NormalizationGainAudioProcessor
import iad1tya.echo.music.eq.audio.SpatialAudioProfile
import iad1tya.echo.music.eq.audio.SpatialOutputKind
import iad1tya.echo.music.eq.audio.TruePeakLimiterAudioProcessor
import iad1tya.echo.music.eq.audio.dbToLinear
import iad1tya.echo.music.eq.audio.effectiveLoudnessDb
import iad1tya.echo.music.eq.audio.isPlayingLoudnessFrozen
import iad1tya.echo.music.eq.audio.loudnessMakeupDb
import iad1tya.echo.music.eq.audio.normalizationMultiplier
import iad1tya.echo.music.eq.data.EQProfileRepository
import iad1tya.echo.music.extensions.SilentHandler
import iad1tya.echo.music.extensions.collect
import iad1tya.echo.music.extensions.collectLatest
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.findNextMediaItemById
import iad1tya.echo.music.extensions.mediaItems
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.setOffloadEnabled
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.toPersistQueue
import iad1tya.echo.music.extensions.toQueue
import iad1tya.echo.music.lyrics.LyricsHelper
import iad1tya.echo.music.models.PersistPlayerState
import iad1tya.echo.music.models.PersistQueue
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.MusicService.Companion.CROSSFADE_PRELOAD_LEAD_MS
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.AudioOffloadGate
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import iad1tya.echo.music.playback.audio.DjFlavor
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjMixShape
import iad1tya.echo.music.playback.audio.DjOutFx
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjOutStyles
import iad1tya.echo.music.playback.audio.SilenceDetectorAudioProcessor
import iad1tya.echo.music.playback.queues.EmptyQueue
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.playback.queues.Queue
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.playback.queues.filterExplicit
import iad1tya.echo.music.playback.queues.filterNonMusicForAutoQueue
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.utils.CoilBitmapLoader
import iad1tya.echo.music.utils.DiscordRPC
import iad1tya.echo.music.utils.NetworkConnectivityObserver
import iad1tya.echo.music.utils.ScrobbleManager
import iad1tya.echo.music.utils.ShareLinks
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.exportedFileUriExists
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.localeAwareContext
import iad1tya.echo.music.utils.parseExportedFileUriMap
import iad1tya.echo.music.utils.privacySafeSummary
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.widget.EchoMusicWidgetManager
import iad1tya.echo.music.widget.MusicWidgetReceiver
import iad1tya.echo.music.widget.TurntableWidgetReceiver
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.OkHttpClient
import timber.log.Timber

/**
 * Plan C1, phase 2 (row 352): the CROSSFADE engine (scheduling, tail-silence detection, the secondary
 * player, the swap and its gain curves, cleanup) moved out of MusicService.kt into its own file. Every
 * function is byte-for-byte the member it was, now an `internal` extension of MusicService; the members
 * they read went from private to internal. Behaviour unchanged — the registry's crossfade rows (e.g. #308) and the
 * crossfade invariant (duration, curve, math of the fade) still live in this exact code.
 */
/**
 * AIMP-style smooth entry: wait until audio is actually rendering, then a short ~400ms sine ramp
 * so the skip is not a slam. Owner: songs were taking too long to start — the old 1.6s quieterstep
 * swell (first quarter almost silent) felt like the track had not begun. Volume-only.
 *
 * 🔴 2026-09-17 — *"a veces las canciones inician cortadas cuando cambio a mano, y en Android
 * Auto también"*. Eran DOS agujeros de esta función, los dos con el volumen como víctima; el
 * razonamiento completo y los umbrales están en [ManualFadeIn]:
 *
 *  - la espera muda miraba `isPlaying`, que es FALSO mientras el foco está suprimido (ducking, un
 *    aviso del coche) aunque ya esté saliendo audio, y aguantaba hasta 8 s con el volumen en 0 —
 *    hasta ocho segundos de canción sonando a cero, y encima al agotarse rampaba desde cero otra
 *    vez. Ahora mira el estado real y la espera muda dura poco más de un segundo; si se agota se
 *    devuelve el volumen ENTERO de golpe, porque perder el fundido es mejor que perder la entrada;
 *  - la rampa cortaba con `if (isCrossfading) break` y el `finally` restauraba solo
 *    `if (!isCrossfading)`: la MISMA condición, así que un crossfade encima dejaba el volumen
 *    clavado en el escalón que tocara. Ahora se restaura siempre (salvo que una entrada más nueva
 *    ya sea la dueña del volumen); el crossfade fija el suyo en su primer tic, así que no le quita
 *    nada.
 */
internal fun MusicService.fadeInOnManualChange() {
    if (manualDjJob?.isActive == true) return // row 1307: the manual DJ transition already owns this change's volume
    manualFadeInJob?.cancel()
    if (!playerVolumeInitialized) return
    if (!ManualFadeIn.worthFading(isMuted.value, playerVolume.value)) return
    val target = playerVolume.value
    lateinit var self: Job
    self = scope.launch {
        try {
            player.volume = 0f
            // WAIT for the audio to actually RENDER before ramping (bounded): a wall-clock ramp from
            // the transition callback finished into SILENCE and the real audio then slammed in.
            var waited = 0L
            while (isActive &&
                ManualFadeIn.shouldKeepWaiting(
                    waitedMs = waited,
                    audible = ManualFadeIn.audible(
                        ready = player.playbackState == Player.STATE_READY,
                        playWhenReady = player.playWhenReady,
                    ),
                )
            ) {
                delay(ManualFadeIn.WAIT_POLL_MS)
                waited += ManualFadeIn.WAIT_POLL_MS
            }
            // Se agotó la espera: la canción ya lleva sonando un rato y rampar desde cero AHORA es
            // exactamente el corte del que se queja. El `finally` devuelve el volumen entero.
            if (!isActive ||
                !ManualFadeIn.audible(
                    ready = player.playbackState == Player.STATE_READY,
                    playWhenReady = player.playWhenReady,
                )
            ) {
                return@launch
            }
            // Audible on the first step (~−12 dB), full level in ~400ms. Equal-power sine, no
            // smootherstep hold-at-silence.
            val stepTime = ManualFadeIn.RAMP_MS / ManualFadeIn.STEPS
            for (i in 1..ManualFadeIn.STEPS) {
                if (!isActive) break
                player.volume = target * ManualFadeIn.stepGain(i) * sleepFadeGain
                delay(stepTime)
            }
        } finally {
            runCatching {
                // Exact restore, mute-aware — never strand the volume below the user's setting.
                // IDENTITY guard: on rapid skips a NEWER fade may already own the volume (it just set
                // 0f); a cancelled older job restoring FULL volume after that would kill the new
                // fade-in. Only the job still registered as current restores.
                if (playerVolumeInitialized) {
                    ManualFadeIn.finalVolume(
                        isCurrentJob = manualFadeInJob === self,
                        muted = isMuted.value,
                        userVolume = playerVolume.value,
                    )?.let { player.volume = it * sleepFadeGain }
                }
            }
        }
    }
    manualFadeInJob = self
}

internal fun MusicService.scheduleCrossfade() {
    crossfadeTriggerJob?.cancel()
    crossfadeTriggerJob = null
    crossfadePreloadJob?.cancel()
    crossfadePreloadJob = null
    crossfadeReadyJob?.cancel()
    crossfadeReadyJob = null
    crossfadeTailArmJob?.cancel()
    crossfadeTailArmJob = null
    tailQuietRecheckJob?.cancel()
    tailQuietRecheckJob = null
    // Tail-silence detection is only valid inside the fade window this call is about to (re)compute —
    // disarm on every (re)schedule (track change, seek, queue change) so a stale arm can't fire.
    playerSilenceProcessors[player]?.tailDetectEnabled = false
    djMixPlanLength() // row 2318: before anything below reads how long this song's mix is
    djMixPlanPro() // row 2370: and so is this
    tailFadeOutFiredId = null // row 1586: a fade-out fire is valid only for the fade it started
    tailEarlyStartFiredId = null // row 1618: the same for an early start
    // Release any incoming player we preloaded for a transition that's no longer happening (user
    // skipped, seeked, queue changed) so we never leak a second ExoPlayer.
    if (!isCrossfading) {
        // REUSE a still-valid preload (thermal audit): scheduleCrossfade fires from ~6 event sites
        // (playWhenReady flips, rebuffer→READY, in-song seeks...), and unconditionally tearing the
        // buffered secondary down meant building 2-4 full ExoPlayers per song — each with native
        // processor init, an O(N) queue copy and up to 12 s of re-buffering (network + decode heat).
        // Keep it ONLY when:
        //  • the TIMELINE VERSION is unchanged (a counter bumped by every onTimelineChanged): the
        //    secondary holds a queue COPY that becomes the LIVE queue at the swap, so ANY timeline
        //    mutation — append, remove, drag-reorder past the next item, replaceMediaItem with the
        //    same id (Opus refetch, video URI) — makes the copy stale. Same-target+same-count alone
        //    provably missed reorders and replacements (adversarial round);
        //  • the next target still matches (shuffle reorder without timeline change);
        //  • AND every early-return below would NOT fire — a kept player is only legal on the path
        //    that reaches the trigger scheduling, otherwise it sits prepared with NO trigger job
        //    (an orphan holding codecs + 12 s of buffer indefinitely).
        val dropReason = secondaryPlayer?.let { sec ->
            val targetIdx = CrossfadePlanning.crossfadeTargetIndex(
                player.repeatMode == REPEAT_MODE_ONE,
                player.currentMediaItemIndex,
                player.nextMediaItemIndex
            )
            val liveTarget = if (targetIdx != C.INDEX_UNSET && targetIdx < player.mediaItemCount) {
                runCatching { player.getMediaItemAt(targetIdx).mediaId }.getOrNull()
            } else null
            CrossfadePlanning.preloadDropReason(
                liveTargetMediaId = liveTarget,
                timelineVersionUnchanged = secondaryTimelineVersion == timelineVersion,
                secondaryMediaId = runCatching { sec.currentMediaItem?.mediaId }.getOrNull(),
                highPerformanceModeHint = highPerformanceModeHint,
                crossfadeEnabled = crossfadeEnabled,
                videoMode = _videoMode.value,
                durationMs = player.duration,
                crossfadeDurationMs = crossfadeDuration.toLong(),
                // Row 1609 (owner 2026-12-17, «mezclar siempre»): an album in order is mixed like any other pair now.
                gaplessBypass = crossfadeGapless && isNextItemGapless()
            )
        } ?: "sleep-after-song".takeIf { secondaryPlayer != null && sleepTimerEndsWithSong(player.currentMediaItem?.mediaId) }
            ?: "dj-start".takeIf { secondaryPlayer != null && djMixSoftStartGone() } // row 2363
            // Row 2406: made on the 32-bit route before the DJ was turned on, where its speed cannot be changed.
            ?: "dj-format".takeIf { crossfadeDjHint && secondaryPlayer?.let { playerDjFilters[it] }?.let { it.onFloat && it.from16Bit } == true }
        val keepPreload = secondaryPlayer != null && dropReason == null
        if (dropReason != null) {
            // Row 1260: why the buffered incoming player is thrown away, and how close to the fade (ids/numbers only).
            val dur = player.duration
            val toTriggerMs = if (dur == C.TIME_UNSET) -1L else dur - crossfadeDuration.toLong() - player.currentPosition
            traceCrossfade("preload-drop", "why=$dropReason tlReason=$lastTimelineChangeReason toTriggerMs=$toTriggerMs")
        }
        if (!keepPreload) {
            secondaryPlayer?.let {
                // Silence too — this is the MOST frequent teardown of the three (it runs whenever a
                // preloaded incoming player is discarded: skip, seek, queue change), so omitting it here
                // leaked a HashMap entry keyed by a released ExoPlayer on nearly every user interaction.
                playerSilenceProcessors.remove(it)
                playerNormProcessors.remove(it)
                playerLimiterProcessors.remove(it)
                playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
                it.stop()
                // NO clearMediaItems: redundant before release() and a mutation-race trigger (see
                // secondaryPlayerListener teardown / CRASH_REPORTS #2).
                it.release()
            }
            // Inside the if — an unconditional null here ORPHANED the kept player (nulled without
            // release, rebuilt from scratch anyway): the exact leak this block exists to prevent.
            secondaryPlayer = null
            djTape?.discard() // row 2404
            djMix.softStart = null // row 2363
            djMixPlanPro() // row 2370: nothing is prepared any more
        }
    }
    // High-Performance Mode: crossfade is force-disabled (crossfadeEnabled already reflects this via the
    // perf-gated flow at collect time). This explicit, cheap @Volatile guard makes the intent robust and
    // self-documenting — transitions fall back to normal gapless/simple playback (a single decoder, no
    // second ExoPlayer) on weak/TV/car devices. No-op on capable devices: perf mode off → hint false →
    // falls through to the unchanged 9s equal-power crossfade path below. The cleanup above still ran, so
    // any incoming player preloaded before perf mode toggled on is released rather than leaked.
    if (highPerformanceModeHint) return
    if (!crossfadeEnabled || player.duration == C.TIME_UNSET) return
    if (player.duration <= crossfadeDuration) {
        traceCrossfade("skip-short", "dur=${player.duration}ms <= fade window — no blend possible")
        return
    }
    // Crossfade builds a SECOND ExoPlayer and copies the queue into it; the video item (a cache-less
    // muxed source with no TextureView attached on the secondary player) would break. Skip crossfade
    // entirely while video mode is on.
    if (_videoMode.value) return
    if (crossfadeGapless && isNextItemGapless()) {
        traceCrossfade("gapless-bypass", "same-album pair -> deliberate gapless advance (Ajustes)")
        return
    }
    if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) {
        // Last item with NO next: if auto-radio (infinite queue) is on, seed it NOW — early, while this song
        // still has time left — so a real crossfade INTO the first radio song is possible. A bare return here
        // is why the infinite queue used to continue with a hard cut. appendSeed() re-arms scheduleCrossfade()
        // once the items land, so the fade then targets the freshly-appended next song.
        if (!radioSeedInFlight && autoLoadMoreHint &&
            player.currentMediaItem?.mediaId != null &&
            emptySeedMemory?.holds(queueGeneration, player.currentMediaItem?.mediaId, android.os.SystemClock.elapsedRealtime()) != true
        ) {
            startRadioSeamlessly()
        }
        return
    }

    val targetMediaId = player.currentMediaItem?.mediaId
    if (sleepTimerEndsWithSong(targetMediaId)) return

    // PER-SONG TAIL MEMORY: if a previous play measured this song's trailing silence, anchor the
    // trigger at (musical end - fade window) instead of (file end - fade window) — the decay covers
    // the last seconds of MUSIC and completes right as the music ends; the silent tail never plays.
    // Clamped so a bad hint can never pull the trigger absurdly early; no hint → live tail tiers
    // below remain the first-play path.
    val tailHint = CrossfadePlanning.effectiveTailHint(
        // Row 1260: only on the duration it was learnt on (another version of the same id must not be cut by it).
        rawHintMs = targetMediaId?.takeIf {
            TailSilenceHintStore.durationMatches(tailSilenceHintDurationMs[it], player.duration)
        }?.let { tailSilenceHintMs[it] }
            ?: targetMediaId?.let { djMixMeasuredTailMs(it) } // row 2338: measured before it sounds
            ?: 0L,
        durationMs = player.duration,
        crossfadeDurationMs = crossfadeDuration.toLong()
    )
    // Row 1618 (owner 2026-12-17, «Empezar antes sin cortar»): a song with no measured tail of its own (neither the tail
    // memory nor the DJ measure, on this duration) starts its automatic fade earlier by the typical tail of the songs
    // already measured; the blend then stretches to the end of the file, so its ending is never cut (row 208).
    val tailMeasured = targetMediaId != null && (
        TailSilenceHintStore.durationMatches(tailSilenceHintDurationMs[targetMediaId], player.duration) ||
            djMix.facts[targetMediaId]?.let {
                it.relTailMs >= 0L && TailSilenceHintStore.durationMatches(it.durationMs, player.duration)
            } == true
        )
    val earlyStartMs = if (tailMeasured || djMix.pro != null) 0L else CrossfadePlanning.effectiveTailHint(
        rawHintMs = CrossfadePlanning.typicalTailMs(tailSilenceHintMs.values, crossfadeDuration.toLong(), blendRoomMs(crossfadeDuration)),
        durationMs = player.duration,
        crossfadeDurationMs = crossfadeDuration.toLong()
    )
    val triggerTime = CrossfadePlanning.triggerTimeMs(
        player.duration, tailHint + earlyStartMs, crossfadeDuration.toLong()
    ).let { it - djMixFallsEarlierMs(targetMediaId, it) } // row 2392
    // Already INSIDE the fade window (near-end seek; radio items landing during the last seconds and
    // re-arming this schedule): fire the fade NOW instead of bailing. The old `return` here is why a
    // late re-arm could still end in a hard cut — every guard re-runs inside startCrossfade anyway.
    // Owner 2026-12-21 («Pareja + frases»): the room to start a beat-matched blend earlier, on a phrase, and still stretch it to the end.
    djMix.phraseRoomMs = CrossfadePlanning.phraseRoomMs(crossfadeDuration.toLong(), tailHint, earlyStartMs, blendRoomMs(crossfadeDuration))
    val delayMs = djMixAlignedDelayMs(CrossfadePlanning.triggerDelayMs(triggerTime, player.currentPosition)) // row 1474
    djMixPlanSoftStart() // row 2363
    val phraseStretch = (djMix.beatPlan?.takeIf { it.outId == targetMediaId }?.phraseEarlyMs ?: 0L) > 0L
    if (tailHint > 0) {
        traceCrossfade("hint-anchor", "learnedTail=${tailHint}ms — fade covers the last music, not the silence")
    }

    // Preload (build + buffer) the incoming player a few seconds BEFORE the fade so it's already
    // playing the instant the fade starts. This removes the occasional cut/gap on slow networks,
    // where the incoming player used to begin buffering only when the fade had already started.
    // Row 2230 (owner 2026-12-24, silence between cloud songs): the next cloud song still to be fetched loads earlier.
    val nextUncachedCloud = nextIsUncachedCloud()
    val preloadDelay = CrossfadePlanning.preloadDelayMs(
        delayMs,
        CrossfadePlanning.preloadLeadMs(nextUncachedCloud, CROSSFADE_PRELOAD_LEAD_MS)
    )
    crossfadePreloadJob = scope.launch {
        delay(preloadDelay)
        if (isActive && !isCrossfading && player.isPlaying &&
            player.currentMediaItem?.mediaId == targetMediaId
        ) {
            val targetIndex = CrossfadePlanning.crossfadeTargetIndex(
                player.repeatMode == REPEAT_MODE_ONE,
                player.currentMediaItemIndex,
                player.nextMediaItemIndex
            )
            prepareSecondaryPlayer(targetIndex)
        }
    }

    // TAIL DETECTION — arm the detector for the final stretch of THIS track (its own job so the
    // window can be WIDER than the preload lead). Two tiers fire the fade at the end of the MUSIC
    // instead of the FILE:
    //  • true silence (≥3.5s under ~-42 dBFS): the audible content is over — long silent tails no
    //    longer produce a dead gap before the next song;
    //  • "musical end" (≥2.5s under ~-25 dBFS): the song entered its mastered fade-out / quiet ending
    //    — the crossfade starts THERE, over a still-audible ending, so the blend (old going down +
    //    new rising on top) is actually HEARD. Position-guarded in the handler.
    // Window: the WHOLE track (owner order — no silent gap ever; mid-song safety lives in the
    // handler's position-tiered thresholds). Measure-only. HONEST
    // SCOPE: media3 only feeds custom processors on the 16-bit INT pipeline (Opus/AAC/16-bit FLAC —
    // the vast majority of content); the hi-res FLOAT pipeline (24-bit on capable devices) bypasses
    // the whole custom chain — covered since 0.6.131 by the sink-level tap (ForwardingAudioSink →
    // measureExternal), so FLOAT content is measured too.
    // WHOLE-TRACK arming (owner order: the transition must fire NO MATTER how many seconds of silence
    // the song carries — never a dead gap). The position-tiered handler keeps mid-song safety: far from
    // the end TRUE silence needs ≥7s continuous (a skit/grand-pause can't fire), near the end 3.5s, and
    // the -25dB "musical end" tier only acts inside (fade+4s). Same-track re-arms preserve counters
    // (identity check + the processor no longer wipes state on a brief disarm); a new track resets.
    // Cost: per-frame abs+compare on the already-hot audio thread — trivial vs decode/EQ.
    playerSilenceProcessors[player]?.let {
        val armId = player.currentMediaItem?.mediaId
        if (tailArmedMediaId != armId) {
            it.resetTracking()
            tailArmedMediaId = armId
            leadHintTrustedForArmedTrack = player.currentPosition <= 2_000L
        } else if (player.currentPosition > 2_000L && it.leadingSilenceUsOrNegative() < 0L) {
            // Same-track re-arm past the intro with nothing finalized yet: a seek moved counting away
            // from the beginning — the eventual finalize would be interior audio, not the intro.
            leadHintTrustedForArmedTrack = false
        }
        it.tailDetectEnabled = true
    }

    // Row 1260: once per song and player — when the fade is due, when the incoming starts loading, and the learnt tail.
    val armKey = "$targetMediaId@${System.identityHashCode(player)}"
    if (armKey != lastArmedTraceKey) {
        lastArmedTraceKey = armKey
        traceCrossfade("armed", "delayMs=$delayMs preloadInMs=$preloadDelay durMs=${player.duration} hintMs=$tailHint")
        if (earlyStartMs > 0L) traceCrossfade("typical-tail", "earlyMs=$earlyStartMs samples=${tailSilenceHintMs.size}") // row 1618
    }

    crossfadeTriggerJob = scope.launch {
        delay(delayMs)
        if (isActive && player.isPlaying && player.currentMediaItem?.mediaId == targetMediaId) {
            // Row 1618: this fade's blend stretches; owner 2026-12-21: so does one started earlier to land on a phrase.
            if (earlyStartMs > 0L || phraseStretch) tailEarlyStartFiredId = targetMediaId
            startCrossfade()
        }
    }
    djMixOnSchedule(targetMediaId, delayMs) // row 1470
}

/**
 * Row 903 — «no fade inside an album played in order» (owner decision H17), the default for every crossfade:
 * true when the current and the next queue items are consecutive tracks of the same album and the queue
 * advances in order ([AlbumInOrder]). The album positions live in the database, so the first sight of a
 * (current → next) pair answers `false` and looks them up ONCE, off the main thread (one indexed query per
 * pair, i.e. per track — never per frame); a `true` verdict re-runs [scheduleCrossfade], which then drops the
 * preload and skips the fade. Unknown positions (an album that was never saved) keep the crossfade as it is.
 */
/** Row 2230: the song the automatic blend goes into is a cloud song not yet whole in either cache. */
internal fun MusicService.nextIsUncachedCloud(): Boolean = CrossfadePlanning.crossfadeTargetIndex(
    player.repeatMode == REPEAT_MODE_ONE,
    player.currentMediaItemIndex,
    player.nextMediaItemIndex
).takeIf { it != C.INDEX_UNSET && it < player.mediaItemCount }
    ?.let { runCatching { player.getMediaItemAt(it).mediaId }.getOrNull() }
    ?.let {
        iad1tya.echo.music.cloud.CloudSongIds.isCloud(it) &&
            !iad1tya.echo.music.cloud.CloudPlayback.isComplete(downloadCache, it) &&
            !iad1tya.echo.music.cloud.CloudPlayback.isComplete(playerCache, it)
    } == true

internal fun MusicService.isAlbumInOrderPair(): Boolean {
    if (player.shuffleModeEnabled || player.repeatMode == REPEAT_MODE_ONE) return false
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return false
    val current = player.currentMediaItem ?: return false
    val next = runCatching { player.getMediaItemAt(nextIndex) }.getOrNull() ?: return false
    val key = AlbumInOrder.pairKey(current.mediaId, next.mediaId) ?: return false
    if (key == albumInOrderKey) return albumInOrderVerdict
    albumInOrderKey = key
    albumInOrderVerdict = false
    albumInOrderJob?.cancel()
    val albumId = current.metadata?.album?.id
    if (albumId.isNullOrEmpty() || albumId != next.metadata?.album?.id) return false
    val currentId = current.mediaId
    val nextId = next.mediaId
    albumInOrderJob = scope.launch {
        val maps = withContext(Dispatchers.IO) {
            runCatching { database.songAlbumMapsIn(albumId, listOf(currentId, nextId)) }.getOrNull()
        } ?: return@launch
        val verdict = AlbumInOrder.isInOrderPair(
            currentAlbumId = albumId,
            currentAlbumIndex = maps.firstOrNull { it.songId == currentId }?.index,
            nextAlbumId = albumId,
            nextAlbumIndex = maps.firstOrNull { it.songId == nextId }?.index,
            shuffle = false, // re-checked live at the top of every call
            repeatOne = false,
        )
        if (albumInOrderKey != key) return@launch
        albumInOrderVerdict = verdict
        if (verdict && !isCrossfading) scheduleCrossfade()
    }
    return false
}

internal fun MusicService.isNextItemGapless(): Boolean {
    val current = player.currentMediaItem?.mediaMetadata ?: return false
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return false
    val next = player.getMediaItemAt(nextIndex).mediaMetadata
    return current.albumTitle != null && current.albumTitle == next.albumTitle
}

/** Per-song tail memory writer. The measurement semantics are pure ([CrossfadePlanning.classifyTailHint]:
 *  sub-2s "tails" CLEAR any stale learned value, implausible values (> half the song) are ignored
 *  outright); only the map itself (size cap, put/remove) lives here. */
internal fun MusicService.storeTailHint(mediaId: String?, hintMs: Long, durationMs: Long) {
    if (mediaId == null) return
    val changed = when (CrossfadePlanning.classifyTailHint(hintMs, durationMs)) {
        CrossfadePlanning.TailHintAction.Ignore -> return
        CrossfadePlanning.TailHintAction.ClearEntry -> {
            tailSilenceHintDurationMs.remove(mediaId)
            tailSilenceHintMs.remove(mediaId) != null
        }
        CrossfadePlanning.TailHintAction.Store -> {
            if (tailSilenceHintMs.size > 400) {
                tailSilenceHintMs.clear()
                tailSilenceHintDurationMs.clear()
            }
            val durationChanged = tailSilenceHintDurationMs.put(mediaId, durationMs) != durationMs
            (tailSilenceHintMs.put(mediaId, hintMs) != hintMs) || durationChanged
        }
    }
    if (changed) persistTailSilenceHints()
}

/** Row 1260: the tail memory survives the session. One small file write, only when the map changed; never before the
 *  saved memory was loaded (a write then would replace it with the few entries learnt meanwhile). */
internal fun MusicService.persistTailSilenceHints() {
    if (!tailSilenceHintsLoaded) return
    val snapshot = HashMap<String, TailSilenceHintStore.Hint>()
    for ((id, ms) in tailSilenceHintMs) {
        val dur = tailSilenceHintDurationMs[id] ?: continue
        snapshot[id] = TailSilenceHintStore.Hint(ms, dur)
    }
    val file = iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(TailSilenceHintStore.FILE_NAME)
    scope.launch(tailSilenceHintWriteDispatcher) {
        runCatching { TailSilenceHintStore.write(file, snapshot) }
            .onFailure { Timber.tag(TAG).d(it, "tail silence hints not saved (non-fatal)") }
    }
}

/** Row 1260: read the saved tail memory once, at service start. A value learnt live before it lands wins. */
internal fun MusicService.loadTailSilenceHints() {
    val file = iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(TailSilenceHintStore.FILE_NAME)
    scope.launch {
        val saved = withContext(Dispatchers.IO) {
            runCatching { TailSilenceHintStore.read(file) }.getOrDefault(emptyMap())
        }
        for ((id, hint) in saved) {
            if (tailSilenceHintMs.size > 400) break
            if (tailSilenceHintMs.containsKey(id)) continue
            tailSilenceHintMs[id] = hint.tailMs
            tailSilenceHintDurationMs[id] = hint.durationMs
        }
        tailSilenceHintsLoaded = true
    }
}

/**
 * One shareable-log line per DISTINCT crossfade event (deduped per track+event so the many
 * reschedules can't spam). Turns every "esta transición falló" report into an attributable verdict
 * in Ajustes ▸ Registros: fade fired (which tier), swap committed, or WHY it cut instead.
 */
internal fun MusicService.traceCrossfade(event: String, detail: String, id: String = player.currentMediaItem?.mediaId ?: "?") {
    val key = "$id:$event"
    if (key == lastCrossfadeTraceKey) return
    lastCrossfadeTraceKey = key
    runCatching {
        Timber.tag(TAG).i("CROSSFADE_TRACE id=%s ev=%s %s", id, event, detail)
        iad1tya.echo.music.utils.PlaybackLogManager.log(
            iad1tya.echo.music.utils.PlaybackLogLevel.INFO,
            "CROSSFADE_TRACE",
            "id=$id ev=$event $detail"
        )
    }
}

/**
 * TAIL-DETECTION handler (Main thread). The CURRENT player's detector — armed for the final stretch
 * (≤30s) by [scheduleCrossfade]'s tail-arm job — reported one of its two tiers:
 *  • TRUE SILENCE (≥3.5s under ~-42 dBFS; ≥7s when still far from the end — mid-song skit/pause
 *    safety): the audible content ended, fire the fade now, every extra second is dead air;
 *  • "MUSICAL END" (≥2.5s under ~-25 dBFS): the mastered fade-out — fire only within (fade+4s) of
 *    the real end so the blend covers a STILL-AUDIBLE ending (the audible-crossfade segue); earlier
 *    fires defer to a live re-check at the moment the fade would be due.
 * Every normal crossfade guard re-runs inside [startCrossfade]; disarms itself so one detection fires
 * at most one fade; stale fires after a swap/seek no-op via disarm-on-reschedule + live-state checks.
 */
internal fun MusicService.onTailSilenceDetected() {
    val proc = playerSilenceProcessors[player] ?: return
    if (!proc.tailDetectEnabled) return
    val silentNow = proc.isCurrentlySilent()
    val quietNow = proc.isCurrentlyQuiet()
    // Row 1586: a mastered fade-out of full-energy music (never a soft ending) may mix earlier and longer.
    // Review of row 1586: never on a song Aura knows as soft (ballad, acoustic, worship…): row 208 keeps its farewell whole.
    val fadeOutNow = !silentNow && proc.isCurrentlyFadingOut() &&
        djMixGenreOf(player.currentMediaItem?.mediaId) != DjGenreTable.GenreClass.SOFT
    // Main-hop recheck: if audible content resumed between the audio-thread fire and this hop, that
    // was a mid-tail pause, not the end of the music — keep the detector armed and bail (a LATER
    // episode in the window can still fire).
    if (!silentNow && !quietNow && !fadeOutNow) return
    // Row 2370: its mix is planned, and before the end. Row 2371: not where the end was never measured, it may fade out for long.
    val proId = player.currentMediaItem?.mediaId
    if (!silentNow && djMixProOf(proId) != null && (djMix.facts[proId]?.solidZ ?: -1L) >= 0L) return
    // INTRO SILENCE ≠ TAIL. Whole-track arming means opening dead air also accumulates. After ≥7s the
    // far-from-end path used to fire a "tail" crossfade and SKIP the song (owner log 0.6.163:
    // OjMLBY2cVPk / "A Man You Would Write About" — tier=silence remaining≈291s ~7s after start).
    // leadingSilenceUs is finalized only at the FIRST loud frame: while it is still negative we have
    // never heard music on this arm, so this silence cannot be a trailing tail. Stay armed; do NOT
    // schedule the 7s recheck (that recheck was the skip). After music starts, notifiedThisSilence
    // resets and a real end-of-song silence can fire normally.
    if (silentNow && proc.leadingSilenceUsOrNegative() < 0L) {
        return
    }
    // TIER GATE (pure decision in CrossfadePlanning.tailTierDecision, characterization-locked):
    // far from the end, TRUE silence must persist LONGER (7s vs 3.5s) before firing — a
    // skit/grand-pause can't skip real music — and rechecks until the persistence is met; near
    // the end it fires anywhere (nothing audible remains). The −25dB "musical end" tier only
    // acts inside (fade+4s) of the real end and defers to a live recheck until then. HOLD bails
    // armed without a recheck loop while paused (frozen position/counters would re-arm forever);
    // the file-end trigger remains the fallback after resume.
    when (
        val tier = CrossfadePlanning.tailTierDecision(
            silentNow = silentNow,
            isPlaying = player.isPlaying,
            durationMs = player.duration,
            currentPositionMs = player.currentPosition,
            silenceDurationMs = proc.silenceDurationUs() / 1_000L,
            crossfadeDurationMs = crossfadeDuration.toLong(),
            fadeOutNow = fadeOutNow,
            roomMs = blendRoomMs(crossfadeDuration),
        )
    ) {
        CrossfadePlanning.TailDecision.Hold -> return
        is CrossfadePlanning.TailDecision.Recheck -> {
            // Row 1586: the fade-out tier's start lands on the beat grid when one is planned (row 1474, ≤ half a bar,
            // which its window's margin absorbs); the other tiers recheck as before.
            val armed = djMix.beatPlan?.takeIf { it.leadMs > 0L } // row 2405: what the trigger already armed goes by
            djMix.noLead = true // its window is counted to the mix itself
            val recheckMs = if (fadeOutNow) djMixAlignedDelayMs(tier.delayMs) else tier.delayMs
            djMix.noLead = false
            if (armed != null) djMix.beatPlan = armed
            tailQuietRecheckJob?.cancel()
            tailQuietRecheckJob = scope.launch {
                delay(recheckMs)
                onTailSilenceDetected() // re-evaluates LIVE state; bails if the music resumed
            }
            return
        }
        CrossfadePlanning.TailDecision.Fire -> {}
    }
    proc.tailDetectEnabled = false
    if (isCrossfading || !crossfadeEnabled || highPerformanceModeHint || _videoMode.value) return
    if (!player.isPlaying) return
    if (crossfadeGapless && isNextItemGapless()) {
        traceCrossfade("gapless-bypass", "same-album pair -> deliberate gapless advance (Ajustes)")
        return
    }
    if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) return
    // LEARN this song's tail for the per-song memory (silent tier ONLY: its run start is the true end
    // of audible content; the quiet tier's run start is the START of a still-audible mastered fade-out
    // — anchoring 5s before THAT would cut real music on later plays). trailing ≈ remaining + run; the
    // sink buffer skews it ≤~0.5s toward "earlier", which can only trim threshold-level noise. The EOS
    // snapshot in cleanupCrossfade refines this with the exact value when the decoder reached EOS.
    if (silentNow) {
        val dur = player.duration
        if (dur != C.TIME_UNSET) {
            storeTailHint(
                player.currentMediaItem?.mediaId,
                (dur - player.currentPosition) + proc.silenceDurationUs() / 1_000L,
                dur
            )
        }
    }
    // Deliberately do NOT cancel crossfadeTriggerJob: if this early fade can't actually start (the
    // secondary misses its READY window, or the user pauses during the bounded wait) the file-end-
    // anchored trigger must survive as the fallback — cancelling it here left the track with NO fade at
    // all. If the early fade DOES start, beginCrossfadeSwap cancels the stale jobs at the commit point.
    // Row 1586: this song's automatic blend stretches (read once at the swap, cleared by the next reschedule).
    tailFadeOutFiredId = if (fadeOutNow) player.currentMediaItem?.mediaId else null
    traceCrossfade(
        "tail-fire",
        "tier=${if (silentNow) "silence" else if (fadeOutNow) "fadeout" else "quiet"} remaining=${
            player.duration.takeIf { it != C.TIME_UNSET }?.minus(player.currentPosition) ?: -1
        }ms"
    )
    startCrossfade()
}

internal fun MusicService.startCrossfade() {
    if (isCrossfading) return
    if (manualDjPending != null) return // row 1342: a manual skip is fading this song out; the skip, not a crossfade, ends it
    if (sleepTimerEndsWithSong(player.currentMediaItem?.mediaId)) return
    // Tail detection's job is done the moment any fade actually starts (either path) — disarm.
    playerSilenceProcessors[player]?.tailDetectEnabled = false

    
    
    // Live values — NOT runBlocking dataStore reads: two blocking disk reads here, right at the
    // crossfade trigger, stuttered the smooth transition. player.repeatMode/shuffleModeEnabled mirror
    // the persisted settings already.
    val savedRepeatMode = player.repeatMode
    val savedShuffleEnabled = player.shuffleModeEnabled

    
    val targetIndex = CrossfadePlanning.crossfadeTargetIndex(
        savedRepeatMode == REPEAT_MODE_ONE,
        player.currentMediaItemIndex,
        player.nextMediaItemIndex
    )
    if (targetIndex == C.INDEX_UNSET) return
    if (djMixProStale(runCatching { player.getMediaItemAt(targetIndex).mediaId }.getOrNull())) { // row 2370: the usual mix, in its time
        scheduleCrossfade()
        return
    }
    // Owner 2026-12-17 (review): never blend INTO a song by an artist in «No recomendar» — it would be heard starting. The
    // outgoing falls to silence instead; media3's own advance lands on it, it is skipped at once and the next one fades in.
    if (isNotRecommendedArtistItem(runCatching { player.getMediaItemAt(targetIndex) }.getOrNull())) {
        startEarlyOutgoingFade(player.currentMediaItem?.mediaId)
        earlyOutToSilence = true
        return
    }

    // Reuse the player we preloaded (already buffering ahead) if present; otherwise build it now.
    val builtLate = secondaryPlayer == null
    if (secondaryPlayer == null) {
        prepareSecondaryPlayer(targetIndex)
    }
    val secPlayer = secondaryPlayer ?: return

    // START-CLIP FIX: never fade in a half-buffered incoming player. On the normal preloaded path the
    // secondary is already STATE_READY (buffered at position 0) with the full ~12 s lead, so we swap
    // immediately — byte-identical to before. On the LATE-ARMED path (radio just appended the next item,
    // a near-end seek, or the streamed duration arrived late) the secondary was built with ~0 ms buffered;
    // flipping playWhenReady and swapping NOW left the incoming still resolving its URL / buffering while
    // the OUTGOING player — capped to its current item — hit STATE_ENDED, so the join went silent and the
    // new song's first moment was clipped. Instead, wait (bounded) for STATE_READY, THEN swap + fade from a
    // clean position 0. If it can't ready within the bound, fall through to media3's single-player
    // auto-advance (a clean hard cut) rather than a clipped pop-in. Curve/duration untouched.
    if (secPlayer.playbackState == Player.STATE_READY) {
        beginCrossfadeSwap(secPlayer, savedShuffleEnabled, via = "preloaded")
        return
    }
    val targetMediaId = player.currentMediaItem?.mediaId
    // Owner 2026-12-17: the outgoing starts falling NOW, on time, while the incoming is still loading.
    startEarlyOutgoingFade(targetMediaId)
    crossfadeReadyJob?.cancel()
    crossfadeReadyJob = scope.launch {
        // DYNAMIC bound (owner: "algunas transiciones las corta"): the old fixed 2.5s gave up long
        // before slow-resolving incoming tracks were ready (a Lossless resolve alone can take longer)
        // and fell to a HARD CUT. Wait as long as the OUTGOING still has audible time left (~800ms
        // floor to land the swap) — a late, shorter blend always beats a cut.
        var waited = 0L
        while (isActive && secPlayer.playbackState != Player.STATE_READY) {
            val dur = player.duration
            val remaining = if (dur == C.TIME_UNSET) 0L else dur - player.currentPosition
            if (!CrossfadePlanning.readyWaitShouldContinue(
                    outgoingRemainingMs = remaining,
                    isPlaying = player.isPlaying,
                    sameTrackStillCurrent = player.currentMediaItem?.mediaId == targetMediaId
                )
            ) break
            delay(50)
            waited += 50
        }
        // Abort if the world moved on while we waited (user skipped/paused, a new crossfade armed, the
        // current track changed, or this secondary was already released) — never swap a stale transition.
        if (!isActive || isCrossfading || secondaryPlayer !== secPlayer ||
            !player.isPlaying || player.currentMediaItem?.mediaId != targetMediaId
        ) return@launch
        if (secPlayer.playbackState == Player.STATE_READY) {
            beginCrossfadeSwap(secPlayer, savedShuffleEnabled, via = if (builtLate) "late-build" else "ready-wait", waitedMs = waited)
        } else {
            // Single-player path will hard-cut — make the failure VISIBLE in the shareable log.
            traceCrossfade("cut-not-ready", "waited=${waited}ms incoming never READY (slow resolve/buffer)")
            // Owner 2026-12-17: no cut — the outgoing keeps falling to silence and the song after it fades in.
            if (earlyOutJob?.isActive == true && earlyOutMediaId == targetMediaId) earlyOutToSilence = true
        }
    }
}

/**
 * Owner 2026-12-17: «Todavía se siente que la canción que va de salida la corta antes… necesito que vaya bajando el
 * volumen de la canción de salida hasta llegar al silencio y que no se escuche el corte».
 *
 * When the fade is due but the incoming is still loading, the outgoing used to hold full volume through the whole
 * wait and then fall in what was left (down to 600 ms, heard as a cut), or the incoming never got ready and the song
 * ended at full volume (a hard cut). This starts the outgoing's decay on time instead: the swap loop's own ramp (same
 * curve, its length capped to the time left, on the outgoing's playback clock), which the swap then continues from
 * where it is ([beginCrossfadeSwap]). The volume is never left down:
 *  • the swap took over ([isCrossfading]) or a manual fade-in owns the volume (the user skipped) → left to them;
 *  • the song after the silent ending of a fade that could not swap started (media3's own advance, or a repeat
 *    starting over) → it fades in;
 *  • another song, paused, seeked back, or nothing is going to blend any more (no wait, no trigger, not falling to
 *    silence) → the user's volume comes back.
 */
internal fun MusicService.startEarlyOutgoingFade(targetMediaId: String?) {
    if (earlyOutJob?.isActive == true && earlyOutMediaId == targetMediaId) return
    earlyOutJob?.cancel()
    val dur = player.duration
    earlyOutMediaId = targetMediaId
    earlyOutProgress = 0f
    earlyOutToSilence = false
    val earlyLeft = if (dur == C.TIME_UNSET) null else (dur - player.currentPosition).coerceAtLeast(0L)
    // Row 1586: the same blend length the swap will run (stretched when the fade-out tier fired this fade).
    earlyOutDurMs = CrossfadePlanning.outgoingFadeDurationMs(
        CrossfadePlanning.automaticBlendMs(
            (if (djMixProOf(targetMediaId) != null) crossfadeDjDurationOf(player) else crossfadeDuration).toLong(),
            earlyLeft,
            fadeOutTier = tailFadeOutFiredId != null && tailFadeOutFiredId == player.currentMediaItem?.mediaId ||
                tailEarlyStartFiredId != null && tailEarlyStartFiredId == player.currentMediaItem?.mediaId, // row 1618
            roomMs = blendRoomMs(crossfadeDuration),
        ),
        earlyLeft,
    )
    val outPlayer = player
    val holdUntilMs = maxOf(djMixProHoldMs(), djMixLeadHoldMs()) // rows 2370, 2405
    earlyOutJob = scope.launch {
        val curve = try { dataStore.get(CrossfadeCurveKey, 4) } catch (e: Exception) { 4 }
        val startVolume = if (playerVolumeInitialized) { if (isMuted.value) 0f else playerVolume.value } else outPlayer.volume
        val djOn = crossfadeDjHint && !fidelityModeHint
        val djOut = playerDjFilters[outPlayer]
        var lastT = android.os.SystemClock.elapsedRealtime()
        var lastPos = outPlayer.currentPosition
        var fadeInNext = false
        var restore = true
        var pausedMs = 0L
        try {
            while (isActive) {
                if (isCrossfading || player !== outPlayer || manualFadeInJob?.isActive == true) { restore = false; break }
                val pos = outPlayer.currentPosition
                if (outPlayer.currentMediaItem?.mediaId != targetMediaId || pos + 1_000L < lastPos) {
                    fadeInNext = earlyOutToSilence
                    break
                }
                val now = android.os.SystemClock.elapsedRealtime()
                val dt = (now - lastT).coerceAtLeast(0L)
                lastT = now
                lastPos = pos
                // Review 1: paused, rebuffering or held by audio focus, the ramp FREEZES where it is (as the swap loop's
                // does) instead of giving the volume back; the play that follows re-arms the fade and it goes on from here.
                if (!outPlayer.isPlaying) {
                    pausedMs += dt
                    if (pausedMs > 2 * 60_000L) break // a long pause: give the volume back, a later play starts a new fade
                    // Review: a focus regain writes the user's volume just before play resumes; keep the frozen level.
                    outPlayer.volume = startVolume * crossfadeGains(curve, earlyOutProgress.coerceIn(0f, 1f)).second * sleepFadeGain
                    delay(100L) // bounded to 2 min and to this last stretch of a song; short so a resume never plays loud
                    continue
                }
                pausedMs = 0L
                if (!earlyOutToSilence && crossfadeReadyJob?.isActive != true && crossfadeTriggerJob?.isActive != true) break
                if (earlyOutProgress == 0f && pos < holdUntilMs) { // row 2370: still whole
                    delay(40)
                    continue
                }
                // Review 2: progress, not elapsed time — what is left of the ramp always fits in what is left of the song
                // (a seek forward, a SponsorBlock jump), so it reaches silence before the end without a jump in level.
                val dur = outPlayer.duration
                val songLeftMs = if (dur == C.TIME_UNSET) Long.MAX_VALUE else (dur - pos).coerceAtLeast(0L)
                val rampLeftMs = CrossfadePlanning.outgoingFadeDurationMs(((1f - earlyOutProgress) * earlyOutDurMs).toLong(), songLeftMs)
                if (rampLeftMs > 0L) earlyOutProgress += (1f - earlyOutProgress) * (dt.toFloat() / rampLeftMs).coerceAtMost(1f)
                val outP = earlyOutProgress.coerceIn(0f, 1f)
                outPlayer.volume = startVolume * crossfadeGains(curve, outP).second * sleepFadeGain
                // «Transición DJ»: the outgoing's low-pass on the same progress the swap loop continues (no jump there).
                if (djOn) djOut?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, CrossfadeDjSweep.lowPassCutoffHz(CrossfadeMath.djOutgoingSweepProgress(curve, outP)))
                delay(40)
            }
        } finally {
            // The song keeps no low-pass once this decay lets go, unless the swap's fade loop now owns that filter.
            if (djOn && !isCrossfading && player === outPlayer) runCatching { djOut?.stop() }
            // Cancelled by the swap (isCrossfading) or by a newer early fade: the volume is theirs.
            if (restore && !isCrossfading && player === outPlayer && manualFadeInJob?.isActive != true &&
                earlyOutJob === coroutineContext[Job] && earlyOutProgress > 0f
            ) {
                runCatching {
                    if (fadeInNext) {
                        fadeInOnManualChange()
                    } else if (playerVolumeInitialized) {
                        outPlayer.volume = (if (isMuted.value) 0f else playerVolume.value) * sleepFadeGain
                    }
                }
            }
        }
    }
}

/** Flip the (already-READY) incoming player on and run the swap + fade. Extracted so both the fast path
 *  and the bounded ready-wait in [startCrossfade] share one swap site. */
internal fun MusicService.beginCrossfadeSwap(
    secPlayer: ExoPlayer,
    savedShuffleEnabled: Boolean,
    via: String = "preloaded",
    waitedMs: Long = 0L,
) {
    if (isCrossfading) return
    if (manualDjPending != null) return // row 1342: same as startCrossfade, for a fade that was waiting for its player
    secPlayer.playWhenReady = true

    // Owner 2026-12-17: an outgoing already falling since the fade was due keeps that same ramp through the swap.
    earlyOutHandover = earlyOutJob?.isActive == true && earlyOutMediaId == player.currentMediaItem?.mediaId &&
        (earlyOutProgress > 0f || djMixProOf(earlyOutMediaId) == null && djMixLeadHoldMs() == 0L) // row 2370: still whole, nothing to go on from
    djMix.swapVia = via // row 1481: a beat match holds only for an incoming player that was ready on time
    performCrossfadeSwap()
    earlyOutHandover = false
    earlyOutJob?.cancel()

    // The fade COMMITTED — kill the file-end-anchored jobs NOW. They deliberately survive the
    // can't-start paths (secondary missed READY, pause during the bounded wait) as the fallback, but
    // once the swap really happened they are stale — and under REPEAT_ONE the swapped-in player plays
    // the SAME mediaId, so the old trigger's mediaId guard would pass after a short (≤8s) fade ended
    // and audibly RESTART the song mid-play. Cancelling at the commit point closes that hole while
    // keeping the fallback intact.
    crossfadeTriggerJob?.cancel()
    crossfadeTriggerJob = null
    crossfadePreloadJob?.cancel()
    crossfadePreloadJob = null
    crossfadeTailArmJob?.cancel()
    crossfadeTailArmJob = null
    tailQuietRecheckJob?.cancel()
    tailQuietRecheckJob = null

    // Row 1260: one line per transition with what decides a gap — how late, how much of the outgoing was left, both
    // ramp lengths, the incoming buffer and both sample rates (ids and numbers only, AGENTS.md rule 4).
    val fp = fadingPlayer
    val outLeftMs = fp?.let { val d = it.duration; if (d == C.TIME_UNSET) -1L else (d - it.currentPosition).coerceAtLeast(0L) } ?: -1L
    // Row 1586: the blend the fade loop runs (stretched when the fade-out tier fired it).
    val configuredMs = CrossfadePlanning.automaticBlendMs(
        crossfadeDurationOf(fp).toLong(),
        outLeftMs.takeIf { it >= 0L },
        fadeOutTier = tailFadeOutFiredId != null && tailFadeOutFiredId == fp?.currentMediaItem?.mediaId ||
            tailEarlyStartFiredId != null && tailEarlyStartFiredId == fp?.currentMediaItem?.mediaId, // row 1618
        roomMs = blendRoomMs(crossfadeDurationOf(fp)),
    )
    val durOutMs = CrossfadePlanning.outgoingFadeDurationMs(configuredMs, outLeftMs.takeIf { it >= 0L })
    traceCrossfade(
        "swap-ok",
        "in=${player.currentMediaItem?.mediaId} via=$via waitedMs=$waitedMs outLeftMs=$outLeftMs durOutMs=$durOutMs " +
            "durInMs=$configuredMs inBufMs=${player.totalBufferedDuration} outSr=${fp?.audioFormat?.sampleRate ?: -1} " +
            "inSr=${player.audioFormat?.sampleRate ?: -1} dj=${if (crossfadeDjHint && !fidelityModeHint) 1 else 0}",
        id = fp?.currentMediaItem?.mediaId ?: "?",
    )

    // Row 1950 (owner's choice): the car's NEXT key is ignored for a while after an automatic DJ transition.
    if (crossfadeDjHint && !fidelityModeHint) {
        lastAutoDjMixAtMs = android.os.SystemClock.elapsedRealtime()
        lastAutoDjMixId = player.currentMediaItem?.mediaId
    }

    // A crossfade swap IS a natural auto-advance — but it reaches the next track through a path that
    // never fires onMediaItemTransition. Everything that normally happens there must be mirrored here or
    // it silently stops working in the app's DEFAULT configuration (crossfade ON): scrobbling, Cast
    // follow-along, SponsorBlock segments, upcoming-track prefetch, and pulling the next page of a long
    // playlist/album (whose absence made the queue fall into the infinite radio instead of continuing).
    applyAutoAdvanceSideEffects()
    // Same ordering rule as the transition path: trace BEFORE either recording block below, or the
    // line always reads "repeat=YES" and tells us nothing.
    traceNoRepeat("crossfade-swap")
    handQueueSongStarted() // Row 2070
    // REPEAT_ONE swaps the SAME track in over and over; treating those as fresh advances paginated the
    // queue on every loop (a page fetched + appended per repeat). The transition path suppresses
    // pagination on repeats for exactly this reason — mirror it.
    maybeLoadMoreQueuePages(isRepeatTransition = player.repeatMode == REPEAT_MODE_ONE)
    // Row 503: and the continuation of a finished album / list, one song early (a swap never fires onMediaItemTransition).
    maybePrimeContinuationEarly(isAuto = true)
    if (player.repeatMode != REPEAT_MODE_ONE) maybeKeepSmartReserve() // Row 2071

    // Linear-play recording under crossfade: the swap path skips onMediaItemTransition, so without
    // this a LINEAR listen (shuffle off, crossfade on — every auto-advance is a swap) left no trace in
    // the persistent context memory, and activating shuffle later replayed songs heard minutes before.
    // Mirrors the ungated insert in onMediaItemTransition; the shuffle branch below records its own.
    if (!savedShuffleEnabled) {
        val linearId = player.currentMediaItem?.mediaId ?: player.currentMetadata?.id
        val linearCtx = shuffleContextId
        if (enhancedShuffleHint && linearCtx != null && linearId != null) {
            val now = System.currentTimeMillis()
            scope.launch(enhancedShuffleWriteDispatcher) {
                recordPlayedSafely("ENHANCED_SHUFFLE") { database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(linearCtx, linearId, now)) }
            }
        }
    }

    if (savedShuffleEnabled) {
        // Enhanced Shuffle: the crossfade swap advances the queue via a path that SKIPS
        // onMediaItemTransition — where B5 + the persistent no-repeat bookkeeping normally record the
        // just-started song as played. With crossfade ON (every auto-advance is a swap) that recording
        // NEVER ran, so shufflePlayedIds stayed near-empty and applyShuffleOrder below kept re-shuffling a
        // pool where nothing was marked played → already-heard songs resurfaced as the "next" song
        // (reported: the shuffle jumps to a song that isn't the right continuation). Record the song the
        // swap just made current here, mirroring onMediaItemTransition's B5 block, BEFORE re-applying the
        // order so played songs correctly sink and the cycle-exhaustion self-reset counts them.
        val playedId = player.currentMediaItem?.mediaId ?: player.currentMetadata?.id
        playedId?.let { shufflePlayedIds.add(it) }
        // ARTIST SPACING mirror: this path skips onMediaItemTransition, so without this line the
        // artist history would only ever fill with crossfade OFF — i.e. never, for this owner.
        rememberShuffleArtist(player.currentMediaItem)
        val ctx = shuffleContextId
        if (enhancedShuffleHint && ctx != null && playedId != null) {
            val now = System.currentTimeMillis()
            scope.launch(enhancedShuffleWriteDispatcher) {
                recordPlayedSafely("ENHANCED_SHUFFLE") { database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(ctx, playedId, now)) }
            }
        }

        // Enhanced Shuffle — cycle exhaustion. The add above may have just COMPLETED the context (this
        // swap made the last unplayed song current). This is the ONLY place that's knowable in time
        // under crossfade: the swap path skips onMediaItemTransition (where the early-handoff lives),
        // and a plain applyShuffleOrder here would run its all-played self-reset SYNCHRONOUSLY — wiping
        // the memory before any later check could observe the exhaustion (verified: that made a
        // scheduleCrossfade-time check dead code). A swap is by definition a NATURAL auto-advance, so
        // the early-handoff's AUTO-only semantics hold. On exhaustion: MARK the lap complete (the
        // memory is kept — it resets only when the user re-activates shuffle on this list), detach the
        // context, seed the infinite radio while this last song still plays, and SKIP this swap's
        // re-shuffle — the self-reset would un-sink the played tail; appendSeed() re-applies the order
        // once the radio items land (unplayed radio sorts ahead; the tail stays sunk).
        val exhaustCtx = shuffleContextId
        // player.shuffleModeEnabled: LIVE check on top of the captured savedShuffleEnabled — the swap
        // can run up to 2.5s after capture (READY-wait), and if the user turned shuffle OFF in that
        // window this destructive branch (memory wipe + radio) must not fire on an un-shuffled queue.
        if (enhancedShuffleHint && exhaustCtx != null && player.shuffleModeEnabled &&
            player.repeatMode == REPEAT_MODE_OFF && autoLoadMoreHint &&
            !radioSeedInFlight && isEnhancedContextExhausted()
        ) {
            markEnhancedContextCycleComplete(exhaustCtx)
            handContextToSmartQueue()
            startRadioSeamlessly()
            // Row 2050: until appendSeed re-applies the order nothing already heard waits ahead. If this LAST song ends before
            // the seed lands, the player waits for it (STATE_ENDED net); if every source comes back empty online, the music
            // stops with its notice (row 655) instead of starting the heard list again.
            finishShuffleLap(natural = true)
        } else if (!finishShuffleLap(natural = true)) {
            // LAP-COMPLETION probe: with the stale-skip below, the all-played self-reset and the
            // cycle-complete mark inside applyShuffleOrder would be unreachable in configs where the
            // exhaustion handoff above does not fire (repeat-all, offline) — shuffle would
            // simply never re-shuffle again. O(1) precheck first so the common mid-lap swap stays
            // scan-free; the O(N) confirm runs at most once per completed lap. REPEAT_ONE loops the
            // same song and needs no re-shuffle; radioSeedInFlight defers to the seed's own re-apply.
            if (!shuffleOrderStale &&
                player.repeatMode != REPEAT_MODE_ONE &&
                !radioSeedInFlight &&
                shufflePlayedIds.size >= player.mediaItemCount &&
                player.mediaItemCount > 0
            ) {
                val allPlayed = (0 until player.mediaItemCount).all { i ->
                    runCatching { player.getMediaItemAt(i).mediaId }.getOrNull()?.let { it in shufflePlayedIds } != false
                }
                if (allPlayed) shuffleOrderStale = true
            }
            if (shuffleOrderStale) {
                // Re-apply ONLY when something order-relevant actually changed (an append, a toggle,
                // the DB seed landing, a manual SEEK, a completed lap). Re-running the full O(N)
                // scoring + sort + spacing on the MAIN thread at EVERY song boundary — during the 5 s
                // dual-player fade, with media3 then re-broadcasting the whole shuffle order to
                // Android Auto over Binder — was the per-boundary burst car users heard as
                // micro-stutters. Deferring the just-played sink is safe within a lap because the
                // incoming player CARRIES the in-force curated order (see prepareSecondaryPlayer):
                // every unplayed item stays ahead of the play head, so no-repeat holds going forward
                // and the sink lands on the next real mutation.
                shuffleOrderStale = false
                val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
            }
        }
    }
    // Row 1260: arm the NEXT song's fade (trigger, preload, tail detector) now. The service starts listening to the
    // incoming player only after its own start events, so otherwise this waited for an unrelated later event; it runs
    // after the cancels above, which must not cancel the new jobs.
    scheduleCrossfade()
}

/** Build the incoming player (full queue, seeked to [targetIndex], muted, buffering) WITHOUT swapping. */
internal fun MusicService.prepareSecondaryPlayer(targetIndex: Int) {
    if (secondaryPlayer != null || isCrossfading) return
    if (targetIndex == C.INDEX_UNSET) return

    // Row 948 (OOM after 3.8 h, 2026-12-06): with the Java heap already at the MEM re-arm mark, a second player and its
    // buffer is the one allocation this path can avoid. No blend: the single player advances to the next item, as
    // with an album played in order.
    val runtime = Runtime.getRuntime()
    val heapPercent = iad1tya.echo.music.utils.MemoryReport.percent(runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory())
    if (heapPercent >= iad1tya.echo.music.utils.MemoryReport.REARM_PERCENT) {
        traceCrossfade("skip-heap", "heap=$heapPercent%")
        return
    }

    // INSTANT VIDEO SWAP: the crossfade secondary and the speculative video pre-player must NEVER
    // coexist (max 2 ExoPlayers, same envelope as before the feature). Crossfade wins — the video
    // pre-player is pure speculation; the toggle falls back to the normal swap path.
    teardownInstantVideoSwap("crossfade secondary player preparing")

    val sec = createExoPlayer(isSecondary = true)
    sec.addListener(secondaryPlayerListener)
    // Row 1180 (review): the incoming filter is set before the player decodes anything, so it is filtered from its
    // first sample — the audio media3 queues ahead of the swap included.
    if (crossfadeDjHint && !fidelityModeHint) {
        djTape?.start() // row 2404
        playerDjFilters[sec]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
        playerDjFilters[sec]?.bassShelf(DjMixCurves.incomingBassShelfDb(0f)) // row 1471: its bass held back from the first sample
        playerDjFilters[sec]?.voice(DjMixShape.VOICE_CUT_DB) // row 2343: and its voice
    }

    // QUEUE COPY — the secondary BECOMES the live player at the swap (performCrossfadeSwap does
    // `player = nextPlayer`), so it genuinely needs the WHOLE queue: everything the user can seek back
    // to and everything still to come. Preparing "only the next item" would destroy the queue once per
    // song. What CAN go is the per-item cost of reading it.
    //
    // ONE timeline read + ONE reusable Window, exactly as in shuffleItemKeys: `getMediaItemAt(i)` is
    // `getCurrentTimeline().getWindow(i, sharedWindow).mediaItem` and `mediaItemCount` is
    // `getCurrentTimeline().getWindowCount()` (both verified in the media3-common 1.10.1 bytecode), so
    // the old loop paid an application-thread check and a playbackInfo hop per item, N+1 times over,
    // on the Main thread, once per song, on a queue the infinite radio only grows. The ArrayList is
    // also pre-sized now: mutableListOf() started at capacity 10 and doubled its way up, which on a
    // four-figure queue is ~9 reallocations plus the array copies behind them.
    //
    // IDENTICAL RESULT: same MediaItem instances, same order, same count, handed to the same
    // setMediaItems call. Deliberately NOT wrapped in runCatching — today this loop has no catch
    // either, and swallowing a failure here would hand the secondary a PARTIAL queue that becomes the
    // live one at the swap. Reusing one Window is what media3 itself does across successive
    // getMediaItemAt calls; `.mediaItem` is a reference read, so the next getWindow cannot disturb it.
    val liveTimeline = player.currentTimeline
    val itemCount = liveTimeline.windowCount
    val copyWindow = Timeline.Window()
    val items = ArrayList<MediaItem>(itemCount)
    for (i in 0 until itemCount) {
        items.add(liveTimeline.getWindow(i, copyWindow).mediaItem)
    }
    sec.setMediaItems(items)
    // Stamp which live-timeline version this COPY mirrors — the reuse check in scheduleCrossfade
    // compares against it. Read BEFORE this function's own player reads complete; onTimelineChanged
    // runs on this same Main thread, so no mutation can interleave mid-copy.
    secondaryTimelineVersion = timelineVersion
    val incomingId = items.getOrNull(targetIndex)?.mediaId
    // PER-SONG INTRO MEMORY — APPLICATION DISABLED (owner, 2026-08-18): "La Isla Bonita" measured
    // ~4s of sub-threshold intro and every later crossfade into it silently skipped straight to 0:04,
    // which read as the song randomly jumping ahead. The -42dBFS detector can't tell true dead air
    // from a quiet-but-real intro, and a wrong measurement then applies on EVERY future play, not just
    // once — too high a cost for a background polish feature. leadSilenceHintMs is still LEARNED below
    // (harmless, unread) so this can be re-enabled behind a toggle later without rebuilding the
    // detector; only the seek that SPENT the hint is removed. Always start incoming audio at 0.
    // Row 1470 (owner, 2026-12-16, «empezar la mezcla donde … empieza de verdad»): the one exception is a leading
    // DIGITAL silence (under -72 dBFS, inaudible at any volume) measured on an earlier play — never a quiet intro.
    val djStartMs = djMixIncomingStartMs(incomingId, items.getOrNull(targetIndex)?.metadata?.duration) // row 1480
    sec.seekTo(targetIndex, djStartMs)
    djMixOnPrepareSecondary(sec, incomingId, djStartMs)
    sec.volume = 0f
    sec.repeatMode = player.repeatMode
    sec.shuffleModeEnabled = player.shuffleModeEnabled
    // CARRY THE IN-FORCE SHUFFLE ORDER ONTO THE SECONDARY. Without this, each secondary rolls media3's
    // OWN uniform-random permutation (setMediaItems + shuffleModeEnabled builds a fresh
    // DefaultShuffleOrder) — the curated order lives only inside the LIVE ExoPlayer object and dies
    // with it at the swap. The per-boundary re-apply used to repaint it microseconds after every swap,
    // which masked this; with the stale-skip in place nothing repaints it, and shuffle would degenerate
    // to memoryless random-with-replacement: repeats mid-lap, no artist spacing, premature radio
    // handoff — the exact bug class rows 90/92/94/96/101/102 exist to prevent. The walk is the same
    // pointer chase playNext uses; O(N), no scoring, no Binder re-broadcast (the secondary is not the
    // MediaSession player), and the copy is made microseconds after setMediaItems on this same Main
    // thread, so the length cannot mismatch.
    if (player.shuffleModeEnabled && items.isNotEmpty()) {
        runCatching {
            // The SAME Timeline instance the copy above walked — not a second `player.currentTimeline`
            // read. onTimelineChanged runs on this same Main thread, so nothing can have mutated
            // between the two, and sharing the reference makes that guarantee structural instead of a
            // comment. The order walk itself is unchanged, and so is the order it produces.
            val order = IntArray(items.size)
            var oi = 0
            var w = liveTimeline.getFirstWindowIndex(true)
            while (w != C.INDEX_UNSET && oi < order.size) {
                order[oi++] = w
                w = liveTimeline.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true)
            }
            if (oi == order.size) {
                sec.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis()))
            }
        }
    }
    // Carry the USER's playback settings across the swap. Speed/pitch and the chosen audio output are
    // set on the player object, not on a preference — so with crossfade ON (the default) every
    // auto-advance silently reset 1.25x/+2 semitones back to normal and dropped the selected output.
    sec.playbackParameters = djMixIncomingParameters(incomingId, djStartMs, player.playbackParameters) // row 1474
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        preferredDeviceId?.let { id ->
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .find { it.id == id }
                    ?.let { sec.setPreferredAudioDevice(it) }
            }
        }
    }

    // FIX B: pre-level the incoming track BEFORE sec.prepare() primes its first buffers. The secondary
    // shares the NormalizationGainAudioProcessor.gain static, which still holds the OUTGOING track's
    // value — so without this the incoming track primes at the wrong (often louder) level and then
    // ramps when the async prime below lands ("enters loud then corrects"). After Fix A the incoming
    // format is usually already cached, so resolve it synchronously here and set the per-instance gain
    // up front. If it isn't cached yet, the async scope.launch below resolves it (existing fallback).
    // Resolve the incoming gain from the IN-MEMORY hint cache (populated by setupLoudnessEnhancer on every
    // track start + by the upcoming-track preload, Fix A) — NO disk read on this thread. prepareSecondaryPlayer
    // runs on Dispatchers.Main, where a runBlocking Room/DataStore read stutters the transition / risks ANR
    // (the comment in startCrossfade documents that exact regression). Cache miss → the async fallback below
    // resolves it off-main before the fade.
    var primedSyncGain = false
    if (incomingId != null && (normalizationEnabledHint || safeVolumeEnabledHint)) {
        loudnessHintCache[incomingId]?.let { loudnessDb ->
            val mult = normalizationMultiplier(loudnessDb, enabled = true)
            val makeup = dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))
            playerNormProcessors[sec]?.instanceGain = mult
            playerLimiterProcessors[sec]?.setInstanceMakeup(makeup, null)
            // Prime Safe Volume on the incoming player's live EQ processor so a loud track is attenuated
            // from the FIRST fade-in sample (else it swells in at full native level, then drops at swap).
            // MUST be the SAME gain the main path applies when this track becomes current, or the swap jumps.
            // No fade timing/curve here.
            if (safeVolumeEnabledHint) playerEqProcessors[sec]?.applySafeVolume(true, safeVolumeAppliedGain(mult * makeup))
            primedSyncGain = true
            Timber.tag(TAG).d("Crossfade: pre-leveled incoming $incomingId from cache (loudnessDb=$loudnessDb)")
        }
    }

    sec.playWhenReady = false // buffer ahead silently; startCrossfade flips this on at the fade
    sec.prepare()
    secondaryPlayer = sec

    // Prime the incoming player to ITS OWN track's normalization so the moment the fade starts it's
    // already at the right level (the shared companion statics still hold the OUTGOING track's values).
    // Fallback for the not-yet-cached case: only runs if the synchronous pre-level above didn't set the
    // gain (so it never overwrites an already-set instanceGain with a default).
    if (incomingId != null && !primedSyncGain) {
        scope.launch {
            val normalize = withContext(Dispatchers.IO) { dataStore.data.map { it[AudioNormalizationKey] ?: true }.first() }
            if (!normalize && !safeVolumeEnabledHint) return@launch
            val fmt = withContext(Dispatchers.IO) { database.format(incomingId).first() }
            val loudnessDb = effectiveLoudnessDb(fmt?.loudnessDb, fmt?.perceptualLoudnessDb, fmt?.measuredLoudnessDb)
            loudnessHintCache[incomingId] = loudnessDb
            withContext(Dispatchers.Main) {
                if (secondaryPlayer === sec || (player === sec && isCrossfading)) {
                    val mult = normalizationMultiplier(loudnessDb, enabled = true)
                    val makeup = dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))
                    playerNormProcessors[sec]?.instanceGain = mult
                    playerLimiterProcessors[sec]?.setInstanceMakeup(makeup, null)
                    if (safeVolumeEnabledHint) playerEqProcessors[sec]?.applySafeVolume(true, safeVolumeAppliedGain(mult * makeup))
                    if (player === sec) {
                        lastAppliedGain = mult
                        lastAppliedMakeup = makeup
                        lastNormalizedId = incomingId
                    }
                }
            }
        }
    }
}

/**
 * Row 1260: the crossfade's outgoing player is about to be paused for the crossfade (the pause mirror, the sleep timer,
 * a refused foreground start). Marked only while it still means to play — a player already parked at the end of its
 * item must not be told to play() again on resume (it would start its next item).
 */
internal fun MusicService.markCrossfadeOutPaused() {
    val fp = fadingPlayer ?: return
    if (isCrossfading && fp.playWhenReady && crossfadeOutPausedAtMs == 0L) {
        crossfadeOutPausedAtMs = android.os.SystemClock.elapsedRealtime()
    }
}

internal fun MusicService.performCrossfadeSwap() {
    isCrossfading = true
    val nextPlayer = secondaryPlayer ?: return
    // Row 1500: a manual change (ManualCrossfadeEngine.kt) keeps the old song as it is until the new one sounds.
    var outHeld = manualCrossfadeHold
    manualCrossfadeHold = false
    val manualSwap = outHeld // rows 1501-1505
    // Row 1586: an automatic fade fired by the fade-out tier stretches; read now (the swap's reschedule clears it).
    val fadesByItself = !manualSwap && tailFadeOutFiredId != null && tailFadeOutFiredId == player.currentMediaItem?.mediaId // row 2343
    val fadeOutBlend = !manualSwap && tailFadeOutFiredId != null && tailFadeOutFiredId == player.currentMediaItem?.mediaId ||
        !manualSwap && tailEarlyStartFiredId != null && tailEarlyStartFiredId == player.currentMediaItem?.mediaId // row 1618
    // Observation-only mirror for the UI (set AFTER the null-guard so it can't strand true); does not
    // alter the swap. Also drop any per-track Opus force from a refetch on the OUTGOING track: the swap
    // moves us to the next track via a path that skips onMediaItemTransition, so it must be cleared here.
    _isCrossfading.value = true
    forceOpusForMediaId = null
    // Bookkeeping only — no fade math, curve or duration is touched here. This callback-skipping path is
    // also the ONLY writer gap for currentPlayingMediaId (:3548 in onMediaItemTransition is the other, and
    // the only one): without this, after ANY swap the field still names the OUTGOING track for the whole of
    // the incoming one, so the resolver's `isCurrentlyPlaying` is false while that track plays. Its single
    // reader then falls back to the GLOBAL quality, the container guard compares that against a dbFormat
    // describing a fallback container, mismatches, and purges the playing track's cached bytes on every
    // re-open. With crossfade ON (the default here) every advance is a swap, so that was permanent.
    val swapPreviousMediaId = currentPlayingMediaId
    currentPlayingMediaId = nextPlayer.currentMediaItem?.mediaId
    currentPlayingMediaId?.let { playStartContexts[it] = radioOriginContextId to (it in queueAddedIds) }
    // Registry 811: the swap skips onMediaItemTransition, so the stream tier exemption learns the song change here.
    if (swapPreviousMediaId != currentPlayingMediaId) streamTierOpens.trackChanged(currentPlayingMediaId)
    // The UI's song identity ALSO only has two writers, and the other one lives in onEvents behind
    // TIMELINE_CHANGED/POSITION_DISCONTINUITY — neither fires for a swap, and the service listener is
    // attached to the incoming player only further down (after its own transition already happened).
    // Without this, with crossfade ON the widget/notification/Android-Auto kept showing the PREVIOUS
    // song's title, artist, artwork and like state while the progress bar advanced against the new one.
    nextPlayer.currentMetadata?.let { currentMediaMetadata.value = it }
    val currentPlayer = player

    // LEARN the outgoing track's intro silence (finalized at its first loud frame): next time this
    // song ENTERS a crossfade, the incoming player starts right at its music — the rise is heard over
    // real audio instead of dead intro air. Undercount-safe by construction (frames before arming are
    // simply not counted), so a stored skip can never eat music.
    playerSilenceProcessors[currentPlayer]?.leadingSilenceUsOrNegative()?.takeIf { it >= 0 }?.let { us ->
        val ms = us / 1_000L
        val id = currentPlayer.currentMediaItem?.mediaId
        if (id != null && id == tailArmedMediaId && leadHintTrustedForArmedTrack && ms in 1_000..20_000) {
            if (leadSilenceHintMs.size > 400) leadSilenceHintMs.clear()
            leadSilenceHintMs[id] = ms
        }
    }

    fadingPlayer = currentPlayer
    // Observation-only, for the lyrics view: this is the track the user KEEPS HEARING for the length of
    // the fade even though the incoming one was published above. Recorded here so the lyrics can stay on
    // it (and on its clock) until cleanupCrossfade commits. Null metadata simply leaves the override off,
    // i.e. the lyrics behave exactly as they did before. Nothing below this line changes.
    _crossfadeOutgoingMetadata.value = currentPlayer.currentMetadata
    // Pin the OUTGOING player to its current normalization (the companion statics still hold its
    // values right now) so when setupLoudnessEnhancer re-writes them for the incoming track, the
    // fading player keeps its own level instead of "pumping" to the new track's gain.
    playerNormProcessors[currentPlayer]?.instanceGain = NormalizationGainAudioProcessor.gain
    playerLimiterProcessors[currentPlayer]?.setInstanceMakeup(TruePeakLimiterAudioProcessor.loudnessMakeup, null)
    player = nextPlayer
    _playerFlow.value = player
    currentEqProcessor = playerEqProcessors[nextPlayer]
    val incomingIdNow = nextPlayer.currentMediaItem?.mediaId
    if (incomingIdNow != null && (normalizationEnabledHint || safeVolumeEnabledHint)) {
        loudnessHintCache[incomingIdNow]?.let { ld ->
            lastAppliedGain = normalizationMultiplier(ld, enabled = true)
            lastAppliedMakeup = dbToLinear(loudnessMakeupDb(ld, enabled = true))
            // Frozen only with the incoming song's own gain. On a miss lastApplied* still hold the OUTGOING song's; the
            // new song's resolve or the async prime levels it instead.
            lastNormalizedId = incomingIdNow
        }
    }
    secondaryPlayer = null

    fadingPlayer?.removeListener(this)

    // Stop the outgoing player from auto-advancing into the NEXT track as it fades out. It still
    // holds the full queue, so when the current song ends mid-fade it would start the next song —
    // which the incoming player is ALSO playing → "the next track plays twice at once" at the start
    // of the transition.
    //
    // MUST NOT mutate the fading playlist (removeMediaItems/clearMediaItems): that races media3's
    // evaluateMediaItemTransitionReason and throws a bare IllegalStateException on the main Handler
    // (CRASH_REPORTS #2 + #5 — Xiaomi users mid-playlist with crossfade ON). pauseAtEndOfMediaItems
    // parks the player at EOS without touching the timeline; release() in cleanupCrossfade frees it.
    try {
        fadingPlayer?.let { fp ->
            fp.repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            fp.pauseAtEndOfMediaItems = true
        }
    } catch (e: Exception) {
        Timber.tag(TAG).e(e, "crossfade: failed to park fading player at end of item")
    }


    crossfadeOutPausedAtMs = 0L
    player.addListener(object : Player.Listener {
        // Row 1260: the pause mirror is judged on every change that can stop the incoming — not only isPlaying, which
        // stays false through a rebuffer, so a user pause / focus loss DURING that rebuffer fires no isPlaying event.
        private fun mirror() {
            if (!isCrossfading || fadingPlayer == null) {
                player.removeListener(this)
                return
            }
            // Row 1501: while a manual change holds the old song, the new one meaning to play (a play after a pause during
            // its load) is enough: the old song is what sounds until the new one does.
            if (player.isPlaying || (outHeld && player.playWhenReady)) {
                // Only what was paused for the crossfade ([crossfadeOutPausedAtMs]): an outgoing that kept playing
                // through a rebuffer may already be parked at the end of its item (pauseAtEndOfMediaItems), and
                // play() would start the next one.
                if (crossfadeOutPausedAtMs != 0L) {
                    fadingPlayer?.play()
                    traceCrossfade("out-resumed", "pausedMs=${android.os.SystemClock.elapsedRealtime() - crossfadeOutPausedAtMs}")
                    crossfadeOutPausedAtMs = 0L
                }
            } else if (!CrossfadePlanning.isTransientIncomingStall(
                    playWhenReady = player.playWhenReady,
                    playbackState = player.playbackState,
                    suppressed = player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE,
                ) && !ManualDjTransition.holdsThroughIncomingIdle(outHeld, player.playWhenReady, player.playbackState) // row 1500
            ) {
                // A real pause (user, focus loss, noisy route, error, end) pauses both. A rebuffer of the incoming
                // (a SponsorBlock seek past its intro mid-fade) no longer freezes the outgoing: each ramp runs on its
                // own clock (dual-clock loop below), so the outgoing keeps sounding instead of a 50-300 ms hole.
                if (fadingPlayer?.playWhenReady == true) {
                    markCrossfadeOutPaused()
                    fadingPlayer?.pause()
                    traceCrossfade("out-paused-by-in", "state=${player.playbackState} pwr=${if (player.playWhenReady) 1 else 0}")
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = mirror()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = mirror()

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) = mirror()

        override fun onPlaybackStateChanged(playbackState: Int) = mirror()
    })

    // Row 1180 («Transición DJ»): low-pass on the outgoing song, high-pass on the incoming one, each on its own clock.
    // Switched off since the incoming was armed: both go back to dry (each filter ramps, never a jump).
    val djOn = crossfadeDjHint && !fidelityModeHint
    val djOut = fadingPlayer?.let { playerDjFilters[it] }
    val djIn = playerDjFilters[player]
    if (djOn && !outHeld) djTape?.mixing() // row 2404
    if (!djOn) {
        djOut?.stop()
        djIn?.stop()
    }
    // Rows 1471-1472. Row 1502: a held manual change plans its mix once the new song sounds (both players hold the old
    // song at the swap): no plan, no tempo work and no «dj-mix» line for the old song against its own copy here.
    var djFade = if (outHeld) DjFadePlan() else djMixOnFadeStart(djOn)
    // Row 1180 (reviews 2 and 3): nothing cancels the fade job on a skip mid-fade (only onDestroy does). A song change,
    // or a user seek/skip, on the incoming player releases ITS filter (dry ramp) and ends its sweep; the outgoing keeps
    // its low-pass to the end of its own fade (snapping it back to full band would put it on top of the chosen song).
    // The app's own in-song seeks (SponsorBlock, instant silence skip; [MusicService.internalSeek]) are not a release.
    // Added here, before the service's own listener and before the fade job starts (review 4), so no event slips
    // between the swap and the first loop turn, and a skip turns the filter off as early as possible before its flush.
    val djInPlayer = player
    var djInReleased = !djOn
    val djReleaseListener = object : Player.Listener {
        private fun release() {
            if (djInReleased || outHeld) return // row 1500: the manual change's own song change, before it sounds, is the incoming
            djInReleased = true
            djIn?.stop()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = release()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val userSeek = reason == Player.DISCONTINUITY_REASON_SEEK && internalSeekDepth == 0
            if (userSeek ||
                reason == Player.DISCONTINUITY_REASON_SKIP ||
                reason == Player.DISCONTINUITY_REASON_REMOVE ||
                reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
            ) {
                release()
            }
        }
    }
    if (djOn) djInPlayer.addListener(djReleaseListener)

    nextPlayer.removeListener(secondaryPlayerListener)
    nextPlayer.addListener(this)


    // Android Auto left its now-playing screen on every manual change: the new player is not prepared yet here (STATE_IDLE,
    // published to the car as STATE_NONE). tryManualCrossfade gives it to the session once the change has run on it.
    if (!manualSwap) try {
        (mediaSession as MediaSession).player = player
    } catch (e: Exception) {
        timber.log.Timber.e(e, "Failed to swap player in MediaSession")
    }
    if (!manualSwap) refreshSessionPlayer() // owner 2026-12-21: the lyrics-line wrapper, when on
    // Row 723: external equalizers follow the incoming player's session; the outgoing one stays announced while it fades.
    syncAudioEffectSessions()
    runCatching { writeMemoryLine("xfade-swap") } // row 949: both players alive, counts only

    // Owner 2026-12-17: the outgoing's early decay (startEarlyOutgoingFade), taken once, before the fade job starts. The ramp goes on
    // at the progress it reached (no jump in level); what is left of it is capped to what is left of the song (review 2), so the
    // length the loop runs on is that remainder stretched back over the whole ramp.
    val earlyP = if (earlyOutHandover) earlyOutProgress.coerceIn(0f, 1f) else 0f
    val earlyLeftMs = if (earlyOutHandover) {
        val fp = fadingPlayer
        val left = fp?.let { val d = it.duration; if (d == C.TIME_UNSET) null else (d - it.currentPosition).coerceAtLeast(0L) }
        CrossfadePlanning.outgoingFadeDurationMs(((1f - earlyP) * earlyOutDurMs).toLong(), left)
    } else 0L
    val outDurMs = if (earlyOutHandover) {
        if (earlyP >= 0.999f) earlyOutDurMs.coerceAtLeast(1L) else (earlyLeftMs / (1f - earlyP)).toLong().coerceAtLeast(1L)
    } else null
    val outStartElapsedMs = if (outDurMs != null) (earlyP * outDurMs).toLong() else 0L
    earlyOutHandover = false

    crossfadeJob = scope.launch {
        // OUTGOING decay must COMPLETE within the fading track's audible life (owner: "la que sale
        // NO baja"): a fade that starts late — dynamic ready-wait, tail fire near the end — used to
        // run its full configured length, so the outgoing's file ENDED while its ramp was still near
        // full volume: heard as no decay at all. Cap its ramp to the actual remaining time
        // (pure decision in CrossfadePlanning.outgoingFadeDurationMs, characterization-locked).
        val fpRemaining = fadingPlayer?.let { fp ->
            val d = fp.duration
            if (d == C.TIME_UNSET) null else (d - fp.currentPosition - djFade.leadMs).coerceAtLeast(0L) // row 2405
        }
        // Row 1586: the configured fade, or the stretched blend of a fade-out tier fire (a manual change never stretches).
        var configured = CrossfadePlanning.automaticBlendMs(crossfadeDurationOf(fadingPlayer).toLong(), fpRemaining, fadeOutTier = fadeOutBlend, roomMs = blendRoomMs(crossfadeDurationOf(fadingPlayer)))
            .let { if (manualSwap) manualCrossfadeMs.toLong() else it } // row 2317: the end of a song is mixed longer
        var durOut = CrossfadePlanning.outgoingFadeDurationMs(configured, fpRemaining)
        // Owner 2026-12-17: an outgoing that already started falling during the ready-wait keeps that same ramp.
        if (outDurMs != null) durOut = outDurMs
        // Row 2317: a mix that starts late is no longer than what is left (or than the crossfade), or the new song would still
        // be rising long after the old one is gone.
        fun durInNow() = if (djOn) maxOf(if (outDurMs != null) earlyLeftMs else durOut, crossfadeSettingMs.toLong()).coerceAtMost(configured) else configured
        var durIn = durInNow()
        val curve = try { dataStore.get(CrossfadeCurveKey, 4) } catch (e: Exception) { 4 }
        // NIVEL BASE DEL BLEND = el volumen DEL USUARIO, no el que tuviera el reproductor saliente.
        //
        // Leía `fadingPlayer.volume`, y ese valor podía venir de una rampa de entrada manual
        // abandonada a medias (ver [fadeInOnManualChange]): entonces las DOS rampas se escalaban por,
        // digamos, 0.3, y la canción ENTRANTE sonaba a un tercio durante toda la mezcla — el "empieza
        // cortada" pegándose de una canción a la siguiente. El volumen del usuario es lo que ese
        // `fadingPlayer.volume` pretendía leer siempre; ahora se lee de donde vive de verdad.
        // Row 1509: a var only so a held manual change follows the user's volume (see the loop).
        var startVolume = try {
            if (playerVolumeInitialized) {
                if (isMuted.value) 0f else playerVolume.value
            } else {
                fadingPlayer?.volume ?: 1f
            }
        } catch (e: Exception) { 1f }
        // Row 912: two players at -1 dBTP each, summed by the Android mixer under an equal-power curve, can reach
        // +2 dBTP and clip (loudness normalization keeps the AVERAGE level down, not the peaks). The overlap headroom
        // (CrossfadeMath.overlapHeadroom) keeps the sum under 0 dBFS; it is 1 at both ends of the fade, so nothing steps.
        // Each player is behind its true-peak limiter while Safe Volume runs its chain; otherwise assume full scale.
        val xfPeak = if (safeVolumeEnabledHint) CrossfadeMath.LIMITED_PEAK_LINEAR else 1f
        // Row 1503: whether the new song of a manual change sounded at all before this job ends.
        var inSounded = false
        var heldFor = player.currentMediaItem?.mediaId // row 2396
        // Row 1588: the tape stop or loop roll of this fade was handed to the outgoing filter (once).
        var leadLeft = djFade.leadMs // row 2405: the new song plays unheard until it is on the beat
        var djFxFired = false
        var djSpinFired = false // row 2317: and the start of the new song's turntable to the incoming one
        // Row 2312: this mix's own volumes, so its effect is heard; null keeps the crossfade's curve (also for a leaving song
        // that was already falling). Planned again when a held manual change is released.
        fun djShapeNow() = if (!djOn || outHeld || outDurMs != null) null
            else djFade.shape(durOut, durIn, positionMs = (fadingPlayer?.currentPosition ?: 0L) + djFade.leadMs, fading = fadesByItself)
        var djShape = djShapeNow()
        // Row 2391: a mix of «DJ Pro» has its own laws, for both songs from the start to the end.
        fun djLiveNow() = djFade.live?.takeIf { djOn && !outHeld && outDurMs == null && durOut >= DjMixShape.MIN_OVERLAP * durIn }
        var djLive = djLiveNow()
        if (djLive != null) durIn = durOut // the two change hands at one moment, also in a mix cut short
        var djLiveOut = false
        var djLiveIn = false
        var djEchoes = false
        var hurriedAt = 0f

        try {
            // DUAL-CLOCK blend. The old single stepped loop had a `while (!player.isPlaying) delay`
            // that FROZE the whole fade while the incoming track buffered its start (routine on
            // streamed/Lossless songs) — the outgoing sat pinned at full volume for those seconds and
            // then died with its ramp barely begun: the owner's exact "la que entra está bien pero la
            // que sale no baja". Now each side runs on ITS OWN playback clock:
            //  • OUTGOING advances only while the fading player actually renders → its decay is always
            //    audible, always completes before its content ends, freezes correctly on user pause;
            //  • INCOMING advances only while the new player renders → a buffering start can neither
            //    freeze the outgoing nor slam the incoming in at mid-level.
            var outElapsed = outStartElapsedMs.coerceIn(0L, durOut)
            var inElapsed = 0L
            var rideRest = 0.0
            var lastT = android.os.SystemClock.elapsedRealtime()
            var safety = 0L
            var heldMs = 0L // row 1503: the bail below counts from the end of a manual hold
            while (isActive) {
                val now = android.os.SystemClock.elapsedRealtime()
                val dt = (now - lastT).coerceAtLeast(0L)
                lastT = now
                safety += dt
                val fp = fadingPlayer
                // Row 1590: on a manual change the old song's fade runs while the new one sounds, so a new song that
                // rebuffers never leaves the old one faded to silence, and an old song starved by the network cannot come
                // back loud over the new one.
                // Row 2397: both in the old song's own time, which a mix whose tempo moves runs through faster or slower.
                val moved = dt * djMix.ride + rideRest
                val step = moved.toLong()
                rideRest = moved - step
                if (leadLeft > 0L) {
                    if (crossfadeHurry || djInReleased || fp == null || fp.playbackState == Player.STATE_IDLE || fp.playbackState == Player.STATE_ENDED ||
                        ManualDjTransition.outgoingParkedAtEnd(fp.playWhenReady, fp.currentPosition, fp.duration.takeIf { it != C.TIME_UNSET })
                    ) leadLeft = 0L
                    else if (fp.isPlaying || player.isPlaying) leadLeft = (leadLeft - step).coerceAtLeast(0L)
                } else {
                if (!outHeld && (if (manualSwap) fp?.playWhenReady == true && player.isPlaying else fp?.isPlaying == true)) outElapsed += step
                if (player.isPlaying) inElapsed += step
                }
                // Row 2396: another song asked for while the old one is held has not sounded yet.
                if (outHeld && player.currentMediaItem?.mediaId != heldFor) {
                    heldFor = player.currentMediaItem?.mediaId
                    inElapsed = 0L
                    inSounded = false
                }
                // Review of row 1593: a manual change asked during this blend finishes it in about 320 ms (both fades run
                // to their end) instead of cutting the old song or jumping the new one to full.
                if (crossfadeHurry && !outHeld) { outElapsed += durOut / 8; inElapsed += durIn / 8 }
                if (crossfadeHurry && djSpinFired) djIn?.letSpinGo() // row 2317: nor does its turntable
                if (inElapsed > 0L) inSounded = true
                // Outgoing counts as fully faded when it's gone (null/ended) — never stalls the loop. Row 1507: or parked at
                // its end by pauseAtEndOfMediaItems (READY and paused there, never ENDED), e.g. an old song that ended during
                // a manual hold: the new song then fades in alone instead of waiting ~40 s at half headroom.
                val outDone = fp == null || fp.playbackState == Player.STATE_ENDED ||
                    ManualDjTransition.outgoingParkedAtEnd(fp.playWhenReady, fp.currentPosition, fp.duration.takeIf { it != C.TIME_UNSET })
                // Row 1509: while held, the old song is what sounds: it follows the user's volume (and mute). The focus
                // duck reaches it through its own sink (row 2240).
                if (outHeld) {
                    startVolume = ManualDjTransition.heldOutgoingVolume(
                        userVolume = if (playerVolumeInitialized) playerVolume.value else startVolume,
                        muted = isMuted.value,
                    )
                }
                // Row 1500: a manual change starts its blend once the new song sounds; until then the old one plays as it was.
                if (outHeld && (outDone || ManualDjTransition.releasesHeldOutgoing(incomingPlayedMs = inElapsed) && !djMixHearing(djOn))) {
                    outHeld = false
                    if (djOn) djTape?.mixing() // row 2404: not before, a held change can still be undone
                    heldMs = safety
                    // Row 1509: the blend runs at the user's volume (a duck still in force is in both sinks, row 2240).
                    if (playerVolumeInitialized) startVolume = if (isMuted.value) 0f else playerVolume.value
                    manualHold?.takeIf { it.incoming === djInPlayer }?.blending = true // row 1508: undoable by «Anterior» while it blends
                    // Row 1504: the old song's fade is planned now, on what is left of it now (it played on while held).
                    val leftNow = fp?.let { f ->
                        val d = f.duration
                        if (d == C.TIME_UNSET) null else (d - f.currentPosition).coerceAtLeast(0L)
                    }
                    if (djOn && djMixManualBrief()) configured = minOf(configured, manualCrossfadeMs.toLong()) // row 2413
                    durOut = CrossfadePlanning.outgoingFadeDurationMs(configured, leftNow)
                    durIn = durInNow() // row 2317
                    // Row 1502: the mix of the two songs really in it, an echo only if the fade reaches the old song's end.
                    val matched = djMixManualCue(djOn && !outDone) // row 2338
                    inElapsed = 0L // row 2396: what it played while it was listened to was not heard
                    djFade = djMixManualFadePlan(djOn, tailReached = ManualDjTransition.reachesTail(leftNow, configured), matched = matched, fadeMs = durOut)
                    djShape = djShapeNow() // row 2312
                    djLive = djLiveNow() // row 2391
                    if (djLive != null) durIn = durOut
                    traceCrossfade("manual-blend", "heldMs=$safety inSounds=${if (inSounded) 1 else 0} durOutMs=$durOut leftMs=${leftNow ?: -1}")
                }
                val outP = if (outDone) 1f else (outElapsed / durOut.toFloat()).coerceAtMost(1f)
                val inP = (inElapsed / durIn.toFloat()).coerceAtMost(1f)
                // Row 2312: what the DJ filters change now is heard once the audio track has played what it holds.
                val fxOutP = if (outHeld || outDone) outP else ((outElapsed - leadLeft + ManualDjTransition.SINK_LATENCY_MS) / durOut.toFloat()).coerceIn(0f, 1f)
                val fxInP = if (inElapsed == 0L && leadLeft == 0L) 0f else ((inElapsed - leadLeft + ManualDjTransition.SINK_LATENCY_MS) / durIn.toFloat()).coerceIn(0f, 1f)
                val live = djLive?.live // row 2391
                if (!crossfadeHurry) djMix.mixShare = if (outHeld) 0f else maxOf(outP, inP) // row 2397: hurried, the new song eases back by itself
                djMix.mixChangeAt = live?.let { (it.before / it.bars).toFloat() } ?: 0.6f
                val shape = djShape.takeIf { live == null }
                val fadeIn = if (outHeld || leadLeft > 0L) 0f else live?.gain(djFade.style, inP, leaves = false) // row 2405: while it waits it is not heard
                     ?: (shape?.inGain(inP) ?: crossfadeGains(curve, inP).first)
                    .let { if (djSpinFired && djInReleased) maxOf(it, crossfadeGains(curve, inP).first) else it } // row 2317: sought: it does not wait
                val songOut = live?.gain(djFade.style, outP, leaves = true) ?: shape?.outGain(outP) ?: CrossfadeMath.softLanding(crossfadeGains(curve, outP).second, outP) // row 1597
                // Row 2412: with an echo its filter fades the song, and its player only what is left behind; hurried, all of it at once.
                if (!crossfadeHurry) hurriedAt = outP
                val fadeOut = if (live == null || !djEchoes || outHeld) songOut
                    else live.echoGain(hurriedAt) * if (crossfadeHurry && hurriedAt < 1f) (1f - outP) / (1f - hurriedAt) else 1f
                val xfHeadroom = live?.let { CrossfadeMath.overlapHeadroom(if (djInReleased) fadeIn + fadeOut else it.sum(djFade.style, maxOf(outP, inP), outGone = outDone), 0f, xfPeak) } ?: shape?.let { CrossfadeMath.overlapHeadroom(it.sum(fadeOut, outP, fadeIn, if (djInReleased) 1f else inP), 0f, xfPeak) } // row 2326
                    ?: CrossfadeMath.overlapHeadroom(fadeIn, fadeOut, xfPeak)

                try {
                    // Both players smoothly fade without needing to dynamically duck their headroom
                    player.volume = startVolume * fadeIn * xfHeadroom * sleepFadeGain * (if (djInReleased) 1f else djFade.incomingGain(inP)) // rows 1472, 1478
                    // Review of row 1582: an old song whose fade-in was stopped by this manual change climbs back over 400 ms.
                    val outClimb = manualHold?.takeIf { it.incoming === djInPlayer }?.outRampFrom
                        ?.let { from -> from + (1f - from) * (safety / ManualFadeIn.RAMP_MS.toFloat()).coerceIn(0f, 1f) } ?: 1f
                    // Row 2345: and the loud effects are held at the level of the others.
                    val outRamp = outClimb * (shape?.level(outP) ?: 1f) * (if (live != null) djFade.outgoingGain(outP) else 1f) // row 2422
                    fp?.volume = startVolume * fadeOut * xfHeadroom * sleepFadeGain * outRamp
                } catch (e: Exception) { break }
                if (djOn && djFade.style == iad1tya.echo.music.playback.audio.DjOutStyle.TAPE_STOP) {
                    djMix.styles.heardBrake(DjFlavor.tapeStopMs(DjFlavor.fit(djFade.flavor, durOut))) // row 2100 review: the brake as heard
                }
                if (live != null) djFxFired = true // row 2391: its own filter does the effect
                val sweepP = if (shape != null) DjOutStyles.shapedSweep(djFade.style, fxOutP) else CrossfadeMath.djOutgoingSweepProgress(curve, fxOutP) // row 2326
                if (djOn) djOut?.flavor(DjFlavor.fit(djFade.flavor, durOut)) // row 2100: before the effects read it
                if (djOn) {
                    djOut?.sweep(DjOutStyles.outgoingFilter(djFade.style), DjOutStyles.outgoingCutoffHz(djFade.style, sweepP)) // row 1587
                    djOut?.bassShelf(DjMixCurves.outgoingBassShelfDb(shape?.bassProgress(fxOutP) ?: fxOutP)) // row 1471: bass swap
                    djOut?.lift(if (outHeld) 1f else shape?.outLift(fxOutP) ?: 1f) // row 2362
                    if (djFade.echoDelayMs > 0) djOut?.echo(DjMixCurves.echoOutAmount(fxOutP, shaped = shape != null), djFade.echoDelayMs) // row 1473: echo-out
                    // Row 1588: the styles that do more than filter (each set after the sweep, which clears them from OFF).
                    if (djFade.style == DjOutStyle.REVERB) djOut?.reverb(DjMixCurves.reverbOutAmount(fxOutP))
                    if (shape != null && djFade.style.echo) djOut?.cutSource(DjMixShape.cutShare(fxOutP, DjMixShape.ECHO_CUT)) // row 2312
                    if (shape != null && djFade.style == DjOutStyle.REVERB) djOut?.cutSource(DjMixShape.cutShare(fxOutP, DjMixShape.REVERB_CUT))
                    if (!djFxFired && !outHeld && leadLeft == 0L && djFade.style in DjOutFx.STYLES) { // row 2312: it follows the mix by itself
                        djFxFired = true
                        djOut?.outFx(
                            djFade.style, fadeMs = durOut, atMs = outElapsed + ManualDjTransition.SINK_LATENCY_MS,
                            latencyMs = ManualDjTransition.SINK_LATENCY_MS, beatMs = djFade.beatMs, beatMediaMs = djFade.beatMediaMs,
                            heardMediaMs = fp?.currentPosition ?: 0L, speed = djMixOutSpeed(),
                            tapeMs = djFade.tapeMs, gentle = djFade.gentle,
                        )
                    }
                    if (!djFxFired && !outHeld && djFade.style == DjOutStyle.TAPE_STOP && fxOutP >= DjMixCurves.TAPE_STOP_AT) {
                        djFxFired = true
                        djOut?.brake(DjMixCurves.TAPE_STOP_MS, djMixOutSpeed())
                    }
                    if (!djFxFired && !outHeld && djFade.style == DjOutStyle.LOOP_ROLL && djFade.rollStartMs >= 0.0) {
                        djFxFired = true // placed now on the song's own time: the processor waits for that beat
                        djOut?.roll((djFade.rollStartMs * 1_000.0).toLong(), djFade.rollBeatMs, (fp?.currentPosition ?: 0L) * 1_000L)
                    }
                }
                val inApart = shape?.takeIf { djFade.apart && !outHeld } // row 2338: its drums wait for the old ones to leave
                if (!djInReleased) {
                    if (inApart == null) djIn?.sweep(DjOutStyles.incomingFilter(djFade.style), DjOutStyles.incomingCutoffHz(djFade.style, fxInP)) // rows 1587, 2360
                    else if (djFade.style == DjOutStyle.WAVE) djIn?.sweep(DjOutStyles.incomingFilter(djFade.style), minOf(inApart.apartCutoffHz(fxInP), DjOutStyles.incomingCutoffHz(djFade.style, fxInP)))
                    else djIn?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, inApart.apartCutoffHz(fxInP))
                    djIn?.bassShelf(DjMixCurves.incomingBassShelfDb(shape?.bassProgress(fxInP) ?: fxInP)) // row 1471: bass swap
                    djIn?.voice(if (outHeld) DjMixShape.VOICE_CUT_DB else shape?.voiceDb(fxInP) ?: 0f) // row 2343: one voice at a time
                    djIn?.lift(if (outHeld) 1f else shape?.lift(fxInP) ?: 1f) // row 2358: no space as the songs change
                    if (!djSpinFired && !outHeld && shape != null && inElapsed > 0L && djFade.style == DjOutStyle.DECKS) { // row 2317
                        djSpinFired = true
                        djIn?.spinUp(
                            fadeMs = durIn, atMs = inElapsed + ManualDjTransition.SINK_LATENCY_MS, beatMs = djFade.inBeatMs,
                            speed = djMixInSpeed(),
                        )
                    }
                }

                djLive?.let { mix -> // row 2391: one filter each, that follows its song by itself; what is set above is not heard
                    val bar = durOut / mix.live.bars
                    if (!djLiveOut) {
                        djLiveOut = true
                        val placed = djOut?.live(
                            mix.live, djFade.style, leaves = true, mix.outStartMs, bar * djMixOutSpeed(), fp?.currentPosition ?: 0L,
                            ManualDjTransition.SINK_LATENCY_MS.toDouble() * djMixOutSpeed(), echoMs = DjProPlanning.echoMs(bar * djMixOutSpeed(), mix.beatMs),
                        ) == true
                        djEchoes = placed && mix.live.rings
                    }
                    if (!djLiveIn && !djInReleased && (inElapsed > 0L || leadLeft > 0L && player.isPlaying)) {
                        djLiveIn = true
                        djIn?.live(mix.live, djFade.style, leaves = false, mix.inStartMs, bar * djMixInSpeed(), player.currentPosition, ManualDjTransition.SINK_LATENCY_MS.toDouble() * djMixInSpeed())
                    }
                }

                // Release the lyrics pin on AUDIBILITY, not on ramp progress. Without this the pin
                // survives until cleanupCrossfade — which waits for BOTH ramps (the incoming one can
                // lag seconds behind, or freeze on buffering/pause) — so the panel keeps showing the
                // OUTGOING song's lyrics over a track that is already playing: the owner's "aparecen
                // letras que no son de esa canción si no de otras". The predicate + its unit tests
                // live in CrossfadeLyricsPin; this call is the wiring that was missing.
                if (_crossfadeOutgoingMetadata.value != null &&
                    CrossfadeLyricsPin.shouldRelease(
                        pinned = true,
                        outgoingGone = outDone,
                        outgoingCurveGain = songOut,
                        outgoingDetectedSilent = fp?.let {
                            playerSilenceProcessors[it]?.isCurrentlySilent()
                        } ?: false,
                    )
                ) {
                    _crossfadeOutgoingMetadata.value = null
                }

                if (inP >= 1f && outP >= 1f) break
                // Row 1503: the old song is gone and the new one never sounded: it fades in when it does (finally below).
                if (manualSwap && !outHeld && outP >= 1f && !inSounded) break
                // Row 1591: never while the old song is held: it plays on until the new one sounds (or fails: row 1592).
                if (!outHeld && safety - heldMs > durIn + durOut + 30_000L) break // pathological stall — bail to cleanup
                // Review of row 1591: a hold where nothing sounds (paused while the new song loads) ticks slowly.
                delay(if (outHeld && fp?.isPlaying != true && !player.isPlaying) 500L else 40L)
            }
        } finally {
            // ALWAYS end the crossfade cleanly — even if it's cancelled (skip/stop) mid-fade, which
            // throws from delay() and would otherwise skip the restore and leave the surviving player
            // silent for the rest of the session. Restore it to the user's real volume + tear down.
            crossfadeHurry = false
            djOut?.stop()
            djIn?.stop()
            djTape?.over() // row 2404
            runCatching { djInPlayer.removeListener(djReleaseListener) }
            if (manualHold?.incoming === djInPlayer) manualHold = null
            runCatching {
                if (ManualDjTransition.keepsIncomingSilent(manual = manualSwap, incomingSounded = inSounded, stillIncoming = player === djInPlayer)) {
                    fadeInManualIncomingWhenItSounds(player) // row 1503: never at full volume before it has sounded
                } else {
                    player.volume = sleepFadeGain * when {
                        !playerVolumeInitialized -> startVolume
                        isMuted.value -> 0f
                        else -> playerVolume.value
                    }
                }
            }
            runCatching { cleanupCrossfade() }
            // Row 1260 (review D1): re-arm for the song now playing alone. The swap-end scheduleCrossfade ran while
            // isCrossfading was true, so a row-903 «album in order» verdict landing during the fade re-armed nothing and
            // the trigger armed at the swap would crossfade A1→A2. Not on cancellation (onDestroy): nothing to arm then.
            if (isActive) runCatching { scheduleCrossfade() }
        }
    }
}

/**
 * Gain pair (incoming, outgoing) for crossfade progress [p] in 0..1, per the selected style.
 *  0 = Linear: straight amplitude ramp (1 - p); amplitude sum never exceeds 1.0.
 *  1 = Smooth/equal-power (default): sin/cos keep incoming^2 + outgoing^2 = 1 (constant power), so
 *      both tracks carry the SAME power through the blend — the natural, even crossfade.
 *  2 = Long S-curve: equal-power but eased timing (very gradual in/out).
 *  3 = Exponential (quick): each track dominates its half, snappier handover.
 */
internal fun MusicService.crossfadeGains(curve: Int, p: Float): Pair<Float, Float> {
    return CrossfadeMath.getGains(curve, p)
}

internal fun MusicService.cleanupCrossfade() {
    // The crossfade is over: clear the surviving player's per-instance normalization overrides so it
    // resumes following the shared companion statics, and reset the de-dup guard so the next track
    // (re)normalizes normally via setupLoudnessEnhancer.
    playerNormProcessors[player]?.instanceGain = null
    playerLimiterProcessors[player]?.setInstanceMakeup(null, null)
    // Incoming track is already the audible one. Do NOT clear lastNormalizedId: that disarmed
    // the freeze for the rest of the song, so liking it (auto-download) re-levelled mid-play.
    // Refine the per-song tail memory with the EXACT end-of-stream measurement when the decoder
    // reached EOS (it runs ahead of the playback clock, so this is usually available even though the
    // silent tail itself never audibly played). Read BEFORE stop() — duration/item may reset after.
    fadingPlayer?.let { fp ->
        val trailingUs = djMixOnRetire(fp, playerSilenceProcessors[fp]?.trailingSilenceUsOrNegative() ?: -1L) // row 1470
        if (trailingUs >= 0) {
            runCatching { storeTailHint(fp.currentMediaItem?.mediaId, trailingUs / 1_000L, fp.duration) }
        }
        // Row 1201: a crossfade never reports a song change, so the outgoing song's waveform is kept here.
        iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.onPlayerRetiring(this, fp)
    }
    fadingPlayer?.stop()
    // NO clearMediaItems: this teardown fires at fade end — often the exact moment the outgoing
    // player's own content ENDS (the 0.6.133 durOut cap makes that overlap routine). A playlist
    // mutation landing while its transition machinery evaluates the ended/auto transition hits
    // media3's bare "impossible state" IllegalStateException in evaluateMediaItemTransitionReason
    // (retraced client crash, CRASH_REPORTS #2). release() below frees everything anyway.
    fadingPlayer?.let {
        // Bookkeeping only — no fade math touched. Silence was the one map this teardown forgot, so every
        // crossfade left a dead entry holding a released ExoPlayer for the whole session.
        playerSilenceProcessors.remove(it)
        playerNormProcessors.remove(it)
        playerLimiterProcessors.remove(it)
        playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
    }
    fadingPlayer?.release()
    fadingPlayer = null
    crossfadeOutPausedAtMs = 0L // row 1260
    syncAudioEffectSessions() // row 723: the released outgoing player's session is closed for external equalizers
    isCrossfading = false
    _isCrossfading.value = false // observation-only mirror for the UI; does not alter the swap
    // The fade committed: the incoming track is now the audible one, so the lyrics view stops following
    // the outgoing song and returns to the live one. Observation-only, like the mirror above.
    _crossfadeOutgoingMetadata.value = null
    // Collect the quality-change survivor here rather than at the swap: the fade is over and fadingPlayer is
    // already stopped/cleared/released above, so dropping its URL entry cannot trigger a re-open. Needed
    // because performCrossfadeSwap skips onMediaItemTransition, and with crossfade ON every advance is a
    // swap — so the transition-based collector would never run and the pin would outlive its track.
    qualityPinnedMediaId?.let { pinned ->
        if (pinned != player.currentMediaItem?.mediaId) {
            songUrlCache.remove(pinned)
            qualityPinnedMediaId = null
            persistSongUrlCache()
        }
    }
    if (repairedArtistsPending) scope.launch { showRepairedArtists() } // Row 2005: a crossfade fires no onMediaItemTransition
    runCatching { writeMemoryLine("xfade-end") } // row 949: the outgoing player is released, counts only
}

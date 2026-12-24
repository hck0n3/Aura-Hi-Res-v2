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
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.AudioOffloadGate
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
 * Plan C1, phase 4 (row 352): PLAYBACK ERROR RECOVERY (per-song retry budget, the handlers for each
 * error class — renderer, 416 range, page reload, expired URL, generic I/O, unresolvable song — the final
 * failure and the aggressive cache clear) moved out of MusicService.kt into its own file. Byte-for-byte the
 * members they were, now internal extensions; the members they read went from private to internal.
 * onPlayerError (an override) stays in MusicService and calls these exactly as before. Behaviour unchanged.
 */
internal fun MusicService.performAggressiveCacheClear(mediaId: String) {
    Timber.tag(TAG).d("Performing aggressive cache clear for $mediaId")


    songUrlCache.remove(mediaId)


    try {
        playerCache.removeResource(mediaId)
        // GHOST-BYTES FIX (owner directive 2026-09-03, Spotify-like cache): the streamed bytes of a
        // song live under StreamCacheKeys ("yt-stream-<videoId>-<itag>"), NOT under the mediaId.
        // removeResource(mediaId) removed a key that streaming never writes — the real bytes
        // stayed orphaned on disk, still counted by the storage bar but never served again, and
        // the NEXT play of the song re-downloaded everything (the "cada canción consume datos
        // otra vez" report). Drop the song's actual listen-cache keys too. Same class as the
        // "En caché" audit (2026-08-29): every consumer must agree with StreamCacheKeys or the
        // listen-cache becomes invisible.
        StreamCacheKeys.keysOf(playerCache.keys, mediaId).forEach { key ->
            runCatching { playerCache.removeResource(key) }
                .onFailure { Timber.tag(TAG).d(it, "ghost-purge: removeResource($key) failed (non-fatal)") }
        }
        Timber.tag(TAG).d("Cleared player cache for $mediaId")
    } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Failed to clear player cache for $mediaId")
    }
}

internal fun MusicService.hasExceededRetryLimit(mediaId: String): Boolean {
    val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
    return currentRetries >= MAX_RETRY_PER_SONG
}

internal fun MusicService.incrementRetryCount(mediaId: String) {
    val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
    currentMediaIdRetryCount[mediaId] = currentRetries + 1
    Timber.tag(TAG).d("Retry count for $mediaId: ${currentRetries + 1}/$MAX_RETRY_PER_SONG")
}

internal fun MusicService.resetRetryCount(mediaId: String) {
    currentMediaIdRetryCount.remove(mediaId)
    recentlyFailedSongs.remove(mediaId)
}

/**
 * Row 2210: a failure that says nothing about the song itself (no client answered, the attempts ran out) prepares it again at the
 * same place before giving it up; [SecondLook] sets how often. False when it had its tries.
 */
internal fun MusicService.lookAgain(mediaId: String?): Boolean {
    if (mediaId == null || mediaId.isLocalMediaId() || !isNetworkConnected.value) return false
    val waitMs = secondLook.take(mediaId, android.os.SystemClock.elapsedRealtime()) ?: return false
    songUrlCache.remove(mediaId)
    iad1tya.echo.music.utils.YTPlayerUtils.forgetNewPipeStreams(mediaId)
    resetRetryCount(mediaId)
    Timber.tag(TAG).i("SECOND_LOOK id=%s wait=%d", mediaId, waitMs)
    retryJob?.cancel()
    retryJob = scope.launch {
        delay(waitMs)
        if (player.currentMediaItem?.mediaId != mediaId) return@launch
        internalSeek { player.seekTo(player.currentMediaItemIndex, player.currentPosition) } // row 1180: not a user seek
        player.prepare()
    }
    return true
}

internal fun MusicService.markSongAsFailed(mediaId: String) {
    secondLook.gaveUp(mediaId)
    recentlyFailedSongs.add(mediaId)
    currentMediaIdRetryCount.remove(mediaId)

    
    failedSongsClearJob?.cancel()
    failedSongsClearJob = scope.launch {
        delay(5 * 60 * 1000L)
        recentlyFailedSongs.clear()
        Timber.tag(TAG).d("Cleared recently failed songs list")
    }
}

internal fun MusicService.handleAudioRendererError(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }

    if (!audioOutputFailures.mayRetry(android.os.SystemClock.elapsedRealtime())) { // row 2270
        Timber.tag(TAG).w("AUDIO_OUTPUT_GIVE_UP the audio output keeps failing, playback stopped")
        retryJob?.cancel()
        stopOnError()
        releaseErrorRecoveryAwake() // no retry is pending
        return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            // Row 2270: no pause of our own. The failed player is silent already and keeps what he asked for (play or pause), so it
            // sounds again by itself once ready. The pause was undone 500 ms after prepare(), and a song ready before that cancelled
            // this job (onPlaybackStateChanged): one failure of the audio output left the music stopped.
            delay(RETRY_DELAY_MS * 3) 

            
            if (!playerInitialized.value) {
                Timber.tag(TAG).w("Player no longer initialized, aborting AudioTrack recovery")
                return@launch
            }

            // Row 2270: he moved to another song meanwhile and it is loading or sounding on its own.
            if (player.currentMediaItem?.mediaId != mediaId && player.playbackState != STATE_IDLE) return@launch

            val currentIndex = player.currentMediaItemIndex
            if (currentIndex != C.INDEX_UNSET) {
                
                val currentPosition = player.currentPosition
                internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
                player.prepare()

                Timber.tag(TAG).d("Retrying playback for $mediaId after AudioTrack error")
            } else {
                Timber.tag(TAG).w("Invalid media item index during AudioTrack recovery")
                handleFinalFailure()
            }
        } catch (e: CancellationException) {
            throw e // row 2270: cancelled because something sounds or a newer retry took over; that is no failure to skip for
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during AudioTrack error recovery")
            handleFinalFailure()
        }
    }
}

/**
 * Row 1456: media3's stall detector gave up on a load that stopped feeding the player (PlaybackErrorClassifier.isStuckBuffering).
 * Nothing is wrong with the sink, so no pause and no wait (the sink recovery did both, and counted it as a sink error): the item
 * is prepared again at the same position at once. A stall is free unless the previous stall was of the same song; then it counts toward
 * its retry budget (reset on READY), so a load that never recovers still ends in the usual give-up.
 */
internal fun MusicService.handleStuckBuffering(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }
    val free = stuckFreeRetryId != mediaId
    if (free) stuckFreeRetryId = mediaId else incrementRetryCount(mediaId)
    Timber.tag(TAG).i("STUCK id=%s free=%b", iad1tya.echo.music.utils.LogRedaction.forLog(mediaId), free)

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            val currentIndex = player.currentMediaItemIndex
            if (currentIndex == C.INDEX_UNSET) {
                handleFinalFailure()
                return@launch
            }
            val currentPosition = player.currentPosition
            internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
            player.prepare()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "handleStuckBuffering retry failed")
            reportException(e)
        }
    }
}

internal fun MusicService.handleRangeNotSatisfiableError(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            performAggressiveCacheClear(mediaId)

            val currentIndex = player.currentMediaItemIndex
            internalSeek { player.seekTo(currentIndex, 0) } // row 1180: not a user seek
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after 416 error (from position 0)")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "handleRangeNotSatisfiableError retry failed")
            reportException(e)
        }
    }
}

internal fun MusicService.handlePageReloadError(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            Timber.tag(TAG).d("Handling page reload error for $mediaId")

            performAggressiveCacheClear(mediaId)

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after page reload error")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "handlePageReloadError retry failed")
            reportException(e)
        }
    }
}

internal fun MusicService.handleExpiredUrlError(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }

    incrementRetryCount(mediaId)
    StreamHealth.expiredUrlRecovery()
    // Aggregate pipeline health at the exact moment a mid-stream URL expiry is recovered — the
    // line carries counters only (no titles/ids/URLs), so it is safe for the shared app.log.
    Timber.tag(TAG).i(StreamHealth.snapshot())


    songUrlCache.remove(mediaId)
    Timber.tag(TAG).d("Cleared cached URL for $mediaId")

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after 403 error")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "handleExpiredUrlError retry failed")
            reportException(e)
        }
    }
}

internal fun MusicService.handleGenericIOError(mediaId: String?) {
    if (mediaId == null) {
        handleFinalFailure()
        return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
        try {
            performAggressiveCacheClear(mediaId)

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
            player.prepare()

            Timber.tag(TAG).d("Retrying playback for $mediaId after generic IO error")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "handleGenericIOError retry failed")
            reportException(e)
        }
    }
}

internal fun MusicService.handleFinalFailure() {
    // Owner 2026-12-15: every attempt spent → the next song (on unless the user turned it off).
    if (dataStore.get(AutoSkipNextOnErrorKey, true)) {
        Timber.tag(TAG).d("All recovery attempts exhausted, auto-skipping to next track")
        skipOnError()
    } else {
        Timber.tag(TAG).d("All recovery attempts exhausted, stopping playback")
        stopOnError()
    }
}

// Surface + auto-skip an UNSERVEABLE song (fix #3). Shows a brief message with the real reason and
// SKIPS past the track REGARDLESS of the AutoSkipNextOnErrorKey toggle — an unresolvable song must
// never silently pause forever or loop in a fake "no internet" state. Runs on the player callback
// thread (main looper), so Toast is safe here.
internal fun MusicService.handleUnresolvableSong(mediaId: String?, reason: String?) {
    // Owner 2026-12-15 («todo tiene que ser reproducible»): before giving the song up, look once for the SAME song under
    // another link (SameSongTwin) and play that in its place; only without one is it skipped as before.
    val meta = player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.metadata
    // Row 1651: a saved twin that is dead itself is forgotten on disk too, so every later start does not try it again.
    if (mediaId != null && sameSongTwinMemory.forgetTwin(mediaId)) scope.launch(Dispatchers.IO) { sameSongTwinMemory.save() }
    // Row 2210: nor by this session.
    if (mediaId != null) {
        sameSongTwins.values.removeAll { it.id == mediaId }
        deadAhead.twinDied(mediaId)
    }
    // Already found this session: the song stays visible (owner 2026-12-15) and plays from its twin at once.
    // Row 1651: after a restart only the twin's id is known (kept on disk); the same song plays under it with this song's
    // own title, artists, length and cover, so no network call is needed. A twin that already failed this session is not
    // taken again, and the dead id joins [sameSongTwinTried] so a search for the twin's own twin never hands it back.
    val knownTwin = mediaId?.let { id ->
        sameSongTwins[id]?.toMediaItem() ?: meta?.let { m ->
            sameSongTwinMemory[id]?.takeIf { it !in sameSongTwinTried }?.let {
                sameSongTwinTried.add(id)
                twinMetadata(m, it).toMediaItem()
            }
        }
    }
    if (knownTwin != null && meta != null) {
        iad1tya.echo.music.utils.UnavailableSongs.forgetFailure(mediaId)
        mediaId?.let { deadAhead.rescued(it, twinMetadata(meta, knownTwin.mediaId)) }
        Timber.tag(TAG).i("SAME_SONG_TWIN id=%s -> %s (known)", mediaId, knownTwin.mediaId)
        player.replaceMediaItem(player.currentMediaItemIndex, knownTwin)
        player.prepare()
        return
    }
    if (mediaId != null && meta != null &&
        !iad1tya.echo.music.utils.YTPlayerUtils.identityRejections.isIdentityShaped &&
        sameSongTwinTried.add(mediaId)
    ) {
        val searchedFrom = player.currentMediaItemIndex
        val wanted = SameSongTwin.Wanted(mediaId, meta.title, meta.artists.firstOrNull()?.name, meta.duration)
        scope.launch {
            val search = withContext(Dispatchers.IO) { searchSameSongTwin(wanted) }
            val twin = search.twin
            // Row 2210: a search the network cut says nothing: the next time the song is reached it is looked for again.
            if (twin == null && search.failed) sameSongTwinTried.remove(mediaId)
            // Row 2210: songs may have left the queue before this one meanwhile ([healQueueAhead]).
            val index = if (player.currentMediaItem?.mediaId == mediaId) player.currentMediaItemIndex else searchedFrom
            val stillHere = index < player.mediaItemCount && player.getMediaItemAt(index).mediaId == mediaId
            if (twin != null) {
                // Owner 2026-12-15: only a song that plays from NOWHERE is hidden; this one plays from its twin, even if the
                // listener has moved on (a later tap then plays the twin at once).
                sameSongTwins[mediaId] = twin
                sameSongTwinMemory.put(mediaId, twin.id)
                scope.launch(Dispatchers.IO) { sameSongTwinMemory.save() }
                iad1tya.echo.music.utils.UnavailableSongs.forgetFailure(mediaId)
                deadAhead.rescued(mediaId, twinMetadata(meta, twin.id))
            }
            if (twin != null && stillHere) {
                // Video and list ids are allowed in the shared log (AGENTS.md rule 4).
                Timber.tag(TAG).i("SAME_SONG_TWIN id=%s -> %s", mediaId, twin.id)
                player.replaceMediaItem(index, twin.toMediaItem())
                player.prepare()
            } else if (player.currentMediaItem?.mediaId == mediaId) {
                giveUpUnresolvableSong(mediaId, reason, searched = !search.failed)
            } else if (twin == null) {
                // The listener moved on while the search ran: record the dead id, never skip the song they chose.
                markSongAsFailed(mediaId)
            }
        }
        return
    }
    giveUpUnresolvableSong(mediaId, reason)
}

/** [failed]: no answer from YouTube, so [twin] null does not mean there is none. */
internal class TwinSearch(val twin: com.music.innertube.models.SongItem?, val failed: Boolean)

/** IO. The same song under another link. [anonymous] for a search he did not cause (row 997: not in his search history). */
internal suspend fun MusicService.searchSameSongTwin(wanted: SameSongTwin.Wanted, anonymous: Boolean = false): TwinSearch {
    var failed = false
    // Owner 2026-12-20 («Región: buscar más versiones», row 1709): no twin among the songs → the videos too (the
    // official video, the lyric video, another upload: often allowed where the song is not). Same pick rules.
    val twin = listOf(YouTube.SearchFilter.FILTER_SONG, YouTube.SearchFilter.FILTER_VIDEO).firstNotNullOfOrNull { filter ->
        YouTube.search("${wanted.title} ${wanted.artist.orEmpty()}".trim(), filter, anonymous)
            .onFailure { failed = true }
            .getOrNull()?.items?.filterIsInstance<com.music.innertube.models.SongItem>()?.filterNot { it.unavailable }.orEmpty()
            .let {
                SameSongTwin.pick(wanted, it, exclude = sameSongTwinTried)
                    ?: SameSongTwin.pickUpload(wanted, it, exclude = sameSongTwinTried)
            }
    }
    return TwinSearch(twin, failed)
}

/**
 * Owner 2026-12-21: the resolver's age-gate message (either form), or YouTube's own reason naming the age check — the same
 * test the player's error card uses ([iad1tya.echo.music.ui.player.PlaybackErrorAdvice]).
 */
internal fun isAgeGateReason(reason: String?): Boolean =
    reason != null && (
        reason == iad1tya.echo.music.utils.AgeGateChain.failureMessage(isLoggedIn = false) ||
            reason == iad1tya.echo.music.utils.AgeGateChain.failureMessage(isLoggedIn = true) ||
            iad1tya.echo.music.ui.player.PlaybackErrorAdvice.namesAgeCheck(reason)
        )

/** Row 1651: the twin of [dead] under [twinId], the same song: only what describes the song is kept, nothing of the dead link. */
internal fun twinMetadata(dead: iad1tya.echo.music.models.MediaMetadata, twinId: String) =
    iad1tya.echo.music.models.MediaMetadata(
        id = twinId,
        title = dead.title,
        artists = dead.artists,
        duration = dead.duration,
        thumbnailUrl = dead.thumbnailUrl,
        album = dead.album,
        explicit = dead.explicit,
        suggestedBy = dead.suggestedBy,
        smartMixSuggestion = dead.smartMixSuggestion,
    )

/** [searched] false: the look for another link got no answer, so the song keeps its place in the queue. */
private fun MusicService.giveUpUnresolvableSong(mediaId: String?, reason: String?, searched: Boolean = true) {
    // Owner 2026-12-21: an age gate is not a dead song. With the app on screen it stays, paused, and the app asks (sign in /
    // confirm the age, retry, skip); it is not marked failed, so it is never hidden. Off screen it is skipped as before.
    // Not in picture-in-picture: a dialog in that small window cannot be used, so there it is skipped as before.
    if (mediaId != null && isAgeGateReason(reason) && iad1tya.echo.music.utils.AppForeground.visible.value &&
        !iad1tya.echo.music.utils.AppForeground.inPictureInPicture.value
    ) {
        val ageGuest = reason == iad1tya.echo.music.utils.AgeGateChain.failureMessage(isLoggedIn = false) ||
            (reason != iad1tya.echo.music.utils.AgeGateChain.failureMessage(isLoggedIn = true) && YouTube.cookie.isNullOrBlank())
        Timber.tag(TAG).i("AGE_GATE_PROMPT id=%s guest=%b", mediaId, ageGuest)
        stopOnError()
        ageGatePrompt.value = MusicService.AgeGatePrompt(mediaId, guest = ageGuest)
        return
    }
    val base = getString(R.string.song_unavailable_notice)
    val clean = reason?.trim()?.takeIf {
        it.isNotEmpty() &&
            it != getString(R.string.error_unknown) &&
            it != getString(R.string.error_no_internet) &&
            it != getString(R.string.error_timeout)
    }
    val msg = if (clean != null) "$base: $clean" else base
    runCatching { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    if (mediaId != null) {
        markSongAsFailed(mediaId)
        if (searched) deadAhead.skippedWithNotice(mediaId)
    }
    songUnavailableNoticeShown = true
    try { skipOnError() } finally { songUnavailableNoticeShown = false }
}



@file:Suppress("DEPRECATION")

package iad1tya.echo.music.playback

import iad1tya.echo.music.reco.QueueModel.Feature as QueueFeature
import iad1tya.echo.music.utils.RelatedLookupMemo
import iad1tya.echo.music.utils.RelatedPageCache
import iad1tya.echo.music.utils.ShareLinks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import iad1tya.echo.music.utils.localeAwareContext
import android.content.Intent
import android.content.IntentFilter
import android.database.SQLException
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.ConnectivityManager
import coil3.imageLoader
import android.os.Binder
import android.os.Build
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
import com.google.common.util.concurrent.MoreExecutors
import com.music.innertube.PlaybackMetricsSession
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AudioNormalizationKey
import iad1tya.echo.music.constants.SafeVolumeEnabledKey
import iad1tya.echo.music.constants.SpatialAudioEnabledKey
import iad1tya.echo.music.constants.SpatialAudioProfileKey
import iad1tya.echo.music.constants.AudioOffload
import iad1tya.echo.music.constants.AudioQualityKey
import iad1tya.echo.music.constants.AutoDownloadOnLikeKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.AutoSkipNextOnErrorKey
import iad1tya.echo.music.constants.CrossfadeDurationKey
import iad1tya.echo.music.constants.CrossfadeEnabledKey
import iad1tya.echo.music.constants.CrossfadeGaplessKey
import iad1tya.echo.music.constants.CrossfadeCurveKey
import iad1tya.echo.music.constants.DisableLoadMoreWhenRepeatAllKey
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HistoryDuration
import iad1tya.echo.music.constants.LastFMUseNowPlaying
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleLike
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleRepeatMode
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleShuffle
import iad1tya.echo.music.constants.MediaSessionConstants.CommandToggleStartRadio
import iad1tya.echo.music.constants.PauseListenHistoryKey
import iad1tya.echo.music.constants.PauseOnMute
import iad1tya.echo.music.constants.PersistentQueueKey
import iad1tya.echo.music.constants.PersistentShuffleAcrossQueuesKey
import iad1tya.echo.music.constants.PlayerVolumeKey
import iad1tya.echo.music.constants.RememberShuffleAndRepeatKey
import iad1tya.echo.music.constants.RepeatModeKey
import iad1tya.echo.music.constants.ResumeOnBluetoothConnectKey
import iad1tya.echo.music.constants.ScrobbleDelayPercentKey
import iad1tya.echo.music.constants.ScrobbleDelaySecondsKey
import iad1tya.echo.music.constants.ScrobbleMinSongDurationKey
import iad1tya.echo.music.constants.ShowLyricsKey
import iad1tya.echo.music.constants.ShuffleModeKey
import iad1tya.echo.music.constants.ShufflePlaylistFirstKey
import iad1tya.echo.music.constants.PreviousQueueOfferKey
import iad1tya.echo.music.constants.PreventDuplicateTracksInQueueKey
import iad1tya.echo.music.constants.SimilarContent
import iad1tya.echo.music.constants.SkipSilenceInstantKey
import iad1tya.echo.music.constants.SkipSilenceKey
import iad1tya.echo.music.constants.IpVersionKey
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import androidx.media3.exoplayer.offline.DownloadService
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
import iad1tya.echo.music.eq.audio.SpatialAudioProfile
import iad1tya.echo.music.eq.audio.SpatialOutputKind
import iad1tya.echo.music.eq.audio.NormalizationGainAudioProcessor
import iad1tya.echo.music.eq.audio.TruePeakLimiterAudioProcessor
import iad1tya.echo.music.eq.audio.normalizationMultiplier
import iad1tya.echo.music.eq.audio.loudnessMakeupDb
import iad1tya.echo.music.eq.audio.dbToLinear
import iad1tya.echo.music.eq.audio.effectiveLoudnessDb
import iad1tya.echo.music.eq.audio.isPlayingLoudnessFrozen
import iad1tya.echo.music.eq.data.EQProfileRepository
import iad1tya.echo.music.extensions.SilentHandler
import iad1tya.echo.music.extensions.collect
import iad1tya.echo.music.extensions.collectLatest
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.extensions.filterVideoSongs
import iad1tya.echo.music.extensions.findNextMediaItemById
import iad1tya.echo.music.extensions.mediaItems
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.setOffloadEnabled
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.extensions.toPersistQueue
import iad1tya.echo.music.extensions.toQueue
import iad1tya.echo.music.lyrics.LyricsHelper
import iad1tya.echo.music.models.PersistOfflineSwap
import iad1tya.echo.music.models.PersistOfflineSwapProgress
import iad1tya.echo.music.models.PersistPlayerState
import iad1tya.echo.music.models.PersistQueue
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.audio.AudioOffloadGate
import iad1tya.echo.music.playback.audio.SilenceDetectorAudioProcessor
import iad1tya.echo.music.playback.audio.UpwardLeveling
import iad1tya.echo.music.playback.queues.EmptyQueue
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.playback.queues.Queue
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.playback.queues.filterExplicit
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.playback.queues.filterNonMusicForAutoQueue
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.utils.CoilBitmapLoader
import iad1tya.echo.music.utils.DiscordRPC
import iad1tya.echo.music.utils.NetworkConnectivityObserver
import iad1tya.echo.music.utils.ScrobbleManager
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.getNonBlocking
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.privacySafeSummary
import iad1tya.echo.music.widget.EchoMusicWidgetManager
import iad1tya.echo.music.widget.MusicWidgetReceiver
import iad1tya.echo.music.widget.TurntableWidgetReceiver
import dagger.hilt.android.AndroidEntryPoint
import iad1tya.echo.music.utils.exportedFileUriExists
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.parseExportedFileUriMap
import iad1tya.echo.music.constants.ExportedFileUrisKey
import iad1tya.echo.music.constants.ExportedSongIdsKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds

private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L
private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@androidx.annotation.OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicService :
    MediaLibraryService(),
    Player.Listener,
    PlaybackStatsListener.Callback {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(localeAwareContext(newBase))
    }

    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var lyricsHelper: LyricsHelper

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

    @Inject
    lateinit var equalizerService: EqualizerService

    @Inject
    lateinit var eqProfileRepository: EQProfileRepository

    @Inject
    lateinit var widgetManager: EchoMusicWidgetManager

    @Inject
    lateinit var listenTogetherManager: iad1tya.echo.music.listentogether.ListenTogetherManager

    @Inject
    lateinit var podcastProgressStore: iad1tya.echo.music.podcast.PodcastProgressStore

    @Inject
    lateinit var dislikeStore: iad1tya.echo.music.dislike.DislikeStore


    internal lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
    private var wasPlayingBeforeAudioFocusLoss = false
    internal var hasAudioFocus = false
    // Row 1509: the focus duck in force (1 = none), for the old song a manual crossfade keeps sounding. Main thread.
    internal var focusDuckGain = 1f

    /** Row 1714: the player's volume is still the duck's (focus -3) and no GAIN gave it back yet. Player thread. */
    private var focusVolumeDucked = false
    private var reentrantFocusGain = false
    private var wasPlayingBeforeVolumeMute = false
    private var isPausedByVolumeMute = false
    // Row 1675: the last media volume seen (-1 = none yet), when the output last changed, and the song the volume already counted for.
    private var lastDeviceVolumeSeen = -1
    private var lastOutputChangeAtMs = 0L
    // Row 1675 review: the next seek is the app's own repeat-all wrap (STATE_ENDED → 0), not the user replaying.
    private var appRepeatAllWrapPending = false
    private var volumeSoftLikedId: String? = null
    var preferredDeviceId: Int? = null 
        private set

    internal var crossfadeEnabled = false
    internal var crossfadeDuration = 5000f
    internal var crossfadeGapless = true
    internal var crossfadeTriggerJob: Job? = null
    // Builds + buffers the incoming player a few seconds BEFORE the fade so the transition has no gap.
    internal var crossfadePreloadJob: Job? = null
    // Waits (bounded) for the incoming player to reach STATE_READY at position 0 before the fade actually
    // swaps, so a LATE-ARMED / not-yet-buffered secondary never fades in half-buffered (clipped first ms).
    internal var crossfadeReadyJob: Job? = null
    // Owner 2026-12-17: the outgoing's decay that starts on time while the incoming is still loading
    // (startEarlyOutgoingFade); the swap continues this same ramp instead of starting over.
    internal var earlyOutJob: Job? = null
    internal var earlyOutMediaId: String? = null
    internal var earlyOutProgress = 0f
    internal var earlyOutDurMs = 0L
    internal var earlyOutToSilence = false
    internal var earlyOutHandover = false

    // TAIL-DETECTION jobs (see scheduleCrossfade / onTailSilenceDetected): arms the silence detector for
    // the final stretch of the current track, and re-checks a too-early "musical end" fire at the moment
    // the fade would actually be due. Cancelled on every reschedule and at fade commit.
    internal var crossfadeTailArmJob: Job? = null

    internal var tailQuietRecheckJob: Job? = null

    // Row 1586: the song whose fade the fade-out tier fired (its automatic blend stretches); cleared on every reschedule.
    internal var tailFadeOutFiredId: String? = null

    // Row 1618: the song whose automatic fade started early by the typical tail (its blend stretches to the end of the
    // file); set when that fade is due, cleared on every reschedule.
    internal var tailEarlyStartFiredId: String? = null

    // Row 903 — «no fade inside an album played in order» (CrossfadeEngine.isAlbumInOrderPair): the verdict for
    // the current (current → next) pair, looked up once per pair off the main thread. Main thread only.
    internal var albumInOrderKey: String? = null
    internal var albumInOrderVerdict = false
    internal var albumInOrderJob: Job? = null

    internal val secondaryPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            Timber.tag(TAG).e(error, "Secondary player error")
            // Row 1455: the crossfade's incoming song failed and was dropped without a word in the shared log. Ids and codes only.
            val failedId = secondaryPlayer?.currentMediaItem?.mediaId
            Timber.tag(TAG).i("XF_SECONDARY_ERROR id=%s code=%d", iad1tya.echo.music.utils.LogRedaction.forLog(failedId), error.errorCode)
            // Its refused extractor link counts like one of the main player (onPlayerError's 403 branch).
            if (failedId != null && PlaybackErrorClassifier.isExpiredUrlError(error) && songUrlCache[failedId]?.fromNewPipe != false) {
                iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.note(failedId)
            }
            secondaryPlayer?.stop()
            // NO clearMediaItems before release(): redundant (release frees everything) and it is a live
            // timeline MUTATION racing the dying player's own transition machinery — media3's
            // evaluateMediaItemTransitionReason throws its bare "impossible state" ISE when a playlist
            // edit lands exactly as an ended/auto transition is being evaluated (client crash, CRASH_REPORTS #2).
            // Full teardown (mirror cleanupCrossfade/releasePlayer): also drop the EQ processor and release()
            // the native player, or every secondary-player error leaks an ExoPlayer and permanently grows
            // EqualizerService's processor list.
            secondaryPlayer?.let {
                playerSilenceProcessors.remove(it)
                playerNormProcessors.remove(it)
                playerLimiterProcessors.remove(it)
                playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
                it.release()
            }
            secondaryPlayer = null
        }
    }

    // SupervisorJob: an uncaught exception in any child (retry, crossfade, widget, collectors) must NOT
    // cancel the whole service scope. Matches the app's applicationScope convention.
    internal var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val binder = MusicBinder()

    inner class MusicBinder : Binder() {
        val service: MusicService
            get() = this@MusicService
    }

    internal lateinit var connectivityManager: ConnectivityManager
    lateinit var connectivityObserver: NetworkConnectivityObserver
    val waitingForNetworkConnection = MutableStateFlow(false)
    internal val isNetworkConnected = MutableStateFlow(false)
    // True only while playback is PAUSED specifically because the network retry escalator hit its dead-end
    // (MAX_RETRY_COUNT). Gates the bounded auto-resume in triggerRetry() so we ONLY force play() for a
    // network-caused pause. A genuine user/external pause clears it (see onPlayWhenReadyChanged), so a manual
    // pause is never auto-resumed. Cleared on successful playback (STATE_READY) and after resuming.
    private var pausedByNetwork = false
    // Wall-clock time the dead-end pause was armed. triggerRetry() only auto-resumes within
    // STALE_RESUME_WINDOW_MS, so a reconnection hours later re-buffers but never surprise-plays.
    private var pausedByNetworkAtMs = 0L
    // Set true by stopOnError() immediately before its player.pause(), so the resulting onPlayWhenReadyChanged
    // can tell OUR error-pause (keep pausedByNetwork) from a real user/external pause (clear pausedByNetwork).
    private var expectingOwnStopPause = false
    // Ronda 7 (dueño): "salgo de TikTok y el reproductor arranca de la nada". Causa: handleAudioFocusChange's
    // own player.pause() on FOCUS_LOSS reports the same onPlayWhenReadyChanged() reason as a real user pause,
    // so nothing ever told wasPlayingBeforeAudioFocusLoss apart from an actual manual/external pause — it only
    // cleared inside the 300ms scheduled-resume window, never on a plain pause. If the user paused manually
    // while that sticky flag was still true from an earlier, unrelated focus cycle, it stayed true indefinitely
    // (the service can live for hours), and a LATER app's focus loss/gain (TikTok) inherited it and resumed
    // playback the user never asked for. Same pattern as expectingOwnStopPause above: set immediately before
    // OUR focus-triggered player.pause(), so onPlayWhenReadyChanged can tell it apart from any other pause.
    private var expectingOwnFocusPause = false
    /** Auto wireless: media3 paused us via AUDIO_BECOMING_NOISY — resume when the car route returns. */
    private var pausedByNoisy = false
    private var pausedByNoisyAtMs = 0L
    // Single-shot, cancellable safety re-check armed at the dead-end: covers a STABLE network that never fires
    // a new connectivity event, so we don't wait forever paused. Not a loop; cancelled in triggerRetry()/READY.
    private var deadEndRecheckJob: Job? = null

    internal lateinit var audioQuality: iad1tya.echo.music.constants.AudioQuality
    private lateinit var ipVersion: IpVersion

    internal var currentQueue: Queue = EmptyQueue
    var queueTitle: String? = null

    /**
     * "¿Quieres volver a la cola anterior?" — the ONE queue the user walked away from when he jumped out
     * of a playlist into an album, snapshotted at the exact instant [playQueue] was about to overwrite
     * [currentQueue].
     *
     * Exactly one, never a stack: he asked for "la cola anterior". In-memory only — this is a
     * within-session courtesy, so it deliberately does NOT add a fourth object graph to
     * [saveQueueToDisk]; a process death drops it, like the offer itself.
     *
     * IDS, not songs: see [PreviousQueueCursor]. This field is the one thing 0.6.145 added to the STEADY
     * state of the media process, it can be armed for ten minutes at a time, and in a car it always is
     * (the snackbar that would clear it is on a screen the user is not looking at) — so what it holds
     * has to be small enough to be uninteresting to the low-memory killer.
     */
    private var previousQueueSnapshot: PreviousQueueCursor? = null

    /** `SystemClock.elapsedRealtime()` deadline of the armed offer; 0 when there is none. */
    private var previousQueueExpiresAt = 0L

    /**
     * Drops the snapshot [PreviousQueueRule.OFFER_TTL_MS] after it was taken, so an offer nobody answered
     * does not sit in memory — or resurface detached from what the user was doing — for the rest of the
     * session. Cancelled and re-armed on every capture; cancelled on accept/dismiss.
     */
    private var previousQueueExpiryJob: Job? = null

    private val _previousQueueOffer = MutableStateFlow<PreviousQueueOffer?>(null)

    /**
     * Emits once per detected playlist -> album detour (see [PreviousQueueRule]). The UI answers with a
     * self-expiring snackbar: the offer never interrupts playback, never steals focus, and if it is
     * ignored nothing happens. Cleared by [resumePreviousQueue] / [dismissPreviousQueueOffer] / the
     * expiry timer.
     */
    val previousQueueOffer: kotlinx.coroutines.flow.StateFlow<PreviousQueueOffer?> =
        _previousQueueOffer.asStateFlow()

    private var previousQueueOfferToken = 0L

    /**
     * Snapshot the OUTGOING queue when the user leaves a playlist for an album, so he can be offered a
     * way back to it. Called from [playQueue] immediately before `currentQueue = queue` — the exact
     * instant the old queue stops being reachable.
     *
     * Touches nothing but its own two fields: it reads the timeline and publishes a StateFlow, so it
     * cannot affect playback whether or not the offer is later accepted. It reuses [toPersistQueue] for
     * the queue's IDENTITY (type, continuation data, context) rather than inventing a second mapping, and
     * [PreviousQueueCursor] for the items — see there for why the items are not kept.
     */
    private fun captureQueueForResumeOffer(newQueue: Queue, isRestore: Boolean) {
        // The switch is honoured HERE, at the capture, not at the prompt or at the action: with it off
        // nothing is ever snapshotted, so there is no queue held in memory and no button that could do
        // nothing. (Same reasoning as the Listen Together guest check below.)
        if (!previousQueueOfferEnabledHint) return

        // A boot restore is the SAME queue coming back, not the user going anywhere. Its outgoing queue is
        // EmptyQueue (null context) so the rule already declines, but say it out loud: this must never
        // greet him with a prompt at app start.
        if (isRestore) return

        // He walked back to that list on his own (tapped it again). A pending offer would now propose
        // returning to what is already playing — drop it silently before anything else.
        previousQueueSnapshot?.contextId?.let { pending ->
            if (pending == newQueue.contextId) dismissPreviousQueueOffer()
        }

        if (!PreviousQueueRule.isDetour(currentQueue.contextId, newQueue.contextId)) return
        // Same guard saveQueueToDisk uses: an empty timeline is nothing to come back to.
        if (player.mediaItemCount == 0) return
        // A Listen Together GUEST does not own the queue: PlayerConnection.resumePreviousQueue would
        // refuse to act on it, so offering the prompt would be a button that does nothing. Never offer it.
        if (listenTogetherManager.isInRoom && !listenTogetherManager.isHost) return

        // ONE walk of the timeline, keeping the IDS and nothing else. The id list has exactly one entry
        // per index, so player.currentMediaItemIndex stays a valid index into it BY CONSTRUCTION — the
        // shrink hazard the old metadata capture had to guard against (mapNotNull could drop an item and
        // silently shift the cursor onto a different song) cannot arise. A timeline that cannot be read,
        // or an item with no media id, still declines the offer rather than offering a wrong answer.
        val cursorIndex = player.currentMediaItemIndex
        val count = player.mediaItemCount
        val ids = ArrayList<String>(count)
        var anchor: iad1tya.echo.music.models.MediaMetadata? = null
        for (i in 0 until count) {
            val item = runCatching { player.getMediaItemAt(i) }.getOrNull() ?: return
            if (item.mediaId.isEmpty()) return
            ids.add(item.mediaId)
            // The cursor's own song is the ONE item kept whole — see [PreviousQueueCursor.anchor].
            if (i == cursorIndex) anchor = item.metadata
        }
        if (cursorIndex !in ids.indices) return

        // Items deliberately empty: this call is here for the queue's IDENTITY (queueType / queueData /
        // contextId / title / cursor), which is the part of the mapping worth sharing with the restore
        // path. The songs themselves are rebuilt from the database on accept.
        val shell = runCatching {
            currentQueue.toPersistQueue(
                title = queueTitle,
                items = emptyList(),
                mediaItemIndex = cursorIndex,
                position = player.currentPosition,
            )
        }.onFailure {
            Timber.tag(TAG).w(it, "Could not snapshot the outgoing queue for the resume offer")
        }.getOrNull() ?: return

        previousQueueSnapshot = PreviousQueueCursor(
            title = shell.title,
            contextId = shell.contextId,
            queueType = shell.queueType,
            queueData = shell.queueData,
            mediaIds = ids,
            mediaItemIndex = cursorIndex,
            position = shell.position,
            anchor = anchor,
        )
        previousQueueOfferToken++
        val expiresAt = android.os.SystemClock.elapsedRealtime() + PreviousQueueRule.OFFER_TTL_MS
        previousQueueExpiresAt = expiresAt
        _previousQueueOffer.value =
            PreviousQueueOffer(previousQueueOfferToken, shell.title, expiresAt)

        // Actively DROP it when the bound passes: the offer is a within-session courtesy, and an id list
        // held for a whole session because nobody ever answered is dead memory. The token is
        // re-read inside the job so a NEWER capture (which re-arms this job anyway) can never be retired
        // by an older timer.
        val armedToken = previousQueueOfferToken
        previousQueueExpiryJob?.cancel()
        previousQueueExpiryJob = scope.launch {
            delay(PreviousQueueRule.OFFER_TTL_MS)
            if (previousQueueOfferToken == armedToken) dismissPreviousQueueOffer()
        }
    }

    /**
     * Accept the offer: reinstate the snapshotted queue AT THE SONG AND POSITION he left it.
     *
     * No seek is re-implemented here. [PersistQueue.toQueue] rebuilds a ListQueue carrying `startIndex`
     * and `position`, and [playQueue]'s `player.setMediaItems(items, safeIndex, initialStatus.position)`
     * already lands both — the same path the boot restore relies on.
     *
     * The songs are read back from the `song` table first ([rehydrate]), because the snapshot holds ids
     * rather than songs. That read is the only thing between the tap and the queue, so it happens off the
     * Main thread and the offer is retired BEFORE it starts: the prompt must not sit there looking
     * unanswered while a few hundred rows come back.
     */
    fun resumePreviousQueue() {
        val cursor = previousQueueSnapshot ?: return
        // Last line of defence on the bound: the expiry timer is a main-looper delay, which does not tick
        // while the device is in deep sleep, so a tap arriving right after a long doze could otherwise
        // reinstate a queue the user left an hour ago. Drop it instead of playing it.
        if (PreviousQueueRule.hasLapsed(
                android.os.SystemClock.elapsedRealtime(),
                previousQueueExpiresAt,
            )
        ) {
            dismissPreviousQueueOffer()
            return
        }
        // Consume BEFORE playing: the resume itself goes through playQueue, and leaving the snapshot in
        // place would let a stale offer survive the very action that satisfied it.
        previousQueueSnapshot = null
        previousQueueExpiresAt = 0L
        previousQueueExpiryJob?.cancel()
        previousQueueExpiryJob = null
        _previousQueueOffer.value = null

        // Same revival playQueue does at its own entry: the read below has to run for the resume to
        // happen at all, and launching it on a cancelled scope would be a button that does nothing.
        if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + Job()
        scope.launch {
            // Chunked because "LIB:" is thousands of ids and Room binds one SQL variable per id — see
            // [PreviousQueueRule.ID_LOOKUP_CHUNK]. distinct() because a queue may repeat a song, and the
            // rebuild looks each id up by key anyway.
            val byId = runCatching {
                withContext(Dispatchers.IO) {
                    val out = HashMap<String, iad1tya.echo.music.models.MediaMetadata>(cursor.mediaIds.size)
                    cursor.mediaIds.distinct()
                        .chunked(PreviousQueueRule.ID_LOOKUP_CHUNK)
                        .forEach { chunk ->
                            database.getSongsByIds(chunk).forEach { out[it.song.id] = it.toMediaMetadata() }
                        }
                    out
                }
            }.onFailure {
                Timber.tag(TAG).e(it, "Could not read back the previous queue's songs")
            }.getOrDefault(emptyMap())

            // Null only if the cursor cannot be placed at all — play nothing rather than the wrong song.
            val restored = cursor.rehydrate(byId)
            if (restored == null) {
                Timber.tag(TAG).w("Previous queue could not be rebuilt (%d ids)", cursor.mediaIds.size)
                return@launch
            }
            if (restored.items.size != cursor.mediaIds.size) {
                Timber.tag(TAG).i(
                    "Previous queue rebuilt with %d of %d items (rows removed since capture)",
                    restored.items.size, cursor.mediaIds.size,
                )
            }
            runCatching { playQueue(restored.toQueue()) }.onFailure {
                Timber.tag(TAG).e(it, "Failed to resume the previous queue")
            }
        }
    }

    /**
     * Decline, let it lapse, or turn the setting off. Drops the offer AND the snapshot: once the prompt is
     * gone there is no door left to open it, so keeping the ids would only be dead memory.
     */
    fun dismissPreviousQueueOffer() {
        previousQueueSnapshot = null
        previousQueueExpiresAt = 0L
        previousQueueExpiryJob?.cancel()
        previousQueueExpiryJob = null
        _previousQueueOffer.value = null
    }

    /**
     * Row 988: the song that was playing when a NEW queue replaced the one it belonged to ([playQueue]), kept whole so
     * «Anterior» on the first song of the new queue can go back to it ([seekToSongBeforeQueue]). One song, in memory only.
     */
    private var songBeforeQueue: MediaItem? = null

    /** Row 988: after a process start and until the first new queue, the last songs of the listening history (newest first). */
    private var songsBeforeFromHistory: List<MediaItem> = emptyList()

    /** Row 988: a new queue was captured or the song was used, so the history read below never brings one back. */
    private var songBeforeQueueSettled = false

    /**
     * Row 988: the song the new queue started on. The song from before is only offered while this is still current: the first
     * song change drops it ([onMediaItemTransition]) — a shuffle re-apply also leaves nothing «before» mid-queue. Null until the
     * new queue has landed.
     */
    private var songBeforeQueueAnchorId: String? = null

    /** Row 988: a new queue replaces the current one ([playQueue], [adoptDirectQueue]): the song playing now is the one to go back to. */
    private fun rememberSongBeforeQueue() {
        songBeforeQueueAnchorId = null
        player.currentMediaItem?.let {
            songBeforeQueue = it
            songsBeforeFromHistory = emptyList()
            songBeforeQueueSettled = true
        }
    }

    /** Row 988: nothing to go back to any more (the queue moved on, the song was used, or another device's mirror landed). */
    private fun dropSongBeforeQueue() {
        songBeforeQueue = null
        songsBeforeFromHistory = emptyList()
        songBeforeQueueSettled = true
        songBeforeQueueAnchorId = null
    }

    /** Row 988: once per process, off the Main thread — the fallback when no new queue was started since the app opened. */
    private fun loadSongsBeforeFromHistory() {
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    database.recentPlayedSongIds(PreviousSongRecall.HISTORY_CANDIDATES)
                        .mapNotNull { id -> database.getSongById(id)?.toMediaItem() }
                }.getOrDefault(emptyList())
            }
            if (!songBeforeQueueSettled) songsBeforeFromHistory = items
        }
    }

    /**
     * Row 988 — the one door of every «Anterior» (the app's buttons and swipes, the notification, headset, car, widget, the
     * picture-in-picture window and another device controlling this one). When the queue has nothing before the current song
     * ([PreviousSongRecall.pick]), the song from before the queue is put first and becomes current, so «Siguiente» comes back
     * to the song he left. True = done; false = the caller does what it always did. Never in remote mode (another device's
     * mirror included), in a Listen Together room, while casting or crossfading, or while the new queue is still loading.
     */
    fun seekToSongBeforeQueue(restartsPastThreshold: Boolean): Boolean {
        commitPendingManualChange() // row 1341: every «previous» door decides after this, with the song a pending skip goes to
        if (previousDuringManualHold(restartsPastThreshold)) return true // row 1505: «Anterior» while a manual change waits for its new song
        if (seekToSongBeforeHeldList(restartsPastThreshold)) return true // row 1508: a new list held or blending
        if (iad1tya.echo.music.devicesync.RemotePlayback.active || inListenRoom ||
            castConnectionHandler?.isCasting?.value == true || isCrossfading ||
            initialLoadPendingGeneration == queueGeneration ||
            songBeforeQueueAnchorId == null || player.currentMediaItem?.mediaId != songBeforeQueueAnchorId
        ) return false
        val candidates = songBeforeQueue?.let { listOf(it) } ?: songsBeforeFromHistory
        val pick = PreviousSongRecall.pick(
            restartsPastThreshold = restartsPastThreshold,
            positionMs = player.currentPosition,
            maxSeekToPreviousMs = player.maxSeekToPreviousPosition,
            hasPreviousItem = player.hasPreviousMediaItem(),
            currentId = player.currentMediaItem?.mediaId,
            candidateIds = candidates.map { it.mediaId },
        ) ?: return false
        putSongBeforeQueueFirst(candidates[pick])
        return true
    }

    /**
     * Row 1508 — row 988 while a manual crossfade still holds or blends the song from before a new list ([manualHold]: the
     * list has landed on the new player, the old song is on the outgoing one). [seekToSongBeforeQueue] stands down while
     * crossfading, so «Anterior» there was dead. Same gates and choice ([PreviousSongRecall.pick]) on the list's player:
     *  - the song to go back to is the one still sounding: the change is undone ([revertManualCrossfade]) and that player
     *    keeps it, where it is, with the new list after it (as row 988 puts it: the song first, «Siguiente» goes to the
     *    list), shuffle order kept; nothing is heard to change;
     *  - otherwise (it already reached its end, or a song from the history): row 988 as always, on the list's player
     *    (the outgoing one is silent or fading another song: nothing plays twice).
     */
    private fun seekToSongBeforeHeldList(restartsPastThreshold: Boolean): Boolean {
        val hold = manualHold ?: return false
        val list = hold.incoming
        val back = fadingPlayer ?: return false
        if (!isCrossfading || player !== list || !hold.newQueue || !hold.copyReplaced) return false
        if (iad1tya.echo.music.devicesync.RemotePlayback.active || inListenRoom ||
            castConnectionHandler?.isCasting?.value == true ||
            initialLoadPendingGeneration == queueGeneration ||
            songBeforeQueueAnchorId == null || list.currentMediaItem?.mediaId != songBeforeQueueAnchorId
        ) return false
        val candidates = songBeforeQueue?.let { listOf(it) } ?: songsBeforeFromHistory
        val pick = PreviousSongRecall.pick(
            restartsPastThreshold = restartsPastThreshold,
            positionMs = list.currentPosition,
            maxSeekToPreviousMs = list.maxSeekToPreviousPosition,
            hasPreviousItem = list.hasPreviousMediaItem(),
            currentId = list.currentMediaItem?.mediaId,
            candidateIds = candidates.map { it.mediaId },
        ) ?: return false
        val item = candidates[pick]
        val parked = ManualDjTransition.outgoingParkedAtEnd(
            back.playWhenReady, back.currentPosition, back.duration.takeIf { it != C.TIME_UNSET },
        )
        if (item.mediaId != back.currentMediaItem?.mediaId || !ManualDjTransition.undoableOutgoing(parkedAtEnd = parked)) {
            putSongBeforeQueueFirst(item)
            return true
        }
        val listItems = (0 until list.mediaItemCount).map { list.getMediaItemAt(it) }
        val dedupe = dataStore.get(PreventDuplicateTracksInQueueKey, true)
        val after = if (dedupe) listItems.filter { it.mediaId != item.mediaId } else listItems
        val removedInList = if (dedupe) listItems.withIndex().count { it.value.mediaId == item.mediaId && it.index < originalQueueSize } else 0
        val shuffle = list.shuffleModeEnabled
        val order = if (shuffle && after.size == listItems.size) fullPlayOrder()?.takeIf { it.size == listItems.size } else null
        if (!revertManualCrossfade("song-before-queue")) return false
        dropSongBeforeQueue()
        val kept = player
        val cur = kept.currentMediaItemIndex
        if (cur + 1 < kept.mediaItemCount) kept.removeMediaItems(cur + 1, kept.mediaItemCount)
        if (cur > 0) kept.removeMediaItems(0, cur)
        if (after.isNotEmpty()) kept.addMediaItems(1, after)
        originalQueueSize -= removedInList
        if (originalQueueSize > 0) originalQueueSize++
        if (kept.shuffleModeEnabled != shuffle) {
            suppressShuffleModePersist = true
            try {
                kept.shuffleModeEnabled = shuffle
            } finally {
                suppressShuffleModePersist = false
            }
        }
        if (order != null) setShuffleOrderAsItWas(IntArray(order.size + 1) { if (it == 0) 0 else order[it - 1] + 1 })
        return true
    }

    /** Row 988: [item] goes first in the queue and becomes current (the body of [seekToSongBeforeQueue], also row 1508). */
    private fun putSongBeforeQueueFirst(item: MediaItem) {
        dropSongBeforeQueue()
        // Same rule as playNext / addToQueue. The list/radio boundary ([originalQueueSize]) follows the removals and the insert.
        if (dataStore.get(PreventDuplicateTracksInQueueKey, true)) {
            val currentIndex = player.currentMediaItemIndex
            (0 until player.mediaItemCount)
                .filter { it != currentIndex && player.getMediaItemAt(it).mediaId == item.mediaId }
                .sortedDescending()
                .forEach {
                    player.removeMediaItem(it)
                    if (it < originalQueueSize) originalQueueSize--
                }
        }
        // With shuffle on, the play order stays as it was with the song in front of it (media3 would put it anywhere).
        val order = if (player.shuffleModeEnabled) fullPlayOrder()?.takeIf { it.size == player.mediaItemCount } else null
        player.addMediaItem(0, item)
        if (originalQueueSize > 0) originalQueueSize++
        if (order != null) setShuffleOrderAsItWas(IntArray(order.size + 1) { if (it == 0) 0 else order[it - 1] + 1 })
        manualSongChange({ true }) { player.seekToDefaultPosition(0) } // row 1307
    }

    val currentMediaMetadata = MutableStateFlow<iad1tya.echo.music.models.MediaMetadata?>(null)
    private val currentSong =
        currentMediaMetadata
            .flatMapLatest { mediaMetadata ->
                database.song(mediaMetadata?.id)
            }.stateIn(scope, SharingStarted.Lazily, null)
    private val currentFormat =
        currentMediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    lateinit var playerVolume: MutableStateFlow<Float>

    // `::x.isInitialized` only compiles inside the declaring class; the extracted crossfade engine
    // (CrossfadeEngine.kt, plan C1) asks through this instead.
    internal val playerVolumeInitialized: Boolean get() = ::playerVolume.isInitialized
    val isMuted = MutableStateFlow(false)

    fun toggleMute() {
        val newMutedState = !isMuted.value
        isMuted.value = newMutedState
        
        player.volume = if (newMutedState) 0f else playerVolume.value
    }

    fun setMuted(muted: Boolean) {
        isMuted.value = muted
        
        
        player.volume = if (muted) 0f else playerVolume.value
    }

    fun setPreferredAudioDevice(deviceId: Int?) { 
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val deviceInfo = devices.find { it.id == deviceId }
            player.setPreferredAudioDevice(deviceInfo)
            instantVideoPlayer?.setPreferredAudioDevice(deviceInfo) // row 1229: paused pre-player, not yet published
            secondaryPlayer?.setPreferredAudioDevice(deviceInfo) // row 1229: crossfade's incoming player, as its prepare did
            fadingPlayer?.setPreferredAudioDevice(deviceInfo) // row 1229: crossfade's outgoing player, still sounding in the fade
            preferredDeviceId = deviceId
            speakerVolumeCap.onOutputChanged() // row 1229
        }
    }


    @Inject
    @PlayerCache
    lateinit var playerCache: SimpleCache

    @Inject
    @DownloadCache
    lateinit var downloadCache: SimpleCache

    @Inject
    lateinit var downloadUtil: DownloadUtil

    lateinit var player: ExoPlayer
        internal set // the crossfade swap (CrossfadeEngine.kt) promotes the secondary player
    internal var secondaryPlayer: ExoPlayer? = null
    internal var deviceSync: iad1tya.echo.music.devicesync.DeviceSyncEngine? = null

    /** True while the device-sync engine itself starts a queue here (a hand-over): it must not be sent on to a controlled device. */
    @Volatile
    internal var remoteRedirectBypass = false

    /**
     * The player holds another device's queue only to SHOW it (device-sync mirror) and was left IDLE on purpose: nothing is
     * downloaded, and with no READY state no automatic path (Bluetooth resume, error skip) can start it. The first real request
     * to play it here prepares it (onPlayWhenReadyChanged); cleared as soon as the player leaves IDLE.
     */
    @Volatile
    internal var mirrorUnprepared = false

    /**
     * Review P5: inside a Listen Together room the local player belongs to the room (row 617) and remote mode stands down at the
     * engine's next evaluation; until then the remote-mode guards must not block the room's own play (a guest's first sync).
     */
    internal val inListenRoom: Boolean
        get() = ::listenTogetherManager.isInitialized && listenTogetherManager.isInRoom

    /**
     * Review C4: right now the player only SHOWS another device's playback — an unprepared mirror, remote mode on, and no take-over
     * or order to play here in flight. Its song changes are the other device's: nothing may be preloaded or recorded for them.
     */
    private val onlyShowingMirror: Boolean
        get() = mirrorUnprepared && player.playbackState == Player.STATE_IDLE &&
            iad1tya.echo.music.devicesync.RemotePlayback.active &&
            !iad1tya.echo.music.devicesync.RemotePlayback.localStartGranted()

    /**
     * Review C1: another device is now shown and controlled from here (DeviceSyncEngine.evaluateRemote). Nothing armed for THIS
     * player may start it later: play-when-ready is dropped (an ENDED queue keeps it true) and the end-of-queue radio auto-resume
     * (resumeAfterSeed / advanceIntoRadioRequested and its watchdog) is cancelled, so a seed that lands afterwards only appends.
     */
    internal fun standLocalDownForRemote() {
        resumeAfterSeed = false
        advanceIntoRadioRequested = false
        radioResumeWatchdogJob?.cancel()
        if (player.playWhenReady) {
            Timber.tag(TAG).i("START_CAUSE=remote_mode_silence state=%d", player.playbackState)
            player.pause()
        }
    }
    internal var fadingPlayer: ExoPlayer? = null
    internal var isCrossfading = false
    // Read-only OBSERVATION flag only. Mirrors the plain [isCrossfading] boolean so the UI can observe a
    // crossfade swap; it does NOT touch the crossfade timing, duration, curve, equal-power gains, gapless
    // logic or preload. Set true at the existing swap start (performCrossfadeSwap) and false at the existing
    // swap end (cleanupCrossfade) — nothing else in the crossfade changes.
    internal val _isCrossfading = MutableStateFlow(false)
    /** Read-only view for PlayerConnection: a spurious null-item transition during a crossfade swap must not
     *  blank the now-playing UI, but outside a crossfade a null transition is real and should update. */
    val crossfadingNow: Boolean get() = isCrossfading
    /** StateFlow of the crossfade-swap state, surfaced to the UI as PlayerConnection.isCrossfading. True only
     *  while a crossfade swap is actively in progress (performCrossfadeSwap → cleanupCrossfade). */
    val isCrossfadingFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _isCrossfading.asStateFlow()
    // ---- LYRICS-ONLY observation of the track that is still AUDIBLE during a crossfade swap ----
    // The swap publishes the INCOMING song at the START of the fade (the notification, widget and Android Auto
    // depend on that and are NOT touched here), but for the whole fade the user still HEARS the outgoing one.
    // These two members let the lyrics view — and nothing else — follow that outgoing track on its own clock
    // until the fade commits. Pure observation: no fade math, curve, duration, swap ORDER or metadata
    // publication is affected by either of them.
    internal val _crossfadeOutgoingMetadata =
        MutableStateFlow<iad1tya.echo.music.models.MediaMetadata?>(null)
    val crossfadeOutgoingMetadata: kotlinx.coroutines.flow.StateFlow<iad1tya.echo.music.models.MediaMetadata?> =
        _crossfadeOutgoingMetadata.asStateFlow()
    internal var crossfadeJob: Job? = null
    /** Review of row 1593: a manual change waits for the running blend to finish fast (CrossfadeEngine). */
    internal var crossfadeHurry = false

    /**
     * Live playback position of the OUTGOING (fading) player, or null whenever there is no readable fade in
     * flight — no crossfade, already committed, or the player was released. Main thread only: the same thread
     * the UI already reads [player].currentPosition on and the same thread the crossfade itself runs on, so
     * there is no locking and no IO here.
     *
     * Also SELF-HEALING: if the fade is gone, the outgoing-song override is cleared here as well, so the
     * lyrics view can never be stranded showing a song that stopped playing.
     */
    fun crossfadeOutgoingPositionMs(): Long? {
        val fp = fadingPlayer?.takeIf { isCrossfading }
        val pos = fp?.let { runCatching { it.currentPosition }.getOrNull() }
        if (pos == null && _crossfadeOutgoingMetadata.value != null) {
            _crossfadeOutgoingMetadata.value = null
        }
        return pos
    }

    internal lateinit var mediaSession: MediaLibrarySession

    
    internal val playerInitialized = MutableStateFlow(false)
    val isPlayerReady: kotlinx.coroutines.flow.StateFlow<Boolean> = playerInitialized.asStateFlow()

    
    internal val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow = _playerFlow.asStateFlow()

    internal val playerSilenceProcessors = HashMap<Player, SilenceDetectorAudioProcessor>()
    internal val playerNormProcessors = HashMap<Player, NormalizationGainAudioProcessor>()
    internal val playerLimiterProcessors = HashMap<Player, TruePeakLimiterAudioProcessor>()
    internal val playerEqProcessors = mutableMapOf<ExoPlayer, CustomEqualizerAudioProcessor>()
    // Row 1180: «Transición DJ» filter per player (weak keys: a released player needs no teardown). Main thread only.
    internal val playerDjFilters = java.util.WeakHashMap<Player, iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor>()
    // Row 1180: the «Transición DJ» switch (default ON), read where a fade arms the filters (main thread).
    @Volatile internal var crossfadeDjHint: Boolean = false
    // Row 1470: the professional «Transición DJ» (DjMixEngine.kt). Main thread only.
    internal val djMix = DjMixState()
    // Row 1200: the «Recuperar agudos» switch, read by each player's processor on the audio thread (per block).
    @Volatile internal var highFrequencyRestorationHint: Boolean = iad1tya.echo.music.constants.HighFrequencyRestorationDefault
    // Row 1180 (reviews 3 and 4): > 0 while an app-initiated seek's events can still arrive (SponsorBlock, silence skip,
    // stream reloads and error recovery, Listen Together room sync), so the crossfade's release listener can tell them
    // from a user seek. ExoPlayer reports a seek inside seekTo() itself, except when seekTo() runs inside another
    // listener callback (error recovery): then the event is queued until that callback returns, still within the same
    // main-thread message (media3 ListenerSet.flushEvents). So the count goes back down on the NEXT main-thread message,
    // not when seekTo() returns. Main thread only.
    internal var internalSeekDepth = 0
    private val internalSeekHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    /** Row 1180 (reviews 3 and 4): runs an app-initiated seek that must not end the incoming song's «Transición DJ» sweep. */
    internal fun internalSeek(seek: () -> Unit) {
        internalSeekDepth++
        try {
            seek()
        } finally {
            internalSeekHandler.post { internalSeekDepth-- }
        }
    }


    private val instantSilenceSkipEnabled = MutableStateFlow(false)

    private var isAudioEffectSessionOpened = false
    /** Sessions announced to external equalizers (OPEN sent, CLOSE not yet) — row 723. Main thread only. */
    private val announcedEffectSessions = mutableSetOf<Int>()

    // Which mediaId we've already applied loudness for THIS play. Frozen until the track changes:
    // liking + auto-download used to re-store FormatEntity mid-song and the volume jumped. Volatile
    // because the stream resolver (loader thread) also reads/writes it when priming from the same
    // player-response that yields the URL — no extra network, no wait on Room.
    @Volatile internal var lastNormalizedId: String? = null
    // The id of the track currently playing, updated from onMediaItemTransition on the player thread. Lets the
    // ResolvingDataSource loader thread know "is this the current track?" WITHOUT a runBlocking hop to Main
    // (which could deadlock/stall stream resolution when Main is busy).
    @Volatile internal var currentPlayingMediaId: String? = null
    // Registry 811: the songs the loader already opened in their current play (NetworkStreamQuality.OpenedThisPlay).
    internal val streamTierOpens = NetworkStreamQuality.OpenedThisPlay()
    // Live EQ processor of the audible player. The loader thread primes Safe Volume here before
    // open() returns, so the first sample is already at the locked level.
    @Volatile internal var currentEqProcessor: CustomEqualizerAudioProcessor? = null
    // The gain/makeup actually applied for the current track. Re-asserted whenever setupLoudnessEnhancer is
    // re-invoked for the SAME track (e.g. an audio-effect-session re-open / processor flush when the screen
    // turns off or playback blips), so the chain can never be left at a stale/unity (raw, LOUDER) level — the
    // "volume rises on its own when the screen is off" bug. Re-asserting (not recomputing) means no mid-song jump.
    @Volatile internal var lastAppliedGain: Float = 1.0f
    @Volatile internal var lastAppliedMakeup: Float = 1.0f
    // In-memory loudness hint cache (mediaId → resolved effectiveLoudnessDb). Populated by setupLoudnessEnhancer
    // (every track start) and the upcoming-track preload (Fix A). Lets the crossfade pre-level (Fix B) resolve
    // the incoming track's gain SYNCHRONOUSLY without a blocking disk read on the main thread — the crossfade
    // runs on Dispatchers.Main and a runBlocking Room/DataStore read there stutters the transition / risks ANR.
    internal val loudnessHintCache = java.util.concurrent.ConcurrentHashMap<String, Double>()
    // AudioNormalization toggle mirrored into memory (collector in onCreate) so the crossfade pre-level needn't
    // block on a DataStore read either.
    @Volatile internal var normalizationEnabledHint: Boolean = true
    // Mirror of SafeVolumeEnabledKey for the crossfade pre-level (so the incoming secondary player gets
    // Safe Volume from the first fade-in sample, not only after the swap settles).
    // Initialised TRUE to match SafeVolumeEnabledKey's own default: starting false left a window before the
    // collector's first emission where a crossfade or instant-video swap would skip priming entirely.
    @Volatile internal var safeVolumeEnabledHint: Boolean = true
    @Volatile private var spatialEnabledHint: Boolean = false
    @Volatile private var spatialProfileNameHint: String = SpatialAudioProfile.WIDE_SURROUND.name
    @Volatile private var tidalEnabledHint: Boolean = true
    @Volatile private var deEsserEnabledHint: Boolean = iad1tya.echo.music.constants.DeEsserDefault
    // Mastering toggles (owner directive 2026-09-13). Defaults mirror the preference keys.
    @Volatile private var glueCompressorHint: Boolean = iad1tya.echo.music.constants.GlueCompressorDefault
    @Volatile private var outputDitherHint: Boolean = true
    @Volatile private var speakerBassProtectHint: Boolean = false
    // Row 918: «Graves y agudos a volumen bajo». Written on Main (collector, device callback, volume broadcast).
    private var loudnessCompHint: Boolean = iad1tya.echo.music.constants.LoudnessCompensationDefault
    private var loudnessIntensityHint: Float = iad1tya.echo.music.constants.LoudnessCompensationIntensityDefault
    @Volatile private var loudnessGains = iad1tya.echo.music.eq.audio.LoudnessCompensation.ZERO
    private val lowVolumeLoudnessDelegate = lazy {
        iad1tya.echo.music.playback.audio.LowVolumeLoudness(this) { gains ->
            loudnessGains = gains
            playerEqProcessors.values.forEach { it.applyLoudnessCompensation(gains) }
        }
    }
    private val lowVolumeLoudness by lowVolumeLoudnessDelegate
    // Row 1229: the phone-speaker cap at the 80 % volume level. Written on Main by the controller, read on the playback
    // thread by every player's audio sink, which multiplies it into its AudioTrack volume.
    @Volatile private var speakerVolumeCapGain: Float = 1f
    private val speakerVolumeCap by lazy {
        iad1tya.echo.music.playback.audio.SpeakerVolumeCapController(this, { routedOutputDeviceType() }) { gain ->
            speakerVolumeCapGain = gain
        }
    }
    // Row 920: «Graves para altavoces pequeños», the user's switch (the route and Fidelidad are applied on top).
    @Volatile private var virtualBassHint: Boolean = iad1tya.echo.music.constants.VirtualBassDefault
    // PLAN A3: 32-bit float processing for 16-bit decoder output (Opus/AAC). Read by the audio sink on
    // the PLAYBACK thread at every configure (= every new track), never per buffer. Starts at the shared
    // default so a configure that beats the DataStore's first emission gets exactly what the switch shows.
    @Volatile private var float32ProcessingHint: Boolean = iad1tya.echo.music.constants.Float32ProcessingDefault
    /** Row 1479: «Procesado en 32 bits», for DjMixEngine (a stretch would take such a song off its float route). */
    internal val float32ProcessingOn: Boolean get() = float32ProcessingHint
    // Row 902: «Modo Fidelidad» (FidelityModeKey). Written on Main by applyFidelityMode, read on the playback
    // thread by the sink's configure. safeVolumePrefHint is the user's own Safe Volume switch, kept apart from
    // safeVolumeEnabledHint, which Fidelidad forces off without touching the stored preference.
    @Volatile internal var fidelityModeHint: Boolean = false
    @Volatile private var safeVolumePrefHint: Boolean = true
    // Row 902: the tempo/pitch the mode first put back (and whether that was inside a Listen Together room),
    // so turning it off gives them back. Main thread only (applyFidelityMode, onPlaybackParametersChanged).
    private var playbackParametersBeforeFidelity: PlaybackParameters? = null
    private var playbackParametersSavedInRoom = false
    // Row 902: bit-perfect USB output on Android 14+ while «Modo Fidelidad» is on (event-driven, see the class).
    private val bitPerfectUsb by lazy {
        iad1tya.echo.music.playback.audio.BitPerfectUsbController(getSystemService(AudioManager::class.java))
    }
    @Volatile private var stereoWidthHint: Float = 1f
    // Default OFF (owner report 2026-09-22): this trims the master preamp by the loudest active
    // band's boost on every EQ recompute (each slider drag), so moving a band up perceptibly ducked
    // the overall volume and moving it back down brought it back — read as "the EQ changes my
    // volume". See effectivePreampDb in CustomEqualizerAudioProcessor for the mechanism. Still
    // available as an opt-in in Ajustes → Sonido for anyone who wants real clipping protection when
    // pushing several bands hard.
    @Volatile private var autoHeadroomHint: Boolean = false
    // The offload request CURRENTLY PUBLISHED to the players (not merely the gate's latest verdict — an
    // approved enable can be waiting for a track boundary; see publishOffloadDecision). Read by
    // onPlaybackParametersChanged, which only re-publishes the speed requirement while offload is live.
    @Volatile private var audioOffloadHint: Boolean = false

    // P33 — the player-thread callbacks onMediaItemTransition/onPlaybackStatsReady used to call dataStore.get(),
    // which is a runBlocking disk-backed flow read, several times per track transition ON THE MAIN/APPLICATION
    // (ExoPlayer) thread — a blocking-I/O-on-main anti-pattern (jank risk). Mirror those prefs into memory via the
    // single collector in onCreate (same pattern as normalizationEnabledHint/audioOffloadHint) and read the fields
    // in the hot paths instead. Initial values equal the DataStore defaults, so behaviour is unchanged.
    // Ronda 10 (dueño): "quiero que la cola infinita ahora sea infinita de verdad" — el propio dueño ya
    // había pedido antes (ver App.kt applyInfinitePlaybackOn) reproducción infinita SIEMPRE activa para
    // todos, pero el interruptor "Reproducción automática" seguía existiendo y podía apagarla — justo lo
    // que le pasó. Se quita la dependencia de AutoLoadMoreKey por completo: esta bandera ya no se lee de
    // preferencias, queda fija en true, y el interruptor se elimina de Ajustes y de la Cola (ver esos
    // archivos) para que no vuelva a pasar.
    internal val autoLoadMoreHint: Boolean = true
    @Volatile private var disableLoadMoreWhenRepeatAllHint: Boolean = false
    // Enhanced Shuffle ("Aleatorio mejorado"): owner 2026-12-18, always on and no switch (a stored OFF is ignored).
    internal val enhancedShuffleHint: Boolean = true

    // "¿Volver a la cola anterior?" master switch, mirrored the same way: playQueue is a main-thread path
    // and must not add a blocking DataStore read to it. Default matches PreviousQueueOfferKey's (ON), and
    // it is seeded from the cold-start prefs snapshot in onCreate so a user who turned it OFF never gets a
    // capture in the window before the collector's first emission.
    @Volatile private var previousQueueOfferEnabledHint: Boolean = true

    // AIMP-style smooth entry on MANUAL track changes. Default matches FadeOnManualChangeKey (ON).
    @Volatile private var fadeOnManualChangeHint: Boolean = true

    internal var manualFadeInJob: Job? = null
    // Row 1307: the manual «Transición DJ» (ManualDjTransitionEngine.kt) and the skip waiting for its fade-out. Main thread.
    internal var manualDjJob: Job? = null
    internal var manualDjPending: (() -> Unit)? = null
    // Row 1500: the next performCrossfadeSwap is a manual change (ManualCrossfadeEngine.kt): the old song is held until the new sounds.
    internal var manualCrossfadeHold = false
    // Rows 1501-1505: the manual change whose old song is held right now (null once the new one sounds). Main thread.
    internal var manualHold: ManualHold? = null

    /**
     * `elapsedRealtime` of the last IN-PLACE source swap of the current track (song↔video, see
     * [markSourceSwap]). media3 reports `replaceMediaItem` on the current item as a transition
     * (PLAYLIST_CHANGED / SEEK) of the SAME mediaId; without this mark the AIMP-style manual fade-in
     * treated it as the user skipping to another song, dropped the volume to 0 and held it there until
     * the rebuilt source was READY — the "pausa" the owner heard when switching song↔video.
     */
    @Volatile private var sourceSwapAtMs = 0L

    /** Called right before an in-place audio↔video source swap of the CURRENT item. */
    internal fun markSourceSwap() {
        sourceSwapAtMs = android.os.SystemClock.elapsedRealtime()
    }

    // Which track the tail detector is currently armed for: re-scheduling the SAME track re-arms without
    // resetting the counters (a reset mid-silence would delay a genuine tail fire); a NEW track resets.
    internal var tailArmedMediaId: String? = null

    // Monotonic timeline mutation counter (Main-thread writes via onTimelineChanged). Captured by
    // prepareSecondaryPlayer so scheduleCrossfade can prove a preloaded secondary's queue copy is still
    // identical to the live queue before reusing it.
    internal var timelineVersion = 0L
    internal var secondaryTimelineVersion = -1L
    // Row 1260: reason of the last onTimelineChanged, for the `preload-drop` log line only.
    internal var lastTimelineChangeReason = -1

    // Shuffle score cache, SPLIT by what each half actually depends on. It used to be one
    // mediaId -> (tasteScore, primaryArtist) map cleared WHOLESALE whenever the taste profile instance
    // changed — and the profile is rebuilt on a 5-minute TTL, so every ~5 minutes the next re-apply
    // re-derived BOTH halves for the entire queue on the Main thread. The primary artist is a property
    // of the media item alone and cannot change with the profile, so it now survives that invalidation:
    // only [shuffleTasteCache] is cleared. Values are identical either way — this changes cost, not order.
    // Main-thread only (applyShuffleOrder's thread).
    //
    // LIFETIME. The split gave [shuffleArtistCache] no invalidation trigger at all — only a 20 000-entry
    // panic clear — which in a media service that lives for days is effectively permanent. It cannot be
    // handed the profile trigger the merged cache used: surviving the taste refresh is the entire reason
    // the split exists, and re-attaching it would give back the ~20-60 ms Main-thread stall it bought.
    // The honest bound is the QUEUE: both maps only ever serve items on the current timeline, so a new
    // queue makes every surviving entry dead weight (see the clear in playQueue) — and memory pressure
    // drops both outright (onTrimMemory). Both are pure memoization: clearing them changes cost, never
    // the order produced.
    private val shuffleTasteCache = HashMap<String, Double>()
    private val shuffleArtistCache = HashMap<String, String>()
    private var shuffleScoreCacheProfile: Any? = null

    /**
     * Drop the shuffle memoization caches. Pure cost, never order: every value is re-derived on demand
     * from the media item and the taste profile, so a cleared cache produces the identical shuffle.
     * Main-thread only, like the maps themselves.
     */
    private fun clearShuffleCaches() {
        shuffleTasteCache.clear()
        shuffleArtistCache.clear()
        // [shuffleScoreCacheProfile] is deliberately left alone: it is the identity of the profile the
        // taste half was derived from, and an emptied map simply refills against it. It holds no memory
        // of its own — the instance it names is the one [cachedTaste] is already holding.
    }

    // PER-SONG SILENCE MEMORY (session-scoped, owner: "5s de MÚSICA bajando, silencio omitido — y la que
    // entra arranca en su música"). Learned from the live detector on each song's first play:
    //  • tailSilenceHintMs — length of the song's trailing silence. Next plays anchor the crossfade
    //    trigger at (musical end - fade window): the decay covers the LAST 5s OF MUSIC and completes as
    //    the music ends; the silent tail never plays. First play still uses the live tail tiers.
    //  • leadSilenceHintMs — length of the song's intro silence (below ~-42 dBFS, i.e. inaudible). Next
    //    times the song ENTERS a crossfade, the incoming player starts right at its music, so the rise is
    //    heard over real audio instead of dead air.
    // Main-thread only (all writers/readers are Main). Size-capped defensively; a wrong-direction miss is
    // always safe: no hint → exact 0.6.133 behavior.
    internal val tailSilenceHintMs = HashMap<String, Long>()
    internal val leadSilenceHintMs = HashMap<String, Long>()
    // Row 1260: the tail memory is also kept on disk (TailSilenceHintStore), loaded once at start; writes wait for that.
    internal var tailSilenceHintsLoaded = false
    internal val tailSilenceHintDurationMs = HashMap<String, Long>() // row 1260: the duration each tail was learnt on
    internal val tailSilenceHintWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

    // LEAD-HINT TRUST: the intro measurement is only meaningful if counting started at the song's REAL
    // beginning. A mid-song start (session restore seeks to the persisted position; a near-start seek
    // before the first loud frame) would measure some interior quiet run — storing that as "intro
    // silence" would make later plays seek past REAL music. Set at the arm/reset site, checked at store.
    internal var leadHintTrustedForArmedTrack = false
    // «Mantener el género en la cola» and «Fuentes externas de la cola»: owner 2026-12-18, always on and no switch.
    internal val keepGenreLaneHint: Boolean = true
    internal val queueExternalSourcesHint: Boolean = true
    /** Row 1219: «Conocidas · Equilibrado · Descubrir» (SmartQueueFocusKey); BALANCED = the order before the control existed. */
    @Volatile internal var queueFocusHint: SmartQueueFocus = SmartQueueFocus.BALANCED
    @Volatile private var persistentQueueHint: Boolean = true
    @Volatile private var historyDurationMsHint: Float = 30000f
    @Volatile private var pauseListenHistoryHint: Boolean = false

    /** "Send playback metrics to Google" mirror (default OFF, SimpMusic sendBackToGoogle default). */
    @Volatile private var sendPlaybackMetricsHint: Boolean = false

    // ---- Send playback metrics to Google (SimpMusic v2.0.0 sendBackToGoogle parity) ----
    // One metrics session per LISTEN: after the history threshold crosses we register the playback
    // with YouTube (playback + atr + first watchtime windows, one shared cpn) and then keep sending
    // follow-up watchtime windows as the listen progresses, closing with the "full" final ping.
    // Mirrors SimpMusic's MediaServiceHandlerImpl: initPlayback on track start, updateWatchTime
    // every ~20s of progress, updateWatchTimeFull at the end.
    @Volatile private var metricsSession: PlaybackMetricsSession? = null
    @Volatile private var metricsWatchTimeList: MutableList<Float>? = null
    private var metricsSessionJob: kotlinx.coroutines.Job? = null
    @Volatile private var metricsSessionMediaId: String? = null
    // High-Performance Mode master switch, mirrored for the player-thread hot paths (scheduleCrossfade) so
    // they read a @Volatile field instead of a blocking DataStore read on the transition callback thread.
    @Volatile internal var highPerformanceModeHint: Boolean = false

    // SponsorBlock: skip non-music segments (opt-in). Manager holds the current track's segments; the watcher
    // job polls position once a second while enabled and seeks past any segment the playhead enters.
    private val sponsorBlock = iad1tya.echo.music.playback.sponsorblock.SponsorBlockManager()
    @Volatile private var sponsorBlockEnabled: Boolean = false
    private var sponsorBlockJob: kotlinx.coroutines.Job? = null

    private var discordRpc: DiscordRPC? = null
    private var lastPlaybackSpeed = 1.0f
    private var discordUpdateJob: kotlinx.coroutines.Job? = null

    private var scrobbleManager: ScrobbleManager? = null

    val automixItems = MutableStateFlow<List<MediaItem>>(emptyList())

    // ---- Autoplay suggestion chips (YT Music queue-footer parity) ----
    // Chips describing WHERE the infinite autoplay/radio can steer next (default "related to the seed",
    // plus artist radios and mixes from the seed's related page). Refreshed at most ONCE per seed
    // (autoplayChipsSeedId cache) right after a radio seed lands — never on a timer, so this adds at most
    // one bounded network call per seed change. Chips only steer WHICH endpoint feeds the autoplay; the
    // appended items always flow through orderedByTaste(), so the relatedness-order invariant holds.
    private val _autoplayChips = MutableStateFlow<List<AutoplayChip>>(emptyList())
    val autoplayChips: kotlinx.coroutines.flow.StateFlow<List<AutoplayChip>> = _autoplayChips.asStateFlow()
    private val _autoplaySelectedChip = MutableStateFlow<AutoplayChip?>(null)
    val autoplaySelectedChip: kotlinx.coroutines.flow.StateFlow<AutoplayChip?> = _autoplaySelectedChip.asStateFlow()
    // The seed the current chip set was built from — the once-per-seed network bound for the chip refresh.
    @Volatile private var autoplayChipsSeedId: String? = null

    // Cached on-device taste model (see AffinityEngine), used to order what plays next (autoplay/radio)
    // by your taste and to drop "No me gusta". Rebuilt at most every few minutes.
    @Volatile private var cachedTaste: iad1tya.echo.music.reco.TasteProfile? = null
    @Volatile private var cachedTasteAt: Long = 0L

    // Cached co-relatedness counts (see SongGraphCache): candidateId -> how many of the user's liked-song
    // anchors YouTube says this candidate is related to. Lets the radio prefer songs co-related to MULTIPLE
    // liked songs (poor-man's collaborative filter). Rebuilt at most every few minutes (same TTL as
    // [cachedTaste]) — bounded background work, NEVER per-song. Empty graph → empty map → zero behaviour change.
    @Volatile private var cachedCoRel: Map<String, Int>? = null
    @Volatile private var cachedCoRelAt: Long = 0L

    // Row 1218 — the songs the smart queue itself put in THIS queue (appendSeed, an autoplay chip, a smart radio page), id →
    // keepOrder (a page already ordered by its queue: only «Menos de esto» moves it, as in orderedByTaste). Only these are
    // re-ranked or dropped when the user's taste changes ([reactToTasteChange]); a song he queued by hand or dragged leaves the
    // set. Written on the player thread; a new queue (queueGeneration) starts empty.
    private val smartTailIds = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    @Volatile private var smartTailGeneration = -1
    // Row 1218: a like, dislike or «Menos de esto» since this instant; a taste / co-relation map built before it is not served
    // (same shape as QuickSkipLog.clearedAtMs: a build that STARTED before the change can finish after it).
    @Volatile private var tasteInvalidatedAt: Long = 0L

    /** Row 1718: a new queue's taste warm-up waits for its first song to be READY (main thread). */
    private var tasteWarmAwaitsReady = false
    private var tasteReactJob: kotlinx.coroutines.Job? = null
    // What the upcoming smart songs were ordered with, captured at the FIRST change of a burst of taps (player thread only).
    private var tasteReactBaseline: TasteReactBaseline? = null
    // Review 2026-12-14: a running re-rank is never cancelled ([TasteReactGate]); the latest «No me gusta» set as the watcher got
    // it (no DataStore read on the main thread); a re-rank held back while the crossfade preload is loaded (player thread).
    private val tasteReactGate = TasteReactGate()
    private var tasteReactDisliked = iad1tya.echo.music.dislike.DislikeStore.Disliked()
    // The names (lowercased) of the «No recomendar» artists, for a queued song whose artist came without an id; refreshed by the
    // same watcher whenever that set changes.
    @Volatile private var tasteReactArtistNames: Set<String> = emptySet()
    private var tasteReactDeferred = false
    // Owner 2026-12-20 («Reaccionar a saltos ya», row 1707): each artist [SessionSkipMemory] demoted in this queue and when; a smart
    // song whose batch STARTED being ordered before that (so it did not read the demotion) is demoted once by the same ranks in a
    // re-rank ([reactToTasteChange]) and remembered in [skipDemotedIds]. Player thread only; a new queue starts clean.
    private val skipReactPending = HashMap<String, Long>()
    private val skipDemotedIds = HashSet<String>()
    // Fresh review: the songs a batch ordered on the collection pattern ([orderedByTaste]'s `usePattern`, row 453), which the skip
    // demotion never moves. Written off the player thread, bounded.
    private val skipExemptIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    // Smart songs appended while a re-rank waits: their batch was already ordered with the new taste, so they only leave on a
    // «No me gusta» and never move twice (player thread).
    private val smartTailSettled = HashSet<String>()
    // Second review 2026-12-14: when the batch that brought each smart song STARTED being ordered ([orderedByTaste] reads the
    // taste and the marks at its start), and the time of the latest taste change; only a batch started after it is settled.
    private val smartOrderStartedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private var tasteChangedAt = 0L
    // Row 1681 («¿Por qué suena esta?»): the reason each smart batch's song was decided with ([orderedByTaste]), until the batch is
    // appended ([rememberSmartTail]); then the queue's own songs' reasons, for the queue list. Memory only, per queue, capped.
    private val smartReasonPending = java.util.concurrent.ConcurrentHashMap<String, QueueReason>()
    private val _queueReasons = MutableStateFlow<Map<String, QueueReason>>(emptyMap())
    internal val queueReasons: kotlinx.coroutines.flow.StateFlow<Map<String, QueueReason>> = _queueReasons.asStateFlow()
    // Row 1688 («Medir si acierta»): what lifted each smart batch's song, its batch, its place in it and the arms the batch drew
    // ([SmartLift]); kept as pending, per batch, until the batch is appended ([rememberSmartTail], player thread, like the reasons),
    // then read and removed when the song starts playing ([learnListening]). Memory only, capped.
    // Third fresh review: keyed by batch, the last [SMART_LIFT_BATCHES] batches at most (the oldest goes first), never cleared whole.
    private val smartLiftPending = object : LinkedHashMap<Long, HashMap<String, SmartLift>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, HashMap<String, SmartLift>>?) = size > SMART_LIFT_BATCHES
    }
    internal val smartLiftFlags = java.util.concurrent.ConcurrentHashMap<String, SmartLift>()
    // Row 1689 (third fresh review): shuffle on or off, mirrored for the queue's builders off the player thread (a batch built while
    // shuffle is on draws no arms: its order is chance).
    @Volatile internal var shuffleOnNow = false
    // Review 2026-12-18: the queue [_queueReasons] belongs to; the offline swap moves it along (the same queue goes on).
    private var queueReasonsGeneration = 0

    private class TasteReactBaseline(
        val taste: iad1tya.echo.music.reco.TasteProfile?,
        val coRel: Map<String, Int>?,
        val disliked: iad1tya.echo.music.dislike.DislikeStore.Disliked,
        val focus: SmartQueueFocus,
    )

    // Bounded, cached set of song ids the user has RECENTLY PLAYED (from the on-device event history), so the
    // infinite radio doesn't re-append songs already heard days/weeks ago — the last ~120 in-session transitions
    // in [recentRadioIds] can't see that far back. One DB read every few minutes; O(1) membership at append
    // time (no per-append DB hit, no heat). Refreshed on the same ~5-min TTL as [cachedTaste].
    @Volatile private var cachedPlayedIds: Set<String>? = null
    @Volatile private var cachedPlayedIdsAt: Long = 0L
    @Volatile private var cachedEverPlayedIds: Set<String>? = null
    @Volatile private var cachedEverPlayedIdsAt: Long = 0L
    @Volatile private var cachedEverPlayedKeys: Set<String>? = null
    @Volatile private var cachedEverPlayedKeysAt: Long = 0L
    @Volatile private var cachedEverPlayedVersionKeys: Set<String>? = null
    @Volatile private var cachedEverPlayedVersionKeysAt: Long = 0L

    // Active "mood" (a Home mood chip the user tapped). When set, the infinite radio SEEDS from the mood
    // (YouTube.home(params = moodParams) sections' songs) instead of the last song — still passed through
    // orderedByTaste() so the relatedness/taste ordering invariant is preserved. Null → last-song seeding
    // (exactly today's behavior). Set via setActiveMood(); read on the radio-seed path only.
    @Volatile internal var activeMoodParams: String? = null
    @Volatile internal var activeMoodTitle: String? = null

    // Phase A #1/#6 — snapshot of the FINITE collection the user started from (album/playlist/multi-song list),
    // used to multi-seed the infinite radio from the collection's CONTENT (its artist/genre mix) instead of only
    // the last song. Empty for a directly-started radio (YouTubeQueue) or a single track → falls back to last-song
    // seeding (unchanged). Reassigned on every playQueue, so a fresh finite queue overwrites any prior pool.
    @Volatile internal var radioSeedPool: List<iad1tya.echo.music.models.MediaMetadata> = emptyList()

    // Ronda 10 (dueño: "si vuelvo a poner el mismo álbum, misma playlist, o mismo EP o single, la cola
    // no tiene que volver a repetir las mismas canciones que ya sonaron"). The Enhanced Shuffle contextId
    // ("AL:<id>"/"PL:<id>"/"OL:<browseId>", see ShuffleContexts) of the collection THIS radio session is
    // continuing — null for a plain single-song radio, a search result, or "Pedir música" (none of those
    // have a stable identity to remember against). Reassigned on every playQueue()/adoptExternalQueue(),
    // exactly like radioSeedPool/radioAnchorId. Consulted (DB-backed, persists across restarts) by
    // appendSeed and maybeLoadMoreQueuePages so replaying the SAME collection doesn't re-serve the same
    // radio tail it already served last time — sessionPlayedIds alone only covers one running process.
    @Volatile internal var radioOriginContextId: String? = null

    /** Row 995: [ListQueue.sourceRoute] of the queue [radioOriginContextId] belongs to; set and cleared with it. */
    @Volatile internal var queueSourceRoute: String? = null

    /**
     * CONTENT ANCHOR for a radio the user started from ONE song (a YouTubeQueue tap or a 1-track single) —
     * owner directive 2026-09-13: "que la cola infinita no cambie ni improvise, siempre basada en el
     * contenido escuchado". Re-seeds used to start from the song PLAYING at re-seed time, which by then is
     * itself a radio pick, so every re-seed drifted from the previous drift. Seeding from the song the user
     * CHOSE keeps the whole endless session on that song's content. Null for collections (their anchor is
     * [radioSeedPool]) and for external queues until they re-anchor.
     */
    @Volatile internal var radioAnchorId: String? = null
    // Snapshot of the ANCHOR song's own metadata (title/artist/album), taken once alongside [radioAnchorId].
    // Ronda 10 (dueño: Bob Marley -> deriva -> Michael Jackson no continuó, luego Pitbull): the genre-LANE
    // filter in maybeLoadMoreQueuePages used to re-read whatever song was CURRENTLY playing at each
    // pagination step instead of the song the user actually chose. An unknown-genre pick always passes the
    // lane filter (by design, to avoid cold-start collapse) — so once one drifted through, the "current song"
    // reference drifted with it, and the NEXT filter pass enforced the drifted lane instead of the original
    // one: a cumulative random walk away from what the user started. Pinning the reference to the anchor
    // (same philosophy as [radioAnchorId] itself, owner directive 2026-09-13) stops that walk.
    @Volatile internal var radioAnchorMetadata: iad1tya.echo.music.models.MediaMetadata? = null
    // Entropy source for the infinite-queue seed variety (2026-09-04): a single Random shared by
    // the seed shuffles — no per-frame work, consulted only at seed time.
    internal val randomSeedSource = kotlin.random.Random(System.currentTimeMillis())
    // Owner 2026-10-04 — the collection tracks already used as PATTERN seeds (tryContextRadio), so each
    // re-seed of the same collection opens new YouTube mixes instead of re-fetching the ones whose songs
    // the no-repeat memory already burned. Tied to the identity of [radioSeedPool]: a new collection (any
    // site that reassigns the pool) starts a fresh history without needing its own reset line.
    // Row 1462: in the order spent (a seed spent again moves to the end), so a re-seed can rotate to the one spent longest ago.
    internal val contextSeedHistory = LinkedHashSet<String>()
    // The queue being restored at boot, until the player-STATE restore has applied its saved index and
    // shuffle to it (see the wait in onCreate). Main-thread only.
    private var pendingRestoreQueue: iad1tya.echo.music.playback.queues.Queue? = null
    // Registry 810 (owner H4): true once the boot-time player-STATE restore (saved index, position, shuffle) has run, or
    // was not needed. «Seguir escuchando» waits for it so its play lands on the real song, not the queue file's index.
    val playerStateRestoreDone = MutableStateFlow(false)
    internal var contextSeedHistoryPool: List<iad1tya.echo.music.models.MediaMetadata>? = null
    // Row 1415 — the queue [contextSeedHistory] belongs to: a one-song queue's pool is the shared empty list, so identity alone never resets it.
    internal var contextSeedHistoryGeneration = -1

    // Row 344 — the language of the collection in [radioSeedPool] (TitleLanguage over its titles), computed once
    // per pool identity: a few hundred short strings, CPU only, at re-seed time.
    // Row 345b — the title of the collection in [radioSeedPool] (playlist/album name), set with the pool.
    @Volatile internal var radioSeedTitle: String? = null
    @Volatile private var collectionLanguagePool: List<iad1tya.echo.music.models.MediaMetadata>? = null
    @Volatile private var collectionLanguageValue: String? = null

    internal fun collectionLanguage(): String? {
        val pool = radioSeedPool
        if (collectionLanguagePool !== pool) {
            collectionLanguageValue = iad1tya.echo.music.reco.CollectionContinuation.dominantLanguage(
                pool.map { mm -> listOfNotNull(mm.title, mm.album?.title).joinToString(" ") },
            )
            collectionLanguagePool = pool
        }
        return collectionLanguageValue
    }

    // Genre-aware continuation — the CONTEXT PROFILE of the finite collection in [radioSeedPool] (its
    // artists + real genre mix + weak language hint). Built LAZILY (off the player thread, runCatching)
    // on the FIRST startRadioSeamlessly for a context, then reused by every re-seed. Null (pure radio /
    // build failed / not built yet) or inactive (below minimum genre signal) → every consumer no-ops and
    // behavior is byte-identical to today. Cleared at the SAME site radioSeedPool is reassigned.
    @Volatile internal var contextProfile: iad1tya.echo.music.reco.ContextProfile.Profile? = null
    // True while the radio continuation should steer toward [contextProfile]: set by the context/last-song
    // seed sources (tryContextRadio/tryRadio/tryRelated), cleared by an explicit user steer — a mood
    // (tryMood) or an autoplay chip (selectAutoplayChip) must always win over the finished context.
    @Volatile internal var contextSteerActive = false

    // Fila 354 — state of the exact-style gate (ExactStyleGate.kt): the chip-steer stand-down and the
    // style search's page cursor.
    internal val exactStyle = ExactStyleState { queueGeneration }
    // Row 1676: what ListenLearning.kt remembers between song changes (the chains the user makes).
    internal val listenLearning = ListenLearningState()
    private var musicRequestFillJob: Job? = null

    /**
     * How many items of the CURRENT timeline came from the user's own list (the playlist/album/library
     * selection he started) instead of from the infinite radio: timeline indices `[0, listQueueSize)`
     * are HIS LIST, `[listQueueSize, mediaItemCount)` were appended by the radio.
     *
     * This is the very number [applyShuffleOrder]'s "playlist first" branch has always partitioned on
     * ([originalQueueSize] below). It is merely PUBLISHED here so the queue UI can show the boundary the
     * engine already acts on — the distinction existed and had never been surfaced. Nothing reads this
     * flow to make a playback decision, and [originalQueueSize] keeps its exact previous meaning: it is
     * now backed by the flow so every existing read/write goes through one storage and the two values
     * can never drift.
     */
    private val _listQueueSize = MutableStateFlow(0)
    val listQueueSize: kotlinx.coroutines.flow.StateFlow<Int> = _listQueueSize.asStateFlow()

    private var originalQueueSize: Int
        get() = _listQueueSize.value
        set(value) { _listQueueSize.value = value }
    // B5 — anti-repeat shuffle memory: media IDs already played in the current shuffle session. While
    // shuffling, not-yet-played songs are ordered ahead of these, so nothing repeats until the whole pool is
    // exhausted (then it auto-resets for a new cycle). Reset whenever shuffle is (re)enabled.
    internal val shufflePlayedIds = LinkedHashSet<String>()
    // ARTIST SPACING across re-applies: the normalized primary artists of the last few songs actually
    // PLAYED this shuffle session, OLDEST first. applyShuffleOrder rebuilds the entire order from scratch
    // on every mutation — a radio append, the DB seed landing, a manual jump — which with crossfade ON is
    // roughly once per song, and the spacing pass used to start each rebuild with an EMPTY history. The
    // song it put right after the current one was therefore chosen with no knowledge of what had just been
    // heard, so an artist could legitimately land at slots 1, 4, 7… of successive rebuilds and the owner
    // heard "bastante seguido el mismo artista". Capped at the largest gap spacing will ever ask for.
    // Main-thread only (same thread as applyShuffleOrder and both recording sites).
    private val recentShuffleArtists = ArrayDeque<String>()
    // Enhanced Shuffle: the persistent context id of the CURRENT queue (e.g. "PL:<id>", "LIBRARY"), or null
    // when the queue has no enhanced memory (raw YT radio, album/artist, etc.) → classic in-memory shuffle.
    // Set in playQueue from the ListQueue's contextId (carried across restart via PersistQueue.contextId).
    @Volatile internal var shuffleContextId: String? = null
    /** Continue-shuffle seed from the screen; consumed once in [applyPendingSeedPlayedIds]. */
    @Volatile private var pendingSeedPlayedIds: Set<String> = emptySet()

    /**
     * Songs of the live queue the user has heard at some point (the screen's ✓: this list's memory ∪ any
     * lifetime play). ORDERING ONLY — they play after the never-heard songs of the lap — and deliberately
     * NOT part of [shufflePlayedIds], which decides when the lap is FINISHED.
     *
     * Owner 2026-10-05 (2.0.64-beta1, «Aleatorio mejorado» recién encendido): *"en aleatorio en tus Me
     * gusta me salieron canciones que no estaban marcadas con el corazón"*. The Continue seed used to go
     * straight into [shufflePlayedIds] (and into the persistent memory). In a liked list nearly every song
     * has been heard at some point — that is WHY it is liked — so the lap counted as all-but-finished
     * before it began: after the handful of never-heard songs, the exhaustion handoff detached the list and
     * the infinite radio (songs that are NOT his likes) took over. A lap now finishes only when this list's
     * own songs have actually sounded in it. Cleared with every new queue (playQueue).
     */
    private val shuffleHeardBeforeIds = HashSet<String>()

    /**
     * One activation must NOT seed itself from the persistent memory: the user asked for a fresh lap
     * and the DELETE that clears it is still in flight. Consumed by the next [beginShuffleSession].
     */
    @Volatile private var suppressEnhancedSeedOnce: Boolean = false

    /**
     * COVERAGE — how many items the CURRENT CONTEXT actually loaded, and WHICH context that number
     * describes. This is the proof that "everything on the timeline is played" really means "the LIST
     * finished", instead of "the user trimmed the queue down to songs he already heard".
     *
     * It used to be read off [radioSeedPool], and that was a real defect: two unrelated facts shared one
     * field. [radioSeedPool] is a RADIO SEED sample — written ONLY by playQueue, empty for a YouTubeQueue,
     * and built with `mapNotNull { it.metadata }` so it can even be SHORTER than the list. Queues adopted
     * from an external controller ([adoptExternalQueue]: Android Auto, a watch, an assistant) never go
     * through playQueue, so on a fresh process the pool was still `emptyList()` and the coverage guard
     * silently vanished for the whole car session; worse, a leftover pool from a previous in-app queue
     * (a 4-track EP, an 80-song playlist) was compared against a completely different list.
     *
     * Keyed by context id ON PURPOSE: a size that describes another context is NOT coverage, it is noise,
     * so [EnhancedShuffleCycle.coverageOf] reports UNKNOWN for it. UNKNOWN deliberately means "judge by
     * the timeline alone" (today's behaviour when the pool was empty) and NOT "report not-exhausted":
     * this same reading also drives the handoff to the infinite radio, so a permanent "not exhausted"
     * would make every external queue unable to finish and leave it re-shuffling what was already heard.
     */
    @Volatile private var contextCoverageId: String? = null
    @Volatile private var contextCoverageSize: Int = 0

    /** «Mezcla inteligente»: what keeps [contextCoverageSize] in step with the suggestions added to the list ([watchSmartMixCoverage]). */
    private var smartMixCoverageJob: Job? = null

    /**
     * When [adoptExternalQueue] armed a coverage fill, so [onTimelineChanged] — the first instant the
     * external items ARE the timeline — can measure the context, and only then. Zeroed once consumed (or
     * once expired) so an in-app queue landing later can never be measured into the external context.
     */
    @Volatile private var externalCoverageArmedAt = 0L

    /**
     * Contexts that completed a full no-repeat lap in THIS process. Advisory only — the authoritative
     * "this list is finished" is re-derived from the persistent memory at re-activation time (see
     * [seedEnhancedShuffleFromDb]), which is what makes it survive the process death that MIUI inflicts
     * nightly. Used to keep the cycle counter honest (one bump per completion) and to make the NO_REPEAT
     * trace say whether the list was already finished when a song started.
     */
    private val completedShuffleContexts = LinkedHashSet<String>()

    /** Records a completed lap, bounded so a long session can't grow this set without limit. */
    private fun rememberCompletedContext(contextId: String): Boolean {
        val isNew = completedShuffleContexts.add(contextId)
        while (completedShuffleContexts.size > 32) {
            val it = completedShuffleContexts.iterator()
            if (it.hasNext()) { it.next(); it.remove() } else break
        }
        return isNew
    }

    /**
     * True while the app itself is turning shuffle on for a RESTORED queue. The owner's rule is that the
     * per-list memory resets only when HE re-activates shuffle on a finished list; a process that died
     * overnight and came back restoring its queue is not him re-activating anything.
     * media3 delivers listener events synchronously inside the assignment (same contract
     * [suppressShuffleModePersist] relies on), so a try/finally around the assignment is enough.
     */
    @Volatile private var suppressShuffleActivationReset = false

    /**
     * Armed while a playQueue is between "the player's timeline was replaced" and "the new context was
     * adopted". During that window media3's synchronous PLAYLIST_CHANGED transition would otherwise file
     * the NEW list's opener into the PREVIOUS list's memory — poisoning a list the user is not even
     * listening to. The opener is recorded explicitly at the adoption site instead.
     *
     * A TIMESTAMP, not a boolean, on purpose: playQueue has several early returns and its coroutine can be
     * abandoned on an offline fetch, so a plain flag could stay armed forever and silently disable ALL
     * transition-path recording for the rest of the process. This one expires on its own.
     */
    @Volatile private var contextAdoptionPendingAt = 0L
    // Enhanced Shuffle: ALL persistent-memory writes (per-song inserts, cursor updates, cycle-complete
    // clears) go through this single-lane dispatcher so LAUNCH order == COMMIT order. Otherwise the
    // fire-and-forget per-song insert and the cycle-complete DELETE — both scheduled from the same
    // onMediaItemTransition — could interleave, letting a just-cleared context re-gain a stale row.
    // limitedParallelism(1) serialises onto the IO pool without a dedicated leaked thread.
    internal val enhancedShuffleWriteDispatcher = Dispatchers.IO.limitedParallelism(1)
    /** Recently-played media ids (bounded, most-recent last) so autoplay/radio don't resurface a song you
     *  JUST heard. A soft demotion (not a hard drop) — see [orderedByTaste] — so it can never dead-end the queue. */
    private val recentRadioIds = LinkedHashSet<String>()
    /** NO-REPEAT — SESSION-WIDE played/queued media ids. Every song we've PLAYED or APPENDED to the infinite
     *  queue this session lands here (large bounded LRU, ~4000, thread-safe). Unlike [recentRadioIds] (last ~120)
     *  it spans the WHOLE session, so the radio pagination (Path A) and the re-seed / [orderedByTaste] paths can
     *  HARD-DROP anything already heard/queued — the infinite queue never repeats a song. */
    private val noRepeatVersion = java.util.concurrent.atomic.AtomicInteger(0)
    /** Ids the infinite queue appended this session (bounded), so a listen can be told apart from a song the user chose. */
    internal val queueAddedIds: MutableSet<String> = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : java.util.LinkedHashMap<String, Boolean>(4096, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 4000
            }
        )
    )
    /**
     * The queue context each recent song STARTED in and whether the infinite queue had added it: by the time
     * its listen is recorded a new queue may already be set.
     */
    internal val playStartContexts: MutableMap<String, Pair<String?, Boolean>> = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, Pair<String?, Boolean>>(16, 0.75f, false) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String?, Boolean>>?): Boolean = size > 16
        }
    )
    internal val sessionPlayedIds: MutableSet<String> = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : java.util.LinkedHashMap<String, Boolean>(4096, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 4000
                override fun put(key: String, value: Boolean): Boolean? =
                    super.put(key, value).also { if (it == null) noRepeatVersion.incrementAndGet() }
            }
        )
    )
    /** Ronda 10 (dueño): "que no vaya a poner ninguna repetida y ninguna con el mismo nombre" — [sessionPlayedIds]
     *  only hard-drops an EXACT id match, so a different upload of the same song (different mediaId, same
     *  title+artist — "Official Video" vs "Lyrics" vs "Audio") slipped through. Same bounded LRU shape,
     *  keyed by [iad1tya.echo.music.playlistimport.AiPlaylistGenerator.dedupKey] (title normalized +
     *  primary artist), the exact function already proven for this in "pedir música" (ronda 9). */
    internal val sessionPlayedDedupKeys: MutableSet<String> = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : java.util.LinkedHashMap<String, Boolean>(4096, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 4000
                override fun put(key: String, value: Boolean): Boolean? =
                    super.put(key, value).also { if (it == null) noRepeatVersion.incrementAndGet() }
            }
        )
    )
    /** Owner 2026-12-08: what was actually played or skipped this session, apart from [sessionPlayedIds] — a long list the user
     *  starts fills that one's 4000 slots at once and pushed out the songs heard before it. */
    internal val sessionHeardIds: MutableSet<String> = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : java.util.LinkedHashMap<String, Boolean>(4096, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 4000
                override fun put(key: String, value: Boolean): Boolean? =
                    super.put(key, value).also { if (it == null) noRepeatVersion.incrementAndGet() }
            }
        )
    )
    internal val sessionHeardDedupKeys: MutableSet<String> = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(
            object : java.util.LinkedHashMap<String, Boolean>(4096, 0.75f, false) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 4000
                override fun put(key: String, value: Boolean): Boolean? =
                    super.put(key, value).also { if (it == null) noRepeatVersion.incrementAndGet() }
            }
        )
    )
    internal fun inSessionMemory(id: String?): Boolean = id != null && (id in sessionPlayedIds || id in sessionHeardIds)
    internal fun inSessionKeys(key: String?): Boolean = key != null && (key in sessionPlayedDedupKeys || key in sessionHeardDedupKeys)
    internal fun MediaItem.dedupKeyOrNull(): String? {
        val md = metadata ?: return null
        return NoRepeatKey.queueOf(md.title, md.artists.firstOrNull()?.name)
    }
    /** Row 1220: a live / remix version's own key ([NoRepeatKey.versionOrNull]); recorded beside [dedupKeyOrNull] in EVERY mode. */
    internal fun MediaItem.versionKeyOrNull(): String? {
        val md = metadata ?: return null
        return NoRepeatKey.versionOrNull(md.title, md.artists.firstOrNull()?.name)
    }
    /**
     * Row 1220 (owner 2026-12-14, «Solo en Descubrir»): the key a smart-queue candidate is compared with. Only in «Descubrir» a
     * live / remix version of a heard song is its own song; the same video id is still caught by id everywhere.
     */
    internal fun MediaItem.noRepeatLookupKey(versionsApart: Boolean = queueFocusHint == SmartQueueFocus.DISCOVER): String? =
        (if (versionsApart) versionKeyOrNull() else null) ?: dedupKeyOrNull()
    /** Row 1220: a heard live / remix version is remembered as itself too, so «Descubrir» still never repeats IT. */
    private fun rememberHeardVersion(md: iad1tya.echo.music.models.MediaMetadata?) {
        val key = md?.let { NoRepeatKey.versionOrNull(it.title, it.artists.firstOrNull()?.name) } ?: return
        sessionPlayedDedupKeys.add(key)
        sessionHeardDedupKeys.add(key)
    }
    @Volatile private var persistedNoRepeatIds: Set<String> = emptySet()
    @Volatile private var persistedNoRepeatKeys: Set<String> = emptySet()
    // Owner 2026-12-18 («que guarde fechas»): when each saved entry was heard (NoRepeatMemory); only the last 90 days block.
    @Volatile private var persistedNoRepeatIdsAt: Map<String, Long> = emptyMap()
    @Volatile private var persistedNoRepeatKeysAt: Map<String, Long> = emptyMap()
    private val noRepeatSeenAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile private var persistedNoRepeatReady = false
    private fun noRepeatSnapshot(stored: Map<String, Long>, session: MutableSet<String>, heard: MutableSet<String>, now: Long): Pair<ArrayList<String>, ArrayList<Long>> =
        // Heard last, moved to the end, so the cut to the newest entries keeps them.
        NoRepeatMemory.snapshot(
            stored = stored,
            session = synchronized(session) { ArrayList(session) },
            heard = synchronized(heard) { ArrayList(heard) },
            seenAt = { noRepeatSeenAt.getOrPut(it) { now } },
            limit = PERSISTED_NO_REPEAT_LIMIT,
        )
    /** Guest mode: the saved queue, player state and no-repeat memory are the profile's own (GuestProfile). */
    private val profileFilesDir: java.io.File get() = iad1tya.echo.music.utils.GuestProfile.dir(filesDir)

    private fun loadPersistedNoRepeat() {
        val file = profileFilesDir.resolve(PERSISTENT_NO_REPEAT_FILE)
        if (!file.exists()) {
            persistedNoRepeatReady = true
            return
        }
        runCatching {
            file.inputStream().use { fis -> ObjectInputStream(fis).use { it.readObject() as List<*> } }
        }.onSuccess { stored ->
            // Index 2 / 3: the dates (owner 2026-12-18); a file saved before them loads with every entry dated now.
            val now = System.currentTimeMillis()
            persistedNoRepeatIdsAt = NoRepeatMemory.load(stored.getOrNull(0), stored.getOrNull(2), now)
            persistedNoRepeatKeysAt = NoRepeatMemory.load(stored.getOrNull(1), stored.getOrNull(3), now)
            persistedNoRepeatIds = persistedNoRepeatIdsAt.keys
            persistedNoRepeatKeys = persistedNoRepeatKeysAt.keys
        }.onFailure {
            Timber.tag(TAG).w("NO_REPEAT memory unreadable, starting empty: %s", privacySafeSummary(it))
            runCatching { file.delete() }
        }
        persistedNoRepeatReady = true
    }
    @Volatile private var noRepeatSavedVersion = 0
    private fun saveNoRepeatMemory(synchronous: Boolean = false) {
        if (!persistedNoRepeatReady) return
        val version = noRepeatVersion.get()
        if (version == noRepeatSavedVersion) return
        val write: () -> Unit = {
            runCatching {
                synchronized(persistFileWriteLock) {
                    val current = noRepeatVersion.get()
                    if (current == noRepeatSavedVersion) return@synchronized
                    val now = System.currentTimeMillis()
                    val (ids, idsAt) = noRepeatSnapshot(persistedNoRepeatIdsAt, sessionPlayedIds, sessionHeardIds, now)
                    val (keys, keysAt) = noRepeatSnapshot(persistedNoRepeatKeysAt, sessionPlayedDedupKeys, sessionHeardDedupKeys, now)
                    // Older builds read only indexes 0 and 1, so the dates go after them.
                    writePersistedFileAtomically(PERSISTENT_NO_REPEAT_FILE, arrayListOf<Any>(ids, keys, idsAt, keysAt))
                    if (noRepeatSeenAt.size > 4 * PERSISTED_NO_REPEAT_LIMIT) noRepeatSeenAt.keys.retainAll((ids + keys).toHashSet())
                    noRepeatSavedVersion = current
                }
            }.onFailure {
                Timber.tag(TAG).w("NO_REPEAT memory save failed: %s", privacySafeSummary(it))
            }
        }
        if (synchronous) write() else scope.launch(Dispatchers.IO) { write() }
    }
    private fun rememberQueuedItems(items: List<MediaItem>) {
        sessionPlayedIds.addAll(items.mapNotNull { it.mediaId.takeIf(String::isNotEmpty) })
        // Owner 2026-12-17 (car, 18,716 songs): the keys of this very list, already built off the main thread ([queuedItemKeys]).
        val prebuilt = precomputedQueuedKeys?.takeIf { it.first === items }?.second
        precomputedQueuedKeys = null
        if (prebuilt != null) {
            sessionPlayedDedupKeys.addAll(prebuilt)
        } else {
            sessionPlayedDedupKeys.addAll(items.mapNotNull { it.dedupKeyOrNull() })
            sessionPlayedDedupKeys.addAll(items.mapNotNull { it.versionKeyOrNull() }) // Row 1220
        }
        // Row 1218: what the user queues is his, never re-ranked by the smart queue.
        items.forEach { smartTailIds.remove(it.mediaId) }
        forgetQueueReasons(items.map { it.mediaId }) // Row 1681: and shows no reason
    }

    /** [rememberQueuedItems]'s two keys per song, for a caller to build off the main thread (pure: titles and artists only). */
    internal fun queuedItemKeys(items: List<MediaItem>): List<String> =
        items.mapNotNull { it.dedupKeyOrNull() } + items.mapNotNull { it.versionKeyOrNull() }

    /** The list [queuedItemKeys] was built for and its keys; read once by [rememberQueuedItems] for that same list only. */
    private var precomputedQueuedKeys: Pair<List<MediaItem>, List<String>>? = null

    /** Row 1218: [items] were appended by the smart queue to the current queue. Player thread. */
    internal fun rememberSmartTail(items: List<MediaItem>, keepOrder: Boolean = false) {
        if (smartTailGeneration != queueGeneration) {
            smartTailIds.clear()
            smartTailSettled.clear()
            skipReactPending.clear() // Row 1707
            skipDemotedIds.clear()
            smartTailGeneration = queueGeneration
        }
        if (queueReasonsGeneration != queueGeneration) {
            _queueReasons.value = emptyMap() // Row 1681
            queueReasonsGeneration = queueGeneration
        }
        items.forEach { if (it.mediaId.isNotEmpty()) smartTailIds[it.mediaId] = keepOrder }
        // Row 1722 (owner 2026-12-20, «medirlo todo»): what each smart batch finally added, Aura's and YouTube's, and how many of its
        // artists sounded a moment ago. Counts only.
        if (items.isNotEmpty()) {
            val aura = items.count { AuraOwnState.wasProposed(it.mediaId) }
            fun artistKey(mi: MediaItem?) =
                mi?.metadata?.artists?.firstOrNull()?.let { a -> a.id?.takeIf { it.isNotBlank() } ?: a.name.trim().lowercase().takeIf { it.isNotEmpty() } }
            // Review: the song playing now counts too — it is the likeliest repeat.
            val soon = QueueTrace.artistsSoon(items.map(::artistKey), artistKey(player.currentMediaItem))
            Timber.tag(TAG).i(
                "QUEUE_BATCH added=%d aura=%d yt=%d artistSoon=%d ahead=%d",
                items.size, aura, items.size - aura, soon, (player.mediaItemCount - player.currentMediaItemIndex - 1).coerceAtLeast(0),
            )
        }
        // Row 1681: each appended song takes the reason its batch was ordered with; past the cap, only songs still queued keep theirs.
        val reasons = items.mapNotNull { mi -> smartReasonPending.remove(mi.mediaId)?.let { mi.mediaId to it } }
        if (reasons.isNotEmpty()) {
            var next = _queueReasons.value + reasons
            if (next.size > QueueReason.CAP) {
                val live = (0 until player.mediaItemCount).mapNotNullTo(HashSet()) { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() }
                next = next.filterKeys { it in live }
            }
            _queueReasons.value = next
        }
        // Settled = its batch was ordered with the newest taste; one started before the change is re-ranked like the rest.
        items.forEach { mi ->
            val startedAt = smartOrderStartedAt.remove(mi.mediaId) ?: return@forEach
            if (tasteReactBaseline != null && startedAt > tasteChangedAt && mi.mediaId.isNotEmpty()) smartTailSettled.add(mi.mediaId)
        }
        if (smartTailIds.size > PERSISTED_NO_REPEAT_LIMIT) {
            val live = (0 until player.mediaItemCount).mapNotNullTo(HashSet()) { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() }
            smartTailIds.keys.retainAll(live)
        }
        // Row 1688 (second fresh review): flags go in only when their batch is appended, here on the player thread, so the trim below
        // can never remove the flags of a batch ordered but not yet appended.
        synchronized(smartLiftPending) {
            items.forEach { mi ->
                val batch = smartLiftPending.entries.reversed().firstOrNull { mi.mediaId in it.value } ?: return@forEach
                batch.value.remove(mi.mediaId)?.let { smartLiftFlags[mi.mediaId] = it }
                if (batch.value.isEmpty()) smartLiftPending.remove(batch.key)
            }
        }
        if (smartLiftFlags.size > PERSISTED_NO_REPEAT_LIMIT) {
            val live = (0 until player.mediaItemCount).mapNotNullTo(HashSet()) { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() }
            smartLiftFlags.keys.retainAll(live)
        }
    }

    /** Row 1218: a song the user dragged to a place is his now; the smart queue no longer moves it. */
    fun forgetSmartTail(mediaId: String?) {
        if (mediaId != null) smartTailIds.remove(mediaId)
    }

    /** Row 1681: songs the user queued himself show no reason. */
    private fun forgetQueueReasons(ids: List<String>) {
        val current = _queueReasons.value
        if (current.isEmpty() || ids.none { it in current }) return
        _queueReasons.value = current - ids.toSet()
    }
    private fun rememberRecentRadioId(id: String?, dedupKey: String? = null) {
        noteOfflineQueueTransition(id)
        if (id.isNullOrBlank()) return
        sessionPlayedIds.add(id) // NO-REPEAT: session-wide memory of everything actually played
        sessionHeardIds.add(id)
        if (!dedupKey.isNullOrBlank()) {
            sessionPlayedDedupKeys.add(dedupKey)
            sessionHeardDedupKeys.add(dedupKey)
        }
        synchronized(recentRadioIds) {
            recentRadioIds.remove(id) // move-to-most-recent
            recentRadioIds.add(id)
            while (recentRadioIds.size > 120) {
                val it = recentRadioIds.iterator()
                if (it.hasNext()) { it.next(); it.remove() } else break
            }
        }
    }
    // Ronda 10 (dueño: escuchando salsa, buscó y reprodujo una canción de Manny Montes vía "Pedir
    // música" — la cola SIGUIÓ con salsa después, y solo al pedirla de nuevo funcionó bien). Root
    // cause: playQueue() never cancelled an in-flight radio-seed coroutine (tryRadio/tryRelated/
    // tryMood/appendSeed) started for the PREVIOUS queue — appendSeed recomputes liveIndex from the
    // LIVE player at append time, with no check that the player still belongs to the seed it was
    // launched for. A stale seed from the old (salsa) radio resolving AFTER the new queue landed would
    // truncate the new queue's tail and append the old radio's songs onto it. Bumped once at the top
    // of every playQueue(); every seed captures it before its first suspend point and appendSeed
    // refuses to mutate the player if it no longer matches — the stale seed becomes a harmless no-op,
    // same as any other "produced nothing useful" outcome its callers already handle.
    @Volatile internal var queueGeneration = 0
    // B3 — guards against double-seeding a radio when a finite queue ends: true while a startRadioSeamlessly
    // fetch is in flight, so onMediaItemTransition can't fire a second (racing) radio fetch over the same end.
    @Volatile internal var radioSeedInFlight = false
    // Ronda 10 (dueño, sobre la 2.0.61-beta3: "cuando reproduzco una canción suelta... la cola no se
    // adapta... hasta que la reproduzco por segunda vez"). Root cause found AFTER queueGeneration
    // (fila #302/#304): [radioSeedInFlight] is a single flag shared by EVERY queue, with no notion of
    // WHICH queue's seed it is guarding. A stale seed job from the OLD queue still resolving (its own
    // network fetch simply hadn't returned yet) held this flag true through the ENTIRE window the user
    // was on the NEW song — so the new song's own legitimate startRadioSeamlessly() call hit the
    // `if (radioSeedInFlight) return` guard at the top and did NOTHING: no seed job even launched for
    // it, silently, no log, no fallback. The stale job's own generation check (already fixed) correctly
    // stopped it from OVERWRITING the new queue, but nothing stopped it from BLOCKING the new queue's
    // own attempt in the meantime — worse, its `invokeOnCompletion` cleared `resumeAfterSeed`/
    // `advanceIntoRadioRequested` unconditionally on completion, silently discarding a request the new
    // song's flow may have armed while it was blocked. This field ties the claim to the generation it
    // was claimed FOR: the entry guard only blocks a genuinely CURRENT-generation seed already running;
    // a stale one no longer blocks anything once a newer playQueue() has landed, and its own completion
    // handler no longer resets state a NEWER claim has since taken over.
    @Volatile internal var radioSeedInFlightGeneration = -1
    // Fila #311 (dueño, log 2026-09-27: Leo el Poeta → Ricardo Montaner siguió con la cola de Leo;
    // Geovanni Rios → Marcos Witt). The generation of the playQueue() whose OWN initial load
    // (queue.getInitialStatus()) is still in flight, or -1. A single-song tap lands on the timeline as
    // ONE preloaded item, which is "the last item with nothing after it" — so the PLAYLIST_CHANGED
    // transition (and scheduleCrossfade) fired startRadioSeamlessly() at once, in the SAME generation,
    // racing the queue's own fetch. That seed ran with the continuation state of the PREVIOUS queue
    // (radioAnchorId/radioSeedPool are only reassigned after the fetch), so tryRadio seeded from the
    // previous song's radio, and its appendSeed either truncated the new song's own list or was
    // followed by it. While this matches [queueGeneration], startRadioSeamlessly() defers: the queue
    // that is loading IS this song's continuation, and a seed is only needed if it comes back without
    // one — decided by [seedAfterInitialLoad] once the load settles.
    @Volatile internal var initialLoadPendingGeneration = -1
    @Volatile private var heardFilterEmptiedGeneration = -1
    // Row 655: the queue generation that already told the user the smart queue found nothing new (one notice per queue).
    @Volatile internal var smartQueueEndNoticeGeneration = -1
    // The last continuation that found nothing although its sources answered: the crossfade's early seed does not launch the
    // whole cascade again at every pause or seek on that same last song (rule 7). In memory only; see [EmptySeedMemory].
    @Volatile internal var emptySeedMemory: EmptySeedMemory? = null
    // True when a radio seed was started from the STATE_ENDED safety net (the queue truly ended): once the
    // seed appends items, advance+play into them so predictive infinite playback resumes with no manual action.
    @Volatile internal var resumeAfterSeed = false
    // Manual Next on the last finite-queue track while it is STILL PLAYING: [resumeAfterSeed] alone only
    // advances when `!player.isPlaying` (the STATE_ENDED path). This flag forces the seek into the freshly
    // appended radio even though the last album/playlist song has not finished yet.
    @Volatile internal var advanceIntoRadioRequested = false

    /** Row 503: the queue generation whose continuation was already primed one song early (once per queue). */
    @Volatile internal var earlyPrimedGeneration = -1

    /** True while [startRadioSeamlessly] is fetching/appending — used by PlayerConnection for manual Next. */
    val isRadioSeedInFlight: Boolean get() = radioSeedInFlight

    /**
     * Arm the post-seed seek used by manual Next at the end of a finite queue. Safe to call while a B3
     * head-start seed is already running — does not launch a second seed by itself.
     */
    fun requestAdvanceIntoRadio() {
        resumeAfterSeed = true
        advanceIntoRadioRequested = true
    }
    // Idempotent watchdog armed by STATE_ENDED when a head-start (B3) seed was ALREADY in flight (so we skipped
    // launching a second one): if that in-flight seed settles with nothing appended, it clears the flags and the
    // player would dead-end. Once the seed settles, this re-checks and kicks a fresh seed if we're still stopped
    // at a true end-of-queue. Single-shot, cancelled on the next STATE_READY, so it can never stack or loop.
    private var radioResumeWatchdogJob: Job? = null

    private var consecutivePlaybackErr = 0
    internal var retryJob: Job? = null
    private var retryCount = 0
    private var silenceSkipJob: Job? = null

    // ConcurrentHashMap: structurally mutated from the ExoPlayer loader thread (ResolvingDataSource resolver),
    // the Main thread (quality collector / refetchCurrentInOpus) and an IO coroutine (preloadUpcomingItems).
    /**
     * A resolved stream URL. The quality rides in the VALUE, never in the key: #28's per-mediaId lookup shape
     * stays intact (keying it would also force a parse on read, and a YouTube videoId is base64url — ~16%
     * contain '_', so any '_'-delimited scheme mis-parses).
     *
     * [delivered] and [requested] are DIFFERENT questions and must not share a field:
     *  - [delivered] = what actually came back. This is what the container guard compares against `dbFormat`,
     *    so it MUST be derived from the response with the guard's own predicate. Fallback is routine
     *    (LOSSLESS -> Qobuz fails -> Saavn fails -> Opus), so it often differs from what we asked for.
     *  - [requested] = what we asked for. The ONLY thing that can tell a cold start "the user changed quality
     *    while the service was dead, so this entry is stale". Comparing [delivered] to the global instead would
     *    throw away every legitimate fallback entry on every restart — i.e. #28's slow first play.
     *
     * null = UNKNOWN (an entry restored from a blob written before that field existed). Readers must then fall
     * back to the global audioQuality and never treat it as a pin.
     */
    internal data class CachedStream(
        val url: String,
        val expiresAt: Long,
        val delivered: iad1tya.echo.music.constants.AudioQuality? = null,
        val requested: iad1tya.echo.music.constants.AudioQuality? = null,
        // Registry 811 (owner H6b): the per-network tier this URL was resolved at (PlaybackData.networkSaver).
        // null = written without one; NetworkStreamQuality.reusable then keeps the old behaviour (always reusable).
        val networkSaver: Boolean? = null,
        // Row 1452: the link is the extractor's (PlaybackData.fromNewPipe). null = unknown (restored from disk): a refusal of it
        // is then taken as the extractor's, as before this field.
        val fromNewPipe: Boolean? = null,
        // Row 1541: the network the link was asked on (PlaybackData.networkEpoch). null = unknown (restored from disk): a refusal
        // of it then marks no client, since it may only be the IP that changed.
        val networkEpoch: Long? = null,
    )

    internal val songUrlCache = java.util.concurrent.ConcurrentHashMap<String, CachedStream>()

    /** Row 1572: per song, the client whose fresh link was last refused and when (elapsedRealtime). */
    private val freshLinkRefusals = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    // The itag (and when) of a link the load policy just dropped as refused: the load retried in place keeps its
    // extractor, so the resolver must hand it the same file or fail the retry (see StreamLoadErrorPolicy).
    internal val deadLinkItags = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    // Owner 2026-12-15 (his log: a video's merged AUDIO link was refused again and again while the video ladder walked
    // seven video formats): when the audio client last saw a refused link, so that refusal is not taken for a video one.
    @Volatile internal var lastAudioRefusalAtMs = 0L

    /** Ids already given one look for the same song under another link (SameSongTwin), so it is tried once per id. */
    internal val sameSongTwinTried: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /** The twin found for a dead id this session: a later tap on that id plays it at once, with no new search. */
    internal val sameSongTwins = java.util.concurrent.ConcurrentHashMap<String, com.music.innertube.models.SongItem>()
    /** Row 1651: the twin's id kept across restarts (ids only), so a known dead id does not search again after a start. */
    internal val sameSongTwinMemory by lazy { SameSongTwinMemory(profileFilesDir.resolve(SameSongTwinMemory.FILE_NAME)) }

    // REFRESH-AHEAD guard: at most ONE background URL renewal per mediaId at a time (see
    // refreshUrlIfNearExpiry). ConcurrentHashMap-backed so the loader thread and the IO coroutine
    // can race on it safely.
    internal val urlRefreshInFlight =
        java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** Reads an [iad1tya.echo.music.constants.AudioQuality] name out of a blob entry; absent/unparsable -> null (UNKNOWN). */
    internal fun org.json.JSONObject.parseQuality(field: String): iad1tya.echo.music.constants.AudioQuality? =
        optString(field, "").takeIf { it.isNotEmpty() }?.let { name ->
            iad1tya.echo.music.constants.AudioQuality.entries.find { it.name == name }
        }

    // FIX A (#27 phantom playback): true after a PERSISTENT-QUEUE RESTORE left the player IDLE with the
    // restored items + saved seek set but deliberately NOT prepared, so an external media-button PLAY (BT /
    // headset / car AVRCP / widget) at process start can't cold-start the queue. Cleared the moment the
    // player is genuinely prepared (leaves STATE_IDLE) — see onPlaybackStateChanged. Only the RESTORE path
    // defers prepare; a normal user-initiated playQueue still prepares+plays exactly as before.
    // #27 PHANTOM PLAYBACK: true while a queue was RESTORED this process and the user hasn't genuinely engaged
    // yet. While true, MediaLibrarySessionCallback.onPlayerCommandRequest VETOES external COMMAND_PLAY_PAUSE
    // (BT/AVRCP/watch/Android-Auto/notification), so a cold-restored, never-touched queue (restored prepared-
    // but-paused → media3's Util.handlePlayButtonAction would prepare()+play() it on any external PLAY) can't
    // cold-start on its own. Direct in-app player calls (PlayerConnection → service.player) bypass the session
    // callback entirely and are UNAFFECTED. Read by the callback; only mutated inside MusicService.
    @Volatile
    internal var awaitingFirstUserPlay: Boolean = false
        private set

    // Registry 422 (owner 2026-10-18, second report of 241): the last pause was the USER's own, so nothing but the user
    // may resume it. Set in onPlayWhenReadyChanged; cleared the moment playback starts. Read by the session callback.
    @Volatile
    internal var deliberatePause: Boolean = false
        private set

    // Registry 816: the last pause was the service giving up on playback by itself (error stop, end of an error-skip chain, a
    // foreground start the system refused), not the user. Set right BEFORE that pause, so every listener sees it whatever its
    // order; cleared the moment playback starts. Read by Listen Together: such a pause does not keep a guest out of the room.
    @Volatile
    internal var pausedByPlaybackFailure: Boolean = false
        private set
    /** Owner 2026-12-17: [giveUpUnresolvableSong] already said «no disponible», so [skipOnError] does not say it twice. */
    internal var songUnavailableNoticeShown = false

    // Registry 821: that failure pause was the system refusing the foreground start. Set and cleared with pausedByPlaybackFailure.
    // Read by Listen Together: the room never re-plays such a guest by itself, only the user or the room's next command does.
    @Volatile
    internal var pausedByForegroundRefusal: Boolean = false
        private set

    /** When a playback route (Bluetooth / car / dock) last appeared — the window in which a foreign PLAY is an echo. */
    @Volatile
    internal var lastRouteConnectedAtMs: Long = 0L
        private set
    // #27: once the user has foregrounded the app this process, a LATE async restore must NOT re-arm the veto
    // (that race could leave the notification/BT play inert while the app is open). Monotonic; never reset.
    @Volatile private var userHasForegroundedThisProcess = false

    // FIX B1 (#28.1): LRU cap for the persisted mirror of songUrlCache. The blob is a tiny JSON map written
    // to DataStore on a resolve and read once on cold start — no polling, negligible battery cost.
    internal val SONG_URL_CACHE_PERSIST_MAX = 300

    // Plan C1 phase 3 (row 352): stream resolution + URL cache (createDataSourceFactory, expiry/refresh,
    // persisted URL cache, getStreamUrl, clearSongCache) live in StreamResolution.kt, unchanged.





    // synchronizedSet: same multi-thread mutation profile as songUrlCache (loader thread + Main + IO).
    internal val bypassCacheForQualityChange = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // Set by refetchCurrentInOpus(): pins THIS track to the Opus (WebM/Opus) audio format on its next
    // (re)fetch, overriding both the global AudioQuality and the currently-playing "locked quality" (which
    // otherwise pins to the DB format's container). Cleared once a different track becomes current.
    @Volatile internal var forceOpusForMediaId: String? = null

    // The one entry the quality collector keeps alive when the user changes quality mid-song: it is the
    // container lock for THAT track only (swapping its container under the decoder mid-stream would break it).
    // Tracked so it can be dropped once a different track is current — otherwise it stays pinned to the OLD
    // quality for the rest of the session (the URL TTL is ~5h), and a replay silently re-pins to it, which is
    // the very bug the quality fix exists to kill.
    @Volatile internal var qualityPinnedMediaId: String? = null

    /**
     * Drop the quality-change survivor because a FRESH prepare is starting: the pin protects an IN-FLIGHT
     * stream, so once nothing is in flight it has nothing left to guard and would only re-pin the track to the
     * old quality. Keying it on the track id alone would miss exactly the A/B a user does after changing the
     * quality — re-selecting the SAME song, which media3 re-prepares from scratch.
     */
    private fun dropQualityPin() {
        qualityPinnedMediaId?.let { pinned ->
            songUrlCache.remove(pinned)
            qualityPinnedMediaId = null
            persistSongUrlCache()
        }
    }

    // Video mode is INTEGRATED into the main player (one engine). videoMode = sticky on/off intent;
    // videoUrl = resolved muxed URL of the current video track (null while resolving → UI spinner).
    // videoModeMediaId = the track whose source is currently the video stream; videoModeOriginalUri
    // restores that track to its normal audio source.
    val playbackState = PlaybackStateManager()

    // RONDA 3 FASE B paso 3: the stateful video-mode collaborator. Owns the video state below that
    // used to live here (tracked items, muxed flags, swap generation, stuck recovery, prefetch
    // budget) and the toggle/enter/apply/swap/exit orchestration. The dual-player instant-swap
    // publish, the media-source factory and the swap-perf instrumentation stay in this service and
    // read the coordinator's state directly.
    internal val videoCoordinator = VideoModeCoordinator(this)

    internal var videoModeMediaId: String?
        get() = playbackState.videoModeMediaId
        set(value) { playbackState.videoModeMediaId = value }

    internal var videoModeOriginalUri: String?
        get() = playbackState.videoModeOriginalUri
        set(value) { playbackState.videoModeOriginalUri = value }

    internal var videoModeIsMuxedPodcast: Boolean
        get() = playbackState.videoModeIsMuxedPodcast
        set(value) { playbackState.videoModeIsMuxedPodcast = value }

    // ÚLTIMO FALLO DE VIDEO, para que el ECO no se disfrace de audio corrupto.
    //
    // Un `MergingMediaSource` (video-only + audio) reporta el mismo 3003 DOS veces, con ~200 ms entre
    // medias. El primero se reconocía como fallo de video y limpiaba `_videoMode`/`videoModeMediaId`/
    // `videoModeItems` — y el segundo, ya sin ese estado, entraba por la rama de CONTENEDOR CORRUPTO y
    // ejecutaba `performAggressiveCacheClear` sobre los bytes BUENOS del audio, encadenando 2000 →
    // reintentos → canción saltada (registro del dueño 2026-09-16, 20:29:27–38, `f6f0dqs4Ax4`; el
    // `io_unspecified (2000)` que él ve en pantalla es el último eslabón, no la causa).
    // La ventana la decide [VideoFormatFallback.stillVideoFailure].
    @Volatile
    private var lastVideoFailureId: String? = null

    @Volatile
    private var lastVideoFailureAtMs: Long = 0L

    /**
     * Owner 2026-10-20: video mode entered by the automatic «song audio refused» fallback must not pop the full
     * player open (MainActivity's `videoModeOn` effect) — the user did not tap Video. Valid for a few seconds only,
     * so a stale flag can never swallow a later, genuine expansion. Read once by [consumeSilentVideoEntry].
     */
    @Volatile private var silentVideoEntryUntilMs = 0L
    internal var silentVideoEntry: Boolean
        get() = System.currentTimeMillis() <= silentVideoEntryUntilMs
        set(value) { silentVideoEntryUntilMs = if (value) System.currentTimeMillis() + 5_000L else 0L }

    /** True once if the video mode that just turned on was the automatic fallback (then clears itself). */
    internal fun consumeSilentVideoEntry(): Boolean {
        val silent = silentVideoEntry
        silentVideoEntry = false
        return silent
    }

    internal var userHasUsedVideo: Boolean
        get() = playbackState.userHasUsedVideo
        set(value) { playbackState.userHasUsedVideo = value }

    internal var userExplicitlyExitedVideo: Boolean
        get() = playbackState.userExplicitlyExitedVideo
        set(value) { playbackState.userExplicitlyExitedVideo = value }

    // PLAYER-EXPANDED SIGNAL — mirrored from the UI (PlayerConnection.setPlayerSheetExpanded), same
    // pattern as userHasUsedVideo. Used ONLY to gate speculative, user-visible-moment work (the video
    // connection warm-up below); never read by any playback/audio path.
    internal val playerSheetExpanded: Boolean
        get() = playbackState.playerSheetExpanded

    /** UI → service: the full-screen player sheet was expanded/collapsed. Expanding is the natural
     *  "the user may toggle video next" moment, so it also kicks the bounded connection warm-up. */
    fun setPlayerSheetExpanded(expanded: Boolean) {
        playbackState.playerSheetExpanded = expanded
        if (expanded) {
            maybeWarmVideoConnection()
            // The URL itself: until now it was only ever resolved at the track transition, so a skipped attempt
            // (audio busy) was never retried and the first toggle paid a cold resolve. Opening the player is the
            // moment the toggle becomes plausible — self-gated, fire-and-forget, deduped.
            videoCoordinator.prefetchCurrentVideoUrl()
            // INSTANT VIDEO SWAP: expanding is the "user may toggle video next" moment — attempt the
            // pre-prepare (all hard gates re-checked inside; no-op when anything fails).
            scheduleInstantVideoPrepare()
        } else {
            // Sheet collapsed → the speculative player has no plausible toggle anymore; release it.
            teardownInstantVideoSwap("player sheet collapsed", keepOnDemandEntry = true)
        }
    }

    /** Loader-thread audio resolves in flight — speculative video prefetch yields while > 0. */
    internal val audioStreamResolveInFlight = java.util.concurrent.atomic.AtomicInteger(0)

    // DATA SAVER: cached mirror of DataSaverEnabledKey (collector in onCreate). The speculative-video
    // gates below run on the main thread, where a blocking dataStore read is not acceptable; @Volatile
    // because the collector writes from a coroutine. Default false = byte-identical behavior when OFF.
    @Volatile
    internal var dataSaverEnabled = false

    internal val _mixActive get() = playbackState.mixActive
    val mixActive: kotlinx.coroutines.flow.StateFlow<Boolean> get() = playbackState.mixActive

    // ── Sleep timer ───────────────────────────────────────────────────────────────────────────────
    // Owner 2026-10-13: "el temporizador lo quiero devuelta, para que si pongo un tiempo la reproducción
    // pare" (it had been removed in the 2026-10-08 audit, row 349). Two modes, never both:
    //  · a deadline in `SystemClock.elapsedRealtime()` terms (counts deep sleep, unlike wall-clock edits);
    //  · "end of this song": armed with the current media id, fires when another item becomes current.
    // Pausing (not stopping) keeps the queue and position, so the user resumes where it paused. Heat/battery:
    // ONE coroutine that sleeps until the deadline (re-checked, because a main-looper delay can fire late
    // or early across doze) — nothing runs per frame or per second.
    private val _sleepTimerEndsAt = MutableStateFlow<Long?>(null)
    /** Deadline ([android.os.SystemClock.elapsedRealtime]) of the running minutes timer, null when none. */
    val sleepTimerEndsAt: kotlinx.coroutines.flow.StateFlow<Long?> get() = _sleepTimerEndsAt
    private val _sleepTimerAfterSong = MutableStateFlow(false)
    /** True while the "stop at the end of this song" timer is armed. */
    val sleepTimerAfterSong: kotlinx.coroutines.flow.StateFlow<Boolean> get() = _sleepTimerAfterSong
    private var sleepTimerJob: Job? = null
    private var sleepAfterSongId: String? = null
    /**
     * Row 734: the sleep fade's gain (1f = no fade). Every repeating volume writer multiplies it in — the crossfade
     * loop and its `finally`, the manual fade-in, the volume/mute collector and the focus decision — so a crossfade
     * or a skip inside the last 10 s fades with the timer instead of fighting it every 40 ms. Main thread only.
     */
    internal var sleepFadeGain = 1f

    fun startSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        armSleepTimer(android.os.SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    /** «+N min» on a running minutes timer (row 734); with none running it starts one of [minutes]. */
    fun extendSleepTimer(minutes: Int) {
        val current = _sleepTimerEndsAt.value ?: return startSleepTimer(minutes)
        if (minutes <= 0) return
        armSleepTimer(current + minutes * 60_000L)
    }

    private fun armSleepTimer(deadline: Long) {
        cancelSleepTimer()
        _sleepTimerEndsAt.value = deadline
        if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + Job()
        sleepTimerJob = scope.launch {
            // Row 734: sleep until the fade must start, not until the deadline — the last 10 s fade the volume out.
            while (true) {
                val wait = SleepTimerMath.waitBeforeFadeMs(deadline - android.os.SystemClock.elapsedRealtime())
                if (wait <= 0L) break
                delay(wait)
            }
            fadeOutAndFireSleepTimer(deadline)
        }
    }

    /**
     * Row 734 (UX audit P22C: «corta la música de golpe»): ramps [sleepFadeGain] to 0 until [deadline], then pauses.
     * It always runs to the deadline, whatever the play state: a buffering or paused player is never stopped 10 s
     * early, and one that starts or resumes inside the window comes back at the faded level. While a crossfade or a
     * manual fade-in owns the volume, those loops apply the gain themselves. The `finally` gives the user's volume
     * back (mute-aware) whether the timer fired or was turned off / extended mid-fade, so the next play is never left
     * silent.
     */
    private suspend fun fadeOutAndFireSleepTimer(deadline: Long) {
        val fallbackVolume = player.volume
        try {
            for (step in 1..SleepTimerMath.STEPS) {
                val left = deadline - android.os.SystemClock.elapsedRealtime()
                if (left <= 0L) break
                sleepFadeGain = SleepTimerMath.stepGain(step)
                if (!isCrossfading && manualFadeInJob?.isActive != true) {
                    val base = if (!playerVolumeInitialized) fallbackVolume else if (isMuted.value) 0f else playerVolume.value
                    player.volume = base * sleepFadeGain
                }
                delay(SleepTimerMath.stepDelayMs(left, step))
            }
            fireSleepTimer()
        } finally {
            sleepFadeGain = 1f
            if (playerVolumeInitialized && !isCrossfading && manualFadeInJob?.isActive != true) {
                runCatching { player.volume = if (isMuted.value) 0f else playerVolume.value }
            }
        }
    }

    fun startSleepTimerAfterSong() {
        val id = player.currentMediaItem?.mediaId ?: return
        cancelSleepTimer()
        sleepAfterSongId = id
        _sleepTimerAfterSong.value = true
        // The crossfade already scheduled out of this song is dropped: see [sleepTimerEndsWithSong].
        if (!isCrossfading) scheduleCrossfade()
    }

    fun cancelSleepTimer() {
        val endedWithSong = sleepAfterSongId != null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepAfterSongId = null
        _sleepTimerEndsAt.value = null
        _sleepTimerAfterSong.value = false
        if (endedWithSong && !isCrossfading) scheduleCrossfade()
    }

    /**
     * Main thread. The «end of this song» timer is armed for [mediaId]: nothing crossfades out of that song, so it plays
     * whole and the player's own advance pauses ([checkSleepTimerAfterSong]). A crossfade used to fire the timer when the
     * blend STARTED (the swap runs [applyAutoAdvanceSideEffects]), cutting the song's last seconds.
     */
    internal fun sleepTimerEndsWithSong(mediaId: String?): Boolean = mediaId != null && sleepAfterSongId == mediaId

    private fun fireSleepTimer() {
        cancelSleepTimer()
        // A crossfade keeps a second/fading player audible: pause every one, as the foreground-refusal path does.
        runCatching { player.pause() }
        secondaryPlayer?.let { runCatching { it.pause() } }
        markCrossfadeOutPaused() // row 1260: resumes with the incoming
        fadingPlayer?.let { runCatching { it.pause() } }
        // Audit phase 1 (2026-12-17): while casting the local player is already paused; the TV is what is playing.
        // The same for another of the user's devices controlled from here (RemotePlayback).
        if (castConnectionHandler?.isCasting?.value == true) runCatching { castConnectionHandler?.pause() }
        if (iad1tya.echo.music.devicesync.RemotePlayback.active) runCatching { iad1tya.echo.music.devicesync.RemotePlayback.pause() }
        Timber.tag(TAG).i("SLEEP_TIMER fired, playback paused")
    }

    /** "End of this song" mode: called from [applyAutoAdvanceSideEffects] once another item is current. */
    private fun checkSleepTimerAfterSong() {
        val armed = sleepAfterSongId ?: return
        if (player.currentMediaItem?.mediaId != armed) fireSleepTimer()
    }

    internal val _videoMode get() = playbackState.videoMode
    val videoMode: kotlinx.coroutines.flow.StateFlow<Boolean> get() = playbackState.videoMode

    internal val _videoUrl get() = playbackState.videoUrl
    val videoUrl: kotlinx.coroutines.flow.StateFlow<String?> get() = playbackState.videoUrl.asStateFlow()

    // ---- INSTANT VIDEO SWAP (pre-prepared dual-player publish; kill switch in companion) ----
    // While the expanded player shows a video song in AUDIO mode (and every hard gate passes — see
    // maybePrepareInstantVideoSwap), a SECOND ExoPlayer is pre-prepared with the CURRENT track's merged
    // video+audio source, muted + paused. toggleVideoMode then PUBLISHES it (exactly like
    // performCrossfadeSwap publishes the crossfade secondary) instead of rebuilding the running item in
    // place — audio never halts. On ANY doubt (not READY, live position outside its buffered window, a
    // crossfade secondary exists, any exception) the pre-player is released and the EXISTING swapToVideo
    // path runs byte-identically. Max 2 ExoPlayers ever: prepareSecondaryPlayer tears this one down first,
    // and pre-prepare is skipped while any crossfade secondary/fading player exists.
    private var instantVideoPlayer: ExoPlayer? = null
    private var instantVideoPlayerId: String? = null
    private var instantVideoPlayerUrl: String? = null
    // Position the pre-player was prepared (and started buffering) at. Its playable window is roughly
    // [this, bufferedPosition]; the swap-time gate falls back to the normal path outside it.
    private var instantVideoPreparedAtPosMs = 0L
    private var instantVideoPrepareJob: Job? = null
    // Pre-prepare registrations, SEPARATE from videoModeItems on purpose: registering the current id in
    // videoModeItems while video mode is OFF would make any audio-path rebuild of the current item come out
    // as a (broken) video source. createMediaSource consults this map ONLY when the item's URI equals the
    // registered video URL — true only for the pre-player's own item, never for the main player's audio item.
    private val instantSwapItems = java.util.concurrent.ConcurrentHashMap<String, VideoModeCoordinator.VideoTrackState>()
    /** Row 1048: the pre-player of the current seamless entry failed for lack of internet (its fallback then stays on audio). */
    private var seamlessEntryConnectivityFailed = false
    private var seamlessEntryFailedNetwork: android.net.Network? = null

    /** The entry's connectivity error still holds: the active network is the one it failed on (a Wi-Fi → data handover is not). */
    internal fun seamlessEntryLostNetwork(): Boolean =
        seamlessEntryConnectivityFailed && runCatching { connectivityManager.activeNetwork }.getOrNull() == seamlessEntryFailedNetwork
    private val instantVideoPlayerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            // Speculative player only — release it; the toggle simply falls back to the normal swap path.
            Timber.tag(TAG).w(error, "Instant-video pre-player error")
            if (PlaybackErrorClassifier.isConnectivityFailure(error)) {
                seamlessEntryConnectivityFailed = true
                seamlessEntryFailedNetwork = runCatching { connectivityManager.activeNetwork }.getOrNull()
            }
            releaseInstantVideoPlayer("pre-player error")
        }
    }

    // ---- DEBUG-ONLY video-swap latency instrumentation (release builds: dead fields, zero work) ----
    // Timestamps the audio→video toggle pipeline so the real on-device split (resolve vs network vs
    // buffer-fill vs decoder-init vs first frame) can be measured before/after optimizations:
    //   T0 toggle → swapToVideo → onLoadStarted/onLoadCompleted → decoder init → READY → first frame.
    // Armed in toggleVideoMode, disarmed at onRenderedFirstFrame. Pure Timber logging; NEVER touches
    // playback, and the AnalyticsListener is only registered on debug builds (see createExoPlayer).
    @Volatile private var videoSwapT0 = 0L
    @Volatile private var videoSwapLoadStartLogged = false
    @Volatile private var videoSwapLoadCompleteLogged = false
    @Volatile private var videoSwapReadyLogged = false

    internal fun videoSwapMark(stage: String) {
        if (!iad1tya.echo.music.BuildConfig.DEBUG) return
        val t0 = videoSwapT0
        if (t0 == 0L) return
        Timber.tag("VideoSwapPerf").d(
            "%s +%d ms", stage, android.os.SystemClock.elapsedRealtime() - t0
        )
    }

    /** Arm a new measurement window at the toggle (debug builds only; no-op otherwise). */
    internal fun videoSwapMeasureStart() {
        if (!iad1tya.echo.music.BuildConfig.DEBUG) return
        videoSwapT0 = android.os.SystemClock.elapsedRealtime()
        videoSwapLoadStartLogged = false
        videoSwapLoadCompleteLogged = false
        videoSwapReadyLogged = false
        Timber.tag("VideoSwapPerf").d("T0 toggleVideoMode")
    }

    private val videoSwapDebugListener = object : AnalyticsListener {
        override fun onLoadStarted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
            retryCount: Int,
        ) {
            if (videoSwapT0 != 0L && !videoSwapLoadStartLogged) {
                videoSwapLoadStartLogged = true
                videoSwapMark("onLoadStarted(first, trackType=${mediaLoadData.trackType})")
            }
        }

        override fun onLoadCompleted(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
        ) {
            if (videoSwapT0 != 0L && !videoSwapLoadCompleteLogged) {
                videoSwapLoadCompleteLogged = true
                videoSwapMark(
                    "onLoadCompleted(first, ${loadEventInfo.bytesLoaded} B in ${loadEventInfo.loadDurationMs} ms)"
                )
            }
        }

        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            videoSwapMark("videoDecoderInitialized($decoderName, ${initializationDurationMs} ms)")
        }

        override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
            if (state == Player.STATE_READY && videoSwapT0 != 0L && !videoSwapReadyLogged) {
                videoSwapReadyLogged = true
                videoSwapMark("STATE_READY")
            }
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long,
        ) {
            videoSwapMark("renderedFirstFrame — measurement end")
            videoSwapT0 = 0L
        }
    }

    /** One INFO line per AudioTrack media3 opens, on every player (`AudioTrackDiagnostics`): no song or user data. */
    private val audioTrackDiagnosticsListener = object : AnalyticsListener {
        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig,
        ) {
            Timber.tag(TAG).i(
                iad1tya.echo.music.playback.audio.AudioTrackDiagnostics.line(
                    encoding = audioTrackConfig.encoding,
                    sampleRate = audioTrackConfig.sampleRate,
                    channelConfig = audioTrackConfig.channelConfig,
                    offload = audioTrackConfig.offload,
                    deviceType = routedOutputDeviceType(),
                ),
            )
        }
    }

    /**
     * The output for the AUDIO_TRACK line: the device picked in [setPreferredAudioDevice] while it is connected,
     * else the platform's media route (API 33+). Null when neither is known.
     */
    private fun routedOutputDeviceType(): Int? = runCatching {
        val preferred = preferredDeviceId?.let { id ->
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }
        }
        when {
            preferred != null -> preferred.type
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> audioManager.getAudioDevicesForAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            ).firstOrNull()?.type
            else -> null
        }
    }.getOrNull()


    internal var currentMediaIdRetryCount = mutableMapOf<String, Int>()
    // Row 1456: main thread. The id whose last stall (StuckPlayerException) took the free re-prepare; see handleStuckBuffering.
    internal var stuckFreeRetryId: String? = null
    internal val MAX_RETRY_PER_SONG = 3
    internal val RETRY_DELAY_MS = 1000L

    
    internal val recentlyFailedSongs = mutableSetOf<String>()
    internal var failedSongsClearJob: Job? = null

    
    var castConnectionHandler: CastConnectionHandler? = null
    // Cast is initialized lazily on the first playback (see initializeCast) so the Cast framework never
    // tries to promote this service to the foreground while the app is in the background.
    private var castInitAttempted = false

    // Periodic podcast-progress + position persistence; runs ONLY while playing (battery — see onCreate).
    private var periodicPersistJob: kotlinx.coroutines.Job? = null
        private set

    // Extra PARTIAL_WAKE_LOCK + WifiLock while playing — belt beyond ExoPlayer WAKE_MODE_NETWORK
    // so screen-off Wi‑Fi/CPU sleep does not stall audio on aggressive OEMs of every brand.
    private val playbackKeepAlive by lazy { PlaybackKeepAlive(this) }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    iad1tya.echo.music.utils.PowerTimeline.log(
                        context, "screen_off", playing = ::player.isInitialized && player.isPlaying, screenOn = false,
                    )
                    // INSTANT VIDEO SWAP: screen off = invisible → no speculative player may keep
                    // buffering video bytes (heat/battery rule). No-op when nothing is prepared.
                    teardownInstantVideoSwap("screen off", keepOnDemandEntry = true)
                    // HyperOS ScreenOffCPUCheckKill: binder spam (widgets) with the screen off is a
                    // proven playback killer on the owner's device. Widgets are not visible anyway.
                    stopWidgetUpdates()
                    // Re-assert wake/wifi locks — some skins drop ExoPlayer's when the display blanks.
                    // Auto + screen-off is the HyperOS kill window: latch Auto state and refresh locks.
                    if (::player.isInitialized && player.isPlaying) {
                        playbackKeepAlive.setAndroidAutoConnected(isAndroidAutoControllerConnected())
                        playbackKeepAlive.refreshIfPlaying(true)
                    }
                    if (!player.isPlaying) {
                        scope.launch(Dispatchers.IO) {
                            discordRpc?.closeRPC()
                        }
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    iad1tya.echo.music.utils.PowerTimeline.log(
                        context, "screen_on", playing = ::player.isInitialized && player.isPlaying, screenOn = true,
                    )
                    // Re-attempt the instant-swap pre-prepare (fully re-gated inside: only if the player
                    // sheet is still expanded over a video song in audio mode, unmetered, capable, etc).
                    scheduleInstantVideoPrepare(INSTANT_VIDEO_PREPARE_DELAY_MS)
                    if (player.isPlaying) {
                        startWidgetUpdates()
                        scope.launch {
                            currentSong.value?.let { song ->
                                updateDiscordRPC(song)
                            }
                        }
                    }
                }
            }
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesAdded(addedDevices)
            lastOutputChangeAtMs = android.os.SystemClock.elapsedRealtime() // row 1675
            lastDeviceVolumeSeen = -1 // row 1675 review: the new output's level is not a raise
            val autoSession = isAndroidAutoControllerConnected()
            val hasPlaybackRoute = addedDevices?.any {
                when (it.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    -> true
                    // Wireless Auto / some head units renegotiate as bus/USB/dock rather than classic A2DP.
                    AudioDeviceInfo.TYPE_BUS,
                    AudioDeviceInfo.TYPE_USB_ACCESSORY,
                    AudioDeviceInfo.TYPE_DOCK,
                    -> autoSession
                    else -> false
                }
            } == true
            // A Bluetooth LE Audio headset / speaker or a hearing aid replays PLAY on reconnect just like A2DP does, so it
            // opens the same echo window (registry 422) — without changing what the resume-on-connect setting reacts to.
            val echoRoute = hasPlaybackRoute || addedDevices?.any {
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    it.type == AudioDeviceInfo.TYPE_HEARING_AID
            } == true
            if (echoRoute) lastRouteConnectedAtMs = System.currentTimeMillis()

            if (hasPlaybackRoute) {
                val settingResume = dataStore.getNonBlocking(ResumeOnBluetoothConnectKey, false)
                val autoNoisyResume = autoSession && pausedByNoisy &&
                    System.currentTimeMillis() - pausedByNoisyAtMs <= 45_000L
                // A pause the user chose is never undone by a device connecting (registry 422).
                if (DeliberatePausePolicy.mayResumeOnRouteConnect(settingResume, autoNoisyResume, deliberatePause) &&
                    player.playbackState == Player.STATE_READY &&
                    !player.isPlaying
                ) {
                    // 🔴 OWNER REPORT (2026-09-16): "de la nada Aura se dispara reproduciendo a veces, eso
                    // pasa de manera aleatoria" — and he has not spotted a pattern. This branch is one of the
                    // two doors that can do it, and the `settingResume` half has NO time limit and no
                    // requirement that the user ever paused: with "Reanudar al conectar Bluetooth" on, any
                    // headset or car that connects starts playback, even hours after a deliberate pause.
                    //
                    // Logged rather than changed, because which door is his is a fact we can HAVE instead of
                    // guess. Names the branch, so his log says "the Bluetooth setting did it" or stays silent
                    // and points at the external-PLAY path in MediaLibrarySessionCallback instead.
                    // Privacy (rule 4): a branch name and a boolean — no title, artist or id.
                    iad1tya.echo.music.utils.PlaybackLogManager.log(
                        iad1tya.echo.music.utils.PlaybackLogLevel.WARNING,
                        "Auto-resume on device connect",
                        if (settingResume) {
                            "reason=ResumeOnBluetoothConnect setting (no time limit)"
                        } else {
                            "reason=Android Auto re-connect within 45s of a noisy pause"
                        },
                    )
                    pausedByNoisy = false
                    Timber.tag(TAG).i("START_CAUSE=route_resume setting=%b", settingResume)
                    player.play()
                }
            }
            applyEqForCurrentOutput()
            applySpatialFromPrefs()
            applyMasteringFromPrefs()
            if (lowVolumeLoudnessDelegate.isInitialized()) lowVolumeLoudness.onOutputChanged() // row 918
            speakerVolumeCap.onOutputChanged() // row 1229
            bitPerfectUsb.onAudioDevicesChanged() // row 902: a DAC plugged in
            refreshListeningRoute(autoSession) // row 1677: the kind of output only
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            super.onAudioDevicesRemoved(removedDevices)
            lastOutputChangeAtMs = android.os.SystemClock.elapsedRealtime() // row 1675
            lastDeviceVolumeSeen = -1 // row 1675 review: the new output's level is not a raise
            applyEqForCurrentOutput()
            applySpatialFromPrefs()
            applyMasteringFromPrefs()
            if (lowVolumeLoudnessDelegate.isInitialized()) lowVolumeLoudness.onOutputChanged() // row 918
            speakerVolumeCap.onOutputChanged() // row 1229
            bitPerfectUsb.onAudioDevicesChanged() // row 902: unplugged → cleared
            refreshListeningRoute(isAndroidAutoControllerConnected()) // row 1677: the kind of output only
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            // Only Auto: headphones "pause on disconnect" stays opt-in via ResumeOnBluetoothConnectKey.
            if (!isAndroidAutoControllerConnected()) return
            if (!::player.isInitialized) return
            if (player.isPlaying || player.playWhenReady) {
                pausedByNoisy = true
                pausedByNoisyAtMs = System.currentTimeMillis()
            }
        }
    }

    private val shutdownSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SHUTDOWN,
                Intent.ACTION_REBOOT,
                -> {
                    // Registry 764: main thread; the process snapshot is exact (blocking read only before its first emission).
                    runCatching { saveNoRepeatMemory(synchronous = true) }
                    if (!dataStore.getNonBlocking(PersistentQueueKey, true)) return
                    runCatching { saveQueueToDisk(synchronous = true) }
                    runCatching { savePlaybackPositionToDiskSynchronous() }
                }
            }
        }
    }

    /**
     * PowerAmp-style per-output EQ: when the active audio output changes (e.g. a Bluetooth speaker
     * connects/disconnects), apply the EQ profile the user assigned to it — or do nothing if none.
     * Switches the EQ bands live, reflects them in the EQ screen, and persists the choice.
     */
    /**
     * NO_REPEAT trace — one line per song start, so "sonó una repetida" stops being unfalsifiable.
     *
     * The owner reported a repeat and could not tell whether it happened in shuffle or in linear play.
     * Without this line a report like that is undiagnosable after the fact: the played set lives in
     * memory, the context is a field, and by the time he opens the log the state has moved on. Logged at
     * INFO because AppLogger only PERSISTS >= INFO — at DEBUG it would exist only in a debug build, which
     * is exactly where the bug does not happen.
     *
     * REPEAT=YES on a line whose src is the list (not the radio) is a genuine no-repeat failure; the same
     * line tells us which mode, which context, and how full the memory was when it happened.
     */
    internal fun traceNoRepeat(reason: String) {
        runCatching {
            val id = player.currentMediaItem?.mediaId ?: player.currentMetadata?.id ?: return
            val ctx = shuffleContextId
            val wasPlayed = id in shufflePlayedIds
            Timber.tag(TAG).i(
                "NO_REPEAT %s id=%s mode=%s ctx=%s repeat=%s played=%d/%d radioSeeded=%b cover=%d done=%b",
                reason,
                id,
                if (player.shuffleModeEnabled) "SHUFFLE" else "LINEAR",
                ctx ?: "none",
                if (wasPlayed) "YES" else "no",
                shufflePlayedIds.size,
                player.mediaItemCount,
                radioSeedPool.isNotEmpty(),
                // COVERAGE, separate from the seed pool: 0 = unknown for this context (see contextCoverageId).
                // A REPEAT=YES line with cover=0 says the coverage guard was blind when it happened.
                currentContextCoverage(),
                ctx != null && ctx in completedShuffleContexts,
            )
        }
    }

    /**
     * Records the primary artist of a song that just STARTED, so the next shuffle-order rebuild knows what
     * was actually heard (see [recentShuffleArtists]). Called from BOTH advance paths — the normal
     * transition and the crossfade swap, which bypasses `onMediaItemTransition` entirely and is the path
     * every auto-advance takes with crossfade ON (the default).
     *
     * Consecutive duplicates are collapsed: two songs in a row by the same artist say exactly what one
     * says for a "how long ago" metric, and collapsing keeps an older artist in scope instead of letting a
     * repeat shift it out.
     */
    internal fun rememberShuffleArtist(item: MediaItem?) {
        val artist = (item?.metadata ?: player.currentMetadata)
            ?.artists?.firstOrNull()?.name?.trim()?.lowercase()
        if (artist.isNullOrEmpty()) return
        if (recentShuffleArtists.lastOrNull() == artist) return
        recentShuffleArtists.addLast(artist)
        while (recentShuffleArtists.size > ShuffleOrdering.MAX_ARTIST_WINDOW) recentShuffleArtists.removeFirst()
    }

    /**
     * Brings the EQ preamp down to the house level ([EqConstants.DEFAULT_PREAMP_DB]) when the user turns
     * Safe Volume OFF. It used to force 0.0 dB — see the owner report in the body.
     *
     * WHY: the preamp is the FRONT gain of the native chain (`frontGain` in SuperpoweredBridge.cpp),
     * applied BEFORE the bands and the -3 dB limiter, which catches whatever it pushes past full scale.
     * The limiter keeps running while the chain does, but Safe Volume's levelling — which pulls loud
     * masters down before they reach it — goes away while the boost stays, so the very next loud master
     * drives the limiter much harder. Anyone who raised the preamp to compensate for Safe Volume's level
     * drop gets that the moment they switch it off, with nothing on screen linking the two settings.
     *
     * Only ever called on a real ON -> OFF transition (see the collector), never at startup, so a user
     * who deliberately runs with Safe Volume off keeps whatever preamp they set.
     *
     * Writes the same three places [applyEqForCurrentOutput] does: the raw `echo_eq_prefs` value the
     * audio processor reads, the unsaved profile (the DSP observes
     * `combine(activeProfile, unsavedProfile) { unsaved ?: active }`, so writing only the active one
     * would be overridden by a stale unsaved), and the live equalizer service. The SAVED profile is
     * deliberately left untouched — this is a safety correction, not an edit of the user's preset.
     */
    private fun resetEqPreamp() {
        if (!::eqProfileRepository.isInitialized) return
        val effective = eqProfileRepository.unsavedProfile.value ?: eqProfileRepository.activeProfile.value
        // 🔴 OWNER REPORT (2026-09-16): "el preamp quiero que esté +2.2 dB, y a veces cuando reviso está
        // en 0.0 dB". THIS was the "sometimes". Every Safe Volume ON -> OFF transition wrote 0.0 over
        // whatever he had set, silently, so the value he found depended on whether he had touched that
        // switch since the last time he looked.
        //
        // The safety intent is kept — a big boost still comes down when Safe Volume's levelling goes away
        // (the limiter itself keeps running with the EQ) — but it
        // lands on the tuning this player ships with instead of on silence-flat. Dropping to 0.0 was never
        // the safe choice anyway: it makes the app suddenly quieter than every other player on the phone,
        // which is exactly the surprise the reset existed to avoid, only pointing the other way.
        val house = iad1tya.echo.music.eq.data.EqConstants.DEFAULT_PREAMP_DB
        // Never RAISE a preamp the user deliberately lowered: the target is whatever is already there when
        // that is quieter than the house level. The prefs mirror is written with the SAME value the DSP
        // ends on — the old code wrote its constant unconditionally, so the mirror and the profile could
        // disagree about what was actually playing.
        val target = effective?.preamp?.coerceAtMost(house.toDouble()) ?: house.toDouble()
        runCatching {
            getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE)
                .edit()
                .putFloat("preampDb", target.toFloat())
                .apply()
        }
        if (effective == null || effective.preamp <= house) return
        val lowered = effective.copy(preamp = house.toDouble())
        eqProfileRepository.setUnsavedProfile(lowered)
        // Row 902: under «Modo Fidelidad» only saved (setUnsavedProfile above); applied when the mode is turned off.
        if (::equalizerService.isInitialized && !fidelityModeHint) {
            runCatching { equalizerService.applyProfile(lowered) }
        }
        Timber.tag(TAG).i(
            "Safe Volume turned off -> EQ preamp brought down from %.1f dB to the house %.1f dB",
            effective.preamp,
            house,
        )
    }

    /**
     * An offload ENABLE that the gate has approved but that has deliberately not been applied yet.
     * Main-thread only: its writer (the gate collector) and both of its flush points
     * (onMediaItemTransition, onIsPlayingChanged) all run there.
     */
    private var pendingOffloadEnable = false

    /**
     * Publishes an [AudioOffloadGate] verdict to the players — ASYMMETRICALLY, on purpose.
     *
     * Changing the offload preference is a track re-selection, which makes media3 re-configure the
     * audio renderer: audible mid-song. That cost is worth paying in exactly one direction.
     *  - TURNING OFFLOAD OFF is an AUDIO-CORRECTNESS event and must happen NOW. The user has just
     *    switched the EQ / Safe Volume / crossfade ON, and until this lands their samples still leave
     *    the app untouched — a control that looks alive and is not. Correctness beats a click.
     *  - TURNING OFFLOAD ON is only a BATTERY event, and battery is never urgent. Applying it mid-song
     *    would spend an audible re-init on a saving that is just as available one song later. It would
     *    also cut short the ~300 ms ramp the native bridge runs when Safe Volume is switched OFF (it
     *    keeps the chain alive while safeVolumeGainCurrent != 1.0f precisely so the level glides
     *    instead of stepping) — tearing the sink down mid-glide turns that into the level jump the
     *    ramp exists to avoid. So it is stashed and flushed at the next natural boundary.
     *
     * A later veto always wins: a pending enable is dropped the moment the gate says "blocked".
     */
    private fun publishOffloadDecision(allowOffload: Boolean) {
        if (!allowOffload) {
            pendingOffloadEnable = false
            applyOffloadRequest(false)
            return
        }
        if (audioOffloadHint) return
        if (player.isPlaying) {
            pendingOffloadEnable = true
            Timber.tag(TAG).i("Offload allowed but deferred to the next track boundary (mid-song re-init avoided)")
        } else {
            applyOffloadRequest(true)
        }
    }

    /**
     * Flush point for a deferred offload ENABLE — called only where a renderer re-init costs nothing
     * audible (a track boundary, or playback not running). Safe on the crossfade-swap path by
     * construction: a pending enable can only exist while the gate is open, and the gate is closed
     * whenever crossfade can run, so no swap is ever in flight here.
     */
    private fun flushPendingOffloadEnable() {
        if (!pendingOffloadEnable) return
        pendingOffloadEnable = false
        applyOffloadRequest(true)
    }

    private fun applyOffloadRequest(enabled: Boolean) {
        audioOffloadHint = enabled
        player.setOffloadEnabled(enabled)
        secondaryPlayer?.setOffloadEnabled(enabled)
    }

    /**
     * Row 1228: the output → profile pair [applyEqForCurrentOutput] last applied (Main only), so «Recuperar agudos» of «Aura
     * Universal Pro v2» is written when that assignment changes, not on every device callback with the same profile.
     */
    private var lastOutputProfileAssignment: Pair<String, String?>? = null

    /** Row 1253: the startup wait in [applyEqForCurrentOutput] timing out is logged once (Main only). */
    private var eqStartupWaitTimeoutLogged = false

    private fun applyEqForCurrentOutput() {
        if (!::eqProfileRepository.isInitialized || !::equalizerService.isInitialized) return
        scope.launch {
            // Row 1253: the first callback comes right at registration, while App may still be applying this start's EQ defaults;
            // reading the assignment before they move it would play the old profile over them for the whole session.
            if (kotlinx.coroutines.withTimeoutOrNull(3_000) { iad1tya.echo.music.App.eqStartupDefaultsDone.await() } == null &&
                !eqStartupWaitTimeoutLogged
            ) {
                eqStartupWaitTimeoutLogged = true
                Timber.tag(TAG).w("EQ_DEVICE_PROFILE startup defaults not done after 3s")
            }
            val store = iad1tya.echo.music.eq.data.EqDeviceProfileStore
            // Feature off or no assignment → leave the live EQ exactly as the user left it.
            // Never call equalizerService.disable() / putBoolean("enabled", false) from this path.
            val key = store.currentOutputKey(this@MusicService)
            if (!store.isAutoApplyEnabled(this@MusicService)) {
                // Row 915: even then a headphone's correction goes away on any other output, as its offer promised.
                lastOutputProfileAssignment = null
                applyDeviceAutoEq(key, releaseOnly = true)
                return@launch
            }
            val profileId = store.assignedProfileId(this@MusicService, key)
            val profile = profileId?.let { id -> eqProfileRepository.getAllProfiles().firstOrNull { it.id == id } }
            val assignmentChanged = (key to profile?.id) != lastOutputProfileAssignment
            lastOutputProfileAssignment = key to profile?.id
            // Row 915: the headphone's automatic AutoEq correction, on top of whatever profile the output has.
            if (profile == null) {
                applyDeviceAutoEq(key)
                return@launch
            }
            getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE).edit().apply {
                profile.bands.forEachIndexed { i, b -> putFloat("band24_$i", b.gain.toFloat()) }
                // Owner 2026-12-01: a 10-band profile's Q and filter shapes too, or the EQ screen rebuilt the bands with the old
                // ones the first time it was touched (Aura Universal Pro carries its own Q).
                if (profile.bands.size == iad1tya.echo.music.eq.data.EqConstants.BAND_COUNT) {
                    profile.bands.forEachIndexed { i, b ->
                        putFloat("gq_$i", b.q.toFloat())
                        putInt("gtype_$i", iad1tya.echo.music.ui.screens.equalizer.axion.graphicTypeCodeOf(i, b.filterType))
                    }
                }
                putFloat("preampDb", profile.preamp.toFloat())
                putBoolean("enabled", true)
            }.apply()
            // Sync unsavedProfile too: the combine(activeProfile, unsavedProfile){ unsaved ?: active }
            // observer prefers unsaved, so a stale unsaved (from a prior manual edit) would otherwise
            // override this device profile the instant setActiveProfile fires.
            eqProfileRepository.setUnsavedProfile(profile)
            eqProfileRepository.setActiveProfile(profile.id)
            // Row 902: saved above; «Modo Fidelidad» applies it when it is turned off.
            if (!fidelityModeHint) equalizerService.applyProfile(profile)
            runCatching {
                iad1tya.echo.music.eq.data.SoundEffectsSnapshot.apply(this@MusicService, profile.effects)
                iad1tya.echo.music.playback.audio.ProfileFidelityField.apply(this@MusicService, profile.effects)
                // Row 1228: the one setting of «Aura Universal Pro v2» its snapshot cannot carry.
                if (assignmentChanged && profile.id == iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.ID) {
                    iad1tya.echo.music.ui.screens.equalizer.axion.AuraUniversalProV2.applyHighFrequencyRestoration(this@MusicService)
                }
            }
            applyDeviceAutoEq(key, afterDeviceProfile = true)
        }
    }

    /**
     * Row 915: syncs the Auto-EQ stage with the automatic correction assigned to [outputKey] (on for that headphone,
     * off — back to what the user had — for any other output) and plays the result the way [applyEqForCurrentOutput]
     * plays a device profile. With the master EQ off only the stage is saved; the EQ switch applies it when turned on.
     */
    private suspend fun applyDeviceAutoEq(
        outputKey: String,
        afterDeviceProfile: Boolean = false,
        force: Boolean = false,
        releaseOnly: Boolean = false,
    ) {
        val base = eqProfileRepository.unsavedProfile.value ?: eqProfileRepository.activeProfile.value
        val correction = iad1tya.echo.music.eq.autoeq.AutoEqDeviceCorrection
        val stage = withContext(Dispatchers.Default) {
            runCatching {
                correction.sync(this@MusicService, outputKey, base?.bands.orEmpty(), autoHeadroomHint, force, releaseOnly)
                    ?.also { Timber.tag(TAG).i("Auto-EQ device correction %s", if (it.active) "on" else "off") }
                    // A device profile was just played with its own Auto-EQ bands: put this output's correction back.
                    ?: if (afterDeviceProfile) correction.ownedStage(this@MusicService, outputKey) else null
            }.getOrNull()
        } ?: return
        val eqOn = getSharedPreferences("echo_eq_prefs", Context.MODE_PRIVATE).getBoolean("enabled", false)
        if (!eqOn || base == null) return
        val next = base.copy(autoBands = stage.autoBands, preamp = stage.preampDb.toDouble())
        eqProfileRepository.setUnsavedProfile(next)
        // Row 902: saved above; «Modo Fidelidad» applies it when it is turned off.
        if (!fidelityModeHint) equalizerService.applyProfile(next)
    }

    /**
     * Row 915: «Headroom automático» changed. [AutoEqSafety.devicePreampDb] gives the correction 0 dB with it on and
     * -peak with it off, so the correction the current output holds (only while on: `force`) is written again with the
     * preamp of the new setting, instead of cutting the peak twice or leaving the boost uncut until it reconnects.
     */
    private fun refreshDeviceAutoEq() {
        if (!::eqProfileRepository.isInitialized || !::equalizerService.isInitialized) return
        scope.launch {
            applyDeviceAutoEq(iad1tya.echo.music.eq.data.EqDeviceProfileStore.currentOutputKey(this@MusicService), force = true)
        }
    }

    /**
     * Pushes the live Superpowered spatial stage to every player processor. Device routing is
     * resolved here so a HDMI/soundbar path is a real bypass (not HRTF on room speakers).
     */
    private fun applySpatialFromPrefs() {
        val profile = SpatialAudioProfile.fromName(spatialProfileNameHint)
        val kind = SpatialAudioProfile.detectOutputKind(this)
        val live = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.SPATIAL,
            spatialEnabledHint && kind != SpatialOutputKind.BYPASS,
            fidelityModeHint,
        )
        val algorithm = SpatialAudioProfile.nativeAlgorithm(profile, kind)
        val params = profile.toNativeParams()
        playerEqProcessors.values.forEach { it.applySpatial(live, algorithm, params) }
    }

    private fun applyTidalFromPrefs() {
        val tidal = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.TIDAL_SIGNATURE, tidalEnabledHint, fidelityModeHint,
        )
        playerEqProcessors.values.forEach { it.applyTidalSimulation(tidal) }
    }

    private fun applyDeEsserFromPrefs() {
        val deEsser = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.DE_ESSER, deEsserEnabledHint, fidelityModeHint,
        )
        playerEqProcessors.values.forEach { it.applyDeEsser(deEsser) }
    }

    /** Row 918: the switch through the «Modo Fidelidad» table; the controller follows the volume from here on. */
    private fun applyLoudnessCompensationFromPrefs() {
        val on = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.LOUDNESS_COMPENSATION, loudnessCompHint, fidelityModeHint,
        )
        if (on || lowVolumeLoudnessDelegate.isInitialized()) lowVolumeLoudness.update(on, loudnessIntensityHint)
    }

    /**
     * Pushes the mastering toggles to every player processor. Sub-bass protection is resolved against the
     * LIVE route here: armed only while the phone's own speaker plays, never on headphones, Bluetooth or a
     * bypass route. Re-run from the audio-device callback so plugging headphones in lifts it immediately.
     */
    private fun applyMasteringFromPrefs() {
        // Row 919: the phone's own speaker only — a Bluetooth / LE Audio speaker used to count as «speaker» here too.
        val onPhoneSpeaker = speakerBassProtectHint &&
            iad1tya.echo.music.eq.audio.OutputClassifier.detect(this) == iad1tya.echo.music.eq.audio.OutputCategory.PHONE_SPEAKER
        // Row 902: Fidelidad pauses the compressor, the dither and the width; the speaker protection is KEPT
        // (FidelityMode.KEPT): it only ever runs on the phone's own speaker, never on a DAC or headphones.
        val fidelity = fidelityModeHint
        val compressor = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.GLUE_COMPRESSOR, glueCompressorHint, fidelity,
        )
        val dither = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.OUTPUT_DITHER, outputDitherHint, fidelity,
        )
        val width = iad1tya.echo.music.playback.audio.FidelityMode.effectiveStereoWidth(stereoWidthHint, fidelity)
        // Row 920: the psychoacoustic bass only on the phone's own speaker, and never in Fidelidad.
        val virtualBass = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.VIRTUAL_BASS, virtualBassHint, fidelity,
        ) && iad1tya.echo.music.eq.audio.VirtualBass.allowedOn(iad1tya.echo.music.eq.audio.OutputClassifier.detect(this))
        playerEqProcessors.values.forEach {
            it.applyMastering(compressor, dither, onPhoneSpeaker)
            it.applyVirtualBass(virtualBass)
            it.applyStereoWidth(width)
            it.applyAutoHeadroom(autoHeadroomHint)
        }
    }

    /**
     * Row 902 — «Modo Fidelidad». Main thread (its DataStore collector). Acts only on a real change, so the
     * collector's first emission with OFF never re-registers processors that are already registered.
     *
     * The equalizer cannot be switched off for good with [CustomEqualizerAudioProcessor.disable] alone: the
     * EQ screen and the device auto-apply call [EqualizerService.applyProfile], and the processor's own
     * `onConfigure` re-applies its last profile at every new track. So while the mode is on the processors
     * STAY attached (an empty EqualizerService list logs a WARN with the profile name on every call) and
     * are disabled here and again by the sink after every configure, and every caller of applyProfile skips
     * it (this service and AxionEqViewModel). The edits still reach [eqProfileRepository], so turning the
     * mode off re-applies the latest profile the user chose, or the disable, the way the profile collector
     * would.
     */
    private fun applyFidelityMode(on: Boolean) {
        if (on == fidelityModeHint) return
        fidelityModeHint = on
        safeVolumeEnabledHint = iad1tya.echo.music.playback.audio.FidelityMode.effective(
            iad1tya.echo.music.playback.audio.FidelityMode.Stage.SAFE_VOLUME, safeVolumePrefHint, on,
        )
        if (on) {
            playerEqProcessors.values.forEach { eq ->
                eq.disable()
                eq.applySafeVolume(false, 1f)
            }
        } else {
            val latest = eqProfileRepository.unsavedProfile.value ?: eqProfileRepository.activeProfile.value
            if (latest != null) equalizerService.applyProfile(latest) else equalizerService.disable()
        }
        applySpatialFromPrefs()
        applyTidalFromPrefs()
        applyDeEsserFromPrefs()
        applyMasteringFromPrefs()
        applyLoudnessCompensationFromPrefs()
        // Re-applies (or clears) the Safe Volume level of the current track through the same path as its switch.
        setupLoudnessEnhancer()
        if (::player.isInitialized) {
            val inRoom = runCatching { listenTogetherManager.isInRoom }.getOrDefault(true)
            if (on) {
                iad1tya.echo.music.playback.audio.FidelityMode.allowedPlaybackParameters(
                    true,
                    player.playbackParameters.speed,
                    player.playbackParameters.pitch,
                    inRoom,
                )?.let { applyFidelityPlaybackParameters(it, inRoom) }
            } else {
                playbackParametersBeforeFidelity?.let { saved ->
                    val (speed, pitch) = iad1tya.echo.music.playback.audio.FidelityMode.restoredPlaybackParameters(
                        saved.speed,
                        saved.pitch,
                        playbackParametersSavedInRoom,
                        player.playbackParameters.speed,
                        inRoom,
                    )
                    player.playbackParameters = PlaybackParameters(speed, pitch)
                }
            }
        }
        if (!on) playbackParametersBeforeFidelity = null
        bitPerfectUsb.setFidelityMode(on)
        // No user data: the state only.
        Timber.tag(TAG).i("FIDELITY mode=%s", if (on) "on" else "off")
    }

    /** Row 902: sets the tempo/pitch the mode allows, remembering the user's own the first time. Main thread. */
    private fun applyFidelityPlaybackParameters(target: Pair<Float, Float>, inRoom: Boolean) {
        if (playbackParametersBeforeFidelity == null) {
            playbackParametersBeforeFidelity = player.playbackParameters.let { djUserPlaybackParameters(it) } // row 1482
            playbackParametersSavedInRoom = inRoom
        }
        player.playbackParameters = PlaybackParameters(target.first, target.second)
    }

    /** Row 902: the bit-perfect preference lives only while playback is wanted (play pressed, not ended). */
    private fun updateBitPerfectPlayback() {
        if (!::player.isInitialized) return
        bitPerfectUsb.setPlaybackActive(
            player.playWhenReady &&
                player.playbackState != Player.STATE_ENDED &&
                player.playbackState != Player.STATE_IDLE,
        )
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        // Row 528: the user's devices in step (only does anything while the app is paired in Ajustes ▸ Sincronizar dispositivos).
        deviceSync = iad1tya.echo.music.devicesync.DeviceSyncEngine(this).also { it.start() }
        watchSyncedDislikes()
        watchTasteReactions()
        // The Cast handler OBJECT exists from the start; only its initialize() (GMS listeners) waits for the first real
        // playback (initializeCast). It used to be created there, so everything that captured `castConnectionHandler` earlier
        // — PlayerConnection.isEffectivelyPlaying at construction, the player/mini/queue composables with
        // `remember(playerConnection)` — held null for good and never followed Cast (timeline and play state; registry row 449).
        if (castConnectionHandler == null && dataStore.get(iad1tya.echo.music.constants.EnableGoogleCastKey, true)) {
            castConnectionHandler = CastConnectionHandler(this, scope, this)
        }
        // Fila 361 — "Pedir música" background fills arrive here, whatever screen is showing.
        musicRequestFillJob?.cancel()
        musicRequestFillJob = CoroutineScope(Dispatchers.Main + SupervisorJob()).launch {
            MusicRequestFill.events.collect { event ->
                runCatching { extendQueueForContext(event.contextId, event.songs.map { it.toMediaItem() }) }
            }
        }

        // Catch ForegroundServiceStartNotAllowedException (e.g. when playback is (re)started while the app
        // is in the background) so it's logged/reported instead of crashing. (From upstream Echo-Music.)
        setListener(object : Listener {
            override fun onForegroundServiceStartNotAllowedException() {
                // Verified against the media3 1.10.1 bytecode: the throw happens INSIDE
                // MediaNotificationManager.startForeground, BEFORE setForegroundServiceNotification — so
                // this cycle posts NO notification at all and the service stays backgrounded and reapable.
                // Catching it avoids the crash, but silently leaves audio playing with no notification and
                // no transport controls, which then dies whenever the system decides to reclaim it.
                // Pausing turns that into something the user can see and act on.
                Timber.tag(TAG).w("Foreground service start refused by the system — pausing instead of playing unmanaged")
                runCatching {
                    if (::player.isInitialized && player.playWhenReady) {
                        pausedByPlaybackFailure = true
                        pausedByForegroundRefusal = true
                        player.pause()
                    }
                    // The crossfade renders through SEPARATE ExoPlayer instances. If the refusal lands
                    // mid-fade, pausing only the primary leaves the other one audible — the same
                    // "playing with no notification, no transport, reapable" state, just for ~9s.
                    // Pause only: no change to the fade timing, curve or swap logic.
                    secondaryPlayer?.pause()
                    markCrossfadeOutPaused() // row 1260: resumes with the incoming
                    fadingPlayer?.pause()
                }.onFailure {
                    // media3 asserts the application thread on every call. If this listener is ever
                    // dispatched off the main looper the pause silently would not happen — without this,
                    // "paused" and "failed to pause" looked identical from the outside.
                    Timber.tag(TAG).w(it, "Could not pause after the foreground-service refusal")
                }
                // Deliberately NOT reportException: on Android 12+ this is a routine, expected refusal
                // (background start without an exemption), not a defect. It was filing a Crashlytics
                // non-fatal every time — the owner's log shows three in one second from a single event.
            }
        })

        playerInitialized.value = false

        
        

        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.music_player),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to create notification channel")
            reportException(e)
        }

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider(
                this,
                { NOTIFICATION_ID },
                CHANNEL_ID,
                R.string.music_player
            )
                .apply {
                    setSmallIcon(R.drawable.ic_stat_aura)
                },
        )
        player = createExoPlayer()
        player.addListener(this@MusicService)
        playerInitialized.value = true
        Timber.tag(TAG).d("Player successfully initialized")

        // Listen Together's playback bridge lives here, NOT in the Activity: a room has to keep
        // publishing (host) and following (guest) while the screen is off, and the bridge follows
        // `playerFlow` so it survives every player rebuild. Attaching after the player exists is
        // what makes its first read valid. See ListenTogetherPlaybackBridge's header.
        runCatching { listenTogetherManager.attachPlayerService(this@MusicService) }
            .onFailure { Timber.tag(TAG).w(it, "Could not attach the Listen Together bridge") }

        // FIX B1 (#28.1): rehydrate the in-memory stream-URL cache from DataStore so the first play/resume
        // after an app-update restart can serve a still-valid resolved URL instead of re-running the slow
        // resolver. Best-effort, off the main thread; only non-expired entries are restored.
        loadPersistedSongUrlCache()
        loadTailSilenceHints() // row 1260

        // Warm up the poToken WebView shortly after startup so the FIRST song starts faster (the slow
        // botguard/WebView init happens ahead of play time instead of when you press play). Fully guarded;
        // no-ops if the session/WebView isn't ready yet. Delayed so cipher init + visitorData settle first.
        // Enhanced Shuffle: one-shot orphan prune — drop persistent no-repeat memory for "PL:<id>" contexts
        // whose playlist was deleted (the tables are FK-less by design, so nothing cascades). Bounds growth
        // without hooking every playlist-delete site. Cheap, best-effort, off the main thread.
        scope.launch(Dispatchers.IO) {
            runCatching {
                database.pruneOrphanEnhancedPlayed()
                database.pruneOrphanEnhancedContext()
                // Ronda 10: same orphan-prune shape for the radio-continuation memory (separate table,
                // see RadioContinuationPlayedEntity's kdoc).
                database.pruneOrphanRadioContinuationPlayed()
            }
            // Row 322 — once per install: remove the "heard some time" songs the Continue seed used to
            // bulk-write into each list's no-repeat memory (see shuffleHeardBeforeIds). Left in place they
            // keep a liked list looking all-but-finished, so the lap would still hand over to the radio
            // after a few songs. Only touches that memory — never the library, likes or history.
            runCatching {
                val done = dataStore.data.first()[iad1tya.echo.music.constants.EnhancedShuffleSeedImportCleanupKey] == true
                if (!done) {
                    val removed = database.deleteBulkImportedEnhancedPlayed(ENHANCED_SEED_IMPORT_MIN_BATCH)
                    dataStore.edit { it[iad1tya.echo.music.constants.EnhancedShuffleSeedImportCleanupKey] = true }
                    Timber.tag(TAG).i("NO_REPEAT cleanup removed=%d bulk-imported rows", removed)
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(500)
            // Prewarm the signature timestamp (memoized in YTPlayerUtils; each resolve now starts it
            // ASYNC and only sts-using clients await it): computing it cold means NewPipe's ~2.8 MB
            // player.js fetch/parse on the first resolve's critical path. Gated like the other warmups:
            // MID/HIGH tier only (LOW/ULTRA keep the lazy-on-first-resolve path — their pre-batch
            // behavior) and never under Data Saver (a ~2.8 MB startup download is exactly what that
            // switch promises to avoid). Fire-and-forget — returns immediately.
            val warmTierEarly = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this@MusicService)
            val dataSaverOn = dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
            if (!dataSaverOn &&
                (warmTierEarly == iad1tya.echo.music.utils.DeviceTier.MID ||
                    warmTierEarly == iad1tya.echo.music.utils.DeviceTier.HIGH)
            ) {
                runCatching { iad1tya.echo.music.utils.YTPlayerUtils.prewarmSignatureTimestamp() }
            }
            // Also warm the cipher player.js + WebView so the FIRST song's URL resolution is fast too (and
            // stays warm/reused for every song after). On MID/HIGH tier run it in PARALLEL with the poToken
            // prewarm (two WebViews at once is fine on capable RAM) so both are ready sooner; on LOW/ULTRA
            // keep it sequential so two WebViews don't spin up at once on weak/low-RAM devices. Best-effort.
            // DATA SAVER gates the cipher prewarm too (thermal/battery audit): prewarmCipher triggers the
            // ~2 MB base.js download when the 6 h disk cache is cold — the exact class of startup download
            // Data Saver promises to avoid, and it ran UNGATED on every tier while the sts prewarm right
            // above was correctly gated. Under Data Saver the cipher warms lazily on the first resolve.
            val warmTier = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this@MusicService)
            if (!dataSaverOn) {
                if (warmTier == iad1tya.echo.music.utils.DeviceTier.MID ||
                    warmTier == iad1tya.echo.music.utils.DeviceTier.HIGH
                ) {
                    scope.launch(Dispatchers.IO) {
                        runCatching { iad1tya.echo.music.utils.YTPlayerUtils.prewarmCipher() }
                    }
                    // PoToken prewarm — MID/HIGH only. This call used to be a SILENT NO-OP for everyone
                    // (gated on MAIN_CLIENT.useWebPoTokens, which is false for ANDROID_VR); with the gate
                    // fixed in YTPlayerUtils it really warms the WebView token used by the WEB_REMIX/TVHTML5
                    // fallback clients (~2-5s blocking in THIS background coroutine, 8s cap). LOW/ULTRA
                    // devices deliberately skip it — no startup WebView cost there, they keep the
                    // lazy-on-first-need path, which is exactly today's effective behavior for them.
                    runCatching { iad1tya.echo.music.utils.YTPlayerUtils.prewarmPoToken() }
                } else {
                    runCatching { iad1tya.echo.music.utils.YTPlayerUtils.prewarmCipher() }
                }
            }
        }

        // Podcast progress + periodic position persistence used to run in two while(true) loops that
        // woke the CPU every 5s/8s for the WHOLE life of the service — even while paused or idle — which
        // drained the battery. They now run only WHILE PLAYING, started/stopped from onIsPlayingChanged
        // (see startPeriodicPersist). Position is also saved once on pause so nothing is lost.

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        abandonAudioFocus()
        setupAudioFocusRequest()

        mediaLibrarySessionCallback.apply {
            // The callback's `service` field was declared lateinit in the original import and NEVER
            // assigned anywhere in this repo's history, so every `::service.isInitialized` check in it was
            // permanently false and every unguarded use would have thrown. Assign it here, before
            // MediaLibrarySession.Builder below, so external controllers (Android Auto, watches,
            // assistants) can reach the service. Qualified receiver: inside apply{} a bare `this` is the
            // callback, not the service.
            service = this@MusicService
            toggleLike = ::toggleLike
            toggleStartRadio = ::toggleStartRadio
            toggleLibrary = ::toggleLibrary
        }
        mediaSession =
            MediaLibrarySession
                .Builder(this, player, mediaLibrarySessionCallback)
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).setBitmapLoader(CoilBitmapLoader(this, scope))
                // Owner 2026-12-18: on the lock screen the heart took the «next» button's place whenever there was no next song
                // yet. Both skip places stay theirs: the custom buttons (like, repeat, shuffle, radio) never fill them.
                .setSessionExtras(
                    android.os.Bundle().apply {
                        putBoolean(androidx.media3.session.MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
                        putBoolean(androidx.media3.session.MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
                    },
                )
                .build()

        // Cold-start: read the whole settings snapshot ONCE instead of firing several separate blocking
        // dataStore.get(...) actor round-trips (each is its own runBlocking { data.first() } disk read)
        // during onCreate. Same keys, same defaults, same downstream usage — just one read instead of many.
        val prefs = runBlocking { dataStore.data.first() }
        player.repeatMode = prefs[RepeatModeKey] ?: REPEAT_MODE_OFF
        previousQueueOfferEnabledHint = prefs[PreviousQueueOfferKey] ?: true
        fadeOnManualChangeHint = prefs[iad1tya.echo.music.constants.FadeOnManualChangeKey] ?: true


        if (prefs[RememberShuffleAndRepeatKey] ?: true) {
            player.shuffleModeEnabled = prefs[ShuffleModeKey] ?: false
        }

        
        val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
        val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture.addListener({ controllerFuture.get() }, MoreExecutors.directExecutor())

        connectivityManager = getSystemService()!!
        connectivityObserver = NetworkConnectivityObserver(this)

        val screenStateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(screenStateReceiver, screenStateFilter)

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        speakerVolumeCap.start() // row 1229: always on, follows the volume broadcast and the device callback
        registerReceiver(
            becomingNoisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        )
        val shutdownFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SHUTDOWN)
            addAction(Intent.ACTION_REBOOT)
        }
        registerReceiver(shutdownSaveReceiver, shutdownFilter)

        // DATA SAVER: the eager init must already reflect the forced-Opus effective quality — the
        // collector below re-asserts it, but a resolve racing the first emit must never go out Hi-Res.
        audioQuality = if (prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true) {
            iad1tya.echo.music.constants.AudioQuality.OPUS
        } else {
            prefs[AudioQualityKey].toEnum(iad1tya.echo.music.constants.AudioQuality.OPUS)
        }
        ipVersion = prefs[IpVersionKey].toEnum(IpVersion.AUTO)
        // T21 (registry row 983, part 4): the stream URL check opens the connection the player then reuses.
        iad1tya.echo.music.utils.YTPlayerUtils.shareStreamConnections(audioOkHttpClient)
        // Repair: a persisted ~0 volume means it was captured mid-crossfade/duck by the old bug (a real
        // "I want silence" never persists as 0 — the user pauses/mutes instead). Treat it as full.
        playerVolume = MutableStateFlow(
            (prefs[PlayerVolumeKey] ?: 1f).let { if (it.isNaN() || it < 0.05f) 1f else it.coerceIn(0f, 1f) },
        )

        // Cast is initialized lazily on first playback (see initializeCast) — NOT here in onCreate,
        // which can run while the app is in the background and would crash on Android 12+.


        scope.launch {
            combine(eqProfileRepository.activeProfile, eqProfileRepository.unsavedProfile) { active, unsaved ->
                unsaved ?: active
            }.collect { profile ->
                // Row 902: «Modo Fidelidad» keeps the equalizer off; applyFidelityMode re-applies this on the way out.
                if (profile != null && fidelityModeHint) return@collect
                if (profile != null) {
                    val result = equalizerService.applyProfile(profile)
                    if (result.isSuccess && player.playbackState == Player.STATE_READY && player.isPlaying) {
                        
                        
                        
                        // EQ changes are applied gaplessly in place; no re-seek (it caused stutter/stop).
                    }
                } else {
                    equalizerService.disable()
                    if (player.playbackState == Player.STATE_READY && player.isPlaying) {
                        // EQ changes are applied gaplessly in place; no re-seek (it caused stutter/stop).
                    }
                }
            }
        }

        scope.launch {
            connectivityObserver.networkStatus.collect { isConnected ->
                isNetworkConnected.value = isConnected
                // Row 519: songs liked on mobile data wait for an unmetered network; this is that moment.
                if (isConnected) downloadUtil.flushPendingLikeDownloads()
                // INSTANT VIDEO SWAP: speculative buffering is unmetered-only. On ANY network change,
                // re-check — connection lost or now metered → drop the pre-player (no-op when idle).
                if (!isConnected ||
                    runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)
                ) {
                    teardownInstantVideoSwap("network lost or metered", keepOnDemandEntry = true)
                }
                if (isConnected && waitingForNetworkConnection.value) {
                    triggerRetry()
                }
                // The system reports no network: confirmed live (this flow's first read requires VALIDATED, which a
                // VPN never reports), the player's offline session starts.
                if (!isConnected && !hasLiveInternetConnection()) noteOfflineNoNetwork()

                if (isConnected && discordRpc != null && player.isPlaying) {
                    val mediaId = player.currentMetadata?.id
                    if (mediaId != null) {
                        database.song(mediaId).first()?.let { song ->
                            updateDiscordRPC(song)
                        }
                    }
                }
            }
        }

        // The player's offline session ends on any sign the network is back (event-driven, no polling): the network
        // validated, ANY capabilities change while it is validated (so a session entered while it already was cannot
        // wait for a false→true edge), or a new default network appearing.
        scope.launch {
            iad1tya.echo.music.utils.NetworkState.validated.collect { validated ->
                if (validated && PlaybackOfflineSession.onNetworkChanged()) onOfflineSessionExited("validated")
                else if (validated) leaveParkedOfflineQueue("validated")
            }
        }
        scope.launch {
            iad1tya.echo.music.utils.NetworkState.capsEpoch.drop(1).collect {
                if (iad1tya.echo.music.utils.NetworkState.validated.value && PlaybackOfflineSession.onNetworkChanged()) {
                    onOfflineSessionExited("validated")
                } else if (iad1tya.echo.music.utils.NetworkState.validated.value) {
                    leaveParkedOfflineQueue("validated")
                }
            }
        }
        scope.launch {
            // Row 1544: the network the cached links belong to, read before the first callback, which is not a change.
            linksNetwork = runCatching { connectivityManager.activeNetwork }.getOrNull()
            // drop(1): the counter's current value at collection (a cold start with no network) is not a network change.
            iad1tya.echo.music.utils.NetworkState.epoch.drop(1).collect {
                forgetLinksOfOldNetwork()
                if (PlaybackOfflineSession.onNetworkChanged()) onOfflineSessionExited("network_back")
                else leaveParkedOfflineQueue("network_back")
            }
        }
        // Turning "que se ponga solo" off ends a running session at once (it only gated entering before).
        scope.launch {
            dataStore.data.map { it[iad1tya.echo.music.constants.AutoOfflineModeKey] ?: true }
                .distinctUntilChanged()
                .collect { auto ->
                    if (!auto && PlaybackOfflineSession.forceExit()) onOfflineSessionExited("auto_off")
                    else if (!auto) leaveParkedOfflineQueue("auto_off")
                }
        }
        // Owner 2026-12-06: the queue kept parked while the manual switch was on comes back when it goes off. drop(1): the value at
        // collection is not a change.
        scope.launch {
            dataStore.data.map { it[OfflineModeKey] ?: false }
                .distinctUntilChanged()
                .drop(1)
                .collect { manual -> if (!manual) onManualOfflineSwitchedOff() }
        }
        // «Reintentar en línea» on the offline banner already ended the session; re-prepare what was waiting.
        scope.launch {
            PlaybackOfflineSession.userRetries.collect { onOfflineSessionExited("user_retry") }
        }
        // The player follows the screens' own verdict (NetworkState.checkInternet, Inicio's feed, «Continuar sin conexión»): no
        // internet on this network, which Android has not validated. Only with "que se ponga solo" on and the manual switch off.
        scope.launch {
            combine(
                iad1tya.echo.music.utils.NetworkState.lackedInternetEpoch,
                iad1tya.echo.music.utils.NetworkState.epoch,
                iad1tya.echo.music.utils.NetworkState.validated,
                dataStore.data.map { (it[iad1tya.echo.music.constants.AutoOfflineModeKey] ?: true) && !(it[OfflineModeKey] ?: false) }
                    .distinctUntilChanged(),
            ) { lacked, epoch, validated, allowed -> allowed && lacked == epoch && !validated }
                .distinctUntilChanged()
                .collect { lacking -> if (lacking) noteOfflineInternetCheckFailed() }
        }
        // ...and its answer: the internet works on this network, whatever Android says yet.
        scope.launch {
            iad1tya.echo.music.utils.NetworkState.internetAnswered.collect {
                if (PlaybackOfflineSession.onNetworkWorked()) onOfflineSessionExited("internet_answered")
                else leaveParkedOfflineQueue("internet_answered")
            }
        }
        // Inicio's feed failed for lack of internet with a network present: ONE connectivity failure, like a song's (row 690).
        scope.launch {
            PlaybackOfflineSession.screenFailures.collect {
                if (hasLiveInternetConnection()) noteOfflineConnectivityFailure(PlaybackOfflineSession.SCREEN_ITEM_ID)
            }
        }
        // Row 795: the players' «Sin conexión» sign follows the session, its parked queue and the manual switch as they change.
        // Row 853: and the device's own network state, so it is on as soon as the network is gone (event-driven, NetworkState).
        scope.launch {
            combine(
                PlaybackOfflineSession.active,
                offlineQueueParkedState,
                dataStore.data.map { it[OfflineModeKey] ?: false }.distinctUntilChanged(),
                combine(
                    iad1tya.echo.music.utils.NetworkState.online,
                    iad1tya.echo.music.utils.NetworkState.validated,
                    dataStore.data.map { it[iad1tya.echo.music.constants.AutoOfflineModeKey] ?: true }.distinctUntilChanged(),
                ) { online, validated, auto -> OfflinePlaybackNotice.deviceOffline(online = online, validated = validated, autoOffline = auto) },
                offlineFromLoadedState,
            ) { session, parked, manual, offline, fromLoaded ->
                OfflinePlaybackNotice.shown(
                    OfflinePlaybackNotice.of(sessionActive = session, queueParked = parked, manual = manual),
                    deviceOffline = offline,
                    fromLoaded = fromLoaded,
                )
            }
                // Row 854: «esta canción sigue desde lo cargado» only for a song really playing when the sign came on (main thread).
                .map { notice ->
                    if (!notice.visible) offlineFromLoadedState.value = false
                    if (!notice.visible || _offlinePlaybackNotice.value.visible) return@map notice
                    offlineFromLoadedState.value = OfflinePlaybackNotice.loadedSongGoesOn(
                        playingNow = player.playWhenReady && player.playbackState == Player.STATE_READY,
                        songMovedOn = offlineSongMovedOnState.value,
                    )
                    OfflinePlaybackNotice.shown(notice, deviceOffline = false, fromLoaded = offlineFromLoadedState.value)
                }
                .collect { _offlinePlaybackNotice.value = it }
        }

        
        var isFirstQualityEmit = true
        scope.launch {
            dataStore.data
                .map { prefs ->
                    val quality = prefs[AudioQualityKey]?.let { value ->
                        iad1tya.echo.music.constants.AudioQuality.entries.find { it.name == value }
                    } ?: iad1tya.echo.music.constants.AudioQuality.OPUS
                    // DATA SAVER: force Opus while the switch is ON. Only ever downgrades (Opus is the
                    // lowest tier); the persisted AudioQualityKey is untouched, so the user's chosen
                    // quality comes back the moment the switch goes OFF.
                    if (prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true) {
                        iad1tya.echo.music.constants.AudioQuality.OPUS
                    } else {
                        quality
                    }
                }
                .distinctUntilChanged()
                .collect { newQuality ->
                    val oldQuality = audioQuality
                    audioQuality = newQuality

                    
                    if (isFirstQualityEmit) {
                        isFirstQualityEmit = false
                        Timber.tag("MusicService").i("QUALITY INIT: $newQuality")
                        return@collect
                    }

                    Timber.tag("MusicService").i("QUALITY CHANGED: $oldQuality -> $newQuality")

                    Timber.tag("MusicService").i("QUALITY CHANGED: $oldQuality -> $newQuality. Will take effect for upcoming songs.")

                    // NOT `?: return@collect`: changing quality with nothing loaded is the COMMON case (the user is
                    // sitting in Settings, player empty/idle). Returning early skipped the clear entirely, so every
                    // URL already resolved this session stayed pinned at the old quality.
                    val mediaId = player.currentMediaItem?.mediaId
                    val currentUrl = mediaId?.let { songUrlCache[it] }

                    // Clear cache for upcoming songs so they fetch the new quality
                    songUrlCache.clear()

                    // Restore the currently playing song's URL so it doesn't break. This surviving entry IS the
                    // mid-song container lock: it carries the quality it was resolved at, so a re-resolve of the
                    // in-flight track (e.g. a seek past the buffer) keeps its container instead of swapping it
                    // under the decoder. Every OTHER song is now uncached → next play resolves at the new quality.
                    if (mediaId != null && currentUrl != null) {
                        songUrlCache[mediaId] = currentUrl
                        qualityPinnedMediaId = mediaId
                    } else {
                        qualityPinnedMediaId = null
                    }

                    // Re-persist NOW (#28): the blob is the cross-restart mirror of this map. Without this write the
                    // DataStore copy kept the OLD-quality URLs and the next cold start re-seeded exactly what we
                    // just cleared — the quality change silently undone by a restart. Off-main, best-effort.
                    persistSongUrlCache()

                    // Re-trigger prefetch to fetch the next songs in the new quality. No-op on an empty queue
                    // (guards on INDEX_UNSET), so this is safe now that a null mediaId reaches here.
                    preloadUpcomingItems()
                }
        }

        // DATA SAVER: keep the main-thread mirror current for the speculative-video gates
        // (prefetchCurrentVideoUrl / maybeWarmVideoConnection / maybePrepareInstantVideoSwap).
        scope.launch {
            dataStore.data
                .map { it[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false }
                .distinctUntilChanged()
                .collect { dataSaverEnabled = it }
        }


        scope.launch {
            dataStore.data
                .map { it[IpVersionKey]?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO }
                .distinctUntilChanged()
                .collect { newIpVersion ->
                    val oldIpVersion = ipVersion
                    ipVersion = newIpVersion

                    if (isFirstQualityEmit) return@collect

                    Timber.tag("MusicService").i("IP VERSION CHANGED: $oldIpVersion -> $newIpVersion")

                    
                    val mediaId = player.currentMediaItem?.mediaId ?: return@collect
                    val currentPosition = player.currentPosition
                    val currentIndex = player.currentMediaItemIndex
                    val wasPlaying = player.isPlaying

                    
                    songUrlCache.remove(mediaId)

                    
                    player.stop()
                    internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
                    player.prepare()
                    if (wasPlaying) {
                        player.play()
                    }
                }
        }

        // SponsorBlock enable toggle: start/stop the position watcher and (when turned on mid-playback)
        // immediately fetch segments for the current track.
        scope.launch {
            dataStore.data
                // Lean mode (registry 395): off with the Performance mode. SponsorBlock is on by default even for music,
                // and its watcher wakes the MAIN thread every second for the whole session (also paused, screen off)
                // plus one network request per track. A weak phone gets neither.
                .map {
                    (it[iad1tya.echo.music.constants.SponsorBlockEnabledKey] ?: true) &&
                        !(it[iad1tya.echo.music.constants.HighPerformanceModeKey] ?: false)
                }
                .distinctUntilChanged()
                .collect { enabled ->
                    sponsorBlockEnabled = enabled
                    if (enabled) {
                        if (sponsorBlockJob?.isActive != true) sponsorBlockJob = startSponsorBlockWatcher()
                        val vid = sponsorBlock.begin(player.currentMediaItem?.mediaId)
                        if (vid != null) {
                            scope.launch(Dispatchers.IO) {
                                sponsorBlock.accept(
                                    vid,
                                    iad1tya.echo.music.playback.sponsorblock.SponsorBlockService.fetchSegments(vid),
                                )
                            }
                        }
                    } else {
                        sponsorBlockJob?.cancel()
                        sponsorBlockJob = null
                        sponsorBlock.clear()
                    }
                }
        }

        // ── Scrobbling (Last.fm + ListenBrainz) ──
        // Fully OPT-IN and network-only. The manager no-ops unless a provider is enabled AND its credentials
        // exist (Last.fm session key / ListenBrainz token), so with the defaults (everything OFF) this adds
        // no background work. This is the ONLY scrobbling wiring added to MusicService; the existing
        // onSongStart/onSongResume/onSongPause/onSongStop/onPlayerStateChanged call sites are untouched.
        scrobbleManager = ScrobbleManager(scope).apply {
            appContext = applicationContext
        }
        scope.launch {
            // DATA SAVER (super-audit 2026-09-04): the switch promises "desactiva scrobbling" —
            // Last.fm submissions are background network (2 requests per song + now-playing),
            // gated exactly like ListenBrainz below (the user's key stays persisted).
            dataStore.data.map {
                val lastfm = it[EnableLastFMScrobblingKey] ?: false
                val dataSaver = it[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false
                if (dataSaver) false else lastfm
            }.distinctUntilChanged().collect {
                scrobbleManager?.enableScrobbling = it
            }
        }
        // Owner 2026-12-03 («todo lo del karaoke elimínalo»): the on-device karaoke is gone; its downloaded models
        // (filesDir/karaoke, up to ~150 MB) and prepared songs (cacheDir/karaoke, up to 1 GB) are deleted once, off the
        // main thread. Nothing is there on an install that never had it, so this is a cheap no-op from then on.
        scope.launch(Dispatchers.IO) {
            runCatching { java.io.File(filesDir, "karaoke").deleteRecursively() }
            runCatching { java.io.File(cacheDir, "karaoke").deleteRecursively() }
        }
        scope.launch {
            dataStore.data.map { it[LastFMUseNowPlaying] ?: false }.distinctUntilChanged().collect {
                scrobbleManager?.useNowPlaying = it
            }
        }
        scope.launch {
            dataStore.data.map { it[iad1tya.echo.music.constants.LastFMSessionKey] }.distinctUntilChanged().collect { sessionKey ->
                iad1tya.echo.music.utils.lastfm.LastFM.sessionKey = sessionKey?.takeIf { it.isNotBlank() }
            }
        }
        scope.launch {
            dataStore.data.map { it[ScrobbleMinSongDurationKey] ?: iad1tya.echo.music.utils.lastfm.LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION }
                .distinctUntilChanged().collect { scrobbleManager?.minSongDuration = it }
        }
        scope.launch {
            dataStore.data.map { it[ScrobbleDelayPercentKey] ?: iad1tya.echo.music.utils.lastfm.LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT }
                .distinctUntilChanged().collect { scrobbleManager?.scrobbleDelayPercent = it }
        }
        scope.launch {
            dataStore.data.map { it[ScrobbleDelaySecondsKey] ?: iad1tya.echo.music.utils.lastfm.LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS }
                .distinctUntilChanged().collect { scrobbleManager?.scrobbleDelaySeconds = it }
        }
        scope.launch {
            // DATA SAVER: ListenBrainz submissions are background network — gated OFF while ON
            // (the user's ListenBrainzEnabledKey stays persisted and resumes when the switch goes OFF).
            dataStore.data.map {
                val listenBrainz = it[iad1tya.echo.music.constants.ListenBrainzEnabledKey] ?: false
                val dataSaver = it[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false
                if (dataSaver) false else listenBrainz
            }.distinctUntilChanged().collect {
                scrobbleManager?.listenBrainzEnabled = it
            }
        }
        scope.launch {
            dataStore.data.map { it[iad1tya.echo.music.constants.ListenBrainzTokenKey] ?: "" }.distinctUntilChanged().collect {
                scrobbleManager?.listenBrainzToken = it
            }
        }

        combine(playerVolume, isMuted) { volume, muted ->
            if (muted) 0f else volume
        }.collectLatest(scope) {
            player.volume = it * sleepFadeGain
        }

        playerVolume.debounce(1000).collect(scope) { volume ->
            dataStore.edit { settings ->
                settings[PlayerVolumeKey] = volume
            }
        }

        currentSong.debounce(1000).collect(scope) { song ->
            updateNotification()
            updateWidgetUI(player.isPlaying)
        }

        combine(
            currentMediaMetadata.distinctUntilChangedBy { it?.id },
            // DATA SAVER: no automatic lyrics fetch while ON (manual lookups in the UI still work).
            dataStore.data.map {
                val showLyrics = it[ShowLyricsKey] ?: false
                val dataSaver = it[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false
                if (dataSaver) false else showLyrics
            }.distinctUntilChanged(),
        ) { mediaMetadata, showLyrics ->
            mediaMetadata to showLyrics
        }.collectLatest(scope) { (mediaMetadata, showLyrics) ->
            if (showLyrics && mediaMetadata != null) {
                val stored = database.lyrics(mediaMetadata.id).first()
                if (stored == null) {
                    val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
                    database.query {
                        upsert(
                            LyricsEntity(
                                id = mediaMetadata.id,
                                lyrics = lyricsWithProvider.lyrics,
                                provider = lyricsWithProvider.provider,
                            ),
                        )
                    }
                } else {
                    // WRONG-SONG LYRICS REPAIR. A row that already exists is never re-fetched, so a
                    // lyric that LrcLib mis-matched by duration alone would stay wrong on this device
                    // forever - fixing the matcher does nothing for anyone who already hit the bug.
                    // Re-verify it once, here, at the moment it is about to be displayed. Rows that
                    // are already verified or that the user wrote themselves return immediately
                    // without a query or a request; see LyricsMatchRepair for the safety guards.
                    // Inside collectLatest, so skipping to another song cancels the check.
                    iad1tya.echo.music.lyrics.LyricsMatchRepair.verifyAndRepair(
                        database = database,
                        lyricsHelper = lyricsHelper,
                        mediaMetadata = mediaMetadata,
                        stored = stored,
                    )
                }
            }
        }

        dataStore.data
            .map { (it[SkipSilenceKey] ?: false) to (it[SkipSilenceInstantKey] ?: false) }
            .distinctUntilChanged()
            .collectLatest(scope) { (_, _) ->
                // Forced false: skipSilence interferes with Hi-Res playback and breaks video A/V sync.
                player.skipSilenceEnabled = false
                secondaryPlayer?.skipSilenceEnabled = false

                val enableInstant = false
                instantSilenceSkipEnabled.value = false

                playerSilenceProcessors.values.forEach { processor ->
                    processor.instantModeEnabled = enableInstant
                    if (!enableInstant) {
                        processor.resetTracking()
                    }
                }

                if (!enableInstant) {
                    silenceSkipJob?.cancel()
                }
            }

        combine(
            // Only re-run normalization when the LOUDNESS actually changes — not on every format-row write.
            // Liking a song triggers an auto-download that re-stores the FormatEntity; without this distinct
            // that re-store re-ran setupLoudnessEnhancer mid-song and re-applied the makeup → a sudden volume
            // jump + the limiter slamming (saturation / raspy voice). De-dup on the loudness fields kills it.
            currentFormat.distinctUntilChanged { a, b ->
                a?.id == b?.id &&
                    a?.loudnessDb == b?.loudnessDb &&
                    a?.perceptualLoudnessDb == b?.perceptualLoudnessDb
            },
            // Owner 2026-12-21: the old hidden «audioNormalization» key (its switch was removed) no longer turns the
            // levelling off: a stored false (an old backup) would leave quiet songs unraised with no way to see why.
            dataStore.data
                .map { true }
                .distinctUntilChanged(),
        ) { format, normalizeAudio ->
            format to normalizeAudio
        }.collectLatest(scope) { (format, normalizeAudio) ->
            normalizationEnabledHint = normalizeAudio // mirror to memory for the crossfade pre-level (Fix B)
            setupLoudnessEnhancer()
        }

        // Re-apply when the Safe Volume toggle changes so it takes effect live (mid-song), not just next track.
        scope.launch {
            // Tracks the PREVIOUS value so the preamp reset below fires only on a real user toggle.
            // This flow also emits once at startup with the CURRENT value: acting on that emission would
            // wipe the user's own preamp every single launch for anyone who keeps Safe Volume off.
            var previouslyEnabled: Boolean? = null
            dataStore.data
                .map { it[SafeVolumeEnabledKey] ?: true }
                .distinctUntilChanged()
                .collect { enabled ->
                    val wasEnabled = previouslyEnabled
                    previouslyEnabled = enabled
                    safeVolumePrefHint = enabled
                    // mirror for the crossfade pre-level; row 902: «Modo Fidelidad» keeps it off
                    safeVolumeEnabledHint = iad1tya.echo.music.playback.audio.FidelityMode.effective(
                        iad1tya.echo.music.playback.audio.FidelityMode.Stage.SAFE_VOLUME, enabled, fidelityModeHint,
                    )
                    setupLoudnessEnhancer()
                    if (wasEnabled == true && !enabled) resetEqPreamp()
                }
        }

        scope.launch {
            combine(
                dataStore.data.map { it[SpatialAudioEnabledKey] ?: false }.distinctUntilChanged(),
                dataStore.data.map { it[SpatialAudioProfileKey] ?: SpatialAudioProfile.WIDE_SURROUND.name }
                    .distinctUntilChanged(),
            ) { enabled, profileName -> enabled to profileName }
                .collect { (enabled, profileName) ->
                    spatialEnabledHint = enabled
                    spatialProfileNameHint = profileName
                    applySpatialFromPrefs()
                }
        }

        scope.launch {
            dataStore.data
                .map { it[iad1tya.echo.music.constants.TidalSimulationEnabledKey] ?: true }
                .distinctUntilChanged()
                .collect { enabled ->
                    tidalEnabledHint = enabled
                    applyTidalFromPrefs()
                }
        }

        scope.launch {
            dataStore.data
                .map { it[iad1tya.echo.music.constants.DeEsserEnabledKey] ?: iad1tya.echo.music.constants.DeEsserDefault }
                .distinctUntilChanged()
                .collect { enabled ->
                    deEsserEnabledHint = enabled
                    applyDeEsserFromPrefs()
                }
        }

        // Row 918: «Graves y agudos a volumen bajo» (Ajustes ▸ Sonido), off by default.
        scope.launch {
            combine(
                dataStore.data.map { it[iad1tya.echo.music.constants.LoudnessCompensationEnabledKey] ?: iad1tya.echo.music.constants.LoudnessCompensationDefault },
                dataStore.data.map { it[iad1tya.echo.music.constants.LoudnessCompensationIntensityKey] ?: iad1tya.echo.music.constants.LoudnessCompensationIntensityDefault },
            ) { on, intensity -> on to intensity }
                .distinctUntilChanged()
                .collect { (on, intensity) ->
                    loudnessCompHint = on
                    loudnessIntensityHint = intensity
                    applyLoudnessCompensationFromPrefs()
                }
        }

        // MASTERING toggles (glue compressor / output dither / phone-speaker sub-bass protection).
        scope.launch {
            combine(
                dataStore.data.map { it[iad1tya.echo.music.constants.GlueCompressorEnabledKey] ?: iad1tya.echo.music.constants.GlueCompressorDefault },
                dataStore.data.map { it[iad1tya.echo.music.constants.OutputDitherEnabledKey] ?: true },
                dataStore.data.map { it[iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey] ?: false },
            ) { compressor, dither, speaker -> Triple(compressor, dither, speaker) }
                .distinctUntilChanged()
                .collect { (compressor, dither, speaker) ->
                    glueCompressorHint = compressor
                    outputDitherHint = dither
                    speakerBassProtectHint = speaker
                    applyMasteringFromPrefs()
                }
        }

        // Row 920: «Graves para altavoces pequeños» (Ajustes ▸ Sonido). Event-driven: one emission per change.
        scope.launch {
            dataStore.data
                .map { it[iad1tya.echo.music.constants.VirtualBassEnabledKey] ?: iad1tya.echo.music.constants.VirtualBassDefault }
                .distinctUntilChanged()
                .collect { enabled ->
                    virtualBassHint = enabled
                    applyMasteringFromPrefs()
                }
        }

        // PLAN A3 — "Procesado en 32 bits" (Ajustes ▸ Sonido ▸ Masterización). Only mirrors the switch into
        // a hint: createRenderersFactory's sink reads it at its NEXT configure (the next track), so a change
        // never re-creates the AudioTrack under a playing song. Same key + same default constant as the
        // switch (Float32ProcessingDefaultParityTest).
        scope.launch {
            dataStore.data
                .map {
                    it[iad1tya.echo.music.constants.Float32ProcessingEnabledKey]
                        ?: iad1tya.echo.music.constants.Float32ProcessingDefault
                }
                .distinctUntilChanged()
                .collect { enabled -> float32ProcessingHint = enabled }
        }

        // Row 902 — «Modo Fidelidad» (Ajustes ▸ Sonido). Event-driven: one emission per change of the switch.
        scope.launch {
            dataStore.data
                .map { it[iad1tya.echo.music.constants.FidelityModeKey] ?: false }
                .distinctUntilChanged()
                .collect { on -> applyFidelityMode(on) }
        }

        // STEREO WIDTH + AUTO HEADROOM (owner directive 2026-09-13).
        scope.launch {
            combine(
                dataStore.data.map { it[iad1tya.echo.music.constants.StereoWidthKey] ?: 1f },
                dataStore.data.map { it[iad1tya.echo.music.constants.AutoHeadroomEnabledKey] ?: false },
            ) { width, headroom -> width to headroom }
                .distinctUntilChanged()
                .collectIndexed { index, (width, headroom) ->
                    // Row 915: the first emission only reads the saved setting (the hint starts false); refreshing
                    // there re-wrote a hand-trimmed preamp on every service start.
                    val headroomChanged = index > 0 && headroom != autoHeadroomHint
                    stereoWidthHint = width
                    autoHeadroomHint = headroom
                    applyMasteringFromPrefs()
                    // Row 915: a headphone's correction got its preamp for the headroom setting of that moment.
                    if (headroomChanged) refreshDeviceAutoEq()
                }
        }

        // NOTE (0.6.145): two collectors used to sit here, feeding AudioEnhanceProcessor.enabled and
        // JrDspAudioProcessor.config from DataStore. Both target classes are inert stubs — isActive()
        // returns false and NEITHER is ever inserted into any AudioProcessorChain (see
        // createRenderersFactory, which builds the chain from silence/eq/norm/limiter only) — so those
        // writes reached nothing at all, and no screen renders the keys any more (SoundSettings dropped
        // them). They mattered here because the OLD offload gate vetoed on those same keys, i.e. a dead
        // stub was holding the gate permanently shut. The gate below no longer consults them, so the
        // dead wiring is gone with it. The preference keys survive only inside SoundEffectsSnapshot
        // (backup/restore of raw values), which is unaffected.

        // AUDIO OFFLOAD GATE — reduced to terms backed by LIVE code (0.6.142).
        //
        // Offload hands the ENCODED stream to the DSP hardware: the decoder stops producing PCM on the CPU,
        // so no AudioProcessor runs at all. Anything that really processes audio must therefore veto it.
        //
        // The previous gate vetoed on a seven-term OR, four of whose terms named processors that DO NOTHING:
        //   AudioNormalizationKey  -> NormalizationGainAudioProcessor.isActive() == false (inert stub); the key
        //                             only writes the dead NormalizationGainAudioProcessor.gain /
        //                             TruePeakLimiterAudioProcessor.loudnessMakeup statics. Every path that
        //                             actually moves the volume is gated on safeVolumeEnabledHint, not on this.
        //   AuraSignatureToneEnabledKey + JrLoudness/JrExciter/JrStereoWidth/JrDialogue
        //                          -> JrDspAudioProcessor, which is an inert stub AND is never inserted into any
        //                             AudioProcessorChain (createRenderersFactory builds the chain from
        //                             silence/eq/norm/limiter only); MusicService just assigns its static config.
        //   AudioEnhanceEnabledKey -> AudioEnhanceProcessor.isActive() == false, also never in any chain.
        // Worse, the toggles for AudioNormalizationKey and AuraSignatureToneEnabledKey were removed from
        // SoundSettings, so both were pinned at their `true` default with no way back — the OR could never be
        // false and the "Audio offload" switch in PlayerSettings was a placebo for 100% of users.
        //
        // What survives, each verified to process audio for real:
        //   - Crossfade: two ExoPlayers plus continuous volume ramps, AND the sink-level PCM tap the
        //     level-based segue reads — none of which exist on an offloaded (still encoded) stream.
        //     Behaviour untouched; this is still the term the PlayerSettings copy refers to. Read as
        //     "crossfade is actually RUNNING", not "the key is set": High-Performance Mode force-disables
        //     crossfade at every live site (the crossfadeEnabled collector below ANDs !HighPerformanceMode,
        //     and scheduleCrossfade / onTailSilenceDetected / maybePrepareInstantVideoSwap each re-check
        //     highPerformanceModeHint), so under HPM no second player is ever built and the key alone is a
        //     dead veto — on exactly the weak devices offload helps most. The Listen Together room state,
        //     which also suppresses crossfade, is deliberately NOT read here: it flips mid-session and
        //     offload changes are a track re-selection, so a room join would cost an audible re-init for a
        //     saving that lasts as long as the room. Vetoing through it is the conservative direction.
        //   - Safe Volume: a LIVE native Superpowered stage (applySafeVolume -> setSafeVolume) inside
        //     CustomEqualizerAudioProcessor. Default ON.
        //   - The EQ actually being active. This is NOT a preference key — the DSP source of truth is the
        //     eqProfileRepository profile the collector above feeds to applyProfile()/disable(). The old gate
        //     never mentioned the EQ at all and only shielded it by accident, through the dead
        //     AuraSignatureToneEnabledKey term. Reading the repository makes the veto explicit and, because
        //     these are hot Flows, re-evaluates the moment the user changes or clears the profile mid-session
        //     (the DataStore flows do the same for crossfade and Safe Volume — this gate is never stale).
        //     That ONE term also covers the EQ PREAMP and the DE-ESSER, and it has to: in
        //     SuperpoweredBridge.processAudio the preamp (frontGain) and the de-esser both live INSIDE the
        //     runEq branch, and neither has a toggle of its own — the preamp is a field of the profile, and
        //     the de-esser is unconditional whenever the EQ is on. A FLAT profile therefore still processes,
        //     which is why the term is "a profile is applied", not "the profile is audibly non-flat".
        //   - Silence / tail detection needs NO term: tailDetectEnabled is armed only by scheduleCrossfade,
        //     downstream of its `if (!crossfadeEnabled ...) return`, and instant skip-silence is hardcoded
        //     off — so it cannot be running while the crossfade term is false. Anything that ever arms tail
        //     detection WITHOUT crossfade has to add a term here, or it will measure encoded garbage.
        //
        // INTERACTION WITH THE hiResDsp FLOAT TAKEOVER (createRenderersFactory's ForwardingAudioSink): the two
        // are mutually exclusive BY CONSTRUCTION and cannot both claim the stream. The takeover only arms when
        // MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType; an offloaded track reaches the sink still encoded
        // (audio/mp4a-latm, audio/opus, ...), so SinkDspRouting.route returns PASSTHROUGH, hiResDsp stays null
        // and the takeover does not run. Offload OFF -> the decoder emits raw PCM and the EQ runs either in
        // media3's int16 chain or, on hi-res float (and on 16-bit with plan A3's opt-in switch), in the
        // takeover. So "offload ON" always means "no DSP wanted", which
        // is exactly what this gate now guarantees. Getting this wrong in either direction would silently
        // bypass the EQ again — the bug the takeover was added to fix.
        //
        // This gate decides only the offload MODE. What the app needs offload to be CAPABLE of —
        // gapless always, speed change while tempo/pitch are non-default — is folded in by
        // setOffloadEnabled itself, which reads the player's current playback parameters on every
        // call. That keeps this collector and the onPlaybackParametersChanged re-publish from ever
        // producing two different requests, and it can only make the selector refuse offload, never
        // accept it where this gate said no.
        //
        // The predicate itself lives in AudioOffloadGate (playback/audio) instead of in this lambda, for
        // the same reason CrossfadeMath and CrossfadeLyricsPin were lifted out: a decision that can
        // silence the EQ has to be unit-testable, and nothing inside MusicService is. This collector is
        // now only plumbing — flows in, publication out.
        //   - Spatial audio: a LIVE native Superpowered stage (applySpatial -> setSpatial) inside
        //     CustomEqualizerAudioProcessor. Default OFF. When on it must veto offload or the EQ
        //     screen's spatial switch would be a placebo.
        combine(
            dataStore.data.map { it[AudioOffload] ?: false }.distinctUntilChanged(),
            dataStore.data.map { p ->
                (p[CrossfadeEnabledKey] ?: false) to
                    (p[iad1tya.echo.music.constants.HighPerformanceModeKey] ?: false)
            }.distinctUntilChanged(),
            // Owner 2026-12-21 (UpwardLeveling): with Volumen seguro off the same stage still raises quiet songs, so it
            // vetoes offload too, except in Modo Fidelidad, where nothing is levelled.
            dataStore.data.map {
                (it[SafeVolumeEnabledKey] ?: true) || !(it[iad1tya.echo.music.constants.FidelityModeKey] ?: false)
            }.distinctUntilChanged(),
            combine(
                eqProfileRepository.activeProfile,
                eqProfileRepository.unsavedProfile,
            ) { active, unsaved -> (unsaved ?: active) != null }.distinctUntilChanged(),
            // The mastering compressor, speaker protection and stereo width process PCM too: while any is ON,
            // offload must be refused or its switch would be a placebo on the offloaded (still encoded)
            // stream. Spatial and the Tidal signature are kept apart (row 714): EqBypass.toneStages bypasses
            // them while the EQ is off, so they only count through AudioOffloadGate.eqToneStagesLive.
            combine(
                dataStore.data.map { it[SpatialAudioEnabledKey] ?: false }.distinctUntilChanged(),
                dataStore.data.map { it[iad1tya.echo.music.constants.TidalSimulationEnabledKey] ?: true }.distinctUntilChanged(),
                dataStore.data.map { it[iad1tya.echo.music.constants.GlueCompressorEnabledKey] ?: iad1tya.echo.music.constants.GlueCompressorDefault }.distinctUntilChanged(),
                // Row 920: the psychoacoustic bass processes PCM too (paired with the speaker protection: five sources max).
                dataStore.data.map {
                    (it[iad1tya.echo.music.constants.SpeakerBassProtectEnabledKey] ?: false) ||
                        (it[iad1tya.echo.music.constants.VirtualBassEnabledKey] ?: iad1tya.echo.music.constants.VirtualBassDefault)
                }.distinctUntilChanged(),
                // Row 918: the low-volume loudness stage processes PCM too (paired with the stereo width).
                dataStore.data.map {
                    (it[iad1tya.echo.music.constants.StereoWidthKey] ?: 1f) != 1f ||
                        (it[iad1tya.echo.music.constants.LoudnessCompensationEnabledKey] ?: iad1tya.echo.music.constants.LoudnessCompensationDefault)
                }.distinctUntilChanged(),
            ) { spatial, tidal, compressor, speaker, width -> (spatial to tidal) to (compressor || speaker || width) }
                // Emparejado con la sala en vez de como sexta fuente: `combine` se queda sin
                // sobrecargas en cinco, y el par mantiene el bloque de arriba tal cual estaba.
                .let { dsp ->
                    combine(
                        dsp,
                        listenTogetherManager.session.state.map { it.inRoom }.distinctUntilChanged(),
                        // Row 1200: «Recuperar agudos» works on the decoded PCM (paused, and so no veto, under Fidelidad).
                        dataStore.data.map {
                            (it[iad1tya.echo.music.constants.HighFrequencyRestorationKey] ?: iad1tya.echo.music.constants.HighFrequencyRestorationDefault) &&
                                !(it[iad1tya.echo.music.constants.FidelityModeKey] ?: false)
                        }.distinctUntilChanged(),
                        // Row 1229: music on the phone speaker, where the cap acts (the route only: volume keys never
                        // change the offload decision, review 4).
                        iad1tya.echo.music.playback.audio.SpeakerVolumeCap.onSpeakerRoute,
                    ) { (tone, mastering), inRoom, highFrequency, speakerCap ->
                        Triple(tone, mastering, inRoom) to (highFrequency to speakerCap)
                    }
                },
        ) { offloadPref, (crossfadeKey, perfMode), safeVolume, eqActive, (dspState, pcmStages) ->
            val (tone, mastering, inRoom) = dspState
            val (highFrequency, speakerCap) = pcmStages
            AudioOffloadGate.allowOffload(
                AudioOffloadGate.Inputs(
                    userWantsOffload = offloadPref,
                    crossfadeEnabled = crossfadeKey,
                    highPerformanceMode = perfMode,
                    safeVolumeEnabled = safeVolume,
                    equalizerActive = eqActive,
                    spatialEnabled = AudioOffloadGate.eqToneStagesLive(eqActive, tone.first, tone.second),
                    listenTogetherActive = inRoom,
                    masteringActive = mastering,
                    highFrequencyRestorationActive = highFrequency,
                    speakerVolumeCapActive = speakerCap,
                ),
            )
        }.distinctUntilChanged()
        .collectLatest(scope) { useOffload ->
            publishOffloadDecision(useOffload)
        }

        // P33 — keep the memory mirrors for the player-thread hot paths (onMediaItemTransition /
        // onPlaybackStatsReady) in sync, so those callbacks read a @Volatile field instead of a blocking
        // runBlocking DataStore read on the main thread. Same defaults as the original dataStore.get calls.
        scope.launch {
            dataStore.data.collect { prefs ->
                disableLoadMoreWhenRepeatAllHint = prefs[DisableLoadMoreWhenRepeatAllKey] ?: false
                val previousQueueOfferEnabled = prefs[PreviousQueueOfferKey] ?: true
                previousQueueOfferEnabledHint = previousQueueOfferEnabled
                // Turning the switch OFF must also retire an offer already armed: leaving it live would
                // hand him a prompt he just asked never to see. (This collector is on the Main scope, the
                // same thread that writes the snapshot in playQueue.)
                if (!previousQueueOfferEnabled && previousQueueSnapshot != null) {
                    dismissPreviousQueueOffer()
                }
                fadeOnManualChangeHint = prefs[iad1tya.echo.music.constants.FadeOnManualChangeKey] ?: true
                queueFocusHint = SmartQueueFocus.of(prefs[iad1tya.echo.music.constants.SmartQueueFocusKey])
                persistentQueueHint = prefs[PersistentQueueKey] ?: true
                historyDurationMsHint = (prefs[HistoryDuration]?.times(1000f)) ?: 30000f
                pauseListenHistoryHint = prefs[PauseListenHistoryKey] ?: false
                // ON by default (owner directive 2026-09-14): the listen history YouTube receives is what
                // tunes its home feed and radios, which this app plays from. The user can still turn it off.
                sendPlaybackMetricsHint = prefs[iad1tya.echo.music.constants.SendPlaybackMetricsKey] ?: true
                highPerformanceModeHint = prefs[iad1tya.echo.music.constants.HighPerformanceModeKey] ?: false
            }
        }



        combine(
            dataStore.data.map { prefs ->
                Triple(
                    // High-Performance Mode disables crossfade: it runs a SECOND ExoPlayer (double decode) per
                    // transition — the biggest CPU/RAM cost left on weak/TV/car devices. Transitions become hard cuts.
                    // DATA SAVER (super-audit 2026-09-04): the crossfade preload resolves + buffers the
                    // NEXT song ~15s early even under Data Saver — the largest invisible spender while
                    // the switch promises "desactiva precarga". Under Data Saver the crossfade keeps its
                    // UX (the swap still blends what already sounds) but the collector stops arming the
                    // preload job, exactly like preloadUpcomingItems does.
                    (prefs[CrossfadeEnabledKey] ?: false) &&
                        !(prefs[iad1tya.echo.music.constants.HighPerformanceModeKey] ?: false) &&
                        !(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false) &&
                        // Row 902: «Modo Fidelidad» never blends two tracks (FidelityMode.Stage.CROSSFADE).
                        !(prefs[iad1tya.echo.music.constants.FidelityModeKey] ?: false),
                    prefs[CrossfadeDurationKey] ?: iad1tya.echo.music.constants.CrossfadeDefaultSeconds,
                    prefs[CrossfadeGaplessKey] ?: false
                )
            },
            // Crossfade overlaps two tracks for seconds, which drifts a room apart at every
            // transition (SimpMusic suppresses it via `crossfadeSuppressed` on the player; this
            // app keeps the same rule through the room state — the shared collector below just
            // turns the user's crossfade OFF while a room is live, leaving their setting untouched).
            // `.map { it.inRoom }` keeps the OLD nullability semantics: the new state object is
            // never null, so a bare `roomState == null` here would read as ALWAYS false and the
            // crossfade would stay on inside a room (a placebo — the exact "switch that does
            // nothing" this registry forbids, filas 90/96).
            listenTogetherManager.session.state.map { it.inRoom }
        ) { (enabled, duration, gapless), inRoom ->
            Triple(enabled && !inRoom, duration, gapless)
        }
            .distinctUntilChanged()
            .collect(scope) { (enabled, duration, gapless) ->
                crossfadeEnabled = enabled
                crossfadeDuration = duration * 1000f 
                crossfadeGapless = gapless
            }
        dataStore.data.map { it[iad1tya.echo.music.constants.CrossfadeDjTransitionKey] ?: false }
            .distinctUntilChanged()
            .collect(scope) { crossfadeDjHint = it } // row 1180
        // Row 1201: the sink taps feed the «Forma de onda» bar only while that style is the one selected.
        dataStore.data.map { it[iad1tya.echo.music.constants.SliderStyleKey] == iad1tya.echo.music.constants.SliderStyle.WAVEFORM.name }
            .distinctUntilChanged()
            .collect(scope) { iad1tya.echo.music.playback.waveseek.WaveSeekTap.enabled = it }
        dataStore.data.map { it[iad1tya.echo.music.constants.HighFrequencyRestorationKey] ?: iad1tya.echo.music.constants.HighFrequencyRestorationDefault }
            .distinctUntilChanged()
            .collect(scope) { on ->
                highFrequencyRestorationHint = on
                Timber.tag("HighFreqRestore").i("switch %s", if (on) "on" else "off") // row 1200
            }


        loadSongsBeforeFromHistory()
        scope.launch(Dispatchers.IO) {
            loadPersistedNoRepeat()
            recentlyPlayedIds()
            everPlayedIds()
            everPlayedKeys()
        }
        // Row 1651: the dead-song twins saved by the last run, in the profile's own folder.
        scope.launch(Dispatchers.IO) { sameSongTwinMemory.load() }
        // Row 1639: the first Keystore open of the stored license key (and its one-time migration) happens here, off the main
        // thread, before a play from the car or a widget asks playbackBlocked on it. Nothing is logged.
        scope.launch(Dispatchers.IO) { runCatching { iad1tya.echo.music.license.LicenseManager.storedKey(this@MusicService) } }
        // Registry 765: one-time repair of Listen Together durations stored in milliseconds (flag-gated, off main).
        scope.launch(Dispatchers.IO) { runCatching { iad1tya.echo.music.listentogether.RoomDurationRepair.runOnce(this@MusicService, database) } }
        // Registry 764: not persistentQueueHint — its collector has not emitted yet here, and a default of true would
        // restore a queue the user turned off. The snapshot is exact (blocking read only before its first emission).
        var playerStateRestoreLaunched = false
        if (dataStore.getNonBlocking(PersistentQueueKey, true)) {
            val queueFile = profileFilesDir.resolve(PERSISTENT_QUEUE_FILE)
            if (queueFile.exists()) {
                runCatching {
                    queueFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistQueue
                        }
                    }
                }.onSuccess { queue ->
                    runCatching {
                        
                        val restoredQueue = queue.toQueue()
                        // Hand-off to the player-STATE restore below: it must apply the fresh index and
                        // shuffle to THIS queue once its items have landed, and to nothing else.
                        pendingRestoreQueue = restoredQueue
                        // Owner 2026-12-06: the offline switch saved with this queue, read on IO, taken back once it lands.
                        if (profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_FILE).exists()) {
                            val read = kotlinx.coroutines.CompletableDeferred<SavedOfflineSwap?>()
                            pendingOfflineSwapAdoption = PendingOfflineSwapAdoption(restoredQueue, read)
                            scope.launch(Dispatchers.IO) {
                                read.complete(runCatching { readSavedOfflineSwap(OfflineQueuePlan.queueFingerprint(queue.items.map { it.id })) }.getOrNull())
                            }
                        }

                        scope.launch {
                            playerInitialized.first { it }
                            if (isActive) {
                                playQueue(
                                    queue = restoredQueue,
                                    playWhenReady = false,
                                    // FIX A (#27): RESTORE — set items + seek but do NOT prepare; leave the
                                    // player IDLE so a boot-time BT/widget PLAY can't cold-start it. Prepared
                                    // lazily on the first genuine in-app play (PlayerConnection.play /
                                    // togglePlayPause / seek all prepare an IDLE player).
                                    isRestore = true,
                                )
                            }
                        }
                    }.onFailure { error ->
                        Timber.tag(TAG).w(error, "Failed to restore persisted queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read persisted queue, clearing data")
                    clearPersistedQueueFiles()
                }
            }

            val automixFile = profileFilesDir.resolve(PERSISTENT_AUTOMIX_FILE)
            if (automixFile.exists()) {
                runCatching {
                    automixFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistQueue
                        }
                    }
                }.onSuccess { queue ->
                    runCatching {
                        automixItems.value = queue.items.map { it.toMediaItem() }
                    }.onFailure { error ->
                        Timber.tag(TAG).w(error, "Failed to restore automix queue, clearing data")
                        clearPersistedQueueFiles()
                    }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read automix queue, clearing data")
                    clearPersistedQueueFiles()
                }
            }

            
            val playerStateFile = profileFilesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)
            if (playerStateFile.exists()) {
                runCatching {
                    playerStateFile.inputStream().use { fis ->
                        ObjectInputStream(fis).use { oos ->
                            oos.readObject() as PersistPlayerState
                        }
                    }
                }.onSuccess { playerState ->
                    
                    playerStateRestoreLaunched = true
                    scope.launch {
                        delay(1000) 
                        // WAIT FOR THE RESTORED QUEUE TO LAND (owner 2026-10-04: "puse mis Me gusta — más de
                        // 5000 — en aleatorio y tras unas 100 canciones se volvieron a repetir otra vez desde
                        // el inicio"). The 1 s above was the ONLY synchronisation with the queue restore,
                        // which loads its items asynchronously (playQueue → getInitialStatus on IO → filters
                        // → setMediaItems). On a big list at a cold start that can take longer than a second,
                        // and when it did, `currentMediaItemIndex < player.mediaItemCount` below read 0 items
                        // and SKIPPED the seek — so playback resumed at the index stored in the QUEUE file,
                        // which is only rewritten when the queue CHANGES (never on a plain advance). In a
                        // shuffled 5000-song list nothing changes the queue, so that index is the song the
                        // session STARTED with: after the system killed the app, the music came back "desde
                        // el inicio". Bounded wait (polls only at boot, at most RESTORE_STATE_WAIT_MS),
                        // and it ends at once if the user starts something else meanwhile.
                        val restoring = pendingRestoreQueue
                        val waitStart = android.os.SystemClock.elapsedRealtime()
                        if (restoring != null) {
                            withTimeoutOrNull(RESTORE_STATE_WAIT_MS) {
                                // EmptyQueue: the restore's own playQueue has not even started yet.
                                while (player.mediaItemCount == 0 &&
                                    (currentQueue === restoring || currentQueue === EmptyQueue)
                                ) delay(100)
                            }
                        }
                        pendingRestoreQueue = null
                        // The saved index and shuffle flag describe the RESTORED queue. If the user already
                        // started another one while we waited, they are not his any more.
                        val stateStillApplies = restoring == null || currentQueue === restoring ||
                            currentQueue === EmptyQueue
                        // Counts only (AGENTS.md rule 4).
                        Timber.tag(TAG).i(
                            "RESTORE_STATE waited=%dms items=%d applies=%b",
                            android.os.SystemClock.elapsedRealtime() - waitStart,
                            player.mediaItemCount,
                            stateStillApplies,
                        )
                        
                        // Same repair on queue restore: a near-0 persisted volume = the old capture bug.
                        // isNaN: coerceIn propagates NaN (every comparison is false), so a corrupt persisted
                        // volume stuck the player silent/lowered forever — same repair as the boot read.
                        playerVolume.value = playerState.volume.let { if (it.isNaN() || it < 0.05f) 1f else it.coerceIn(0f, 1f) }

                        
                        // Two indices disagree here, and the intuitive choice is the WRONG one.
                        //
                        // The player's current index came from the QUEUE file, which is only rewritten when
                        // the timeline actually changes (0.6.139 stopped rewriting it every 10 s). This
                        // state file is written every ~10 s, so ITS index is the fresher one — it names the
                        // song that was really playing. Preferring the "anchored" index therefore resumes
                        // on an EARLIER song, which is worse than the filter skew it was meant to avoid.
                        //
                        // So: keep using the fresher saved index. The residual skew (filters dropping items
                        // BEFORE the current song shift this index by k) is bounded and pre-existing;
                        // fixing it properly means persisting the current song's ID and anchoring by id,
                        // which is a change to the persisted format and belongs in its own release.
                        if (stateStillApplies && playerState.currentMediaItemIndex < player.mediaItemCount) {
                            player.seekTo(playerState.currentMediaItemIndex, playerState.currentPosition)
                        }

                        // Restore shuffle from the PER-QUEUE snapshot, not from ShuffleModeKey.
                        //
                        // ShuffleModeKey stores the user's last TOGGLE, which is deliberately no longer
                        // overwritten by the programmatic per-queue reset — otherwise the app's own reset
                        // erased the remembered preference. But that makes it the wrong source here: turn
                        // shuffle on for playlist A, then start playlist B (correctly un-shuffled), play B in
                        // order, kill the app — and a boot-time read of ShuffleModeKey would bring B back
                        // SHUFFLED, which the user never asked for.
                        //
                        // playerState already carries the shuffle state of THIS queue (persisted on every
                        // queue change and every 10s of playback) and was being written and then ignored.
                        // Setting it here also lands AFTER the queue is populated, so the listener can
                        // actually build a shuffle order — the boot-time read runs while the player is still
                        // empty, where onShuffleModeEnabledChanged early-returns on mediaItemCount == 0.
                        //
                        // …but landing after the queue is populated is NOT sufficient on its own: media3
                        // ignores setShuffleModeEnabled when the value is unchanged, so it fires no event.
                        // On a restore the flag is ALREADY true (the boot read set it from ShuffleModeKey,
                        // and playQueue deliberately skips its reset-to-false when isRestore), so assigning
                        // true here was a silent no-op and the shuffle session never started: empty played
                        // set, media3's own random order, and the persistent memory sitting unread in the
                        // DB — i.e. songs heard yesterday coming straight back. Start it explicitly when
                        // the assignment cannot fire the listener itself.
                        if (stateStillApplies && dataStore.get(RememberShuffleAndRepeatKey, true)) {
                            val wanted = playerState.shuffleModeEnabled
                            val listenerWillFire = player.shuffleModeEnabled != wanted
                            // Restoring shuffle is the APP re-installing a previous state, not the user
                            // re-activating it — and only the latter may reset a finished list's memory.
                            // Covers both deliveries: the listener (media3 dispatches it synchronously
                            // inside the assignment) and the explicit call for the silent no-op case.
                            suppressShuffleActivationReset = true
                            try {
                                player.shuffleModeEnabled = wanted
                                if (wanted && !listenerWillFire) beginShuffleSession(isUserActivation = false)
                            } finally {
                                suppressShuffleActivationReset = false
                            }
                        }
                    }.invokeOnCompletion { playerStateRestoreDone.value = true }
                }.onFailure { error ->
                    Timber.tag(TAG).w(error, "Failed to read player state, clearing data")
                    // C3 — only the unreadable player-state file. The queue file is fine (it was read above)
                    // and is rewritten only when the queue changes, so deleting it too lost the user's queue
                    // on the next start whenever this small, frequently-written file was torn.
                    runCatching { profileFilesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete() }
                }
            }
        }
        if (!playerStateRestoreLaunched) playerStateRestoreDone.value = true

        
        // #55 (battery/heat): this tick is deliberately NOT gated on isPlaying — a queue edited while paused
        // must still survive a kill — but saveQueueToDisk() serializes THREE full object graphs with
        // ObjectOutputStream, and re-running that every 30s for the entire life of the service (paused, screen
        // off, forever) on an unchanged queue was pure CPU + flash wear. Skip when nothing changed instead.
        scope.launch {
            while (isActive) {
                delay(30.seconds)
                saveNoRepeatMemory()
                if (dataStore.getNonBlocking(PersistentQueueKey, true) && queueDirty) {
                    queueDirty = false
                    saveQueueToDisk()
                }
            }
        }

    }

    internal fun createExoPlayer(isSecondary: Boolean = false): ExoPlayer {
        // The Context is what lets the processor resolve the Superpowered licence key, which is bound to
        // this app's signing certificate (see SuperpoweredLicense). It keeps only applicationContext.
        val eqProcessor = CustomEqualizerAudioProcessor(this)
        equalizerService.addAudioProcessor(eqProcessor)
        // Row 902: under «Modo Fidelidad» a new processor starts off (before any audio reaches it).
        if (fidelityModeHint) eqProcessor.disable()

        val silenceProcessor = iad1tya.echo.music.playback.audio.SilenceDetectorAudioProcessor {
            // TAIL DETECTION → early crossfade. Fires on the audio pipeline thread, ONLY while
            // tailDetectEnabled (armed exclusively for the CURRENT player during the final stretch — up
            // to ~30s — by scheduleCrossfade's tail-arm job; the secondary player is never armed). Two
            // tiers, told apart on the Main hop: true silence (dead tail) and "musical end" (~-25 dBFS,
            // the mastered fade-out) — either way the fade starts at the end of the MUSIC, not the FILE.
            // (The old lambda was a dead debug log; the skip-silence feature itself remains hardcoded OFF.)
            scope.launch { onTailSilenceDetected() }
        }
        val normProcessor = iad1tya.echo.music.eq.audio.NormalizationGainAudioProcessor()
        val limiterProcessor = iad1tya.echo.music.eq.audio.TruePeakLimiterAudioProcessor()
        // Row 1180: «Transición DJ». In the pipeline unless «Modo Fidelidad» (read per track); idle it hands buffers on
        // uncopied, and the switch is read when a fade arms it.
        val djFilter = iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor { !fidelityModeHint }
        // Row 1200: «Recuperar agudos». In the pipeline unless «Modo Fidelidad» (read per track); off, on a lossless source
        // or on a full-band track it hands buffers on uncopied. The switch and Fidelidad are read again on every block.
        val highFrequencyRestorer = iad1tya.echo.music.playback.audio.HighFrequencyRestorationAudioProcessor(
            fidelity = { fidelityModeHint },
            switchOn = { highFrequencyRestorationHint },
        )

        // High-Performance Mode trims ONLY the max-buffer + byte ceiling (less RAM on weak/TV/car devices).
        // Min-buffer, rebuffer and prioritizeTimeOverSizeThresholds are left untouched so hi-res/FLAC never
        // regresses into the "buffer full / empty time buffer" micro-stall described below.
        // The SMALL (light) buffer profile must cover genuinely low-end HARDWARE too, not only when the
        // High-Performance toggle is on. A low-RAM device left on the heavy 64MB/120s profile gets reaped by
        // the Low-Memory-Killer mid-song and restarts paused. So use the small profile when the toggle is on,
        // OR the effective device tier is ULTRA/LOW, OR the OS flags the device as low-RAM. (effectiveTier
        // already maps a low-RAM device to LOW, and returns ULTRA when the toggle is on; the extra checks are
        // explicit and defensive.)
        val perfMode = iad1tya.echo.music.utils.PerformanceMode.isOn(this)
        val effectiveTier = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this)
        val isLowRamDevice =
            (getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
        val useSmallBuffer = perfMode ||
            effectiveTier == iad1tya.echo.music.utils.DeviceTier.ULTRA ||
            effectiveTier == iad1tya.echo.music.utils.DeviceTier.LOW ||
            isLowRamDevice
        // SIMPMUSIC BUFFER MODEL (owner report 2026-09-04: "solo cargan hasta la MITAD del buffer
        // y no continúa hasta que la canción ya va por la mitad"). The old 50s-min/120s-max had
        // a DEAD ZONE: ExoPlayer fills 120s (exactly half a typical song), STOPS loading while
        // buffered ≥ 50s, and only resumes at ~80% of the track — decoded from the media3 1.10.1
        // bytecode (shouldContinueLoading: Case B stop at max, Case A resume at min, hysteresis
        // "unchanged" in between). It also left HALF a song in the listen-cache when the user
        // skipped before the tail fetched. SimpMusic (the reference, CrossfadeExoPlayerAdapter
        // :571-578) uses min = max = DEFAULT_*_BUFFER_MS * 4 = 200s: with min == max the dead
        // zone cannot exist — the moment the buffer drains below 200s (seconds after playback
        // starts) loading resumes, so any normal song completes on disk within moments and the
        // listen-cache gets the WHOLE track. Aura keeps its device tiers: 200s on standard
        // devices, 120s on small-buffer ones (perf-mode/ULTRA/LOW/lowRAM) so low-RAM hardware
        // never risks OOM — the dead zone dies in both tiers because min == max.
        // Lean profile (registry 395): the cap is on TIME, and with min == max and prioritizeTimeOverSizeThresholds the byte
        // cap below never wins — so 120 s of a FLAC 24/96 stream is ~45 MB of heap PER PLAYER (and a crossfade has two).
        // 60 s is above ExoPlayer's own default (50 s) and halves that on the 1-3 GB phones that get reaped by the
        // low-memory killer. min == max stays: the dead zone documented above does not come back.
        val maxBufferMs = if (useSmallBuffer) 60_000 else 200_000
        val targetBufferBytes = if (useSmallBuffer) 32 * 1024 * 1024 else 64 * 1024 * 1024
        // Music-VIDEO quality adapts to the device so switching to video never overwhelms a weak TV box / low-end
        // phone. This caps ONLY the video track the ABR selects (audio is untouched, and it's a no-op for
        // audio-only playback), so it keeps gama-baja/TV optimized without harming Hi-Res audio.
        // ALIGNMENT: on a TV form factor the video path can request up to 1080p (1920 wide, via
        // videoModeMaxHeight). A 1280 cap (1080 tall but 1920 wide) would silently REJECT that track → no video
        // renders and it looks like an endless network stall. So on TV, raise the ULTRA/LOW cap to 1920 so the
        // bandwidth-chosen height (≤1080) is always selectable; non-TV low-tier keeps the tighter 1280 cap.
        val isTv = iad1tya.echo.music.utils.DeviceForm.isTelevision(this)
        // Tier table characterization-locked in VideoModePlanning.maxVideoDimForTier (the TV 1920
        // raise keeps the bandwidth-chosen 1080 track selectable — never silently rejected).
        val maxVideoDim = VideoModePlanning.maxVideoDimForTier(effectiveTier, isTv)
        val videoTrackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(this).apply {
            parameters = buildUponParameters().setMaxVideoSize(maxVideoDim, maxVideoDim).build()
        }
        val player = ExoPlayer.Builder(this)
            // media3 1.11 turns dynamic scheduling ON by default (row 335). Pinned OFF so the upgrade beta
            // changes nothing but media3's own fixes; enabling it (fewer CPU wakeups) is its own measured
            // item, because it interacts with the hiResDsp "not consumed" return in the sink above.
            .experimentalSetDynamicSchedulingEnabled(false)
            .setMediaSourceFactory(createMediaSourceFactory())
            .setTrackSelector(videoTrackSelector)
            .setRenderersFactory(
                createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),
            )
            .setLoadControl(
                DefaultLoadControl.Builder()
                    // Row 1280: the STREAMING setters, so a local file (media3 1.11.1 tells it by the item's URI scheme:
                    // file, content, data, android.resource, rawresource, asset — DefaultLoadControl.isLocalPlayback) is not held
                    // to the 200 s that only exist for the network and the listen-cache (row 209). With the generic setters media3
                    // copied these values onto local playback too (Builder.build, onlyGenericConfigurationMethodsCalled).
                    .setBufferDurationsMsForStreaming(
                        // min == max (SimpMusic model, see the buffer-model note above): no dead
                        // zone, loading resumes the instant the buffer drains below the cap.
                        maxBufferMs,
                        // 200s max buffer (SimpMusic model): enough lead to ride out connectivity
                        // drops AND complete normal songs on disk so the listen-cache gets the
                        // whole track. The byte cap + prioritizeTimeOverSizeThresholds(true) below
                        // still guard hi-res/FLAC RAM; small-buffer devices get 120s. (The old
                        // 600s + 32MB + prioritize(false) micro-stall bug is documented below in
                        // the targetBufferBytes note and stays fixed.)
                        maxBufferMs,
                        // Songs must start as soon as the first packets arrive. 2.5–4s was a video-merge
                        // cushion that made every skip feel late. Keep a short start gate; rebuffer still
                        // waits longer so a stall does not ping-pong STATE_BUFFERING.
                        if (useSmallBuffer) 400 else 700,
                        if (useSmallBuffer) 1_500 else 2_000,
                    )
                    // 64MB byte ceiling guards against OOM with multiple pre-loaded/crossfade players,
                    // but prioritizeTimeOverSizeThresholds(true) lets the TIME buffer win so the min/max
                    // duration is actually honored for hi-res streams instead of being clipped to the byte cap.
                    // (High-Performance Mode uses 32MB.)
                    .setTargetBufferBytes(targetBufferBytes)
                    .setPrioritizeTimeOverSizeThresholdsForStreaming(true)
                    // Row 1280: a local file buffers media3's own default (DEFAULT_MIN/MAX_BUFFER_MS, 50 s, still min == max so
                    // no dead zone) with the same start gates; time still wins over the byte cap, as for streaming.
                    .setBufferDurationsMsForLocalPlayback(
                        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
                        DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,
                        if (useSmallBuffer) 400 else 700,
                        if (useSmallBuffer) 1_500 else 2_000,
                    )
                    .setPrioritizeTimeOverSizeThresholdsForLocalPlayback(true)
                    .build(),
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            .setSeekBackIncrementMs(5000)
            .setSeekForwardIncrementMs(5000)
            .setDeviceVolumeControlEnabled(true)
            .build()

        playerEqProcessors[player] = eqProcessor
        if (!isSecondary) currentEqProcessor = eqProcessor
        playerSilenceProcessors[player] = silenceProcessor
        playerNormProcessors[player] = normProcessor
        playerLimiterProcessors[player] = limiterProcessor
        playerDjFilters[player] = djFilter
        iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.bindPlayer(player, silenceProcessor) // row 1201
        applySpatialFromPrefs()
        applyTidalFromPrefs()
        applyDeEsserFromPrefs()
        applyMasteringFromPrefs()
        eqProcessor.applyLoudnessCompensation(loudnessGains) // row 918

        player.apply {
                setOffloadEnabled(audioOffloadHint)
                skipSilenceEnabled = false
                // The crossfade secondary player must NOT register the service listener here: it gets its
                // own secondaryPlayerListener in prepareSecondaryPlayer, and performCrossfadeSwap re-adds the
                // service listener at swap time (nextPlayer.addListener(this)). Registering it here too
                // double-registered the listener AND — via the _playerFlow publish below — pointed
                // PlayerConnection at the empty, playWhenReady=false secondary mid-transition, flipping the
                // play/pause button to "paused" until the swap landed. (Bug A-1)
                if (!isSecondary) addListener(this@MusicService)
                addAnalyticsListener(PlaybackStatsListener(false, this@MusicService))
                addAnalyticsListener(audioTrackDiagnosticsListener)
                // Row 1200: the decoder's input format tells the processor which codec each new stream (period) comes from.
                addAnalyticsListener(object : AnalyticsListener {
                    override fun onAudioInputFormatChanged(
                        eventTime: AnalyticsListener.EventTime,
                        format: androidx.media3.common.Format,
                        decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
                    ) = highFrequencyRestorer.onSourceFormat(eventTime.mediaPeriodId?.periodUid, format.sampleMimeType)
                })
                // Debug-only video-swap latency probe (see videoSwapDebugListener). Registered on every
                // player instance so it survives the crossfade publish of a new main player; it only logs
                // while a measurement window is armed (videoSwapT0 != 0) and is absent on release builds.
                if (iad1tya.echo.music.BuildConfig.DEBUG) addAnalyticsListener(videoSwapDebugListener)
            }
        // Only the ACTIVE player is published. Publishing the secondary (item-less, paused) made
        // PlayerConnection.updateAttachedPlayer re-read playbackState/playWhenReady from an empty player.
        // performCrossfadeSwap publishes the new active player itself once the swap completes.
        if (!isSecondary) _playerFlow.value = player
        return player
    }

    private fun setupAudioFocusRequest() {
        audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { focusChange ->
                handleAudioFocusChange(focusChange)
            }
            .setAcceptsDelayedFocusGain(true)
            .build()
    }

    private fun handleAudioFocusChange(focusChange: Int) {
        // Decision table lives in AudioFocusPolicy (pure, characterized by AudioFocusPolicyTest,
        // HALLAZGO-031): no loss branch abandons the focus request — abandoning on LOSS
        // unregistered the listener, so the returning GAIN after Google dictation / notifications
        // released focus never arrived and playback stayed paused forever; and every loss branch
        // captures the resume intent from playWhenReady, not isPlaying (false while buffering).
        val decision = AudioFocusPolicy.decide(
            focusChange = focusChange,
            snapshot = AudioFocusPolicy.Snapshot(
                hasAudioFocus = hasAudioFocus,
                isPlaying = player.isPlaying,
                playWhenReady = player.playWhenReady,
                wasPlayingBeforeLoss = wasPlayingBeforeAudioFocusLoss,
                isMuted = isMuted.value,
                userVolume = playerVolume.value,
            ),
        )

        hasAudioFocus = decision.hasAudioFocus
        wasPlayingBeforeAudioFocusLoss = decision.wasPlayingBeforeLoss
        focusDuckGain = AudioFocusPolicy.duckGain(focusChange, focusDuckGain, player.playWhenReady) // rows 1509, 1516
        if (decision.pause) {
            Timber.tag(TAG).i("START_CAUSE=focus_loss_pause change=%d", focusChange)
            expectingOwnFocusPause = true
            player.pause()
        }
        decision.volume?.let { player.volume = it * sleepFadeGain }
        if (decision.volume != null) focusVolumeDucked = focusChange == AudioFocusPolicy.FOCUS_LOSS_TRANSIENT_CAN_DUCK
        // Owner 2026-12-02 («el volumen se baja un momento y vuelve» on Bluetooth): Android lowers the music under a
        // notification / navigation prompt (focus -3) and gives it back (focus 1). Logged so the shared log tells those
        // dips apart from the audio chain's own; no user data.
        if (decision.volume != null) Timber.tag(TAG).i("AUDIO_FOCUS change=%d volume=%.2f", focusChange, decision.volume)

        if (decision.scheduleResume && !reentrantFocusGain) {
            reentrantFocusGain = true
            scope.launch {
                delay(300)
                if (hasAudioFocus && wasPlayingBeforeAudioFocusLoss && !player.isPlaying) {

                    if (castConnectionHandler?.isCasting?.value != true) {
                        Timber.tag(TAG).i("START_CAUSE=focus_resume")
                        player.play()
                    }
                    wasPlayingBeforeAudioFocusLoss = false
                }
                reentrantFocusGain = false
            }
        }

        if (decision.abandonFocus) {
            abandonAudioFocus()
        }
        lastAudioFocusState = focusChange
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        audioFocusRequest?.let { request ->
            val result = audioManager.requestAudioFocus(request)
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            focusDuckGain = AudioFocusPolicy.duckGainAfterRequest(hasAudioFocus, focusDuckGain) // row 1516
            // Row 1714: a duck followed by a loss (a call over a navigation prompt) leaves the duck's volume behind; our own request
            // granted is the focus back, so the volume comes back with it, as a GAIN would give it.
            if (hasAudioFocus && focusVolumeDucked) {
                focusVolumeDucked = false
                // A running crossfade owns the volume and restores it when it ends.
                if (!_isCrossfading.value) player.volume = (if (isMuted.value) 0f else playerVolume.value) * sleepFadeGain
                Timber.tag(TAG).i("AUDIO_FOCUS duck restored on request")
            }
            // Registry row 864: with targetSdk 37, Android 17 refuses focus AND silences playback started in the background
            // without a while-in-use foreground service (mode 0 = not in a call). Logged so a silent «playing» shows in app.log.
            if (result == AudioManager.AUDIOFOCUS_REQUEST_FAILED && Build.VERSION.SDK_INT >= 37) {
                Timber.tag(TAG).w("AUDIO_FOCUS_REFUSED sdk=%d mode=%d", Build.VERSION.SDK_INT, audioManager.mode)
            }
            return hasAudioFocus
        }
        return false
    }

    private fun abandonAudioFocus() {
        if (hasAudioFocus) {
            audioFocusRequest?.let { request ->
                audioManager.abandonAudioFocusRequest(request)
                hasAudioFocus = false
            }
        }
    }

    private fun clearPersistedQueueFiles() {
        runCatching { profileFilesDir.resolve(PERSISTENT_QUEUE_FILE).delete() }
        runCatching { profileFilesDir.resolve(PERSISTENT_AUTOMIX_FILE).delete() }
        runCatching { profileFilesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).delete() }
        runCatching { profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_FILE).delete() }
        runCatching { profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE).delete() }
    }

    private fun waitOnNetworkError() {
        if (waitingForNetworkConnection.value) return

        
        if (retryCount >= MAX_RETRY_COUNT) {
            // Dead-end: too many failed attempts. PAUSE, but do NOT abandon the state. Keep
            // waitingForNetworkConnection = true and flag the pause as network-caused, so the connectivity
            // collector in onCreate resumes playback when the network returns. There is no polling loop:
            // resume happens on a connectivity event OR via the single bounded re-check armed below.
            Timber.tag(TAG).w("Max retry count ($MAX_RETRY_COUNT) reached; pausing and waiting for the network to resume")
            // Capture the user's intent BEFORE our own stopOnError() flips playWhenReady to false. If the user
            // had already paused during the retry storm, playWhenReady is false here and stopOnError()'s pause()
            // is a no-op (so the onPlayWhenReadyChanged handshake never fires) — in that case we must NOT re-arm
            // an auto-resume, or a reconnect would wrongly resume over the user's manual pause.
            // Row 1592: a new song of a manual change that cannot load gives the old one back; no network wait.
            if (revertsHeldManualChangeOnFailure()) { retryCount = 0; return }
            val wasPlaying = player.playWhenReady
            stopOnError()
            retryCount = 0
            pausedByNetwork = wasPlaying
            pausedByNetworkAtMs = System.currentTimeMillis()
            waitingForNetworkConnection.value = true
            // Safety net for a STABLE network that never emits another connectivity event (so the collector
            // never re-fires): after a short delay, try exactly ONCE if we're still network-paused and
            // connectivity says we're online. Single-shot (no loop) and cancellable, so it can't stack or
            // drain the battery.
            deadEndRecheckJob?.cancel()
            deadEndRecheckJob = scope.launch {
                delay(DEAD_END_RECHECK_MS)
                if (pausedByNetwork && isNetworkConnected.value) {
                    triggerRetry()
                }
            }
            return
        }

        waitingForNetworkConnection.value = true

        
        retryJob?.cancel()
        retryJob = scope.launch {
            
            val delayMs = minOf(3000L * (1 shl retryCount), 30000L)
            Timber.tag(TAG).d("Waiting ${delayMs}ms before retry attempt ${retryCount + 1}/$MAX_RETRY_COUNT")
            delay(delayMs)

            if (isNetworkConnected.value && waitingForNetworkConnection.value) {
                retryCount++
                triggerRetry()
            }
        }
    }

    private fun triggerRetry() {
        waitingForNetworkConnection.value = false
        retryJob?.cancel()
        deadEndRecheckJob?.cancel()

        if (player.currentMediaItem != null) {
            if (retryCount > 3) {
                Timber.tag(TAG).d("Retry count > 3, attempting to refresh stream URL")
                // Row 828 (S-003): the seek alone kept the cached URL; dropping it makes prepare() resolve afresh. Bytes stay.
                player.currentMediaItem?.mediaId?.let { songUrlCache.remove(it) }
                val currentPosition = player.currentPosition
                internalSeek { player.seekTo(player.currentMediaItemIndex, currentPosition) } // row 1180: not a user seek
            }
            player.prepare()
            // If playback was PAUSED by the network dead-end (not by the user), resume now that connectivity is
            // back. prepare() alone re-buffers but keeps playWhenReady = false (stopOnError() paused us), so we
            // must explicitly play(). Two bounds keep this safe: (1) any genuine user/external pause clears
            // pausedByNetwork (see onPlayWhenReadyChanged), so we never override an intentional pause; (2) we
            // only auto-play within STALE_RESUME_WINDOW_MS, so a reconnection long after the outage re-buffers
            // but stays paused.
            if (pausedByNetwork) {
                pausedByNetwork = false
                val fresh = System.currentTimeMillis() - pausedByNetworkAtMs <= STALE_RESUME_WINDOW_MS
                if (fresh && castConnectionHandler?.isCasting?.value != true) {
                    // Reclaim audio focus first so we don't resume over whatever took over during the outage.
                    requestAudioFocus()
                    Timber.tag(TAG).i("START_CAUSE=network_resume")
                    player.play()
                }
            }
        } else {
            pausedByNetwork = false
        }
    }

    internal fun skipOnError(wasPlayWhenReady: Boolean = player.playWhenReady) {
        // ONE per failure, not two. With `+= 2` against MAX_CONSECUTIVE_ERR = 5 the real budget was 2 skips,
        // so THREE unresolvable songs in a row hard-paused playback. On a slower device — where resolves
        // routinely hit the 30s timeout and surface as "song unavailable" — that is exactly the reported
        // "one song plays, the next doesn't, then it just stops". The counter now means what its name says.
        consecutivePlaybackErr += 1
        val nextWindowIndex = player.nextMediaItemIndex

        if (consecutivePlaybackErr <= MAX_CONSECUTIVE_ERR && nextWindowIndex != C.INDEX_UNSET) {
            // Row 1451: every skip after an error, also the ones that stay paused (START_CAUSE below only logs a resume).
            Timber.tag(TAG).i(
                "AUTO_SKIP cause=error id=%s errors=%d resume=%b",
                iad1tya.echo.music.utils.LogRedaction.forLog(player.currentMediaItem?.mediaId),
                consecutivePlaybackErr,
                wasPlayWhenReady,
            )
            player.seekTo(nextWindowIndex, C.TIME_UNSET)
            player.prepare()

            // Registry 763: a paused or restored queue whose item fails is skipped but stays paused.
            if (ErrorSkipPolicy.shouldResumeAfterErrorSkip(wasPlayWhenReady, castConnectionHandler?.isCasting?.value == true)) {
                Timber.tag(TAG).i("START_CAUSE=error_skip")
                player.play()
            }
            return
        }

        // Owner 2026-10-20: the chain used to end in a SILENT pause (his log: five unplayable videos in a row, then
        // nothing). One clear notice instead; the counter resets so a deliberate next tap works normally.
        if (revertsHeldManualChangeOnFailure()) { consecutivePlaybackErr = 0; return } // row 1592
        if (SongModePlanning.skipChainExhausted(consecutivePlaybackErr, MAX_CONSECUTIVE_ERR)) {
            runCatching { Toast.makeText(this, R.string.skip_chain_stopped, Toast.LENGTH_LONG).show() }
        } else if (nextWindowIndex == C.INDEX_UNSET && !songUnavailableNoticeShown) {
            // Owner 2026-12-17: the last song of the queue failing used to stop in silence; it says it is not available.
            runCatching { Toast.makeText(this, R.string.song_unavailable_notice, Toast.LENGTH_SHORT).show() }
        }
        Timber.tag(TAG).i("START_CAUSE=error_skip_chain_pause")
        if (player.playWhenReady) pausedByPlaybackFailure = true
        player.pause()
        consecutivePlaybackErr = 0
    }

    /**
     * Owner report (ronda 4): "el modo sin conexión no funciona automáticamente" — mientras se está
     * reproduciendo y se pierde la red, la canción que sigue puede no estar descargada ni escuchada
     * antes, y hasta ahora el único destino de la rama `!isNetworkConnected.value` de [onPlayerError]
     * era [waitOnNetworkError] — pausar y ESPERAR a que vuelva la red, aunque una canción MÁS ADELANTE
     * en la misma cola ya estuviera descargada o en el listen-cache y pudiera sonar ya mismo sin red.
     *
     * Reutiliza exactamente las mismas fuentes que el resolver ya trata como "reproducible sin red"
     * (ver el Factory de arriba, ~línea 8259 en adelante): un downloadCache completo, un listen-cache
     * completo ([fullyCachedListenUri]) o un URI exportado (AudioExportService) que aún exista en
     * disco. Todos son lecturas locales de metadatos de caché — sin red, rápidas — así que recorrer
     * toda la cola pendiente es barato.
     *
     * Camina la timeline en orden de REPRODUCCIÓN (`getNextWindowIndex`, respeta shuffle) desde la
     * canción que acaba de fallar hacia ADELANTE — nunca hacia atrás, nunca vuelve a la que ya se sabe
     * que no sirve. `REPEAT_MODE_OFF` fijo (igual que [maybeLoadMoreQueuePages]) para que el paseo NUNCA
     * dé la vuelta y entre en bucle aunque el modo real de repetición sea "todo"; el tope
     * `timeline.windowCount` es una cota dura sobre cuántos saltos puede dar.
     */
    private fun findNextOfflinePlayableIndex(): Int? {
        val timeline = player.currentTimeline
        var idx = player.currentMediaItemIndex
        if (timeline.isEmpty || idx == C.INDEX_UNSET) return null

        val exportedUris = runCatching {
            runBlocking(Dispatchers.IO) {
                parseExportedFileUriMap(dataStore.data.first()[ExportedFileUrisKey].orEmpty())
            }
        }.getOrDefault(emptyMap())

        val window = Timeline.Window()
        var hops = 0
        while (hops < timeline.windowCount) {
            idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (idx == C.INDEX_UNSET) return null
            hops++
            val mediaId = timeline.getWindow(idx, window).mediaItem.mediaId
            if (isPlayableOffline(mediaId, exportedUris)) return idx
        }
        return null
    }

    /** Same "playable with zero network" test the resolver itself applies — see [findNextOfflinePlayableIndex]. */
    private fun isPlayableOffline(mediaId: String, exportedUris: Map<String, String>): Boolean =
        offlinePlayableSource(mediaId, exportedUris) != null

    /** [OfflinePlayability] fed from this service's caches — the one "plays with zero network" test. */
    internal fun offlinePlayableSource(
        mediaId: String,
        exportedUris: Map<String, String>,
        keysBySong: Map<String, Set<String>>? = null,
    ): OfflinePlayability.Source? =
        runCatching {
            OfflinePlayability.source(
                isLocal = mediaId.isLocalMediaId() && !mediaId.isCloudMediaId(),
                downloadComplete = { OfflineIntegrity.isFullyOnDisk(downloadCache, mediaId) },
                exportedFileExists = {
                    exportedUris[mediaId]?.takeIf { it.isNotBlank() }?.let { exportedFileUriExists(this, it) } == true
                },
                downloadHasAnySpan = { downloadCache.getCachedSpans(mediaId).isNotEmpty() },
                listenCacheComplete = { fullyCachedListenUri(mediaId, null, keysBySong) != null },
            )
        }.getOrNull()

    /** Jumps to a song [findNextOfflinePlayableIndex] already confirmed is playable with zero network. */
    private fun skipToOfflinePlayableSong(index: Int) {
        retryCount = 0
        waitingForNetworkConnection.value = false
        retryJob?.cancel()
        deadEndRecheckJob?.cancel()
        // A player error keeps playWhenReady, so a song that failed while playing keeps playing; a refusal that lands
        // while the user has it paused (a tap on "next", a restored queue) moves on but never resumes the pause.
        val resume = player.playWhenReady
        // The song left this way could not play: it does not count as heard when the queue goes back (row 717, C1).
        offlineSkipTargetId = runCatching { player.getMediaItemAt(index).mediaId }.getOrNull()
        player.seekTo(index, C.TIME_UNSET)
        player.prepare()
        if (resume && castConnectionHandler?.isCasting?.value != true) {
            Timber.tag(TAG).i("START_CAUSE=offline_skip")
            player.play()
        }
        // While the offline session is on, its own notice already said it; one toast per skip would be noise.
        if (!PlaybackOfflineSession.isActive) {
            runCatching {
                Toast.makeText(this, getString(R.string.offline_skipped_to_cached_song), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * The queue goes on with what plays offline: the next offline-playable song, or — with nothing ahead — wait for the
     * network ([waitOnNetworkError], bounded); when the manual switch is what refuses ([stopIfNothing]) the queue goes on with
     * the offline library (row 717), and stops only when there is none.
     */
    private fun continueWithOfflineQueue(stopIfNothing: Boolean) {
        val offlineTargetIndex = findNextOfflinePlayableIndex()
        if (offlineTargetIndex != null) {
            skipToOfflinePlayableSong(offlineTargetIndex)
            return
        }
        if (!stopIfNothing) waitOnNetworkError() else if (!extendOfflineQueue(resume = true, force = true)) stopOnError()
    }

    /** The item a stale refusal already re-prepared once (cleared on READY): a second stale refusal of it skips. */
    private var staleRejectionRetryId: String? = null

    /**
     * The resolver REFUSED an item that needs the network (manual offline mode, no network, offline session). Nothing is
     * wrong with the song or its bytes: it is never counted, never retried as a failure, its cache is left alone.
     *
     * media3 resolves the NEXT item while the current one still plays (up to minutes ahead), so the refusal can surface
     * long after its reason stopped holding — the network came back, the session ended. The reason is re-checked NOW: if
     * it no longer holds, the item is loaded again (once) instead of skipped, and the session is not re-entered.
     */
    private fun handleOfflineRejection(kind: OfflineRejectionException.Kind, mediaId: String?, error: PlaybackException) {
        val systemHasNetwork = hasLiveInternetConnection()
        val stillHolds = when (kind) {
            OfflineRejectionException.Kind.MANUAL -> dataStore.get(OfflineModeKey, false)
            OfflineRejectionException.Kind.NO_NETWORK -> !systemHasNetwork
            OfflineRejectionException.Kind.SESSION -> PlaybackOfflineSession.shouldRejectResolve(
                systemHasNetwork = systemHasNetwork,
                epoch = iad1tya.echo.music.utils.NetworkState.epoch.value,
            )
        }
        if (!stillHolds && mediaId != null && staleRejectionRetryId != mediaId) {
            staleRejectionRetryId = mediaId
            logErrorBranch("offline_rejection_stale_${kind.name.lowercase()}", mediaId, error)
            // prepare() keeps playWhenReady: a paused player stays paused.
            if (player.playWhenReady) Timber.tag(TAG).i("START_CAUSE=offline_stale_retry")
            player.prepare()
            return
        }
        staleRejectionRetryId = null
        logErrorBranch("offline_rejection_${kind.name.lowercase()}", mediaId, error)
        // Checked live just above: the system has no network at all.
        if (kind == OfflineRejectionException.Kind.NO_NETWORK) noteOfflineNoNetwork()
        // The manual switch refuses it whatever the network does: with nothing ahead, waiting would never end.
        continueWithOfflineQueue(stopIfNothing = kind == OfflineRejectionException.Kind.MANUAL)
    }

    // ── Playback offline session (owner 2026-11-22) — see PlaybackOfflineSession ─────────────────────────────────────
    private var offlineSessionNoticeShown = false
    private var offlineStallJob: Job? = null

    private val _offlinePlaybackNotice = MutableStateFlow(OfflinePlaybackNotice.NONE)
    /**
     * Row 795: the players' «Sin conexión» sign — the same three states as [offlineQueueModeNow], plus (row 853) the device
     * having no network at all. Fed by events, never polled.
     */
    val offlinePlaybackNotice: kotlinx.coroutines.flow.StateFlow<OfflinePlaybackNotice> get() = _offlinePlaybackNotice

    /** Row 795: [offlineQueueParkedNow] for the sign, refreshed where the flag is written and when the queue changes. */
    private val offlineQueueParkedState = MutableStateFlow(false)

    /**
     * Row 854: another song started while the sign was on, so the one playing when the connection went away is over. Written
     * on every song change (a change with no sign resets it), read when the sign comes on.
     */
    private val offlineSongMovedOnState = MutableStateFlow(false)

    /**
     * Row 854: the sign's first phase («esta canción sigue desde lo cargado»). Set when the sign comes on with a song really
     * playing; ended by a song change, an error of the current song, an error stop, and the sign going away.
     */
    private val offlineFromLoadedState = MutableStateFlow(false)

    /** The same "que se ponga solo" switch as the UI's automatic offline mode (AutoOfflineModeKey, ON by default). */
    private fun offlineSessionAllowed(): Boolean =
        dataStore.get(iad1tya.echo.music.constants.AutoOfflineModeKey, true)

    private fun onOfflineSessionEntered(reason: OfflineSessionReason?) {
        if (reason == null) return
        Timber.tag(TAG).i("OFFLINE_SESSION enter reason=%s", reason.log)
        // Said once, and only when there is music it affects (not on an idle or paused player).
        val notify = player.mediaItemCount > 0 && player.playWhenReady
        if (notify) offlineSessionNoticeShown = true
        // The queue switches to what plays offline; that notice is said once the switch is known (row 705).
        if (startOfflineQueueSwap(notify)) return
        if (notify) runCatching { Toast.makeText(this, R.string.offline_session_started, Toast.LENGTH_LONG).show() }
    }

    private fun onOfflineSessionExited(how: String) {
        Timber.tag(TAG).i("OFFLINE_SESSION exit reason=%s", how)
        offlineQueueJob?.cancel()
        if (how == "expired") {
            // Row 717 (C4): the hard cap is no proof the network works. The offline queue stays (parked), ONE probe decides,
            // and «Conexión recuperada» waits for a real return.
            if (!parkOfflineQueue()) offlineSessionNoticeShown = false
        } else {
            finishOfflineQueue(networkProven = how != "user_retry" && how != "auto_off")
        }
        // Same semantics as a reconnection: re-prepares a queue that was waiting, resumes only a NETWORK pause. Not after
        // "resolved": a resolve just worked, the player is already loading.
        if (how != "resolved" && waitingForNetworkConnection.value) triggerRetry()
    }

    // ── Offline queue (owner 2.0.69-beta2, rows 705/717) — see OfflineQueuePlan ────────────────────────────────────────

    /**
     * The switch made when the session started, in memory only (main thread). [entries] is the queue exactly as this switch
     * left it (ids and roles), so any other edit is seen; [original] are the upcoming songs it replaced, in play order (the
     * current song first when it could not play offline), [needsNetwork] the ones among them that need the network. [heard]
     * is what played or was passed since (C1): every song left behind, except one the offline skip left because it could not
     * play. [parked]: the session timed out with no proof the network works, the queue stays offline (C4). Owner 2026-12-06:
     * [entries] follow the user's own edits ([reconcileOfflineQueueSwap]); [removed] is what he took out (it does not come back).
     */
    private class OfflineQueueSwap(
        val generation: Int,
        val original: List<MediaItem>,
        val needsNetwork: Set<Int>,
        val entries: MutableList<OfflineQueuePlan.Entry>,
        var lastCurrentId: String?,
    ) {
        val heard = HashSet<String>()
        val removed = HashSet<String>()
        var parked = false
    }

    /** Owner 2026-12-06: the switch saved before a process or service death, read on IO, waiting for its queue to land. */
    private class SavedOfflineSwap(
        val original: List<MediaItem>,
        val needsNetwork: Set<Int>,
        val entries: List<OfflineQueuePlan.Entry>,
        val heard: List<String>,
        val removed: List<String>,
        val lastCurrentId: String?,
        val queueFingerprint: Long,
    )

    private class PendingOfflineSwapAdoption(
        val queue: Queue,
        val read: kotlinx.coroutines.CompletableDeferred<SavedOfflineSwap?>,
    )

    private class OfflineSwapBuild(
        val keptFlags: List<Boolean>,
        val fill: List<MediaItem>,
        val original: List<MediaItem>,
        val needsNetwork: Set<Int>,
        val currentPlayable: Boolean,
    )

    private class OfflineLibraryCache(val loadedAtMs: Long, val songs: Map<String, Song>)

    private var offlineQueueSwap: OfflineQueueSwap? = null
    @Volatile private var offlineQueueParked = false
    private var offlineQueueJob: Job? = null
    private var offlineQueueExtendJob: Job? = null
    private var offlineProbeJob: Job? = null
    private var offlineQueueResumePending = false
    private var offlineQueueSkipPending = false
    private var offlineSkipTargetId: String? = null
    @Volatile private var offlineLibraryCache: OfflineLibraryCache? = null
    private var pendingOfflineSwapAdoption: PendingOfflineSwapAdoption? = null

    /** The switch's [OfflineQueueSwap.heard] changed since it was last saved (written with the 10 s position checkpoint). */
    private var offlineSwapPersistDirty = false

    /**
     * The switch whose [PERSISTENT_OFFLINE_SWAP_FILE] was last handed to [queueWriteDispatcher], and the fingerprint of the queue
     * saved with it: the originals are written again only when one of the two changes; what was heard since goes to the small
     * [PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE].
     */
    private var savedOfflineSwap: OfflineQueueSwap? = null
    private var savedOfflineSwapFingerprint = 0L
    private val offlineSwapWriteFailed = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Only the user's own queue: never another device's mirror, a Listen Together room's, a Cast session's, or an empty one. */
    private fun offlineQueueEditable(): Boolean =
        player.mediaItemCount > 0 && !inListenRoom && !onlyShowingMirror &&
            iad1tya.echo.music.devicesync.RemotePlayback.target.value == null &&
            castConnectionHandler?.isCasting?.value != true

    /** Row 717 (C4): the session timed out on this same queue and the offline queue goes on until a real return. */
    internal fun offlineQueueParkedNow(): Boolean = offlineQueueParked && offlineQueueSwap?.generation == queueGeneration

    private fun publishOfflineQueueParked() {
        offlineQueueParkedState.value = offlineQueueParkedNow()
    }

    /** The queue goes on with offline music only: the session, its parked queue, or the manual switch (row 717). */
    private fun offlineQueueModeNow(): Boolean =
        PlaybackOfflineSession.isActive || offlineQueueParkedNow() || dataStore.get(OfflineModeKey, false)

    private fun dropOfflineQueueSwap() {
        // The next queue save deletes the saved switch too, together with the queue it described (owner 2026-12-06).
        if (offlineQueueSwap != null) queueDirty = true
        offlineQueueSwap = null
        offlineQueueParked = false
        publishOfflineQueueParked()
        offlineProbeJob?.cancel()
    }

    /** The indices after ([forward]) or before the current item in PLAY order (shuffle-aware, never wrapping). */
    internal fun indicesInPlayOrder(forward: Boolean): List<Int>? {
        val timeline = player.currentTimeline
        var idx = player.currentMediaItemIndex
        if (timeline.isEmpty || idx == C.INDEX_UNSET) return null
        val out = ArrayList<Int>()
        while (out.size < timeline.windowCount) {
            idx = if (forward) {
                timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            } else {
                timeline.getPreviousWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            }
            if (idx == C.INDEX_UNSET) break
            out.add(idx)
        }
        return out
    }

    /**
     * Owner 2026-12-08: the queue becomes [target] (OfflineQueuePlan.splices: indices of the queue now, -1-k = [newItems][k])
     * in one player call per stretch between the current song and the next one in play order, which are never touched — one
     * call per run froze a 6000-song queue (every call a timeline change the session, the UI and the notification answer).
     * False when it cannot be planned: the caller keeps its own way.
     */
    private fun applyQueueTarget(target: IntArray, newItems: List<MediaItem>): Boolean {
        val current = player.currentMediaItemIndex
        if (current == C.INDEX_UNSET) return false
        val next = player.currentTimeline.takeUnless { it.isEmpty }
            ?.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            ?.takeIf { it != C.INDEX_UNSET }
        val splices = OfflineQueuePlan.splices(player.mediaItemCount, target, listOfNotNull(current, next)) ?: return false
        // Every item read before the first call: a splice may take one from a stretch another call already changed.
        val items = splices.map { s -> s.items.map { if (it >= 0) player.getMediaItemAt(it) else newItems[-1 - it] } }
        splices.forEachIndexed { i, s ->
            when {
                items[i].isEmpty() -> player.removeMediaItems(s.from, s.to)
                s.from == s.to -> player.addMediaItems(s.from, items[i])
                else -> player.replaceMediaItems(s.from, s.to, items[i])
            }
        }
        return true
    }

    private fun removeMediaItemsAt(indices: List<Int>) {
        val dropped = indices.toHashSet()
        val target = (0 until player.mediaItemCount).filter { it !in dropped }.toIntArray()
        if (applyQueueTarget(target, emptyList())) return
        val sorted = indices.sortedDescending()
        var i = 0
        while (i < sorted.size) {
            val to = sorted[i] + 1
            var from = sorted[i]
            while (i + 1 < sorted.size && sorted[i + 1] == from - 1) {
                from--
                i++
            }
            player.removeMediaItems(from, to)
            i++
        }
    }

    /**
     * Applies a [OfflineQueuePlan.restorePlan] through [applyQueueTarget]; only if that cannot be planned, one player call per
     * run of neighbouring removals or insertions.
     */
    private fun applyOfflineQueueOps(ops: List<OfflineQueuePlan.Op>, original: List<MediaItem>) {
        if (ops.isEmpty()) return
        val target = OfflineQueuePlan.targetOf(player.mediaItemCount, ops)
        if (target != null && applyQueueTarget(target, original)) return
        var i = 0
        while (i < ops.size) {
            when (val op = ops[i]) {
                is OfflineQueuePlan.Op.Remove -> {
                    var from = op.index
                    var j = i + 1
                    while (j < ops.size && (ops[j] as? OfflineQueuePlan.Op.Remove)?.index == from - 1) {
                        from--
                        j++
                    }
                    player.removeMediaItems(from, op.index + 1)
                    i = j
                }
                is OfflineQueuePlan.Op.Insert -> {
                    val items = arrayListOf(original[op.originalIndex])
                    var j = i + 1
                    while (j < ops.size && (ops[j] as? OfflineQueuePlan.Op.Insert)?.index == op.index + items.size) {
                        items.add(original[(ops[j] as OfflineQueuePlan.Op.Insert).originalIndex])
                        j++
                    }
                    player.addMediaItems(op.index, items)
                    i = j
                }
                is OfflineQueuePlan.Op.Move -> {
                    player.moveMediaItem(op.from, op.to)
                    i++
                }
            }
        }
    }

    private fun reapplyShuffleAfterOfflineEdit() {
        if (player.shuffleModeEnabled) {
            applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, dataStore.get(ShufflePlaylistFirstKey, false))
        }
    }

    /** Every index of the queue once, in PLAY order (shuffle-aware): what played before the current song, it, what follows. */
    private fun fullPlayOrder(): List<Int>? {
        val before = indicesInPlayOrder(forward = false) ?: return null
        val after = indicesInPlayOrder(forward = true) ?: return null
        return before.asReversed() + player.currentMediaItemIndex + after
    }

    /**
     * Owner 2026-12-06: the shuffle order the queue had before it went offline, set back as it is (never re-drawn), and not
     * re-drawn at the next song boundary either ([shuffleOrderStale]) — the same guarded call as [applyShuffleOrder].
     */
    /** Row 1517: [setShuffleOrderAsItWas] for an undone manual crossfade (ManualCrossfadeEngine.kt), which carries its order. */
    internal fun setCarriedShuffleOrder(order: IntArray) = setShuffleOrderAsItWas(order)

    private fun setShuffleOrderAsItWas(order: IntArray) {
        applyingShuffleOrder = true
        try {
            player.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis()))
        } finally {
            applyingShuffleOrder = false
        }
        shuffleOrderStale = false
    }

    /** IO. One memoised [OfflinePlayability] answer per id for one build (a listen-cache scan is not free). */
    private suspend fun offlinePlayableMemo(): (String) -> Boolean {
        val exportedUris = parseExportedFileUriMap(dataStore.data.first()[ExportedFileUrisKey].orEmpty())
        // One snapshot of the listen cache's keys for the whole build, not one copy per song (owner 2026-12-08).
        val keysBySong = runCatching { StreamCacheKeys.bySong(playerCache.keys) }.getOrNull()
        val checked = HashMap<String, Boolean>()
        return { id -> checked.getOrPut(id) { offlinePlayableSource(id, exportedUris, keysBySong) != null } }
    }

    /** IO. The offline library, once each (rows 225/485: downloads, local files, listen-cache copies, exported MP3s). */
    private suspend fun offlineLibrarySongs(): Map<String, Song> {
        val downloadIds = downloadCache.keys.toHashSet()
        val cacheIds = playerCache.keys.map { StreamCacheKeys.songIdOf(it) ?: it }.filterNot { it in downloadIds }
        val exportedIds = dataStore.data.first()[ExportedSongIdsKey].orEmpty().split(",").filter { it.isNotBlank() }
        val byId = LinkedHashMap<String, Song>()
        (database.downloadedSongsByCreateDateAsc().first() + database.localSongs().first() +
            (cacheIds + exportedIds).distinct().chunked(900).flatMap { database.getSongsByIds(it) })
            .forEach { byId.putIfAbsent(it.id, it) }
        return byId
    }

    /** IO. The library read once and kept for the session (C4: a re-entry or a top-up never reads it again). */
    private suspend fun offlineLibrarySongsCached(): Map<String, Song> {
        val now = android.os.SystemClock.elapsedRealtime()
        offlineLibraryCache?.takeIf { now - it.loadedAtMs < OfflineQueuePlan.LIBRARY_CACHE_MS }?.let { return it.songs }
        return offlineLibrarySongs().also { offlineLibraryCache = OfflineLibraryCache(now, it) }
    }

    /**
     * IO. Up to [count] songs of the offline library that play offline, around [current]'s album and artists. Same filters as
     * every automatic fill (C3, like the queue pagination): dislikes, explicit, video songs.
     */
    private suspend fun offlineLibraryFill(
        current: MediaItem,
        count: Int,
        ahead: Set<String>,
        lastIndexInQueue: Map<String, Int>,
        playable: (String) -> Boolean,
        lastResort: Boolean,
    ): List<MediaItem> {
        if (count <= 0) return emptyList()
        val library = offlineLibrarySongsCached()
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        val allowed = library.values.toList()
            .filterExplicit(dataStore.get(HideExplicitKey, false))
            .filterVideoSongs(
                dataStore.get(HideVideoSongsKey, false) || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false),
            )
            .filter { song -> !disliked.songDisliked(song.id, song.song.title, song.artists.firstOrNull()?.name) && song.artists.none { it.id in disliked.artists } }
        val context = current.metadata
        val ordered = OfflineQueuePlan.contextOrder(
            candidates = allowed.map { song ->
                OfflineQueuePlan.Candidate(song.id, song.song.albumId ?: song.album?.id, song.artists.mapTo(HashSet()) { it.id })
            },
            albumId = context?.album?.id,
            artistIds = context?.artists.orEmpty().mapNotNullTo(HashSet()) { it.id?.takeIf(String::isNotBlank) },
            random = kotlin.random.Random.Default,
        )
        return OfflineQueuePlan.fill(ordered, count, ahead, lastIndexInQueue, { inSessionMemory(it) }, playable, lastResort)
            .mapNotNull { library[it]?.toMediaItem() }
    }

    /**
     * Main thread, when the session starts (or a queue lands during it, P2): what comes after the current song and needs the
     * network is replaced by what plays offline (OfflineQueuePlan); the current song is never touched. One read of the library
     * and the caches, on IO, and the queue is changed only if it is still the one that was read. A queue parked by a timed-out
     * session is taken back as it is: nothing is read again and nothing is said again (C4). True when there is nothing more to
     * say than the switch itself.
     */
    private fun startOfflineQueueSwap(notify: Boolean): Boolean {
        // A queue still loading appends its list after its first song (row 311): it is switched once it lands (P2). A queue
        // restored after a process death waits for its saved switch (owner 2026-12-06): never switched a second time.
        if (!offlineQueueEditable() || initialLoadPendingGeneration == queueGeneration || offlineSwapAdoptionPending()) return false
        offlineQueueSwap?.takeIf { it.parked }?.let { parked ->
            offlineProbeJob?.cancel()
            if (reconcileOfflineQueueSwap(parked)) {
                parked.parked = false
                offlineQueueParked = false
                publishOfflineQueueParked()
                Timber.tag(TAG).i("OFFLINE_QUEUE switch reused: the session came back on the same queue")
                return true
            }
            dropOfflineQueueSwap()
        }
        val enterCurrent = player.currentMediaItem ?: return false
        val enterUpcoming = indicesInPlayOrder(forward = true)?.map { player.getMediaItemAt(it) } ?: return false
        offlineQueueJob?.cancel()
        dropOfflineQueueSwap()
        // Launched, not inline: the error path that started the session (continueWithOfflineQueue) moves first, and the queue
        // is read where it left it.
        offlineQueueJob = scope.launch {
            val switched = switchQueueToOffline(enterCurrent, enterUpcoming)
            if (notify && PlaybackOfflineSession.isActive) {
                val notice = if (switched) R.string.offline_queue_switched else R.string.offline_session_started
                runCatching { Toast.makeText(this@MusicService, notice, Toast.LENGTH_LONG).show() }
            }
        }
        return true
    }

    private suspend fun switchQueueToOffline(enterCurrent: MediaItem, enterUpcoming: List<MediaItem>): Boolean {
        // P1: one more try when the queue moved while it was being read (a song ended, the error path skipped).
        repeat(2) { attempt ->
            if (!PlaybackOfflineSession.isActive || !offlineQueueEditable()) return false
            val current = player.currentMediaItem ?: return false
            val currentIndex = player.currentMediaItemIndex
            val upcomingIndices = indicesInPlayOrder(forward = true) ?: return false
            val upcoming = upcomingIndices.map { player.getMediaItemAt(it) }
            val count = player.mediaItemCount
            val generation = queueGeneration
            val lastIndexInQueue = HashMap<String, Int>()
            for (i in 0 until count) lastIndexInQueue[player.getMediaItemAt(i).mediaId] = i
            val build = withContext(Dispatchers.IO) {
                runCatching {
                    val playable = offlinePlayableMemo()
                    val keptFlags = upcoming.map { playable(it.mediaId) }
                    val kept = upcoming.filterIndexed { i, _ -> keptFlags[i] }
                    val fill = offlineLibraryFill(
                        current = current,
                        count = OfflineQueuePlan.BATCH - kept.size,
                        ahead = kept.mapTo(HashSet()) { it.mediaId }.apply { add(current.mediaId) },
                        lastIndexInQueue = lastIndexInQueue,
                        playable = playable,
                        lastResort = false,
                    )
                    val original = (if (playable(enterCurrent.mediaId)) emptyList() else listOf(enterCurrent)) + enterUpcoming
                    val needsNetwork = original.indices.filterTo(HashSet()) { !playable(original[it].mediaId) }
                    OfflineSwapBuild(keptFlags, fill, original, needsNetwork, playable(current.mediaId))
                }.getOrNull()
            } ?: return false
            val unchanged = PlaybackOfflineSession.isActive && offlineQueueEditable() && queueGeneration == generation &&
                player.mediaItemCount == count && player.currentMediaItemIndex == currentIndex &&
                indicesInPlayOrder(forward = true) == upcomingIndices &&
                upcomingIndices.indices.all { player.getMediaItemAt(upcomingIndices[it]).mediaId == upcoming[it].mediaId }
            if (unchanged) return applyOfflineSwap(current, upcomingIndices, build)
            Timber.tag(TAG).i("OFFLINE_QUEUE switch: the queue changed meanwhile (attempt %d)", attempt + 1)
            if (queueGeneration != generation) return false
        }
        return false
    }

    /** Main thread, on the queue [switchQueueToOffline] read. P3: what plays offline stays where it is (and keeps its preload). */
    private fun applyOfflineSwap(current: MediaItem, upcomingIndices: List<Int>, build: OfflineSwapBuild): Boolean {
        val drop = upcomingIndices.filterIndexed { i, _ -> !build.keptFlags[i] }
        val keptCount = build.keptFlags.count { it }
        // Nothing plays offline (the queue waits for the network as before), or nothing ahead needs the network.
        if (keptCount == 0 && build.fill.isEmpty()) return false
        if (drop.isEmpty() && (keptCount > 0 || build.fill.isEmpty())) return false
        // P6: a radio seed launched for this queue before the session must not land on the switched one (its append checks
        // the generation). Never while the queue's own list is still loading — that load is checked against it too.
        if (radioSeedInFlight && radioSeedInFlightGeneration == queueGeneration && initialLoadPendingGeneration != queueGeneration) {
            // Row 1427: the same queue goes on, so the seeds it already spent stay spent (RadioContinuationEngine starts a fresh
            // history whenever the generation changes).
            val historyKept = contextSeedHistoryGeneration == queueGeneration
            val reasonsKept = queueReasonsGeneration == queueGeneration // Row 1681 review: and its songs keep their reasons
            queueGeneration++
            if (historyKept) contextSeedHistoryGeneration = queueGeneration
            if (reasonsKept) queueReasonsGeneration = queueGeneration
        }
        val dropped = drop.toHashSet()
        val keptAt = upcomingIndices.filterIndexed { i, _ -> build.keptFlags[i] }.toHashSet()
        val roles = ArrayList<OfflineQueuePlan.Role>()
        for (i in 0 until player.mediaItemCount) {
            if (i !in dropped) roles.add(if (i in keptAt) OfflineQueuePlan.Role.KEPT else OfflineQueuePlan.Role.PREFIX)
        }
        removeMediaItemsAt(drop)
        if (build.fill.isNotEmpty()) player.addMediaItems(build.fill)
        // Row 1425: songs the queue chose from the library, never the user's choice (ExactStyleGate's «chosen»).
        queueAddedIds.addAll(build.fill.mapNotNull { it.mediaId })
        repeat(build.fill.size) { roles.add(OfflineQueuePlan.Role.FILL) }
        reapplyShuffleAfterOfflineEdit()
        if (roles.size == player.mediaItemCount) {
            offlineQueueSwap = OfflineQueueSwap(
                generation = queueGeneration,
                original = build.original,
                needsNetwork = build.needsNetwork,
                entries = (0 until player.mediaItemCount).mapTo(ArrayList()) {
                    OfflineQueuePlan.Entry(player.getMediaItemAt(it).mediaId, roles[it])
                },
                lastCurrentId = current.mediaId,
            )
        }
        Timber.tag(TAG).i("OFFLINE_QUEUE switch kept=%d added=%d removed=%d", keptCount, build.fill.size, drop.size)
        if (!build.currentPlayable &&
            (waitingForNetworkConnection.value || (player.playbackState == Player.STATE_IDLE && player.playerError != null))
        ) {
            // The song that started the session cannot play and the player waits: go on with the new queue now.
            continueWithOfflineQueue(stopIfNothing = false)
        } else if (player.playbackState == Player.STATE_ENDED && player.playWhenReady && player.hasNextMediaItem()) {
            Timber.tag(TAG).i("START_CAUSE=offline_queue_continue")
            player.seekToNextMediaItem()
            player.play()
        }
        return true
    }

    /**
     * Owner 2026-12-06: the live queue read against the switch by song id (OfflineQueuePlan.reconcile), so an edit the user
     * made while offline is kept and the originals still come back. False when it is another queue (a new generation), a
     * mirror, a room, Cast or empty: that one is never touched.
     */
    private fun reconcileOfflineQueueSwap(swap: OfflineQueueSwap): Boolean {
        if (swap.generation != queueGeneration || !offlineQueueEditable()) return false
        val count = player.mediaItemCount
        val live = ArrayList<String>(count)
        for (i in 0 until count) live.add(player.getMediaItemAt(i).mediaId)
        if (live.size == swap.entries.size && live.indices.all { live[it] == swap.entries[it].id }) return true
        val matched = OfflineQueuePlan.reconcile(swap.entries, live)
        swap.entries.clear()
        swap.entries.addAll(matched.entries)
        swap.removed.addAll(matched.removed)
        return true
    }

    /**
     * Main thread, when the network is back: the original songs nobody heard come back after the current one and the fill
     * nobody heard goes (OfflineQueuePlan.restorePlan); what the user queued or took out meanwhile stays as he left it, and
     * with shuffle the order is the one it had (owner 2026-12-06). A new queue, a mirror or a room: left as it is. True when
     * original songs came back.
     */
    private fun restoreQueueAfterOffline(): Boolean {
        val swap = offlineQueueSwap ?: return false
        dropOfflineQueueSwap()
        if (!reconcileOfflineQueueSwap(swap)) {
            Timber.tag(TAG).i("OFFLINE_QUEUE restore skipped: another queue is playing")
            return false
        }
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex !in swap.entries.indices) return false
        val shuffle = player.shuffleModeEnabled
        val plan = OfflineQueuePlan.restorePlan(
            entries = swap.entries,
            currentIndex = currentIndex,
            heard = if (swap.removed.isEmpty()) swap.heard else swap.heard + swap.removed,
            original = swap.original.map { it.mediaId },
            shuffle = shuffle,
            repeatAll = player.repeatMode == Player.REPEAT_MODE_ALL,
            playOrder = if (shuffle) fullPlayOrder() else null,
        )
        applyOfflineQueueOps(plan.ops, swap.original)
        val order = plan.order
        if (order != null && order.size == player.mediaItemCount) setShuffleOrderAsItWas(order)
        else if (plan.ops.isNotEmpty()) reapplyShuffleAfterOfflineEdit()
        Timber.tag(TAG).i(
            "OFFLINE_QUEUE restore restored=%d removed=%d user_edits=%d order_kept=%b",
            plan.restored, plan.removed, swap.entries.count { it.role == OfflineQueuePlan.Role.USER } + swap.removed.size, order != null,
        )
        // C2: with nothing after the current song, the normal continuation seeds now — from the queue's own context, which the
        // switch never touched.
        if (!player.hasNextMediaItem() && player.playWhenReady) startRadioSeamlessly()
        return plan.restored > 0
    }

    /** The offline queue ends (the network is back, or the user asked): the original songs come back. */
    private fun finishOfflineQueue(networkProven: Boolean) {
        offlineQueueJob?.cancel()
        offlineQueueExtendJob?.cancel()
        // With the manual switch on the network songs would only be refused (and cut the song playing): the queue stays,
        // parked, and comes back when the switch goes off (owner 2026-12-06; never a probe while it is on).
        val restored = if (dataStore.get(OfflineModeKey, false)) {
            parkOfflineQueue(probe = false)
            false
        } else {
            restoreQueueAfterOffline()
        }
        offlineLibraryCache = null
        if (offlineSessionNoticeShown) {
            offlineSessionNoticeShown = false
            if (networkProven) {
                val notice = if (restored) R.string.offline_queue_restored else R.string.offline_session_ended
                runCatching { Toast.makeText(this, notice, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    /**
     * C4: the session timed out. The offline queue stays and ONE probe checks the network. [probe] false (owner 2026-12-06): the
     * manual switch is on and the queue waits for it to go off, or a restored switch waits for the network. True when a queue
     * was parked.
     */
    private fun parkOfflineQueue(probe: Boolean = true): Boolean {
        val swap = offlineQueueSwap ?: return false
        if (!reconcileOfflineQueueSwap(swap)) {
            dropOfflineQueueSwap()
            return false
        }
        swap.parked = true
        offlineQueueParked = true
        publishOfflineQueueParked()
        Timber.tag(TAG).i("OFFLINE_QUEUE parked: %s", if (probe) "no proof the network works" else "no probe")
        if (probe) probeNetworkForParkedQueue(swap) else offlineProbeJob?.cancel()
        return true
    }

    /**
     * The probe: one background resolve of the next original song that needs the network (or of the current song) — never
     * played, so its failure cuts nothing. It works: the network is back. It fails for lack of internet: the session comes
     * back at once on the same queue (PlaybackOfflineSession.REENTRY_AFTER_EXPIRY_MS). Anything else: the queue stays parked.
     */
    private fun probeNetworkForParkedQueue(swap: OfflineQueueSwap) {
        // The manual switch means no network use at all: the queue waits for it to go off.
        if (dataStore.get(OfflineModeKey, false)) return
        val currentId = player.currentMediaItem?.mediaId
        val target = OfflineQueuePlan.probeTarget(swap.original.map { it.mediaId }, swap.needsNetwork, swap.heard, currentId)
        val probeId = target?.let { swap.original[it].mediaId }
            ?: currentId?.takeIf { !it.isLocalMediaId() && !it.startsWith("http", ignoreCase = true) }
            ?: return
        offlineProbeJob?.cancel()
        offlineProbeJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    YTPlayerUtils.playerResponseForPlayback(
                        videoId = probeId,
                        audioQuality = audioQuality,
                        connectivityManager = connectivityManager,
                        context = this@MusicService,
                    )
                }.getOrElse { Result.failure(it) }
            }
            if (offlineQueueSwap !== swap || !swap.parked) return@launch
            val error = outcome.exceptionOrNull()
            val noInternet = error != null && PlaybackErrorClassifier.isConnectivityCause(error)
            Timber.tag(TAG).i(
                "OFFLINE_QUEUE probe id=%s ok=%b no_internet=%b",
                iad1tya.echo.music.utils.LogRedaction.forLog(probeId), error == null, noInternet,
            )
            if (error == null) {
                iad1tya.echo.music.utils.NetworkState.noteLackedInternet(null)
                PlaybackOfflineSession.onNetworkWorked()
                leaveParkedOfflineQueue("probe")
            } else if (noInternet) {
                noteOfflineConnectivityFailure(probeId)
            }
        }
    }

    /** Row 1544: the default network the cached links were asked on (main thread). null = none seen yet. */
    private var linksNetwork: android.net.Network? = null

    /**
     * Main thread. Row 1541 (coordinator review of rows 1490/1491): googlevideo links name the IP that asked for them, so after a
     * new default network (Wi-Fi ↔ mobile, a VPN) every link resolved before is refused for that reason alone. What the client
     * refusals learnt on the old network is forgotten, and so are the cached links of every song but the one loaded now (its
     * entry is its container lock, as on a quality change; a refusal of it no longer marks its client, see
     * [CachedStream.networkEpoch]). The next songs resolve on the new network ([preloadUpcomingItems]). Once per network change.
     */
    private fun forgetLinksOfOldNetwork() {
        // Row 1544: only a real change of default network. The first callback after a cold start, an unblock on the same network
        // or a callback with no network at all keeps the links (the persisted ones are what makes the first play fast, #28).
        val now = runCatching { connectivityManager.activeNetwork }.getOrNull() ?: return
        val prevNetwork = linksNetwork
        linksNetwork = now
        if (prevNetwork == null || prevNetwork == now) return
        iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals.clearAll()
        freshLinkRefusals.clear() // row 1572: a refusal on the old network does not make the first one here a second
        iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.forgetDemotion() // row 1584
        val keep = player.currentMediaItem?.mediaId
        val before = songUrlCache.size
        songUrlCache.keys.removeAll { it != keep && it != "yt-video-$keep" }
        if (songUrlCache.size != before) persistSongUrlCache()
        Timber.tag(TAG).i("NET_CHANGED links_forgotten=%d", before - songUrlCache.size)
        // The next songs get their links again on the new network now, not at the next song change (the preload's own gates apply).
        preloadUpcomingItems()
    }

    /**
     * Playback rescue (owner 2026-12-17, «botón de pánico»). Main thread, only on the user's tap. As [forgetLinksOfOldNetwork]:
     * the cached links of every song but the loaded one are forgotten (its entry is its container lock, rows 40 and 828), with
     * the refusals kept here, and every song gets its retries back. The bytes, the downloads and the unavailable-songs list are
     * not touched. Returns the last song that failed (else the loaded one) for the rescue's test.
     */
    fun forgetLinksForRescue(): String? {
        freshLinkRefusals.clear()
        val keep = player.currentMediaItem?.mediaId
        val before = songUrlCache.size
        songUrlCache.keys.removeAll { it != keep && it != "yt-video-$keep" }
        if (songUrlCache.size != before) persistSongUrlCache()
        currentMediaIdRetryCount.clear()
        Timber.tag(TAG).i("RESCUE links_forgotten=%d", before - songUrlCache.size)
        return recentlyFailedSongs.lastOrNull() ?: keep
    }

    /**
     * Playback rescue, main thread, after its test song played: the loaded song had stopped on an error, so its link is dropped
     * and it is prepared again, as row 828's retry does (the bytes stay). False when it was not in error. Play/pause is left
     * as it was.
     */
    fun reloadFailedSongForRescue(): Boolean {
        if (player.playerError == null) return false
        val id = player.currentMediaItem?.mediaId ?: return false
        songUrlCache.remove(id)
        player.prepare()
        Timber.tag(TAG).i("RESCUE reloaded=true")
        return true
    }

    /**
     * Main thread. Real proof the network works while the queue is parked (no session to end): the queue goes back — not while
     * the manual switch is on (owner 2026-12-06: it stays parked until the switch goes off, [onManualOfflineSwitchedOff]).
     */
    private fun leaveParkedOfflineQueue(how: String) {
        if (offlineQueueSwap?.parked != true || dataStore.get(OfflineModeKey, false)) return
        Timber.tag(TAG).i("OFFLINE_QUEUE unparked reason=%s", how)
        finishOfflineQueue(networkProven = how != "auto_off")
    }

    /**
     * Owner 2026-12-06: the manual switch went off with the queue kept parked for it. A validated network brings it back at
     * once; a network Android has not validated gets the ONE probe of C4; with no network the return of it does (network_back).
     */
    private fun onManualOfflineSwitchedOff() {
        val swap = offlineQueueSwap?.takeIf { it.parked && it.generation == queueGeneration } ?: return
        when {
            iad1tya.echo.music.utils.NetworkState.validated.value -> leaveParkedOfflineQueue("manual_off")
            hasLiveInternetConnection() -> probeNetworkForParkedQueue(swap)
        }
    }

    // ── The switch saved with the queue (owner 2026-12-06, rows 705/717 limit (a)) ──────────────────────────────────────

    /** True while the switch saved with the restored [currentQueue] is still being read and taken back. */
    private fun offlineSwapAdoptionPending(): Boolean = pendingOfflineSwapAdoption?.queue === currentQueue

    /** Main thread. [swap] as it is now, for [PERSISTENT_OFFLINE_SWAP_FILE], with the fingerprint of the queue saved with it. */
    private fun offlineSwapSnapshot(swap: OfflineQueueSwap, queueFingerprint: Long): PersistOfflineSwap {
        val original = ArrayList<iad1tya.echo.music.models.MediaMetadata>(swap.original.size)
        val needsNetwork = ArrayList<Int>()
        swap.original.forEachIndexed { i, item ->
            val metadata = item.metadata ?: return@forEachIndexed
            if (i in swap.needsNetwork) needsNetwork.add(original.size)
            original.add(metadata)
        }
        return PersistOfflineSwap(
            original = original,
            needsNetwork = needsNetwork,
            entryIds = swap.entries.mapTo(ArrayList(swap.entries.size)) { it.id },
            entryRoles = OfflineQueuePlan.encodeRoles(swap.entries),
            heard = ArrayList(swap.heard),
            removed = ArrayList(swap.removed),
            lastCurrentId = swap.lastCurrentId,
            queueFingerprint = queueFingerprint,
        )
    }

    /**
     * On [queueWriteDispatcher] (or onDestroy's synchronous save). [progress] null: this queue has no switch, both saved files
     * go (under the lock of the writes). Otherwise [swap] when its originals or its queue changed, then [progress]. Skipped
     * when a newer save ([seq]) already wrote; a failed [swap] is written again by the next queue save.
     */
    private fun writeOfflineSwapFiles(swap: PersistOfflineSwap?, progress: PersistOfflineSwapProgress?, seq: Long) {
        runCatching {
            writeQueueSaveFile(seq) {
                if (progress == null) {
                    profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_FILE).takeIf { it.exists() }?.delete()
                    profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE).takeIf { it.exists() }?.delete()
                } else {
                    if (swap != null) writePersistedFileAtomically(PERSISTENT_OFFLINE_SWAP_FILE, swap)
                    writePersistedFileAtomically(PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE, progress)
                }
            }
        }.onFailure {
            if (swap != null) offlineSwapWriteFailed.set(true)
            Timber.tag(TAG).w("OFFLINE_QUEUE save failed: %s", privacySafeSummary(it))
        }
    }

    /** Main thread, the 10 s position checkpoint: only what was heard offline since, in the small progress file. */
    private fun saveOfflineSwapToDisk() {
        offlineSwapPersistDirty = false
        if (offlineSwapAdoptionPending()) return
        val swap = offlineQueueSwap?.takeIf { it.generation == queueGeneration && it === savedOfflineSwap } ?: return
        val progress = PersistOfflineSwapProgress(savedOfflineSwapFingerprint, ArrayList(swap.heard), swap.lastCurrentId)
        val seq = ++queueSaveSeq
        scope.launch(queueWriteDispatcher) { writeOfflineSwapFiles(null, progress, seq) }
    }

    /**
     * IO. The saved switch back as queue items; null when it cannot be read or was saved with another queue than the restored
     * one ([queueFingerprint]: two saves out of order, a kill between the two writes) — then it is deleted, nothing is restored
     * from it. What was heard since it was written comes from the progress file of the same queue.
     */
    private fun readSavedOfflineSwap(queueFingerprint: Long): SavedOfflineSwap? {
        val file = profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_FILE)
        val progressFile = profileFilesDir.resolve(PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE)
        if (!file.exists()) return null
        return runCatching {
            val saved = file.inputStream().use { fis -> ObjectInputStream(fis).use { it.readObject() as PersistOfflineSwap } }
            if (saved.queueFingerprint != queueFingerprint) {
                Timber.tag(TAG).i("OFFLINE_QUEUE saved switch dropped: saved with another queue")
                runCatching { file.delete() }
                runCatching { progressFile.delete() }
                return null
            }
            val entries = requireNotNull(OfflineQueuePlan.decodeEntries(saved.entryIds, saved.entryRoles))
            require(saved.needsNetwork.all { it in saved.original.indices })
            val progress = runCatching {
                progressFile.takeIf { it.exists() }?.inputStream()?.use { fis ->
                    ObjectInputStream(fis).use { it.readObject() as PersistOfflineSwapProgress }
                }
            }.getOrNull()?.takeIf { it.queueFingerprint == saved.queueFingerprint }
            SavedOfflineSwap(
                original = saved.original.map { it.toMediaItem() },
                needsNetwork = saved.needsNetwork.toHashSet(),
                entries = entries,
                heard = if (progress == null) saved.heard else saved.heard + progress.heard,
                removed = saved.removed,
                lastCurrentId = if (progress == null) saved.lastCurrentId else progress.lastCurrentId,
                queueFingerprint = saved.queueFingerprint,
            )
        }.onFailure {
            Timber.tag(TAG).w("OFFLINE_QUEUE saved switch unreadable: %s", privacySafeSummary(it))
            runCatching { file.delete() }
            runCatching { progressFile.delete() }
        }.getOrNull()
    }

    /**
     * Main thread, once the restored queue landed ([seedAfterInitialLoad]). The queue was the offline one when the app was
     * closed: its saved switch comes back PARKED, after the saved song index is applied (the way back is planned around the
     * song that really plays). A validated network brings the originals back at once, one Android has not validated gets the
     * ONE probe of C4, no network waits for its return; with the manual switch on it waits for the switch to go off; a session
     * already on takes it as it is. Until then nothing switches or tops up this queue.
     */
    private fun adoptSavedOfflineSwap(generation: Int) {
        val pending = pendingOfflineSwapAdoption ?: return
        if (pending.queue !== currentQueue) {
            pendingOfflineSwapAdoption = null
            return
        }
        scope.launch {
            val saved = pending.read.await()
            playerStateRestoreDone.first { it }
            if (pendingOfflineSwapAdoption === pending) pendingOfflineSwapAdoption = null
            if (saved != null && queueGeneration == generation && offlineQueueSwap == null && offlineQueueEditable()) {
                val swap = OfflineQueueSwap(generation, saved.original, saved.needsNetwork, saved.entries.toMutableList(), saved.lastCurrentId)
                swap.heard.addAll(saved.heard)
                swap.removed.addAll(saved.removed)
                offlineQueueSwap = swap
                Timber.tag(TAG).i("OFFLINE_QUEUE switch kept across a restart: originals=%d", swap.original.size)
                val waits = PlaybackOfflineSession.isActive || dataStore.get(OfflineModeKey, false)
                val validated = iad1tya.echo.music.utils.NetworkState.validated.value
                if (parkOfflineQueue(probe = !waits && !validated && hasLiveInternetConnection()) && !waits && validated) {
                    leaveParkedOfflineQueue("restart")
                }
                // Review of row 953: never assumed on disk (the restore's own filters may have saved another queue in the
                // meantime, a damaged automix file clears them): the pair is written again now, once per restart.
                if (offlineQueueSwap === swap && persistentQueueHint) {
                    queueDirty = false
                    saveQueueToDisk()
                }
            }
            // What the wait held back: a session already on switches this queue (or takes the parked one back) now.
            if (PlaybackOfflineSession.isActive && queueGeneration == generation) startOfflineQueueSwap(notify = false)
        }
    }

    /**
     * Every new current song (both advance paths, via rememberRecentRadioId). C1: the song left behind was heard — unless the
     * offline skip left it because it could not play. C5: an offline queue running out of unheard songs is topped up now
     * (with shuffle the heard ones sink to the end, so "the end" is never where the size says).
     */
    private fun noteOfflineQueueTransition(newId: String?) {
        if (newId.isNullOrEmpty()) return
        val skipTarget = offlineSkipTargetId
        offlineSkipTargetId = null
        offlineQueueSwap?.let { swap ->
            if (newId != swap.lastCurrentId) {
                swap.lastCurrentId?.let { leaving -> if (skipTarget != newId) swap.heard.add(leaving) }
                swap.lastCurrentId = newId
                offlineSwapPersistDirty = true
            }
        }
        if (offlineQueueModeNow()) extendOfflineQueue(resume = false)
    }

    /**
     * Rows 705/717: while the queue is offline (the session, its parked queue, the manual switch), the end of the queue goes on
     * with more of the offline library instead of stopping — the radio stays off, it is network — and with nothing new left
     * the library loops. "The end" counts the songs ahead that were not heard yet (C5). [resume]: the queue already ended and
     * waits for these songs. [force]: nothing ahead plays offline at all (the manual switch refused it) — the queue goes on
     * with the first new song, or stops when there is none. True when the top-up is on its way.
     */
    internal fun extendOfflineQueue(resume: Boolean, force: Boolean = false): Boolean {
        if (!playerInitialized.value) return false
        if (offlineQueueJob?.isActive == true) return false
        if (offlineQueueExtendJob?.isActive == true) {
            if (resume) offlineQueueResumePending = true
            if (force) offlineQueueSkipPending = true
            return true
        }
        // A queue still loading appends its own list after its first song (row 311): never fill ahead of it — nor ahead of the
        // switch saved with a restored queue, still being read (owner 2026-12-06).
        if (!offlineQueueEditable() || initialLoadPendingGeneration == queueGeneration || offlineSwapAdoptionPending()) return false
        // Repeat-all loops the queue the user has; only a forced continuation adds to it.
        if (!force && player.repeatMode == Player.REPEAT_MODE_ALL) return false
        val upcoming = indicesInPlayOrder(forward = true) ?: return false
        val swap = offlineQueueSwap
        val shuffle = player.shuffleModeEnabled
        val unheardAhead = upcoming.count { i ->
            val id = player.getMediaItemAt(i).mediaId
            !(shuffle && id in shufflePlayedIds) && swap?.heard?.contains(id) != true
        }
        if (!force && unheardAhead > 1) return false
        val current = player.currentMediaItem ?: return false
        val count = player.mediaItemCount
        val currentIndex = player.currentMediaItemIndex
        val generation = queueGeneration
        val lastIndexInQueue = HashMap<String, Int>()
        for (i in 0 until count) lastIndexInQueue[player.getMediaItemAt(i).mediaId] = i
        val ahead = upcoming.mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }.apply { add(current.mediaId) }
        offlineQueueResumePending = resume
        offlineQueueSkipPending = force
        offlineQueueExtendJob = scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    offlineLibraryFill(current, OfflineQueuePlan.BATCH, ahead, lastIndexInQueue, offlinePlayableMemo(), lastResort = true)
                }.getOrDefault(emptyList())
            }
            val shouldResume = offlineQueueResumePending
            val shouldSkip = offlineQueueSkipPending
            offlineQueueResumePending = false
            offlineQueueSkipPending = false
            if (!offlineQueueModeNow() || !offlineQueueEditable() || queueGeneration != generation ||
                player.mediaItemCount != count || player.currentMediaItemIndex != currentIndex
            ) return@launch
            if (items.isEmpty()) {
                if (shouldSkip) stopOnError()
                return@launch
            }
            val swapNow = offlineQueueSwap?.takeIf { reconcileOfflineQueueSwap(it) }
            if (swapNow == null) dropOfflineQueueSwap()
            player.addMediaItems(items)
            queueAddedIds.addAll(items.mapNotNull { it.mediaId }) // Row 1425: the queue's pick, not the user's
            swapNow?.entries?.addAll(items.map { OfflineQueuePlan.Entry(it.mediaId, OfflineQueuePlan.Role.FILL) })
            reapplyShuffleAfterOfflineEdit()
            Timber.tag(TAG).i("OFFLINE_QUEUE extend added=%d", items.size)
            if (shouldSkip) {
                val target = findNextOfflinePlayableIndex()
                if (target != null) skipToOfflinePlayableSong(target) else stopOnError()
            } else if (shouldResume && player.playbackState == Player.STATE_ENDED && player.playWhenReady && player.hasNextMediaItem()) {
                Timber.tag(TAG).i("START_CAUSE=offline_queue_continue")
                player.seekToNextMediaItem()
                player.play()
            }
        }
        return true
    }

    /**
     * Main thread. A playback error with a real connectivity cause (PlaybackErrorClassifier.isConnectivityFailure) on
     * [mediaId]. True when the session is on after it — one failure alone never starts it while a network exists, and the
     * retry of the same song is not a second one.
     */
    private fun noteOfflineConnectivityFailure(mediaId: String?): Boolean {
        if (!offlineSessionAllowed()) return false
        // A network Android still calls VALIDATED: it is asked to check again (once per network per 45 s, never on a VPN).
        iad1tya.echo.music.utils.NetworkState.reportNoInternet()
        onOfflineSessionEntered(
            PlaybackOfflineSession.onConnectivityFailure(
                itemId = mediaId,
                systemHasNetwork = hasLiveInternetConnection(),
                epoch = iad1tya.echo.music.utils.NetworkState.epoch.value,
            ),
        )
        armOfflineSessionExpiry()
        askOfflineSecondOpinion(mediaId)
        return PlaybackOfflineSession.isActive
    }

    private var offlineSecondOpinionJob: Job? = null

    /** Main thread. After a lone failure, ONE background resolve of another network song of the queue is the second one (row 690). */
    private fun askOfflineSecondOpinion(failedId: String?) {
        if (failedId == null || offlineSecondOpinionJob?.isActive == true) return
        if (!offlineQueueEditable() || dataStore.get(OfflineModeKey, false)) return
        if (!PlaybackOfflineSession.shouldAskSecondOpinion(hasLiveInternetConnection())) return
        val others = (listOfNotNull(player.currentMediaItem?.mediaId) +
            indicesInPlayOrder(forward = true).orEmpty().map { player.getMediaItemAt(it).mediaId })
            .filter { it != failedId && !it.isLocalMediaId() && !it.startsWith("http", ignoreCase = true) }
        val askedEpoch = iad1tya.echo.music.utils.NetworkState.epoch.value
        offlineSecondOpinionJob = scope.launch {
            val probeId = withContext(Dispatchers.IO) {
                runCatching {
                    val playable = offlinePlayableMemo()
                    others.firstOrNull { !playable(it) }
                }.getOrNull()
            } ?: return@launch
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    YTPlayerUtils.playerResponseForPlayback(
                        videoId = probeId,
                        audioQuality = audioQuality,
                        connectivityManager = connectivityManager,
                        context = this@MusicService,
                    )
                }.getOrElse { Result.failure(it) }
            }
            val error = outcome.exceptionOrNull()
            if (error == null) {
                noteNetworkResolveSucceeded()
            } else if (PlaybackOfflineSession.hasEvidence() && PlaybackErrorClassifier.isConnectivityCause(error) &&
                iad1tya.echo.music.utils.NetworkState.epoch.value == askedEpoch
            ) {
                // Only while the failure that asked still stands: a network change or a song that played voids both.
                noteOfflineConnectivityFailure(probeId)
            }
        }
    }

    /** Main thread. Only call it right after checking, live, that the system has no network at all. */
    private fun noteOfflineNoNetwork() {
        if (!offlineSessionAllowed()) return
        onOfflineSessionEntered(PlaybackOfflineSession.onNoNetwork(iad1tya.echo.music.utils.NetworkState.epoch.value))
        armOfflineSessionExpiry()
    }

    /** Main thread. Only call it when the screens' verdict «no internet on this network» holds now (see its collector). */
    private fun noteOfflineInternetCheckFailed() {
        onOfflineSessionEntered(PlaybackOfflineSession.onInternetCheckFailed(iad1tya.echo.music.utils.NetworkState.epoch.value))
        armOfflineSessionExpiry()
    }

    /** Any thread: the resolver calls it after every fresh network resolve. */
    internal fun noteNetworkResolveSucceeded() {
        iad1tya.echo.music.utils.NetworkState.noteLackedInternet(null)
        if (PlaybackOfflineSession.onNetworkWorked()) scope.launch { onOfflineSessionExited("resolved") }
        else if (offlineQueueParked) scope.launch { leaveParkedOfflineQueue("resolved") }
    }

    private var offlineSessionExpiryJob: Job? = null

    /**
     * The hard cap (PlaybackOfflineSession.MAX_AGE_MS after the last real evidence): ONE timer, re-armed only when new
     * evidence arrives. With no network at all when it fires, the session stays — the network's return ends it.
     */
    private fun armOfflineSessionExpiry() {
        offlineSessionExpiryJob?.cancel()
        val waitMs = PlaybackOfflineSession.msUntilExpiry() ?: return
        offlineSessionExpiryJob = scope.launch {
            delay(waitMs)
            if (PlaybackOfflineSession.expireIfDue(hasLiveInternetConnection())) onOfflineSessionExited("expired")
        }
    }

    /** Main thread. The current song has been READY since it became the current one: it holds audio already loaded. */
    private var currentSongWasReady = false

    /** Main thread. A seek inside a song that had been READY: see [maybeEndOfflineSessionOnReady]. */
    private var readyFollowsSeekInSong = false

    /** T21 (registry row 983, part 6): main thread. A song the user just started and when, until its first READY. */
    private var startReadyPending: Pair<String, Long>? = null

    /** Row 1455: main thread. A song reached by itself (AUTO) that is not READY yet: its START_STATE waits for its first READY. */
    private var autoStartStatePending: String? = null

    /**
     * Row 1451: what can keep a READY song silent (volume, mute, a manual DJ change or any fade-in — DJ or crossfade, `dj=` — owning the volume, a
     * crossfade, audio focus suppression). Numbers only. Row 1455: also for a song reached by itself (`via=auto`), not only one
     * the user started (`via=start`).
     */
    private fun logStartState(id: String, via: String) {
        Timber.tag(TAG).i(
            "START_STATE id=%s via=%s vol=%d user=%d muted=%b dj=%b xf=%b supp=%d",
            iad1tya.echo.music.utils.LogRedaction.forLog(id),
            via,
            (player.volume * 100).toInt(),
            if (playerVolumeInitialized) (playerVolume.value * 100).toInt() else -1,
            isMuted.value,
            manualDjJob?.isActive == true || manualFadeInJob?.isActive == true,
            isCrossfading,
            player.playbackSuppressionReason,
        )
    }

    /**
     * Main thread, on STATE_READY. A NETWORK item that plays (a probe, a cached URL, a song resolved before the session)
     * proves the internet works: the session ends, and failures still counting toward one are cleared even with no session.
     * An item that plays offline proves nothing and keeps them. O(1) when there is nothing to clear; the cache lookups run
     * on IO. The READY that follows a seek inside a song that had already been READY is the audio it had loaded (media3 goes
     * through BUFFERING on every seek), whatever the network: no proof either.
     */
    private fun maybeEndOfflineSessionOnReady() {
        val afterSeek = readyFollowsSeekInSong
        readyFollowsSeekInSong = false
        currentSongWasReady = true
        if (afterSeek) return
        if (!PlaybackOfflineSession.hasEvidence()) return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        scope.launch {
            val playsOffline = runCatching {
                withContext(Dispatchers.IO) {
                    val exportedUris = parseExportedFileUriMap(dataStore.data.first()[ExportedFileUrisKey].orEmpty())
                    offlinePlayableSource(mediaId, exportedUris) != null
                }
            }.getOrDefault(true)
            if (player.currentMediaItem?.mediaId != mediaId || player.playbackState != Player.STATE_READY) return@launch
            if (playsOffline) return@launch
            // With no network at all, READY is the audio already loaded (a seek inside it): no proof the internet works.
            if (!hasLiveInternetConnection()) return@launch
            if (PlaybackOfflineSession.onNetworkWorked()) onOfflineSessionExited("network_item_ready")
            else leaveParkedOfflineQueue("network_item_ready")
        }
    }

    /**
     * ONE timer per BUFFERING episode with playWhenReady (no polling). When it fires still buffering on a song that needs
     * the network, no resolution is in flight, and there is INDEPENDENT proof the network is the problem (no network now,
     * or — with the session off — two qualifying connectivity failures a moment ago), the queue goes on with the next
     * offline song. With the session ON the
     * buffering network item is the probe: it is left alone, however slow (cold PoToken / player JS on a low-end phone).
     */
    private fun updateOfflineStallWatchdog() {
        if (player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) {
            offlineStallJob?.cancel()
            offlineStallJob = null
            return
        }
        if (offlineStallJob?.isActive == true) return
        val armedIndex = player.currentMediaItemIndex
        offlineStallJob = scope.launch {
            delay(PlaybackOfflineSession.STALL_TIMEOUT_MS)
            if (player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) return@launch
            if (player.currentMediaItemIndex != armedIndex) {
                // Another song started buffering meanwhile: give it its own full window.
                offlineStallJob = null
                updateOfflineStallWatchdog()
                return@launch
            }
            if (_videoMode.value || castConnectionHandler?.isCasting?.value == true || !offlineSessionAllowed()) return@launch
            val mediaId = player.currentMediaItem?.mediaId ?: return@launch
            val exportedUris = runCatching {
                withContext(Dispatchers.IO) {
                    parseExportedFileUriMap(dataStore.data.first()[ExportedFileUrisKey].orEmpty())
                }
            }.getOrDefault(emptyMap())
            if (isPlayableOffline(mediaId, exportedUris)) return@launch
            // A resolution in flight (a fresh resolve after a retry cleared the URL, the probe) is not a stall: leave it.
            if (audioStreamResolveInFlight.get() > 0) return@launch
            val systemHasNetwork = hasLiveInternetConnection()
            val evidence = PlaybackOfflineSession.stallHasEvidence(systemHasNetwork)
            Timber.tag(TAG).i("OFFLINE_STALL id=%s evidence=%b", iad1tya.echo.music.utils.LogRedaction.forLog(mediaId), evidence)
            if (!evidence) return@launch
            onOfflineSessionEntered(
                PlaybackOfflineSession.onStall(systemHasNetwork, iad1tya.echo.music.utils.NetworkState.epoch.value),
            )
            armOfflineSessionExpiry()
            // Nothing offline ahead: keep buffering — the load error, when it comes, takes the normal error path.
            val offlineTargetIndex = findNextOfflinePlayableIndex() ?: return@launch
            skipToOfflinePlayableSong(offlineTargetIndex)
        }
    }

    internal fun stopOnError() {
        if (revertsHeldManualChangeOnFailure()) return // row 1592
        // Mark that the imminent pause is OURS, so onPlayWhenReadyChanged keeps pausedByNetwork (whereas a
        // genuine user/external pause clears it and is therefore never auto-resumed).
        expectingOwnStopPause = true
        // Row 854: a song stopped on an error does not «sigue desde lo cargado».
        offlineFromLoadedState.value = false
        if (player.playWhenReady) pausedByPlaybackFailure = true
        Timber.tag(TAG).i("START_CAUSE=error_stop")
        player.pause()
    }

    private fun updateNotification() {
        val customLayout = listOf(
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            if (currentSong.value?.song?.liked ==
                                true
                            ) {
                                R.string.action_remove_like
                            } else {
                                R.string.action_like
                            },
                        ),
                    )
                    .setIconResId(if (currentSong.value?.song?.liked == true) R.drawable.ic_heart else R.drawable.ic_heart_outline)
                    .setSessionCommand(CommandToggleLike)
                    .setEnabled(currentSong.value != null)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(
                        getString(
                            when (player.repeatMode) {
                                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                                else -> throw IllegalStateException()
                            },
                        ),
                    ).setIconResId(
                        when (player.repeatMode) {
                            REPEAT_MODE_OFF -> R.drawable.repeat
                            REPEAT_MODE_ONE -> R.drawable.repeat_one_on
                            REPEAT_MODE_ALL -> R.drawable.repeat_on
                            else -> throw IllegalStateException()
                        },
                    ).setSessionCommand(CommandToggleRepeatMode)
                    .build(),
                CommandButton
                    .Builder()
                    .setDisplayName(getString(if (player.shuffleModeEnabled) R.string.action_shuffle_off else R.string.action_shuffle_on))
                    .setIconResId(if (player.shuffleModeEnabled) R.drawable.shuffle_on else R.drawable.shuffle)
                    .setSessionCommand(CommandToggleShuffle)
                    .build(),
                CommandButton.Builder()
                    .setDisplayName(getString(R.string.start_radio))
                    .setIconResId(R.drawable.radio)
                    .setSessionCommand(CommandToggleStartRadio)
                    .setEnabled(currentSong.value != null)
                    .build(),
        )
        mediaSession.setCustomLayout(customLayout)
        // #44 — ALSO push it to the media-notification controller, or the like never updates in Android Auto.
        // Verified in the media3 1.10.1 bytecode: the GLOBAL setCustomLayout(list) only does
        // `sessionLegacyStub.customLayout = list` — a field write. The PER-CONTROLLER overload additionally
        // calls updateLegacySessionPlaybackState(), which is what actually rebuilds and BROADCASTS the
        // PlaybackStateCompat carrying the custom actions. Android Auto is a LEGACY client and reads the heart
        // from that PlaybackStateCompat, so with only the global call it kept showing the stale icon until some
        // PLAYER event (play/pause, track change, seek) republished the state by another route — and a "like"
        // changes nothing about the player. The phone notification was unaffected because its provider is
        // re-invoked separately, which is exactly why this looked like an Auto-only bug.
        // Additive and idempotent; null until that controller connects.
        mediaSession.mediaNotificationControllerInfo?.let { mediaSession.setCustomLayout(it, customLayout) }
    }

    internal suspend fun recoverSong(
        mediaId: String,
        playbackData: YTPlayerUtils.PlaybackData? = null,
        // True ONLY when the bytes are served from a user-initiated DOWNLOAD (full or partial hit of the
        // downloadCache): the user downloaded precisely to avoid network use, so the metadata/related
        // lookups below must not burn data in the background. Streaming-cache hits stay false — their
        // related prefetch feeds Mix-from-Playlist / Home and belongs to an online session.
        isOfflinePlayback: Boolean = false,
    ) {
        val song = database.song(mediaId).first()
        val mediaMetadata = withContext(Dispatchers.Main) {
            player.findNextMediaItemById(mediaId)?.metadata
        } ?: return
        val duration = song?.song?.duration?.takeIf { it != -1 }
            ?: mediaMetadata.duration.takeIf { it != -1 }
            ?: if (isOfflinePlayback) {
                -1 // downloaded playback: never hit the network just to fill in a duration
            } else {
                (playbackData?.videoDetails ?: YTPlayerUtils.playerResponseForMetadata(mediaId)
                    .getOrNull()?.videoDetails)?.lengthSeconds?.toInt() ?: -1
            }
        database.query {
            if (song == null) insert(mediaMetadata.copy(duration = duration))
            else {
                var updatedSong = song.song
                if (song.song.duration == -1) {
                    updatedSong = updatedSong.copy(duration = duration)
                }
                
                if (song.song.isVideo != mediaMetadata.isVideoSong) {
                    updatedSong = updatedSong.copy(isVideo = mediaMetadata.isVideoSong)
                }
                if (updatedSong != song.song) {
                    update(updatedSong)
                }
            }
        }
        // Row 1205 (review 1): one try per song and day (an answer with no related songs, or a failed read, is not asked again on
        // every play), through the same session cache and parallel cap as Inicio's related shelves.
        if (!isOfflinePlayback && !database.hasRelatedSongs(mediaId) && RelatedLookupMemo.firstToday(mediaId)) {
            val relatedPage = RelatedPageCache.related(mediaId)?.page ?: return
            database.query {
                relatedPage.songs
                    .map(SongItem::toMediaMetadata)
                    .onEach(::insert)
                    .map {
                        RelatedSongMap(
                            songId = mediaId,
                            relatedSongId = it.id
                        )
                    }
                    .forEach(::insert)
            }
        }
    }

    fun playQueue(
        queue: Queue,
        playWhenReady: Boolean = true,
        // FIX A (#27): true ONLY for the persistent-queue restore at process start. When true, the queue's
        // media items + saved seek are set but the player is left IDLE (NOT prepared), so an external
        // media-button PLAY at boot can't cold-start it. Any normal caller keeps the default (false) and
        // prepares+plays exactly as before.
        isRestore: Boolean = false,
        // Read only with isRestore = true: false leaves the queue IDLE (not prepared, nothing downloaded) — the device-sync mirror of
        // another device's playback, which this player only shows.
        prepareRestore: Boolean = true,
    ) {
        // Owner-approved «Radio de artista mejorada»: from its second page the artist radio picks among songs never heard
        // (rows 645/650), read-only; its first page is not judged, as before. Set first, before the remote-control branch below
        // can fetch the queue's (memoized) first page and then fall back to playing it here.
        (queue as? YouTubeQueue)?.useHeard { song -> song.toMediaItem().isHeardForSmartQueue(null) }
        // Row 556 (owner 2026-10-31, as Spotify does it): while this device is only CONTROLLING another one, a queue the user starts
        // here plays THERE. Before, searching and playing a song on the phone while it controlled the tablet made the phone play it
        // and the tablet go quiet («ya no continuó esa canción en la tablet sino en mi cel»). If the order cannot be sent, play here.
        if (!isRestore && playWhenReady && !remoteRedirectBypass && iad1tya.echo.music.devicesync.RemotePlayback.active) {
            val engine = deviceSync
            if (engine != null) {
                if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + Job()
                scope.launch {
                    val sent = runCatching { engine.sendQueueToRemote(queue.getInitialStatus(), queue.contextId) }.getOrDefault(false)
                    if (!sent) {
                        Timber.tag(TAG).w("Queue could not be sent to the controlled device — playing here")
                        remoteRedirectBypass = true
                        try {
                            playQueue(queue, playWhenReady, isRestore)
                        } finally {
                            remoteRedirectBypass = false
                        }
                    }
                }
                return
            }
        }
        // A new queue invalidates any radio-seed coroutine still running for the OLD one — see
        // [queueGeneration]'s own doc comment. Bumped FIRST, before anything async below, so a seed
        // that already captured the old value cannot slip in front of this increment.
        //
        // Ronda 10 (dueño: "es como si hubieran dos colas que pelean y luego decide la cola
        // equivocada" — reproducir manualmente la 1ra canción de una playlist una SEGUNDA vez dejaba
        // de continuar con el resto). This same counter also guards playQueue() against ITSELF: two
        // overlapping calls (a fast double-tap, or a slow first fetch still in flight when a second
        // tap fires) each run their own async queue.getInitialStatus() fetch, and whichever ONE
        // resolves LAST used to win unconditionally — player.setMediaItems(...) below had no check
        // that this was still the active call, so a slow STALE fetch from the FIRST tap could land
        // after the second tap's fetch already set up the real queue, silently overwriting it (and
        // every field after it: radioSeedPool, contextProfile, radioAnchorId, radioOriginContextId)
        // with the first, now-obsolete attempt. [myGeneration] captured here identifies THIS call;
        // checked again right before the player is touched below.
        queueGeneration++
        val myGeneration = queueGeneration
        // #27: a genuine user-initiated playQueue (playWhenReady=true) clears the restore veto so external
        // controls work normally. A restore calls this with playWhenReady=false and leaves it armed.
        if (playWhenReady) awaitingFirstUserPlay = false
        _mixActive.value = false  // fresh user-chosen queue → Mix/Radio no longer active
        // Fresh user queue → the old autoplay chips no longer describe what will play next. Clearing the
        // seed cache also re-allows one refresh for the NEXT radio seed (still once-per-seed bounded).
        _autoplayChips.value = emptyList()
        _queueReasons.value = emptyMap() // Row 1681: a new queue starts without the old queue's reasons
        recentLiveListens = emptyList() // Row 1692: live or studio is read again from what this queue plays
        _autoplaySelectedChip.value = null
        autoplayChipsSeedId = null
        if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main) + Job()

        
        if (!playerInitialized.value) {
            Timber.tag(TAG).w("playQueue called before player initialization, queuing request")
            scope.launch {
                playerInitialized.first { it }
                playQueue(queue, playWhenReady, isRestore, prepareRestore)
            }
            return
        }

        // Ronda 10 (dueño: vio "a continuación" armarse bien para la canción nueva y, minutos
        // después, verla reemplazada de golpe por la cola de la canción ANTERIOR — con sus propios
        // ojos, sin tocar nada). Causa: el crossfade precarga un segundo ExoPlayer + agenda un job
        // temporizado según cuánto le queda a la canción VIEJA, en `scheduleCrossfade()` — un
        // mecanismo enteramente aparte de [queueGeneration] (que solo cubre el seed de radio /
        // appendSeed). Una cola nueva reemplaza `player` con `setMediaItems(...)` más abajo, pero
        // nunca cancelaba ese job viejo ni soltaba ese segundo reproductor — así que, cuando su
        // propio temporizador vencía (el punto en el que la canción VIEJA habría terminado), el
        // swap se disparaba solo y publicaba esa cola vieja como la actual, sin que nada de lo de
        // arriba lo hubiera evitado. Cancelar aquí, ANTES de tocar nada de la cola nueva, para que
        // ningún crossfade heredado de la sesión anterior pueda sobrevivir a un playQueue() fresco.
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
        // Same guard scheduleCrossfade() itself uses before touching secondaryPlayer: while isCrossfading
        // is true the swap is already underway (performCrossfadeSwap → cleanupCrossfade owns it from
        // here), so only the not-yet-fired jobs above are ours to cancel — never reach into a live swap.
        if (!isCrossfading) {
            if (secondaryPlayer != null) {
                Timber.tag(TAG).i("CROSSFADE_TRACE playQueue cancelled a stale pending crossfade from the outgoing queue")
            }
            secondaryPlayer?.let {
                playerSilenceProcessors.remove(it)
                playerNormProcessors.remove(it)
                playerLimiterProcessors.remove(it)
                playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
                runCatching { it.stop() }
                runCatching { it.release() }
            }
            secondaryPlayer = null
        }

        // LAST instant the outgoing queue is still reachable — the next line drops it. A playlist -> album
        // jump snapshots it here so the user can be offered a way back; every other transition (including
        // the boot restore, whose outgoing queue is EmptyQueue with a null context) is a no-op.
        captureQueueForResumeOffer(queue, isRestore)
        // Row 988: same instant — the song playing now is where «Anterior» goes back to from the first song of the new queue.
        if (!isRestore) rememberSongBeforeQueue() else songBeforeQueueAnchorId = null

        // The shuffle memoization caches describe the queue that is being replaced right here: from this
        // point every entry in them is keyed to a media id that is about to leave the timeline. Dropping
        // them is what gives [shuffleArtistCache] a bounded lifetime (it has no other invalidation) and
        // it costs nothing measurable — a brand-new queue's ids miss the cache anyway. Order-neutral by
        // construction: both values are re-derived, identically, on demand.
        clearShuffleCaches()
        // "Heard before" describes the OUTGOING list's screen seed; the new queue brings its own (or none).
        shuffleHeardBeforeIds.clear()

        // Fila #311 — the continuation state below used to be reassigned ONLY after the async fetch,
        // so for the whole fetch window it still described the PREVIOUS queue: any seed or pagination
        // that ran in that window (see [initialLoadPendingGeneration]) steered by the old song's anchor
        // and the old collection's pool. Reset it here, synchronously, to what is already known about
        // the NEW queue; the async block below refines it exactly as before once the items land.
        radioSeedPool = emptyList()
        radioSeedTitle = null
        contextProfile = null
        contextSteerActive = false
        exactStyle.resetForNewQueue()
        val tappedAnchor = queue.preloadItem
            ?.takeIf { !it.id.isLocalMediaId() && !it.id.startsWith("http", ignoreCase = true) }
        radioAnchorId = tappedAnchor?.id
        radioAnchorMetadata = tappedAnchor
        queueAddedIds.clear()
        radioOriginContextId = queue.contextId
        queueSourceRoute = (queue as? ListQueue)?.sourceRoute
            // Row 1039 (review 8): an album opened as itself carries its page too (saved with the queue).
            ?: (queue as? LocalAlbumRadio)?.sourceRoute ?: (queue as? YouTubeAlbumRadio)?.sourceRoute
        // Claimed BEFORE the preload block below: media3 dispatches the preload item's PLAYLIST_CHANGED
        // transition synchronously inside setMediaItem(), and that transition is exactly what fires the
        // B3 pre-seed (and scheduleCrossfade's seed) for a one-item timeline.
        initialLoadPendingGeneration = myGeneration

        currentQueue = queue
        queueTitle = null
        // Arm the adoption latch: from here until the context is adopted below, the transition path must
        // not attribute this queue's opener to the PREVIOUS list.
        contextAdoptionPendingAt = android.os.SystemClock.elapsedRealtime()
        // NOTE: the Enhanced Shuffle context is deliberately NOT adopted here — see the adoption site
        // further down, after the items actually land on the timeline. Flipping it at this point (before
        // an async fetch that can take seconds on mobile data) meant every song the OLD queue advanced to
        // while the NEW one loaded was recorded into the NEW queue's memory: songs marked as heard in a
        // playlist that never played them, and their real playlist never learning they were.
        // Warms the taste cache for smart shuffle / autoplay — row 1718: once the tapped song sounds, not at the tap: its two
        // large reads held Room's four query threads while the song's own stream lookup waited behind them (starts of 13 s).
        tasteWarmAwaitsReady = true
        // Shuffle reset on a NEW queue is intentional when PersistentShuffleAcrossQueues is off.
        // Two things made it read as "shuffle is broken":
        //
        //  1. A RESTORE came through here too. Restoring the persistent queue after the process died is
        //     the SAME queue coming back, not the user starting a new one — so shuffle was cleared on
        //     every single app start, which is what made "remember shuffle" a permanent no-op.
        //
        //  2. The clear below fires onShuffleModeEnabledChanged(false), which PERSISTS false to
        //     ShuffleModeKey. So the app's own reset destroyed the user's remembered preference; the
        //     boot-time read at :1211 could then only ever see false. suppressShuffleModePersist stops
        //     this programmatic reset from being mistaken for a user action. (The dead
        //     `previousShuffleEnabled` local that used to sit here was the fingerprint of the
        //     restore-afterwards line that was never written.)
        val persistShuffleAcrossQueues = dataStore.get(PersistentShuffleAcrossQueuesKey, false)
        if ((!persistShuffleAcrossQueues || queue.playsInOwnOrder) && !isRestore && player.shuffleModeEnabled) {
            suppressShuffleModePersist = true
            try {
                player.shuffleModeEnabled = false
            } finally {
                suppressShuffleModePersist = false
            }
        }
        
        originalQueueSize = 0
        if (queue.preloadItem != null) {
            // Drop the quality-change survivor HERE, not in playQueue's prologue: the pin protects an IN-FLIGHT
            // stream, and until this line the old stream is still playing. playQueue is async and can abort
            // without ever touching the player (empty initial status, getInitialStatus throwing offline —
            // SilentHandler swallows it), which would have left the still-audible track with its lock deleted
            // and nothing able to restore it. Only the two sites that actually re-point the player may drop it.
            dropQualityPin()
            player.setMediaItem(queue.preloadItem!!.toMediaItem())
            player.prepare()
            player.playWhenReady = playWhenReady
        }
        // How many items the queue actually produced, BEFORE any filter. Read only to explain an empty
        // queue below: "the source gave us nothing" and "our own filters ate everything" look identical
        // from here and need opposite fixes. A count is not user data — no title, artist or id is logged.
        var fetchedCount = 0
        val initialLoadJob = scope.launch(SilentHandler) {
            val rawStatus =
                withContext(Dispatchers.IO) {
                    // Do NOT apply filterNonMusicForAutoQueue here: user-chosen queues (LocalAlbumRadio,
                    // ListQueue, playlists, liked) often have musicVideoType=null on plain audio rows from
                    // the DB — filtering them emptied albums so taps silently no-op'd (0.6.176 regression).
                    // Non-music filtering belongs only on automatic radio/related appends.
                    val fetched = queue.getInitialStatus()
                    fetchedCount = fetched.items.size
                    fetched
                        .filterExplicit(dataStore.get(HideExplicitKey, false))
                        // protectAnchor: THIS is the queue the user just started by tapping something. The
                        // tapped item must survive the hide-videos preference (which Data Saver turns on by
                        // itself) or the tap plays nothing at all — see the owner report on
                        // Queue.Status.filterVideoSongs. Every OTHER call site in this file is an automatic
                        // radio / autoplay append and deliberately keeps the old, unprotected behaviour.
                        .filterVideoSongs(
                            disableVideos = dataStore.get(HideVideoSongsKey, false) ||
                                dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false),
                            protectAnchor = true,
                        )
                }
            // Duplicate ROWS of one mediaId (a playlist can hold the same song twice) defeat the id-keyed
            // no-repeat memory: both rows play, and the second reads as a repeat. Context queues dedupe at
            // load (first occurrence wins; the tapped start item is preserved by remapping its index).
            // Classic queues keep duplicates — the user's literal list is not ours to edit.
            val dedupedStatus = if (enhancedShuffleHint &&
                queue.contextId != null &&
                rawStatus.items.size != rawStatus.items.distinctBy { it.mediaId }.size
            ) {
                val startItem = rawStatus.items.getOrNull(rawStatus.mediaItemIndex)
                val deduped = rawStatus.items.distinctBy { it.mediaId }
                val newIndex = startItem?.let { s -> deduped.indexOfFirst { it.mediaId == s.mediaId } }
                    ?.takeIf { it >= 0 } ?: 0
                rawStatus.copy(items = deduped, mediaItemIndex = newIndex)
            } else {
                rawStatus
            }.let { status ->
                // Owner 2026-10-06 ("cualquier canción que ya no esté disponible no se la muestres… sin
                // importar que pertenezca a una lista mía"): songs known to be unavailable (greyed out by
                // YouTube Music, or confirmed failures — see UnavailableRegistry) never enter ANY queue,
                // the user's own lists and Me gusta included. The song the queue starts on is kept: the
                // user picked it, and the player explains and skips it exactly as before. Nothing is
                // removed from the list itself — only from this playback.
                val hidden = iad1tya.echo.music.utils.UnavailableSongs.ids.value
                if (hidden.isEmpty()) return@let status
                val start = status.mediaItemIndex
                // A song whose audio is fully on disk (download or complete listen cache) plays with no
                // network at all, so it is never skipped here.
                val kept = status.items.withIndex().filter { (i, mi) ->
                    i == start || mi.mediaId !in hidden || isSongFullyCached(mi.mediaId)
                }
                if (kept.size == status.items.size) return@let status
                Timber.tag(TAG).i(
                    "UNAVAILABLE playQueue skipped %d of %d",
                    status.items.size - kept.size, status.items.size,
                )
                status.copy(
                    items = kept.map { it.value },
                    mediaItemIndex = kept.indexOfFirst { it.index == start }.coerceAtLeast(0),
                )
            }.let { status ->
                // Owner 2026-12-20 («Aura propone la mitad»): the radio of a tapped song gets Aura's own songs woven into what
                // follows it, before the lane, no-repeat and live/studio filters below judge all of it alike.
                if (queue !is YouTubeQueue || !queue.isSongRadio || tappedAnchor == null || status.items.size < 2) return@let status
                val split = status.mediaItemIndex.coerceIn(0, status.items.size - 1) + 1
                val tail = status.items.subList(split, status.items.size)
                val woven = withAuraOwnCandidates(tail, tappedAnchor.artists.map { it.name }, queue.contextId, "tap")
                if (woven.size == tail.size) status else status.copy(items = status.items.subList(0, split) + woven)
            }
            // Fila #311 — a one-song tap (YouTubeQueue + preloadItem) now keeps its OWN list as its
            // continuation instead of having it replaced by a racing seed (see
            // [initialLoadPendingGeneration]). That list is YouTube's radio for the tapped song — the
            // same list tryRadio would fetch for this anchor — so it gets the same anchor-lane filter
            // appendSeed's first batch had (fila #300/#307). Only what comes AFTER the tapped song is
            // judged; the song itself and anything before it are untouched. Fail-neutral: any error or
            // an unknown anchor lane keeps the list exactly as YouTube returned it.
            val laneStatus = if (
                keepGenreLaneHint && tappedAnchor != null && queue is YouTubeQueue &&
                dedupedStatus.items.size > 2
            ) {
                runCatching {
                    val split = dedupedStatus.mediaItemIndex.coerceIn(0, dedupedStatus.items.size - 1) + 1
                    val head = dedupedStatus.items.subList(0, split)
                    val tail = dedupedStatus.items.subList(split, dedupedStatus.items.size)
                    val anchorArtists = tappedAnchor.artists.map { it.name }.filter { it.isNotBlank() }.distinct()
                    val candidateArtists = (anchorArtists + tail.flatMap { it.metadata?.artists.orEmpty() }.map { it.name })
                        .filter { it.isNotBlank() }
                        .distinct()
                        .take(GENRE_LEARN_PER_RUN)
                    // Row 999 (second review D-2): the seed artist's page is read NEXT TO the genre lookups and awaited in the same
                    // bounded window (no extra wait), so the tapped song's first batch is judged with what it says.
                    val seedStudy = if (keepGenreLaneHint) startSeedArtistStudy(tappedAnchor, emptyList(), collection = false, generation = myGeneration) else null
                    if (seedStudy != null) exactStyle.seedStudyAwaited.set(true)
                    if (candidateArtists.isNotEmpty()) {
                        // Same enrich-before-score as appendSeed: anchor first, on its own failure
                        // budget (fila #309), bounded by ENRICH_BEFORE_SCORE_MS. The tapped song is
                        // already playing from the preload, so this wait is not audible.
                        val enrichJob = scope.launch(Dispatchers.IO + SilentHandler) {
                            runCatching {
                                if (anchorArtists.isNotEmpty()) {
                                    iad1tya.echo.music.reco.GenreCache.enrich(
                                        this@MusicService, anchorArtists, onlyWifi = true,
                                    )
                                }
                                iad1tya.echo.music.reco.GenreCache.enrich(
                                    this@MusicService, candidateArtists, onlyWifi = true,
                                )
                            }
                        }
                        val waited = withTimeoutOrNull(ENRICH_BEFORE_SCORE_MS) { enrichJob.join(); seedStudy?.join() } != null
                        Timber.tag(TAG).i(
                            "CTX_GENRE enrich-before-score (playQueue): %d artists, completed=%b",
                            candidateArtists.size, waited,
                        )
                    } else if (seedStudy != null) {
                        withTimeoutOrNull(ENRICH_BEFORE_SCORE_MS) { seedStudy.join() }
                    }
                    val genres = withContext(Dispatchers.IO) {
                        runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService) }
                            .getOrDefault(emptyMap())
                    }
                    val laneKept = anchorLanePartition(tail, tappedAnchor, genres, "playQueue")?.first
                    // Fila 354 — and the tapped song's EXACT style/language (ExactStyleGate.kt). No search here:
                    // if little survives, the list just ends sooner and the normal seed (which does search the
                    // style) continues it. A YouTube playlist tap is never judged — only a song's own radio.
                    val playlistTap = (queue as? YouTubeQueue)?.metricsPlaylistId?.let { !it.startsWith("RD") } == true
                    val kept = if (playlistTap) {
                        laneKept
                    } else {
                        exactStyleFilter(
                            items = laneKept ?: tail,
                            anchor = tappedAnchor,
                            collection = false,
                            site = "playQueue",
                            minMatches = iad1tya.echo.music.reco.StyleContinuity.MIN_MATCHES,
                            allowSearch = false,
                            generation = myGeneration,
                        ) ?: laneKept
                    }
                    if (kept == null || kept == tail) {
                        dedupedStatus
                    } else {
                        dedupedStatus.copy(items = head + kept)
                    }
                }.getOrDefault(dedupedStatus)
            } else {
                dedupedStatus
            }
            val initialStatus = if (
                queue is YouTubeQueue && queue.isSongRadio && laneStatus.items.size > 1
            ) {
                recentlyPlayedIds()
                everPlayedIds()
                val split = laneStatus.mediaItemIndex.coerceIn(0, laneStatus.items.size - 1) + 1
                val tail = laneStatus.items.subList(split, laneStatus.items.size)
                val seenIds = laneStatus.items.subList(0, split).mapTo(HashSet()) { it.mediaId }
                val seenKeys = laneStatus.items.subList(0, split).mapNotNullTo(HashSet()) { it.noRepeatLookupKey() }
                // Row 1692: the radio of a studio song brings studio songs, of a live one live songs.
                val tappedMode = if (laneStatus.items[split - 1].isLiveRecording()) {
                    iad1tya.echo.music.reco.LiveVersion.Mode.LIVE
                } else {
                    iad1tya.echo.music.reco.LiveVersion.Mode.STUDIO
                }
                val kept = tail.filterNot { it.isHeardForSmartQueue(null) }.filter { item ->
                    val key = item.noRepeatLookupKey()
                    item.mediaId !in seenIds && (key == null || key !in seenKeys) &&
                        seenIds.add(item.mediaId) && (key == null || seenKeys.add(key))
                }.let { fresh -> iad1tya.echo.music.reco.LiveVersion.keep(tappedMode, fresh) { it.isLiveRecording() } }
                if (kept.isEmpty() && tail.isNotEmpty()) heardFilterEmptiedGeneration = myGeneration
                if (kept.size == tail.size) laneStatus else laneStatus.copy(items = laneStatus.items.subList(0, split) + kept)
            } else {
                laneStatus
            }
            // STALE CALL GUARD — see [myGeneration]'s doc comment at the top of this function: a NEWER
            // playQueue() already superseded this one while its fetch was in flight. Abandon here,
            // before touching the player OR any of the fields below (radioSeedPool, contextProfile,
            // radioAnchorId, radioOriginContextId, sessionPlayedIds) — every one of them belongs to
            // whichever call is still current, never to a call the user has already moved past.
            if (queueGeneration != myGeneration) {
                // Diagnostic only (ronda 10, dueño: "sigo con el mismo problema, no arreglaste nada"):
                // the guard's own abort was silent, so a log could never PROVE it fired — only its
                // absence could ever be seen, indistinguishable from "the race never happened this
                // session". No user data: just the two generation counters.
                Timber.tag(TAG).i("QUEUE_RACE_GUARD playQueue aborted stale mine=%d now=%d", myGeneration, queueGeneration)
                return@launch
            }
            // Ronda 10 (dueño: "en la búsqueda... la cola no cambia con cada canción que reproduzco").
            // This used to unconditionally abandon the WHOLE queue setup — never reaching the
            // addMediaItems below, and never reaching radioAnchorId/radioOriginContextId/radioSeedPool
            // further down — whenever the PRELOADED single item's own playback had hit STATE_IDLE by the
            // time this independent network fetch (YouTube.next(), a full radio/related list) resolved.
            // Tapping search results back-to-back is exactly the pattern that starves the preload item of
            // buffering time and/or races a transient stream-resolution hiccup into a fatal player error
            // (which Media3 surfaces as STATE_IDLE) — at which point this line used to throw away a
            // perfectly good, independently-fetched continuation queue for a reason that has nothing to
            // do with whether that queue's own content is valid. The stale-call guard right above this
            // (queueGeneration) already covers "a newer tap superseded this one" precisely, by call
            // identity rather than by a proxy signal — this raw-state check was redundant with it AND
            // wrong whenever they disagreed. Logged (no user data, just the state code) so a future log
            // can confirm which of the two guards was actually the one protecting a given session.
            if (queue.preloadItem != null && player.playbackState == STATE_IDLE) {
                Timber.tag(TAG).i("playQueue: preload item was STATE_IDLE at fetch completion, continuing anyway (gen=%d)", myGeneration)
            }
            if (initialStatus.title != null) {
                queueTitle = initialStatus.title
            }
            if (initialStatus.items.isEmpty()) {
                // NEVER return in silence here. This single line is what the owner experienced as
                // "toco un vídeo y no hace nada" (2026-09-16): the tap reached the service, the service
                // decided there was nothing to play, and nobody was told — not the user, not the log.
                // protectAnchor above stops the video case from ever reaching this point again, but the
                // branch itself stays reachable (an empty playlist, a region-blocked radio, every item
                // explicit with "hide explicit" on), and every one of those deserves an explanation.
                // Counts only: rule 4 of AGENTS.md — no title, artist or id in the log the owner shares.
                Timber.tag(TAG).w(
                    "playQueue: nothing to play — the queue returned %d item(s) and %s",
                    fetchedCount,
                    if (fetchedCount > 0) "the content filters removed all of them" else "the source was empty",
                )
                // Only when OUR filters are the reason, and never on a restore (that runs with no one
                // looking at the screen): a toast then explains an app that otherwise looks broken.
                // Row 805: with a screen showing, the notice carries «Ver filtros» instead.
                if (!isRestore && fetchedCount > 0 &&
                    !ActionNotices.post(ActionNotices.Kind.QUEUE_EMPTY_AFTER_FILTERS)
                ) {
                    runCatching {
                        Toast.makeText(
                            this@MusicService,
                            getString(R.string.queue_empty_after_filters),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                return@launch
            }

            originalQueueSize = initialStatus.items.size
            if (queue.preloadItem != null) {
                val safeIndex = initialStatus.mediaItemIndex.coerceIn(0, (initialStatus.items.size - 1).coerceAtLeast(0))
                player.addMediaItems(
                    0,
                    initialStatus.items.subList(0, safeIndex)
                )
                player.addMediaItems(
                    initialStatus.items.subList(
                        (safeIndex + 1).coerceAtMost(initialStatus.items.size),
                        initialStatus.items.size
                    )
                )
                // Fila #311 — the tapped song's own radio list is now its continuation (no seed replaces
                // it any more), so it lights the player's radio indicator the way that seed used to.
                if (queue is YouTubeQueue && initialStatus.items.size > 1) _mixActive.value = true
            } else {
                val safeIndex = initialStatus.mediaItemIndex.coerceIn(0, (initialStatus.items.size - 1).coerceAtLeast(0))
                // The other site that genuinely ends the in-flight stream — see the note at the preloadItem
                // branch above.
                dropQualityPin()
                if (isRestore && !prepareRestore) player.stop()
                // Review C4: decided BEFORE the items land, so the transition setMediaItems fires is already seen as a mirror's (or not).
                mirrorUnprepared = isRestore && !prepareRestore
                player.setMediaItems(
                    initialStatus.items,
                    safeIndex,
                    initialStatus.position,
                )
                if (isRestore && !prepareRestore) {
                    player.playWhenReady = false
                    mirrorUnprepared = true
                    if (!userHasForegroundedThisProcess) awaitingFirstUserPlay = true
                } else if (isRestore) {
                    // FIX A (#27): RESTORE — prepare the queue (so the mini-player / notification / Android Auto
                    // show the song + the widget/UI resume works) but leave it PAUSED, and arm
                    // awaitingFirstUserPlay. The real anti-phantom guard is the onPlayerCommandRequest veto in
                    // MediaLibrarySessionCallback: while armed, an external PLAY (BT/headset/car/watch/notif)
                    // is rejected BEFORE media3 can prepare()+play() the restored queue. Cleared the instant the
                    // user genuinely engages (in-app play, opening the app, widget tap, or real playback start).
                    player.prepare()
                    player.playWhenReady = false
                    // Don't re-arm if the user already foregrounded the app (race: restore runs async after bind).
                    if (!userHasForegroundedThisProcess) awaitingFirstUserPlay = true
                } else {
                    player.prepare()
                    // Use play() (not just playWhenReady=true) so playback actually starts on the first
                    // try — for direct-URL media (podcasts) setting the flag alone sometimes left it
                    // prepared-but-paused until a manual pause→play.
                    if (playWhenReady) player.play() else player.playWhenReady = false
                }
            }

            // Row 988: the queue has landed — the song it starts on (another device's mirror offers nothing to go back to).
            if (isRestore && !prepareRestore) dropSongBeforeQueue() else songBeforeQueueAnchorId = player.currentMediaItem?.mediaId

            // NO-REPEAT: seed the session-wide dedupe with the ENTIRE initial queue so the infinite radio's
            // pagination / re-seed can never resurface a song that was already part of the queue the user
            // started from. Records the full list regardless of the preload/normal branch above.
            sessionPlayedIds.addAll(initialStatus.items.mapNotNull { it.mediaId })
            sessionPlayedDedupKeys.addAll(initialStatus.items.mapNotNull { it.dedupKeyOrNull() })
            sessionPlayedDedupKeys.addAll(initialStatus.items.mapNotNull { it.versionKeyOrNull() }) // Row 1220

            // Phase A #1/#6 — multi-seed pool: snapshot the collection's tracks so a later re-seed preserves its
            // artist/genre mix instead of collapsing to the single last song. Skip pure radios (YouTubeQueue) —
            // those are already a single-song radio and must keep last-song seeding. Reassigned every playQueue.
            radioSeedPool = if (queue is iad1tya.echo.music.playback.queues.YouTubeQueue) emptyList()
                else initialStatus.items.mapNotNull { it.metadata }
            // Row 345b — the collection's own NAME ("Cumbias cristianas") is the clearest style signal it has.
            radioSeedTitle = if (queue is iad1tya.echo.music.playback.queues.YouTubeQueue) null else initialStatus.title
            // A tapped song's radio is the infinite queue's first batch (row 311): its songs are queue picks too.
            // Row 1425: and the first batch of a YouTube mix («RD…») started from a song, whose next pages already count as the queue's.
            // Row 1429: only a mix started from a song the user tapped (its preload item), never a curated list (RDCLAK/RDTMAK) or a
            // mix the user opened himself (an artist's radio/shuffle, a new-release mix): those songs are the user's choice.
            val started = player.currentMediaItem?.mediaId
            val mixFromSong = started != null && !started.isLocalMediaId() && !started.startsWith("http", ignoreCase = true) &&
                queue.preloadItem != null &&
                (queue as? YouTubeQueue)?.metricsPlaylistId?.let { it.startsWith("RD") && !it.startsWith("RDCLAK") && !it.startsWith("RDTMAK") } == true
            if (!isRestore && queue is YouTubeQueue && initialStatus.items.size > 1 &&
                (queue.automaticRadio || queue.isSongRadio || mixFromSong)
            ) {
                queueAddedIds.addAll(initialStatus.items.mapNotNull { it.mediaId.takeIf { id -> id != started } })
                // Fresh review (row 1703): the songs Aura wove into a tapped song's radio never pass through orderedByTaste, so they
                // carry the AURA mark from here; «Mi gusto» then counts them as Aura's, not YouTube's.
                val auraBit = iad1tya.echo.music.reco.QueueHitStats.AURA_BIT
                // Second fresh review: only a tapped song's radio has Aura's songs woven in; a fresh mark replaces an old batch's.
                if (queue.isSongRadio) initialStatus.items.forEach { mi ->
                    if (mi.mediaId != started && AuraOwnState.wasProposed(mi.mediaId)) {
                        smartLiftFlags[mi.mediaId] = SmartLift(auraBit, 0L, -1, 0, false)
                    }
                }
            }
            // STUDY THE COLLECTION NOW, not when it ends (owner 2026-10-04: "quiero que la cola antes de
            // empezar estudie la playlist para saber con qué seguir"). The genre profile that steers the
            // continuation is built from GenreCache, and the only lookup of the collection's own artists
            // used to be a fire-and-forget at the FIRST re-seed — i.e. at the very end, racing the seed it
            // was meant to inform, so the first continuation batch was often steered by a profile that
            // knew too little to activate (coverage < 30 %). Looking the most frequent artists up while the
            // list is still playing (minutes or hours of slack) means the profile is complete when it is
            // needed. Bounded: GenreCache.enrich skips known artists, caps at 15 lookups, caches definitive
            // misses forever and honours the network preference — a list it has already studied costs zero.
            if (keepGenreLaneHint && radioSeedPool.size > 1 && !(isRestore && !prepareRestore)) {
                val studyNames = iad1tya.echo.music.reco.ContextPattern.studyArtists(
                    radioSeedPool.mapNotNull { it.artists.firstOrNull()?.name },
                    CONTEXT_STUDY_ARTISTS,
                )
                if (studyNames.isNotEmpty()) {
                    scope.launch(Dispatchers.IO + SilentHandler) {
                        runCatching {
                            iad1tya.echo.music.reco.GenreCache.enrich(this@MusicService, studyNames, onlyWifi = true)
                        }
                    }
                }
            }
            // Genre-aware continuation: a NEW context invalidates the old profile. Rebuilt lazily from the
            // fresh pool on the first re-seed (startRadioSeamlessly); steering stays off until then.
            contextProfile = null
            contextSteerActive = false
            // Content anchor for a one-song start (see [radioAnchorId]): the song now current IS the one the
            // user started from. Collections (pool > 1) anchor on the pool instead.
            radioAnchorId = if (radioSeedPool.size <= 1) {
                player.currentMediaItem?.mediaId
                    ?.takeIf { !it.isLocalMediaId() && !it.startsWith("http", ignoreCase = true) }
            } else {
                null
            }
            radioAnchorMetadata = if (radioAnchorId != null) player.currentMediaItem?.metadata else null
            // Ronda 10 — see [radioOriginContextId]'s own doc comment. null for anything without a
            // stable Enhanced Shuffle identity (a plain radio, a search result, "Pedir música").
            radioOriginContextId = queue.contextId
            // #34 — starting an explicit COLLECTION (playlist/album/list) supersedes any lingering Home-mood
            // bias: a stale mood chip must NOT hijack the infinite continuation of a playlist ("nada que ver").
            // A mood the user taps AFTER this (setActiveMood, no playQueue) survives, so the deliberate-mood
            // case still works.
            if (queue !is iad1tya.echo.music.playback.queues.YouTubeQueue) {
                activeMoodParams = null
                activeMoodTitle = null
            }


            // Enhanced Shuffle: adopt this queue's persistent context id (e.g. "PL:<id>", "AP:liked") only
            // NOW, once its items ARE the timeline, and only if this queue is still the live one. Adopting
            // it at the top of playQueue opened a window — the whole async fetch — in which the old queue
            // was still playing while the new queue's context was already installed, so every advance in
            // that window was filed under the wrong playlist. Null for any non-ListQueue or a ListQueue
            // without a contextId → no persistent memory, classic shuffle. On a RESTORE the restored
            // ListQueue carries the contextId saved in PersistQueue, so memory resumes.
            if (currentQueue === queue) {
                shuffleContextId = queue.contextId
                pendingSeedPlayedIds = if (enhancedShuffleHint) queue.seedPlayedIds else emptySet()
                contextAdoptionPendingAt = 0L // adopted: the transition path may record again
                // COVERAGE of this context — the SIZE OF THE LIST, taken from the very items that just became
                // the timeline, and stamped with the context it describes. Deliberately NOT radioSeedPool.size:
                // that pool drops items whose metadata is null and is empty for a YouTubeQueue, so it under-
                // reports the list. An external adopt can no longer inherit this number either — the id is
                // part of it. See [contextCoverageId].
                contextCoverageId = queue.contextId
                // A smart mix's suggestions are not the list's (SmartMix): once removed, the timeline must still cover it.
                contextCoverageSize = if (queue.contextId != null) initialStatus.items.count { it.metadata?.smartMixSuggestion != true } else 0
                watchSmartMixCoverage(queue, initialStatus.items)
                externalCoverageArmedAt = 0L // an in-app queue landed: nothing external left to measure

                // THE OPENER — the song the user actually tapped to start this list.
                //
                // media3 fires its PLAYLIST_CHANGED transition SYNCHRONOUSLY inside setMediaItems above,
                // which happens ~57 lines BEFORE this adoption. At that moment shuffleContextId still
                // named the PREVIOUS list (or was null on a cold start), so the opener is the ONE song of
                // the whole session that no recording site files under the right list: every later song
                // records correctly, only the first is lost. And since the opener is the song he CHOSE,
                // the songs that come back are precisely his favourites.
                //
                // Recorded here, from queue.contextId directly (not the field), inside the liveness guard
                // so a superseded queue can never write into the live one's bucket.
                val openerId = player.currentMediaItem?.mediaId ?: player.currentMetadata?.id
                val openerCtx = queue.contextId
                // playWhenReady is the PARAMETER, not player.playWhenReady: a queue that was prepared but
                // never actually played must not be marked as heard. isRestore is excluded for the same
                // reason — the restore path deliberately leaves playback paused awaiting the first real
                // user play, and the seek below records the resumed song once it moves.
                if (enhancedShuffleHint && openerCtx != null && openerId != null && playWhenReady && !isRestore) {
                    val now = System.currentTimeMillis()
                    scope.launch(enhancedShuffleWriteDispatcher) {
                        recordPlayedSafely("ENHANCED_SHUFFLE") {
                            database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(openerCtx, openerId, now))
                        }
                    }
                }
            }

            if (queue.startShuffled &&
                !player.shuffleModeEnabled &&
                // Only if this queue is still the LIVE one: with two rapid playQueue calls the first
                // (slower) fetch could otherwise enable shuffle for a queue the user already replaced —
                // and the enable-path DB persist would then write song #1 into the WRONG context.
                currentQueue === queue
            ) {
                // Enhanced Shuffle FIX (replay bug, part 2): the screens' Shuffle BUTTONS used to only
                // pre-shuffle the item list with shuffle MODE off — which bypassed the entire enhanced
                // system: no memory-aware order, no B5, no played-recording → the button replayed played
                // songs in every configuration. Turning the mode on HERE — after the items landed — fires
                // onShuffleModeEnabledChanged with a populated queue, which resets B5, applies the
                // memory-aware order and seeds the persistent memory. The items are already pre-shuffled,
                // so the starting song stays random.
                player.shuffleModeEnabled = true
            } else if (player.shuffleModeEnabled) {
                val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                // B5: fresh anti-repeat session for the NEW queue — without this the set still held the
                // PREVIOUS queue's ids, falsely sinking any songs the two queues share. Gated on the
                // enhanced setting so classic-shuffle (setting OFF) behavior stays byte-identical.
                if (enhancedShuffleHint) {
                    shufflePlayedIds.clear()
                    // Same reset for the artist history: it described the PREVIOUS queue.
                    recentShuffleArtists.clear()
                    rememberShuffleArtist(player.currentMediaItem)
                    player.currentMetadata?.id?.let { cur ->
                        shufflePlayedIds.add(cur)
                        // Persist the opener too: a process death before its natural transition-insert
                        // resurrected the session's first song as unplayed (one guaranteed repeat).
                        val curCtx = shuffleContextId
                        if (curCtx != null) {
                            val now = System.currentTimeMillis()
                            scope.launch(enhancedShuffleWriteDispatcher) {
                                recordPlayedSafely("ENHANCED_SHUFFLE") { database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(curCtx, cur, now)) }
                            }
                        }
                    }
                }
                applyPendingSeedPlayedIds()
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                // Enhanced Shuffle FIX (replay bug, part 1): this queue started while shuffle was ALREADY
                // ON, so onShuffleModeEnabledChanged — the only place the persistent memory was loaded —
                // never fires (true→true is swallowed by media3). The playlist screen (reading the DB) then
                // showed songs correctly marked as played while the shuffle ORDER (reading the in-memory
                // set) treated them as unplayed and REPLAYED them. Seed from the DB here too. This branch
                // also covers the boot RESTORE (onCreate set shuffle on an empty player, consuming the only
                // callback; the later per-queue snapshot write is true→true and never re-fires it).
                val seedCtx = shuffleContextId
                if (enhancedShuffleHint && seedCtx != null) {
                    // Starting a list DELIBERATELY while shuffle is on is the user activating shuffle for
                    // that list — so if the list is already finished, this is condition (b) of the owner's
                    // rule and the seed resets the lap instead of loading a fully-played memory. A RESTORE
                    // is not: the process died and came back on its own, and the finished list must stay
                    // finished (it hands off to the infinite radio, exactly as it did before dying).
                    seedEnhancedShuffleFromDb(seedCtx, shufflePlaylistFirst, isUserActivation = !isRestore)
                }
            }

            preloadUpcomingItems()
        }
        // Fila #311 — release the claim however the load ends (items landed, empty, threw, or a newer
        // playQueue() superseded it). invokeOnCompletion, not finally: it also fires when the body never
        // ran. Only THIS call's claim is released; a newer call already owns the field otherwise.
        initialLoadJob.invokeOnCompletion {
            if (initialLoadPendingGeneration != myGeneration) return@invokeOnCompletion
            initialLoadPendingGeneration = -1
            if (scope.isActive) scope.launch { seedAfterInitialLoad(myGeneration) }
            // Row 1501: a list that loaded nothing leaves the song a manual change held playing, as before (no cut).
            if (scope.isActive) scope.launch { manualCrossfadeQueueSettled(myGeneration) }
        }
    }

    /**
     * Fila #311 — the deferred half of [initialLoadPendingGeneration]. Runs once the queue's own initial
     * load settled. If that load gave the song its continuation (a YouTubeQueue tap brings the song's own
     * radio list), nothing is seeded — that list IS the queue. Only a queue that came back with nothing
     * after the current song gets the seed it would have got at its first transition, now with the
     * correct anchor. Requests armed while the seed was deferred (STATE_ENDED net, manual Next) are
     * honoured here instead of being lost.
     */
    internal fun seedAfterInitialLoad(generation: Int) {
        if (queueGeneration != generation || player.mediaItemCount == 0) return
        // Owner 2026-12-06: a queue restored after a process death that was the offline one gets its saved switch back first.
        adoptSavedOfflineSwap(generation)
        // Row 717 (P2): a queue started during the offline session switches to what plays offline too.
        if (PlaybackOfflineSession.isActive) startOfflineQueueSwap(notify = false)
        if (player.hasNextMediaItem()) {
            // Manual Next / a song that ended while the list was still loading: step into the list now.
            if (advanceIntoRadioRequested || (resumeAfterSeed && !player.isPlaying)) {
                // Row 1451: this advance was silent in the shared log.
                Timber.tag(TAG).i("AUTO_SKIP cause=seed_after_load manualNext=%b state=%d", advanceIntoRadioRequested, player.playbackState)
                // Row 1583: a manual Next at the end of a list mixes into the list like every manual change.
                val manualNext = advanceIntoRadioRequested
                resumeAfterSeed = false
                advanceIntoRadioRequested = false
                val jump = {
                    player.seekToNextMediaItem()
                    player.playWhenReady = true
                    player.play()
                }
                if (manualNext) manualSongChange({ player.hasNextMediaItem() }, action = jump) else jump()
            }
            return
        }
        val armed = resumeAfterSeed || advanceIntoRadioRequested
        val heardFilterEmptied = heardFilterEmptiedGeneration == generation
        if (armed || (autoLoadMoreHint && player.playWhenReady && (!currentQueue.hasNextPage() || heardFilterEmptied))) {
            startRadioSeamlessly()
        }
    }

    /**
     * The single-song ANCHOR lane filter (fila #300/#307), shared by appendSeed's first radio batch and
     * — fila #311 — by the tapped song's own list in [playQueue]. Returns the kept items (in-lane first)
     * and the ids judged off-lane, or null when the anchor's lane is unknown (nothing filtered).
     * Contract unchanged from #300/#307: unknown-lane candidates stay eligible, off-lane ones are DROPPED
     * only when at least 2 in-lane survivors remain, otherwise they are only sunk to the tail.
     */
    internal fun anchorLanePartition(
        items: List<MediaItem>,
        anchorMeta: iad1tya.echo.music.models.MediaMetadata?,
        genres: Map<String, String>,
        site: String,
    ): Pair<List<MediaItem>, Set<String>>? {
        val anchor = if (anchorMeta != null) {
            iad1tya.echo.music.reco.GenreLane.anchorOf(
                genres, anchorMeta.artists.firstOrNull()?.name, anchorMeta.title, anchorMeta.album?.title,
            )
        } else {
            null
        }
        if (anchor?.lane == null) {
            Timber.tag(TAG).i("CTX_SINK %s (anchor): anchorLane unknown, no filter applied", site)
            return null
        }
        // Ronda 11 — see GenreLane.Anchor: a Christian anchor with a known style keeps faith AND style.
        // Only the style FAMILY is logged (e.g. "tropical"), never an artist or title (AGENTS.md rule 4).
        if (anchor.christianStyle != null) {
            Timber.tag(TAG).i("CTX_SINK %s (anchor): christian + style=%s", site, anchor.christianStyle)
        }
        val (inLane, offLane) = items.partition { mi ->
            val m = mi.metadata
            iad1tya.echo.music.reco.GenreLane.keeps(
                anchor,
                genres,
                m?.artists?.firstOrNull()?.name.orEmpty(),
                m?.title.orEmpty(),
                m?.album?.title,
            )
        }
        if (offLane.isEmpty()) return inLane to emptySet()
        val offIds = offLane.mapNotNullTo(HashSet()) { it.mediaId }
        // Threshold 2 — see fila #307: a single radio page is typically 5-25 items, so the collection
        // branch's 10 was unreachable and the drop never engaged.
        return if (inLane.size >= 2) {
            Timber.tag(TAG).i(
                "CTX_SINK %s (anchor): dropped %d/%d off-lane candidates (%d in-lane survivors)",
                site, offLane.size, items.size, inLane.size,
            )
            inLane to offIds
        } else {
            Timber.tag(TAG).i(
                "CTX_SINK %s (anchor): sank %d/%d off-lane candidates to the tail (only %d in-lane)",
                site, offLane.size, items.size, inLane.size,
            )
            (inLane + offLane) to offIds
        }
    }

    /**
     * Set (or clear) the ACTIVE MOOD that biases the infinite radio's seed. When [params] is non-null, the
     * next time the radio needs to seed/append ([startRadioSeamlessly]) it seeds from the mood's Home feed
     * (YouTube.home(params)) instead of the last song — still ordered by [orderedByTaste] so relatedness/taste
     * is preserved. Pass null to restore last-song seeding (exactly today's behavior). Cheap: stores two
     * @Volatile fields; the network fetch only happens on the next actual seed. Called from the Home mood UI
     * via PlayerConnection.setActiveMood.
     */
    fun setActiveMood(params: String?, title: String?) {
        activeMoodParams = params
        activeMoodTitle = title
    }

    // Plan C1 phase 1 (row 351): `startRadioSeamlessly()` — the radio/continuation engine — lives in
    // RadioContinuationEngine.kt as `fun MusicService.startRadioSeamlessly()`, unchanged.

    /**
     * AUTOPLAY CHIPS (YT Music queue-footer parity) — refresh the suggestion chips for [seedId], the song
     * the infinite autoplay is currently seeded from. At most ONE network refresh per seed (cached via
     * [autoplayChipsSeedId]); never on a timer. Fetches the seed's related page (YouTube.next →
     * relatedEndpoint → YouTube.related) on IO and builds:
     *   1. the default "related" chip (a radio seeded from the seed song itself),
     *   2. up to 5 artist-radio chips (artists carrying a ready-made radioEndpoint, disliked filtered out),
     *   3. mix/playlist chips that carry a radioEndpoint.
     * Chips only offer WHERE to steer the autoplay; selecting one goes through [selectAutoplayChip],
     * whose items still flow through orderedByTaste() (relatedness-order invariant).
     */
    internal fun refreshAutoplaySuggestions(seedId: String) {
        if (!autoLoadMoreHint) return // chips are part of autoplay; OFF = no speculative fetch at all
        if (seedId.isEmpty() || seedId.isLocalMediaId() || seedId.startsWith("http", ignoreCase = true)) return
        if (autoplayChipsSeedId == seedId) return // once per seed
        autoplayChipsSeedId = seedId
        scope.launch(SilentHandler) {
            val disliked = runCatching { dislikeStore.snapshot() }
                .getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
            val relatedPage = withContext(Dispatchers.IO) {
                runCatching {
                    val nextResult = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull()
                    nextResult?.relatedEndpoint?.let { YouTube.related(it).getOrNull() }
                }.getOrNull()
            }
            // Seed moved on while we fetched → these chips describe a stale seed; drop them.
            if (autoplayChipsSeedId != seedId) return@launch
            val defaultChip = AutoplayChip(
                label = getString(R.string.autoplay_chip_related),
                endpoint = WatchEndpoint(videoId = seedId),
                kind = AutoplayChip.Kind.RELATED,
            )
            val artistChips = relatedPage?.artists.orEmpty()
                .filter { it.id !in disliked.artists }
                .mapNotNull { artist ->
                    artist.radioEndpoint?.let { AutoplayChip(artist.title, it, AutoplayChip.Kind.ARTIST) }
                }
                .take(5)
            val mixChips = relatedPage?.playlists.orEmpty()
                .filter { it.id !in disliked.playlists }
                .mapNotNull { playlist ->
                    playlist.radioEndpoint?.let { AutoplayChip(playlist.title, it, AutoplayChip.Kind.MIX) }
                }
                .take(5)
            _autoplayChips.value = listOf(defaultChip) + artistChips + mixChips
            // A NEW seed resets the steer to the default related chip (the last-song-seeded radio that is
            // actually playing) — a previously selected artist/mix chip no longer reflects the live queue.
            _autoplaySelectedChip.value = defaultChip
        }
    }

    /**
     * Row 999 (second review M-e): the continuation stood a chip down (nothing under it kept the queue's faith, see
     * startRadioSeamlessly): the steer is gone, and the highlight goes back to the default «Relacionado» chip, so the UI never shows a
     * chip that no longer steers anything.
     */
    internal fun standDownChipSteer() {
        exactStyle.chipSteered = false
        exactStyle.chipTitle = null
        exactStyle.chipKind = null
        _autoplaySelectedChip.value = _autoplayChips.value.firstOrNull { it.kind == AutoplayChip.Kind.RELATED }
    }

    /**
     * User tapped an autoplay chip: RE-SEED the autoplay tail from [chip]'s WatchEndpoint, reusing the
     * exact appendSeed machinery of [startRadioSeamlessly] (drop the tail after the live index, append
     * `.orderedByTaste()` — relatedness order stays the backbone, taste only nudges, disliked dropped —
     * mark Mix active, re-arm the crossfade) and re-point [currentQueue] at the primed chip queue so the
     * onMediaItemTransition pagination continues from the chip's radio. A chip is a TEMPORARY user steer:
     * nothing here overrides the default last-song seeding of future automatic seeds.
     */
    fun selectAutoplayChip(chip: AutoplayChip) {
        if (!playerInitialized.value) return
        val currentMediaId = player.currentMediaItem?.mediaId ?: return
        // Optimistic highlight so the tap feels instant — but capture the previous steer and REVERT on
        // every failure path below, so a failed/empty fetch never leaves the UI claiming a steer that
        // the live queue doesn't reflect. compareAndSet (not plain set) so we never clobber a NEWER
        // selection (a new seed's refreshAutoplaySuggestions reset, or a second tap) that landed while
        // this attempt was in flight.
        val previousChip = _autoplaySelectedChip.value
        _autoplaySelectedChip.value = chip
        fun revertChip() { _autoplaySelectedChip.compareAndSet(chip, previousChip) }
        // Same stale-append guard as appendSeed (see [queueGeneration]): a chip tap can itself be
        // overtaken by a brand-new playQueue()/adoptExternalQueue() while its own fetch is in flight.
        val chipGeneration = queueGeneration
        scope.launch(SilentHandler) {
            // RACE HARDENING: a chip tap can race an in-flight automatic seed (head-start B3 /
            // STATE_ENDED net) — whichever landed last would silently overwrite the other's tail.
            // The chip is a direct user action, so it wins: wait (bounded, mirroring
            // armRadioResumeWatchdog) for the seed to settle, then CLAIM radioSeedInFlight for this
            // append so any concurrent automatic seed bails on its own guard while the chip re-seeds.
            var waited = 0L
            while (radioSeedInFlight && waited < 15_000) {
                kotlinx.coroutines.delay(250)
                waited += 250
            }
            if (radioSeedInFlight || queueGeneration != chipGeneration) { // seed hung for 15 s — don't stack a second rewrite on top of it
                revertChip()
                return@launch
            }
            radioSeedInFlight = true
            // See [radioSeedInFlightGeneration]: tag this claim so a concurrent startRadioSeamlessly()
            // correctly sees it as CURRENT (blocking, as intended) rather than a stale leftover.
            radioSeedInFlightGeneration = chipGeneration
            var applied = false
            var undoSteer: (() -> Unit)? = null
            try {
                val chipQueue = YouTubeQueue(endpoint = chip.endpoint, automaticRadio = true)
                val initialStatus = withContext(Dispatchers.IO) {
                    runCatching {
                        chipQueue.getInitialStatus()
                            .filterExplicit(dataStore.get(HideExplicitKey, false))
                            .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false))
                            .filterNonMusicForAutoQueue()
                    }.getOrNull()
                } ?: return@launch
                val items = initialStatus.items.filter { it.mediaId != currentMediaId }
                if (items.isEmpty() || queueGeneration != chipGeneration) return@launch
                // Genre-aware continuation: ARTIST/MIX are an EXPLICIT user steer (fila 354 — style gate stands
                // down to faith only). «Relacionado» continues the already-detected context (lockedStyles /
                // faithSeen / language / family) after infinite radio — it must not become styleFree.
                val steerBefore = contextSteerActive
                val chipBefore = Triple(exactStyle.chipSteered, exactStyle.chipTitle, exactStyle.chipKind)
                fun restoreSteer() {
                    if (exactStyle.generation > chipGeneration) return
                    contextSteerActive = steerBefore
                    exactStyle.chipSteered = chipBefore.first
                    exactStyle.chipTitle = chipBefore.second
                    exactStyle.chipKind = chipBefore.third
                }
                undoSteer = ::restoreSteer
                val relatedKeepsContext = chip.kind == AutoplayChip.Kind.RELATED
                if (relatedKeepsContext) {
                    exactStyle.chipSteered = false
                    contextSteerActive = true
                } else {
                    contextSteerActive = false
                    exactStyle.chipSteered = true
                }
                // Row 999 (owner 2026-12-06): ARTIST/MIX choose STYLE only; the faith of the queue's seed still holds, with a rescue
                // search in that faith (row 503, see steerSearchFor). Second review D-1 («dembow cristiano» → a secular artist's chip):
                // a chip the faith leaves NOTHING of changes nothing — the steer is undone and the highlight reverts (finally below).
                exactStyle.chipTitle = chip.label
                exactStyle.chipKind = chip.kind
                val gated = exactStyleFilter(
                    items = items,
                    anchor = radioAnchorMetadata ?: player.currentMetadata,
                    collection = iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size),
                    site = "chip",
                    minMatches = iad1tya.echo.music.reco.StyleContinuity.MIN_MATCHES,
                    allowSearch = true,
                    generation = chipGeneration,
                ) ?: items
                if (gated.isEmpty()) {
                    Timber.tag(TAG).i("STYLE_GATE chip: nothing keeps the queue's faith, chip not applied")
                    return@launch
                }
                // Same append semantics as appendSeed in startRadioSeamlessly: recompute the index from the
                // LIVE player at append time, replace only the tail AFTER the current item (the tail is
                // radio/autoplay content), and keep the current song playing untouched.
                val liveIndex = player.currentMediaItemIndex
                val itemCount = player.mediaItemCount
                // Order FIRST, then decide (same reason as appendSeed): orderedByTaste() can return EMPTY when
                // every candidate is hard-disliked, and truncating the tail before knowing that leaves the queue
                // with nothing after the current track.
                val toAppend = gated.orderedByTaste(strictNoRepeat = true, queued = liveQueueSnapshot())
                if (toAppend.isEmpty()) return@launch
                if (queueGeneration != chipGeneration) {
                    Timber.tag(TAG).i("QUEUE_RACE_GUARD selectAutoplayChip aborted stale mine=%d now=%d", chipGeneration, queueGeneration)
                    return@launch // stale — see [queueGeneration]
                }
                if (itemCount > liveIndex + 1) {
                    player.removeMediaItems(liveIndex + 1, itemCount)
                }
                player.addMediaItems(liveIndex + 1, toAppend)
                sessionPlayedIds.addAll(toAppend.mapNotNull { it.mediaId }) // NO-REPEAT: record what we appended
                queueAddedIds.addAll(toAppend.mapNotNull { it.mediaId })
                sessionPlayedDedupKeys.addAll(toAppend.mapNotNull { it.dedupKeyOrNull() })
                sessionPlayedDedupKeys.addAll(toAppend.mapNotNull { it.versionKeyOrNull() }) // Row 1220
                rememberSmartTail(toAppend) // Row 1218
                _mixActive.value = true
                if (initialStatus.title != null) queueTitle = initialStatus.title
                if (player.shuffleModeEnabled) {
                    val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                    applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                }
                // getInitialStatus above primed the continuation → hasNextPage() is true and the existing
                // pagination in onMediaItemTransition keeps loading this chip's radio forever.
                currentQueue = chipQueue
                // Row 995: the tail is now the chip's radio, named by its title — no door to the list it replaced.
                queueSourceRoute = ListQueue.NO_SOURCE_ROUTE
                scheduleCrossfade()
                applied = true
            } finally {
                // Only the claim is released here — resumeAfterSeed belongs to startRadioSeamlessly's
                // own finally and is NOT touched by the chip path. Any path that did NOT rewrite the
                // tail (null/empty fetch, exception swallowed by SilentHandler) reverts the highlight
                // so the chip UI never claims a steer the live queue doesn't reflect.
                // Guarded the same way as startRadioSeamlessly's own completion (see
                // [radioSeedInFlightGeneration]): only release if nothing newer has claimed it since.
                if (radioSeedInFlightGeneration == chipGeneration) {
                    radioSeedInFlight = false
                }
                if (!applied) {
                    undoSteer?.invoke()
                    revertChip()
                }
            }
        }
    }

    /**
     * Race hardening for the STATE_ENDED net. If the queue truly ended while a head-start (B3) seed was still in
     * flight, we did NOT launch a second seed (radioSeedInFlight guard). Should that in-flight seed settle having
     * appended nothing, it clears radioSeedInFlight + resumeAfterSeed in its finally and the player is left
     * stopped at end-of-queue with no next item — a dead-end. This bounded, single-shot, idempotent watchdog
     * waits for the seed to settle, then re-checks the LIVE player: only if we're still genuinely stopped at a
     * true end-of-queue (no seed running, nothing more to play) does it re-arm resumeAfterSeed and kick a fresh
     * seed — which itself has a replay last-resort, so playback can never dead-end online. If the seed already
     * appended/resumed us, every condition is false → no-op. Runs on [scope] (Main), so player access is safe.
     */
    private fun armRadioResumeWatchdog() {
        radioResumeWatchdogJob?.cancel()
        radioResumeWatchdogJob = scope.launch {
            // Poll until the in-flight seed settles (it retries with a ~2.5s backoff); give up after a bound so a
            // genuinely stuck seed can never keep this alive (that seed's own replay last-resort still covers us).
            var waited = 0
            while (radioSeedInFlight && waited < 15_000) {
                delay(500)
                waited += 500
            }
            if (!radioSeedInFlight &&
                !player.isPlaying &&
                player.playbackState == Player.STATE_ENDED &&
                player.mediaItemCount > 0 &&
                !player.hasNextMediaItem()
            ) {
                Timber.tag(TAG).w("In-flight radio seed settled empty at end-of-queue; re-seeding so playback doesn't dead-end")
                resumeAfterSeed = true
                startRadioSeamlessly()
            }
        }
    }

    @Volatile private var cachedQueueOutcomes: Map<String, Double> = emptyMap()
    @Volatile private var cachedQueueOutcomesAt: Long = 0L

    /** How the queue's own picks of each artist fared ([iad1tya.echo.music.reco.QueueOutcomes.artistOutcomes]); same cache rule as [tasteProfile]. */
    private suspend fun queueOutcomes(): Map<String, Double> {
        val now = System.currentTimeMillis()
        if (now - cachedQueueOutcomesAt < 5 * 60_000L && cachedQueueOutcomesAt > iad1tya.echo.music.reco.QuickSkipLog.clearedAtMs) {
            return cachedQueueOutcomes
        }
        val outcomes = runCatching {
            val rows = withContext(Dispatchers.IO) {
                database.prunePlayOutcomes(iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_ROWS)
                database.recentQueuePickedOutcomes(iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_ROWS)
            }
            iad1tya.echo.music.reco.QueueOutcomes.artistOutcomes(
                rows.map {
                    iad1tya.echo.music.reco.QueueOutcomes.Outcome(it.artistName, it.atMs, it.listenedMs, it.durationMs)
                },
                now,
            )
        }.getOrDefault(emptyMap())
        cachedQueueOutcomes = outcomes
        cachedQueueOutcomesAt = now
        return outcomes
    }

    internal suspend fun tasteProfile(): iad1tya.echo.music.reco.TasteProfile? {
        val now = System.currentTimeMillis()
        // Row 1684: a pin or a «Olvidar» in «Mi gusto» rebuilds it too.
        cachedTaste?.takeIf { cachedTasteAt > iad1tya.echo.music.reco.ArtistTasteEdits.changedAtMs }?.let { if (now - cachedTasteAt < 5 * 60_000L && cachedTasteAt > iad1tya.echo.music.reco.QuickSkipLog.clearedAtMs && cachedTasteAt > tasteInvalidatedAt) return it }
        return runCatching {
            val events = withContext(Dispatchers.IO) { database.recentEventsWithSong(3000).first() }
            val library = withContext(Dispatchers.IO) {
                runCatching {
                    database.librarySongsForTaste(iad1tya.echo.music.reco.AffinityEngine.MAX_LIBRARY).first()
                }.getOrDefault(emptyList())
            }
            val followed = withContext(Dispatchers.IO) {
                runCatching { database.artistsBookmarkedByCreateDateAsc().first().map { it.artist } }.getOrDefault(emptyList())
            }
            val disliked = withContext(Dispatchers.IO) {
                runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
            }
            val genres = iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService)
            val onboarding = iad1tya.echo.music.reco.OnboardingGenres.itunesGenres(this@MusicService)
            // SECONDARY, opt-in ListenBrainz taste seed. Only when the switch is ON and a token is set, otherwise
            // emptyMap => zero change. Reads the daily worker's cache only (no network); on IO (blocking reads).
            val listenBrainz = withContext(Dispatchers.IO) {
                if (
                    dataStore.get(iad1tya.echo.music.constants.UseListenBrainzTasteKey, false) &&
                    dataStore.get(iad1tya.echo.music.constants.ListenBrainzTokenKey, "").isNotBlank()
                ) iad1tya.echo.music.reco.ListenBrainzTasteSource.cached(this@MusicService) else emptyMap()
            }
            val quickSkips = withContext(Dispatchers.IO) {
                runCatching { iad1tya.echo.music.reco.QuickSkipLog.read(this@MusicService) }.getOrDefault(emptyList())
            }
            val dislikedSongs = withContext(Dispatchers.IO) {
                runCatching { disliked.songs.toList().chunked(900).flatMap { database.getSongsByIds(it) } }.getOrDefault(emptyList())
            }
            val softLikes = withContext(Dispatchers.IO) {
                runCatching { iad1tya.echo.music.reco.SoftLikeLog.read(this@MusicService) }.getOrDefault(emptyList())
            }
            // Row 1684: the artists pinned or forgotten in «Mi gusto».
            val tasteEdits = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.ArtistTasteEdits.read(this@MusicService) }
            withContext(Dispatchers.Default) {
                iad1tya.echo.music.reco.AffinityEngine.buildProfile(events, disliked, artistGenres = genres, onboardingGenres = onboarding, librarySongs = library, followedArtists = followed, externalArtistWeights = listenBrainz, quickSkips = quickSkips, dislikedSongs = dislikedSongs, softLikes = softLikes, tasteEdits = tasteEdits)
            }.also {
                // Row 1218 review: a build whose coroutine was cancelled is never cached (its inner reads may have come back empty).
                if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw CancellationException("taste build cancelled")
                cachedTaste = it
                cachedTasteAt = now
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    }

    /**
     * Cached co-relatedness map (see [iad1tya.echo.music.reco.SongGraphCache]): candidateId -> how many of the
     * user's liked-song anchors YouTube says this candidate is related to (0..N). Built by counting, across the
     * graph's cached anchors, how many of their related-sets contain each candidate id — so a song co-related to
     * several liked songs scores higher. Rebuilt at most once / 5 min (same cadence as [tasteProfile]) on a
     * background dispatcher: bounded work, NEVER per-song, never throws. Empty graph (cold start / feature idle)
     * → empty map → the co-rel term in [orderedByTaste] is a no-op (zero behaviour change).
     */
    private suspend fun coRelMap(): Map<String, Int> {
        val now = System.currentTimeMillis()
        cachedCoRel?.let { if (now - cachedCoRelAt < 5 * 60_000L && cachedCoRelAt > tasteInvalidatedAt) return it }
        val map = runCatching {
            withContext(Dispatchers.IO) {
                val graph = iad1tya.echo.music.reco.SongGraphCache.snapshot(this@MusicService)
                if (graph.isEmpty()) return@withContext emptyMap<String, Int>()
                val counts = HashMap<String, Int>()
                // Every cached liked-song anchor's related-set adds +1 to each id it contains, so counts[x] =
                // number of liked anchors x is co-related to. Uses ALL anchors (deterministic) — the graph is
                // kept bounded to the recent-liked set by SongGraphCache.enrich's prune, so this stays small.
                graph.values.forEach { related ->
                    related.forEach { rid -> counts.merge(rid, 1, Int::plus) }
                }
                counts
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())
        // Row 1218 review: a cancelled build (empty map) must not be served for 5 minutes.
        if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw CancellationException("co-relation build cancelled")
        cachedCoRel = map
        cachedCoRelAt = now
        return map
    }

    /**
     * Bounded, cached set of song ids the user has RECENTLY PLAYED (on-device event history). Used by
     * [orderedByTaste] to exclude already-heard songs from the primary radio pool so the infinite queue stops
     * replaying songs heard days/weeks ago (which the last-~120 in-session [recentRadioIds] can't see). One DB
     * read every ~5 min (same TTL as [tasteProfile]); membership is O(1) at append time — no per-append DB hit.
     * Row 1662: only the plays of the last [NoRepeatKey.HISTORY_WINDOW_DAYS] days count (row 1617), filtered on IO.
     */
    private suspend fun recentlyPlayedIds(): Set<String> {
        val now = System.currentTimeMillis()
        cachedPlayedIds?.let { if (now - cachedPlayedIdsAt < 5 * 60_000L) return it }
        val since = noRepeatHistorySince()
        val ids = runCatching {
            withContext(Dispatchers.IO) {
                database.recentEventsWithSong(600).first()
                    .filter { NoRepeatKey.heardSince(it.event.timestamp, since) }
                    .mapTo(HashSet<String>()) { it.song.id }
            }
        }.getOrDefault(emptySet())
        cachedPlayedIds = ids
        cachedPlayedIdsAt = now
        return ids
    }

    private fun noRepeatHistorySince(): Long = NoRepeatKey.historySince(java.time.LocalDateTime.now())

    /**
     * The LONG memory the smart queue's no-repeat rule uses: every distinct song id the user has played in the
     * last [NoRepeatKey.HISTORY_WINDOW_DAYS] days (owner 2026-12-17: what was last heard longer ago may come back;
     * before, the whole history). [recentlyPlayedIds] only reaches back 600 plays. One id-only query (no
     * relations materialised), cached ~5 min like its sibling, O(1) membership at append time.
     */
    private suspend fun everPlayedIds(): Set<String> {
        val now = System.currentTimeMillis()
        cachedEverPlayedIds?.let { if (now - cachedEverPlayedIdsAt < 5 * 60_000L) return it }
        val ids = runCatching {
            withContext(Dispatchers.IO) { database.playedSongIdsSince(noRepeatHistorySince()).toHashSet() }
        }.getOrDefault(emptySet())
        cachedEverPlayedIds = ids
        cachedEverPlayedIdsAt = now
        return ids
    }

    /**
     * Row 650: [NoRepeatKey]s (title + first artist) of every distinct song in the play history's window, cached like
     * [everPlayedIds] — another upload of a song heard on another day has another id but the same key.
     */
    private suspend fun everPlayedKeys(): Set<String> {
        val now = System.currentTimeMillis()
        cachedEverPlayedKeys?.let { if (now - cachedEverPlayedKeysAt < 5 * 60_000L) return it }
        val keys = runCatching {
            withContext(Dispatchers.IO) {
                database.playedTitleArtistsSince(noRepeatHistorySince()).mapTo(HashSet<String>()) { NoRepeatKey.queueOf(it.title, it.artist) }
            }
        }.getOrDefault(emptySet())
        cachedEverPlayedKeys = keys
        cachedEverPlayedKeysAt = now
        return keys
    }

    /**
     * Row 1220: the live / remix versions in the play history as themselves ([NoRepeatKey.versionOrNull]), so «Descubrir»
     * never brings back a version already heard. Only read in «Descubrir»; cached like [everPlayedKeys].
     */
    private suspend fun everPlayedVersionKeys(): Set<String> {
        val now = System.currentTimeMillis()
        cachedEverPlayedVersionKeys?.let { if (now - cachedEverPlayedVersionKeysAt < 5 * 60_000L) return it }
        val keys = runCatching {
            withContext(Dispatchers.IO) {
                database.playedTitleArtistsSince(noRepeatHistorySince())
                    .mapNotNullTo(HashSet<String>()) { NoRepeatKey.versionOrNull(it.title, it.artist) }
            }
        }.getOrDefault(emptySet())
        cachedEverPlayedVersionKeys = keys
        cachedEverPlayedVersionKeysAt = now
        return keys
    }

    /**
     * Ids and [NoRepeatKey]s of everything sitting in the live queue right now (played, current and
     * upcoming — including what the user queued by hand). PLAYER THREAD ONLY: callers capture it before
     * hopping to IO and hand the result to [orderedByTaste].
     */
    internal fun liveQueueSnapshot(afterCurrent: Boolean = true): LiveQueueSnapshot {
        val ids = HashSet<String>()
        val keys = HashSet<String>()
        val count = player.mediaItemCount
        for (i in 0 until count) {
            val mi = runCatching { player.getMediaItemAt(i) }.getOrNull() ?: continue
            if (mi.mediaId.isNotEmpty()) ids.add(mi.mediaId)
            mi.dedupKeyOrNull()?.let { keys.add(it) }
            mi.versionKeyOrNull()?.let { keys.add(it) } // Row 1220
        }
        // The songs the next batch will FOLLOW (primary artists, oldest first), for the artist spacing at the seam.
        // Callers that replace the tail after the current song (appendSeed, autoplay chips) follow the CURRENT item
        // ([afterCurrent] = true); queue pages are appended at the very end (false).
        val anchor = if (afterCurrent) player.currentMediaItemIndex else count - 1
        val tailArtists = ((anchor - 1)..anchor).filter { it in 0 until count }.mapNotNull { i ->
            runCatching { player.getMediaItemAt(i).metadata?.artists?.firstOrNull()?.name?.lowercase() }.getOrNull()
        }
        // Row 1682: the tempos «Transición DJ» already measured (at most DjMixState.MAX_FACTS; iterating never reorders its LRU).
        val tempos = HashMap<String, Double>()
        if (djMix.factsLoaded) for ((id, f) in djMix.facts) QueueEnergy.tempoOf(f.bpmA, f.bpmZ)?.let { tempos[id] = it }
        val tailId = anchor.takeIf { it in 0 until count }?.let { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() }
        return LiveQueueSnapshot(ids, keys, tailArtists, tailId, tempos)
    }

    /**
     * Order "what plays next" so it still FEELS like a continuation of the LAST song. The incoming list is
     * already in YouTube's relatedness order (most-related-to-the-seed first); we KEEP that as the backbone and
     * let taste only NUDGE a song up/down a few spots, instead of fully re-sorting by taste — which scrambled the
     * relatedness and made the radio feel unrelated to what was just playing. Disliked songs/artists are dropped.
     */
    /**
     * @param deprioritized ids that must end up BEHIND everything else (off-context candidates the caller
     * sank). Tail position alone is not enough: `pull` can lift an item up to 8 ranks and the exploration
     * quota promotes a FRESH artist straight to the front — and an off-context candidate is fresh almost
     * by definition, so the sink was being undone by the very pass that follows it. A +1000 offset is
     * strictly larger than every other term combined, so no pull, jitter or quota can reorder across it,
     * and within the group the normal ordering still applies.
     */
    internal suspend fun List<MediaItem>.orderedByTaste(
        deprioritized: Set<String> = emptySet(),
        // Owner 2026-10-04 ("que la cola antes de empezar estudie la playlist"): true ONLY for the
        // continuation of a finished COLLECTION with an active genre profile — the unheard batch is then
        // laid out following the collection's own genre pattern (ContextPattern.arrange) instead of
        // YouTube's relatedness head. Every other caller keeps the default and is byte-identical.
        followContextPattern: Boolean = false,
        // Owner log 2026-10-05 — see appendSeed's parameter of the same name. Consulted ONLY by the pattern
        // layout, and only for a candidate whose own genre is unknown; never a filter.
        inheritedLanes: Map<String, String> = emptyMap(),
        // SMART-QUEUE NO-REPEAT (owner 2026-10-17: "la cola inteligente no debe repetir ninguna canción en la
        // misma cola ni en el listado álbum o EP o cualquier canción que se haya escuchado antes … y durante").
        // true = the batch may contain NOTHING already heard: the long play history (everPlayedIds) joins the
        // exclusion and the "everything is heard, so replay the heard tail" fallback is gone — an empty
        // result is the honest answer and every caller already falls through to its next source.
        strictNoRepeat: Boolean = false,
        // Ids / NoRepeatKeys of the live queue (see liveQueueSnapshot) — also off-limits when non-null.
        queued: LiveQueueSnapshot? = null,
        // Owner-approved «Radio de artista mejorada»: true for a page already ordered by its queue (the artist radio's mix).
        // The taste pull, the jitter and the context steer then stand down; the user's own signals (soft dislike, quick
        // skips, re-uploads, sinks) still demote, and every filter and the no-repeat rule are the same.
        keepOrder: Boolean = false,
    ): List<MediaItem> {
        // Row 651: a «Pedir música» list of ONE artist continues with that artist only; an explicit chip / mood steer stands it down.
        val artistLock = if (exactStyle.chipSteered || activeMoodParams != null) null
        else iad1tya.echo.music.playlistimport.RequestArtistTargets.get(radioOriginContextId)
        if (size < 2 && !strictNoRepeat && artistLock == null) return this
        // Row 1218 (second review): taken BEFORE the taste and the marks are read below; stamped on the smart batch it returns.
        val orderStartedAt = System.currentTimeMillis()
        val disliked = runCatching { dislikeStore.snapshot() }
            .getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        val blockedArtistNames = notRecommendedArtistNames(disliked)
        // Fila 462: the queue that follows the backing track of ONE song ("Pedir música" → "karaoke de X") must not bring more
        // karaoke / instrumentals of OTHER songs — the radio of a karaoke track is made of them. Only for that closed list; a
        // karaoke request for an artist or a style keeps the rule below (playing one, they rank like any other song).
        val karaokeClosed = iad1tya.echo.music.playlistimport.RequestKaraokeContexts.isClosed(radioOriginContextId)
        // Owner 2026-12-18: the infinite queue follows what is being played, studio or live ([iad1tya.echo.music.reco.LiveVersion]).
        val liveMode = if (strictNoRepeat) iad1tya.echo.music.reco.LiveVersion.modeOf(recentLiveListens) else null
        val filtered = this.filter { mi ->
            if (artistLock != null &&
                !iad1tya.echo.music.playlistimport.RequestArtistTargets.admits(
                    artistLock, mi.metadata?.artists.orEmpty().map { it.name to it.id },
                )
            ) {
                return@filter false
            }
            val m = mi.metadata ?: return@filter true
            if (karaokeClosed && iad1tya.echo.music.reco.VersionNoise.isDerivative(m.title, m.album?.title)) return@filter false
            !disliked.songDisliked(m.id, m.title, m.artists.firstOrNull()?.name) &&
                m.artists.none { iad1tya.echo.music.dislike.DislikeMatch.artistBlocked(disliked.artists, blockedArtistNames, it.id, it.name) }
        }.let { all ->
            val kept = iad1tya.echo.music.reco.LiveVersion.keep(liveMode, all) { it.isLiveRecording() }
            if (kept.size != all.size) Timber.tag(TAG).i("QUEUE_LIVE mode=%s dropped=%d", liveMode, all.size - kept.size)
            kept
        }
        val p = tasteProfile() // may be null (no taste yet) → pure relatedness order, still recency/dislike-filtered
        // Row 1219: «Conocidas · Descubrir» only orders the smart queue's own batches (strict), never a page already ordered by
        // its queue nor a list the user chose. BALANCED (the default) adds 0 to every key: the order of before.
        val focus = if (strictNoRepeat && !keepOrder) queueFocusHint else SmartQueueFocus.BALANCED
        // "Already heard" now has TWO memories: the last ~120 in-session transitions ([recentRadioIds]) AND the
        // broader on-device listening history ([recentlyPlayedIds], cached ~5 min). A song in EITHER is excluded
        // from the primary radio pool and kept only as a fallback TAIL — so the infinite queue stops resurfacing
        // songs the user heard days/weeks ago, yet can never dead-end (heard items remain as a last resort, same
        // safety philosophy as the old +1000 soft penalty). YouTube relatedness ORDER is preserved WITHIN each
        // bucket: the per-item sort key keeps `index` (relatedness rank) as its dominant term.
        val recentSnapshot = synchronized(recentRadioIds) { HashSet(recentRadioIds) }
        // Row 655: two lookups, never a copy of the (unbounded) history on the caller's thread.
        val playedHistory = recentlyPlayedIds()
        val everPlayed = if (strictNoRepeat) everPlayedIds() else emptySet()
        val playedKeyHistory = if (strictNoRepeat) everPlayedKeys() else emptySet()
        // Row 1220: only the smart queue in «Descubrir» tells a live / remix version apart from its original.
        val versionsApart = strictNoRepeat && queueFocusHint == SmartQueueFocus.DISCOVER
        val playedVersionHistory = if (versionsApart) everPlayedVersionKeys() else emptySet()
        // Phase B #5 — read the cached co-relatedness counts ONCE here (NEVER per item): candidateId -> how many
        // liked-song anchors YouTube says it's related to. Empty on cold start / until the WiFi-gated graph fills.
        val coRelCounts = coRelMap()
        val queueOutcomes = queueOutcomes()
        // Row 1676 (owner 2026-12-18, «Después de X sueles poner Y»): what the user himself put after the playing song, and after its
        // artist, at least twice ([iad1tya.echo.music.reco.SongChainMemory]). The infinite queue's own batches only; two key reads.
        val chained = if (!strictNoRepeat || keepOrder) iad1tya.echo.music.reco.SongChainMemory.Learned.EMPTY else runCatching {
            val playing = currentMediaMetadata.value
            withContext(Dispatchers.IO) {
                iad1tya.echo.music.reco.SongChainMemory.learnedAfter(this@MusicService, playing?.id, playing?.artists?.firstOrNull()?.name)
            }
        }.getOrDefault(iad1tya.echo.music.reco.SongChainMemory.Learned.EMPTY)
        var chainLifted = 0
        // Row 1677 (owner 2026-12-18, «Gusto según dónde escuchas»): what the user lets play or skips on the kind of output playing now
        // ([iad1tya.echo.music.reco.RouteTaste]). The infinite queue's own batches only; null with nothing learned (key as before).
        val routeBias = if (!strictNoRepeat || keepOrder) null else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.RouteTaste.biasNow(this@MusicService) }
        }.getOrNull()
        var routeNudged = 0
        // Row 1683 (owner 2026-12-18, «Que la cola mire la hora»): the primary artists of what he plays most at this part of the day
        // ([iad1tya.echo.music.reco.TimeOfDayTaste], read once per part of the day). The infinite queue's own batches only.
        val hourArtists = if (!strictNoRepeat || keepOrder) emptySet() else hourArtistsNow()
        var hourLifted = 0
        // Row 1690 (owner 2026-12-18, «Detectar el momento»): the moment the session follows (detected, or chosen in the queue's chip).
        // The infinite queue's own batches only; the measured tempos and each artist's typical one (the energy pass's cache).
        val moment = if (!strictNoRepeat || keepOrder) null else listenLearning.moment.moment
        val momentTempos = if (moment == null) emptyMap() else queued?.tempos.orEmpty()
        val momentArtistTempos = if (momentTempos.isEmpty()) emptyMap() else artistTypicalTempos(momentTempos)
        // Owner 2026-12-20 (row 1710, «que Momento y el ritmo suave funcionen sin la Transición DJ»): each candidate's genre class from
        // what Aura stores of its artist (no network), read once per batch for the moment lift and the energy pass below.
        val candidateClasses = if (!strictNoRepeat || keepOrder) emptyMap() else runCatching {
            withContext(Dispatchers.IO) { genreClassesOf(this@MusicService, this@orderedByTaste.filter { it.mediaId.isNotEmpty() }.map(::genreQueryOf)) }
        }.getOrDefault(emptyMap())
        var momentLifted = 0
        // Row 1691 (owner 2026-12-18, «Similitud por sonido»): what the on-device audio models learned of each song and his sound taste
        // ([iad1tya.echo.music.sound.SoundStore.snapshot]: in memory, re-read only when the worker or a song change wrote). The infinite
        // queue's own batches only; read once per batch, off the main thread. The candidates not analysed yet go to the worker's list.
        val soundSnap = if (!strictNoRepeat || keepOrder) null else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.sound.SoundStore.snapshot(this@MusicService) }
        }.getOrNull()
        val soundTaste = soundSnap?.taste
        var soundLifted = 0
        if (strictNoRepeat && !keepOrder && !pauseListenHistoryHint) {
            val unanalysed = filtered.mapNotNull { mi ->
                mi.mediaId.takeIf { it.isNotEmpty() && !it.isLocalMediaId() && soundSnap?.index?.contains(it) != true }
            }
            if (unanalysed.isNotEmpty()) scope.launch(Dispatchers.IO + SilentHandler) {
                runCatching {
                    iad1tya.echo.music.sound.SoundStore.addPending(iad1tya.echo.music.sound.SoundStore.pendingFile(this@MusicService), unanalysed)
                }
            }
        }
        // Row 1689 used to tune the hour, chain, route, outcome and sound weights per user; third fresh review: a batch built while
        // shuffle is on draws no arm. Owner 2026-12-20 (row 1708, «Usarlo para probar el modelo»): those weights rarely moved; they stay at the factory value and
        // the batch's coin now tries the model instead (below).
        val tuneProbed = strictNoRepeat && !keepOrder && !shuffleOnNow
        val tune = iad1tya.echo.music.reco.QueueTuning.FACTORY
        // Owner 2026-12-20 («Un modelo que aprenda de verdad»): what the on-phone model learned of which signals predict his listening
        // ([iad1tya.echo.music.reco.QueueModel]); the infinite queue's own batches only, read once per batch.
        val queueModel = if (!strictNoRepeat || keepOrder) null else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.QueueModel.current(this@MusicService) }
        }.getOrNull()
        // Row 1708: a batch the model could move (it learned enough, not shuffle) draws ON or OFF at random; OFF keeps the order without
        // it. Both learn; the first songs' rates of both arms are compared in «Mi gusto» ([iad1tya.echo.music.reco.QueueTuning.modelTest]).
        val modelDrawn = tuneProbed && queueModel != null && queueModel.examples >= iad1tya.echo.music.reco.QueueModel.MIN_EXAMPLES
        val modelOn = !modelDrawn || kotlin.random.Random.nextBoolean()
        val tuneUpMask = if (modelDrawn && modelOn) iad1tya.echo.music.reco.QueueTuning.MODEL_BIT else 0
        val modelShift = HashMap<String, Double>()
        val batchFeatures = HashMap<String, DoubleArray>()
        var modelMoved = 0
        // Deezer's second opinion ([iad1tya.echo.music.reco.DeezerRelated]), for the infinite queue only: what is
        // stored is read once per batch; what is missing is asked for in the background and counts from the next batch.
        // The artist the queue STARTED from, not whoever plays now: seeding from each new song walked the votes
        // from related artist to related artist, away from where the queue began.
        val deezerSeeds = if (!strictNoRepeat || !queueExternalSourcesHint) emptyList() else listOfNotNull(
            radioAnchorMetadata?.artists?.firstOrNull()?.name
                ?: currentMediaMetadata.value?.artists?.firstOrNull()?.name,
        )
        val deezerRelated = if (deezerSeeds.isEmpty()) emptySet() else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.DeezerRelated.relatedOf(this@MusicService, deezerSeeds) }
        }.getOrDefault(emptySet())
        // ListenBrainz, the reinforcement behind Deezer: same seeds, same rules.
        val listenBrainzRelated = if (deezerSeeds.isEmpty()) emptySet() else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.ListenBrainzSimilar.relatedOf(this@MusicService, deezerSeeds) }
        }.getOrDefault(emptySet())
        if (deezerSeeds.isNotEmpty()) {
            scope.launch(Dispatchers.IO + SilentHandler) {
                runCatching { iad1tya.echo.music.reco.DeezerRelated.ensure(this@MusicService, deezerSeeds) }
                runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.ensure(this@MusicService, deezerSeeds) }
            }
        }
        // Genre-aware continuation — ONE bounded additive nudge toward the FINISHED context's profile
        // ([iad1tya.echo.music.reco.ContextProfile.steerTerm], clamped [-4, +6]), same class as the #5
        // co-rel pull and the #7 soft push. Only while an AUTOMATIC continuation is running
        // (contextSteerActive — moods/chips clear it: an explicit steer wins) AND the profile passed its
        // minimum-signal gate. ONE GenreCache snapshot per batch, never per candidate (battery). An
        // UNKNOWN genre is a NUDGE of exactly one rank (ContextProfile.UNKNOWN_GENRE_PUSH), never a
        // filter. Null/inactive profile → ctx == 0.0 everywhere → key math identical to today.
        val ctxProfile = if (contextSteerActive) contextProfile?.takeIf { it.active } else null
        val ctxGenres: Map<String, String> = if (ctxProfile == null) emptyMap() else runCatching {
            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService) }
        }.getOrDefault(emptyMap())
        // EXPLORATION GUARD (the amplifier behind the owner's "una de un género, otra de otro"). Row 1655: since the owner's order of
        // 2026-09-13 ("que la cola infinita no cambie ni improvise", see NO IMPROVISATION below) the quota is NOT applied here any
        // more, so [explorationBlocked] only feeds the CTX_GENRE log line (`blockedFromExploration`); the same rule
        // ([iad1tya.echo.music.reco.ContextProfile.blocksExploration]) still decides `offGenre` below. Kept as written (rows 23/113/116)
        // for the day the quota returns. History: withExplorationQuota ran AFTER the sort and handed a reserved slot (1 in 15; el
        // "1 de cada 5" es de dos cadencias atrás) to an artist the taste profile does not know — and a candidate we have no genre
        // for is "fresh" almost by definition, so the quota lifted exactly the candidates the steer had just pushed back, straight to the front. That
        // is the ~1-in-5 cadence he described. The codebase already knew this hazard for the CTX_SINK
        // group (the +1000 offset below exists because of it) and simply never closed it for the ordinary
        // steer. ONE rule covers both, and it is deliberately NARROW
        // ([iad1tya.echo.music.reco.ContextProfile.blocksExploration]): only a candidate whose genre we
        // actually KNOW and know to be off-context (ctx > 0 AND a non-null lane) may be kept out of a
        // reserved exploration slot. An UNKNOWN genre buys NOTHING here — registry #39/#41: GenreCache
        // fills only with artists already around the user, so an artist the radio surfaces for the FIRST
        // time is unknown BY CONSTRUCTION, and blocking on absence emptied the fresh partition on a cold
        // cache, no-opped the quota on every automatic continuation and left the batch head to the taste
        // pull — the radio narrowing onto the library, which is the very thing #39 forbids. A blocked
        // candidate keeps its sorted position and is never dropped; when EVERY fresh candidate is blocked
        // the quota simply no-ops and the batch comes out in its sorted order, so nothing can collapse.
        val explorationBlocked = HashSet<String>(deprioritized)
        // Per-candidate facts ContextPattern.arrange needs, recorded from the SAME lane lookup the steer
        // already does (no second pass, no extra cache read). Only filled when the pattern is requested.
        val usePattern = followContextPattern && ctxProfile != null && ctxProfile.genreShare.isNotEmpty()
        val patternLane = if (usePattern) HashMap<String, String>() else null
        val patternContextArtist = if (usePattern) HashSet<String>() else null
        var ctxKnownGenre = 0
        var ctxUnknownGenre = 0
        val rnd = java.util.Random()
        // QUEUE SIGNALS (cola inteligente review, 2026-10-19) — two bounded DEMOTIONS, never a drop and never an addition:
        //  · an artist the listener skipped within seconds twice in THIS queue ([SessionSkipMemory]; not on the collection-
        //    pattern layout, which keeps the collection's own artists);
        //  · a processed re-upload (karaoke, instrumental, sped up, slowed, nightcore, 8D…: [VersionNoise]) unless what
        //    plays right now is one itself — then that is the mood and they rank like any other song.
        // Both are in-memory lookups (no I/O, no network), read once per candidate.
        val nowMeta = currentMediaMetadata.value
        val inDerivativeMood = !karaokeClosed && nowMeta != null &&
            iad1tya.echo.music.reco.VersionNoise.isDerivative(nowMeta.title, nowMeta.album?.title)
        val skipMemory = exactStyle.quickSkips
        // Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): a song whose faith is proven opposite to the queue's seed gets
        // no lift from taste, co-relation, outside votes or outcomes (any queue, with or without a context profile); never dropped.
        val faithOff = if (keepOrder) emptySet<String>() else faithMismatchIds(filtered)
        var skipDemoted = 0
        var versionDemoted = 0
        val batchReasons = HashMap<String, QueueReason>() // Row 1681
        val batchLifts = HashMap<String, Int>() // Row 1688
        // Precompute the sort key ONCE per item: calling rnd inside the comparator would make it inconsistent
        // between comparisons and crash TimSort ("Comparison method violates contract").
        val keyed = filtered.mapIndexed { index, mi ->
            val m = mi.metadata
            val taste = if (m == null || p == null) 0.0 else p.scoreNames(m.artists.map { it.name }, m.title)
            // Phase B #5 — co-relatedness bonus (0..3): a candidate related to several liked songs ranks a few
            // spots earlier (max ~6, comparable to a strong taste artist). Empty map → 0 → no change.
            val coRel = if (m == null) 0 else (coRelCounts[m.id] ?: 0).coerceAtMost(3)
            // Phase B #7 — "Menos de esto" graded feedback: a BOUNDED penalty (~6 spots LATER), NOT a drop. The
            // hard-dislike sledgehammer (filtered out above) stays untouched and separate. Reuses `disliked`.
            val soft = if (m != null && softMarked(m, disliked)) TailRerank.SOFT_DEMOTION else 0.0
            // Genre-aware continuation: the candidate's context-affinity nudge. Bounded [-4, +6] inside
            // steerTerm; runCatching so a surprise in the lane lookup can never kill the batch (the term
            // just goes neutral). 0.0 whenever the profile is off — the key below is then byte-identical.
            // The lane is hoisted OUT of the term so the exploration rule below can tell "wrong genre"
            // from "no genre at all"; it stays null when the lookup throws, so a failure can only make
            // the rule MORE permissive, never block a candidate we know nothing about.
            var ctxLane: String? = null
            val ctx = if (ctxProfile == null || m == null) 0.0 else runCatching {
                val lane = iad1tya.echo.music.reco.GenreLane.laneOfTrack(
                    ctxGenres, m.artists.firstOrNull()?.name, m.title, m.album?.title,
                )
                ctxLane = lane
                if (lane == null) ctxUnknownGenre++ else ctxKnownGenre++
                if (patternLane != null && patternContextArtist != null) {
                    if (lane != null) patternLane[m.id] = lane
                    if (m.artists.any { it.name.trim().lowercase() in ctxProfile.artistSet }) {
                        patternContextArtist.add(m.id)
                    }
                }
                iad1tya.echo.music.reco.ContextProfile.steerTerm(ctxProfile, m.artists.map { it.name }, lane)
            }.getOrDefault(0.0)
            // See [explorationBlocked]: a candidate the steer pushed back for a KNOWN off-context genre
            // would not be pulled to the front by the quota (not applied since 2026-09-13; row 1655: only counted for
            // the log). An unknown genre is NOT a reason (#39/#41). Membership only — position and eligibility unchanged.
            if (iad1tya.echo.music.reco.ContextProfile.blocksExploration(ctx, ctxLane)) {
                mi.mediaId?.let { explorationBlocked.add(it) }
            }
            // Lower key = earlier. `index` (relatedness rank) DOMINATES; taste/co-rel only NUDGE a song up a few
            // spots and jitter adds variety — relatedness stays the backbone.
            // Assertiveness (owner): taste weight raised so anchor artists/genres win more often against
            // raw YouTube relatedness, still capped so a favorite cannot scramble a short page.
            val jitter = if (p == null) 0.0 else rnd.nextDouble() * 1.0
            // One vote per outside source that also names the candidate's artist.
            // Never for a candidate the genre steer just pushed back for a known off-context genre.
            val offGenre = iad1tya.echo.music.reco.ContextProfile.blocksExploration(ctx, ctxLane)
            val offFaith = mi.mediaId in faithOff
            val sourceVotes = if (m == null || offGenre || offFaith) 0 else listOf(deezerRelated, listenBrainzRelated).count { related ->
                related.isNotEmpty() && m.artists.any { iad1tya.echo.music.reco.DeezerRelated.key(it.name) in related }
            }
            // Row 1711 (owner 2026-12-20, «Voto único»): two sources naming the same artist lift it once, not twice; the model still
            // sees how many agreed ([QueueFeature.VOTES]) and learns its own weight for that.
            val deezerVote = sourceVotes.coerceAtMost(1)
            val pull = TailRerank.pull(taste, coRel).let { if (offFaith) it.coerceAtMost(0.0) else it }
            // Row 1676: never for a song the genre steer or the seed's faith holds back; inside the pull's cap like the votes below.
            val chainLift = if (m == null || offGenre || offFaith) 0.0
            else iad1tya.echo.music.reco.SongChainMemory.ranks(chained, m.id, m.artists.map { it.name }) * tune.chain
            if (chainLift > 0.0) chainLifted++
            // Row 1677: a nudge of at most RouteTaste.QUEUE_RANKS places; the lift shares the pull's cap and stands down like the
            // others, the demotion never drops a song.
            val routeLean = if (routeBias == null || m == null) 0.0
            else routeBias.lean(m.artists.firstOrNull()?.name, m.title, m.album?.title) * iad1tya.echo.music.reco.RouteTaste.QUEUE_RANKS * tune.route
            val routeLift = if (offGenre || offFaith) 0.0 else routeLean.coerceAtLeast(0.0)
            val routeDemotion = (-routeLean).coerceAtLeast(0.0)
            if (routeLean != 0.0) routeNudged++
            // See [deprioritized]: dominates every other term so a sunk off-context candidate can never be
            // lifted back into the head by the pull cap or the exploration quota.
            val sunk = if (m != null && m.id in deprioritized) 1000.0 else 0.0
            val skipDemotion = if (m == null || usePattern) 0.0 else skipMemory.penalty(m.artists.map { it.name })
            if (usePattern && m != null && mi.mediaId.isNotEmpty()) { // Row 1707: never moved by a skip later either
                if (skipExemptIds.size > 2000) skipExemptIds.clear()
                skipExemptIds.add(mi.mediaId)
            }
            val versionDemotion = if (m == null || inDerivativeMood ||
                !iad1tya.echo.music.reco.VersionNoise.isDerivative(m.title, m.album?.title)
            ) 0.0 else iad1tya.echo.music.reco.VersionNoise.DEMOTION
            if (skipDemotion > 0.0) skipDemoted++
            if (versionDemotion > 0.0) versionDemoted++
            // Only the infinite queue's own batches, like the focus; in «Descubrir» a well-received artist is not lifted
            // back against it (row 1219), a badly received one still sinks.
            val learned = if (!strictNoRepeat || keepOrder) 0.0
            else (m?.artists?.firstOrNull()?.name?.trim()?.lowercase()?.let { queueOutcomes[it] } ?: 0.0)
                .let { if (focus == SmartQueueFocus.DISCOVER || offGenre || offFaith) it.coerceAtMost(0.0) else it }
            val focusTerm = if (focus == SmartQueueFocus.BALANCED || m == null || p == null) 0.0
            else SmartQueueFocus.term(focus, SmartQueueFocus.isKnown(m.artists.map { it.name }, p::isKnownArtist))
            // What these two bring forward shares the pull's cap: together they never move a song further than before.
            val lift = (learned.coerceAtLeast(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome +
                deezerVote * TailRerank.CO_REL_WEIGHT + chainLift + routeLift).coerceAtMost((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0))
            // Row 1683: what is left of the same cap, never for a song the genre steer or the seed's faith holds back.
            val hourLift = if (m == null || offGenre || offFaith || soft > 0.0 ||
                iad1tya.echo.music.reco.TimeOfDayTaste.artistKey(m.artists.firstOrNull()?.name) !in hourArtists
            ) 0.0 else (iad1tya.echo.music.reco.TimeOfDayTaste.QUEUE_RANKS * tune.hour)
                .coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift).coerceAtLeast(0.0))
            if (hourLift > 0.0) hourLifted++
            // Row 1690: a song whose tempo fits the moment takes what is left of the same cap; unknown tempo or a held-back song, nothing.
            val momentLift = if (moment == null || m == null || offGenre || offFaith || soft > 0.0) 0.0
            else (SessionMoment.fit(moment, momentTempos[m.id] ?: QueueEnergy.artistKey(m.artists.firstOrNull()?.name)?.let { momentArtistTempos[it] }, candidateClasses[mi.mediaId]) *
                SessionMoment.QUEUE_RANKS).coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift).coerceAtLeast(0.0))
            if (momentLift > 0.0) momentLifted++
            // Row 1691: a song that sounds like what he likes takes what is left of the same cap; unknown sound or a held-back song, nothing.
            // Its strength is this user's SOUND weight (row 1689: tuned like the hour's, half to double; this batch's arm).
            val soundLift = if (soundSnap == null || soundTaste == null || m == null || offGenre || offFaith || soft > 0.0) 0.0
            else iad1tya.echo.music.sound.SoundVectors.ranks(
                iad1tya.echo.music.sound.SoundVectors.score(soundTaste, soundSnap.index, m.id), strength = tune.sound,
            )
                .coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift - momentLift).coerceAtLeast(0.0))
            if (soundLift > 0.0) soundLifted++
            val key = index.toDouble() - pull + soft + jitter + ctx + sunk + skipDemotion + versionDemotion + focusTerm + routeDemotion -
                lift - hourLift - learned.coerceAtMost(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome - momentLift -
                soundLift
            // NO-REPEAT: "heard" is now SESSION-WIDE ([sessionPlayedIds] — everything played OR appended this
            // session), broadened beyond the last-~120 [recentSnapshot] and the ~5-min DB [playedHistory].
            // Ronda 10: also caught by TITLE+artist ([sessionPlayedDedupKeys]) so a different upload of a
            // song already heard (same name, different mediaId) counts as heard too.
            val dedupKey = if (versionsApart) mi.noRepeatLookupKey(versionsApart = true)
            else m?.let { NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) }
            val heard = m != null && (
                inSessionMemory(m.id) || m.id in recentSnapshot || m.id in playedHistory || m.id in everPlayed ||
                    inSessionKeys(dedupKey) ||
                    (strictNoRepeat && (m.id in persistedNoRepeatIds || dedupKey in persistedNoRepeatKeys)) ||
                    (strictNoRepeat && dedupKey in playedKeyHistory) ||
                    (versionsApart && dedupKey in playedVersionHistory) ||
                    (queued != null && (m.id in queued.ids || dedupKey in queued.keys))
            )
            val orderKey = if (keepOrder) index.toDouble() + soft + sunk + skipDemotion + versionDemotion else key
            // Row 1681: what decided this song, from the very terms above (the smart queue's own batches only).
            if (strictNoRepeat && m != null && mi.mediaId.isNotEmpty()) {
                val chainArtist = if (chainLift <= 0.0) null else m.artists.firstOrNull { a ->
                    iad1tya.echo.music.reco.SongChainMemory.artistKey(a.name)?.let { it in chained.artists } == true
                }?.name
                // Review 2026-12-18: only its primary artist, only with his own plays / likes for it, never held back by genre or faith.
                val likedArtist = if (keepOrder || offFaith || p == null || taste <= 0.0) null else m.artists.firstOrNull()?.name?.takeIf { primary ->
                    !offGenre && QueueReason.likedEnough(
                        iad1tya.echo.music.playlistimport.MusicRequestFocusFilter.artistVariants(primary).maxOfOrNull(p::artistWeight) ?: 0.0,
                    )
                }
                batchReasons[mi.mediaId] = QueueReason.pick(
                    chainSong = chainLift > 0.0 && m.id in chained.songs,
                    chainArtist = chainArtist,
                    likedArtist = likedArtist,
                    discover = focus == SmartQueueFocus.DISCOVER && p != null &&
                        !SmartQueueFocus.isKnown(m.artists.map { it.name }, p::isKnownArtist),
                    hourArtist = if (hourLift > 0.0) m.artists.firstOrNull()?.name else null, // Row 1683
                    sound = soundLift > 0.0, // Row 1691
                )
                // Row 1688: the terms that gave it a positive lift while some of the shared cap was left (the cap may have cut them:
                // an indication for «Mi gusto», not a measure; tuning does not read these); a page ordered by its queue (keepOrder)
                // never reads the taste or the genre. Row 1689: the arms and the song's place go in with them below.
                val liftFlags = iad1tya.echo.music.reco.QueueHitStats.flags(
                    hour = hourLift > 0.0, chain = chainLift > 0.0 && lift > 0.0, route = routeLift > 0.0 && lift > 0.0,
                    outcome = learned > 0.0 && lift > 0.0, taste = !keepOrder && pull > 0.0, genre = !keepOrder && ctx < 0.0,
                    sound = soundLift > 0.0, // Row 1691
                    aura = AuraOwnState.wasProposed(mi.mediaId), // Row 1703
                )
                batchLifts[mi.mediaId] = liftFlags
            }
            // Owner 2026-12-20 («Un modelo que aprenda de verdad»): the model's guess for this song, from the very terms above. Up only
            // inside what is left of the pull's cap and never for a song held back by genre, faith or «Menos de esto»; down at most
            // QueueModel.MAX_RANKS places. Applied to the order key below; the features go with the song to learn from its outcome.
            if (queueModel != null && m != null && mi.mediaId.isNotEmpty()) {
                val routeUnit = iad1tya.echo.music.reco.RouteTaste.QUEUE_RANKS * tune.route
                val x = iad1tya.echo.music.reco.QueueModel.features(
                    mapOf(
                        QueueFeature.TASTE to taste / 2.0,
                        QueueFeature.CO_REL to coRel / 3.0,
                        QueueFeature.VOTES to sourceVotes / 2.0,
                        QueueFeature.CHAIN to if (chainLift > 0.0) 1.0 else 0.0,
                        QueueFeature.ROUTE to if (routeUnit > 0.0) routeLean / routeUnit / 2.0 else 0.0,
                        QueueFeature.HOUR to if (iad1tya.echo.music.reco.TimeOfDayTaste.artistKey(m.artists.firstOrNull()?.name) in hourArtists) 1.0 else 0.0,
                        QueueFeature.MOMENT to if (moment == null) 0.0 else SessionMoment.fit(
                            moment,
                            momentTempos[m.id] ?: QueueEnergy.artistKey(m.artists.firstOrNull()?.name)?.let { momentArtistTempos[it] },
                            candidateClasses[mi.mediaId],
                        ),
                        QueueFeature.SOUND to if (soundSnap == null || soundTaste == null) 0.0
                        else (iad1tya.echo.music.sound.SoundVectors.score(soundTaste, soundSnap.index, m.id) ?: 0.0),
                        QueueFeature.OUTCOME to learned,
                        QueueFeature.SOFT to if (soft > 0.0) 1.0 else 0.0,
                        QueueFeature.SKIPPED_ARTIST to if (skipDemotion > 0.0) 1.0 else 0.0,
                        QueueFeature.KNOWN to if (p != null && SmartQueueFocus.isKnown(m.artists.map { it.name }, p::isKnownArtist)) 1.0 else 0.0,
                        QueueFeature.AURA to if (AuraOwnState.wasProposed(mi.mediaId)) 1.0 else 0.0,
                        QueueFeature.VERSION to if (versionDemotion > 0.0) 1.0 else 0.0,
                    ),
                )
                batchFeatures[mi.mediaId] = x
                val guess = iad1tya.echo.music.reco.QueueModel.ranks(queueModel, x)
                val up = if (offGenre || offFaith || soft > 0.0) 0.0 else guess.coerceAtLeast(0.0).coerceAtMost(
                    ((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift - momentLift - soundLift).coerceAtLeast(0.0),
                )
                val shift = (-guess).coerceAtLeast(0.0) - up
                if (shift != 0.0 && modelOn) { modelShift[mi.mediaId] = shift; modelMoved++ }
            }
            Triple(mi, orderKey, heard)
        }.map { t -> modelShift[t.first.mediaId]?.let { Triple(t.first, t.second + it, t.third) } ?: t }
        if (queueModel != null) {
            Timber.tag(TAG).i(
                "QUEUE_MODEL learned=%d heardRate=%.2f moved=%d of %d test=%s",
                queueModel.examples, queueModel.baseRate, modelMoved, keyed.size, if (!modelDrawn) "-" else if (modelOn) "on" else "off",
            )
        }
        // Phase B #4 — exploration quota: reserve 1-in-15 slots for a FRESH artist (not yet in the taste profile)
        // so radio isn't pure exploit. Runs BEFORE spacing so the final spacedByArtist pass still guarantees no
        // same-artist streaks. Phase A #3 — artist-diversity: applied LAST to the unheard pool only (not the
        // heardTail fallback below), so neither taste nor exploration can re-cluster an artist. Both passes are
        // in-memory, order- and length-preserving; null profile / no fresh → identical to today.
        // GENRE TRACE — one INFO line per radio append (AppLogger only PERSISTS >= INFO, so DEBUG would
        // exist only in a debug build, i.e. exactly where the bug does not happen). "how many candidates
        // did we actually know the genre of" is the number that decides whether the steer can work at
        // all, so a report of "me mezcla géneros" can be settled from a shared log. Same style as
        // CTX_SINK / SHUFFLE_SPACING.
        if (ctxProfile != null) {
            Timber.tag(TAG).i(
                "CTX_GENRE append: candidates=%d known=%d unknown=%d blockedFromExploration=%d " +
                    "profile(coverage=%.2f knownArtists=%d lanes=%d cache=%d)",
                filtered.size, ctxKnownGenre, ctxUnknownGenre, explorationBlocked.size,
                ctxProfile.coverage, ctxProfile.knownArtists, ctxProfile.genreShare.size, ctxGenres.size,
            )
        }
        // NO IMPROVISATION (owner directive 2026-09-13: "que la cola infinita no cambie ni improvise"): the
        // exploration quota — which lifted an artist outside the taste profile into roughly every 15th slot —
        // is no longer applied to automatic continuations. The batch keeps its content-faithful order
        // (relatedness backbone + taste/context steer); only the artist-spacing pass runs.
        // A batch never carries the same song twice either (two uploads of one song, or YouTube returning
        // the same id on two continuation slots): keep the best-ranked copy, by id AND by NoRepeatKey.
        if (chainLifted > 0) {
            // Row 1676. Counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("CHAIN learned lift=%d of %d candidates", chainLifted, filtered.size)
        }
        if (hourLifted > 0) {
            // Row 1683. Counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("TASTE hour lift=%d of %d candidates", hourLifted, filtered.size)
        }
        if (soundTaste != null) {
            // Row 1691. Counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("QUEUE sound lift=%d of %d candidates analysed=%d", soundLifted, filtered.size, soundSnap?.index?.size ?: 0)
        }
        if (moment != null) {
            // Row 1690. The moment id and counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("QUEUE moment=%s lift=%d of %d candidates", moment.key, momentLifted, filtered.size)
        }
        if (routeBias != null) {
            // Row 1677. The kind of output and counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("TASTE route=%s nudged=%d of %d candidates", routeBias.route.key, routeNudged, filtered.size)
        }
        if (skipDemoted > 0 || versionDemoted > 0) {
            // Counts only (AGENTS.md rule 4): no titles, artists or ids.
            Timber.tag(TAG).i(
                "QUEUE_SIGNALS demoted: skippedArtist=%d reupload=%d of %d candidates",
                skipDemoted, versionDemoted, filtered.size,
            )
        }
        val batchIds = HashSet<String>()
        val batchKeys = HashSet<String>()
        val rankedUnheard = keyed.filterNot { it.third }.sortedBy { it.second }.map { it.first }.filter { mi ->
            val freshId = mi.mediaId.isEmpty() || batchIds.add(mi.mediaId)
            // Row 400: a list the user chose keeps its live / acoustic / remix versions (the queue's key folds them).
            val k = if (strictNoRepeat) mi.noRepeatLookupKey(versionsApart)
            else mi.metadata?.let { NoRepeatKey.of(it.title, it.artists.firstOrNull()?.name) }
            val freshKey = k == null || batchKeys.add(k)
            freshId && freshKey
        }
        val shaped = if (usePattern && patternLane != null && patternContextArtist != null && ctxProfile != null) {
            // The pattern does its own artist spacing inside each lane (same 2-slot window), so the generic
            // spacing pass is not stacked on top of it — that pass would swap songs ACROSS lanes and undo
            // exactly the order being built here.
            // A KNOWN lane always wins; the seed's lane only fills a candidate iTunes knows nothing about.
            // ContextPattern.arrange never drops anything, so an inherited guess can place a song, never
            // exclude one (#39/#41/#116).
            fun laneFor(mi: MediaItem): String? = patternLane[mi.mediaId] ?: inheritedLanes[mi.mediaId]
            iad1tya.echo.music.reco.ContextPattern.arrange(
                ranked = rankedUnheard,
                shares = ctxProfile.genreShare,
                laneOf = { mi -> laneFor(mi) },
                isContextArtist = { mi -> mi.mediaId in patternContextArtist },
                artistOf = { mi -> mi.metadata?.artists?.firstOrNull()?.name?.trim()?.lowercase() },
            ).also { arranged ->
                val lanes = iad1tya.echo.music.reco.ContextPattern.patternShares(ctxProfile.genreShare)
                val laneIds = lanes.mapTo(HashSet()) { it.first }
                // Counts only (AGENTS.md rule 4): how many candidates the pattern could place (and how many
                // of those only through the seed they came from), and whether the first song of the batch
                // belongs to the collection's pattern at all.
                Timber.tag(TAG).i(
                    "CTX_PATTERN batch=%d lanes=%d patterned=%d inherited=%d contextArtists=%d headInPattern=%b",
                    arranged.size,
                    lanes.size,
                    rankedUnheard.count { mi -> laneFor(mi)?.let { it in laneIds } == true },
                    rankedUnheard.count { mi ->
                        mi.mediaId !in patternLane && inheritedLanes[mi.mediaId]?.let { it in laneIds } == true
                    },
                    rankedUnheard.count { it.mediaId in patternContextArtist },
                    arranged.firstOrNull()?.let { h ->
                        laneFor(h)?.let { it in laneIds } == true || h.mediaId in patternContextArtist
                    } == true,
                )
            }
        } else {
            RadioQueueShaping.spacedByArtist(rankedUnheard, queued?.tailArtists.orEmpty())
        }
        // Row 1682 (owner 2026-12-18, «Cola con energía suave»): last, only on the infinite queue's own batches (never a page already
        // ordered by its queue, a list he chose or the collection's pattern), a bounded pass so the measured tempos do not jump, and
        // slower first at night. Only tempos «Transición DJ» already measured (captured on the player thread); unknown ones keep their place.
        val energyTempos = queued?.tempos.orEmpty()
        val unheard = if (strictNoRepeat && !keepOrder && !usePattern && energyTempos.isNotEmpty()) {
            // Row 1690: a fast moment (exercise, party) is not slowed at night; a calm one (focus, relax) puts the slower first all day.
            val night = (QueueEnergy.isNight(java.time.LocalTime.now().hour) && moment?.fast != true) || moment?.fast == false
            // Review 2026-12-18 (owner's pick «Ritmo típico del artista»): the batch was never heard in 90 days, so a song with no
            // tempo of its own takes its primary artist's typical one; a sunk song never trades places across the sink.
            val artistTempo = artistTypicalTempos(energyTempos)
            val smooth = QueueEnergy.arrange(
                items = shaped,
                tempoOf = { mi ->
                    energyTempos[mi.mediaId] ?: QueueEnergy.artistKey(mi.metadata?.artists?.firstOrNull()?.name)?.let { artistTempo[it] }
                },
                artistOf = { mi -> mi.metadata?.artists?.firstOrNull()?.name?.lowercase() },
                leadingArtists = queued?.tailArtists.orEmpty(),
                previousTempo = queued?.tailId?.let { energyTempos[it] },
                night = night,
                sunk = { mi -> mi.metadata?.id?.let { it in deprioritized } == true },
            )
            // Counts only (AGENTS.md rule 4).
            if (smooth.known >= 2) Timber.tag(TAG).i("QUEUE energy reordered=%d known=%d night=%b", smooth.moved, smooth.known, night)
            smooth.items
        } else {
            shaped
        }.let { list ->
            // Row 1710: fewer than two songs of THIS batch with a tempo (their own or their artist's typical one; the usual case with
            // «Transición DJ» off, even with old measures stored): the same bounded pass on the genre class instead, calm before
            // energetic as a 2-step scale (an order, not a tempo), so it still groups and, at night or in a calm moment, puts the calm
            // ones first. Songs of unknown class keep their place. Fresh review: decided per batch, not on the whole stored file.
            val batchTempos = if (!strictNoRepeat || keepOrder || usePattern || candidateClasses.isEmpty()) Int.MAX_VALUE else {
                val typical = if (energyTempos.isEmpty()) emptyMap() else artistTypicalTempos(energyTempos)
                list.count { mi ->
                    energyTempos[mi.mediaId] != null ||
                        QueueEnergy.artistKey(mi.metadata?.artists?.firstOrNull()?.name)?.let { typical[it] } != null
                }
            }
            if (batchTempos >= 2) list else {
                val night = (QueueEnergy.isNight(java.time.LocalTime.now().hour) && moment?.fast != true) || moment?.fast == false
                val byClass = QueueEnergy.arrange(
                    items = list,
                    tempoOf = { mi -> QueueEnergy.classStep(candidateClasses[mi.mediaId]) },
                    artistOf = { mi -> mi.metadata?.artists?.firstOrNull()?.name?.lowercase() },
                    leadingArtists = queued?.tailArtists.orEmpty(),
                    previousTempo = null,
                    night = night,
                    sunk = { mi -> mi.metadata?.id?.let { it in deprioritized } == true },
                )
                // Counts only (AGENTS.md rule 4).
                if (byClass.known >= 2) Timber.tag(TAG).i("QUEUE energy-class reordered=%d known=%d night=%b", byClass.moved, byClass.known, night)
                byClass.items
            }
        }
        // No fresh candidates left? Fall back to the ordered already-heard tail rather than dead-ending.
        val heardTail = keyed.filter { it.third }.sortedBy { it.second }.map { it.first }
        // NO-REPEAT: when there are ANY unheard candidates, DROP the heard ones entirely (a hard filter, not a
        // soft tail). Only when everything is already heard do we fall back to the heard tail — the last-resort
        // "never dead-end / never silence" guarantee. `index` still dominates each bucket's sort (relatedness
        // order preserved; taste only nudges — we filter, never re-sort).
        if (strictNoRepeat) {
            if (smartOrderStartedAt.size > PERSISTED_NO_REPEAT_LIMIT) smartOrderStartedAt.clear()
            unheard.forEach { if (it.mediaId.isNotEmpty()) smartOrderStartedAt[it.mediaId] = orderStartedAt }
            // Row 1681: kept until the batch is appended (rememberSmartTail); bounded like the stamps above.
            if (smartReasonPending.size > PERSISTED_NO_REPEAT_LIMIT) smartReasonPending.clear()
            unheard.forEach { mi -> batchReasons[mi.mediaId]?.let { smartReasonPending[mi.mediaId] = it } }
            // Row 1688: and what lifted each song; a song the energy pass moved from the place the order gave it counts as ENERGY.
            // Pending, under this batch, until it is appended ([rememberSmartTail]); with its place in the batch (row 1689: the first
            // [iad1tya.echo.music.reco.QueueTuning.FIRST_K] places measure the arms) and the arms it drew.
            val energy = iad1tya.echo.music.reco.QueueHitStats.bit(iad1tya.echo.music.reco.QueueHitStats.Lift.ENERGY)
            val batchPending = HashMap<String, SmartLift>()
            unheard.forEachIndexed { i, mi ->
                val f = batchLifts[mi.mediaId] ?: return@forEachIndexed
                val flags = if (unheard !== shaped && shaped.getOrNull(i)?.mediaId != mi.mediaId) f or energy else f
                batchPending[mi.mediaId] = SmartLift(flags, orderStartedAt, i, tuneUpMask, modelDrawn)
                    .apply { features = batchFeatures[mi.mediaId] }
            }
            if (batchPending.isNotEmpty()) synchronized(smartLiftPending) { smartLiftPending[orderStartedAt] = batchPending }
        }
        return if (unheard.isNotEmpty() || strictNoRepeat) unheard else heardTail
    }

    // Artist spacing and the exploration quota moved to RadioQueueShaping (HALLAZGO-021 split, phase A).

    /** Row 1683: [hourArtistsNow]'s last answer and the day and part of the day it was read for. */
    @Volatile private var hourArtistsCache: Pair<String, Set<String>>? = null

    /** Row 1683 review: when [hourArtistsCache] was read (wall clock), against `ArtistTasteEdits.changedAtMs`. */
    @Volatile private var hourArtistsReadAt = 0L

    /**
     * Row 1683 (owner 2026-12-18, «Que la cola mire la hora»): the primary artists of the songs he played most at this part of the
     * day over the last [iad1tya.echo.music.reco.TimeOfDayTaste.DAYS] days, as Inicio's mix reads them (row 1622): one read of that
     * window of `event` and one of at most [iad1tya.echo.music.reco.TimeOfDayTaste.CANDIDATES] songs' artists, kept for the rest of
     * that part of the day (a few reads a day: one per part of the day, and again after midnight). Nothing logged; empty on a failure (read again at the next batch).
     */
    private suspend fun hourArtistsNow(): Set<String> {
        val now = java.time.LocalDateTime.now()
        val bucket = iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(now.hour)
        val key = "${now.toLocalDate()}:$bucket"
        // Row 1683 review: an edit in «Mi gusto» (row 1684) after the last read, and the hour's artists are read again.
        if (hourArtistsReadAt <= iad1tya.echo.music.reco.ArtistTasteEdits.changedAtMs) hourArtistsCache = null
        hourArtistsCache?.takeIf { it.first == key }?.let { return it.second }
        val readAt = System.currentTimeMillis()
        val artists = runCatching {
            withContext(Dispatchers.IO) {
                val from = iad1tya.echo.music.stats.ListeningStats.storedMillis(now.minusDays(iad1tya.echo.music.reco.TimeOfDayTaste.DAYS))
                val plays = database.statsPlaysInRange(from, iad1tya.echo.music.stats.ListeningStats.ALL_TIME.endStored)
                val ids = iad1tya.echo.music.reco.TimeOfDayTaste.topIds(plays, bucket)
                if (ids.size < iad1tya.echo.music.reco.TimeOfDayTaste.MIN_SONGS) emptySet()
                else {
                    val artistOf = database.syncSongRows(ids).associate { it.id to it.artist }
                    // Row 1683 review: «sueles» only for an artist of 2+ days at this hour, after any «Olvidar» of him (row 1684).
                    val edits = iad1tya.echo.music.reco.ArtistTasteEdits.read(this@MusicService)
                    val steady = iad1tya.echo.music.reco.TimeOfDayTaste.steadyArtists(plays, bucket, artistOf) { artist ->
                        edits.forgottenAt(null, artist)?.let { at ->
                            iad1tya.echo.music.stats.ListeningStats.storedMillis(
                                java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), java.time.ZoneId.systemDefault())
                            )
                        }
                    }
                    iad1tya.echo.music.reco.TimeOfDayTaste.hourArtists(ids, artistOf).intersect(steady)
                }
            }
        }.getOrNull() ?: return emptySet()
        hourArtistsReadAt = readAt
        hourArtistsCache = key to artists
        return artists
    }

    /** Row 1682 review: [artistTypicalTempos]'s last answer and the measured tempos it was read for. */
    @Volatile private var artistTempoCache: Pair<Map<String, Double>, Map<String, Double>>? = null

    /**
     * Row 1682 review (owner 2026-12-18, «Ritmo típico del artista»): each artist's typical tempo ([QueueEnergy.artistTempos]) from
     * the songs «Transición DJ» already measured ([tempos], ≤ DjMixState.MAX_FACTS): one database read of their primary artists,
     * kept while the measured songs stay the same. Nothing measured, nothing logged; empty on a failure.
     */
    private suspend fun artistTypicalTempos(tempos: Map<String, Double>): Map<String, Double> {
        artistTempoCache?.takeIf { it.first == tempos }?.let { return it.second }
        val rows = runCatching { withContext(Dispatchers.IO) { database.syncSongRows(tempos.keys.toList()) } }.getOrNull() ?: return emptyMap()
        val typical = QueueEnergy.artistTempos(rows.mapNotNull { r -> tempos[r.id]?.let { r.artist to it } })
        artistTempoCache = HashMap(tempos) to typical
        return typical
    }

    /** The names (lowercased) of the «No recomendar» artists the local artist table knows (row 968's lookup), off the main thread. */
    private suspend fun notRecommendedArtistNames(disliked: iad1tya.echo.music.dislike.DislikeStore.Disliked): Set<String> =
        if (disliked.artists.isEmpty()) emptySet() else withContext(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
        }

    /** Row 721: the «Menos de esto» marks of [m] (the song, or its artist by id or name), as orderedByTaste reads them. */
    private fun softMarked(
        m: iad1tya.echo.music.models.MediaMetadata,
        disliked: iad1tya.echo.music.dislike.DislikeStore.Disliked,
    ): Boolean = m.id in disliked.softSongs ||
        m.artists.any { (it.id != null && it.id in disliked.softArtists) || it.name.lowercase() in disliked.softArtists }

    /**
     * Row 1218 (owner 2026-12-14: «la sensibilidad explícita de Apple Music ante tus favoritos y bloqueos para refinar la cola al
     * instante»): a like / unlike (any screen, any device: the liked set in the database), a «No me gusta», a «Menos de esto» or
     * an artist block (local or synced: [dislikeStore]) re-ranks the smart queue's upcoming songs at once ([reactToTasteChange]),
     * and so does a new «Conocidas · Equilibrado · Descubrir» choice (row 1219, no taste rebuild for it).
     * The first emission of each source is the baseline; afterwards every emission is a real change (distinct).
     */
    private fun watchTasteReactions() {
        scope.launch(SilentHandler) {
            val likes = database.likedSongIds()
                .map { ids -> ids.toSet() }
                .distinctUntilChanged()
                .flowOn(Dispatchers.IO)
            val focus = dataStore.data
                .map { SmartQueueFocus.of(it[iad1tya.echo.music.constants.SmartQueueFocusKey]) }
                .distinctUntilChanged()
            var last: Triple<Set<String>, iad1tya.echo.music.dislike.DislikeStore.Disliked, SmartQueueFocus>? = null
            combine(likes, dislikeStore.disliked.distinctUntilChanged().flowOn(Dispatchers.IO), focus) { l, d, f -> Triple(l, d, f) }
                .collect { now ->
                    val before = last
                    last = now
                    tasteReactDisliked = now.second
                    if (before == null || before.second.artists != now.second.artists) {
                        tasteReactArtistNames = notRecommendedArtistNames(now.second)
                    }
                    // Row 1220: the player-thread checks (isHeardForSmartQueue) only read the cache: load it once.
                    if (now.third == SmartQueueFocus.DISCOVER && before?.third != SmartQueueFocus.DISCOVER) {
                        scope.launch(Dispatchers.IO) { everPlayedVersionKeys() }
                    }
                    if (before == null) return@collect
                    // A real change (not a follow-up or a resumed re-rank): batches ordered before it are not settled.
                    tasteChangedAt = System.currentTimeMillis()
                    val tasteChanged = before.first != now.first || before.second != now.second
                    scheduleTasteReaction(before.second, before.third, invalidateTaste = tasteChanged)
                }
        }
    }

    /** Player thread. Debounced: a burst of taps is one re-rank, measured against what the queue was ordered with before it. */
    private fun scheduleTasteReaction(
        previousDisliked: iad1tya.echo.music.dislike.DislikeStore.Disliked,
        previousFocus: SmartQueueFocus,
        invalidateTaste: Boolean,
    ) {
        // While one runs, the baseline is what that run applies (it sets it before it ends).
        if (tasteReactBaseline == null && !tasteReactGate.isRunning) {
            tasteReactBaseline = TasteReactBaseline(cachedTaste, cachedCoRel, previousDisliked, previousFocus)
        }
        // The next batch is ordered with the new taste too, not with one up to 5 minutes old.
        if (invalidateTaste) tasteInvalidatedAt = System.currentTimeMillis()
        // Review 2026-12-14: only a re-rank still in its debounce wait is cancelled; a running one finishes, then runs again.
        if (!tasteReactGate.onChange()) return
        tasteReactJob?.cancel()
        tasteReactJob = scope.launch(SilentHandler) {
            delay(TASTE_REACT_DEBOUNCE_MS)
            tasteReactGate.onRunStart()
            try {
                reactToTasteChange()
            } finally {
                if (tasteReactGate.onRunEnd()) {
                    tasteReactBaseline?.let { scheduleTasteReaction(it.disliked, it.focus, invalidateTaste = false) }
                }
            }
        }
    }

    /** Row 1707. Player thread, at the quick skip that demoted [artist] in this queue. */
    internal fun reactToQuickSkipDemotion(artist: String?) {
        val key = iad1tya.echo.music.reco.SessionSkipMemory.key(artist) ?: return
        if (smartTailIds.isEmpty() || smartTailGeneration != queueGeneration) return
        // Only the songs whose batch was ordered before this skip: a batch ordered after it already carries the demotion.
        skipReactPending[key] = System.currentTimeMillis()
        scheduleTasteReaction(tasteReactDisliked, queueFocusHint, invalidateTaste = false)
    }

    /** Player thread, at a song change: a re-rank held back while the crossfade preload was loaded runs now. */
    private fun resumeDeferredTasteReaction() {
        if (!tasteReactDeferred) return
        tasteReactDeferred = false
        tasteReactBaseline?.let { scheduleTasteReaction(it.disliked, it.focus, invalidateTaste = false) }
    }

    /**
     * Review 2026-12-14 (row 1218): under shuffle a bulk drop can become a `replaceMediaItems`, which media3 re-inserts at
     * random places of the shuffle order (a heard song could become the next one). The order is set back as it was, minus
     * the dropped songs ([setShuffleOrderAsItWas], the offline edits' own call).
     */
    private fun keepShuffleOrderAfterDrops(orderBefore: List<Int>?, target: IntArray): Boolean {
        if (orderBefore == null || !player.shuffleModeEnabled) return false
        val newIndex = HashMap<Int, Int>(target.size * 2)
        target.forEachIndexed { newI, oldI -> newIndex[oldI] = newI }
        val order = orderBefore.mapNotNull { newIndex[it] }
        if (order.size != player.mediaItemCount || order.toHashSet().size != order.size) return false
        setShuffleOrderAsItWas(order.toIntArray())
        return true
    }

    /**
     * Row 1218. Only the songs the smart queue appended ([smartTailIds]) move or leave, among the places they already hold:
     * the playing song, what already played and what the user queued keep their places, and the next song keeps its place.
     * A hard-disliked song or artist leaves (not the next song while it is fading in); «Menos de esto» only moves a song later.
     * Under shuffle only the drops apply, and the shuffle order is kept. One bulk change (row 1007). While the crossfade has the
     * next song's preload loaded, the whole change waits for the song change (any queue change rebuilds that preload), unless
     * the next song itself leaves. Review 2026-12-14: never cancelled once it runs ([TasteReactGate]).
     */
    private suspend fun reactToTasteChange() {
        val base = tasteReactBaseline ?: return
        // Nothing of the smart queue in this queue: no rebuild here (the next batch rebuilds it lazily).
        if (smartTailIds.isEmpty() || smartTailGeneration != queueGeneration) {
            tasteReactBaseline = null
            smartTailSettled.clear()
            return
        }
        // The rebuild runs off the main thread (it reads the database and files).
        val rebuilt = withContext(Dispatchers.IO) { tasteProfile() to coRelMap() }
        val taste = rebuilt.first
        val coRel = rebuilt.second
        val disliked = tasteReactDisliked
        val blockedArtistNames = tasteReactArtistNames
        val focus = queueFocusHint
        // Back on the player thread: read, plan and apply in this one turn, so nothing else changes the queue in between.
        // What this run orders with becomes the baseline of the one that follows it, if a change came in meanwhile.
        tasteReactBaseline = if (tasteReactGate.followUpPending) TasteReactBaseline(taste, coRel, disliked, focus) else null
        val settled = HashSet(smartTailSettled)
        smartTailSettled.clear()
        val skipNow = HashSet<String>()
        if (!playerInitialized.value || smartTailGeneration != queueGeneration) return
        if (iad1tya.echo.music.devicesync.RemotePlayback.target.value != null) return
        if (::listenTogetherManager.isInitialized &&
            runCatching { listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false)
        ) return
        val upcoming = indicesInPlayOrder(forward = true) ?: return
        val next = upcoming.firstOrNull()
        val oldCoRel = base.coRel ?: coRel
        var skipMoved = 0
        val slots = upcoming.map { i ->
            val mi = player.getMediaItemAt(i)
            val keepOrder = smartTailIds[mi.mediaId]
            val m = mi.metadata
            if (keepOrder == null || m == null) {
                TailRerank.Slot(i, smart = false, fixed = true, drop = false, shift = 0.0)
            } else {
                val drop = (m.id in disliked.songs || m.artists.any { it.id != null && it.id in disliked.artists })
                    .or(m.artists.any { iad1tya.echo.music.dislike.DislikeMatch.artistBlocked(disliked.artists, blockedArtistNames, it.id, it.name) }) &&
                    !(i == next && isCrossfading)
                val soft = (if (softMarked(m, disliked)) TailRerank.SOFT_DEMOTION else 0.0) -
                    (if (softMarked(m, base.disliked)) TailRerank.SOFT_DEMOTION else 0.0)
                val names = m.artists.map { it.name }
                val pullDelta = if (keepOrder) 0.0 else TailRerank.pullDelta(
                    oldTaste = base.taste?.scoreNames(names, m.title),
                    newTaste = taste?.scoreNames(names, m.title),
                    oldCoRel = oldCoRel[m.id] ?: 0,
                    newCoRel = coRel[m.id] ?: 0,
                )
                // Row 1219: the «Conocidas · Descubrir» term as orderedByTaste adds it (not on a page ordered by its queue).
                val focusDelta = if (keepOrder || taste == null) 0.0 else {
                    val knownNow = SmartQueueFocus.isKnown(names, taste::isKnownArtist)
                    val knownBefore = base.taste?.let { SmartQueueFocus.isKnown(names, it::isKnownArtist) } ?: knownNow
                    SmartQueueFocus.term(focus, knownNow) - SmartQueueFocus.term(base.focus, knownBefore)
                }
                val shift = if (mi.mediaId in settled) 0.0 else soft - pullDelta + focusDelta
                val orderedAt = smartOrderStartedAt[mi.mediaId] ?: 0L
                val skipShift = if (mi.mediaId in skipDemotedIds || mi.mediaId in skipExemptIds ||
                    names.none { n -> skipReactPending[iad1tya.echo.music.reco.SessionSkipMemory.key(n)]?.let { orderedAt < it } == true }
                ) 0.0 else iad1tya.echo.music.reco.SessionSkipMemory.DEMOTION
                if (skipShift > 0.0) {
                    skipNow.add(mi.mediaId)
                    if (i != next && !player.shuffleModeEnabled) skipMoved++
                }
                TailRerank.Slot(i, smart = true, fixed = i == next, drop = drop, shift = shift + skipShift)
            }
        }
        val plan = TailRerank.plan(player.mediaItemCount, slots, reorder = !player.shuffleModeEnabled) ?: return
        val nextBefore = next?.let { player.getMediaItemAt(it).mediaId }
        // Review 2026-12-14: any queue change makes the crossfade rebuild a preload it already loaded for the next song (a
        // like in the last seconds would cut late). Unless the next song itself leaves, wait for the song change.
        val nextLeaves = next != null && next !in plan.target
        if (!nextLeaves && secondaryPlayer != null) {
            tasteReactBaseline = base
            smartTailSettled.addAll(settled)
            tasteReactDeferred = true
            return
        }
        val shuffleOrderBefore = if (player.shuffleModeEnabled && plan.dropped > 0) fullPlayOrder() else null
        // Second review 2026-12-14: setShuffleOrderAsItWas clears [shuffleOrderStale], the mark a manual jump or an unabsorbed
        // queue change left so the next crossfade boundary re-draws the order (rows 650/1015). Only the drop's own mark goes.
        val shuffleStaleBefore = shuffleOrderStale
        if (!applyQueueTarget(plan.target, emptyList())) return
        if (!player.shuffleModeEnabled) skipDemotedIds.addAll(skipNow)
        if (keepShuffleOrderAfterDrops(shuffleOrderBefore, plan.target)) shuffleOrderStale = shuffleStaleBefore
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("TASTE_REACT reordered=%d dropped=%d", plan.reordered, plan.dropped)
        if (skipMoved > 0) Timber.tag(TAG).i("SKIP_REACT demoted=%d", skipMoved)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        if (nextAfter != nextBefore) scheduleCrossfade()
    }

    /**
     * Row 587 (owner 2026-10-31: «la sección de relacionados no tiene nada que ver con lo que se está escuchando»): the pool the queue
     * shows under RELACIONADOS is YouTube's raw «similar content», ranked only by the user's taste. It is now judged against what the
     * queue holds, with the same pure rule the playlist suggestions use ([iad1tya.echo.music.reco.SuggestionFit]): what plainly does not
     * belong (another style, another language, secular songs in a Christian queue) is left out. When the queue says nothing the pool is
     * returned as it came; with an active profile, misfits are never returned (the section may be empty).
     */
    private suspend fun fitAutomix(items: List<MediaItem>): List<MediaItem> {
        if (items.isEmpty()) return items
        // Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): with the queue's seed known secular, a song proven Christian
        // ([faithMismatchIds]: proven evidence only, never a name) is not offered here either.
        val offFaith = if (exactStyle.seedFaith == false) faithMismatchIds(items) else emptySet<String>()
        val pool = if (offFaith.isEmpty()) items else items.filter { it.mediaId !in offFaith }
        return runCatching {
            fun entry(m: iad1tya.echo.music.models.MediaMetadata) =
                iad1tya.echo.music.reco.SuggestionFit.Entry(m.title, m.artists.map { it.name }, m.album?.title)
            // Row 1417: the stored snapshots are read off the main thread (this runs on it).
            val genres = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService) }
            // Row 1410: what is stored about the artists (learned styles and languages, faith and sub-genre tags), as «Mejorar lista» reads it.
            val knowledge = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(this@MusicService) }
            // Owner 2026-12-16 (rows 309/587): judged against what the queue STARTED from (its list, or the song it continues), not the
            // live queue, which may already have drifted; the live queue only when the seed alone is too small to say anything.
            val seed = radioSeedPool.ifEmpty { listOfNotNull(radioAnchorMetadata) }.take(60).map { entry(it) }
            val seedProfile = iad1tya.echo.music.reco.SuggestionFit.profileOf(seed, genres, knowledge = knowledge)
                .let { if (radioSeedPool.isEmpty()) it else iad1tya.echo.music.reco.SuggestionFit.withFaith(it, exactStyle.faithOverride) }
            val profile = if (seedProfile.active) seedProfile else {
                val anchor = radioAnchorMetadata
                if (radioSeedPool.isEmpty() && anchor != null) {
                    // Review 2026-12-16 (row 309): a tapped song alone is too small for a profile and the live queue may already have
                    // drifted, so what the gate KNOWS of that song judges here (its styles, language and proven faith); nothing known
                    // judges nothing. Before the gate's first batch that is nothing yet.
                    val st = exactStyle
                    val follow = st.follow.value
                    iad1tya.echo.music.reco.SuggestionFit.Profile(
                        iad1tya.echo.music.reco.StyleContinuity.Target(
                            styles = (st.lockedStyles ?: follow?.detected?.toSet())?.takeIf { it.isNotEmpty() },
                            language = follow?.language,
                            christian = st.seedFaith == true,
                        ),
                        anchor.artists.map { it.name.trim().lowercase() }.toSet(),
                        genres,
                        knowledge = knowledge,
                    )
                } else {
                    val queued = (0 until player.mediaItemCount).take(60).mapNotNull { i ->
                        player.getMediaItemAt(i).metadata?.let { entry(it) }
                    }
                    iad1tya.echo.music.reco.SuggestionFit.profileOf(queued, genres, knowledge = knowledge)
                        .let { iad1tya.echo.music.reco.SuggestionFit.withFaith(it, exactStyle.faithOverride) }
                }
            }
            if (!profile.active) return@runCatching pool
            pool.filter { mi ->
                val m = mi.metadata ?: return@filter true
                iad1tya.echo.music.reco.SuggestionFit.fits(
                    profile,
                    iad1tya.echo.music.reco.SuggestionFit.Entry(m.title, m.artists.map { it.name }, m.album?.title),
                )
            }
        }.getOrDefault(pool)
    }

    fun getAutomix(playlistId: String) {
        if (dataStore.get(SimilarContent, true) &&
            !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) && player.repeatMode == REPEAT_MODE_ALL)) {
            scope.launch(SilentHandler) {
                try {
                    
                    YouTube.next(WatchEndpoint(playlistId = playlistId))
                        .onSuccess { firstResult ->
                            YouTube.next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
                                .onSuccess { secondResult ->
                                    automixItems.value = fitAutomix(
                                        secondResult.items
                                            .map { it.toMediaItem() }
                                            .orderedByTaste(),
                                    )
                                }
                                .onFailure {
                                    
                                    if (firstResult.items.isNotEmpty()) {
                                        automixItems.value = fitAutomix(
                                            firstResult.items
                                                .map { it.toMediaItem() }
                                                .orderedByTaste(),
                                        )
                                    }
                                }
                        }
                        .onFailure {
                            
                            val currentSong = player.currentMetadata
                            if (currentSong != null) {
                                
                                YouTube.next(WatchEndpoint(
                                    videoId = currentSong.id
                                )).onSuccess { radioResult ->
                                    val filteredItems = radioResult.items
                                        .filter { it.id != currentSong.id }
                                        .map { it.toMediaItem() }
                                    if (filteredItems.isNotEmpty()) {
                                        automixItems.value = fitAutomix(filteredItems.orderedByTaste())
                                    }
                                }.onFailure {
                                    
                                    YouTube.next(WatchEndpoint(videoId = currentSong.id)).getOrNull()?.relatedEndpoint?.let { relatedEndpoint ->
                                        YouTube.related(relatedEndpoint).onSuccess { relatedPage ->
                                            val relatedItems = relatedPage.songs
                                                .filter { it.id != currentSong.id }
                                                .map { it.toMediaItem() }
                                            if (relatedItems.isNotEmpty()) {
                                                automixItems.value = fitAutomix(relatedItems.orderedByTaste())
                                            }
                                        }
                                    }
                                }
                            }
                        }
                } catch (_: Exception) {
                    
                }
            }
        }
    }

    /**
     * Row 345: true while a finished album/playlist is continued by the collection engine
     * ([startRadioSeamlessly] → tryContextRadio, row 344). The classic player then leaves its "automix" (the
     * album's raw YouTube mix, fetched when the album was opened) alone: appending it first jumped the
     * engine's style/language rules — the off-genre first song after an album.
     */
    fun automixDefersToContinuation(): Boolean =
        iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size)

    fun addToQueueAutomix(
        item: MediaItem,
        position: Int,
    ) {
        if (refuseQueueEditInRemoteMode()) return
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        addToQueue(listOf(item))
    }

    fun addNextUnheardAutomix() {
        // The automatic top-up must not grow (and prepare) the mirror of another device either — silently, nobody asked.
        if (refuseQueueEditInRemoteMode(notify = false)) return
        val items = automixItems.value
        if (items.isEmpty()) return
        val queued = liveQueueSnapshot(afterCurrent = false)
        // Row 999 (owner 2026-12-06: «en todos los lados que se use la cola infinita»): the top-up goes through the same gate as the
        // smart queue's own batches (style, family, language, faith of the seed); what it turns away is never added.
        if (keepGenreLaneHint) {
            topUpAutomixThroughGate(items.filter { !it.isHeardForSmartQueue(queued) })
            return
        }
        val index = items.indexOfFirst { !it.isHeardForSmartQueue(queued) }
        if (index >= 0) addToQueueAutomix(items[index], index)
    }

    @Volatile private var automixTopUpInFlight = false

    private fun topUpAutomixThroughGate(unheard: List<MediaItem>) {
        if (unheard.isEmpty() || automixTopUpInFlight || initialLoadPendingGeneration == queueGeneration) return
        automixTopUpInFlight = true
        val anchor = radioAnchorMetadata ?: player.currentMetadata
        val collection = iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size)
        val generation = queueGeneration
        scope.launch(SilentHandler) {
            try {
                val kept = exactStyleFilter(
                    items = unheard,
                    anchor = anchor,
                    collection = collection,
                    site = "automix",
                    minMatches = iad1tya.echo.music.reco.StyleContinuity.MIN_MATCHES,
                    allowSearch = false,
                    generation = generation,
                ) ?: unheard
                val pick = kept.firstOrNull() ?: return@launch
                if (queueGeneration != generation || player.hasNextMediaItem()) return@launch
                val index = automixItems.value.indexOfFirst { it.mediaId == pick.mediaId }
                if (index >= 0) addToQueueAutomix(automixItems.value[index], index)
            } finally {
                automixTopUpInFlight = false
            }
        }
    }

    internal fun MediaItem.isHeardForSmartQueue(queued: LiveQueueSnapshot?): Boolean {
        val id = mediaId
        if (id.isNotEmpty() && (
                id in sessionPlayedIds || id in persistedNoRepeatIds || cachedPlayedIds?.contains(id) == true ||
                    cachedEverPlayedIds?.contains(id) == true || queued?.ids?.contains(id) == true || id in sessionHeardIds
                )
        ) return true
        val versionsApart = queueFocusHint == SmartQueueFocus.DISCOVER
        val key = noRepeatLookupKey(versionsApart) ?: return false
        return key in sessionPlayedDedupKeys || key in persistedNoRepeatKeys || queued?.keys?.contains(key) == true ||
            cachedEverPlayedKeys?.contains(key) == true || key in sessionHeardDedupKeys ||
            (versionsApart && cachedEverPlayedVersionKeys?.contains(key) == true)
    }

    fun playNextAutomix(
        item: MediaItem,
        position: Int,
    ) {
        if (refuseQueueEditInRemoteMode()) return
        automixItems.value =
            automixItems.value.toMutableList().apply {
                removeAt(position)
            }
        playNext(listOf(item))
    }

    fun clearAutomix() {
        automixItems.value = emptyList()
    }

    /**
     * Review C2: while another device is controlled from here the local player only holds its mirror (IDLE). «Reproducir a
     * continuación» took the empty-player branch on it (new queue + prepare + play), was paused by the remote-mode guard, reached no
     * device and was lost at the next mirror update; «Añadir a la cola» prepared the mirror. Row 809: a tapped edit now goes to the
     * other device first (`DeviceSyncEngine.queueOnRemote`); what is still refused here (automatic fills, the automix pool, no sync
     * engine) is refused with a notice and the mirror is left untouched. True when refused.
     */
    internal fun refuseQueueEditInRemoteMode(notify: Boolean = true): Boolean {
        val target = iad1tya.echo.music.devicesync.RemotePlayback.target.value ?: return false
        Timber.tag(TAG).i("DEVICE_SYNC queue edit refused: another device is controlled from here (notify=%b)", notify)
        if (notify) {
            iad1tya.echo.music.devicesync.DeviceSyncHub.notice(
                getString(R.string.device_sync_queue_edit_not_sent, target.deviceName.ifBlank { "—" }),
            )
        }
        return true
    }

    fun playNext(items: List<MediaItem>) {
        // Row 809 (H24): while another device is controlled from here, THAT device queues the songs.
        if (deviceSync?.queueOnRemote(items, insertNext = true) == true) return
        if (refuseQueueEditInRemoteMode()) return
        // Audit phase 1 (2026-12-17): IDLE with songs and an error is a queue waiting for the network (onPlayerError), not an
        // empty player: replacing it lost the whole queue. Only a real empty/idle player starts a new queue here.
        if (player.mediaItemCount == 0 || (player.playbackState == STATE_IDLE && player.playerError == null)) {
            // Con el reproductor vacío esto NO es un "poner a continuación": construye una cola nueva
            // entera, así que la cola anterior tiene que dejar de mandar. Sin esto, el servicio le
            // paginaba encima la colección que estuviera puesta antes — ver [adoptDirectQueue].
            // Audit R1: a new queue, as playQueue counts it — a radio seed still in flight settles as a stale no-op.
            queueGeneration++
            adoptDirectQueue(items = items, title = null)
            player.setMediaItems(items)
            player.prepare()
            
            if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
            }
            return
        }

        
        if (dataStore.get(PreventDuplicateTracksInQueueKey, true)) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        val insertIndex = player.currentMediaItemIndex + 1
        val shuffleEnabled = player.shuffleModeEnabled

        
        player.addMediaItems(insertIndex, items)
        rememberQueuedItems(items)
        player.prepare()

        if (shuffleEnabled) {
            
            val timeline = player.currentTimeline
            if (!timeline.isEmpty) {
                val size = timeline.windowCount
                val currentIndex = player.currentMediaItemIndex

                
                val newIndices = (insertIndex until (insertIndex + items.size)).toSet()

                
                val orderAfter = mutableListOf<Int>()
                var idx = currentIndex
                while (true) {
                    idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
                    if (idx == C.INDEX_UNSET) break
                    if (idx != currentIndex) orderAfter.add(idx)
                }

                val prevList = mutableListOf<Int>()
                var pIdx = currentIndex
                while (true) {
                    pIdx = timeline.getPreviousWindowIndex(pIdx, Player.REPEAT_MODE_OFF, true)
                    if (pIdx == C.INDEX_UNSET) break
                    if (pIdx != currentIndex) prevList.add(pIdx)
                }
                prevList.reverse() 

                // Audit phase 1 (2026-12-17): the songs already heard stay BEFORE the current one. Putting the current song
                // at slot 0 replayed all of them right after the inserted block and left «Anterior» with nothing behind it.
                val heardBefore = prevList.filter { it != currentIndex && it !in newIndices }
                val comingAfter = orderAfter.filter { it != currentIndex && it !in newIndices }

                
                val nextBlock = (insertIndex until (insertIndex + items.size)).toList()
                val finalOrder = IntArray(size)
                var pos = 0
                heardBefore.forEach { if (pos < size) finalOrder[pos++] = it }
                if (pos < size) finalOrder[pos++] = currentIndex
                nextBlock.forEach { if (it in 0 until size && pos < size) finalOrder[pos++] = it }
                comingAfter.forEach { if (pos < size) finalOrder[pos++] = it }

                
                if (pos < size) {
                    for (i in 0 until size) {
                        if (!finalOrder.contains(i)) {
                            finalOrder[pos++] = i
                            if (pos == size) break
                        }
                    }
                }

                applyingShuffleOrder = true
                try {
                    player.setShuffleOrder(DefaultShuffleOrder(finalOrder, System.currentTimeMillis()))
                } finally {
                    applyingShuffleOrder = false
                }
            }
        }
        
        preloadUpcomingItems()
    }

    fun addToQueue(items: List<MediaItem>) {
        // Row 809 (H24): while another device is controlled from here, THAT device queues the songs.
        if (deviceSync?.queueOnRemote(items, insertNext = false) == true) return
        if (refuseQueueEditInRemoteMode()) return
        // Row 995: added to an EMPTY player (the queue was closed by swiping the player away) these songs are no list's —
        // the closed queue's title and «Reproduciendo desde» page must not come back with them.
        if (player.mediaItemCount == 0) {
            queueTitle = null
            queueSourceRoute = ListQueue.NO_SOURCE_ROUTE
        }
        if (dataStore.get(PreventDuplicateTracksInQueueKey, true)) {
            val itemIds = items.map { it.mediaId }.toSet()
            val indicesToRemove = mutableListOf<Int>()
            val currentIndex = player.currentMediaItemIndex

            for (i in 0 until player.mediaItemCount) {
                if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
                    indicesToRemove.add(i)
                }
            }

            
            indicesToRemove.sortedDescending().forEach { index ->
                player.removeMediaItem(index)
            }
        }

        player.addMediaItems(items)
        rememberQueuedItems(items)
        if (player.shuffleModeEnabled) {
            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
        }
        player.prepare()

        preloadUpcomingItems()
    }

    /**
     * Appends more songs to the CURRENTLY PLAYING queue when it is still the same collection
     * identified by [contextId] — "pedir música" starts playing with a small first batch
     * (owner report 2026-09-22: "que siempre reproduzca de inmediato") and fills the rest of its
     * seed up to the full target in the background; this is how that fill lands. No-ops if the
     * user has since switched to a different queue/context, so a slow background fill can never
     * inject songs into whatever is playing now.
     *
     * Deliberately more than [addToQueue] + done: extending only the player timeline would leave
     * [contextCoverageSize] at the smaller original count, so "this collection finished" could fire
     * after just the first batch instead of the full one (the same class of bug as registry row
     * 94(e)) — and [radioSeedPool] would keep the smaller sample, so the infinite continuation that
     * follows would not reflect the request's full style. This mirrors the THREE things playQueue
     * sets up for a fresh ListQueue, extending them instead of replacing them.
     */
    fun extendQueueForContext(contextId: String, items: List<MediaItem>) {
        if (items.isEmpty()) return
        if (shuffleContextId != contextId || contextCoverageId != contextId) return
        // A background fill must not grow (and prepare) the mirror of another device — silently.
        if (refuseQueueEditInRemoteMode(notify = false)) return
        addToQueue(items)
        if (radioSeedPool.isNotEmpty()) {
            val existingIds = radioSeedPool.mapTo(HashSet()) { it.id }
            radioSeedPool = radioSeedPool + items.mapNotNull { it.metadata }.filter { it.id !in existingIds }
        }
        smartMixCoverageJob?.cancel()
        contextCoverageSize += items.size
        sessionPlayedIds.addAll(items.mapNotNull { it.mediaId })
        sessionPlayedDedupKeys.addAll(items.mapNotNull { it.dedupKeyOrNull() })
        sessionPlayedDedupKeys.addAll(items.mapNotNull { it.versionKeyOrNull() }) // Row 1220
        // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): a diferencia de
        // appendSeed (la otra vía de "cola infinita"), esta función nunca reprogramaba el crossfade.
        // Si el reproductor llegaba a la última canción del primer lote de "pedir música" justo antes
        // de que este relleno llegara, scheduleCrossfade() ya había corrido con !hasNextMediaItem() y
        // se había desarmado — addToQueue() de arriba vuelve a haber "próxima canción", pero nada
        // volvía a armar el crossfade hasta el próximo evento que lo hiciera por otra razón, así que
        // esa transición sonaba como corte seco en vez de crossfade. scheduleCrossfade() es idempotente
        // (cancela y reinicia), igual que ya hace appendSeed tras un append exitoso.
        scheduleCrossfade()
    }

    /**
     * «Mezcla inteligente»: the list's coverage left the suggestions out when the mix started (SmartMix), but one that is in
     * the list now — added with «+», with «Añadir a lista» or before a restore — is its own song on the timeline. So while
     * this queue and its coverage are live, every change of the list's songs sets the coverage to the own songs at adoption
     * ([base]) + the queue's suggestions as adopted that are in the list ([SmartMixWeave.coverageWithAdded]): each id once, and
     * one taken out of the list again stops counting (then «Quitar todas» / shuffle-on remove it from the queue). Else a
     * timeline holding added suggestions «covers» the list after the user swipes away as many unheard own songs and the lap
     * ends early (row 94(e)), or an over-count keeps the list from ever finishing. Main thread, like every coverage write;
     * the other writers ([extendQueueForContext], [adoptExternalQueue]) and the next adoption cancel it, so [base] never goes
     * stale. Room re-reads the ids only when playlist_song_map changes (rule 7).
     */
    private fun watchSmartMixCoverage(queue: Queue, items: List<MediaItem>) {
        smartMixCoverageJob?.cancel()
        smartMixCoverageJob = null
        val playlistId = SmartMixWeave.sourcePlaylistId(queue.contextId) ?: return
        val base = contextCoverageSize
        if (base <= 0 || items.none { SmartMix.isSuggestion(it) }) return
        val contextId = queue.contextId
        // The queue's suggestions as adopted: one swiped off the timeline after it was added still counts while it is in the
        // list, so the coverage never depends on the order of swipes and adds.
        val suggestionIds = items.mapNotNullTo(HashSet()) { it.takeIf { m -> SmartMix.isSuggestion(m) }?.mediaId }
        smartMixCoverageJob = scope.launch {
            database.playlistSongIdsFlow(playlistId)
                .takeWhile { currentQueue === queue && contextCoverageId == contextId }
                .collect { listIds ->
                    contextCoverageSize = SmartMixWeave.coverageWithAdded(base, suggestionIds, listIds)
                }
        }
    }

    fun toggleLibrary() {
        scope.launch {
            val songToToggle = currentSong.first()
            songToToggle?.let {
                val isInLibrary = it.song.inLibrary != null
                val token = if (isInLibrary) it.song.libraryRemoveToken else it.song.libraryAddToken

                
                token?.let { feedbackToken ->
                    YouTube.feedback(listOf(feedbackToken))
                }

                
                database.query {
                    update(it.song.toggleLibrary())
                }
                currentMediaMetadata.value = player.currentMetadata
            }
        }
    }

    fun toggleLike() {
        scope.launch {
            val meta = player.currentMetadata ?: return@launch
            // Read on Main BEFORE database.query — that block runs on Room's queryExecutor
            // (pool-N-thread-M). Touching ExoPlayer there throws IllegalStateException.
            val currentlyPlayingId = player.currentMediaItem?.mediaId
            // Insert (if needed) + read-back + toggle + update MUST happen inside ONE database.query
            // task. database.query runs its block asynchronously on the query executor, so the old code
            // used two separate query{} calls and raced: it read the song back BEFORE the insert had
            // committed, got null and silently bailed (return@launch) — which is why the heart did
            // "absolutely nothing" on online tracks not yet saved to the library. One task = the insert
            // is guaranteed committed before we read it, so the like ALWAYS registers.
            database.query {
                var base = getSongByIdBlocking(meta.id)?.song
                if (base == null) {
                    insert(meta)
                    base = getSongByIdBlocking(meta.id)?.song
                }
                // Playing as a music video but DB row was audio-only → keep the video flag so later
                // taps still open video mode (and sync doesn't demote the track).
                if (base != null && meta.isVideoSong && !base.isVideo) {
                    base = base.copy(isVideo = true)
                    upsert(base)
                }
                val toggled = base?.toggleLike() ?: return@query
                val toggledFinal =
                    if (meta.isVideoSong && !toggled.isVideo) toggled.copy(isVideo = true) else toggled
                upsert(toggledFinal) // insert-or-update so the like always persists
                // Row 519: the download decision (listen-cache adoption, Wi-Fi rule, pending list) lives in DownloadUtil.
                // It runs BEFORE syncUtils.likeSong, which calls it too for the menus' likes: the first call of a tap wins, and
                // this one knows whether the song is playing in video mode (defer the whole download then; flushed in
                // exitVideoMode, as before). Never let the optional download break the like itself.
                if (toggledFinal.liked) {
                    val watchingThisInVideo =
                        _videoMode.value && currentlyPlayingId == toggledFinal.id
                    try {
                        downloadUtil.downloadOnLike(
                            toggledFinal.id,
                            toggledFinal.title,
                            isVideoSong = meta.isVideoSong,
                            deferWhileLiveVideo = watchingThisInVideo,
                        )
                    } catch (e: Exception) {
                        Timber.tag(TAG).e(e, "auto-download on like failed (non-fatal)")
                    }
                }
                syncUtils.likeSong(toggledFinal)
            }
            currentMediaMetadata.value = player.currentMetadata
        }
    }

    /** Songs whose dislike THIS device is already acting on (see [watchSyncedDislikes]). */
    private val dislikeHandledHere = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // Row 1722 review: a song the app skipped because its artist is «No recomendar» — the app's move, not the user's skip.
    private val notRecommendedSkipped = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * A «No me gusta» that arrives from another device (library sync) must do what it does where it is given: drop the song from the
     * queue and skip it if it is the one playing (row 552). Until now the dislike only reached the store, so the other device kept
     * playing the song it was told to dislike. Only NEW ids count (the first read is the baseline), and ids this device just handled
     * itself in [dislikeCurrentSong] are left alone.
     */
    private fun watchSyncedDislikes() {
        scope.launch {
            var known: Set<String>? = null
            dislikeStore.disliked.map { it.songs }.distinctUntilChanged().collect { now ->
                val before = known
                known = now
                // Owner 2026-12-15: a dislike stored without its same-song key (older, or synced) gets it from the song's row.
                runCatching {
                    dislikeStore.fillMissingKeys { ids ->
                        ids.chunked(900).flatMap { database.getSongsByIds(it) }
                            .associate { it.id to (it.song.title to it.artists.firstOrNull()?.name) }
                    }
                }.onFailure { if (it is CancellationException) throw it }
                if (before == null) return@collect
                val added = (now - before).filterNot { dislikeHandledHere.remove(it) }.toSet()
                if (added.isEmpty()) return@collect
                withContext(Dispatchers.Main) {
                    var dropped = 0
                    for (i in player.mediaItemCount - 1 downTo 0) {
                        if (i != player.currentMediaItemIndex && player.getMediaItemAt(i).mediaId in added) {
                            player.removeMediaItem(i)
                            dropped++
                        }
                    }
                    // Row 1344: with the DJ transition; a manual skip already fading this song out is the skip.
                    val skipCurrent = player.currentMediaItem?.mediaId in added && player.hasNextMediaItem() && manualDjPending == null
                    if (skipCurrent) seekToNextSongManually()
                    Timber.tag(TAG).i("SYNCED_DISLIKE new=%d dropped=%d skippedCurrent=%b", added.size, dropped, skipCurrent)
                }
            }
        }
        // Owner 2026-12-17: «cuando le dé no recomendar desde el reproductor también quite la canción». An artist added to
        // «No recomendar» (from the player, the artist page, search or another device) moves the current song on at once
        // if it is theirs, the same rule as when one of their songs starts (skipNotRecommendedArtist).
        scope.launch {
            var knownArtists: Set<String>? = null
            dislikeStore.disliked.map { it.artists }.distinctUntilChanged().collect { now ->
                val before = knownArtists
                knownArtists = now
                if (before == null || (now - before).isEmpty()) return@collect
                withContext(Dispatchers.Main) {
                    if (!onlyShowingMirror && !inListenRoom) skipNotRecommendedArtist()
                }
                scheduleNotRecommendedSweep()
            }
        }
    }

    fun toggleStartRadio() {
        startRadioSeamlessly()
    }

    private var notRecommendedToastAtMs = 0L
    private var notRecommendedSweepJob: Job? = null

    /**
     * Owner 2026-12-17 («el de no recomendar no vuelva a salir nunca, ni en cola ni en sugerencia»): every song in the queue by
     * an artist in «No recomendar» goes, except the current one (that one is [skipNotRecommendedArtist]'s: it says why and moves
     * on). Runs after any change of the queue (a radio page, a list, an added song) and when an artist is added, so whatever path
     * filled the queue, none of theirs stays in it. Not in a Listen Together room or while mirroring (the host's queue).
     */
    internal fun scheduleNotRecommendedSweep() {
        notRecommendedSweepJob?.cancel()
        notRecommendedSweepJob = scope.launch {
            delay(300) // one pass for a burst of additions
            val artists = runCatching { dislikeStore.snapshot().artists }.getOrElse {
                if (it is CancellationException) throw it
                tasteReactDisliked.artists
            }
            if (artists.isEmpty() || onlyShowingMirror || inListenRoom) return@launch
            val current = player.currentMediaItemIndex
            val drop = (0 until player.mediaItemCount).filter { i ->
                i != current && player.getMediaItemAt(i).metadata?.artists?.any { it.id != null && it.id in artists } == true
            }
            if (drop.isEmpty()) return@launch
            // Review: like TasteReact (row 1218), never rebuild a crossfade preload already loaded unless the next song itself
            // leaves; the song change sweeps again. One queue change for the whole drop (row 1007), shuffle order kept.
            val next = indicesInPlayOrder(forward = true)?.firstOrNull()
            if (secondaryPlayer != null && (next == null || next !in drop)) return@launch
            val dropSet = drop.toHashSet()
            val target = (0 until player.mediaItemCount).filter { it !in dropSet }.toIntArray()
            val shuffleOrderBefore = if (player.shuffleModeEnabled) fullPlayOrder() else null
            val shuffleStaleBefore = shuffleOrderStale
            val nextBefore = next?.let { player.getMediaItemAt(it).mediaId }
            removeMediaItemsAt(drop)
            if (keepShuffleOrderAfterDrops(shuffleOrderBefore, target)) shuffleOrderStale = shuffleStaleBefore
            Timber.tag(TAG).i("NOT_RECOMMENDED_QUEUE_DROP dropped=%d", drop.size)
            val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
            if (nextAfter != nextBefore) scheduleCrossfade()
        }
    }

    /** Owner 2026-12-17: [item] is by an artist in «No recomendar» (the live set; main thread, no store read). */
    internal fun isNotRecommendedArtistItem(item: MediaItem?): Boolean {
        val artists = tasteReactDisliked.artists
        val names = tasteReactArtistNames
        return artists.isNotEmpty() && item?.metadata?.artists?.any {
            iad1tya.echo.music.dislike.DislikeMatch.artistBlocked(artists, names, it.id, it.name)
        } == true
    }

    /**
     * Owner 2026-12-17: «que a los artistas que se le dio no recomendar … cuando lo quiera reproducir diga que no se puede ya
     * que está agregado al filtro de no recomendar y que para sacarlo de allí tiene que volver a habilitarlo». Their page and
     * content stay viewable; when one of their songs becomes the current one (a tap, a list, an advance), it moves on to the next
     * song of the queue by an artist not in the filter, or pauses if there is none, and a short notice says why (at most one
     * every 3 s, so a list of only that artist shows it once). Also on Play (review: a paused song of theirs, or one restored at
     * start, must not play either). Reads the store itself (suspending, not blocking), so it holds before the taste watcher's first
     * value too. Player thread.
     */
    private suspend fun skipNotRecommendedArtist() {
        val artists = runCatching { dislikeStore.snapshot().artists }.getOrElse {
            if (it is CancellationException) throw it
            tasteReactDisliked.artists
        }
        if (artists.isEmpty()) return
        val names = notRecommendedArtistNames(iad1tya.echo.music.dislike.DislikeStore.Disliked(artists = artists))
        fun blocked(mi: MediaItem?) = mi?.metadata?.artists?.any {
            iad1tya.echo.music.dislike.DislikeMatch.artistBlocked(artists, names, it.id, it.name)
        } == true
        if (!blocked(player.currentMediaItem)) return
        val timeline = player.currentTimeline
        val mode = if (player.repeatMode == REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        var idx = player.currentMediaItemIndex
        var target = C.INDEX_UNSET
        repeat(player.mediaItemCount) {
            if (target != C.INDEX_UNSET || idx == C.INDEX_UNSET || timeline.isEmpty) return@repeat
            idx = timeline.getNextWindowIndex(idx, mode, player.shuffleModeEnabled)
            if (idx != C.INDEX_UNSET && idx != player.currentMediaItemIndex && !blocked(player.getMediaItemAt(idx))) target = idx
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - notRecommendedToastAtMs > 3_000L) {
            notRecommendedToastAtMs = now
            runCatching { Toast.makeText(this, R.string.do_not_recommend_artist_blocked, Toast.LENGTH_LONG).show() }
        }
        Timber.tag(TAG).i("NOT_RECOMMENDED_SKIP id=%s next=%d", player.currentMediaItem?.mediaId, target)
        if (notRecommendedSkipped.size > 50) notRecommendedSkipped.clear()
        player.currentMediaItem?.mediaId?.let { notRecommendedSkipped.add(it) }
        if (target != C.INDEX_UNSET) player.seekTo(target, 0L) else player.pause()
    }

    /**
     * "No me gusta" for the current song: remembers the dislike (so it's filtered out of every
     * recommendation surface and never auto-plays again), removes it from the rest of this queue, and
     * skips to the next track. Also unlikes it if it was liked.
     */
    fun dislikeCurrentSong() {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        // This body drops and skips by itself: tell the watcher below not to do it a second time (two skips = a song lost).
        dislikeHandledHere.add(mediaId)
        scope.launch {
            delay(5_000)
            dislikeHandledHere.remove(mediaId)
        }
        scope.launch {
            // See the matching comment on SongEntity.toggleLike: timestamp only, for correlating
            // against a possible subscribeChannel call if the owner's report reproduces.
            Timber.i("SONG_DISLIKE_TOGGLE admitted=%s", styleAdmissionOf(mediaId))
            val meta = player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.metadata
            runCatching { dislikeStore.dislikeSong(mediaId, meta?.title, meta?.artists?.firstOrNull()?.name) }.onFailure {
                // C3 — the song is still skipped and purged below, but it would NOT be remembered (row 285).
                if (it is CancellationException) throw it
                Timber.tag(TAG).w("SONG_DISLIKE persist failed: %s", privacySafeSummary(it))
            }
            // If it was liked, drop the like (a dislike contradicts it).
            runCatching {
                val song = currentSong.first()?.song
                if (song != null && song.liked) {
                    val unliked = song.toggleLike()
                    database.query { upsert(unliked); syncUtils.likeSong(unliked) }
                }
            }
            // "No me gusta" reaches the account too (owner 2026-10-20): thumbs-down on YouTube Music's side,
            // recorded durably and retried when offline. It goes AFTER the unlike above on purpose — the last
            // action on a song wins in the outbox, and a dislike replaces the like on the account.
            iad1tya.echo.music.utils.AccountPush.submit(
                iad1tya.echo.music.utils.AccountPushPolicy.Op.SONG_DISLIKE,
                mediaId,
            )
            // Purge any other copies of this track still queued ahead (the same song under another link too), then advance.
            val dislikedKey = iad1tya.echo.music.dislike.DislikeStore.sameSongKey(meta?.title, meta?.artists?.firstOrNull()?.name)
            withContext(Dispatchers.Main) {
                for (i in player.mediaItemCount - 1 downTo 0) {
                    val item = player.getMediaItemAt(i)
                    if (i != player.currentMediaItemIndex &&
                        (item.mediaId == mediaId || dislikedKey != null && iad1tya.echo.music.dislike.DislikeStore.sameSongKey(
                            item.metadata?.title,
                            item.metadata?.artists?.firstOrNull()?.name,
                        ) == dislikedKey)
                    ) {
                        player.removeMediaItem(i)
                    }
                }
                // Row 1344: «No me gusta» skips with the DJ transition too; a manual skip already fading this song out is the skip.
                if (player.hasNextMediaItem() && manualDjPending == null) {
                    seekToNextSongManually()
                }
            }
        }
    }

    /**
     * Toggleable "No me gusta" for the current song. If the current track is ALREADY disliked, this is an
     * UNDO: it only removes the id from the [dislikeStore] — no skip, no (un)like, and nothing that could
     * re-run loudness normalization mid-song. Otherwise it runs the existing [dislikeCurrentSong] body
     * unchanged (dislike + unlike-if-liked via UPSERT + queue purge + skip).
     */
    fun toggleDislikeCurrentSong() {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        scope.launch {
            val meta = player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.metadata
            val alreadyDisliked = runCatching {
                dislikeStore.snapshot().songDisliked(mediaId, meta?.title, meta?.artists?.firstOrNull()?.name)
            }.getOrDefault(false)
            if (alreadyDisliked) {
                runCatching { dislikeStore.undislikeSameSong(mediaId, meta?.title, meta?.artists?.firstOrNull()?.name) }.onFailure {
                    if (it is CancellationException) throw it
                    Timber.tag(TAG).w("SONG_UNDISLIKE persist failed: %s", privacySafeSummary(it))
                }
                // Undoing the dislike clears the thumbs-down on the account (removelike also clears a dislike).
                iad1tya.echo.music.utils.AccountPush.submit(
                    iad1tya.echo.music.utils.AccountPushPolicy.Op.SONG_UNLIKE,
                    mediaId,
                )
            } else {
                // Only dislike if the SAME track is still current (the snapshot read suspends briefly;
                // dislikeCurrentSong re-reads the current item, so a track change mid-await must bail
                // rather than dislike the wrong song).
                if (player.currentMediaItem?.mediaId == mediaId) {
                    dislikeCurrentSong()
                }
            }
        }
    }

    /**
     * Lock the live Safe Volume gain for [mediaId] from a stream resolve (same player-response as
     * the URL — zero extra network). No-op if this isn't the audible track, or if this play is
     * already frozen (like + auto-download must not move the volume).
     *
     * Safe to call from the loader thread: [currentEqProcessor] / [lastNormalizedId] are volatile
     * and [CustomEqualizerAudioProcessor.applySafeVolume] is internally locked.
     */
    internal fun lockLoudnessIfCurrent(
        mediaId: String,
        loudnessDb: Double?,
        perceptualLoudnessDb: Double?,
        measuredLoudnessDb: Double?,
    ) {
        val effective = effectiveLoudnessDb(loudnessDb, perceptualLoudnessDb, measuredLoudnessDb)
        loudnessHintCache[mediaId] = effective
        if (mediaId != currentPlayingMediaId) return
        if (isPlayingLoudnessFrozen(mediaId, lastNormalizedId)) return
        if (!normalizationEnabledHint && !safeVolumeEnabledHint) return
        applyAndFreezeLoudness(mediaId, effective)
    }

    private fun applyAndFreezeLoudness(mediaId: String, loudnessDb: Double) {
        val gain = normalizationMultiplier(loudnessDb, enabled = true)
        val makeup = dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))
        lastAppliedGain = gain
        lastAppliedMakeup = makeup
        lastNormalizedId = mediaId
        NormalizationGainAudioProcessor.gain = gain
        TruePeakLimiterAudioProcessor.loudnessMakeup = makeup
        applyLevel(currentEqProcessor, safeVolumeEnabledHint, gain * makeup)
    }

    internal fun setupLoudnessEnhancer() {
        scope.launch {
            try {
                val currentMediaId = withContext(Dispatchers.Main) {
                    player.currentMediaItem?.mediaId
                }

                // Owner 2026-12-21: the hidden «audioNormalization» key no longer turns the levelling off (see its collector).
                val normalizeAudio = true
                // Safe Volume (default ON): drives the live EQ processor's attenuate-only gain.
                val safeVol = withContext(Dispatchers.IO) {
                    dataStore.data.map { it[SafeVolumeEnabledKey] ?: true }.first()
                }.let {
                    // Row 902: «Modo Fidelidad» levels nothing (unity gain), whatever the switch says.
                    iad1tya.echo.music.playback.audio.FidelityMode.effective(
                        iad1tya.echo.music.playback.audio.FidelityMode.Stage.SAFE_VOLUME, it, fidelityModeHint,
                    )
                }

                if ((normalizeAudio || safeVol) && currentMediaId != null) {
                    val format = withContext(Dispatchers.IO) {
                        database.format(currentMediaId).first()
                    }

                    Timber.tag(TAG).d("Audio normalization enabled: $normalizeAudio")
                    Timber.tag(TAG).d("Format loudnessDb: ${format?.loudnessDb}, perceptualLoudnessDb: ${format?.perceptualLoudnessDb}, measuredLoudnessDb: ${format?.measuredLoudnessDb}")

                    val hasRealLoudness = format?.loudnessDb != null || format?.perceptualLoudnessDb != null
                    val hasKnownLoudness = hasRealLoudness || format?.measuredLoudnessDb != null
                    val loudnessDb = effectiveLoudnessDb(
                        format?.loudnessDb, format?.perceptualLoudnessDb, format?.measuredLoudnessDb,
                    )
                    if (hasKnownLoudness) loudnessHintCache[currentMediaId] = loudnessDb

                    if (isPlayingLoudnessFrozen(currentMediaId, lastNormalizedId)) {
                        withContext(Dispatchers.Main) {
                            NormalizationGainAudioProcessor.gain = lastAppliedGain
                            TruePeakLimiterAudioProcessor.loudnessMakeup = lastAppliedMakeup
                            applyLevel(playerEqProcessors[player], safeVol, lastAppliedGain * lastAppliedMakeup)
                        }
                        return@launch
                    }

                    // No format row yet: the stream resolver primes from the SAME player-response as
                    // the URL before open() returns. Applying DEFAULT here would freeze a provisional
                    // gain that a later download upgrades — the swell on Me gusta.
                    if (format == null) return@launch

                    val targetGain = normalizationMultiplier(loudnessDb, enabled = true)
                    val targetMakeup = dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))

                    withContext(Dispatchers.Main) {
                        // Row 1513: the song this read was for is no longer the one playing (an undone manual change, a
                        // skip during the read): its gain must not land on the song that plays now.
                        if (player.currentMediaItem?.mediaId != currentMediaId) return@withContext
                        if (isPlayingLoudnessFrozen(currentMediaId, lastNormalizedId)) {
                            NormalizationGainAudioProcessor.gain = lastAppliedGain
                            TruePeakLimiterAudioProcessor.loudnessMakeup = lastAppliedMakeup
                            applyLevel(playerEqProcessors[player], safeVol, lastAppliedGain * lastAppliedMakeup)
                            return@withContext
                        }
                        lastAppliedGain = targetGain
                        lastAppliedMakeup = targetMakeup
                        NormalizationGainAudioProcessor.gain = targetGain
                        TruePeakLimiterAudioProcessor.loudnessMakeup = targetMakeup
                        applyLevel(playerEqProcessors[player], safeVol, targetGain * targetMakeup)
                        lastNormalizedId = currentMediaId
                        playerNormProcessors[player]?.measureThisTrack = false
                        Timber.tag(TAG).i("Normalization set (loudnessDb=$loudnessDb, real=$hasRealLoudness, known=$hasKnownLoudness, makeup=${TruePeakLimiterAudioProcessor.loudnessMakeup})")
                    }
                } else {
                    lastAppliedGain = 1.0f
                    lastAppliedMakeup = 1.0f
                    NormalizationGainAudioProcessor.gain = 1.0f
                    TruePeakLimiterAudioProcessor.loudnessMakeup = 1.0f
                    withContext(Dispatchers.Main) {
                        // Clear any per-player override a crossfade pinned, so "off" is truly unity/transparent.
                        playerNormProcessors[player]?.instanceGain = null
                        playerNormProcessors[player]?.measureThisTrack = false  // don't integrate while off
                        playerLimiterProcessors[player]?.setInstanceMakeup(null, null)
                        // Safe Volume off (both normalization and safe-volume off) → unity, bit-perfect.
                        // The OTHER player too, whichever it is: while a fade is actually running,
                        // performCrossfadeSwap has already set player = incoming and secondaryPlayer = null,
                        // and the OUTGOING track lives on fadingPlayer. Clearing only secondaryPlayer was a
                        // no-op exactly when it mattered — the two players would sit up to 3 dB apart for the
                        // rest of the blend. Before the swap it is secondaryPlayer that holds the primed gain,
                        // so cover both; each is null when it doesn't apply.
                        playerEqProcessors[player]?.applySafeVolume(false, 1f)
                        secondaryPlayer?.let { playerEqProcessors[it]?.applySafeVolume(false, 1f) }
                        fadingPlayer?.let { playerEqProcessors[it]?.applySafeVolume(false, 1f) }
                        Timber.tag(TAG).d("setupLoudnessEnhancer: normalization disabled - unity gain")
                    }
                    // Reset so RE-ENABLING normalization for the SAME track re-applies. The guard above keys on
                    // lastNormalizedId; without this reset, toggling normalization off→on mid-song was a no-op.
                    lastNormalizedId = null
                }
            } catch (e: Exception) {
                reportException(e)
            }
        }
    }

    private fun openAudioEffectSession() {
        if (!isAudioEffectSessionOpened) {
            isAudioEffectSessionOpened = true
            setupLoudnessEnhancer()
        }
        syncAudioEffectSessions()
    }

    private fun closeAudioEffectSession() {
        if (!isAudioEffectSessionOpened) return
        isAudioEffectSessionOpened = false
        syncAudioEffectSessions()
    }

    /**
     * Row 723: keeps external equalizers on the LIVE player's audio session (`AudioEffectSessionPlan`). Called on
     * open/close, wherever the live player changes — the crossfade swap and its cleanup (CrossfadeEngine.kt), the
     * instant video swap — and when media3 delivers a player's session id, which 1.11 generates in the background.
     */
    internal fun syncAudioEffectSessions() {
        val step = iad1tya.echo.music.playback.audio.AudioEffectSessionPlan.next(
            announced = announcedEffectSessions,
            liveSessionId = if (isAudioEffectSessionOpened) player.audioSessionId else C.AUDIO_SESSION_ID_UNSET,
            fadingSessionId = fadingPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET,
        )
        step.close.forEach { sessionId ->
            announcedEffectSessions.remove(sessionId)
            sendAudioEffectSessionBroadcast(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, sessionId)
        }
        step.open?.let { sessionId ->
            announcedEffectSessions.add(sessionId)
            sendAudioEffectSessionBroadcast(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, sessionId)
        }
    }

    /** Service teardown: CLOSE every session still announced, the outgoing crossfade player's included. */
    private fun closeAllAudioEffectSessions() {
        isAudioEffectSessionOpened = false
        announcedEffectSessions.toList().forEach { sessionId ->
            sendAudioEffectSessionBroadcast(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, sessionId)
        }
        announcedEffectSessions.clear()
    }

    private fun sendAudioEffectSessionBroadcast(action: String, sessionId: Int) {
        sendBroadcast(
            Intent(action).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                if (action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) {
                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                }
            },
        )
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        syncAudioEffectSessions()
    }

    private var previousMediaItemIndex = C.INDEX_UNSET

    /**
     * Marks the persistent queue dirty (#55). media3 fires this for EVERY timeline mutation — add, remove and
     * `moveMediaItem` — which is what makes it a correct trigger where a count/index/id signature was not:
     * a drag-reorder of upcoming tracks changes none of those three.
     */
    /**
     * Set by [adoptExternalQueue] when an EXTERNAL controller (Android Auto, a watch, an assistant)
     * hands media3 a queue directly, and consumed in [onTimelineChanged] once those items are actually
     * on the timeline — which is the earliest moment a shuffle session can be started (it bails on an
     * empty queue).
     */
    @Volatile private var pendingExternalShuffle = false

    /** When [pendingExternalShuffle] was armed, so a request that never lands cannot fire much later. */
    @Volatile private var pendingExternalShuffleAt = 0L

    /** Landing signature of the external queue being adopted — see [adoptExternalQueue]. */
    @Volatile private var externalExpectedCount = 0
    @Volatile private var externalExpectedFirstId: String? = null

    /** Owner 2026-12-17 (car, 18,716 songs): the exact list [adoptExternalQueue] already recorded with [rememberQueuedItems]. */
    @Volatile private var externalRememberedItems: List<MediaItem>? = null

    /**
     * La línea de tiempo del reproductor se acaba de reemplazar **sin pasar por [playQueue]** — dile al
     * servicio de qué cola se trata.
     *
     * [currentQueue] no es decorativo: a cinco canciones del final, `onMediaItemTransition` hace
     * `currentQueue.nextPage()` y lo añade, y el traspaso a la radio infinita exige
     * `!currentQueue.hasNextPage()`. Quien reemplaza la línea de tiempo y NO actualiza esto deja viva la
     * cola anterior, así que el servicio pagina una colección que ya no suena dentro de la que sí suena,
     * y además nunca entrega el mando a la radio infinita al terminar. Eso es exactamente lo que el dueño
     * reportó en Android Auto (2026-09-17); lo escribo aquí, en el punto único, porque los tres sitios que
     * reemplazan la línea de tiempo por fuera de [playQueue] tenían el mismo agujero y repetir la
     * asignación en tres sitios es cómo vuelve a abrirse uno.
     *
     * Siempre una [ListQueue]: estas colas **son** listas finitas, y `hasNextPage()` false es justo lo que
     * apaga la paginación ajena y enciende el traspaso a la radio al final.
     */
    fun adoptDirectQueue(
        items: List<MediaItem>,
        title: String?,
        contextId: String? = null,
        startIndex: Int = 0,
    ) {
        // Row 656: a whole new queue is no longer the request it replaced — its artist lock, style target and «already
        // served after this list» memory (all read by this id) must not follow it. adoptExternalQueue sets the same value.
        radioOriginContextId = contextId
        queueAddedIds.clear()
        queueSourceRoute = null
        // Row 995: the previous queue's no-repeat bucket must not record this one either (row 102: no memory beats a wrong one);
        // adoptExternalQueue sets the same value right after.
        shuffleContextId = contextId
        smartMixCoverageJob?.cancel()
        // Row 988: called before the new timeline lands (Android Auto, «Escuchar juntos», playNext on an empty player).
        rememberSongBeforeQueue()
        songBeforeQueueAnchorId = items.getOrNull(startIndex)?.mediaId
        currentQueue = ListQueue(
            title = title,
            items = items,
            startIndex = startIndex,
            contextId = contextId,
        )
        queueTitle = title
        rememberQueuedItems(items)
        // Registry 765 (row 656's pending note): the previous collection's seeds and style steering must not drive this
        // queue's continuation either — the same reset adoptExternalQueue does. With an empty pool the continuation seeds
        // from the song playing, which belongs to the new queue.
        radioSeedPool = emptyList()
        radioSeedTitle = null
        radioAnchorId = null
        radioAnchorMetadata = null
        contextProfile = null
        contextSteerActive = false
        exactStyle.resetForNewQueue()
    }

    /**
     * Adopts a queue that did NOT come through [playQueue].
     *
     * `onSetMediaItems` returns items straight to media3, so the service never learned about them:
     * [shuffleContextId] kept pointing at the last IN-APP queue, and every song played from the car was
     * recorded into that other playlist's memory — poisoning a list the user was not even listening to,
     * while the one actually playing learned nothing. Passing null is the correct, honest answer for a
     * source with no persistent bucket (search, an album, a radio): no memory is better than wrong
     * memory.
     */
    fun adoptExternalQueue(
        contextId: String?,
        shuffle: Boolean,
        expectedCount: Int = 0,
        expectedFirstId: String? = null,
        items: List<MediaItem> = emptyList(),
        startIndex: Int = 0,
        queuedKeys: List<String>? = null,
    ) {
        // 🔴 REPORTE DEL DUEÑO (2026-09-17, Android Auto): *"me meto a un playlist o álbum y empiezo a
        // reproducir, y de la nada después de la canción que selecciono me pone otra cosa […] si el
        // aleatorio estuviese activado debe poner canción DENTRO del playlist o álbum, y para cuando
        // termine deberá seguir con la cola infinita"*.
        //
        // ## La causa, y es una sola para los dos síntomas
        // [currentQueue] solo se asignaba dentro de `playQueue` y en los sitios de radio. Una cola que
        // llega de un controlador EXTERNO no pasa por `playQueue` — `onSetMediaItems` le entrega los
        // items a media3 directamente — así que `currentQueue` **seguía siendo la cola que la app dejó
        // puesta la última vez**. Y esa cola vieja sigue viva para dos cosas:
        //
        //  1. **La paginación.** `onMediaItemTransition` hace, a cinco canciones del final en orden de
        //     reproducción: `if (autoLoadMoreHint && … && currentQueue.hasNextPage()) currentQueue.nextPage()`
        //     y lo añade a la cola del coche. O sea que mientras suena el álbum que él eligió, el
        //     servicio le iba pegando **la página siguiente de otra colección**. Con el aleatorio
        //     encendido es peor todavía: `applyShuffleOrder` se rehace sobre la línea de tiempo ya
        //     contaminada, así que esa canción ajena puede caer justo detrás de la que está sonando —
        //     literalmente *"después de la canción que selecciono me pone otra cosa"*.
        //  2. **El traspaso a la radio infinita.** El salto a la cola infinita exige
        //     `!currentQueue.hasNextPage()`. Con una cola vieja que SÍ tiene páginas, esa condición es
        //     falsa y el traspaso nunca ocurre: al acabar el álbum no arranca la cola infinita, arranca
        //     la paginación de lo ajeno. Los dos síntomas que él describe son la misma línea.
        //
        // Por qué se notaba "de la nada" y no siempre: `EmptyQueue.hasNextPage()` es `false`, así que en
        // un proceso recién arrancado no pasa nada. Hace falta haber usado la app antes — y entonces
        // depende de qué cola quedó puesta.
        //
        // ## El arreglo
        // La cola externa **es** una lista finita, así que se representa como tal. `ListQueue` no pagina
        // (`hasNextPage()` siempre `false`), con lo que (1) desaparece y (2) pasa a cumplirse: al acabar
        // el álbum el servicio entrega el mando a la radio infinita, que es justo lo que él pide.
        //
        // Se le pasa el `contextId` a propósito en vez de usar [EmptyQueue]: es lo que `toPersistQueue`
        // guarda en disco, y es lo que hace que la memoria de "aleatorio mejorado" de ESE álbum
        // sobreviva a un reinicio. Con EmptyQueue se guardaría null, y hoy se guarda algo peor —el
        // contexto de la colección ANTERIOR—, así que este es el único valor honesto de los tres.
        //
        // `queueTitle` se limpia por lo mismo: es el título que se persiste con la cola, y el nombre de
        // la playlist anterior sobre el álbum que suena en el coche es sencillamente falso.
        // Same [queueGeneration] bump as playQueue(): an external queue landing here is just as much a
        // "new queue" as an in-app one, and a stale in-app radio seed racing this adoption is the exact
        // failure this counter exists to catch.
        queueGeneration++
        radioOriginContextId = contextId // see [radioOriginContextId]'s own doc comment
        queueAddedIds.clear()
        precomputedQueuedKeys = queuedKeys?.let { items to it }
        adoptDirectQueue(items = items, title = null, contextId = contextId, startIndex = startIndex)
        externalRememberedItems = items.takeIf { it.isNotEmpty() }
        shuffleContextId = contextId
        pendingExternalShuffle = shuffle
        pendingExternalShuffleAt = android.os.SystemClock.elapsedRealtime()
        // LANDING SIGNATURE: the arm below is consumed by onTimelineChanged, which fires for EVERY
        // timeline mutation in the window — a radio append, a restore, our own playQueue. Consuming it on
        // the WRONG landing measured a foreign timeline into the external context (poisoning its coverage
        // AND its memory via the shuffle-session start). The signature pins consumption to THIS queue's
        // actual arrival; a non-matching change leaves the arm armed so the real landing is still caught.
        externalExpectedCount = expectedCount
        externalExpectedFirstId = expectedFirstId
        // COVERAGE — the half of the job this function used to skip entirely. It adopted the context but
        // left the coverage of the PREVIOUS in-app queue in place (or, on a fresh process, none at all),
        // and coverage is what proves a list really finished. Consequences, both real: with no coverage the
        // "everything played" reading was taken straight off the LIVE TIMELINE, so a shrinking queue could
        // complete a cycle it had not played (registry row 94(e)); with a FOREIGN coverage (12-song car
        // queue vs an 80-song playlist measured earlier) the list could never finish, so the handoff to the
        // infinite radio never fired and the queue just re-shuffled what was already heard.
        // Zero = unknown until the items land; onTimelineChanged fills it in.
        contextCoverageId = contextId
        smartMixCoverageJob?.cancel()
        contextCoverageSize = 0
        // Armed even for a NULL context (search, a loose song): the arm is what rebuilds the radio seed
        // pool from the landed items, and a null-context queue needs that just as much — without it the
        // continuation after a car search fell back to last-song seeding while the pool sat empty.
        externalCoverageArmedAt = pendingExternalShuffleAt
        // RADIO SEEDS — the other half this function used to skip. radioSeedPool / contextProfile were
        // written ONLY by playQueue, which external queues never traverse, so when a car queue finished,
        // the smart continuation seeded and STEERED from the phone's LAST in-app collection — yesterday's
        // playlist deciding today's recommendations, which users read as "predictions unrelated to what I
        // am listening to". Cleared here (not rebuilt: the items have not landed yet); onTimelineChanged
        // refills the pool from the real timeline. Until then tryContextRadio bails on the empty pool and
        // the continuation degrades to last-song seeding — related to the CAR's song, which is honest.
        radioSeedPool = emptyList()
        radioSeedTitle = null
        radioAnchorId = null
        radioAnchorMetadata = null
        contextProfile = null
        contextSteerActive = false
        exactStyle.resetForNewQueue()
    }

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !timeline.isEmpty) scheduleNotRecommendedSweep()
        // Row 795: a new queue (new generation) is no longer the parked one; the sign follows.
        publishOfflineQueueParked()
        // Self-inflicted shuffle-order re-applies change NOTHING the queue file stores (timeline order)
        // and must not schedule the next re-apply — see [applyingShuffleOrder].
        if (!applyingShuffleOrder) {
            queueDirty = true
            shuffleOrderStale = true
        }
        // COVERAGE for an EXTERNALLY adopted queue: this is the first instant its items ARE the timeline,
        // so it is the only place the size of the car's list can be learned (onSetMediaItems hands them
        // straight to media3, never touching playQueue). Armed by adoptExternalQueue and consumed here —
        // exactly once, and only while its arm is fresh — so an in-app queue landing later can never be
        // measured into the external context. Runs for a LINEAR external queue too: the user can toggle
        // shuffle from the car afterwards, and the coverage must already be there when he does.
        if (externalCoverageArmedAt != 0L && !applyingShuffleOrder) {
            if (android.os.SystemClock.elapsedRealtime() - externalCoverageArmedAt > EXTERNAL_SHUFFLE_ARM_TIMEOUT_MS) {
                externalCoverageArmedAt = 0L
                externalRememberedItems = null
            } else if (
                // contextCoverageId may legitimately be NULL (a car search, a loose song): the coverage
                // number is then meaningless, but the seed-pool rebuild below is not — that queue still
                // deserves a real continuation. Require only that the coverage id still MATCHES the live
                // context, which is trivially true for the null case and still rejects a stale one.
                player.mediaItemCount > 0 && contextCoverageId == shuffleContextId &&
                // LANDING SIGNATURE match: only THE adopted queue's arrival consumes the arm. Any other
                // timeline change in the window (a radio append, a restore, an in-app queue landing)
                // leaves it ARMED so the real landing is still measured — consuming on a foreign landing
                // used to measure that foreign timeline into the external context, wipe the live
                // session's memory via the session start below, and poison the external bucket.
                (externalExpectedCount == 0 ||
                    (player.mediaItemCount == externalExpectedCount &&
                        runCatching { player.getMediaItemAt(0).mediaId }.getOrNull() == externalExpectedFirstId))
            ) {
                contextCoverageSize = player.mediaItemCount
                externalCoverageArmedAt = 0L
                // Multi-seed parity with in-app queues: now that the car's items ARE the timeline, they
                // become the radio seed pool, so the continuation after this queue draws from the WHOLE
                // collection the user chose — not from the last song alone, and never from the previous
                // in-app queue (adoptExternalQueue cleared that). Bounded by the timeline size itself.
                radioSeedPool = (0 until player.mediaItemCount)
                    .mapNotNull { i -> runCatching { player.getMediaItemAt(i).metadata }.getOrNull() }
                // Owner 2026-12-17 (car: a 18,716-song list took seconds to land): adoptDirectQueue already recorded these
                // very items (same ids, same order: media3 sets the list onSetMediaItems returned); only another list is recorded.
                val remembered = externalRememberedItems
                externalRememberedItems = null
                if (remembered == null || remembered.size != player.mediaItemCount ||
                    (0 until player.mediaItemCount).any { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() != remembered[i].mediaId }
                ) {
                    rememberQueuedItems((0 until player.mediaItemCount).mapNotNull { i -> runCatching { player.getMediaItemAt(i) }.getOrNull() })
                }
                radioSeedTitle = null
                // A plain tap (no shuffle action) with shuffle mode REMEMBERED ON: media3 never fires
                // onShuffleModeEnabledChanged (the value did not change), so without this the session ran
                // with the PREVIOUS queue's played set — ids overlapping across queues could read the car
                // queue as exhausted after a song or two. Mirrors what playQueue does for in-app queues.
                // isUserActivation = true: a deliberate list start is the owner's rule condition (b), so a
                // FINISHED list resets and replays instead of handing off after one song; an unfinished
                // list's memory is untouched (shouldResetForNewCycle guarantees it).
                if (!pendingExternalShuffle && player.shuffleModeEnabled && enhancedShuffleHint) {
                    // Posted, not called inline: this callback runs inside media3's ListenerSet flush, and
                    // applyShuffleOrder invoked from INSIDE a flush has its own onTimelineChanged DEFERRED
                    // past the applyingShuffleOrder window — the self-event would then re-arm stale/dirty
                    // as if a real mutation happened. One message later the flush is over and the
                    // suppression works as documented.
                    scope.launch { beginShuffleSession(isUserActivation = true) }
                }
            }
        }
        // An external controller's items have landed: NOW the shuffle session can start. Enabling the
        // mode fires onShuffleModeEnabledChanged; if it is already on, media3 stays silent and we must
        // start the session ourselves (the same media3 rule that left restored queues without memory).
        if (pendingExternalShuffle) {
            // Expire it rather than letting it sit armed: a shuffle tap on a collection that turns out to
            // be EMPTY never produces a timeline change of its own, and a stale flag would then force
            // shuffle onto whatever unrelated queue the user starts next, minutes later.
            if (android.os.SystemClock.elapsedRealtime() - pendingExternalShuffleAt > EXTERNAL_SHUFFLE_ARM_TIMEOUT_MS) {
                pendingExternalShuffle = false
            } else if (player.mediaItemCount > 0) {
                pendingExternalShuffle = false
                // beginShuffleSession posted out of the listener flush — same reasoning as the coverage
                // branch above. setShuffleModeEnabled stays inline: its own listener dispatch handles it.
                if (player.shuffleModeEnabled) {
                    scope.launch { beginShuffleSession() }
                } else {
                    player.shuffleModeEnabled = true
                }
            }
        }
        // Invalidates any preloaded crossfade secondary: its queue COPY becomes the live queue at the
        // swap, so it may only be reused while the timeline it copied is byte-identical. A counter — not
        // a content compare — because ANY mutation (append, remove, reorder, replaceMediaItem with the
        // same id) must invalidate, and comparing 5000 ids per reschedule would defeat the optimization.
        // Row 1260: only a PLAYLIST change (every one of those, setShuffleOrder and replaceMediaItems included, in media3
        // 1.11.1). A SOURCE_UPDATE (a duration arriving, the next item being prepared) leaves the copied items as they
        // were, and dropping the preload there rebuilt it seconds before the fade: a late, short blend.
        lastTimelineChangeReason = reason
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) timelineVersion++
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) schedulePreloadAfterQueueChange()
    }

    /** Consecutive automatic-radio NO_MUSIC skips; see the skip-storm guard in [onMediaItemTransition]. */
    private var consecutiveNoMusicSkips = 0

    /** Owner 2026-12-18: whether each of the last songs played was a live recording, newest last (read by [orderedByTaste]). */
    @Volatile private var recentLiveListens: List<Boolean> = emptyList()

    private fun MediaItem.isLiveRecording(): Boolean = iad1tya.echo.music.reco.LiveVersion.isLive(
        metadata?.title ?: mediaMetadata.title?.toString(),
        metadata?.album?.title ?: mediaMetadata.albumTitle?.toString(),
    )

    private fun noteLiveListen(item: MediaItem) {
        recentLiveListens = (recentLiveListens + item.isLiveRecording()).takeLast(iad1tya.echo.music.reco.LiveVersion.RECENT)
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        val previousMediaId = currentPlayingMediaId
        currentPlayingMediaId = mediaItem?.mediaId
        mediaItem?.mediaId?.let { playStartContexts[it] = radioOriginContextId to (it in queueAddedIds) }
        val trackChanged = previousMediaId != mediaItem?.mediaId
        // Row 1675: repeat-one finishing a loop is a soft like.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && iad1tya.echo.music.reco.SoftLikeLog.isUserReplay(
                repeatLoop = true, sameSong = true, fromMs = 0L, toMs = 0L, facts = softLikeFacts(mediaItem?.mediaId),
            )
        ) recordSoftLike(mediaItem, iad1tya.echo.music.reco.SoftLikeLog.Source.REPLAY)
        currentSongWasReady = player.playbackState == Player.STATE_READY
        readyFollowsSeekInSong = false
        if (trackChanged) streamTierOpens.trackChanged(mediaItem?.mediaId)
        // Row 1690: a long pause ends the session's moment before this song's queue batch, and the song's genre class is learnt.
        if (trackChanged) {
            listenLearning.moment.touch(android.os.SystemClock.elapsedRealtime())
            djMixLearnGenresForMoment()
        }
        // Owner 2026-12-18: live or studio, the last songs played decide what the infinite queue adds ([iad1tya.echo.music.reco.LiveVersion]).
        if (trackChanged && mediaItem != null) noteLiveListen(mediaItem)
        // Owner 2026-12-01: a trial that ends during a listening session stops at the next song.
        if (trackChanged && player.playWhenReady) refuseUnlicensedPlayback()
        // Owner 2026-12-17: a song by an artist in «No recomendar» does not play here; it says why.
        if (trackChanged && !onlyShowingMirror && !inListenRoom) scope.launch { skipNotRecommendedArtist() }
        // A stale offline refusal earns one re-prepare per item: a new item starts with its own.
        if (trackChanged) staleRejectionRetryId = null
        if (!onlyShowingMirror) djMixOnMainTransition(mediaItem?.mediaId, reason) // owner 2026-12-17: intro tempo of a song started without a crossfade
        // Row 988: the queue moved past the song it started on — «Anterior» no longer goes back to the song from before it.
        if (songBeforeQueueAnchorId != null && mediaItem?.mediaId != songBeforeQueueAnchorId) dropSongBeforeQueue()
        // Row 854: once another song starts with the «Sin conexión» sign on, it no longer says «esta canción sigue desde lo cargado».
        // The session is read directly too: the error path enters it and skips in the same frame, before the sign's flow runs.
        if (trackChanged) offlineSongMovedOnState.value = _offlinePlaybackNotice.value.visible || PlaybackOfflineSession.isActive
        if (trackChanged) offlineFromLoadedState.value = false
        // T21 (row 983, part 6): a song the user started here (next/previous/a tap: SEEK; another list: PLAYLIST_CHANGED)
        // that is not READY yet is timed to its first READY; any other song change drops the pending one.
        if (trackChanged) {
            val userStarted = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            startReadyPending = mediaItem?.mediaId
                ?.takeIf { userStarted && !onlyShowingMirror && !currentSongWasReady }
                ?.let { it to android.os.SystemClock.elapsedRealtime() }
            // Row 1451: why the song changed (AUTO = it ended into the next, SEEK = a skip by a button, a door of the app or an
            // error skip, PLAYLIST_CHANGED = a new list or the current item removed). Ids only (rule 4). A crossfade swaps
            // players and fires no transition at all (row 1455).
            Timber.tag(TAG).i(
                "TRANSITION id=%s reason=%s pwr=%b",
                iad1tya.echo.music.utils.LogRedaction.forLog(mediaItem?.mediaId),
                when (reason) {
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> "AUTO"
                    Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> "SEEK"
                    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> "PLAYLIST_CHANGED"
                    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> "REPEAT"
                    else -> reason.toString()
                },
                player.playWhenReady,
            )
            // Row 1455: a song reached by itself (often preloaded, so already READY here) says what can keep it silent too.
            val autoArrival = mediaItem?.mediaId
                ?.takeIf { reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !onlyShowingMirror && player.playWhenReady }
            autoStartStatePending = autoArrival?.takeIf { !currentSongWasReady }
            if (autoArrival != null && currentSongWasReady) logStartState(autoArrival, "auto")
        }
        // Review C4 (rule 7): a song change of an unprepared device-sync mirror is another device's, nothing was heard here. None of
        // what follows (style learning, preload, SponsorBlock, video prefetch, no-repeat and shuffle memory, radio pre-seed,
        // pagination) may run; only the listen session of what played here before is closed.
        if (onlyShowingMirror) {
            if (trackChanged) {
                metricsSessionJob?.cancel()
                endMetricsSession()
            }
            return
        }
        // Fila 356, punto 3 — the exact-style gate learns from quick skips / full listens (no I/O).
        exactStyleOnTransition(mediaItem, reason)
        // Row 1676 (owner 2026-12-18, «Después de X sueles poner Y»): the songs the user himself puts after a song. Field reads only.
        learnListening(
            mediaItem,
            reason,
            allowed = !pauseListenHistoryHint && castConnectionHandler?.isCasting?.value != true &&
                !(::listenTogetherManager.isInitialized && listenTogetherManager.isInRoom && !listenTogetherManager.isHost),
            appMovedOn = consecutivePlaybackErr > 0 || consecutiveNoMusicSkips > 0 || player.playerError != null ||
                PlaybackOfflineSession.isActive ||
                (previousMediaId != null && (previousMediaId in recentlyFailedSongs || previousMediaId in dislikeHandledHere)) ||
                previousMediaId?.let { it in notRecommendedSkipped } == true,
        )
        // Row 1201: keeps the song that ended naturally (when ≥ 98 % was heard); the sink tap finds the songs' edges itself.
        iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.onMediaItemTransition(this, player, previousMediaId, reason)
        // Metrics session net (SimpMusic sendBackToGoogle): a new track means the previous listen is
        // over. Cancel the heartbeat loop and clear the session so the next track's threshold crossing
        // starts a FRESH cpn. (SimpMusic restarts initPlayback per track; a skip mid-listen simply
        // drops the follow-up windows — its final full ping only fires on natural completion.)
        if (trackChanged) {
            metricsSessionJob?.cancel()
            endMetricsSession()
        }
        mediaItem?.mediaId?.let { id ->
            if (id != lastNormalizedId) lastNormalizedId = null
            if (normalizationEnabledHint || safeVolumeEnabledHint) {
                val hint = loudnessHintCache[id]
                if (hint != null) {
                    applyAndFreezeLoudness(id, hint)
                } else if (!safeVolumeEnabledHint && id != lastNormalizedId) {
                    // Owner 2026-12-21: a song whose loudness is not known yet must not keep the previous song's
                    // raise; it plays untouched until its stream resolve (lockLoudnessIfCurrent) levels it.
                    applyLevel(currentEqProcessor, false, 1f, known = false)
                }
            }
        }
        // A track boundary is the cheap moment to engage audio offload: the renderer re-init the
        // preference change causes is inaudible here. See publishOffloadDecision.
        flushPendingOffloadEnable()
        // LYRICS PIN — manual-skip net. Observation only: nothing here reads or writes fade math, curve,
        // duration, swap order or volume; the fade keeps running exactly as it did. A skip during a fade
        // cancels NOTHING (the only crossfadeJob?.cancel() is in onDestroy), so the outgoing-song pin used to
        // outlive its own track and paint song A's lyrics over song C. The swap itself never reaches this
        // callback (it publishes the incoming item directly and attaches this listener to the incoming player
        // afterwards), so a transition arriving with a pin held means the user — or the queue — moved
        // somewhere the pinned song is not. Null items are left alone on purpose: media3 fires a spurious
        // null transition around a swap and the pinned song is still audible then.
        _crossfadeOutgoingMetadata.value?.let { pinnedOutgoing ->
            if (CrossfadeLyricsPin.shouldReleaseOnTransition(pinnedOutgoing.id, mediaItem?.mediaId)) {
                _crossfadeOutgoingMetadata.value = null
            }
        }
        rememberRecentRadioId(
            mediaItem?.mediaId ?: player.currentMetadata?.id,
            mediaItem?.dedupKeyOrNull() ?: player.currentMetadata?.let {
                NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name)
            },
        )
        rememberHeardVersion(mediaItem?.metadata ?: player.currentMetadata) // Row 1220
        resumeDeferredTasteReaction() // Row 1218
        scheduleNotRecommendedSweep() // a skipped or deferred «No recomendar» song leaves the queue at the song change
        // Automatic YouTube radio only: skip non-music uploads (tutorials/how-tos) with null musicVideoType.
        // Never skip user-tapped songs / playlists (YouTubeQueue without automaticRadio) — those often lack
        // a type when hydrated from DB and must still play.
        run {
            val autoMeta = player.currentMetadata
            val autoRadio = (currentQueue as? YouTubeQueue)?.automaticRadio == true
            // SKIP-STORM GUARD (owner crash report 2026-09-10 18:10, OutOfMemoryError): a radio batch
            // hydrated without musicVideoType made this rule skip 50+ tracks in ~4 s — every skip is a
            // transition that fires preload, video prefetch, lyrics and loudness work, and the pile of
            // concurrent PipePipe JSON parses exhausted the 512 MB heap. A null type is "unknown", not
            // proof of a non-music upload: after MAX_CONSECUTIVE_NO_MUSIC_SKIPS in a row, play the track.
            if (
                autoRadio &&
                autoMeta != null &&
                autoMeta.musicVideoType == null &&
                !autoMeta.id.isLocalMediaId() &&
                mediaItem != null &&
                consecutiveNoMusicSkips < MAX_CONSECUTIVE_NO_MUSIC_SKIPS
            ) {
                Timber.tag(TAG).i("NO_MUSIC skip automatic-radio id=${autoMeta.id.take(11)}")
                val next = player.nextMediaItemIndex
                if (next != C.INDEX_UNSET) {
                    consecutiveNoMusicSkips++
                    player.seekTo(next, 0)
                    return
                }
            }
            if (mediaItem != null) consecutiveNoMusicSkips = 0
        }
        // A per-track Opus override (refetchCurrentInOpus) only applies to the track it was set for; drop it
        // once a genuinely different (non-null) track becomes current so a later track isn't forced to Opus.
        if (forceOpusForMediaId != null && mediaItem != null && mediaItem.mediaId != forceOpusForMediaId) {
            forceOpusForMediaId = null
        }
        // Same idea for the quality-change survivor: its only job was to protect the container of the track whose
        // stream was IN FLIGHT when the quality changed. Once a different track is current, drop it so a replay
        // resolves at the NEW quality. (The crossfade path skips this callback and collects the pin in
        // cleanupCrossfade instead; a fresh prepare of the SAME track drops it in dropQualityPin.)
        qualityPinnedMediaId?.let { pinned ->
            if (mediaItem != null && mediaItem.mediaId != pinned) {
                songUrlCache.remove(pinned)
                qualityPinnedMediaId = null
                persistSongUrlCache()
            }
        }
        // NOTE: SponsorBlock is fetched from applyAutoAdvanceSideEffects() below (shared with the crossfade
        // swap path) — calling it here too issued TWO fetches per track against a free community API.
        runCatching { flushAllPendingSongDownloads(this) }
        noteDownloadPlaying() // row 1715
        // Repeat one: the song did end; its listen copy is whole by now, so what was held goes (adopted, no network).
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) mediaItem?.mediaId?.let { downloadUtil.releaseHeldLikeDownloads(repeatedId = it) }
        // 🔴 Otra canción, otra historia: el "me rendí" del modo vídeo es POR PISTA y no puede
        // sobrevivir a un cambio de pista, o una canción que falló hoy quedaría sin vídeo para toda la
        // sesión. Ver [VideoModeCoordinator.clearVideoGiveUp].
        // Fila 1048: solo un cambio de pista DE VERDAD — rehacer la MISMA canción (vuelta a audio entre dos intentos) no
        // borra el tope duro de intentos, o el bucle vídeo → error → canción → vídeo no terminaría nunca.
        if (mediaItem != null && trackChanged && mediaItem.mediaId != videoModeMediaId) {
            videoCoordinator.clearVideoGiveUp(mediaItem.mediaId)
        }
        // Sticky video mode. On a track change while video mode is on:
        //  - FAST PATH: if the incoming track was PRE-BUILT as a video (Merging) source ahead of time
        //    (prebuildNextVideoItem), ADOPT it with NO replaceMediaItem/prepare on the now-running track —
        //    that in-place rebuild is exactly what forced STATE_BUFFERING and caused the brief stop the user
        //    reported. Its source is already video+audio, so we only update UI/state and restore the track we
        //    just left back to audio.
        //  - FALLBACK: not pre-built in time (slow resolve), or the incoming item isn't a YouTube video song
        //    (podcast/local/non-video) → on-demand swap (applyVideoToCurrent → brief spinner), exactly as
        //    before. No black screen, no regression.
        // INSTANT VIDEO SWAP: any pre-prepared player was built for the PREVIOUS track — released BEFORE the video branches
        // below (row 1048): their applyVideoToCurrent may start the NEW track's seamless entry at once (URL cache hit, listen
        // cache), and releasing after it cancelled that entry with neither publish nor rebuild — black video, audio only.
        teardownInstantVideoSwap("media item transition", keepOnDemandEntry = !trackChanged)
        if (_videoMode.value && mediaItem != null) {
            // MUSIC FIRST (owner directive 2026-09-14: "la prioridad del reproductor sea sí o sí la música
            // primero antes que el video"): video belongs only to the track the user switched to Video.
            // Any other track plays as music, so moving to it leaves video mode (restores audio sources).
            //
            // 🔴 MATIZADO (dueño, 2026-09-17): *"las playlist que solo contienen video, cuando intento
            // cambiar al siguiente no me cambia al siguiente video que sigue dentro de la playlist […]
            // como si no detectara las colas"*. La cola estaba bien — lo que pasaba es que CADA cambio
            // de pista salía de vídeo, así que en una lista donde todo es vídeo había que volver a
            // tocar Vídeo en cada una. La directiva de "música primero" se conserva entera para el
            // caso que la motivó (una canción suelta puesta en vídeo no secuestra la siguiente): si la
            // pista entrante NO es un vídeo, se baja a audio igual que antes. Ver
            // [VideoModePlanning.keepVideoOnTrackChange].
            val keepVideo = VideoModePlanning.keepVideoOnTrackChange(
                incomingIsVideoSong = mediaItem.metadata?.isVideoSong == true,
                // Under Cast the phone holds no video source (videoModeMediaId is null) but the TV does: its track is
                // "the same track" too, or the local re-prepare after Cast took over would leave video mode.
                sameTrack = mediaItem.mediaId == videoModeMediaId || videoCoordinator.isCastVideoTrack(mediaItem.mediaId),
            )
            if (!keepVideo) {
                videoCoordinator.exitVideoMode()
            } else if (mediaItem.mediaId != videoModeMediaId && !videoCoordinator.isCastVideoTrack(mediaItem.mediaId)) {
                // Sigue en vídeo, pero es OTRA pista: hay que resolver y colocar SU stream de vídeo, y
                // devolver a audio la que se acaba de dejar (eso lo hace applyVideoToCurrent con su
                // restoreVideoTracksExcept). `stickyVideoPreferred` queda marcado para que una pista
                // intermedia SIN vídeo no rompa la cadena: baja a audio y el siguiente vídeo vuelve.
                videoCoordinator.stickyVideoPreferred = true
                videoCoordinator.applyVideoToCurrent(armModeWhenReady = true)
                // T14: on a TV, the video after this one is resolved while this one plays (no-op on phones and tablets).
                videoCoordinator.scheduleNextVideoPrefetch()
            }
        } else if (
            // Owner: tapping a VIDEO starts playback IN video mode (manual SEEK / new queue only —
            // AUTO advances stay audio unless sticky video was already on above).
            // GUARD: exitVideoMode() calls seekTo() internally which re-fires this callback with
            // MEDIA_ITEM_TRANSITION_REASON_SEEK. Without the flag check that internal seek would
            // immediately re-enter video mode, making the toggle button appear broken.
            // PLAYLIST_CHANGED = entirely new queue (user tapped a video from search / library) →
            // always honour: it is a fresh, deliberate user action so clear the flag first.
            // SEEK within the same queue = might be the internal seekTo from exitVideoMode → respect
            // userExplicitlyExitedVideo so the toggle is not overridden.
            // STICKY PREFERENCE (YouTube Music model, 2026-09-13): if the user chose Video and an
            // audio-only track dropped the player to audio, the next track WITH a video returns to
            // video on ANY transition — auto-advance included. Cleared only by an explicit exit.
            mediaItem != null && trackChanged &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ||
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !userExplicitlyExitedVideo)) &&
            // MUSIC FIRST (2026-09-14): a YouTube video song plays as MUSIC until the user taps Video — no
            // auto entry, no sticky carry-over. Only an exported video FILE (opened from "Vídeos
            // exportados", it has no audio-only rendition) still starts in video.
            videoCoordinator.exportedMuxedVideoUri(mediaItem.mediaId) != null &&
            !(iad1tya.echo.music.utils.PerformanceMode.isOn(this) &&
                !iad1tya.echo.music.utils.DeviceForm.isTvOrCar(this))
        ) {
            userExplicitlyExitedVideo = false
            userHasUsedVideo = true
            videoSwapMeasureStart()
            if (!tryInstantVideoSwap()) {
                teardownInstantVideoSwap("auto video on manual video tap")
                // Resolve the video URL first; arm videoMode only when ready so audio keeps
                // playing through the resolve window (owner: play → stop ~4s → resume was the
                // old path that set videoMode=true then swapToVideo mid-stream).
                videoCoordinator.applyVideoToCurrent(armModeWhenReady = true)
            }
        }
        // MUSIC FIRST (owner directive 2026-09-14): the NEXT track is no longer pre-built as a video source.
        // It always starts as music (video mode ends when the track changes, see above), so resolving its
        // video stream ahead of time would only spend YouTube requests on a rendition that never plays.
        // INSTANT VIDEO SWAP: the previous track's pre-player was released above; (if the expanded player is still up, in
        // audio mode) re-attempt for the NEW track after a short
        // delay so it never competes with this track's own startup buffering. For a cached URL the delayed
        // attempt succeeds directly; for a miss, prefetchCurrentVideoUrl below re-triggers it on resolve.
        if (!_videoMode.value && playerSheetExpanded) {
            scheduleInstantVideoPrepare(INSTANT_VIDEO_PREPARE_DELAY_MS)
        }
        // AUDIO→VIDEO toggle speed: when video mode is OFF (this fires on the initial track of a queue and on
        // every track change), proactively pre-resolve THIS track's video URL into videoUrlCache in the
        // background so a subsequent on-demand toggle swaps near-instantly (cache hit, no network wait). Fully
        // self-gated + fire-and-forget on IO; a no-op that never affects audio when video was never used.
        // T21 (registry row 983, part 2): a song that is still starting gets it at its first READY instead.
        videoCoordinator.prefetchCurrentVideoUrlAfterReady(alreadyReady = player.playbackState == Player.STATE_READY)

        // AIMP-style SMOOTH ENTRY on manual changes (owner request: "cuando cambio una canción cae de
        // golpe"): a user-initiated switch — next/prev/tapping a song (SEEK) or starting another list
        // (PLAYLIST_CHANGED) — fades the NEW song in over ~400ms instead of slamming to full level.
        // AUTO advances are untouched (the crossfade owns those); a running crossfade is never fought.
        // NO playWhenReady guard here: on the tap-a-song path this callback can arrive before playQueue
        // sets playWhenReady, and the fade itself WAITS for real audio anyway (see fadeInOnManualChange).
        // A song↔video swap of the SAME track is not a manual track change: no volume dip, no silent wait.
        val sameTrackSourceSwap = !trackChanged &&
            android.os.SystemClock.elapsedRealtime() - sourceSwapAtMs < SOURCE_SWAP_WINDOW_MS
        // Row 902: «Modo Fidelidad» does not ramp the start of the track either (FidelityMode.Stage.MANUAL_FADE).
        if (fadeOnManualChangeHint && !fidelityModeHint && !isCrossfading && !sameTrackSourceSwap &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        ) {
            fadeInOnManualChange()
        }

        // BEFORE the add below: the trace must report whether this song was ALREADY played when it
        // started, and recording it first would make every line read "repeat=YES".
        traceNoRepeat("transition")

        // A manual jump (queue-sheet tap, previous-press) is order-relevant even though it mutates no
        // timeline: landing on an already-played song puts the play head INSIDE the sunk played tail, and
        // with the stale-skip the next boundaries would walk that tail — up to the whole tail of repeats
        // where the old per-boundary re-apply allowed exactly one. Arm the re-apply so the next boundary
        // re-sinks the tail behind the unplayed remainder.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && player.shuffleModeEnabled) {
            shuffleOrderStale = true
        }

        // B5: remember what we've played this shuffle session (consumed by applyShuffleOrder to avoid repeats).
        if (player.shuffleModeEnabled) {
            val playedId = (mediaItem?.mediaId ?: player.currentMetadata?.id)
            playedId?.let { shufflePlayedIds.add(it) }
            // …and WHOSE song it was, so the next order rebuild can keep spacing that artist out.
            rememberShuffleArtist(mediaItem)
        }
        // Enhanced Shuffle: record the play into the PERSISTENT per-context memory — ONE single-row IGNORE
        // insert per transition, routed through the single-lane writer so it can never commit AFTER a
        // cycle-complete clear. Deliberately NOT gated on shuffleModeEnabled: the user's mental model is
        // "don't repeat what I already heard IN THIS LIST", and linear listening counts — half a playlist
        // heard in order used to come back as "unplayed" the moment shuffle was activated (top perceived-
        // repeat cause). Only the in-memory B5 set (the session-order tool) stays shuffle-gated above.
        run {
            val playedId = (mediaItem?.mediaId ?: player.currentMetadata?.id)
            val ctx = shuffleContextId
            // SURGICAL exclusion, not a blanket filter on PLAYLIST_CHANGED: that reason is also how a song
            // started from Android Auto arrives, and suppressing it wholesale would stop the car's songs
            // from ever being recorded. Only the timeline replacement that playQueue itself just caused —
            // while its context is still unadopted — is skipped, because that transition would file the NEW
            // list's opener under the PREVIOUS list. playQueue records that opener itself, correctly.
            val adoptionInFlight = contextAdoptionPendingAt != 0L &&
                android.os.SystemClock.elapsedRealtime() - contextAdoptionPendingAt < CONTEXT_ADOPTION_WINDOW_MS
            val isQueueReplacement = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            if (enhancedShuffleHint && ctx != null && playedId != null &&
                !(adoptionInFlight && isQueueReplacement)
            ) {
                val now = System.currentTimeMillis()
                scope.launch(enhancedShuffleWriteDispatcher) {
                    recordPlayedSafely("ENHANCED_SHUFFLE") { database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(ctx, playedId, now)) }
                }
            }
        }

        // Enhanced Shuffle — EARLY radio handoff. Re-seeding the persistent memory makes the shuffle order
        // [current, unplayed…, already-played tail…]. If media3 walked all the way to the true last item, that
        // already-played tail would REPLAY (breaking the no-repeat promise) before the last-item handoff below
        // ever fired. So the MOMENT the unplayed pool empties — every id in this context is now played, yet a
        // tail still sits ahead — drop the tail and continue into the infinite smart radio here, one lap early.
        // That is exactly the user's "when the list ends, continue with the infinite list, no longer random."
        // Guards mirror the last-item handoff; REPEAT_MODE_OFF only, so repeat-all/one are never interrupted.
        // AUTO-only: a manual skip/seek onto the last-unplayed song must NOT complete the cycle or hand off — only
        // natural end-of-track advance empties the pool "for real". (Non-AUTO reset would wipe persistent memory.)
        run {
            val exhaustCtx = shuffleContextId
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                autoLoadMoreHint && enhancedShuffleHint && player.shuffleModeEnabled && exhaustCtx != null &&
                player.playWhenReady && !radioSeedInFlight &&
                player.repeatMode == Player.REPEAT_MODE_OFF &&
                player.hasNextMediaItem() &&            // a tail still sits ahead...
                isEnhancedContextExhausted()            // ...and it is entirely already-played
            ) {
                markEnhancedContextCycleComplete(exhaustCtx)
                shuffleContextId = null                 // radio is no longer this context — stop recording into it
                startRadioSeamlessly()
            }
        }

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
            val repeatMode = player.repeatMode  // live value; avoids a blocking disk read on the player thread
            if (repeatMode == REPEAT_MODE_ONE &&
                previousMediaItemIndex != C.INDEX_UNSET &&
                previousMediaItemIndex != player.currentMediaItemIndex) {

                player.seekTo(previousMediaItemIndex, 0)
            }
        }
        // Shared with the crossfade swap path — see applyAutoAdvanceSideEffects.
        applyAutoAdvanceSideEffects()
        setupLoudnessEnhancer()

        discordUpdateJob?.cancel()


        // "Almost at the end" must be measured in PLAYBACK order. mediaItemCount - currentMediaItemIndex is
        // a TIMELINE distance: under shuffle the current index jumps around, so it read "5 left" on roughly
        // one transition in ten no matter how much was actually unplayed, paginating early and repeatedly
        // (network + battery). The three other end-of-queue triggers already use hasNextMediaItem(); this
        // one site was missed.
        // Walk the timeline in PLAYBACK order (getNextWindowIndex honours shuffleModeEnabled), counting at
        // most 6 hops — bounded work on the player thread, and correct with or without shuffle.
        maybeLoadMoreQueuePages(reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        // B3 — keep the music going when a FINITE queue ends. Album / artist-top / new-release radar / imported
        // list / single-song queues have no next page, so as soon as the LAST item becomes current (i.e. the last
        // song STARTS playing) we PRE-SEED a radio from that song (its YouTube relations, taste-ordered if any
        // history exists — so it works even on a fresh empty install), OFF the player thread. Fetching + appending
        // while the last song is still playing makes the infinite queue VISIBLE during that song and buffers the
        // next stream BEFORE it ends → no gap / micro-cut at the transition.
        // Fires on ANY transition reason EXCEPT a pure REPEAT (so it also covers the user manually STARTING a
        // finite artist queue or SEEKING onto the last item — not only AUTO auto-advance / PLAYLIST_CHANGED).
        // Still guarded: only the very last item to PLAY (shuffle/repeat-aware, so the list is never truncated),
        // only while actually playing, never twice for the same end (radioSeedInFlight), and skipped while the
        // first block already handles continuation (next page).
        // 🔴 SOLO en un avance NATURAL (o en una cola que nace en su último elemento).
        //
        // Esto se disparaba con cualquier motivo menos REPEAT, **incluido un SEEK manual**, y por eso
        // saltar a mano hasta la última canción de un álbum le metía ahí mismo una tanda de canciones
        // ajenas: *"de la nada me reproduce música de otro artista o otra canción que no corresponde a
        // la cola actual"* (dueño, 2026-09-17, y ya lo había reportado antes). Con el aleatorio
        // encendido es peor, porque `hasNextMediaItem()` mira el orden ALEATORIO y un salto puede caer
        // en "el último que toca sonar" habiendo escuchado tres de quince.
        //
        // Restringirlo es seguro porque esta siembra es solo un ADELANTO para no dejar hueco en el
        // empalme: la red que garantiza que la música nunca se pare es la de `STATE_ENDED` con
        // `!hasNextMediaItem()`, que está siempre activa y cuyo comentario ya dice que existe porque
        // este adelanto "puede no dispararse (en pausa, salto manual a la última pista, semilla
        // vacía)". El razonamiento completo está en [RadioQueueShaping.mayPreSeedRadio].
        if (autoLoadMoreHint &&
            RadioQueueShaping.mayPreSeedRadio(
                isAuto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                isPlaylistChanged = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
            ) &&
            player.playWhenReady &&
            !radioSeedInFlight &&
            !currentQueue.hasNextPage() &&
            player.mediaItemCount > 0 &&
            !player.hasNextMediaItem() &&  // shuffle/repeat-aware "on the last item to PLAY" (not a raw timeline index)
            !(disableLoadMoreWhenRepeatAllHint && player.repeatMode == REPEAT_MODE_ALL)
        ) {
            // Autoplay chips: this last-item moment is the seed of the upcoming radio — surface the
            // suggestion chips for it right away (once-per-seed cached; local/http ids no-op inside).
            player.currentMediaItem?.mediaId?.let { refreshAutoplaySuggestions(it) }
            // Enhanced Shuffle: reaching the last item to play while shuffling a context means the whole
            // context MAY have cycled — but this outer block deliberately also fires on manual SEEKs, and a
            // manual jump onto the last playback-order item is NOT a completed cycle. Marking there would
            // brand a barely-started playlist as finished (and its next re-activation would then reset a
            // memory that was still half full). The mark requires the same proof as every other
            // cycle-complete site: a natural AUTO advance, repeat OFF, and a genuinely exhausted context.
            // The radio handoff below still runs either way (it's the queue-end UX, independent of memory).
            if (enhancedShuffleHint && player.shuffleModeEnabled &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                player.repeatMode == Player.REPEAT_MODE_OFF &&
                isEnhancedContextExhausted()
            ) {
                shuffleContextId?.let { markEnhancedContextCycleComplete(it) }
            }
            // Radio owns the queue from here EITHER WAY — detach the context so foreign radio ids are
            // never recorded into the playlist's persistent memory (a linear listener's nightly radio
            // tail used to accumulate unbounded rows). The memory itself is NEVER wiped here: it is kept
            // until the user re-activates shuffle on this list (see seedEnhancedShuffleFromDb).
            shuffleContextId = null
            startRadioSeamlessly()
        }

        // Row 503: the same seed one song EARLIER, also on a crossfade swap (CrossfadeEngine) — see [maybePrimeContinuationEarly].
        maybePrimeContinuationEarly(isAuto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)


        if (persistentQueueHint) {
            // Same content-vs-position split as onPlaybackStateChanged: an auto-advance where nothing was
            // appended only moves the INDEX, which the position file already captures.
            if (queueDirty) {
                queueDirty = false
                saveQueueToDisk()
            } else {
                runCatching { savePlaybackPositionToDisk() }
            }
        }
    }

    /**
     * Queue PAGINATION (auto-load-more) for the track that just became current. Extracted so the
     * CROSSFADE SWAP path can call it too: with crossfade ON (the default) every auto-advance skips
     * onMediaItemTransition, so a long YouTube playlist/album never pulled its next page and fell into
     * the infinite-radio safety net instead of continuing the list the user actually chose.
     */
    private var queuePageJob: Job? = null
    private var queuePageJobGeneration = -1

    internal fun maybeLoadMoreQueuePages(isRepeatTransition: Boolean) {
        val remainingInPlaybackOrder = run {
            val timeline = player.currentTimeline
            var idx = player.currentMediaItemIndex
            // Guard the empty/transition edge: on an empty timeline currentMediaItemIndex is
            // C.INDEX_UNSET (-1), and getNextWindowIndex(-1, ...) indexes windows[-1] on a length-0
            // array -> ArrayIndexOutOfBoundsException (length=0; index=-1), which crashed the app from
            // onMediaItemTransition when a queue emptied (e.g. every track failing to resolve). With no
            // valid current item there is no "near the end" to measure, so report a large count -> the
            // autoload gate below is false and we never touch the timeline at -1.
            if (timeline.isEmpty || idx == C.INDEX_UNSET) {
                Int.MAX_VALUE
            } else {
                var n = 0
                while (n <= 5) {
                    idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                    if (idx == C.INDEX_UNSET) break
                    n++
                }
                n
            }
        }
        if (autoLoadMoreHint &&
            !isRepeatTransition &&
            !PlaybackOfflineSession.isActive &&
            remainingInPlaybackOrder <= 5 &&
            !(queuePageJob?.isActive == true && queuePageJobGeneration == queueGeneration) &&
            currentQueue.hasNextPage() &&
            !(disableLoadMoreWhenRepeatAllHint && player.repeatMode == REPEAT_MODE_ALL)
        ) {
            // Captured on the player thread: what's currently playing, so autoplay can stay in the same
            // style instead of drifting. Title/artist/album are kept SEPARATE (not pre-joined) because the
            // lane now also needs the primary ARTIST on its own to look up its real genre.
            //
            // Ronda 10 (dueño: Bob Marley -> mezcla -> Michael Jackson no continuó -> luego Pitbull): when
            // this is an ANCHORED single-song radio (radioAnchorId set), the lane reference must be the
            // song the user actually started from, not whatever is CURRENTLY playing — the current item can
            // already be a prior pagination's drift (an unknown-genre pick always passes the lane filter by
            // design), and re-deriving the lane from it each time let that drift compound step after step.
            // Collections keep reading the live current item (their stability comes from radioSeedPool /
            // contextProfile instead, which this pagination path barely reaches post-contextId fix).
            val curItem = player.currentMediaItem
            val anchorMeta = if (radioAnchorId != null) radioAnchorMetadata else null
            val curTitle = anchorMeta?.title ?: curItem?.mediaMetadata?.title?.toString()
            val curArtist = anchorMeta?.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() }
                ?: curItem?.mediaMetadata?.artist?.toString()
            val curAlbum = anchorMeta?.album?.title ?: curItem?.mediaMetadata?.albumTitle?.toString()
            // The STRUCTURED artist list (not the joined byline) — only this is usable as a genre-cache key.
            val curArtists = (anchorMeta?.artists ?: curItem?.metadata?.artists).orEmpty().map { it.name }
            val keepLane = keepGenreLaneHint
            // Ronda 10 (ver [queueGeneration]): captured synchronously, same reasoning as the radio-seed
            // guard — this pagination fetch is asynchronous too, and a NEW playQueue() landing before it
            // resolves must not have its tail overwritten by the OLD queue's next page.
            val pageGeneration = queueGeneration
            // Ronda 10 — see [radioOriginContextId]'s own doc comment.
            val pageOriginContextId = radioOriginContextId
            // Live queue (ids + song keys) captured NOW, on the player thread — see liveQueueSnapshot.
            val queuedNow = liveQueueSnapshot(afterCurrent = false)
            // Fila 354 — the exact-style gate on radio pages (ExactStyleGate.kt). Only on automatic radio
            // continuations: an automatic radio, an album's radio, or the radio of the single song the user
            // tapped — never pages of a list the user chose (a YouTube playlist keeps every song).
            val styleAnchor = anchorMeta ?: curItem?.metadata
            val styleCollection = iad1tya.echo.music.reco.CollectionContinuation.isCollection(
                radioAnchorId != null, radioSeedPool.size,
            )
            val styleGateQueue = when (val q = currentQueue) {
                is YouTubeQueue -> q.automaticRadio ||
                    (radioAnchorId != null && q.metricsPlaylistId.let { it == null || it.startsWith("RD") })
                is LocalAlbumRadio, is YouTubeAlbumRadio -> true
                else -> false
            }
            // Owner-approved «Radio de artista mejorada»: a shaped page (the artist radio's 1-to-2 mix) keeps its order and gets no
            // searched songs; every filter below still applies (dislikes, no-repeat, lane, exact style).
            val shapedPage = (currentQueue as? YouTubeQueue)?.isShaped == true
            queuePageJobGeneration = pageGeneration
            // The queue whose page this is, captured on the player thread: a queue that replaces it while the job waits must not
            // have one of ITS pages spent (the result is discarded by the generation guard below).
            val pageQueue = currentQueue
            queuePageJob = scope.launch(SilentHandler) {
                val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
                // Row 1722 (owner 2026-12-20, «medirlo todo»): the songs left after each filter of this page, for the log.
                val funnel = QueueTrace.Funnel()
                val mediaItems = withContext(Dispatchers.IO) {
                    // Replaced while this job waited (a new queue, or the continuation pointing at another source): no page is spent.
                    if (currentQueue !== pageQueue) return@withContext emptyList<MediaItem>()
                    var next = pageQueue.nextPage()
                        .filterExplicit(dataStore.get(HideExplicitKey, false))
                        .filterVideoSongs(dataStore.get(HideVideoSongsKey, false) || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false))
                    // Non-music filter only on automatic radio / album-radio continuation — never on
                    // user playlist pagination (YouTubePlaylistQueue) where rows may lack a type.
                    val filterAutoNonMusic =
                        (currentQueue as? YouTubeQueue)?.automaticRadio == true ||
                            currentQueue is LocalAlbumRadio ||
                            currentQueue is YouTubeAlbumRadio
                    if (filterAutoNonMusic) {
                        next = next.filterNonMusicForAutoQueue()
                    }
                    funnel.step("page", next.size)
                    // Owner 2026-12-20 («Aura propone la mitad»): Aura's own songs woven into the radio page, before every gate.
                    if (styleGateQueue && !shapedPage && next.isNotEmpty()) {
                        next = withAuraOwnCandidates(next, curArtists, pageOriginContextId, "pagination")
                    }
                    funnel.step("withAura", next.size)
                    // ENRICH BEFORE SCORING (see [ENRICH_BEFORE_SCORE_MS]). This is the enrich run that
                    // used to fire AFTER the items were queued, moved AHEAD of the snapshot below so
                    // the lane filter and orderedByTaste's steer are decided with what we just learned
                    // instead of one batch late. It is launched on `scope`, so the budget bounds only
                    // how long we WAIT: on timeout the run continues exactly as the fire-and-forget did.
                    // The page fetch above already returned, so ~5 items (~17 min) still sit ahead of the
                    // play head — this can never be heard.
                    // Its INPUT is not identical to the old run's, and cannot be: the old one read the
                    // FINAL `mediaItems` (post dislike/lane/session filters), which do not exist yet here
                    // — they are what this run has to inform. It reads the RAW page instead: a superset in
                    // content, still capped at GENRE_LEARN_PER_RUN, still WiFi-gated, still one `scope`
                    // launch, so the ceiling on requests and battery is unchanged; what differs is that
                    // some of the GENRE_LEARN_PER_RUN slots can go to candidates the filters below then drop.
                    val enrichNames = if (!keepLane) emptyList() else
                        (curArtists + next.flatMap { it.metadata?.artists.orEmpty() }.map { it.name })
                            .filter { it.isNotBlank() }
                            .distinct()
                            .take(GENRE_LEARN_PER_RUN)
                    if (enrichNames.isNotEmpty()) {
                        val enrichJob = scope.launch(Dispatchers.IO + SilentHandler) {
                            runCatching {
                                // Ronda 10 (dueño: probó 4 artistas seguidos en una sesión aislada — el
                                // 2do, 3er y 4to fallaron, cada vez peor). Causa: esta llamada de
                                // PAGINACIÓN tenía el MISMO bug que appendSeed (fila #309) — curArtists
                                // (el ancla que hay que MANTENER durante la continuación, para calcular
                                // currentLane más abajo) compartía lote con las candidatas de la página
                                // nueva. GenreCache.enrich() aborta el lote entero tras 3 fallos SEGUIDOS;
                                // bastaba una racha entre las candidatas para tumbarlo antes de que le
                                // tocara el turno al ancla, dejando currentLane en null y esa página SIN
                                // FILTRO alguno. Empeora con cada artista probado en la misma sesión: más
                                // nombres ya marcados en failedThisSession, más chance de que la racha de
                                // 3 fallos se dispare de nuevo antes de llegar al ancla. Se enriquece
                                // aparte primero, con su propio contador de fallos — igual que en
                                // appendSeed — para que esa racha nunca la deje sin resolver.
                                if (curArtists.isNotEmpty()) {
                                    iad1tya.echo.music.reco.GenreCache.enrich(
                                        this@MusicService, curArtists, onlyWifi = true,
                                    )
                                }
                                iad1tya.echo.music.reco.GenreCache.enrich(this@MusicService, enrichNames, onlyWifi = true)
                            }
                        }
                        val waited = withTimeoutOrNull(ENRICH_BEFORE_SCORE_MS) { enrichJob.join() } != null
                        Timber.tag(TAG).i(
                            "CTX_GENRE enrich-before-score (pagination): %d artists, completed=%b",
                            enrichNames.size, waited,
                        )
                    }
                    // The lane is the REAL genre of what's playing (iTunes genre per artist), not a single
                    // hardcoded style. ONE SharedPreferences read per continuation — never per candidate
                    // (battery), and none at all when the user turned "keep the style" off.
                    val genres = if (keepLane) {
                        runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService) }.getOrDefault(emptyMap())
                    } else {
                        emptyMap()
                    }
                    // Unknown genre -> null lane -> no enforcement at all. Owner 2026-12-18: the lane is the anchor's (anchorOf), so a
                    // first name («Christian Nodal») with the genre unknown leaves it unknown here too.
                    val laneAnchor = if (keepLane) iad1tya.echo.music.reco.GenreLane.anchorOf(genres, curArtist, curTitle, curAlbum) else null
                    val currentLane = laneAnchor?.lane
                    if (keepLane && currentLane == null) {
                        Timber.tag(TAG).i("CTX_SINK maybeLoadMoreQueuePages: currentLane unknown, no filter applied")
                    }
                    // Never auto-play something the user disliked (the song or a disliked artist).
                    if (!disliked.isEmpty) {
                        val blockedArtistNames = notRecommendedArtistNames(disliked)
                        next = next.filterNot { mi ->
                            disliked.songDisliked(mi.mediaId, mi.metadata?.title, mi.metadata?.artists?.firstOrNull()?.name) ||
                                (mi.metadata?.artists?.any {
                                    iad1tya.echo.music.dislike.DislikeMatch.artistBlocked(disliked.artists, blockedArtistNames, it.id, it.name)
                                } == true)
                        }
                    }
                    funnel.step("notDisliked", next.size)
                    // Keep the lane: if what's playing is clearly in a lane, prefer same-lane songs —
                    // but only enforce it when there are enough, so playback never dead-ends.
                    //
                    // Two DIFFERENT strictnesses, keyed on the lane's SIGNAL ORIGIN — never on its value:
                    //  - KEYWORD-derived CHRISTIAN reads the track's own text, so it needs no cache and an
                    //    unknown candidate is, in practice, secular -> keep the ORIGINAL strict "must match".
                    //  - Anything derived from GenreCache (INCLUDING a "Christian & Gospel" artist) must be soft:
                    //    the cache is only enriched with artists from YOUR library (HomeViewModel), so a new radio
                    //    artist is unknown BY CONSTRUCTION. Strictness there would drop every unknown candidate and
                    //    collapse autoplay onto library artists (repetitive, no discovery). So we only drop
                    //    candidates whose genre we KNOW and know to be different; unknown stays eligible.
                    if (currentLane != null) {
                        // Same lane + strictness as always (anchorOf computes both exactly as this block
                        // did); ronda 11 adds the style check for a Christian anchor — see GenreLane.keeps.
                        val anchor = laneAnchor ?: iad1tya.echo.music.reco.GenreLane.anchorOf(genres, curArtist, curTitle, curAlbum)
                        val inLane = next.filter { mi ->
                            iad1tya.echo.music.reco.GenreLane.keeps(
                                anchor,
                                genres,
                                mi.mediaMetadata.artist?.toString(),
                                mi.mediaMetadata.title?.toString(),
                                mi.mediaMetadata.albumTitle?.toString(),
                            )
                        }
                        if (inLane.size >= 2) next = inLane
                    }
                    funnel.step("lane", next.size)
                    // NO-REPEAT (Path A hard dedupe): the primary radio pagination NEVER deduped, so YouTube
                    // RD… continuations re-surfaced the seed & earlier songs → guaranteed repeats. Hard-drop
                    // anything already played/queued this session. If this empties the batch we append NOTHING
                    // (the guard below no-ops) and leave hasNextPage untouched, so the next transition pulls the
                    // next page; the STATE_ENDED net re-seeds if the pages ever run truly dry. Never a repeat.
                    // Ronda 10: also drops a candidate with the SAME TITLE+artist as something already
                    // heard (a different upload of the same song), not just an exact mediaId match.
                    // Ronda 10 (persistent): also drops anything the radio already served after THIS
                    // collection on a PAST listen — sessionPlayedIds alone is lost on a process restart;
                    // see [radioOriginContextId]'s own doc comment.
                    val playedBefore = if (pageOriginContextId != null) {
                        runCatching { database.radioContinuationPlayedIds(pageOriginContextId) }
                            .getOrDefault(emptyList()).toHashSet()
                    } else {
                        emptySet()
                    }
                    next = next.filterNot {
                        inSessionMemory(it.mediaId) || (styleGateQueue && inSessionKeys(it.noRepeatLookupKey())) ||
                            it.mediaId in playedBefore ||
                            // Owner 2026-10-06: a song known to be unavailable would only fail and skip.
                            iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(it.mediaId)
                    }
                    funnel.step("unheard", next.size)
                    // Fila 354 — exact style and language (see the capture above). Null = not applicable;
                    // empty = nothing in style on this page even after searching the style: append nothing, the
                    // next transition pulls the next page and the end-of-queue net re-seeds.
                    if (keepLane && styleGateQueue && next.isNotEmpty()) {
                        exactStyleFilter(
                            items = next,
                            anchor = styleAnchor,
                            collection = styleCollection,
                            site = "pagination",
                            minMatches = 2,
                            allowSearch = !shapedPage,
                            // These pages are strict (strictNoRepeat below is true whenever styleGateQueue is).
                            excludeHeard = true,
                            generation = pageGeneration,
                        )?.let { next = it }
                    }
                    funnel.step("style", next.size)
                    // Phase A #2 — route the steady-state continuation through orderedByTaste() too, so it is
                    // taste-ordered + artist-spaced (spacedByArtist) rather than raw YouTube order. We're inside
                    // withContext(Dispatchers.IO) so calling the suspend member is fine; it re-dedupes/dislike-
                    // filters (harmless after the manual filters above) and preserves the relatedness backbone.
                    // Automatic radio / album radio pages are the SMART queue: never a repeat (see orderedByTaste).
                    // A page of a list the user chose keeps the lenient behaviour. `queuedNow` was captured on
                    // the player thread before hopping to IO.
                    next = next.orderedByTaste(
                        strictNoRepeat = filterAutoNonMusic || styleGateQueue,
                        queued = queuedNow,
                        keepOrder = shapedPage,
                    )
                    funnel.step("ordered", next.size)
                    next
                }
                if (mediaItems.isNotEmpty() && player.playbackState != STATE_IDLE && queueGeneration != pageGeneration) {
                    // Diagnostic only — see the identical note on the playQueue()/appendSeed guards.
                    Timber.tag(TAG).i("QUEUE_RACE_GUARD maybeLoadMoreQueuePages aborted stale mine=%d now=%d", pageGeneration, queueGeneration)
                }
                // Owner 2026-12-08: anything another append queued or the user heard while this page was fetched.
                val freshIds = HashSet<String>()
                val freshKeys = HashSet<String>()
                val fresh = mediaItems.filter { item ->
                    val key = item.noRepeatLookupKey()
                    // A page of a list the user chose keeps every song of it: ids only (row 400).
                    !inSessionMemory(item.mediaId) && !(styleGateQueue && inSessionKeys(key)) &&
                        freshIds.add(item.mediaId) && (!styleGateQueue || key == null || freshKeys.add(key))
                }
                funnel.step("fresh", fresh.size)
                if (styleGateQueue) Timber.tag(TAG).i("QUEUE_FUNNEL site=pagination %s", funnel)
                // Row 1722 review: whether the page's songs were added at all, or the queue moved on while it was fetched.
                if (styleGateQueue) Timber.tag(TAG).i(
                    "QUEUE_FUNNEL_END appended=%d stale=%b",
                    if (player.playbackState != STATE_IDLE && fresh.isNotEmpty() && queueGeneration == pageGeneration) fresh.size else 0,
                    queueGeneration != pageGeneration,
                )
                if (player.playbackState != STATE_IDLE && fresh.isNotEmpty() && queueGeneration == pageGeneration) {
                    val mediaItems = fresh
                    player.addMediaItems(mediaItems)
                    sessionPlayedIds.addAll(mediaItems.mapNotNull { it.mediaId }) // NO-REPEAT: record what we appended
                    if (styleGateQueue) queueAddedIds.addAll(mediaItems.mapNotNull { it.mediaId })
                    sessionPlayedDedupKeys.addAll(mediaItems.mapNotNull { it.dedupKeyOrNull() })
                    sessionPlayedDedupKeys.addAll(mediaItems.mapNotNull { it.versionKeyOrNull() }) // Row 1220
                    // Row 1218: a smart radio page (strict, as orderedByTaste above) is the smart queue's; a list the user chose is not.
                    if (styleGateQueue) rememberSmartTail(mediaItems, keepOrder = shapedPage)
                    // Ronda 10 (persistent) — see [radioOriginContextId]'s own doc comment.
                    if (pageOriginContextId != null) {
                        val now = System.currentTimeMillis()
                        val rows = mediaItems.mapNotNull { it.mediaId }
                            .map { iad1tya.echo.music.db.entities.RadioContinuationPlayedEntity(pageOriginContextId, it, now) }
                        if (rows.isNotEmpty()) {
                            scope.launch(Dispatchers.IO + SilentHandler) {
                                recordPlayedSafely("RADIO_CONTINUATION") { database.insertRadioContinuationPlayed(rows) }
                            }
                        }
                    }
                    if (player.shuffleModeEnabled) {
                        val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                    }
                }
                // The genre-learning run that used to live HERE (fire-and-forget, after the items were
                // already queued) now runs above, BEFORE the snapshot that scores them — same
                // GENRE_LEARN_PER_RUN cap, same WiFi gate, same `scope` launch, so the ceiling on network
                // and battery is unchanged; it necessarily reads the RAW page rather than this final list
                // (see there). Enriching a batch after deciding its order is what made the smart queue
                // right one batch and wrong the next.
                //
                // Feeding it INDIVIDUAL artist names still matters (mediaMetadata.artist is a ", "-joined
                // byline): iTunes is queried with attribute=artistTerm, so "Bad Bunny, Chencho Corleone"
                // can only ever MISS — and a miss is cached forever, so we would permanently burn a
                // request per collab while never learning either artist. GenreCache is keyed by ONE
                // artist name, which is what the lane looks up.
            }
        }
    }

    /**
     * SponsorBlock: fetch skippable non-music segments for the track that just became current (YouTube ids
     * only; local songs have long content:// ids and are skipped). Stale responses are ignored inside the
     * manager. Extracted so the CROSSFADE SWAP path can call it too — with crossfade ON (the default) every
     * auto-advance skips onMediaItemTransition, so segments were only ever fetched for manually started
     * tracks and the feature looked dead despite being ON by default.
     */
    private fun applySponsorBlockFor(mediaId: String?) {
        if (sponsorBlockEnabled) {
            val sbVideoId = sponsorBlock.begin(mediaId)
            if (sbVideoId != null) {
                scope.launch(Dispatchers.IO) {
                    sponsorBlock.accept(
                        sbVideoId,
                        iad1tya.echo.music.playback.sponsorblock.SponsorBlockService.fetchSegments(sbVideoId),
                    )
                }
            }
        } else {
            sponsorBlock.clear()
        }
    }

    /**
     * Row 503: primes the continuation of a finished album / list one song before its end (see
     * [RadioQueueShaping.mayPrimeEarly]), so «siguiente» on the last song does not wait for the fetch and the style gate.
     * Called from the transition path (with its real reason) and from the crossfade swap (always a natural advance, and the
     * swap never fires onMediaItemTransition). Once per queue generation.
     */
    internal fun maybePrimeContinuationEarly(isAuto: Boolean) {
        if (autoLoadMoreHint &&
            player.playWhenReady &&
            !radioSeedInFlight &&
            earlyPrimedGeneration != queueGeneration &&
            !(disableLoadMoreWhenRepeatAllHint && player.repeatMode == REPEAT_MODE_ALL) &&
            RadioQueueShaping.mayPrimeEarly(
                isAuto = isAuto,
                shuffle = player.shuffleModeEnabled,
                repeatOff = player.repeatMode == Player.REPEAT_MODE_OFF,
                isCollection = iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size),
                hasNextPage = currentQueue.hasNextPage(),
                itemCount = player.mediaItemCount,
                nextIndex = player.nextMediaItemIndex,
            )
        ) {
            earlyPrimedGeneration = queueGeneration
            startRadioSeamlessly(earlyPrime = true)
        }
    }

    /**
     * Everything that must happen when a NEW track becomes current on a NATURAL auto-advance, shared by the
     * two advance paths: onMediaItemTransition (crossfade OFF / manual) and beginCrossfadeSwap (crossfade
     * ON — the DEFAULT, whose swap skips the transition callback entirely). Without this mirror, scrobbling,
     * Cast follow-along, SponsorBlock, upcoming-track prefetch, the REPEAT_ONE index guard and the speed
     * cache all silently stopped working in the app's default configuration.
     */
    internal fun applyAutoAdvanceSideEffects() {
        // Owner 2026-12-17: the same rule after a crossfade swap (it never fires onMediaItemTransition), once the swap is done.
        if (!onlyShowingMirror && !inListenRoom) scope.launch { skipNotRecommendedArtist() }
        // A soft video item belongs to the track the user was watching: once another track is current (or the
        // crossfade swap replaced the player) it is rebuilt as plain audio — the old exit, off the playing track.
        softVideoId?.let { soft ->
            if (softVideoPlayer !== player || player.currentMediaItem?.mediaId != soft) {
                hardRestoreSoftVideo("another track is current")
            }
        }
        previousMediaItemIndex = player.currentMediaItemIndex
        noteDownloadPlaying() // row 1715: the crossfade swap fires no onMediaItemTransition
        player.currentMediaItem?.let { rememberRecentRadioId(it.mediaId, it.dedupKeyOrNull()) }
        player.currentMediaItem?.let { if (it.mediaId.isNotBlank()) rememberHeardVersion(it.metadata) } // Row 1220
        resumeDeferredTasteReaction() // Row 1218
        scheduleNotRecommendedSweep()
        // The exact-style gate and the queue's quick-skip memory track "the song that really plays" from
        // onMediaItemTransition — which a crossfade swap (the DEFAULT) never fires, so after every auto-advance
        // they still pointed at the song BEFORE: the next skip was attributed to the wrong song and timed from
        // the wrong start. Idempotent on the transition path (same item → early return in the hook).
        player.currentMediaItem?.let { exactStyleOnTransition(it, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) }
        // Row 1676/1677 (fresh review): the same for what Aura learns of the songs he chains and of each output — with the crossfade
        // swap no transition arrives, so the song that ended is the one still remembered as playing. Same item → early return.
        if (!onlyShowingMirror) player.currentMediaItem?.let { item ->
            val endedId = listenLearning.current?.id
            learnListening(
                item,
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                allowed = !pauseListenHistoryHint && castConnectionHandler?.isCasting?.value != true &&
                    !(::listenTogetherManager.isInitialized && listenTogetherManager.isInRoom && !listenTogetherManager.isHost),
                appMovedOn = consecutivePlaybackErr > 0 || consecutiveNoMusicSkips > 0 || player.playerError != null ||
                    PlaybackOfflineSession.isActive ||
                    (endedId != null && (endedId in recentlyFailedSongs || endedId in dislikeHandledHere)) ||
                    endedId?.let { it in notRecommendedSkipped } == true,
            )
        }
        checkSleepTimerAfterSong()
        lastPlaybackSpeed = -1.0f
        // T21/980 (owner 2026-12-06 «cuando pongo otra canción cuesta que empiece»): a song still starting gets the next
        // songs' URLs and first seconds at its first READY instead, so they do not compete with its own start.
        preloadUpcomingItemsAfterReady(alreadyReady = player.playbackState == Player.STATE_READY)
        applySponsorBlockFor(player.currentMediaItem?.mediaId)

        scrobbleManager?.onSongStop()
        if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
            scrobbleManager?.onSongStart(player.currentMetadata, duration = player.duration)
            // onSongStart only sends "now playing" and RESETS the counters — it does not start the
            // play-time ticker; only onPlayerStateChanged(isPlaying=true) does, and that used to arrive
            // via EVENT_IS_PLAYING_CHANGED. On a crossfade swap the incoming player is ALREADY playing
            // before the service listener is attached, so that event never reaches us and the track was
            // never actually scrobbled (only "now playing" was sent). Start the ticker explicitly.
            if (player.isPlaying) {
                scrobbleManager?.onPlayerStateChanged(true, player.currentMetadata, player.duration)
            }
        }

        if (castConnectionHandler?.isCasting?.value == true &&
            castConnectionHandler?.isSyncingFromCast != true
        ) {
            player.currentMediaItem?.metadata?.let { metadata ->
                val navigated = castConnectionHandler?.navigateToMediaIfInQueue(metadata.id) ?: false
                if (!navigated) {
                    castConnectionHandler?.loadMedia(metadata)
                }
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        updateBitPerfectPlayback() // row 902
        // A rebuilt video→audio exit has finished the moment audio is audible again (soft exits log themselves).
        if (isPlaying) swapLogDone("video->audio", "rebuild")
        val autoConnected = isAndroidAutoControllerConnected()
        playbackKeepAlive.setAndroidAutoConnected(autoConnected)
        playbackKeepAlive.setPlaying(isPlaying)
        iad1tya.echo.music.utils.PowerTimeline.log(this, if (isPlaying) "play" else "pause", playing = isPlaying)
        if (isPlaying) {
            startPeriodicPersist()
            refreshListeningRoute(autoConnected) // row 1677: at playback start, never polled
            if ((getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true) {
                // Proven contributor to BT/AA cuts on HyperOS: saver throttles network → underruns.
                // Also pairs with ScreenOffCPUCheckKill when the OEM demotes the process.
                Timber.tag(TAG).w(
                    "POWER_SAVE_ON while playing — turn off battery saver to avoid Bluetooth/Android Auto cuts",
                )
            }
        } else {
            // Nothing is audible right now, so a deferred offload ENABLE can land for free — and this
            // is what makes it land at all for a listener who pauses instead of finishing the track.
            flushPendingOffloadEnable()
            // Stop the periodic wake-ups while paused/idle and save the position once so nothing is lost.
            periodicPersistJob?.cancel()
            periodicPersistJob = null
            if (persistentQueueHint) {
                // Same dirty split every other writer uses. This was the one UNGATED position write left:
                // pause right after a queue mutation and the position file described a timeline the queue
                // file did not have yet — and while PAUSED nothing else flushes for up to 30 s, so a kill
                // in that window restored onto the wrong song. Flushing here also lets the slow paused
                // loop skip an already-done save.
                if (queueDirty) {
                    queueDirty = false
                    runCatching { saveQueueToDisk() }
                } else {
                    scope.launch { runCatching { savePlaybackPositionToDisk() } }
                }
            }
        }
    }

    /**
     * Periodic podcast-progress + playback-position persistence, but ONLY while actually playing.
     * Replaces two always-on while(true) loops that woke the CPU every 5s/8s even when paused/idle.
     */
    /** Poll the playhead once a second and seek past any SponsorBlock segment it enters. Runs on the player
     *  (main) thread so player access is safe; only started while SponsorBlock is enabled. */
    private fun startSponsorBlockWatcher(): kotlinx.coroutines.Job = scope.launch(Dispatchers.Main) {
        while (isActive) {
            kotlinx.coroutines.delay(1000)
            if (!player.isPlaying) continue
            if (listenTogetherManager.isInRoom && !listenTogetherManager.isHost) continue
            val pos = player.currentPosition
            val target = sponsorBlock.skipTargetFor(pos) ?: continue
            val duration = player.duration
            val safeTarget = if (duration > 0) minOf(target, duration) else target
            // Row 1260: ids and numbers only (AGENTS.md rule 4).
            if (safeTarget > pos) Timber.tag(TAG).i("SPONSORBLOCK_SKIP id=%s fromMs=%d toMs=%d xfade=%d", player.currentMediaItem?.mediaId, pos, safeTarget, if (isCrossfading) 1 else 0)
            if (safeTarget > pos) internalSeek { player.seekTo(safeTarget) } // row 1180: not a user seek
        }
    }

    /**
     * Reload the CURRENTLY-playing track forcing the Opus (WebM/Opus) audio format, continuing from the
     * current position. Mirrors the in-place reload used for an IP-version change: pin this track to Opus,
     * drop its cached URL and bypass any non-Opus cached bytes, then stop → seek(current) → prepare so the
     * ResolvingDataSource re-resolves it in Opus (the format-change container check is skipped while the
     * bypass flag is set, so no mid-stream throw). Runs on the player (Main) thread via [scope]. Local files
     * and direct-URL (podcast) media have a fixed container and are ignored.
     */
    fun refetchCurrentInOpus() {
        scope.launch {
            val mediaId = player.currentMediaItem?.mediaId ?: return@launch
            if (castConnectionHandler?.isCasting?.value == true) {
                Timber.tag(TAG).d("refetchCurrentInOpus: casting, ignoring (a local reload would not affect the cast stream)")
                return@launch
            }
            if (mediaId.isLocalMediaId() ||
                mediaId.startsWith("http://", ignoreCase = true) ||
                mediaId.startsWith("https://", ignoreCase = true)
            ) {
                Timber.tag(TAG).d("refetchCurrentInOpus: $mediaId is local/direct-URL, ignoring")
                return@launch
            }

            val currentPosition = player.currentPosition
            val currentIndex = player.currentMediaItemIndex
            val wasPlaying = player.isPlaying

            forceOpusForMediaId = mediaId
            bypassCacheForQualityChange.add(mediaId)
            songUrlCache.remove(mediaId)

            player.stop()
            internalSeek { player.seekTo(currentIndex, currentPosition) } // row 1180: not a user seek
            player.prepare()
            if (wasPlaying) player.play()

            Timber.tag(TAG).i("refetchCurrentInOpus: reloading $mediaId in Opus at ${currentPosition}ms")
        }
    }

    /**
     * Set whenever the timeline actually changes, cleared by the periodic saver (#55). Starts true so the
     * first tick always persists.
     *
     * A DIRTY FLAG, not a shape hash. The obvious "count:index:currentId" signature silently misses a
     * drag-REORDER of upcoming tracks below the current index (`player.moveMediaItem`) — count, index and
     * current id are all unchanged — as well as remove-one-then-add-one and any in-place replacement. Those
     * are exactly the edits a user makes while PAUSED, which is the case the un-gated 30s save exists to
     * protect: reorder the queue, screen off, MIUI reaps the service, order lost. media3 fires
     * onTimelineChanged for every one of them.
     */
    @Volatile private var queueDirty = true

    /**
     * True while there is an ORDER-RELEVANT change the shuffle order has not absorbed yet (an append, a
     * toggle, the DB seed landing, a user queue edit). The per-boundary re-apply in beginCrossfadeSwap
     * consumes it; when it is false the re-apply is SKIPPED — re-scoring and re-sorting the whole queue on
     * the Main thread at every song boundary, then re-broadcasting the order to Android Auto over Binder,
     * was the per-boundary burst car users heard as micro-stutters. Starts true so the first apply runs.
     */
    @Volatile internal var shuffleOrderStale = true

    /**
     * True only while WE are inside player.setShuffleOrder. media3 dispatches onTimelineChanged
     * SYNCHRONOUSLY on this same (Main) thread, so this plain flag is race-free. It stops our own
     * order re-applies from (a) marking the queue dirty — PersistQueue stores items in TIMELINE order,
     * so those full saves rewrote identical bytes, pure Main-thread churn + flash wear per boundary —
     * and (b) marking the shuffle order stale, which would make every re-apply schedule the next one.
     *
     * CONTRACT: the synchronous dispatch holds ONLY when setShuffleOrder is called OUTSIDE a media3
     * listener callback — from inside a ListenerSet flush the self-event is DEFERRED past this window.
     * That is why every beginShuffleSession call that originates in a listener callback is POSTED
     * (scope.launch) instead of called inline.
     */
    private var applyingShuffleOrder = false

    /**
     * True only while playQueue is programmatically clearing shuffle for a NEW queue, so
     * onShuffleModeEnabledChanged can tell that reset apart from a real user toggle and skip
     * persisting it. Without this the app's own reset overwrote ShuffleModeKey with false and
     * "remember shuffle and repeat" could never survive an app restart.
     *
     * Written and read on the player/main thread only; @Volatile is belt-and-braces.
     */
    @Volatile private var suppressShuffleModePersist = false

    /** [iad1tya.echo.music.utils.MemoryReport]: false once the high-heap line was written, until the heap goes back down. */
    private var memoryWarnArmed = true

    /** elapsedRealtime of the last periodic MEM line; null until the first one (row 949). */
    private var memoryTickAtMs: Long? = null

    /** Main thread (the playback tick). Sizes and counts only (AGENTS.md rule 4). */
    @Suppress("UNUSED_PARAMETER") // row 949: due on elapsed time now; the tick restarts on every pause or rebuffer
    private fun reportMemory(tick: Int) {
        val runtime = Runtime.getRuntime()
        val used = runtime.totalMemory() - runtime.freeMemory()
        val max = runtime.maxMemory()
        val percent = iad1tya.echo.music.utils.MemoryReport.percent(used, max)
        val warn = iad1tya.echo.music.utils.MemoryReport.crossesWarn(percent, memoryWarnArmed)
        if (warn) memoryWarnArmed = false
        else if (iad1tya.echo.music.utils.MemoryReport.rearms(percent)) memoryWarnArmed = true
        val now = android.os.SystemClock.elapsedRealtime()
        if (!warn && !iad1tya.echo.music.utils.MemoryReport.tickDue(now, memoryTickAtMs)) return
        memoryTickAtMs = now
        writeMemoryLine(if (warn) "high" else "tick", warn)
    }

    /** Main thread: the playback tick, and the crossfade swap and cleanup (row 949). Sizes and counts only (AGENTS.md rule 4). */
    internal fun writeMemoryLine(event: String, warn: Boolean = false) {
        val runtime = Runtime.getRuntime()
        val live = listOfNotNull(player, secondaryPlayer, fadingPlayer, instantVideoPlayer)
        val controllers = runCatching {
            if (!::mediaSession.isInitialized) emptyList()
            else iad1tya.echo.music.utils.MemoryReport.controllerCounts(mediaSession.connectedControllers.map { it.packageName }, packageName)
        }.getOrDefault(emptyList())
        val line = iad1tya.echo.music.utils.MemoryReport.line(
            event = event,
            usedBytes = runtime.totalMemory() - runtime.freeMemory(),
            maxBytes = runtime.maxMemory(),
            nativeBytes = android.os.Debug.getNativeHeapAllocatedSize(),
            threads = java.io.File("/proc/self/task").list()?.size ?: -1,
            counts = listOf(
                "players" to playerEqProcessors.size,
                "queue" to player.mediaItemCount,
                "urlCache" to songUrlCache.size,
                "loudness" to loudnessHintCache.size,
                "coilMB" to ((imageLoader.memoryCache?.size ?: 0L) / (1024L * 1024L)).toInt(),
                "live" to live.size,
                "bufS" to live.sumOf { p -> runCatching { p.totalBufferedDuration }.getOrDefault(0L) } / 1000L,
                "xf" to if (isCrossfading) 1 else 0,
                "shufflePlayed" to shufflePlayedIds.size,
                "noRepeat" to sessionPlayedIds.size,
                "act" to iad1tya.echo.music.utils.MemoryReport.activityCounts(),
            ) + controllers,
        )
        iad1tya.echo.music.utils.MemoryReport.lastLine = line
        if (warn) Timber.tag(TAG).w("%s", line) else Timber.tag(TAG).i("%s", line)
    }

    private fun startPeriodicPersist() {
        if (periodicPersistJob?.isActive == true) return
        periodicPersistJob = scope.launch {
            var tick = 0
            while (true) {
                kotlinx.coroutines.delay(5000)
                tick++
                // Battery timeline (audit 2026-10-20): one INFO line per [PowerTimeline.TICK_MS] of playback, piggybacking on
                // this existing 5 s tick (no loop of its own) — battery %, CPU spent since the previous line, network kind.
                if (tick % (iad1tya.echo.music.utils.PowerTimeline.TICK_MS / 5000L).toInt() == 0) {
                    iad1tya.echo.music.utils.PowerTimeline.log(this@MusicService, "tick", playing = true)
                }
                // OOM on 2.0.69-beta38 after 83 min of playback: the heap's growth in the shared log, on this same tick.
                runCatching { reportMemory(tick) }
                val podcast = withContext(Dispatchers.Main) {
                    if (!player.isPlaying) return@withContext null
                    val id = player.currentMediaItem?.mediaId
                    if (id != null && id.startsWith("http", ignoreCase = true) && player.duration > 0)
                        Triple(id, player.currentPosition, player.duration) else null
                }
                podcast?.let { (id, pos, dur) -> runCatching { podcastProgressStore.save(id, pos, dur) } }
                // Persist queue position every other tick (~10s) so a mid-song kill resumes in place.
                // Row 1284: the ONE 10 s checkpoint (a second, service-long loop in onCreate wrote the same position too).
                // POSITION only on a clean queue — not saveQueueToDisk(), which serializes THREE full object graphs.
                // COHERENCE guard: while queueDirty, the queue FILE still describes the OLD timeline — writing a
                // position/index measured against the NEW one would desync the pair, and a process kill in that window
                // restored the wrong song. So a dirty queue takes the full save here (clearing the flag); clean queues take
                // the cheap position-only write. Net cost: one full save per real mutation, not six/minute.
                if (tick % 2 == 0 && persistentQueueHint) {
                    val ok = withContext(Dispatchers.Main) { player.isPlaying && player.mediaItemCount > 0 }
                    if (!ok) continue
                    if (queueDirty) {
                        queueDirty = false
                        saveQueueToDisk()
                    } else if (offlineQueueSwap != null && offlineSwapWriteFailed.get()) {
                        // Review of row 953: a failed originals write is retried here, not only at the next queue change
                        // (offline that can take long, and a kill before then lost the switch). Costs nothing unless one failed.
                        saveQueueToDisk()
                    } else {
                        runCatching { savePlaybackPositionToDisk() }
                        if (offlineSwapPersistDirty) saveOfflineSwapToDisk()
                    }
                }
            }
        }
    }

    override fun onPlaybackStateChanged(
        @Player.State playbackState: Int,
    ) {
        updateBitPerfectPlayback() // row 902
        // #27: do NOT clear awaitingFirstUserPlay here — the restored queue reaches STATE_READY while PAUSED,
        // so clearing on any non-IDLE state would drop the veto during the restore itself. It is cleared only
        // on genuine engagement (real playback via EVENT_IS_PLAYING_CHANGED, a genuine playQueue/widget play,
        // or the app coming to the foreground).
        if (playbackState != Player.STATE_IDLE) mirrorUnprepared = false
        noteDownloadPlaying() // row 1715: stopped or ended lets held like downloads go
        if (playbackState == Player.STATE_IDLE) {
            currentSongWasReady = false
            readyFollowsSeekInSong = false
        }
        // Review C1: the play-when-ready guard in onPlayWhenReadyChanged never sees a player that was ENDED (or IDLE) with
        // play-when-ready still true and is moved by a seek or a radio append: it starts to sound with no transition. Caught here.
        if (!remoteRedirectBypass && !inListenRoom &&
            iad1tya.echo.music.devicesync.RemotePlayback.blocksSoundingNow(player.playWhenReady, playbackState)
        ) {
            Timber.tag(TAG).i("START_CAUSE=blocked_remote_mode_state state=%d", playbackState)
            player.pause()
        }

        updateOfflineStallWatchdog()

        if (playbackState == Player.STATE_ENDED) {
            val repeatMode = player.repeatMode  // live value; avoids a blocking disk read on the player thread
            if (repeatMode == REPEAT_MODE_ALL && player.mediaItemCount > 0) {
                appRepeatAllWrapPending = true // row 1675 review: the app's own wrap, not a replay
                player.seekTo(0, 0)
                player.prepare()
                player.play()
            } else if (
                player.mediaItemCount > 0 &&
                !player.hasNextMediaItem()
            ) {
                // Predictive infinite playback — the AUTHORITATIVE net. onMediaItemTransition (B3) pre-seeds a
                // radio as a head-start, but it does NOT fire when the LAST track actually FINISHES (the player
                // goes straight to STATE_ENDED with no transition), and it can miss (paused / manual seek to the
                // last track / empty seed). We trust the PLAYER via !hasNextMediaItem() — which is shuffle- AND
                // repeat-aware (true only when there's genuinely nothing more to play), unlike a raw timeline
                // index which is WRONG under shuffle — NOT currentQueue.hasNextPage() which can lie/go stale and
                // dead-end the music. We ALWAYS arm resumeAfterSeed here (even if a B3 seed
                // is already in flight): that way an in-flight head-start seed that lands AFTER the hard stop will
                // resume instead of leaving the player stopped. Only kick a NEW seed when one isn't already
                // running. ALWAYS on — never gated by the AutoLoadMore toggle — so the music never just stops at
                // the end of any queue (the user's explicit requirement).
                resumeAfterSeed = true
                if (!radioSeedInFlight) {
                    startRadioSeamlessly()
                } else {
                    // A head-start (B3) seed is ALREADY running; don't launch a second one (radioSeedInFlight
                    // guard against duplicate/looping seeds). But if that in-flight seed settles having appended
                    // NOTHING, its finally clears radioSeedInFlight + resumeAfterSeed and the player would
                    // dead-end here (stopped, no next item). Arm the idempotent watchdog to re-evaluate once the
                    // seed settles.
                    armRadioResumeWatchdog()
                }
            }
        }

        
        if (persistentQueueHint && !isSilenceSkipping) {
            // Full triple-graph serialization ONLY when the queue content actually changed (queueDirty =
            // any timeline mutation). Plain state flips (BUFFERING→READY fires ≥1× per song) re-wrote the
            // ENTIRE queue to flash each time — on big radio queues that was megabytes per song of pure
            // wear. The position file carries index/position/state, so restore loses nothing.
            if (queueDirty) {
                queueDirty = false
                saveQueueToDisk()
            } else {
                runCatching { savePlaybackPositionToDisk() }
            }
        }

        if (playbackState == Player.STATE_READY) {
            // First real playback -> safe to bring up Cast now (service is foregrounded). No-op after once.
            initializeCast()
            consecutivePlaybackErr = 0
            retryCount = 0
            waitingForNetworkConnection.value = false
            pausedByNetwork = false
            retryJob?.cancel()
            deadEndRecheckJob?.cancel()
            // Playback (re)started with something to play → the dead-end watchdog is moot; drop it so a stale
            // timer can never fire a redundant re-seed later.
            radioResumeWatchdogJob?.cancel()


            player.currentMediaItem?.mediaId?.let { mediaId ->
                resetRetryCount(mediaId)
                Timber.tag(TAG).d("Playback successful for $mediaId, reset retry count")
            }
            staleRejectionRetryId = null
            maybeEndOfflineSessionOnReady()
            scheduleCrossfade()
            // T21 (row 983, part 2): the speculative video resolve that waited for this song to start.
            videoCoordinator.onCurrentTrackReady()
            // T21/980: the next songs' preload that waited for this song to start.
            preloadAwaitsReadyId?.let { waiting ->
                preloadAwaitsReadyId = null
                if (player.currentMediaItem?.mediaId == waiting) preloadUpcomingItems()
            }
            if (tasteWarmAwaitsReady) { // row 1718
                tasteWarmAwaitsReady = false
                scope.launch { runCatching { tasteProfile() } }
            }
            // T21 (row 983, part 6): once per song the user started, how long it took to sound. Ids only (AGENTS.md rule 4).
            startReadyPending?.let { (id, atMs) ->
                startReadyPending = null
                if (player.playWhenReady && player.currentMediaItem?.mediaId == id) {
                    Timber.tag(TAG).i(
                        "START_READY id=%s ms=%d",
                        iad1tya.echo.music.utils.LogRedaction.forLog(id),
                        android.os.SystemClock.elapsedRealtime() - atMs,
                    )
                    logStartState(id, "start") // row 1451
                }
            }
            // Row 1455: the same line for a song reached by itself that was not READY when it became the current one.
            autoStartStatePending?.let { id ->
                autoStartStatePending = null
                if (player.playWhenReady && player.currentMediaItem?.mediaId == id) logStartState(id, "auto")
            }
        }

        if (_videoMode.value && !_videoUrl.value.isNullOrEmpty()) {
            when (playbackState) {
                // BUFFERING is a healthy rebuffer — do not arm stuck recovery (see maybeRecoverStuckVideo).
                Player.STATE_IDLE -> videoCoordinator.scheduleVideoStuckRecoveryCheck()
                Player.STATE_READY, Player.STATE_BUFFERING -> videoCoordinator.videoStuckRecoveryJob?.cancel()
            }
            if (playbackState == Player.STATE_READY && player.bufferedPosition >= 8_000L) {
                runCatching { flushAllPendingSongDownloads(this) }
            }
        }

        if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
            scrobbleManager?.onSongStop()
        }
    }

    /** An audio→video swap has finished when the first video frame is on screen. */
    override fun onRenderedFirstFrame() {
        swapLogDone("audio->video", swapLogPathValue)
    }

    /**
     * Pauses when [iad1tya.echo.music.license.LicenseManager.playbackBlocked]; true when it refused. The local answer can be
     * stale (a subscriber who only used Android Auto for days has no fresh verification), so the license is checked once more
     * online, the way the screen's gate does it: playback resumes if it is valid, and only otherwise the user is told why.
     */
    /**
     * Audit phase 1 (2026-12-17): while casting, Play/Pause from outside the app (notification, lock screen, headset, car,
     * watch, widget) drives the TV like the in-app button does (PlayerConnection). The local player only mirrors the TV and
     * onPlayWhenReadyChanged pauses it again, so without this the press did nothing. Returns false when not casting.
     */
    internal fun toggleCastPlaybackIfCasting(): Boolean {
        val cast = castConnectionHandler ?: return false
        if (cast.isCasting.value != true) return false
        val action = when {
            cast.castIsPlaying.value -> { cast.pause(); "pause" }
            iad1tya.echo.music.license.LicenseManager.playbackBlocked(this) -> {
                runCatching { Toast.makeText(this, R.string.license_playback_blocked, Toast.LENGTH_LONG).show() }
                "blocked_license"
            }
            else -> { cast.play(); "play" }
        }
        Timber.tag(TAG).i("START_CAUSE=external_cast_%s", action)
        return true
    }

    private fun refuseUnlicensedPlayback(): Boolean {
        if (!iad1tya.echo.music.license.LicenseManager.playbackBlocked(this)) return false
        Timber.tag(TAG).i("START_CAUSE=blocked_license")
        player.pause()
        if (licenseRecheckInFlight) return true
        licenseRecheckInFlight = true
        scope.launch {
            try {
                runCatching { iad1tya.echo.music.license.LicenseManager.evaluate(this@MusicService) }
                if (iad1tya.echo.music.license.LicenseManager.playbackBlocked(this@MusicService)) {
                    android.widget.Toast.makeText(this@MusicService, R.string.license_playback_blocked, android.widget.Toast.LENGTH_LONG).show()
                } else {
                    Timber.tag(TAG).i("LICENSE_RECHECK ok, resuming")
                    player.play()
                }
            } finally {
                licenseRecheckInFlight = false
            }
        }
        return true
    }

    /** Main-thread only (set and cleared on [scope]'s Main dispatcher): one online recheck at a time. */
    private var licenseRecheckInFlight = false

    /**
     * Row 1715: tells the downloads which song is current (none once playback stopped or ended; a pause keeps it, owner:
     * «descargar al acabar la canción»), and lets the like downloads held while their song played go once another one is
     * current. Also called by [applyAutoAdvanceSideEffects], the crossfade swap's only hook. Player thread; a field write and a map check.
     */
    private fun noteDownloadPlaying() {
        // IDLE is not a stop: an error's recovery, an IP change or an Opus refetch pass through it with the same song on.
        downloadUtil.playingNowId = if (player.playbackState == Player.STATE_ENDED) null else player.currentMediaItem?.mediaId
        downloadUtil.releaseHeldLikeDownloads()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        updateBitPerfectPlayback() // row 902
        // Registry row 473: the other half of the pause trace (PLAY_TOGGLE in PlayerConnection says the tap arrived;
        // this says what the player did with it and whether something else flipped it back). reason: 1 user,
        // 2 focus loss, 3 noisy, 4 remote, 5 end of item, 6 suppressed too long. Ints and booleans only.
        Timber.tag(TAG).i(
            "PLAY_WHEN_READY -> %b reason=%d ownFocusPause=%b ownStopPause=%b",
            playWhenReady, reason, expectingOwnFocusPause, expectingOwnStopPause,
        )
        noteDownloadPlaying() // row 1715
        if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
            player.pause()
            return
        }
        // Owner 2026-12-01: once the trial is over nothing plays — the notification, Bluetooth, Android Auto and the widgets
        // reached this player without the screen's license gate. Local check, no network (LicenseManager.playbackBlocked).
        if (playWhenReady && refuseUnlicensedPlayback()) return
        // Owner 2026-12-17: Play on a song by an artist in «No recomendar» moves on (or pauses) and says why.
        if (playWhenReady && !onlyShowingMirror && !inListenRoom) scope.launch { skipNotRecommendedArtist() }
        // While another of the user's devices is controlled from here, this player only holds its mirror: like the cast guard
        // above, nothing may start it locally unless the device-sync engine granted it (take-over, an order from that device).
        if (playWhenReady && !remoteRedirectBypass && !inListenRoom && iad1tya.echo.music.devicesync.RemotePlayback.blocksLocalStartNow()) {
            Timber.tag(TAG).i("START_CAUSE=blocked_remote_mode reason=%d", reason)
            player.pause()
            return
        }
        if (playWhenReady && mirrorUnprepared && player.playbackState == Player.STATE_IDLE) player.prepare()
        scheduleSoftVideoRestoreOnPause(playWhenReady)

        // Tell OUR error-pause (stopOnError set expectingOwnStopPause right before pausing) apart from a real
        // user/external pause. A pause we did NOT initiate clears pausedByNetwork, so it can never be
        // auto-resumed — this is what makes "a manual pause is never auto-resumed" actually hold. Any resume
        // invalidates a pending expectation so a later real pause can't be misattributed as ours.
        if (!playWhenReady) {
            // Computed BEFORE the own-pause flags below are consumed (registry 422).
            deliberatePause = DeliberatePausePolicy.isDeliberate(
                reason = reason,
                ownFocusPause = expectingOwnFocusPause,
                ownStopPause = expectingOwnStopPause,
                pausedByVolumeMute = isPausedByVolumeMute,
            )
            if (expectingOwnStopPause) {
                expectingOwnStopPause = false
            } else {
                pausedByNetwork = false
            }
            // Ronda 7: any pause we did NOT cause via handleAudioFocusChange's own player.pause()
            // invalidates the sticky "resume when focus returns" intent — same reasoning as
            // pausedByNetwork above. Without this, a manual pause left the flag from a stale, already-
            // resolved focus cycle sitting at true, ready to fire on a completely unrelated app's
            // later focus gain (see expectingOwnFocusPause's declaration for the full story).
            if (expectingOwnFocusPause) {
                expectingOwnFocusPause = false
            } else {
                wasPlayingBeforeAudioFocusLoss = false
            }
        } else {
            expectingOwnStopPause = false
            pausedByNoisy = false
            deliberatePause = false
            pausedByPlaybackFailure = false
            pausedByForegroundRefusal = false
        }

        if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
            if (playWhenReady) {
                isPausedByVolumeMute = false
                pausedByNoisy = false
            } else if (!isPausedByVolumeMute) {
                // Real user pause — never auto-resume on route reconnect.
                pausedByNoisy = false
                wasPlayingBeforeVolumeMute = false
            }
        }

        if (playWhenReady) {
            setupLoudnessEnhancer()
        }
        updateOfflineStallWatchdog()
    }

    override fun onEvents(
        player: Player,
        events: Player.Events,
    ) {
        if (events.containsAny(
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED
            )
        ) {
            scheduleCrossfade()
            val isBufferingOrReady =
                player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
            if (isBufferingOrReady && player.playWhenReady) {
                val focusGranted = requestAudioFocus()
                if (focusGranted) {
                    openAudioEffectSession()
                }
            } else {
                closeAudioEffectSession()
            }
        }
        if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
            currentMediaMetadata.value = player.currentMetadata
            // Re-arm the crossfade trigger here too. For streamed songs (YouTube) the duration is
            // frequently still C.TIME_UNSET at STATE_READY, so the first scheduleCrossfade() bailed and
            // never retried — which is why crossfade did NOTHING on any song. A timeline change is when
            // the real duration arrives; a position discontinuity (auto-advance / seek) changes how long
            // until the trigger. Both must re-schedule. scheduleCrossfade() is idempotent (cancel + reset).
            scheduleCrossfade()
        }

        
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            updateWidgetUI(player.isPlaying)
            if (player.isPlaying) {
                // #27: real audio is now playing → the user genuinely engaged (or an allowed control started
                // it). Drop the restore veto so all external controls work normally from here on. Cleared on
                // isPlaying (not on STATE_READY, which a cold restore reaches while PAUSED).
                awaitingFirstUserPlay = false
                startWidgetUpdates()
            } else {
                stopWidgetUpdates()
            }
            if (!player.isPlaying && !events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                scope.launch {
                    discordRpc?.close()
                }
            }
        }

        
        if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
            val mediaId = player.currentMetadata?.id
            if (mediaId != null) {
                scope.launch {
                    
                    database.song(mediaId).first()?.let { song ->
                        updateDiscordRPC(song)
                    }
                }
            }
        }

        
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
            scrobbleManager?.onPlayerStateChanged(player.isPlaying, player.currentMetadata, duration = player.duration)
        }

    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        shuffleOnNow = shuffleModeEnabled // Row 1689 (third fresh review)
        // Registry 849: a Listen Together guest never shuffles, whichever door turned it on (a synced device's order, the car's
        // «Aleatorio» item, a list's shuffle start): straight back off, posted out of this flush, with no lap started and nothing
        // saved as the user's choice. The back-off fires this callback again and does the rest.
        if (shuffleModeEnabled && ::listenTogetherManager.isInitialized && listenTogetherManager.shouldBlockPlaybackChanges()) {
            // Still a guest one message later: leaving the room in between gives the user's own back (the bridge), not this.
            scope.launch { if (listenTogetherManager.shouldBlockPlaybackChanges()) setShuffleForRoom(false) }
            return
        }
        updateNotification()
        if (shuffleModeEnabled) {
            // Every enable that reaches this callback is a USER activation (a toggle, a Shuffle button,
            // the car) EXCEPT the queue restore, which announces itself with suppressShuffleActivationReset.
            // Captured NOW (the flag's contract is synchronous dispatch), applied one message later:
            // this callback runs inside media3's ListenerSet flush, and applyShuffleOrder invoked from
            // inside a flush gets its self-onTimelineChanged DEFERRED past the applyingShuffleOrder
            // window, re-arming stale/dirty as if a real mutation happened. Posting exits the flush; the
            // queue file stores TIMELINE order, so nothing below observes the order's timing.
            val isUserActivation = !suppressShuffleActivationReset
            scope.launch { beginShuffleSession(isUserActivation = isUserActivation) }
        }


        // Persist the USER's choice only. A programmatic reset (playQueue clearing shuffle for a new
        // queue) must not overwrite it, or "remember shuffle" can never survive a restart.
        if (!suppressShuffleModePersist && dataStore.get(RememberShuffleAndRepeatKey, true)) {
            scope.launch {
                dataStore.edit { settings ->
                    settings[ShuffleModeKey] = shuffleModeEnabled
                }
            }
        }


        if (persistentQueueHint) {
            saveQueueToDisk()
        }
    }

    /**
     * Starts an anti-repeat shuffle session for the CURRENT queue: reset the in-memory played set, count
     * the current song, order the queue, then seed the persistent memory and re-order once it loads.
     *
     * Extracted from [onShuffleModeEnabledChanged] because that callback is NOT a reliable trigger.
     * media3 early-returns from `setShuffleModeEnabled` when the value is unchanged, so a queue RESTORED
     * with shuffle already on never fired it, and this whole session never started:
     *   1. boot sets player.shuffleModeEnabled from ShuffleModeKey while the player is still EMPTY, so
     *      this session bails on mediaItemCount == 0;
     *   2. playQueue's reset-to-false is deliberately skipped on a restore (`!isRestore`), so the flag
     *      stays true;
     *   3. the per-queue restore then assigns true again — the SAME value — and media3 stays silent.
     * The net effect was shuffle running with an EMPTY played set and media3's default random order: the
     * persistent memory was intact in the DB, and nobody ever read it, so already-heard songs came back
     * after every restart. Callers that change the flag get this via the callback; the restore path calls
     * it directly. Safe to call twice — it is idempotent for a given queue.
     *
     * [isUserActivation] carries the owner's rule: a finished list keeps its memory until HE turns shuffle
     * on again for it. Only a true user activation may reset the lap; a restore (the app re-installing its
     * own previous state) may not.
     */
    /**
     * Player/queue shuffle control: turn shuffle ON (starts a session via the media3 callback), or if
     * already ON force a fresh anti-repeat session + reshuffle. media3 ignores setShuffleModeEnabled(true)
     * when the flag is already true, so a second tap would otherwise be a no-op.
     */
    fun toggleShuffleOrReshuffle() {
        if (player.shuffleModeEnabled) {
            beginShuffleSession(isUserActivation = true)
        } else {
            player.shuffleModeEnabled = true
        }
    }

    /**
     * Registry 849: the Listen Together bridge holds shuffle off while this device is a guest and gives the user's own back
     * afterwards. Neither is his toggle: nothing is written to ShuffleModeKey, and giving it back does not reset a finished
     * list's lap. Main thread, outside a listener flush (the two flags' synchronous-dispatch contract).
     */
    fun setShuffleForRoom(enabled: Boolean) {
        if (player.shuffleModeEnabled == enabled) return
        suppressShuffleModePersist = true
        suppressShuffleActivationReset = true
        try {
            player.shuffleModeEnabled = enabled
        } finally {
            suppressShuffleModePersist = false
            suppressShuffleActivationReset = false
        }
    }

    /**
     * The Enhanced Shuffle context of the LIVE queue ("PL:<id>", "OL:<id>", "AP:liked"…), or null when
     * this queue has no persistent memory (raw radio, search results).
     *
     * Read-only mirror for the PLAYER's shuffle button. Owner request 2026-09-15: the no-repeat
     * algorithm must be startable from the full-screen player, with the same «continuar o empezar de
     * cero» choice the list screens offer — and that choice can only be offered by someone who knows
     * which context the queue belongs to.
     */
    val currentShuffleContextId: String?
        get() = shuffleContextId

    /**
     * Shuffle the LIVE queue the way a list screen's Shuffle button does.
     *
     * [resetMemory] `false` continues the current no-repeat lap (unplayed songs first, nothing repeats
     * until the context has cycled); `true` starts a fresh lap — this context's memory is wiped and the
     * order is a plain shuffle of everything.
     *
     * The wipe is asynchronous, so a fresh lap ALSO suppresses this activation's seed read
     * ([suppressEnhancedSeedOnce]): otherwise the read could still see the rows the DELETE is about to
     * remove and quietly re-apply the very order the user asked to abandon.
     */
    fun shuffleLiveQueue(resetMemory: Boolean) {
        if (resetMemory) {
            shuffleContextId?.let { ctx ->
                resetEnhancedContextMemory(ctx, listOfNotNull(player.currentMetadata?.id))
            }
            pendingSeedPlayedIds = emptySet()
            suppressEnhancedSeedOnce = true
        }
        toggleShuffleOrReshuffle()
    }

    private fun beginShuffleSession(isUserActivation: Boolean = true) {
            if (player.mediaItemCount == 0) return

            // B5: start a fresh anti-repeat session each time shuffle is enabled; the current song counts as played.
            shufflePlayedIds.clear()
            // A new session starts with no artist history; the opener re-seeds it below.
            recentShuffleArtists.clear()
            rememberShuffleArtist(player.currentMediaItem)
            player.currentMetadata?.id?.let { cur ->
                shufflePlayedIds.add(cur)
                // Enhanced Shuffle: persist the CURRENT song too. Both DB insert sites record the newly-
                // current item of a LATER transition/swap, so the song playing at enable time (song #1 of a
                // button-started shuffle) was never written — after a process kill it came back unmarked and
                // could replay within the same cycle.
                val enableCtx = shuffleContextId
                if (enhancedShuffleHint && enableCtx != null) {
                    val now = System.currentTimeMillis()
                    scope.launch(enhancedShuffleWriteDispatcher) {
                        recordPlayedSafely("ENHANCED_SHUFFLE") { database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(enableCtx, cur, now)) }
                    }
                }
            }

            applyPendingSeedPlayedIds()

            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            val currentIndex = player.currentMediaItemIndex
            val totalCount = player.mediaItemCount

            // Apply the order NOW (fallback = today's behaviour) so the player never blocks on the DB read.
            applyShuffleOrder(currentIndex, totalCount, shufflePlaylistFirst)

            // Enhanced Shuffle ("Aleatorio mejorado"): if this queue has a persistent context, SEED the
            // played-set from the on-disk memory (∩ current queue ids, + the current song) and RE-APPLY the
            // order once loaded, so re-enabling shuffle re-shuffles only the UNPLAYED remainder and never
            // repeats a song until the whole context has cycled. The DB read is async; if it hasn't finished
            // the fallback above already plays — we just refine the order when it lands.
            val ctx = shuffleContextId
            val skipSeed = suppressEnhancedSeedOnce
            suppressEnhancedSeedOnce = false
            if (enhancedShuffleHint && ctx != null && !skipSeed) {
                seedEnhancedShuffleFromDb(ctx, shufflePlaylistFirst, isUserActivation)
            }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        updateNotification()
        scope.launch {
            dataStore.edit { settings ->
                settings[RepeatModeKey] = repeatMode
            }
        }

        
        if (persistentQueueHint) {
            saveQueueToDisk()
        }
    }

    /** COVERAGE of the LIVE context, or [EnhancedShuffleCycle.COVERAGE_UNKNOWN] when it is not known. */
    private fun currentContextCoverage(): Int =
        EnhancedShuffleCycle.coverageOf(shuffleContextId, contextCoverageId, contextCoverageSize)

    /**
     * Take the screen's Continue seed (this list's memory ∪ lifetime plays) as an ORDERING preference:
     * those songs go after the never-heard ones — see [shuffleHeardBeforeIds] for why they must no longer
     * count as played in this lap (nor be written into the list's persistent memory). The list's own
     * memory still reaches [shufflePlayedIds] through [seedEnhancedShuffleFromDb], which every caller of
     * this function runs right after. Consumed once; Start over sends an empty set.
     */
    private fun applyPendingSeedPlayedIds() {
        val ids = pendingSeedPlayedIds
        pendingSeedPlayedIds = emptySet()
        if (!enhancedShuffleHint || ids.isEmpty()) return
        shuffleHeardBeforeIds.addAll(ids)
    }

    /**
     * Enhanced Shuffle: true when every id in the CURRENT timeline is already in [shufflePlayedIds] — i.e.
     * the unplayed pool is empty and continuing would only replay already-heard songs. Player-thread only,
     * O(queue size) with NO allocation (the ids are read through an accessor, not copied into a list — this
     * runs on every auto-advance with crossfade ON, on queues of thousands of items). Any missing/failed id
     * read is treated as "not exhausted" (never a false positive).
     */
    internal fun isEnhancedContextExhausted(): Boolean =
        EnhancedShuffleCycle.isCycleComplete(
            timelineSize = player.mediaItemCount,
            coverageSize = currentContextCoverage(),
            playedIds = shufflePlayedIds,
        ) { i -> runCatching { player.getMediaItemAt(i).mediaId }.getOrNull() }

    /**
     * Enhanced Shuffle: a context finished a full no-repeat lap (every song played).
     *
     * It does NOT wipe the memory any more — that is the owner's rule: "lo que ya se reprodujo de la lista
     * no se vuelva a repetir A MENOS QUE ya se haya finalizado la reproducción de esa lista **Y** el
     * usuario vuelva a activar el aleatorio". Two conditions, not one. Completion is only the FIRST; the
     * lap is reset when he turns shuffle on again for this list (see [seedEnhancedShuffleFromDb]). Until
     * then the memory stays, so returning to the list later still knows what he heard.
     *
     * What completion does do — unchanged — is hand the queue over to the infinite radio at the call sites,
     * so playback never stops and never loops the songs it just played.
     *
     * The marker itself is the memory: "finished" = the persistent played-set covers the whole list, which
     * is re-derived at re-activation time and therefore survives the process dying overnight for free. The
     * in-process set is advisory (trace + one cycle bump per completion).
     */
    internal fun markEnhancedContextCycleComplete(contextId: String) {
        val isNew = rememberCompletedContext(contextId)
        if (!isNew) return // already counted this lap in this process; the DB write is not idempotent (a counter)
        val now = System.currentTimeMillis()
        // Same single-lane writer as the per-song insert, so this can never be reordered against the
        // per-song rows launched before it.
        scope.launch(enhancedShuffleWriteDispatcher) {
            runCatching {
                database.insertEnhancedContextIgnore(EnhancedShuffleContextEntity(contextId = contextId, updatedAt = now))
                database.incrementEnhancedCycle(contextId, now)
            }
        }
    }

    /**
     * Enhanced Shuffle: THE ONLY place the persistent per-context memory is wiped. Reached exclusively from
     * [seedEnhancedShuffleFromDb] when both of the owner's conditions hold — the list is finished AND he
     * just re-activated shuffle on it — so a fresh lap begins with the count reset for THAT list only.
     *
     * The wipe and the re-insert of what the new lap has ALREADY heard are one unit of work on the
     * single-lane writer: split in two, a per-song insert launched in between would be deleted, and those
     * songs would come back as unplayed after a process death (a guaranteed repeat per restart).
     * [openerIds] is the new lap's in-memory set — the song that opened it plus anything played while the
     * DB read was in flight, whose own inserts were queued BEFORE this DELETE and are about to be erased.
     */
    private fun resetEnhancedContextMemory(contextId: String, openerIds: Collection<String>) {
        completedShuffleContexts.remove(contextId)
        val now = System.currentTimeMillis()
        val openers = openerIds.toList() // snapshot: the live set belongs to the player thread
        scope.launch(enhancedShuffleWriteDispatcher) {
            runCatching {
                database.clearEnhancedContext(contextId)
                database.insertEnhancedContextIgnore(EnhancedShuffleContextEntity(contextId = contextId, updatedAt = now))
                openers.forEach { id ->
                    database.insertEnhancedPlayed(EnhancedShufflePlayedEntity(contextId, id, now))
                }
            }
        }
    }

    /**
     * Enhanced Shuffle: SEED the in-memory B5 played-set from the PERSISTENT per-context memory (∩ current
     * queue ids, + the current song) and RE-APPLY the order once loaded — or, when the list turns out to be
     * FINISHED and this is a user re-activation, reset the lap instead. Shared by two callers:
     *  - beginShuffleSession — shuffle toggled ON for a queue with a context (the toggle, a Shuffle button,
     *    the car, or a restore — the restore passes isUserActivation = false);
     *  - playQueue — a queue STARTS while shuffle is ALREADY ON. The toggle callback never fires then
     *    (true→true is not a change), which used to leave the order blind to persisted plays: the UI
     *    (reading the DB) showed songs as played, yet the ORDER (reading this set) replayed them.
     * The DB read is async; the current order keeps playing and is refined when the seed lands.
     *
     * WHY the "is it finished?" question is answered HERE and not from a stored flag: the persistent set is
     * the ground truth, so the answer survives a process death with no schema change, and it stays correct
     * when the LIST changed since it finished — three songs added to a completed playlist make it unfinished
     * again, and those three are exactly what should play first. A stored "completed" flag could not know.
     */
    private fun seedEnhancedShuffleFromDb(ctx: String, shufflePlaylistFirst: Boolean, isUserActivation: Boolean) {
        scope.launch(Dispatchers.IO) {
            val persisted = runCatching { database.playedSongIdsForContext(ctx) }
                .getOrNull()?.toHashSet() ?: return@launch
            if (persisted.isEmpty()) return@launch
            withContext(Dispatchers.Main) {
                // Bail if the world moved on while we were reading (queue/shuffle/context changed).
                if (!player.shuffleModeEnabled || shuffleContextId != ctx || player.mediaItemCount == 0) {
                    return@withContext
                }
                val queueIds = (0 until player.mediaItemCount).map {
                    runCatching { player.getMediaItemAt(it).mediaId }.getOrNull()
                }
                // Condition (a): is this list genuinely finished? Judged against the CONTEXT (its coverage),
                // never against the live timeline alone — a queue the user trimmed down to songs he already
                // heard reads "all played" while the list still holds unheard ones (registry row 94(e)).
                val cycleComplete = EnhancedShuffleCycle.isCycleComplete(
                    timelineSize = queueIds.size,
                    coverageSize = currentContextCoverage(),
                    playedIds = persisted,
                ) { i -> queueIds[i] }
                if (EnhancedShuffleCycle.shouldResetForNewCycle(isUserActivation, cycleComplete)) {
                    // (a) AND (b): finished list + the user turning shuffle on again = the count resets, for
                    // THIS list only, and a fresh lap starts. shufflePlayedIds was already cleared by the
                    // caller (it holds the current song, plus anything played while this read was in
                    // flight), so it IS the new lap and the order below is a full re-shuffle.
                    player.currentMetadata?.id?.let { shufflePlayedIds.add(it) }
                    resetEnhancedContextMemory(ctx, shufflePlayedIds)
                    Timber.tag(TAG).i("NO_REPEAT cycle-reset ctx=%s size=%d (finished + re-activated)", ctx, queueIds.size)
                    applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
                    return@withContext
                }
                val seed = LinkedHashSet<String>()
                queueIds.forEach { id -> if (id != null && id in persisted) seed.add(id) }
                player.currentMetadata?.id?.let { seed.add(it) }
                // UNION, never clear: songs the user played/skipped DURING this async DB read were
                // already added to shufflePlayedIds by onMediaItemTransition on the Main thread. A
                // clear() here would drop them and let them repeat. Each caller has already reset the
                // set for its own session, so adding the persisted set is a pure union of "played
                // before" + "played during the read window".
                shufflePlayedIds.addAll(seed)
                applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
            }
        }
    }

    /**
     * ONE walk of the timeline feeding everything the shuffle order needs: the media ids (the
     * played/unplayed split), the cached taste score, and an INTERNED primary-artist key per index
     * ([ShuffleOrdering.ARTIST_UNKNOWN] when the item has no usable artist), plus how many DISTINCT
     * artists the queue holds so the caller can size the spacing window.
     *
     * Both branches of [applyShuffleOrder] used to walk the timeline for themselves — the "playlist
     * first" branch twice, once per played-check — and only the main one ever looked at artists at all.
     * Sharing a single walk pays for the artist keys the other branch never had.
     *
     * Reuses [shuffleTasteCache] / [shuffleArtistCache]: this runs on the Main thread on every re-apply
     * (a radio append, a toggle, a completed lap), and scoring thousands of items from scratch there was
     * a measured 20-60 ms stall. Artist names are trimmed + lowercased so a stray space cannot split one
     * artist in two and defeat the spacing.
     */
    internal class ShuffleItemKeys(
        val mediaIds: Array<String?>,
        val taste: DoubleArray,
        val artistKey: IntArray,
        val interned: Map<String, Int>,
        /** How many songs the QUEUE'S BUSIEST artist holds — the constraint that binds artist spacing. */
        val densestArtistCount: Int,
    ) {
        val distinctArtists: Int get() = interned.size
    }

    internal fun shuffleItemKeys(totalCount: Int, p: iad1tya.echo.music.reco.TasteProfile?): ShuffleItemKeys {
        val mediaIds = arrayOfNulls<String>(totalCount)
        val taste = DoubleArray(totalCount)
        val artistKey = IntArray(totalCount)
        val interned = HashMap<String, Int>()
        // Interned ids are handed out as 1..distinct, so an IntArray indexed by id counts them with no
        // per-item allocation (this loop walks thousands of items on the Main thread).
        val perArtistCount = IntArray(totalCount + 1)
        var densest = 0
        // ONE timeline read and ONE reusable Window for the whole walk. `player.getMediaItemAt(i)` is
        // literally `getCurrentTimeline().getWindow(i, sharedWindow).mediaItem`, so calling it per item
        // paid an application-thread check and a playbackInfo hop N times over — on the Main thread, on
        // every re-apply, and the queue only grows while the infinite radio appends. Same MediaItem
        // instances, same values; the walk just stops re-entering the player for each one. A null
        // timeline (player released mid-walk) degrades to today's null-item path, item by item.
        val timeline: Timeline? = runCatching { player.currentTimeline }.getOrNull()
        val timelineWindows = timeline?.windowCount ?: 0
        val window = Timeline.Window()
        for (i in 0 until totalCount) {
            val item = if (i < timelineWindows) {
                runCatching { timeline?.getWindow(i, window)?.mediaItem }.getOrNull()
            } else {
                null
            }
            val itemId = item?.mediaId
            mediaIds[i] = itemId
            // Two lookups, two lifetimes: the artist survives a taste-profile refresh, the score does not.
            val name = itemId?.let { shuffleArtistCache[it] } ?: run {
                val a = item?.metadata?.artists?.firstOrNull()?.name?.trim()?.lowercase().orEmpty()
                if (itemId != null) {
                    if (shuffleArtistCache.size > 20_000) shuffleArtistCache.clear()
                    shuffleArtistCache[itemId] = a
                }
                a
            }
            taste[i] = itemId?.let { shuffleTasteCache[it] } ?: run {
                val m = item?.metadata
                val t = if (p != null && m != null) p.scoreNames(m.artists.map { it.name }, m.title) else 0.0
                if (itemId != null) {
                    if (shuffleTasteCache.size > 20_000) shuffleTasteCache.clear()
                    shuffleTasteCache[itemId] = t
                }
                t
            }
            if (name.isEmpty()) {
                artistKey[i] = ShuffleOrdering.ARTIST_UNKNOWN
            } else {
                val id = interned.getOrPut(name) { interned.size + 1 }
                artistKey[i] = id
                val c = perArtistCount[id] + 1
                perArtistCount[id] = c
                if (c > densest) densest = c
            }
        }
        return ShuffleItemKeys(mediaIds, taste, artistKey, interned, densest)
    }

    /**
     * The artists heard just BEFORE this order, oldest first, translated into [keys]' interned ids.
     *
     * Lookup only — an artist that is not in the current queue cannot collide with anything in it, and
     * interning it here would inflate the distinct-artist count the spacing window is derived from.
     */
    private fun recentArtistSeed(keys: ShuffleItemKeys): IntArray =
        IntArray(recentShuffleArtists.size) { i ->
            keys.interned[recentShuffleArtists[i]] ?: ShuffleOrdering.ARTIST_UNKNOWN
        }

    /**
     * One INFO line per applied order describing the artist adjacency it actually produced, so
     * "me pone bastante seguido el mismo artista" stops being unfalsifiable. INFO because AppLogger only
     * PERSISTS >= INFO — at DEBUG the line would exist only in a debug build, i.e. exactly where the bug
     * does not happen. `gap1` > 0 on a queue with several artists is a real spacing failure; `gap1` > 0
     * with `artists=1` is a single-artist list, where spacing has nothing to work with.
     */
    private fun traceShuffleSpacing(
        branch: String,
        order: IntArray,
        keys: ShuffleItemKeys,
        window: Int,
        elapsedMs: Long,
    ) {
        runCatching {
            val adj = ShuffleOrdering.artistAdjacency(order, keys.artistKey)
            // `ms` is the whole re-apply (timeline walk + scoring + sort + spacing) on the MAIN thread.
            // Reported because "en Android Auto sigo teniendo micro cortes" needs a number: this cost
            // scales with the queue, and the infinite radio only ever grows it. Same INFO reasoning as
            // the rest of the line — AppLogger persists >= INFO, and the bug only happens in release.
            Timber.tag(TAG).i(
                "SHUFFLE_SPACING %s n=%d artists=%d window=%d head=%d headArtists=%d gap1=%d gap2=%d minGap=%d topArtist=%d ms=%d",
                branch,
                order.size,
                keys.distinctArtists,
                window,
                adj.measured,
                adj.distinct,
                adj.gap1,
                adj.gap2,
                adj.minGap,
                adj.topArtistCount,
                elapsedMs,
            )
        }
    }

    internal fun applyShuffleOrder(
        currentIndex: Int,
        totalCount: Int,
        shufflePlaylistFirst: Boolean
    ) {
        if (totalCount == 0) return
        val applyStartNs = System.nanoTime()

        // SCORE CACHE (thermal audit): with crossfade ON this whole function re-runs on EVERY
        // auto-advance, and scoring 5000 items (scoreNames + lowercase allocations each) cost 20-60 ms on
        // the Main thread per advance. Taste and primary artist are stable per mediaId for a given taste
        // profile — cache them and only the cheap random term is fresh per apply. Hoisted above the branch
        // because BOTH branches now need artist keys.
        val cachedProfile = cachedTaste
        if (shuffleScoreCacheProfile !== cachedProfile) {
            // Only the TASTE half depends on the profile — see the field declarations.
            shuffleTasteCache.clear()
            shuffleScoreCacheProfile = cachedProfile
        }
        val itemKeys = shuffleItemKeys(totalCount, cachedProfile)
        val artistWindow = ShuffleOrdering.artistWindowFor(
            distinctArtists = itemKeys.distinctArtists,
            totalItems = totalCount,
            densestArtistCount = itemKeys.densestArtistCount,
        )

        if (shufflePlaylistFirst && originalQueueSize > 0 && originalQueueSize < totalCount) {
            // "Playlist first" keeps original songs ahead of appended (radio) ones — but this branch used
            // to shuffle the originals UNIFORMLY, with no played-sink at all: after any append, played
            // originals were reordered back into the upcoming order while unplayed ones remained → the
            // no-repeat promise was absent under this setting. Same partition as B5: within the original
            // group, unplayed precede played; the appended group (fresh radio) sits between them.
            val playedSnapshot = HashSet(shufflePlayedIds)
            fun idxPlayed(i: Int): Boolean = itemKeys.mediaIds.getOrNull(i)?.let { it in playedSnapshot } == true

            val originalAll = (0 until originalQueueSize).filter { it != currentIndex }
            val originalUnplayed = originalAll.filterNot(::idxPlayed).toMutableList()
            val originalPlayed = originalAll.filter(::idxPlayed).toMutableList()
            // The APPENDED group needs the same played/unplayed split as the original one. It used to be
            // shuffled as one undifferentiated block, so once the playlist finished and the infinite radio
            // started appending, every radio track already heard was re-shuffled uniformly back among the
            // unheard ones on the next re-apply — and with crossfade ON that re-apply happens at EVERY song
            // boundary. The no-repeat promise silently stopped at the playlist's edge.
            val addedAll = (originalQueueSize until totalCount).filter { it != currentIndex }
            val addedUnplayed = addedAll.filterNot(::idxPlayed).toMutableList()
            val addedPlayed = addedAll.filter(::idxPlayed).toMutableList()

            originalUnplayed.shuffle()
            originalPlayed.shuffle()
            addedUnplayed.shuffle()
            addedPlayed.shuffle()
            // Never-heard originals before the ones heard some other time (see [shuffleHeardBeforeIds]);
            // stable sort, so each half stays shuffled; the spacing groups below keep the halves apart.
            val heardBefore = shuffleHeardBeforeIds
            if (heardBefore.isNotEmpty()) {
                originalUnplayed.sortBy { i -> if (itemKeys.mediaIds.getOrNull(i)?.let { it in heardBefore } == true) 1 else 0 }
            }

            val shuffledIndices = IntArray(totalCount)
            // Swap groups for the spacing pass below: the four partitions are ordered blocks that encode
            // both the "playlist first" intent and the no-repeat sink, so spacing may reorder WITHIN a
            // partition and must never move an entry across one. The current song gets a group of its own
            // (it is frozen at slot 0 anyway).
            val groupByIndex = IntArray(totalCount) { 4 }
            originalUnplayed.forEach { groupByIndex[it] = if (itemKeys.mediaIds.getOrNull(it)?.let { id -> id in heardBefore } == true) 5 else 0 }
            addedUnplayed.forEach { groupByIndex[it] = 1 }
            originalPlayed.forEach { groupByIndex[it] = 2 }
            addedPlayed.forEach { groupByIndex[it] = 3 }
            var pos = 0
            shuffledIndices[pos++] = currentIndex
            originalUnplayed.forEach { shuffledIndices[pos++] = it }
            addedUnplayed.forEach { shuffledIndices[pos++] = it }
            // Played entries last, playlist before radio — the same "playlist first" intent, applied to the
            // leftovers so a re-heard tail can never outrank something still unheard.
            originalPlayed.forEach { shuffledIndices[pos++] = it }
            addedPlayed.forEach { shuffledIndices[pos++] = it }
            // ARTIST SPACING — this branch had NONE. "Playlist first" shuffled each partition uniformly and
            // handed the result straight to media3, so with the setting ON the owner's "me pone bastante
            // seguido el mismo artista" was simply what uniform random looks like. Same best-effort pass the
            // main branch uses, with the current song frozen at slot 0 seeding the history.
            ShuffleOrdering.spaceArtists(
                order = shuffledIndices,
                artistKey = itemKeys.artistKey,
                groupKey = groupByIndex,
                window = artistWindow,
                startAt = 1,
                seedRecent = recentArtistSeed(itemKeys),
            )
            traceShuffleSpacing(
                "playlist-first", shuffledIndices, itemKeys, artistWindow,
                (System.nanoTime() - applyStartNs) / 1_000_000L,
            )
            applyingShuffleOrder = true
            try {
                player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
            } finally {
                applyingShuffleOrder = false
            }
            shuffleOrderStale = false
        } else {
            // Flat IntArray, not a MutableList<Int>: the list boxed an Integer per queue item and its
            // comparator boxed a Double per comparison — see ShuffleOrdering.sortIndicesByKeyDescending
            // for why the replacement produces the byte-identical order.
            val shuffledIndices = IntArray(totalCount) { it }
            // B5 anti-repeat: which queue items were already played this shuffle session? If EVERY item has
            // been played the pool is exhausted -> start a fresh cycle so shuffle keeps flowing.
            val playedSnapshot = HashSet(shufflePlayedIds)
            // !radioSeedInFlight: a radio seed is about to APPEND unplayed items — an "all played" reading
            // in that window is premature and the reset would un-sink the played tail right before fresh
            // songs land (the exhaustion handoffs deliberately keep the set intact through the handoff).
            if (playedSnapshot.isNotEmpty() && !radioSeedInFlight &&
                (0 until totalCount).all { i -> itemKeys.mediaIds[i]?.let { it in playedSnapshot } == true }
            ) {
                // IN-MEMORY reset — the "keep the music flowing" fallback, and ONLY when the handoff to the
                // infinite radio is not available for this context (continuation disabled, repeat on, no
                // context, feature off). Where the handoff IS available it must win, because clearing the
                // set here also erases the very evidence the handoff runs on: isEnhancedContextExhausted()
                // reads this set, so a reset now means the next auto-advance sees a "fresh" list and the
                // finished one silently starts another lap instead of continuing into the smart queue —
                // which is exactly what happened after a process death (the seed re-fills the set from disk,
                // this reset empties it again). Skipping the reset costs nothing audible: with every song
                // played the +1000 unplayed bonus applies to none of them, so the order below is the same
                // uniform shuffle either way — it just stays TRUTHFUL about the list being finished.
                // Never silence: media3 walks the whole shuffle order regardless of what this set says.
                val handoffAvailable = enhancedShuffleHint && autoLoadMoreHint &&
                    player.shuffleModeEnabled && shuffleContextId != null &&
                    player.repeatMode == Player.REPEAT_MODE_OFF &&
                    EnhancedShuffleCycle.coversContext(totalCount, currentContextCoverage())
                if (!handoffAvailable) {
                    shufflePlayedIds.clear()
                    player.currentMetadata?.id?.let { shufflePlayedIds.add(it) }
                    playedSnapshot.clear()
                }
                // Enhanced Shuffle: the whole context cycled → MARK it finished. It no longer wipes the
                // persistent memory: per the owner's rule the count resets only when he re-activates
                // shuffle on a finished list, so the memory has to outlive the completion (this was one of
                // ~five sites that used to reset it early). The COVERAGE gate stays and now reads the
                // context's own coverage instead of the radio seed pool: a user-trimmed timeline reading
                // "all played" is NOT proof the list cycled.
                shuffleContextId?.takeIf {
                    enhancedShuffleHint && EnhancedShuffleCycle.coversContext(totalCount, currentContextCoverage())
                }?.let { ctx -> markEnhancedContextCycleComplete(ctx) }
            }
            // Smart shuffle: nudge tracks you tend to like toward the front, but RANDOM MUST DOMINATE.
            // The old factor (taste * 0.5, taste up to ~1.7) put a favourite artist's songs 0.85 above a
            // uniform [0,1) draw — near PARITY with the entire random range — so on a big playlist that
            // artist's whole block sorted to the front and re-toggling shuffle recomputed the same bias:
            // the owner's exact "me bombardea el mismo artista / eso no tiene nada de aleatorio". Capped
            // taste contribution is now ±0.255 vs random's 1.0 (~4:1): a mild nudge, visibly shuffled.
            val rnd = java.util.Random()
            // Precompute each index's key ONCE (rnd inside the comparator would crash TimSort). A flat
            // DoubleArray, not a HashMap<Int, Double>: this runs on the Main thread at every song boundary
            // and the map boxed two objects per queue item — thousands of short-lived allocations per
            // advance, which is the same thermal budget the score cache exists to protect.
            val keys = DoubleArray(totalCount)
            // Swap groups for the spacing pass: 0 = not yet played, 1 = already played. GROUP MEMBERSHIP,
            // not the key threshold: a much-skipped artist's unplayed song can carry a NEGATIVE taste term
            // and land under 1000, so a `key >= 1000` test misread it as played — the scan then crossed
            // into real played territory and could lift an already-played song above the boundary (a repeat
            // before the cycle closed). The recorded membership can't be fooled by the key's value.
            val groupByIndex = IntArray(totalCount)
            val heardBefore = shuffleHeardBeforeIds
            for (i in 0 until totalCount) {
                val itemId = itemKeys.mediaIds[i]
                var key = itemKeys.taste[i].coerceIn(-1.7, 1.7) * 0.15 + rnd.nextDouble()
                // Anti-repeat: already-played songs sink BELOW all not-yet-played ones (big offset), so the
                // whole pool is exhausted before anything repeats. Within each group the smart order applies.
                val isUnplayed = itemId == null || itemId !in playedSnapshot
                // Not yet played in THIS lap but heard some other time (the screen's ✓): after the
                // never-heard ones, still ahead of the lap's played tail. See [shuffleHeardBeforeIds].
                val heardEarlier = isUnplayed && itemId != null && itemId in heardBefore
                if (isUnplayed) key += 1000.0
                if (isUnplayed && !heardEarlier) key += 500.0
                keys[i] = key
                // Three contiguous groups in the sorted order; spacing never swaps across them.
                groupByIndex[i] = when {
                    !isUnplayed -> 2
                    heardEarlier -> 1
                    else -> 0
                }
            }
            ShuffleOrdering.sortIndicesByKeyDescending(shuffledIndices, keys)

            // Anchor the CURRENT song at the front by ROTATION, not by swapping — see
            // ShuffleOrdering.anchorCurrentFirst for why a swap repeated songs at the end of every cycle.
            //
            // ORDER MATTERS: anchor FIRST, space SECOND. It used to be the other way round, and that was
            // the defect behind the owner's third report of "me ponía bastante seguido el mismo artista":
            // the rotation manufactures a brand-new `(current, next)` adjacency that the spacing pass — run
            // before it — had never seen. `order[1]` is literally the next song media3 will play, so the
            // single most audible adjacency in the whole order was the ONLY one nobody checked. Spacing now
            // runs on the final layout with slot 0 frozen (startAt = 1), so the current song constrains its
            // successor instead of being invisible to it.
            ShuffleOrdering.anchorCurrentFirst(shuffledIndices, currentIndex)
            // ARTIST SPACING (owner reports: "cuando va por un cantante solo de ese cantante me pone",
            // "me bombardea el mismo artista, eso no tiene nada de aleatorio", and now "a cada rato en modo
            // aleatorio me ponía bastante seguido el mismo artista"). See ShuffleOrdering.spaceArtists for
            // why it maximises the achieved gap instead of enforcing a fixed one, and why the previous
            // fixed-gap-of-2 version failed closed on dense pools. [recentArtistSeed] is the other half of
            // the fix: this whole function is rebuilt from scratch on every mutation (with crossfade ON,
            // about once per song), and each rebuild used to start with an EMPTY artist history.
            ShuffleOrdering.spaceArtists(
                order = shuffledIndices,
                artistKey = itemKeys.artistKey,
                groupKey = groupByIndex,
                window = artistWindow,
                startAt = 1,
                seedRecent = recentArtistSeed(itemKeys),
            )
            traceShuffleSpacing(
                "smart", shuffledIndices, itemKeys, artistWindow,
                (System.nanoTime() - applyStartNs) / 1_000_000L,
            )
            applyingShuffleOrder = true
            try {
                player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
            } finally {
                applyingShuffleOrder = false
            }
            shuffleOrderStale = false
        }
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        super.onPlaybackParametersChanged(playbackParameters)
        // Row 902: «Modo Fidelidad» keeps tempo and pitch at 1.0 whoever wrote them (dialog, media session);
        // inside a Listen Together room, which stays in time by nudging the speed, only the pitch. The reset
        // re-enters this callback once with the allowed values, which pass straight through.
        val inRoomNow = runCatching { listenTogetherManager.isInRoom }.getOrDefault(true)
        val fidelityTarget = iad1tya.echo.music.playback.audio.FidelityMode.allowedPlaybackParameters(
            fidelityModeHint,
            playbackParameters.speed,
            playbackParameters.pitch,
            inRoomNow,
        )
        if (fidelityTarget != null) {
            applyFidelityPlaybackParameters(fidelityTarget, inRoomNow)
            return
        }
        // Tempo/pitch is something the offload path can only deliver on a HAL that advertises
        // offloadVariableRateSupported=1; media3 otherwise swallows the AudioTrack failure and the
        // Tempo & pitch dialog becomes a placebo (full evidence in setOffloadEnabled). Re-publish
        // the offload request so the track selector re-evaluates it with the speed requirement this
        // value implies: offload is declined while a non-default tempo/pitch is set on a device that
        // cannot honour it — the decoder then emits PCM and media3's own Sonic does the stretch —
        // and offload comes back by itself as soon as the user returns to 1.0x, so the battery cost
        // lasts exactly as long as the feature is in use. This is the ONLY listener hook needed:
        // it fires for every writer of playbackParameters, not just the dialog.
        //
        // Guarded on audioOffloadHint because it is only meaningful while the app is actually asking
        // for offload. With the hint false the mode is already AUDIO_OFFLOAD_MODE_DISABLED and the
        // selector short-circuits before it ever reads the flag, and the settings collector above
        // rebuilds the full request — reading these same playback parameters — whenever the gate
        // flips. Re-applying here anyway would only cost a pointless track reselection.
        if (audioOffloadHint) {
            player.setOffloadEnabled(true)
            secondaryPlayer?.setOffloadEnabled(true)
        }
        if (playbackParameters.speed != lastPlaybackSpeed) {
            lastPlaybackSpeed = playbackParameters.speed
            discordUpdateJob?.cancel()

            
            discordUpdateJob = scope.launch {
                delay(1000)
                if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
                    currentSong.value?.let { song ->
                        updateDiscordRPC(song)
                    }
                }
            }
        }
    }

    
    // Error CLASSIFICATION (what kind of failure is this?) moved to PlaybackErrorClassifier —
    // pure predicates, pinned by PlaybackErrorClassifierTest. Here stays the ROUTING: which handler
    // runs, retry counts, cache purges.

    /**
     * One INFO line per onPlayerError branch, for the log the owner shares (AGENTS.md rule 4: the video id is allowed;
     * never titles, artists or URLs). `session`/`validated` say what the offline session saw at that moment.
     */
    private fun logErrorBranch(branch: String, mediaId: String?, error: PlaybackException) {
        Timber.tag(TAG).i(
            "ERR_BR=%s id=%s code=%d connected=%b session=%b validated=%b",
            branch,
            iad1tya.echo.music.utils.LogRedaction.forLog(mediaId),
            error.errorCode,
            isNetworkConnected.value,
            PlaybackOfflineSession.isActive,
            iad1tya.echo.music.utils.NetworkState.validated.value,
        )
    }

    override fun onPlayerError(error: PlaybackException) {
        super.onPlayerError(error)

        
        if (!playerInitialized.value) {
            Timber.tag(TAG).e(error, "Player error occurred but player not initialized")
            return
        }

        // Row 854: the current song failed, so the «Sin conexión» sign no longer says it goes on from what was loaded.
        offlineFromLoadedState.value = false
        // Registry 763: the user's play intent, read before any handling below can pause or re-prepare.
        val wasPlayWhenReady = player.playWhenReady
        val mediaId = player.currentMediaItem?.mediaId
        Timber.tag(TAG).w(error, "Player error occurred for ${iad1tya.echo.music.utils.LogRedaction.forLog(mediaId)}: errorCode=${error.errorCode}, message=${error.message}")
        reportException(error)

        // A soft video item (Song mode over a still-merged source) failing is an AUDIO failure: leave the soft state
        // first — video renderer back on, the item rebuilt as plain audio, which also re-prepares it. Otherwise the
        // tracked item would be classified as a VIDEO failure below, walk the video format ladder and could switch
        // video mode back on by itself. The next error (if any) takes the normal path, the soft flag is gone.
        if (softVideoId != null) {
            logErrorBranch("soft_video", mediaId, error)
            hardRestoreSoftVideo("player error while soft")
            return
        }

        // SESIÓN CADUCADA (registro del dueño, 2026-09-16): 36 canciones distintas seguidas muertas con
        // "Este contenido no está disponible" — un mensaje que culpa a la canción mientras la causa real
        // era su cookie de YouTube muerta. Estuvo así hasta que cerró sesión y volvió a entrar a mano.
        // Cuando el resolver ya ha visto la racha (vídeos DISTINTOS, no reintentos de uno), nombrar la
        // causa una vez convierte ese misterio en treinta segundos de arreglo.
        // (Not for a video item: a burst of non-catalog videos looks like a dead session to the tracker — the log of
        // 2026-10-19 — and «sign in again» would be a false alarm; those fall back to video mode instead.)
        if (player.currentMetadata?.isVideoSong != true &&
            iad1tya.echo.music.utils.YTPlayerUtils.identityRejections.consumeReLoginHint() &&
            // Row 805: with a screen showing, the notice carries «Volver a entrar» instead.
            !ActionNotices.post(ActionNotices.Kind.SESSION_EXPIRED)
        ) {
            runCatching {
                Toast.makeText(
                    this@MusicService,
                    getString(R.string.session_expired_sign_in_again),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

        // VIDEO MODE: if the failing item is the video track (e.g. its muxed URL expired / 403'd or decoder error),
        // drop the stale cached URL and fall back to AUDIO (exitVideoMode restores the normal source), so the
        // song keeps playing. Do not let video failures hit retry-limit/stopOnError.
        // (Pure classification in VideoModePlanning.isVideoFailure, characterization-locked.)
        // A refused link of the merged AUDIO half is an audio failure: it takes the normal refresh (and, past the
        // retry limit, the normal give-up) instead of walking video formats that were never the problem.
        // The refused link names its half (`mime`); only a refusal without a link (the resolver's own) falls back to
        // whether the audio client was refused moments ago.
        val audioHalfRefused = PlaybackErrorClassifier.isExpiredUrlError(error) &&
            PlaybackErrorClassifier.failedStreamMime(error).let { mime ->
                if (mime != null) mime.startsWith("audio", ignoreCase = true)
                else android.os.SystemClock.elapsedRealtime() - lastAudioRefusalAtMs < 3_000L
            }
        val isVideoFailure = !audioHalfRefused && (VideoModePlanning.isVideoFailure(
            mediaId = mediaId,
            videoModeOn = _videoMode.value,
            videoModeMediaId = videoModeMediaId,
            isTrackedVideoItem = mediaId != null && videoCoordinator.videoModeItems.containsKey(mediaId)
        ) ||
            // El eco del mismo fallo, ya con el estado de video limpiado. Ver [lastVideoFailureId].
            VideoFormatFallback.stillVideoFailure(
                mediaId = mediaId,
                lastVideoFailureId = lastVideoFailureId,
                lastVideoFailureAtMs = lastVideoFailureAtMs,
                nowMs = System.currentTimeMillis(),
            ))
        if (isVideoFailure) {
            if (mediaId != null) {
                lastVideoFailureId = mediaId
                lastVideoFailureAtMs = System.currentTimeMillis()
                videoUrlCache.remove(mediaId)
                videoCoordinator.newPipeMuxedVideoIds.remove(mediaId)
                resetRetryCount(mediaId)
                // ESCALERA DE FORMATOS antes que rendirse: el audio de esta canción está perfecto, lo
                // único roto es el contenedor del video, así que se prueba OTRO formato (otro itag →
                // InnerTube → muxed 22/18) mientras el audio sigue sonando. Solo cuando no queda ningún
                // peldaño se vuelve a audio — y ni siquiera entonces se salta la canción.
                if (videoCoordinator.retryVideoWithAnotherFormat(mediaId)) {
                    logErrorBranch("video_format_retry", mediaId, error)
                    return
                }
                // Owner 2026-10-20: the video failed because its merged AUDIO (the refused song audio) did, and no muxed
                // rung is left: going «back to audio» would only fail again. It is unplayable — one notice + skip.
                if (iad1tya.echo.music.playback.SongModeAvailability.isBlocked(mediaId)) {
                    logErrorBranch("video_unresolvable", mediaId, error)
                    silentVideoEntry = false
                    iad1tya.echo.music.utils.UnavailableSongs.recordFailure(mediaId)
                    handleUnresolvableSong(mediaId, null)
                    return
                }
            }
            logErrorBranch("video_to_audio", mediaId, error)
            exitVideoMode()
            Toast.makeText(this, getString(R.string.video_unavailable_back_to_audio), Toast.LENGTH_SHORT).show()
            return
        }

        
        // An offline REFUSAL of the resolver is handled before the retry limit: nothing is wrong with the song or its
        // bytes, so it is never counted as a failure of the song.
        val offlineRejection = PlaybackErrorClassifier.offlineRejectionKind(error)
        if (offlineRejection != null) {
            handleOfflineRejection(offlineRejection, mediaId, error)
            return
        }

        if (mediaId != null && hasExceededRetryLimit(mediaId)) {
            Timber.tag(TAG).w("Song ${iad1tya.echo.music.utils.LogRedaction.forLog(mediaId)} has exceeded retry limit, skipping")
            logErrorBranch("retry_limit", mediaId, error)
            markSongAsFailed(mediaId)
            handleFinalFailure()
            return
        }

        // NO blanket cache purge here. This used to call performAggressiveCacheClear(mediaId)
        // UNCONDITIONALLY, before the error was even classified — and that is the most likely cause of
        // #57 ("las canciones se adelantan, cortan microsegundos y aparecen más adelante, de forma
        // random").
        //
        // The purge does playerCache.removeResource(mediaId): it DELETES the already-downloaded bytes of
        // the song that is playing RIGHT NOW. media3 then has to re-open the source, and the re-open
        // flushes the AudioTrack — position follows bytes WRITTEN to the sink, so everything written but
        // not yet heard is discarded and playback resumes AHEAD of where the user was listening. That is
        // exactly a micro-cut plus a small forward jump, on any transient error, at random.
        //
        // It was also redundant, and in the commonest case actively wrong:
        //  - handleRangeNotSatisfiableError, handlePageReloadError and handleGenericIOError already call
        //    performAggressiveCacheClear themselves, so those paths lose nothing;
        //  - handleExpiredUrlError (403 — the frequent one, and the corruption branch routes here too)
        //    deliberately clears ONLY songUrlCache + the decryption cache and KEEPS the bytes, because a
        //    stale URL says nothing about audio already downloaded. The blanket call overrode that
        //    intent and threw the good bytes away anyway;
        //  - the offline branch just waits for the network — the bytes are fine, the link is down;
        //  - isAudioRendererError is a problem with the SINK, not the source;
        //  - isNetworkRelatedError does a bounded retry, which the purge turned into a full re-download
        //    on every attempt.
        // Every branch that genuinely needs a purge performs its own, correctly scoped.


        when {
            PlaybackErrorClassifier.isNoStreamError(error) && isNetworkConnected.value &&
                // Every client failed for lack of internet (YTPlayerUtils carries the cause): not an unavailable song —
                // it takes the connectivity branches below (two-failure rule, then the offline queue).
                !PlaybackErrorClassifier.isConnectivityFailure(error) -> {
                // UNRESOLVABLE SONG dead-end (fix #3): the song genuinely can't be served by any client
                // AND we ARE online (so it's not just the network being down). Surface the reason and SKIP
                // past it (regardless of the AutoSkipNextOnErrorKey toggle) — never silently pause forever,
                // never loop in a fake "no internet" state. When OFFLINE, this branch is skipped and the
                // `!isNetworkConnected.value` branch below waits for the network instead (a resolve failure
                // while offline may just be the outage, not a genuinely unavailable song).
                Timber.tag(TAG).w(
                    error,
                    "Unresolvable song (no stream) for $mediaId: ${PlaybackErrorClassifier.noStreamReason(error)}",
                )
                // Owner 2026-10-20 (artist «Videos» that cannot be a song): a VIDEO whose song audio YouTube Music
                // refuses (content verdict) starts in video mode instead of «Canción no disponible» + skip. Once per id;
                // it is only a failure (recorded as unavailable, skipped) if the video does not resolve either.
                if (mediaId != null && SongModePlanning.shouldFallBackToVideo(
                        isVideoSong = player.currentMetadata?.isVideoSong == true,
                        contentLevel = PlaybackErrorClassifier.isContentLevelNoStream(error),
                        videoModeOn = _videoMode.value,
                        alreadyTried = mediaId in videoCoordinator.songFallbackTried,
                    ) &&
                    videoCoordinator.fallBackToVideoForUnresolvableSong(mediaId)
                ) {
                    logErrorBranch("no_stream_video", mediaId, error)
                    return
                }
                // Owner 2026-10-06 — remember a CONTENT-level dead end (region, Premium-only, removed…) so
                // the song is hidden from lists and never queued again. Pending until another song plays
                // (UnavailableRegistry), and never while the resolver itself sees an identity-shaped streak.
                if (PlaybackErrorClassifier.isContentLevelNoStream(error) &&
                    !iad1tya.echo.music.utils.YTPlayerUtils.identityRejections.isIdentityShaped
                ) {
                    iad1tya.echo.music.utils.UnavailableSongs.recordFailure(mediaId)
                }
                logErrorBranch("no_stream_skip", mediaId, error)
                handleUnresolvableSong(mediaId, PlaybackErrorClassifier.noStreamReason(error))
                return
            }
            PlaybackErrorClassifier.isAudioRendererError(error) -> {
                Timber.tag(TAG).d("AudioTrack error detected (${error.errorCode}), performing safe recovery")
                logErrorBranch("renderer", mediaId, error)
                handleAudioRendererError(mediaId)
                return
            }
            PlaybackErrorClassifier.isStuckBuffering(error) -> {
                logErrorBranch("stuck", mediaId, error)
                handleStuckBuffering(mediaId)
                return
            }
            PlaybackErrorClassifier.isRangeNotSatisfiableError(error) -> {
                Timber.tag(TAG).d("Range Not Satisfiable (416) detected, performing strict recovery")
                logErrorBranch("range_416", mediaId, error)
                handleRangeNotSatisfiableError(mediaId)
                return
            }
            PlaybackErrorClassifier.isCacheOrStreamCorruptionError(error) -> {
                // The cached BYTES are what is bad here (CONTAINER_MALFORMED / READ_POSITION_OUT_OF_RANGE),
                // so they must actually be deleted. This used to call handleExpiredUrlError, which only
                // drops songUrlCache and deliberately KEEPS the bytes — correct for a 403, wrong for
                // corruption. It only ever worked because the blanket purge above happened to delete them
                // first; with that gone, the resolver's "ghost cache entry — keeping cached bytes" path
                // would re-serve the SAME corrupt data on every retry, so a song that used to hiccup once
                // and heal would stutter through its 3 retries and get skipped — on every single play.
                val noDeclaredBrand = PlaybackErrorClassifier.hasNoDeclaredBrand(error)
                val attempts = if (mediaId != null) (currentMediaIdRetryCount[mediaId] ?: 0) + 1 else 0
                Timber.tag(TAG).i(
                    "CONTAINER_3003 id=${mediaId?.take(11)} attempts=$attempts noBrand=$noDeclaredBrand code=${error.errorCode}",
                )
                if (mediaId != null) {
                    performAggressiveCacheClear(mediaId)
                    // Stale FormatEntity can re-pin a dead container after HTML/empty googlevideo replies.
                    bypassCacheForQualityChange.add(mediaId)
                    scope.launch(Dispatchers.IO) {
                        runCatching { database.deleteFormat(mediaId) }
                    }
                }
                // After repeated NoDeclaredBrand (HTML/empty stream), stop retrying the same dead URL —
                // surface final failure / skip instead of looping "Volver a intentar".
                if (noDeclaredBrand && mediaId != null && hasExceededRetryLimit(mediaId)) {
                    Timber.tag(TAG).w("CONTAINER_3003 giving up for ${mediaId.take(11)} after NoDeclaredBrand retries")
                    logErrorBranch("corruption_giveup", mediaId, error)
                    markSongAsFailed(mediaId)
                    handleFinalFailure()
                    return
                }
                logErrorBranch("corruption", mediaId, error)
                handleExpiredUrlError(mediaId)
                return
            }
            PlaybackErrorClassifier.isPageReloadError(error) -> {
                Timber.tag(TAG).d("Page reload error detected, performing strict recovery")
                logErrorBranch("page_reload", mediaId, error)
                handlePageReloadError(mediaId)
                return
            }
            PlaybackErrorClassifier.isExpiredUrlError(error) -> {
                Timber.tag(TAG).d("Expired URL (403) detected, refreshing stream URL")
                logErrorBranch("expired_403", mediaId, error)
                // Row 1452: only a refused EXTRACTOR link counts against the extractor.
                mediaId?.takeIf { songUrlCache[it]?.fromNewPipe != false }
                    ?.let { iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.note(it) }
                // Row 1490: the same for a refused, unexpired /player link that reached this handler: the refresh below then
                // resolves with the next client of the cascade instead of the refused one until the retry limit.
                if (mediaId != null) {
                    songUrlCache[mediaId]?.takeIf { it.fromNewPipe == false && it.expiresAt > System.currentTimeMillis() }
                        // Row 1541: only a link asked on this network; one from before a network change is refused for its IP.
                        ?.takeIf { it.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value }
                        ?.let { runCatching { android.net.Uri.parse(it.url).getQueryParameter("c") }.getOrNull() }
                        ?.let { iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals.note(mediaId, it) }
                }
                handleExpiredUrlError(mediaId)
                return
            }

            // A failure with a real connectivity cause that, with the evidence so far, puts the player in its offline session
            // (or one while it already is): the queue goes on with what plays offline instead of retrying the network song.
            PlaybackErrorClassifier.isConnectivityFailure(error) && noteOfflineConnectivityFailure(mediaId) -> {
                logErrorBranch("offline_network", mediaId, error)
                continueWithOfflineQueue(stopIfNothing = false)
                return
            }

            !isNetworkConnected.value -> {
                // GENUINELY OFFLINE. Owner report (ronda 4): before jumping straight to "wait for the
                // network", check whether a LATER song in this same queue is already playable with zero
                // network (downloaded, fully listen-cached, or an exported file) — if so, skip to it
                // instead of stalling. Only when nothing ahead can play offline do we fall back to
                // waitOnNetworkError() (already bounded: MAX_RETRY_COUNT, then a single-shot re-check),
                // so this never loops forever either way.
                val offlineTargetIndex = findNextOfflinePlayableIndex()
                if (offlineTargetIndex != null) {
                    Timber.tag(TAG).d("Offline — skipping to next offline-playable song at index $offlineTargetIndex")
                    logErrorBranch("offline_skip", mediaId, error)
                    skipToOfflinePlayableSong(offlineTargetIndex)
                    return
                }
                Timber.tag(TAG).d("Offline — waiting for the network to return")
                logErrorBranch("offline_wait", mediaId, error)
                waitOnNetworkError()
                return
            }
            PlaybackErrorClassifier.isNetworkRelatedError(error) -> {
                // CONNECTED but the error still looks network-ish (fix #2). This is the fake "no internet"
                // trap: a dead deciphered URL / bad content-type keeps failing while we ARE online, so an
                // unbounded wait/retry would loop forever. Bound it PER SONG: count each attempt and, once
                // the per-song limit is hit, treat the song as unrecoverable (skip) instead of looping.
                if (mediaId != null) {
                    incrementRetryCount(mediaId)
                    if (hasExceededRetryLimit(mediaId)) {
                        Timber.tag(TAG).w("Connected but ${iad1tya.echo.music.utils.LogRedaction.forLog(mediaId)} keeps failing network-like; giving up (skip)")
                        logErrorBranch("network_giveup", mediaId, error)
                        markSongAsFailed(mediaId)
                        handleFinalFailure()
                        return
                    }
                    // Drop the resolved URL — the comment above says this branch's own diagnosis is "a DEAD
                    // deciphered URL", and the retry goes through the resolver, which reuses songUrlCache
                    // while its TTL holds. Without this the bounded retry re-fetches the IDENTICAL dead URL
                    // three times and then skips a song that a fresh resolve would have played. The BYTES
                    // stay: a dead URL says nothing about audio already on disk.
                    songUrlCache.remove(mediaId)
                }
                Timber.tag(TAG).d("Connected but network-like error; bounded retry with a fresh URL")
                logErrorBranch("network_retry", mediaId, error)
                waitOnNetworkError()
                return
            }
        }

        
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            Timber.tag(TAG).d("IO error detected (${error.errorCode}), attempting recovery")
            logErrorBranch("generic_io", mediaId, error)
            handleGenericIOError(mediaId)
            return
        }

        
        // Owner 2026-12-15: «si no hay manera, Aura salta a la siguiente» — on unless the user turned it off.
        if (dataStore.get(AutoSkipNextOnErrorKey, true)) {
            Timber.tag(TAG).d("Auto-skipping to next track due to unrecoverable error")
            logErrorBranch("auto_skip", mediaId, error)
            skipOnError(wasPlayWhenReady)
        } else {
            Timber.tag(TAG).d("Stopping playback due to unrecoverable error")
            logErrorBranch("stop", mediaId, error)
            stopOnError()
        }
    }

    
    // Plan C1 phase 4 (row 352): playback error recovery (retry budget, per-error handlers, final
    // failure, aggressive cache clear) lives in PlaybackErrorRecovery.kt as internal extensions, unchanged.

    

    

    

    


    

    

    

    

    

    


    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
        super.onDeviceVolumeChanged(volume, muted)
        // Row 1675: turning the volume up while a song plays is a soft like, once per song.
        val previousVolume = lastDeviceVolumeSeen
        lastDeviceVolumeSeen = volume
        val volumeItem = player.currentMediaItem
        if (iad1tya.echo.music.reco.SoftLikeLog.isUserVolumeRaise(
                previous = previousVolume,
                volume = volume,
                muted = muted,
                playing = player.isPlaying,
                msSinceOutputChange = android.os.SystemClock.elapsedRealtime() - lastOutputChangeAtMs,
                alreadyCounted = volumeItem != null && volumeItem.mediaId == volumeSoftLikedId,
                facts = softLikeFacts(volumeItem?.mediaId),
            )
        ) {
            volumeSoftLikedId = volumeItem?.mediaId
            recordSoftLike(volumeItem, iad1tya.echo.music.reco.SoftLikeLog.Source.VOLUME)
        }
        val pauseOnMute = dataStore.get(PauseOnMute, false)

        if ((volume == 0 || muted) && pauseOnMute) {
            if (player.isPlaying) {
                wasPlayingBeforeVolumeMute = true
                isPausedByVolumeMute = true
                player.pause()
            }
        } else if (volume > 0 && !muted && pauseOnMute) {
            if (wasPlayingBeforeVolumeMute && !player.isPlaying && castConnectionHandler?.isCasting?.value != true) {
                wasPlayingBeforeVolumeMute = false
                isPausedByVolumeMute = false
                Timber.tag(TAG).i("START_CAUSE=volume_resume")
                player.play()
            }
        }
    }

    /**
     * STABLE CACHE KEY for googlevideo streams (owner directive 2026-08-29: every listened song
     * must be cached to save data). googlevideo rotates URL query params (ip, expire, signature) on
     * every resolve, so caching by URL would store the SAME bytes once per resolve and never hit.
     * The stable identity is the videoId + itag (`itag=` — stable and quality-distinct).
     * Non-googlevideo hosts (Qobuz FLAC, Saavn, podcasts, local URIs) fall back to the default
     * cache key (their URLs are stable, so URL-keying is correct for them).
     *
     * STABLE IDENTITY FIX (owner report 2026-09-04, "every replay re-downloads the song"):
     * the `id=` query param of a googlevideo URL is NOT the videoId — it is an opaque
     * `o-XXXX` STREAM identifier that ROTATES on every resolve (verified live: same video,
     * two resolves 2s apart → two different `id=` values). Keying on it made every replay
     * after a restart resolve a NEW url → probe a key that does not exist → re-download the
     * whole stream while the previous copy sat orphaned forever (write-without-read). The
     * real videoId is available as `dataSpec.key` — the mediaId placed by
     * `MediaItemExt.setCustomCacheKey(song.id)` and preserved by `dataSpec.withUri(...)` in
     * the resolver. The itag stays from the URL (stable AND quality-distinct: 251 opus,
     * 140 aac, 137 video never collide). Video-mode deliberately passes key=null
     * (VideoModeCoordinator) — it falls back to the old behavior, unchanged.
     */
    /**
     * A URI that makes [stableStreamCacheKeyFactory] derive the key of a song whose listen bytes are
     * COMPLETE in [playerCache], or null when no complete copy exists. The URI is never fetched: with
     * every byte cached (and the content length recorded) CacheDataSource serves the whole stream
     * from disk and never opens the upstream.
     *  · googlevideo streams live under `yt-stream-<id>-<itag>` → a googlevideo-host URI carrying
     *    that itag (the persisted [preferredItag] first, so the container the DB describes wins);
     *  · Qobuz / Saavn / other hosts are keyed by the mediaId itself → any non-googlevideo URI.
     */
    /**
     * True when every byte of [mediaId]'s audio is on disk — a complete download or a complete
     * listen-cache copy — so it plays with zero network. Cheap metadata lookups; call off the UI
     * frame loop (the player reads it once per track to paint the scrubber fully loaded).
     */
    fun isSongFullyCached(mediaId: String): Boolean =
        OfflinePlayability.isCacheSource(offlinePlayableSource(mediaId, emptyMap()))

    /**
     * CACHE-FIRST VIDEO (owner directive 2026-09-13: "aunque haya internet, primero ve si lo tiene en
     * caché… a menos que no lo tenga guardado"). A video whose bytes are COMPLETE in playerCache under
     * `yt-stream-yt-video-<id>-<itag>` (the key swapToVideo's `yt-video-<id>` custom key produces) needs
     * no URL resolve: returns a googlevideo-host URI carrying that itag — never fetched, the cache serves
     * every byte — plus whether that itag is a MUXED (audio-embedded) format. Null when not fully cached.
     * [acceptItag] limits the copies that count (row 936: a Full HD TV takes only a 1080 copy); by default, any.
     * Row 1048: an audio itag ([VideoModePlanning.AUDIO_ONLY_ITAGS]) is never a copy of the video — the merged audio
     * sub-source carries the same `yt-video-<id>` key, so the song's audio (251, 140…) is cached under this prefix too.
     */
    internal fun fullyCachedVideoUri(songId: String, acceptItag: (Int) -> Boolean = { true }): Pair<String, Boolean>? = runCatching {
        val prefix = "yt-stream-yt-video-$songId-"
        val completeKey = playerCache.keys.firstOrNull { key ->
            key.startsWith(prefix) && key.removePrefix(prefix).toIntOrNull()?.let(acceptItag) == true &&
                key.removePrefix(prefix).toIntOrNull() !in VideoModePlanning.AUDIO_ONLY_ITAGS && run {
                val length = androidx.media3.datasource.cache.ContentMetadata
                    .getContentLength(playerCache.getContentMetadata(key))
                length > 0 && playerCache.isCached(key, 0, length)
            }
        } ?: return@runCatching null
        val itag = completeKey.removePrefix(prefix).toInt()
        "$LISTEN_CACHE_VIDEO_URL$itag" to (itag in MUXED_VIDEO_ITAGS)
    }.getOrNull()


    private val stableStreamCacheKeyFactory =
        androidx.media3.datasource.cache.CacheKeyFactory { dataSpec ->
            val uri = dataSpec.uri
            if (uri.host?.endsWith("googlevideo.com") == true) {
                val mediaId = dataSpec.key
                val itag = uri.getQueryParameter("itag")
                if (!mediaId.isNullOrBlank()) {
                    buildString {
                        append("yt-stream-")
                        append(mediaId)
                        if (!itag.isNullOrBlank()) append("-").append(itag)
                    }
                } else if (uri.getQueryParameter("id").isNullOrBlank()) {
                    uri.toString()
                } else {
                    // No custom key (video-mode): keep the legacy rotating behavior rather than
                    // inventing a key that could collide with the extractor's downloadCache reads.
                    buildString {
                        append("yt-stream-")
                        append(uri.getQueryParameter("id"))
                        if (!itag.isNullOrBlank()) append("-").append(itag)
                    }
                }
            } else {
                dataSpec.key ?: uri.toString()
            }
        }

    // Row 938 (owner 2026-12-05, «el streaming lo más optimizado posible sin sacrificar la calidad»): ONE audio
    // client for every player — the main one, the crossfade secondary built on each transition and the instant-video
    // pre-player. It used to be built inside createCacheDataSource(), i.e. once per player, so each song re-did TCP+TLS
    // in a fresh connection pool and left the old pools' sockets idle until OkHttp's 5-minute cleanup. Same bytes,
    // format and timeouts; only connections and TLS sessions are now reused.
    private val audioOkHttpClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            // 2026-08-23: same per-client UA replay as videoOkHttpClient below.
            // googlevideo URLs resolved by an android persona (MAIN_CLIENT is
            // ANDROID_VR 1.65.10) 403 when fetched with OkHttp's default UA;
            // the byte fetch must impersonate the same client that resolved.
            .addInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host
                val isYt = host.endsWith("googlevideo.com") || host.endsWith("youtube.com") ||
                    host.endsWith("googleusercontent.com") || host.endsWith("youtube-nocookie.com") ||
                    host.endsWith("ytimg.com")
                if (!isYt) return@addInterceptor chain.proceed(req)
                val c = req.url.queryParameter("c")?.trim().orEmpty()
                // Row 1491: a `c=VISIONOS` link gets the agent of the extractor that minted it (or none of Aura's own);
                // every other client keeps its agent. Shared with the link check (YTPlayerUtils.validateStatus).
                val agent = com.music.innertube.pages.StreamFetchUserAgent.forAudio(c, req.url.queryParameter("cver"))
                // DIAGNOSTIC (2026-08-23): fresh-resolved+validated URLs still
                // 403 here in the byte fetch. Log host/client-param/Range/UA/status —
                // NEVER the query string or body contents (owner data rule).
                val newReq = if (agent != null) req.newBuilder().header("User-Agent", agent).build() else req
                val response = chain.proceed(newReq)
                if (!response.isSuccessful) {
                    if (response.code == 403) lastAudioRefusalAtMs = android.os.SystemClock.elapsedRealtime()
                    Timber.tag("AudioFetch").w(
                        "FETCH ${response.code} host=$host c=$c range=${newReq.header("Range")} ua=${agent?.takeLast(28) ?: "-"}"
                    )
                } else {
                    Timber.tag("AudioFetch").d(
                        "FETCH ${response.code} host=$host c=$c range=${newReq.header("Range")}"
                    )
                }
                response
            }
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    val addresses = Dns.SYSTEM.lookup(hostname)
                    return when (this@MusicService.ipVersion) {
                        IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                        IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                        IpVersion.AUTO -> addresses
                    }
                }
            })
            // Was `.proxy(YouTube.proxy)`, read each time a player was built. A client built once would freeze the value
            // of its first use (App sets YouTube.proxy asynchronously at start-up), so the proxy is read on every new
            // connection instead, with the same fallback OkHttp applied to `.proxy(null)`: the system's default selector.
            .proxySelector(object : java.net.ProxySelector() {
                override fun select(uri: java.net.URI?): List<java.net.Proxy> =
                    YouTube.proxy?.let { listOf(it) }
                        ?: java.net.ProxySelector.getDefault()?.select(uri)
                        ?: listOf(java.net.Proxy.NO_PROXY)

                override fun connectFailed(uri: java.net.URI?, sa: java.net.SocketAddress?, ioe: java.io.IOException?) {
                    if (YouTube.proxy == null) java.net.ProxySelector.getDefault()?.connectFailed(uri, sa, ioe)
                }
            })
            .proxyAuthenticator { _, response ->
                YouTube.proxyAuth?.let { auth ->
                    response.request.newBuilder()
                        .header("Proxy-Authorization", auth)
                        .build()
                } ?: response.request
            }
            // HALLAZGO-019 (FASE 22): explicit per-phase timeouts. Deliberately NO
            // callTimeout: this call lives for the whole song stream, and a whole-call
            // cap would kill playback mid-song. The 30s read bound still caps an
            // indefinite packet stall without starving slow/throttled googlevideo links.
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    internal fun createCacheDataSource(): CacheDataSource.Factory =
        CacheDataSource
            .Factory()
            .setCache(downloadCache)
            // STREAMING NEVER WRITES TO downloadCache (listen-cache audit 2026-08-29): this OUTER
            // layer is the DOWNLOADS cache — DownloadManager's offline cache. The morning commit
            // (4fe7c7f) removed this null believing it disabled the listen-cache; it actually only
            // protected downloadCache (the INNER playerCache factory never had a null, so the
            // listen-cache already worked — registry row #28's ghost entries prove the lineage always
            // wrote listen bytes). With the null gone, every listened byte was written TWICE
            // (playerCache + downloadCache), the second copy unlimited and un-evictable
            // (NoOpCacheEvictor), mixing stream spans with real downloads under the same mediaId —
            // the container-mixing class the registry forbids reopening (#40/#57), plus "Descargada"
            // ghosts via the fully-downloaded short-circuit. Restored: the outer layer READS
            // downloadCache (a downloaded song plays offline, bytes already on disk) but never
            // writes; the inner playerCache layer keeps the listen-cache WRITE under the stable
            // yt-stream-<videoId>-<itag> key.
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(
                CacheDataSource
                    .Factory()
                    .setCache(playerCache)
                    // LISTEN-CACHE WRITE (owner directive 2026-08-29): streaming audio/video bytes now
                    // LAND in playerCache. The inherited `setCacheWriteDataSinkFactory(null)` (Echo
                    // Music lineage) disabled ALL writing — playback only ever READ the cache, which is
                    // why "cada canción que escucho no se guarda": literally none of them did. Writing
                    // is now enabled (default sink factory); eviction stays governed by the user's
                    // MaxSongCacheSize setting (unlimited by default, LRU once a limit is set).
                    .setCacheKeyFactory(stableStreamCacheKeyFactory)
                    .setUpstreamDataSourceFactory(
                        // STREAMING CHUNKING (SimpMusic-model port): the hardened ChunkingDataSource —
                        // until now wired only into downloads (DownloadUtil) and the video source — now also
                        // wraps the audio network fetch. It re-opens the RESOLVED googlevideo URL every 5 MB
                        // via Range headers, which defeats googlevideo's long-connection throttling during
                        // buffering/preload (fewer underruns, faster Hi-Res/FLAC ramps). The host gate inside
                        // the class passes every non-googlevideo stream (Qobuz FLAC, Saavn, direct-URL
                        // podcasts) through byte-identical. Order matches DownloadUtil's proven chain:
                        // resolver OUTSIDE, caches, chunker INSIDE — resolution still runs once per open.
                        ChunkingDataSourceFactory(
                            OkHttpDataSource.Factory(audioOkHttpClient)
                        )
                    )
            )
            // Cache WRITE enabled (owner directive 2026-08-29): no setCacheWriteDataSinkFactory(null) —
            // the inherited Echo-lineage null DISCARDED every streamed byte, so listening never saved
            // data. Default sink → bytes land in playerCache under the stable yt-stream-<id>-<itag> key.
            .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)

    
    private var isSilenceSkipping = false

    private fun handleLongSilenceDetected() {
        if (!instantSilenceSkipEnabled.value) return
        if (silenceSkipJob?.isActive == true) return

        silenceSkipJob = scope.launch {
            
            delay(200)
            performInstantSilenceSkip()
        }
    }

    private suspend fun performInstantSilenceSkip() {
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

        isSilenceSkipping = true
        try {
            var hops = 0
            val silenceProcessor = playerSilenceProcessors[player] ?: return
            while (coroutineContext.isActive && instantSilenceSkipEnabled.value && silenceProcessor.isCurrentlySilent()) {
                val current = player.currentPosition
                val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)

                if (target <= current) break

                
                silenceProcessor.resetTracking()
                internalSeek { player.seekTo(target) } // row 1180: not a user seek
                hops++

                if (hops >= 80 || target >= duration - 500) break

                delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
            }
            if (hops > 0) {
                Timber.tag(TAG).d("Silence skip: jumped $hops times")
            }
        } finally {
            isSilenceSkipping = false
        }
    }

    private fun updateDiscordRPC(song: Song, showFeedback: Boolean = false) {
    }

    /**
     * Toggles video mode. INTEGRATED into the MAIN player: the current track's media source is swapped to
     * its muxed (video+audio) stream (resolved via [YTPlayerUtils.videoStreamUrlDiag], served by
     * [videoDataSourceFactory] with the right User-Agent) and rendered on the main player's TextureView.
     * One engine → background audio, native transport/seek, no double audio. Sticky across track changes
     * (see onMediaItemTransition). The music is NEVER paused; only the current track's source changes.
     *
     * FASE B: the implementation moved verbatim to [VideoModeCoordinator]; these shims keep the
     * public API stable (PlayerConnection and the UI call them).
     */
    fun toggleVideoMode() = videoCoordinator.toggleVideoMode()

    fun setVideoQuality(height: Int) = videoCoordinator.setVideoQuality(height)

    fun phoneMaxVideoDim(): Int = videoCoordinator.phoneMaxVideoDim()

    fun enterVideoModeIfNeeded(forceFromUserTap: Boolean = false) =
        videoCoordinator.enterVideoModeIfNeeded(forceFromUserTap)

    /**
     * Row 679 (owner 2026-11-23): the EQ preamp no longer shrinks Safe Volume's gain. It used to go through
     * `safeVolumeGainWithEqPreamp`, which took 75 % of a positive preamp off Safe Volume's boost, so raising the
     * preamp barely raised the volume (and the trim was only refreshed on a track change). The two stages are now
     * independent: the preamp is the native front gain, applied live from the EQ profile flow; Safe Volume is its
     * own stage before the true-peak limiter (-1 dBTP ceiling, row 911) and the -0.1 dBFS hard clamp, which bound
     * the output below full scale whatever the total gain.
     */
    internal fun safeVolumeAppliedGain(baseGain: Float): Float = baseGain

    /**
     * Owner 2026-12-21 ([UpwardLeveling]): what the level stage of [eq] gets for a song whose Volumen seguro gain is
     * [safeGain]. Volumen seguro on ([safeOn]): its gain, as before. Off: quiet songs are raised to the loud ones and a
     * loud song is left untouched (stage off, so it stays bit-perfect). Modo Fidelidad: nothing (row 902).
     */
    internal fun applyLevel(eq: CustomEqualizerAudioProcessor?, safeOn: Boolean, safeGain: Float, known: Boolean = true) {
        if (eq == null) return
        if (safeOn) {
            eq.applySafeVolume(true, safeVolumeAppliedGain(safeGain))
            return
        }
        // [known] false: [safeGain] is the unity placeholder of a song not levelled yet, not a song at loudness 0.
        val boost = if (fidelityModeHint || !known) 1f else UpwardLeveling.boostFromSafeVolumeGain(safeGain)
        eq.applySafeVolume(boost > 1f, boost)
    }

    /** [UpwardLeveling] for the DJ trim (row 1472): a song's loudness as heard while Volumen seguro is off. */
    internal fun heardLoudnessDb(loudnessDb: Double): Double =
        if (safeVolumeEnabledHint || fidelityModeHint || !normalizationEnabledHint) loudnessDb
        else UpwardLeveling.levelledLoudnessDb(loudnessDb)

    /** FASE B: implementation moved verbatim to [VideoModeCoordinator.exitVideoMode]. */
    fun exitVideoMode() = videoCoordinator.exitVideoMode()

    /**
     * Ronda 9 (dueño, reporte tras la beta anterior): "cuando activo el wifi ya no reproduce nada
     * que no esté en caché — con datos sí funciona". La causa real estaba en
     * [iad1tya.echo.music.utils.NetworkConnectivityObserver]: onLost() se disparaba por red, no por
     * "¿queda alguna que sirva?", así que Android bajando la red de datos al activar wifi (con wifi
     * perfectamente conectada) se leía como "sin internet" — ya arreglado ahí. Pero el gate estricto
     * de offline (más abajo) es demasiado consecuente (bloquea TODA reproducción no cacheada) como
     * para depender solo de un StateFlow que vive de eventos: se le pregunta al sistema EN VIVO, en
     * el momento exacto de la decisión. Falla ABIERTO (asume conectado) ante cualquier excepción —
     * un fallo aquí nunca debe ser la causa de que la música no suene.
     */
    internal fun hasLiveInternetConnection(): Boolean = runCatching {
        val net = connectivityManager.activeNetwork ?: return@runCatching false
        connectivityManager.getNetworkCapabilities(net)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)


    // Data source for the VIDEO-mode track: a plain OkHttp source that sets the correct per-client
    // User-Agent for googlevideo URLs (they 403 without it). No app cache (avoids colliding with the
    // audio cache and re-streams cleanly on seek). This is the fix that makes video render on the MAIN
    // player (feeding the video URL through the normal audio data source never worked).
    // The OkHttpClient is held separately so maybeWarmVideoConnection can pre-open the SAME pooled
    // TCP+TLS connection the swap will use (OkHttp reuses pooled connections per host).
    internal val videoOkHttpClient: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .proxy(com.music.innertube.YouTube.proxy)
            .addInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host
                val isYt = host.endsWith("googlevideo.com") || host.endsWith("youtube.com") ||
                    host.endsWith("googleusercontent.com") || host.endsWith("youtube-nocookie.com") ||
                    host.endsWith("ytimg.com")
                if (!isYt) return@addInterceptor chain.proceed(req)
                val c = req.url.queryParameter("c")?.trim().orEmpty()
                val agent = when {
                    c.startsWith("WEB", true) -> com.music.innertube.models.YouTubeClient.USER_AGENT_WEB
                    c.startsWith("TV", true) -> com.music.innertube.models.YouTubeClient.TVHTML5.userAgent
                    c.startsWith("IOS", true) -> com.music.innertube.models.YouTubeClient.IOS.userAgent
                    // Row 1491: the extractor's own agent for its `c=VISIONOS` links, or none of Aura's (StreamFetchUserAgent).
                    c.startsWith("VISIONOS", true) -> com.music.innertube.pages.StreamFetchUserAgent.visionOs(req.url.queryParameter("cver"))
                    c.startsWith("ANDROID_VR", true) -> com.music.innertube.models.YouTubeClient.ANDROID_VR_NO_AUTH.userAgent
                    c.startsWith("ANDROID", true) -> com.music.innertube.models.YouTubeClient.MOBILE.userAgent
                    else -> com.music.innertube.models.YouTubeClient.USER_AGENT_WEB
                }
                chain.proceed(if (agent != null) req.newBuilder().header("User-Agent", agent).build() else req)
            }
            // HALLAZGO-019 (FASE 22): per-phase timeouts, no callTimeout (video stream call lives
            // for the whole playback session).
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private val videoDataSourceFactory: DataSource.Factory by lazy {
        ResolvingDataSource.Factory(
            DefaultDataSource.Factory(
                this,
                // VIDEO LISTEN-CACHE (owner directive 2026-09-03, Spotify-like cache): the old chain
                // called createCacheDataSource().apply { setUpstreamDataSourceFactory(...) }, which
                // REPLACED the outer factory's upstream and silently removed the inner playerCache
                // WRITE layer from the path — every video-mode view re-downloaded the full video
                // from the network (the largest data-burn gap left in the app: videos are 10-50×
                // the bytes of audio). This is now the SAME two-layer chain the audio path uses:
                // downloadCache for READ ONLY (a downloaded companion video serves offline via the
                // resolver's id::video short-circuit below), then playerCache with the STABLE
                // yt-stream-<videoId>-<videoItag> keys — video itags (137/136/247/…) never collide
                // with audio itags (249/250/251/774/…), so one song's audio and video bytes sit side
                // by side under distinguishable keys and both honor the user's MaxSongCacheSize.
                CacheDataSource
                    .Factory()
                    .setCache(downloadCache)
                    .setCacheWriteDataSinkFactory(null)
                    // Adversarial audit FASE 2-A #3: the audio chain ends with FLAG_IGNORE_CACHE_ON_ERROR
                    // and the OLD video chain inherited it from createCacheDataSource(); the first
                    // rewrite dropped it — a CacheException (inconsistent spans, disk full while
                    // writing) would have KILLED video playback instead of bypassing to network.
                    .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .setUpstreamDataSourceFactory(
                        CacheDataSource
                            .Factory()
                            .setCache(playerCache)
                            .setCacheKeyFactory(stableStreamCacheKeyFactory)
                            .setUpstreamDataSourceFactory(
                                ChunkingDataSourceFactory(
                                    androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(videoOkHttpClient),
                                ),
                            ),
                    ),
            ),
        ) { dataSpec ->
            songIdFromOfflineVideoCacheUri(dataSpec.uri.toString())?.let { songId ->
                val vidKey = videoDownloadMediaId(songId)
                val cachedLength = androidx.media3.datasource.cache.ContentMetadata
                    .getContentLength(downloadCache.getContentMetadata(vidKey))
                val fullyDownloaded = cachedLength != C.LENGTH_UNSET.toLong() && cachedLength > 0 &&
                    downloadCache.isCached(vidKey, 0, cachedLength)
                if (fullyDownloaded) {
                    return@Factory dataSpec.buildUpon().setKey(vidKey).setUri(vidKey.toUri()).build()
                }
                throw PlaybackException(
                    getString(R.string.error_offline_not_downloaded),
                    null,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                )
            }
            dataSpec
        }
    }

    // Video URLs whose googlevideo connection we've already warmed this session (once per exact URL —
    // a rotated/expired URL is a new host/params and may warm again). Bounded by the once-per-URL set;
    // there is no timer and no retry loop.
    private val warmedVideoUrls = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * VIDEO-SWAP CONNECTION WARM-UP (safe core of the "instant video toggle" work). When the user is
     * looking at the expanded player over a video song whose video URL is already resolved, pre-open the
     * TCP+TLS connection to its googlevideo host with a single 1-byte Range request through
     * [videoOkHttpClient] — the SAME pooled client the swap's data source uses — so a subsequent toggle
     * skips the cold-connection cost (~200-500 ms of the observed swap latency). It transfers ONE byte,
     * runs at most once per URL, and never touches the player/audio graph.
     *
     * HARD GATES (all must hold — heat/battery rule: speculative network only on unmetered + capable):
     * player sheet EXPANDED, video mode OFF, no crossfade swap in flight, current track is a video song,
     * URL already in [videoUrlCache] (we never resolve here), network UNMETERED, device capable
     * (no High-Performance Mode, tier not LOW/ULTRA). Must be called on the main thread (player access).
     */
    internal fun maybeWarmVideoConnection() {
        if (!playerSheetExpanded) return
        // DATA SAVER: no speculative connection warm-up (it transfers real bytes).
        if (dataSaverEnabled) return
        if (_videoMode.value) return
        if (isCrossfading) return
        if (!playerInitialized.value) return
        // Screen off / thermal: no speculative CDN bytes while invisible or hot.
        if ((getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isInteractive == false) return
        if (iad1tya.echo.music.utils.ThermalManager.isHot.value) return
        if (audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy) return
        val id = player.currentMediaItem?.mediaId ?: return
        if (id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return
        if (player.currentMetadata?.isVideoSong != true) return
        val url = videoUrlCache[id]?.takeIf { it.second > System.currentTimeMillis() }?.first ?: return
        if (url in warmedVideoUrls) return
        if (runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)) return
        val perfMode = iad1tya.echo.music.utils.PerformanceMode.isOn(this)
        val tier = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this)
        if (perfMode ||
            tier == iad1tya.echo.music.utils.DeviceTier.LOW ||
            tier == iad1tya.echo.music.utils.DeviceTier.ULTRA
        ) return
        if (!warmedVideoUrls.add(url)) return // raced by another caller — already warming
        scope.launch(Dispatchers.IO) {
            runCatching {
                // Pull a small init segment ahead of the toggle so swapToVideo's first prepare
                // already has TCP + CDN edge hot. Still BOUNDED (never body.bytes()).
                val request = okhttp3.Request.Builder()
                    .url(url)
                    .header("Range", "bytes=0-${VIDEO_WARM_BYTES - 1}")
                    .build()
                videoOkHttpClient.newCall(request).execute().use { response ->
                    response.body.source().let { source ->
                        val blackhole = okio.Buffer()
                        var drained = 0L
                        while (drained < VIDEO_WARM_BYTES) {
                            val read = source.read(blackhole, 8192)
                            if (read == -1L) break
                            drained += read
                            blackhole.clear()
                        }
                    }
                }
                Timber.tag(TAG).d("Video connection warmed for $id (${VIDEO_WARM_BYTES}B)")
            }.onFailure {
                // Allow one later re-attempt for this URL (e.g. transient DNS blip).
                warmedVideoUrls.remove(url)
            }
        }
    }

    /** Debounced trigger for the instant-video pre-prepare. Cancels any pending attempt; the gates are
     *  (re)checked on the main thread at fire time, so a stale schedule can never prepare wrongly. */
    internal fun scheduleInstantVideoPrepare(delayMs: Long = 0L) {
        if (!INSTANT_VIDEO_SWAP_ENABLED) return
        instantVideoPrepareJob?.cancel()
        instantVideoPrepareJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            maybePrepareInstantVideoSwap()
        }
    }

    /**
     * INSTANT VIDEO SWAP pre-prepare. Builds a muted, paused SECONDARY ExoPlayer around the CURRENT
     * track's merged video+audio source (the exact MergingMediaSource path createMediaSource builds for
     * video items) so a later toggleVideoMode can publish it with no in-place rebuild of the running item
     * (that rebuild is the audio halt in the normal path). Speculative work → every gate is HARD:
     *
     *  1. [INSTANT_VIDEO_SWAP_ENABLED] kill switch on.
     *  2. Player sheet EXPANDED (the only moment a video toggle is plausible) + screen interactive
     *     + not in OS battery saver (heat/battery: no speculative work when invisible/saving).
     *  3. Video mode OFF (when ON the swap already happened) and the main player initialized.
     *  4. NO crossfade machinery live (isCrossfading / fadingPlayer / secondaryPlayer) and not within
     *     [INSTANT_VIDEO_CROSSFADE_MARGIN_MS] of the crossfade preload moment → max 2 players, ever.
     *  5. Current track is a genuine YouTube VIDEO song (not local/http/podcast/audio-only).
     *  6. Video URL already resolved in [videoUrlCache] (this function NEVER resolves).
     *  7. Network UNMETERED (speculative ~video-bitrate buffering must never touch mobile data).
     *  8. Device capable: no High-Performance Mode, tier not LOW/ULTRA (TV/low tiers excluded).
     *
     * Idempotent: a healthy pre-player for the same id+URL is kept as-is. Main thread only.
     */
    internal fun maybePrepareInstantVideoSwap() {
        if (!INSTANT_VIDEO_SWAP_ENABLED) return
        // DATA SAVER: no speculative pre-prepare (it buffers ~video-bitrate data ahead of any toggle).
        if (dataSaverEnabled) return
        if (!playerSheetExpanded) return
        if (_videoMode.value) return
        // Casting: the phone does not decode video, so a speculative second ExoPlayer would be pure heat.
        if (castConnectionHandler?.isCasting?.value == true) return
        if (!playerInitialized.value) return
        // Crossfade coexistence guard (direction 1: don't prepare while crossfade machinery is live).
        // Direction 2 is in prepareSecondaryPlayer, which tears the pre-player down before building its own.
        if (isCrossfading || fadingPlayer != null || secondaryPlayer != null) return
        if (crossfadeEnabled && !highPerformanceModeHint) {
            val dur = player.duration
            if (dur != C.TIME_UNSET && dur > crossfadeDuration) {
                val preloadAt = dur - crossfadeDuration.toLong() - CROSSFADE_PRELOAD_LEAD_MS
                if (player.currentPosition >= preloadAt - INSTANT_VIDEO_CROSSFADE_MARGIN_MS) return
            }
        }
        val item = player.currentMediaItem ?: return
        val id = item.mediaId
        if (id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return
        // An EXPORTED video (Vídeos exportados) is a local MP4 with picture and sound: nothing to resolve and nothing to
        // download, so no URL cache, no «is a video song» and no metered-network gate (owner 2026-10-18: a cut when
        // switching Song ↔ Video offline). The heat gates below still apply.
        val exportedUri = videoCoordinator.exportedMuxedVideoUri(id)
        if (exportedUri == null && player.currentMetadata?.isVideoSong != true) return
        val url = exportedUri
            ?: videoUrlCache[id]?.takeIf { it.second > System.currentTimeMillis() }?.first
            ?: return
        if (exportedUri == null && runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)) return
        val perfMode = iad1tya.echo.music.utils.PerformanceMode.isOn(this)
        val tier = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(this)
        if (perfMode ||
            tier == iad1tya.echo.music.utils.DeviceTier.LOW ||
            tier == iad1tya.echo.music.utils.DeviceTier.ULTRA
        ) return
        if ((getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true) return
        if ((getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isInteractive == false) return
        // Already prepared for this exact id+URL and not errored → keep it (idempotent re-trigger).
        instantVideoPlayer?.let { existing ->
            if (instantVideoPlayerId == id && instantVideoPlayerUrl == url &&
                existing.playbackState != Player.STATE_IDLE
            ) return
            releaseInstantVideoPlayer("stale pre-player (track/url changed)")
        }
        // The merged source needs the item's normal AUDIO uri to merge back in; without it we can't build.
        val origUri = item.localConfiguration?.uri?.toString() ?: return

        prepareInstantPlayer(
            item = item,
            id = id,
            url = url,
            origUri = origUri,
            isMuxed = exportedUri != null || id in videoCoordinator.newPipeMuxedVideoIds,
        )
    }

    /**
     * Builds the muted, paused pre-player for [id] around [url] and records it as THE instant player. Shared by the
     * speculative pre-prepare ([maybePrepareInstantVideoSwap]) and the on-demand one ([beginSeamlessVideoSwap]).
     * Returns false (everything released) when anything throws. Main thread only.
     */
    private fun prepareInstantPlayer(
        item: androidx.media3.common.MediaItem,
        id: String,
        url: String,
        origUri: String,
        isMuxed: Boolean,
    ): Boolean {
        // Register FIRST (separate map + URI-match guard in createMediaSource) so the pre-player's
        // setMediaItem builds the MergingMediaSource (video-only + normal audio), never audio-only.
        // NewPipe muxed fallback URLs carry audio themselves → register as muxed (no audio merge).
        instantSwapItems[id] = VideoModeCoordinator.VideoTrackState(url, origUri, isMuxed)
        var pre: ExoPlayer? = null
        try {
            pre = createExoPlayer(isSecondary = true)
            pre.addListener(instantVideoPlayerListener)
            // VIDEO CACHE KEY (owner report 2026-09-05 + log: "Instant-video pre-player error —
            // IllegalStateException: No media id"): the pre-player's video item used
            // setCustomCacheKey(null) to keep it away from the audio downloadCache key, but the
            // ResolvingDataSource identity is dataSpec.key itself — a null key crashed the load
            // with "No media id" on the owner's S26 (log 13:40:51), killing the instant video
            // pre-player on every prepare. A DEDICATED video cache key fixes both defects at
            // once: (a) the resolver keeps its media id (no crash), (b) the video bytes land in
            // playerCache under a STABLE per-video key instead of the rotating o-XXXX url id
            // (which the 2026-09-04 audit found was a write-only ghost cache — every view
            // re-downloaded the whole video). Format: yt-video-<videoId> — video items are
            // video-only itags (137 etc.), never colliding with audio's yt-stream-<id>-<itag>.
            pre.setMediaItem(
                item.buildUpon()
                    .setUri(url)
                    .setCustomCacheKey("yt-video-$id")
                    .build(),
            )
            // Keyframe-aligned seeks for the whole pre-prepare life (mirrors swapToVideo's CLOSEST_SYNC swap
            // seek); restored to DEFAULT right after the publish seek in tryInstantVideoSwap.
            pre.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
            val pos = player.currentPosition
            pre.seekTo(pos)
            pre.volume = 0f
            pre.playWhenReady = false
            // Safe Volume is per-EQ-processor state (no companion static): mirror the CURRENT track's applied
            // gain onto the pre-player so the published player is level-identical from its first sample.
            // Norm/limiter need nothing: their processors follow the companion statics, which already hold
            // this same track's values (never re-normalizes — no instanceGain pin, so nothing to clean up).
            // Full gain (attenuation x makeup) — must match what the main path applied for this same track,
            // or the published player starts at a different level than the one it replaces.
            applyLevel(playerEqProcessors[pre], safeVolumeEnabledHint, lastAppliedGain * lastAppliedMakeup, known = lastNormalizedId == player.currentMediaItem?.mediaId)
            // Row 1229 (review 2): the output picked in the app, set before prepare() as the crossfade does with its
            // secondary (CrossfadeEngine), so the published player plays where the speaker cap measures and its
            // AudioTrack is never rebuilt at the swap (row 421).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                preferredDeviceId?.let { id ->
                    runCatching {
                        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                            .find { it.id == id }
                            ?.let { pre.setPreferredAudioDevice(it) }
                    }
                }
            }
            pre.prepare()
            instantVideoPlayer = pre
            instantVideoPlayerId = id
            instantVideoPlayerUrl = url
            instantVideoPreparedAtPosMs = pos
            Timber.tag(TAG).d("Instant-video pre-player preparing for $id @ $pos ms")
            return true
        } catch (e: Exception) {
            // Speculative only — never let a failed prepare leak a player or the factory registration.
            Timber.tag(TAG).w(e, "Instant-video pre-prepare failed (normal path unaffected)")
            instantSwapItems.clear()
            instantVideoPlayer = null
            instantVideoPlayerId = null
            instantVideoPlayerUrl = null
            pre?.let { p ->
                p.removeListener(instantVideoPlayerListener)
                playerSilenceProcessors.remove(p)
                playerNormProcessors.remove(p)
                playerLimiterProcessors.remove(p)
                playerEqProcessors.remove(p)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
                runCatching { p.release() }
            }
            return false
        }
    }

    /**
     * INSTANT VIDEO SWAP fast path (called ONLY from toggleVideoMode, audio→video direction). Publishes
     * the pre-prepared player exactly like performCrossfadeSwap publishes the crossfade secondary:
     * seek to the LIVE position first, adopt the live queue, swap the player reference, republish
     * [_playerFlow] (the UI re-attaches the TextureView to the new player), move the MediaSession,
     * restore volume/play state, then release the old player. Returns true only when fully published;
     * ANY doubt (gates below, or any pre-commit exception) releases the pre-player and returns false so
     * the caller falls through to the EXISTING swapToVideo path unchanged.
     */
    internal fun tryInstantVideoSwap(): Boolean {
        if (!INSTANT_VIDEO_SWAP_ENABLED) return false
        val pre = instantVideoPlayer ?: return false
        val id = instantVideoPlayerId
        val url = instantVideoPlayerUrl
        // --- Swap-time health gates (ANY failure → release + normal path) ---
        val old = player
        val item = old.currentMediaItem
        if (id == null || url == null || item == null || item.mediaId != id ||
            isCrossfading || fadingPlayer != null || secondaryPlayer != null ||
            pre.playbackState != Player.STATE_READY ||
            pre.currentMediaItem?.mediaId != id ||
            // Owner 2026-10-20: a pre-player built before the song audio of this id was refused holds a video-only
            // source whose merged audio half would fail; only a muxed one may be published.
            !SongModePlanning.cachedVideoUsable(
                SongModeAvailability.isBlocked(id),
                id in videoCoordinator.newPipeMuxedVideoIds,
            )
        ) {
            releaseInstantVideoPlayer("swap gates failed (not READY / track changed / crossfade live)")
            return false
        }
        val livePos = old.currentPosition
        val buffered = runCatching { pre.bufferedPosition }.getOrDefault(0L)
        // Lazy position sync: valid only inside the window the paused pre-player actually buffered.
        if (livePos < instantVideoPreparedAtPosMs ||
            livePos + INSTANT_VIDEO_MIN_BUFFER_AHEAD_MS > buffered
        ) {
            releaseInstantVideoPlayer("live position outside pre-buffered window")
            return false
        }
        // MED (shuffle order): the instant path rebuilds the queue in TIMELINE order (addMediaItems around
        // the current period), which does NOT carry the live shuffle order. With shuffle ON, skip the fast
        // path entirely and let the normal swapToVideo path — which keeps the running player and its shuffle
        // order intact — handle the toggle instead.
        if (old.shuffleModeEnabled) {
            releaseInstantVideoPlayer("shuffle enabled — preserve order via normal path")
            return false
        }
        var committed = false
        return try {
            // ---- PRE-COMMIT (old player untouched; a throw here falls back with zero side effects) ----
            val playing = old.playWhenReady
            pre.seekTo(livePos) // keyframe-aligned (CLOSEST_SYNC since prepare), same as swapToVideo's seek
            pre.setSeekParameters(androidx.media3.exoplayer.SeekParameters.DEFAULT)
            // Adopt the LIVE queue around the already-playing period (addMediaItems never rebuilds it),
            // so the published player has the exact up-to-date queue — no stale-copy divergence.
            val curIdx = old.currentMediaItemIndex
            if (curIdx > 0) {
                pre.addMediaItems(0, (0 until curIdx).map { old.getMediaItemAt(it) })
            }
            if (curIdx + 1 < old.mediaItemCount) {
                pre.addMediaItems((curIdx + 1 until old.mediaItemCount).map { old.getMediaItemAt(it) })
            }
            pre.repeatMode = old.repeatMode
            pre.shuffleModeEnabled = old.shuffleModeEnabled
            // Audit phase 1 (2026-12-17): keep the user's tempo/pitch, as the crossfade swap does (CrossfadeEngine).
            pre.playbackParameters = old.playbackParameters
            // Hand the registration over to the normal video bookkeeping, exactly as swapToVideo does —
            // from here on, transitions / exitVideoMode / error recovery see the standard video state.
            val state = instantSwapItems.remove(id)
                ?: VideoModeCoordinator.VideoTrackState(url, item.localConfiguration?.uri?.toString(), id in videoCoordinator.newPipeMuxedVideoIds)
            videoCoordinator.videoModeItems[id] = state
            videoModeMediaId = id
            videoModeOriginalUri = state.originalAudioUri
            videoModeIsMuxedPodcast = state.isMuxedPodcast

            // HIGH fix: unconditionally re-assert the CURRENT Safe Volume state onto the pre-player right
            // before publish (mirrors the per-track re-assert at ~line 2801). This guarantees the published
            // player is level-identical to the running one at the swap instant — never a mid-song level jump
            // even if lastAppliedGain / the Safe Volume toggle changed between pre-prepare and this swap.
            applyLevel(playerEqProcessors[pre], safeVolumeEnabledHint, lastAppliedGain * lastAppliedMakeup, known = lastNormalizedId == player.currentMediaItem?.mediaId)

            // ---- COMMIT: publish (mirrors performCrossfadeSwap's swap block) ----
            committed = true
            instantVideoPlayer = null
            instantVideoPlayerId = null
            instantVideoPlayerUrl = null
            instantVideoPreparedAtPosMs = 0L
            old.removeListener(this)
            pre.removeListener(instantVideoPlayerListener)
            pre.addListener(this)
            player = pre
            _playerFlow.value = pre // UI (PlayerVideoSurface/MiniPlayer/PiP) re-attaches the surface here
            currentEqProcessor = playerEqProcessors[pre]
            try {
                (mediaSession as MediaSession).player = pre
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Instant-video swap: failed to swap player in MediaSession")
            }
            pre.volume = if (isMuted.value) 0f else playerVolume.value
            pre.playWhenReady = playing
            _videoMode.value = true
            videoCoordinator.pauseOfflineDownloadsForVideoPlayback()
            _videoUrl.value = url
            // Old player: silence, detach its surface, full release (mirrors cleanupCrossfade's teardown).
            // NO clearMediaItems: redundant before release() and races media3 transition eval (CRASH_REPORTS #2/#5).
            runCatching {
                old.volume = 0f
                old.stop()
                old.clearVideoSurface()
            }
            playerSilenceProcessors.remove(old)
            playerNormProcessors.remove(old)
            playerLimiterProcessors.remove(old)
            playerEqProcessors.remove(old)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
            runCatching { old.release() }
            syncAudioEffectSessions() // row 723: external equalizers move from the released player's session to pre's
            videoSwapMark("INSTANT swap published (pre-prepared dual player)")
            swapLogPath("instant")
            true
        } catch (e: Exception) {
            if (!committed) {
                // Nothing was published — undo any bookkeeping and fall back to the normal path.
                videoCoordinator.videoModeItems.remove(id)
                videoModeMediaId = null
                videoModeOriginalUri = null
                releaseInstantVideoPlayer("exception before publish: ${e.message}")
                false
            } else {
                // Already published; the new player IS the player. Log and carry on (normal video mode).
                Timber.tag(TAG).e(e, "Instant-video swap: post-publish exception (continuing on new player)")
                reportException(e)
                true
            }
        }
    }

    /** Release the speculative pre-player + its processor bookkeeping + the factory registration.
     *  No-op when nothing is prepared. Never touches the main player, crossfade, or video state. */
    private fun releaseInstantVideoPlayer(reason: String) {
        val pre = instantVideoPlayer
        instantVideoPlayer = null
        instantVideoPlayerId = null
        instantVideoPlayerUrl = null
        instantVideoPreparedAtPosMs = 0L
        instantSwapItems.clear()
        if (pre == null) return
        Timber.tag(TAG).d("Instant-video pre-player released: $reason")
        pre.removeListener(instantVideoPlayerListener)
        playerSilenceProcessors.remove(pre)
        playerNormProcessors.remove(pre)
        playerLimiterProcessors.remove(pre)
        playerEqProcessors.remove(pre)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
        runCatching {
            pre.stop()
            // NO clearMediaItems: redundant before release() and races media3 transition eval (CRASH_REPORTS #2/#5).
            pre.release()
        }
    }

    /** Full teardown: cancel any pending pre-prepare AND release the pre-player. Called on sheet collapse,
     *  track transition, network→metered, video-on via the normal path, crossfade preload, destroy. */
    internal fun teardownInstantVideoSwap(reason: String, keepOnDemandEntry: Boolean = false) {
        instantVideoPrepareJob?.cancel()
        instantVideoPrepareJob = null
        // Row 1048: the speculative gates (sheet collapsed, screen off, network) leave the entry the user asked for alone —
        // cancelled, it neither published nor rebuilt (video mode on, sound only); it ends by itself within
        // SEAMLESS_VIDEO_READY_TIMEOUT_MS, published or rebuilt.
        if (keepOnDemandEntry && seamlessEntryJob?.isActive == true) return
        // An on-demand entry that is still waiting for its player must not publish (nor fall back) after this.
        seamlessEntryJob?.cancel()
        seamlessEntryJob = null
        releaseInstantVideoPlayer(reason)
    }

    // ── SEAMLESS FIRST ENTRY INTO VIDEO ───────────────────────────────────────────────────────────────
    // Owner 2026-10-18: «el primer cambio de música a modo vídeo hay un corte… después cambio entre vídeo y canción y ya
    // no hay cortes (online)». Every later toggle is soft (video renderer on/off, no rebuild) — only the FIRST entry rebuilt
    // the playing item (replaceMediaItem + prepare(): the audio halts while the merged video+audio source refills) whenever
    // the speculative pre-player was not ready, which depends on a chain of gates (a video song, URL already resolved,
    // unmetered, capable tier, no battery saver, sheet open long enough…). This is the same publish, but ON DEMAND: the
    // audio keeps playing from the running player while a muted pre-player buffers the merged source; the moment it holds
    // enough audio AND video it is published exactly like the instant swap. Any doubt (not ready in time, shuffle, crossfade,
    // casting, a paused player…) falls back to the rebuild, byte-identical to before.
    private var seamlessEntryJob: Job? = null

    /**
     * Returns true when this took over (the caller must NOT rebuild now: [onFallback] runs the rebuild later if the
     * pre-player never becomes publishable); false = not eligible, the caller rebuilds synchronously as it always did.
     */
    internal fun beginSeamlessVideoSwap(id: String, url: String, isMuxed: Boolean, onFallback: () -> Unit): Boolean {
        if (!INSTANT_VIDEO_SWAP_ENABLED || !SEAMLESS_VIDEO_ENTRY_ENABLED) return false
        val old = player
        val item = old.currentMediaItem ?: return false
        if (item.mediaId != id || id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return false
        if (castConnectionHandler?.isCasting?.value == true) return false
        if (isCrossfading || fadingPlayer != null || secondaryPlayer != null) return false
        // The instant publish rebuilds the queue in timeline order and does not carry a shuffle order.
        if (old.shuffleModeEnabled) return false
        // A buffering / idle / paused player is exactly when the plain rebuild is inaudible or the safe one.
        if (old.playbackState != Player.STATE_READY || !old.playWhenReady) return false
        // The merged source needs the item's normal AUDIO uri to merge back in.
        val origUri = item.localConfiguration?.uri?.toString() ?: return false
        seamlessEntryJob?.cancel()
        releaseInstantVideoPlayer("seamless entry replaces the speculative pre-player")
        seamlessEntryConnectivityFailed = false
        if (!prepareInstantPlayer(item, id, url, origUri, isMuxed)) return false
        swapLogPath("seamless")
        seamlessEntryJob = scope.launch {
            val deadline = android.os.SystemClock.elapsedRealtime() + SEAMLESS_VIDEO_READY_TIMEOUT_MS
            var published = false
            while (isActive && android.os.SystemClock.elapsedRealtime() < deadline) {
                val pre = instantVideoPlayer
                if (pre == null || player.currentMediaItem?.mediaId != id) break
                val livePos = player.currentPosition
                // Same window tryInstantVideoSwap demands, so its gate passes the moment we try it.
                val ready = pre.playbackState == Player.STATE_READY &&
                    runCatching { pre.bufferedPosition }.getOrDefault(0L) >= livePos + INSTANT_VIDEO_MIN_BUFFER_AHEAD_MS + 500L
                if (ready) {
                    published = tryInstantVideoSwap()
                    break
                }
                delay(60)
            }
            if (!published && isActive) {
                releaseInstantVideoPlayer("seamless entry not ready in time")
                Timber.tag("VideoSwap").i("audio -> video: seamless entry fell back to the rebuild")
                onFallback()
            }
        }
        return true
    }

    // ── SOFT VIDEO EXIT ───────────────────────────────────────────────────────────────────────────────
    // Owner 2026-10-15 (third report, rows 148/247): «cuando cambio entre música y vídeo o viceversa no es tan
    // rápido como YouTube Music». Going Video → Song used to REBUILD the track: replaceMediaItem(audio URI) +
    // prepare() on the running item — a new source, a new period, the audio halts and refills its start gate.
    // YouTube Music does not rebuild anything: it stops drawing the picture and the audio carries on.
    //
    // The same here. In video mode the current item is a MergingMediaSource (video-only + the app's normal audio).
    // Disabling the VIDEO track type on the player switches the video renderer off — the decoder is released, the
    // progressive video period stops loading — while the audio sub-source keeps playing without a single dropped
    // sample. Song → Video again just re-enables the track type: no resolve, no rebuild, audio never stops.
    //
    // The item keeps its video URI while it is "soft"; that is why the soft state is SHORT-LIVED and every other
    // moment rebuilds the plain audio source exactly like the old exit did:
    //  · another track becomes current (applyAutoAdvanceSideEffects),
    //  · playback stays paused for [SOFT_VIDEO_PAUSE_RESTORE_DELAY_MS] (a rebuild is inaudible while paused),
    //  · the user enters video again (re-enabled, not rebuilt), a video error, or any hard exitVideoMode().
    // It only applies where the audio sub-source is the app's own (YouTube video-only + merged audio): a muxed
    // stream carries LOWER-quality audio than the normal one, so those keep the rebuild.
    @Volatile internal var softVideoId: String? = null
    private var softVideoPlayer: ExoPlayer? = null
    private var softVideoPauseJob: Job? = null

    private fun ExoPlayer.setVideoRendererDisabled(disabled: Boolean) {
        trackSelectionParameters = trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }

    /** Video → Song without a rebuild. Returns true only when the video renderer is off and the item stays put. */
    internal fun trySoftVideoExit(): Boolean {
        val p = player
        val id = p.currentMediaItem?.mediaId ?: return false
        val state = videoCoordinator.videoModeItems[id] ?: return false
        if (!VideoModePlanning.softExitAllowed(
                enabled = SOFT_VIDEO_EXIT_ENABLED,
                isMuxedPodcast = state.isMuxedPodcast,
                hasSeparateAudioSource = state.originalAudioUri != null,
                isMuxedStream = id in videoCoordinator.newPipeMuxedVideoIds,
                // An exported video (local MP4, offline): its audio is the best one, so no rebuild is needed to leave it.
                isLocalExportedFile = videoCoordinator.exportedMuxedVideoUri(id)?.let { it == state.videoUrl } == true,
                // The playing item is THE tracked video item, nothing else is pre-built.
                onlyCurrentItemTracked = videoModeMediaId == id && videoCoordinator.videoModeItems.size == 1,
                crossfadeLive = isCrossfading || fadingPlayer != null || secondaryPlayer != null,
                casting = castConnectionHandler?.isCasting?.value == true,
                // A buffering / errored / idle player is exactly when the rebuild path is the safe one.
                playerReady = p.playbackState == Player.STATE_READY,
            )
        ) return false
        return try {
            p.setVideoRendererDisabled(true)
            softVideoId = id
            softVideoPlayer = p
            Timber.tag("VideoSwap").i("video -> audio: soft (video renderer off, audio untouched)")
            true
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Soft video exit failed — using the rebuild path")
            softVideoId = null
            softVideoPlayer = null
            runCatching { p.setVideoRendererDisabled(false) }
            false
        }
    }

    /** Song → Video on an item that is still soft: re-enable the video track, no resolve, no rebuild. */
    internal fun trySoftVideoReenter(): Boolean {
        val id = softVideoId ?: return false
        val cur = player
        val state = videoCoordinator.videoModeItems[id]
        if (softVideoPlayer !== cur || cur.currentMediaItem?.mediaId != id || state == null ||
            cur.playbackState == Player.STATE_IDLE
        ) {
            hardRestoreSoftVideo("soft re-entry gates failed")
            return false
        }
        return try {
            cur.setVideoRendererDisabled(false)
            softVideoId = null
            softVideoPlayer = null
            softVideoPauseJob?.cancel()
            softVideoPauseJob = null
            videoModeMediaId = id
            videoModeOriginalUri = state.originalAudioUri
            videoModeIsMuxedPodcast = state.isMuxedPodcast
            _videoMode.value = true
            _videoUrl.value = state.videoUrl
            videoCoordinator.pauseOfflineDownloadsForVideoPlayback()
            videoCoordinator.scheduleVideoStuckRecoveryCheck()
            Timber.tag("VideoSwap").i("audio -> video: soft re-entry (video renderer back on, no rebuild)")
            swapLogPath("soft")
            true
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Soft video re-entry failed — using the normal path")
            hardRestoreSoftVideo("soft re-entry exception")
            false
        }
    }

    /** Drop the soft state WITHOUT touching the queue (the caller rebuilds, e.g. the hard [exitVideoMode]). */
    internal fun clearSoftVideoState() {
        val pl = softVideoPlayer
        softVideoId = null
        softVideoPlayer = null
        softVideoPauseJob?.cancel()
        softVideoPauseJob = null
        if (pl != null) runCatching { pl.setVideoRendererDisabled(false) }
    }

    /** Leave the soft state the old way: video renderer back on and the item rebuilt as plain audio. */
    internal fun hardRestoreSoftVideo(reason: String) {
        if (softVideoId == null) return
        clearSoftVideoState()
        Timber.tag("VideoSwap").i("soft video item rebuilt as audio (%s)", reason)
        videoCoordinator.restoreVideoTracksExcept(null)
    }

    /** Pause/resume bookkeeping for a soft item: a long pause is the moment to rebuild it, silently. */
    private fun scheduleSoftVideoRestoreOnPause(playWhenReady: Boolean) {
        if (softVideoId == null) return
        softVideoPauseJob?.cancel()
        softVideoPauseJob = null
        if (playWhenReady) return
        softVideoPauseJob = scope.launch {
            delay(SOFT_VIDEO_PAUSE_RESTORE_DELAY_MS)
            if (softVideoId != null && !player.playWhenReady) hardRestoreSoftVideo("paused")
        }
    }

    // ── Video ↔ Song timing (release-safe): the swap's wall-clock cost, durations only — no ids, no titles. ──
    @Volatile private var swapLogT0 = 0L
    @Volatile private var swapLogDirection = ""
    @Volatile private var swapLogPathValue = "rebuild"

    /** Which route the armed audio→video swap took: soft | instant | rebuild | rebuild+resolve. */
    internal fun swapLogPath(path: String) {
        swapLogPathValue = path
    }

    internal fun swapLogStart(direction: String) {
        swapLogT0 = android.os.SystemClock.elapsedRealtime()
        swapLogDirection = direction
    }

    /** [direction] must match the armed one, so a stale window never logs another swap's end. */
    internal fun swapLogDone(direction: String, path: String) {
        val t0 = swapLogT0
        if (t0 == 0L || swapLogDirection != direction) return
        swapLogT0 = 0L
        val ms = android.os.SystemClock.elapsedRealtime() - t0
        if (ms in 0..30_000) Timber.tag("VideoSwap").i("%s via %s took %d ms", direction, path, ms)
    }

    // Video mode is INTEGRATED into the main player: the current track's source is swapped to its muxed
    // (video+audio) stream (via [videoDataSourceFactory]) and rendered on the main player's TextureView.
    // One engine → background audio, native transport/seek, no double audio. Other tracks stay audio.
    private fun createMediaSourceFactory(): androidx.media3.exoplayer.source.MediaSource.Factory {
        val default = DefaultMediaSourceFactory(
            createDataSourceFactory(),
            androidx.media3.extractor.DefaultExtractorsFactory()
        ).setLoadErrorHandlingPolicy(
            StreamLoadErrorPolicy { key ->
                // Audio only: a video load keeps the fatal path it has today.
                if (key.startsWith("yt-video-")) return@StreamLoadErrorPolicy false
                // No itag to compare the fresh link with = no in-place retry (the fatal path re-reads the header).
                val itag = songUrlCache[key]?.url
                    ?.let { runCatching { android.net.Uri.parse(it).getQueryParameter("itag") }.getOrNull() }
                    ?: return@StreamLoadErrorPolicy false
                // Row 1450: the client the refused link names (`c=`, e.g. VISIONOS from the extractor); never the query itself.
                val refusedClient = songUrlCache[key]?.url
                    ?.let { runCatching { android.net.Uri.parse(it).getQueryParameter("c") }.getOrNull() }
                // Row 1452: who gave the refused link (unknown = the extractor, as in row 1450). A refused /player link must not
                // force the retry onto another /player link and skip the extractor that may work.
                val refusedFromNewPipe = songUrlCache[key]?.fromNewPipe != false
                // Row 1490: a refused, unexpired /player link takes its client out of this id's audio cascade, so the retry
                // below asks the next client instead of the one that was just refused.
                // Row 1572 (owner's log, 2.0.76-beta3: one song's ANDROID_VR link refused 5 times in a row, never rotated): the same
                // client's fresh link refused again within a minute is that client's refusal, whatever the epoch or expiry said.
                val nowMs = android.os.SystemClock.elapsedRealtime()
                val refusedAgain = !refusedFromNewPipe && refusedClient != null &&
                    freshLinkRefusals.put(key, refusedClient to nowMs)
                        ?.let { (client, at) -> client == refusedClient && nowMs - at < 60_000L } == true
                if (freshLinkRefusals.size > 256) freshLinkRefusals.clear()
                if (!refusedFromNewPipe && refusedClient != null && (refusedAgain ||
                    (songUrlCache[key]?.expiresAt ?: 0L) > System.currentTimeMillis() &&
                    // Row 1541: asked on this network; a link from before a network change is refused for its IP, not its client.
                    songUrlCache[key]?.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value)
                ) iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals.note(key, refusedClient)
                songUrlCache.remove(key)
                deadLinkItags[key] = itag to android.os.SystemClock.elapsedRealtime()
                // Row 1450: the retry below takes YouTube's own link, not another extractor link of the kind just refused.
                if (refusedFromNewPipe) iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.refusedInPlace(key)
                Timber.tag(TAG).i(
                    "DEAD_URL_REFRESH id=%s c=%s itag=%s retry=%s",
                    key, refusedClient ?: "-", itag, if (refusedFromNewPipe) "player_link" else "fresh",
                )
                true
            },
        )
        val videoFactory = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(videoDataSourceFactory)
        return object : androidx.media3.exoplayer.source.MediaSource.Factory {
            override fun getSupportedTypes(): IntArray = default.supportedTypes
            override fun setDrmSessionManagerProvider(
                provider: androidx.media3.exoplayer.drm.DrmSessionManagerProvider
            ): androidx.media3.exoplayer.source.MediaSource.Factory {
                default.setDrmSessionManagerProvider(provider); return this
            }
            override fun setLoadErrorHandlingPolicy(
                policy: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
            ): androidx.media3.exoplayer.source.MediaSource.Factory {
                default.setLoadErrorHandlingPolicy(policy); return this
            }
            override fun createMediaSource(
                mediaItem: MediaItem
            ): androidx.media3.exoplayer.source.MediaSource {
                // Video mode: the track's item URI was set (swapToVideo for the current track, or
                // prebuildNextVideoItem for an UPCOMING one) to an adaptive VIDEO-ONLY HD stream. MERGE it
                // with the track's normal AUDIO source (resolved from the original URI via the
                // default/ResolvingDataSource factory) → HD video + the app's normal audio, synced on the
                // same video timeline, no double audio. clipDurations tolerates a tiny end-of-stream length
                // difference between the two streams.
                //
                // Keyed off the SET/MAP (not the single videoModeMediaId) so ANY tracked video item builds a
                // video source — including a pre-built next item that becomes current with NO swap on the
                // running track. The video URI on the item is used DIRECTLY by videoFactory (plain OkHttp), so
                // it is never overwritten by the audio ResolvingDataSource (keyed on the mediaId) — that
                // overwrite is exactly why the earlier "pre-swap the next item" attempt built it audio-only.
                // The ResolvingDataSource only ever resolves the SEPARATE merged audio sub-source below.
                // INSTANT VIDEO SWAP pre-prepare: the speculative registration lives in a SEPARATE map and
                // only applies when the item's URI IS the registered video URL — true only for the
                // pre-player's own item. The main player's audio item keeps its audio URI, so an audio-path
                // rebuild of the same id can never match → the audio pipeline is byte-identical (and with
                // the feature idle both maps miss, falling straight through to the default factory).
                val vstate = videoCoordinator.videoModeItems[mediaItem.mediaId]
                    ?: instantSwapItems[mediaItem.mediaId]?.takeIf {
                        it.videoUrl == mediaItem.localConfiguration?.uri?.toString()
                    }
                if (vstate != null) {
                    val videoSource = videoFactory.createMediaSource(mediaItem)
                    val origUri = vstate.originalAudioUri
                    // Merge a separate audio source ONLY for genuinely video-only streams (YouTube). A muxed
                    // podcast already has audio — merging would add a redundant/conflicting 2nd audio track.
                    if (origUri != null && !vstate.isMuxedPodcast) {
                        val audioItem = mediaItem.buildUpon().setUri(origUri).build()
                        val audioSource = default.createMediaSource(audioItem)
                        return androidx.media3.exoplayer.source.MergingMediaSource(
                            false, true, videoSource, audioSource
                        )
                    }
                    return videoSource
                }
                return default.createMediaSource(mediaItem)
            }
        }
    }

    private fun createRenderersFactory(
        silenceProcessor: iad1tya.echo.music.playback.audio.SilenceDetectorAudioProcessor,
        eqProcessor: CustomEqualizerAudioProcessor,
        normProcessor: iad1tya.echo.music.eq.audio.NormalizationGainAudioProcessor,
        limiterProcessor: iad1tya.echo.music.eq.audio.TruePeakLimiterAudioProcessor,
        djFilter: iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor,
        highFrequencyRestorer: iad1tya.echo.music.playback.audio.HighFrequencyRestorationAudioProcessor,
    ) =
        object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ) = run {
                // Float (32-bit) output is the pure path, but on genuinely low-end/TV/low-RAM devices some
                // weak audio HALs mis-handle float output and play back accelerated/pitched-up. Fall back to
                // the integer path there — same low-end signal as the buffer profile in createExoPlayer. Keep
                // float ON for MID/HIGH.
                // NOTE: the media3 `enableFloatOutput` param is always false here (this factory never calls
                // setEnableAudioFloatOutput), so gating on it would disable float everywhere and break the
                // 32-bit path on capable devices. Gate on the RAW HARDWARE tier instead: float ON unless the
                // hardware is genuinely low-end. Deliberately NOT gated on High-Performance Mode / effectiveTier
                // — perf mode is a memory/decode saver and must NOT strip 32-bit float audio fidelity (a MID/HIGH
                // device with perf mode manually ON keeps float).
                val rawTier = iad1tya.echo.music.utils.DeviceCapabilities.tier(this@MusicService)
                val isLowRamDevice =
                    (this@MusicService.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true
                val lowEnd = rawTier == iad1tya.echo.music.utils.DeviceTier.LOW ||
                    rawTier == iad1tya.echo.music.utils.DeviceTier.ULTRA ||
                    isLowRamDevice
                // PLAN A3 gate for the 16-bit float takeover, evaluated by the sink once per configure (the
                // playback thread, i.e. per track): the "Procesado en 32 bits" switch AND no Listen Together
                // room. In a room the guest corrects drift by nudging the speed (rows 261/262); a float
                // route would have to revert on the first nudge, so it is never taken there. If the room
                // state cannot be read, assume a room: the int16 chain is the conservative answer.
                // Row 902: «Modo Fidelidad» keeps 16-bit tracks 16-bit (a 16-bit bit-perfect mixer must match them).
                val float16Allowed: () -> Boolean = {
                    float32ProcessingHint && !fidelityModeHint &&
                        !runCatching { listenTogetherManager.isInRoom }.getOrDefault(true)
                }
                // Row 903: hi-res may leave float for Sonic when tempo/pitch are moved — never under «Modo
                // Fidelidad» (tempo stays 1.0 there) nor in a room (each speed nudge would re-create the
                // AudioTrack; an unreadable room state counts as a room). Read per configure / per change.
                val hiResTempoAllowed: () -> Boolean = {
                    !fidelityModeHint && !runCatching { listenTogetherManager.isInRoom }.getOrDefault(true)
                }
                val delegateSink = DefaultAudioSink
                    .Builder(this@MusicService)
                    .setEnableFloatOutput(!lowEnd)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessorChain(
                        DefaultAudioSink.DefaultAudioProcessorChain(
                            highFrequencyRestorer, // row 1200: first, on the decoder's own output (its cutoff is measured there)
                            silenceProcessor,
                            djFilter, // row 1180: before the EQ, whose -1 dBFS limiter must follow the filter
                            eqProcessor,
                            normProcessor,
                            limiterProcessor
                        )
                    ).build()
                // SINK-LEVEL silence tap: DefaultAudioSink routes the hi-res FLOAT pipeline AROUND the
                // custom processor chain (bytecode-verified), so on 24-bit content the silence detector was
                // never fed — long silent tails on the owner's Lossless path kept producing dead gaps. This
                // wrapper measures the sink's INPUT (any PCM: 16-bit or float) before delegating.
                // Measure-only on a DUPLICATE buffer (independent position/order — the original is never
                // touched); the processor itself no-ops when the in-chain path already feeds it. handleBuffer
                // is re-called with the SAME buffer until consumed, so only the not-yet-measured region is
                // fed (identity + high-water mark) — re-measuring would inflate the silence counters.
                // HI-RES DSP RESCUE (same root cause, second half): the float branch skips the chain for the
                // WHOLE chain, not just the silence detector — so on hi-res the 10-band EQ, its preamp, the
                // de-esser, Safe Volume and the -1 dBFS limiter (all inside CustomEqualizerAudioProcessor)
                // never ran either, while the EQ screen kept drawing its curve. Verified from the media3
                // 1.10.1 bytecode: DefaultAudioSink.configure builds its pipeline as
                //   addAll(availableAudioProcessors)                     // [trimming, channelMapping]
                //   if (shouldUseFloatOutput(pcmEncoding)) { add(toFloatPcm); goto BUILD }   // <-- skips below
                //   add(toInt16Pcm); add(audioProcessorChain.getAudioProcessors())           // ONLY call site
                // and shouldUseFloatOutput = enableFloatOutput && Util.isEncodingHighResolutionPcm(enc)
                // (24-bit / 32-bit / float, either endianness). So when the sink is about to take that branch
                // we run the chain HERE instead, in 32-bit float — which is Superpowered's native domain
                // (SuperpoweredBridge.processAudio's encoding==4 path skips the short<->float conversions the
                // 16-bit path pays) — and hand the sink float, exactly what its own toFloatPcm would have
                // produced. Nothing is downsampled: 24-bit ints are exact in a float32 mantissa.
                object : androidx.media3.exoplayer.audio.ForwardingAudioSink(delegateSink) {
                    private var tapEncoding = C.ENCODING_INVALID
                    private var tapSampleRate = 0
                    private var tapChannels = 0
                    private var tapLastBuffer: java.nio.ByteBuffer? = null
                    private var tapMeasuredEnd = -1
                    /** Row 1201: «Forma de onda» bar. Reads this sink's input; a no-op unless that style is selected. */
                    private val waveTap = iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.tapFor(silenceProcessor)
                    /** Row 1229: player.volume × the phone-speaker cap, set on the AudioTrack (after its buffer). */
                    private val speakerCapVolume = iad1tya.echo.music.playback.audio.SpeakerVolumeCap.SinkVolume()

                    /** Row 1229: called by this thread's own sink calls (every render loop while playing); no timer. */
                    private fun followSpeakerCap() {
                        speakerCapVolume.onTick(speakerVolumeCapGain, android.os.SystemClock.elapsedRealtime())
                            ?.let { super.setVolume(it) }
                    }

                    /** Non-null only while the delegate would take its float branch: the custom chain,
                     *  driven from here because the sink refuses to. Null = the sink's own int16 pipeline
                     *  owns the chain (unchanged, proven path) or this is a passthrough/offload stream. */
                    private var hiResDsp: androidx.media3.common.audio.AudioProcessingPipeline? = null
                    private var hiResPtUs = 0L
                    private var hiResAccessUnits = 0
                    private var hiResEosQueued = false

                    /** Zero-length little-endian PCM buffer (see dspActivationPending). */
                    private val emptyPcm: java.nio.ByteBuffer =
                        java.nio.ByteBuffer.allocateDirect(0).order(java.nio.ByteOrder.LITTLE_ENDIAN)

                    // ── PLAN A3: 16-bit float takeover (route FLOAT_TAKEOVER_16BIT, opt-in, default OFF) ──
                    // All of this runs on the playback thread (configure / handleBuffer / setPlaybackParameters
                    // are all called by the audio renderer), so none of it needs to be volatile.
                    /** Route chosen by the last configure — see SinkDspRouting. Drives the revert and the log. */
                    private var route = iad1tya.echo.music.playback.audio.SinkDspRouting.Route.PASSTHROUGH
                    /** The renderer's ORIGINAL (16-bit) config of the current stream: what the revert re-applies. */
                    private var lastSinkConfig: androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig? = null
                    /** What the player last asked for, whether or not the delegate has been told yet. */
                    private var requestedParams: PlaybackParameters = PlaybackParameters.DEFAULT
                    /** Tempo/pitch moved off 1.0 during a 16-bit takeover: hand back to the int16 chain (the
                     *  only place Sonic exists) at the next handleBuffer. Until then the delegate is NOT told —
                     *  its float configuration would reset speed and pitch to DEFAULT (DefaultAudioSink 1.11.1
                     *  applyAudioProcessorPlaybackParametersAndSkipSilence, lines 1704-1712). */
                    private var revertPending = false
                    /** A 16-bit takeover that follows media3's int16 chain must not flush (= switch to float) the
                     *  SHARED EQ processor until the delegate has drained that chain: with tempo at 1.0 the EQ is
                     *  the chain's last active stage, the delegate keeps writing from the EQ's own output
                     *  ByteBuffer, and BaseAudioProcessor.replaceOutputBuffer reuses that same buffer for the
                     *  first float block — the previous song's last milliseconds would be overwritten. */
                    private var dspActivationPending = false
                    /** A route that bypasses the chain follows media3's int16 chain: the delegate still has to
                     *  drain the PREVIOUS track through that chain, which runs the silence detector's in-chain
                     *  queueEndOfStream = that track's EOS trailing snapshot (DefaultAudioSink 1.11.1
                     *  handleBuffer: the pending-configuration block calls drainToEndOfStream first). The tap
                     *  must not feed the new track's first buffer into the shared counter before that, or the
                     *  previous track's snapshot is taken from a counter that already includes the new track
                     *  (loud first buffer → ~0 → its learned tail is erased). So externallyFed stays false
                     *  until handleBuffer has driven that drain with an empty buffer. */
                    private var chainDrainPending = false
                    /** Row 902: this track's AudioTrack format for the bit-perfect USB controller, not told yet.
                     *  Only the CURRENT player's sink tells it (the instant-video pre-player and a crossfade
                     *  secondary configure while another player plays); a sink that becomes current later
                     *  tells it at its next buffer. */
                    private var streamFormatToReport: iad1tya.echo.music.playback.audio.BitPerfectMixer.StreamFormat? = null
                    private var streamReportPending = false
                    /** Row 902: under «Modo Fidelidad», a new format that follows another stream is reported only
                     *  once the delegate has played that stream out and switched (gapless: configure runs while
                     *  the previous track's last ~0.5 s is still in the AudioTrack). Same empty-buffer drain as
                     *  chainDrainPending, on the first handleBuffer after configure only. */
                    private var streamReportAwaitsDrain = false

                    private fun reportStreamFormatIfCurrent() {
                        if (eqProcessor !== currentEqProcessor) return
                        streamReportPending = false
                        bitPerfectUsb.onStreamFormat(streamFormatToReport)
                    }

                    // media3 1.11 (row 335): the (Format, Int, IntArray?) overload is now FINAL and funnels
                    // into this one; the decision and the takeover below are unchanged.
                    override fun configure(
                        audioSinkConfig: androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig,
                    ) {
                        val inputFormat = audioSinkConfig.format
                        // Row 1200 (review 2): the period this stream starts; it decides the track on both routes.
                        highFrequencyRestorer.onSinkConfigured(audioSinkConfig.mediaPeriodId?.periodUid)
                        tapEncoding = inputFormat.pcmEncoding
                        tapSampleRate = inputFormat.sampleRate
                        tapChannels = inputFormat.channelCount
                        tapLastBuffer = null
                        tapMeasuredEnd = -1

                        // Mirror of DefaultAudioSink.configure's own decision, now in SinkDspRouting (pure,
                        // JVM-tested). Hi-res guards are EXACTLY the ones that shipped, in order:
                        //  - !lowEnd            : matches setEnableFloatOutput(!lowEnd) above.
                        //  - AUDIO_RAW          : the sink only builds a processor pipeline for raw PCM;
                        //                         encoded passthrough/offload has no chain at all.
                        //  - highResolutionPcm  : the exact predicate that makes the sink skip the chain.
                        //  - outputChannels null: a channel map keeps ChannelMappingAudioProcessor active,
                        //                         which is 16-bit-only — leave that (already broken upstream
                        //                         on float) exactly as it behaves today.
                        // PLAN A3 adds FLOAT_TAKEOVER_16BIT on top (little-endian 16-bit only), gated by the
                        // "Procesado en 32 bits" switch, no Listen Together room, and tempo/pitch at 1.0 —
                        // read HERE, i.e. once per configuration (= per track), never per buffer.
                        val previousRoute = route
                        // Row 902: a stream is still configured (reset() clears it): the delegate drains it first.
                        val followsStream = lastSinkConfig != null
                        var newRoute = iad1tya.echo.music.playback.audio.SinkDspRouting.route(
                            isRaw = androidx.media3.common.MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType,
                            pcmEncoding = inputFormat.pcmEncoding,
                            lowEnd = lowEnd,
                            hasOutputChannelMapping = audioSinkConfig.outputChannelMapping != null,
                            float16Allowed = float16Allowed(),
                            speed = requestedParams.speed,
                            pitch = requestedParams.pitch,
                            hiResTempoAllowed = hiResTempoAllowed(),
                        )
                        var delegateFormat = inputFormat
                        var pipeline: androidx.media3.common.audio.AudioProcessingPipeline? = null
                        var activationDeferred = false
                        if (newRoute == iad1tya.echo.music.playback.audio.SinkDspRouting.Route.HIRES_INT16_FOR_TEMPO) {
                            // Row 903: hand the delegate 16-bit PCM so its int16 chain (EQ + Sonic) runs. The
                            // conversion pipeline is ours alone (no shared processor), so it activates now.
                            val conversion = buildInt16Conversion(inputFormat)
                            if (conversion != null) {
                                pipeline = conversion
                                delegateFormat = inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
                            } else {
                                // Unreachable for linear PCM; never a playback error: today's hi-res path.
                                newRoute = iad1tya.echo.music.playback.audio.SinkDspRouting.Route.FLOAT_TAKEOVER_HIRES
                            }
                        }
                        val takeover16 =
                            newRoute == iad1tya.echo.music.playback.audio.SinkDspRouting.Route.FLOAT_TAKEOVER_16BIT
                        if (iad1tya.echo.music.playback.audio.SinkDspRouting.isTakeover(newRoute)) {
                            // ToFloatPcmAudioProcessor is media3's own converter and self-bypasses when the
                            // input is already float, so a float decoder output costs zero extra work.
                            // normProcessor/limiterProcessor are deliberately NOT here: both are inert stubs
                            // (isActive() == false) that an AudioProcessingPipeline would drop anyway.
                            val built = androidx.media3.common.audio.AudioProcessingPipeline(
                                com.google.common.collect.ImmutableList.of(
                                    highFrequencyRestorer, // row 1200: first here too (16-bit or float in, same format out)
                                    androidx.media3.exoplayer.audio.ToFloatPcmAudioProcessor(),
                                    djFilter, // row 1180: the same filter on the float route, before the EQ's limiter
                                    eqProcessor,
                                ),
                            )
                            val outFormat = try {
                                built.configure(
                                    androidx.media3.common.audio.AudioProcessor.AudioFormat(inputFormat),
                                )
                            } catch (e: androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException) {
                                if (!takeover16) {
                                    throw androidx.media3.exoplayer.audio.AudioSink.ConfigurationException(e, inputFormat)
                                }
                                // 16-bit is an OPTIONAL upgrade: never turn it into a playback error. Unreachable
                                // in practice (ToFloatPcm takes any linear PCM, the EQ takes float), but the
                                // proven int16 chain is always the answer if it ever happens.
                                null
                            }
                            // Only take over when the chain is provably rate/channel/format preserving —
                            // that invariant is what lets handleBuffer forward presentationTimeUs unchanged
                            // and skip any position/latency correction.
                            if (outFormat != null &&
                                outFormat.encoding == C.ENCODING_PCM_FLOAT &&
                                outFormat.sampleRate == inputFormat.sampleRate &&
                                outFormat.channelCount == inputFormat.channelCount
                            ) {
                                // Hi-res: activate now, exactly as before. 16-bit right after media3's int16
                                // chain: defer the activation (see dspActivationPending) to handleBuffer.
                                activationDeferred = takeover16 &&
                                    iad1tya.echo.music.playback.audio.SinkDspRouting.delegateRunsInt16Chain(previousRoute)
                                if (!activationDeferred) {
                                    built.flush() // activates the processors; the pipeline is inert until this
                                }
                                pipeline = built
                                delegateFormat = inputFormat.buildUpon()
                                    .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                                    .build()
                            } else {
                                // Defensive: leave the shared EQ processor in a clean state and fall back to
                                // today's behaviour rather than feeding the sink something it didn't expect.
                                built.reset()
                            }
                        }
                        hiResDsp = pipeline
                        hiResEosQueued = false
                        dspActivationPending = activationDeferred
                        // The Builder has no setFormat: copy every other field explicitly (buffer size,
                        // channel map, timeline + period id, which build() checks for consistency).
                        @Suppress("DEPRECATION")
                        val delegateConfig = if (delegateFormat === inputFormat) {
                            audioSinkConfig
                        } else {
                            androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig.Builder(delegateFormat)
                                .setPreferredBufferSizeOverride(audioSinkConfig.preferredBufferSizeOverride)
                                .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                                .setTimeline(audioSinkConfig.timeline)
                                .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                                .build()
                        }
                        super.configure(delegateConfig)
                        // What actually happened: a refused takeover falls back to what the delegate does with
                        // the unchanged format (hi-res → its float branch without our chain; 16-bit → int16).
                        val effectiveRoute = when {
                            pipeline != null -> newRoute
                            newRoute == iad1tya.echo.music.playback.audio.SinkDspRouting.Route.FLOAT_TAKEOVER_HIRES ->
                                iad1tya.echo.music.playback.audio.SinkDspRouting.Route.DELEGATE_FLOAT_NO_DSP
                            takeover16 -> iad1tya.echo.music.playback.audio.SinkDspRouting.Route.DELEGATE_INT16_CHAIN
                            else -> newRoute
                        }
                        route = effectiveRoute
                        lastSinkConfig = audioSinkConfig
                        // Row 902: the AudioTrack format of this track, for the bit-perfect USB mixer (once per track).
                        streamFormatToReport =
                            iad1tya.echo.music.playback.audio.SinkDspRouting.sinkOutputEncoding(effectiveRoute)?.let { enc ->
                                iad1tya.echo.music.playback.audio.BitPerfectMixer.StreamFormat(
                                    encoding = enc,
                                    sampleRate = inputFormat.sampleRate,
                                    // ImmutableIntArray (Guava): one entry per output channel.
                                    channelCount = audioSinkConfig.outputChannelMapping?.length() ?: inputFormat.channelCount,
                                )
                            }
                        streamReportPending = true
                        streamReportAwaitsDrain = fidelityModeHint && followsStream
                        if (!streamReportAwaitsDrain) reportStreamFormatIfCurrent()
                        // The silence detector is fed in-chain ONLY on media3's int16 pipeline; on every float
                        // route the sink tap is its only feed (SilenceDetectorAudioProcessor.externallyFed).
                        // Coming off the int16 chain, the tap is switched on only after the delegate has
                        // drained it (see chainDrainPending).
                        val bypassed =
                            iad1tya.echo.music.playback.audio.SinkDspRouting.chainBypassedByDelegate(effectiveRoute)
                        chainDrainPending = bypassed &&
                            iad1tya.echo.music.playback.audio.SinkDspRouting.delegateRunsInt16Chain(previousRoute)
                        silenceProcessor.externallyFed = bypassed && !chainDrainPending
                        if (revertPending) {
                            // A tempo/pitch change was withheld from the delegate during the previous stream's
                            // 16-bit takeover and the stream ended before the revert ran. The route above
                            // already honoured it (it read requestedParams); now the delegate hears it too.
                            revertPending = false
                            super.setPlaybackParameters(requestedParams)
                        }
                        // Row 902: the configure above re-ran the processor's onConfigure, which re-applies its
                        // last EQ profile (CustomEqualizerAudioProcessor, eq/ — not edited). Under «Modo
                        // Fidelidad» switch it off again here, on this same thread, before any buffer of the
                        // new configuration reaches it. Idempotent; once per configure (= per track).
                        if (fidelityModeHint) eqProcessor.disable()
                        logAudioPath(
                            inputFormat,
                            delegateFormat,
                            pipeline != null && iad1tya.echo.music.playback.audio.SinkDspRouting.isTakeover(effectiveRoute),
                            effectiveRoute,
                        )
                    }

                    override fun handleBuffer(
                        buffer: java.nio.ByteBuffer,
                        presentationTimeUs: Long,
                        encodedAccessUnitCount: Int,
                    ): Boolean {
                        followSpeakerCap() // row 1229
                        // PLAN A3 revert runs BEFORE the tap: once it hands back to the int16 chain the
                        // detector is fed in-chain, and measuring this buffer here as well would count it twice.
                        // Only on a FRESH renderer buffer: one with nothing left was already queued into the
                        // float pipeline (re-offered because the delegate was full), and reconfiguring with
                        // it would make the delegate start its clock at that buffer's presentationTimeUs —
                        // the START of audio already played — leaving the position one decoder buffer
                        // behind until the next seek (DefaultAudioSink 1.11.1: startMediaTimeUs is set from
                        // the pts of the call that initializes the new output; the 200 ms resync check never
                        // catches it). Such a buffer takes the normal float path below (drain, return true)
                        // and the revert runs on the next buffer, whose pts is exact.
                        if (revertPending && (hiResDsp == null || buffer.hasRemaining()) && !revertToInt16Chain()) {
                            return false
                        }
                        if (chainDrainPending) {
                            // An EMPTY buffer makes the delegate finish its pending configuration first —
                            // drain the previous track through the int16 chain (its in-chain EOS snapshot),
                            // play it out, switch — and it only returns true once that is done
                            // (DefaultAudioSink 1.11.1 handleBuffer: the pending-configuration block runs
                            // before the "empty buffer → return true" check). Costs nothing audible: the same
                            // drain happens anyway on the first real buffer.
                            if (!super.handleBuffer(emptyPcm, presentationTimeUs, 0)) return false
                            chainDrainPending = false
                            silenceProcessor.externallyFed = true
                            if (dspActivationPending) {
                                // PLAN A3 16-bit takeover: only now is the shared EQ processor flushed into
                                // float, so it can no longer overwrite output the delegate is still writing.
                                hiResDsp?.flush()
                                dspActivationPending = false
                            }
                        }
                        if (streamReportAwaitsDrain) {
                            if (!super.handleBuffer(emptyPcm, presentationTimeUs, 0)) return false
                            streamReportAwaitsDrain = false
                        }
                        // Row 902: a sink that became the current player after its configure (instant-video swap,
                        // crossfade swap). One field read per buffer otherwise.
                        if (streamReportPending) reportStreamFormatIfCurrent()
                        runCatching {
                            val start = buffer.position()
                            val end = buffer.limit()
                            val fromPos = if (buffer === tapLastBuffer && tapMeasuredEnd in (start + 1)..end) {
                                tapMeasuredEnd // same buffer re-offered: only the region beyond the mark is new
                            } else {
                                start
                            }
                            if (end > fromPos) {
                                // ALLOCATION GATE (audio thread): duplicate() ran for EVERY buffer of
                                // every song even when measureExternal's own first two lines would
                                // return immediately — which is the normal 16-bit case, where this
                                // processor is already inside the sink's chain. Same two conditions,
                                // checked before the allocation instead of after it; no measurement
                                // changes, and the high-water bookkeeping below is untouched so a
                                // later latch still measures from exactly where it would have.
                                if (silenceProcessor.needsExternalMeasure()) {
                                    val dup = buffer.duplicate()
                                    dup.position(fromPos)
                                    dup.limit(end)
                                    silenceProcessor.measureExternal(dup, tapEncoding, tapSampleRate, tapChannels)
                                }
                                tapLastBuffer = buffer
                                tapMeasuredEnd = end
                            }
                        }
                        // Row 1201: absolute reads only (no copy, no position change); first offer of each timestamp only.
                        if (iad1tya.echo.music.playback.waveseek.WaveSeekTap.enabled) {
                            try {
                                waveTap.record(buffer, presentationTimeUs, tapEncoding, tapSampleRate, tapChannels)
                            } catch (_: RuntimeException) {
                            }
                        }
                        val dsp = hiResDsp
                            ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
                        // (dspActivationPending is resolved by the chainDrainPending block above: it is only
                        // ever set together with it — a 16-bit takeover right after the int16 chain.)
                        // Same drain-then-feed loop DefaultAudioSink runs for its own pipeline. The delegate
                        // is handed the pipeline's OUTPUT buffer (a stable instance until drained, which its
                        // `buffer == inputBuffer` assertion requires) and the timestamp of the input that
                        // produced it — the chain is 1:1 and zero-latency, so that timestamp is exact.
                        while (true) {
                            val pendingOutput = dsp.output
                            if (pendingOutput.hasRemaining()) {
                                if (!super.handleBuffer(pendingOutput, hiResPtUs, hiResAccessUnits)) return false
                                continue
                            }
                            if (!buffer.hasRemaining()) return true
                            val remainingBefore = buffer.remaining()
                            hiResPtUs = presentationTimeUs
                            hiResAccessUnits = encodedAccessUnitCount
                            dsp.queueInput(buffer)
                            // Took nothing and produced nothing: report "not consumed" so the renderer
                            // re-offers the same buffer next cycle instead of spinning on the audio thread.
                            if (buffer.remaining() == remainingBefore) return false
                        }
                    }

                    override fun playToEndOfStream() {
                        followSpeakerCap() // row 1229
                        // FLOAT pipeline never calls the processor's queueEndOfStream (it isn't in the
                        // chain) — mirror the EOS trailing-silence snapshot from here. Idempotent.
                        runCatching { silenceProcessor.markEndOfStreamExternal() }
                        val dsp = hiResDsp
                        if (dsp != null && dsp.isOperational) {
                            if (!hiResEosQueued) {
                                dsp.queueEndOfStream()
                                hiResEosQueued = true
                            }
                            // Drain before the delegate latches end-of-stream. The chain has no tail, so this
                            // is normally a no-op; if the delegate is full we return and get called again.
                            // InitializationException is NOT declared by playToEndOfStream and the renderer
                            // does not catch it here — abandoning the (empty) drain is the only safe answer;
                            // the sink raises its own error on the next cycle.
                            try {
                                while (true) {
                                    val pendingOutput = dsp.output
                                    if (!pendingOutput.hasRemaining()) break
                                    if (!super.handleBuffer(pendingOutput, hiResPtUs, hiResAccessUnits)) return
                                }
                            } catch (e: androidx.media3.exoplayer.audio.AudioSink.InitializationException) {
                                Timber.tag(TAG).e(e, "Hi-res DSP: end-of-stream drain aborted")
                            }
                        }
                        super.playToEndOfStream()
                    }

                    override fun flush() {
                        // Row 1200 (round 2): only the renderer's seek/discontinuity flush comes through here, on both routes.
                        highFrequencyRestorer.onSeek()
                        hiResDsp?.flush()
                        hiResEosQueued = false
                        // The flush above activates a deferred 16-bit pipeline, and it is safe here: the
                        // delegate's flush below drops its output buffer, so nothing still points at the EQ's.
                        dspActivationPending = false
                        // The delegate's flush applies a pending configuration WITHOUT draining the old
                        // pipeline (DefaultAudioSink 1.11.1 flush), so there is no in-chain EOS left to wait
                        // for: the tap feeds the current route from the next buffer on.
                        if (chainDrainPending) {
                            chainDrainPending = false
                            silenceProcessor.externallyFed = true
                        }
                        // Seek/discontinuity: the next buffer is unrelated to the measured region, and the
                        // decoder may hand back the SAME ByteBuffer instance with new content.
                        tapLastBuffer = null
                        tapMeasuredEnd = -1
                        waveTap.onFlush() // row 1201
                        super.flush()
                    }

                    override fun reset() {
                        // Releases the native Superpowered processor, mirroring what the sink's own
                        // pipeline.reset() does for the int16 path. configure() always precedes the next
                        // handleBuffer, so dropping the reference here can only fall back to passthrough.
                        hiResDsp?.reset()
                        hiResDsp = null
                        hiResEosQueued = false
                        dspActivationPending = false
                        chainDrainPending = false
                        // The delegate's output is released too, so the next configure starts from nothing
                        // (no deferred activation needed). revertPending/requestedParams are KEPT on purpose:
                        // a withheld tempo/pitch is handed to the delegate by the next configure.
                        route = iad1tya.echo.music.playback.audio.SinkDspRouting.Route.PASSTHROUGH
                        lastSinkConfig = null
                        tapLastBuffer = null
                        tapMeasuredEnd = -1
                        waveTap.onFlush() // row 1201
                        super.reset()
                    }

                    // Row 1229: every player.volume write (slider, mute, fades, crossfade, sleep timer) arrives here through the
                    // renderer; the cap multiplies in, so no writer has to know about it.
                    override fun setVolume(volume: Float) {
                        super.setVolume(speakerCapVolume.onRequested(volume))
                    }

                    override fun play() {
                        speakerCapVolume.onStart(speakerVolumeCapGain)?.let { super.setVolume(it) } // row 1229
                        super.play()
                    }

                    /** Row 1201: media time = pts − this offset (media3 1.11.1 DefaultAudioSink does the same). */
                    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
                        waveTap.onStreamOffset(outputStreamOffsetUs)
                        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
                    }

                    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
                        requestedParams = playbackParameters
                        if (iad1tya.echo.music.playback.audio.SinkDspRouting.shouldRevert(
                                route, playbackParameters.speed, playbackParameters.pitch,
                                hiResTempoAllowed = hiResTempoAllowed(),
                            )
                        ) {
                            // Tempo & pitch dialog, or a Listen Together speed nudge, during a 16-bit float
                            // takeover. Forwarding now would be swallowed (the float branch forces DEFAULT and
                            // the player's clock would snap back to 1.0); handleBuffer hands back to the int16
                            // chain instead, and getPlaybackParameters reports the request meanwhile.
                            revertPending = true
                            return
                        }
                        // Back to 1.0 before the revert ran: the float route can simply stay.
                        revertPending = false
                        super.setPlaybackParameters(playbackParameters)
                    }

                    override fun getPlaybackParameters(): PlaybackParameters =
                        if (revertPending) requestedParams else super.getPlaybackParameters()

                    /**
                     * PLAN A3 revert: leave the 16-bit float takeover for media3's int16 chain, the only place
                     * Sonic (tempo/pitch) exists, in the middle of the stream. Returns false while the delegate
                     * cannot take the takeover's last float block yet (the renderer simply calls again).
                     *
                     * Verified against DefaultAudioSink 1.11.1: configure() on an initialized sink only stores
                     * a pendingConfiguration (lines 835-839); the next handleBuffer drains the old pipeline,
                     * plays out the float AudioTrack, flush()es and opens a 16-bit one (lines 941-972) — the
                     * same path a mid-playlist format change takes — and then re-applies the stored playback
                     * parameters, which the int16 configuration honours (lines 1704-1745). Cost: one AudioTrack
                     * re-creation, a short gap, once, when tempo/pitch first move off 1.0 in a 16-bit track.
                     * handleBuffer only calls this with a FRESH renderer buffer (nothing of it queued into the
                     * float pipeline yet): the delegate starts its new clock at that call's presentationTimeUs,
                     * so it must be the pts of audio that has NOT played. A re-offered buffer that ToFloatPcm
                     * already consumed (the usual state while the delegate is full) is finished on the float
                     * route first, and the revert waits for the next buffer.
                     */
                    private fun revertToInt16Chain(): Boolean {
                        val dsp = hiResDsp
                        if (dsp != null) {
                            // Hand the delegate every float sample already produced, in order, first.
                            while (true) {
                                val pendingOutput = dsp.output
                                if (!pendingOutput.hasRemaining()) break
                                if (!super.handleBuffer(pendingOutput, hiResPtUs, hiResAccessUnits)) return false
                            }
                        }
                        revertPending = false
                        val original = lastSinkConfig
                        if (original == null) {
                            // Unreachable (configure sets it whenever it picks the 16-bit route); never switch
                            // routes without a configuration to switch to.
                            super.setPlaybackParameters(requestedParams)
                            return true
                        }
                        // Row 903: a hi-res takeover leaves float the same way, through a 16-bit conversion of
                        // our own in front of the delegate (Sonic only exists in its int16 chain).
                        val fromHiRes = route == iad1tya.echo.music.playback.audio.SinkDspRouting.Route.FLOAT_TAKEOVER_HIRES
                        val conversion = if (fromHiRes) buildInt16Conversion(original.format) else null
                        if (fromHiRes && conversion == null) {
                            // Unreachable for linear PCM: stay on float (tempo/pitch at 1.0, as before row 903).
                            super.setPlaybackParameters(requestedParams)
                            return true
                        }
                        val revertFormat = if (conversion != null) {
                            original.format.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build()
                        } else {
                            original.format
                        }
                        // Same stream, mid-way: its encoder delay (Opus pre-skip) was trimmed at the start
                        // already. Handing it over again would make the delegate's TrimmingAudioProcessor,
                        // re-armed by this configure, cut that many frames once more at the switch point
                        // (TrimmingAudioProcessor 1.11.1 onFlush). Padding is kept: it belongs to the end.
                        @Suppress("DEPRECATION")
                        val revertConfig = if (conversion == null && original.format.encoderDelay == 0) {
                            original
                        } else {
                            androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig.Builder(
                                revertFormat.buildUpon().setEncoderDelay(0).build(),
                            )
                                .setPreferredBufferSizeOverride(original.preferredBufferSizeOverride)
                                .setOutputChannelMapping(original.outputChannelMapping)
                                .setTimeline(original.timeline)
                                .setMediaPeriodId(original.mediaPeriodId)
                                .build()
                        }
                        try {
                            super.configure(revertConfig)
                        } catch (e: androidx.media3.exoplayer.audio.AudioSink.ConfigurationException) {
                            // Keep playing on the float route (tempo/pitch then stay at 1.0, as on hi-res);
                            // the next tempo/pitch change tries again. Class name only: the exception text
                            // carries the track's Format. DefaultAudioSink.configure may already have
                            // configured the int16 pipeline (and with it the shared EQ processor) before
                            // failing; re-assert the float format on OUR pipeline so its next flush (a seek)
                            // cannot activate a 16-bit format under float samples.
                            runCatching {
                                dsp?.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(original.format))
                            }
                            conversion?.reset()
                            Timber.tag(TAG).w("AUDIO_PATH revert failed (%s); keeping route=%s", e.javaClass.simpleName, route)
                            super.setPlaybackParameters(requestedParams)
                            return true
                        }
                        // The takeover pipeline is dropped WITHOUT reset(), exactly as configure() drops a
                        // hi-res pipeline at a hi-res → 16-bit track change: the shared EQ processor now
                        // belongs to the delegate's int16 pipeline, which re-configures it (same sample rate
                        // → the native instance, Safe Volume level and filter state survive) and frees it on
                        // its own reset().
                        // Row 903: from hi-res, our 16-bit conversion takes its place (null for a 16-bit track).
                        hiResDsp = conversion
                        hiResEosQueued = false
                        dspActivationPending = false
                        chainDrainPending = false
                        route = if (conversion != null) {
                            iad1tya.echo.music.playback.audio.SinkDspRouting.Route.HIRES_INT16_FOR_TEMPO
                        } else {
                            iad1tya.echo.music.playback.audio.SinkDspRouting.Route.DELEGATE_INT16_CHAIN
                        }
                        silenceProcessor.externallyFed = false
                        super.setPlaybackParameters(requestedParams)
                        // No user data: the route and the reason only.
                        Timber.tag(TAG).i("AUDIO_PATH revert reason=tempo_pitch route=%s", route)
                        return true
                    }

                    /**
                     * Row 903: hi-res PCM to 16 bits with media3's own converter, so the delegate takes its int16
                     * branch (EQ chain + Sonic) instead of its float one, which drops tempo and pitch. 1:1 and
                     * zero-latency like the float takeover, so handleBuffer forwards timestamps unchanged.
                     * Null (and nothing left half-configured) when the format cannot be converted.
                     */
                    private fun buildInt16Conversion(
                        format: androidx.media3.common.Format,
                    ): androidx.media3.common.audio.AudioProcessingPipeline? {
                        val built = androidx.media3.common.audio.AudioProcessingPipeline(
                            com.google.common.collect.ImmutableList.of<androidx.media3.common.audio.AudioProcessor>(
                                androidx.media3.common.audio.ToInt16PcmAudioProcessor(),
                            ),
                        )
                        val out = try {
                            built.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(format))
                        } catch (e: androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException) {
                            return null
                        }
                        if (out.encoding != C.ENCODING_PCM_16BIT ||
                            out.sampleRate != format.sampleRate ||
                            out.channelCount != format.channelCount
                        ) {
                            built.reset()
                            return null
                        }
                        built.flush() // activates the converter; the pipeline is inert until this
                        return built
                    }

                    override fun release() {
                        // release() does NOT route through reset(), and on this path the delegate's own
                        // pipeline does not contain the EQ processor — so without this the native
                        // Superpowered instance (~270 KB + 64 filters) would leak once per released player,
                        // i.e. on every crossfade/video swap. Idempotent after reset().
                        hiResDsp?.reset()
                        hiResDsp = null
                        super.release()
                    }

                    /** One INFO line per audio-configuration change so a shared log PROVES whether the EQ /
                     *  Safe Volume chain is in the path, instead of it being inferred from the UI. */
                    private fun logAudioPath(
                        inputFormat: androidx.media3.common.Format,
                        delegateFormat: androidx.media3.common.Format,
                        rescued: Boolean,
                        route: iad1tya.echo.music.playback.audio.SinkDspRouting.Route,
                    ) {
                        val isRaw = androidx.media3.common.MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType
                        val path = when {
                            rescued -> "SINK_FLOAT_DSP"
                            !isRaw -> "PASSTHROUGH_NO_DSP"
                            else -> "MEDIA3_INT16_CHAIN"
                        }
                        Timber.tag(TAG).i(
                            "AUDIO_PATH mime=%s enc=%s rate=%d ch=%d floatOutEnabled=%b sinkEnc=%s path=%s route=%s superpowered=%s eqOn=%b",
                            inputFormat.sampleMimeType ?: "?",
                            pcmEncodingName(inputFormat.pcmEncoding),
                            inputFormat.sampleRate,
                            inputFormat.channelCount,
                            !lowEnd,
                            pcmEncodingName(delegateFormat.pcmEncoding),
                            path,
                            route,
                            if (isRaw) "IN_PATH" else "BYPASSED",
                            eqProcessor.isEnabled(),
                        )
                    }

                    private fun pcmEncodingName(encoding: Int): String = when (encoding) {
                        C.ENCODING_PCM_8BIT -> "PCM_8BIT($encoding)"
                        C.ENCODING_PCM_16BIT -> "PCM_16BIT($encoding)"
                        C.ENCODING_PCM_16BIT_BIG_ENDIAN -> "PCM_16BIT_BE($encoding)"
                        C.ENCODING_PCM_24BIT -> "PCM_24BIT($encoding)"
                        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "PCM_24BIT_BE($encoding)"
                        C.ENCODING_PCM_32BIT -> "PCM_32BIT($encoding)"
                        C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "PCM_32BIT_BE($encoding)"
                        C.ENCODING_PCM_FLOAT -> "PCM_FLOAT($encoding)"
                        else -> "enc($encoding)"
                    }
                }
            }
        }.apply {
            // Fall through to the software decoder when a vendor HW AAC/HE-AAC decoder mis-decodes (a known
            // cause of accelerated/garbled audio on some devices).
            setEnableDecoderFallback(true)
        }

    /**
     * The smart queue's listening memory ([iad1tya.echo.music.db.entities.PlayOutcomeEntity]): how long this song
     * played and who put it in the queue. Skipped for the same moves [recordQuickSkip] does not count as the user's.
     */
    private fun recordPlayOutcome(mediaItem: MediaItem, listenedMs: Long) {
        val id = mediaItem.mediaId
        if (listenedMs <= 0 || id.isEmpty() || pauseListenHistoryHint || id in recentlyFailedSongs ||
            consecutivePlaybackErr > 0 || consecutiveNoMusicSkips > 0 || player.playerError != null ||
            id in dislikeHandledHere || PlaybackOfflineSession.isActive ||
            (::listenTogetherManager.isInitialized && listenTogetherManager.isInRoom && !listenTogetherManager.isHost) ||
            castConnectionHandler?.isCasting?.value == true || onlyShowingMirror
        ) return
        val m = mediaItem.metadata
        val artist = m?.artists?.firstOrNull()
        val started = playStartContexts[id]
        val row = iad1tya.echo.music.db.entities.PlayOutcomeEntity(
            songId = id,
            artistId = artist?.id,
            artistName = artist?.name,
            atMs = System.currentTimeMillis(),
            listenedMs = listenedMs,
            durationMs = if (m != null && m.duration > 0) m.duration * 1000L else 0L,
            queuePicked = started?.second ?: (id in queueAddedIds),
            contextId = if (started != null) started.first else radioOriginContextId,
        )
        database.query {
            try {
                insert(row)
            } catch (e: SQLException) {
                Timber.d(e, "Failed to insert play outcome")
            }
        }
    }

    override fun onPlaybackStatsReady(
        eventTime: AnalyticsListener.EventTime,
        playbackStats: PlaybackStats,
    ) {
        // STREAMING DIAGNOSTICS (SimpMusic-model port): fold this session's rebuffer events into the
        // aggregate StreamHealth counters. playbackStats is per-playback-session aggregate data — no
        // user content — so this honors the no-personal-data logging rule.
        StreamHealth.rebuffers(playbackStats.totalRebufferCount)
        val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
        val historyDurationMs = historyDurationMsHint
        recordPlayOutcome(mediaItem, playbackStats.totalPlayTimeMs)

        if (playbackStats.totalPlayTimeMs >= historyDurationMs &&
            !pauseListenHistoryHint
        ) {
            database.query {
                // UPDATE totalPlayTime is a no-op if the song row does not exist yet. Insert first so
                // the "already played" checkmark (independent of Aleatorio mejorado) actually appears
                // on albums, EPs and YouTube playlists the user just heard.
                mediaItem.metadata?.let { insert(it) }
                incrementTotalPlayTime(mediaItem.mediaId, playbackStats.totalPlayTimeMs)
                try {
                    insert(
                        Event(
                            songId = mediaItem.mediaId,
                            timestamp = LocalDateTime.now(),
                            playTime = playbackStats.totalPlayTimeMs,
                        ),
                    )
                } catch (e: SQLException) {
                    Timber.d(e, "Failed to insert playback Event (stats)")
                }
            }
        }

        if (playbackStats.totalPlayTimeMs >= historyDurationMs) {
            // User opt-in gate (SimpMusic sends the ping always-when-enabled; we keep their OFF
            // default). OFF = zero tracking traffic, exactly the pre-metrics behavior.
            if (!sendPlaybackMetricsHint) return
            // One session per listen: a session already open for this same media id means the
            // threshold fired twice (AnalyticsListener re-emits stats on pauses/seek windows).
            if (metricsSessionMediaId == mediaItem.mediaId) return
            metricsSessionMediaId = mediaItem.mediaId
            metricsSessionJob?.cancel()
            scope.launch(Dispatchers.IO) {
                // SEND METRICS TO GOOGLE (SimpMusic v2.0.0 sendBackToGoogle model): once a listen
                // counts, run the FULL registration handshake a real YT Music client performs —
                // videostats playback + first watchtime + atr + second watchtime, all sharing ONE
                // cpn, each gated on the previous step answering 204. Then the follow-up loop
                // below keeps the watchtime ladder alive for the rest of the listen.
                val response = YTPlayerUtils.playerResponseForMetadata(mediaItem.mediaId, null)
                    .getOrNull()?.playbackTracking

                if (response == null) return@launch

                YouTube.registerPlaybackFull(
                    // A playlist context makes the ping match what the official client sends when
                    // playing from a playlist; album/single/radio queues have no YT playlist id, and
                    // MediaMetadata carries none — null matches what this app has always sent.
                    playlistId = metricsPlaylistId(),
                    videostatsPlaybackUrl = response.videostatsPlaybackUrl?.baseUrl,
                    atrUrl = response.atrUrl?.baseUrl,
                    videostatsWatchtimeUrl = response.videostatsWatchtimeUrl?.baseUrl,
                ).onSuccess { session ->
                    metricsSession = session
                    // SimpMusic seeds its ladder with [0, 5.54, secondWatchTime] after initPlayback.
                    metricsWatchTimeList = mutableListOf(0f, 5.54f, session.secondWindowEndSeconds)
                    startMetricsHeartbeatLoop(mediaItem.mediaId)
                }.onFailure {
                    // Registration failures are expected on already-dead tracking URLs (they expire);
                    // debug-level only, and NEVER log the URL itself (it carries the video id).
                    Timber.tag(TAG).d(it, "Playback metrics registration failed")
                    metricsSessionMediaId = null
                }
            }
        }
    }

    /**
     * The playlist context for the metrics ping, if the current queue is a real YouTube playlist.
     * SimpMusic passes queueData.playlistId so its ping looks like the official client playing from
     * a playlist. Our queue types that map 1:1 are the online playlist queue and the radio queue's
     * endpoint playlist; anything else (album, local, search) has no YT playlist id → null, which is
     * also what a client playing a bare track sends.
     */
    private fun metricsPlaylistId(): String? = when (val q = currentQueue) {
        is iad1tya.echo.music.playback.queues.YouTubePlaylistQueue -> q.metricsPlaylistId
        is iad1tya.echo.music.playback.queues.YouTubeQueue -> q.metricsPlaylistId
        else -> null
    }.takeUnless { it.isNullOrBlank() }

    /**
     * Follow-up watchtime heartbeat loop (SimpMusic MediaServiceHandlerImpl.updateWatchTime): every
     * ~20.23s of progress on the SAME track, send the next listen window; when the listen approaches
     * the end of the track, send the FINAL full-length ping and stop. Same Main-thread polling
     * pattern as startSponsorBlockWatcher (player field reads must stay on the player thread).
     */
    private fun startMetricsHeartbeatLoop(mediaId: String) {
        metricsSessionJob?.cancel()
        metricsSessionJob = scope.launch(Dispatchers.Main) {
            while (isActive && metricsSessionMediaId == mediaId && metricsSession != null) {
                kotlinx.coroutines.delay(1000)
                val session = metricsSession ?: break
                val ladder = metricsWatchTimeList ?: break
                if (!player.isPlaying) continue

                val positionSeconds = player.currentPosition / 1000f
                val durationSeconds = player.duration / 1000f

                // Wait until the playhead crossed the next ladder mark (SimpMusic fires when the
                // progress enters [last, last + 1.2s]; a 1s poll covers that window).
                val lastMark = ladder.last()
                if (positionSeconds < lastMark) continue

                // Only add a window if there is still room before the end (SimpMusic:
                // second + 20.23 < duration — the last 20s belong to the final ping).
                val nextMark = positionSeconds + 20.23f
                if (durationSeconds > 0f && nextMark < durationSeconds) {
                    ladder.add(nextMark)
                    withContext(Dispatchers.IO) {
                        YouTube.updateWatchTime(
                            playlistId = metricsPlaylistId(),
                            watchtimeUrl = session.watchtimeUrl,
                            cpn = session.cpn,
                            watchTimeList = ladder,
                        ).onFailure { Timber.tag(TAG).d(it, "Watchtime update failed") }
                    }
                } else {
                    // Final stretch of the track: send the full-length ping (st = et = len) and
                    // close the session for this listen.
                    withContext(Dispatchers.IO) {
                        YouTube.updateWatchTimeFull(
                            playlistId = metricsPlaylistId(),
                            watchtimeUrl = session.watchtimeUrl,
                            cpn = session.cpn,
                        ).onFailure { Timber.tag(TAG).d(it, "Final watchtime failed") }
                    }
                    endMetricsSession()
                    break
                }
            }
        }
    }

    /** Clears the current metrics session (listen ended / skipped / toggle turned off mid-listen). */
    private fun endMetricsSession() {
        metricsSession = null
        metricsWatchTimeList = null
        metricsSessionMediaId = null
    }

    /**
     * Lightweight position checkpoint: writes only the player-state file (index + position + flags),
     * captured on the calling (Main) thread and flushed on IO. Used by the periodic saver so an app
     * update mid-song resumes at the exact position. The queue file itself is saved on queue changes.
     */
    private fun savePlaybackPositionToDisk() {
        if (player.mediaItemCount == 0) return
        val state = capturePersistPlayerState()
        scope.launch(Dispatchers.IO) {
            runCatching { writePersistPlayerState(state) }.onFailure {
                // C3 — first failure per process only: this runs every ~10 s while playing.
                if (!positionSaveFailureLogged) {
                    positionSaveFailureLogged = true
                    Timber.tag(TAG).w("POSITION_SAVE failed: %s", privacySafeSummary(it))
                }
            }
        }
    }

    /** C3 — latch for [savePlaybackPositionToDisk]'s failure log. */
    @Volatile private var positionSaveFailureLogged = false

    /** Same payload as [savePlaybackPositionToDisk] but blocks — for ACTION_SHUTDOWN / REBOOT. */
    private fun savePlaybackPositionToDiskSynchronous() {
        if (!::player.isInitialized || player.mediaItemCount == 0) return
        runCatching {
            writePersistPlayerState(capturePersistPlayerState())
        }
    }

    private fun capturePersistPlayerState(): PersistPlayerState =
        PersistPlayerState(
            playWhenReady = player.playWhenReady,
            repeatMode = player.repeatMode,
            shuffleModeEnabled = player.shuffleModeEnabled,
            volume = (if (::playerVolume.isInitialized) playerVolume.value else player.volume),
            currentPosition = player.currentPosition,
            currentMediaItemIndex = player.currentMediaItemIndex,
            playbackState = player.playbackState,
        )

    private fun writePersistPlayerState(state: PersistPlayerState) {
        writePersistedFileAtomically(PERSISTENT_PLAYER_STATE_FILE, state)
    }

    /** C3 — serialises the writers of [writePersistedFileAtomically] (IO saves vs. shutdown/onDestroy saves),
     *  so two of them can never interleave inside the same temp file. */
    private val persistFileWriteLock = Any()

    /**
     * The queue saves off the main thread, one at a time in the order they were made (LAUNCH order == WRITE order, as
     * enhancedShuffleWriteDispatcher): an older save never lands after a newer one (review of row 953).
     */
    private val queueWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

    /**
     * Main thread: the number of the last queue save made. The final synchronous save (onDestroy, shutdown) is not on
     * [queueWriteDispatcher]: an older save still queued or running there is skipped once a newer one wrote
     * ([queueSaveWrittenSeq], under [persistFileWriteLock]), as [saveNoRepeatMemory] does with its version.
     */
    private var queueSaveSeq = 0L
    private var queueSaveWrittenSeq = 0L

    private fun writeQueueSaveFile(seq: Long, write: () -> Unit) {
        synchronized(persistFileWriteLock) {
            if (seq < queueSaveWrittenSeq) return
            queueSaveWrittenSeq = seq
            write()
        }
    }

    /**
     * C3 — writes [value] to a sibling temp file and renames it over [fileName], so a process kill mid-write
     * (an app update, an OEM kill, a swipe-away during the ~10 s position checkpoint) leaves the PREVIOUS
     * complete file instead of a truncated one, which the restore treats as corrupt and clears. Same files,
     * same format, same readers.
     */
    private fun writePersistedFileAtomically(fileName: String, value: Any) {
        synchronized(persistFileWriteLock) {
            val target = profileFilesDir.resolve(fileName)
            val temp = profileFilesDir.resolve("$fileName.tmp")
            temp.outputStream().use { fos ->
                ObjectOutputStream(fos).use { oos -> oos.writeObject(value) }
            }
            if (!temp.renameTo(target)) {
                // Not expected inside filesDir; fall back to the previous in-place write rather than lose the save.
                temp.delete()
                target.outputStream().use { fos ->
                    ObjectOutputStream(fos).use { oos -> oos.writeObject(value) }
                }
            }
        }
    }

    /** C3 — latch for [recordPlayedSafely]: one WARN per process, not one per track on a full disk. */
    @Volatile private var playedMemoryFailureLogged = false

    /**
     * C3 — the anti-repeat memory writes (enhanced-shuffle played set, rows 102/142; radio continuation,
     * row 299) used to fail into a bare runCatching, so shuffle/radio repeated songs with nothing in app.log.
     * Still swallowed (the write is best-effort, as before), but the first failure per process is logged
     * without its message (AGENTS.md rule 4). Cancellation is not a failure and is rethrown.
     */
    internal suspend fun recordPlayedSafely(label: String, write: suspend () -> Unit) {
        try {
            write()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!playedMemoryFailureLogged) {
                playedMemoryFailureLogged = true
                Timber.tag(TAG).w("PLAYED_MEMORY %s write failed: %s", label, privacySafeSummary(e))
            }
        }
    }

    // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): esta función existía
    // (checkpointEnhancedShuffleCursor) y escribía lastSongId/lastPositionMs a SQLite en CADA guardado
    // periódico de posición mientras el shuffle mejorado estaba activo, más en cada apagado/reinicio —
    // trabajo de disco real, no un no-op. Pero ese cursor nunca se leía de vuelta: DatabaseDao.
    // getEnhancedContext (el único SELECT que lo devuelve) no tenía ningún call-site en toda la app.
    // La UI de "continuar donde quedaste" (ShuffleMemoryPrompt) usa exclusivamente la tabla
    // enhanced_shuffle_played (playedSongIdsForContextFlow), no este cursor. Se quita la escritura en
    // vez de dejarla pagando IO/batería por un dato que nadie consulta (regla AGENTS.md #7) — la
    // columna y el DAO quedan intactos sin tocar el esquema de Room, por si algún día se conecta un
    // lector real.

    private fun saveQueueToDisk(synchronous: Boolean = false) {
        if (player.mediaItemCount == 0) {
            Timber.tag(TAG).d("Skipping queue save - no media items")
            return
        }

        try {
            
            val persistQueue = currentQueue.toPersistQueue(
                title = queueTitle,
                items = player.mediaItems.mapNotNull { it.metadata },
                mediaItemIndex = player.currentMediaItemIndex,
                position = player.currentPosition,
                sourceRoute = queueSourceRoute,
            )

            val persistAutomix =
                PersistQueue(
                    title = "automix",
                    items = automixItems.value.mapNotNull { it.metadata },
                    mediaItemIndex = 0,
                    position = 0,
                )

            
            val persistPlayerState = PersistPlayerState(
                playWhenReady = player.playWhenReady,
                repeatMode = player.repeatMode,
                shuffleModeEnabled = player.shuffleModeEnabled,
                // Persist the USER's intended volume, never the live player.volume (which is transiently
            // lowered during a crossfade or audio-focus duck). Saving the transient value and restoring
            // it later left playback permanently silent.
            volume = (if (::playerVolume.isInitialized) playerVolume.value else player.volume),
                currentPosition = player.currentPosition,
                currentMediaItemIndex = player.currentMediaItemIndex,
                playbackState = player.playbackState
            )

            // Owner 2026-12-06: the offline switch of THIS queue goes with it (or is deleted with it), so a process death
            // finds the pair that belongs together; a restored one still being taken back is left alone.
            val keepSavedSwap = offlineSwapAdoptionPending()
            val swapNow = if (keepSavedSwap) null else offlineQueueSwap?.takeIf { it.generation == queueGeneration }
            // Review of row 953: the switch carries the fingerprint of the queue saved with it (never taken back onto another
            // one), and its originals are written again only when the switch or its queue changed — or in the last, synchronous
            // save, which cannot count on an earlier one still queued; what was heard, always.
            val queueFingerprint = if (swapNow == null) 0L else OfflineQueuePlan.queueFingerprint(persistQueue.items.map { it.id })
            val retrySwapWrite = swapNow != null && offlineSwapWriteFailed.getAndSet(false)
            val persistSwap = swapNow
                ?.takeIf { synchronous || retrySwapWrite || it !== savedOfflineSwap || queueFingerprint != savedOfflineSwapFingerprint }
                ?.let { offlineSwapSnapshot(it, queueFingerprint) }
            val persistSwapProgress = swapNow?.let { PersistOfflineSwapProgress(queueFingerprint, ArrayList(it.heard), it.lastCurrentId) }
            if (!keepSavedSwap) {
                savedOfflineSwap = swapNow
                savedOfflineSwapFingerprint = queueFingerprint
            }
            offlineSwapPersistDirty = false
            val seq = ++queueSaveSeq

            // Snapshot is built above on the calling (player) thread; only the file IO runs off it.
            val writeAll: () -> Unit = {
                runCatching {
                    writeQueueSaveFile(seq) { writePersistedFileAtomically(PERSISTENT_QUEUE_FILE, persistQueue) }
                    Timber.tag(TAG).d("Queue saved successfully")
                }.onFailure {
                    Timber.tag(TAG).e(it, "Failed to save queue")
                    reportException(it)
                }

                runCatching {
                    writeQueueSaveFile(seq) { writePersistedFileAtomically(PERSISTENT_AUTOMIX_FILE, persistAutomix) }
                    Timber.tag(TAG).d("Automix saved successfully")
                }.onFailure {
                    Timber.tag(TAG).e(it, "Failed to save automix")
                    reportException(it)
                }

                runCatching {
                    writeQueueSaveFile(seq) { writePersistedFileAtomically(PERSISTENT_PLAYER_STATE_FILE, persistPlayerState) }
                    Timber.tag(TAG).d("Player state saved successfully")
                }.onFailure {
                    Timber.tag(TAG).e(it, "Failed to save player state")
                    reportException(it)
                }

                if (!keepSavedSwap) writeOfflineSwapFiles(persistSwap, persistSwapProgress, seq)
            }
            // onDestroy must write SYNCHRONOUSLY: it cancels the service scope right after, which would abort
            // an async write and lose the final queue save. Everywhere else writes off the player thread.
            if (synchronous) writeAll() else scope.launch(queueWriteDispatcher) { writeAll() }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during queue save operation")
            reportException(e)
        }
    }

    /**
     * Safely execute a block that may throw CancellationException, ensuring cleanup runs.
     * Use for critical resource cleanup that must complete even if the scope is cancelled.
     */
    private suspend fun <T> withCancellationSafe(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: CancellationException) {
            // Run cleanup in NonCancellable context to ensure it completes
            withContext(NonCancellable) { block() }
        }
    }

    /**
     * The media process's answer to memory pressure.
     *
     * Until now this service had none: `Application.onTrimMemory` trimmed Coil's image cache (same
     * process — the service declares no `android:process`) and nothing else here gave anything back. A
     * foreground media service that never responds to pressure is precisely what the low-memory killer
     * reaps, and when it is reaped Android Auto stops listing the app — no dialog, no crash, nothing the
     * user can report. This is a cheap, honest signal that the process is willing to shrink.
     *
     * Strictly non-playback. It frees ONE class of thing — memoized values that are re-derived on demand
     * — plus the pending resume offer at the harshest levels. It does not touch the player, the crossfade
     * state, the silence hints the crossfade times itself from, or anything the audio path reads. A
     * Service's `onTrimMemory` is delivered on the Main thread, which is the thread that owns both maps.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        runCatching {
            // Matched by VALUE, never by `>=`. The constants are not a pressure scale: TRIM_MEMORY_
            // UI_HIDDEN (20) sits BETWEEN RUNNING_CRITICAL (15) and BACKGROUND (40) and means nothing
            // more than "the Activity went away" — which, with the phone in a pocket and the car
            // driving, is the app's normal state. A `>=` test would fire on it every single time.
            val pressure = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            if (!pressure) return
            clearShuffleCaches()

            // Give back the RAM cache (memoized bitmaps — re-derived on demand). The DISK cache is
            // deliberately NOT cleared here (HALLAZGO-037 / cache audit H1): it lives on flash, so
            // wiping it frees ZERO memory, and it used to be nuked on every pressure event — the
            // exact reason already-downloaded artwork got re-downloaded over the network. The disk
            // cache is the data-saver; onTrimMemory must never destroy it.
            try {
                this.imageLoader.memoryCache?.clear()
            } catch (e: Exception) {
                Timber.tag(TAG).d("Coil cache clear skipped: ${e.message}")
            }

            // The offer is a courtesy; under REAL pressure it is not worth a byte. Only at the levels
            // that mean the process is next in line, because dropping it retires a prompt the user may
            // be looking at.
            val severe = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            if (severe && previousQueueSnapshot != null) {
                Timber.tag(TAG).i("Dropping the resume offer under memory pressure (level=%d)", level)
                dismissPreviousQueueOffer()
            }
            // The Low-Memory-Killer may be next: get the buffered log lines to disk now (registry row 731).
            iad1tya.echo.music.utils.AppLogger.flush()
        }
    }

    /**
     * True when Android Auto (phone projection) or a car head-unit MediaSession controller is connected.
     * Crossfade + binder broadcasts to Auto are a known micro-cut source (registry #104/#114); force hard cuts.
     */
    private fun isAndroidAutoControllerConnected(): Boolean {
        if (!::mediaSession.isInitialized) return false
        return runCatching {
            mediaSession.connectedControllers.any { info ->
                val pkg = info.packageName.orEmpty().lowercase()
                pkg.contains("android.projection") ||
                    pkg.contains("gearhead") ||
                    pkg.contains("android.auto") ||
                    pkg.contains("car.apps") ||
                    pkg.endsWith(".car") ||
                    iad1tya.echo.music.utils.DeviceForm.isCar(this)
            }
        }.getOrDefault(iad1tya.echo.music.utils.DeviceForm.isCar(this))
    }

    override fun onDestroy() {
        isRunning = false
        // T21 (row 983, part 4): the shared client's DNS reads this service; the check goes back to its own client.
        runCatching { iad1tya.echo.music.utils.YTPlayerUtils.shareStreamConnections(null) }
        runCatching { bitPerfectUsb.release() } // row 902: never leave the bit-perfect preference behind
        runCatching { deviceSync?.stop() }
        deviceSync = null
        musicRequestFillJob?.cancel()
        musicRequestFillJob = null
        playbackKeepAlive.release()
        // Identity-guarded inside the bridge: a service that has already been replaced must not
        // unwire the new one.
        runCatching { listenTogetherManager.detachPlayerService(this) }
        // The expanded flag lives in the process-wide PlaybackStateManager, which OUTLIVES this
        // service instance. If the UI died without collapsing (its onDispose reset is best-effort),
        // a recreated service would inherit "expanded" and keep speculative video warm-ups alive
        // with no player on screen — reset it here.
        playbackState.playerSheetExpanded = false

        try {
            unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            Timber.tag(TAG).d("screenStateReceiver was not registered: ${e.message}")
        }
        try {
            unregisterReceiver(becomingNoisyReceiver)
        } catch (e: Exception) {
            Timber.tag(TAG).d("becomingNoisyReceiver was not registered: ${e.message}")
        }
        try {
            unregisterReceiver(shutdownSaveReceiver)
        } catch (e: Exception) {
            Timber.tag(TAG).d("shutdownSaveReceiver was not registered: ${e.message}")
        }
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        if (lowVolumeLoudnessDelegate.isInitialized()) lowVolumeLoudness.release() // row 918
        runCatching { speakerVolumeCap.release() } // row 1229
        castConnectionHandler?.release()
        // Registry 764: same exact non-blocking read as the shutdown receiver.
        runCatching { saveNoRepeatMemory(synchronous = true) }
        if (dataStore.getNonBlocking(PersistentQueueKey, true)) {
            saveQueueToDisk(synchronous = true)
        }
        if (discordRpc?.isRpcRunning() == true) {
            discordRpc?.closeRPC()
        }
        discordRpc = null
        connectivityObserver.unregister()
        // The session is the player's: with no service nothing would end it, and the screens would stay offline on it.
        PlaybackOfflineSession.forceExit()
        abandonAudioFocus()
        closeAllAudioEffectSessions()
        mediaSession.release()
        player.removeListener(this)
        playerSilenceProcessors.remove(player)
        playerNormProcessors.remove(player); playerLimiterProcessors.remove(player)
        playerEqProcessors.remove(player)?.let { eq -> equalizerService.removeAudioProcessor(eq) }

        // Release the speculative instant-video pre-player (if any) so it never leaks past the service.
        teardownInstantVideoSwap("service destroyed")

        // Release crossfade players (incl. any preloaded incoming one) so they don't leak.
        // Use withCancellationSafe to ensure cleanup completes even if scope is cancelled.
        runBlocking {
            withCancellationSafe { crossfadeJob?.cancel() }
            withCancellationSafe { crossfadeTriggerJob?.cancel() }
            withCancellationSafe { crossfadePreloadJob?.cancel() }
            withCancellationSafe { crossfadeReadyJob?.cancel() }
            withCancellationSafe { crossfadeTailArmJob?.cancel() }
            withCancellationSafe { tailQuietRecheckJob?.cancel() }
        }

        secondaryPlayer?.let {
            playerNormProcessors.remove(it)
            playerLimiterProcessors.remove(it)
            playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
        }
        runCatching { secondaryPlayer?.release() }
        secondaryPlayer = null
        fadingPlayer?.let { 
            playerNormProcessors.remove(it)
            playerLimiterProcessors.remove(it)
            playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
        }
        runCatching { fadingPlayer?.release() }
        fadingPlayer = null
        // The fading player is gone, so the lyrics view's outgoing-song override must not outlive it.
        _crossfadeOutgoingMetadata.value = null
        playerNormProcessors.clear()
        playerLimiterProcessors.clear()
        playerEqProcessors.values.forEach { eq -> equalizerService.removeAudioProcessor(eq) }
        playerEqProcessors.clear()

        player.release()
        discordUpdateJob?.cancel()
        // Cancel the service scope so its long-lived collectors (DataStore flows, connectivity, the periodic
        // persist/widget while-loops) stop instead of leaking after the service is destroyed. playQueue
        // re-creates the scope if it's no longer active, so this is safe.
        runCatching { scope.coroutineContext[kotlinx.coroutines.Job]?.cancel() }
        // Some OEMs kill the process right after the service dies: write the buffered log lines first (registry row 731).
        iad1tya.echo.music.utils.AppLogger.flushBlocking()
        super.onDestroy()
    }


    override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    /**
     * Registry 1099: the widget buttons and the media buttons start this service with startForegroundService(), which
     * obliges a startForeground() within seconds or the system shows «Aura no responde». media3 only calls it when local
     * playback really starts, so a like, a next/previous while paused, remote mode or nothing to resume never did. Go
     * foreground with the notification already shown (or a bare one) and let media3 take it over at its next update;
     * with an empty queue media3 never posts one, so that case leaves the foreground at once.
     */
    private fun satisfyForegroundStart() {
        runCatching {
            val shown = getSystemService(NotificationManager::class.java)?.activeNotifications
                ?.firstOrNull { it.id == NOTIFICATION_ID }?.notification
            val notification = shown ?: NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_aura)
                .setContentTitle(getString(R.string.music_player))
                .build()
            androidx.core.app.ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
            )
            if (player.currentTimeline.isEmpty) {
                androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
            }
        }.onFailure { Timber.tag(TAG).w(it, "Could not satisfy the foreground start of a widget or media button") }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MusicWidgetReceiver.ACTION_PLAY_PAUSE, MusicWidgetReceiver.ACTION_LIKE, MusicWidgetReceiver.ACTION_NEXT,
            MusicWidgetReceiver.ACTION_PREVIOUS, Intent.ACTION_MEDIA_BUTTON -> satisfyForegroundStart()
        }
        when (intent?.action) {
            MusicWidgetReceiver.ACTION_PLAY_PAUSE -> {
                if (toggleCastPlaybackIfCasting()) {
                    // Casting: the TV plays or pauses (audit phase 1).
                } else if (player.isPlaying) {
                    player.pause()
                } else if (iad1tya.echo.music.devicesync.RemotePlayback.playing.value && iad1tya.echo.music.devicesync.RemotePlayback.pause()) {
                    // Registry 786: the controlled device is playing, so the widget's tap pauses IT (this player is only its mirror).
                    Timber.tag(TAG).i("START_CAUSE=widget_remote_pause")
                } else if (iad1tya.echo.music.devicesync.RemotePlayback.play()) {
                    // Another device is controlled from here: its play button is the widget's.
                    Timber.tag(TAG).i("START_CAUSE=widget_remote")
                } else {
                    // #27: a home-screen widget tap is a GENUINE user action → allow it to start a restored
                    // queue (prepare() is a no-op if already prepared) AND drop the veto so external controls
                    // work normally afterwards. This is a direct player call, so the onPlayerCommandRequest
                    // veto never applies to it.
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    awaitingFirstUserPlay = false
                    Timber.tag(TAG).i("START_CAUSE=widget")
                    player.play()
                }
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_LIKE -> {
                toggleLike()
            }
            MusicWidgetReceiver.ACTION_NEXT -> {
                if (!routeWidgetTransport(ExternalTransportPolicy.Kind.NEXT)) seekToNextSongManually() // row 1307
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_PREVIOUS -> {
                // Row 988: never in remote mode or a Listen Together room, so the routing below still decides those.
                if (!seekToSongBeforeQueue(restartsPastThreshold = true))
                    if (!routeWidgetTransport(ExternalTransportPolicy.Kind.PREVIOUS)) seekToPreviousSongManually() // row 1307
                updateWidgetUI(player.isPlaying)
            }
            MusicWidgetReceiver.ACTION_UPDATE_WIDGET -> {
                widgetManager.requestFullRender()
                updateWidgetUI(player.isPlaying)
            }
            ACTION_CLEAR_SONG_CACHE -> {
                intent.getStringExtra(EXTRA_SONG_ID)?.takeIf { it.isNotBlank() }?.let { clearSongCache(it) }
            }
            // Turntable widget: sent when a widget is added/resized so it stops showing the default layout.
            TurntableWidgetReceiver.ACTION_UPDATE_TURNTABLE_WIDGET -> {
                widgetManager.requestFullRender()
                updateWidgetUI(player.isPlaying)
            }
        }

        // Fresh review (row 1099): a widget tap that leaves nothing playing here (remote mode, Me gusta or a skip in pause)
        // gets no notification update from media3, so the start's foreground ends now; the notification stays.
        when (intent?.action) {
            MusicWidgetReceiver.ACTION_PLAY_PAUSE, MusicWidgetReceiver.ACTION_LIKE, MusicWidgetReceiver.ACTION_NEXT,
            MusicWidgetReceiver.ACTION_PREVIOUS -> if (!player.playWhenReady) {
                runCatching {
                    androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_DETACH)
                }
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * Registry 786: the widget's next/previous obey remote mode (the order goes to the controlled device, row 603) and the Listen
     * Together guest lock, like the in-app buttons. True = handled here, so the local player must not move.
     */
    private fun routeWidgetTransport(kind: ExternalTransportPolicy.Kind): Boolean {
        val guest = ::listenTogetherManager.isInitialized && listenTogetherManager.shouldBlockPlaybackChanges()
        val route = ExternalTransportPolicy.route(kind, guest, iad1tya.echo.music.devicesync.RemotePlayback.active)
        val handled = when (route) {
            ExternalTransportPolicy.Route.LOCAL -> false
            ExternalTransportPolicy.Route.REFUSE_GUEST, ExternalTransportPolicy.Route.REFUSE_REMOTE -> true
            ExternalTransportPolicy.Route.REMOTE ->
                if (kind == ExternalTransportPolicy.Kind.NEXT) iad1tya.echo.music.devicesync.RemotePlayback.next()
                else iad1tya.echo.music.devicesync.RemotePlayback.previous()
        }
        if (handled) Timber.tag(TAG).i("START_CAUSE=widget_%s_%s", kind.name.lowercase(), route.name.lowercase())
        return handled
    }

    /**
     * #27: the app came to the foreground (user opened it) — genuine engagement, so drop the cold-restore PLAY
     * veto and let all external controls (BT/AA/notification/watch) work normally. Called from MainActivity.
     */
    fun onAppForegrounded() {
        userHasForegroundedThisProcess = true
        awaitingFirstUserPlay = false
        deviceSync?.onAppForegrounded()
    }

    /**
     * #27: an external controller EXPLICITLY selecting a song (e.g. Android Auto browse → tap a track, routed
     * through onSetMediaItems) is genuine engagement — distinct from a stray reconnect PLAY on the restored
     * queue — so drop the veto and let it play. A phantom BT reconnect sends a bare PLAY, never onSetMediaItems.
     */
    internal fun onControllerSelectedItem() {
        awaitingFirstUserPlay = false
        iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("controller_select")
        // A song picked on the car screen plays HERE even while another device is controlled from this one.
        iad1tya.echo.music.devicesync.RemotePlayback.grantLocalStart()
    }

    private fun updateWidgetUI(isPlaying: Boolean) {
        scope.launch {
            try {
                val songData = currentSong.value
                val song = songData?.song
                val songTitle = song?.title ?: getString(R.string.no_song_playing)
                val artistName = songData?.artists?.joinToString(", ") { it.name } ?: getString(R.string.tap_to_open)
                val isLiked = songData?.song?.liked == true

                widgetManager.updateWidgets(
                    title = songTitle,
                    artist = artistName,
                    artworkUri = song?.thumbnailUrl?.listCoverUrl(),
                    isPlaying = isPlaying,
                    isLiked = isLiked,
                    duration = if (player.duration != C.TIME_UNSET) player.duration else 0,
                    currentPosition = player.currentPosition,
                    upNext = if (widgetManager.wantsUpNext()) widgetUpNext() else emptyList(),
                )
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to update media metadata/notification")
            }
        }
    }

    /**
     * Owner 2026-12-16 (mockup «Reproductor grande · 4×4 con la cola»): the next songs, in playing order (shuffle
     * respected, never wrapping round), as title and artists for the 4x4 player widget. Up to four timeline reads — no
     * query, no image — and the widget redraws only when the list changes.
     */
    private fun widgetUpNext(): List<Pair<String, String>> = runCatching {
        val timeline = player.currentTimeline
        var idx = player.currentMediaItemIndex
        if (timeline.isEmpty || idx == C.INDEX_UNSET) return@runCatching emptyList<Pair<String, String>>()
        val window = Timeline.Window()
        buildList<Pair<String, String>> {
            while (size < 4) {
                idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                if (idx == C.INDEX_UNSET) break
                val item = timeline.getWindow(idx, window).mediaItem
                val meta = item.metadata
                add(
                    (meta?.title ?: item.mediaMetadata.title?.toString().orEmpty()) to
                        (meta?.artists?.joinToString(", ") { it.name } ?: item.mediaMetadata.artist?.toString().orEmpty()),
                )
            }
        }
    }.getOrDefault(emptyList())

    private var widgetUpdateJob: Job? = null

    private fun startWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = scope.launch {
            // #55 (battery/heat) + HyperOS ScreenOffCPUCheckKill (owner exit_reasons): never tick binder
            // updates when there is no widget, and never while the screen is off (home widgets are not
            // visible). A failed presence probe must NOT default to "has widgets" — that re-introduced
            // the every-second waste for everyone.
            while (isActive) {
                val hasWidgets = runCatching { widgetManager.hasAnyWidget() }.getOrDefault(false)
                val screenOn = (getSystemService(POWER_SERVICE) as? android.os.PowerManager)
                    ?.isInteractive != false
                when {
                    hasWidgets && player.isPlaying && screenOn && iad1tya.echo.music.utils.AppForeground.visible.value &&
                        !iad1tya.echo.music.utils.AppForeground.inPictureInPicture.value -> {
                        // Row 1274: Aura itself fills the screen, so no home-screen widget is visible; park until it leaves
                        // or shrinks to a picture-in-picture window, which leaves the home screen showing (no polling).
                        combine(
                            iad1tya.echo.music.utils.AppForeground.visible,
                            iad1tya.echo.music.utils.AppForeground.inPictureInPicture,
                        ) { visible, inPip -> visible && !inPip }.first { !it }
                    }
                    hasWidgets && player.isPlaying && screenOn -> {
                        updateWidgetUI(true)
                        delay(1000)
                    }
                    hasWidgets && player.isPlaying -> {
                        // Playing with screen off: skip binder; re-check presence infrequently.
                        delay(30_000)
                    }
                    else -> delay(60_000)
                }
            }
        }
    }

    private fun stopWidgetUpdates() {
        widgetUpdateJob?.cancel()
        widgetUpdateJob = null
    }

    private fun shareSong() {
        val songData = currentSong.value
        val songId = songData?.song?.id ?: return

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                ShareLinks.songShareText(
                    songId,
                    currentMediaMetadata.value?.title ?: songData.song.title,
                    currentMediaMetadata.value?.artists?.map { it.name } ?: songData.artists.map { it.name },
                ),
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(Intent.createChooser(shareIntent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    

    
    // Initializing the Cast framework spins up GMS session listeners that can auto-resume a Cast
    // session and ask Android to (re)start this service in the foreground. If that happens while the
    // app is in the background (a system/Cast-triggered service creation), Android 12+ throws
    // ForegroundServiceStartNotAllowedException and the app crashes. So we defer Cast init to the first
    // real playback — by then the service is legitimately foregrounded and the start is allowed.
    private fun initializeCast() {
        if (castInitAttempted) return
        castInitAttempted = true
        if (dataStore.get(iad1tya.echo.music.constants.EnableGoogleCastKey, true)) {
            try {
                if (castConnectionHandler == null) castConnectionHandler = CastConnectionHandler(this, scope, this)
                castConnectionHandler?.initialize()
                // Row 1229 (review 5): while casting, Aura's music is not on the phone speaker (offload veto and its reason).
                castConnectionHandler?.isCasting?.let { casting ->
                    scope.launch { casting.collect { speakerVolumeCap.onCastingChanged(it) } }
                }
                timber.log.Timber.d("Google Cast initialized")
            } catch (e: Exception) {
                timber.log.Timber.e(e, "Failed to initialize Google Cast")
            }
        }
    }


    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            scheduleCrossfade()
            recordQuickSkip(oldPosition, newPosition)
            val appWrap = appRepeatAllWrapPending.also { appRepeatAllWrapPending = false }
            // Row 1675: back to the start of the same song after 30 s («Anterior», a tap on it) is a soft like.
            if (!appWrap && internalSeekDepth == 0 && iad1tya.echo.music.reco.SoftLikeLog.isUserReplay(
                    repeatLoop = false,
                    sameSong = oldPosition.mediaItemIndex == newPosition.mediaItemIndex &&
                        oldPosition.mediaItem?.mediaId != null && oldPosition.mediaItem?.mediaId == newPosition.mediaItem?.mediaId,
                    fromMs = oldPosition.positionMs,
                    toMs = newPosition.positionMs,
                    facts = softLikeFacts(oldPosition.mediaItem?.mediaId),
                )
            ) recordSoftLike(oldPosition.mediaItem, iad1tya.echo.music.reco.SoftLikeLog.Source.REPLAY)
            if (currentSongWasReady && oldPosition.mediaItemIndex == newPosition.mediaItemIndex) readyFollowsSeekInSong = true
            if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex) djMixDropMainIntro()
        }
    }

    /** Row 1675 — who moved the player, for the soft likes of the playing song ([iad1tya.echo.music.reco.SoftLikeLog.PlayerFacts]). */
    private fun softLikeFacts(mediaId: String?) = iad1tya.echo.music.reco.SoftLikeLog.PlayerFacts(
        appMovedOn = consecutivePlaybackErr > 0 || player.playerError != null ||
            (mediaId != null && mediaId in recentlyFailedSongs) || PlaybackOfflineSession.isActive,
        historyPaused = pauseListenHistoryHint,
        listenTogetherGuest = ::listenTogetherManager.isInitialized &&
            listenTogetherManager.isInRoom && !listenTogetherManager.isHost,
        castingOrMirror = castConnectionHandler?.isCasting?.value == true || onlyShowingMirror,
    )

    /** Row 1675 — a soft like of [item] with its primary artist; the small file is written on IO ([iad1tya.echo.music.reco.SoftLikeLog.record]). */
    private fun recordSoftLike(item: MediaItem?, source: iad1tya.echo.music.reco.SoftLikeLog.Source) {
        val played = item ?: return
        val artist = played.metadata?.artists?.firstOrNull()
        iad1tya.echo.music.reco.SoftLikeLog.record(this, played.mediaId, source, artist?.id, artist?.name)
    }

    /**
     * Row 720 — the user's own skip to the next song before the history threshold, for the taste model
     * ([iad1tya.echo.music.reco.QuickSkipLog]). Only field reads here; the small file is written on IO, once per skip.
     */
    private fun recordQuickSkip(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo) {
        val old = oldPosition.mediaItem ?: return
        val m = old.metadata ?: return
        val durationMs = if (m.duration > 0) m.duration * 1000L else 0L
        val facts = iad1tya.echo.music.reco.QuickSkipLog.SeekFacts(
            toAnotherSong = newPosition.mediaItem?.mediaId.let { it != null && it != old.mediaId },
            toNextInOrder = player.previousMediaItemIndex == oldPosition.mediaItemIndex,
            listenedMs = oldPosition.positionMs,
            durationMs = durationMs,
            historyThresholdMs = historyDurationMsHint.toLong(),
            // An error chain, a non-music auto-skip, a failed song, the skip of a «No me gusta» and the offline
            // session's own moves are the app's, not a judgement on the song.
            appMovedOn = consecutivePlaybackErr > 0 || consecutiveNoMusicSkips > 0 || player.playerError != null ||
                old.mediaId in recentlyFailedSongs || old.mediaId in dislikeHandledHere || PlaybackOfflineSession.isActive ||
                old.mediaId in notRecommendedSkipped,
            historyPaused = pauseListenHistoryHint,
            listenTogetherGuest = ::listenTogetherManager.isInitialized &&
                listenTogetherManager.isInRoom && !listenTogetherManager.isHost,
            castingOrMirror = castConnectionHandler?.isCasting?.value == true || onlyShowingMirror,
            musicRequestQueue = iad1tya.echo.music.reco.QuickSkipLog.isMusicRequestContext(radioOriginContextId),
        )
        if (!iad1tya.echo.music.reco.QuickSkipLog.isUserQuickSkip(facts)) return
        val artist = m.artists.firstOrNull()
        val entry = iad1tya.echo.music.reco.QuickSkipLog.Entry(
            songId = old.mediaId,
            artistId = artist?.id,
            artistName = artist?.name,
            atMs = System.currentTimeMillis(),
            listenedMs = oldPosition.positionMs,
            durationMs = durationMs,
        )
        scope.launch(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.reco.QuickSkipLog.record(this@MusicService, entry) }
        }
    }

    // Plan C1 phase 2 (row 352): the crossfade engine (scheduleCrossfade, startCrossfade, the swap,
    // gains, cleanup, tail-silence) lives in CrossfadeEngine.kt as internal extensions, unchanged.




    internal var lastCrossfadeTraceKey: String? = null
    internal var lastArmedTraceKey: String? = null // row 1260: `armed` once per song and player
    // Row 1260: when the crossfade's outgoing player was paused for the crossfade (0 = it was not); only that one resumes.
    internal var crossfadeOutPausedAtMs = 0L








    companion object {
        // ConcurrentHashMap: read/written from both Main (applyVideoToCurrent, onPlayerError), Dispatchers.IO
        // (prebuildNextVideoItem) and DownloadUtil.
        internal val videoUrlCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

        /**
         * How many artists a single autoplay continuation may look a genre up for. Small on purpose: it is
         * WiFi-only, off the playback path, and misses are cached, so coverage fills in over a few songs
         * without ever turning the radio into a burst of network work.
         * Owner 2026-12-18 («Más artistas por tanda»): 20, was 12. Known artists cost no request; the iTunes requests stay
         * under GenreCache's per-call and per-minute ceiling (15), and what is over it waits for the next run.
         */
        internal const val GENRE_LEARN_PER_RUN = 20

        /**
         * Survivors a collection-continuation batch must keep before its KNOWN off-context candidates are
         * dropped instead of only sunk (appendSeed's profile branch). Owner 2026-10-04: a one-genre list
         * must continue in that genre. 3, not the old 10: the continuation now re-seeds through the
         * collection's own pattern every batch, so a short clean batch costs one earlier re-seed, while a
         * sunk intruder is still HEARD (the queue plays the whole batch). Unknown-genre candidates count as
         * survivors and are never dropped (registry #39/#41).
         */
        internal const val CONTEXT_DROP_MIN_SURVIVORS = 3

        /** Rows sharing one exact `playedAt` that can only be a bulk seed import (row 322). */
        private const val ENHANCED_SEED_IMPORT_MIN_BATCH = 20

        /** Longest the boot-time player-STATE restore waits for the restored queue's items to land. */
        private const val RESTORE_STATE_WAIT_MS = 15_000L

        /** Artists learned before scoring a PATTERN batch (appendSeed) — two GenreCache runs of ≤15. */
        internal const val CONTEXT_ENRICH_PER_BATCH = 30

        /** How long a PATTERN batch waits for that learning (the collection's last song is still playing). */
        internal const val CONTEXT_ENRICH_WAIT_MS = 4000L

        /** How many of the collection's most frequent artists are looked up in iTunes when it STARTS. */
        internal const val CONTEXT_STUDY_ARTISTS = 15

        /**
         * How long a radio batch may WAIT for genre enrichment before it is scored.
         *
         * Root cause of the owner's "la cola inteligente me mezcla géneros": enrichment ran
         * fire-and-forget AFTER the batch was already queued, so the batch that was actually SCORED saw
         * the cache as it was BEFORE it learned anything about those artists — they scored as unknown
         * and rode YouTube's raw relatedness in. The NEXT batch, enriched by the previous run, came out
         * right. Right / wrong / right / wrong, exactly as reported.
         *
         * Bounded, fail-open and NEVER a source of silence:
         *  - the enrich is launched on the SERVICE scope and only the WAIT is timed out, so a timeout
         *    costs nothing — the run continues and still persists, i.e. today's exact behaviour;
         *  - both call sites hold a live playback buffer when they fire (the finishing song is still
         *    playing / at least 5 items remain in playback order), so 1.5 s is inaudible;
         *  - the one case with NO buffer — a true end-of-queue with the player parked waiting for these
         *    very items (resumeAfterSeed) — skips the wait entirely.
         */
        internal const val ENRICH_BEFORE_SCORE_MS = 1500L

        /**
         * Row 1218: how long a burst of like / dislike / «Menos de esto» taps waits before the upcoming smart songs are re-ranked
         * once. A chosen value (not measured): long enough for a double tap or an undo, short enough to look immediate.
         */
        private const val TASTE_REACT_DEBOUNCE_MS = 1500L

        const val ROOT = "root"
        const val SONG = "song"
        const val ARTIST = "artist"
        const val ALBUM = "album"
        const val PLAYLIST = "playlist"
        const val YOUTUBE_PLAYLIST = "youtube_playlist"
        const val SEARCH = "search"
        const val SHUFFLE_ACTION = "__shuffle__"

        /** How long an external controller's shuffle request stays armed before it is discarded. */
        private const val EXTERNAL_SHUFFLE_ARM_TIMEOUT_MS = 15_000L

        /**
         * How long the context-adoption latch stays valid. Covers the gap between replacing the timeline
         * and adopting the new context (a synchronous hop in the local case, one network fetch in the
         * worst case) and then expires, so an abandoned playQueue can never disable recording for good.
         */
        private const val CONTEXT_ADOPTION_WINDOW_MS = 20_000L

        // Refetch: sent by the song menus to drop a song's cached stream URL + bytes (see clearSongCache).
        const val ACTION_CLEAR_SONG_CACHE = "iad1tya.echo.music.ACTION_CLEAR_SONG_CACHE"
        const val EXTRA_SONG_ID = "songId"

        const val CHANNEL_ID = "music_channel_01"
        const val NOTIFICATION_ID = 888

        // Canonical value lives on PlaybackErrorClassifier (the loader maps StreamResolutionException
        // to it and the classifier matches on it); alias kept so MusicService.ERROR_CODE_NO_STREAM and
        // the unqualified uses inside this class keep compiling unchanged.
        const val ERROR_CODE_NO_STREAM = PlaybackErrorClassifier.ERROR_CODE_NO_STREAM
        const val CHUNK_LENGTH = 512 * 1024L

        /** Cap for back-to-back automatic-radio NO_MUSIC skips before a track is simply played. */
        const val MAX_CONSECUTIVE_NO_MUSIC_SKIPS = 3

        /** YouTube progressive formats that carry audio inside the video file (no separate audio merge). */
        val MUXED_VIDEO_ITAGS = setOf(17, 18, 22, 36, 37, 38, 43, 44, 45, 46, 59, 78)

        // REFRESH-AHEAD window (SimpMusic-model port): a cached stream URL with less than this much
        // life left triggers a background renewal on its next cache hit (refreshUrlIfNearExpiry), so
        // a long-queued track never starts on a URL about to die mid-song.
        const val URL_REFRESH_AHEAD_MS = 5 * 60 * 1000L
        const val PERSISTENT_QUEUE_FILE = "persistent_queue.data"
        const val PERSISTENT_AUTOMIX_FILE = "persistent_automix.data"
        const val PERSISTENT_PLAYER_STATE_FILE = "persistent_player_state.data"
        /** Owner 2026-12-06: the offline queue switch of the queue in [PERSISTENT_QUEUE_FILE] (rows 705/717). */
        const val PERSISTENT_OFFLINE_SWAP_FILE = "persistent_offline_swap.data"
        /** What was heard since [PERSISTENT_OFFLINE_SWAP_FILE] was written (a few ids, written by the 10 s checkpoint). */
        const val PERSISTENT_OFFLINE_SWAP_PROGRESS_FILE = "persistent_offline_swap_progress.data"
        const val PERSISTENT_NO_REPEAT_FILE = "persistent_no_repeat.data"
        const val PERSISTED_NO_REPEAT_LIMIT = 4000
        /** Row 1688 (third fresh review): smart batches whose lifts wait to be appended, at most (the oldest goes first). */
        internal const val SMART_LIFT_BATCHES = 8
        const val MAX_CONSECUTIVE_ERR = 5
        const val MAX_RETRY_COUNT = 10
        // Auto-resume after a network dead-end only if reconnection happens within this window, so a
        // reconnection later re-buffers but never surprise-plays. Row 800 (owner decision H12, 2026-11-24): 5 min (was 30).
        private const val STALE_RESUME_WINDOW_MS = 5 * 60 * 1000L
        // One-shot delay before the dead-end safety re-check (covers a stable network that never re-emits).
        private const val DEAD_END_RECHECK_MS = 45_000L
        // How early (ms before the fade) to build + buffer the incoming player so the crossfade has no gap.
        // 15s gives slow Lossless/resolve paths enough runway to reach READY before the fade window.
        internal const val CROSSFADE_PRELOAD_LEAD_MS = 15000L
        // Max time to wait for a LATE-ARMED / not-yet-buffered incoming player to reach STATE_READY before the
        // fade swaps. The outgoing has ~crossfadeDuration of runway from the trigger, so this stays well within
        // it; if READY isn't reached in time, we fall back to a clean single-player hard cut (no clipped pop-in).
        private const val CROSSFADE_READY_TIMEOUT_MS = 2500L

        // KILL SWITCH for the instant audio→video dual-player swap (pre-prepared secondary publish).
        // Flip to false to disable the whole feature at runtime: every hook becomes a no-op and the
        // audio pipeline / normal swapToVideo path are byte-identical to the pre-feature behaviour.
        //
        // ENABLED for on-device verification (owner request, 2026-08-18): was gated off pending
        // real-device audio checks — review flagged a possible mid-song level jump on swap + LoadControl
        // starvation from the second ExoPlayer competing for buffer/network with the running one. Turned
        // on specifically so the owner can verify those two things while actively beta-testing; flip back
        // to false immediately if either shows up (toggleVideoMode then falls back to the byte-identical
        // swapToVideo path, zero other behavior change). The safe connection warm-up
        // (maybeWarmVideoConnection) is independent of this flag and stays ACTIVE either way.
        @Volatile
        /**
         * Kill switch of the SOFT video exit (Video → Song without rebuilding the track): the video renderer is
         * switched off and the merged source — and with it the audio — keeps playing untouched. Off = the old
         * rebuild path, byte-identical. See [trySoftVideoExit].
         */
        var SOFT_VIDEO_EXIT_ENABLED = true

        /** A paused soft item is rebuilt as plain audio after this long (nobody hears a rebuild while paused). */
        private const val SOFT_VIDEO_PAUSE_RESTORE_DELAY_MS = 3_000L

        var INSTANT_VIDEO_SWAP_ENABLED = true

        /** Kill switch of the on-demand seamless first entry into video ([beginSeamlessVideoSwap]); off = the rebuild. */
        var SEAMLESS_VIDEO_ENTRY_ENABLED = true

        /** How long the on-demand pre-player gets to buffer picture and sound before the rebuild takes over. */
        private const val SEAMLESS_VIDEO_READY_TIMEOUT_MS = 6_000L
        /** The never-fetched URL of a video copy complete in the listen cache ([fullyCachedVideoUri]); the itag follows. */
        internal const val LISTEN_CACHE_VIDEO_URL = "https://listen-cache.googlevideo.com/videoplayback?itag="
        // Delay before pre-preparing after a track transition / video exit, so the speculative player never
        // competes with the running track's own startup buffering. 1200 ms is enough once the URL is warm
        // without waiting a full 2.5 s of dead air before the speculative path can help.
        internal const val INSTANT_VIDEO_PREPARE_DELAY_MS = 1200L

        /** How long after [markSourceSwap] a same-track transition still counts as the swap's own echo. */
        private const val SOURCE_SWAP_WINDOW_MS = 2_500L
        // Never pre-prepare inside this margin of the crossfade preload moment (preload lead + margin):
        // guarantees the video pre-player and the crossfade secondary never race to exist at once.
        private const val INSTANT_VIDEO_CROSSFADE_MARGIN_MS = 3000L
        // The live position must be at least this far inside the pre-player's buffered window at swap
        // time, or we fall back to the normal path instead of publishing a player about to rebuffer.
        private const val INSTANT_VIDEO_MIN_BUFFER_AHEAD_MS = 1500L
        /** Bounded init-segment warm before audio→video toggle (unmetered + capable only). */
        private const val VIDEO_WARM_BYTES = 768L * 1024L

        private const val MAX_GAIN_MB = 300
        private const val MIN_GAIN_MB = -1500

        // 2026-08-23 owner directive: the ONLY allowed streaming providers are the SimpMusic ones
        // (YouTube). Video mode was disabled here while the purge was being sorted out, but the owner
        // explicitly asked to KEEP the music↔video toggle ("no pierda ninguna función"): video streams
        // come from the same YouTube provider SimpMusic uses for audio, so video mode is re-enabled.
        internal const val VIDEO_PROVIDERS_ENABLED = true

        internal const val TAG = "MusicService"

        @Volatile
        var isRunning = false
            private set
    }

    private var preloadJob: kotlinx.coroutines.Job? = null

    /** Main thread. The next songs (play order) the last preload pass started from. */
    private var preloadedUpcoming: List<String> = emptyList()

    /** How many of [preloadedUpcoming] the last pass could use (the user's limit); the whole lookahead until one ran. */
    @Volatile private var preloadedLimit = PreloadPlanning.MAX_LOOKAHEAD
    private var preloadQueueChangeJob: Job? = null

    /**
     * Main thread, from [onTimelineChanged]: a queue change (reorder, remove, insert) that changes the next songs to play
     * runs the preload again; one that leaves them as they were (an append further on) does nothing. An event and one
     * short wait for a burst of changes, no polling.
     */
    private fun schedulePreloadAfterQueueChange() {
        preloadQueueChangeJob?.cancel()
        preloadQueueChangeJob = scope.launch {
            delay(300)
            val limit = preloadedLimit
            if (upcomingInPlayOrder(limit) != preloadedUpcoming.take(limit)) preloadUpcomingItems()
        }
    }

    /** T21/980: main thread. The current song whose next-songs preload waits for its first READY; null = nothing waits. */
    @Volatile private var preloadAwaitsReadyId: String? = null

    /**
     * T21/980: the track-change trigger of [preloadUpcomingItems]. A song that is not READY yet is still starting: the
     * resolves and head bytes of the songs after it wait for its STATE_READY (player event, no timer, no polling). A song
     * already READY (a gapless or crossfade advance) preloads at once, as before.
     */
    private fun preloadUpcomingItemsAfterReady(alreadyReady: Boolean) {
        if (alreadyReady) {
            preloadAwaitsReadyId = null
            preloadUpcomingItems()
        } else {
            preloadAwaitsReadyId = player.currentMediaItem?.mediaId
            // A preload of the previous song's neighbours still running would compete just the same.
            preloadJob?.cancel()
        }
    }

    private fun preloadUpcomingItems() {
        // Review C4: the IDLE mirror of another device downloads nothing (rule 7).
        if (onlyShowingMirror) return
        // T21/980: this song is still starting; its first READY runs the preload (other triggers included).
        if (preloadAwaitsReadyId != null && player.currentMediaItem?.mediaId == preloadAwaitsReadyId) return
        // Capture player state HERE on the player/callback thread (cheap, in-memory). The DataStore reads
        // (disk I/O via runBlocking) are moved INTO the coroutine below so onMediaItemTransition is never
        // blocked by a blocking disk read on the callback thread (jank / contributes to mid-song stalls).
        val currentIndex = player.currentMediaItemIndex
        if (currentIndex == androidx.media3.common.C.INDEX_UNSET) return
        // Prefetch ONLY the UPCOMING items (after the current index). The current/just-tapped track is
        // resolved by the ResolvingDataSource on play — prefetching it here double-resolves AND can poison
        // songUrlCache with a wrong-container URL.
        // The songs that PLAY next (the shuffle order when shuffle is on), not the next queue positions.
        val upcomingAll = upcomingInPlayOrder(PreloadPlanning.MAX_LOOKAHEAD)
        preloadedUpcoming = upcomingAll

        preloadJob?.cancel()
        preloadJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (!dataStore.get(iad1tya.echo.music.constants.PreloadNextSongEnabledKey, true)) return@launch
            // Offline session: a URL preload is network by definition (and its failure would only cost a timeout).
            if (PlaybackOfflineSession.isActive) return@launch
            // DATA SAVER: skip the speculative upcoming-track preload entirely — the next track
            // resolves on demand instead of ahead of time (same shape as the battery-saver skip below).
            if (dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) {
                Timber.tag(TAG).d("Preload skipped: data saver is on")
                return@launch
            }
            // Battery saver used to SKIP all preload — but with crossfade still armed that produced
            // CROSSFADE_TRACE cut-not-ready (~4s silence) on Android Auto (owner share_log-3). Keep a
            // LIGHT url-only prefetch of the next track so hard cuts (crossfade is also gated off under
            // saver) start without a resolve stall. Extras (loudness/lyrics) stay off.
            val powerSave = (getSystemService(POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
            if (powerSave) {
                Timber.tag(TAG).d("Preload: battery saver — url-only next track (extras skipped)")
            }
            // High-Performance Mode: DON'T skip entirely. Keep a LIGHT, url-only prefetch (resolve + cache the
            // stream URL so the first frame starts fast on low-end/TV/car too); only the heavier per-song
            // extras (loudness/format DB caching + lyrics) are gated OFF below. Battery Saver uses the same
            // light path (see powerSave above).
            val perfMode = iad1tya.echo.music.utils.PerformanceMode.isOn(this@MusicService)
            if (perfMode && !powerSave) {
                Timber.tag(TAG).d("Preload: high-performance mode — url-only (extras skipped)")
            }
            val urlOnlyPreload = PreloadPlanning.isUrlOnlyPreload(powerSave, perfMode)
            // Default 2 (was 1) so the very next song is ready even while the current one is still resolving;
            // under battery saver / Auto: just the next 1 URL to limit radio wakeups.
            val preloadLimit = PreloadPlanning.effectiveLimit(
                powerSave = powerSave,
                configuredLimit = dataStore.get(iad1tya.echo.music.constants.PreloadNextSongLimitKey, 2),
            )
            preloadedLimit = preloadLimit.coerceIn(0, PreloadPlanning.MAX_LOOKAHEAD)
            val preloadLyrics = dataStore.get(iad1tya.echo.music.constants.PreloadLyricsEnabledKey, true)
            // Registry 811: read the network once per preload pass, and only if an entry's tier has to be checked.
            val preloadSaverNow by lazy(LazyThreadSafetyMode.NONE) { NetworkStreamQuality.saverForCurrentNetwork(connectivityManager) }
            // Only the next N upcoming tracks per the slider (the current track is resolved on play by the
            // ResolvingDataSource). The plan drops fully-DOWNLOADED songs (they play straight from the
            // download cache — re-resolving could poison songUrlCache with a wrong-container URL) and never
            // resolves local ids or URLs already cached this session AND still valid. NOTE: do NOT also
            // skip on a player-cache hit here — see PreloadPlanning.planItems.
            val planned = PreloadPlanning.planItems(
                upcoming = upcomingAll,
                limit = preloadLimit,
                lyricsEnabled = preloadLyrics,
                urlOnly = urlOnlyPreload,
                isLocalMediaId = { it.isLocalMediaId() },
                // DATA SAVER (2026-09-13): a song COMPLETE in the listen cache replays from disk with no
                // resolve (see fullyCachedListenUri), so pre-resolving its URL is pure wasted data. This is
                // safe against the planItems NOTE: that ghost-cache path is only reached by PARTIAL copies.
                isFullyDownloaded = { downloadCache.isCached(it, 0, 1) || fullyCachedListenUri(it, null) != null },
                // HALLAZGO-042: same expiry semantics as the ResolvingDataSource above — it only
                // serves entries with expiresAt in the future. containsKey (the old check) let an
                // EXPIRED entry suppress the preload while playback still had to re-resolve, so
                // the transition paid the full resolve stall (~2-3s of silence).
                // Registry 811 (owner H6b): a URL resolved at the other network's tier is no reason to skip the preload.
                hasCachedUrl = {
                    songUrlCache[it]?.let { entry ->
                        entry.expiresAt > System.currentTimeMillis() &&
                            NetworkStreamQuality.reusable(entry.networkSaver, it == currentPlayingMediaId) { preloadSaverNow }
                    } == true
                },
            )
            for (plan in planned) {
                val mediaId = plan.mediaId
                if (plan.resolveUrl) {
                    Timber.tag(TAG).d("Preloading stream for $mediaId")
                    kotlin.runCatching {
                        val dbSong = database.song(mediaId).firstOrNull()
                        val knownArtist = dbSong?.artists?.joinToString(separator = ", ") { artist -> artist.name }?.replace(" - Topic", "")
                        
                        // Capture the quality ONCE: it is both the resolve argument and the value stamped into the
                        // cache below, and a concurrent quality change must not make those two disagree.
                        val resolveQuality = audioQuality
                        val playbackData = iad1tya.echo.music.utils.YTPlayerUtils.playerResponseForPlayback(
                            videoId = mediaId,
                            audioQuality = resolveQuality,
                            connectivityManager = connectivityManager,
                            context = this@MusicService,
                            knownArtist = knownArtist,
                            knownTitle = dbSong?.song?.title,
                            knownDurationMs = dbSong?.song?.duration?.let { if (it > 0) it * 1000L else null },
                            // Registry 811 (owner H6b): a preloaded URL is the one that will play, so it obeys the network choice too.
                            networkAwareQuality = true,
                        )

                        // Row 1544: a link asked on a network that is gone already is not kept for later.
                        playbackData.getOrNull()?.takeIf { it.networkEpoch == null || it.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value }?.let { data ->
                            // Mirror the main resolver's TTL: honour the real stream expiry instead of a
                            // hardcoded 1h (a googlevideo URL can expire sooner and would then 403).
                            // Prefetch always REQUESTS the global quality, but stamp what was DELIVERED (same
                            // predicate as the resolver + the container guard): a prefetched track that fell back
                            // must not carry a wrong pin into the persisted blob or into the guard's comparison.
                            val preMime = data.format.mimeType
                            val preQuality = DeliveredQuality.fromMimeType(preMime)
                            songUrlCache[mediaId] = CachedStream(
                                url = data.streamUrl,
                                expiresAt = System.currentTimeMillis() + (data.streamExpiresInSeconds * 1000L),
                                delivered = preQuality,
                                requested = resolveQuality,
                                networkSaver = data.networkSaver,
                                fromNewPipe = data.fromNewPipe,
                                networkEpoch = data.networkEpoch,
                            )
                            Timber.tag(TAG).d("Preloaded stream for $mediaId")

                            // FIX A: cache the loudness (FormatEntity) for the UPCOMING track NOW, so when it
                            // transitions to playing, setupLoudnessEnhancer finds a non-null format and primes the
                            // correct gain at second 0 — no audible volume swell. Mirrors the resolver's
                            // FormatEntity construction exactly. Preserve any existing row's loudness: only fill
                            // when missing, never overwrite a known loudness with null.
                            // Gated OFF in High-Performance Mode / battery saver (url-only prefetch there).
                            if (!urlOnlyPreload) kotlin.runCatching {
                                val existing = database.format(mediaId).firstOrNull()
                                val merge = PreloadPlanning.mergeLoudness(
                                    resolvedLoudnessDb = data.audioConfig?.loudnessDb,
                                    resolvedPerceptualLoudnessDb = data.audioConfig?.perceptualLoudnessDb,
                                    existingLoudnessDb = existing?.loudnessDb,
                                    existingPerceptualLoudnessDb = existing?.perceptualLoudnessDb,
                                    existingMeasuredLoudnessDb = existing?.measuredLoudnessDb,
                                )
                                val loudnessDb = merge.loudnessDb
                                val perceptualLoudnessDb = merge.perceptualLoudnessDb
                                val measuredLoudnessDb = merge.measuredLoudnessDb
                                // Mirror into the in-memory hint cache so a crossfade INTO this track can pre-level it
                                // synchronously (Fix B) with no main-thread disk read.
                                if (merge.cacheHint) {
                                    loudnessHintCache[mediaId] = effectiveLoudnessDb(loudnessDb, perceptualLoudnessDb, measuredLoudnessDb)
                                }
                                // Persist the row only when we don't already have loudness cached (nothing to gain otherwise).
                                if (merge.persistRow) {
                                    val format = data.format
                                    database.query {
                                        upsert(
                                            iad1tya.echo.music.db.entities.FormatEntity(
                                                id = mediaId,
                                                itag = format.itag,
                                                mimeType = format.mimeType.split(";")[0],
                                                // Derive the codec safely. split("codecs=")[1] threw IndexOutOfBounds for a
                            // mimeType with no codecs parameter; and an empty codec reads back as OPUS, which
                            // makes the format guard mis-fire on EVERY open for a LOSSLESS/SAAVN user — the
                            // #57 mechanism. Fall back to the container, then to the row we already have.
                            codecs = codecsFromMimeType(format.mimeType, existing?.codecs),
                                                bitrate = format.bitrate,
                                                sampleRate = format.audioSampleRate,
                                                contentLength = format.contentLength ?: 0L,
                                                loudnessDb = loudnessDb,
                                                perceptualLoudnessDb = perceptualLoudnessDb,
                                                measuredLoudnessDb = measuredLoudnessDb,
                                                playbackUrl = data.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                                            )
                                        )
                                    }
                                    Timber.tag(TAG).d("Preloaded format/loudness for $mediaId (loudnessDb=$loudnessDb, perceptualLoudnessDb=$perceptualLoudnessDb)")
                                }
                            }.onFailure { e ->
                                if (e is CancellationException) throw e
                                Timber.tag(TAG).w(e, "Preload: failed to cache format/loudness for $mediaId")
                            }
                        }
                    }.onFailure { e ->
                        if (e is CancellationException) throw e
                        Timber.tag(TAG).w("Preload: failed to resolve stream for $mediaId (${e.javaClass.simpleName})")
                    }
                }

                if (plan.preloadLyrics) {
                    val dbLyrics = database.lyrics(mediaId).firstOrNull()
                    if (dbLyrics == null) {
                        Timber.tag(TAG).d("Preloading lyrics for $mediaId")
                        val dbSong = database.song(mediaId).firstOrNull()
                        if (dbSong != null) {
                            kotlin.runCatching {
                                val metadata = iad1tya.echo.music.models.MediaMetadata(
                                    id = dbSong.song.id,
                                    title = dbSong.song.title,
                                    artists = dbSong.artists.map { artist -> iad1tya.echo.music.models.MediaMetadata.Artist(artist.id, artist.name) },
                                    duration = dbSong.song.duration,
                                    thumbnailUrl = dbSong.song.thumbnailUrl
                                )
                                val lyricsResult = lyricsHelper.getLyrics(metadata)
                                database.query {
                                    // The provider MUST be recorded. Omitting it let the column fall
                                    // back to "Unknown", which erased the provenance of every
                                    // preloaded row and hid real LrcLib results behind an
                                    // unattributable label.
                                    upsert(
                                        iad1tya.echo.music.db.entities.LyricsEntity(
                                            id = mediaId,
                                            lyrics = lyricsResult.lyrics,
                                            provider = lyricsResult.provider,
                                        ),
                                    )
                                }
                                Timber.tag(TAG).d("Preloaded lyrics for $mediaId")
                            }.onFailure { if (it is CancellationException) throw it }
                        }
                    }
                }
            }
            // 980: with the URLs in place, the first seconds of the next songs go to disk (inside preloadJob, so a
            // new track or queue change cancels it like the rest of this pass).
            prefetchUpcomingHeads(planned.map { it.mediaId }, preloadLimit, urlOnlyPreload)
        }
    }

    /**
     * 980 (owner 2026-12-06, from Levyra: «que la siguiente canción empiece al instante»). Writes the first bytes of
     * the next 1–3 songs' already-resolved streams into [playerCache] under the key the player reads them with, so a
     * skip or a crossfade starts from disk instead of waiting for the first network bytes. Never resolves a URL, never
     * retries, one song at a time; decisions in [HeadPrefetchPlanning]. IO, called from [preloadUpcomingItems].
     */
    private suspend fun prefetchUpcomingHeads(planned: List<String>, limit: Int, urlOnlyPreload: Boolean) {
        val allowed = HeadPrefetchPlanning.allowed(
            dataSaver = dataSaverEnabled,
            urlOnlyPreload = urlOnlyPreload,
            offline = PlaybackOfflineSession.isActive || dataStore.get(OfflineModeKey, false),
            // A VPN or an IPv6-only network carries traffic and never reports VALIDATED (row 284): the screens' reading.
            networkValidated = iad1tya.echo.music.utils.AutoOfflinePolicy.reachable(
                online = iad1tya.echo.music.utils.NetworkState.online.value,
                lackedInternetEpoch = iad1tya.echo.music.utils.NetworkState.lackedInternetEpoch.value,
                epoch = iad1tya.echo.music.utils.NetworkState.epoch.value,
                validated = iad1tya.echo.music.utils.NetworkState.validated.value,
            ),
            videoMode = _videoMode.value,
            songCacheDisabled = iad1tya.echo.music.App.songCacheSizeMb(this) == 0,
        )
        if (!allowed) return
        // With shuffle on, the queue's next positions are not the next songs: heads only for the planned ones that play next.
        val playOrder = withContext(Dispatchers.Main) { upcomingInPlayOrder(limit) }
        val saverNow by lazy(LazyThreadSafetyMode.NONE) { NetworkStreamQuality.saverForCurrentNetwork(connectivityManager) }
        val nextToPlay = HeadPrefetchPlanning.inPlayOrder(planned, playOrder, limit)
        val targets = HeadPrefetchPlanning.targets(nextToPlay, isLocalMediaId = { it.isLocalMediaId() }) { mediaId ->
            // The same live-and-reusable test as the preload's hasCachedUrl: the URL the resolver will serve.
            songUrlCache[mediaId]?.takeIf { entry ->
                entry.expiresAt > System.currentTimeMillis() &&
                    NetworkStreamQuality.reusable(entry.networkSaver, mediaId == currentPlayingMediaId) { saverNow }
            }?.let { entry ->
                val uri = entry.url.toUri()
                HeadPrefetchPlanning.Stream(
                    host = uri.host,
                    itag = uri.getQueryParameter("itag"),
                    contentLength = uri.getQueryParameter("clen")?.toLongOrNull(),
                    deliveredAsRequested = entry.delivered != null && entry.delivered == entry.requested &&
                        entry.requested == audioQuality,
                )
            }
        }
        for (target in targets) {
            // The song playing now always wins: only while it is READY, the target is still ahead in play order and no
            // stream resolve of the player is running. Checked once per song, never waited for.
            val stillAhead = withContext(Dispatchers.Main) {
                player.playbackState == Player.STATE_READY &&
                    target.mediaId in upcomingInPlayOrder(PreloadPlanning.MAX_LOOKAHEAD)
            }
            if (!stillAhead || audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy) return
            val url = songUrlCache[target.mediaId]?.url ?: continue
            writeStreamHead(target.mediaId, url, target.bytes)
        }
    }

    /**
     * 980: the ids of the next [count] songs in the order the player plays them — the shuffle order when shuffle is
     * on (`getNextWindowIndex`, the same walk as [findNextOfflinePlayableIndex]); never wraps around. Main thread.
     */
    private fun upcomingInPlayOrder(count: Int): List<String> {
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        if (timeline.isEmpty || index == C.INDEX_UNSET) return emptyList()
        val window = Timeline.Window()
        val ids = ArrayList<String>()
        while (ids.size < count) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) break
            ids.add(timeline.getWindow(index, window).mediaItem.mediaId)
        }
        return ids
    }

    /**
     * 980: the first [bytes] of [url] into [playerCache] under the key the player's own factory derives
     * (`yt-stream-<id>-<itag>`), fetched through the player's network chain (shared client, chunker). The bytes go to
     * memory first and are committed in one short locked write: a slow or stalled download never holds a cache lock the
     * player could run into while it loads the same song (it would then skip caching that stretch and leave a hole in
     * the listen copy). No content length is recorded, so the head never counts as a complete copy (a stream shorter
     * than its head is skipped by [HeadPrefetchPlanning.targets] when the URL states its length). Marked with
     * [HeadPrefetchPlanning.HEAD_MARKER] so «En caché» never lists a song that only has its head.
     */
    private suspend fun writeStreamHead(mediaId: String, url: String, bytes: Long) {
        try {
            val uri = url.toUri()
            val key = stableStreamCacheKeyFactory.buildCacheKey(
                androidx.media3.datasource.DataSpec.Builder().setUri(uri).setKey(mediaId).build(),
            )
            val marked = playerCache.getContentMetadata(key).get(HeadPrefetchPlanning.HEAD_MARKER, 0L) == 1L
            val from = playerCache.getCachedLength(key, 0L, bytes).coerceAtLeast(0L)
            val write = HeadPrefetchPlanning.shouldWrite(
                cachedFromStart = from,
                cachedTotal = playerCache.getCachedSpans(key).sumOf { it.length },
                marked = marked,
                bytes = bytes,
            )
            // The player is loading this song itself (it holds the range while it writes): left to the player.
            if (!write || !headRangeFree(key, from, bytes - from)) return
            val head = downloadHead(uri, from, bytes - from)
            // A stream that ended before its head is a whole track: never cached by the prefetch.
            if (head.size.toLong() < bytes - from || !commitHead(uri, key, from, head, marked)) return
            Timber.tag(TAG).i("Head prefetched for $mediaId (${(from + head.size) / 1024} KB)")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!coroutineContext.isActive) throw kotlinx.coroutines.CancellationException("head prefetch cancelled")
            // Expired URL, 403, no network, cache error: silently skipped, never retried (the reason class only).
            Timber.tag(TAG).i("Head prefetch skipped for $mediaId: ${e.javaClass.simpleName}")
        }
    }

    /** 980: true when nobody holds [position, position + length) of [key] now (the player locks what it writes). */
    private fun headRangeFree(key: String, position: Long, length: Long): Boolean {
        val span = playerCache.startReadWriteNonBlocking(key, position, length) ?: return false
        if (span.isHoleSpan) playerCache.releaseHoleSpan(span)
        return span.isHoleSpan
    }

    /** 980: up to [length] bytes of [uri] from [position] through the player's network chain; stops when cancelled. */
    private suspend fun downloadHead(uri: android.net.Uri, position: Long, length: Long): ByteArray {
        val source = ChunkingDataSourceFactory(OkHttpDataSource.Factory(audioOkHttpClient)).createDataSource()
        val out = java.io.ByteArrayOutputStream(length.toInt())
        try {
            source.open(androidx.media3.datasource.DataSpec.Builder().setUri(uri).setPosition(position).setLength(length).build())
            val buffer = ByteArray(32 * 1024)
            while (out.size() < length) {
                if (!coroutineContext.isActive) throw kotlinx.coroutines.CancellationException("head prefetch cancelled")
                val read = source.read(buffer, 0, minOf(buffer.size.toLong(), length - out.size()).toInt())
                if (read == C.RESULT_END_OF_INPUT) break
                out.write(buffer, 0, read)
            }
        } finally {
            runCatching { source.close() }
        }
        return out.toByteArray()
    }

    /** 980: [data] at [position] of [key] in one short locked write; false when the player took the range meanwhile. */
    private fun commitHead(uri: android.net.Uri, key: String, position: Long, data: ByteArray, marked: Boolean): Boolean {
        val span = playerCache.startReadWriteNonBlocking(key, position, data.size.toLong()) ?: return false
        if (!span.isHoleSpan) return false
        try {
            if (!marked) {
                playerCache.applyContentMetadataMutations(
                    key,
                    androidx.media3.datasource.cache.ContentMetadataMutations().set(HeadPrefetchPlanning.HEAD_MARKER, 1L),
                )
            }
            val length = if (span.isOpenEnded) data.size.toLong() else minOf(data.size.toLong(), span.length)
            val sink = androidx.media3.datasource.cache.CacheDataSink(
                playerCache,
                androidx.media3.datasource.cache.CacheDataSink.DEFAULT_FRAGMENT_SIZE,
            )
            sink.open(
                androidx.media3.datasource.DataSpec.Builder().setUri(uri).setKey(key).setPosition(position).setLength(length).build(),
            )
            try {
                sink.write(data, 0, length.toInt())
            } finally {
                sink.close()
            }
        } finally {
            playerCache.releaseHoleSpan(span)
        }
        return true
    }
}

/**
 * One autoplay suggestion chip for the queue's Autoplay footer (YT Music parity). [label] is what the
 * chip shows (localized for the default related chip; artist/mix names come from YouTube as-is),
 * [endpoint] is the WatchEndpoint the autoplay is re-seeded from when the chip is selected, and [kind]
 * distinguishes the default related chip from artist radios and mixes/playlists.
 */
data class AutoplayChip(
    val label: String,
    val endpoint: WatchEndpoint,
    val kind: Kind,
) {
    enum class Kind { RELATED, ARTIST, MIX }
}

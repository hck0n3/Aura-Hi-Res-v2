

package iad1tya.echo.music.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.getCurrentQueueIndex
import iad1tya.echo.music.extensions.getQueueWindows
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.playback.MusicService.MusicBinder
import iad1tya.echo.music.playback.queues.Queue
import iad1tya.echo.music.utils.reportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleEventObserver

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerConnection(
    context: Context,
    binder: MusicBinder,
    val database: MusicDatabase,
    scope: CoroutineScope,
    private val lifecycle: Lifecycle,
) : Player.Listener, DefaultLifecycleObserver {
    private companion object {
        private const val TAG = "PlayerConnection"
        private const val PLAYER_INIT_TIMEOUT_MS = 5000L
        // Comfortably above MusicService's own internal seed bounds (15s) so the watchdog never clears
        // isAdvancingIntoRadio while a seed already in flight is still genuinely working.
        private const val ADVANCE_INTO_RADIO_TIMEOUT_MS = 20_000L
    }

    val service = binder.service
    private val playerReadinessFlow = service.isPlayerReady
    
    
    private fun getPlayerSafe(): ExoPlayer {
        return try {
            if (!playerReadinessFlow.value) {
                Timber.tag(TAG).w("Player accessed before service initialization complete; returning best-effort reference")
            }
            service.player
        } catch (e: UninitializedPropertyAccessException) {
            Timber.tag(TAG).e(e, "Fatal: player property accessed but not initialized")
            throw IllegalStateException("MusicService.player not initialized; possible race condition in service startup", e)
        }
    }

    
    val player: ExoPlayer
        get() = getPlayerSafe()

    
    private val isPlayerInitialized = MutableStateFlow(service.isPlayerReady.value)

    val playbackState: MutableStateFlow<Int>
    private val playWhenReady: MutableStateFlow<Boolean>
    val isPlaying: kotlinx.coroutines.flow.StateFlow<Boolean>
    
    private val isLifecycleValid: Boolean
        get() = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    init {
        Timber.tag(TAG).d("PlayerConnection init: playerReady=${playerReadinessFlow.value}")
        
        
        val initialState = try {
            val initialPlayer = getPlayerSafe()
            Triple(initialPlayer.playbackState, initialPlayer.playWhenReady, 
                   initialPlayer.playWhenReady && initialPlayer.playbackState != STATE_ENDED)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during PlayerConnection initialization, using defaults")
            Triple(Player.STATE_IDLE, false, false)
        }
        
        playbackState = MutableStateFlow(initialState.first)
        playWhenReady = MutableStateFlow(initialState.second)
        isPlaying = combine(playbackState, playWhenReady) { state, ready ->
            ready && state != STATE_ENDED
        }.stateIn(
            scope,
            SharingStarted.Lazily,
            initialState.third
        )
        
        
        scope.launch {
            playerReadinessFlow.collect { ready ->
                isPlayerInitialized.value = ready
                if (ready) {
                    Timber.tag(TAG).d("Service player initialization detected by PlayerConnection")
                }
            }
        }
        
        // Register as lifecycle observer
        lifecycle.addObserver(this)
        
        Timber.tag(TAG).d("PlayerConnection state flows initialized successfully")
    }
    
    
    val isEffectivelyPlaying = combine(
        isPlaying,
        service.castConnectionHandler?.isCasting ?: MutableStateFlow(false),
        service.castConnectionHandler?.castIsPlaying ?: MutableStateFlow(false)
    ) { localPlaying, isCasting, castPlaying ->
        if (isCasting) castPlaying else localPlaying
    }.stateIn(
        scope,
        SharingStarted.Lazily,
        player.playbackState != STATE_ENDED && player.playWhenReady
    )
    
    val mediaMetadata = MutableStateFlow(player.currentMetadata)

    init {
        // Row 2005: the song on screen shows its real artists as soon as they are found.
        scope.launch {
            iad1tya.echo.music.utils.ArtistCreditRepair.repaired.collect {
                mediaMetadata.value = mediaMetadata.value?.let(iad1tya.echo.music.utils.ArtistCreditRepair::corrected)
            }
        }
    }

    val currentSong =
        mediaMetadata.flatMapLatest {
            database.song(it?.id)
        }

    init {
        // Owner 2026-12-24 (cloud songs with no cover): the cover a cloud song gets while it plays shows on the player.
        scope.launch {
            currentSong.collect { song ->
                val meta = mediaMetadata.value ?: return@collect
                val cover = song?.song?.thumbnailUrl
                if (song?.id == meta.id && cover != null && cover != meta.thumbnailUrl &&
                    iad1tya.echo.music.cloud.CloudSongIds.isCloud(meta.id)
                ) {
                    mediaMetadata.value = meta.copy(thumbnailUrl = cover)
                }
            }
        }
    }
    /**
     * Lyrics must follow the AUDIBLE song during a crossfade (outgoing pin), not the already-published
     * incoming [mediaMetadata]. Otherwise the panel shows the next track's lyrics while the previous
     * song is still hearing — the exact "la letra no coincide" report.
     */
    val lyricsMediaMetadata = combine(mediaMetadata, service.crossfadeOutgoingMetadata) { live, outgoing ->
        outgoing ?: live
    }.stateIn(scope, SharingStarted.Eagerly, player.currentMetadata)
    val currentLyrics = lyricsMediaMetadata.flatMapLatest { meta ->
        database.lyrics(meta?.id)
    }
    val currentFormat =
        mediaMetadata.flatMapLatest { mediaMetadata ->
            database.format(mediaMetadata?.id)
        }

    /** True while the CURRENT song is in the "No me gusta" store (live: current mediaId × DislikeStore). */
    val currentSongDisliked: kotlinx.coroutines.flow.StateFlow<Boolean> =
        combine(mediaMetadata, service.dislikeStore.disliked) { meta, disliked ->
            val id = meta?.id
            id != null && disliked.songDisliked(id, meta.title, meta.artists.firstOrNull()?.name)
        }.stateIn(scope, SharingStarted.Lazily, false)

    /** Autoplay suggestion chips for the queue footer (YT Music parity); see MusicService.autoplayChips. */
    val autoplayChips: kotlinx.coroutines.flow.StateFlow<List<AutoplayChip>> = service.autoplayChips

    /** Fila 356 — the style the smart queue follows ("Siguiendo: Cumbia · cristiana"), or null. */
    val styleFollow: kotlinx.coroutines.flow.StateFlow<iad1tya.echo.music.reco.StyleContinuity.Follow?> =
        service.exactStyle.follow

    /** Row 2135 — what is recognised of the music playing, shown (and correctable) while [styleFollow] is still null. */
    val styleFollowPreview: kotlinx.coroutines.flow.StateFlow<iad1tya.echo.music.reco.StyleContinuity.Follow?> =
        service.exactStyle.followPreview

    fun refreshStylePreview() {
        try {
            service.refreshStylePreview()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in refreshStylePreview")
        }
    }

    /** Fila 356 — the user's correction of [styleFollow]; null goes back to what the app detected. */
    fun setStyleOverride(override: iad1tya.echo.music.reco.StyleContinuity.Override?) {
        if (shouldBlockPlaybackChanges?.invoke() == true) return
        try {
            if (override == null) service.clearExactFaithOverride()
            service.setExactStyleOverride(override)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setStyleOverride")
        }
    }

    /** Owner 2026-12-17 — the user's correction of the queue's faith in [styleFollow] («No es cristiana» / «Es cristiana»). */
    fun setFaithOverride(christian: Boolean) {
        if (shouldBlockPlaybackChanges?.invoke() == true) return
        try {
            service.setExactFaithOverride(christian)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setFaithOverride")
        }
    }

    /** Owner 2026-12-20 — «Cambiar la cola a cristiana / secular»: the faith correction, and the queue rebuilt in that faith. */
    fun rebuildQueueForFaith(christian: Boolean) {
        if (shouldBlockPlaybackChanges?.invoke() == true) return
        try {
            service.rebuildQueueForFaith(christian)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in rebuildQueueForFaith")
        }
    }

    /** Row 1690 — the moment the smart queue follows («Momento: ejercicio»), detected or chosen, or null. */
    internal val sessionMoment: kotlinx.coroutines.flow.StateFlow<SessionMoment.Active?> = service.listenLearning.moment.active

    /** Row 1690 — the user's pick in the «Momento» chip; null = «Quitar» (no moment and no detection for the session). */
    internal fun setSessionMoment(moment: SessionMoment.Moment?) {
        if (shouldBlockPlaybackChanges?.invoke() == true) return
        try {
            service.chooseSessionMoment(moment)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setSessionMoment")
        }
    }

    /** The chip currently steering the autoplay (default = the "related" chip of the live seed). */
    val autoplaySelectedChip: kotlinx.coroutines.flow.StateFlow<AutoplayChip?> = service.autoplaySelectedChip

    /**
     * Pending "¿volver a la cola anterior?" offer, or null. Read-only mirror of
     * [MusicService.previousQueueOffer]; the shell shows it as a snackbar.
     */
    val previousQueueOffer: kotlinx.coroutines.flow.StateFlow<PreviousQueueOffer?> =
        service.previousQueueOffer

    /**
     * Accept the offer. Blocked for a Listen Together GUEST for the same reason as
     * [startRadioSeamlessly]: a guest must never re-point the shared queue.
     */
    fun resumePreviousQueue() {
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag(TAG).d("resumePreviousQueue blocked - Listen Together guest")
            return
        }
        try {
            service.resumePreviousQueue()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in resumePreviousQueue")
        }
    }

    /** The offer was declined or expired on its own. Never touches playback. */
    fun dismissPreviousQueueOffer() {
        try {
            service.dismissPreviousQueueOffer()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in dismissPreviousQueueOffer")
        }
    }

    val queueTitle = MutableStateFlow<String?>(null)
    val queueWindows = MutableStateFlow<List<Timeline.Window>>(emptyList())
    val currentMediaItemIndex = MutableStateFlow(-1)
    val currentWindowIndex = MutableStateFlow(-1)

    val shuffleModeEnabled = MutableStateFlow(false)
    val repeatMode = MutableStateFlow(REPEAT_MODE_OFF)

    val canSkipPrevious = MutableStateFlow(true)
    val canSkipNext = MutableStateFlow(true)

    /**
     * True from the moment Next is pressed at the end of a finite queue (no radio item appended yet)
     * until the song actually changes, or a bound expires. [updateCanSkipPreviousAndNext] deliberately
     * keeps [canSkipNext] true in this state so the tap can start the radio at all — which meant the tap
     * had NO visible acknowledgment while [MusicService.startRadioSeamlessly] ran its real network round
     * trip (YouTube lookup + radio/related fetch, genre profiling — several seconds on a normal
     * connection). Owner report, round 3: "le doy cambiar [y] cuesta mucho que reaccione". The UI can
     * show a brief loading state on the Next control while this is true instead of looking frozen.
     */
    val isAdvancingIntoRadio: StateFlow<Boolean> get() = _isAdvancingIntoRadio
    private val _isAdvancingIntoRadio = MutableStateFlow(false)
    private var advanceIntoRadioWatchdog: Job? = null

    val error = MutableStateFlow<PlaybackException?>(null)
    val isMuted = service.isMuted
    val videoMode = service.videoMode
    val videoUrl = service.videoUrl
    val mixActive = service.mixActive

    /**
     * Timeline boundary between the user's own list and the infinite radio: a queue window whose
     * `firstPeriodIndex` is `< listQueueSize` came from the list he started, anything at or after it was
     * appended by the radio. `0` means "no list context" (a radio/mix queue, or an externally adopted
     * one) — treat the whole queue as one block then. Read-only mirror of MusicService.listQueueSize.
     */
    val listQueueSize = service.listQueueSize

    // True only while a crossfade swap is in progress (backed by MusicService's MutableStateFlow). The UI
    // reads this to react to the swap (e.g. suppress the spurious null-item transition the fading player fires).
    val isCrossfading: kotlinx.coroutines.flow.StateFlow<Boolean> = service.isCrossfadingFlow
    /**
     * Metadata of the track that is still AUDIBLE while a crossfade swap is in flight (the outgoing, fading
     * player), null whenever no swap is in flight. Only the LYRICS view reads it: everything else — the
     * now-playing UI, notification, widget, Android Auto — keeps following [mediaMetadata], which the swap
     * still publishes at the exact same moment it always did.
     */
    val crossfadeOutgoingMetadata = service.crossfadeOutgoingMetadata

    /**
     * Live position of that outgoing player, or null when it is not readable (no swap, already committed,
     * released). Callers MUST fall back to [player].currentPosition on null. Main thread only.
     */
    fun crossfadeOutgoingPositionMs(): Long? =
        try {
            service.crossfadeOutgoingPositionMs()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error reading crossfade outgoing position")
            null
        }

    fun toggleVideoMode() = service.toggleVideoMode()

    /** Owner 2026-12-08: the phone's «Calidad de vídeo» (0 = Auto), kept for every video; the playing one reloads at it. */
    fun setVideoQuality(height: Int) = service.setVideoQuality(height)

    fun phoneMaxVideoDim(): Int = service.phoneMaxVideoDim()
    fun exitVideoMode() = service.exitVideoMode()
    /** Enter sticky video mode if not already on (e.g. play from Exported videos). */
    fun enterVideoModeIfNeeded(forceFromUserTap: Boolean = false) = service.enterVideoModeIfNeeded(forceFromUserTap)

    /**
     * Reload the currently-playing track forcing the Opus (WebM/Opus) audio format, continuing playback at
     * the current position. Delegates to [MusicService.refetchCurrentInOpus].
     */
    fun refetchCurrentInOpus() {
        try {
            service.refetchCurrentInOpus()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in refetchCurrentInOpus")
        }
    }

    val waitingForNetworkConnection = service.waitingForNetworkConnection
    
    
    var shouldBlockPlaybackChanges: (() -> Boolean)? = {
        runCatching { service.listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false).also { blocked ->
            if (blocked) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    runCatching {
                        android.widget.Toast.makeText(
                            service,
                            iad1tya.echo.music.R.string.listen_together_guest_queue_locked,
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }

    // `allowInternalSync` used to sit here as an escape hatch for the Listen Together bridge, which
    // reached the player THROUGH this class. The bridge now talks to MusicService's player directly
    // (it is the service that owns the room's playback, not whatever screen happens to be alive), so
    // nothing ever set the flag any more — and a guard nobody can lift is exactly the kind of dead
    // switch this project's registry calls a placebo.

    var onSkipPrevious: (() -> Unit)? = null
    var onSkipNext: (() -> Unit)? = null

    private var attachedPlayer: Player? = null

    init {
        try {
            
            scope.launch {
                service.playerFlow.collect { newPlayer ->
                    if (newPlayer != null && newPlayer != attachedPlayer) {
                        updateAttachedPlayer(newPlayer)
                    }
                }
            }
            
            
            if (attachedPlayer == null && service.isPlayerReady.value) {
                 updateAttachedPlayer(player)
            }

            Timber.tag(TAG).d("PlayerConnection flow observer registered")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Failed to initialize PlayerConnection listener or state")
            
            throw e
        }
    }

    private fun updateAttachedPlayer(newPlayer: Player) {
        attachedPlayer?.removeListener(this)
        attachedPlayer = newPlayer
        newPlayer.addListener(this)
        
        
        playbackState.value = newPlayer.playbackState
        playWhenReady.value = newPlayer.playWhenReady
        // Re-attaching on reconnect / player swap: if the new player momentarily has no current item (null
        // metadata), KEEP the last-known metadata instead of blanking the now-playing UI. The next real
        // transition / onMediaMetadataChanged refreshes it.
        mediaMetadata.value = newPlayer.currentMetadata ?: mediaMetadata.value
        queueTitle.value = service.queueTitle
        queueWindows.value = newPlayer.getQueueWindows()
        currentWindowIndex.value = newPlayer.getCurrentQueueIndex()
        currentMediaItemIndex.value = newPlayer.currentMediaItemIndex
        shuffleModeEnabled.value = newPlayer.shuffleModeEnabled
        repeatMode.value = newPlayer.repeatMode
        
        Timber.tag(TAG).d("Attached to new player instance: $newPlayer")
    }

    /** [playWhenReady] false: the list loads paused (owner 2026-12-22, a paused song kept at the head of a refocused request). */
    fun playQueue(queue: Queue, playWhenReady: Boolean = true) {
        if (!playerReadinessFlow.value) {
            Timber.tag(TAG).w("playQueue called before player ready; delegating to service")
        }
        try {
            if (playWhenReady && !player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("queue")
            // Row 1594: every list start is logged with the code that asked for it (the owner's log showed the queue
            // bouncing between two songs with no line naming who started them). Class/method names only, no user data.
            val caller = Throwable().stackTrace.getOrNull(1)?.let { "${it.className.substringAfterLast('.')}.${it.methodName}" }
            Timber.tag(TAG).i("PLAY_QUEUE src=%s playing=%b", caller ?: "?", player.playWhenReady)
            service.playQueueManually(queue, playWhenReady) // row 1361
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in playQueue")
            throw e
        }
    }

    /** Row 2286: a list from the TV's «Pedir música» ([MusicService.playRequestedList]). */
    fun playRequestedList(queue: Queue, playWhenReady: Boolean = true) {
        if (playWhenReady && !player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("queue")
        Timber.tag(TAG).i("PLAY_QUEUE src=request playing=%b", player.playWhenReady)
        service.playRequestedList(queue, playWhenReady)
    }

    /**
     * The Enhanced Shuffle context of the live queue, or null. Read at click time by the player's
     * shuffle button so it can offer «continuar o empezar de cero» exactly as the list screens do.
     */
    val shuffleContextId: String?
        get() = runCatching { service.currentShuffleContextId }.getOrNull()

    /**
     * The list the live queue was started from, also once its radio carries on past it (the radio drops [shuffleContextId] but
     * keeps the origin), or null. Set with each new queue, so it never names the previous one. The player's «Reproduciendo desde»
     * opens it (owner 2026-12-06).
     */
    val sourceContextId: String?
        get() = runCatching { service.radioOriginContextId }.getOrNull()

    /** The live queue's [iad1tya.echo.music.playback.queues.ListQueue.sourceRoute] (row 995), or null. */
    val sourceRoute: String?
        get() = runCatching { service.queueSourceRoute }.getOrNull()

    /**
     * Shuffle the live queue with the no-repeat algorithm: [resetMemory] `false` continues the lap,
     * `true` starts a fresh one (this context's memory is wiped first).
     *
     * Blocked for a Listen Together GUEST for the same reason as [startRadioSeamlessly]: a guest must
     * never re-point the shared queue.
     */
    fun shuffleLiveQueue(resetMemory: Boolean) {
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag(TAG).d("shuffleLiveQueue blocked - Listen Together guest")
            return
        }
        try {
            service.shuffleLiveQueue(resetMemory)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in shuffleLiveQueue")
        }
    }

    fun startRadioSeamlessly() {
        
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag("PlayerConnection").d("startRadioSeamlessly blocked - Listen Together guest")
            return
        }
        if (!playerReadinessFlow.value) {
            Timber.tag(TAG).w("startRadioSeamlessly called before player ready; delegating to service")
        }
        try {
            service.startRadioSeamlessly()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in startRadioSeamlessly")
            throw e
        }
    }

    fun playNext(item: MediaItem) = playNext(listOf(item))

    fun playNext(items: List<MediaItem>) {
        
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag("PlayerConnection").d("playNext blocked - Listen Together guest")
            return
        }
        try {
            service.playNext(service.withoutNotRecommended(items))
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in playNext")
            throw e
        }
    }

    fun addToQueue(item: MediaItem) = addToQueue(listOf(item))

    fun addToQueue(items: List<MediaItem>) {
        
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag("PlayerConnection").d("addToQueue blocked - Listen Together guest")
            return
        }
        try {
            service.addToQueue(service.withoutNotRecommended(items))
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in addToQueue")
            throw e
        }
    }

    /** See [MusicService.extendQueueForContext]. */
    fun extendQueueForContext(contextId: String, items: List<MediaItem>) {
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag("PlayerConnection").d("extendQueueForContext blocked - Listen Together guest")
            return
        }
        try {
            service.extendQueueForContext(contextId, items)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in extendQueueForContext")
            throw e
        }
    }

    fun toggleLike() {
        try {
            // Playing on another of my devices: the heart belongs to THAT song, not to whatever this device last had.
            if (iad1tya.echo.music.devicesync.RemotePlayback.like()) return
            service.toggleLike()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in toggleLike")
        }
    }

    fun dislikeCurrentSong() {
        try {
            service.dislikeCurrentSong()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in dislikeCurrentSong")
        }
    }

    /**
     * Toggleable dislike for the current song: undo (store-only removal, no skip) if already disliked,
     * else the full dislike flow (dislike + unlike-if-liked via UPSERT + purge + skip). Observe
     * [currentSongDisliked] for the live state.
     */
    fun toggleDislikeCurrentSong() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.dislike()) return
            service.toggleDislikeCurrentSong()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in toggleDislikeCurrentSong")
        }
    }

    /** UI → service: the full-screen player sheet was expanded (true) or collapsed (false). */
    fun setPlayerSheetExpanded(expanded: Boolean) {
        try {
            service.setPlayerSheetExpanded(expanded)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setPlayerSheetExpanded")
        }
    }

    /** Re-seed the autoplay tail from [chip]'s endpoint (blocked for Listen Together guests, like
     *  startRadioSeamlessly — a guest must never mutate the shared queue). */
    fun selectAutoplayChip(chip: AutoplayChip) {
        if (shouldBlockPlaybackChanges?.invoke() == true) {
            Timber.tag(TAG).d("selectAutoplayChip blocked - Listen Together guest")
            return
        }
        try {
            service.selectAutoplayChip(chip)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in selectAutoplayChip")
        }
    }

    /**
     * Set (or clear) the active Home MOOD that biases the infinite radio's seed. Non-null [params] makes the
     * next radio seed/append come from that mood's Home feed instead of the last song (still taste/relatedness
     * ordered); null restores last-song seeding. Delegates to [MusicService.setActiveMood]. Called by the Home
     * mood UI.
     */
    fun setActiveMood(params: String?, title: String?) {
        try {
            service.setActiveMood(params, title)
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in setActiveMood")
        }
    }

    fun toggleMute() {
        service.toggleMute()
    }

    fun setMuted(muted: Boolean) {
        service.setMuted(muted)
    }

    fun toggleLibrary() {
        try {
            service.toggleLibrary()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in toggleLibrary")
        }
    }

    
    fun togglePlayPause() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.toggle()) return
            val castHandler = service.castConnectionHandler
            // Registry row 473: proves that a tap REACHED the player and from which state (INFO = in the shared log;
            // booleans and ints only, no title / artist / id). A tap that never shows here was lost in the UI.
            Timber.tag(TAG).i(
                "PLAY_TOGGLE playWhenReady=%b state=%d casting=%b",
                player.playWhenReady,
                player.playbackState,
                castHandler?.isCasting?.value == true,
            )
            if (castHandler?.isCasting?.value == true) {
                if (castHandler.castIsPlaying.value) {
                    castHandler.pause()
                } else {
                    castHandler.play()
                }
            } else {
                if (!player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("toggle")
                player.togglePlayPause()
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in togglePlayPause")
        }
    }
    
    
    fun play() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.play()) return
            val castHandler = service.castConnectionHandler
            if (castHandler?.isCasting?.value == true) {
                castHandler.play()
            } else {
                if (!player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("play")
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                player.playWhenReady = true
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in play")
        }
    }
    
    
    fun pause() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.pause()) return
            val castHandler = service.castConnectionHandler
            if (castHandler?.isCasting?.value == true) {
                castHandler.pause()
            } else {
                player.playWhenReady = false
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in pause")
        }
    }

    
    fun seekTo(position: Long) {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.seekTo(position)) return
            val castHandler = service.castConnectionHandler
            if (castHandler?.isCasting?.value == true) {
                castHandler.seekTo(position)
            } else {
                player.seekTo(position)
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in seekTo")
        }
    }

    fun seekToNextOrStartRadio() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.next()) return
            val castHandler = service.castConnectionHandler
            if (castHandler?.isCasting?.value == true) {
                castHandler.skipToNext()
                return
            }
            service.commitPendingManualChange() // row 1341: decide with the song the user is already skipping to
            if (player.hasNextMediaItem()) {
                if (!player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("next")
                service.seekToNextSongManually() // row 1307
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                }
                player.playWhenReady = true
                onSkipNext?.invoke()
            } else if (player.mediaItemCount > 0) {
                // Finite queue end: ask the service to jump into the radio as soon as items land,
                // even if the last album/playlist song is still playing. If a B3 head-start seed is
                // already in flight, only arm the advance — never launch a second seed (#60).
                service.requestAdvanceIntoRadio()
                if (!service.isRadioSeedInFlight) {
                    startRadioSeamlessly()
                }
                armAdvanceIntoRadioWatchdog()
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in seekToNextOrStartRadio")
        }
    }

    fun seekToNext() {
        seekToNextOrStartRadio()
    }

    /**
     * Polls (bounded, [ADVANCE_INTO_RADIO_TIMEOUT_MS]) for the current song to actually change after a
     * manual Next at the end of a finite queue, publishing [isAdvancingIntoRadio] for the UI meanwhile.
     * Polling — not a listener callback — because what this measures is specifically "did the SONG the
     * user is hearing change", which is exactly what MusicService's own appendSeed does synchronously
     * (seekTo the new song + play) once the radio lands; a plain timeline/media-item-transition callback
     * would also fire for the B3 head-start's own background append, which changes nothing audible yet.
     * service.scope, not a local one: this outlives the composable that triggered it.
     */
    private fun armAdvanceIntoRadioWatchdog() {
        advanceIntoRadioWatchdog?.cancel()
        val startingMediaId = player.currentMediaItem?.mediaId
        _isAdvancingIntoRadio.value = true
        advanceIntoRadioWatchdog = service.scope.launch {
            var waited = 0L
            while (isActive && waited < ADVANCE_INTO_RADIO_TIMEOUT_MS && player.currentMediaItem?.mediaId == startingMediaId) {
                delay(150)
                waited += 150
            }
            _isAdvancingIntoRadio.value = false
        }
    }

    var onRestartSong: (() -> Unit)? = null

    fun seekToPrevious() {
        try {
            if (iad1tya.echo.music.devicesync.RemotePlayback.previous()) return
            val castHandler = service.castConnectionHandler
            if (castHandler?.isCasting?.value == true) {
                castHandler.skipToPrevious()
                return
            }

            
            
            if (!player.playWhenReady) iad1tya.echo.music.devicesync.RemotePlayback.noteUserStart("previous")
            val songBeforeQueue = service.seekToSongBeforeQueue(restartsPastThreshold = true)
            if (!songBeforeQueue && (player.currentPosition > 3000 || !player.hasPreviousMediaItem())) {
                player.seekTo(0)
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                }
                player.playWhenReady = true
                onRestartSong?.invoke()
            } else {
                if (!songBeforeQueue) service.seekToPreviousSongManually() // row 1307
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                }
                player.playWhenReady = true
                onSkipPrevious?.invoke()
            }
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error in seekToPrevious")
        }
    }

    /**
     * Row 988: the «previous song» of the mini player, the swipes and the ambient screen (no 3 s restart, as before), through the
     * same door as [seekToPrevious] for the song from before a new queue; otherwise exactly `player.seekToPreviousMediaItem()`.
     */
    fun seekToPreviousMediaItem() {
        if (!service.seekToSongBeforeQueue(restartsPastThreshold = false)) service.seekToPreviousItemManually() // row 1307
    }

    override fun onPlaybackStateChanged(state: Int) {
        playbackState.value = state
        error.value = player.playerError
    }

    override fun onPlayWhenReadyChanged(
        newPlayWhenReady: Boolean,
        reason: Int,
    ) {
        playWhenReady.value = newPlayWhenReady
        updateCanSkipPreviousAndNext()
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        // During a crossfade swap we're briefly still attached to the OUTGOING (fading) player, whose
        // capped/repeat-off queue ends and fires a null-item transition. Never let that null blank the whole
        // player UI (artwork + controls are gated on non-null metadata). Keep the last metadata, falling back
        // to the live player's current item; only update when we actually have something.
        val newMeta = mediaItem?.metadata ?: player.currentMediaItem?.metadata
        // Suppress a NULL transition ONLY during an active crossfade swap (the outgoing fading player's capped
        // queue fires a spurious null-item transition we must ignore). OUTSIDE a crossfade a null is real and a
        // non-null is a genuine new track — always update, so the artwork never freezes on the previous cover.
        if (newMeta != null || !service.crossfadingNow) {
            mediaMetadata.value = newMeta
        }
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
        // Media3's combined metadata changed for the current item (async title/artwork resolution, or a new
        // item becoming current). Refresh our now-playing StateFlow from the item's tag so the cover — and
        // anything that reads the current song, e.g. add-to-playlist — never stays stuck on the previous track.
        // Only update when the tag is present (don't blank on a transient null).
        player.currentMediaItem?.metadata?.let { this.mediaMetadata.value = it }
    }

    override fun onTimelineChanged(
        timeline: Timeline,
        reason: Int,
    ) {
        queueWindows.value = player.getQueueWindows()
        queueTitle.value = service.queueTitle
        currentMediaItemIndex.value = player.currentMediaItemIndex
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onShuffleModeEnabledChanged(enabled: Boolean) {
        shuffleModeEnabled.value = enabled
        queueWindows.value = player.getQueueWindows()
        currentWindowIndex.value = player.getCurrentQueueIndex()
        updateCanSkipPreviousAndNext()
    }

    override fun onRepeatModeChanged(mode: Int) {
        repeatMode.value = mode
        updateCanSkipPreviousAndNext()
    }

    override fun onPlayerErrorChanged(playbackError: PlaybackException?) {
        if (playbackError != null) {
            reportException(playbackError)
        }
        error.value = playbackError
    }

    private fun updateCanSkipPreviousAndNext() {
        if (!player.currentTimeline.isEmpty && player.currentMediaItemIndex != androidx.media3.common.C.INDEX_UNSET && player.currentMediaItemIndex >= 0 && player.currentMediaItemIndex < player.currentTimeline.windowCount) {
            val window =
                player.currentTimeline.getWindow(player.currentMediaItemIndex, Timeline.Window())
            canSkipPrevious.value = player.isCommandAvailable(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) ||
                    !window.isLive ||
                    player.isCommandAvailable(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            canSkipNext.value = window.isLive &&
                    window.isDynamic ||
                    player.isCommandAvailable(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) ||
                    // Last item of a finite queue: Next must stay enabled so it can start/join radio.
                    (player.mediaItemCount > 0 && !player.hasNextMediaItem())
        } else {
            canSkipPrevious.value = false
            canSkipNext.value = false
        }
    }

    fun dispose() {
        try {
            lifecycle.removeObserver(this)
            attachedPlayer?.removeListener(this)
            attachedPlayer = null
            Timber.tag(TAG).d("PlayerConnection disposed successfully")
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Error during PlayerConnection disposal")
        }
    }

    override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
        Timber.tag(TAG).d("PlayerConnection lifecycle: STARTED")
    }

    override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
        Timber.tag(TAG).d("PlayerConnection lifecycle: STOPPED")
    }

    override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) {
        Timber.tag(TAG).d("PlayerConnection lifecycle: DESTROYED")
        dispose()
    }
}
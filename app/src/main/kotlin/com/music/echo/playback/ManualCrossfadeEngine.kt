package iad1tya.echo.music.playback

import android.media.AudioManager
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaSession
import iad1tya.echo.music.eq.audio.NormalizationGainAudioProcessor
import iad1tya.echo.music.eq.audio.TruePeakLimiterAudioProcessor
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjMixShape
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Row 1500 — owner, 2.0.76-beta2 (crossfade 6 s, «Transición DJ» on): «Siempre hay cortes cuando cambio de una canción a
 * otra … el objetivo es que cuando cambie la canción solo la cambie si ya tiene algo precargado, para que la transición se
 * cumpla como algo que nunca se acaba». The one-player DJ change (rows 1307/1360/1361) stops the song that plays, loads the
 * new one on the SAME player and fades it in: silence while it resolves and buffers. Here a manual change overlaps two
 * players with the natural crossfade's machinery instead:
 *
 *  1. a new player gets a copy of the queue, at the song and position that play now, NOT prepared (nothing loads);
 *  2. [performCrossfadeSwap] makes it the live player (session, notification, controls, the service's listener) and keeps
 *     the old one sounding as the outgoing player, held at its volume, unfiltered ([MusicService.manualCrossfadeHold]);
 *  3. the change itself ([action]: next, previous, a queue row, a new list) runs on the new player, so media3 reports it
 *     to the service as the manual song change it is (SEEK / PLAYLIST_CHANGED) and every manual bookkeeping
 *     (onMediaItemTransition: history, quick-skip learning, shuffle memory, START_STATE, video, the previous-song recall)
 *     runs once, as without the transition; the old song's own listen ends once, when its player is released;
 *  4. the new song loads (its own error recovery included: a refused link is refreshed, a dead song skipped) while the old
 *     one keeps playing; once the new one SOUNDS, the crossfade runs between them with the DJ filters, at the user's
 *     crossfade length. Row 1591: the old song plays on as long as the new one needs; a new song that fails undoes the change (row 1592).
 *
 * Rows 1501-1506: a list without its song at once loads behind the old song too (an empty one leaves it playing), the
 * DJ mix is planned once the new song sounds, so is the old song's fade length, a new song that never sounded fades in when
 * it does, «Anterior» right after a skip goes on with the song still playing, and «Transición suave» off no longer refuses it.
 * Anything else ([ManualDjTransition.overlapsPlayers] false, a short heap) keeps the one-player DJ change of row 1360.
 * Rule 7: one extra player per manual change, the same one a natural crossfade builds per song; the hold rides the
 * crossfade's own 40 ms loop, nothing else polls.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.tryManualCrossfade(newQueue: Boolean, action: () -> Unit): Boolean {
    if (_videoMode.value) return false // row 2286: a video keeps its one player
    val out = player
    val fromId = out.currentMediaItem?.mediaId ?: return false
    // Row 1506: «Transición suave» off no longer refuses it; its slider's length (default 6 s) is kept with the switch off.
    val overlap = ManualDjTransition.overlapsPlayers(
        audible = ManualFadeIn.audible(ready = out.playbackState == Player.STATE_READY, playWhenReady = out.playWhenReady),
        highPerformance = highPerformanceModeHint,
    )
    if (!overlap) {
        // Row 1571: why this manual change stays on one player (flags only).
        traceCrossfade(
            "manual-one-player",
            "audible=${if (out.playbackState == Player.STATE_READY && out.playWhenReady) 1 else 0} " +
                "hp=${if (highPerformanceModeHint) 1 else 0} online=${if (isNetworkConnected.value) 1 else 0} " +
                "offline=${if (PlaybackOfflineSession.isActive) 1 else 0} dj=${if (manualDjJob?.isActive == true) 1 else 0} " +
                "fade=${if (manualFadeInJob?.isActive == true) 1 else 0}",
            id = fromId,
        )
        return false
    }
    // Row 948: same heap backstop as prepareSecondaryPlayer; a second player is the one allocation this can avoid.
    val runtime = Runtime.getRuntime()
    val heapPercent = iad1tya.echo.music.utils.MemoryReport.percent(runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory())
    if (heapPercent >= iad1tya.echo.music.utils.MemoryReport.REARM_PERCENT) {
        traceCrossfade("manual-skip-heap", "heap=$heapPercent%", id = fromId)
        return false
    }

    // Row 1582: a fade still running on the old song (an earlier manual change's fade-in) stops where it is; the hold keeps
    // that volume and the crossfade fades from it. Unregistered first, so its `finally` gives no volume to the new player.
    manualDjPending = null
    val fadeCut = manualDjJob?.isActive == true || manualFadeInJob?.isActive == true
    // Review of row 1582: the level it had reached, so the old song climbs back to the user's level instead of jumping to it.
    val userLevel = if (playerVolumeInitialized && !isMuted.value) playerVolume.value * sleepFadeGain else 0f
    val rampFrom = if (fadeCut && userLevel > 0f) (out.volume / userLevel).coerceIn(0f, 1f) else 1f
    manualDjJob?.let { manualDjJob = null; it.cancel() }
    manualFadeInJob?.let { manualFadeInJob = null; it.cancel() }
    if (fadeCut) playerDjFilters[out]?.stop() // its filter goes dry; the crossfade sweeps from there

    // The natural crossfade armed for the old song's end is over: its jobs and its preloaded player go (as in playQueue).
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
    secondaryPlayer?.let {
        playerSilenceProcessors.remove(it)
        playerNormProcessors.remove(it)
        playerLimiterProcessors.remove(it)
        playerEqProcessors.remove(it)?.let { eq -> equalizerService.removeAudioProcessor(eq) }
        runCatching { it.stop() }
        runCatching { it.release() }
    }
    secondaryPlayer = null
    // At most two players: the speculative video pre-player goes, as when the natural crossfade prepares.
    teardownInstantVideoSwap("manual crossfade preparing")

    val incoming = buildManualIncomingPlayer(out)
    secondaryPlayer = incoming
    secondaryTimelineVersion = timelineVersion
    // Row 1505: the old song's level as it is now, given back to it if the change is undone.
    val hold = ManualHold(
        incoming = incoming,
        newQueue = newQueue,
        heldIndex = out.currentMediaItemIndex,
        gain = NormalizationGainAudioProcessor.gain,
        makeup = TruePeakLimiterAudioProcessor.loudnessMakeup,
        appliedGain = lastAppliedGain,
        appliedMakeup = lastAppliedMakeup,
        normalizedId = lastNormalizedId,
        outRampFrom = rampFrom,
    )
    manualHold = hold
    manualCrossfadeHold = true
    performCrossfadeSwap()
    manualCrossfadeHold = false
    // Row 1501: while a new list loads, the new player only holds a copy of the old queue, shown but never played.
    if (newQueue) incoming.addListener(manualCopyGuard(hold))
    val back = incoming.previousMediaItemIndex.takeIf { it != incoming.nextMediaItemIndex }
    runCatching { action() }.onFailure { Timber.tag(TAG).e(it, "Manual crossfade: song change failed") }
    if (!newQueue && player === incoming) djMixProEnter(incoming, fromId, wentBack = incoming.currentMediaItemIndex == back) // row 2371
    // A new list prepares itself (playQueue); a skip only moved the copy, which now loads the song it landed on.
    if (!newQueue && player === incoming && incoming.playbackState == Player.STATE_IDLE && incoming.mediaItemCount > 0) incoming.prepare()
    // Android Auto: the session (car, notification, lock screen) takes the new player only after the change ran on it (a skip
    // is loading by now, not idle = STATE_NONE in the car). Not when the change was already undone (the old player kept it), nor
    // while a new list still loads onto an idle copy: manualCopyGuard hands it over when the list lands.
    if (player === incoming && !manualQueueLoadHeld()) {
        try {
            (mediaSession as MediaSession).player = incoming
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Manual crossfade: failed to swap player in MediaSession")
        }
        refreshSessionPlayer() // owner 2026-12-21: the lyrics-line wrapper, when on
    }
    traceCrossfade(
        "manual-swap",
        "to=${iad1tya.echo.music.utils.LogRedaction.forLog(incoming.currentMediaItem?.mediaId)} newQueue=${if (newQueue) 1 else 0} " +
            "loading=${if (manualQueueLoadHeld()) 1 else 0} durMs=${manualCrossfadeMs.toLong()} xf=${if (crossfadeEnabled) 1 else 0} " +
            "dj=${if (crossfadeDjHint && !fidelityModeHint) 1 else 0}",
        id = fromId,
    )
    return true
}

/**
 * Row 1500: the incoming player of a manual change, built like [prepareSecondaryPlayer]'s (DJ filter from its first
 * sample, the queue with its shuffle order, repeat, the user's tempo, the chosen output) but at the song and position
 * that play now and NOT prepared: the change run on it right after the swap decides what it loads.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.buildManualIncomingPlayer(out: ExoPlayer): ExoPlayer {
    val sec = createExoPlayer(isSecondary = true)
    if (crossfadeDjHint && !fidelityModeHint) {
        djTape?.start() // row 2404
        playerDjFilters[sec]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
        playerDjFilters[sec]?.bassShelf(DjMixCurves.incomingBassShelfDb(0f)) // row 1471
        playerDjFilters[sec]?.voice(DjMixShape.VOICE_CUT_DB) // row 2343
    }
    val liveTimeline = out.currentTimeline
    val copyWindow = Timeline.Window()
    val items = ArrayList<MediaItem>(liveTimeline.windowCount)
    for (i in 0 until liveTimeline.windowCount) {
        items.add(liveTimeline.getWindow(i, copyWindow).mediaItem)
    }
    sec.setMediaItems(items, out.currentMediaItemIndex, out.currentPosition)
    sec.volume = 0f
    sec.repeatMode = out.repeatMode
    sec.shuffleModeEnabled = out.shuffleModeEnabled
    // The in-force shuffle order, as prepareSecondaryPlayer carries it (rows 90-102).
    if (out.shuffleModeEnabled && items.isNotEmpty()) {
        runCatching {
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
    sec.playbackParameters = djUserPlaybackParameters(out.playbackParameters) // row 1482: never a DJ stretch
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        preferredDeviceId?.let { id ->
            runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    .find { it.id == id }
                    ?.let { sec.setPreferredAudioDevice(it) }
            }
        }
    }
    // Set before the service listens to it: it plays as soon as the change below has loaded something.
    sec.playWhenReady = true
    return sec
}

/**
 * Rows 1501-1505: the manual change whose old song is held ([MusicService.manualHold]) until the new one sounds. [incoming]
 * is the new player; [newQueue] a list started from a screen; [copyReplaced] false while that player still holds only the
 * copy of the old queue (a list without its song at once is loading); the rest is the old song's level at the tap.
 */
internal class ManualHold(
    val incoming: ExoPlayer,
    val newQueue: Boolean,
    val heldIndex: Int,
    val gain: Float,
    val makeup: Float,
    val appliedGain: Float,
    val appliedMakeup: Float,
    val normalizedId: String?,
    /** Review of row 1582: share of the user's volume the old song had when a fade on it was stopped (1 = none was running). */
    val outRampFrom: Float = 1f,
) {
    var copyReplaced = false

    /** Row 1508: the new song sounds and the two are blending (until the crossfade job ends). */
    var blending = false

    /**
     * Row 2201 (review): false for a list from another device ([mixExternalQueueIn]): its adoption replaced the queue's context,
     * seeds and coverage, so [revertManualCrossfade] does not bring the old song back over it.
     */
    var undoable = true
}

/**
 * Row 1501: true while a new list without its song at once ([Queue.preloadItem] null) is loading behind the song that still
 * plays. The new player then holds only the copy of the old queue: a next / previous / queue row on it is not run (the
 * list is about to replace it, and a skip would log a song change that never sounds), and a prepare is undone.
 */
internal fun MusicService.manualQueueLoadHeld(): Boolean {
    val hold = manualHold ?: return false
    return hold.newQueue && !hold.copyReplaced && isCrossfading && player === hold.incoming &&
        initialLoadPendingGeneration == queueGeneration
}

/**
 * Row 1501: on the new player of a manual change to a new list. The list landing on it (or its single song first,
 * [Queue.preloadItem]) is a playlist change: from then on it is the list. Before that, the copy of the old queue is only
 * shown: a prepare from elsewhere (a play button, the notification, «Siguiente» on an idle player) would play the old
 * song a second time at volume 0 and release the hold onto it, so it is stopped again (it stays meant to play).
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.manualCopyGuard(hold: ManualHold): Player.Listener = object : Player.Listener {
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            hold.copyReplaced = true
            hold.incoming.removeListener(this)
            if (manualHold === hold && player === hold.incoming) djMixProEnter(hold.incoming, fadingPlayer?.currentMediaItem?.mediaId, wentBack = false) // row 2371
            handSessionTo(hold)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (hold.copyReplaced || manualHold !== hold || player !== hold.incoming) {
            hold.incoming.removeListener(this)
            handSessionTo(hold)
            return
        }
        if (playbackState != Player.STATE_IDLE && initialLoadPendingGeneration == queueGeneration) {
            runCatching { hold.incoming.stop() }
            traceCrossfade("manual-copy-stopped", "state=$playbackState")
        }
    }
}

/** Android Auto: the session takes the new player once its list landed (or the hold ended), never while it showed the idle copy. */
@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.handSessionTo(hold: ManualHold) {
    if (player !== hold.incoming) return
    val session = mediaSession as MediaSession
    if (session.player.sessionUnwrapped() === hold.incoming) return
    try {
        session.player = hold.incoming
    } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Manual crossfade: failed to swap player in MediaSession")
    }
    refreshSessionPlayer() // owner 2026-12-21: the lyrics-line wrapper, when on
}

/**
 * Row 1501: the list a manual change started loaded nothing (empty, every song filtered, an error; [MusicService.playQueue]
 * leaves the player untouched then, as it always did). The song that was playing goes on, without a cut.
 */
internal fun MusicService.manualCrossfadeQueueSettled(generation: Int) {
    val hold = manualHold ?: return
    if (!hold.newQueue || hold.copyReplaced || hold.blending || queueGeneration != generation) return
    revertManualCrossfade("queue-empty")
}

/**
 * Row 1505 — every «Anterior» door ([MusicService.seekToSongBeforeQueue]) while a manual change waits for its new song
 * (row 1508: or blends with it):
 *  - a new list still loading: nothing runs (the list is about to land; «Anterior» on it then goes back as row 988 says);
 *  - a skip whose previous song is the one still playing: the change is undone and that song goes on where it is;
 *  - anything else: false, «Anterior» runs on the new player as always.
 */
internal fun MusicService.previousDuringManualHold(restartsPastThreshold: Boolean): Boolean {
    val hold = manualHold ?: return false
    val back = fadingPlayer ?: return false
    if (!isCrossfading || player !== hold.incoming) return false
    if (manualQueueLoadHeld()) {
        traceCrossfade("manual-prev-held", "loading=1", id = back.currentMediaItem?.mediaId ?: "?")
        return true
    }
    val copy = hold.incoming
    val prev = copy.previousMediaItemIndex
    // A «previous» that restarts a song past its threshold restarts the new one, as always (it may already sound, row 1508).
    if (restartsPastThreshold && djMixHeardMs(copy) > copy.maxSeekToPreviousPosition) return false
    val previousIsPlaying = prev != C.INDEX_UNSET && prev < copy.mediaItemCount &&
        copy.getMediaItemAt(prev).mediaId == back.currentMediaItem?.mediaId
    if (!ManualDjTransition.previousRevertsHeldSkip(newQueue = hold.newQueue, previousIsPlaying = previousIsPlaying)) return false
    // Row 1508: also while they blend (the new one already sounds): «Anterior» on the new player would play the old song
    // a second time from its start, on top of itself. Not once the old one reached its end (nothing to go back to there).
    val parked = ManualDjTransition.outgoingParkedAtEnd(back.playWhenReady, back.currentPosition, back.duration.takeIf { it != C.TIME_UNSET })
    if (!ManualDjTransition.undoableOutgoing(parkedAtEnd = parked)) return false
    return revertManualCrossfade(if (hold.blending) "previous-blend" else "previous")
}

/**
 * Row 1592 (owner: the song that plays never stops or goes silent because the new one cannot load): when the new song of a
 * manual change fails for good while the old one still plays, the change is undone and the old song goes on.
 */
internal fun MusicService.revertsHeldManualChangeOnFailure(): Boolean {
    val hold = manualHold ?: return false
    // Review: only while the old song is still held (it plays as it was); once they blend, the old one is fading out.
    if (hold.incoming !== player || hold.blending) return false
    return revertManualCrossfade("incoming-failed")
}

/**
 * Rows 1501/1505: undoes a held manual change. The old player, still playing as it was (held, unfiltered, at its volume),
 * is the live one again (session, notification, controls, the service's listener, its level); the new one, which never
 * sounded, becomes the outgoing player and the crossfade job's own ending releases it. Nothing is heard to change.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.revertManualCrossfade(why: String): Boolean {
    val hold = manualHold ?: return false
    if (!hold.undoable) return false // row 2201
    val back = fadingPlayer ?: return false
    val copy = hold.incoming
    if (!isCrossfading || player !== copy || back === copy) return false
    if (back.playbackState == Player.STATE_IDLE || back.playbackState == Player.STATE_ENDED) return false
    manualHold = null
    val job = crossfadeJob
    // Row 1514: queue edits made on the new player meanwhile (add, remove, move) are carried over, when the old song is
    // still in that queue; read before the swap back.
    val carry = if (hold.newQueue) null else {
        val ids = (0 until copy.mediaItemCount).map { copy.getMediaItemAt(it).mediaId }
        val backIds = (0 until back.mediaItemCount).map { back.getMediaItemAt(it).mediaId }
        val at = ManualDjTransition.carriedIndex(ids, back.currentMediaItem?.mediaId, hold.heldIndex)
        if (ids == backIds || at < 0) null else Triple((0 until copy.mediaItemCount).map { copy.getMediaItemAt(it) }, at, manualPlayOrder(copy))
    }
    copy.volume = 0f
    copy.removeListener(this)
    player = back
    _playerFlow.value = back
    currentEqProcessor = playerEqProcessors[back]
    fadingPlayer = copy
    runCatching {
        back.pauseAtEndOfMediaItems = false
        back.repeatMode = copy.repeatMode
    }
    back.addListener(this)
    try {
        (mediaSession as MediaSession).player = back
    } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Manual crossfade: failed to give the session back to the old player")
    }
    refreshSessionPlayer() // owner 2026-12-21: the lyrics-line wrapper, when on
    currentPlayingMediaId = back.currentMediaItem?.mediaId
    // Row 1902 (fresh review): undone without a song change, so the learners go back to the old song and the new one, never heard,
    // teaches nothing (read as a change of list, nothing learned). Undone by «Anterior», the old song's early skip is forgiven:
    // coming back to it is no rejection of its artist.
    back.currentMediaItem?.let { item ->
        exactStyleOnTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        learnListening(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED, allowed = false, appMovedOn = true)
    }
    if (why.startsWith("previous") || why == "song-before-queue") {
        val artist = back.currentMetadata?.artists?.firstOrNull()?.name
        exactStyle.quickSkips.forgive(artist)
        val key = iad1tya.echo.music.reco.ArtistStyleMemory.key(artist)
        scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { iad1tya.echo.music.reco.ContinuationSkipMemory.forgive(this@revertManualCrossfade, key) } }
    }
    back.currentMetadata?.let { currentMediaMetadata.value = it }
    _crossfadeOutgoingMetadata.value = null
    NormalizationGainAudioProcessor.gain = hold.gain
    TruePeakLimiterAudioProcessor.loudnessMakeup = hold.makeup
    lastAppliedGain = hold.appliedGain
    lastAppliedMakeup = hold.appliedMakeup
    lastNormalizedId = hold.normalizedId
    syncAudioEffectSessions() // row 723
    carry?.let { (items, at, order) ->
        runCatching {
            val cur = back.currentMediaItemIndex
            if (cur + 1 < back.mediaItemCount) back.removeMediaItems(cur + 1, back.mediaItemCount)
            if (cur > 0) back.removeMediaItems(0, cur)
            if (at + 1 < items.size) back.addMediaItems(1, items.subList(at + 1, items.size))
            if (at > 0) back.addMediaItems(0, items.subList(0, at))
            // Row 1517: the guarded call (`player` is [back] again here), so the carried order is not re-drawn at the next
            // song as if the timeline change were the user's.
            if (order != null && back.shuffleModeEnabled && order.size == back.mediaItemCount && player === back) {
                setCarriedShuffleOrder(order)
            }
        }.onFailure { Timber.tag(TAG).e(it, "Manual crossfade: queue edits not carried over") }
    }
    djMixComeBack(back) // rows 2396, 2397
    traceCrossfade("manual-revert", "why=$why edits=${if (carry != null) 1 else 0}", id = back.currentMediaItem?.mediaId ?: "?")
    job?.cancel()
    scope.launch {
        job?.join()
        if (player === back && !isCrossfading) {
            runCatching { setupLoudnessEnhancer() }
            runCatching { scheduleCrossfade() } // the job's own re-arm does not run on a cancel
        }
    }
    return true
}

/**
 * Row 1503: the new song of a manual change never sounded during the crossfade (the old one faded out after the 30 s cap):
 * it stays at volume 0 and fades in ([fadeInOnManualChange]) the first time it plays, never at full volume at once.
 */
internal fun MusicService.fadeInManualIncomingWhenItSounds(p: ExoPlayer) {
    p.volume = 0f
    traceCrossfade("manual-late", "waitIn=1", id = p.currentMediaItem?.mediaId ?: "?")
    p.addListener(object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) return
            p.removeListener(this)
            if (player !== p || isCrossfading || manualDjJob?.isActive == true) return
            fadeInOnManualChange()
            if (manualFadeInJob?.isActive != true) {
                // No fade could run (volume not read yet, muted): the user's volume, as every other path leaves it.
                p.volume = sleepFadeGain * when {
                    !playerVolumeInitialized -> 1f
                    isMuted.value -> 0f
                    else -> playerVolume.value
                }
            }
        }
    })
}

/** Row 1514: [p]'s play order (shuffle-aware), every index once, or null when it cannot be read whole. */
private fun manualPlayOrder(p: ExoPlayer): IntArray? = runCatching {
    val timeline = p.currentTimeline
    val order = IntArray(timeline.windowCount)
    var oi = 0
    var w = timeline.getFirstWindowIndex(p.shuffleModeEnabled)
    while (w != C.INDEX_UNSET && oi < order.size) {
        order[oi++] = w
        w = timeline.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
    }
    order.takeIf { oi == it.size }
}.getOrNull()

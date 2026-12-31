package iad1tya.echo.music.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import iad1tya.echo.music.playback.queues.Queue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Row 1307 — «Transición DJ» on every manual change to another song ([ManualDjTransition] has the why and the timing).
 *
 * One door for every place that changes the song by hand: the app's buttons and swipes ([PlayerConnection]), the queue
 * rows, the home-screen widget, the notification / headset / Android Auto ([MediaLibrarySessionCallback], refused there
 * and run here, like row 988), a device that controls this one, and a new list started from a screen (row 1361). Single
 * player, main thread, ~2.5 s of 25 ms steps per change (plus a bounded 40 ms poll while it loads) and nothing in
 * between (rule 7).
 *
 *  - The skip runs at the END of the fade-out. A newer manual change during the fade-out runs the pending one at once
 *    and then its own, so the order and the count of skips are the user's; the fade-in covers the song it lands on.
 *  - A newer DJ transition during the fade-in replaces it, starting from the volume it had reached.
 *  - The volume always goes back to the user's level ([ManualFadeIn.finalVolume], rows 264/314) unless a newer
 *    transition owns it, and the filter always goes back to dry, unless a crossfade took over both.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.tryManualDjChange(
    changesSong: () -> Boolean,
    newQueue: Boolean = false,
    landed: () -> Boolean = { true },
    requested: Boolean = false,
    action: () -> Unit,
): Boolean {
    if (commitPendingManualChange()) return false
    // Row 1501: a new list is loading behind the song that still plays; a skip on the copy it replaces is not run.
    if (!newQueue && manualQueueLoadHeld()) return true
    val p = player
    val allowed = ManualDjTransition.shouldTransition(
        changesSong = changesSong(),
        djOn = crossfadeDjHint || requested,
        fidelity = fidelityModeHint,
        video = _videoMode.value && !requested,
        casting = castConnectionHandler?.isCasting?.value == true,
        listenTogether = inListenRoom,
        remote = iad1tya.echo.music.devicesync.RemotePlayback.active,
        crossfading = isCrossfading,
        worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),
    )
    if (!allowed) {
        // Row 1593 (owner's log: a song tapped while the last mix still ran came in at 82 % with no mix): a change
        // during a running blend ends that crossfade first (its own cleanup), then gets its DJ mix. A change while
        // a manual change still loads its song is not this: it loads on the new player and the old song keeps playing.
        val running = crossfadeJob
        val hold = manualHold
        if (isCrossfading && running?.isActive == true && (hold == null || hold.blending) && player.isPlaying &&
            ManualDjTransition.shouldTransition(
                changesSong = changesSong(),
                djOn = crossfadeDjHint,
                fidelity = fidelityModeHint,
                video = _videoMode.value,
                casting = castConnectionHandler?.isCasting?.value == true,
                listenTogether = inListenRoom,
                remote = iad1tya.echo.music.devicesync.RemotePlayback.active,
                crossfading = false,
                worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),
            )
        ) {
            traceCrossfade("manual-ends-mix", "held=${if (hold == null) 0 else 1}")
            crossfadeHurry = true // the blend finishes in ~320 ms (review of row 1593: never a cut)
            scope.launch {
                running.join()
                manualSongChange(changesSong, newQueue, landed, action)
            }
            return true
        }
        return false
    }

    val filter = playerDjFilters[p].takeIf { crossfadeDjHint } // row 2286: a requested list also fades with «Transición DJ» off, unfiltered
    val fromId = p.currentMediaItem?.mediaId
    val startVolume = p.volume
    // Row 1360: a paused or loading song has nothing to fade out: the change runs now and only the fade-in plays.
    val fadesOut = ManualDjTransition.fadesOut(
        audible = ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady),
    )
    // Row 1500: a song that sounds keeps sounding while the new one loads on a second player, then they crossfade.
    if (fadesOut && tryManualCrossfade(newQueue = newQueue, action = action)) return true
    manualDjJob?.cancel()
    if (fadesOut) {
        manualDjPending = action
    } else {
        p.volume = 0f // nothing sounds now; the fade-in below brings the new song up from silence
        runManualChange(action)
    }
    lateinit var self: Job
    self = scope.launch {
        try {
            // Fade-out with the low-pass closing; ends early if a newer change already ran this one. Row 1360: the volume
            // holds while the AudioTrack buffer plays out what was filtered before, then fades (ManualDjTransition).
            var out = 0L
            while (isActive && manualDjPending === action && player === p && !isCrossfading && out < ManualDjTransition.OUT_TOTAL_MS) {
                out += ManualDjTransition.STEP_MS
                p.volume = startVolume * ManualDjTransition.fadeOutGain(out)
                filter?.sweep(
                    CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS,
                    CrossfadeDjSweep.lowPassCutoffHz(ManualDjTransition.lowPassProgress(out)),
                )
                delay(ManualDjTransition.STEP_MS)
            }
            var sweepIn = true
            if (manualDjPending === action) {
                manualDjPending = null
                if (!isActive) return@launch
                if (ManualDjTransition.runsPendingChange(
                        samePlayer = player === p,
                        sameSong = p.currentMediaItem?.mediaId == fromId,
                        newQueue = newQueue,
                    )
                ) {
                    runManualChange(action)
                } else {
                    // Another door already changed the song: no skip on top of it, and its start is not swept.
                    sweepIn = false
                    if (!isCrossfading) filter?.stop() // row 1342: a crossfade's filter is the crossfade's
                }
            }
            if (!isActive || isCrossfading || player !== p) return@launch
            // Row 1361: a new list from a screen loads first (the old song stays silent meanwhile), within the same cap.
            var waited = 0L
            while (isActive && player === p && !isCrossfading && ManualDjTransition.keepsWaitingForQueue(waitedMs = waited, landed = landed())) {
                delay(ManualFadeIn.WAIT_POLL_MS)
                waited += ManualFadeIn.WAIT_POLL_MS
            }
            if (!isActive || isCrossfading || player !== p) return@launch
            // Fade-in with the high-pass opening, once the new song really sounds. Row 1340: silent until then, however long
            // it takes to load (bounded), so a song that was not buffered never comes in at full volume.
            if (!ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady)) p.volume = 0f
            while (isActive && player === p && !isCrossfading && ManualDjTransition.keepsWaitingForSong(
                    waitedMs = waited,
                    audible = ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady),
                )
            ) {
                delay(ManualFadeIn.WAIT_POLL_MS)
                waited += ManualFadeIn.WAIT_POLL_MS
            }
            if (!ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady)) return@launch
            var into = 0L
            var stalled = 0L // row 1570: its own cap, so a song that took long to start still gets one
            while (isActive && player === p && !isCrossfading && into < ManualDjTransition.FADE_IN_MS) {
                // Row 1570: the new song stopped sounding mid fade-in (a refused link is being replaced): back to silence and
                // wait again, within the same cap, so it never comes back at full volume at once.
                if (!ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady)) {
                    p.volume = 0f
                    into = 0L
                    if (!ManualDjTransition.keepsWaitingForSong(waitedMs = stalled, audible = false)) return@launch
                    delay(ManualFadeIn.WAIT_POLL_MS)
                    stalled += ManualFadeIn.WAIT_POLL_MS
                    continue
                }
                into += ManualDjTransition.STEP_MS
                val target = if (isMuted.value) 0f else playerVolume.value
                p.volume = target * ManualDjTransition.fadeInGain(into) * sleepFadeGain
                if (sweepIn) {
                    filter?.sweep(
                        CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS,
                        CrossfadeDjSweep.highPassCutoffHz(ManualDjTransition.highPassProgress(into)),
                    )
                }
                delay(ManualDjTransition.STEP_MS)
            }
        } finally {
            if (manualDjPending === action) manualDjPending = null
            runCatching {
                val current = manualDjJob === self
                if (current && !isCrossfading) filter?.stop()
                if (playerVolumeInitialized && player === p) {
                    ManualFadeIn.finalVolume(
                        isCurrentJob = current && manualFadeInJob === self,
                        muted = isMuted.value,
                        userVolume = playerVolume.value,
                    )?.let { p.volume = it * sleepFadeGain }
                }
                // Row 1451: how each manual DJ change ended (the volume it left, and whether the new song was sounding).
                timber.log.Timber.tag(TAG).i(
                    "MANUAL_DJ end id=%s vol=%d current=%b audible=%b samePlayer=%b",
                    iad1tya.echo.music.utils.LogRedaction.forLog(p.currentMediaItem?.mediaId),
                    (p.volume * 100).toInt(),
                    current,
                    ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady),
                    player === p,
                )
            }
        }
    }
    manualDjJob = self
    // Registered as the manual fade so the sleep timer leaves the volume to it and a plain fade-in never fights it.
    manualFadeInJob?.cancel()
    manualFadeInJob = self
    return true
}

/** [tryManualDjChange], or the change right away as before. */
internal fun MusicService.manualSongChange(
    changesSong: () -> Boolean,
    newQueue: Boolean = false,
    landed: () -> Boolean = { true },
    action: () -> Unit,
) {
    if (!tryManualDjChange(changesSong, newQueue, landed, action = action)) action()
}

/**
 * Row 1361: a new list started from a screen (Search, Home, a list, an album…) while a song plays gets the same DJ
 * transition: the song that sounds darkens and fades out, then the list starts ([MusicService.playQueue], unchanged), and
 * its first song fades in with the high-pass once it sounds. A list without a song to show at once ([Queue.preloadItem]
 * null) is loaded first, with the old song silent, until its load ends (`initialLoadPendingGeneration`).
 * Rows 1500/1501: while the song sounds, any list (with its song at once or not) overlaps two players instead: the old
 * song keeps playing while the list loads on the new player (ManualCrossfadeEngine.kt); the above is what is left for a
 * song that does not sound (paused, loading) or a change that cannot overlap.
 */
internal fun MusicService.playQueueManually(queue: Queue, playWhenReady: Boolean = true) {
    var generation = Int.MIN_VALUE
    // Row 1375: a pause pressed during the fade-out is kept; the list loads paused instead of starting anyway.
    val playingAtTap = player.playWhenReady
    manualSongChange(
        changesSong = { player.mediaItemCount > 0 },
        newQueue = true,
        landed = { queue.preloadItem != null || initialLoadPendingGeneration != generation },
    ) {
        playQueue(queue, playWhenReady = playWhenReady && !(playingAtTap && !player.playWhenReady))
        generation = queueGeneration
    }
}

/**
 * Row 2200 (owner 2026-12-23: «cuando esté la transición DJ nada la tiene que pausar hasta que haga la transición de lo que
 * viene, incluso en pedir música»): true when a new list started now would come in with the DJ transition ([playQueueManually]
 * mixes it over the song that sounds). A screen that waits for its list (Pedir música while it searches) then leaves the song
 * playing instead of pausing it. A running blend does not count against it (row 1593 ends it before the change).
 */
internal fun MusicService.newListMixesIn(): Boolean = ManualDjTransition.shouldTransition(
    changesSong = player.mediaItemCount > 0,
    djOn = crossfadeDjHint,
    fidelity = fidelityModeHint,
    video = _videoMode.value,
    casting = castConnectionHandler?.isCasting?.value == true,
    listenTogether = inListenRoom,
    remote = iad1tya.echo.music.devicesync.RemotePlayback.active,
    crossfading = false,
    worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),
)

/**
 * Row 2286 (owner 2026-12-26, on the TV: «cuando pido música en android tv hay cortes feos», and he chose «Sigue sonando y se
 * mezcla»): true when a list from «Pedir música» comes in over what sounds ([playRequestedList]), «Transición DJ» on or off.
 */
internal fun MusicService.requestedListMixesIn(): Boolean = ManualDjTransition.shouldTransition(
    changesSong = player.mediaItemCount > 0,
    djOn = true,
    fidelity = fidelityModeHint,
    video = false,
    casting = castConnectionHandler?.isCasting?.value == true,
    listenTogether = inListenRoom,
    remote = iad1tya.echo.music.devicesync.RemotePlayback.active,
    crossfading = false,
    worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),
)

/**
 * Row 2286: [playQueueManually] for a list asked for in the TV's «Pedir música». With «Transición DJ» off the song that sounds still
 * plays until the new one does and the two cross-fade, without the DJ filters. Over a video, or with «Alto rendimiento», the
 * change stays on one player: a fade-out, the load, a fade-in.
 */
internal fun MusicService.playRequestedList(queue: Queue, playWhenReady: Boolean = true) {
    if (crossfadeDjHint && !_videoMode.value) return playQueueManually(queue, playWhenReady)
    val running = crossfadeJob
    val hold = manualHold
    if (isCrossfading && running?.isActive == true && (hold == null || hold.blending) && player.isPlaying && requestedListMixesIn()) {
        crossfadeHurry = true // row 1593: the blend under way ends first, in ~320 ms
        scope.launch {
            running.join()
            playRequestedList(queue, playWhenReady && player.playWhenReady) // row 1375: paused meanwhile, it loads paused
        }
        return
    }
    // A video still getting in step (row 2284) must not take over in the middle of the fade-out: it would keep its level.
    if (_videoMode.value) teardownInstantVideoSwap("requested list")
    var generation = Int.MIN_VALUE
    val playingAtTap = player.playWhenReady
    val start = {
        playQueue(queue, playWhenReady = playWhenReady && !(playingAtTap && !player.playWhenReady)) // row 1375
        generation = queueGeneration
    }
    val mixed = tryManualDjChange(
        changesSong = { player.mediaItemCount > 0 },
        newQueue = true,
        landed = { queue.preloadItem != null || initialLoadPendingGeneration != generation },
        action = start,
        requested = true,
    )
    if (!mixed) start()
}

/**
 * Row 2201 (owner 2026-12-23, «cuando esté la transición DJ nada la tiene que pausar … incluso en pedir música»): a list picked or
 * asked for by voice on another device (Assistant, Android Auto, a watch: `onSetMediaItems`) while a song sounds with «Transición
 * DJ» on comes in with the mix, as a list started in the app does ([playQueueManually]), instead of media3 replacing the queue at
 * once. [adopt] (`adoptExternalQueue`, which calls adoptDirectQueue) runs right before the items are set, inside the change, on the
 * player that takes them; then the same set, prepare and play media3 would do. False, with nothing done, when the song does not
 * sound or the transition does not apply: the caller adopts and media3 sets the list as before.
 */
internal fun MusicService.mixExternalQueueIn(items: List<MediaItem>, startIndex: Int, startPositionMs: Long, adopt: () -> Unit): Boolean {
    if (!newListMixesIn() || !ManualFadeIn.audible(ready = player.playbackState == Player.STATE_READY, playWhenReady = player.playWhenReady)) {
        return false
    }
    traceCrossfade("external-mix", "n=${items.size}")
    manualSongChange(changesSong = { player.mediaItemCount > 0 }, newQueue = true) {
        adopt()
        val p = player
        // Row 1375 (review): a pause pressed during the fade-out is kept; the list then loads paused.
        val pausedMeanwhile = !p.playWhenReady
        if (startIndex == C.INDEX_UNSET) p.setMediaItems(items, true) else p.setMediaItems(items, startIndex, startPositionMs)
        if (p.playbackState == Player.STATE_IDLE) p.prepare() else if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
        if (!pausedMeanwhile) p.play()
        // Review: the adoption above cannot be undone, so the old song is never brought back over this list (row 1592's undo).
        manualHold?.takeIf { it.incoming === p }?.undoable = false
    }
    return true
}

/** Next song (`player.seekToNext()`), with the DJ transition when there is a next song. */
internal fun MusicService.seekToNextSongManually() =
    manualSongChange({ player.hasNextMediaItem() }) { player.seekToNext() }

/** `player.seekToPrevious()`, its threshold counted from where «DJ Pro» let the song in (row 2371). */
private fun MusicService.seekToPreviousOrRestart() {
    if (player.hasPreviousMediaItem() && djMixHeardMs() <= player.maxSeekToPreviousPosition) player.seekToPreviousMediaItem() else player.seekToPrevious()
}

/** `player.seekToPrevious()`: a transition only when it goes to the previous song, not when it restarts this one. */
internal fun MusicService.seekToPreviousSongManually() =
    manualSongChange({ player.hasPreviousMediaItem() && djMixHeardMs() <= player.maxSeekToPreviousPosition }) {
        seekToPreviousOrRestart()
    }

/** `player.seekToPreviousMediaItem()`, with the DJ transition when there is one. */
internal fun MusicService.seekToPreviousItemManually() =
    manualSongChange({ player.hasPreviousMediaItem() }) { player.seekToPreviousMediaItem() }

/**
 * A queue row: `player.seekToDefaultPosition(index)`, with the DJ transition when it is another song. Row 1343: the row
 * is the queue entry tapped, not its position: the skip runs after the fade-out, so it finds that entry again (by its
 * window uid) and does nothing if it left the queue meanwhile.
 */
internal fun MusicService.seekToItemManually(index: Int) {
    val window = Timeline.Window()
    val tappedOn = player
    val tapped = player.currentTimeline.takeIf { index in 0 until it.windowCount }?.getWindow(index, window)?.uid
    manualSongChange({ index != player.currentMediaItemIndex && index in 0 until player.mediaItemCount }) {
        val timeline = player.currentTimeline
        val target = (0 until timeline.windowCount).firstOrNull { tapped != null && timeline.getWindow(it, window).uid == tapped }
            // Row 1500: the manual crossfade's new player holds a copy of this queue made at the tap (same order, other uids).
            // Row 1515: only that copy (a natural swap's player may hold another order, so its raw index is another song).
            ?: index.takeIf { player !== tappedOn && isCrossfading && player === manualHold?.incoming && it in 0 until timeline.windowCount }
        if (target != null) player.seekToDefaultPosition(target)
    }
}

/**
 * Notification, headset, Bluetooth, Android Auto, watches: true when this took the next/previous command (the caller
 * refuses it to media3 so it does not seek twice, as row 988 does). The restart of `COMMAND_SEEK_TO_PREVIOUS` past the
 * threshold stays media3's.
 */
internal fun MusicService.tryExternalManualDjChange(playerCommand: Int): Boolean = when (playerCommand) {
    Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ->
        tryManualDjChange({ player.hasNextMediaItem() }) { player.seekToNext() }
    Player.COMMAND_SEEK_TO_PREVIOUS ->
        tryManualDjChange({ player.hasPreviousMediaItem() && djMixHeardMs() <= player.maxSeekToPreviousPosition }) {
            seekToPreviousOrRestart()
        }
    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
        tryManualDjChange({ player.hasPreviousMediaItem() }) { player.seekToPreviousMediaItem() }
    else -> false
}

/**
 * A skip still in its fade-out runs NOW (a newer manual change arrived): the new song starts filtered from its first
 * sample (the filter keeps its setting across the seek's flush), and the running job goes on to its fade-in.
 * Row 1341: also called before a door decides by the current song (is there a next one, restart or previous, the song
 * from before the queue), so a quick next → previous or next → next decides as if the first skip had already run.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.commitPendingManualChange(): Boolean {
    val pending = manualDjPending ?: return false
    manualDjPending = null
    runManualChange(pending)
    return true
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.runManualChange(action: () -> Unit) {
    if (crossfadeDjHint) playerDjFilters[player]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
    runCatching { action() }.onFailure { timber.log.Timber.tag(TAG).e(it, "Manual DJ transition: song change failed") }
}

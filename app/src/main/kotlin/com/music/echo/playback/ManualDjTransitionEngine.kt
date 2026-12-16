package iad1tya.echo.music.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Row 1306 — «Transición DJ» on every manual change to another song ([ManualDjTransition] has the why and the timing).
 *
 * One door for every place that changes the song by hand: the app's buttons and swipes ([PlayerConnection]), the queue
 * rows, the home-screen widget, the notification / headset / Android Auto ([MediaLibrarySessionCallback], refused there
 * and run here, like row 988), and a device that controls this one. Single player, main thread, ~1 s of 25 ms steps
 * per skip and nothing in between (rule 7).
 *
 *  - The skip runs at the END of the fade-out. A newer manual change during the fade-out runs the pending one at once
 *    and then its own, so the order and the count of skips are the user's; the fade-in covers the song it lands on.
 *  - A newer DJ transition during the fade-in replaces it, starting from the volume it had reached.
 *  - The volume always goes back to the user's level ([ManualFadeIn.finalVolume], rows 264/314) unless a newer
 *    transition owns it, and the filter always goes back to dry, unless a crossfade took over both.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.tryManualDjChange(changesSong: () -> Boolean, action: () -> Unit): Boolean {
    if (commitPendingManualChange()) return false
    val p = player
    val allowed = ManualDjTransition.shouldTransition(
        changesSong = changesSong(),
        crossfadeOn = crossfadeEnabled && !highPerformanceModeHint,
        djOn = crossfadeDjHint,
        fidelity = fidelityModeHint,
        video = _videoMode.value,
        casting = castConnectionHandler?.isCasting?.value == true,
        listenTogether = inListenRoom,
        remote = iad1tya.echo.music.devicesync.RemotePlayback.active,
        crossfading = isCrossfading,
        audible = ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady),
        worthFading = playerVolumeInitialized && ManualFadeIn.worthFading(isMuted.value, playerVolume.value),
    )
    if (!allowed) return false

    val filter = playerDjFilters[p]
    val fromId = p.currentMediaItem?.mediaId
    val startVolume = p.volume
    manualDjPending = action
    manualDjJob?.cancel()
    lateinit var self: Job
    self = scope.launch {
        try {
            // Fade-out with the low-pass closing; ends early if a newer change already ran this one.
            var out = 0L
            while (isActive && manualDjPending === action && player === p && !isCrossfading && out < ManualDjTransition.FADE_OUT_MS) {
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
                if (ManualDjTransition.runsPendingChange(samePlayer = player === p, sameSong = p.currentMediaItem?.mediaId == fromId)) {
                    runManualChange(action)
                } else {
                    // Another door already changed the song: no skip on top of it, and its start is not swept.
                    sweepIn = false
                    filter?.stop()
                }
            }
            if (!isActive || isCrossfading || player !== p) return@launch
            // Fade-in with the high-pass opening, once the new song really sounds (same bounded wait as ManualFadeIn).
            var waited = 0L
            while (isActive && ManualFadeIn.shouldKeepWaiting(
                    waitedMs = waited,
                    audible = ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady),
                )
            ) {
                delay(ManualFadeIn.WAIT_POLL_MS)
                waited += ManualFadeIn.WAIT_POLL_MS
            }
            if (!ManualFadeIn.audible(ready = p.playbackState == Player.STATE_READY, playWhenReady = p.playWhenReady)) return@launch
            var into = 0L
            while (isActive && player === p && !isCrossfading && into < ManualDjTransition.FADE_IN_MS) {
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
internal fun MusicService.manualSongChange(changesSong: () -> Boolean, action: () -> Unit) {
    if (!tryManualDjChange(changesSong, action)) action()
}

/** Next song (`player.seekToNext()`), with the DJ transition when there is a next song. */
internal fun MusicService.seekToNextSongManually() =
    manualSongChange({ player.hasNextMediaItem() }) { player.seekToNext() }

/** `player.seekToPrevious()`: a transition only when it goes to the previous song, not when it restarts this one. */
internal fun MusicService.seekToPreviousSongManually() =
    manualSongChange({ player.hasPreviousMediaItem() && player.currentPosition <= player.maxSeekToPreviousPosition }) {
        player.seekToPrevious()
    }

/** `player.seekToPreviousMediaItem()`, with the DJ transition when there is one. */
internal fun MusicService.seekToPreviousItemManually() =
    manualSongChange({ player.hasPreviousMediaItem() }) { player.seekToPreviousMediaItem() }

/** A queue row: `player.seekToDefaultPosition(index)`, with the DJ transition when it is another song. */
internal fun MusicService.seekToItemManually(index: Int) =
    manualSongChange({ index != player.currentMediaItemIndex && index in 0 until player.mediaItemCount }) {
        player.seekToDefaultPosition(index)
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
        tryManualDjChange({ player.hasPreviousMediaItem() && player.currentPosition <= player.maxSeekToPreviousPosition }) {
            player.seekToPrevious()
        }
    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM ->
        tryManualDjChange({ player.hasPreviousMediaItem() }) { player.seekToPreviousMediaItem() }
    else -> false
}

/**
 * A skip still in its fade-out runs NOW (a newer manual change arrived): the new song starts filtered from its first
 * sample (the filter keeps its setting across the seek's flush), and the running job goes on to its fade-in.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.commitPendingManualChange(): Boolean {
    val pending = manualDjPending ?: return false
    manualDjPending = null
    runManualChange(pending)
    return true
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun MusicService.runManualChange(action: () -> Unit) {
    playerDjFilters[player]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
    runCatching { action() }.onFailure { timber.log.Timber.tag(TAG).e(it, "Manual DJ transition: song change failed") }
}

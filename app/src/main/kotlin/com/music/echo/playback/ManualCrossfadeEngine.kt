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
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import iad1tya.echo.music.playback.audio.DjMixCurves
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
 *     crossfade length. Nothing sounds silent unless the new song cannot start within [ManualDjTransition.MAX_LOAD_WAIT_MS].
 *
 * Anything else ([ManualDjTransition.overlapsPlayers] false, a short heap) keeps the one-player DJ change of row 1360.
 * Rule 7: one extra player per manual change, the same one a natural crossfade builds per song; the hold rides the
 * crossfade's own 40 ms loop, nothing else polls.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MusicService.tryManualCrossfade(newQueue: Boolean, songAtOnce: Boolean, action: () -> Unit): Boolean {
    val out = player
    val fromId = out.currentMediaItem?.mediaId ?: return false
    val overlap = ManualDjTransition.overlapsPlayers(
        audible = ManualFadeIn.audible(ready = out.playbackState == Player.STATE_READY, playWhenReady = out.playWhenReady),
        crossfadeOn = crossfadeEnabled,
        highPerformance = highPerformanceModeHint,
        online = isNetworkConnected.value && !PlaybackOfflineSession.isActive,
        manualFadeRunning = manualDjJob?.isActive == true || manualFadeInJob?.isActive == true,
        songAtOnce = songAtOnce,
    )
    if (!overlap) return false
    // Row 948: same heap backstop as prepareSecondaryPlayer; a second player is the one allocation this can avoid.
    val runtime = Runtime.getRuntime()
    val heapPercent = iad1tya.echo.music.utils.MemoryReport.percent(runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory())
    if (heapPercent >= iad1tya.echo.music.utils.MemoryReport.REARM_PERCENT) {
        traceCrossfade("manual-skip-heap", "heap=$heapPercent%", id = fromId)
        return false
    }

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
    manualCrossfadeHold = true
    performCrossfadeSwap()
    manualCrossfadeHold = false
    runCatching { action() }.onFailure { Timber.tag(TAG).e(it, "Manual crossfade: song change failed") }
    // A new list prepares itself (playQueue); a skip only moved the copy, which now loads the song it landed on.
    if (!newQueue && player === incoming && incoming.playbackState == Player.STATE_IDLE && incoming.mediaItemCount > 0) incoming.prepare()
    traceCrossfade(
        "manual-swap",
        "to=${iad1tya.echo.music.utils.LogRedaction.forLog(incoming.currentMediaItem?.mediaId)} newQueue=${if (newQueue) 1 else 0} " +
            "durMs=${crossfadeDuration.toLong()} dj=${if (crossfadeDjHint && !fidelityModeHint) 1 else 0}",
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
        playerDjFilters[sec]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
        playerDjFilters[sec]?.bassShelf(DjMixCurves.incomingBassShelfDb(0f)) // row 1471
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

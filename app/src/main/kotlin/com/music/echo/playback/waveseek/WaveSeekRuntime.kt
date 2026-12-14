package iad1tya.echo.music.playback.waveseek

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.TailSilenceHintStore
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Registry row 1201: where the waveform captures meet the songs they belong to. Main thread, event-driven only: it runs on
 * a song change and when a crossfade retires its outgoing player — never on a timer (Levyra polls its visualizer every
 * 120 ms; Aura does not, rule 7).
 *
 * Which capture is which song is decided from what the playback thread recorded, never from when the main thread hears
 * about a change (review 1 of row 1201): every stream has its own numbered capture ([WaveSeekTap]), and a song is kept
 * only from a moment whose order is fixed by media3 itself.
 * - Natural end (AUTO / REPEAT): the playing period only advances once the next song is audible, so its stream already
 *   reached the sink: the finished song is the stream right BEFORE the newest one ([WaveSeekRules.finishedOnNaturalEnd]).
 * - Crossfade: the outgoing player is parked at the end of its song (`pauseAtEndOfMediaItems`); its song is the capture
 *   whose newest audio matches where that player stands ([WaveSeekRules.retiringCapture]).
 * - A change the user made (SEEK, PLAYLIST_CHANGED) keeps nothing: media3 reports it on the main thread before or after
 *   the playback thread acts on it, so no capture can be tied to it by order. A song skipped in its last 2 % is simply
 *   kept the next time it plays through.
 * In every case [WaveSeekRules.completeEnvelope] keeps it only when ≥ 98 % of the song was heard (its known silent head and
 * tail aside) and nothing runs past its end, and the capture must still hold the same stream after it was copied.
 */
object WaveSeekRuntime {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Keyed by the player's own silence processor, which the sink is built with before the player exists. */
    private val tapsByOwner = WeakHashMap<Any, WaveSeekTap>()
    private val tapsByPlayer = WeakHashMap<Player, WaveSeekTap>()

    /** The sink wrapper's tap (created once per player). */
    @Synchronized
    fun tapFor(owner: Any): WaveSeekTap = tapsByOwner.getOrPut(owner) { WaveSeekTap() }

    /** createExoPlayer: the built player and the processor its sink was given. */
    @Synchronized
    fun bindPlayer(player: Player, owner: Any) {
        tapsByPlayer[player] = tapFor(owner)
    }

    @Synchronized
    fun tapOf(player: Player?): WaveSeekTap? = player?.let { tapsByPlayer[it] }

    /** MusicService.onMediaItemTransition (the current player's listener). */
    fun onMediaItemTransition(service: MusicService, player: Player, previousMediaId: String?, reason: Int) {
        if (!WaveSeekTap.enabled) return
        val natural = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        if (!natural) return
        val tap = tapOf(player) ?: return
        val current = tap.current
        val previous = tap.previous
        if (!WaveSeekRules.finishedOnNaturalEnd(previous.stream, current.stream, current.lastPositionUs)) return
        // The window the song ended in: the same one on a repeat, else the one before the current in play order.
        val endedIndex = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) player.currentMediaItemIndex else player.previousMediaItemIndex
        keep(service, previous, previous.stream, previousMediaId, windowDurationMs(player.currentTimeline, previousMediaId, endedIndex))
    }

    /** cleanupCrossfade, before the outgoing player is stopped. */
    fun onPlayerRetiring(service: MusicService, player: Player) {
        if (!WaveSeekTap.enabled) return
        val tap = tapOf(player) ?: return
        val current = tap.current
        val previous = tap.previous
        val durationMs = player.duration
        val pick = WaveSeekRules.retiringCapture(
            currentStream = current.stream, currentLastUs = current.lastPositionUs, currentMaxBin = current.maxBin,
            previousStream = previous.stream, previousLastUs = previous.lastPositionUs, previousMaxBin = previous.maxBin,
            positionMs = player.currentPosition, durationMs = durationMs,
        )
        val bins = when (pick) {
            WaveSeekRules.CURRENT -> current
            WaveSeekRules.PREVIOUS -> previous
            else -> return
        }
        keep(service, bins, bins.stream, player.currentMediaItem?.mediaId, durationMs)
    }

    /**
     * Copies [bins] here (it keeps being written) and keeps it for [mediaId] if complete. Refused when the capture no longer
     * holds [stream] before or after the copy: it was handed to another stream meanwhile, so the copy may mix two songs.
     */
    private fun keep(service: MusicService, bins: WaveSeekBins, stream: Long, mediaId: String?, durationMs: Long) {
        if (mediaId.isNullOrBlank() || durationMs <= 0L || stream <= 0L || bins.observed <= 0) return
        val generation = bins.generation
        if (bins.stream != stream) return
        val copy = bins.peaks.copyOf()
        if (bins.generation != generation || bins.stream != stream) return
        // Known silence (row 1201, review 1): with crossfade on, the silent tail is never played, so it is not held
        // against the song's coverage and is drawn flat. Main-thread maps, read here on the main thread.
        val leadMs = service.leadSilenceHintMs[mediaId] ?: 0L
        // Row 1260: the tail memory persists across sessions; only the duration it was learnt on may flatten the end.
        val tailMs = if (TailSilenceHintStore.durationMatches(service.tailSilenceHintDurationMs[mediaId], durationMs)) {
            service.tailSilenceHintMs[mediaId] ?: 0L
        } else 0L
        val app = service.applicationContext
        scope.launch {
            if (WaveSeekStore.contains(app, mediaId, durationMs)) return@launch
            val envelope = WaveSeekRules.completeEnvelope(
                copy, WaveSeekRules.lastHeardBin(copy), durationMs, leadSilenceMs = leadMs, tailSilenceMs = tailMs,
            ) ?: return@launch
            WaveSeekStore.save(app, mediaId, durationMs, envelope)
        }
    }

    /**
     * The duration of the queue entry [mediaId] that just ended (it is still in the timeline), or 0. Review 2 of row 1201:
     * the entry at [endedIndex] first (the window the song ended in), then any entry of that song whose duration is known —
     * the same song earlier in the queue and never prepared has no duration yet, and must not cost the save.
     */
    internal fun windowDurationMs(timeline: Timeline, mediaId: String?, endedIndex: Int = C.INDEX_UNSET): Long {
        if (mediaId == null || timeline.isEmpty) return 0L
        val window = Timeline.Window()
        return WaveSeekRules.endedEntryDurationMs(
            count = timeline.windowCount,
            endedIndex = endedIndex,
            mediaId = mediaId,
            idAt = { i -> timeline.getWindow(i, window).mediaItem.mediaId },
            durationMsAt = { i -> timeline.getWindow(i, window).durationMs },
        )
    }
}

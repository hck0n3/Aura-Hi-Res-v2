package iad1tya.echo.music.playback.waveseek

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Registry row 1201: where the waveform captures meet the songs they belong to. Main thread, event-driven only: it runs on
 * a song change and when a crossfade retires its outgoing player — never on a timer (Levyra polls its visualizer every
 * 120 ms; Aura does not, rule 7). The audio thread never knows which song it is hearing; these two moments do.
 *
 * - Natural end (AUTO / REPEAT): the next song already reached the sink, so the finished song is the tap's PREVIOUS capture.
 * - The user picked another song: the finished song is the CURRENT capture, and the tap starts a new one at its next flush.
 * - Crossfade: the outgoing player is retired whole; its CURRENT capture is its song — unless that capture only holds the
 *   opening seconds of the next queue entry (the sink is fed ahead of the end), and then it is the PREVIOUS one.
 * In every case [WaveSeekRules.completeEnvelope] keeps it only when ≥ 98 % of the song was heard and nothing runs past its
 * end, so a capture that is not the song's is dropped instead of saved under the wrong name.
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
    fun onMediaItemTransition(context: Context, player: Player, previousMediaId: String?, newMediaId: String?, reason: Int) {
        if (!WaveSeekTap.enabled) return
        val tap = tapOf(player) ?: return
        val natural = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        val finished = if (natural) tap.previous else tap.current
        if (!natural && newMediaId != previousMediaId) tap.markItemChange()
        keep(context, listOf(finished), previousMediaId, windowDurationMs(player.currentTimeline, previousMediaId))
    }

    /** cleanupCrossfade, before the outgoing player is stopped. */
    fun onPlayerRetiring(context: Context, player: Player) {
        if (!WaveSeekTap.enabled) return
        val tap = tapOf(player) ?: return
        val candidates = if (WaveSeekRules.isNextSongOpening(tap.current.lastPositionUs)) {
            listOf(tap.current, tap.previous)
        } else {
            listOf(tap.current)
        }
        keep(context, candidates, player.currentMediaItem?.mediaId, player.duration)
    }

    /** Copies the [candidates] here (they keep being written), then keeps the first that is complete for this song. */
    private fun keep(context: Context, candidates: List<WaveSeekBins>, mediaId: String?, durationMs: Long) {
        if (mediaId.isNullOrBlank() || durationMs <= 0L) return
        val copies = candidates.filter { it.observed > 0 }.mapNotNull { bins ->
            val generation = bins.generation
            val copy = bins.peaks.copyOf()
            // Cleared for a new song while being copied: not this song's any more.
            copy.takeIf { bins.generation == generation }
        }
        if (copies.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            if (WaveSeekStore.contains(app, mediaId, durationMs)) return@launch
            val envelope = copies.firstNotNullOfOrNull { copy ->
                WaveSeekRules.completeEnvelope(copy, WaveSeekRules.lastHeardBin(copy), durationMs)
            } ?: return@launch
            WaveSeekStore.save(app, mediaId, durationMs, envelope)
        }
    }

    /** The duration of the queue entry [mediaId] (the song that just ended is still in the timeline), or 0. */
    internal fun windowDurationMs(timeline: Timeline, mediaId: String?): Long {
        if (mediaId == null || timeline.isEmpty) return 0L
        val window = Timeline.Window()
        for (i in 0 until timeline.windowCount) {
            timeline.getWindow(i, window)
            if (window.mediaItem.mediaId == mediaId) {
                val d = window.durationMs
                return if (d == C.TIME_UNSET) 0L else d
            }
        }
        return 0L
    }
}

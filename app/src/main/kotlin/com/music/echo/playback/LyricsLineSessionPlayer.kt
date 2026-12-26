package iad1tya.echo.music.playback

import android.net.Uri
import android.os.Handler
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import iad1tya.echo.music.lyrics.LyricsEntry
import iad1tya.echo.music.lyrics.LyricsUtils
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Owner 2026-12-21 («la línea que suena en la notificación»): what the media session shows of [player], with the synced
 * lyrics line playing in the artist's place. Only the session (notification, lock screen, car, watch) reads this wrapper;
 * the app keeps the real player. The line changes once per lyrics line, and only while [active] (screen on, switch on):
 * one Handler post per line, nothing per frame. Main thread only, like the player. Row 2283: also the cover found for a song whose own
 * picture is a frame of its video ([setCover]).
 */
@UnstableApi
class LyricsLineSessionPlayer(val wrapped: Player) : ForwardingPlayer(wrapped) {

    private val handler = Handler(wrapped.applicationLooper)
    private val listeners = CopyOnWriteArrayList<Player.Listener>()
    private val proxies = HashMap<Player.Listener, Player.Listener>()
    private var lyricsId: String? = null
    private var lines: List<LyricsEntry> = emptyList()
    private var offsetMs = 0L
    private var active = false
    private var line: String? = null
    private var cover: Pair<String, Uri>? = null

    private val tick = Runnable { refresh() }

    private val follow = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                )
            ) refresh()
        }
    }

    init {
        wrapped.addListener(follow)
    }

    /** The synced lines of song [mediaId] (empty = none or plain lyrics) and its lyrics offset. */
    fun setLyrics(mediaId: String?, synced: List<LyricsEntry>, offset: Long) {
        lyricsId = mediaId
        lines = synced
        offsetMs = offset
        refresh()
    }

    /** Whether the line is shown at all: the switch is on and the screen is on. */
    fun setActive(on: Boolean) {
        if (active == on) return
        active = on
        refresh()
    }

    /** The cover of song [mediaId] in its picture's place; null = its own. */
    fun setCover(mediaId: String, url: String?) {
        val next = url?.let { mediaId to Uri.parse(it) }
        if (next == cover) return
        cover = next
        announce()
    }

    /** Detaches everything this wrapper hung on [wrapped], the session's listeners included (their proxies sit there). */
    fun detach() {
        handler.removeCallbacks(tick)
        wrapped.removeListener(follow)
        for (proxy in proxies.values) super.removeListener(proxy)
        listeners.clear()
        proxies.clear()
        line = null
    }

    // The player's own «metadata changed» carries its metadata; the session is given this wrapper's (with the line) instead.
    private inner class LineProxy(private val target: Player.Listener) : ForwardingPlayerListener(target) {
        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = target.onMediaMetadataChanged(getMediaMetadata())
    }

    override fun addListener(listener: Player.Listener) {
        if (proxies.containsKey(listener)) return
        val proxy = LineProxy(listener)
        proxies[listener] = proxy
        listeners += listener
        super.addListener(proxy)
    }

    override fun removeListener(listener: Player.Listener) {
        val proxy = proxies.remove(listener) ?: return
        listeners -= listener
        super.removeListener(proxy)
    }

    override fun getMediaMetadata(): MediaMetadata {
        val own = super.getMediaMetadata()
        val base = cover?.takeIf { it.first == wrapped.currentMediaItem?.mediaId }
            ?.let { own.buildUpon().setArtworkUri(it.second).setArtworkData(null, null).build() } ?: own
        // Between a song change and the refresh it triggers, the old song's line must not sit under the new title.
        if (lyricsId != wrapped.currentMediaItem?.mediaId) return base
        val shown = line ?: return base
        return base.buildUpon().setArtist(shown).build()
    }

    private fun refresh() {
        handler.removeCallbacks(tick)
        val position = wrapped.currentPosition + offsetMs
        val current = if (lyricsId != null && lyricsId == wrapped.currentMediaItem?.mediaId) lines else emptyList()
        val index = if (active && current.isNotEmpty()) LyricsUtils.findCurrentLineIndex(current, position) else -1
        val next = current.getOrNull(index)?.text?.takeIf { it.isNotBlank() }
        if (next != line) {
            line = next
            announce()
        }
        if (!active || current.isEmpty() || !wrapped.isPlaying) return
        val upcoming = current.getOrNull(index + 1) ?: return
        val speed = wrapped.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        val waitMs = ((upcoming.time - position) / speed).toLong().coerceIn(MIN_WAIT_MS, MAX_WAIT_MS)
        handler.postDelayed(tick, waitMs)
    }

    private fun announce() {
        val metadata = getMediaMetadata()
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_MEDIA_METADATA_CHANGED).build())
        for (l in listeners) {
            l.onMediaMetadataChanged(metadata)
            l.onEvents(this, events)
        }
    }

    private companion object {
        // Never more often than this, whatever the lyrics say; never longer than this without a fresh look (a seek missed).
        const val MIN_WAIT_MS = 300L
        const val MAX_WAIT_MS = 10_000L
    }
}

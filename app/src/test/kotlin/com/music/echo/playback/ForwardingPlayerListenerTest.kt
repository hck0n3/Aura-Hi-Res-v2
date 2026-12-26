package iad1tya.echo.music.playback

import androidx.media3.common.Player
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry 2283: a listener wrapped for the media session hears every player callback (`by` handed on none of them). */
class ForwardingPlayerListenerTest {
    @Test
    fun `every callback of the player is handed on`() {
        val declared = ForwardingPlayerListener::class.java.declaredMethods.map { it.name to it.parameterTypes.toList() }.toSet()
        val missing = Player.Listener::class.java.methods
            .filterNot { Modifier.isStatic(it.modifiers) }
            .map { it.name to it.parameterTypes.toList() }
            .filterNot { it in declared }
        assertTrue("not handed on: $missing", missing.isEmpty())
    }

    @Test
    fun `play, state and song changes reach the wrapped listener`() {
        val heard = mutableListOf<String>()
        val listener = ForwardingPlayerListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { heard += "playing $isPlaying" }
            override fun onPlaybackStateChanged(playbackState: Int) { heard += "state $playbackState" }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) { heard += "song $reason" }
        })
        listener.onIsPlayingChanged(false)
        listener.onPlaybackStateChanged(Player.STATE_READY)
        listener.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertEquals(listOf("playing false", "state 3", "song 1"), heard)
    }
}

package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test

/** Registry row 1681 — «¿Por qué suena esta?»: one reason per song, the most specific of what decided it. */
class QueueReasonTest {
    @Test
    fun `a chained song wins over everything else`() {
        assertEquals(
            QueueReason(QueueReason.Kind.CHAIN_SONG),
            QueueReason.pick(chainSong = true, chainArtist = "A", likedArtist = "B", discover = true),
        )
    }

    @Test
    fun `a chained artist comes before the taste, with its name`() {
        assertEquals(
            QueueReason(QueueReason.Kind.CHAIN_ARTIST, "Romeo Santos"),
            QueueReason.pick(chainSong = false, chainArtist = "Romeo Santos", likedArtist = "Prince Royce", discover = false),
        )
    }

    @Test
    fun `an artist he likes names that artist`() {
        assertEquals(
            QueueReason(QueueReason.Kind.LIKED_ARTIST, "Romeo Santos"),
            QueueReason.pick(chainSong = false, chainArtist = null, likedArtist = "Romeo Santos", discover = false),
        )
    }

    @Test
    fun `discovery only when nothing he knows decided it`() {
        assertEquals(QueueReason(QueueReason.Kind.DISCOVER), QueueReason.pick(false, null, null, discover = true))
        assertEquals(QueueReason(QueueReason.Kind.DISCOVER), QueueReason.pick(false, " ", "", discover = true))
    }

    @Test
    fun `otherwise it is the seed's own continuation`() {
        assertEquals(QueueReason(QueueReason.Kind.SIMILAR), QueueReason.pick(false, null, null, discover = false))
    }
}

package iad1tya.echo.music.playback

import iad1tya.echo.music.reco.TimeOfDayTaste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1683 — «Que la cola mire la hora»: the hour's artists, a small lift, and its reason after the chain only. */
class QueueHourLiftTest {
    @Test
    fun `the hour's artists are the primary artists of its most played songs`() {
        val ids = listOf("s1", "s2", "s3", "s4")
        val artists = mapOf("s1" to "Romeo Santos", "s2" to " romeo santos ", "s3" to "Aventura", "s4" to null)
        assertEquals(setOf("romeo santos", "aventura"), TimeOfDayTaste.hourArtists(ids, artists))
    }

    @Test
    fun `too few songs at the hour and nothing is lifted, as the mix`() {
        assertTrue(TimeOfDayTaste.hourArtists(listOf("s1", "s2", "s3"), mapOf("s1" to "A", "s2" to "B", "s3" to "C")).isEmpty())
        assertTrue(TimeOfDayTaste.hourArtists(listOf("s1", "s1", "s1", "s1"), mapOf("s1" to "A")).isEmpty())
        assertNull(TimeOfDayTaste.artistKey("  "))
    }

    @Test
    fun `a small lift, below the chain and the route`() {
        // below the learned chain (2.5 / 3) and the route (3)
        assertEquals(2.0, TimeOfDayTaste.QUEUE_RANKS, 0.0)
        assertTrue(TimeOfDayTaste.QUEUE_RANKS < TailRerank.PULL_CAP)
    }

    @Test
    fun `the hour's reason comes after the chain and before the taste`() {
        assertEquals(
            QueueReason(QueueReason.Kind.CHAIN_ARTIST, "A"),
            QueueReason.pick(chainSong = false, chainArtist = "A", likedArtist = "B", discover = true, hourArtist = "C"),
        )
        assertEquals(QueueReason(QueueReason.Kind.CHAIN_SONG), QueueReason.pick(true, null, null, false, hourArtist = "C"))
        assertEquals(
            QueueReason(QueueReason.Kind.HOUR_ARTIST, "Aventura"),
            QueueReason.pick(chainSong = false, chainArtist = null, likedArtist = "B", discover = true, hourArtist = "Aventura"),
        )
        assertEquals(QueueReason(QueueReason.Kind.LIKED_ARTIST, "B"), QueueReason.pick(false, null, "B", false, hourArtist = " "))
    }
}

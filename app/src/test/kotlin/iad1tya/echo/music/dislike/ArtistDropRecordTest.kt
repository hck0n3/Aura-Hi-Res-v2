package iad1tya.echo.music.dislike

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2010 (owner 2026-12-22): undoing «No recomendar» gives back what it took. */
class ArtistDropRecordTest {
    private val at = LocalDateTime.of(2025, 3, 4, 5, 6, 7, 891_000_000)
    private val record = ArtistDropRecord(songs = mapOf("s1" to at, "s2" to null), albums = mapOf("MPREb1" to at), followed = true)

    @Test
    fun `the record survives being saved, with its dates`() {
        val all = mapOf("UCa" to record, "UCb" to ArtistDropRecord())
        assertEquals(all, ArtistDropRecord.decodeAll(ArtistDropRecord.encodeAll(all)))
    }

    @Test
    fun `nothing or something unreadable is no record`() {
        assertTrue(ArtistDropRecord.decodeAll(null).isEmpty())
        assertTrue(ArtistDropRecord.decodeAll("").isEmpty())
        assertTrue(ArtistDropRecord.decodeAll("{broken").isEmpty())
    }

    @Test
    fun `a second No recomendar with nothing left to take never empties the first`() {
        assertEquals(record, record + ArtistDropRecord())
        val both = record + ArtistDropRecord(songs = mapOf("s3" to at))
        assertEquals(setOf("s1", "s2", "s3"), both.songs.keys)
        assertTrue(both.followed)
    }

    @Test
    fun `a song or album hidden on its own meanwhile does not come back`() {
        val back = record.restorable(DislikeStore.Disliked(songs = setOf("s1"), albums = setOf("MPREb1")))
        assertEquals(setOf("s2"), back.songs.keys)
        assertTrue(back.albums.isEmpty())
        assertTrue(back.followed)
    }

    @Test
    fun `an undo cut short keeps its step, and one already given back is replaced by a new No recomendar`() {
        for (step in ArtistDropRecord.Step.entries) {
            val all = mapOf("UCa" to record.copy(step = step, owed = setOf("s9"), localOnly = true))
            assertEquals(all, ArtistDropRecord.decodeAll(ArtistDropRecord.encodeAll(all)))
        }
        val newer = ArtistDropRecord(songs = mapOf("s3" to at))
        // What the first undo had not sent yet is remembered, or the account would keep it unliked and a sync would drop it.
        assertEquals(newer.copy(owed = setOf("s1", "s2", "MPREb1")), record.copy(step = ArtistDropRecord.Step.SENDING) + newer)
        val again = record.copy(step = ArtistDropRecord.Step.UNDOING) + newer
        assertEquals(setOf("s1", "s2", "s3"), again.songs.keys)
        assertEquals(ArtistDropRecord.Step.TAKEN, again.step)
    }
}

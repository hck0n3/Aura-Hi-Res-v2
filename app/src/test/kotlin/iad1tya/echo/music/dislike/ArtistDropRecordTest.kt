package iad1tya.echo.music.dislike

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            val all = mapOf("UCa" to record.copy(step = step, owed = setOf("s9"), account = "a", local = setOf("s1", ArtistDropRecord.FOLLOW)))
            assertEquals(all, ArtistDropRecord.decodeAll(ArtistDropRecord.encodeAll(all)))
        }
        val newer = ArtistDropRecord(songs = mapOf("s3" to at))
        // What the first undo had not sent yet is remembered, or the account would keep it unliked and a sync would drop it.
        assertEquals(newer.copy(owed = setOf("s1", "s2", "MPREb1")), record.copy(step = ArtistDropRecord.Step.SENDING) + newer)
        val again = record.copy(step = ArtistDropRecord.Step.UNDOING) + newer
        assertEquals(setOf("s1", "s2", "s3"), again.songs.keys)
        assertEquals(ArtistDropRecord.Step.TAKEN, again.step)
    }

    @Test
    fun `one bad entry does not take the others with it`() {
        val json = ArtistDropRecord.encodeAll(mapOf("UCa" to record)).dropLast(1) + ",\"UCb\":7}"
        assertEquals(mapOf("UCa" to record), ArtistDropRecord.decodeAll(json))
    }

    @Test
    fun `only what was taken from the account signed in now goes back to it, the follow included`() {
        val fromA = record.copy(account = "A")
        assertEquals(fromA, fromA.sendableTo("A"))
        for (other in listOf("B", null)) {
            val sent = fromA.sendableTo(other)
            assertTrue("songs and albums", sent.songs.isEmpty() && sent.albums.isEmpty())
            assertFalse("the follow", sent.followed)
        }
        assertTrue("taken while signed out", record.sendableTo("A").isEmpty && record.sendableTo(null).isEmpty)
    }

    @Test
    fun `a newer No recomendar under another account sends back only its own part`() {
        val both = record.copy(account = "A") + ArtistDropRecord(songs = mapOf("s3" to at), account = "B")
        assertEquals("all of it comes back in Aura", setOf("s1", "s2", "s3"), both.songs.keys)
        val sent = both.sendableTo("B")
        assertEquals(setOf("s3"), sent.songs.keys)
        assertTrue(sent.albums.isEmpty() && !sent.followed)
        assertTrue(both.sendableTo("A").isEmpty)
        // Step by step, as a drop saves it: the older part stays local.
        assertEquals(setOf("s3", "s4"), (both + ArtistDropRecord(songs = mapOf("s4" to at), account = "B")).sendableTo("B").songs.keys)
    }

    @Test
    fun `signing in again to the same account is the same account`() {
        assertTrue(ArtistDropRecord.sameAccount("session1|me", "session2|me"))
        assertFalse(ArtistDropRecord.sameAccount("session1|me", "session1|other"))
        // Without the account's own id, only the same sign-in counts.
        assertTrue(ArtistDropRecord.sameAccount("session1|", "session1|me"))
        assertFalse(ArtistDropRecord.sameAccount("session1|", "session2|me"))
        assertFalse(ArtistDropRecord.sameAccount(null, "session1|me"))
        assertEquals(record.songs, record.copy(account = "session1|me").sendableTo("session2|me").songs)
    }

    @Test
    fun `a tag with no separator is a sign-in with no account id`() {
        assertTrue(ArtistDropRecord.sameAccount("abc123", "abc123|me"))
        assertFalse(ArtistDropRecord.sameAccount("abc123", "zzz|me"))
    }

    @Test
    fun `a second No recomendar before the account id is loaded keeps the known one`() {
        val both = record.copy(account = "session1|me") + ArtistDropRecord(songs = mapOf("s3" to at), account = "session1|")
        assertEquals("session1|me", both.account)
        assertEquals(setOf("s1", "s2", "s3"), both.sendableTo("session2|me").songs.keys)
        assertEquals("session1|me", (record.copy(account = "session1|") + ArtistDropRecord(account = "session1|me")).account)
        assertEquals("another account never keeps the old tag", "session2|", (record.copy(account = "session1|me") + ArtistDropRecord(account = "session2|")).account)
    }

    @Test
    fun `an undo waits for the sign-in and the account id that are stored, and for nothing else`() {
        assertTrue("signed out", ArtistDropRecord.accountLoaded(null, signIn = false, accountId = false))
        assertFalse(ArtistDropRecord.accountLoaded(null, signIn = true, accountId = true))
        assertFalse("the sign-in came first", ArtistDropRecord.accountLoaded("session1|", signIn = true, accountId = true))
        assertTrue(ArtistDropRecord.accountLoaded("session1|me", signIn = true, accountId = true))
        assertTrue("no id was ever stored", ArtistDropRecord.accountLoaded("session1|", signIn = true, accountId = false))
    }
}

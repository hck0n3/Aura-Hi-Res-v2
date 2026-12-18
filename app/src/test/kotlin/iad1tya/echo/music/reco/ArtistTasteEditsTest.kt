package iad1tya.echo.music.reco

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Event
import iad1tya.echo.music.db.entities.EventWithSong
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.dislike.DislikeStore
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1684 — «Mi gusto»: «Fijar» makes an artist weigh like the strongest one, «Olvidar» makes what was learned of it
 * before that moment stop counting (the history stays), and «No me gusta» / «No recomendar» / «Menos de esto» win over a pin.
 */
class ArtistTasteEditsTest {
    private val now = System.currentTimeMillis()
    private val minute = 60_000L

    private fun song(id: String, artistId: String, artistName: String) = Song(
        song = SongEntity(id = id, title = "Canción $id", duration = 200),
        artists = listOf(ArtistEntity(id = artistId, name = artistName)),
    )

    private fun play(s: Song, minutesAgo: Long) = EventWithSong(
        event = Event(songId = s.song.id, timestamp = LocalDateTime.now().minusMinutes(minutesAgo), playTime = 200_000L),
        song = s,
    )

    private val fav = song("s1", "a1", "Artista Uno")
    private val small = song("s2", "a2", "Artista Dos")
    private val events = listOf(play(fav, 10), play(fav, 20), play(fav, 30), play(small, 40))

    private fun profile(edits: ArtistTasteEdits.Edits, disliked: DislikeStore.Disliked = DislikeStore.Disliked(), ev: List<EventWithSong> = events) =
        runBlocking { AffinityEngine.buildProfile(events = ev, disliked = disliked, now = now, tasteEdits = edits) }

    // ── the pure edits ──

    @Test
    fun `pinning is capped, idempotent and takes the artist out of the forgotten`() {
        var e = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "Artista Uno", 100L)
        assertEquals(100L, e.forgottenAt("a1", "Artista Uno"))
        e = ArtistTasteEdits.pinned(e, "a1", "Artista Uno", 200L)!!
        assertTrue(e.isPinned("a1", null))
        assertNull(e.forgottenAt("a1", "Artista Uno"))
        assertEquals(e, ArtistTasteEdits.pinned(e, "a1", "Artista Uno", 300L))
        var full = ArtistTasteEdits.Edits()
        repeat(ArtistTasteEdits.MAX_PINS) { full = ArtistTasteEdits.pinned(full, "id$it", "Name $it", it.toLong())!! }
        assertNull("no 21st pin", ArtistTasteEdits.pinned(full, "x", "X", 1L))
        assertEquals(ArtistTasteEdits.MAX_PINS - 1, ArtistTasteEdits.unpinned(full, "id3", "Name 3").pins.size)
    }

    @Test
    fun `forgetting drops the pin, keeps the newest time and is capped`() {
        var e = ArtistTasteEdits.pinned(ArtistTasteEdits.Edits(), "a1", "Artista Uno", 1L)!!
        e = ArtistTasteEdits.forgot(e, "a1", "Artista Uno", 50L)
        e = ArtistTasteEdits.forgot(e, "a1", "Artista Uno", 90L)
        assertFalse(e.isPinned("a1", "Artista Uno"))
        assertEquals(1, e.forgotten.size)
        assertTrue(e.forgets("a1", "x", 89L))
        assertFalse("what comes after counts again", e.forgets("a1", "x", 90L))
        var many = ArtistTasteEdits.Edits()
        repeat(ArtistTasteEdits.MAX_FORGOTTEN + 5) { many = ArtistTasteEdits.forgot(many, "id$it", "N$it", it.toLong()) }
        assertEquals(ArtistTasteEdits.MAX_FORGOTTEN, many.forgotten.size)
        assertNull("the oldest left", many.forgottenAt("id0", "N0"))
    }

    @Test
    fun `an id decides when both sides have one, the name otherwise`() {
        val e = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "Same Name", 100L)
        assertEquals(100L, e.forgottenAt("a1", null))
        assertNull("another artist with the same name", e.forgottenAt("a9", "Same Name"))
        assertEquals("a song with no artist id", 100L, e.forgottenAt(null, " same  name "))
        val byName = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), null, "Solo Nombre", 7L)
        assertEquals(7L, byName.forgottenAt("a5", "solo nombre"))
    }

    @Test
    fun `the store format reads back and skips broken lines`() {
        val entries = listOf(ArtistTasteEdits.Entry("a1", "Uno", 5L), ArtistTasteEdits.Entry(null, "Dos\tcon tab", 6L))
        val back = ArtistTasteEdits.decode(ArtistTasteEdits.encode(entries) + "\nbroken\n\t\t7\nx\ty\tnot-a-number")
        assertEquals(listOf(ArtistTasteEdits.Entry("a1", "Uno", 5L), ArtistTasteEdits.Entry(null, "Dos con tab", 6L)), back)
        assertTrue(ArtistTasteEdits.decode(null).isEmpty())
    }

    // ── what the taste model does with them ──

    @Test
    fun `no edits change nothing`() {
        val plain = runBlocking { AffinityEngine.buildProfile(events = events, disliked = DislikeStore.Disliked(), now = now) }
        val p = profile(ArtistTasteEdits.Edits())
        assertEquals(plain.learnedArtistWeight("a2", "Artista Dos"), p.learnedArtistWeight("a2", "Artista Dos"), 0.0)
        assertEquals(1.0, p.learnedArtistWeight("a1", "Artista Uno"), 1e-9)
    }

    @Test
    fun `a pinned artist weighs like the strongest one, everywhere taste ranks`() {
        val before = profile(ArtistTasteEdits.Edits())
        assertTrue(before.learnedArtistWeight("a2", "Artista Dos") < 1.0)
        val p = profile(ArtistTasteEdits.pinned(ArtistTasteEdits.Edits(), "a2", "Artista Dos", now)!!)
        assertEquals(1.0, p.learnedArtistWeight("a2", "Artista Dos"), 1e-9)
        assertEquals("the others keep their weight", 1.0, p.learnedArtistWeight("a1", "Artista Uno"), 1e-9)
        assertEquals(p.scoreNames(listOf("Artista Uno"), "x"), p.scoreNames(listOf("Artista Dos"), "x"), 1e-9)
        // An artist never played, pinned, is a favourite too (by id and by name).
        val fresh = profile(ArtistTasteEdits.pinned(ArtistTasteEdits.Edits(), "a7", "Nuevo", now)!!)
        assertEquals(1.0, fresh.learnedArtistWeight("a7", null), 1e-9)
        assertEquals(1.0, fresh.learnedArtistWeight(null, "nuevo"), 1e-9)
    }

    @Test
    fun `No me gusta, No recomendar and Menos de esto win over a pin`() {
        val pinned = ArtistTasteEdits.pinned(ArtistTasteEdits.Edits(), "a2", "Artista Dos", now)!!
        val soft = profile(pinned, DislikeStore.Disliked(softArtists = setOf("a2")))
        assertTrue(soft.learnedArtistWeight("a2", "Artista Dos") < 1.0)
        val hard = profile(pinned, DislikeStore.Disliked(artists = setOf("a2")))
        assertEquals(0.0, hard.learnedArtistWeight("a2", "Artista Dos"), 0.0)
        assertEquals(TasteProfile.AVOID, hard.scoreNames(listOf("Artista Dos"), "x"), 0.0)
    }

    @Test
    fun `forgetting stops what was learned before, and what comes after counts again`() {
        val forgotNow = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "Artista Uno", now)
        val p = profile(forgotNow)
        assertEquals(0.0, p.learnedArtistWeight("a1", "Artista Uno"), 0.0)
        assertTrue("the other artist is untouched", p.learnedArtistWeight("a2", "Artista Dos") > 0.0)
        // Forgotten 25 minutes ago: only the plays of 10 and 20 minutes ago count.
        val at = LocalDateTime.now().minusMinutes(25).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val partly = profile(ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "Artista Uno", at))
        assertTrue(partly.learnedArtistWeight("a1", "Artista Uno") > 0.0)
        val onlyRecent = profile(ArtistTasteEdits.Edits(), ev = listOf(play(fav, 10), play(fav, 20), play(small, 40)))
        assertEquals(onlyRecent.learnedArtistWeight("a2", "Artista Dos"), partly.learnedArtistWeight("a2", "Artista Dos"), 1e-9)
    }

    @Test
    fun `a forgotten artist's library, follow and outside weights stop counting until they are newer`() {
        val saved = Song(
            song = SongEntity(id = "lib", title = "Guardada", duration = 200, inLibrary = LocalDateTime.now().minusDays(3)),
            artists = listOf(ArtistEntity(id = "a3", name = "Tres")),
        )
        val followed = ArtistEntity(id = "a4", name = "Cuatro", bookmarkedAt = LocalDateTime.now().minusDays(3), followedByUserAt = LocalDateTime.now().minusDays(3))
        val edits = ArtistTasteEdits.forgot(
            ArtistTasteEdits.forgot(ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a3", "Tres", now - minute), "a4", "Cuatro", now - minute),
            null, "Cinco", now - minute,
        )
        val p = runBlocking {
            AffinityEngine.buildProfile(
                events = events, disliked = DislikeStore.Disliked(), now = now, librarySongs = listOf(saved), followedArtists = listOf(followed),
                externalArtistWeights = mapOf("cinco" to 1.0), tasteEdits = edits,
            )
        }
        assertEquals(0.0, p.learnedArtistWeight("a3", "Tres"), 0.0)
        assertEquals(0.0, p.learnedArtistWeight("a4", "Cuatro"), 0.0)
        assertEquals(0.0, p.learnedArtistWeight(null, "Cinco"), 0.0)
        // Followed again after the forget: it counts.
        val again = followed.copy(followedByUserAt = LocalDateTime.now())
        val q = runBlocking {
            AffinityEngine.buildProfile(events = events, disliked = DislikeStore.Disliked(), now = now, followedArtists = listOf(again), tasteEdits = edits)
        }
        assertTrue(q.learnedArtistWeight("a4", "Cuatro") > 0.0)
    }
}

package iad1tya.echo.music.reco

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Event
import iad1tya.echo.music.db.entities.EventWithSong
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.dislike.DislikeStore
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1675 — a soft like (added to a playlist, downloaded, shared, lyrics opened, replayed, volume up) raises its
 * artist in the same taste the plays feed, at a fraction of a like, once per song and day, never past «No me gusta»,
 * «No recomendar» or «Menos de esto».
 */
class AffinityEngineSoftLikeTest {
    private val now = System.currentTimeMillis()
    private val day = 86_400_000L

    private fun song(id: String, artistId: String, artistName: String) = Song(
        song = SongEntity(id = id, title = "Canción $id", duration = 200),
        artists = listOf(ArtistEntity(id = artistId, name = artistName)),
    )

    private fun play(s: Song, minutesAgo: Long) = EventWithSong(
        event = Event(songId = s.song.id, timestamp = LocalDateTime.now().minusMinutes(minutesAgo), playTime = 200_000L),
        song = s,
    )

    private val liked = song("s1", "a1", "Artista Uno")
    private val other = song("s2", "a2", "Artista Dos")

    // Both artists heard exactly alike: any difference comes from the soft likes.
    private val events = listOf(play(liked, 10), play(other, 10), play(liked, 60), play(other, 60))

    private fun soft(s: Song, atMs: Long = now, withId: Boolean = true, source: SoftLikeLog.Source = SoftLikeLog.Source.SHARE) =
        SoftLikeLog.Entry(
            songId = s.song.id,
            artistId = if (withId) s.artists.first().id else null,
            artistName = s.artists.first().name,
            atMs = atMs,
            source = source,
        )

    private fun profile(soft: List<SoftLikeLog.Entry>, disliked: DislikeStore.Disliked = DislikeStore.Disliked()) = runBlocking {
        AffinityEngine.buildProfile(events = events, disliked = disliked, now = now, softLikes = soft)
    }

    private fun TasteProfile.named(s: Song) = scoreNames(s.artists.map { it.name }, s.song.title)

    @Test
    fun `without soft likes nothing changes`() {
        val p = profile(emptyList())
        assertEquals(p.named(liked), p.named(other), 1e-9)
        val byDefault = runBlocking { AffinityEngine.buildProfile(events = events, disliked = DislikeStore.Disliked(), now = now) }
        assertEquals(byDefault.named(other), p.named(other), 0.0)
        assertEquals(byDefault.score(other), p.score(other), 0.0)
    }

    @Test
    fun `a soft like raises its artist by id and by name`() {
        val p = profile(listOf(soft(liked)))
        assertTrue(p.named(liked) > p.named(other))
        assertTrue(p.score(liked) > p.score(other))
    }

    @Test
    fun `a soft like is worth clearly less than a like`() {
        assertEquals(AffinityEngine.LIKE_PLAY_WEIGHT * AffinityEngine.SOFT_LIKE_FRACTION, AffinityEngine.SOFT_LIKE_WEIGHT, 0.0)
        assertTrue(AffinityEngine.SOFT_LIKE_FRACTION < 1.0)
        assertTrue(AffinityEngine.SOFT_LIKE_WEIGHT < AffinityEngine.LIKE_PLAY_WEIGHT)
        // The same artist liked on its plays vs only soft-liked once: the like wins.
        val likedSong = Song(song = liked.song.copy(liked = true), artists = liked.artists)
        val likedEvents = listOf(play(likedSong, 10), play(other, 10), play(likedSong, 60), play(other, 60))
        val byLike = runBlocking { AffinityEngine.buildProfile(events = likedEvents, disliked = DislikeStore.Disliked(), now = now) }
        val bySoft = profile(listOf(soft(liked)))
        assertTrue(byLike.named(other) < bySoft.named(other))
    }

    @Test
    fun `the same song on the same day counts once, whatever the action`() {
        val once = profile(listOf(soft(liked)))
        val thrice = profile(
            listOf(
                soft(liked, source = SoftLikeLog.Source.SHARE),
                soft(liked, atMs = now - 1, source = SoftLikeLog.Source.LYRICS),
                soft(liked, atMs = now - 2, source = SoftLikeLog.Source.VOLUME),
            ),
        )
        assertEquals(once.named(other), thrice.named(other), 1e-9)
        val twoDays = profile(listOf(soft(liked), soft(liked, atMs = now - 2 * day)))
        assertTrue(twoDays.named(other) < once.named(other))
    }

    @Test
    fun `soft likes per artist are capped`() {
        val many = profile(List(300) { soft(liked, atMs = now - it * day) })
        val more = profile(List(400) { soft(liked, atMs = now - it * day) })
        assertEquals(many.named(other), more.named(other), 1e-9)
    }

    @Test
    fun `never past No me gusta, No recomendar or Menos de esto`() {
        val none = profile(emptyList())
        val dislikedSong = profile(List(5) { soft(liked, atMs = now - it * day) }, DislikeStore.Disliked(songs = setOf("s1")))
        assertEquals(TasteProfile.AVOID, dislikedSong.score(liked), 0.0)
        val dislikedBaseline = profile(emptyList(), DislikeStore.Disliked(songs = setOf("s1")))
        assertEquals(dislikedBaseline.named(liked), dislikedSong.named(liked), 1e-9)
        val notRecommended = profile(listOf(soft(liked)), DislikeStore.Disliked(artists = setOf("a1")))
        assertEquals(TasteProfile.AVOID, notRecommended.score(liked), 0.0)
        assertEquals(TasteProfile.AVOID, notRecommended.named(liked), 0.0)
        val lessSong = profile(listOf(soft(liked)), DislikeStore.Disliked(softSongs = setOf("s1")))
        assertEquals(none.named(other), lessSong.named(other), 1e-9)
        val lessArtist = profile(listOf(soft(liked)), DislikeStore.Disliked(softArtists = setOf("a1")))
        assertEquals(none.named(other), lessArtist.named(other), 1e-9)
        val lessArtistByName = profile(listOf(soft(liked)), DislikeStore.Disliked(softArtists = setOf("artista uno")))
        assertEquals(none.named(other), lessArtistByName.named(other), 1e-9)
    }

    @Test
    fun `without an artist id it cannot be checked against No recomendar, so it adds nothing`() {
        val none = profile(emptyList())
        val p = profile(listOf(soft(liked, withId = false)))
        assertEquals(none.named(liked), p.named(liked), 1e-9)
    }
}

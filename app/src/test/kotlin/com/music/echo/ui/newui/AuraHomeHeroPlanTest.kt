package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1042 review: «Tu sonido de hoy» keeps one artist all day — picked from the day's most played artists only, never
 * from the quick picks, which reload during the day — and that artist's songs open the ▶'s queue.
 */
class AuraHomeHeroPlanTest {
    private fun artist(id: String, photo: String? = "https://lh3.googleusercontent.com/$id=w120-h120") =
        ArtistEntity(id = id, name = "Name $id", thumbnailUrl = photo)

    private fun song(id: String, vararg artists: ArtistEntity) =
        Song(song = SongEntity(id = id, title = "T $id", thumbnailUrl = "https://i.ytimg.com/vi/$id/hq.jpg"), artists = artists.toList())

    private val a = artist("A")
    private val b = artist("B")
    private val c = artist("C")
    private val top = listOf(a, b, c)

    @Test
    fun `the artist depends on the day only, not on the quick picks`() {
        val day = 20_000L
        val pick = auraHomeHeroPick(top, day)
        val morning = auraHomeHeroPlan(pick, listOf(song("1", b), song("2", c)), emptyList())
        val afterRefresh = auraHomeHeroPlan(pick, listOf(song("3", c), song("4", a), song("5", b)), emptyList())
        val noFeedYet = auraHomeHeroPlan(pick, emptyList(), emptyList())
        assertEquals(pick, auraHomeHeroPick(top, day))
        assertEquals(pick.photo, morning!!.photo)
        assertEquals(pick.photo, afterRefresh!!.photo)
        assertEquals(pick.photo, noFeedYet!!.photo)
        // Nothing to play yet: the hero stays, its ▶ waits (AuraHomeHero.kt `ready = plan.queue.isNotEmpty()`).
        assertTrue(noFeedYet.queue.isEmpty())
        assertEquals(pick.name, afterRefresh.leadName)
    }

    @Test
    fun `another artist the next day, and the same again after a full turn`() {
        val day = 20_000L
        val today = auraHomeHeroPick(top, day)
        val tomorrow = auraHomeHeroPick(top, day + 1)
        assertNotEquals(today.id, tomorrow.id)
        assertEquals(today.id, auraHomeHeroPick(top, day + top.size).id)
    }

    @Test
    fun `artists without a photo are never picked, and none at all is no artist`() {
        val pick = auraHomeHeroPick(listOf(artist("X", photo = null), artist("Y", photo = " "), b), 7L)
        assertEquals("B", pick.id)
        assertEquals("", auraHomeHeroPick(listOf(artist("X", photo = null)), 7L).id)
    }

    @Test
    fun `the artist's quick picks lead the queue, the rest follow in order`() {
        val pick = AuraHomeHeroDay(day = 1L, id = "B", name = "Name B", photo = "https://lh3.googleusercontent.com/B")
        val picks = listOf(song("1", a), song("2", b), song("3", c), song("4", b))
        val plan = auraHomeHeroPlan(pick, picks, listOf(song("h1", b)))!!
        assertEquals(listOf("2", "4", "1", "3"), plan.queue.map { it.id })
        assertEquals(listOf("B", "A", "C"), plan.faces.map { it.id })
    }

    @Test
    fun `with none of theirs in the quick picks, their most played songs open the mix`() {
        val pick = AuraHomeHeroDay(day = 1L, id = "B", name = "Name B", photo = "https://lh3.googleusercontent.com/B")
        val history = listOf(song("h1", b), song("1", a, b), song("h2", b), song("x", c))
        val plan = auraHomeHeroPlan(pick, listOf(song("1", a), song("3", c)), history)!!
        assertEquals(listOf("h1", "1", "h2", "3"), plan.queue.map { it.id })
    }

    @Test
    fun `no artist today - the first quick pick's cover, and with no songs no hero`() {
        val none = AuraHomeHeroDay(day = 1L, id = "")
        val plan = auraHomeHeroPlan(none, listOf(song("1", a), song("2", b)), emptyList())
        assertNotNull(plan)
        assertEquals("https://i.ytimg.com/vi/1/hq.jpg", plan!!.photo)
        assertNull(auraHomeHeroPlan(none, emptyList(), emptyList()))
        assertNull(auraHomeHeroPlan(null, emptyList(), emptyList()))
    }

    @Test
    fun `row 2305 - only the day's artist's own album may move over their photo`() {
        val pick = AuraHomeHeroDay(day = 1L, id = "B", name = "Name B", photo = "https://lh3.googleusercontent.com/B")
        val theirs = auraHomeHeroPlan(pick, listOf(song("1", a), song("2", b)), emptyList())!!
        assertEquals("B", theirs.leadId)
        assertEquals("2", theirs.coverSong?.id)
        // A song they only guest on is on somebody else's album.
        val guest = auraHomeHeroPlan(pick, listOf(song("1", a, b), song("2", b, a)), emptyList())!!
        assertEquals("2", guest.coverSong?.id)
        assertNull(auraHomeHeroPlan(pick, listOf(song("1", a, b)), emptyList())!!.coverSong)
        // Nothing of theirs is known: somebody else's cover never goes over their face.
        assertNull(auraHomeHeroPlan(pick, listOf(song("1", a)), emptyList())!!.coverSong)
        // No artist today: the picture is the first song's cover, and so is the loop.
        val none = auraHomeHeroPlan(AuraHomeHeroDay(day = 1L, id = ""), listOf(song("1", a), song("2", b)), emptyList())!!
        assertNull(none.leadId)
        assertEquals("1", none.coverSong?.id)
    }

    @Test
    fun `the saved day survives a restart`() {
        val saved = AuraHomeHeroDay(day = 5L, id = "A", name = "Name A", photo = "p", faces = listOf(AuraHomeHeroFace("A", "p"), AuraHomeHeroFace("C", null)))
        assertEquals(saved, auraHomeHeroDecode(auraHomeHeroEncode(saved)))
        assertNull(auraHomeHeroDecode(""))
        assertNull(auraHomeHeroDecode("not json"))
        // Before any song is known, the faces saved last time are shown.
        assertEquals(saved.faces, auraHomeHeroPlan(saved, emptyList(), emptyList())!!.faces)
    }

    @Test
    fun `the same artist on a new day keeps the saved faces with today's photo, another starts afresh`() {
        val yesterday = AuraHomeHeroDay(day = 5L, id = "A", name = "Name A", photo = "saved", faces = listOf(AuraHomeHeroFace("A", "saved"), AuraHomeHeroFace("C", "c")))
        val same = auraHomeHeroCarry(AuraHomeHeroDay(day = 6L, id = "A", name = "Name A", photo = "fresh"), yesterday)
        assertEquals(6L, same.day)
        // A changed or dead photo URL is refreshed every day, even for a user with a single artist.
        assertEquals("fresh", same.photo)
        assertEquals(yesterday.faces, same.faces)
        // So the next cold start draws them before any song is known.
        assertEquals(yesterday.faces, auraHomeHeroPlan(same, emptyList(), emptyList())!!.faces)
        val other = AuraHomeHeroDay(day = 6L, id = "B", name = "Name B", photo = "b")
        assertEquals(other, auraHomeHeroCarry(other, yesterday))
        assertEquals(other, auraHomeHeroCarry(other, null))
        val none = AuraHomeHeroDay(day = 6L, id = "")
        assertEquals(none, auraHomeHeroCarry(none, yesterday.copy(id = "")))
    }
}

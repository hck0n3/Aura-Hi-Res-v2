package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.ListeningStats.ArtistInfo
import iad1tya.echo.music.stats.ListeningStats.Entry
import iad1tya.echo.music.stats.ListeningStats.Play
import iad1tya.echo.music.stats.ListeningStats.SongInfo
import iad1tya.echo.music.stats.WrappedBuilder.Card
import iad1tya.echo.music.stats.WrappedBuilder.Story
import iad1tya.echo.music.stats.WrappedHub.Tile
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 — «Tu año en Aura» as a hub page plus stories: the tiles and the story each opens, the song previewed
 * under each story, the albums that can be opened, the artists whose photo is fetched, and the longer top list.
 */
class WrappedHubTest {
    private val min = 60_000L

    private fun entry(id: String, name: String, artist: String? = null, key: String = id) =
        Entry(key = key, id = id, name = name, subtitle = artist, thumbnailUrl = null, playTimeMs = 10 * min, plays = 3)

    private fun story(): List<Card> {
        val songs = (1..30).associate { i ->
            "song$i" to SongInfo("song$i", "Song $i", listOf(ArtistInfo("UC$i", "Artist ${i % 7}")), "MPREb_$i", "Album $i", 180 + i, null)
        }
        val plays = (0 until 120).map { i -> Play("song${i % 30 + 1}", LocalDateTime.of(2026, 3, 1 + i % 25, 15, 0), (30 - i % 30) * min / 10) }
        val summary = ListeningStats.summarize(ListeningStats.year(2026), plays, songs, limit = WrappedHub.LIST_LIMIT)
        return (WrappedBuilder.build(summary) as Story.Ready).cards
    }

    @Test
    fun `the summary keeps the long top list for the hub, the story cards keep five`() {
        val songs = (1..60).associate { i ->
            "s$i" to SongInfo("s$i", "Song $i", listOf(ArtistInfo("UC$i", "Artist $i")), null, null, 200 + i, null)
        }
        val plays = (1..60).map { i -> Play("s$i", LocalDateTime.of(2026, 4, 1 + i % 20, 12, 0), i * min) }
        val summary = ListeningStats.summarize(ListeningStats.year(2026), plays, songs, limit = WrappedHub.LIST_LIMIT)
        assertEquals(WrappedHub.LIST_LIMIT, summary.topSongs.size)
        assertEquals("most listened first", "s60", summary.topSongs.first().id)
        val cards = (WrappedBuilder.build(summary) as Story.Ready).cards
        assertEquals(WrappedBuilder.CARD_TOP, cards.filterIsInstance<Card.TopSongs>().single().entries.size)
        assertEquals(WrappedBuilder.CARD_TOP, cards.filterIsInstance<Card.TopArtists>().single().entries.size)
        assertEquals("the summary card still names the #1", "Song 60", (cards.last() as Card.Final).topSong)
    }

    @Test
    fun `each tile opens its own story, the top songs tile opens the list`() {
        val cards = story()
        val tiles = WrappedHub.tiles(cards, listOf(entry("song1", "Song 1")))
        assertEquals(listOf(Tile.TOP_SONGS, Tile.TOP_ARTISTS, Tile.MINUTES, Tile.TOP_ALBUMS, Tile.PERSONALITY), tiles)
        assertTrue(cards[WrappedHub.storyIndex(cards, Tile.TOP_ARTISTS)] is Card.TopArtists)
        assertTrue(cards[WrappedHub.storyIndex(cards, Tile.MINUTES)] is Card.Minutes)
        assertTrue(cards[WrappedHub.storyIndex(cards, Tile.TOP_ALBUMS)] is Card.TopAlbums)
        assertTrue(cards[WrappedHub.storyIndex(cards, Tile.PERSONALITY)] is Card.PersonalityLine)
        assertEquals("no genre card: the stories open at the start", 0, WrappedHub.storyIndex(cards, Tile.TOP_GENRES))
        assertEquals("no songs, no list tile", false, Tile.TOP_SONGS in WrappedHub.tiles(cards, emptyList()))
    }

    @Test
    fun `the stories walk down the user's own top songs, the artists card plays that artist`() {
        val top = listOf(
            entry("aaaaaaaaaa1", "One", "Mc Ari"),
            entry("LOCAL_x", "Local", "Mc Ari"),
            entry("aaaaaaaaaa2", "Two", "Aisha Ruah"),
            entry("aaaaaaaaaa3", "Three", "Mc Ari"),
            entry("aaaaaaaaaa4", "Four", "El Combo"),
        )
        val cards = listOf(
            Card.Intro,
            Card.Minutes(100, 40, 10, 20, 5),
            Card.TopArtists(listOf(entry("UC2", "Aisha Ruah"))),
            Card.TopSongs(top),
            Card.TopDay(ListeningStats.DayTotal(java.time.LocalDate.of(2026, 3, 3), 30 * min)),
            Card.NewArtists(1, entry("UC4", "El Combo")),
            Card.PersonalityLine(WrappedBuilder.Personality.EXPLORER),
            Card.Final(100, "Mc Ari", "One", null, WrappedBuilder.Personality.EXPLORER),
        )
        val ids = WrappedHub.previewSongs(cards, top) { !it.startsWith("LOCAL_") }
        assertEquals(cards.size, ids.size)
        assertEquals("the opening plays the #1", "aaaaaaaaaa1", ids[0])
        assertEquals("the artists card plays the #1 artist's best song", "aaaaaaaaaa2", ids[2])
        assertEquals("«Tus canciones» plays the #1", "aaaaaaaaaa1", ids[3])
        assertEquals("the discovered artist's song", "aaaaaaaaaa4", ids[5])
        assertEquals("the summary plays the #1 again", "aaaaaaaaaa1", ids[7])
        assertEquals("the other cards take the next unused song", "aaaaaaaaaa3", ids[1])
        assertEquals("then the #1 again once the list runs out", "aaaaaaaaaa1", ids[4])
        assertTrue("a phone song is never previewed (the preview player streams online songs)", "LOCAL_x" !in ids)
        assertEquals("nothing online: silence", listOf<String?>(null, null), WrappedHub.previewSongs(listOf(Card.Intro, Card.TopSongs(top)), top) { false })
    }

    @Test
    fun `an album without an id of its own is not opened`() {
        assertEquals("MPREb_1", WrappedHub.albumRouteId(entry("MPREb_1", "Album", key = "album|artist")))
        assertEquals("MPREb_2", WrappedHub.albumRouteId(entry("MPREb_2", "Album", key = "id:MPREb_2")))
        assertNull("grouped by title only", WrappedHub.albumRouteId(entry("album|artist", "Album", key = "album|artist")))
        assertNull(WrappedHub.albumRouteId(entry("", "Album", key = "x")))
    }

    @Test
    fun `only stored online artists with no photo are asked for one, capped`() {
        val ids = (1..15).map { "UC$it" } + listOf("LOCAL_ARTIST_1", "UC1", "UCnotStored", "UClocal")
        val stored = (1..15).associate { "UC$it" to (if (it % 5 == 0) "https://photo/$it" else null) } +
            mapOf("LOCAL_ARTIST_1" to null, "UClocal" to null)
        val asked = WrappedHub.artistsNeedingPhoto(ids, stored, localIds = setOf("UClocal"))
        assertEquals(WrappedHub.PHOTO_FETCH_CAP, asked.size)
        assertEquals(listOf("UC1", "UC2", "UC3", "UC4", "UC6", "UC7", "UC8", "UC9", "UC11", "UC12"), asked)
        assertTrue(WrappedHub.artistsNeedingPhoto(listOf("UC5", "LOCAL_ARTIST_1", "UClocal", "UCnotStored"), stored, setOf("UClocal")).isEmpty())
        assertEquals(listOf("UC1"), WrappedHub.artistsNeedingPhoto(ids, stored, emptySet(), cap = 1))
    }
}

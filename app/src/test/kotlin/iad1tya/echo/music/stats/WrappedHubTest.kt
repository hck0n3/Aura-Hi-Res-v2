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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 — «Tu año en Aura» as a hub page plus stories: the tiles and the story each opens, the songs that sound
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

    /** Owner 2026-12-05: «que salgan las canciones del artista que está posicionado como de primero en cada sección». */
    @Test
    fun `each story plays the songs of its own number one, then the user's top songs`() {
        fun song(id: String, title: String, artists: List<ArtistInfo>, album: String?, seconds: Int) =
            SongInfo(id, title, artists, album?.let { "MPREb_$it" }, album, seconds, null)
        val ari = ArtistInfo("UC1", "Ari")
        val bea = ArtistInfo("UC2", "Bea")
        val coco = ArtistInfo("UC3", "Coco")
        val songs = mapOf(
            "a1" to song("a1", "One", listOf(ari), "Amanecer", 201),
            "a2" to song("a2", "Two", listOf(ari), "Amanecer", 202),
            "b1" to song("b1", "Three", listOf(bea), "Bahia", 203),
            "b2" to song("b2", "Four", listOf(bea, ari), "Bahia", 204),
            "CLOUD_x" to song("CLOUD_x", "Five", listOf(bea), "Bahia", 205),
            "c1" to song("c1", "Six", listOf(coco), null, 206),
        )
        fun listens(id: String, day: Int, times: Int, minutesEach: Long) =
            (0 until times).map { Play(id, LocalDateTime.of(2026, 3, day, 12, it), minutesEach * min) }
        // Listened time: b2 27, a1 24, CLOUD_x 20, b1 16, a2 14, c1 6. Ari 65 (with the featuring), Bea 63. «Bahia» 63.
        // March 2 is the top day (CLOUD_x 20, b1 16, a2 14). Most repeated: b1 ×4, b2 ×3, a1 ×2.
        val plays = listens("a1", 1, 2, 12) + listens("a2", 2, 1, 14) + listens("b1", 2, 4, 4) + listens("CLOUD_x", 2, 1, 20) +
            listens("b2", 3, 3, 9) + listens("c1", 3, 1, 6)
        val summary = ListeningStats.summarize(
            ListeningStats.year(2026),
            plays,
            songs,
            genreByArtistName = mapOf("coco" to "Jazz"),
            artistFirstPlayed = ListeningStats.artistFirstPlays(listOf(Triple("UC3", "Coco", LocalDateTime.of(2026, 3, 3, 12, 0)))),
            limit = WrappedHub.LIST_LIMIT,
        )
        val cards = (WrappedBuilder.build(summary) as Story.Ready).cards
        val queues = WrappedHub.previewQueues(cards, summary) { !it.startsWith("CLOUD_") }
        assertEquals(cards.size, queues.size)
        fun of(pick: (Card) -> Boolean) = queues[cards.indexOfFirst(pick)]
        val top = listOf("b2", "a1", "b1", "a2", "c1")
        assertEquals("the opening plays the top songs from the #1", top, of { it is Card.Intro })
        assertEquals("«Tus canciones» too", top, of { it is Card.TopSongs })
        assertEquals("and the summary", top, of { it is Card.Final })
        val repeated = listOf("b1", "b2", "a1", "a2", "c1")
        assertEquals("the minutes play the most repeated songs", repeated, of { it is Card.Minutes })
        // b2 opened the stories and b1 the minutes: the weekday goes on from a1 and the hour from a2, coming round.
        assertEquals("the weekday too, from the first that has not opened a card", listOf("a1", "a2", "c1", "b1", "b2"), of { it is Card.TopWeekday })
        assertEquals("and the hour", listOf("a2", "c1", "b1", "b2", "a1"), of { it is Card.TopHour })
        val ofAri = listOf("b2", "a1", "a2", "b1", "c1")
        assertEquals("the #1 artist's songs, a featuring included, then the top songs", ofAri, of { it is Card.TopArtists })
        assertEquals("the #1 artist's share plays that artist too", ofAri, of { it is Card.ArtistShare })
        assertEquals("the most repeated song itself, then the others", repeated, of { it is Card.MostRepeated })
        assertEquals("the #1 album's songs", listOf("b2", "b1", "a1", "a2", "c1"), of { it is Card.TopAlbums })
        assertEquals("the #1 genre's songs", listOf("c1", "b2", "a1", "b1", "a2"), of { it is Card.TopGenres })
        assertEquals("the top day's songs, by that day's time", listOf("b1", "a2", "b2", "a1", "c1"), of { it is Card.TopDay })
        assertEquals("the streak's songs", top, of { it is Card.LongestStreak })
        assertEquals("the discovered artist's songs", listOf("c1", "b2", "a1", "b1", "a2"), of { it is Card.NewArtists })
        assertEquals("and the personality the most repeated", repeated, of { it is Card.PersonalityLine })
        assertEquals("a queued song can be named", "Three", WrappedHub.songNamed(summary, "b1")?.name)
        assertEquals("with its artist", "Coco", WrappedHub.songNamed(summary, "c1")?.subtitle)
        assertNull(WrappedHub.songNamed(summary, null))
        assertNull(WrappedHub.songNamed(summary, "nope"))
        assertTrue("a song the preview player cannot read is never queued", queues.none { "CLOUD_x" in it })
        assertTrue("nothing to preview: silence", WrappedHub.previewQueues(cards, summary) { false }.all { it.isEmpty() })

        val many = (1..12).associate { i -> "m$i" to SongInfo("m$i", "Many $i", listOf(ArtistInfo("UC9", "Solo")), null, null, 300 + i, null) }
        val manyPlays = (1..12).map { i -> Play("m$i", LocalDateTime.of(2026, 5, 1, 10, i), i * 5 * min) }
        val manySummary = ListeningStats.summarize(ListeningStats.year(2026), manyPlays, many, limit = WrappedHub.LIST_LIMIT)
        val manyCards = (WrappedBuilder.build(manySummary) as Story.Ready).cards
        val capped = WrappedHub.previewQueues(manyCards, manySummary) { true }
        assertTrue("at most PREVIEW_QUEUE songs under a card, each once", capped.all { it.size == WrappedHub.PREVIEW_QUEUE && it.distinct() == it })
        // m12 opened the stories, m11 the minutes, m10 the weekday and m9 the hour: the only artist's songs go on from m8.
        assertEquals("most listened first, from the first that has not opened a card", listOf("m8", "m7", "m6", "m5", "m4"), capped[manyCards.indexOfFirst { it is Card.TopArtists }])
        val openers = manyCards.indices.filter { manyCards[it] != Card.Intro && manyCards[it] !is Card.TopSongs && manyCards[it] !is Card.Final }.map { capped[it].first() }
        assertEquals("with songs to spare no two of those stories open with the same one", openers.distinct(), openers)
        assertFalse("nor with the one that opens the stories", "m12" in openers)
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

    /** Owner 2026-12-04 (Wrapped with no empty boxes): an artist with no photo shows the cover of their most listened song. */
    @Test
    fun `an artist with no photo shows their most listened song's cover, a real photo always wins`() {
        val songs = mapOf(
            "a1" to SongInfo("a1", "One", listOf(ArtistInfo("UCa", "Alpha")), null, null, 201, "https://c/a1"),
            "a2" to SongInfo("a2", "Two", listOf(ArtistInfo("UCa", "Alpha")), null, null, 202, "https://c/a2"),
            "b1" to SongInfo("b1", "Three", listOf(ArtistInfo("UCb", "Beta")), null, null, 203, "https://c/b1"),
            "l1" to SongInfo("l1", "Four", listOf(ArtistInfo("LOCAL_ARTIST_1", "Local")), null, null, 204, "content://art/l1"),
            "n1" to SongInfo("n1", "Five", listOf(ArtistInfo("UCn", "No Cover")), null, null, 205, null),
        )
        val at = LocalDateTime.of(2026, 5, 1, 12, 0)
        val plays = listOf(
            Play("a1", at, 2 * min), Play("a2", at, 5 * min), Play("b1", at, 4 * min), Play("l1", at, 3 * min), Play("n1", at, 1 * min),
        )
        val summary = ListeningStats.summarize(ListeningStats.year(2026), plays, songs, limit = WrappedHub.LIST_LIMIT)
        assertEquals("https://c/a2", summary.artistCovers[summary.topArtists.first { it.id == "UCa" }.key])

        val art = WrappedHub.artistArtwork(mapOf("UCb" to "https://photo/b", "UCother" to "https://photo/x"), summary)
        assertEquals("the most listened song's cover", "https://c/a2", art["UCa"])
        assertEquals("the real photo wins", "https://photo/b", art["UCb"])
        assertEquals("a local artist too", "content://art/l1", art["LOCAL_ARTIST_1"])
        assertNull("no photo and no cover: the placeholder, as before", art["UCn"])
        assertEquals("photos of other artists are kept", "https://photo/x", art["UCother"])
    }
}

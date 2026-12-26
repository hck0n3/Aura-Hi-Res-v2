package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.SearchSummary
import com.music.innertube.pages.SearchSummaryPage
import iad1tya.echo.music.db.entities.SearchHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 977 (owner 2026-12-06: «Búsqueda: mientras escribo debe comportarse como la búsqueda de la app
 * Levyra-deepsound»). The pure rules behind Buscar's results while typing. Some cases are ported from
 * LUC4N3X/Levyra-deepsound@257240b (GPL-3.0) `SearchQueryKeyTest` / `SearchMemoCacheTest`.
 */
class LiveSearchRulesTest {
    private fun song(id: String, title: String = id, artist: String = "a", artistId: String? = null, video: Boolean = false) = SongItem(
        id = id,
        title = title,
        artists = listOf(Artist(name = artist, id = artistId)),
        thumbnail = "",
        musicVideoType = if (video) "MUSIC_VIDEO_TYPE_OMV" else null,
    )

    private fun artist(id: String, title: String = id) = ArtistItem(id = id, title = title, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
    private fun album(id: String, title: String = id) = AlbumItem(browseId = id, playlistId = "p$id", title = title, artists = null, thumbnail = "")
    private fun playlist(id: String, title: String = id) = PlaylistItem(
        id = id, title = title, author = null, songCountText = null, thumbnail = null,
        playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
    )

    @Test
    fun `the timing is the one the owner asked for`() {
        assertEquals(2, LiveSearchRules.MIN_CHARS)
        assertEquals(75L, LiveSearchRules.SUGGESTION_DEBOUNCE_MS)
        assertEquals(525L, LiveSearchRules.FULL_SEARCH_CAP_MS)
        assertEquals(6, LiveSearchRules.CHIP_LIMIT)
        assertEquals(3, LiveSearchRules.TOP_SONGS)
        assertEquals(5 * 60_000L, LiveSearchRules.MEMO_TTL_MS)
        assertEquals(48, LiveSearchRules.SUGGESTION_MEMO)
        assertEquals(24, LiveSearchRules.RESULT_MEMO)
    }

    @Test
    fun `the same query typed differently has one key`() {
        assertEquals("beyonce", LiveSearchRules.key("  Beyoncé "))
        assertEquals("ac dc", LiveSearchRules.key("AC/DC"))
        assertEquals("bad bunny", LiveSearchRules.key("bad   bunny"))
        assertEquals("", LiveSearchRules.key("   "))
        assertEquals("", LiveSearchRules.key("!!"))
        // Scripts whose marks change the letter keep them.
        assertEquals("मेरा", LiveSearchRules.key("मेरा"))
    }

    @Test
    fun `ported - whitespace, accents, compatibility forms and punctuation fold like Levyra`() {
        assertEquals("geo lier", LiveSearchRules.key("  GEO   Lier "))
        assertEquals("abc", LiveSearchRules.key("ＡＢＣ"))
        assertEquals("istanbul", LiveSearchRules.key("İstanbul"))
        assertEquals("i p me", LiveSearchRules.key("I P' ME"))
        assertEquals("米津玄師", LiveSearchRules.key("米津玄師"))
        assertEquals("हिंदी", LiveSearchRules.key("हिंदी"))
    }

    @Test
    fun `ported - suggestions drop the typed query, duplicates and shown names, and respect the limit`() {
        val merged = LiveSearchRules.chips(
            query = "geolier",
            remote = listOf("Geolier", "geolier i p me", "GEOLIER I P' ME", "geolier sirio", " ", "geolier anna"),
            shownKeys = setOf("geolier sirio"),
        )
        assertEquals(listOf("geolier i p me", "geolier anna"), merged)
        assertEquals(listOf("song 1", "song 2", "song 3"), LiveSearchRules.chips("a b", (1..20).map { "song $it" }, limit = 3))
    }

    @Test
    fun `results start at two characters`() {
        assertFalse(LiveSearchRules.isSearchable("a"))
        assertFalse(LiveSearchRules.isSearchable(" a "))
        assertFalse(LiveSearchRules.isSearchable("!!"))
        assertTrue(LiveSearchRules.isSearchable("ab"))
        assertTrue(LiveSearchRules.isSearchable(" ab"))
    }

    @Test
    fun `a letter typed or deleted keeps the search related`() {
        assertTrue(LiveSearchRules.related("bea", "beat"))
        assertTrue(LiveSearchRules.related("beat", "bea"))
        assertFalse(LiveSearchRules.related("beat", "queen"))
        assertFalse(LiveSearchRules.related("", "queen"))
    }

    @Test
    fun `chips are at most six, never the query, never twice and never a name already shown`() {
        val chips = LiveSearchRules.chips(
            query = "beat",
            remote = listOf("Beat", "beatles", "Beatles ", "beat it", "beat it michael jackson", "beatbox", "beats", "beatriz", "beat saber"),
            shownKeys = setOf("beat it michael jackson"),
        )
        assertEquals(listOf("beatles", "beat it", "beatbox", "beats", "beatriz", "beat saber"), chips)
        assertEquals(6, chips.size)
    }

    @Test
    fun `the words not typed yet are the bold ones`() {
        val segments = LiveSearchRules.segments("beat", "beat it now")
        assertEquals(listOf(LiveSearchRules.Segment("beat ", false), LiveSearchRules.Segment("it now", true)), segments)
        assertEquals(listOf(LiveSearchRules.Segment("queen", true)), LiveSearchRules.segments("", "queen"))
    }

    @Test
    fun `an artist top result carries three of its songs, then the types in order`() {
        val top = artist("UCx", "Queen")
        val groups = listOf(
            listOf(top, song("s1", artistId = "UCx"), song("v1", artistId = "UCx", video = true), song("s2", artistId = "UCx")),
            listOf(song("s3"), song("s4", artistId = "UCx"), album("MPx"), playlist("PLx"), artist("UCy"), song("v2", video = true)),
        )
        val sections = LiveSearchRules.sections(groups, hideVideos = false)
        assertEquals(top, sections.top)
        // Songs before videos; every item once.
        assertEquals(listOf("s1", "s2", "s4"), sections.topSongs.map { it.id })
        assertEquals(listOf("UCy"), sections.artists.map { it.id })
        assertEquals(listOf("MPx"), sections.albums.map { it.id })
        assertEquals(listOf("PLx"), sections.playlists.map { it.id })
        assertEquals(listOf("s3"), sections.songs.map { it.id })
        assertEquals(listOf("v1", "v2"), sections.videos.map { it.id })
        assertEquals(sections.all().map { it.id }.distinct(), sections.all().map { it.id })
    }

    @Test
    fun `hidden videos are dropped from all, and a song top result has no song list`() {
        val groups = listOf(listOf(song("v0", video = true), song("s1"), album("MPx")))
        val sections = LiveSearchRules.sections(groups, hideVideos = true)
        assertEquals("s1", sections.top?.id)
        assertTrue(sections.topSongs.isEmpty())
        assertTrue(sections.videos.isEmpty())
        // The type chip still exists: the Vídeos chip ignores «Ocultar vídeos», as on the results page.
        assertTrue(LiveSearchRules.Type.VIDEOS in LiveSearchRules.types(groups))
        assertTrue(LiveSearchRules.Type.ARTISTS !in LiveSearchRules.types(groups))
    }

    private fun state(text: String, block: LiveSearchState.() -> LiveSearchState = { this }) =
        LiveSearchState(text = text, key = LiveSearchRules.key(text)).block()

    @Test
    fun `the suggestion items are shown at once, and the full search follows them (row 2287)`() {
        val provisional = state("queen") {
            copy(suggestions = LiveSuggestions("queen", listOf("queen bohemian rhapsody"), listOf(song("s1", "Bohemian Rhapsody"))))
        }
        val first = LiveSearchRules.view(provisional, hideVideos = false)
        assertTrue(first.provisional)
        assertEquals("s1", first.sections.top?.id)

        val full = provisional.copy(
            summary = SearchSummaryPage(listOf(SearchSummary("Top result", listOf(artist("UCq", "Queen"))))),
            summaryKey = "queen",
        )
        val second = LiveSearchRules.view(full, hideVideos = false)
        assertFalse(second.provisional)
        assertFalse(second.stale)
        assertEquals("s1", second.sections.top?.id)
        assertEquals(listOf("UCq"), second.sections.artists.map { it.id })
    }

    @Test
    fun `the previous results stay while a related query loads, and an unrelated one never shows them`() {
        val earlier = state("quee") {
            copy(summary = SearchSummaryPage(listOf(SearchSummary("Top result", listOf(artist("UCq", "Queen"))))), summaryKey = "quee")
        }
        val typed = earlier.copy(text = "queen", key = "queen")
        val view = LiveSearchRules.view(typed, hideVideos = false)
        assertTrue(view.stale)
        assertEquals("UCq", view.sections.top?.id)

        val other = earlier.copy(text = "abba", key = "abba")
        assertNull(LiveSearchRules.view(other, hideVideos = false).sections.top)

        // This query's full search failed: the earlier results go (no endless indicator over them); «Reintentar» shows instead.
        val failed = LiveSearchRules.view(typed.copy(failed = true), hideVideos = false)
        assertFalse(failed.stale)
        assertNull(failed.sections.top)
        val earlierItems = typed.copy(suggestions = LiveSuggestions("quee", emptyList(), listOf(song("s1"))), failed = true)
        assertFalse(LiveSearchRules.view(earlierItems, hideVideos = false).stale)
    }

    @Test
    fun `one letter shows no results, and history searches are not repeated as chips`() {
        val one = state("q") {
            copy(
                suggestions = LiveSuggestions("q", listOf("queen", "quevedo"), listOf(song("s1"))),
                history = listOf(SearchHistory(query = "Queen")),
            )
        }
        val view = LiveSearchRules.view(one, hideVideos = false)
        assertNull(view.sections.top)
        assertEquals(listOf("quevedo"), view.chips)
    }

    @Test
    fun `remembered answers expire after their time and the oldest goes first`() {
        var now = 0L
        val cache = LiveSearchRules.MemoCache<String>(maxEntries = 2, ttlMs = 1_000L, clock = { now })
        cache.put("a", "A")
        cache.put("b", "B")
        assertEquals("A", cache.get("a"))
        cache.put("c", "C")
        // «b» was the least recently used.
        assertNull(cache.get("b"))
        assertEquals(2, cache.size)
        now = 1_000L
        assertNull(cache.get("a"))
        cache.put("", "ignored")
        assertNull(cache.get(""))
    }
}

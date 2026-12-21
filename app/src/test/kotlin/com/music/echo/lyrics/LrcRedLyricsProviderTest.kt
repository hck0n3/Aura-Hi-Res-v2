package iad1tya.echo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1190 (owner 2026-12-13: «lrc.red, otro proveedor de letras que usan SimpMusic y Metrolist… hazlo»).
 * Fixtures captured from lrc.red on 2026-12-13 and trimmed: `GET https://lrc.red/api/v1?q=Bohemian Rhapsody Queen`
 * (four of its twenty hits) and `GET https://lrc.red/s/GBUM71029604.ttml` (its head and first two lines).
 */
class LrcRedLyricsProviderTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/lrc_red/$name")) { "missing fixture $name" }.readText()

    private val search by lazy { fixture("search_bohemian_rhapsody.json") }
    private val studioUrl = "https://lrc.red/s/GBUM71029604.ttml"

    @Test
    fun `word-timed TTML reaches the lyrics entries with its word timings and singer`() {
        val lrc = LrcRedLyricsProvider.ttmlToLrc(fixture("GBUM71029604_first_two_lines.ttml"))
        assertNotNull(lrc)
        // LyricsHelper ranks a result as synced only when it opens with a timestamp.
        assertTrue(lrc!!, lrc.startsWith("[00:00.00]"))

        val entries = LyricsUtils.parseLyrics(lrc)
        // The carrier keeps centiseconds: 3.725 s is written [00:03.72].
        assertEquals(listOf(0L, 3720L), entries.map { it.time })
        assertEquals("Is this the real life?", entries[0].text)
        assertEquals("v1", entries[0].agent)

        val first = entries[0].words!!
        assertEquals(listOf("Is", "this", "the", "real", "life?"), first.map { it.text })
        assertEquals(2.057, first[4].startTime, 0.001)
        assertEquals(2.906, first[4].endTime, 0.001)

        // Syllable spans with nothing between them are one word: fan|ta|sy? -> fantasy?, 4.891 to 6.373.
        val second = entries[1].words!!
        assertEquals(listOf("Is", "this", "just", "fantasy?"), second.map { it.text })
        assertEquals(4.891, second[3].startTime, 0.001)
        assertEquals(6.373, second[3].endTime, 0.001)
        (first + second).zipWithNext().forEach { (a, b) -> assertTrue("timings go backwards", b.startTime >= a.startTime) }
    }

    @Test
    fun `line-timed TTML comes out as line-synced lyrics without word timings`() {
        // The shape Metrolist's test serves for a "line" hit; not captured from lrc.red.
        val ttml =
            """<tt xmlns="http://www.w3.org/ns/ttml"><body><div><p begin="0.500" end="3.000">First line</p><p begin="1:02.250" end="1:05.000">Second line</p></div></body></tt>"""
        val entries = LyricsUtils.parseLyrics(LrcRedLyricsProvider.ttmlToLrc(ttml)!!)
        assertEquals(listOf(500L, 62250L), entries.map { it.time })
        assertEquals(listOf("First line", "Second line"), entries.map { it.text })
        assertTrue(entries.all { it.words.isNullOrEmpty() })
    }

    @Test
    fun `TTML without lines is a miss`() {
        assertNull(LrcRedLyricsProvider.ttmlToLrc("""<tt xmlns="http://www.w3.org/ns/ttml"><body/></tt>"""))
        assertNull(LrcRedLyricsProvider.ttmlToLrc("not xml"))
    }

    @Test
    fun `the studio recording is picked, not the live cut, the a cappella mix or another song`() {
        assertEquals(listOf(studioUrl), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 357))
        // Live Killers (352 s) is 3 s from this length, closer than the studio's 5 s, and still loses on its name.
        assertEquals(listOf(studioUrl), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 349))
        assertEquals(
            listOf("https://lrc.red/s/GBCEG0100046.ttml"),
            LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody (Live)", "Queen", 352),
        )
        // A remaster mark on their side is not another recording.
        assertEquals(
            listOf("https://lrc.red/s/GBUM71805978.ttml"),
            LrcRedLyricsProvider.pickLyricsUrls(search, "I Want To Break Free", "Queen", 223),
        )
    }

    @Test
    fun `remaster marks are ignored on both sides, with the year before or after, a bracket or a dash`() {
        fun hit(title: String) =
            """{"results":[{"artist_name":"A","track_name":"$title","duration":200,"lyricsUrl":"https://lrc.red/s/1.ttml","timing_type":"word"}]}"""
        val url = listOf("https://lrc.red/s/1.ttml")
        listOf("Song (2011 Remaster)", "Song - Remastered 2011", "Song - 2009 Digital Remaster", "Song [Remastered]", "Song")
            .forEach { theirs ->
                assertEquals(theirs, url, LrcRedLyricsProvider.pickLyricsUrls(hit(theirs), "Song (Remastered 2011)", "A", 200))
                assertEquals(theirs, url, LrcRedLyricsProvider.pickLyricsUrls(hit(theirs), "Song", "A", 200))
            }
        // A bracket that says more than the remaster still names another recording.
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls(hit("Song (Live / Remastered 2011)"), "Song", "A", 200))
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls(hit("Song - Live"), "Song", "A", 200))
    }

    @Test
    fun `a length more than 10 seconds off is rejected`() {
        assertEquals(listOf(studioUrl), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 367))
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 368))
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 340))
        assertEquals(
            "no length on our side: the name decides",
            listOf(studioUrl),
            LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen", 0),
        )
    }

    @Test
    fun `another artist's song of the same name is rejected`() {
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Panic! At The Disco", 357))
        assertEquals(listOf(studioUrl), LrcRedLyricsProvider.pickLyricsUrls(search, "Bohemian Rhapsody", "Queen & David Bowie", 357))
    }

    @Test
    fun `only lrc red's own URLs and timed hits are kept, word-timed first within the same recording`() {
        val body =
            """
            {"results":[
              {"artist_name":"A","track_name":"Song","duration":200,"lyricsUrl":"https://example.com/s/1.ttml","timing_type":"word"},
              {"artist_name":"A","track_name":"Song","duration":200,"lyricsUrl":"https://lrc.red/s/2.ttml","timing_type":"none"},
              {"artist_name":"A","track_name":"Song","duration":200,"lyricsUrl":"https://lrc.red/s/3.ttml","timing_type":"line"},
              {"artist_name":"A","track_name":"Song","duration":201.5,"lyricsUrl":"/s/4.ttml","timing_type":"word"},
              {"artist_name":"A","track_name":"Song","duration":195,"lyricsUrl":"https://lrc.red/s/5.ttml","timing_type":"word"}
            ]}
            """.trimIndent()
        assertEquals(
            listOf("https://lrc.red/s/4.ttml", "https://lrc.red/s/3.ttml"),
            LrcRedLyricsProvider.pickLyricsUrls(body, "Song", "A", 200),
        )
        assertEquals(emptyList<String>(), LrcRedLyricsProvider.pickLyricsUrls("""{"results":[]}""", "Song", "A", 200))
    }

    // Row 1210 changed this pin by the owner's order («QUIERO QUE LA PRIORIDAD SEA EL NUEVO PROVEEDOR DE SIMPMUSIC»): lrc.red
    // moved from right after the word-synced providers to first. Owner 2026-12-21 («de primero a SimpMusic»): second, after SimpMusic.
    @Test
    fun `lrc red is on by default, right after SimpMusic`() {
        val order = LyricsProviderRegistry.getDefaultProviderOrder()
        assertEquals(1, order.indexOf("LrcRed"))
        assertEquals(0, order.indexOf("SimpMusic"))
        assertTrue(order.indexOf("LrcRed") < order.indexOf("Kugou"))
        assertTrue(order.indexOf("LrcRed") < order.indexOf("YouTubeMusic"))
        assertEquals("lrc.red", LyricsProviderRegistry.getDisplayName("LrcRed"))
        assertEquals("lrc.red", LyricsProviderRegistry.getProviderByName("LrcRed")?.name)
    }

    /** True when [name] would be eager in LyricsHelper.searchProviders: not in its lazy last-resort tail. */
    private fun isEagerInHelper(order: List<String>, disabled: Set<String>, name: String): Boolean {
        val asked = order.filter { it !in disabled }
        val trailing = asked.asReversed().takeWhile { it in LyricsHelper.LAST_RESORT_PROVIDERS }.size
        val lazyFrom = asked.size - maxOf(2, trailing).coerceAtMost(asked.size - 1)
        return asked.indexOf(name) in 0 until lazyFrom
    }

    // Row 1210: lrc.red led the default order, so it led an order saved before it too. Owner 2026-12-21: SimpMusic leads now,
    // so lrc.red goes right after it.
    @Test
    fun `an order saved before lrc red puts it right after SimpMusic and keeps it eager`() {
        // What the priority dialog writes: the enabled providers in the user's order, then the rest (disabled ones
        // and the ones it cannot drag). Spotify (off by default) and the subtitles are off; Aura Hi-Res is always on.
        val saved = "BetterLyrics,LrcLib,SimpMusic,YouLyPlus,Kugou,Limusic,Netease,QQMusic,Paxsenix,Unison," +
            "Spotify,YouTubeSubtitle,YouTubeMusic"
        val disabled = setOf("Spotify", "YouTubeSubtitle")
        val order = LyricsProviderRegistry.deserializeProviderOrder(saved) { it !in disabled }
        assertEquals(order.indexOf("SimpMusic") + 1, order.indexOf("LrcRed"))
        // The user's own order is otherwise untouched.
        assertEquals(saved.split(","), order.filter { it != "LrcRed" })
        assertTrue(isEagerInHelper(order, disabled, "LrcRed"))
    }

    // Row 1210: first, whatever is disabled (was: right after the nearest enabled provider ahead of it, YouLyPlus).
    @Test
    fun `with SimpMusic disabled, lrc red still goes first, not after Unison`() {
        // The dialog saves a disabled SimpMusic after Unison, with the rest.
        val saved = "LrcLib,BetterLyrics,YouLyPlus,Kugou,Limusic,Netease,QQMusic,Paxsenix,Unison," +
            "SimpMusic,Spotify,YouTubeSubtitle,YouTubeMusic"
        val disabled = setOf("SimpMusic", "Spotify", "YouTubeSubtitle")
        // As LyricsHelper asks (Aura Hi-Res counts as enabled) and as the dialog asks (only its draggable ones).
        val dialogEnabled = setOf("LrcLib", "BetterLyrics", "YouLyPlus", "Kugou", "Limusic", "Netease", "QQMusic", "Paxsenix", "Unison", "LrcRed")
        listOf<(String) -> Boolean>({ it !in disabled }, { it in dialogEnabled }).forEach { isEnabled ->
            val order = LyricsProviderRegistry.deserializeProviderOrder(saved, isEnabled)
            assertEquals(0, order.indexOf("LrcRed"))
            assertEquals(saved.split(","), order.filter { it != "LrcRed" })
            assertTrue(isEagerInHelper(order, disabled, "LrcRed"))
        }
        // SimpMusic enabled but dragged below Unison: still not into the last two asked.
        val dragged = LyricsProviderRegistry.deserializeProviderOrder(saved) { it !in setOf("Spotify", "YouTubeSubtitle") }
        assertTrue(isEagerInHelper(dragged, setOf("Spotify", "YouTubeSubtitle"), "LrcRed"))
    }
}

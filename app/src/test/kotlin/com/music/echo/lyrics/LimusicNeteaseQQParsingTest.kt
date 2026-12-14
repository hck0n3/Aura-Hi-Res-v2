package iad1tya.echo.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/**
 * The pure halves of the Limusic, Netease and QQ Music providers (adapted from SimoHypers/limusic):
 * their answers, in the shapes limusic parses, must come out as text [LyricsUtils.parseLyrics] reads as
 * synced lines, with Limusic's word timings, singers and background vocals intact.
 */
class LimusicNeteaseQQParsingTest {
    /** limusic's own fixture (`limusic_answer_keeps_singers_and_ignores_what_it_does_not_know`). */
    private val limusicAnswer =
        """
        {"video_id":"FkxEE7wZ83c","origin":"community","revision":3,"lines":[
          {"time_ms":1000,"end_time_ms":2500,"text":"Baby love","agent":"v1","words":[
            {"text":"Baby ","start_ms":1000,"end_ms":1500,"bg":false},
            {"text":"love","start_ms":1500,"end_ms":2500,"bg":true}]},
          {"time_ms":3000,"text":"(oh)","agent":"v2","romanized":"oh"}],
          "singers":{"v1":"Lady Gaga"}}
        """.trimIndent()

    @Test
    fun `limusic words, singers and background vocals reach the lyrics entries`() {
        val lrc = LimusicLyricsProvider.parse(limusicAnswer)
        assertNotNull(lrc)
        val entries = LyricsUtils.parseLyrics(lrc!!)
        assertEquals(3, entries.size)

        val lead = entries[0]
        assertEquals(1000L, lead.time)
        assertEquals("Baby", lead.text)
        assertEquals("v1", lead.agent)
        val leadWords = lead.words!!
        assertEquals(1, leadWords.size)
        assertEquals("Baby", leadWords[0].text)
        assertEquals(1.0, leadWords[0].startTime, 0.001)
        assertEquals(1.5, leadWords[0].endTime, 0.001)

        val back = entries[1]
        assertEquals(1500L, back.time)
        assertEquals("love", back.text)
        assertTrue(back.isBackground)
        assertEquals(2.5, back.words!!.single().endTime, 0.001)

        val second = entries[2]
        assertEquals(3000L, second.time)
        assertEquals("(oh)", second.text)
        assertEquals("v2", second.agent)
        assertNull(second.words)
    }

    @Test
    fun `limusic instrumental or empty answers are a miss`() {
        assertNull(LimusicLyricsProvider.parse("""{"origin":"community","lines":[],"instrumental":true}"""))
        assertNull(LimusicLyricsProvider.parse("""{"origin":"community","lines":[]}"""))
    }

    @Test
    fun `limusic lines without times come back as plain text`() {
        val plain = LimusicLyricsProvider.parse("""{"lines":[{"text":"one"},{"text":" "},{"text":"two"}]}""")
        assertEquals("one\ntwo", plain)
    }

    @Test
    fun `netease picks the search hit closest in length`() {
        val search =
            """
            {"result":{"songs":[
              {"id":1001,"name":"x","duration":263000},
              {"id":1002,"name":"x","duration":233700},
              {"id":1003,"name":"x","duration":231000}]},"code":200}
            """.trimIndent()
        assertEquals(1002L, NeteaseLyricsProvider.pickSongId(search, 234, "x", "y"))
        assertEquals("no length on our side: the first hit stands", 1001L, NeteaseLyricsProvider.pickSongId(search, -1, "x", "y"))
        assertNull("every hit too far off", NeteaseLyricsProvider.pickSongId(search, 300, "x", "y"))
        assertNull(NeteaseLyricsProvider.pickSongId("""{"result":{"songCount":0},"code":200}""", 234, "x", "y"))
    }

    @Test
    fun `netease lyric keeps only the timed lines so it reads as synced`() {
        val body =
            """
            {"lrc":{"version":3,"lyric":"{\"t\":0,\"c\":[{\"tx\":\"credits\"}]}\n[ti:x]\n[00:01.50]First line\n[00:04.000]Second line\n"},"code":200}
            """.trimIndent()
        val lrc = NeteaseLyricsProvider.lyricFrom(body)
        assertEquals("[00:01.50]First line\n[00:04.000]Second line", lrc)
        val entries = LyricsUtils.parseLyrics(lrc!!)
        assertEquals(listOf(1500L, 4000L), entries.map { it.time })
        assertNull(NeteaseLyricsProvider.lyricFrom("""{"nolyric":true,"code":200}"""))
    }

    @Test
    fun `qq takes alphanumeric mids from the suggestions and matches by interval`() {
        val smartbox =
            """{"code":0,"data":{"song":{"count":3,"itemlist":[{"mid":"001abc","name":"x"},{"mid":"bad/mid"},{"mid":"002def"}]}}}"""
        assertEquals(listOf("001abc", "002def"), QQMusicLyricsProvider.songMids(smartbox))
        assertEquals(emptyList<String>(), QQMusicLyricsProvider.songMids("""{"code":0,"data":{}}"""))

        val detail = """{"code":0,"data":[{"mid":"001abc","name":"x","interval":263},{"mid":"002def","name":"x","interval":233}]}"""
        assertEquals("002def", QQMusicLyricsProvider.pickMid(detail, 234, "x", "y"))
        assertEquals("001abc", QQMusicLyricsProvider.pickMid(detail, 0, "x", "y"))
        assertNull(QQMusicLyricsProvider.pickMid(detail, 400, "x", "y"))
    }

    @Test
    fun `qq lyric is read plain or base64`() {
        val lrc = "[ti:x]\n[ar:y]\n[00:02.00]Hello\n[00:05.25]World"
        val plain = """{"retcode":0,"code":0,"lyric":"${lrc.replace("\n", "\\n")}"}"""
        val encoded = """{"retcode":0,"code":0,"lyric":"${Base64.getEncoder().encodeToString(lrc.toByteArray())}"}"""
        val expected = "[00:02.00]Hello\n[00:05.25]World"
        assertEquals(expected, QQMusicLyricsProvider.lyricFrom(plain))
        assertEquals(expected, QQMusicLyricsProvider.lyricFrom(encoded))
        assertNull(QQMusicLyricsProvider.lyricFrom("""{"retcode":-1901,"code":-1901}"""))
    }

    @Test
    fun `a saved order from before these providers still asks them, ahead of the lazy tail`() {
        val old = "LrcLib,BetterLyrics,YouLyPlus,SimpMusic,Kugou,Spotify,YouTubeSubtitle,YouTubeMusic,Paxsenix,Unison"
        val order = LyricsProviderRegistry.deserializeProviderOrder(old)
        assertTrue(order.containsAll(listOf("Limusic", "Netease", "QQMusic")))
        assertEquals(listOf("Paxsenix", "Unison"), order.takeLast(2))
        // Row 1210 changed this pin by the owner's order: the default no longer keeps LrcLib first, so the user's own order
        // (LrcLib first) is what reading it keeps; Netease and QQ Music still join the lazy tail.
        assertEquals(listOf("Netease", "QQMusic", "Paxsenix", "Unison"), order.takeLast(4))
        // …and the one-time migration of that saved order gives exactly today's default.
        assertEquals(LyricsProviderRegistry.getDefaultProviderOrder(), LyricsProviderRegistry.wordFirstOrder(old).split(","))
    }
}

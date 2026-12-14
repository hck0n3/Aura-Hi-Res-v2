package iad1tya.echo.music.lyrics

import iad1tya.echo.music.db.entities.LyricsEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1233 (owner 2026-12-14: «Las letras de algunas canciones no coinciden por favor soluciona eso sí no hay letra para la
 * canción que la busque en los demás proveedores y si no hay que no ponga y listo»): a provider's search hit only reaches the
 * race when it is the playing song ([LyricsSongMatch]); a rejected hit is a miss, so the others are asked, and with none left
 * there are no lyrics.
 */
class LyricsSongMatchGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun src(path: String): String =
        File(root, path).also { assertTrue("$path moved", it.isFile) }.readText()

    private fun app(path: String) = src("app/src/main/kotlin/com/music/echo/$path")

    @Test
    fun `the same song passes, another song of the same length does not`() {
        assertTrue(LyricsSongMatch.isSameSong("Bohemian Rhapsody", "Queen", 357, "Bohemian Rhapsody", "Queen", 357.0))
        // The reported bug: same title, same length, another artist.
        assertFalse(LyricsSongMatch.isSameSong("Alone", "Halsey", 200, "Alone", "Marshmello", 201.0))
        // Same artist and length, another title.
        assertFalse(LyricsSongMatch.isSameSong("Alone", "Halsey", 200, "Alone Again", "Halsey", 200.0))
        // A hit without a title is not this song.
        assertFalse(LyricsSongMatch.isSameSong("Song", "A", 200, null, "A", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("", "A", 200, "", "A", 200.0))
    }

    @Test
    fun `another recording never matches`() {
        assertFalse(LyricsSongMatch.isSameSong("Song (Live)", "A", 200, "Song", "A", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("Song", "A", 200, "Song (Live)", "A", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("Song", "A", 200, "Song (Remix)", "A", 200.0))
    }

    @Test
    fun `length decides only when both sides know it, within 10 seconds`() {
        assertTrue(LyricsSongMatch.isSameSong("Song", "A", 200, "Song", "A", 210.0))
        assertFalse(LyricsSongMatch.isSameSong("Song", "A", 200, "Song", "A", 211.0))
        assertTrue(LyricsSongMatch.isSameSong("Song", "A", 0, "Song", "A", 400.0))
        assertTrue(LyricsSongMatch.isSameSong("Song", "A", 200, "Song", "A", null))
        assertTrue(LyricsSongMatch.isSameSong("Song", "A", 200, "Song", null, 200.0))
    }

    @Test
    fun `case, accents, apostrophes, video tags, credits and remaster marks do not count`() {
        assertTrue(LyricsSongMatch.isSameSong("Canción", "Ana", 200, "CANCION", "ana", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Don't Stop Me Now", "Queen", 209, "Dont Stop Me Now", "Queen", 209.0))
        assertTrue(LyricsSongMatch.isSameSong("Don’t Stop Me Now", "Queen", 209, "Don't Stop Me Now", "Queen", 209.0))
        assertTrue(LyricsSongMatch.isSameSong("Song (Official Video)", "A", 200, "Song", "A", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Song (feat. B)", "A", 200, "Song", "B, A", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Song", "A", 200, "Song (Remastered 2011)", "A", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Bohemian Rhapsody", "Queen & David Bowie", 357, "Bohemian Rhapsody", "Queen", 357.0))
    }

    @Test
    fun `netease no longer takes another artist's song because its length is closest`() {
        val search =
            """
            {"result":{"songs":[
              {"id":1,"name":"Alone","artists":[{"name":"Marshmello"}],"duration":200000},
              {"id":2,"name":"Alone","artists":[{"name":"Halsey"}],"duration":205000},
              {"id":3,"name":"Alone (Live)","artists":[{"name":"Halsey"}],"duration":200000}]},"code":200}
            """.trimIndent()
        assertEquals(2L, NeteaseLyricsProvider.pickSongId(search, 200, "Alone", "Halsey"))
        assertNull(NeteaseLyricsProvider.pickSongId(search, 200, "Alone", "Someone Else"))
    }

    @Test
    fun `qq music no longer takes another artist's song because its length is closest`() {
        val detail =
            """{"code":0,"data":[{"mid":"001abc","name":"Hello","singer":[{"name":"Adele"}],"interval":295},""" +
                """{"mid":"002def","name":"Hello","singer":[{"name":"Lionel Richie"}],"interval":248}]}"""
        assertEquals("002def", QQMusicLyricsProvider.pickMid(detail, 250, "Hello", "Lionel Richie"))
        assertNull(QQMusicLyricsProvider.pickMid(detail, 295, "Hello", "Lionel Richie"))
        assertNull(QQMusicLyricsProvider.pickMid(detail, 248, "Hello (Live)", "Lionel Richie"))
    }

    @Test
    fun `qq music compares the title, which carries the version, and the name only when there is no title`() {
        // fcg_play_single_song: `name` leaves the version out, `title` keeps it (measured in review of row 1233).
        val detail =
            """{"code":0,"data":[{"mid":"001rmx","name":"Despacito","title":"Despacito (Remix)","singer":[{"name":"Luis Fonsi"}],"interval":228},""" +
                """{"mid":"002liv","name":"Hello","title":"Hello (Live)","singer":[{"name":"Adele"}],"interval":300}]}"""
        assertNull(QQMusicLyricsProvider.pickMid(detail, 228, "Despacito", "Luis Fonsi"))
        assertEquals("001rmx", QQMusicLyricsProvider.pickMid(detail, 228, "Despacito (Remix)", "Luis Fonsi"))
        assertEquals("002liv", QQMusicLyricsProvider.pickMid(detail, 300, "Hello (Live)", "Adele"))
        assertNull(QQMusicLyricsProvider.pickMid(detail, 300, "Hello", "Adele"))
        val noTitle =
            """{"code":0,"data":[{"mid":"003abc","name":"Hello","singer":[{"name":"Adele"}],"interval":295},""" +
                """{"mid":"004def","name":"Hello","title":"","singer":[{"name":"Adele"}],"interval":250}]}"""
        assertEquals("003abc", QQMusicLyricsProvider.pickMid(noTitle, 295, "Hello", "Adele"))
        assertEquals("004def", QQMusicLyricsProvider.pickMid(noTitle, 250, "Hello", "Adele"))
    }

    @Test
    fun `the manual search panel of netease and qq lists the closest hit unchecked, as before row 1233`() {
        val search = """{"result":{"songs":[{"id":7,"name":"Alone","artists":[{"name":"Marshmello"}],"duration":200000}]},"code":200}"""
        assertEquals(7L, NeteaseLyricsProvider.pickSongId(search, 200, "Alone", "Halsey", check = null))
        val detail = """{"code":0,"data":[{"mid":"001abc","name":"Hello","singer":[{"name":"Adele"}],"interval":295}]}"""
        assertEquals("001abc", QQMusicLyricsProvider.pickMid(detail, 295, "Hello", "Lionel Richie", check = null))
        listOf("NeteaseLyricsProvider.kt", "QQMusicLyricsProvider.kt").forEach {
            val provider = app("lyrics/$it")
            assertTrue(it, provider.contains("return lyricsFor(title, artist, duration, check).let(check::verdict)\n"))
            assertTrue(
                it,
                provider.contains(
                    "        lyricsFor(title, artist, duration, check = null)\n" +
                        "            .onFailure { e -> Timber.tag(name).d(\"Lyrics fetch failed: ${'$'}{e.message}\") }\n" +
                        "            .onSuccess(callback)\n",
                ),
            )
            assertTrue(it, provider.contains("check == null || check.accepts("))
        }
    }

    @Test
    fun `a rejected hit lets the other providers answer, and with none left there are no lyrics`() = runBlocking {
        val line = "[00:01.00]Hello world\n[00:03.00]Again"
        fun miss() = LyricsProviderRace.Entry(priority = false, wordCapable = true, lazy = false) {
            Result.failure(LyricsSourceMiss("No Netease match"))
        }
        val found = LyricsProviderRace.Entry(priority = false, wordCapable = false, lazy = false) { Result.success(line) }
        assertEquals(LyricsProviderRace.Pick(1, line), LyricsProviderRace.pick(listOf(miss(), found), 1_000))
        assertNull(LyricsProviderRace.pick(listOf(miss(), miss()), 1_000))
    }

    @Test
    fun `a youtube title that opens with the playing artist is the song, any other prefix is not stripped`() {
        assertTrue(LyricsSongMatch.isSameSong("Queen - Bohemian Rhapsody (Video Oficial)", "Queen", 357, "Bohemian Rhapsody", "Queen", 357.0))
        assertTrue(LyricsSongMatch.isSameSong("Bohemian Rhapsody", "Queen", 357, "Queen - Bohemian Rhapsody", "Queen", 357.0))
        assertFalse(LyricsSongMatch.isSameSong("Live - Bohemian Rhapsody", "Queen", 357, "Bohemian Rhapsody", "Queen", 357.0))
        assertFalse(LyricsSongMatch.isSameSong("Bohemian Rhapsody", "Queen", 357, "Freddie - Bohemian Rhapsody", "Queen", 357.0))
    }

    @Test
    fun `a leading credit of the hit's artists is not the title either`() {
        // Review of row 1233. An untagged local file «Adele - Hello.mp3»: no artist, or the scanner's unknown artist.
        assertTrue(LyricsSongMatch.isSameSong("Adele - Hello", "", 295, "Hello", "Adele", 295.0))
        val before = LyricsSongMatch.unknownArtistName
        try {
            LyricsSongMatch.unknownArtistName = "Artista desconocido"
            assertTrue(LyricsSongMatch.isSameSong("Adele - Hello", "Artista desconocido", 295, "Hello", "Adele", 295.0))
            assertFalse(LyricsSongMatch.isSameSong("Adele - Hello", "Artista desconocido", 295, "Hello", "Lionel Richie", 295.0))
        } finally {
            LyricsSongMatch.unknownArtistName = before
        }
        // A channel upload: the channel is our artist, the title names the singer.
        assertTrue(LyricsSongMatch.isSameSong("Adele - Hello (Lyrics)", "7clouds", 295, "Hello", "Adele", 295.0))
        assertFalse(LyricsSongMatch.isSameSong("Adele - Hello (Lyrics)", "7clouds", 295, "Hello", "Lionel Richie", 295.0))
        assertFalse(LyricsSongMatch.isSameSong("Adele - Hello (Lyrics)", "7clouds", 295, "Someone Like You", "Adele", 295.0))
        // Several credited artists before the dash.
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny x Jhay Cortez - Dákiti (Video Oficial)", "Bad Bunny", 205, "Dákiti", "Bad Bunny", 205.0))
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny x Jhay Cortez - Dákiti (Video Oficial)", "Bad Bunny Music", 205, "Dakiti", "Bad Bunny, Jhay Cortez", 205.0))
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny ft. Jhay Cortez - Dakiti", "Bad Bunny", 205, "Dakiti", "Bad Bunny", 205.0))
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny featuring Jhay Cortez - Dakiti", "", 205, "Dakiti", "Jhay Cortez", 205.0))
        assertTrue(LyricsSongMatch.isSameSong("Simon and Garfunkel - The Boxer", "", 308, "The Boxer", "Simon & Garfunkel", 308.0))
        assertTrue(LyricsSongMatch.isSameSong("Simon y Garfunkel - The Boxer", "", 308, "The Boxer", "Simon and Garfunkel", 308.0))
        // A different song by the credited artist is still another song.
        assertFalse(LyricsSongMatch.isSameSong("Bad Bunny ft. Jhay Cortez - Dakiti", "Bad Bunny", 205, "Yo Perreo Sola", "Bad Bunny", 205.0))
        // The artist check is waived only when the credit names an artist of the HIT, not one of ours (review 7).
        assertFalse(LyricsSongMatch.isSameSong("Adele - Hello", "Adele", 295, "Hello", "Lionel Richie", 295.0))
    }

    @Test
    fun `artist names are compared by whole words, not by letters inside another name`() {
        // Review 7 of row 1233.
        assertFalse(LyricsSongMatch.isSameSong("Song", "Eve", 200, "Song", "Steve Aoki", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("Song", "Sia", 200, "Song", "Asia", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("Song", "X", 200, "Song", "Xavier", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Despacito", "Daddy Yankee", 228, "Despacito", "Luis Fonsi, Daddy Yankee", 228.0))
        assertTrue(LyricsSongMatch.isSameSong("Despacito", "Luis Fonsi feat. Daddy Yankee", 228, "Despacito", "Daddy Yankee", 228.0))
        assertTrue(LyricsSongMatch.isSameSong("Blinding Lights", "Weeknd", 200, "Blinding Lights", "The Weeknd", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Bohemian Rhapsody", "Queen & David Bowie", 357, "Bohemian Rhapsody", "Queen", 357.0))
    }

    @Test
    fun `common video titles are the song, and another song is still rejected`() {
        // Review 7 of row 1233: «–»/«—» before the title, [Official MV], a bare M/V, quotes, Letra/Lyrics.
        assertTrue(LyricsSongMatch.isSameSong("Imagine Dragons – Believer (Official Video)", "Imagine Dragons", 204, "Believer", "Imagine Dragons", 204.0))
        assertTrue(LyricsSongMatch.isSameSong("Imagine Dragons — Believer", "", 204, "Believer", "Imagine Dragons", 204.0))
        assertTrue(LyricsSongMatch.isSameSong("IU - Blueming [Official MV]", "IU", 217, "Blueming", "IU", 217.0))
        assertTrue(LyricsSongMatch.isSameSong("IU - Blueming (Official MV)", "IU", 217, "Blueming", "IU", 217.0))
        assertTrue(LyricsSongMatch.isSameSong("BLACKPINK - 'How You Like That' M/V", "BLACKPINK", 182, "How You Like That", "BLACKPINK", 182.0))
        assertTrue(LyricsSongMatch.isSameSong("BLACKPINK - “How You Like That” MV", "BLACKPINK", 182, "How You Like That", "BLACKPINK", 182.0))
        assertTrue(LyricsSongMatch.isSameSong("BLACKPINK - ‘How You Like That’", "BLACKPINK", 182, "How You Like That", "BLACKPINK", 182.0))
        assertTrue(LyricsSongMatch.isSameSong("BLACKPINK - \"How You Like That\"", "BLACKPINK", 182, "How You Like That", "BLACKPINK", 182.0))
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny - DÁKITI (Letra/Lyrics)", "Bad Bunny", 205, "Dakiti", "Bad Bunny", 205.0))
        assertTrue(LyricsSongMatch.isSameSong("Bad Bunny - DÁKITI (Lyrics/Letra)", "Bad Bunny", 205, "Dakiti", "Bad Bunny", 205.0))
        assertFalse(LyricsSongMatch.isSameSong("Imagine Dragons – Believer (Official Video)", "Imagine Dragons", 204, "Thunder", "Imagine Dragons", 204.0))
        assertFalse(LyricsSongMatch.isSameSong("IU - Blueming [Official MV]", "IU", 217, "Palette", "IU", 217.0))
        assertFalse(LyricsSongMatch.isSameSong("BLACKPINK - 'How You Like That' M/V", "BLACKPINK", 182, "Kill This Love", "BLACKPINK", 182.0))
        assertFalse(LyricsSongMatch.isSameSong("Bad Bunny - DÁKITI (Letra/Lyrics)", "Bad Bunny", 205, "Yo Perreo Sola", "Bad Bunny", 205.0))
        // A prefix that names nobody is still part of the title, with any dash.
        assertFalse(LyricsSongMatch.isSameSong("Live – Believer", "Imagine Dragons", 204, "Believer", "Imagine Dragons", 204.0))
    }

    @Test
    fun `official tags without a separator and label uploads with a quoted title are the song`() {
        // Review 8 of row 1233; each case has a negative with another song of the same artist.
        assertTrue(LyricsSongMatch.isSameSong("BLACKPINK - 'Pink Venom' Official MV", "BLACKPINK", 200, "Pink Venom", "BLACKPINK", 200.0))
        assertFalse(LyricsSongMatch.isSameSong("BLACKPINK - 'Pink Venom' Official MV", "BLACKPINK", 200, "Shut Down", "BLACKPINK", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("(G)I-DLE - 'TOMBOY' Official Music Video", "(G)I-DLE", 174, "TOMBOY", "(G)I-DLE", 174.0))
        assertFalse(LyricsSongMatch.isSameSong("(G)I-DLE - 'TOMBOY' Official Music Video", "(G)I-DLE", 174, "Nxde", "(G)I-DLE", 174.0))
        assertTrue(LyricsSongMatch.isSameSong("Ozuna - Taki Taki (Video Lyric)", "Ozuna", 212, "Taki Taki", "Ozuna", 212.0))
        assertFalse(LyricsSongMatch.isSameSong("Ozuna - Taki Taki (Video Lyric)", "Ozuna", 212, "Baila Baila Baila", "Ozuna", 212.0))
        assertTrue(LyricsSongMatch.isSameSong("SEVENTEEN (세븐틴) 'HOT' Official MV", "SEVENTEEN", 196, "HOT", "SEVENTEEN", 196.0))
        assertFalse(LyricsSongMatch.isSameSong("SEVENTEEN (세븐틴) 'HOT' Official MV", "SEVENTEEN", 196, "Darl+ing", "SEVENTEEN", 196.0))
        assertTrue(LyricsSongMatch.isSameSong("NewJeans (뉴진스) 'Hype Boy' Official MV", "HYBE LABELS", 179, "Hype Boy", "NewJeans", 179.0))
        assertFalse(LyricsSongMatch.isSameSong("NewJeans (뉴진스) 'Hype Boy' Official MV", "HYBE LABELS", 179, "Attention", "NewJeans", 179.0))
        assertTrue(LyricsSongMatch.isSameSong("TWICE \"FANCY\" M/V", "TWICE", 213, "FANCY", "TWICE", 213.0))
        assertFalse(LyricsSongMatch.isSameSong("TWICE \"FANCY\" M/V", "TWICE", 213, "What is Love?", "TWICE", 213.0))
        assertTrue(LyricsSongMatch.isSameSong("TWICE “FANCY” M/V", "", 213, "FANCY", "TWICE", 213.0))
        assertTrue(LyricsSongMatch.isSameSong("TWICE ‘FANCY’", "TWICE", 213, "FANCY", "TWICE", 213.0))
        // The quoted form needs a name that credits an artist, and nothing but video tags after the quote.
        assertFalse(LyricsSongMatch.isSameSong("Someone 'HOT' Official MV", "Someone", 196, "HOT", "SEVENTEEN", 196.0))
        assertFalse(LyricsSongMatch.isSameSong("SEVENTEEN 'HOT' (Live)", "SEVENTEEN", 196, "HOT", "SEVENTEEN", 196.0))
        // A label credit only waives the artist check when it names the hit's artist.
        assertFalse(LyricsSongMatch.isSameSong("TWICE \"FANCY\" M/V", "TWICE", 213, "FANCY", "Someone Else", 213.0))
    }

    @Test
    fun `featuring credits and more video tags do not count`() {
        // Review of row 1233.
        assertTrue(LyricsSongMatch.isSameSong("Song (featuring B)", "A", 200, "Song", "A", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Song featuring B", "A", 200, "Song", "A featuring B", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Song", "A featuring B", 200, "Song", "B", 200.0))
        assertTrue(LyricsSongMatch.isSameSong("Hello (Official HD Video)", "Adele", 295, "Hello", "Adele", 295.0))
        assertTrue(LyricsSongMatch.isSameSong("Hello (Official Video HD)", "Adele", 295, "Hello", "Adele", 295.0))
        assertTrue(LyricsSongMatch.isSameSong("Hello (Official 4K Video)", "Adele", 295, "Hello", "Adele", 295.0))
        assertTrue(LyricsSongMatch.isSameSong("Dakiti (Videoclip Oficial)", "Bad Bunny", 205, "Dakiti", "Bad Bunny", 205.0))
        // «(con X)» is not taken for a credit: in a Spanish title it can be part of the name.
        assertFalse(LyricsSongMatch.isSameSong("Song (con B)", "A", 200, "Song", "A", 200.0))
    }

    @Test
    fun `with no artist of ours or the scanner's unknown artist, the artist does not decide`() {
        assertTrue(LyricsSongMatch.isSameSong("Song", "", 200, "Song", "Someone", 200.0))
        val before = LyricsSongMatch.unknownArtistName
        try {
            LyricsSongMatch.unknownArtistName = "Artista desconocido"
            assertTrue(LyricsSongMatch.isSameSong("Song", "Artista desconocido", 200, "Song", "Someone", 200.0))
            // Title and length still apply.
            assertFalse(LyricsSongMatch.isSameSong("Song", "Artista desconocido", 200, "Other", "Someone", 200.0))
            assertFalse(LyricsSongMatch.isSameSong("Song", "Artista desconocido", 200, "Song", "Someone", 260.0))
            // A real artist still decides.
            assertFalse(LyricsSongMatch.isSameSong("Song", "Halsey", 200, "Song", "Someone", 200.0))
        } finally {
            LyricsSongMatch.unknownArtistName = before
        }
    }

    @Test
    fun `chinese names match only as written, traditional and simplified are different names`() {
        assertTrue(LyricsSongMatch.isSameSong("晴天", "周杰倫", 269, "晴天", "周杰倫", 269.0))
        // Accepted cost (row 1233): no Traditional/Simplified tolerance, for artists or titles.
        assertFalse(LyricsSongMatch.isSameSong("晴天", "周杰倫", 269, "晴天", "周杰伦", 269.0))
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "东风破", "周杰倫", 315.0))
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "七里香", "周杰倫", 315.0))
    }

    @Test
    fun `a provider that found only other songs says so, and a network failure never does`() {
        val check = LyricsSongCheck("Alone", "Halsey", 200)
        assertFalse(check.accepts("Alone", "Marshmello", 201.0))
        assertTrue(check.verdict(Result.failure(LyricsSourceMiss("No Netease match"))).exceptionOrNull() is LyricsSongMismatch)
        val offline = LyricsSourceMiss("UnknownHostException", java.net.UnknownHostException())
        assertTrue(check.verdict(Result.failure(offline)).exceptionOrNull() === offline)
        assertTrue(check.verdict(Result.success("x")).isSuccess)
        // A hit it took and could not read is an ordinary miss, not «other songs».
        val took = LyricsSongCheck("Alone", "Halsey", 200)
        took.accepts("Alone", "Marshmello", 201.0)
        took.accepts("Alone", "Halsey", 200.0)
        assertFalse(took.verdict(Result.failure(LyricsSourceMiss("Lyrics unavailable"))).exceptionOrNull() is LyricsSongMismatch)
        // Nothing rejected: an ordinary miss.
        assertFalse(LyricsSongCheck("A", "B", 1).verdict(Result.failure(IllegalStateException("x"))).exceptionOrNull() is LyricsSongMismatch)
        assertTrue(isNetworkTrouble(LyricsSourceMiss("SocketTimeoutException", java.net.SocketTimeoutException())))
        assertFalse(isNetworkTrouble(LyricsSourceMiss("No match")))
    }

    @Test
    fun `every provider that picks among search hits asks the shared test`() {
        val call = "val check = LyricsSongCheck(title, artist, duration)"
        listOf("KuGouLyricsProvider.kt", "PaxSenixLyricsProvider.kt", "YouLyPlusLyricsProvider.kt", "UnisonLyricsProvider.kt")
            .forEach { assertTrue(it, app("lyrics/$it").contains(call) && app("lyrics/$it").contains("check.verdict(")) }
        assertTrue(app("lyrics/KuGouLyricsProvider.kt").contains("return check.verdict(KuGou.getLyrics(title, artist, duration, album, check::accepts))"))
        assertTrue(app("lyrics/PaxSenixLyricsProvider.kt").contains("Paxsenix.getLyrics(title, artist, duration, album, check::accepts)"))
        assertTrue(app("lyrics/YouLyPlusLyricsProvider.kt").contains("YouLyPlus.getLyrics(title, artist, duration, album, id, isSameSong = check::accepts)"))
        assertTrue(app("lyrics/UnisonLyricsProvider.kt").contains("isSameSong = check::accepts,"))
        assertTrue(app("lyrics/LrcRedLyricsProvider.kt").contains("if (!check.accepts(hit.trackName, hit.artistName, hit.duration)) {"))
        assertTrue(app("lyrics/NeteaseLyricsProvider.kt").contains("val songId = pickSongId(search, duration, title, artist, check)"))
        assertTrue(app("lyrics/QQMusicLyricsProvider.kt").contains("val mid = pickMid(detail, duration, title, artist, check)"))
        assertTrue(app("lyrics/LrcRedLyricsProvider.kt").contains("}.let(check::verdict).onFailure { e -> Timber.tag(name).d(\"Lyrics fetch failed: ${'$'}{e.message}\") }"))
        assertTrue(app("lyrics/LyricsSourceSupport.kt").contains("Result.failure(LyricsSourceMiss(e.javaClass.simpleName, e))"))

        val kugou = src("kugou/src/main/kotlin/com/music/kugou/KuGou.kt")
        assertTrue(kugou.contains("isSameSong(song.songname, song.singername, song.duration.toDouble())"))
        assertTrue(kugou.contains(".candidates.firstOrNull { isSameSong(it.song, it.singer, it.duration / 1000.0) }"))
        // Paxsenix still stops at the first query variant with results (rule 7), and filters those.
        assertTrue(
            src("paxsenixlyrics/src/main/kotlin/com/music/paxsenix/Paxsenix.kt").contains(
                "            if (scored.isNotEmpty()) {\n" +
                    "                // Aura row 1233 (review): the next query variant is not asked when these turn out to be other songs.\n" +
                    "                allResults = scored.filter { (result, _) -> isSameSong(result.displayName, result.displayArtist, result.duration?.let { it / 1000.0 }) }\n" +
                    "                break\n",
            ),
        )
        val youLyPlus = src("youlyplus/src/main/kotlin/com/music/youlyplus/YouLyPlus.kt")
        assertTrue(youLyPlus.contains("val lrc = winLyrics?.takeIf { it.isSameSongOrUnnamed(isSameSong) }?.let { resp ->"))
        assertTrue(youLyPlus.contains("val names = metadata as? JsonObject"))
        assertTrue(src("youlyplus/src/main/kotlin/com/music/youlyplus/models/LyricsResponse.kt").contains("val metadata: JsonElement? = null,"))
        assertTrue(src("unison/src/main/kotlin/com/music/unison/Unison.kt").contains("?.takeIf { isSameSong(it.song, it.artist, null) }"))
    }

    @Test
    fun `the raw-title round still runs after a rejection and reload keeps lyrics on a miss`() {
        // Row 242: the second round (raw title, every credited artist) is another query and can only add hits.
        assertTrue(
            app("lyrics/LyricsHelper.kt").contains(
                "if (result.lyrics == LYRICS_NOT_FOUND &&\n" +
                    "            LyricsQuery.isWorthRetryingRaw(mediaMetadata.title, credited, cleanedTitle, cleanedArtist)\n",
            ),
        )
        assertTrue(
            app("viewmodels/LyricsMenuViewModel.kt").contains(
                "if (lyricsWithProvider.lyrics == LYRICS_NOT_FOUND) {\n                return@launch\n            }",
            ),
        )
    }

    @Test
    fun `stored lyrics are not re-checked automatically, the repair stays as it shipped`() {
        // Row 1233: a saved row keeps no trace of the song its hit was, so every automatic rule tried in review traded one
        // failure for its opposite. This beta does not re-check stored rows; «Cargar de nuevo» fetches with the new check.
        assertTrue(app("db/entities/LyricsEntity.kt").contains("const val CURRENT_MATCH_RULES = 1"))
        val repair = app("lyrics/LyricsMatchRepair.kt")
        listOf("askProvider", "SUSPECT_BEFORE_RULES_2", "recheckAgainstOwnProvider", "LyricsSongMismatch")
            .forEach { assertFalse(it, repair.contains(it)) }
        assertTrue(repair.contains("private val SUSPECT_PROVIDERS = setOf(\"LrcLib\", \"Unknown\")"))
        assertTrue(
            repair.contains(
                "if (stored.provider !in SUSPECT_PROVIDERS) {\n" +
                    "            database.query { markLyricsMatchVerified(stored.id, CURRENT_MATCH_RULES) }\n" +
                    "            return\n",
            ),
        )
        assertTrue(repair.contains("if (refetched.lyrics == LYRICS_NOT_FOUND || refetched.lyrics.isBlank()) return"))
        assertFalse(app("lyrics/LyricsHelper.kt").contains("askProvider"))
        // Rows a rules-1 check (or an earlier beta, at 2) settled are never processed again; only legacy rows are.
        val row = LyricsEntity("id", "text", "Kugou", matchRulesVersion = 1)
        assertFalse(LyricsMatchRepair.needsVerification(row))
        assertFalse(LyricsMatchRepair.needsVerification(row.copy(matchRulesVersion = 2)))
        assertTrue(LyricsMatchRepair.needsVerification(row.copy(matchRulesVersion = 0)))
        assertFalse(LyricsMatchRepair.needsVerification(row.copy(matchRulesVersion = 0, userEdited = true)))
    }

    @Test
    fun `a repair never overwrites lyrics saved meanwhile, a reload keeps the parked text, the user's own text clears it`() {
        assertTrue(
            app("lyrics/LyricsMatchRepair.kt").contains("rulesVersion = CURRENT_MATCH_RULES,\n                    expectedLyrics = stored.lyrics,\n"),
        )
        val dao = app("db/DatabaseDao.kt")
        assertTrue(dao.contains("\"supersededLyrics = CASE WHEN supersededLyrics = '' THEN lyrics ELSE supersededLyrics END, \" +"))
        assertTrue(dao.contains("\"translationMode = '' WHERE id = :id AND userEdited = 0 AND lyrics = :expectedLyrics\","))
        assertTrue(dao.contains("fun repairMismatchedLyrics(id: String, newLyrics: String, provider: String, rulesVersion: Int, expectedLyrics: String): Int"))
        val vm = app("viewmodels/LyricsMenuViewModel.kt")
        assertTrue(vm.contains("val parked = database.lyrics(mediaMetadata.id).first()?.supersededLyrics.orEmpty()"))
        assertTrue(vm.contains("LyricsEntity(mediaMetadata.id, lyricsWithProvider.lyrics, lyricsWithProvider.provider, supersededLyrics = parked),"))
        // «Editar» and a pick in «Buscar letra» save the user's own text and clear the parked one as before, so «Restaurar
        // anteriores» can never wipe it (review of row 1233).
        val menu = app("ui/menu/LyricsMenu.kt")
        assertFalse(menu.contains("supersededLyrics = lyricsProvider()?.takeIf"))
        assertFalse(menu.contains("the text a repair parked stays restorable"))
        assertTrue(
            app("ui/player/InlineLyricsView.kt").contains(
                "val parked = database.lyrics(meta.id).first()?.supersededLyrics.orEmpty()\n" +
                    "                    database.query {\n" +
                    "                        upsert(LyricsEntity(meta.id, sidecar.lyrics, sidecar.provider, supersededLyrics = parked))\n",
            ),
        )
        assertTrue(app("lyrics/LyricsHelper.kt").contains("LyricsSongMatch.unknownArtistName = context.getString(R.string.unknown_artist)"))
    }
}

package iad1tya.echo.music.lyrics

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
    fun `traditional and simplified chinese spellings of one song pass only with artist and length`() {
        // 周杰倫 / 周杰伦, 東風破 / 东风破.
        assertTrue(LyricsSongMatch.isSameSong("晴天", "周杰倫", 269, "晴天", "周杰伦", 269.0))
        assertTrue(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "东风破", "周杰伦", 314.0))
        // Without both lengths, or another length, or another artist, a different Han title is another song.
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 0, "东风破", "周杰伦", 314.0))
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "东风破", "周杰伦", 340.0))
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "东风破", "林俊杰", 315.0))
        // Known limit (no conversion table): another Han title of the same length by the same artist, within 10 s, would pass.
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "七里香", "周杰伦", 299.0))
        assertFalse(LyricsSongMatch.isSameSong("東風破", "周杰倫", 315, "听妈妈的话", "周杰伦", 315.0))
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
    fun `no lyrics is conclusive only when every provider asked really answered`() {
        fun tally(answers: List<Result<String>?>, thrown: BooleanArray = BooleanArray(answers.size)) =
            SearchTally(someMuted = false).apply {
                thrownMiss = thrown
                answers.forEachIndexed { index, answer -> record(index, answer) }
            }
        assertTrue(tally(listOf(Result.failure(LyricsSourceMiss("No match")), Result.failure(LyricsSongMismatch()), Result.success(""))).conclusive)
        assertTrue(tally(listOf(Result.failure(LyricsSongMismatch()))).mismatched)
        // A timeout (null), a failure with network trouble, an unexpected error: not answered.
        assertFalse(tally(listOf(Result.failure(LyricsSourceMiss("No match")), null)).conclusive)
        assertFalse(tally(listOf(Result.failure(LyricsSourceMiss("HTTP 503", java.io.IOException())))).conclusive)
        assertFalse(tally(listOf(Result.failure(IllegalArgumentException("bad json")))).conclusive)
        assertFalse(tally(listOf(Result.failure(LyricsSourceMiss("Timed out", java.net.SocketTimeoutException())))).conclusive)
        // A provider that THREW its plain «no lyrics» (LrcLib, SimpMusic) answered; one that threw anything else did not.
        assertTrue(tally(listOf(null), thrown = booleanArrayOf(true)).conclusive)
        assertTrue(SearchTally.isPlainMiss(IllegalStateException("Lyrics unavailable")))
        assertFalse(SearchTally.isPlainMiss(IllegalStateException("x", java.io.IOException())))
        assertFalse(SearchTally.isPlainMiss(RuntimeException("x")))
        // A muted provider was not asked.
        assertFalse(SearchTally(someMuted = true).conclusive)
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
        listOf("LrcRedLyricsProvider.kt", "NeteaseLyricsProvider.kt", "QQMusicLyricsProvider.kt").forEach {
            assertTrue(it, app("lyrics/$it").contains("}.let(check::verdict).onFailure { e -> Timber.tag(name).d(\"Lyrics fetch failed: ${'$'}{e.message}\") }"))
        }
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
    fun `the search tells nobody has it apart from could not ask, and skips the raw round after other songs`() {
        val helper = app("lyrics/LyricsHelper.kt")
        assertTrue(helper.contains("LyricsSongMatch.unknownArtistName = context.getString(R.string.unknown_artist)"))
        assertTrue(helper.contains("if (result.lyrics == LYRICS_NOT_FOUND && !tally.mismatched &&"))
        assertTrue(helper.contains("return result.copy(conclusive = tally.conclusive)"))
        assertTrue(helper.contains("tally.thrownMiss[index] = SearchTally.isPlainMiss(e)"))
        assertTrue(
            helper.contains(
                "val picked = LyricsProviderRace.pick(entries, SYNCED_HUNT_MS) { index, providerResult ->\n" +
                    "                val provider = providers[index]\n" +
                    "                tally.record(index, providerResult)\n",
            ),
        )
        assertTrue(app("lyrics/LimusicLyricsProvider.kt").contains("throw LyricsSourceMiss(\"Timed out\", java.net.SocketTimeoutException())"))
        assertFalse(LyricsWithProvider("x", "y").conclusive)
    }

    @Test
    fun `lyrics saved before this from those providers are checked once against their own provider`() {
        assertTrue(app("db/entities/LyricsEntity.kt").contains("const val CURRENT_MATCH_RULES = 2"))
        val repair = app("lyrics/LyricsMatchRepair.kt")
        listOf(
            "\"Kugou\" to KuGouLyricsProvider,",
            "\"Netease\" to NeteaseLyricsProvider,",
            "\"QQMusic\" to QQMusicLyricsProvider,",
            "\"YouLyPlus\" to YouLyPlusLyricsProvider,",
            "\"Paxsenix\" to PaxSenixLyricsProvider,",
            "\"Unison\" to UnisonLyricsProvider,",
        ).forEach { assertTrue(it, repair.contains(it)) }
        assertTrue(repair.contains("val own = lyricsHelper.askProvider(ownProvider, mediaMetadata) ?: return"))
        // Its own provider still finds the song: settled, never replaced because today's text differs.
        assertTrue(
            repair.contains(
                "if (own.isSuccess) {\n" +
                    "                        database.query { markLyricsMatchVerified(stored.id, CURRENT_MATCH_RULES) }\n" +
                    "                        return\n",
            ),
        )
        assertTrue(repair.contains("if (own.exceptionOrNull() !is LyricsSongMismatch) return"))
        // Every provider answered and none has it: hidden, parked, settled.
        assertTrue(repair.contains("if (!legacySuspect && refetched.conclusive) {"))
        assertTrue(repair.contains("val updated = repairMismatchedLyrics(stored.id, LYRICS_NOT_FOUND, refetched.provider, CURRENT_MATCH_RULES)"))
        // The repair UPDATE parks the old text and never touches a row the user wrote.
        val dao = app("db/DatabaseDao.kt")
        assertTrue(dao.contains("\"supersededLyrics = CASE WHEN supersededLyrics = '' THEN lyrics ELSE supersededLyrics END, \" +"))
        assertTrue(dao.contains("\"translationMode = '' WHERE id = :id AND userEdited = 0\","))
        // The names match what LyricsHelper stores as the provider.
        assertEquals(
            listOf("Kugou", "Netease", "QQMusic", "YouLyPlus", "Paxsenix", "Unison"),
            listOf(
                KuGouLyricsProvider.name,
                NeteaseLyricsProvider.name,
                QQMusicLyricsProvider.name,
                YouLyPlusLyricsProvider.name,
                PaxSenixLyricsProvider.name,
                UnisonLyricsProvider.name,
            ),
        )
    }

    @Test
    fun `reload clears lyrics no provider has, keeps them restorable and never touches the user's`() {
        val vm = app("viewmodels/LyricsMenuViewModel.kt")
        assertTrue(
            vm.contains(
                "if (lyricsWithProvider.conclusive && lyricsEntity != null && lyricsEntity.id == mediaMetadata.id &&\n" +
                    "                    !lyricsEntity.userEdited && lyricsEntity.lyrics != LYRICS_NOT_FOUND && lyricsEntity.lyrics.isNotBlank() &&\n" +
                    "                    lyricsEntity.supersededLyrics.isEmpty()\n",
            ),
        )
        assertTrue(vm.contains("repairMismatchedLyrics(mediaMetadata.id, LYRICS_NOT_FOUND, lyricsWithProvider.provider, CURRENT_MATCH_RULES)"))
        // The ⋮ menu offers the way back whenever text was parked.
        assertTrue(app("ui/menu/LyricsMenu.kt").contains("lyricsProvider()?.takeIf { it.supersededLyrics.isNotBlank() }?.let { entity ->"))
    }
}

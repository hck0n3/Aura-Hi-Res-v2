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
    fun `a stored row is kept unless its own provider finds only other songs`() {
        // 3a: found (even an empty text): kept and settled. Anything else decides nothing: a plain «no lyrics» too, which
        // YouLyPlus, Paxsenix and Unison also return for a network failure.
        assertEquals(LyricsMatchRepair.OwnVerdict.KEEP, LyricsMatchRepair.ownVerdict(Result.success("[00:01.00]x")))
        assertEquals(LyricsMatchRepair.OwnVerdict.KEEP, LyricsMatchRepair.ownVerdict(Result.success("")))
        assertEquals(LyricsMatchRepair.OwnVerdict.ASK_LATER, LyricsMatchRepair.ownVerdict(Result.failure(LyricsSourceMiss("No Netease match"))))
        assertEquals(LyricsMatchRepair.OwnVerdict.ASK_LATER, LyricsMatchRepair.ownVerdict(Result.failure(IllegalStateException("No tracks found on Paxsenix"))))
        assertEquals(LyricsMatchRepair.OwnVerdict.ASK_LATER, LyricsMatchRepair.ownVerdict(null))
        // 3b: only other songs: the stored text is evidence of a wrong match.
        assertEquals(LyricsMatchRepair.OwnVerdict.WRONG_SONG, LyricsMatchRepair.ownVerdict(Result.failure(LyricsSongMismatch())))
        // A row with text already parked is checked like any other; only a user's row is never touched.
        val row = LyricsEntity("id", "text", "Kugou", matchRulesVersion = 1)
        assertTrue(LyricsMatchRepair.needsVerification(row))
        assertTrue(LyricsMatchRepair.needsVerification(row.copy(supersededLyrics = "older")))
        assertFalse(LyricsMatchRepair.needsVerification(row.copy(userEdited = true)))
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
        val verify = repair.substringAfter("suspend fun verifyAndRepair(").substringBefore("private suspend fun recheckAgainstOwnProvider(")
        assertFalse("parked text no longer skips the check", repair.contains("canMoveAside") || verify.contains("stored.supersededLyrics"))
        // Once per session, then a rules-2 row goes to its own provider; the legacy path never hides.
        assertTrue(
            verify.contains(
                "if (!attemptedThisSession.add(stored.id)) return\n\n" +
                    "        if (!legacySuspect && ownProvider != null) {\n" +
                    "            try {\n" +
                    "                recheckAgainstOwnProvider(database, lyricsHelper, mediaMetadata, stored, ownProvider)\n",
            ),
        )
        assertFalse(verify.contains("LYRICS_NOT_FOUND, refetched.provider"))
        assertTrue(verify.contains("rulesVersion = CURRENT_MATCH_RULES,\n                    expectedLyrics = stored.lyrics,\n"))
        val recheck = repair.substringAfter("private suspend fun recheckAgainstOwnProvider(").substringBefore("internal enum class OwnVerdict")
        // Its provider switched off or muted: the others are asked, never hidden.
        assertTrue(
            recheck.contains(
                "if (!lyricsHelper.canAsk(ownProvider)) {\n" +
                    "            val found = lyricsHelper.getLyrics(mediaMetadata)\n" +
                    "            if (found.lyrics != LYRICS_NOT_FOUND) replaceOrSettle(database, stored, found.lyrics, found.provider)\n" +
                    "            return\n" +
                    "        }\n",
            ),
        )
        // Its provider returns the song: a different text is replaced, not just settled.
        assertTrue(
            recheck.contains(
                "OwnVerdict.ASK_LATER -> return\n" +
                    "            OwnVerdict.KEEP -> {\n" +
                    "                replaceOrSettle(database, stored, own?.getOrNull().orEmpty(), ownProvider.name)\n" +
                    "                return\n",
            ),
        )
        // Only other songs and nothing elsewhere: hidden only for providers that keep network failures as such.
        assertTrue(
            recheck.contains(
                "if (stored.provider !in HIDES_ON_NO_MATCH) return\n" +
                    "        database.query {\n" +
                    "            val updated = repairMismatchedLyrics(stored.id, LYRICS_NOT_FOUND, found.provider, CURRENT_MATCH_RULES, stored.lyrics)\n",
            ),
        )
        assertTrue(repair.contains("private val HIDES_ON_NO_MATCH = setOf(\"Kugou\", \"Netease\", \"QQMusic\")"))
        assertTrue(
            repair.contains(
                "if (lyrics.isBlank() || lyrics.trim() == stored.lyrics.trim()) {\n" +
                    "            database.query { markLyricsMatchVerified(stored.id, CURRENT_MATCH_RULES) }\n" +
                    "            return\n" +
                    "        }\n" +
                    "        database.query {\n" +
                    "            val updated = repairMismatchedLyrics(stored.id, lyrics, provider, CURRENT_MATCH_RULES, expectedLyrics = stored.lyrics)\n",
            ),
        )
        assertTrue(app("lyrics/LyricsHelper.kt").contains("provider.isEnabled(context) && !LyricsProviderCircuitBreaker.isBlocked(provider.name)"))
        // The repair UPDATE parks the old text and never touches a row the user wrote.
        val dao = app("db/DatabaseDao.kt")
        assertTrue(dao.contains("\"supersededLyrics = CASE WHEN supersededLyrics = '' THEN lyrics ELSE supersededLyrics END, \" +"))
        // Only the text read before the search: lyrics saved meanwhile («Cargar de nuevo») are not overwritten.
        assertTrue(dao.contains("\"translationMode = '' WHERE id = :id AND userEdited = 0 AND lyrics = :expectedLyrics\","))
        assertTrue(dao.contains("fun repairMismatchedLyrics(id: String, newLyrics: String, provider: String, rulesVersion: Int, expectedLyrics: String): Int"))
        // A later save keeps the text a repair parked.
        val vm = app("viewmodels/LyricsMenuViewModel.kt")
        assertTrue(vm.contains("val parked = database.lyrics(mediaMetadata.id).first()?.supersededLyrics.orEmpty()"))
        assertTrue(vm.contains("LyricsEntity(mediaMetadata.id, lyricsWithProvider.lyrics, lyricsWithProvider.provider, supersededLyrics = parked),"))
        val menu = app("ui/menu/LyricsMenu.kt")
        assertTrue(menu.contains("supersededLyrics = lyricsProvider()?.takeIf { entity -> entity.id == mediaMetadataProvider().id }?.supersededLyrics.orEmpty(),"))
        assertTrue(menu.contains("supersededLyrics = lyricsProvider()?.takeIf { it.id == searchMediaMetadata.id }?.supersededLyrics.orEmpty(),"))
        val inline = app("ui/player/InlineLyricsView.kt")
        assertTrue(
            inline.contains(
                "val parked = database.lyrics(meta.id).first()?.supersededLyrics.orEmpty()\n" +
                    "                    database.query {\n" +
                    "                        upsert(LyricsEntity(meta.id, sidecar.lyrics, sidecar.provider, supersededLyrics = parked))\n",
            ),
        )
        // askProvider: only a plain «no lyrics» or other songs count as an answer.
        assertTrue(app("lyrics/LyricsHelper.kt").contains("return if (error is IllegalStateException && !isNetworkTrouble(error)) answer else null"))
        assertTrue(app("lyrics/LyricsHelper.kt").contains("LyricsSongMatch.unknownArtistName = context.getString(R.string.unknown_artist)"))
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
}

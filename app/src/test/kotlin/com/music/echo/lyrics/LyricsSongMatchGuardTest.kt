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
    fun `every provider that picks among search hits asks the shared test`() {
        val call = "LyricsSongMatch.isSameSong(title, artist, duration, theirTitle, theirArtist, theirSeconds)"
        listOf("KuGouLyricsProvider.kt", "PaxSenixLyricsProvider.kt", "YouLyPlusLyricsProvider.kt", "UnisonLyricsProvider.kt")
            .forEach { assertTrue(it, app("lyrics/$it").contains(call)) }
        assertTrue(
            app("lyrics/LrcRedLyricsProvider.kt")
                .contains("if (!LyricsSongMatch.isSameSong(title, artist, durationSeconds, hit.trackName, hit.artistName, hit.duration)) {"),
        )
        assertTrue(app("lyrics/NeteaseLyricsProvider.kt").contains("val songId = pickSongId(search, duration, title, artist)"))
        assertTrue(app("lyrics/QQMusicLyricsProvider.kt").contains("val mid = pickMid(detail, duration, title, artist)"))

        val kugou = src("kugou/src/main/kotlin/com/music/kugou/KuGou.kt")
        assertTrue(kugou.contains("isSameSong(song.songname, song.singername, song.duration.toDouble())"))
        assertTrue(kugou.contains(".candidates.firstOrNull { isSameSong(it.song, it.singer, it.duration / 1000.0) }"))
        assertTrue(
            src("paxsenixlyrics/src/main/kotlin/com/music/paxsenix/Paxsenix.kt")
                .contains(".filter { (result, _) -> isSameSong(result.displayName, result.displayArtist, result.duration?.let { it / 1000.0 }) }"),
        )
        assertTrue(
            src("youlyplus/src/main/kotlin/com/music/youlyplus/YouLyPlus.kt")
                .contains("val lrc = winLyrics?.takeIf { it.isSameSongOrUnnamed(isSameSong) }?.let { resp ->"),
        )
        assertTrue(src("unison/src/main/kotlin/com/music/unison/Unison.kt").contains("?.takeIf { isSameSong(it.song, it.artist, null) }"))
    }

    @Test
    fun `lyrics saved before this from those providers are checked again once`() {
        assertTrue(app("db/entities/LyricsEntity.kt").contains("const val CURRENT_MATCH_RULES = 2"))
        val repair = app("lyrics/LyricsMatchRepair.kt")
        assertTrue(
            repair.contains(
                "private val SUSPECT_BEFORE_RULES_2 = setOf(\"Kugou\", \"Netease\", \"QQMusic\", \"YouLyPlus\", \"Paxsenix\", \"Unison\")",
            ),
        )
        assertTrue(
            repair.contains(
                "val suspect = (stored.provider in SUSPECT_PROVIDERS && stored.matchRulesVersion < 1) ||\n" +
                    "            stored.provider in SUSPECT_BEFORE_RULES_2",
            ),
        )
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

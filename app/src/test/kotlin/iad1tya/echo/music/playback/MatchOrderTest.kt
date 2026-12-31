package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Row 2366 («Canciones que combinen»). The same cases as `match_order.rs` and `song_key.rs` in Aura PC. */
class MatchOrderTest {
    private fun song(key: Int, bpm: Double, artist: String) = MatchOrder.Ends(key, key, bpm, bpm, artist)

    private fun arrange(songs: List<MatchOrder.Ends>, last: MatchOrder.Ends, after: List<String?> = emptyList(), slowerFirst: Boolean = false) =
        MatchOrder.arrange(songs, listOf(last), after, slowerFirst)

    @Test
    fun `songs that go together are put side by side`() {
        val songs = listOf(song(2, 100.0, "a"), song(8, 100.0, "b"), song(3, 100.0, "c"), song(9, 100.0, "d"))
        assertEquals(listOf(1, 3, 0, 2), arrange(songs, song(8, 100.0, "z")))
        assertEquals(listOf(1, 0), arrange(listOf(song(8, 160.0, "a"), song(10, 100.0, "b")), song(8, 100.0, "z")))
    }

    @Test
    fun `two orders just as good give the same one in every app`() {
        assertEquals(listOf(2, 0, 1, 3), arrange(listOf(song(5, 0.0, "a"), song(17, 0.0, "b"), song(3, 0.0, "c"), song(7, 0.0, "d")), song(12, 0.0, "z")))
    }

    @Test
    fun `nothing is lost and what goes well already stays`() {
        val good = listOf(song(8, 100.0, "a"), song(9, 100.0, "b"), song(10, 100.0, "c"))
        assertEquals(listOf(0, 1, 2), arrange(good, song(8, 100.0, "z")))
        val songs = listOf(song(1, 90.0, "a"), song(19, 140.0, "b"), song(7, 91.0, "c"), song(13, 139.0, "d"))
        assertEquals(listOf(0, 1, 2, 3), arrange(songs, song(7, 90.0, "z")).sorted())
        assertTrue(MatchOrder.arrange(emptyList(), emptyList(), emptyList(), false).isEmpty())
        assertTrue("no song further than the queue's own rule", MatchOrder.GROUP - 1 <= QueueEnergy.MAX_SHIFT)
    }

    @Test
    fun `a song not measured keeps its place`() {
        val songs = listOf(song(2, 100.0, "a"), song(5, 100.0, "b").copy(endKey = 0), song(8, 100.0, "c"))
        assertEquals(listOf(2, 1, 0), arrange(songs, song(8, 100.0, "z")))
        assertEquals(listOf(0, 1, 2), arrange(songs.dropLast(1) + songs[2].copy(startKey = 0), song(8, 100.0, "z")))
    }

    @Test
    fun `the same singer never gets closer`() {
        assertEquals(listOf(0, 1), arrange(listOf(song(2, 100.0, "a"), song(8, 100.0, "z")), song(8, 100.0, "z")))
        val songs = listOf(song(8, 100.0, "a"), song(2, 100.0, "b"))
        assertEquals(listOf(0, 1), arrange(songs, song(2, 100.0, "z"), after = listOf("a")))
        assertEquals(listOf(1, 0), arrange(songs, song(2, 100.0, "z")))
    }

    @Test
    fun `at night the slower ones still go later`() {
        val songs = listOf(song(2, 100.0, "a"), song(8, 90.0, "b"))
        assertEquals(listOf(1, 0), arrange(songs, song(8, 100.0, "z")))
        assertEquals(listOf(0, 1), arrange(songs, song(8, 100.0, "z"), slowerFirst = true))
    }

    private fun keyOf(chords: List<List<Int>>, rate: Int): Int {
        val key = DjKey()
        for (chord in chords) for (i in 0 until rate * 4) {
            key.push(chord.sumOf { sin(2.0 * PI * 440.0 * 2.0.pow((it - 69) / 12.0) * i / rate) } * 0.25, rate)
        }
        return key.key()
    }

    @Test
    fun `the key of plain chords is found at any rate`() {
        val cMajor = listOf(listOf(60, 64, 67), listOf(65, 69, 72), listOf(67, 71, 74), listOf(60, 64, 67))
        val aMinor = listOf(listOf(57, 60, 64), listOf(62, 65, 69), listOf(64, 68, 71), listOf(57, 60, 64))
        for (rate in listOf(44_100, 48_000)) {
            assertEquals(8, keyOf(cMajor, rate))
            assertEquals(20, keyOf(aMinor, rate))
        }
        assertEquals(9, keyOf(cMajor.map { c -> c.map { it + 7 } }, 44_100))
        assertEquals("silence", 0, DjKey().apply { repeat(60_000) { push(0.0, 11_025) } }.key())
        assertEquals(0, DjKey.distance(8, 20))
        assertEquals(1, DjKey.distance(12, 1))
        assertEquals(2, DjKey.distance(8, 21))
        assertEquals(6, DjKey.distance(2, 8))
    }

    @Test
    fun `what was heard ahead is kept`() {
        val f = DjTrackFactsStore.Facts(keyA = 8, keyZ = 21, paceA = 96.5, paceZ = 0.0)
        assertEquals(f, DjTrackFactsStore.decode(DjTrackFactsStore.encode(mapOf("a" to f))).getValue("a"))
        assertEquals("an older file", -1, DjTrackFactsStore.decode("a\tdur=1\tbv=3").getValue("a").keyA)
    }

    private fun main(path: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "app/src/main").isDirectory) dir = dir.parentFile
        return File(dir, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    @Test
    fun `it only orders the smart queue's own songs, with its gates`() {
        val service = main("playback/MusicService.kt")
        val group = service.substringAfter("internal fun songsToMatch(").substringBefore("\n    }\n")
        assertTrue("never his own songs nor a page ordered by its queue", group.contains("smartTailIds[mi.mediaId] == false"))
        assertTrue(group.contains("if (player.shuffleModeEnabled || player.repeatMode == Player.REPEAT_MODE_ONE) return null"))
        assertTrue(group.contains("onlyShowingMirror || inListenRoom"))
        assertTrue("the next song stays", group.contains("(next + 1 until player.mediaItemCount)"))
        val put = service.substringAfter("internal fun putInOrder(").substringBefore("\n    }\n")
        assertTrue("one bulk change (row 1007)", put.contains("return applyQueueTarget(target, emptyList())"))
        val match = main("playback/MatchQueue.kt")
        assertTrue(match.contains("djMixActive() && !_videoMode.value && djMix.factsLoaded && djAnalysisAllowed()"))
        assertTrue("never on mobile data", match.contains("!runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)"))
        assertTrue("a mix under way keeps its queue", match.contains("if (missing && !last || secondaryPlayer != null || isCrossfading) return false"))
        val once = match.substringAfter("private suspend fun MusicService.djMatchOnce(").substringBefore("\n}\n")
        assertTrue("places read again after the last wait", once.indexOf("val songs = djMatchGroup()") > once.lastIndexOf("djMatchHear(item)"))
        assertTrue("a skip stops the download", match.contains("runBlocking(job)"))
        assertTrue("a song that says nothing is not downloaded again", match.contains("item.mediaId in djMix.matchTried"))
        assertFalse("titles and artists are never logged", Regex("""Timber[^\n]*(title|artist|metadata)""").containsMatchIn(match))
        assertTrue(main("playback/DjMixEngine.kt").contains("djMatchAhead(currentId) // row 2366"))
    }
}

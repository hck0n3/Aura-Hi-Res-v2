package iad1tya.echo.music.utils

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.models.MediaMetadata
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2005: the songs already saved with their length as the artist get their real artists back, and nothing else is touched. */
class ArtistCreditRepairTest {
    private fun song(vararg artists: Artist) =
        SongItem(id = "hzU0tfSu_sg", title = "Song", artists = artists.toList(), thumbnail = "https://lh3.googleusercontent.com/x")

    @Test
    fun `a length without a channel is a wrong credit, a real artist is not`() {
        assertTrue(ArtistCreditRepair.isLengthArtist(null, "3:45"))
        assertTrue(ArtistCreditRepair.isLengthArtist("LAabcdefgh", "1:01:03"))
        assertFalse(ArtistCreditRepair.isLengthArtist("UC0zIvLQdugx0LxZxdHgNOlw", "3:45"))
        assertFalse(ArtistCreditRepair.isLengthArtist("LAabcdefgh", "David Meece"))
    }

    @Test
    fun `an answer replaces the credit only when it names real artists`() {
        assertEquals(listOf("David Meece"), ArtistCreditRepair.realArtists(song(Artist("David Meece", "UC0z")))?.map { it.name })
        assertNull(ArtistCreditRepair.realArtists(song()))
        assertNull(ArtistCreditRepair.realArtists(song(Artist("", null))))
        assertNull(ArtistCreditRepair.realArtists(song(Artist("3:45", null))))
    }

    @Test
    fun `a queue song with a right credit, or not repaired yet, is left as it is`() {
        fun meta(name: String) = MediaMetadata(id = "x", title = "Song", artists = listOf(MediaMetadata.Artist(null, name)), duration = 225)
        listOf(meta("David Meece"), meta("3:45")).forEach { assertSame(it, ArtistCreditRepair.corrected(it)) }
    }

    @Test
    fun `a tapped song without its singer takes the one of the queue's own copy`() {
        fun meta(id: String, vararg artists: MediaMetadata.Artist) = MediaMetadata(id = id, title = "Song", artists = artists.toList(), duration = 282)
        val witt = MediaMetadata.Artist("UC3mtHD1HICCpqgEfPVN5qoA", "Marcos Witt")
        val full = meta("r2191a", witt)
        listOf(meta("r2191a"), meta("r2191a", MediaMetadata.Artist(null, "Canción")), meta("r2191a", MediaMetadata.Artist(null, "4:42"))).forEach {
            assertEquals(listOf(witt), ArtistCreditRepair.credited(it, full).artists)
        }
        val right = meta("r2191b", MediaMetadata.Artist(null, "Otro"))
        assertSame("a named row stays", right, ArtistCreditRepair.credited(right, meta("r2191b", witt)))
        val bare = meta("r2191c")
        assertSame("another song names nobody", bare, ArtistCreditRepair.credited(bare, full))
        assertSame(bare, ArtistCreditRepair.credited(bare, null))
    }

    @Test
    fun `a song answered without an artist is asked three times at most`() {
        var stored = emptySet<String>()
        repeat(ArtistCreditRepair.MAX_ANSWERS) {
            val before = ArtistCreditRepair.answers(stored)
            assertTrue((before["dead"] ?: 0) < ArtistCreditRepair.MAX_ANSWERS)
            stored = ArtistCreditRepair.afterRun(before, wrong = setOf("dead", "offline"), unanswered = setOf("dead"))
        }
        assertEquals(setOf("dead=3"), stored)
        assertEquals("a repaired song is forgotten", emptySet<String>(), ArtistCreditRepair.afterRun(ArtistCreditRepair.answers(stored), emptySet(), emptySet()))
        assertEquals(mapOf("a=b-_" to 2), ArtistCreditRepair.answers(setOf("a=b-_=2")))
    }

    @Test
    fun `one unknown song does not stop the others`() = runBlocking {
        val ids = (1..50).map { "s$it" }
        val youTube = FakeYouTube(unknown = setOf("s7"))
        val answer = youTube.ask(ids)
        assertEquals(ids - "s7", answer.songs.map { it.id })
        assertEquals("the unknown one counts as answered", ids.toSet(), answer.answered)
        assertTrue("${youTube.requests} requests", youTube.requests <= 15)
        assertEquals("a lone unknown song counts too", setOf("s7"), youTube.ask(listOf("s7")).answered)
    }

    @Test
    fun `when YouTube refuses everything no song is blamed and nothing is split`() = runBlocking {
        val youTube = FakeYouTube(refusesAfter = 0)
        assertTrue(youTube.ask((1..200).map { "s$it" }).answered.isEmpty())
        assertEquals("the list and the control", 2, youTube.requests)
    }

    @Test
    fun `when YouTube starts refusing everything half way no song is blamed`() = runBlocking {
        val ids = (1..200).map { "s$it" }
        val youTube = FakeYouTube(refusesAfter = 2)
        assertEquals("only the songs it answered", ids.take(100).toSet(), youTube.ask(ids).answered)
    }

    @Test
    fun `no network ends the run, and a run never asks without end`() = runBlocking {
        val offline = ArtistCreditRepair.ask(listOf("a", "b"), { it is Refused }) { Result.failure(java.io.IOException()) }
        assertTrue(offline.songs.isEmpty() && offline.answered.isEmpty())
        val ids = (1..200).map { "s$it" }
        val youTube = FakeYouTube(unknown = ids.toSet())
        val answer = youTube.ask(ids)
        assertTrue("${youTube.requests} requests", youTube.requests <= ArtistCreditRepair.MAX_REQUESTS + 1)
        assertTrue("some progress each start", answer.answered.isNotEmpty())
    }

    private class Refused : Exception()

    private inner class FakeYouTube(val unknown: Set<String> = emptySet(), val refusesAfter: Int = Int.MAX_VALUE) {
        var requests = 0

        suspend fun ask(ids: List<String>) = ArtistCreditRepair.ask(ids, { it is Refused }) { asked ->
            requests++
            if (requests > refusesAfter || asked.any { it in unknown }) {
                Result.failure(Refused())
            } else {
                Result.success(asked.map { song(Artist("A", "UC1")).copy(id = it) })
            }
        }
    }

    @Test
    fun `the queue is put back in one call per stretch, around the song that sounds`() {
        fun runs(changed: String, untouchable: String) =
            ArtistCreditRepair.runs(changed.map { it == 'x' }, untouchable.map { it == 'x' })
        assertEquals(listOf(1..6), runs("-x-x--x-", "--------"))
        assertEquals("the sounding song is left out", listOf(0..1, 3..4), runs("xxxxx", "--x--"))
        assertEquals("nothing to change after it", listOf(1..1), runs("-x---", "--x--"))
        assertEquals(emptyList<IntRange>(), runs("--x--", "--x--"))
        assertEquals(emptyList<IntRange>(), runs("", ""))
        val long = List(6000) { it % 2 == 0 }
        assertEquals("a long queue is one call", 1, ArtistCreditRepair.runs(long, List(6000) { false }).size)
    }

    @Test
    fun `offline, the data saver and the lock screen`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        val start = service.substringAfter("ArtistCreditRepair.START_DELAY_MS").substringBefore("ArtistCreditRepair.run(")
        assertTrue(start.contains("PlaybackOfflineSession.isActive || dataStore.get(OfflineModeKey, false)"))
        assertTrue(start.contains("DataSaverEnabledKey") && start.contains("isActiveNetworkMetered"))
        val shown = body(service, "internal fun showRepairedArtists() {")
        assertTrue("never under a fade or with its next song loaded", shown.contains("crossfadingNow || secondaryPlayer != null) return"))
        assertTrue(
            "the song that sounds and the videos keep their item",
            shown.contains("(index == current && player.playWhenReady) || videoCoordinator.videoModeItems.containsKey(item.mediaId)"),
        )
        assertTrue(shown.contains("player.replaceMediaItems(run.first, run.last + 1,"))
        assertTrue(shown.contains("shuffleOrderStale = shuffleStaleBefore"))
        val retry = "if (repairedArtistsPending) scope.launch { showRepairedArtists() }"
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        val cleanup = body(engine, "internal fun MusicService.cleanupCrossfade() {", end = "\n}\n")
        assertTrue("tried again once the fade is over", cleanup.indexOf(retry) > cleanup.indexOf("isCrossfading = false") && cleanup.contains(retry))
        assertTrue("and at a song change without a crossfade", body(service, "override fun onMediaItemTransition(").contains(retry))
    }

    /** The text of one function; fails when [start] is gone or repeated, instead of reading the whole file. */
    private fun body(source: String, start: String, end: String = "\n    }\n"): String {
        assertEquals(start, 2, source.split(start).size)
        return source.substringAfter(start).also { assertTrue("$start has no end", it.contains(end)) }.substringBefore(end)
    }

    @Test
    fun `the repair runs at start, reads streamed songs only and corrects the queue`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(main("playback/MusicService.kt").contains("ArtistCreditRepair.run(this@MusicService, database, queued)"))
        assertTrue(main("extensions/MediaItemExt.kt").contains("?.let(iad1tya.echo.music.utils.ArtistCreditRepair::corrected)"))
        val query = main("db/DatabaseDao.kt").substringBefore("suspend fun songIdsWithLengthAsArtist()").substringAfterLast("@Query(")
        assertTrue(query.contains("song.isLocal = 0 AND artist.id LIKE 'LA%'"))
        assertTrue(query.contains("GLOB '[0-9]:[0-9][0-9]'"))
    }
}

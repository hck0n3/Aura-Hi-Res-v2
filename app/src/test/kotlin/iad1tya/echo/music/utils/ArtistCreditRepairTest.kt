package iad1tya.echo.music.utils

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.models.MediaMetadata
import java.io.File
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
    fun `offline, the data saver and the lock screen`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        val start = service.substringAfter("ArtistCreditRepair.START_DELAY_MS").substringBefore("ArtistCreditRepair.run(")
        assertTrue(start.contains("PlaybackOfflineSession.isActive || dataStore.get(OfflineModeKey, false)"))
        assertTrue(start.contains("DataSaverEnabledKey") && start.contains("isActiveNetworkMetered"))
        val shown = service.substringAfter("private fun showRepairedArtists()").substringBefore("internal suspend fun recoverSong(")
        assertTrue(shown.contains("index == player.currentMediaItemIndex && player.playWhenReady) continue"))
        assertTrue(shown.contains("item.withRepairedArtists()?.let { player.replaceMediaItem(index, it) }"))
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

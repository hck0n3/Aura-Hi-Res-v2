package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-03 («lo más rápido posible»): a track matched once costs no search again, also after a restart. */
class ListMatchCacheTest {

    private val song = SongItem(
        id = "abc123",
        title = "Billie Jean",
        artists = listOf(Artist("Michael Jackson", "UCx"), Artist("Guest\tName", null)),
        album = Album("Thriller", "MPREb_x"),
        duration = 294,
        musicVideoType = "MUSIC_VIDEO_TYPE_ATV",
        thumbnail = "https://lh3.googleusercontent.com/x",
        explicit = true,
    )

    @Test
    fun `a match survives a restart`() {
        val file = File.createTempFile("matches", ".tsv").apply { delete() }
        val first = ListMatchCache(file)
        first.load()
        first.put("sp:7J1uxwnxfQLu4APicE5Rnj", song)
        first.flush()
        val second = ListMatchCache(file)
        second.load()
        val read = second.get("sp:7J1uxwnxfQLu4APicE5Rnj")
        assertEquals(song.copy(artists = listOf(Artist("Michael Jackson", "UCx"), Artist("Guest Name", null))), read)
        file.delete()
    }

    @Test
    fun `the oldest matches go past the bound and a miss is only remembered for the process`() {
        val cache = ListMatchCache(null)
        repeat(ListMatchCache.MAX_ENTRIES + 5) { cache.put("k$it", song.copy(id = "v$it")) }
        assertNull(cache.get("k0"))
        assertEquals("v${ListMatchCache.MAX_ENTRIES + 4}", cache.get("k${ListMatchCache.MAX_ENTRIES + 4}")?.id)
        cache.markMissing("gone")
        assertTrue(cache.isMissing("gone"))
        cache.forgetMissing(listOf("gone"))
        assertFalse(cache.isMissing("gone"))
    }

    @Test
    fun `the same track is the same key in every list`() {
        val spotify = SpotifyTrack(id = "7J1uxwnxfQLu4APicE5Rnj", name = "Billie Jean")
        assertEquals("sp:7J1uxwnxfQLu4APicE5Rnj", ListMatchCache.keyOf(spotify))
        val apple = SpotifyTrack(name = "Billie Jean", artists = listOf(SpotifySimpleArtist(name = "Michael Jackson")), durationMs = 293_802)
        assertEquals(ListMatchCache.keyOf(apple), ListMatchCache.keyOf(apple.copy(name = "BILLIE JEAN")))
        assertEquals("t:billie jean|michael jackson|293", ListMatchCache.keyOf(apple))
    }
}

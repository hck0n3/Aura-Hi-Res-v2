package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03 («Créditos de la canción» in the song's Información). The fixtures are REAL answers fetched on 2026-12-03, trimmed to
 * the fields read: the iTunes song searches «Taylor Swift Lavender Haze» (mx) and «Bad Bunny KLOuFRENS» (mx, which does NOT list the
 * song), Apple's search page for «Bad Bunny DeBÍ TiRAR MáS FOToS» (mx), and the public song pages of Lavender Haze (us: English roles; mx:
 * Spanish roles) and KLOuFRENS (mx).
 */
class AppleMusicSongCreditsTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `the song page of a track is built from its album link, without a redirect`() {
        assertEquals(
            "https://music.apple.com/mx/song/kloufrens/1787023297",
            AppleMusicSongCredits.songPageUrl("https://music.apple.com/mx/album/kloufrens/1787022393?i=1787023297"),
        )
        assertEquals(
            "https://music.apple.com/mx/song/lavender-haze/1649435004",
            AppleMusicSongCredits.songPageUrl("https://music.apple.com/mx/album/lavender-haze/1649434996?i=1649435004&uo=4"),
        )
        assertNull(AppleMusicSongCredits.songPageUrl("https://music.apple.com/mx/album/midnights/1649434996"))
    }

    @Test
    fun `the song is matched by artist and exact title, never a cover or the acoustic version`() {
        val hits = AppleMusicSongCredits.parseItunesSongs(fixture("itunes_search_song_lavender_haze_mx.json"))
        assertNotNull(hits)
        val hit = AppleMusicSongCredits.pickSong(hits!!, "Lavender Haze", "Taylor Swift", 202)
        assertEquals("Lavender Haze", hit?.title)
        assertEquals("Taylor Swift", hit?.artist)
        assertTrue(hit!!.pageUrl.startsWith("https://music.apple.com/mx/song/lavender-haze/"))
        assertEquals(
            "Lavender Haze (Acoustic Version)",
            AppleMusicSongCredits.pickSong(hits, "Lavender Haze (Acoustic Version)", "Taylor Swift", null)?.title,
        )
        assertNull("another artist's song of that title is not it", AppleMusicSongCredits.pickSong(hits, "Lavender Haze", "Lana Del Rey", null))
        assertNull(AppleMusicSongCredits.parseItunesSongs("<html>403</html>"))
    }

    @Test
    fun `when iTunes Search misses the song, Apple's search page has it`() {
        val itunes = AppleMusicSongCredits.parseItunesSongs(fixture("itunes_search_song_kloufrens_mx.json"))!!
        assertNull("iTunes lists only a cumbia mix by another artist", AppleMusicSongCredits.pickSong(itunes, "KLOuFRENS", "Bad Bunny", 222))
        val page = AppleMusicSongCredits.parseSearchPageSongs(fixture("search_dtmf_mx.html"))!!
        val hit = AppleMusicSongCredits.pickSong(page, "KLOuFRENS", "Bad Bunny", 222)
        assertEquals("1787023297", hit?.appleId)
        assertEquals("https://music.apple.com/mx/song/kloufrens/1787023297", hit?.pageUrl)
    }

    @Test
    fun `the three credit groups are read with Apple's role names, in the store's language`() {
        val us = AppleMusicSongCredits.parseCredits(fixture("song_lavender_haze_us.html"))
        assertNotNull(us)
        assertEquals(AppleMusicSongCredits.Credit("Taylor Swift", listOf("Vocals")), us!!.performers.first())
        assertEquals(7, us.performers.size)
        assertEquals(6, us.writers.size)
        assertEquals(13, us.production.size)
        assertEquals(AppleMusicSongCredits.Credit("Taylor Swift", listOf("Producer")), us.production.first())

        val mx = AppleMusicSongCredits.parseCredits(fixture("song_lavender_haze_mx.html"))!!
        assertEquals(listOf("Voces"), mx.performers.first().roles)
        assertEquals(listOf("Autoría"), mx.writers.first().roles)

        val klou = AppleMusicSongCredits.parseCredits(fixture("song_kloufrens_mx.html"))!!
        assertEquals(AppleMusicSongCredits.Credit("Tyler Spry", listOf("Teclados", "Guitarra eléctrica", "Piano")), klou.performers[1])
        assertEquals("Colin Leonard", klou.production.last().name)
        assertEquals(listOf("Masterización"), klou.production.last().roles)
    }

    @Test
    fun `the song page links the album it is on, without the track`() {
        assertEquals(
            "https://music.apple.com/us/album/lavender-haze/1649434996",
            AppleMusicSongCredits.parseCredits(fixture("song_lavender_haze_us.html"))!!.albumUrl,
        )
        assertEquals(
            "https://music.apple.com/mx/album/kloufrens/1787022393",
            AppleMusicSongCredits.parseCredits(fixture("song_kloufrens_mx.html"))!!.albumUrl,
        )
        assertNull(AppleMusicSongCredits.Credits.NONE.albumUrl)
    }

    @Test
    fun `a page of another shape is no answer, not an empty one`() {
        assertNull(AppleMusicSongCredits.parseCredits("<html><body>busy</body></html>"))
        // An album page is not a song page.
        assertNull(AppleMusicSongCredits.parseCredits(fixture("album_midnights_us.html")))
    }
}

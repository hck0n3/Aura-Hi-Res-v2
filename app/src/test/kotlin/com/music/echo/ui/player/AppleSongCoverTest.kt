package iad1tya.echo.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 2282 (owner 2026-12-26, «solo quiero portadas de alta calidad»): the record cover of a song someone uploaded as a video. The
 * answers are REAL ones: Apple's catalogue for «Ricardo Montaner tan enamorados» (hn, 2026-12-26, trimmed to the fields read) and iTunes'.
 */
class AppleSongCoverTest {
    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    private val rows = AppleSongCover.catalogRows(fixture("catalog_search_song_tan_enamorados_hn.json"))!!
    private val names = AppleSongCover.names("Ricardo Montaner - Tan Enamorados (Video Oficial)", "Canal de un fan")

    private fun album(seconds: Int, album: String? = null, from: Pair<String, String> = names.first()) =
        AppleSongCover.pick(rows, from, album, seconds)?.album

    @Test
    fun `an upload names its artist and song in the title`() {
        assertEquals(listOf("Tan Enamorados (Video Oficial)" to "Ricardo Montaner", "Ricardo Montaner - Tan Enamorados (Video Oficial)" to "Canal de un fan"), names)
        assertEquals(listOf("Tan Enamorados" to "Ricardo Montaner"), AppleSongCover.names("Ricardo Montaner - Tan Enamorados", "Ricardo Montaner"))
        assertEquals(listOf("Tan Enamorados" to "Ricardo Montaner"), AppleSongCover.names("Tan Enamorados", "Ricardo Montaner"))
        assertTrue(AppleSongCover.names("Tan Enamorados", null).isEmpty())
    }

    @Test
    fun `the length tells the records apart, and a compilation never stands for one`() {
        assertEquals("Ricardo Montaner 2", album(258))
        assertEquals("Ida y Vuelta (Edición Especial)", album(220))
        assertEquals("Las Mejores… and Lo Mejor… come first in the store", "Ricardo Montaner Con la London Metropolitan Orchestra", album(290))
        assertNull("no recording of that length", album(200))
        assertEquals("the record the song names", "Ida y Vuelta", album(220, album = "Ida y Vuelta")?.substringBefore(" ("))
        assertNull(album(220, album = "Otro disco"))
    }

    @Test
    fun `another artist, or a live version never borrows a cover`() {
        assertNull(album(258, from = "Tan Enamorados" to "Otro Artista"))
        assertNull("live is another recording", album(258, from = "Tan Enamorados (En Vivo)" to "Ricardo Montaner"))
    }

    @Test
    fun `the cover is Apple's, at 1200 px, and the player asks for it as it is`() {
        val url = AppleSongCover.pick(rows, names.first(), null, 258)!!.url
        assertTrue(url.endsWith("/1200x1200bb.jpg"))
        assertTrue(AppleSongCover.isAppleCover(url))
        assertEquals(url, playerCoverUrl(url, dataSaver = false, lean = false, windowMinSidePx = 1080f))
        assertFalse(AppleSongCover.isAppleCover("http://is1-ssl.mzstatic.com/a/1200x1200bb.jpg"))
        assertFalse(AppleSongCover.isAppleCover("https://mzstatic.com.example.org/a/1200x1200bb.jpg"))
        assertFalse(AppleSongCover.isAppleCover("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"))
    }

    @Test
    fun `iTunes' answer is read the same way, and an error page is no answer`() {
        val itunes = AppleSongCover.itunesRows(fixture("itunes_search_song_lavender_haze_mx.json"))!!
        assertEquals("Midnights", AppleSongCover.pick(itunes, "Lavender Haze" to "Taylor Swift", null, 202)?.album)
        assertNull(AppleSongCover.itunesRows("<html>403</html>"))
        assertNull(AppleSongCover.catalogRows("""{"errors":[]}"""))
    }
}

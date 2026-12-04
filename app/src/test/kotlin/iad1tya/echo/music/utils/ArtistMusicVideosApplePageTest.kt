package iad1tya.echo.music.utils

import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner-approved «Videos musicales»: [AppleMusicArtistPage.parse] reads the «Music Videos» shelf in the same pass as the others. The
 * fixtures are REAL Apple Music artist pages fetched on 2026-12-03 (Coldplay's trimmed to its «Music Videos» and «More To See» shelves).
 */
class ArtistMusicVideosApplePageTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `the Music Videos shelf is read in Apple's order, and nothing else`() {
        val videos = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_coldplay_us_music_videos.html"))).musicVideos
        assertEquals(12, videos.size)
        assertEquals(ArtistMusicVideos.AppleVideo("1786345535", "ALL MY LOVE (PNAU x Coldplay)", 2024), videos.first())
        assertEquals("1758704343", videos.last().appleId)
        assertTrue("«More To See» is another shelf", videos.none { it.appleId == "1587289810" || it.appleId == "1498865484" })
        val juanes = requireNotNull(AppleMusicArtistPage.parse(fixture("artist_juanes_mx_shelves.html"))).musicVideos
        assertEquals(listOf("6825733535", "6778616725"), juanes.map { it.appleId })
    }

    @Test
    fun `a page without the shelf has no videos`() {
        assertEquals(emptyList<ArtistMusicVideos.AppleVideo>(), AppleMusicArtistPage.parse(fixture("artist_marcos_witt_us.html"))?.musicVideos)
    }
}

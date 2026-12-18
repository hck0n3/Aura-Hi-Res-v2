package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1664 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»): the release radar (background work) asks iTunes
 * inside the genre cache's per-minute budget (row 1628); what a person waits for on screen (Apple Music artist sheet, album page,
 * credits, podcasts, radio covers, a pasted link, «Descubrir») keeps its own turn and may go over it.
 */
class ItunesBackgroundBudgetTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the radar's iTunes requests take the shared budget first`() {
        assertTrue(main("reco/GenreCache.kt").contains("internal fun tryTakeItunesRequest(): Boolean = itunesBudget.tryTake()"))
        val apple = main("releaseradar/AppleReleases.kt")
        assertTrue(
            apple.contains(
                "if (iad1tya.echo.music.reco.GenreCache.tryTakeItunesRequest()) AppleMusicAlbumPage.getWithStatus(url, params) else null",
            ),
        )
        val worker = main("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(
            worker.contains(
                "val found = if (!iad1tya.echo.music.reco.GenreCache.tryTakeItunesRequest()) emptyList()\n" +
                    "                        else iad1tya.echo.music.utils.iTunesDiscography.fetchAlbumMeta(artist.name)",
            ),
        )
        assertEquals("every iTunes search of the radar's own path is behind the budget", 1, Regex("iTunesDiscography\\.fetchAlbumMeta\\(").findAll(worker).count())
    }

    @Test
    fun `screens a person waits for never wait on the background budget`() {
        listOf(
            "utils/AppleMusicArtistPage.kt", "utils/AppleMusicAlbumPage.kt", "utils/AppleMusicSongCredits.kt",
            "viewmodels/ArtistItemsViewModel.kt", "podcast/PodcastRepository.kt", "feature/radio/RadioArtwork.kt",
        ).forEach { path -> assertFalse(path, main(path).contains("tryTakeItunesRequest")) }
    }
}

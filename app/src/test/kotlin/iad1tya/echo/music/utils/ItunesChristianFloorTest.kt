package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1668 (owner 2026-12-18): after Marc Anthony's «Viviendo» the queue played Jay Kalyl, a Christian singer whose iTunes
 * albums are mostly «Latin». Owner's choice «2 o más discos cristianos»: two Christian albums (own or co-credited) make the artist
 * Christian; one Christian album of a salsero does not. The genres below are iTunes' own answers, measured 2026-12-18.
 */
class ItunesChristianFloorTest {
    private fun hit(genre: String?, artistId: String? = "1") =
        ItunesAlbumHit(title = "Album", trackCount = 10, artistId = artistId, primaryGenre = genre)

    @Test
    fun `Jay Kalyl - one own Christian album and one co-credited one make him Christian`() {
        val own = listOf(hit("Hip-Hop/Rap"), hit("Latin"), hit("Christian"), hit("Latin"), hit("Latin"), hit("Latin"))
        // «CON DIO'» (Alex Zurdo & Jay Kalyl), «Tengo Un Dios» (Musiko & Jay Kalyl), two «Latin» collaborations.
        val featured = listOf("Christian", "Urbano latino", "Latin", "Latin")
        assertEquals("Christian", iTunesDiscography.artistGenre(own, featured))
        assertEquals("the majority alone said Latin", "Latin", iTunesDiscography.majorityGenre(own))
    }

    @Test
    fun `Indiomar - a tie with Urbano latino no longer makes him secular`() {
        val own = listOf(hit("Urbano latino"), hit("Christian"), hit("Urbano latino"), hit("Christian"), hit("Christian"), hit("Urbano latino"), hit("Latin"))
        assertEquals("Christian", iTunesDiscography.artistGenre(own, emptyList()))
    }

    @Test
    fun `Marc Anthony and a salsero with one Christian album stay secular`() {
        val marc = listOf(
            hit("Música tropical"), hit("Pop"), hit("Música tropical"), hit("Música tropical"), hit("Música tropical"),
            hit("Música tropical"), hit("Pop Latino"), hit("Música tropical"), hit("Música tropical"), hit("Urbano latino"),
        )
        assertEquals("Música tropical", iTunesDiscography.artistGenre(marc, emptyList()))
        val oneChristian = listOf(hit("Christian & Gospel"), hit("Salsa y Tropical"), hit("Salsa y Tropical"), hit("Salsa y Tropical"))
        assertEquals("Salsa y Tropical", iTunesDiscography.artistGenre(oneChristian, emptyList()))
        assertEquals("one co-credited Christian single neither", "Salsa y Tropical", iTunesDiscography.artistGenre(oneChristian.drop(1), listOf("Christian")))
    }

    @Test
    fun `a co-credit is read by whole names, accents folded`() {
        assertTrue(iTunesDiscography.coCredited("Alex Zurdo & Jay Kalyl", "Jay Kalyl"))
        assertTrue(iTunesDiscography.coCredited("Andy Alemany, Jay Kalyl & Samuel ASH", "Jay Kalyl"))
        assertTrue(iTunesDiscography.coCredited("Musiko & Héctor Lavoe", "Hector Lavoe"))
        assertFalse(iTunesDiscography.coCredited("Alex Zurdo & Jay Kalyl Jr", "Jay Kalyl"))
        assertFalse(iTunesDiscography.coCredited("Jay Kalylx", "Jay Kalyl"))
    }

    @Test
    fun `the search reads the co-credits and the cache asks again once`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val discography = File(root, "app/src/main/kotlin/com/music/echo/utils/iTunesDiscography.kt").readText()
        assertTrue(discography.contains("artistGenre(own, featuredGenres)"))
        assertTrue(discography.contains("if (creditedTo(resultArtist, artistName) || !coCredited(resultArtist, artistName)) return@mapNotNull null"))
        val cache = File(root, "app/src/main/kotlin/com/music/echo/reco/GenreCache.kt").readText()
        assertTrue(cache.contains("private const val CHRISTIAN_FLOOR_HEALED = \"#itunes_christian_floor_v1\""))
        assertTrue(cache.contains("        healChristianFloorOnce(context)\n"))
    }
}

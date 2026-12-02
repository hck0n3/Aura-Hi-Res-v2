package iad1tya.echo.music.releaseradar

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02: «cuando ya haya escuchado el álbum, el single o el EP, apártalos para dar lugar a las nuevas novedades».
 * A release played from another YouTube copy of it (the single's own page, the artist page, a search) leaves too.
 */
class ReleaseRadarHeardElsewhereTest {
    private val dao by lazy { File("src/main/kotlin/com/music/echo/db/DatabaseDao.kt").readText() }

    @Test
    fun aPlayOfTheSameTitleByTheSameArtistRetiresTheRelease() {
        val query = dao.substringBefore("fun retiredReleaseIds(): Flow<List<String>>").substringAfterLast("@Query(")
        // the album-id match stays…
        assertTrue(query.contains("s.albumId = r.playId"))
        assertTrue(query.contains("m.albumId = r.playId"))
        // …and the same title (album or single) by the same artist counts too
        assertTrue(query.contains("(s.albumName = r.title COLLATE NOCASE OR s.title = r.title COLLATE NOCASE)"))
        assertTrue(query.contains("(sam.artistId = r.artistId OR a.name = r.artist COLLATE NOCASE)"))
        // only what was shown in Novedades (row 674)
        assertTrue(query.contains("WHERE r.seen = 1"))
    }
}

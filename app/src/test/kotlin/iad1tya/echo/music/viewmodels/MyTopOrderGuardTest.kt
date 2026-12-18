package iad1tya.echo.music.viewmodels

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-18: «Mi top 50» (Inicio) puts the songs heard the most times at the top (row 1695). */
class MyTopOrderGuardTest {

    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `my top is ranked by times played, then time listened`() {
        assertTrue(main("viewmodels/TopPlaylistViewModel.kt").contains("database.topSongsByPlays(period.toTimeMillis(), top.toInt())"))
        val dao = main("db/DatabaseDao.kt")
        val query = dao.substring(dao.indexOf("fun topSongsByPlays(") - 900, dao.indexOf("fun topSongsByPlays("))
        assertTrue(query.contains("COUNT(1) AS plays"))
        assertTrue(query.contains("ORDER BY plays DESC, rangePlayTime DESC\n        \"\"\""))
    }
}

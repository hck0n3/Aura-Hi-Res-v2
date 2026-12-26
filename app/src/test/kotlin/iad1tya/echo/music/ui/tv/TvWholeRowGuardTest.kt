package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-26, with a photo of his TV: «Tu año en Aura de TV me sale cortado con la interfaz, no debería salir nada cortado».
 * Root cause: the TV lists bring the focused card to 48 dp under their top ([TvKeyline], the room of a shelf's title), and
 * «Acceso rápido» has no title: those 48 dp showed the lower third of the «Tu año en Aura» banner above it.
 */
class TvWholeRowGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the rows above the focused one stay whole or leave whole`() {
        assertEquals("banner and quick cards fit: both are shown", 232, tvRowsKeptAbove(above = 232, focusedBottom = 288f, viewport = 528))
        assertEquals("they do not fit: none of the banner", 0, tvRowsKeptAbove(above = 260, focusedBottom = 288f, viewport = 528))
        assertEquals(0, tvRowsKeptAbove(above = 0, focusedBottom = 288f, viewport = 528))
    }

    @Test
    fun `the end of the list also starts at a whole row`() {
        assertEquals("two shelves fit, a third does not", 928 - 2 * 420, tvEndRoom(928, listOf(420, 420, 420)))
        assertEquals("a short last row", 928 - 180 - 420, tvEndRoom(928, listOf(180, 420, 420)))
        assertEquals("everything fits: nothing to scroll", 928 - 600, tvEndRoom(928, listOf(180, 420)))
        assertEquals("a last row taller than the list", 0, tvEndRoom(400, listOf(420, 420)))
        assertEquals(0, tvEndRoom(400, emptyList()))
    }

    @Test
    fun `every row of Inicio is a whole row`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        val list = home.substringAfter("            LazyColumn(\n").substringBefore("/** Inicio's hero, at its full height")
        for (row in listOf("tv_home_wrapped", "tv_home_chips", "tv_home_quick", "tv_keep_local", "tv_podcasts", "tv_moods")) {
            assertTrue(row, list.contains(".then(wholeRow(\"$row\", "))
        }
        assertEquals("the two shelf builders", 2, Regex(Regex.escape(".then(wholeRow(key, key == topKey))")).findAll(home).count())
        assertEquals("a new row needs its own", Regex("""\bitem\(key = "tv_""").findAll(list).count(), Regex("""wholeRow\("tv_""").findAll(list).count())
        assertTrue(list.contains("contentPadding = listPadding,"))
        assertFalse(home.contains("PaddingValues(bottom = 48.dp)"))
    }
}

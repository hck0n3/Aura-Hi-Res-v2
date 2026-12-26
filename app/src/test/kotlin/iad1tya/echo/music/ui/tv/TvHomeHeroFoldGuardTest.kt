package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04: «En el modo TV la interfaz queda temblando de abajo hacia arriba como si alguien la estuviera jalando y
 * soltando … mientras carga el contenido». Root cause: Inicio's hero (outside the LazyColumn) folded on
 * `!listState.canScrollBackward`. With content just taller than the list under the unfolded hero but shorter than the list
 * under the folded one, a focus scroll folded the hero, the taller list fit everything and went back to the top, the hero
 * unfolded, the focused row was clipped and scrolled again — over and over until enough rows had loaded. The hero now folds
 * by the focus (the remote on «Tu año en Aura» or the first row), never by the list's own scroll. Since the owner's design of
 * 2026-12-26 it does not fold: every page of Inicio is as tall as the list.
 */
class TvHomeHeroFoldGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the hero of Inicio never changes the height of the list it sits in`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        // Owner 2026-12-26 («Como en la PC», row 2288): the hero is the upper part of each page and there is no fold left at all.
        for (fold in listOf("canScrollBackward", "canScrollForward", "animateDpAsState", "heroOpen", "tvFoldedHeight")) {
            assertFalse(fold, home.contains(fold))
        }
        val page = main("ui/tv/TvPage.kt").substringAfter("internal fun LazyItemScope.TvPage(").substringBefore("\n}\n")
        assertTrue("a page is as tall as the list, whatever is in it", page.contains(".fillParentMaxSize()"))
        assertTrue("the hero takes what the shelf leaves", page.contains("Box(Modifier.weight(1f).fillMaxWidth()) { hero() }"))
        val list = home.substringAfter("            LazyColumn(\n").substringBefore("/** A page of coloured tiles")
        assertFalse("nothing above the list resizes it", home.substringBefore("            LazyColumn(\n").substringAfter("TvHomeBackdrop(focus, spareTiles, dayPlan = heroPlan)").contains("TvHomeHero("))
        assertEquals(0, Regex("""heroHeight""").findAll(list).count())
    }

    @Test
    fun `no other TV screen folds a header by its own list's scroll`() {
        for (f in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty().filter { it.extension == "kt" }) {
            assertFalse(f.name, f.readText().contains("canScrollBackward"))
        }
    }
}

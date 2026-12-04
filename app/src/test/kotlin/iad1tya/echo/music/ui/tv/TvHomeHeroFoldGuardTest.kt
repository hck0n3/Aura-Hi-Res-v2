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
 * by the focus (the remote on «Tu año en Aura» or the first row), never by the list's own scroll.
 */
class TvHomeHeroFoldGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the hero of Inicio folds by the focus, never by the list's scroll`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        assertFalse("the hero height must not follow the list it resizes", home.contains("canScrollBackward"))
        assertFalse(home.contains("canScrollForward"))
        assertTrue(home.contains("animateDpAsState(if (heroOpen) TvHomeHeroHeight else 0.dp, tween(TV_FOCUS_ENTER_MS, easing = TvEase)"))
        assertTrue(home.contains("TvHomeHero(focus, Modifier.tvFoldedHeight(TvHomeHeroHeight) { heroHeight.value })"))
        // Written only from the focus: the list's focus and the row that holds it.
        assertTrue(home.contains(".onFocusChanged { listFocused = it.hasFocus }"))
        assertTrue(home.contains("Modifier.onFocusChanged { if (it.hasFocus) focusedRow = key else if (focusedRow == key) focusedRow = null }"))
        assertTrue(home.contains("if (inList) heroOpen = row == \"tv_home_wrapped\" || row == currentTopKey"))
        // Never rewritten by the first row changing while Inicio loads (the chips arriving), only by a focus move.
        assertTrue(home.contains("val currentTopKey by rememberUpdatedState(topKey)"))
        assertFalse(home.contains("LaunchedEffect(topKey)"))
        // Back to Inicio: the hero as the remote left it, not guessed from the scroll.
        assertTrue(home.contains("var heroOpen by rememberSaveable { mutableStateOf(true) }"))
        assertEquals("heroOpen is written in exactly one place", 1, Regex("""heroOpen = """).findAll(home).count())
        // The candidate first rows carry the tag: «Tu año en Aura», the chips, «Acceso rápido» and the YouTube shelves (mood page).
        for (tag in listOf("heroRow(\"tv_home_wrapped\")", "heroRow(\"tv_home_chips\")", "heroRow(\"tv_home_quick\")", "heroRow(key)")) {
            assertTrue(tag, home.contains(tag))
        }
    }

    @Test
    fun `no other TV screen folds a header by its own list's scroll`() {
        for (f in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty().filter { it.extension == "kt" }) {
            assertFalse(f.name, f.readText().contains("canScrollBackward"))
        }
    }
}

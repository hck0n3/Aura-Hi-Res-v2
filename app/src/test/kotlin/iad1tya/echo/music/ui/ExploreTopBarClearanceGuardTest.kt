package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 518 — owner 2026-10-29: «cualquier apartado que entro, el título me tapa el contenido de las playlist».
 * The Explorar destinations draw their own top bar over the list, and the shell reserves no bar height on a route that is
 * not top-level, so each of them has to reserve it itself.
 */
class ExploreTopBarClearanceGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    @Test
    fun `every Explorar destination that overlays its own bar reserves the bar's height`() {
        for (name in listOf("YouTubeBrowseScreen", "NewReleaseScreen", "BrowseScreen")) {
            val s = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/$name.kt").readText()
            assertTrue("$name dibuja su barra encima", s.contains("AuraTopAppBar("))
            assertTrue(
                "$name debe reservar AppBarHeight en el contentPadding",
                Regex("""contentPadding = LocalPlayerAwareWindowInsets\.current\s*\.add\([^)]*AppBarHeight[^)]*\)\)\s*\.asPaddingValues\(\)""")
                    .containsMatchIn(s),
            )
        }
    }

    /**
     * Owner 2026-12-05 («no está adecuado a la interfaz de Aura»): a destination redrawn with the Aura header overlays no
     * bar. Its title is the first item of the list, so it scrolls away with it and can never sit on top of a row, and the
     * list starts under the status bar.
     */
    @Test
    fun `an Explorar destination with the Aura header draws nothing over its list`() {
        val moods = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/MoodAndGenresScreen.kt").readText()
        assertFalse("MoodAndGenresScreen ya no dibuja una barra encima", moods.contains("AuraTopAppBar("))
        val header = moods.indexOf("item(key = \"mood_and_genres_header\"")
        assertTrue("su cabecera es el primer elemento de la lista", header >= 0 && header == moods.indexOf("item("))
        assertTrue(
            "y es la cabecera Aura, con su Atrás",
            Regex("""item\(key = "mood_and_genres_header"[^\n]*\{\s*AuraDetailHeader\(""").containsMatchIn(moods),
        )
        assertTrue("la lista empieza bajo la barra de estado", moods.contains("top = auraStatusBarPadding(),"))
    }
}

package iad1tya.echo.music.ui.tv

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2288. Owner 2026-12-26, from the images he was shown: Inicio «2. Como en la PC» and «Sí, a todas» for Buscar, Novedades,
 * Tu biblioteca, the genres and the menu. His rules: nothing cut, names in full, covers in high quality, glass windows and menus.
 */
class TvPageGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `six whole cards fill the row between the margins`() {
        val row = TvLargeCardWidth.value * TV_LARGE_CARDS_PER_ROW + TvLargeCardGap.value * (TV_LARGE_CARDS_PER_ROW - 1)
        assertEquals(960f - 2 * TvSpacing.Edge.value, row, 0.01f)
        assertTrue("no neighbour's edge shows in the focus room", TvLargeRowInset < TvLargeCardGap)
    }

    @Test
    fun `the focused item is brought in whole, the shortest way, and nothing moves while it is whole`() {
        val spec = TvWholeSpec(8f)
        assertEquals(0f, spec.calculateScrollDistance(offset = 100f, size = 132f, containerSize = 888f), 0f)
        assertEquals("cut on the right", 896f + 132f + 8f - 888f, spec.calculateScrollDistance(896f, 132f, 888f), 0f)
        assertEquals("cut on the left", -148f, spec.calculateScrollDistance(-140f, 132f, 888f), 0f)
        assertEquals("a page as tall as the list goes to its top", 464f, spec.calculateScrollDistance(464f, 464f, 464f), 0f)
    }

    @Test
    fun `a row cut by an edge is not drawn`() {
        assertEquals("whole", 1f, tvWholeAlpha(0, 200, 0, 900), 0f)
        assertEquals("a third hidden above", 0f, tvWholeAlpha(-70, 200, 0, 900), 0f)
        assertEquals("a third hidden below", 0f, tvWholeAlpha(770, 200, 0, 900), 0f)
        assertEquals("taller than the list: never hidden", 1f, tvWholeAlpha(-70, 1000, 0, 900), 0f)
        assertTrue("on its way out", tvWholeAlpha(-20, 200, 0, 900) in 0.4f..0.6f)
    }

    @Test
    fun `every row of Inicio and Novedades is a page as tall as the list`() {
        // Inicio's own rows are the ones inside its LazyColumn or its two shelf builders; a shelf's cards are not rows.
        val home = main("ui/tv/TvHomeScreen.kt")
        val rows = Regex("""\n {8,36}item\(key = (?!"see_all")[^\n]*\{\n\s*(\w+)\(""").findAll(home).map { it.groupValues[1] }.toList()
        assertEquals("the first page, two shelf builders, the chips, the pinned lists, two written out and the moods", 8, rows.size)
        assertEquals(setOf("TvHomeTop", "TvPage"), rows.toSet())
        val news = main("ui/tv/TvNovedadesScreen.kt")
        for (key in listOf("TV_NOV_RECENT", "TV_NOV_UPCOMING")) {
            assertTrue(key, Regex("""item\(key = $key\) \{\s*TvPage\(""").containsMatchIn(news))
        }
        assertTrue(main("ui/tv/TvHomeTop.kt").contains("    TvPage(\n        state = listState,"))
    }

    /** Row 2289, with a photo of his TV: «tu año en Aura de TV me sale cortado con la interfaz, no debería salir nada cortado». */
    @Test
    fun `Tu año is part of the first page, never a row of its own the list can leave cut`() {
        assertTrue(main("ui/tv/TvHomeTop.kt").substringAfter("    TvPage(\n        state = listState,").contains("AuraWrappedHomeCard("))
        assertFalse(main("ui/tv/TvHomeScreen.kt").contains("AuraWrappedHomeCard("))
    }

    @Test
    fun `the rows of Buscar, the genres and Tu biblioteca are drawn only while whole`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        for (key in listOf("tv_recent", "tv_search_tabs")) assertTrue(key, search.contains(".tvWholeOnly(listState, \"$key\")"))
        // Composed before the database answers, the list would stay on the tabs with the recent searches out of sight above them.
        assertTrue(search.indexOf("if (historyOrNull == null) return@Column") in 0 until search.indexOf("item(key = \"tv_recent\")"))
        assertEquals("a genre section's title and its rows", 2, main("ui/tv/TvBrowseScreens.kt").split(".tvWholeInView()").size - 1)
        assertTrue(main("ui/tv/TvSearchTabs.kt").contains(".tvWholeOnly(state, key)"))
        assertTrue(main("ui/tv/TvLibraryScreen.kt").contains(".tvWholeOnly("))
        assertTrue("the rows of a menu too", main("ui/tv/TvMenuHost.kt").contains("shape: Shape = TvMenuRowShape): Modifier = this\n    .tvWholeInView()"))
    }

    @Test
    fun `a mood lands the remote on its own shelves, never on the ones of the mood before`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        assertTrue(home.contains("if (move.chip != selectedChip || move.from === homePage || (opening && moodPages == 0)) return@LaunchedEffect"))
        assertTrue(home.contains("moodTarget = if (selectedChip != chip) TvMoodMove(chip, homePage) else null"))
    }

    @Test
    fun `Tu biblioteca has one colour, its picture's`() {
        val library = main("ui/tv/TvLibraryScreen.kt")
        assertFalse(library.contains(".tvCoverWash(") || library.contains("rememberTvPlayingTint()"))
    }

    @Test
    fun `the voice button says it is listening`() {
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("active = voice.active,"))
    }

    @Test
    fun `the glass is two still gradients, never a sampled backdrop`() {
        val glass = main("ui/tv/TvPage.kt").substringAfter("internal fun Modifier.tvGlass(").substringBefore("\n    }\n")
        assertTrue(glass.contains(".drawWithCache {"))
        for (file in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty().filter { it.extension == "kt" }) {
            for (banned in listOf(".blur(", "hazeChild", "hazeEffect", "withFrameNanos", "rememberInfiniteTransition")) {
                assertFalse("${file.name}: $banned", file.readText().contains(banned))
            }
        }
        assertTrue(main("ui/tv/TvMenuHost.kt").contains(".tvGlass(TvMenuShape, TvGlass.Menu)"))
        assertTrue(main("ui/tv/TvShell.kt").contains(".tvGlass(TvMenuShape, TvGlass.Menu)"))
    }

    @Test
    fun `white names stay legible on any genre's colour`() {
        for (colour in listOf(Color.White, Color.Yellow, Color(0xFFFFCF40), Color(0xFF7FB7FF))) {
            assertTrue(tvGroundOf(colour).luminance() <= TV_TEXT_GROUND_LUMINANCE + 0.001f)
        }
        assertEquals("a dark one is kept", Color(0xFF301020), tvGroundOf(Color(0xFF301020)))
    }

    @Test
    fun `the backdrop downloads the big rendition of a cover, never the list's`() {
        assertEquals(iad1tya.echo.music.ui.utils.COVER_PLAYER_BUCKET, iad1tya.echo.music.ui.utils.canonicalCoverSize(TV_BACKDROP_DECODE_PX))
    }
}

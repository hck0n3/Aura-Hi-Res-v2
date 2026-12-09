package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 978 (owner 2026-12-06): «Las canciones explícitas tienen que salirme como ese estilo que te mandé el
 * indicador. Tiene que salir al inicio» — Apple Music's boxed «E» BEFORE the title, on every list, the mini player,
 * the queue and the TV rows. Source guards (no Android SDK in the unit job): if the badge drifts back after the title,
 * or a row goes back to the plain trailing «E», the owner sees the old style again.
 */
class ExplicitBadgeLeadsTitleGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    @Test
    fun `the shared title puts the badge first, on the first line, and still ellipsises`() {
        val columns = main("ui/newui/AuraTrackColumns.kt")
        val title = columns.substringAfter("internal fun AuraBadgedTitle(").substringBefore("\n}\n")
        val badge = title.indexOf("{ badge() }")
        val text = title.indexOf("Text(\n            text = text,")
        assertTrue("the badge is drawn", badge >= 0)
        assertTrue("the badge comes BEFORE the title text", text > badge)
        assertTrue("6 dp between them", title.contains("Spacer(Modifier.width(6.dp))"))
        // Centred on the FIRST line: a wrapped title keeps the badge on its first line, not between the two.
        assertTrue(title.contains("Modifier.alignBy { it.measuredHeight / 2 }"))
        assertTrue(title.contains("Modifier.alignBy { firstLineMiddle }"))
        assertTrue("a long title still ends with an ellipsis", title.contains("overflow = overflow,"))
        assertTrue(columns.contains("overflow: TextOverflow = AuraDefaultOverflow,"))
        // Not explicit: the plain title, not indented.
        assertTrue(title.contains("if (badge == null) {\n        Text(text = text, style = style, color = color, maxLines = maxLines, overflow = overflow, modifier = modifier)"))
        // The badge keeps its accessibility label.
        assertTrue(columns.substringAfter("internal fun AuraExplicitBadge(").contains("stringResource(R.string.explicit)"))
    }

    @Test
    fun `every list row draws the boxed badge at the start, none keeps the trailing plain E`() {
        val prim = main("ui/newui/AuraPrimitives.kt")
        val row = prim.substringAfter("fun AuraRow(").substringBefore("\n}\n")
        assertTrue(row.contains("explicit: Boolean = false,"))
        assertTrue(row.contains("val explicitBadge: (@Composable () -> Unit)? = if (explicit) ({ AuraExplicitBadge() }) else null"))
        assertEquals("both title branches lead with the badge", 2, count(row, "badge = explicitBadge,"))
        // The trailing slot stays the queue's smart-mix chip, after the title.
        assertTrue(row.lastIndexOf("badge = explicitBadge,") < row.indexOf("titleBadge()"))

        val content = main("ui/newui/AuraContent.kt")
        assertFalse("the plain trailing «E» of the classic row is gone", content.contains("text = \"E\""))
        val songRow = content.substringAfter("fun AuraSongRow(").substringBefore("\n}\n")
        val albumRow = content.substringAfter("fun AuraAlbumTrackRow(").substringBefore("\n}\n")
        for (src in listOf(songRow, albumRow)) {
            // Stacked row and wide columns alike (registry 483 columns keep working), and BitChord's release row of the
            // album / list pages (registry 1030).
            assertEquals(3, count(src, "explicit = explicit,"))
            assertTrue(src.contains("AuraBitChordTrackRow("))
        }
        assertFalse("every song row, not only the Apple-style lists", songRow.contains("appleLayout && explicit"))
        // Album / song cards and posters.
        assertEquals(2, count(content, "badge = if (explicit) ({ AuraExplicitBadge() }) else null,"))
        val tracks = main("ui/newui/AuraTrackColumns.kt").substringAfter("internal fun RowScope.AuraTrackColumns(")
        assertTrue(tracks.contains("badge = if (explicit) ({ AuraExplicitBadge() }) else null,"))
    }

    @Test
    fun `search, Novedades, the mini player and the queue lead with the badge too`() {
        assertTrue(main("ui/newui/AuraSearchWide.kt").contains("badge = if (entry.explicit) ({ AuraExplicitBadge() }) else null,"))
        assertTrue(main("ui/newui/AuraSearchDetailPane.kt").contains("badge = if (entry.explicit) ({ AuraExplicitBadge() }) else null,"))

        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        val hero = novedades.substringAfter("private fun NovedadesHeroInfo(").substringBefore("\n}\n")
        assertTrue(hero.contains("badge = if (album.explicit) ({ AuraExplicitBadge() }) else null,"))
        assertFalse("one «E» in the hero, not a second one in the date row", hero.contains("text = \"E\""))
        // The cover-corner badge of Novedades stays as it is.
        assertTrue(novedades.contains("NovedadesCoverBadges(age = age, explicit = album.explicit)"))

        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
        assertTrue(mini.contains("badge = if (explicit) ({ AuraExplicitBadge() }) else null,"))
        assertFalse("the plain «E» before the artist is gone", mini.contains("text = \"E\""))

        val queue = main("ui/newui/AuraQueue.kt")
        for (line in listOf(
            "explicit = mediaMetadata?.explicit == true,",
            "explicit = window.mediaItem.metadata?.explicit == true,",
            "explicit = metadata.explicit,",
            "explicit = meta.explicit,",
        )) assertTrue("queue row lost its «E»: $line", queue.contains(line))
    }

    @Test
    fun `the TV rows draw the badge before the title, a size up`() {
        val col = main("ui/tv/TvCollectionScreens.kt")
        val row = col.substringAfter("internal fun TvTrackRow(").substringBefore("private fun LazyListScope.tvRelatedShelf(")
        assertTrue(row.contains("explicit: Boolean = false,"))
        // The TV's own fixed text colours: a phone theme the TV ignores (custom text colour) must not hide the «E» there.
        assertTrue(row.contains("badge = if (explicit) ({ AuraExplicitBadge(size = 18.dp, ink = TvColors.OnGround, letter = TvColors.OnGroundMuted) }) else null,"))
        val badge = main("ui/newui/AuraTrackColumns.kt").substringAfter("internal fun AuraExplicitBadge(").substringBefore("\n}\n")
        assertTrue(badge.contains(".background(ink.copy(alpha = 0.20f))"))
        assertTrue(badge.contains("color = letter,"))
        assertTrue(row.contains("overflow = TextOverflow.Ellipsis,"))
        for ((file, lines) in listOf(
            "ui/tv/TvCollectionScreens.kt" to listOf(
                "explicit = song.song.explicit,",
                "explicit = song.explicit,",
                "explicit = song.song.song.explicit,",
            ),
            "ui/tv/TvLibraryListScreens.kt" to listOf("explicit = song.song.explicit,"),
            "ui/tv/TvLocalSongsScreen.kt" to listOf("explicit = song.song.explicit,"),
            "ui/tv/TvArtistItemsScreen.kt" to listOf("explicit = song.explicit,"),
            "ui/tv/TvHistoryScreen.kt" to listOf("explicit = song.explicit,", "explicit = event.song.song.explicit,"),
            "ui/tv/TvWrappedScreen.kt" to listOf("explicit = song?.song?.explicit == true,"),
        )) {
            val src = main(file)
            for (line in lines) assertTrue("$file: $line", src.contains(line))
        }
    }

    @Test
    fun `nothing draws the explicit badge after a title any more`() {
        val after = Regex("""Spacer\(Modifier\.width\(6\.dp\)\)\s*AuraExplicitBadge\(""")
        File(root, "app/src/main/kotlin/com/music/echo/ui").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { assertFalse("${it.name}: «E» after the title", after.containsMatchIn(it.readText())) }
    }
}

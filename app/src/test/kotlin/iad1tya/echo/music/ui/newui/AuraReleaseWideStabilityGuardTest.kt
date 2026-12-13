package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1147 (review of row 1134): the wide release page holds still.
 *  (a) The loading header (row 1070) reserves the collapsed «Acerca de» room beside the sleeve and the real album header is
 *      never shorter there, so Shuffle · Play · Save do not jump when the album arrives.
 *  (b) The sleeve and «Acerca de» are each one movable piece of content placed by the wide and the narrow arrangement, so
 *      crossing the threshold (the split player on a Fold) moves them: the animated cover and «Mostrar más» keep their state.
 * Source guards (no Android SDK in the unit job).
 */
class AuraReleaseWideStabilityGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    @Test
    fun `the loading header keeps the About room and the real one never draws less`() {
        val screen = main("ui/newui/AuraAlbumScreen.kt")
        val preview = screen.substringAfter("private fun AuraAlbumPreviewHeader(").substringBefore("private fun AuraReleaseWideAboutRoom(")
        assertTrue(preview.contains("about = { wide -> if (wide) AuraReleaseWideAboutRoom() },"))
        val real = screen.substringAfter("private fun AuraAlbumReleaseHeader(").substringBefore("private fun AlbumWikipediaSourceLine(")
        assertTrue(real.contains("Box {\n                    if (wide) AuraReleaseWideAboutRoom()\n                    Column(Modifier.fillMaxWidth()"))
        // The room is the collapsed About of a release page: two lines of its text and the «Mostrar más» line, unseen and unheard.
        val room = screen.substringAfter("private fun AuraReleaseWideAboutRoom() {").substringBefore("\n}\n")
        assertTrue(room.contains("Column(Modifier.alpha(0f).clearAndSetSemantics {}) {"))
        assertTrue(room.contains("text = \" \\n \","))
        assertTrue(room.contains(".copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),\n            maxLines = 2,"))
        assertTrue(room.contains("style = androidx.compose.material3.MaterialTheme.typography.labelLarge,"))
        assertTrue(room.contains("modifier = Modifier.padding(vertical = 4.dp),"))
        // …which must match what AuraDetailDescription draws on a release page.
        val description = screen.substringAfter("internal fun AuraDetailDescription(").substringBefore("\n}\n")
        assertTrue(description.contains("val collapsedLines = if (release) 2 else collapsedMaxLines"))
        assertTrue(description.contains(".copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)"))
        assertTrue(description.contains("style = if (release) androidx.compose.material3.MaterialTheme.typography.labelLarge else AuraType.Chip,"))
        assertTrue(description.contains(".padding(vertical = if (release) 4.dp else 8.dp, horizontal = if (release) 0.dp else 4.dp),"))
    }

    @Test
    fun `the sleeve and the About move between the wide and the narrow arrangement`() {
        val header = main("ui/newui/AuraBitChordRelease.kt")
            .substringAfter("internal fun AuraBitChordReleaseHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("val sleeveBox = remember {\n            movableContentOf { side: Dp ->"))
        assertTrue(header.contains("movableContentWithReceiverOf<ColumnScope, Boolean> { aboutWide -> currentAbout?.invoke(this, aboutWide) }"))
        // Remembered once, outside the branch, both branches place the same content.
        assertTrue(header.indexOf("val sleeveBox = remember {") < header.indexOf("if (wide) {\n            Row("))
        assertEquals(2, count(header, "sleeveBox("))
        assertTrue(header.contains("aboutBlock(this, true)"))
        assertTrue(header.contains("if (about != null) aboutBlock(this, false)"))
        assertFalse("no per-branch About call left", header.contains("about(this, true)"))
        assertFalse(header.contains("about?.invoke(this, false)"))
        // The latest lambdas and modifier are read through state, not captured once.
        assertTrue(header.contains("val currentSleeve by rememberUpdatedState(sleeve)"))
        assertTrue(header.contains("val currentSleeveModifier by rememberUpdatedState(sleeveModifier)"))
        assertTrue(header.contains("val currentAbout by rememberUpdatedState(about)"))
    }
}

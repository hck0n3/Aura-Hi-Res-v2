package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-16 («¿Puedes cambiar los estilos de los botones de la radio a estos?», registry row 1420): the radio's
 * category tiles («D · Revista», row 1120) each in its own colour, with a radial-gradient glow at the top start, a 1 dp edge in
 * a lighter tint, the glyph in that tint and the name in white. Pinned: the look stays static gradients (no blur, nothing per
 * frame: rule 7), the six categories keep their own colour and glyph, and every tile stays a selectable tab of one group.
 */
class LiveRadioCategoryTileGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val radio: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/screens/LiveRadioScreen.kt")
            .also { assertTrue("LiveRadioScreen.kt se movió", it.isFile) }.readText()
    }

    private val tile: String by lazy {
        radio.substringAfter("private fun AuraLiveRadioCategoryTile(").substringBefore("\n}\n")
    }

    @Test
    fun `the tile's glow is a cached radial gradient, never a blur or an animation`() {
        assertTrue(tile.contains(".drawWithCache {"))
        assertTrue(tile.contains("Brush.radialGradient("))
        assertTrue(tile.contains("center = Offset(size.width * 0.2f, size.height * 0.25f),"))
        assertFalse(tile.contains(".blur("))
        assertFalse(tile.contains("animate"))
        assertFalse(tile.contains("rememberInfiniteTransition"))
        assertTrue(tile.contains("val shape = RoundedCornerShape(18.dp)"))
        // Row 1421: an opaque card under the tint, so the cover-coloured page ground never shows through.
        assertTrue(tile.contains("onDrawBehind {\n                    // Opaque card first (row 1421): the page ground behind takes the playing cover's colour (row 1078).\n                    drawRect(AURA_RADIO_TILE_DEEP)\n                    drawRect(ground)"))
        assertTrue(tile.contains(".border(if (on) 2.dp else 1.dp, light.copy(alpha = if (on) 0.95f else 0.5f), shape)"))
    }

    @Test
    fun `each category has its own colour and glyph, never the playing cover's`() {
        assertTrue(tile.contains("val accent = radioCategoryAccent(category)"))
        assertFalse(tile.contains("RadioCoverBases"))
        assertFalse(tile.contains("bloom"))
        val accents = radio.substringAfter("private fun radioCategoryAccent(category: RadioCategory): Color = when (category) {")
            .substringBefore("\n}\n")
        val glyphs = radio.substringAfter("private fun radioCategoryGlyph(category: RadioCategory): Int = when (category) {")
            .substringBefore("\n}\n")
        val categories = listOf("Popular", "Music", "Rock", "Jazz", "News", "Worldwide")
        for (category in categories) {
            assertTrue("$category sin color", accents.contains("RadioCategory.$category -> Color(0xFF"))
            assertTrue("$category sin glifo", glyphs.contains("RadioCategory.$category -> R.drawable."))
        }
        val colours = Regex("Color\\(0xFF[0-9A-F]{6}\\)").findAll(accents).map { it.value }.toList()
        assertEquals(categories.size, colours.toSet().size)
        assertTrue(tile.contains("tint = light,"))
    }

    @Test
    fun `every tile stays a selectable tab with its name, and the chosen one keeps its check`() {
        assertTrue(tile.contains(".selectable(selected = on, role = Role.Tab, onClick = onClick)"))
        assertTrue(tile.contains("text = categoryLabel(category),"))
        assertTrue(tile.contains("imageVector = AuraIcons.Check,"))
        assertTrue(tile.contains("if (country != null) {"))
        val tiles = radio.substringAfter("private fun AuraLiveRadioCategoryTiles(").substringBefore("\n}\n")
        assertTrue(tiles.contains(".selectableGroup()"))
        assertTrue(tiles.contains("RadioCategory.entries.chunked(3)"))
        assertTrue(tiles.contains("onClick = { onSelect(category) },"))
    }
}

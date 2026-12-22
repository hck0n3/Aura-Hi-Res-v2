package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1056 (owner 2026-12-09, phone, new design): «Los tamaños de letras y tipos de letras los quiero igual en todo el Inicio
 * y el carrusel y en todo lado a la hora de explorar, para que coincida» — with BitChord (kushagrasinghx/BitChord, GPL-3.0).
 * Only where Inter is in force (`auraInterInForce()`: new design, not TV / car, outside the player and Buscar); today's type
 * everywhere else. Pinned as source text (no Android SDK here).
 */
class AuraBrowseTypeGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `shelf headings outside Inicio take Inicio's titleMedium, the artist page keeps its headlineMedium`() {
        val header = main("ui/newui/AuraContent.kt").substringAfter("fun AuraSectionHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("detailPage: Boolean = false,"))
        assertTrue(header.contains("style = if (auraInterInForce() && !detailPage) AuraType.RowTitle else AuraType.ContentSection,"))
        // Inicio still draws BitChord's own heading first (row 1031).
        assertTrue(header.indexOf("if (LocalAuraBitChordHome.current) {") < header.indexOf("auraInterInForce() && !detailPage"))
        // The four headings of the artist page (own songs, albums, sections, library preview, the cloud's albums of row 1992) are BitChord's page headings.
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertEquals(5, Regex("""AuraSectionHeader\(""").findAll(artist).count())
        assertEquals(5, Regex("""modifier = Modifier\.animateItem\(\),\n\s+detailPage = true,\n\s+\)""").findAll(artist).count())
    }

    @Test
    fun `cards outside Inicio title in BitChord's titleMedium, Inicio's size`() {
        val type = main("ui/newui/AuraType.kt")
        val inter = type.substringAfter("private object AuraInterType {").substringBefore("\n}\n")
        assertTrue(inter.contains("val CoverTitle = AuraTodayType.CoverTitle.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W600, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.05.sp)"))
        // Today's card title (switch off, TV, player, Buscar) is unchanged.
        val today = type.substringAfter("internal object AuraTodayType {").substringAfter("val CoverTitle = TextStyle(").substringBefore("\n    )")
        assertTrue(today.contains("fontSize = 15.sp,") && today.contains("lineHeight = 18.sp,"))
        // The card's own title box still grows from the style it draws.
        val card = main("ui/newui/AuraContent.kt").substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue(card.contains("val titleMinHeight = with(density) { titleStyle.lineHeight.toDp() } + 2.dp"))
    }

    @Test
    fun `mood and genre tiles title in BitChord's titleMedium Bold, Buscar keeps today's chip`() {
        val tile = main("ui/newui/AuraSearchTabs.kt").substringAfter("internal fun AuraGenreTile(").substringBefore("\n}\n")
        assertTrue(tile.contains("val chipStyle = if (auraInterInForce()) AuraType.RowTitle.copy(fontWeight = FontWeight.W700) else AuraType.Chip"))
        // The word measure that decides where the cover goes uses the same style the label draws.
        assertTrue(tile.contains("measurer.measure(it, chipStyle, softWrap = false)"))
        assertEquals(2, Regex("""style = chipStyle,""").findAll(tile).count())
        assertTrue(!tile.contains("style = AuraType.Chip,"))
        // Buscar ▸ Explorar sits inside the keep-today scope, so its tiles keep AuraType.Chip.
        assertTrue(main("ui/newui/NewUiHosts.kt").contains("AuraKeepTodayFace {\n    AuraTvFocusScope { AuraSearchScreen(navController = navController, pureBlack = pureBlack) }"))
    }

    @Test
    fun `item menus wear BitChord's menu row, Ajustes keeps its label`() {
        val menu = main("ui/component/Menu.kt").substringAfter("private fun Material3MenuItemRow(").substringBefore("\n}\n")
        assertTrue(menu.contains("val inter = auraInterInForce()"))
        assertTrue(menu.contains("ProvideTextStyle(auraMenuRowLabel()) {"))
        assertTrue(main("ui/newui/AuraType.kt").contains("if (auraInterInForce()) AuraType.MenuLabel.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-0.3).sp) else AuraType.MenuLabel"))
        assertTrue(menu.contains("AuraType.RowSubtitle.copy(fontSize = 14.sp, lineHeight = 17.sp, letterSpacing = 0.2.sp, color = rowMuted)"))
        assertTrue(menu.contains("AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 17.sp, color = rowMuted)"))
        val head = main("ui/component/NewMenuComponents.kt").substringAfter("fun MenuHeader(").substringBefore("\n}\n")
        assertTrue(head.contains("style = if (auraInterInForce()) AuraType.RowTitle else AuraType.RowTitle.copy(fontSize = 18.sp, lineHeight = 22.sp),"))
        // Ajustes (owner: kept as it is) still draws the shared MenuLabel, untouched.
        val inter = main("ui/newui/AuraType.kt").substringAfter("private object AuraInterType {").substringBefore("\n}\n")
        assertTrue(inter.contains("val MenuLabel = AuraTodayType.MenuLabel.copy(fontFamily = AuraInterText, fontWeight = FontWeight.W400, letterSpacing = 0.2.sp)"))
        assertTrue(main("ui/component/Material3SettingsGroup.kt").contains("AuraType.MenuLabel.copy("))
    }
}

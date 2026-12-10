package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1069 (owner, beta9: «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando de
 * Apple Music» — «en Aura los siento muy pequeños»): on a phone the new design's artist page takes Apple Music's shelf order and
 * sizes, measured on his screenshot (540 px ≙ 411 dp). Tablets, wide panes, the TV and the previous design keep theirs.
 */
class AuraArtistAppleLayoutGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the sizes are the ones measured on the owner's screenshot`() {
        val layout = main("ui/newui/AuraArtistAppleLayout.kt")
        for (line in listOf(
            "internal val AURA_ARTIST_APPLE_COVER_WIDTH = 165.dp",
            "internal val AURA_ARTIST_APPLE_VIDEO_WIDTH = 342.dp",
            "internal val AURA_ARTIST_APPLE_ARTIST_WIDTH = 105.dp",
            "internal val AURA_ARTIST_APPLE_CARD_GAP = 12.dp",
            "internal val AURA_ARTIST_APPLE_SONG_ART = 48.dp",
            "internal val AURA_ARTIST_APPLE_SONG_ROW = 56.dp",
            "internal const val AURA_ARTIST_APPLE_SONGS_PER_PAGE = 5",
        )) assertTrue(line, layout.contains(line))
        // Row 870 (large font): the song slot still grows with its two text lines; 18 + 20 + 18 = the 56 dp row at 100 %.
        assertTrue(layout.contains("maxOf(AURA_ARTIST_APPLE_SONG_ROW, AuraType.RowTitle.lineHeight.toDp() + AuraType.RowSubtitle.lineHeight.toDp() + AURA_ARTIST_APPLE_SONG_TEXT_PAD)"))
        assertTrue(layout.contains("internal val AURA_ARTIST_APPLE_SONG_TEXT_PAD = 18.dp"))
        // The user's «Inicio enriquecido» / grid size still scale the cards, as on the new Inicio.
        assertTrue(layout.contains("} * userScale"))
        assertTrue(layout.contains("auraArtistAppleCardWidth(auraContentKind(item), userScale) / auraTypeVisual(item).shelfWidth"))
        // Singles & EP right after the albums, before the videos; everything else keeps the shared Apple ranking.
        assertTrue(layout.contains("if (ArtistExtraSources.isSinglesShelf(title)) 9 else 2 * appleArtistSectionRank(title)"))
    }

    @Test
    fun `only a phone with the new design takes it, and every piece of the page reads the same switch`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("val artistApple = newHomeScale?.takeIf { !wideTop && headerWidth == null }"))
        assertTrue(artist.contains("if (artistApple != null) auraArtistAppleSectionOrder(onlineArtistSections.map { it.title }) else onlineArtistSections.indices.toList()"))
        // Headings (own songs, albums, sections, «Tu biblioteca»): the chevron after the title.
        assertEquals(3, Regex(Regex.escape("chevronAfterTitle = artistApple != null,")).findAll(artist).count())
        assertTrue(artist.contains("chevronAfterTitle = apple,"))
        // Song blocks (local songs, sections, «Tu biblioteca»): Apple's pages of five; their rows Apple's 48 dp cover.
        assertTrue(artist.contains("} else if (apple) {\n        AuraArtistAppleSongPages(itemCount = itemCount, modifier = modifier, itemContent = itemContent)"))
        assertEquals(2, Regex(Regex.escape("artworkSize = if (bitChord) AURA_BITCHORD_ROW_ART else if (apple) AURA_ARTIST_APPLE_SONG_ART else 50.dp,")).findAll(artist).count())
        assertEquals("local songs, their rows, the section songs, their rows and the three «Tu biblioteca»", 7, Regex(Regex.escape("apple = artistApple != null,")).findAll(artist).count())
        // Cards: the three shelves and the local albums.
        assertEquals(2, Regex(Regex.escape("cardScale = artistApple?.let { auraArtistAppleCardScale(item, it) }")).findAll(artist).count())
        assertTrue(artist.contains("val albumW = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Album, it) }"))
        assertTrue(artist.contains("width = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Artist, it) }"))
        assertTrue(artist.contains("LocalAuraShelfMetrics provides if (bitChord) AuraBitChordShelfMetrics else if (artistApple != null) AuraArtistAppleShelfMetrics else null,"))
        // Every other screen's heading is untouched: the chevron after the title is opt-in.
        val header = main("ui/newui/AuraContent.kt").substringAfter("fun AuraSectionHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("chevronAfterTitle: Boolean = false,"))
        assertTrue(header.contains("modifier = Modifier.weight(1f, fill = !chevronAfterTitle),"))
        assertTrue(header.contains("size = if (chevronAfterTitle) 24.dp else 18.dp,"))
        assertTrue(header.contains("tint = if (chevronAfterTitle) accent else AuraPalette.OnGroundMuted,"))
        // The TV draws its own artist page and never this layout.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertTrue(tv.name, !tv.readText().contains("AuraArtistApple") && !tv.readText().contains("auraArtistApple"))
        }
    }
}

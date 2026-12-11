package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1069 (owner, beta9: «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando de
 * Apple Music» — «en Aura los siento muy pequeños»): on a phone the new design's artist page takes Apple Music's shelf order and
 * sizes, measured on his screenshot (540 px ≙ 411 dp) — and, his decision, «nunca más pequeño que hoy»: where Apple's element is
 * smaller, Aura's own size stays. Tablets, wide panes, the TV and the previous design keep theirs.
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
            // «Nunca más pequeño que hoy»: Apple's 105 dp similar artists would shrink Aura's 150 dp.
            "internal val AURA_ARTIST_APPLE_ARTIST_WIDTH = 150.dp",
        )) assertTrue(line, layout.contains(line))
        // The user's «Inicio enriquecido» / grid size still scale the cards, as on the new Inicio.
        assertTrue(layout.contains("} * userScale"))
        // Review fix: on a narrower phone the video keeps Apple's share of the width (never past the screen), 248 dp at least.
        assertTrue(layout.contains("internal val AURA_ARTIST_APPLE_PHONE_WIDTH = 411.dp"))
        assertTrue(layout.contains("(paneWidth * (AURA_ARTIST_APPLE_VIDEO_WIDTH / AURA_ARTIST_APPLE_PHONE_WIDTH))\n        .coerceIn(AURA_NEW_HOME_VIDEO_WIDTH, AURA_ARTIST_APPLE_VIDEO_WIDTH)"))
        assertTrue(layout.contains("AuraContentKind.Video -> auraArtistAppleVideoWidth(paneWidth)"))
        assertTrue(layout.contains("auraArtistAppleCardWidth(auraContentKind(item), userScale, paneWidth) / auraTypeVisual(item).shelfWidth"))
        // Same ranking as the shared Apple Music artist-page order (singles after albums, before videos).
        assertTrue(layout.contains("internal fun auraArtistAppleSectionRank(title: String): Int = appleArtistSectionRank(title)"))
        assertTrue(layout.contains("orderedTitles.indexOfFirst { auraArtistAppleSectionRank(it) > 1 }"))
    }

    @Test
    fun `only a phone with the new design takes it, and every piece of the page reads the same switch`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("val artistApple = newHomeScale?.takeIf { !wideTop && headerWidth == null }"))
        assertTrue(artist.contains("val applePaneWidth = maxWidth"))
        assertTrue(artist.contains("if (artistApple != null) auraArtistAppleSectionOrder(onlineArtistSections.map { it.title }) else onlineArtistSections.indices.toList()"))
        // Headings (own songs, albums, sections, «Tu biblioteca»): the chevron after the title.
        assertEquals(3, Regex(Regex.escape("chevronAfterTitle = artistApple != null,")).findAll(artist).count())
        assertTrue(artist.contains("chevronAfterTitle = apple,"))
        // «Nunca más pequeño que hoy»: the song blocks keep Aura's pages of four 66 dp rows with 50 dp covers (Apple's 48 / 56 are smaller).
        val songBlock = artist.substringAfter("private fun AuraArtistSongBlock(").substringBefore("\n}\n")
        assertTrue(songBlock.contains("AuraSongPages(") && !songBlock.contains("apple"))
        assertEquals(2, Regex(Regex.escape("artworkSize = if (bitChord) AURA_BITCHORD_ROW_ART else 50.dp,")).findAll(artist).count())
        assertEquals("the three «Tu biblioteca» headings", 3, Regex(Regex.escape("apple = artistApple != null,")).findAll(artist).count())
        // Cards: the three shelves and the local albums.
        assertEquals(2, Regex(Regex.escape("cardScale = artistApple?.let { auraArtistAppleCardScale(item, it, applePaneWidth) }")).findAll(artist).count())
        assertTrue(artist.contains("val albumW = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Album, it, applePaneWidth) }"))
        assertTrue(artist.contains("width = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Artist, it, applePaneWidth) }"))
        // «Nunca más pequeño que hoy»: the gaps between cards stay Aura's 14 dp (Apple's 12 dp are smaller).
        assertTrue(artist.contains("CompositionLocalProvider(LocalAuraShelfMetrics provides if (bitChord) AuraBitChordShelfMetrics else null) {"))
        assertTrue(!main("ui/newui/AuraArtistAppleLayout.kt").contains("ShelfMetrics"))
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

    @Test
    fun `essential albums come from the Apple page already read, only as items the page can open`() {
        // Read from the same artist page (no other request), kept with the Apple shelves, never from a namesake's page.
        val parser = main("utils/AppleMusicArtistPage.kt")
        assertTrue(parser.contains("\"Essentials\" -> items.mapNotNullTo(essentials) { item ->"))
        assertTrue(parser.contains("val lockup = item[\"horizontalLockup\"].obj() ?: return@mapNotNullTo null"))
        // «More To Hear» is Apple Music radio only (nothing Aura can open): not read.
        assertTrue(!parser.contains("MoreToHear"))
        val extras = main("ui/screens/artist/ArtistExtraSources.kt")
        assertTrue(extras.contains("            essentials = apple.essentials,\n"))
        assertTrue(extras.contains("                essentials.ifEmpty { other.essentials },\n"))
        assertTrue(extras.contains("appearsOn = emptyList(), latestRelease = null, essentials = emptyList(),"))
        // Each one is the page's own item of it, else no row: nothing searched, no dead tap.
        val resolver = extras.substringAfter("internal fun essentialItems(").substringBefore("\n    }\n")
        assertTrue(resolver.contains("sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }"))
        assertTrue(
            resolver.contains(
                "val item = own.firstOrNull { appleIds[it.id] == essential.appleId } ?: essentialByTitle(essential, ownAlbums)",
            ),
        )
        // Albums already on the page are recorded in appleIds (they never enter the missing-releases map).
        assertTrue(
            extras.contains(
                "for (album in apple.studioAlbums + apple.singles + apple.liveAlbums + apple.compilations) {\n" +
                    "                    onOwnPage(album)?.let { put(it.id, album.appleId) }\n" +
                    "                }",
            ),
        )
        // Third review — one strict title rule. Albums shelves only (none recognised: no title match), never a single or an EP, one
        // record with two browse ids counted once.
        assertTrue(
            resolver.contains(
                "val ownAlbums = sections.filter { isAlbumsShelf(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()\n" +
                    "            .filterNot { isEpOrSingle(it.title) }.distinctBy(ArtistDiscography::keyOf)",
            ),
        )
        // Fourth review — an allow list on both sides: the whole title, only its edition parts dropped ([editionKey]); exactly one
        // album with that key, or none; never two years more than one apart.
        val byTitle = extras.substringAfter("private fun essentialByTitle(").substringBefore("\n    }\n")
        assertTrue(byTitle.contains("val key = editionKey(essential.title)"))
        assertTrue(byTitle.contains("val album = albums.filter { editionKey(it.title) == key }.singleOrNull() ?: return null"))
        assertTrue(byTitle.contains("return if (appleYear != null && ytYear != null && abs(appleYear - ytYear) > 1) null else album"))
        val editionKey = extras.substringAfter("internal fun editionKey(").substringBefore("\n    }\n")
        assertTrue(editionKey.contains("BRACKETED_PART.replace(title) { if (isEditionOnly(it.groupValues[1])) \" \" else it.value }"))
        assertTrue(editionKey.contains("if (!isEditionOnly(dash.groupValues[1])) break"))
        val editionOnly = extras.substringAfter("private fun isEditionOnly(").substringBefore("\n    }\n")
        assertTrue(editionOnly.contains("if (words.none { it in EDITION_ONLY_WORDS }) return false"))
        assertTrue(
            editionOnly.contains(
                "words.all { it in EDITION_ONLY_WORDS || EDITION_NUMBER.matches(it) || (anchored && it in ANCHORED_EDITION_WORDS) }",
            ),
        )
        assertTrue(extras.contains("private val ANCHORED_EDITION_WORDS = setOf(\"version\", \"super\", \"s\")"))
        // No word of another record is allowed as an edition word.
        val allowed = extras.substringAfter("private val EDITION_ONLY_WORDS = setOf(").substringBefore(")")
        for (word in listOf("live", "mix", "remix", "remixed", "version", "taylor", "album", "sessions", "acoustic", "stripped", "feat")) {
            assertTrue(word, !allowed.contains("\"$word\""))
        }
        // The rules it replaces are gone: no fallback shelves, no reissue look-past-the-year, no «first that fits», no deny list.
        for (gone in listOf(
            "essentialAlbumShelves", "sameEssentialReissue", "onlyEssentialCandidate", "sameRecordBrackets", "namesAnotherVersion",
            "OTHER_RECORD_WORD",
        )) {
            assertTrue(gone, !extras.contains(gone))
        }
        val sameRelease = extras.substringAfter("internal fun sameRelease(").substringBefore("\n    }\n")
        assertTrue(!sameRelease.contains("Reissue"))
        assertTrue(!resolver.contains("search"))

        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("ArtistExtraSources.essentialItems("))
        assertFalse(artist.contains("if (artistApple == null) emptyList() else ArtistExtraSources.essentialItems("))
        assertTrue(artist.contains("if (position == appleEssentialsIndex) essentialAlbumItems()"))
        assertTrue(artist.contains("if (appleEssentialsIndex >= onlineArtistSections.size) essentialAlbumItems()"))
        val wiring = artist.substringAfter("val essentialAlbumItems = {").substringBefore("appleSectionOrder.forEachIndexed")
        assertTrue(wiring.contains("onYtItemClick(item)") && wiring.contains("openYtMenu(item)"))
        val rows = main("ui/newui/AuraArtistAppleLayout.kt")
        assertTrue(rows.contains("internal val AURA_ARTIST_APPLE_ESSENTIAL_ART = 102.dp"))
        assertTrue(rows.contains("orderedTitles.indexOfFirst { auraArtistAppleSectionRank(it) > 1 }.takeIf { it >= 0 } ?: orderedTitles.size"))
        assertTrue(rows.contains("subtitle = essential.description,"))
        assertTrue(rows.contains("onClick = { onClick(item) },") && rows.contains("onLongClick = { onLongClick(item) },"))
        assertTrue(rows.contains("AuraIconGlyph(icon = AuraIcons.ChevronRight,"))
    }
}

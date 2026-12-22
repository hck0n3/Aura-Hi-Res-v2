package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1207. Owner 2026-12-14 (dictated): «LA PARTE DE ABAJO DE TU AÑO EN AURA, DONDE SALEN LOS GÉNEROS, QUIERO QUE TENGA
 * EL MISMO ESTILO DE LOS GÉNEROS DE LA BÚSQUEDA, Y LAS LISTAS TAMBIÉN: QUIERO EL MISMO ESTILO DE TODO AURA DENTRO DE ESE APARTADO».
 * The page's shelves (lists, songs, artists, albums) are Aura's shelf ([AuraShelf]) of Aura's card ([AuraCoverCard]) at Aura's size
 * for each kind, and its genres are Buscar's tile with Buscar's rule — the same composables, not copies. Every item, its order, its
 * number and its tap stay. There is no Android SDK in the unit job: the wiring is pinned as text, the numbers as pure functions.
 */
class AuraWrappedSharedStyleGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    private val screen by lazy { code(main("ui/newui/AuraWrappedScreen.kt")) }

    /** The lower part of the page: from the top songs shelf to the end of the genres. */
    private val lower by lazy {
        screen.substringAfter("item(key = \"wrapped_hub_songs\"").substringBefore("if (portada) AuraWrappedTopScrim(listState)")
            .also { assertTrue("the lower part moved", it.contains("item(key = \"wrapped_hub_genres\"")) }
    }

    @Test
    fun `the shelves are Aura's shelf, never a bespoke row`() {
        assertEquals("songs, genre lists, artists, albums", 4, Regex("""\bAuraShelf \{""").findAll(lower).count())
        assertFalse(lower.contains("LazyRow("))
        assertFalse("the bespoke shelf is gone", screen.contains("AuraWrappedShelf"))
    }

    @Test
    fun `songs, artists and albums are Aura's card at Aura's size and shape for their kind`() {
        assertTrue(screen.contains("val newHomeScale = rememberAuraNewHomeScale()"))
        assertTrue("the new Inicio's sizes and its wide-pane rule", screen.contains("val sizingPaneDp = auraWideSizingPaneDp()"))
        assertTrue(screen.contains("newHomeScale?.let { auraNewHomeCardWidth(kind, it, sizingPaneDp) } ?: auraTypeVisual(kind).shelfWidth"))
        for (kind in listOf("Song" to "songVisual", "Artist" to "artistVisual", "Album" to "albumVisual")) {
            assertTrue(screen.contains("val ${kind.second} = auraTypeVisual(AuraContentKind.${kind.first})"))
            assertTrue(lower.contains("width = cardWidth(${kind.second}.kind),"))
            assertTrue(lower.contains("ratio = ${kind.second}.ratio,"))
            assertTrue(lower.contains("shape = ${kind.second}.shape,"))
        }
        assertEquals("one shared card per song, artist and album", 3, Regex("""\bAuraCoverCard\(""").findAll(lower).count())
        assertFalse("no fixed card size left", Regex("""width = 128\.dp|size = 150\.dp""").containsMatchIn(lower))
        assertTrue("the playing badge, as every song card", lower.contains("isActive = entry.id == mediaMetadata?.id,"))
        assertTrue(screen.contains("val isPlaying = playerConnection?.isEffectivelyPlaying?.collectAsState()?.value == true"))
    }

    @Test
    fun `the lists are Aura's card too, whole name and their two-line description`() {
        assertEquals("the top songs list and one per genre", 2, Regex("""\bAuraWrappedListCard\(\n""").findAll(lower).count())
        assertFalse(lower.contains("AuraWrappedListCover("))
        assertEquals(2, Regex("""width = cardWidth\(AuraContentKind\.Playlist\),""").findAll(lower).count())
        val card = screen.substringAfter("private fun AuraWrappedListCard(").substringBefore("\n}\n")
        assertTrue(card.contains("AuraCoverCard("))
        // Row 1237 («En tu año en aura las playlist no se ven con el nuevo diseño»): the frame every list Aura makes wears, ONE cover.
        assertTrue(card.contains("thumbnailUrl = cover.url,"))
        assertTrue("row 1003's fallback: the song's id", card.contains("seed = cover.seed(title),"))
        assertTrue(card.contains("generated = auraWrappedListFrame(title),"))
        assertFalse("no square of four covers over the card", card.contains("badge ="))
        assertTrue(card.contains("fullTitle = true,") && card.contains("subtitleLines = 2,"))
        // Review of row 1207: the ring the list cover drew on the car / a d-pad box (no AuraTvFocusScope on this page).
        assertTrue(card.contains("val isTvOrCar = rememberIsTvOrCar()"))
        assertTrue(card.contains("modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),"))
        // The list page and the TV keep their cover: the same frame with the same one cover, nothing written on it (row 1232).
        val cover = screen.substringAfter("internal fun AuraWrappedListCover(").substringBefore("\n}\n")
        // Row 1237 review: the new design's header is the clean cover, as a saved list's (rows 1049/1080); TV and the old design, the frame.
        assertTrue(cover.contains("val frame = if (auraBitChordChrome()) null else auraWrappedListFrame(title)"))
        assertTrue(cover.contains("AuraCover(thumbnailUrl = cover.url, size = size, seed = cover.seed(title), decodeTo = 512, generated = frame)"))
        assertFalse("no label over the cover", cover.contains("Text("))
        assertTrue(
            "Aura's origin, as every list Aura makes",
            screen.contains("internal fun auraWrappedListFrame(title: String): AuraGeneratedCover = auraListCover(AuraCoverOrigin.Aura, title, title).copy(ownArt = false)"),
        )
        assertFalse("no 2×2 left on the page", screen.contains("AuraWrappedListArt(") || screen.contains("AuraWrappedGenreListArt("))
        // Row 1237 review: the full-bleed cover of «A · Foto del Nº 1», the window's width wide, at the album hero's sharpness.
        val bleed = main("ui/newui/AuraWrappedTopSongs.kt").substringAfter("private fun AuraWrappedListBleed(").substringBefore("\n}\n")
        assertTrue(bleed.contains("val lean = rememberLeanMode()") && bleed.contains("decodeTo = if (lean) 640 else 1200,"))

        val coverCard = main("ui/newui/AuraContent.kt").substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue("every other card keeps one line", coverCard.contains("subtitleLines: Int = 1,"))
        assertTrue(coverCard.contains("val subtitleBlockHeight = with(density) { AuraType.RowSubtitle.lineHeight.toDp() } * subtitleLines + 2.dp"))
        assertTrue(coverCard.contains("maxLines = subtitleLines,"))
    }

    @Test
    fun `the genres are Buscar's tile with Buscar's rule`() {
        assertTrue(screen.contains("val genreDial = rememberAuraSearchDialPhone()"))
        assertTrue(screen.contains("val genreWide = rememberAuraWideTabs()"))
        val genres = lower.substringAfter("item(key = \"wrapped_hub_genres\"")
        assertTrue(genres.contains("val columns = auraExploreTileColumns(maxWidth, LocalDensity.current.fontScale, genreDial, genreWide, sizingPaneDp)"))
        assertTrue(genres.contains("genres.chunked(columns).forEach { row ->"))
        assertTrue(genres.contains("minHeight = auraExploreTileHeight(genreDial, genreWide, sizingPaneDp),"))
        assertTrue("solid in the new design, as Buscar", genres.contains("solid = newHomeScale != null,"))
        assertTrue(genres.contains("compact = genreDial,"))
        assertFalse("no glass of its own", genres.contains("glass ="))

        val search = code(main("ui/newui/AuraSearchTabs.kt"))
        assertTrue(search.contains("val solidTiles = rememberAuraNewHomeScale() != null"))
        assertTrue(search.contains("val tileHeight = auraExploreTileHeight(dial, wideTabs, sizingPane)"))
        assertTrue(search.contains("val columns = auraExploreTileColumns(maxWidth, LocalDensity.current.fontScale, dial, wideTabs, sizingPane)"))
        assertTrue(search.contains("val wideTabs = rememberAuraWideTabs()"))
        assertTrue(main("ui/newui/AuraSearchScreen.kt").contains("LocalAuraSearchDialHeader provides if (dialPhone) dialHeader else null"))
    }

    @Test
    fun `Buscar's tile numbers are unchanged`() {
        assertEquals("a 360 dp dial phone: three", 3, auraExploreTileColumns(360.dp, 1f, dial = true, wide = false))
        assertEquals("large font on it: two, so a long word is not cut", 2, auraExploreTileColumns(360.dp, 1.3f, dial = true, wide = false))
        assertEquals(2, auraExploreTileColumns(412.dp, 1f, dial = false, wide = false))
        assertEquals(auraExploreColumns(1100.dp, wide = true), auraExploreTileColumns(1100.dp, 1f, dial = false, wide = true))
        assertEquals(58.dp, auraExploreTileHeight(dial = true, wide = false))
        assertEquals(84.dp, auraExploreTileHeight(dial = false, wide = true))
        assertEquals(64.dp, auraExploreTileHeight(dial = false, wide = false))
    }

    @Test
    fun `every item, its number and its tap stay`() {
        assertEquals("songs, artists and albums keep their number", 3, Regex("""title = "\$\{index \+ 1\}\. """).findAll(lower).count())
        assertTrue(lower.contains("playTopSongs(entry.id, false)"))
        assertTrue(lower.contains("onLongClick = song?.let { s -> { openSongMenu(s) } },"))
        assertTrue(lower.contains("onClick = onOpenList,"))
        assertTrue(lower.contains("onClick = { onOpenGenreList(list.genre.key) },"))
        assertTrue(lower.contains("navController.navigateOnce(\"artist/\${entry.id}\")"))
        assertTrue(lower.contains("onClick = if (albumId == null) null else ({"))
        assertTrue(lower.contains("onStories(WrappedHub.storyIndex(cards, WrappedHub.Tile.TOP_GENRES))"))
        assertTrue("the artist's time", lower.contains("subtitle = StatsFormat.hoursMinutes(entry.playTimeMs),"))
        assertTrue("the description", lower.contains("subtitle = stringResource(R.string.wrapped_hub_top_songs_list_body),"))
        assertTrue("the count", lower.contains("subtitle = pluralStringResource(R.plurals.n_song, list.songs.size, list.songs.size),"))
        val order = listOf("wrapped_hub_songs", "wrapped_hub_genre_lists", "wrapped_hub_artists", "wrapped_hub_albums", "wrapped_hub_genres")
            .map { screen.indexOf("item(key = \"$it\"") }
        assertTrue("the same order", order.all { it >= 0 } && order == order.sorted())
    }
}

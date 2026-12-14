package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1236 — owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»; YouTube's 2×2 collage →
 * «Recortar la 1.ª»; the grids Aura builds → «Sí, en todas»; and «Las playlist que ya solo vienen con una portada de YouTube las
 * dejas tal cual con la misma portada». The exact rule on real URL shapes and sizes, and the wiring (source guards: no Android SDK
 * here). Row 1236 review: the collage is told by its URL shape and the size YouTube serves it at, never guessed from its pixels.
 */
class AuraListCollageGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun body(src: String, start: String) = src.substringAfter(start).substringBefore("\n}\n")

    // Shapes measured on YouTube Music (2026-12-14): a community list's collage, an artist playlist's, a list maker's upload.
    private val collage = "https://yt3.googleusercontent.com/l3XBaFJxI4EpUT_SGVyvH86chsusT4G2WQCIeG0mGzxO6hglnOBuvGl7UI6hF50BM3BCjH8ZBg=s1200"
    private val collageGgpht = "https://yt3.ggpht.com/Ev-9iyOd_H2ymVcongFGd2IHN5TTuyIj1VdkgJtM7Ge1ZshaLu1Ro7oIIPPJZYWVvxTWOYZU7lc=s576"
    private val upload = "https://yt3.googleusercontent.com/grJ0j7ianfFT4MFqgV-OR8qZvCz0H-t62jQzD1o3lx9MJoLfs6SH7KUnVHFGiuS2E8EWFQgs9gOvNxPD=w544-h544-l90-rj"

    @Test
    fun `only YouTube's list picture shape is asked whole - at 1200, above the collage's 1000`() {
        assertEquals(collage, AuraCollage.requestUrl(collage))
        assertEquals(collageGgpht.substringBeforeLast('=') + "=s1200", AuraCollage.requestUrl(collageGgpht))
        assertEquals(1000, AuraCollage.SIDE)
        assertEquals(1200, AuraCollage.REQUEST_SIDE)
        assertNull("a maker's own upload: another shape, drawn as it comes", AuraCollage.requestUrl(upload))
        assertNull("an album / song cover", AuraCollage.requestUrl("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"))
        assertNull("a video's picture", AuraCollage.requestUrl("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        assertNull("a channel's square", AuraCollage.requestUrl("https://i.ytimg.com/pl_c/PLx/studio_square_thumbnail.jpg?sqp=a&rs=b"))
        assertNull("an artist's avatar", AuraCollage.requestUrl("https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj"))
        assertNull("the ✎ crop", AuraCollage.requestUrl("content://com.echomusic.music.provider/cover/1.jpg"))
        assertNull("Spotify", AuraCollage.requestUrl("https://mosaic.scdn.co/640/ab67616d0000b273"))
        assertNull(AuraCollage.requestUrl("http://yt3.ggpht.com/abc=s1200"))
        assertNull(AuraCollage.requestUrl(""))
        assertNull(AuraCollage.requestUrl(null))
    }

    @Test
    fun `only a picture served at exactly 1000 x 1000 is the collage - YouTube's own designed covers come at 1200`() {
        assertTrue(AuraCollage.isCollage(1000, 1000))
        assertFalse("charts, «Released», editorial lists", AuraCollage.isCollage(1200, 1200))
        assertFalse(AuraCollage.isCollage(999, 1000))
        assertFalse(AuraCollage.isCollage(1000, 1200))
        assertFalse("never asked whole: not a collage", AuraCollage.isCollage(500, 500))
    }

    @Test
    fun `Spotify's grid of a list is its first cover, exactly - the owner's «Sí, en todas»`() {
        // Owner 2026-12-14: «No quiero cuadrícula en las listas», and for the grids not YouTube's: «Sí, en todas». A mosaic is four
        // 40-hex image ids; the first is the cover drawn top-left (measured on mosaic.scdn.co with four known covers).
        val a = "ab67616d0000b273" + "1".repeat(24)
        val b = "ab67616d0000b273" + "2".repeat(24)
        val c = "ab67616d0000b273" + "3".repeat(24)
        val d = "ab67616d0000b273" + "4".repeat(24)
        assertEquals("https://i.scdn.co/image/$a", auraSpotifyMosaicFirst("https://mosaic.scdn.co/640/$a$b$c$d"))
        assertEquals("https://i.scdn.co/image/$b", auraSpotifyMosaicFirst("https://mosaic.scdn.co/300/$b$a$c$d"))
        for (other in listOf("https://i.scdn.co/image/$a", "https://mosaic.scdn.co/640/$a$b$c", collage, upload, "")) {
            assertEquals("returned as it came: $other", other, auraSpotifyMosaicFirst(other))
        }
    }

    @Test
    fun `the cut is a stable, cached transformation that keeps any other picture as it came and logs nothing`() {
        val src = main("ui/newui/AuraListCollage.kt")
        assertFalse("never guessed from the pixels", src.contains("AuraCollageSeam") || src.contains("getPixels"))
        assertTrue(src.contains("override val cacheKey = \"auraCollageTopLeft:v2:\$targetPx\""))
        assertTrue(src.contains("val cut = if (AuraCollage.isCollage(input.width, input.height)) {"))
        assertTrue("the top-left cover", src.contains("Bitmap.createBitmap(software, 0, 0, input.width / 2, input.height / 2)"))
        assertTrue("brought down, never up", src.contains("if (targetPx <= 0 || longest <= targetPx) return cut"))
        assertTrue(src.contains("val whole = AuraCollage.requestUrl(picture) ?: return data(picture)"))
        assertTrue("asked whole: never decoded below the collage", src.contains("data(whole).size(CoilSize.ORIGINAL).transformations(AuraCollageTopLeft(targetPx))"))
        assertFalse("nothing to app.log", src.contains("AppLogger") || src.contains("Log."))
    }

    @Test
    fun `every frame's three copies and a list's plain cover ask for the same list-art request`() {
        val art = body(main("ui/newui/AuraFramedCover.kt"), "internal fun AuraFramedArt(")
        // Row 1236 review: only the list's own picture is cut — a song's cover standing in (a 2×2 artwork such as «Let It Be») never.
        assertTrue("row 1003's fallback for a song's cover", art.contains("val fallbackUrl = if (cover.ownArt) null else youtubeCoverOrFallback(seed, null)"))
        val stack = art.substringAfter("for (turn in listOf(-1f, 1f, 0f)) {")
        assertTrue("one image, the same request for the three copies", stack.split("AuraStableCoverImage(").size == 2 && stack.contains("listArt = cover.ownArt,"))
        assertTrue(stack.contains("fallbackUrl = fallbackUrl,"))
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue("a list's own picture by default", generated.contains("    val ownArt: Boolean = true,\n)"))
        assertTrue("a library list without one draws its first song's", generated.contains(")?.copy(ownArt = playlist.thumbnailUrl != null)"))
        assertTrue(
            "«Tu año en Aura» draws a song's cover",
            main("ui/newui/AuraWrappedScreen.kt").contains("auraListCover(AuraCoverOrigin.Aura, title, title).copy(ownArt = false)"),
        )

        val content = main("ui/newui/AuraContent.kt")
        val cover = body(content, "fun AuraCover(")
        assertTrue(cover.contains("listArt: Boolean = LocalAuraListArt.current,"))
        assertTrue(cover.contains("fallbackUrl = youtubeCoverOrFallback(seed, null),\n                listArt = listArt,"))
        val image = content.substringAfter("fun AuraStableCoverImage(").substringBefore("/** Upgrade ytimg URLs")
        assertTrue(image.contains("fun ImageRequest.Builder.cover(picture: String) = if (listArt) auraListArt(picture, decodeTo ?: AURA_LIST_ART_DEFAULT_PX) else data(picture)"))
        assertTrue("both requests of the chain", image.contains(".cover(shown)") && image.contains(".cover(current)"))
        assertFalse(image.contains(".data(shown)") || image.contains(".data(current)") || image.contains("transformations("))
        assertTrue("Spotify's grid → its first cover on every surface", image.contains("fun requestData(raw: String) = auraSpotifyMosaicFirst(raw).let {"))
        for (start in listOf("fun AuraCoverCard(", "fun AuraSongRow(")) {
            val composable = body(content, start)
            assertTrue(start, composable.contains("listArt: Boolean = LocalAuraListArt.current,") && composable.contains("listArt = listArt,"))
        }
        assertTrue("off by default: songs, albums and artists are never cut", main("ui/newui/AuraListCollage.kt").contains("staticCompositionLocalOf { false }"))
    }

    @Test
    fun `a list page's colours are its first cover's - rows 360 and 1028`() {
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("AuraCoverFocusEffect(screenCover, listArt = true)"))
        assertTrue(online.contains("rememberAuraBloomForCover(screenCover, mediaMetadata?.id, listArt = true)"))
        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue("never a song's cover standing in", local.contains("val screenListArt = playlist?.playlist?.thumbnailUrl != null"))
        assertTrue(local.contains("AuraCoverFocusEffect(screenCover, listArt = screenListArt)"))
        assertTrue(local.contains("rememberAuraBloomForCover(screenCover, mediaMetadata?.id, listArt = screenListArt)"))

        val focus = main("ui/newui/AuraCoverFocus.kt")
        assertTrue(focus.contains("fun keyOf(url: String, listArt: Boolean = false): String = (if (listArt) LIST_ART_KEY else \"cover:\") + url"))
        assertTrue(focus.contains("AuraCoverFocus.Cover(AuraCoverFocus.keyOf(coverUrl, listArt), coverUrl, detailPage)"))
        assertTrue(focus.contains("rememberAuraBloomFromUrl(AuraCoverFocus.keyOf(coverUrl, listArt), coverUrl)"))
        val bloom = main("ui/newui/AuraBloom.kt")
        assertEquals("the bloom and the flat ground", 2, bloom.split("listArt = AuraCoverFocus.isListArt(mediaId))").size - 1)
        val extract = bloom.substringAfter("internal suspend fun extractAuraBloom(").substringBefore(".build()")
        assertTrue(extract.contains("val source = auraSpotifyMosaicFirst(thumbnailUrl)") && extract.contains(".data(source)"))
        val cut = extract.indexOf(".apply { if (listArt) auraListArt(source, 100) }")
        assertTrue("after .size(100, 100), which would undo the whole-picture request", cut > extract.indexOf(".size(100, 100)"))
    }

    @Test
    fun `the plain covers of a list off its page cut it too - Inicio, Buscar, fijados and the TV`() {
        val pins = listOf(
            "ui/newui/AuraHomeScreen.kt" to "listArt = item is PlaylistItem,",
            "ui/newui/AuraLiveSearch.kt" to "listArt = item is PlaylistItem,",
            "ui/newui/AuraLiveSearch.kt" to "listArt = item.playlist.thumbnailUrl != null,",
            "ui/newui/AuraSearchSuggestions.kt" to "listArt = item is PlaylistItem,",
            "ui/newui/AuraSearchSuggestions.kt" to "listArt = item.playlist.thumbnailUrl != null,",
            "ui/newui/AuraSearchWide.kt" to "listArt = item.playlist.thumbnailUrl != null,",
            "ui/newui/AuraSearchDetailPane.kt" to "listArt = entry.listArt,",
            "ui/newui/AuraLibraryPins.kt" to "listArt = resolved.listArt,",
            "ui/newui/AuraLibraryCompacto.kt" to "listArt = resolved.listArt,",
            "ui/newui/AuraBitChordHome.kt" to "listArt = pin is com.music.innertube.models.PlaylistItem,",
            "ui/newui/AuraHomeLayout.kt" to "listArt = pin is com.music.innertube.models.PlaylistItem,",
            "ui/newui/AuraHomeLayout.kt" to "listArt = tile.listArt,",
            "ui/tv/TvTiles.kt" to "listArt = true,",
            "ui/tv/TvTiles.kt" to "listArt = playlist.thumbnailUrl != null,",
        )
        for ((path, pin) in pins) assertTrue("$path: $pin", main(path).contains(pin))
        assertEquals("Inicio's list rows and its shared card (framed or not: the frame waits for the marks)", 2,
            main("ui/newui/AuraHomeScreen.kt").split("listArt = item is PlaylistItem,").size - 1)
        assertEquals("Buscar's wide rows and grid cards", 2, main("ui/newui/AuraSearchWide.kt").split("listArt = entry.listArt,").size - 1)
        assertEquals(2, main("ui/newui/AuraBitChordHome.kt").split("listArt = pin is com.music.innertube.models.PlaylistItem,").size - 1)
        assertTrue(
            "a pinned list's own picture, never its first song's",
            main("ui/newui/AuraLibraryPins.kt").contains(
                "get() = pin.kind == LibraryPinKind.PLAYLIST && (playlist?.playlist?.thumbnailUrl != null || playlist == null && pin.thumbnailUrl != null)",
            ),
        )

        val components = main("ui/tv/TvComponents.kt")
        assertEquals("the TV's card and quick tile", 2, components.split("listArt = tile.listArt,").size - 1)
        assertTrue(
            "the TV's backdrop: the same first cover",
            components.contains("if (listArt) auraListArt(sized, TV_BACKDROP_DECODE_PX) else data(sized)"),
        )
        assertTrue(main("ui/tv/TvDesign.kt").contains("AuraCoverFocus.keyOf(coverUrl, listArt)"))
        val collection = main("ui/tv/TvCollectionScreens.kt")
        val layout = body(collection, "internal fun TvCollectionLayout(")
        assertTrue(layout.contains("val wash = rememberTvCoverTint(coverUrl, listArt)"))
        assertTrue(layout.contains("modifier = Modifier.tvBleedUnderTopBar(), listArt = listArt)"))
        assertTrue(layout.contains("generated = generated,\n                            listArt = listArt,"))
        assertTrue(body(collection, "internal fun TvOnlinePlaylistScreen(").contains("listArt = true,"))
        assertTrue(body(collection, "internal fun TvLocalPlaylistScreen(").contains("listArt = current.playlist.thumbnailUrl != null,"))
    }

    @Test
    fun `a list's own YouTube picture stays its cover - the first song's only when it has none`() {
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("androidx.compose.runtime.CompositionLocalProvider(LocalAuraListArt provides true) {\n                            AuraOnlinePlaylistHeader("))
        val header = online.substringAfter("private fun AuraOnlinePlaylistHeader(")
        assertEquals("sleeve, wide, hero, framed card and plain hero: the list's own picture", 5, header.split("thumbnailUrl = playlist.thumbnail,").size - 1)
        assertFalse("never swapped for a song's cover", header.contains("songs.firstOrNull()?.thumbnail"))

        val library = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(library.contains("thumbnailUrl = playlist.thumbnails.firstOrNull(),\n                // Row 1236"))
        assertEquals(2, library.split("listArt = playlist.playlist.thumbnailUrl != null,").size - 1)
        // The first song's cover stands in only when the list has no picture of its own, as before.
        assertTrue(main("db/entities/Playlist.kt").contains("return if (playlist.thumbnailUrl != null)\n                listOf(playlist.thumbnailUrl)\n            else songCovers"))
        val cell = main("ui/newui/AuraLibraryViewType.kt").substringAfter("internal fun AuraLibraryCell(").substringBefore("\n}\n")
        assertTrue(cell.contains("androidx.compose.runtime.CompositionLocalProvider(LocalAuraListArt provides listArt) {"))

        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(local.contains("val ownArt = playlist.playlist.thumbnailUrl != null"))
        assertEquals("sleeve / wide square, wide top, phone hero", 3, local.split("listArt = ownArt,").size - 1)
        assertTrue("the ✎ cover and the first song's stand-in are kept", local.contains("thumbnailUrl = coverEditor.displayThumbnail\n                            ?: playlist.thumbnails.firstOrNull(),"))
        for ((path, start) in listOf("ui/newui/AuraWideHero.kt" to "internal fun AuraWideTop(", "ui/newui/AuraAlbumScreen.kt" to "internal fun AuraAlbumHero(")) {
            val body = main(path).substringAfter(start).substringBefore("\n}\n")
            assertTrue(path, body.contains("listArt: Boolean = LocalAuraListArt.current,") && body.contains("listArt = listArt,"))
        }
    }

    @Test
    fun `the grids Aura builds are one cover - collections, lists of another platform and the TV`() {
        val collections = main("ui/newui/AuraCollectionScreens.kt")
        val header = collections.substringAfter("internal fun AuraCollectionHeader(").substringBefore("// ── Muebles compartidos")
        assertTrue(header.contains("}.take(1)"))
        assertTrue(header.contains("thumbnailUrl = covers.firstOrNull(),\n") && header.contains("mosaic = null,"))
        assertFalse(header.contains("List(4)"))
        val collectionCover = collections.substringAfter("internal fun AuraCollectionCover(").substringBefore("\n}\n")
        assertFalse("no 2×2 inside the cover", collectionCover.contains("repeat(2)") || collectionCover.contains("coverSize / 2"))

        val external = main("ui/newui/AuraExternalListScreen.kt").substringAfter("private fun AuraExternalListHeader(")
        assertTrue(external.contains("else songs.map { it.thumbnail }.filter { it.isNotBlank() }.take(1)"))
        assertTrue(external.contains("mosaic = null,"))
        assertFalse(external.contains("List(4)") || external.contains("repeat(2) { columnIndex ->"))

        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        assertTrue(tv.contains("pageSongs.mapNotNull { it.thumbnail }.take(1)"))
        assertTrue(tv.contains("AuraCollectionCover(covers, size, listTitle)"))
    }
}

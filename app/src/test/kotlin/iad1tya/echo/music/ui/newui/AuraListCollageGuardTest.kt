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
    fun `lists of 2 and 3 songs are collages too - measured, so the quarter is always a whole cover`() {
        // Second review (2026-12-14), measured on YouTube Music: lists of 2 songs (7 of 7) and 3 songs (7 of 7) with a picture of this
        // shape are served at 1000 x 1000 as a 2x2 of their covers repeated, the first one top-left; a list of 1 song comes from
        // i.ytimg.com (48 of 48), which is never asked whole. No single picture of 1000 x 1000 in this shape was seen.
        assertTrue(AuraCollage.isCollage(1000, 1000))
        assertNull(AuraCollage.requestUrl("https://i.ytimg.com/vi/fJc9BfrplVk/hq720.jpg?sqp=-oaymwEKCNUGEN8DIABIWg&rs=AMzJL3n0GaBTwFwcjZ4qY1kuAQvB_8viHA"))
    }

    @Test
    fun `the quarter is subsampled to the size drawn, never below it`() {
        assertEquals(1, AuraCollage.sampleSize(500, 512))
        assertEquals(1, AuraCollage.sampleSize(500, 300))
        assertEquals(2, AuraCollage.sampleSize(500, 250))
        assertEquals(2, AuraCollage.sampleSize(500, 156))
        assertEquals(4, AuraCollage.sampleSize(500, 100))
        assertEquals(2, AuraCollage.sampleSize(1200, 512))
        assertEquals(1, AuraCollage.sampleSize(1200, 0))
        for (side in listOf(500, 1000, 1200)) for (want in 1..side) {
            val sample = AuraCollage.sampleSize(side, want)
            assertTrue("$side/$want", side / sample >= want && side / (sample * 2) < want)
        }
    }

    @Test
    fun `a list's stored picture is the step after the whole one - offline, the one on the disk`() {
        val ask = { raw: String -> AuraCollage.requestUrl(raw) ?: raw }
        val whole = AuraCollage.requestUrl(collageGgpht)!!
        val chain = AuraCoverChain.of(collageGgpht, null, ask, asIs = collageGgpht)
        assertEquals(listOf(whole, collageGgpht), chain.steps)
        // Third review: the stored one is a stand-in — the whole one failing is the original exhausted, so row 1003's one retry of
        // the whole picture is scheduled even when the stored one loads from the disk (the grid does not stay after the network is back).
        assertEquals("only the whole one is the original", 1, chain.originalCount)
        assertTrue("its failure schedules the retry", chain.originalExhaustedAt(0))
        assertEquals("nothing drawn: the stored one next", 1, chain.after(0, painted = false))
        assertEquals("the retry of the whole one failing again keeps the stored one drawn", null, chain.after(0, painted = true))
        assertFalse("the stand-in failing schedules nothing more", chain.originalExhaustedAt(1))
        // A caller's fallback comes after it, and never repeats it.
        val withFallback = AuraCoverChain.of(collageGgpht, "https://i.ytimg.com/vi/abc/hqdefault.jpg", ask, asIs = collageGgpht)
        assertEquals(listOf(whole, collageGgpht, "https://i.ytimg.com/vi/abc/hqdefault.jpg", "https://i.ytimg.com/vi/abc/mqdefault.jpg", "https://i.ytimg.com/vi/abc/default.jpg"), withFallback.steps)
        assertEquals(1, withFallback.originalCount)
        assertEquals("the same picture as the original is no extra step", listOf(whole), AuraCoverChain.of(collageGgpht, null, ask, asIs = whole).steps)
        assertEquals("stored at 1200: one step", listOf(collage), AuraCoverChain.of(collage, null, ask, asIs = null).steps)
    }

    @Test
    fun `the cut reads the size first, decodes only the quarter, keeps any other picture whole and logs nothing`() {
        val src = main("ui/newui/AuraListCollage.kt")
        assertFalse("never guessed from the pixels", src.contains("AuraCollageSeam") || src.contains("getPixels"))
        assertFalse("no full-size transformation any more", src.contains("transformations(") || src.contains("Size.ORIGINAL"))
        val decoder = body(src, "internal class AuraCollageDecoder(")
        assertTrue("bounds first", decoder.contains("inJustDecodeBounds = true"))
        // Third review (rule 7, memory): what Coil's own decoder does — a parallelism limit, the request's bitmap config honoured,
        // and a quarter the region decoder cannot give cut from the whole picture instead of no cover.
        assertTrue(decoder.contains("override suspend fun decode(): DecodeResult? = AURA_COLLAGE_PERMITS.withPermit { runInterruptible { decodeBytes() } }"))
        assertTrue(src.contains("internal const val AURA_COLLAGE_PARALLELISM = 4") && src.contains("private val AURA_COLLAGE_PERMITS = Semaphore(AURA_COLLAGE_PARALLELISM)"))
        assertTrue("the request's config, cut in software", decoder.contains("val software = if (asked == Bitmap.Config.HARDWARE) Bitmap.Config.ARGB_8888 else asked"))
        assertTrue("RGB_565 where the loader allows it (low-end / light mode)",
            decoder.contains("val config = if (options.allowRgb565 && asked == Bitmap.Config.ARGB_8888 && bounds.outMimeType == \"image/jpeg\") {"))
        assertFalse("fourth review: never RGB_565 in place of a hardware bitmap (Coil's configureConfig, row 1278)",
            decoder.contains("software == Bitmap.Config.ARGB_8888 && bounds.outMimeType"))
        assertTrue(decoder.contains("inPreferredConfig = config") && !decoder.contains("inPreferredConfig = Bitmap.Config.ARGB_8888"))
        assertTrue("a hardware bitmap where asked", decoder.contains("val out = if (asked == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.HARDWARE, false)?.also { image.recycle() } ?: image else image"))
        assertTrue("the region failing: cut from the whole picture",
            decoder.contains("collage -> decodeQuarter(bytes, regionWidth, regionHeight, decodeOptions)\n                ?: decodeWhole(bytes, decodeOptions)?.let(::topLeftQuarter)"))
        assertTrue("its size unread: whole, cut only if it is the collage",
            decoder.contains("?.let { if (AuraCollage.isCollage(it.width, it.height)) topLeftQuarter(it) else it }"))
        assertTrue(decoder.contains("Bitmap.createBitmap(picture, 0, 0, (picture.width / 2).coerceAtLeast(1), (picture.height / 2).coerceAtLeast(1))"))
        assertTrue(decoder.contains("val collage = AuraCollage.isCollage(width, height)"))
        assertTrue("only the quarter", decoder.contains("region.decodeRegion(Rect(0, 0, regionWidth, regionHeight), decodeOptions)"))
        assertTrue("subsampled", decoder.contains("inSampleSize = AuraCollage.sampleSize(maxOf(regionWidth, regionHeight), want)"))
        assertTrue("the size drawn when larger (M5)", decoder.contains("val want = maxOf(targetPx, drawn)"))
        assertTrue(decoder.contains("val drawn = maxOf(options.size.width.pxOrElse { 0 }, options.size.height.pxOrElse { 0 })"))
        assertTrue("brought down, never up", decoder.contains("val image = if (want <= 0 || longest <= want) {"))
        val request = body(src, "internal fun ImageRequest.Builder.auraListArt(")
        assertTrue(request.contains("val whole = AuraCollage.requestUrl(picture) ?: return data(picture)"))
        assertTrue("its own memory-cache entry", request.contains(".memoryCacheKeyExtra(AURA_LIST_ART_CACHE_EXTRA, targetPx.toString())"))
        assertTrue(request.contains(".decoderFactory(AuraCollageDecoder.Factory(targetPx))"))
        assertFalse("nothing to app.log", src.contains("AppLogger") || src.contains("Log."))
    }

    @Test
    fun `every frame's three copies and a list's plain cover ask for the same list-art request`() {
        val art = body(main("ui/newui/AuraFramedCover.kt"), "internal fun AuraFramedArt(")
        // Row 1236 review: only the list's own picture is cut — a song's cover standing in (a 2×2 artwork such as «Let It Be») never.
        assertTrue("row 1003's fallback for a song's cover", art.contains("val fallbackUrl = if (cover.ownArt) null else youtubeCoverOrFallback(seed, null)"))
        val stack = art.substringAfter("for (turn in listOf(-1f, 1f, 0f)) {")
        assertTrue("one image for the three copies", stack.split("AuraStableCoverImage(").size == 2 && stack.contains("listArt = cover.ownArt,"))
        // Second review (rule 7): ONE request — the front copy records what it draws, the two tilted ones draw that recording.
        assertTrue(art.contains("val art = rememberGraphicsLayer()"))
        assertTrue("the ghosts draw the front's picture", stack.contains("if (artUrl != null && ghost) {\n                    Box(Modifier.fillMaxSize().drawBehind { drawLayer(art) })"))
        assertTrue(stack.contains("art.record { this@drawWithContent.drawContent() }\n                                drawLayer(art)"))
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
        assertTrue(image.contains("if (listArt && AuraCollage.requestUrl(picture) == picture) auraListArt(picture, decodeTo ?: AURA_LIST_ART_DEFAULT_PX) else data(picture)"))
        assertTrue("asked whole as the first step", image.contains("(if (listArt) AuraCollage.requestUrl(picture) else null) ?: if (decodeTo != null)"))
        // Second review (M4): the list's picture as it is stored is the next step (offline after the update: the one on the disk).
        assertTrue(image.contains("val storedListArt = remember(url, listArt) { if (listArt) url?.let(::auraSpotifyMosaicFirst)?.let(::auraListArtStored) else null }"))
        assertTrue(image.contains("AuraCoverChain.of(url, fallbackUrl, ::requestData, asIs = storedListArt)"))
        val chain = main("ui/newui/AuraCoverChain.kt")
        assertTrue("a stand-in after the original, asked as it is", chain.contains("val stored = listOfNotNull(asIs?.takeIf { it.isNotBlank() && it !in original })"))
        assertTrue(chain.contains("return AuraCoverChain(original + stored + fallback, original.size)"))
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
        val cut = extract.indexOf(".apply { if (cut) auraListArt(source, 100) }")
        assertTrue("after .size(100, 100), which would undo the whole-picture request", cut > extract.indexOf(".size(100, 100)"))
        // Third review: offline, the stored picture gives the colours rather than none.
        assertTrue(bloom.contains("?: if (listArt && auraListArtStored(source) != null) {\n                    context.imageLoader.execute(request(cut = false)).image?.also { onStoredPicture?.invoke() }"))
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
            components.contains(".apply { if (shownListArt && !whole.failed) auraListArt(sized, TV_BACKDROP_DECODE_PX).auraListArtOver(whole) else data(sized) }"),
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
    fun `menus, dialogs, pinned rows and the genre page draw one cover too - the owner's «en todas»`() {
        // Second review D1: Biblioteca ▸ Fijados in plain list view and in reorder mode.
        assertEquals(2, main("ui/newui/AuraLibraryTabs.kt").split("listArt = r.listArt,").size - 1)
        // D2: the classic rows, grid cards, «Añadir a lista», the list menus' header.
        val items = main("ui/component/Items.kt")
        assertEquals("YouTube's list rows and grid cards", 2, items.split("listArt = item is PlaylistItem,").size - 1)
        assertTrue(items.contains("val shown = thumbnailUrl?.let(::auraSpotifyMosaicFirst)?.let { if (resize) it.resize(544, 544) else it }"))
        assertTrue(items.contains(".apply { if (listArt && shown != null && !whole.failed) auraListArt(shown, 544).auraListArtOver(whole) else data(shown) }"))
        assertTrue("Spotify's grid always; the songs standing in never cut", items.contains("val shown = auraSpotifyMosaicFirst(effectiveThumbnails[0]).resize(544, 544)"))
        assertTrue(items.contains("val own = listArt && effectiveThumbnails === thumbnails"))
        assertTrue(items.contains(".apply { if (own && !whole.failed) auraListArt(shown, 544).auraListArtOver(whole) else data(shown) }"))
        assertTrue("a saved list's own picture", items.contains("fallbackThumbnails = playlist.songCovers,\n            listArt = playlist.playlist.thumbnailUrl != null,"))
        assertTrue(main("ui/menu/PlaylistMenu.kt").contains("fallbackThumbnails = playlist.songCovers,\n                listArt = playlist.playlist.thumbnailUrl != null,"))
        assertTrue(main("ui/component/NewMenuComponents.kt").contains("        listArt = listArt,\n        modifier = Modifier.size(MenuHeaderThumbSize),"))
        assertTrue(main("ui/menu/YouTubePlaylistMenu.kt").contains("MenuHeaderCover(thumbnailUrl = playlist.thumbnail, listArt = true)"))
        assertTrue(main("ui/screens/SpotifyImportScreen.kt").contains("model = iad1tya.echo.music.ui.newui.auraSpotifyMosaicFirst(source.thumbnailUrl.orEmpty()),"))
        // The genre page: its image is the first playlist's own picture, and its colours.
        val genre = main("ui/screens/YouTubeBrowseScreen.kt")
        assertTrue(genre.contains("heroUrl != null && result?.items.orEmpty().any { section -> section.items.any { it is PlaylistItem && it.thumbnail == heroUrl } }"))
        assertTrue(genre.contains("rememberAuraBloomForCover(heroUrl, mediaMetadata?.id, listArt = heroListArt)"))
        // Row 1400 (owner 2026-12-16, «Opción C — Mezcla»): the dial phone's full-width header replaced row 1114's 96 dp plate cover.
        assertTrue(genre.contains("imageUrl = heroUrl,\n                                    listArt = heroListArt,"))
        assertEquals("the wide top and the hero", 2, genre.split("seed = heroUrl,\n                                    listArt = heroListArt,").size - 1 +
            genre.split("seed = heroUrl,\n                                        listArt = heroListArt,").size - 1)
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

    @Test
    fun `third review - offline, a list shows its stored picture where the whole one fails`() {
        // M4 of the second review lived only in AuraStableCoverImage: the classic rows, grid cards, menus' header and the TV's
        // backdrop asked only `=s1200` — offline after the update, the error logo where the saved `=s576` (on the disk) was.
        assertEquals(collageGgpht, auraListArtStored(collageGgpht))
        assertNull("asked as stored already: nothing else to try", auraListArtStored(collage))
        assertNull("not the collage's shape", auraListArtStored(upload))
        assertNull(auraListArtStored("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        assertNull(auraListArtStored(null))
        val items = main("ui/component/Items.kt")
        val thumb = items.substringAfter("fun ItemThumbnail(").substringBefore("fun PlaylistThumbnail(")
        assertTrue(thumb.contains("val stored = if (listArt) auraListArtStored(shown) else null"))
        assertTrue(thumb.contains("val whole = rememberAuraListArtWhole(stored)"))
        assertTrue(thumb.contains("onError = { if (stored != null) whole.markFailed() },"))
        val playlist = items.substringAfter("fun PlaylistThumbnail(").substringBefore("fun BoxScope.OverlayPlayButton(")
        // Tenth review: the list's own stored picture and its watch are held above the stand-ins, so the songs' covers standing in
        // (the stored one failed too) never end the watch; while the whole one is asked, the list's own picture is drawn again.
        assertTrue(playlist.contains("val ownStored = if (listArt) thumbnails.firstOrNull()?.let { auraListArtStored(auraSpotifyMosaicFirst(it).resize(544, 544)) } else null"))
        assertTrue(playlist.contains("val whole = rememberAuraListArtWhole(ownStored)\n    val effectiveThumbnails = auraListArtShown(thumbnails, fallbackThumbnails, primaryFailed, ownStored != null, whole.failed)"))
        assertTrue(playlist.contains("val stored = if (own) ownStored else null"))
        assertTrue(
            "the stored one before the songs' covers stand in, the watch going on",
            playlist.contains(
                "val standInFailed = ownStored != null && whole.failed\n" +
                    "                    val standIn =\n" +
                    "                        auraListArtShown(thumbnails, fallbackThumbnails, primaryFailed, ownStored = true, wholeFailed = true).isNotEmpty()\n" +
                    "                    if (ownStored != null) whole.markFailed(standIn)\n" +
                    "                    if (stored == null || standInFailed) primaryFailed = true",
            ),
        )
        assertEquals("one watch per cover", 1, playlist.split("rememberAuraListArtWhole(").size - 1)
        val backdrop = main("ui/tv/TvComponents.kt").substringAfter("internal fun TvBackdrop(").substringBefore("internal fun <T> rememberTvDebounced(")
        assertTrue(backdrop.contains("val stored = if (shownListArt) auraListArtStored(sized) else null") && backdrop.contains("onError = { if (stored != null) whole.markFailed() },"))
        assertTrue(backdrop.contains("val whole = rememberAuraListArtWhole(stored)"))
    }

    @Test
    fun `third review - the Library heading, the genre cards, the widget and Inicio's Top draw one cover`() {
        // D1: Biblioteca's heading (row 1124): a saved list's own picture is cut, a song's cover standing in never.
        val hero = main("ui/newui/AuraLibraryHero.kt")
        assertTrue(hero.contains("AuraLibraryHeroCover(playlist.id, it, listArt = playlist.playlist.thumbnailUrl != null)"))
        assertTrue("an album's cover never", hero.contains("AuraLibraryHeroCover(album.id, it) }"))
        assertEquals("the 3×2 mosaic and the single picture", 2, hero.split("listArt = listArt,").size - 1)
        // D4: the genre card's picture (Apple's, or the first list's own picture of the genre's page), never the user's song covers.
        val genre = main("ui/newui/AuraGenreArt.kt")
        assertTrue(genre.contains("thumbnailUrl = art.url, size = size, seed = art.url, shape = shape, decodeTo = decodeTo, modifier = modifier, listArt = listArt,"))
        assertTrue(genre.substringAfter("internal fun AuraGenreCoverCard(").contains("listArt = true,"))
        val tile = main("ui/newui/AuraSearchTabs.kt").substringAfter("internal fun AuraGenreTile(").substringBefore("// ── 2. Sugerencias")
        assertEquals("the solid tile and the plain one", 2, tile.split("val tileArt = art is GenreArt.Art.Single && art.url == imageUrl").size - 1)
        assertEquals(3, tile.split("listArt = tileArt").size - 1)
        assertTrue(main("ui/tv/TvBrowseScreens.kt").contains("decodeTo = 256, listArt = true)"))
        // M5: the playlist widget — a list's own picture cut once per update; Android Auto's tree is loaded by the car (not here).
        val widget = main("widget/PlaylistWidgetManager.kt")
        assertTrue(widget.contains("listArt = playlist.playlist.thumbnailUrl != null,"))
        assertTrue(widget.contains(".apply { if (cut) auraListArt(uri, size) else data(uri) }"))
        assertTrue(widget.contains("?: if (listArt && auraListArtStored(uri) != null) imageLoader.execute(request(cut = false)).image else null"))
        // M6: Inicio's «Top» card: one cover, the first.
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("monthTop.mapNotNull { song -> song.thumbnailUrl?.takeIf { it.isNotBlank() } }.take(1)"))
        val card = main("ui/newui/AuraBitChordHome.kt").substringAfter("private fun AuraHomePortadaTileCard(").substringBefore("\n}\n")
        assertTrue(card.contains("val cover = tile.covers.firstOrNull()"))
        assertFalse("no 2×2", card.contains("chunked(2)") || card.contains("take(4)"))
    }

    @Test
    fun `fourth review - the stored step is retried row 1003's way, and the widget and the TV's Inicio cut too`() {
        // M5 (fifth review: the wiring; the rule itself is tested on [AuraListArtRetry] below).
        val src = main("ui/newui/AuraListCollage.kt")
        val remembered = src.substringAfter("internal fun rememberAuraListArtWhole(").substringBefore("\n}\n")
        // Eighth/ninth review: woken by the network's own events (a capsEpoch reading comes after `validated` was re-read) and the
        // internet's proofs; one pending delay per failed cover, inside collectLatest (an event replaces it, the cover leaving
        // cancels it): never a loop.
        assertTrue(
            "the network's events",
            remembered.contains(
                "combine(\n                listOf<Flow<Any?>>(\n                    NetworkState.online,\n                    NetworkState.epoch,\n                    NetworkState.validated,\n                    NetworkState.lackedInternetEpoch,\n                    NetworkState.capsEpoch,\n                    NetworkState.validatedGains,\n                    AuraInternetProof.count,\n                ),\n            ) { }",
            ),
        )
        assertTrue(
            "the one bounded delay",
            remembered.contains(
                ".collectLatest {\n                    whole.retryIfDue()\n                    val left = whole.waitLeftMs() ?: return@collectLatest\n                    delay(left)\n                    whole.retryIfDue()\n                }",
            ),
        )
        assertEquals("exactly one delay", 1, remembered.split("delay(").size - 1)
        assertFalse("never a loop, no polling", remembered.contains("while (") || remembered.contains("repeat(") || remembered.contains("Handler") || remembered.contains("SideEffect"))
        // The app's own reachability (the screens' one formula, row 951), never a copy and never VALIDATED alone (row 284).
        assertTrue(src.contains("val reachable: Boolean get() = AutoOfflinePolicy.reachable(online, lackedInternetEpoch, epoch, validated)"))
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("val caps = NetworkState.capsEpoch.value"))
        assertFalse("never a copy of the formula", whole.contains("lackedInternetEpoch.value == ") || whole.contains("!= NetworkState.epoch.value"))
        // D1: a saved list pinned to Inicio from its menu is a LOCAL_PLAYLIST pin: cut as the saved list itself is.
        val widget = main("widget/PlaylistWidgetManager.kt")
        assertTrue(widget.contains("listArt = snapshot.playlists.firstOrNull { it.id == item.id }?.listArt == true,"))
        assertTrue(main("ui/menu/PlaylistMenu.kt").contains("thumbnailUrl = playlist.thumbnails.firstOrNull(),\n                                                type = \"LOCAL_PLAYLIST\""))
        // D2: Spotify's grid of an imported list is its first cover in the widget too.
        assertTrue(widget.contains("?.let { loadBitmap(auraSpotifyMosaicFirst(it).listCoverUrl(), 180, listArt = item.listArt) }"))
        // D3: the TV's Inicio backdrop and its wash follow the focused card's own flag.
        val components = main("ui/tv/TvComponents.kt")
        assertTrue(components.contains("if (wash) TvCoverWash(url, listArt, washAgain)"))
        assertTrue("the flag travels with its picture", components.contains("targetState = url?.let { it to listArt },"))
        assertTrue(components.contains("extractAuraBloom(context, art.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX), listArt = listArt, onStoredPicture = { standIn = true })"))
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("wash = true, listArt = backdropListArt)"))
        assertTrue(main("ui/tv/TvTiles.kt").contains("generated = auraGeneratedCoverFor(this),\n        listArt = true,"))
    }

    @Test
    fun `fifth review - the stored state of a cover`() {
        val stored = collageGgpht
        val fresh = AuraListArtRetry().forStored(stored)
        val failed = fresh.wholeFailed()
        assertTrue(failed.failed)
        assertEquals("the stored request's own failure changes nothing", failed, failed.wholeFailed())
        val retried = failed.retry()
        assertFalse(retried.failed)
        assertTrue(retried.retried)
        // Another stored picture (the cover shows another list): a fresh state; the same one keeps it.
        assertEquals(AuraListArtRetry(stored = "https://yt3.ggpht.com/other=s576"), retried.forStored("https://yt3.ggpht.com/other=s576"))
        assertEquals(retried, retried.forStored(stored))
        // Nothing to fall back to: never failed.
        assertFalse(AuraListArtRetry().forStored(null).wholeFailed().failed)
        // Wiring: the retry keeps the stored picture under the whole one (no logo, no blank backdrop — row 940).
        val src = main("ui/newui/AuraListCollage.kt")
        assertTrue(src.contains("whole.standInKey?.takeIf { whole.retrying }?.let { placeholderMemoryCacheKey(it) } ?: this"))
        val items = main("ui/component/Items.kt")
        assertEquals(2, items.split("placeholder = if (whole.retrying) null else painterResource(R.drawable.ic_launcher_nobg),").size - 1)
        assertEquals(
            "started at its start, a picture over the network noted as proof (never a stand-in's)",
            2,
            items.split(
                "onLoading = { if (stored != null) whole.started() },\n                onSuccess = {\n                    // Row 1236 ninth/tenth review: a picture over the network proves the internet to the covers waiting for theirs\n",
            ).size - 1,
        )
        assertEquals(2, items.split("if (!whole.failed) AuraInternetProof.note(it.result)").size - 1)
        assertEquals("the stored one's key kept", 1, items.split("if (stored != null) whole.painted(it.result.memoryCacheKey)").size - 1)
        assertEquals("the stand-in's key kept, the songs' covers too", 1, items.split("if (ownStored != null) whole.painted(it.result.memoryCacheKey)").size - 1)
        assertFalse("every proof behind the stand-in check", Regex("""\n\s+AuraInternetProof\.note""").containsMatchIn(items))
        val tv = main("ui/tv/TvComponents.kt")
        assertTrue(
            tv.contains(
                "onLoading = { if (stored != null) whole.started() },\n                    onSuccess = {\n                        if (!whole.failed) AuraInternetProof.note(it.result)\n                        if (stored != null) {\n                            whole.painted(it.result.memoryCacheKey)",
            ),
        )
    }

    @Test
    fun `eighth review - one retry per network arrival and one by time per network, never on a loss`() {
        val wait = 30_000L
        fun net(online: Boolean = true, epoch: Long = 5, validated: Boolean = true, lacked: Long? = null, caps: Long = 10) =
            AuraNetReading(online = online, epoch = epoch, validated = validated, lackedInternetEpoch = lacked, caps = caps)
        val home = net()
        // Failed on a good network: nothing at once, the time retry after the wait (exactly then, never before).
        var w = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = home)
        assertNull(w.due(1_000 + wait - 1, home, standInDone = true, waitMs = wait))
        assertEquals(AuraListArtRetryWay.TIME, w.due(1_000 + wait, home, standInDone = true, waitMs = wait))
        assertEquals(wait - 1, w.waitLeftMs(1_001, wait))
        // Never before the stored picture's request ended: the retry keeps it on screen.
        assertNull(w.due(1_000 + wait, home, standInDone = false, waitMs = wait))
        // A network change while the request hung: an arrival, asked once a reading after it came (capsEpoch moved on).
        val hung = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 4, startCaps = 10, now = home)
        assertTrue(hung.arrivalPending)
        assertNull("not settled yet", hung.due(1_001, home, standInDone = true, waitMs = wait))
        val hungSettled = hung.seen(1_002, net(caps = 11))
        assertEquals(AuraListArtRetryWay.ARRIVAL, hungSettled.due(1_002, net(caps = 11), standInDone = true, waitMs = wait))
        assertFalse("asked once", hungSettled.spent(AuraListArtRetryWay.ARRIVAL).arrivalPending)

        // Airplane on: validated drops at once, online 2.5 s later — a loss never retries, it restarts the wait.
        val planeOn = net(validated = false)
        w = w.seen(1_000 + wait - 10, planeOn)
        assertEquals(1_000 + wait - 10, w.networkSinceMs)
        assertNull("online still lagging", w.due(1_000 + wait, planeOn, standInDone = true, waitMs = wait))
        val dead = net(online = false, validated = false)
        w = w.seen(1_000 + wait + 2_500, dead)
        assertNull(w.due(1_000 + 10 * wait, dead, standInDone = true, waitMs = wait))
        // Airplane off: a new network — asked once Android re-read it (the next capsEpoch), not on the bare arrival.
        val back = net(epoch = 6, validated = false, caps = 10)
        w = w.seen(2_000_000, back)
        assertNull("the arrival's first reading", w.due(2_000_000, back, standInDone = true, waitMs = wait))
        val backSettled = net(epoch = 6, validated = true, caps = 11)
        w = w.seen(2_000_100, backSettled)
        assertEquals(AuraListArtRetryWay.ARRIVAL, w.due(2_000_100, backSettled, standInDone = true, waitMs = wait))

        // M2: the old network's validated=true read with the new epoch is only noted; the fresh reading decides, and is no «loss».
        var race = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = home)
        race = race.seen(5_000, net(epoch = 6, validated = true, caps = 10))
        race = race.seen(5_001, net(epoch = 6, validated = false, caps = 11))
        assertTrue("not read as a loss", race.arrivalPending && race.settled && race.networkSinceMs == 5_000L)

        // A VPN (or IPv6 only) carries traffic and never validates (row 284): reachable, so its time retry comes.
        val vpn = net(validated = false)
        val onVpn = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = vpn)
        assertNull(onVpn.due(1_001, vpn, standInDone = true, waitMs = wait))
        assertEquals("the VPN user gets it", AuraListArtRetryWay.TIME, onVpn.due(1_000 + wait, vpn, standInDone = true, waitMs = wait))

        // A hotel portal with the automatic offline mode off (the app never marks it): reachable, so its arrival and its time
        // retry are spent there — and signing in (Android validates it) is a new arrival: asked again at once.
        val portal = net(epoch = 7, validated = false, caps = 20)
        var p = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = home).seen(100_000, portal).seen(100_001, portal.copy(caps = 21))
        assertEquals(AuraListArtRetryWay.ARRIVAL, p.due(100_001, portal.copy(caps = 21), standInDone = true, waitMs = wait))
        p = p.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(100_500, proof = 0)
        assertEquals(AuraListArtRetryWay.TIME, p.due(100_500 + wait, portal.copy(caps = 21), standInDone = true, waitMs = wait))
        p = p.spent(AuraListArtRetryWay.TIME).retryFailed(100_600 + wait, proof = 0)
        assertNull("both spent", p.due(100_000 + 10 * wait, portal.copy(caps = 22), standInDone = true, waitMs = wait))
        assertNull(p.waitLeftMs(100_000 + 10 * wait, wait))
        val signedIn = net(epoch = 7, validated = true, caps = 23)
        p = p.seen(100_000 + 10 * wait, signedIn)
        assertEquals("signed in", AuraListArtRetryWay.ARRIVAL, p.due(100_000 + 10 * wait, signedIn, standInDone = true, waitMs = wait))
        // With the automatic mode on, the app marks the portal: unreachable, nothing is spent until it is signed in.
        val marked = net(epoch = 7, validated = false, lacked = 7, caps = 21)
        val m = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = home).seen(100_000, portal).seen(100_001, marked)
        assertNull(m.due(100_001 + 10 * wait, marked, standInDone = true, waitMs = wait))

        // Wi-Fi ↔ data: each new network is an arrival of its own; a failed retry never blocks the next network.
        var hop = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = home)
        for (epoch in 6L..8L) {
            val there = net(epoch = epoch, caps = epoch * 10)
            hop = hop.seen(epoch * 1_000, net(epoch = epoch, caps = epoch * 10 - 1)).seen(epoch * 1_000 + 1, there)
            assertEquals("network $epoch", AuraListArtRetryWay.ARRIVAL, hop.due(epoch * 1_000 + 1, there, standInDone = true, waitMs = wait))
            hop = hop.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(epoch * 1_000 + 2, proof = 0)
            assertNull("once per arrival", hop.due(epoch * 1_000 + 3, there, standInDone = true, waitMs = wait))
        }

        // Wiring: a request's start, the stand-in's end and its key, and the watch are plain fields (no recomposition per row at
        // a start, per failed cover at its stand-in's paint, nor per network reading); the TV's wash reads its colours again.
        val src = main("ui/newui/AuraListCollage.kt")
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("private var startEpoch: Long? = null"))
        assertTrue(whole.contains("private var standInDone = false"))
        assertTrue(whole.contains("private var watch: AuraListArtWatch? = null"))
        assertTrue(whole.contains("var standInKey: MemoryCache.Key? = null\n        private set"))
        assertFalse("no snapshot state of its own", whole.contains("mutableStateOf"))
        assertTrue(whole.contains("fun started() {\n        if (state.failed) return\n"))
        val painted = whole.substringAfter("fun painted(").substringBefore("\n    }")
        assertTrue(painted.contains("standInKey = key\n        standInDone = true\n        retryIfDue()"))
        assertFalse("nothing observed written at the stand-in's paint", painted.contains("holder.value"))
        assertTrue(
            whole.contains(
                "watch = watch?.takeIf { now.retried }?.retryFailed(at, reading.proof)\n                ?: AuraListArtWatch.failed(\n                    at,\n                    startEpoch ?: reading.epoch,\n                    startCaps ?: reading.caps,\n                    reading,\n                    startGains ?: reading.gains,\n                )",
            ),
        )
        val tv = main("ui/tv/TvComponents.kt")
        assertTrue(tv.contains("if (wash && whole.recovered && shownArt == url?.let { now -> now to listArt }) washAgain++"))
        assertTrue(tv.contains("produceState<AuraBloomEntry?>(memo?.let { tvWashColours[it] }, memo, again) {"))
    }

    @Test
    fun `ninth review - one physical arrival is one retry at once, and a proof of internet rearms a network`() {
        val wait = 30_000L
        fun net(epoch: Long, caps: Long, proof: Long = 0, validated: Boolean = true) =
            AuraNetReading(online = true, epoch = epoch, validated = validated, lackedInternetEpoch = null, caps = caps, proof = proof)
        fun AuraListArtWatch.dueNow(at: Long, now: AuraNetReading) = due(at, now, standInDone = true, waitMs = wait)
        // Failed on network 5 (caps 10), then Ethernet or a stable validated Wi-Fi arrives with the API 29+ callback order:
        // onAvailable (epoch 6) → onCapabilitiesChanged (caps 11) → onBlockedStatusChanged(false) (epoch 7). Nothing changes after.
        val start = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10))
        // The collector reads only the end: the arrival is settled at once (a caps later than the last one read before it).
        val onlyEnd = start.seen(2_000, net(7, 11))
        assertEquals("at once, no further caps change needed", AuraListArtRetryWay.ARRIVAL, onlyEnd.dueNow(2_000, net(7, 11)))
        // It reads every step: asked once, on the caps reading; the second epoch is no second arrival.
        var every = start.seen(2_000, net(6, 10))
        assertNull(every.dueNow(2_000, net(6, 10)))
        every = every.seen(2_001, net(6, 11))
        assertEquals(AuraListArtRetryWay.ARRIVAL, every.dueNow(2_001, net(6, 11)))
        every = every.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(2_100, proof = 0).seen(2_101, net(7, 11))
        assertNull("the second epoch with no caps after it: no retry", every.dueNow(2_101, net(7, 11)))
        // It reads the first and the last: the same arrival, settled, asked once.
        var firstLast = start.seen(2_000, net(6, 10)).seen(2_002, net(7, 11))
        assertEquals(AuraListArtRetryWay.ARRIVAL, firstLast.dueNow(2_002, net(7, 11)))
        firstLast = firstLast.spent(AuraListArtRetryWay.ARRIVAL)
        assertNull(firstLast.dueNow(2_003, net(7, 11)))
        // Settled but its stored picture not drawn yet when the second epoch comes: still the one arrival, still settled.
        val waiting = start.seen(2_000, net(6, 11)).seen(2_002, net(7, 11))
        assertNull(waiting.due(2_002, net(7, 11), standInDone = false, waitMs = wait))
        assertEquals(AuraListArtRetryWay.ARRIVAL, waiting.dueNow(2_003, net(7, 11)))
        // A genuine next network after that (Wi-Fi → data) brings its own caps: its own retry.
        val next = every.seen(9_000, net(8, 11)).seen(9_001, net(8, 12))
        assertEquals(AuraListArtRetryWay.ARRIVAL, next.dueNow(9_001, net(8, 12)))
        // A network that arrived while the request hung (start: epoch 5, caps 10; failure read: epoch 7, caps 11): at once too.
        val hung = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(7, 11))
        assertEquals(AuraListArtRetryWay.ARRIVAL, hung.dueNow(1_000, net(7, 11)))

        // Home Wi-Fi, the router's line down a few minutes: epoch and VALIDATED never move. Failed at 1 000, the time retry at
        // 1 000 + wait fails too; the line comes back and another picture comes over the network (a proof): asked once more.
        var home = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10, proof = 3))
        assertEquals(AuraListArtRetryWay.TIME, home.dueNow(1_000 + wait, net(5, 10, proof = 3)))
        home = home.spent(AuraListArtRetryWay.TIME).retryFailed(2_000 + wait, proof = 3)
        assertNull("nothing moves: nothing", home.seen(200_000, net(5, 10, proof = 3)).dueNow(200_000, net(5, 10, proof = 3)))
        assertNull(home.waitLeftMs(200_000, wait))
        home = home.seen(200_000, net(5, 10, proof = 4))
        assertEquals("the line is back", AuraListArtRetryWay.PROOF, home.dueNow(200_000, net(5, 10, proof = 4)))
        home = home.spent(AuraListArtRetryWay.PROOF).retryFailed(200_100, proof = 4).seen(200_200, net(5, 10, proof = 9))
        assertNull("one proof retry per network", home.dueNow(200_200, net(5, 10, proof = 9)))
        // A proof before the failure counts for nothing; a loss cancels a pending proof; the next network rearms it.
        val before = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10, proof = 7))
        assertFalse(before.proofPending)
        val lost = before.seen(1_100, net(5, 10, proof = 8)).seen(1_200, net(5, 11, proof = 8, validated = false))
        assertFalse(lost.proofPending)
        val rearmed = home.seen(300_000, net(6, 12, proof = 9)).spent(AuraListArtRetryWay.ARRIVAL).seen(300_100, net(6, 12, proof = 10))
        assertEquals(AuraListArtRetryWay.PROOF, rearmed.dueNow(300_100, net(6, 12, proof = 10)))
        // Wiring: only a picture that came over the NETWORK is a proof.
        assertTrue(main("ui/newui/AuraListCollage.kt").contains("if (result.dataSource == DataSource.NETWORK) counted.update { it + 1 }"))
    }

    @Test
    fun `tenth review - crossed reads, which new epoch is the same arrival, and proofs after the latest failure`() {
        val wait = 30_000L
        fun net(epoch: Long, caps: Long, proof: Long = 0) =
            AuraNetReading(online = true, epoch = epoch, validated = true, lackedInternetEpoch = null, caps = caps, proof = proof)
        fun AuraListArtWatch.dueNow(at: Long, now: AuraNetReading) = due(at, now, standInDone = true, waitMs = wait)
        val start = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10))
        // NetworkState writes the epoch, then (after refresh) the caps; read caps first, the worst crossed read is (new epoch, old
        // caps): an unsettled arrival that the next reading settles — never (old epoch, new caps), which would hide the arrival.
        val crossed = start.seen(2_000, net(7, 10))
        assertNull(crossed.dueNow(2_000, net(7, 10)))
        assertEquals(AuraListArtRetryWay.ARRIVAL, crossed.seen(2_001, net(7, 11)).dueNow(2_001, net(7, 11)))
        // The wrong order would read (5, 11) and then (7, 11): the arrival then waits for a caps that never comes (only the wait).
        val wrongOrder = start.seen(2_000, net(5, 11)).seen(2_001, net(7, 11))
        assertNull(wrongOrder.dueNow(2_001, net(7, 11)))
        val src = main("ui/newui/AuraListCollage.kt")
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("startCaps = NetworkState.capsEpoch.value\n        startEpoch = NetworkState.epoch.value"))
        assertTrue(whole.contains("val caps = NetworkState.capsEpoch.value\n"))
        assertTrue(whole.contains("return AuraNetReading(\n            online = NetworkState.online.value,\n            epoch = NetworkState.epoch.value,"))
        assertTrue(whole.indexOf("val caps = NetworkState.capsEpoch.value") < whole.indexOf("epoch = NetworkState.epoch.value"))

        // Only the very next epoch, with its arrival still pending and no caps since, is the same arrival (API 29's double bump).
        val lingering = start.seen(2_000, net(6, 10)) // a pending arrival that never settles (Data Saver lifted, no caps after)
        assertTrue(lingering.arrivalPending && !lingering.settled)
        val same = lingering.seen(2_001, net(7, 10))
        assertEquals("the double bump: same arrival, same wait", 2_000L, same.networkSinceMs)
        // Wi-Fi → data seen only finished, two epochs on: a new network — its arrival, its wait, its time and proof chances.
        val spentHere = lingering.spent(AuraListArtRetryWay.TIME).copy(proofUsed = true)
        val cellular = spentHere.seen(50_000, net(8, 12))
        assertEquals(50_000L, cellular.networkSinceMs)
        assertFalse("time re-armed", cellular.timeUsed)
        assertFalse("proof re-armed", cellular.proofUsed)
        assertEquals(AuraListArtRetryWay.ARRIVAL, cellular.dueNow(50_000, net(8, 12)))
        // The very next epoch but a caps moved since: a new network too (re-armed), asked at once.
        val moved = spentHere.seen(50_000, net(7, 11))
        assertEquals(50_000L, moved.networkSinceMs)
        assertFalse(moved.timeUsed || moved.proofUsed)
        assertEquals(AuraListArtRetryWay.ARRIVAL, moved.dueNow(50_000, net(7, 11)))
        // After an arrival's retry was asked and failed, its second epoch is a new network waiting for a later caps: asked then.
        val after = start.seen(2_000, net(6, 11)).spent(AuraListArtRetryWay.ARRIVAL).retryFailed(2_100, proof = 0).seen(2_101, net(7, 11))
        assertNull(after.dueNow(2_101, net(7, 11)))
        assertEquals("a later caps change", AuraListArtRetryWay.ARRIVAL, after.seen(9_000, net(7, 12)).dueNow(9_000, net(7, 12)))

        // Proofs count only after the cover's latest failure: 20 covers retried together, those that loaded bumped the count
        // while this one's retry was in flight — it fails: no proof yet; the next picture downloaded after that is one.
        var w = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10, proof = 0))
            .seen(2_000, net(6, 11, proof = 0))
        w = w.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(2_500, proof = 19).seen(2_501, net(6, 11, proof = 19))
        assertNull("the others' loads during its retry", w.dueNow(2_501, net(6, 11, proof = 19)))
        w = w.seen(3_000, net(6, 11, proof = 20))
        assertEquals(AuraListArtRetryWay.PROOF, w.dueNow(3_000, net(6, 11, proof = 20)))
        // A stand-in's own load is never a proof (only a thumbnail not standing in notes one).
        val items = main("ui/component/Items.kt")
        val tv = main("ui/tv/TvComponents.kt")
        assertEquals(2, items.split("if (!whole.failed) AuraInternetProof.note(it.result)").size - 1)
        assertEquals(1, tv.split("if (!whole.failed) AuraInternetProof.note(it.result)").size - 1)
        assertEquals(0, (items + tv).split("                    AuraInternetProof.note(it.result)\n").size - 1)
    }

    @Test
    fun `eleventh review - a list with nothing to stand in keeps retrying, and a merge never leaves fewer chances`() {
        val wait = 30_000L
        fun net(epoch: Long, caps: Long, proof: Long = 0, online: Boolean = true) =
            AuraNetReading(online = online, epoch = epoch, validated = online, lackedInternetEpoch = null, caps = caps, proof = proof)
        val own = listOf("https://yt3.ggpht.com/list=s1200")
        val none = emptyList<String>()
        // What PlaylistThumbnail draws: its own picture; the songs' covers only once the stored one failed and the whole one too.
        assertEquals(own, auraListArtShown(own, none, primaryFailed = false, ownStored = true, wholeFailed = true))
        assertEquals("the whole one asked again", own, auraListArtShown(own, none, primaryFailed = true, ownStored = true, wholeFailed = false))
        assertEquals(none, auraListArtShown(own, none, primaryFailed = true, ownStored = true, wholeFailed = true))
        assertEquals(listOf("song"), auraListArtShown(own, listOf("song"), primaryFailed = true, ownStored = true, wholeFailed = true))
        assertEquals("no stored picture of its own", listOf("song"), auraListArtShown(own, listOf("song"), primaryFailed = true, ownStored = false, wholeFailed = false))

        // A saved YouTube list with no songs here (no covers to stand in), offline: the whole one fails, the stored one too.
        // AuraListArtWhole.markFailed: a new failure's stand-in turn is over at once when nothing is left to draw.
        var primaryFailed = false
        fun standIn() = auraListArtShown(own, none, primaryFailed, ownStored = true, wholeFailed = true).isNotEmpty()
        assertTrue("first failure: the stored one is asked", standIn())
        var w = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10, online = false))
        var standInDone = !standIn()
        assertFalse(standInDone)
        standInDone = true // the stored one failed too (markFailed on a failed cover)
        primaryFailed = true
        // The network returns: asked once; that retry fails (the new network passes no traffic yet). Nothing is drawn now.
        w = w.seen(5_000, net(6, 11))
        assertEquals(AuraListArtRetryWay.ARRIVAL, w.due(5_000, net(6, 11), standInDone, wait))
        w = w.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(5_500, proof = 0)
        assertFalse("nothing to stand in", standIn())
        standInDone = !standIn()
        assertNull("the old wait for a stand-in that never comes", w.due(5_500 + wait, net(6, 11), standInDone = false, waitMs = wait))
        assertEquals(AuraListArtRetryWay.TIME, w.due(5_500 + wait, net(6, 11), standInDone, wait))
        // The time retry fails too: the next network still asks it.
        w = w.spent(AuraListArtRetryWay.TIME).retryFailed(6_000 + wait, proof = 0)
        standInDone = !standIn()
        w = w.seen(90_000, net(7, 12))
        assertEquals(AuraListArtRetryWay.ARRIVAL, w.due(90_000, net(7, 12), standInDone, wait))
        val src = main("ui/newui/AuraListCollage.kt")
        assertTrue(src.contains("fun markFailed(standIn: Boolean = true) {"))
        assertTrue(src.contains("val reading = readNetwork()\n            standInDone = !standIn\n"))

        // A lingering unsettled arrival whose time and proof were spent; a real next network read between its epoch and its caps
        // looks like the API 29 double bump: merged, but with its chances and its wait back, and still one arrival retry.
        var l = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 5, startCaps = 10, now = net(5, 10)).seen(2_000, net(6, 10))
        assertEquals(AuraListArtRetryWay.TIME, l.due(2_000 + wait, net(6, 10), standInDone = true, waitMs = wait))
        l = l.spent(AuraListArtRetryWay.TIME).retryFailed(3_000 + wait, proof = 0).seen(3_001 + wait, net(6, 10, proof = 1))
        assertEquals(AuraListArtRetryWay.PROOF, l.due(3_001 + wait, net(6, 10, proof = 1), standInDone = true, waitMs = wait))
        l = l.spent(AuraListArtRetryWay.PROOF).retryFailed(3_100 + wait, proof = 1)
        val merged = l.seen(100_000, net(7, 10, proof = 1))
        assertTrue(merged.arrivalPending && !merged.settled)
        assertFalse("time re-armed", merged.timeUsed)
        assertFalse("proof re-armed", merged.proofUsed)
        assertEquals("its own wait", 100_000L, merged.networkSinceMs)
        var m = merged.seen(100_001, net(7, 11, proof = 1))
        assertEquals(AuraListArtRetryWay.ARRIVAL, m.due(100_001, net(7, 11, proof = 1), standInDone = true, waitMs = wait))
        m = m.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(100_500, proof = 1)
        assertNull("one arrival retry", m.seen(100_600, net(7, 11, proof = 1)).due(100_600, net(7, 11, proof = 1), true, wait))
        assertEquals(
            "a VPN that never validates still gets its time retry",
            AuraListArtRetryWay.TIME,
            m.due(100_500 + wait, net(7, 11, proof = 1), standInDone = true, waitMs = wait),
        )
    }

    @Test
    fun `twelfth review - a stand-in gone, a picture back to an old one, and a validation regained during a retry`() {
        val wait = 30_000L
        fun net(epoch: Long, caps: Long, gains: Long, validated: Boolean = true, proof: Long = 0) = AuraNetReading(
            online = true, epoch = epoch, validated = validated, lackedInternetEpoch = null, caps = caps, proof = proof, gains = gains,
        )
        fun AuraListArtWatch.dueNow(at: Long, now: AuraNetReading) = due(at, now, standInDone = true, waitMs = wait)
        val src = main("ui/newui/AuraListCollage.kt")
        val items = main("ui/component/Items.kt")
        val playlist = items.substringAfter("fun PlaylistThumbnail(").substringBefore("fun BoxScope.OverlayPlayButton(")

        // 1. The songs standing in are gone while their request was in flight (no callback ever): nothing is drawn, and the
        // cover's turn as stand-in is over, so its retries go on.
        val own = listOf("https://yt3.ggpht.com/list=s1200")
        assertEquals(emptyList<String>(), auraListArtShown(own, emptyList(), primaryFailed = true, ownStored = true, wholeFailed = true))
        assertTrue(playlist.contains("0 -> {\n"))
        assertTrue(playlist.contains("if (ownStored != null && whole.failed) LaunchedEffect(whole) { whole.standInGone() }"))
        val gone = src.substringAfter("fun standInGone() {").substringBefore("\n    }\n")
        assertTrue(gone.contains("if (!state.failed) return\n        standInDone = true\n        retryIfDue()"))

        // 2. A cover's picture A → B → A starts afresh: the state is held per stored picture, never A's old failure with no watch.
        assertTrue(src.contains("val holder = remember(stored) { mutableStateOf(AuraListArtRetry(stored = stored)) }"))
        assertTrue(src.contains("val whole = remember(holder, stored) { AuraListArtWhole(holder, stored) }"))

        // 3. Cellular, one network (epoch 6): the time retry is asked; while it hangs (nothing reads the network) VALIDATED is lost
        // and comes back (gains 3 → 4). It fails: `validated` reads true as before, but the gain is told — an arrival.
        var w = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 6, startCaps = 10, now = net(6, 10, gains = 3))
        assertNull("no gain at the failure itself", w.dueNow(1_000, net(6, 10, gains = 3)))
        assertEquals(AuraListArtRetryWay.TIME, w.dueNow(1_000 + wait, net(6, 10, gains = 3)))
        w = w.spent(AuraListArtRetryWay.TIME).retryFailed(40_000, proof = 0)
        val unseen = w.seen(40_000, net(6, 13, gains = 3))
        assertNull("without the gain: nothing left but a proof", unseen.dueNow(40_000, net(6, 13, gains = 3)))
        w = w.seen(40_000, net(6, 13, gains = 4))
        assertEquals(AuraListArtRetryWay.ARRIVAL, w.dueNow(40_000, net(6, 13, gains = 4)))
        w = w.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(41_000, proof = 0)
        assertNull("one per gain", w.seen(41_001, net(6, 13, gains = 4)).dueNow(41_001, net(6, 13, gains = 4)))
        // Lost and not back yet: a loss, never a retry; its return is the arrival.
        val down = w.seen(42_000, net(6, 14, gains = 4, validated = false))
        assertNull(down.dueNow(42_000, net(6, 14, gains = 4, validated = false)))
        assertEquals(AuraListArtRetryWay.ARRIVAL, down.seen(43_000, net(6, 15, gains = 5)).dueNow(43_000, net(6, 15, gains = 5)))
        // Thirteenth review: NetworkState bumps the count BEFORE setting validated, the cover reads validated BEFORE the count,
        // and is woken by it.
        val state = File(root, "app/src/main/kotlin/com/music/echo/utils/NetworkState.kt").readText()
        assertTrue(state.contains("val gained = !_validated.value && validated\n        if (gained) _validatedGains.update { it + 1 }\n        _validated.value = validated"))
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("val validated = NetworkState.validated.value\n        val gains = NetworkState.validatedGains.value"))
        assertTrue(src.contains("NetworkState.capsEpoch,\n                    NetworkState.validatedGains,\n                    AuraInternetProof.count,"))
    }

    @Test
    fun `thirteenth review - a gain is never read before it is counted, and one during the first request is an arrival`() {
        val wait = 30_000L
        fun net(epoch: Long, caps: Long, gains: Long, validated: Boolean) = AuraNetReading(
            online = true, epoch = epoch, validated = validated, lackedInternetEpoch = null, caps = caps, gains = gains,
        )
        fun AuraListArtWatch.dueNow(at: Long, now: AuraNetReading) = due(at, now, standInDone = true, waitMs = wait)
        // Failed while not validated (gains 3). NetworkState now writes gains 4, then validated = true; the cover reads validated,
        // then gains, so its readings are (false, 3), (false, 4) or (true, 4) — never (true, 3).
        val start = AuraListArtWatch.failed(nowMs = 1_000, startEpoch = 6, startCaps = 10, now = net(6, 10, gains = 3, validated = false))
        for (first in listOf(net(6, 10, gains = 3, validated = false), net(6, 10, gains = 4, validated = false))) {
            var w = start.seen(2_000, first)
            assertNull(w.dueNow(2_000, first))
            w = w.seen(2_001, net(6, 11, gains = 4, validated = true))
            assertEquals(AuraListArtRetryWay.ARRIVAL, w.dueNow(2_001, net(6, 11, gains = 4, validated = true)))
            w = w.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(2_500, proof = 0).seen(2_501, net(6, 11, gains = 4, validated = true))
            assertNull("one arrival for one gain", w.dueNow(2_501, net(6, 11, gains = 4, validated = true)))
        }
        // The pair the old order could read, (true, 3) and then (true, 4): two arrivals for one gain — why the order matters.
        var crossed = start.seen(2_000, net(6, 10, gains = 3, validated = true))
        assertEquals(AuraListArtRetryWay.ARRIVAL, crossed.dueNow(2_000, net(6, 10, gains = 3, validated = true)))
        crossed = crossed.spent(AuraListArtRetryWay.ARRIVAL).retryFailed(2_500, proof = 0).seen(2_501, net(6, 11, gains = 4, validated = true))
        assertEquals(AuraListArtRetryWay.ARRIVAL, crossed.dueNow(2_501, net(6, 11, gains = 4, validated = true)))

        // The FIRST request started at gains 3; a data stall lost VALIDATED and it came back (gains 4), same epoch: an arrival.
        val stall = AuraListArtWatch.failed(nowMs = 5_000, startEpoch = 6, startCaps = 10, now = net(6, 12, gains = 4, validated = true), startGains = 3)
        assertEquals(AuraListArtRetryWay.ARRIVAL, stall.dueNow(5_000, net(6, 12, gains = 4, validated = true)))
        val steady = AuraListArtWatch.failed(nowMs = 5_000, startEpoch = 6, startCaps = 10, now = net(6, 12, gains = 4, validated = true), startGains = 4)
        assertNull("no gain since the start: the wait", steady.dueNow(5_000, net(6, 12, gains = 4, validated = true)))
        val whole = main("ui/newui/AuraListCollage.kt").substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("startEpoch = NetworkState.epoch.value\n        startGains = NetworkState.validatedGains.value\n    }"))
        assertTrue(whole.contains("startCaps ?: reading.caps,\n                    reading,\n                    startGains ?: reading.gains,"))
        assertTrue(whole.contains("startCaps = null\n            startGains = null\n"))
    }
}

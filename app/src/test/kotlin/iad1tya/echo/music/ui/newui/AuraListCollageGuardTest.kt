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
        assertTrue(genre.contains("AuraCover(thumbnailUrl = heroUrl, size = 96.dp, seed = heroUrl, listArt = heroListArt)"))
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
        assertTrue(playlist.contains("val stored = if (own) auraListArtStored(shown) else null"))
        assertTrue("the stored one before the songs' covers stand in",
            playlist.contains("onError = { if (stored != null && !whole.failed) whole.markFailed() else primaryFailed = true },"))
        assertTrue(playlist.contains("val whole = rememberAuraListArtWhole(stored)"))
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
    fun `fourth review - the stored step is retried once, row 1003's way, and the widget and the TV's Inicio cut too`() {
        // M5 (fifth review: the wiring; the rule itself is tested on [AuraListArtRetry] below).
        val src = main("ui/newui/AuraListCollage.kt")
        val remembered = src.substringAfter("internal fun rememberAuraListArtWhole(").substringBefore("\n}\n")
        // Sixth/seventh review: woken by a network change, Android's verdict on it, or the app's own internet check — never a clock.
        assertTrue(
            "the network back",
            remembered.contains(
                "combine(NetworkState.online, NetworkState.epoch, NetworkState.validated, NetworkState.lackedInternetEpoch) { _, _, _, _ -> }\n                .collect { whole.networkChanged() }",
            ),
        )
        assertTrue(remembered.contains("SideEffect { whole.retryIfDue() }"))
        assertFalse("no timer, no polling", remembered.contains("delay(") || remembered.contains("while (") || remembered.contains("Handler"))
        // Seventh review: the app's own reachability (the screens' one formula, row 951), never a copy and never VALIDATED alone
        // (row 284: a VPN carries traffic and never validates); Android's proof only for the immediate paths.
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("reachable = reachableNow(),\n            validated = NetworkState.validated.value,"))
        assertTrue(whole.contains("private fun reachableNow(): Boolean = AutoOfflinePolicy.reachable("))
        assertTrue(whole.contains("private fun provenNow(): Boolean = NetworkState.validated.value && reachableNow()"))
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
    fun `fifth review - the one retry of the whole picture, as a pure rule`() {
        val stored = collageGgpht
        val wait = 30_000L
        fun AuraListArtRetry.due(nowMs: Long, epochNow: Long, reachable: Boolean = true, validated: Boolean = true) =
            retryDue(nowMs, epochNow, reachable, validated, standInDone = true, networkSinceMs = 0L, waitMs = wait)
        val fresh = AuraListArtRetry().forStored(stored)
        // The epoch is the one of the request's START: a network change while it hung is seen.
        val failed = fresh.wholeFailed(nowMs = 1_000, startEpoch = 4, epochNow = 5, proven = true)
        assertTrue(failed.failed)
        assertEquals("captured at start", 4L, failed.failedEpoch)
        assertTrue("the network changed since it started", failed.due(nowMs = 1_001, epochNow = 5))
        assertEquals("its start unseen: the one at the failure", 5L, fresh.wholeFailed(nowMs = 1_000, startEpoch = null, epochNow = 5, proven = true).failedEpoch)
        // Without a network change nor the wait, nothing.
        val still = fresh.wholeFailed(nowMs = 1_000, startEpoch = 5, epochNow = 5, proven = true)
        assertFalse(still.due(nowMs = 1_000 + wait - 1, epochNow = 5))
        assertTrue("the wait, reachable", still.due(nowMs = 1_000 + wait, epochNow = 5))
        // Unreachable, nothing fires (the retry would fail at once and be spent): neither the wait nor a new network.
        assertFalse(still.due(nowMs = 1_000 + 10 * wait, epochNow = 5, reachable = false, validated = false))
        assertFalse(still.due(nowMs = 1_000 + 10 * wait, epochNow = 6, reachable = false, validated = false))
        assertTrue(still.due(nowMs = 1_000 + 10 * wait, epochNow = 6))
        // One retry only: the retried whole one failing again keeps the stored one, for good.
        val retried = still.retry()
        assertFalse(retried.failed)
        assertTrue(retried.retried)
        val again = retried.wholeFailed(nowMs = 50_000, startEpoch = 6, epochNow = 7, proven = true).sawNetwork(false)
        assertTrue(again.failed)
        assertFalse(again.due(nowMs = 50_000 + 10 * wait, epochNow = 9))
        // The stored request's own failure, once the whole one failed, changes nothing.
        assertEquals(still, still.wholeFailed(nowMs = 99_000, startEpoch = 9, epochNow = 9, proven = true))
        // Another stored picture (the cover shows another list): a fresh state; the same one keeps it.
        assertEquals(AuraListArtRetry(stored = "https://yt3.ggpht.com/other=s576"), again.forStored("https://yt3.ggpht.com/other=s576"))
        assertEquals(again, again.forStored(stored))
        // Nothing to fall back to: never failed, never retried.
        val none = AuraListArtRetry().forStored(null).wholeFailed(nowMs = 1, startEpoch = 1, epochNow = 1, proven = true)
        assertFalse(none.failed || none.due(nowMs = 1 + wait, epochNow = 2))
        // Wiring: the retry keeps the stored picture under the whole one (no logo, no blank backdrop — row 940).
        val src = main("ui/newui/AuraListCollage.kt")
        assertTrue(src.contains("whole.standInKey?.takeIf { whole.retrying }?.let { placeholderMemoryCacheKey(it) } ?: this"))
        val items = main("ui/component/Items.kt")
        assertEquals(2, items.split("placeholder = if (whole.retrying) null else painterResource(R.drawable.ic_launcher_nobg),").size - 1)
        assertEquals("started at its start, the stored one's key kept", 2, items.split("onLoading = { if (stored != null) whole.started() },\n                onSuccess = { if (stored != null) whole.painted(it.result.memoryCacheKey) },").size - 1)
        val tv = main("ui/tv/TvComponents.kt")
        assertTrue(
            tv.contains(
                "onLoading = { if (stored != null) whole.started() },\n                    onSuccess = {\n                        if (stored != null) {\n                            whole.painted(it.result.memoryCacheKey)",
            ),
        )
    }

    @Test
    fun `sixth and seventh review - reachable as the screens read it, proven for at once, and never before the stand-in`() {
        val wait = 30_000L
        fun AuraListArtRetry.due(
            nowMs: Long,
            epochNow: Long,
            reachable: Boolean,
            validated: Boolean,
            standInDone: Boolean = true,
            networkSinceMs: Long = 0L,
        ) = retryDue(nowMs, epochNow, reachable, validated, standInDone, networkSinceMs, wait)
        val fresh = AuraListArtRetry().forStored(collageGgpht)
        // A VPN (or IPv6 only, or a portal signed in long ago) carries traffic and never validates (row 284): the wait still
        // retries it — never a 2×2 for good — but nothing at once.
        val onVpn = fresh.wholeFailed(nowMs = 1_000, startEpoch = 5, epochNow = 5, proven = false)
        assertTrue(onVpn.internetLost)
        assertFalse(onVpn.due(nowMs = 1_001, epochNow = 6, reachable = true, validated = false))
        assertFalse(onVpn.due(nowMs = 1_000 + wait - 1, epochNow = 5, reachable = true, validated = false))
        assertTrue("the VPN user gets it", onVpn.due(nowMs = 1_000 + wait, epochNow = 5, reachable = true, validated = false))
        // A hotel portal not signed in: its arrival reads reachable a moment (its flag, or the app's check, comes later). Neither
        // the new network nor an old failure spends the retry then: the wait runs from when the network arrived.
        val longAgo = fresh.wholeFailed(nowMs = 1_000, startEpoch = 5, epochNow = 5, proven = false)
        assertFalse(longAgo.due(nowMs = 1_000 + 10 * wait, epochNow = 6, reachable = true, validated = false, networkSinceMs = 1_000 + 10 * wait))
        // The app's own check then finds the portal: unreachable, nothing.
        assertFalse(longAgo.due(nowMs = 1_000 + 20 * wait, epochNow = 6, reachable = false, validated = false, networkSinceMs = 1_000 + 10 * wait))
        // Signed in: Android validates it — at once.
        assertTrue("signed in", longAgo.due(nowMs = 1_000 + 10 * wait + 5, epochNow = 6, reachable = true, validated = true, networkSinceMs = 1_000 + 10 * wait))
        // Coverage back on the same network (no new epoch): the proof lost after the failure, then back — at once, no wait.
        val withInternet = fresh.wholeFailed(nowMs = 1_000, startEpoch = 5, epochNow = 5, proven = true)
        assertFalse(withInternet.due(nowMs = 1_001, epochNow = 5, reachable = true, validated = true))
        val lost = withInternet.sawNetwork(false)
        assertTrue(lost.internetLost)
        assertEquals("seen once", lost, lost.sawNetwork(false))
        assertEquals("the proof still there changes nothing", withInternet, withInternet.sawNetwork(true))
        assertTrue("coverage back", lost.due(nowMs = 1_001, epochNow = 5, reachable = true, validated = true))
        assertFalse("not proven yet", lost.due(nowMs = 1_001, epochNow = 5, reachable = true, validated = false))
        assertEquals("nothing failed, nothing seen", fresh, fresh.sawNetwork(false))
        // Never before the stored picture's own request ended (painted, or failed too): the retry keeps it on screen.
        val hanging = fresh.wholeFailed(nowMs = 1_000, startEpoch = 4, epochNow = 5, proven = true)
        assertFalse("the network changed, the stored one not drawn yet", hanging.due(nowMs = 1_001, epochNow = 6, reachable = true, validated = true, standInDone = false))
        assertTrue(hanging.due(nowMs = 1_001, epochNow = 6, reachable = true, validated = true, standInDone = true))
        // The retry, failing again, never retries: not with the proof back, nor a new network, nor the wait.
        val spent = lost.retry().wholeFailed(nowMs = 9_000, startEpoch = 5, epochNow = 5, proven = false)
        assertFalse(spent.due(nowMs = 9_000 + 10 * wait, epochNow = 8, reachable = true, validated = true))
        // Wiring: a request's start, the stand-in's end and its key, and when a network was first seen are plain fields (no
        // recomposition per row at a start, nor per failed cover at its stand-in's paint); the stand-in's paint or failure, and
        // the network collector, check the retry again; the TV's wash reads its colours again once it is back.
        val src = main("ui/newui/AuraListCollage.kt")
        val whole = src.substringAfter("internal class AuraListArtWhole internal constructor(").substringBefore("\n}\n")
        assertTrue(whole.contains("private var startEpoch: Long? = null"))
        assertTrue(whole.contains("private var standInDone = false"))
        assertTrue(whole.contains("var standInKey: MemoryCache.Key? = null\n        private set"))
        assertFalse("no snapshot state of its own", whole.contains("mutableStateOf"))
        assertTrue(whole.contains("fun started() {\n        if (!state.failed) startEpoch = NetworkState.epoch.value\n    }"))
        val painted = whole.substringAfter("fun painted(").substringBefore("\n    }")
        assertTrue(painted.contains("standInKey = key\n        standInDone = true\n        retryIfDue()"))
        assertFalse("nothing observed written at the stand-in's paint", painted.contains("holder.value"))
        assertTrue(whole.contains("if (now.failed) {\n            standInDone = true\n        } else {"))
        assertTrue(whole.contains("if (epoch != seenEpoch) {\n            seenEpoch = epoch\n            networkSinceMs = at\n        }"))
        val tv = main("ui/tv/TvComponents.kt")
        assertTrue(tv.contains("if (wash && whole.recovered && shownArt == url?.let { now -> now to listArt }) washAgain++"))
        assertTrue(tv.contains("produceState<AuraBloomEntry?>(memo?.let { tvWashColours[it] }, memo, again) {"))
    }
}

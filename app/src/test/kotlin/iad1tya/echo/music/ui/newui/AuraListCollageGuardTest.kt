package iad1tya.echo.music.ui.newui

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1236 — owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»; YouTube's 2×2 collage →
 * «Recortar la 1.ª»; the grids Aura builds → «Sí, en todas»; and «Las playlist que ya solo vienen con una portada de YouTube las
 * dejas tal cual con la misma portada». The seam test on synthetic images, and the wiring (source guards: no Android SDK here).
 */
class AuraListCollageGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun image(width: Int, height: Int, pixel: (x: Int, y: Int) -> Int) = IntArray(width * height) { pixel(it % width, it / width) }

    private val tiles = listOf(intArrayOf(200, 30, 30), intArrayOf(30, 200, 30), intArrayOf(30, 30, 200), intArrayOf(220, 220, 40))

    private fun tile(x: Int, y: Int, width: Int, height: Int) = tiles[(if (x < width / 2) 0 else 1) + (if (y < height / 2) 0 else 2)]

    private fun collage(width: Int, height: Int, noise: Int, random: Random = Random(7)) = image(width, height) { x, y ->
        val c = tile(x, y, width, height)
        fun n() = if (noise == 0) 0 else random.nextInt(-noise, noise + 1)
        argb(c[0] + n(), c[1] + n(), c[2] + n())
    }

    @Test
    fun `four different covers butted 2x2 are a collage, flat or noisy`() {
        assertTrue(AuraCollageSeam.isCollage(collage(64, 64, noise = 0), 64, 64))
        assertTrue(AuraCollageSeam.isCollage(collage(64, 64, noise = 12), 64, 64))
        assertTrue(AuraCollageSeam.isCollage(collage(200, 200, noise = 20), 200, 200))
    }

    @Test
    fun `a seam softened by the decoder's scaling, on an odd side, is still found`() {
        val side = 65
        val middle = side / 2
        val random = Random(3)
        val pixels = image(side, side) { x, y ->
            val a = tile(if (x == middle) x - 1 else x, if (y == middle) y - 1 else y, side, side)
            val b = tile(if (x == middle) x + 1 else x, if (y == middle) y + 1 else y, side, side)
            fun n() = random.nextInt(-8, 9)
            argb((a[0] + b[0]) / 2 + n(), (a[1] + b[1]) / 2 + n(), (a[2] + b[2]) / 2 + n())
        }
        assertTrue(AuraCollageSeam.isCollage(pixels, side, side))
    }

    @Test
    fun `one picture is never cut - noise, a gradient, one strong midline, a tiny image`() {
        val random = Random(11)
        val noise = image(64, 64) { _, _ -> argb(random.nextInt(256), random.nextInt(256), random.nextInt(256)) }
        assertFalse("a single noisy picture", AuraCollageSeam.isCollage(noise, 64, 64))
        val gradient = image(64, 64) { _, y -> argb(y * 4, y * 3, 255 - y * 4) }
        assertFalse("a vertical gradient", AuraCollageSeam.isCollage(gradient, 64, 64))
        val horizon = image(64, 64) { _, y ->
            fun n() = random.nextInt(-12, 13)
            if (y < 32) argb(200 + n(), 30 + n(), 30 + n()) else argb(30 + n(), 30 + n(), 200 + n())
        }
        assertFalse("only the horizontal midline is a step", AuraCollageSeam.isCollage(horizon, 64, 64))
        val split = image(64, 64) { x, _ -> if (x < 32) argb(200, 30, 30) else argb(30, 30, 200) }
        assertFalse("only the vertical midline is a step", AuraCollageSeam.isCollage(split, 64, 64))
        val flat = image(64, 64) { _, _ -> argb(90, 90, 90) }
        assertFalse("one flat colour", AuraCollageSeam.isCollage(flat, 64, 64))
        assertFalse("too small to tell", AuraCollageSeam.isCollage(collage(16, 16, noise = 0), 16, 16))
        assertFalse("pixels missing", AuraCollageSeam.isCollage(IntArray(10), 64, 64))
    }

    @Test
    fun `two tiles of almost the same colour are not told apart`() {
        val pixels = image(64, 64) { x, y -> if ((x < 32) == (y < 32)) argb(100, 100, 100) else argb(108, 108, 108) }
        assertFalse(AuraCollageSeam.isCollage(pixels, 64, 64))
    }

    @Test
    fun `the thresholds are the documented conservative ones`() {
        assertEquals(32, AuraCollageSeam.MIN_SIDE)
        assertEquals(3, AuraCollageSeam.GAP)
        assertEquals(8, AuraCollageSeam.SEGMENTS)
        assertEquals(6, AuraCollageSeam.MIN_STRONG_SEGMENTS)
        assertEquals(4f, AuraCollageSeam.RATIO)
        assertEquals(16f, AuraCollageSeam.MIN_STEP)
    }

    @Test
    fun `only a list's picture from YouTube goes through the cut - never a chosen or another platform's cover`() {
        assertTrue(auraCollageCropApplies("https://lh3.googleusercontent.com/abc=w544-h544-l90-rj"))
        assertTrue(auraCollageCropApplies("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg"))
        assertFalse(auraCollageCropApplies(null))
        assertFalse(auraCollageCropApplies(""))
        assertFalse("a custom upload", auraCollageCropApplies("https://lh3.googleusercontent.com/studio_square_thumbnail/abc=w544"))
        assertFalse("the ✎ crop", auraCollageCropApplies("content://com.echomusic.music.provider/cover/1.jpg"))
        assertFalse("Spotify's own mosaic", auraCollageCropApplies("https://mosaic.scdn.co/640/ab67616d0000b273"))
    }

    @Test
    fun `the cut is a stable, cached transformation that keeps a single picture as it came and logs nothing`() {
        val src = main("ui/newui/AuraListCollage.kt")
        assertTrue(src.contains("override val cacheKey = \"auraCollageTopLeft:v1\""))
        assertTrue("a single picture is returned untouched", src.contains("if (!AuraCollageSeam.isCollage(pixels, width, height)) return input"))
        assertTrue("the top-left cover", src.contains("Bitmap.createBitmap(software, 0, 0, width / 2 - 1, height / 2 - 1)"))
        assertFalse("nothing to app.log", src.contains("AppLogger") || src.contains("Log."))
    }

    @Test
    fun `every frame's three copies and a list's plain cover ask for the same cut request`() {
        val art = main("ui/newui/AuraFramedCover.kt").substringAfter("internal fun AuraFramedArt(").substringBefore("\n}\n")
        // Row 1236 review: only the list's own picture is cut — a song's cover standing in (a 2×2 artwork such as «Let It Be») never.
        assertTrue(art.contains("val collage = if (cover.ownArt && auraCollageCropApplies(artUrl)) AuraCollageTopLeft else null"))
        assertTrue("row 1003's fallback for a song's cover", art.contains("val fallbackUrl = if (cover.ownArt) null else youtubeCoverOrFallback(seed, null)"))
        val stack = art.substringAfter("for (turn in listOf(-1f, 1f, 0f)) {")
        assertTrue("one image, the same request for the three copies", stack.split("AuraStableCoverImage(").size == 2 && stack.contains("transformation = collage,"))
        assertTrue(stack.contains("fallbackUrl = fallbackUrl,"))
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        assertTrue("a list's own picture by default", generated.contains("    val ownArt: Boolean = true,\n)"))
        assertTrue("a library list without one draws its first song's", generated.contains(")?.copy(ownArt = playlist.thumbnailUrl != null)"))
        assertTrue(
            "«Tu año en Aura» draws a song's cover",
            main("ui/newui/AuraWrappedScreen.kt").contains("auraListCover(AuraCoverOrigin.Aura, title, title).copy(ownArt = false)"),
        )

        val content = main("ui/newui/AuraContent.kt")
        val cover = content.substringAfter("fun AuraCover(").substringBefore("\n}\n")
        assertTrue(cover.contains("listArt: Boolean = LocalAuraListArt.current,"))
        assertTrue(cover.contains("transformation = if (listArt && auraCollageCropApplies(effectiveUrl)) AuraCollageTopLeft else null,"))
        val image = content.substringAfter("fun AuraStableCoverImage(").substringBefore("/** Upgrade ytimg URLs")
        assertEquals("both requests of the chain", 2, image.split(".apply { transformation?.let { transformations(it) } }").size - 1)
        assertTrue("off by default: songs, albums and artists are never cut", main("ui/newui/AuraListCollage.kt").contains("staticCompositionLocalOf { false }"))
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

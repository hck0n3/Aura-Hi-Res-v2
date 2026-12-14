package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1225. Owner 2026-12-14: «En los estados del año en Aura cuando le doy compartir me comparte otra cosa, no lo
 * que estoy viendo; parte se ve cortada; la interfaz no se ve en pantalla completa». Root causes: Share drew a separate text
 * poster (`WrappedImage`: title and lines on a fixed 1080 x 1920 gradient, trailing lines dropped and long ones cut to fit),
 * never the story on screen; and the stories were laid out inside the page's padding (status bar, mini player, the wide
 * window's bar), under the mini player the app draws over its pages. Now Share sends the story as drawn (what is behind the
 * card and the card whole, on its colour, at the stories' size), and the phone's stories own a window of their own, edge to
 * edge.
 */
class AuraWrappedShareGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    // ── Pure: where the card goes in the picture ──────────────────────────────────────────────────────────────────────

    @Test
    fun `a card that fits is shared exactly where it is on the screen`() {
        val p = AuraWrappedShotLayout.fit(0f, 180f, 1080f, 2000f, 1080f, 2000f)
        assertEquals(AuraWrappedShotLayout.Placement(0f, 180f, 1f), p)
    }

    @Test
    fun `a card taller than the screen is shared whole, smaller and centred, never cut`() {
        val p = AuraWrappedShotLayout.fit(0f, 180f, 1080f, 2000f, 1080f, 4000f)
        assertEquals(0.5f, p.scale, 0.0001f)
        assertEquals("centred across", 270f, p.left, 0.0001f)
        assertEquals("from the top of its room", 180f, p.top, 0.0001f)
        assertTrue("its bottom stays inside the room", p.top + 4000f * p.scale <= 180f + 2000f + 0.001f)
    }

    @Test
    fun `a wider card is fitted by its width and never enlarged`() {
        val wide = AuraWrappedShotLayout.fit(20f, 100f, 1000f, 1600f, 2000f, 1600f)
        assertEquals(0.5f, wide.scale, 0.0001f)
        assertEquals(20f, wide.left, 0.0001f)
        assertEquals("centred down its room", 100f + (1600f - 800f) / 2f, wide.top, 0.0001f)
        val small = AuraWrappedShotLayout.fit(0f, 0f, 1000f, 1000f, 500f, 500f)
        assertEquals("never blown up", 1f, small.scale, 0.0001f)
        assertEquals(AuraWrappedShotLayout.Placement(5f, 6f, 1f), AuraWrappedShotLayout.fit(5f, 6f, 0f, 100f, 50f, 50f))
    }

    // ── Source guards ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `Share sends the story on screen - what is behind the card and the whole card - and the text picture only as a fallback`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("the page on screen when Share is tapped, at the stories' size", stories.contains(
            "suspend { shots[pagerState.currentPage]?.let { auraWrappedShot(it, frame.at) } }",
        ))
        assertTrue("every page registers its layers on its own colour", stories.contains(
            "val shot = AuraWrappedPageShot(backShot, cardShot, swatch.ground.toArgb())",
        ))
        assertTrue(stories.contains("shots[page] = shot"))
        assertTrue("and drops them only if they are still its own", stories.contains("onDispose { if (shots[page] === shot) shots.remove(page) }"))
        assertTrue("what is behind the card, as drawn", stories.contains(".onPlaced { backShot.at = it }"))
        assertTrue(stories.contains(".auraWrappedRecord(backShot.layer)"))
        assertTrue(
            "the card whole: recorded after the scroll and the TV's fit, before its padding",
            Regex(
                """\.verticalScroll\(rememberScrollState\(\)\)\s*\.heightIn\(min = viewport\)\s*""" +
                    """\.then\(if \(fitToRoom\) Modifier\.auraWrappedFitRoom\(\) else Modifier\)\s*""" +
                    """\.auraWrappedRecord\(cardShot\.layer\)\s*\.padding\(horizontal = 28\.dp, vertical = 24\.dp\)""",
            ).containsMatchIn(stories),
        )
        assertTrue("its room, where it is placed back", stories.contains(".onPlaced { cardShot.at = it }"))
        assertTrue("the top button shares it", stories.contains("tint = chromeInk,\n                    shot = shoot,"))
        assertTrue("the summary's pill shares it too", stories.contains("pillInk = swatch.ground, shot = shot)"))

        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue("the shot first", screen.contains("shot?.invoke()"))
        assertTrue("a failed read-back falls back, never a failed share", screen.contains("val image = shown ?: run {"))
        assertTrue("the old picture stays as that fallback", screen.contains(
            "WrappedImage.render(spec.title, spec.subtitle, spec.lines, footer, top, bottom, accent, art, spec.artCircle)",
        ))
        assertTrue("still the private cache only", screen.contains("WrappedImage.saveForShare(context, image)"))
        assertEquals("still one way out", 1, Regex("""Intent\.ACTION_SEND\b""").findAll(screen).count())

        val shot = code(main("ui/newui/AuraWrappedShot.kt"))
        assertTrue("drawn through the layer the screen shows", shot.contains("layer.record { this@drawWithContent.drawContent() }\n    drawLayer(layer)"))
        assertTrue("read back only in the share path", Regex("""toImageBitmap\(\)""").findAll(shot).count() == 2 &&
            shot.substringBefore("internal suspend fun auraWrappedShot(").contains("toImageBitmap").not())
        assertTrue("a hardware read-back is copied before a plain canvas draws it", shot.contains("if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this"))
        assertTrue("put together off the main thread", shot.contains("return withContext(Dispatchers.Default) {"))
        assertTrue("at the size of the stories on screen", shot.contains("val out = createBitmap(size.width, size.height)"))
        assertTrue("on the card's own colour", shot.contains("canvas.drawColor(page.ground)"))
        assertTrue("the card placed whole", shot.contains("val place = AuraWrappedShotLayout.fit("))
    }

    @Test
    fun `the phone's stories own the whole window, edge to edge, and keep their words and buttons off the system bars`() {
        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue("a window of their own", screen.contains(
            "properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),",
        ))
        assertTrue(screen.contains("onClose = { storyStart = -1 },\n                        fullWindow = true,"))
        assertTrue("Back from that window closes them like the close button, same log", screen.contains(
            "onDismissRequest = {\n                        ActionLog.tap(ActionId.WRAPPED_STORY_CLOSE)\n                        storyStart = -1",
        ))

        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("the stories' own Back: the close button's log and close", stories.contains("BackHandler(onBack = ::close)"))
        assertTrue("the TV asks for none of it", stories.contains("    fullWindow: Boolean = false,\n    underTvTopBar: Boolean = false,"))
        assertEquals("the TV never asks for it", 0, Regex("""fullWindow""").findAll(code(main("ui/tv/TvWrappedScreen.kt"))).count())
        assertTrue(
            "the card's colour runs under the bars; only the words and buttons keep off them (and the shot takes the whole size)",
            Regex(
                """drawRect\(chromeGround, topLeft = Offset\(0f, -bar\), size = Size\(size\.width, size\.height \+ bar\)\)\s*\}\s*""" +
                    """\.onPlaced \{ frame\.at = it \}\s*""" +
                    """\.then\(if \(fullWindow\) Modifier\.windowInsetsPadding\(WindowInsets\.safeDrawing\) else Modifier\),""",
            ).containsMatchIn(stories),
        )
    }

    @Test
    fun `nothing per frame, nothing leaves the phone`() {
        val shot = code(main("ui/newui/AuraWrappedShot.kt"))
        assertFalse("no loop or timer", Regex("""rememberInfiniteTransition|withFrameNanos|while \(|delay\(|repeat\(""").containsMatchIn(shot))
        for (word in listOf(
            "YouTube", "innertube", "OkHttp", "HttpURLConnection", "java.net.URL", "ktor", "imageLoader", "ImageRequest",
            "MediaStore", "Timber", "AppLogger", "Log.",
        )) {
            assertFalse("AuraWrappedShot.kt uses $word", shot.contains(word))
        }
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertFalse("the read-back is never in the stories' drawing", stories.contains("toImageBitmap"))
    }
}

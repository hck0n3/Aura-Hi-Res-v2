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
 * card and the card whole, on its colour, at the stories' size), and the phone's stories take the whole window, edge to edge.
 * Fresh review: not a window of their own (a dialog window took the focus and held the screen at its high refresh rate for
 * the whole stories, row 899, and left out the app's tap haptics) but MainActivity's full-screen outlet in the activity's
 * window; the page at rest is the one read back; the final card's pill is left out of the picture; the bars' icons follow
 * the card.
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
        assertTrue("the page at rest when Share is tapped, at the stories' size", stories.contains(
            "snapshotFlow { pagerState.isScrollInProgress }.first { !it }\n                shots[pagerState.settledPage]?.let { auraWrappedShot(it, frame.at) }",
        ))
        assertFalse("never the page that flips half way through a swipe", stories.contains("shots[pagerState.currentPage]"))
        assertTrue("the card does not turn by itself while it is read back", stories.contains(
            "LaunchedEffect(timed, settledPage, held, away, turning, shooting) {",
        ) && stories.contains("if (held || away || turning || shooting) return@LaunchedEffect"))
        assertTrue("and its clock goes on afterwards, failed or not", stories.contains(
            "shooting = true\n            try {",
        ) && stories.contains("} finally {\n                shooting = false\n            }"))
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
                    """\.onPlaced \{ cardShot\.drawn = it \}\s*""" +
                    """\.auraWrappedRecord\(cardShot\.layer\)\s*\.padding\(horizontal = 28\.dp, vertical = 24\.dp\)""",
            ).containsMatchIn(stories),
        )
        assertTrue("its room, where it is placed back", stories.contains(".onPlaced { cardShot.at = it }"))
        assertTrue("the top button shares it", stories.contains("tint = chromeInk,\n                    shot = shoot,"))
        assertTrue("the summary's pill shares it too", stories.contains("pillInk = swatch.ground, shot = shot)"))
        assertTrue("but is left out of the picture: read back as tapped, its press highlight or TV ring would be in it",
            stories.contains("Box(Modifier.onPlaced { cardShot?.unshared = it }) {\n            AuraWrappedShareButton("))
        assertTrue("measured against its own page's card", stories.contains(
            "CompositionLocalProvider(LocalAuraWrappedSwatch provides swatch, LocalAuraWrappedCardShot provides cardShot) {",
        ) && stories.contains("val cardShot = LocalAuraWrappedCardShot.current"))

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
        assertTrue("the pill's place, in the card's own drawing", shot.contains(
            "page.card.unshared?.takeIf { it.isAttached }?.let { drawn.localBoundingBoxOf(it, clipBounds = false) }",
        ))
        assertTrue("cleared there, so what is behind it shows", shot.contains("xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)"))
        assertTrue("on a copy, never the layer's own read-back", shot.contains("shown.copy(Bitmap.Config.ARGB_8888, true).also {"))
    }

    @Test
    fun `the phone's stories own the whole window, edge to edge, and keep their words and buttons off the system bars`() {
        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertEquals("no window of their own (row 899: it held the high refresh rate the whole stories)", 0,
            Regex("""\bDialog\(|DialogProperties""").findAll(screen).count())
        assertTrue("MainActivity's full-screen outlet, at a fixed place; in place only without it", screen.contains(
            "if (!rememberAuraFullScreenPortal(AURA_WRAPPED_STORIES_PORTAL) { stories(true) }) stories(false)",
        ))
        assertTrue(screen.contains("onClose = { storyStart = -1 },\n                        fullWindow = fullWindow,"))
        assertEquals("Back is the stories' own: one close, one log", 0, Regex("""WRAPPED_STORY_CLOSE""").findAll(screen).count())

        val host = code(main("ui/newui/AuraOverlayHost.kt"))
        assertTrue(host.contains("val LocalAuraFullScreenHost = staticCompositionLocalOf<AuraOverlayHostState?> { null }"))
        assertTrue("registered under the caller's fixed id", host.contains(
            "internal fun rememberAuraFullScreenPortal(id: Long, content: @Composable () -> Unit): Boolean {",
        ) && host.contains("DisposableEffect(host, id) {"))

        val activity = code(main("MainActivity.kt"))
        assertTrue("a host always, glass or not", activity.contains(
            "val auraFullScreenHost = remember { iad1tya.echo.music.ui.newui.AuraOverlayHostState() }",
        ))
        assertTrue(activity.contains("iad1tya.echo.music.ui.newui.LocalAuraFullScreenHost provides auraFullScreenHost,"))
        val outlet = activity.indexOf("iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraFullScreenHost)")
        assertTrue("composed once", outlet >= 0 && activity.indexOf("AuraOverlayOutlet(auraFullScreenHost)", outlet + "iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraFullScreenHost)".length) < 0)
        assertTrue("above the page, the bars, the mini player, the player sheet and the menus",
            outlet > activity.indexOf("BottomSheetMenu(\n                        state = LocalMenuState.current,"))
        assertTrue("under the floating windows, so a dialog opened meanwhile shows above",
            outlet < activity.indexOf("iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraOverlayHost)"))
        assertTrue("in the activity's edge-to-edge window", activity.contains("WindowCompat.setDecorFitsSystemWindows(window, false)"))
        assertTrue("whose focus the stories no longer take (row 899)", activity.contains("refreshHoldUnfocused = !hasFocus"))

        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("the stories' own Back: the close button's log and close", stories.contains("BackHandler(onBack = ::close)"))
        assertEquals("one log for that close", 1, Regex("""ActionLog\.tap\(ActionId\.WRAPPED_STORY_CLOSE\)""").findAll(stories).count())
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
        assertTrue("no touch reaches the mini player or the bar under them; it only watches, nothing consumed", stories.contains(
            ".then(if (fullWindow) Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } } else Modifier)",
        ))
    }

    @Test
    fun `the bars' icons follow the card under them and are handed back when the stories close`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("dark on a light card spanning the window, light otherwise", stories.contains(
            "if (fullWindow) AuraWrappedBarIcons(dark = storyWidth >= maxWidth && front.ink != Color.White)",
        ))
        val icons = stories.substringAfter("private fun AuraWrappedBarIcons(dark: Boolean) {").substringBefore("\n}\n")
        assertTrue("the activity's window", icons.contains("val window = LocalActivity.current?.window ?: return"))
        assertTrue("once per change, never per frame", icons.contains("DisposableEffect(window, dark) {"))
        assertTrue(icons.contains("controller.isAppearanceLightStatusBars = dark\n        controller.isAppearanceLightNavigationBars = dark"))
        assertTrue("the app's own light icons back (MainActivity: dark-only design)", icons.contains(
            "onDispose {\n            controller.isAppearanceLightStatusBars = false\n            controller.isAppearanceLightNavigationBars = false",
        ))
        assertTrue("which is what MainActivity sets", code(main("MainActivity.kt")).contains(
            "isAppearanceLightStatusBars = !isDark\n            isAppearanceLightNavigationBars = !isDark",
        ))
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

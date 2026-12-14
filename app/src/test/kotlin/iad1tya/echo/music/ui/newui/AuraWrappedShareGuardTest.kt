package iad1tya.echo.music.ui.newui

import androidx.compose.ui.graphics.Color
import iad1tya.echo.music.ui.theme.contrastRatio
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
 * the card. Review 2: the card is read back with its entrance at its end (not faded, lower or still counting); the page keeps
 * the stories' mute and card in its saved state and shows them only while it is in front.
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
            "snapshotFlow { pagerState.isScrollInProgress }.first { !it }\n                auraWrappedAfterDraw()\n" +
                "                shots[pagerState.settledPage]?.let { auraWrappedShot(it, frame.at) }",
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
            "LocalAuraWrappedSwatch provides swatch,\n                            LocalAuraWrappedCardShot provides cardShot,",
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
            "if (inFront && !rememberAuraFullScreenPortal(AURA_WRAPPED_STORIES_PORTAL) { stories(true) }) stories(false)",
        ))
        assertTrue(screen.contains("onClose = { storyStart = -1 },\n                        mutedState = storyMuted,\n" +
            "                        onSettled = { if (storyStart >= 0) storyStart = it },\n                        fullWindow = fullWindow,"))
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
            "if (fullWindow) AuraWrappedBarIcons(dark = storyWidth >= maxWidth && auraWrappedDarkBarIcons(front))",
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
        assertFalse("no loop or timer", Regex("""rememberInfiniteTransition|while \(|delay\(|repeat\(|for \(""").containsMatchIn(shot))
        // Review 2: three frames, only after a tap, so the read-back holds the card as drawn at its end; nowhere else.
        val wait = shot.substringAfter("internal suspend fun auraWrappedAfterDraw() {").substringBefore("\n}\n")
        assertEquals("withFrameNanos { }\n    withFrameNanos { }\n    withFrameNanos { }",
            wait.substringAfter("Snapshot.sendApplyNotifications()\n    ").trimEnd())
        assertEquals("no frame waited anywhere else", 3, Regex("""withFrameNanos \{""").findAll(shot).count())
        for (word in listOf(
            "YouTube", "innertube", "OkHttp", "HttpURLConnection", "java.net.URL", "ktor", "imageLoader", "ImageRequest",
            "MediaStore", "Timber", "AppLogger", "Log.",
        )) {
            assertFalse("AuraWrappedShot.kt uses $word", shot.contains(word))
        }
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertFalse("the read-back is never in the stories' drawing", stories.contains("toImageBitmap"))
    }

    // ── Review 2 ──────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the bars' icons go dark exactly on the cards whose ink is dark`() {
        // The eight grounds and the dark ink as the stories declare them (read from the source, so the stories' file and its
        // fonts are not loaded on the JVM), through the card's own ink rule (pinned by WrappedRedesignGuardTest) and this rule.
        val stories = main("ui/newui/AuraWrappedStories.kt")
        assertTrue("the rule: dark icons where the card's ink is the dark one", stories.contains(
            "internal fun auraWrappedDarkBarIcons(swatch: AuraWrappedSwatch): Boolean = swatch.ink != Color.White",
        ))
        assertTrue(stories.contains(
            "val ink: Color = if (contrastRatio(Color.White, ground) >= contrastRatio(AURA_WRAPPED_BLACK, ground)) Color.White else AURA_WRAPPED_BLACK",
        ))
        val black = Color(Regex("""private val AURA_WRAPPED_BLACK = Color\(0x([0-9A-Fa-f]{8})\)""").find(stories)!!.groupValues[1].toLong(16))
        val list = stories.substringAfter("private val AURA_WRAPPED_SWATCHES = listOf(").substringBefore("\n)")
        val grounds = Regex("""AuraWrappedSwatch\(Color\(0x([0-9A-Fa-f]{8})\)""").findAll(list).map { Color(it.groupValues[1].toLong(16)) }.toList()
        assertEquals("eight cards", 8, grounds.size)
        val dark = grounds.filter { g ->
            val ink = if (contrastRatio(Color.White, g) >= contrastRatio(black, g)) Color.White else black
            ink != Color.White
        }.toSet()
        // Coral, yellow, lime, pink and mint take the dark ink (5.7, 13.1, 14.6, 7.8 and 11.3 : 1, against 3.3, 1.4, 1.3, 2.4 and
        // 1.7 : 1 for white); violet (the first card), blue and black take white.
        assertEquals(setOf(Color(0xFFFF4D2E), Color(0xFFFFD23F), Color(0xFFC6F25A), Color(0xFFFF7AB6), Color(0xFF2FE0C5)), dark)
        assertEquals("the first card shown is violet: light icons", Color(0xFF5B2CFF), grounds.first())
        assertFalse(grounds.first() in dark)
    }

    @Test
    fun `Share reads the card back at the end of its entrance, never half way through`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertEquals("every entrance can be finished at once", 0, Regex("""animateFloatAsState""").findAll(stories).count())
        assertEquals("the card, its blocks, its artwork, its charts and its count", 5, Regex("""by animateWrappedFloat\(""").findAll(stories).count())
        val helper = stories.substringAfter("private fun animateWrappedFloat(").substringBefore("\n}\n")
        assertTrue("finished while Share reads it", helper.contains("finished: Boolean = LocalAuraWrappedFinished.current,"))
        assertTrue("snapped to its end", helper.contains("if (finished) {\n            value.snapTo(targetValue)"))
        assertTrue("otherwise one finite animation, none at its target", helper.contains(
            "} else if (value.value != targetValue) {\n            value.animateTo(targetValue, animationSpec)",
        ))
        assertTrue("started at its first target, as before", helper.contains("val value = remember { Animatable(targetValue) }"))
        assertTrue("the card's own rise too", stories.contains("animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420),\n                        finished = shooting,"))
        assertTrue("inside the card, through the page's locals", stories.contains("LocalAuraWrappedFinished provides shooting,"))
    }

    @Test
    fun `the page keeps the stories' mute and card, and shows them only while it is in front`() {
        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue("in the page's own saved state", screen.contains("val storyMuted = rememberSaveable { mutableStateOf(false) }"))
        assertTrue("opened afresh, unmuted", screen.contains("onStories = {\n                                storyMuted.value = false\n                                storyStart = it"))
        assertTrue("only while this page is in front", screen.contains("val inFront = ownEntry == null || frontEntry?.id == ownEntry.id"))
        assertTrue(screen.contains("val ownEntry = LocalLifecycleOwner.current as? NavBackStackEntry"))
        assertTrue(screen.contains("val frontEntry by navController.currentBackStackEntryAsState()"))
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("the mute is the page's when it gives one", stories.contains("var muted by (mutedState ?: ownMuted)"))
        assertTrue("so leaving the app mutes it there", stories.contains("if (event == Lifecycle.Event.ON_STOP) {\n                requested = null\n                muted = true"))
        assertTrue("the card at rest goes back to the page", stories.contains("LaunchedEffect(settledPage) { currentOnSettled(settledPage) }"))
        assertTrue("the TV keeps its own", code(main("ui/tv/TvWrappedScreen.kt")).let { !it.contains("mutedState") && !it.contains("onSettled") })
    }
}

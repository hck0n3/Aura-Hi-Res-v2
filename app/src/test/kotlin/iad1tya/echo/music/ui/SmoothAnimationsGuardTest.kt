package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-13: «La app no se siente fluida, sus animaciones se traban.» (registry rows 1154 onwards). No device and no
 * frame profiler in the unit job, so what is pinned here is WHERE the work happens, as source text (the model:
 * [AnimationFluidityGuardTest]). What the eye sees is judged on the phone.
 */
class SmoothAnimationsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `row 1154 - a fold of the bar moves the same player sheet state and is not read by the shell`() {
        val sheet = main("ui/component/BottomSheet.kt")
        val remember = sheet.substringAfter("fun rememberBottomSheetState(")
        // The collapsed rest is not a key: a new rest never builds a new state.
        assertTrue(remember.contains("remember(dismissedBound, expandedBound, coroutineScope, holdRestWhileFollowing) {"))
        assertFalse(Regex("""remember\([^)]*collapsedBound""").containsMatchIn(remember))
        // It moves in place, collected outside composition.
        assertTrue(sheet.contains("var collapsedBound by mutableStateOf(initialCollapsedBound)"))
        assertTrue(remember.contains("snapshotFlow { latestCollapsedBound + latestCollapsedBoundExtra() }"))
        assertTrue(remember.contains("if (bound != sheetState.collapsedBound) slideToAnchor(sheetState, bound)"))
        assertTrue(remember.contains("Snapshot.withoutReadObservation { collapsedBoundExtra() }"))
        // Each slide owns the mark of rows 473 / 1027 until a newer slide takes it.
        assertTrue(remember.contains("if (state.followRun === run) state.followingCollapsedBound = false"))
        // MainActivity's large scope does not read the fold: only the lambda the state reads does.
        val activity = main("MainActivity.kt")
        assertEquals(1, Regex("""AuraNavFold\.folded""").findAll(activity).count())
        val extra = activity.substringAfter("collapsedBoundExtra = if (!auraWideBottom && newDesignPhone && !tvShell && navBarShown) {")
            .substringBefore("expandedBound = maxHeight,")
        assertTrue(extra.contains("folded = iad1tya.echo.music.ui.newui.AuraNavFold.folded,"))
    }

    @Test
    fun `row 1155 - the mini's gutter animates in the layout phase, not in its composition`() {
        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
        assertTrue(mini.contains("val miniGutter by androidx.compose.animation.core.animateDpAsState("))
        // Read only inside a derived state and a layout lambda.
        assertTrue(mini.contains("val miniSkipsRoom by remember(foldedAccessory) {\n        derivedStateOf { !foldedAccessory && miniGutter <= "))
        assertTrue(mini.contains("val horizontalPx = miniGutter.roundToPx()"))
        assertFalse(mini.contains("padding(horizontal = miniGutter"))
        assertEquals(3, Regex("""\bminiGutter\b""").findAll(mini).count())
    }

    @Test
    fun `row 1156 - the playing bars tick at the ambient clock, the heroes blur at a third, the sliding mini drops lens and shadow`() {
        // (a) The bars: no per-frame spring loop; a 15 fps clock that only invalidates the drawing and stops in the background.
        val bars = main("ui/component/PlayingIndicator.kt")
        assertFalse(bars.contains("animateTo("))
        assertFalse(bars.contains("Animatable("))
        assertTrue(bars.contains("withFrameNanos { frameNanos ->"))
        assertTrue(bars.contains("delay(AuraAmbientMotion.TICK_MS)"))
        assertTrue(bars.contains("y = size.height * (1 - barHeight.floatValue)"))
        // Same look: Animatable's default spring, the same random heights and the same 50 ms rest.
        assertTrue(bars.contains("spring(visibilityThreshold = Spring.DefaultDisplacementThreshold)"))
        assertTrue(bars.contains("targetValue = Random.nextFloat() * 0.9f + 0.1f,"))
        assertTrue(bars.contains("private const val PLAYING_BAR_REST_NANOS = 50_000_000L"))
        // (b) The three heroes' cover blur at the shell glass's scale, without noise.
        for (f in listOf("AuraAlbumScreen.kt", "AuraArtistScreen.kt", "AuraOnlinePlaylistScreen.kt")) {
            val hero = main("ui/newui/$f").substringAfter("Modifier.hazeEffect(heroHaze) {").substringBefore("progressive =")
            assertTrue(f, hero.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)"))
            assertTrue(f, hero.contains("noiseFactor = 0f"))
            assertTrue(f, hero.contains("blurRadius = 32.dp"))
        }
        // (c) The mini keeps blur and tint while it slides to its fold rest; only the lens and the shadow wait.
        val glass = main("ui/component/GlassEffect.kt").substringAfter("fun Modifier.liquidGlassInteractive(").substringBefore("\n}\n")
        assertTrue(glass.contains("moving: () -> Boolean = { false },"))
        assertTrue(glass.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !moving()"))
        assertTrue(glass.contains("shadow = { if (moving()) null else Shadow.Default },"))
        assertTrue(main("ui/newui/AuraShell.kt").contains("moving = glassMoving,"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("val miniGlassMoving by remember(state) { derivedStateOf { state.slidingToFoldRest } }"))
        assertTrue(player.contains("glassMoving = { miniGlassMoving },"))
    }

    @Test
    fun `row 1157 - the expand log keeps its caller but resolves the stack off the main thread`() {
        val sheet = main("ui/component/BottomSheet.kt")
        val expand = sheet.substringAfter("fun expand(animationSpec: AnimationSpec<Dp>) {").substringBefore("onAnchorChanged(expandedAnchor)")
        // Row 557: the release log that says who opened the player stays.
        assertTrue(expand.contains("Timber.tag(\"BottomSheet\").i(\"SHEET_EXPAND from=%s:%d\""))
        assertFalse("not gated to debug builds (row 557 is for the owner's release logs)", expand.contains("BuildConfig.DEBUG"))
        assertTrue(expand.contains("val trace = Throwable()"))
        assertFalse(expand.contains("Throwable().stackTrace"))
        assertTrue(expand.indexOf("coroutineScope.launch(Dispatchers.Default) {") in 0 until expand.indexOf("trace.stackTrace"))
    }

    @Test
    fun `row 1158 - a track change recomposes Inicio's bloom ground, not the whole screen`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val screen = home.substringAfter("fun AuraHomeScreen(").substringBefore("\n}\n")
        // The screen reads the track only through the ground's lambda and inside its items.
        assertFalse(screen.contains("rememberAuraBloom("))
        assertTrue(screen.contains("AuraHomeBloomGround(trackId = { mediaMetadata?.id }) {"))
        val ground = home.substringAfter("private fun AuraHomeBloomGround(").substringBefore("\n}\n")
        assertTrue(ground.contains("val bloom = rememberAuraBloom(trackId())"))
        assertTrue(ground.contains(".auraScreenBackground(bloom, intensity = 1f),"))
    }

    @Test
    fun `row 1159 - the bar's fold, the mini's slide and the player's tap open and close use the faster springs`() {
        val dims = File(root, "app/src/main/kotlin/com/music/echo/constants/Dimensions.kt").readText()
        val nav = dims.substringAfter("val NavigationBarAnimationSpec = spring<Dp>(").substringBefore(")")
        assertTrue(nav.contains("dampingRatio = Spring.DampingRatioNoBouncy,"))
        assertTrue(nav.contains("stiffness = Spring.StiffnessMediumLow"))
        val sheet = main("ui/component/BottomSheet.kt")
        for (f in listOf("fun collapseSoft() {", "fun expandSoft() {")) {
            val body = sheet.substringAfter(f).substringBefore("\n    }")
            assertTrue(f, body.contains("spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = SHEET_VISIBILITY_THRESHOLD)"))
        }
        // Owner 2026-12-11: the bar's fold keeps the mini gutter's spring.
        val bars = main("ui/newui/AuraNewDesignBars.kt").substringAfter("internal fun AuraNewDesignNavigationBar(").substringBefore("private fun AuraNewDesignExpandedBar(")
        assertEquals(2, Regex("""stiffness = Spring\.StiffnessMediumLow\)""").findAll(bars).count())
    }

    @Test
    fun `row 1160 - a glass slab animates its size only where rows come and go while it shows`() {
        val slab = main("ui/newui/AuraGlassSlab.kt").substringAfter("internal fun AuraGlassSlab(").substringBefore("\n}\n")
        assertTrue(slab.contains("animateSize: Boolean = false,"))
        assertTrue(slab.contains(".then(if (animateSize) Modifier.animateContentSize() else Modifier)"))
        assertEquals(1, Regex("""animateContentSize\(""").findAll(slab).count())
        // The two that opt in: the request history (a row can be removed) and the history's top items (another period).
        val callers = File(root, "app/src/main/kotlin/com/music/echo").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.readText().contains("AuraGlassSlab(animateSize = true)") }
            .map { it.name }.sorted().toList()
        assertEquals(listOf("AuraHistoryPeriod.kt", "AuraMusicRequest.kt"), callers)
        assertTrue(main("ui/newui/AuraMusicRequest.kt").contains("AuraGlassSlab(animateSize = true) {\n                    recentPrompts.forEachIndexed"))
    }
}

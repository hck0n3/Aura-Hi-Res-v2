package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWL3A. Owner 2026-12-06: «Modo TV: la parte de Tu año en Aura se ve horrible en modo TV, no va de acuerdo a la
 * interfaz de TV». Root cause: the `wrapped/{period}` route had no TV gate, so the TV drew the phone page (its violet
 * gradient, phone cards, a ✕ in the corner) under the TV bar, its stories cut at the bottom where a remote cannot scroll, and
 * Inicio showed the phone's hero. The TV now has its own page, built on the phone page's data, stories, queue and menu.
 */
class TvWrappedGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    @Test
    fun `the TV opens its own page, the phone and the tablet keep theirs`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        val route = nav.substringAfter("route = \"wrapped/{period}\",").substringBefore("composable(")
        assertTrue(route.contains("if (rememberIsTvShell()) {\n            TvScaled { TvWrappedScreen(navController) }"))
        assertTrue(route.contains("} else {\n            iad1tya.echo.music.ui.newui.AuraWrappedScreen(navController)"))
    }

    @Test
    fun `the TV page reuses the phone page's data, stories, queue and menu - never a copy`() {
        val tv = code(main("ui/tv/TvWrappedScreen.kt"))
        assertTrue("one view model", tv.contains("viewModel: WrappedViewModel = hiltViewModel(),"))
        assertTrue("the same stories", tv.contains("AuraWrappedStories("))
        assertTrue("fitted to the room under the TV bar", tv.contains("fitToRoom = true,"))
        assertTrue("the same preview rule (no cloud song)", tv.contains("auraWrappedPreviewQueues(story.cards, summary)"))
        assertTrue("the same list queue", tv.contains("rememberAuraWrappedPlay(title = listTitle, entries = summary.topSongs, songs = songs)"))
        assertTrue("the same song menu", tv.contains("rememberAuraWrappedSongMenu(navController)"))
        assertTrue("the same shortcuts", tv.contains("WrappedHub.tiles(cards, summary.topSongs)"))
        assertTrue("the same artist pictures", tv.contains("WrappedHub.artistArtwork(photos, it)"))
        assertTrue("Inicio's «¡Vamos allá!» opens the stories here too", tv.contains("remove<Boolean>(AURA_WRAPPED_OPEN_STORIES) == true"))
        for (copy in listOf("ListQueue(", "playQueue(", "originalSong =", "WrappedBuilder.build", "WrappedHub.previewQueues(", "BestSourcePolicy")) {
            assertFalse("the TV page copies $copy", tv.contains(copy))
        }
        val phone = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue(phone.contains("internal const val AURA_WRAPPED_OPEN_STORIES = \"wrapped_open_stories\""))
        assertTrue("the phone's stories use the shared rule", phone.contains("remember(ready.cards, summary) { auraWrappedPreviewQueues(ready.cards, summary) }"))
        assertEquals("one preview rule", 1, Regex("""WrappedHub\.previewQueues\(""").findAll(phone).count())
    }

    @Test
    fun `every action of the phone page is on the TV page, with its own log`() {
        val tv = code(main("ui/tv/TvWrappedScreen.kt"))
        for (id in listOf(
            "WRAPPED_START", "WRAPPED_TILE", "WRAPPED_PLAY", "WRAPPED_SONG", "WRAPPED_ARTIST", "WRAPPED_ALBUM", "WRAPPED_GENRE",
            "WRAPPED_LIST_OPEN", "WRAPPED_LIST_CLOSE", "WRAPPED_SHUFFLE", "WRAPPED_SAVE",
        )) {
            assertTrue(id, tv.contains("ActionLog.tap(ActionId.$id)"))
        }
        assertTrue("a tile opens its story, or the list", tv.contains(
            "if (tile == WrappedHub.Tile.TOP_SONGS) onOpenList() else onStories(WrappedHub.storyIndex(cards, tile))",
        ))
        assertTrue("an artist opens its page", tv.contains("navController.navigateOnce(\"artist/\${entry.id}\")"))
        assertTrue("an album only with its own id", tv.contains("val albumId = WrappedHub.albumRouteId(entry)"))
        assertTrue("save, then open what was saved", tv.contains("if (saved) onOpenSaved() else onSave(title)"))
        assertTrue("shuffle", tv.contains("play(null, true)"))
        assertTrue("long press: the song menu", tv.contains("onLongClick = song?.let { s -> { openSongMenu(s) } },"))
        assertTrue("Back closes the list before the page", tv.contains("BackHandler {"))
        assertTrue("a song with no library row stays, inert", tv.contains("enabled = song != null,"))
    }

    @Test
    fun `the remote lands on «¡Vamos allá!» and comes back where it left`() {
        val tv = code(main("ui/tv/TvWrappedScreen.kt"))
        assertTrue(tv.contains("modifier = Modifier.focusRequester(memory.fallback),\n                    onClick = {\n                        ActionLog.tap(ActionId.WRAPPED_START)"))
        assertEquals("the page and the list each land the remote", 2, Regex("""memory\.RestoreFocus\(ready = true\)""").findAll(tv).count())
        assertTrue("the shortcuts and genres remember their tile", tv.contains(".tvRemembered(memory, key)"))
        assertTrue("a plain Column restores only as a focus group", tv.contains(".focusRestorer()\n                            .focusGroup(),"))
        assertTrue("the stories are not composed under the page", tv.contains("} else if (storyStart < 0) {"))
        assertTrue("back from the stories or the list, the page is scrolled as it was", tv.contains("hubState.SaveableStateProvider(\"tv_wrapped_hub\") {"))
    }

    @Test
    fun `the stories fit the TV, the phone keeps its scroll`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("off by default: the phone is unchanged", stories.contains("    fitToRoom: Boolean = false,\n) {"))
        assertTrue(stories.contains("val artCap = if (fitToRoom) min(artMax, maxHeight * 0.3f) else artMax"))
        assertTrue(stories.contains("artSize = min(storyWidth * 0.5f, artCap),"))
        assertTrue(
            "only when asked, after the phone's scroll",
            Regex("""\.verticalScroll\(rememberScrollState\(\)\)\s*\.heightIn\(min = viewport\)\s*\.then\(if \(fitToRoom\) Modifier\.auraWrappedFitRoom\(\) else Modifier\)""")
                .containsMatchIn(stories),
        )
        val fit = stories.substringAfter("private fun Modifier.auraWrappedFitRoom(): Modifier").substringBefore("\n}\n")
        assertTrue("a card that fits is untouched", fit.contains("if (room <= 0 || placeable.height <= room) {"))
        assertTrue("a taller one is drawn smaller, whole", fit.contains("val scale = room / placeable.height.toFloat()"))
        assertEquals(1, Regex("""fitToRoom = true""").findAll(code(main("ui/tv/TvWrappedScreen.kt"))).count())
        assertEquals("the phone never asks for it", 0, Regex("""fitToRoom = true""").findAll(code(main("ui/newui/AuraWrappedScreen.kt"))).count())
    }

    @Test
    fun `the stories' ground and side artwork run up under the TV bar, never a band at its edge`() {
        // Fresh-eyes review of ROWL3A: the TV page paints #121212 under the bar (tvGround) and the stories began their own
        // ground and side artwork at the bar's lower edge — a straight cut across the screen on every card.
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("off by default: the phone is unchanged", stories.contains("    underTvTopBar: Boolean = false,\n    fitToRoom: Boolean = false,"))
        val root = stories.substringAfter("    BoxWithConstraints(\n        modifier = Modifier\n            .fillMaxSize()")
            .substringBefore("\n    ) {\n")
        assertTrue("the ground's strip under the bar", root.contains("drawRect(color = AuraPalette.Ground, topLeft = Offset(0f, -bar), size = Size(size.width, bar))"))
        assertTrue(root.contains("val bar = TvTopBarHeight.toPx()"))
        assertTrue("the strip only when asked", root.contains("if (underTvTopBar) {"))
        assertTrue("then the ground of the stories themselves", root.endsWith(".background(AuraPalette.Ground),"))
        assertTrue("the sides' artwork bleeds like TvBackdrop", stories.contains("alpha = 0.22f,\n                modifier = if (underTvTopBar) Modifier.tvBleedUnderTopBar() else Modifier,"))
        assertTrue(stories.contains("    modifier: Modifier = Modifier,\n) {\n    Box(modifier.fillMaxSize()) {"))
        assertEquals(1, Regex("""underTvTopBar = true""").findAll(code(main("ui/tv/TvWrappedScreen.kt"))).count())
        assertEquals("the phone never asks for it", 0, Regex("""underTvTopBar""").findAll(code(main("ui/newui/AuraWrappedScreen.kt"))).count())
    }

    @Test
    fun `Inicio's banner keeps the phone card's rule and actions, in the TV's look`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        val item = home.substringAfter("item(key = \"tv_home_wrapped\")").substringBefore("item(key =")
        assertTrue(item.contains("banner = { modifier, year, onStart, onDismiss -> TvWrappedHomeBanner(year, onStart, onDismiss, modifier) },"))
        val card = code(main("ui/newui/AuraWrappedScreen.kt")).substringAfter("internal fun AuraWrappedHomeCard(")
            .substringBefore("internal fun AuraStatsWrappedEntries(")
        assertTrue("the slot is optional: the phone keeps its hero", card.contains("banner: (@Composable (Modifier, String, () -> Unit, () -> Unit) -> Unit)? = null,"))
        // The window, the threshold and the hidden year decide before any look is drawn.
        val rule = card.indexOf("if (!enough) return")
        val slot = card.indexOf("banner(modifier, yearText, onStart, onDismiss)")
        assertTrue(rule in 0 until slot)
        assertTrue(card.contains("ActionLog.tap(ActionId.HOME_WRAPPED_OPEN)\n        navController.currentBackStackEntry?.savedStateHandle?.set(AURA_WRAPPED_OPEN_STORIES, true)"))
        assertTrue(card.contains("ActionLog.tap(ActionId.HOME_WRAPPED_DISMISS)\n        dismissedYear = year"))
        assertTrue("the phone hero uses the same actions", card.contains("onStart = onStart,") && card.contains("onClick = onDismiss,"))
        val banner = code(main("ui/tv/TvWrappedScreen.kt")).substringAfter("internal fun TvWrappedHomeBanner(")
        assertTrue(banner.contains("TvPillButton(text = stringResource(R.string.wrapped_hub_start), onClick = onStart)"))
        assertTrue(banner.contains("contentDescription = stringResource(R.string.wrapped_home_dismiss),\n            onClick = onDismiss,"))
    }
}

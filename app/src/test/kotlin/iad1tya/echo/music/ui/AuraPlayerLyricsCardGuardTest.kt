package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1196 (owner 2026-12-13): «…que actúe como actúa SimpMusic cuando pone las letras llenándose letra por letra abajo
 * de la portada, así tal cual como lo hace SimpMusic». In the new design's phone player the page scrolls on below the controls
 * into a 300 dp lyrics card with a button to the full-screen lyrics, behind the switch «Letra bajo la portada» (on by default).
 * Nothing that was there goes (UI_INVENTORY §7), the card's lyrics tick only while it is on screen (rule 7), and only one lyrics
 * view is ever composed per screen (row 369).
 */
class AuraPlayerLyricsCardGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    private val player by lazy { main("ui/newui/AuraPlayer.kt") }
    private val card by lazy { main("ui/newui/AuraPlayerLyricsCard.kt") }
    private val tidalBranch by lazy {
        player.substringAfter("                    // Row 1196 (owner 2026-12-13, «letra por letra abajo de la portada")
            .substringBefore("                        if (newDesignPlayer) {\n                            newDesignHeader(")
    }

    @Test
    fun `only the portrait phone page of the new design carries the card`() {
        assertEquals("one card", 1, Regex("""AuraPlayerLyricsCard\(""").findAll(player).count())
        assertTrue(tidalBranch.contains("AuraPlayerLyricsCard("))
        // tidalLayout exists only for newDesignPlayer: never the wide, split, TV/car, immersive or full-screen shapes.
        assertTrue(player.contains("val tidalLayout = if (newDesignPlayer) {"))
        assertTrue(player.contains("val newDesignPortrait = newDesignOn && !isTvOrCar && !isWideLayout && !useWideShape && !inSplitPane && !immersiveVideo &&"))
        assertTrue(tidalBranch.contains("val lyricsCardShown = tidalLayout != null && lyricsUnderCover && !showInlineLyrics && !showVideoSurface"))
    }

    @Test
    fun `the page keeps its height and scrolls on into the card`() {
        assertTrue(tidalBranch.contains("Modifier.fillMaxSize()\n                                    .auraTrackPagePress(lyricsCardScrollConnection)\n                                    .nestedScroll(lyricsCardScrollConnection)\n                                    .verticalScroll(lyricsCardScroll)"))
        assertTrue(tidalBranch.contains("Modifier.fillMaxWidth().height(lyricsCardPageHeight)"))
        assertTrue(tidalBranch.contains("val lyricsCardPageHeight = maxHeight"))
        // The cover still gives way inside the page (row 1020 review), unchanged.
        assertTrue(tidalBranch.contains("artworkContent(Modifier.weight(1f, fill = false).heightIn(max = tidalLayout.slotHeight).fillMaxWidth())"))
        assertTrue(card.contains("internal val AURA_LYRICS_CARD_HEIGHT = 300.dp"))
    }

    @Test
    fun `the card's lyrics live only with a good part of it on screen, the player open and the queue at rest`() {
        assertTrue(tidalBranch.contains("auraLyricsCardSeen(lyricsCardScroll.value, lyricsCardRevealPx) && state.isExpanded &&\n                                    queueSheetState.isCollapsed && !queueSheetState.contentWarm"))
        assertTrue(card.contains("internal val AURA_LYRICS_CARD_REVEAL: Dp = 8.dp + 48.dp + AURA_LYRICS_CARD_HEIGHT / 2"))
        assertFalse("not the first pixel", auraLyricsCardSeenProbe(1))
        assertTrue(tidalBranch.contains("live = lyricsCardLive,"))
        val body = card.substringAfter("internal fun AuraPlayerLyricsCard(").substringBefore("internal fun Modifier.auraLyricsCardHeaderScrim(")
        assertTrue(body.contains("            if (live) {\n                CompositionLocalProvider(LocalLyricsPeek provides peek) {\n                    AuraLyricsInk(playerFace = true) {\n                        InlineLyricsView("))
        assertFalse("no clock of its own", card.contains("withFrame") || card.contains("LaunchedEffect") || card.contains("delay("))
        // Review 1: a gesture the card's list carries is never cut by the queue leaving rest or the card leaving the reveal line.
        assertTrue(tidalBranch.contains("lyricsCardScrollConnection.pressed || lyricsCardScroll.isScrollInProgress ||\n                                    lyricsCardScrollConnection.queueFollows"))
        assertTrue(tidalBranch.contains("lyricsCardHeld = lyricsCardBusy && (lyricsCardSeen || lyricsCardHeld)"))
        assertTrue(tidalBranch.contains("val lyricsCardLive = lyricsCardSeen || lyricsCardHeld"))
        // Review 4: the player opens on its cover again.
        assertTrue(player.contains("LaunchedEffect(state.isCollapsed) {\n        if (state.isCollapsed) lyricsCardScroll.scrollTo(0)\n    }"))
    }

    private fun auraLyricsCardSeenProbe(scrollPx: Int) =
        iad1tya.echo.music.ui.newui.auraLyricsCardSeen(scrollPx, revealPx = 600)

    @Test
    fun `the card only peeks in - no screen kept on, no translation cancelled by its leaving`() {
        val lyrics = main("ui/component/Lyrics.kt")
        assertTrue(lyrics.contains("if (showLyrics && peek == null) {\n            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue(lyrics.contains("if (peek == null) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue(lyrics.contains("            if (peek == null) {\n                LyricsTranslationHelper.setCompositionActive(false)\n                LyricsTranslationHelper.cancelTranslation()"))
        val auto = lyrics.substringAfter("// Default path: auto-translate").substringBefore("// A failed auto-translate must not poison")
        assertEquals(2, Regex("""scope = translationScope,""").findAll(auto).count())
        assertEquals(2, Regex("""peek\?\.autoTranslateSong = songId""").findAll(auto).count())
        assertTrue(auto.contains("(peek != null && peek.autoTranslateSong == songId &&"))
        assertTrue(player.contains("iad1tya.echo.music.ui.component.LyricsPeek(coroutineScope)"))
        assertTrue(tidalBranch.contains("peek = lyricsCardPeek,"))
    }

    @Test
    fun `the header gets the player's ground over the scrolled page, read in draw`() {
        assertTrue(player.contains(".then(if (lyricsCardShown) Modifier.auraLyricsCardHeaderScrim { lyricsCardScroll.value } else Modifier)"))
        assertTrue(card.contains("internal fun Modifier.auraLyricsCardHeaderScrim(scrollPx: () -> Int): Modifier = drawBehind {"))
    }

    @Test
    fun `the sheet still folds and still dismisses from the top, and the queue still opens from the bottom`() {
        assertTrue(tidalBranch.contains("AuraPlayerScrollConnection(state, queueSheetState, onDismiss = { dismissPlayerSheet() }) {\n                                state.isExpanded && !queueSheetState.isExpanded"))
        val connection = card.substringAfter("internal class AuraPlayerScrollConnection(")
        assertTrue(connection.contains("if (available.y < 0f && !sheetFollows && queueMayOpen()) {"))
        assertTrue(connection.contains("queue.performFling(-available.y, null)"))
        // Review 5: the same destructive dismiss as the sheet's own drag (BottomSheet.kt passes its onDismiss too).
        assertTrue(connection.contains("sheet.performFling(-available.y, onDismiss)"))
        assertTrue(player.contains("        onDismiss = dismissPlayerSheet,\n"))
        // Review 1: a queue drag that lost its fling is settled by the next touch instead of following it.
        assertTrue(connection.contains("fun onPress() {\n        pressed = true\n        if (queueFollows) {\n            queueFollows = false\n            queue.performFling(0f, null)"))
        assertTrue(card.contains("awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)"))
        // The swipe-up gesture itself is untouched (it still answers wherever the page does not scroll).
        assertTrue(player.contains("val openQueueOnSwipeUp = Modifier.pointerInput(queueSheetState, state) {"))
    }

    @Test
    fun `nothing is lost - the cover's lyrics, the full screen and the queue's LETRA tab stay`() {
        assertTrue("lyrics in the cover's slot", player.contains("                if (showInlineLyrics) {\n                    // Owner 2026-10-13"))
        assertTrue(player.contains("if (isFullScreen && showInlineLyrics && !immersiveVideo) {\n            AuraLyricsScreen("))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("AURA_QUEUE_TAB_LYRICS -> {"))
        // The card's button opens the same full screen, and closing it goes back to the card.
        assertTrue(tidalBranch.contains("lyricsFullFromCard = true\n                                        showInlineLyrics = true\n                                        isFullScreen = true"))
        assertTrue(player.contains("if (lyricsFullFromCard) {\n                        lyricsFullFromCard = false\n                        showInlineLyrics = false"))
        assertTrue(card.contains("onClick = { ActionLog.tap(ActionId.PLR_LYRICS_CARD_FULL); onOpenFullScreen() },"))
    }

    @Test
    fun `the switch is on by default, in Ajustes, findable, in English and Spanish`() {
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val LyricsUnderCoverKey = booleanPreferencesKey(\"lyricsUnderCover\")"))
        assertTrue(keys.contains("const val LyricsUnderCoverDefault = true"))
        assertTrue(player.contains("iad1tya.echo.music.constants.LyricsUnderCoverKey,\n        iad1tya.echo.music.constants.LyricsUnderCoverDefault,"))
        val settings = main("ui/screens/settings/AppearanceSettings.kt")
        assertTrue(settings.contains("rememberPreference(LyricsUnderCoverKey, defaultValue = LyricsUnderCoverDefault)"))
        assertTrue(settings.contains("title = { Text(stringResource(R.string.lyrics_under_cover)) },"))
        val search = main("ui/screens/settings/SearchableSettings.kt")
        assertTrue(search.contains("R.string.lyrics_under_cover)"))
        assertTrue(res("values/echo_strings.xml").contains("name=\"lyrics_under_cover\""))
        assertTrue(res("values-es/echo_strings.xml").contains("<string name=\"lyrics_under_cover\">Letra bajo la portada</string>"))
        assertTrue(res("values-es/echo_strings.xml").contains("name=\"lyrics_under_cover_desc\""))
    }

    @Test
    fun `the source is credited`() {
        assertTrue(card.contains("Adapted from maxrave-dev/SimpMusic@0659635 (GPL-3.0)"))
        assertTrue(File(root, "THIRD-PARTY-NOTICES.md").readText().contains("app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayerLyricsCard.kt"))
    }
}

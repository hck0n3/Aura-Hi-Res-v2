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
    fun `the portrait phone page of the new design carries the card`() {
        // Row 1206 changed this contract by the owner's order: the large-screen player carries it too, through
        // AuraLyricsCardPage (see the test below); the phone's page keeps its own, unchanged.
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
        assertFalse("no clock of its own", body.contains("withFrame") || body.contains("LaunchedEffect") || body.contains("delay("))
        // Review 1: a gesture the card's list carries is never cut by the queue leaving rest or the card leaving the reveal line.
        assertTrue(tidalBranch.contains("lyricsCardScrollConnection.pressed || lyricsCardScroll.isScrollInProgress ||\n                                    lyricsCardScrollConnection.queueFollows"))
        assertTrue(tidalBranch.contains("lyricsCardHeld = lyricsCardBusy && (lyricsCardSeen || lyricsCardHeld)"))
        assertTrue(tidalBranch.contains("val lyricsCardLive = lyricsCardSeen || lyricsCardHeld"))
        // Review 4: the player opens on its cover again.
        assertTrue(player.contains("LaunchedEffect(state.isCollapsed) {\n        if (state.isCollapsed) lyricsCardScroll.scrollTo(0)\n    }"))
    }

    /**
     * Row 1206 (owner 2026-12-14, tablet / open foldable: «NO ME SALEN LAS LETRAS DEBAJO DE LA PORTADA»): the card was only wired
     * into the phone's portrait page (`tidalLayout`, which never exists in the split pane nor in the wide shape). Now the split
     * pane and the wide shape with the cover on top of the controls scroll on into the same card, with the phone's rules.
     */
    @Test
    fun `the large-screen player - split pane and wide shape - scrolls on into the same card`() {
        assertTrue(player.contains("val largeLyricsCardWanted = newDesignOn && lyricsUnderCover && !isTvOrCar && !showInlineLyrics && !showVideoSurface"))
        assertTrue(player.contains("val splitLyricsCardShown = largeLyricsCardWanted && inSplitPane"))
        // Only with the cover on top of the controls: a tablet or an open foldable, never a rotated phone (too short).
        assertTrue(player.contains("val wideLyricsCardShown = largeLyricsCardWanted && showQueuePane"))
        assertEquals("split pane and wide shape", 2, Regex("""AuraLyricsCardPage\(""").findAll(player).count())
        // Split pane: the same artwork and controls as its page always had, before the pinned path without the card.
        val split = player.substringAfter("} else if (splitLyricsCardShown && tidalLayout == null) {").substringBefore("} else if (tidalLayout == null) {")
        assertTrue(split.contains("AuraLyricsCardPage("))
        assertTrue(split.contains("modifier = Modifier.weight(1f).fillMaxWidth(),\n                            ) {\n                                artworkContent(Modifier.weight(1f).fillMaxWidth())\n                                controlsContent(denseControls)"))
        // Wide shape: the controls are composed once — inside the page with the card, or where they always were without it.
        val wide = player.substringAfter("} else if (wideLyricsCardShown) {").substringBefore("} else if (showQueuePane) {")
        assertTrue(wide.contains("AuraLyricsCardPage("))
        assertTrue(wide.contains("controlsContent(true)\n                                        Spacer(Modifier.height(6.dp))\n                                        AuraEngineStatusBar()"))
        assertTrue(player.contains("if (!wideLyricsCardShown) Column(\n                                horizontalAlignment = Alignment.CenterHorizontally,\n                                modifier = Modifier.fillMaxWidth().verticalScroll(wideControlsScroll),"))
        // Both open the same full screen and come back to the card.
        assertTrue(player.contains("val openLyricsFullFromCard: () -> Unit = {\n        lyricsFullFromCard = true\n        showInlineLyrics = true\n        isFullScreen = true\n    }"))
        assertEquals(2, Regex("""onOpenFullScreen = openLyricsFullFromCard,""").findAll(player).count())
        assertEquals("the player's one connection", 2, Regex("""connection = lyricsCardScrollConnection,""").findAll(player).count())
        assertEquals("the player's one peek (phone, split, wide)", 3, Regex("""peek = lyricsCardPeek,""").findAll(player).count())
        // The page: the box's height, then the card; the phone's rules for when its lyrics live (rule 7) and for the gestures.
        val page = card.substringAfter("internal fun AuraLyricsCardPage(").substringBefore("internal fun Modifier.auraLyricsCardHeaderScrim(")
        assertTrue(page.contains("val pageHeight = maxHeight"))
        assertTrue(page.contains("Modifier.fillMaxWidth().height(pageHeight)"))
        assertTrue(page.contains("Modifier.fillMaxSize()\n                .auraTrackPagePress(connection)\n                .nestedScroll(connection)\n                .verticalScroll(scroll)"))
        assertTrue(page.contains("auraLyricsCardSeen(scroll.value, revealPx) && sheet.isExpanded &&\n                    queue.isCollapsed && !queue.contentWarm"))
        assertTrue(page.contains("derivedStateOf { connection.pressed || scroll.isScrollInProgress || connection.queueFollows }"))
        assertTrue(page.contains("held = busy && (seen || held)"))
        assertTrue(page.contains("live = seen || held,"))
        assertFalse("no clock of its own", page.contains("withFrame") || page.contains("delay("))
    }

    private fun auraLyricsCardSeenProbe(scrollPx: Int) =
        iad1tya.echo.music.ui.newui.auraLyricsCardSeen(scrollPx, revealPx = 600)

    @Test
    fun `the card only peeks in - no screen kept on, no translation cancelled by its leaving`() {
        val lyrics = main("ui/component/Lyrics.kt")
        assertTrue(lyrics.contains("if (showLyrics && peek == null) {\n            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue(lyrics.contains("if (peek == null) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
        assertTrue(lyrics.contains("            if (peek == null) LyricsTranslationHelper.leaveView(scope)\n"))
        val auto = lyrics.substringAfter("// Default path: auto-translate").substringBefore("// A failed auto-translate must not poison")
        assertEquals(2, Regex("""scope = translationScope,""").findAll(auto).count())
        // Review 2: the «Traducir» path too runs in the player's scope for the card.
        val manual = lyrics.substringAfter("LyricsTranslationHelper.manualTrigger.collect {").substringBefore("LyricsTranslationHelper.clearTranslationsTrigger.collect {")
        assertEquals(2, Regex("""scope = translationScope,""").findAll(manual).count())
        assertFalse(manual.contains("scope = scope,"))
        // Review 2: no view starts again a translation already running for the song (card → full screen → card).
        assertTrue(auto.contains("            LyricsTranslationHelper.isTranslating(songId) ||\n"))
        assertTrue(player.contains("iad1tya.echo.music.ui.component.LyricsPeek(coroutineScope)"))
        assertTrue(tidalBranch.contains("peek = lyricsCardPeek,"))
    }

    @Test
    fun `a translation never leaves the spinner behind, nor outlives its song, nor is cut by a view that did not start it`() {
        val helper = main("lyrics/LyricsTranslationHelper.kt")
        val translate = helper.substringAfter("    fun translateLyrics(").substringBefore("    private fun isOnline(")
        // Review 3: the new generation, its fields and «Translating» under the lock BEFORE the old job is cancelled.
        assertTrue(translate.contains("val (generation, previous) = synchronized(jobLock) {\n            val next = ++translationGeneration\n            inFlightSongId = songId.ifEmpty { null }\n            translationJobScope = scope\n            _status.value = TranslationStatus.Translating"))
        assertTrue(translate.indexOf("next to translationJob\n        }\n        previous?.cancel()") > 0)
        assertFalse(translate.contains("        translationJob?.cancel()\n        _status.value = TranslationStatus.Translating"))
        assertTrue(translate.contains("} finally {"))
        assertTrue(translate.contains("synchronized(jobLock) {\n                    if (translationGeneration == generation) {\n                        inFlightSongId = null\n                        translationJobScope = null\n                        if (_status.value is TranslationStatus.Translating) _status.value = TranslationStatus.Idle"))
        // Review 3: a view that waited for another view's translation gets its lines too (also a 90-99 % answer).
        assertEquals("cache hit, streaming, final answer", 3, Regex("""publishLines\(\n\s*generation, songId, lyrics\.size, targetLanguage, mode,""").findAll(translate).count())
        assertTrue(helper.contains("if (translationGeneration != generation) return"))
        val lyrics = main("ui/component/Lyrics.kt")
        val reader = lyrics.substringAfter("LyricsTranslationHelper.liveTranslation.collect { live ->").substringBefore("\n    }\n")
        assertTrue(reader.contains("if (live == null || live.songId != songId || live.lineCount != lines.size) return@collect"))
        assertTrue(reader.contains("live.lines.forEach { (index, text) -> lines.getOrNull(index)?.translatedTextFlow?.value = text }"))
        assertTrue("after the database load", lyrics.indexOf("LyricsTranslationHelper.loadTranslationsFromDatabase(\n                lyrics = lines,") < lyrics.indexOf("LyricsTranslationHelper.liveTranslation.collect"))
        assertTrue(translate.contains("if (!isCompositionActive || error is kotlinx.coroutines.CancellationException) {"))
        assertTrue(helper.contains("songId != null && inFlightSongId == songId && translationJob?.isActive == true"))
        assertTrue(helper.contains("if (translationJob?.isActive == true && translationJobScope !== viewScope) return\n        cancelTranslation()"))
        assertTrue(helper.contains("if (running != songId && translationJob?.isActive == true) {"))
        assertTrue(player.contains("playerConnection.lyricsMediaMetadata\n            .map { it?.id }\n            .distinctUntilChanged()\n            .collect { iad1tya.echo.music.lyrics.LyricsTranslationHelper.cancelForOtherSong(it) }"))
    }

    @Test
    fun `the header gets the player's ground over the scrolled page, read in draw`() {
        assertTrue(player.contains(".then(if (lyricsCardShown) Modifier.auraLyricsCardHeaderScrim { lyricsCardScroll.value } else Modifier)"))
        assertTrue(card.contains("internal fun Modifier.auraLyricsCardHeaderScrim(scrollPx: () -> Int): Modifier = drawBehind {"))
    }

    @Test
    fun `the sheet still folds and still dismisses from the top, and the queue still opens from the bottom`() {
        // Review 2: the hand-over lives in the player, outside the sheet's content (which leaves at the collapsed rest).
        val beforeSheet = player.substringBefore("    BottomSheet(\n        state = state,")
        assertTrue(beforeSheet.contains("    val lyricsCardScrollConnection = remember(state, queueSheetState) {\n        AuraPlayerScrollConnection(state, queueSheetState, coroutineScope, onDismiss = { dismissPlayerSheet() }) {\n            state.isExpanded && !queueSheetState.isExpanded"))
        assertTrue(beforeSheet.contains("onDispose { lyricsCardScrollConnection.letGo() }"))
        assertFalse(tidalBranch.contains("AuraPlayerScrollConnection("))
        // Review 2: while the sheet follows a handed-over drag its content stays, so the drag ends through the sheet's fling.
        val sheet = main("ui/component/BottomSheet.kt")
        assertTrue(sheet.contains("if (!state.isCollapsed || state.contentWarm || state.contentHeld) {"))
        assertTrue(sheet.contains("    var contentHeld by mutableStateOf(false)\n        internal set"))
        val connection = card.substringAfter("internal class AuraPlayerScrollConnection(")
        assertEquals("both sheet branches hold the content", 2, Regex("""holdSheet\(\)\n            sheet\.dispatchRawDelta\(available\.y\)""").findAll(connection).count())
        assertTrue(connection.contains("if (available.y < 0f && !sheetFollows && queueMayOpen()) {"))
        // Review 3: only a finger hands a drag over (a wheel or trackpad has no release or fling to end it).
        assertTrue(connection.contains("if (!pressed && !queueFollows && !sheetFollows) return Offset.Zero\n        if (available.y < 0f && !sheetFollows && queueMayOpen()) {"))
        assertTrue(connection.contains("queue.performFling(-available.y, null)"))
        // The same destructive dismiss as the sheet's own drag end (BottomSheet.kt: `state.performFling(velocity, onDismiss)`).
        assertTrue(connection.contains("sheet.performFling(-available.y, onDismiss)\n            releaseSheet()"))
        assertTrue(player.contains("        onDismiss = dismissPlayerSheet,\n"))
        // Cut short (no fling: the page left, the touch went up without one): the sheet's own onDragCancel, the queue settled.
        assertTrue(connection.contains("if (!sheet.holdRestWhileFollowing) {\n                sheet.snapTo(sheet.collapsedBound)\n            } else if (sheetStartedExpanded) {\n                sheet.expandSoft()\n            } else {\n                sheet.snapToCollapsed()\n            }"))
        assertTrue(connection.contains("repeat(3) { withFrameNanos { } }\n            if (!pressed) settleCutShort()"))
        assertTrue(connection.contains("fun onPress() {\n        pressed = true\n        settleCutShort()"))
        assertTrue(card.contains("awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)"))
        assertTrue("the page leaving composition ends the gesture too", card.contains("} finally {\n            connection.onRelease()"))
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

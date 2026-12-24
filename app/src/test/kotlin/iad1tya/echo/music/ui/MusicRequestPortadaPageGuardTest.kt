package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1294 (owner 2026-12-14, «Pedir música» «Opción 1 · Portada y negro a pantalla completa»): with Inicio B on a
 * phone the request opens as a whole page (the activity's full-screen host of row 1225) instead of the sheet, in Inicio B's
 * language — and everything the sheet had is still there (UI_INVENTORY: «Se conserva todo»). The result's top is ONE cover
 * (row 1236: no 2×2 grid built by Aura).
 */
class MusicRequestPortadaPageGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val page by lazy { main("ui/newui/AuraMusicRequestPortada.kt") }

    @Test
    fun `only Inicio B on a phone opens the page, in the full-screen host, with the sheet's own calls, and the sheet stays for the rest`() {
        val card = main("ui/newui/AuraMusicRequest.kt").substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        val route = card.indexOf("if (sheetOpen && portada && rememberAuraFullScreenPortal(AURA_MUSIC_REQUEST_PAGE_PORTAL) {")
        val sheet = card.indexOf("if (sheetOpen) CompositionLocalProvider(LocalAuraBitChordHome provides false) {")
        assertTrue("the page comes first, the sheet after it", route in 0 until sheet)
        assertTrue(card.contains("    ) return\n"))
        for (call in listOf(
            "onSave = viewModel::saveLastAsPlaylist", "onRemoveSong = viewModel::removeFromLast", "onDismissLast = viewModel::dismissLast",
            "onCancel = viewModel::reset", "onNeedAlternate = viewModel::loadAlternate", "onSaveAlternate = viewModel::saveAlternateAsPlaylist",
            "contextForAlternate = viewModel::contextForAlternate", "onRequest = viewModel::request",
            "if (state !is MusicRequestUiState.Working) viewModel.reset()",
        )) {
            assertEquals("$call: page and sheet", 2, Regex(Regex.escape(call)).findAll(card).count())
        }
        // The pause while it searches and the relay stay in the card, for the page and the sheet alike (row 471).
        assertTrue(card.contains("playerConnection.player.pause()") && card.contains("playerConnection.playQueue("))
        // The gate: Inicio B on a phone only (tablet, foldable, landscape, TV and the old design keep the sheet / TV page).
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("portada = phoneBitChord,"))
        assertTrue(page.contains("internal const val AURA_MUSIC_REQUEST_PAGE_PORTAL = 2L"))
        assertTrue("the stories keep id 1", main("ui/newui/AuraWrappedScreen.kt").contains("private const val AURA_WRAPPED_STORIES_PORTAL = 1L"))
    }

    @Test
    fun `the page is Inicio B's - deep ground, back, a touch never reaches what is under it, glass field and the scalloped play`() {
        assertTrue(page.contains("BackHandler(onBack = onDismiss)"))
        assertTrue(page.contains(".pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }"))
        assertTrue(page.contains(".auraGroundFill(),"))
        assertTrue(page.contains("AuraDetailBackButton(\n            onClick = onDismiss,\n            glass = true,"))
        assertTrue(page.contains(".auraTopControlGlass(RoundedCornerShape(34.dp))"))
        assertTrue(page.contains(".clip(AuraHomePlayShape)"))
        assertTrue(page.contains("AuraHomeMoodChip(text = stringResource(label), selected = mode == option, onClick = {\n                            if (!musicRequestChipFixed(last, working, prompt)) mode = option\n                            refocusAfter = true\n                            musicRequestRefocus(last, working, option, prompt)"))
        assertTrue(page.contains("fontSize = 40.sp,"))
        val hero = main("ui/newui/AuraHomeHero.kt")
        assertTrue(hero.contains("private val AuraHeroPlayShape = GenericShape {"))
        assertTrue(hero.contains("internal val AuraHomePlayShape: androidx.compose.ui.graphics.Shape get() = AuraHeroPlayShape"))
        assertTrue(hero.contains("internal const val AURA_HOME_PLAY_WAITING_ALPHA = AURA_HERO_PLAY_WAITING_ALPHA"))
        assertTrue("the keyboard opens by itself", page.contains("LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }"))
        assertTrue(page.contains(".imePadding(),"))
    }

    @Test
    fun `everything the sheet had is kept on the page`() {
        // Microphone and its dictation (the «Escuchando…» window with Cancelar / OK lives in rememberAuraVoiceSearch).
        assertTrue(page.contains("icon = AuraIcons.Mic,") && page.contains("voice.launch()") && page.contains("settleMs = MUSIC_REQUEST_DICTATION_SETTLE_MS"))
        assertTrue(page.contains("onResult = { spoken ->\n            prompt = spoken\n            send(spoken)"))
        val voice = main("ui/newui/AuraSearchScreen.kt")
        assertTrue(voice.contains("forceWindow = true,") && voice.contains("if (settleMs > 0L && liveText.isNotEmpty()) {"))
        // «Empezar»: off with no text, the spinner while it searches; the keyboard's Go too.
        assertTrue(page.contains("val canSend = prompt.isNotBlank() && !working"))
        assertTrue(page.contains("enabled = canSend,"))
        assertTrue(page.contains("if (working) {\n                CircularProgressIndicator("))
        assertTrue(page.contains("ActionLog.tap(ActionId.REQ_SEND); onSend()") && page.contains("ActionLog.tap(ActionId.REQ_SEND_KEY); onSend()"))
        // Searching: «7 de 12 listas» once known, and Cancelar.
        assertTrue(page.contains("if (search != null && search.total > 0) {") && page.contains("R.string.music_request_working_count, search.done, search.total"))
        assertTrue(page.contains(".auraClickableInternal(onClick = onCancel)") && page.contains("R.string.cancel"))
        // «No encontré nada para eso…» under the field.
        val field = page.substringAfter("val field: @Composable () -> Unit = {").substringBefore("    Box(\n")
        assertTrue(field.indexOf("AuraRequestPortadaField(") < field.indexOf("R.string.music_request_empty"))
        // Suggestions: the 2 personal + 6 at random, one already asked not twice; Todo / Conocido / Descubrir.
        assertTrue(page.contains("musicRequestSuggestions(currentArtist)"))
        assertTrue(page.contains("recentPrompts.none { it.equals(text, ignoreCase = true) }"))
        assertTrue(page.contains("ActionLog.tap(ActionId.REQ_SUGGESTION)"))
        for (res in listOf("music_request_focus_all", "music_request_focus_familiar", "music_request_focus_discover")) {
            assertTrue(res, page.contains("R.string.$res"))
        }
        // «Pedir de nuevo»: repeat, ✕ for one, «Borrar todo».
        assertTrue(page.contains("MusicRequestHistory.clear()") && page.contains("MusicRequestHistory.remove(text)"))
        assertTrue(page.contains("ActionLog.tap(ActionId.REQ_HISTORY)") && page.contains("R.string.music_request_remove_entry"))
        assertTrue(page.contains("R.string.music_request_recent_label") && page.contains("R.string.music_request_clear_history"))
        // The result: ✕, Pequeña/Grande, «Ver las N» with ✕ per song, «Completando la lista…», «Guardada…», the filter note.
        for (part in listOf(
            "ActionLog.tap(ActionId.REQ_DISMISS); onDismiss()", "R.string.music_request_size_small", "R.string.music_request_size_big",
            "R.string.music_request_show_all, last.songs.size", "R.string.music_request_show_less", "onRemoveSong(song.id)",
            "R.string.music_request_remove_from_save", "R.string.music_request_edit_hint", "last.fillRunning ->",
            "R.string.music_request_filling", "R.string.music_request_saved", "ActionLog.tap(ActionId.REQ_SAVE); onSave()",
            "R.string.music_request_relaxed_familiar", "R.string.music_request_relaxed_discover", "ActionLog.tap(ActionId.REQ_SONG)",
            "R.string.music_request_playing_title, last.title", "R.plurals.n_song",
        )) {
            assertTrue(part, page.contains(part))
        }
        // The other option on the swipe: searched only when reached, «Escuchar esta opción», «Guardar», «+N más», «Buscando otra opción…».
        assertTrue(page.contains("rememberPagerState(pageCount = { 2 })") && page.contains("if (pagerState.currentPage == 1) onNeedAlternate()"))
        for (part in listOf(
            "R.string.music_request_play_option", "ActionLog.tap(ActionId.REQ_ALT_PLAY)", "ActionLog.tap(ActionId.REQ_ALT_SAVE); onSave()",
            "R.string.music_request_other_option_more, alt.songs.size - 8", "R.string.music_request_other_option_loading",
            "R.string.music_request_other_option_empty", "R.string.music_request_other_option_title, last.title",
            "ActionLog.tap(ActionId.REQ_ALT_SONG)", "R.string.music_request_swipe_hint",
        )) {
            assertTrue(part, page.contains(part))
        }
        // Source order: the result, the pills, then the ideas and the history (each its own block).
        // Row 2225 (owner 2026-12-24): «Pedir de nuevo» became a lazy row of cards, one per request.
        val body = page.substringAfter("internal fun AuraMusicRequestPortadaPage(").substringBefore("\n}\n")
        val order = listOf("last != null -> AuraRequestPortadaResult(", "AuraHomeMoodChip(text = stringResource(label)", "AuraRequestIdeaCard(", "items(recentPrompts, key = { it.trim().lowercase() }) { text ->")
            .map { body.indexOf(it) }
        assertTrue("$order", order.all { it >= 0 } && order == order.sorted())
        // Row 1294 review, the approved text: under a result, going down, «las píldoras, el historial y las ideas»; the opening
        // screen keeps the mockup's ideas-then-history.
        val ideas = body.substringAfter("val ideas: @Composable () -> Unit = {").substringBefore("val history: @Composable () -> Unit = {")
        assertTrue(ideas.contains("AuraRequestIdeaCard(") && !ideas.contains("items(recentPrompts, key = { it.trim().lowercase() }) { text ->"))
        val history = body.substringAfter("val history: @Composable () -> Unit = {").substringBefore("if (docked) {\n                    history()")
        assertTrue(history.contains("items(recentPrompts, key = { it.trim().lowercase() }) { text ->") && !history.contains("AuraRequestIdeaCard("))
        val placed = body.indexOf(
            "if (docked) {\n                    history()\n                    ideas()\n                } else {\n                    ideas()\n                    history()\n                }",
        )
        assertTrue("history before the ideas under a result", placed > body.indexOf("AuraHomeMoodChip(text = stringResource(label)"))
        assertEquals("each block placed once per branch", 2, Regex(Regex.escape("history()")).findAll(body).count())
        assertEquals(2, Regex(Regex.escape("ideas()")).findAll(body).count())
        assertTrue("docked means a result on screen", body.contains("val docked = last != null && !working"))
    }

    @Test
    fun `the result is one cover, the first song's, never a grid (row 1236)`() {
        assertTrue(page.contains("song = last.songs.firstOrNull(),") && page.contains("AuraRequestPortadaCover(song = alt.songs.firstOrNull())"))
        val cover = page.substringAfter("private fun AuraRequestPortadaCover(").substringBefore("\n}\n")
        assertEquals(1, Regex("""AuraStableCoverImage\(""").findAll(cover).count())
        assertTrue(cover.contains("Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE)"))
        for (grid in listOf("chunked(2)", "GenreArt.Art.Mosaic", "take(4)", "AuraRequestCoverStack(")) {
            assertFalse(grid, page.contains(grid))
        }
    }

    @Test
    fun `nothing moves by itself and nothing about the user goes to the log`() {
        for (loop in listOf("rememberInfiniteTransition", "withFrameNanos", "while (", "infiniteRepeatable")) {
            assertFalse(loop, page.contains(loop))
        }
        // The only spinners: «Empezar» while it searches, «Completando la lista…» and «Buscando otra opción…» — as the sheet's.
        assertEquals(3, Regex("""CircularProgressIndicator\(""").findAll(page).count())
        for (log in listOf("Timber.", "AppLogger", "Log.d(", "Log.i(", "Log.w(")) {
            assertFalse(log, page.contains(log))
        }
    }

    @Test
    fun `while a full-screen page is open TalkBack cannot leave it for what is drawn underneath`() {
        // Row 1294 review: the page is not a window, so the sheet's TalkBack trap must be rebuilt in the activity.
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("import androidx.compose.ui.semantics.clearAndSetSemantics\n"))
        assertTrue("only while the host holds a page; empty → the plain Modifier", activity.contains(
            "val underFullScreenPage = if (auraFullScreenHost.entries.isNotEmpty()) {\n" +
                "                        Modifier.clearAndSetSemantics {}\n" +
                "                    } else {\n" +
                "                        Modifier\n" +
                "                    }",
        ))
        // hideFromAccessibility() only hides its own node in Compose 1.13; the children under it would still be read.
        assertFalse(activity.contains("hideFromAccessibility()"))
        val outlet = activity.indexOf("iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraFullScreenHost)")
        val defined = activity.indexOf("val underFullScreenPage = ")
        val scaffold = activity.indexOf("Scaffold(\n                        snackbarHost = { SnackbarHost(snackbarHostState) },")
        assertTrue(defined in 0 until scaffold && scaffold < outlet)
        // Everything under the outlet: the Scaffold (pages, bars, mini player, player sheet), the update card, the notice capsule (row 2031), the sheet
        // pages, the menus and the «Deshacer» notice.
        for (under in listOf(
            "                            .nestedScroll(refreshFlingHold)\n                            .then(underFullScreenPage)\n                    ) {",
            "modifier = Modifier.align(Alignment.BottomCenter).then(underFullScreenPage),\n                    )\n\n                    // Row 2031",
            "Modifier.fillMaxWidth())\n                            .then(underFullScreenPage),\n                    )\n\n                    // Row 1024",
            "state = LocalBottomSheetPageState.current,\n                        modifier = Modifier.align(Alignment.BottomCenter).then(underFullScreenPage)\n",
            "state = LocalMenuState.current,\n                        modifier = Modifier.align(Alignment.BottomCenter).then(underFullScreenPage)\n",
            "WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))\n                            .then(underFullScreenPage),",
        )) {
            val at = activity.indexOf(under)
            assertTrue(under, at in (scaffold + 1) until outlet)
        }
        assertEquals("never the host itself, nor the floating windows above it", 6,
            Regex(Regex.escape(".then(underFullScreenPage)")).findAll(activity).count())
        assertTrue(activity.indexOf(".then(underFullScreenPage)", outlet) < 0)
    }
}

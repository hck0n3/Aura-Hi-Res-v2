package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 436-438 (owner 2026-10-18): the result card of «Pedir música» is a two-page carousel (this list / another
 * option), every row carries its cover, and the second option is searched only when the page is reached.
 */
class MusicRequestCardGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the card is a pager of two options and asks for the second one only when it is reached`() {
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val card = ui.substringAfter("private fun AuraMusicRequestResultCard(").substringBefore("private fun AuraMusicRequestOptionHeader(")
        assertTrue(card.contains("rememberPagerState(pageCount = { 2 })"))
        assertTrue(card.contains("HorizontalPager("))
        assertTrue("la segunda opción solo se pide al llegar a ella", card.contains("if (pagerState.currentPage == 1) onNeedAlternate()"))
        assertTrue(ui.contains("onNeedAlternate = viewModel::loadAlternate"))
        assertTrue(ui.contains("contextForAlternate = viewModel::contextForAlternate"))
    }

    @Test
    fun `every row shows its cover, and the header stacks the first three`() {
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val row = ui.substringAfter("private fun AuraRequestSongRow(").substringBefore("private fun Modifier.auraRequestOptionSurface()")
        assertTrue(row.contains("AuraCover("))
        assertTrue(row.contains("thumbnailUrl = song.thumbnailUrl"))
        assertTrue(ui.substringAfter("private fun AuraRequestCoverStack(").substringBefore("private fun AuraRequestSongRow(").contains("songs.take(3)"))
        // The plain index + one-line text row is gone.
        assertFalse(ui.contains("text = \"\${index + 1}\""))
    }

    @Test
    fun `the lists can be shown big or small and the change animates instead of jumping`() {
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val card = ui.substringAfter("private fun AuraMusicRequestResultCard(").substringBefore("private fun AuraMusicRequestOptionHeader(")
        assertTrue("hay un interruptor grande/pequeña", card.contains("music_request_size_small") && card.contains("music_request_size_big"))
        assertTrue("las dos opciones reciben el tamaño", card.contains("AuraMusicRequestOptionOne(last = last, big = big") && card.contains("AuraMusicRequestOptionTwo(last = last, big = big"))
        assertTrue("la tarjeta anima su alto", card.contains("animateContentSize("))
        assertTrue("las portadas de las filas animan su tamaño", ui.substringAfter("private fun AuraRequestSongRow(").substringBefore("private fun Modifier.auraRequestOptionSurface()").contains("animateDpAsState("))
        assertTrue("el apilado de portadas anima su tamaño", ui.substringAfter("private fun AuraRequestCoverStack(").substringBefore("private fun AuraRequestSongRow(").contains("animateDpAsState("))
        assertTrue("la superficie de cada opción anima su alto", ui.substringAfter("private fun Modifier.auraRequestOptionSurface()").substringBefore("@Composable").contains("animateContentSize("))
    }

    @Test
    fun `the alternative is another list, one search per request, without the first list's songs, in the same target`() {
        val vm = main("viewmodels/MusicRequestViewModel.kt")
        val load = vm.substringAfter("fun loadAlternate()").substringBefore("fun contextForAlternate()")
        // Row 512: still one search per request while the answer is good; only an EMPTY answer may be asked again (3 times at most).
        assertTrue("una sola vez por petición", load.contains("current.alternate != AlternateOption.NotAsked && !retry"))
        assertTrue("una respuesta vacía se puede reintentar", load.contains("current.alternate == AlternateOption.Empty && alternateAttempts < MAX_ALTERNATE_ATTEMPTS"))
        assertTrue("sin las canciones de la primera", load.contains("MusicRequestFocusFilter.distinctFrom(visible + songs, produced?.songs.orEmpty().filter { it.id !in visibleIds })"))
        assertTrue("la segunda pasada tampoco repite la primera", load.contains("MusicRequestFocusFilter.distinctFrom(visible + songs, extra)"))
        assertTrue("segunda pasada con la memoria de lo servido liberada", load.contains("MusicRequestRecents.releaseExcept(visibleIds)"))
        assertTrue("con el mismo filtro Conocido/Descubrir", load.contains("MusicRequestFocusFilter.select(args.focus"))
        assertTrue(vm.substringAfter("fun contextForAlternate()").substringBefore("fun saveAlternateAsPlaylist()").contains("RequestStyleTargets.put(altId"))
        assertTrue(vm.contains("sealed interface AlternateOption"))
    }

    @Test
    fun `asking for music pauses what plays until the requested song starts, and only a search that ends without music gives it back`() {
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val card = ui.substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        assertTrue("pausa al empezar a buscar", card.contains("playerConnection.player.pause()") && card.contains("pausedForRequest = true"))
        assertTrue("si algo la reanuda mientras busca, se vuelve a pausar", card.contains("playerConnection.isPlaying.collect") && card.contains("if (playing)"))
        assertTrue("solo se devuelve si NO hay música pedida", card.contains("if (state !is MusicRequestUiState.Ready) playerConnection.player.play()"))
        assertTrue("la música pedida entra con playQueue", card.contains("playerConnection.playQueue("))
        val body = ui.substringAfter("private fun AuraMusicRequestSheetBody(").substringBefore("private fun AuraMusicRequestResultCard(")
        assertTrue("hay un botón para cancelar la búsqueda", body.contains("onClick = onCancel") && card.contains("onCancel = viewModel::reset"))
    }

    @Test
    fun `the sheet body scrolls inside a bounded height so the last rows are never cut off`() {
        // Owner 2026-10-20: «cuando entrega resultados y se expande, las letras de la parte de abajo no se ven por completo».
        // The body was a plain Column in a window that clips to its maximum height: the suggestions, «Pedir de nuevo» and
        // sometimes «Guardar como lista» fell outside it with no way to reach them.
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val body = ui.substringAfter("private fun AuraMusicRequestSheetBody(").substringBefore("private fun AuraMusicRequestResultCard(")
        val column = body.substringAfter("    Column(\n        modifier = Modifier\n            .fillMaxWidth()").substringBefore("verticalArrangement = Arrangement.spacedBy(14.dp)")
        assertTrue("el cuerpo tiene un tope de alto", column.contains(".heightIn(max = maxBodyHeight)"))
        assertTrue("y se desplaza por dentro", column.contains(".verticalScroll(rememberScrollState())"))
        assertTrue("el tope va ANTES del desplazamiento (sin él, verticalScroll con alto infinito se rompe)", column.indexOf(".heightIn(") < column.indexOf(".verticalScroll("))
        assertTrue("el relleno de abajo va dentro del desplazamiento", column.indexOf(".verticalScroll(") < column.indexOf(".padding(bottom = 24.dp)"))
    }

    @Test
    fun `on the TV, Pedir musica is a TV tile and the TV menu panel, and the keyboard waits for OK`() {
        // Row 960 (T9, owner 2026-12-06): «Modo TV: la de Pedir música en modo TV tiene que estar adecuada a la interfaz de TV».
        // The TV's Inicio drew the phone's card under its last shelf and opened the phone's sheet, the TV keyboard up at once.
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val card = ui.substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        assertTrue("the TV entrance", card.contains("if (tv) {\n        TvMusicRequestTile("))
        assertTrue("the phone keeps its card", card.contains("} else AuraHomeInviteCard("))
        assertTrue(card.contains("tv = tv,"))
        val sheet = ui.substringAfter("private fun AuraMusicRequestSheet(").substringBefore("private fun AuraMusicRequestSheetBody(")
        val tvBranch = sheet.indexOf("if (tv) {")
        assertTrue("the TV page comes before the phone's glass window and bottom sheet", tvBranch in 0 until sheet.indexOf("AuraInWindowDialog("))
        // T17 (owner 2026-12-06, DECISIONS.md: «Replace that, in TV form only, with a FULL-SCREEN TV page»): the TV menu panel
        // docked at the right became the full-screen TV page (registry 984, test below).
        assertTrue(sheet.contains("TvMusicRequestPage("))
        assertFalse(sheet.contains("TvMenuPanel("))

        val body = ui.substringAfter("private fun AuraMusicRequestSheetBody(").substringBefore("private fun AuraMusicRequestResultCard(")
        assertTrue("no field focus on opening on the TV", body.contains("LaunchedEffect(Unit) { if (!tv) runCatching { focus.requestFocus() } }"))
        assertTrue("the remote is never left on nothing", body.contains("if (last != null && !tv) focusManager.clearFocus()"))
        assertTrue("the keyboard waits for OK", body.contains("readOnly = tv && !tvEditing,") && body.contains("Modifier.tvKeyboardOnOk(tvEditing) { tvEditing = true }"))
        assertTrue(body.contains("LaunchedEffect(fieldFocused) { if (!fieldFocused) tvEditing = false }"))
        assertTrue(body.contains("modifier = if (tvMicFocus != null) Modifier.focusRequester(tvMicFocus) else Modifier,"))
        assertEquals("sending from the field or «Empezar» lands on the microphone", 2, Regex("""tvToMic\(\); send\(prompt\)""").findAll(body).count())
        // Fresh review 2026-12-06: a suggestion once asked, «Cancelar», «Borrar todo», a ✕… go away with the remote on them and
        // Compose clears the focus; the body, on the TV only, hands it back to the microphone.
        assertTrue(body.contains("if (tv) {\n                    Modifier.onFocusChanged {\n                        if (tvBodyFocused && !it.hasFocus) tvFocusLost++"))
        assertTrue(body.contains("LaunchedEffect(tvFocusLost) { if (tvFocusLost > 0) tvToMic() }"))

        // A remote cannot swipe: on the TV the other option (and back) is a chip; the phone keeps its swipe hint.
        val result = ui.substringAfter("private fun AuraMusicRequestResultCard(").substringBefore("private fun AuraMusicRequestOptionHeader(")
        assertTrue(result.contains("ActionLog.tap(ActionId.REQ_OTHER_OPTION)"))
        assertTrue(result.contains("pagerState.animateScrollToPage(if (toOther) 1 else 0)"))
        assertTrue(result.contains("} else if (pagerState.currentPage == 0) {\n            Text(\n                text = stringResource(R.string.music_request_swipe_hint),"))
        // The song rows light up as the TV menu's rows; the ring everywhere else.
        val row = ui.substringAfter("private fun AuraRequestSongRow(").substringBefore("private fun Modifier.auraRequestOptionSurface()")
        assertTrue(row.contains("it.tvMenuRowPlate(tvMenuFocus, RoundedCornerShape(10.dp)) else it.auraTvRing(RoundedCornerShape(10.dp))"))

        // The tile (row 2263, owner 2026-12-24, design A): the wide poster card, the spinner while it searches; its own tap code.
        val tile = main("ui/tv/TvMusicRequest.kt")
        for (part in listOf(".size(width = TvPosterRequestWidth, height = TvPosterSize)", ".tvRequestAurora()", "TvColors.FocusOutline", "ActionLog.tap(ActionId.TV_HOME_REQUEST)", "if (loading) {")) {
            assertTrue(part, tile.contains(part))
        }
        assertFalse("no glass or blur on a TV GPU", tile.contains("haze") || tile.contains("blur("))

        // TV Inicio: the first card of the quick row, no longer under the last shelf; the phone's Inicio unchanged.
        val tvHome = main("ui/tv/TvHomeScreen.kt")
        val request = tvHome.indexOf("AuraMusicRequestCard(\n")
        assertTrue(request > tvHome.indexOf("item(key = \"tv_home_quick\")") && request < tvHome.indexOf("quick.forEach { entry ->"))
        assertTrue(tvHome.substring(request).substringBefore("quick.forEach { entry ->").contains("tv = true,"))
        assertFalse(tvHome.contains("tv_home_request"))
        assertFalse(main("ui/newui/AuraHomeScreen.kt").substringAfter("AuraMusicRequestCard(").substringBefore("\n                    }").contains("tv ="))

        // The panel lands on the given control instead of its first one, on a remote only.
        val host = main("ui/tv/TvMenuHost.kt")
        assertTrue(host.contains("if (initialFocus != null && rememberAuraTvFocus()) {"))
        assertTrue(host.contains(".then(if (initialFocus == null) Modifier.tvInitialFocus(content) else Modifier)"))
    }

    @Test
    fun `on the TV, Pedir musica is a full-screen TV page (T17)`() {
        // Registry 984 (T17, owner 2026-12-06): «no me gusta como sale allá una esquina, no se adapta lo mejor al diseño de
        // Spotify». The TV menu panel docked at the right, with the phone's result card inside, became a full-screen TV page.
        val ui = main("ui/newui/AuraMusicRequest.kt")
        val sheet = ui.substringAfter("private fun AuraMusicRequestSheet(").substringBefore("private fun AuraMusicRequestSheetBody(")
        assertTrue(sheet.contains("if (tv) {\n        TvMusicRequestPage("))
        assertTrue(sheet.contains("onDismiss = onDismiss,\n        )\n        return\n    }"))
        // The hand-off and the pause stay in the card, which stays on Inicio under the page's window.
        val card = ui.substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        assertTrue(card.contains("LaunchedEffect(ready) {") && card.contains("LaunchedEffect(searching) {"))

        val tv = main("ui/tv/TvMusicRequest.kt")
        val page = tv.substringAfter("internal fun TvMusicRequestPage(").substringBefore("private fun TvMusicRequestContent(")
        // Its own window over the whole screen, on the 960×540 design screen (TvScaled does not scale inside a window).
        assertTrue(page.contains("Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false))"))
        assertTrue(page.contains("val scale = tvScreenScale()"))
        assertTrue(page.contains("Density(native.density * scale, native.fontScale)"))
        // The windows it opens (dictation, microphone permission) are TV windows: the flat grey card, no glass.
        for (part in listOf("LocalTvMenuSkin provides true", "LocalInsideDialogWindow provides true", "LocalOverlayHazeState provides null")) {
            assertTrue(part, page.contains(part))
        }

        val content = tv.substringAfter("private fun TvMusicRequestContent(").substringBefore("private fun TvMusicRequestField(")
        // A TV page: its ground and the colour of what plays. Row 2264 (owner 2026-12-24, design A): one centred column, the
        // question and the controls always on top (so the microphone can always take the remote back), all the rest in one list.
        for (part in listOf(".tvGround()", ".tvCoverWash(wash)", "R.string.tv_request_question", "R.string.tv_request_ideas", "TvIdeaCard(", "LazyColumn(", ".focusRestorer()", "TvRequestSongRow(")) {
            assertTrue(part, content.contains(part))
        }
        assertTrue(content.indexOf("focusRequester(micFocus)") < content.indexOf("LazyColumn("))
        // The remote starts on the field and the keyboard waits for OK on it; sending lands on the microphone; a control that
        // goes away under the remote hands it back to the microphone (row 960's rules).
        assertTrue(content.contains("if (tvRequestFocus(if (working) micFocus else fieldFocus)) return@LaunchedEffect"))
        assertFalse(content.contains("fieldFocus.requestFocus()"))
        val field = tv.substringAfter("private fun TvMusicRequestField(").substringBefore("private fun TvRequestSongRow(")
        assertTrue(field.contains("readOnly = !editing,") && field.contains("modifier = modifier.tvKeyboardOnOk(editing, onEdit),"))
        // The buttons live inside the field's pill: until it is being edited, the arrows leave it.
        assertTrue(field.contains("!editing && direction != null && event.type == KeyEventType.KeyDown && focusManager.moveFocus(direction)"))
        // What was asked and what came back are read from the first line.
        assertTrue(content.contains("LaunchedEffect(working, contextId, state is MusicRequestUiState.Empty) { listState.scrollToItem(0); pageScroll.scrollTo(0) }"))
        assertEquals(2, Regex("""toMic\(\); send\(prompt\)""").findAll(content).count())
        assertTrue(content.contains("if (pageFocused && !it.hasFocus) focusLost++"))
        // Owner 2026-12-26 («le doy hacia abajo con el control y no me deja, se sube él solo hacia arriba»): every focus move says
        // «no focus» first, so the microphone takes the remote only when the focus is still missing a frame later.
        assertTrue(content.contains("withFrameNanos { }\n        if (!pageFocused) toMic()"))
        assertFalse(content.contains("if (focusLost > 0) toMic()"))
        // Mode and suggestions are TV chips; the suggestions wrap instead of being cut.
        assertTrue(content.contains("TvChip(text = stringResource(label), selected = mode == option, onClick = {\n                    if (!iad1tya.echo.music.ui.newui.musicRequestChipFixed(last, working, prompt)) mode = option\n                    refocusAfter = true\n                    iad1tya.echo.music.ui.newui.musicRequestRefocus(last, working, option, prompt)"))
        assertTrue(content.contains("FlowRow(") && !content.contains("horizontalScroll("))
        // The other option, one OK away, asked for only once it is shown (row 436); the same dictation (rows 423, 611).
        assertTrue(content.contains("LaunchedEffect(page, contextId) { if (page == 1 && contextId != null) onNeedAlternate() }"))
        assertTrue(content.contains("settleMs = MUSIC_REQUEST_DICTATION_SETTLE_MS,"))
        // Nothing the panel had was lost.
        for (part in listOf(
            "voice.launch()", "onClick = onCancel", "onDismissLast()", "onRemoveSong(song.id)", "onSave()", "onSaveAlternate()",
            "contextForAlternate()", "MusicRequestHistory.clear()", "MusicRequestHistory.remove(text)",
            "R.string.music_request_working_count", "R.string.music_request_empty", "R.string.tv_request_tab_playing",
            "R.string.tv_request_tab_other",
            "R.string.music_request_relaxed_familiar", "R.string.music_request_relaxed_discover", "R.string.music_request_show_all",
            "R.string.music_request_show_less", "R.string.music_request_edit_hint", "R.string.music_request_filling",
            "R.string.music_request_saved", "R.string.music_request_save", "R.string.music_request_other_option_more",
            "R.string.music_request_play_option", "R.string.music_request_other_option_empty", "R.string.music_request_other_option_loading",
            "R.string.music_request_recent_label", "R.string.music_request_remove_entry", "R.string.music_request_remove_from_save",
        )) {
            assertTrue(part, content.contains(part))
        }
        // Row 2291 (owner 2026-12-26, design «Escenario»): the artist's photo behind, the controls on the left, the songs in a panel
        // on the right and the ideas under both; the player one OK away, as on the phone. The answer's page is not a lazy list, so
        // the microphone is always there to take the remote back.
        for (part in listOf("TvStagePhoto(", "TvStageTitle(", "TvStagePanel(", "TvStageIdeaCard(", "TvStagePlayerButton(onClick = onOpenPlayer", "R.string.music_request_open_player", ".verticalScroll(pageScroll)", "LocalBringIntoViewSpec provides TvStageStill")) {
            assertTrue(part, content.contains(part))
        }
        assertTrue(page.contains("onDismiss()\n                    PlayerOpenRequest.request()"))
        // No phone piece on the TV page.
        for (part in listOf("AuraGlassSlab", "AuraChip(", "AuraGlassSegmented(", "HorizontalPager(", "ModalBottomSheet", "OutlinedTextField(", "AuraRequestSongRow(", "TvMenuPanel(")) {
            assertFalse(part, tv.contains(part))
        }
        // What was typed is never a list key: a request for exactly «title» shared its header's and crashed the page.
        assertTrue(content.contains("item(key = \"tv_request_recent_title\")") && content.contains("item(key = \"tv_request_recent\")"))
        assertFalse(content.contains("tv_request_recent_\$") || content.contains("items(recentPrompts"))
    }
}

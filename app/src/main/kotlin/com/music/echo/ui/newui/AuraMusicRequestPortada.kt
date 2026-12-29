/*
 * Row 1294 (owner 2026-12-14, «Pedir música» «Opción 1 · Portada y negro a pantalla completa»): with Inicio B on a phone the
 * request opens as a whole page in Inicio B's language instead of the glass sheet — the deep ground of the song playing
 * ([auraGroundFill], its tone easing into black further down), the 40 sp title, the field as a glass bar
 * ([auraTopControlGlass]) with Inicio's scalloped ▶ ([AuraHomePlayShape]) as «Empezar», «Todo / Conocido / Descubrir» as
 * Inicio's solid pills ([AuraHomeMoodChip]), the suggestions as cards and «Pedir de nuevo» as rows on the ground. The result is
 * a portada: ONE cover, the first song's, dissolving into the ground (row 1236: no 2×2 grid that Aura builds), with the same
 * actions as the sheet's card. The same state, view model calls, logs and rules as [AuraMusicRequestCard]'s sheet; nothing
 * moves by itself while music plays (rule 7): the spinners only while it searches or the list is being completed, as before.
 */
package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import iad1tya.echo.music.ui.component.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AiProviderKey
import iad1tya.echo.music.constants.OpenRouterApiKey
import iad1tya.echo.music.constants.OpenRouterBaseUrlKey
import iad1tya.echo.music.constants.OpenRouterModelKey
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playlistimport.MusicRequestFocus
import iad1tya.echo.music.playlistimport.MusicRequestHistory
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlternateOption
import iad1tya.echo.music.viewmodels.LastMusicRequest
import iad1tya.echo.music.viewmodels.MusicRequestUiState

/** Row 1294: the page's fixed id in the full-screen host (row 1225's stories hold 1). */
internal const val AURA_MUSIC_REQUEST_PAGE_PORTAL = 2L

/**
 * Row 1294: «Pedir música» as a whole page (phone, Inicio B). Composed in the activity's own window by MainActivity's
 * full-screen outlet ([rememberAuraFullScreenPortal]), over the page, the mini player and the bars; back ([BackHandler]) and the ‹
 * close it. Its body is the sheet's ([AuraMusicRequestCard]'s `AuraMusicRequestSheetBody`): the same preferences and defaults,
 * the same send rule, the same dictation, the same history and suggestions.
 */
@Composable
internal fun AuraMusicRequestPortadaPage(
    state: MusicRequestUiState,
    last: LastMusicRequest?,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismissLast: () -> Unit,
    onCancel: () -> Unit,
    onNeedAlternate: () -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
    onDismiss: () -> Unit,
    onRequest: (
        prompt: String, provider: String, apiKey: String, baseUrl: String, model: String, focus: MusicRequestFocus,
    ) -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val provider by rememberPreference(AiProviderKey, "OpenRouter")
    val apiKey by rememberPreference(OpenRouterApiKey, "")
    val baseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://openrouter.ai/api/v1/chat/completions")
    val model by rememberPreference(OpenRouterModelKey, "google/gemini-2.5-flash-lite")

    var prompt by rememberSaveable { mutableStateOf("") }
    // Owner 2026-12-18: what the keyboard last left (text, cursor, the word being composed). Text set by the app (a picked
    // suggestion, the voice, an idea) does not match it, so the cursor goes after that text — where the context is typed.
    var promptTyped by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val promptValue = promptTyped.takeIf { it.text == prompt }
        ?: androidx.compose.ui.text.input.TextFieldValue(prompt, androidx.compose.ui.text.TextRange(prompt.length))
    // The text up to the last picked name: the context typed after it is not searched as a name ([MusicRequestTypeAhead]).
    var typeAheadPicked by rememberSaveable { mutableStateOf("") }
    // Row 2224: the artist of that pick, whose songs may follow (null after a song or an idea).
    var typeAheadArtist by rememberSaveable { mutableStateOf<String?>(null) }
    var mode by rememberSaveable { mutableStateOf(last?.chip ?: MusicRequestFocus.All) }
    val working = state is MusicRequestUiState.Working
    // A filter changed while it searches is asked once the search ends (the sheet's rule).
    var refocusAfter by remember { mutableStateOf(false) }
    LaunchedEffect(working) {
        if (!working && refocusAfter) {
            refocusAfter = false
            // Only over a list that arrived: «Cancelar» (Idle) asks nothing, and a request that found nothing is not sent twice;
            // then the chip goes back to the filter of the list on screen.
            if (state !is MusicRequestUiState.Ready) {
                if (!musicRequestChipFixed(last, false, prompt)) mode = last?.chip ?: mode
                return@LaunchedEffect
            }
            musicRequestRefocus(last, false, mode, prompt)?.let { typed -> onRequest(typed, provider, apiKey, baseUrl, model, mode) }
        }
    }
    val focus = remember { FocusRequester() }
    // The keyboard ready on opening, as the sheet; down again once a result shows.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(last?.contextId) { if (last != null) focusManager.clearFocus() }
    var fieldFocused by remember { mutableStateOf(false) }
    // A request sent: its text is no longer being typed, so no suggestion comes back for it with the result.
    LaunchedEffect(working) { if (working) promptTyped = androidx.compose.ui.text.input.TextFieldValue("") }

    val send: (String) -> Unit = { text ->
        if (text.isNotBlank() && !working) {
            onRequest(text.trim(), provider, apiKey, baseUrl, model, mode)
        }
    }
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken -> prompt = spoken },
        settleMs = MUSIC_REQUEST_DICTATION_SETTLE_MS,
        written = iad1tya.echo.music.playlistimport.MusicRequestNamed::heard,
        onResult = { spoken ->
            prompt = spoken
            send(spoken)
        },
    )
    val recentPrompts by MusicRequestHistory.prompts.collectAsState()
    // Row 2225: each request's covers, and the one just removed while «Deshacer» shows.
    val recentCovers by MusicRequestHistory.covers.collectAsState()
    var historyRemoved by remember { mutableStateOf<MusicRequestHistory.Entry?>(null) }
    val historyContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MusicRequestHistory.attach(historyContext) } }
    // What plays when the page opens: «Algo parecido a …» and its card's cover (read once, as the sheet's suggestions).
    val playerConnection = LocalPlayerConnection.current
    val playing = remember { playerConnection?.mediaMetadata?.value }
    val currentArtist = remember { playing?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() } }
    val suggestions = remember(currentArtist) { musicRequestSuggestions(currentArtist) }
    val ideaContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val ideaArt by androidx.compose.runtime.produceState(emptyMap<Int, String>(), suggestions) {
        value = MusicRequestIdeaArt.covers(
            ideaContext,
            suggestions.filter { it.arg == null }.map { it.res to ideaContext.getString(it.res) },
        )
    }

    val scroll = rememberScrollState()
    // A search that starts or a result that arrives is at the top of the page: back up to it if the page was scrolled down.
    LaunchedEffect(working, last?.contextId) {
        if ((working || last != null) && scroll.value > 0) scroll.animateScrollTo(0)
    }
    // With a result on screen the field waits at the foot of the page (the mock's), and the result takes the top.
    val docked = last != null && !working

    val field: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Only for what is typed: the field in use, the text the keyboard left (not an idea, the voice or a pick).
            val typeAheadActive = !(working || !fieldFocused || promptTyped.text != prompt || !promptValue.selection.collapsed || promptValue.selection.end != prompt.length)
            val typeAheadPickedEnd = if (typeAheadPicked.isNotEmpty() && prompt.startsWith(typeAheadPicked)) typeAheadPicked.length else 0
            val typeAheadCandidates = if (!typeAheadActive) {
                emptyList()
            } else {
                iad1tya.echo.music.playlistimport.MusicRequestTypeAhead.candidates(prompt, typeAheadPickedEnd)
            }
            val typeAhead: @Composable () -> Unit = {
                AuraMusicRequestTypeAhead(
                    candidates = typeAheadCandidates,
                    onPick = { fragment, name ->
                        val text = iad1tya.echo.music.playlistimport.MusicRequestTypeAhead.insert(prompt, fragment, name)
                        prompt = text
                        typeAheadPicked = text
                    },
                    text = prompt,
                    pickedEnd = typeAheadPickedEnd,
                    pickedArtist = typeAheadArtist.takeIf { typeAheadPickedEnd > 0 },
                    active = typeAheadActive,
                    onPickArtist = { typeAheadArtist = it },
                    onReplace = { text ->
                        prompt = text
                        typeAheadPicked = text
                    },
                )
            }
            if (docked) typeAhead()
            AuraRequestPortadaField(
                prompt = prompt,
                value = promptValue,
                onPrompt = { value ->
                    prompt = value.text
                    promptTyped = value
                },
                working = working,
                focus = focus,
                listening = voice.active,
                onVoice = { ActionLog.tap(ActionId.REQ_VOICE); voice.launch() },
                onSend = { send(prompt) },
                onFocusChange = { fieldFocused = it },
            )
            if (!docked) typeAhead()
            // «No encontré nada para eso…» under the field.
            if (state is MusicRequestUiState.Empty) {
                Text(
                    text = stringResource(R.string.music_request_empty),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }

    // Row 2223: the page's own layer, sampled by the floating «Ver en el reproductor» (a sibling of it, row 289).
    val pageBackdrop = iad1tya.echo.music.ui.component.backdrop.backdrops.rememberLayerBackdrop()
    var dockedHeight by remember { mutableStateOf(0) }
    val nowPlaying = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value
    // Not while typing: the field and its suggestions take that place.
    val openPlayerShown = docked && !fieldFocused && nowPlaying != null
    val pillLiquid = auraRequestPillLiquid()
    Box(
        Modifier
            .fillMaxSize()
            // Row 1225's rule for a page in the activity's window: a touch where the page has no control stays with it, never
            // with the mini player or the bar under it. It only watches (nothing consumed).
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
            .auraGroundFill(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // Only while the pill shows its liquid glass: no recording otherwise.
                .then(if (openPlayerShown && pillLiquid) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                .imePadding(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll),
            ) {
                when {
                    working -> AuraRequestPortadaHead(
                        kicker = stringResource(R.string.music_request_working),
                        // What was asked; reopened during a search (closing does not cancel it) the field is empty: the invitation.
                        title = prompt.ifBlank { stringResource(R.string.music_request_card_subtitle) },
                    ) {
                        val search = state as? MusicRequestUiState.Working
                        // «7 de 12 listas» and how far it is, only once the total is known (a «0 de 0» is worse than nothing).
                        if (search != null && search.total > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(top = 18.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.music_request_working_count, search.done, search.total),
                                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                                    color = AuraPalette.OnGround,
                                    maxLines = 1,
                                    overflow = AuraDefaultOverflow,
                                )
                                LinearProgressIndicator(
                                    progress = { (search.done.toFloat() / search.total).coerceIn(0f, 1f) },
                                    color = AuraPalette.Teal,
                                    trackColor = AuraPalette.TrackEmpty,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.dp)
                                        .clip(AuraShapes.Pill),
                                )
                            }
                        }
                        // Cancelar: gives back the music paused when asking (row 471).
                        Text(
                            text = stringResource(R.string.cancel),
                            style = AuraType.Chip.copy(fontWeight = FontWeight.SemiBold),
                            color = AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier
                                .padding(top = 16.dp)
                                .heightIn(min = AuraSpacing.MinTouchTarget)
                                .auraTopControlGlass(AuraShapes.Pill)
                                .auraClickableInternal(onClick = onCancel)
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                        )
                    }
                    last != null -> AuraRequestPortadaResult(
                        last = last,
                        onSave = onSave,
                        onRemoveSong = onRemoveSong,
                        onDismiss = onDismissLast,
                        onOpenPlayer = {
                            onDismiss()
                            PlayerOpenRequest.request()
                        },
                        onNeedAlternate = onNeedAlternate,
                        onSaveAlternate = onSaveAlternate,
                        contextForAlternate = contextForAlternate,
                    )
                    else -> AuraRequestPortadaHead(
                        kicker = stringResource(R.string.music_request_label),
                        title = stringResource(R.string.music_request_card_subtitle),
                    )
                }

                if (!docked) Box(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) { field() }

                // «Todo / Conocido / Descubrir» as Inicio B's solid pills (the chosen one in the accent).
                val focusOptions = listOf(
                    MusicRequestFocus.All to R.string.music_request_focus_all,
                    MusicRequestFocus.Familiar to R.string.music_request_focus_familiar,
                    MusicRequestFocus.Discover to R.string.music_request_focus_discover,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .padding(horizontal = AURA_BITCHORD_GUTTER)
                        .selectableGroup(),
                ) {
                    focusOptions.forEach { (option, label) ->
                        AuraHomeMoodChip(text = stringResource(label), selected = mode == option, onClick = {
                            if (!musicRequestChipFixed(last, working, prompt)) mode = option
                            refocusAfter = true
                            musicRequestRefocus(last, working, option, prompt)?.let { typed -> onRequest(typed, provider, apiKey, baseUrl, model, option) }
                        }, solid = true)
                    }
                }
                // Owner 2026-12-22: under a result, one tap adjusts it («Más movida», «Más de …») without stopping the song playing.
                if (last != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = AURA_BITCHORD_GUTTER),
                    ) {
                        musicRequestRefinements(currentArtist, last).forEach { refinement ->
                            val text = refinement.arg?.let { stringResource(refinement.res, it) } ?: stringResource(refinement.res)
                            AuraHomeMoodChip(text = text, selected = false, onClick = {
                                ActionLog.tap(ActionId.REQ_SUGGESTION)
                                send(text)
                            }, solid = true)
                        }
                    }
                }

                // The suggestions: the two personal ones first, then six at random (musicRequestSuggestions); one already in
                // «Pedir de nuevo» is not shown twice.
                val ideas: @Composable () -> Unit = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = AURA_BITCHORD_GUTTER),
                    ) {
                        suggestions.forEach { suggestion ->
                            val text = if (suggestion.arg != null) {
                                stringResource(suggestion.res, suggestion.arg)
                            } else {
                                stringResource(suggestion.res)
                            }
                            if (recentPrompts.none { it.equals(text, ignoreCase = true) }) {
                                AuraRequestIdeaCard(
                                    text = text,
                                    // «Algo parecido a …» carries the cover of the song it names; the others their own colour.
                                    cover = if (suggestion.arg != null) playing else null,
                                    artUrl = if (suggestion.arg == null) ideaArt[suggestion.res] else null,
                                    onClick = {
                                        ActionLog.tap(ActionId.REQ_SUGGESTION)
                                        // While it searches the title is what was asked: a tap then asks nothing and changes nothing.
                                        if (!working) prompt = text
                                        send(text)
                                    },
                                )
                            }
                        }
                    }
                }

                // «Pedir de nuevo»: a card per finished request with the covers of what played (row 2225), sliding sideways as
                // they add up — a tap asks it again, its ✕ removes only it («Deshacer» brings it back).
                val history: @Composable () -> Unit = {
                    if (recentPrompts.isNotEmpty() || historyRemoved != null) Column {
                        Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = stringResource(R.string.music_request_recent_label),
                                    style = auraPortadaSectionTitle(),
                                    color = AuraPalette.OnGround,
                                    maxLines = 1,
                                    overflow = AuraDefaultOverflow,
                                    modifier = Modifier
                                        .weight(1f)
                                        .semantics { heading() },
                                )
                                Text(
                                    text = stringResource(R.string.music_request_clear_history),
                                    style = AuraType.Chip.copy(fontWeight = FontWeight.SemiBold),
                                    color = AuraPalette.Teal,
                                    maxLines = 1,
                                    overflow = AuraDefaultOverflow,
                                    modifier = Modifier
                                        .heightIn(min = AuraSpacing.MinTouchTarget)
                                        .clip(AuraShapes.Pill)
                                        .auraClickableInternal(
                                            onClick = { ActionLog.tap(ActionId.REQ_HISTORY_CLEAR); historyRemoved = null; MusicRequestHistory.clear() },
                                            contentDescription = stringResource(R.string.music_request_clear_history),
                                        )
                                        .padding(horizontal = 10.dp, vertical = 14.dp),
                                )
                            }
                        }
                        // Lazy: up to 30 cards, only those on screen load their covers.
                        androidx.compose.foundation.lazy.LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            items(recentPrompts, key = { it.trim().lowercase() }) { text ->
                                AuraRequestHistoryCard(
                                    text = text,
                                    covers = recentCovers[text.trim().lowercase()].orEmpty(),
                                    onClick = {
                                        ActionLog.tap(ActionId.REQ_HISTORY)
                                        if (!working) prompt = text
                                        send(text)
                                    },
                                    onRemove = {
                                        ActionLog.tap(ActionId.REQ_HISTORY_REMOVE)
                                        historyRemoved = MusicRequestHistory.entry(text)
                                        MusicRequestHistory.remove(text)
                                    },
                                )
                            }
                        }
                        historyRemoved?.let { entry ->
                            AuraRequestHistoryUndo(
                                entry = entry,
                                onGone = { if (historyRemoved == entry) historyRemoved = null },
                                modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 12.dp),
                            )
                        }
                    }
                }

                // Row 1294 (approved text): under a result, going down, «las píldoras, el historial y las ideas»; on the opening
                // screen, as the mockup, the ideas first and the history under them.
                if (docked) {
                    history()
                    ideas()
                } else {
                    ideas()
                    history()
                }

                // The navigation bar's room goes under the docked field when there is one, never twice.
                Spacer(if (docked) Modifier.height(8.dp) else Modifier.navigationBarsPadding().height(8.dp))
                // Row 2223: room for the floating pill, so the last cards can be scrolled clear of it.
                if (openPlayerShown) Spacer(Modifier.height(AuraSpacing.MinTouchTarget + 8.dp))
            }
            if (docked) {
                Box(
                    Modifier
                        .onSizeChanged { dockedHeight = it.height }
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) { field() }
            }
        }
        // Row 2223 (owner 2026-12-24): with the request's music playing, the page hides the mini player; this says where the player is.
        if (openPlayerShown) {
            AuraMusicRequestOpenPlayerPill(
                backdrop = pageBackdrop,
                onClick = {
                    onDismiss()
                    PlayerOpenRequest.request()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(LocalDensity.current) { dockedHeight.toDp() } + 4.dp),
            )
        }
        // ‹ floats over the page (the glass of what floats), where Inicio B's detail pages keep it.
        AuraDetailBackButton(
            onClick = onDismiss,
            glass = true,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 10.dp, top = 6.dp),
        )
    }
}

/** The page's head: the sparkle and its line in capitals, then the 40 sp title (Inicio B's) and what goes under it. */
@Composable
private fun AuraRequestPortadaHead(
    kicker: String,
    title: String,
    under: @Composable () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = AURA_BITCHORD_GUTTER + 4.dp, end = AURA_BITCHORD_GUTTER + 4.dp, top = 68.dp),
    ) {
        AuraRequestPortadaKicker(kicker)
        Spacer(Modifier.height(12.dp))
        AuraRequestPortadaTitle(title, lines = 3)
        under()
    }
}

/** The sparkle and [text] in capitals (Novedades «A · Portada y negro»'s kicker). */
@Composable
private fun AuraRequestPortadaKicker(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(R.drawable.auto_awesome),
            contentDescription = null,
            tint = AuraPalette.Teal,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text.uppercase(),
            style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
            color = AuraPalette.OnGround.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** Inicio B's big title: 40 sp, smaller only when it does not fit in [maxLines]. */
@Composable
private fun AuraRequestPortadaTitle(text: String, lines: Int) {
    Text(
        text = text,
        style = AuraType.ScreenTitle.copy(
            fontSize = 40.sp,
            lineHeight = 1.05.em,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.035).em,
        ),
        color = AuraPalette.OnGround,
        maxLines = lines,
        overflow = AuraDefaultOverflow,
        autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 40.sp),
        modifier = Modifier.semantics { heading() },
    )
}

/**
 * The field as a glass bar ([auraTopControlGlass], the glass of what floats): the text, the microphone and «Empezar» on Inicio B's
 * scalloped ▶ — dimmed and off with no text, the spinner instead of the ▶ while it searches (row 412).
 */
@Composable
private fun AuraRequestPortadaField(
    prompt: String,
    value: androidx.compose.ui.text.input.TextFieldValue,
    onPrompt: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    working: Boolean,
    focus: FocusRequester,
    listening: Boolean,
    onVoice: () -> Unit,
    onSend: () -> Unit,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val canSend = prompt.isNotBlank() && !working
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .auraTopControlGlass(RoundedCornerShape(34.dp))
            .padding(start = 6.dp, end = 8.dp),
    ) {
        TextField(
            value = value,
            onValueChange = onPrompt,
            enabled = !working,
            singleLine = false,
            maxLines = 3,
            placeholder = {
                Text(
                    text = stringResource(R.string.music_request_hint),
                    color = AuraPalette.OnGroundFaint,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { ActionLog.tap(ActionId.REQ_SEND_KEY); onSend() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = AuraPalette.OnGround,
                unfocusedTextColor = AuraPalette.OnGround,
                disabledTextColor = AuraPalette.OnGround,
            ),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .onFocusChanged { onFocusChange(it.isFocused) },
        )
        AuraIconButton(
            icon = AuraIcons.Mic,
            contentDescription = stringResource(R.string.voice_search),
            onClick = onVoice,
            size = 22.dp,
            tint = if (listening) AuraPalette.Teal else AuraPalette.OnGround.copy(alpha = 0.85f),
        )
        val sendLabel = stringResource(R.string.music_request_send)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .alpha(if (canSend || working) 1f else AURA_HOME_PLAY_WAITING_ALPHA)
                .clip(AuraHomePlayShape)
                .background(AuraPalette.Teal)
                .auraClickableInternal(
                    onClick = { ActionLog.tap(ActionId.REQ_SEND); onSend() },
                    enabled = canSend,
                    contentDescription = sendLabel,
                )
                .auraButtonName(sendLabel),
        ) {
            if (working) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = AuraPalette.OnAccent)
            } else {
                AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 24.dp, tint = AuraPalette.OnAccent)
            }
        }
    }
}

/** A suggestion as a card: the cover of the song it names, or its own colour; the words at its foot over a dark fade. */
@Composable
private fun AuraRequestIdeaCard(text: String, cover: MediaMetadata?, artUrl: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val ground = remember(text) { AuraPalette.coverPlaceholder(text) }
    Box(
        modifier = Modifier
            .size(width = AURA_REQUEST_IDEA_WIDTH, height = AURA_REQUEST_IDEA_HEIGHT)
            .clip(shape)
            .background(ground)
            .auraClickableInternal(onClick = onClick, contentDescription = text),
    ) {
        if (cover != null) {
            AuraCover(
                thumbnailUrl = cover.thumbnailUrl,
                size = AURA_REQUEST_IDEA_WIDTH,
                seed = cover.id,
                shape = RectangleShape,
                ratio = AURA_REQUEST_IDEA_WIDTH / AURA_REQUEST_IDEA_HEIGHT,
                decodeTo = 256,
            )
        } else if (artUrl != null) {
            AuraCover(
                thumbnailUrl = artUrl,
                size = AURA_REQUEST_IDEA_WIDTH,
                seed = artUrl,
                shape = RectangleShape,
                ratio = AURA_REQUEST_IDEA_WIDTH / AURA_REQUEST_IDEA_HEIGHT,
                decodeTo = 512,
                listArt = true,
            )
        }
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))),
        )
        Text(
            text = text,
            style = AuraType.RowTitle.copy(fontSize = 16.sp, lineHeight = 19.sp, fontWeight = FontWeight.ExtraBold),
            color = Color.White,
            maxLines = 4,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp),
        )
    }
}

/** Row 2225: a finished request as a card — its covers (a tap asks it again), its ✕ (removes only it) and its words under them. */
@Composable
private fun AuraRequestHistoryCard(text: String, covers: List<String>, onClick: () -> Unit, onRemove: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(AURA_REQUEST_IDEA_WIDTH)) {
        Box(
            modifier = Modifier
                .size(AURA_REQUEST_IDEA_WIDTH)
                .clip(shape)
                .auraClickableInternal(onClick = onClick, contentDescription = text),
        ) {
            AuraRequestHistoryCovers(text = text, covers = covers, size = AURA_REQUEST_IDEA_WIDTH)
            val removeLabel = stringResource(R.string.music_request_remove_entry)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(AuraSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .auraClickableInternal(onClick = onRemove, contentDescription = removeLabel)
                    .auraButtonName(removeLabel),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            text = text,
            style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, top = 8.dp),
        )
    }
}

/**
 * The result as a portada: the same two pages as the sheet's card (row 436: this list / another option, searched only when it
 * is reached), «Pequeña / Grande» for both (row 448, its change animates), the page dots and «Desliza para ver otra opción».
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraRequestPortadaResult(
    last: LastMusicRequest,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenPlayer: () -> Unit,
    onNeedAlternate: () -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    LaunchedEffect(pagerState.currentPage, last.contextId) {
        if (pagerState.currentPage == 1) onNeedAlternate()
    }
    var big by rememberSaveable { mutableStateOf(false) }
    val sizes: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.selectableGroup()) {
            AuraHomeMoodChip(
                text = stringResource(R.string.music_request_size_small),
                selected = !big,
                onClick = { ActionLog.tap(ActionId.REQ_SIZE); big = false },
                solid = true,
            )
            AuraHomeMoodChip(
                text = stringResource(R.string.music_request_size_big),
                selected = big,
                onClick = { ActionLog.tap(ActionId.REQ_SIZE); big = true },
                solid = true,
            )
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.animateContentSize(animationSpec = AuraMusicRequestCardSpring),
    ) {
        HorizontalPager(
            state = pagerState,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            if (page == 0) {
                AuraRequestPortadaOptionOne(last = last, big = big, sizes = sizes, onSave = onSave, onRemoveSong = onRemoveSong, onDismiss = onDismiss, onOpenPlayer = onOpenPlayer)
            } else {
                AuraRequestPortadaOptionTwo(last = last, big = big, sizes = sizes, onSave = onSaveAlternate, contextForAlternate = contextForAlternate)
            }
        }
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            repeat(2) { index ->
                val selected = pagerState.currentPage == index
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (selected) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (selected) AuraPalette.Teal else AuraPalette.OnGroundFaint),
                )
            }
        }
        if (pagerState.currentPage == 0) {
            Text(
                text = stringResource(R.string.music_request_swipe_hint),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The top of an option: ONE cover, the first song's, from the screen's top edge, dissolving into the ground (row 1236: one cover,
 * never a 2×2 grid Aura builds; Novedades «A · Portada y negro»'s featured cover), with [overlay] over it and [content] — the
 * kicker, the title and the rest — starting over its lower part.
 */
@Composable
private fun AuraRequestPortadaCover(
    song: MediaMetadata?,
    /** Owner 2026-12-18: a tap on the playing list's cover opens the player. */
    onCoverClick: (() -> Unit)? = null,
    overlay: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val lean = rememberLeanMode()
    Box(Modifier.fillMaxWidth()) {
        if (song != null) {
            AuraStableCoverImage(
                url = song.thumbnailUrl,
                contentScale = ContentScale.Crop,
                decodeTo = if (lean || iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.constants.DataSaverEnabledKey, false).value) 512 else 1200,
                seed = song.id,
                fallbackUrl = youtubeCoverOrFallback(song.id, null),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(if (AuraPalette.FlatGround) Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE) else Modifier),
            )
            // Darker under the status bar so its icons read over any cover; on the old ground the black rising under the text too.
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(if (onCoverClick != null) Modifier.auraClickableInternal(onClick = onCoverClick, contentDescription = song.title) else Modifier)
                    .drawWithCache {
                        val ground = AuraPalette.GroundDrawn
                        val fade = if (AuraPalette.FlatGround) {
                            Brush.verticalGradient(0f to ground.copy(alpha = 0.45f), 0.26f to Color.Transparent)
                        } else {
                            Brush.verticalGradient(
                                0f to ground.copy(alpha = 0.45f),
                                0.26f to Color.Transparent,
                                0.4f to Color.Transparent,
                                0.72f to ground.copy(alpha = 0.7f),
                                1f to ground,
                            )
                        }
                        onDrawBehind { drawRect(fade) }
                    },
            )
        }
        Column(Modifier.fillMaxWidth()) {
            if (song != null) {
                Spacer(Modifier.fillMaxWidth().aspectRatio(1f / AURA_REQUEST_COVER_TEXT_AT))
            } else {
                Spacer(Modifier.statusBarsPadding().height(68.dp))
            }
            Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER + 4.dp)) { content() }
        }
        overlay()
    }
}

/** This list: its portada, the filter note, «Guardar como lista» / «Completando la lista…» / «Guardada…», and its songs. */
@Composable
private fun AuraRequestPortadaOptionOne(
    last: LastMusicRequest,
    big: Boolean,
    sizes: @Composable () -> Unit,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    AuraRequestPortadaCover(
        song = last.songs.firstOrNull(),
        onCoverClick = onOpenPlayer,
        overlay = {
            // ✕ — closes this result (the sheet card's ✕), in the glass circle of what floats, across from ‹.
            val closeLabel = stringResource(R.string.close)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(end = 10.dp, top = 6.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(AuraSpacing.MinTouchTarget)
                        .clip(CircleShape)
                        .auraClickableInternal(
                            onClick = { ActionLog.tap(ActionId.REQ_DISMISS); onDismiss() },
                            contentDescription = closeLabel,
                        )
                        .auraButtonName(closeLabel),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(AuraTopControlSize)
                            .auraTopControlGlass(CircleShape),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.close),
                            contentDescription = null,
                            tint = AuraPalette.OnGround,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AuraRequestPortadaKicker(stringResource(R.string.music_request_label))
            AuraRequestPortadaTitle(stringResource(R.string.music_request_playing_title, last.title), lines = 2)
            Text(
                text = pluralStringResource(R.plurals.n_song, last.songs.size, last.songs.size),
                style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                color = AuraPalette.OnGround.copy(alpha = 0.8f),
            )
            musicRequestUnderstoodLine(last.understood)?.let { line ->
                Text(text = line, style = AuraType.MiniArtist, color = AuraPalette.OnGround.copy(alpha = 0.6f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            // The filter could not be met in full: said, instead of mixing in silence what does not fit.
            if (last.focusRelaxed && last.focus != MusicRequestFocus.All) {
                Text(
                    text = stringResource(
                        if (last.focus == MusicRequestFocus.Familiar) R.string.music_request_relaxed_familiar
                        else R.string.music_request_relaxed_discover,
                    ),
                    style = AuraType.MiniArtist,
                    color = AuraPalette.Teal,
                )
            }
            AuraRequestPortadaActions {
                when {
                    last.saved -> AuraRequestPortadaNote(stringResource(R.string.music_request_saved), AuraPalette.Teal)
                    last.fillRunning -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(min = AuraSpacing.MinTouchTarget),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
                        Text(
                            text = stringResource(R.string.music_request_filling),
                            style = AuraType.MiniArtist,
                            color = AuraPalette.OnGroundMuted,
                        )
                    }
                    else -> {
                        val saveLabel = stringResource(R.string.music_request_save)
                        NovedadesPortadaButton(
                            icon = AuraIcons.Plus,
                            label = saveLabel,
                            description = saveLabel,
                            primary = true,
                            onClick = { ActionLog.tap(ActionId.REQ_SAVE); onSave() },
                        )
                    }
                }
                sizes()
            }
            val shown = if (expanded) last.songs else last.songs.take(3)
            // Opened, the list has its own maximum height and scrolls inside it (row 412).
            Column(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .then(if (expanded) Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()) else Modifier),
            ) {
                shown.forEachIndexed { index, song ->
                    AuraDivider()
                    AuraMusicRequestSongRow(
                        song = song,
                        big = big,
                        reason = last.reasons[song.id],
                        onClick = {
                            ActionLog.tap(ActionId.REQ_SONG)
                            playerConnection?.playQueue(
                                ListQueue(
                                    title = last.title,
                                    items = last.songs.map { it.toMediaItem() },
                                    startIndex = index,
                                    contextId = last.contextId,
                                ),
                            )
                        },
                        trailing = if (expanded && !last.saved) {
                            {
                                val removeLabel = stringResource(R.string.music_request_remove_from_save)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(AuraSpacing.MinTouchTarget)
                                        .clip(CircleShape)
                                        .auraClickableInternal(
                                            onClick = { ActionLog.tap(ActionId.REQ_SONG_REMOVE); onRemoveSong(song.id) },
                                            contentDescription = removeLabel,
                                        )
                                        .auraButtonName(removeLabel),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.close),
                                        contentDescription = null,
                                        tint = AuraPalette.OnGroundFaint,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            if (last.songs.size > 3) {
                AuraDivider()
                Text(
                    text = if (expanded) {
                        stringResource(R.string.music_request_show_less)
                    } else {
                        stringResource(R.string.music_request_show_all, last.songs.size)
                    },
                    style = AuraType.Chip.copy(fontWeight = FontWeight.SemiBold),
                    color = AuraPalette.Teal,
                    modifier = Modifier
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .clip(AuraShapes.Pill)
                        .auraClickableInternal(onClick = { ActionLog.tap(ActionId.REQ_EDIT); expanded = !expanded })
                        .padding(horizontal = 4.dp, vertical = 14.dp),
                )
            }
            if (expanded && !last.saved) {
                Text(
                    text = stringResource(R.string.music_request_edit_hint),
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundFaint,
                )
            }
        }
    }
}

/** The other option (row 436): its own portada, up to 8 songs, «+N más», «Escuchar esta opción» and «Guardar» / «Guardada». */
@Composable
private fun AuraRequestPortadaOptionTwo(
    last: LastMusicRequest,
    big: Boolean,
    sizes: @Composable () -> Unit,
    onSave: () -> Unit,
    contextForAlternate: () -> String?,
) {
    val playerConnection = LocalPlayerConnection.current
    when (val alt = last.alternate) {
        is AlternateOption.Ready -> AuraRequestPortadaCover(song = alt.songs.firstOrNull()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AuraRequestPortadaKicker(stringResource(R.string.music_request_label))
                AuraRequestPortadaTitle(stringResource(R.string.music_request_other_option_title, last.title), lines = 2)
                Text(
                    text = pluralStringResource(R.plurals.n_song, alt.songs.size, alt.songs.size),
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = AuraPalette.OnGround.copy(alpha = 0.8f),
                )
                AuraRequestPortadaActions {
                    val playLabel = stringResource(R.string.music_request_play_option)
                    NovedadesPortadaButton(
                        icon = AuraIcons.Play,
                        label = playLabel,
                        description = playLabel,
                        primary = true,
                        onClick = {
                            ActionLog.tap(ActionId.REQ_ALT_PLAY)
                            val contextId = contextForAlternate() ?: return@NovedadesPortadaButton
                            playerConnection?.playQueue(
                                ListQueue(
                                    title = last.title,
                                    items = alt.songs.map { it.toMediaItem() },
                                    contextId = contextId,
                                ),
                            )
                        },
                    )
                    if (alt.saved) {
                        AuraRequestPortadaNote(stringResource(R.string.music_request_saved), AuraPalette.Teal)
                    } else {
                        val saveLabel = stringResource(R.string.music_request_save)
                        NovedadesPortadaButton(
                            icon = AuraIcons.Plus,
                            label = saveLabel,
                            description = saveLabel,
                            primary = false,
                            onClick = { ActionLog.tap(ActionId.REQ_ALT_SAVE); onSave() },
                        )
                    }
                    sizes()
                }
                Column(Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    alt.songs.take(8).forEachIndexed { index, song ->
                        AuraDivider()
                        AuraMusicRequestSongRow(
                            song = song,
                            big = big,
                            reason = last.reasons[song.id],
                            onClick = {
                                ActionLog.tap(ActionId.REQ_ALT_SONG)
                                val contextId = contextForAlternate() ?: return@AuraMusicRequestSongRow
                                playerConnection?.playQueue(
                                    ListQueue(
                                        title = last.title,
                                        items = alt.songs.map { it.toMediaItem() },
                                        startIndex = index,
                                        contextId = contextId,
                                    ),
                                )
                            },
                        )
                    }
                }
                if (alt.songs.size > 8) {
                    AuraDivider()
                    Text(
                        text = stringResource(R.string.music_request_other_option_more, alt.songs.size - 8),
                        style = AuraType.MiniArtist,
                        color = AuraPalette.OnGroundFaint,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
            }
        }
        AlternateOption.Empty -> AuraRequestPortadaCover(song = null) {
            AuraRequestPortadaNote(stringResource(R.string.music_request_other_option_empty), AuraPalette.OnGroundMuted)
        }
        // NotAsked shows for an instant, until the pager's effect asks for it: the same look as loading.
        AlternateOption.Loading, AlternateOption.NotAsked -> AuraRequestPortadaCover(song = null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 18.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
                Text(
                    text = stringResource(R.string.music_request_other_option_loading),
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                )
            }
        }
    }
}

/** An option's buttons: they wrap to a second line instead of shrinking when they do not fit side by side. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuraRequestPortadaActions(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 10.dp),
    ) { content() }
}

/** A line of state where a button would be («Guardada en tu biblioteca», the other option's «no encontré»). */
@Composable
private fun AuraRequestPortadaNote(text: String, color: Color) {
    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.heightIn(min = AuraSpacing.MinTouchTarget)) {
        Text(text = text, style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

/** Row 1294: a suggestion card's size (the mock's 150 × 184). */
private val AURA_REQUEST_IDEA_WIDTH = 150.dp
private val AURA_REQUEST_IDEA_HEIGHT = 184.dp

/** Row 1294: where, down the cover, the option's text starts (the mock: 258 of the 412 dp cover, under the status bar's 40). */
private const val AURA_REQUEST_COVER_TEXT_AT = 0.6f

/** Owner 2026-12-18: «Pedir música»'s cover opens the full player. MainActivity owns the player sheet, so the open is a request it collects. */
internal object PlayerOpenRequest {
    private val _requests = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requests: kotlinx.coroutines.flow.SharedFlow<Unit> = _requests

    fun request() {
        _requests.tryEmit(Unit)
    }
}

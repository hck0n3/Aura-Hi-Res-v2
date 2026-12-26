package iad1tya.echo.music.ui.tv

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import iad1tya.echo.music.LocalDatabase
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
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.LocalInsideDialogWindow
import iad1tya.echo.music.ui.newui.LocalOverlayHazeState
import iad1tya.echo.music.ui.newui.MUSIC_REQUEST_DICTATION_SETTLE_MS
import iad1tya.echo.music.ui.newui.musicRequestSuggestions
import iad1tya.echo.music.ui.newui.rememberAuraVoiceSearch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlternateOption
import iad1tya.echo.music.viewmodels.LastMusicRequest
import iad1tya.echo.music.viewmodels.MusicRequestUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// T9 (owner 2026-12-06): «Modo TV: la de Pedir música en modo TV tiene que estar adecuada a la interfaz de TV». The TV's Inicio
// drew the phone's «Pedir música» card under its last shelf and opened the phone's sheet over it, with the TV keyboard up at
// once. Its entrance is now Inicio's quick tile and its sheet the TV menu panel ([TvMenuPanel]); what it does
// (`AuraMusicRequestCard`: the request, the pause while it searches, the music that comes in) is the phone's, untouched.
//
// T17 (owner 2026-12-06): «cuando uso el apartado de pedir música no me gusta como sale allá una esquina, no se adapta lo mejor
// al diseño de Spotify» + «puse algo aleatorio y la ventana que me salió no me salió en ese estilo». The panel at the right is
// now a full-screen TV page ([TvMusicRequestPage]) built from the TV's own pieces: what to ask on the left, what came back on
// the right. The request, the pause, the relay and «closing does not cancel» are still `AuraMusicRequestCard`'s.
// ──────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * «Pedir música» on the TV's Inicio (row 2263, owner 2026-12-24): the first poster card of the row, twice as wide, in its own
 * colours: the sparkle and the name, the line under it and, below, the field and the microphone it opens (drawn, not controls:
 * the card is one button). While it searches, the spinner. Focused: the white outline and the cards' pop.
 */
@Composable
internal fun TvMusicRequestTile(
    title: String,
    subtitle: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TvPosterShape
    Column(
        modifier = modifier
            .size(width = TvPosterRequestWidth, height = TvPosterSize)
            .tvFocusScale(focused, 1.04f)
            .clip(shape)
            .tvRequestAurora()
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = { ActionLog.tap(ActionId.TV_HOME_REQUEST); onClick() },
            )
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.auto_awesome),
                contentDescription = null,
                tint = TvColors.OnGround,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = title,
                style = TvType.Shelf.copy(fontSize = 20.sp),
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = subtitle,
            style = TvType.Body,
            color = TvColors.OnGround,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Color.Black.copy(alpha = 0.32f), TvShapes.Pill)
                .padding(start = 14.dp, end = 5.dp),
        ) {
            Text(
                text = stringResource(R.string.music_request_hint),
                style = TvType.CardSubtitle.copy(fontSize = 12.sp),
                color = TvColors.OnGround.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(24.dp).background(TvColors.OnGround, CircleShape),
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = TvColors.OnFocus)
                } else {
                    Icon(AuraIcons.Mic, contentDescription = null, tint = TvColors.OnFocus, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/**
 * On a read-only text field of a TV panel: OK on the remote (or Enter) — or a touch — makes it editable, which raises the
 * keyboard; reaching the field with the remote never does. The TV's Buscar field does the same (`TvSearchField`).
 */
internal fun Modifier.tvKeyboardOnOk(editing: Boolean, onEdit: () -> Unit): Modifier = this
    .onPreviewKeyEvent { event ->
        if (editing || !(event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter)) {
            return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyUp) onEdit()
        true
    }
    .pointerInput(editing) {
        if (!editing) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                onEdit()
            }
        }
    }

/**
 * T17: «Pedir música» on the TV, a full-screen page of the TV shell (it was the TV menu panel docked at the right, row 960).
 * Row 2264 (owner 2026-12-24: «la de pedir música sola es horrible», design A): one centred column instead of two. On top,
 * always there, the question, the field with the microphone and «Empezar» inside it (the TV keyboard opens only with OK on the
 * field, never by itself) and Todo / Conocido / Descubrir; under them, one TV list: the search in progress and «Cancelar», «No
 * encontré nada…», the songs that came back as TV track rows with their follow-ups, the other option one OK away (row 436) and
 * saving, then the ideas as poster cards and «Pedir de nuevo».
 *
 * A window of its own, as the panel was: Back closes it and the remote is back on Inicio's tile, the screen under it is never
 * reached, and the windows it opens (the dictation, the microphone permission) stay windows above it, drawn as the dialogs
 * opened from a TV menu ([LocalTvMenuSkin]: the flat grey card, no glass). Nothing in it runs per frame: the spinner only while
 * it searches, the cover sizes only while «Pequeña / Grande» changes.
 */
@Composable
internal fun TvMusicRequestPage(
    state: MusicRequestUiState,
    last: LastMusicRequest?,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismissLast: () -> Unit,
    onCancel: () -> Unit,
    onNeedAlternate: () -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
    onRequest: (
        prompt: String, provider: String, apiKey: String, baseUrl: String, model: String, focus: MusicRequestFocus,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // A window of its own gets the TV's native density back, and [TvScaled] would not scale it again (Inicio, which opens
        // the page, is already scaled): the design screen is set here, with TvScaled's own factor.
        val native = LocalDensity.current
        val scale = tvScreenScale()
        val density = remember(native, scale) { Density(native.density * scale, native.fontScale) }
        CompositionLocalProvider(
            LocalDensity provides density,
            LocalTvMenuSkin provides true,
            LocalInsideDialogWindow provides true,
            LocalOverlayHazeState provides null,
            LocalContentColor provides TvColors.OnGround,
        ) {
            TvMusicRequestContent(
                state = state,
                last = last,
                onSave = onSave,
                onRemoveSong = onRemoveSong,
                onDismissLast = onDismissLast,
                onCancel = onCancel,
                onNeedAlternate = onNeedAlternate,
                onSaveAlternate = onSaveAlternate,
                contextForAlternate = contextForAlternate,
                onRequest = onRequest,
            )
        }
    }
}

@Composable
private fun TvMusicRequestContent(
    state: MusicRequestUiState,
    last: LastMusicRequest?,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismissLast: () -> Unit,
    onCancel: () -> Unit,
    onNeedAlternate: () -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
    onRequest: (
        prompt: String, provider: String, apiKey: String, baseUrl: String, model: String, focus: MusicRequestFocus,
    ) -> Unit,
) {
    // The phone sheet's own settings and defaults (`AuraMusicRequestSheetBody`).
    val provider by rememberPreference(AiProviderKey, "OpenRouter")
    val apiKey by rememberPreference(OpenRouterApiKey, "")
    val baseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://openrouter.ai/api/v1/chat/completions")
    val model by rememberPreference(OpenRouterModelKey, "google/gemini-2.5-flash-lite")
    val playerConnection = LocalPlayerConnection.current

    var prompt by rememberSaveable { mutableStateOf("") }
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
                if (!iad1tya.echo.music.ui.newui.musicRequestChipFixed(last, false, prompt)) mode = last?.chip ?: mode
                return@LaunchedEffect
            }
            iad1tya.echo.music.ui.newui.musicRequestRefocus(last, false, mode, prompt)
                ?.let { typed -> onRequest(typed, provider, apiKey, baseUrl, model, mode) }
        }
    }
    val fieldFocus = remember { FocusRequester() }
    val micFocus = remember { FocusRequester() }

    // The keyboard waits for OK on the field (or a touch) and goes when the remote leaves it, as in the TV's Buscar. The field
    // turns off while it searches and a control that turns off cannot keep the remote: sending lands it on the microphone.
    var editing by remember { mutableStateOf(false) }
    val toMic: () -> Unit = {
        editing = false
        tvRequestFocus(micFocus)
    }
    // A control that goes away with the remote on it (a suggestion once asked, «Cancelar» when the search ends, «Guardar como
    // lista» once saved, a ✕) leaves nothing focused: the page hands the remote back to the microphone (row 960's rule).
    var pageFocused by remember { mutableStateOf(false) }
    var focusLost by remember { mutableIntStateOf(0) }
    // Compose tells the page «no focus» and then «focus» on every move between two of its controls: only a focus still missing a
    // frame later was lost. Without the wait each press of the remote went back up to the microphone.
    LaunchedEffect(focusLost) {
        if (focusLost == 0) return@LaunchedEffect
        withFrameNanos { }
        if (!pageFocused) toMic()
    }
    // The remote starts on the field (no keyboard until OK); on the microphone while a search is still running.
    LaunchedEffect(Unit) {
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (tvRequestFocus(if (working) micFocus else fieldFocus)) return@LaunchedEffect
            delay(50)
        }
    }

    val send: (String) -> Unit = { text ->
        if (text.isNotBlank() && !working) onRequest(text.trim(), provider, apiKey, baseUrl, model, mode)
    }
    // Same dictation as the phone: it waits for a real silence before asking (rows 423, 611).
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken -> prompt = spoken },
        settleMs = MUSIC_REQUEST_DICTATION_SETTLE_MS,
        onResult = { spoken ->
            prompt = spoken
            send(spoken)
        },
    )

    val allPrompts by MusicRequestHistory.prompts.collectAsState()
    // The latest ones only, however many the history keeps: they are under the ideas, and each one asked hides its idea.
    val recentPrompts = remember(allPrompts) { allPrompts.take(TV_RECENT_PROMPTS) }
    val currentArtist = remember {
        playerConnection?.mediaMetadata?.value?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }
    }
    val suggestions = remember(currentArtist) { musicRequestSuggestions(currentArtist) }
    val playingId = playerConnection?.mediaMetadata?.collectAsState()?.value?.id

    // The result: the list that plays or the other option (asked for only once it is shown, row 436), small or big rows.
    val contextId = last?.contextId
    var page by rememberSaveable(contextId) { mutableIntStateOf(0) }
    var big by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(contextId) { mutableStateOf(false) }
    LaunchedEffect(page, contextId) { if (page == 1 && contextId != null) onNeedAlternate() }
    val rowCover by animateDpAsState(if (big) TvCardWidth else TvTrackThumbSize, TV_REQUEST_SIZE_SPRING, label = "tv-request-cover")

    val wash = rememberTvPlayingTint()
    val listState = rememberLazyListState()
    // What was asked, and then what came back, is read from its first line.
    LaunchedEffect(working, contextId, state is MusicRequestUiState.Empty) { listState.scrollToItem(0) }
    // The listener's own covers on the ideas; «Algo parecido a …» takes the one playing.
    val playingCover = remember { playerConnection?.mediaMetadata?.value?.thumbnailUrl?.takeIf { it.isNotBlank() } }
    val database = LocalDatabase.current
    val covers by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) { runCatching { database.mostPlayedCovers(TV_IDEA_COVERS) }.getOrDefault(emptyList()) }
            .filter { it != playingCover }
    }
    val ideas = suggestions.map { suggestion ->
        TvIdea(
            text = if (suggestion.arg != null) stringResource(suggestion.res, suggestion.arg) else stringResource(suggestion.res),
            style = tvIdeaLook(suggestion.res),
            ofPlaying = suggestion.arg != null,
        )
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvDefaultWash()
            .tvCoverWash(wash)
            .onFocusChanged {
                if (pageFocused && !it.hasFocus) focusLost++
                pageFocused = it.hasFocus
            },
    ) {
        // The question leaves its place to the songs once something was asked.
        if (last == null && !working) {
            Text(
                text = stringResource(R.string.tv_request_question),
                style = TvType.Hero.copy(fontSize = 36.sp, lineHeight = 42.sp),
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 36.dp),
            )
            Spacer(Modifier.height(16.dp))
        } else {
            Spacer(Modifier.height(28.dp))
        }
        TvMusicRequestField(
            value = prompt,
            onValueChange = { prompt = it },
            placeholder = stringResource(R.string.music_request_hint),
            enabled = !working,
            editing = editing,
            onEdit = { editing = true },
            onLeave = { editing = false },
            onGo = { ActionLog.tap(ActionId.REQ_SEND_KEY); toMic(); send(prompt) },
            modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
        ) {
            TvCircleButton(
                icon = AuraIcons.Mic,
                contentDescription = stringResource(R.string.voice_search),
                onClick = { ActionLog.tap(ActionId.REQ_VOICE); voice.launch() },
                active = voice.active,
                size = TvRequestButtonSize,
                modifier = Modifier.focusRequester(micFocus),
            )
            // «Empezar», the phone's round play in the TV's accent: dimmed until there is text and while it searches.
            TvPlayButton(
                playing = false,
                contentDescription = stringResource(R.string.music_request_send),
                onClick = { ActionLog.tap(ActionId.REQ_SEND); toMic(); send(prompt) },
                size = TvRequestButtonSize,
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                enabled = prompt.isNotBlank() && !working,
            )
        }
        Spacer(Modifier.height(14.dp))
        // «Todo / Conocido / Descubrir» (YouTube Music's Familiar / Discover), the TV's chips.
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                MusicRequestFocus.All to R.string.music_request_focus_all,
                MusicRequestFocus.Familiar to R.string.music_request_focus_familiar,
                MusicRequestFocus.Discover to R.string.music_request_focus_discover,
            ).forEach { (option, label) ->
                TvChip(text = stringResource(label), selected = mode == option, onClick = {
                    if (!iad1tya.echo.music.ui.newui.musicRequestChipFixed(last, working, prompt)) mode = option
                    refocusAfter = true
                    iad1tya.echo.music.ui.newui.musicRequestRefocus(last, working, option, prompt)
                        ?.let { typed -> onRequest(typed, provider, apiKey, baseUrl, model, option) }
                })
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            // Room above for the first row's pop and outline.
            contentPadding = PaddingValues(start = TvSpacing.Edge, top = 10.dp, bottom = 48.dp, end = TvSpacing.Edge),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .tvListScrollbar(listState)
                .focusRestorer(),
        ) {
            when (state) {
                is MusicRequestUiState.Working -> item(key = "tv_request_working") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 20.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
                        Text(
                            // With the total known it counts; until then only «buscando» (a «0 de 0» is worse than nothing).
                            text = if (state.total > 0) {
                                stringResource(R.string.music_request_working_count, state.done, state.total)
                            } else {
                                stringResource(R.string.music_request_working)
                            },
                            style = TvType.Body,
                            color = TvColors.OnGroundMuted,
                        )
                        // Cancelling gives back the music paused to ask (row 471).
                        TvPillButton(text = stringResource(R.string.cancel), onClick = onCancel)
                    }
                }
                // «No encontré nada para eso», not an error: nothing is broken (the phone's wording).
                is MusicRequestUiState.Empty -> item(key = "tv_request_empty") {
                    Text(
                        text = stringResource(R.string.music_request_empty),
                        style = TvType.Body,
                        color = TvColors.OnGroundMuted,
                        modifier = Modifier.padding(bottom = 20.dp),
                    )
                }
                else -> Unit
            }

            if (last != null) {
                // Owner 2026-12-22: under a result, one OK adjusts it («Más movida», «Más de …») without stopping the song playing.
                item(key = "tv_request_refine") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 14.dp),
                    ) {
                        iad1tya.echo.music.ui.newui.musicRequestRefinements(currentArtist, last).forEach { refinement ->
                            val text = refinement.arg?.let { stringResource(refinement.res, it) } ?: stringResource(refinement.res)
                            TvChip(text = text, selected = false, onClick = {
                                ActionLog.tap(ActionId.REQ_SUGGESTION)
                                send(text)
                            })
                        }
                    }
                }
                item(key = "tv_request_options") {
                    // The two lists of the request (row 436): a remote cannot swipe, so each is a chip; the ✕ closes the result.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                            TvChip(
                                text = stringResource(R.string.music_request_playing_title, last.title),
                                selected = page == 0,
                                onClick = { ActionLog.tap(ActionId.REQ_OTHER_OPTION); page = 0 },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            TvChip(
                                text = stringResource(R.string.music_request_other_option_title, last.title),
                                selected = page == 1,
                                onClick = { ActionLog.tap(ActionId.REQ_OTHER_OPTION); page = 1 },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        TvCircleButton(
                            icon = ImageVector.vectorResource(R.drawable.close),
                            contentDescription = stringResource(R.string.close),
                            onClick = { ActionLog.tap(ActionId.REQ_DISMISS); onDismissLast() },
                        )
                    }
                }
                val alternate = last.alternate
                val songs = if (page == 0) last.songs else (alternate as? AlternateOption.Ready)?.songs.orEmpty()
                if (page == 0 || alternate is AlternateOption.Ready) {
                    item(key = "tv_request_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        ) {
                            TvRequestCoverStack(songs)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
                                    style = TvType.CardTitle,
                                    color = TvColors.OnGround,
                                )
                                if (page == 0) iad1tya.echo.music.ui.newui.musicRequestUnderstoodLine(last.understood)?.let { line ->
                                    Text(text = line, style = TvType.CardSubtitle, color = TvColors.OnGroundMuted, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                }
                                // The filter could not be fully met: said, instead of mixing in silence what does not fit.
                                if (page == 0 && last.focusRelaxed && last.focus != MusicRequestFocus.All) {
                                    Text(
                                        text = stringResource(
                                            if (last.focus == MusicRequestFocus.Familiar) R.string.music_request_relaxed_familiar
                                            else R.string.music_request_relaxed_discover,
                                        ),
                                        style = TvType.CardSubtitle,
                                        color = AuraPalette.Teal,
                                    )
                                }
                            }
                            // «Pequeña / Grande» (owner 2026-10-18): the covers of the rows, animated only while it changes.
                            TvChip(
                                text = stringResource(R.string.music_request_size_small),
                                selected = !big,
                                onClick = { ActionLog.tap(ActionId.REQ_SIZE); big = false },
                            )
                            TvChip(
                                text = stringResource(R.string.music_request_size_big),
                                selected = big,
                                onClick = { ActionLog.tap(ActionId.REQ_SIZE); big = true },
                            )
                        }
                    }
                }
                if (page == 0) {
                    val shown = if (expanded) last.songs else last.songs.take(3)
                    itemsIndexed(shown, key = { index, _ -> "tv_request_song_$index" }) { index, song ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvRequestSongRow(
                                song = song,
                                reason = last.reasons[song.id],
                                cover = rowCover,
                                active = song.id == playingId,
                                onClick = {
                                    ActionLog.tap(ActionId.REQ_SONG)
                                    // From this song, with the request's own queue and context.
                                    playerConnection?.playQueue(
                                        ListQueue(
                                            title = last.title,
                                            items = last.songs.map { it.toMediaItem() },
                                            startIndex = index,
                                            contextId = last.contextId,
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            )
                            // Unfolded and not saved yet: leave a song out of the list to save (the queue that plays is untouched).
                            if (expanded && !last.saved) {
                                TvCircleButton(
                                    icon = ImageVector.vectorResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.music_request_remove_from_save),
                                    onClick = { ActionLog.tap(ActionId.REQ_SONG_REMOVE); onRemoveSong(song.id) },
                                )
                            }
                        }
                    }
                    item(key = "tv_request_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                            if (last.songs.size > 3) {
                                TvPillButton(
                                    text = if (expanded) {
                                        stringResource(R.string.music_request_show_less)
                                    } else {
                                        stringResource(R.string.music_request_show_all, last.songs.size)
                                    },
                                    onClick = { ActionLog.tap(ActionId.REQ_EDIT); expanded = !expanded },
                                )
                            }
                            if (expanded && !last.saved) {
                                Text(
                                    text = stringResource(R.string.music_request_edit_hint),
                                    style = TvType.CardSubtitle,
                                    color = TvColors.OnGroundMuted,
                                )
                            }
                            when {
                                last.saved -> Text(
                                    text = stringResource(R.string.music_request_saved),
                                    style = TvType.Body,
                                    color = AuraPalette.Teal,
                                )
                                // Saving waits for the songs still being added, so a short list is never saved.
                                last.fillRunning -> Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
                                    Text(
                                        text = stringResource(R.string.music_request_filling),
                                        style = TvType.Body,
                                        color = TvColors.OnGroundMuted,
                                    )
                                }
                                else -> TvPillButton(
                                    text = stringResource(R.string.music_request_save),
                                    onClick = { ActionLog.tap(ActionId.REQ_SAVE); onSave() },
                                )
                            }
                        }
                    }
                } else {
                    when (alternate) {
                        is AlternateOption.Ready -> {
                            itemsIndexed(alternate.songs.take(8), key = { index, _ -> "tv_request_alt_$index" }) { index, song ->
                                TvRequestSongRow(
                                    song = song,
                                    reason = last.reasons[song.id],
                                    cover = rowCover,
                                    active = song.id == playingId,
                                    onClick = {
                                        ActionLog.tap(ActionId.REQ_ALT_SONG)
                                        val altContext = contextForAlternate() ?: return@TvRequestSongRow
                                        playerConnection?.playQueue(
                                            ListQueue(
                                                title = last.title,
                                                items = alternate.songs.map { it.toMediaItem() },
                                                startIndex = index,
                                                contextId = altContext,
                                            ),
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            item(key = "tv_request_alt_actions") {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                                    if (alternate.songs.size > 8) {
                                        Text(
                                            text = stringResource(R.string.music_request_other_option_more, alternate.songs.size - 8),
                                            style = TvType.CardSubtitle,
                                            color = TvColors.OnGroundMuted,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        TvPillButton(
                                            text = stringResource(R.string.music_request_play_option),
                                            icon = AuraIcons.Play,
                                            active = true,
                                            onClick = {
                                                ActionLog.tap(ActionId.REQ_ALT_PLAY)
                                                val altContext = contextForAlternate() ?: return@TvPillButton
                                                playerConnection?.playQueue(
                                                    ListQueue(
                                                        title = last.title,
                                                        items = alternate.songs.map { it.toMediaItem() },
                                                        contextId = altContext,
                                                    ),
                                                )
                                            },
                                        )
                                        if (alternate.saved) {
                                            Text(
                                                text = stringResource(R.string.music_request_saved),
                                                style = TvType.Body,
                                                color = AuraPalette.Teal,
                                            )
                                        } else {
                                            TvPillButton(
                                                text = stringResource(R.string.music_request_save),
                                                onClick = { ActionLog.tap(ActionId.REQ_ALT_SAVE); onSaveAlternate() },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        AlternateOption.Empty -> item(key = "tv_request_alt_empty") {
                            Text(
                                text = stringResource(R.string.music_request_other_option_empty),
                                style = TvType.Body,
                                color = TvColors.OnGroundMuted,
                            )
                        }
                        // NotAsked shows for a moment, until the effect above asks for it: the same as loading.
                        AlternateOption.Loading, AlternateOption.NotAsked -> item(key = "tv_request_alt_loading") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 18.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
                                Text(
                                    text = stringResource(R.string.music_request_other_option_loading),
                                    style = TvType.Body,
                                    color = TvColors.OnGroundMuted,
                                )
                            }
                        }
                    }
                }
            }

            // The ideas, four per row. One already in «Pedir de nuevo» is not repeated (the phone's rule).
            val shownIdeas = ideas.filter { idea -> recentPrompts.none { it.equals(idea.text, ignoreCase = true) } }
            if (shownIdeas.isNotEmpty()) {
                item(key = "tv_request_ideas_title") {
                    Text(
                        text = stringResource(R.string.tv_request_ideas),
                        style = TvType.Shelf,
                        color = TvColors.OnGround,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = if (last != null) TvSpacing.ShelfGap else 0.dp, bottom = 10.dp),
                    )
                }
                shownIdeas.chunked(TV_IDEA_COLUMNS).forEachIndexed { line, row ->
                    item(key = "tv_request_ideas_$line") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        ) {
                            row.forEach { idea ->
                                TvIdeaCard(
                                    text = idea.text,
                                    style = idea.style,
                                    cover = if (idea.ofPlaying) playingCover else covers.getOrNull(ideas.indexOf(idea)),
                                    // The card goes away once asked (it is in «Pedir de nuevo» then): the remote waits on the microphone.
                                    onClick = {
                                        ActionLog.tap(ActionId.REQ_SUGGESTION)
                                        prompt = idea.text
                                        toMic()
                                        send(idea.text)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(TV_IDEA_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            // «Pedir de nuevo»: OK asks it again (another batch), the ✕ removes only that one, «Borrar todo» all of them.
            if (recentPrompts.isNotEmpty()) {
                item(key = "tv_request_recent_title") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.music_request_recent_label),
                            style = TvType.Shelf,
                            color = TvColors.OnGround,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        TvPillButton(
                            text = stringResource(R.string.music_request_clear_history),
                            onClick = { ActionLog.tap(ActionId.REQ_HISTORY_CLEAR); MusicRequestHistory.clear() },
                        )
                    }
                }
                item(key = "tv_request_recent") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        recentPrompts.forEach { text ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TvPillButton(
                                    text = text,
                                    icon = AuraIcons.History,
                                    onClick = {
                                        ActionLog.tap(ActionId.REQ_HISTORY)
                                        prompt = text
                                        toMic()
                                        send(text)
                                    },
                                    modifier = Modifier.widthIn(max = 360.dp),
                                )
                                TvCircleButton(
                                    icon = ImageVector.vectorResource(R.drawable.close),
                                    contentDescription = stringResource(R.string.music_request_remove_entry),
                                    onClick = { ActionLog.tap(ActionId.REQ_HISTORY_REMOVE); MusicRequestHistory.remove(text) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A suggestion as the page draws it; [ofPlaying]: «Algo parecido a …», which takes the cover of the song playing. */
private class TvIdea(val text: String, val style: TvIdeaLook, val ofPlaying: Boolean)

/** An idea to ask for: a poster card in its colours, one of the listener's covers peeking out. */
@Composable
private fun TvIdeaCard(text: String, style: TvIdeaLook, cover: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .height(TvIdeaHeight)
            .tvFocusScale(focused, 1.04f)
            .clip(TvPosterShape)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvPosterShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        TvPosterFace(
            title = text,
            icon = ImageVector.vectorResource(style.icon),
            look = style.look.copy(coverUrl = cover),
            coverSize = 58.dp,
            titleLines = 2,
        )
    }
}

/**
 * The request's field: one wide pill with the sparkle, the text and, at its end, its buttons ([buttons]: the microphone and
 * «Empezar»); the white outline when the remote is on the text. Reaching it does not raise the TV keyboard; OK on it — or a
 * touch — makes it editable ([tvKeyboardOnOk]). Until then the arrows leave it: a text field may keep them for its cursor, and
 * the buttons beside it would be out of reach.
 */
@Composable
private fun TvMusicRequestField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    editing: Boolean,
    onEdit: () -> Unit,
    onLeave: () -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    buttons: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (!focused) onLeave() }
    val focusManager = LocalFocusManager.current
    val style = TvType.PlayerArtist.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .size(width = TvRequestFieldWidth, height = 58.dp)
            .background(TvColors.OnGround.copy(alpha = 0.14f), TvShapes.Pill)
            .border(if (focused) 3.dp else 1.dp, if (focused) TvColors.FocusOutline else TvColors.OnGround.copy(alpha = 0.25f), TvShapes.Pill)
            .padding(start = 22.dp, end = 8.dp),
    ) {
        Icon(
            imageVector = ImageVector.vectorResource(R.drawable.auto_awesome),
            contentDescription = null,
            tint = TvColors.OnGround,
            modifier = Modifier.size(22.dp),
        )
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .onPreviewKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionRight -> FocusDirection.Right
                        Key.DirectionLeft -> FocusDirection.Left
                        Key.DirectionDown -> FocusDirection.Down
                        Key.DirectionUp -> FocusDirection.Up
                        else -> null
                    }
                    !editing && direction != null && event.type == KeyEventType.KeyDown && focusManager.moveFocus(direction)
                },
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                readOnly = !editing,
                singleLine = true,
                textStyle = style.copy(color = if (enabled) TvColors.OnGround else TvColors.OnGroundMuted),
                cursorBrush = SolidColor(TvColors.OnGround),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo() }),
                interactionSource = interaction,
                modifier = modifier.tvKeyboardOnOk(editing, onEdit),
                decorationBox = { inner ->
                    // The whole height of the pill answers a touch.
                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.fillMaxWidth().height(42.dp)) {
                        if (value.isEmpty()) {
                            Text(placeholder, style = style, color = TvColors.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                },
            )
        }
        buttons()
    }
}

/** A song of the request: the TV track row ([TvTrackRow]'s plate, outline and type), its cover at [cover]; teal while it plays. */
@Composable
private fun TvRequestSongRow(
    song: MediaMetadata,
    cover: Dp,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    reason: iad1tya.echo.music.playlistimport.MusicRequestReason? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .then(if (focused) Modifier.background(TvColors.OnGround.copy(alpha = 0.12f)).border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = TvTrackRowHeight)
            .padding(10.dp),
    ) {
        AuraCover(
            thumbnailUrl = song.thumbnailUrl,
            size = cover,
            seed = song.id,
            shape = RoundedCornerShape(4.dp),
            decodeTo = TV_CARD_DECODE_PX,
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = TvType.TrackTitle,
                color = if (active) AuraPalette.Teal else TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = iad1tya.echo.music.ui.newui.musicRequestArtistLine(song, reason),
                style = TvType.TrackSubtitle,
                color = TvColors.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The first three covers, stacked and overlapping a little (the first on top), as the phone's result card shows them. */
@Composable
private fun TvRequestCoverStack(songs: List<MediaMetadata>) {
    val covers = songs.take(3)
    if (covers.isEmpty()) return
    val size = TvTrackThumbSize
    // The phone's overlap: 16 of every 44 dp.
    val step = size * (16f / 44f)
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.size(width = size + step * (covers.size - 1), height = size)) {
        covers.indices.reversed().forEach { i ->
            AuraCover(
                thumbnailUrl = covers[i].thumbnailUrl,
                size = size,
                seed = covers[i].id,
                shape = shape,
                decodeTo = TV_CARD_DECODE_PX,
                modifier = Modifier.offset(x = step * i).border(2.dp, TvColors.Ground, shape),
            )
        }
    }
}

/** The phone's spring for «Pequeña / Grande»: quick, no bounce. */
private val TV_REQUEST_SIZE_SPRING = spring<Dp>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** The request's field and its two round buttons. */
private val TvRequestFieldWidth: Dp = 620.dp
private val TvRequestButtonSize: Dp = 42.dp

/** Covers asked for the ideas: one for each of the eight, and one more in case the playing one is among them. */
private const val TV_IDEA_COVERS = 9

/** «Pedir de nuevo» on the TV. */
private const val TV_RECENT_PROMPTS = 6

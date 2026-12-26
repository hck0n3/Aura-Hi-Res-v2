package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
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
import iad1tya.echo.music.ui.newui.PlayerOpenRequest
import iad1tya.echo.music.ui.newui.musicRequestSuggestions
import iad1tya.echo.music.ui.newui.rememberAuraVoiceSearch
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlternateOption
import iad1tya.echo.music.viewmodels.LastMusicRequest
import iad1tya.echo.music.viewmodels.MusicRequestUiState
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
 * Row 2291 (owner 2026-12-26: «siento que se ve fea en el tv», design «Escenario», the PC's): with an answer the page is a stage,
 * the artist's photo behind, what was asked and its controls on the left, the songs in a panel on the right, the ideas under both.
 * Row 2264 (owner 2026-12-24: «la de pedir música sola es horrible», design A), before any answer: one centred column instead of two. On top,
 * always there, the question, the field with the microphone and «Empezar» inside it (the TV keyboard opens only with OK on the
 * field, never by itself) and Todo / Conocido / Descubrir; under them, one TV list: the search in progress and «Cancelar», «No
 * encontré nada…», the songs that came back as TV track rows with their follow-ups, the other option one OK away (row 436) and
 * saving, then the ideas as poster cards and «Pedir de nuevo».
 *
 * A window of its own, as the panel was: Back closes it and the remote is back on Inicio's tile, the screen under it is never
 * reached, and the windows it opens (the dictation, the microphone permission) stay windows above it, drawn as the dialogs
 * opened from a TV menu ([LocalTvMenuSkin]: the flat grey card, no glass). Nothing in it runs per frame: the spinner only while
 * it searches.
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
                onOpenPlayer = {
                    onDismiss()
                    PlayerOpenRequest.request()
                },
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
    onOpenPlayer: () -> Unit,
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
    val playing = playerConnection?.mediaMetadata?.collectAsState()?.value
    val playingId = playing?.id

    // The result: the list that plays or the other option (asked for only once it is shown, row 436).
    val contextId = last?.contextId
    var page by rememberSaveable(contextId) { mutableIntStateOf(0) }
    var expanded by rememberSaveable(contextId) { mutableStateOf(false) }
    LaunchedEffect(page, contextId) { if (page == 1 && contextId != null) onNeedAlternate() }

    val wash = rememberTvPlayingTint()
    val listState = rememberLazyListState()
    val pageScroll = rememberScrollState()
    // What was asked, and then what came back, is read from its first line.
    LaunchedEffect(working, contextId, state is MusicRequestUiState.Empty) { listState.scrollToItem(0); pageScroll.scrollTo(0) }
    // The answer lands the remote on «Ver en el reproductor», unless the listener already moved it elsewhere on the page.
    val playerFocus = remember { FocusRequester() }
    var micFocused by remember { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(working, contextId) {
        if (working) asked = true
        if (working || !asked || contextId == null) return@LaunchedEffect
        asked = false
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (pageFocused && !micFocused) return@LaunchedEffect
            if (tvRequestFocus(playerFocus)) return@LaunchedEffect
            delay(50)
        }
    }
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
    // The request's own pieces, the same before and after an answer: only their place changes.
    val stage = last != null
    val field: @Composable () -> Unit = {
        val buttonSize = if (stage) TvStageButtonSize else TvRequestButtonSize
        // On the stage nothing is right under these two: Down goes to the row below, not past it to the ideas.
        val below = if (stage && (working || playing != null)) Modifier.focusProperties { down = playerFocus } else Modifier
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
            stage = stage,
        ) {
            TvCircleButton(
                icon = AuraIcons.Mic,
                contentDescription = stringResource(R.string.voice_search),
                onClick = { ActionLog.tap(ActionId.REQ_VOICE); voice.launch() },
                active = voice.active,
                size = buttonSize,
                modifier = Modifier.focusRequester(micFocus).onFocusChanged { micFocused = it.isFocused }.then(below),
            )
            // «Empezar», the phone's round play in the TV's accent: dimmed until there is text and while it searches.
            TvPlayButton(
                playing = false,
                contentDescription = stringResource(R.string.music_request_send),
                onClick = { ActionLog.tap(ActionId.REQ_SEND); toMic(); send(prompt) },
                size = buttonSize,
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                enabled = prompt.isNotBlank() && !working,
                modifier = below,
            )
        }
    }
    // «Todo / Conocido / Descubrir» (YouTube Music's Familiar / Discover), the TV's chips.
    val filters: @Composable () -> Unit = {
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
    }
    val searching: @Composable (MusicRequestUiState.Working, Modifier) -> Unit = { search, cancel ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
            Text(
                // With the total known it counts; until then only «buscando» (a «0 de 0» is worse than nothing).
                text = if (search.total > 0) {
                    stringResource(R.string.music_request_working_count, search.done, search.total)
                } else {
                    stringResource(R.string.music_request_working)
                },
                style = TvType.Body,
                color = TvColors.OnGroundMuted,
            )
            // Cancelling gives back the music paused to ask (row 471).
            TvPillButton(text = stringResource(R.string.cancel), onClick = onCancel, modifier = cancel)
        }
    }
    // «No encontré nada para eso», not an error: nothing is broken (the phone's wording).
    val nothingFound: @Composable () -> Unit = {
        Text(text = stringResource(R.string.music_request_empty), style = TvType.Body, color = TvColors.OnGroundMuted)
    }
    // The ideas. One already in «Pedir de nuevo» is not repeated (the phone's rule).
    val shownIdeas = ideas.filter { idea -> recentPrompts.none { it.equals(idea.text, ignoreCase = true) } }
    val coverOf: (TvIdea) -> String? = { idea -> if (idea.ofPlaying) playingCover else covers.getOrNull(ideas.indexOf(idea)) }
    // The card goes away once asked (it is in «Pedir de nuevo» then): the remote waits on the microphone.
    val askIdea: (TvIdea) -> Unit = { idea ->
        ActionLog.tap(ActionId.REQ_SUGGESTION)
        prompt = idea.text
        toMic()
        send(idea.text)
    }
    // «Pedir de nuevo»: OK asks it again (another batch), the ✕ removes only that one, «Borrar todo» all of them.
    val recentTitle: @Composable () -> Unit = {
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
    val recentList: @Composable () -> Unit = {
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
    val listScroll = LocalBringIntoViewSpec.current
    val panelMargin = with(LocalDensity.current) { TvStageListMargin.toPx() }
    val panelScroll = remember(panelMargin) { TvStageListScroll(panelMargin) }
    // The stage moves by sections (what was asked and its songs, the ideas, «Pedir de nuevo»), never row by row with its own lists.
    val scope = rememberCoroutineScope()
    val pageMargin = with(LocalDensity.current) { TvStageTop.roundToPx() }
    var ideasEnd by remember { mutableIntStateOf(0) }
    fun section(to: () -> Int): Modifier = Modifier.onFocusChanged { if (it.hasFocus) scope.launch { pageScroll.animateScrollTo(to()) } }

    Box(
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
        if (last == null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxSize()) {
                // The question leaves its place to the search once something was asked.
                if (!working) {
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
                field()
                Spacer(Modifier.height(14.dp))
                filters()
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
                    if (state is MusicRequestUiState.Working) {
                        item(key = "tv_request_working") { Box(Modifier.padding(bottom = 20.dp)) { searching(state, Modifier) } }
                    } else if (state is MusicRequestUiState.Empty) {
                        item(key = "tv_request_empty") { Box(Modifier.padding(bottom = 20.dp)) { nothingFound() } }
                    }
                    if (shownIdeas.isNotEmpty()) {
                        item(key = "tv_request_ideas_title") {
                            Text(
                                text = stringResource(R.string.tv_request_ideas),
                                style = TvType.Shelf,
                                color = TvColors.OnGround,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 10.dp),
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
                                            cover = coverOf(idea),
                                            onClick = { askIdea(idea) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(TV_IDEA_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    if (recentPrompts.isNotEmpty()) {
                        item(key = "tv_request_recent_title") { recentTitle() }
                        item(key = "tv_request_recent") { recentList() }
                    }
                }
            }
        } else {
            val face = playing ?: last.songs.firstOrNull()
            TvStagePhoto(url = rememberTvArtistPhoto(face?.artists?.firstOrNull()?.id) ?: face?.thumbnailUrl)
            CompositionLocalProvider(LocalBringIntoViewSpec provides TvStageStill) {
                Column(Modifier.fillMaxSize().verticalScroll(pageScroll).padding(top = TvStageTop, bottom = TvStageTop)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(TvStageGap),
                        modifier = section { 0 }.fillMaxWidth().padding(horizontal = TvSpacing.Edge),
                    ) {
                        Column(Modifier.weight(1f).heightIn(min = TvStageHeight)) {
                            field()
                            val songs = if (page == 0) last.songs else (last.alternate as? AlternateOption.Ready)?.songs.orEmpty()
                            TvStageTitle(last = last, songs = songs.size, ownList = page == 0)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                if (state is MusicRequestUiState.Working) {
                                    searching(state, Modifier.focusRequester(playerFocus))
                                } else {
                                    if (state is MusicRequestUiState.Empty) nothingFound()
                                    // As the phone's «Ver en el reproductor»: only with something playing.
                                    if (playing != null) {
                                        TvStagePlayerButton(onClick = onOpenPlayer, modifier = Modifier.focusRequester(playerFocus))
                                    }
                                    if (page == 0) {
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
                                                icon = ImageVector.vectorResource(R.drawable.playlist_add),
                                                onClick = { ActionLog.tap(ActionId.REQ_SAVE); onSave() },
                                            )
                                        }
                                    }
                                }
                            }
                            // Owner 2026-12-22: under a result, one OK adjusts it («Más movida», «Más de …») without stopping the song playing.
                            Text(
                                text = stringResource(R.string.tv_request_adjust),
                                style = TvType.Body,
                                color = TvColors.OnGroundMuted,
                                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.padding(bottom = 9.dp),
                            ) {
                                iad1tya.echo.music.ui.newui.musicRequestRefinements(currentArtist, last).forEach { refinement ->
                                    val text = refinement.arg?.let { stringResource(refinement.res, it) } ?: stringResource(refinement.res)
                                    TvChip(text = text, selected = false, onClick = {
                                        ActionLog.tap(ActionId.REQ_SUGGESTION)
                                        send(text)
                                    })
                                }
                            }
                            filters()
                        }
                        CompositionLocalProvider(LocalBringIntoViewSpec provides panelScroll) {
                            TvStagePanel(
                                last = last,
                                page = page,
                                onPage = { page = it },
                                expanded = expanded,
                                onExpanded = { expanded = it },
                                playingId = playingId,
                                listState = listState,
                                onDismissLast = onDismissLast,
                                onRemoveSong = onRemoveSong,
                                onSaveAlternate = onSaveAlternate,
                                contextForAlternate = contextForAlternate,
                                modifier = Modifier.weight(1f).height(TvStageHeight),
                            )
                        }
                    }
                    if (shownIdeas.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.tv_request_more),
                            style = TvType.Shelf.copy(fontSize = 16.sp, lineHeight = 20.sp),
                            color = TvColors.OnGround,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp, bottom = 6.dp),
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides listScroll) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(horizontal = TvSpacing.Edge),
                                modifier = section { (ideasEnd + pageMargin - pageScroll.viewportSize).coerceAtLeast(0) }
                                    .onPlaced { ideasEnd = (it.positionInParent().y + it.size.height).roundToInt() }
                                    .fillMaxWidth()
                                    .focusRestorer(),
                            ) {
                                itemsIndexed(shownIdeas) { _, idea ->
                                    TvStageIdeaCard(idea = idea, cover = coverOf(idea), onClick = { askIdea(idea) })
                                }
                            }
                        }
                    }
                    if (recentPrompts.isNotEmpty()) {
                        Column(section { pageScroll.maxValue }.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 14.dp)) {
                            recentTitle()
                            recentList()
                        }
                    }
                }
            }
        }
    }
}

/** «Escenario»: what was asked, in big letters that shrink to fit, how many songs came back and what was understood. */
@Composable
private fun TvStageTitle(last: LastMusicRequest, songs: Int, ownList: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        Icon(ImageVector.vectorResource(R.drawable.auto_awesome), contentDescription = null, tint = AuraPalette.Teal, modifier = Modifier.size(15.dp))
        Text(text = stringResource(R.string.tv_request_for_you), style = TvType.Label, color = AuraPalette.Teal)
    }
    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.fillMaxWidth().height(TvStageTitleHeight)) {
        Text(
            text = last.title.replaceFirstChar { it.titlecase() },
            style = TvType.Hero.copy(lineHeight = 1.05.em),
            color = TvColors.OnGround,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 52.sp),
        )
    }
    val understood = if (ownList) iad1tya.echo.music.ui.newui.musicRequestUnderstoodLine(last.understood) else null
    if (songs > 0) {
        Text(
            text = listOfNotNull(pluralStringResource(R.plurals.n_song, songs, songs), understood).joinToString(" · "),
            style = TvType.Body.copy(fontSize = 14.sp),
            color = TvColors.OnGroundMuted,
        )
    }
    // The filter could not be fully met: said, instead of mixing in silence what does not fit.
    if (ownList && last.focusRelaxed && last.focus != MusicRequestFocus.All) {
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

/** «Ver en el reproductor», the phone's own way from the answer to the player: the stage's main button, in the accent. */
@Composable
private fun TvStagePlayerButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            .background(AuraPalette.Teal)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = TvControlHeight)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Icon(AuraIcons.Play, contentDescription = null, tint = AuraPalette.OnAccent, modifier = Modifier.size(16.dp))
        Text(text = stringResource(R.string.music_request_open_player), style = TvType.Label, color = AuraPalette.OnAccent, maxLines = 1)
    }
}

/** The songs of the answer: the list that plays or the other option (row 436: a remote cannot swipe, each is a chip). */
@Composable
private fun TvStagePanel(
    last: LastMusicRequest,
    page: Int,
    onPage: (Int) -> Unit,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    playingId: String?,
    listState: LazyListState,
    onDismissLast: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current
    val shape = RoundedCornerShape(16.dp)
    val alternate = last.alternate
    LaunchedEffect(page) { listState.scrollToItem(0) }
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.62f), shape)
            .border(1.dp, TvColors.OnGround.copy(alpha = 0.16f), shape)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        ) {
            TvChip(
                text = stringResource(R.string.tv_request_tab_playing),
                selected = page == 0,
                onClick = { ActionLog.tap(ActionId.REQ_OTHER_OPTION); onPage(0) },
            )
            TvChip(
                text = stringResource(R.string.tv_request_tab_other),
                selected = page == 1,
                onClick = { ActionLog.tap(ActionId.REQ_OTHER_OPTION); onPage(1) },
            )
            Spacer(Modifier.weight(1f))
            if (page == 0 && last.songs.size > TV_STAGE_SONGS) {
                TvPillButton(
                    text = if (expanded) {
                        stringResource(R.string.music_request_show_less)
                    } else {
                        stringResource(R.string.music_request_show_all, last.songs.size)
                    },
                    onClick = { ActionLog.tap(ActionId.REQ_EDIT); onExpanded(!expanded) },
                )
            }
            TvCircleButton(
                icon = ImageVector.vectorResource(R.drawable.close),
                contentDescription = stringResource(R.string.close),
                onClick = { ActionLog.tap(ActionId.REQ_DISMISS); onDismissLast() },
            )
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = TvStageListMargin),
            modifier = Modifier.weight(1f).fillMaxWidth().focusRestorer(),
        ) {
            if (page == 0) {
                // Every song in sight and not saved yet: one can be left out of the list to save (the queue that plays is untouched).
                val whole = expanded || last.songs.size <= TV_STAGE_SONGS
                val shown = if (whole) last.songs else last.songs.take(TV_STAGE_SONGS)
                itemsIndexed(shown, key = { index, _ -> "tv_request_song_$index" }) { index, song ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvRequestSongRow(
                            song = song,
                            reason = last.reasons[song.id],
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
                        if (whole && !last.saved) {
                            TvCircleButton(
                                icon = ImageVector.vectorResource(R.drawable.close),
                                contentDescription = stringResource(R.string.music_request_remove_from_save),
                                onClick = { ActionLog.tap(ActionId.REQ_SONG_REMOVE); onRemoveSong(song.id) },
                                size = TvStageButtonSize,
                            )
                        }
                    }
                }
                if (whole && !last.saved) {
                    item(key = "tv_request_edit_hint") {
                        Text(
                            text = stringResource(R.string.music_request_edit_hint),
                            style = TvType.CardSubtitle,
                            color = TvColors.OnGroundMuted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            } else {
                when (alternate) {
                    is AlternateOption.Ready -> {
                        itemsIndexed(alternate.songs.take(8), key = { index, _ -> "tv_request_alt_$index" }) { index, song ->
                            TvRequestSongRow(
                                song = song,
                                reason = last.reasons[song.id],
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
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            ) {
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
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    // NotAsked shows for a moment, until the page asks for it: the same as loading.
                    AlternateOption.Loading, AlternateOption.NotAsked -> item(key = "tv_request_alt_loading") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 18.dp),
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
    }
}

/** The stage's ground: the artist's photo over the whole screen under two still scrims. No blur, nothing per frame (rule 7). */
@Composable
private fun TvStagePhoto(url: String?) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    AsyncImage(
        model = remember(url) {
            ImageRequest.Builder(context).data(url.resize(TV_STAGE_PHOTO_PX, TV_STAGE_PHOTO_PX)).crossfade(TV_BACKDROP_FADE_MS).build()
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0f, -0.3f),
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val side = Brush.horizontalGradient(
                    0f to TvColors.Ground.copy(alpha = 0.8f),
                    0.48f to TvColors.Ground.copy(alpha = 0.42f),
                    1f to TvColors.Ground.copy(alpha = 0.45f),
                )
                val bottom = Brush.verticalGradient(*tvEasedStops(0.55f, 1f, TvGroundClear, TvColors.Ground).toTypedArray())
                onDrawWithContent {
                    drawContent()
                    drawRect(side)
                    drawRect(bottom)
                }
            },
    )
}

/** An idea under the answer: one of the listener's covers filling the card, its text on a scrim; its own colours without one. */
@Composable
private fun TvStageIdeaCard(idea: TvIdea, cover: String?, onClick: () -> Unit) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = Modifier
            .size(width = TvStageIdeaWidth, height = TvStageIdeaHeight)
            .tvFocusScale(focused, 1.05f)
            .clip(TvPosterShape)
            .background(Brush.linearGradient(listOf(idea.style.look.from, idea.style.look.to)))
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvPosterShape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        if (!cover.isNullOrBlank()) {
            AsyncImage(
                model = remember(cover) { ImageRequest.Builder(context).data(cover.resize(TV_CARD_DECODE_PX, TV_CARD_DECODE_PX)).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.82f)))))
        }
        Text(
            text = idea.text,
            style = TvType.CardTitle.copy(fontWeight = FontWeight.Bold, lineHeight = 1.15.em),
            color = TvColors.OnGround,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}

/** The room kept around the focused song of the panel: also the list's own padding, so its ends can always give it. */
private val TvStageListMargin = 10.dp

/**
 * The panel scrolls only what brings the focused song in sight. The keyline of the other lists asks for more than the end of a
 * list can give, and what is left over moved the page behind it and hid the focused song.
 */
private class TvStageListScroll(private val marginPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = when {
        offset < marginPx -> offset - marginPx
        offset + size > containerSize - marginPx -> offset + size - (containerSize - marginPx)
        else -> 0f
    }
}

/** The stage does not follow each focused control: its sections scroll it (a list inside it follows its own rows). */
private object TvStageStill : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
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
    stage: Boolean = false,
    buttons: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (!focused) onLeave() }
    val focusManager = LocalFocusManager.current
    val style = TvType.PlayerArtist.copy(fontSize = if (stage) 16.sp else 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .then(if (stage) Modifier.fillMaxWidth().height(44.dp) else Modifier.size(width = TvRequestFieldWidth, height = 58.dp))
            .background(TvColors.OnGround.copy(alpha = 0.14f), TvShapes.Pill)
            .border(if (focused) 3.dp else 1.dp, if (focused) TvColors.FocusOutline else TvColors.OnGround.copy(alpha = 0.25f), TvShapes.Pill)
            .padding(start = if (stage) 16.dp else 22.dp, end = if (stage) 6.dp else 8.dp),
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

/** A song of the answer: the TV track row's plate and outline, a long title smaller and in more lines, never cut; teal while it plays. */
@Composable
private fun TvRequestSongRow(
    song: MediaMetadata,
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
            .then(if (focused) Modifier.background(TvColors.OnGround.copy(alpha = 0.16f)).border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        AuraCover(
            thumbnailUrl = song.thumbnailUrl,
            size = TvStageSongCover,
            seed = song.id,
            shape = RoundedCornerShape(6.dp),
            decodeTo = TV_CARD_DECODE_PX,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = TvType.TrackTitle.copy(fontSize = 16.sp, lineHeight = 1.15.em),
                color = if (active) AuraPalette.Teal else TvColors.OnGround,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp),
            )
            Text(
                text = iad1tya.echo.music.ui.newui.musicRequestArtistLine(song, reason),
                style = TvType.TrackSubtitle,
                color = TvColors.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.graphic_eq),
                contentDescription = null,
                tint = AuraPalette.Teal,
                modifier = Modifier.padding(start = 10.dp).size(18.dp),
            )
        }
    }
}

/** The request's field and its two round buttons. */
private val TvRequestFieldWidth: Dp = 620.dp
private val TvRequestButtonSize: Dp = 42.dp
private val TvStageButtonSize: Dp = 32.dp

/** «Escenario» (row 2291), on the 960×540 design screen: the list's panel, its rows and the ideas under them. */
private val TvStageTop: Dp = 28.dp
private val TvStageHeight: Dp = 386.dp
private val TvStageGap: Dp = 30.dp
private val TvStageTitleHeight: Dp = 62.dp
private val TvStageSongCover: Dp = 42.dp
private val TvStageIdeaWidth: Dp = 137.dp
private val TvStageIdeaHeight: Dp = 65.dp
private const val TV_STAGE_SONGS = 6
private const val TV_STAGE_PHOTO_PX = 1080

/** Covers asked for the ideas: one for each of the eight, and one more in case the playing one is among them. */
private const val TV_IDEA_COVERS = 9

/** «Pedir de nuevo» on the TV. */
private const val TV_RECENT_PROMPTS = 6

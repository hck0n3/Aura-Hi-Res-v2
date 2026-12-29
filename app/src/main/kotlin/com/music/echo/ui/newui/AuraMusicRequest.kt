package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import iad1tya.echo.music.ui.component.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.MenuHeader
import iad1tya.echo.music.constants.AiProviderKey
import iad1tya.echo.music.constants.OpenRouterApiKey
import iad1tya.echo.music.constants.OpenRouterBaseUrlKey
import iad1tya.echo.music.constants.OpenRouterModelKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.newListMixesIn
import iad1tya.echo.music.playback.requestedListMixesIn
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playlistimport.MusicRequestFocus
import iad1tya.echo.music.playlistimport.MusicRequestFocusFilter
import iad1tya.echo.music.playlistimport.MusicRequestHistory
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AlternateOption
import iad1tya.echo.music.viewmodels.LastMusicRequest
import iad1tya.echo.music.viewmodels.MusicRequestUiState
import iad1tya.echo.music.viewmodels.MusicRequestViewModel
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.TvRowTrailingSlot
import iad1tya.echo.music.ui.utils.rememberTvRowTrailingFocus
import iad1tya.echo.music.ui.utils.tvRowTarget
import iad1tya.echo.music.ui.utils.tvRowTrailingKeys
import androidx.compose.ui.platform.LocalLayoutDirection
import iad1tya.echo.music.ui.tv.TvMusicRequestPage
import iad1tya.echo.music.ui.tv.TvMusicRequestTile
import iad1tya.echo.music.ui.tv.rememberTvMenuRowFocus
import iad1tya.echo.music.ui.tv.tvKeyboardOnOk
import iad1tya.echo.music.ui.tv.tvMenuRowInk
import iad1tya.echo.music.ui.tv.tvMenuRowPlate
import iad1tya.echo.music.ui.tv.tvMenuTrailingInk
import kotlinx.coroutines.launch

/**
 * "Pedir música" en INICIO, con la forma que tiene en YouTube Music.
 *
 * 🔴 Dueño, 2026-09-17: *"el apartado de pedir música lo veo muy básico y no funciona bien, y el
 * apartado de pedir música lo quiero en el apartado de inicio, así como YouTube Music, y una
 * apariencia a ese estilo también"*.
 *
 * La primera versión estaba en Buscar y era un `OutlinedTextField` con un botón de play. Tenía razón
 * en las dos cosas: el sitio y la pinta. YouTube Music no pone un campo de texto en su inicio — pone
 * una **tarjeta** que invita, y el campo aparece después, en una hoja, con **sugerencias** que quitan
 * el "¿y ahora qué escribo?". Sin esas sugerencias, un campo vacío en una pantalla de música es justo
 * lo que se siente básico.
 *
 * Son dos piezas a propósito:
 *  · [AuraMusicRequestCard] — lo que se ve en Inicio. Una tarjeta ancha, con la chispa y dos líneas.
 *  · la hoja — el campo, las sugerencias y el progreso, que solo existe mientras se pide.
 */
@Composable
fun AuraMusicRequestCard(
    modifier: Modifier = Modifier,
    viewModel: MusicRequestViewModel = hiltViewModel(),
    /**
     * T9 (owner 2026-12-06: «la de Pedir música en modo TV tiene que estar adecuada a la interfaz de TV»): the TV's Inicio. The
     * entrance is Inicio's TV tile ([TvMusicRequestTile]) and the sheet a full-screen TV page (T17, [TvMusicRequestPage]); the
     * relay below and the pause while it searches are these same ones.
     */
    tv: Boolean = false,
    /** Row 1031: the new design's Inicio draws the entrance as BitChord's glass bar ([AuraBitChordRequestBar]); same sheet. */
    bitChordBar: Boolean = false,
    /** Row 1123 (owner 2026-12-13, Inicio «B · Portada y negro», phone): the entrance as a row on the ground ([AuraHomePortadaRequestRow]); same sheet. */
    portada: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val state by viewModel.state.collectAsState()
    val last by viewModel.last.collectAsState()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    // «Más de este artista» under a result ([MusicRequestRefine]): the artist of the song playing.
    val playing by playerConnection.mediaMetadata.collectAsState()
    LaunchedEffect(playing) { viewModel.playingArtist = playing?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() } }

    // EL RELEVO. En un `LaunchedEffect` y NO en el cuerpo del composable: poner una cola es un efecto,
    // y hacerlo durante la composición se volvería a ejecutar en cada recomposición antes de que
    // `reset()` cambie el estado — sonaría la misma cola dos o tres veces.
    // PAUSA MIENTRAS SE BUSCA (dueño, 2026-10-19: «cuando pida algo y se esté reproduciendo algo, que se pause hasta que
    // suene la canción que pedí, y que no se reanude a menos que la búsqueda se cancele»). Se pausa al empezar a buscar
    // y la música pedida entra con `playQueue` (abajo); solo si la búsqueda termina SIN música (cancelada, sin resultado,
    // fallida) se devuelve lo que sonaba. Es una pausa del usuario (USER_REQUEST): nada la reanuda por su cuenta.
    var pausedForRequest by remember { mutableStateOf(false) }
    val searching = state is MusicRequestUiState.Working
    // Owner 2026-12-22: the same request with another filter does not stop what is playing (the new list follows it).
    // Only while that request's list is still the queue: a song the user put on afterwards is paused as for any request.
    // Row 2200 (owner 2026-12-23): with «Transición DJ» on, what plays goes on while it searches; the list comes in with the mix.
    val keepCurrent = (state as? MusicRequestUiState.Working)?.replaces?.let { musicRequestPlaysList(it, playerConnection.service.currentQueue.contextId) } == true ||
        (searching && playerConnection.service.newListMixesIn()) ||
        (tv && searching && playerConnection.service.requestedListMixesIn()) // row 2286
    if (tv) DisposableEffect(sheetOpen || searching) {
        playerConnection.service.softFocusChanges = sheetOpen || searching
        onDispose { playerConnection.service.softFocusChanges = false }
    }
    LaunchedEffect(searching) {
        if (searching && !keepCurrent) {
            // Se queda pausada MIENTRAS dure la búsqueda: si algo la reanuda (el reconocimiento de voz suelta el foco de
            // audio al terminar de dictar y el reproductor lo recupera solo — dueño, 2026-10-19: «una vez terminado de
            // dictar no tiene que reanudar la canción anterior»), se vuelve a pausar en el acto.
            playerConnection.isPlaying.collect { playing ->
                if (playing) {
                    playerConnection.player.pause()
                    pausedForRequest = true
                }
            }
        } else if (pausedForRequest) {
            pausedForRequest = false
            // `Ready` lo maneja el relevo de abajo (playQueue arranca la música pedida).
            if (state !is MusicRequestUiState.Ready) playerConnection.player.play()
        }
    }

    val ready = state as? MusicRequestUiState.Ready
    LaunchedEffect(ready) {
        val result = ready ?: return@LaunchedEffect
        // Owner 2026-12-22 («si cambio el filtro, la lista tiene que volver a recargarse»): the song playing goes on from where it is
        // and the list of the new filter follows it, in a queue of the new request.
        val current = playerConnection.player.currentMediaItem
            ?.takeIf { result.replaces?.let { musicRequestPlaysList(it, playerConnection.service.currentQueue.contextId) } == true }
        val following = current?.metadata?.let { kept ->
            viewModel.keptAtHead(result.contextId, kept)
            MusicRequestFocusFilter.distinctFrom(listOf(kept), result.songs)
        } ?: result.songs.filter { it.id != current?.mediaId }
        val queue = ListQueue(
            title = result.title,
            items = listOfNotNull(current) + following.map { it.toMediaItem() },
            position = if (current != null) playerConnection.player.currentPosition else 0L,
            contextId = result.contextId,
        )
        // A song kept paused stays paused: a filter change is not a «play». The paused state reaches the load itself; a pause()
        // after playQueue would be undone when the list ends loading.
        if (tv && current == null) {
            playerConnection.playRequestedList(queue)
        } else {
            playerConnection.playQueue(queue, playWhenReady = current == null || playerConnection.player.playWhenReady)
        }
        // La hoja NO se cierra: empieza a sonar ya (como siempre) y la hoja pasa a mostrar el resultado con sus
        // primeras canciones y «Guardar como lista» (YouTube Music hace lo mismo con su estación). Se cierra al
        // tocar fuera o con atrás.
        viewModel.reset()
    }

    // EL RELLENO EN SEGUNDO PLANO llega por su propio canal (no por `state`, que ya volvió a Idle
    // arriba) — ver MusicRequestViewModel.fillInBackground. Vive fuera de `sheetOpen`/`ready` a
    // propósito: la hoja ya se cerró para cuando esto llega, pero la música sigue sonando y es a esa
    // cola a la que hay que sumarle el resto.
    // Fila 361: the fill now goes straight to the service (MusicRequestFill), so it also arrives when
    // Inicio is no longer on screen — nothing to collect here any more.

    // La entrada de «Pedir música» ES una baldosa de acceso rápido que ocupa la fila (dueño, 2026-10-20: «el estilo de estos
    // botones los quiero de nuevo… y ese mismo estilo para el botón de pedir música»): se dibuja con la misma pieza
    // (`AuraBlockCard`): mismo relleno, borde, esquinas, alto, tipografía y el mismo bloque a toda altura con el degradado del
    // botón de play, con la chispa dentro. Ver [AuraHomeInviteCard].
    if (tv) {
        TvMusicRequestTile(
            title = stringResource(R.string.music_request_label),
            loading = state is MusicRequestUiState.Working,
            onClick = { sheetOpen = true },
            modifier = modifier,
        )
    } else if (portada) {
        AuraHomePortadaRequestRow(
            loading = state is MusicRequestUiState.Working,
            onClick = { sheetOpen = true },
            modifier = modifier,
        )
    } else if (bitChordBar) {
        AuraBitChordRequestBar(
            loading = state is MusicRequestUiState.Working,
            onClick = { sheetOpen = true },
            modifier = modifier,
        )
    } else AuraHomeInviteCard(
        title = stringResource(R.string.music_request_label),
        subtitle = stringResource(R.string.music_request_card_subtitle),
        loading = state is MusicRequestUiState.Working,
        contentDescription = stringResource(R.string.music_request_label),
        onClick = { sheetOpen = true },
        modifier = modifier,
    ) {
        Icon(
            painter = painterResource(R.drawable.auto_awesome),
            contentDescription = null,
            tint = AuraPalette.OnAccent,
            modifier = Modifier.size(AURA_QUICK_TILE_GLYPH),
        )
    }

    // Row 1294 (owner 2026-12-14, «Opción 1 · Portada y negro a pantalla completa»): with Inicio B on a phone the request opens as a
    // whole page in the activity's own window (row 1225's full-screen host) instead of the sheet: the same state, results, history
    // and calls. With no such host (outside MainActivity), and on every other device and size, the sheet below as before.
    if (sheetOpen && portada && rememberAuraFullScreenPortal(AURA_MUSIC_REQUEST_PAGE_PORTAL) {
            AuraMusicRequestPortadaPage(
                state = state,
                last = last,
                onSave = viewModel::saveLastAsPlaylist,
                onRemoveSong = viewModel::removeFromLast,
                onDismissLast = viewModel::dismissLast,
                onCancel = viewModel::reset,
                onNeedAlternate = viewModel::loadAlternate,
                onSaveAlternate = viewModel::saveAlternateAsPlaylist,
                contextForAlternate = viewModel::contextForAlternate,
                onDismiss = {
                    // As the sheet: closing does not cancel a search under way.
                    if (state !is MusicRequestUiState.Working) viewModel.reset()
                    sheetOpen = false
                },
                onRequest = viewModel::request,
            )
        }
    ) return

    // The sheet keeps its own look: Inicio's BitChord measurements (row 1031) stop at its entrance.
    if (sheetOpen) CompositionLocalProvider(LocalAuraBitChordHome provides false) {
        AuraMusicRequestSheet(
            state = state,
            last = last,
            onSave = viewModel::saveLastAsPlaylist,
            onRemoveSong = viewModel::removeFromLast,
            onDismissLast = viewModel::dismissLast,
            onCancel = viewModel::reset,
            onNeedAlternate = viewModel::loadAlternate,
            onSaveAlternate = viewModel::saveAlternateAsPlaylist,
            contextForAlternate = viewModel::contextForAlternate,
            onDismiss = {
                // Cerrar NO cancela lo que ya está buscando: si tarda, él puede seguir usando la app y
                // la música entra cuando entre. `reset()` solo si no hay nada en marcha.
                if (state !is MusicRequestUiState.Working) viewModel.reset()
                sheetOpen = false
            },
            tv = tv,
            onRequest = viewModel::request,
        )
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AuraMusicRequestSheet(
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
    tv: Boolean,
    onRequest: (
        prompt: String, provider: String, apiKey: String, baseUrl: String, model: String, focus: MusicRequestFocus,
    ) -> Unit,
) {
    // T17 (owner 2026-12-06: «no me gusta como sale allá una esquina, no se adapta lo mejor al diseño de Spotify»): on the TV, a
    // full-screen TV page instead of the TV menu panel docked at the right (row 960): the same request, results and history.
    if (tv) {
        TvMusicRequestPage(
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
            onDismiss = onDismiss,
        )
        return
    }
    // THE UNIFIED FLOATING STYLE (owner report 2026-09-22: "pedir música" needs the same translucent
    // glass the other bottom sheets get). Same routing AddMusicSheet / the 3-dot menu / the search
    // sheet use: premium skin + a live overlay source → the in-window glass host (glass sampling
    // whatever is actually behind it, dispatcher-priority back, top-center handle, imePadding);
    // otherwise the classic window below, byte-identical to before.
    val overlayHazeState = LocalOverlayHazeState.current
    val skin = rememberAuraPanelSkin()
    val premium = skin.darkGround
    if (premium && overlayHazeState != null) {
        AuraInWindowDialog(
            visible = true,
            onDismiss = onDismiss,
            center = false,
            // Measures its own content instead of forcing 85% of the screen — same as every other
            // bottom sheet since RELEASE_INFO's "las ventanas que suben desde abajo miden lo que
            // mide su contenido".
            fullHeight = false,
        ) {
            AuraMusicRequestSheetBody(state = state, last = last, onSave = onSave, onRemoveSong = onRemoveSong, onDismissLast = onDismissLast, onCancel = onCancel, onNeedAlternate = onNeedAlternate, onSaveAlternate = onSaveAlternate, contextForAlternate = contextForAlternate, onRequest = onRequest, onOpenPlayer = { onDismiss(); PlayerOpenRequest.request() })
        }
        return
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = AuraShapes.Sheet,
        containerColor = AuraPalette.FloatingWindowPlate,
        contentColor = AuraPalette.OnGround,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(AuraPalette.OnGround.copy(alpha = 0.28f)),
            )
        },
    ) {
        // Row 897: the sheet's controls draw the TV remote's ring (the in-window path above gets it from its host).
        AuraTvFocusScope {
            AuraMusicRequestSheetBody(state = state, last = last, onSave = onSave, onRemoveSong = onRemoveSong, onDismissLast = onDismissLast, onCancel = onCancel, onNeedAlternate = onNeedAlternate, onSaveAlternate = onSaveAlternate, contextForAlternate = contextForAlternate, onRequest = onRequest, onOpenPlayer = { onDismiss(); PlayerOpenRequest.request() })
        }
    }
}

@Composable
private fun AuraMusicRequestSheetBody(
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
    /** T9: set in the TV's panel — its microphone, where the remote lands. Null on every other device: nothing changes there. */
    tvMicFocus: FocusRequester? = null,
    /** Row 2223: closes the sheet and opens the player (the floating «Ver en el reproductor»); null shows no such pill. */
    onOpenPlayer: (() -> Unit)? = null,
) {
    val tv = tvMicFocus != null
    val provider by rememberPreference(AiProviderKey, "OpenRouter")
    val apiKey by rememberPreference(OpenRouterApiKey, "")
    val baseUrl by rememberPreference(
        OpenRouterBaseUrlKey,
        "https://openrouter.ai/api/v1/chat/completions",
    )
    val model by rememberPreference(OpenRouterModelKey, "google/gemini-2.5-flash-lite")

    var prompt by rememberSaveable { mutableStateOf("") }
    // Owner 2026-12-18 (the type-ahead, as on the portada page): what the keyboard last left; text set by the app puts the
    // cursor after it. And the text up to the last picked name, whose context is not searched as a name.
    var promptTyped by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val promptValue = promptTyped.takeIf { it.text == prompt }
        ?: androidx.compose.ui.text.input.TextFieldValue(prompt, androidx.compose.ui.text.TextRange(prompt.length))
    var typeAheadPicked by rememberSaveable { mutableStateOf("") }
    // Row 2224: the artist of that pick, whose songs may follow (null after a song or an idea).
    var typeAheadArtist by rememberSaveable { mutableStateOf<String?>(null) }
    // «Todo / Conocido / Descubrir» — se recuerda mientras la hoja vive.
    var mode by rememberSaveable { mutableStateOf(last?.chip ?: MusicRequestFocus.All) }
    val working = state is MusicRequestUiState.Working
    // A filter changed while it searches is asked once the search ends. Every tap marks it: a tap that lands before the search
    // shows as Working is dropped by request() (one search at a time), and is asked here when that search ends.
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

    // El teclado listo al abrir: la hoja existe para escribir, y obligar a un toque más en el campo
    // es exactamente la fricción que hace que una función así no se use.
    // En la TV no (T9): el teclado de la TV taparía el panel; el mando empieza en el micrófono.
    LaunchedEffect(Unit) { if (!tv) runCatching { focus.requestFocus() } }

    // Con un resultado nuevo en pantalla el teclado sobra: baja para que se vea la tarjeta. En la TV el foco se queda donde
    // está (T9): soltarlo dejaría el mando sin nada marcado, y ahí el teclado ya bajó al enviar.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(last?.contextId) { if (last != null && !tv) focusManager.clearFocus() }

    // T9: in the TV's panel the keyboard waits for OK on the field (or a touch) and goes when the remote leaves it, as in the
    // TV's Buscar. The field and «Empezar» turn off while it searches, and a control that turns off cannot keep the remote:
    // sending from either lands it on the microphone.
    var tvEditing by remember { mutableStateOf(false) }
    val fieldInteraction = remember { MutableInteractionSource() }
    val fieldFocused by fieldInteraction.collectIsFocusedAsState()
    LaunchedEffect(fieldFocused) { if (!fieldFocused) tvEditing = false }
    // A request sent: its text is no longer being typed, so no suggestion comes back for it with the result.
    LaunchedEffect(working) { if (working) promptTyped = androidx.compose.ui.text.input.TextFieldValue("") }
    val tvToMic: () -> Unit = {
        if (tvMicFocus != null) {
            tvEditing = false
            runCatching { tvMicFocus.requestFocus() }
        }
    }
    // T9: other controls go away with the remote on them — a suggestion once asked (it moves to «Pedir de nuevo»), «Cancelar»
    // when the search ends, «Guardar como lista» once saved, «Borrar todo», a ✕ — and Compose then clears the focus: nothing in
    // the panel would be marked. When the body loses it that way, the remote lands back on the microphone.
    var tvBodyFocused by remember { mutableStateOf(false) }
    var tvFocusLost by remember { mutableStateOf(0) }
    LaunchedEffect(tvFocusLost) { if (tvFocusLost > 0) tvToMic() }

    val send: (String) -> Unit = { text ->
        if (text.isNotBlank() && !working) {
            onRequest(text.trim(), provider, apiKey, baseUrl, model, mode)
        }
    }

    // Voz (owner report 2026-09-22): mismo mecanismo que la búsqueda normal — al terminar de hablar,
    // busca sola, sin un toque extra.
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken -> prompt = spoken },
        // Registry 423: a long request has natural pauses; wait for a real silence before searching.
        settleMs = MUSIC_REQUEST_DICTATION_SETTLE_MS,
        written = iad1tya.echo.music.playlistimport.MusicRequestNamed::heard,
        onResult = { spoken ->
            prompt = spoken
            send(spoken)
        },
    )

    // LA HOJA SE DESPLAZA (dueño, 2026-10-20: «cuando entrega resultados y se expande, las letras de la parte de abajo no se
    // ven por completo»). Esta columna no tenía desplazamiento: con un resultado se apilan el campo, la tarjeta (portadas,
    // tres filas o TODA la lista desplegada, «Guardar como lista»), el filtro, «Pedir de nuevo» y las sugerencias, y en
    // «Grande» o desplegada eso pasa del alto de la ventana (móvil, y en ancho el tope es el 80 %). La ventana flotante mide
    // a su contenido pero lo recorta a su máximo, así que lo último —las sugerencias, «Pedir de nuevo», a veces el botón de
    // guardar— quedaba cortado sin forma de llegar. Ahora el cuerpo tiene un tope (el de la ventana, nunca por debajo de la
    // barra de estado) y se desplaza por dentro; el relleno de abajo va DENTRO del desplazamiento, así que la última fila
    // se puede subir por encima del borde. El tope también es lo que hace seguro `verticalScroll` aquí: sin él, una
    // restricción de alto infinita lo rompería.
    val maxBodyHeight = (auraWindowInfo().configHeightDp * MUSIC_REQUEST_BODY_MAX_HEIGHT_FRACTION).dp
    // Row 2223 (owner 2026-12-24): with the request's music playing the sheet hides the mini player; a floating «Ver en el
    // reproductor» in the mini player's glass, over the sheet's OWN layer (row 289), says where the player is.
    val playing = LocalPlayerConnection.current?.mediaMetadata?.collectAsState()?.value
    val openPlayerShown = onOpenPlayer != null && !tv && last != null && !working && playing != null
    val sheetBackdrop = iad1tya.echo.music.ui.component.backdrop.backdrops.rememberLayerBackdrop()
    Box(Modifier.fillMaxWidth()) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxBodyHeight)
            .then(if (openPlayerShown && auraRequestPillLiquid()) Modifier.layerBackdrop(sheetBackdrop) else Modifier)
            .then(
                if (tv) {
                    Modifier.onFocusChanged {
                        if (tvBodyFocused && !it.hasFocus) tvFocusLost++
                        tvBodyFocused = it.hasFocus
                    }
                } else {
                    Modifier
                },
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Fila 498 (dueño 2026-10-21: «Pedir música con el estilo de las opciones del menú ⋯»): la cabecera es la del menú ⋯
        // (ficha redondeada + título), y todo lo de debajo va en losas de cristal — el campo, los selectores, el resultado, el
        // historial — con el mismo material, filete y texto que las filas de ese menú.
        MenuHeader(
            title = stringResource(R.string.music_request_label),
            thumbnail = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AuraPalette.Teal.copy(alpha = 0.16f))
                        .border(1.dp, AuraPalette.SurfaceLine, RoundedCornerShape(14.dp)),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.auto_awesome),
                        contentDescription = null,
                        tint = AuraPalette.Teal,
                        modifier = Modifier.size(26.dp),
                    )
                }
            },
        )

        AuraGlassSlab {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(end = 8.dp),
        ) {
            TextField(
                value = promptValue,
                onValueChange = { value ->
                    prompt = value.text
                    promptTyped = value
                },
                enabled = !working,
                readOnly = tv && !tvEditing,
                singleLine = false,
                maxLines = 3,
                placeholder = {
                    Text(
                        text = stringResource(R.string.music_request_hint),
                        color = AuraPalette.OnGroundFaint,
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { ActionLog.tap(ActionId.REQ_SEND_KEY); tvToMic(); send(prompt) }),
                shape = AuraShapes.Card,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    disabledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedTextColor = AuraPalette.OnGround,
                    unfocusedTextColor = AuraPalette.OnGround,
                ),
                interactionSource = fieldInteraction,
                modifier = Modifier
                    .weight(1f)
                    .auraTvRing(AuraShapes.Card)
                    .then(if (tv) Modifier.tvKeyboardOnOk(tvEditing) { tvEditing = true } else Modifier)
                    .focusRequester(focus),
            )
            AuraIconButton(
                icon = AuraIcons.Mic,
                contentDescription = stringResource(R.string.voice_search),
                onClick = { ActionLog.tap(ActionId.REQ_VOICE); voice.launch() },
                modifier = if (tvMicFocus != null) Modifier.focusRequester(tvMicFocus) else Modifier,
                size = 20.dp,
                tint = if (voice.active) AuraPalette.Teal else AuraPalette.OnGroundFaint,
            )
            // «Empezar»: lanza la petición sin tocar el Enter del teclado (dueño, 2026-10-18). Apagado hasta que
            // hay texto; mientras busca muestra el giro en vez del botón, para no pedir dos veces.
            val canSend = prompt.isNotBlank() && !working
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .auraTvRing(RoundedCornerShape(50), scaleFocused = 1.06f)
                    .clip(RoundedCornerShape(50))
                    .background(if (canSend) AuraPalette.Teal else AuraPalette.SurfaceFill)
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.REQ_SEND); tvToMic(); send(prompt) },
                        enabled = canSend,
                        contentDescription = stringResource(R.string.music_request_send),
                    )
                    .auraButtonName(stringResource(R.string.music_request_send)),
            ) {
                if (working) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = AuraPalette.Teal,
                    )
                } else {
                    AuraIconGlyph(
                        icon = AuraIcons.Play,
                        contentDescription = null,
                        size = 20.dp,
                        tint = if (canSend) AuraPalette.Ground else AuraPalette.OnGroundFaint,
                    )
                }
            }
        }
        }
        if (!tv) {
            // Only for what is typed: the field in use, the text the keyboard left (not an idea, the voice or a pick).
            val typeAheadActive = !(working || !fieldFocused || promptTyped.text != prompt || !promptValue.selection.collapsed || promptValue.selection.end != prompt.length)
            val typeAheadPickedEnd = if (typeAheadPicked.isNotEmpty() && prompt.startsWith(typeAheadPicked)) typeAheadPicked.length else 0
            AuraMusicRequestTypeAhead(
                candidates = if (!typeAheadActive) {
                    emptyList()
                } else {
                    iad1tya.echo.music.playlistimport.MusicRequestTypeAhead.candidates(prompt, typeAheadPickedEnd)
                },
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

        // El resultado de la última petición: lo que está sonando, sus tres primeras canciones y guardarlo.
        if (last != null) {
            AuraMusicRequestResultCard(
                last = last,
                onSave = onSave,
                onRemoveSong = onRemoveSong,
                onDismiss = onDismissLast,
                onNeedAlternate = onNeedAlternate,
                onSaveAlternate = onSaveAlternate,
                contextForAlternate = contextForAlternate,
                tv = tv,
            )
        }

        // «Todo / Conocido / Descubrir» (YouTube Music: Familiar / Discover). Descubrir = nunca reproducidas y de
        // artistas que no conoces; Conocido = de artistas que ya escuchas.
        val focusOptions = listOf(
            MusicRequestFocus.All to R.string.music_request_focus_all,
            MusicRequestFocus.Familiar to R.string.music_request_focus_familiar,
            MusicRequestFocus.Discover to R.string.music_request_focus_discover,
        )
        AuraGlassSegmented(
            labels = focusOptions.map { (_, label) -> stringResource(label) },
            selected = focusOptions.indexOfFirst { it.first == mode }.coerceAtLeast(0),
            onSelect = {
                if (!musicRequestChipFixed(last, working, prompt)) mode = focusOptions[it].first
                refocusAfter = true
                musicRequestRefocus(last, working, mode, prompt)?.let { typed -> onRequest(typed, provider, apiKey, baseUrl, model, mode) }
            },
        )

        // HISTORIAL / "OTRA TANDA" (ronda 6, dueño): repetir la última petición sin reescribirla es
        // "otra tanda" (canciones distintas, gracias al TTL de MusicRequestRecents); repetir una
        // anterior es el historial — el mismo mecanismo cubre las dos.
        //
        // 2026-10-18 (dueño): cada petición ya completada se puede QUITAR por separado (la ✕ de su
        // chip) o todas a la vez ("Borrar todo"). La lista es observable: antes se leía una sola vez al
        // abrir la hoja y una entrada quitada se habría quedado en pantalla.
        val recentPrompts by MusicRequestHistory.prompts.collectAsState()
        // Row 2225: each row shows the covers of what played with it.
        val recentCovers by MusicRequestHistory.covers.collectAsState()
        if (recentPrompts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.music_request_recent_label),
                        style = AuraType.MiniArtist,
                        color = AuraPalette.OnGroundMuted,
                    )
                    Text(
                        text = stringResource(R.string.music_request_clear_history),
                        style = AuraType.MiniArtist,
                        color = AuraPalette.Teal,
                        modifier = Modifier
                            .auraTvRing(AuraShapes.Pill)
                            .clip(AuraShapes.Pill)
                            .auraClickableInternal(
                                onClick = { ActionLog.tap(ActionId.REQ_HISTORY_CLEAR); MusicRequestHistory.clear() },
                                contentDescription = stringResource(R.string.music_request_clear_history),
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                // Una losa con una fila por petición ya completada (como las filas del menú ⋯): tocar la repite, la ✕ quita SOLO esa.
                AuraGlassSlab(animateSize = true) {
                    recentPrompts.forEachIndexed { index, text ->
                        // Row 2225: the history now keeps up to 30; the sheet shows the newest 6, as before.
                        if (index >= 6) return@forEachIndexed
                        if (index > 0) AuraGlassDivider(inset = 56.dp)
                        AuraGlassRow(
                            title = text,
                            icon = R.drawable.history,
                            iconTint = AuraPalette.OnGroundMuted,
                            leading = recentCovers[text.trim().lowercase()]?.takeIf { it.isNotEmpty() }?.let { covers ->
                                @Composable {
                                    AuraRequestHistoryCovers(
                                        text = text,
                                        covers = covers,
                                        size = 40.dp,
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)),
                                    )
                                }
                            },
                            onClick = {
                                ActionLog.tap(ActionId.REQ_HISTORY)
                                prompt = text
                                send(text)
                            },
                            trailing = {
                                // Quita SOLO esta petición: no toca las demás ni lo que ya suena.
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .auraTvRing(RoundedCornerShape(50), scaleFocused = 1.06f)
                                        .clip(RoundedCornerShape(50))
                                        .auraClickableInternal(
                                            onClick = { ActionLog.tap(ActionId.REQ_HISTORY_REMOVE); MusicRequestHistory.remove(text) },
                                            contentDescription = stringResource(R.string.music_request_remove_entry),
                                        )
                                        .auraButtonName(stringResource(R.string.music_request_remove_entry)),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.close),
                                        contentDescription = null,
                                        tint = tvMenuTrailingInk(AuraPalette.OnGroundFaint),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        // LAS SUGERENCIAS, que es lo que de verdad quita el "muy básico": un campo vacío en una
        // pantalla de música no dice qué se le puede pedir. Al tocar una, se pide directamente —
        // no rellena el campo para que él tenga que darle a otra cosa.
        //
        // 2026-10-18: ya no son cinco fijas. YouTube Music personaliza con lo que escuchas y lo que está
        // sonando, y rota sus ejemplos. Aquí: hasta dos PERSONALES primero (el momento del día y «algo
        // parecido a» lo que suena ahora) y luego seis tomadas al azar de un fondo de catorce, distintas
        // cada vez que se abre la hoja. Las cinco de siempre siguen en el fondo.
        val playerConnection = LocalPlayerConnection.current
        val currentArtist = remember {
            playerConnection?.mediaMetadata?.value?.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }
        }
        val suggestions = remember(currentArtist) { musicRequestSuggestions(currentArtist) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            suggestions.forEach { suggestion ->
                val text = if (suggestion.arg != null) {
                    stringResource(suggestion.res, suggestion.arg)
                } else {
                    stringResource(suggestion.res)
                }
                // Una sugerencia que ya está en «Pedir de nuevo» no se repite (se veía dos veces la misma chip).
                if (recentPrompts.none { it.equals(text, ignoreCase = true) }) {
                    AuraChip(
                        text = text,
                        selected = false,
                        onClick = {
                            ActionLog.tap(ActionId.REQ_SUGGESTION)
                            prompt = text
                            send(text)
                        },
                    )
                }
            }
        }

        // Owner 2026-12-22: under a result, one tap adjusts it («Más movida», «Más de …») without stopping the song playing.
        if (last != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                musicRequestRefinements(currentArtist, last).forEach { refinement ->
                    val text = refinement.arg?.let { stringResource(refinement.res, it) } ?: stringResource(refinement.res)
                    AuraChip(text = text, selected = false, onClick = {
                        ActionLog.tap(ActionId.REQ_SUGGESTION)
                        send(text)
                    })
                }
            }
        }

        when (state) {
            is MusicRequestUiState.Working -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = AuraPalette.Teal,
                )
                Text(
                    // Con el total ya conocido se cuenta; mientras no, solo "buscando". Un
                    // "0 de 0" es peor que nada.
                    text = if (state.total > 0) {
                        stringResource(R.string.music_request_working_count, state.done, state.total)
                    } else {
                        stringResource(R.string.music_request_working)
                    },
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                )
                // Cancelar la búsqueda: devuelve la música que se pausó al pedir (dueño, 2026-10-19).
                AuraChip(
                    text = stringResource(R.string.cancel),
                    selected = false,
                    onClick = onCancel,
                )
            }

            is MusicRequestUiState.Empty -> Text(
                // "No encontré nada para eso", no "error": no hay nada roto que explicar, y
                // llamarlo error sería culpar a la app de una petición demasiado rara.
                text = stringResource(R.string.music_request_empty),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
            )

            else -> Box(Modifier.height(1.dp))
        }
        // Row 2223: room under the last row for the pill, so it can be scrolled clear of it.
        if (openPlayerShown) Spacer(Modifier.height(AuraSpacing.MinTouchTarget + 16.dp))
    }
    if (openPlayerShown && onOpenPlayer != null) {
        AuraMusicRequestOpenPlayerPill(
            backdrop = sheetBackdrop,
            onClick = onOpenPlayer,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        )
    }
    }
}

/**
 * La tarjeta de resultado de «Pedir música» (el equivalente a la estación de YouTube Music): qué suena, sus canciones
 * con portada y guardarla como lista. Guardar espera a que termine el relleno en segundo plano para no guardar una
 * lista corta.
 *
 * Dueño, 2026-10-18: *«que el usuario pudiera ver esas 10 más o lo que salga allí, que sea más interactuable»* —
 * «+21 más» despliega TODA la lista (con su propio desplazamiento): tocar una canción reproduce desde ahí y la ✕ la
 * deja fuera de la lista que se va a guardar.
 *
 * Fila 436 (dueño, 2026-10-18): *«que así como muestra el primer resultado, en esas mismas tarjetas pueda deslizar a
 * ver la segunda opción»* + *«que se puedan ver las portadas de las canciones en el listado»* + *«la siento básica»*.
 * La tarjeta es ahora un carrusel de dos páginas (esta lista / otra opción, que se busca al llegar a ella), cada fila
 * lleva su portada y la cabecera muestra un apilado con las tres primeras.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AuraMusicRequestResultCard(
    last: LastMusicRequest,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismiss: () -> Unit,
    onNeedAlternate: () -> Unit,
    onSaveAlternate: () -> Unit,
    contextForAlternate: () -> String?,
    tv: Boolean,
) {
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 2 })
    // La segunda opción se busca SOLO cuando se llega a ella (red y batería: la mayoría de las veces no se pide).
    LaunchedEffect(pagerState.currentPage, last.contextId) {
        if (pagerState.currentPage == 1) onNeedAlternate()
    }
    // Dueño (2026-10-18, cuarta ronda): *«me enseñas las playlist que creo grandes o pequeñas… que las animaciones
    // sean fluidas»*. Grande = portadas y filas amplias; pequeña = la lista compacta de siempre. El cambio ANIMA
    // (tamaño de portadas con un muelle y la altura de la tarjeta con animateContentSize), no salta.
    var big by rememberSaveable { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.animateContentSize(animationSpec = REQUEST_CARD_SPRING),
    ) {
        AuraGlassSegmented(
            labels = listOf(
                stringResource(R.string.music_request_size_small),
                stringResource(R.string.music_request_size_big),
            ),
            selected = if (big) 1 else 0,
            onSelect = { ActionLog.tap(ActionId.REQ_SIZE); big = it == 1 },
        )
        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            pageSpacing = 12.dp,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            if (page == 0) {
                AuraMusicRequestOptionOne(last = last, big = big, onSave = onSave, onRemoveSong = onRemoveSong, onDismiss = onDismiss)
            } else {
                AuraMusicRequestOptionTwo(last = last, big = big, onSave = onSaveAlternate, contextForAlternate = contextForAlternate)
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
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (selected) AuraPalette.Teal else AuraPalette.OnGroundFaint),
                )
            }
        }
        if (tv) {
            // T9: a remote cannot swipe — the other option, and back, is one OK away, named by the page it goes to.
            val scope = rememberCoroutineScope()
            val toOther = pagerState.currentPage == 0
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                AuraChip(
                    text = if (toOther) {
                        stringResource(R.string.music_request_other_option_title, last.title)
                    } else {
                        stringResource(R.string.music_request_playing_title, last.title)
                    },
                    selected = false,
                    onClick = {
                        ActionLog.tap(ActionId.REQ_OTHER_OPTION)
                        scope.launch { pagerState.animateScrollToPage(if (toOther) 1 else 0) }
                    },
                )
            }
        } else if (pagerState.currentPage == 0) {
            Text(
                text = stringResource(R.string.music_request_swipe_hint),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundFaint,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/**
 * Owner 2026-12-18 («que Pedir música te diga en una línea lo que entendió»): «Entendí: Salsa · 1980–1989 · sin en vivo · sin
 * Marc Anthony», in the user's language. Null when the request named nothing a reader could take («algo para el carro»).
 */
@Composable
internal fun musicRequestUnderstoodLine(u: iad1tya.echo.music.playlistimport.MusicRequestUnderstood?): String? {
    if (u == null || u.isEmpty) return null
    val parts = buildList {
        addAll(u.styles)
        if (u.christian) add(stringResource(R.string.music_request_understood_christian))
        if (u.secular) add(stringResource(R.string.music_request_understood_secular))
        u.likeArtist?.let { add(stringResource(R.string.music_request_understood_like, it)) }
        u.language?.let { code ->
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            add(java.util.Locale(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) })
        }
        u.years?.let { add(iad1tya.echo.music.playlistimport.MusicRequestUnderstood.years(it)) }
        when (u.era) {
            iad1tya.echo.music.playlistimport.MusicRequestIntent.Era.OLD -> add(stringResource(R.string.music_request_understood_old))
            iad1tya.echo.music.playlistimport.MusicRequestIntent.Era.NEW -> add(stringResource(R.string.music_request_understood_new))
            null -> Unit
        }
        if (u.best) add(stringResource(R.string.music_request_understood_best))
        when (u.live) {
            iad1tya.echo.music.playlistimport.MusicRequestLive.Pref.LIVE -> add(stringResource(R.string.music_request_understood_live))
            iad1tya.echo.music.playlistimport.MusicRequestLive.Pref.NO_LIVE -> add(stringResource(R.string.music_request_understood_no_live))
            null -> Unit
        }
        u.excluded.forEach { add(stringResource(R.string.music_request_understood_without, it)) }
        u.count?.let { add(pluralStringResource(R.plurals.n_song, it, it)) }
    }
    return stringResource(R.string.music_request_understood, parts.joinToString(" · "))
}

/** La cabecera de una opción: el apilado de portadas, el título y cuántas canciones. */
@Composable
private fun AuraMusicRequestOptionHeader(
    title: String,
    songs: List<MediaMetadata>,
    big: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier) {
        AuraRequestCoverStack(songs, big)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
            )
        }
        trailing?.invoke()
    }
}

/** Las tres primeras portadas, apiladas y un poco solapadas (la 1.ª encima). */
@Composable
private fun AuraRequestCoverStack(songs: List<MediaMetadata>, big: Boolean) {
    val covers = songs.take(3)
    if (covers.isEmpty()) return
    // Springs on the size only while the toggle moves; at rest nothing animates (no per-frame work).
    val cover by animateDpAsState(if (big) 84.dp else 44.dp, REQUEST_SIZE_SPRING, label = "request-cover-stack")
    val step = cover * (16f / 44f)
    Box(modifier = Modifier.size(width = cover + step * (covers.size - 1), height = cover)) {
        covers.indices.reversed().forEach { i ->
            val song = covers[i]
            AuraCover(
                thumbnailUrl = song.thumbnailUrl,
                size = cover,
                seed = song.id,
                shape = RoundedCornerShape(10.dp),
                decodeTo = 256,
                modifier = Modifier
                    .offset(x = step * i)
                    .border(2.dp, AuraPalette.SurfaceFill, RoundedCornerShape(10.dp)),
            )
        }
    }
}

/** Una fila de canción con su portada (fila 436). */
@Composable
private fun AuraRequestSongRow(
    song: MediaMetadata,
    big: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    reason: iad1tya.echo.music.playlistimport.MusicRequestReason? = null,
) {
    // Row 897: TV remote — ring on the row, and the ✕ in [trailing] reached by key (it sits inside the row's focus target).
    val tvTrailing = if (trailing != null) rememberTvRowTrailingFocus() else null
    val layoutDirection = LocalLayoutDirection.current
    // T9: in the TV's panel the focused row is the TV menu's (white plate, dark ink) instead of the ring.
    val tvMenuFocus = rememberTvMenuRowFocus()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .let { if (tvMenuFocus != null) it.tvMenuRowPlate(tvMenuFocus, RoundedCornerShape(10.dp)) else it.auraTvRing(RoundedCornerShape(10.dp)) }
            .tvRowTrailingKeys(tvTrailing, layoutDirection)
            .tvRowTarget(tvTrailing)
            .clip(RoundedCornerShape(10.dp))
            .auraClickableInternal(onClick = onClick, contentDescription = song.title)
            .padding(vertical = 4.dp),
    ) {
        val cover by animateDpAsState(if (big) 64.dp else 44.dp, REQUEST_SIZE_SPRING, label = "request-row-cover")
        AuraCover(
            thumbnailUrl = song.thumbnailUrl,
            size = cover,
            seed = song.id,
            shape = RoundedCornerShape(8.dp),
            decodeTo = 192,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = AuraType.RowSubtitle,
                color = tvMenuRowInk(tvMenuFocus, AuraPalette.OnGround),
                maxLines = if (big) 2 else 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = musicRequestArtistLine(song, reason),
                style = AuraType.MiniArtist,
                color = tvMenuRowInk(tvMenuFocus, AuraPalette.OnGroundMuted),
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
        if (trailing != null) TvRowTrailingSlot(tvTrailing, 10.dp, trailing)
    }
}

/** El fondo de una opción: un degradado sutil del color del tema (lo que separa una tarjeta que invita de una fila más). */
private fun Modifier.auraRequestOptionSurface(): Modifier =
    this
        .fillMaxWidth()
        // Antes del fondo: la tarjeta crece/encoge con su contenido (grande/pequeña, «+N más») sin saltos.
        .animateContentSize(animationSpec = REQUEST_CARD_SPRING)
        .clip(RoundedCornerShape(AuraGlassCorner))
        .background(AuraPalette.SurfaceFill)
        .border(1.dp, AuraPalette.SurfaceLine, RoundedCornerShape(AuraGlassCorner))
        .padding(horizontal = 14.dp, vertical = 12.dp)

@Composable
private fun AuraMusicRequestOptionOne(
    last: LastMusicRequest,
    big: Boolean,
    onSave: () -> Unit,
    onRemoveSong: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.auraRequestOptionSurface(),
    ) {
        AuraMusicRequestOptionHeader(
            title = stringResource(R.string.music_request_playing_title, last.title),
            songs = last.songs,
            big = big,
            trailing = {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .auraTvRing(RoundedCornerShape(50), scaleFocused = 1.06f)
                        .clip(RoundedCornerShape(50))
                        .auraClickableInternal(
                            onClick = { ActionLog.tap(ActionId.REQ_DISMISS); onDismiss() },
                            contentDescription = stringResource(R.string.close),
                        )
                        .auraButtonName(stringResource(R.string.close)),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = AuraPalette.OnGroundFaint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
        musicRequestUnderstoodLine(last.understood)?.let { line ->
            Text(text = line, style = AuraType.MiniArtist, color = AuraPalette.OnGroundFaint, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        // El filtro no pudo cumplirse del todo: se dice, en vez de mezclar en silencio lo que no encaja.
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
        val shown = if (expanded) last.songs else last.songs.take(3)
        // Desplegada, la lista tiene su propio alto máximo y se desplaza por dentro: la hoja no crece sin fin.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (expanded) Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())
                    else Modifier,
                ),
        ) {
            shown.forEachIndexed { index, song ->
                if (index > 0) AuraGlassDivider(inset = if (big) 74.dp else 54.dp)
                AuraRequestSongRow(
                    song = song,
                    big = big,
                    reason = last.reasons[song.id],
                    onClick = {
                        ActionLog.tap(ActionId.REQ_SONG)
                        // Desde esta canción, con la misma cola y el mismo contexto de la petición.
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
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(32.dp)
                                    .auraTvRing(RoundedCornerShape(50), scaleFocused = 1.06f)
                                    .clip(RoundedCornerShape(50))
                                    .auraClickableInternal(
                                        onClick = { ActionLog.tap(ActionId.REQ_SONG_REMOVE); onRemoveSong(song.id) },
                                        contentDescription = stringResource(R.string.music_request_remove_from_save),
                                    )
                                    .auraButtonName(stringResource(R.string.music_request_remove_from_save)),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.close),
                                    contentDescription = null,
                                    tint = AuraPalette.OnGroundFaint,
                                    modifier = Modifier.size(14.dp),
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
            Text(
                text = if (expanded) {
                    stringResource(R.string.music_request_show_less)
                } else {
                    stringResource(R.string.music_request_show_all, last.songs.size)
                },
                style = AuraType.MiniArtist,
                color = AuraPalette.Teal,
                modifier = Modifier
                    .auraTvRing(AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(onClick = { ActionLog.tap(ActionId.REQ_EDIT); expanded = !expanded })
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        if (expanded && !last.saved) {
            Text(
                text = stringResource(R.string.music_request_edit_hint),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundFaint,
            )
        }
        when {
            last.saved -> Text(
                text = stringResource(R.string.music_request_saved),
                style = AuraType.MiniArtist,
                color = AuraPalette.Teal,
            )
            last.fillRunning -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = AuraPalette.Teal,
                )
                Text(
                    text = stringResource(R.string.music_request_filling),
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                )
            }
            else -> AuraChip(
                text = stringResource(R.string.music_request_save),
                selected = false,
                onClick = { ActionLog.tap(ActionId.REQ_SAVE); onSave() },
            )
        }
    }
}

/** La segunda opción (fila 436): otra lista para la misma petición, que se busca al llegar a esta página. */
@Composable
private fun AuraMusicRequestOptionTwo(
    last: LastMusicRequest,
    big: Boolean,
    onSave: () -> Unit,
    contextForAlternate: () -> String?,
) {
    val playerConnection = LocalPlayerConnection.current
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.auraRequestOptionSurface(),
    ) {
        when (val alt = last.alternate) {
            is AlternateOption.Ready -> {
                AuraMusicRequestOptionHeader(
                    title = stringResource(R.string.music_request_other_option_title, last.title),
                    songs = alt.songs,
                    big = big,
                )
                alt.songs.take(8).forEachIndexed { index, song ->
                    if (index > 0) AuraGlassDivider(inset = if (big) 74.dp else 54.dp)
                    AuraRequestSongRow(
                        song = song,
                        big = big,
                        reason = last.reasons[song.id],
                        onClick = {
                            ActionLog.tap(ActionId.REQ_ALT_SONG)
                            val contextId = contextForAlternate() ?: return@AuraRequestSongRow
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
                if (alt.songs.size > 8) {
                    Text(
                        text = stringResource(R.string.music_request_other_option_more, alt.songs.size - 8),
                        style = AuraType.MiniArtist,
                        color = AuraPalette.OnGroundFaint,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AuraChip(
                        text = stringResource(R.string.music_request_play_option),
                        selected = true,
                        onClick = {
                            ActionLog.tap(ActionId.REQ_ALT_PLAY)
                            val contextId = contextForAlternate() ?: return@AuraChip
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
                        Text(
                            text = stringResource(R.string.music_request_saved),
                            style = AuraType.MiniArtist,
                            color = AuraPalette.Teal,
                        )
                    } else {
                        AuraChip(text = stringResource(R.string.music_request_save), selected = false, onClick = { ActionLog.tap(ActionId.REQ_ALT_SAVE); onSave() })
                    }
                }
            }
            AlternateOption.Empty -> Text(
                text = stringResource(R.string.music_request_other_option_empty),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
            )
            // NotAsked se ve un instante, hasta que el efecto de la tarjeta la pide: mismo aspecto que cargando.
            AlternateOption.Loading, AlternateOption.NotAsked -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 18.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = AuraPalette.Teal,
                )
                Text(
                    text = stringResource(R.string.music_request_other_option_loading),
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                )
            }
        }
    }
}

/** Muelle de los tamaños (portadas): rápido pero sin rebote, para que grande ↔ pequeña se sienta fluido. */
private val REQUEST_SIZE_SPRING = spring<Dp>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** Muelle del alto de las tarjetas: el mismo carácter, sobre `IntSize`. */
private val REQUEST_CARD_SPRING = spring<androidx.compose.ui.unit.IntSize>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMediumLow,
)

/** Row 1294: the card's song row and its height spring, for the full-screen page ([AuraMusicRequestPortadaPage]). */
@Composable
internal fun AuraMusicRequestSongRow(
    song: MediaMetadata,
    big: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    reason: iad1tya.echo.music.playlistimport.MusicRequestReason? = null,
) = AuraRequestSongRow(song = song, big = big, onClick = onClick, trailing = trailing, reason = reason)

/**
 * Owner 2026-12-22 («decir por qué eligió cada canción»): the artist, then why the song is there for this listener
 * ([iad1tya.echo.music.playlistimport.MusicRequestReason]): «Marc Anthony · Nueva para ti».
 */
@Composable
internal fun musicRequestArtistLine(song: MediaMetadata, reason: iad1tya.echo.music.playlistimport.MusicRequestReason?): String {
    val artist = song.artists.firstOrNull()?.name.orEmpty()
    val why = when (reason) {
        iad1tya.echo.music.playlistimport.MusicRequestReason.PLAYED -> stringResource(R.string.music_request_reason_played)
        iad1tya.echo.music.playlistimport.MusicRequestReason.KNOWN_ARTIST -> stringResource(R.string.music_request_reason_known_artist)
        iad1tya.echo.music.playlistimport.MusicRequestReason.NEW_TO_YOU -> stringResource(R.string.music_request_reason_new)
        null -> return artist
    }
    return if (artist.isBlank()) why else "$artist · $why"
}

internal val AuraMusicRequestCardSpring = REQUEST_CARD_SPRING

/** Una sugerencia: su texto y, si lo lleva, el dato que se mete en él (el artista que suena). */
internal class MusicRequestSuggestion(val res: Int, val arg: String? = null)

/**
 * Owner 2026-12-22 («ajustar la lista sin empezar de cero», «cambiar el rumbo con un toque»): the follow-ups offered under a result.
 * Each one is sent as typed and read with the request on screen ([iad1tya.echo.music.playlistimport.MusicRequestRefine]): the list
 * changes and the song playing goes on.
 */
internal fun musicRequestRefinements(currentArtist: String?, last: LastMusicRequest): List<MusicRequestSuggestion> = buildList {
    // «Más movida» / «Más tranquila» only where a mood really changes the search ([MusicRequestRefine.offersMood]).
    if (iad1tya.echo.music.playlistimport.MusicRequestRefine.offersMood(last.typed, last.oneArtist)) {
        add(MusicRequestSuggestion(R.string.music_request_refine_upbeat))
        add(MusicRequestSuggestion(R.string.music_request_refine_calm))
    }
    add(MusicRequestSuggestion(R.string.music_request_refine_hits))
    add(MusicRequestSuggestion(R.string.music_request_refine_newer))
    currentArtist?.let { add(MusicRequestSuggestion(R.string.music_request_refine_artist, it)) }
}

/**
 * Las sugerencias de la hoja: son descripciones de MOMENTO ("para estudiar", "para el gimnasio") en vez de
 * géneros, porque es lo que esta función hace mejor que la búsqueda normal — un género ya se busca
 * escribiéndolo.
 *
 * Personales primero (el momento del día y, si suena algo, «algo parecido a <artista>»), y después seis del
 * fondo, al azar. Se calcula UNA vez por apertura de la hoja (`remember`): las chips no cambian de sitio
 * mientras se miran.
 */
internal fun musicRequestSuggestions(currentArtist: String?): List<MusicRequestSuggestion> {
    val hour = java.time.LocalTime.now().hour
    val timeOfDay = when (hour) {
        in 5..11 -> R.string.music_request_suggestion_morning
        in 12..18 -> R.string.music_request_suggestion_afternoon
        else -> R.string.music_request_suggestion_night
    }
    val personal = buildList {
        currentArtist?.let { add(MusicRequestSuggestion(R.string.music_request_suggestion_like_artist, it)) }
        add(MusicRequestSuggestion(timeOfDay))
    }
    val pool = listOf(
        R.string.music_request_suggestion_study,
        R.string.music_request_suggestion_gym,
        R.string.music_request_suggestion_sleep,
        R.string.music_request_suggestion_drive,
        R.string.music_request_suggestion_party,
        R.string.music_request_suggestion_focus,
        R.string.music_request_suggestion_rain,
        R.string.music_request_suggestion_sunday,
        R.string.music_request_suggestion_cleaning,
        R.string.music_request_suggestion_throwback,
        R.string.music_request_suggestion_deepcuts,
        R.string.music_request_suggestion_worship,
        R.string.music_request_suggestion_new,
    ).shuffled().take(6).map { MusicRequestSuggestion(it) }
    return personal + pool
}

/**
 * How much of the window's height the body of the sheet may take before it scrolls. Below 1 so the sheet never reaches under the
 * status bar; the wide card is capped at 0.80 by its own host ([AuraWideWindowMaxHeightFraction]), and the body takes whatever
 * that leaves after the card's top margin (the column hands each child the room the previous ones left).
 */
private const val MUSIC_REQUEST_BODY_MAX_HEIGHT_FRACTION = 0.9f

/** Silence after the last recognised phrase before a dictated request is sent (the dialog also has «OK»). */
// Row 611 (owner 2026-10-31: «el micrófono de Pedir música es lento»): the request was sent 2.5 s after the LAST word. 1.6 s still rides over a
// breath between phrases (the recognizer is restarted at every pause, see DICTATION_RESTART_DELAY_MS) and «Listo» sends at once.
internal const val MUSIC_REQUEST_DICTATION_SETTLE_MS = 1_600L

/** The queue [playing] is the list of the request [contextId], or its second option (`:alt`, [MusicRequestViewModel.contextForAlternate]). */
internal fun musicRequestPlaysList(contextId: String, playing: String?): Boolean = playing == contextId || playing == "$contextId:alt"

/** Owner 2026-12-22: the words of the request shown fixed its filter («algo diferente»), so a chip does not move over it. */
internal fun musicRequestChipFixed(
    last: iad1tya.echo.music.viewmodels.LastMusicRequest?,
    working: Boolean,
    field: String,
): Boolean = !working && last?.fixedFocus == true && (field.isBlank() || field.trim() == last.typed || field.trim() == last.said)

/**
 * Owner 2026-12-22 («si después de pedir música toco el filtro y lo cambio, la lista tiene que volver a recargarse en base a lo que
 * cambié»): the text to ask again when the filter changes under a result asked with another one, or null: no result, a search under
 * way (the caller asks once it ends), the same filter, words that fix the filter themselves, or another request being typed in [field].
 */
internal fun musicRequestRefocus(
    last: iad1tya.echo.music.viewmodels.LastMusicRequest?,
    working: Boolean,
    focus: MusicRequestFocus,
    field: String,
): String? = last?.takeIf {
    !working && !it.fixedFocus && it.chip != focus && it.typed.isNotBlank() &&
        (field.isBlank() || field.trim() == it.typed || field.trim() == it.said)
}?.typed

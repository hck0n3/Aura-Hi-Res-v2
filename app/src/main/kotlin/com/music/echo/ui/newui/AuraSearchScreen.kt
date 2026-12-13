package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.ime
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavController
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.utils.YouTubeUrlParser
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalIsPlayerExpanded
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.PauseSearchHistoryKey
import iad1tya.echo.music.constants.SearchSource
import iad1tya.echo.music.constants.SearchSourceKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LiveSearchViewModel
import iad1tya.echo.music.viewmodels.OnlineSearchSuggestionViewModel
import timber.log.Timber
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import iad1tya.echo.music.ui.utils.auraTvRing

/**
 * # Buscar — "Interfaz nueva"
 *
 * The fourth full screen of the redesign and, with Inicio, the most-visited one: it is a bottom-bar
 * tab that had never been rebuilt at all ("cuando toco el botón de inicio y paso al de buscar no me
 * sale personalizado").
 *
 * ## The classic Buscar is FOUR files, not one
 *  · `SearchScreen.kt` — the tab itself: the search bar, the mic, the biblioteca/en-línea source
 *    toggle, and three content tabs (Explorar / Sugerencias / Álbum).
 *  · `OnlineSearchScreen.kt` — the panel that replaces those tabs while the bar is active: search
 *    history (with a per-row delete), YouTube's own query suggestions, and the "mejor resultado"
 *    items. Rebuilt as [AuraOnlineSearchSuggestions].
 *  · `LocalSearchScreen.kt` — the same panel when the source is the LIBRARY: filter chips and live
 *    database results. Rebuilt as [AuraLocalSearchResults].
 *  · `OnlineSearchResult.kt` — the RESULTS route (`search/{query}`), with its own bar and its eight
 *    filter chips. Rebuilt as [AuraSearchResultScreen].
 *
 * All four are presentation only. The queries, the debounce, the link parsing, the history writes and
 * the podcast search all stay in `OnlineSearchSuggestionViewModel`, `LocalSearchViewModel`,
 * `OnlineSearchViewModel`, `MoodAndGenresViewModel`, `ExploreViewModel` and `SuggestionsViewModel` —
 * the same instances the classic screens use, so a fix lands once.
 *
 * ## What is deliberately different
 *  · **The source toggle is not drawn while "Modo sin conexión" is on.** The classic still draws it
 *    there and tapping it flips `SearchSourceKey` while `effectiveSource` stays LOCAL — a control that
 *    visibly changes nothing. Offline, the new bar shows a non-interactive [AuraIcons.CloudOff]
 *    marker instead; the stored preference is untouched and the toggle returns the moment offline mode
 *    is switched off.
 *  · **The field is focused when the panel opens.** The classic builds a `FocusRequester`, never
 *    attaches it to anything and then calls `requestFocus()` inside a `try/catch` that always throws —
 *    i.e. its "focus on first launch" has never worked. Rather than resurrect a behaviour nobody has
 *    ever seen, the new bar focuses the field when the user opens the panel, which is when a keyboard
 *    is actually wanted.
 */
@Composable
fun AuraSearchScreen(
    navController: NavController,
    pureBlack: Boolean,
) {
    val database = LocalDatabase.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val isPlayerExpanded = LocalIsPlayerExpanded.current
    val playerConnection = LocalPlayerConnection.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    var searchSource by rememberEnumPreference(SearchSourceKey, SearchSource.ONLINE)
    // "Modo sin conexión" forces the entry to the local database and never hits the network — the same
    // term the classic screen computes, read from the same key.
    // Manual **o** automático sin red (punto 4, 2026-09-17): las dos cosas atan la búsqueda a la base
    // local, porque sin red una búsqueda en línea solo puede dar un error.
    val offlineMode = rememberOfflineState().offline
    val effectiveSource = if (offlineMode) SearchSource.LOCAL else searchSource
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    // Row 1110 (owner 2026-12-12, «C · Dial»): the phone's Buscar with the new design — icon dials, groups, small capitals.
    val dialPhone = rememberAuraSearchDialPhone()
    // Row 976 (review 2026-12-12): while the keyboard is up, «Buscar en» and the RECIENTES group would push the genres under it;
    // then the source is the tag in the field and the history the one chip row above the content, as before «C · Dial».
    val imeInsets = WindowInsets.ime
    val imeDensity = LocalDensity.current
    // Only the up/down flip recomposes, not every frame of the keyboard's slide.
    val imeUp by remember(imeInsets, imeDensity) { derivedStateOf { imeInsets.getBottom(imeDensity) > 0 } }
    val dialPlates = dialPhone && !imeUp

    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    // Row 976 (owner 2026-12-06: «se abre el teclado automático y está bien pero se oculta el contenido… sus géneros»):
    // the field being focused no longer hides the page. The chips and the tab content stay under the open keyboard until
    // something is typed; only a non-empty query brings the suggestions/results panel, and clearing it brings them back.
    val showSearchPanel = searchActive && query.text.isNotEmpty()
    // Row 977: a pasted link keeps the panel that resolves it; anything else shows results while typing.
    val pastedLink = remember(query.text) { YouTubeUrlParser.parse(query.text) != null }
    // Row 976: an empty query takes the panel out of the screen before it can hand "" to its view model (scoped to this
    // screen, it outlives the panel), so the screen does it: the old query's work stops and the next text never opens on it.
    val liveSearchViewModel: LiveSearchViewModel = hiltViewModel()
    val linkSuggestionViewModel: OnlineSearchSuggestionViewModel = hiltViewModel()
    LaunchedEffect(query.text.isEmpty()) {
        if (query.text.isEmpty()) {
            liveSearchViewModel.query.value = ""
            linkSuggestionViewModel.query.value = ""
        }
    }

    val closePanel = {
        searchActive = false
        keyboardController?.hide()
        focusManager.clearFocus()
    }

    val onSearch: (String) -> Unit = { searchQuery ->
        focusManager.clearFocus()
        keyboardController?.hide()
        auraRunSearch(
            rawQuery = searchQuery,
            playerConnection = playerConnection,
            navController = navController,
            database = database,
            scope = coroutineScope,
            offlineMode = offlineMode,
            pauseSearchHistory = pauseSearchHistory,
            navigateToResults = { encoded -> navController.navigate("search/$encoded") },
        )
    }

    var voiceFilled by remember { mutableStateOf(false) }
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken ->
            query = TextFieldValue(spoken, TextRange(spoken.length))
        },
        // Owner 2026-12-12: «cuando busco por voz los resultados… no son los mismos que cuando busco por texto ni el mismo
        // diseño». The spoken text lands in the field like typed text, so the same live panel answers it (row 977).
        onResult = { spoken ->
            query = TextFieldValue(spoken, TextRange(spoken.length))
            if (searchActive) {
                keyboardController?.hide()
            } else {
                // Review of row 1085: opening the field asks for its focus (row 204), which would bring the keyboard back over
                // what was just dictated; the effect below drops that focus once.
                voiceFilled = true
                searchActive = true
            }
        },
    )

    // Closing the panel with Atrás instead of leaving the tab — the classic bar's back arrow does the
    // same thing, this only adds the system gesture to it. Row 976: a typed query is cleared first (the tab content
    // comes back, the keyboard is left as it is); with the field empty, Atrás closes the field as before.
    BackHandler(enabled = searchActive) {
        if (query.text.isNotEmpty()) query = TextFieldValue("") else closePanel()
    }

    LaunchedEffect(searchActive) {
        if (searchActive) runCatching { focusRequester.requestFocus() }
        if (voiceFilled) {
            voiceFilled = false
            focusManager.clearFocus()
        }
    }

    // Owner directive 2026-09-04: tapping the Buscar tab of the bottom bar must land with the
    // keyboard OPEN and ready to type. Reuses the already-proven false→true path (the one the
    // magnifier tap takes) instead of seeding searchActive=true: the initial composition runs
    // before the FocusRequester is attached on the first frame, so seeding true would have the
    // requestFocus silently swallowed — no keyboard (the classic screen's never-worked focus all
    // over again, see the header note). This also re-arms on every tab re-entry (restoreState),
    // which is exactly "every time I land on Buscar, keyboard ready".
    LaunchedEffect(Unit) {
        searchActive = true
    }

    // HALLAZGO-049: seeded with the now-playing cover so Buscar follows the artwork live (owner:
    // palette on ALL screens); falls back to the brand bloom when nothing plays. The render dims
    // the bloom on the denser screens.
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)

    // Row 1110: «Buscar en» and «RECIENTES» open each tab's list on the dial phone (they scroll away with it, row 976).
    val dialHeader: @Composable (Modifier) -> Unit = { headerModifier ->
        AuraSearchDialHeader(
            offlineMode = offlineMode,
            sourceIsLocal = effectiveSource == SearchSource.LOCAL,
            onSource = { local -> searchSource = if (local) SearchSource.LOCAL else SearchSource.ONLINE },
            showSource = !imeUp,
            showRecents = query.text.isEmpty() && !pauseSearchHistory && !imeUp,
            viewModel = linkSuggestionViewModel,
            onSearch = { picked ->
                query = TextFieldValue(picked, TextRange(picked.length))
                searchActive = true
                onSearch(picked)
                if (!offlineMode) closePanel()
            },
            modifier = headerModifier,
        )
    }

    val currentInsets = LocalPlayerAwareWindowInsets.current
    val topInsetOnly = remember(currentInsets) { currentInsets.only(WindowInsetsSides.Top) }
    // The header + bar + chips consume the top inset themselves; the body must not reserve it again.
    val bodyInsets = remember(currentInsets) {
        object : WindowInsets {
            override fun getLeft(density: Density, layoutDirection: LayoutDirection) =
                currentInsets.getLeft(density, layoutDirection)

            override fun getTop(density: Density) = 0

            override fun getRight(density: Density, layoutDirection: LayoutDirection) =
                currentInsets.getRight(density, layoutDirection)

            override fun getBottom(density: Density) = currentInsets.getBottom(density)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                // Pure black is a real user setting: drop the ground AND the bloom rather than paint
                // black over a bloom computed for nothing (same rule as the new Cola).
                if (pureBlack) Modifier.background(Color.Black)
                else Modifier.auraScreenBackground(bloom, intensity = 0.40f)
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(topInsetOnly),
        ) {
            if (rememberAuraNewHomeScale() != null && auraHasTopActions()) {
                AuraBitChordSearchHeader(stringResource(R.string.search))
            } else {
            AuraScreenHeader(
                title = stringResource(R.string.search),
                trailing = { AuraTopActions() },
                collapseTrailing = true,
                glassActions = true,
            )
            }

            AuraSearchInputBar(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(
                    when (effectiveSource) {
                        SearchSource.LOCAL -> R.string.search_library
                        SearchSource.ONLINE -> R.string.search_yt_music
                    }
                ),
                active = searchActive,
                onLeadingClick = {
                    if (searchActive) {
                        query = TextFieldValue("")
                        closePanel()
                    } else {
                        searchActive = true
                    }
                },
                onSubmit = {
                    onSearch(query.text)
                    // Offline: keep the panel open so the live library results stay visible.
                    if (!offlineMode) closePanel()
                },
                onClear = { query = TextFieldValue("") },
                onVoice = voice.launch,
                voiceActive = voice.active,
                offlineMode = offlineMode,
                sourceIsLocal = effectiveSource == SearchSource.LOCAL,
                onToggleSource = {
                    searchSource = if (searchSource == SearchSource.ONLINE) {
                        SearchSource.LOCAL
                    } else {
                        SearchSource.ONLINE
                    }
                },
                focusRequester = focusRequester,
                onFieldTap = { searchActive = true },
                solid = rememberAuraNewHomeScale() != null,
                showSource = !dialPlates || query.text.isNotEmpty(),
                sourceTag = dialPhone,
            )

            // Row 976 follow-up (owner 2026-12-06: «haz que el historial se adapte mejor para que… el usuario sepa que allí hay más
            // cosas»): with the field empty the recent searches are back as ONE row of chips, so the tabs stay above the keyboard.
            // A tap runs the search as a typed history row does; offline it fills the field so the offline panel shows it.
            AuraRecentSearchesStrip(
                visible = query.text.isEmpty() && !pauseSearchHistory,
                viewModel = linkSuggestionViewModel,
                onSearch = { picked ->
                    query = TextFieldValue(picked, TextRange(picked.length))
                    searchActive = true
                    onSearch(picked)
                    if (!offlineMode) closePanel()
                },
                inContent = dialPlates,
            )

            AnimatedVisibility(
                visible = !showSearchPanel,
                enter = expandVertically(animationSpec = AuraMotion.intSize) +
                    fadeIn(animationSpec = AuraMotion.float),
                exit = shrinkVertically(animationSpec = AuraMotion.intSize) +
                    fadeOut(animationSpec = AuraMotion.float),
            ) {
                val selectTab: (Int) -> Unit = { index ->
                    when (index) {
                        0 -> ActionLog.tap(ActionId.SEARCH_TAB_EXPLORE)
                        1 -> ActionLog.tap(ActionId.SEARCH_TAB_SUGGESTIONS)
                        else -> ActionLog.tap(ActionId.SEARCH_TAB_ALBUMS)
                    }
                    selectedTabIndex = index
                }
                if (dialPhone) {
                    AuraSearchIconDial(
                        cells = auraSearchDialTabs().map { (icon, labelRes) -> icon to stringResource(labelRes) },
                        selected = selectedTabIndex,
                        onSelect = selectTab,
                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 2.dp),
                    )
                } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter, vertical = 2.dp),
                ) {
                    auraSearchTabs().forEachIndexed { index, labelRes ->
                        AuraChip(
                            glass = true,
                            text = stringResource(labelRes),
                            selected = selectedTabIndex == index,
                            onClick = { selectTab(index) },
                        )
                    }
                }
                }
            }

            // 🔴 "Pedir música" se MUDÓ A INICIO (dueño, 2026-09-17: *"el apartado de pedir música lo
            // quiero en el apartado de inicio, así como YouTube Music, y una apariencia a ese estilo
            // también"*). Aquí estuvo una versión con un campo de texto suelto que él describió como
            // *"muy básico"*, y con razón: un `OutlinedTextField` con un botón de play no se parece en
            // nada a lo que YouTube Music pone en su pantalla de inicio. Ver [AuraMusicRequestCard].

            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides bodyInsets) {
                Box(Modifier.fillMaxSize()) {
                    if (showSearchPanel) {
                        when (effectiveSource) {
                            // Offline (owner 2026-10-20): the panel searches ONLY what plays with no network — downloads,
                            // complete cache copies, exports and the downloaded albums/lists — never the whole library,
                            // whose other songs would fail on tap. Online + "Biblioteca" keeps the library search.
                            SearchSource.LOCAL -> if (offlineMode) {
                                AuraOfflineSearchResults(
                                    query = query.text,
                                    navController = navController,
                                    onDismiss = { closePanel() },
                                )
                            } else {
                                AuraLocalSearchResults(
                                    query = query.text,
                                    navController = navController,
                                    onDismiss = { closePanel() },
                                )
                            }

                            // Row 977 (owner 2026-12-06: «mientras escribo debe comportarse como la búsqueda de Levyra»): typed
                            // text shows results while typing; a pasted link keeps the panel that opens what it points to.
                            SearchSource.ONLINE -> if (pastedLink) {
                                AuraOnlineSearchSuggestions(
                                    query = query.text,
                                    onQueryChange = { query = it },
                                    navController = navController,
                                    onSearch = { picked ->
                                        onSearch(picked)
                                        if (!offlineMode) closePanel()
                                    },
                                    onDismiss = { closePanel() },
                                    viewModel = linkSuggestionViewModel,
                                )
                            } else {
                                AuraLiveSearchResults(
                                    query = query.text,
                                    onQueryChange = { query = it },
                                    navController = navController,
                                    onSearch = { picked ->
                                        query = TextFieldValue(picked, TextRange(picked.length))
                                        onSearch(picked)
                                        if (!offlineMode) closePanel()
                                    },
                                    viewModel = liveSearchViewModel,
                                )
                            }
                        }
                    } else {
                        // Row 976: the content now sits under an open keyboard. Touching it (a scroll, a genre, a
                        // category sheet) closes the empty field — the keyboard goes and the next Atrás leaves Buscar instead
                        // of only dropping the focus; observed on the Initial pass without consuming (row 825's pattern), so
                        // the same tap still opens the genre.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(keyboardController) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                        closePanel()
                                    }
                                },
                        ) {
                            CompositionLocalProvider(LocalAuraSearchDialHeader provides if (dialPhone) dialHeader else null) {
                            when (selectedTabIndex) {
                                0 -> AuraExploreTab(navController)
                                1 -> AuraTrendingTab(navController)
                                else -> AuraNewAlbumsTab(navController)
                            }
                            }
                        }
                    }
                }
            }
        }
    }

    // Same keyboard hygiene as the classic screen: never leave a keyboard up behind the expanded
    // player, and drop focus when the app is backgrounded.
    DisposableEffect(lifecycleOwner, isPlayerExpanded) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (isPlayerExpanded) {
                    keyboardController?.hide()
                    focusManager.clearFocus()
                }

                Lifecycle.Event.ON_PAUSE -> {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (isPlayerExpanded) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * Row 1037 (owner 2026-12-09: «el menú desplegable de donde aparece mi avatar también lo quiero en la búsqueda»): Buscar's header
 * in the new design — its title as before, and on its row the actions pill of Inicio, Novedades and Biblioteca
 * ([AuraBitChordTopActions] in [AuraTopBarActionsPill]). Open, the pill takes the row and the title gives way
 * ([auraBitChordBarTitle]), as on those tabs' bar. The pill keeps the bar's 14 dp edge and gets the same width to open in, so
 * its buttons fit exactly as there; the row keeps the title line's height while it is hidden, so nothing below moves.
 */
@Composable
private fun AuraBitChordSearchHeader(title: String) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        val barWidth = maxWidth
        val titleLine = with(LocalDensity.current) { AuraType.ScreenTitle.lineHeight.toDp() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = SearchPillEdge),
        ) {
            // Row 1135: the account pill at the leading side, the title after it.
            AuraTopBarActionsPill { AuraBitChordTopActions(barWidth = barWidth) }
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = titleLine)
                    .padding(start = AccessoryTitleGap),
                contentAlignment = Alignment.CenterStart,
            ) {
                val shown = auraBitChordBarTitle(title)
                if (shown != null) {
                    Text(
                        text = shown,
                        style = AuraType.ScreenTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
                    )
                }
            }
        }
    }
}

/** The bar's pill edge (AuraFrostedTopBar.kt `BarGutter - TouchSlack`): the pill's outer edge, as on the other tabs. */
private val SearchPillEdge = 14.dp

/** Row 1135: between the account pill, now at the leading side, and Buscar's title. */
private val AccessoryTitleGap = 8.dp

/** The three content tabs of Buscar, in the classic order and with the classic labels. */
private fun auraSearchTabs(): List<Int> = listOf(
    R.string.tab_explore,
    R.string.tab_Suggestions,
    R.string.tab_album,
)

// ── Buscar «C · Dial» (row 1110, owner 2026-12-12) ─────────────────────────────────────────────────

/** Row 1110: the phone's Buscar in the new design (OfflineHome's gate) — never the TV, the car, a tablet or a landscape phone. */
@Composable
internal fun rememberAuraSearchDialPhone(): Boolean {
    val window = auraWindowInfo()
    return rememberAuraNewHomeScale() != null && window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight
}

/** Row 1110: what opens each content tab's list on the dial phone («Buscar en» + «RECIENTES»); null everywhere else. */
internal val LocalAuraSearchDialHeader = compositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/** The chosen cell's fill in Buscar «C · Dial»: the mock's green. */
internal val AuraSearchDialOn = Color(0xFF3E7D70)

/** Buscar's three content tabs as dial cells: Radio's icons-over-labels («Explorar · Tendencias · Álbumes nuevos»). */
private fun auraSearchDialTabs(): List<Pair<Int, Int>> = listOf(
    R.drawable.explore_outlined to R.string.tab_explore,
    R.drawable.trending_up to R.string.trending,
    R.drawable.album to R.string.search_dial_new_albums,
)

/** Radio's category dial ([AuraLiveRadioCategoryDial]) filled solid for Buscar: one icon + label cell per choice, as tabs. */
@Composable
internal fun AuraSearchIconDial(
    cells: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = AuraIconDial(cells.map { (icon, label) -> painterResource(icon) to label }, selected, onSelect, modifier)

/**
 * The same dial for any [Painter] icon: Buscar's above, and the jump dial of the Ajustes pages (row 1113, `Material3SettingsGroup.kt`),
 * whose group names may take [labelLines] lines instead of being cut.
 */
@Composable
internal fun AuraIconDial(
    cells: List<Pair<Painter, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    labelLines: Int = 1,
) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    val cellShape = RoundedCornerShape(AuraGlassCorner - 5.dp)
    // Review 2026-12-12: equal cells while each keeps room for its label; otherwise (six types on a narrow phone, a large
    // font) every cell takes that room and the dial slides sideways, so no label is cut and every cell stays 48 dp or wider.
    BoxWithConstraints(modifier.fillMaxWidth()) {
    val minCell = 66.dp * LocalDensity.current.fontScale
    val share = (maxWidth - 10.dp - 6.dp * (cells.size - 1)) / cells.size
    val equal = share >= minCell
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraSearchSolidFill)
            .then(if (equal) Modifier else Modifier.horizontalScroll(rememberScrollState()))
            .padding(5.dp)
            .selectableGroup(),
    ) {
        cells.forEachIndexed { index, (icon, label) ->
            val on = index == selected
            val ink = if (on) Color.White else AuraPalette.OnGround.copy(alpha = 0.85f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .then(if (equal) Modifier.weight(1f) else Modifier.width(minCell))
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .clip(cellShape)
                    .then(
                        if (on) {
                            Modifier
                                .background(AuraSearchDialOn)
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), cellShape)
                        } else {
                            Modifier
                        },
                    )
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            ) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = AuraType.RowSubtitle.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                    color = ink,
                    textAlign = TextAlign.Center,
                    maxLines = labelLines,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp),
                )
            }
        }
    }
    }
}

/**
 * A group's title in Buscar «C · Dial»: small capitals as Historial's ([AuraHistoryGroupLabel]), with an optional text action
 * on the right («Borrar todo») and an optional › that opens everything of that group (the type's chip).
 */
@Composable
internal fun AuraSearchGroupLabel(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    actionDescription: String? = null,
    labelLines: Int = 1,
) {
    val style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .padding(top = 10.dp, bottom = 2.dp),
    ) {
        Text(
            text = text.uppercase(),
            style = style,
            color = AuraPalette.OnGroundMuted,
            maxLines = labelLines,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .auraClickableInternal(onClick = onAction)
                    .then(if (actionDescription != null) Modifier.semantics { contentDescription = actionDescription } else Modifier)
                    .padding(start = 8.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (onMore != null) {
            AuraIconButton(
                icon = AuraIcons.ChevronRight,
                contentDescription = stringResource(R.string.search_group_see_all, text),
                onClick = onMore,
                size = 16.dp,
                tint = AuraPalette.Teal,
            )
        }
    }
}

/** How far a row's content sits from its plate's edge in Buscar «C · Dial» (the screen's gutter is the plate's). */
internal val AuraSearchPlateInset = 12.dp

/** One row of a Buscar «C · Dial» group: a segment of one solid plate, its rows split by a hairline. */
@Composable
internal fun AuraSearchPlateRow(
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .padding(horizontal = AuraSpacing.Gutter)
            .fillMaxWidth()
            .auraSearchSolidSegment(first = first, last = last, dividerInset = AuraSearchPlateInset),
    ) {
        content()
    }
}

/** «Buscar en» and «RECIENTES» at the top of each content tab on the dial phone (row 1110). */
@Composable
private fun AuraSearchDialHeader(
    offlineMode: Boolean,
    sourceIsLocal: Boolean,
    onSource: (Boolean) -> Unit,
    showSource: Boolean,
    showRecents: Boolean,
    viewModel: OnlineSearchSuggestionViewModel,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showSource && !showRecents) return
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        if (showSource) AuraSearchSourceRow(offlineMode = offlineMode, sourceIsLocal = sourceIsLocal, onSource = onSource)
        if (showRecents) AuraRecentSearchesGroup(viewModel = viewModel, onSearch = onSearch)
    }
}

/**
 * «Buscar en [Aura | Biblioteca]»: the field's source toggle ([SearchSourceKey]) as a plate with a two-way choice. Offline the
 * source is pinned to what plays without a connection, so the choice gives way to «Sin conexión» and says why.
 */
@Composable
private fun AuraSearchSourceRow(
    offlineMode: Boolean,
    sourceIsLocal: Boolean,
    onSource: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Review 2026-12-12: from a 130 % font the choice goes under the title, so neither «Buscar en» nor «Biblioteca» is cut.
    val stacked = LocalDensity.current.fontScale >= 1.3f
    val choice: @Composable () -> Unit = {
        if (offlineMode) {
            Text(
                text = stringResource(R.string.offline_home_title),
                style = AuraType.Chip.copy(fontSize = 13.sp),
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .widthIn(max = 120.dp)
                    .padding(end = 6.dp),
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(AuraShapes.Pill)
                    .background(Color.Black.copy(alpha = 0.22f))
                    .selectableGroup(),
            ) {
                listOf(false to R.string.search_scope_aura, true to R.string.filter_library).forEach { (local, labelRes) ->
                    val on = local == sourceIsLocal
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .heightIn(min = AuraSpacing.MinTouchTarget)
                            .selectable(
                                selected = on,
                                role = Role.RadioButton,
                                onClick = {
                                    if (!on) {
                                        ActionLog.tap(ActionId.SEARCH_SOURCE_TOGGLE)
                                        onSource(local)
                                    }
                                },
                            )
                            .padding(horizontal = 4.dp),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = AuraType.Chip.copy(fontSize = 13.sp),
                            color = if (on) Color.White else AuraPalette.OnGroundMuted,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier
                                .widthIn(max = if (stacked) 200.dp else 104.dp)
                                .clip(AuraShapes.Pill)
                                .then(if (on) Modifier.background(AuraSearchDialOn) else Modifier)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
    val plate = modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(AuraGlassCorner))
        .background(AuraSearchSolidFill)
        .heightIn(min = AuraGlassRowMinHeight)
        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
    if (stacked) {
        Column(plate) {
            Row(verticalAlignment = Alignment.CenterVertically) {

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(AuraShapes.Card)
                .background(AuraSearchDialOn),
        ) {
            AuraIconGlyph(
                icon = when {
                    offlineMode -> AuraIcons.CloudOff
                    sourceIsLocal -> AuraIcons.Library
                    else -> AuraIcons.Cloud
                },
                contentDescription = null,
                size = 18.dp,
                tint = Color.White,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.search_scope_title),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = stringResource(
                    when {
                        offlineMode -> R.string.offline_search_only_offline
                        sourceIsLocal -> R.string.search_scope_library_hint
                        else -> R.string.search_scope_online_hint
                    },
                ),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
            }
            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.CenterEnd) { choice() }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = plate) {

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(AuraShapes.Card)
                .background(AuraSearchDialOn),
        ) {
            AuraIconGlyph(
                icon = when {
                    offlineMode -> AuraIcons.CloudOff
                    sourceIsLocal -> AuraIcons.Library
                    else -> AuraIcons.Cloud
                },
                contentDescription = null,
                size = 18.dp,
                tint = Color.White,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.search_scope_title),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = stringResource(
                    when {
                        offlineMode -> R.string.offline_search_only_offline
                        sourceIsLocal -> R.string.search_scope_library_hint
                        else -> R.string.search_scope_online_hint
                    },
                ),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
            Spacer(Modifier.width(8.dp))
            choice()
        }
    }
}

/**
 * While typing on the dial phone, the source rides in the field as a tag — «Aura» / «Biblioteca», a tap flips it as the
 * «Buscar en» row does — or «Sin conexión», which is not a control: offline pins the source to the library.
 */
@Composable
private fun AuraSearchSourceTag(offlineMode: Boolean, sourceIsLocal: Boolean, onToggleSource: () -> Unit) {
    val label = stringResource(
        when {
            offlineMode -> R.string.offline_home_title
            sourceIsLocal -> R.string.filter_library
            else -> R.string.search_scope_aura
        },
    )
    val action = stringResource(if (sourceIsLocal) R.string.search_online else R.string.search_library)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(max = 112.dp)
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .then(
                if (offlineMode) {
                    Modifier
                } else {
                    Modifier.auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.SEARCH_SOURCE_TOGGLE); onToggleSource() },
                        contentDescription = action,
                    )
                },
            )
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = label,
            style = AuraType.Chip.copy(fontSize = 12.sp),
            color = if (offlineMode || sourceIsLocal) Color.White else AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .clip(AuraShapes.Pill)
                .background(if (offlineMode || sourceIsLocal) AuraSearchDialOn else Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

// ── The bar ───────────────────────────────────────────────────────────────────────────────────────

/** Owner 2026-12-12 («en búsqueda hay mucho cristal»): Buscar's filled surfaces in the new design — no glass hairline. */
internal val AuraSearchSolidFill = Color.White.copy(alpha = 0.10f)

/** True inside Buscar with the new design (owner 2026-12-12, «Todo el contenido»): its chips are solid, not BitChord crystal. */
internal val LocalAuraSearchSolid = staticCompositionLocalOf { false }

/** Buscar's hosts: [LocalAuraSearchSolid] on with the new design (never the TV, the car or the previous design). */
@Composable
internal fun AuraSearchSolidScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAuraSearchSolid provides (rememberAuraNewHomeScale() != null), content = content)
}

/**
 * The render's search field: a `SurfaceFill` card with a hairline, holding every control the classic
 * `SearchBar` carried — leading search/back glyph, the field itself, clear, mic, and the
 * biblioteca/en-línea source toggle.
 */
@Composable
internal fun AuraSearchInputBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    active: Boolean,
    onLeadingClick: () -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onVoice: () -> Unit,
    focusRequester: FocusRequester,
    onFieldTap: () -> Unit,
    modifier: Modifier = Modifier,
    /** True while voice search is opening or listening — pulses the mic. */
    voiceActive: Boolean = false,
    /** The results bar has no source picker — its route is online by definition. */
    showSource: Boolean = true,
    offlineMode: Boolean = false,
    sourceIsLocal: Boolean = false,
    onToggleSource: () -> Unit = {},
    /** Owner 2026-12-12 («hay mucho cristal»): Apple Music's filled field — no glass hairline. */
    solid: Boolean = false,
    /** Row 1110 (Buscar «C · Dial» on the phone): the source as a text tag in the field instead of the cloud/library glyph. */
    sourceTag: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 12.dp)
            .clip(AuraShapes.Card)
            .then(
                when {
                    solid -> Modifier.background(AuraSearchSolidFill)
                    auraBitChordGlass() -> Modifier.auraTopControlGlass(AuraShapes.Card)
                    else -> Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
                },
            )
            .padding(start = 4.dp, end = 4.dp),
    ) {
        AuraIconButton(
            icon = if (active) AuraIcons.ChevronRight else AuraIcons.Search,
            contentDescription = if (active) {
                stringResource(R.string.dismiss)
            } else {
                stringResource(R.string.search)
            },
            onClick = { ActionLog.tap(ActionId.SEARCH_LEADING); onLeadingClick() },
            size = 18.dp,
            tint = AuraPalette.OnGroundMuted,
            // The chevron points BACK when the panel is open — one glyph, rotated, exactly as the
            // library's close control reuses "+" at 45°.
            modifier = Modifier.graphicsLayer { rotationZ = if (active) 180f else 0f },
        )

        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AuraType.RowTitle.copy(color = AuraPalette.OnGround),
                cursorBrush = SolidColor(AuraPalette.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { ActionLog.tap(ActionId.SEARCH_SUBMIT); onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    // Row 897: the field shows the remote's ring like every other control of the bar.
                    .auraTvRing(AuraShapes.Highlight)
                    .focusRequester(focusRequester)
                    // Focusing the field IS opening the panel — no second clickable on top of the
                    // text field, which would swallow the tap that gives it focus in the first place.
                    .onFocusChanged { if (it.isFocused) onFieldTap() },
            )
        }

        if (value.text.isNotEmpty()) {
            AuraIconButton(
                // The render's own close glyph is a "+" turned 45°.
                icon = AuraIcons.Plus,
                contentDescription = stringResource(R.string.search_clear_query),
                onClick = { ActionLog.tap(ActionId.SEARCH_CLEAR); onClear() },
                size = 16.dp,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.graphicsLayer { rotationZ = 45f },
            )
        }

        // Owner report 2026-09-13: "cuando utilizo la búsqueda por voz el micrófono no se anima y no
        // está indicando que lo estoy escuchando". The mic itself now pulses in Teal for as long as
        // the recognizer is opening or listening — feedback that lives ON the tapped control.
        // The State, not its value: the pulse is read in the layer block below (draw phase), so listening no longer
        // recomposes this whole bar on every frame.
        val micScale: State<Float>? = if (voiceActive) {
            rememberInfiniteTransition(label = "micListening").animateFloat(
                initialValue = 1f,
                targetValue = 1.3f,
                animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
                label = "micListeningScale",
            )
        } else {
            null
        }
        AuraIconButton(
            icon = AuraIcons.Mic,
            contentDescription = stringResource(R.string.voice_search),
            onClick = { ActionLog.tap(ActionId.SEARCH_VOICE); onVoice() },
            size = 18.dp,
            tint = if (voiceActive) AuraPalette.Teal else AuraPalette.OnGroundMuted,
            modifier = Modifier.graphicsLayer {
                val scale = micScale?.value ?: 1f
                scaleX = scale
                scaleY = scale
            },
        )

        if (showSource) {
            if (sourceTag) {
                AuraSearchSourceTag(offlineMode = offlineMode, sourceIsLocal = sourceIsLocal, onToggleSource = onToggleSource)
            } else if (offlineMode) {
                // Not a control: offline mode pins the source to the library, so a toggle here would
                // be a button that changes nothing on screen. This states WHY instead.
                AuraIconGlyph(
                    icon = AuraIcons.CloudOff,
                    contentDescription = stringResource(R.string.offline_mode),
                    size = 18.dp,
                    tint = AuraPalette.Teal,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            } else {
                AuraIconButton(
                    icon = if (sourceIsLocal) AuraIcons.Library else AuraIcons.Cloud,
                    contentDescription = stringResource(
                        if (sourceIsLocal) R.string.search_online else R.string.search_library
                    ),
                    onClick = { ActionLog.tap(ActionId.SEARCH_SOURCE_TOGGLE); onToggleSource() },
                    size = 18.dp,
                    tint = if (sourceIsLocal) AuraPalette.Teal else AuraPalette.OnGroundFaint,
                )
            }
        }
    }
}

/** Row 423: the pause before the recognizer is restarted for the next phrase of a settled dictation. */
private const val DICTATION_RESTART_DELAY_MS = 150L

// ── Voice search ──────────────────────────────────────────────────────────────────────────────────

/**
 * Voice search: prefer in-process [SpeechRecognizer] + Aura listening UI (partial results fill the
 * search field live). [RecognizerIntent] is last resort when SpeechRecognizer is unavailable.
 * RECORD_AUDIO is requested on demand for the direct path.
 *
 * The dialog is emitted from here so both the Buscar bar and the results bar get it from one place.
 */
/** What a search bar needs from voice search: the tap action and whether it is live right now. */
internal class AuraVoiceSearch(val launch: () -> Unit, val active: Boolean)

@Composable
internal fun rememberAuraVoiceSearch(
    onPartial: ((String) -> Unit)? = null,
    /**
     * Owner 2026-10-18 (Pedir música): *«le estaba dictando y se cortó el dictado y empezó a buscar; que espere a que
     * me quede callado»*. Google's recognizer ends a phrase on its own short pause and ignores the silence extras, so
     * its FINAL result is not "the user stopped talking". With [settleMs] > 0 each final result is kept, the recognizer
     * is restarted, and the request is only sent after [settleMs] with no new speech (or when the user taps «Listo»).
     * 0 keeps the old behaviour (a search bar wants the first final result).
     */
    settleMs: Long = 0L,
    onResult: (String) -> Unit,
): AuraVoiceSearch {
    val context = LocalContext.current
    val dictationScope = rememberCoroutineScope()
    val committed = remember { StringBuilder() }
    var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var restartJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val intentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
        if (!spoken.isNullOrEmpty()) onResult(spoken)
    }

    var listening by remember { mutableStateOf(false) }
    var liveText by remember { mutableStateOf("") }
    // Voice level 0..1 for the pulsing bars (owner directive 2026-09-04: "la animación del
    // micrófono quiero que se reproduzca mientras está reconociendo la voz — algo más
    // NOTABLE"). onRmsChanged feeds it live: the bars dance with the user's ACTUAL voice,
    // not a fake loop.
    var voiceLevel by remember { mutableStateOf(0f) }
    // Owner report (BETA-038, 2026-09-04): "no hay una animación para identificar que se está
    // usando". Even with the manifest query fixed, the listening dialog only appeared once the
    // OS recognizer SERVICE accepted the bind — a Samsung service that stalls leaves the tap
    // looking dead. "opening" is set the INSTANT the mic is tapped and drives the button's
    // animated state: instant, unconditional, independent of permissions/services/binds.
    var opening by remember { mutableStateOf(false) }
    val recognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }
    DisposableEffect(recognizer) { onDispose { recognizer?.destroy() } }

    val recognitionIntent = {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Optional by contract (RecognizerIntent docs): a recognizer that ignores them keeps its own default.
            // The real wait for a long request is [settleMs] above, not these.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L)
        }
    }

    // Ends a settled dictation: stop the mic, hand over everything said so far.
    val finishDictation = {
        settleJob?.cancel()
        settleJob = null
        restartJob?.cancel()
        restartJob = null
        listening = false
        opening = false
        liveText = ""
        recognizer?.cancel()
        val text = committed.toString().trim()
        committed.clear()
        if (text.isNotEmpty()) onResult(text)
    }
    val cancelDictation = {
        settleJob?.cancel()
        settleJob = null
        restartJob?.cancel()
        restartJob = null
        committed.clear()
        listening = false
        opening = false
        liveText = ""
        recognizer?.cancel()
    }

    val startDirect = {
        val speech = recognizer
        if (speech == null) {
            opening = false
            Toast.makeText(context, R.string.voice_search_unavailable, Toast.LENGTH_SHORT).show()
        } else {
            speech.setRecognitionListener(object : android.speech.RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    // The service accepted the session: the "opening" spinner hands off to the
                    // live-listening dialog. If the service never gets here, opening keeps the
                    // button alive and the 6s watchdog (below) tells the user what happened.
                    opening = false
                    listening = true
                }

                override fun onBeginningOfSpeech() {
                    // More speech: the pause was only a pause.
                    settleJob?.cancel()
                    settleJob = null
                }
                override fun onRmsChanged(rmsdB: Float) {
                    // Feed the pulsing bars: recognizer RMS arrives in dBFS (typically -2..-12
                    // while speaking, near -40 in silence). Map to 0..1 with a floor so silence
                    // still shows a calm idle pulse instead of dead bars.
                    voiceLevel = ((rmsdB + 24f) / 24f).coerceIn(0.06f, 1f)
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit

                override fun onError(error: Int) {
                    if (settleMs > 0 && committed.isNotEmpty()) {
                        // Already heard something: a timeout / no-match after it just means "done talking".
                        Timber.w("VoiceSearch: recognizer error %d after speech, settling", error)
                        finishDictation()
                        return
                    }
                    listening = false
                    opening = false
                    liveText = ""
                    // ERROR_CLIENT also covers a failed service BIND (Samsung's recognizer
                    // dying mid-connection), not only the user closing the listening dialog —
                    // keep it silent for the user but leave the code in app.log so a device
                    // report can tell the two apart (numbers only, no user data).
                    if (error == SpeechRecognizer.ERROR_CLIENT) {
                        Timber.w("VoiceSearch: recognizer error ERROR_CLIENT (bind or user-cancel)")
                        return
                    }
                    Timber.w("VoiceSearch: recognizer error %d", error)
                    Toast.makeText(context, R.string.voice_search_unavailable, Toast.LENGTH_SHORT)
                        .show()
                }

                override fun onResults(results: android.os.Bundle) {
                    val spoken = results
                        .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                    if (settleMs <= 0L) {
                        listening = false
                        liveText = ""
                        if (!spoken.isNullOrEmpty()) onResult(spoken)
                        return
                    }
                    // Settled dictation: keep this phrase, keep listening, search only after a real silence.
                    if (!spoken.isNullOrEmpty()) {
                        if (committed.isNotEmpty()) committed.append(' ')
                        committed.append(spoken)
                        liveText = committed.toString()
                        onPartial?.invoke(liveText)
                    }
                    if (committed.isEmpty()) {
                        listening = false
                        liveText = ""
                        return
                    }
                    settleJob?.cancel()
                    settleJob = dictationScope.launch {
                        kotlinx.coroutines.delay(settleMs)
                        finishDictation()
                    }
                    // A beat after the final result, not inside its callback: restarting the recognizer while it is still
                    // closing the previous session answers ERROR_RECOGNIZER_BUSY on several devices (which would send the
                    // request right away, the very thing this avoids).
                    restartJob?.cancel()
                    restartJob = dictationScope.launch {
                        kotlinx.coroutines.delay(DICTATION_RESTART_DELAY_MS)
                        try {
                            speech.startListening(recognitionIntent())
                        } catch (e: Exception) {
                            Timber.w(e, "VoiceSearch: restart for settled dictation failed")
                            finishDictation()
                        }
                    }
                }

                override fun onPartialResults(partialResults: android.os.Bundle?) {
                    val spoken = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (spoken.isEmpty()) return
                    settleJob?.cancel()
                    settleJob = null
                    val shown = if (settleMs > 0L && committed.isNotEmpty()) "$committed $spoken" else spoken
                    liveText = shown
                    onPartial?.invoke(shown)
                }

                override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
            })
            liveText = ""
            // The dialog shows from this line — the instant the tap reached startListening —
            // not from the service's first callback. If the bind itself throws (broken Samsung
            // service), fall to the OS dialog instead of a dead silent button.
            listening = true
            try {
                committed.clear()
                settleJob?.cancel()
                speech.startListening(recognitionIntent())
            } catch (e: Exception) {
                Timber.w(e, "VoiceSearch: startListening threw, falling back to OS dialog")
                // AUDIT FIX (2026-09-04): reset opening too — leaving it true kept our dialog
                // pulsing UNDER the OS dialog until the 6s watchdog killed it with a confusing
                // "unavailable" toast even when the OS dialog had worked.
                listening = false
                opening = false
                try {
                    intentLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.voice_search_unavailable, Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }

    // OWNER REPORT (2026-09-05, from the shared log: "recognizer error 7" + RECORD_AUDIO not
    // granted): a plain toast on denial is invisible to a normal user — the mic then reads as
    // "no disponible" forever with no way forward. On denial we now show an explicit dialog
    // with a one-tap deep link to the app's system permission settings (APPLICATION_DETAILS
    // SETTINGS). If the system prompt was permanently dismissed ("don't ask again"), this is
    // the ONLY path to the toggle — and it must be visible.
    var showMicPermissionDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startDirect()
        } else {
            opening = false
            showMicPermissionDialog = true
        }
    }

    if (showMicPermissionDialog) {
        iad1tya.echo.music.ui.component.DefaultDialog(
            // Same layering reason as the listening dialog below.
            forceWindow = true,
            onDismiss = { showMicPermissionDialog = false },
            icon = { Icon(painterResource(R.drawable.mic), contentDescription = null) },
            title = { Text(stringResource(R.string.mic_permission_needed_title)) },
            buttons = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SEARCH_MIC_SETTINGS)
                    showMicPermissionDialog = false
                    runCatching {
                        context.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    }
                }) {
                    Text(stringResource(R.string.mic_permission_open_settings))
                }
                TextButton(onClick = { ActionLog.tap(ActionId.SEARCH_MIC_CANCEL); showMicPermissionDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        ) {
            Text(
                stringResource(R.string.mic_permission_needed_body),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
            )
        }
    }

    val requestDirect = {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.RECORD_AUDIO,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            startDirect()
        } else {
            opening = true
            permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    // The unconditional tap feedback: opening is set HERE, the instant the mic is touched —
    // before any permission prompt, before any service bind. A stalled Samsung service can
    // no longer make the tap look dead.
    // AUDIT FIX (2026-09-04): this must go through requestDirect() — NOT startDirect(). The
    // e2185bb fix called startDirect directly, which left requestDirect/permissionLauncher as
    // DEAD CODE: a FIRST-TIME user (no RECORD_AUDIO yet) tapped the mic, startListening failed
    // with ERROR_INSUFFICIENT_PERMISSIONS and the OS permission prompt NEVER appeared — voice
    // search broken for every new user (invisible to the owner, whose permission is granted).
    // requestDirect already sets opening=true before launching the permission flow, so the
    // instant feedback is preserved.
    val launch = {
        // Row 611: a tap that arrives while the mic is still OPENING (the 6 s watchdog below always clears it) must not start a SECOND session (the recognizer answers
        // by restarting and the system «ready» sound plays twice — owner 2026-10-31: «se activa dos veces»).
        if (opening) {
            Unit
        } else if (recognizer != null) {
            requestDirect()
        } else {
            // No in-process recognizer visible to us: hand off to the OS dialog if any app can
            // handle it (still better than a silent nothing), opening stays as the feedback
            // until the result comes back.
            opening = true
            try {
                intentLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH))
                // The OS dialog is its own feedback; ours must not linger under it.
                opening = false
            } catch (e: android.content.ActivityNotFoundException) {
                opening = false
                Toast.makeText(context, R.string.voice_search_unavailable, Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    // 6s watchdog: if the recognizer service accepted neither the session (onReadyForSpeech)
    // nor an error by then, the bind is stalled — say so instead of an eternally spinning
    // button. Numbers only in the log (no user data).
    LaunchedEffect(opening) {
        if (!opening) return@LaunchedEffect
        withTimeoutOrNull(6_000L) {
            snapshotFlow { opening }.first { !it }
        } ?: run {
            if (opening) {
                opening = false
                listening = false
                recognizer?.cancel()
                Timber.w("VoiceSearch: recognizer bind stalled >6s, cancelled")
                Toast.makeText(context, R.string.voice_search_unavailable, Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    if (listening || opening) {
        DefaultDialog(
            // ROOT CAUSE of the 2026-09-13 report ("el micrófono no se anima"): the in-window
            // overlay is emitted from rememberAuraVoiceSearch, which every caller runs BEFORE its
            // own opaque screen Box — so the listening card composed UNDER the screen and was never
            // seen. A real dialog window always layers above the screen (and the player sheet).
            forceWindow = true,
            onDismiss = { cancelDictation() },
            title = {
                Text(
                    text = stringResource(R.string.voice_search),
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                )
            },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.SEARCH_VOICE_CANCEL); cancelDictation() }) {
                    Text(text = stringResource(android.R.string.cancel))
                }
                // Settled dictation waits for a silence; this sends what was said right now.
                if (settleMs > 0L && liveText.isNotEmpty()) {
                    TextButton(onClick = {
                        ActionLog.tap(ActionId.SEARCH_VOICE_DONE)
                        // A phrase still in flight (partial only) counts as said.
                        if (committed.isEmpty()) committed.append(liveText)
                        finishDictation()
                    }) {
                        Text(text = stringResource(android.R.string.ok))
                    }
                }
            },
            horizontalAlignment = Alignment.Start,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Pulsing voice bars (owner directive 2026-09-04: "algo más NOTABLE"): 5 bars
                // that dance with the user's ACTUAL voice level (onRmsChanged → voiceLevel),
                // with an infinite idle pulse so even silence shows a living animation.
                VoicePulseBars(level = voiceLevel, active = listening || opening)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        // Single label for both phases (opening → listening): the bars
                        // dialog is the animation the owner asked for — it appears the instant
                        // the mic is touched and stays until a result, an error or the cancel.
                        text = stringResource(R.string.listening),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                    )
                    if (liveText.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = liveText,
                            style = AuraType.RowTitle,
                            color = AuraPalette.OnGround,
                        )
                    }
                }
            }
        }
    }

    return AuraVoiceSearch(launch = { launch() }, active = listening || opening)
}

/**
 * Five rounded bars pulsing at staggered phases, scaled by the live voice [level] (0..1).
 * While [active] with no voice signal (opening, or a silent room) an infinite sine idle keeps
 * them visibly alive — the mic can never again look dead while the recognizer runs.
 */
@Composable
private fun VoicePulseBars(level: Float, active: Boolean) {
    val time by rememberInfiniteTransition(label = "voicePulse")
        .animateFloat(
            initialValue = 0f,
            targetValue = 2f * Math.PI.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = androidx.compose.animation.core.LinearEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
            ),
            label = "voicePulsePhase",
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.width(34.dp),
    ) {
        val baseHeights = listOf(10f, 18f, 26f, 18f, 10f)
        val phases = listOf(0f, 0.8f, 1.6f, 2.4f, 3.2f)
        baseHeights.forEachIndexed { i, base ->
            // Idle sine wave (always alive) + the live voice level on top; the voice dominates
            // whenever there is signal, the idle keeps motion in silence.
            val idle = (0.35f + 0.35f * kotlin.math.sin((time + phases[i]).toDouble()).toFloat())
            val height = (base * (idle * 0.5f + level * 0.9f)).coerceIn(6f, 34f)
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(
                        if (level > 0.35f) AuraPalette.Teal else AuraPalette.OnGroundMuted
                    ),
            )
        }
    }
}

// ── The one search action, shared by the bar and the results bar ───────────────────────────────────

/**
 * Submitting a query. Term for term the classic `onSearch`:
 *  · a YouTube VIDEO link plays straight away, an ARTIST link navigates to the artist,
 *  · anything else opens the results route — unless "Modo sin conexión" is on, in which case the panel
 *    already shows live library results and no network page is opened,
 *  · and the query is written to the history unless "Pausar el historial" is on.
 *
 * [navigateToResults] receives the URL-ENCODED query, because the two call sites navigate differently
 * (the tab pushes, the results screen replaces itself with `popUpTo`).
 */
internal fun auraRunSearch(
    rawQuery: String,
    playerConnection: PlayerConnection?,
    navController: NavController,
    database: MusicDatabase,
    scope: CoroutineScope,
    offlineMode: Boolean,
    pauseSearchHistory: Boolean,
    navigateToResults: (String) -> Unit,
) {
    if (rawQuery.isEmpty()) return

    // Offline a pasted YouTube link would start a network queue / open a network page that cannot load: the offline search
    // (AuraOfflineSearchResults) is a pure local filter, so there is nothing to run here but the history write below.
    if (!offlineMode) when (val parsed = YouTubeUrlParser.parse(rawQuery)) {
        is YouTubeUrlParser.ParsedUrl.Video ->
            playerConnection?.playQueue(YouTubeQueue(WatchEndpoint(videoId = parsed.id)))

        is YouTubeUrlParser.ParsedUrl.Artist ->
            navController.navigateOnce("artist/${parsed.id}")

        null -> if (!offlineMode) {
            navigateToResults(URLEncoder.encode(rawQuery, "UTF-8"))
        }
    }

    if (!pauseSearchHistory) {
        scope.launch(Dispatchers.IO) {
            database.query { insert(SearchHistory(query = rawQuery)) }
        }
    }
}

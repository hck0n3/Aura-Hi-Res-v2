package iad1tya.echo.music.ui.screens.equalizer.axion

import androidx.compose.animation.*
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.CompositionLocalProvider
import iad1tya.echo.music.ui.component.backdrop.backdrops.layerBackdrop
import iad1tya.echo.music.ui.component.liquidGlassInteractive
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import iad1tya.echo.music.ui.newui.auraTopControlGlass
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import iad1tya.echo.music.R
import androidx.compose.foundation.shape.RoundedCornerShape
import iad1tya.echo.music.eq.audio.CustomEqualizerAudioProcessor
import iad1tya.echo.music.eq.audio.SuperpoweredEngineStatus
import iad1tya.echo.music.eq.audio.headroomPreampDb
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import iad1tya.echo.music.eq.data.EqConstants
import iad1tya.echo.music.eq.data.EqMode
import iad1tya.echo.music.eq.data.FactoryPreset
import iad1tya.echo.music.eq.data.FilterType
import iad1tya.echo.music.eq.data.ParametricEQBand
import iad1tya.echo.music.eq.data.SavedEQProfile
import iad1tya.echo.music.eq.data.eqFactoryPresetMatch
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.constants.EqFftMeterEnabledKey
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.SpatialAudioEnabledKey
import iad1tya.echo.music.constants.SpatialAudioProfileKey
import iad1tya.echo.music.constants.TidalSimulationEnabledKey
import iad1tya.echo.music.constants.DeEsserDefault
import iad1tya.echo.music.constants.DeEsserEnabledKey
import iad1tya.echo.music.eq.audio.SpatialAudioProfile
import iad1tya.echo.music.ui.newui.AuraDialogWindowEffects
import iad1tya.echo.music.ui.newui.AuraFloatingSurface
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraVisualizerHub
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraClickableInternal
import iad1tya.echo.music.ui.newui.shellGlass
import iad1tya.echo.music.ui.utils.tvFocusable
import dev.chrisbanes.haze.hazeSource
import iad1tya.echo.music.ui.newui.LocalAuraFloatingChrome
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.utils.rememberIsWideLayout
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.rememberEnumPreference
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.sin
import kotlin.math.sqrt
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AxionEqScreen(
    onBackClick: () -> Unit,
    onAutoEqClick: () -> Unit = {},
    viewModel: AxionEqViewModel = hiltViewModel(),
) {
    val enabled by viewModel.enabled.collectAsState()
    val bandGains by viewModel.bandGains.collectAsState()
    val preamp by viewModel.preamp.collectAsState()
    val autoEqActive by viewModel.autoEqActive.collectAsState()
    val isDirty by viewModel.isDirty.collectAsState()
    val customProfiles by viewModel.customProfiles.collectAsState()
    val eqMode by viewModel.eqMode.collectAsState()
    val peqBands by viewModel.peqBands.collectAsState()

    // Auto-EQ now runs as its OWN cascaded correction stage; the manual EQ stacks ON TOP and stays fully
    // editable while Auto-EQ is active (no lock). So the graphic/parametric editor follows the EQ on/off only.
    val graphicEnabled = enabled

    var showSaveDialog by remember { mutableStateOf(false) }
    var showManageDialog by remember { mutableStateOf(false) }
    var showDeviceDialog by remember { mutableStateOf(false) }

    if (showDeviceDialog) {
        DeviceEqDialog(
            customProfiles = customProfiles,
            onPickFactory = viewModel::factoryProfileIdFor,
            onDismiss = { showDeviceDialog = false },
        )
    }
    if (showSaveDialog) {
        SavePresetDialog(
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                viewModel.saveCustomProfile(name)
                showSaveDialog = false
            },
        )
    }
    if (showManageDialog) {
        ManagePresetsDialog(
            customProfiles = AuraUniversalProV2.mine(customProfiles),
            onDismiss = { showManageDialog = false },
            onDeleteSelected = { ids ->
                viewModel.deleteProfiles(ids)
                showManageDialog = false
            },
        )
    }

    // Visual-only pass, explicitly requested and scoped: page background + TopAppBar chrome match the
    // "Interfaz nueva" ground, exactly like every other settings screen. Nothing below this — bands,
    // curve, presets, the DSP engine banner — is touched; see eq/ and app/src/main/cpp/ (never touch
    // without being asked) and the one prior authorized exception (#49, layout-only).
    val skin = rememberAuraPanelSkin()
    // HALLAZGO-049: the EQ screen wears the artwork bloom like the rest of the redesign, so its
    // ground follows the cover LIVE instead of the static brand fill it painted before. Chrome
    // keeps GroundRaised on scroll; the Material surface stays as fallback on a light ground.
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val bloomGround = skin.darkGround
    val ground = if (bloomGround) Color.Transparent else MaterialTheme.colorScheme.surface

    Scaffold(
        modifier = if (bloomGround) {
            Modifier.auraScreenBackground(bloom, intensity = 0.45f)
        } else {
            Modifier
        },
        containerColor = ground,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                title = { Text(stringResource(R.string.echo_equalizer)) },
                navigationIcon = {
                    val back: @Composable () -> Unit = {
                        iad1tya.echo.music.ui.component.IconButton(onClick = { ActionLog.tap(ActionId.EQ_BACK); onBackClick() }, onLongClick = null) {
                            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
                        }
                    }
                    // Row 1132 («C · Estudio»): the back button floats in a round glass circle on the new design.
                    if (skin.darkGround) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                                .auraTopControlGlass(CircleShape),
                        ) { back() }
                    } else {
                        back()
                    }
                },
                // Row 1132: the equalizer switch moved from its own row into the bar, on the right; its description is
                // what TalkBack reads with it.
                actions = {
                    val switchLabel = stringResource(R.string.eq_enable_title) + ". " + stringResource(R.string.eq_enable_summary)
                    Switch(
                        checked = enabled,
                        onCheckedChange = { ActionLog.tap(ActionId.EQ_ENABLE); viewModel.setEnabled(it) },
                        thumbContent = {
                            Icon(
                                painter = painterResource(id = if (enabled) R.drawable.check else R.drawable.close),
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                        },
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .tvFocusable(enabled = iad1tya.echo.music.ui.utils.rememberAuraTvFocus(), shape = AuraShapes.Pill)
                            .semantics { contentDescription = switchLabel },
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = if (skin.darkGround)
                        AuraPalette.GroundRaised
                    else
                        MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = skin.ink,
                    navigationIconContentColor = skin.ink,
                ),
            )
        },
    ) { innerPadding ->
        // #49 — the EQ has to GROW with the screen instead of being squeezed into a fixed strip.
        //
        // This used to fork into a two-column Row above a hardcoded 840dp. That branch was actively WORSE
        // than the narrow one: its RIGHT column only ever contained `Spacer(height = 60.dp)` (the "DSP effect
        // switches" its comment promised were never wired up), so on a big screen the EQ was crushed into
        // half the width with the other half BLANK. Two ways out: fill the right column with real content, or
        // drop the split for ONE centred column. Chosen: the single column, because (1) filling the second
        // pane means INVENTING new UI and re-homing controls — new layout, and the request here is sizing;
        // (2) [EqMainContent] is already a `ColumnScope` extension written for exactly one scrolling column,
        // so this is its intended contract, not a workaround; (3) it DELETES a whole duplicated code path
        // rather than adding one. The bands, curve and PEQ graph below now expand into the extra width, which
        // is what "expand with the screen" actually meant.
        //
        // The 840dp literal is gone: the gate is [rememberIsWideLayout] (700dp, the shared breakpoint that
        // actually fires on an unfolded foldable). It is a LAYOUT gate — never [rememberIsTvOrCar], which
        // would switch on the TV/car D-pad ring on a wide phone (registry #12/#26).
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideLayout = rememberIsWideLayout()
            // Cap the readable measure so a ~900dp+ window doesn't stretch every row edge to edge (#50,
            // "todo lo pone gigante"). Below the cap this is the full width — i.e. phones are unchanged.
            val contentWidth = if (isWideLayout) maxWidth.coerceAtMost(EQ_MAX_CONTENT_WIDTH) else maxWidth
            // #51 — while a finger is on a band/preamp slider the page scroll is FROZEN: either the
            // fader moves or the page moves, never both (owner: "se mueven las barras y a la vez la
            // interfaz eso no debe ser asi").
            //
            // The old freeze only flipped `verticalScroll(enabled = false)` once the fader reported
            // its drag start. That is two races late: (1) the flip lands on the NEXT recomposition,
            // and (2) the fader only reported on touch-slop — but a page still settling from its
            // last scroll skips slop entirely and starts dragging the chrome the instant a finger
            // goes down (ScrollableNode.startDragImmediately while isScrollInProgress).
            //
            // The load-bearing wall now is [freezePageScroll], a NestedScrollConnection placed
            // OUTSIDE the scrollable in this very modifier chain. A scrollable offers every
            // self-scroll delta to its ANCESTOR chain first (ScrollingLogic.performScroll →
            // dispatchPreScroll, for drag AND fling alike), and a connection earlier in the chain
            // sits on that path — so while the flag is up the guard swallows the vertical delta
            // synchronously, with no recomposition race. The flag is raised on pointer DOWN by the
            // fader overlay (never on slop), and it is a counter so two fingers on two faders keep
            // the page frozen until the LAST one lifts. The `enabled` flip stays as a second layer:
            // one frame later it cancels the scrollable's own gesture detection, which also zeroes
            // any residual fling velocity.
            var activeSliderDrags by remember { mutableIntStateOf(0) }
            val sliderDragActive = activeSliderDrags > 0
            // #181 — the preset-selection UI (FactoryPresetGrid's description box, CustomPresetRow
            // chips) is derived from the band gains. Recomputing it on every drag tick flips the
            // selection the instant the finger moves >0.5 dB off a preset, and the description box's
            // AnimatedVisibility sits ABOVE the band card: its height change yanks the faders out
            // from under the finger mid-drag, the absolute mapping (gainForFaderY) reads a new Y,
            // the value jumps, and the whole thing oscillates — the owner's "parpadea y se mueve
            // raro la interfaz mientras muevo la barra". Freeze the gains the selection UI reads
            // for the duration of the drag: captured on pointer DOWN (EqBandSlider raises the flag
            // synchronously BEFORE the first value write, so the snapshot is always pre-drag), and
            // released when the LAST finger lifts. The curve and the faders keep reading the live
            // gains; only the selection highlight/description waits for the finger to leave
            // (official guidance: isolate fast-changing drag state from UI that only needs the
            // settled value — same intent as derivedStateOf / deferred reads).
            var frozenSelectionGains by remember { mutableStateOf<FloatArray?>(null) }
            val selectionGains = if (sliderDragActive) {
                frozenSelectionGains ?: bandGains
            } else {
                bandGains
            }
            val freezePageScroll = remember {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                        if (activeSliderDrags > 0) Offset(0f, available.y) else Offset.Zero

                    override suspend fun onPreFling(available: Velocity): Velocity =
                        if (activeSliderDrags > 0) available else Velocity.Zero
                }
            }
            val pageScroll = rememberScrollState()
            val saveBottomInset = maxOf(
                innerPadding.calculateBottomPadding(),
                iad1tya.echo.music.LocalPlayerAwareWindowInsets.current
                    .only(androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
                    .asPaddingValues()
                    .calculateBottomPadding(),
            )
            // Owner 2026-12-02 («El botón flotante "Guardar" del ecualizador… → Cristal real, acepto el gasto»): the page is
            // its own haze source and «Guardar» (a SIBLING, never a descendant) samples it with the shell's glass — the
            // Library «+» pattern. Cost accepted by the owner: the FFT meter repaints this column every frame, so the glass
            // re-blurs every frame while the meter runs. Liquid Glass off or lean mode (registry 395): no source, the plate.
            val saveHaze = remember { dev.chrisbanes.haze.HazeState() }
            val saveGlass = enabled &&
                iad1tya.echo.music.ui.newui.LocalShellHazeState.current != null &&
                !iad1tya.echo.music.utils.rememberLeanMode()
            // Owner 2026-12-03 («los botones flotantes no son de cristal líquido como lo pedí»): with «Cristal interactivo»
            // on, «Guardar» is the mini player's liquid glass over this page's OWN recorded layer (row 289; never the
            // NavHost's — row 281). Same accepted cost as the haze: the meter repaints the page every frame.
            val saveGlassConfig = iad1tya.echo.music.ui.component.LocalGlassEffectConfig.current
            val saveLiquid = saveGlass && saveGlassConfig.interactive && saveGlassConfig.globalEnabled &&
                iad1tya.echo.music.ui.component.isGlassSupported()
            val saveBackdrop = iad1tya.echo.music.ui.component.backdrop.backdrops.rememberLayerBackdrop()
            Column(
                modifier = Modifier
                    .width(contentWidth)
                    .align(Alignment.TopCenter)
                    .fillMaxHeight()
                    .then(
                        when {
                            saveLiquid -> Modifier.layerBackdrop(saveBackdrop)
                            saveGlass -> Modifier.hazeSource(saveHaze)
                            else -> Modifier
                        },
                    )
                    .nestedScroll(freezePageScroll)
                    .verticalScroll(pageScroll, enabled = !sliderDragActive)
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EngineUnavailableBanner()
                // Row 902: «Modo Fidelidad» pauses the equalizer from the playback side; say it here.
                iad1tya.echo.music.ui.component.FidelityModeEqBanner()
                EqMainContent(
                    skin = skin,
                    viewModel = viewModel,
                    enabled = enabled,
                    graphicEnabled = graphicEnabled,
                    bandGains = bandGains,
                    selectionGains = selectionGains,
                    preamp = preamp,
                    autoEqActive = autoEqActive,
                    isDirty = isDirty,
                    customProfiles = customProfiles,
                    eqMode = eqMode,
                    peqBands = peqBands,
                    onManageClick = { showManageDialog = true },
                    onDeviceClick = { showDeviceDialog = true },
                    onAutoEqClick = onAutoEqClick,
                    // Counter, not a boolean: two fingers on two faders must keep the page frozen
                    // until the LAST one lifts (each source pairs its own true/false — #51).
                    // The 0→1 edge also snapshots the gains for the selection UI (#181) — safe to
                    // do here because EqBandSlider invokes this synchronously on pointer DOWN,
                    // before the first live gain write of the drag.
                    onSliderDragActiveChange = { active ->
                        if (active) {
                            if (activeSliderDrags == 0) {
                                frozenSelectionGains = viewModel.bandGains.value.copyOf()
                            }
                            activeSliderDrags += 1
                        } else {
                            activeSliderDrags = (activeSliderDrags - 1).coerceAtLeast(0)
                            if (activeSliderDrags == 0) {
                                frozenSelectionGains = null
                            }
                        }
                    },
                )
                // Room for the floating «Guardar» so it never covers the last row.
                if (enabled) Spacer(Modifier.height(72.dp + saveBottomInset))
            }
            // Owner 2026-12-01: «el botón de guardar ecualización lo quiero flotante, que cuando me desplace se mantenga en el
            // mismo lugar, siempre y cuando tengan el ecualizador» — it was in the middle of the scrolling column, so saving a
            // profile meant scrolling back to it. Same condition and action as before; now pinned to the bottom of the page.
            AnimatedVisibility(
                // «siempre y cuando tengan el ecualizador»: whenever the EQ is on, changed or not.
                visible = enabled,
                modifier = Modifier
                    // Owner 2026-12-13: «el botón flotante, que sea solo el icono de guardar del lado derecho» — a round
                    // icon-only button at the right edge of the content column (same action, glass and TV focus).
                    .align(Alignment.BottomEnd)
                    // Owner 2026-12-02: «el botón flotante de guardar no se ve». The shell's mini player floats over the
                    // bottom of every screen and covered it; it sits above the player-aware inset, like the other lists.
                    .padding(bottom = saveBottomInset + 16.dp, end = (maxWidth - contentWidth) / 2 + 16.dp),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            enabled = iad1tya.echo.music.ui.utils.rememberAuraTvFocus(),
                            shape = AuraShapes.Pill,
                            scaleFocused = 1.06f,
                        )
                        .size(56.dp)
                        .clip(AuraShapes.Pill)
                        .then(
                            if (saveLiquid) {
                                Modifier.liquidGlassInteractive(
                                    config = saveGlassConfig,
                                    shape = AuraShapes.Pill,
                                    backgroundLuminance = iad1tya.echo.music.ui.newui.rememberShellBackdropLuminance(),
                                    backdrop = saveBackdrop,
                                )
                            } else {
                                Modifier
                                    .background(AuraPalette.FloatingFill)
                                    .then(if (saveGlass) Modifier.shellGlass(saveHaze) else Modifier)
                                    .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                            },
                        )
                        .auraClickableInternal(
                            onClick = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE); showSaveDialog = true },
                            contentDescription = stringResource(R.string.eq_save),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.eq_save), tint = AuraPalette.Teal, modifier = Modifier.size(26.dp))
                }
            }
        }
    }
}

/**
 * Tells the user, on the EQ screen itself, when the native Superpowered engine is not actually
 * processing audio — so the sliders and the response curve are never a placebo.
 *
 * The Superpowered SDK can stop working without any warning to us: their agreement lets them disable a
 * non-compliant licence key "with or without notice", and `Superpowered::Initialize` returns void, so
 * nothing in the API would tell us. `CustomEqualizerAudioProcessor` therefore proves the DSP is alive
 * empirically and publishes the verdict here.
 *
 * Deliberately silent while the status is UNKNOWN (no audio configured yet) or HEALTHY — a banner that
 * appears on a working install would be worse than no banner at all.
 */
@Composable
private fun EngineUnavailableBanner() {
    val status by CustomEqualizerAudioProcessor.engineStatus.collectAsState()
    if (status != SuperpoweredEngineStatus.DEGRADED && status != SuperpoweredEngineStatus.UNAVAILABLE) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "El ecualizador no está sonando",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = "El motor de audio no se está aplicando en este dispositivo, así que mover estas " +
                    "bandas o el audio espacial no cambia nada de lo que oyes. Preferimos decírtelo a " +
                    "dejarte un control que no hace nada. Envía el registro desde Ajustes ▸ Registros " +
                    "para que podamos verlo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

/** Widest the EQ content column is allowed to get before it stops being readable and starts being stretched. */
private val EQ_MAX_CONTENT_WIDTH = 900.dp

/** Narrow-screen width of one band column — also the FLOOR below which the band row keeps scrolling (#49b). */
private val BAND_SLIDER_MIN_WIDTH = 46.dp

/** Gap between band columns. */
private val BAND_SLIDER_SPACING = 2.dp

/** Inner horizontal padding of the band row. */
private val BAND_ROW_HORIZONTAL_PADDING = 12.dp

/** Bars drawn in the live FFT meter. */
private const val EQ_FFT_BAR_COUNT = 24

/** Normalized level at which the traffic-light meter turns amber. */
private const val EQ_FFT_AMBER_THRESHOLD = 0.55f

/** Normalized level at which the traffic-light meter turns cyan (saturation). */
private const val EQ_FFT_SATURATE_THRESHOLD = 0.82f

/** Below this level a bar is visually indistinguishable from zero on the meter. */
const val EQ_FFT_ZERO_EPSILON = 1f / 255f

/**
 * HALLAZGO-055: whether the smoothed spectrum has decayed to visual silence. The meter
 * loop publishes [EqFftSnapshot.Zero] (a singleton) instead of a fresh allocation when
 * this is true and no signal is attached — a data class holding a FloatArray never
 * compares equal, so unconditional allocation invalidated the meter subtree on EVERY
 * frame even with nothing to draw. Pure and JVM-testable.
 */
fun eqFftConvergedToZero(bars: FloatArray, peak: Float, epsilon: Float): Boolean {
    if (peak > epsilon) return false
    for (v in bars) if (v > epsilon) return false
    return true
}

/**
 * Row 770: the meter loop may stop asking for frames — not playing AND the smoothed spectrum decayed to visual
 * silence. Pure and JVM-testable.
 */
fun eqFftMeterSettled(playing: Boolean, bars: FloatArray, peak: Float): Boolean =
    !playing && eqFftConvergedToZero(bars, peak, EQ_FFT_ZERO_EPSILON)

/**
 * Row 770: the output gain the FFT gain indicator assumes. The EQ engine subtracts the band-boost headroom only
 * while auto headroom is on; with it off (the default) the user's preamp is applied unchanged. Pure.
 */
fun eqFftExpectedGainDb(
    eqEnabled: Boolean,
    autoHeadroom: Boolean,
    userPreampDb: Double,
    bandGainsDb: List<Double>,
): Double = when {
    !eqEnabled -> 0.0
    autoHeadroom -> headroomPreampDb(userPreampDb = userPreampDb, enabledBandGainsDb = bandGainsDb)
    else -> userPreampDb
}

private val EqFftGreen = Color(0xFF5AD68A)
private val EqFftAmber = Color(0xFFFFB74D)

private fun eqFftMeterDefaultEnabled(context: Context, highPerf: Boolean): Boolean =
    !highPerf && DeviceCapabilities.tier(context) != DeviceTier.LOW

private fun eqFftTrafficColor(level: Float, saturateColor: Color): Color = when {
    level >= EQ_FFT_SATURATE_THRESHOLD -> saturateColor
    level >= EQ_FFT_AMBER_THRESHOLD -> EqFftAmber
    else -> EqFftGreen
}

/** Peak as the user hears it: the meter taps the signal BEFORE the EQ's output gain. */
private fun eqFftDisplayPeak(rawPeak: Float, expectedGainDb: Double): Float =
    (rawPeak * 10.0.pow(expectedGainDb / 20.0).toFloat()).coerceIn(0f, 1f)

/** The three colours the preamp badge can show, as the lowest peak of each band (row 334). */
private fun eqFftBadgeLevel(peak: Float): Float = when {
    peak >= EQ_FFT_SATURATE_THRESHOLD -> EQ_FFT_SATURATE_THRESHOLD
    peak >= EQ_FFT_AMBER_THRESHOLD -> EQ_FFT_AMBER_THRESHOLD
    else -> 0f
}

/**
 * The FFT meter, reading the per-frame snapshot in ITS OWN scope (row 334). Same math as before. Row 1132: it draws the
 * panel's backdrop (bars only); its words moved to [EqFftStatusBadge] in the panel's header.
 */
@Composable
private fun EqFftMeterLive(
    snapshotState: State<EqFftSnapshot>,
    expectedGainDb: Double,
    skin: AuraPanelSkin,
    modifier: Modifier = Modifier,
) {
    val fftSnapshot = snapshotState.value
    val displayPeak = remember(fftSnapshot.peak, expectedGainDb) {
        eqFftDisplayPeak(fftSnapshot.peak, expectedGainDb)
    }
    val displaySnapshot = remember(fftSnapshot, displayPeak, expectedGainDb) {
        val scale = if (fftSnapshot.peak > 1e-4f) {
            displayPeak / fftSnapshot.peak
        } else {
            10.0.pow(expectedGainDb / 20.0).toFloat()
        }
        EqFftSnapshot(
            bars = FloatArray(EQ_FFT_BAR_COUNT) { i ->
                (fftSnapshot.bars.getOrElse(i) { 0f } * scale).coerceIn(0f, 1f)
            },
            peak = displayPeak,
            hasSignal = fftSnapshot.hasSignal,
        )
    }
    EqFftMeter(
        snapshot = displaySnapshot,
        skin = skin,
        modifier = modifier,
    )
}

/**
 * The meter's words and traffic light in the panel's corner (row 1132): «Requiere micrófono — toca para permitir»
 * (tap = ask, HALLAZGO-053), «Sin señal», «Saturación», «Cerca del límite» or «OK», with the same colours as before.
 * Row 334: the snapshot is read through [derivedStateOf], so this recomposes only when the words or the colour change.
 */
@Composable
private fun EqFftStatusBadge(
    snapshotState: State<EqFftSnapshot>,
    expectedGainDb: Double,
    skin: AuraPanelSkin,
    needsPermission: Boolean,
    onPermissionClick: () -> Unit,
) {
    val gainState = rememberUpdatedState(expectedGainDb)
    val status by remember(snapshotState) {
        derivedStateOf {
            val s = snapshotState.value
            s.hasSignal to eqFftBadgeLevel(eqFftDisplayPeak(s.peak, gainState.value))
        }
    }
    val (hasSignal, level) = status
    val text = when {
        needsPermission -> "Requiere micrófono — toca para permitir"
        !hasSignal -> "Sin señal"
        level >= EQ_FFT_SATURATE_THRESHOLD -> "Saturación"
        level >= EQ_FFT_AMBER_THRESHOLD -> "Cerca del límite"
        else -> "OK"
    }
    val color = if (needsPermission) EqFftAmber else eqFftTrafficColor(level, skin.accent)
    val pill: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(AuraShapes.Pill)
                .background(color.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            // Review of row 1132: the level words have different widths; the pill keeps the widest one's room so the
            // header's wrap (and everything under it, faders included) never moves while the music plays.
            Box {
                if (!needsPermission) {
                    for (word in listOf("Sin señal", "Saturación", "Cerca del límite", "OK")) {
                        Text(
                            text = word,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                        )
                    }
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    if (needsPermission) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                .tvFocusable(enabled = iad1tya.echo.music.ui.utils.rememberAuraTvFocus(), shape = AuraShapes.Pill)
                .clip(AuraShapes.Pill)
                .auraClickableInternal(onClick = { ActionLog.tap(ActionId.EQ_METER_PERMISSION); onPermissionClick() }),
        ) { pill() }
    } else {
        pill()
    }
}

private data class EqFftSnapshot(
    val bars: FloatArray = FloatArray(EQ_FFT_BAR_COUNT),
    val peak: Float = 0f,
    val hasSignal: Boolean = false,
) {
    companion object {
        val Zero = EqFftSnapshot()
    }
}

/**
 * Live FFT spectrum for the EQ screen — reads processed frames from [AuraVisualizerHub]
 * (HALLAZGO-048). The hub owns the single process-wide [Visualizer]; entering/leaving this screen
 * flips a consumer flag instead of attaching/releasing an effect on the live audio chain — the
 * audible cuts the owner reported (up to four binder cycles per EQ round trip in the old design).
 * Smoothing runs once per frame with the same constants the meter shipped with.
 */
@Composable
private fun rememberEqFftMeter(
    audioSessionId: Int,
    enabled: Boolean,
    playing: Boolean,
): State<EqFftSnapshot> {
    val snapshot = remember { mutableStateOf(EqFftSnapshot.Zero) }

    DisposableEffect(enabled, audioSessionId) {
        if (enabled && audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId > 0) {
            AuraVisualizerHub.setConsumer(
                AuraVisualizerHub.Consumer.EQ_FFT,
                active = true,
                sessionId = audioSessionId,
                fftBarCount = EQ_FFT_BAR_COUNT,
            )
        }
        onDispose {
            AuraVisualizerHub.setConsumer(
                AuraVisualizerHub.Consumer.EQ_FFT,
                active = false,
                sessionId = audioSessionId,
            )
        }
    }

    // Watchdog: a video/track swap on the same session id can silently kill the capture. The hub
    // throttles rebinds itself (10 s window, 4 s of real silence) — this loop only reports it.
    LaunchedEffect(enabled, playing, audioSessionId) {
        if (!enabled) return@LaunchedEffect
        while (isActive) {
            delay(1_200)
            if (!playing) continue
            val lastFrameAt = AuraVisualizerHub.fftFrame.value?.atMs ?: 0L
            if (System.currentTimeMillis() - lastFrameAt > 2_500L) {
                AuraVisualizerHub.requestRebind()
            }
        }
    }

    val attached by AuraVisualizerHub.attached.collectAsState()

    LaunchedEffect(enabled, playing) {
        if (!enabled) {
            snapshot.value = EqFftSnapshot.Zero
            return@LaunchedEffect
        }
        val smoothed = FloatArray(EQ_FFT_BAR_COUNT)
        var smoothedPeak = 0f
        // Row 770: paused and decayed to nothing, the loop leaves instead of asking for a frame every vsync with the
        // bars at zero. The effect is keyed on [playing], so it starts again the moment playback does.
        var settled = false
        while (isActive && !settled) {
            withFrameNanos {
                val frame = AuraVisualizerHub.fftFrame.value
                val fresh = frame != null &&
                    (System.currentTimeMillis() - frame.atMs) < 2_500L
                val targetPeak = if (playing && fresh) frame!!.peak else smoothedPeak * 0.92f
                smoothedPeak += (targetPeak - smoothedPeak) * if (targetPeak > smoothedPeak) 0.4f else 0.15f
                val targets = if (playing && fresh) frame!!.bars else FloatArray(EQ_FFT_BAR_COUNT) { i ->
                    smoothed[i] * 0.92f
                }
                for (i in smoothed.indices) {
                    val t = targets.getOrElse(i) { 0f }
                    smoothed[i] += (t - smoothed[i]) * if (t > smoothed[i]) 0.45f else 0.18f
                }
                val peakOut = smoothedPeak.coerceIn(0f, 1f)
                val hasSignal = attached && fresh
                // HALLAZGO-055: with no signal and the decay converged, publish the Zero
                // singleton — same reference every frame, so the meter subtree stops
                // re-validating (and stops allocating a FloatArray copy) while idle.
                snapshot.value =
                    if (!hasSignal && eqFftConvergedToZero(smoothed, peakOut, EQ_FFT_ZERO_EPSILON)) {
                        EqFftSnapshot.Zero
                    } else {
                        EqFftSnapshot(
                            bars = smoothed.copyOf(),
                            peak = peakOut,
                            hasSignal = hasSignal,
                        )
                    }
                settled = eqFftMeterSettled(playing, smoothed, peakOut)
            }
        }
        if (settled) snapshot.value = EqFftSnapshot.Zero
    }

    return snapshot
}

/** How strongly the spectrum shows behind the curve (row 1132): present, never louder than the curve on top. */
private const val EQ_FFT_BACKDROP_ALPHA = 0.30f

/** The live spectrum as the panel's backdrop (row 1132): the same bars and saturation line as before, dim, behind the curve. */
@Composable
private fun EqFftMeter(
    snapshot: EqFftSnapshot,
    skin: AuraPanelSkin,
    modifier: Modifier = Modifier,
) {
    val accent = skin.accent
    Canvas(modifier = modifier) {
        val barGap = 3.dp.toPx()
        val barWidth = ((size.width - barGap * (EQ_FFT_BAR_COUNT - 1)) / EQ_FFT_BAR_COUNT).coerceAtLeast(2f)
        val h = size.height
        snapshot.bars.forEachIndexed { i, level ->
            val x = i * (barWidth + barGap)
            val barH = (level * h * 0.92f).coerceAtLeast(if (level > 0.02f) 2.dp.toPx() else 0f)
            if (barH > 0f) {
                drawRoundRect(
                    color = eqFftTrafficColor(level, accent).copy(alpha = EQ_FFT_BACKDROP_ALPHA),
                    topLeft = Offset(x, h - barH),
                    size = androidx.compose.ui.geometry.Size(barWidth, barH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                )
            }
        }
        val satY = h * (1f - EQ_FFT_SATURATE_THRESHOLD * 0.92f)
        drawLine(
            accent.copy(alpha = EQ_FFT_BACKDROP_ALPHA * 0.8f),
            Offset(0f, satY),
            Offset(size.width, satY),
            1.dp.toPx(),
        )
    }
}

/** Slider throw at phone width. Grown by [eqVerticalScale] when the pane is wider. */
private val BAND_SLIDER_TRAVEL = 200.dp

/**
 * Height of the curve panel's graph at phone width (row 1132): the curve with its draggable nodes and the live FFT behind
 * it share it, where the 130 dp preview and the 72 dp meter used to stack.
 */
private val EQ_CURVE_HEIGHT = 180.dp

/** The curve keeps ±[EqConstants.GAIN_MAX] inside this share of the graph's half height (the preview's 0.85). */
private const val EQ_CURVE_SPAN = 0.85f

/** Horizontal room at each end of the curve, so the first and last nodes are drawn and grabbed whole. */
private val EQ_CURVE_NODE_INSET = 14.dp

/** The band labels under the curve grow with the system font up to this scale, no further (row 1144). */
private const val EQ_CURVE_LABEL_MAX_FONT_SCALE = 1.5f

/** Least room between two band labels under the curve; closer than this, labels are thinned out (row 1144). */
private val EQ_CURVE_LABEL_GAP = 4.dp

/** How far above or below a node a finger may land and still take it (the parametric graph's 28 dp). */
private val EQ_CURVE_GRAB_RADIUS = 28.dp

/** Height of the interactive parametric-EQ graph at phone width. */
private val PEQ_GRAPH_HEIGHT = 220.dp

/** Hard ceiling on [eqVerticalScale] — the graphs may get roomier, never "gigante" (#50). */
private const val EQ_VERTICAL_SCALE_MAX = 1.45f

/**
 * Width at which the graphs are considered "phone sized" and keep their original heights exactly. Anything
 * narrower than this scales by 1f, so the whole growth path is inert on a normal phone.
 */
private val EQ_CURVE_SCALE_BASE_WIDTH = 400.dp

/**
 * How much taller the EQ's fixed-height elements (band travel, curve preview, PEQ graph) should get for the
 * width actually available. 1f at or below [base] — so a phone is byte-for-byte unchanged — then grows in
 * proportion to the extra width and is clamped at [EQ_VERTICAL_SCALE_MAX].
 *
 * Deliberately sub-linear in effect: the owner's complaint (#50) is that an unfolded foldable makes everything
 * GIGANTIC, so this exists to stop the graphs looking like squashed strips next to now-wider content, not to
 * scale the UI up with the screen.
 */
private fun eqVerticalScale(available: Dp, base: Dp): Float =
    if (available <= base) 1f else (available / base).coerceAtMost(EQ_VERTICAL_SCALE_MAX)

/**
 * The EQ controls (row 1132, «C · Estudio»): the curve panel with the live FFT behind it, the band inspector, the
 * preamp, the folded faders, the presets row and one group of rows for the rest. One column at every width (#49),
 * laid out inside a vertically-scrolling [Column] supplied by the caller.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.EqMainContent(
    skin: AuraPanelSkin,
    viewModel: AxionEqViewModel,
    enabled: Boolean,
    graphicEnabled: Boolean,
    bandGains: FloatArray,
    selectionGains: FloatArray,
    preamp: Float,
    autoEqActive: Boolean,
    isDirty: Boolean,
    customProfiles: List<SavedEQProfile>,
    eqMode: EqMode,
    peqBands: List<ParametricEQBand>,
    onManageClick: () -> Unit,
    onDeviceClick: () -> Unit,
    onAutoEqClick: () -> Unit,
    onSliderDragActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val highPerf by rememberPreference(HighPerformanceModeKey, false)
    val fftDefault = remember(highPerf, context) { eqFftMeterDefaultEnabled(context, highPerf) }
    val (fftMeterEnabled, onFftMeterChange) = rememberPreference(EqFftMeterEnabledKey, fftDefault)

    // HALLAZGO-053: Android 14+ refuses Visualizer init (ERROR_NO_INIT, -3) without RECORD_AUDIO,
    // and the app only ever asked for it for voice search — the meter sat on "Sin señal" forever
    // on the owner's device. The hub flags the blocked capture; ask for the permission here (the
    // only screen that shows the meter) and re-arm the capture the moment it is granted.
    val fftNeedsPermission by AuraVisualizerHub.needsPermission.collectAsState()
    val recordAudioLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) AuraVisualizerHub.onPermissionGranted()
    }
    LaunchedEffect(fftMeterEnabled, fftNeedsPermission) {
        if (fftMeterEnabled && fftNeedsPermission) {
            recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val playerConnection = LocalPlayerConnection.current
    var audioSessionId by remember {
        mutableIntStateOf(playerConnection?.player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET)
    }
    var meterPlaying by remember { mutableStateOf(false) }
    // Row 770 (same idea as F-007): the crossfade swaps the service's ExoPlayer on every song, so a listener attached
    // once went stale after the first crossfade. Follow the service's playerFlow and move the listener to the live one.
    val livePlayer by remember(playerConnection) {
        playerConnection?.service?.playerFlow
            ?: kotlinx.coroutines.flow.MutableStateFlow<androidx.media3.exoplayer.ExoPlayer?>(null)
    }.collectAsState()
    DisposableEffect(playerConnection, livePlayer) {
        val player = livePlayer ?: playerConnection?.player
        if (player == null) {
            audioSessionId = C.AUDIO_SESSION_ID_UNSET
            meterPlaying = false
            onDispose { }
        } else {
            val fullListener = object : Player.Listener {
                override fun onAudioSessionIdChanged(sessionId: Int) {
                    audioSessionId = sessionId
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    // HALLAZGO-048: the hub holds ONE Visualizer for the process; a track change
                    // only refreshes the session id it should target, never re-attaches the effect.
                    audioSessionId = player.audioSessionId
                    meterPlaying = player.isPlaying || player.playWhenReady
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    meterPlaying = playing || player.playWhenReady
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    meterPlaying = player.isPlaying || player.playWhenReady
                    if (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING) {
                        val sid = player.audioSessionId
                        if (sid != audioSessionId) {
                            audioSessionId = sid
                        }
                    }
                }
            }
            player.addListener(fullListener)
            audioSessionId = player.audioSessionId
            meterPlaying = player.isPlaying || player.playWhenReady
            onDispose { player.removeListener(fullListener) }
        }
    }

    // C4 (row 334): the State is NOT read here. Reading it here recomposed this whole EQ column on every
    // display frame (up to 120 Hz) while music plays; only EqFftMeterLive reads it now, and the preamp
    // badge reads a 3-level derived value that changes only when its colour does.
    val fftSnapshotState = rememberEqFftMeter(
        audioSessionId = audioSessionId,
        enabled = fftMeterEnabled,
        playing = meterPlaying,
    )
    // Model output gain the same way the EQ engine does: the band-boost headroom is subtracted only while
    // «Headroom automático» is on (row 770); otherwise the engine applies the user's preamp as is.
    val autoHeadroom by rememberPreference(iad1tya.echo.music.constants.AutoHeadroomEnabledKey, false)
    val expectedGainDb = remember(preamp, bandGains, enabled, autoHeadroom) {
        eqFftExpectedGainDb(
            eqEnabled = enabled,
            autoHeadroom = autoHeadroom,
            userPreampDb = preamp.toDouble(),
            bandGainsDb = bandGains.map { it.toDouble() },
        )
    }
    val expectedGainState = rememberUpdatedState(expectedGainDb)
    val preampBadgePeak by remember(fftSnapshotState) {
        derivedStateOf {
            eqFftBadgeLevel(eqFftDisplayPeak(fftSnapshotState.value.peak, expectedGainState.value))
        }
    }

    // Row 1132 (owner 2026-12-13, «C · Estudio»): one reading order, top to bottom — the panel (live FFT dim at the back,
    // the curve bright on top: in Gráfico its nodes ARE the bands; in Paramétrico the parametric graph), the selected
    // band's inspector, the preamp, the faders folded, the presets row, and ONE group of rows for everything else.
    // Every control of fila 358 is still here; a row's sheet holds exactly the controls that row used to show inline.
    var openSheet by remember { mutableStateOf<EqSheetKind?>(null) }
    val bandQs = viewModel.graphicQs.collectAsState().value
    val bandTypes = viewModel.graphicTypes.collectAsState().value
    // The band the curve's nodes, the inspector and the typed values work on (Gráfico).
    var selectedBand by remember { mutableIntStateOf(0) }
    val sel = selectedBand.coerceIn(0, EqConstants.BAND_COUNT - 1)
    var typingBand by remember { mutableStateOf(false) }

    // C4 (row 334): only EqFftMeterLive reads the per-frame snapshot, inside the panel's graph.
    val fftUnderlay: @Composable BoxScope.() -> Unit = {
        if (fftMeterEnabled) {
            EqFftMeterLive(
                snapshotState = fftSnapshotState,
                expectedGainDb = expectedGainDb,
                skin = skin,
                // Review of row 1132: its own layer, so the per-frame meter repaints only itself — not the panel's curve,
                // labels and the parametric response that share the panel's clip layer.
                modifier = Modifier.matchParentSize().graphicsLayer(),
            )
        }
    }
    val panelHeader: @Composable () -> Unit = {
        EqPanelHeader(
            skin = skin,
            fftOn = fftMeterEnabled,
            // Mode toggle: Gráfico (10-band, EqConstants.BAND_COUNT, default) vs Paramétrico (5–8 free PEQ bands). Stays
            // enabled while Auto-EQ is active (Auto-EQ is a separate cascaded stage, not a lock).
            modeToggle = {
                EqModeToggle(
                    eqMode = eqMode,
                    enabled = graphicEnabled,
                    skin = skin,
                    onModeChange = { viewModel.setEqMode(it) },
                )
            },
            badge = {
                EqFftStatusBadge(
                    snapshotState = fftSnapshotState,
                    expectedGainDb = expectedGainDb,
                    skin = skin,
                    needsPermission = fftNeedsPermission,
                    onPermissionClick = { recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                )
            },
        )
    }

    when (eqMode) {
        EqMode.GRAPHIC -> {
            EqCurvePanel(
                skin = skin,
                header = panelHeader,
                underlay = fftUnderlay,
                bandGains = bandGains,
                enabled = graphicEnabled,
                selectedBand = sel,
                onSelectBand = { selectedBand = it },
                onBandChange = { i, v -> viewModel.setBandGainLive(i, v) },
                onBandCommit = { viewModel.commit() },
                onDragActiveChange = onSliderDragActiveChange,
                onLongPressBand = { selectedBand = it; typingBand = true },
            )
            EqBandInspector(
                skin = skin,
                band = sel,
                bandGains = bandGains,
                noticeGains = selectionGains,
                bandQs = bandQs,
                bandTypes = bandTypes,
                enabled = graphicEnabled,
                typing = typingBand,
                onTypingChange = { typingBand = it },
                onSelectBand = { selectedBand = it },
                onBandChange = { i, v -> viewModel.setBandGainLive(i, v) },
                onBandQChange = { i, q -> viewModel.setGraphicBandQLive(i, q) },
                onBandTypeChange = { i, t -> viewModel.setGraphicBandType(i, t) },
                onBandCommit = { viewModel.commit() },
                onReset = { viewModel.reset() },
            )
        }
        EqMode.PARAMETRIC -> PeqGraphEditor(
            bands = peqBands,
            enabled = graphicEnabled,
            onBandChange = { i, freq, q, gain, type ->
                viewModel.setPeqBand(i, freq, q, gain, type)
            },
            onBandCommit = { viewModel.commitPeq() },
            onAddBand = { viewModel.addPeqBand() },
            onRemoveBand = { viewModel.removePeqBand(it) },
            onReset = { viewModel.resetPeq() },
            skin = skin,
            header = panelHeader,
            underlay = fftUnderlay,
        )
    }

    // Preamp applies to both modes (graphic + parametric) so it stays visible always.
    PreampCard(
        skin = skin,
        preamp = preamp,
        enabled = enabled,
        fftPeak = if (fftMeterEnabled) preampBadgePeak else null,
        onPreampChange = { viewModel.setPreampLive(it) },
        onCommit = { viewModel.commit() },
        onDragActiveChange = onSliderDragActiveChange,
    )

    if (eqMode == EqMode.GRAPHIC) {
        // The ten faders, folded: the curve's nodes do the same. Unfolded they are exactly the faders of before.
        EqFadersFold(skin = skin) {
            BandEqCard(
                skin = skin,
                bandGains = bandGains,
                bandQs = bandQs,
                enabled = graphicEnabled,
                onBandChange = { i, v -> viewModel.setBandGainLive(i, v) },
                onBandCommit = { viewModel.commit() },
                onDragActiveChange = onSliderDragActiveChange,
            )
        }
    }

    // Factory presets drive/show the 10-band GRAPHIC curve only — hidden in PARAMETRIC mode where they'd be inaudible
    // and misleading; the saved ones show in both modes, as before. Row 1270: «Aura Universal Pro v2» shows in both (picking it
    // switches to GRAPHIC itself, applySavedProfile), and «Míos» goes without it; its chips keep customProfiles (its stored copy).
    val mineProfiles = remember(customProfiles) { AuraUniversalProV2.mine(customProfiles) }
    EqPresetsRow(
        skin = skin,
        graphic = eqMode == EqMode.GRAPHIC,
        // Selection reads the FROZEN gains while a finger is on a fader or a node (#181).
        selectionGains = selectionGains,
        enabled = graphicEnabled,
        customCount = mineProfiles.size,
        onPresetClick = { viewModel.applyPreset(it) },
        // Row 1234: the same call as any saved profile's chip in «Míos».
        onUniversalProV2Click = { viewModel.applySavedProfile(AuraUniversalProV2.profileIn(customProfiles)) },
        onOpenAll = { openSheet = EqSheetKind.PRESETS },
    )

    // ── Everything else: one group of rows ──────────────────────────────────────────────────────────
    // Both effects depend on the equalizer switch (EqBypass.toneStages), which is why they live here and not in Sonido.
    val (tidalSimulation, onTidalSimulationChange) = rememberPreference(TidalSimulationEnabledKey, defaultValue = true)
    val (deEsser, onDeEsserChange) = rememberPreference(DeEsserEnabledKey, defaultValue = DeEsserDefault)
    val verification by viewModel.verification.collectAsState()
    // Export / import EQ profiles (EQ curve + effects) as a JSON file.
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportProfiles(it) } }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importProfiles(it) } }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Auto-EQ picker lives here (not under Sonido). Active = its state, «Quitar» and «Cambiar»; inactive = the entry.
        EqGroupRow(
            skin = skin,
            first = true,
            last = false,
            icon = painterResource(R.drawable.headset_applemusic),
            title = if (autoEqActive) "Cambiar Auto-EQ (por auricular)" else "Auto-EQ (por auricular)",
            subtitle = if (autoEqActive) "Auto-EQ activo — tu EQ se suma encima" else null,
            onClick = {
                if (autoEqActive) ActionLog.tap(ActionId.EQ_AUTOEQ_CHANGE) else ActionLog.tap(ActionId.EQ_AUTOEQ_OPEN)
                onAutoEqClick()
            },
            trailing = if (autoEqActive) {
                {
                    androidx.compose.material3.TextButton(
                        onClick = { ActionLog.tap(ActionId.EQ_AUTOEQ_CLEAR); viewModel.clearAutoEq() },
                    ) {
                        Text("Quitar Auto-EQ", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                null
            },
        )
        EqGroupSlot(skin = skin, first = false, last = false) {
            AbCompareCard(
                enabled = enabled,
                referenceGainDb = viewModel.abReferenceGainDb.collectAsState().value,
                onPreview = { viewModel.previewBypass(it) },
            )
        }
        if (eqMode == EqMode.GRAPHIC) {
            // Guaranteed-audible check: an extreme curve for 5 s, then back to the user's tuning.
            EqGroupRow(
                skin = skin,
                first = false,
                last = false,
                icon = rememberVectorPainter(iad1tya.echo.music.ui.newui.AuraIcons.Play),
                title = "Prueba audible (5 s): graves −9 · agudos +9",
                onClick = { ActionLog.tap(ActionId.EQ_AUDIBLE_DEMO); viewModel.playAudibleDemo() },
                chevron = false,
            )
        }
        EqGroupRow(
            skin = skin,
            first = false,
            last = false,
            icon = painterResource(R.drawable.tune),
            title = stringResource(R.string.eq_effects_title),
            subtitle = stringResource(R.string.eq_tidal_signature_title) + ": " + (if (tidalSimulation) "sí" else "no") +
                " · " + stringResource(R.string.eq_de_esser_title) + ": " + (if (deEsser) "sí" else "no"),
            onClick = { openSheet = EqSheetKind.EFFECTS },
        )
        EqSpatialRow(skin = skin, onClick = { openSheet = EqSheetKind.SPATIAL })
        EqGroupRow(
            skin = skin,
            first = false,
            last = false,
            icon = painterResource(R.drawable.graphic_eq),
            title = "Herramientas",
            subtitle = "Medidor FFT en vivo · Verificar ecualizador",
            onClick = { openSheet = EqSheetKind.TOOLS },
        )
        // Assign EQ profiles to output devices (phone / Bluetooth), applied automatically on connect.
        EqGroupRow(
            skin = skin,
            first = false,
            last = false,
            icon = rememberVectorPainter(iad1tya.echo.music.ui.newui.AuraIcons.Device),
            title = "EQ por dispositivo",
            onClick = { ActionLog.tap(ActionId.EQ_PER_DEVICE); onDeviceClick() },
        )
        EqGroupRow(
            skin = skin,
            first = false,
            last = false,
            icon = rememberVectorPainter(iad1tya.echo.music.ui.newui.AuraIcons.Export),
            title = "Exportar perfiles",
            onClick = { ActionLog.tap(ActionId.EQ_EXPORT); exportLauncher.launch("aura-eq-perfiles.json") },
        )
        EqGroupRow(
            skin = skin,
            first = false,
            last = true,
            icon = rememberVectorPainter(iad1tya.echo.music.ui.newui.AuraIcons.Download),
            title = "Importar",
            onClick = { ActionLog.tap(ActionId.EQ_IMPORT); importLauncher.launch(arrayOf("application/json")) },
        )
    }
    verification?.let { EqVerificationDialog(result = it, onDismiss = viewModel::dismissVerification) }

    when (openSheet) {
        EqSheetKind.PRESETS -> EqSheetWindow(onDismiss = { openSheet = null }) {
            // Row 1270: in PARAMETRIC only its «Aura Universal Pro v2» entry.
            FactoryPresetGrid(
                skin = skin,
                // Same frozen-selection rule as the presets row (#181).
                bandGains = selectionGains,
                enabled = graphicEnabled,
                factoryPresets = eqMode == EqMode.GRAPHIC,
                onPresetClick = { viewModel.applyPreset(it) },
                // Row 1234: the same call as any saved profile's chip in «Míos».
                onUniversalProV2Click = { viewModel.applySavedProfile(AuraUniversalProV2.profileIn(customProfiles)) },
            )
            if (mineProfiles.isNotEmpty()) {
                CustomPresetRow(
                    customProfiles = mineProfiles,
                    bandGains = selectionGains,
                    enabled = enabled,
                    onApplyProfile = { viewModel.applySavedProfile(it) },
                    onEditClick = onManageClick,
                )
            }
        }
        EqSheetKind.EFFECTS -> EqSheetWindow(onDismiss = { openSheet = null }) {
            Material3SettingsGroup(
                title = stringResource(R.string.eq_effects_title),
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.tune),
                        title = { Text(stringResource(R.string.eq_tidal_signature_title)) },
                        description = { Text(stringResource(R.string.eq_tidal_signature_desc)) },
                        trailingContent = {
                            Switch(
                                checked = tidalSimulation,
                                onCheckedChange = onTidalSimulationChange,
                            )
                        },
                        onClick = { onTidalSimulationChange(!tidalSimulation) },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.tune),
                        title = { Text(stringResource(R.string.eq_de_esser_title)) },
                        description = { Text(stringResource(R.string.eq_de_esser_desc)) },
                        trailingContent = {
                            Switch(
                                checked = deEsser,
                                onCheckedChange = onDeEsserChange,
                            )
                        },
                        onClick = { onDeEsserChange(!deEsser) },
                    ),
                ),
            )
        }
        EqSheetKind.SPATIAL -> EqSheetWindow(onDismiss = { openSheet = null }) {
            SpatialAudioSection(skin = skin)
        }
        EqSheetKind.TOOLS -> EqSheetWindow(onDismiss = { openSheet = null }) {
            Material3SettingsGroup(
                title = "Herramientas",
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.graphic_eq),
                        title = { Text("Medidor FFT en vivo") },
                        description = {
                            Text(
                                if (highPerf || DeviceCapabilities.tier(context) == DeviceTier.LOW) {
                                    "Visualiza el espectro en tiempo real. Desactivado por defecto en Modo Rendimiento o gama baja."
                                } else {
                                    "Visualiza el espectro en tiempo real con semáforo verde / ámbar / cian."
                                },
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = fftMeterEnabled,
                                onCheckedChange = onFftMeterChange,
                            )
                        },
                        onClick = { onFftMeterChange(!fftMeterEnabled) },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.graphic_eq),
                        title = { Text("Verificar ecualizador") },
                        description = {
                            Text("Mide dentro del motor la ganancia en cada frecuencia y el pico con ruido rosa a −0.1 dBFS, y lo compara con la curva dibujada.")
                        },
                        onClick = { ActionLog.tap(ActionId.EQ_VERIFY); viewModel.runVerification() },
                    ),
                ),
            )
        }
        null -> Unit
    }

    Spacer(modifier = Modifier.height(60.dp))
}

/** The sheets of the group's rows (row 1132): each holds exactly the controls its row used to show inline. */
private enum class EqSheetKind { PRESETS, EFFECTS, SPATIAL, TOOLS }

/** One sheet: the app's bottom sheet (TV skin and remote focus included), its content scrolling. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqSheetWindow(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    iad1tya.echo.music.ui.component.AuraModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** The panel's plate (row 1132): solid, as every surface that does not float. */
private val EqPanelShape = AbsoluteSmoothCornerShape(20.dp, 60)

private fun Modifier.eqPanel(skin: AuraPanelSkin): Modifier =
    this
        .fillMaxWidth()
        .clip(EqPanelShape)
        .background(skin.fill)
        .border(1.dp, skin.line, EqPanelShape)

/**
 * The panel's header (row 1132): «• FFT» while the meter is on, Gráfico | Paramétrico, and the meter's badge in the
 * corner. It wraps to a second line when it does not fit (large font, «Requiere micrófono…»).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqPanelHeader(
    skin: AuraPanelSkin,
    fftOn: Boolean,
    modeToggle: @Composable () -> Unit,
    badge: @Composable () -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (fftOn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                    .clearAndSetSemantics {},
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(skin.accent.copy(alpha = 0.6f)),
                )
                Text(
                    text = "FFT",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        modeToggle()
        if (fftOn) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget),
            ) { badge() }
        }
    }
}

/** Gráfico: the panel with the FFT behind and the draggable curve on top, the band labels under it. */
@Composable
private fun EqCurvePanel(
    skin: AuraPanelSkin,
    header: @Composable () -> Unit,
    underlay: @Composable BoxScope.() -> Unit,
    bandGains: FloatArray,
    enabled: Boolean,
    selectedBand: Int,
    onSelectBand: (Int) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBandCommit: () -> Unit,
    onDragActiveChange: (Boolean) -> Unit,
    onLongPressBand: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .eqPanel(skin)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        header()
        // #49(c): the height follows the measured width (clamped by [eqVerticalScale]); EQ_CURVE_HEIGHT on a phone.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val graphHeight = EQ_CURVE_HEIGHT * eqVerticalScale(maxWidth, EQ_CURVE_SCALE_BASE_WIDTH)
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(graphHeight),
                ) {
                    underlay()
                    EqCurveEditor(
                        bandGains = bandGains,
                        enabled = enabled,
                        skin = skin,
                        selectedBand = selectedBand,
                        onSelectBand = onSelectBand,
                        onBandChange = onBandChange,
                        onBandCommit = onBandCommit,
                        onDragActiveChange = onDragActiveChange,
                        onLongPressBand = onLongPressBand,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                EqCurveFrequencyLabels(
                    skin = skin,
                    selectedBand = selectedBand,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(LocalDensity.current) { minOf(16.sp.toDp(), (16f * EQ_CURVE_LABEL_MAX_FONT_SCALE).dp) }),
                )
            }
        }
    }
}

/** X of band [index] of [count] on a curve [width] wide, [inset] kept free at each end. */
private fun eqCurveX(index: Int, count: Int, width: Float, inset: Float): Float =
    if (count < 2) width / 2f else inset + (width - 2f * inset) * index / (count - 1).toFloat()

/** Y of [gain] on a curve [height] tall — the preview's mapping (0 dB in the middle, ±GAIN_MAX at [EQ_CURVE_SPAN]). */
private fun eqCurveY(gain: Float, height: Float): Float {
    val mid = height / 2f
    return (mid - (gain / EqConstants.GAIN_MAX) * (mid * EQ_CURVE_SPAN)).coerceIn(0f, height)
}

/**
 * The gain under [y] on a curve [height] tall: the inverse of [eqCurveY], through the faders' absolute mapping
 * ([gainForFaderY], HALLAZGO-054) over the stretch from +GAIN_MAX to −GAIN_MAX.
 */
private fun eqCurveGainAt(y: Float, height: Float): Float {
    val mid = height / 2f
    val top = mid - mid * EQ_CURVE_SPAN
    return gainForFaderY(y - top, 2f * mid * EQ_CURVE_SPAN, EqConstants.GAIN_MIN, EqConstants.GAIN_MAX)
}

/** The band whose column is nearest to [x], or −1 with fewer than two bands. */
private fun eqCurveNearestBand(x: Float, width: Float, inset: Float, count: Int): Int {
    if (count < 2) return -1
    val span = (width - 2f * inset).coerceAtLeast(1f)
    return (((x - inset) / span) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

/**
 * Waits until the finger moves more than [slop] vertically (returns its Y) or lifts (returns NaN). Every change is
 * consumed on the Initial and the Main pass, as [EqBandSlider] does, so the page never sees an unconsumed move.
 */
private suspend fun AwaitPointerEventScope.awaitNodeSlopOrUp(id: PointerId, startY: Float, slop: Float): Float {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == id } ?: continue
        if (!change.pressed) {
            change.consume()
            return Float.NaN
        }
        change.consume()
        awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == id }?.consume()
        if (abs(change.position.y - startY) > slop) return change.position.y
    }
}

/** Follows the finger until it lifts, consuming every change on both passes; [onY] gets each new Y. */
private suspend fun AwaitPointerEventScope.trackNodeDrag(id: PointerId, onY: (Float) -> Unit) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == id } ?: continue
        if (!change.pressed) break
        change.consume()
        onY(change.position.y)
        awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == id }?.consume()
    }
}

/**
 * Gráfico's curve as the control (row 1132): one node per band. A finger that lands on a node (within
 * [EQ_CURVE_GRAB_RADIUS] of it, vertically) takes it: a tap selects the band, a long press opens «Escribir ganancia y Q»,
 * and a vertical drag sets its gain through the same setters as the faders. Anywhere else the touch is left to the page.
 *
 * Same walls as [EqBandSlider]: the page-scroll freeze counter (#51) and the frozen selection gains (#181) go up on the
 * DOWN, before any gain is written, and down in `finally` when the finger lifts; every change is consumed on both passes.
 * The mapping is absolute (no delta accumulation): the node follows the finger, offset by where it was grabbed.
 */
@Composable
private fun EqCurveEditor(
    bandGains: FloatArray,
    enabled: Boolean,
    skin: AuraPanelSkin,
    selectedBand: Int,
    onSelectBand: (Int) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBandCommit: () -> Unit,
    onDragActiveChange: (Boolean) -> Unit,
    onLongPressBand: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = skin.accent
    val gridColor = skin.hairline
    val nodeCore = MaterialTheme.colorScheme.surface
    val curveColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (enabled) accent else accent.copy(alpha = 0.35f),
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 500),
    )
    val latestGains = rememberUpdatedState(bandGains)
    val latestSelect = rememberUpdatedState(onSelectBand)
    val latestChange = rememberUpdatedState(onBandChange)
    val latestCommit = rememberUpdatedState(onBandCommit)
    val latestDrag = rememberUpdatedState(onDragActiveChange)
    val latestLongPress = rememberUpdatedState(onLongPressBand)
    Canvas(
        modifier = modifier.pointerInput(enabled) {
            if (!enabled) return@pointerInput
            val inset = EQ_CURVE_NODE_INSET.toPx()
            val grab = EQ_CURVE_GRAB_RADIUS.toPx()
            val slop = viewConfiguration.touchSlop
            val longPressMs = viewConfiguration.longPressTimeoutMillis
            awaitEachGesture {
                val w = size.width.toFloat()
                val h = size.height.toFloat()
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val gains = latestGains.value
                val band = eqCurveNearestBand(down.position.x, w, inset, gains.size)
                if (band < 0) return@awaitEachGesture
                val nodeY = eqCurveY(gains[band], h)
                if (abs(down.position.y - nodeY) > grab) return@awaitEachGesture
                down.consume()
                latestDrag.value(true)
                latestSelect.value(band)
                val grabOffset = down.position.y - nodeY
                var moved = false
                try {
                    val firstY = withTimeoutOrNull(longPressMs) { awaitNodeSlopOrUp(down.id, down.position.y, slop) }
                    if (firstY == null) {
                        // Long press: «Escribir ganancia y Q» for this band; the rest of the press moves nothing.
                        latestLongPress.value(band)
                        trackNodeDrag(down.id) { }
                    } else if (!firstY.isNaN()) {
                        moved = true
                        latestChange.value(band, eqCurveGainAt(firstY - grabOffset, h))
                        trackNodeDrag(down.id) { y -> latestChange.value(band, eqCurveGainAt(y - grabOffset, h)) }
                    }
                } finally {
                    latestDrag.value(false)
                    if (moved) latestCommit.value()
                }
            }
        },
    ) {
        val w = size.width
        val h = size.height
        val inset = EQ_CURVE_NODE_INSET.toPx()
        fun line(yFrac: Float, alpha: Float) = drawLine(
            gridColor.copy(alpha = alpha),
            Offset(0f, h * yFrac),
            Offset(w, h * yFrac),
            1.dp.toPx(),
        )
        line(0.5f, 0.4f)
        line(0.2f, 0.15f)
        line(0.8f, 0.15f)

        val n = bandGains.size
        if (n < 2) return@Canvas
        fun px(i: Int) = eqCurveX(i, n, w, inset)
        fun py(i: Int) = eqCurveY(bandGains.getOrElse(i) { 0f }, h)

        val curve = Path()
        val fill = Path()
        curve.moveTo(px(0), py(0))
        fill.moveTo(px(0), h)
        fill.lineTo(px(0), py(0))
        for (i in 1 until n) {
            val midX = (px(i - 1) + px(i)) / 2f
            curve.cubicTo(midX, py(i - 1), midX, py(i), px(i), py(i))
            fill.cubicTo(midX, py(i - 1), midX, py(i), px(i), py(i))
        }
        fill.lineTo(px(n - 1), h)
        fill.close()
        drawPath(
            fill,
            androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(curveColor.copy(alpha = 0.30f), curveColor.copy(alpha = 0f)),
                startY = 0f,
                endY = h,
            ),
        )
        if (enabled) {
            drawPath(curve, curveColor.copy(alpha = 0.15f), style = Stroke(width = 12.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
        drawPath(curve, curveColor, style = Stroke(width = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))

        for (i in 0 until n) {
            val c = Offset(px(i), py(i))
            if (i == selectedBand) {
                drawCircle(curveColor.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = c)
                drawCircle(curveColor, radius = 8.dp.toPx(), center = c)
                drawCircle(Color.White, radius = 8.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
            } else {
                drawCircle(nodeCore, radius = 5.5.dp.toPx(), center = c)
                drawCircle(curveColor, radius = 5.5.dp.toPx(), center = c, style = Stroke(width = 2.dp.toPx()))
            }
        }
    }
}

/**
 * The bands' names under the curve, each under its node; the selected one in the accent. Decorative for TalkBack.
 * Row 1144: the text stops growing at [EQ_CURVE_LABEL_MAX_FONT_SCALE] and, when the labels still do not fit side by side
 * (large font on a 360 dp phone), [eqCurveLabelsShown] thins them out so none overlap.
 */
@Composable
private fun EqCurveFrequencyLabels(skin: AuraPanelSkin, selectedBand: Int, modifier: Modifier = Modifier) {
    val muted = skin.inkMuted
    val accent = skin.accent
    Canvas(modifier = modifier) {
        val n = EqConstants.BAND_COUNT
        val inset = EQ_CURVE_NODE_INSET.toPx()
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = minOf(10.sp.toPx(), (10f * EQ_CURVE_LABEL_MAX_FONT_SCALE).dp.toPx())
        }
        val xs = FloatArray(n) { eqCurveX(it, n, size.width, inset) }
        val widths = FloatArray(n) { paint.measureText(EqConstants.FREQUENCY_LABELS[it]) }
        val shown = eqCurveLabelsShown(xs, widths, EQ_CURVE_LABEL_GAP.toPx(), selectedBand)
        for (i in 0 until n) {
            if (!shown[i]) continue
            paint.color = (if (i == selectedBand) accent else muted).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                EqConstants.FREQUENCY_LABELS[i],
                xs[i],
                size.height - 3.dp.toPx(),
                paint,
            )
        }
    }
}

/**
 * Which of the labels centred at [xs], [widths] wide, to draw so that none overlap (row 1144): every stride-th label
 * from the first, with the smallest stride whose neighbours keep [gap] between them (1 = all of them), plus the [selected]
 * band, which hides any other shown label it would touch.
 */
internal fun eqCurveLabelsShown(xs: FloatArray, widths: FloatArray, gap: Float, selected: Int): BooleanArray {
    val n = xs.size
    fun clash(a: Int, b: Int) = abs(xs[a] - xs[b]) < (widths[a] + widths[b]) / 2f + gap
    val stride = (1 until n).firstOrNull { s -> (0 until n - s step s).none { clash(it, it + s) } } ?: maxOf(n, 1)
    val shown = BooleanArray(n) { it % stride == 0 }
    if (selected in 0 until n) {
        for (i in 0 until n) if (i != selected && shown[i] && clash(i, selected)) shown[i] = false
        shown[selected] = true
    }
    return shown
}

/**
 * The selected band under the curve (row 1132) — today's «Ajuste manual por banda», moved: ‹ band ›, its gain and Q,
 * ✎ (type them) and ↺ (reset), the seven gain steps, the Q slider and buttons, and the filter type.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqBandInspector(
    skin: AuraPanelSkin,
    band: Int,
    bandGains: FloatArray,
    noticeGains: FloatArray,
    bandQs: FloatArray,
    bandTypes: IntArray,
    enabled: Boolean,
    typing: Boolean,
    onTypingChange: (Boolean) -> Unit,
    onSelectBand: (Int) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onBandQChange: (Int, Float) -> Unit,
    onBandTypeChange: (Int, Int) -> Unit,
    onBandCommit: () -> Unit,
    onReset: () -> Unit,
) {
    val sel = band
    val selGain = bandGains.getOrElse(sel) { 0f }
    val selQ = bandQs.getOrElse(sel) { EqConstants.Q.toFloat() }
    val selType = bandTypes.getOrElse(sel) { GRAPHIC_TYPE_AUTO }
    val label = EqConstants.FREQUENCY_LABELS[sel]
    val tv = iad1tya.echo.music.ui.utils.rememberAuraTvFocus()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(AuraShapes.Pill)
                    .background(skin.accent.copy(alpha = 0.16f)),
            ) {
                iad1tya.echo.music.ui.newui.AuraIconButton(
                    icon = iad1tya.echo.music.ui.newui.AuraIcons.ChevronLeft,
                    contentDescription = "Banda anterior",
                    onClick = { ActionLog.tap(ActionId.EQ_BAND); onSelectBand(sel - 1) },
                    enabled = enabled && sel > 0,
                    size = 18.dp,
                    tint = skin.accent,
                    modifier = Modifier.tvFocusable(enabled = tv, shape = CircleShape),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = skin.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                iad1tya.echo.music.ui.newui.AuraIconButton(
                    icon = iad1tya.echo.music.ui.newui.AuraIcons.ChevronRight,
                    contentDescription = "Banda siguiente",
                    onClick = { ActionLog.tap(ActionId.EQ_BAND); onSelectBand(sel + 1) },
                    enabled = enabled && sel < EqConstants.BAND_COUNT - 1,
                    size = 18.dp,
                    tint = skin.accent,
                    modifier = Modifier.tvFocusable(enabled = tv, shape = CircleShape),
                )
            }
            Text(
                text = "${"%+.1f".format(selGain)} dB · Q ${"%.2f".format(selQ)}",
                style = MaterialTheme.typography.labelLarge,
                color = skin.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            // Owner 2026-12-01: «quiero que cualquier control manual y del ecualizador yo pueda introducir manualmente los datos».
            iad1tya.echo.music.ui.newui.AuraIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "Escribir ganancia y Q de $label",
                onClick = { ActionLog.tap(ActionId.EQ_BAND); onTypingChange(true) },
                enabled = enabled,
                tint = skin.ink,
                modifier = Modifier
                    .tvFocusable(enabled = tv, shape = CircleShape)
                    .background(skin.fill, CircleShape),
            )
            iad1tya.echo.music.ui.newui.AuraIconButton(
                icon = Icons.Rounded.Replay,
                contentDescription = stringResource(R.string.eq_reset),
                onClick = { ActionLog.tap(ActionId.EQ_BANDS_RESET); onReset() },
                enabled = enabled,
                tint = skin.ink,
                modifier = Modifier
                    .tvFocusable(enabled = tv, shape = CircleShape)
                    .background(skin.fill, CircleShape),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // Coarse ±1 dB steps are audible at once; ±0.1 dB is for fine trimming.
            // Audible steps: ±1 dB is subtle on a phone, ±3 dB is clearly heard.
            // Owner 2026-12-01 («siento que no tengo un control manual»): ±0.1 dB fine steps, as the comment above promised.
            listOf(-3f to "−3", -1f to "−1", -0.1f to "−.1", 0f to "0", 0.1f to "+.1", 1f to "+1", 3f to "+3").forEach { (step, stepLabel) ->
                iad1tya.echo.music.ui.component.AuraOutlinedButton(
                    onClick = {
                        ActionLog.tap(ActionId.EQ_BAND_GAIN_STEP)
                        onBandChange(sel, if (step == 0f) 0f else selGain + step)
                        onBandCommit()
                    },
                    enabled = enabled,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(stepLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Q",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = skin.ink,
                modifier = Modifier.clearAndSetSemantics {},
            )
            Slider(
                value = selQ,
                onValueChange = { onBandQChange(sel, it) },
                onValueChangeFinished = onBandCommit,
                valueRange = PeqConstants.Q_MIN.toFloat()..PeqConstants.Q_MAX.toFloat(),
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Ancho de banda (Q)" },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                onClick = { ActionLog.tap(ActionId.EQ_BAND_Q_DOWN); onBandQChange(sel, selQ - 0.05f); onBandCommit() },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) { Text("Q −0.05", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                onClick = { ActionLog.tap(ActionId.EQ_BAND_Q_DEFAULT); onBandQChange(sel, EqConstants.Q.toFloat()); onBandCommit() },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) { Text("Q 1.41", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                onClick = { ActionLog.tap(ActionId.EQ_BAND_Q_UP); onBandQChange(sel, selQ + 0.05f); onBandCommit() },
                enabled = enabled,
                modifier = Modifier.weight(1f),
            ) { Text("Q +0.05", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        val typeOptions = listOf(
            GRAPHIC_TYPE_AUTO to "Auto",
            GRAPHIC_TYPE_PEAK to "Campana",
            GRAPHIC_TYPE_LOW_SHELF to "Graves",
            GRAPHIC_TYPE_HIGH_SHELF to "Agudos",
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            typeOptions.forEachIndexed { i, (code, typeLabel) ->
                SegmentedButton(
                    selected = selType == code,
                    onClick = { ActionLog.tap(ActionId.EQ_BAND_TYPE); if (enabled) onBandTypeChange(sel, code) },
                    enabled = enabled,
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = typeOptions.size),
                ) { Text(typeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        // Review of row 1132 (#181): read the frozen gains, so this line never comes or goes above a fader under the finger.
        if (kotlin.math.abs(noticeGains.getOrElse(sel) { 0f }) < 0.05f) {
            // A 0 dB band is bypassed by the engine, so Q and filter type cannot be heard on it.
            Text(
                "Esta banda está en 0 dB: súbela o bájala para oír los cambios de Q y tipo.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (EqConstants.FREQUENCIES[sel] < 100.0) {
            Text(
                "Las frecuencias muy graves (31 y 62 Hz) casi no se oyen en el altavoz del teléfono ni en audífonos pequeños.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (typing) {
        EqValuesDialog(
            title = "$label Hz",
            fields = listOf(
                EqNumberField("Ganancia (dB)", selGain.toDouble(), EqConstants.GAIN_MIN.toDouble(), EqConstants.GAIN_MAX.toDouble(), 1),
                EqNumberField("Q", selQ.toDouble(), PeqConstants.Q_MIN, PeqConstants.Q_MAX, 2),
            ),
            onDismiss = { onTypingChange(false) },
            onConfirm = { (gain, q) ->
                onTypingChange(false)
                onBandChange(sel, gain.toFloat())
                onBandQChange(sel, q.toFloat())
                onBandCommit()
            },
        )
    }
}

/** «Faders (10 bandas)»: folded by default (the curve is the control); unfolded, today's ten faders. */
@Composable
private fun EqFadersFold(skin: AuraPanelSkin, content: @Composable () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val tv = iad1tya.echo.music.ui.utils.rememberAuraTvFocus()
    val title = "Faders (${EqConstants.BAND_COUNT} bandas)"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .tvFocusable(enabled = tv, shape = EqPanelShape, scaleFocused = 1f)
                .eqPanel(skin)
                .semantics { stateDescription = if (expanded) "Desplegados" else "Plegados" }
                .clickable(onClickLabel = title, role = Role.Button) { expanded = !expanded }
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.sliders),
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!expanded) {
                    Text(
                        text = "Plegados: la curva ya es el control",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = iad1tya.echo.music.ui.newui.AuraIcons.ChevronDown,
                contentDescription = null,
                tint = skin.inkMuted,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = if (expanded) 180f else 0f },
            )
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            content()
        }
    }
}

/**
 * The presets as one row (row 1132): «Preajustes» with «Todos (N) · Míos (M)» — the sheet with every factory preset, its
 * description and the saved ones with ✎ — and the factory presets as one sliding row of chips (Gráfico only; row 1270: «Aura
 * Universal Pro v2» in both modes, so the row always shows).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqPresetsRow(
    skin: AuraPanelSkin,
    graphic: Boolean,
    selectionGains: FloatArray,
    enabled: Boolean,
    customCount: Int,
    onPresetClick: (FactoryPreset) -> Unit,
    onUniversalProV2Click: () -> Unit,
    onOpenAll: () -> Unit,
) {
    val tv = iad1tya.echo.music.ui.utils.rememberAuraTvFocus()
    // Owner 2026-12-15: compact (one sliding row) or every preset in view; stays as the user leaves it.
    val (expanded, onExpandedChange) = rememberPreference(iad1tya.echo.music.constants.EqPresetsExpandedKey, false)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Preajustes",
                style = iad1tya.echo.music.ui.newui.AuraType.MenuGroupLabel,
                color = skin.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                    .tvFocusable(enabled = tv, shape = AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(
                        onClick = { onExpandedChange(!expanded) },
                        contentDescription = if (expanded) "Vista compacta de preajustes" else "Ver todos los preajustes a la vista",
                    )
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    text = if (expanded) "Compacta" else "Ver todos",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent,
                    maxLines = 1,
                )
            }
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                    .tvFocusable(enabled = tv, shape = AuraShapes.Pill)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(onClick = onOpenAll, contentDescription = "Ver todos los preajustes")
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    text = if (graphic) "Todos (${FactoryPreset.entries.size + 1}) · Míos ($customCount)" else "Todos (1) · Míos ($customCount)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The match rule is the same as the sheet's grid (eqFactoryPresetMatch, registry #181), on the frozen gains.
        val selectedPreset = if (graphic) eqFactoryPresetMatch(selectionGains) else null
        val chips: @Composable (Modifier) -> Unit = { cell ->
            // Row 1234 (owner 2026-12-14): «Aura Universal Pro v2» first; no factory preset is within 1 dB of it in every
            // band, so it never shows selected together with one.
            EqPresetChip(
                skin = skin,
                name = AuraUniversalProV2.NAME,
                selected = AuraUniversalProV2.matches(selectionGains),
                enabled = enabled,
                tv = tv,
                onClick = { ActionLog.tap(ActionId.EQ_PROFILE_APPLY); onUniversalProV2Click() },
                modifier = cell,
            )
            // Row 1270: in Paramétrico only its chip (its tap switches to Gráfico itself).
            if (graphic) FactoryPreset.entries.forEach { preset ->
                key(preset) {
                    EqPresetChip(
                        skin = skin,
                        name = preset.displayName,
                        selected = selectedPreset == preset,
                        enabled = enabled,
                        tv = tv,
                        onClick = { ActionLog.tap(ActionId.EQ_PRESET); onPresetClick(preset) },
                        modifier = cell,
                    )
                }
            }
        }
        if (expanded) {
            // Owner 2026-12-17: every preset in view as a two-column grid of equal cells, not chips of every width.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cellWidth = (maxWidth - 8.dp) / 2
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2,
                ) { chips(Modifier.width(cellWidth)) }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) { chips(Modifier) }
        }
    }
}

@Composable
private fun EqPresetChip(
    skin: AuraPanelSkin,
    name: String,
    selected: Boolean,
    enabled: Boolean,
    tv: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
            .tvFocusable(enabled = tv, shape = AuraShapes.Pill)
            .clip(AuraShapes.Pill)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = when {
                !enabled -> skin.inkMuted
                selected -> skin.accent
                else -> skin.ink
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(AuraShapes.Pill)
                .background(if (selected) skin.accent.copy(alpha = 0.16f) else skin.fill)
                .border(if (selected) 1.5.dp else 1.dp, if (selected) skin.accent else skin.line, AuraShapes.Pill)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** One row of the screen's group (row 1132): a segment of one solid plate, its rows split by a hairline. */
private fun Modifier.eqGroupSegment(skin: AuraPanelSkin, first: Boolean, last: Boolean): Modifier {
    val corners = RoundedCornerShape(
        topStart = if (first) 20.dp else 0.dp,
        topEnd = if (first) 20.dp else 0.dp,
        bottomStart = if (last) 20.dp else 0.dp,
        bottomEnd = if (last) 20.dp else 0.dp,
    )
    val divider = skin.hairline
    return this
        .fillMaxWidth()
        .clip(corners)
        .background(skin.fill)
        .drawBehind {
            if (!last) {
                val stroke = 1.dp.toPx()
                val y = size.height - stroke / 2f
                drawLine(color = divider, start = Offset(50.dp.toPx(), y), end = Offset(size.width, y), strokeWidth = stroke)
            }
        }
}

/**
 * A row of the group: icon, title (and its state underneath), what it shows on the right, and › when it opens something.
 * Row 1144: with large font the [trailing] control goes under the title instead of beside it, so the title and its state
 * keep the row's width and wrap to their two lines instead of being cut (Auto-EQ with «Quitar Auto-EQ»).
 */
@Composable
private fun EqGroupRow(
    skin: AuraPanelSkin,
    first: Boolean,
    last: Boolean,
    icon: androidx.compose.ui.graphics.painter.Painter,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    chevron: Boolean = true,
) {
    val trailingBelow = trailing != null && LocalDensity.current.fontScale >= 1.3f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .tvFocusable(enabled = iad1tya.echo.music.ui.utils.rememberAuraTvFocus(), shape = RoundedCornerShape(12.dp), scaleFocused = 1f)
            .eqGroupSegment(skin, first, last)
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Icon(painter = icon, contentDescription = null, tint = skin.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = skin.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailingBelow) trailing?.invoke()
        }
        if (!trailingBelow) trailing?.invoke()
        if (chevron) {
            Icon(
                imageVector = iad1tya.echo.music.ui.newui.AuraIcons.ChevronRight,
                contentDescription = null,
                tint = skin.inkMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** A segment of the group that holds a control of its own (Comparar A/B), drawn as it always was. */
@Composable
private fun EqGroupSlot(skin: AuraPanelSkin, first: Boolean, last: Boolean, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .eqGroupSegment(skin, first, last)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        content()
    }
}

/** «Audio espacial» in the group: its state underneath (the chosen profile, or what it does while off); › its sheet. */
@Composable
private fun EqSpatialRow(skin: AuraPanelSkin, onClick: () -> Unit) {
    val spatialOn by rememberPreference(SpatialAudioEnabledKey, false)
    val profile by rememberEnumPreference(SpatialAudioProfileKey, SpatialAudioProfile.WIDE_SURROUND)
    EqGroupRow(
        skin = skin,
        first = false,
        last = false,
        icon = painterResource(R.drawable.spatial_tracking_apple),
        title = stringResource(R.string.spatial_audio_title),
        subtitle = if (spatialOn) stringResource(profile.titleRes) else stringResource(R.string.spatial_audio_summary),
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqOverlayDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val skin = rememberAuraPanelSkin()
    val premium = skin.darkGround
    if (premium) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            AuraDialogWindowEffects(enabled = true)
            CompositionLocalProvider(LocalAuraFloatingChrome provides true) {
                AuraFloatingSurface(
                    modifier = modifier
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth(),
                    shape = AuraShapes.Card,
                ) {
                    Box(modifier = Modifier.padding(18.dp)) {
                        content()
                    }
                }
            }
        }
    } else {
        BasicAlertDialog(onDismissRequest = onDismiss) {
            Surface(
                modifier = modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 320.dp),
                shape = AbsoluteSmoothCornerShape(30.dp, 60),
                color = iad1tya.echo.music.ui.newui.auraFloatingContainerColor(),
                contentColor = iad1tya.echo.music.ui.newui.auraFloatingContentColor(),
                tonalElevation = 8.dp,
            ) {
                Box(modifier = Modifier.padding(18.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun DeviceEqDialog(
    customProfiles: List<iad1tya.echo.music.eq.data.SavedEQProfile>,
    onPickFactory: (FactoryPreset, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = iad1tya.echo.music.eq.data.EqDeviceProfileStore
    val outputs = remember { store.connectedOutputs(context) }
    var autoApply by remember {
        mutableStateOf(store.isAutoApplyEnabled(context))
    }
    val assignments = remember {
        androidx.compose.runtime.mutableStateMapOf<String, String?>().apply {
            outputs.forEach {
                put(it.key, store.assignedProfileId(context, it.key))
            }
        }
    }
    val skin = rememberAuraPanelSkin()
    val ink = skin.ink
    val inkMuted = skin.inkMuted
    EqOverlayDialog(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = "EQ por dispositivo",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Asigna un perfil de EQ a cada salida. Se aplicará solo cuando se conecte ese dispositivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = inkMuted,
                )
                // Master feature switch — turning this OFF must NOT disable the equalizer itself.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Aplicar automáticamente",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ink,
                        )
                        Text(
                            "Si lo apagas, el EQ sigue igual; solo deja de cambiar al conectar un dispositivo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkMuted,
                        )
                    }
                    Switch(
                        checked = autoApply,
                        onCheckedChange = {
                            autoApply = it
                            store.setAutoApplyEnabled(context, it)
                        },
                    )
                }
                outputs.forEach { out ->
                    var expanded by remember { mutableStateOf(false) }
                    val selectedName = customProfiles.firstOrNull { it.id == assignments[out.key] }?.name
                        ?: FactoryPreset.entries.firstOrNull { factoryProfileId(it) == assignments[out.key] }?.displayName
                        ?: "Ninguno"
                    Column {
                        Text(
                            out.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = ink,
                        )
                        Box {
                            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                                onClick = { ActionLog.tap(ActionId.EQ_DEVICE_PROFILE_OPEN); expanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.small,
                            ) { Text(selectedName) }
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                shape = iad1tya.echo.music.ui.newui.AuraShapes.Card,
                                containerColor = iad1tya.echo.music.ui.newui.auraFloatingContainerColor(),
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Ninguno") },
                                    onClick = {
                                        ActionLog.tap(ActionId.EQ_DEVICE_PROFILE_NONE)
                                        // Clear mapping only — never touches master EQ enable.
                                        assignments[out.key] = null
                                        store.assign(context, out.key, null)
                                        expanded = false
                                    },
                                )
                                customProfiles.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text(p.name) },
                                        onClick = {
                                            ActionLog.tap(ActionId.EQ_DEVICE_PROFILE_PICK)
                                            assignments[out.key] = p.id
                                            store.assign(context, out.key, p.id)
                                            expanded = false
                                        },
                                    )
                                }
                                // Owner 2026-12-01: the factory presets too, after the user's own profiles.
                                FactoryPreset.entries.forEach { preset ->
                                    DropdownMenuItem(
                                        text = { Text(preset.displayName) },
                                        onClick = {
                                            ActionLog.tap(ActionId.EQ_DEVICE_PROFILE_PICK)
                                            assignments[out.key] = factoryProfileId(preset)
                                            onPickFactory(preset) { id -> store.assign(context, out.key, id) }
                                            expanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { ActionLog.tap(ActionId.EQ_PER_DEVICE_DONE); onDismiss() }) { Text("Listo") }
            }
        }
    }
}

/**
 * The preamp (row 1132: a slim row under the inspector): «Preamp», the slider (−20 … +9 dB, row 790), the value (tap =
 * type it) and the meter's traffic light. From a 130 % font the label and value go above the slider.
 */
@Composable
private fun PreampCard(
    skin: AuraPanelSkin,
    preamp: Float,
    enabled: Boolean,
    fftPeak: Float?,
    onPreampChange: (Float) -> Unit,
    onCommit: () -> Unit,
    onDragActiveChange: (Boolean) -> Unit = {},
) {
    val accent = skin.accent
    val cardColor = if (enabled) {
        accent.copy(alpha = 0.10f)
    } else {
        skin.fill
    }
    val saturated = fftPeak != null && fftPeak >= EQ_FFT_SATURATE_THRESHOLD
    val nearSat = fftPeak != null && !saturated && fftPeak >= EQ_FFT_AMBER_THRESHOLD
    val badgeColor = when {
        saturated -> accent
        nearSat -> EqFftAmber
        else -> if (enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
    }

    val animatedBg by androidx.compose.animation.animateColorAsState(targetValue = cardColor)
    val stacked = LocalDensity.current.fontScale >= 1.3f

    // Owner 2026-12-01: tap the value to type the preamp.
    var typingPreamp by remember { mutableStateOf(false) }
    if (typingPreamp) {
        EqValuesDialog(
            title = "Preamp",
            fields = listOf(
                EqNumberField("Preamp (dB)", preamp.toDouble(), EqConstants.PREAMP_MIN.toDouble(), EqConstants.PREAMP_MAX.toDouble(), 1),
            ),
            onDismiss = { typingPreamp = false },
            onConfirm = { (db) ->
                typingPreamp = false
                onPreampChange(db.toFloat())
                onCommit()
            },
        )
    }
    val label: @Composable () -> Unit = {
        Text(
            text = "Preamp",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (enabled) accent else skin.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val valueBadge: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
                    .tvFocusable(enabled = iad1tya.echo.music.ui.utils.rememberAuraTvFocus(), shape = AuraShapes.Pill)
                    .clip(CircleShape)
                    .clickable(enabled = enabled) { typingPreamp = true },
            ) {
                Text(
                    text = "%+.1f dB".format(preamp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = badgeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(badgeColor.copy(alpha = if (enabled) 0.15f else 0.05f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            if (fftPeak != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(eqFftTrafficColor(fftPeak, accent)),
                )
            }
        }
    }
    // Edge-triggered drag notification: Slider fires onValueChange on EVERY tick, but the
    // page-level freeze counter (#51) needs exactly one TRUE paired with one FALSE per gesture.
    var preampDragging by remember { mutableStateOf(false) }
    val slider: @Composable (Modifier) -> Unit = { sliderModifier ->
        Slider(
            value = preamp,
            onValueChange = {
                if (!preampDragging) {
                    preampDragging = true
                    onDragActiveChange(true)
                }
                onPreampChange(it)
            },
            onValueChangeFinished = {
                if (preampDragging) {
                    preampDragging = false
                    onDragActiveChange(false)
                }
                onCommit()
            },
            valueRange = EqConstants.PREAMP_MIN..EqConstants.PREAMP_MAX,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = accent.copy(alpha = 0.2f),
            ),
            modifier = sliderModifier.semantics { contentDescription = "Preamplificador" },
        )
    }
    val plate = Modifier
        .fillMaxWidth()
        .clip(EqPanelShape)
        .background(animatedBg)
        .border(1.dp, skin.line, EqPanelShape)
        .padding(start = 14.dp, end = 10.dp, top = 2.dp, bottom = 2.dp)
    if (stacked) {
        Column(modifier = plate) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { label() }
                valueBadge()
            }
            slider(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = plate,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            label()
            slider(Modifier.weight(1f))
            valueBadge()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.SpatialAudioSection(skin: AuraPanelSkin) {
    val engineStatus by CustomEqualizerAudioProcessor.engineStatus.collectAsState()
    val engineLive = engineStatus == SuperpoweredEngineStatus.HEALTHY ||
        engineStatus == SuperpoweredEngineStatus.UNKNOWN
    val (enabled, onEnabledChange) = rememberPreference(SpatialAudioEnabledKey, false)
    val (profile, onProfileChange) = rememberEnumPreference(SpatialAudioProfileKey, SpatialAudioProfile.WIDE_SURROUND)
    LaunchedEffect(profile) {
        if (profile !in SpatialAudioProfile.uiProfiles) {
            onProfileChange(SpatialAudioProfile.WIDE_SURROUND)
        }
    }
    val accent = skin.accent
    val fill = skin.fill
    val line = skin.line
    val ink = skin.ink
    val inkMuted = skin.inkMuted

    Material3SettingsGroup(
        items = listOf(
            Material3SettingsItem(
                icon = painterResource(R.drawable.spatial_tracking_apple),
                title = { Text(stringResource(R.string.spatial_audio_title)) },
                description = { Text(stringResource(R.string.spatial_audio_summary)) },
                trailingContent = {
                    Switch(
                        checked = enabled,
                        enabled = engineLive,
                        onCheckedChange = { onEnabledChange(it) },
                        thumbContent = {
                            Icon(
                                painter = painterResource(id = if (enabled) R.drawable.check else R.drawable.close),
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                        },
                    )
                },
                onClick = { if (engineLive) onEnabledChange(!enabled) },
            ),
        ),
    )

    if (!enabled) return

    Text(
        text = stringResource(R.string.spatial_audio_profiles_label),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold),
        color = accent,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
    ) {
        SpatialAudioProfile.uiProfiles.forEach { item ->
            val selected = profile == item
            val shape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .weight(1f, fill = true)
                    .clip(shape)
                    .background(if (selected) accent.copy(alpha = 0.12f) else fill)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) accent else line,
                        shape = shape,
                    )
                    .clickable(enabled = engineLive) { onProfileChange(item) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(item.titleRes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) accent else ink,
                    )
                    Text(
                        text = stringResource(item.summaryRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = inkMuted,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FactoryPresetGrid(
    skin: AuraPanelSkin,
    bandGains: FloatArray,
    enabled: Boolean,
    factoryPresets: Boolean,
    onPresetClick: (FactoryPreset) -> Unit,
    onUniversalProV2Click: () -> Unit,
) {
    val accent = skin.accent
    val fill = skin.fill
    val line = skin.line
    val ink = skin.ink
    val inkMuted = skin.inkMuted

    // Derived from the CANONICAL enum order on purpose: several curves can match within the 0.5 dB
    // tolerance (FLAT matches anything near zero), so the winner must not depend on display order.
    // The match rule itself lives in eqFactoryPresetMatch (pure, JVM-tested — registry #181).
    // Row 1270: [factoryPresets] false (Paramétrico) = only the «Aura Universal Pro v2» entry, no grid and no description.
    val selectedPreset = if (factoryPresets) eqFactoryPresetMatch(bandGains) else null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            // Same group label as every other section on this screen and in Settings (Material3SettingsGroup).
            text = "Preajustes audiófilos",
            style = iad1tya.echo.music.ui.newui.AuraType.MenuGroupLabel,
            color = inkMuted,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        // Row 1234 (owner 2026-12-14): «Aura Universal Pro v2» first, on a row of its own so the grid's row balancing below
        // stays as it was; never selected together with a factory preset (see the presets row).
        val universalProV2Selected = AuraUniversalProV2.matches(bandGains)
        val universalProV2Shape = RoundedCornerShape(14.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(universalProV2Shape)
                .background(if (universalProV2Selected) accent.copy(alpha = 0.12f) else fill)
                .border(
                    width = if (universalProV2Selected) 2.dp else 1.dp,
                    color = if (universalProV2Selected) accent else line,
                    shape = universalProV2Shape,
                )
                .clickable(enabled = enabled) { ActionLog.tap(ActionId.EQ_PROFILE_APPLY); onUniversalProV2Click() }
                .padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (universalProV2Selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = AuraUniversalProV2.NAME,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (universalProV2Selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (enabled) ink else inkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (factoryPresets) FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 3,
        ) {
            // Display order: short names first so FlowRow doesn't look jagged; last FULL row of 3
            // always holds the 3 longest names (by char count, desc-alpha tie-break) so wide chips
            // are grouped together instead of a long name appearing alone on the final row.
            // Selection still uses canonical enum order above (do not move the active chip to front).
            val displayPresets = remember {
                val sorted = FactoryPreset.entries.sortedWith(
                    compareBy({ it.displayName.length }, { it.displayName }),
                )
                val orphanCount = sorted.size % 3
                if (orphanCount == 0) {
                    sorted
                } else {
                    // Isolate the last (3 + orphanCount) items; re-sort them desc so the 3 longest
                    // occupy the last full row and the orphan(s) trail behind.
                    val pivotIdx = sorted.size - (3 + orphanCount)
                    val head = sorted.take(pivotIdx)
                    val tail = sorted.drop(pivotIdx).sortedWith(
                        compareByDescending<FactoryPreset> { it.displayName.length }
                            .thenByDescending { it.displayName },
                    )
                    head + tail
                }
            }
            displayPresets.forEach { preset ->
                key(preset) {
                    val isSelected = selectedPreset == preset
                    val shape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .clip(shape)
                            .background(if (isSelected) accent.copy(alpha = 0.12f) else fill)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) accent else line,
                                shape = shape,
                            )
                            .clickable(enabled = enabled) { ActionLog.tap(ActionId.EQ_PRESET); onPresetClick(preset) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (enabled) ink else inkMuted,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedPreset != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .clip(AbsoluteSmoothCornerShape(12.dp, 60))
                    .background(accent.copy(alpha = 0.08f))
                    .then(Modifier.border(1.dp, line, AbsoluteSmoothCornerShape(12.dp, 60)))
                    .padding(12.dp),
            ) {
                Text(
                    text = selectedPreset?.description ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = skin.inkMuted,
                )
            }
        }
    }
}

/**
 * Row 921 — «Comparar A/B»: hold to hear the reference B (equalizer and its effects bypassed, played at A's level
 * so the louder one does not win), release to hear your sound A. Graphic and parametric modes alike. Saves nothing;
 * leaving the screen releases it (the gesture's `finally` and AxionEqViewModel.onCleared). Unavailable, with the
 * reason shown, while «Modo Fidelidad» is on or the equalizer is off.
 */
@Composable
private fun AbCompareCard(
    enabled: Boolean,
    referenceGainDb: Double?,
    onPreview: (Boolean) -> Unit,
) {
    val fidelityOn = iad1tya.echo.music.ui.component.rememberFidelityModeOn()
    val active = enabled && !fidelityOn
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        iad1tya.echo.music.ui.component.AuraOutlinedButton(
            onClick = {},
            enabled = active,
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(active) {
                    if (!active) return@pointerInput
                    detectTapGestures(onPress = {
                        onPreview(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            onPreview(false)
                        }
                    })
                },
        ) { Text(stringResource(R.string.eq_ab_compare_button)) }
        val note = when {
            fidelityOn -> stringResource(R.string.eq_ab_compare_unavailable_fidelity)
            !enabled -> stringResource(R.string.eq_ab_compare_needs_eq)
            referenceGainDb != null -> stringResource(
                R.string.eq_ab_compare_listening_b,
                "%+.1f".format(referenceGainDb),
            )
            else -> stringResource(R.string.eq_ab_compare_desc)
        }
        Text(
            note,
            style = MaterialTheme.typography.labelSmall,
            color = if (referenceGainDb != null && active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The ten faders. Row 1132: folded under «Faders (10 bandas)» ([EqFadersFold]); the per-band panel, «Prueba audible» and
 * «Restablecer» that used to follow them moved to [EqBandInspector] and the screen's group of rows.
 */
@Composable
private fun BandEqCard(
    skin: AuraPanelSkin,
    bandGains: FloatArray,
    bandQs: FloatArray,
    enabled: Boolean,
    onBandChange: (Int, Float) -> Unit,
    onBandCommit: () -> Unit,
    onDragActiveChange: (Boolean) -> Unit = {},
) {
    val plate = skin.fill
    val line = skin.line
    // True only after a VERTICAL fader move — used to freeze page scroll, not to lock band pan.
    var bandDragActive by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.extraLarge)
                .background(plate)
                .then(Modifier.border(1.dp, line, MaterialTheme.shapes.extraLarge))
                .padding(vertical = 16.dp),
        ) {
            // #49(b)/(owner request, 2026-08-18): the band row used to fall back to a `horizontalScroll`
            // Row (every band a hard 46dp Column) whenever the pane was narrower than the ~502dp all 10
            // bands need at that fixed width — i.e. on essentially every phone. That scroll container was
            // the actual cause of TWO complaints at once: not all bands were visible without swiping, AND
            // dragging a fader vertically also panned the row horizontally, because a real-world drag is
            // never perfectly vertical and `horizontalScroll` claims any horizontal delta in the gesture
            // regardless of who else wants it. Always giving each band an equal `weight(1f)` share — never
            // falling back to the scrolling narrow-column layout — fixes both: all BAND_COUNT sliders are
            // always on-screen (narrower on a phone, wider on a tablet), and with no horizontalScroll on
            // this Row there is nothing left to compete with a vertical fader drag.
            //
            // The count is ALWAYS EqConstants.BAND_COUNT (never a literal), so this follows the engine.
            val bandCount = EqConstants.BAND_COUNT
            val intrinsicRowWidth =
                (BAND_SLIDER_MIN_WIDTH * bandCount) +
                    (BAND_SLIDER_SPACING * (bandCount - 1)) +
                    (BAND_ROW_HORIZONTAL_PADDING * 2)
            // Taller travel on a big screen: 200dp of throw on a 900dp-wide pane reads as a squashed strip.
            // Scales off the SAME measured width, and is clamped so it can only ever grow modestly (#50 —
            // the complaint is that things get too big, so this never runs away).
            val travel = BAND_SLIDER_TRAVEL * eqVerticalScale(maxWidth, intrinsicRowWidth)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = BAND_ROW_HORIZONTAL_PADDING),
                horizontalArrangement = Arrangement.spacedBy(BAND_SLIDER_SPACING),
            ) {
                for (band in 0 until bandCount) {
                    EqBandSlider(
                        label = EqConstants.FREQUENCY_LABELS[band],
                        value = bandGains.getOrElse(band) { 0f },
                        q = bandQs.getOrElse(band) { EqConstants.Q.toFloat() },
                        enabled = enabled,
                        accent = skin.accent,
                        onValueChange = { onBandChange(band, it) },
                        onValueChangeFinished = onBandCommit,
                        travel = travel,
                        onDragActiveChange = { active ->
                            bandDragActive = active
                            onDragActiveChange(active)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Gráfico | Paramétrico in the panel's header (row 1132): two tabs of one dial, same actions as before. */
@Composable
private fun EqModeToggle(
    eqMode: EqMode,
    enabled: Boolean,
    skin: AuraPanelSkin,
    onModeChange: (EqMode) -> Unit,
) {
    val tv = iad1tya.echo.music.ui.utils.rememberAuraTvFocus()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(AuraShapes.Pill)
            .background(skin.fill)
            .selectableGroup(),
    ) {
        EqModeCell(
            label = "Gráfico",
            selected = eqMode == EqMode.GRAPHIC,
            enabled = enabled,
            skin = skin,
            tv = tv,
            onClick = { ActionLog.tap(ActionId.EQ_MODE_GRAPHIC); if (enabled) onModeChange(EqMode.GRAPHIC) },
        )
        EqModeCell(
            label = "Paramétrico",
            selected = eqMode == EqMode.PARAMETRIC,
            enabled = enabled,
            skin = skin,
            tv = tv,
            onClick = { ActionLog.tap(ActionId.EQ_MODE_PARAMETRIC); if (enabled) onModeChange(EqMode.PARAMETRIC) },
        )
    }
}

@Composable
private fun EqModeCell(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    skin: AuraPanelSkin,
    tv: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = iad1tya.echo.music.ui.newui.AuraSpacing.MinTouchTarget)
            .tvFocusable(enabled = tv, shape = AuraShapes.Pill)
            .clip(AuraShapes.Pill)
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = when {
                !enabled -> skin.inkMuted
                selected -> skin.accent
                else -> skin.ink
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(AuraShapes.Pill)
                .then(if (selected) Modifier.background(skin.accent.copy(alpha = 0.18f)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────────────────────────
// Interactive, drag-to-shape parametric EQ editor.
//
// The user shapes the sound by dragging dots on a live frequency-response curve (à la Wavelet /
// Poweramp / Neutron) instead of typing numbers. Horizontal drag = frequency (log), vertical = gain.
// The combined response is the per-band RBJ biquad magnitude summed in dB — the SAME formulas as
// [iad1tya.echo.music.eq.audio.BiquadFilter] so the drawn curve matches what you'll hear. The exact
// Hz / Q / dB stay visible (and editable via the Q slider + type selector) for purists.
// ─────────────────────────────────────────────────────────────────────────────────────────────────

// Reference sample rate for the on-screen magnitude curve. The real chain runs at the device rate,
// but for frequencies well below Nyquist the curve shape is rate-independent; 44.1 kHz is the natural
// reference and matches BiquadFilter's omega = 2π·f / sampleRate.
private const val PEQ_GRAPH_SAMPLE_RATE = 44100.0
private const val PEQ_FREQ_MIN = 20.0
private const val PEQ_FREQ_MAX = 20000.0
private const val PEQ_GAIN_RANGE = 18.0 // ±18 dB → full canvas height.

// ── Log-frequency X mapping (20 Hz … 20 kHz) ──────────────────────────────────────────────────────
private val LOG_F_MIN = ln(PEQ_FREQ_MIN)
private val LOG_F_SPAN = ln(PEQ_FREQ_MAX) - ln(PEQ_FREQ_MIN)

private fun freqToX(freq: Double, width: Float): Float {
    val t = ((ln(freq.coerceIn(PEQ_FREQ_MIN, PEQ_FREQ_MAX)) - LOG_F_MIN) / LOG_F_SPAN).toFloat()
    return t * width
}

private fun xToFreq(x: Float, width: Float): Double {
    val t = if (width <= 0f) 0.0 else (x / width).toDouble().coerceIn(0.0, 1.0)
    return kotlin.math.exp(LOG_F_MIN + t * LOG_F_SPAN)
}

// ── Linear gain Y mapping (+18 dB at top, 0 dB centered, −18 dB at bottom) ────────────────────────
private fun gainToY(gain: Double, height: Float): Float {
    val t = ((PEQ_GAIN_RANGE - gain.coerceIn(-PEQ_GAIN_RANGE, PEQ_GAIN_RANGE)) / (2.0 * PEQ_GAIN_RANGE)).toFloat()
    return t * height
}

private fun yToGain(y: Float, height: Float): Double {
    val t = if (height <= 0f) 0.5 else (y / height).toDouble().coerceIn(0.0, 1.0)
    return PEQ_GAIN_RANGE - t * (2.0 * PEQ_GAIN_RANGE)
}

/**
 * Magnitude (dB) of a single RBJ biquad band at frequency [f], evaluating |H(e^jω)| from the same
 * peaking / low-shelf / high-shelf coefficients [BiquadFilter] computes. We build the (b0,b1,b2 / a1,a2)
 * set (a0 normalized to 1) then evaluate H(z) = B(z)/A(z) at z = e^jω, ω = 2π·f / Fs.
 *
 * LSC/HSC use shelfSlope S = 1.0 to match BiquadFilter's default. A near-flat band returns ~0 dB.
 */
private fun bandMagnitudeDb(band: ParametricEQBand, f: Double): Double =
    iad1tya.echo.music.eq.EqResponse.bandMagnitudeDb(band, f, PEQ_GRAPH_SAMPLE_RATE)

/** Combined response (dB) = sum of every band's magnitude in dB at frequency [f]. Same math as the engine. */
private fun combinedMagnitudeDb(bands: List<ParametricEQBand>, f: Double): Double =
    iad1tya.echo.music.eq.EqResponse.combinedMagnitudeDb(bands, f, PEQ_GRAPH_SAMPLE_RATE)

private val PEQ_NODE_COLORS = listOf(
    0xFF4FC3F7, 0xFFFF8A65, 0xFFBA68C8, 0xFF81C784,
    0xFFFFD54F, 0xFF4DD0E1, 0xFFF06292, 0xFF9575CD,
)

/**
 * Interactive drag-to-shape parametric EQ editor. The user drags filled circle nodes on a live
 * frequency-response graph to shape the sound; the exact Hz / Q / dB stay visible and a detail panel
 * exposes Q + filter type + remove for the selected band.
 *
 * @param onBandChange live setter — (index, freq?, q?, gain?, type?); the VM clamps every range.
 * @param onBandCommit persists on drag/slider settle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeqGraphEditor(
    bands: List<ParametricEQBand>,
    enabled: Boolean,
    onBandChange: (index: Int, freq: Double?, q: Double?, gain: Double?, type: FilterType?) -> Unit,
    onBandCommit: () -> Unit,
    onAddBand: () -> Unit,
    onRemoveBand: (index: Int) -> Unit,
    onReset: () -> Unit,
    skin: AuraPanelSkin,
    // Row 1132: in the screen's panel — its header (Gráfico | Paramétrico, the meter's badge) and the live FFT behind the graph.
    header: @Composable () -> Unit = {},
    underlay: @Composable BoxScope.() -> Unit = {},
) {
    // Selection survives add/remove: it's always coerced into the current 0..lastIndex below.
    var selectedIndex by remember { mutableStateOf(0) }
    // Remember the previous band count so we can auto-select the NEW (last) band right after an add.
    val prevCount = remember { mutableStateOf(bands.size) }
    LaunchedEffect(bands.size) {
        if (bands.size > prevCount.value) selectedIndex = bands.lastIndex // band added → select it
        prevCount.value = bands.size
    }
    // Keep selection valid for every render (removal, profile load, empty list).
    selectedIndex = if (bands.isEmpty()) 0 else selectedIndex.coerceIn(0, bands.lastIndex)
    val selected = bands.getOrNull(selectedIndex)

    val density = LocalDensity.current
    val primary = MaterialTheme.colorScheme.primary
    val curveColor = if (enabled) primary else primary.copy(alpha = 0.35f)
    val fillColor = curveColor.copy(alpha = 0.14f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val zeroLineColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface

    Column(
        modifier = Modifier
            .eqPanel(skin)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        header()
        Text(
            text = "Arrastra los puntos para dar forma al sonido",
            style = MaterialTheme.typography.bodySmall,
            color = labelColor,
        )

        // ── The interactive frequency-response graph ──────────────────────────────────────────────
        // #49(c) — height follows the measured width (clamped by [eqVerticalScale]); on a wide pane the extra
        // vertical room also makes the draggable nodes easier to grab. Exactly 220dp at phone width.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val peqGraphHeight = PEQ_GRAPH_HEIGHT * eqVerticalScale(maxWidth, EQ_CURVE_SCALE_BASE_WIDTH)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(peqGraphHeight)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.4f }),
        ) {
            underlay()
            // dp→px once, used by both the renderer and the hit-test/drag math.
            val touchRadiusPx = with(density) { 28.dp.toPx() }
            val nodeRadiusPx = with(density) { 9.dp.toPx() }
            val selectedRadiusPx = with(density) { 13.dp.toPx() }
            // Always read the LIVE band positions in the gesture (without relaunching pointerInput), so hit-testing
            // a node is correct even right after another node was moved.
            val latestBands = rememberUpdatedState(bands)

            // ONE unified gesture: select the grabbed node on touch-DOWN (immediate, NO touch-slop) and drag it
            // until the finger lifts. A single pointerInput keyed on Unit (never relaunches mid-interaction) avoids
            // the tap-vs-drag detector conflict that made nodes hard to grab and made switching to another node
            // fail. drag() applies every move with no slop, so dragging is immediate and precise.
            val gestureModifier = if (enabled) {
                Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val idx = nearestNode(latestBands.value, down.position, w, h, touchRadiusPx)
                        if (idx < 0) return@awaitEachGesture
                        selectedIndex = idx
                        down.consume()
                        var moved = false
                        drag(down.id) { change ->
                            moved = true
                            val p = change.position
                            val freq = xToFreq(p.x.coerceIn(0f, w), w)
                            val gain = yToGain(p.y.coerceIn(0f, h), h)
                            onBandChange(idx, freq, null, gain, null)
                            change.consume()
                        }
                        if (moved) onBandCommit()
                    }
                }
            } else {
                Modifier
            }

            Canvas(modifier = Modifier.fillMaxSize().then(gestureModifier)) {
                val w = size.width
                val h = size.height
                val strokePx = 2.5.dp.toPx()

                // Horizontal gain gridlines: 0 dB emphasized, faint at ±6 / ±12.
                drawLine(zeroLineColor.copy(alpha = 0.55f), Offset(0f, gainToY(0.0, h)), Offset(w, gainToY(0.0, h)), 1.5.dp.toPx())
                for (g in listOf(6.0, 12.0)) {
                    val a = 0.22f
                    drawLine(gridColor.copy(alpha = a), Offset(0f, gainToY(g, h)), Offset(w, gainToY(g, h)), 1.dp.toPx())
                    drawLine(gridColor.copy(alpha = a), Offset(0f, gainToY(-g, h)), Offset(w, gainToY(-g, h)), 1.dp.toPx())
                }
                // Vertical frequency gridlines + labels at 100 / 1k / 10k.
                val freqGuides = listOf(100.0 to "100", 1000.0 to "1k", 10000.0 to "10k")
                for ((fg, lbl) in freqGuides) {
                    val x = freqToX(fg, w)
                    drawLine(gridColor.copy(alpha = 0.18f), Offset(x, 0f), Offset(x, h), 1.dp.toPx())
                    drawContext.canvas.nativeCanvas.apply {
                        val paint = android.graphics.Paint().apply {
                            color = labelColor.copy(alpha = 0.8f).toArgb()
                            textSize = 9.dp.toPx()
                            isAntiAlias = true
                        }
                        drawText(lbl, x + 4.dp.toPx(), h - 4.dp.toPx(), paint)
                    }
                }

                // Combined response curve (one sample per pixel column) + a soft fill under it.
                if (bands.isNotEmpty() && w >= 1f) {
                    val steps = w.toInt().coerceAtLeast(2)
                    val curve = Path()
                    val fill = Path()
                    val mid = gainToY(0.0, h)
                    var first = true
                    for (i in 0..steps) {
                        val x = w * i / steps
                        val f = xToFreq(x, w)
                        val db = combinedMagnitudeDb(bands, f)
                        val y = gainToY(db, h).coerceIn(0f, h)
                        if (first) {
                            curve.moveTo(x, y)
                            fill.moveTo(x, mid)
                            fill.lineTo(x, y)
                            first = false
                        } else {
                            curve.lineTo(x, y)
                            fill.lineTo(x, y)
                        }
                    }
                    fill.lineTo(w, mid)
                    fill.close()
                    drawPath(fill, fillColor)
                    drawPath(curve, curveColor, style = Stroke(width = strokePx))
                }

                // Draggable band nodes. Selected node is larger + ringed.
                bands.forEachIndexed { index, band ->
                    val nodeColor = androidx.compose.ui.graphics.Color(PEQ_NODE_COLORS[index % PEQ_NODE_COLORS.size])
                    val cx = freqToX(band.frequency, w)
                    val cy = gainToY(band.gain, h)
                    val isSel = index == selectedIndex
                    val r = if (isSel) selectedRadiusPx else nodeRadiusPx
                    if (isSel) {
                        // Outer halo ring around the active node.
                        drawCircle(nodeColor.copy(alpha = 0.30f), radius = r + 7.dp.toPx(), center = Offset(cx, cy))
                        drawCircle(onSurface, radius = r + 2.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.dp.toPx()))
                    }
                    drawCircle(nodeColor, radius = r, center = Offset(cx, cy))
                    drawCircle(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f), radius = r * 0.32f, center = Offset(cx, cy))
                }
            }
        }
        }

        // ── Selected-band detail panel (Q slider + type + exact values + remove) ──────────────────
        if (selected != null) {
            val nodeColor = androidx.compose.ui.graphics.Color(PEQ_NODE_COLORS[selectedIndex % PEQ_NODE_COLORS.size])
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(nodeColor),
                        )
                        Text(
                            text = "Banda ${selectedIndex + 1}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    // Exact numbers for the purist — live.
                    Text(
                        text = "${formatHz(selected.frequency)} · Q ${"%.1f".format(selected.q)} · ${"%+.1f".format(selected.gain)} dB",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    )
                }

                // Owner 2026-12-01: frequency, gain and Q typed by hand.
                var typingPeq by remember { mutableStateOf(false) }
                iad1tya.echo.music.ui.component.AuraOutlinedButton(
                    onClick = { typingPeq = true },
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Escribir frecuencia, ganancia y Q") }
                if (typingPeq) {
                    EqValuesDialog(
                        title = "Banda ${selectedIndex + 1}",
                        fields = listOf(
                            EqNumberField("Frecuencia (Hz)", selected.frequency, PeqConstants.FREQ_MIN, PeqConstants.FREQ_MAX, 0),
                            EqNumberField("Ganancia (dB)", selected.gain, PeqConstants.GAIN_MIN, PeqConstants.GAIN_MAX, 1),
                            EqNumberField("Q", selected.q, PeqConstants.Q_MIN, PeqConstants.Q_MAX, 2),
                        ),
                        onDismiss = { typingPeq = false },
                        onConfirm = { (freq, gain, q) ->
                            typingPeq = false
                            onBandChange(selectedIndex, freq, q, gain, null)
                            onBandCommit()
                        },
                    )
                }

                // Ancho (Q) — the easiest way to set bandwidth.
                Column {
                    Text(
                        text = "Ancho (Q)",
                        style = MaterialTheme.typography.labelSmall,
                        color = labelColor,
                    )
                    Slider(
                        value = selected.q.toFloat(),
                        onValueChange = { onBandChange(selectedIndex, null, it.toDouble(), null, null) },
                        onValueChangeFinished = onBandCommit,
                        valueRange = PeqConstants.Q_MIN.toFloat()..PeqConstants.Q_MAX.toFloat(),
                        enabled = enabled,
                    )
                }

                // PK / LSC / HSC type selector.
                PeqTypeSelector(
                    selected = selected.filterType,
                    enabled = enabled,
                    onTypeChange = {
                        onBandChange(selectedIndex, null, null, null, it)
                        onBandCommit()
                    },
                )

                // Remove the selected band (floored at MIN_BANDS by the VM; disabled here too).
                val canRemove = enabled && bands.size > PeqConstants.MIN_BANDS
                TextButton(
                    onClick = { ActionLog.tap(ActionId.EQ_BAND_REMOVE); if (canRemove) onRemoveBand(selectedIndex) },
                    enabled = canRemove,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = if (canRemove) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Quitar banda", color = if (canRemove) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline)
                }
            }
        }

        // ── Add a band  |  reset the whole PEQ to flat defaults ──────────────────────────────────
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                onClick = { ActionLog.tap(ActionId.EQ_BAND_ADD); onAddBand() },
                enabled = enabled && bands.size < PeqConstants.MAX_BANDS,
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Añadir banda")
            }
            iad1tya.echo.music.ui.component.AuraOutlinedButton(
                onClick = { ActionLog.tap(ActionId.EQ_PARAMETRIC_RESET); onReset() },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Restablecer")
            }
        }
    }
}

/**
 * Hit-test: index of the nearest band node to [pos] within [touchRadiusPx], or −1 if none is close.
 * Distance is measured in canvas pixels using the same freq/gain → x/y mapping the renderer uses.
 */
private fun nearestNode(
    bands: List<ParametricEQBand>,
    pos: Offset,
    width: Float,
    height: Float,
    touchRadiusPx: Float,
): Int {
    var best = -1
    var bestDist = touchRadiusPx
    bands.forEachIndexed { index, band ->
        val cx = freqToX(band.frequency, width)
        val cy = gainToY(band.gain, height)
        val d = hypot(pos.x - cx, pos.y - cy)
        if (d <= bestDist) {
            bestDist = d
            best = index
        }
    }
    return best
}

/** Human-readable Hz: "120 Hz" below 1 kHz, "1.2 kHz" above. */
private fun formatHz(freq: Double): String =
    if (freq >= 1000.0) {
        val k = freq / 1000.0
        if (k >= 10.0) "${k.roundToInt()} kHz" else "%.1f kHz".format(k)
    } else {
        "${freq.roundToInt()} Hz"
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeqTypeSelector(
    selected: FilterType,
    enabled: Boolean,
    onTypeChange: (FilterType) -> Unit,
) {
    val types = listOf(FilterType.PK, FilterType.LSC, FilterType.HSC)
    val labels = mapOf(FilterType.PK to "PK", FilterType.LSC to "LSC", FilterType.HSC to "HSC")
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        types.forEachIndexed { i, type ->
            SegmentedButton(
                selected = selected == type,
                onClick = { ActionLog.tap(ActionId.EQ_FILTER_TYPE); if (enabled) onTypeChange(type) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index = i, count = types.size),
            ) { Text(labels[type] ?: type.name) }
        }
    }
}

/**
 * Maps an ABSOLUTE vertical pointer position inside the fader box onto the gain range — the top
 * edge is max gain, the bottom edge is min gain (screen Y grows downward), clamped to the range.
 *
 * HALLAZGO-054 (second round): replaces the old delta-accumulation mapping. The previous overlay
 * added each event's delta to a remembered "current value", which round-tripped through
 * recomposition — moves arriving between frames were dropped and the fader lagged the finger.
 * An absolute position → value mapping has no state to drift: the fader always sits exactly
 * where the finger is. Pinned by EqFaderMathTest.
 */
internal fun gainForFaderY(
    yPx: Float,
    travelPx: Float,
    minGain: Float,
    maxGain: Float,
): Float {
    if (travelPx <= 0f) return (minGain + maxGain) / 2f
    val fraction = (yPx / travelPx).coerceIn(0f, 1f)
    return maxGain - fraction * (maxGain - minGain)
}

/**
 * One vertical band fader.
 *
 * HALLAZGO-054 (second round) — FULL REDESIGN. The owner re-tested BETA-013 (v2.0.9) and all four
 * symptoms of the original report were still alive: the page scrolls while dragging, the fader
 * does not follow the finger, it barely responds, and tapping does not jump to the value. Three
 * successive rounds (051/052/054) had patched the interaction BETWEEN the three gesture
 * mechanisms this control stacked on one box — a -90°-rotated Material3 Slider, a
 * matchParentSize overlay writing value deltas, and a consumption barrier — and the stack still
 * lost the race against the page scrollable on a real device. A mechanism that fails three
 * rounds is not patched a fourth time; it is replaced.
 *
 * The fader is now ONE custom pointerInput with an absolute mapping (see [gainForFaderY]):
 *  - every event maps the pointer Y straight to a gain — no slop gate, no delta accumulation,
 *    no state round-trip — so the fader always sits exactly under the finger;
 *  - the value is written on the very first DOWN, so the fader answers the first touch and
 *    tap-to-jump is back;
 *  - there is no second writer: no rotated Slider, no overlay — nothing left to fight for the
 *    pointer.
 *
 * Page-scroll freeze is two independent walls:
 *  1. The gesture consumes the DOWN and every move on BOTH the Initial and the Main pass, for
 *     the whole physical press. An ancestor scrollable reads on the Main pass AFTER its
 *     descendants, so it only ever sees consumed changes and can never reach its drag slop or
 *     reclaim the gesture.
 *  2. onDragActiveChange tracks the PHYSICAL down..up (never gesture-detection success — that
 *     tie was the killer flaw of the overlay era), driving the page-level nested-scroll guard
 *     (freezePageScroll) and the verticalScroll(enabled) flip in AxionEqScreen. That guard sits
 *     OUTSIDE the page's verticalScroll and swallows any scroll the page manages to dispatch
 *     regardless of pointer-pass order (#51: a scrollable offers its self-scroll only to its
 *     ANCESTORS — ScrollingLogic.performScroll → dispatchPreScroll — so the wall must live above
 *     it, never on this box).
 */
@Composable
private fun EqBandSlider(
    label: String,
    value: Float,
    enabled: Boolean,
    accent: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier.width(BAND_SLIDER_MIN_WIDTH),
    travel: Dp = BAND_SLIDER_TRAVEL,
    onDragActiveChange: (Boolean) -> Unit = {},
    q: Float? = null,
) {
    val latestDrag = rememberUpdatedState(onDragActiveChange)
    val latestOnChange = rememberUpdatedState(onValueChange)
    val latestOnFinished = rememberUpdatedState(onValueChangeFinished)
    val density = LocalDensity.current
    val travelPx = with(density) { travel.toPx() }
    val thumbSize = 20.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    val gainRange = EqConstants.GAIN_MAX - EqConstants.GAIN_MIN
    // Thumb center, inset by its radius so it never overhangs the box (same look as the old
    // rotated Material3 slider): top of the usable travel = max gain, bottom = min gain.
    val usableTravel = (travelPx - thumbPx).coerceAtLeast(0f)
    val thumbCenterY = if (gainRange > 0f) {
        thumbPx / 2f + usableTravel * (EqConstants.GAIN_MAX - value) / gainRange
    } else {
        travelPx / 2f
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Owner 2026-12-02: «que el ecualizador refleje en ganancias y en Q los números reales que se hayan configurado» —
        // the gain was rounded to whole dB (+0.8 showed «+1»); now one decimal, as typed.
        Text(
            text = "%+.1f".format(value),
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) accent else MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .height(travel)
                // fillMaxWidth, not a fixed BAND_SLIDER_MIN_WIDTH: the parent Column gets an equal
                // `weight(1f)` share of the row (all BAND_COUNT bands always on-screen — see the
                // row's own comment), so the draggable control must follow that allotted width.
                .fillMaxWidth()
                .pointerInput(enabled, travelPx) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        down.consume()
                        latestDrag.value(true)
                        // Write on DOWN: immediate response + tap-to-jump.
                        latestOnChange.value(
                            gainForFaderY(
                                down.position.y, travelPx,
                                EqConstants.GAIN_MIN, EqConstants.GAIN_MAX,
                            ),
                        )
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: continue
                                if (!change.pressed) break
                                change.consume()
                                latestOnChange.value(
                                    gainForFaderY(
                                        change.position.y, travelPx,
                                        EqConstants.GAIN_MIN, EqConstants.GAIN_MAX,
                                    ),
                                )
                                // Consume the same change on the Main pass too, so an ancestor
                                // scrollable (Main pass, after its descendants) never sees an
                                // unconsumed move no matter which pass it reads on.
                                val main = awaitPointerEvent(PointerEventPass.Main)
                                main.changes.firstOrNull { it.id == down.id }?.consume()
                            }
                        } finally {
                            // Physical down..up lifecycle: the page-level freeze counter must
                            // never depend on gesture-detection success (HALLAZGO-051 lesson,
                            // re-learned in 054).
                            latestDrag.value(false)
                            latestOnFinished.value()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Inactive track (full travel).
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (enabled) accent.copy(alpha = 0.2f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                    ),
            )
            // Active fill from the bottom (min end) up to the thumb center.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(4.dp)
                    .height(with(density) { (travelPx - thumbCenterY).coerceIn(0f, travelPx).toDp() })
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (enabled) accent else MaterialTheme.colorScheme.outline),
            )
            // Thumb.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset { IntOffset(0, (thumbCenterY - thumbPx / 2f).roundToInt()) }
                    .size(thumbSize)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (enabled) accent else MaterialTheme.colorScheme.outline),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // The band's real Q under its frequency (two decimals, as the presets and the typed values use).
        if (q != null) {
            Text(
                text = "Q%.2f".format(q),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomPresetRow(
    customProfiles: List<SavedEQProfile>,
    bandGains: FloatArray,
    enabled: Boolean,
    onApplyProfile: (SavedEQProfile) -> Unit,
    onEditClick: () -> Unit,
) {
    val skin = rememberAuraPanelSkin()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.eq_label_custom),
                // New UI: the same group label as the other sections of this screen.
                style = iad1tya.echo.music.ui.newui.AuraType.MenuGroupLabel,
                color = skin.inkMuted,
                modifier = Modifier.padding(start = 4.dp),
            )
            if (enabled) {
                androidx.compose.material3.IconButton(onClick = { ActionLog.tap(ActionId.EQ_PROFILES_EDIT); onEditClick() }, modifier = Modifier.size(24.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            customProfiles.forEach { profile ->
                val gains = FloatArray(EqConstants.BAND_COUNT) { i ->
                    profile.bands.getOrNull(i)?.gain?.toFloat() ?: 0f
                }
                val selected = bandGains.indices.all { abs(bandGains[it] - gains[it]) < 0.5f }
                FilterChip(
                    selected = selected,
                    onClick = { ActionLog.tap(ActionId.EQ_PROFILE_APPLY); if (enabled) onApplyProfile(profile) },
                    enabled = enabled,
                    label = { Text(profile.name) },
                )
            }
        }
    }
}

/** One typed value of [EqValuesDialog]: shown with [decimals] places, accepted only inside [min]..[max]. */
private class EqNumberField(val label: String, val initial: Double, val min: Double, val max: Double, val decimals: Int)

/**
 * Owner 2026-12-01: «quiero que cualquier control manual y del ecualizador yo pueda introducir manualmente los datos». The
 * values are typed (comma or dot), checked against each field's range, and handed back in [fields]' order. Same shell as
 * [ManagePresetsDialog].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqValuesDialog(
    title: String,
    fields: List<EqNumberField>,
    onDismiss: () -> Unit,
    onConfirm: (List<Double>) -> Unit,
) {
    val texts = remember { fields.map { f -> mutableStateOf("%.${f.decimals}f".format(java.util.Locale.US, f.initial)) } }
    val parsed = texts.mapIndexed { i, t ->
        t.value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in fields[i].min..fields[i].max }
    }
    val skin = rememberAuraPanelSkin()
    val ink = skin.ink
    val accent = skin.accent
    val blockShape = AbsoluteSmoothCornerShape(22.dp, 60)
    val actionShape = AbsoluteSmoothCornerShape(18.dp, 60)

    EqOverlayDialog(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(blockShape)
                    .then(
                        if (skin.darkGround) Modifier.background(Color.Transparent)
                        else Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                    modifier = Modifier.padding(top = 4.dp),
                )
                fields.forEachIndexed { i, f ->
                    OutlinedTextField(
                        value = texts[i].value,
                        onValueChange = { texts[i].value = it },
                        label = { Text(f.label) },
                        supportingText = { Text("%.${f.decimals}f … %.${f.decimals}f".format(f.min, f.max)) },
                        isError = parsed[i] == null,
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accent,
                            unfocusedBorderColor = skin.line,
                        ),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss, shape = actionShape) {
                    Text(text = stringResource(R.string.cancel))
                }
                iad1tya.echo.music.ui.component.AuraOutlinedButton(
                    onClick = { if (parsed.all { it != null }) onConfirm(parsed.map { it!! }) },
                    enabled = parsed.all { it != null },
                    shape = actionShape,
                ) {
                    Text(text = stringResource(android.R.string.ok))
                }
            }
        }
    }
}

/**
 * Row 1227 (owner 2026-12-14, «cuando toco el de guardar ajustes la ventana sale horrible, nada que ver con el nuevo diseño»):
 * the app's own «name it» window — [iad1tya.echo.music.ui.component.DefaultDialog] laid out as
 * [iad1tya.echo.music.ui.component.TextFieldDialog] («Crear lista», «Renombrar»): icon, sheet title, the floating field and
 * the button pair, the keyboard up on open and «Done» saving. Its EQ action ids, strings and blank-name guard stay.
 */
@Composable
private fun SavePresetDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val fieldColors = if (rememberAuraPanelSkin().darkGround) {
        iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors()
    } else {
        OutlinedTextFieldDefaults.colors()
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(300)
        runCatching { focusRequester.requestFocus() }
    }
    val tvOrCar = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()

    iad1tya.echo.music.ui.component.DefaultDialog(
        onDismiss = onDismiss,
        icon = { Icon(Icons.Rounded.Save, contentDescription = null) },
        title = { Text(text = stringResource(R.string.eq_save_dialog_title)) },
        buttons = {
            TextButton(
                onClick = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CANCEL); onDismiss() },
                modifier = Modifier.tvFocusable(tvOrCar, scaleFocused = 1f),
            ) {
                Text(text = stringResource(R.string.cancel))
            }
            TextButton(
                onClick = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CONFIRM); if (name.isNotBlank()) onSave(name) },
                enabled = name.isNotBlank(),
                modifier = Modifier.tvFocusable(tvOrCar, scaleFocused = 1f),
            ) {
                Text(text = stringResource(R.string.eq_save))
            }
        },
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = { Text(stringResource(R.string.eq_save_name_hint)) },
            singleLine = true,
            colors = fieldColors,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onDone = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CONFIRM); if (name.isNotBlank()) onSave(name) },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManagePresetsDialog(
    customProfiles: List<SavedEQProfile>,
    onDismiss: () -> Unit,
    onDeleteSelected: (List<String>) -> Unit,
) {
    val selectedIds = remember { mutableStateListOf<String>() }
    val skin = rememberAuraPanelSkin()
    val ink = skin.ink
    val inkMuted = skin.inkMuted
    val hairline = skin.hairline
    val blockShape = AbsoluteSmoothCornerShape(22.dp, 60)
    val actionShape = AbsoluteSmoothCornerShape(18.dp, 60)

    EqOverlayDialog(onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(blockShape)
                    .then(
                        if (skin.darkGround) Modifier.background(Color.Transparent)
                        else Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.eq_manage_presets),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = ink,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    color = hairline,
                )
                if (customProfiles.isEmpty()) {
                    Text(
                        text = stringResource(R.string.eq_no_custom_presets),
                        style = MaterialTheme.typography.bodyMedium,
                        color = inkMuted,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(customProfiles) { profile ->
                            val isSelected = selectedIds.contains(profile.id)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        ActionLog.tap(ActionId.EQ_PROFILE_SELECT)
                                        if (isSelected) selectedIds.remove(profile.id)
                                        else selectedIds.add(profile.id)
                                    }
                                    .padding(vertical = 4.dp),
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = {
                                        if (it == true) selectedIds.add(profile.id)
                                        else selectedIds.remove(profile.id)
                                    },
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ink,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(bottom = 4.dp),
                color = hairline,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = { ActionLog.tap(ActionId.EQ_PROFILES_DELETE_CANCEL); onDismiss() }, shape = actionShape) {
                    Text(text = stringResource(R.string.cancel))
                }
                if (selectedIds.isNotEmpty()) {
                    iad1tya.echo.music.ui.component.AuraOutlinedButton(
                        onClick = { ActionLog.tap(ActionId.EQ_PROFILES_DELETE); onDeleteSelected(selectedIds.toList()) },
                        shape = actionShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(text = stringResource(R.string.eq_delete_selected))
                    }
                }
            }
        }
    }
}

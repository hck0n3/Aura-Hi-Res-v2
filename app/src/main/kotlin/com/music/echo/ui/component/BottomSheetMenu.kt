

package iad1tya.echo.music.ui.component

import androidx.compose.foundation.border

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.detectTapGestures
import iad1tya.echo.music.ui.newui.AuraSheetHandle
import iad1tya.echo.music.ui.newui.auraSheetDragOffset
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.LocalAuraFloatingChrome
import iad1tya.echo.music.ui.newui.LocalOverlayHazeState
import iad1tya.echo.music.ui.newui.auraFloatingContainerColor
import iad1tya.echo.music.ui.newui.auraFloatingContentColor
import iad1tya.echo.music.ui.newui.auraFloatingScrimColor
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.floatingWindowGlass
import iad1tya.echo.music.ui.newui.shellGlassStyle
import iad1tya.echo.music.ui.newui.rememberAuraSheetMaxHeight
import iad1tya.echo.music.ui.newui.auraWideWindowArea
import iad1tya.echo.music.ui.newui.auraWindowBorder
import iad1tya.echo.music.ui.newui.auraWindowShadow
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.ui.utils.tvModalFocusGroup
import iad1tya.echo.music.ui.tv.TvMenuPanel

val LocalMenuState = compositionLocalOf { MenuState() }

@Stable
class MenuState(
    isVisible: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    var isVisible by mutableStateOf(isVisible)
    var content by mutableStateOf(content)

    fun show(content: @Composable ColumnScope.() -> Unit) {
        isVisible = true
        this.content = content
    }

    fun dismiss() {
        isVisible = false
    }
}

/**
 * The menu overlay host (owner directive 2026-08-31, "sí-o-sí" glass on One UI 8.5): when the
 * shell haze source exists AND the premium skin is on, menus render as an IN-WINDOW overlay —
 * a SIBLING of the haze source, never a descendant (haze 1.7.2's nested-hierarchy filter drops a
 * descendant's areas silently: the blur would be off-invisible; verified against the author's
 * guidance in haze#695). As a sibling reading [LocalShellHazeState], the panel samples the SAME
 * content the nav bar samples — REAL liquid glass for the big menus on Samsung, where the window
 * blur the system offers to dialogs is compiled out.
 *
 * Everything ModalBottomSheet gave for free is paid by hand here: the scrim (tap to dismiss), the
 * back gesture ([androidx.activity.compose.BackHandler] wraps the caller), the IME
 * ([Modifier.imePadding]) and the navigation bar insets. No source / no premium → the classic
 * ModalBottomSheet path, byte-identical to before.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetMenu(
    modifier: Modifier = Modifier,
    state: MenuState,
    background: Color = MaterialTheme.colorScheme.surface,
) {
    val focusManager = LocalFocusManager.current
    val skin = rememberAuraPanelSkin()
    val premium = skin.darkGround
    // LOGICAL TRANSPARENCY (owner 2026-08-31: "tiene que ver la parte de atrás DEL REPRODUCTOR,
    // no la de inicio"): overlays sample the PLAYER's own source when opened from the player,
    // the shell's NavHost source over normal screens — resolved by MainActivity.
    val shellHazeState = LocalOverlayHazeState.current

    // T10 (owner 2026-12-06): in the TV form every ⋯ menu is the TV menu panel (ui/tv/TvMenuHost.kt), never this sheet.
    if (rememberIsTvShell()) {
        TvMenuPanel(visible = state.isVisible, onDismiss = state::dismiss, content = state.content)
        return
    }

    if (premium && shellHazeState != null) {
        // THE IN-WINDOW GLASS PATH (sí-o-sí): full-screen Box OVER the screen content, sibling
        // of the haze source; the panel itself is the hazeChild (shellGlass IS the surface — no
        // background under it) sliding up over the scrim.
        val visible = state.isVisible
        // BACK FIX (owner 2026-08-31: "cuando hago hacia atrás no se ocultan"): the Compose
        // BackHandler was losing the priority battle with the player sheet's own back handling.
        // A callback registered DIRECTLY on the dispatcher is added AFTER everything else in
        // composition → guaranteed top priority; this is exactly how ModalBottomSheet itself
        // did it (and that always worked). Enabled only while visible; stay registered across
        // dismiss so predictive-back progress after remove cannot crash the main thread.
        val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current
            ?.onBackPressedDispatcher
        val onBack by androidx.compose.runtime.rememberUpdatedState({
            focusManager.clearFocus()
            state.dismiss()
        })
        val backCallback = androidx.compose.runtime.remember {
            object : androidx.activity.OnBackPressedCallback(false) {
                override fun handleOnBackPressed() {
                    onBack()
                }
            }
        }
        androidx.compose.runtime.DisposableEffect(backDispatcher) {
            onDispose {
                backCallback.isEnabled = false
                backCallback.remove()
            }
        }
        // Enable by re-add (addFirst) so we keep BACK FIX priority over the player sheet.
        // Disable without remove on dismiss so predictive-back progress cannot crash.
        androidx.compose.runtime.SideEffect {
            if (visible) {
                if (!backCallback.isEnabled) {
                    backCallback.remove()
                    backDispatcher?.addCallback(backCallback)
                    backCallback.isEnabled = true
                }
            } else {
                backCallback.isEnabled = false
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = visible,
            enter = fadeIn(animationSpec = tween(180)),
            exit = fadeOut(animationSpec = tween(180)),
        ) {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(auraFloatingScrimColor())
                    // Fading out, the scrim must not eat the next tap meant for the screen under it.
                    .then(
                        if (visible) {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures { focusManager.clearFocus(); state.dismiss() }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                val sheetMaxHeight = rememberAuraSheetMaxHeight()
                // Cerrar arrastrando la barrita (dueño, 2026-10-18). Estado propio de ESTA apertura.
                val drag = iad1tya.echo.music.ui.newui.rememberAuraSheetDragState()
                androidx.compose.runtime.LaunchedEffect(visible) { if (visible) drag.offsetPx = 0f }
                // WIDE WINDOWS (owner 2026-10-19): a floating CARD, not a sheet glued to the bottom edge. One recipe for every
                // floating window: see AuraWindowRecipe.kt. Row 1214 (owner 2026-12-14, «en modo plegable siento que no se parecen
                // los menús flotantes al estilo que ya tenemos en el móvil»): only on a remote-driven wide window (car, TV box);
                // an unfolded foldable or a touch tablet shows the phone's sheet, at the wide menu's width.
                val wideWidths = iad1tya.echo.music.ui.newui.rememberAuraWideWindows()
                val tvOrCar = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
                val wide = wideWidths && tvOrCar
                val windowEnter = iad1tya.echo.music.ui.newui.rememberAuraWindowEnter(wide)
                val windowExit = iad1tya.echo.music.ui.newui.rememberAuraWindowExit(wide)
                val panelShape = if (wide) iad1tya.echo.music.ui.newui.AuraWindowShapeWide else AuraShapes.Sheet
                val wideMaxHeight = (iad1tya.echo.music.ui.newui.auraWindowInfo().heightDp *
                    iad1tya.echo.music.ui.newui.AuraWideWindowMaxHeightFraction).dp
                // The area the card floats in: inside the bars and the keyboard, with a margin. A no-op on a phone.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (wide) Modifier.auraWideWindowArea() else Modifier),
                ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = visible,
                    enter = windowEnter,
                    exit = windowExit,
                    modifier = (
                        if (wide) {
                            Modifier
                                .align(Alignment.Center)
                                .widthIn(max = iad1tya.echo.music.ui.newui.AuraWideMenuWidthDp.dp)
                                .fillMaxWidth()
                                .heightIn(max = wideMaxHeight)
                        } else {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .auraSheetDragOffset(drag)
                                // Plegable abierto / tableta: hoja centrada con ancho máximo, no de borde a borde.
                                // widthIn VA ANTES de fillMaxWidth: así fillMaxWidth llena el tope, no la ventana.
                                .widthIn(
                                    max = (
                                        if (wideWidths) iad1tya.echo.music.ui.newui.AuraWideMenuWidthDp
                                        else iad1tya.echo.music.ui.newui.AuraSheetMaxWidthDp
                                        ).dp,
                                )
                                .fillMaxWidth()
                                // TOPE, no objetivo (dueño 2026-09-17: *"la ventana se desplaza muy alto y su
                                // contenido es poco"*). Esto pedía `fillMaxHeight(0.85f)` y dentro un
                                // `fillMaxSize()`: el 85 % de la pantalla SIEMPRE, tuviera el menú tres
                                // opciones o treinta. Ver [rememberAuraSheetMaxHeight].
                                .heightIn(max = sheetMaxHeight)
                        }
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            // The shadow goes BEFORE the clip, or the clip would cut it.
                            .auraWindowShadow(panelShape, enabled = wide)
                            .fillMaxWidth()
                            // AUDIT P4: clip BEFORE the glass — a clip AFTER the hazeChild is
                            // interior (it trims the content, not the effect draw), leaving the
                            // panel with square top corners over a rounded-content sheet.
                            .clip(panelShape)
                            // A tap on the panel must not reach the scrim's dismiss detector.
                            .pointerInput(Unit) { detectTapGestures { } }
                            // ONE FLOATING MATERIAL (owner 2026-09-13: "unas transparentes, otras sólidas"):
                            // the same opaque account-menu plate + hairline the dialogs use, glass on top.
                            .background(iad1tya.echo.music.ui.newui.AuraPalette.FloatingWindowPlate)
                            .then(
                                if (wide) Modifier.auraWindowBorder(panelShape)
                                else Modifier.border(1.dp, iad1tya.echo.music.ui.newui.AuraPalette.SurfaceLine, AuraShapes.Sheet),
                            )
                            .floatingWindowGlass(shellHazeState)
                            .imePadding()
                            .navigationBarsPadding(),
                    ) {
                        if (wide) {
                            // A card has no drag handle (it is not a bottom sheet): it closes with the scrim, back or its
                            // own buttons. A little air on top instead, so the first row does not touch the edge.
                            androidx.compose.foundation.layout.Spacer(Modifier.size(width = 1.dp, height = 10.dp))
                        } else {
                        // Drag handle — TOP CENTER (owner 2026-08-31: "lo dejaste del lado derecho,
                        // tiene que estar en la parte de arriba centrado"): a Column child wraps
                        // its width to the content, so the handle sat at the start (right-edge
                        // feel in RTL-free layouts was the Row below). fillMaxWidth centers it.
                        // Draggable down to close (owner 2026-10-18).
                        AuraSheetHandle(
                            state = drag,
                            onDismiss = { focusManager.clearFocus(); state.dismiss() },
                            barWidth = 40.dp,
                        )
                        }
                        CompositionLocalProvider(LocalAuraFloatingChrome provides true) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .then(if (wide) Modifier.padding(bottom = 12.dp) else Modifier)
                                    // Row 897 (TV remote): in-window, so the D-pad must not walk out onto the screen
                                    // under the scrim; the menu takes the focus when it opens. Nothing on touch.
                                    .then(if (visible) Modifier.tvModalFocusGroup(state.content) else Modifier),
                            ) {
                                AuraTvFocusScope { state.content(this) }
                            }
                        }
                    }
                }
                }
            }
        }
        return
    }

    // CLASSIC PATH — byte-identical to before any of this.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val sheetColor = if (premium) auraFloatingContainerColor() else background
    val onSheet = if (premium) auraFloatingContentColor() else MaterialTheme.colorScheme.onSurface

    AnimatedBottomSheet(
        isVisible = state.isVisible,
        sheetMaxWidth = iad1tya.echo.music.ui.newui.AuraSheetMaxWidthDp.dp,
        onDismissRequest = {
            focusManager.clearFocus()
            state.isVisible = false
        },
        sheetState = sheetState,
        shape = if (premium) AuraShapes.Sheet else BottomSheetDefaults.ExpandedShape,
        containerColor = sheetColor,
        contentColor = onSheet,
        scrimColor = if (premium) auraFloatingScrimColor() else BottomSheetDefaults.ScrimColor,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(vertical = 12.dp)
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (premium) AuraPalette.OnGround.copy(alpha = 0.28f)
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    ),
            )
        },
        // CLÁSICO: sin `fillMaxHeight()`, por el mismo motivo que la ruta de cristal de arriba.
        modifier = modifier,
    ) {
        CompositionLocalProvider(LocalAuraFloatingChrome provides premium) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                AuraTvFocusScope { state.content(this) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimatedBottomSheet(
    isVisible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.windowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    content: @Composable ColumnScope.() -> Unit,
) {
    var lastContent by remember { mutableStateOf(content) }

    LaunchedEffect(content) {
        if (isVisible) {
            lastContent = content
        }
    }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            sheetState.show()
        } else {
            sheetState.hide()
        }
    }

    if (!sheetState.isVisible && !isVisible) {
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        sheetMaxWidth = sheetMaxWidth,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        scrimColor = scrimColor,
        dragHandle = dragHandle,
        contentWindowInsets = contentWindowInsets,
        properties = properties,
    ) {
        iad1tya.echo.music.ui.newui.AuraFrostWindowIfPremium()
        lastContent()
    }
}

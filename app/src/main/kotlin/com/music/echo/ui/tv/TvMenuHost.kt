package iad1tya.echo.music.ui.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import iad1tya.echo.music.ui.newui.LocalAuraFloatingChrome
import iad1tya.echo.music.ui.newui.LocalInsideDialogWindow
import iad1tya.echo.music.ui.newui.LocalOverlayHazeState
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvInitialFocus
import kotlinx.coroutines.delay

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// T10 (owner 2026-12-06): «cuando estoy reproduciendo algo y toco los tres puntos al lado de Información, el menú no sale
// adaptado a la interfaz de Spotify; necesito que en modo TV los menús, submenús, opciones y todo eso salgan adaptados a esa
// interfaz». In the TV form every ⋯ menu (`BottomSheetMenu`) and every page opened from one (`BottomSheetPage`) is this panel
// instead of the phone's sheet: the avatar menu's ([TvAuraMenu]) flat grey card in a window of its own, docked on the right. No
// glass and no blur (TV GPUs are weak, AGENTS rule 7). Its rows, and the dialogs opened from it, read [LocalTvMenuSkin] and light
// up as the avatar menu's do: a white plate and dark ink on the focused row, never a ring.
// ──────────────────────────────────────────────────────────────────────────────────────────────────

/** True inside a TV menu panel and in the dialogs opened from it: the menu primitives draw the avatar menu's rows. */
internal val LocalTvMenuSkin = staticCompositionLocalOf { false }

/** The panel's width: the avatar menu's ([TvAuraMenu]). */
internal val TvMenuPanelWidth: Dp = 360.dp

/** The panel's corners and its rows' (the avatar menu's card and [TvMenuRow]). */
internal val TvMenuShape = RoundedCornerShape(28.dp)
internal val TvMenuRowShape = RoundedCornerShape(16.dp)

/**
 * A ⋯ menu or a page in the TV form. A dialog window, as the avatar menu: the remote cannot wander onto the screen behind it,
 * Back closes it, and once it is gone the window under it gets its focus back on the control that opened it. The first control
 * of [content] takes the focus when it opens (again when the panel swaps its content in place). Inside it, a dialog of the
 * phone stays a window of its own above it ([LocalInsideDialogWindow], no glass source), never drawn inside the panel.
 * [contentPadding]: the side padding the phone's host gave the same content (the menu's 20 dp, the page's 16 dp).
 * [initialFocus] (T9): a control of [content] to land on instead of its first one — «Pedir música», whose first control is its
 * text field (the TV keyboard would cover the panel at once). Bounded tries, only when it opens.
 * [centred]: a solid window in the middle, [width] wide, instead of the panel on the right — the account menu (owner 2026-12-29, his
 * pick «2. Ventana en el centro»).
 */
@Composable
internal fun TvMenuPanel(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
    contentPadding: Dp = 20.dp,
    initialFocus: FocusRequester? = null,
    centred: Boolean = false,
    width: Dp = TvMenuPanelWidth,
) {
    // Kept for the phone overlay's 180 ms fade-out once dismissed, as the phone's sheets are kept for their exit: work the
    // content started in its own scope gets that time (a remote add to a YouTube list runs on the process scope instead).
    val shown = remember { MutableTransitionState(visible) }
    shown.targetState = visible
    if (!shown.currentState && !shown.targetState) return
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        TvScaled {
            CompositionLocalProvider(
                LocalTvMenuSkin provides true,
                LocalAuraFloatingChrome provides true,
                LocalInsideDialogWindow provides true,
                LocalOverlayHazeState provides null,
                LocalContentColor provides TvColors.OnGround,
            ) {
                // On a remote device only, as [tvInitialFocus].
                if (initialFocus != null && rememberAuraTvFocus()) {
                    LaunchedEffect(initialFocus) {
                        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
                            if (tvRequestFocus(initialFocus)) return@LaunchedEffect
                            delay(50)
                        }
                    }
                }
                AnimatedVisibility(visibleState = shown, enter = EnterTransition.None, exit = fadeOut(tween(180))) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Dismissed and fading out, the window still has the remote: no key and no touch reaches a row (a quick
                        // second OK would fire it again).
                        .onPreviewKeyEvent { !shown.targetState }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (!shown.targetState) event.changes.forEach { it.consume() }
                                }
                            }
                        }
                        // A touch outside the card closes it (a phone set to «TV»); the remote closes it with Back.
                        .pointerInput(Unit) { detectTapGestures { currentOnDismiss() } }
                        .padding(TvSpacing.Edge),
                ) {
                    Column(
                        modifier = Modifier
                            .align(if (centred) Alignment.Center else Alignment.CenterEnd)
                            .width(width)
                            .then(if (centred) Modifier.background(TvGlass.Menu.copy(alpha = 1f), TvMenuShape) else Modifier)
                            .tvGlass(TvMenuShape, TvGlass.Menu)
                            // A tap on the card must not reach the dismiss detector behind it.
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(start = contentPadding, end = contentPadding, top = 10.dp, bottom = 12.dp)
                            .then(if (initialFocus == null) Modifier.tvInitialFocus(content) else Modifier)
                            .focusGroup(),
                    ) {
                        AuraTvFocusScope { content(this) }
                    }
                }
                }
            }
        }
    }
}

/**
 * T18 (owner 2026-12-06: «los menús flotantes y ventanas flotantes en el TV siempre tienen que tener el mismo estilo de Spotify»):
 * true when a window opens from a TV page or the TV player rather than from a TV menu. The shared windows then draw themselves
 * inside [TvWindowSkin], as the ones opened from a TV menu do. False on a phone, in Settings and inside a TV menu.
 */
@Composable
@ReadOnlyComposable
internal fun needsTvWindowSkin(): Boolean = !LocalTvMenuSkin.current && insideTvScreen()

/** True when a window opened here is a TV one (from a TV page, the TV player or a TV menu): it lands the remote on its first control. */
@Composable
@ReadOnlyComposable
internal fun opensTvWindow(): Boolean = LocalTvMenuSkin.current || insideTvScreen()

/** What [TvMenuPanel] gives the windows opened from it: the TV menu's skin and no glass source (a window, never in-window glass). */
@Composable
internal fun TvWindowSkin(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTvMenuSkin provides true,
        LocalOverlayHazeState provides null,
        content = content,
    )
}

/** A row of a TV menu: its focus, for the white plate and dark ink. Null outside a TV menu (the row keeps the phone's ring). */
@Composable
internal fun rememberTvMenuRowFocus(): MutableState<Boolean>? =
    if (LocalTvMenuSkin.current) remember { mutableStateOf(false) } else null

/**
 * In front of a row's clickable: follows its focus and, while it holds it, paints the avatar menu's white plate behind the row
 * (one outline, read in the draw phase only).
 */
internal fun Modifier.tvMenuRowPlate(focus: MutableState<Boolean>, shape: Shape = TvMenuRowShape): Modifier = this
    .tvWholeInView()
    .onFocusChanged { focus.value = it.isFocused }
    .drawBehind { if (focus.value) drawOutline(shape.createOutline(size, layoutDirection, this), TvColors.OnGround) }

/** The ink of a TV menu row: dark on its white plate, [ink] otherwise (and always outside a TV menu). Pure, for test. */
internal fun tvMenuRowInk(focus: MutableState<Boolean>?, ink: Color): Color =
    if (focus?.value == true) TvColors.OnFocus else ink

/** The focus of the TV menu row whose trailing slot is being drawn ([AuraGlassRow]); null outside a TV menu. */
internal val LocalTvMenuRowFocus = staticCompositionLocalOf<MutableState<Boolean>?> { null }

/** [tvMenuRowInk] for a state shown in a TV menu row's trailing slot (a chevron, «NO»…): dark on the plate with the title. */
@Composable
internal fun tvMenuTrailingInk(ink: Color): Color = tvMenuRowInk(LocalTvMenuRowFocus.current, ink)

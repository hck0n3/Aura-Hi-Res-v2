package iad1tya.echo.music.ui.newui

import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvModalFocusGroup
import kotlin.math.roundToInt

// ──────────────────────────────────────────────────────────────────────────────────────────────────
// THE DROPDOWN WITH THE ⋯ MENU'S GLASS (owner 2026-12-02: «el cristal de los menús desplegables no muestra los
// colores de lo que tienen atrás de fondo»). Material's DropdownMenu is a separate POPUP WINDOW: its frost needs
// window blur, which One UI turns off (HALLAZGO-034, utils/WindowBlur.kt), so on the owner's Samsung it was the
// plate alone. This menu opens at the same place — under (or over) the control that opened it — but is PORTED
// to the activity's overlay outlet, a sibling of the haze source, exactly like AuraInWindowDialog: the same
// floatingWindowGlass the ⋯ menu and the mini player use, so what is behind shows through.
// Without a usable host (no glass, or inside a real dialog window) it is the Aura DropdownMenu it replaced.
// ──────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * Drop-in for `DropdownMenu(expanded, onDismissRequest, shape = AuraShapes.Card, containerColor =
 * FloatingWindowPlate, border = AuraMenuBorder)`. Like DropdownMenu it anchors to its PARENT layout (put it
 * where the DropdownMenu was). [matchAnchorWidth]: as wide as the anchor (what ExposedDropdownMenu did).
 */
@Composable
fun AuraGlassMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    matchAnchorWidth: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hazeState = LocalOverlayHazeState.current
    // Row 897 (fresh review, 2026-12-02): on a TV / car remote the ported panel took the focus and, once closed, left it
    // on nothing — the zero-size probe cannot hold it. DropdownMenu's popup hands it back to the control that opened it.
    val remote = rememberAuraTvFocus()
    if (hazeState == null || remote || !auraOverlayHostAvailable()) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = AuraShapes.Card,
            containerColor = AuraPalette.FloatingWindowPlate,
            border = AuraMenuBorder,
            content = content,
        )
        return
    }

    // A zero-size probe that reads the parent's bounds in the window — what Popup does to anchor a DropdownMenu.
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Layout(
        content = {},
        modifier = Modifier.onGloballyPositioned { coordinates ->
            anchor = coordinates.parentLayoutCoordinates?.boundsInWindow()
        },
    ) { _, _ -> layout(0, 0) {} }

    if (!expanded) return
    val anchorBounds = anchor ?: return
    val ported = rememberAuraOverlayPortal {
        AuraGlassMenuPanel(anchorBounds, onDismissRequest, modifier, matchAnchorWidth, content)
    }
    if (!ported) {
        DropdownMenu(
            expanded = true,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            shape = AuraShapes.Card,
            containerColor = AuraPalette.FloatingWindowPlate,
            border = AuraMenuBorder,
            content = content,
        )
    }
}

@Composable
private fun AuraGlassMenuPanel(
    anchor: Rect,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    matchAnchorWidth: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hazeState = LocalOverlayHazeState.current
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    val density = LocalDensity.current

    // Back closes the menu first (the latest callback on the dispatcher wins), as it did the popup.
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    DisposableEffect(backDispatcher) {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = currentOnDismiss()
        }
        backDispatcher?.addCallback(callback)
        onDispose { callback.remove() }
    }

    // Where the outlet itself sits in the window, so the anchor (window coordinates) maps onto it.
    var origin by remember { mutableStateOf<Offset?>(null) }
    val margin = with(density) { 8.dp.roundToPx() }
    val shape = AuraShapes.Card
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // A tap outside closes it, like the popup's dismiss-on-outside (no scrim: a dropdown dims nothing).
            .pointerInput(Unit) { detectTapGestures { currentOnDismiss() } },
    ) {
        // Fresh review 2026-12-02: the menu is placed inside the safe area (status bar, cutout, navigation bar and the
        // keyboard), as the popup was, so a long menu near an edge never runs under them. The outside tap stays full-screen.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onGloballyPositioned { origin = it.positionInWindow() },
        ) {
            val at = origin ?: return@Box
            Layout(
                content = {
                    AnimatedVisibility(
                        visibleState = appear,
                        enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.92f, animationSpec = tween(160)),
                    ) {
                        Column(
                            modifier = modifier
                                .clip(shape)
                                // A tap on the menu itself never reaches the outside-tap detector.
                                .pointerInput(Unit) { detectTapGestures { } }
                                // The ported glass of AuraInWindowDialog: the plate only shows before the first sample.
                                .background(AuraPalette.FloatingWindowPlate)
                                .floatingWindowGlass(hazeState)
                                .border(AuraMenuBorder, shape)
                                // Row 897: the TV remote's focus goes into the menu and stays there until it closes.
                                .tvModalFocusGroup()
                                .then(
                                    if (matchAnchorWidth) {
                                        Modifier.width(with(density) { anchor.width.toDp() })
                                    } else {
                                        Modifier.width(IntrinsicSize.Max)
                                    },
                                )
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp),
                        ) {
                            AuraTvFocusScope { this@Column.content() }
                        }
                    }
                },
            ) { measurables, constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val top = (anchor.top - at.y).roundToInt()
                val bottom = (anchor.bottom - at.y).roundToInt()
                val below = height - bottom - margin
                val above = top - margin
                // Below the control when it fits (or when there is more room below), over it otherwise — DropdownMenu's rule.
                val room = maxOf(below, above).coerceAtLeast(0)
                val placeable = measurables.first().measure(
                    Constraints(maxWidth = (width - 2 * margin).coerceAtLeast(0), maxHeight = room),
                )
                layout(width, height) {
                    val x = (anchor.left - at.x).roundToInt()
                        .coerceAtMost(width - margin - placeable.width)
                        .coerceAtLeast(margin)
                    val y = if (placeable.height <= below || below >= above) bottom else top - placeable.height
                    placeable.place(x, y)
                }
            }
        }
    }
}

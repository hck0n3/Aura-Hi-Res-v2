/*
 * Row 1023 (owner 2026-12-09): «las dos barras, la del mini reproductor y la de abajo, como las de BitChord con las opciones
 * de Aura». The new design's bottom bar.
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0): ui/components/FloatingBottomBar.kt (metrics, the indicator's
 * stretch and squash, the drag across the tabs with ticks) and ui/components/GlassNavBar.kt +
 * floatingtabbar/FloatingTabBar.kt (the liquid glass bar and its selection pill, see AuraGlassSelectionPill.kt).
 * Row 1027: the folded row (AuraNewDesignFoldedBar) follows GlassNavBar.kt's INLINE_GUTTER / INLINE_SPACING and the layout of
 * FloatingTabBar's InlineBar / InlineTab / InlineStandaloneTab — FloatingTabBar v1.0.1 by Elyes Mansour, Apache License 2.0
 * (http://www.apache.org/licenses/LICENSE-2.0), as vendored by BitChord.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.ui.component.backdrop.backdrops.layerBackdrop
import iad1tya.echo.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import iad1tya.echo.music.ui.component.isGlassSupported
import iad1tya.echo.music.ui.screens.Screens
import kotlin.math.abs
import kotlin.math.roundToInt

/** The tab bar's margin at either side of the screen (BitChord's `NAV_BAR_GUTTER`, Apple's 19 pt). */
internal val AuraBarGutter: Dp = 19.dp

/**
 * The capsule's band inside [AuraNavBarHeight]: 1 dp above and below leaves BitChord's 62 dp bar, and the height MainActivity
 * measures (slide distance, content inset) does not move.
 */
internal val AuraBarBandInset: Dp = 1.dp

/** The gap between the capsule's edge and the tabs (BitChord's `PILL_INSET`). */
internal val AuraBarPillInset: Dp = 4.dp

/** BitChord's tab glyph, label gap, tab padding and gap between tabs. */
private val TAB_ICON_SIZE = 28.dp
private val TAB_ICON_LABEL_GAP = 1.dp
private val TAB_VERTICAL_PADDING = 6.5.dp
private val TAB_GAP = 6.dp

/** The spring the indicator and the glyphs travel on: one soft pass beyond the mark (damping 0.72, stiffness 320). */
internal val AuraGlassSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 320f)

/** How far the indicator elongates along its travel at full stride, and how much of that comes off its height. */
internal const val AURA_PILL_STRETCH = 0.16f
internal const val AURA_PILL_SQUASH = 0.5f

/**
 * [AuraNavigationBar] in the new design: BitChord's floating bar — a fully round capsule 19 dp in from the sides, 4 dp inset,
 * 28 dp glyphs over 10 sp labels, the selected tab under a white 14 % indicator that travels on [AuraGlassSpring] and
 * stretches with how far it still has to go, its glyph growing to 1.08. A finger dragged along the tabs carries the
 * indicator and ticks at each tab; letting go selects the tab under it. With the user's Liquid Glass (interactive) on,
 * the capsule is BitChord's liquid glass and the indicator is its selection pill (lift, squash, glass hand-off).
 *
 * Aura's own behaviour is kept: the same tabs and Ajustes cell, the same click callbacks and log codes, a tap the cells
 * did not answer goes to the nearest one (row 825), Role.Tab + selected for TalkBack, the glass giving way to its tint
 * while the bar slides with the player sheet (row 939), and the band height MainActivity measures.
 */
@Composable
internal fun AuraNewDesignNavigationBar(
    items: List<Screens>,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    onSettingsClick: (() -> Unit)? = null,
    settingsSelected: Boolean = false,
    glassPaused: () -> Boolean = { false },
) {
    // Row 1027: with the glass bar (AuraNavFold.glassBar, written by MainActivity; row 1051: always on API 31+), this is
    // BitChord's GlassNavBar, which folds into one row on scroll (AuraNavFold).
    val folded = AuraNavFold.folded
    // BitChord's inline tab: the selected tab, or the last one selected while Buscar (the standalone circle) is.
    val selectedScreen = items.firstOrNull { isSelected(it) }
    var lastInlineTab by remember { mutableStateOf(items.firstOrNull { it != Screens.Search }) }
    SideEffect {
        if (selectedScreen != null && selectedScreen != Screens.Search && lastInlineTab != selectedScreen) lastInlineTab = selectedScreen
    }
    val inlineTab = selectedScreen?.takeIf { it != Screens.Search } ?: lastInlineTab
    val searchTab = items.firstOrNull { it == Screens.Search }
    // Owner 2026-12-11: same spring as the mini gutter (NavigationBarAnimationSpec) — shrink / grow into place
    // instead of only cross-fading (ugly when the mini is closed and only Inicio + Buscar remain). Row 1159: both on
    // StiffnessMediumLow now.
    AnimatedContent(
        targetState = folded,
        transitionSpec = {
            val fade = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            val size = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            val folding = targetState
            (fadeIn(animationSpec = fade) + scaleIn(initialScale = if (folding) 0.92f else 1.04f, animationSpec = fade)) togetherWith
                (fadeOut(animationSpec = fade) + scaleOut(targetScale = if (folding) 1.04f else 0.92f, animationSpec = fade)) using
                SizeTransform(clip = false) { _, _ -> size }
        },
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.fillMaxWidth(),
        label = "auraNavFold",
    ) { isFolded ->
        // Review 2: the bar fading out takes no touch while the other fades in — a tap that the incoming bar does not
        // answer (the folded row's middle) is dropped there instead of reaching a tab the user no longer sees.
        val leaving = isFolded != AuraNavFold.folded
        Box(modifier = if (leaving) Modifier.auraSwallowTouches() else Modifier) {
            if (isFolded) {
                AuraNewDesignFoldedBar(
                    inlineTab = inlineTab,
                    searchTab = searchTab,
                    isSelected = isSelected,
                    onItemClick = onItemClick,
                    bottomInset = bottomInset,
                    hasMini = AuraNavFold.hasMini,
                    glassPaused = glassPaused,
                )
            } else {
                AuraNewDesignExpandedBar(
                    items = items,
                    isSelected = isSelected,
                    onItemClick = onItemClick,
                    bottomInset = bottomInset,
                    onSettingsClick = onSettingsClick,
                    settingsSelected = settingsSelected,
                    glassPaused = glassPaused,
                )
            }
        }
    }
}

/** Every pointer change under it is consumed on the way down, so no gesture detector inside sees a tap or a drag. */
private fun Modifier.auraSwallowTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/** The expanded bar: BitChord's FloatingBottomBar, or its GlassNavBar's tab pill with the user's Liquid Glass (row 1023). */
@Composable
private fun AuraNewDesignExpandedBar(
    items: List<Screens>,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    onSettingsClick: (() -> Unit)? = null,
    settingsSelected: Boolean = false,
    glassPaused: () -> Boolean = { false },
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    // Row 1051: always the liquid glass on API 31+, whatever the Liquid Glass switches say (not with the Modo alto rendimiento).
    val glassConfig = LocalGlassEffectConfig.current.auraBarsGlass()
    val liquid = glassConfig.interactive && glassConfig.globalEnabled && isGlassSupported() && glassConfig.navBarEnabled
    val hazeState = LocalShellHazeState.current
    val glassMoving = glassPaused()
    val novedadesDot = rememberNovedadesDot()

    val settingsIndex = if (onSettingsClick != null) items.size else -1
    val count = items.size + (if (onSettingsClick != null) 1 else 0)
    val selectedIndex = if (settingsSelected && settingsIndex >= 0) settingsIndex else items.indexOfFirst { isSelected(it) }
    val latestItems by rememberUpdatedState(items)
    val latestIsSelected by rememberUpdatedState(isSelected)
    val latestOnItemClick by rememberUpdatedState(onItemClick)
    val latestOnSettingsClick by rememberUpdatedState(onSettingsClick)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentCount by rememberUpdatedState(count)

    // The cell at [index], as a tap on it would select it (same callbacks and log codes as the cells).
    val selectAt: (Int) -> Unit = { index ->
        val currentItems = latestItems
        if (index in currentItems.indices) {
            val screen = currentItems[index]
            auraNavTap(screen)
            latestOnItemClick(screen, latestIsSelected(screen))
        } else if (index == currentItems.size) {
            latestOnSettingsClick?.invoke()
        }
    }
    val currentSelectAt by rememberUpdatedState(selectAt)

    var rowSize by remember { mutableStateOf(IntSize.Zero) }
    val gapPx = with(density) { TAB_GAP.toPx() }
    val tabWidthPx = if (rowSize.width > 0 && count > 0) (rowSize.width - gapPx * (count - 1)) / count else 0f
    val tabStepPx = if (rowSize.width > 0 && count > 0) (rowSize.width + gapPx) / count else 0f
    val currentTabStepPx by rememberUpdatedState(tabStepPx)

    // ── Plain bar (FloatingBottomBar): spring + stretch by the distance still to go ──────────────────────────────────
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var lastHapticTab by remember { mutableIntStateOf(selectedIndex) }
    val pillTargetPx = if (tabStepPx > 0f) selectedIndex.coerceAtLeast(0) * tabStepPx + dragOffset else 0f
    // The first placement (cold start, rotation, the bar coming back) LANDS on the selected tab, as the previous bar does
    // (`if (pillWidth.value == 0.dp) snapTo`): before the row is measured there is no tab to travel from.
    val pillOffset = remember { Animatable(0f) }
    var pillPlaced by remember { mutableStateOf(false) }
    LaunchedEffect(pillTargetPx, tabStepPx > 0f) {
        if (tabStepPx <= 0f) return@LaunchedEffect
        if (!pillPlaced) {
            pillOffset.snapTo(pillTargetPx)
            pillPlaced = true
        } else {
            pillOffset.animateTo(pillTargetPx, AuraGlassSpring)
        }
    }
    LaunchedEffect(selectedIndex) {
        dragOffset = 0f
        lastHapticTab = selectedIndex
    }

    // ── Liquid glass bar (FloatingTabBar): the selection pill's own physics ─────────────────────────────────────────
    val pillScope = rememberCoroutineScope()
    val pill = remember { GlassPillMotion(pillScope, selectedIndex.coerceAtLeast(0)) }
    pill.stepDp = tabStepPx / density.density
    var lastSelectedIndex by remember { mutableIntStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            if (lastSelectedIndex < 0) pill.snapTo(selectedIndex) else pill.animateTo(selectedIndex)
        }
        lastSelectedIndex = selectedIndex
    }
    val barGlass = rememberLayerBackdrop()
    val tabRow = rememberLayerBackdrop()
    val padLeftPx = with(density) { (AuraBarGutter + AuraBarPillInset).toPx() }
    val padTopPx = with(density) { (AuraBarBandInset + AuraBarPillInset).toPx() }
    val rowHeightPx = rowSize.height.toFloat()
    val restSize = Size(tabWidthPx, rowHeightPx)
    val liftedHeightPx = rowHeightPx + 2 * with(density) { AuraBarPillInset.toPx() } + with(density) { PILL_GROW_HEIGHT.toPx() }
    val liftedSize = if (rowHeightPx > 0f) Size(liftedHeightPx * tabWidthPx / rowHeightPx, liftedHeightPx) else restSize
    val pillCenterInRow: (Float) -> Offset = { position -> Offset(position * tabStepPx + tabWidthPx / 2f, rowHeightPx / 2f) }
    val showPill = selectedIndex >= 0 && tabWidthPx > 0f
    val glassPill = liquid && !glassMoving

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AuraNavBarHeight)
                // Row 825: a tap no cell answered (the gutters, the inset, the gaps between tabs) goes to the nearest cell.
                .pointerInput(Unit) {
                    val rowStart = (AuraBarGutter + AuraBarPillInset).toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        if (down.isConsumed || up.isConsumed) return@awaitEachGesture
                        if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        val step = currentTabStepPx
                        val n = currentCount
                        if (step <= 0f || n <= 0) return@awaitEachGesture
                        val width = step - TAB_GAP.toPx()
                        val cells = List(n) { i -> (i * step)..(i * step + width) }
                        val index = auraNavCellAt(up.position.x - rowStart, cells)
                        if (index < 0) return@awaitEachGesture
                        up.consume()
                        currentSelectAt(index)
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AuraBarGutter, vertical = AuraBarBandInset)
                    .clip(AuraShapes.Pill)
                    .then(
                        when {
                            glassMoving && (liquid || (hazeState != null && glassConfig.navBarEnabled)) ->
                                Modifier.background(shellGlassTint)
                            liquid -> Modifier.auraFixedLiquidGlass(
                                shape = AuraShapes.Pill,
                                config = glassConfig,
                                exportedBackdrop = barGlass,
                            )
                            // Same thin frost as the mini pill (owner 2026-12-11: bar looked darker than mini).
                            hazeState != null && glassConfig.navBarEnabled -> Modifier.auraFixedHaze(hazeState, auraFixedHazeStyle(thin = true))
                            else -> Modifier.background(AuraFixedGlass.Container)
                        },
                    )
                    // The liquid glass draws its own rim; everything else gets BitChord's hairline.
                    .then(if (glassPill) Modifier else Modifier.border(AuraFixedGlass.EdgeWidth, AuraFixedGlass.EdgeColor, AuraShapes.Pill))
                    .padding(AuraBarPillInset),
            ) {
                if (showPill) {
                    if (glassPill) {
                        if (pill.isFlat) {
                            FlatSelectionPill(
                                color = AuraFixedGlass.Indicator,
                                modifier = Modifier
                                    .matchParentSize()
                                    .pillPlacement(
                                        center = { pillCenterInRow(pill.position) },
                                        size = { pill.liveSize(restSize, liftedSize) },
                                    ),
                            )
                        }
                    } else if (pillPlaced) {
                        // Read in the draw phase: a frame of the slide repaints, it does not recompose.
                        val step = tabStepPx
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .pillPlacement(
                                    center = { Offset(tabWidthPx / 2f, rowHeightPx / 2f) },
                                    size = { restSize },
                                )
                                .graphicsLayer {
                                    val offset = pillOffset.value
                                    val lag = if (step > 0f) (abs(pillTargetPx - offset) / step).coerceIn(0f, 1f) else 0f
                                    translationX = offset
                                    scaleX = 1f + lag * AURA_PILL_STRETCH
                                    scaleY = 1f - lag * AURA_PILL_STRETCH * AURA_PILL_SQUASH
                                }
                                .background(AuraFixedGlass.Indicator, AuraShapes.Pill),
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(TAB_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { rowSize = it }
                        .then(if (glassPill) Modifier.layerBackdrop(tabRow) else Modifier)
                        .pointerInput(glassPill) {
                            var totalDrag = 0f
                            var dragStartIndex = currentSelectedIndex
                            var holding = false
                            // If this block restarts mid-drag (the glass pauses while the bar slides with the sheet, so
                            // `glassPill` flips) neither onDragEnd nor onDragCancel runs: the finally lets the pill go, so
                            // its frame loop always reaches rest, and drops the plain indicator's drag offset.
                            try {
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        holding = currentSelectedIndex >= 0 && currentTabStepPx > 0f
                                        if (!holding) return@detectHorizontalDragGestures
                                        totalDrag = 0f
                                        dragStartIndex = currentSelectedIndex
                                        if (glassPill) pill.startDrag()
                                    },
                                    onDragCancel = {
                                        if (holding && glassPill) pill.release(currentSelectedIndex)
                                        holding = false
                                        dragOffset = 0f
                                    },
                                    onDragEnd = {
                                        if (!holding) return@detectHorizontalDragGestures
                                        holding = false
                                        val step = currentTabStepPx
                                        val newIndex = (dragStartIndex + totalDrag / step)
                                            .coerceIn(0f, (currentCount - 1).toFloat())
                                            .roundToInt()
                                        if (glassPill) pill.release(newIndex)
                                        if (newIndex != currentSelectedIndex) currentSelectAt(newIndex)
                                        dragOffset = 0f
                                    },
                                    onHorizontalDrag = { change, delta ->
                                        if (!holding) return@detectHorizontalDragGestures
                                        change.consume()
                                        val step = currentTabStepPx
                                        totalDrag += delta
                                        val absoluteIndex = (dragStartIndex + totalDrag / step)
                                            .coerceIn(0f, (currentCount - 1).toFloat())
                                        if (glassPill) {
                                            pill.dragTo(absoluteIndex)
                                        } else {
                                            dragOffset = absoluteIndex * step - currentSelectedIndex * step
                                        }
                                        val approximateTab = absoluteIndex.roundToInt()
                                        if (approximateTab != lastHapticTab) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            lastHapticTab = approximateTab
                                        }
                                    },
                                )
                            } finally {
                                if (holding) {
                                    holding = false
                                    pill.release(currentSelectedIndex)
                                    dragOffset = 0f
                                }
                            }
                        },
                ) {
                    items.forEachIndexed { index, screen ->
                        val selected = isSelected(screen)
                        AuraNewDesignTab(
                            icon = auraNewDesignNavIcon(screen),
                            label = stringResource(screen.titleId),
                            selected = selected,
                            spec = AuraGlassSpring,
                            onClick = { auraNavTap(screen); onItemClick(screen, selected) },
                            dot = auraNavShowsDot(screen, selected, novedadesDot),
                        )
                    }
                    if (onSettingsClick != null) {
                        AuraNewDesignTab(
                            icon = AuraIcons.Settings,
                            label = stringResource(R.string.settings),
                            selected = settingsSelected,
                            spec = AuraGlassSpring,
                            onClick = onSettingsClick,
                        )
                    }
                }
            }
            if (glassPill && showPill && !pill.isFlat) {
                GlassSelectionPill(
                    motion = pill,
                    fillColor = AuraFixedGlass.Indicator,
                    barGlass = barGlass,
                    tabRow = tabRow,
                    modifier = Modifier
                        .matchParentSize()
                        .pillPlacement(
                            center = { pillCenterInRow(pill.position) + Offset(padLeftPx, padTopPx) },
                            size = { pill.liveSize(restSize, liftedSize) },
                        ),
                )
            }
        }
        // The bar's band continues under the gesture bar, as before.
        Spacer(Modifier.height(bottomInset))
    }
}

/**
 * One tab of the new design's bars: BitChord's `BottomBarItem` — a 28 dp glyph over a 10 sp label, pure white when selected
 * and 65 % otherwise (a 200 ms colour tween), the glyph growing to 1.08 on [spec]. The click sits before the round clip, so
 * the whole cell takes the tap (row 825).
 */
@Composable
internal fun RowScope.AuraNewDesignTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    spec: AnimationSpec<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dot: Boolean = false,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spec,
        label = "auraTabScale",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) AuraFixedGlass.Content else AuraFixedGlass.Content.copy(alpha = AuraFixedGlass.UNSELECTED_ALPHA),
        animationSpec = tween(200),
        label = "auraTabTint",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected }
            .clip(AuraShapes.Pill)
            .padding(vertical = TAB_VERTICAL_PADDING),
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = TAB_ICON_SIZE,
            tint = tint,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.auraNavDot(dot),
        )
        Spacer(Modifier.height(TAB_ICON_LABEL_GAP))
        Text(
            text = label,
            style = AuraType.NavLabel.copy(fontSize = 10.sp, letterSpacing = 0.5.sp),
            color = tint,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** BitChord's collapsed row: 48 dp circles 28 dp in from the sides, 14 dp from the now playing pill between them. */
internal val AuraFoldGutter: Dp = 28.dp
internal val AuraFoldCircle: Dp = 48.dp
internal val AuraFoldSpacing: Dp = 14.dp

/**
 * Row 1027: BitChord's GlassNavBar folded inline (FloatingTabBar's `InlineBar`) — the selected tab as a glass circle at the
 * start, Buscar's circle at the end, and the now playing pill (the mini, which the player sheet lowers into this band) between
 * them; with nothing loaded the two circles are packed in the middle. Centred on the expanded capsule's centre line, inside the
 * same [AuraNavBarHeight] band MainActivity measures. The inline circle unfolds the bar and acts as its tab (a tap on the
 * selected tab scrolls its page to the top, the same call as the expanded bar); Buscar opens Buscar and the bar stays folded
 * (row 1051: Buscar folds too, as BitChord's bar does on every page) until a page scrolls back up or the tab circle is tapped.
 * With a mini only the two side strips take touches (their gutter and gap go to their circle, as row 825's nearest cell): the
 * middle is the mini's. Without one the whole band routes a stray tap to the nearer circle.
 */
@Composable
private fun AuraNewDesignFoldedBar(
    inlineTab: Screens?,
    searchTab: Screens?,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    bottomInset: Dp,
    hasMini: Boolean,
    glassPaused: () -> Boolean,
) {
    val glassMoving = glassPaused()
    val novedadesDot = rememberNovedadesDot()
    val onInline: () -> Unit = {
        if (inlineTab != null) {
            AuraNavFold.expand()
            auraNavTap(inlineTab)
            onItemClick(inlineTab, isSelected(inlineTab))
        }
    }
    val onSearch: () -> Unit = {
        if (searchTab != null) {
            auraNavTap(searchTab)
            onItemClick(searchTab, isSelected(searchTab))
        }
    }
    val inlineCircle: @Composable () -> Unit = {
        if (inlineTab != null) {
            AuraFoldTabCircle(
                icon = auraNewDesignNavIcon(inlineTab),
                label = stringResource(inlineTab.titleId),
                selected = isSelected(inlineTab),
                glassMoving = glassMoving,
                onClick = onInline,
                dot = auraNavShowsDot(inlineTab, isSelected(inlineTab), novedadesDot),
            )
        }
    }
    val searchCircle: @Composable () -> Unit = {
        if (searchTab != null) {
            AuraFoldTabCircle(
                icon = auraNewDesignNavIcon(searchTab),
                label = stringResource(searchTab.titleId),
                selected = isSelected(searchTab),
                glassMoving = glassMoving,
                onClick = onSearch,
            )
        }
    }
    val latestOnInline by rememberUpdatedState(onInline)
    val latestOnSearch by rememberUpdatedState(onSearch)
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AuraNavBarHeight)
                // Row 825 (a)(2): with nothing playing the whole band is the bar's, so a near miss never reaches the page
                // below: it goes to the nearer circle (the inline one left of the centre, Buscar right of it). With a mini,
                // the middle is the mini's and only the side strips take touches (AuraFoldSide).
                .then(
                    if (hasMini) {
                        Modifier
                    } else {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                                if (down.isConsumed || up.isConsumed) return@awaitEachGesture
                                if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                                up.consume()
                                if (up.position.x < size.width / 2f) latestOnInline() else latestOnSearch()
                            }
                        }
                    },
                ),
        ) {
            if (hasMini) {
                Row(modifier = Modifier.fillMaxSize()) {
                    AuraFoldSide(onTap = onInline, atStart = true, content = inlineCircle)
                    Spacer(Modifier.weight(1f))
                    AuraFoldSide(onTap = onSearch, atStart = false, content = searchCircle)
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AuraFoldSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    inlineCircle()
                    searchCircle()
                }
            }
        }
        Spacer(Modifier.height(bottomInset))
    }
}

/** One side of the folded row: its circle, and its gutter and gap sending a stray tap to that circle (row 825's rule). */
@Composable
private fun RowScope.AuraFoldSide(
    onTap: () -> Unit,
    atStart: Boolean,
    content: @Composable () -> Unit,
) {
    val latestOnTap by rememberUpdatedState(onTap)
    Box(
        contentAlignment = if (atStart) Alignment.CenterStart else Alignment.CenterEnd,
        modifier = Modifier
            .width(AuraFoldGutter + AuraFoldCircle + AuraFoldSpacing)
            .fillMaxHeight()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    if (down.isConsumed || up.isConsumed) return@awaitEachGesture
                    if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    up.consume()
                    latestOnTap()
                }
            }
            .padding(
                start = if (atStart) AuraFoldGutter else 0.dp,
                end = if (atStart) 0.dp else AuraFoldGutter,
            ),
    ) {
        content()
    }
}

/**
 * A tab of the folded row (FloatingTabBar's `InlineTab` / `InlineStandaloneTab`): its 28 dp glyph in 10 dp of padding on
 * BitChord's liquid glass, white when selected and 65 % otherwise, no label. The glass gives way to its tint while the bar
 * slides with the player sheet (row 939). The click sits outside the round clip (row 825).
 */
@Composable
private fun AuraFoldTabCircle(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    glassMoving: Boolean,
    onClick: () -> Unit,
    dot: Boolean = false,
) {
    val glassConfig = LocalGlassEffectConfig.current
    val tint = if (selected) AuraFixedGlass.Content else AuraFixedGlass.Content.copy(alpha = AuraFixedGlass.UNSELECTED_ALPHA)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(AuraFoldCircle)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = label,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                contentDescription = label
            }
            .clip(CircleShape)
            .then(
                if (glassMoving) {
                    Modifier
                        .background(shellGlassTint)
                        .border(AuraFixedGlass.EdgeWidth, AuraFixedGlass.EdgeColor, CircleShape)
                } else {
                    Modifier.auraFixedLiquidGlass(shape = CircleShape, config = glassConfig)
                },
            ),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = TAB_ICON_SIZE, tint = tint, modifier = Modifier.auraNavDot(dot))
    }
}

/**
 * [AuraWideNavCapsule] in the new design: the same cells as [AuraNewDesignNavigationBar] in BitChord's glass capsule
 * (liquid glass, haze material or the container, with the hairline where there is no liquid rim), sized and placed by
 * MainActivity exactly as before.
 */
@Composable
internal fun AuraNewDesignWideCapsule(
    items: List<Screens>,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    glassPaused: () -> Boolean = { false },
) {
    val hazeState = LocalShellHazeState.current
    val glassMoving = glassPaused()
    val novedadesDot = rememberNovedadesDot()
    val glass = LocalGlassEffectConfig.current
    val liquidGlass = glass.interactive && glass.globalEnabled && isGlassSupported() && glass.navBarEnabled
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TAB_GAP),
        modifier = modifier
            .clip(AuraShapes.Pill)
            .then(
                when {
                    glassMoving && (liquidGlass || (hazeState != null && glass.navBarEnabled)) -> Modifier.background(shellGlassTint)
                    liquidGlass -> Modifier.auraFixedLiquidGlass(shape = AuraShapes.Pill, config = glass)
                    hazeState != null && glass.navBarEnabled -> Modifier.auraFixedHaze(hazeState, auraFixedHazeStyle(thin = true))
                    else -> Modifier.background(AuraFixedGlass.Container)
                },
            )
            .then(
                if (liquidGlass && !glassMoving) Modifier
                else Modifier.border(AuraFixedGlass.EdgeWidth, AuraFixedGlass.EdgeColor, AuraShapes.Pill),
            )
            .padding(AuraBarPillInset),
    ) {
        items.forEach { screen ->
            val selected = isSelected(screen)
            AuraNewDesignTab(
                icon = auraNewDesignNavIcon(screen),
                label = stringResource(screen.titleId),
                selected = selected,
                spec = AuraGlassSpring,
                onClick = { auraNavTap(screen); onItemClick(screen, selected) },
                dot = auraNavShowsDot(screen, selected, novedadesDot),
                modifier = Modifier.background(
                    if (selected) AuraFixedGlass.Indicator else androidx.compose.ui.graphics.Color.Transparent,
                    AuraShapes.Pill,
                ),
            )
        }
    }
}

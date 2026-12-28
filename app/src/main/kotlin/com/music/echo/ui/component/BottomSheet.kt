

package iad1tya.echo.music.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.constants.MiniPlayerHeight
import iad1tya.echo.music.constants.NavigationBarAnimationSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs
import timber.log.Timber
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog


@Composable
fun BottomSheet(
    state: BottomSheetState,
    modifier: Modifier = Modifier,
    background: @Composable (BoxScope.() -> Unit) = { },
    onDismiss: (() -> Unit)? = null,
    collapsedContent: @Composable BoxScope.() -> Unit,
    isExpandable: Boolean = true,
    /**
     * 🔴 false cuando [collapsedContent] es una **barra de botones** y no una superficie que se
     * arrastra (dueño, 2026-09-17: *"el botón de cast cuesta que me funcione, tengo que tocarlo varias
     * veces para que quede"*).
     *
     * El detector de arrastre vertical está sobre un `fillMaxSize()`, o sea que cubre TAMBIÉN la barra
     * colapsada. `detectVerticalDragGestures` no exige que el toque llegue sin consumir, así que compite
     * de tú a tú con el `clickable` de cada botón: en cuanto el dedo se mueve unos píxeles durante el
     * toque — lo normal con un dedo real sobre un objetivo de 40 dp — el arrastre reclama el gesto y el
     * clic **nunca llega**. De ahí "tengo que tocarlo varias veces".
     *
     * Con `false` el arrastre solo existe mientras la hoja **no** está colapsada, así que:
     *  - colapsada → los botones reciben todos los toques;
     *  - expandida → se sigue pudiendo arrastrar para cerrarla.
     *
     * No se pierde forma de abrirla: el `clickable` de [collapsedContent] (más abajo) sigue expandiendo
     * al tocar la barra, y la barra de la cola tiene además su propio botón de "cola". Por eso este
     * parámetro es opt-in y **no** el comportamiento por defecto: la píldora del minirreproductor SÍ
     * es una superficie que se arrastra hacia arriba, y ahí el arrastre tiene que seguir cubriéndola.
     */
    dragCollapsedContent: Boolean = true,
    // Height of the docked strip this sheet hands to [collapsedContent].
    //
    // It used to be [MiniPlayerHeight], hard-coded, for EVERY sheet. That is right for a mini player
    // (it never pays a system-bar inset: the shell's own bar sits under it) and WRONG for any collapsed
    // content that steps off the navigation bar itself, which is what the collapsed queue bar does:
    // its caller sizes the docked strip as `QueuePeekHeight + navigation inset`, but the box it was
    // measured in stayed 64 dp, so the bar's own `windowInsetsPadding(Bottom)` came out of the BUTTONS
    // instead of out of the strip. With the classic three-button navigation bar (~48 dp) that left 16 dp
    // for a row of 48 dp controls, and `sizeIn(min = 48.dp)` is a MINIMUM the parent may coerce down —
    // hence the reported "los botones se vuelven ultra pequeños" with the three-button bar and not with
    // gestures (~24 dp). Callers whose collapsed content pays the inset pass the same bound they used for
    // the strip, so the inset comes out of the strip and the controls keep their full size.
    collapsedContentHeight: Dp = MiniPlayerHeight,
    // false: a tap on the docked strip does not expand the sheet; only [collapsedContent]'s own buttons act. Owner 2026-12-09:
    // the new player's bottom row opened the queue from a tap beside ⋯ / share / the text.
    expandOnCollapsedTap: Boolean = true,
    // Row 1304: drawn over the content and the docked strip while the sheet travels — composed with the content, never at the
    // expanded rest, so it costs nothing while the sheet sits still. null (the default): nothing, as before. The new design's
    // phone player flies the mini's cover into its artwork in it ([iad1tya.echo.music.ui.newui.AuraMiniCoverFlight]).
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    // Row 1998: the background's and the content's own width at the sheet's end edge while the docked strip needs a wider sheet (the
    // split player: its mini row is wider than its pane), so neither is measured again when the sheet narrows. Unspecified: all of it.
    contentWidth: Dp = Dp.Unspecified,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val contentSlot = if (contentWidth == Dp.Unspecified) Modifier else Modifier.wrapContentWidth(Alignment.End).width(contentWidth)
    // Row 1068: whether the touch now under way went down on the pill while it slid to its fold rest (read by the handlers only).
    var downOnSlidingPill by remember { mutableStateOf(false) }
    
    // Only compose the player's background slot when NOT fully docked. While collapsed the background
    // is at alpha 0 yet still RAN — animated styles (GLOW/LIVE_MESH) kept an InfiniteTransition ticking
    // and redrew every frame behind the mini-player, invisible per-frame GPU/CPU burn on every tier
    // (fluidity/battery audit). isCollapsed clears the instant a drag begins, so the fade-in is intact.
    if (!state.isCollapsed) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    // Draw-phase read (HALLAZGO-027): progress is sampled here at draw time, never
                    // in composition, so the flip does not recompose this tree once per frame.
                    alpha = BottomSheetVisuals.backgroundAlpha(state.progress)
                }
                .fillMaxSize()
                .then(contentSlot),
            content = background
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            
            .graphicsLayer {
                val y = (state.expandedBound - state.value)
                    .toPx()
                    .coerceAtLeast(0f)
                translationY = y
            }
            .then(
                if (state.holdRestWhileFollowing) {
                    Modifier.pointerInput(state) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            downOnSlidingPill = state.slidingToFoldRest
                        }
                    }
                } else {
                    Modifier
                },
            )
            .pointerInput(state, isExpandable, dragCollapsedContent, !dragCollapsedContent && state.isCollapsed) {
                if (!isExpandable) return@pointerInput
                // Ver [dragCollapsedContent]: sobre una barra de botones el arrastre le roba el clic.
                if (!dragCollapsedContent && state.isCollapsed) return@pointerInput
                val velocityTracker = VelocityTracker()
                var ignoreDrag = false
                var startedExpanded = false

                detectVerticalDragGestures(
                    onDragStart = {
                        ignoreDrag = state.holdRestWhileFollowing && downOnSlidingPill
                        startedExpanded = state.isExpanded
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (ignoreDrag) return@detectVerticalDragGestures
                        velocityTracker.addPointerInputChange(change)
                        state.dispatchRawDelta(dragAmount)
                    },
                    onDragCancel = {
                        velocityTracker.resetTracking()
                        if (ignoreDrag) return@detectVerticalDragGestures
                        if (!state.holdRestWhileFollowing) {
                            state.snapTo(state.collapsedBound)
                        } else if (startedExpanded) {
                            state.expandSoft()
                        } else {
                            state.snapToCollapsed()
                        }
                    },
                    onDragEnd = {
                        if (ignoreDrag) return@detectVerticalDragGestures
                        val velocity = -velocityTracker.calculateVelocity().y
                        velocityTracker.resetTracking()
                        state.performFling(velocity, onDismiss)
                    }
                )
            }
            .graphicsLayer {
                val cornerRadius = if (!state.isExpanded) 16.dp.toPx() else 0f
                shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
                clip = true
            }
    ) {
        if (!state.isCollapsed && !state.isDismissed) {
            BackHandler(onBack = { if (state.splitBackHandler?.invoke() != true) state.collapseSoft() })
        }

        
        // [BottomSheetState.contentWarm]: an expand started by a TAP composes this (heavy) tree one or two frames BEFORE
        // the spring starts, while the sheet is still collapsed and its alpha is 0 — so the frames of the flip that the
        // user sees are not the ones that pay for composing the whole player (owner 2026-10-19, foldable: «las
        // animaciones … se ven muy feas, no son fluidas»). A drag still composes it on its first movement, as before.
        // [BottomSheetState.contentHeld] (row 1196, review 2): a drag a scrolling child of the content handed to this sheet
        // keeps the content — and so that drag's own gesture — alive down to and past the collapsed rest, so it still ends
        // through the sheet's fling (dismiss included) instead of being cut off when the content would leave.
        if (!state.isCollapsed || state.contentWarm || state.contentHeld) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .then(contentSlot)
                    .graphicsLayer {
                        alpha = BottomSheetVisuals.contentAlpha(state.progress)
                    },
                content = content
            )
        }

        // Pre-composed, NOT gated on isExpanded (HALLAZGO-027): the old gate composed the whole
        // mini-player tree in one synchronous chunk the instant expansion ended (1dp from the top),
        // right in the middle of the collapse animation — a visible hitch on every back gesture.
        // Keeping it composed costs one small subtree; its fade is the draw-phase alpha below, and
        // it is not PLACED while expanded so the invisible strip at the top of the expanded sheet
        // neither draws nor steals taps (a disabled clickable still hit-tests and blocks what is under it).
        if (onDismiss == null || !state.isDismissed) {
            Box(
                modifier =
                Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            if (!state.isExpanded) placeable.place(0, 0)
                        }
                    }
                    .graphicsLayer {
                        alpha = BottomSheetVisuals.miniAlpha(state.progress)
                    }.then(
                        if (!expandOnCollapsedTap) Modifier else Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = !state.isExpanded,
                            onClick = {
                                if (state.holdRestWhileFollowing && downOnSlidingPill) return@clickable
                                ActionLog.tap(ActionId.SHEET_EXPAND); if (isExpandable) state.expandSoft()
                            },
                        ),
                    ).fillMaxWidth()
                    .height(collapsedContentHeight),
                content = collapsedContent,
            )
        }

        // Row 1304: see [overlay]. Last, so it draws over the content and the strip; a plain Box takes no touch.
        if (overlay != null && !state.isExpanded && (!state.isCollapsed || state.contentWarm || state.contentHeld)) {
            Box(modifier = Modifier.fillMaxSize(), content = overlay)
        }
    }
}

@Stable
class BottomSheetState(
    draggableState: DraggableState,
    private val coroutineScope: CoroutineScope,
    private val animatable: Animatable<Dp, AnimationVector1D>,
    private val onAnchorChanged: (Int) -> Unit,
    // Row 2335: NOT named like the property: [isCollapsed] and [progress] are property initializers, where a constructor parameter
    // hides the property of the same name, so they kept measuring from the rest the state was built with.
    initialCollapsedBound: Dp,
    private val readAnchor: () -> Int,
) : DraggableState by draggableState {
    /**
     * Row 1154: the collapsed rest moves IN PLACE (a fold of the new design's bar on scroll, the bar hiding): before, each new rest
     * built a new state, so its caller, the player and every effect or gesture keyed on the state restarted on each fold.
     */
    var collapsedBound by mutableStateOf(initialCollapsedBound)
        internal set

    /** Row 1154: the slide to a new rest that owns [followingCollapsedBound] now (a newer slide takes it over). */
    internal var followRun: Any? = null

    /**
     * Row 1053: the anchor this sheet rests at or is heading to — the one saved with the screen — not where its animation is
     * this frame (a sheet restored open after the activity came back starts its slide at 0, where [isDismissed] reads true).
     */
    val anchor: Int
        get() = readAnchor()

    /**
     * Split player (wide windows, new UI): the sheet IS the right pane, so navigating — a tap on the bottom bar,
     * «Ver álbum», «Ir al artista», Ajustes… — must leave it open. Owner 2026-10-15: «que si el reproductor está
     * abierto en pantalla dividida no se minimice hasta que yo lo haga manualmente, porque cada vez que toco un
     * botón de la barra de exploración se cierra, y eso no me gusta». Set from `MainActivity` (a plain field read by
     * click handlers, never by composition); false = the sheet collapses after navigating, exactly as before.
     */
    var keepOpenWhenNavigating: Boolean = false

    /**
     * Split mode: the system Back pops the LEFT pane first (Spotify) and only minimizes the player when the left
     * pane has nowhere to go. Returns true when it consumed the Back.
     */
    var splitBackHandler: (() -> Boolean)? = null

    /** Collapse after a navigation — unless this is the split pane, which stays until the user minimizes it. */
    fun collapseAfterNavigate() {
        if (!keepOpenWhenNavigating) collapseSoft()
    }

    /**
     * true from the moment a tapped expand asks for the content until the sheet has really left the collapsed position
     * (or went back / was dismissed). Read in composition by [BottomSheet]; it only changes twice per expand.
     */
    var contentWarm by mutableStateOf(false)
        private set

    /**
     * Row 1196 (review 2): true while a drag that a scrolling child of the content (the new design's lyrics-card page) handed to
     * this sheet is still under way. The content stays composed meanwhile even at or below the collapsed rest, so that child's
     * gesture is not torn down mid-drag and still ends through [performFling] (expand, collapse or dismiss, with the anchor
     * saved). Set and cleared only by that hand-over; it changes twice per such drag.
     */
    var contentHeld by mutableStateOf(false)
        internal set

    val dismissedBound: Dp
        get() = animatable.lowerBound!!

    val expandedBound: Dp
        get() = animatable.upperBound!!

    val value by animatable.asState()

    val isDismissed by derivedStateOf {
        value == animatable.lowerBound!!
    }

    /**
     * true while a collapsed sheet only slides to a new [collapsedBound] (the navigation bar hid or came back, ~0.6 s):
     * it is still the mini player, so its buttons must keep answering instead of the strip's tap opening the player.
     */
    internal var followingCollapsedBound by mutableStateOf(false)

    /**
     * Row 1027: true for the new design's player sheet on a phone, whose rest moves each time the glass bar folds or unfolds
     * on scroll. There a sheet only sliding to its new rest stays at rest for [progress] too (0): the mini does not fade and
     * the bar does not slide for those 0.6 s. False everywhere else: exactly as before.
     */
    internal var holdRestWhileFollowing = false

    /**
     * Row 1068 (owner, beta8: «a veces, de la nada, cuando deslizo hacia arriba se abre el reproductor en pantalla completa»):
     * the new design's phone pill is sliding to its folded / unfolded rest because a page scrolled, and is still more than
     * 1 dp from it (the spring's tail, with the pill already still to the eye, does not count). A touch that goes down on it
     * then was meant for the page it slid over: it neither opens nor drags the player. Read in the touch handlers only.
     */
    internal val slidingToFoldRest: Boolean
        get() = holdRestWhileFollowing && followingCollapsedBound && abs((value - collapsedBound).value) > 1f

    val isCollapsed by derivedStateOf {
        value <= collapsedBound + 1.dp || followingCollapsedBound
    }

    val isExpanded by derivedStateOf {
        animatable.upperBound?.let { value >= it - 1.dp } ?: false
    }

    val progress by derivedStateOf {
        if (holdRestWhileFollowing && followingCollapsedBound) {
            0f
        } else {
            1f - (animatable.upperBound!! - animatable.value) / (animatable.upperBound!! - collapsedBound)
        }
    }

    fun collapse(animationSpec: AnimationSpec<Dp>) {
        onAnchorChanged(collapsedAnchor)
        coroutineScope.launch {
            animatable.animateTo(collapsedBound, animationSpec)
            contentWarm = false
        }
    }

    fun expand(animationSpec: AnimationSpec<Dp>) {
        // Row 557 (owner 2026-10-31: «toco una cosa y de la nada se abre el reproductor»): only 4 call sites log their own
        // PLAYER_EXPAND, and none of them showed up for the last report. This logs WHO asked, for every expand of a sheet that is not
        // already open: the first caller outside this file (class and line; names are the R8-mapped ones, the mapping file of the
        // build decodes them). No user data.
        if (!isExpanded) {
            // Row 1157: the stack is captured here, but turned into class names and line numbers (the costly part) off the
            // main thread, so the tap that opens the player does not pay for it before the first frame of the flip.
            val trace = Throwable()
            coroutineScope.launch(Dispatchers.Default) {
                val caller = trace.stackTrace.firstOrNull { !it.className.contains("BottomSheet") && !it.className.startsWith("java.") }
                Timber.tag("BottomSheet").i("SHEET_EXPAND from=%s:%d", caller?.className?.substringAfterLast('.') ?: "?", caller?.lineNumber ?: -1)
            }
        }
        onAnchorChanged(expandedAnchor)
        coroutineScope.launch {
            // From the collapsed position the whole player tree is composed on the first frame of the flip, and the
            // spring has already started its clock: the frames the user sees are skipped. Compose it first (alpha is 0
            // there, nothing shows), give it two frames, THEN start moving. Only for a sheet that really sits collapsed:
            // a mid-way expand (a fling released half way) already has the content.
            try {
                if (isCollapsed && !contentWarm) {
                    contentWarm = true
                    withFrameNanos { }
                    withFrameNanos { }
                }
                animatable.animateTo(animatable.upperBound!!, animationSpec)
            } finally {
                // Also on cancellation (a drag took over, a collapse started): the flag must never outlive the expand,
                // or a collapsed sheet would keep its whole player tree composed.
                contentWarm = false
            }
        }
    }

    private fun collapse() {
        collapse(spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = SHEET_VISIBILITY_THRESHOLD))
    }

    private fun expand() {
        expand(spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = SHEET_VISIBILITY_THRESHOLD))
    }

    // Row 1159 (owner 2026-12-13: «sus animaciones se traban»): the player's tap open / close on StiffnessMedium (was
    // StiffnessMediumLow), the same spring as the fling.
    fun collapseSoft() {
        collapse(spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = SHEET_VISIBILITY_THRESHOLD))
    }

    fun expandSoft() {
        expand(spring(stiffness = Spring.StiffnessMedium, visibilityThreshold = SHEET_VISIBILITY_THRESHOLD))
    }

    fun dismiss() {
        onAnchorChanged(dismissedAnchor)
        coroutineScope.launch {
            animatable.animateTo(animatable.lowerBound!!)
            contentWarm = false
        }
    }
    
    suspend fun dismissAndWait() {
        onAnchorChanged(dismissedAnchor)
        animatable.animateTo(animatable.lowerBound!!)
        contentWarm = false
    }

    fun snapTo(value: Dp) {
        // UNDISPATCHED: the value moves inside the input event that asked for it, so the next frame draws THIS finger
        // position and not the previous one (a plain launch posted the snap behind the event on the main dispatcher —
        // a frame of lag on every drag delta, worst on a big foldable pane).
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            animatable.snapTo(value)
        }
    }

    /** Row 1068: [snapTo] the collapsed rest and save it as the anchor the next new state (a fold on scroll) slides to. */
    internal fun snapToCollapsed() {
        onAnchorChanged(collapsedAnchor)
        snapTo(collapsedBound)
    }

    fun performFling(velocity: Float, onDismiss: (() -> Unit)?) {
        if (velocity > 250) {
            expand()
        } else if (velocity < -250) {
            if (value < collapsedBound && onDismiss != null) {
                dismiss()
                onDismiss.invoke()
            } else {
                collapse()
            }
        } else {
            val l0 = dismissedBound
            val l1 = (collapsedBound - dismissedBound) / 2
            val l2 = (expandedBound - collapsedBound) / 2
            val l3 = expandedBound

            when (value) {
                in l0..l1 -> {
                    if (onDismiss != null) {
                        dismiss()
                        onDismiss.invoke()
                    } else {
                        collapse()
                    }
                }

                in l1..l2 -> collapse()
                in l2..l3 -> expand()
                else -> Unit
            }
        }
    }

    val preUpPostDownNestedScrollConnection
        get() = object : NestedScrollConnection {
            var isTopReached = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isExpanded && available.y < 0) {
                    isTopReached = false
                }

                return if (isTopReached && available.y < 0 && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!isTopReached) {
                    isTopReached = consumed.y == 0f && available.y > 0
                }

                return if (isTopReached && source == NestedScrollSource.UserInput) {
                    dispatchRawDelta(available.y)
                    available
                } else {
                    Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return if (isTopReached) {
                    val velocity = -available.y
                    performFling(velocity, null)

                    available
                } else {
                    Velocity.Zero
                }
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                isTopReached = false
                return Velocity.Zero
            }
        }
}

/**
 * A spring on a `Dp` with no threshold keeps running until it is 0.01 dp from its target — sub-pixel movement that
 * still invalidates the sheet's layers every frame for the last fifth of a second. 0.1 dp is under a physical pixel on
 * every density this app runs on (the same value `animateDpAsState` uses), so the flip ends when the eye can no
 * longer tell.
 */
private val SHEET_VISIBILITY_THRESHOLD = 0.1.dp

const val expandedAnchor = 2
const val collapsedAnchor = 1
const val dismissedAnchor = 0

@Composable
fun rememberBottomSheetState(
    dismissedBound: Dp,
    expandedBound: Dp,
    collapsedBound: Dp = dismissedBound,
    initialAnchor: Int = dismissedAnchor,
    /** See [BottomSheetState.holdRestWhileFollowing]. */
    holdRestWhileFollowing: Boolean = false,
    /**
     * Row 1154: a part of the collapsed rest added to [collapsedBound] and read OUTSIDE composition (the new design's fold on
     * scroll): when it changes the same state slides to its new rest, and the caller does not recompose.
     */
    collapsedBoundExtra: () -> Dp = { 0.dp },
): BottomSheetState {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var previousAnchor by rememberSaveable {
        mutableIntStateOf(initialAnchor)
    }
    val animatable = remember {
        Animatable(0.dp, Dp.VectorConverter)
    }
    // Row 1027: the slide to a new collapsed rest that is running, if any (a fold flipping back mid-slide).
    val followingRun = remember { arrayOfNulls<Any>(1) }
    val latestCollapsedBound by rememberUpdatedState(collapsedBound)
    val latestCollapsedBoundExtra by rememberUpdatedState(collapsedBoundExtra)

    // Sets the rest and slides the sheet to the anchor it rests at or is heading to. Row 1154: one state lives through every new
    // rest, so each slide owns the state's mark until a newer slide takes it over.
    fun slideToAnchor(state: BottomSheetState, newCollapsedBound: Dp) {
        val initialValue = when (previousAnchor) {
            expandedAnchor -> expandedBound
            collapsedAnchor -> newCollapsedBound
            dismissedAnchor -> dismissedBound
            else -> error("Unknown BottomSheet anchor")
        }
        val run = Any()
        state.followRun = run
        // Only a sheet that SITS collapsed: one still animating there (a collapse after «Ver álbum») keeps its content.
        // Row 1027 (new design only): one still sliding to its previous collapsed rest sits collapsed too — the bar
        // folded and unfolded again within the slide.
        state.followingCollapsedBound = previousAnchor == collapsedAnchor && !animatable.isRunning ||
            state.holdRestWhileFollowing && previousAnchor == collapsedAnchor && followingRun[0] != null
        state.collapsedBound = newCollapsedBound
        coroutineScope.launch {
            if (state.followingCollapsedBound) followingRun[0] = run
            try {
                animatable.animateTo(initialValue, NavigationBarAnimationSpec)
            } finally {
                // Also when a drag or an expand takes the animatable over; a newer slide keeps its own mark.
                if (state.followRun === run) state.followingCollapsedBound = false
                if (followingRun[0] === run) followingRun[0] = null
            }
        }
    }

    val sheetState = remember(dismissedBound, expandedBound, coroutineScope, holdRestWhileFollowing) {
        animatable.updateBounds(dismissedBound.coerceAtMost(expandedBound), expandedBound)

        val startCollapsedBound = collapsedBound + Snapshot.withoutReadObservation { collapsedBoundExtra() }
        BottomSheetState(
            draggableState = DraggableState { delta ->
                // UNDISPATCHED, see [BottomSheetState.snapTo]: one drag delta = one synchronous position update.
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    animatable.snapTo(animatable.value - with(density) { delta.toDp() })
                }
            },
            onAnchorChanged = { previousAnchor = it },
            coroutineScope = coroutineScope,
            animatable = animatable,
            initialCollapsedBound = startCollapsedBound,
            readAnchor = { previousAnchor },
        ).also { state ->
            state.holdRestWhileFollowing = holdRestWhileFollowing
            slideToAnchor(state, startCollapsedBound)
        }
    }
    // Row 1154: a new rest moves this state; nothing is rebuilt and the caller is not recomposed for the fold.
    LaunchedEffect(sheetState) {
        snapshotFlow { latestCollapsedBound + latestCollapsedBoundExtra() }.collect { bound ->
            if (bound != sheetState.collapsedBound) slideToAnchor(sheetState, bound)
        }
    }
    return sheetState
}

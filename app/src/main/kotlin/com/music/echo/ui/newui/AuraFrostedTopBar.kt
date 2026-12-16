/*
 * Row 1026 (owner 2026-12-09, beta6 «Aura = BitChord»: «ese blur que tira la parte de arriba de BitChord también lo
 * quiero»): BitChord's top chrome as shared components, for the screens of the new design to mount.
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): ui/components/FrostedTopBar.kt (`FrostedTopBar` on the
 * `transparentBackdrop = true, artworkPageChrome = true` path every page uses, `topBarHeight`, `topBarContentPadding`),
 * ui/components/TopFadeBlur.kt (`TopFadeBlur`), ui/components/BottomFadeScrim.kt (`BottomFadeScrim`, turned upside down
 * as MainActivity.kt mounts it at the top) and MainActivity.kt (the `scrolled` / `detailScrolled` / `topFadeAlpha`
 * derivedStateOf logic, TOP_FADE_START, TOP_FADE_RAMP, DETAIL_TITLE_DROP).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import iad1tya.echo.music.ui.component.isGlassSupported
import iad1tya.echo.music.utils.rememberLeanMode

/*
 * Usage (one screen of the new design; nothing is wired by this file):
 *
 *     val listState = rememberLazyListState()
 *     val chrome = rememberAuraTopChromeScroll(listState)              // a tab; detail: scrolledAfter = AuraDetailTitleDrop
 *     val fadeHaze = rememberAuraTopFadeHazeState()                     // null: glass off, API < 31 or Modo ligero
 *     Box(Modifier.fillMaxSize()) {
 *         LazyColumn(
 *             state = listState,
 *             contentPadding = PaddingValues(top = auraTopBarContentPadding()),
 *             modifier = Modifier.fillMaxSize().auraTopFadeSource(fadeHaze),
 *         ) { … }
 *         AuraTopFadeBlur(fadeHaze, pageColor = { AuraPalette.GroundDrawn }, topFadeAlpha = chrome.topFadeAlpha,
 *             modifier = Modifier.align(Alignment.TopCenter))
 *         AuraFrostedTopBar(title = …, scrolled = chrome.scrolled, onBack = …, modifier = Modifier.align(Alignment.TopCenter)) {
 *             AuraIconButton(icon = …, contentDescription = …, onClick = …)   // 48 dp each
 *         }
 *     }
 *
 * The blur must be a SIBLING drawn over the content it samples, never inside it, and it samples a page-local haze source
 * (the shell's source does not work from inside the NavHost: a descendant effect draws nothing, AuraAlbumScreen.kt
 * `AuraDetailTopBar`).
 */

/** The bar's own height under the status bar (FrostedTopBar.kt `TopBarContentHeight`). */
val AuraTopBarContentHeight = 52.dp

/** Between the bar's bottom edge and the first thing under it (FrostedTopBar.kt `TopBarContentGap`). */
val AuraTopBarContentGap = 12.dp

/** What each end of the bar holds, so a long title truncates instead of running under it (FrostedTopBar.kt). */
private val BackInset = 54.dp
private val BackCircleClear = 66.dp
private val WordmarkInset = 96.dp
private val ActionsInset = 56.dp

/** Row 1032 (review): between a centred title and an actions pill wider than [ActionsInset]. */
private val TitleActionsGap = 8.dp

/**
 * Row 1030 (review): below this mirrored room (3-4 actions on a phone) the title uses the space between back and the pill.
 * Above it — every bar of rows 1026 / 1032, the Library pill with account and toggle included — it stays centred as before.
 */
private val MinCentredTitle = 64.dp

/** Between a filling accessory and the actions pill (FrostedTopBar.kt `ACCESSORY_GAP`). */
private val AccessoryGap = 8.dp

/** BitChord's `BAR_GUTTER` (= `PAGE_GUTTER`, 16 dp): where the floating circles' outer edge sits. */
private val BarGutter = 16.dp

/** The 48 dp touch box around a 44 dp glass control: the slack on each side, kept outside the drawn glass. */
private val TouchSlack = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2

/**
 * Between two actions in the pill: BitChord's glyphs are 54 apart (44 slot + 10 gap); with Aura's 48 dp touch targets
 * that is a 6 dp gap.
 */
private val ActionSpacing = 6.dp

/**
 * How far down the window the bar ends: the status bar inset (read whether it shows or not, as BitChord's
 * `stableStatusBarInsets`, so pages do not jump when the player hides it) plus [AuraTopBarContentHeight].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun auraTopBarHeight(): Dp =
    WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding() + AuraTopBarContentHeight

/** Where page content starts: clear of the bar, plus [AuraTopBarContentGap]. */
@Composable
fun auraTopBarContentPadding(): Dp = auraTopBarHeight() + AuraTopBarContentGap

/**
 * Row 1151 (review): where a tab with no frosted bar (Novedades, Radio, the Library hub) starts its page — right under the status
 * bar; its big title brings its own 8 dp, so it lines up with Buscar's (status bar + 8 dp).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun auraTabContentTop(): Dp = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()

/**
 * BitChord's top bar on every page: no pane of its own, just floating glass over the page — the back circle at the
 * leading gutter, one pill holding [actions] at the trailing one — and a small centred [title] that fades in once
 * [scrolled] returns true (or while [trailingTitle] is set).
 *
 * @param title null = no title at all (BitChord@06b6585 itself keeps its centred title hidden on artwork pages).
 * @param scrolled a lambda, not a value: it flips as the list leaves its top, and reading it in the caller would
 *   recompose the whole screen on that frame. Only this bar reads it.
 * @param actions 48 dp controls with their own contentDescription (e.g. [AuraIconButton]); the glass pill draws 44 dp
 *   tall behind them.
 * @param accessory a control that fills the bar from the leading gutter to the actions, on a pill of its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuraFrostedTopBar(
    title: String?,
    scrolled: () -> Boolean,
    modifier: Modifier = Modifier,
    trailingTitle: String? = null,
    onBack: (() -> Unit)? = null,
    accessory: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    /** Row 1135 (owner 2026-12-13: «en todas las pantallas donde sale el avatar las quiero del lado izquierdo»): the pill at the leading side, after «Atrás». */
    actionsAtStart: Boolean = false,
) {
    val pillAtStart = actionsAtStart && accessory == null && actions != null
    val showTitle = title != null && (scrolled() || trailingTitle != null)
    val titleAlpha = animateFloatAsState(
        targetValue = if (showTitle) 1f else 0f,
        animationSpec = tween(220),
        label = "auraTopBarTitleAlpha",
    )
    // Row 1032 (review): the actions pill's real width (its 14 dp edge included), measured — a pill with an account and a toggle
    // is ~116 dp, more than [ActionsInset], and a long title ran under it. Changes only when the pill does (its toggle).
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    val actionsReserve = if (actions == null || accessory != null) {
        0.dp
    } else {
        with(LocalDensity.current) { actionsWidthPx.toDp() } + TitleActionsGap
    }
    // Row 1030 review: a pill of 3-4 actions (album, online list, Spotify / Apple list) reserved its width on BOTH sides and
    // left the centred title 0-4 dp. While the mirrored room is narrower than [MinCentredTitle], the title takes the room
    // between the back button and the pill instead (asymmetric); everywhere else it stays on the bar's centre, as before.
    var barWidthPx by remember { mutableIntStateOf(0) }
    val leftInset = if (onBack != null) BackInset else WordmarkInset
    // Row 1135: with the pill at the start, the title keeps clear of «Atrás» and the pill on the left — the pill's measured width
    // already spans from the screen edge (its start padding, «Atrás» included), so the reserve is all the room it needs.
    val startClear = actionsReserve
    val mirroredInset = if (pillAtStart) max(startClear, ActionsInset) else max(max(leftInset, ActionsInset), actionsReserve)
    val titleFitsCentred = barWidthPx == 0 ||
        with(LocalDensity.current) { barWidthPx.toDp() } - mirroredInset * 2 >= MinCentredTitle
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { barWidthPx = it.width }
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .height(AuraTopBarContentHeight),
    ) {
        if (title != null) {
            AnimatedContent(
                targetState = trailingTitle,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(260)) + slideInHorizontally(animationSpec = tween(260)) { it / 3 }) togetherWith
                        (fadeOut(animationSpec = tween(200)) + slideOutHorizontally(animationSpec = tween(200)) { -it / 3 })
                },
                label = "auraTopBarTitle",
                modifier = Modifier
                    .align(Alignment.Center)
                    // The same room on both sides, so the title stays on the bar's centre (FrostedTopBar.kt) — unless that
                    // leaves it too narrow: then the room between back and the pill (row 1030 review).
                    .then(
                        if (pillAtStart) {
                            if (titleFitsCentred) Modifier.padding(horizontal = mirroredInset) else Modifier.padding(start = startClear, end = BarGutter)
                        } else if (titleFitsCentred) {
                            Modifier.padding(horizontal = max(max(if (onBack != null) BackInset else WordmarkInset, ActionsInset), actionsReserve))
                        } else {
                            // Beside the pill the title starts past the back circle's 44 dp glass (14 + 2 + 44 = 60 dp), not under it.
                            Modifier.padding(start = if (onBack != null) BackCircleClear else leftInset, end = max(ActionsInset, actionsReserve))
                        },
                    )
                    .fillMaxWidth()
                    // Faded in the draw phase; hidden from TalkBack while the page's own heading owns the title.
                    .graphicsLayer { alpha = titleAlpha.value }
                    .then(if (showTitle) Modifier else Modifier.clearAndSetSemantics { }),
            ) { trailing ->
                if (trailing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = AuraType.RowTitle,
                            color = AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = trailing,
                            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Medium),
                            color = AuraPalette.OnGround,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                } else {
                    Text(
                        text = title,
                        style = AuraType.RowTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (onBack != null) {
            // 44 dp glass circle in a 48 dp touch box, «Atrás» for TalkBack; its circle's edge on the 16 dp gutter.
            AuraDetailBackButton(
                onClick = onBack,
                glass = true,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = BarGutter - TouchSlack),
            )
        }
        if (accessory != null || actions != null) {
            Row(
                modifier = Modifier
                    .align(if (pillAtStart) Alignment.CenterStart else Alignment.CenterEnd)
                    .then(if (accessory != null) Modifier.fillMaxWidth().padding(start = BarGutter) else Modifier)
                    // A filling accessory leaves no title to centre: only the pill alone is measured.
                    .then(if (accessory == null) Modifier.onSizeChanged { actionsWidthPx = it.width } else Modifier)
                    .then(
                        if (pillAtStart) {
                            // Row 1135: on the leading gutter, or after «Atrás» (its 48 dp box and the bar's 8 dp gap).
                            Modifier.padding(start = BarGutter - TouchSlack + (if (onBack != null) AuraSpacing.MinTouchTarget + AccessoryGap else 0.dp))
                        } else {
                            Modifier.padding(end = BarGutter - TouchSlack)
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (accessory != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(AuraTopControlSize)
                            .clip(AuraShapes.Pill)
                            .background(AuraPalette.GroundRaised),
                        contentAlignment = Alignment.CenterStart,
                    ) { accessory() }
                    if (actions != null) Spacer(Modifier.width(AccessoryGap))
                }
                if (actions != null) AuraTopBarActionsPill(actions)
            }
        }
    }
}

/**
 * One glass pill behind every action (FrostedTopBar.kt `ArtworkPageActions`): 44 dp tall, a circle around a single
 * action, growing (not jumping) as an action appears. The actions keep their 48 dp touch targets over it.
 */
@Composable
internal fun AuraTopBarActionsPill(actions: @Composable RowScope.() -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.animateContentSize(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
        ),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .padding(TouchSlack)
                .auraTopControlGlass(AuraShapes.Pill),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(ActionSpacing),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}

/**
 * The scroll reads the top chrome needs, as lambdas (not values): BitChord's derivedStateOf logic, so the screen that
 * holds the list never recomposes on a scroll frame — only the bar (on the [scrolled] flip) and the blur's draw.
 */
@Stable
class AuraTopChromeScroll internal constructor(
    /** True once the list has left its top: the bar's title fades in. */
    val scrolled: () -> Boolean,
    /** 0..1, the top blur / scrim's alpha: none while the list's first item (the header) is at rest. */
    val topFadeAlpha: () -> Float,
)

/** BitChord's tab threshold: 24 px of scroll before the bar's title comes in (MainActivity.kt `scrolled`). */
const val AURA_TAB_SCROLLED_PX = 24f

/** BitChord's album / playlist / artist pages: their big heading owns the title for the first 320 dp (DETAIL_TITLE_DROP). */
val AuraDetailTitleDrop = 320.dp

/** On an artist page the fade starts after 55 % of the header has scrolled away and takes 30 % of it (TOP_FADE_*). */
const val AURA_ARTIST_TOP_FADE_START = 0.55f
const val AURA_ARTIST_TOP_FADE_RAMP = 0.3f

/**
 * @param scrolledAfter how far the list scrolls before [AuraTopChromeScroll.scrolled]; null = BitChord's 24 px (tabs).
 *   Album / playlist / artist pages pass [AuraDetailTitleDrop].
 * @param fadeStart, fadeRamp fractions of the first item's height: 0 / 1 for Inicio (fade from the first pixel, full at
 *   the header's height), [AURA_ARTIST_TOP_FADE_START] / [AURA_ARTIST_TOP_FADE_RAMP] for an artist. A page with no
 *   header to protect passes `{ 1f }` to [AuraTopFadeBlur] instead.
 */
@Composable
fun rememberAuraTopChromeScroll(
    listState: LazyListState,
    scrolledAfter: Dp? = null,
    fadeStart: Float = 0f,
    fadeRamp: Float = 1f,
): AuraTopChromeScroll {
    val density = LocalDensity.current
    val thresholdPx = if (scrolledAfter == null) AURA_TAB_SCROLLED_PX else with(density) { scrolledAfter.toPx() }
    return remember(listState, thresholdPx, fadeStart, fadeRamp) {
        val scrolledState = derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > thresholdPx
        }
        val alphaState = derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) return@derivedStateOf 1f
            val header = listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == 0 }?.size?.toFloat()
                ?: return@derivedStateOf 0f
            val ramp = header * fadeRamp
            if (ramp <= 0f) return@derivedStateOf 1f
            ((listState.firstVisibleItemScrollOffset - header * fadeStart) / ramp).coerceIn(0f, 1f)
        }
        AuraTopChromeScroll(
            scrolled = { scrolledState.value },
            topFadeAlpha = { alphaState.value },
        )
    }
}

/** How far below the bar the blur runs out (TopFadeBlur.kt `FADE_RUN`). */
internal val FadeRun = 16.dp

/** The blur along the very top edge, where it is strongest (TopFadeBlur.kt `BLUR_MAX`). */
private val BlurMax = 24.dp

/** Where down the strip it starts handing over to the page, and the stops of that eased fade (TopFadeBlur.kt). */
private const val FOOT_FADE_START = 0.6f
private const val FOOT_FADE_STOPS = 8

/** The strip's opacity: whole down to [FOOT_FADE_START], then eased out to none at its foot. */
private val FootFade = Brush.verticalGradient(
    colorStops = Array(FOOT_FADE_STOPS + 1) { i ->
        val t = i / FOOT_FADE_STOPS.toFloat()
        val at = FOOT_FADE_START + (1f - FOOT_FADE_START) * t
        at to Color.Black.copy(alpha = 1f - EaseInOut.transform(t))
    },
)

/** The scrim's run under the status bar, and its stops (BottomFadeScrim.kt `FADE_HEIGHT`, `STOPS`). */
private val ScrimHeight = 180.dp
private const val SCRIM_STOPS = 16

/**
 * The blur's gate: Liquid Glass on (the shell has its haze source), Android 12+, not Modo ligero.
 * Row 1064 (review): with [phoneDetail] (the artist and list pages of the new design on the phone) the Liquid Glass switch does
 * not count — the blur samples the page's own haze source, never the shell's — as the bar of row 1051; Modo ligero and
 * Android < 12 still get the page-colour fade.
 * Row 1140: the tabs (Inicio, Novedades, Radio, the Library hub) pass the album page's own gate, [auraDetailTopFadeOn].
 */
@Composable
private fun auraTopFadeGlassOn(phoneDetail: Boolean = false): Boolean =
    (LocalShellHazeState.current != null || phoneDetail) && isGlassSupported() && !rememberLeanMode() &&
        !iad1tya.echo.music.utils.rememberAuraLightTier()

/**
 * Row 1064 (owner 2026-12-10, beta9: «la parte de arriba tiene un blur y cuando me desplazo hacia abajo se quita, y no debería
 * quitarse»): the artist and list pages of the new design keep [AuraTopFadeBlur] over their list while it scrolls, as BitChord.
 * Phone layout only: TV / car, the old design and the wide header (AuraWideTop) stay as they were.
 */
@Composable
internal fun auraDetailTopFadeOn(): Boolean = auraBitChordChrome() && auraPaneWidthDp().dp < AURA_WIDE_HERO_MIN_WIDTH

/**
 * Row 1064 + owner 2026-12-11: the top blur of a list page (YouTube Music, own, Spotify / Apple, collections). Like Inicio —
 * none over the cover at rest; full once the header (cover) has scrolled away, then it stays on while the list scrolls. The
 * page's tone ([AuraPalette.PageGroundDrawn]) is read while drawing: its ease redraws this strip, it recomposes nothing
 * (row 1065).
 */
@Composable
internal fun AuraListTopFade(hazeState: HazeState?, listState: LazyListState, modifier: Modifier = Modifier) {
    val coverFade = rememberAuraTopChromeScroll(listState)
    AuraTopFadeBlur(
        hazeState = hazeState,
        pageColor = { AuraPalette.PageGroundDrawn },
        topFadeAlpha = coverFade.topFadeAlpha,
        modifier = modifier,
        phoneDetail = true,
    )
}

/**
 * The page-local haze source [AuraTopFadeBlur] samples, or null where the blur is off (then the scrim stands in).
 * [phoneDetail]: see [auraTopFadeGlassOn].
 */
@Composable
fun rememberAuraTopFadeHazeState(phoneDetail: Boolean = false): HazeState? =
    if (auraTopFadeGlassOn(phoneDetail)) remember { HazeState() } else null

/**
 * Marks the page content (the list) as what [AuraTopFadeBlur] blurs. Nothing with a null [state].
 * Row 1032 (review): also tells the «sonando» bars inside it to hold still while under the strip ([auraTopFadeCoverWatch]),
 * so music playing never makes the blur redo itself every frame.
 *
 * Row 1151 (review): [noBar] on a tab with no frosted bar, the same as its [AuraTopFadeBlur]'s, so the bars hold still only
 * under its shorter strip.
 */
fun Modifier.auraTopFadeSource(state: HazeState?, noBar: Boolean = false): Modifier =
    (if (state == null) this else if (noBar) this.then(AuraTopFadeSourceNoBarElement) else this.then(AuraTopFadeSourceElement))
        .run { if (state == null) this else hazeSource(state) }

/**
 * BitChord's scroll edge at the top of the screen: what scrolls up under the status bar and the floating controls is
 * blurred, hardest along the top edge and easing out just below the controls — blur only, no tint, settling into
 * [pageColor] where there is nothing to sample. Sampled at a third of the resolution ([AuraFixedGlass.HAZE_INPUT_SCALE]).
 *
 * With the blur off (Liquid Glass off, Android < 12, Modo ligero, or [hazeState] null) BitChord's own stand-in: a fade
 * of [pageColor], solid at the top and eased (cubic) out to nothing 180 dp below the status bar.
 *
 * [topFadeAlpha] is read in the draw phase only; nothing is composed while it is 0, and nothing redraws while the page
 * is still.
 */
@OptIn(ExperimentalHazeApi::class, ExperimentalLayoutApi::class)
@Composable
fun AuraTopFadeBlur(
    hazeState: HazeState?,
    /** Read while drawing only (row 1065), so the ground's ease redraws the strip frame by frame and recomposes nothing. */
    pageColor: () -> Color,
    topFadeAlpha: () -> Float,
    modifier: Modifier = Modifier,
    /** Row 1064 (review): the artist and list pages of the new design on the phone; see [auraTopFadeGlassOn]. */
    phoneDetail: Boolean = false,
    /** Row 1151 (review): a tab with no frosted bar ([auraTabContentTop]): the strip covers the status bar and its [FadeRun] only. */
    noBar: Boolean = false,
) {
    val currentAlpha by rememberUpdatedState(topFadeAlpha)
    val visible by remember { derivedStateOf { currentAlpha() > 0f } }
    if (!visible) return
    if (auraTopFadeGlassOn(phoneDetail) && hazeState != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(if (noBar) auraTabContentTop() + FadeRun else auraTopBarHeight() + FadeRun)
                .graphicsLayer {
                    alpha = currentAlpha().coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(FootFade, blendMode = BlendMode.DstIn)
                }
                .hazeEffect(state = hazeState) {
                    backgroundColor = pageColor()
                    tints = emptyList()
                    blurRadius = BlurMax
                    noiseFactor = 0f
                    inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
                    progressive = HazeProgressive.verticalGradient(
                        easing = EaseInOut,
                        startIntensity = 1f,
                        endIntensity = 0f,
                    )
                },
        )
    } else {
        val inset = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(inset + if (noBar) FadeRun else ScrimHeight)
                .graphicsLayer { alpha = currentAlpha().coerceIn(0f, 1f) }
                .drawWithCache {
                    val color = pageColor()
                    val brush = Brush.verticalGradient(
                        colorStops = Array(SCRIM_STOPS) { i ->
                            val t = i / (SCRIM_STOPS - 1f)
                            t to color.copy(alpha = EaseInCubic.transform(1f - t))
                        },
                    )
                    onDrawBehind { drawRect(brush) }
                },
        )
    }
}

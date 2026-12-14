package iad1tya.echo.music.ui.newui

import android.view.View
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onPlaced
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.first
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.stats.WrappedHub
import iad1tya.echo.music.ui.screens.playlist.rememberSongPreviewController
import iad1tya.echo.music.ui.theme.AuraInterDisplay
import iad1tya.echo.music.ui.theme.AuraInterText
import iad1tya.echo.music.ui.theme.contrastRatio
import iad1tya.echo.music.ui.tv.TvTopBarHeight
import iad1tya.echo.music.ui.tv.tvBleedUnderTopBar
import iad1tya.echo.music.ui.utils.isWideLayoutWindow
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberReducedMotion
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * # «Tu año en Aura» — the stories (owner 2026-12-03)
 *
 * The cards of [WrappedBuilder] full screen, over the hub: swipe, or tap the right two thirds to advance and the left
 * third to go back; on a TV the D-pad's left / right (and OK) do the same. A segment per card on top, then the mute, share
 * and close buttons. Every card carries real artwork (the #1 artist's photo, the covers, the discovered artist) and moves
 * in when it settles; on a wide window the story keeps a column of its own in the middle and the artwork fills the sides.
 *
 * LOOK (owner 2026-12-05: «está muy básico, no lo siento pro, inspírate de Spotify»). Each card takes its colours from its
 * own artwork, its figure is written large, the cards that are not a list are centred, and the song that is sounding is
 * named under the card. On a phone the card's segment fills while the card is read and the next one comes by itself;
 * a finger resting on the card holds it.
 *
 * REDESIGN (owner 2026-12-06: «siento que en el apartado en tu año en aura es muy repetitivo y aburrido y simple en general
 * para todos los dispositivos»; registry row 964). No two cards share a template: a collage of covers with the year, how
 * the period began, the minutes with their numbers and a bar per month (and the period before, when it had a summary), a
 * week of bars, a clock of the day, a podium, a ring for the #1's share, a countdown with bars, an album collage, a bar of
 * genres, a calendar sheet with what played, a calendar with the streak lit, a grid of discovered artists, where the music
 * came from, an emblem with the numbers behind the personality, and a poster to share. On a window wider than tall and wide
 * enough (a TV, a tablet, a phone on its side) a card's picture sits beside its words. The charts: `AuraWrappedCharts.kt`.
 *
 * STYLE B, «Tipografía gigante» (owner 2026-12-12: «lo veo básico, inspírate de Spotify»; registry row 1104). Each card is
 * one flat strong colour of a fixed palette ([AURA_WRAPPED_SWATCHES], in turn), its ink black or white by contrast; the
 * figure, the #1's name and the titles in heavy type as wide as the card, a tracked caps label over them, the card's word
 * repeated in outline behind it, tables with thick rules and big rank numbers, the #1 in a «Nº 1» block with its picture
 * tilted on a hard shadow. All static: the same one-shot entrance as before, nothing per frame.
 *
 * SOUND. Under each card the songs of that card's #1 play, one after another ([previewQueues], chosen by `WrappedHub`),
 * through the separate preview player of «Añadir música» ([rememberSongPreviewController]): opening the stories pauses what was
 * playing, the mute button silences the preview without handing the music back, and closing the stories (or leaving the
 * screen) releases the preview player and resumes the user's music. Leaving the app (ON_STOP) stops the preview and hands
 * the music back as closing does; back in the app the stories stay muted until the user unmutes.
 *
 * BATTERY. Animations are short tweens started when a card settles (none with reduced motion); nothing loops, the
 * backdrops are static images under a fixed gradient (no blur). The card's clock is ONE finite linear animation per
 * settled card, read only where its 3 dp segment is drawn; it does not exist with reduced motion or a remote, and it
 * stands still under a finger and while the app is not in front.
 *
 * [fitToRoom] (the TV, registry row 963): a remote cannot scroll a card, so the artwork takes the short window's size
 * and a card still taller than its room is drawn smaller, whole, instead of cut. The phone keeps the scroll.
 * [underTvTopBar] (the TV, row 963): the ground and the sides' artwork run up under the TV's top bar, as its pages' do.
 * [fullWindow] (phone, tablet, foldable; row 1225): the stories own the whole window, edge to edge, and keep their words and
 * buttons off the system bars; every touch stays with them and the bars' icons follow the card in front.
 * [mutedState] and [onSettled] (row 1225, review 2): the page that keeps the stories keeps their mute and the card at rest in
 * its own saved state, so leaving the page and coming back opens them where they were, still muted.
 */
@Composable
internal fun AuraWrappedStories(
    period: WrappedBuilder.Period,
    cards: List<WrappedBuilder.Card>,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    previewQueues: List<List<String>>,
    startIndex: Int,
    onClose: () -> Unit,
    mutedState: MutableState<Boolean>? = null,
    onSettled: (Int) -> Unit = {},
    fullWindow: Boolean = false,
    underTvTopBar: Boolean = false,
    fitToRoom: Boolean = false,
) {
    val pagerState = rememberPagerState(initialPage = startIndex.coerceIn(0, cards.size - 1)) { cards.size }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val reducedMotion = rememberReducedMotion()
    val isTvOrCar = rememberIsTvOrCar()

    fun close() {
        ActionLog.tap(ActionId.WRAPPED_STORY_CLOSE)
        onClose()
    }
    BackHandler(onBack = ::close)

    fun go(delta: Int) {
        val target = (pagerState.currentPage + delta).coerceIn(0, cards.size - 1)
        if (target == pagerState.currentPage) return
        scope.launch {
            if (reducedMotion) pagerState.scrollToPage(target) else pagerState.animateScrollToPage(target)
        }
    }

    // ── Preview sound ────────────────────────────────────────────────────────────────────────────────────────────────
    val preview = rememberSongPreviewController()
    val hasPreview = remember(previewQueues) { previewQueues.any { it.isNotEmpty() } }
    val ownMuted = rememberSaveable { mutableStateOf(false) }
    var muted by (mutedState ?: ownMuted)
    var requested by remember { mutableStateOf<String?>(null) }
    // The app is not in front (ON_PAUSE … ON_RESUME: off screen, or under the share sheet): the card's clock stands still.
    var away by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    // Done in the callback itself, not through a state read by an effect, so it happens as the app leaves.
    DisposableEffect(lifecycleOwner, preview) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                requested = null
                muted = true
                preview.stop()
            }
            if (event == Lifecycle.Event.ON_PAUSE) away = true else if (event == Lifecycle.Event.ON_RESUME) away = false
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // The preview player clears its id when the last song of a card's list ends or none of them can be played (it then
    // resumes the main player itself and says so): the stories show that as muted instead of trying the next card's songs
    // again (no retry loop offline). One song that fails only gives way to the next of the list.
    LaunchedEffect(preview) {
        snapshotFlow { preview.currentPreviewId }.collect { current ->
            if (current == null && requested != null) {
                requested = null
                muted = true
            }
        }
    }
    // On the phone the stories cover the mini player (row 1225), but the user's own music can still start again from outside
    // them (the notification, the lock screen, a headset): when it does (paused → playing), the stories give way: the preview
    // stops, the stories turn muted and nothing pauses that music again until the user unmutes.
    val playerConnection = LocalPlayerConnection.current
    LaunchedEffect(playerConnection, preview) {
        val playing = playerConnection?.isPlaying ?: return@LaunchedEffect
        var was = playing.value
        playing.collect { now ->
            if (now && !was) {
                requested = null
                muted = true
                preview.yieldToMain()
            }
            was = now
        }
    }
    val settledPage = pagerState.settledPage
    val currentOnSettled by rememberUpdatedState(onSettled)
    LaunchedEffect(settledPage) { currentOnSettled(settledPage) }
    LaunchedEffect(settledPage, muted) {
        val ids = previewQueues.getOrNull(settledPage).orEmpty()
        if (muted) {
            requested = null
            preview.silence()
        } else if (ids.isNotEmpty()) {
            requested = ids.first()
            preview.playList(ids)
        }
    }

    // ── The card's clock ─────────────────────────────────────────────────────────────────────────────────────────────
    // With reduced motion, or with a remote (nothing to hold a card with), there is none: static segments, cards by hand.
    val timed = !reducedMotion && !isTvOrCar
    val clock = remember { Animatable(0f) }
    var clockPage by remember { mutableIntStateOf(-1) }
    var held by remember { mutableStateOf(false) }
    var clockDone by remember { mutableStateOf(false) }
    // Row 1225 (review): while Share reads the story back, the card does not turn by itself under it.
    var shooting by remember { mutableStateOf(false) }
    val turning = timed && pagerState.isScrollInProgress
    LaunchedEffect(timed, settledPage, held, away, turning, shooting) {
        if (!timed) return@LaunchedEffect
        if (clockPage != settledPage) {
            clockPage = settledPage
            clock.snapTo(0f)
            clockDone = false
        }
        if (held || away || turning || shooting) return@LaunchedEffect
        val left = ((1f - clock.value) * AURA_WRAPPED_STORY_MILLIS).toInt()
        if (left <= 0) {
            clockDone = true
            return@LaunchedEffect
        }
        // Compose runs an animation at the system's «Animator duration scale»: undone here, so a card lasts the same at any.
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor?.takeIf { it > 0f } ?: 1f
        clock.animateTo(1f, tween(durationMillis = (left / scale).toInt(), easing = LinearEasing))
        // The last card stays: the summary is the one the user shares.
        if (settledPage < cards.size - 1) go(1) else clockDone = true
    }
    // The cards turn by themselves, so the screen must not sleep on them: kept on while a card's clock has time left, and
    // let go once the last one is full.
    val awake = timed && !away && !clockDone

    // The D-pad lands here, so left / right turn the cards from the first press. Once, at entry.
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Row 1225: Share sends the story as it is drawn (each page's card and what is behind it, AuraWrappedShot.kt), read back
    // only when it is tapped, at the size of the stories' column. Review: the page at rest, never one half way through a
    // swipe or a turn (currentPage flips half way, and the page then sits off its place: a shifted, cut picture); the clock
    // waits meanwhile, and every entrance is drawn at its end.
    val shots = remember { HashMap<Int, AuraWrappedPageShot>() }
    val frame = remember { AuraWrappedFrame() }
    val shoot: suspend () -> Bitmap? = remember(frame) {
        suspend {
            shooting = true
            try {
                snapshotFlow { pagerState.isScrollInProgress }.first { !it }
                // Review 2: the card is read back as it ends, never half way through its entrance (LocalAuraWrappedFinished).
                auraWrappedAfterDraw()
                shots[pagerState.settledPage]?.let { auraWrappedShot(it, frame.at) }
            } finally {
                shooting = false
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (underTvTopBar) {
                    Modifier.drawBehind {
                        val bar = TvTopBarHeight.toPx()
                        drawRect(color = AuraPalette.Ground, topLeft = Offset(0f, -bar), size = Size(size.width, bar))
                    }
                } else {
                    Modifier
                },
            )
            // Row 1225 (review): [fullWindow] puts the stories in the activity's own window, over the app's pages, the mini
            // player and the bars: a touch where they have no button stays with them, never with what is under them. It
            // only watches (nothing consumed): the cards, the swipe and the buttons keep their gestures.
            .then(if (fullWindow) Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } } else Modifier)
            .background(AuraPalette.Ground),
    ) {
        // A view of the stories' own holds the screen on, never the window's flag: the lyrics, Modo Ambiente and the player's
        // own switch share that one and would lose their hold with it. Only where the cards have a clock: never on a TV.
        if (timed) AndroidView(factory = { View(it) }, update = { it.keepScreenOn = awake }, modifier = Modifier.size(0.dp))
        // The wide shell's own rule: never a phone on its side, which keeps the whole width and a smaller artwork instead.
        val window = auraWindowInfo()
        val wide = isWideLayoutWindow(window.widthDp, window.heightDp) && maxWidth >= AURA_MEDIUM_MIN_WIDTH_DP.dp
        val storyWidth = if (wide) min(maxWidth, AURA_WRAPPED_STORY_MAX_WIDTH) else maxWidth
        val artMax = if (isAuraCompactHeight(window.heightDp)) min(220.dp, maxHeight * 0.3f) else 220.dp
        // The TV: the room under its bar is a short window whatever the screen says.
        val artCap = if (fitToRoom) min(artMax, maxHeight * 0.3f) else artMax
        // Row 964: a window wider than tall and wide enough (a TV, a tablet, a phone on its side) puts each card's picture
        // beside its words.
        val twoColumns = storyWidth >= AURA_WRAPPED_TWO_COLUMNS_MIN && maxHeight < storyWidth
        if (wide) {
            // The sides of a wide window: the settled card's artwork, dimmer than the card itself. Static.
            AuraWrappedBackdrop(
                url = auraWrappedArt(cards[settledPage], summary, photos)?.url,
                alpha = 0.22f,
                modifier = if (underTvTopBar) Modifier.tvBleedUnderTopBar() else Modifier,
            )
        }
        // Style B: the bar above and the song below sit on the colour of the card in front, eased once when it changes.
        val front = auraWrappedSwatch(pagerState.currentPage)
        val chromeFade = if (reducedMotion) snap<Color>() else tween<Color>(durationMillis = 300)
        val chromeGround by animateColorAsState(front.ground, chromeFade, label = "wrappedGround")
        val chromeInk by animateColorAsState(front.ink, chromeFade, label = "wrappedInk")
        // Row 1225 (review): edge to edge, the system bars' icons sit on the card in front: dark on its light colours, light
        // on the others. A column narrower than the window keeps the app's light icons (its sides, under the bars' ends, are
        // the dark ground).
        if (fullWindow) AuraWrappedBarIcons(dark = storyWidth >= maxWidth && auraWrappedDarkBarIcons(front))
        Column(
            modifier = Modifier
                .width(storyWidth)
                .fillMaxHeight()
                .align(Alignment.TopCenter)
                .drawBehind {
                    // Fresh review (row 963): on a TV the card's colour runs up under its top bar too, no cut.
                    val bar = if (underTvTopBar) TvTopBarHeight.toPx() else 0f
                    drawRect(chromeGround, topLeft = Offset(0f, -bar), size = Size(size.width, size.height + bar))
                }
                .onPlaced { frame.at = it }
                // Row 1225 (owner 2026-12-14: «la interfaz no se ve en pantalla completa»): over the whole window
                // ([fullWindow]: phone, tablet, foldable) the card's colour runs to the screen's edges, under the system
                // bars, and only the buttons, the card and the song line keep off those bars and the camera cut-out.
                .then(if (fullWindow) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
        ) {
            val progress = stringResource(R.string.wrapped_progress, pagerState.currentPage + 1, cards.size)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = progress },
                ) {
                    cards.indices.forEach { index ->
                        Box(
                            Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(CircleShape)
                                // The clock is read here and nowhere else: a running card redraws its segment only.
                                .drawBehind {
                                    drawRect(chromeInk.copy(alpha = 0.25f))
                                    val filled = when {
                                        !timed -> if (index <= pagerState.currentPage) 1f else 0f
                                        index < clockPage -> 1f
                                        index == clockPage -> clock.value
                                        else -> 0f
                                    }
                                    val w = size.width * filled
                                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                                    drawRect(chromeInk, topLeft = Offset(x, 0f), size = Size(w, size.height))
                                },
                        )
                    }
                }
                if (hasPreview) {
                    AuraIconButton(
                        icon = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        contentDescription = stringResource(if (muted) R.string.wrapped_story_unmute else R.string.wrapped_story_mute),
                        onClick = {
                            ActionLog.tap(ActionId.WRAPPED_MUTE)
                            muted = !muted
                        },
                        tint = chromeInk,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
                AuraWrappedShareButton(
                    spec = auraWrappedShareSpec(cards[pagerState.currentPage], period, summary, photos),
                    pill = false,
                    tint = chromeInk,
                    shot = shoot,
                )
                AuraIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    onClick = ::close,
                    size = 22.dp,
                    tint = chromeInk,
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
            }

            val nextLabel = stringResource(R.string.wrapped_next)
            // The cards take the remote's ← / → only while the focus is on them: on Mute / Share / Close (above, outside
            // this box) left / right move between those buttons, and down comes back here.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionRight -> {
                                ActionLog.tap(ActionId.WRAPPED_NEXT)
                                go(1)
                                true
                            }
                            Key.DirectionLeft -> {
                                ActionLog.tap(ActionId.WRAPPED_PREVIOUS)
                                go(-1)
                                true
                            }
                            else -> false
                        }
                    }
                    // OK / Enter on the cards.
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                            ActionLog.tap(ActionId.WRAPPED_NEXT)
                            go(1)
                            true
                        } else {
                            false
                        }
                    }
                    .focusRequester(focus)
                    .focusable(),
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val settled = pagerState.settledPage == page
                    val appear by animateWrappedFloat(
                        targetValue = if (settled) 1f else 0f,
                        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420),
                        finished = shooting,
                    )
                    val card = cards[page]
                    // Style B: the card's flat colour, its ink and its highlight, from the fixed palette in turn.
                    val swatch = auraWrappedSwatch(page)
                    val backShot = rememberAuraWrappedLayer()
                    val cardShot = rememberAuraWrappedLayer()
                    DisposableEffect(page, backShot, cardShot) {
                        val shot = AuraWrappedPageShot(backShot, cardShot, swatch.ground.toArgb())
                        shots[page] = shot
                        onDispose { if (shots[page] === shot) shots.remove(page) }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(swatch.ground)
                            .pointerInput(cards.size, timed) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    // A finger resting on the card holds its clock; lifted after a long hold, it turns nothing
                                    // (without a clock it still turns the card, as it always did). The moves stay with the
                                    // pager, so a swipe made from that hold turns the card.
                                    held = true
                                    val up = try {
                                        val lifted = waitForUpOrCancellation()
                                        // A press another handler takes over (the card's own scroll, the pager's swipe)
                                        // still holds the clock while a finger is down.
                                        if (lifted == null) while (currentEvent.changes.any { it.pressed }) awaitPointerEvent()
                                        lifted
                                    } finally {
                                        held = false
                                    }
                                    if (up == null) return@awaitEachGesture
                                    up.consume()
                                    if (timed && up.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) {
                                        return@awaitEachGesture
                                    }
                                    val offset = up.position
                                    if (offset.x < size.width / 3f) {
                                        ActionLog.tap(ActionId.WRAPPED_PREVIOUS)
                                        go(-1)
                                    } else {
                                        ActionLog.tap(ActionId.WRAPPED_NEXT)
                                        go(1)
                                    }
                                }
                            }
                            .semantics { contentDescription = nextLabel },
                    ) {
                        // What is behind the card, as drawn: part of what Share sends (row 1225).
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onPlaced { backShot.at = it }
                                .auraWrappedRecord(backShot.layer),
                        ) {
                            AuraWrappedEcho(auraWrappedEchoWord(card, period, summary), swatch.ink)
                        }
                        CompositionLocalProvider(
                            LocalAuraWrappedSwatch provides swatch,
                            LocalAuraWrappedCardShot provides cardShot,
                            LocalAuraWrappedFinished provides shooting,
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onPlaced { cardShot.at = it }
                                    .graphicsLayer {
                                        alpha = 0.35f + 0.65f * appear
                                        translationY = (1f - appear) * 40.dp.toPx()
                                    },
                            ) {
                                // Centred while it fits; a card taller than the window (a short one) scrolls instead of being cut.
                                val viewport = maxHeight
                                Box(
                                    contentAlignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .heightIn(min = viewport)
                                        .then(if (fitToRoom) Modifier.auraWrappedFitRoom() else Modifier)
                                        // The card whole, as drawn: what Share sends (row 1225), even when it scrolls here.
                                        .onPlaced { cardShot.drawn = it }
                                        .auraWrappedRecord(cardShot.layer)
                                        .padding(horizontal = 28.dp, vertical = 24.dp),
                                ) {
                                    AuraWrappedStoryCard(
                                        card = card,
                                        period = period,
                                        summary = summary,
                                        photos = photos,
                                        settled = settled,
                                        reducedMotion = reducedMotion,
                                        artSize = min(storyWidth * 0.5f, artCap),
                                        // The height a card has inside its padding (24 dp above and below).
                                        room = (viewport - 48.dp).coerceAtLeast(0.dp),
                                        twoColumns = twoColumns,
                                        shot = shoot,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // The song that is sounding, named. Its room is kept while none is, so the card above does not jump; the id is
            // read inside it, so a new song redraws that line and not the stories.
            if (hasPreview) AuraWrappedSounding(chromeInk) { WrappedHub.songNamed(summary, preview.currentPreviewId.takeUnless { muted }) }
        }
    }
}

/**
 * Row 1225 (review): dark status- and navigation-bar icons while [dark] (the cards whose ink is dark: coral, yellow, lime,
 * pink, mint; [auraWrappedDarkBarIcons]), light ones otherwise; when the stories close, the app's own (light icons: MainActivity's
 * setSystemBarAppearance with its dark-only design). Set once per change of [dark], never per frame.
 */
@Composable
private fun AuraWrappedBarIcons(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, dark) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = dark
        controller.isAppearanceLightNavigationBars = dark
        onDispose {
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }
}

/** How long a card stays before the next one comes by itself (the stories of Spotify's recap: about ten seconds). */
private const val AURA_WRAPPED_STORY_MILLIS = 10_000

/**
 * A card taller than its room (the room = the minimum height it is given) drawn smaller, whole and centred in that room, so
 * there is nothing left to scroll; a card that fits is untouched. One measure per layout, a static layer scale: nothing per frame.
 */
private fun Modifier.auraWrappedFitRoom(): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val room = constraints.minHeight
    if (room <= 0 || placeable.height <= room) {
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val scale = room / placeable.height.toFloat()
        layout(placeable.width, room) {
            placeable.placeWithLayer(0, (room - placeable.height) / 2) {
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

/** The opening collage's year (style B: the heavy display cut). */
private val AuraWrappedHuge: TextStyle get() = AuraWrappedGiantStyle.copy(fontSize = 64.sp, lineHeight = 68.sp)

/**
 * The colours of [coverUrl]'s artwork — the extraction the rest of the app uses, cached per cover ([AuraBloomCache]) — or
 * null while it has none or they are not in yet. Asked once per cover, through the very request the story's artwork
 * makes (row 910: nothing else goes out); nothing is sampled or drawn per frame.
 */
@Composable
internal fun rememberAuraWrappedColors(coverUrl: String?): AuraBloomEntry? {
    val request = coverUrl?.takeIf { it.isNotBlank() }?.let(::auraWrappedShareArtRequest)
    val context = LocalContext.current
    LaunchedEffect(request) {
        if (request != null) AuraBloomCache.ensure(context, AuraCoverFocus.keyOf(request), request)
    }
    return AuraBloomCache.entry(request?.let { AuraCoverFocus.keyOf(it) })
}

/** The song that is sounding under the stories: its name and its artist on one line; empty, same height, when none is. */
@Composable
private fun AuraWrappedSounding(ink: Color, sounding: () -> ListeningStats.Entry?) {
    val song = sounding()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .padding(horizontal = 28.dp),
    ) {
        if (song != null) {
            Icon(
                painter = painterResource(R.drawable.music_note),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = listOfNotNull(song.name, song.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = AuraWrappedBodyStyle.copy(fontSize = 13.sp),
                color = ink,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/**
 * Widest a story gets on a tablet, an unfolded foldable or a TV, in the middle of the window. Wide enough for two columns
 * (row 964); a card on one column keeps its words and charts to [AURA_WRAPPED_COLUMN_MAX].
 */
internal val AURA_WRAPPED_STORY_MAX_WIDTH = 960.dp

/**
 * Style B (row 1104): a card's flat [ground], its [ink] — black or white, whichever reads better on it — and [pop], the
 * one highlight (the figure, the peak bar, the streak), picked to read on the ground too (3:1 or more).
 */
@Immutable
internal data class AuraWrappedSwatch(val ground: Color, val pop: Color) {
    val ink: Color = if (contrastRatio(Color.White, ground) >= contrastRatio(AURA_WRAPPED_BLACK, ground)) Color.White else AURA_WRAPPED_BLACK
}

private val AURA_WRAPPED_BLACK = Color(0xFF111111)

/** The cards' colours, one after another: violet, coral, yellow, lime, blue, pink, mint and black. */
private val AURA_WRAPPED_SWATCHES = listOf(
    AuraWrappedSwatch(Color(0xFF5B2CFF), Color(0xFFFFE14D)),
    AuraWrappedSwatch(Color(0xFFFF4D2E), Color.White),
    AuraWrappedSwatch(Color(0xFFFFD23F), Color(0xFF5B2CFF)),
    AuraWrappedSwatch(Color(0xFFC6F25A), Color(0xFF5B2CFF)),
    AuraWrappedSwatch(Color(0xFF2D46B9), Color(0xFFC6F25A)),
    AuraWrappedSwatch(Color(0xFFFF7AB6), Color(0xFF2D2DB9)),
    AuraWrappedSwatch(Color(0xFF2FE0C5), Color(0xFF5B2CFF)),
    AuraWrappedSwatch(Color(0xFF141414), Color(0xFFFFD23F)),
)

internal fun auraWrappedSwatch(page: Int): AuraWrappedSwatch = AURA_WRAPPED_SWATCHES[page.mod(AURA_WRAPPED_SWATCHES.size)]

/** The swatch of the card being drawn, for its texts and its charts. */
internal val LocalAuraWrappedSwatch = staticCompositionLocalOf { AURA_WRAPPED_SWATCHES.first() }

/** Row 1225 (review): the recorded drawing of the card being drawn, so the final card can leave its share pill out of it. */
internal val LocalAuraWrappedCardShot = staticCompositionLocalOf<AuraWrappedLayer?> { null }

/** Row 1225 (review 2): true while Share reads the story back: every entrance is drawn at its end ([animateWrappedFloat]). */
internal val LocalAuraWrappedFinished = staticCompositionLocalOf { false }

/**
 * Row 1225 (review 2): the system bars' icons go dark exactly on the cards whose ink is the dark one (coral, yellow, lime, pink
 * and mint: there the dark ink reads better than white, by the card's own contrast rule), light on the others.
 */
internal fun auraWrappedDarkBarIcons(swatch: AuraWrappedSwatch): Boolean = swatch.ink != Color.White

/** The giant heavy type of style B: figures with even digits, tight lines. */
private val AuraWrappedGiantStyle = TextStyle(
    fontFamily = AuraInterDisplay,
    fontWeight = FontWeight.W900,
    fontSize = 64.sp,
    lineHeight = 0.92.em,
    letterSpacing = (-0.04).em,
    fontFeatureSettings = "tnum",
    lineHeightStyle = LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.Both),
)

/** The tracked caps label over a card («ESCUCHASTE», «TUS ARTISTAS MÁS ESCUCHADOS»). */
private val AuraWrappedKickerStyle = TextStyle(
    fontFamily = AuraInterText,
    fontWeight = FontWeight.W800,
    fontSize = 13.sp,
    lineHeight = 17.sp,
    letterSpacing = 0.15.em,
)

/** The card's sentences. */
private val AuraWrappedBodyStyle = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W700, fontSize = 15.sp, lineHeight = 20.sp)

/** A table row's name. */
private val AuraWrappedRowStyle = TextStyle(fontFamily = AuraInterText, fontWeight = FontWeight.W800, fontSize = 16.sp, lineHeight = 20.sp)

/** A table's times and counts, as a printed poster writes them. */
private val AuraWrappedMonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.W700, fontSize = 12.sp, lineHeight = 16.sp)

/**
 * [text] in the giant type, on one line, as wide as its room: the size is measured once on [fitTo] (the final figure while a
 * count-up runs, so the size never jumps), and [tall] stretches it upwards as a poster does.
 */
@Composable
private fun AuraWrappedGiant(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fitTo: String = text,
    maxSize: TextUnit = 140.sp,
    tall: Float = 1f,
    align: TextAlign = TextAlign.Start,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        val size = remember(fitTo, room, maxSize) { auraWrappedFitSize(measurer, fitTo, room, maxSize) }
        Text(
            text = text,
            style = AuraWrappedGiantStyle.copy(fontSize = size),
            color = color,
            textAlign = align,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            softWrap = false,
            modifier = (if (tall != 1f) Modifier.auraWrappedTall(tall) else Modifier).fillMaxWidth(),
        )
    }
}

/**
 * The size [fitTo] fills [room] px at, in the giant type, at most [maxSize]. Measured, then measured again at that size and
 * corrected: on Android 14+ a large system font scales the sp non-linearly, so the 100 sp probe alone is not proportional
 * (fresh review). Called from a `remember`: once per text and width, never per frame.
 */
private fun auraWrappedFitSize(measurer: TextMeasurer, fitTo: String, room: Int, maxSize: TextUnit): TextUnit {
    if (room == Constraints.Infinity || room <= 0 || fitTo.isEmpty()) return maxSize
    fun width(size: Float) = measurer.measure(
        text = fitTo,
        style = AuraWrappedGiantStyle.copy(fontSize = size.sp),
        softWrap = false,
        maxLines = 1,
        overflow = TextOverflow.Clip,
    ).size.width
    // A hair under the room, so rounding never pushes the last letter past the edge.
    val target = room * 0.97f
    var size = 100f
    repeat(3) {
        val w = width(size)
        if (w <= 0) return maxSize
        if (w <= target && (size >= maxSize.value || w >= target * 0.98f)) return size.coerceAtMost(maxSize.value).sp
        size = (size * target / w).coerceAtMost(maxSize.value)
    }
    // Still over after three rounds (a very uneven scale): shrink by the last overshoot, never past the room.
    val last = width(size)
    return (if (last > target) size * target / last else size).coerceAtMost(maxSize.value).sp
}

/** Words in the giant type over up to [lines] lines, as large as they fit (a name, a title), never splitting a word. */
@Composable
private fun AuraWrappedGiantLines(text: String, color: Color, maxSize: TextUnit = 64.sp, lines: Int = 3, align: TextAlign = TextAlign.Start) {
    val upper = text.uppercase(Locale.getDefault())
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        // Fresh review: the autosize only shrinks on an overflow, and a word wider than the line is broken, not overflowed
        // («METALL / ICA»): the ceiling is the size the longest word fits one line at.
        val ceiling = remember(upper, room, maxSize) {
            val longest = upper.split(' ').maxByOrNull { it.length }.orEmpty()
            auraWrappedFitSize(measurer, longest, room, maxSize)
        }
        Text(
            text = upper,
            style = AuraWrappedGiantStyle.copy(fontSize = ceiling),
            color = color,
            textAlign = align,
            maxLines = lines,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(
                minFontSize = if (ceiling.value < 22f) ceiling else 22.sp,
                maxFontSize = ceiling,
                stepSize = 2.sp,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Drawn [factor] times taller, from its top, and laid out at that height: the poster's stretched figure. */
private fun Modifier.auraWrappedTall(factor: Float): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height * factor).roundToInt()) {
        placeable.placeWithLayer(0, 0) {
            scaleY = factor
            transformOrigin = TransformOrigin(0f, 0f)
        }
    }
}

/** A thick rule of [ink] under the row (and over it with [top]): the tables of style B. */
private fun Modifier.auraWrappedRuled(ink: Color, top: Boolean = false): Modifier = this.drawBehind {
    val width = 2.dp.toPx()
    drawRect(ink, topLeft = Offset(0f, size.height - width), size = Size(size.width, width))
    if (top) drawRect(ink, size = Size(size.width, width))
}

/**
 * The card's word repeated in outline behind it, in slanted lines, faint: static text, drawn once, clipped to the card.
 */
@Composable
private fun AuraWrappedEcho(word: String, ink: Color) {
    if (word.isBlank()) return
    val line = remember(word) { List(4) { word }.joinToString(" · ") }
    val outline = with(LocalDensity.current) { Stroke(width = 1.5.dp.toPx()) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            // Fresh review: decoration — TalkBack must not read the repeated word before the story.
            .clearAndSetSemantics {},
    ) {
        // Taller than the card (centred on it), so the slant leaves no corner bare.
        val span = maxHeight + 240.dp
        Column(
            verticalArrangement = Arrangement.spacedBy(46.dp),
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(span)
                .graphicsLayer { rotationZ = -10f },
        ) {
            repeat((span / 110.dp).toInt()) {
                Text(
                    text = line,
                    style = AuraWrappedGiantStyle.copy(fontSize = 64.sp, lineHeight = 64.sp, drawStyle = outline),
                    color = ink.copy(alpha = 0.26f),
                    maxLines = 1,
                    overflow = TextOverflow.Visible,
                    softWrap = false,
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .offset(x = (-60).dp),
                )
            }
        }
    }
}

/** The word a card repeats behind it: its figure's word, its #1, or its title. */
@Composable
private fun auraWrappedEchoWord(card: WrappedBuilder.Card, period: WrappedBuilder.Period, summary: ListeningStats.Summary): String {
    val locale = Locale.getDefault()
    val word = when (card) {
        WrappedBuilder.Card.Intro, is WrappedBuilder.Card.Final -> auraWrappedPeriodLabel(period)
        is WrappedBuilder.Card.TopArtists -> card.entries.firstOrNull()?.name
        is WrappedBuilder.Card.TopSongs -> card.entries.firstOrNull()?.name
        is WrappedBuilder.Card.TopAlbums -> card.entries.firstOrNull()?.name
        is WrappedBuilder.Card.TopGenres -> card.entries.firstOrNull()?.name
        is WrappedBuilder.Card.ArtistShare -> card.artist.name
        is WrappedBuilder.Card.NewArtists -> card.first.name
        is WrappedBuilder.Card.Sound, is WrappedBuilder.Card.TopDay, is WrappedBuilder.Card.FirstSong -> auraWrappedTexts(card, period)?.label
        else -> auraWrappedTexts(card, period)?.let { texts ->
            // «9778 minutos» → «minutos»; a headline with no figure, or nothing after it («22:00»), whole.
            StatsFormat.figure(texts.headline)?.second?.takeIf { it.isNotBlank() } ?: texts.headline
        }
    }
    return word.orEmpty().uppercase(locale)
}

/** The «Nº 1» block: the card's ground on its ink. */
@Composable
private fun AuraWrappedNumberOne() {
    val swatch = LocalAuraWrappedSwatch.current
    Text(
        text = stringResource(R.string.wrapped_number_one),
        style = AuraWrappedGiantStyle.copy(fontSize = 30.sp, lineHeight = 34.sp),
        color = swatch.ground,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        modifier = Modifier
            .background(swatch.ink)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** [content] tilted by [degrees] on a hard shadow of the card's ink, framed in ink: the covers of style B. */
@Composable
private fun AuraWrappedTilted(degrees: Float, size: Dp, content: @Composable (Dp) -> Unit) {
    val ink = LocalAuraWrappedSwatch.current.ink
    val frame = 5.dp
    Box(
        Modifier
            .size(size + 10.dp)
            .graphicsLayer { rotationZ = degrees },
    ) {
        Box(
            Modifier
                .offset(10.dp, 10.dp)
                .size(size)
                .background(ink),
        )
        Box(
            Modifier
                .size(size)
                .background(ink)
                .padding(frame),
        ) { content(size - frame * 2) }
    }
}

/** A card's main artwork: its URL, a seed for the placeholder, and whether it is an artist (round). */
internal data class AuraWrappedArt(val url: String?, val seed: String, val circle: Boolean) {
    /** The URL [AuraCover] draws for it (with [seed]): [url], or the song's own ytimg cover when it has none. */
    val coverUrl: String? get() = youtubeCoverOrFallback(seed, url)
}

/** The artwork a card shows (and shares): the #1 of its list, the discovered artist, or the year's #1 artist / song. */
internal fun auraWrappedArt(
    card: WrappedBuilder.Card,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
): AuraWrappedArt? {
    fun artist(entry: ListeningStats.Entry?) = entry?.let { AuraWrappedArt(photos[it.id], it.id, circle = true) }
    fun cover(entry: ListeningStats.Entry?) = entry?.let { AuraWrappedArt(it.thumbnailUrl, it.id, circle = false) }
    val topArtist = summary.topArtists.firstOrNull()
    val topSong = summary.topSongs.firstOrNull()
    return when (card) {
        WrappedBuilder.Card.Intro, is WrappedBuilder.Card.PersonalityLine, is WrappedBuilder.Card.Final,
        is WrappedBuilder.Card.TopGenres, is WrappedBuilder.Card.LongestStreak -> artist(topArtist) ?: cover(topSong)
        is WrappedBuilder.Card.TopArtists -> artist(card.entries.firstOrNull())
        is WrappedBuilder.Card.TopSongs -> cover(card.entries.firstOrNull())
        is WrappedBuilder.Card.TopAlbums -> cover(card.entries.firstOrNull())
        is WrappedBuilder.Card.NewArtists -> artist(card.first)
        is WrappedBuilder.Card.ArtistShare -> artist(card.artist)
        is WrappedBuilder.Card.MostRepeated -> cover(card.song)
        is WrappedBuilder.Card.FirstSong -> cover(card.song)
        is WrappedBuilder.Card.Minutes, is WrappedBuilder.Card.TopDay,
        is WrappedBuilder.Card.TopWeekday, is WrappedBuilder.Card.TopHour, is WrappedBuilder.Card.Sound -> cover(topSong)
    }
}

/**
 * A static full-bleed artwork under a fixed gradient: the card reads on any cover, and nothing is drawn per frame. [tint]
 * comes down from one top corner and [glow] (the artwork's second colour; transparent = none) from the other.
 */
@Composable
private fun AuraWrappedBackdrop(
    url: String?,
    alpha: Float,
    tint: Color = AuraPalette.Violet,
    glow: Color = Color.Transparent,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        if (url != null) {
            AuraStableCoverImage(
                url = url,
                contentScale = ContentScale.Crop,
                decodeTo = 512,
                seed = url,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { this.alpha = alpha },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.40f), Color.Transparent)))
                .background(
                    Brush.linearGradient(
                        colors = listOf(glow.copy(alpha = glow.alpha * 0.30f), Color.Transparent),
                        start = Offset(Float.POSITIVE_INFINITY, 0f),
                        end = Offset(0f, Float.POSITIVE_INFINITY),
                    ),
                )
                .background(
                    Brush.verticalGradient(
                        listOf(AuraPalette.Ground.copy(alpha = 0.25f), AuraPalette.Ground.copy(alpha = 0.70f), AuraPalette.Ground),
                    ),
                ),
        )
    }
}

/**
 * Row 1225 (review 2): a card's entrance value (its fade, slide, growth, count), [targetValue] reached with [animationSpec] —
 * or at once while [finished]: Share reads the card back as it ends, never half way through (up to ≈1.4 s after it settles,
 * the words were still faded and lower, the numbers still counting). Starts at its first target, as animateFloatAsState did;
 * one finite animation per change, nothing while it is at its target.
 */
@Composable
private fun animateWrappedFloat(
    targetValue: Float,
    animationSpec: AnimationSpec<Float>,
    finished: Boolean = LocalAuraWrappedFinished.current,
): State<Float> {
    val value = remember { Animatable(targetValue) }
    LaunchedEffect(targetValue, finished) {
        if (finished) {
            value.snapTo(targetValue)
        } else if (value.value != targetValue) {
            value.animateTo(targetValue, animationSpec)
        }
    }
    return value.asState()
}

/** Fades and slides [content] in when its card settles, [order] steps after the first. Finite; snaps with reduced motion. */
@Composable
private fun AuraWrappedIn(order: Int, settled: Boolean, reducedMotion: Boolean, content: @Composable () -> Unit) {
    val shown by animateWrappedFloat(
        targetValue = if (settled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 380, delayMillis = 90 * order),
    )
    Box(
        Modifier.graphicsLayer {
            alpha = shown
            translationY = (1f - shown) * 24.dp.toPx()
        },
    ) { content() }
}

/** The card's big artwork, growing into place when the card settles ([shape]: style B frames it square). */
@Composable
private fun AuraWrappedHeroArt(art: AuraWrappedArt, size: Dp, settled: Boolean, reducedMotion: Boolean, shape: Shape? = null) {
    val grown by animateWrappedFloat(
        targetValue = if (settled) 1f else 0.82f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 600),
    )
    AuraCover(
        thumbnailUrl = art.url,
        size = size,
        seed = art.seed,
        shape = shape ?: if (art.circle) CircleShape else AuraShapes.Artwork,
        decodeTo = 512,
        modifier = Modifier.graphicsLayer {
            scaleX = grown
            scaleY = grown
        },
    )
}

/** The texts of a card that is not a list: what the story shows and the shared image repeats. */
private data class AuraWrappedTexts(
    val label: String,
    val headline: String,
    val details: List<String>,
    /** The headline opens with a figure, which the story writes large ([AuraWrappedFigure]). */
    val figure: Boolean = false,
)

@Composable
private fun auraWrappedTexts(card: WrappedBuilder.Card, period: WrappedBuilder.Period): AuraWrappedTexts? = when (card) {
    WrappedBuilder.Card.Intro -> AuraWrappedTexts(
        auraWrappedPeriodTitle(period),
        auraWrappedPeriodLabel(period),
        listOf(stringResource(R.string.wrapped_intro_hint)),
    )
    is WrappedBuilder.Card.Minutes -> AuraWrappedTexts(
        stringResource(R.string.wrapped_minutes_title),
        pluralStringResource(R.plurals.wrapped_minutes, card.minutes.toInt(), card.minutes.toInt()),
        listOf(stringResource(R.string.wrapped_minutes_detail, card.plays, card.listeningDays, card.songs, card.artists)),
    )
    is WrappedBuilder.Card.TopDay -> {
        val locale = Locale.getDefault()
        val day = remember(card.day.day, locale) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(card.day.day)
        }
        AuraWrappedTexts(
            stringResource(R.string.wrapped_top_day_title),
            day,
            listOf(stringResource(R.string.wrapped_top_day_detail, StatsFormat.hoursMinutes(card.day.playTimeMs))),
        )
    }
    is WrappedBuilder.Card.LongestStreak -> {
        val locale = Locale.getDefault()
        val span = remember(card.streak, locale) {
            val f = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            "${f.format(card.streak.first)} – ${f.format(card.streak.last)}"
        }
        AuraWrappedTexts(
            stringResource(R.string.wrapped_streak_title),
            pluralStringResource(R.plurals.wrapped_streak_days, card.streak.days, card.streak.days),
            listOf(span),
            figure = true,
        )
    }
    is WrappedBuilder.Card.NewArtists -> AuraWrappedTexts(
        stringResource(R.string.wrapped_new_artists_title),
        card.count.toString(),
        // The count is the headline: the line under it names the most listened, without writing the count twice.
        listOf(stringResource(R.string.wrapped_new_artists_most, card.first.name)),
        figure = true,
    )
    is WrappedBuilder.Card.FirstSong -> {
        val locale = Locale.getDefault()
        val date = remember(card.at, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(card.at) }
        val time = remember(card.at, locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(card.at) }
        AuraWrappedTexts(
            stringResource(if (period.kind == WrappedBuilder.Kind.YEAR) R.string.wrapped_first_song_title_year else R.string.wrapped_first_song_title_month),
            date,
            listOf(
                stringResource(R.string.wrapped_first_song_at, time),
                listOfNotNull(card.song.name, card.song.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
            ),
        )
    }
    is WrappedBuilder.Card.Sound -> {
        val parts = auraWrappedSoundParts(card)
        AuraWrappedTexts(
            stringResource(R.string.wrapped_sound_title),
            parts.firstOrNull()?.let { stringResource(R.string.wrapped_sound_line, stringResource(it.first), it.second) }.orEmpty(),
            parts.drop(1).map { stringResource(R.string.wrapped_sound_line, stringResource(it.first), it.second) },
        )
    }
    is WrappedBuilder.Card.TopWeekday -> {
        val locale = Locale.getDefault()
        val day = remember(card.day, locale) {
            card.day.getDisplayName(java.time.format.TextStyle.FULL, locale).replaceFirstChar { it.titlecase(locale) }
        }
        AuraWrappedTexts(
            stringResource(R.string.wrapped_weekday_title),
            day,
            listOf(stringResource(R.string.wrapped_weekday_detail, StatsFormat.hoursMinutes(card.playTimeMs))),
        )
    }
    is WrappedBuilder.Card.TopHour -> {
        val locale = Locale.getDefault()
        val hour = remember(card.hour, locale) {
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(LocalTime.of(card.hour, 0))
        }
        AuraWrappedTexts(
            stringResource(R.string.wrapped_hour_title),
            hour,
            listOf(stringResource(R.string.wrapped_hour_detail, StatsFormat.hoursMinutes(card.playTimeMs))),
            figure = true,
        )
    }
    is WrappedBuilder.Card.ArtistShare -> AuraWrappedTexts(
        stringResource(R.string.wrapped_artist_share_title),
        stringResource(R.string.wrapped_artist_share_percent, card.percent),
        listOf(stringResource(R.string.wrapped_artist_share_detail, card.artist.name, card.percent)),
        figure = true,
    )
    is WrappedBuilder.Card.MostRepeated -> AuraWrappedTexts(
        stringResource(R.string.wrapped_repeat_title),
        pluralStringResource(R.plurals.wrapped_repeat_times, card.song.plays, card.song.plays),
        listOfNotNull(card.song.name, card.song.subtitle?.takeIf { it.isNotBlank() }),
        figure = true,
    )
    is WrappedBuilder.Card.PersonalityLine -> AuraWrappedTexts(
        stringResource(R.string.wrapped_personality_title),
        stringResource(auraPersonalityName(card.personality)),
        listOf(stringResource(auraPersonalityDescription(card.personality))),
    )
    else -> null
}

/** Title and rows of a top-list card. */
@Composable
private fun auraWrappedListTitle(card: WrappedBuilder.Card): Pair<String, List<ListeningStats.Entry>>? = when (card) {
    is WrappedBuilder.Card.TopArtists -> stringResource(R.string.wrapped_top_artists) to card.entries
    is WrappedBuilder.Card.TopSongs -> stringResource(R.string.wrapped_top_songs) to card.entries
    is WrappedBuilder.Card.TopAlbums -> stringResource(R.string.wrapped_top_albums) to card.entries
    is WrappedBuilder.Card.TopGenres -> stringResource(R.string.wrapped_top_genres) to card.entries
    else -> null
}

/** What «Compartir esta tarjeta» draws for [card]: the same texts as the story, with its artwork. */
@Composable
internal fun auraWrappedShareSpec(
    card: WrappedBuilder.Card,
    period: WrappedBuilder.Period,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
): AuraWrappedShareSpec {
    val art = auraWrappedArt(card, summary, photos)
    val subtitle = auraWrappedPeriodLabel(period)
    if (card is WrappedBuilder.Card.Final) {
        return AuraWrappedShareSpec(auraWrappedPeriodTitle(period), subtitle, auraWrappedFinalLines(card), art?.coverUrl, art?.circle == true)
    }
    val list = auraWrappedListTitle(card)
    if (list != null) {
        val lines = list.second.mapIndexed { i, e -> "${i + 1}. ${e.name} · ${StatsFormat.hoursMinutes(e.playTimeMs)}" }
        // A genre's picture is the cover of its most listened song (the story draws its mosaic).
        val listArt = if (card is WrappedBuilder.Card.TopGenres) {
            summary.topGenres.firstOrNull()?.let { summary.genreCovers[it.key]?.firstOrNull() }?.let { AuraWrappedArt(it, it, circle = false) }
        } else {
            art
        }
        return AuraWrappedShareSpec(list.first, subtitle, lines, listArt?.coverUrl, listArt?.circle == true)
    }
    val texts = auraWrappedTexts(card, period)
    return AuraWrappedShareSpec(
        title = texts?.label ?: auraWrappedPeriodTitle(period),
        subtitle = subtitle,
        lines = listOfNotNull(texts?.headline) + texts?.details.orEmpty(),
        artUrl = art?.coverUrl,
        artCircle = art?.circle == true,
    )
}

@Composable
private fun AuraWrappedStoryCard(
    card: WrappedBuilder.Card,
    period: WrappedBuilder.Period,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    settled: Boolean,
    reducedMotion: Boolean,
    artSize: Dp,
    room: Dp,
    twoColumns: Boolean,
    shot: suspend () -> Bitmap?,
) {
    // Owner 2026-12-06 (row 964: «muy repetitivo y aburrido y simple»): every card has a picture of its own — a collage,
    // a chart, a clock, a podium, a calendar — beside its words on a wide window. The charts grow once, after the words,
    // when the card settles (finite, none with reduced motion), read only where they are drawn.
    val grown by animateWrappedFloat(
        targetValue = if (settled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 900, delayMillis = 240),
    )
    val progress = { grown }
    // Style B (row 1104): every card reads from its left edge, in its swatch's ink, the highlight in its pop colour.
    val align = TextAlign.Start
    val swatch = LocalAuraWrappedSwatch.current
    val ink = swatch.ink
    val accent = swatch.pop
    val locale = Locale.getDefault()
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.Start,
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .widthIn(max = if (twoColumns) Dp.Unspecified else AURA_WRAPPED_COLUMN_MAX),
    ) {
        when (card) {
            WrappedBuilder.Card.Intro -> {
                val songs = summary.topSongs.take(9)
                if (songs.size >= 4) {
                    AuraWrappedSplit(
                        twoColumns,
                        visual = { AuraWrappedCollage(songs, period, room, settled, reducedMotion) },
                        words = {
                            AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryHeadline(auraWrappedPeriodTitle(period), align) }
                            AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedStoryDetail(stringResource(R.string.wrapped_intro_hint), align) }
                        },
                    )
                } else {
                    // Too few covers for a collage: the faces of the top artists, as before.
                    val artists = summary.topArtists.take(WrappedBuilder.CARD_TOP)
                    AuraWrappedSplit(
                        twoColumns,
                        visual = {
                            if (artists.isNotEmpty()) {
                                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFaces(artists, photos, size = 72.dp, ring = ink) }
                            }
                        },
                        words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    )
                }
            }

            is WrappedBuilder.Card.FirstSong -> {
                val texts = auraWrappedTexts(card, period)!!
                val time = remember(card.at, locale) {
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(card.at)
                }
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedGiant(time, accent, tall = AURA_WRAPPED_TALL, align = align) }
                    },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedTilted(-6f, artSize) { inner ->
                                AuraWrappedHeroArt(AuraWrappedArt(card.song.thumbnailUrl, card.song.id, circle = false), inner, settled, reducedMotion, RectangleShape)
                            }
                        }
                    },
                    words = {
                        AuraWrappedIn(3, settled, reducedMotion) { AuraWrappedGiantLines(texts.headline, ink, maxSize = 36.sp, lines = 2, align = align) }
                        texts.details.drop(1).forEachIndexed { i, detail ->
                            AuraWrappedIn(4 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.Minutes -> {
                // The number counts up once, when the card settles.
                val counted by animateWrappedFloat(
                    targetValue = if (settled) card.minutes.toFloat() else 0f,
                    animationSpec = if (reducedMotion) snap() else tween(durationMillis = 1200),
                )
                val shown = counted.toInt()
                val timeline = remember(period, summary) { WrappedBuilder.timeline(period, summary) }
                val peak = timeline.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }?.index ?: -1
                val change = WrappedBuilder.changePercent(card.minutes, card.previousMinutes)
                val total = pluralStringResource(R.plurals.wrapped_minutes, card.minutes.toInt(), card.minutes.toInt())
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedStoryLabel(stringResource(R.string.wrapped_minutes_title), align)
                        }
                        AuraWrappedFigure(pluralStringResource(R.plurals.wrapped_minutes, shown, shown), align, fitTo = total)
                        card.since?.let { since ->
                            val day = remember(since, locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(since) }
                            AuraWrappedIn(1, settled, reducedMotion) {
                                AuraWrappedStoryDetail(stringResource(R.string.wrapped_minutes_since, day), align)
                            }
                        }
                        if (change != null) {
                            val before = remember(period, locale) {
                                period.previous().month?.month?.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
                                    ?: WrappedBuilder.yearArg(period.year - 1)
                            }
                            // While the period runs it is weighed against the same stretch of the one before (row 964).
                            val underWay = remember(period) { LocalDateTime.now() in period.range }
                            val text = when {
                                change > 0 -> stringResource(if (underWay) R.string.wrapped_minutes_more_so_far else R.string.wrapped_minutes_more, change, before)
                                change < 0 -> stringResource(if (underWay) R.string.wrapped_minutes_less_so_far else R.string.wrapped_minutes_less, -change, before)
                                else -> stringResource(if (underWay) R.string.wrapped_minutes_same_so_far else R.string.wrapped_minutes_same, before)
                            }
                            AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedPill(text) }
                        }
                    },
                    words = {
                        AuraWrappedIn(3, settled, reducedMotion) {
                            val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
                            AuraWrappedStats(
                                listOf(
                                    numbers.format(card.plays) to stringResource(R.string.wrapped_stat_plays),
                                    numbers.format(card.listeningDays) to stringResource(R.string.wrapped_stat_days),
                                    numbers.format(card.songs) to stringResource(R.string.wrapped_stat_songs),
                                    numbers.format(card.artists) to stringResource(R.string.wrapped_stat_artists),
                                ),
                            )
                        }
                        if (peak >= 0) {
                            AuraWrappedIn(4, settled, reducedMotion) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val months = period.month == null
                                    val labels = remember(months, locale) {
                                        if (months) java.time.Month.values().map { it.getDisplayName(java.time.format.TextStyle.NARROW, locale) } else emptyList()
                                    }
                                    if (months) {
                                        val name = remember(peak, locale) {
                                            java.time.Month.of(peak + 1).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
                                        }
                                        AuraWrappedStoryLabel(stringResource(R.string.wrapped_minutes_peak_month, name), align)
                                    }
                                    AuraWrappedBars(timeline, peak, accent, height = 64.dp, progress = progress, labels = labels)
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopWeekday -> {
                val week = remember(locale) { auraWrappedWeek(locale) }
                val values = remember(summary, week) { week.map { summary.playTimeByDayOfWeek.getOrElse(it.value - 1) { 0L } } }
                val labels = remember(week, locale) { week.map { it.getDisplayName(java.time.format.TextStyle.NARROW, locale) } }
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedBars(
                                values = values,
                                highlight = week.indexOf(card.day),
                                accent = accent,
                                height = artSize * 0.7f,
                                progress = progress,
                                labels = labels,
                                modifier = Modifier.widthIn(max = artSize * 1.5f),
                            )
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopHour -> {
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedClock(summary.playTimeByHour, card.hour, accent, size = artSize * 1.2f, progress = progress) {
                                Icon(
                                    painter = painterResource(if (card.hour >= 21 || card.hour < 5) R.drawable.bedtime else R.drawable.music_note),
                                    contentDescription = null,
                                    tint = ink,
                                    modifier = Modifier.size(artSize * 0.2f),
                                )
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopArtists -> {
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(stringResource(R.string.wrapped_top_artists), align) }
                    },
                    visual = { AuraWrappedTopArtist(card.entries.firstOrNull(), photos, artSize, settled, reducedMotion) },
                    words = {
                        AuraWrappedRankRows(
                            entries = card.entries.drop(1),
                            firstRank = 2,
                            summary = summary,
                            photos = photos,
                            genres = false,
                            circle = true,
                            inks = emptyList(),
                            firstOrder = 3,
                            settled = settled,
                            reducedMotion = reducedMotion,
                        )
                    },
                )
            }

            is WrappedBuilder.Card.TopSongs -> {
                val entries = card.entries
                val most = entries.firstOrNull()?.playTimeMs?.coerceAtLeast(1L) ?: 1L
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedGiantLines(stringResource(R.string.wrapped_top_songs), ink, maxSize = 56.sp, align = align) }
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(auraWrappedPeriodLabel(period), align) }
                    },
                    // On one column the rows carry the covers; on two, the #1's cover large beside them.
                    visual = {
                        if (twoColumns) {
                            auraWrappedArt(card, summary, photos)?.let { art ->
                                AuraWrappedIn(1, settled, reducedMotion) {
                                    AuraWrappedTilted(-6f, artSize) { inner -> AuraWrappedHeroArt(art, inner, settled, reducedMotion, RectangleShape) }
                                }
                            }
                        }
                    },
                    words = {
                        // A countdown: the fifth comes in first and the number one last.
                        Column(Modifier.auraWrappedRuled(ink, top = true).padding(top = 2.dp)) {
                            entries.forEachIndexed { i, entry ->
                                AuraWrappedIn(1 + entries.size - i, settled, reducedMotion) {
                                    AuraWrappedSongBar(
                                        rank = i + 1,
                                        entry = entry,
                                        fraction = entry.playTimeMs.toFloat() / most,
                                        big = i == 0 && !twoColumns,
                                        accent = accent,
                                        progress = progress,
                                    )
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopAlbums -> {
                val entries = card.entries
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedGiantLines(stringResource(R.string.wrapped_top_albums), ink, maxSize = 48.sp, align = align) }
                    },
                    visual = { AuraWrappedAlbumCollage(entries, artSize, settled, reducedMotion) },
                    words = {
                        entries.firstOrNull()?.let { top ->
                            AuraWrappedIn(6, settled, reducedMotion) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .auraWrappedRuled(ink, top = true)
                                        .padding(vertical = 10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        AuraWrappedNumberOne()
                                        Text(top.name, style = AuraWrappedRowStyle.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.W900), color = ink, maxLines = 2, overflow = AuraDefaultOverflow)
                                    }
                                    val line = listOfNotNull(top.subtitle?.takeIf { it.isNotBlank() }?.uppercase(locale), StatsFormat.hoursMinutes(top.playTimeMs)).joinToString(" · ")
                                    Text(line, style = AuraWrappedMonoStyle, color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
                                }
                            }
                        }
                        Column {
                            entries.drop(1).forEachIndexed { i, entry ->
                                AuraWrappedIn(7 + i, settled, reducedMotion) {
                                    AuraWrappedRankLine(
                                        rank = i + 2,
                                        text = entry.name,
                                        detail = entry.subtitle?.takeIf { it.isNotBlank() },
                                        time = StatsFormat.hoursMinutes(entry.playTimeMs),
                                        accent = ink,
                                    )
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopGenres -> {
                val entries = card.entries
                val total = entries.sumOf { it.playTimeMs }.coerceAtLeast(1L)
                // The #1 in the card's highlight, the others in steps of its ink: the bar and the rows' squares match.
                val inks = auraWrappedSteps(ink, entries.size).mapIndexed { i, c -> if (i == 0) accent else c }
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedGiantLines(stringResource(R.string.wrapped_top_genres), ink, maxSize = 48.sp, align = align) }
                    },
                    visual = {
                        if (twoColumns) {
                            entries.firstOrNull()?.let { top ->
                                AuraWrappedIn(1, settled, reducedMotion) {
                                    AuraWrappedTilted(-6f, artSize * 0.8f) { inner ->
                                        AuraGenreArt(art = GenreArt.pick(summary.genreCovers[top.key].orEmpty(), null, top.name), size = inner, seed = top.key, shape = RectangleShape)
                                    }
                                }
                            }
                        }
                        AuraWrappedIn(1, settled, reducedMotion) {
                            AuraWrappedSegments(entries.mapIndexed { i, e -> e.playTimeMs.toFloat() / total to inks[i] }, height = 18.dp, progress = progress)
                        }
                    },
                    words = {
                        Column(Modifier.auraWrappedRuled(ink, top = true).padding(top = 2.dp)) {
                            AuraWrappedRankRows(
                                entries = entries,
                                firstRank = 1,
                                summary = summary,
                                photos = photos,
                                genres = true,
                                circle = false,
                                inks = inks,
                                firstOrder = 2,
                                settled = settled,
                                reducedMotion = reducedMotion,
                            )
                        }
                    },
                )
            }

            is WrappedBuilder.Card.ArtistShare -> {
                val ring = artSize * 1.05f
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedRing(listOf(card.percent / 100f to accent), size = ring, stroke = 16.dp, progress = progress) {
                                auraWrappedArt(card, summary, photos)?.let { art -> AuraWrappedHeroArt(art, ring * 0.7f, settled, reducedMotion) }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.MostRepeated -> {
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    visual = {
                        auraWrappedArt(card, summary, photos)?.let { art ->
                            AuraWrappedIn(0, settled, reducedMotion) {
                                AuraWrappedTilted(7f, artSize) { inner -> AuraWrappedHeroArt(art, inner, settled, reducedMotion, RectangleShape) }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.NewArtists -> {
                val found = summary.newArtists.take(WrappedHub.NEW_ARTISTS_SHOWN)
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                    visual = {
                        if (found.size >= 2) {
                            AuraWrappedFaceGrid(found, photos, artSize, accent, settled, reducedMotion)
                        } else {
                            auraWrappedArt(card, summary, photos)?.let { art ->
                                AuraWrappedIn(0, settled, reducedMotion) {
                                    AuraWrappedTilted(7f, artSize) { inner -> AuraWrappedHeroArt(art, inner, settled, reducedMotion, RectangleShape) }
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopDay -> {
                val texts = auraWrappedTexts(card, period)!!
                val played = remember(summary) { summary.topDaySongs.take(3).mapNotNull { summary.listedSongs[it] } }
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        AuraWrappedIn(3, settled, reducedMotion) { AuraWrappedGiantLines(texts.headline, ink, maxSize = 44.sp, lines = 3, align = align) }
                        texts.details.forEachIndexed { i, detail ->
                            AuraWrappedIn(4 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
                        }
                    },
                    visual = {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                            AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedDaySheet(card.day.day, accent, width = artSize * 0.62f) }
                            if (played.isNotEmpty()) {
                                AuraWrappedIn(1, settled, reducedMotion) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        played.forEach { song ->
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                AuraCover(
                                                    thumbnailUrl = song.thumbnailUrl,
                                                    size = 40.dp,
                                                    seed = song.id,
                                                    shape = RectangleShape,
                                                    modifier = Modifier.border(2.dp, ink),
                                                )
                                                Text(
                                                    text = song.name,
                                                    style = AuraWrappedRowStyle.copy(fontSize = 14.sp, lineHeight = 18.sp),
                                                    color = ink,
                                                    maxLines = 2,
                                                    overflow = AuraDefaultOverflow,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.LongestStreak -> {
                val texts = auraWrappedTexts(card, period)!!
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedFigure(texts.headline, align) }
                        texts.details.forEachIndexed { i, detail ->
                            AuraWrappedIn(2 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
                        }
                    },
                    visual = {
                        AuraWrappedIn(3, settled, reducedMotion) {
                            // A month's grid is almost as tall as wide: never wider than the card's room is tall.
                            Box(Modifier.widthIn(max = if (period.month == null) 460.dp else min(460.dp, room))) {
                                AuraWrappedCalendar(
                                    year = period.year,
                                    month = period.month,
                                    days = summary.playTimeByDay,
                                    mark = card.streak.first..card.streak.last,
                                    star = summary.topDay?.day,
                                    accent = accent,
                                    progress = progress,
                                )
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.Sound -> {
                val texts = auraWrappedTexts(card, period)!!
                val parts = remember(card) { auraWrappedSoundParts(card) }
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedGiantLines(texts.label, ink, maxSize = 48.sp, align = align) }
                    },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedRing(
                                segments = parts.map { it.second / 100f to auraWrappedSoundInk(it.first) },
                                size = artSize,
                                stroke = 22.dp,
                                progress = progress,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.graphic_eq),
                                    contentDescription = null,
                                    tint = ink,
                                    modifier = Modifier.size(artSize * 0.28f),
                                )
                            }
                        }
                    },
                    words = {
                        // Each source once, as the ring's legend (the shared picture writes the same lines).
                        Column(Modifier.auraWrappedRuled(ink, top = true).padding(top = 2.dp)) {
                            parts.forEachIndexed { i, (label, percent) ->
                                AuraWrappedIn(2 + i, settled, reducedMotion) {
                                    AuraWrappedLegend(stringResource(R.string.wrapped_sound_line, stringResource(label), percent), auraWrappedSoundInk(label))
                                }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.PersonalityLine -> {
                val texts = auraWrappedTexts(card, period)!!
                val traits = remember(summary) { WrappedBuilder.traits(summary) }
                val evidence = remember(card.personality, traits) { WrappedBuilder.evidence(card.personality, traits) }
                val topArtist = summary.topArtists.firstOrNull()?.name.orEmpty()
                AuraWrappedSplit(
                    twoColumns,
                    header = { AuraWrappedTextBlock(texts, settled, reducedMotion, align) },
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedEmblem(card.personality, accent, artSize * 0.62f) }
                    },
                    words = {
                        Column(Modifier.auraWrappedRuled(ink, top = true).padding(top = 2.dp)) {
                            evidence.forEachIndexed { i, e ->
                                val line = when (e) {
                                    WrappedBuilder.Evidence.NIGHT -> stringResource(R.string.wrapped_evidence_night, traits.nightPercent)
                                    WrappedBuilder.Evidence.MORNING -> stringResource(R.string.wrapped_evidence_morning, traits.morningPercent)
                                    WrappedBuilder.Evidence.TOP_ARTIST -> stringResource(R.string.wrapped_evidence_top_artist, traits.topArtistPercent, topArtist)
                                    WrappedBuilder.Evidence.NEW_ARTISTS -> stringResource(R.string.wrapped_evidence_new_artists, traits.newArtistsPercent)
                                    WrappedBuilder.Evidence.PER_DAY -> stringResource(
                                        R.string.wrapped_evidence_per_day,
                                        StatsFormat.hoursMinutes(traits.minutesPerDay * 60_000L),
                                    )
                                }
                                AuraWrappedIn(4 + i, settled, reducedMotion) { AuraWrappedLegend(line, accent) }
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.Final -> {
                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFinal(card, period, summary, photos, twoColumns, accent, shot) }
            }
        }
    }
}

/** Widest the words and charts of a one-column card get (a tablet held upright, an unfolded foldable). */
private val AURA_WRAPPED_COLUMN_MAX = 560.dp

/** From this width, on a window wider than tall (a TV, a tablet or a phone on its side), a card's picture sits beside its words. */
private val AURA_WRAPPED_TWO_COLUMNS_MIN = 720.dp

/**
 * A card's parts: on one column [header], [visual] and [words] one under the other, from the left edge (style B); on two ([twoColumns], and a
 * [visual] to put there) the visual on the left and the header and the words on the right, read from their edge.
 */
@Composable
private fun AuraWrappedSplit(
    twoColumns: Boolean,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    visual: (@Composable ColumnScope.() -> Unit)? = null,
    words: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (twoColumns && visual != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f),
            ) { visual() }
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f),
            ) {
                header?.invoke(this)
                words?.invoke(this)
            }
        }
    } else {
        Column(
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            header?.invoke(this)
            visual?.invoke(this)
            words?.invoke(this)
        }
    }
}

/**
 * The opening: the period's top covers as a 3×3 (or 2×2) collage, each falling into place, with the year written over it.
 * Never taller than the card's [room], the year shrinking with it: a short window (a phone on its side) keeps all of it on
 * screen.
 */
@Composable
private fun AuraWrappedCollage(
    songs: List<ListeningStats.Entry>,
    period: WrappedBuilder.Period,
    room: Dp,
    settled: Boolean,
    reducedMotion: Boolean,
) {
    val n = if (songs.size >= 9) 3 else 2
    val gap = 6.dp
    val cap = min(340.dp, room)
    val label = if (period.month == null) AuraWrappedHuge.copy(fontSize = 84.sp, lineHeight = 88.sp) else AuraWrappedBig
    val shrink = cap / 340.dp
    // Style B: square covers on an ink grid, the year in the card's colour on an ink block.
    val swatch = LocalAuraWrappedSwatch.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .widthIn(max = cap)
            .aspectRatio(1f)
            .background(swatch.ink)
            .padding(gap),
    ) {
        val cell = (maxWidth - gap * (n - 1)) / n
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in 0 until n) {
                        val song = songs[row * n + col]
                        AuraWrappedIn(row * n + col, settled, reducedMotion) {
                            AuraCover(thumbnailUrl = song.thumbnailUrl, size = cell, seed = song.id, shape = RectangleShape)
                        }
                    }
                }
            }
        }
        Text(
            text = auraWrappedPeriodLabel(period),
            style = label.copy(fontSize = label.fontSize * shrink, lineHeight = label.lineHeight * shrink),
            color = swatch.ground,
            textAlign = TextAlign.Start,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .background(swatch.ink)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** A short line on a block of the card's ink, in its colour (the minutes against the period before). */
@Composable
private fun AuraWrappedPill(text: String) {
    val swatch = LocalAuraWrappedSwatch.current
    Text(
        text = text,
        style = AuraWrappedBodyStyle.copy(fontWeight = FontWeight.W800, fontSize = 14.sp),
        color = swatch.ground,
        modifier = Modifier
            .clip(AuraShapes.Pill)
            .background(swatch.ink)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** The minutes card's numbers, two by two, in a table of thick rules: each figure large over its name. */
@Composable
private fun AuraWrappedStats(stats: List<Pair<String, String>>) {
    val ink = LocalAuraWrappedSwatch.current.ink
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .auraWrappedRuled(ink, top = true)
            .padding(top = 2.dp),
    ) {
        stats.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .auraWrappedRuled(ink),
            ) {
                pair.forEachIndexed { i, (value, name) ->
                    if (i > 0) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(ink),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (i > 0) 12.dp else 0.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
                    ) {
                        Text(value, style = AuraWrappedGiantStyle.copy(fontSize = 28.sp, lineHeight = 30.sp), color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
                        Text(name, style = AuraWrappedBodyStyle.copy(fontSize = 12.sp, lineHeight = 16.sp), color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
                    }
                }
            }
        }
    }
}

/**
 * The #1 artist, style B (row 1104, in place of the podium; the 2nd to the 5th go to the table under it): the name in giant
 * type, the «Nº 1» block with the time, and the photo tilted on a hard shadow.
 */
@Composable
private fun AuraWrappedTopArtist(
    top: ListeningStats.Entry?,
    photos: Map<String, String>,
    artSize: Dp,
    settled: Boolean,
    reducedMotion: Boolean,
) {
    if (top == null) return
    val ink = LocalAuraWrappedSwatch.current.ink
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedGiantLines(top.name, ink, maxSize = 88.sp, lines = 2) }
        AuraWrappedIn(2, settled, reducedMotion) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 16.dp),
                ) {
                    AuraWrappedNumberOne()
                    Text(
                        text = StatsFormat.hoursMinutes(top.playTimeMs),
                        style = AuraWrappedMonoStyle.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.W800),
                        color = ink,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
                AuraWrappedTilted(7f, artSize * 0.8f) { inner ->
                    AuraWrappedHeroArt(AuraWrappedArt(photos[top.id], top.id, circle = true), inner, settled, reducedMotion, RectangleShape)
                }
            }
        }
    }
}

/**
 * A ranked song, style B: a big rank number, the cover, the name, the artist in caps, how many times and how long it
 * played, and under it a thick rule as long as its time against the #1's.
 */
@Composable
private fun AuraWrappedSongBar(
    rank: Int,
    entry: ListeningStats.Entry,
    fraction: Float,
    big: Boolean,
    accent: Color,
    progress: () -> Float,
) {
    val ink = LocalAuraWrappedSwatch.current.ink
    val locale = Locale.getDefault()
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        ) {
            Text(
                text = "$rank",
                style = AuraWrappedGiantStyle.copy(fontSize = 44.sp, lineHeight = 44.sp),
                color = if (rank == 1) accent else ink,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.width(36.dp),
            )
            AuraCover(thumbnailUrl = entry.thumbnailUrl, size = if (big) 64.dp else 50.dp, seed = entry.id, shape = RectangleShape)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = AuraWrappedRowStyle.copy(fontWeight = FontWeight.W900),
                    color = ink,
                    maxLines = if (big) 2 else 1,
                    overflow = AuraDefaultOverflow,
                )
                entry.subtitle?.takeIf { it.isNotBlank() }?.let { artist ->
                    Text(artist.uppercase(locale), style = AuraWrappedMonoStyle, color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
                }
                val times = pluralStringResource(R.plurals.wrapped_repeat_times, entry.plays, entry.plays)
                Text(
                    text = listOf(times, StatsFormat.hoursMinutes(entry.playTimeMs)).joinToString(" · "),
                    style = AuraWrappedMonoStyle,
                    color = ink,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        AuraWrappedMeter(fraction, ink, progress)
    }
}

/** The top albums as a collage: the #1 large, the next four in a square beside it, each with its number, framed in ink. */
@Composable
private fun AuraWrappedAlbumCollage(entries: List<ListeningStats.Entry>, artSize: Dp, settled: Boolean, reducedMotion: Boolean) {
    val ink = LocalAuraWrappedSwatch.current.ink
    val big = artSize * 0.8f
    val gap = 8.dp
    val small = (big - gap) / 2
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        entries.firstOrNull()?.let { top ->
            AuraWrappedIn(5, settled, reducedMotion) {
                Box(
                    Modifier
                        .background(ink)
                        .padding(4.dp),
                ) {
                    AuraWrappedHeroArt(AuraWrappedArt(top.thumbnailUrl, top.id, circle = false), big - 8.dp, settled, reducedMotion, RectangleShape)
                }
            }
        }
        val rest = entries.drop(1).take(4)
        if (rest.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                rest.chunked(2).forEachIndexed { row, pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        pair.forEachIndexed { col, entry ->
                            val rank = 2 + row * 2 + col
                            AuraWrappedIn(6 - rank, settled, reducedMotion) {
                                AuraCover(
                                    thumbnailUrl = entry.thumbnailUrl,
                                    size = small,
                                    seed = entry.id,
                                    shape = RectangleShape,
                                    modifier = Modifier.border(3.dp, ink),
                                    overlay = { AuraWrappedRankBadge(rank, Modifier.align(Alignment.BottomStart)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuraWrappedRankBadge(rank: Int, modifier: Modifier) {
    val swatch = LocalAuraWrappedSwatch.current
    Text(
        text = "$rank",
        style = AuraWrappedGiantStyle.copy(fontSize = 18.sp, lineHeight = 20.sp),
        color = swatch.ground,
        modifier = modifier
            .background(swatch.ink)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** «2  Name · detail» on one line, and its [time] after it, never cut by a long name; a thick rule under it. */
@Composable
private fun AuraWrappedRankLine(rank: Int, text: String, detail: String?, time: String, accent: Color) {
    val ink = LocalAuraWrappedSwatch.current.ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .auraWrappedRuled(ink)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = "$rank",
            style = AuraWrappedGiantStyle.copy(fontSize = 30.sp, lineHeight = 30.sp),
            color = accent,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.width(28.dp),
        )
        Text(
            text = listOfNotNull(text, detail).joinToString(" · "),
            style = AuraWrappedRowStyle,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(time, style = AuraWrappedMonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.W800), color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
    }
}

/**
 * The ranked rows of a list card from [firstRank]: genres with their mosaic of the user's own covers, artists with their
 * photo (round), anything else with its cover; each comes in one step after the other from [firstOrder].
 */
@Composable
private fun AuraWrappedRankRows(
    entries: List<ListeningStats.Entry>,
    firstRank: Int,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    genres: Boolean,
    circle: Boolean,
    inks: List<Color>,
    firstOrder: Int,
    settled: Boolean,
    reducedMotion: Boolean,
) {
    entries.forEachIndexed { i, entry ->
        AuraWrappedIn(firstOrder + i, settled, reducedMotion) {
            AuraWrappedStoryRow(
                rank = firstRank + i,
                entry = entry,
                artUrl = when {
                    genres -> null
                    circle -> photos[entry.id]
                    else -> entry.thumbnailUrl
                },
                circle = circle,
                genre = genres,
                showSubtitle = !genres && !circle,
                genreCovers = if (genres) summary.genreCovers[entry.key].orEmpty() else emptyList(),
                rankColor = inks.getOrNull(i) ?: AuraPalette.Teal,
            )
        }
    }
}

/** [count] shades of [accent], strongest first: the genres' bar and their numbers. */
private fun auraWrappedSteps(accent: Color, count: Int): List<Color> =
    List(count) { i -> accent.copy(alpha = (1f - i * 0.18f).coerceAtLeast(0.25f)) }

/** The discovered artists as a grid of faces (three a row) with their names, framed in ink; the most listened in [accent]. */
@Composable
private fun AuraWrappedFaceGrid(
    artists: List<ListeningStats.Entry>,
    photos: Map<String, String>,
    artSize: Dp,
    accent: Color,
    settled: Boolean,
    reducedMotion: Boolean,
) {
    val ink = LocalAuraWrappedSwatch.current.ink
    val face = artSize * 0.36f
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.Start) {
        artists.chunked(3).forEachIndexed { row, three ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                three.forEachIndexed { col, artist ->
                    val i = row * 3 + col
                    AuraWrappedIn(i, settled, reducedMotion) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(face + 16.dp)) {
                            AuraCover(
                                thumbnailUrl = photos[artist.id],
                                size = face,
                                seed = artist.id,
                                shape = CircleShape,
                                modifier = if (i == 0) Modifier.border(4.dp, accent, CircleShape) else Modifier.border(2.dp, ink, CircleShape),
                            )
                            Text(
                                text = artist.name,
                                style = AuraWrappedRowStyle.copy(fontSize = 13.sp, lineHeight = 17.sp),
                                color = ink,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A square of [color] and a line, ruled under: the sources of the music, the personality's proof. */
@Composable
private fun AuraWrappedLegend(text: String, color: Color) {
    val ink = LocalAuraWrappedSwatch.current.ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .auraWrappedRuled(ink)
            .padding(vertical = 10.dp),
    ) {
        Box(
            Modifier
                .size(14.dp)
                .background(color),
        )
        Text(text = text, style = AuraWrappedRowStyle, color = ink)
    }
}

/** The sources of a «where your music came from» card ([WrappedBuilder.soundShares]): the name to write and its percent. */
private fun auraWrappedSoundParts(card: WrappedBuilder.Card.Sound): List<Pair<Int, Int>> =
    WrappedBuilder.soundShares(card).map { (source, percent) ->
        when (source) {
            ListeningStats.SOURCE_PHONE -> R.string.wrapped_sound_phone
            ListeningStats.SOURCE_CLOUD -> R.string.wrapped_sound_cloud
            else -> R.string.wrapped_sound_online
        } to percent
    }

/** One colour per source from the card's swatch, so the ring and its legend match. */
@Composable
private fun auraWrappedSoundInk(label: Int): Color {
    val swatch = LocalAuraWrappedSwatch.current
    return when (label) {
        R.string.wrapped_sound_phone -> swatch.pop
        R.string.wrapped_sound_cloud -> swatch.ink.copy(alpha = 0.45f)
        else -> swatch.ink
    }
}

/** The personality's emblem: its icon in the card's colour on a disc of its ink, over a hard shadow of [accent]. */
@Composable
private fun AuraWrappedEmblem(personality: WrappedBuilder.Personality, accent: Color, size: Dp) {
    val swatch = LocalAuraWrappedSwatch.current
    Box(Modifier.size(size + 8.dp)) {
        Box(
            Modifier
                .offset(8.dp, 8.dp)
                .size(size)
                .clip(CircleShape)
                .background(accent),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(swatch.ink),
        ) {
            Icon(
                painter = painterResource(auraPersonalityIcon(personality)),
                contentDescription = null,
                tint = swatch.ground,
                modifier = Modifier.size(size * 0.46f),
            )
        }
    }
}

internal fun auraPersonalityIcon(p: WrappedBuilder.Personality): Int = when (p) {
    WrappedBuilder.Personality.NIGHT_OWL -> R.drawable.bedtime
    WrappedBuilder.Personality.EARLY_BIRD -> R.drawable.coffee
    WrappedBuilder.Personality.LOYAL_FAN -> R.drawable.favorite
    WrappedBuilder.Personality.EXPLORER -> R.drawable.explore_outlined
    WrappedBuilder.Personality.MARATHON -> R.drawable.timer
    WrappedBuilder.Personality.ALL_ROUNDER -> R.drawable.graphic_eq
}

@Composable
private fun AuraWrappedTextBlock(texts: AuraWrappedTexts, settled: Boolean, reducedMotion: Boolean, align: TextAlign = TextAlign.Start) {
    AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
    AuraWrappedIn(2, settled, reducedMotion) {
        if (texts.figure) AuraWrappedFigure(texts.headline, align) else AuraWrappedStoryHeadline(texts.headline, align)
    }
    texts.details.forEachIndexed { i, detail ->
        AuraWrappedIn(3 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
    }
}

/** How much taller a card's figure is drawn (style B's stretched numbers). */
private const val AURA_WRAPPED_TALL = 1.3f

/**
 * A headline that opens with a figure («12345 minutos», «23 %», «22:00»): the figure in giant type as wide as the card, in
 * the card's highlight, written as the phone writes numbers, and the rest under it in giant caps. [fitTo] is the headline
 * the figure ends on (a count-up), so its size never jumps. A headline that opens with anything else is drawn as a headline.
 */
@Composable
private fun AuraWrappedFigure(headline: String, align: TextAlign = TextAlign.Start, fitTo: String? = null) {
    val swatch = LocalAuraWrappedSwatch.current
    val locale = Locale.getDefault()
    val parts = remember(headline) { StatsFormat.figure(headline) { NumberFormat.getIntegerInstance().format(it) } }
    val last = remember(fitTo) { fitTo?.let { StatsFormat.figure(it) { n -> NumberFormat.getIntegerInstance().format(n) } } }
    if (parts == null) {
        AuraWrappedStoryHeadline(headline, align)
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        AuraWrappedGiant(parts.first, swatch.pop, fitTo = last?.first ?: parts.first, tall = AURA_WRAPPED_TALL, align = align)
        if (parts.second.isNotEmpty()) {
            AuraWrappedGiant(
                text = parts.second.uppercase(locale),
                color = swatch.ink,
                fitTo = (last?.second?.takeIf { it.isNotEmpty() } ?: parts.second).uppercase(locale),
                maxSize = 64.sp,
                align = align,
            )
        }
    }
}

/** Round artist photos overlapping in a row (the opening and the personality cards), each ringed in [ring]. */
@Composable
internal fun AuraWrappedFaces(artists: List<ListeningStats.Entry>, photos: Map<String, String>, size: Dp, ring: Color = AuraPalette.Ground) {
    val step = size * 0.7f
    Box(Modifier.width(size + step * (artists.size - 1).coerceAtLeast(0)).height(size)) {
        artists.forEachIndexed { i, artist ->
            AuraCover(
                thumbnailUrl = photos[artist.id],
                size = size,
                seed = artist.id,
                shape = CircleShape,
                modifier = Modifier
                    .offset(x = step * i)
                    .border(2.dp, ring, CircleShape),
            )
        }
    }
}

@Composable
private fun AuraWrappedStoryRow(
    rank: Int,
    entry: ListeningStats.Entry,
    artUrl: String?,
    circle: Boolean,
    genre: Boolean,
    showSubtitle: Boolean,
    genreCovers: List<String> = emptyList(),
    rankColor: Color = AuraPalette.Teal,
) {
    val ink = LocalAuraWrappedSwatch.current.ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .auraWrappedRuled(ink)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = "$rank",
            style = AuraWrappedGiantStyle.copy(fontSize = 30.sp, lineHeight = 30.sp),
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.width(28.dp),
        )
        if (genre) {
            // The genre's colour in the bar above, as a square beside its number.
            Box(
                Modifier
                    .size(12.dp)
                    .background(rankColor),
            )
            // Owner 2026-12-04 («los géneros no tienen portadas y me aparecieron solo cuadros vacíos»): the user's own covers.
            AuraGenreArt(art = GenreArt.pick(genreCovers, null, entry.name), size = 44.dp, seed = entry.key, decodeTo = 128)
        } else {
            AuraCover(thumbnailUrl = artUrl, size = 44.dp, seed = entry.id, shape = if (circle) CircleShape else RectangleShape)
        }
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = AuraWrappedRowStyle, color = ink, maxLines = 2, overflow = AuraDefaultOverflow)
            val subtitle = entry.subtitle
            if (showSubtitle && !subtitle.isNullOrBlank()) {
                Text(subtitle.uppercase(Locale.getDefault()), style = AuraWrappedMonoStyle, color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
        Text(
            text = StatsFormat.hoursMinutes(entry.playTimeMs),
            style = AuraWrappedMonoStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.W800),
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** The tracked caps label over a card. */
@Composable
internal fun AuraWrappedStoryLabel(text: String, align: TextAlign? = null) {
    Text(text = text.uppercase(Locale.getDefault()), style = AuraWrappedKickerStyle, color = LocalAuraWrappedSwatch.current.ink, textAlign = align)
}

/** A card's headline in giant caps, as large as it fits in three lines. */
@Composable
internal fun AuraWrappedStoryHeadline(text: String, align: TextAlign? = null) {
    AuraWrappedGiantLines(text, LocalAuraWrappedSwatch.current.ink, maxSize = 56.sp, align = align ?: TextAlign.Start)
}

@Composable
internal fun AuraWrappedStoryDetail(text: String, align: TextAlign? = null) {
    Text(text = text, style = AuraWrappedBodyStyle, color = LocalAuraWrappedSwatch.current.ink, textAlign = align)
}

/**
 * The summary card, a poster (row 964; style B, row 1104): the period in giant type beside the #1 artist's photo and the
 * #1 song's cover, the top five artists and songs side by side in ruled tables, the minutes, the genre and the
 * personality; then «Compartir como imagen» and its note. The shared picture keeps the same lines as before
 * ([auraWrappedFinalLines]).
 */
@Composable
private fun AuraWrappedFinal(
    card: WrappedBuilder.Card.Final,
    period: WrappedBuilder.Period,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    twoColumns: Boolean,
    accent: Color,
    shot: suspend () -> Bitmap?,
) {
    val swatch = LocalAuraWrappedSwatch.current
    val ink = swatch.ink
    val topArtist = summary.topArtists.firstOrNull()
    val topSong = summary.topSongs.firstOrNull()
    val lists: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            AuraWrappedPosterList(
                stringResource(R.string.wrapped_final_artists),
                summary.topArtists.take(WrappedBuilder.CARD_TOP).map { it.name },
                accent,
                Modifier.weight(1f),
            )
            AuraWrappedPosterList(
                stringResource(R.string.wrapped_final_songs),
                summary.topSongs.take(WrappedBuilder.CARD_TOP).map { it.name },
                accent,
                Modifier.weight(1f),
            )
        }
    }
    val numbers: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AuraWrappedFigure(pluralStringResource(R.plurals.wrapped_minutes, card.minutes.toInt(), card.minutes.toInt()), TextAlign.Start)
            card.topGenre?.let { AuraWrappedStoryDetail(stringResource(R.string.wrapped_final_genre, it)) }
            AuraWrappedStoryDetail(stringResource(R.string.wrapped_final_personality, stringResource(auraPersonalityName(card.personality))))
        }
    }
    val cardShot = LocalAuraWrappedCardShot.current
    val share: @Composable () -> Unit = {
        // Row 1225 (review): the pill is left out of the shared picture (AuraWrappedShot.kt): it is read back the moment it is
        // tapped, with its press highlight (or the TV's focus ring) still on it.
        Box(Modifier.onPlaced { cardShot?.unshared = it }) {
            AuraWrappedShareButton(spec = auraWrappedShareSpec(card, period, summary, photos), pill = true, pillFill = ink, pillInk = swatch.ground, shot = shot)
        }
        AuraWrappedStoryDetail(stringResource(R.string.wrapped_share_note))
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        AuraWrappedStoryLabel(auraWrappedPeriodTitle(period))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            topArtist?.let {
                AuraCover(thumbnailUrl = photos[it.id], size = 72.dp, seed = it.id, shape = CircleShape, modifier = Modifier.border(3.dp, ink, CircleShape))
            }
            topSong?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = 72.dp, seed = it.id, shape = RectangleShape, modifier = Modifier.border(3.dp, ink)) }
            Box(Modifier.weight(1f)) { AuraWrappedGiant(auraWrappedPeriodLabel(period).uppercase(Locale.getDefault()), ink, maxSize = 64.sp) }
        }
        if (twoColumns) {
            Row(horizontalArrangement = Arrangement.spacedBy(32.dp), modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                    numbers()
                    share()
                }
                Box(Modifier.weight(1.4f)) { lists() }
            }
        } else {
            lists()
            numbers()
            share()
        }
    }
}

/** One column of the poster: its name, then the names numbered from 1, in a ruled table. */
@Composable
private fun AuraWrappedPosterList(title: String, names: List<String>, accent: Color, modifier: Modifier) {
    val ink = LocalAuraWrappedSwatch.current.ink
    Column(modifier = modifier) {
        Text(
            text = title.uppercase(Locale.getDefault()),
            style = AuraWrappedKickerStyle,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .auraWrappedRuled(ink, top = true)
                .padding(top = 2.dp),
        ) {
            names.forEachIndexed { i, name ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .auraWrappedRuled(ink)
                        .padding(vertical = 6.dp),
                ) {
                    Text("${i + 1}", style = AuraWrappedGiantStyle.copy(fontSize = 22.sp, lineHeight = 24.sp), color = if (i == 0) accent else ink, maxLines = 1, overflow = AuraDefaultOverflow)
                    Text(name, style = AuraWrappedRowStyle.copy(fontSize = 14.sp, lineHeight = 18.sp), color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
                }
            }
        }
    }
}

@Composable
private fun auraWrappedFinalLines(card: WrappedBuilder.Card.Final): List<String> = listOfNotNull(
    stringResource(R.string.wrapped_final_minutes, card.minutes.toString()),
    card.topArtist?.let { stringResource(R.string.wrapped_final_artist, it) },
    card.topSong?.let { stringResource(R.string.wrapped_final_song, it) },
    card.topGenre?.let { stringResource(R.string.wrapped_final_genre, it) },
    stringResource(R.string.wrapped_final_personality, stringResource(auraPersonalityName(card.personality))),
)

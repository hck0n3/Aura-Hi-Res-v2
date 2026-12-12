package iad1tya.echo.music.ui.newui

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.StatsFormat
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.stats.WrappedHub
import iad1tya.echo.music.ui.screens.playlist.rememberSongPreviewController
import iad1tya.echo.music.ui.theme.ensureLegibleOn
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
    var muted by rememberSaveable { mutableStateOf(false) }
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
    // The mini player stays under the stories: if the user's own music starts again there (paused → playing), the stories
    // give way: the preview stops, the stories turn muted and nothing pauses that music again until the user unmutes.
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
    val turning = timed && pagerState.isScrollInProgress
    LaunchedEffect(timed, settledPage, held, away, turning) {
        if (!timed) return@LaunchedEffect
        if (clockPage != settledPage) {
            clockPage = settledPage
            clock.snapTo(0f)
            clockDone = false
        }
        if (held || away || turning) return@LaunchedEffect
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
        Column(
            modifier = Modifier
                .width(storyWidth)
                .fillMaxHeight()
                .align(Alignment.TopCenter),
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
                                .background(AuraPalette.TrackEmpty)
                                // The clock is read here and nowhere else: a running card redraws its segment only.
                                .drawBehind {
                                    val filled = when {
                                        !timed -> if (index <= pagerState.currentPage) 1f else 0f
                                        index < clockPage -> 1f
                                        index == clockPage -> clock.value
                                        else -> 0f
                                    }
                                    val w = size.width * filled
                                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                                    drawRect(AuraPalette.Teal, topLeft = Offset(x, 0f), size = Size(w, size.height))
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
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
                AuraWrappedShareButton(
                    spec = auraWrappedShareSpec(cards[pagerState.currentPage], period, summary, photos),
                    pill = false,
                )
                AuraIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    onClick = ::close,
                    size = 22.dp,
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
                    val appear by animateFloatAsState(
                        targetValue = if (settled) 1f else 0f,
                        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420),
                        label = "wrappedCard",
                    )
                    val card = cards[page]
                    val art = auraWrappedArt(card, summary, photos)
                    // The card's own colours, from its artwork; the three Aura accents in turn while it has none.
                    val colors = rememberAuraWrappedColors(if (art?.circle == true) art.url else art?.coverUrl)
                    val fade = if (reducedMotion) snap<Color>() else tween(durationMillis = 600)
                    val tint by animateColorAsState(colors?.accentSeed ?: auraWrappedTint(page), fade, label = "wrappedTint")
                    val glow by animateColorAsState(colors?.coverSecondary ?: Color.Transparent, fade, label = "wrappedGlow")
                    // The charts' ink: the card's own colour, made readable on the dark ground.
                    val ground = AuraPalette.Ground
                    val ink = remember(colors?.accentSeed, page, ground) { ensureLegibleOn(colors?.accentSeed ?: auraWrappedTint(page), ground) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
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
                        AuraWrappedBackdrop(url = art?.url, alpha = 0.34f, tint = tint, glow = glow)
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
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
                                    accent = ink,
                                )
                            }
                        }
                    }
                }
            }
            // The song that is sounding, named. Its room is kept while none is, so the card above does not jump; the id is
            // read inside it, so a new song redraws that line and not the stories.
            if (hasPreview) AuraWrappedSounding { WrappedHub.songNamed(summary, preview.currentPreviewId.takeUnless { muted }) }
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

/** A card's figure: the minutes, the share, the hour. */
private val AuraWrappedHuge: androidx.compose.ui.text.TextStyle
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = AuraType.ScreenTitle.copy(fontSize = 64.sp, lineHeight = 68.sp)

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
private fun AuraWrappedSounding(sounding: () -> ListeningStats.Entry?) {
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
                tint = AuraPalette.Teal,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = listOfNotNull(song.name, song.subtitle?.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGround,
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

/** The three Aura accents in turn, one per card: the tint of the backdrop of a card whose artwork has no colours (yet). */
private fun auraWrappedTint(page: Int): Color = when (page % 3) {
    0 -> AuraPalette.Violet
    1 -> AuraPalette.Teal
    else -> AuraPalette.Blue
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

/** Fades and slides [content] in when its card settles, [order] steps after the first. Finite; snaps with reduced motion. */
@Composable
private fun AuraWrappedIn(order: Int, settled: Boolean, reducedMotion: Boolean, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(
        targetValue = if (settled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 380, delayMillis = 90 * order),
        label = "wrappedIn",
    )
    Box(
        Modifier.graphicsLayer {
            alpha = shown
            translationY = (1f - shown) * 24.dp.toPx()
        },
    ) { content() }
}

/** The card's big artwork, growing into place when the card settles. */
@Composable
private fun AuraWrappedHeroArt(art: AuraWrappedArt, size: Dp, settled: Boolean, reducedMotion: Boolean) {
    val grown by animateFloatAsState(
        targetValue = if (settled) 1f else 0.82f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 600),
        label = "wrappedArt",
    )
    AuraCover(
        thumbnailUrl = art.url,
        size = size,
        seed = art.seed,
        shape = if (art.circle) CircleShape else AuraShapes.Artwork,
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
    accent: Color,
) {
    // Owner 2026-12-06 (row 964: «muy repetitivo y aburrido y simple»): every card has a picture of its own — a collage,
    // a chart, a clock, a podium, a calendar — beside its words on a wide window. The charts grow once, after the words,
    // when the card settles (finite, none with reduced motion), read only where they are drawn.
    val grown by animateFloatAsState(
        targetValue = if (settled) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 900, delayMillis = 240),
        label = "wrappedChart",
    )
    val progress = { grown }
    val align = if (twoColumns) TextAlign.Start else TextAlign.Center
    val locale = Locale.getDefault()
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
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
                                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFaces(artists, photos, size = 72.dp) }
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
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedHeroArt(AuraWrappedArt(card.song.thumbnailUrl, card.song.id, circle = false), artSize, settled, reducedMotion)
                        }
                    },
                    words = {
                        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        AuraWrappedIn(2, settled, reducedMotion) {
                            Text(text = time, style = AuraWrappedHuge, color = AuraPalette.OnGround, textAlign = align)
                        }
                        AuraWrappedIn(3, settled, reducedMotion) {
                            Text(text = texts.headline, style = AuraType.SheetTitle, color = AuraPalette.OnGround, textAlign = align)
                        }
                        texts.details.drop(1).forEachIndexed { i, detail ->
                            AuraWrappedIn(4 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.Minutes -> {
                // The number counts up once, when the card settles.
                val counted by animateFloatAsState(
                    targetValue = if (settled) card.minutes.toFloat() else 0f,
                    animationSpec = if (reducedMotion) snap() else tween(durationMillis = 1200),
                    label = "wrappedMinutes",
                )
                val shown = counted.toInt()
                val timeline = remember(period, summary) { WrappedBuilder.timeline(period, summary) }
                val peak = timeline.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0L }?.index ?: -1
                val change = WrappedBuilder.changePercent(card.minutes, card.previousMinutes)
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedStoryLabel(stringResource(R.string.wrapped_minutes_title), align)
                        }
                        AuraWrappedFigure(pluralStringResource(R.plurals.wrapped_minutes, shown, shown), align)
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
                            AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedPill(text, accent) }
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
                                    AuraWrappedBars(timeline, peak, accent, height = 64.dp, progress = progress, labels = labels)
                                    if (months) {
                                        val name = remember(peak, locale) {
                                            java.time.Month.of(peak + 1).getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
                                        }
                                        AuraWrappedStoryDetail(stringResource(R.string.wrapped_minutes_peak_month, name), align)
                                    }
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
                    words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                )
            }

            is WrappedBuilder.Card.TopHour -> {
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedClock(summary.playTimeByHour, card.hour, accent, size = artSize * 1.2f, progress = progress) {
                                Icon(
                                    painter = painterResource(if (card.hour >= 21 || card.hour < 5) R.drawable.bedtime else R.drawable.music_note),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(artSize * 0.2f),
                                )
                            }
                        }
                    },
                    words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                )
            }

            is WrappedBuilder.Card.TopArtists -> {
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(stringResource(R.string.wrapped_top_artists), align) }
                    },
                    visual = { AuraWrappedPodium(card.entries.take(3), photos, accent, artSize, settled, reducedMotion, progress) },
                    words = {
                        AuraWrappedRankRows(
                            entries = card.entries.drop(3),
                            firstRank = 4,
                            summary = summary,
                            photos = photos,
                            genres = false,
                            circle = true,
                            inks = emptyList(),
                            firstOrder = 4,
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
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(stringResource(R.string.wrapped_top_songs), align) }
                    },
                    // On one column the rows carry the covers; on two, the #1's cover large beside them.
                    visual = {
                        if (twoColumns) {
                            auraWrappedArt(card, summary, photos)?.let { art ->
                                AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize, settled, reducedMotion) }
                            }
                        }
                    },
                    words = {
                        // A countdown: the fifth comes in first and the number one last.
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
                    },
                )
            }

            is WrappedBuilder.Card.TopAlbums -> {
                val entries = card.entries
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(stringResource(R.string.wrapped_top_albums), align) }
                    },
                    visual = { AuraWrappedAlbumCollage(entries, artSize, settled, reducedMotion) },
                    words = {
                        entries.firstOrNull()?.let { top ->
                            AuraWrappedIn(6, settled, reducedMotion) {
                                Column(horizontalAlignment = if (twoColumns) Alignment.Start else Alignment.CenterHorizontally) {
                                    Text(top.name, style = AuraType.SheetTitle, color = AuraPalette.OnGround, textAlign = align, maxLines = 2, overflow = AuraDefaultOverflow)
                                    val line = listOfNotNull(top.subtitle?.takeIf { it.isNotBlank() }, StatsFormat.hoursMinutes(top.playTimeMs)).joinToString(" · ")
                                    Text(line, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, textAlign = align, maxLines = 1, overflow = AuraDefaultOverflow)
                                }
                            }
                        }
                        entries.drop(1).forEachIndexed { i, entry ->
                            AuraWrappedIn(7 + i, settled, reducedMotion) {
                                AuraWrappedRankLine(
                                    rank = i + 2,
                                    text = entry.name,
                                    detail = entry.subtitle?.takeIf { it.isNotBlank() },
                                    time = StatsFormat.hoursMinutes(entry.playTimeMs),
                                    accent = accent,
                                )
                            }
                        }
                    },
                )
            }

            is WrappedBuilder.Card.TopGenres -> {
                val entries = card.entries
                val total = entries.sumOf { it.playTimeMs }.coerceAtLeast(1L)
                val inks = auraWrappedSteps(accent, entries.size)
                AuraWrappedSplit(
                    twoColumns,
                    header = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(stringResource(R.string.wrapped_top_genres), align) }
                    },
                    visual = {
                        if (twoColumns) {
                            entries.firstOrNull()?.let { top ->
                                AuraWrappedIn(1, settled, reducedMotion) {
                                    AuraGenreArt(art = GenreArt.pick(summary.genreCovers[top.key].orEmpty(), null, top.name), size = artSize * 0.8f, seed = top.key)
                                }
                            }
                        }
                        AuraWrappedIn(1, settled, reducedMotion) {
                            AuraWrappedSegments(entries.mapIndexed { i, e -> e.playTimeMs.toFloat() / total to inks[i] }, height = 14.dp, progress = progress)
                        }
                    },
                    words = {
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
                    },
                )
            }

            is WrappedBuilder.Card.ArtistShare -> {
                val ring = artSize * 1.05f
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedRing(listOf(card.percent / 100f to accent), size = ring, stroke = 12.dp, progress = progress) {
                                auraWrappedArt(card, summary, photos)?.let { art -> AuraWrappedHeroArt(art, ring * 0.74f, settled, reducedMotion) }
                            }
                        }
                    },
                    words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                )
            }

            is WrappedBuilder.Card.MostRepeated -> {
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        auraWrappedArt(card, summary, photos)?.let { art ->
                            AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize, settled, reducedMotion) }
                        }
                    },
                    words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                )
            }

            is WrappedBuilder.Card.NewArtists -> {
                val found = summary.newArtists.take(WrappedHub.NEW_ARTISTS_SHOWN)
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        if (found.size >= 2) {
                            AuraWrappedFaceGrid(found, photos, artSize, accent, settled, reducedMotion)
                        } else {
                            auraWrappedArt(card, summary, photos)?.let { art ->
                                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize, settled, reducedMotion) }
                            }
                        }
                    },
                    words = { AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion, align) },
                )
            }

            is WrappedBuilder.Card.TopDay -> {
                val texts = auraWrappedTexts(card, period)!!
                val played = remember(summary) { summary.topDaySongs.take(3).mapNotNull { summary.listedSongs[it] } }
                AuraWrappedSplit(
                    twoColumns,
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedDaySheet(card.day.day, accent, width = artSize * 0.75f) }
                        if (played.isNotEmpty()) {
                            AuraWrappedIn(1, settled, reducedMotion) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    played.forEach { song ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(artSize * 0.3f)) {
                                            AuraCover(thumbnailUrl = song.thumbnailUrl, size = artSize * 0.3f, seed = song.id)
                                            Text(
                                                text = song.name,
                                                style = AuraType.Technical,
                                                color = AuraPalette.OnGroundMuted,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                overflow = AuraDefaultOverflow,
                                                modifier = Modifier.padding(top = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    words = {
                        AuraWrappedIn(2, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        AuraWrappedIn(3, settled, reducedMotion) { AuraWrappedStoryHeadline(texts.headline, align) }
                        texts.details.forEachIndexed { i, detail ->
                            AuraWrappedIn(4 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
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
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) {
                            AuraWrappedRing(
                                segments = parts.map { it.second / 100f to auraWrappedSoundInk(it.first) },
                                size = artSize,
                                stroke = 18.dp,
                                progress = progress,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.graphic_eq),
                                    contentDescription = null,
                                    tint = AuraPalette.OnGround,
                                    modifier = Modifier.size(artSize * 0.28f),
                                )
                            }
                        }
                    },
                    words = {
                        AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
                        // Each source once, as the ring's legend (the shared picture writes the same lines).
                        parts.forEachIndexed { i, (label, percent) ->
                            AuraWrappedIn(2 + i, settled, reducedMotion) {
                                AuraWrappedLegend(stringResource(R.string.wrapped_sound_line, stringResource(label), percent), auraWrappedSoundInk(label))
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
                    visual = {
                        AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedEmblem(card.personality, accent, artSize * 0.62f) }
                    },
                    words = {
                        AuraWrappedTextBlock(texts, settled, reducedMotion, align)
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
                    },
                )
            }

            is WrappedBuilder.Card.Final -> {
                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFinal(card, period, summary, photos, twoColumns, accent) }
            }
        }
    }
}

/** Widest the words and charts of a one-column card get (a tablet held upright, an unfolded foldable). */
private val AURA_WRAPPED_COLUMN_MAX = 560.dp

/** From this width, on a window wider than tall (a TV, a tablet or a phone on its side), a card's picture sits beside its words. */
private val AURA_WRAPPED_TWO_COLUMNS_MIN = 720.dp

/**
 * A card's parts: on one column [header], [visual] and [words] one under the other, centred; on two ([twoColumns], and a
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
            horizontalAlignment = if (twoColumns) Alignment.Start else Alignment.CenterHorizontally,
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
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .widthIn(max = cap)
            .aspectRatio(1f)
            .clip(AuraShapes.Card),
    ) {
        val cell = (maxWidth - gap * (n - 1)) / n
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (col in 0 until n) {
                        val song = songs[row * n + col]
                        AuraWrappedIn(row * n + col, settled, reducedMotion) {
                            AuraCover(thumbnailUrl = song.thumbnailUrl, size = cell, seed = song.id)
                        }
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, AuraPalette.Ground.copy(alpha = 0.82f)))),
        )
        Text(
            text = auraWrappedPeriodLabel(period),
            style = label.copy(fontSize = label.fontSize * shrink, lineHeight = label.lineHeight * shrink),
            color = AuraPalette.OnGround,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** A short line on a soft pill of [accent] (the minutes against the period before). */
@Composable
private fun AuraWrappedPill(text: String, accent: Color) {
    Text(
        text = text,
        style = AuraType.Chip,
        color = accent,
        modifier = Modifier
            .clip(AuraShapes.Pill)
            .background(accent.copy(alpha = 0.16f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** The minutes card's numbers, two by two: each figure large over its name. */
@Composable
private fun AuraWrappedStats(stats: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        stats.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { (value, name) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(AuraShapes.Card)
                            .background(AuraPalette.OnGround.copy(alpha = 0.08f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(value, style = AuraType.ContentSection, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
                        Text(name, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
                    }
                }
            }
        }
    }
}

/**
 * The top three artists on a podium — second, first, third — each over a step as tall as their time against the #1's;
 * the third comes in first and the #1 last.
 */
@Composable
private fun AuraWrappedPodium(
    top: List<ListeningStats.Entry>,
    photos: Map<String, String>,
    accent: Color,
    artSize: Dp,
    settled: Boolean,
    reducedMotion: Boolean,
    progress: () -> Float,
) {
    if (top.isEmpty()) return
    val most = top.first().playTimeMs.coerceAtLeast(1L)
    val order = listOfNotNull(1.takeIf { top.size > 1 }, 0, 2.takeIf { top.size > 2 })
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth(),
    ) {
        for (index in order) {
            val entry = top[index]
            val first = index == 0
            val step = artSize * 0.5f * (entry.playTimeMs.toFloat() / most).coerceIn(0.36f, 1f)
            AuraWrappedIn(3 - index, settled, reducedMotion) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(artSize * 0.52f),
                ) {
                    AuraCover(
                        thumbnailUrl = photos[entry.id],
                        size = if (first) artSize * 0.5f else artSize * 0.36f,
                        seed = entry.id,
                        shape = CircleShape,
                    )
                    Text(
                        text = entry.name,
                        style = AuraType.RowTitle,
                        color = AuraPalette.OnGround,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                    )
                    Text(
                        text = StatsFormat.hoursMinutes(entry.playTimeMs),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(step)
                            .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                            .background(AuraPalette.TrackEmpty)
                            .drawBehind {
                                val h = size.height * progress().coerceIn(0f, 1f)
                                drawRect(
                                    color = if (first) accent else accent.copy(alpha = 0.40f),
                                    topLeft = Offset(0f, size.height - h),
                                    size = Size(size.width, h),
                                )
                            },
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = AuraType.ContentSection,
                            color = if (first) AuraPalette.OnAccent else AuraPalette.OnGround,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A ranked song with a bar as long as its time against the #1's, and how many times and how long it played. */
@Composable
private fun AuraWrappedSongBar(
    rank: Int,
    entry: ListeningStats.Entry,
    fraction: Float,
    big: Boolean,
    accent: Color,
    progress: () -> Float,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$rank",
            style = AuraType.ContentSection,
            color = if (rank == 1) accent else AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.width(28.dp),
        )
        AuraCover(thumbnailUrl = entry.thumbnailUrl, size = if (big) 64.dp else 44.dp, seed = entry.id)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text(entry.name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = if (big) 2 else 1, overflow = AuraDefaultOverflow)
            AuraWrappedMeter(fraction, if (rank == 1) accent else accent.copy(alpha = 0.5f), progress)
            val times = pluralStringResource(R.plurals.wrapped_repeat_times, entry.plays, entry.plays)
            Text(
                text = listOfNotNull(entry.subtitle?.takeIf { it.isNotBlank() }, times, StatsFormat.hoursMinutes(entry.playTimeMs)).joinToString(" · "),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** The top albums as a collage: the #1 large, the next four in a square beside it, each with its number. */
@Composable
private fun AuraWrappedAlbumCollage(entries: List<ListeningStats.Entry>, artSize: Dp, settled: Boolean, reducedMotion: Boolean) {
    val big = artSize * 0.8f
    val gap = 8.dp
    val small = (big - gap) / 2
    Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
        entries.firstOrNull()?.let { top ->
            AuraWrappedIn(5, settled, reducedMotion) {
                AuraWrappedHeroArt(AuraWrappedArt(top.thumbnailUrl, top.id, circle = false), big, settled, reducedMotion)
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
    Text(
        text = "$rank",
        style = AuraType.Chip,
        color = AuraPalette.OnGround,
        modifier = modifier
            .padding(6.dp)
            .clip(CircleShape)
            .background(AuraPalette.Ground.copy(alpha = 0.72f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** «2  Name · detail» on one line, and its [time] after it, never cut by a long name. */
@Composable
private fun AuraWrappedRankLine(rank: Int, text: String, detail: String?, time: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$rank", style = AuraType.CalloutTitle, color = accent, maxLines = 1, overflow = AuraDefaultOverflow)
        Text(
            text = listOfNotNull(text, detail).joinToString(" · "),
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(time, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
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

/** The discovered artists as a grid of faces (three a row) with their names; the most listened ringed in [accent]. */
@Composable
private fun AuraWrappedFaceGrid(
    artists: List<ListeningStats.Entry>,
    photos: Map<String, String>,
    artSize: Dp,
    accent: Color,
    settled: Boolean,
    reducedMotion: Boolean,
) {
    val face = artSize * 0.36f
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                                modifier = if (i == 0) Modifier.border(3.dp, accent, CircleShape) else Modifier,
                            )
                            Text(
                                text = artist.name,
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGround,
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

/** A coloured dot and a line: the sources of the music, the personality's proof. */
@Composable
private fun AuraWrappedLegend(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(text = text, style = AuraType.CalloutSubtitle, color = AuraPalette.OnGround)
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

/** One fixed colour per source, so the ring and its legend match on every card. */
@Composable
private fun auraWrappedSoundInk(label: Int): Color = when (label) {
    R.string.wrapped_sound_phone -> AuraPalette.Teal
    R.string.wrapped_sound_cloud -> AuraPalette.Violet
    else -> AuraPalette.Blue
}

/** The personality's emblem: its icon on a disc of the card's colour. */
@Composable
private fun AuraWrappedEmblem(personality: WrappedBuilder.Personality, accent: Color, size: Dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(accent, AuraPalette.Violet))),
    ) {
        Icon(
            painter = painterResource(auraPersonalityIcon(personality)),
            contentDescription = null,
            tint = AuraPalette.OnAccent,
            modifier = Modifier.size(size * 0.46f),
        )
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
private fun AuraWrappedTextBlock(texts: AuraWrappedTexts, settled: Boolean, reducedMotion: Boolean, align: TextAlign = TextAlign.Center) {
    AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, align) }
    AuraWrappedIn(2, settled, reducedMotion) {
        if (texts.figure) AuraWrappedFigure(texts.headline, align) else AuraWrappedStoryHeadline(texts.headline, align)
    }
    texts.details.forEachIndexed { i, detail ->
        AuraWrappedIn(3 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, align) }
    }
}

/**
 * A headline that opens with a figure («12345 minutos», «23 %», «22:00»): the figure large, written as the phone writes
 * numbers, and the rest under it. A headline that opens with anything else is drawn as it always was.
 */
@Composable
private fun AuraWrappedFigure(headline: String, align: TextAlign = TextAlign.Center) {
    val parts = remember(headline) { StatsFormat.figure(headline) { NumberFormat.getIntegerInstance().format(it) } }
    if (parts == null) {
        AuraWrappedStoryHeadline(headline, align)
        return
    }
    Column(horizontalAlignment = if (align == TextAlign.Start) Alignment.Start else Alignment.CenterHorizontally) {
        Text(text = parts.first, style = AuraWrappedHuge, color = AuraPalette.OnGround, textAlign = align)
        if (parts.second.isNotEmpty()) {
            Text(text = parts.second, style = AuraType.SheetTitle, color = AuraPalette.OnGround, textAlign = align)
        }
    }
}

/** Round artist photos overlapping in a row (the opening and the personality cards). */
@Composable
internal fun AuraWrappedFaces(artists: List<ListeningStats.Entry>, photos: Map<String, String>, size: Dp) {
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
                    .border(2.dp, AuraPalette.Ground, CircleShape),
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$rank",
            style = AuraType.ContentSection,
            color = rankColor,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.width(28.dp),
        )
        if (genre) {
            // Owner 2026-12-04 («los géneros no tienen portadas y me aparecieron solo cuadros vacíos»): the user's own covers.
            AuraGenreArt(art = GenreArt.pick(genreCovers, null, entry.name), size = 44.dp, seed = entry.key, decodeTo = 128)
        } else {
            AuraCover(thumbnailUrl = artUrl, size = 44.dp, seed = entry.id, shape = if (circle) CircleShape else AuraShapes.Artwork)
        }
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 2, overflow = AuraDefaultOverflow)
            val subtitle = entry.subtitle
            if (showSubtitle && !subtitle.isNullOrBlank()) {
                Text(subtitle, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
        Text(
            text = StatsFormat.hoursMinutes(entry.playTimeMs),
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

@Composable
internal fun AuraWrappedStoryLabel(text: String, align: TextAlign? = null) {
    Text(text = text, style = AuraType.CalloutTitle, color = AuraPalette.OnGroundMuted, textAlign = align)
}

@Composable
internal fun AuraWrappedStoryHeadline(text: String, align: TextAlign? = null) {
    Text(text = text, style = AuraWrappedBig, color = AuraPalette.OnGround, textAlign = align)
}

@Composable
internal fun AuraWrappedStoryDetail(text: String, align: TextAlign? = null) {
    Text(text = text, style = AuraType.CalloutSubtitle, color = AuraPalette.OnGround, textAlign = align)
}

/**
 * The summary card, a poster (row 964): the #1 artist's photo and the #1 song's cover, the period, the top five artists
 * and songs side by side, the minutes, the genre and the personality; then «Compartir como imagen» and its note. The shared
 * picture keeps the same lines as before ([auraWrappedFinalLines]).
 */
@Composable
private fun AuraWrappedFinal(
    card: WrappedBuilder.Card.Final,
    period: WrappedBuilder.Period,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
    twoColumns: Boolean,
    accent: Color,
) {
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
    val share: @Composable () -> Unit = {
        AuraWrappedShareButton(spec = auraWrappedShareSpec(card, period, summary, photos), pill = true)
        AuraWrappedStoryDetail(stringResource(R.string.wrapped_share_note))
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            topArtist?.let { AuraCover(thumbnailUrl = photos[it.id], size = 72.dp, seed = it.id, shape = CircleShape) }
            topSong?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = 72.dp, seed = it.id) }
            Column(Modifier.weight(1f)) {
                AuraWrappedStoryLabel(auraWrappedPeriodTitle(period))
                AuraWrappedStoryHeadline(auraWrappedPeriodLabel(period))
            }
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

/** One column of the poster: its name, then the names numbered from 1. */
@Composable
private fun AuraWrappedPosterList(title: String, names: List<String>, accent: Color, modifier: Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        Text(title, style = AuraType.CalloutTitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
        names.forEachIndexed { i, name ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${i + 1}", style = AuraType.RowTitle, color = accent, maxLines = 1, overflow = AuraDefaultOverflow)
                Text(name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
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

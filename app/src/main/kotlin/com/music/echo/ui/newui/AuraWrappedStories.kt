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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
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
import iad1tya.echo.music.ui.utils.isWideLayoutWindow
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberReducedMotion
import java.text.NumberFormat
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
 * in when it settles; on a wide window the story keeps a phone-like column in the middle and the artwork fills the sides.
 *
 * LOOK (owner 2026-12-05: «está muy básico, no lo siento pro, inspírate de Spotify»). Each card takes its colours from its
 * own artwork, its figure is written large, the cards that are not a list are centred, and the song that is sounding is
 * named under the card. On a phone the card's segment fills while the card is read and the next one comes by itself;
 * a finger resting on the card holds it.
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
 * [fitToRoom] (the TV, registry row ROWL3A): a remote cannot scroll a card, so the artwork takes the short window's size
 * and a card still taller than its room is drawn smaller, whole, instead of cut. The phone keeps the scroll.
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
        if (wide) {
            // The sides of a wide window: the settled card's artwork, dimmer than the card itself. Static.
            AuraWrappedBackdrop(url = auraWrappedArt(cards[settledPage], summary, photos)?.url, alpha = 0.22f)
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
private val AuraWrappedHuge = AuraType.ScreenTitle.copy(fontSize = 64.sp, lineHeight = 68.sp)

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

/** Widest a story gets on a tablet or an unfolded foldable: a phone-like column in the middle of the window. */
internal val AURA_WRAPPED_STORY_MAX_WIDTH = 520.dp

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
        is WrappedBuilder.Card.Minutes, is WrappedBuilder.Card.TopDay,
        is WrappedBuilder.Card.TopWeekday, is WrappedBuilder.Card.TopHour -> cover(topSong)
    }
}

/**
 * A static full-bleed artwork under a fixed gradient: the card reads on any cover, and nothing is drawn per frame. [tint]
 * comes down from one top corner and [glow] (the artwork's second colour; transparent = none) from the other.
 */
@Composable
private fun AuraWrappedBackdrop(url: String?, alpha: Float, tint: Color = AuraPalette.Violet, glow: Color = Color.Transparent) {
    Box(Modifier.fillMaxSize()) {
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
        listOf(stringResource(R.string.wrapped_new_artists_detail, card.count, card.first.name)),
        figure = true,
    )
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
) {
    // A list reads from its edge, as does the summary with its button; every other card is centred on its figure.
    val centred = when (card) {
        is WrappedBuilder.Card.TopArtists, is WrappedBuilder.Card.TopSongs, is WrappedBuilder.Card.TopAlbums,
        is WrappedBuilder.Card.TopGenres, is WrappedBuilder.Card.Final -> false
        else -> true
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        when (card) {
            WrappedBuilder.Card.Intro -> {
                val artists = summary.topArtists.take(WrappedBuilder.CARD_TOP)
                if (artists.isNotEmpty()) {
                    AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFaces(artists, photos, size = 72.dp) }
                }
                AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion)
            }

            is WrappedBuilder.Card.Minutes -> {
                auraWrappedArt(card, summary, photos)?.let { art ->
                    AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize, settled, reducedMotion) }
                }
                // The number counts up once, when the card settles.
                val counted by animateFloatAsState(
                    targetValue = if (settled) card.minutes.toFloat() else 0f,
                    animationSpec = if (reducedMotion) snap() else tween(durationMillis = 1200),
                    label = "wrappedMinutes",
                )
                val shown = counted.toInt()
                AuraWrappedIn(1, settled, reducedMotion) {
                    AuraWrappedStoryLabel(stringResource(R.string.wrapped_minutes_title), TextAlign.Center)
                }
                AuraWrappedFigure(pluralStringResource(R.plurals.wrapped_minutes, shown, shown))
                AuraWrappedIn(2, settled, reducedMotion) {
                    AuraWrappedStoryDetail(
                        stringResource(R.string.wrapped_minutes_detail, card.plays, card.listeningDays, card.songs, card.artists),
                        TextAlign.Center,
                    )
                }
            }

            is WrappedBuilder.Card.TopArtists, is WrappedBuilder.Card.TopSongs,
            is WrappedBuilder.Card.TopAlbums, is WrappedBuilder.Card.TopGenres -> {
                val (title, entries) = auraWrappedListTitle(card)!!
                val circle = card is WrappedBuilder.Card.TopArtists
                val genres = card is WrappedBuilder.Card.TopGenres
                // Genres have no artwork of their own: the backdrop carries the #1 artist, the rows the user's own covers.
                val art = if (genres) null else auraWrappedArt(card, summary, photos)
                AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedStoryLabel(title) }
                if (art != null) {
                    AuraWrappedIn(1, settled, reducedMotion) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AuraWrappedHeroArt(art, artSize * 0.7f, settled, reducedMotion)
                            entries.firstOrNull()?.let { top ->
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "1",
                                        style = AuraWrappedBig,
                                        color = AuraPalette.Teal,
                                        maxLines = 1,
                                        overflow = AuraDefaultOverflow,
                                    )
                                    Text(top.name, style = AuraType.SheetTitle, color = AuraPalette.OnGround, maxLines = 2, overflow = AuraDefaultOverflow)
                                    Text(
                                        text = StatsFormat.hoursMinutes(top.playTimeMs),
                                        style = AuraType.RowSubtitle,
                                        color = AuraPalette.OnGroundMuted,
                                        maxLines = 1,
                                        overflow = AuraDefaultOverflow,
                                    )
                                }
                            }
                        }
                    }
                }
                val rows = if (art != null) entries.drop(1) else entries
                val firstRank = if (art != null) 2 else 1
                rows.forEachIndexed { i, entry ->
                    AuraWrappedIn(2 + i, settled, reducedMotion) {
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
                            showSubtitle = card is WrappedBuilder.Card.TopSongs || card is WrappedBuilder.Card.TopAlbums,
                            genreCovers = if (genres) summary.genreCovers[entry.key].orEmpty() else emptyList(),
                        )
                    }
                }
            }

            is WrappedBuilder.Card.NewArtists, is WrappedBuilder.Card.ArtistShare, is WrappedBuilder.Card.MostRepeated -> {
                auraWrappedArt(card, summary, photos)?.let { art ->
                    AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize, settled, reducedMotion) }
                }
                AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion)
            }

            is WrappedBuilder.Card.TopDay, is WrappedBuilder.Card.TopWeekday, is WrappedBuilder.Card.TopHour -> {
                auraWrappedArt(card, summary, photos)?.let { art ->
                    AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedHeroArt(art, artSize * 0.8f, settled, reducedMotion) }
                }
                AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion)
            }

            is WrappedBuilder.Card.LongestStreak, is WrappedBuilder.Card.PersonalityLine -> {
                val artists = summary.topArtists.take(3)
                if (artists.isNotEmpty()) {
                    AuraWrappedIn(0, settled, reducedMotion) { AuraWrappedFaces(artists, photos, size = 64.dp) }
                }
                if (card is WrappedBuilder.Card.PersonalityLine) {
                    AuraWrappedIn(0, settled, reducedMotion) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(AuraPalette.PlayButtonGradient),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.auto_awesome),
                                contentDescription = null,
                                tint = AuraPalette.OnAccent,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
                AuraWrappedTextBlock(auraWrappedTexts(card, period)!!, settled, reducedMotion)
            }

            is WrappedBuilder.Card.Final -> {
                val topArtist = summary.topArtists.firstOrNull()
                val topSong = summary.topSongs.firstOrNull()
                AuraWrappedIn(0, settled, reducedMotion) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        topArtist?.let { AuraCover(thumbnailUrl = photos[it.id], size = 96.dp, seed = it.id, shape = CircleShape) }
                        topSong?.let { AuraCover(thumbnailUrl = it.thumbnailUrl, size = 96.dp, seed = it.id) }
                    }
                }
                AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedFinal(card, period, summary, photos) }
            }
        }
    }
}

@Composable
private fun AuraWrappedTextBlock(texts: AuraWrappedTexts, settled: Boolean, reducedMotion: Boolean) {
    AuraWrappedIn(1, settled, reducedMotion) { AuraWrappedStoryLabel(texts.label, TextAlign.Center) }
    AuraWrappedIn(2, settled, reducedMotion) {
        if (texts.figure) AuraWrappedFigure(texts.headline) else AuraWrappedStoryHeadline(texts.headline, TextAlign.Center)
    }
    texts.details.forEachIndexed { i, detail ->
        AuraWrappedIn(3 + i, settled, reducedMotion) { AuraWrappedStoryDetail(detail, TextAlign.Center) }
    }
}

/**
 * A headline that opens with a figure («12345 minutos», «23 %», «22:00»): the figure large, written as the phone writes
 * numbers, and the rest under it. A headline that opens with anything else is drawn as it always was.
 */
@Composable
private fun AuraWrappedFigure(headline: String) {
    val parts = remember(headline) { StatsFormat.figure(headline) { NumberFormat.getIntegerInstance().format(it) } }
    if (parts == null) {
        AuraWrappedStoryHeadline(headline, TextAlign.Center)
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = parts.first, style = AuraWrappedHuge, color = AuraPalette.OnGround, textAlign = TextAlign.Center)
        if (parts.second.isNotEmpty()) {
            Text(text = parts.second, style = AuraType.SheetTitle, color = AuraPalette.OnGround, textAlign = TextAlign.Center)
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
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "$rank",
            style = AuraType.ContentSection,
            color = AuraPalette.Teal,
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

/** The summary card: the same lines as before plus «Compartir como imagen» and its note. */
@Composable
private fun AuraWrappedFinal(
    card: WrappedBuilder.Card.Final,
    period: WrappedBuilder.Period,
    summary: ListeningStats.Summary,
    photos: Map<String, String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        AuraWrappedStoryLabel(auraWrappedPeriodTitle(period))
        AuraWrappedStoryHeadline(auraWrappedPeriodLabel(period))
        auraWrappedFinalLines(card).forEach { AuraWrappedStoryDetail(it) }
        Spacer(Modifier.height(4.dp))
        AuraWrappedShareButton(spec = auraWrappedShareSpec(card, period, summary, photos), pill = true)
        AuraWrappedStoryDetail(stringResource(R.string.wrapped_share_note))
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

package iad1tya.echo.music.ui.tv

import android.content.Context
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.newui.AuraBloomEntry
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraGeneratedCover
import iad1tya.echo.music.ui.newui.AuraCoverFocus
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraInternetProof
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.auraGroundBrush
import iad1tya.echo.music.ui.newui.auraLargeFrame
import iad1tya.echo.music.ui.newui.auraListArt
import iad1tya.echo.music.ui.newui.auraSeenKeys
import iad1tya.echo.music.ui.newui.auraListArtOver
import iad1tya.echo.music.ui.newui.auraListArtStored
import iad1tya.echo.music.ui.newui.rememberAuraListArtWhole
import iad1tya.echo.music.ui.newui.bloomLobeColors
import iad1tya.echo.music.ui.newui.bloomLobeGeometry
import iad1tya.echo.music.ui.newui.extractAuraBloom
import iad1tya.echo.music.ui.player.rememberSongCover
import iad1tya.echo.music.ui.player.wantsSongCover
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import iad1tya.echo.music.utils.PrefsBridge
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// The building blocks of every TV screen. Each control draws its own D-pad focus state (white outline or white fill, and a
// small pop), so the remote always shows where it is. Clicks are the caller's own lambdas: the caller logs its tap.

/** What a card shows. [round] = an artist (circle, centred text), like the reference. */
@Immutable
internal data class TvTile(
    val key: String,
    val title: String,
    val subtitle: String?,
    val artworkUrl: String?,
    val round: Boolean = false,
    /** Longer text the Inicio hero shows under the title when this card is focused. */
    val description: String? = null,
    /**
     * A place with no artwork of its own (Me gusta, Descargado, Mi top…): the phone draws its glyph, so the TV draws it too, on
     * a dark plate. Only used while [artworkUrl] is null; never the pastel placeholder.
     */
    val icon: ImageVector? = null,
    /** A list YouTube Music or Aura made: its generated cover (registry 961); [artworkUrl] stays the real artwork. */
    val generated: AuraGeneratedCover? = null,
    /** Row 1236: [artworkUrl] is a list's own picture (YouTube's 2×2 collage drawn as its first cover). */
    val listArt: Boolean = false,
    /** Row 997: a YouTube Music artist, whose monthly listeners [TvCard] writes under the name (none: no line). */
    val artist: com.music.innertube.models.ArtistItem? = null,
    /** Row 2380: the song of this card, whose cover stands in for a frame of its video. */
    val song: MediaMetadata? = null,
    /** Row 2380: a card of a videos shelf: its video's own frame. */
    val ownFrame: Boolean = false,
)

/**
 * A square (or round) card: artwork, title and one line under it. Focused, the artwork gets the white outline and the card
 * grows a little. [onFocused] lets a screen move its backdrop to this card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvCard(
    tile: TvTile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = if (LocalTvLargeCards.current) TvLargeCardWidth else TvCardWidth,
    onLongClick: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    active: Boolean = false,
    memory: TvFocusMemory? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val large = LocalTvLargeCards.current
    val shape: Shape = if (tile.round) CircleShape else if (large) TvPosterShape else TvShapes.Card
    Column(
        horizontalAlignment = if (tile.round) Alignment.CenterHorizontally else Alignment.Start,
        modifier = modifier
            .width(width)
            .tvFocusScale(focused)
            .tvRemembered(memory, tile.key)
            .onFocusChanged { state ->
                if (state.isFocused != focused) {
                    focused = state.isFocused
                    if (state.isFocused) {
                        memory?.key = tile.key
                        onFocused?.invoke()
                    }
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        Box {
            if (tile.artworkUrl == null && tile.icon != null) {
                TvIconPlate(icon = tile.icon, size = width, shape = shape)
            } else {
                AuraCover(
                    thumbnailUrl = tile.artworkUrl,
                    size = width,
                    seed = tile.key,
                    shape = shape,
                    decodeTo = if (large) TV_LARGE_CARD_DECODE_PX else TV_CARD_DECODE_PX,
                    generated = tile.generated,
                    listArt = tile.listArt,
                    song = tile.song,
                    ownFrame = tile.ownFrame,
                )
            }
            // The white outline fades in with the pop (TV_FOCUS_ANIM_MS), read in the layer: no recomposition per frame.
            val outline = animateFloatAsState(
                targetValue = if (focused || active) 1f else 0f,
                animationSpec = tween(TV_FOCUS_ANIM_MS),
                label = "tvCardOutline",
            )
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = outline.value }
                    .border(
                        width = 3.dp,
                        color = if (focused) TvColors.FocusOutline else AuraPalette.Teal,
                        shape = shape,
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        val align = if (tile.round) TextAlign.Center else TextAlign.Start
        if (large) {
            TvFitText(tile.title, TvType.CardTitle, Modifier.fillMaxWidth().height(TvLargeCardTitleHeight), lines = 3, align = align)
        }
        // Row 997: an artist's line is always laid out, so the row does not jump when its count arrives.
        val subtitle = tile.artist?.let { iad1tya.echo.music.utils.rememberArtistMonthlyListeners(it).orEmpty() } ?: tile.subtitle
        if (large) {
            TvFitText(
                text = subtitle.orEmpty(),
                style = TvType.CardSubtitle.copy(fontSize = 12.sp),
                color = TvColors.OnGroundMuted,
                min = 8.sp,
                align = if (tile.round) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth().height(16.dp),
            )
        } else {
            // The whole name, never «…»: up to three lines that shrink together, in one height for every card of the row.
            Column(Modifier.fillMaxWidth().height(TvCardTextHeight)) {
                TvFitText(tile.title, TvType.CardTitle, Modifier.fillMaxWidth().heightIn(max = TvLargeCardTitleHeight), min = 8.sp, lines = 3, align = align)
                if (!subtitle.isNullOrBlank()) {
                    TvFitText(
                        text = subtitle,
                        style = TvType.CardSubtitle,
                        color = TvColors.OnGroundMuted,
                        min = 8.sp,
                        lines = 2,
                        align = align,
                        modifier = Modifier.fillMaxWidth().heightIn(max = TvCardTextHeight - TvLargeCardTitleHeight),
                    )
                }
            }
        }
    }
}

/** The square of a card with no artwork: the place's glyph in the accent on the raised dark grey (no pastel, no image). */
@Composable
internal fun TvIconPlate(icon: ImageVector, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(TvColors.GroundRaised),
    ) {
        Icon(icon, contentDescription = null, tint = AuraPalette.Teal, modifier = Modifier.size(size * 0.34f))
    }
}

/**
 * A titled shelf: one horizontal row of cards. The row remembers the card the remote left from and comes back to it
 * ([focusRestorer]), so Up/Down across shelves never resets the place in each one. [onPlayAll]: the round «Reproducir todo»
 * beside the title, as on the Aura shelf header (the caller's own call and tap).
 */
@Composable
internal fun TvShelf(
    title: String?,
    modifier: Modifier = Modifier,
    onPlayAll: (() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, bottom = 12.dp),
            ) {
                TvFitText(
                    text = title,
                    style = TvType.Shelf,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onPlayAll != null) {
                    TvCircleButton(
                        icon = AuraIcons.Play,
                        contentDescription = stringResource(R.string.play_all),
                        size = 32.dp,
                        active = true,
                        onClick = onPlayAll,
                    )
                }
            }
        }
        val rowState = rememberLazyListState()
        // Row 1678 (fresh review): on Inicio, the cards at least half inside the row count as shown (no-op elsewhere).
        val seen = iad1tya.echo.music.ui.newui.rememberAuraHomeSeen(rowState, { rowState.isScrollInProgress }) { rowState.auraSeenKeys() }
        if (LocalTvLargeCards.current) {
            TvLargeRow(rowState, seen, content = content)
            return@Column
        }
        TvLazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
            // Room for the focused card's pop and outline, so neither is clipped by the row.
            contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(seen)
                .focusRestorer(),
            content = content,
        )
    }
}

/** A row of large cards: always whole ones ([TvWholeSpec]), with an arrow at its end while there are more. */
@Composable
internal fun TvLargeRow(state: LazyListState, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val inset = with(LocalDensity.current) { TvLargeRowInset.toPx() }
    Box(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(inset) { TvWholeSpec(inset) }) {
            LazyRow(
                state = state,
                horizontalArrangement = Arrangement.spacedBy(TvLargeCardGap),
                contentPadding = PaddingValues(TvLargeRowInset),
                modifier = Modifier
                    .padding(horizontal = TvSpacing.Edge - TvLargeRowInset)
                    .fillMaxWidth()
                    .then(modifier)
                    .focusRestorer(),
                content = content,
            )
        }
        TvMoreHint(state, Modifier.align(Alignment.TopEnd).padding(end = 6.dp, top = TvLargeRowInset + TvLargeCardWidth / 2 - 14.dp))
    }
}

/**
 * A pill chip (Todo · Playlists · Álbumes…): white when selected, grey otherwise; the focused one gets the white outline.
 */
@Composable
internal fun TvChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            .then(if (selected) Modifier.background(TvColors.OnGround) else Modifier.tvGlass(TvShapes.Pill))
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .heightIn(min = TvControlHeight)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            text = text,
            style = TvType.Label,
            color = if (selected) TvColors.OnFocus else TvColors.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A labelled pill button (Letras, Fila de reproducción, Siguiendo…). Focused = white fill, dark content. */
@Composable
internal fun TvPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    active: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val content = when {
        focused -> TvColors.OnFocus
        active -> AuraPalette.Teal
        else -> TvColors.OnGround
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            .then(if (focused) Modifier.background(TvColors.OnGround) else Modifier.tvGlass(TvShapes.Pill))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = TvControlHeight)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(text = text, style = TvType.Label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The page's main action as a pill in Aura's accent («Reproducir», «Hablar»). Focused: a white ring around it. [active]: a white fill. */
@Composable
internal fun TvAccentPill(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .tvFocusScale(focused, 1.05f)
            .height(42.dp)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .padding(if (focused) 5.dp else 0.dp)
            .clip(TvShapes.Pill)
            .background(if (active) TvColors.OnGround else AuraPalette.Teal)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (focused) 13.dp else 18.dp)
            .fillMaxHeight(),
    ) {
        Icon(icon, contentDescription = null, tint = AuraPalette.OnAccent, modifier = Modifier.size(20.dp))
        Text(text = text, style = TvType.PlayerArtist.copy(fontSize = 16.sp), color = AuraPalette.OnAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A round icon button (shuffle, add to queue…). Focused = white fill, dark glyph. */
@Composable
internal fun TvCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = TvCircleSize,
    active: Boolean = false,
    enabled: Boolean = true,
    badge: (@Composable BoxScope.() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val tint = when {
        focused -> TvColors.OnFocus
        !enabled -> TvColors.OnGroundMuted.copy(alpha = 0.4f)
        active -> AuraPalette.Teal
        else -> TvColors.OnGround
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .tvFocusScale(focused)
            .size(size)
            .clip(CircleShape)
            .then(if (focused) Modifier.background(TvColors.OnGround) else Modifier.tvGlass(CircleShape))
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(size * 0.46f))
        badge?.invoke(this)
    }
}

/** The big round play button, in Aura's accent (never Spotify's green). Focused = white ring and a pop. */
@Composable
internal fun TvPlayButton(
    playing: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = TvPlaySize,
    playIcon: ImageVector,
    pauseIcon: ImageVector,
    /** False (a list still being filled): dimmed and OK does nothing, but it keeps the focus the screen's first focus waits on. */
    enabled: Boolean = true,
    /** The page's big play ([TvFocusMemory.play], row 2377): Down from it is the songs, and Left from them comes back to it. */
    place: TvMusicTarget? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .then(if (place != null) Modifier.tvMusic(place) else Modifier)
            .tvFocusScale(focused)
            .size(size)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, CircleShape) else Modifier)
            .padding(if (focused) 5.dp else 0.dp)
            .clip(CircleShape)
            .background(if (enabled) AuraPalette.Teal else AuraPalette.Teal.copy(alpha = 0.4f))
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = { if (enabled) onClick() },
            ),
    ) {
        Icon(
            imageVector = if (playing) pauseIcon else playIcon,
            contentDescription = contentDescription,
            tint = AuraPalette.OnAccent,
            modifier = Modifier.size(size * 0.42f),
        )
    }
}

/**
 * The faded artwork behind a screen (the reference's Inicio, album and artist): a plain image in the upper right — or, with
 * [fromStart], the upper left (the artist page) — faded into the ground towards the content side and to the bottom by two
 * gradients. No blur. [url] changes are debounced by the caller ([rememberTvDebounced]) and crossfaded here, once per change.
 *
 * [wash] (Inicio, owner 2026-12-05: «muy apagado… hazlo más pro con degradados, que no se vea solo el recorte de la imagen»):
 * the whole screen takes the artwork's own colours ([TvCoverWash]) and the artwork dissolves into them — the same fades cut
 * the picture's own alpha instead of covering it with the flat ground, so no edge of the picture shows; the top fade then
 * runs the full width.
 */
@Composable
internal fun TvBackdrop(
    url: String?,
    modifier: Modifier = Modifier,
    widthFraction: Float = 0.62f,
    heightFraction: Float = 0.78f,
    fromStart: Boolean = false,
    wash: Boolean = false,
    /** Row 1236: [url] is a list's own picture — YouTube's 2×2 collage shows as its first cover, as the page's cover. */
    listArt: Boolean = false,
    /** Row 2305: drawn over the picture, under the same fades («Tu sonido de hoy»'s loop); not over one crossfading out. */
    over: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    // Remembered: the draw caches below keep their brushes (and the picture's layer) across the focus moves that recompose this.
    val topStops = remember { tvEasedStops(0f, 0.35f, TvColors.Ground.copy(alpha = 0.85f), TvGroundClear) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (wash) {
                    Modifier.drawWithCache {
                        // Over the wash and the picture alike: the picture's top fade, at the picture's own height.
                        val fromTop = Brush.verticalGradient(*topStops.toTypedArray(), endY = size.height * heightFraction)
                        onDrawWithContent {
                            drawContent()
                            drawRect(fromTop)
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        // Row 1236 sixth review: bumped once when the list's whole picture is drawn after its retry, so the wash reads its colours
        // again (they may have come off the stored 2×2 while it stood in) — one re-read, never per frame.
        var washAgain by remember { mutableIntStateOf(0) }
        if (wash) TvCoverWash(url, listArt, washAgain)
        // Row 1236 fourth review: the picture and whether it is a list's own travel together, so the outgoing one of a crossfade
        // keeps its own cut.
        Crossfade(
            targetState = url?.let { it to listArt },
            animationSpec = tween(TV_BACKDROP_FADE_MS),
            label = "tvBackdrop",
            modifier = Modifier
                .align(if (fromStart) Alignment.TopStart else Alignment.TopEnd)
                .fillMaxWidth(widthFraction)
                .fillMaxHeight(heightFraction),
        ) { shownArt ->
            if (shownArt != null) {
                val (shown, shownListArt) = shownArt
                val sized = tvBackdropPicture(shown, shownListArt)
                // Row 1236 third review: the list's picture as it is stored once the whole one failed (offline: the one on the disk);
                // fourth review: the whole one asked once more when the network is back ([rememberAuraListArtWhole]).
                val stored = if (shownListArt) auraListArtStored(sized) else null
                val whole = rememberAuraListArtWhole(stored)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Over the wash the fades cut the picture's alpha (DstOut), which needs a layer of its own.
                        .then(if (wash) Modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen) else Modifier)
                        .drawWithCache {
                            // Seamless scrims (eased stops, the ground at zero alpha for «transparent»): opaque ground on the
                            // content side up to 20 %, gone at 70 %; the bottom from 45 %; the top over 35 % (the bar has no
                            // plate of its own any more, this is what keeps it legible).
                            val toContent = Brush.horizontalGradient(
                                *(
                                    if (fromStart) {
                                        tvEasedStops(0.3f, 0.8f, TvGroundClear, TvColors.Ground) + (1f to TvColors.Ground)
                                    } else {
                                        listOf(0f to TvColors.Ground) + tvEasedStops(0.2f, 0.7f, TvColors.Ground, TvGroundClear)
                                    }
                                    ).toTypedArray(),
                            )
                            val toBottom = Brush.verticalGradient(*tvEasedStops(0.45f, 1f, TvGroundClear, TvColors.Ground).toTypedArray())
                            val fromTop = Brush.verticalGradient(*topStops.toTypedArray())
                            val fade = if (wash) BlendMode.DstOut else BlendMode.SrcOver
                            onDrawWithContent {
                                drawContent()
                                drawRect(toContent, blendMode = fade)
                                drawRect(toBottom, blendMode = fade)
                                if (!wash) drawRect(fromTop)
                            }
                        },
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .apply { if (shownListArt && !whole.failed) auraListArt(sized, TV_BACKDROP_DECODE_PX).auraListArtOver(whole) else data(sized) }
                            // Inicio loads it first at this size ([tvBackdropLoads]): the same one, never decoded twice.
                            .apply { if (wash) size(TV_BACKDROP_DECODE_PX) }
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.85f,
                        // Row 1236 fifth review: the retry keeps the stored picture on screen while it loads (row 940: never a blank backdrop).
                        onLoading = { if (stored != null) whole.started() },
                        onSuccess = {
                            if (!whole.failed) AuraInternetProof.note(it.result)
                            if (stored != null) {
                                whole.painted(it.result.memoryCacheKey)
                                if (wash && whole.recovered && shownArt == url?.let { now -> now to listArt }) washAgain++
                            }
                        },
                        onError = { if (stored != null) whole.markFailed() },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (over != null && shown == url) over()
                }
            }
        }
    }
}

/**
 * [value] after it has stayed the same for [delayMs]: a focused card must rest before the backdrop follows it, so running
 * along a shelf never decodes an image per card.
 */
@Composable
internal fun <T> rememberTvDebounced(value: T, delayMs: Long = TV_BACKDROP_DEBOUNCE_MS): T {
    var settled by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        delay(delayMs)
        settled = value
    }
    return settled
}

/**
 * Inicio's ground in [url]'s own colours: the Aura Inicio's cover ground and its five colour lobes ([extractAuraBloom]: one
 * 100 px decode and a palette per artwork, kept out of the shared cache), standing still — painted once into a small bitmap
 * and drawn as one image (row 168: no gradient shaded per frame), crossfaded once per change. While the next artwork's colours
 * are read, or if they cannot be, the last ones stay: never a flash of the flat ground.
 */
@Composable
private fun TvCoverWash(url: String?, listArt: Boolean = false, again: Int = 0) {
    val context = LocalContext.current
    // Row 1236 fourth review: a list's own picture gives its first cover's colours ([extractAuraBloom]'s `listArt`), memoised apart.
    val memo = url?.let { AuraCoverFocus.keyOf(it, listArt) }
    // Row 1236 sixth review: [again] re-reads them (TvBackdrop: the whole picture back after its retry); the last ones stay meanwhile.
    val colours by produceState<AuraBloomEntry?>(memo?.let { tvWashColours[it] }, memo, again) {
        val art = url ?: return@produceState
        val key = memo ?: return@produceState
        tvWashColours[key]?.let { value = it; return@produceState }
        // Row 1236 fifth review: colours read off the list's stored picture (offline: possibly the 2×2) are drawn, never memoised
        // under the cut's key — the next time the whole picture is read again.
        var standIn = false
        runCatching {
            extractAuraBloom(context, tvBackdropPicture(art, listArt), listArt = listArt, onStoredPicture = { standIn = true })
        }.getOrNull()?.let {
            if (!standIn) tvWashColours.put(key, it)
            value = it
        }
    }
    Crossfade(
        targetState = colours,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvCoverWash",
        modifier = Modifier.fillMaxSize(),
    ) { shown ->
        if (shown == null) {
            // Row 2262: no artwork read yet, or none at all: Aura's own colours, never the flat ground.
            Box(Modifier.fillMaxSize().tvDefaultWash())
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val raster = tvWashRaster(shown, size)
                        val target = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        onDrawBehind { drawImage(raster, dstSize = target) }
                    },
            )
        }
    }
}

/**
 * Inicio's ground with no artwork to take the colours from: two soft lights in Aura's accent, standing still, painted once into a
 * small bitmap as [tvWashRaster] is.
 */
internal fun Modifier.tvDefaultWash(): Modifier = this.drawWithCache {
    val accent = AuraPalette.Teal
    val width = TV_WASH_RASTER_PX
    val height = (width * size.height / size.width.coerceAtLeast(1f)).roundToInt().coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
        fun light(alpha: Float, x: Float, y: Float, radius: Float) = drawRect(
            Brush.radialGradient(
                *tvEasedStops(0f, 1f, accent.copy(alpha = alpha), accent.copy(alpha = 0f)).toTypedArray(),
                center = Offset(width * x, height * y),
                radius = width * radius,
            ),
        )
        light(alpha = 0.42f, x = 0.88f, y = 0.18f, radius = 0.6f)
        light(alpha = 0.22f, x = 0.05f, y = 1f, radius = 0.55f)
    }
    val target = IntSize(size.width.roundToInt(), size.height.roundToInt())
    onDrawBehind { drawImage(image, dstSize = target) }
}

/** An artwork of the backdrop: its address and whether it is a list's own picture ([TvTile.listArt]). */
internal data class TvBackdropArt(val url: String, val listArt: Boolean = false)

/** What [TvBackdrop] can draw of this card, or null without artwork. */
internal fun TvTile.backdropArt(): TvBackdropArt? = artworkUrl?.takeIf { it.isNotBlank() }?.let { TvBackdropArt(it, listArt) }

/**
 * The artworks Inicio's backdrop tries, in order: the focused card's; with nothing painted yet, the [fallbacks] too. Once one is
 * painted it stays until the focused card's own has loaded, so the backdrop never empties. Pure, for test.
 */
internal fun tvBackdropCandidates(focused: TvBackdropArt?, painted: TvBackdropArt?, fallbacks: List<TvBackdropArt>): List<TvBackdropArt> =
    if (painted != null) listOfNotNull(focused) else (listOfNotNull(focused) + fallbacks).distinct()

/**
 * Row 2380: the file behind a page. A cover or a photo at the backdrop's own size, never the 800 px of «Modo alto rendimiento» (on by
 * itself on a TV), which it stretched over most of the screen.
 */
internal fun tvBackdropPicture(url: String, listArt: Boolean): String =
    when {
        url.contains("maxresdefault") -> url
        listArt || PrefsBridge.peek(DataSaverEnabledKey) == true -> url.resize(TV_BACKDROP_DECODE_PX, TV_BACKDROP_DECODE_PX)
        else -> url.resizePlayerCover(TV_BACKDROP_DECODE_PX)
    }

/** Row 2380: [tile] with its song's cover instead of a frame of its video; no picture while that is looked for. */
@Composable
internal fun rememberTvSongTile(tile: TvTile?): TvTile? =
    tile?.copy(artworkUrl = if (tile.ownFrame) tile.artworkUrl else rememberSongCover(tile.artworkUrl, tile.song, searching = null))

/** Row 2380: [art], from the 1280×720 frame when it is a video's. */
internal fun tvBackdropSteps(art: TvBackdropArt): List<TvBackdropArt> =
    listOfNotNull(art.takeIf { wantsSongCover(it.url) }?.let { auraLargeFrame(it.url) }?.let { TvBackdropArt(it) }, art)

/** Loads [art] as [TvBackdrop] asks for it. False when it cannot be shown (no network, a dead address). */
internal suspend fun tvBackdropLoads(context: Context, art: TvBackdropArt): Boolean {
    val sized = tvBackdropPicture(art.url, art.listArt)
    suspend fun loads(listArt: Boolean): Boolean = SingletonImageLoader.get(context).execute(
        ImageRequest.Builder(context)
            .apply { if (listArt) auraListArt(sized, TV_BACKDROP_DECODE_PX) else data(sized) }
            .size(TV_BACKDROP_DECODE_PX)
            .build(),
    ) is SuccessResult
    return loads(art.listArt) || art.listArt && auraListArtStored(sized) != null && loads(false)
}

/**
 * 982 (T19): the colours already read per artwork, so a card the remote comes back to, or Inicio opened again, draws its wash
 * at once instead of decoding the cover again. Bounded like the app's own bloom store (32 entries of a few colours each).
 */
private val tvWashColours by lazy { LruCache<String, AuraBloomEntry>(TV_WASH_MEMO_ENTRIES) }
private const val TV_WASH_MEMO_ENTRIES = 32

/** [colours]' ground and lobes at their resting places, painted once into a [TV_WASH_RASTER_PX]-wide bitmap of [size]'s shape. */
private fun tvWashRaster(colours: AuraBloomEntry, size: Size): ImageBitmap {
    val width = TV_WASH_RASTER_PX
    val height = (width * size.height / size.width.coerceAtLeast(1f)).roundToInt().coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
        val top = colours.ground ?: TvColors.Ground
        drawRect(auraGroundBrush(top, colours.groundBottom ?: top))
        val lobes = bloomLobeGeometry(width.toFloat(), height.toFloat())
        bloomLobeColors(colours.colors).forEachIndexed { i, colour ->
            if (colour.alpha <= 0f) return@forEachIndexed
            val centre = Offset(lobes.centerX[i], lobes.centerY[i])
            val radius = lobes.radiusX[i]
            scale(scaleX = 1f, scaleY = lobes.radiusY[i] / radius, pivot = centre) {
                drawCircle(
                    brush = Brush.radialGradient(
                        *tvEasedStops(0f, 1f, colour, colour.copy(alpha = 0f)).toTypedArray(),
                        center = centre,
                        radius = radius,
                    ),
                    radius = radius,
                    center = centre,
                )
            }
        }
    }
    return image
}

/**
 * «Acerca de» (the artist's bio, «Acerca de este álbum»): a card the remote can reach at the end of a page's list (a TV list
 * only scrolls to what can take the focus). Folded to a few lines; OK shows it whole or folds it back ([expanded] and
 * [onClick] are the caller's, which logs its tap). [footnote]: the source line of a bio taken from the web.
 */
@Composable
internal fun TvAboutCard(
    title: String,
    text: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    footnote: String? = null,
    foldedLines: Int = TV_ABOUT_FOLDED_LINES,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (focused) TvColors.OnGround.copy(alpha = 0.12f) else TvColors.GroundRaised.copy(alpha = 0.5f))
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(text = title, style = TvType.Shelf, color = TvColors.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = text,
            style = TvType.Body,
            color = TvColors.OnGroundMuted,
            maxLines = if (expanded) Int.MAX_VALUE else foldedLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (footnote != null) {
            Text(text = footnote, style = TvType.CardSubtitle, color = TvColors.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Lines of a folded «Acerca de» card. */
internal const val TV_ABOUT_FOLDED_LINES = 4

/**
 * Spotify's thin scrollbar at the right edge of a long list (photo 7a284efa): a 2 dp white line whose position follows the
 * first visible row. Drawn only (its numbers are read in the draw phase: scrolling redraws it, nothing recomposes); hidden while
 * the whole list fits.
 */
internal fun Modifier.tvListScrollbar(state: LazyListState): Modifier = this.drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    if (total == 0 || visible >= total) return@drawWithContent
    val track = size.height * 0.7f
    val top = size.height * 0.15f
    val thumb = (track * visible / total).coerceAtLeast(24.dp.toPx())
    val start = top + (track - thumb) * (state.firstVisibleItemIndex.toFloat() / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)
    val x = size.width - 2.dp.toPx()
    drawLine(TvColors.OnGround.copy(alpha = 0.25f), Offset(x, top), Offset(x, top + track), strokeWidth = 2.dp.toPx())
    drawLine(TvColors.OnGround, Offset(x, start), Offset(x, start + thumb), strokeWidth = 2.dp.toPx())
}

/** A plain section title on its own (Búsquedas recientes, Populares…). */
@Composable
internal fun TvSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = TvType.Shelf,
        color = TvColors.OnGround,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = TvSpacing.Edge),
    )
}

/** Centred message for an empty or failed screen. */
@Composable
internal fun TvMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(TvSpacing.Edge), contentAlignment = Alignment.Center) {
        Text(text = text, style = TvType.Body, color = TvColors.OnGroundMuted, textAlign = TextAlign.Center)
    }
}

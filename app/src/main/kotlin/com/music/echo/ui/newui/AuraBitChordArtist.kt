package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.rememberLeanMode

/*
 * Owner 2026-12-09 (registry row 1025): «cuando me meta a un artista el diseño de cómo muestra el contenido sea tal cual este
 * (diseño y distribución) menos los diseños de las portadas de los artistas de allí». The pieces of BitChord's artist page
 * (DetailScreen.kt) the new design's artist page draws under Aura's own header: the Shuffle · Play · Subscribe row, the
 * latest-release card, the top songs four to a column, the shelves and their headings. New design only (the caller's
 * `rememberAuraNewHomeScale() != null`); the previous design and the TV never reach this file.
 *
 * Row 1029 (owner 2026-12-09, beta6: «cuando entre dentro de los artistas… ofrezca la interfaz exacta de BitChord»; the header
 * too, keeping Aura's background video): BitChord's header ([AuraBitChordArtistHeader]: the photo, its soft foot and the name),
 * its icons, its stat chips and its type sizes.
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt and
 * sharedUi/.../ui/icons/BitChordIcons.kt (`Shuffle`).
 */

/** BitChord's page edge on the artist page (`ARTIST_CONTENT_GUTTER` = `PAGE_GUTTER`). */
internal val AURA_BITCHORD_GUTTER = 16.dp

/** The artist's top songs: up to twenty drawn, four to a column (`MAX_ARTIST_SONGS`, `SONGS_PER_COLUMN`). */
internal const val AURA_BITCHORD_MAX_TOP_SONGS = 20
internal const val AURA_BITCHORD_SONGS_PER_COLUMN = 4

/** A song column: 88 % of the row, never wider than 400 dp, so the next column peeks. */
internal fun auraBitChordSongColumnWidth(rowWidth: Dp): Dp = minOf(rowWidth * 0.88f, 400.dp)

/** Space above each shelf of the page (BitChord's `padding(top = 22.dp)`), and above «Acerca de» (28 dp). */
internal val AURA_BITCHORD_SHELF_TOP = 22.dp
internal val AURA_BITCHORD_ABOUT_TOP = 28.dp

private val SIDE_BUTTON = 52.dp
private val PLAY_BUTTON = 70.dp
private val ACTION_GAP = 24.dp
private const val PLAY_ICON_SCALE = 0.56f

/** The inset the header's name and its action row share (`HEADER_GUTTER` = `PAGE_GUTTER` + 8). */
internal val AURA_BITCHORD_HEADER_GUTTER = 24.dp

/**
 * Review 2 (row 355): the share of the photo, from its foot, that dissolves into the page (`auraHeroDissolve`) — from where
 * BitChord's scrim starts (0.45 down), so its opaque last stop never meets the page as an edge.
 */
internal const val AURA_BITCHORD_HEADER_DISSOLVE = 0.55f

/** The artist photo, very slightly taller than it is wide (`ARTIST_PHOTO_RATIO`), never more than 60 % of the screen. */
internal const val AURA_BITCHORD_PHOTO_RATIO = 0.95f
internal const val AURA_BITCHORD_PHOTO_MAX_SCREEN = 0.6f

/** The header item ends this far above the photo's foot (`HEADER_DROP` 44 − `ARTIST_HEADER_LIFT` 64): the name sits on it. */
private val HEADER_OVERLAP = 20.dp

// An artist song row's cover: 48 dp, 7 dp corners (`CompactSongRow`) — the same [AURA_BITCHORD_ROW_ART] as Inicio's rows.
internal val AuraBitChordRowArtShape = RoundedCornerShape(7.dp)
/** The white veil of the side buttons and the release card, and their hairline (`LIGHT_FILL_ALPHA`, `TOP_RELEASE_EDGE_ALPHA`). */
private const val LIGHT_FILL_ALPHA = 0.07f
private const val EDGE_ALPHA = 0.10f
private const val COVER_EDGE_ALPHA = 0.215f
private const val SECONDARY_ALPHA = 0.55f
/** A side button this user cannot use (a guest of «Escuchar juntos»): dimmed, so Play keeps the middle. */
private const val DISABLED_ALPHA = 0.38f

/**
 * Shuffle · Play · Subscribe, as BitChord (and Apple Music) lay out the artist's actions: a 70 dp Play circle with a 52 dp
 * veiled circle either side, 24 dp apart, 22 dp above what follows. A null action is drawn dimmed and takes no tap.
 */
@Composable
internal fun AuraBitChordArtistActions(
    onShuffle: (() -> Unit)?,
    onPlay: (() -> Unit)?,
    playLabel: String,
    subscribed: Boolean,
    onSubscribe: () -> Unit,
    modifier: Modifier = Modifier,
    centered: Boolean = true,
) {
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                ACTION_GAP,
                if (centered) Alignment.CenterHorizontally else Alignment.Start,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuraBitChordCircleButton(
                icon = BitChordShuffleGlyph,
                contentDescription = stringResource(R.string.shuffle),
                onClick = onShuffle,
            )
            AuraBitChordPlayCircle(onClick = onPlay, contentDescription = playLabel)
            // Row 1029: BitChord's star (filled once subscribed), the page's own subscribe toggle.
            AuraBitChordCircleButton(
                icon = if (subscribed) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe),
                onClick = onSubscribe,
            )
        }
        Spacer(Modifier.height(22.dp))
    }
}

/** BitChord's Play: a filled circle with the triangle punched out of it, so the page shows through. */
@Composable
private fun AuraBitChordPlayCircle(onClick: (() -> Unit)?, contentDescription: String) {
    val fill = Color.White
    Box(
        modifier = Modifier
            .size(PLAY_BUTTON)
            .alpha(if (onClick != null) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .clickable(enabled = onClick != null, onClick = { onClick?.invoke() })
            // Offscreen so the clear below cuts the circle drawn under it, not whatever the page has behind.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawCircle(fill)
                val box = size.minDimension * PLAY_ICON_SCALE
                val unit = box / 24f
                val origin = Offset((size.width - box) / 2f, (size.height - box) / 2f)
                val triangle = Path().apply {
                    moveTo(origin.x + 6.8f * unit, origin.y + 4.8f * unit)
                    lineTo(origin.x + 19.2f * unit, origin.y + 12f * unit)
                    lineTo(origin.x + 6.8f * unit, origin.y + 19.2f * unit)
                    close()
                }
                drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)
                drawPath(
                    triangle,
                    Color.Black,
                    style = Stroke(width = 2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    blendMode = BlendMode.Clear,
                )
            }
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
    )
}

/** A 52 dp side circle: the light veil, glass rim and hairline BitChord's artist buttons wear, the icon at 44 % of the circle. */
@Composable
private fun AuraBitChordCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: (() -> Unit)?,
) {
    Box(
        modifier = Modifier
            .size(SIDE_BUTTON)
            .alpha(if (onClick != null) 1f else DISABLED_ALPHA)
            .clip(CircleShape)
            .auraRimButton(CircleShape)
            .clickable(enabled = onClick != null, role = Role.Button, onClick = { onClick?.invoke() }),
        contentAlignment = Alignment.Center,
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = contentDescription,
            size = SIDE_BUTTON * 0.44f,
            tint = AuraPalette.OnGround,
        )
    }
}

/**
 * A shelf heading of the page: the title in the large section style, «Ver todo» at the end in the accent colour. Aura keeps
 * «Ver todo» on every shelf (BitChord shows it past five items only): what a shelf does not draw is always one tap away.
 */
@Composable
internal fun AuraBitChordSectionHeading(
    title: String,
    onShowAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = AuraType.ContentSection,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onShowAll != null) {
            Text(
                text = stringResource(R.string.novedades_see_all),
                // Row 1029: BitChord's titleSmall (Material's 14 sp / 20 sp, medium, +0.1).
                style = AuraType.RowTitle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp),
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .clip(AuraShapes.Highlight)
                    .clickable(role = Role.Button, onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

/**
 * The newest release, pulled out of the shelves as a card the width of the page: a 96 dp cover 12 dp in, what it is above
 * and under its title, on a white veil with a hairline and 24 dp corners. BitChord's 32 dp «save» button is not drawn:
 * Aura saves a release from its menu (long press), which this card opens.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraBitChordTopReleaseCard(
    title: String,
    topLine: String?,
    bottomLine: String,
    thumbnailUrl: String?,
    seed: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    val coverShape = RoundedCornerShape(12.dp)
    val secondary = AuraPalette.OnGround.copy(alpha = SECONDARY_ALPHA)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AURA_BITCHORD_GUTTER)
            .padding(bottom = 22.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), shape)
            .border(1.dp, Color.White.copy(alpha = EDGE_ALPHA), shape)
            .combinedClickable(onClick = onClick, onClickLabel = title, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AuraCover(
            thumbnailUrl = thumbnailUrl,
            size = 96.dp,
            seed = seed,
            shape = coverShape,
            decodeTo = 288,
            modifier = Modifier.border(1.dp, Color.White.copy(alpha = COVER_EDGE_ALPHA), coverShape),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (!topLine.isNullOrBlank()) {
                Text(text = topLine, style = AuraType.RowSubtitle, color = secondary, maxLines = 1, overflow = AuraDefaultOverflow)
            }
            Text(
                text = title,
                // Row 1029: BitChord's titleLarge (20 sp, W700, −0.2) set to 22 sp lines.
                style = AuraType.ContentSection.copy(fontSize = 20.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            Text(text = bottomLine, style = AuraType.RowSubtitle, color = secondary, maxLines = 1, overflow = AuraDefaultOverflow)
        }
    }
}

/**
 * The artist's songs as BitChord pages them: columns of four, side by side in a snapping row, each column 88 % of the row
 * (at most 400 dp) so the next one peeks; 16 dp margins, 12 dp between columns. Draws [itemCount] rows (the caller caps
 * it); a row's tap still plays the WHOLE section from that song.
 */
@Composable
internal fun AuraBitChordSongColumns(
    itemCount: Int,
    modifier: Modifier = Modifier,
    /** Row 1107 (Inicio «C · Revista», phone): each column as a glass group (Radio's [auraGlassSegment] rows), a hairline between rows. */
    glass: Boolean = false,
    /** Row 1678 (fresh review): on Inicio, the id of each row (index-aligned), so only the columns on screen count as shown. */
    seenIds: List<String>? = null,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    val columns = (itemCount + AURA_BITCHORD_SONGS_PER_COLUMN - 1) / AURA_BITCHORD_SONGS_PER_COLUMN
    // Row 1133: on a wide pane of the new design, the sizing rule's song columns (2 or 3 and a sliver of the next).
    val widePane = auraWideSizingPaneDp()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columnWidth = auraWideShelfItemWidthDp(widePane, AuraWideItem.SongColumn)?.dp ?: auraBitChordSongColumnWidth(maxWidth)
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        // Row 1678 (fresh review): on Inicio, the rows of the columns at least half on screen count as shown (no-op elsewhere).
        val seen = if (seenIds == null) Modifier else rememberAuraHomeSeen(seenIds, { listState.isScrollInProgress }) {
            iad1tya.echo.music.reco.HomeImpressions.pageIds(seenIds, listState.auraSeenIndexes(), AURA_BITCHORD_SONGS_PER_COLUMN)
        }
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .then(seen)
                .fillMaxWidth()
                .passVerticalToParent(listState)
                .tvFocusRestorer(),
        ) {
            items(count = columns, key = { column -> "aura_bitchord_song_column_$column" }) { column ->
                val start = column * AURA_BITCHORD_SONGS_PER_COLUMN
                Column(Modifier.width(columnWidth)) {
                    val end = minOf(start + AURA_BITCHORD_SONGS_PER_COLUMN, itemCount)
                    for (i in start until end) {
                        if (glass) {
                            Box(
                                Modifier
                                    .auraGlassSegment(first = i == start, last = i == end - 1, dividerInset = 12.dp)
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                            ) { itemContent(i) }
                        } else itemContent(i)
                    }
                }
            }
        }
    }
}

/** The spacing [AuraShelf] lays its row out with: side margins, the gap between cards and the space above the row. */
internal class AuraShelfMetrics(val gutter: Dp, val gap: Dp, val top: Dp)

/**
 * What every [AuraShelf] under it uses instead of Inicio's spacing; null (the default) = Inicio's. The artist page provides
 * BitChord's ([AuraBitChordShelfMetrics]) in the new design, so its shelves keep their cards and their calls unchanged.
 */
internal val LocalAuraShelfMetrics = staticCompositionLocalOf<AuraShelfMetrics?> { null }

/** BitChord's artist shelves: 16 dp margins, 14 dp between cards, straight under the heading (its 8 dp bottom padding). */
internal val AuraBitChordShelfMetrics = AuraShelfMetrics(gutter = AURA_BITCHORD_GUTTER, gap = 14.dp, top = 0.dp)

/**
 * Row 1029: BitChord's artist header (`ArtistHeader` over `PageBackground`): the photo the width of the page, a little taller
 * than wide ([AURA_BITCHORD_PHOTO_RATIO], at most [maxPhotoHeight]), running up under the status bar and the floating bar; its
 * foot handed over to the page's tone ([AuraPalette.PageGround], read while drawing) through a blurred copy of itself and an eased scrim, the whole of it dissolving into the page
 * behind ([AURA_BITCHORD_HEADER_DISSOLVE], row 355); the name centred on it. The item ends
 * 20 dp above the photo's foot, so the action row under it sits on that foot, as in BitChord.
 *
 * Kept from Aura (owner, beta6): [canvas] — the artist's background video — plays over the photo, under the scrim, and then
 * the blurred copy is left out (a still under a moving clip would freeze its foot); [leading] is the small artist video beside
 * the name.
 *
 * The blurred copy is a 16 px decode of the photo stretched over it (its own memory-cache slot, the sharp photo's download):
 * drawn once as a still, never a live blur, so nothing here redraws while the page is still, and a scroll only moves it.
 */
@Composable
internal fun AuraBitChordArtistHeader(
    thumbnailUrl: String?,
    seed: String?,
    name: String,
    maxPhotoHeight: Dp,
    modifier: Modifier = Modifier,
    canvas: (@Composable BoxScope.() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    /** Row 1298: on the photo's whole box (its scrim and dissolve with it): the tapped artist's picture grows into it. */
    photoModifier: Modifier = Modifier,
) {
    val lean = rememberLeanMode()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        val photoHeight = (width / AURA_BITCHORD_PHOTO_RATIO).coerceAtMost(maxPhotoHeight)
        Box(
            Modifier
                .fillMaxWidth()
                .height(photoHeight - HEADER_OVERLAP),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .height(photoHeight)
                    .then(photoModifier)
                    // Review 2: the foot dissolves into whatever the page draws behind it (the two-tone ground, the bloom's
                    // lobes with AMOLED or a custom «Fondo»), from where BitChord's scrim starts — never a flat edge (row 355).
                    .auraHeroDissolve(fadeFraction = AURA_BITCHORD_HEADER_DISSOLVE),
            ) {
                AuraCover(
                    thumbnailUrl = thumbnailUrl,
                    size = width,
                    seed = thumbnailUrl ?: seed,
                    shape = RectangleShape,
                    decodeTo = if (lean) 640 else 1200,
                    ratio = width / photoHeight,
                )
                canvas?.invoke(this)
                if (canvas == null && !lean && thumbnailUrl != null) AuraBitChordSoftFoot(thumbnailUrl)
                // The page's tone is read in the draw phase (review 4): its ease on a cover change redraws this box, it recomposes
                // nothing.
                Box(
                    Modifier
                        .matchParentSize()
                        .drawWithCache {
                            val pageColor = AuraPalette.PageGroundDrawn
                            val scrim = Brush.verticalGradient(
                                0.45f to Color.Transparent,
                                0.65f to pageColor.copy(alpha = 0.30f),
                                0.82f to pageColor.copy(alpha = 0.72f),
                                0.94f to pageColor.copy(alpha = 0.95f),
                                1.00f to pageColor,
                            )
                            onDrawBehind { drawRect(scrim) }
                        },
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = AURA_BITCHORD_HEADER_GUTTER, end = AURA_BITCHORD_HEADER_GUTTER, top = 14.dp, bottom = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.invoke()
                Text(
                    text = name,
                    style = AuraType.ScreenTitle,
                    color = AuraPalette.OnGround,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

/** Where the blurred copy starts to show and where it has taken over (`SOFT_FOOT_MASK`). */
private val SoftFootMask = Brush.verticalGradient(
    0.55f to Color.Transparent,
    0.85f to Color.Black,
)

/** The photo's foot, blurred: the sharp photo's own download decoded at 16 px and stretched, masked in over the lower part. */
@Composable
private fun BoxScope.AuraBitChordSoftFoot(url: String) {
    val context = LocalContext.current
    val request = remember(url) {
        ImageRequest.Builder(context)
            .data(url.resize(1200, 1200))
            .size(16, 16)
            .memoryCacheKey("aura_artist_foot:$url")
            .crossfade(false)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .matchParentSize()
            // Offscreen so the mask cuts the blurred copy alone; it never changes, so the layer is drawn once.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(SoftFootMask, blendMode = BlendMode.DstIn)
            },
    )
}

/** BitChord's glyphs for the two counts closing «Acerca de» (`ArtistStatsRow`): a person, and the sound-wave bars. */
internal val AuraBitChordSubscribersIcon: ImageVector get() = Icons.Rounded.Person
internal val AuraBitChordListenersIcon: ImageVector get() = Icons.Rounded.GraphicEq

/** A count under «Acerca de» as BitChord draws it (`StatChip`): a pill of the top controls' glass, 12 sp text, 15 dp glyph. */
@Composable
internal fun AuraBitChordStatChip(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .auraTopControlGlass(CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 15.dp, tint = AuraPalette.OnGroundMuted)
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            // BitChord's labelMedium: 12 sp, W600, +0.25.
            style = AuraType.Chip.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** BitChord's shuffle (BitChordIcons.kt `Shuffle`): two crossing strands, the rising one broken at the crossing. */
private val BitChordShuffleGlyph: ImageVector by lazy {
    ImageVector.Builder(
        name = "bc_shuffle",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(3.4f, 7.4f); lineTo(7f, 7.4f); lineTo(16.6f, 16.6f); lineTo(20.6f, 16.6f)
            moveTo(18.1f, 14.1f); lineTo(20.6f, 16.6f); lineTo(18.1f, 19.1f)
            moveTo(3.4f, 16.6f); lineTo(7f, 16.6f); lineTo(9.8f, 13.9f)
            moveTo(13.9f, 10.1f); lineTo(16.6f, 7.4f); lineTo(20.6f, 7.4f)
            moveTo(18.1f, 4.9f); lineTo(20.6f, 7.4f); lineTo(18.1f, 9.9f)
        }
    }.build()
}

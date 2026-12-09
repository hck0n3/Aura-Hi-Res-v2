package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.utils.tvFocusRestorer

/*
 * Owner 2026-12-09 (registry row 1025): «cuando me meta a un artista el diseño de cómo muestra el contenido sea tal cual este
 * (diseño y distribución) menos los diseños de las portadas de los artistas de allí». The pieces of BitChord's artist page
 * (DetailScreen.kt) the new design's artist page draws under Aura's own header: the Shuffle · Play · Subscribe row, the
 * latest-release card, the top songs four to a column, the shelves and their headings. New design only (the caller's
 * `rememberAuraNewHomeScale() != null`); the previous design and the TV never reach this file.
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt.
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
private const val PLAY_ICON_SCALE = 0.5f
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
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                onClick = onShuffle,
            )
            AuraBitChordPlayCircle(onClick = onPlay, contentDescription = playLabel)
            AuraBitChordCircleButton(
                icon = if (subscribed) AuraIcons.Check else AuraIcons.Plus,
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

/** A 52 dp side circle: the light veil and hairline BitChord's artist buttons wear, the icon at 44 % of the circle. */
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
            .background(Color.White.copy(alpha = LIGHT_FILL_ALPHA), CircleShape)
            .border(1.dp, Color.White.copy(alpha = EDGE_ALPHA), CircleShape)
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
                style = AuraType.RowTitle.copy(fontSize = 14.sp),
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
                style = AuraType.RowTitle.copy(fontSize = 20.sp, lineHeight = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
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
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    val columns = (itemCount + AURA_BITCHORD_SONGS_PER_COLUMN - 1) / AURA_BITCHORD_SONGS_PER_COLUMN
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columnWidth = auraBitChordSongColumnWidth(maxWidth)
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        LazyRow(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .passVerticalToParent(listState)
                .tvFocusRestorer(),
        ) {
            items(count = columns, key = { column -> "aura_bitchord_song_column_$column" }) { column ->
                val start = column * AURA_BITCHORD_SONGS_PER_COLUMN
                Column(Modifier.width(columnWidth)) {
                    for (i in start until minOf(start + AURA_BITCHORD_SONGS_PER_COLUMN, itemCount)) itemContent(i)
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

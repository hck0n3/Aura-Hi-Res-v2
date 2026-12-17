package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.utils.rememberLeanMode

/*
 * Row 1400 (owner 2026-12-16, «Opción C — Mezcla» for the page of a genre on the phone): a shorter full-width cover that dissolves
 * into the page with «GÉNERO», the genre's name large and bold and a few of the page's artists' faces over it; below it, the
 * filter chips and a large card of the page's first playlist with its ▶. No blur anywhere (lean mode and the light-effects tier
 * draw exactly the same), and nothing here moves by itself: every draw is cached and redrawn only when the page changes.
 */

/** The cover's width over its height: the mock's 330 × 250 phone header. */
internal const val AURA_GENRE_HERO_RATIO = 330f / 250f

/** How many faces the header shows (as «Tu sonido de hoy»'s row, [AuraHomeHeroFaces]). */
internal const val AURA_GENRE_FACES = 3

/** The featured card's height: the mock's 150 px on its 330 px phone, on a 360 dp phone. */
private val AURA_GENRE_FEATURED_HEIGHT = 164.dp

/** The featured card's ▶: the mock's 40 px circle, on a 360 dp phone. */
private val AURA_GENRE_FEATURED_PLAY = 44.dp

/**
 * The header's faces: the page's artists first (their own pictures), then the lead artist of its songs (the song's cover stands
 * in, as in «Tu sonido de hoy»), each artist once, at most [AURA_GENRE_FACES]. Pure: no I/O.
 */
internal fun auraGenreFaces(sections: List<List<YTItem>>): List<AuraHomeHeroFace> {
    val faces = LinkedHashMap<String, AuraHomeHeroFace>()
    for (artist in sections.asSequence().flatten().filterIsInstance<ArtistItem>()) {
        if (faces.size >= AURA_GENRE_FACES) break
        if (artist.id !in faces) faces[artist.id] = AuraHomeHeroFace(artist.id, artist.thumbnail)
    }
    for (song in sections.asSequence().flatten().filterIsInstance<SongItem>()) {
        if (faces.size >= AURA_GENRE_FACES) break
        val id = song.artists.firstOrNull()?.id?.takeIf { it.isNotBlank() } ?: continue
        if (id !in faces) faces[id] = AuraHomeHeroFace(id, song.thumbnail)
    }
    return faces.values.toList()
}

/** The featured card's list: the page's first playlist, or null when the page has none. */
internal fun auraGenreFeatured(sections: List<List<YTItem>>, headerImage: String? = null): PlaylistItem? {
    val lists = sections.asSequence().flatten().filterIsInstance<PlaylistItem>()
    // Review of row 1400: not the list whose picture is already the header's (the same cover twice, one under the other).
    return lists.firstOrNull { headerImage == null || it.thumbnail != headerImage } ?: lists.firstOrNull()
}

/**
 * The page's header (row 1400): [imageUrl] across the whole width, starting under the status bar and dissolving into the page
 * ([auraHeroDissolve], row 355), with «GÉNERO», the [title] and the [faces] at its foot. With no image, the cover's own
 * placeholder gradient (seeded by the title) stands in. The floating «Atrás» of the page sits over it, as before.
 */
@Composable
internal fun AuraGenrePageHeader(
    title: String?,
    imageUrl: String?,
    listArt: Boolean,
    faces: List<AuraHomeHeroFace>,
    modifier: Modifier = Modifier,
) {
    val lean = rememberLeanMode()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val heroHeight = maxWidth / AURA_GENRE_HERO_RATIO
        Box(Modifier.fillMaxWidth()) {
            BoxWithConstraints(Modifier.matchParentSize().auraHeroDissolve()) {
                if (maxHeight > 0.dp) {
                    AuraCover(
                        thumbnailUrl = imageUrl,
                        size = maxWidth,
                        // Never the bare title: an 11-letter word would be taken for a video id and fetch a bogus thumbnail.
                        seed = imageUrl ?: "genre:$title",
                        shape = RectangleShape,
                        decodeTo = if (lean) 640 else 1200,
                        ratio = maxWidth / maxHeight,
                        listArt = listArt,
                    )
                }
                // The status bar's icons read over any image; the foot darkens under the title (inside the dissolve, so the
                // page's own ground and bloom continue through the end of the image with no line).
                Box(
                    Modifier
                        .matchParentSize()
                        .drawWithCache {
                            val ground = AuraPalette.GroundDrawn
                            val fade = Brush.verticalGradient(
                                0f to ground.copy(alpha = 0.5f),
                                0.18f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.8f to ground.copy(alpha = 0.8f),
                                1f to ground,
                            )
                            onDrawBehind { drawRect(fade) }
                        },
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = heroHeight)
                    .padding(
                        start = AURA_BITCHORD_GUTTER,
                        end = AURA_BITCHORD_GUTTER,
                        top = auraStatusBarPadding() + 56.dp,
                        bottom = 10.dp,
                    ),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.genre_page_label),
                        style = AuraType.SectionLabel,
                        color = AuraPalette.OnGround.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!title.isNullOrBlank()) AuraGenreTitle(title)
                }
                if (faces.isNotEmpty()) AuraHomeHeroFaces(faces)
            }
        }
    }
}

/**
 * The genre's name, large and in black weight. A word wider than the room (a large font) shrinks just enough to stay whole,
 * never below half, instead of breaking in the middle (row 1114's rule, scaled in pixels as AuraGenreTile does).
 */
@Composable
private fun AuraGenreTitle(title: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        val base = AuraType.ScreenTitle
        val style = base.copy(fontWeight = FontWeight.Black, lineHeight = base.fontSize * 1.05f)
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        val longestWordPx = remember(title, measurer, style) {
            title.split(Regex("""\s+""")).filter { it.isNotEmpty() }
                .maxOfOrNull { measurer.measure(it, style, softWrap = false).size.width } ?: 0
        }
        val roomPx = constraints.maxWidth - 1
        val fit = if (constraints.hasBoundedWidth && longestWordPx > roomPx && longestWordPx > 0) {
            (roomPx.toFloat() / longestWordPx).coerceIn(0.5f, 1f)
        } else 1f
        Text(
            text = title,
            style = if (fit < 1f) {
                with(density) { style.copy(fontSize = (style.fontSize.toPx() * fit).toSp(), lineHeight = (style.lineHeight.toPx() * fit).toSp()) }
            } else style,
            color = AuraPalette.OnGround,
            maxLines = 3,
            overflow = AuraDefaultOverflow,
        )
    }
}

/**
 * The featured card (row 1400): the [playlist]'s cover filling a large rounded card, «LISTA DESTACADA», its title and its author,
 * and a round white ▶. A tap on the card opens the list ([onOpen]), a long press its menu ([onMenu]), the ▶ plays it ([onPlay]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AuraGenreFeaturedCard(
    playlist: PlaylistItem,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lean = rememberLeanMode()
    val shape = RoundedCornerShape(20.dp)
    val subtitle = playlist.author?.name?.takeIf { it.isNotBlank() } ?: playlist.songCountText?.takeIf { it.isNotBlank() }
    Box(
        modifier
            .fillMaxWidth()
            .height(AURA_GENRE_FEATURED_HEIGHT)
            .auraTvRing(shape)
            .clip(shape)
            .combinedClickable(onClick = onOpen, onClickLabel = playlist.title, onLongClick = onMenu),
    ) {
        BoxWithConstraints(Modifier.matchParentSize()) {
            if (maxHeight > 0.dp) {
                AuraCover(
                    thumbnailUrl = playlist.thumbnail,
                    size = maxWidth,
                    seed = playlist.id,
                    shape = RectangleShape,
                    decodeTo = if (lean) 640 else 1200,
                    ratio = maxWidth / maxHeight,
                    listArt = true,
                )
            }
        }
        Box(
            Modifier
                .matchParentSize()
                .drawWithCache {
                    val scrim = Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.65f))
                    onDrawBehind { drawRect(scrim) }
                },
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.genre_page_featured),
                    style = AuraType.SectionLabel,
                    color = Color.White.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = playlist.title,
                    style = AuraType.SheetTitle.copy(fontWeight = FontWeight.ExtraBold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(top = 3.dp),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = AuraType.RowSubtitle,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
            val playLabel = stringResource(R.string.play)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(AURA_GENRE_FEATURED_PLAY)
                    .auraTvRing(CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(role = Role.Button, onClickLabel = playLabel, onClick = onPlay)
                    .auraButtonName(playLabel),
            ) {
                AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 18.dp, tint = Color.Black)
            }
        }
    }
}

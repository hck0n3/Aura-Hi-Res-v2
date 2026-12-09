package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.tvFocusRestorer

/*
 * Owner 2026-12-09 (registry row 1025): «reemplaza mi carrusel grande del inicio por el de BitChord, clónalo». The new design's
 * Inicio opens on BitChord's «Top Picks» row instead of Aura's masked hero carousel: a plain snapping row of 3:4 portrait cards,
 * each 60 % of the row (at most 280 dp) so the next one peeks, the title above it. Fed only by what Inicio already loads:
 *  · BitChord's «latest release» card = the first of «Novedades de tus artistas» (the release radar; it leaves that shelf);
 *  · its personal station card = the hero's own list («Para ti», the time-of-day mix or the recents), played as one queue;
 *  · then every song the hero carousel had, one card each, with its tap (radio), its ⋯ and its long press (the song menu).
 * BitChord's mood / discovery / «artist & similar» / featured-artist cards are not drawn: Aura has no such data on Inicio
 * without new requests, its mixes and discover shelves already have their own place (and Inicio repeats nothing, row 928), and
 * the animated canvases and Apple Music clips are left out (nothing per frame while music plays, rule 7).
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/
 * TopPicksShelf.kt (`TopPicksShelf`, `TopPickCard`, `CardCaption`, `ReleaseArt`, `ArtistCollageArt`).
 */

/** Width over height: the cards are a 3:4 portrait. */
private const val TOP_PICK_RATIO = 0.75f

/** A card's width: 60 % of the row, never wider than 280 dp. Pure. */
internal fun auraTopPickWidth(rowWidth: Dp): Dp = minOf(rowWidth * 0.60f, 280.dp)

private val TopPickShape = RoundedCornerShape(12.dp)
private val TopPickGutter = 16.dp

/** The line above the title on a photo card: white, let through. */
private val PhotoEyebrow = Color.White.copy(alpha = 0.62f)

/** The caption's wash over a release's blurred foot (built once, not per card). */
private val ReleaseFootWash = Brush.verticalGradient(
    0.6f to Color.Black.copy(alpha = 0.08f),
    1f to Color.Black.copy(alpha = 0.38f),
)

/** The square cover fades out over its last 22 %, into the blurred foot under it. */
private val ReleaseSleeveFade = Brush.verticalGradient(0.78f to Color.Black, 1f to Color.Transparent)

/** The station card's backdrops, one per title and the same one every day (BitChord's collage palettes). */
private val StationCaptionWash = Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.62f))

private class StationPalette(val top: Color, val bottom: Color, val eyebrow: Color)

private val StationPalettes = listOf(
    StationPalette(Color(0xFF8F3F00), Color(0xFFFF6A0F), Color(0xFFFFC48A)),
    StationPalette(Color(0xFF2D8A20), Color(0xFF4FD22C), Color(0xFFCBFFA3)),
    StationPalette(Color(0xFF173E9E), Color(0xFF2F7BFF), Color(0xFFC0D8FF)),
    StationPalette(Color(0xFF4A1E99), Color(0xFF8A4BFF), Color(0xFFDCC8FF)),
    StationPalette(Color(0xFF0B6E6E), Color(0xFF14B8A6), Color(0xFFB5FFF3)),
    StationPalette(Color(0xFF8E1426), Color(0xFFF0364F), Color(0xFFFFC4CC)),
)

/**
 * The new design's «Top Picks» row: [title] above it (with Aura's «Reproducir todo»), then the [release] card when there is
 * one, the station card of [songs] (two or more) and one card per song. Nothing in here runs per frame: no animation, the
 * blurred foot of a cover is a 16 px decode stretched once by the image loader, never a live blur.
 */
@Composable
internal fun AuraTopPicksShelf(
    title: String,
    release: AlbumItem?,
    songs: List<Song>,
    activeId: String?,
    isPlaying: Boolean,
    onReleaseClick: (AlbumItem) -> Unit,
    onReleaseLongClick: (AlbumItem) -> Unit,
    onPlayList: () -> Unit,
    onSongClick: (Song) -> Unit,
    onSongLongClick: (Song) -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1031: the heading when it is not [title] (BitChord's «Top Picks for You»); [title] still names the station and the queue. */
    heading: String? = null,
) {
    Column(modifier.padding(bottom = 26.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = TopPickGutter, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = heading ?: title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f),
            )
            AuraIconButton(
                icon = AuraIcons.Play,
                contentDescription = stringResource(R.string.play_all),
                onClick = onPlayList,
                size = 17.dp,
                tint = AuraPalette.Teal,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardWidth = auraTopPickWidth(maxWidth)
            val (listState, fling) = rememberAuraShelfFlingBehavior()
            LazyRow(
                state = listState,
                flingBehavior = fling,
                contentPadding = PaddingValues(horizontal = TopPickGutter),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .passVerticalToParent(listState)
                    .tvFocusRestorer(),
            ) {
                if (release != null) {
                    item(key = "top_pick_release_${release.id}", contentType = "top_pick_release") {
                        AuraTopPickReleaseCard(
                            album = release,
                            onClick = { onReleaseClick(release) },
                            onLongClick = { onReleaseLongClick(release) },
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
                if (songs.size >= 2) {
                    item(key = "top_pick_station", contentType = "top_pick_station") {
                        AuraTopPickStationCard(
                            title = title,
                            madeForYou = title == stringResource(R.string.home_for_you),
                            songs = songs,
                            onClick = onPlayList,
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
                itemsIndexed(songs, key = { index, song -> "top_pick_song_${index}_${song.id}" }) { _, song ->
                    AuraTopPickSongCard(
                        originalSong = song,
                        activeId = activeId,
                        isPlaying = isPlaying,
                        onClick = onSongClick,
                        onLongClick = onSongLongClick,
                        modifier = Modifier.width(cardWidth),
                    )
                }
            }
        }
    }
}

/** The frame every card shares: 3:4, 12 dp corners, a thin line, the cover's placeholder behind. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraTopPickFrame(
    seed: String,
    clickLabel: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val placeholder = remember(seed) { AuraPalette.coverPlaceholder(seed) }
    Box(
        modifier = modifier
            .aspectRatio(TOP_PICK_RATIO)
            .clip(TopPickShape)
            // Row 1031: BitChord's `thumbnailBorder` (1 dp of the page's ink at 15 %: white on the dark ground).
            .border(1.dp, AuraPalette.OnGround.copy(alpha = 0.15f), TopPickShape)
            .background(placeholder)
            .combinedClickable(onClick = onClick, onClickLabel = clickLabel, onLongClick = onLongClick),
        content = content,
    )
}

/** What a card says: the small line, the title (two lines) and an optional line under it — BitChord's caption. */
@Composable
private fun AuraTopPickCaption(
    eyebrow: String,
    title: String,
    subtitle: String?,
    eyebrowColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (eyebrow.isNotBlank()) {
            Text(text = eyebrow, style = AuraType.MiniArtist, color = eyebrowColor, maxLines = 1, overflow = AuraDefaultOverflow)
        }
        Text(
            text = title,
            style = AuraType.RowTitle.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
            color = Color.White,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = AuraType.MiniArtist,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/**
 * A release's artwork as BitChord draws it: the cover whole as a square at the top, fading out over its last stretch into a
 * blurred copy of its foot that fills the bottom 42 %, toned down toward the caption. The blur is a 16 px decode of the cover,
 * stretched (its own memory-cache slot, so a sharp copy is never reused for it): done once, drawn as a still.
 */
@Composable
private fun AuraTopPickReleaseArt(url: String?) {
    if (url == null) return
    val context = LocalContext.current
    val sharp = if (iad1tya.echo.music.utils.LeanMode.isOn()) url.resize(320, 320) else url.resize(640, 640)
    val foot = remember(sharp) {
        ImageRequest.Builder(context)
            .data(sharp)
            .size(16, 16)
            .memoryCacheKey("aura_top_pick_foot:$url")
            .crossfade(false)
            .build()
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = foot,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.42f),
        )
        Box(Modifier.fillMaxSize().background(ReleaseFootWash))
        AsyncImage(
            // The hero's decode sizes (lean mode, registry 395: 320 px).
            model = sharp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                // Offscreen so the fade cuts the cover alone; the cover never animates, so the layer is drawn once.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(ReleaseSleeveFade, blendMode = BlendMode.DstIn)
                },
        )
    }
}

/** BitChord's latest-release card: «Nuevo de …», the release's title, its year; a tap opens it, a long press its menu. */
@Composable
private fun AuraTopPickReleaseCard(
    album: AlbumItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
) {
    val artists = album.artists?.joinToString { it.name }.orEmpty()
    AuraTopPickFrame(seed = album.id, clickLabel = album.title, onClick = onClick, onLongClick = onLongClick, modifier = modifier) {
        AuraTopPickReleaseArt(album.thumbnail)
        AuraTopPickCaption(
            eyebrow = if (artists.isNotBlank()) {
                stringResource(R.string.aura_top_pick_new_from, artists)
            } else {
                stringResource(R.string.home_new_from_artists)
            },
            title = album.title,
            subtitle = album.year?.toString(),
            eyebrowColor = PhotoEyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/**
 * BitChord's personal-station card, for the hero's own list: «Hecho para ti» over its title; a tap plays the whole list (the
 * same as «Reproducir todo»). BitChord draws an animated canvas here; this one is still: the list's first covers in circles
 * on a colour that brightens toward the caption (BitChord's «artist & similar» collage).
 */
@Composable
private fun AuraTopPickStationCard(
    title: String,
    madeForYou: Boolean,
    songs: List<Song>,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val palette = StationPalettes[Math.floorMod(title.hashCode(), StationPalettes.size)]
    val covers = remember(songs) { songs.mapNotNull { it.song.thumbnailUrl }.distinct().take(3) }
    AuraTopPickFrame(seed = title, clickLabel = title, onClick = onClick, onLongClick = null, modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))) {
            val w = maxWidth
            val h = maxHeight
            // Centre x, centre y (shares of the card) and diameter (of its width), as BitChord's collage.
            val slots = when (covers.size) {
                0 -> emptyList()
                1 -> listOf(Triple(0.5f, 0.34f, 0.66f))
                2 -> listOf(Triple(0.40f, 0.28f, 0.60f), Triple(0.72f, 0.52f, 0.36f))
                else -> listOf(Triple(0.37f, 0.257f, 0.594f), Triple(0.76f, 0.48f, 0.333f), Triple(0.457f, 0.608f, 0.29f))
            }
            slots.zip(covers).forEach { (slot, url) ->
                val (cx, cy, d) = slot
                val diameter = w * d
                AsyncImage(
                    model = url.resize(320, 320),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .offset(x = w * cx - diameter / 2, y = h * cy - diameter / 2)
                        .size(diameter)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.18f)),
                )
            }
        }
        Box(Modifier.fillMaxSize().background(StationCaptionWash))
        AuraTopPickCaption(
            eyebrow = if (madeForYou) stringResource(R.string.aura_top_pick_made_for_you) else "",
            title = title,
            subtitle = null,
            eyebrowColor = palette.eyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

/**
 * One song of the hero, as a BitChord release card: its artists over its title. Keeps what the hero's card had: the playing
 * bars, the ⋯ (the song menu, also on a long press, owner 2026-10-18 «quiero los tres puntos») and the tap (its radio).
 */
@Composable
private fun AuraTopPickSongCard(
    originalSong: Song,
    activeId: String?,
    isPlaying: Boolean,
    onClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    modifier: Modifier,
) {
    val database = LocalDatabase.current
    val song by database.song(originalSong.id).collectAsState(initial = originalSong)
    val current = song ?: originalSong
    AuraTopPickFrame(
        seed = current.id,
        clickLabel = current.song.title,
        onClick = { onClick(current) },
        onLongClick = { onLongClick(current) },
        modifier = modifier,
    ) {
        AuraTopPickReleaseArt(current.song.thumbnailUrl)
        if (current.id == activeId && isPlaying) {
            AuraPlayingBars(modifier = Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .clip(CircleShape)
                .auraClickableInternal(onClick = { onLongClick(current) }, contentDescription = stringResource(R.string.more_options)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconGlyph(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    size = 18.dp,
                    tint = Color.White,
                )
            }
        }
        AuraTopPickCaption(
            eyebrow = current.artists.joinToString { it.name },
            title = current.song.title,
            subtitle = null,
            eyebrowColor = PhotoEyebrow,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

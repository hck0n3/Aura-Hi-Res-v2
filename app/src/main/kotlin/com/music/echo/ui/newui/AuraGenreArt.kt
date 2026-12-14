package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.innertube.pages.MoodAndGenres
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.GenreArt
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.utils.discovery.DiscoveryRepository

/**
 * A genre's cover as [GenreArt.pick] chose it: the user's own covers (a 2×2 mosaic or one cover), the genre's own artwork, or
 * the designed cover — [color] (YouTube Music's own colour for the genre; null = an Aura accent picked by [seed]) with the
 * genre's initial. Static: no animation, nothing drawn per frame.
 */
@Composable
internal fun AuraGenreArt(
    art: GenreArt.Art,
    size: Dp,
    seed: String,
    modifier: Modifier = Modifier,
    color: Color? = null,
    shape: Shape = AuraShapes.Artwork,
    decodeTo: Int = 256,
    /** Owner 2026-12-04 («Como Apple Music», «sin letras»): false = the designed cover is the plain colour, no initial or note. */
    showInitial: Boolean = true,
    /**
     * Row 1236 third review: the [GenreArt.Art.Single] is the genre tile's artwork ([rememberAuraGenreArtUrl]) — Apple's, or the first
     * list's OWN picture of the genre's page, whose 2×2 collage is drawn as its first cover like on the page it opens ([auraListArt];
     * Apple's picture never has the collage's shape, so it is drawn as it comes). Never for the user's own song covers.
     */
    listArt: Boolean = false,
) {
    when (art) {
        is GenreArt.Art.Single -> AuraCover(
            thumbnailUrl = art.url, size = size, seed = art.url, shape = shape, decodeTo = decodeTo, modifier = modifier, listArt = listArt,
        )
        is GenreArt.Art.Mosaic -> Box(
            modifier
                .size(size)
                .clip(shape)
                .background(AuraPalette.coverPlaceholder(seed)),
        ) {
            Column {
                art.urls.chunked(2).forEach { pair ->
                    Row {
                        pair.forEach { AuraCover(thumbnailUrl = it, size = size / 2, seed = it, shape = RectangleShape, decodeTo = decodeTo) }
                    }
                }
            }
        }
        is GenreArt.Art.Designed -> {
            val brush = remember(color, seed) {
                color?.let { Brush.linearGradient(listOf(it.copy(alpha = 1f), lerp(it.copy(alpha = 1f), Color.Black, 0.45f))) }
                    ?: AuraPalette.coverPlaceholder(seed)
            }
            val ink = if (color == null) AuraPalette.OnAccent else if (color.luminance() > 0.5f) Color.Black else Color.White
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(brush),
            ) {
                val initial = art.initial
                if (!showInitial) {
                    // The plain colour: genre tiles wait for (or have no) real artwork.
                } else if (initial != null) {
                    val fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
                    Text(
                        text = initial,
                        style = AuraType.ScreenTitle.copy(fontSize = fontSize, lineHeight = fontSize),
                        color = ink,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                } else {
                    Icon(painterResource(R.drawable.music_note), null, tint = ink, modifier = Modifier.size(size * 0.5f))
                }
            }
        }
    }
}

/**
 * Owner 2026-12-04 («Como Apple Music»): the artwork of a YouTube Music genre / mood tile — Apple Music's own one for that genre,
 * mood or decade, else the cover of the first playlist of the tile's page ([DiscoveryRepository.categoryTileArt]); null while it
 * loads or when there is none. Asked once when the tile is shown (a list composes only what it shows), nothing per frame.
 */
@Composable
internal fun rememberAuraGenreArtUrl(entry: MoodAndGenres.Item): String? {
    val context = LocalContext.current.applicationContext
    val browseId = entry.endpoint.browseId
    val params = entry.endpoint.params
    return produceState(DiscoveryRepository.peekCategoryTileArt(entry.title, browseId, params), entry.title, browseId, params) {
        value = DiscoveryRepository.categoryTileArt(context, entry.title, browseId, params)
    }.value
}

/** A genre tile's artwork for a big cover (a shelf card, the genre's page): Apple's own at 600 px, not the tile's 256. */
internal fun auraGenreArtLarge(url: String?): String? = url?.replace("/256x256bb.", "/600x600bb.")

/**
 * A genre / mood as a shelf card (Inicio): its artwork as the cover, [width] wide like the shelf's other cover cards, and its
 * name under it. Never a letter on the plain colour, as [AuraGenreTile].
 */
@Composable
internal fun AuraGenreCoverCard(
    label: String,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    color: Color? = null,
) {
    val art = remember(imageUrl, label) { GenreArt.pick(emptyList(), auraGenreArtLarge(imageUrl), label) }
    // Row 1055: on the new design's Inicio on a phone, BitChord's mood tile (TopPicksShelf.kt `MoodTile`): 12 dp corners, its
    // name in titleMedium (on up to two lines, so a long mood is not cut), as the other cards there.
    val bitChord = auraBitChordHomePhone()
    Column(
        modifier = modifier
            .auraTvRing(AuraShapes.Highlight)
            .width(width)
            .clip(AuraShapes.Highlight)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(vertical = if (bitChord) 0.dp else 4.dp),
    ) {
        AuraGenreArt(
            art = art, size = width, seed = label, color = color, decodeTo = 512, showInitial = false,
            shape = if (bitChord) auraBitChordCardShape() else AuraShapes.Artwork,
            // Row 1236 third review: no personal covers here — the picture is always the tile's artwork.
            listArt = true,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = label,
            style = if (bitChord) AuraType.RowTitle else AuraType.CoverTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
        )
    }
}

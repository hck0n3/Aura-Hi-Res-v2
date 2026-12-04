package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import iad1tya.echo.music.R
import iad1tya.echo.music.stats.GenreArt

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
) {
    when (art) {
        is GenreArt.Art.Single -> AuraCover(thumbnailUrl = art.url, size = size, seed = art.url, shape = shape, decodeTo = decodeTo, modifier = modifier)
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
                if (initial != null) {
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

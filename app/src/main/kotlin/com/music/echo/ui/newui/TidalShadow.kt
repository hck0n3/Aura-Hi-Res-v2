package iad1tya.echo.music.ui.newui

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.component.backdrop.internal.ShapeProvider
import iad1tya.echo.music.ui.component.backdrop.shadow.Shadow
import iad1tya.echo.music.ui.component.backdrop.shadow.ShadowElement

/**
 * One layer of a TIDAL shadow, measured on the owner's three TIDAL player screenshots (2026-12-09, 1080×2520 px at
 * 2.625 px/dp): black at [alpha] under the shape, blurred with a Gaussian of [sigma], moved down by [dropY]. Two layers
 * stack the way the screenshots darken: 1 − (1 − a1)(1 − a2).
 */
internal class TidalShadowLayer(val alpha: Float, val sigma: Dp, val dropY: Dp)

/** The full-screen cover: 19–21 % darker at its sides and foot, 14–17 % above, gone 8 dp above, 14 dp aside, 17 dp below. */
internal val TidalCoverShadow = listOf(
    TidalShadowLayer(alpha = 0.20f, sigma = 2.dp, dropY = 0.dp),
    TidalShadowLayer(alpha = 0.25f, sigma = 8.dp, dropY = 4.dp),
)

/** An artist's photo: about 30 % darker just under it, gone 10 dp below, barely 10 % at its sides, nothing above. */
internal val TidalArtistPhotoShadow = listOf(
    TidalShadowLayer(alpha = 0.10f, sigma = 1.dp, dropY = 0.dp),
    TidalShadowLayer(alpha = 0.25f, sigma = 2.dp, dropY = 6.dp),
)

/**
 * Draws [layers] behind the shape, outside it only (the vendored backdrop shadow clears the shape's own area). Android
 * blurs a mask by sigma = 0.57735 × radius + 0.5 px, so the radius is taken back from the measured sigma (0.5 px ≈ 0.2 dp
 * on a phone). Before Android 9 a mask blur is not drawn on a hardware canvas, so there [fallback] is used instead.
 */
internal fun Modifier.tidalShadow(shape: Shape, layers: List<TidalShadowLayer>, fallback: Modifier.() -> Modifier): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return fallback()
    val shapeProvider = ShapeProvider { shape }
    return layers.fold(this) { modifier, layer ->
        val shadow = Shadow(
            radius = ((layer.sigma - 0.2.dp) / 0.57735f).coerceAtLeast(0.5.dp),
            offset = DpOffset(0.dp, layer.dropY),
            color = Color.Black.copy(alpha = layer.alpha),
        )
        modifier.then(ShadowElement(shapeProvider = shapeProvider, shadow = { shadow }))
    }
}

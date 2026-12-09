package iad1tya.echo.music.ui.newui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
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
internal class TidalShadowLayer(val alpha: Float, val sigma: Dp, val dropY: Dp) {
    // Android blurs a mask by sigma = 0.57735 × radius + 0.5 px, so the radius is taken back from the measured sigma
    // (0.5 px ≈ 0.2 dp on a phone). One instance per layer, so the shadow's element compares equal between recompositions.
    private val shadow = Shadow(
        radius = ((sigma - 0.2.dp) / 0.57735f).coerceAtLeast(0.5.dp),
        offset = DpOffset(0.dp, dropY),
        color = Color.Black.copy(alpha = alpha),
    )
    val shadowBlock: () -> Shadow = { shadow }
}

/** The full-screen cover: ~19 % darker at its sides, ~15 % above, ~21 % below; gone ~8 dp above, ~14 dp aside, ~17 dp below. */
internal val TidalCoverShadow = listOf(
    TidalShadowLayer(alpha = 0.22f, sigma = 2.dp, dropY = 0.dp),
    TidalShadowLayer(alpha = 0.16f, sigma = 8.dp, dropY = 4.dp),
)

/** An artist's photo: about 30 % darker just under it, gone 10 dp below, barely 10 % at its sides, nothing above. */
internal val TidalArtistPhotoShadow = listOf(
    TidalShadowLayer(alpha = 0.10f, sigma = 1.dp, dropY = 0.dp),
    TidalShadowLayer(alpha = 0.25f, sigma = 2.dp, dropY = 6.dp),
)

/** One provider per shape (rounded shapes compare by value), so the shadow is not re-recorded on every recomposition. */
private val shapeProviders = HashMap<Shape, ShapeProvider>()

/**
 * Draws [layers] behind a rounded [shape], outside it only (the vendored backdrop shadow clears the shape's own area), in a
 * layer of its own so nothing redrawn around it (the time labels) records the blur again. [fallback] is used where the blur
 * cannot be right: before Android 9 (no mask blur on a hardware canvas) and for any other shape (the rotating clover, whose
 * drop would turn with it and whose path blur would run on every frame of its rotation).
 */
internal fun Modifier.tidalShadow(shape: Shape, layers: List<TidalShadowLayer>, fallback: Modifier.() -> Modifier): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || shape !is RoundedCornerShape) return fallback()
    val shapeProvider = shapeProviders.getOrPut(shape) { ShapeProvider { shape } }
    return layers.fold(this.graphicsLayer()) { modifier, layer ->
        modifier.then(ShadowElement(shapeProvider = shapeProvider, shadow = layer.shadowBlock))
    }
}

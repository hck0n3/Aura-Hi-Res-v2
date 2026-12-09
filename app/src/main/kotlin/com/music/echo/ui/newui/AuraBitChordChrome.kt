/*
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0): FrostedTopBar.kt (the 44 dp floating top controls and their
 * shared surface), LiquidGlass.kt (`lightweightLiquidGlass`, `liquidGlassRim`) and DetailScreen.kt (`CircleIconButton`,
 * the header's light-veil buttons, `StatChip`).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.component.backdrop.highlight.Highlight
import iad1tya.echo.music.ui.component.backdrop.highlight.HighlightElement
import iad1tya.echo.music.ui.component.backdrop.internal.ShapeProvider
import iad1tya.echo.music.ui.component.isGlassSupported
import iad1tya.echo.music.utils.rememberLeanMode

/**
 * Row 1024 (owner 2026-12-09, BitChord's look in the new design): the buttons, chips and top-bar controls of the screens
 * wear BitChord's glass. True with the new design on a phone ([LocalAuraInterFace]) and outside the full-screen player and
 * Buscar, which keep today's look ([AuraKeepTodayFace]). False — today's controls, untouched — with the switch off, on TV
 * and in the car.
 */
@Composable
@ReadOnlyComposable
internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current

/** BitChord's floating top controls: the back circle and the actions pill are 44 dp tall (FrostedTopBar.kt TOP_CONTROL_SIZE). */
internal val AuraTopControlSize = 44.dp

/** The hairline every glass surface keeps along its edge (LiquidGlass.kt GLASS_EDGE_WIDTH / GLASS_EDGE_COLOR). */
private val GlassEdgeWidth = 0.5.dp
private val GlassEdgeColor = Color.White.copy(alpha = 0.10f)

/** The glass's FIXED tint, at 40 % (LiquidGlass.kt SURFACE_OPACITY): it does not follow the cover. */
private const val GLASS_TINT_ALPHA = 0.4f

/** The header buttons' light veil and their 1 dp edge (DetailScreen.kt LIGHT_FILL_ALPHA / TOP_RELEASE_EDGE_ALPHA). */
private const val RIM_FILL_ALPHA = 0.07f
private val RimEdgeColor = Color.White.copy(alpha = 0.10f)

/**
 * The tint under the glyphs: dark glass (#121212) under light ink, light glass (#FAFAFA) under dark ink — BitChord picks it
 * off the theme, Aura off the ink its screens actually draw ([AuraPalette.OnGround]), so a glyph is never lost on its own glass.
 */
internal fun auraGlassTint(): Color =
    if (AuraPalette.OnGround.luminance() > 0.5f) Color(0xFF121212) else Color(0xFFFAFAFA)

/**
 * The surface of a floating top control (FrostedTopBar.kt `artworkPageSurface` in its light form, LiquidGlass.kt
 * `lightweightLiquidGlass`): the fixed tint at 40 %, the glass rim and the 0.5 dp hairline. No backdrop is captured or
 * blurred — a top control sits inside the screen it would sample (row 196), and nothing here is redrawn per frame.
 */
@Composable
internal fun Modifier.auraTopControlGlass(shape: Shape): Modifier =
    clip(shape)
        .background(auraGlassTint().copy(alpha = GLASS_TINT_ALPHA), shape)
        .auraGlassRim(shape)
        .border(GlassEdgeWidth, GlassEdgeColor, shape)

/**
 * A header button's surface (DetailScreen.kt `CircleIconButton` and the labelled buttons): a 7 % light veil, the glass rim
 * and a 1 dp edge at 10 %.
 */
@Composable
internal fun Modifier.auraRimButton(shape: Shape): Modifier =
    background(Color.White.copy(alpha = RIM_FILL_ALPHA), shape)
        .auraGlassRim(shape)
        .border(1.dp, RimEdgeColor, shape)

/**
 * Just the rim of liquid glass — the light catching the edge (LiquidGlass.kt `liquidGlassRim`). It needs RenderEffect
 * (Android 12+), as BitChord's does, and it is left out in Modo ligero: there the control keeps its fill and its hairline.
 */
@Composable
private fun Modifier.auraGlassRim(shape: Shape): Modifier {
    if (!isGlassSupported() || rememberLeanMode()) return this
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    return then(HighlightElement(shapeProvider = shapeProvider, highlight = { Highlight.Default }))
}

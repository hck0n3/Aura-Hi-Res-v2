/*
 * Row 1023 (owner 2026-12-09): BitChord's liquid glass in the new design.
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0): ui/components/LiquidGlass.kt (liquidGlass,
 * lightweightLiquidGlass, liquidGlassRim), ui/components/OptimizedHaze.kt (optimizedHazeEffect, menuFrost).
 * The haze material values are haze-materials 1.3.1's HazeMaterials.regular/thin (Apache-2.0, Chris Banes),
 * copied by hand: no new dependency. The rendering is Kyant0/backdrop (Apache-2.0), vendored in ui/component/backdrop.
 */
package iad1tya.echo.music.ui.newui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import iad1tya.echo.music.ui.component.GlassEffectConfig
import iad1tya.echo.music.ui.component.LocalAppBackdrop
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.ui.component.MIN_GLASS_RESOLUTION_SCALE
import iad1tya.echo.music.ui.component.backdrop.Backdrop
import iad1tya.echo.music.ui.component.backdrop.backdrops.LayerBackdrop
import iad1tya.echo.music.ui.component.backdrop.drawBackdrop
import iad1tya.echo.music.ui.component.backdrop.effects.blur
import iad1tya.echo.music.ui.component.backdrop.effects.colorControls
import iad1tya.echo.music.ui.component.backdrop.effects.lens
import iad1tya.echo.music.ui.component.backdrop.highlight.Highlight
import iad1tya.echo.music.ui.component.backdrop.highlight.HighlightElement
import iad1tya.echo.music.ui.component.backdrop.internal.ShapeProvider
import iad1tya.echo.music.ui.component.backdrop.shadow.Shadow
import iad1tya.echo.music.ui.component.glassSaturation
import iad1tya.echo.music.ui.component.isGlassSupported

/**
 * Whether the glass is BitChord's fixed one. Written by [AuraPaletteSync]: the new design (Ajustes ▸ Apariencia), not on
 * TV / car, and no custom «Superficie» colour of the user's. Off: every glass recipe is exactly the previous one.
 */
object AuraFixedGlass {
    var on by mutableStateOf(false)

    /**
     * The floating windows (sheets, menus, dialogs) too — except while the full-screen player is open: what opens there
     * is the player's (TIDAL design, unchanged).
     */
    val windowsOn: Boolean
        get() = on && !AuraCoverFocus.playerExpanded

    /** BitChord's liquid glass tint, drawn at the user's «Opacidad» (0.4 by default, as BitChord's). The new UI is dark. */
    val Tint = Color(0xFF121212)

    /** BitChord's dark `surface`: the haze material's container and the opaque stand-in where no glass is drawn. */
    val Container = Color(0xFF0D0D0F)

    /** BitChord's menu / drawer charcoal (`MenuFrostDark`) and its slab alpha (`MENU_FROST_ALPHA`). */
    val WindowFill = Color(0xFF1C1C1E)
    const val WINDOW_FROST_ALPHA = 0.80f

    /** The hairline along a glass edge (BitChord's `GLASS_EDGE_WIDTH` / `GLASS_EDGE_COLOR`). */
    val EdgeWidth: Dp = 0.5.dp
    val EdgeColor = Color.White.copy(alpha = 0.10f)

    /** Content on the glass: pure white, unselected at 65 % (BitChord's `glassContentColor`). */
    val Content = Color.White
    const val UNSELECTED_ALPHA = 0.65f

    /** The selected tab's indicator, a step whiter than the bar (dark theme). */
    val Indicator = Color.White.copy(alpha = 0.14f)

    /** haze-materials' blur and dark alphas: regular (the bars) and thin (the mini player). */
    val MaterialBlur: Dp = 24.dp
    const val REGULAR_ALPHA = 0.8f
    const val THIN_ALPHA = 0.65f

    /** BitChord samples the haze at a third of the resolution (OptimizedHaze.kt): the blur hides the upscale. */
    const val HAZE_INPUT_SCALE = 0.33f

    /** The lens of the liquid glass, at both its height and its amount (BitChord: 0.5 of 48 dp). */
    val Lens: Dp = 24.dp
}

/** haze-materials' `hazeMaterial` over BitChord's container. */
fun auraFixedHazeStyle(thin: Boolean = false): HazeStyle {
    val container = AuraFixedGlass.Container
    return HazeStyle(
        backgroundColor = container,
        tints = listOf(HazeTint(container.copy(alpha = if (thin) AuraFixedGlass.THIN_ALPHA else AuraFixedGlass.REGULAR_ALPHA))),
        blurRadius = AuraFixedGlass.MaterialBlur,
        fallbackTint = HazeTint(container),
    )
}

/** BitChord's `menuFrost`: the windows' frost. */
fun auraFixedWindowFrostStyle(): HazeStyle {
    val fill = AuraFixedGlass.WindowFill
    return HazeStyle(
        backgroundColor = fill,
        tints = listOf(HazeTint(fill.copy(alpha = AuraFixedGlass.WINDOW_FROST_ALPHA))),
        blurRadius = AuraFixedGlass.MaterialBlur,
        noiseFactor = 0f,
        fallbackTint = HazeTint(fill),
    )
}

/** BitChord's `optimizedHazeEffect`: the haze sampled at [AuraFixedGlass.HAZE_INPUT_SCALE]. */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.auraFixedHaze(state: HazeState, style: HazeStyle): Modifier =
    hazeEffect(state, style) {
        inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
    }

/**
 * BitChord's `Modifier.liquidGlass`: vibrancy, blur and lens refraction (depth effect, API 33+) over [backdrop], recorded
 * at a third of the resolution, then the fixed tint, the light rim ([Highlight.Default]) and the soft shadow
 * ([Shadow.Default]). The user's Liquid Glass settings still apply (blur, vibrancy, chromatic aberration, opacity, and a
 * tint colour only if they chose one) — at their defaults this is BitChord's recipe. Below API 31 it returns the receiver:
 * callers keep their haze / plate there.
 *
 * Only for surfaces OUTSIDE the recorded layer (the shell chrome, a FAB over its list's own layer, row 289): a descendant
 * of [backdrop] sampling it is a draw recursion. Inside a page use [auraGlass].
 */
@Composable
fun Modifier.auraFixedLiquidGlass(
    shape: CornerBasedShape,
    config: GlassEffectConfig = LocalGlassEffectConfig.current,
    backdrop: Backdrop = LocalAppBackdrop.current,
    exportedBackdrop: LayerBackdrop? = null,
): Modifier {
    if (!isGlassSupported()) return this
    val density = LocalDensity.current
    val scale = MIN_GLASS_RESOLUTION_SCALE
    val blurPx = with(density) { config.blurRadius.dp.toPx() } * scale
    val lensPx = with(density) { AuraFixedGlass.Lens.toPx() } * scale
    val saturation = glassSaturation(config.vibrancy)
    val tint = if (config.surfaceTintColor.isSpecified) config.surfaceTintColor else AuraFixedGlass.Tint
    val surface = tint.copy(alpha = config.surfaceOpacity.coerceIn(0f, 1f))
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (saturation != 1f) colorControls(saturation = saturation)
            if (blurPx > 0f) blur(blurPx)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                lens(
                    refractionHeight = lensPx,
                    refractionAmount = lensPx,
                    depthEffect = true,
                    chromaticAberration = config.chromaticAberration,
                )
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = { drawRect(color = surface, size = size) },
        exportedBackdrop = exportedBackdrop,
        backdropScale = scale,
    )
}

/**
 * THE shared glass for controls on a page (buttons, chips, top-bar controls, cards) — BitChord's
 * `lightweightLiquidGlass`: the fixed tint at 40 %, the light rim and the 0.5 dp hairline, with NO backdrop capture, blur
 * or lens (a page's own controls sit inside the recorded layer and must not sample it). New design with Liquid Glass on
 * (API 31+): that glass. New design without it: [fallbackColor] plus the hairline. Previous design / TV: exactly
 * `clip(shape).background(fallbackColor, shape)`.
 */
@Composable
fun Modifier.auraGlass(shape: CornerBasedShape, fallbackColor: Color): Modifier {
    if (!AuraFixedGlass.on) return clip(shape).background(fallbackColor, shape)
    val useGlass = LocalGlassEffectConfig.current.globalEnabled && isGlassSupported()
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    return clip(shape)
        .background(color = if (useGlass) AuraFixedGlass.Tint.copy(alpha = 0.4f) else fallbackColor, shape = shape)
        .then(if (useGlass) HighlightElement(shapeProvider = shapeProvider, highlight = { Highlight.Default }) else Modifier)
        .border(AuraFixedGlass.EdgeWidth, AuraFixedGlass.EdgeColor, shape)
}

/**
 * BitChord's `liquidGlassRim`: only the light rim, for a control that keeps its own fill. No capture. Nothing outside the
 * new design or without Liquid Glass.
 */
@Composable
fun Modifier.auraGlassRim(shape: CornerBasedShape): Modifier {
    if (!AuraFixedGlass.on || !LocalGlassEffectConfig.current.globalEnabled || !isGlassSupported()) return this
    val shapeProvider = remember(shape) { ShapeProvider { shape } }
    return then(HighlightElement(shapeProvider = shapeProvider, highlight = { Highlight.Default }))
}

/*
 * Row 1023 (owner 2026-12-09): BitChord's liquid glass in the new design.
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0): ui/components/LiquidGlass.kt (liquidGlass),
 * ui/components/OptimizedHaze.kt (optimizedHazeEffect, menuFrost).
 * The haze material values are haze-materials 1.3.1's HazeMaterials.regular/thin (Apache-2.0, Chris Banes),
 * copied by hand: no new dependency. The rendering is Kyant0/backdrop (Apache-2.0), vendored in ui/component/backdrop.
 */
package iad1tya.echo.music.ui.newui

import android.os.Build
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import iad1tya.echo.music.ui.component.backdrop.Backdrop
import iad1tya.echo.music.ui.component.backdrop.backdrops.LayerBackdrop
import iad1tya.echo.music.ui.component.backdrop.drawBackdrop
import iad1tya.echo.music.ui.component.backdrop.effects.blur
import iad1tya.echo.music.ui.component.backdrop.effects.colorControls
import iad1tya.echo.music.ui.component.backdrop.effects.lens
import iad1tya.echo.music.ui.component.backdrop.highlight.Highlight
import iad1tya.echo.music.ui.component.backdrop.shadow.Shadow
import iad1tya.echo.music.ui.component.glassResolutionScale
import iad1tya.echo.music.ui.component.glassSaturation
import iad1tya.echo.music.ui.component.isGlassSupported

/**
 * Whether the glass and the bars are BitChord's. Written by [AuraPaletteSync] as a plain idempotent write during
 * composition (like [AuraPalette.apply]), so the first frame of the bar and the mini — which run it first — already has
 * the value: the new design (Ajustes ▸ Apariencia), not on TV / car. Off: every glass recipe and both bars are exactly
 * the previous ones.
 */
object AuraFixedGlass {
    var on by mutableStateOf(false)

    /**
     * The user's own «Superficie / paneles» colour (Ajustes ▸ Apariencia), or null. It only replaces the fixed TINT
     * ([Tint], [Container], [WindowFill]): the BitChord bars, the mini and the glass recipes stay.
     */
    var surfaceOverride by mutableStateOf<Color?>(null)

    /** True while Buscar or its results are shown: set by MainActivity from the same route signal as the type's keep (row 1024). */
    var inSearch by mutableStateOf(false)

    /**
     * The floating fills ([AuraPalette.FloatingFill], [AuraPalette.FloatingWindowFill]) too — except while the full-screen
     * player is open or Buscar is shown: there they keep today's look (the player's TIDAL design; Buscar, row 1024).
     */
    val windowsOn: Boolean
        get() = on && !AuraCoverFocus.playerExpanded && !inSearch

    /**
     * Row 1046 (owner 2026-12-09): the windows wear the player menu's glass everywhere, its tint included; outside the full-screen
     * player this only samples that glass at [HAZE_INPUT_SCALE] (battery).
     */
    val windowGlassOn: Boolean
        get() = on && !AuraCoverFocus.playerExpanded

    /** BitChord's liquid glass tint, drawn at the user's «Opacidad» (0.4 by default, as BitChord's). The new UI is dark. */
    val FixedTint = Color(0xFF121212)
    val Tint: Color get() = surfaceOverride ?: FixedTint

    /** BitChord's dark `surface`: the haze material's container and the opaque stand-in where no glass is drawn. */
    val FixedContainer = Color(0xFF0D0D0F)
    val Container: Color get() = surfaceOverride ?: FixedContainer

    /** BitChord's menu / drawer charcoal (`MenuFrostDark`): the floating fills' tint; no window's since row 1046. */
    val FixedWindowFill = Color(0xFF1C1C1E)
    val WindowFill: Color get() = surfaceOverride ?: FixedWindowFill

    /** BitChord's slab alpha (`MENU_FROST_ALPHA`): only the Stats shuffle button keeps it (row 1041). */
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

/**
 * Row 1051 (owner 2026-12-09: «que la barra y el mini reproductor nunca pierdan el cristal»): the new design's phone bar and mini
 * always draw BitChord's liquid glass, whatever «Activar Liquid Glass», «Cristal interactivo», «Barra de navegación de cristal» or
 * «Mini reproductor de cristal» say; the user's blur, vibrancy, opacity, tint and aberration still apply. Only while
 * [AuraNavFold.glassBar] is on (MainActivity): the Modo alto rendimiento still vetoes it (owner: «salvo si tú enciendes el Modo
 * rendimiento: entonces barra opaca para ahorrar batería»), and below API 31 there is no liquid glass — then the user's own
 * config, whose glass the Modo alto rendimiento already turns off: the plate, as BitChord's bars below API 31.
 */
fun GlassEffectConfig.auraBarsGlass(): GlassEffectConfig =
    if (AuraNavFold.glassBar) copy(globalEnabled = true, interactive = true, navBarEnabled = true, miniPlayerEnabled = true) else this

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

/** BitChord's `menuFrost`: only the Stats shuffle button keeps it (row 1041); the windows wear the player menu's glass. */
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

/**
 * BitChord's `optimizedHazeEffect`: the haze sampled at [AuraFixedGlass.HAZE_INPUT_SCALE]. Row 1063: with no noise — haze draws
 * it inside that small layer and scales it up into ~9 px squares (the mosaic the owner saw), whatever the style asks for.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.auraFixedHaze(state: HazeState, style: HazeStyle): Modifier =
    hazeEffect(state, style) {
        inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
        noiseFactor = 0f
    }

/**
 * BitChord's `Modifier.liquidGlass`: vibrancy, blur and lens refraction (depth effect, API 33+) over [backdrop], recorded
 * at the existing glass's reduced resolution ([glassResolutionScale], a third at full blur), then the fixed tint, the light rim ([Highlight.Default]) and the soft shadow
 * ([Shadow.Default]). The user's Liquid Glass settings still apply (blur, vibrancy, chromatic aberration, opacity, and a
 * tint colour only if they chose one) — at their defaults this is BitChord's recipe. Below API 31 it returns the receiver:
 * callers keep their haze / plate there.
 *
 * Only for surfaces OUTSIDE the recorded layer (the shell chrome, a FAB over its list's own layer, row 289): a descendant
 * of [backdrop] sampling it is a draw recursion.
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
    // Like the existing glass: a third of the resolution at full blur, full resolution with no blur (no pixelated edge).
    val scale = glassResolutionScale(config.blurRadius)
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

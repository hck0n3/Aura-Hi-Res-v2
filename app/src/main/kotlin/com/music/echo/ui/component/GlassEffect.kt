/**
 * Aura Hi-Res Player (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package iad1tya.echo.music.ui.component

import android.content.Context
import android.os.Build
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.component.backdrop.Backdrop
import iad1tya.echo.music.ui.component.backdrop.drawBackdrop
import iad1tya.echo.music.ui.component.backdrop.effects.blur
import iad1tya.echo.music.ui.component.backdrop.effects.colorControls
import iad1tya.echo.music.ui.component.backdrop.effects.lens
import iad1tya.echo.music.ui.component.backdrop.highlight.Highlight
import iad1tya.echo.music.ui.component.backdrop.shadow.Shadow
import iad1tya.echo.music.ui.newui.AuraFixedGlass
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceForm
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.PerformanceMode

/**
 * User-configurable parameters of the liquid glass effect, sourced from DataStore
 * preferences in [iad1tya.echo.music.MainActivity] and distributed through
 * [LocalGlassEffectConfig].
 */
@Stable
data class GlassEffectConfig(
    val globalEnabled: Boolean = false,
    val vibrancy: Float = 1f,
    /** Blur in dp applied to glass pills. Defaults follow Kyant's Apple-matched recipe. */
    val blurRadius: Float = 8f,
    val chromaticAberration: Boolean = false,
    /** [Color.Unspecified] means adaptive: light glass on light theme, dark on dark. */
    val surfaceTintColor: Color = Color.Unspecified,
    val surfaceOpacity: Float = 0.4f,
    val miniPlayerEnabled: Boolean = true,
    val navBarEnabled: Boolean = true,
    /**
     * "Cristal interactivo": dibuja el cristal de SimpMusic ([liquidGlassInteractive]) en las superficies
     * de Aura. Apagado por defecto.
     */
    val interactive: Boolean = false,
) {
    /**
     * True when at least one glass surface that is actually DRAWN is on, so backdrop
     * recording (the full-screen layer in [iad1tya.echo.music.MainActivity]) can be
     * skipped even if the master switch is on.
     */
    val anyComponentEnabled: Boolean
        get() = miniPlayerEnabled || navBarEnabled
}

/** Lowest resolution fraction glass surfaces are rendered at (heavy blur hides it). */
internal const val MIN_GLASS_RESOLUTION_SCALE = 0.33f

/** Blur radius (dp) at or above which the minimum resolution scale is safe to use. */
internal const val FULL_QUALITY_BLUR_DP = 8f

/**
 * Resolution fraction at which a glass surface records and processes its backdrop.
 * Blur masks the upscaling, so the more blur, the lower the resolution can go: at
 * [FULL_QUALITY_BLUR_DP]+ dp of blur the surface renders at
 * [MIN_GLASS_RESOLUTION_SCALE]; with no blur it stays at full resolution so the
 * clear glass center remains crisp.
 */
fun glassResolutionScale(blurRadiusDp: Float): Float {
    val t = (blurRadiusDp / FULL_QUALITY_BLUR_DP).coerceIn(0f, 1f)
    return 1f - t * (1f - MIN_GLASS_RESOLUTION_SCALE)
}

/**
 * The backdrop blur pipeline requires [android.graphics.RenderEffect] on a
 * [android.graphics.RenderNode], which is available from Android 12 (API 31).
 */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * Aura eligibility gate for Liquid Glass (heat/battery rule): besides RenderEffect support
 * (API 31+), the device must be genuinely capable — RAW tier MID/HIGH (never LOW, and never
 * forced through Performance Mode's ULTRA), not a TV/car form factor (excluded from heavy
 * visuals), and Performance Mode must be OFF. When this returns false the Liquid Glass
 * option is hidden/marked unavailable in settings and the effect never renders, regardless
 * of stored preferences.
 */
fun isGlassEligible(context: Context): Boolean =
    isGlassSupported() &&
        DeviceCapabilities.tier(context).let { it == DeviceTier.MID || it == DeviceTier.HIGH } &&
        !DeviceForm.isTvOrCar(context) &&
        !PerformanceMode.isOn(context)

/**
 * Maps the user-facing vibrancy preference (0..2, default 1) to a saturation multiplier.
 * A value of 1 matches the library's built-in vibrancy effect (saturation x1.5), 0 leaves
 * colors untouched and 2 doubles the saturation.
 */
fun glassSaturation(vibrancy: Float): Float = 1f + 0.5f * vibrancy.coerceIn(0f, 2f)

val LocalGlassEffectConfig = staticCompositionLocalOf { GlassEffectConfig() }

/** The backdrop content (app UI) that glass surfaces sample from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/**
 * # El cristal líquido de SimpMusic, sobre la fontanería que Aura ya tiene
 *
 * 🔴 ORDEN DEL DUEÑO (2026-09-16): *"lo quiero exacto, pero como otra versión de liquid glass que se
 * pueda aplicar a las dos versiones de mi apariencia"*. PASO 2 de 3: el dibujo.
 *
 * Es la variante de SimpMusic del cristal (el `Modifier.liquidGlass` de la interfaz clásica, del que se
 * diferenciaba, se eliminó con ella el 2026-12-02). Sus tres rasgos — verificados leyendo su código, no
 * deducidos:
 *
 *  1. **Reacciona al tacto.** Al mantener pulsado, la superficie escala, la refracción se hace más
 *     profunda y un brillo radial sigue al dedo, volviendo con un muelle al soltar. Es lo que hace que
 *     parezca líquido y no cristal pintado. El gesto **no consume eventos**, así que los botones que
 *     haya dentro siguen recibiendo sus toques (ver `LiquidGlassSurface.kt`).
 *
 *  2. **La lente es proporcional a la píldora**, no un tamaño absoluto: altura `minDimension / 4` y
 *     cantidad `minDimension / 2`. Eso mantiene la refracción POR DEBAJO del eje medio, que es lo que
 *     evita la costura horizontal oscura en una superficie ancha — el fallo que SimpMusic documenta
 *     haber corregido: un valor absoluto en una píldora ancha rompe el efecto. `depthEffect` queda
 *     apagado por el mismo motivo (discontinuidad radial en el centro).
 *
 *  3. **Se adapta a la luminancia del fondo.** El desenfoque sube sobre fondo claro y baja sobre
 *     oscuro, y el oscurecido crece según se aclara el fondo (*"đục đen"*), que es lo que impide que el
 *     cristal se lave a blanco sobre una portada brillante. La curva está en [LiquidGlassMath], fijada
 *     por test.
 *
 * ## Qué respeta de Temas
 * Todos los ajustes del dueño que esta receta puede honrar sin romperse: el radio de desenfoque es la
 * BASE de la rampa de luminancia, la vibrancia entra como saturación ([glassSaturation]), el
 * tinte de superficie es el color del oscurecido, y **la opacidad de superficie es el tope de la rampa**
 * — o sea que su deslizador sigue mandando: marca cuánto llega a oscurecerse como mucho.
 *
 * @param backgroundLuminance 0..1 del fondo detrás de la superficie. 0.5 = neutro, que es lo que pasan
 * las superficies estáticas; quien pueda medir su fondo (el minirreproductor sobre la portada) pasa el
 * valor real y el cristal se adapta.
 */
@Composable
fun Modifier.liquidGlassInteractive(
    config: GlassEffectConfig,
    shape: CornerBasedShape = CircleShape,
    backgroundLuminance: Float = 0.5f,
    interactive: Boolean = true,
    pressedScale: Float = 1.12f,
    minScrim: Float = 0.12f,
    /** What the glass shows. Default: the NavHost's layer — only for surfaces OUTSIDE it (row 281). */
    backdrop: Backdrop = LocalAppBackdrop.current,
    /** Row 1156: true while the surface slides on its own; the glass keeps its blur and tint, without the lens and the shadow. */
    moving: () -> Boolean = { false },
): Modifier {
    if (!isGlassSupported()) return this
    val density = LocalDensity.current
    val press = rememberGlassPressState()
    val resolutionScale = glassResolutionScale(config.blurRadius)
    // Los parámetros en píxeles actúan sobre la capa reducida, así que se premultiplican por la escala
    // para que el tamaño visual no cambie.
    val baseBlurPx = with(density) { config.blurRadius.dp.toPx() } * resolutionScale
    val pressBlurPx = with(density) { 2.dp.toPx() } * resolutionScale
    val saturation = glassSaturation(config.vibrancy)
    val scrimColor = if (config.surfaceTintColor.isSpecified) {
        config.surfaceTintColor
    } else if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White
    } else {
        // Row 341: the darkening ramp keeps its job (no white wash over a bright cover) in the
        // cover's own dark colour.
        // Row 1023: in the new design, BitChord's fixed tint instead of the cover's.
        (if (AuraFixedGlass.on) AuraFixedGlass.Tint else AuraPalette.CoverGlassTint) ?: Color.Black
    }
    // El deslizador del usuario es el TOPE de la rampa, nunca un valor fijo. Si lo bajó por debajo del
    // suelo, el suelo cede: mandar él es más importante que mi mínimo.
    val maxScrim = config.surfaceOpacity.coerceIn(0f, 1f)
    val floor = minScrim.coerceAtMost(maxScrim)

    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (saturation != 1f) {
                colorControls(saturation = saturation)
            }
            val blurPx = LiquidGlassMath.blurRadiusPx(
                basePx = baseBlurPx,
                luminance = backgroundLuminance,
                pressPx = pressBlurPx * (if (interactive) press.pressProgress else 0f),
            )
            if (blurPx > 0f) {
                blur(blurPx)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !moving()) {
                lens(
                    refractionHeight = LiquidGlassMath.lensHeightPx(
                        minDimension = size.minDimension,
                        pressPx = pressBlurPx * (if (interactive) press.pressProgress else 0f),
                    ),
                    refractionAmount = LiquidGlassMath.lensAmountPx(size.minDimension),
                    // Apagado a propósito: ver el punto 2 de la documentación de arriba.
                    depthEffect = false,
                    chromaticAberration = config.chromaticAberration,
                )
            }
        },
        highlight = { Highlight.Default },
        shadow = { if (moving()) null else Shadow.Default },
        onDrawSurface = {
            val darken = LiquidGlassMath.scrimAlpha(backgroundLuminance, floor, maxScrim)
            if (darken > 0f) {
                drawRect(color = scrimColor.copy(alpha = darken), size = size)
            }
            val p = if (interactive) press.pressProgress else 0f
            if (p > 0f) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.18f * p), Color.Transparent),
                        center = press.touchPosition.takeIf { it != Offset.Zero }
                            ?: Offset(size.width / 2f, size.height / 2f),
                        radius = size.minDimension * 1.2f,
                    ),
                    blendMode = BlendMode.Plus,
                )
            }
        },
        layerBlock = if (interactive) {
            {
                val scale = 1f + (pressedScale - 1f) * press.pressProgress
                scaleX = scale
                scaleY = scale
            }
        } else {
            null
        },
        backdropScale = resolutionScale,
    ).then(
        if (interactive) {
            Modifier.pointerInput(press) { press.observePress(this) }
        } else {
            Modifier
        },
    )
}

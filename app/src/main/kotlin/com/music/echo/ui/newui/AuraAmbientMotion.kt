package iad1tya.echo.music.ui.newui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.ReducedMotion
import iad1tya.echo.music.utils.rememberDeviceThrottle
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.rememberReducedMotion
import kotlinx.coroutines.delay

/**
 * Los colores de la portada, animados en toda la app.
 *
 * 🔴 Dueño (2026-10-07): *"no quiero que agarre el color más fuerte de la portada, quiero que agarre los
 * colores de la portada y estén animados en el app"*.
 *
 * Una sola fase global (0..1, un ciclo cada [PERIOD_MS]) que leen en su fase de DIBUJO todos los fondos
 * ([auraBloom]): cada color de la portada es un lóbulo que orbita despacio y "respira", así que los colores
 * se mueven y se mezclan por la pantalla en lugar de quedarse quietos.
 *
 * ## Contrato de calor y batería (AGENTS regla 7, HALLAZGO-055/060)
 *  · **Un solo reloj** para toda la app, a [TICK_MS] (15 fps), no a la tasa del panel: el movimiento es
 *    tan lento (~1,5 px por paso sobre degradados suaves) que más fotogramas no se verían, y en un panel
 *    LTPO deja que la pantalla baje su tasa de refresco.
 *  · **Solo invalida el DIBUJO** del fondo: nada se recompone. [auraBloom] aísla el contenido de la
 *    pantalla en su propia capa, así que cada paso vuelve a pintar solo los lóbulos (tres blits de una
 *    imagen pequeña ya rasterizada), no la pantalla entera.
 *  · **Se para** con la app en segundo plano o la pantalla apagada (`repeatOnLifecycle(STARTED)`), con la
 *    música en pausa (fila 899), con el Modo rendimiento, con el móvil caliente ([rememberDeviceThrottle]), en equipos de gama baja, con el
 *    ahorro de batería del sistema y si el usuario quitó las animaciones del sistema. Parado, la fase se
 *    queda donde estaba: el fondo se ve igual de colorido, solo quieto.
 *  · Nada se muestrea: ni la pantalla ni la red.
 */
object AuraAmbientMotion {
    /** Fase del ciclo, 0..1. Léela SOLO en fase de dibujo (`onDrawBehind`), nunca en composición. */
    var phase by mutableFloatStateOf(0f)
        private set

    /** Duración de un ciclo completo de los lóbulos. */
    const val PERIOD_MS = 42_000L

    /** Paso del reloj: 15 fps. */
    const val TICK_MS = 66L

    /**
     * Paso del reloj mientras la barra y la píldora de cristal están en pantalla (dueño 2026-12-02): 7,5 fps. Cada
     * paso invalida el fondo, que es la fuente que muestrean, así que cada paso les cuesta volver a desenfocar;
     * a mitad de pasos, la mitad de desenfoques. El lóbulo más rápido avanza ~13 px por paso sobre un degradado de
     * ~700 px de radio.
     */
    const val GLASS_TICK_MS = 133L

    /** Pura, para test: el paso del reloj según haya cristal muestreando el fondo o no. */
    fun tickMs(behindGlass: Boolean): Long = if (behindGlass) GLASS_TICK_MS else TICK_MS

    /** Cada cuántos pasos se vuelve a mirar el ahorro de batería (~5 s): una llamada al sistema barata. */
    private const val POWER_CHECK_TICKS = 75

    internal fun advance(elapsedMs: Long) {
        phase = nextPhase(phase, elapsedMs)
    }

    /** Pura, para test: avanza la fase [elapsedMs] y la mantiene en 0..1. */
    fun nextPhase(current: Float, elapsedMs: Long): Float {
        val next = current + elapsedMs.toFloat() / PERIOD_MS
        return next - kotlin.math.floor(next)
    }

    /** Pura, para test: ¿puede moverse el fondo? */
    fun motionAllowed(
        highPerformanceMode: Boolean,
        deviceHot: Boolean,
        lowTier: Boolean,
        powerSave: Boolean,
        systemAnimationsOff: Boolean,
    ): Boolean = !(highPerformanceMode || deviceHot || lowTier || powerSave || systemAnimationsOff)

    // Row 771: the check lives in the shared ReducedMotion helper (also used by the rhythm pulse and the lyrics glow).
    internal fun systemAnimationsOff(context: Context): Boolean = ReducedMotion.systemAnimationsOff(context)

    internal fun powerSave(context: Context): Boolean = ReducedMotion.powerSave(context)

    @Composable
    internal fun Ticker(behindGlass: Boolean) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val highPerformanceMode by rememberPreference(HighPerformanceModeKey, false)
        val deviceHot = rememberDeviceThrottle()
        // Row 1383: a «light effects» phone keeps the ground's colours still too (the same still state as a LOW phone).
        val lowTier = remember { DeviceCapabilities.tier(context) == DeviceTier.LOW || DeviceCapabilities.lightEffects(context) }
        // Row 899 (plan phase 7, «bucles que paran en pausa»): with the music paused the clock stops and the colours
        // stay where they are; it goes on from there when playback does (cast-aware).
        val playerConnection = LocalPlayerConnection.current
        val playing by (playerConnection?.isEffectivelyPlaying?.collectAsState() ?: remember { mutableStateOf(false) })
        // Row 1282: battery saver or «Quitar animaciones» (event-driven, row 771) — no clock at all; it used to keep waking at
        // 15 fps (7.5 under the glass) only to stand still. Leaving the composition cancels the effect; it starts again when the signal clears.
        if (rememberReducedMotion()) return

        LaunchedEffect(highPerformanceMode, deviceHot, lowTier, playing, lifecycle, behindGlass) {
            if (highPerformanceMode || deviceHot || lowTier || !playing) return@LaunchedEffect
            val tick = tickMs(behindGlass)
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var ticks = 0
                var still = !motionAllowed(
                    highPerformanceMode = false,
                    deviceHot = false,
                    lowTier = false,
                    powerSave = powerSave(context),
                    systemAnimationsOff = systemAnimationsOff(context),
                )
                var last = android.os.SystemClock.uptimeMillis()
                while (true) {
                    delay(tick)
                    val now = android.os.SystemClock.uptimeMillis()
                    if (++ticks >= POWER_CHECK_TICKS) {
                        ticks = 0
                        still = powerSave(context) || systemAnimationsOff(context)
                    }
                    // Clamp: after a long suspension the lobes continue from where they were, no jump.
                    if (!still) advance((now - last).coerceAtMost(tick * 3))
                    last = now
                }
            }
        }
    }
}

/**
 * Pon esto UNA vez en la raíz de la interfaz nueva (MainActivity, junto a [AuraPaletteSync]): es el único
 * reloj de los fondos animados de toda la app.
 */
@Composable
fun AuraAmbientMotionTicker(behindGlass: Boolean = false) = AuraAmbientMotion.Ticker(behindGlass)

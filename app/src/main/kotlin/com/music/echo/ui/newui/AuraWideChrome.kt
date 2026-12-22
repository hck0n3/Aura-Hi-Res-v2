package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * # Pantalla ancha de Aura — plegable abierto, tableta
 *
 * 🔴 Dueño (2026-10-15): *«en el modo plegable no me gusta la interfaz, no se parece a la normal»* y, con
 * capturas de Spotify: *«quiero solo la barra flotante de abajo»*, la barra de abajo que comparte fila con el
 * minirreproductor al sonar, y *«si toco el minirreproductor se expande el reproductor en pantalla dividida…
 * pero podemos elegir si no queremos verlo dividido, con el botón de arriba a la izquierda»*.
 *
 * ## Qué hay (todo en ventanas ≥ 600 dp, y solo con la interfaz nueva)
 *  · **Barra flotante de abajo** ([AuraWideNavCapsule], en `AuraShell.kt`): las MISMAS celdas de la barra del
 *    móvil dentro de una cápsula. Sin música, centrada (~78 % del ancho); con música, a la izquierda y el
 *    minirreproductor a su derecha, en la misma fila.
 *  · **Reproductor dividido** (por defecto): al expandir el minirreproductor el reproductor ocupa el panel
 *    DERECHO ([auraWidePlayerPaneWidth]) y la pantalla en la que estabas se queda a la izquierda, con su barra de
 *    navegación; entre las dos, una barrita que se arrastra ([AuraSplitDivider]). El botón de arriba a la izquierda ([AuraWidePlayerMode.onToggle]) lo pasa a pantalla completa y
 *    de vuelta; la elección se recuerda (`AuraWidePlayerSplitKey`).
 *
 * Se quitó el riel lateral y el panel «sonando ahora» de la primera versión de esta ronda: eran la respuesta
 * equivocada a la misma queja (la barra de Spotify es horizontal y flotante).
 */

/**
 * Cómo está el reproductor en una ventana ancha. `null` (móvil y clásico) = no hay modo: el reproductor es el de
 * siempre. Lo provee `MainActivity` alrededor del reproductor y lo lee [AuraPlayer] para (a) elegir su forma por
 * el ancho de SU panel y no por el de la ventana, y (b) dibujar el botón de alternar.
 */
@Immutable
class AuraWidePlayerMode(
    /** true = el reproductor es el panel derecho; false = pantalla completa. */
    val split: Boolean,
    val onToggle: () -> Unit,
    /**
     * La píldora del minirreproductor es estrecha (< 460 dp): como la de Spotify, deja los botones de «me gusta»,
     * «salida de audio» y play/pausa, y anterior/siguiente quedan en el reproductor y en el deslizamiento.
     */
    val miniCompact: Boolean = false,
    /**
     * Insets the two cards are drawn with (status bar / navigation bar), so the player can clip ITS ground to the
     * same card the frame cuts out — see [AuraSplitPaneCardShape]. Only meaningful when [split].
     */
    val cardTopInset: Dp = 0.dp,
    val cardBottomInset: Dp = 0.dp,
    /** Row 1998: the open player's own width when [split] (the mini player's row may be wider, [auraWideMiniPaneWidth]). */
    val paneWidth: Dp = Dp.Unspecified,
)

val LocalAuraWidePlayerMode = staticCompositionLocalOf<AuraWidePlayerMode?> { null }

/**
 * Margen extra de la izquierda del minirreproductor cuando comparte fila con la cápsula de navegación y el
 * reproductor NO es un panel (modo pantalla completa). 0 en cualquier otro caso.
 */
val LocalAuraMiniStartInset = staticCompositionLocalOf { 0.dp }

/** Alto de aire entre la fila de la barra/minirreproductor y el borde de abajo, en ventanas anchas. */
val AuraWideBarMargin: Dp = 8.dp

/**
 * Ancho de la fila del minirreproductor en una ventana de [windowWidth]: ~46 % del ancho, entre 340 y 520 dp, para que el
 * título quepa junto a sus botones. Pura, para test.
 */
fun auraWideMiniPaneWidth(windowWidth: Dp): Dp = (windowWidth * 0.46f).coerceIn(340.dp, 520.dp)

/**
 * Row 1998 (owner 2026-12-22, unfolded Fold, option «B · La página manda»): how narrow and how wide the open player's pane may be
 * dragged in a window [windowWidth] wide; the page keeps at least 360 dp (300 in the narrowest windows). Pure, for test.
 */
fun auraWidePlayerPaneRange(windowWidth: Dp): ClosedRange<Dp> =
    AURA_PANE_SIX_BUTTONS..maxOf(300.dp, minOf(windowWidth - 360.dp, 620.dp))

/**
 * Row 1998: the open player's pane: 38 % of the window so the page keeps 62 %, or the share [fraction] the user
 * left the divider at (0 = never moved). It was 46 % (340 to 520 dp), which left the page of an unfolded Fold narrower than its
 * outer screen's content. Row 2090: never wider than the cover can fill at this [windowHeight] less the
 * [systemBars] and the player's [textHeight] at the user's font scale, so a large tablet gets a larger cover instead of a hole. The page
 * never keeps less than its 62 %. The previous design ([textHeight] null) stays under 410 dp. Pure, for test.
 */
fun auraWidePlayerPaneWidth(windowWidth: Dp, windowHeight: Dp, systemBars: Dp, textHeight: Dp?, fraction: Float = 0f): Dp {
    val range = auraWidePlayerPaneRange(windowWidth)
    if (fraction <= 0f || fraction.isNaN()) {
        if (textHeight == null) return (windowWidth * 0.38f).coerceIn(300.dp, 410.dp)
        return minOf(windowWidth * 0.38f, windowHeight - systemBars - textHeight - AURA_PANE_AROUND_COVER, range.endInclusive)
            .coerceAtLeast(300.dp)
    }
    return (windowWidth * fraction).coerceIn(range.start, range.endInclusive)
}

/**
 * Ancho de la cápsula de navegación. Con música comparte fila con el minirreproductor: lo que sobra a la
 * izquierda de su fila ([paneWidth]). Sin música: ~78 % de la ventana, con tope. Pura, para test.
 */
fun auraWideNavWidth(windowWidth: Dp, playerVisible: Boolean, paneWidth: Dp = auraWideMiniPaneWidth(windowWidth)): Dp =
    if (playerVisible) {
        (windowWidth - paneWidth - AuraFloatingInset * 2 - AuraWideNavGap)
            .coerceAtLeast(240.dp)
    } else {
        (windowWidth * 0.78f).coerceAtMost(720.dp)
    }

/** Row 1998: the split sheet's width, read while measuring: it changes once per flip without recomposing the shell. */
fun Modifier.auraPaneHostWidth(width: () -> Dp): Modifier = layout { measurable, constraints ->
    val w = width().roundToPx().coerceIn(0, constraints.maxWidth)
    val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
    layout(w, placeable.height) { placeable.place(0, 0) }
}

/** Row 1998: past this progress of the sheet the mini pill has faded out ([BottomSheetVisuals.miniAlpha]) and only the pane is left. */
const val AURA_MINI_PANE_GONE_PROGRESS = 0.24f

/**
 * Row 1998: the white bar between the page and the open player. Dragging it moves only the bar; on release [onPaneWidth] gets the
 * new width once (one relayout, nothing per frame). A double tap asks for the default share ([onReset]). TalkBack adjusts it as a
 * slider. The caller aligns it to the centre of the window's end edge; [shown] (0..1) is read while drawing.
 */
@Composable
fun AuraSplitDivider(
    windowWidth: Dp,
    paneWidth: Dp,
    shown: () -> Float,
    onPaneWidth: (Dp) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val range = auraWidePlayerPaneRange(windowWidth)
    if (range.endInclusive - range.start < 1.dp) return
    // The pane is at the END edge: dragging toward it narrows the player.
    val towardEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    // How far the bar is from the boundary, in px toward the end edge; back to 0 when the pane takes its new width.
    var moved by remember(paneWidth, windowWidth) { mutableFloatStateOf(0f) }
    val setPane by rememberUpdatedState(onPaneWidth)
    val reset by rememberUpdatedState(onReset)
    val label = stringResource(R.string.cd_player_split_divider)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(end = paneWidth - AuraSplitDividerTouchWidth / 2)
            .offset { IntOffset(moved.roundToInt(), 0) }
            .size(AuraSplitDividerTouchWidth, AuraSplitDividerTouchHeight)
            .pointerInput(paneWidth, windowWidth, towardEnd) {
                fun settle() {
                    val target = (paneWidth - moved.toDp()).coerceIn(range.start, range.endInclusive)
                    if (abs((target - paneWidth).value) < 1f) moved = 0f else setPane(target)
                }
                detectHorizontalDragGestures(onDragEnd = { settle() }, onDragCancel = { moved = 0f }) { change, amount ->
                    change.consume()
                    moved = (moved + amount * towardEnd).coerceIn(
                        (paneWidth - range.endInclusive).toPx(),
                        (paneWidth - range.start).toPx(),
                    )
                }
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset() }) }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(paneWidth.value, range.start.value..range.endInclusive.value)
                setProgress { setPane(it.dp.coerceIn(range.start, range.endInclusive)); true }
            },
    ) {
        Box(
            Modifier
                .size(5.dp, 52.dp)
                .graphicsLayer { alpha = 0.85f * shown() }
                .background(Color.White, CircleShape),
        )
    }
}

private val AuraSplitDividerTouchWidth = 24.dp
private val AuraSplitDividerTouchHeight = 72.dp

/** Hueco entre la cápsula y el minirreproductor. */
val AuraWideNavGap: Dp = 10.dp

/**
 * Ancho de la ventana desde el que el héroe de un álbum / artista / playlist deja de ser un cuadrado a todo el
 * ancho y pasa a ser una banda de 320 dp. Era 840 dp, que ningún plegable alcanza: el panel de un Z Fold abierto
 * mide ~645 dp, así que su héroe era un cuadrado de 645 dp — «todo gigante» (dueño, 2026-10-15).
 */
internal val AURA_WIDE_HERO_MIN_WIDTH = 560.dp

/** Ancho de ventana máximo que sigue la escala de tarjetas de Inicio — un móvil grande. Más allá no crecen. */
internal val AURA_HOME_REFERENCE_MAX_WIDTH = 430.dp

/**
 * Columnas de una cuadrícula «ver todo» (álbumes favoritos, álbumes/vídeos de un artista…). Dos en un móvil — lo
 * que ya se enviaba — y más según crece el panel, para que una tarjeta mantenga el tamaño del móvil en lugar de
 * estirarse a 300 dp en un plegable abierto. Los vídeos también (dueño 2026-12-06, fila 971: «como la captura», dos
 * columnas de miniaturas 16:9 con el título debajo); antes eran una sola columna de pósteres de 300 dp en el móvil. Pura, para test.
 */
internal fun auraSeeAllColumns(paneWidth: Dp): Int {
    val spacing = 14.dp
    val available = paneWidth - AuraSpacing.Gutter * 2
    val minCard = 168.dp
    val fit = ((available + spacing) / (minCard + spacing)).toInt()
    return fit.coerceAtLeast(2)
}

/** Ancho de una celda de esa cuadrícula con [columns] columnas (los mismos márgenes y huecos de 14 dp). Pura, para test. */
internal fun auraSeeAllCellWidth(paneWidth: Dp, columns: Int): Dp =
    ((paneWidth - AuraSpacing.Gutter * 2 - 14.dp * (columns - 1)) / columns).coerceAtLeast(0.dp)

// ── Tarjetas, como Spotify ────────────────────────────────────────────────────────────────────────

/** Hueco entre las dos tarjetas y hasta el borde de la ventana. */
val AuraSplitCardGap: Dp = 10.dp

/** Esquinas de las tarjetas. */
val AuraSplitCardCorner: Dp = 22.dp

/** Aire extra bajo la barra de estado: lo justo para que la tarjeta no pise los iconos del sistema. */
val AuraSplitCardTopExtra: Dp = 6.dp

/** Aire extra sobre el inset de abajo; MENOR que el margen de la cápsula (8 dp) para que ésta quede DENTRO de la tarjeta. */
val AuraSplitCardBottomExtra: Dp = 2.dp

/**
 * Row 1296 (owner 2026-12-14, unfolded foldable, «Opción 2 · Cada tarjeta con su color, los dos apagados hacia un oscuro
 * común»): the mockup's values (`opcion-2.html`). Each card keeps its tone (the page's, the song's) pulled [AURA_SPLIT_CARD_DIM]
 * of the way toward [AuraSplitCardDimBase]; the window around and between them is [AuraSplitFrameGround]; each card has a
 * [AuraSplitCardEdgeWidth] edge of [AuraSplitCardEdge]. Only on the new design's deep ground ([AuraPalette.FlatGround]).
 */
val AuraSplitCardDimBase = Color(0xFF0C0D10)
const val AURA_SPLIT_CARD_DIM = 0.45f
val AuraSplitFrameGround = Color(0xFF07080A)
val AuraSplitCardEdge = Color.White.copy(alpha = 0.10f)
val AuraSplitCardEdgeWidth: Dp = 1.dp

/** How far the two cards show (0 collapsed … 1), from the sheet's progress: the frame's alpha. Pure, for test. */
fun auraSplitCardsShown(progress: Float): Float = ((progress - 0.15f) / 0.6f).coerceIn(0f, 1f)

/**
 * Row 1296: [tone] pulled [shown] × [AURA_SPLIT_CARD_DIM] of the way toward [AuraSplitCardDimBase], channel by channel in sRGB
 * as the mockup mixes it. [shown] 0 = [tone] itself. Pure, for test.
 */
fun auraSplitCardTone(tone: Color, shown: Float): Color {
    if (shown <= 0f) return tone
    val f = AURA_SPLIT_CARD_DIM * shown.coerceAtMost(1f)
    val base = AuraSplitCardDimBase
    return Color(
        red = tone.red + (base.red - tone.red) * f,
        green = tone.green + (base.green - tone.green) * f,
        blue = tone.blue + (base.blue - tone.blue) * f,
        alpha = tone.alpha,
    )
}

/**
 * Rectángulos de las dos tarjetas en una ventana de [width] × [height] px, en el orden (izquierda, derecha). Pura,
 * para test. La izquierda termina medio hueco antes del borde del panel y la derecha empieza medio hueco después, así
 * que el hueco entre ellas mide [gap] enteros y está centrado en el límite del panel.
 */
fun auraSplitCardRects(
    width: Float,
    height: Float,
    paneWidth: Float,
    gap: Float,
    top: Float,
    bottom: Float,
): Pair<Rect, Rect> {
    val boundary = width - paneWidth
    val y0 = top
    val y1 = height - bottom
    return Rect(gap, y0, boundary - gap / 2f, y1) to Rect(boundary + gap / 2f, y0, width - gap, y1)
}

/**
 * The RIGHT card (the player's), in the coordinates of the player pane itself, as a clip for the player's ground.
 *
 * Owner 2026-10-20 (unfolded Z Fold): *«cuando expando el mini reproductor y lo minimizo se ve un pequeño destello en la
 * parte de arriba cuando hace la animación»*. The sheet's ground layer fills the WHOLE pane, status-bar strip included,
 * and fades in with `BottomSheetVisuals.backgroundAlpha` (reaches 1 at progress ≈ 0.6) — its bloom / wash are strongest
 * at the TOP edge. [AuraSplitCardsFrame] only covers that strip with the plain ground from progress 0.15 to 0.75. For the
 * middle of the flip both are translucent, so the cover's hue showed in the strip above the card and then vanished: a
 * glint, in both directions. Clipping the ground to the card keeps the strip free of it: what is left there is the
 * screen fading to the flat ground, monotonically.
 *
 * The rectangle is the card grown by one pixel on every side, so the frame's anti-aliased hole edge always overlaps
 * the clip's and no seam of the screen behind can show through at the end of the flip.
 */
@Immutable
data class AuraSplitPaneCardShape(val topInset: Dp, val bottomInset: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = density.density
        val card = auraSplitCardRects(
            width = size.width,
            height = size.height,
            paneWidth = size.width,
            gap = AuraSplitCardGap.value * d,
            top = (topInset + AuraSplitCardTopExtra).value * d,
            bottom = (bottomInset + AuraSplitCardBottomExtra).value * d,
        ).second
        return Outline.Rounded(RoundRect(card.inflate(1f), CornerRadius(AuraSplitCardCorner.value * d + 1f)))
    }
}

/**
 * Marco de las dos tarjetas del reproductor dividido (dueño, 2026-10-15, captura de Spotify: *«los bordes de las
 * divisiones… estilo tarjetas, pero que siempre se vean bien con mi diseño»*).
 *
 * Es una capa SIN medidas ni toques: pinta el fondo de la app ([AuraPalette.Ground]) en todo lo que queda FUERA de dos
 * rectángulos de esquinas redondeadas (trazado par-impar). La pantalla de la izquierda y el reproductor de la derecha
 * siguen componiéndose exactamente como antes, solo que se ven recortados en tarjeta con su hueco — por eso no puede
 * descolocar el contenido, que es lo que habría hecho meter márgenes en la hoja del reproductor (su posición
 * colapsada se calcula con la ventana entera).
 *
 * Aparece con el progreso de la hoja ([progress], leído en la fase de dibujo: ninguna recomposición por fotograma) y
 * con el reproductor colapsado tiene alfa 0, así que no se dibuja. Estática: sin animaciones ni muestreo de pantalla.
 */
@Composable
fun AuraSplitCardsFrame(
    paneWidth: Dp,
    topInset: Dp,
    bottomInset: Dp,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    // Row 1296: while this frame is composed the two cards' grounds darken with it ([AuraPalette.splitCardsShown], read only
    // while drawing): the page and the player redraw on the frames of the sheet's flip, never at rest.
    val currentProgress by rememberUpdatedState(progress)
    DisposableEffect(Unit) {
        val shown = { auraSplitCardsShown(currentProgress()) }
        AuraPalette.splitCardsShown = shown
        onDispose { if (AuraPalette.splitCardsShown === shown) AuraPalette.splitCardsShown = null }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            // No alpha layer here: a window-sized alpha layer is an OFFSCREEN buffer (≈16 MB on an
            // unfolded Fold) re-composited on every frame of the flip. The path is ONE draw op, so its alpha goes
            // straight into the paint, read in the draw phase — identical pixels, no buffer, no recomposition.
            .drawWithCache {
                val (left, right) = auraSplitCardRects(
                    width = size.width,
                    height = size.height,
                    paneWidth = paneWidth.toPx(),
                    gap = AuraSplitCardGap.toPx(),
                    top = (topInset + AuraSplitCardTopExtra).toPx(),
                    bottom = (bottomInset + AuraSplitCardBottomExtra).toPx(),
                )
                val corner = CornerRadius(AuraSplitCardCorner.toPx())
                val frame = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(0f, 0f, size.width, size.height))
                    addRoundRect(RoundRect(left, corner))
                    addRoundRect(RoundRect(right, corner))
                }
                // Row 1296: on the new design's deep ground the frame is the mockup's near-black (no longer row 1131's deep
                // ground) and each card gets its thin edge, drawn just inside it.
                val edge = Stroke(width = AuraSplitCardEdgeWidth.toPx())
                val edgeCorner = CornerRadius(AuraSplitCardCorner.toPx() - edge.width / 2f)
                val leftEdge = left.deflate(edge.width / 2f)
                val rightEdge = right.deflate(edge.width / 2f)
                onDrawBehind {
                    val a = auraSplitCardsShown(progress())
                    if (a > 0f && AuraPalette.FlatGround) {
                        drawPath(frame, AuraSplitFrameGround, alpha = a)
                        drawRoundRect(AuraSplitCardEdge, leftEdge.topLeft, leftEdge.size, cornerRadius = edgeCorner, style = edge, alpha = a)
                        drawRoundRect(AuraSplitCardEdge, rightEdge.topLeft, rightEdge.size, cornerRadius = edgeCorner, style = edge, alpha = a)
                    } else if (a > 0f) {
                        val ground = AuraPalette.GroundDrawn
                        drawPath(frame, ground, alpha = a)
                    }
                }
            },
    )
}

/** Height of everything but the cover in the split pane (header, controls, buttons) and its texts, less the cover's two side margins. */
private val AURA_PANE_AROUND_COVER = 233.dp

/** Six 48 dp buttons (Android's minimum touch target): the narrowest player pane. */
private val AURA_PANE_SIX_BUTTONS = 288.dp

/** From this pane width on its bottom row holds seven buttons of 48 dp with a margin at each side (row 1998). */
internal val AURA_PANE_SEVEN_BUTTONS_MIN = 352.dp

/** Side margin of that row: 14 dp, or what is left once every button has its 48 dp. Pure. */
internal fun auraPaneRowSidePadding(paneWidth: Dp): Dp {
    val buttons = if (paneWidth >= AURA_PANE_SEVEN_BUTTONS_MIN) 7 else 6
    return ((paneWidth - 48.dp * buttons) / 2).coerceIn(0.dp, 14.dp)
}

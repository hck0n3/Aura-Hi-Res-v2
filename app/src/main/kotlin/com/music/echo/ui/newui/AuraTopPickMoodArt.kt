package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/*
 * Registry row 1054: BitChord's Mood for You artwork for its seven moods — a flat colour and one pale outline emblem that moves:
 * the bolt strobes, the stones sway, the spiral unwinds, the star twists, the rings draw in, the dashed heart's dashes march and
 * the heart beats, each on its own loop length.
 *
 * Battery (rule 7): the loop runs only while [animate] — the card holds the row's one moving slot, Inicio is shown and the row is
 * at rest ([AuraTopPicks.kt]); otherwise the emblem is drawn once at rest and asks for no frame. Each frame of the loop is a
 * redraw of this canvas only (the phase is read in the draw), at most one every [AURA_MOOD_FRAME_GAP_MS] (BitChord's 30 fps cap).
 *
 * Adapted from kushagrasinghx/BitChord (GPL-3.0), sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/
 * TopPicksShelf.kt (`MoodStyle`, `MoodArt`, `loopPhase`, `EmblemCache`, `drawEmblem` and its shapes).
 */

/** A mood's colours and loop: the flat ground, the emblem's stroke, its loop length and the caption's small line. */
internal class AuraMoodStyle(
    val background: Color,
    val stroke: Color,
    val periodMs: Int,
    val eyebrow: Color = lerp(stroke, Color.White, 0.35f),
)

internal fun AuraTopPickMood.style(): AuraMoodStyle = when (this) {
    AuraTopPickMood.ENERGY -> AuraMoodStyle(Color(0xFF1EBD38), Color(0xFFE2F6A2), 3_000, Color(0xFFE8FF9C))
    AuraTopPickMood.RELAX -> AuraMoodStyle(Color(0xFF31AFF3), Color(0xFFB4E9FF), 5_600, Color(0xFFD6F3FF))
    AuraTopPickMood.FEELING_BLUE -> AuraMoodStyle(Color(0xFF253AB2), Color(0xFF6CC4FF), 3_700, Color(0xFFA9DBFF))
    AuraTopPickMood.FEEL_GOOD -> AuraMoodStyle(Color(0xFFF2A900), Color(0xFFFFE8A0), 4_000, Color(0xFFFFF27A))
    AuraTopPickMood.FOCUS -> AuraMoodStyle(Color(0xFFF28400), Color(0xFFFFD6A4), 3_600, Color(0xFFFFE2B8))
    AuraTopPickMood.HEARTBREAK -> AuraMoodStyle(Color(0xFFEA3520), Color(0xFFFFA690), 2_700, Color(0xFFFFC9BC))
    AuraTopPickMood.LOVE -> AuraMoodStyle(Color(0xFFF34CA0), Color(0xFFFFB8DC), 1_700, Color(0xFFFFD0EA))
}

internal fun AuraTopPickMood.titleRes(): Int = when (this) {
    AuraTopPickMood.ENERGY -> R.string.aura_mood_energy
    AuraTopPickMood.RELAX -> R.string.aura_mood_relax
    AuraTopPickMood.FEELING_BLUE -> R.string.aura_mood_feeling_blue
    AuraTopPickMood.FEEL_GOOD -> R.string.aura_mood_feel_good
    AuraTopPickMood.FOCUS -> R.string.aura_mood_focus
    AuraTopPickMood.HEARTBREAK -> R.string.aura_mood_heartbreak
    AuraTopPickMood.LOVE -> R.string.aura_mood_love
}

internal fun AuraTopPickMood.lineRes(): Int = when (this) {
    AuraTopPickMood.ENERGY -> R.string.aura_mood_energy_line
    AuraTopPickMood.RELAX -> R.string.aura_mood_relax_line
    AuraTopPickMood.FEELING_BLUE -> R.string.aura_mood_feeling_blue_line
    AuraTopPickMood.FEEL_GOOD -> R.string.aura_mood_feel_good_line
    AuraTopPickMood.FOCUS -> R.string.aura_mood_focus_line
    AuraTopPickMood.HEARTBREAK -> R.string.aura_mood_heartbreak_line
    AuraTopPickMood.LOVE -> R.string.aura_mood_love_line
}

/** BitChord's MOTION_FRAME_GAP_MS: a decoration never needs more than ~30 frames a second. */
private const val AURA_MOOD_FRAME_GAP_MS = 25L

/**
 * BitChord's `loopPhase`: a 0→1 loop of [periodMs], running only while [animate] and held wherever it is otherwise, carried on
 * from there after (a loop that went back to its start at every pause would jump). Read it only in a draw lambda.
 */
@Composable
private fun auraArtLoopPhase(key: Any, periodMs: Int, animate: Boolean): MutableFloatState {
    val phase = remember(key) { mutableFloatStateOf(0f) }
    // Row 1383: on a «light effects» phone the drawing holds still (drawn once, at its start).
    val moving = animate && !iad1tya.echo.music.utils.rememberAuraLightTier()
    LaunchedEffect(key, moving) {
        if (!moving) return@LaunchedEffect
        var last = Long.MIN_VALUE
        while (true) {
            withFrameNanos { now ->
                if (last != Long.MIN_VALUE) {
                    phase.floatValue = (phase.floatValue + (now - last) / (periodMs * 1_000_000f)) % 1f
                }
                last = now
            }
            delay(AURA_MOOD_FRAME_GAP_MS)
        }
    }
    return phase
}

/**
 * Review of row 1054 (rule 7, rows 1031-1032): a drawing holds still while its top is under Inicio's top blur, as the animated
 * covers and the «sonando» bars do, so the blur is never redone every frame. [onCovered] goes to the drawing's
 * [auraTopFadeCoverWatch].
 */
private class AuraArtTopFadeQuiet {
    var underTopFade by mutableStateOf(false)
    val onCovered: (Boolean) -> Unit = { covered -> underTopFade = covered }
}

@Composable
private fun rememberAuraArtTopFadeQuiet(): AuraArtTopFadeQuiet = remember { AuraArtTopFadeQuiet() }

/** BitChord's STATION_PERIOD_MS: one full breath of the stations' motion. */
private const val AURA_STATION_PERIOD_MS = 9_000

private val DiscoveryTopColors = listOf(
    Color(0xFF3A2496), Color(0xFF2F4FB0), Color(0xFF3B30A0),
    Color(0xFF2E7FB8), Color(0xFF27988A), Color(0xFF3C8DA8),
)
private val DiscoveryBottomColors = listOf(
    Color(0xFF3A2496), Color(0xFF333EA4), Color(0xFF2F62B6),
    Color(0xFF288B99), Color(0xFF3477BA), Color(0xFF42A296),
)

/** Where each shard meets the edge, as a share of the width; the inner ones swing. */
private val DiscoveryEdges = listOf(0f, 0.24f, 0.44f, 0.62f, 0.78f, 0.91f, 1.02f)
private val DiscoveryInnerArrow = Color(0xFF3C1981).copy(alpha = 0.35f)

private class DiscoveryBrushes(val size: Size, val background: Brush, val top: List<Brush>, val bottom: List<Brush>, val arrow: Brush)

private fun discoveryBrushes(size: Size): DiscoveryBrushes {
    val apex = Offset(size.width, size.height / 2f)
    fun shards(edgeY: Float, colors: List<Color>) = (0 until DiscoveryEdges.lastIndex).map { i ->
        val mid = size.width * (DiscoveryEdges[i] + DiscoveryEdges[i + 1]) / 2f
        val base = colors[i % colors.size]
        Brush.linearGradient(listOf(lerp(base, Color.White, 0.10f), base), start = apex, end = Offset(mid, edgeY))
    }
    return DiscoveryBrushes(
        size = size,
        background = Brush.linearGradient(listOf(Color(0xFF2A869F), Color(0xFF3477BA)), Offset.Zero, Offset(size.width, size.height)),
        top = shards(0f, DiscoveryTopColors),
        bottom = shards(size.height, DiscoveryBottomColors),
        arrow = Brush.horizontalGradient(0f to Color(0xFF502798), 0.55f to Color(0xFF421C88), 1f to Color(0xFF4A2292)),
    )
}

/**
 * BitChord's discovery station: a violet arrow across the card with a fan of blue, indigo and teal shards opening around its
 * tip, which sweep slowly to and fro while [animate].
 */
@Composable
internal fun AuraTopPickDiscoveryArt(animate: Boolean, modifier: Modifier) {
    val quiet = rememberAuraArtTopFadeQuiet()
    val phase = auraArtLoopPhase(Unit, AURA_STATION_PERIOD_MS, animate && !quiet.underTopFade)
    val path = remember { Path() }
    val brushes = remember { arrayOfNulls<DiscoveryBrushes>(1) }
    Canvas(modifier.auraTopFadeCoverWatch(quiet.onCovered).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val w = size.width
        val h = size.height
        val cached = brushes[0]?.takeIf { it.size == size } ?: discoveryBrushes(size).also { brushes[0] = it }
        val p = phase.floatValue
        drawRect(cached.background)
        fun fan(edgeY: Float, shards: List<Brush>, offset: Float) {
            var previous = DiscoveryEdges[0]
            for (i in 1..DiscoveryEdges.lastIndex) {
                val rest = DiscoveryEdges[i]
                val edge = if (i == DiscoveryEdges.lastIndex) rest else rest + 0.06f * moodWave(p, offset + i * 0.11f)
                path.reset()
                path.moveTo(w, h / 2f)
                path.lineTo(w * previous, edgeY)
                path.lineTo(w * edge, edgeY)
                path.close()
                drawPath(path, shards[i - 1])
                previous = edge
            }
        }
        fan(0f, cached.top, 0f)
        fan(h, cached.bottom, 0.5f)
        // The arrow itself, with a darker inner arrow that breathes.
        path.reset()
        path.moveTo(0f, 0f)
        path.lineTo(w, h / 2f)
        path.lineTo(0f, h)
        path.close()
        drawPath(path, cached.arrow)
        val inner = 0.08f + 0.04f * moodWave(p, 0.25f)
        path.reset()
        path.moveTo(0f, h * inner)
        path.lineTo(w * (0.9f - inner), h / 2f)
        path.lineTo(0f, h * (1f - inner))
        path.close()
        drawPath(path, DiscoveryInnerArrow)
    }
}

/** The emblem's square, in card pixels; [x] and [y] take shares of its side. */
private class MoodFrame(val left: Float, val top: Float, val side: Float) {
    fun x(f: Float) = left + side * f
    fun y(f: Float) = top + side * f
    fun at(x: Float, y: Float) = Offset(x(x), y(y))
    val center get() = Offset(x(0.5f), y(0.5f))
}

/** A mood's artwork on a tall Top Picks card: the emblem keeps to the part above the caption. */
@Composable
internal fun AuraTopPickMoodArt(mood: AuraTopPickMood, animate: Boolean, modifier: Modifier) {
    val style = mood.style()
    val quiet = rememberAuraArtTopFadeQuiet()
    val phase = auraArtLoopPhase(mood, style.periodMs, animate && !quiet.underTopFade)
    val cache = remember(mood) { MoodEmblemCache() }
    Canvas(modifier.auraTopFadeCoverWatch(quiet.onCovered).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        drawRect(style.background)
        val w = size.width
        val h = size.height
        // Most of the card's width, but never down into the caption: the emblem keeps to the card's top two thirds.
        val side = minOf(w * 0.84f, h * 0.62f)
        val f = MoodFrame(left = (w - side) / 2f, top = h * 0.37f - side / 2f, side = side)
        val stroke = cache.stroke(2.5.dp.toPx())
        drawMoodEmblem(mood, f, phase.floatValue, style.stroke, stroke, cache)
    }
}

/** One card's drawing state across frames: the emblem's fixed outline built once per size, and the stroke. */
private class MoodEmblemCache {
    private var builtFor = Size.Unspecified
    private val outline = Path()
    val segment = Path()
    val measure = PathMeasure()
    var length = 0f
        private set
    private var strokeWidth = -1f
    private var strokeStyle = Stroke()

    fun outline(size: Size, measured: Boolean = false, build: (Path) -> Unit): Path {
        if (size != builtFor) {
            outline.reset()
            build(outline)
            if (measured) {
                measure.setPath(outline, false)
                length = measure.length
            }
            builtFor = size
        }
        return outline
    }

    fun stroke(width: Float): Stroke {
        if (width != strokeWidth) {
            strokeWidth = width
            strokeStyle = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        }
        return strokeStyle
    }
}

private val TAU = 2f * PI.toFloat()

private fun moodWave(phase: Float, offset: Float): Float = sin(2f * PI.toFloat() * (phase + offset))

private fun DrawScope.drawMoodEmblem(
    mood: AuraTopPickMood,
    f: MoodFrame,
    phase: Float,
    color: Color,
    stroke: Stroke,
    cache: MoodEmblemCache,
) {
    val side = f.side
    when (mood) {
        AuraTopPickMood.ENERGY -> {
            val path = cache.outline(size) { bolt(it, f) }
            // Every loop the bolt flickers: an echo jumps out to either side of it and fades, like a strobe.
            val t = (phase - 0.28f) / 0.26f
            val flash = if (t in 0f..1f) sin(PI.toFloat() * t) else 0f
            if (flash > 0f) {
                translate(left = side * 0.07f * flash) { drawPath(path, color.copy(alpha = 0.55f * flash), style = stroke) }
                translate(left = -side * 0.05f * flash) { drawPath(path, color.copy(alpha = 0.35f * flash), style = stroke) }
            }
            drawPath(path, color, style = stroke)
        }
        AuraTopPickMood.RELAX -> {
            // Three stones, balanced and swaying a little out of step.
            val stones = listOf(
                Triple(0.17f, 0.44f, 0.18f),
                Triple(0.38f, 0.68f, 0.28f),
                Triple(0.66f, 0.84f, 0.36f),
            )
            stones.forEachIndexed { index, (cy, width, height) ->
                val sway = moodWave(phase, index * 0.22f)
                val center = Offset(f.x(0.5f + 0.015f * sway), f.y(cy))
                rotate(degrees = 4f * sway, pivot = center) {
                    drawOval(
                        color = color,
                        topLeft = Offset(center.x - side * width / 2f, center.y - side * height / 2f),
                        size = Size(side * width, side * height),
                        style = stroke,
                    )
                }
            }
        }
        AuraTopPickMood.FEELING_BLUE -> {
            cache.outline(size, measured = true) { spiral(it, f) }
            val length = cache.length
            // Whole, then unwinding from the top, then drawn back in.
            val from: Float
            val to: Float
            when {
                phase < 0.35f -> { from = 0f; to = length }
                phase < 0.8f -> { from = length * easeInOut((phase - 0.35f) / 0.45f); to = length }
                else -> { from = 0f; to = length * easeInOut((phase - 0.8f) / 0.2f) }
            }
            val segment = cache.segment
            segment.reset()
            if (to > from) cache.measure.getSegment(from, to, segment, true)
            drawPath(segment, color, style = stroke)
        }
        AuraTopPickMood.FEEL_GOOD -> {
            val path = cache.outline(size) { star(it, f) }
            val pulse = 0.9f + 0.1f * (0.5f + 0.5f * cos(TAU * phase))
            withTransform({
                rotate(8f * moodWave(phase, 0f), f.center)
                scale(pulse, pulse, f.center)
            }) { drawPath(path, color, style = stroke) }
        }
        AuraTopPickMood.FOCUS -> {
            // Rings drawn in toward the centre: each one shrinks, the innermost fades away and a new one fades in at the edge.
            for (i in 0 until 4) {
                val share = (i + 1 - phase) / 4
                drawCircle(color.copy(alpha = edgeFade(share)), radius = side * 0.5f * share, center = f.center, style = stroke)
            }
        }
        AuraTopPickMood.HEARTBREAK -> {
            val path = cache.outline(size) { heart(it, f) }
            val dash = side * 0.075f
            val gap = side * 0.055f
            drawPath(
                path,
                color,
                style = Stroke(
                    width = stroke.width,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), -phase * (dash + gap) * 2f),
                ),
            )
        }
        AuraTopPickMood.LOVE -> {
            val path = cache.outline(size) { heart(it, f) }
            // Lub-dub: two quick swells, then rest.
            fun bump(at: Float): Float {
                val d = (phase - at) / 0.06f
                return exp(-d * d)
            }
            val beat = 1f + 0.07f * (bump(0.15f) + 0.7f * bump(0.38f))
            scale(beat, beat, f.center) { drawPath(path, color, style = stroke) }
        }
    }
}

/** Fades a ring in at the outer edge and out at the centre. */
private fun edgeFade(share: Float): Float = when {
    share > 0.85f -> (1f - share) / 0.15f
    share < 0.15f -> share / 0.15f
    else -> 1f
}.coerceIn(0f, 1f)

private fun easeInOut(t: Float): Float = 0.5f - 0.5f * cos(PI.toFloat() * t.coerceIn(0f, 1f))

/** Apple's slanted bolt, corner by corner. */
private fun bolt(path: Path, f: MoodFrame) {
    val points = listOf(
        0.486f to 0.123f, 0.886f to 0.123f, 0.532f to 0.509f, 0.877f to 0.509f,
        0.114f to 0.895f, 0.409f to 0.614f, 0.105f to 0.614f,
    )
    path.reset()
    points.forEachIndexed { index, (x, y) ->
        if (index == 0) path.moveTo(f.x(x), f.y(y)) else path.lineTo(f.x(x), f.y(y))
    }
    path.close()
}

/** Four points joined by inward curves. */
private fun star(path: Path, f: MoodFrame) {
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.06f))
    path.quadraticTo(f.x(0.56f), f.y(0.44f), f.x(0.94f), f.y(0.5f))
    path.quadraticTo(f.x(0.56f), f.y(0.56f), f.x(0.5f), f.y(0.94f))
    path.quadraticTo(f.x(0.44f), f.y(0.56f), f.x(0.06f), f.y(0.5f))
    path.quadraticTo(f.x(0.44f), f.y(0.44f), f.x(0.5f), f.y(0.06f))
    path.close()
}

/** Two round lobes and straight sides down to a point. */
private fun heart(path: Path, f: MoodFrame) {
    val r = 0.24f
    path.reset()
    path.moveTo(f.x(0.5f), f.y(0.92f))
    path.lineTo(f.x(0.28f - r * 0.707f), f.y(0.30f + r * 0.707f))
    path.arcTo(Rect(f.x(0.28f - r), f.y(0.30f - r), f.x(0.28f + r), f.y(0.30f + r)), 135f, 195f, false)
    path.arcTo(Rect(f.x(0.72f - r), f.y(0.30f - r), f.x(0.72f + r), f.y(0.30f + r)), 210f, 195f, false)
    path.close()
}

/** A coil that narrows as it falls, like Apple's Feeling Blue twister. */
private fun spiral(path: Path, f: MoodFrame) {
    val turns = 5.5f
    val steps = 320
    path.reset()
    for (k in 0..steps) {
        val t = k.toFloat() / steps
        val angle = PI.toFloat() + t * turns * TAU
        val rx = 0.38f * (1f - 0.72f * t)
        val ry = 0.075f * (1f - 0.55f * t)
        val x = f.x(0.5f + rx * cos(angle))
        val y = f.y(0.10f + 0.78f * t + ry * sin(angle))
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
}

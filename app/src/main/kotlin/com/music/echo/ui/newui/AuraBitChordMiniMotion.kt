/*
 * Row 1045 (owner 2026-12-09): «los botones del mini reproductor no coinciden con los de BitChord y su comportamiento».
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): sharedUi/.../ui/player/PlayerPlayPauseMotion.kt (the play / pause
 * morph and its pulse) and sharedUi/.../ui/player/PlayerSkipMotion.kt (the skip button's arrowhead conveyor), as its
 * MiniPlayer and GlassNavBar accessory draw them. Changes for Aura: drawn over the glyph of an [AuraIconButton] (its 48 dp
 * touch box) instead of replacing an `Icon`; BitChord's foreground and «reduce animation» inputs are folded into `active`
 * (Compose's animator duration scale still applies); no press circle (BitChord draws it only in its full player).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.isFinished
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

// ── Play / pause morph (BitChord PlayerPlayPauseMotion.kt) ───────────────────────────────────────────────────────────────

private const val MORPH_OUTLINE_SAMPLES = 1024
private const val MORPH_OUTER_CHAIN_SAMPLES = 256
private const val MORPH_SPLIT_FRACTION = 0.5f
private const val MORPH_FACE_TOP = 7f / 24f
private const val MORPH_FACE_BOTTOM = 17f / 24f

internal const val AURA_PLAY_PAUSE_THRESHOLD = 0.0001f
internal const val AURA_PLAY_PAUSE_MORPH_DAMPING = Spring.DampingRatioLowBouncy
internal const val AURA_PLAY_PAUSE_MORPH_STIFFNESS = Spring.StiffnessLow
internal const val AURA_PLAY_PAUSE_DIP_SCALE = 0.12f
internal const val AURA_PLAY_PAUSE_DIP_STIFFNESS = 2500f
internal const val AURA_PLAY_PAUSE_DIP_DAMPING = 1f
internal const val AURA_PLAY_PAUSE_DIP_RETURN = 0.03f
internal const val AURA_PLAY_PAUSE_RETURN_STIFFNESS = 322f
internal const val AURA_PLAY_PAUSE_RETURN_DAMPING = 0.68f

internal class AuraPlayPauseMotion(
    val playing: State<Boolean>,
    val visible: State<Boolean>,
) {
    val morph = Animatable(if (playing.value) 1f else 0f, visibilityThreshold = AURA_PLAY_PAUSE_THRESHOLD)
    val pulse = Animatable(1f, visibilityThreshold = AURA_PLAY_PAUSE_THRESHOLD)
    var previousPlaying = playing.value
    var wasVisible = visible.value
    var morphVelocity = 0f
    var pulseVelocity = 0f
}

/** BitChord's `rememberPlayerPlayPauseMotion`: the morph runs only for a change seen while the button is on screen. */
@Composable
internal fun rememberAuraPlayPauseMotion(isPlaying: Boolean, active: Boolean): AuraPlayPauseMotion {
    // BitChord's rememberIsForeground: a change made while the app was in the background (the notification, headphones)
    // snaps instead of replaying on return. The observer clears `wasVisible` on the lifecycle event itself, not on a
    // recomposition that may not run before the window stops.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    val shown = active && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val playingState = rememberUpdatedState(isPlaying)
    val visibleState = rememberUpdatedState(shown)
    val motion = remember { AuraPlayPauseMotion(playingState, visibleState) }
    // Bumped on each ON_RESUME: across a lock / unlock `shown` may never be seen false (no frame between the events), so
    // without it nothing would set `wasVisible` back and the first tap after unlock would snap. Lifecycle events only.
    var resumes by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle, motion) {
        val observer = LifecycleEventObserver { owner, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumes++
            } else if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                motion.wasVisible = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isPlaying, shown, resumes) {
        val changed = isPlaying != motion.previousPlaying
        val animate = changed && motion.wasVisible && shown
        motion.previousPlaying = isPlaying
        motion.wasVisible = shown
        val target = if (isPlaying) 1f else 0f
        if (!animate) {
            motion.morph.snapTo(target)
            motion.pulse.snapTo(1f)
            motion.morphVelocity = 0f
            motion.pulseVelocity = 0f
        } else {
            coroutineScope {
                launch {
                    motion.morph.animateTo(
                        target,
                        spring(AURA_PLAY_PAUSE_MORPH_DAMPING, AURA_PLAY_PAUSE_MORPH_STIFFNESS, visibilityThreshold = AURA_PLAY_PAUSE_THRESHOLD),
                        initialVelocity = motion.morphVelocity,
                    ) { motion.morphVelocity = velocity }
                    motion.morphVelocity = 0f
                }
                launch {
                    launch {
                        motion.pulse.animateTo(
                            AURA_PLAY_PAUSE_DIP_SCALE,
                            spring(AURA_PLAY_PAUSE_DIP_DAMPING, AURA_PLAY_PAUSE_DIP_STIFFNESS, visibilityThreshold = AURA_PLAY_PAUSE_THRESHOLD),
                            initialVelocity = motion.pulseVelocity,
                        ) { motion.pulseVelocity = velocity }
                    }
                    snapshotFlow { abs(motion.pulse.value - AURA_PLAY_PAUSE_DIP_SCALE) <= AURA_PLAY_PAUSE_DIP_RETURN }.first { it }
                    motion.pulse.animateTo(
                        1f,
                        spring(AURA_PLAY_PAUSE_RETURN_DAMPING, AURA_PLAY_PAUSE_RETURN_STIFFNESS, visibilityThreshold = AURA_PLAY_PAUSE_THRESHOLD),
                        initialVelocity = motion.pulseVelocity,
                    ) { motion.pulseVelocity = velocity }
                    motion.pulseVelocity = 0f
                }
            }
        }
    }
    return motion
}

/**
 * Draws BitChord's morph over an [AuraIconButton] whose icon is [play] / [pause] at [glyph] size, centred in the box: at rest
 * the button's own icon (only scaled by the pulse), between the two a single filled path. Draw phase only.
 */
internal fun Modifier.auraPlayPauseMorph(
    motion: AuraPlayPauseMotion,
    play: ImageVector,
    pause: ImageVector,
    tint: Color,
    glyph: Dp,
): Modifier = drawWithCache {
    val geometry = auraMorphContours(play, pause)
    val path = Path()
    val glyphPx = glyph.toPx()
    onDrawWithContent {
        val visible = motion.visible.value && motion.wasVisible
        val playing = motion.playing.value
        val p = if (visible) motion.morph.value.coerceIn(0f, 1f) else if (playing) 1f else 0f
        val pulse = if (visible) motion.pulse.value else 1f
        scale(pulse) {
            // At an endpoint that is still the outgoing state (a reversal), the path is drawn, never the target icon.
            val morphing = geometry != null && ((p > 0f && p < 1f) || (p == 1f) != playing)
            if (!morphing) {
                this@onDrawWithContent.drawContent()
            } else {
                path.rewind()
                for ((from, to) in geometry!!) {
                    var i = 0
                    while (i < from.size) {
                        val x = from[i] + (to[i] - from[i]) * p
                        val y = from[i + 1] + (to[i + 1] - from[i + 1]) * p
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        i += 2
                    }
                    path.close()
                }
                drawInGlyph(glyphPx, play.viewportWidth, play.viewportHeight) { drawPath(path, tint) }
            }
        }
    }
}

/** Scales the vector's viewport onto the [glyphPx] square centred in the button. */
private inline fun DrawScope.drawInGlyph(glyphPx: Float, viewportWidth: Float, viewportHeight: Float, block: DrawScope.() -> Unit) {
    translate((size.width - glyphPx) / 2f, (size.height - glyphPx) / 2f) {
        scale(glyphPx / viewportWidth, glyphPx / viewportHeight, pivot = Offset.Zero) { block() }
    }
}

private val morphContourCache =
    java.util.concurrent.ConcurrentHashMap<Pair<ImageVector, ImageVector>, List<Pair<FloatArray, FloatArray>>>()

private fun auraMorphContours(play: ImageVector, pause: ImageVector): List<Pair<FloatArray, FloatArray>>? {
    if (play.root.size == 0 || pause.root.size == 0) return null
    if (play.root[0] !is VectorPath || pause.root[0] !is VectorPath) return null
    return morphContourCache.getOrPut(Pair(play, pause)) { buildMorphContours(play, pause) }
}

private fun buildMorphContours(play: ImageVector, pause: ImageVector): List<Pair<FloatArray, FloatArray>> {
    val triangle = sampleOutline((play.root[0] as VectorPath).pathData.toPath())
    var left = triangle[0].x
    var right = left
    for (point in triangle) { left = minOf(left, point.x); right = maxOf(right, point.x) }
    val cut = left + (right - left) * MORPH_SPLIT_FRACTION
    val pauseNodes = (pause.root[0] as VectorPath).pathData
    val split = pauseNodes.indexOfLast { it is PathNode.MoveTo }
    val bars = listOf(
        sampleOutline(pauseNodes.subList(0, split).toPath()),
        sampleOutline(pauseNodes.subList(split, pauseNodes.size).toPath()),
    )
    val result = ArrayList<Pair<FloatArray, FloatArray>>(2)
    for (side in 0..1) {
        val half = clipAtCut(triangle, cut, side == 0)
        var top = half[0]
        var bottom = half[0]
        for (point in half) {
            if (point.x == cut) {
                if (top.x != cut || point.y < top.y) top = point
                if (bottom.x != cut || point.y > bottom.y) bottom = point
            }
        }
        val bar = bars[side]
        var faceX = bar[0].x
        for (point in bar) faceX = if (side == 0) maxOf(faceX, point.x) else minOf(faceX, point.x)
        val faceTop = Offset(faceX, pause.viewportHeight * MORPH_FACE_TOP)
        val faceBottom = Offset(faceX, pause.viewportHeight * MORPH_FACE_BOTTOM)
        val from = if (side == 0) outerChain(half, bottom, top) else outerChain(half, top, bottom)
        val to = if (side == 0) outerChain(bar, faceBottom, faceTop) else outerChain(bar, faceTop, faceBottom)
        result.add(Pair(from, to))
    }
    return result
}

private fun sampleOutline(path: Path): List<Offset> {
    val measure = PathMeasure()
    measure.setPath(path, forceClosed = true)
    val length = measure.length
    val points = List(MORPH_OUTLINE_SAMPLES) { measure.getPosition(length * it / MORPH_OUTLINE_SAMPLES) }
    var area = 0f
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        area += a.x * b.y - a.y * b.x
    }
    return if (area < 0f) points.asReversed() else points
}

private fun clipAtCut(points: List<Offset>, cut: Float, left: Boolean): List<Offset> {
    val result = ArrayList<Offset>()
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        val aInside = if (left) a.x <= cut else a.x >= cut
        val bInside = if (left) b.x <= cut else b.x >= cut
        if (aInside) result.add(a)
        if (aInside != bInside) {
            val t = (cut - a.x) / (b.x - a.x)
            result.add(Offset(cut, a.y + (b.y - a.y) * t))
        }
    }
    return result
}

private fun outerChain(points: List<Offset>, start: Offset, end: Offset): FloatArray {
    fun nearest(target: Offset): Int {
        var best = 0
        var distance = Float.POSITIVE_INFINITY
        for (i in points.indices) {
            val dx = points[i].x - target.x
            val dy = points[i].y - target.y
            val candidate = dx * dx + dy * dy
            if (candidate < distance) { distance = candidate; best = i }
        }
        return best
    }
    val chain = ArrayList<Offset>()
    chain.add(start)
    var i = nearest(start)
    val last = nearest(end)
    while (i != last) { chain.add(points[i]); i = (i + 1) % points.size }
    chain.add(end)
    val distances = FloatArray(chain.size)
    for (j in 1 until chain.size) {
        val dx = chain[j].x - chain[j - 1].x
        val dy = chain[j].y - chain[j - 1].y
        distances[j] = distances[j - 1] + sqrt(dx * dx + dy * dy)
    }
    val result = FloatArray(MORPH_OUTER_CHAIN_SAMPLES * 2)
    var segment = 1
    for (j in 0 until MORPH_OUTER_CHAIN_SAMPLES) {
        val d = distances[distances.size - 1] * j / (MORPH_OUTER_CHAIN_SAMPLES - 1)
        while (segment < distances.size - 1 && distances[segment] < d) segment++
        val span = distances[segment] - distances[segment - 1]
        val t = if (span > 0f) (d - distances[segment - 1]) / span else 0f
        result[2 * j] = chain[segment - 1].x + (chain[segment].x - chain[segment - 1].x) * t
        result[2 * j + 1] = chain[segment - 1].y + (chain[segment].y - chain[segment - 1].y) * t
    }
    return result
}

// ── Skip conveyor (BitChord PlayerSkipMotion.kt) ────────────────────────────────────────────────────────────────────────

internal const val AURA_SKIP_DURATION_MS = 600
private const val SKIP_FRONT_GONE = 0.35f
internal const val AURA_SKIP_SETTLED = 0.90f
private const val SKIP_NEW_ONSET = 0.28f
private const val SKIP_MAX_START_SLOPE = 2f
private const val SKIP_MILLIS_PER_SECOND = 1000f

internal class AuraSkipMotion(val active: State<Boolean>) {
    var cycles by mutableStateOf(AnimationState(0f))
    var requestedCycles by mutableIntStateOf(0)
    var targetCycles by mutableStateOf(0f)

    fun onTap() {
        targetCycles = auraSkipTarget(cycles.value, targetCycles)
        requestedCycles++
    }
}

/** Keep the interrupted cycle and at most one pending cycle, never a tap backlog. */
internal fun auraSkipTarget(cycles: Float, target: Float): Float {
    val boundary = cycles - cycles % 1f + 1f
    return if (cycles < target) boundary + 1f else boundary
}

@Composable
internal fun rememberAuraSkipMotion(active: Boolean): AuraSkipMotion {
    val activeState = rememberUpdatedState(active)
    val motion = remember { AuraSkipMotion(activeState) }
    LaunchedEffect(motion.requestedCycles, active) {
        val cycles = motion.cycles
        val target = motion.targetCycles
        val distance = target - cycles.value
        if (!active) {
            motion.cycles = AnimationState(target)
        } else if (distance > 0f) {
            val continuing = !cycles.isFinished
            val velocity = if (continuing && cycles.velocity > 0f) cycles.velocity else {
                distance * SKIP_MILLIS_PER_SECOND / AURA_SKIP_DURATION_MS
            }
            val duration = minOf(
                AURA_SKIP_DURATION_MS,
                (SKIP_MAX_START_SLOPE * distance * SKIP_MILLIS_PER_SECOND / velocity).toInt(),
            ).coerceAtLeast(1)
            val slope = (velocity * duration / (distance * SKIP_MILLIS_PER_SECOND)).coerceIn(0f, SKIP_MAX_START_SLOPE)
            cycles.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = duration,
                    easing = Easing { t -> (slope - 1f) * t * t * t + 2f * (1f - slope) * t * t + slope * t },
                ),
                sequentialAnimation = continuing,
            )
        }
    }
    return motion
}

private class SkipPose(
    val frontScale: Float,
    val frontAlpha: Float,
    val survivorTravel: Float,
    val newScale: Float,
)

private fun skipPose(progress: Float): SkipPose {
    val p = progress.coerceIn(0f, 1f)
    val contraction = (p / SKIP_FRONT_GONE).coerceIn(0f, 1f)
    val growth = skipSmoothStep((p - SKIP_NEW_ONSET) / (AURA_SKIP_SETTLED - SKIP_NEW_ONSET))
    return SkipPose(
        frontScale = 1f - skipSmoothStep(contraction),
        frontAlpha = 1f - skipSmoothStep(contraction * contraction),
        survivorTravel = skipTravel(p / AURA_SKIP_SETTLED),
        newScale = growth,
    )
}

private fun skipSmoothStep(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun skipTravel(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return t + t * t * (1f - t)
}

/** The skip glyph's two arrowhead contours, split once at its last MoveTo (BitChord's `SkipArrows`). */
private class SkipArrows(nodes: List<PathNode>) {
    val back: Path
    val front: Path
    val backCenter: Offset
    val frontCenter: Offset
    val shiftX: Float
    val shiftY: Float

    init {
        val split = nodes.indexOfLast { it is PathNode.MoveTo }
        back = nodes.subList(0, split).toPath()
        front = nodes.subList(split, nodes.size).toPath()
        backCenter = back.getBounds().center
        frontCenter = front.getBounds().center
        shiftX = frontCenter.x - backCenter.x
        shiftY = frontCenter.y - backCenter.y
    }
}

private val skipArrowsCache = java.util.concurrent.ConcurrentHashMap<ImageVector, SkipArrows>()

/**
 * BitChord's skip conveyor over an [AuraIconButton] drawing [skip] (one of [AuraBitChordBarIcons]' skip glyphs: a group squashed
 * to 0.85 of its height around one path of two arrowheads) at [glyph] size: the front arrowhead shrinks away, the back one
 * travels into its place and a new one grows behind it, over 600 ms. At rest, the button's own icon. Draw phase only.
 */
internal fun Modifier.auraSkipConveyor(motion: AuraSkipMotion, skip: ImageVector, tint: Color, glyph: Dp): Modifier {
    val group = skip.root.takeIf { it.size > 0 }?.get(0) as? VectorGroup ?: return this
    val vectorPath = group.takeIf { it.size > 0 }?.get(0) as? VectorPath ?: return this
    val arrows = skipArrowsCache.getOrPut(skip) { SkipArrows(vectorPath.pathData) }
    return drawWithContent {
        val p = motion.cycles.value % 1f
        if (!motion.active.value || p == 0f || p >= AURA_SKIP_SETTLED) {
            drawContent()
        } else {
            val pose = skipPose(p)
            drawInGlyph(glyph.toPx(), skip.viewportWidth, skip.viewportHeight) {
                scale(group.scaleX, group.scaleY, pivot = Offset(group.pivotX, group.pivotY)) {
                    if (pose.frontAlpha > 0f && pose.frontScale > 0f) {
                        scale(pose.frontScale, pivot = arrows.frontCenter) {
                            drawPath(arrows.front, tint, alpha = pose.frontAlpha)
                        }
                    }
                    translate(arrows.shiftX * pose.survivorTravel, arrows.shiftY * pose.survivorTravel) {
                        drawPath(arrows.back, tint)
                    }
                    if (pose.newScale > 0f) {
                        scale(pose.newScale, pivot = arrows.backCenter) {
                            drawPath(arrows.back, tint, alpha = pose.newScale)
                        }
                    }
                }
            }
        }
    }
}

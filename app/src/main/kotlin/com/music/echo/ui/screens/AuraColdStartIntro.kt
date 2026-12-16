package iad1tya.echo.music.ui.screens

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import iad1tya.echo.music.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure black, like the video's own background (owner 2026-12-16: «la mejor adaptación» to a black background — the asset's dark
 * greys were taken down to black and its edges feathered into it), so nothing marks where the square video ends.
 */
private val IntroGround = Color.Black
private const val INTRO_MAX_MS = 1_400L
private const val INTRO_START_MS = 6_000L
private const val INTRO_FADE_MS = 400

/** Row 1581: how much the logo grows as it opens onto the app (past the screen's edges). */
private const val INTRO_REVEAL_SCALE = 4f

/**
 * Owner 2026-12-16: the Aura animation he chose (res/raw/aura_intro.mp4) when the app opens from fully closed. Later the same day:
 * «solo la parte donde palpita dos veces con el sonido y luego entra la app» — the clip is now only his video's 2.15–3.50 s
 * (1.35 s: the logo's two beats with their two sound hits, then it settles), with a 0.12 s fade-in from black; the app enters after it.
 * The opening animation that came before the beats is gone on purpose.
 * Row 1580 (owner, same day: «acelera la animación y quítale el audio … la percepción de iniciar rápido»): the clip plays at
 * 1.5× (0.97 s) with no sound track, so it asks for no audio focus and never ducks the user's music.
 * Row 1581 (owner chose «el latido que se abre»): the clip stops at the peak of the second beat (0.5 s); from that frame the
 * logo grows past the screen's edges while everything fades, opening onto the app that was loading underneath.
 * [content] is the app, drawn underneath from the start; the intro covers it, then fades away when the
 * video ends (or at [INTRO_MAX_MS], or on a tap, or at once if the video cannot play). The square video keeps its proportions in
 * portrait and landscape (the shorter side), its edges blend into [IntroGround] around it. A SurfaceView, so the frames reach the screen in step with
 * the sound even while the app underneath is still starting (a texture view waits for the busy main thread and falls behind the audio).
 * One-off, under 2 s: nothing per frame once it is gone (rule 7).
 */
@Composable
fun AuraColdStartIntro(play: Boolean, content: @Composable () -> Unit) {
    var showing by remember { mutableStateOf(play) }
    Box(Modifier.fillMaxSize()) {
        content()
        if (showing) IntroOverlay(onDone = { showing = false })
    }
}

@Composable
private fun IntroOverlay(onDone: () -> Unit) {
    val context = LocalContext.current
    val alpha = remember { Animatable(1f) }
    val grow = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!ending) {
            ending = true
            scope.launch {
                launch { grow.animateTo(INTRO_REVEAL_SCALE, tween(INTRO_FADE_MS, easing = FastOutSlowInEasing)) }
                alpha.animateTo(0f, tween(INTRO_FADE_MS))
                onDone()
            }
        }
    }
    // The cap counts from the moment the video starts (a slow cold start must not cut it short), plus a bound for a
    // video that never starts at all.
    LaunchedEffect(playing) {
        delay(if (playing) INTRO_MAX_MS else INTRO_START_MS)
        finish()
    }
    val audio = remember { context.getSystemService<AudioManager>() }
    val attributes = remember {
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }
    val focus = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    }
    val player = remember { MediaPlayer() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                runCatching { player.pause() }
                finish()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { player.release() }
            runCatching { audio?.abandonAudioFocusRequest(focus) }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.value }
            .background(IntroGround)
            // Swallows taps meant for the app underneath; a tap ends the intro.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { finish() },
        contentAlignment = Alignment.Center,
    ) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    var started = false
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            if (ending) return
                            if (started) {
                                runCatching { player.setDisplay(holder) }
                                return
                            }
                            started = true
                            runCatching {
                                val afd = ctx.resources.openRawResourceFd(R.raw.aura_intro)
                                afd.use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                                player.setAudioAttributes(attributes)
                                player.setDisplay(holder)
                                player.setOnPreparedListener {
                                    it.start()
                                    playing = true
                                }
                                player.setOnCompletionListener { finish() }
                                player.setOnErrorListener { _, _, _ -> finish(); true }
                                player.prepareAsync()
                            }.onFailure { finish() }
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                            runCatching { player.setDisplay(null) }
                        }
                    })
                }
            },
            // The fade cannot act on a SurfaceView: once the intro ends the poster takes its place and the view is hidden.
            update = { it.visibility = if (ending) View.INVISIBLE else View.VISIBLE },
            modifier = Modifier
                .size(side)
                .introEdges(),
        )
        // After the end only: the video's own final frame stands in for the hidden SurfaceView during the fade. Never before
        // the first frame (row 1356, review): its removal would wait for the busy main thread while the sound already plays.
        if (ending) {
            Image(
                painter = painterResource(R.drawable.aura_intro_poster),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(side)
                    .graphicsLayer {
                        scaleX = grow.value
                        scaleY = grow.value
                    }
                    .introEdges(),
            )
        }
    }
}

/** Soft edges into the ground colour, so the square never shows against the screen around it. */
private fun Modifier.introEdges() = drawWithContent {
    drawContent()
    val edge = size.minDimension * 0.08f
    drawRect(Brush.horizontalGradient(0f to IntroGround, 1f to Color.Transparent, startX = 0f, endX = edge))
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to IntroGround, startX = size.width - edge, endX = size.width))
    drawRect(Brush.verticalGradient(0f to IntroGround, 1f to Color.Transparent, startY = 0f, endY = edge))
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to IntroGround, startY = size.height - edge, endY = size.height))
}

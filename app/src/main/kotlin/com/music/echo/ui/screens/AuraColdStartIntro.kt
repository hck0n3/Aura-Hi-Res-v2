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
import androidx.compose.runtime.withFrameNanos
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
/** Row 1595 (owner: «se corta aveces o se traba»): room for a clip slowed by a busy cold start; it ends by itself at 0.83 s (row 1601). */
private const val INTRO_MAX_MS = 2_000L
private const val INTRO_START_MS = 6_000L
private const val INTRO_FADE_MS = 450
/** Row 1595: the fade waits (at most this long) for the app underneath to draw smoothly, so it never plays in jumps. */
private const val INTRO_SETTLE_MAX_MS = 150L
/** A frame drawn within this time counts as smooth (a 60 Hz frame is 16.7 ms). */
private const val INTRO_SMOOTH_FRAME_NS = 24_000_000L


/**
 * Owner 2026-12-16: the Aura animation he chose (res/raw/aura_intro.mp4) when the app opens from fully closed. Later the same day:
 * «solo la parte donde palpita dos veces con el sonido y luego entra la app» — the clip is now only his video's 2.15–3.50 s
 * (1.35 s: the logo's two beats with their two sound hits, then it settles), with a 0.12 s fade-in from black; the app enters after it.
 * The opening animation that came before the beats is gone on purpose.
 * Row 1580 (owner, same day: «acelera la animación y quítale el audio … la percepción de iniciar rápido»): the clip plays at
 * 1.5× (0.97 s) with no sound track, so it asks for no audio focus and never ducks the user's music.
 * Row 1589 (owner, beta 4: «se corta, no termina … queda en el destello»): the clip no longer stops on the second beat's
 * bright peak. It plays the two beats, lets the logo settle and fades it to black inside the video itself (1.17 s), so the
 * ending is smooth even while the app is starting; then the black overlay fades away onto the app.
 * Row 1595 (owner, beta 5: «al final queda una pantalla negra y luego de golpe muestra la app … debe terminar la animación y
 * desvanecerse … de la manera más fluida»): no fade to black any more. The clip (1.07 s, silent) ends on the settled logo,
 * its last frame (the poster) stands in for the hidden video, and the logo and its ground dissolve together into the app
 * over [INTRO_FADE_MS], once the app underneath draws smoothly (two quick frames in a row, at most [INTRO_SETTLE_MAX_MS]).
 * Row 1601 (owner, beta 6: «se queda un ratito sin hacer nada … que se desvanezca lo antes posible»): the clip ends on the
 * frame where the logo stops moving (0.83 s; the 0.23 s of still frames after it are gone), the wait for smooth frames is
 * capped at 150 ms and the dissolve is 450 ms, so the app comes through as the motion ends.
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
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!ending) {
            ending = true
            scope.launch {
                // Row 1595: wait for two smooth frames in a row (the app underneath done with its first heavy frames).
                val start = System.nanoTime()
                var last = withFrameNanos { it }
                var smooth = 0
                while (smooth < 2 && System.nanoTime() - start < INTRO_SETTLE_MAX_MS * 1_000_000L) {
                    val now = withFrameNanos { it }
                    smooth = if (now - last < INTRO_SMOOTH_FRAME_NS) smooth + 1 else 0
                    last = now
                }
                alpha.animateTo(0f, tween(INTRO_FADE_MS, easing = FastOutSlowInEasing))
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
        // After the end only: the video's own final frame (row 1595: the settled logo) stands in for the hidden SurfaceView during the fade. Never before
        // the first frame (row 1356, review): its removal would wait for the busy main thread while the sound already plays.
        if (ending) {
            Image(
                painter = painterResource(R.drawable.aura_intro_poster),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(side)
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

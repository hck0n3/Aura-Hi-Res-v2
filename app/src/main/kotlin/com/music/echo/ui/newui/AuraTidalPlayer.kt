package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import iad1tya.echo.music.ui.theme.AppFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * ── REPRODUCTOR ESTILO TIDAL ─────────────────────────────────────────────────────────────────────────────────────────
 * Owner 2026-12-08: «cuando abra el reproductor de AURA, las portadas idénticas en tamaño y estilo, tipografía… lo más
 * idéntica posible a TIDAL». Measured on the owner's capture (1080 px wide, ≈2.625 px/dp):
 *
 *   · margins 24 dp; artist avatar 44 dp top-left; round 48 dp «salida de audio» button top-right
 *   · the cover: a SQUARE the full width minus the margins, 2 dp corners, a soft drop shadow
 *   · title 24 sp bold, artist 21 sp regular at 55 % white, a «+» at the right of the title
 *   · a 4 dp white timeline with an upright pill thumb (8 × 20 dp) and a gap either side of it, the rest at 28 %
 *   · times 13 sp at 60 %, a centred uppercase label between them
 *   · shuffle · prev · PLAY (glyph only, no disc) · next · repeat, spread edge to edge
 *   · bottom strip: 48 dp round «cola» · «Reproduciendo desde / <álbum>» · round «compartir» · round «más»
 *   · the whole screen one FLAT colour taken from the cover and pulled into TIDAL's muted mid-tone
 *
 * Only the pieces live here; [AuraPlayer] wires them to its own state (one position ticker, one seek path, one queue
 * sheet), so this layout cannot drift from the player's behaviour. «Ajustes ▸ Apariencia ▸ Reproductor estilo TIDAL»
 * ([iad1tya.echo.music.constants.AuraTidalPlayerKey]) turns it off and the previous Aura player comes back untouched.
 */

internal object AuraTidal {
    val Margin = 24.dp
    val CircleButton = 48.dp
    val CircleFill = Color.White.copy(alpha = 0.12f)
    val Ink = Color.White
    val InkMuted = Color.White.copy(alpha = 0.58f)
    val InkFaint = Color.White.copy(alpha = 0.45f)
    val CoverShape = RoundedCornerShape(2.dp)

    val Title = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    )
    val Artist = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 21.sp,
        lineHeight = 26.sp,
    )
    val Time = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        letterSpacing = 0.3.sp,
    )
    val Label = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 0.6.sp,
    )
    val BarCaption = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
    )
    val BarTitle = TextStyle(
        fontFamily = AppFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
    )
}

// ── El color de fondo ──────────────────────────────────────────────────────────────────────────────────────────────

private val tidalGroundCache = object : LinkedHashMap<String, Int>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 48
}

/** TIDAL's flat ground: the cover's dominant colour, its saturation capped and its brightness pulled to a mid-tone. */
internal fun auraTidalGroundFrom(rgb: Int): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(rgb, hsv)
    hsv[1] = (hsv[1] * 0.85f).coerceAtMost(0.36f)
    hsv[2] = hsv[2].coerceIn(0.24f, 0.52f)
    return android.graphics.Color.HSVToColor(hsv)
}

private val TidalFallbackGround = Color(0xFF2E3440)

/** Animated flat ground for [thumbnailUrl] (one 100 px decode + one Palette pass per cover, cached). */
@Composable
internal fun rememberAuraTidalGround(thumbnailUrl: String?): Color {
    val context = LocalContext.current
    var target by remember { mutableStateOf(thumbnailUrl?.let { tidalGroundCache[it] }?.let { Color(it) } ?: TidalFallbackGround) }
    LaunchedEffect(thumbnailUrl) {
        val url = thumbnailUrl ?: return@LaunchedEffect
        tidalGroundCache[url]?.let { target = Color(it); return@LaunchedEffect }
        val bitmap: Bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(100, 100)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
                context.imageLoader.execute(request).image?.toBitmap()
            }.getOrNull()
        } ?: return@LaunchedEffect
        val rgb = withContext(Dispatchers.Default) {
            val palette = Palette.from(bitmap).maximumColorCount(16).clearFilters().generate()
            (palette.dominantSwatch ?: palette.mutedSwatch ?: palette.vibrantSwatch)?.rgb
        } ?: return@LaunchedEffect
        val ground = auraTidalGroundFrom(rgb)
        tidalGroundCache[url] = ground
        target = Color(ground)
    }
    val animated by animateColorAsState(target, animationSpec = tween(450), label = "aura_tidal_ground")
    return animated
}

// ── Botón redondo ──────────────────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraTidalCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    glyph: Dp = 22.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(AuraTidal.CircleButton)
            .clip(CircleShape)
            .background(AuraTidal.CircleFill)
            .shieldTapsFromAncestorDrags()
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = contentDescription, size = glyph, tint = AuraTidal.Ink)
    }
}

// ── Portada ────────────────────────────────────────────────────────────────────────────────────────────────────────

/** The square, near-sharp cover with TIDAL's soft drop shadow. A horizontal swipe skips (left = next, right = previous). */
@Composable
internal fun AuraTidalCover(
    url: String?,
    seed: String?,
    crop: Boolean,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val next by rememberUpdatedState(onSwipeNext)
    val previous by rememberUpdatedState(onSwipePrevious)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(elevation = 18.dp, shape = AuraTidal.CoverShape, clip = false)
            .clip(AuraTidal.CoverShape)
            .background(AuraPalette.coverPlaceholder(seed))
            .pointerInput(seed) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        total += amount
                    },
                    onDragEnd = {
                        val threshold = size.width * 0.18f
                        when {
                            total < -threshold -> next()
                            total > threshold -> previous()
                        }
                    },
                )
            },
    ) {
        AuraStableCoverImage(
            url = url,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            decodeTo = 1000,
            seed = seed,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// ── Línea de tiempo ────────────────────────────────────────────────────────────────────────────────────────────────

/**
 * TIDAL's timeline: a 4 dp rounded rail, played part solid white, the rest at 28 %, an upright pill thumb with a clear
 * gap on both sides. Tap or drag anywhere on the 36 dp touch band.
 */
@Composable
internal fun AuraTidalSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val range by rememberUpdatedState(valueRange)
    fun valueAt(x: Float, width: Float): Float {
        val f = (x / width).coerceIn(0f, 1f)
        val r = range
        return r.start + f * (r.endInclusive - r.start)
    }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .shieldTapsFromAncestorDrags()
            .then(
                if (enabled) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                change(valueAt(offset.x, size.width.toFloat()))
                                finished()
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset -> change(valueAt(offset.x, size.width.toFloat())) },
                                onHorizontalDrag = { c, _ ->
                                    c.consume()
                                    change(valueAt(c.position.x, size.width.toFloat()))
                                },
                                onDragEnd = { finished() },
                                onDragCancel = { finished() },
                            )
                        }
                } else {
                    Modifier
                },
            ),
    ) {
        val rail = 4.dp.toPx()
        val thumbW = 8.dp.toPx()
        val thumbH = 20.dp.toPx()
        val gap = 5.dp.toPx()
        val cy = size.height / 2f
        val thumbX = (size.width * fraction).coerceIn(thumbW / 2f, size.width - thumbW / 2f)
        val radius = CornerRadius(rail / 2f, rail / 2f)
        val playedEnd = thumbX - thumbW / 2f - gap
        if (playedEnd > 0f) {
            drawRoundRect(
                color = AuraTidal.Ink,
                topLeft = Offset(0f, cy - rail / 2f),
                size = Size(playedEnd, rail),
                cornerRadius = radius,
            )
        }
        val restStart = thumbX + thumbW / 2f + gap
        if (restStart < size.width) {
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(restStart, cy - rail / 2f),
                size = Size(size.width - restStart, rail),
                cornerRadius = radius,
            )
        }
        drawRoundRect(
            color = if (enabled) AuraTidal.Ink else AuraTidal.InkFaint,
            topLeft = Offset(thumbX - thumbW / 2f, cy - thumbH / 2f),
            size = Size(thumbW, thumbH),
            cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
        )
    }
}

// ── Franja inferior ────────────────────────────────────────────────────────────────────────────────────────────────

/** cola · «Reproduciendo desde / <contexto>» · compartir · más — drawn in the queue sheet's docked strip. */
@Composable
internal fun AuraTidalBottomBar(
    interactive: Boolean,
    contextTitle: String?,
    onQueue: () -> Unit,
    onContext: (() -> Unit)?,
    onShare: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraTidal.Margin),
    ) {
        AuraTidalCircleButton(
            icon = AuraIcons.Queue,
            contentDescription = "Cola de reproducción",
            onClick = onQueue,
            enabled = interactive,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp)
                .then(
                    if (onContext != null && interactive) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onContext,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (!contextTitle.isNullOrBlank()) {
                Text(
                    text = "Reproduciendo desde",
                    style = AuraTidal.BarCaption,
                    color = AuraTidal.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = contextTitle,
                    style = AuraTidal.BarTitle,
                    color = AuraTidal.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AuraTidalCircleButton(
            icon = AuraIcons.Share,
            contentDescription = "Compartir",
            onClick = onShare,
            enabled = interactive,
        )
        Spacer(Modifier.width(12.dp))
        AuraTidalCircleButton(
            icon = AuraIcons.More,
            contentDescription = "Más opciones",
            onClick = onMore,
            enabled = interactive,
        )
    }
}

// ── Avatar del artista ─────────────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraTidalArtistAvatar(
    imageUrl: String?,
    seed: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(AuraPalette.coverPlaceholder(seed))
            .shieldTapsFromAncestorDrags()
            .clickable(onClick = onClick),
    ) {
        if (imageUrl != null) {
            AsyncImage(
                model = imageUrl,
                contentDescription = "Ir al artista",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AuraIconGlyph(
                icon = AuraIcons.Artist,
                contentDescription = "Ir al artista",
                size = 20.dp,
                tint = AuraTidal.Ink,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

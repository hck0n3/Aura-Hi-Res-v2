package iad1tya.echo.music.ui.screens.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.repeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.ui.component.AuraOutlinedButton
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.theme.AppFontFamily
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.ui.utils.tvInitialFocus
import iad1tya.echo.music.utils.rememberPreference
import kotlin.math.floor

/**
 * Width of the Aura mark's white plate in the centre of the sign-in QR, as a share of the symbol. The symbol is encoded at
 * error correction H (30 % of the codewords recoverable); this plate hides ~5 % of the modules. Checked with zxing 3.5.4's own
 * decoder on the real payload (`echomusic://tvlogin?c=` + 29 characters → version 6, 41 × 41): 0.20-0.30 decode as often as
 * the bare symbol, clean, scaled down to ~2 px per module and with added noise.
 */
internal const val TVLINK_QR_LOGO_FRACTION = 0.22f

/** Quiet zone around the symbol, in modules (the QR specification's minimum is 4). */
private const val TVLINK_QR_QUIET_MODULES = 4

/** The QR's modules (true = dark), without a quiet zone, at error correction H. Null when the text does not fit a QR. */
internal fun tvLinkQrModules(text: String): Array<BooleanArray>? = try {
    val matrix = Encoder.encode(text, ErrorCorrectionLevel.H, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")).matrix
    Array(matrix.height) { y -> BooleanArray(matrix.width) { x -> matrix.get(x, y).toInt() == 1 } }
} catch (_: Exception) {
    null
}

private val TitleLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp)
private val TitleCompact = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
private val StepText = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 23.sp)
private val StatusText = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp)
private val SmallText = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp)

/**
 * Registry row 907, owner 2026-12-03 («a la hora de que se ponga en TV o tablet pida el QR, pero que salga de una manera más
 * pro y más bonita. Así como Spotify»): the PRESENTATION of the receiving screen, shared by Ajustes ▸ Cuentas ▸ «Iniciar
 * sesión con el móvil» and the first start ([TvFirstRunSetupGate]). Everything it shows and every action it offers comes from
 * [TvLinkReceiveContent], which keeps the relay, the keys, the sealing and the sign-in.
 *
 * A wide landscape window (TV, tablet on its side) puts the QR and the typed code on the left and the steps, the status and the
 * actions on the right; anything else stacks them, QR on top. The only motion is a soft pulse of the status dot while waiting,
 * drawn as a layer alpha (no relayout) and only while the screen is resumed (AGENTS rule 7: no blur, nothing per frame when
 * it is not seen).
 */
@Composable
internal fun TvLinkSignInLayout(
    link: String,
    prettyCode: String,
    onTv: Boolean,
    eyebrow: String?,
    status: String,
    statusIsProblem: Boolean,
    waiting: Boolean,
    expiry: String?,
    showReconnect: Boolean,
    onReconnect: () -> Unit,
    showNewCode: Boolean,
    onNewCode: () -> Unit,
    extraActions: (@Composable () -> Unit)?,
) {
    val window = auraWindowInfo()
    val shortSide = minOf(window.widthDp, window.heightDp)
    val mark = painterResource(R.drawable.ic_launcher_art)
    // The remote's first focus (and again when it changes). Never «Código nuevo» while the code can still be scanned: a
    // reflex OK would replace it. While waiting it rests on the QR card, which has no action; «Reconectar» when the link
    // dropped; «Código nuevo» only once the code is spent.
    val initialFocus = when {
        showReconnect -> "reconnect"
        waiting -> "qr"
        showNewCode -> "new_code"
        else -> null
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val twoColumns = maxWidth >= 600.dp && window.widthDp > window.heightDp
        val details: @Composable () -> Unit = {
            TvLinkDetails(
                large = twoColumns,
                mark = mark,
                onTv = onTv,
                eyebrow = eyebrow,
                status = status,
                statusIsProblem = statusIsProblem,
                waiting = waiting,
                expiry = expiry,
                showReconnect = showReconnect,
                onReconnect = onReconnect,
                showNewCode = showNewCode,
                onNewCode = onNewCode,
                initialFocus = initialFocus,
                extraActions = extraActions,
            )
        }
        if (twoColumns) {
            val qrSize = (shortSide * 0.5f).coerceIn(200f, 340f).coerceAtMost(maxWidth.value * 0.36f).dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    TvLinkQrCard(link, qrSize, mark, focusFirst = initialFocus == "qr")
                    TvLinkTypedCode(prettyCode, fontSize = 26)
                }
                Column(Modifier.weight(1f)) { details() }
            }
        } else {
            val qrSize = (shortSide * 0.55f).coerceIn(180f, 340f).coerceAtMost(maxWidth.value * 0.7f).dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                TvLinkQrCard(link, qrSize, mark, focusFirst = initialFocus == "qr")
                TvLinkTypedCode(prettyCode, fontSize = 22)
                Column(Modifier.fillMaxWidth()) { details() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvLinkDetails(
    large: Boolean,
    mark: Painter,
    onTv: Boolean,
    eyebrow: String?,
    status: String,
    statusIsProblem: Boolean,
    waiting: Boolean,
    expiry: String?,
    showReconnect: Boolean,
    onReconnect: () -> Unit,
    showNewCode: Boolean,
    onNewCode: () -> Unit,
    initialFocus: String?,
    extraActions: (@Composable () -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val remote = rememberIsTvOrCar()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvLinkBrand(mark)
        if (eyebrow != null) Text(eyebrow, style = StatusText, color = colors.primary)
        Text(stringResource(R.string.tvlink_pro_title), style = if (large) TitleLarge else TitleCompact, color = colors.onSurface)
        Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TvLinkStep(1, stringResource(R.string.tvlink_pro_step_open))
            TvLinkStep(2, stringResource(R.string.tvlink_pro_step_scan))
            // The phone's button, by its name («Agregar dispositivo»; an older Aura on the phone still says «Configurar la TV»).
            TvLinkStep(
                3,
                stringResource(
                    if (onTv) R.string.tvlink_pro_step_confirm else R.string.tvlink_pro_step_confirm_device,
                    stringResource(R.string.tvlink_send),
                ),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvLinkStatusDot(if (statusIsProblem) colors.error else colors.primary, pulsing = waiting)
            Text(
                status,
                style = StatusText,
                color = if (statusIsProblem) colors.error else colors.primary,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (expiry != null) Text(expiry, style = SmallText, color = colors.onSurfaceVariant)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showReconnect) {
                Button(onClick = onReconnect, modifier = Modifier.tvInitialFocus(initialFocus).tvFocusable(remote)) {
                    Text(stringResource(R.string.tvlink_reconnect))
                }
            }
            if (showNewCode) {
                val newCodeModifier = if (initialFocus == "new_code") Modifier.tvInitialFocus(initialFocus) else Modifier
                AuraOutlinedButton(onClick = onNewCode, modifier = newCodeModifier.tvFocusable(remote)) {
                    Text(stringResource(R.string.tvlink_new_code))
                }
            }
            extraActions?.invoke()
        }
        Text(
            stringResource(if (onTv) R.string.tvlink_receive_privacy else R.string.tvlink_receive_privacy_device),
            style = SmallText,
            color = colors.onSurfaceVariant,
        )
    }
}

/** The Aura mark and its wordmark («Aura» + «Hi-Res» in the accent, as on Inicio). */
@Composable
private fun TvLinkBrand(mark: Painter) {
    val accent = MaterialTheme.colorScheme.primary
    val aura = stringResource(R.string.app_name_aura)
    val hiRes = stringResource(R.string.app_name_hi_res)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TvLinkMark(mark, Modifier.size(32.dp), RoundedCornerShape(8.dp))
        Text(
            buildAnnotatedString {
                append(aura)
                append(" ")
                withStyle(SpanStyle(color = accent)) { append(hiRes) }
            },
            style = StatusText.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The launcher art, zoomed onto its tile (the artwork has a margin around it) and clipped to [shape]. */
@Composable
private fun TvLinkMark(mark: Painter, modifier: Modifier, shape: RoundedCornerShape) {
    Box(modifier.clip(shape)) {
        Image(
            painter = mark,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 1.55f
                    scaleY = 1.55f
                },
        )
    }
}

/**
 * The QR on a white rounded card with a [TVLINK_QR_QUIET_MODULES]-module quiet zone, drawn as vector rectangles snapped to
 * whole pixels (crisp at any size, no scaled bitmap), with the Aura mark on a white plate in the centre.
 *
 * With a remote the card is a focus stop with no action, so the first focus can rest on it while the code is scanned
 * ([focusFirst]); its ring is drawn in a margin outside the white card, never over the quiet zone.
 */
@Composable
private fun TvLinkQrCard(link: String, qrSize: Dp, mark: Painter, focusFirst: Boolean) {
    val modules = remember(link) { tvLinkQrModules(link) } ?: return
    val count = modules.size
    val description = stringResource(R.string.tvlink_pro_qr_description)
    val remote = rememberIsTvOrCar()
    val focus = if (focusFirst) Modifier.tvInitialFocus("qr") else Modifier
    Box(
        modifier = focus
            .tvFocusable(remote, shape = RoundedCornerShape(30.dp), addFocusable = true, scaleFocused = 1f)
            .padding(if (remote) 6.dp else 0.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .padding(qrSize / count * TVLINK_QR_QUIET_MODULES)
            .size(qrSize)
            .semantics { contentDescription = description }
            .drawWithCache {
                val side = minOf(this.size.width, this.size.height)
                val cell = floor(side / count)
                val origin = floor((side - cell * count) / 2f)
                val path = Path()
                for (y in 0 until count) {
                    val row = modules[y]
                    var x = 0
                    while (x < count) {
                        if (!row[x]) {
                            x++
                            continue
                        }
                        val start = x
                        while (x < count && row[x]) x++
                        path.addRect(Rect(origin + start * cell, origin + y * cell, origin + x * cell, origin + (y + 1) * cell))
                    }
                }
                onDrawBehind { drawPath(path, Color.Black) }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(qrSize * TVLINK_QR_LOGO_FRACTION)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(qrSize * 0.012f),
        ) {
            TvLinkMark(mark, Modifier.fillMaxSize(), RoundedCornerShape(10.dp))
        }
    }
}

/** The code to type by hand, large and spaced: its five groups on two lines (three and two). */
@Composable
private fun TvLinkTypedCode(prettyCode: String, fontSize: Int) {
    val style = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize.sp,
        letterSpacing = 2.sp,
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.tvlink_pro_code_hint), style = SmallText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (line in prettyCode.split('-').chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (group in line) Text(group, style = style, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun TvLinkStep(number: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = StatusText.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
        }
        Text(text, style = StepText, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f, fill = false))
    }
}

/** Half-cycles (one second each) the waiting dot pulses before it stays lit; odd, so it ends fully lit. */
private const val TVLINK_PULSE_HALF_CYCLES = 15

/**
 * The status dot: while waiting and while the screen is resumed it pulses softly for [TVLINK_PULSE_HALF_CYCLES] seconds
 * (again after each return to the screen), then stays lit; still otherwise. Never in «Modo alto rendimiento», which the
 * app turns on by itself only on low-end devices (weak TV boxes included); a capable TV has it off (App.kt
 * `applyPerfModeReseedV2` / `applyPerfModeCapabilityV3`), so the bound above is what keeps a TV from animating for minutes.
 * The alpha is read in the layer only: no recomposition, no relayout.
 */
@Composable
private fun TvLinkStatusDot(color: Color, pulsing: Boolean) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val highPerformance by rememberPreference(HighPerformanceModeKey, false)
    val running = pulsing && !highPerformance && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val dotAlpha = remember { Animatable(1f) }
    LaunchedEffect(running) {
        if (!running) {
            dotAlpha.snapTo(1f)
            return@LaunchedEffect
        }
        dotAlpha.snapTo(0.3f)
        dotAlpha.animateTo(1f, repeatable(TVLINK_PULSE_HALF_CYCLES, tween(1_000), RepeatMode.Reverse))
    }
    Box(Modifier.size(12.dp).graphicsLayer { alpha = dotAlpha.value }.background(color, CircleShape))
}

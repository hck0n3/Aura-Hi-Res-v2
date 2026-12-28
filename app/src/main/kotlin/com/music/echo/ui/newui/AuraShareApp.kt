package iad1tya.echo.music.ui.newui

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.QrImage
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.ui.utils.tvInitialFocus
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * What «Compartir Aura» sends: one page with the download of every system, the same link and message as Aura for PC. The page
 * finds the newest version itself, so the link never changes.
 */
object AuraShareApp {
    const val PAGE = "https://hck0n3.github.io/aura-pc-v2/"

    /** What the TV app Downloader opens: always the universal APK of the newest stable (registry row 2333). It can never change. */
    const val TV_CODE = "3028344"

    /**
     * [full] names it in the message and over the code. Android has two files: most phones take the small arm64 one; TVs and older
     * devices are often 32-bit and take the universal one.
     */
    enum class System(
        val id: String,
        val label: String,
        val detail: String,
        @param:DrawableRes val icon: Int,
        val full: String = label,
    ) {
        Android("android", "Android", "Teléfono y tablet", R.drawable.os_android),
        Tv("tv", "Android TV", "Y dispositivos anteriores, desde Android 8", R.drawable.os_tv, "Android TV y dispositivos anteriores"),
        Windows("windows", "Windows", "Windows 10 y 11", R.drawable.os_windows),
        Mac("mac", "Mac", "Chip Apple, macOS 15", R.drawable.os_mac),
        Linux("linux", "Linux", "Mint, Ubuntu, Fedora y más, 64 bits", R.drawable.os_linux),
    }

    /** The page, or the page with [only] picked. */
    fun link(only: System?): String = if (only == null) PAGE else "$PAGE#${only.id}"

    fun message(only: System?): String {
        val text = when (only) {
            null ->
                "Escucha tu música con Aura Hi-Res, en Android, Windows, Mac o Linux.\n" +
                    "¿Tienes una TV? Escribe el código $TV_CODE en la app Downloader.\n" +
                    "Para los demás equipos, descárgala aquí:"
            System.Tv ->
                "Escucha tu música con Aura Hi-Res en ${only.full}.\n" +
                    "En la TV, abre la app Downloader y escribe el código $TV_CODE.\n" +
                    "O descárgala con el enlace:"
            else -> "Escucha tu música con Aura Hi-Res. Descárgala para ${only.full}:"
        }
        return "$text\n${link(only)}"
    }

    /** The switch that opens the screen, read by [AuraShareAppHost]. A global like [ShareChoiceState]. */
    val shown = mutableStateOf(false)

    fun open() {
        shown.value = true
    }

    internal fun send(context: Context, only: System?) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Aura Hi-Res")
            putExtra(Intent.EXTRA_TEXT, message(only))
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Compartir Aura").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Composed once, near the other floating windows, so the app does not recompose when it opens. */
@Composable
fun AuraShareAppHost() {
    if (!AuraShareApp.shown.value) return
    val dismiss = { AuraShareApp.shown.value = false }
    // A window of its own: it also opens from the account sheet, which may be one.
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AuraShareAppScreen(dismiss)
    }
}

// Always the dark «Cine» look, as on the PC, whatever theme the app has.
private val Ink = Color(0xFFEDF2FF)
private val Muted = Color(0xFFA7AFC0)
private val Accent = Color(0xFF3FE8CF)
private val OnAccent = Color(0xFF04211C)
private val Card = Color(0xE616181F)
private val CardPicked = Color(0xF20B2824)
private val Hairline = Color(0x24FFFFFF)

@Composable
private fun AuraShareAppScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var only by rememberSaveable { mutableStateOf<AuraShareApp.System?>(null) }
    val send = {
        ActionLog.tap(ActionId.SHAREAPP_SEND)
        AuraShareApp.send(context, only)
    }
    val sendTvCode = {
        ActionLog.tap(ActionId.SHAREAPP_TV)
        AuraShareApp.send(context, AuraShareApp.System.Tv)
    }
    val pick = { system: AuraShareApp.System ->
        ActionLog.tap(ActionId.SHAREAPP_SYSTEM)
        only = if (only == system) null else system
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF12305C), Color.Transparent),
                        center = Offset(size.width * 0.8f, size.height * 0.15f),
                        radius = size.maxDimension * 0.6f,
                    ),
                )
            },
    ) {
        val wide = maxWidth >= 720.dp
        val roomy = maxWidth >= 840.dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
            Image(
                painter = painterResource(R.drawable.share_app_rings),
                contentDescription = null,
                modifier = Modifier
                    .wrapContentSize(Alignment.TopEnd, unbounded = true)
                    .offset(x = if (wide) 110.dp else 180.dp, y = (-90).dp)
                    .size(if (wide) 760.dp else 520.dp)
                    .alpha(if (wide) 0.7f else 0.4f),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight - 48.dp)
                .padding(horizontal = if (wide) 48.dp else 20.dp, vertical = if (wide) 64.dp else 20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    Column(Modifier.weight(1f)) {
                        Heading(big = true)
                        Spacer(Modifier.height(24.dp))
                        SendButton(Modifier.widthIn(min = 240.dp), send)
                    }
                    CodeCard(only, 210)
                }
                Spacer(Modifier.height(28.dp))
                OnlyOne()
                // Five in a row leave a name too little room below 840 dp.
                AuraShareApp.System.entries.chunked(if (roomy) 5 else 3).forEach { row ->
                    Row(Modifier.padding(bottom = 14.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { SystemCard(it, it == only, Modifier.weight(1f)) { pick(it) } }
                    }
                }
                TvCode(wide = true, sendTvCode)
            } else {
                Heading(big = false)
                Spacer(Modifier.height(18.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CodeCard(only, 180) }
                Spacer(Modifier.height(20.dp))
                OnlyOne()
                AuraShareApp.System.entries.chunked(2).forEach { pair ->
                    Row(Modifier.padding(bottom = 10.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { SystemCard(it, it == only, Modifier.weight(1f)) { pick(it) } }
                    }
                }
                TvCode(wide = false, sendTvCode)
                Spacer(Modifier.height(18.dp))
                SendButton(Modifier.fillMaxWidth(), send)
            }
        }
        IconButton(
            onClick = {
                ActionLog.tap(ActionId.SHAREAPP_CLOSE)
                onClose()
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp)
                .tvFocusable(rememberIsTvOrCar(), scaleFocused = 1f)
                .background(Card, CircleShape),
        ) {
            Icon(painterResource(R.drawable.close), contentDescription = stringResource(R.string.close), tint = Ink)
        }
    }
}

@Composable
private fun Heading(big: Boolean) {
    Text("AURA HI-RES", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
    Text(
        text = "Comparte\nAura",
        color = Ink,
        fontSize = if (big) 64.sp else 46.sp,
        lineHeight = if (big) 66.sp else 48.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-1.5).sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
    )
    Text(
        text = "Un solo enlace para todos. Tu amigo lo abre, elige su equipo y empieza a escuchar.",
        color = Muted,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    )
}

@Composable
private fun CodeCard(only: AuraShareApp.System?, qrDp: Int) {
    Surface(shape = RoundedCornerShape(28.dp), color = Card, border = BorderStroke(1.dp, Hairline)) {
        Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (only == null) "Aura para todos" else "Aura para ${only.full}",
                color = Ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = qrDp.dp),
            )
            Text("Escanéalo con la cámara", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
            QrImage(AuraShareApp.link(only), Modifier.clip(RoundedCornerShape(20.dp)), qrDp.dp)
        }
    }
}

@Composable
private fun OnlyOne() {
    Text(
        text = "O comparte solo una",
        color = Muted,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

@Composable
private fun SystemCard(system: AuraShareApp.System, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (picked) CardPicked else Card,
        border = BorderStroke(if (picked) 2.dp else 1.dp, if (picked) Accent else Hairline),
        modifier = modifier
            .fillMaxHeight()
            .tvFocusable(rememberIsTvOrCar(), RoundedCornerShape(22.dp), scaleFocused = 1f)
            .semantics { selected = picked },
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(painterResource(system.icon), contentDescription = null, tint = Ink, modifier = Modifier.size(28.dp))
            Text(system.label, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text(system.detail, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** The same strip as the download page: typing a code on a TV is easier than opening a link. */
@Composable
private fun TvCode(wide: Boolean, onShare: () -> Unit) {
    val steps: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "¿Tienes una TV? Instala Aura con un código",
                color = Ink,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            listOf(
                "1. En la tienda de tu TV, instala la app Downloader.",
                "2. Ábrela, escribe el código y pulsa Go.",
                "3. Cuando termine de descargar, pulsa Instalar.",
            ).forEach { Text(it, color = Muted, fontSize = 14.sp, lineHeight = 20.sp) }
        }
    }
    val code: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Código de Downloader", color = Muted, fontSize = 13.sp)
            Text(
                text = AuraShareApp.TV_CODE,
                color = Accent,
                fontSize = 40.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                softWrap = false,
            )
            Button(
                onClick = onShare,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Hairline, contentColor = Ink),
                modifier = Modifier
                    .padding(top = 6.dp)
                    .tvFocusable(rememberIsTvOrCar(), scaleFocused = 1f),
            ) {
                Text("Compartir el código", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Card,
        border = BorderStroke(1.dp, Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (wide) {
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                steps(Modifier.weight(1f))
                code(Modifier)
            }
        } else {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                steps(Modifier.fillMaxWidth())
                code(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SendButton(modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
        modifier = modifier
            .height(54.dp)
            .tvInitialFocus()
            .tvFocusable(rememberIsTvOrCar(), scaleFocused = 1f),
    ) {
        Icon(painterResource(R.drawable.share), contentDescription = null, modifier = Modifier.size(20.dp))
        Text("Compartir enlace", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
    }
}

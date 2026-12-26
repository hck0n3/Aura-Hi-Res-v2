package iad1tya.echo.music.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.ui.component.AuraOutlinedButton
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.screens.settings.TvLinkReceiveContent
import iad1tya.echo.music.ui.screens.welcome.WelcomeGhostButton
import iad1tya.echo.music.ui.screens.welcome.WelcomePillButton
import iad1tya.echo.music.ui.tv.TvColors
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.GuestProfile
import iad1tya.echo.music.utils.confirmGoogleAccountMissing
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.googleAccountMissing
import iad1tya.echo.music.utils.isLoggedCookie
import iad1tya.echo.music.utils.ownerHasGoogleAccount
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Owner 2026-12-26: «necesito que sea obligatorio el inicio de sesión en Google, sí o sí». Behind the licence, and instead of
 * the whole app until there is a Google account; the TV too (owner's card). The stored session is what counts: nothing is asked
 * of the network, so whoever signed in before opens Aura offline as always. A guest has no account and is let in on the owner's
 * (owner's card); one entered before this rule, with nobody signed in, goes back to the owner's profile. The music has its own
 * check (MusicService), since the notification, the car and the widgets play without this screen.
 */
@Composable
fun GoogleAccountGate(appContent: @Composable () -> Unit) {
    // rememberPreference seeds from the stored value synchronously, so a signed-in user never sees this screen flash.
    val cookie by rememberPreference(InnerTubeCookieKey, "")
    if (GuestProfile.active) {
        val context = LocalContext.current
        LaunchedEffect(Unit) { if (!context.ownerHasGoogleAccount()) GuestProfile.switchTo(context, guest = false) }
    }
    if (!googleAccountMissing(cookie, GuestProfile.active)) {
        appContent()
        return
    }
    val context = LocalContext.current
    val missing by produceState<Boolean?>(null, cookie) { value = context.confirmGoogleAccountMissing(cookie) }
    if (missing != true) {
        if (missing == false) appContent() else Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val remote = rememberIsTvOrCar()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AuraPalette.Teal,
            onPrimary = AuraPalette.OnAccent,
            background = if (remote) TvColors.Ground else Color.Black,
            onBackground = TvColors.OnGround,
            surface = if (remote) TvColors.Ground else Color.Black,
            onSurface = TvColors.OnGround,
            surfaceVariant = TvColors.GroundRaised,
            onSurfaceVariant = TvColors.OnGroundMuted,
        ),
    ) {
        Surface(Modifier.fillMaxSize()) { if (remote) RemoteSignIn() else PhoneSignIn() }
    }
}

/** With a remote: the phone's QR, as on the TV's first start, and Google's own page for whoever has no phone at hand. */
@Composable
private fun RemoteSignIn() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        key(attempt) {
            TvLinkReceiveContent(
                onSignedIn = {
                    // A phone can send its licence alone: say what is missing and show a new code.
                    scope.launch {
                        if (!isLoggedCookie(context.dataStore.data.first()[InnerTubeCookieKey])) {
                            Toast.makeText(context, R.string.google_account_phone_without, Toast.LENGTH_LONG).show()
                            attempt++
                        }
                    }
                },
                eyebrow = stringResource(R.string.google_account_title),
                extraActions = {
                    AuraOutlinedButton(
                        onClick = {
                            ActionLog.tap(ActionId.GOOGLE_GATE_ON_DEVICE)
                            context.startActivity(Intent(context, YouTubeLoginActivity::class.java))
                        },
                        modifier = Modifier.tvFocusable(true),
                    ) { Text(stringResource(R.string.tvlink_setup_on_device)) }
                },
            )
        }
    }
}

/** Design «1. Cine» (owner's card, 2026-12-26), the same as Aura PC's: black ground, Aura's rings, the title large at the foot. */
@Composable
private fun PhoneSignIn() {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize().signInRings()) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(min = this@BoxWithConstraints.maxHeight)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 26.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Text("AURA HI-RES", color = TvColors.OnGround, fontSize = 13.sp, letterSpacing = 2.6.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Text(
                    stringResource(R.string.google_account_title),
                    style = AuraType.ScreenTitle.copy(fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold),
                    color = TvColors.OnGround,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.google_account_body),
                    style = AuraType.RowSubtitle.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    color = TvColors.OnGroundMuted,
                )
                Spacer(Modifier.height(28.dp))
                WelcomePillButton(
                    text = stringResource(R.string.google_account_sign_in),
                    onClick = {
                        ActionLog.tap(ActionId.GOOGLE_GATE_SIGN_IN)
                        context.startActivity(Intent(context, YouTubeLoginActivity::class.java))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                WelcomeGhostButton(
                    text = stringResource(R.string.google_account_from_phone),
                    onClick = {
                        ActionLog.tap(ActionId.GOOGLE_GATE_PHONE_ACCOUNT)
                        context.startActivity(
                            Intent(context, YouTubeLoginActivity::class.java)
                                .putExtra(YouTubeLoginActivity.EXTRA_PICK_ACCOUNT, true),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Still, and drawn once: nothing here moves (AGENTS rule 7). */
private fun Modifier.signInRings(): Modifier = background(Color.Black).drawWithCache {
    val rings = AuraRings.map { PathParser().parsePathString(it).toPath() }
    val side = minOf(size.width * 1.4f, size.height * 0.75f)
    val center = Offset(size.width * 0.56f, size.height * 0.3f)
    val ink = Brush.linearGradient(
        listOf(Color(0xFF5FD6E8), Color(0xFF7D90F0), Color(0xFFC07FE8)),
        start = Offset(13f, 13f),
        end = Offset(187f, 187f),
    )
    val glow = Brush.radialGradient(listOf(Color(0x502A56B8), Color.Transparent), center, side * 0.7f)
    val fade = Brush.verticalGradient(0.15f to Color.Transparent, 0.62f to Color.Black)
    onDrawBehind {
        drawRect(glow)
        withTransform({
            translate(center.x - side / 2, center.y - side / 2)
            scale(side / 200f, side / 200f, Offset.Zero)
        }) { rings.forEach { drawPath(it, ink, alpha = 0.65f, style = Stroke(width = 3.4f)) } }
        drawRect(fade)
    }
}

/** Aura's mark in a 200 × 200 box, inside out: the same outlines as Aura PC's `LogoMark.svelte`. */
private val AuraRings = listOf(
    "M100 53C102.8 53 105.9 55.5 108.5 57.1C111.1 58.7 112.9 61.5 115.5 62.5C118.1 63.6 121.4 62.9 124.3 63.6" +
        "C127.3 64.3 131.2 64.8 133.2 66.8C135.2 68.8 135.7 72.7 136.4 75.7C137.1 78.6 136.4 81.9 137.5 84.5" +
        "C138.5 87.1 141.3 88.9 142.9 91.5C144.5 94.1 147 97.2 147 100C147 102.8 144.5 105.9 142.9 108.5" +
        "C141.3 111.1 138.5 112.9 137.5 115.5C136.4 118.1 137.1 121.4 136.4 124.3C135.7 127.3 135.2 131.2 133.2 133.2" +
        "C131.2 135.2 127.3 135.7 124.3 136.4C121.4 137.1 118.1 136.4 115.5 137.5C112.9 138.5 111.1 141.3 108.5 142.9" +
        "C105.9 144.5 102.8 147 100 147C97.2 147 94.1 144.5 91.5 142.9C88.9 141.3 87.1 138.5 84.5 137.5" +
        "C81.9 136.4 78.6 137.1 75.7 136.4C72.7 135.7 68.8 135.2 66.8 133.2C64.8 131.2 64.3 127.3 63.6 124.3" +
        "C62.9 121.4 63.6 118.1 62.5 115.5C61.5 112.9 58.7 111.1 57.1 108.5C55.5 105.9 53 102.8 53 100" +
        "C53 97.2 55.5 94.1 57.1 91.5C58.7 88.9 61.5 87.1 62.5 84.5C63.6 81.9 62.9 78.6 63.6 75.7" +
        "C64.3 72.7 64.8 68.8 66.8 66.8C68.8 64.8 72.7 64.3 75.7 63.6C78.6 62.9 81.9 63.6 84.5 62.5" +
        "C87.1 61.5 88.9 58.7 91.5 57.1C94.1 55.5 97.2 53 100 53Z",
    "M100 32.6C104.1 32.6 108.6 35.9 112.3 38C116.1 40.2 118.8 44 122.6 45.5C126.4 47.1 130.9 46.3 135.1 47.5" +
        "C139.3 48.6 144.7 49.5 147.6 52.4C150.5 55.3 151.4 60.7 152.5 64.9C153.7 69.1 152.9 73.6 154.5 77.4" +
        "C156 81.2 159.8 83.9 162 87.7C164.1 91.4 167.4 95.9 167.4 100C167.4 104.1 164.1 108.6 162 112.3" +
        "C159.8 116.1 156 118.8 154.5 122.6C152.9 126.4 153.7 130.9 152.5 135.1C151.4 139.3 150.5 144.7 147.6 147.6" +
        "C144.7 150.5 139.3 151.4 135.1 152.5C130.9 153.7 126.4 152.9 122.6 154.5C118.8 156 116.1 159.8 112.3 162" +
        "C108.6 164.1 104.1 167.4 100 167.4C95.9 167.4 91.4 164.1 87.7 162C83.9 159.8 81.2 156 77.4 154.5" +
        "C73.6 152.9 69.1 153.7 64.9 152.5C60.7 151.4 55.3 150.5 52.4 147.6C49.5 144.7 48.6 139.3 47.5 135.1" +
        "C46.3 130.9 47.1 126.4 45.5 122.6C44 118.8 40.2 116.1 38 112.3C35.9 108.6 32.6 104.1 32.6 100" +
        "C32.6 95.9 35.9 91.4 38 87.7C40.2 83.9 44 81.2 45.5 77.4C47.1 73.6 46.3 69.1 47.5 64.9" +
        "C48.6 60.7 49.5 55.3 52.4 52.4C55.3 49.5 60.7 48.6 64.9 47.5C69.1 46.3 73.6 47.1 77.4 45.5" +
        "C81.2 44 83.9 40.2 87.7 38C91.4 35.9 95.9 32.6 100 32.6Z",
    "M100 13C105.3 13 111.1 17.2 115.9 20C120.8 22.7 124.3 27.6 129.2 29.6C134.1 31.6 139.9 30.7 145.3 32.2" +
        "C150.7 33.6 157.8 34.7 161.5 38.5C165.3 42.2 166.4 49.3 167.8 54.7C169.3 60.1 168.4 65.9 170.4 70.8" +
        "C172.4 75.7 177.3 79.2 180 84.1C182.8 88.9 187 94.7 187 100C187 105.3 182.8 111.1 180 115.9" +
        "C177.3 120.8 172.4 124.3 170.4 129.2C168.4 134.1 169.3 139.9 167.8 145.3C166.4 150.7 165.3 157.8 161.5 161.5" +
        "C157.8 165.3 150.7 166.4 145.3 167.8C139.9 169.3 134.1 168.4 129.2 170.4C124.3 172.4 120.8 177.3 115.9 180" +
        "C111.1 182.8 105.3 187 100 187C94.7 187 88.9 182.8 84.1 180C79.2 177.3 75.7 172.4 70.8 170.4" +
        "C65.9 168.4 60.1 169.3 54.7 167.8C49.3 166.4 42.2 165.3 38.5 161.5C34.7 157.8 33.6 150.7 32.2 145.3" +
        "C30.7 139.9 31.6 134.1 29.6 129.2C27.6 124.3 22.7 120.8 20 115.9C17.2 111.1 13 105.3 13 100" +
        "C13 94.7 17.2 88.9 20 84.1C22.7 79.2 27.6 75.7 29.6 70.8C31.6 65.9 30.7 60.1 32.2 54.7" +
        "C33.6 49.3 34.7 42.2 38.5 38.5C42.2 34.7 49.3 33.6 54.7 32.2C60.1 30.7 65.9 31.6 70.8 29.6" +
        "C75.7 27.6 79.2 22.7 84.1 20C88.9 17.2 94.7 13 100 13Z",
)

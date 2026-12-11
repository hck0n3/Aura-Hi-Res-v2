package iad1tya.echo.music.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.theme.BrandAccent
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.DeviceForm
import iad1tya.echo.music.utils.isLoggedCookie
import iad1tya.echo.music.utils.rememberPreference

/**
 * Phone/tablet: blocks the app until a Google (YouTube Music) session exists.
 * TV/car: pass-through — the QR link already carries the signed-in session (owner 2026-12-10).
 */
@Composable
fun YouTubeLoginGate(appContent: @Composable () -> Unit) {
    val context = LocalContext.current
    if (DeviceForm.isTvOrCar(context)) {
        appContent()
        return
    }
    val cookie by rememberPreference(InnerTubeCookieKey, "")
    if (isLoggedCookie(cookie)) {
        appContent()
    } else {
        YouTubeLoginRequiredScreen()
    }
}

@Composable
private fun YouTubeLoginRequiredScreen() {
    val context = LocalContext.current
    var openedOnce by rememberSaveable { mutableStateOf(false) }

    fun openLogin() {
        context.startActivity(Intent(context, YouTubeLoginActivity::class.java))
    }

    LaunchedEffect(Unit) {
        if (!openedOnce) {
            openedOnce = true
            openLogin()
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BrandAccent,
            secondary = AuraPalette.Teal,
            background = AuraPalette.Ground,
            surface = AuraPalette.GroundRaised,
            onPrimary = AuraPalette.OnAccent,
            onBackground = AuraPalette.OnGround,
            onSurface = AuraPalette.OnGround,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            AuraPalette.Teal.copy(alpha = 0.08f).compositeOver(AuraPalette.Ground),
                            AuraPalette.Ground,
                            AuraPalette.GroundRaised,
                        ),
                    ),
                )
                .padding(horizontal = 28.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.sync_login_required),
                color = AuraPalette.OnGround,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.welcome_connect_google_desc),
                color = AuraPalette.OnGroundMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = {
                    ActionLog.tap(ActionId.MIG_YOUTUBE_LOGIN)
                    openLogin()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandAccent,
                    contentColor = AuraPalette.OnAccent,
                ),
            ) {
                Text(stringResource(R.string.migrate_youtube_login))
            }
        }
    }
}

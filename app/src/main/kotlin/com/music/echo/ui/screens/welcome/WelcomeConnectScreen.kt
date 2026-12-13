package iad1tya.echo.music.ui.screens.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.WelcomeDoneKey
import iad1tya.echo.music.ui.component.AuraOutlinedButton
import iad1tya.echo.music.ui.component.AuraTopAppBar
import iad1tya.echo.music.ui.newui.AuraDialCyan
import iad1tya.echo.music.ui.newui.AuraDialGreen
import iad1tya.echo.music.ui.newui.AuraDialIndigo
import iad1tya.echo.music.ui.newui.AuraDialOrange
import iad1tya.echo.music.ui.newui.AuraDialTeal
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSettingsDialSquare
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.launch

/** Route of «Conecta tu música»; the `onboarding_` prefix keeps the bottom bar away (registry row 494). */
const val WELCOME_CONNECT_ROUTE = "onboarding_connect"

/** Route of «Listo», the welcome's last screen. */
const val WELCOME_DONE_ROUTE = "onboarding_done"

private val OptionShape = RoundedCornerShape(20.dp)

/**
 * Registry row 871 (plan phase 2): «Conecta tu música», after the licence. Every row opens a screen that already existed
 * (nothing new behind them) and every one is optional; «Más tarde» / «Continuar» goes to «Listo». The private cloud is
 * not offered yet: it arrives with plan phase 5 (beta 4), and a row with nothing behind it would be a dead tap.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WelcomeConnectScreen(navController: NavController) {
    // After opening any option the bottom button reads «Continuar» rather than «Más tarde».
    var usedAny by rememberSaveable { mutableStateOf(false) }
    fun open(route: String) {
        usedAny = true
        navController.navigate(route)
    }

    // Each option once, for both looks (WelcomeConnectGuardTest reads them in this order).
    val onGoogle: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_GOOGLE); open("settings/ytm_sync?onboarding=true") }
    val onFolder: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_FOLDER); open("local_songs") }
    val onSpotify: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_SPOTIFY); open("settings/spotify_import?onboarding=true") }
    val onOther: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_OTHER); open("migration") }
    val onRestore: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_RESTORE); open("settings/backup_restore") }
    // Row 1143 «Tus gustos»: the pickers of Ajustes ▸ Contenido; «Guardar» / «Cancelar» pop back here.
    val onArtists: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_ARTISTS); open("onboarding_artists") }
    val onGenres: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_GENRES); open("onboarding_genres") }
    val onNext: () -> Unit = { ActionLog.tap(ActionId.WELCOME_CONNECT_NEXT); navController.navigate(WELCOME_DONE_ROUTE) }
    // Two existing destinations behind one row: the Spotify import and the playlist migration hub.
    val serviceButtons: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AuraOutlinedButton(onClick = onSpotify) {
                Icon(painterResource(R.drawable.ic_spotify), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.welcome_connect_spotify))
            }
            AuraOutlinedButton(onClick = onOther) {
                Text(stringResource(R.string.welcome_connect_other_service))
            }
        }
    }
    // Row 1143: the same two pickers behind one row, as the services row does.
    val tasteButtons: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AuraOutlinedButton(onClick = onArtists) {
                Text(stringResource(R.string.content_favorite_artists))
            }
            AuraOutlinedButton(onClick = onGenres) {
                Text(stringResource(R.string.content_favorite_genres))
            }
        }
    }

    // Row 1138 (owner 2026-12-13, first-launch «A · Portada y negro»): the new design's look, the same four rows and button.
    if (rememberWelcomePortada()) {
        WelcomePortadaScreen(
            art = WelcomePortadaArt.Connect,
            bottomBar = {
                WelcomePillButton(
                    text = stringResource(if (usedAny) R.string.welcome_continue else R.string.welcome_later),
                    onClick = onNext,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            WelcomeStepIndicator(WelcomeFlow.Step.CONNECT)
            WelcomePortadaTitle(stringResource(R.string.welcome_connect_title))
            WelcomePortadaIntro(stringResource(R.string.welcome_connect_intro))
            Column(
                Modifier
                    .fillMaxWidth()
                    .welcomePortadaGroup(),
            ) {
                ConnectPortadaRow(R.drawable.login, AuraDialCyan, R.string.welcome_connect_google, R.string.welcome_connect_google_desc, onGoogle)
                HorizontalDivider(color = AuraPalette.SurfaceLine, thickness = 0.5.dp)
                ConnectPortadaRow(R.drawable.library_music, AuraDialGreen, R.string.welcome_connect_folder, R.string.welcome_connect_folder_desc, onFolder)
                HorizontalDivider(color = AuraPalette.SurfaceLine, thickness = 0.5.dp)
                ConnectPortadaRow(
                    R.drawable.playlist_add,
                    AuraDialTeal,
                    R.string.welcome_connect_services,
                    R.string.welcome_connect_services_desc,
                    onClick = null,
                    extra = serviceButtons,
                )
                HorizontalDivider(color = AuraPalette.SurfaceLine, thickness = 0.5.dp)
                ConnectPortadaRow(R.drawable.restore, AuraDialOrange, R.string.welcome_connect_restore, R.string.welcome_connect_restore_desc, onRestore)
                HorizontalDivider(color = AuraPalette.SurfaceLine, thickness = 0.5.dp)
                ConnectPortadaRow(
                    R.drawable.star,
                    AuraDialIndigo,
                    R.string.welcome_connect_tastes,
                    R.string.welcome_connect_tastes_desc,
                    onClick = null,
                    extra = tasteButtons,
                )
            }
        }
        return
    }

    Scaffold(
        topBar = {
            AuraTopAppBar(title = {
                Text(stringResource(R.string.welcome_connect_title), fontWeight = FontWeight.Bold)
            })
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = onNext,
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                ) {
                    Text(stringResource(if (usedAny) R.string.welcome_continue else R.string.welcome_later))
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.welcome_connect_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ConnectOption(
                    icon = R.drawable.login,
                    title = R.string.welcome_connect_google,
                    description = R.string.welcome_connect_google_desc,
                    onClick = onGoogle,
                )
                ConnectOption(
                    icon = R.drawable.library_music,
                    title = R.string.welcome_connect_folder,
                    description = R.string.welcome_connect_folder_desc,
                    onClick = onFolder,
                )
                ConnectOption(
                    icon = R.drawable.playlist_add,
                    title = R.string.welcome_connect_services,
                    description = R.string.welcome_connect_services_desc,
                    onClick = null,
                    extra = serviceButtons,
                )
                ConnectOption(
                    icon = R.drawable.restore,
                    title = R.string.welcome_connect_restore,
                    description = R.string.welcome_connect_restore_desc,
                    onClick = onRestore,
                )
                ConnectOption(
                    icon = R.drawable.star,
                    title = R.string.welcome_connect_tastes,
                    description = R.string.welcome_connect_tastes_desc,
                    onClick = null,
                    extra = tasteButtons,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** One row of the new look's solid group: the Ajustes coloured square, title, description and, when it opens a page, a chevron. */
@Composable
private fun ConnectPortadaRow(
    icon: Int,
    fill: Color,
    title: Int,
    description: Int,
    onClick: (() -> Unit)?,
    extra: @Composable () -> Unit = {},
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        AuraSettingsDialSquare(icon, fill)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = AuraType.RowTitle, color = AuraPalette.OnGround)
            Text(stringResource(description), style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted)
            extra()
        }
        if (onClick != null) {
            Icon(
                imageVector = AuraIcons.ChevronRight,
                contentDescription = null,
                tint = AuraPalette.OnGroundDisabled,
                modifier = Modifier.padding(start = 8.dp, top = 6.dp).size(18.dp),
            )
        }
    }
}

@Composable
private fun ConnectOption(
    icon: Int,
    title: Int,
    description: Int,
    onClick: (() -> Unit)?,
    extra: @Composable () -> Unit = {},
) {
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            extra()
        }
    }
    val modifier = Modifier.fillMaxWidth()
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = OptionShape, color = color) { body() }
    } else {
        Surface(modifier = modifier, shape = OptionShape, color = color) { body() }
    }
}

/**
 * Registry row 871: «Listo», the end of the welcome. Reaching it marks the welcome done ([WelcomeDoneKey]) so it is never
 * shown again; «Empezar a escuchar» goes to Inicio, where the welcome tour fires as before (owner: «el tutorial de
 * último», row 209 e).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeDoneScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { context.dataStore.edit { it[WelcomeDoneKey] = true } }
    val onStart: () -> Unit = {
        ActionLog.tap(ActionId.WELCOME_DONE_START)
        scope.launch {
            context.dataStore.edit { it[WelcomeDoneKey] = true }
            navController.navigate(Screens.Home.route) {
                popUpTo(WELCOME_CONNECT_ROUTE) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // Row 1138: the new design's look, the same check, texts and button.
    if (rememberWelcomePortada()) {
        WelcomePortadaScreen(
            art = WelcomePortadaArt.Done,
            bottomBar = {
                WelcomePillButton(
                    text = stringResource(R.string.welcome_done_start),
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            WelcomeStepIndicator(WelcomeFlow.Step.DONE)
            Spacer(Modifier.height(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(64.dp).clip(CircleShape).background(AuraPalette.Teal),
            ) {
                Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = AuraPalette.OnAccent,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.welcome_done_title),
                style = AuraType.ScreenTitle.copy(fontSize = 40.sp, lineHeight = 46.sp),
                color = AuraPalette.OnGround,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.welcome_done_body),
                style = AuraType.RowSubtitle.copy(fontSize = 15.sp, lineHeight = 21.sp),
                color = AuraPalette.OnGroundMuted,
            )
        }
        return
    }

    Scaffold(
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = onStart,
                    modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                ) { Text(stringResource(R.string.welcome_done_start)) }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(R.drawable.done),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.welcome_done_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.welcome_done_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 560.dp),
            )
        }
    }
}

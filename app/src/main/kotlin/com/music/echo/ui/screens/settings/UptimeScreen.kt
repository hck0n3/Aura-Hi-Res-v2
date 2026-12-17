package iad1tya.echo.music.ui.screens.settings

import iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.R
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import androidx.compose.material3.TopAppBar
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.component.AuraSettingsDialPlateLabel
import iad1tya.echo.music.ui.component.auraSettingsDialOn
import iad1tya.echo.music.ui.component.dialPlates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import okhttp3.OkHttpClient
import okhttp3.Request

data class ServiceStatus(
    val name: String, 
    val url: () -> String, 
    val displayUrl: () -> String = url,
    var status: Status = Status.CHECKING,
    var latencyMs: Long? = null
) {
    enum class Status {
        ONLINE, OFFLINE, CHECKING
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UptimeScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    // HALLAZGO-019 resto (2026-08-25): chequeo de disponibilidad acotado — un servicio caído no
    // debe dejar la pantalla esperando para siempre.
    val client = remember {
        OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }
    val musicServices = remember {
        mutableStateListOf(
            // JioSaavn and Qobuz removed (owner directive 2026-09-14): only the main catalogue serves music.
            ServiceStatus("Catálogo principal", { "https://music.youtube.com" }),
        )
    }

    val canvasServices = remember {
        mutableStateListOf(
            // Echo Canvas removed (owner directive 2026-09-14): TIDAL Canvas is the one that works.
            ServiceStatus("Tidal Canvas", { "https://api.tidal.com/v1/" })
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                listOf(musicServices, canvasServices).forEach { list ->
                    list.forEachIndexed { index, service ->
                        list[index] = service.copy(status = ServiceStatus.Status.CHECKING, latencyMs = null)
                        
                        var latency: Long? = null
                        val isOnline = withContext(Dispatchers.IO) {
                            try {
                                val startTime = System.currentTimeMillis()
                                val request = Request.Builder().url(service.url()).head().build()
                                client.newCall(request).execute().use { response ->
                                    latency = System.currentTimeMillis() - startTime
                                    response.isSuccessful || response.isRedirect || response.code in 200..405
                                }
                            } catch (e: Exception) {
                                false
                            }
                        }
                        list[index] = service.copy(
                            status = if (isOnline) ServiceStatus.Status.ONLINE else ServiceStatus.Status.OFFLINE,
                            latencyMs = if (isOnline) latency else null
                        )
                    }
                }
                delay(60_000L) // 1 minute
            }
        }
    }

    // ONE flag read for the whole screen, mirroring AboutScreen: this is a
    // hand-rolled-card screen (no Material3SettingsGroup / Items.kt row to inherit the skin from),
    // so it goes through the AuraPanel seam directly. See ui/newui/AuraPanel.kt.
    // Row 1137: on «C · Dial» each service card is a group's opaque plate under the group's label.
    val skin = rememberAuraPanelSkin().dialPlates()
    val dial = auraSettingsDialOn()
    // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): on the Ajustes deep ground the page lets the index's ground show.
    val deepSettings = skin.darkGround && auraOnSettingsDeepGround()
    val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface

    Scaffold(
        containerColor = ground,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                deepGround = deepSettings, // Row 1131 review: a flat ground keeps a flat bar; row 1213: on the Ajustes deep ground, its depth.
                title = { Text(stringResource(R.string.service_uptime)) },
                navigationIcon = {
                    IconButton(onClick = navController::navigateUp) {
                        Icon(
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = null
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = if (skin.darkGround)
                        AuraPalette.GroundRaised
                    else
                        MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = skin.ink,
                    navigationIconContentColor = skin.ink,
                ),
            )
        },
        contentWindowInsets = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                if (dial) AuraSettingsDialPlateLabel(stringResource(R.string.music_providers)) else Text(
                    text = stringResource(R.string.music_providers),
                    style = AuraType.MenuGroupLabel,
                    fontWeight = FontWeight.Normal,
                    color = skin.inkFaint,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            items(musicServices) { service ->
                ServiceStatusCard(service, skin)
            }
            item {
                Spacer(modifier = Modifier.height(16.dp))
                if (dial) AuraSettingsDialPlateLabel(stringResource(R.string.canvas_providers)) else Text(
                    text = stringResource(R.string.canvas_providers),
                    style = AuraType.MenuGroupLabel,
                    fontWeight = FontWeight.Normal,
                    color = skin.inkFaint,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            items(canvasServices) { service ->
                ServiceStatusCard(service, skin)
            }
        }
    }
}

@Composable
fun ServiceStatusCard(service: ServiceStatus, skin: AuraPanelSkin = rememberAuraPanelSkin()) {
    AuraPanel(
        skin = skin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = service.name,
                    style = AuraType.RowTitle,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.ink
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = service.displayUrl(),
                    style = AuraType.CalloutSubtitle,
                    color = skin.inkMuted
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val statusColor = when (service.status) {
                    ServiceStatus.Status.ONLINE -> Color(0xFF4CAF50)
                    ServiceStatus.Status.OFFLINE -> Color(0xFFF44336)
                    ServiceStatus.Status.CHECKING -> skin.accent
                }
                val statusText = when (service.status) {
                    ServiceStatus.Status.ONLINE -> stringResource(R.string.status_online) + if (service.latencyMs != null) " (${service.latencyMs}ms)" else ""
                    ServiceStatus.Status.OFFLINE -> stringResource(R.string.status_offline)
                    ServiceStatus.Status.CHECKING -> stringResource(R.string.status_checking)
                }
                
                AnimatedContent(
                    targetState = service.status,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(300)) togetherWith fadeOut(animationSpec = tween(300))
                    },
                    label = "statusIcon"
                ) { status ->
                    if (status == ServiceStatus.Status.CHECKING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = statusColor,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            painter = painterResource(
                                id = if (status == ServiceStatus.Status.ONLINE) R.drawable.check else R.drawable.error
                            ),
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelLarge,
                    color = statusColor,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

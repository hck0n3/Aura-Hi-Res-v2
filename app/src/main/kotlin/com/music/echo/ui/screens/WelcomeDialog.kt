package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraDialogWindowEffects
import iad1tya.echo.music.ui.newui.AuraFloatingSurface
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.screens.welcome.rememberWelcomePortada
import iad1tya.echo.music.ui.theme.BrandAccent

private data class WelcomeTourPage(
    val iconRes: Int,
    val title: String,
    val body: String? = null,
    /** Row 1143: [body] as it reads with the new design ([rememberWelcomePortada]), where the bars and the player differ. */
    val newDesignBody: String? = null,
    /** Optional scrollable bullet groups (capabilities summary). */
    val bulletGroups: List<WelcomeBulletGroup> = emptyList(),
)

private data class WelcomeBulletGroup(
    val heading: String,
    val bullets: List<String>,
)

/** The new look's tour card (mock21 `.tour`, 24 px corners). */
private val WelcomeTourCardShape = RoundedCornerShape(24.dp)

/**
 * First-run / version-bump welcome: a short tour of where things live — owner launch request.
 */
@Composable
fun WelcomeDialog(
    onDismissRequest: () -> Unit,
) {
    val skin = rememberAuraPanelSkin()
    val premium = skin.darkGround
    // Row 1138 (owner 2026-12-13, «A · Portada y negro»): with the new design the tour is the mock's solid card.
    val portada = rememberWelcomePortada()
    val soundLimiterBullet = stringResource(R.string.welcome_sound_limiter_bullet)
    val pages = remember(soundLimiterBullet) {
        listOf(
            WelcomeTourPage(
                iconRes = R.drawable.music_note,
                title = "Nueva interfaz Aura",
                body = "Esta versión estrena la apariencia premium: Inicio, Novedades, Radio, Biblioteca, Buscar y el " +
                    "reproductor comparten la misma piel oscura con tipografía y portadas más claras.",
            ),
            WelcomeTourPage(
                iconRes = R.drawable.home_outlined,
                title = "Dónde está todo",
                body = "Barra inferior: Inicio · Novedades · Radio · Biblioteca · Buscar. Arriba a la derecha (engranaje, Ajustes): " +
                    "cuenta (avatar), historial y atajos. El mini-reproductor flota encima de la barra.",
                newDesignBody = "Barra inferior: Inicio · Novedades · Radio · Biblioteca · Buscar. En Inicio, arriba a la izquierda, el " +
                    "avatar (o el engranaje si no has iniciado sesión) abre tu cuenta y Ajustes, y la flecha de al lado muestra " +
                    "Reconocer, Escuchar juntos, Historial y Sin conexión. El mini-reproductor flota encima de la barra.",
            ),
            WelcomeTourPage(
                iconRes = R.drawable.play,
                title = "Reproductor",
                body = "Toca el mini para expandir. Abajo: Letras, cola, dispositivos y Más. " +
                    "Los vídeos se abren en modo vídeo al tocarlos. Cast sigue arriba a la derecha " +
                    "(se oculta con letras en línea para no tapar el texto).",
                newDesignBody = "Toca el mini para expandir. Arriba: los artistas, Canción | Vídeo si la canción tiene " +
                    "vídeo, y el altavoz para elegir por dónde suena. Abajo: la cola, de dónde viene lo que suena, " +
                    "Compartir y ⋯, con Letras, Cast (versión con Google), Buscar y el resto de opciones.",
            ),
            WelcomeTourPage(
                iconRes = R.drawable.info,
                title = "Qué puede hacer Aura",
                bulletGroups = listOf(
                    WelcomeBulletGroup(
                        "Reproducción",
                        listOf(
                            "Gapless y fundido entre canciones (ajustable)",
                            "Vídeo musical, PiP y Modo Ambiente; Cast solo audio (versión con Google)",
                            "Tempo/tono, SponsorBlock y recargar Opus desde el menú del reproductor",
                        ),
                    ),
                    WelcomeBulletGroup(
                        "Sonido",
                        listOf(
                            "EQ de 10 bandas + paramétrico, Auto-EQ de auriculares y Volumen Seguro",
                            soundLimiterBullet,
                        ),
                    ),
                    WelcomeBulletGroup(
                        "Descubrir",
                        listOf(
                            "Inicio se personaliza con lo que reproduces y con los artistas que sigues",
                            "Cola infinita, aleatorio anti-repetición, listas con IA y radar de novedades",
                            "Fijar playlists reales al inicio",
                        ),
                    ),
                    WelcomeBulletGroup(
                        "Biblioteca",
                        listOf(
                            "Sincronizar tu cuenta de Google; importar Spotify, CSV/M3U y más",
                            "Podcasts RSS, medios locales y scrobbling opcional (Last.fm / ListenBrainz)",
                        ),
                    ),
                    WelcomeBulletGroup(
                        "Export / offline",
                        listOf(
                            "Descargar ≠ exportar: descarga queda en la app; exportar escribe MP3 o MP4",
                            "Lista «Vídeos exportados»; Modo sin conexión = cero red para reproducir",
                        ),
                    ),
                    WelcomeBulletGroup(
                        "Plataforma",
                        listOf(
                            "Android Auto / TV; widgets; Escuchar juntos",
                            "Aviso de batería OEM (vuelve tras kills HyperOS) + PlaybackKeepAlive al sonar",
                        ),
                    ),
                ),
            ),
        )
    }
    var page by remember { mutableIntStateOf(0) }
    val current = pages[page].let { if (portada && it.newDesignBody != null) it.copy(body = it.newDesignBody) else it }
    val isLast = page == pages.lastIndex

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        if (premium && portada) {
            AuraDialogWindowEffects(enabled = true)
            Box(
                Modifier
                    .padding(24.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(WelcomeTourCardShape)
                    .background(AuraPalette.FloatingWindowFill),
            ) {
                WelcomeTourBody(
                    current = current,
                    page = page,
                    pageCount = pages.size,
                    isLast = isLast,
                    premium = true,
                    onNext = { if (isLast) onDismissRequest() else page++ },
                    onSkip = onDismissRequest,
                    onBack = { if (page > 0) page-- },
                )
            }
        } else if (premium) {
            AuraDialogWindowEffects(enabled = true)
            AuraFloatingSurface(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                shape = AuraShapes.Card,
            ) {
                WelcomeTourBody(
                    current = current,
                    page = page,
                    pageCount = pages.size,
                    isLast = isLast,
                    premium = true,
                    onNext = { if (isLast) onDismissRequest() else page++ },
                    onSkip = onDismissRequest,
                    onBack = { if (page > 0) page-- },
                )
            }
        } else {
            iad1tya.echo.music.ui.component.AuraCard(
                modifier = Modifier
                    .padding(24.dp)
                    .fillMaxWidth(),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
                WelcomeTourBody(
                    current = current,
                    page = page,
                    pageCount = pages.size,
                    isLast = isLast,
                    premium = false,
                    onNext = { if (isLast) onDismissRequest() else page++ },
                    onSkip = onDismissRequest,
                    onBack = { if (page > 0) page-- },
                )
            }
        }
    }
}

@Composable
private fun WelcomeTourBody(
    current: WelcomeTourPage,
    page: Int,
    pageCount: Int,
    isLast: Boolean,
    premium: Boolean,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onBack: () -> Unit,
) {
    val titleColor = if (premium) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface
    val muted = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant
    val accent = if (premium) AuraPalette.Teal else BrandAccent
    val hasBullets = current.bulletGroups.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasBullets) Modifier
                else Modifier.verticalScroll(rememberScrollState()),
            )
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Aura Hi-Res Player",
            style = if (premium) AuraType.SheetTitle else MaterialTheme.typography.titleLarge,
            color = titleColor,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = BuildConfig.VERSION_NAME,
            style = if (premium) AuraType.Technical else MaterialTheme.typography.labelMedium,
            color = muted,
        )

        Icon(
            painter = painterResource(current.iconRes),
            contentDescription = null,
            tint = accent,
            modifier = Modifier
                .padding(top = 8.dp)
                .size(40.dp),
        )
        Text(
            text = current.title,
            style = if (premium) AuraType.RowTitle else MaterialTheme.typography.titleMedium,
            color = titleColor,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )

        if (hasBullets) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                current.bulletGroups.forEach { group ->
                    Text(
                        text = group.heading,
                        style = if (premium) AuraType.MenuGroupLabel else MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    group.bullets.forEach { line ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "•",
                                style = if (premium) AuraType.CalloutSubtitle else MaterialTheme.typography.bodyMedium,
                                color = muted,
                            )
                            Text(
                                text = line,
                                style = if (premium) AuraType.CalloutSubtitle else MaterialTheme.typography.bodyMedium,
                                color = muted,
                                lineHeight = 18.sp,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        } else {
            Text(
                text = current.body.orEmpty(),
                style = if (premium) AuraType.CalloutSubtitle else MaterialTheme.typography.bodyMedium,
                color = muted,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
        }

        Text(
            text = "${page + 1} / $pageCount",
            style = if (premium) AuraType.Technical else MaterialTheme.typography.labelSmall,
            color = muted,
        )

        Box(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = if (page == 0) onSkip else onBack) {
                Text(
                    text = if (page == 0) "Omitir" else "Atrás",
                    color = muted,
                )
            }
            Button(
                onClick = onNext,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = if (premium) AuraPalette.Ground else MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(if (isLast) "Empezar" else "Siguiente")
            }
        }
    }
}

package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import iad1tya.echo.music.devicesync.RemotePlayback
import iad1tya.echo.music.playback.seekToNextSongManually
import iad1tya.echo.music.echomusic.AudioDeviceBottomSheet
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.ui.component.DampedDragAnimation
import iad1tya.echo.music.ui.component.LiquidSquashStretch
import iad1tya.echo.music.ui.component.isGlassSupported
import iad1tya.echo.music.ui.component.liquidGlassInteractive
import iad1tya.echo.music.constants.CropAlbumArtKey
import iad1tya.echo.music.constants.MiniPlayerBackgroundStyleKey
import iad1tya.echo.music.constants.MiniPlayerHeight
import iad1tya.echo.music.constants.PlayerBackgroundStyle
import iad1tya.echo.music.constants.SwipeSensitivityKey
import iad1tya.echo.music.constants.SwipeThumbnailKey
import iad1tya.echo.music.extensions.togglePlayPause
import iad1tya.echo.music.ui.player.PlayerVideoSurface
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * # The SHELL of the "Interfaz nueva"
 *
 * Six CONTENT screens were rebuilt for the 0.6.144 beta and the frame around them was left classic:
 * an opaque Material top bar, a Material floating-toolbar pill (a glass pill under Liquid Glass), a
 * Material mini-player and two opaque strips over the gesture area. That frame is most of what the
 * owner still saw — "los botones de abajo siguen saliendo como antes", "la parte donde está el título
 * de la app está fea, solo es una barra negra y ya".
 *
 * This file is that frame, in the render's language; `MainActivity` composes it (the classic shell
 * was deleted on 2026-12-02).
 *
 * ## What lives where
 *  · [AuraNavigationBar] — the render's `.nav`: a flush bar on [AuraPalette.Ground] with a hairline
 *    top rule and one glyph+label cell per destination, the active one in [AuraPalette.Teal].
 *  · [AuraMiniPlayer] — the render's `.mi`: a rounded `rgba(255,255,255,.07)` pill above the nav bar.
 *  · [AuraGlobalActions] / [LocalAuraTopActions] — the four actions the deleted global top bar owned,
 *    re-hosted inside each new screen's own header.
 *
 * ## Nothing here re-implements playback
 * Every action is the same call the classic component makes on the same `PlayerConnection`
 * (`togglePlayPause`, `seekToNext`, `seekToPreviousMediaItem`, `castHandler.play/pause`,
 * `toggleMute`), and the same preferences gate the same behaviours ([SwipeThumbnailKey],
 * [SwipeSensitivityKey], [CropAlbumArtKey]).
 */

// ── Metrics ───────────────────────────────────────────────────────────────────────────────────────

/**
 * Height of the new bottom bar's CONTENT band, excluding the system gesture inset (the bar paints its
 * own ground under that inset, which is what replaces the classic opaque strip).
 *
 * This is the new-UI counterpart of `constants.NavigationBarHeight` (72 dp: a 72 dp floating pill plus
 * `FloatingToolbarBottomPadding`). It is deliberately NOT a change to that constant — the classic
 * shell, the nav rail and the TV/car path all still measure themselves with it. `MainActivity` picks
 * between the two, so both the slide distance and the bottom window inset stay consistent with
 * whichever bar is actually drawn; feeding only one of them is how every list ends up mis-padded.
 */
val AuraNavBarHeight: Dp = 64.dp

/**
 * El margen lateral de las superficies FLOTANTES del shell: la píldora del minirreproductor y —
 * con el cristal interactivo encendido — la cápsula de navegación.
 *
 * Existe como constante única por una razón concreta: las dos se dibujan **una encima de la otra**,
 * así que dos números distintos no se leen como dos márgenes, se leen como bordes desalineados. La
 * píldora llevaba un `14.dp` literal y la cápsula nació con otro valor; con eso la barra sobresalía
 * por los lados respecto al minirreproductor que tiene justo encima. Es la misma lección de la fila
 * 254: un valor visual escrito en dos sitios se separa en cuanto se ajusta uno.
 */
val AuraFloatingInset: Dp = 14.dp

/**
 * Lo que la cápsula de navegación se separa arriba y abajo, **solo** con el cristal interactivo.
 *
 * Sale de [AuraNavBarHeight] y no es un número suelto: se resta por arriba y por abajo dentro de
 * esos mismos 64 dp, así que la cápsula queda en 52 dp — cómodo para un glifo de 24 dp ya sin
 * etiqueta, y por encima del objetivo táctil mínimo. Lo que importa es lo que **NO** cambia: la
 * altura total que la barra ocupa en el layout sigue siendo [AuraNavBarHeight] + el inset inferior,
 * que es de donde MainActivity saca `navSlideDistance` y el inset del contenido. Conseguir lo
 * flotante quitando altura habría descuadrado esas tres cosas a la vez.
 */
val AuraNavCapsuleInset: Dp = 6.dp

/**
 * The mini pill's cover corner at the default «Radio de esquina» (owner 2026-12-02, design audit: the
 * pill's old 16 dp outer corner minus its 10 dp padding). A strictly concentric corner inside the capsule
 * would be 20 dp — half the 40 dp cover, a circle — which is not a cover any more.
 */
private val AuraMiniCoverCorner: Dp = 6.dp

/** The new design's mini thumbnail while a video plays: 16:9 at the music cover's 40 dp height (≈ 71 dp wide). */
internal const val AURA_MINI_VIDEO_THUMB_RATIO = 16f / 9f
internal val AURA_MINI_VIDEO_THUMB_WIDTH: Dp = 40.dp * AURA_MINI_VIDEO_THUMB_RATIO

/**
 * Row 1023, the new design's mini (BitChord's MiniPlayer): 2 dp beyond [AuraFloatingInset] is its 16 dp gutter, 4 dp above
 * and below inside [MiniPlayerHeight] is its 56 dp bar, and its cover corner is 8 dp.
 */
private val AURA_MINI_EXTRA_GUTTER: Dp = 2.dp
private val AURA_MINI_BAR_INSET: Dp = 4.dp
private val AURA_MINI_FIXED_COVER_CORNER: Dp = 8.dp

/**
 * Row 1045 (owner 2026-12-09: «esa barra la siento muy delgada», «todo el mini reproductor»): the new design's phone mini, glass
 * bar or not, is taller than BitChord's 56 dp MiniPlayer (its 48 dp glass accessory too): the whole 64 dp [MiniPlayerHeight]
 * slot, 8 dp above and below a 48 dp cover with BitChord's 8 dp corner.
 */
private val AURA_MINI_TALL_INSET: Dp = 0.dp
internal val AURA_MINI_TALL_ART: Dp = 48.dp

// ── Global actions, re-hosted ─────────────────────────────────────────────────────────────────────

/**
 * The global top-bar actions, published by `MainActivity` for the new screens to place inside their
 * own header.
 *
 * The render has NO opaque title bar: the section name ("Inicio", "Biblioteca") lives in the content
 * and the only affordance beside it is a glyph at the right. So the global bar is not drawn at all on
 * routes that own an [AuraScreenHeader] — but its four actions are real controls and dropping them
 * would be a regression, so they move into that header's trailing slot instead.
 *
 * `null` whenever the new UI is off (or the shell has nothing to offer), in which case
 * [AuraTopActions] draws nothing.
 */
val LocalAuraTopActions = compositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * El atajo a INICIO que el minirreproductor dibuja al final de sus controles, o `null`.
 *
 * 🔴 Punto 1 del dueño (2026-09-17): *"botón flotante de inicio: ubicarlo dentro del mini reproductor
 * al final de los controles, y que cuando aparezca el contenido se auto compacte de manera animada
 * para mostrar el botón de inicio desde allí; y luego cuando uno esté donde la barra de abajo aparezca
 * visible, el botón desaparece y el mini reproductor vuelve a la normalidad"*.
 *
 * Es un `CompositionLocal` y no un parámetro por una razón concreta: los dos datos que deciden si el
 * botón existe — la ruta actual y si la barra de abajo se dibuja — viven en `MainActivity`, y el
 * minirreproductor está tres composables más abajo (`BottomSheetPlayerHost` → `AuraPlayer` →
 * `collapsedContent`). Enhebrar un parámetro por esos tres solo para esto añade tres firmas que nadie
 * más usa; este local es el mismo patrón que [LocalAuraTopActions], que existe por lo mismo.
 *
 * `null` = no dibujar nada, y es el valor por defecto: con la barra de abajo visible ya hay un botón de
 * Inicio ahí, y dos a la vez sería peor que ninguno.
 */
val LocalAuraHomeShortcut = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Opens live internet radio (RadioBrowser stations). Always provided from MainActivity while the
 * Aura shell is up — the mini pill draws the Radio control unconditionally.
 */
val LocalAuraLiveRadioShortcut = compositionLocalOf<(() -> Unit)?> { null }

/** Which of the global actions [AuraGlobalActions] draws. See [LocalAuraTopActionsPart]. */
enum class AuraTopActionsPart { All, AccountOnly, WithoutAccount }

/**
 * A collapsible header (Inicio, Buscar, Novedades) keeps the account avatar ALWAYS visible next to its show/hide
 * toggle and hides only the other buttons behind it (owner 2026-10-17: «el avatar siempre se mire y los demás
 * botones de arriba quedan ocultos»). The same [LocalAuraTopActions] lambda is composed twice with a different
 * part, so no screen has to know how the actions are built.
 */
val LocalAuraTopActionsPart = compositionLocalOf { AuraTopActionsPart.All }

/** Renders [LocalAuraTopActions], or nothing. Put it in `AuraScreenHeader(trailing = ...)`. */
@Composable
fun AuraTopActions() {
    LocalAuraTopActions.current?.invoke()
}

/**
 * The four actions the classic `TopAppBar` carried, drawn in the render's language — plus
 * Reconocimiento.
 *
 * Every label is the SAME string resource the classic bar used — `R.string.together`,
 * `R.string.history`, `R.string.offline_mode`, `R.string.account`, `R.string.recognition` — and every
 * click is the same lambda, built in `MainActivity` where the state lives. Nothing is re-derived here.
 *
 * ## Why Reconocimiento is here
 * The render's bottom bar has exactly four cells and the fourth is AJUSTES, so [AuraNavigationBar] now
 * draws that. The build had been spending that slot on a recognition mic instead, and the mic is not
 * a free thing to drop: `navigate("recognition…")` exists in exactly ONE place in the whole app, so
 * that cell was the feature's only door. Rather than delete a shipped feature to satisfy the render,
 * it moves up here — still persistent, still one tap, still labelled in Spanish from the same string.
 * It is drawn FIRST so the account avatar keeps the trailing corner the render gives it.
 */
@Composable
fun AuraGlobalActions(
    showListenTogether: Boolean,
    onListenTogetherClick: () -> Unit,
    showHistory: Boolean,
    onHistoryClick: () -> Unit,
    offlineMode: Boolean,
    onOfflineToggle: () -> Unit,
    accountImageUrl: String?,
    onAccountClick: () -> Unit,
    onRecognitionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val part = LocalAuraTopActionsPart.current
    val showOthers = part != AuraTopActionsPart.AccountOnly
    val showAccount = part != AuraTopActionsPart.WithoutAccount
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
      if (showOthers) {
        AuraIconButton(
            icon = AuraIcons.Mic,
            contentDescription = stringResource(R.string.recognition),
            onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_RECOGNITION); onRecognitionClick() },
            size = 20.dp,
            tint = AuraPalette.OnGroundFaint,
        )
        if (showListenTogether) {
            AuraIconButton(
                icon = AuraIcons.People,
                contentDescription = stringResource(R.string.together),
                onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_TOGETHER); onListenTogetherClick() },
                size = 20.dp,
                tint = AuraPalette.OnGroundFaint,
            )
        }
        if (showHistory) {
            AuraIconButton(
                icon = AuraIcons.History,
                contentDescription = stringResource(R.string.history),
                onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_HISTORY); onHistoryClick() },
                size = 20.dp,
                tint = AuraPalette.OnGroundFaint,
            )
        }
        // Modo sin conexión: teal while ON, because it is a state the user must be able to read at a
        // glance — the classic bar only swapped the glyph.
        AuraIconButton(
            icon = if (offlineMode) AuraIcons.CloudOff else AuraIcons.Cloud,
            contentDescription = stringResource(R.string.offline_mode),
            onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_OFFLINE); onOfflineToggle() },
            size = 20.dp,
            tint = if (offlineMode) AuraPalette.Teal else AuraPalette.OnGroundFaint,
        )
      }
      if (showAccount) {
        // Guest mode (owner 2026-12-16): a small «Invitado» label next to the account button while the guest profile is in use.
        // Row 2357: touching it offers the way out.
        if (iad1tya.echo.music.utils.GuestProfile.active) {
            var askLeave by remember { mutableStateOf(false) }
            if (askLeave) iad1tya.echo.music.ui.component.GuestModeConfirmDialog(onDismiss = { askLeave = false })
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Pill)
                    .clickable(
                        onClickLabel = stringResource(R.string.guest_mode_exit),
                        role = Role.Button,
                        onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_GUEST); askLeave = true },
                    ),
            ) {
                Text(
                    text = stringResource(R.string.guest_badge),
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.SurfaceFill)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        // Cuenta / ajustes. With a signed-in avatar it is the avatar, exactly as today; otherwise the
        // render's cog. Drawn small, touched at 48 dp.
        val unseen = rememberAuraNoticeUnseen()
        val accountLabel = stringResource(R.string.account)
            .let { if (unseen) stringResource(R.string.notices_account_new, it) else it }
        if (accountImageUrl != null) {
            Box(
                modifier = Modifier
                    .sizeIn(
                        minWidth = AuraSpacing.MinTouchTarget,
                        minHeight = AuraSpacing.MinTouchTarget,
                    )
                    .clip(CircleShape)
                    .clickable(
                        onClickLabel = accountLabel,
                        role = Role.Button,
                        onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_ACCOUNT); onAccountClick() },
                    )
                    .auraButtonName(accountLabel),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = accountImageUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape),
                )
                if (unseen) AuraNoticeDot(Modifier.offset(x = 10.dp, y = (-10).dp))
            }
        } else {
            Box(contentAlignment = Alignment.Center) {
            AuraIconButton(
                icon = AuraIcons.Settings,
                contentDescription = accountLabel,
                onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_ACCOUNT_ICON); onAccountClick() },
                size = 20.dp,
                tint = AuraPalette.OnGroundFaint,
            )
                if (unseen) AuraNoticeDot(Modifier.offset(x = 9.dp, y = (-9).dp))
            }
        }
      }
    }
}

// ── Bottom navigation ─────────────────────────────────────────────────────────────────────────────

@Composable
fun AuraNavigationBar(
    items: List<Screens>,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    onSettingsClick: (() -> Unit)? = null,
    settingsSelected: Boolean = false,
    /** true while the bar slides with the player sheet: its glass gives way to the same tint (see [AuraMiniPlayer]). */
    glassPaused: () -> Boolean = { false },
) {
    // The shell is composed by `MainActivity` OUTSIDE the screen hosts, so it cannot rely on a host
    // having resolved the palette first — on a cold start the bar can compose before any screen does.
    // Idempotent, so this costs three comparisons once the values have settled.
    AuraPaletteSync()
    // Row 1023: the new design's bar is BitChord's (AuraNewDesignBars.kt), with the same tabs, callbacks and height.
    if (AuraFixedGlass.on) {
        AuraNewDesignNavigationBar(
            items = items,
            isSelected = isSelected,
            onItemClick = onItemClick,
            bottomInset = bottomInset,
            modifier = modifier,
            onSettingsClick = onSettingsClick,
            settingsSelected = settingsSelected,
            glassPaused = glassPaused,
        )
        return
    }
    val novedadesDot = rememberNovedadesDot()

    val density = LocalDensity.current
    // Measured geometry of every cell, keyed by its index in the row (Ajustes, when present, is the
    // last index). Populated from onGloballyPositioned, so the pill tracks whatever the row actually
    // laid out — equal weights, an odd trailing pixel, a three-cell row without Listen Together.
    val cellOffsets = remember { mutableStateMapOf<Int, Dp>() }
    val cellWidths = remember { mutableStateMapOf<Int, Dp>() }

    val settingsIndex = if (onSettingsClick != null) items.size else -1
    // Read by the bar's edge-tap router (row 825), whose detector must not restart when a lambda changes.
    val latestItems by rememberUpdatedState(items)
    val latestIsSelected by rememberUpdatedState(isSelected)
    val latestOnItemClick by rememberUpdatedState(onItemClick)
    val latestOnSettingsClick by rememberUpdatedState(onSettingsClick)
    val selectedIndex = when {
        settingsSelected && settingsIndex >= 0 -> settingsIndex
        else -> items.indexOfFirst { isSelected(it) }
    }

    val targetWidth = cellWidths[selectedIndex] ?: 0.dp
    val targetOffset = cellOffsets[selectedIndex] ?: 0.dp
    val pillWidth = remember { Animatable(0.dp, Dp.VectorConverter) }
    val pillOffset = remember { Animatable(0.dp, Dp.VectorConverter) }

    // Leído AQUÍ y no más abajo porque el motor de la pastilla lo necesita antes: en Kotlin un val
    // local no existe hasta su línea, y tenerlo declarado después de su primer uso no compila.
    val glassConfig = LocalGlassEffectConfig.current
    // Owner 2026-12-02: «Barra de navegación de cristal» off = this bar has no glass at all.
    val interactiveGlass = glassConfig.interactive && glassConfig.globalEnabled && isGlassSupported() &&
        glassConfig.navBarEnabled

    // ── "Cristal interactivo": la pastilla deja de ser un rectángulo que se desliza ────────────────
    // Orden del dueño (2026-09-16): *"que todo lo que pones en cristal interactivo tenga una apariencia
    // más bonita, flotante y animada según las acciones"*, y acto seguido: *"pero que pase todo eso
    // cuando yo active el cristal interactivo"*. De ahí que TODO esto cuelgue de `interactiveGlass`;
    // con el interruptor apagado no se crea ni el motor ni el ámbito de corrutina.
    //
    // REPARTO DELIBERADO: el movimiento existente (pillWidth/pillOffset) sigue decidiendo DÓNDE está la
    // pastilla, y el motor nuevo solo decide CÓMO se deforma. Separarlo así es lo que permite añadir el
    // efecto sin tocar la navegación — un solo sitio nuevo que leer si algo se ve raro, y cero riesgo de
    // que un gesto mal interpretado cambie de pestaña.
    val liquidScope = rememberCoroutineScope()
    val liquidPill = remember(items.size) {
        DampedDragAnimation(
            animationScope = liquidScope,
            initialValue = selectedIndex.coerceAtLeast(0).toFloat(),
            valueRange = 0f..(items.size - 1).coerceAtLeast(1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            // 76/56: la pastilla se infla POR ENCIMA del alto de la barra, así que asoma por fuera —
            // es el número del original y es lo que la hace parecer que flota en vez de encenderse.
            pressedScale = 76f / 56f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> },
        )
    }
    LaunchedEffect(targetWidth, targetOffset) {
        if (pillWidth.value == 0.dp) {
            // First measurement of this bar: LAND on the selected cell. Animating from the zero the
            // Animatable starts at would fly the pill in from the left edge every cold start and every
            // configuration change, which reads as a glitch rather than as a transition.
            pillWidth.snapTo(targetWidth)
            pillOffset.snapTo(targetOffset)
        } else {
            launch { pillWidth.animateTo(targetWidth, AuraMotion.dp) }
            pillOffset.animateTo(targetOffset, AuraMotion.dp)
        }
    }

    // Dispara la deformación al cambiar de pestaña. Sin esto el motor existiría y no haría NADA — un
    // interruptor que promete animación y no anima es exactamente el placebo que este repo no admite.
    // Solo con el cristal interactivo encendido, y solo cuando la pastilla ya tiene sitio: en la primera
    // medición la barra ATERRIZA en su celda (ver arriba), y deformar un aterrizaje se ve como un fallo.
    LaunchedEffect(selectedIndex, interactiveGlass) {
        if (interactiveGlass && selectedIndex >= 0 && pillWidth.value > 0.dp) {
            liquidPill.animateToValue(selectedIndex.toFloat())
        }
    }
    // Passed as State, never unwrapped here: the values are read inside [AuraNavIndicator], so the
    // slide recomposes that one Box and never this bar (which would re-run every cell, every
    // stringResource and every icon lookup, 60×/s, on every tab switch).

    // SHELL GLASS (A1): with a live haze source the bar's surface IS the hazeChild film (the style
    // carries its own backgroundColor + 0.72 tint + opaque fallbackTint) — drawing an opaque
    // .background on top of it would cover the glass entirely, so the ground moves INSIDE the
    // fallback: no source (glass off, previews, sub-API-31) = today's opaque bar, byte-identical.
    //
    // SCROLL FREEZE (registry row 196, audit fix #1): while any screen below is scrolling (gesture or
    // fling) the hazeChild is REPLACED by the frozen tint — the flat GroundRaised.copy(0.72f) the
    // detail bars use, a substitute FOR the glass (never painted on top of it: hazeChild IS the
    // surface, lesson 0b1151e), not an extra layer. Idle → glass returns; the bar itself never
    // scrolls, so the expensive case for its sample is exactly the case this gate turns off.
    // ALWAYS-SAMPLING CHROME (owner directive 2026-08-31: "si me desplazo se desactiva y eso no
    // tiene que ser así"): shellGlass stays live through every scroll — the row-196 sig-11 never
    // came from the chrome (the stable ran it for weeks); it came from the detail bars, which are
    // gone from the sampling path, and haze 1.7.2 carries the Samsung shader fix. (Performance Mode never reaches the
    // glass: it turns Liquid Glass off — MainActivity glassRuntimeAllowed — so there is no source to sample.)
    // AUDIT P6: the dead rememberShellScrollActive() read is GONE — it subscribed the nav bar to
    // every fling of every screen (a recomposition per gesture for a value nothing consumed).
    // "Cristal interactivo" (SimpMusic) — la MISMA barra, otra receta: desenfoque y oscurecido que se
    // adaptan a la luminancia de lo que pasa por debajo, y lente proporcional. Muestrea `appBackdrop`,
    // que MainActivity graba con esta apariencia solo cuando esta opción está encendida.
    //
    // 🔴 ORDEN DEL DUEÑO (2026-09-16): *"en el mini reproductor con su barra de abajo que solo salgan
    // los iconos flotantes en una barra sin texto para que el efecto liquid glass cristal interactivo
    // se vea mejor, pero solo cuando esté activado"*.
    //
    // Tenía razón, y de paso resuelve una tensión que dejé escrita aquí mismo el mismo día: la
    // reacción al tacto iba con `interactive = false` porque **esta barra ocupa todo el ancho**, y
    // escalar algo a pantalla completa se lee como un fallo de dibujo, no como cristal. Esa nota daba
    // por fija la forma de la barra. Convertida en cápsula flotante, el motivo desaparece y el
    // escalado pasa a ser lo que el original hace en esa misma forma — así que con el interruptor
    // encendido la barra pasa a `interactive = true`.
    //
    // Por qué la cápsula hace que el efecto se vea mejor y no es solo estética: esta receta muestrea
    // lo que pasa por DEBAJO y le aplica lente y refracción. Una barra a todo el ancho y pegada al
    // suelo tapa una banda entera de pantalla, así que casi todo lo que refracta es el propio fondo
    // quieto. Flotando, la lista sigue moviéndose alrededor Y por debajo, y eso es lo que se ve como
    // cristal.
    //
    // **La altura total NO cambia**, y es deliberado: MainActivity calcula `navSlideDistance` como
    // `bottomInset + AuraNavBarHeight` y de ahí salen el deslizamiento de la hoja del reproductor y el
    // inset inferior del contenido. Si la barra encogiera, esas tres cosas dejarían de coincidir y la
    // última fila de cada lista quedaría tapada o flotando. Lo flotante se consigue con márgenes
    // DENTRO de la misma altura, no quitando altura.
    val navHazeState = LocalShellHazeState.current
    // Owner 2026-12-02 («verifica que todas las animaciones sean fluidas»): a glass that slides with the player sheet
    // re-blurs the screen behind it on every frame of the flip. While it moves it is its own tint; at rest, glass.
    val glassMoving = glassPaused()
    val navBarModifier = when {
        // Flotando, el cristal NO va aquí: va en la cápsula de dentro (ver más abajo), porque si se
        // quedara en la columna el efecto seguiría cubriendo todo el ancho y solo habríamos movido
        // los iconos.
        interactiveGlass -> modifier.fillMaxWidth()

        navHazeState != null && glassConfig.navBarEnabled && !glassMoving ->
            modifier
                .fillMaxWidth()
                .then(Modifier.shellGlass(navHazeState))

        else ->
            modifier
                .fillMaxWidth()
                .background(shellGlassTint)
    }
    Column(
        modifier = navBarModifier,
    ) {
        // El filete separa la barra del contenido cuando está pegada al suelo. Sobre una cápsula
        // flotante sería una raya suelta cruzando la pantalla por encima de ella.
        if (!interactiveGlass) AuraDivider()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(AuraNavBarHeight)
                // Row 825: the strip no cell covers (the bands above and below a cell, the floating capsule's side
                // margins and its rounded ends) took no touch, so a tap there fell THROUGH the bar to whatever list row
                // was scrolled behind it. A tap no cell answered goes to the cell under it, or the nearest one.
                .pointerInput(interactiveGlass) {
                    val rowStart = if (interactiveGlass) AuraFloatingInset.toPx() else 0f
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        if (down.isConsumed || up.isConsumed) return@awaitEachGesture
                        if ((up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                        val currentItems = latestItems
                        val onSettings = latestOnSettingsClick
                        val count = currentItems.size + (if (onSettings != null) 1 else 0)
                        val cells = ArrayList<ClosedFloatingPointRange<Float>>(count)
                        for (i in 0 until count) {
                            val start = cellOffsets[i]?.toPx() ?: return@awaitEachGesture
                            val width = cellWidths[i]?.toPx() ?: return@awaitEachGesture
                            cells.add(start..(start + width))
                        }
                        val index = auraNavCellAt(up.position.x - rowStart, cells)
                        if (index < 0) return@awaitEachGesture
                        up.consume()
                        if (index < currentItems.size) {
                            val screen = currentItems[index]
                            latestOnItemClick(screen, latestIsSelected(screen))
                        } else {
                            onSettings?.invoke()
                        }
                    }
                }
                .then(
                    if (interactiveGlass) {
                        // Los márgenes van AQUÍ, en la misma caja que ya medía `AuraNavBarHeight`, así
                        // que la altura que ve MainActivity es idéntica. Y el cristal va en esta caja,
                        // que es la que tiene la forma de cápsula: `drawBackdrop` coloca el borde de
                        // luz y la refracción SEGÚN la forma que se le pasa — la lección de la fila
                        // 254, cuando el minirreproductor salía con las esquinas cuadradas.
                        Modifier
                            .padding(horizontal = AuraFloatingInset, vertical = AuraNavCapsuleInset)
                            .clip(AuraShapes.Pill)
                            .let { capsule ->
                                if (glassMoving) {
                                    capsule.background(shellGlassTint)
                                } else {
                                    capsule.liquidGlassInteractive(
                                        config = glassConfig,
                                        shape = AuraShapes.Pill,
                                        interactive = true,
                                        backgroundLuminance = rememberShellBackdropLuminance(),
                                    )
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
        ) {
                AuraNavIndicator(
                    width = pillWidth.asState(),
                    offsetX = pillOffset.asState(),
                    liquid = liquidPill.takeIf { interactiveGlass },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize(),
                ) {
                items.forEachIndexed { index, screen ->
                    val selected = isSelected(screen)
                    AuraNavItem(
                        icon = auraNavIcon(screen),
                        label = stringResource(screen.titleId),
                        selected = selected,
                        showLabel = !interactiveGlass,
                        dot = auraNavShowsDot(screen, selected, novedadesDot),
                        onClick = { auraNavTap(screen); onItemClick(screen, selected) },
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            cellWidths[index] = with(density) { coordinates.size.width.toDp() }
                            cellOffsets[index] = with(density) { coordinates.positionInParent().x.toDp() }
                        },
                    )
                }
                if (onSettingsClick != null) {
                    AuraNavItem(
                        icon = AuraIcons.Settings,
                        label = stringResource(R.string.settings),
                        selected = settingsSelected,
                        showLabel = !interactiveGlass,
                        onClick = onSettingsClick,
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            cellWidths[settingsIndex] = with(density) { coordinates.size.width.toDp() }
                            cellOffsets[settingsIndex] =
                                with(density) { coordinates.positionInParent().x.toDp() }
                        },
                    )
                }
            }
        }
        // The bar's own ground continues under the gesture bar, so content scrolling past the last row
        // is covered by the bar itself rather than by a separate opaque rectangle.
        Spacer(Modifier.height(bottomInset))
    }
}

/**
 * The pill that marks the selected cell. Sized and positioned from the cells' own measured geometry,
 * so it lands on the cell rather than on an assumption about how the row divided itself.
 *
 * Nothing is drawn until the row has reported a width, so no zero-width pill is ever laid out.
 */
@Composable
private fun AuraNavIndicator(
    width: State<Dp>,
    offsetX: State<Dp>,
    liquid: DampedDragAnimation? = null,
) {
    // The slide is read in the layout phase (placement and measure), never here: read here, every frame of a tab
    // switch recomposed this Box. Only "has the row been measured yet" is a composition read.
    val measured by remember(width) { derivedStateOf { width.value > 0.dp } }
    if (!measured) return
    Box(
        modifier = Modifier
            .offset { IntOffset(offsetX.value.roundToPx(), 0) }
            .layout { measurable, constraints ->
                // What `.width(w)` did, with w read here.
                val w = width.value.roundToPx().coerceAtLeast(0).coerceIn(constraints.minWidth, constraints.maxWidth)
                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
            .fillMaxHeight()
            // El aplastar-y-estirar del cristal interactivo. En `graphicsLayer` y no en un `scale`
            // suelto a propósito: el bloque se ejecuta en la fase de DIBUJO, así que leer aquí los
            // cuatro resortes repinta sin recomponer — un fotograma de la barra no cuesta un árbol.
            // Con `liquid` a null (interruptor apagado) no hay capa ni lectura: la pastilla es
            // exactamente la de hoy.
            .then(
                if (liquid != null) {
                    Modifier.graphicsLayer {
                        scaleX = LiquidSquashStretch.scaleX(liquid.scaleX, liquid.velocity)
                        scaleY = LiquidSquashStretch.scaleY(liquid.scaleY, liquid.velocity)
                    }
                } else {
                    Modifier
                },
            )
            // Inset so the pill reads as a marker behind the cell, not as a second bar.
            .padding(horizontal = 10.dp, vertical = 8.dp)
            // Inside the floating capsule the marker is a capsule too (concentric with it); on the
            // full-width bar it keeps the highlight corner.
            .background(AuraPalette.NavIndicator, if (liquid != null) AuraShapes.Pill else AuraShapes.Highlight),
    )
}

/**
 * Row 825: the cell a tap at [x] belongs to — the one whose span contains it, else the nearest one (a tap in the
 * capsule's side margin goes to the end cell next to it). [cells] are the measured spans in the row's own pixels,
 * in order; -1 when there is none. Pure, for test.
 */
internal fun auraNavCellAt(x: Float, cells: List<ClosedFloatingPointRange<Float>>): Int {
    if (cells.isEmpty()) return -1
    cells.forEachIndexed { i, span -> if (x in span) return i }
    var best = 0
    var bestDistance = Float.MAX_VALUE
    cells.forEachIndexed { i, span ->
        val distance = if (x < span.start) span.start - x else x - span.endInclusive
        if (distance < bestDistance) {
            best = i
            bestDistance = distance
        }
    }
    return best
}

/**
 * One cell of [AuraNavigationBar]: `.nv` in the render — a 24 dp glyph over an 8.5 px label.
 *
 * The unselected tint is [AuraPalette.NavInactive] (62 %, ~7:1 on [AuraPalette.Ground]), NOT
 * [AuraPalette.OnGroundGhost] (48 %, ~4.5:1). The ghost step only just clears the AA floor and it is
 * meant for tertiary data you may or may not read; on the PRIMARY navigation it made three of the four
 * cells look disabled — and the bar itself is fully opaque, so this was never a transparency problem
 * to fix on the bar.
 */
@Composable
private fun RowScope.AuraNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showLabel: Boolean = true,
    dot: Boolean = false,
) {
    val transition = updateTransition(targetState = selected, label = "auraNavItem")
    val tint by transition.animateColor(
        transitionSpec = { AuraMotion.color() },
        label = "auraNavTint",
    ) { isSelected -> if (isSelected) AuraPalette.Teal else AuraPalette.NavInactive }
    val iconScale by transition.animateFloat(
        transitionSpec = { AuraMotion.press() },
        label = "auraNavIconScale",
    ) { isSelected -> if (isSelected) 1.12f else 1f }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) AuraMotion.PRESS_SCALE else 1f,
        animationSpec = AuraMotion.pressFloat,
        label = "auraNavPressScale",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .weight(1f)
            .fillMaxWidth()
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .tvFocusable(rememberIsTvOrCar(), AuraShapes.Highlight, scaleFocused = 1f)
            // Row 825 («los bordes de las pestañas»): the clickable sits OUTSIDE the press layer and the rounded clip.
            // Inside them, the 0.91 press scale shrank its bounds under a still finger, so a tap near the cell's edge
            // was lifted "outside" and cancelled, and the 14 dp corners were not hit-testable at all. The ripple is
            // drawn inside both by `indication` below, so the cell looks exactly as before.
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = label,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics {
                this.selected = selected
                // Icon-only cell (row 734): without its label drawn, name it, or TalkBack reads a bare «Pestaña».
                if (!showLabel) contentDescription = label
            }
            // Read in the layer block, i.e. in the draw phase: a press scales the cell without
            // recomposing it.
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(AuraShapes.Highlight)
            .indication(interactionSource, LocalIndication.current)
            .padding(vertical = 8.dp),
    ) {
        AuraIconGlyph(
            icon = icon,
            contentDescription = null,
            size = 24.dp,
            tint = tint,
            modifier = Modifier.graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
            }.auraNavDot(dot),
        )
        // `label` sigue llegando siempre aunque no se pinte: es el `onClickLabel` y la descripción de
        // accesibilidad de la celda, así que quitar el texto de la pantalla NO deja la navegación muda
        // para un lector de pantalla.
        if (showLabel) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = AuraType.NavLabel,
                color = tint,
                maxLines = 1,
                textAlign = TextAlign.Center,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/**
 * «Salida de audio» of the wide mini player (Spotify's devices button): opens the same output picker the queue bar's
 * speaker opens. A painter glyph, like that button, so it keeps the same drawing.
 */
@Composable
private fun AuraMiniOutputButton(interactive: Boolean) {
    var show by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .sizeIn(minWidth = AuraSpacing.MinTouchTarget, minHeight = AuraSpacing.MinTouchTarget)
            .tvFocusable(rememberIsTvOrCar(), CircleShape)
            .clip(CircleShape)
            .then(if (interactive) Modifier.unstealableClick { ActionLog.tap(ActionId.MINI_OUTPUT); show = true } else Modifier)
            .clickable(
                enabled = interactive,
                onClickLabel = stringResource(R.string.cd_audio_output),
                role = Role.Button,
            ) { ActionLog.tap(ActionId.MINI_OUTPUT); show = true }
            .auraButtonName(stringResource(R.string.cd_audio_output)),
    ) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(R.drawable.speaker_apple),
            contentDescription = null,
            tint = AuraPalette.OnGround,
            modifier = Modifier.size(21.dp),
        )
    }
    if (show) AudioDeviceBottomSheet(onDismiss = { show = false }, extras = { AuraDjSlab() }) // row 2371
}

/**
 * Spotify's floating bottom bar for WIDE windows (owner 2026-10-15): the same cells as [AuraNavigationBar] inside a
 * rounded capsule. Sized and placed by the caller (`MainActivity`): centred when nothing plays, on the left of the
 * mini player when something does. The glass/ground recipe is the mini pill's, so the two read as one family.
 */
@Composable
fun AuraWideNavCapsule(
    items: List<Screens>,
    isSelected: (Screens) -> Boolean,
    onItemClick: (Screens, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** See [AuraNavigationBar]: true while the capsule slides with the player sheet (tint instead of glass). */
    glassPaused: () -> Boolean = { false },
) {
    AuraPaletteSync()
    // Row 1023: BitChord's glass capsule in the new design (AuraNewDesignBars.kt).
    if (AuraFixedGlass.on) {
        AuraNewDesignWideCapsule(items, isSelected, onItemClick, modifier, glassPaused)
        return
    }
    val novedadesDot = rememberNovedadesDot()
    val hazeState = LocalShellHazeState.current
    val glassMoving = glassPaused()
    val glass = LocalGlassEffectConfig.current
    // Owner 2026-10-15 (beta5 screenshot): «el flotante de la barra que explora la biblioteca también lo quiero
    // liquid glass como el del reproductor». Same switch the mini pill and the phone's bar read: the REAL liquid
    // glass (refraction + light rim) whenever the user has it on and the device supports it; the haze film /
    // frozen tint / opaque ground fallbacks are unchanged underneath.
    // Owner 2026-12-02: «Barra de navegación de cristal» governs this capsule too.
    val liquidGlass = glass.interactive && glass.globalEnabled && isGlassSupported() && glass.navBarEnabled
    // Owner 2026-12-02: a capsule, like the mini pill beside it and the phone's floating capsule.
    val capsuleShape = AuraShapes.Pill
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(capsuleShape)
            .let { base ->
                when {
                    glassMoving && (liquidGlass || (hazeState != null && glass.navBarEnabled)) -> base.background(shellGlassTint)
                    liquidGlass -> base.liquidGlassInteractive(
                        config = glass,
                        shape = capsuleShape,
                        // The mini pill's soft 1.04: a wide surface must not balloon under the finger. The gesture
                        // does not consume events, so taps on the cells and drags are unaffected.
                        pressedScale = 1.04f,
                        interactive = true,
                        backgroundLuminance = rememberShellBackdropLuminance(),
                    )
                    hazeState == null || !glass.navBarEnabled -> base.background(shellGlassTint)
                    else -> base.shellGlass(hazeState)
                }
            }
            // The liquid glass draws its own rim: the line only without it (the same rule as the mini pill).
            .then(if (liquidGlass) Modifier else Modifier.border(1.dp, AuraPalette.SurfaceLine, capsuleShape))
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        items.forEach { screen ->
            val selected = isSelected(screen)
            AuraNavItem(
                icon = auraNavIcon(screen),
                label = stringResource(screen.titleId),
                selected = selected,
                onClick = { auraNavTap(screen); onItemClick(screen, selected) },
                dot = auraNavShowsDot(screen, selected, novedadesDot),
                modifier = Modifier.background(
                    if (selected) AuraPalette.NavIndicator else Color.Transparent,
                    // Concentric with the capsule around it.
                    AuraShapes.Pill,
                ),
            )
        }
    }
}

/**
 * Destination → glyph. Exhaustive over the sealed [Screens] hierarchy on purpose: adding a destination
 * without giving it an Aura glyph must fail to compile, not fall back to a blank cell.
 */
internal fun auraNavIcon(screen: Screens): ImageVector = when (screen) {
    Screens.Home -> AuraIcons.Home
    Screens.Search -> AuraIcons.Search
    Screens.Library -> AuraIcons.Library
    Screens.ListenTogether -> AuraIcons.People
    Screens.Novedades -> AuraIcons.Novedades
    Screens.Radio -> AuraIcons.Radio
}

// ── Mini player ───────────────────────────────────────────────────────────────────────────────────

/**
 * The render's mini player (`.mi`): a rounded pill inset from both gutters, outlined with
 * [AuraPalette.SurfaceLine] — cover, title, artist, transport. Nothing else, exactly as drawn.
 *
 * ## It has an OPAQUE ground, and that is not optional
 * The render's `.mi` is `rgba(255,255,255,.07)` because in a browser it sits on the page's own dark
 * body. On Android it does not: the sheet's ground slot is deliberately not composed while the sheet
 * is collapsed (`BottomSheet.kt:67-77`), and collapsed is exactly when this pill is on screen — so
 * [AuraPalette.SurfaceFill] alone meant 7 % white composited onto whatever the NavHost was drawing,
 * with a scrolling list showing through the title. "Está tan transparente que no se define nada."
 *
 * The pill therefore starts from [AuraPalette.GroundRaised] (opaque) and only then applies the
 * render's film. On top of that ground, and only from API 31 up, it draws the same cheap "glass" the
 * classic mini already ships: ONE 128×128 decode of the current cover, blurred once with
 * `Modifier.blur(30.dp)`, under a 45 % black scrim. Per TRACK, not per frame, and no backdrop is
 * sampled — see the comment at the call site.
 *
 * It replaces the call to the CLASSIC `MiniPlayer` that `AuraPlayer` made verbatim. That classic mini
 * is where the unrequested Liquid Glass came from — it reads `MiniPlayerBackgroundStyleKey`, a one-time
 * migration had written `LIQUID_GLASS` into that key on high-tier devices, and its `LIQUID_GLASS` branch
 * draws the real backdrop-sampling shader (`MiniPlayer.kt:1219`).
 *
 * This pill reads the SAME key — the control belongs to the user and hiding it was itself a loss — but
 * it can never draw that shader: its `LIQUID_GLASS` is a still, frosted cover under the render's film
 * (`auraGroundRecipe`), one decode per track, no backdrop sample. The value the migration wrote is
 * undone once in `App.kt`, so honouring the key does not resurrect what the owner rejected. See the
 * comment at the ground call site below.
 *
 * ## What is preserved from the classic mini, and how
 *  · **Video.** When the player is in video mode and this mini owns the surface, the artwork slot
 *    hosts `PlayerVideoSurface` — the same single-surface contract (`shouldBindVideoSurface`) the
 *    classic mini honours, so the expanded player and the mini never bind two surfaces at once.
 *  · **Prev / next.** Drawn as real buttons flanking play/pause, the same three-control row the
 *    classic mini has (`MiniPlayer.kt` prev / play / next). The render's `.mi` draws only play/pause
 *    and an earlier revision of this composable followed it literally, leaving the swipe below as the
 *    ONLY way to change track — and that swipe is gated on [SwipeThumbnailKey], an OPTIONAL
 *    preference. Turning that preference off therefore removed skip from the mini player entirely.
 *    A core transport control may not depend on an optional gesture, so the buttons are always drawn
 *    and the swipe stays as the accelerator it was meant to be. Disabled (not hidden) when
 *    `canSkipPrevious` / `canSkipNext` is false or for a Listen Together guest, exactly as classic.
 *  · **Swipe to change track.** Gated on [SwipeThumbnailKey] (default ON) with the classic
 *    [SwipeSensitivityKey] threshold curve and the classic actions, and disabled for a Listen Together
 *    guest exactly as today. A shortcut on top of the buttons, never a replacement for them.
 *  · **Play/pause.** The same four branches as the full transport: guest → mute, casting → the remote
 *    device, ENDED → restart, otherwise `togglePlayPause`.
 *  · **Progress.** A 2 dp teal rule along the bottom edge of the pill, read inside a draw lambda, so a
 *    position tick repaints without recomposing anything.
 *  · **Error.** `R.string.error_playing` still surfaces under the artist line.
 *  · **Recorte de portadas.** Honours [CropAlbumArtKey] like every classic renderer.
 */
@Composable
fun AuraMiniPlayer(
    positionState: MutableLongState,
    durationState: MutableLongState,
    modifier: Modifier = Modifier,
    shouldBindVideoSurface: Boolean = true,
    /**
     * 🔴 false mientras la píldora NO es el minirreproductor visible (dueño, 2026-09-17: *"si lo
     * toco seguido me cambia la canción porque se confunde con el gesto de cambiar canción"*).
     *
     * El `collapsedContent` de la hoja del reproductor está **precompuesto y siempre presente** — a
     * propósito, porque componerlo al terminar la expansión era un tión visible en cada gesto de
     * volver (HALLAZGO-027). Su `clickable` SÍ se apaga con la hoja expandida, y el comentario de
     * `BottomSheet` dice literalmente que es *"para que la franja invisible de arriba de la hoja
     * expandida no dibuje ni robe toques"*. **Al gesto de deslizar se le olvidó esa misma regla**:
     * seguía vivo sobre una franja con alfa 0, y deslizar ahí — o un toque que se mueve unos píxeles —
     * cambia de canción sin que nada visible lo explique.
     *
     * 🔴 Y **los botones** de la píldora (me gusta / anterior / play / siguiente / radio / inicio) siguen la misma
     * regla (dueño, 2026-10-15: *"el botón de cast sigue fallando, lo tengo que tocar varias veces y a
     * veces cambió la canción"*). La franja invisible mide 64 dp ARRIBA de la hoja expandida, que es
     * justo donde vive el botón de Cast del reproductor, y está encima en el orden de dibujo: un toque
     * en Cast caía en el «siguiente» invisible (cambia de canción) o en el escudo de la fila de
     * controles, que consume cualquier toque aunque el dedo no se haya movido (el Cast "no reaccionaba").
     * Con la hoja expandida ninguno de esos botones debe existir para el tacto.
     */
    gesturesEnabled: Boolean = true,
    /**
     * Owner 2026-12-05: «mientras hago los gestos en el mini reproductor no tiene que perder el efecto de cristal
     * líquido». false only once the pill has faded out with the opening player sheet: then it is its glass's tint.
     */
    glassLive: Boolean = true,
    /** Row 1156: the pill slides to its fold rest on its own (read in the glass's draw, never here). */
    glassMoving: () -> Boolean = { false },
    /** Row 1304: the new design's phone player flies this cover into its artwork ([AuraMiniCoverHero]); null elsewhere. */
    coverHero: AuraMiniCoverHero? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return

    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val playbackState by playerConnection.playbackState.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val isMuted by playerConnection.isMuted.collectAsState()
    val error by playerConnection.error.collectAsState()
    val canSkipNext by playerConnection.canSkipNext.collectAsState()
    val canSkipPrevious by playerConnection.canSkipPrevious.collectAsState()
    val currentSongForLike by playerConnection.currentSong.collectAsState(initial = null)
    val songLiked = currentSongForLike?.song?.liked == true
    val downloadUtil = LocalDownloadUtil.current
    val miniSongId = mediaMetadata?.id
    val miniDownload by remember(downloadUtil, miniSongId) { downloadUtil.getDownload(miniSongId ?: "") }.collectAsState(initial = null)
    val liveDownloadProgress = downloadUtil.liveProgress.collectAsState()
    val miniLivePercent by remember(liveDownloadProgress, miniSongId) {
        derivedStateOf { miniSongId?.let { liveDownloadProgress.value[it] } }
    }
    val downloadsPaused by downloadUtil.downloadsPaused.collectAsState()
    val miniOnPhone = miniSongId != null &&
        !miniSongId.isCloudMediaId() &&
        (miniSongId.isLocalMediaId() || currentSongForLike?.song?.isLocal == true)
    val miniHeartTransferring = miniSongId != null && !miniOnPhone && !downloadsPaused && (
        miniDownload?.state == Download.STATE_QUEUED ||
            miniDownload?.state == Download.STATE_DOWNLOADING
        )
    val miniHeartDownloadFill = auraLikeDownloadFill(
        transferring = miniHeartTransferring,
        livePercent = miniLivePercent,
        downloadPercent = miniDownload?.percentDownloaded,
    )
    // Row 795: «SIN CONEXIÓN» in the artist line while the player goes on with offline music only (from the service's flow).
    val offlineNotice by playerConnection.service.offlinePlaybackNotice.collectAsState()
    // Wide windows (new UI): the pill carries Spotify's «me gusta» and «salida de audio», and when it is narrow it
    // drops anterior/siguiente (still in the player and on the swipe) to leave the title room.
    val widePillMode = LocalAuraWidePlayerMode.current
    // Row 826: the transport buttons fire on lift (`firstTap`), a path with focus but no focus indication; the TV ring
    // is what shows a D-pad user which of them OK will press. A no-op off TV / car.
    val isTvOrCar = rememberIsTvOrCar()
    // Owner 2026-12-09 («la vista previa del mini reproductor cuando esté reproduciendo un vídeo… se vea estrecha»): in the new
    // design (Ajustes ▸ Apariencia) the thumbnail is 16:9 while video mode is on; music keeps its square. TV / car unchanged.
    val (newDesignOn) = rememberPreference(
        iad1tya.echo.music.constants.AuraNewDesignKey,
        iad1tya.echo.music.constants.AuraNewDesignDefault,
    )
    // Row 1023: the new design's mini is BitChord's bar — 56 dp, 16 dp in from the sides, its fixed glass, an 8 dp cover and
    // bigger glyphs. Derived here from the same two values as AuraFixedGlass.on, so the first frame is already right.
    // Previous design, TV and car: unchanged. No press scale on the frost: BitChord's MiniPlayer has none (its 1.04 is on
    // the liquid glass accessory, which `liquidGlassInteractive(pressedScale = 1.04f)` already does here).
    val fixedGlass = newDesignOn && !isTvOrCar
    // Row 1027: on a phone with the glass bar (AuraNavFold.glassBar; row 1051: always on API 31+) the mini is BitChord's
    // GlassNavBar accessory — 19 dp from the sides like the tab pill, its type in white — and folded on scroll (AuraNavFold.folded, the player sheet
    // lowers it into the bar's band) it narrows into the gap between the two circles and drops its skip buttons. Otherwise
    // BitChord's MiniPlayer. Row 1045: both are the 64 dp mini (AURA_MINI_TALL_ART). Wide windows keep row 1023's mini.
    val glassAccessory = fixedGlass && widePillMode == null && AuraNavFold.glassBar
    val foldedAccessory = glassAccessory && AuraNavFold.folded
    // Row 1045 (owner 2026-12-09: «los botones del mini reproductor no coinciden con los de BitChord y su comportamiento»):
    // BitChord's MiniPlayer and its glass accessory carry play / pause and next only, with its morph and skip conveyor, and a
    // spinner in play's place while buffering. Wide windows keep row 1023's mini.
    val bitChordTransport = fixedGlass && widePillMode == null
    val miniGutter by androidx.compose.animation.core.animateDpAsState(
        targetValue = when {
            foldedAccessory -> AuraFoldGutter + AuraFoldCircle + AuraFoldSpacing - AuraFloatingInset
            glassAccessory -> AuraBarGutter - AuraFloatingInset
            else -> AURA_MINI_EXTRA_GUTTER
        },
        // The same spring the player sheet slides to its new rest on, so the pill narrows as it lands in the band.
        animationSpec = iad1tya.echo.music.constants.NavigationBarAnimationSpec,
        label = "auraMiniGutter",
    )
    // Review 4: the skip buttons come back once the pill has widened again (the gutter back to the unfolded one), not while
    // it still narrows the three 48 dp boxes into the folded width. Row 1155: derived, so the gutter's frames do not recompose
    // the mini; only the flip of this answer does.
    val miniSkipsRoom by remember(foldedAccessory) {
        derivedStateOf { !foldedAccessory && miniGutter <= AuraBarGutter - AuraFloatingInset + 1.dp }
    }

    val castHandler = remember(playerConnection) {
        runCatching { playerConnection.service.castConnectionHandler }.getOrNull()
    }
    val castingReal by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castIsPlayingReal by castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }
    // Row 537: playing on another of the user's devices counts as «casting» for this pill, like in the full player.
    val remoteTarget by RemotePlayback.target.collectAsState()
    val remotePlaying by RemotePlayback.playing.collectAsState()
    val remoteActive = remoteTarget != null
    val isCasting = castingReal || remoteActive
    val castIsPlaying = if (remoteActive) remotePlaying else castIsPlayingReal
    val effectiveIsPlaying = if (isCasting) castIsPlaying else isPlaying

    val listenTogetherManager = iad1tya.echo.music.LocalListenTogetherManager.current
    val isListenTogetherGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false

    // ── Swipe to change track — the classic gesture, verbatim ─────────────────────────────────────
    val swipeThumbnailPref by rememberPreference(SwipeThumbnailKey, true)
    val swipeSensitivity by rememberPreference(SwipeSensitivityKey, 0.73f)
    val swipeEnabled = swipeThumbnailPref && !isListenTogetherGuest && gesturesEnabled
    val offsetX = remember { Animatable(0f) }
    var dragStartTime by remember { mutableLongStateOf(0L) }
    var totalDrag by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    // The classic logistic sensitivity curve (MiniPlayer.kt) — same constants, same feel.
    val autoSwipeThreshold = remember(swipeSensitivity) {
        (600 / (1f + exp(-(-11.44748 * swipeSensitivity + 9.04945)))).roundToInt()
    }
    // Owner 2026-12-02 («la animación cuando cambio la canción deslizando el mini reproductor se traba, no es fluido»):
    //  · the gesture handler is installed once (pointerInput(Unit)), so what it reads must be the CURRENT values;
    // Owner 2026-12-03: the pill keeps its glass while dragged and springs back to the middle, then the song changes
    // (no carousel: «no quería que hicieras ese cambio»).
    val swipeThreshold by rememberUpdatedState(autoSwipeThreshold)
    val skipPreviousNow by rememberUpdatedState(canSkipPrevious)
    val skipNextNow by rememberUpdatedState(canSkipNext)
    val previousLabel = stringResource(R.string.previous)
    val nextLabel = stringResource(R.string.next)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            // Mismo margen que la cápsula de navegación de debajo — ver [AuraFloatingInset]. En ventanas
            // anchas con el reproductor en pantalla completa comparte fila con la cápsula (Spotify): empieza a
            // su derecha. 0 en todo lo demás.
            .padding(horizontal = AuraFloatingInset)
            .padding(start = LocalAuraMiniStartInset.current)
            // Row 1023: BitChord's 56 dp bar 16 dp from the sides, centred in the same 64 dp slot (nothing above moves).
            // Row 1045: the new design's phone mini (glass bar or not) fills the whole 64 dp slot.
            .then(
                if (fixedGlass) {
                    // Wide row with the nav capsule (owner 2026-12-11): fill the same 64 dp glass — no vertical inset that
                    // left the mini shorter than the capsule beside it.
                    val vertical = when {
                        bitChordTransport -> AURA_MINI_TALL_INSET
                        widePillMode != null -> 0.dp
                        else -> AURA_MINI_BAR_INSET
                    }
                    // Row 1155: the animated gutter is read in the layout phase (a padding), so its frames on each fold
                    // re-measure the pill without recomposing the whole mini and rebuilding its glass chain.
                    Modifier.layout { measurable, constraints ->
                        val horizontalPx = miniGutter.roundToPx()
                        val verticalPx = vertical.roundToPx()
                        val placeable = measurable.measure(constraints.offset(-2 * horizontalPx, -2 * verticalPx))
                        layout(
                            constraints.constrainWidth(placeable.width + 2 * horizontalPx),
                            constraints.constrainHeight(placeable.height + 2 * verticalPx),
                        ) {
                            placeable.place(horizontalPx, verticalPx)
                        }
                    }
                } else {
                    Modifier
                },
            )
            .then(
                if (swipeEnabled) {
                    Modifier.pointerInputSwipe(
                        onStart = {
                            dragStartTime = System.currentTimeMillis()
                            totalDrag = 0f
                        },
                        onDrag = { delta ->
                            totalDrag += delta
                            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { offsetX.snapTo(offsetX.value + delta) }
                        },
                        onEnd = {
                            val elapsed = (System.currentTimeMillis() - dragStartTime).coerceAtLeast(1L)
                            val velocity = kotlin.math.abs(totalDrag) / elapsed * 1000f
                            val committed = kotlin.math.abs(offsetX.value) > swipeThreshold ||
                                velocity > swipeThreshold * 4
                            val toPrevious = offsetX.value > 0
                            if (committed) {
                                if (toPrevious) ActionLog.tap(ActionId.MINI_SWIPE_PREV) else ActionLog.tap(ActionId.MINI_SWIPE_NEXT)
                            }
                            // Row 2340: the mini gets home first, then the song changes — unless the song swiped is gone by then (it
                            // ended, or he tapped another): no skip on top of that. An earlier skip still under way does not count.
                            val swipedId = playerConnection.player.currentMediaItem?.mediaId
                            val ownSkipUnderWay = playerConnection.service.manualDjPending != null || playerConnection.service.crossfadingNow
                            val stillSwiped = {
                                ownSkipUnderWay || iad1tya.echo.music.devicesync.RemotePlayback.active ||
                                    playerConnection.player.currentMediaItem?.mediaId == swipedId
                            }
                            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                returnMiniThenChangeSong(offsetX) {
                                    if (!committed || !stillSwiped()) return@returnMiniThenChangeSong
                                    if (toPrevious) {
                                        if (skipPreviousNow) iad1tya.echo.music.devicesync.RemotePlayback.previousOrLocal { playerConnection.seekToPreviousMediaItem() }
                                    } else {
                                        if (skipNextNow) iad1tya.echo.music.devicesync.RemotePlayback.nextOrLocal { playerConnection.service.seekToNextSongManually() }
                                    }
                                }
                            }
                        },
                    )
                } else Modifier,
            )
            // Row 1045: the new design's phone mini has BitChord's two buttons only; TalkBack keeps previous and next as the
            // pill's actions (no visual change).
            .then(
                if (bitChordTransport && gesturesEnabled && !isListenTogetherGuest) {
                    Modifier.semantics {
                        customActions = buildList {
                            if (canSkipPrevious) {
                                add(
                                    CustomAccessibilityAction(previousLabel) {
                                        ActionLog.tap(ActionId.MINI_PREV)
                                        iad1tya.echo.music.devicesync.RemotePlayback.previousOrLocal { playerConnection.seekToPreviousMediaItem() }
                                        true
                                    },
                                )
                            }
                            if (canSkipNext) {
                                add(
                                    CustomAccessibilityAction(nextLabel) {
                                        ActionLog.tap(ActionId.MINI_NEXT)
                                        iad1tya.echo.music.devicesync.RemotePlayback.nextOrLocal { playerConnection.service.seekToNextSongManually() }
                                        true
                                    },
                                )
                            }
                        }
                    }
                } else Modifier,
            ),
    ) {
        // ── The pill's ground ─────────────────────────────────────────────────────────────────────
        // Bottom to top: an OPAQUE fill, then whatever "Mini reproductor" → "Estilo de fondo" says (its
        // OWN setting, not the player's — see below), then the 45 % scrim, which is drawn only when that
        // choice put artwork there. The content Row below is a sibling carrying the same offset and clip,
        // so the two move together while the finger drags. Without the OPAQUE fill the pill was
        // [AuraPalette.SurfaceFill] — 7 % white — with nothing but the NavHost behind it: "está tan
        // transparente que no se define nada". That fill is drawn under EVERY style, including the one
        // that adds nothing over it, so no choice here can bring the transparency back.
        //
        // The pill is the third surface the seven [PlayerBackgroundStyle] values own (with the player
        // sheet and the queue sheet). [auraPillRecipe] adapts the sheet's recipe to a 64 dp pill, and it
        // holds each name to what it promises: DEFAULT ("Seguir el tema") is the opaque ground above and
        // nothing else — the flat `.mi` the render draws — while "Desenfoque", mesh and glass each bring
        // their own blurred cover on top of it. The pill DID ship with a blurred cover under every style,
        // which is what made those two names the same pill 4 dp of blur apart; the cover is now something
        // you ask for. No cost is added — where a cover is drawn it is the one 128×128 decode per track
        // under `Modifier.blur` already paid for, guarded by API 31, never a backdrop sample — and DEFAULT
        // now asks for no decode at all. A live full-width blur here is exactly what the thermal contract
        // in AuraBloom.kt forbids: this pill is on screen for the whole of every song.
        //
        // ── Which KEY the pill follows, and why it is its own ─────────────────────────────────────
        // [MiniPlayerBackgroundStyleKey], the same key the classic mini reads (MiniPlayer.kt:217) with
        // the same default. It briefly followed the PLAYER's key instead, and that reasoning ("the mini
        // and the player can never disagree") cost the user a control the classic app has always had —
        // "en ajustes no se ven las mismas funciones que antes de personalización". Two surfaces, two
        // keys, exactly as classic; the ability to make them agree is a choice the user still has, by
        // picking the same value twice.
        //
        // DEFAULT is the value App.kt seeds on every fresh install, so someone who never touches this
        // control gets the pill's own opaque ground rather than inheriting the player's heavier
        // Apple-Music blur and wash. It is also the most legible of the five: the ink measures 14.8:1
        // (title) and 5.4:1 (artist) there, against 2.7:1 / 1.8:1 on a white sleeve once a cover is drawn.
        //
        // The stored value is NOT taken on trust: the 0.6.127 high-tier order wrote LIQUID_GLASS into
        // this key unrequested, so honouring it naively would restore the very look the owner rejected
        // twice. That value is undone once, by a fresh key, in App.kt (`applyMiniPlayerGlassUndoV1`) —
        // NOT here, because a renderer that silently overrides a stored preference is how the row above
        // it becomes a placebo in the first place.
        val miniStyleStored by rememberEnumPreference(
            key = MiniPlayerBackgroundStyleKey,
            defaultValue = PlayerBackgroundStyle.GLOW_ANIMATED,
        )
        // A stored Liquid Glass on the shared key must not frost the pill (owner rejected that look
        // twice). Map it to Brillo animado — the pill's default.
        val miniStyle = if (miniStyleStored == PlayerBackgroundStyle.LIQUID_GLASS) {
            PlayerBackgroundStyle.GLOW_ANIMATED
        } else {
            miniStyleStored
        }
        val ground = rememberAuraGround(
            mediaMetadata?.id,
            iad1tya.echo.music.ui.player.PlayingSongCover.of(mediaMetadata),
            styleOverride = miniStyle,
        )
        // Row 1022: with the new design's flat ground the pill's default styles fade to that flat colour (its raised step)
        // over the ground's own 1 s ease — 16 steps of this pill only, then a plain recipe. Previous design: always 1.
        val flatPillStyle =
            miniStyle == PlayerBackgroundStyle.GLOW_ANIMATED || miniStyle == PlayerBackgroundStyle.DEFAULT
        val pillFade = if (flatPillStyle) AuraPalette.ScreenBloom else 1f
        val pillFlat = pillFade <= 0f
        val pillRecipe = remember(ground.recipe, pillFlat) {
            if (pillFlat) AuraGroundRecipe() else auraPillRecipe(ground.recipe)
        }
        // The 45 % scrim exists to keep light text on artwork. Below API 31 (`Modifier.blur` is a no-op,
        // so `coverUrl` is null there) and on a local track there IS no artwork on this pill, and drawing
        // the scrim anyway would only darken the ground for nothing — which is what the shipped pill
        // already avoided by gating cover and scrim together.
        val pillHasArtwork = (pillRecipe.cover > 0f && ground.coverUrl != null) ||
            pillRecipe.wash > 0f || pillRecipe.lobes > 0f
        // SHELL GLASS (A1): the pill's own ground recipe (the USER's MiniPlayerBackgroundStyleKey)
        // stays exactly as-is underneath; the haze film is added ON TOP as the render's `.mi` frost,
        // sampling the screen content behind the pill. The user's style key keeps final authority —
        // DEFAULT's opaque pill simply reads through a light frost instead of a hard edge.
        val pillHazeState = LocalShellHazeState.current
        // SCROLL FREEZE (registry row 196, audit fix #1): same reader as the nav bar above — the
        // pill's hazeChild is REPLACED by the frozen GroundRaised.copy(0.72f) tint while any screen
        // scrolls (substitute FOR the film, never on top: hazeChild IS the surface, lesson 0b1151e),
        // so the 18dp re-blur over a re-recorded source layer — the sig-11 on One UI 8.5 — cannot
        // run. Idle → the frost returns. The infinite ground animations (spin/drift) live in
        // AuraGroundLayer behind branches the pill's own recipe CANNOT reach (auraPillRecipe pins
        // drift=false/spin=false, the HALLAZGO-059 guardian), so there is nothing here to disable;
        // with the film frozen the idle-animated ground under the pill no longer re-blurs either.
        // AUDIT P6: dead bus read removed — no consumer; it recomposed the pill per gesture.
        // Row 1051: the new design's phone mini always wears the liquid glass on API 31+, whatever the Liquid Glass switches say
        // (not with the Modo alto rendimiento: auraBarsGlass).
        val pillGlassConfig = LocalGlassEffectConfig.current.let { if (bitChordTransport) it.auraBarsGlass() else it }
        // "Cristal interactivo" (SimpMusic) en la píldora. Aquí SÍ reacciona al tacto — es una cápsula,
        // el caso para el que se diseñó el efecto — pero con el escalado suave (1.04) que el propio
        // SimpMusic usa en su minirreproductor: el 1.12 de los botones redondos abomba demasiado una
        // superficie ancha. El gesto no consume eventos, así que arrastrar la píldora para expandir o
        // cambiar de canción sigue funcionando igual.
        // Owner 2026-12-02: «Mini reproductor de cristal» off = the pill keeps its own ground, no glass.
        val pillInteractiveGlass =
            pillGlassConfig.interactive && pillGlassConfig.globalEnabled && isGlassSupported() &&
                pillGlassConfig.miniPlayerEnabled
        // Owner 2026-12-02: the pill is a capsule like the navigation capsule. ONE shape for the clip,
        // the edge and the glass (row 254: the glass places its rim by the shape it is given).
        val pillShape = AuraShapes.Pill
        // Row 1560: under the new design's liquid glass the pill has no opaque ground, like the bar under it: the
        // glass and its tint are the whole pill (the owner's captures showed the flat GroundRaised instead of glass).
        val pillGlassOnly = fixedGlass && pillInteractiveGlass
        if (!pillGlassOnly) Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .clip(pillShape),
        ) {
            AuraGroundLayer(
                ground = ground,
                intensity = pillFade,
                recipe = pillRecipe,
                base = AuraPalette.GroundRaised,
                // The pill's ink is full-alpha OnGround under its own scrim, not the sheet's 48–55 %
                // steps, so it keeps the full-strength cover it has always drawn instead of the sheet's
                // 10 % flat ceiling.
                coverCeiling = 1f,
                scrim = if (pillHasArtwork) 0.45f * pillFade else 0f,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            // Row 1027: BitChord's gap after the cover — 10 dp in its MiniPlayer, 8 folded (row 1045: the glass mini as the MiniPlayer).
            horizontalArrangement = Arrangement.spacedBy(
                when {
                    foldedAccessory -> 8.dp
                    fixedGlass -> 10.dp
                    else -> 11.dp
                },
            ),
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .clip(pillShape)
                // SHELL GLASS (A1): the render's `.mi` film — with a live haze source the content Row's
                // surface becomes the hazeChild film (GroundRaised-tinted frost sampling the screen
                // behind); without one it keeps the exact SurfaceFill it shipped with. The pill's GROUND
                // (the user's MiniPlayerBackgroundStyleKey recipe below) is untouched underneath.
                // SCROLL FREEZE (row 196): mid-gesture the film is REPLACED by the frozen tint, not
                // painted over — the swap is exclusive, the ground recipe underneath is unchanged.
                .then(
                    if (!glassLive && (pillInteractiveGlass || (pillHazeState != null && pillGlassConfig.miniPlayerEnabled))) {
                        // The pill has faded out with the opening player sheet: the glass's own tint, not a
                        // glass re-blurring the screen on every frame for a pill nobody sees.
                        Modifier.background(shellGlassTint)
                    } else if (pillInteractiveGlass) {
                        Modifier.liquidGlassInteractive(
                            config = pillGlassConfig,
                            shape = pillShape,
                            pressedScale = 1.04f,
                            backgroundLuminance = rememberShellBackdropLuminance(),
                            minScrim = if (pillGlassOnly) pillGlassConfig.surfaceOpacity else 0.12f, // row 1560
                            // Its `pointerInput` is a hit-test target, so it lives only while the pill shows: the
                            // invisible strip of the expanded sheet takes the tint branch above (row 372). Through
                            // the sheet drag it keeps the press under the finger instead of dropping it in one frame.
                            interactive = glassLive,
                            // Row 1156: no lens re-refracting and no shadow re-drawing on each frame of the fold slide.
                            moving = glassMoving,
                        )
                    } else if (fixedGlass && pillHazeState != null && pillGlassConfig.miniPlayerEnabled) {
                        // Row 1023: BitChord's mini frost — the thin material on its fixed tint, sampled at reduced scale.
                        Modifier.auraFixedHaze(pillHazeState, auraFixedHazeStyle(thin = true))
                    } else if (pillHazeState != null && pillGlassConfig.miniPlayerEnabled) {
                        // ALWAYS-SAMPLING chrome (owner 2026-08-31) — same contract as the nav
                        // bar: live glass through scrolls. No source → SurfaceFill, byte-identical.
                        Modifier.shellGlass(pillHazeState)
                    } else if (fixedGlass) {
                        // Row 1023: no glass in the new design («Mini reproductor de cristal» or Liquid Glass off): the
                        // same fixed container as the bar below it, not the cover-following SurfaceFill.
                        Modifier.background(AuraFixedGlass.Container)
                    } else {
                        Modifier.background(AuraPalette.SurfaceFill)
                    },
                )
                // The interactive glass draws its own light rim: a second hairline on it is a double edge.
                .then(
                    when {
                        pillInteractiveGlass -> Modifier
                        // Row 1023: BitChord's 0.5 dp white 10 % hairline.
                        fixedGlass -> Modifier.border(AuraFixedGlass.EdgeWidth, AuraFixedGlass.EdgeColor, pillShape)
                        else -> Modifier.border(1.dp, AuraPalette.SurfaceLine, pillShape)
                    },
                )
                // The render's `.mi` has no timeline; the classic mini does, and losing "how far in am
                // I" is a real loss. Drawn as a hairline along the bottom edge, inside the draw phase:
                // reading the position here repaints, it does not recompose.
                // Owner 2026-10-09 ("la barra de tiempo… con las combinaciones de colores de la portada"):
                // the hairline is the cover's colours ([AuraPalette.ProgressSpectrum]) laid across the whole
                // pill and revealed by the progress. STILL on purpose — the pill is on screen all the time,
                // so it gets no animation clock; the brush is built once per (size, palette) in the cache
                // block, never per position tick.
                .drawWithCache {
                    val strokeHeight = 2.dp.toPx()
                    // The capsule's round ends would clip the start and the end of the line: it runs
                    // between the two end centres, where the bottom edge is straight.
                    val lineStart = size.height / 2f
                    val lineWidth = (size.width - size.height).coerceAtLeast(0f)
                    val hairline = androidx.compose.ui.graphics.Brush.horizontalGradient(
                        colors = AuraPalette.ProgressSpectrum,
                        startX = lineStart,
                        endX = lineStart + lineWidth,
                    )
                    onDrawWithContent {
                        drawContent()
                        val duration = durationState.longValue
                        if (duration > 0) {
                            val progress = (positionState.longValue.toFloat() / duration).coerceIn(0f, 1f)
                            drawRect(
                                brush = hairline,
                                topLeft = androidx.compose.ui.geometry.Offset(lineStart, size.height - strokeHeight),
                                size = androidx.compose.ui.geometry.Size(lineWidth * progress, strokeHeight),
                            )
                        }
                    }
                }
                // Render `.mi`: `padding: 7px 10px 7px 7px`. The trailing 10 is dropped to 2 because
                // the transport group that follows is made of 48 dp touch boxes drawing 22–25 dp
                // glyphs — the box itself already contributes ~12 dp of optical inset on that side, so
                // keeping the full 10 would both double-inset the glyph AND steal 8 dp from the title.
                // Row 1023: BitChord's 12 dp ends and 8 dp top and bottom around the 40 dp cover of its 56 dp bar.
                // Row 1027: the ends are BitChord's glyph centres with Aura's 48 dp touch boxes — the last glyph 32 dp from the
                // end (24 folded). Row 1045: the glass mini as the MiniPlayer, 12 dp before its cover and 8 dp above and below
                // (the 48 dp cover of the 64 dp mini).
                .then(
                    if (fixedGlass) {
                        Modifier.padding(
                            start = 12.dp,
                            end = if (foldedAccessory) 0.dp else 8.dp,
                            top = 8.dp,
                            bottom = 8.dp,
                        )
                    } else Modifier.padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
                ),
        ) {
            val videoMode by playerConnection.videoMode.collectAsState()
            val videoUrl by playerConnection.videoUrl.collectAsState()
            // Owner 2026-12-02: a cover corner that follows the capsule (6 dp at the default), still
            // scaled by «Radio de esquina» and capped like the row covers so it never turns into a circle.
            val coverScale = AuraPalette.coverCorners.scale
            // Row 1023: BitChord's mini cover carries the 8 dp every thumbnail does.
            val coverShape = remember(coverScale, fixedGlass) {
                val corner = if (fixedGlass) AURA_MINI_FIXED_COVER_CORNER else AuraMiniCoverCorner
                androidx.compose.foundation.shape.RoundedCornerShape((corner * coverScale).coerceAtMost(16.dp))
            }
            // Same 40 dp height either way: 16:9 is 40 × 16/9 ≈ 71 dp wide; the title column takes what is left and ellipsizes.
            val wideVideoThumb = newDesignOn && !isTvOrCar && videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface
            val miniVideoFrameShown = rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)
            // Row 1045: the new design's phone mini draws a 48 dp cover (16:9 at that height for a video); wide windows, 40 dp.
            AuraArtwork(
                modifier = coverHero?.miniCover(coverShape) ?: Modifier,
                size = if (bitChordTransport) {
                    if (wideVideoThumb) AURA_MINI_TALL_ART * AURA_MINI_VIDEO_THUMB_RATIO else AURA_MINI_TALL_ART
                } else if (wideVideoThumb) AURA_MINI_VIDEO_THUMB_WIDTH else 40.dp,
                shape = coverShape,
                placeholderSeed = mediaMetadata?.id,
                ratio = if (wideVideoThumb) AURA_MINI_VIDEO_THUMB_RATIO else 1f,
            ) {
                if (videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface) {
                    PlayerVideoSurface(
                        playerConnection = playerConnection,
                        modifier = Modifier.fillMaxSize().clip(coverShape),
                        fillCrop = wideVideoThumb,
                        videoUrl = videoUrl,
                    )
                }
                if (!(videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface) || !miniVideoFrameShown) {
                    AuraStableCoverImage(
                        url = iad1tya.echo.music.ui.player.PlayingSongCover.of(mediaMetadata),
                        contentScale = ContentScale.Crop,
                        decodeTo = 128,
                        seed = mediaMetadata?.id,
                        modifier = Modifier.fillMaxSize(),
                        fallbackUrl = youtubeCoverOrFallback(mediaMetadata?.id, null),
                        brandWhenMissing = mediaMetadata != null,
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.weight(1f),
            ) {
                // Row 348 (C2 audit, UI_INVENTORY §2.12): the classic mini player marks explicit songs; the
                // Aura pill did not. Same boxed «E» the Aura song rows use, at the start of the title (978).
                val explicit = mediaMetadata?.explicit == true
                AuraBadgedTitle(
                    text = mediaMetadata?.title.orEmpty(),
                    badge = if (explicit) ({ AuraExplicitBadge() }) else null,
                    // Row 1027: the glass accessory's type in white. Row 1045: BitChord's MiniPlayer title on every phone mini of
                    // the new design, glass bar or not.
                    style = if (bitChordTransport) {
                        // Row 1045: BitChord's MiniPlayer title, its titleMedium (16 sp, the font's own line height).
                        AuraType.MiniTitle.copy(fontSize = 16.sp, lineHeight = TextUnit.Unspecified)
                    } else {
                        AuraType.MiniTitle
                    },
                    color = if (glassAccessory) AuraFixedGlass.Content else AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                val artists = mediaMetadata?.artists
                    ?.filter { it.name.isNotBlank() }
                    ?.joinToString { it.name }
                    .orEmpty()
                // Row 795: only while THIS device plays; casting or controlling another device (row 537), it says nothing.
                val offlineBadge = offlineNotice.visible && !isCasting
                if (artists.isNotBlank() || explicit || offlineBadge) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        AuraMiniOfflineBadge(visible = offlineBadge)
                        if (artists.isNotBlank()) {
                            Text(
                                text = artists,
                                style = if (bitChordTransport) {
                                    // Row 1045: BitChord's MiniPlayer artist line, its bodyMedium (14 sp).
                                    AuraType.MiniArtist.copy(fontSize = 14.sp, lineHeight = TextUnit.Unspecified)
                                } else AuraType.MiniArtist,
                                color = if (glassAccessory) AuraFixedGlass.Content.copy(alpha = 0.7f) else AuraPalette.OnGroundMuted,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = error != null, enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        text = stringResource(R.string.error_playing),
                        style = AuraType.MiniArtist,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }

            if (isCasting) {
                AuraIconGlyph(
                    icon = AuraIcons.Cast,
                    contentDescription = null,
                    size = 18.dp,
                    tint = AuraPalette.Teal,
                )
            }

            // Row 1045: BitChord's play / pause morph and next-button conveyor, only while the pill shows (draw phase, during the
            // animation only); and its spinner in play's place while this device buffers, the pill on screen.
            val miniBuffering = bitChordTransport && gesturesEnabled && !isCasting && !isListenTogetherGuest &&
                playbackState == Player.STATE_BUFFERING
            val playPauseMotion = rememberAuraPlayPauseMotion(
                isPlaying = effectiveIsPlaying,
                active = bitChordTransport && gesturesEnabled && !miniBuffering && !isListenTogetherGuest,
            )
            val nextMotion = rememberAuraSkipMotion(active = bitChordTransport && gesturesEnabled)
            // Row 1023: BitChord's 32 dp play glyph (its 40 dp slot is inside the 48 dp touch box). Row 1045: the same 32 dp on
            // the glass bar's mini, folded too (the 64 dp mini).
            val playGlyphSize = when {
                fixedGlass -> 32.dp
                else -> 25.dp
            }
            // Row 1045: BitChord's MiniPlayer spinner (22 dp, 2 dp stroke) in play's place while buffering, on every phone mini of
            // the new design. The button stays under it (its glyph hidden), so a tap still plays / pauses and TalkBack says
            // «Cargando» with the action. The morph and the conveyor draw over a box around their button (its glyph and TV ring
            // inside), so each button keeps the plain TV focus ring modifier of every first-tap button (OddTapsGuardTest).
            val loadingLabel = stringResource(R.string.mini_loading)
            val playMorph = if (bitChordTransport && !isListenTogetherGuest) {
                Modifier.auraPlayPauseMorph(playPauseMotion, Icons.Rounded.PlayArrow, Icons.Rounded.Pause, AuraPalette.OnGround, playGlyphSize)
            } else Modifier
            val nextEnabled = canSkipNext && !isListenTogetherGuest
            // Dimmed like the button's own icon when next turns unavailable mid-run (35 %).
            val nextConveyor = if (bitChordTransport) {
                Modifier.auraSkipConveyor(
                    nextMotion,
                    AuraBitChordBarIcons.SkipNext,
                    if (nextEnabled) AuraPalette.OnGround else AuraPalette.OnGround.copy(alpha = AuraPalette.OnGround.alpha * 0.35f),
                    26.dp,
                )
            } else Modifier

            // The transport group. Zero spacing between the three: each [AuraIconButton] already
            // reserves AuraSpacing.MinTouchTarget (48 dp), so the fingers never overlap and the pill
            // stays as compact as the render's row while carrying all three controls.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
                // Sin escudo cuando la píldora es la franja invisible de la hoja expandida: el escudo
                // consume TODO toque que cae encima, también el del Cast que hay debajo.
                modifier = if (gesturesEnabled) Modifier.shieldTapsFromAncestorDrags() else Modifier,
            ) {
                if (widePillMode != null) {
                    AuraMiniOutputButton(interactive = gesturesEnabled)
                    AuraLikeHeartButton(
                        liked = songLiked,
                        downloadFill = miniHeartDownloadFill,
                        downloaded = miniDownload?.state == Download.STATE_COMPLETED,
                        songId = miniSongId,
                        contentDescription = stringResource(R.string.action_like),
                        onClick = { ActionLog.tap(ActionId.MINI_LIKE); playerConnection.toggleLike() },
                        interactive = gesturesEnabled,
                        firstTap = true,
                        size = 22.dp,
                        fillTint = AuraPalette.Teal,
                        emptyTint = AuraPalette.OnGround,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }
                // Row 1027: folded, BitChord's accessory drops the skip buttons (the swipe still skips); unfolding, they
                // return once there is room (miniSkipsRoom). Row 1045: BitChord's bar has no previous button (a swipe to the right
                // and the full player go back); the previous design, TV, car and wide windows keep it.
                if (widePillMode?.miniCompact != true && miniSkipsRoom && !bitChordTransport) {
                    AuraIconButton(
                        // Row 1027: BitChord's rounded skip glyphs in the new design.
                        icon = if (fixedGlass) AuraBitChordBarIcons.SkipPrevious else AuraIcons.SkipPrevious,
                        contentDescription = stringResource(R.string.previous),
                        onClick = {
                            ActionLog.tap(ActionId.MINI_PREV)
                            iad1tya.echo.music.devicesync.RemotePlayback.previousOrLocal { playerConnection.seekToPreviousMediaItem() }
                        },
                        enabled = canSkipPrevious && !isListenTogetherGuest,
                        interactive = gesturesEnabled,
                        firstTap = true,
                        size = if (fixedGlass) 25.dp else 22.dp,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                }

                Box(modifier = playMorph, contentAlignment = Alignment.Center) {
                AuraIconButton(
                    // A Listen Together GUEST cannot pause the room — the classic mini turns this
                    // button into the local mute, so the new one does exactly the same rather than
                    // showing a play/pause that would do nothing.
                    icon = when {
                        isListenTogetherGuest -> AuraIcons.Volume
                        // Row 1027: BitChord's Material Rounded play / pause in the new design.
                        effectiveIsPlaying -> if (fixedGlass) Icons.Rounded.Pause else AuraIcons.Pause
                        else -> if (fixedGlass) Icons.Rounded.PlayArrow else AuraIcons.Play
                    },
                    contentDescription = when {
                        isListenTogetherGuest ->
                            if (isMuted) stringResource(R.string.unmute) else stringResource(R.string.mute)
                        effectiveIsPlaying -> stringResource(R.string.pause)
                        else -> stringResource(R.string.play)
                    }.let { if (miniBuffering) "$loadingLabel, $it" else it },
                    onClick = {
                        ActionLog.tap(ActionId.MINI_PLAY)
                        when {
                            isListenTogetherGuest -> playerConnection.toggleMute()
                            isCasting -> if (remoteActive) RemotePlayback.toggle() else if (castIsPlaying) castHandler?.pause() else castHandler?.play()
                            playbackState == Player.STATE_ENDED -> {
                                playerConnection.player.seekTo(0, 0)
                                playerConnection.player.playWhenReady = true
                            }
                            else -> playerConnection.togglePlayPause()
                        }
                    },
                    interactive = gesturesEnabled,
                    // Registry row 473: a plain clickable under the row's shield is cancelled by any MOVE event.
                    firstTap = true,
                    size = playGlyphSize,
                    tint = when {
                        miniBuffering -> Color.Transparent
                        isListenTogetherGuest && isMuted -> AuraPalette.OnGroundDisabled
                        else -> AuraPalette.OnGround
                    },
                    modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                )
                if (miniBuffering) {
                    // No pointer input: the tap falls through to the button underneath.
                    CircularProgressIndicator(
                        color = AuraPalette.OnGround,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(22.dp),
                    )
                }
                }

                if (widePillMode?.miniCompact != true && miniSkipsRoom) {
                    Box(nextConveyor) {
                    AuraIconButton(
                        icon = if (fixedGlass) AuraBitChordBarIcons.SkipNext else AuraIcons.SkipNext,
                        contentDescription = stringResource(R.string.next),
                        onClick = {
                            ActionLog.tap(ActionId.MINI_NEXT)
                            if (bitChordTransport) nextMotion.onTap()
                            iad1tya.echo.music.devicesync.RemotePlayback.nextOrLocal { playerConnection.service.seekToNextSongManually() }
                        },
                        enabled = nextEnabled,
                        interactive = gesturesEnabled,
                        firstTap = true,
                        // Row 1045: 26 dp on the 64 dp mini; wide windows keep 25 dp.
                        size = if (bitChordTransport) 26.dp else if (fixedGlass) 25.dp else 22.dp,
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape),
                    )
                    }
                }

                // Owner 2026-12-11: live radio stays reachable from Radio / navigation — not on the mini pill.

                // 🔴 INICIO, al final de los controles y solo donde la barra de abajo no está (punto 1
                // del dueño, 2026-09-17). Ver [LocalAuraHomeShortcut] para por qué llega por un local.
                //
                // `AnimatedVisibility` con `expandHorizontally` es lo que da el *"que el contenido se
                // auto compacte de manera animada"*: la columna del título lleva `weight(1f)`, así que
                // cuando esta celda crece desde 0 el texto cede el ancho **animado** por el propio
                // sistema de layout, sin un segundo animador que pueda desincronizarse del primero. Y
                // al desaparecer el ancho vuelve solo: *"el mini reproductor vuelve a la normalidad"*.
                val homeShortcut = LocalAuraHomeShortcut.current
                AnimatedVisibility(
                    visible = homeShortcut != null,
                    enter = expandHorizontally() + fadeIn(),
                    exit = shrinkHorizontally() + fadeOut(),
                ) {
                    AuraIconButton(
                        icon = AuraIcons.Home,
                        contentDescription = stringResource(R.string.home),
                        // 🔴 SÍ O SÍ (dueño, 2026-09-17). Ver [unstealableClick]: este botón no se
                        // fía del `clickable` de dentro, se queda el gesto en la pasada INICIAL.
                        // Invisible strip of the expanded sheet: no gesture grabbing at all (it would
                        // swallow the Cast tap that lands on top of this corner).
                        modifier = Modifier.tvFocusable(isTvOrCar, CircleShape).then(if (gesturesEnabled) {
                            Modifier.unstealableClick { ActionLog.tap(ActionId.MINI_HOME); homeShortcut?.invoke() }
                        } else {
                            Modifier
                        }),
                        interactive = gesturesEnabled,
                        // El valor se captura ARRIBA y no se lee aquí: `CompositionLocal.current` solo
                        // existe en contexto composable, y este `onClick` es una lambda normal. Y
                        // `?.invoke()` en vez de `!!` porque dentro de `AnimatedVisibility` el contenido
                        // sobrevive a la salida mientras se anima, y ahí ya puede ser null.
                        onClick = { ActionLog.tap(ActionId.MINI_HOME); homeShortcut?.invoke() },
                        size = 20.dp,
                        tint = AuraPalette.OnGround.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

/**
 * 🔴 UN TOQUE QUE NO SE LO PUEDE ROBAR NADIE (dueño, 2026-09-17: *"sin importar dónde esté, el botón
 * de inicio del mini reproductor tiene que mandarlo a la pantalla de inicio sí o sí"*).
 *
 * [shieldTapsFromAncestorDrags] ya impide que los dos arrastres ancestros reclamen el gesto, y con eso
 * debería bastar. Esto es el cinturón encima de los tirantes, porque él pidió "sí o sí" y porque el
 * escudo depende de un detalle del reparto de eventos (la pasada Main va de dentro hacia fuera) que yo
 * no puedo verificar aquí sin un dispositivo.
 *
 * Aquí el botón se queda el gesto en la pasada **INICIAL**, que va de fuera hacia dentro y llega antes
 * que cualquier detector: consume desde el primer evento, así que ni el arrastre de la hoja, ni el de
 * cambiar canción, ni el `clickable` de la píldora pueden verlo siquiera. Y dispara al **levantar el
 * dedo dentro del botón**, sin exigir que no se haya movido — que es justo lo que hacía fallar al
 * `clickable` normal cuando el dedo rodaba unos píxeles.
 *
 * El `clickable` de dentro de [AuraIconButton] se queda: ya no recibe el toque (llega consumido), pero
 * sigue siendo el que aporta la semántica de accesibilidad, y TalkBack invoca esa acción, no el gesto.
 * Los dos caminos llaman a lo mismo, y `goHomeAlways` no hace nada si ya estamos en Inicio, así que un
 * doble disparo sería inofensivo.
 */
internal fun Modifier.unstealableClick(onClick: () -> Unit): Modifier = composed {
    // Keyed on Unit, NOT on the lambda: a recomposition (the cast state, the pill's progress) hands over a fresh
    // lambda, and re-keying would restart the detector in the middle of a press and drop the tap.
    val latest by androidx.compose.runtime.rememberUpdatedState(onClick)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down.consume()
            var released: PointerInputChange? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    released = change
                    break
                }
            }
            val up = released ?: return@awaitEachGesture
            // Levantar fuera del botón es cancelar, como en cualquier botón del sistema.
            val inside = up.position.x >= 0f && up.position.y >= 0f &&
                up.position.x <= size.width && up.position.y <= size.height
            if (inside) latest()
        }
    }
}

/** What a finger that went down on a first-tap button of a sideways-scrolling row is doing. */
internal enum class RowTapIntent { UNDECIDED, TAP, SCROLL }

/**
 * Row 1995: past the touch slop, a mostly horizontal move belongs to the row (only while the row has something to scroll);
 * any other move stays the button's, so the player sheet's vertical drag still cannot steal the tap.
 */
internal fun rowTapIntent(dx: Float, dy: Float, touchSlop: Float, rowScrolls: Boolean): RowTapIntent {
    val x = kotlin.math.abs(dx)
    val y = kotlin.math.abs(dy)
    return when {
        x < touchSlop && y < touchSlop -> RowTapIntent.UNDECIDED
        rowScrolls && x >= y -> RowTapIntent.SCROLL
        else -> RowTapIntent.TAP
    }
}

/**
 * [unstealableClick] for a button inside a row that scrolls sideways ([rowScroll]). The plain one consumes from the first
 * event, so a row covered by its buttons could never be scrolled (row 1995). Here nothing is consumed until
 * [rowTapIntent] decides; a finger that lands on a row still moving only stops it.
 */
internal fun Modifier.unstealableClickInRow(rowScroll: ScrollState, onClick: () -> Unit): Modifier = composed {
    val latest by androidx.compose.runtime.rememberUpdatedState(onClick)
    pointerInput(rowScroll) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (rowScroll.isScrollInProgress) return@awaitEachGesture
            // A mouse does not drag-scroll the row, and its slop is under a pixel: the sheet would take a shaky click.
            val mouse = down.type == PointerType.Mouse
            if (mouse) down.consume()
            var intent = if (mouse) RowTapIntent.TAP else RowTapIntent.UNDECIDED
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                if (intent == RowTapIntent.UNDECIDED) {
                    val moved = change.position - down.position
                    intent = rowTapIntent(moved.x, moved.y, viewConfiguration.touchSlop, rowScroll.maxValue > 0)
                }
                if (intent == RowTapIntent.SCROLL) return@awaitEachGesture
                if (intent == RowTapIntent.TAP || !change.pressed) event.changes.forEach { it.consume() }
                if (!change.pressed) {
                    val up = change.position
                    if (up.x >= 0f && up.y >= 0f && up.x <= size.width && up.y <= size.height) latest()
                    return@awaitEachGesture
                }
            }
        }
    }
}

/**
 * 🔴 EL ESCUDO DE LOS BOTONES DE LA PÍLDORA (dueño, 2026-09-17: *"el botón home que sale en algunas
 * pantallas, en el reproductor mini a veces no funciona"*).
 *
 * Sobre esos cuatro botones hay **dos detectores de arrastre**, y los dos son ANCESTROS suyos:
 *  1. el arrastre vertical de la hoja del reproductor (`BottomSheet`, sobre un `fillMaxSize()` que
 *     cubre también la franja colapsada — de ahí `dragCollapsedContent`), y
 *  2. el deslizar horizontal de cambiar canción, sobre la raíz de esta píldora.
 *
 * Y así es como le roban el clic, que es EXACTAMENTE lo mismo que le pasaba al botón de cast:
 * `Modifier.clickable` no cancela por moverse — mantiene la pulsación y dispara al levantar — pero
 * sí cancela si **alguien consume** el evento. Los dos detectores arrancan con
 * `awaitFirstDown(requireUnconsumed = false)`, o sea que el `consume()` del propio botón no les
 * estorba, y en cuanto el dedo recorre el touch slop (unos 8 dp: lo normal con un pulgar sobre un
 * glifo de 20 dp) uno de ellos reclama el gesto, consume el movimiento y el `clickable` se cancela.
 * El clic **nunca llega**: "a veces no funciona".
 *
 * El arreglo usa el orden de reparto de Compose en la pasada Main, que va de dentro hacia fuera:
 * este modificador está en la fila de controles, así que los botones (más adentro) ya han visto el
 * evento cuando esta fila lo consume, y los dos detectores (más afuera) lo ven ya consumido — su
 * `awaitPointerSlopOrCancellation` devuelve null y el arrastre no arranca. Resultado: el botón
 * dispara aunque el dedo se mueva, la píldora no da el tirón y tampoco cambia de canción sola.
 *
 * Lo que NO se pierde: la píldora se sigue arrastrando hacia arriba para abrir el reproductor y se
 * sigue deslizando para cambiar canción — desde la portada y desde el título, que es casi toda su
 * superficie. Solo la fila de botones deja de ser zona de arrastre, y ahí el arrastre nunca fue una
 * función: era el fallo.
 */
internal fun Modifier.shieldTapsFromAncestorDrags(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        // `requireUnconsumed = false`: el `clickable` del botón consume el down antes de llegar aquí
        // (está más adentro), y si lo exigiéramos limpio el escudo no se armaría nunca.
        awaitFirstDown(requireUnconsumed = false)
        var event: PointerEvent
        do {
            event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/** The classic mini's horizontal drag, extracted so the modifier chain above stays readable. */
private fun Modifier.pointerInputSwipe(
    onStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
): Modifier = this.pointerInput(Unit) {
    detectHorizontalDragGestures(
        onDragStart = { onStart() },
        onDragEnd = { onEnd() },
        onDragCancel = { onEnd() },
        onHorizontalDrag = { _, dragAmount -> onDrag(dragAmount) },
    )
}

/** Registry row 823: one log code per bottom-bar tab (row 895: the TV rail logs the same codes). */
internal fun auraNavTap(screen: Screens) {
    when (screen) {
        Screens.Home -> ActionLog.tap(ActionId.NAV_HOME)
        Screens.Novedades -> ActionLog.tap(ActionId.NAV_NOVEDADES)
        Screens.Radio -> ActionLog.tap(ActionId.NAV_RADIO)
        Screens.Library -> ActionLog.tap(ActionId.NAV_LIBRARY)
        Screens.Search -> ActionLog.tap(ActionId.NAV_SEARCH)
        Screens.ListenTogether -> ActionLog.tap(ActionId.NAV_TOGETHER)
    }
}

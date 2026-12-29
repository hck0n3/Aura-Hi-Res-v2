package iad1tya.echo.music.ui.tv

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.GuestModeConfirmDialog
import iad1tya.echo.music.ui.newui.AuraDialBlue
import iad1tya.echo.music.ui.newui.AuraDialCyan
import iad1tya.echo.music.ui.newui.AuraDialGreen
import iad1tya.echo.music.ui.newui.AuraDialGrey
import iad1tya.echo.music.ui.newui.AuraDialIndigo
import iad1tya.echo.music.ui.newui.AuraDialOrange
import iad1tya.echo.music.ui.newui.AuraDialRed
import iad1tya.echo.music.ui.newui.AuraDialTeal
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraNoticesSection
import iad1tya.echo.music.ui.newui.AuraSettingsDialSquare
import iad1tya.echo.music.ui.newui.AuraShareApp
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.AuraNotice
import iad1tya.echo.music.utils.YtmSyncWorker

/** One button of [TvAccountMenu]. [checked]: a switch; [value]: a word on the right. */
@Immutable
private class TvAccountCell(
    @DrawableRes val icon: Int,
    val fill: Color,
    val title: String,
    val note: String? = null,
    val checked: Boolean? = null,
    val value: String? = null,
    val onClick: () -> Unit,
)

/**
 * The account menu on the TV (owner 2026-12-29: «sale transparente agarrando toda la pantalla, eso no me gusta»; his pick «2.
 * Ventana en el centro»): a solid window of the TV menus ([TvMenuPanel]) with large buttons in two columns, instead of the
 * phone's glass sheet across the screen. Every row, code and destination of that sheet (`SettingDialoge`) is here.
 */
@Composable
internal fun TvAccountMenu(
    isLoggedIn: Boolean,
    guest: Boolean,
    accountName: String,
    accountEmail: String,
    accountImageUrl: String?,
    useLoginForBrowse: Boolean,
    onUseLoginForBrowseChange: (Boolean) -> Unit,
    ytmSync: Boolean,
    onYtmSyncChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenNotice: (AuraNotice) -> Unit,
) {
    val context = LocalContext.current
    TvMenuPanel(visible = true, onDismiss = onDismiss, centred = true, width = TvAccountMenuWidth, content = {
        // Inside the window, so the confirmation is a TV window over it.
        var askGuest by remember { mutableStateOf(false) }
        if (askGuest) GuestModeConfirmDialog(onDismiss = { askGuest = false })
        val cells = buildList {
            if (isLoggedIn) {
                add(TvAccountCell(R.drawable.explore_outlined, AuraDialBlue, "Usar la cuenta para explorar", checked = useLoginForBrowse) {
                    onUseLoginForBrowseChange(!useLoginForBrowse)
                })
                add(TvAccountCell(R.drawable.cached, AuraDialGreen, "Sincronización con tu cuenta de Google", checked = ytmSync) {
                    onYtmSyncChange(!ytmSync)
                })
                add(TvAccountCell(R.drawable.sync, AuraDialTeal, "Sincronizar biblioteca ahora", "Toda la biblioteca con tu cuenta.") {
                    ActionLog.tap(ActionId.SETDLG_SYNC_NOW)
                    YtmSyncWorker.enqueue(context, YtmSyncWorker.TYPE_ALL)
                    Toast.makeText(context, "Sincronizando toda la biblioteca… (continúa en segundo plano)", Toast.LENGTH_SHORT).show()
                    onDismiss()
                })
                add(TvAccountCell(R.drawable.history, AuraDialIndigo, "Estado y programación de la sincronización", "Elige si se sincroniza y cada cuánto") {
                    ActionLog.tap(ActionId.SETDLG_SYNC_SCHEDULE); onNavigate("settings/ytm_sync")
                })
            } else if (!guest) {
                add(TvAccountCell(R.drawable.login, AuraDialTeal, "Iniciar sesión") { ActionLog.tap(ActionId.SETDLG_LOGIN); onNavigate("login") })
            }
            add(TvAccountCell(R.drawable.volume_off, AuraDialRed, stringResource(R.string.playback_rescue_row_title), stringResource(R.string.playback_rescue_row_desc)) {
                ActionLog.tap(ActionId.SETDLG_RESCUE); onNavigate("settings/playback_rescue")
            })
            add(TvAccountCell(
                R.drawable.person,
                AuraDialIndigo,
                stringResource(if (guest) R.string.guest_mode_exit else R.string.guest_mode),
                stringResource(if (guest) R.string.guest_mode_exit_desc else R.string.guest_mode_enter_desc),
            ) { ActionLog.tap(ActionId.SETDLG_GUEST_MODE); askGuest = true })
            add(TvAccountCell(R.drawable.update, AuraDialBlue, "Actualizaciones", "Cambios de esta versión y nuevas actualizaciones") {
                ActionLog.tap(ActionId.SETDLG_UPDATES); onNavigate("settings/update")
            })
            add(TvAccountCell(R.drawable.network_node, AuraDialCyan, stringResource(R.string.device_sync_title), stringResource(R.string.device_sync_shuffle_desc)) {
                ActionLog.tap(ActionId.SETDLG_DEVICE_SYNC); onNavigate("settings/device_sync")
            })
            add(TvAccountCell(R.drawable.integration, AuraDialTeal, stringResource(R.string.aura_services_title)) {
                ActionLog.tap(ActionId.SETDLG_AURA_SERVICES); onNavigate("settings/aura_services")
            })
            add(TvAccountCell(R.drawable.settings, AuraDialGrey, stringResource(R.string.settings)) {
                ActionLog.tap(ActionId.SETDLG_SETTINGS); onNavigate("settings")
            })
            // The share window belongs to the shell, under this dialog window: the menu closes first.
            add(TvAccountCell(R.drawable.share, AuraDialOrange, "Compartir Aura Hi-Res") {
                ActionLog.tap(ActionId.SETDLG_SHARE_APP); onDismiss(); AuraShareApp.open()
            })
            add(TvAccountCell(R.drawable.info, AuraDialGrey, stringResource(R.string.about), value = BuildConfig.VERSION_NAME) {
                ActionLog.tap(ActionId.SETDLG_ABOUT); onNavigate("settings/about")
            })
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(42.dp).clip(CircleShape).background(TvColors.GroundRaised)) {
                Icon(AuraIcons.Artist, contentDescription = null, tint = TvColors.OnGround, modifier = Modifier.size(22.dp))
                if (isLoggedIn) {
                    AsyncImage(
                        model = accountImageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                TvFitText(
                    text = if (isLoggedIn) accountName.ifBlank { stringResource(R.string.account) } else "Aura Hi-Res Player",
                    style = TvType.TrackTitle,
                )
                val line = if (guest) stringResource(R.string.guest_mode) else if (isLoggedIn) accountEmail else stringResource(R.string.account)
                if (line.isNotBlank()) TvFitText(line, TvType.CardSubtitle, color = TvColors.OnGroundMuted)
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.fillMaxWidth().clip(TvMenuRowShape).verticalScroll(rememberScrollState()),
        ) {
            AuraNoticesSection(onOpen = onOpenNotice, ink = TvColors.OnGround, muted = TvColors.OnGroundMuted)
            // An odd last button takes the whole line: no empty half.
            cells.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.tvWholeInView()) {
                    pair.forEach { TvAccountButton(it, Modifier.weight(1f)) }
                }
            }
        }
    })
}

private val TvAccountMenuWidth = 720.dp

/** One button of [TvAccountMenu]: the coloured square, its whole name and its line, and a switch or a value. */
@Composable
private fun TvAccountButton(cell: TvAccountCell, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .clip(TvMenuRowShape)
            .background(if (focused) TvColors.OnGround else TvControls.Plate)
            .then(
                if (cell.checked != null) {
                    Modifier.toggleable(value = cell.checked, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = { cell.onClick() })
                } else {
                    Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = cell.onClick)
                },
            )
            .height(52.dp)
            .padding(horizontal = 12.dp),
    ) {
        AuraSettingsDialSquare(cell.icon, cell.fill)
        Column(Modifier.weight(1f)) {
            TvFitText(cell.title, TvType.CardTitle, color = ink, lines = if (cell.note == null) 2 else 1, min = 10.sp)
            if (cell.note != null) TvFitText(cell.note, TvType.CardSubtitle, color = ink.copy(alpha = 0.72f), min = 8.sp, lines = 2)
        }
        if (cell.value != null) TvFitText(cell.value, TvType.CardSubtitle, color = ink.copy(alpha = 0.72f))
        if (cell.checked != null) TvSwitch(on = cell.checked, focused = focused)
    }
}

/** A still switch: the row around it is the control. [focused]: over the row's white plate. */
@Composable
internal fun TvSwitch(on: Boolean, focused: Boolean) {
    val track = if (on) AuraDialGreen else if (focused) TvControls.SwitchOffFocused else TvControls.SwitchOff
    Box(Modifier.size(36.dp, 20.dp).clip(CircleShape).background(track)) {
        Box(Modifier.offset(x = if (on) 18.dp else 2.dp, y = 2.dp).size(16.dp).clip(CircleShape).background(Color.White))
    }
}

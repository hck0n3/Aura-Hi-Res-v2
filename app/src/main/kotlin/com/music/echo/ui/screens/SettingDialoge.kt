package iad1tya.echo.music.ui.screens

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.UseLoginForBrowse
import iad1tya.echo.music.constants.YtmAutoSyncFreqDaysKey
import iad1tya.echo.music.constants.YtmSyncKey
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_GUTTER
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraDialBlue
import iad1tya.echo.music.ui.newui.AuraDialCyan
import iad1tya.echo.music.ui.newui.AuraDialDividerInset
import iad1tya.echo.music.ui.newui.AuraDialGreen
import iad1tya.echo.music.ui.newui.AuraDialGrey
import iad1tya.echo.music.ui.newui.AuraDialIndigo
import iad1tya.echo.music.ui.newui.AuraDialOrange
import iad1tya.echo.music.ui.newui.AuraDialRed
import iad1tya.echo.music.ui.newui.AuraDialTeal
import iad1tya.echo.music.ui.newui.AuraDialogWindowEffects
import iad1tya.echo.music.ui.newui.AuraFloatingSurface
import iad1tya.echo.music.ui.newui.AuraGlassCorner
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSettingsDialLabel
import iad1tya.echo.music.ui.newui.AuraSettingsDialSquare
import iad1tya.echo.music.ui.newui.AuraSettingsQuickFlow
import iad1tya.echo.music.ui.newui.AuraSettingsQuickTile
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraSettingsSegmentShape
import iad1tya.echo.music.ui.newui.rememberAuraSearchDialPhone
import iad1tya.echo.music.utils.YtmAutoSyncWorker
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AccountSettingsViewModel
import iad1tya.echo.music.viewmodels.HomeViewModel
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Account flyout from the avatar / gear. On the dark ground it uses the same frosted
 * translucent plate as other premium dialogs ([AuraFloatingSurface] + [AuraDialogWindowEffects])
 * so the home behind shows through — owner request for launch.
 */
@Composable
fun SettingDialoge(
    onDismissRequest: () -> Unit,
    onNavigate: (String) -> Unit,
    homeViewModel: HomeViewModel,
    onOpenNotice: (iad1tya.echo.music.utils.AuraNotice) -> Unit = {},
) {
    val (innerTubeCookie, _) = rememberPreference(InnerTubeCookieKey, "")
    // Guest mode: never signed in, whatever the guest's settings hold (requests run signed out, YouTube.signedOutOnly).
    val guest = iad1tya.echo.music.utils.GuestProfile.active
    val isLoggedIn = remember(innerTubeCookie) {
        !guest && innerTubeCookie.isNotEmpty() && "SAPISID" in parseCookieString(innerTubeCookie)
    }
    var askGuestSwitch by remember { mutableStateOf(false) }
    if (askGuestSwitch) iad1tya.echo.music.ui.component.GuestModeConfirmDialog(onDismiss = { askGuestSwitch = false })
    val onGuestMode: () -> Unit = { ActionLog.tap(ActionId.SETDLG_GUEST_MODE); askGuestSwitch = true }

    val (accountEmail, _) = rememberPreference(AccountEmailKey, "")
    val accountName by homeViewModel.accountName.collectAsState()
    val accountImageUrl by homeViewModel.accountImageUrl.collectAsState()

    val (useLoginForBrowse, onUseLoginForBrowseChange) = rememberPreference(UseLoginForBrowse, false)
    val (ytmSync, onYtmSyncChange) = rememberPreference(YtmSyncKey, true)
    val accountSettingsViewModel: AccountSettingsViewModel = hiltViewModel()
    val onBrowseLoginChange: (Boolean) -> Unit = { enabled ->
        com.music.innertube.YouTube.useLoginForBrowse = enabled
        onUseLoginForBrowseChange(enabled)
        if (enabled && isLoggedIn) accountSettingsViewModel.syncAll()
    }

    if (iad1tya.echo.music.ui.utils.rememberIsTvShell()) {
        iad1tya.echo.music.ui.tv.TvAccountMenu(
            isLoggedIn = isLoggedIn,
            guest = guest,
            accountName = accountName,
            accountEmail = accountEmail,
            accountImageUrl = accountImageUrl,
            useLoginForBrowse = useLoginForBrowse,
            onUseLoginForBrowseChange = onBrowseLoginChange,
            ytmSync = ytmSync,
            onYtmSyncChange = onYtmSyncChange,
            onDismiss = onDismissRequest,
            onNavigate = onNavigate,
            onOpenNotice = onOpenNotice,
        )
        return
    }

    val skin = rememberAuraPanelSkin()
    val primaryColor = skin.ink
    val mutedColor = skin.inkMuted
    val premium = skin.darkGround

    // THE UNIFIED FLOATING STYLE (owner directive 2026-09-01: the settings/cloud menu gets the
    // quick-search construction — in-window glass sampling the player/shell behind it, instead
    // of a separate window whose blur One UI 8.5 kills). No source / no premium → the classic
    // Dialog window, byte-identical to before.
    val overlayHazeState = iad1tya.echo.music.ui.newui.LocalOverlayHazeState.current
    // Row 1112 (owner 2026-12-12, «C · Dial»): the new design's phone only (never TV, car, a wide window or the old design).
    // Row 1214 (owner 2026-12-14, «en modo plegable siento que no se parecen los menús flotantes al estilo que ya tenemos en el
    // móvil»): and an unfolded foldable or a tablet with the new design, so its account sheet is the phone's (never TV or car).
    // Every gate read first, never behind a short-circuit.
    val uprightDialPhone = rememberAuraSearchDialPhone()
    val wideWindow = iad1tya.echo.music.ui.newui.rememberAuraWideWindows()
    val newDesign = iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale() != null
    val tvOrCar = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
    val dialPhone = (uprightDialPhone || (wideWindow && newDesign && !tvOrCar)) && premium
    if (premium && overlayHazeState != null) {
        // Same shape as every other menu (owner 2026-09-14: "ese menú no sale igual que los demás"):
        // a bottom glass panel with the drag handle, like the player's "…" and Biblioteca's "+".
        iad1tya.echo.music.ui.newui.AuraInWindowDialog(
            visible = true,
            onDismiss = onDismissRequest,
            center = false,
            fullHeight = false,
        ) {
            if (dialPhone) {
                SettingDialogeDialBody(
                    isLoggedIn = isLoggedIn,
                    accountName = accountName,
                    accountEmail = accountEmail,
                    accountImageUrl = accountImageUrl,
                    useLoginForBrowse = useLoginForBrowse,
                    onUseLoginForBrowseChange = onBrowseLoginChange,
                    ytmSync = ytmSync,
                    onYtmSyncChange = onYtmSyncChange,
                    onDismissRequest = onDismissRequest,
                    onNavigate = onNavigate,
                    onOpenNotice = onOpenNotice,
                    guest = guest,
                    onGuestMode = onGuestMode,
                )
            } else BoxWithConstraints(Modifier.fillMaxWidth()) {
                val tight = maxHeight < 720.dp
                SettingDialogeBody(
                    isLoggedIn = isLoggedIn,
                    accountName = accountName,
                    accountEmail = accountEmail,
                    accountImageUrl = accountImageUrl,
                    primaryColor = primaryColor,
                    mutedColor = mutedColor,
                    useLoginForBrowse = useLoginForBrowse,
                    onUseLoginForBrowseChange = onBrowseLoginChange,
                    ytmSync = ytmSync,
                    onYtmSyncChange = onYtmSyncChange,
                    onDismissRequest = onDismissRequest,
                    onNavigate = onNavigate,
                    onOpenNotice = onOpenNotice,
                    tight = tight,
                    allowScroll = maxHeight < 560.dp,
                    panelStyle = true,
                    guest = guest,
                    onGuestMode = onGuestMode,
                )
            }
        }
        return
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tight = maxHeight < 720.dp
            val outerPad = if (tight) 12.dp else 24.dp
            val body: @Composable () -> Unit = {
                SettingDialogeBody(
                    isLoggedIn = isLoggedIn,
                    accountName = accountName,
                    accountEmail = accountEmail,
                    accountImageUrl = accountImageUrl,
                    primaryColor = primaryColor,
                    mutedColor = mutedColor,
                    useLoginForBrowse = useLoginForBrowse,
                    onUseLoginForBrowseChange = onBrowseLoginChange,
                    ytmSync = ytmSync,
                    onYtmSyncChange = onYtmSyncChange,
                    onDismissRequest = onDismissRequest,
                    onNavigate = onNavigate,
                    onOpenNotice = onOpenNotice,
                    tight = tight,
                    allowScroll = maxHeight < 560.dp,
                    guest = guest,
                    onGuestMode = onGuestMode,
                )
            }
            if (premium) {
                AuraDialogWindowEffects(enabled = true)
                AuraFloatingSurface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(outerPad)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight - outerPad * 2),
                    shape = AuraShapes.Card,
                ) { body() }
            } else {
                AuraPanel(
                    skin = skin,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(outerPad)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight - outerPad * 2),
                ) { body() }
            }
        }
    }
}

@Composable
private fun SettingDialogeBody(
    isLoggedIn: Boolean,
    accountName: String,
    accountEmail: String,
    accountImageUrl: String?,
    primaryColor: androidx.compose.ui.graphics.Color,
    mutedColor: androidx.compose.ui.graphics.Color,
    useLoginForBrowse: Boolean,
    onUseLoginForBrowseChange: (Boolean) -> Unit,
    ytmSync: Boolean,
    onYtmSyncChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenNotice: (iad1tya.echo.music.utils.AuraNotice) -> Unit,
    tight: Boolean,
    allowScroll: Boolean,
    // Bottom glass panel (like the "…" menu): no centred title + close button, the handle closes it.
    panelStyle: Boolean = false,
    guest: Boolean = false,
    onGuestMode: () -> Unit = {},
) {
    val context = LocalContext.current
    val vPad = if (tight) 8.dp else 16.dp
    val hPad = if (tight) 8.dp else 12.dp
    val gap = if (tight) 4.dp else 10.dp
    val avatar = if (tight) 36.dp else 48.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = vPad, horizontal = hPad),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        iad1tya.echo.music.ui.newui.AuraNoticesSection(
            onOpen = onOpenNotice,
            ink = primaryColor,
            muted = mutedColor,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (panelStyle && !isLoggedIn) {
            Text(
                text = "Aura Hi-Res Player",
                style = AuraType.RowTitle,
                color = primaryColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        if (guest) {
            Text(
                text = stringResource(R.string.guest_mode),
                style = AuraType.RowSubtitle,
                color = mutedColor,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        if (!panelStyle) Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) {
            Spacer(modifier = Modifier.size(24.dp))

            Text(
                text = "Aura Hi-Res Player",
                style = if (tight) AuraType.RowTitle else AuraType.SheetTitle,
                color = primaryColor,
                textAlign = TextAlign.Center,
            )

            IconButton(
                onClick = { ActionLog.tap(ActionId.SETDLG_CLOSE); onDismissRequest() },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.close),
                    contentDescription = "Cerrar",
                    tint = primaryColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }

        if (isLoggedIn) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                AsyncImage(
                    model = accountImageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(avatar)
                        .clip(CircleShape),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = accountName.ifBlank { stringResource(R.string.account) },
                        style = AuraType.RowTitle,
                        color = primaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (accountEmail.isNotBlank()) {
                        Text(
                            text = accountEmail,
                            style = AuraType.RowSubtitle,
                            color = mutedColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            var syncExpanded by rememberSaveable { mutableStateOf(false) }

            val prefItems = buildList {
                add(
                    Material3SettingsItem(
                        title = { Text("Usar la cuenta para explorar") },
                        icon = painterResource(R.drawable.add_circle),
                        trailingContent = {
                            Switch(
                                checked = useLoginForBrowse,
                                onCheckedChange = {
                                    com.music.innertube.YouTube.useLoginForBrowse = it
                                    onUseLoginForBrowseChange(it)
                                },
                                modifier = Modifier.scale(0.8f),
                            )
                        },
                        onClick = {
                            val newVal = !useLoginForBrowse
                            com.music.innertube.YouTube.useLoginForBrowse = newVal
                            onUseLoginForBrowseChange(newVal)
                        },
                    )
                )
                add(
                    Material3SettingsItem(
                        title = { Text("Sincronización con tu cuenta de Google") },
                        icon = painterResource(R.drawable.cached),
                        trailingContent = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Switch(
                                    checked = ytmSync,
                                    onCheckedChange = onYtmSyncChange,
                                    modifier = Modifier.scale(0.8f),
                                )
                                IconButton(
                                    onClick = { ActionLog.tap(ActionId.SETDLG_SYNC_EXPAND); syncExpanded = !syncExpanded },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (syncExpanded) R.drawable.expand_less else R.drawable.expand_more
                                        ),
                                        contentDescription = if (syncExpanded) "Contraer sincronización" else "Expandir sincronización",
                                        tint = mutedColor,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                        onClick = { ActionLog.tap(ActionId.SETDLG_SYNC_ROW); syncExpanded = !syncExpanded },
                    )
                )
                if (syncExpanded) {
                    add(
                        Material3SettingsItem(
                            title = { Text("Sincronizar biblioteca ahora") },
                            description = {
                                Text(
                                    "Toda la biblioteca con tu cuenta.",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            icon = painterResource(R.drawable.sync),
                            onClick = {
                                ActionLog.tap(ActionId.SETDLG_SYNC_NOW)
                                iad1tya.echo.music.utils.YtmSyncWorker.enqueue(
                                    context,
                                    iad1tya.echo.music.utils.YtmSyncWorker.TYPE_ALL,
                                )
                                Toast.makeText(
                                    context,
                                    "Sincronizando toda la biblioteca… (continúa en segundo plano)",
                                    Toast.LENGTH_SHORT,
                                ).show()
                                onDismissRequest()
                            },
                        )
                    )
                    add(
                        Material3SettingsItem(
                            // Row 858: the old «Programar sincronización» hid that this is where the per-category status lives.
                            title = { Text("Estado y programación de la sincronización") },
                            description = {
                                Text(
                                    "Elige si se sincroniza y cada cuánto",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            icon = painterResource(R.drawable.sync),
                            onClick = { ActionLog.tap(ActionId.SETDLG_SYNC_SCHEDULE); onNavigate("settings/ytm_sync") },
                        )
                    )
                }
            }

            Material3SettingsGroup(
                title = "Preferencias",
                compact = true,
                glass = true,
                items = prefItems,
            )
        } else if (!guest) {
            Material3SettingsGroup(
                title = "Cuenta",
                compact = true,
                glass = true,
                items = listOf(
                    Material3SettingsItem(
                        title = { Text("Iniciar sesión") },
                        icon = painterResource(R.drawable.login),
                        onClick = { ActionLog.tap(ActionId.SETDLG_LOGIN); onNavigate("login") },
                    ),
                ),
            )
        }

        Material3SettingsGroup(
            title = "App",
            compact = true,
            glass = true,
            items = listOf(
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.playback_rescue_row_title)) },
                    description = {
                        Text(
                            stringResource(R.string.playback_rescue_row_desc),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    icon = painterResource(R.drawable.volume_off),
                    onClick = { ActionLog.tap(ActionId.SETDLG_RESCUE); onNavigate("settings/playback_rescue") },
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(if (guest) R.string.guest_mode_exit else R.string.guest_mode)) },
                    description = {
                        Text(
                            stringResource(if (guest) R.string.guest_mode_exit_desc else R.string.guest_mode_enter_desc),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    icon = painterResource(R.drawable.person),
                    onClick = onGuestMode,
                ),
                Material3SettingsItem(
                    title = { Text("Actualizaciones") },
                    description = {
                        Text(
                            "Cambios de esta versión y nuevas actualizaciones",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    icon = painterResource(R.drawable.update),
                    onClick = { ActionLog.tap(ActionId.SETDLG_UPDATES); onNavigate("settings/update") },
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.device_sync_title)) },
                    description = {
                        Text(
                            stringResource(R.string.device_sync_shuffle_desc),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    icon = painterResource(R.drawable.sync),
                    onClick = { ActionLog.tap(ActionId.SETDLG_DEVICE_SYNC); onNavigate("settings/device_sync") },
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.aura_services_title)) },
                    icon = painterResource(R.drawable.cloud),
                    onClick = { ActionLog.tap(ActionId.SETDLG_AURA_SERVICES); onNavigate("settings/aura_services") },
                ),
                Material3SettingsItem(
                    title = { Text("Ajustes") },
                    icon = painterResource(R.drawable.settings),
                    onClick = { ActionLog.tap(ActionId.SETDLG_SETTINGS); onNavigate("settings") },
                ),
                Material3SettingsItem(
                    title = { Text("Compartir Aura Hi-Res") },
                    icon = painterResource(R.drawable.share),
                    onClick = {
                        ActionLog.tap(ActionId.SETDLG_SHARE_APP)
                        iad1tya.echo.music.ui.newui.AuraShareApp.open()
                    },
                ),
                Material3SettingsItem(
                    title = { Text("Acerca de") },
                    icon = painterResource(R.drawable.info),
                    trailingContent = {
                        Text(
                            BuildConfig.VERSION_NAME,
                            style = MaterialTheme.typography.bodyMedium,
                            color = mutedColor,
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETDLG_ABOUT); onNavigate("settings/about") },
                ),
            ),
        )
    }
}

/**
 * Row 1112 — the account sheet's «C · Dial» (owner 2026-12-12), on the new design's phone: an opaque sheet with plates.
 * The header plate (photo, name and e-mail, or «Aura Hi-Res Player · Cuenta» with «Iniciar sesión»), the two preferences
 * as tiles, the sync rows always in sight (no fold-out) and «App» as coloured rows. Every row keeps its destination, its
 * code and what it did in [SettingDialogeBody]: the toast, closing the sheet, sharing without closing it.
 */
@Composable
private fun SettingDialogeDialBody(
    isLoggedIn: Boolean,
    accountName: String,
    accountEmail: String,
    accountImageUrl: String?,
    useLoginForBrowse: Boolean,
    onUseLoginForBrowseChange: (Boolean) -> Unit,
    ytmSync: Boolean,
    onYtmSyncChange: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenNotice: (iad1tya.echo.music.utils.AuraNotice) -> Unit,
    guest: Boolean,
    onGuestMode: () -> Unit,
) {
    val context = LocalContext.current
    // The frequency the sync page stores and shows as chosen (YtmSyncScreen), worded as that page's options.
    val (autoFreq, _) = rememberPreference(YtmAutoSyncFreqDaysKey, YtmAutoSyncWorker.DEFAULT_FREQ_DAYS)
    val freqLabel = when {
        autoFreq <= 0 -> "Desactivada"
        autoFreq == 1 -> "Cada día"
        autoFreq == 7 -> "Cada semana"
        else -> "Cada $autoFreq días"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
    ) {
        SettingDialogeDialHeader(
            isLoggedIn = isLoggedIn,
            accountName = accountName,
            accountEmail = accountEmail,
            accountImageUrl = accountImageUrl,
            guest = guest,
            onClose = { ActionLog.tap(ActionId.SETDLG_CLOSE); onDismissRequest() },
            onLogin = { ActionLog.tap(ActionId.SETDLG_LOGIN); onNavigate("login") },
        )

        iad1tya.echo.music.ui.newui.AuraNoticesSection(
            onOpen = onOpenNotice,
            ink = AuraPalette.OnGround,
            muted = AuraPalette.OnGroundMuted,
            modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp),
        )

        // Owner 2026-12-17 («botón de pánico»): above everything else, a plate of its own.
        Column(Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 12.dp)) {
            SettingDialogeDialRow(
                icon = R.drawable.volume_off,
                fill = AuraDialRed,
                first = true,
                last = true,
                title = { Text(stringResource(R.string.playback_rescue_row_title)) },
                description = { Text(stringResource(R.string.playback_rescue_row_desc)) },
                onClick = { ActionLog.tap(ActionId.SETDLG_RESCUE); onNavigate("settings/playback_rescue") },
            )
        }

        if (isLoggedIn) {
            AuraSettingsDialLabel("Preferencias")
            // Side by side only while «Sincronización» keeps a line of its own at the user's font size.
            BoxWithConstraints(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                val sideBySide = (maxWidth - 8.dp) / 2 >= 140.dp * LocalDensity.current.fontScale
                AuraSettingsQuickFlow(sideBySide = sideBySide) { tileModifier ->
                    AuraSettingsQuickTile(
                        icon = R.drawable.explore_outlined,
                        label = "Usar la cuenta para explorar",
                        on = useLoginForBrowse,
                        onChange = {
                            com.music.innertube.YouTube.useLoginForBrowse = it
                            onUseLoginForBrowseChange(it)
                        },
                        modifier = tileModifier,
                    )
                    AuraSettingsQuickTile(
                        icon = R.drawable.cached,
                        label = "Sincronización con tu cuenta de Google",
                        on = ytmSync,
                        onChange = onYtmSyncChange,
                        modifier = tileModifier,
                    )
                }
            }

            // Shown whenever there is a session, as the fold-out was: only the chevron is gone.
            AuraSettingsDialLabel("Sincronización")
            Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                SettingDialogeDialRow(
                    icon = R.drawable.sync,
                    fill = AuraDialGreen,
                    first = true,
                    last = false,
                    title = { Text("Sincronizar biblioteca ahora") },
                    description = { Text("Toda la biblioteca con tu cuenta.") },
                    trailing = {
                        Text(
                            text = "Ahora",
                            style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.Bold),
                            color = AuraPalette.OnAccent,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier
                                .clip(AuraShapes.Pill)
                                .background(AuraPalette.Teal)
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    },
                    onClick = {
                        ActionLog.tap(ActionId.SETDLG_SYNC_NOW)
                        iad1tya.echo.music.utils.YtmSyncWorker.enqueue(
                            context,
                            iad1tya.echo.music.utils.YtmSyncWorker.TYPE_ALL,
                        )
                        Toast.makeText(
                            context,
                            "Sincronizando toda la biblioteca… (continúa en segundo plano)",
                            Toast.LENGTH_SHORT,
                        ).show()
                        onDismissRequest()
                    },
                )
                SettingDialogeDialRow(
                    icon = R.drawable.history,
                    fill = AuraDialIndigo,
                    first = false,
                    last = true,
                    title = { Text("Estado y programación de la sincronización") },
                    description = { Text("Elige si se sincroniza y cada cuánto") },
                    value = freqLabel,
                    onClick = { ActionLog.tap(ActionId.SETDLG_SYNC_SCHEDULE); onNavigate("settings/ytm_sync") },
                )
            }
        }

        AuraSettingsDialLabel("App")
        Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
            SettingDialogeDialRow(
                icon = R.drawable.person,
                fill = AuraDialIndigo,
                first = true,
                last = false,
                title = { Text(stringResource(if (guest) R.string.guest_mode_exit else R.string.guest_mode)) },
                description = { Text(stringResource(if (guest) R.string.guest_mode_exit_desc else R.string.guest_mode_enter_desc)) },
                onClick = onGuestMode,
            )
            SettingDialogeDialRow(
                icon = R.drawable.update,
                fill = AuraDialBlue,
                first = false,
                last = false,
                title = { Text("Actualizaciones") },
                description = { Text("Cambios de esta versión y nuevas actualizaciones") },
                onClick = { ActionLog.tap(ActionId.SETDLG_UPDATES); onNavigate("settings/update") },
            )
            SettingDialogeDialRow(
                icon = R.drawable.network_node,
                fill = AuraDialCyan,
                first = false,
                last = false,
                title = { Text(stringResource(R.string.device_sync_title)) },
                description = { Text(stringResource(R.string.device_sync_shuffle_desc)) },
                onClick = { ActionLog.tap(ActionId.SETDLG_DEVICE_SYNC); onNavigate("settings/device_sync") },
            )
            SettingDialogeDialRow(
                icon = R.drawable.integration,
                fill = AuraDialTeal,
                first = false,
                last = false,
                title = { Text(stringResource(R.string.aura_services_title)) },
                onClick = { ActionLog.tap(ActionId.SETDLG_AURA_SERVICES); onNavigate("settings/aura_services") },
            )
            SettingDialogeDialRow(
                icon = R.drawable.settings,
                fill = AuraDialGrey,
                first = false,
                last = false,
                title = { Text("Ajustes") },
                onClick = { ActionLog.tap(ActionId.SETDLG_SETTINGS); onNavigate("settings") },
            )
            SettingDialogeDialRow(
                icon = R.drawable.share,
                fill = AuraDialOrange,
                first = false,
                last = false,
                title = { Text("Compartir Aura Hi-Res") },
                onClick = {
                    ActionLog.tap(ActionId.SETDLG_SHARE_APP)
                    iad1tya.echo.music.ui.newui.AuraShareApp.open()
                },
            )
            SettingDialogeDialRow(
                icon = R.drawable.info,
                fill = AuraDialGrey,
                first = false,
                last = true,
                title = { Text("Acerca de") },
                value = BuildConfig.VERSION_NAME,
                onClick = { ActionLog.tap(ActionId.SETDLG_ABOUT); onNavigate("settings/about") },
            )
        }
    }
}

/** The header plate of [SettingDialogeDialBody]: the account (or the app's name and «Iniciar sesión») and the ✕. */
@Composable
private fun SettingDialogeDialHeader(
    isLoggedIn: Boolean,
    accountName: String,
    accountEmail: String,
    accountImageUrl: String?,
    guest: Boolean,
    onClose: () -> Unit,
    onLogin: () -> Unit,
) {
    val plate = RoundedCornerShape(AuraGlassCorner)
    val closeText = stringResource(R.string.close)
    Column(
        modifier = Modifier
            .padding(horizontal = AURA_BITCHORD_GUTTER)
            .fillMaxWidth()
            .clip(plate)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, plate)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(AuraPalette.SurfaceFill)
                    .clearAndSetSemantics {},
            ) {
                if (isLoggedIn) {
                    AsyncImage(
                        model = accountImageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.person),
                        contentDescription = null,
                        tint = AuraPalette.OnGround,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isLoggedIn) accountName.ifBlank { stringResource(R.string.account) } else "Aura Hi-Res Player",
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                val line = if (guest) stringResource(R.string.guest_mode) else if (isLoggedIn) accountEmail else stringResource(R.string.account)
                if (line.isNotBlank()) {
                    Text(
                        text = line,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
            // The glass ✕ of the mock: a 48 dp target around a 32 dp circle.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(AuraSpacing.MinTouchTarget)
                    .clip(CircleShape)
                    .clickable(onClickLabel = closeText, role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = closeText },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, CircleShape),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                        tint = AuraPalette.OnGround,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        if (!isLoggedIn && !guest) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.Teal)
                    .clickable(role = Role.Button, onClick = onLogin)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.login),
                    contentDescription = null,
                    tint = AuraPalette.OnAccent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Iniciar sesión",
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.OnAccent,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * One row of a «C · Dial» plate in the account sheet: the coloured square, the title and its description (both wrap, never
 * cut), then the value and a chevron, or [trailing] instead of the chevron. The whole row is the 48 dp touch target.
 */
@Composable
private fun SettingDialogeDialRow(
    @DrawableRes icon: Int,
    fill: Color,
    first: Boolean,
    last: Boolean,
    title: @Composable () -> Unit,
    onClick: () -> Unit,
    description: (@Composable () -> Unit)? = null,
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = AuraDialDividerInset)
            .clip(auraSettingsSegmentShape(first, last))
            .clickable(role = Role.Button, onClick = onClick)
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    ) {
        AuraSettingsDialSquare(icon, fill)
        Spacer(Modifier.width(12.dp))
        // With a large font the value goes under the title, as in Ajustes: on the right it would squeeze the title.
        val valueBelow = LocalDensity.current.fontScale >= 1.3f
        Column(Modifier.weight(1f)) {
            ProvideTextStyle(AuraType.RowTitle.copy(color = AuraPalette.OnGround)) { title() }
            if (value != null && valueBelow) {
                Text(
                    text = value,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
            if (description != null) {
                ProvideTextStyle(AuraType.RowSubtitle.copy(color = AuraPalette.OnGroundMuted)) { description() }
            }
            if (trailing != null && valueBelow) {
                Spacer(Modifier.height(6.dp))
                trailing()
            }
        }
        if (value != null && !valueBelow) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }
        if (trailing != null && !valueBelow) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = AuraIcons.ChevronRight,
                contentDescription = null,
                tint = AuraPalette.OnGroundDisabled,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

package iad1tya.echo.music.ui.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusableItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.GuestProfile

/**
 * Guest mode (owner 2026-12-16), in the app's usual dialog ([AuraAlertDialog]): on the way in it asks for the guest with memory or
 * the one without (owner 2026-12-29); on the way out, a confirmation. Either restarts the app ([GuestProfile.switchTo]).
 */
@Composable
fun GuestModeConfirmDialog(onDismiss: () -> Unit) {
    if (GuestProfile.active) LeaveGuestDialog(onDismiss) else EnterGuestDialog(onDismiss)
}

@Composable
private fun LeaveGuestDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.guest_mode_exit)) },
        text = {
            Text(stringResource(if (GuestProfile.remembers) R.string.guest_dialog_exit_body_memory else R.string.guest_dialog_exit_body))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.SETDLG_GUEST_CONFIRM)
                    onDismiss()
                    GuestProfile.switchTo(context, guest = false)
                },
            ) { Text(stringResource(R.string.guest_dialog_exit_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun EnterGuestDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val enter = { remember: Boolean ->
        onDismiss()
        GuestProfile.switchTo(context, guest = true, remember = remember)
    }
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.guest_mode)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.guest_dialog_enter_body), Modifier.padding(bottom = 6.dp))
                GuestChoice(R.drawable.history, R.string.guest_with_memory, R.string.guest_with_memory_desc) {
                    ActionLog.tap(ActionId.SETDLG_GUEST_MEMORY)
                    enter(true)
                }
                GuestChoice(R.drawable.delete_history, R.string.guest_without_memory, R.string.guest_without_memory_desc) {
                    ActionLog.tap(ActionId.SETDLG_GUEST_NO_MEMORY)
                    enter(false)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun GuestChoice(@DrawableRes icon: Int, @StringRes title: Int, @StringRes desc: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val skin = rememberAuraPanelSkin()
    Row(
        modifier = Modifier
            .tvFocusableItem(rememberIsTvOrCar(), shape)
            .fillMaxWidth()
            .clip(shape)
            .background(skin.fill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(24.dp), tint = skin.accent)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), color = skin.ink, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(desc), color = skin.inkMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

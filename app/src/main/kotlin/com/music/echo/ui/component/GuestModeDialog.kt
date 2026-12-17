package iad1tya.echo.music.ui.component

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.GuestProfile

/**
 * Guest mode (owner 2026-12-16): the confirmation before entering or leaving the guest profile, in the app's usual dialog
 * ([AuraAlertDialog]). Confirming restarts the app in the other profile ([GuestProfile.switchTo]).
 */
@Composable
fun GuestModeConfirmDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val leaving = GuestProfile.active
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (leaving) R.string.guest_mode_exit else R.string.guest_mode)) },
        text = {
            Text(stringResource(if (leaving) R.string.guest_dialog_exit_body else R.string.guest_dialog_enter_body))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.SETDLG_GUEST_CONFIRM)
                    onDismiss()
                    GuestProfile.switchTo(context, guest = !leaving)
                },
            ) { Text(stringResource(if (leaving) R.string.guest_dialog_exit_confirm else R.string.guest_dialog_enter_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

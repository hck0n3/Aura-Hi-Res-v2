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
        title = { Text(if (leaving) "Salir del modo invitado" else "Modo invitado") },
        text = {
            Text(
                if (leaving) {
                    "Vuelves a tu perfil y a tu cuenta tal como los dejaste. Todo lo del invitado (historial, me gusta, " +
                        "listas y recomendaciones) se borrará. La música se detendrá y la app se reiniciará."
                } else {
                    "Aura se abrirá como un perfil nuevo, sin tu cuenta, tu historial, tus me gusta ni tus recomendaciones. " +
                        "Nada de lo que se escuche como invitado llega a tu perfil ni a tu cuenta, y se borra al salir. " +
                        "La música se detendrá y la app se reiniciará."
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.SETDLG_GUEST_CONFIRM)
                    onDismiss()
                    GuestProfile.switchTo(context, guest = !leaving)
                },
            ) { Text(if (leaving) "Salir" else "Entrar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

package iad1tya.echo.music.legal

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Owner 2026-12-04: «Política de privacidad actualizada», once, to everyone who accepted the terms before the current
 * [PrivacyPolicyInfo.POLICY_VERSION] (a fresh install reads it with the terms: [LegalNotices.policySeenOnAcceptance]).
 * «Leer la política» opens the in-app reader (the assets copy, `settings/privacy_policy`); «Entendido» or Back closes it.
 * Any of the three records the version as seen ([onSeen]), so it never comes back for this version. TV: both buttons take
 * the remote's focus ring and «Leer la política» has the first focus.
 */
@Composable
fun PrivacyPolicyUpdateNotice(onSeen: () -> Unit, onRead: () -> Unit) {
    val isTvOrCar = rememberIsTvOrCar()
    val readFocus = remember { FocusRequester() }
    iad1tya.echo.music.ui.component.AuraAlertDialog(
        onDismissRequest = onSeen,
        title = { Text(stringResource(R.string.privacy_policy_updated_title)) },
        text = { Text(stringResource(R.string.privacy_policy_updated_body, PrivacyPolicyInfo.POLICY_VERSION)) },
        confirmButton = {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.LEGAL_POLICY_NOTICE_READ)
                    onSeen()
                    onRead()
                },
                modifier = Modifier
                    .focusRequester(readFocus)
                    .tvFocusable(isTvOrCar, scaleFocused = 1f),
            ) { Text(stringResource(R.string.privacy_policy_updated_read)) }
        },
        dismissButton = {
            TextButton(
                onClick = { ActionLog.tap(ActionId.LEGAL_POLICY_NOTICE_OK); onSeen() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            ) { Text(stringResource(R.string.privacy_policy_updated_ok)) }
        },
    )
    // TV/remote: land the first focus on «Leer la política», as the terms screen does with «Aceptar».
    LaunchedEffect(isTvOrCar) {
        if (isTvOrCar) runCatching { readFocus.requestFocus() }
    }
}

package iad1tya.echo.music.ui.screens

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.AccountProfiles
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Row 2293: whoever signs in is asked whose a library is when nothing else can tell ([AccountProfiles.libraryOf]). Nothing of what
 * is in it is shown. The back key leaves the sign-in without an answer.
 */
@Composable
fun AccountLibraryQuestion() {
    val question by AccountProfiles.question.collectAsState()
    val asked = question ?: return
    AlertDialog(
        onDismissRequest = { asked.reply(null) },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.account_library_title)) },
        text = { Text(stringResource(textOf(asked))) },
        confirmButton = {
            TextButton(onClick = { ActionLog.tap(ActionId.ACCOUNT_LIBRARY_MINE); asked.reply(true) }) {
                Text(stringResource(R.string.account_library_mine))
            }
        },
        dismissButton = {
            TextButton(onClick = { ActionLog.tap(ActionId.ACCOUNT_LIBRARY_OTHER); asked.reply(false) }) {
                Text(stringResource(R.string.account_library_other))
            }
        },
    )
}

/** The same question over the sign-in page, which has no Compose. */
internal fun accountLibraryDialog(context: Context, asked: AccountProfiles.Question): android.app.AlertDialog =
    android.app.AlertDialog.Builder(context)
        .setTitle(R.string.account_library_title)
        .setMessage(textOf(asked))
        .setPositiveButton(R.string.account_library_mine) { _, _ -> ActionLog.tap(ActionId.ACCOUNT_LIBRARY_MINE); asked.reply(true) }
        .setNegativeButton(R.string.account_library_other) { _, _ -> ActionLog.tap(ActionId.ACCOUNT_LIBRARY_OTHER); asked.reply(false) }
        .setOnCancelListener { asked.reply(null) }
        .create()
        .apply { setCanceledOnTouchOutside(false) }

private fun textOf(asked: AccountProfiles.Question) =
    if (asked.inUse) R.string.account_library_in_use else R.string.account_library_waiting

package iad1tya.echo.music.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.GuestProfile
import iad1tya.echo.music.utils.RemotePlaylistEdits
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** Signed into the account (the same SAPISID gate as the playlist menu) and not the guest profile, which never writes to it. */
@Composable
fun rememberAccountWritesAllowed(): Boolean {
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    return remember(innerTubeCookie) {
        !GuestProfile.active && "SAPISID" in parseCookieString(innerTubeCookie)
    }
}

/**
 * Owner 2026-12-16 (registry row 1440): «cada vez que borro algo de las listas, que me pregunte si también quiero borrarlo de
 * YouTube». Removing songs from his own list that is also on his account asks «Solo de Aura» / «De Aura y de tu cuenta de
 * Google» / «Cancelar»; every other list removes them without asking ([RemotePlaylistEdits.songRemoval]).
 *
 * Returns the function to call with the rows to remove (rows of ONE list). [onRemove] runs once the answer is known, with
 * whether the account copy goes too; [onCancel] when the question is cancelled. Same dialog on the phone and the TV
 * ([DefaultDialog] takes the TV window there).
 *
 * Row 1442: while the question is open the list is marked as just edited, so a sync does not rebuild it underneath; if one
 * did anyway (a long wait), [onRemove] gets the rows as they are now ([RemotePlaylistEdits.currentRows]), and [onCancel]
 * when none of them is left.
 */
@Composable
fun rememberPlaylistSongRemover(
    onRemove: (maps: List<PlaylistSongMap>, alsoOnAccount: Boolean) -> Unit,
    onCancel: () -> Unit = {},
): (List<PlaylistSongMap>) -> Unit {
    val database = LocalDatabase.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestAllowed by rememberUpdatedState(rememberAccountWritesAllowed())
    val latestOnRemove by rememberUpdatedState(onRemove)
    val latestOnCancel by rememberUpdatedState(onCancel)
    var pending by remember { mutableStateOf<List<PlaylistSongMap>?>(null) }
    // Row 1444: the list's last-edit time before the question stamped it, and that stamp («Cancelar» puts it back).
    var stamped by remember { mutableStateOf<Pair<LocalDateTime?, LocalDateTime>?>(null) }

    val answer: (List<PlaylistSongMap>, Boolean) -> Unit = { maps, alsoOnAccount ->
        // Row 1444: the app's scope, so the chosen removal still happens if the menu that asked closes meanwhile.
        context.applicationScope.launch(Dispatchers.Main) {
            val current = database.playlistSongs(maps.first().playlistId).first().map { it.map }
            val rows = RemotePlaylistEdits.currentRows(maps, current)
            if (rows.isEmpty()) latestOnCancel() else latestOnRemove(rows, alsoOnAccount)
        }
    }

    pending?.let { maps ->
        RemoveFromAccountDialog(
            onAppOnly = {
                ActionLog.tap(ActionId.PLSONG_REMOVE_APP_ONLY)
                pending = null
                answer(maps, false)
            },
            onAppAndAccount = {
                ActionLog.tap(ActionId.PLSONG_REMOVE_ALSO_ACCOUNT)
                pending = null
                answer(maps, true)
            },
            onDismiss = {
                ActionLog.tap(ActionId.PLSONG_REMOVE_CANCEL)
                pending = null
                val playlistId = maps.first().playlistId
                // Row 1444: cancelled, so the list was not edited: put back its time unless something else changed it since.
                stamped?.let { (previous, stamp) ->
                    context.applicationScope.launch(Dispatchers.IO) { database.setPlaylistLastUpdateTime(playlistId, previous, onlyIf = stamp) }
                }
                latestOnCancel()
            },
        )
    }

    return { maps ->
        val playlistId = maps.firstOrNull()?.playlistId
        if (playlistId != null) {
            scope.launch {
                val playlist = database.playlist(playlistId).first()?.playlist
                when (RemotePlaylistEdits.songRemoval(playlist, latestAllowed)) {
                    RemotePlaylistEdits.SongRemoval.ASK -> {
                        // Row 1442: a sync that lands while the question is open stands down (PlaylistSyncGuard.standDown).
                        // Row 1444: only the time, not the whole row read above.
                        stamped = playlist?.let {
                            val stamp = LocalDateTime.now()
                            withContext(Dispatchers.IO) { database.setPlaylistLastUpdateTime(it.id, stamp, onlyIf = null) }
                            it.lastUpdateTime to stamp
                        }
                        pending = maps
                    }
                    RemotePlaylistEdits.SongRemoval.ACCOUNT -> latestOnRemove(maps, true)
                    RemotePlaylistEdits.SongRemoval.APP_ONLY -> latestOnRemove(maps, false)
                }
            }
        }
    }
}

@Composable
private fun RemoveFromAccountDialog(
    onAppOnly: () -> Unit,
    onAppAndAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onDismiss,
        content = {
            Text(
                text = stringResource(R.string.remove_from_account_title),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.remove_from_account_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onAppAndAccount, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.remove_app_and_account))
            }
            TextButton(onClick = onAppOnly, modifier = Modifier.fillMaxWidth()) {
                Text(text = stringResource(R.string.remove_app_only))
            }
        },
        buttons = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(android.R.string.cancel))
            }
        },
    )
}

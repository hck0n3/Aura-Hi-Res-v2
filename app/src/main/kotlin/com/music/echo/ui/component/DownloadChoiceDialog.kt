package iad1tya.echo.music.ui.component

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.R
import iad1tya.echo.music.playback.DownloadUtil
import iad1tya.echo.music.playback.PendingDeferredDownloads
import iad1tya.echo.music.playback.removeSongDownloads
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/** Live offline-download state of a set of songs: how many are downloaded and how many are still queued/downloading. */
data class DownloadChoiceCounts(val total: Int, val completed: Int, val inProgress: Int)

private fun isDownloadInProgress(state: Int?): Boolean =
    state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING

/** Reads the live download map and the downloads deferred during live video, and counts [songIds]. */
@Composable
fun rememberDownloadChoiceCounts(songIds: List<String>): DownloadChoiceCounts {
    val downloadUtil = LocalDownloadUtil.current
    val downloads by downloadUtil.downloads.collectAsState()
    val pending by PendingDeferredDownloads.pendingIds.collectAsState()
    return remember(songIds, downloads, pending) {
        var completed = 0
        var inProgress = 0
        for (id in songIds) {
            val state = downloads[id]?.state
            when {
                state == Download.STATE_COMPLETED -> completed++
                isDownloadInProgress(state) || id in pending -> inProgress++
            }
        }
        DownloadChoiceCounts(total = songIds.size, completed = completed, inProgress = inProgress)
    }
}

/** «Esta canción ya está descargada» / «todavía se está descargando», or «3 de 10 descargadas» for several songs. */
@Composable
fun downloadChoiceStatus(counts: DownloadChoiceCounts): String =
    if (counts.total <= 1) {
        if (counts.inProgress > 0) stringResource(R.string.download_choice_single_progress)
        else stringResource(R.string.download_choice_single_done)
    } else {
        val done = stringResource(R.string.download_choice_many_done, counts.completed, counts.total)
        if (counts.inProgress > 0) done + "\n" + stringResource(R.string.download_choice_many_progress, counts.inProgress)
        else done
    }

/** Cancels ONLY the songs whose download is still queued/downloading (or deferred); downloaded songs are kept. */
fun cancelInProgressDownloads(context: Context, downloadUtil: DownloadUtil, songs: List<Pair<String, Boolean>>) {
    val downloads = downloadUtil.downloads.value
    val pending = PendingDeferredDownloads.pendingIds.value
    songs.forEach { (id, isVideoSong) ->
        if (isDownloadInProgress(downloads[id]?.state) || id in pending) {
            removeSongDownloads(context, id, isVideoSong)
        }
    }
}

/** Removes every song of the set from the downloads (downloaded or still in progress). */
fun removeAllDownloads(context: Context, songs: List<Pair<String, Boolean>>) {
    songs.forEach { (id, isVideoSong) -> removeSongDownloads(context, id, isVideoSong) }
}

/**
 * Owner 2026-12-17: «tocar la descarga no quiero que la cancele pero que sí me diga si está o no descargada y si deseo
 * cancelar o eliminar de las descargas». Tapping a «Descargando» / «Eliminar descarga» control never acts at once: this
 * dialog says the state and offers «Cancelar descarga» (only what is still in progress) and «Eliminar de descargas» (all).
 *
 * @param songs songId to isVideoSong (the companion video download is removed with the song).
 */
@Composable
fun DownloadChoiceDialog(
    songs: List<Pair<String, Boolean>>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val downloadUtil = LocalDownloadUtil.current
    val ids = remember(songs) { songs.map { it.first } }
    val counts = rememberDownloadChoiceCounts(ids)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    // Nothing left downloaded or downloading (finished elsewhere, or removed): there is nothing to choose.
    LaunchedEffect(counts.completed, counts.inProgress) {
        if (counts.completed == 0 && counts.inProgress == 0) currentOnDismiss()
    }

    val status = downloadChoiceStatus(counts)

    DefaultDialog(
        onDismiss = onDismiss,
        title = { Text(text = stringResource(R.string.download_choice_title)) },
        buttons = {
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.DLCHOICE_CLOSE)
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.close))
            }
            if (counts.inProgress > 0) {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.DLCHOICE_CANCEL_DOWNLOAD)
                        cancelInProgressDownloads(context, downloadUtil, songs)
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.download_choice_cancel))
                }
            }
            if (counts.completed > 0 || counts.inProgress > 0) {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.DLCHOICE_REMOVE)
                        removeAllDownloads(context, songs)
                        onDismiss()
                    },
                ) {
                    Text(text = stringResource(R.string.download_choice_remove))
                }
            }
        },
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
    }
}

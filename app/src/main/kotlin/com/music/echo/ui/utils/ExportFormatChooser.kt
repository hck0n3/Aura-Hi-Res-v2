package iad1tya.echo.music.ui.utils

import android.net.ConnectivityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

enum class ExportFormat {
    Offline,
    Mp3,
    Video,
}

private sealed class VideoProbe {
    data object Loading : VideoProbe()
    data object Available : VideoProbe()
    data class Unavailable(val messageRes: Int) : VideoProbe()
}

/** What an "as video" row shows for one song: still probing, usable, or the reason it is not. */
class ExportVideoAvailability(
    val loading: Boolean,
    val enabled: Boolean,
    /** Why the row is off (null while loading or when usable). */
    val messageRes: Int?,
)

/**
 * Probe, once per song, whether its video can really be resolved (the same chain the export itself uses).
 * Shared by [ExportFormatChooserDialog] and the unified download sheet so both answer the same way.
 */
@Composable
fun rememberExportVideoAvailability(songId: String, hasMusicVideo: Boolean): ExportVideoAvailability {
    val context = LocalContext.current
    var videoProbe by remember(songId, hasMusicVideo) {
        mutableStateOf<VideoProbe>(
            if (!hasMusicVideo) VideoProbe.Unavailable(R.string.export_video_unavailable)
            else VideoProbe.Loading,
        )
    }

    LaunchedEffect(songId, hasMusicVideo) {
        if (!hasMusicVideo || songId.isBlank() || songId.isLocalMediaId()) {
            videoProbe = VideoProbe.Unavailable(R.string.export_video_unavailable)
            return@LaunchedEffect
        }
        videoProbe = VideoProbe.Loading
        // HALLAZGO-035: probe the SAME chain the export itself uses (NewPipe ANDROID_VR first,
        // burned TVHTML5 diag only as fallback) — probing diag alone left the row dead while
        // video mode played fine. Two chained resolves get a longer budget than the old single one.
        val check = CoroutineScope(Dispatchers.IO).async {
            val cm = context.getSystemService<ConnectivityManager>()
                ?: return@async VideoProbe.Unavailable(R.string.export_video_unavailable)
            val resolved = YTPlayerUtils.videoStreamUrlForExport(
                videoId = songId,
                connectivityManager = cm,
                videoMaxHeight = 720,
            )
            resolved.fold(
                onSuccess = { url ->
                    if (url.isNotBlank()) VideoProbe.Available
                    else VideoProbe.Unavailable(R.string.export_video_unavailable)
                },
                onFailure = {
                    VideoProbe.Unavailable(R.string.export_video_probe_failed)
                },
            )
        }
        // Review of 10c25fc: once the wait is over (an answer, the 30 s, or the sheet closed) the check stops too, so it does not
        // keep using the network or hold the screen after nobody is waiting for it.
        try {
            videoProbe = withTimeoutOrNull(30_000L) {
                try {
                    check.await()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    VideoProbe.Unavailable(R.string.export_video_probe_failed)
                }
            } ?: VideoProbe.Available
        } finally {
            check.cancel()
        }
    }

    val probe = videoProbe
    return ExportVideoAvailability(
        loading = probe is VideoProbe.Loading,
        enabled = probe is VideoProbe.Available,
        messageRes = (probe as? VideoProbe.Unavailable)?.messageRes,
    )
}

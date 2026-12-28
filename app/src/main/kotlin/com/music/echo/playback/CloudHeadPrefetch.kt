package iad1tya.echo.music.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.datasource.cache.ContentMetadataMutations
import iad1tya.echo.music.cloud.CloudPlayback
import iad1tya.echo.music.cloud.isCloudSongId
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/**
 * Row 2334: what row 980 does for a streaming song, for the next one when it is a cloud song: its first bytes wait in the listen cache
 * under the key the player reads (its id), so it starts from the phone while the cloud answers for the rest. One song, never a whole one,
 * nothing held locked while it comes. Its length is recorded before them: without it media3 could not tell how long the song is.
 */
internal suspend fun MusicService.prefetchCloudHead(
    nextToPlay: List<String>,
    stillAhead: suspend (String) -> Boolean,
    rangeFree: (String, Long, Long) -> Boolean,
    commit: (Uri, String, Long, ByteArray, Boolean) -> Boolean,
) {
    val id = nextToPlay.firstOrNull()?.takeIf { it.isCloudSongId() } ?: return
    val bytes = HeadPrefetchPlanning.CLOUD_HEAD_BYTES
    try {
        if (playerCache.getCachedSpans(id).isNotEmpty() || !stillAhead(id) || !rangeFree(id, 0L, bytes)) return
        val head = CloudPlayback.head(this, id, bytes) ?: return
        if (!stillAhead(id) || !rangeFree(id, 0L, bytes)) return
        playerCache.applyContentMetadataMutations(
            id,
            ContentMetadataMutations.setContentLength(ContentMetadataMutations().set(HeadPrefetchPlanning.HEAD_MARKER, 1L), head.total),
        )
        if (!commit(id.toUri(), id, 0L, head.data, true)) return
        Timber.tag(MusicService.TAG).i("CLOUD_HEAD ready kb=%d", bytes / 1024)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag(MusicService.TAG).i("CLOUD_HEAD skipped %s", e.javaClass.simpleName)
    }
}

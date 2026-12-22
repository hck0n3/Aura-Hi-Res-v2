

package iad1tya.echo.music.extensions

import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.PersistQueue
import iad1tya.echo.music.models.QueueData
import iad1tya.echo.music.models.QueueType
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.playback.queues.Queue
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.utils.ArtistCreditRepair

fun Queue.toPersistQueue(
    title: String?,
    items: List<MediaMetadata>,
    mediaItemIndex: Int,
    position: Long,
    // Row 995: the service's «Reproduciendo desde» page (`MusicService.queueSourceRoute`), so a restart keeps it.
    sourceRoute: String? = null,
): PersistQueue {
    // The context is applied ONCE at the end, to every branch. It used to be set inside the ListQueue
    // branch only, so the moment a non-ListQueue carried a context (LocalAlbumRadio does now, which is
    // how an album keeps its own radio continuation AND gains no-repeat memory) that memory was silently
    // dropped at the first restart — the exact failure the context was added to prevent.
    val persisted = when (this) {
        is ListQueue -> PersistQueue(
            title = title,
            items = items,
            mediaItemIndex = mediaItemIndex,
            position = position,
            queueType = QueueType.LIST,
        )
        is YouTubeQueue -> {
            
            val endpoint = "youtube_queue"
            PersistQueue(
                title = title,
                items = items,
                mediaItemIndex = mediaItemIndex,
                position = position,
                queueType = QueueType.YOUTUBE,
                queueData = QueueData.YouTubeData(endpoint = endpoint)
            )
        }
        is YouTubeAlbumRadio -> {
            
            PersistQueue(
                title = title,
                items = items,
                mediaItemIndex = mediaItemIndex,
                position = position,
                queueType = QueueType.YOUTUBE_ALBUM_RADIO,
                queueData = QueueData.YouTubeAlbumRadioData(
                    playlistId = "youtube_album_radio"
                )
            )
        }
        is LocalAlbumRadio -> {
            
            PersistQueue(
                title = title,
                items = items,
                mediaItemIndex = mediaItemIndex,
                position = position,
                queueType = QueueType.LOCAL_ALBUM_RADIO,
                queueData = QueueData.LocalAlbumRadioData(
                    albumId = "local_album_radio",
                    startIndex = 0
                )
            )
        }
        else -> PersistQueue(
            title = title,
            items = items,
            mediaItemIndex = mediaItemIndex,
            position = position,
            queueType = QueueType.LIST
        )
    }
    return persisted.copy(
        contextId = this.contextId,
        sourceRoute = sourceRoute,
        // Row 1850: a song repaired in this session is saved with its real artists.
        items = persisted.items.map(ArtistCreditRepair::corrected),
    )
}

fun PersistQueue.toQueue(): Queue {
    return when (queueType) {
        is QueueType.LIST -> ListQueue(
            title = title,
            items = items.map { it.toMediaItem() },
            startIndex = mediaItemIndex,
            position = position,
            contextId = contextId,
            sourceRoute = sourceRoute,
        )
        is QueueType.YOUTUBE -> {
            
            ListQueue(
                title = title,
                items = items.map { it.toMediaItem() },
                startIndex = mediaItemIndex,
                position = position,
                // Audit phase 1 (2026-12-17): toPersistQueue stores the context for every type; give it back.
                contextId = contextId,
            )
        }
        is QueueType.YOUTUBE_ALBUM_RADIO -> {
            
            ListQueue(
                title = title,
                items = items.map { it.toMediaItem() },
                startIndex = mediaItemIndex,
                position = position,
                // Audit phase 1 (2026-12-17): the album's shuffle memory and radio origin survive a restart too.
                contextId = contextId,
                // Row 1039 (review 8): an album opened as itself keeps its «Reproduciendo desde» page across a restart.
                sourceRoute = sourceRoute,
            )
        }
        is QueueType.LOCAL_ALBUM_RADIO -> {
            // Restored as a ListQueue (the album rows may no longer exist), but the CONTEXT must survive
            // or the album's no-repeat memory dies at every restart.
            ListQueue(
                title = title,
                items = items.map { it.toMediaItem() },
                startIndex = mediaItemIndex,
                position = position,
                contextId = contextId,
                sourceRoute = sourceRoute,
            )
        }
    }
}

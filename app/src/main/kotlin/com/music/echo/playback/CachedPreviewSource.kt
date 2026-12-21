package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

/**
 * Row 1961 (owner 2026-12-21, data saving): a preview of a song whose bytes are complete on disk (a download, or a song listened to
 * the end) reads them instead of resolving and downloading the song. Read only and without a network behind it; null when there is
 * no complete copy. Cache lookups: call off the main thread.
 */
internal fun MusicService.cachedPreviewSource(songId: String): MediaSource? {
    if (OfflineIntegrity.isFullyOnDisk(downloadCache, songId)) return cachedSource(downloadCache, songId)
    // The bare id last, as [fullyCachedListenUri] does: an older lossless copy lives under it.
    val listenKey = (StreamCacheKeys.keysOf(playerCache.keys, songId) + songId)
        .firstOrNull { OfflineIntegrity.isFullyOnDisk(playerCache, it) } ?: return null
    return cachedSource(playerCache, listenKey)
}

private fun cachedSource(cache: SimpleCache, key: String): MediaSource =
    ProgressiveMediaSource.Factory(CacheDataSource.Factory().setCache(cache).setCacheKeyFactory { key })
        .createMediaSource(MediaItem.fromUri("https://listen-cache.aura.invalid/preview"))

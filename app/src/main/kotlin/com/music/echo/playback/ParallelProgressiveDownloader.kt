package iad1tya.echo.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory
import androidx.media3.exoplayer.offline.ProgressiveDownloader
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import timber.log.Timber

/**
 * Owner 2026-12-21 («acelera las descargas… con varias conexiones a la vez para lo que no está en el teléfono»): an offline
 * download (song or companion video) fetched over [parts] connections at once, each one a Media3 [ProgressiveDownloader]
 * of its own byte range — the way NewPipe's downloader splits a file over 3 threads (us.shandian.giga, `threadCount = 3`).
 *
 * How it stays Media3's own download:
 *  · the length comes from a 1-byte probe through the same resolving upstream (its `Content-Range` total); it is stored as
 *    the cache's content length, exactly what a finished sequential download records;
 *  · the ranges are disjoint, so the download cache locks each one apart (`CachedContent.lockRange`) and the parts never
 *    block or overwrite each other; a range already cached (a resumed download) is skipped;
 *  · a final whole-file [ProgressiveDownloader] runs last: with every byte cached it reads them from disk (no network) and
 *    ends exactly where a sequential download ends; a gap left by anything is filled there, sequentially.
 * Anything unusual (no length, a small file, one part, no cache key) is the plain sequential download of before.
 */
internal class ParallelProgressiveDownloader(
    private val mediaItem: MediaItem,
    private val cacheDataSourceFactory: CacheDataSource.Factory,
    private val upstreamFactory: DataSource.Factory,
    private val parts: () -> Int,
) : Downloader {

    private val whole = ProgressiveDownloader(mediaItem, cacheDataSourceFactory)
    private val running = java.util.concurrent.CopyOnWriteArrayList<ProgressiveDownloader>()

    @Volatile
    private var canceled = false

    override fun download(progressListener: Downloader.ProgressListener?) {
        val key = mediaItem.localConfiguration?.customCacheKey
        val uri = mediaItem.localConfiguration?.uri
        val partCount = parts()
        val cache = cacheDataSourceFactory.cache
        // A cloud song streams from the phone's own loopback server: it keeps its single connection.
        val length = if (key == null || uri == null || cache == null || partCount <= 1 || iad1tya.echo.music.cloud.CloudSongIds.isCloud(key)) {
            null
        } else {
            ContentMetadata.getContentLength(cache.getContentMetadata(key)).takeIf { it > 0 } ?: probeLength(uri, key)
        }
        if (key != null && cache != null && length != null && length >= MIN_PARALLEL_BYTES && !canceled) {
            if (ContentMetadata.getContentLength(cache.getContentMetadata(key)) <= 0) {
                val mutations = ContentMetadataMutations()
                ContentMetadataMutations.setContentLength(mutations, length)
                cache.applyContentMetadataMutations(key, mutations)
            }
            downloadRanges(cache, key, length, partCount, progressListener)
        }
        // Canceled: return like ProgressiveDownloader does when canceled; DownloadManager already knows.
        if (canceled) return
        whole.download(progressListener)
    }

    /** The parts, in parallel. Throws the first failure (the others are canceled); DownloadManager retries as always. */
    private fun downloadRanges(
        cache: androidx.media3.datasource.cache.Cache,
        key: String,
        length: Long,
        partCount: Int,
        progressListener: Downloader.ProgressListener?,
    ) {
        val partSize = (length + partCount - 1) / partCount
        val ranges = (0 until partCount).map { i -> i * partSize to minOf(partSize, length - i * partSize) }
            .filter { (start, size) -> size > 0 && !cache.isCached(key, start, size) }
        if (ranges.size <= 1) return
        val progressLock = Any()
        var lastReportAt = 0L
        val partListener = Downloader.ProgressListener { _, _, _ ->
            val listener = progressListener ?: return@ProgressListener
            synchronized(progressLock) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastReportAt < PROGRESS_MIN_INTERVAL_MS) return@ProgressListener
                lastReportAt = now
                val cached = cache.getCachedBytes(key, 0, length)
                listener.onProgress(length, cached, Util.percentFloat(cached, length))
            }
        }
        val downloaders = ranges.map { (start, size) ->
            ProgressiveDownloader(mediaItem, cacheDataSourceFactory, java.util.concurrent.Executor(Runnable::run), start, size)
        }
        running.addAll(downloaders)
        val futures: List<Future<*>> = try {
            downloaders.map { d -> PART_POOL.submit { d.download(partListener) } }
        } catch (e: Exception) {
            running.clear()
            downloaders.forEach { it.cancel() }
            throw IOException(e)
        }
        try {
            Timber.tag("DOWNLOAD").i("PARALLEL parts=%d bytes=%d", downloaders.size, length)
            for (f in futures) f.get()
        } catch (e: ExecutionException) {
            downloaders.forEach { it.cancel() }
            futures.forEach { runCatching { it.get() } }
            when (val cause = e.cause) {
                is IOException -> throw cause
                is InterruptedException -> throw cause
                null -> throw IOException(e)
                else -> throw cause
            }
        } catch (e: InterruptedException) {
            downloaders.forEach { it.cancel() }
            throw e
        } finally {
            running.removeAll(downloaders.toSet())
        }
    }

    /** The file's total size from `Content-Range` of a 1-byte request through the resolving upstream, or null. */
    private fun probeLength(uri: android.net.Uri, key: String): Long? {
        val upstream = upstreamFactory.createDataSource()
        return try {
            upstream.open(DataSpec.Builder().setUri(uri).setKey(key).setPosition(0).setLength(1).build())
            upstream.responseHeaders.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()
                ?.substringAfterLast('/', "")?.trim()?.toLongOrNull()
                ?.takeIf { it > 0 }
        } catch (e: Exception) {
            if (e is InterruptedException) throw e
            Timber.tag("DOWNLOAD").i("PARALLEL probe skipped: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            null
        } finally {
            runCatching { upstream.close() }
        }
    }

    override fun cancel() {
        canceled = true
        running.forEach { it.cancel() }
        whole.cancel()
    }

    override fun remove() = whole.remove()

    companion object {
        /** Below this a single connection is as fast (the export's multi-range threshold, AudioExportService). */
        private const val MIN_PARALLEL_BYTES = 2L * 1024 * 1024
        private const val PROGRESS_MIN_INTERVAL_MS = 250L

        /** Threads for the parts of every running download (3 downloads × 3 parts at most). */
        private val PART_POOL = Executors.newCachedThreadPool { r -> Thread(r, "AuraDownloadPart").apply { isDaemon = true } }
    }
}

/** Progressive (song / video) requests take [ParallelProgressiveDownloader]; anything else is Media3's default. */
internal class ParallelDownloaderFactory(
    private val cacheDataSourceFactory: CacheDataSource.Factory,
    private val upstreamFactory: DataSource.Factory,
    private val parts: () -> Int,
) : DownloaderFactory {
    private val fallback = DefaultDownloaderFactory(cacheDataSourceFactory, java.util.concurrent.Executor(Runnable::run))

    override fun createDownloader(request: DownloadRequest): Downloader {
        val type = Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType)
        if (type != C.CONTENT_TYPE_OTHER || request.byteRange != null) return fallback.createDownloader(request)
        val item = MediaItem.Builder().setUri(request.uri).setCustomCacheKey(request.customCacheKey).build()
        return ParallelProgressiveDownloader(item, cacheDataSourceFactory, upstreamFactory, parts)
    }
}

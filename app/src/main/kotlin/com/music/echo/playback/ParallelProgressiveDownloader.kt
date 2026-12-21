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
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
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
    private val onAttemptStart: (key: String) -> Unit,
    private val isResolved: (key: String) -> Boolean,
) : Downloader {

    private val whole = ProgressiveDownloader(mediaItem, cacheDataSourceFactory)
    private val running = java.util.concurrent.CopyOnWriteArrayList<ProgressiveDownloader>()

    @Volatile
    private var canceled = false

    override fun download(progressListener: Downloader.ProgressListener?) {
        val key = mediaItem.localConfiguration?.customCacheKey
        val uri = mediaItem.localConfiguration?.uri
        val cache = cacheDataSourceFactory.cache
        // Every byte already there (an adopted listen copy, a re-add of a finished download): Media3 completes it from disk, with
        // no probe, no resolve and no network (rows 505 and 1715).
        val storedLength = if (key != null && cache != null) ContentMetadata.getContentLength(cache.getContentMetadata(key)) else C.LENGTH_UNSET.toLong()
        if (key != null && cache != null && storedLength > 0 && cache.isCached(key, 0, storedLength)) {
            whole.download(progressListener)
            return
        }
        // Every attempt resolves afresh, sequential or not (as each retry did before the resolver's URL cache kept its time).
        if (key != null) onAttemptStart(key)
        // A cloud song streams from the phone's own loopback server: it keeps its single connection.
        if (key != null && uri != null && cache != null && parts() > 1 && !iad1tya.echo.music.cloud.CloudSongIds.isCloud(key)) {
            // The stream is resolved ONCE, here, before any part opens: the parts then share that one stream (the resolver's
            // URL cache), never three resolves racing to different formats. A stored length (a resumed download) that the
            // fresh stream does not confirm means another file: that attempt stays sequential, as before.
            val probed = probeLength(uri, key)
            var stored = ContentMetadata.getContentLength(cache.getContentMetadata(key)).takeIf { it > 0 }
            // A stored length with no byte under it belongs to no file: the fresh stream's length replaces it.
            if (probed != null && stored != null && stored != probed && cache.getCachedSpans(key).isEmpty()) stored = null
            if (probed != null && probed >= MIN_PARALLEL_BYTES && (stored == null || stored == probed) && !canceled) {
                if (stored == null) {
                    val mutations = ContentMetadataMutations()
                    ContentMetadataMutations.setContentLength(mutations, probed)
                    cache.applyContentMetadataMutations(key, mutations)
                }
                try {
                    downloadRanges(cache, key, probed, progressListener)
                } catch (e: Exception) {
                    if (canceled) return
                    throw e
                }
            }
        }
        // Canceled: return like ProgressiveDownloader does when canceled; DownloadManager already knows.
        if (canceled) return
        whole.download(progressListener)
    }

    /**
     * The parts, in parallel, waited for in order. A part's failure is thrown once the wait reaches it (the bytes the other
     * parts wrote stay cached; the rest are canceled and waited for); DownloadManager retries as always. When the connection budget drops to one mid-way ([parts], e.g. a song starts over Bluetooth) the parts stop and
     * the whole-file pass goes on sequentially from what is cached.
     */
    private fun downloadRanges(
        cache: androidx.media3.datasource.cache.Cache,
        key: String,
        length: Long,
        progressListener: Downloader.ProgressListener?,
    ) {
        val partCount = parts()
        if (partCount <= 1) return
        val partSize = (length + partCount - 1) / partCount
        val ranges = (0 until partCount).map { i -> i * partSize to minOf(partSize, length - i * partSize) }
            .filter { (start, size) -> size > 0 && !cache.isCached(key, start, size) }
        if (ranges.size <= 1) return
        // Progress as CacheWriter counts it (bytes written, not only committed spans): what the ranges left out was cached.
        val partBytes = java.util.concurrent.atomic.AtomicLongArray(ranges.size)
        val outside = length - ranges.sumOf { it.second }
        val progressLock = Any()
        var lastReportAt = 0L
        fun report(force: Boolean) {
            val listener = progressListener ?: return
            synchronized(progressLock) {
                val now = SystemClock.elapsedRealtime()
                if (!force && now - lastReportAt < PROGRESS_MIN_INTERVAL_MS) return
                lastReportAt = now
                val done = (outside + (0 until partBytes.length()).sumOf { partBytes.get(it) }).coerceAtMost(length)
                listener.onProgress(length, done, Util.percentFloat(done, length))
            }
        }
        val downloaders = ranges.mapIndexed { i, (start, size) ->
            // Each part may only ever fetch its own range: CacheWriter's retry of a failed bounded open is an unbounded one,
            // which the cache cannot lock past the next part and would read uncached to the end of the file.
            val partFactory = CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory { RangeGuardDataSource(upstreamFactory.createDataSource(), start + size) }
            ProgressiveDownloader(mediaItem, partFactory, java.util.concurrent.Executor(Runnable::run), start, size) to i
        }
        running.addAll(downloaders.map { it.first })
        try {
            val futures: List<Future<*>> = downloaders.map { (d, i) ->
                PART_POOL.submit(
                    Runnable {
                        d.download { _, bytes, _ ->
                            partBytes.set(i, bytes)
                            report(force = false)
                        }
                    },
                )
            }
            Timber.tag("DOWNLOAD").i("PARALLEL parts=%d bytes=%d", downloaders.size, length)
            try {
                for (f in futures) {
                    while (true) {
                        try {
                            f.get(BUDGET_CHECK_MS, TimeUnit.MILLISECONDS)
                            break
                        } catch (e: TimeoutException) {
                            if (canceled) throw InterruptedException()
                            if (parts() <= 1) {
                                Timber.tag("DOWNLOAD").i("PARALLEL stopped: one connection now")
                                stopAndWait(futures)
                                return
                            }
                        }
                    }
                }
                report(force = true)
            } catch (e: ExecutionException) {
                stopAndWait(futures)
                when (val cause = e.cause) {
                    null -> throw IOException(e)
                    else -> throw cause
                }
            } catch (e: InterruptedException) {
                stopAndWait(futures)
                throw e
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            downloaders.forEach { it.first.cancel() }
            throw IOException(e)
        } finally {
            running.removeAll(downloaders.map { it.first }.toSet())
        }
    }

    /** Cancels every part and waits until each has closed its cache writes (as ProgressiveDownloader waits for itself). */
    private fun stopAndWait(futures: List<Future<*>>) {
        running.forEach { it.cancel() }
        var interrupted = false
        for (f in futures) {
            while (true) {
                try {
                    f.get()
                    break
                } catch (e: InterruptedException) {
                    interrupted = true
                } catch (e: Exception) {
                    break
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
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
            // The song did not resolve: the sequential pass would only resolve it again (twice the work for every retry).
            if (!isResolved(key)) throw e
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

        /** How often a waiting download looks at its connection budget again (tier and audio-output reads: no network). */
        private const val BUDGET_CHECK_MS = 2_000L

        /** Threads for the parts of every running download (3 downloads × 3 parts at most). */
        private val PART_POOL = Executors.newCachedThreadPool { r -> Thread(r, "AuraDownloadPart").apply { isDaemon = true } }
    }
}

/** Progressive (song / video) requests take [ParallelProgressiveDownloader]; anything else is Media3's default. */
internal class ParallelDownloaderFactory(
    private val cacheDataSourceFactory: CacheDataSource.Factory,
    private val upstreamFactory: DataSource.Factory,
    private val parts: () -> Int,
    private val onAttemptStart: (key: String) -> Unit,
    private val isResolved: (key: String) -> Boolean,
) : DownloaderFactory {
    private val fallback = DefaultDownloaderFactory(cacheDataSourceFactory, java.util.concurrent.Executor(Runnable::run))

    override fun createDownloader(request: DownloadRequest): Downloader {
        val type = Util.inferContentTypeForUriAndMimeType(request.uri, request.mimeType)
        if (type != C.CONTENT_TYPE_OTHER || request.byteRange != null) return fallback.createDownloader(request)
        val item = MediaItem.Builder().setUri(request.uri).setCustomCacheKey(request.customCacheKey).build()
        return ParallelProgressiveDownloader(item, cacheDataSourceFactory, upstreamFactory, parts, onAttemptStart, isResolved)
    }
}

/**
 * A part's upstream: refuses any request that would read past [endExclusive] (or has no end), so a part can never fetch
 * another part's bytes; the part then fails and DownloadManager retries the attempt.
 */
private class RangeGuardDataSource(private val upstream: DataSource, private val endExclusive: Long) : DataSource by upstream {
    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.length == C.LENGTH_UNSET.toLong() || dataSpec.position + dataSpec.length > endExclusive) {
            throw IOException("Part request outside its range")
        }
        return upstream.open(dataSpec)
    }
}

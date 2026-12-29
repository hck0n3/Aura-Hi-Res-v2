package iad1tya.echo.music.playback.waveseek

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Process
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import iad1tya.echo.music.playback.StreamCacheKeys
import java.util.concurrent.Executors

/**
 * Registry row 1201, phase 2: a song that is ALREADY complete on the phone (a download, or a song the player cache holds
 * whole) gets its full waveform the first time it is shown, without waiting for it to play through.
 *
 * Decoded once, from the local cache only (a cache-only CacheDataSource: no upstream, it can never touch the network, so no
 * mobile data), on one background thread at the lowest priority, and only when the bar shows a song with the «Forma de onda»
 * style selected and nothing kept for it yet. Each song is tried at most once per process; a stream that is not complete
 * locally is never decoded — the sink tap fills it as it plays. The result goes to [WaveSeekStore] like any capture.
 */
object WaveSeekDecoder {

    /** A decode that takes longer than this (a broken file, a very slow phone) is given up: the tap still fills the bar. */
    private const val DEADLINE_MS = 60_000L
    private const val TIMEOUT_US = 10_000L

    private val attempted = HashSet<String>()

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST)
            runnable.run()
        }, "AuraWaveSeekDecode").apply { isDaemon = true }
    }

    /**
     * Main thread. [durationMs] must be [mediaId]'s own duration (the player's, for the item it is playing): it is the
     * envelope's key and the 98 % rule's measure.
     */
    fun request(context: Context, mediaId: String?, durationMs: Long, downloadCache: Cache, playerCache: Cache) {
        val key = WaveSeekRules.storageKey(mediaId, durationMs) ?: return
        synchronized(attempted) { if (!attempted.add(key)) return }
        val app = context.applicationContext
        executor.execute {
            runCatching { decodeIfComplete(app, mediaId!!, durationMs, downloadCache, playerCache) }
        }
    }

    /**
     * Where [mediaId]'s bytes are complete on the phone, keyed exactly as playback keys them (review 1 of row 1201), in
     * MusicService.isSongFullyCached's order: a download (downloadCache, under the mediaId); then the listen cache, where a
     * YouTube stream lives under `yt-stream-<videoId>-<itag>` ([StreamCacheKeys], as `fullyCachedListenUri` looks it up)
     * and any other host under the mediaId itself.
     */
    internal fun cacheKeyCandidates(mediaId: String, playerCacheKeys: Set<String>): List<String> =
        StreamCacheKeys.keysOf(playerCacheKeys, mediaId).sorted() + mediaId

    private fun decodeIfComplete(context: Context, mediaId: String, durationMs: Long, downloadCache: Cache, playerCache: Cache) {
        if (WaveSeekStore.contains(context, mediaId, durationMs)) return
        val candidates = listOf(downloadCache to mediaId) +
            cacheKeyCandidates(mediaId, runCatching { playerCache.keys }.getOrDefault(emptySet())).map { playerCache to it }
        val (cache, cacheKey, length) = candidates.firstNotNullOfOrNull { (c, k) ->
            fullyCachedLength(c, k)?.let { Triple(c, k, it) }
        } ?: return
        val bins = WaveSeekBins()
        val source = CacheMediaDataSource(cache, cacheKey, length)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(source)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var sampleRate = format.getIntegerOrZero(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getIntegerOrZero(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = C.ENCODING_PCM_16BIT
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val deadline = SystemClock.elapsedRealtime() + DEADLINE_MS
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!inputDone) {
                    val inIndex = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val input = decoder.getInputBuffer(inIndex) ?: return
                        val size = extractor.readSampleData(input, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = decoder.outputFormat
                        sampleRate = out.getIntegerOrZero(MediaFormat.KEY_SAMPLE_RATE)
                        channels = out.getIntegerOrZero(MediaFormat.KEY_CHANNEL_COUNT)
                        encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            out.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        ) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
                    }
                    outIndex >= 0 -> {
                        val output = decoder.getOutputBuffer(outIndex)
                        if (output != null && info.size > 0) {
                            bins.accumulate(
                                output, info.offset, info.offset + info.size,
                                info.presentationTimeUs, encoding, sampleRate, channels,
                            )
                        }
                        decoder.releaseOutputBuffer(outIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            val envelope = WaveSeekRules.completeEnvelope(bins.peaks, bins.maxBin, durationMs) ?: return
                            WaveSeekStore.save(context, mediaId, durationMs, envelope)
                            return
                        }
                    }
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            runCatching { source.close() }
        }
    }

    private fun MediaFormat.getIntegerOrZero(key: String): Int = if (containsKey(key)) getInteger(key) else 0

    /** Same full-cache check as MusicService (OfflineIntegrity.isFullyOnDisk): the cache's own length known and all there. */
    private fun fullyCachedLength(cache: Cache, key: String): Long? = try {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        if (length != C.LENGTH_UNSET.toLong() && length > 0 && cache.isCached(key, 0, length)) length else null
    } catch (e: Exception) {
        null
    }

    /**
     * MediaExtractor reads through this from the cache only (null upstream), by the cache key playback wrote it under
     * (the URI is a placeholder, as in RingtoneHelper). Reopens when the extractor jumps.
     */
    internal class CacheMediaDataSource(
        private val cache: Cache,
        private val key: String,
        private val length: Long,
    ) : MediaDataSource() {
        private var source: CacheDataSource? = null
        private var sourcePosition = -1L

        override fun getSize(): Long = length

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= length) return -1
            if (size <= 0) return 0
            if (source == null || sourcePosition != position) open(position)
            val s = source ?: return -1
            var total = 0
            while (total < size) {
                val read = s.read(buffer, offset + total, size - total)
                if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                total += read
                sourcePosition += read
            }
            return if (total == 0) -1 else total
        }

        private fun open(position: Long) {
            runCatching { source?.close() }
            val s = CacheDataSource(cache, /* upstream = */ null, /* flags = */ 0)
            s.open(
                DataSpec.Builder()
                    .setUri(Uri.parse("aura-cache://$key"))
                    .setKey(key)
                    .setPosition(position)
                    .setLength(length - position)
                    .build(),
            )
            source = s
            sourcePosition = position
        }

        override fun close() {
            runCatching { source?.close() }
            source = null
        }
    }
}

package iad1tya.echo.music.sound

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.net.Uri
import androidx.core.content.getSystemService
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.AudioQuality
import iad1tya.echo.music.utils.RingtoneHelper
import iad1tya.echo.music.utils.YTPlayerUtils
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Row 1691 («Similitud por sonido»): the first [CLIP_SECONDS] of a song as mono float PCM, for [SoundAnalysisWorker].
 *
 * A song fully in Aura's download or player cache is read from there, no network (the same full-cache check the ringtone uses,
 * `RingtoneHelper.fullyCachedLength`). Otherwise the stream is resolved exactly as the ringtone resolves it
 * (`YTPlayerUtils.playerResponseForPlayback`, smallest audio format) and only its first bytes are fetched, ranged like the ringtone
 * and the downloads (googlevideo `&range=`, a `Range` header elsewhere) with the per-client User-Agent: no new host. Then
 * `MediaExtractor` + `MediaCodec` decode it, cut short at [CLIP_SECONDS] or at the end of the fetched bytes. The temporary file is
 * deleted in every case. Logs: the video id and counts only (the caller logs).
 */
object SoundClipSource {
    /** See [SoundPlan.CLIP_SECONDS]. */
    const val CLIP_SECONDS = SoundPlan.CLIP_SECONDS

    private const val TEMP_PREFIX = "sound_clip_"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(YouTube.proxy)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    class Clip(val samples: FloatArray, val sampleRate: Int, val fromCache: Boolean) {
        val seconds: Double get() = samples.size.toDouble() / sampleRate
    }

    /** Leftovers of a run the system killed mid-song. */
    fun deleteLeftovers(context: Context) {
        context.cacheDir.listFiles { f -> f.name.startsWith(TEMP_PREFIX) }?.forEach { it.delete() }
    }

    suspend fun clip(context: Context, videoId: String, durationSec: Int?, downloadCache: Cache?, playerCache: Cache?): Clip? {
        val temp = File(context.cacheDir, TEMP_PREFIX + videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' })
        try {
            temp.delete()
            val fromCache = copyFromCache(videoId, durationSec, temp, downloadCache, playerCache)
            if (!fromCache && !fetch(context, videoId, durationSec, temp)) return null
            val pcm = decode(temp) ?: return null
            return Clip(pcm.first, pcm.second, fromCache)
        } finally {
            temp.delete()
        }
    }

    private suspend fun copyFromCache(id: String, durationSec: Int?, temp: File, downloadCache: Cache?, playerCache: Cache?): Boolean {
        val (cache, length) = RingtoneHelper.fullyCachedLength(downloadCache, id)?.let { downloadCache!! to it }
            ?: RingtoneHelper.fullyCachedLength(playerCache, id)?.let { playerCache!! to it }
            ?: return false
        val want = SoundPlan.prefixBytes(length, durationSec, null) ?: length
        // Cache-only (null upstream): it can never touch the network.
        val source = CacheDataSource(cache, null, 0)
        return try {
            source.open(DataSpec.Builder().setUri(Uri.parse("aura-cache://$id")).setKey(id).setPosition(0).setLength(want).build())
            var copied = 0L
            val buffer = ByteArray(64 * 1024)
            temp.outputStream().use { out ->
                while (copied < want) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer, 0, minOf(buffer.size.toLong(), want - copied).toInt())
                    if (read == C.RESULT_END_OF_INPUT) break
                    if (read <= 0) continue
                    out.write(buffer, 0, read)
                    copied += read
                }
            }
            copied > 0
        } catch (e: IOException) {
            temp.delete()
            false
        } finally {
            runCatching { source.close() }
        }
    }

    private suspend fun fetch(context: Context, id: String, durationSec: Int?, temp: File): Boolean {
        val cm = context.getSystemService<ConnectivityManager>() ?: return false
        val stream = YTPlayerUtils.playerResponseForPlayback(
            videoId = id,
            audioQuality = AudioQuality.OPUS,
            connectivityManager = cm,
            preferSmallestAudio = true,
        ).getOrNull() ?: return false
        val httpUrl = stream.streamUrl.toHttpUrlOrNull()
        val ranged = !stream.isSaavnStream && httpUrl?.host?.endsWith("googlevideo.com") == true
        val want = SoundPlan.prefixBytes(stream.format.contentLength, durationSec, stream.format.bitrate) ?: SoundPlan.FALLBACK_BYTES
        val request = Request.Builder().apply {
            if (ranged) url("${stream.streamUrl}&range=0-${want - 1}") else {
                url(stream.streamUrl)
                header("Range", "bytes=0-${want - 1}")
            }
            httpUrl?.let { RingtoneHelper.userAgentForStreamUrl(it) }?.let { header("User-Agent", it) }
        }.build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return false
            val body = response.body ?: return false
            var written = 0L
            temp.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (written < want) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), want - written).toInt())
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        written += read
                    }
                }
            }
            return written > 0
        }
    }

    /**
     * Mono float PCM of [file] (channels averaged) and its sample rate, at most [CLIP_SECONDS]. A file cut short ends the decode
     * at whatever decoded before the end (an error past the first samples keeps what was decoded). Null when nothing decoded.
     */
    private suspend fun decode(file: File): Pair<FloatArray, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            var out = FloatArray(rate * CLIP_SECONDS)
            var n = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val i = c.dequeueInputBuffer(10_000)
                        if (i >= 0) {
                            val buf = c.getInputBuffer(i)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                c.queueInputBuffer(i, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val o = c.dequeueOutputBuffer(info, 10_000)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val f = c.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) encoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        if (n == 0) out = FloatArray(rate * CLIP_SECONDS)
                    } else if (o >= 0) {
                        val buf = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val ch = channels.coerceAtLeast(1)
                        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                            val fb = buf.asFloatBuffer()
                            while (fb.remaining() >= ch && n < out.size) {
                                var s = 0f
                                repeat(ch) { s += fb.get() }
                                out[n++] = s / ch
                            }
                        } else {
                            val sb = buf.asShortBuffer()
                            while (sb.remaining() >= ch && n < out.size) {
                                var s = 0f
                                repeat(ch) { s += sb.get() / 32768f }
                                out[n++] = s / ch
                            }
                        }
                        c.releaseOutputBuffer(o, false)
                        if (n >= out.size || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            } catch (e: IllegalStateException) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // A file cut short mid-frame: keep what decoded. [NO VERIFICADO] per codec/container (row 1691).
                if (n == 0) return null
            }
            return if (n == 0) null else out.copyOf(n) to rate
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not a container or codec this phone reads (or a file with no audio): the song is skipped.
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}

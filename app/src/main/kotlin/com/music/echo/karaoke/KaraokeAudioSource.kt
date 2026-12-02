package iad1tya.echo.music.karaoke

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.media3.datasource.DataSpec
import iad1tya.echo.music.extensions.playbackSeedUri
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.createDataSourceFactory
import java.io.File
import java.nio.ByteOrder

/** A song's audio as the decoder gave it: its own sample rate, two channels (a mono song is copied to both). */
class KaraokePcm(val sampleRate: Int, val left: FloatArray, val right: FloatArray) {
    val frames: Int get() = left.size
}

/**
 * The audio of [mediaId], read through the PLAYER's own data source (the same resolver, the same listen cache and
 * downloads: a song that is playing or downloaded costs no network) into a private temp file, then decoded with the
 * system decoder. Runs on a background thread; [cancelled] is polled between buffers.
 */
internal object KaraokeAudioSource {
    /** A song longer than this keeps its vocals (limusic's limit): the separation would hold too much in memory. */
    const val MAX_SECONDS = 15 * 60

    fun read(service: MusicService, mediaId: String, workDir: File, cancelled: () -> Boolean): KaraokePcm {
        val file = File(workDir, "source.tmp")
        try {
            fetch(service, mediaId, file, cancelled)
            return decode(file, cancelled)
        } finally {
            file.delete()
        }
    }

    private fun fetch(service: MusicService, mediaId: String, target: File, cancelled: () -> Boolean) {
        val source = service.createDataSourceFactory().createDataSource()
        val spec = DataSpec.Builder().setUri(playbackSeedUri(mediaId)).setKey(mediaId).build()
        try {
            source.open(spec)
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (cancelled()) throw KaraokeCancelled()
                    val n = source.read(buffer, 0, buffer.size)
                    if (n == androidx.media3.common.C.RESULT_END_OF_INPUT) break
                    out.write(buffer, 0, n)
                }
            }
        } finally {
            source.close()
        }
    }

    private fun decode(file: File, cancelled: () -> Boolean): KaraokePcm {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("no audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            if (format.containsKey(MediaFormat.KEY_DURATION) &&
                format.getLong(MediaFormat.KEY_DURATION) > MAX_SECONDS * 1_000_000L
            ) {
                error("too long")
            }
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val left = FloatGrowable()
            val right = FloatGrowable()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancelled()) throw KaraokeCancelled()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIndex >= 0 -> {
                        val buffer = codec.getOutputBuffer(outIndex)!!
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        val shorts = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val frames = shorts.remaining() / channels
                        for (f in 0 until frames) {
                            val l = shorts.get(f * channels) / 32768f
                            val r = if (channels > 1) shorts.get(f * channels + 1) / 32768f else l
                            left.add(l)
                            right.add(r)
                        }
                        if (left.size > MAX_SECONDS.toLong() * sampleRate) error("too long")
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            return KaraokePcm(sampleRate, left.toArray(), right.toArray())
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }
}

/** A FloatArray that grows by doubling (a decoded song is millions of samples: no boxing). */
internal class FloatGrowable(initial: Int = 1 shl 20) {
    private var data = FloatArray(initial)
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun toArray(): FloatArray = data.copyOf(size)
}

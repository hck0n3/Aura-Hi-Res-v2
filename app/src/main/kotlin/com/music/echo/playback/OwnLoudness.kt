package iad1tya.echo.music.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import iad1tya.echo.music.playback.audio.EvenLevel
import java.nio.ByteOrder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Row 2424: when to look, after a song starts: it has the phone to itself first, and a song that comes by the network takes a while. */
private val OWN_LOUDNESS_WAITS_MS = longArrayOf(4_000L, 25_000L, 60_000L)

/**
 * Row 2424: how loud a song is when nobody says: YouTube tells it of its songs, a file only with a ReplayGain tag and the cloud does
 * not. The next one is listened to before it sounds and the one that plays for the next time (its level does not move now), once
 * each and only when all of it is on the phone: what was heard stays in `format.measuredLoudnessDb`.
 */
internal fun MusicService.hearOwnLoudness() {
    ownLoudnessJob?.cancel()
    ownLoudnessJob = scope.launch {
        for (wait in OWN_LOUDNESS_WAITS_MS) {
            delay(wait)
            if (fidelityModeHint || !djBeatAllowed()) return@launch
            val p = player
            val next = p.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET && it < p.mediaItemCount }?.let { p.getMediaItemAt(it) }
            val left = listOfNotNull(next, p.currentMediaItem).count { !loudnessSettled(it) }
            if (left == 0) return@launch
        }
    }
}

/** False when the loudness of [item] is still to be known: it is not all on the phone yet. */
private suspend fun MusicService.loudnessSettled(item: MediaItem): Boolean {
    val id = item.mediaId
    val uri = item.localConfiguration?.uri
    val heard = withContext(DjAheadMeasure.dispatcher) {
        runCatching {
            val format = database.format(id).first() ?: return@runCatching null
            val known = format.loudnessDb ?: format.perceptualLoudnessDb ?: format.measuredLoudnessDb
            if (known != null) return@runCatching known
            val source = DjAheadMeasure.sources(id, uri, downloadCache, playerCache).firstOrNull { DjAheadMeasure.whole(it) } ?: return@runCatching null
            // One that cannot be heard is not tried again every time.
            val loudness = OwnLoudness.listen(this@loudnessSettled, source)?.minus(EvenLevel.TARGET_LUFS) ?: EvenLevel.USUAL_DB
            database.query { setMeasuredLoudness(id, loudness) }
            loudness
        }.getOrDefault(Double.NaN)
    } ?: return false
    val sounding = id == currentPlayingMediaId || id == secondaryPlayer?.currentMediaItem?.mediaId
    if (!heard.isNaN() && !sounding) loudnessHintCache[id] = heard
    return true
}

internal object OwnLoudness {
    private const val SPAN_US = 20_000_000L
    private val PLACES = doubleArrayOf(0.25, 0.5, 0.75)
    private const val TIMEOUT_US = 10_000L
    private const val DEADLINE_MS = 20_000L

    /** How loud [source] is heard, in LUFS, from three parts of it, or null when it cannot be read. Not on the main thread. */
    fun listen(context: Context, source: DjAheadMeasure.Source): Double? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            DjAheadMeasure.open(context, source, extractor)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val starts = if (length < SPAN_US * 4) listOf(0L) else PLACES.map { (length * it).toLong() }
            val deadline = SystemClock.elapsedRealtime() + DEADLINE_MS
            val powers = starts.mapIndexed { i, from ->
                if (i > 0) decoder.flush()
                if (from > 0L) extractor.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                part(extractor, decoder, format, deadline) ?: return null
            }
            return EvenLevel.lufs(powers)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** The power of both channels over [SPAN_US] from where [extractor] is. */
    private fun part(extractor: MediaExtractor, decoder: MediaCodec, format: MediaFormat, deadline: Long): Double? {
        var ears: List<EvenLevel.Ear>? = null
        var left = 0L
        var out = runCatching { decoder.outputFormat }.getOrDefault(format)
        var ended = false
        val info = MediaCodec.BufferInfo()
        while (ears == null || left > 0L) {
            if (SystemClock.elapsedRealtime() > deadline) return null
            if (!ended) {
                val at = decoder.dequeueInputBuffer(0L)
                if (at >= 0) {
                    val size = extractor.readSampleData(decoder.getInputBuffer(at) ?: return null, 0)
                    ended = size < 0
                    decoder.queueInputBuffer(at, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0L), if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!ended) extractor.advance()
                }
            }
            val at = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (at == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) out = decoder.outputFormat
            if (at < 0) continue
            val rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) out.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
            val float = encoding == AudioFormat.ENCODING_PCM_FLOAT
            if (!float && encoding != AudioFormat.ENCODING_PCM_16BIT || rate <= 0 || channels !in 1..2) return null
            val two = ears ?: List(channels) { EvenLevel.Ear(rate) }.also { ears = it; left = SPAN_US * rate / 1_000_000L }
            decoder.getOutputBuffer(at)?.takeIf { info.size > 0 }?.let { buffer ->
                val block = buffer.duplicate().order(ByteOrder.nativeOrder())
                block.position(info.offset)
                block.limit(info.offset + info.size)
                val frame = channels * if (float) 4 else 2
                while (left > 0L && block.remaining() >= frame) {
                    for (ear in two) ear.hear(if (float) block.float.toDouble() else block.short / 32_768.0)
                    left--
                }
            }
            decoder.releaseOutputBuffer(at, false)
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
        }
        // One channel is heard from both sides.
        return ears?.let { two -> two.sumOf { it.power() } * 2 / two.size }
    }
}

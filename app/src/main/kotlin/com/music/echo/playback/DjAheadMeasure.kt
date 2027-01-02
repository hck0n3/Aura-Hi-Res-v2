package iad1tya.echo.music.playback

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
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjKey
import iad1tya.echo.music.playback.audio.DjMono
import iad1tya.echo.music.playback.audio.DjSections
import iad1tya.echo.music.playback.audio.DjTrainedEar
import iad1tya.echo.music.playback.audio.DjTropicalEar
import iad1tya.echo.music.playback.waveseek.WaveSeekDecoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/**
 * Row 2338 (owner 2026-12-28: «siento que las transiciones no quedan sincronizadas»): the two ends of a song measured before they
 * sound. The probe of rows 1470 and 1474 hears a song only while it plays, so its start was known when the mix that needed it
 * was already under way and its end when it was over: the first time two songs met, their beats could not be matched.
 *
 * Decodes from what is already on the phone (the caches playback fills, or a local file) and, row 2420, the few pieces of it that are
 * missing from the song's own stream ([RemoteBytes]). Blocking: the caller runs it off the main thread, one song at a time, and once per song. It feeds the same [DjAudioProbe] as playback does.
 */
internal object DjAheadMeasure {

    /** [startMs]: where in the song the measure starts. [beat]: from it, null when it has none; [trained] (row 2401): [DjTrainedEar] heard it. */
    class Reading(val result: DjAudioProbe.Result, val beat: DjBeatAnalysis.Beat?, val startMs: Double, internal val mono: DjMono? = null, internal val key: String = "", val trained: Boolean = false) {
        /** Row 2401: where the levels start in [mono]: a tail keeps its last ones. */
        internal fun levelsMs(tail: Boolean): Double =
            if (tail) result.measuredMs - result.endAfterLastHopMs - (result.bassDb?.size ?: 0) * result.hopMs else 0.0

        /** Row 2401: its beats as [DjTrainedEar] hears them, in ms of its levels; null when it cannot. Never twice the same stretch. */
        fun heard(context: Context, tail: Boolean, soon: Boolean = false): DjTrainedEar.Heard? {
            val sound = mono?.takeIf { it.size > 0 } ?: return null
            val from = startMs + levelsMs(tail)
            val to = minOf(from + (result.bassDb?.size ?: 0) * result.hopMs, startMs + sound.size * 1_000.0 / sound.rate)
            val known = synchronized(lastHeard) { lastHeard.firstOrNull { it.key == key && it.fromMs <= from + 50.0 && it.toMs >= to - 50.0 } }
                ?: DjTrainedEar.listen(context, sound.samples, sound.size, sound.rate, soon)
                    ?.let { Known(key, startMs, startMs + sound.size * 1_000.0 / sound.rate, it) }
                    ?.also {
                        synchronized(lastHeard) {
                            lastHeard.addLast(it)
                            if (lastHeard.size > LAST_HEARD) lastHeard.removeFirst()
                        }
                    }
                ?: return null
            return known.heard.part(from - known.fromMs, to - known.fromMs)
        }
    }

    /** The same with its beat: that of its levels or, row 2401, the one of who [heard] it. */
    private fun Reading.withBeat(tail: Boolean, heard: DjTrainedEar.Heard?): Reading {
        val bass = result.bassDb ?: return this
        return Reading(result, DjBeatAnalysis.atEdge(bass, result.hopMs, result.allDb, result.highDb, tail, heard), startMs, mono, key, trained = heard != null)
    }

    /** Row 2401: the last stretches heard: «DJ Pro» looks at more of the same ends. */
    private class Known(val key: String, val fromMs: Double, val toMs: Double, val heard: DjTrainedEar.Heard)

    private val lastHeard = ArrayDeque<Known>()
    private const val LAST_HEARD = 6

    /** Where a song's bytes are: [key] in [cache], a file at [uri], or (row 2366) [remote] on the network. Row 2420: [fill]: what [cache] lacks of them. */
    class Source(val cache: Cache?, val key: String, val uri: Uri?, val remote: MediaDataSource? = null, val fill: RemoteBytes? = null) {
        internal val online get() = remote != null || fill != null
    }

    /** Row 2366: the key and the tempo (0 = none) of the first 30 s of a song, or of its last 60 when [durationMs] is given. */
    class Ends(val key: Int, val bpm: Double)

    fun ends(context: Context, s: Source, durationMs: Long = 0L): Ends? {
        val key = DjKey()
        val mode = if (durationMs > 0L) DjAudioProbe.Mode.TAIL else DjAudioProbe.Mode.INTRO
        val r = decode(context, s, mode, durationMs, key = key)?.withBeat(tail = mode == DjAudioProbe.Mode.TAIL, heard = null) ?: return null
        // A start cut short (bytes that are missing) does not say what the song is, and this is kept for good.
        if (mode == DjAudioProbe.Mode.INTRO && (r.result.bassDb?.size ?: 0) < DjAudioProbe.INTRO_BEAT_HOPS) return null
        return Ends(key.key(), r.beat?.bpm ?: 0.0)
    }

    /** Row 2366: [length] bytes read piece by piece as they are asked for, kept in memory only. [fetch]: null when it failed. */
    class RemoteBytes(private val length: Long, private val pieceBytes: Long = PIECE, private val fetch: (Long, Long) -> ByteArray?) : MediaDataSource() {
        /** Row 2427: also the ones on their way: who needs one of them waits for it, and nobody else does. */
        private val pieces = HashMap<Long, FutureTask<ByteArray?>>()

        /** A piece could not be read: what was heard is not the whole of it. */
        @Volatile var failed = false
            private set
        @Volatile private var failedMs = 0L

        /** Row 2420: whether it can be read: [afterMs] after a piece could not be, it is asked for again. */
        @Synchronized
        fun ready(afterMs: Long): Boolean {
            if (failed && SystemClock.elapsedRealtime() - failedMs >= afterMs) failed = false
            return !failed
        }

        override fun getSize(): Long = length

        private fun piece(from: Long): ByteArray? {
            val task = synchronized(pieces) { pieces.getOrPut(from) { FutureTask { fetch(from, minOf(pieceBytes, length - from)) } } }
            task.run() // nothing when somebody else has it
            return runCatching { task.get() }.getOrNull() ?: null.also { synchronized(pieces) { if (pieces[from] === task) pieces.remove(from) } }
        }

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size <= 0) return 0
            if (position < 0L || position >= length) return -1
            val from = position / pieceBytes * pieceBytes
            if (failed) return -1
            val bytes = piece(from)
            if (bytes == null) {
                failed = true
                failedMs = SystemClock.elapsedRealtime()
                return -1
            }
            val at = (position - from).toInt()
            val n = minOf(size, bytes.size - at)
            if (n <= 0) return -1
            bytes.copyInto(buffer, offset, at, at + n)
            return n
        }

        override fun close() = Unit

        /** Row 2427: where the pieces begin that [until] of these bytes take and nobody has: [there] says what is on the phone. */
        fun lacks(until: Long, there: (Long, Long) -> Boolean): List<Long> =
            (0L until minOf(until, length) step pieceBytes).filter { synchronized(pieces) { it !in pieces } && !there(it, minOf(pieceBytes, length - it)) }

        /** Row 2427: the piece at [from], fetched before it is asked for and with nobody kept waiting meanwhile. One that fails is asked for again when it is read. */
        fun bring(from: Long) {
            piece(from)
        }

        private companion object {
            const val PIECE = 128L * 1024L
        }
    }

    /** Of the start of a song this much has to be there: under it nobody trusts a tempo ([DjBeatAnalysis.MIN_HOPS]). */
    private const val MIN_HEAD_BYTES = 150_000L

    /** Read before the last minute: the seek lands on a sync point, and the decoder takes a moment. */
    private const val TAIL_MS = 62_000L
    private const val DEADLINE_MS = 30_000L
    private const val TIMEOUT_US = 10_000L

    /**
     * One thread. Row 2410: just over background. From there down Android keeps a thread on its slowest cores while the screen is off:
     * a song took up to a minute, or ran into [DEADLINE_MS], and the mix was made without it.
     */
    val dispatcher: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
                runnable.run()
            }, "AuraDjAhead").apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }

    /** Row 2396: for what a mix under way waits for, a few seconds of a song at most. */
    val nowDispatcher: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "AuraDjNow").apply { isDaemon = true } }.asCoroutineDispatcher()
    }

    /** Row 2427: for where a song asked for by hand comes in, so that the beat of both can be heard meanwhile. */
    val entranceDispatcher: CoroutineDispatcher by lazy {
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "AuraDjEnter").apply { isDaemon = true } }.asCoroutineDispatcher()
    }

    /** Row 2427: whether what there is of the start of a song of [durationMs] can say where its rhythm begins. */
    fun sayEntrance(s: Source, durationMs: Long): Boolean =
        s.uri != null || s.online || whole(s) || durationMs > 0L && headBytes(s) >= length(s).toDouble() * DjSections.SECS * 1_000L / durationMs

    /** Row 2427: the bytes that the first 90 s of a song of [durationMs] take, about: a fifth more, for a bit rate that is not the same all along. */
    fun proHeadLacks(s: Source, durationMs: Long): List<Long> {
        val length = length(s)
        if (s.fill == null || length <= 0L || durationMs <= 0L) return emptyList()
        return s.fill.lacks((length.toDouble() * DjSections.SECS * 1_000L * 1.2 / durationMs).toLong()) { from, size -> cachedFrom(s, from) >= size }
    }

    /** Row 2396: this much of a song is heard around where it is mixed. */
    const val AROUND_MS = 15_000L
    private const val AROUND_DEADLINE_MS = 4_000L

    /** Its beat is that of its levels: what [DjTrainedEar] hears in it takes longer ([Reading.heard]). */
    fun around(context: Context, s: Source, fromMs: Long): Reading? =
        decode(context, s, DjAudioProbe.Mode.INTRO, durationMs = 0L, aroundMs = fromMs)?.withBeat(tail = false, heard = null)

    /** Whether [AROUND_MS] of a song of [durationMs] are there from [fromMs] on, and its first bytes. */
    fun hasAround(s: Source, fromMs: Long, durationMs: Long): Boolean {
        if (s.uri != null || s.online) return true
        val length = length(s)
        if (length <= 0L || durationMs <= 0L || cachedFrom(s, 0L) <= 0L) return false
        fun byte(ms: Long) = (length.toDouble() * ms.coerceIn(0L, durationMs) / durationMs).toLong()
        val from = byte(fromMs - 2_000L)
        return cachedFrom(s, from) >= byte(fromMs + AROUND_MS + 2_000L) - from
    }

    /** Where the bytes of [mediaId] can be, a download first, keyed as playback keys them. */
    fun sources(mediaId: String, uri: Uri?, downloadCache: Cache, playerCache: Cache): List<Source> {
        if (uri?.scheme == "content" || uri?.scheme == "file") return listOf(Source(null, mediaId, uri))
        return listOf(Source(downloadCache, mediaId, null)) +
            WaveSeekDecoder.cacheKeyCandidates(mediaId, runCatching { playerCache.keys }.getOrDefault(emptySet()))
                .map { Source(playerCache, it, null) }
    }

    /** Row 2424: whether the whole song is on the phone. */
    fun whole(s: Source): Boolean = s.uri != null || length(s).let { it > 0L && cachedFrom(s, 0L) >= it }

    /** Row 2424: [s] set as what [extractor] reads. */
    fun open(context: Context, s: Source, extractor: MediaExtractor) {
        if (s.cache != null) extractor.setDataSource(CachedBytes(s.cache, s.key, length(s), null)) else extractor.setDataSource(context, s.uri ?: return, null)
    }

    /** How much of the start of the song is there, in bytes; 0 when it is too little to try. */
    fun headBytes(s: Source): Long =
        if (s.uri != null || s.online) Long.MAX_VALUE else cachedFrom(s, 0L).let { if (it >= MIN_HEAD_BYTES || it > 0L && it == length(s)) it else 0L }

    /** Whether the last [tailMs] of a song of [durationMs] are there, and its first bytes, which say how to read it. */
    fun hasTail(s: Source, durationMs: Long, tailMs: Long = TAIL_MS): Boolean {
        if (s.uri != null) return true
        val length = length(s)
        if (length <= 0L || durationMs <= 0L || cachedFrom(s, 0L) <= 0L && s.fill == null) return false
        val from = tailByte(length, durationMs, tailMs)
        return cachedFrom(s, from) >= length - from
    }

    /** The byte a song's last [tailMs] start at, about: a fifth more, for a bit rate that is not the same all along. */
    internal fun tailByte(length: Long, durationMs: Long, tailMs: Long = TAIL_MS): Long =
        (length - (length.toDouble() * tailMs * 1.2 / durationMs).toLong()).coerceAtLeast(0L)

    fun head(context: Context, s: Source): Reading? =
        decode(context, s, DjAudioProbe.Mode.INTRO, durationMs = 0L)?.let { it.withBeat(tail = false, heard = it.heard(context, tail = false)) }

    fun tail(context: Context, s: Source, durationMs: Long): Reading? =
        decode(context, s, DjAudioProbe.Mode.TAIL, durationMs)?.let { it.withBeat(tail = true, heard = it.heard(context, tail = true)) }

    /** Row 2370 («DJ Pro»): the last 90 s of a song (a little more, as [TAIL_MS]), and the least of its start to try the first 90. */
    const val PRO_TAIL_MS = DjSections.SECS * 1_000L + 2_000L
    const val PRO_HEAD_BYTES = 500_000L
    private const val PRO_HOPS = DjSections.SECS * 100

    /** Row 2420: with this much of a start its rhythm is known to have begun, or not to have; the end has to be whole. */
    private const val PRO_HEAD_HOPS = 60 * 100

    /** Row 2427: somebody waits for it: after this long what was read of it has to do. */
    private const val SOON_MS = 3_500L

    /** The levels of one end of a song and where in it they start ([fromMs]). */
    class Side(val bands: DjSections.Bands, val fromMs: Double, val hiRes: Boolean = false) {
        /** Row 2416: how much this end is heard as tropical music, 0 to 1; -1 = nobody knows. */
        fun latin(context: Context): Double = bands.mono?.let { DjTropicalEar.listen(context, it, bands.monoMs) } ?: -1.0
    }

    /** The first 90 s of a song, or its last ones when [durationMs] is given; null when they are not there. [soon] (row 2421): only its levels, somebody waits, for as long as [going]. */
    fun proSide(context: Context, s: Source, durationMs: Long = 0L, soon: Boolean = false, going: () -> Boolean = { true }): Side? {
        val tail = durationMs > 0L
        val r = decode(context, s, if (tail) DjAudioProbe.Mode.TAIL else DjAudioProbe.Mode.INTRO, durationMs, pro = true, soon = soon, going = going) ?: return null
        val bass = r.result.bassDb ?: return null
        val all = r.result.allDb ?: return null
        val high = r.result.highDb ?: return null
        if (bass.size < (if (tail) PRO_HOPS - 100 else PRO_HEAD_HOPS)) return null
        val endMs = r.startMs + r.result.measuredMs - r.result.endAfterLastHopMs // of the last hop kept
        val fromMs = if (tail) endMs - bass.size * r.result.hopMs else r.startMs
        return Side(DjSections.Bands(all, bass, high, r.result.hopMs, r.mono, monoMs = fromMs - r.startMs, heard = if (soon) null else r.heard(context, tail)), fromMs, hiRes = r.result.floatInput || r.result.sampleRate > 48_000)
    }

    /** Row 2403: what is not compressed (WAV) has no decoder: asked for float, its samples were read two at a time, at twice its tempo. */
    internal fun givesFloat(mime: String): Boolean = mime != MediaFormat.MIMETYPE_AUDIO_RAW

    private fun length(s: Source): Long = s.cache?.let { ContentMetadata.getContentLength(it.getContentMetadata(s.key)) }?.takeIf { it > 0L } ?: s.fill?.size ?: -1L

    /** How many bytes are there in a row from [position]. */
    private fun cachedFrom(s: Source, position: Long): Long =
        s.cache?.getCachedLength(s.key, position, Long.MAX_VALUE - position)?.coerceAtLeast(0L) ?: 0L

    private fun decode(context: Context, s: Source, mode: DjAudioProbe.Mode, durationMs: Long, pro: Boolean = false, key: DjKey? = null, aroundMs: Long = -1L, soon: Boolean = false, going: () -> Boolean = { true }): Reading? {
        val tailMs = if (pro) PRO_TAIL_MS else TAIL_MS
        val mono = if (key != null) null else DjMono(if (aroundMs >= 0L) AROUND_MS / 1_000.0 else if (mode == DjAudioProbe.Mode.TAIL) tailMs / 1_000.0 + 1.0 else if (pro) DjSections.SECS.toDouble() else DjAudioProbe.INTRO_BEAT_HOPS / 100.0)
        val fromMs = if (aroundMs >= 0L) aroundMs else if (mode == DjAudioProbe.Mode.TAIL) (durationMs - tailMs).coerceAtLeast(0L) else 0L
        val bytes = s.remote ?: s.cache?.let { CachedBytes(it, s.key, length(s), s.fill) }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (bytes != null) extractor.setDataSource(bytes) else extractor.setDataSource(context, s.uri ?: return null, null)
            val track = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            // A seek inside an MP3 is a guess at its bit rate: the time it lands on is not to be trusted. It is read from its start.
            if (fromMs > 0L && mime != MediaFormat.MIMETYPE_AUDIO_MPEG) {
                extractor.seekTo(fromMs * 1_000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }
            // As playback asks for it: a decoder that has float gives float, and the song is on the float route (row 1479).
            if (givesFloat(mime)) format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var encoding = AudioFormat.ENCODING_PCM_16BIT
            val probe = (if (pro) DjAudioProbe(introHops = PRO_HOPS, tailHops = PRO_HOPS) else if (aroundMs >= 0L) DjAudioProbe(introHops = (AROUND_MS / DjAudioProbe.HOP_MS).toInt()) else DjAudioProbe()).apply { arm(mode, withBeats = true) }
            var startUs = -1L // the first sample the probe hears; from there on its samples are counted, as playback does
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val deadline = SystemClock.elapsedRealtime() + if (aroundMs >= 0L) AROUND_DEADLINE_MS else if (soon) SOON_MS else DEADLINE_MS
            while (SystemClock.elapsedRealtime() < deadline && going()) {
                // Row 2427: as many packets as the decoder takes, and not one at a time: each waited for the one before to come out.
                var gave = false
                while (!inputDone && going()) {
                    val inIndex = decoder.dequeueInputBuffer(0L)
                    if (inIndex < 0) break
                    gave = true
                    val input = decoder.getInputBuffer(inIndex) ?: return null
                    val size = extractor.readSampleData(input, 0)
                    if (size < 0) {
                        decoder.queueInputBuffer(inIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val outIndex = decoder.dequeueOutputBuffer(info, if (gave) 0L else TIMEOUT_US)
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val out = decoder.outputFormat
                    sampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    encoding = if (out.containsKey(MediaFormat.KEY_PCM_ENCODING)) out.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    else AudioFormat.ENCODING_PCM_16BIT
                    if (encoding != AudioFormat.ENCODING_PCM_16BIT && encoding != AudioFormat.ENCODING_PCM_FLOAT) return null
                }
                if (outIndex < 0) continue
                val output = decoder.getOutputBuffer(outIndex)
                if (output != null && info.size > 0 && info.presentationTimeUs >= fromMs * 1_000L) {
                    if (startUs < 0L) startUs = info.presentationTimeUs
                    val block = output.duplicate().order(java.nio.ByteOrder.nativeOrder())
                    block.position(info.offset)
                    block.limit(info.offset + info.size)
                    probe.feed(block, encoding == AudioFormat.ENCODING_PCM_FLOAT, channels, sampleRate)
                    key?.feed(block, encoding == AudioFormat.ENCODING_PCM_FLOAT, channels, sampleRate) // row 2366
                    mono?.feed(block, encoding == AudioFormat.ENCODING_PCM_FLOAT, channels, sampleRate) // rows 2391, 2401
                }
                decoder.releaseOutputBuffer(outIndex, false)
                val ended = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                if (ended && mode == DjAudioProbe.Mode.TAIL) probe.onEndOfStream()
                if (ended && mode == DjAudioProbe.Mode.INTRO) probe.endIntro()
                if (ended || startUs >= 0L && !probe.wants()) break
            }
            if (soon && mode == DjAudioProbe.Mode.INTRO) probe.endIntro()
            val r = probe.result?.takeIf { it.final } ?: return null
            // A last minute that stopped short (bytes that went missing meanwhile) is not the song's end.
            if (mode == DjAudioProbe.Mode.TAIL && r.measuredMs < minOf(tailMs, durationMs) - 5_000L) return null
            val bass = r.bassDb ?: return null
            if (bass.size < DjBeatAnalysis.MIN_HOPS) return null
            return Reading(r, null, startUs / 1_000.0, mono, s.key)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            runCatching { bytes?.close() }
        }
    }

    /** What the cache holds of a song, with an end where it stops: a song still being downloaded is read as far as it goes. */
    private class CachedBytes(private val cache: Cache, private val key: String, private val length: Long, private val fill: RemoteBytes?) : MediaDataSource() {
        private val inner = WaveSeekDecoder.CacheMediaDataSource(cache, key, if (length > 0L) length else Long.MAX_VALUE)

        override fun getSize(): Long = if (length > 0L) length else -1L

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (size <= 0) return 0
            val there = cache.getCachedLength(key, position, size.toLong())
            if (there <= 0L) return fill?.readAt(position, buffer, offset, size) ?: -1
            return inner.readAt(position, buffer, offset, minOf(size.toLong(), there).toInt())
        }

        override fun close() = inner.close()
    }
}

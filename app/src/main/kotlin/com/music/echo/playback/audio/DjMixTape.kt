package iad1tya.echo.music.playback.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Row 2404: the last mix of the DJ as it was heard, kept on the device as one WAV ([file]) that leaves it only when the person
 * shares the log. Each player's audio is taken where it enters its AudioTrack ([DjTapeOutput]: effects, equalizer and speed are in
 * it), with where the track was heard at each moment and its volume; once the mix is over the songs are put together from that.
 * Nothing is taken outside a mix. The audio threads only copy what they write; files and sums are made on a thread of its own.
 */
class DjMixTape(
    private val dir: File,
    val file: File,
    private val clockNs: () -> Long = System::nanoTime,
    private val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "dj-mix-tape").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    },
    private val onSaved: (seconds: Double, songs: Int) -> Unit = { _, _ -> },
) {
    /** One song of a take, from one start of its audio track to the next. What is heard at [rate], kept at [rate] / [step]. */
    class Song(val file: File, val rate: Int, val step: Int, val firstFrame: Long, volume: Float, atNs: Long) {
        private val points = ArrayList<LongArray>() // when (ns), and the frame of the track heard then
        private val volumes = arrayListOf(atNs to volume)

        /** When its audio track was let go: what it had not played yet was never heard. */
        @Volatile var endNs = Long.MAX_VALUE
            private set

        fun cut(atNs: Long) {
            endNs = minOf(endNs, atNs)
        }

        @Synchronized
        fun heard(atNs: Long, frame: Long) {
            points += longArrayOf(atNs, frame)
        }

        @Synchronized
        fun volume(atNs: Long, volume: Float) {
            if (volumes.last().second != volume) volumes += atNs to volume
        }

        @Synchronized
        fun points(): List<LongArray> = points.toList()

        @Synchronized
        fun volumes(): List<Pair<Long, Float>> = volumes.toList()
    }

    inner class Take internal constructor(val startedNs: Long) {
        internal val songs = ArrayList<Pair<Song, Writer>>() // worker only
        internal var over = false // worker only
        @Volatile internal var mixedNs: Long? = null // null until the mix begins
        internal val waiting = AtomicInteger()
        @Volatile internal var broken = false
    }

    @Volatile
    private var take: Take? = null
    private var count = 0

    /** The take going on, for the audio threads; one that has gone on for too long is no mix. */
    fun current(): Take? {
        val t = take ?: return null
        if (t.broken || clockNs() - t.startedNs > LONGEST_NS) {
            drop(t)
            return null
        }
        return t
    }

    /** A second song is being made ready: what sounds is kept from here on. */
    @Synchronized
    fun start() {
        take?.let { end(it) }
        val t = Take(clockNs())
        take = t
        worker.schedule({ synchronized(this) { if (take === t) end(t) } }, LONGEST_NS, TimeUnit.NANOSECONDS) // also while nothing plays
    }

    /** The mix begins. */
    @Synchronized
    fun mixing() {
        val t = take ?: return
        if (t.mixedNs == null) t.mixedNs = clockNs()
    }

    /** The mix is over: the new song is kept for a moment more. One that never began leaves the last one as it was. */
    @Synchronized
    fun over() {
        val t = take ?: return
        if (t.mixedNs == null) return drop(t)
        worker.schedule({ synchronized(this) { if (take === t) end(t) } }, AFTER_S, TimeUnit.SECONDS)
    }

    /** The song made ready will not sound after all. */
    @Synchronized
    fun discard() {
        take?.takeIf { it.mixedNs == null }?.let { drop(it) }
    }

    private fun end(t: Take) {
        val mixedNs = t.mixedNs
        if (mixedNs == null) drop(t) else save(t, mixedNs, clockNs())
    }

    @Synchronized
    private fun drop(t: Take) {
        if (take === t) take = null
        worker.execute { clear(t) }
    }

    private fun save(t: Take, mixedNs: Long, endNs: Long) {
        take = null
        worker.execute {
            val made = File(dir, "mix.tmp")
            runCatching {
                t.songs.forEach { it.second.close() }
                if (t.broken) return@runCatching
                val songs = t.songs.map { it.first }
                val seconds = DjTapeMix.write(songs, mixedNs - BEFORE_NS, endNs, made)
                if (seconds > 0.0) {
                    file.parentFile?.mkdirs()
                    file.delete()
                    if (made.renameTo(file) || made.copyTo(file, overwrite = true).exists()) onSaved(seconds, songs.size)
                }
            }
            made.delete()
            clear(t)
        }
    }

    private fun clear(t: Take) {
        t.songs.forEach { (song, writer) ->
            runCatching { writer.close() }
            song.file.delete()
        }
        t.songs.clear()
        t.over = true
    }

    /** Audio thread: a song begins to be kept. */
    fun song(t: Take, rate: Int, channels: Int, isFloat: Boolean, firstFrame: Long, volume: Float): Feed {
        val n = synchronized(this) { count++ }
        val song = Song(File(dir, "song-$n.raw"), rate, maxOf(1, (rate + KEPT_RATE - 1) / KEPT_RATE), firstFrame, volume, clockNs())
        val writer = Writer(song, channels, isFloat)
        worker.execute { if (t.over) writer.close() else t.songs += song to writer }
        return Feed(t, song, writer)
    }

    /** What the audio thread of one player holds while its song is kept. */
    inner class Feed internal constructor(val take: Take, val song: Song, private val writer: Writer) {
        /** What [buffer] holds between [from] and [to], copied. */
        fun wrote(buffer: ByteBuffer, from: Int, to: Int) {
            if (to <= from || take.broken) return
            if (take.waiting.get() > MOST_WAITING) { // the storage does not keep up: better none than one with holes
                take.broken = true
                return
            }
            val copy = ByteArray(to - from)
            buffer.duplicate().apply { limit(to); position(from) }.get(copy)
            take.waiting.incrementAndGet()
            worker.execute {
                take.waiting.decrementAndGet()
                if (!take.broken) runCatching { writer.write(copy) }.onFailure { take.broken = true }
            }
        }
    }

    /** Worker only: to two channels of 16 bits, every [Song.step] frames made one. */
    class Writer(private val song: Song, private val channels: Int, private val isFloat: Boolean) {
        private var out: BufferedOutputStream? = null
        private var closed = false
        private var left = 0.0
        private var right = 0.0
        private var held = 0

        fun write(bytes: ByteArray) {
            if (closed) return
            val o = out ?: run { song.file.parentFile?.mkdirs(); song.file.outputStream().buffered(1 shl 16) }.also { out = it }
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            val size = if (isFloat) 4 else 2
            fun sample(at: Int) = if (isFloat) b.getFloat(at).let { if (it.isFinite()) it.toDouble() else 0.0 } else b.getShort(at) / 32768.0
            var at = 0
            while (at + size * channels <= bytes.size) {
                left += sample(at)
                right += sample(if (channels > 1) at + size else at)
                at += size * channels
                if (++held == song.step) {
                    for (v in doubleArrayOf(left / held, right / held)) {
                        val s = (v * 32767.0).roundToInt().coerceIn(-32768, 32767)
                        o.write(s)
                        o.write(s shr 8)
                    }
                    left = 0.0
                    right = 0.0
                    held = 0
                }
            }
        }

        fun close() {
            closed = true
            out?.close()
            out = null
        }
    }

    companion object {
        const val FILE_NAME = "aura-ultima-mezcla-dj.wav"
        private const val KEPT_RATE = 48_000
        private const val BEFORE_NS = 8_000_000_000L
        private const val AFTER_S = 6L
        private const val LONGEST_NS = 240_000_000_000L
        private const val MOST_WAITING = 400
    }
}

/** Row 2404: the songs of a take put together as they were heard. */
object DjTapeMix {
    const val RATE = 44_100

    /** Frames from [frame] on are heard [atNs] + their time in the song. */
    class Run(val frame: Long, val offsetNs: Double)

    /**
     * When each part of a song was heard. Between two stops a track plays evenly, so the many readings of its position (each a few
     * ms off) give one start, their median. A track is only ever later than it was: an earlier reading after a later one says the
     * first ones, taken before the system knew how late it sounds, were wrong.
     */
    fun runs(points: List<LongArray>, rate: Int): List<Run> {
        val runs = ArrayList<Pair<Long, ArrayList<Double>>>()
        val odd = ArrayList<Pair<Long, Double>>()
        fun median(l: List<Double>) = l.sorted()[l.size / 2]
        var last: LongArray? = null
        for (p in points) {
            val before = last
            last = p
            if (before == null) continue
            val moved = (p[1] - before[1]) * 1e9 / rate
            val went = (p[0] - before[0]).toDouble()
            if (went <= 0 || moved < went * 0.5) continue // it stands still
            val offset = p[0] - p[1] * 1e9 / rate
            val run = runs.lastOrNull()
            if (run == null) {
                runs += p[1] to arrayListOf(offset)
                continue
            }
            if (abs(offset - median(run.second.takeLast(NEAR))) <= JUMP_NS) {
                run.second += offset
                odd.clear()
                continue
            }
            odd += p[1] to offset
            if (odd.size < SURE) continue
            val now = odd.map { it.second }
            if (median(now) < median(run.second)) {
                run.second.clear()
                run.second += now
            } else {
                runs += odd.first().first to ArrayList(now)
            }
            odd.clear()
        }
        return runs.map { Run(it.first, median(it.second)) }
    }

    /** Writes what was heard between the two moments to [out]. Answers how many seconds it lasts, 0 if nothing was. */
    fun write(songs: List<DjMixTape.Song>, fromNs: Long, toNs: Long, out: File): Double {
        val parts = ArrayList<Part>()
        try {
            for (song in songs) {
                if (song.file.length() == 0L) continue
                val runs = runs(song.points(), song.rate)
                if (runs.isNotEmpty()) parts += Part(song, runs)
            }
            val start = maxOf(fromNs, parts.minOfOrNull { it.startNs } ?: return 0.0)
            val frames = ((toNs - start) / 1e9 * RATE).toLong()
            if (frames <= 0) return 0.0
            out.parentFile?.mkdirs()
            out.outputStream().buffered(1 shl 16).use { o ->
                o.write(header(frames))
                val left = DoubleArray(RATE)
                val right = DoubleArray(RATE)
                val bytes = ByteArray(RATE * 4)
                var at = 0L
                while (at < frames) {
                    val n = minOf(RATE.toLong(), frames - at).toInt()
                    left.fill(0.0)
                    right.fill(0.0)
                    parts.forEach { it.add(start + at * 1e9 / RATE, n, left, right) }
                    for (i in 0 until n) {
                        val l = (left[i] * 32767.0).roundToInt().coerceIn(-32768, 32767)
                        val r = (right[i] * 32767.0).roundToInt().coerceIn(-32768, 32767)
                        bytes[4 * i] = l.toByte()
                        bytes[4 * i + 1] = (l shr 8).toByte()
                        bytes[4 * i + 2] = r.toByte()
                        bytes[4 * i + 3] = (r shr 8).toByte()
                    }
                    o.write(bytes, 0, 4 * n)
                    at += n
                }
            }
            return frames.toDouble() / RATE
        } finally {
            parts.forEach { it.close() }
        }
    }

    private class Part(private val song: DjMixTape.Song, private val runs: List<Run>) {
        private val raw = RandomAccessFile(song.file, "r")
        private val kept = song.file.length() / 4
        private val keptRate = song.rate.toDouble() / song.step
        private val volumes = song.volumes()
        /** The first run goes back to the first frame kept: its first readings are not among the steady ones. */
        private val firstOf = runs.mapIndexed { i, r -> if (i == 0) song.firstFrame else r.frame }
        val startNs: Long = (runs.first().offsetNs + song.firstFrame * 1e9 / song.rate).toLong()

        fun add(fromNs: Double, n: Int, left: DoubleArray, right: DoubleArray) {
            val stepNs = 1e9 / RATE
            val heard = Math.ceil((song.endNs - fromNs) / stepNs).coerceIn(0.0, n.toDouble()).toInt()
            runs.forEachIndexed { k, run ->
                val first = (firstOf[k] - song.firstFrame).toDouble() / song.step
                val end = (firstOf.getOrNull(k + 1)?.let { (it - song.firstFrame).toDouble() / song.step } ?: kept.toDouble()).coerceAtMost(kept - 1.0)
                fun place(i: Int) = ((fromNs + i * stepNs - run.offsetNs) / 1e9 * song.rate - song.firstFrame) / song.step
                val perStep = keptRate / RATE
                val a = Math.ceil((first - place(0)) / perStep).coerceIn(0.0, n.toDouble()).toInt()
                val b = minOf(heard, Math.ceil((end - place(0)) / perStep).coerceIn(0.0, n.toDouble()).toInt())
                if (b <= a) return@forEachIndexed
                val base = place(a).toLong().coerceAtLeast(0)
                val count = (place(b - 1).toLong() + 2 - base).coerceAtMost(kept - base).toInt()
                if (count < 2) return@forEachIndexed
                val bytes = ByteArray(count * 4)
                raw.seek(base * 4)
                raw.readFully(bytes)
                val s = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val gain = Gain(fromNs + a * stepNs)
                for (i in a until b) {
                    val x = place(i) - base
                    val j = x.toInt().coerceIn(0, count - 2)
                    val f = (x - j).coerceIn(0.0, 1.0)
                    val g = gain.at(fromNs + i * stepNs) / 32767.0
                    left[i] += (s[2 * j] * (1 - f) + s[2 * j + 2] * f) * g
                    right[i] += (s[2 * j + 1] * (1 - f) + s[2 * j + 3] * f) * g
                }
            }
        }

        /** The volume at each moment, gone to over [GLIDE_NS] as the system does. */
        private inner class Gain(atNs: Double) {
            private var k = volumes.indexOfLast { it.first <= atNs }.coerceAtLeast(0)

            fun at(ns: Double): Double {
                while (k + 1 < volumes.size && volumes[k + 1].first <= ns) k++
                val now = volumes[k].second.toDouble()
                if (k == 0) return now
                val share = ((ns - volumes[k].first) / GLIDE_NS).coerceIn(0.0, 1.0)
                val old = volumes[k - 1].second
                return old + (now - old) * share
            }
        }

        fun close() = raw.close()
    }

    private fun header(frames: Long): ByteArray {
        val size = (frames * 4).toInt()
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16)
            .put("data".toByteArray()).putInt(size).array()
    }

    private const val GLIDE_NS = 20_000_000.0
    private const val JUMP_NS = 40_000_000.0
    private const val SURE = 5
    private const val NEAR = 51
}

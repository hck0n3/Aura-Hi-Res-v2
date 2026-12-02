package iad1tya.echo.music.karaoke

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * One channel of samples the length of a song. Owner 2026-12-02 (Galaxy Z Fold7, beta32: «siempre me sigue diciendo que no
 * hay memoria cuando te pedí que usara todo el poder del celular»): Android caps the Java heap of ONE app (512 MB on the
 * Fold7 with largeHeap) whatever RAM the phone has, and a song held four or five times over in FloatArrays (decoded, at
 * 44.1 kHz, the instrumental) plus the app itself did not fit. [OffHeap] keeps a song's samples in direct memory — the
 * phone's RAM, outside that cap — and only one piece at a time comes onto the heap for the model.
 */
internal interface SongChannel {
    val size: Int
    operator fun get(i: Int): Float
    operator fun set(i: Int, v: Float)

    /** Samples [from] until [to] as a new heap array (one piece for the model). */
    fun read(from: Int, to: Int): FloatArray

    /** Writes [count] samples of [src], from its [srcOffset], at [at]. */
    fun write(at: Int, src: FloatArray, srcOffset: Int, count: Int)

    class OnHeap(val array: FloatArray) : SongChannel {
        override val size: Int get() = array.size
        override fun get(i: Int): Float = array[i]
        override fun set(i: Int, v: Float) { array[i] = v }
        override fun read(from: Int, to: Int): FloatArray = array.copyOfRange(from, to)
        override fun write(at: Int, src: FloatArray, srcOffset: Int, count: Int) { System.arraycopy(src, srcOffset, array, at, count) }
    }

    /** Direct memory: allocateDirect is not counted against the Java heap cap. Single-threaded use only. */
    class OffHeap(override val size: Int, private val buffer: FloatBuffer = direct(size)) : SongChannel {
        init { require(buffer.capacity() >= size) }

        /** Room for [capacity] samples, of which the first [size] are this song (a decoder's buffer, kept as it is). */
        companion object {
            fun direct(capacity: Int): FloatBuffer =
                ByteBuffer.allocateDirect(capacity.coerceAtLeast(1) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        }

        override fun get(i: Int): Float = buffer.get(i)
        override fun set(i: Int, v: Float) { buffer.put(i, v) }
        override fun read(from: Int, to: Int): FloatArray {
            val out = FloatArray(to - from)
            buffer.position(from)
            buffer.get(out)
            return out
        }
        override fun write(at: Int, src: FloatArray, srcOffset: Int, count: Int) {
            buffer.position(at)
            buffer.put(src, srcOffset, count)
        }
    }
}

/** The heap version (tests, and anything small): the same separation over plain arrays. */
internal fun separateInSegments(
    left: FloatArray,
    right: FloatArray,
    segmentFrames: Int,
    marginFrames: Int,
    fadeFrames: Int,
    cancelled: () -> Boolean,
    progress: (done: Int, total: Int) -> Unit,
    onFinal: (outL: FloatArray, outR: FloatArray, finalUntil: Int) -> Unit = { _, _, _ -> },
    separate: (FloatArray, FloatArray) -> Pair<FloatArray, FloatArray>,
): Pair<FloatArray, FloatArray> {
    require(left.size == right.size) { "channels differ" }
    val outL = SongChannel.OnHeap(FloatArray(left.size))
    val outR = SongChannel.OnHeap(FloatArray(left.size))
    separateInSegments(
        SongChannel.OnHeap(left), SongChannel.OnHeap(right), outL, outR, segmentFrames, marginFrames, fadeFrames, cancelled,
        progress, onFinal = { _, _, finalUntil -> onFinal(outL.array, outR.array, finalUntil) }, separate = separate,
    )
    return outL.array to outR.array
}

/**
 * Owner 2026-12-02 (Galaxy Z Fold7: «me dice que el dispositivo no tiene suficiente memoria»): the separator holds about nine
 * arrays the length of what it is given, so a whole 4-minute song needed ~400 MB of the app's heap — more than Android lets
 * one app have. The song is separated in [segmentFrames] pieces instead, each with [marginFrames] of the song on both sides
 * so the model hears the context (its own chunks are ~6 s), and joined with a [fadeFrames] crossfade at every seam. The
 * separator's memory is then bounded by the piece, not the song. Pure: no Android, tested on the JVM.
 */
internal fun separateInSegments(
    left: SongChannel,
    right: SongChannel,
    outL: SongChannel,
    outR: SongChannel,
    segmentFrames: Int,
    marginFrames: Int,
    fadeFrames: Int,
    cancelled: () -> Boolean,
    progress: (done: Int, total: Int) -> Unit,
    /**
     * After each piece, with the output it gave: frames before the returned index will not change again (the next piece
     * only blends into the last [fadeFrames] before its start), so they can already be played.
     */
    onFinal: (outL: SongChannel, outR: SongChannel, finalUntil: Int) -> Unit = { _, _, _ -> },
    separate: (FloatArray, FloatArray) -> Pair<FloatArray, FloatArray>,
) {
    require(left.size == right.size && outL.size == left.size && outR.size == left.size) { "channels differ" }
    require(segmentFrames > 0 && marginFrames >= fadeFrames && fadeFrames >= 0)
    val n = left.size
    if (n == 0) return
    val total = (n + segmentFrames - 1) / segmentFrames
    var index = 0
    var start = 0
    while (start < n) {
        if (cancelled()) throw KaraokeCancelled()
        val end = minOf(n, start + segmentFrames)
        val from = maxOf(0, start - marginFrames)
        val to = minOf(n, end + marginFrames)
        val (sepL, sepR) = separate(left.read(from, to), right.read(from, to))
        // The seam: the last [fadeFrames] before [start] blend from the previous piece into this one.
        val fadeStart = if (start == 0) start else maxOf(from, start - fadeFrames)
        for (i in fadeStart until start) {
            val v = i - from
            val a = (i - fadeStart + 1).toFloat() / (start - fadeStart + 1)
            outL[i] = outL[i] * (1f - a) + sepL[v] * a
            outR[i] = outR[i] * (1f - a) + sepR[v] * a
        }
        outL.write(start, sepL, start - from, end - start)
        outR.write(start, sepR, start - from, end - start)
        index++
        progress(index, total)
        onFinal(outL, outR, if (end == n) n else end - fadeFrames)
        start = end
    }
}

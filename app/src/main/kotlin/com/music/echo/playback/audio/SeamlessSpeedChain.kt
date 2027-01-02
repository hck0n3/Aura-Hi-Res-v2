package iad1tya.echo.music.playback.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Row 2430: media3's own [chain] (its last processor is the one that stretches, Sonic), with no jump in the sound where the speed
 * changes. What is played, and how long it lasts, stays media3's.
 */
@OptIn(UnstableApi::class)
class SeamlessSpeedChain(private val chain: AudioProcessorChain) : AudioProcessorChain by chain {
    private val own = chain.audioProcessors
    private val seam = SpeedSeamAudioProcessor(own.last())
    private val processors = own.copyOf().also { it[it.lastIndex] = seam }

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        seam.samePitch = playbackParameters.pitch == 1f
        return chain.applyPlaybackParameters(playbackParameters)
    }
}

/**
 * To change the speed, DefaultAudioSink ends the stream of every processor and starts it again. At that end [stretcher] makes up the
 * sound it still owes out of silence, and it stops anywhere in the wave, while the next one starts on the very next sample of the song:
 * a click each time, and a mix changes the speed a dozen times. Here that last bit is the song itself, as it came in, faded in from the
 * stretched sound where the two waves agree best: it ends on the sample before the one that follows.
 *
 * Playback thread only.
 */
@OptIn(UnstableApi::class)
internal class SpeedSeamAudioProcessor(private val stretcher: AudioProcessor) : AudioProcessor {
    /** With another pitch the song as it came in is not what is heard: nothing is joined. */
    var samePitch = true

    private var pending = AudioProcessor.AudioFormat.NOT_SET
    private var format = AudioProcessor.AudioFormat.NOT_SET
    private var channels = 0
    private var joins = false
    private var ending = false
    private var joined = false

    /** The last of the song that came in, as a ring of frames. */
    private var past = ShortArray(0)
    private var pastFrames = 0
    private var came = 0L // since [past] was last emptied
    private var cameSinceFlush = 0L

    /** What the stretcher gave and is still held, in samples. */
    private var held = ShortArray(0)
    private var heldCount = 0
    private var gaveInAll = 0L // frames
    private var gave = 0L // of them, before the end was asked for

    /** How many frames the last joins were longer than they should, so they add up to nothing. */
    private var owed = 0

    private var output: ByteBuffer = AudioProcessor.EMPTY_BUFFER
    private var buffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        pending = inputAudioFormat
        return stretcher.configure(inputAudioFormat)
    }

    override fun isActive(): Boolean = stretcher.isActive

    override fun getDurationAfterProcessorApplied(durationUs: Long): Long = stretcher.getDurationAfterProcessorApplied(durationUs)

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (joins) remember(inputBuffer)
        stretcher.queueInput(inputBuffer)
    }

    override fun queueEndOfStream() {
        if (ending) return // media3 asks again at every turn until it is over
        if (joins) {
            take()
            gave = gaveInAll
        }
        ending = true
        stretcher.queueEndOfStream()
    }

    override fun getOutput(): ByteBuffer {
        if (!joins) return stretcher.output
        if (output.hasRemaining()) return output
        take()
        if (!ending) return emit(heldCount - frames(FADE_MS) * channels)
        if (stretcher.isEnded && !joined) {
            joined = true
            join()
        }
        return if (joined) emit(heldCount) else AudioProcessor.EMPTY_BUFFER
    }

    override fun isEnded(): Boolean =
        stretcher.isEnded && (!joins || ending && joined && heldCount == 0 && !output.hasRemaining())

    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) {
        val goesOn = ending && joins && pending == format
        stretcher.flush(streamMetadata)
        format = pending
        channels = format.channelCount
        joins = stretcher.isActive && samePitch && format.encoding == C.ENCODING_PCM_16BIT && channels > 0
        ending = false
        joined = false
        heldCount = 0
        gave = 0L
        gaveInAll = 0L
        cameSinceFlush = 0L
        output = AudioProcessor.EMPTY_BUFFER
        if (joins) {
            pastFrames = frames(PAST_MS)
            if (past.size != pastFrames * channels) past = ShortArray(pastFrames * channels)
        }
        if (!goesOn || !joins) { // a seek, or the song went by here without coming in
            came = 0L
            owed = 0
        }
    }

    override fun reset() {
        stretcher.reset()
        pending = AudioProcessor.AudioFormat.NOT_SET
        format = AudioProcessor.AudioFormat.NOT_SET
        joins = false
        ending = false
        joined = false
        samePitch = true
        past = ShortArray(0)
        held = ShortArray(0)
        heldCount = 0
        came = 0L
        owed = 0
        output = AudioProcessor.EMPTY_BUFFER
        buffer = AudioProcessor.EMPTY_BUFFER
    }

    private fun frames(ms: Int): Int = format.sampleRate * ms / 1_000

    private fun remember(input: ByteBuffer) {
        val from = input.position()
        val count = input.remaining() / (2 * channels)
        for (f in max(0, count - pastFrames) until count) {
            val at = ((came + f) % pastFrames).toInt() * channels
            for (c in 0 until channels) past[at + c] = input.getShort(from + (f * channels + c) * 2)
        }
        came += count
        cameSinceFlush += count
    }

    /** Sample [c] of the frame that came in [back] frames before the next one (1 is the last one). */
    private fun before(back: Int, c: Int): Short = past[((came - back) % pastFrames).toInt() * channels + c]

    private fun take() {
        while (true) {
            val given = stretcher.output
            val count = given.remaining() / 2
            if (count == 0) return
            if (held.size < heldCount + count) held = held.copyOf(max(heldCount + count, held.size * 2))
            given.asShortBuffer().get(held, heldCount, count)
            given.position(given.limit())
            heldCount += count
            gaveInAll += count / channels
        }
    }

    private fun emit(count: Int): ByteBuffer {
        if (count <= 0) return AudioProcessor.EMPTY_BUFFER
        val bytes = count * 2
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()) else buffer.clear()
        buffer.asShortBuffer().put(held, 0, count)
        buffer.limit(bytes)
        System.arraycopy(held, count, held, 0, heldCount - count)
        heldCount -= count
        output = buffer
        return output
    }

    /** What was stretched after the end was asked for is taken away and the song as it came in put in its place. */
    private fun join() {
        val madeUp = (gaveInAll - gave).toInt()
        val clean = heldCount / channels - madeUp
        if (gave == 0L) { // all of it is made up: all that came in since the last change goes as it is
            val all = min(cameSinceFlush, min(came, pastFrames.toLong())).toInt()
            if (all.toLong() == cameSinceFlush) fill(0, all)
            return
        }
        val fade = min(clean, frames(FADE_MS))
        val reach = frames(REACH_MS)
        val most = min(came, pastFrames.toLong()).toInt()
        val asked = madeUp + fade // as long as what it takes the place of
        val low = max(fade, asked - owed - reach)
        val high = min(most, asked - owed + reach)
        if (fade <= 0 || low > high) return
        val start = clean - fade
        val length = bestLength(start, fade, low, high)
        owed += length - asked
        val need = (start + length) * channels
        if (held.size < need) held = held.copyOf(need)
        for (f in 0 until fade) {
            val share = 0.5 - 0.5 * cos(PI * (f + 0.5) / fade)
            for (c in 0 until channels) {
                val at = (start + f) * channels + c
                held[at] = (held[at] * (1.0 - share) + before(length - f, c) * share).toInt().toShort()
            }
        }
        fill(start + fade, length - fade)
    }

    /** The last [count] frames that came in, from the frame [at] of what is held, which ends with them. */
    private fun fill(at: Int, count: Int) {
        val need = (at + count) * channels
        if (held.size < need) held = held.copyOf(need)
        for (f in 0 until count) for (c in 0 until channels) held[(at + f) * channels + c] = before(count - f, c)
        heldCount = need
    }

    /** How many of the last frames that came in begin most like the [fade] held ones from [start]. */
    private fun bestLength(start: Int, fade: Int, low: Int, high: Int): Int {
        var best = low
        var most = Double.NEGATIVE_INFINITY
        for (length in low..high) {
            var both = 0.0
            var own = 1.0
            for (f in 0 until fade step CORRELATION_STEP) {
                val x = mono { held[(start + f) * channels + it] }
                val y = mono { before(length - f, it) }
                both += x * y
                own += y * y
            }
            val like = both / sqrt(own)
            if (like > most) {
                most = like
                best = length
            }
        }
        return best
    }

    private inline fun mono(sample: (Int) -> Short): Double {
        var sum = 0.0
        for (c in 0 until channels) sum += sample(c)
        return sum
    }

    private companion object {
        /** How long the stretched sound takes to give way to the song as it came in. */
        const val FADE_MS = 10

        /** How far from its place the song may be taken: a whole turn of a wave of 100 Hz, from one side to the other. */
        const val REACH_MS = 5

        /** What the stretcher can owe (two of its longest periods, of 65 Hz, at 0.5) with the fade and the reach. */
        const val PAST_MS = 90

        const val CORRELATION_STEP = 2
    }
}

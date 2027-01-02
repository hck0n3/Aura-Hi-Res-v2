package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2430: the speed of a song changes a dozen times in a DJ mix, with media3's real stretcher, and no change can be heard as a cut. */
class SeamlessSpeedChainTest {
    private val rate = 48_000
    private val down = listOf(1.0, 0.975, 0.951, 0.928, 0.905, 0.883, 0.861, 0.84, 0.82, 0.975, 1.0)

    private fun tone(seconds: Double, vararg hz: Double) = ShortArray((seconds * rate).toInt() * 2) { i ->
        (hz.sumOf { sin(2 * PI * it * (i / 2) / rate) } * 8_000 / hz.size).roundToInt().toShort()
    }

    private class Played(val sound: ShortArray, val changes: List<Int>, val mediaFrames: List<Long>)

    /** As DefaultAudioSink 1.11.2 does it: each speed after the whole chain was drained, then flushed. */
    private fun play(chain: AudioProcessorChain, song: ShortArray, speeds: List<Double>, pitch: Float = 1f, first: AudioProcessor? = null): Played {
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(listOfNotNull(first) + chain.audioProcessors))
        pipeline.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        val out = ArrayList<Short>()
        fun drain() {
            while (true) {
                val b = pipeline.output
                if (!b.hasRemaining()) return
                while (b.hasRemaining()) out.add(b.short)
            }
        }
        val changes = ArrayList<Int>()
        val media = ArrayList<Long>()
        val part = song.size / 2 / speeds.size
        speeds.forEachIndexed { n, speed ->
            if (n > 0 && pipeline.isOperational) {
                pipeline.queueEndOfStream()
                var turns = 0
                while (!pipeline.isEnded) { drain(); check(turns++ < 1_000) { "never ends" } }
            }
            if (n > 0) changes.add(out.size / 2)
            chain.applyPlaybackParameters(PlaybackParameters(speed.toFloat(), pitch))
            pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
            var at = n * part
            while (at < (n + 1) * part) {
                val frames = minOf(1_024, (n + 1) * part - at)
                val b = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.nativeOrder())
                for (i in at * 2 until (at + frames) * 2) b.putShort(song[i])
                b.flip()
                if (!pipeline.isOperational) while (b.hasRemaining()) out.add(b.short)
                while (b.hasRemaining()) { pipeline.queueInput(b); drain() }
                at += frames
            }
            media.add((n + 1L) * part)
        }
        if (pipeline.isOperational) { pipeline.queueEndOfStream(); while (!pipeline.isEnded) drain() }
        return Played(out.toShortArray(), changes, media)
    }

    private fun media3() = DefaultAudioSink.DefaultAudioProcessorChain()
    private fun seamless() = SeamlessSpeedChain(media3())

    /** The biggest turn of the left wave, from one sample to the next two, from [from] to [to]. */
    private fun sharpest(s: ShortArray, from: Int, to: Int): Int =
        (maxOf(from, 2) until minOf(to, s.size / 2)).maxOf { abs(s[it * 2] - 2 * s[it * 2 - 2] + s[it * 2 - 4]) }

    @Test
    fun `no jump where the speed changes`() {
        for (hz in listOf(doubleArrayOf(220.0), doubleArrayOf(73.0), doubleArrayOf(110.0, 277.2, 415.3), doubleArrayOf(1_300.0))) {
            val song = tone(11.0, *hz)
            val own = sharpest(song, 0, song.size / 2)
            val was = play(media3(), song, down)
            val now = play(seamless(), song, down)
            assertEquals(was.changes.size, now.changes.size)
            val before = was.changes.maxOf { sharpest(was.sound, it - 2_500, it + 200) }
            val after = now.changes.maxOf { sharpest(now.sound, it - 2_500, it + 200) }
            assertTrue("media3 alone jumps at ${hz.toList()}: $before, the song $own", before > 8 * own || hz[0] > 1_000)
            assertTrue("no jump at ${hz.toList()}: $after, the song $own", after <= 3 * own + 40)
        }
    }

    @Test
    fun `the sound does not sink where the speed changes`() {
        val song = tone(11.0, 220.0)
        val now = play(seamless(), song, down)
        for (at in now.changes) for (from in at - 2_400 until at + 480 step 240) {
            val top = (from until from + 240).maxOf { abs(now.sound[it * 2].toInt()) }
            assertTrue("$top at ${from - at} of a change", top > 7_000)
        }
    }

    @Test
    fun `it lasts what it did`() {
        val song = tone(11.0, 110.0, 277.2, 415.3)
        val was = play(media3(), song, down)
        val now = play(seamless(), song, down)
        was.changes.zip(now.changes).forEach { (a, b) -> assertTrue("$a then $b", abs(a - b) <= rate / 200 + 2) }
        assertTrue(abs(was.sound.size - now.sound.size) / 2 <= rate / 200 + 2)
    }

    @Test
    fun `a song at its own speed is not touched`() {
        val song = tone(2.0, 220.0)
        assertArrayEquals(song, play(seamless(), song, listOf(1.0, 1.0)).sound)
    }

    @Test
    fun `changes one right after another keep the song whole`() {
        val song = tone(0.3, 220.0)
        val now = play(seamless(), song, List(30) { if (it % 2 == 0) 0.9 else 0.92 })
        assertTrue(sharpest(now.sound, 0, now.sound.size / 2) <= 3 * sharpest(song, 0, song.size / 2) + 40)
        assertTrue("${now.sound.size} of ${song.size}", now.sound.size in song.size - 2_000..(song.size / 0.88).toInt())
    }

    /** As TrimmingAudioProcessor with a file that says how much silence it ends with: the last of it only comes once the end is asked for. */
    private class KeepsTheEnd : BaseAudioProcessor() {
        private val kept = ArrayDeque<Byte>()
        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat) = inputAudioFormat
        override fun queueInput(inputBuffer: ByteBuffer) {
            while (inputBuffer.hasRemaining()) kept.add(inputBuffer.get())
            give(kept.size - 2_000 * 4)
        }
        override fun getOutput(): ByteBuffer {
            if (super.isEnded() && kept.isNotEmpty()) give(kept.size)
            return super.getOutput()
        }
        override fun isEnded() = super.isEnded() && kept.isEmpty()
        private fun give(count: Int) {
            if (count <= 0) return
            val b = replaceOutputBuffer(count)
            repeat(count) { b.put(kept.removeFirst()) }
            b.flip()
        }
    }

    @Test
    fun `the same with a file that holds its end back`() {
        val song = tone(5.0, 110.0)
        val speeds = listOf(0.9, 0.95, 0.9, 0.85, 0.82)
        assertArrayEquals(play(seamless(), song, speeds).sound, play(seamless(), song, speeds, first = KeepsTheEnd()).sound)
    }

    @Test
    fun `another pitch is media3's alone`() {
        val song = tone(3.0, 220.0)
        val speeds = listOf(1.0, 0.95, 1.05)
        assertArrayEquals(play(media3(), song, speeds, 1.2f).sound, play(seamless(), song, speeds, 1.2f).sound)
    }

    @Test
    fun `nothing from before a seek comes back`() {
        val chain = seamless()
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        pipeline.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        chain.applyPlaybackParameters(PlaybackParameters(0.9f))
        fun give(value: Short) {
            val b = ByteBuffer.allocateDirect(4_096 * 4).order(ByteOrder.nativeOrder())
            while (b.hasRemaining()) b.putShort(value)
            b.flip()
            pipeline.queueInput(b)
        }
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        give(9_000)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        give(0)
        pipeline.queueEndOfStream()
        while (!pipeline.isEnded) {
            val b = pipeline.output
            while (b.hasRemaining()) assertEquals(0, b.short.toInt())
        }
    }
}

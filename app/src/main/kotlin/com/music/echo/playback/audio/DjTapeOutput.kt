package iad1tya.echo.music.playback.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import java.nio.ByteBuffer

/**
 * Row 2404: the audio track of one player, heard by [DjMixTape]. Everything goes on to the track untouched; what is taken is what the
 * track accepted, where it says it is (asked by the sink itself, never by this) and its volume. Playback thread only.
 */
@OptIn(UnstableApi::class)
class DjTapeOutput(
    output: AudioOutput,
    private val tape: DjMixTape,
    private val rate: Int,
    private val channels: Int,
    private val isFloat: Boolean,
) : ForwardingAudioOutput(output) {
    private val frameBytes = channels * (if (isFloat) 4 else 2)
    private var frames = 0L // accepted since the last flush
    private var volume = 1f
    private var feed: DjMixTape.Feed? = null

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        val from = buffer.position()
        val done = super.write(buffer, encodedAccessUnitCount, presentationTimeUs)
        val to = buffer.position()
        if (to > from) {
            val take = tape.current()
            if (take == null) feed = null
            else if (feed?.take !== take) feed = tape.song(take, rate, channels, isFloat, frames, volume)
            feed?.wrote(buffer, from, to)
            frames += (to - from) / frameBytes
        }
        return done
    }

    override fun getPositionUs(): Long {
        val at = super.getPositionUs()
        feed?.song?.heard(System.nanoTime(), at * rate / 1_000_000L)
        return at
    }

    override fun setVolume(volume: Float) {
        super.setVolume(volume)
        this.volume = volume
        feed?.song?.volume(System.nanoTime(), volume)
    }

    override fun flush() {
        super.flush()
        frames = 0L
        leave()
    }

    override fun release() {
        leave()
        super.release()
    }

    private fun leave() {
        feed?.song?.cut(System.nanoTime())
        feed = null
    }

    /** As the sink makes its own (DefaultAudioSink.Builder.build of media3 1.11.2), with the tracks heard by [tape]. */
    class Provider private constructor(private val own: AudioTrackAudioOutputProvider, private val tape: DjMixTape) :
        ForwardingAudioOutputProvider(own) {
        constructor(context: Context, tape: DjMixTape) : this(AudioTrackAudioOutputProvider.Builder(context).build(), tape)

        val capabilities: AudioCapabilities? get() = own.audioCapabilities

        override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
            val output = super.getAudioOutput(config)
            val isFloat = config.encoding == C.ENCODING_PCM_FLOAT
            val channels = Integer.bitCount(config.channelMask)
            if (config.isOffload || config.isTunneling || channels == 0 || !isFloat && config.encoding != C.ENCODING_PCM_16BIT) return output
            return DjTapeOutput(output, tape, config.sampleRate, channels, isFloat)
        }
    }
}

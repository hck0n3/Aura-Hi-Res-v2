package iad1tya.echo.music.playback.waveseek

import androidx.media3.common.C
import java.nio.ByteBuffer

/**
 * Registry row 1201: the waveform feed of ONE player's audio sink (`MusicService.createRenderersFactory`).
 *
 * The sink wrapper calls [onStreamOffset], [record] and [onFlush] on the playback thread. Nothing here allocates after
 * construction, and [record] returns on its first line unless «Forma de onda» is the selected bar style ([enabled]).
 *
 * MEDIA TIME, read from media3 1.11.1's own bytecode rather than assumed: the renderer adds its stream offset to every
 * timestamp (`BaseRenderer.readSource`) and announces that offset to the sink through `setOutputStreamOffsetUs` when the
 * first output of a new stream is about to be processed (`MediaCodecRenderer.setOutputStreamInfo` →
 * `onOutputStreamOffsetUsChanged` → `MediaCodecAudioRenderer` → `AudioSink.setOutputStreamOffsetUs`).
 * `DefaultAudioSink.setupAudioProcessors` itself computes the media position as `presentationTimeUs - outputStreamOffsetUs`.
 * So here too: media time = pts − the last announced offset.
 *
 * ONE CAPTURE PER STREAM (review 1 of row 1201). The sink is told about every new stream, and only about new streams:
 * `setOutputStreamOffsetUs` is called from `MediaCodecRenderer.setOutputStreamInfo` with a set offset only by
 * `onStreamChanged` (renderer enabled, or the next stream of a gapless run once the old one's output is all processed) and
 * by `onProcessedOutputBuffer` (that queued change reached); `onDisabled` passes TIME_UNSET, which `setOutputStreamInfo`
 * itself filters out (it calls `onOutputStreamOffsetUsChanged` only for a set offset); an in-song seek (`resetPosition` → `onPositionReset`) never calls it. `DecoderAudioRenderer` (extension
 * decoders) does the same from `processFirstSampleOfStream`. So [onStreamOffset] opens a new capture EVERY time, even with
 * the same value: a user skip re-enables the renderer at the same 1e12 offset the first song had, and it must not be read
 * as the same stream. It reaches the sink on the playback thread before the first buffer of its stream, so a capture never
 * holds two songs, whatever the main thread hears about the change, and whenever.
 *
 * TWO captures ([slot]): the newest stream ([current]) and the one before it ([previous]), each numbered ([WaveSeekBins.stream])
 * so the main thread can tell whether they are consecutive. A crossfade uses two players, so each has its own tap.
 */
class WaveSeekTap {

    private val slots = arrayOf(WaveSeekBins(), WaveSeekBins())

    /** Index of the capture being written. Read by the main thread. */
    @Volatile var currentIndex: Int = 0
        private set

    // Playback thread only.
    private var streamOffsetUs = C.TIME_UNSET
    private var lastPtsUs = C.TIME_UNSET
    private var streamSeq = 0L

    fun slot(index: Int): WaveSeekBins = slots[index and 1]

    val current: WaveSeekBins get() = slots[currentIndex]

    val previous: WaveSeekBins get() = slots[1 - currentIndex]

    /**
     * `AudioSink.setOutputStreamOffsetUs` (playback thread): a new stream starts, so a new capture does — always, even when
     * the offset is the same number as before. Tracked even while disabled, so a mid-song switch maps right.
     */
    fun onStreamOffset(offsetUs: Long) {
        streamOffsetUs = offsetUs
        lastPtsUs = C.TIME_UNSET
        startNewCapture()
    }

    /** `AudioSink.flush` / `reset` (playback thread): a seek or a stream change; the next buffer is a new one. */
    fun onFlush() {
        lastPtsUs = C.TIME_UNSET
    }

    /**
     * `AudioSink.handleBuffer` (playback thread), with the sink's INPUT format. The renderer re-offers the same buffer with
     * the same timestamp until the sink has taken all of it, so only the first offer of a timestamp is read, from its start.
     */
    fun record(buffer: ByteBuffer, presentationTimeUs: Long, encoding: Int, sampleRate: Int, channels: Int) {
        if (!enabled) return
        if (streamOffsetUs == C.TIME_UNSET || presentationTimeUs == lastPtsUs) return
        lastPtsUs = presentationTimeUs
        slots[currentIndex].accumulate(
            buffer, buffer.position(), buffer.limit(),
            presentationTimeUs - streamOffsetUs, encoding, sampleRate, channels,
        )
    }

    /** An empty capture is reused for the new stream; a used one becomes [previous] and the other is cleared for it. */
    private fun startNewCapture() {
        streamSeq++
        val cur = slots[currentIndex]
        if (cur.observed == 0 && cur.lastPositionUs == C.TIME_UNSET) {
            cur.stream = streamSeq
            return
        }
        val next = 1 - currentIndex
        slots[next].clear()
        slots[next].stream = streamSeq
        currentIndex = next
    }

    companion object {
        /** True only while «Forma de onda» is the selected bar style (MusicService collects SliderStyleKey into it). */
        @Volatile @JvmStatic var enabled: Boolean = false
    }
}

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
 * TWO captures ([slot]), so the song that just ended survives the first buffers of the next one (gapless: the next song
 * reaches the sink before the player reports the change; the main thread saves the finished one then). A new capture
 * starts when the offset changes (the next song in the same player) or, after the main thread called [markItemChange]
 * (the user picked another song), at the next flush. A crossfade uses two players, so each has its own tap.
 */
class WaveSeekTap {

    private val slots = arrayOf(WaveSeekBins(), WaveSeekBins())

    /** Index of the capture being written. Read by the main thread. */
    @Volatile var currentIndex: Int = 0
        private set

    // Playback thread only.
    private var streamOffsetUs = C.TIME_UNSET
    private var lastPtsUs = C.TIME_UNSET

    @Volatile private var newItemAtNextFlush = false

    fun slot(index: Int): WaveSeekBins = slots[index and 1]

    val current: WaveSeekBins get() = slots[currentIndex]

    val previous: WaveSeekBins get() = slots[1 - currentIndex]

    /** `AudioSink.setOutputStreamOffsetUs` (playback thread). Tracked even while disabled, so a mid-song switch maps right. */
    fun onStreamOffset(offsetUs: Long) {
        if (offsetUs != streamOffsetUs) {
            streamOffsetUs = offsetUs
            startNewCapture()
        }
        lastPtsUs = C.TIME_UNSET
    }

    /** `AudioSink.flush` / `reset` (playback thread): a seek or a stream change; the next buffer is a new one. */
    fun onFlush() {
        lastPtsUs = C.TIME_UNSET
        if (newItemAtNextFlush) {
            newItemAtNextFlush = false
            startNewCapture()
        }
    }

    /** Main thread, on a song change the user made: what the sink plays after its next flush is another song. */
    fun markItemChange() {
        newItemAtNextFlush = true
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

    /** An empty capture is reused as it is; a used one becomes [previous] and the other one is cleared for the new song. */
    private fun startNewCapture() {
        val cur = slots[currentIndex]
        if (cur.observed == 0 && cur.lastPositionUs == C.TIME_UNSET) return
        val next = 1 - currentIndex
        slots[next].clear()
        currentIndex = next
    }

    companion object {
        /** True only while «Forma de onda» is the selected bar style (MusicService collects SliderStyleKey into it). */
        @Volatile @JvmStatic var enabled: Boolean = false
    }
}

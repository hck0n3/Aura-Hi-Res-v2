package iad1tya.echo.music.karaoke

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import timber.log.Timber

/**
 * Plays the song's instrumental in its place, frame for frame, once [KaraokeEngine] has it — first in the chain, so the
 * equalizer and everything after it still shape what is heard (the equalizer itself is not touched).
 *
 * Which song and where: media3 tells every processor at each flush ([AudioProcessor.StreamMetadata]: the timeline, the
 * period and the position the next buffer starts at), and from there each buffer advances the count by its own frames.
 * With the switch off, no instrumental, or a rate the instrumental was not made at, the input goes through unchanged.
 */
class KaraokeAudioProcessor : BaseAudioProcessor() {
    private var mediaId: String? = null
    private var frame = 0L
    private var instrumental: KaraokeCache.Instrumental? = null
    private var seenVersion = -1
    private var reported: String? = null
    private var failed = false
    private var fellBehind = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Without a model on the phone it takes no part in the chain at all (rule 7: no copy per buffer while music plays).
        val supported = KaraokeEngine.armed &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount in 1..2
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        failed = false
        fellBehind = false
        mediaId = mediaIdOf(streamMetadata)
        frame = streamMetadata.positionOffsetUs.coerceAtLeast(0) * inputAudioFormat.sampleRate / 1_000_000L
        seenVersion = -1
        instrumental = null
    }

    private fun mediaIdOf(meta: AudioProcessor.StreamMetadata): String? {
        val uid = meta.periodUid ?: return null
        if (meta.timeline.isEmpty) return null
        return runCatching {
            val period = meta.timeline.getPeriodByUid(uid, Timeline.Period())
            meta.timeline.getWindow(period.windowIndex, Timeline.Window()).mediaItem.mediaId
        }.getOrNull()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Owner 2026-12-02 (beta30: «no me reproduce nada»): media3 also hands an EMPTY buffer (AudioProcessor.EMPTY_BUFFER).
        // replaceOutputBuffer(0) then returns that same shared empty buffer, and put() of a buffer into itself throws
        // («The source buffer is this buffer»): every song failed with a model on the phone, switch on or off. Nothing to
        // pass on, so nothing is written (the same guard as SilenceDetectorAudioProcessor).
        if (!inputBuffer.hasRemaining()) return
        // Owner 2026-12-02: karaoke must never cost the music. Whatever goes wrong in here, the song plays as it is
        // (with its vocals) for the rest of this song, and the next flush tries again.
        if (failed) {
            passThrough(inputBuffer)
            return
        }
        val start = inputBuffer.position()
        try {
            substitute(inputBuffer)
        } catch (e: Throwable) {
            failed = true
            if (reported != null) {
                reported = null
                KaraokeEngine.reportSubstituting(null)
            }
            Timber.tag("Karaoke").w("KARAOKE processor failed id=%s (%s): song plays as it is", mediaId, e.javaClass.simpleName)
            inputBuffer.position(start)
            passThrough(inputBuffer)
        }
    }

    private fun passThrough(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining())
        out.put(inputBuffer)
        out.flip()
    }

    private fun substitute(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val bytesPerSample = if (format.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val channels = format.channelCount
        val frames = inputBuffer.remaining() / (bytesPerSample * channels)
        val version = KaraokeEngine.readyVersion
        if (version != seenVersion) {
            seenVersion = version
            instrumental = KaraokeEngine.instrumentalFor(mediaId, format.sampleRate)
        }
        val inst = instrumental
        val out = replaceOutputBuffer(inputBuffer.remaining())
        // Read once per buffer: an instrumental still being made grows while the song plays.
        val ready = inst?.readyFrames ?: 0
        // If the song catches up with what is made (a phone that slowed down), the vocals come back ONCE and stay until it
        // is all made, instead of coming and going at every piece.
        if (inst != null && reported != null && frame >= ready && ready < inst.frames) fellBehind = true
        if (inst != null && ready >= inst.frames) fellBehind = false
        val substituting = inst != null && frame < ready && !fellBehind && KaraokeEngine.enabled
        val now = if (substituting) mediaId else null
        if (now != reported) {
            reported = now
            KaraokeEngine.reportSubstituting(now)
        }
        if (!substituting) {
            out.put(inputBuffer)
        } else {
            out.order(ByteOrder.nativeOrder())
            for (i in 0 until frames) {
                val at = frame + i
                val l: Float
                val r: Float
                if (at < ready) {
                    l = inst!!.pcm.get((at * 2).toInt()) / 32768f
                    r = inst.pcm.get((at * 2 + 1).toInt()) / 32768f
                } else {
                    // Past what is ready (a few frames of codec tail, or the part still being made): the song's own samples.
                    l = readSample(inputBuffer, format.encoding)
                    r = if (channels == 2) readSample(inputBuffer, format.encoding) else l
                    writeSample(out, format.encoding, l)
                    if (channels == 2) writeSample(out, format.encoding, r)
                    continue
                }
                // Skip the song's own frame.
                inputBuffer.position(inputBuffer.position() + bytesPerSample * channels)
                if (channels == 2) {
                    writeSample(out, format.encoding, l)
                    writeSample(out, format.encoding, r)
                } else {
                    writeSample(out, format.encoding, (l + r) * 0.5f)
                }
            }
        }
        frame += frames
        out.flip()
    }

    private fun readSample(buffer: ByteBuffer, encoding: Int): Float =
        if (encoding == C.ENCODING_PCM_FLOAT) buffer.order(ByteOrder.nativeOrder()).getFloat()
        else buffer.order(ByteOrder.nativeOrder()).getShort() / 32768f

    private fun writeSample(out: ByteBuffer, encoding: Int, v: Float) {
        if (encoding == C.ENCODING_PCM_FLOAT) out.putFloat(v)
        else out.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
    }

    override fun onReset() {
        if (reported != null) {
            reported = null
            KaraokeEngine.reportSubstituting(null)
        }
        failed = false
        fellBehind = false
        mediaId = null
        frame = 0
        instrumental = null
        seenVersion = -1
    }
}

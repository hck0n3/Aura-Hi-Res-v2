package iad1tya.echo.music.karaoke

import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Owner 2026-12-02 (beta30, «no me reproduce nada»): with a karaoke model on the phone every song failed at once with
 * «The source buffer is this buffer». media3 hands the chain an EMPTY buffer too, and the processor copied the shared
 * empty buffer into itself. An empty input must pass through without writing anything.
 */
class KaraokeAudioProcessorTest {
    @Test
    fun `an empty input buffer never throws and gives no output`() {
        val processor = KaraokeAudioProcessor()
        processor.queueInput(AudioProcessor.EMPTY_BUFFER)
        processor.queueInput(AudioProcessor.EMPTY_BUFFER)
        assertFalse(processor.getOutput().hasRemaining())
    }
}

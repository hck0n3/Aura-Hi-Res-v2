package iad1tya.echo.music.playback.waveseek

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Registry row 1201 — the capture on the audio thread: the PCM → slice-peak math (16-bit and float), media time from the
 * stream offset, the two captures per player, and the gates (off unless «Forma de onda» is selected; a re-offered buffer
 * is not read twice; the sink's buffer is never moved).
 */
class WaveSeekCaptureTest {

    @Before fun on() { WaveSeekTap.enabled = true }
    @After fun off() { WaveSeekTap.enabled = false }

    private val rate = 1_000 // 1 kHz keeps the slices small: 250 frames per slice

    private fun pcm16(vararg frames: Short): ByteBuffer {
        val b = ByteBuffer.allocate(frames.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        frames.forEach { b.putShort(it) }
        b.flip()
        return b
    }

    private fun constant16(frames: Int, value: Short): ByteBuffer = pcm16(*ShortArray(frames) { value })

    @Test
    fun `16-bit peaks land in their quarter-second slice`() {
        val bins = WaveSeekBins()
        // 500 frames at 1 kHz = slices 0 and 1; slice 0 peaks at half scale, slice 1 at full scale (negative).
        val frames = ShortArray(500) { i -> if (i < 250) (if (i == 10) 16384 else 100).toShort() else (if (i == 300) -32768 else 50).toShort() }
        val buffer = pcm16(*frames)
        bins.accumulate(buffer, buffer.position(), buffer.limit(), 0L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(2, bins.observed)
        assertEquals(0.5f, WaveSeekBins.level(bins.peaks[0]), 0.01f)
        assertEquals(1f, WaveSeekBins.level(bins.peaks[1]), 0.01f)
        assertEquals(-1f, WaveSeekBins.level(bins.peaks[2]), 0f)
        assertEquals(500_000L, bins.lastPositionUs)
        assertEquals(1, bins.maxBin)
    }

    @Test
    fun `float PCM and several channels take the loudest sample of the frame`() {
        val b = ByteBuffer.allocate(250 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(250) { i -> b.putFloat(0.1f); b.putFloat(if (i == 7) -0.8f else 0.2f) }
        b.flip()
        val bins = WaveSeekBins()
        bins.accumulate(b, 0, b.limit(), 0L, C.ENCODING_PCM_FLOAT, rate, 2)
        assertEquals(0.8f, WaveSeekBins.level(bins.peaks[0]), 0.01f)
    }

    @Test
    fun `the sink's buffer keeps its position, limit and byte order`() {
        val b = ByteBuffer.allocate(100).order(ByteOrder.BIG_ENDIAN)
        b.position(10)
        b.limit(90)
        WaveSeekBins().accumulate(b, 10, 90, 0L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(10, b.position())
        assertEquals(90, b.limit())
        assertEquals(ByteOrder.BIG_ENDIAN, b.order())
    }

    @Test
    fun `encoded or unknown audio is ignored, pre-roll and audio past the grid are dropped`() {
        val bins = WaveSeekBins()
        bins.accumulate(constant16(250, 1000), 0, 500, 0L, C.ENCODING_INVALID, rate, 1)
        assertEquals(0, bins.observed)
        // Starts 1 s before the song: only the second half (from 0) is kept.
        bins.accumulate(constant16(2_000, 1000), 0, 4_000, -1_000_000L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(4, bins.observed)
        assertEquals(3, bins.maxBin)
        val small = WaveSeekBins(capacity = 2)
        small.accumulate(constant16(1_000, 1000), 0, 2_000, 0L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(2, small.observed)
    }

    @Test
    fun `a slice heard twice keeps its loudest moment, and silence still counts as heard`() {
        val bins = WaveSeekBins()
        bins.accumulate(constant16(250, 0), 0, 500, 0L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(1, bins.observed)
        assertEquals(0f, WaveSeekBins.level(bins.peaks[0]), 0f)
        bins.accumulate(constant16(250, 8192), 0, 500, 0L, C.ENCODING_PCM_16BIT, rate, 1)
        bins.accumulate(constant16(250, 100), 0, 500, 0L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(1, bins.observed)
        assertEquals(0.25f, WaveSeekBins.level(bins.peaks[0]), 0.01f)
    }

    // ── The tap ─────────────────────────────────────────────────────────────────────────────────

    private val offset = 1_000_000_000_000L // media3's first renderer offset

    @Test
    fun `nothing is read unless the waveform style is selected`() {
        WaveSeekTap.enabled = false
        val tap = WaveSeekTap()
        tap.onStreamOffset(offset)
        tap.record(constant16(500, 1000), offset, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(0, tap.current.observed)
    }

    @Test
    fun `media time is the timestamp minus the announced stream offset`() {
        val tap = WaveSeekTap()
        tap.record(constant16(250, 1000), offset, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals("no offset announced yet: nothing can be placed", 0, tap.current.observed)
        tap.onStreamOffset(offset)
        tap.record(constant16(250, 1000), offset + 2_000_000L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(8, tap.current.maxBin) // 2 s = slice 8
        assertEquals(2_250_000L, tap.current.lastPositionUs)
    }

    @Test
    fun `a buffer re-offered with the same timestamp is read once`() {
        val tap = WaveSeekTap()
        tap.onStreamOffset(offset)
        val buffer = constant16(250, 1000)
        tap.record(buffer, offset, C.ENCODING_PCM_16BIT, rate, 1)
        val revision = tap.current.revision
        buffer.position(200) // the sink took part of it
        tap.record(buffer, offset, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(revision, tap.current.revision)
        assertEquals(250_000L, tap.current.lastPositionUs)
    }

    @Test
    fun `the next song in the same player starts a new capture and the finished one is kept as previous`() {
        val tap = WaveSeekTap()
        tap.onStreamOffset(offset)
        tap.record(constant16(1_000, 1000), offset, C.ENCODING_PCM_16BIT, rate, 1)
        val first = tap.current
        tap.onStreamOffset(offset + 180_000_000L) // gapless: the next period's offset
        assertSame(first, tap.previous)
        assertEquals(4, tap.previous.observed)
        assertEquals(0, tap.current.observed)
        tap.record(constant16(250, 1000), offset + 180_000_000L, C.ENCODING_PCM_16BIT, rate, 1)
        assertEquals(1, tap.current.observed)
        assertEquals(4, tap.previous.observed)
    }

    @Test
    fun `a seek keeps the capture, a song the user picked starts a new one at the next flush`() {
        val tap = WaveSeekTap()
        tap.onStreamOffset(offset)
        tap.record(constant16(250, 1000), offset, C.ENCODING_PCM_16BIT, rate, 1)
        val song = tap.current
        tap.onFlush() // a seek inside the song
        tap.record(constant16(250, 1000), offset + 60_000_000L, C.ENCODING_PCM_16BIT, rate, 1)
        assertSame(song, tap.current)
        assertEquals(2, song.observed)
        tap.markItemChange()
        tap.onFlush()
        assertSame(song, tap.previous)
        assertEquals(0, tap.current.observed)
        // The same offset announced again after that (a new period that reuses it) does not throw the new capture away.
        tap.onStreamOffset(offset + 1L)
        assertSame(song, tap.previous)
    }

    // ── Pure rules ──────────────────────────────────────────────────────────────────────────────

    private fun heard(durationMs: Long, fraction: Float, level: Float = 0.5f, extraBins: Int = 0): ByteArray {
        val peaks = ByteArray(WaveSeekBins.MAX_BINS)
        val n = WaveSeekRules.binCount(durationMs)
        val keep = (n * fraction).toInt()
        for (i in 0 until keep) peaks[i] = WaveSeekBins.quantize(level).toByte()
        for (i in n until n + extraBins) peaks[i] = WaveSeekBins.quantize(level).toByte()
        return peaks
    }

    @Test
    fun `a capture is kept only from about 98 percent of the song, and never with sound past its end`() {
        val d = 200_000L
        assertEquals(800, WaveSeekRules.binCount(d))
        assertNull(WaveSeekRules.completeEnvelope(heard(d, 0.97f), 775, d))
        val ok = heard(d, 0.985f)
        assertNotNull(WaveSeekRules.completeEnvelope(ok, WaveSeekRules.lastHeardBin(ok), d))
        val twoSongs = heard(d, 1f, extraBins = 20)
        assertTrue(WaveSeekRules.overruns(WaveSeekRules.lastHeardBin(twoSongs), d))
        assertNull(WaveSeekRules.completeEnvelope(twoSongs, WaveSeekRules.lastHeardBin(twoSongs), d))
        assertNull("no duration, nothing to cut", WaveSeekRules.completeEnvelope(ok, 700, 0L))
        assertNull("longer than the grid never completes", WaveSeekRules.completeEnvelope(ByteArray(WaveSeekBins.MAX_BINS) { 9 }, 7_199, 40 * 60_000L))
    }

    @Test
    fun `the live envelope shows what was heard and stays flat where nothing was`() {
        val d = 200_000L
        val levels = WaveSeekRules.liveEnvelope(heard(d, 0.5f, level = 1f), 399, d)!!.levels()
        assertEquals(WaveSeekEnvelope.BUCKETS, levels.size)
        assertEquals(1f, levels[10], 0.01f)
        assertEquals(WaveSeekEnvelope.RESTING, levels[190], 0.01f)
        assertNull(WaveSeekRules.liveEnvelope(ByteArray(10), -1, d))
    }

    @Test
    fun `the capture on screen is the one whose newest audio is at or just ahead of the playhead`() {
        val d = 180_000L
        assertTrue(WaveSeekRules.matchesPlayback(61_000_000L, 244, 60_000L, d))
        assertFalse("the song that just ended, while the new one starts", WaveSeekRules.matchesPlayback(180_000_000L, 719, 500L, d))
        assertTrue("the song that is ending while the next one already reached the sink", WaveSeekRules.matchesPlayback(180_000_000L, 719, 179_500L, d))
        assertFalse(WaveSeekRules.matchesPlayback(C.TIME_UNSET, 3, 0L, d))
        assertFalse("runs past the song", WaveSeekRules.matchesPlayback(10_000_000L, 800, 9_000L, d))
        // A retired player's newest capture is the next entry's opening only while it is a few seconds long.
        assertTrue(WaveSeekRules.isNextSongOpening(800_000L))
        assertFalse(WaveSeekRules.isNextSongOpening(170_000_000L))
        assertFalse(WaveSeekRules.isNextSongOpening(C.TIME_UNSET))
    }

    @Test
    fun `the cache key ignores milliseconds and needs an id and a duration`() {
        val a = WaveSeekRules.storageKey("dQw4w9WgXcQ", 212_034L)
        assertEquals(a, WaveSeekRules.storageKey(" dQw4w9WgXcQ ", 212_999L))
        assertTrue(a!!.startsWith("wave-v1:212:"))
        assertFalse(a == WaveSeekRules.storageKey("dQw4w9WgXcQ", 213_000L))
        assertNull(WaveSeekRules.storageKey(null, 212_034L))
        assertNull(WaveSeekRules.storageKey("  ", 212_034L))
        assertNull(WaveSeekRules.storageKey("dQw4w9WgXcQ", 0L))
    }

    @Test
    fun `envelope reduction, storage round trip and the recent-songs index`() {
        val raw = FloatArray(WaveSeekEnvelope.BUCKETS) { if (it == 50) 1f else 0f }
        val envelope = WaveSeekEnvelope.measured(raw)!!
        val levels = envelope.levels()
        assertEquals(1f, levels[50], 0.01f)
        assertEquals(WaveSeekEnvelope.RESTING, levels[0], 0.01f)
        val back = WaveSeekEnvelope.decodeFromString(envelope.encodeToString())!!.levels()
        for (i in levels.indices) assertEquals(levels[i], back[i], 1f / 255f)
        assertNull(WaveSeekEnvelope.decodeFromString("not-an-envelope"))
        // Fewer bars than levels: a loud moment never disappears.
        val bars = waveSeekBars(levels, 7)
        assertEquals(7, bars.size)
        assertEquals(1f, bars.max(), 0.01f)
        assertEquals(400, waveSeekBars(levels, 400).size)
        assertEquals(0, waveSeekBars(levels, 0).size)
        // Gaps are filled from their neighbours.
        val filled = WaveSeekEnvelope.filledPeaks(floatArrayOf(0.2f, 0f, 0.6f), booleanArrayOf(true, false, true))
        assertEquals(0.4f, filled[1], 0.001f)
        val update = waveSeekUpdatedIndex(listOf("a", "b", "c"), "a", 2)
        assertEquals(listOf("c", "a"), update.kept)
        assertEquals(listOf("b"), update.evicted)
    }
}

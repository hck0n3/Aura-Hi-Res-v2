package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2312 (owner 2026-12-27: «solo escucho el mismo efecto de transición DJ … como si fuera un DJ de verdad»): each effect of
 * the DJ transition must be heard over the new song and do its own thing.
 */
class DjOutFxTest {

    private val rate = 48_000
    private val fadeMs = 6_000L
    private val frames = (fadeMs * rate / 1_000L).toInt()

    /** A tone of [hz] through [style] over the whole mix; one array per channel. */
    private fun render(style: DjOutStyle, hz: Double, beatAtMs: Double = Double.NaN, level: Float = 0.5f): Array<FloatArray> {
        val fx = DjOutFx(style, rate, 2, fadeMs, leadMs = 0L, beatMs = 500.0, beatAtMs = beatAtMs)
        val out = Array(2) { FloatArray(frames) }
        for (i in 0 until frames) for (c in 0..1) out[c][i] = fx.process(c, level * tone(hz, i))
        return out
    }

    private fun tone(hz: Double, i: Int) = sin(2.0 * PI * hz * i / rate).toFloat()

    private fun rms(a: FloatArray, from: Float, to: Float): Float {
        var sum = 0.0
        val i0 = (from * a.size).toInt()
        val i1 = (to * a.size).toInt()
        for (i in i0 until i1) sum += a[i] * a[i].toDouble()
        return sqrt(sum / (i1 - i0)).toFloat()
    }

    private fun db(x: Float) = 20f * log10(x.coerceAtLeast(1e-6f))

    @Test
    fun `nothing changes in the song as the mix starts`() {
        for (style in DjOutFx.STYLES) {
            val out = render(style, 440.0)
            for (i in 0 until frames / 25) {
                assertEquals("$style at $i", 0.5f * tone(440.0, i), out[0][i], if (style == DjOutStyle.RISER) 0.01f else 1e-6f)
            }
        }
    }

    @Test
    fun `the old radio keeps the voice and loses the bass and the treble`() {
        fun kept(hz: Double) = db(rms(render(DjOutStyle.RADIO, hz)[0], 0.4f, 0.9f) / 0.35355f)
        assertTrue("voice ${kept(1_200.0)}", kept(1_200.0) > -2f)
        assertTrue("bass ${kept(80.0)}", kept(80.0) < -25f)
        assertTrue("treble ${kept(9_000.0)}", kept(9_000.0) < -15f)
    }

    @Test
    fun `the jet sweeps a tone up and down and the spin moves it from one ear to the other`() {
        val jet = render(DjOutStyle.JET, 1_000.0)[0]
        val levels = (0 until 40).map { rms(jet, 0.3f + it * 0.0125f, 0.3125f + it * 0.0125f) }
        assertTrue("moves ${db(levels.max() / levels.min())} dB", db(levels.max() / levels.min()) > 6f)

        val pan = render(DjOutStyle.PAN, 440.0)
        val sides = (0 until 40).map { db(rms(pan[0], 0.3f + it * 0.0125f, 0.3125f + it * 0.0125f) / rms(pan[1], 0.3f + it * 0.0125f, 0.3125f + it * 0.0125f)) }
        assertTrue("left ${sides.max()}, right ${sides.min()}", sides.max() > 10f && sides.min() < -10f)
        val mono = DjOutFx(DjOutStyle.PAN, rate, 1, fadeMs, 0L, 500.0)
        assertTrue("one channel: as it was", (0 until frames).all { mono.process(0, 0.25f) == 0.25f })
    }

    @Test
    fun `the gate cuts on the beat of the song`() {
        // Beats at 200, 700, 1200, 1700 ms; the gate starts at 25 % (1500 ms), so on the 1700 one.
        val out = render(DjOutStyle.GATE, 440.0, beatAtMs = 200.0)[0]
        fun level(ms: Int) = rms(out, (ms - 15f) / fadeMs, (ms + 15f) / fadeMs)
        assertTrue("whole until its beat", level(1_600) > 0.3f)
        assertTrue("heard on the beat", level(1_760) > 0.3f)
        assertTrue("shut after a quarter: ${level(1_890)}", level(1_890) < 0.001f)
        assertTrue("heard on the half beat", level(2_010) > 0.3f)
        assertTrue("twice as fast later", level(3_230) > 0.3f && level(3_295) < 0.001f && level(3_360) > 0.3f)
    }

    @Test
    fun `the riser grows on top of the song and is gone at the drop`() {
        val out = render(DjOutStyle.RISER, 440.0, level = 0f)[0]
        val early = rms(out, 0.1f, 0.2f)
        val late = rms(out, 0.5f, 0.59f)
        assertTrue("early $early, late $late", late > 0.03f && late > early * 4f)
        assertEquals(0f, rms(out, 0.63f, 1f), 0f)
        assertTrue(out.all { abs(it) < 0.6f })
    }

    @Test
    fun `the backspin plays the song backwards and stops`() {
        // The level grows with time, so what is heard backwards gets quieter from one moment to the next.
        val fx = DjOutFx(DjOutStyle.BACKSPIN, rate, 2, fadeMs, 0L, 500.0)
        val out = FloatArray(frames)
        for (i in 0 until frames) for (c in 0..1) {
            val y = fx.process(c, i.toFloat() / frames)
            if (c == 0) out[i] = y
        }
        val at = (DjMixShape.BACKSPIN_AT * frames).toInt()
        val length = (DjMixShape.backspinMs(fadeMs) * rate / 1_000L).toInt()
        assertEquals(at.toFloat() / frames, out[at - 1], 1e-4f)
        val spin = out.copyOfRange(at + rate / 200, at + length)
        for (i in 1 until spin.size) assertTrue("backwards at $i", spin[i] <= spin[i - 1] + 1e-6f)
        // Halfway it went back 3 * 0.375 of its own length.
        assertEquals((at - 1.125f * length) / frames, out[at + length / 2], 0.002f)
        assertTrue("then nothing", out.copyOfRange(at + length + 1, frames).all { it == 0f })
    }

    @Test
    fun `the clock starts at what the audio track still holds`() {
        val early = DjOutFx(DjOutStyle.BACKSPIN, rate, 1, fadeMs, leadMs = 500L, beatMs = 500.0)
        val at = (0 until frames).first { early.process(0, 0.5f) == 0f }
        val end = (DjMixShape.BACKSPIN_AT * fadeMs).toLong() + DjMixShape.backspinMs(fadeMs) - 500L
        assertEquals(end.toFloat(), at * 1_000f / rate, 20f)
        assertTrue(early.matches(rate, 1) && !early.matches(44_100, 1) && !early.matches(rate, 2))
    }

    @Test
    fun `each effect is heard over the new song and the mix never falls silent`() {
        for (style in DjOutStyle.values()) {
            for (fade in listOf(3_000L, 6_000L, 12_000L)) {
                val shape = DjMixShape.of(style, fade, fxEndMs = fade * 0.75) ?: continue
                assertEquals("$style starts whole", 1f, shape.outGain(0f), 1e-6f)
                assertEquals("$style starts without the new song", 0f, shape.inGain(0f), 1e-6f)
                assertEquals("$style ends gone", 0f, shape.outGain(1f), 1e-3f)
                assertEquals("$style ends in the new song", 1f, shape.inGain(1f), 1e-6f)
                var lastIn = 0f
                var lastOut = 1f
                for (k in 0..200) {
                    val p = k / 200f
                    val o = shape.outGain(p)
                    val i = shape.inGain(p)
                    assertTrue("$style only falls, at $p", o <= lastOut + 1e-6f)
                    assertTrue("$style only rises, at $p", i >= lastIn - 1e-6f)
                    assertTrue("$style leaves a hole at $p: $o $i", o * o + i * i > 0.35f)
                    // The plain crossfade was at -2.8 dB here at 60 % and at -6.6 at 70 %.
                    if (p <= 0.5f) assertTrue("$style is covered at $p", db(o / i.coerceAtLeast(1e-6f)) > 1f)
                    lastIn = i
                    lastOut = o
                }
            }
        }
        assertEquals("the low-pass keeps the crossfade's own volumes", null, DjMixShape.of(DjOutStyle.LOW_PASS, 6_000L))
        assertEquals(null, DjMixShape.of(DjOutStyle.CLEAN, 6_000L))
    }

    @Test
    fun `the bass changes hands as the new song comes in`() {
        val shape = DjMixShape.of(DjOutStyle.RISER, 6_000L)!!
        assertEquals(DjMixCurves.BASS_SWAP_CENTER, shape.bassProgress((shape.inFrom + shape.inFull) / 2f), 1e-6f)
    }

    @Test
    fun `row 2312 stays wired - the fade loop plays them on the leaving song only, with the DJ transition on`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        assertTrue("off: the crossfade's own volumes", engine.contains("fun djShapeNow() = if (!djOn || outHeld || outDurMs != null) null"))
        val out = engine.substringAfter("if (djOn) {\n                    djOut?.sweep(").substringBefore("if (!djInReleased) {")
        assertTrue(out.contains("if (!djFxFired && !outHeld && djFade.style in DjOutFx.STYLES) {"))
        assertTrue(out.contains("atMs = outElapsed + ManualDjTransition.SINK_LATENCY_MS"))
        assertTrue(out.contains("djOut?.cutSource(DjMixShape.cutShare(fxOutP, DjMixShape.ECHO_CUT))"))
        assertFalse(engine.contains("djIn?.outFx(") || engine.contains("djIn?.cutSource("))
        assertTrue(engine.contains("val fadeIn = shape?.inGain(inP) ?: crossfadeGains(curve, inP).first"))
    }
}

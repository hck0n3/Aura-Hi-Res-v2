package iad1tya.echo.music.playback.audio

import iad1tya.echo.music.playback.CrossfadeMath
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
    private fun render(style: DjOutStyle, hz: Double, beatMediaMs: Double = Double.NaN, level: Float = 0.5f): Array<FloatArray> {
        val fx = DjOutFx(style, rate, 2, fadeMs, leadMs = 0L, beatMs = 500.0, beatMediaMs = beatMediaMs)
        if (fx.needsPlacing) fx.place(0.0)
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
                assertEquals("$style at $i", 0.5f * tone(440.0, i), out[0][i], when (style) { DjOutStyle.RISER -> 0.01f; DjOutStyle.CURTAIN, DjOutStyle.WAVE -> 0.05f; else -> 1e-6f }) // row 2360: a frame late, open at 18 kHz
            }
        }
    }

    @Test
    fun `row 2398 - air and a swirl come little by little over the leaving song, and less over soft music`() {
        fun heard(style: DjOutStyle, hz: Double, gentle: Boolean): List<Float> {
            val fx = DjOutFx(style, rate, 2, 16_000L, leadMs = 0L, beatMs = 500.0, beatMediaMs = 500.0, gentle = gentle)
            if (fx.needsPlacing) fx.place(0.0)
            val out = FloatArray(16 * rate) { i -> fx.process(0, 0.25f * tone(hz, i)).also { _ -> fx.process(1, 0f) } }
            return (0 until 160).map { db(rms(out, it / 160f, (it + 1) / 160f) / 0.17678f) }
        }
        for (style in listOf(DjOutStyle.AIR, DjOutStyle.SWIRL)) {
            val hz = if (style == DjOutStyle.AIR) 120.0 else 900.0
            val way = heard(style, hz, gentle = false)
            assertEquals("$style whole as the mix starts: $way", 0f, way.take(16).average().toFloat(), 0.1f)
            assertTrue("$style hardly begun at a fifth: $way", way.subList(16, 32).min() > -3f)
            assertTrue("$style taken by the end: $way", way.takeLast(60).min() < -8f)
            for (i in 1 until way.size) assertTrue("$style steps at $i: $way", abs(way[i] - way[i - 1]) < if (style == DjOutStyle.SWIRL) 12f else 4f)
            assertTrue("$style soft music keeps more", heard(style, hz, gentle = true).takeLast(60).average() > way.takeLast(60).average() + 1f)
        }
        // A tenth in and nearly half the mix to be there whole, and never let go of: the song is lost inside it.
        assertEquals(0f, DjTone.into(0.1f), 0f)
        assertEquals(1f, DjTone.into(0.7f), 1e-6f)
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
        val out = render(DjOutStyle.GATE, 440.0, beatMediaMs = 200.0)[0]
        fun level(ms: Int) = rms(out, (ms - 15f) / fadeMs, (ms + 15f) / fadeMs)
        assertTrue("whole until its beat", level(1_600) > 0.3f)
        assertTrue("heard on the beat", level(1_760) > 0.3f)
        assertTrue("shut after a quarter: ${level(1_890)}", level(1_890) < 0.001f)
        assertTrue("heard on the half beat", level(2_010) > 0.3f)
        assertTrue("twice as fast later", level(3_230) > 0.3f && level(3_295) < 0.001f && level(3_360) > 0.3f)
    }

    @Test
    fun `the gate takes the beat from the stream's own clock, not from a guessed delay`() {
        // Heard at 10 s, the chain 650 ms ahead of it, a beat of the song at 10 s (every 500 ms).
        fun firstCut(nowMediaMs: Double?): Int {
            val fx = DjOutFx(DjOutStyle.GATE, rate, 1, fadeMs, leadMs = 500L, beatMs = 500.0, beatMediaMs = 10_000.0, heardMediaMs = 10_000.0, latencyMs = 500L)
            fx.place(nowMediaMs)
            return (0 until frames).first { fx.process(0, 1f) < 1f } * 1_000 / rate
        }
        // The first cut comes a quarter of a beat after a beat: 125 ms past a multiple of 500 in the song.
        assertEquals(125.0, (10_650.0 + firstCut(10_650.0)) % 500.0, 2.0)
        assertEquals("no clock: what the audio track is taken to hold", 125.0, (10_500.0 + firstCut(null)) % 500.0, 2.0)
        assertEquals("a clock that cannot be: the same", firstCut(null), firstCut(90_000.0))
    }

    @Test
    fun `an effect that starts late does not jump in`() {
        for (style in listOf(DjOutStyle.RADIO, DjOutStyle.JET, DjOutStyle.PAN)) {
            val fx = DjOutFx(style, rate, 2, 2_000L, leadMs = 1_000L, beatMs = 500.0)
            for (i in 0 until 48) for (c in 0..1) {
                assertEquals("$style at $i", 0.5f * tone(440.0, i), fx.process(c, 0.5f * tone(440.0, i)), 0.03f)
            }
        }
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
        // At 1.5x the same moments are heard: the filter works on the song's time, before the speed.
        val fast = DjOutFx(DjOutStyle.BACKSPIN, rate, 1, fadeMs, leadMs = 500L, beatMs = 500.0, speed = 1.5f)
        val fastAt = (0 until frames * 2).first { fast.process(0, 0.5f) == 0f }
        assertEquals(end.toFloat(), fastAt * 1_000f / rate / 1.5f, 20f)
        assertTrue(early.matches(rate, 1) && !early.matches(44_100, 1) && !early.matches(rate, 2))
    }

    @Test
    fun `each effect is heard over the new song and the mix never falls silent`() {
        for (style in DjOutStyle.values()) {
            for (fade in listOf(4_000L, 6_000L, 12_000L)) for (fxEnd in listOf(0.37, 0.75, 1.0)) {
                val shape = DjMixShape.of(style, fade, fxEndMs = fade * fxEnd) ?: continue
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
                    // What the new song loses to make room for the old one: once it is in, about what the crossfade costs (3 dB).
                    val room = CrossfadeMath.overlapHeadroom(shape.sum(o, p, i, p), 0f, 1f)
                    if (p >= shape.inFull) assertTrue("$style holds the new song down at $p: ${db(room)}", db(room) > -4.7f)
                    if (p <= shape.inFrom) assertTrue("$style is covered at $p", db(o / i.coerceAtLeast(1e-6f)) > if (style == DjOutStyle.CURTAIN) 0.5f else 1f) // row 2360: it goes to the sides
                    lastIn = i
                    lastOut = o
                }
            }
        }
        assertEquals(null, DjMixShape.of(DjOutStyle.CLEAN, 6_000L))
    }

    @Test
    fun `row 2326 - both songs are heard together for half of the mix before the effect takes the old one away`() {
        val chosen = listOf(DjOutStyle.LOW_PASS, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.TAPE_STOP, DjOutStyle.AIR, DjOutStyle.SWIRL) + DjTail.STYLES
        for (style in chosen) {
            val end = DjMixCurves.TAPE_STOP_AT * 16_000.0 + DjFlavor.tapeStopMs(DjFlavor.fit(DjFlavor.STANDARD, 16_000L))
            val shape = DjMixShape.of(style, 16_000L, fxEndMs = end)!!
            val together = (0 until 160).count { k ->
                val p = k / 160f
                val o = shape.outGain(p) * shape.heard(p)
                val i = shape.inGain(p)
                minOf(o, i) > 0.5f * maxOf(o, i) && i > 0.5f
            }
            assertTrue("$style: ${together / 10f} s", together >= 75)
            // Row 2395: by then its sweep has begun, so little by little that only the very top is touched.
            val hz = DjOutStyles.outgoingCutoffHz(style, DjOutStyles.shapedSweep(style, 0.34f))
            assertTrue("$style: hardly filtered yet: $hz", hz > 10_000f)
        }
        assertEquals("no echo yet", 0f, DjMixCurves.echoOutAmount(0.44f, shaped = true), 0f)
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
        assertTrue(out.contains("if (!djFxFired && !outHeld && leadLeft == 0L && djFade.style in DjOutFx.STYLES) {"))
        assertTrue(out.contains("atMs = outElapsed + ManualDjTransition.SINK_LATENCY_MS"))
        assertTrue(out.contains("djOut?.cutSource(DjMixShape.cutShare(fxOutP, DjMixShape.ECHO_CUT))"))
        // Row 2317: only the change of turntables touches the new song, and a manual change keeps the crossfade's length.
        val spin = engine.substringAfter("if (!djInReleased) {\n                    if (inApart == null) djIn?.sweep(").substringBefore("spinUp(")
        assertTrue(spin.contains("!outHeld && shape != null") && spin.contains("djFade.style == DjOutStyle.DECKS"))
        assertTrue(engine.contains(".let { if (manualSwap) manualCrossfadeMs.toLong() else it }"))
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("!djMixActive() -> crossfadeSettingMs"))
        assertEquals("the switch and Fidelity Mode plan the end of the song that plays again", 2, Regex("!isCrossfading\\) scheduleCrossfade\\(\\) // row 2317").findAll(service).count())
        assertTrue(service.contains("djMixActive() -> maxOf(crossfadeSettingMs, DjMixPlanning.MIN_MANUAL_MIX_MS)"))
        assertTrue("row 2409", Regex("djMix\\.manualPro\\?.* -> maxOf\\(crossfadeSettingMs, DjProPlanning\\.MIN_MANUAL_MS\\)").containsMatchIn(service))
        val schedule = engine.substringAfter("fun MusicService.scheduleCrossfade() {")
        assertTrue("the length is planned before it is read", schedule.indexOf("djMixPlanLength()") in 0 until schedule.indexOf("crossfadeDuration"))
        assertTrue("a late mix rises in what is left", engine.contains("maxOf(if (outDurMs != null) earlyLeftMs else durOut, crossfadeSettingMs.toLong()).coerceAtMost(configured)"))
        assertFalse(engine.contains("djIn?.outFx(") || engine.contains("djIn?.cutSource("))
        assertTrue(engine.contains("?: (shape?.inGain(inP) ?: crossfadeGains(curve, inP).first)"))
    }
}

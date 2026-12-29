package iad1tya.echo.music.eq.audio

import iad1tya.echo.music.eq.EqResponse
import java.io.File
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2341 (owner 2026-12-29: «siempre se siente el ondeo y que los bajos apagan a las voces»; chose the fix that keeps the
 * volume): before the true-peak limiter, the bass Aura adds gives way when it does not fit, instead of the whole song.
 */
class BassYieldTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val header by lazy { File(root, "app/src/main/cpp/superpowered/AuraBassYield.h").readText() }
    private val bridge by lazy { File(root, "app/src/main/cpp/superpowered/SuperpoweredBridge.cpp").readText() }

    private val sr = 48_000

    /** A steady 1 kHz «voice» under a 55 Hz note that sounds half of every second, [bass] loud. Stereo. */
    private fun song(voice: Double, bass: Double, seconds: Int = 3) = FloatArray(sr * seconds * 2) { idx ->
        val i = idx / 2
        val note = if (i % sr < sr / 2) bass * sin(2 * PI * 55.0 * i / sr) else 0.0
        (voice * sin(2 * PI * 1000.0 * i / sr) + note).toFloat()
    }

    /** Level in dB of the tone at [hz] in 100 ms from [from] (whole cycles of 1 kHz; 55 Hz needs 200 ms). */
    private fun toneDb(x: FloatArray, from: Int, hz: Double, ms: Int): Double {
        val n = sr * ms / 1000
        var re = 0.0
        var im = 0.0
        for (k in 0 until n) {
            re += x[(from + k) * 2] * sin(2 * PI * hz * k / sr)
            im += x[(from + k) * 2] * sin(2 * PI * hz * k / sr + PI / 2)
        }
        return 20 * log10(2 * sqrt(re * re + im * im) / n)
    }

    private fun voiceSwing(x: FloatArray): Double =
        toneDb(x, sr + sr * 7 / 10, 1000.0, 200) - toneDb(x, sr + sr / 5, 1000.0, 200)

    @Test
    fun `the voice no longer drops with the bass, and the limiter alone did drop it`() {
        val boost = 6.0
        val input = song(0.3, 0.55 * 10.0.pow(boost / 20))
        val before = input.copyOf().also { AuraTruePeakLimiter(sr, 2).process(it, it.size / 2) }
        assertTrue("before: ${voiceSwing(before)} dB", voiceSwing(before) > 3.0)
        val after = input.copyOf().also {
            AuraBassYieldMirror(sr, 2).apply { setBoostDb(boost) }.process(it)
            AuraTruePeakLimiter(sr, 2).process(it, it.size / 2)
        }
        assertTrue("after: ${voiceSwing(after)} dB", voiceSwing(after) in -0.3..0.3)
    }

    @Test
    fun `the bass never goes below what the song had without Aura's boost`() {
        val x = song(0.3, 2.5)
        val original = toneDb(x, sr + sr / 5, 55.0, 200) - 6.0
        AuraBassYieldMirror(sr, 2).apply { setBoostDb(6.0) }.process(x)
        assertTrue(toneDb(x, sr + sr / 5, 55.0, 200) > original - 0.5)
    }

    @Test
    fun `what fits, and a sound with no added bass, is a bit-exact delayed copy`() {
        for ((boost, bass) in listOf(8.0 to 0.4, 0.0 to 2.0)) {
            val x = song(0.3, bass)
            val y = x.copyOf()
            val stage = AuraBassYieldMirror(sr, 2).apply { setBoostDb(boost) }
            stage.process(y)
            val lat = stage.latencyFrames
            for (i in 0 until lat * 2) assertEquals(0f, y[i], 0f)
            for (i in lat * 2 until x.size) assertEquals("sample $i", x[i - lat * 2], y[i], 0f)
        }
    }

    @Test
    fun `chain off keeps the same delay, so switching it drops and repeats nothing`() {
        val x = song(0.2, 0.3)
        val y = x.copyOf()
        val stage = AuraBassYieldMirror(sr, 2).apply { setBoostDb(6.0) }
        y.toList().chunked(9600).map { it.toFloatArray() }.forEachIndexed { n, block ->
            if (n % 2 == 0) stage.process(block) else stage.passThrough(block)
            block.copyInto(y, n * 9600)
        }
        val lat = stage.latencyFrames * 2
        for (i in lat until x.size) assertEquals(x[i - lat], y[i], 0f)
    }

    @Test
    fun `one broken sample does not stay for the rest of the song`() {
        val x = song(0.3, 1.1)
        x[2 * sr / 2] = Float.NaN
        AuraBassYieldMirror(sr, 2).apply { setBoostDb(6.0) }.process(x)
        assertEquals(1, x.count { !it.isFinite() })
    }

    @Test
    fun `a raised preamp is not a bass boost, a lowered one makes room`() {
        assertTrue(bridge.contains("std::min(1.0, std::max(1e-6, (double) activePreampMultiplier))"))
        assertTrue(bridge.contains("return added > 0.1 ? added + aura::kByMarginDb : 0.0;"))
    }

    @Test
    fun `the mirror and the native header keep the same maths and constants`() {
        for (line in listOf(
            "constexpr double kByCutoffHz = 160.0;", "constexpr double kByLookaheadMs = 4.0;",
            "constexpr double kByReleaseMs = 80.0;", "constexpr double kByCeilingDbfs = -1.2;",
            "constexpr double kByMarginDb = 0.6;", "factor[2] = {1.4302, 1.6034}, q[2] = {0.5219, 0.8055};",
            "maxCut = boostDb > 0.0 ? 1.0 - std::pow(10.0, -boostDb / 20.0) : 0.0;",
            "if (k > cut) k = cut;", "double k = over / toward;", "int peakPos = pos - align;", "int outPos = pos + 1;",
            "int lowPos = outPos + align;", "(float) ((double) outIn[ch] - k * (double) outLow[ch])",
            "return align + lookahead - 1;", "if (!(std::fabs(y) < 1e6)) {",
            "held = hold > held ? hold : held + (hold - held) * releaseCoef;",
        )) assertTrue(line, header.contains(line))
        assertEquals(160.0, AuraBassYieldMirror.CUTOFF_HZ, 0.0)
        assertEquals(4.0, AuraBassYieldMirror.LOOKAHEAD_MS, 0.0)
        assertEquals(80.0, AuraBassYieldMirror.RELEASE_MS, 0.0)
        assertEquals(-1.2, AuraBassYieldMirror.CEILING_DBFS, 0.0)
    }

    @Test
    fun `the Tidal signature's low end in the header is the one of its model bands`() {
        val pinned = header.substringAfter("kByTidalDb[kByProbes] = {").substringBefore("}").split(",").map { it.trim().toDouble() }
        listOf(40.0, 60.0, 80.0, 100.0).forEachIndexed { i, hz ->
            assertEquals("$hz Hz", EqResponse.combinedMagnitudeDb(TIDAL_SIGNATURE_MODEL_BANDS, hz, 48_000.0), pinned[i], 0.1)
        }
    }

    @Test
    fun `it runs after every boost and right before the limiter, keeps its delay with the chain off, and a seek empties it`() {
        val chain = bridge.substringAfter("// SAFE VOLUME — its own stage").substringBefore("if (encoding != 4 && workBuffer) {")
        val at = chain.indexOf("processor->bassYield->process(workBuffer, num_frames, channels);")
        assertTrue(at > chain.indexOf("processor->glueCompressor->process(workBuffer, workBuffer, num_frames);"))
        assertTrue(at in 0 until chain.indexOf("processor->truePeakLimiter->process(workBuffer, num_frames, channels);"))
        assertTrue(chain.contains("processor->bassYield->setBoostDb(processor->bassYieldDb(runEq));"))
        val off = chain.indexOf("processor->bassYield->passThrough(workBuffer, num_frames, channels);")
        assertTrue(off in 0 until chain.indexOf("processor->truePeakLimiter->passThrough(workBuffer, num_frames, channels);"))
        assertTrue(bridge.contains("if (processor->bassYield) processor->bassYield->reset();"))
        assertTrue(bridge.contains("bassYield = new aura::BassYield(samplerate);"))
        assertTrue(bridge.contains("delete bassYield;"))
    }
}

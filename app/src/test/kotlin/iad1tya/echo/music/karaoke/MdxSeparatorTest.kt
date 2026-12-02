package iad1tya.echo.music.karaoke

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MdxSeparatorTest {

    // Double phase: a float phase loses precision late in the signal, and that jitter is broadband.
    private fun tones(len: Int, freqs: DoubleArray, phase: Double): FloatArray = FloatArray(len) { i ->
        var v = 0.0
        for (f in freqs) v += 0.25 * sin(2.0 * PI * f * i / 44100.0 + phase)
        v.toFloat()
    }

    /**
     * The network sees bins 3 until dimF and gives them back unchanged, so the output is the mix
     * band-limited to those bins, times `compensate`. Tones well inside the band reconstruct.
     */
    private fun identityReconstructs(params: MdxParams, seconds: Int) {
        val len = 44100 * seconds + 17
        val left = tones(len, doubleArrayOf(220.0, 1000.0, 4321.0), 0.0)
        val right = tones(len, doubleArrayOf(330.0, 2500.0, 9000.0), 1.0)
        val identity = MdxNetwork { input, dimF, dimT ->
            assertEquals(params.dimF, dimF)
            assertEquals(params.dimT, dimT)
            input.copyOf()
        }
        val progress = ArrayList<Pair<Int, Int>>()
        val (outL, outR) = MdxSeparator(params, identity)
            .separate(left, right, { false }) { done, total -> progress.add(done to total) }

        assertEquals(len, outL.size)
        assertEquals(len, outR.size)
        assertTrue(progress.isNotEmpty())
        assertEquals(progress.last().second, progress.last().first)

        // The signal starts and ends with a step against the zero padding; the step is broadband,
        // so cutting its bins outside 3 until dimF rings over the frames that hold it.
        val margin = 3 * params.nFft
        var maxErr = 0f
        for (i in margin until len - margin) {
            maxErr = maxOf(maxErr, abs(outL[i] - left[i] * params.compensate))
            maxErr = maxOf(maxErr, abs(outR[i] - right[i] * params.compensate))
        }
        assertTrue("max interior error $maxErr", maxErr < 1e-3f)
    }

    @Test
    fun identityNetworkGivesMixTimesCompensateBest() = identityReconstructs(MdxParams.BEST, 10)

    @Test
    fun identityNetworkGivesMixTimesCompensateLight() = identityReconstructs(MdxParams.LIGHT, 10)

    @Test
    fun identityNetworkGivesMixTimesCompensateBalanced() = identityReconstructs(MdxParams.BALANCED, 10)

    @Test
    fun inputLayoutIsReImLeftThenRightWithLowBinsZeroed() {
        val params = MdxParams.BEST
        val len = 44100 * 3
        val left = tones(len, doubleArrayOf(1000.0), 0.0)
        val right = FloatArray(len)
        var seen: FloatArray? = null
        MdxSeparator(params) { input, _, _ -> if (seen == null) seen = input.copyOf(); input.copyOf() }
            .separate(left, right, { false }) { _, _ -> }
        val input = seen!!
        val plane = params.dimF * params.dimT
        for (f in 0 until 3) for (t in 0 until params.dimT) {
            for (c in 0 until 4) assertEquals(0f, input[c * plane + f * params.dimT + t], 0f)
        }
        var leftEnergy = 0.0
        var rightEnergy = 0.0
        for (i in 0 until 2 * plane) leftEnergy += input[i] * input[i]
        for (i in 2 * plane until 4 * plane) rightEnergy += input[i] * input[i]
        assertTrue(leftEnergy > 1.0)
        assertEquals(0.0, rightEnergy, 0.0)
    }

    @Test
    fun sixtySecondsTakeTwelveChunksAtUvrOverlap() {
        // limusic's uvr_overlap_is_one_fft_window_per_chunk: 60 s, Light's n_fft -> 12 chunks.
        val params = MdxParams.LIGHT
        assertEquals(6144f / 261120f, params.uvrOverlap, 1e-6f)
        val len = 44100 * 60
        var total = -1
        var calls = 0
        MdxSeparator(params) { input, _, _ -> calls++; FloatArray(input.size) }
            .separate(FloatArray(len), FloatArray(len), { false }) { _, t -> total = t }
        assertEquals(12, total)
        assertEquals(12, calls)
    }

    @Test(expected = KaraokeCancelled::class)
    fun cancelledStopsBeforeTheNetworkRuns() {
        MdxSeparator(MdxParams.LIGHT) { _, _, _ -> throw AssertionError("network ran") }
            .separate(FloatArray(44100), FloatArray(44100), { true }) { _, _ -> }
    }

    @Test(expected = IllegalArgumentException::class)
    fun channelsOfDifferentLengthAreRejected() {
        MdxSeparator(MdxParams.LIGHT) { input, _, _ -> input }
            .separate(FloatArray(10), FloatArray(11), { false }) { _, _ -> }
    }

    @Test
    fun instrumentalIsMixMinusVocals() {
        val mix = floatArrayOf(1f, 0.5f, -0.25f)
        val vocals = floatArrayOf(0.25f, 0.5f, 0.25f)
        assertArrayEquals(floatArrayOf(0.75f, 0f, -0.5f), instrumentalFromVocals(mix, vocals), 0f)
    }
}

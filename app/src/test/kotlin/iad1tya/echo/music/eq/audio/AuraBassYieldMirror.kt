package iad1tya.echo.music.eq.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Row 2341: JVM copy of `aura::BassYield` (app/src/main/cpp/superpowered/AuraBassYield.h). [BassYieldTest] pins both. */
class AuraBassYieldMirror(sampleRate: Int, private val channels: Int) {
    private val b0 = DoubleArray(2)
    private val a1 = DoubleArray(2)
    private val a2 = DoubleArray(2)
    private val z = Array(2) { Array(2) { DoubleArray(channels) } }
    private val align: Int
    private val lookahead = (sampleRate * LOOKAHEAD_MS / 1000.0).roundToInt()
    private val releaseCoef = 1.0 - exp(-1.0 / (sampleRate * RELEASE_MS / 1000.0))
    private val ceiling = 10.0.pow(CEILING_DBFS / 20.0)
    private var maxCut = 0.0
    private val capacity: Int
    private val input: Array<FloatArray>
    private val low: Array<FloatArray>
    private val needs = DoubleArray(lookahead)
    private val ring = DoubleArray(lookahead)
    private var sum = 0.0
    private var held = 0.0
    private var pos = 0
    private var ringPos = 0

    init {
        val factor = doubleArrayOf(1.4302, 1.6034)
        val q = doubleArrayOf(0.5219, 0.8055)
        var groupDelay = 0.0
        for (s in 0..1) {
            val w = 2.0 * PI * CUTOFF_HZ * factor[s] / sampleRate
            val alpha = sin(w) / (2.0 * q[s])
            b0[s] = (1.0 - cos(w)) / 2.0 / (1.0 + alpha)
            a1[s] = -2.0 * cos(w) / (1.0 + alpha)
            a2[s] = (1.0 - alpha) / (1.0 + alpha)
            groupDelay += 1.0 / (q[s] * w)
        }
        align = groupDelay.roundToInt()
        capacity = align + lookahead
        input = Array(capacity) { FloatArray(channels) }
        low = Array(capacity) { FloatArray(channels) }
    }

    val latencyFrames get() = align + lookahead - 1

    fun setBoostDb(boostDb: Double) {
        maxCut = if (boostDb > 0.0) 1.0 - 10.0.pow(-boostDb / 20.0) else 0.0
    }

    fun process(data: FloatArray) = run(data, maxCut)

    fun passThrough(data: FloatArray) = run(data, 0.0)

    private fun run(data: FloatArray, cut: Double) {
        for (i in 0 until data.size / channels) {
            val aligned = input[(pos - align + capacity) % capacity]
            val outPos = (pos + 1) % capacity
            var need = 0.0
            for (ch in 0 until channels) {
                input[pos][ch] = data[i * channels + ch]
                var y = data[i * channels + ch].toDouble()
                for (s in 0..1) {
                    val o = b0[s] * y + z[s][0][ch]
                    z[s][0][ch] = 2.0 * b0[s] * y - a1[s] * o + z[s][1][ch]
                    z[s][1][ch] = b0[s] * y - a2[s] * o
                    y = o
                }
                if (!(abs(y) < 1e6)) {
                    for (s in 0..1) z[s].forEach { it[ch] = 0.0 }
                    y = 0.0
                }
                low[pos][ch] = y.toFloat()
                val v = aligned[ch].toDouble()
                val over = abs(v) - ceiling
                val toward = if (v > 0.0) y else -y
                if (cut > 0.0 && over > 0.0 && toward > 1e-6) need = maxOf(need, minOf(over / toward, cut))
            }
            needs[ringPos] = need
            val hold = needs.max()
            held = if (hold > held) hold else held + (hold - held) * releaseCoef
            if (hold <= 0.0 && held < 1e-7) held = 0.0
            sum += held - ring[ringPos]
            ring[ringPos] = held
            if (++ringPos == lookahead) {
                ringPos = 0
                sum = ring.sum()
            }
            val k = sum / lookahead
            val outLow = low[(outPos + align) % capacity]
            for (ch in 0 until channels) {
                val x = input[outPos][ch]
                data[i * channels + ch] = if (k < 1e-9) x else (x - k * outLow[ch]).toFloat()
            }
            pos = outPos
        }
    }

    companion object {
        const val CUTOFF_HZ = 160.0
        const val LOOKAHEAD_MS = 4.0
        const val RELEASE_MS = 80.0
        const val CEILING_DBFS = -1.2
    }
}

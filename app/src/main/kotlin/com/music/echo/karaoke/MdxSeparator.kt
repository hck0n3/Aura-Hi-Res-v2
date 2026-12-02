/**
 * MDX-Net source separation around an injected network.
 *
 * Adapted from limusic `crates/karaoke/src/mdx.rs` (GPL-3.0), `MdxModel::separate_cancellable`
 * without the denoise pass, the streaming `emit` and the ONNX/device code, plus the
 * `PrimaryStem::Vocals` handling of `crates/karaoke/src/pipeline.rs` and the model parameters of
 * `crates/karaoke/src/models.rs`.
 */
package iad1tya.echo.music.karaoke

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min

data class MdxParams(
    val nFft: Int,
    val hop: Int,
    val dimF: Int,
    val dimT: Int,
    val compensate: Float,
) {
    /**
     * UVR's default overlap: consecutive chunks share one FFT window (`step = chunk_size - n_fft`
     * in its `demix`). limusic measured 25% overlap as no better and 21% slower.
     */
    val uvrOverlap: Float get() = nFft.toFloat() / (hop * (dimT - 1)).toFloat()

    companion object {
        /** UVR_MDXNET_3_9662. Its primary stem is the VOCALS: use [instrumentalFromVocals]. */
        val LIGHT = MdxParams(nFft = 6144, hop = 1024, dimF = 2048, dimT = 256, compensate = 1.035f)

        /** UVR-MDX-NET-Inst_Main. Primary stem: instrumental. */
        val BALANCED = MdxParams(nFft = 5120, hop = 1024, dimF = 2048, dimT = 256, compensate = 1.025f)

        /** UVR-MDX-NET-Inst_HQ_3. Primary stem: instrumental. */
        val BEST = MdxParams(nFft = 6144, hop = 1024, dimF = 3072, dimT = 256, compensate = 1.022f)
    }
}

/**
 * The model. [run] gets a `[1, 4, dimF, dimT]` tensor (channels `re L, im L, re R, im R`) and must
 * return one of the same shape and layout. The input array is reused for the next chunk, so the
 * network must not keep it after returning.
 */
fun interface MdxNetwork {
    fun run(input: FloatArray, dimF: Int, dimT: Int): FloatArray
}

class KaraokeCancelled : Exception("cancelled")

/** Not thread-safe: one separation at a time per instance. */
class MdxSeparator(private val params: MdxParams, private val network: MdxNetwork) {
    private val stft = KaraokeStft(params.nFft, params.hop)

    /**
     * Separates a 44.1 kHz stereo mix and returns the model's PRIMARY stem, same length as the input.
     * [progress] is called after every chunk with `(chunks done, total chunks)`.
     */
    fun separate(
        left: FloatArray,
        right: FloatArray,
        cancelled: () -> Boolean,
        progress: (done: Int, total: Int) -> Unit,
    ): Pair<FloatArray, FloatArray> {
        val nFft = params.nFft
        val hop = params.hop
        val dimF = params.dimF
        val dimT = params.dimT
        val compensate = params.compensate
        val overlap = params.uvrOverlap

        val l = left.size
        require(right.size == l) { "Left and right channels must have the same length" }

        val chunkSize = hop * (dimT - 1)
        val trim = nFft / 2
        val genSize = chunkSize - 2 * trim
        val pad = genSize + trim - (l % genSize)
        val mixtureLen = trim + l + pad

        val mixtureL = FloatArray(mixtureLen)
        val mixtureR = FloatArray(mixtureLen)
        System.arraycopy(left, 0, mixtureL, trim, l)
        System.arraycopy(right, 0, mixtureR, trim, l)

        val step = ((1.0f - overlap) * chunkSize.toFloat()).toInt()
        // limusic loops forever on a non-positive step; fail instead.
        require(step > 0) { "Overlap leaves no step between chunks" }

        val resultL = FloatArray(mixtureLen)
        val resultR = FloatArray(mixtureLen)
        val divider = FloatArray(mixtureLen)

        val starts = ArrayList<Int>()
        var i = 0
        while (i < mixtureLen) {
            starts.add(i)
            i += step
        }
        val totalChunks = starts.size

        val nBins = stft.nBins
        val specFrames = stft.frames(chunkSize)
        val specLen = specFrames * nBins * 2
        val chunkL = FloatArray(chunkSize)
        val chunkR = FloatArray(chunkSize)
        val specL = FloatArray(specLen)
        val specR = FloatArray(specLen)
        val input = FloatArray(4 * dimF * dimT)
        val specOutL = FloatArray(dimT * nBins * 2)
        val specOutR = FloatArray(dimT * nBins * 2)
        val plane = dimF * dimT
        var w = FloatArray(0)

        for ((pass, start) in starts.withIndex()) {
            if (cancelled()) throw KaraokeCancelled()
            val end = min(start + chunkSize, mixtureLen)
            val n = end - start
            chunkL.fill(0f)
            chunkR.fill(0f)
            System.arraycopy(mixtureL, start, chunkL, 0, n)
            System.arraycopy(mixtureR, start, chunkR, 0, n)

            if (w.size != n) w = chunkWeights(n, overlap)

            stft.forward(chunkL, specL)
            stft.forward(chunkR, specR)

            // Bins below 3 stay zero: the models were trained without them (UVR does the same).
            input.fill(0f)
            val tMax = min(dimT, specFrames)
            val fMax = min(dimF, nBins)
            for (t in 0 until tMax) {
                val row = t * nBins
                for (f in 3 until fMax) {
                    val s = 2 * (row + f)
                    val o = f * dimT + t
                    input[o] = specL[s]
                    input[plane + o] = specL[s + 1]
                    input[2 * plane + o] = specR[s]
                    input[3 * plane + o] = specR[s + 1]
                }
            }

            val pred = network.run(input, dimF, dimT)
            require(pred.size == 4 * plane) { "Network output has ${pred.size} values, expected ${4 * plane}" }

            specOutL.fill(0f)
            specOutR.fill(0f)
            for (t in 0 until dimT) {
                val row = t * nBins
                for (b in 0 until fMax) {
                    val o = b * dimT + t
                    val d = 2 * (row + b)
                    specOutL[d] = pred[o]
                    specOutL[d + 1] = pred[plane + o]
                    specOutR[d] = pred[2 * plane + o]
                    specOutR[d + 1] = pred[3 * plane + o]
                }
            }

            val outL = stft.inverse(specOutL, dimT)
            val outR = stft.inverse(specOutR, dimT)

            for (k in 0 until n) {
                resultL[start + k] += outL[k] * w[k]
                resultR[start + k] += outR[k] * w[k]
                divider[start + k] += w[k]
            }

            progress(pass + 1, totalChunks)
        }

        val finalL = FloatArray(l)
        val finalR = FloatArray(l)
        for (idx in 0 until l) {
            val d = divider[trim + idx]
            if (d >= 1e-6f) {
                finalL[idx] = (resultL[trim + idx] / d) * compensate
                finalR[idx] = (resultR[trim + idx] / d) * compensate
            }
        }
        return finalL to finalR
    }

    private fun chunkWeights(n: Int, overlap: Float): FloatArray {
        val w = FloatArray(n)
        val twoPi = 2.0f * PI.toFloat()
        for (k in 0 until n) {
            w[k] = if (overlap > 0f) {
                if (n == 1) 1f else 0.5f - 0.5f * cos(twoPi * k.toFloat() / (n - 1).toFloat())
            } else {
                1f
            }
        }
        return w
    }
}

/**
 * For a model whose primary stem is the vocals: the instrumental is the mix without them.
 */
fun instrumentalFromVocals(mix: FloatArray, vocals: FloatArray): FloatArray {
    require(mix.size == vocals.size) { "Mix and vocals must have the same length" }
    return FloatArray(mix.size) { mix[it] - vocals[it] }
}

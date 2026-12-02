package iad1tya.echo.music.karaoke

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer

/**
 * The MDX-Net model run by ONNX Runtime on the phone's processor: the [MdxNetwork] the separator calls once per chunk
 * (input [1, 4, dimF, dimT]). [threads] is bounded by the caller so the separation never takes every core while music
 * plays (rule 7). Close it when done: the session holds the model's weights in native memory.
 */
class KaraokeOnnxNetwork(modelFile: File, threads: Int) : MdxNetwork, AutoCloseable {
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String

    init {
        session = OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(threads.coerceAtLeast(1))
            options.setInterOpNumThreads(1)
            env.createSession(modelFile.absolutePath, options)
        }
        inputName = session.inputNames.first()
    }

    override fun run(input: FloatArray, dimF: Int, dimT: Int): FloatArray {
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 4, dimF.toLong(), dimT.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val output = result.get(0) as OnnxTensor
                val buffer = output.floatBuffer
                val out = FloatArray(buffer.remaining())
                buffer.get(out)
                return out
            }
        }
    }

    override fun close() {
        session.close()
    }
}

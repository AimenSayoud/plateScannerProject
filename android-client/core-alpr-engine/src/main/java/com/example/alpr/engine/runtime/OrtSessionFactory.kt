package com.example.alpr.engine.runtime

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession

/** Which execution provider a session actually ended up on. */
enum class ExecutionProvider { XNNPACK, CPU }

class CreatedSession(val session: OrtSession, val provider: ExecutionProvider)

/**
 * Creates ONNX Runtime sessions with XNNPACK when the runtime build includes it, otherwise
 * the default CPU provider. NNAPI is deliberately not used: it is deprecated since Android 15.
 * The provider actually selected is returned so callers can report it.
 */
class OrtSessionFactory(
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment(),
    private val intraOpThreads: Int = 2,
    private val preferXnnpack: Boolean = true
) {
    fun create(modelBytes: ByteArray): CreatedSession {
        if (preferXnnpack) {
            val options = baseOptions()
            try {
                options.addXnnpack(mapOf("intra_op_num_threads" to intraOpThreads.toString()))
                return CreatedSession(env.createSession(modelBytes, options), ExecutionProvider.XNNPACK)
            } catch (e: OrtException) {
                // This ONNX Runtime build has no XNNPACK provider (e.g. desktop JVM builds).
                options.close()
            }
        }
        return CreatedSession(env.createSession(modelBytes, baseOptions()), ExecutionProvider.CPU)
    }

    private fun baseOptions() = OrtSession.SessionOptions().apply {
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        setIntraOpNumThreads(intraOpThreads)
    }
}

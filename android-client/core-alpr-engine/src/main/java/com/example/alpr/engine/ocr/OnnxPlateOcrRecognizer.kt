package com.example.alpr.engine.ocr

import ai.onnxruntime.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections

/**
 * Result data holder for character sequence recognition.
 */
data class OcrPrediction(
    val text: String,
    val meanConfidence: Float,
    val charConfidences: FloatArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as OcrPrediction
        if (text != other.text) return false
        if (meanConfidence != other.meanConfidence) return false
        if (!charConfidences.contentEquals(other.charConfidences)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = text.hashCode()
        result = 31 * result + meanConfidence.hashCode()
        result = 31 * result + charConfidences.contentHashCode()
        return result
    }
}

/**
 * Fixed-Slot CCT Decoder matching fast-plate-ocr architecture.
 * Evaluates independent softmax distributions for each character position.
 */
fun decodeFastPlateOcr(
    logitsOrProbs: FloatArray,
    maxSlots: Int = 9,
    alphabet: String = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ_",
    padChar: Char = '_'
): OcrPrediction {
    val vocabSize = alphabet.length
    val sb = StringBuilder()
    val confs = mutableListOf<Float>()

    for (slot in 0 until maxSlots) {
        val offset = slot * vocabSize
        var bestIdx = 0
        var bestProb = logitsOrProbs[offset]
        for (c in 1 until vocabSize) {
            val p = logitsOrProbs[offset + c]
            if (p > bestProb) {
                bestProb = p
                bestIdx = c
            }
        }
        val ch = alphabet[bestIdx]
        if (ch != padChar) {
            sb.append(ch)
            confs.add(bestProb)
        }
    }
    val meanConf = if (confs.isNotEmpty()) confs.average().toFloat() else 0f
    return OcrPrediction(sb.toString(), meanConf, confs.toFloatArray())
}

/**
 * CTC Greedy Decoder matching PaddleOCR SVTR-Tiny architecture.
 * Collapses duplicate adjacent tokens and drops CTC blank tokens (index 0).
 */
fun decodeCtcGreedy(
    probs: FloatArray,
    timeSteps: Int = 40,
    dict: List<String>
): OcrPrediction {
    val dictSize = dict.size
    val sb = StringBuilder()
    val confs = mutableListOf<Float>()
    var prevIdx = 0 // index 0 is CTC blank

    for (t in 0 until timeSteps) {
        val offset = t * dictSize
        var bestIdx = 0
        var bestProb = probs[offset]
        for (c in 1 until dictSize) {
            val p = probs[offset + c]
            if (p > bestProb) {
                bestProb = p
                bestIdx = c
            }
        }
        // Collapse repeated adjacent tokens and skip CTC blank (index 0)
        if (bestIdx != 0 && bestIdx != prevIdx) {
            sb.append(dict[bestIdx])
            confs.add(bestProb)
        }
        prevIdx = bestIdx
    }
    val meanConf = if (confs.isNotEmpty()) confs.average().toFloat() else 0f
    return OcrPrediction(sb.toString(), meanConf, confs.toFloatArray())
}

/**
 * On-device sequence OCR recognizer utilizing ONNX Runtime Mobile.
 * Reuses a single direct FloatBuffer to eliminate memory allocation churn.
 */
class OnnxPlateOcrRecognizer(
    private val ortEnv: OrtEnvironment,
    modelBytes: ByteArray,
    sessionOptions: OrtSession.SessionOptions,
    private val maxSlots: Int = 9,
    private val alphabet: String = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ_",
    private val padChar: Char = '_'
) : AutoCloseable {

    private val session: OrtSession = ortEnv.createSession(modelBytes, sessionOptions)
    private val inputName: String = session.inputNames.iterator().next()
    private val inputShape = longArrayOf(1, 3, 64, 160)

    // Pre-allocated native buffer: 1 * 3 * 64 * 160 * 4 bytes = 122.88 KB
    private val directFloatBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(1 * 3 * 64 * 160 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val resizedMat = Mat(64, 160, CvType.CV_8UC3)
    private val rgbByteArray = ByteArray(64 * 160 * 3)

    @Synchronized
    fun recognizeLine(lineMat: Mat): OcrPrediction {
        // Resize to model input shape: width 160, height 64
        Imgproc.resize(lineMat, resizedMat, Size(160.0, 64.0))
        resizedMat.get(0, 0, rgbByteArray)

        // Pack planar NCHW float buffer in [0.0, 1.0]
        directFloatBuffer.rewind()
        val planeSize = 64 * 160
        for (c in 0..2) {
            for (i in 0 until planeSize) {
                val unsignedByte = rgbByteArray[i * 3 + c].toInt() and 0xFF
                directFloatBuffer.put(unsignedByte / 255.0f)
            }
        }
        directFloatBuffer.rewind()

        OnnxTensor.createTensor(ortEnv, directFloatBuffer, inputShape).use { inputTensor ->
            session.run(Collections.singletonMap(inputName, inputTensor)).use { results ->
                @Suppress("UNCHECKED_CAST")
                val output = results[0].value as Array<Array<FloatArray>>
                val slotProbs = output[0] // shape: [9, 37]

                // Flatten for decoder
                val flattened = FloatArray(maxSlots * alphabet.length)
                var idx = 0
                for (s in 0 until maxSlots) {
                    for (c in 0 until alphabet.length) {
                        flattened[idx++] = slotProbs[s][c]
                    }
                }

                return decodeFastPlateOcr(flattened, maxSlots, alphabet, padChar)
            }
        }
    }

    override fun close() {
        resizedMat.release()
        session.close()
    }
}

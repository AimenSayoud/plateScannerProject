package com.example.alpr.engine.ocr

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.example.alpr.engine.OcrContract
import com.example.alpr.engine.OcrDecoder
import com.example.alpr.engine.TensorDType
import com.example.alpr.engine.TensorLayout
import com.example.alpr.engine.preprocess.TensorPacker
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Sequence OCR over one rectified plate line, fully driven by [contract]
 * (input layout, dtype, size, colour channels, decoder, alphabet).
 */
class OnnxPlateOcrRecognizer(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val contract: OcrContract
) : AutoCloseable {

    private val resized = Mat()
    private val converted = Mat(contract.height, contract.width, if (contract.channels == 1) CvType.CV_8UC1 else CvType.CV_8UC3)
    private val packer = TensorPacker(contract.height, contract.width, contract.channels)
    private val inputShape = when (contract.layout) {
        TensorLayout.NHWC -> longArrayOf(1, contract.height.toLong(), contract.width.toLong(), contract.channels.toLong())
        TensorLayout.NCHW -> longArrayOf(1, contract.channels.toLong(), contract.height.toLong(), contract.width.toLong())
    }
    private val ctcDict: List<String> = listOf("<blank>") + contract.alphabet.map { it.toString() }

    init {
        require(contract.channels == 1 || contract.channels == 3) { "Unsupported channel count ${contract.channels}" }
    }

    /** Decoded text for a CV_8UC3 RGB plate crop. */
    @Synchronized
    fun recognizeLine(lineRgb: Mat): OcrPrediction {
        val probs = probabilities(lineRgb)
        return when (contract.decoder) {
            OcrDecoder.FIXED_SLOT -> decodeFixedSlot(probs, contract.maxSlots, contract.alphabet, contract.padChar)
            OcrDecoder.CTC -> decodeCtcGreedy(probs, probs.size / ctcDict.size, ctcDict)
        }
    }

    /** Raw model probabilities (flattened) for a CV_8UC3 RGB plate crop. */
    @Synchronized
    fun probabilities(lineRgb: Mat): FloatArray {
        Imgproc.resize(lineRgb, resized, Size(contract.width.toDouble(), contract.height.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
        val image = if (contract.channels == 1) {
            Imgproc.cvtColor(resized, converted, Imgproc.COLOR_RGB2GRAY)
            converted
        } else {
            resized
        }

        val tensor = when (contract.dtype) {
            TensorDType.UINT8 -> OnnxTensor.createTensor(env, packer.packUint8(image, contract.layout), inputShape, OnnxJavaType.UINT8)
            TensorDType.FLOAT32 -> OnnxTensor.createTensor(env, packer.packFloat(image, contract.layout, contract.mean, contract.std), inputShape)
        }
        tensor.use {
            session.run(mapOf(contract.inputName to it), setOf(contract.outputName)).use { result ->
                val buffer = (result.get(contract.outputName).get() as OnnxTensor).floatBuffer
                return FloatArray(buffer.remaining()).also { arr -> buffer.get(arr) }
            }
        }
    }

    override fun close() {
        resized.release()
        converted.release()
        session.close()
    }
}

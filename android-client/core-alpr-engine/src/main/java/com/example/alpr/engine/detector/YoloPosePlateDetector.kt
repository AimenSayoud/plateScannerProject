package com.example.alpr.engine.detector

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.example.alpr.engine.DetectorContract
import com.example.alpr.engine.TensorLayout
import com.example.alpr.engine.preprocess.Letterbox
import com.example.alpr.engine.preprocess.TensorPacker
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point

/** Best plate in a frame: score and corners [TL, TR, BR, BL] in source-image pixels. */
class PlateDetection(val score: Float, val clockwiseCorners: Array<Point>)

/**
 * Runs a YOLO pose plate detector exported with embedded NMS
 * (output [1, max_det, 6 + 3 * keypoints], coordinates in letterboxed input pixels).
 * Input: letterboxed RGB, NCHW float in [0, 1], matching Ultralytics training.
 */
class YoloPosePlateDetector(
    private val env: OrtEnvironment,
    private val session: OrtSession,
    private val contract: DetectorContract
) : AutoCloseable {

    private val size = contract.inputSize
    private val letterbox = Letterbox(size, contract.padValue)
    private val letterboxed = Mat(size, size, CvType.CV_8UC3)
    private val packer = TensorPacker(size, size, 3)
    private val inputShape = longArrayOf(1, 3, size.toLong(), size.toLong())
    private val rows = FloatArray(contract.maxDetections * contract.rowSize)

    init {
        require(contract.numKeypoints == 4) { "Plate detector must predict 4 corners, contract says ${contract.numKeypoints}" }
    }

    /** [roiRgb] is CV_8UC3 RGB. Returns the highest-scoring plate above [minConfidence], or null. */
    @Synchronized
    fun detectBestPlate(roiRgb: Mat, minConfidence: Float): PlateDetection? {
        val transform = letterbox.apply(roiRgb, letterboxed)
        val input = packer.packFloat(letterboxed, TensorLayout.NCHW)

        OnnxTensor.createTensor(env, input, inputShape).use { tensor ->
            session.run(mapOf(contract.inputName to tensor)).use { result ->
                val output = result.get(0) as OnnxTensor
                val buffer = output.floatBuffer
                val count = minOf(buffer.remaining(), rows.size)
                buffer.get(rows, 0, count)

                // First maximum wins, exactly like numpy.argmax in the Python reference
                val stride = contract.rowSize
                var best = -1
                var bestScore = Float.NEGATIVE_INFINITY
                for (r in 0 until count / stride) {
                    val score = rows[r * stride + 4]
                    if (score > bestScore) {
                        bestScore = score
                        best = r
                    }
                }
                if (best < 0 || bestScore < minConfidence) return null

                val base = best * stride + 6
                val corners = Array(4) { k ->
                    transform.toSource(rows[base + k * 3].toDouble(), rows[base + k * 3 + 1].toDouble())
                }
                return PlateDetection(bestScore, corners)
            }
        }
    }

    override fun close() {
        letterbox.release()
        letterboxed.release()
        session.close()
    }
}

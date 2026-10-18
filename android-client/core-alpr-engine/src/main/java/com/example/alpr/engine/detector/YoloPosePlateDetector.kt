package com.example.alpr.engine.detector

import ai.onnxruntime.*
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections

data class PlateDetection(
    val score: Float,
    val clockwiseCorners: Array<Point> // [TL, TR, BR, BL] in original ROI coordinates
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as PlateDetection
        if (score != other.score) return false
        if (!clockwiseCorners.contentEquals(other.clockwiseCorners)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = score.hashCode()
        result = 31 * result + clockwiseCorners.contentHashCode()
        return result
    }
}

/**
 * Runs Ultralytics YOLO11n-pose 4-corner plate detector via ONNX Runtime Mobile.
 * Utilizes a pre-allocated Direct Native ByteBuffer (1.76 MB) to achieve zero GC heap allocations.
 */
class YoloPosePlateDetector(
    private val ortEnv: OrtEnvironment,
    modelBytes: ByteArray,
    sessionOptions: OrtSession.SessionOptions
) : AutoCloseable {

    private val session: OrtSession = ortEnv.createSession(modelBytes, sessionOptions)
    private val inputName: String = session.inputNames.iterator().next()
    private val inputShape = longArrayOf(1, 3, 384, 384)

    // Pre-allocated Direct Native Buffer (1 * 3 * 384 * 384 * 4 bytes = 1.76 MB, zero GC churn)
    private val directFloatBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(1 * 3 * 384 * 384 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    private val resizedMat = Mat(384, 384, CvType.CV_8UC3)
    private val rgbByteArray = ByteArray(384 * 384 * 3)

    /**
     * Runs YOLO11n-pose exported with nms=True (Output shape: [1, max_det, 18])
     * Row format: [x1, y1, x2, y2, score, class_id, kx0, ky0, kv0, kx1, ky1, kv1, kx2, ky2, kv2, kx3, ky3, kv3]
     */
    @Synchronized
    fun detectBestPlate(roiRgbMat: Mat, minConfidence: Float = 0.45f): PlateDetection? {
        val origW = roiRgbMat.cols().toDouble()
        val origH = roiRgbMat.rows().toDouble()

        // Resize ROI to model input resolution 384x384
        Imgproc.resize(roiRgbMat, resizedMat, Size(384.0, 384.0))
        resizedMat.get(0, 0, rgbByteArray)

        // Pack planar NCHW float buffer in [0.0, 1.0]
        directFloatBuffer.rewind()
        val planeSize = 384 * 384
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
                val topRow = output[0].firstOrNull() ?: return null

                val score = topRow[4]
                if (score < minConfidence) return null

                // Project 4 corner keypoints back to original ROI dimensions
                val scaleX = origW / 384.0
                val scaleY = origH / 384.0

                val corners = arrayOf(
                    Point(topRow[6] * scaleX, topRow[7] * scaleY),   // KP 0: TL
                    Point(topRow[9] * scaleX, topRow[10] * scaleY),  // KP 1: TR
                    Point(topRow[12] * scaleX, topRow[13] * scaleY), // KP 2: BR
                    Point(topRow[15] * scaleX, topRow[16] * scaleY)  // KP 3: BL
                )

                return PlateDetection(score, corners)
            }
        }
    }

    override fun close() {
        resizedMat.release()
        session.close()
    }
}

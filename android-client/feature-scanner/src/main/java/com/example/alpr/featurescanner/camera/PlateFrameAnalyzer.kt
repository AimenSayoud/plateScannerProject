package com.example.alpr.featurescanner.camera

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.alpr.engine.AlprPipelineCoordinator
import com.example.alpr.engine.PlateScanResult
import com.example.alpr.featurescanner.thermal.ThermalStateMachine
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc

/** One analysed frame, in upright-frame pixel coordinates. */
class FrameOutcome(
    val frameWidth: Int,
    val frameHeight: Int,
    val roi: Roi,
    /** Null when no plate was detected; corners are already shifted into frame coordinates. */
    val result: PlateScanResult?,
    val cornersInFrame: Array<Point>?,
    val analysisTimeMs: Long
)

/**
 * CameraX analyzer for OUTPUT_IMAGE_FORMAT_RGBA_8888 frames. Converts with row-stride awareness,
 * applies the sensor rotation, crops the reticle ROI and runs the pipeline. Buffers are reused
 * across frames; the ImageProxy is always closed.
 */
class PlateFrameAnalyzer(
    private val coordinator: AlprPipelineCoordinator,
    private val thermal: ThermalStateMachine,
    private val regionCode: () -> String,
    private val captureCrop: (isLocked: Boolean, ocrConfidence: Float) -> Boolean,
    private val onOutcome: (FrameOutcome) -> Unit
) : ImageAnalysis.Analyzer {

    private var rowBytes = ByteArray(0)
    private var frameBytes = ByteArray(0)
    private val rgba = Mat()
    private val rgb = Mat()
    private val upright = Mat()

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        try {
            if (!thermal.shouldProcessFrame(now)) return
            val start = System.nanoTime()
            val frame = toUprightRgb(image)
            val roi = ScannerGeometry.roiFor(frame.cols(), frame.rows())
            val roiMat = Mat(frame, Rect(roi.left, roi.top, roi.width, roi.height))
            val result = try {
                coordinator.processFrame(roiMat, regionCode(), now, captureCrop)
            } finally {
                roiMat.release()
            }
            thermal.onFrameEvaluated(result != null, result?.isLocked == true, now)
            val shifted = result?.corners?.map { Point(it.x + roi.left, it.y + roi.top) }?.toTypedArray()
            onOutcome(FrameOutcome(frame.cols(), frame.rows(), roi, result, shifted, (System.nanoTime() - start) / 1_000_000))
        } finally {
            image.close()
        }
    }

    private fun toUprightRgb(image: ImageProxy): Mat {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        val packedRow = width * 4
        val buffer = plane.buffer.duplicate()
        if (rgba.rows() != height || rgba.cols() != width) rgba.create(height, width, CvType.CV_8UC4)

        if (plane.rowStride == packedRow) {
            if (frameBytes.size != packedRow * height) frameBytes = ByteArray(packedRow * height)
            buffer.rewind()
            buffer.get(frameBytes)
            rgba.put(0, 0, frameBytes)
        } else {
            if (rowBytes.size != packedRow) rowBytes = ByteArray(packedRow)
            for (y in 0 until height) {
                buffer.position(y * plane.rowStride)
                buffer.get(rowBytes, 0, packedRow)
                rgba.put(y, 0, rowBytes)
            }
        }
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)

        return when (image.imageInfo.rotationDegrees) {
            90 -> upright.also { Core.rotate(rgb, it, Core.ROTATE_90_CLOCKWISE) }
            180 -> upright.also { Core.rotate(rgb, it, Core.ROTATE_180) }
            270 -> upright.also { Core.rotate(rgb, it, Core.ROTATE_90_COUNTERCLOCKWISE) }
            else -> rgb
        }
    }

    fun release() {
        rgba.release()
        rgb.release()
        upright.release()
    }
}

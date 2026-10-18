package com.example.alpr.featurescanner.analyzer

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.example.alpr.engine.AlprPipelineCoordinator
import com.example.alpr.engine.PlateScanResult
import com.example.alpr.featurescanner.thermal.ThermalStateMachine
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.nio.ByteBuffer

/**
 * CameraX ImageAnalysis.Analyzer integrating AlprPipelineCoordinator with ThermalStateMachine.
 * Strictly guarantees imageProxy.close() is invoked on every single frame to prevent CameraX buffer starvation.
 */
class AlprCameraAnalyzer(
    private val coordinator: AlprPipelineCoordinator,
    private val thermalStateMachine: ThermalStateMachine,
    private val onResult: (PlateScanResult?) -> Unit,
    private val onFpsUpdate: (Int, Long) -> Unit
) : ImageAnalysis.Analyzer {

    var activeRegionCode: String = "FR"
    private var frameCount = 0
    private var fpsTimer = System.currentTimeMillis()

    override fun analyze(imageProxy: ImageProxy) {
        val nowMs = System.currentTimeMillis()

        // 1. Thermal & Battery throttle check
        if (!thermalStateMachine.shouldProcessFrame(nowMs)) {
            imageProxy.close()
            return
        }

        var roiRgbMat: Mat? = null
        try {
            // 2. Convert CameraX YUV_420_888 to OpenCV RGB Mat
            roiRgbMat = yuv420ToRgbMat(imageProxy)

            // 3. Process frame through 5-stage ALPR pipeline
            val scanResult: PlateScanResult? = coordinator.processFrame(
                roiRgbMat = roiRgbMat,
                activeRegionCode = activeRegionCode,
                nowMs = nowMs
            )

            // 4. Update thermal state machine
            val hasDetection = scanResult?.corners != null
            val isLocked = scanResult?.isLockedConsensus ?: false
            thermalStateMachine.onFrameEvaluated(hasDetection, isLocked, nowMs)

            // 5. Notify UI state flow
            onResult(scanResult)

            // 6. Update FPS telemetry
            frameCount++
            if (nowMs - fpsTimer >= 1000L) {
                val latency = scanResult?.processingTimeMs ?: 0L
                onFpsUpdate(frameCount, latency)
                frameCount = 0
                fpsTimer = nowMs
            }

        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            // CRITICAL: Release OpenCV Mat and CameraX buffer
            roiRgbMat?.release()
            imageProxy.close()
        }
    }

    /**
     * Converts YUV planes into a standard 8-bit RGB Mat.
     */
    private fun yuv420ToRgbMat(imageProxy: ImageProxy): Mat {
        val yPlane = imageProxy.planes[0]
        val width = imageProxy.width
        val height = imageProxy.height

        // Extract luminance (Y) plane for high-speed edge & detector processing
        val yBuffer: ByteBuffer = yPlane.buffer
        val yBytes = ByteArray(yBuffer.remaining())
        yBuffer.get(yBytes)

        val grayMat = Mat(height, width, CvType.CV_8UC1)
        grayMat.put(0, 0, yBytes)

        val rgbMat = Mat(height, width, CvType.CV_8UC3)
        Imgproc.cvtColor(grayMat, rgbMat, Imgproc.COLOR_GRAY2RGB)
        grayMat.release()

        return rgbMat
    }
}

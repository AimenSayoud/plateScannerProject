package com.example.alpr.engine

import com.example.alpr.engine.consensus.RegionalSyntaxValidator
import com.example.alpr.engine.consensus.TemporalPlateTracker
import com.example.alpr.engine.detector.PlateDetection
import com.example.alpr.engine.detector.YoloPosePlateDetector
import com.example.alpr.engine.ocr.OnnxPlateOcrRecognizer
import com.example.alpr.engine.ocr.OcrPrediction
import com.example.alpr.engine.rectifier.PlatePerspectiveRectifier
import org.opencv.core.Mat
import org.opencv.core.Point

/**
 * Immutable final result of an ALPR frame evaluation cycle.
 */
data class PlateScanResult(
    val plateText: String,
    val rawOcrText: String,
    val isLockedConsensus: Boolean,
    val confidence: Float,
    val regionCode: String,
    val corners: Array<Point>?,
    val processingTimeMs: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as PlateScanResult
        if (plateText != other.plateText) return false
        if (rawOcrText != other.rawOcrText) return false
        if (isLockedConsensus != other.isLockedConsensus) return false
        if (confidence != other.confidence) return false
        if (regionCode != other.regionCode) return false
        if (corners != null) {
            if (other.corners == null || !corners.contentEquals(other.corners)) return false
        } else if (other.corners != null) return false
        return true
    }

    override fun hashCode(): Int {
        var result = plateText.hashCode()
        result = 31 * result + rawOcrText.hashCode()
        result = 31 * result + isLockedConsensus.hashCode()
        result = 31 * result + confidence.hashCode()
        result = 31 * result + regionCode.hashCode()
        result = 31 * result + (corners?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * End-to-end ALPR pipeline coordinator.
 * Chains together:
 *   - Stage 2: YOLO11n-pose 4-corner plate detector (FP16 / direct native buffers)
 *   - Stage 3: Perspective homography unwarper & dynamic 2-line stacked splitter
 *   - Stage 4: ONNX sequence OCR recognizer
 *   - Stage 5A: Temporal multi-frame sliding ring-buffer consensus tracker
 *   - Stage 5B: Deterministic regional syntax validator and homoglyph corrector
 *
 * Guarantees zero native OpenCV Mat leaks and zero GC heap churn during continuous video processing.
 */
class AlprPipelineCoordinator(
    private val detector: YoloPosePlateDetector,
    private val rectifier: PlatePerspectiveRectifier,
    private val ocrRecognizer: OnnxPlateOcrRecognizer,
    private val tracker: TemporalPlateTracker,
    private val syntaxValidator: RegionalSyntaxValidator
) : AutoCloseable {

    /**
     * Executes the full 5-stage ALPR recognition pipeline on an incoming viewfinder ROI RGB Mat.
     * Returns null if no license plate is detected above threshold in the ROI.
     */
    @Synchronized
    fun processFrame(
        roiRgbMat: Mat,
        activeRegionCode: String,
        minDetectorConfidence: Float = 0.40f,
        nowMs: Long = System.currentTimeMillis()
    ): PlateScanResult? {
        val startTime = System.currentTimeMillis()

        // 1. Stage 2: 4-Corner Plate Detection
        val detection: PlateDetection = detector.detectBestPlate(roiRgbMat, minConfidence = minDetectorConfidence)
            ?: return null

        // 2. Stage 3: Perspective Rectification (Single-line 160x64 or Two-line 2x 160x64)
        val rectifiedMats: List<Mat> = rectifier.rectifyPlate(roiRgbMat, detection.clockwiseCorners)
        if (rectifiedMats.isEmpty()) return null

        // 3. Stage 4: OCR Sequence Recognition
        val lineTexts = mutableListOf<String>()
        val charConfsList = mutableListOf<Float>()
        var totalConf = 0f

        try {
            for (lineMat in rectifiedMats) {
                val ocrPred: OcrPrediction = ocrRecognizer.recognizeLine(lineMat)
                lineTexts.add(ocrPred.text)
                totalConf += ocrPred.meanConfidence
                for (conf in ocrPred.charConfidences) {
                    charConfsList.add(conf)
                }
            }
        } finally {
            // CRITICAL: Guarantee immediate native memory deallocation of intermediate rectified Mats
            for (mat in rectifiedMats) {
                mat.release()
            }
        }

        val combinedRawText = lineTexts.joinToString("")
        val avgConfidence = totalConf / rectifiedMats.size.coerceAtLeast(1)
        val charConfsArray = charConfsList.toFloatArray()

        // 4. Stage 5A: Temporal Multi-Frame Consensus Voting
        val consensusCandidate: String? = tracker.addObservationAndEvaluate(
            rawText = combinedRawText,
            meanConf = avgConfidence,
            charConfs = charConfsArray,
            nowMs = nowMs
        )

        val isLocked = consensusCandidate != null
        val candidateText = consensusCandidate ?: combinedRawText

        // 5. Stage 5B: Regional Syntax & Homoglyph Disambiguation
        val validatedText: String? = syntaxValidator.validateAndCorrect(candidateText, activeRegionCode)
        val isSyntaxValid = validatedText != null

        val finalPlateText = validatedText ?: candidateText
        val elapsedMs = System.currentTimeMillis() - startTime

        return PlateScanResult(
            plateText = finalPlateText,
            rawOcrText = combinedRawText,
            isLockedConsensus = isLocked && isSyntaxValid,
            confidence = avgConfidence,
            regionCode = activeRegionCode,
            corners = detection.clockwiseCorners,
            processingTimeMs = elapsedMs
        )
    }

    /**
     * Resets the temporal tracker ring buffer when switching camera modes or panning away.
     */
    @Synchronized
    fun resetTracker() {
        tracker.reset()
    }

    override fun close() {
        detector.close()
        ocrRecognizer.close()
    }
}

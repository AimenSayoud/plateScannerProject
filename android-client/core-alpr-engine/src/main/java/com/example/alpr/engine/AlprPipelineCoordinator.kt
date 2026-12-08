package com.example.alpr.engine

import com.example.alpr.engine.consensus.PlateBox
import com.example.alpr.engine.consensus.RegionalSyntaxValidator
import com.example.alpr.engine.consensus.TemporalPlateTracker
import com.example.alpr.engine.detector.YoloPosePlateDetector
import com.example.alpr.engine.ocr.OnnxPlateOcrRecognizer
import com.example.alpr.engine.rectifier.PlatePerspectiveRectifier
import com.example.alpr.engine.rectifier.PlateQuadExpander
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc

/** Result of one analysed frame in which a plate was detected. Contains no native memory. */
class PlateScanResult(
    /** Validated plate when locked, otherwise the best current reading. */
    val plateText: String,
    val rawOcrText: String,
    /** True once multi-frame consensus agreed and the region syntax accepted the plate. */
    val isLocked: Boolean,
    val ocrConfidence: Float,
    val detectorScore: Float,
    val regionCode: String,
    /** [TL, TR, BR, BL] in ROI pixel coordinates. */
    val corners: Array<Point>,
    /** JPEG of the rectified plate crop; only encoded when [captureCrop] said so. */
    val cropJpeg: ByteArray?,
    val processingTimeMs: Long
)

/** Single-photo analysis for photo mode, the debug view and label mode. No temporal voting. */
class StillAnalysis(
    /** Null when the corners came from the user rather than the detector. */
    val detectorScore: Float?,
    /** [TL, TR, BR, BL] in pixels of the analysed image. */
    val corners: Array<Point>,
    /** JPEG of the rectified plate crop exactly as the OCR saw it. */
    val cropJpeg: ByteArray,
    val rawText: String,
    val charConfidences: FloatArray,
    /** Text accepted (and possibly corrected) by the region rules, or null. */
    val validatedText: String?
)

/**
 * Chains detector -> rectifier -> OCR -> temporal consensus -> regional syntax validation.
 * The rectified crop is released before returning; results carry no native memory.
 */
class AlprPipelineCoordinator(
    private val detector: YoloPosePlateDetector,
    private val rectifier: PlatePerspectiveRectifier,
    private val ocr: OnnxPlateOcrRecognizer,
    private val tracker: TemporalPlateTracker,
    private val validator: RegionalSyntaxValidator,
    private val minDetectorConfidence: Float = 0.45f
) : AutoCloseable {

    /**
     * Processes one RGB region of interest. Returns null when no plate is detected.
     * [captureCrop] decides from the OCR confidence and lock state whether to JPEG-encode the crop.
     */
    @Synchronized
    fun processFrame(
        roiRgb: Mat,
        regionCode: String,
        nowMs: Long = System.currentTimeMillis(),
        captureCrop: (isLocked: Boolean, ocrConfidence: Float) -> Boolean = { locked, _ -> locked }
    ): PlateScanResult? {
        val start = System.nanoTime()
        val detection = detector.detectBestPlate(roiRgb, minDetectorConfidence) ?: return null
        val corners = detection.clockwiseCorners
        val paddedCorners = PlateQuadExpander.expand(corners)

        val crop = rectifier.rectifyPlate(roiRgb, paddedCorners)

        val raw: String
        var cropJpeg: ByteArray? = null
        val ocrConfidence: Float
        val consensus: String?
        val validated: String?
        try {
            val prediction = ocr.recognizeLine(crop)
            raw = prediction.text
            ocrConfidence = prediction.meanConfidence

            val box = PlateBox.fromCorners(
                DoubleArray(4) { corners[it].x },
                DoubleArray(4) { corners[it].y }
            )
            consensus = tracker.addObservationAndEvaluate(raw, ocrConfidence, prediction.charConfidences, box, nowMs)
            validated = consensus?.let { validator.validateAndCorrect(it, regionCode) }

            if (captureCrop(validated != null, ocrConfidence)) {
                cropJpeg = encodeJpeg(crop)
            }
        } finally {
            crop.release()
        }

        return PlateScanResult(
            plateText = validated ?: consensus ?: raw,
            rawOcrText = raw,
            isLocked = validated != null,
            ocrConfidence = ocrConfidence,
            detectorScore = detection.score,
            regionCode = regionCode,
            corners = corners,
            cropJpeg = cropJpeg,
            processingTimeMs = (System.nanoTime() - start) / 1_000_000
        )
    }

    /** Detects and reads the best plate in a still photo, or returns null if none passes [minConfidence]. */
    @Synchronized
    fun analyzeStill(imageRgb: Mat, regionCode: String, minConfidence: Float = minDetectorConfidence): StillAnalysis? {
        val detection = detector.detectBestPlate(imageRgb, minConfidence) ?: return null
        val rawCorners = detection.clockwiseCorners
        val paddedCorners = PlateQuadExpander.expand(rawCorners)
        return read(imageRgb, paddedCorners, regionCode, detection.score, reportedCorners = rawCorners)
    }

    /**
     * Single-detector, multi-margin still-photo pass for Photo Scan.
     * Evaluates the fast INT8 OCR across horizontal width expansions (`0%`, `+8%`, `+16%`, `+24%`)
     * along the plate's horizontal axis and picks the highest-confidence validated reading,
     * returning [StillAnalysis] with [StillAnalysis.corners] set to the winning margin.
     */
    @Synchronized
    fun analyzeStillMultiMargin(
        imageRgb: Mat,
        regionCode: String,
        minConfidence: Float = minDetectorConfidence,
        expansions: List<Pair<Double, Double>> = PlateQuadExpander.STILL_MULTI_MARGINS
    ): StillAnalysis? {
        val detection = detector.detectBestPlate(imageRgb, minConfidence) ?: return null
        return evaluateMarginsWithCorners(
            imageRgb = imageRgb,
            baseCorners = detection.clockwiseCorners,
            regionCode = regionCode,
            score = detection.score,
            expansions = expansions
        )
    }

    /** Evaluates [expansions] around [baseCorners] and returns the highest-confidence valid reading. */
    @Synchronized
    fun evaluateMarginsWithCorners(
        imageRgb: Mat,
        baseCorners: Array<Point>,
        regionCode: String,
        score: Float? = null,
        expansions: List<Pair<Double, Double>> = PlateQuadExpander.STILL_MULTI_MARGINS
    ): StillAnalysis {
        require(expansions.isNotEmpty()) { "At least one margin expansion is required" }
        var best: StillAnalysis? = null
        for ((wExp, hExp) in expansions) {
            val candCorners = PlateQuadExpander.expand(baseCorners, wExp, hExp)
            val cand = read(imageRgb, candCorners, regionCode, score)
            if (best == null || isBetterMarginCandidate(cand, best)) {
                best = cand
            }
        }
        return best!!
    }

    /** Reads the plate inside user-supplied corners (label mode), skipping the detector. */
    @Synchronized
    fun readWithCorners(imageRgb: Mat, corners: Array<Point>, regionCode: String): StillAnalysis =
        read(imageRgb, corners, regionCode, null)

    private fun read(
        imageRgb: Mat,
        cropCorners: Array<Point>,
        regionCode: String,
        score: Float?,
        reportedCorners: Array<Point> = cropCorners
    ): StillAnalysis {
        val crop = rectifier.rectifyPlate(imageRgb, cropCorners)
        try {
            val prediction = ocr.recognizeLine(crop)
            return StillAnalysis(
                detectorScore = score,
                corners = reportedCorners,
                cropJpeg = encodeJpeg(crop),
                rawText = prediction.text,
                charConfidences = prediction.charConfidences,
                validatedText = validator.validateAndCorrect(prediction.text, regionCode)
            )
        } finally {
            crop.release()
        }
    }

    private fun isBetterMarginCandidate(cand: StillAnalysis, best: StillAnalysis): Boolean {
        val candValid = cand.validatedText != null
        val bestValid = best.validatedText != null
        if (candValid != bestValid) return candValid

        val candConf = meanConfidence(cand.charConfidences)
        val bestConf = meanConfidence(best.charConfidences)
        val candKey = cand.validatedText ?: cand.rawText
        val bestKey = best.validatedText ?: best.rawText
        return if (candKey == bestKey) {
            candConf > bestConf + 0.01f
        } else {
            candConf > bestConf
        }
    }

    private fun meanConfidence(confs: FloatArray): Float {
        if (confs.isEmpty()) return 0f
        var sum = 0f
        for (c in confs) sum += c
        return sum / confs.size
    }

    @Synchronized
    fun resetTracker() = tracker.reset()

    override fun close() {
        detector.close()
        ocr.close()
    }

    private fun encodeJpeg(rgb: Mat): ByteArray {
        val bgr = Mat()
        val bytes = MatOfByte()
        try {
            Imgproc.cvtColor(rgb, bgr, Imgproc.COLOR_RGB2BGR)
            Imgcodecs.imencode(".jpg", bgr, bytes)
            return bytes.toArray()
        } finally {
            bgr.release()
            bytes.release()
        }
    }
}

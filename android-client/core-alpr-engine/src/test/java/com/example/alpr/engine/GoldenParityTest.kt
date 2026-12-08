package com.example.alpr.engine

import ai.onnxruntime.OrtEnvironment
import com.example.alpr.engine.detector.YoloPosePlateDetector
import com.example.alpr.engine.ocr.OnnxPlateOcrRecognizer
import com.example.alpr.engine.rectifier.PlatePerspectiveRectifier
import com.example.alpr.engine.runtime.OrtSessionFactory
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * Cross-language parity: the Kotlin detector, rectifier and OCR must reproduce the Python
 * reference pipeline's outputs on every golden image (shared-specs/golden-test-suite).
 * Tolerances come from golden-test-suite/gates.json.
 */
class GoldenParityTest {

    companion object {
        private lateinit var detector: YoloPosePlateDetector
        private lateinit var ocr: OnnxPlateOcrRecognizer
        private lateinit var rectifier: PlatePerspectiveRectifier
        private lateinit var expected: JSONObject
        private lateinit var gates: JSONObject

        @BeforeClass
        @JvmStatic
        fun loadModels() {
            OpenCvTest.ensureLoaded()
            val modelsDir = File(System.getProperty("alpr.modelsDir") ?: error("alpr.modelsDir not set"))
            val manifest = JSONObject(File(modelsDir, "manifest.json").readText()).getJSONObject("models")
            expected = JSONObject(SharedSpecs.read("golden-test-suite/expected.json"))
            gates = JSONObject(SharedSpecs.read("golden-test-suite/gates.json"))

            val env = OrtEnvironment.getEnvironment()
            val sessions = OrtSessionFactory(env, intraOpThreads = 1)
            val det = manifest.getJSONObject("detector")
            val rec = manifest.getJSONObject("ocr")
            val detFile = File(modelsDir, det.getString("file"))
            val recFile = File(modelsDir, rec.getString("file"))
            assumeTrue("Trained ONNX weights withheld from public repo", detFile.exists() && recFile.exists())
            for (role in listOf("detector", "ocr")) {
                val goldenSha = expected.getJSONObject("models").getJSONObject(role).getString("sha256")
                check(goldenSha == manifest.getJSONObject(role).getString("sha256")) {
                    "Golden suite is stale for $role; regenerate with build_golden_suite.py"
                }
            }
            detector = YoloPosePlateDetector(env, sessions.create(File(modelsDir, det.getString("file")).readBytes()).session,
                DetectorContract.fromJson(det.getJSONObject("contract")))
            val ocrContract = OcrContract.fromJson(rec.getJSONObject("contract"))
            ocr = OnnxPlateOcrRecognizer(env, sessions.create(File(modelsDir, rec.getString("file")).readBytes()).session, ocrContract)
            rectifier = PlatePerspectiveRectifier(ocrContract.width, ocrContract.height)
        }

        @AfterClass
        @JvmStatic
        fun close() {
            if (::detector.isInitialized) detector.close()
            if (::ocr.isInitialized) ocr.close()
        }
    }

    private fun loadRgb(relative: String): Mat {
        val bgr = Imgcodecs.imread(File(SharedSpecs.dir, "golden-test-suite/$relative").absolutePath)
        check(!bgr.empty()) { "cannot read $relative" }
        return Mat().also { Imgproc.cvtColor(bgr, it, Imgproc.COLOR_BGR2RGB) }
    }

    private fun points(arr: org.json.JSONArray) = Array(4) { Point(arr.getJSONArray(it).getDouble(0), arr.getJSONArray(it).getDouble(1)) }

    @Test
    fun kotlinMatchesPythonOnEveryGoldenImage() {
        val cases = expected.getJSONArray("cases")
        val maxCorner = gates.getDouble("kotlin_max_corner_diff_px")
        val maxProb = gates.getDouble("kotlin_max_ocr_prob_diff")
        var worstCorner = 0.0
        var worstProb = 0.0
        val textMismatches = mutableListOf<String>()

        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val py = case.getJSONObject("python")
            val image = loadRgb(case.getString("image"))

            val det = detector.detectBestPlate(image, minConfidence = 0f) ?: error("${case.getString("id")}: no detection at threshold 0")
            val pyCorners = points(py.getJSONArray("detector_corners"))
            for (k in 0 until 4) {
                worstCorner = max(worstCorner, max(abs(det.clockwiseCorners[k].x - pyCorners[k].x), abs(det.clockwiseCorners[k].y - pyCorners[k].y)))
            }

            val crop = rectifier.rectifyPlate(image, points(case.getJSONObject("ground_truth").getJSONArray("corners")))
            val probs = ocr.probabilities(crop)
            val pyProbs = py.getJSONArray("ocr_probs_on_gt_crop")
            for (j in probs.indices) worstProb = max(worstProb, abs(probs[j] - pyProbs.getDouble(j)))
            val text = ocr.recognizeLine(crop).text
            if (text != py.getString("ocr_text_on_gt_crop")) textMismatches += "${case.getString("id")}: kotlin=$text python=${py.getString("ocr_text_on_gt_crop")}"
            crop.release()
            image.release()
        }

        println("GoldenParity: ${cases.length()} cases, max corner diff $worstCorner px, max OCR prob diff $worstProb")
        assertTrue("max corner diff $worstCorner px > $maxCorner", worstCorner <= maxCorner)
        assertTrue("max OCR probability diff $worstProb > $maxProb", worstProb <= maxProb)
        assertTrue("OCR text mismatches:\n" + textMismatches.joinToString("\n"), textMismatches.isEmpty())
    }
}

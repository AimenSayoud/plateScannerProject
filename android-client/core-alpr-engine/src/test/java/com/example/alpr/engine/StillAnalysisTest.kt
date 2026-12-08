package com.example.alpr.engine

import com.example.alpr.engine.rectifier.PlateQuadExpander
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.abs

/** Photo-mode paths (analyzeStill / readWithCorners) through the same factory the app uses. */
class StillAnalysisTest {

    private fun engine(): AlprEngine {
        OpenCvTest.ensureLoaded()
        val modelsDir = File(System.getProperty("alpr.modelsDir")!!)
        val models = JSONObject(File(modelsDir, "manifest.json").readText()).getJSONObject("models")
        val det = models.getJSONObject("detector")
        val ocr = models.getJSONObject("ocr")
        val detFile = File(modelsDir, det.getString("file"))
        val ocrFile = File(modelsDir, ocr.getString("file"))
        assumeTrue("Trained ONNX weights withheld from public repo", detFile.exists() && ocrFile.exists())
        return AlprEngineFactory.create(
            detFile.readBytes(), det.getJSONObject("contract"),
            ocrFile.readBytes(), ocr.getJSONObject("contract"),
            SharedSpecs.read("regional_syntax_rules.json"), intraOpThreads = 1
        )
    }

    @Test
    fun stillPathsMatchPythonOnGoldenImages() {
        val cases = JSONObject(SharedSpecs.read("golden-test-suite/expected.json")).getJSONArray("cases")
        engine().use { e ->
            for (i in 0 until cases.length()) {
                val case = cases.getJSONObject(i)
                val bgr = Imgcodecs.imread(File(SharedSpecs.dir, "golden-test-suite/" + case.getString("image")).absolutePath)
                val rgb = Mat().also { Imgproc.cvtColor(bgr, it, Imgproc.COLOR_BGR2RGB) }
                val py = case.getJSONObject("python")

                val still = e.coordinator.analyzeStill(rgb, case.getString("region"), minConfidence = 0f)
                assertNotNull(case.getString("id"), still)
                val pyCorners = py.getJSONArray("detector_corners")
                for (k in 0 until 4) {
                    assertTrue(abs(still!!.corners[k].x - pyCorners.getJSONArray(k).getDouble(0)) < 0.01)
                    assertTrue(abs(still.corners[k].y - pyCorners.getJSONArray(k).getDouble(1)) < 0.01)
                }

                val gt = case.getJSONObject("ground_truth").getJSONArray("corners")
                val gtCorners = Array(4) { Point(gt.getJSONArray(it).getDouble(0), gt.getJSONArray(it).getDouble(1)) }
                val read = e.coordinator.readWithCorners(rgb, gtCorners, case.getString("region"))
                assertEquals(case.getString("id"), py.getString("ocr_text_on_gt_crop"), read.rawText)
                assertTrue(read.cropJpeg.size > 100)

                val multi = e.coordinator.analyzeStillMultiMargin(rgb, case.getString("region"), minConfidence = 0f)
                assertNotNull(case.getString("id"), multi)
                assertEquals(case.getString("id"), case.getJSONObject("ground_truth").getString("plate"), multi!!.validatedText)

                rgb.release()
                bgr.release()
            }
        }
    }

    @Test
    fun multiMarginRecoversHorizontallyClippedLeadingAndTrailingDigits() {
        val cases = JSONObject(SharedSpecs.read("golden-test-suite/expected.json")).getJSONArray("cases")
        val case = cases.getJSONObject(0)
        val bgr = Imgcodecs.imread(File(SharedSpecs.dir, "golden-test-suite/" + case.getString("image")).absolutePath)
        val rgb = Mat().also { Imgproc.cvtColor(bgr, it, Imgproc.COLOR_BGR2RGB) }
        val gtJson = case.getJSONObject("ground_truth").getJSONArray("corners")
        val gtCorners = Array(4) { Point(gtJson.getJSONArray(it).getDouble(0), gtJson.getJSONArray(it).getDouble(1)) }
        val gtPlate = case.getJSONObject("ground_truth").getString("plate")

        try {
            engine().use { e ->
                // Shrink quad horizontally by -16% to simulate a shadow-clipped tight crop
                val clippedCorners = PlateQuadExpander.expand(gtCorners, widthExpansion = -0.16, heightExpansion = 0.0)
                val recovered = e.coordinator.evaluateMarginsWithCorners(
                    imageRgb = rgb,
                    baseCorners = clippedCorners,
                    regionCode = case.getString("region")
                )
                assertEquals(gtPlate, recovered.validatedText)
                val clippedWidth = clippedCorners[1].x - clippedCorners[0].x
                val recoveredWidth = recovered.corners[1].x - recovered.corners[0].x
                assertTrue("Winning margin should expand wider than the clipped box", recoveredWidth > clippedWidth)
            }
        } finally {
            rgb.release()
            bgr.release()
        }
    }
}

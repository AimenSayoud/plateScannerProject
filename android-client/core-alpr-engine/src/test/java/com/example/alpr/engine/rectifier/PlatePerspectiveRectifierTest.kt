package com.example.alpr.engine.rectifier

import com.example.alpr.engine.OpenCvTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

class PlatePerspectiveRectifierTest {

    @Before
    fun loadOpenCv() = OpenCvTest.ensureLoaded()

    private val rectifier = PlatePerspectiveRectifier(outWidth = 128, outHeight = 64)

    @Test
    fun plateIsUnwarpedToOcrInputSize() {
        val roi = Mat(300, 400, CvType.CV_8UC3, Scalar(0.0, 0.0, 0.0))
        roi.submat(Rect(50, 100, 200, 64)).setTo(Scalar(255.0, 255.0, 255.0))
        val corners = arrayOf(Point(50.0, 100.0), Point(250.0, 100.0), Point(250.0, 164.0), Point(50.0, 164.0))
        val out = rectifier.rectifyPlate(roi, corners)
        assertEquals(64, out.rows())
        assertEquals(128, out.cols())
        assertTrue("crop should cover the white plate", Core.mean(out).`val`[0] > 240)
    }

    @Test
    fun skewedPlateIsFlattened() {
        // Left half red, right half blue, viewed under perspective: the warp must restore the split.
        val roi = Mat(300, 400, CvType.CV_8UC3, Scalar(0.0, 0.0, 0.0))
        val corners = arrayOf(Point(60.0, 90.0), Point(300.0, 120.0), Point(290.0, 190.0), Point(70.0, 170.0))
        val flat = Mat(64, 128, CvType.CV_8UC3)
        flat.submat(Rect(0, 0, 64, 64)).setTo(Scalar(255.0, 0.0, 0.0))
        flat.submat(Rect(64, 0, 64, 64)).setTo(Scalar(0.0, 0.0, 255.0))
        val back = Imgproc.getPerspectiveTransform(
            MatOfPoint2f(Point(0.0, 0.0), Point(128.0, 0.0), Point(128.0, 64.0), Point(0.0, 64.0)),
            MatOfPoint2f(*corners)
        )
        Imgproc.warpPerspective(flat, roi, back, roi.size())

        val out = rectifier.rectifyPlate(roi, corners)
        val left = Core.mean(out.submat(Rect(8, 8, 48, 48))).`val`
        val right = Core.mean(out.submat(Rect(72, 8, 48, 48))).`val`
        assertTrue("left should be red: ${left.toList()}", left[0] > 200 && left[2] < 40)
        assertTrue("right should be blue: ${right.toList()}", right[2] > 200 && right[0] < 40)
    }

    @Test
    fun quadExpanderGrowsAlongPlateEdgesAndMatchesPython() {
        val rect = arrayOf(Point(100.0, 50.0), Point(300.0, 50.0), Point(300.0, 100.0), Point(100.0, 100.0))
        val unchanged = PlateQuadExpander.expand(rect, 0.0, 0.0)
        for (i in 0..3) {
            assertEquals(rect[i].x, unchanged[i].x, 1e-6)
            assertEquals(rect[i].y, unchanged[i].y, 1e-6)
        }

        val grown = PlateQuadExpander.expand(rect, widthExpansion = 0.08, heightExpansion = 0.02)
        val expected = arrayOf(Point(92.0, 49.5), Point(308.0, 49.5), Point(308.0, 100.5), Point(92.0, 100.5))
        for (i in 0..3) {
            assertEquals(expected[i].x, grown[i].x, 1e-6)
            assertEquals(expected[i].y, grown[i].y, 1e-6)
        }

        val skewed = arrayOf(Point(100.0, 150.0), Point(280.0, 155.0), Point(275.0, 210.0), Point(95.0, 205.0))
        val skewedGrown = PlateQuadExpander.expand(skewed, widthExpansion = 0.16, heightExpansion = 0.04)
        val origTopLen = hypot(skewed[1].x - skewed[0].x, skewed[1].y - skewed[0].y)
        val newTopLen = hypot(skewedGrown[1].x - skewedGrown[0].x, skewedGrown[1].y - skewedGrown[0].y)
        assertEquals(origTopLen * 1.16, newTopLen, 0.25)
    }
}

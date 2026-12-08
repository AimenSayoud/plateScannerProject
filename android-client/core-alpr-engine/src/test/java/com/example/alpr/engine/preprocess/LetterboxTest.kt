package com.example.alpr.engine.preprocess

import com.example.alpr.engine.OpenCvTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar

class LetterboxTest {

    @Before
    fun loadOpenCv() = OpenCvTest.ensureLoaded()

    @Test
    fun wideImageIsPaddedTopAndBottom() {
        val t = Letterbox(384, 114).transformFor(640, 384)
        assertEquals(0.6, t.scale, 1e-12)
        assertEquals(0, t.padLeft)
        assertEquals(77, t.padTop) // newH = rint(230.4) = 230, (384 - 230) / 2 = 77
    }

    @Test
    fun outputHasModelSizeAndPadColour() {
        val src = Mat(384, 640, CvType.CV_8UC3, Scalar(10.0, 20.0, 30.0))
        val dst = Mat()
        Letterbox(384, 114).apply(src, dst)
        assertEquals(384, dst.rows())
        assertEquals(384, dst.cols())
        val pad = ByteArray(3).also { dst.get(0, 0, it) }
        val content = ByteArray(3).also { dst.get(192, 192, it) }
        assertArrayEquals(byteArrayOf(114, 114, 114), pad)
        assertArrayEquals(byteArrayOf(10, 20, 30), content)
    }

    @Test
    fun inverseMappingRoundTrips() {
        val t = Letterbox(384, 114).transformFor(640, 384)
        val p = t.toSource(100 * 0.6 + t.padLeft, 200 * 0.6 + t.padTop)
        assertEquals(100.0, p.x, 1e-9)
        assertEquals(200.0, p.y, 1e-9)
    }
}

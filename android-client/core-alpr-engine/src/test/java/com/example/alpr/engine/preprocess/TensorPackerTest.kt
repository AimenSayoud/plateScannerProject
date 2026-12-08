package com.example.alpr.engine.preprocess

import com.example.alpr.engine.OpenCvTest
import com.example.alpr.engine.TensorLayout
import org.junit.Assert.assertArrayEquals
import org.junit.Before
import org.junit.Test
import org.opencv.core.CvType
import org.opencv.core.Mat

class TensorPackerTest {

    @Before
    fun loadOpenCv() = OpenCvTest.ensureLoaded()

    // 1x2 RGB image: pixel0 = (0, 51, 102), pixel1 = (153, 204, 255)
    private fun image() = Mat(1, 2, CvType.CV_8UC3).apply {
        put(0, 0, byteArrayOf(0, 51, 102, 153.toByte(), 204.toByte(), 255.toByte()))
    }

    @Test
    fun nchwFloatIsPlanarAndScaled() {
        val buf = TensorPacker(1, 2, 3).packFloat(image(), TensorLayout.NCHW)
        val out = FloatArray(6).also { buf.get(it) }
        assertArrayEquals(floatArrayOf(0f, 0.6f, 0.2f, 0.8f, 0.4f, 1f), out, 1e-6f)
    }

    @Test
    fun nhwcFloatAppliesMeanAndStd() {
        val buf = TensorPacker(1, 2, 3).packFloat(image(), TensorLayout.NHWC, mean = 0.5f, std = 0.5f)
        val out = FloatArray(6).also { buf.get(it) }
        assertArrayEquals(floatArrayOf(-1f, -0.6f, -0.2f, 0.2f, 0.6f, 1f), out, 1e-6f)
    }

    @Test
    fun uint8KeepsRawBytes() {
        val nhwc = ByteArray(6).also { TensorPacker(1, 2, 3).packUint8(image(), TensorLayout.NHWC).get(it) }
        val nchw = ByteArray(6).also { TensorPacker(1, 2, 3).packUint8(image(), TensorLayout.NCHW).get(it) }
        assertArrayEquals(byteArrayOf(0, 51, 102, 153.toByte(), 204.toByte(), 255.toByte()), nhwc)
        assertArrayEquals(byteArrayOf(0, 153.toByte(), 51, 204.toByte(), 102, 255.toByte()), nchw)
    }
}

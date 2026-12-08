package com.example.alpr.engine.preprocess

import com.example.alpr.engine.TensorLayout
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Packs an 8-bit image Mat into a reusable direct buffer in the layout a model expects.
 * The pixel array and the direct buffers are allocated once per packer, so steady-state
 * frames allocate nothing.
 */
class TensorPacker(private val height: Int, private val width: Int, private val channels: Int) {

    private val pixels = ByteArray(height * width * channels)
    private val plane = height * width

    val floatBuffer: FloatBuffer = ByteBuffer.allocateDirect(4 * pixels.size).order(ByteOrder.nativeOrder()).asFloatBuffer()
    val byteBuffer: ByteBuffer = ByteBuffer.allocateDirect(pixels.size).order(ByteOrder.nativeOrder())

    private fun readPixels(image: Mat) {
        require(image.rows() == height && image.cols() == width && image.channels() == channels && image.depth() == CvType.CV_8U) {
            "Expected ${width}x${height}x$channels CV_8U, got ${image.cols()}x${image.rows()}x${image.channels()} depth ${image.depth()}"
        }
        image.get(0, 0, pixels)
    }

    /** value = (pixel / 255 - mean) / std, in [layout] order. */
    fun packFloat(image: Mat, layout: TensorLayout, mean: Float = 0f, std: Float = 1f): FloatBuffer {
        readPixels(image)
        val scale = 1f / (255f * std)
        val offset = mean / std
        floatBuffer.rewind()
        when (layout) {
            TensorLayout.NHWC -> for (i in pixels.indices) {
                floatBuffer.put((pixels[i].toInt() and 0xFF) * scale - offset)
            }
            TensorLayout.NCHW -> for (c in 0 until channels) {
                for (p in 0 until plane) {
                    floatBuffer.put((pixels[p * channels + c].toInt() and 0xFF) * scale - offset)
                }
            }
        }
        floatBuffer.rewind()
        return floatBuffer
    }

    /** Raw uint8 values in [layout] order. */
    fun packUint8(image: Mat, layout: TensorLayout): ByteBuffer {
        readPixels(image)
        byteBuffer.rewind()
        when (layout) {
            TensorLayout.NHWC -> byteBuffer.put(pixels)
            TensorLayout.NCHW -> for (c in 0 until channels) {
                for (p in 0 until plane) byteBuffer.put(pixels[p * channels + c])
            }
        }
        byteBuffer.rewind()
        return byteBuffer
    }
}

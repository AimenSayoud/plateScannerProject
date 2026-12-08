package com.example.alpr.engine.preprocess

import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.min
import kotlin.math.round

/** Mapping from letterboxed model coordinates back to the source image. */
data class LetterboxTransform(val scale: Double, val padLeft: Int, val padTop: Int) {
    fun toSource(x: Double, y: Double) = Point((x - padLeft) / scale, (y - padTop) / scale)
}

/**
 * Aspect-preserving resize + constant padding, identical to Ultralytics LetterBox(center=True)
 * and to ml-platform/alpr_ml/preprocess.py. Rounding uses kotlin.math.round (round half to even) because
 * Python's round() does, so both sides produce byte-identical images.
 */
class Letterbox(private val size: Int, padValue: Int) {

    private val padColor = Scalar(padValue.toDouble(), padValue.toDouble(), padValue.toDouble())
    private val resized = Mat()

    fun transformFor(srcWidth: Int, srcHeight: Int): LetterboxTransform {
        val r = min(size.toDouble() / srcHeight, size.toDouble() / srcWidth)
        val newW = round(srcWidth * r).toInt()
        val newH = round(srcHeight * r).toInt()
        val dw = (size - newW) / 2.0
        val dh = (size - newH) / 2.0
        return LetterboxTransform(r, round(dw - 0.1).toInt(), round(dh - 0.1).toInt())
    }

    /** Writes the letterboxed copy of [src] (CV_8UC3) into [dst] and returns the inverse mapping. */
    fun apply(src: Mat, dst: Mat): LetterboxTransform {
        val t = transformFor(src.cols(), src.rows())
        val newW = round(src.cols() * t.scale).toInt()
        val newH = round(src.rows() * t.scale).toInt()
        val source = if (newW != src.cols() || newH != src.rows()) {
            Imgproc.resize(src, resized, Size(newW.toDouble(), newH.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            resized
        } else {
            src
        }
        val bottom = size - newH - t.padTop
        val right = size - newW - t.padLeft
        Core.copyMakeBorder(source, dst, t.padTop, bottom, t.padLeft, right, Core.BORDER_CONSTANT, padColor)
        return t
    }

    fun release() = resized.release()
}

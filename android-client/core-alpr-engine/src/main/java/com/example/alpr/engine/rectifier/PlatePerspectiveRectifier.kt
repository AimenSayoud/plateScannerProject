package com.example.alpr.engine.rectifier

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Unwarps the plate quadrilateral [TL, TR, BR, BL] straight into the OCR input size.
 * Two-line plates are kept whole: the pretrained fast-plate-ocr model reads stacked plates far
 * better whole than split into lines (measured 31-39/40 whole vs 4-16/40 split on rendered
 * PL/DE/FR/UK plates, docs/history/REMEDIATION_PLAN.md progress log).
 */
class PlatePerspectiveRectifier(private val outWidth: Int, private val outHeight: Int) {

    private val dst = MatOfPoint2f(
        Point(0.0, 0.0),
        Point(outWidth.toDouble(), 0.0),
        Point(outWidth.toDouble(), outHeight.toDouble()),
        Point(0.0, outHeight.toDouble())
    )

    /** Returns a new CV_8UC3 Mat of outWidth x outHeight; the caller releases it. */
    fun rectifyPlate(roi: Mat, corners: Array<Point>): Mat {
        require(corners.size == 4) { "Exactly 4 corners required [TL, TR, BR, BL]" }
        val src = MatOfPoint2f(*corners)
        val homography = Imgproc.getPerspectiveTransform(src, dst)
        val out = Mat(outHeight, outWidth, CvType.CV_8UC3)
        Imgproc.warpPerspective(roi, out, homography, Size(outWidth.toDouble(), outHeight.toDouble()), Imgproc.INTER_LINEAR)
        homography.release()
        src.release()
        return out
    }
}

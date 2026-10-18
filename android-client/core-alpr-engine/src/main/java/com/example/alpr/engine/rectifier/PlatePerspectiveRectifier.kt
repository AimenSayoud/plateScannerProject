package com.example.alpr.engine.rectifier

import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot

/**
 * Perspective unwarping and layout rectification engine.
 * Computes 3x3 homography matrix from 4 clockwise corners [TL, TR, BR, BL]
 * and unwarps skewed plates into fronto-parallel crops.
 * Dynamically splits stacked 2-line plates (W/H < 2.2) into top and bottom lines.
 */
class PlatePerspectiveRectifier {

    private val dstSingleLine = MatOfPoint2f(
        Point(0.0, 0.0),
        Point(160.0, 0.0),
        Point(160.0, 64.0),
        Point(0.0, 64.0)
    )

    private val dstSquare = MatOfPoint2f(
        Point(0.0, 0.0),
        Point(160.0, 0.0),
        Point(160.0, 120.0),
        Point(0.0, 120.0)
    )

    /**
     * Calculates the physical pixel aspect ratio of the quadrilateral.
     */
    fun calculateAspectRatio(corners: Array<Point>): Double {
        require(corners.size == 4) { "Exactly 4 corners required [TL, TR, BR, BL]" }
        val widthTop = hypot(corners[1].x - corners[0].x, corners[1].y - corners[0].y)
        val widthBottom = hypot(corners[2].x - corners[3].x, corners[2].y - corners[3].y)
        val heightLeft = hypot(corners[3].x - corners[0].x, corners[3].y - corners[0].y)
        val heightRight = hypot(corners[2].x - corners[1].x, corners[2].y - corners[1].y)

        val avgWidth = (widthTop + widthBottom) * 0.5
        val avgHeight = (heightLeft + heightRight) * 0.5
        return avgWidth / avgHeight.coerceAtLeast(1.0)
    }

    /**
     * Takes the RGB camera ROI Mat and 4 clockwise keypoints [TL, TR, BR, BL].
     * Returns 1 rectified Mat (160x64) for standard single-line plates,
     * or 2 rectified Mats (top line & bottom line) if aspect ratio indicates a 2-line plate.
     */
    fun rectifyPlate(roiMat: Mat, corners: Array<Point>): List<Mat> {
        val aspectRatio = calculateAspectRatio(corners)
        val srcPoints = MatOfPoint2f(*corners)

        return if (aspectRatio >= 2.2) {
            // Standard Single-Line Plate (EU, MENA, standard passenger vehicles)
            val rectified = Mat(64, 160, CvType.CV_8UC3)
            val homography = Imgproc.getPerspectiveTransform(srcPoints, dstSingleLine)
            Imgproc.warpPerspective(roiMat, rectified, homography, Size(160.0, 64.0))

            homography.release()
            srcPoints.release()
            listOf(rectified)
        } else {
            // Square / Two-Line Stacked Plate (Motorcycles, 4x4 SUVs, North America / Asia)
            // Warp first to 160x120, then split into Upper Line (0..56) and Lower Line (52..120)
            val fullSquare = Mat(120, 160, CvType.CV_8UC3)
            val homography = Imgproc.getPerspectiveTransform(srcPoints, dstSquare)
            Imgproc.warpPerspective(roiMat, fullSquare, homography, Size(160.0, 120.0))

            val topCrop = Mat(fullSquare, Rect(0, 0, 160, 56))
            val bottomCrop = Mat(fullSquare, Rect(0, 52, 160, 68))

            val topResized = Mat(64, 160, CvType.CV_8UC3)
            val bottomResized = Mat(64, 160, CvType.CV_8UC3)

            Imgproc.resize(topCrop, topResized, Size(160.0, 64.0))
            Imgproc.resize(bottomCrop, bottomResized, Size(160.0, 64.0))

            homography.release()
            srcPoints.release()
            topCrop.release()
            bottomCrop.release()
            fullSquare.release()

            listOf(topResized, bottomResized)
        }
    }
}

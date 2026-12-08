package com.example.alpr.featurescanner.camera

import kotlin.math.max
import kotlin.math.roundToInt

/** Pixel rectangle inside an upright camera frame. */
data class Roi(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Geometry shared by the analyzer (which crops the region of interest) and the overlay (which
 * draws it), so the reticle on screen is exactly the area the detector sees.
 *
 * Assumes the PreviewView uses FILL_CENTER and that Preview and ImageAnalysis share one aspect
 * ratio (both are bound with the same AspectRatioStrategy in ScannerScreen).
 */
object ScannerGeometry {
    /** ROI width as a fraction of the frame width, and its width/height ratio. */
    const val ROI_WIDTH_FRACTION = 0.9
    const val ROI_ASPECT = 2.0

    fun roiFor(frameWidth: Int, frameHeight: Int): Roi {
        val w = (frameWidth * ROI_WIDTH_FRACTION).roundToInt()
        val h = minOf(frameHeight, (w / ROI_ASPECT).roundToInt())
        return Roi((frameWidth - w) / 2, (frameHeight - h) / 2, w, h)
    }

    /** Maps upright-frame pixels to PreviewView pixels under FILL_CENTER scaling. */
    class FrameToView(frameWidth: Int, frameHeight: Int, viewWidth: Float, viewHeight: Float) {
        private val scale = max(viewWidth / frameWidth, viewHeight / frameHeight)
        private val dx = (viewWidth - frameWidth * scale) / 2f
        private val dy = (viewHeight - frameHeight * scale) / 2f

        fun x(frameX: Double) = (frameX * scale + dx).toFloat()
        fun y(frameY: Double) = (frameY * scale + dy).toFloat()
    }
}

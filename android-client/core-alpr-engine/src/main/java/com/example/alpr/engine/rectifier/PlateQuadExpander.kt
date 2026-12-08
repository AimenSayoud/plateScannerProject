package com.example.alpr.engine.rectifier

import org.opencv.core.Point

/**
 * Expands a clockwise `[TL, TR, BR, BL]` plate quadrilateral outward along its local horizontal
 * (`TL -> TR`, `BL -> BR`) and vertical (`TL -> BL`, `TR -> BR`) edge vectors.
 *
 * Mirrors `alpr_ml.preprocess.expand_quad` in Python:
 * - [widthExpansion] = `0.08` grows total width by `+8%` (`4%` left, `4%` right).
 * - [heightExpansion] = `0.02` grows total height by `+2%` (`1%` top, `1%` bottom).
 */
object PlateQuadExpander {

    const val DEFAULT_WIDTH_EXPANSION: Double = 0.08
    const val DEFAULT_HEIGHT_EXPANSION: Double = 0.02

    /** Candidate `(widthExpansion, heightExpansion)` pairs for still-photo multi-margin OCR. */
    val STILL_MULTI_MARGINS: List<Pair<Double, Double>> = listOf(
        0.00 to 0.00,
        0.08 to 0.02,
        0.16 to 0.04,
        0.24 to 0.05
    )

    fun expand(
        corners: Array<Point>,
        widthExpansion: Double = DEFAULT_WIDTH_EXPANSION,
        heightExpansion: Double = DEFAULT_HEIGHT_EXPANSION
    ): Array<Point> {
        require(corners.size == 4) { "Exactly 4 corners required [TL, TR, BR, BL]" }
        if (widthExpansion == 0.0 && heightExpansion == 0.0) {
            return Array(4) { Point(corners[it].x, corners[it].y) }
        }
        val tl = corners[0]
        val tr = corners[1]
        val br = corners[2]
        val bl = corners[3]

        val hx = widthExpansion * 0.5
        val hy = heightExpansion * 0.5

        val topDx = tr.x - tl.x
        val topDy = tr.y - tl.y
        val botDx = br.x - bl.x
        val botDy = br.y - bl.y

        val leftDx = bl.x - tl.x
        val leftDy = bl.y - tl.y
        val rightDx = br.x - tr.x
        val rightDy = br.y - tr.y

        return arrayOf(
            Point(tl.x - hx * topDx - hy * leftDx, tl.y - hx * topDy - hy * leftDy),
            Point(tr.x + hx * topDx - hy * rightDx, tr.y + hx * topDy - hy * rightDy),
            Point(br.x + hx * botDx + hy * rightDx, br.y + hx * botDy + hy * rightDy),
            Point(bl.x - hx * botDx + hy * leftDx, bl.y - hx * botDy + hy * leftDy)
        )
    }
}

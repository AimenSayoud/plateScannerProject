package com.example.alpr.engine.consensus

import kotlin.math.max
import kotlin.math.min

/** Axis-aligned bounds of a detected plate, used to tell one plate from another across frames. */
data class PlateBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {

    val area: Double get() = max(0.0, right - left) * max(0.0, bottom - top)

    fun iou(other: PlateBox): Double {
        val w = min(right, other.right) - max(left, other.left)
        val h = min(bottom, other.bottom) - max(top, other.top)
        if (w <= 0 || h <= 0) return 0.0
        val inter = w * h
        return inter / (area + other.area - inter)
    }

    companion object {
        fun fromCorners(xs: DoubleArray, ys: DoubleArray) =
            PlateBox(xs.min(), ys.min(), xs.max(), ys.max())
    }
}

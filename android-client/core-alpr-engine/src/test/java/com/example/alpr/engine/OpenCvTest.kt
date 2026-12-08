package com.example.alpr.engine

import nu.pattern.OpenCV

/** Loads the desktop OpenCV natives once for JVM unit tests. */
object OpenCvTest {
    init {
        OpenCV.loadLocally()
    }

    fun ensureLoaded() = Unit
}

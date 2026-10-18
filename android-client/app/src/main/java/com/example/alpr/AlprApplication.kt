package com.example.alpr

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import org.opencv.android.OpenCVLoader

/**
 * Root Application entry point initialized by Android OS.
 * Triggers Hilt dependency injection graph generation and boots native OpenCV runtime.
 */
@HiltAndroidApp
class AlprApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Initialize embedded native OpenCV binaries
        if (OpenCVLoader.initLocal()) {
            android.util.Log.i("AlprApplication", "OpenCV 4.10.0 native runtime successfully loaded.")
        } else {
            android.util.Log.e("AlprApplication", "Failed to load OpenCV native library!")
        }
    }
}

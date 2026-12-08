package com.example.alpr

import android.app.Application
import android.util.Log
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.storage.ScanRetention
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.opencv.android.OpenCVLoader
import javax.inject.Inject

@HiltAndroidApp
class AlprApplication : Application() {

    @Inject lateinit var retention: ScanRetention
    @Inject lateinit var preferences: UserPreferencesRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        check(OpenCVLoader.initLocal()) { "OpenCV native library failed to load" }
        appScope.launch {
            val removed = retention.purgeExpired(preferences.userPreferencesFlow.first().retentionDays)
            if (removed > 0) Log.i("AlprApplication", "Retention: deleted $removed expired scans")
        }
    }
}

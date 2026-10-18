package com.example.alpr

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import com.example.alpr.featurehistory.ui.HistoryViewModel
import com.example.alpr.featurescanner.ui.ScannerViewModel
import com.example.alpr.featuresettings.ui.SettingsViewModel
import com.example.alpr.ui.AppNavigation
import dagger.hilt.android.AndroidEntryPoint

/**
 * Main Single-Activity shell for PlateScanner Offline ALPR Android Client.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val scannerViewModel: ScannerViewModel by viewModels()
    private val historyViewModel: HistoryViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                AppNavigation(
                    scannerViewModel = scannerViewModel,
                    historyViewModel = historyViewModel,
                    settingsViewModel = settingsViewModel,
                    onShareCsv = ::shareCsvData
                )
            }
        }
    }

    private fun shareCsvData(csvContent: String) {
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, csvContent)
            type = "text/csv"
        }
        val shareIntent = Intent.createChooser(sendIntent, "Export ALPR History CSV")
        startActivity(shareIntent)
    }
}

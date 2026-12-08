package com.example.alpr

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import com.example.alpr.ui.AppNavigation
import dagger.hilt.android.AndroidEntryPoint
import java.io.File

private val AlprDarkColorScheme = darkColorScheme(
    primary = Color(0xFF10B981),          // Algerian Emerald
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF064E3B),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFFF59E0B),        // Rear-Plate Amber
    onSecondary = Color(0xFF1F1300),
    secondaryContainer = Color(0xFF451A03),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = Color(0xFF38BDF8),         // Telemetry Cyan
    background = Color(0xFF0B0F14),       // Deep Obsidian
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF121820),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1B2430),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFEF4444),
    outline = Color(0xFF334155)
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AlprDarkColorScheme) {
                AppNavigation(onShareCsv = ::shareCsv)
            }
        }
    }

    /** Shares the export as a real .csv file through the system share sheet. */
    private fun shareCsv(csv: String) {
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "plate_history.csv").apply { writeText(csv) }
        val uri = FileProvider.getUriForFile(this, "$packageName.exports", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Export scan history"))
    }
}

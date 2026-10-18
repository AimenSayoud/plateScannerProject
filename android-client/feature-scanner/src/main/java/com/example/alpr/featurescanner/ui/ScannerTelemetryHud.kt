package com.example.alpr.featurescanner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alpr.featurescanner.thermal.ScannerState

/**
 * Real-time HUD displaying camera FPS, inference latency, active thermal state, and region badge.
 */
@Composable
fun ScannerTelemetryHud(
    fps: Int,
    latencyMs: Long,
    scannerState: ScannerState,
    activeRegionCode: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Region Badge
        Box(
            modifier = Modifier
                .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = "REGION: $activeRegionCode",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }

        // Performance & State Telemetry
        Box(
            modifier = Modifier
                .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            val stateColor = when (scannerState) {
                ScannerState.IDLE_WATCH -> Color(0xFF64B5F6) // Blue
                ScannerState.ACTIVE_BURST -> Color(0xFFFFB74D) // Amber
                ScannerState.COOLDOWN_LOCK -> Color(0xFF81C784) // Green
            }
            Text(
                text = "$fps FPS | ${latencyMs}ms | ${scannerState.name}",
                color = stateColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Bottom Card displaying the verified and locked license plate result.
 */
@Composable
fun LockedPlateBanner(
    plateText: String,
    confidence: Float,
    regionCode: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xF0121212))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "LOCKED PLATE DETECTED",
                color = Color(0xFF00E676),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = plateText,
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Region: $regionCode • Confidence: ${(confidence * 100).toInt()}%",
                color = Color(0xAAFFFFFF),
                fontSize = 13.sp
            )
        }
    }
}

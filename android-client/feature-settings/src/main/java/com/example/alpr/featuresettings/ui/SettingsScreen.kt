package com.example.alpr.featuresettings.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alpr.database.preferences.PerformanceMode

private enum class ConfirmAction { DELETE_SCANS, DELETE_HARD_CASES }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val prefs = viewModel.userPreferences.collectAsState().value ?: return
    val hardCaseCount by viewModel.hardCaseCount.collectAsState()
    val scrollState = rememberScrollState()
    val context = LocalContext.current
    var pendingConfirm by remember { mutableStateOf<ConfirmAction?>(null) }

    val availableRegions = viewModel.availableRegions

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )

        // Compact Offline Trust Banner
        Surface(
            color = Color(0xFF064E3B).copy(alpha = 0.35f),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color(0xFF10B981), CircleShape)
                )
                Column {
                    Text(
                        text = "100% Offline & Private",
                        color = Color(0xFFA7F3D0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "No internet permission, no cloud backups, and no location tracking.",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (availableRegions.size > 1) {
            SettingsCard(title = "Plate Region") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    for (region in availableRegions) {
                        val isSelected = prefs.selectedRegion == region
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.onRegionSelected(region) },
                            label = { Text(region, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal) }
                        )
                    }
                }
            }
        }

        // 1. Scanning Speed & Battery
        SettingsCard(title = "Scanning Speed & Battery") {
            val descriptions = mapOf(
                PerformanceMode.HIGH_ACCURACY to ("Fastest Response" to "Maximum frame rate for moving vehicles"),
                PerformanceMode.BALANCED to ("Balanced" to "Smooth tracking with low battery drain (Default)"),
                PerformanceMode.BATTERY_SAVER to ("Battery Saver" to "Reduced background sampling for long sessions")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (mode in PerformanceMode.entries) {
                    val isSelected = prefs.performanceMode == mode
                    val (title, subtitle) = descriptions.getValue(mode)
                    Surface(
                        color = if (isSelected) Color(0xFF064E3B).copy(alpha = 0.35f) else Color(0xFF18202C),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFF283548)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { viewModel.onPerformanceModeSelected(mode) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { viewModel.onPerformanceModeSelected(mode) }
                            )
                            Column(modifier = Modifier.padding(start = 4.dp)) {
                                Text(text = title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // 2. Preferences
        SettingsCard(title = "Preferences") {
            ToggleRow(
                title = "Vibrate on Capture",
                subtitle = "Short haptic pulse when a plate is verified and saved",
                checked = prefs.soundFeedbackEnabled,
                onCheckedChange = viewModel::onHapticFeedbackToggled
            )
        }

        // 3. History & Storage
        SettingsCard(title = "History & Storage") {
            Text(
                text = "Automatically remove saved plates older than:",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((days, label) in listOf(7 to "7d", 30 to "30d", 90 to "90d", 0 to "Keep All")) {
                    FilterChip(
                        selected = prefs.retentionDays == days,
                        onClick = { viewModel.onRetentionSelected(days) },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = { pendingConfirm = ConfirmAction.DELETE_SCANS },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444))
            ) {
                Text("Clear Scan History", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 4. Developer & Model Training (Cleanly separated at the bottom)
        SettingsCard(title = "Developer & Model Training") {
            ToggleRow(
                title = "Show FPS & Latency Overlay",
                subtitle = "Display live frame rate and inference time in the Scanner status pill",
                checked = prefs.showDebugTelemetry,
                onCheckedChange = viewModel::onDebugTelemetryToggled
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = Color(0xFF1E293B))
            Spacer(modifier = Modifier.height(12.dp))

            ToggleRow(
                title = "Collect Hard Cases",
                subtitle = "Save uncertain crops (45–72% confidence) locally for model retraining",
                checked = prefs.activeLearningEnabled,
                onCheckedChange = viewModel::onActiveLearningToggled
            )

            if (prefs.activeLearningEnabled || hardCaseCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Stored hard-case crops", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    Text(
                        "$hardCaseCount / 500",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (hardCaseCount / 500f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (hardCaseCount > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { pendingConfirm = ConfirmAction.DELETE_HARD_CASES },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFF59E0B))
                    ) {
                        Text("Clear Collected Hard Cases ($hardCaseCount)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    pendingConfirm?.let { action ->
        val isScans = action == ConfirmAction.DELETE_SCANS
        AlertDialog(
            onDismissRequest = { pendingConfirm = null },
            containerColor = Color(0xFF121820),
            title = {
                Text(
                    text = if (isScans) "Clear Scan History?" else "Clear Collected Hard Cases?",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isScans) {
                        "This permanently deletes all saved plates and crop images from your device."
                    } else {
                        "This permanently deletes all $hardCaseCount collected hard-case crops."
                    },
                    color = Color(0xFFCBD5E1),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (isScans) {
                            viewModel.deleteAllScans()
                            Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
                        } else {
                            viewModel.clearHardCases()
                            Toast.makeText(context, "Hard cases cleared", Toast.LENGTH_SHORT).show()
                        }
                        pendingConfirm = null
                    }
                ) {
                    Text("Delete", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirm = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = title,
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

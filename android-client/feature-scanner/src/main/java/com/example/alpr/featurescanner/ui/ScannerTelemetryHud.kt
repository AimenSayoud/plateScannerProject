package com.example.alpr.featurescanner.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alpr.database.format.AlgerianPlateFormat
import com.example.alpr.featurescanner.thermal.ScannerState

/**
 * Clean, distraction-free top camera bar:
 * - Left: Minimal live status pill with pulsing indicator dot (no redundant country/model jargon).
 * - Right: Frosted-glass circular Flashlight button with custom vector icon.
 * - Optional compact developer telemetry only when [showTelemetry] is explicitly enabled.
 */
@Composable
fun ScannerTopBar(
    scannerState: ScannerState,
    isLocked: Boolean,
    torchOn: Boolean,
    hasFlashUnit: Boolean,
    onToggleTorch: () -> Unit,
    modifier: Modifier = Modifier,
    showTelemetry: Boolean = false,
    fps: Int = 0,
    latencyMs: Long = 0
) {
    val dotTargetColor = when {
        isLocked || scannerState == ScannerState.COOLDOWN_LOCK -> Color(0xFF10B981)
        scannerState == ScannerState.ACTIVE_BURST -> Color(0xFFFACC15)
        else -> Color(0xFF94A3B8)
    }
    val dotColor by animateColorAsState(targetValue = dotTargetColor, animationSpec = tween(250), label = "statusDot")

    val statusText = when {
        isLocked || scannerState == ScannerState.COOLDOWN_LOCK -> "Plate captured"
        scannerState == ScannerState.ACTIVE_BURST -> "Reading plate…"
        else -> "Ready to scan"
    }

    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (scannerState == ScannerState.ACTIVE_BURST) 0.35f else 0.85f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Minimal Status Pill
        Surface(
            color = Color(0xB80B0F14),
            shape = CircleShape,
            border = BorderStroke(1.dp, Color(0x33FFFFFF))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(pulseAlpha)
                        .background(dotColor, CircleShape)
                )
                Text(
                    text = if (showTelemetry) "$statusText • $fps FPS • ${latencyMs}ms" else statusText,
                    color = Color(0xFFF8FAFC),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Circular Frosted Torch Button
        if (hasFlashUnit) {
            Surface(
                color = if (torchOn) Color(0xFFFACC15) else Color(0xB80B0F14),
                shape = CircleShape,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (torchOn) Color(0xFFFDE047) else Color(0x33FFFFFF)
                ),
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleTorch)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    TorchIcon(
                        tint = if (torchOn) Color(0xFF090D16) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TorchIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val bolt = Path().apply {
            moveTo(w * 0.56f, h * 0.08f)
            lineTo(w * 0.22f, h * 0.54f)
            lineTo(w * 0.48f, h * 0.54f)
            lineTo(w * 0.42f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            close()
        }
        drawPath(
            path = bolt,
            color = tint,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/**
 * Compact segmented zoom pill (`1×`, `2×`, `3×`) for scanning vehicles at 3–6m distance.
 */
@Composable
fun ZoomControlPill(
    currentZoom: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val stops = remember(maxZoom) {
        buildList {
            add(1f)
            if (maxZoom >= 1.8f) add(2f.coerceAtMost(maxZoom))
            if (maxZoom >= 2.8f) add(3f.coerceAtMost(maxZoom))
        }
    }
    if (stops.size <= 1) return

    Surface(
        color = Color(0xB80B0F14),
        shape = CircleShape,
        border = BorderStroke(1.dp, Color(0x2EFFFFFF)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            stops.forEach { stop ->
                val isSelected = kotlin.math.abs(currentZoom - stop) < 0.35f
                val label = if (isSelected) "${stop.toInt()}×" else "${stop.toInt()}"
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) Color(0x33FFFFFF) else Color.Transparent)
                        .clickable { onSelectZoom(stop) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color(0xFFFACC15) else Color(0xFFE2E8F0),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Authentic Algerian license plate graphic (`SSSSS(S)  -  CYY  -  WW`):
 * Clean reflective yellow (rear) or white (front) plate with embossed metallic black rim and rivets,
 * without foreign European blue strips.
 */
@Composable
fun AlgerianPlateBadge(
    plateText: String,
    modifier: Modifier = Modifier,
    regionCode: String = "DZ",
    isYellowRearStyle: Boolean = true
) {
    val parsed = remember(plateText, regionCode) { AlgerianPlateFormat.parse(plateText, regionCode) }
    val surfaceBrush = if (isYellowRearStyle) {
        Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFFACC15), Color(0xFFEAB308)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFE2E8F0)))
    }

    Box(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0F172A))
            .padding(3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(surfaceBrush)
            .border(1.5.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle left & right mounting rivets
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(6.dp)
                .background(Color(0xFF334155), CircleShape)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(6.dp)
                .background(Color(0xFF334155), CircleShape)
        )

        if (parsed != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PlateDigitGroup(parsed.serial)
                PlateSeparatorDash()
                PlateDigitGroup(parsed.middleGroup)
                PlateSeparatorDash()
                PlateDigitGroup(parsed.wilayaCode)
            }
        } else {
            Text(
                text = plateText,
                color = Color(0xFF090D16),
                fontSize = 23.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PlateDigitGroup(digits: String) {
    Text(
        text = digits,
        color = Color(0xFF090D16),
        fontSize = 24.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 1.2.sp,
        fontFamily = FontFamily.Monospace,
        maxLines = 1
    )
}

@Composable
private fun PlateSeparatorDash() {
    Box(
        modifier = Modifier
            .width(8.dp)
            .height(3.5.dp)
            .background(Color(0xFF090D16), RoundedCornerShape(2.dp))
    )
}

/**
 * Bottom result card displaying the captured Algerian license plate, decoded Wilaya,
 * Vehicle Category, Registration Year, captured crop preview, and Copy / Dismiss actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockedPlateBanner(
    plateText: String,
    confidence: Float,
    regionCode: String,
    modifier: Modifier = Modifier,
    cropJpeg: ByteArray? = null,
    onCopy: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val info = remember(plateText, regionCode) { AlgerianPlateFormat.parse(plateText, regionCode) }
    val cropBitmap = remember(cropJpeg) {
        cropJpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    val confPct = (confidence * 100).toInt().coerceIn(0, 100)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xF5111722)),
        border = BorderStroke(1.dp, Color(0x3DFFFFFF))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Verified pill + confidence + dismiss button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = Color(0xFF064E3B),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(Color(0xFF10B981), CircleShape)
                            )
                            Text(
                                text = "Saved • $confPct%",
                                color = Color(0xFFA7F3D0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (onDismiss != null) {
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = CircleShape,
                        modifier = Modifier.size(30.dp)
                    ) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                            Canvas(Modifier.size(11.dp)) {
                                val s = 1.8.dp.toPx()
                                drawLine(Color(0xFFCBD5E1), Offset(0f, 0f), Offset(size.width, size.height), s, StrokeCap.Round)
                                drawLine(Color(0xFFCBD5E1), Offset(size.width, 0f), Offset(0f, size.height), s, StrokeCap.Round)
                            }
                        }
                    }
                }
            }

            // Authentic Algerian plate graphic
            AlgerianPlateBadge(
                plateText = plateText,
                regionCode = regionCode,
                modifier = Modifier.fillMaxWidth()
            )

            // Decoded Metadata Chips (Wilaya, Vehicle Type, Year)
            if (info != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MetadataPill(
                        label = "${info.wilayaCode} • ${info.wilayaName}",
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFF8FAFC)
                    )
                    MetadataPill(
                        label = info.categoryLabel,
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFCBD5E1)
                    )
                    MetadataPill(
                        label = "Year ${info.fullYear}",
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFCBD5E1)
                    )
                }
            }

            // Footer row: captured plate thumbnail + Copy action button
            if (cropBitmap != null || onCopy != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cropBitmap != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                bitmap = cropBitmap,
                                contentDescription = "Captured plate crop",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(6.dp))
                            )
                            Text(
                                text = "Captured crop",
                                color = Color(0xFF64748B),
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (onCopy != null) {
                        Button(
                            onClick = onCopy,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981),
                                contentColor = Color(0xFF042F2E)
                            )
                        ) {
                            CopyIcon(tint = Color(0xFF042F2E), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Number", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetadataPill(
    label: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF334155))
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CopyIcon(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.28f, h * 0.28f),
            size = Size(w * 0.64f, h * 0.64f),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = stroke
        )
        drawLine(tint, Offset(w * 0.12f, h * 0.70f), Offset(w * 0.12f, h * 0.12f), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.12f, h * 0.12f), Offset(w * 0.70f, h * 0.12f), stroke.width, StrokeCap.Round)
    }
}

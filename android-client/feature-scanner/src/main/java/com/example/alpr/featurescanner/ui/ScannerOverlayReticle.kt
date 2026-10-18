package com.example.alpr.featurescanner.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.alpr.featurescanner.thermal.ScannerState
import org.opencv.core.Point

/**
 * Custom Jetpack Compose Canvas rendering dynamic viewfinder reticle overlay,
 * animated corner brackets, and locked green feedback.
 */
@Composable
fun ScannerOverlayReticle(
    detectedCorners: Array<Point>?,
    isLocked: Boolean,
    scannerState: ScannerState,
    modifier: Modifier = Modifier
) {
    val reticleColor by animateColorAsState(
        targetValue = when {
            isLocked -> Color(0xFF00E676) // Bright vibrant Green on lock
            detectedCorners != null -> Color(0xFFFFD600) // Amber Yellow when tracking
            else -> Color(0x80FFFFFF) // Translucent white idle guide
        },
        animationSpec = tween(durationMillis = 200),
        label = "reticle_color"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        // 1. Draw central guide bounding box when idle
        val guideW = canvasWidth * 0.85f
        val guideH = guideW * 0.28f // Standard license plate aspect ratio ~3.5
        val guideLeft = (canvasWidth - guideW) / 2f
        val guideTop = (canvasHeight - guideH) / 2f

        if (detectedCorners == null || detectedCorners.size != 4) {
            // Draw 4 corner L-brackets around central guide area
            val cornerLen = 28f
            val strokeW = 4f

            // Top-Left
            drawLine(reticleColor, Offset(guideLeft, guideTop), Offset(guideLeft + cornerLen, guideTop), strokeW)
            drawLine(reticleColor, Offset(guideLeft, guideTop), Offset(guideLeft, guideTop + cornerLen), strokeW)

            // Top-Right
            drawLine(reticleColor, Offset(guideLeft + guideW, guideTop), Offset(guideLeft + guideW - cornerLen, guideTop), strokeW)
            drawLine(reticleColor, Offset(guideLeft + guideW, guideTop), Offset(guideLeft + guideW, guideTop + cornerLen), strokeW)

            // Bottom-Right
            drawLine(reticleColor, Offset(guideLeft + guideW, guideTop + guideH), Offset(guideLeft + guideW - cornerLen, guideTop + guideH), strokeW)
            drawLine(reticleColor, Offset(guideLeft + guideW, guideTop + guideH), Offset(guideLeft + guideW, guideTop + guideH - cornerLen), strokeW)

            // Bottom-Left
            drawLine(reticleColor, Offset(guideLeft, guideTop + guideH), Offset(guideLeft + cornerLen, guideTop + guideH), strokeW)
            drawLine(reticleColor, Offset(guideLeft, guideTop + guideH), Offset(guideLeft, guideTop + guideH - cornerLen), strokeW)
        } else {
            // 2. Draw actual 4-corner quadrilateral tracking polygon
            val path = Path().apply {
                moveTo(detectedCorners[0].x.toFloat(), detectedCorners[0].y.toFloat())
                lineTo(detectedCorners[1].x.toFloat(), detectedCorners[1].y.toFloat())
                lineTo(detectedCorners[2].x.toFloat(), detectedCorners[2].y.toFloat())
                lineTo(detectedCorners[3].x.toFloat(), detectedCorners[3].y.toFloat())
                close()
            }

            drawPath(
                path = path,
                color = reticleColor,
                style = Stroke(width = if (isLocked) 6f else 4f)
            )
        }
    }
}

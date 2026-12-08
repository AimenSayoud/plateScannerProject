package com.example.alpr.featurescanner.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alpr.database.format.AlgerianPlateFormat
import com.example.alpr.featurescanner.camera.FrameOutcome
import com.example.alpr.featurescanner.camera.ScannerGeometry
import com.example.alpr.featurescanner.thermal.ScannerState
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Composable
fun ScannerScreen(viewModel: ScannerViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize().background(Color(0xFF0B0F14))) {
        when {
            !granted -> CenteredMessage(
                title = "Camera Permission Required",
                subtitle = "All license plate recognition happens locally on your phone with zero internet access."
            ) {
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Allow Camera Access") }
            }
            state.engine is EngineStatus.Loading -> CenteredMessage(
                title = "Preparing Scanner",
                subtitle = "Loading on-device recognition engine…"
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            state.engine is EngineStatus.Failed -> CenteredMessage(
                title = "Scanner Unavailable",
                subtitle = (state.engine as EngineStatus.Failed).message
            )
            else -> CameraContent(viewModel, state)
        }
    }
}

@Composable
private fun CameraContent(viewModel: ScannerViewModel, state: ScannerUiState) {
    val readyEngine = state.engine as EngineStatus.Ready
    val engine = readyEngine.engine
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var currentZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    DisposableEffect(engine) {
        val executor = Executors.newSingleThreadExecutor()
        val analyzer = viewModel.createAnalyzer(engine)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            // Same aspect ratio for both use cases so ScannerGeometry's FILL_CENTER mapping holds
            val selector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
                .build()
            val preview = Preview.Builder().setResolutionSelector(selector).build()
                .also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
                .also { it.setAnalyzer(executor, analyzer) }
            provider.unbindAll()
            val bound = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            camera = bound
            maxZoom = bound.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f
            currentZoom = bound.cameraInfo.zoomState.value?.zoomRatio ?: 1f
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            if (providerFuture.isDone) providerFuture.get().unbindAll()
            executor.execute { analyzer.release() }
            executor.shutdown()
        }
    }

    LaunchedEffect(state.torchOn, camera) { camera?.cameraControl?.enableTorch(state.torchOn) }
    LaunchedEffect(Unit) { viewModel.locks.collect { haptics.performHapticFeedback(HapticFeedbackType.LongPress) } }

    // Auto-clear focus indicator after 1.1s
    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1100)
            focusTapOffset = null
        }
    }

    val focusScale by animateFloatAsState(
        targetValue = if (focusTapOffset != null) 1f else 1.35f,
        animationSpec = tween(220),
        label = "focusRingScale"
    )

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(camera) {
                detectTapGestures { offset ->
                    val cam = camera ?: return@detectTapGestures
                    focusTapOffset = offset
                    val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                    val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                        .build()
                    cam.cameraControl.startFocusAndMetering(action)
                }
            }
    ) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        PlateOverlay(
            frame = state.lastFrame,
            scannerState = state.scannerState,
            locked = state.lockedPlate != null,
            focusTap = focusTapOffset,
            focusScale = focusScale
        )

        // Top Bar (Status + Torch Icon) + Subtle Live Candidate Pill
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ScannerTopBar(
                scannerState = state.scannerState,
                isLocked = state.lockedPlate != null,
                torchOn = state.torchOn,
                hasFlashUnit = camera?.cameraInfo?.hasFlashUnit() != false,
                onToggleTorch = { viewModel.setTorch(!state.torchOn) },
                showTelemetry = state.showDebugTelemetry,
                fps = state.fps,
                latencyMs = state.latencyMs
            )

            // Subtle live candidate pill only when actively reading digits before lock
            val liveResult = state.lastFrame?.result
            AnimatedVisibility(
                visible = liveResult != null && !liveResult.isLocked && liveResult.rawOcrText.length >= 6,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                val candidateText = liveResult?.plateText.orEmpty()
                val formattedCandidate = AlgerianPlateFormat.formatForDisplay(candidateText, state.regionCode)
                Surface(
                    color = Color(0xCC0B0F14),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color(0x66FACC15))
                ) {
                    Text(
                        text = formattedCandidate,
                        color = Color(0xFFFDE047),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom Controls: Quick Zoom Switcher + Animated Slide-Up Plate Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ZoomControlPill(
                currentZoom = currentZoom,
                maxZoom = maxZoom,
                onSelectZoom = { target ->
                    val clamped = target.coerceIn(1f, maxZoom)
                    currentZoom = clamped
                    camera?.cameraControl?.setZoomRatio(clamped)
                }
            )

            AnimatedVisibility(
                visible = state.lockedPlate != null,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
            ) {
                val plate = state.lockedPlate ?: return@AnimatedVisibility
                LockedPlateBanner(
                    plateText = plate,
                    confidence = state.lockedConfidence.takeIf { it > 0f }
                        ?: state.lastFrame?.result?.ocrConfidence
                        ?: 0f,
                    regionCode = state.regionCode,
                    cropJpeg = state.lockedCropJpeg,
                    onCopy = {
                        val formatted = AlgerianPlateFormat.formatForDisplay(plate, state.regionCode)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("License Plate", formatted))
                        Toast.makeText(context, "Copied $formatted", Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = viewModel::dismissLock
                )
            }
        }
    }
}

/**
 * Draws the darkened outer vignette, smooth animated corner reticle (matching the exact ROI
 * cropped by the analyzer), subtle scan-line shimmer during active burst, tap-to-focus ring,
 * and the 4-corner polygon of any detected plate.
 */
@Composable
private fun PlateOverlay(
    frame: FrameOutcome?,
    scannerState: ScannerState,
    locked: Boolean,
    focusTap: Offset?,
    focusScale: Float
) {
    val targetBracketColor = when {
        locked || scannerState == ScannerState.COOLDOWN_LOCK -> Color(0xFF10B981)
        scannerState == ScannerState.ACTIVE_BURST -> Color(0xFFFACC15)
        else -> Color(0xFFE2E8F0)
    }
    val bracketColor by animateColorAsState(targetBracketColor, tween(250), label = "bracketColor")

    val infinite = rememberInfiniteTransition(label = "scanSweep")
    val sweepFraction by infinite.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "sweepY"
    )

    Canvas(Modifier.fillMaxSize()) {
        val roiRect: Rect = if (frame != null) {
            val map = ScannerGeometry.FrameToView(frame.frameWidth, frame.frameHeight, size.width, size.height)
            val roi = frame.roi
            val left = map.x(roi.left.toDouble())
            val top = map.y(roi.top.toDouble())
            val right = map.x((roi.left + roi.width).toDouble())
            val bottom = map.y((roi.top + roi.height).toDouble())
            Rect(left, top, right, bottom)
        } else {
            val w = size.width * ScannerGeometry.ROI_WIDTH_FRACTION.toFloat()
            val h = (w / ScannerGeometry.ROI_ASPECT.toFloat()).coerceAtMost(size.height * 0.48f)
            val left = (size.width - w) / 2f
            val top = (size.height - h) / 2f
            Rect(left, top, left + w, top + h)
        }

        val radius = CornerRadius(18.dp.toPx())
        val roundRect = RoundRect(rect = roiRect, cornerRadius = radius)
        val cutout = Path().apply { addRoundRect(roundRect) }

        // Soft peripheral vignette outside the active scanning frame
        clipPath(cutout, clipOp = ClipOp.Difference) {
            drawRect(Color(0x7806090F))
        }

        // Subtle glass hairline frame
        drawRoundRect(
            color = Color(0x2EFFFFFF),
            topLeft = roiRect.topLeft,
            size = roiRect.size,
            cornerRadius = radius,
            style = Stroke(width = 1.dp.toPx())
        )

        // Subtle scan-line shimmer inside ROI when actively tracking a plate
        if (scannerState == ScannerState.ACTIVE_BURST && !locked) {
            val lineY = roiRect.top + roiRect.height * sweepFraction
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color(0x88FACC15), Color.Transparent),
                    startX = roiRect.left + 16.dp.toPx(),
                    endX = roiRect.right - 16.dp.toPx()
                ),
                start = Offset(roiRect.left + 16.dp.toPx(), lineY),
                end = Offset(roiRect.right - 16.dp.toPx(), lineY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Rounded corner brackets
        val strokeW = 3.5.dp.toPx()
        val arm = (roiRect.height * 0.24f).coerceIn(22.dp.toPx(), 40.dp.toPx())
        val cornerPath = Path().apply {
            // Top-Left
            moveTo(roiRect.left, roiRect.top + arm)
            lineTo(roiRect.left, roiRect.top)
            lineTo(roiRect.left + arm, roiRect.top)
            // Top-Right
            moveTo(roiRect.right - arm, roiRect.top)
            lineTo(roiRect.right, roiRect.top)
            lineTo(roiRect.right, roiRect.top + arm)
            // Bottom-Right
            moveTo(roiRect.right, roiRect.bottom - arm)
            lineTo(roiRect.right, roiRect.bottom)
            lineTo(roiRect.right - arm, roiRect.bottom)
            // Bottom-Left
            moveTo(roiRect.left + arm, roiRect.bottom)
            lineTo(roiRect.left, roiRect.bottom)
            lineTo(roiRect.left, roiRect.bottom - arm)
        }
        drawPath(
            path = cornerPath,
            color = bracketColor,
            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Tap-to-focus ring indicator
        if (focusTap != null) {
            val r = 26.dp.toPx() * focusScale
            drawCircle(
                color = Color(0xCCFACC15),
                radius = r,
                center = focusTap,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color(0x66FACC15),
                radius = 4.dp.toPx(),
                center = focusTap
            )
        }

        // Detected 4-corner polygon & keypoint nodes
        if (frame != null) {
            val corners = frame.cornersInFrame ?: return@Canvas
            val map = ScannerGeometry.FrameToView(frame.frameWidth, frame.frameHeight, size.width, size.height)
            val pts = Array(4) { i -> Offset(map.x(corners[i].x), map.y(corners[i].y)) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1..3) lineTo(pts[i].x, pts[i].y)
                close()
            }
            val quadColor = if (frame.result?.isLocked == true || locked) Color(0xFF10B981) else Color(0xFFFACC15)
            drawPath(path, quadColor.copy(alpha = 0.16f))
            drawPath(
                path = path,
                color = quadColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            for (pt in pts) {
                drawCircle(Color.White, radius = 4.5.dp.toPx(), center = pt)
                drawCircle(quadColor, radius = 3.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
private fun CenteredMessage(title: String, subtitle: String, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

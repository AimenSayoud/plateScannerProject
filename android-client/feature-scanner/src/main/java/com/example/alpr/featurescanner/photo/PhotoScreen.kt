package com.example.alpr.featurescanner.photo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.alpr.database.format.AlgerianPlateFormat
import com.example.alpr.featurescanner.ui.AlgerianPlateBadge
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Step 2 — Photo Scan & Optional Training Studio:
 * - Clean consumer-first photo recognition with instant Algerian plate graphic, Wilaya/Category/Year
 *   pills, Copy, and Save to History.
 * - Interactive 4-corner frame adjustment with live magnifying loupe + one-tap Widen Frame.
 * - Expandable Advanced Inspector & Training Sample Labeler tucked neatly below so everyday scans stay clean.
 */
@Composable
fun PhotoScreen(viewModel: PhotoViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authority = "${context.packageName}.exports"
    var pendingCapturePath by rememberSaveable { mutableStateOf<String?>(null) }
    var studioExpanded by rememberSaveable { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::load)
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCapturePath
        if (ok && path != null) {
            viewModel.load(Uri.fromFile(File(path)))
        }
    }

    val launchCamera = {
        val file = viewModel.newCaptureFile()
        pendingCapturePath = file.absolutePath
        val uri = FileProvider.getUriForFile(context, authority, file)
        takePicture.launch(uri)
    }
    val launchGallery = {
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Row (Export pill only shown if samples have been saved)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Photo Scan",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )

            if (state.savedCount > 0) {
                Surface(
                    color = Color(0xFF1B2430),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            scope.launch {
                                val uri = FileProvider.getUriForFile(context, authority, viewModel.export())
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/zip"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Export labelled samples"))
                            }
                        }
                ) {
                    Text(
                        text = "Export Samples (${state.savedCount})",
                        color = Color(0xFF38BDF8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Compact Photo Source Switcher when an image is already open
        if (state.image != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = launchCamera,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("New Camera Photo", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = launchGallery,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Pick Another", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Friendly Feedback Banner
        state.message?.let { msg ->
            Surface(
                color = Color(0xFF121820),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        if (state.busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val image = state.image
        val corners = state.corners
        if (image != null && corners != null) {
            // 1. Clean Instant Plate Result Card (Front and center!)
            PhotoResultCard(
                state = state,
                onCopy = { plateText ->
                    val formatted = AlgerianPlateFormat.formatForDisplay(plateText, state.regionCode)
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("License Plate", formatted))
                    Toast.makeText(context, "Copied $formatted", Toast.LENGTH_SHORT).show()
                },
                onSaveHistory = viewModel::saveToHistory,
                onWiden = { viewModel.expandCornersOutward() }
            )

            // 2. Interactive Photo Frame & 4-Corner Magnifier Canvas
            PhotoCanvasCard(
                image = image,
                corners = corners,
                onMove = viewModel::moveCorner,
                onRelease = viewModel::reread,
                onReset = viewModel::resetCorners,
                onExpand = { viewModel.expandCornersOutward() }
            )

            // 3. Expandable Advanced Inspector & Training Sample Labeler
            ExpandableTrainingStudio(
                state = state,
                expanded = studioExpanded,
                onToggleExpanded = { studioExpanded = !studioExpanded },
                viewModel = viewModel
            )
        } else if (!state.busy) {
            PhotoHeroEmptyState(
                onTakePhoto = launchCamera,
                onPickGallery = launchGallery
            )
        }
    }
}

@Composable
private fun PhotoHeroEmptyState(
    onTakePhoto: () -> Unit,
    onPickGallery: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Snap or upload a photo of a vehicle to detect, straighten, and read its license plate offline.",
            color = Color(0xFF94A3B8),
            fontSize = 14.sp,
            lineHeight = 20.sp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SourceActionCard(
                title = "Camera",
                subtitle = "Take a high-res photo",
                accentColor = Color(0xFF10B981),
                isCamera = true,
                onClick = onTakePhoto,
                modifier = Modifier.weight(1f)
            )
            SourceActionCard(
                title = "Gallery",
                subtitle = "Choose existing image",
                accentColor = Color(0xFF38BDF8),
                isCamera = false,
                onClick = onPickGallery,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SourceActionCard(
    title: String,
    subtitle: String,
    accentColor: Color,
    isCamera: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 26.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(accentColor.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, accentColor.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(24.dp)) {
                    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val w = size.width
                    val h = size.height
                    if (isCamera) {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(w * 0.08f, h * 0.24f),
                            size = Size(w * 0.84f, h * 0.60f),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                            style = stroke
                        )
                        drawCircle(accentColor, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.54f), style = stroke)
                        drawLine(accentColor, Offset(w * 0.34f, h * 0.14f), Offset(w * 0.66f, h * 0.14f), stroke.width, StrokeCap.Round)
                    } else {
                        drawRoundRect(
                            color = accentColor,
                            topLeft = Offset(w * 0.10f, h * 0.14f),
                            size = Size(w * 0.80f, h * 0.72f),
                            cornerRadius = CornerRadius(4.dp.toPx()),
                            style = stroke
                        )
                        drawCircle(accentColor, radius = w * 0.08f, center = Offset(w * 0.34f, h * 0.38f))
                        val mountain = Path().apply {
                            moveTo(w * 0.16f, h * 0.76f)
                            lineTo(w * 0.44f, h * 0.50f)
                            lineTo(w * 0.62f, h * 0.66f)
                            lineTo(w * 0.76f, h * 0.54f)
                            lineTo(w * 0.86f, h * 0.76f)
                        }
                        drawPath(mountain, accentColor, style = stroke)
                    }
                }
            }
            Text(text = title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(text = subtitle, color = Color(0xFF94A3B8), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Clean consumer result card showing the authentic Algerian plate graphic, Wilaya/Category/Year
 * pills, Copy action, and Save to History button (or a 1-tap Widen Frame helper if clipped).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotoResultCard(
    state: PhotoUiState,
    onCopy: (String) -> Unit,
    onSaveHistory: () -> Unit,
    onWiden: () -> Unit
) {
    val reading = state.reading ?: return
    val validated = reading.validatedText
    val bestText = validated ?: reading.rawText
    val info = remember(validated, state.regionCode) {
        validated?.let { AlgerianPlateFormat.parse(it, state.regionCode) }
    }
    val meanConf = remember(reading) {
        if (reading.charConfidences.isNotEmpty()) {
            (reading.charConfidences.average() * 100).toInt().coerceIn(0, 100)
        } else {
            0
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(
            width = 1.dp,
            color = if (validated != null) Color(0xFF10B981).copy(alpha = 0.45f) else Color(0xFFF59E0B).copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (validated != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = Color(0xFF064E3B), shape = CircleShape) {
                        Text(
                            text = "Recognized • $meanConf%",
                            color = Color(0xFFA7F3D0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (state.savedToHistory) {
                        Text("✓ In History", color = Color(0xFF10B981), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                AlgerianPlateBadge(
                    plateText = validated,
                    regionCode = state.regionCode,
                    isYellowRearStyle = state.plateColor == "yellow",
                    modifier = Modifier.fillMaxWidth()
                )

                if (info != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SmallPill("${info.wilayaCode} • ${info.wilayaName}", highlight = true)
                        SmallPill(info.categoryLabel)
                        SmallPill("Year ${info.fullYear}")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onCopy(validated) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF10B981),
                            contentColor = Color(0xFF042F2E)
                        )
                    ) {
                        Text("Copy Number", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    OutlinedButton(
                        onClick = onSaveHistory,
                        enabled = !state.savedToHistory,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (state.savedToHistory) "Saved" else "Save to History", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            } else {
                Text(
                    text = if (bestText.isNotEmpty()) "Partial read: $bestText" else "Plate not clear yet",
                    color = Color(0xFFFACC15),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "If a digit on the edge was cut off, tap Widen Frame or drag the 4 green corner handles onto the plate corners below.",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onWiden,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Widen Frame +8%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (bestText.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { onCopy(bestText) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Copy Raw", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, highlight: Boolean = false) {
    Surface(
        color = if (highlight) Color(0xFF1E293B) else Color(0xFF18202C),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF334155))
    ) {
        Text(
            text = text,
            color = if (highlight) Color.White else Color(0xFFCBD5E1),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * Interactive photo preview with draggable 4-corner handles and a live magnifying loupe
 * (no raw pixel coordinate clutter).
 */
@Composable
private fun PhotoCanvasCard(
    image: android.graphics.Bitmap,
    corners: FloatArray,
    onMove: (Int, Float, Float) -> Unit,
    onRelease: () -> Unit,
    onReset: () -> Unit,
    onExpand: () -> Unit
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableIntStateOf(-1) }
    val bitmap = remember(image) { image.asImageBitmap() }
    val scale = if (size.width == 0) 1f else min(size.width.toFloat() / image.width, size.height.toFloat() / image.height)
    val dx = (size.width - image.width * scale) / 2
    val dy = (size.height - image.height * scale) / 2
    fun toView(i: Int) = Offset(corners[2 * i] * scale + dx, corners[2 * i + 1] * scale + dy)

    val currentCorners by rememberUpdatedState(corners)
    val currentScale by rememberUpdatedState(scale)
    val currentDx by rememberUpdatedState(dx)
    val currentDy by rememberUpdatedState(dy)
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val displayAspect = (image.width.toFloat() / image.height).coerceAtLeast(0.72f)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Drag corners to refine crop",
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onExpand, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("Widen +8%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text("Reset", fontSize = 12.sp)
                    }
                }
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF090D12))
                    .aspectRatio(displayAspect)
                    .pointerInput(image) {
                        val hitRadiusPx = 34.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val s = currentScale
                            if (s <= 0f) return@awaitEachGesture
                            val c = currentCorners
                            val cdx = currentDx
                            val cdy = currentDy
                            fun handlePos(i: Int) = Offset(c[2 * i] * s + cdx, c[2 * i + 1] * s + cdy)

                            val nearest = (0 until 4).minByOrNull {
                                val delta = handlePos(it) - down.position
                                hypot(delta.x, delta.y)
                            } ?: return@awaitEachGesture
                            val dist = (handlePos(nearest) - down.position).let { hypot(it.x, it.y) }
                            if (dist > hitRadiusPx) {
                                // Not touching a corner handle -> leave events unconsumed so verticalScroll works!
                                return@awaitEachGesture
                            }

                            down.consume()
                            dragging = nearest
                            var moved = false
                            try {
                                drag(down.id) { change ->
                                    change.consume()
                                    moved = true
                                    val latestScale = currentScale
                                    if (latestScale > 0f) {
                                        currentOnMove(
                                            nearest,
                                            (change.position.x - currentDx) / latestScale,
                                            (change.position.y - currentDy) / latestScale
                                        )
                                    }
                                }
                                if (moved) {
                                    currentOnRelease()
                                }
                            } finally {
                                dragging = -1
                            }
                        }
                    }
            ) {
                Canvas(Modifier.matchParentSize().onSizeChanged { size = it }) {
                    drawImage(
                        bitmap,
                        dstOffset = IntOffset(dx.toInt(), dy.toInt()),
                        dstSize = IntSize((image.width * scale).toInt(), (image.height * scale).toInt())
                    )

                    val poly = Path().apply {
                        val p0 = toView(0)
                        moveTo(p0.x, p0.y)
                        for (i in 1..3) {
                            val pi = toView(i)
                            lineTo(pi.x, pi.y)
                        }
                        close()
                    }
                    drawPath(poly, Color(0xFF10B981).copy(alpha = 0.14f))
                    for (i in 0 until 4) {
                        drawLine(
                            color = Color(0xFF10B981),
                            start = toView(i),
                            end = toView((i + 1) % 4),
                            strokeWidth = 2.5.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Clean emerald/gold handles
                    for (i in 0 until 4) {
                        val pt = toView(i)
                        val isActive = dragging == i
                        val handleColor = if (isActive) Color(0xFFFACC15) else Color(0xFF10B981)
                        val r = if (isActive) 11.dp.toPx() else 7.5.dp.toPx()
                        drawCircle(Color(0xD90B0F14), radius = r + 2.dp.toPx(), center = pt)
                        drawCircle(handleColor, radius = r, center = pt, style = Stroke(width = 2.8.dp.toPx()))
                        drawCircle(Color.White, radius = 2.5.dp.toPx(), center = pt)
                    }

                    // Live Magnifying Loupe while dragging
                    if (dragging in 0..3) {
                        val activeImgX = corners[2 * dragging]
                        val activeImgY = corners[2 * dragging + 1]
                        val activeViewPt = toView(dragging)
                        val loupeRadius = 48.dp.toPx()
                        val pad = 14.dp.toPx()
                        val loupeCenter = if (activeViewPt.x < this.size.width * 0.45f && activeViewPt.y < this.size.height * 0.45f) {
                            Offset(this.size.width - loupeRadius - pad, loupeRadius + pad)
                        } else {
                            Offset(loupeRadius + pad, loupeRadius + pad)
                        }

                        val srcHalf = 36
                        val srcLeft = (activeImgX.roundToInt() - srcHalf).coerceIn(0, (image.width - 2 * srcHalf).coerceAtLeast(0))
                        val srcTop = (activeImgY.roundToInt() - srcHalf).coerceIn(0, (image.height - 2 * srcHalf).coerceAtLeast(0))
                        val srcW = (2 * srcHalf).coerceAtMost(image.width - srcLeft)
                        val srcH = (2 * srcHalf).coerceAtMost(image.height - srcTop)

                        val circlePath = Path().apply {
                            addOval(
                                Rect(
                                    loupeCenter.x - loupeRadius,
                                    loupeCenter.y - loupeRadius,
                                    loupeCenter.x + loupeRadius,
                                    loupeCenter.y + loupeRadius
                                )
                            )
                        }
                        clipPath(circlePath, clipOp = ClipOp.Intersect) {
                            drawCircle(Color(0xFF0B0F14), radius = loupeRadius, center = loupeCenter)
                            drawImage(
                                image = bitmap,
                                srcOffset = IntOffset(srcLeft, srcTop),
                                srcSize = IntSize(srcW, srcH),
                                dstOffset = IntOffset(
                                    (loupeCenter.x - loupeRadius).roundToInt(),
                                    (loupeCenter.y - loupeRadius).roundToInt()
                                ),
                                dstSize = IntSize((loupeRadius * 2).roundToInt(), (loupeRadius * 2).roundToInt())
                            )
                            drawLine(
                                Color(0xFFFACC15),
                                Offset(loupeCenter.x - loupeRadius, loupeCenter.y),
                                Offset(loupeCenter.x + loupeRadius, loupeCenter.y),
                                strokeWidth = 1.5.dp.toPx()
                            )
                            drawLine(
                                Color(0xFFFACC15),
                                Offset(loupeCenter.x, loupeCenter.y - loupeRadius),
                                Offset(loupeCenter.x, loupeCenter.y + loupeRadius),
                                strokeWidth = 1.5.dp.toPx()
                            )
                        }
                        drawCircle(
                            color = Color(0xFFFACC15),
                            radius = loupeRadius,
                            center = loupeCenter,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

/**
 * Collapsible section containing the rectified crop preview, per-digit confidence slots,
 * and ground-truth training sample saver.
 */
@Composable
private fun ExpandableTrainingStudio(
    state: PhotoUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    viewModel: PhotoViewModel
) {
    val reading = state.reading
    val crop = remember(reading) {
        reading?.let { BitmapFactory.decodeByteArray(it.cropJpeg, 0, it.cropJpeg.size)?.asImageBitmap() }
    }
    val typedInfo = remember(state.text, state.regionCode) {
        AlgerianPlateFormat.parse(state.text, state.regionCode)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Crop Details & Training Label",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Inspect straightened crop, digit scores, or save a training sample",
                        color = Color(0xFF64748B),
                        fontSize = 11.sp
                    )
                }
                Text(
                    text = if (expanded) "Hide ▲" else "Open ▼",
                    color = Color(0xFF38BDF8),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HorizontalDivider(color = Color(0xFF1E293B))

                    // Straightened Crop Preview
                    crop?.let {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Straightened Plate Crop", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            Image(
                                bitmap = it,
                                contentDescription = "Rectified plate",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(70.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                            )
                        }
                    }

                    // Per-digit confidence chips
                    if (reading != null && reading.rawText.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Per-Digit Confidence", color = Color(0xFF94A3B8), fontSize = 12.sp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                reading.rawText.forEachIndexed { i, ch ->
                                    val conf = reading.charConfidences.getOrElse(i) { 0f }
                                    val chipColor = when {
                                        conf >= 0.85f -> Color(0xFF10B981)
                                        conf >= 0.60f -> Color(0xFFF59E0B)
                                        else -> Color(0xFFEF4444)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF1B2430))
                                            .border(1.dp, chipColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = ch.toString(),
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Black,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "${(conf * 100).toInt()}%",
                                            color = chipColor,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = Color(0xFF1E293B))

                    // Ground-Truth Label Editor
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Correct Label for Retraining", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = viewModel::useReadingText) {
                            Text("Use OCR Read", fontSize = 12.sp)
                        }
                    }

                    OutlinedTextField(
                        value = state.text,
                        onValueChange = viewModel::setText,
                        enabled = !state.skip,
                        label = { Text("True plate digits (10 or 11 digits)") },
                        supportingText = {
                            if (state.skip) {
                                Text("Unreadable — saving corner outline only")
                            } else if (typedInfo != null) {
                                Text(
                                    text = "✓ ${typedInfo.formattedHyphen} (${typedInfo.summaryLabel})",
                                    color = Color(0xFF10B981)
                                )
                            } else if (state.text.isNotEmpty()) {
                                Text(
                                    text = "${state.text.length} digits entered (standard plate has 10 or 11 digits)",
                                    color = Color(0xFFF59E0B)
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (lines in 1..3) {
                            FilterChip(
                                selected = state.layoutLines == lines,
                                onClick = { viewModel.setLayout(lines) },
                                label = { Text("${lines}L") }
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        FilterChip(
                            selected = state.plateColor == "yellow",
                            onClick = { viewModel.setColor("yellow") },
                            label = { Text("Rear Yellow") }
                        )
                        FilterChip(
                            selected = state.plateColor == "white",
                            onClick = { viewModel.setColor("white") },
                            label = { Text("Front White") }
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = state.skip, onCheckedChange = viewModel::setSkip)
                        Text("Unreadable plate (save corners only)", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                    }

                    Button(
                        onClick = viewModel::save,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save Training Sample", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

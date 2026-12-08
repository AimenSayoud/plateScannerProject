package com.example.alpr.featurehistory.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.database.format.AlgerianPlateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onExportCsv: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val timeFormat = remember(locale) { SimpleDateFormat("HH:mm", locale) }
    val fullDateFormat = remember(locale) { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale) }
    var selectedScan by remember { mutableStateOf<ScanRecordEntity?>(null) }

    val copyPlate = { plateText: String, region: String ->
        val formatted = AlgerianPlateFormat.formatForDisplay(plateText, region)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("License Plate", formatted))
        Toast.makeText(context, "Copied $formatted", Toast.LENGTH_SHORT).show()
    }

    val groupedScans = remember(uiState.scans) { groupByDayBucket(uiState.scans) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // Header & Export Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "History",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (uiState.totalCount > 0) {
                    Text(
                        text = if (uiState.scans.size == uiState.totalCount) {
                            "${uiState.totalCount} saved plate${if (uiState.totalCount == 1) "" else "s"}"
                        } else {
                            "${uiState.scans.size} of ${uiState.totalCount} plates"
                        },
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp
                    )
                }
            }
            if (uiState.scans.isNotEmpty()) {
                Surface(
                    color = Color(0xFF1B2430),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onExportCsv(viewModel.csvExport()) }
                ) {
                    Text(
                        text = "Export CSV",
                        color = Color(0xFFF8FAFC),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        if (uiState.totalCount > 0) {
            Spacer(modifier = Modifier.height(12.dp))

            // Search bar with vector search & clear icons
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::onSearchQueryChanged,
                placeholder = { Text("Search digits, wilaya (Alger, Blida) or type…", color = Color(0xFF64748B), fontSize = 13.sp) },
                leadingIcon = {
                    Canvas(Modifier.size(16.dp)) {
                        val s = 1.8.dp.toPx()
                        drawCircle(Color(0xFF64748B), radius = size.width * 0.36f, center = Offset(size.width * 0.42f, size.height * 0.42f), style = Stroke(s))
                        drawLine(Color(0xFF64748B), Offset(size.width * 0.68f, size.height * 0.68f), Offset(size.width * 0.92f, size.height * 0.92f), s, StrokeCap.Round)
                    }
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                            Canvas(Modifier.size(11.dp)) {
                                val s = 1.8.dp.toPx()
                                drawLine(Color(0xFF94A3B8), Offset(0f, 0f), Offset(size.width, size.height), s, StrokeCap.Round)
                                drawLine(Color(0xFF94A3B8), Offset(size.width, 0f), Offset(0f, size.height), s, StrokeCap.Round)
                            }
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Dynamic Wilaya Quick-Filter Chips (shown when multiple Wilayas exist in history)
            if (uiState.wilayaFilters.size >= 2) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = uiState.selectedWilaya == null,
                        onClick = { viewModel.onWilayaSelected(null) },
                        label = { Text("All (${uiState.totalCount})", fontSize = 12.sp) }
                    )
                    uiState.wilayaFilters.forEach { w ->
                        FilterChip(
                            selected = uiState.selectedWilaya == w.code,
                            onClick = { viewModel.onWilayaSelected(w.code) },
                            label = { Text("${w.code} • ${w.name} (${w.count})", fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (uiState.scans.isEmpty()) {
            HistoryEmptyCard(hasStoredScans = uiState.totalCount > 0, query = uiState.searchQuery)
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                groupedScans.forEach { (bucketTitle, bucketItems) ->
                    item(key = "header_$bucketTitle") {
                        Text(
                            text = bucketTitle,
                            color = Color(0xFF64748B),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    items(bucketItems, key = { it.id }) { scan ->
                        ScanCard(
                            scan = scan,
                            timeLabel = timeFormat.format(Date(scan.timestamp)),
                            onClick = { selectedScan = scan },
                            onCopy = { copyPlate(scan.plateNumber, scan.regionCode) },
                            onDelete = { viewModel.deleteScan(scan) }
                        )
                    }
                }
            }
        }
    }

    selectedScan?.let { scan ->
        ScanDetailDialog(
            scan = scan,
            formattedDate = fullDateFormat.format(Date(scan.timestamp)),
            onCopy = { copyPlate(scan.plateNumber, scan.regionCode) },
            onDelete = {
                viewModel.deleteScan(scan)
                selectedScan = null
            },
            onDismiss = { selectedScan = null }
        )
    }
}

private fun groupByDayBucket(scans: List<ScanRecordEntity>): List<Pair<String, List<ScanRecordEntity>>> {
    if (scans.isEmpty()) return emptyList()
    val groups = LinkedHashMap<String, MutableList<ScanRecordEntity>>()
    val yesterdayCal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val dateHeaderFmt = SimpleDateFormat("MMM d, yyyy", java.util.Locale.getDefault())

    for (scan in scans) {
        val cal = Calendar.getInstance().apply { timeInMillis = scan.timestamp }
        val bucket = when {
            DateUtils.isToday(scan.timestamp) -> "Today"
            cal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
            else -> dateHeaderFmt.format(Date(scan.timestamp))
        }
        groups.getOrPut(bucket) { mutableListOf() }.add(scan)
    }
    return groups.entries.map { it.key to it.value }
}

@Composable
private fun HistoryEmptyCard(hasStoredScans: Boolean, query: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (!hasStoredScans) "No Saved Plates Yet" else "No Matching Plates",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (!hasStoredScans) {
                    "Plates captured in the Scanner or saved from Photo Scan appear here with their crop and Wilaya details."
                } else {
                    "No plates matched \"$query\". Try searching by digits or wilaya name."
                },
                color = Color(0xFF94A3B8),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
fun ScanCard(
    scan: ScanRecordEntity,
    timeLabel: String,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val info = remember(scan.plateNumber, scan.regionCode) {
        AlgerianPlateFormat.parse(scan.plateNumber, scan.regionCode)
    }
    val displayPlate = info?.formattedHyphen ?: scan.plateNumber
    val confPct = (scan.confidence * 100).toInt().coerceIn(0, 100)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121820)),
        border = BorderStroke(1.dp, Color(0xFF1E293B))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CropThumbnail(scan.cropImagePath, modifier = Modifier.width(88.dp).height(44.dp))
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // Compact authentic yellow Algerian plate pill (no foreign blue strip)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFFACC15)))
                        )
                        .border(1.dp, Color(0xFF0F172A), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = displayPlate,
                        color = Color(0xFF090D16),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                }

                Text(
                    text = info?.let { "${it.wilayaName} (${it.wilayaCode}) • ${it.categoryLabel} '${it.yearDigits}" }
                        ?: "Confidence $confPct%",
                    color = Color(0xFFCBD5E1),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )

                Text(
                    text = "$timeLabel • $confPct%",
                    color = Color(0xFF64748B),
                    fontSize = 11.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                    VectorCopySmall(tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    VectorTrashSmall(tint = Color(0xFFEF4444).copy(alpha = 0.85f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun VectorCopySmall(tint: Color, modifier: Modifier = Modifier) {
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

@Composable
private fun VectorTrashSmall(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val s = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(tint, Offset(w * 0.15f, h * 0.24f), Offset(w * 0.85f, h * 0.24f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.36f, h * 0.12f), Offset(w * 0.64f, h * 0.12f), s, StrokeCap.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.24f),
            size = Size(w * 0.52f, h * 0.64f),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = s)
        )
    }
}

@Composable
private fun ScanDetailDialog(
    scan: ScanRecordEntity,
    formattedDate: String,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val info = remember(scan.plateNumber, scan.regionCode) {
        AlgerianPlateFormat.parse(scan.plateNumber, scan.regionCode)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121820),
        title = {
            // Authentic Algerian plate banner inside dialog
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFFACC15))))
                    .border(2.dp, Color(0xFF0F172A), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = info?.formattedHyphen ?: scan.plateNumber,
                    color = Color(0xFF090D16),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 20.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CropThumbnail(
                    path = scan.cropImagePath,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                )
                if (info != null) {
                    DetailRow("Wilaya", "${info.wilayaName} (${info.wilayaCode})")
                    DetailRow("Vehicle Type", info.categoryLabel)
                    DetailRow("Registration Year", "${info.fullYear}")
                    DetailRow("Serial Number", info.serial)
                }
                DetailRow("Confidence", "${(scan.confidence * 100).toInt()}%")
                DetailRow("Captured", formattedDate)
            }
        },
        confirmButton = {
            Button(
                onClick = onCopy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF10B981),
                    contentColor = Color(0xFF042F2E)
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Copy Number", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text("Delete", color = Color(0xFFEF4444))
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color(0xFF94A3B8), fontSize = 13.sp)
        Text(text = value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Preview of the saved rectified crop, decoded off the main thread. */
@Composable
private fun CropThumbnail(path: String?, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, path) {
        value = path?.let { withContext(Dispatchers.IO) { BitmapFactory.decodeFile(it) } }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "Plate crop",
            contentScale = ContentScale.FillBounds,
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
        )
    } else {
        Box(
            modifier = modifier
                .background(Color(0xFF1B2430), RoundedCornerShape(8.dp))
                .border(1.dp, Color(0xFF334155), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("—", color = Color(0xFF64748B), fontSize = 12.sp)
        }
    }
}

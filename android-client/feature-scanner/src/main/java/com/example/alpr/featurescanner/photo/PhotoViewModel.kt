package com.example.alpr.featurescanner.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.storage.ActiveLearningCollector
import com.example.alpr.database.storage.LabelledSample
import com.example.alpr.database.storage.LabelledSampleStore
import com.example.alpr.database.storage.ModelPrediction
import com.example.alpr.database.storage.PlateCropStore
import com.example.alpr.engine.StillAnalysis
import com.example.alpr.engine.rectifier.PlateQuadExpander
import com.example.alpr.featurescanner.engine.AlprEngineSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import kotlin.math.max

data class PhotoUiState(
    val image: Bitmap? = null,
    val busy: Boolean = false,
    val message: String? = null,
    /** Detector output for the current photo (null: no plate found or not analysed yet). */
    val detection: StillAnalysis? = null,
    /** Reading of the current (possibly user-moved) corners. */
    val reading: StillAnalysis? = null,
    /** 8 values: x, y for TL, TR, BR, BL in image pixels. */
    val corners: FloatArray? = null,
    val text: String = "",
    val layoutLines: Int = 1,
    val plateColor: String = "yellow",
    val skip: Boolean = false,
    val savedCount: Int = 0,
    val savedToHistory: Boolean = false,
    val regionCode: String = "DZ"
)

@HiltViewModel
class PhotoViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engineSource: AlprEngineSource,
    private val dao: ScanHistoryDao,
    private val crops: PlateCropStore,
    private val samples: LabelledSampleStore,
    private val hardCases: ActiveLearningCollector,
    private val preferences: UserPreferencesRepository
) : ViewModel() {

    companion object {
        const val MAX_SIDE = 1600
    }

    private val _state = MutableStateFlow(PhotoUiState())
    val state: StateFlow<PhotoUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val region = preferences.userPreferencesFlow.first().selectedRegion
            _state.update { it.copy(savedCount = samples.count(), regionCode = region) }
        }
    }

    /** A fresh file in cache/captures for the camera app to write into. */
    fun newCaptureFile(): File = File(context.cacheDir, "captures").apply { mkdirs() }.let { File(it, "capture_${System.currentTimeMillis()}.jpg") }

    fun load(uri: Uri) = viewModelScope.launch {
        _state.update { PhotoUiState(busy = true, savedCount = it.savedCount, regionCode = it.regionCode) }
        val bitmap = withContext(Dispatchers.IO) { decode(uri) }
        if (bitmap == null) {
            _state.update { it.copy(busy = false, message = "Could not open this image. Please try another photo.") }
            return@launch
        }
        val detection = withContext(Dispatchers.Default) {
            withMat(bitmap) { engineSource.get().coordinator.analyzeStillMultiMargin(it, _state.value.regionCode, minConfidence = 0.25f) }
        }
        val corners = detection?.corners?.let { flattenClamped(it, bitmap.width, bitmap.height) } ?: defaultCorners(bitmap)
        val initialReading = detection ?: withContext(Dispatchers.Default) {
            withMat(bitmap) { engineSource.get().coordinator.readWithCorners(it, points(corners), _state.value.regionCode) }
        }
        _state.update {
            it.copy(
                image = bitmap, busy = false, detection = detection, reading = initialReading, corners = corners,
                text = (initialReading.validatedText ?: initialReading.rawText).filter(Char::isDigit).take(12),
                savedToHistory = false,
                message = if (detection == null) "Drag the 4 corner handles onto the plate to read it" else null
            )
        }
    }

    fun moveCorner(index: Int, x: Float, y: Float) {
        val image = _state.value.image ?: return
        val corners = _state.value.corners?.copyOf() ?: return
        corners[2 * index] = x.coerceIn(0f, image.width.toFloat())
        corners[2 * index + 1] = y.coerceIn(0f, image.height.toFloat())
        _state.update { it.copy(corners = corners) }
    }

    /** Resets the 4 corners to the detector's original prediction (or default box) and re-reads. */
    fun resetCorners() {
        val s = _state.value
        val image = s.image ?: return
        val reset = s.detection?.corners?.let { flattenClamped(it, image.width, image.height) } ?: defaultCorners(image)
        _state.update { it.copy(corners = reset, savedToHistory = false) }
        reread()
    }

    /**
     * Expands the 4 corners outward along the plate's horizontal (TL->TR, BL->BR) and vertical
     * (TL->BL, TR->BR) edge vectors (+8% horizontal width, +2% vertical height) and re-reads.
     */
    fun expandCornersOutward(widthExpansion: Float = 0.08f, heightExpansion: Float = 0.02f) {
        val s = _state.value
        val image = s.image ?: return
        val current = s.corners ?: return
        val expanded = PlateQuadExpander.expand(
            points(current),
            widthExpansion = widthExpansion.toDouble(),
            heightExpansion = heightExpansion.toDouble()
        )
        val clamped = flattenClamped(expanded, image.width, image.height)
        _state.update { it.copy(corners = clamped, savedToHistory = false) }
        reread()
    }

    /** Copies the current OCR reading into the ground-truth text box. */
    fun useReadingText() {
        val reading = _state.value.reading ?: return
        val best = (reading.validatedText ?: reading.rawText).filter(Char::isDigit).take(12)
        if (best.isNotEmpty()) {
            _state.update { it.copy(text = best, skip = false) }
        }
    }

    /** Re-reads the plate inside the current corners (after the user moved them). */
    fun reread() = viewModelScope.launch {
        val s = _state.value
        val image = s.image ?: return@launch
        val corners = s.corners ?: return@launch
        val reading = withContext(Dispatchers.Default) {
            withMat(image) { engineSource.get().coordinator.readWithCorners(it, points(corners), s.regionCode) }
        }
        val bestDigits = (reading.validatedText ?: reading.rawText).filter(Char::isDigit).take(12)
        _state.update {
            it.copy(
                reading = reading,
                text = bestDigits.ifEmpty { it.text },
                savedToHistory = false
            )
        }
    }

    /** Saves the recognized photo plate directly into the user's Scan History. */
    fun saveToHistory() = viewModelScope.launch(Dispatchers.IO) {
        val s = _state.value
        val reading = s.reading ?: return@launch
        val plate = reading.validatedText ?: reading.rawText.takeIf { it.isNotBlank() } ?: return@launch
        val conf = if (reading.charConfidences.isNotEmpty()) reading.charConfidences.average().toFloat() else 0.9f
        val now = System.currentTimeMillis()
        val cropPath = crops.save(reading.cropJpeg, now, plate).absolutePath
        dao.insertScan(
            ScanRecordEntity(
                plateNumber = plate,
                regionCode = s.regionCode,
                confidence = conf,
                cropImagePath = cropPath,
                timestamp = now
            )
        )
        _state.update { it.copy(savedToHistory = true, message = "Saved to History") }
    }

    fun setText(text: String) = _state.update { it.copy(text = text.filter(Char::isDigit).take(12)) }
    fun setLayout(lines: Int) = _state.update { it.copy(layoutLines = lines) }
    fun setColor(color: String) = _state.update { it.copy(plateColor = color) }
    fun setSkip(skip: Boolean) = _state.update { it.copy(skip = skip) }

    fun save() = viewModelScope.launch {
        val s = _state.value
        val image = s.image ?: return@launch
        val corners = s.corners ?: return@launch
        if (!s.skip && s.text.isBlank()) {
            _state.update { it.copy(message = "Type the plate number, or mark it unreadable") }
            return@launch
        }
        val reading = withContext(Dispatchers.Default) {
            withMat(image) { engineSource.get().coordinator.readWithCorners(it, points(corners), s.regionCode) }
        }
        val detection = s.detection
        withContext(Dispatchers.IO) {
            samples.save(
                LabelledSample(
                    imageJpeg = jpeg(image), imageWidth = image.width, imageHeight = image.height,
                    corners = corners, text = if (s.skip) "" else s.text, regionCode = s.regionCode,
                    layoutLines = s.layoutLines, plateColor = s.plateColor, skip = s.skip,
                    cropJpeg = reading.cropJpeg,
                    prediction = ModelPrediction(detection?.detectorScore, detection?.corners?.let { flatten(it) },
                        detection?.rawText.orEmpty(), detection?.validatedText),
                    createdMs = System.currentTimeMillis()
                )
            )
        }
        _state.update { PhotoUiState(savedCount = samples.count(), regionCode = it.regionCode, message = "Saved training sample #${samples.count()}") }
    }

    /** Zips labelled samples + hard cases into cache/exports for the share sheet. */
    suspend fun export(): File = withContext(Dispatchers.IO) {
        val zip = File(File(context.cacheDir, "exports"), "plate_samples_${System.currentTimeMillis()}.zip")
        samples.exportZip(zip, listOf(hardCases.directory))
    }

    private fun decode(uri: Uri): Bitmap? {
        return try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (rawBytes.isEmpty()) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return null

            val rotation = try {
                ExifInterface(ByteArrayInputStream(rawBytes)).rotationDegrees
            } catch (_: Exception) {
                0
            }

            val longSide = max(decoded.width, decoded.height)
            val scale = if (longSide > MAX_SIDE) MAX_SIDE.toFloat() / longSide else 1f
            val transformed = if (rotation == 0 && scale == 1f) {
                decoded
            } else {
                val m = Matrix().apply {
                    postScale(scale, scale)
                    postRotate(rotation.toFloat())
                }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
            }
            if (transformed.config == Bitmap.Config.ARGB_8888) {
                transformed
            } else {
                transformed.copy(Bitmap.Config.ARGB_8888, false)
            }
        } catch (_: Exception) {
            null
        }
    }

    private inline fun <T> withMat(bitmap: Bitmap, block: (Mat) -> T): T {
        val rgba = Mat()
        val rgb = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            return block(rgb)
        } finally {
            rgba.release()
            rgb.release()
        }
    }

    private fun jpeg(bitmap: Bitmap): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()

    private fun flatten(points: Array<Point>) = FloatArray(8) { i -> (if (i % 2 == 0) points[i / 2].x else points[i / 2].y).toFloat() }

    private fun flattenClamped(points: Array<Point>, width: Int, height: Int) = FloatArray(8) { i ->
        if (i % 2 == 0) {
            points[i / 2].x.toFloat().coerceIn(0f, width.toFloat())
        } else {
            points[i / 2].y.toFloat().coerceIn(0f, height.toFloat())
        }
    }

    private fun points(c: FloatArray) = Array(4) { Point(c[2 * it].toDouble(), c[2 * it + 1].toDouble()) }

    private fun defaultCorners(b: Bitmap): FloatArray {
        val w = b.width * 0.5f
        val h = w / 4.7f
        val x0 = (b.width - w) / 2
        val y0 = (b.height - h) / 2
        return floatArrayOf(x0, y0, x0 + w, y0, x0 + w, y0 + h, x0, y0 + h)
    }
}

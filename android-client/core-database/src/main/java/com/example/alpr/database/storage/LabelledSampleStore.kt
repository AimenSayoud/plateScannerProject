package com.example.alpr.database.storage

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What the models predicted for a photo, kept next to the human label to measure errors later. */
class ModelPrediction(
    val detectorScore: Float?,
    /** 8 values: x, y for TL, TR, BR, BL in image pixels; null when nothing was detected. */
    val detectedCorners: FloatArray?,
    val rawText: String,
    val validatedText: String?
)

/** One human-labelled plate photo, saved from label mode. */
class LabelledSample(
    val imageJpeg: ByteArray,
    val imageWidth: Int,
    val imageHeight: Int,
    /** 8 values: x, y for TL, TR, BR, BL in pixels of [imageJpeg]. */
    val corners: FloatArray,
    /** Digits exactly as printed, no separators; "" when [skip]. */
    val text: String,
    val regionCode: String,
    /** 1, 2 or 3 text lines. */
    val layoutLines: Int,
    /** "yellow" or "white". */
    val plateColor: String,
    /** True for unreadable plates: corners are still useful, the text is not. */
    val skip: Boolean,
    val cropJpeg: ByteArray?,
    val prediction: ModelPrediction?,
    val createdMs: Long
)

/**
 * Stores labelled samples as samples/<id>/{image.jpg, crop.jpg, label.json} in app-private
 * storage, and exports them (plus other folders such as hard cases) as one zip for training.
 * The layout is what ml-platform/data_engineering/ingest_app_samples.py reads.
 */
class LabelledSampleStore(private val dir: File) {

    companion object {
        const val SCHEMA_VERSION = 1
    }

    init {
        dir.mkdirs()
    }

    @Synchronized
    fun save(sample: LabelledSample): File {
        require(sample.corners.size == 8) { "Expected 8 corner coordinates" }
        require(sample.skip || sample.text.isNotBlank()) { "Text is required unless the plate is marked skip" }
        val id = "${sample.createdMs}_${sample.regionCode}"
        val sampleDir = File(dir, id).apply { mkdirs() }
        File(sampleDir, "image.jpg").writeBytes(sample.imageJpeg)
        sample.cropJpeg?.let { File(sampleDir, "crop.jpg").writeBytes(it) }

        val label = JSONObject()
            .put("schema", SCHEMA_VERSION)
            .put("id", id)
            .put("created_ms", sample.createdMs)
            .put("source", "app")
            .put("region", sample.regionCode)
            .put("text", sample.text)
            .put("skip", sample.skip)
            .put("layout_lines", sample.layoutLines)
            .put("plate_color", sample.plateColor)
            .put("image_width", sample.imageWidth)
            .put("image_height", sample.imageHeight)
            .put("corners", corners(sample.corners))
        sample.prediction?.let { p ->
            label.put("model", JSONObject()
                .put("detector_score", p.detectorScore?.toDouble() ?: JSONObject.NULL)
                .put("detected_corners", p.detectedCorners?.let { corners(it) } ?: JSONObject.NULL)
                .put("raw_text", p.rawText)
                .put("validated_text", p.validatedText ?: JSONObject.NULL))
        }
        File(sampleDir, "label.json").writeText(label.toString(2))
        return sampleDir
    }

    @Synchronized
    fun count(): Int = dir.listFiles { f -> f.isDirectory && File(f, "label.json").exists() }?.size ?: 0

    /** Zips [dir] and any [extraDirs] (each under its own folder name) into [zipFile]. */
    @Synchronized
    fun exportZip(zipFile: File, extraDirs: List<File> = emptyList()): File {
        zipFile.parentFile?.mkdirs()
        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            for (root in listOf(dir) + extraDirs) {
                if (!root.exists()) continue
                root.walkTopDown().filter { it.isFile }.forEach { file ->
                    zip.putNextEntry(ZipEntry("${root.name}/${file.relativeTo(root).invariantSeparatorsPath}"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        return zipFile
    }

    private fun corners(values: FloatArray) = JSONArray().apply {
        for (i in 0 until 4) put(JSONArray().put(values[2 * i].toDouble()).put(values[2 * i + 1].toDouble()))
    }
}

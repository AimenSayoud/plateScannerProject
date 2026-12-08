package com.example.alpr.database.storage

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Keeps hard cases (plate found, OCR unsure) for later retraining (plan v3 section 10).
 * Only runs when the user has switched active learning on in Settings; nothing leaves the
 * device unless the user exports the folder. Storage is capped at [maxSamples] (oldest first out).
 */
class ActiveLearningCollector(
    private val dir: File,
    private val maxSamples: Int = 500,
    private val minConfidence: Float = 0.45f,
    private val maxConfidence: Float = 0.72f
) {
    init {
        dir.mkdirs()
    }

    /** Folder holding the collected samples (included in the training export). */
    val directory: File get() = dir

    /** True when an OCR confidence falls in the ambiguity band worth collecting. */
    fun isHardCase(ocrConfidence: Float) = ocrConfidence >= minConfidence && ocrConfidence < maxConfidence

    /**
     * Saves [cropJpeg] and a JSON sidecar. [corners] are 8 values (x, y for TL, TR, BR, BL).
     * Returns false without writing anything when the case is not in the ambiguity band.
     */
    @Synchronized
    fun collect(cropJpeg: ByteArray, rawOcrText: String, ocrConfidence: Float, regionCode: String, corners: FloatArray, timestampMs: Long): Boolean {
        if (!isHardCase(ocrConfidence)) return false
        require(corners.size == 8) { "Expected 8 corner coordinates, got ${corners.size}" }
        pruneToQuota()

        val id = "hardcase_${timestampMs}_$regionCode"
        File(dir, "$id.jpg").writeBytes(cropJpeg)
        val meta = JSONObject()
            .put("sample_id", id)
            .put("raw_ocr_text", rawOcrText)
            .put("ocr_confidence", ocrConfidence.toDouble())
            .put("region_code", regionCode)
            .put("timestamp", timestampMs)
            .put("corners", JSONArray().apply { corners.forEach { put(it.toDouble()) } })
        File(dir, "$id.json").writeText(meta.toString(2))
        return true
    }

    @Synchronized
    fun count(): Int = dir.listFiles { _, name -> name.endsWith(".json") }?.size ?: 0

    @Synchronized
    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun pruneToQuota() {
        val sidecars = dir.listFiles { _, name -> name.endsWith(".json") } ?: return
        val excess = sidecars.size - maxSamples + 1
        if (excess <= 0) return
        sidecars.sortedBy { it.lastModified() }.take(excess).forEach { json ->
            json.delete()
            File(dir, json.name.removeSuffix(".json") + ".jpg").delete()
        }
    }
}

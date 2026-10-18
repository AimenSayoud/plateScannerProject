package com.example.alpr.featuresettings.activelearning

import org.json.JSONObject
import org.opencv.core.Point
import java.io.File
import java.io.FileWriter

/**
 * Metadata descriptor for an offline hard case harvested for curriculum retraining.
 */
data class HardCaseMetadata(
    val rawOcrText: String,
    val confidence: Float,
    val regionCode: String,
    val timestamp: Long,
    val corners: Array<Point>?,
    val flagReason: String
)

/**
 * Active Learning Hard-Case Harvester.
 * Automatically saves ambiguous vehicle plate crops ($0.45 \le \text{conf} < 0.72$)
 * to an isolated local dataset directory for model fine-tuning and domain adaptation.
 * Employs strict FIFO storage quota management (max 500 samples) to prevent disk exhaustion.
 */
class ActiveLearningCollector(
    private val storageDir: File,
    private val maxSamples: Int = 500
) {

    init {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
    }

    /**
     * Inspects a candidate detection/OCR result. If confidence lies within the ambiguity band
     * [0.45, 0.72), persists the crop and metadata.
     */
    @Synchronized
    fun evaluateAndCollect(
        cropJpegBytes: ByteArray,
        metadata: HardCaseMetadata,
        isEnabled: Boolean = true
    ): Boolean {
        if (!isEnabled) return false

        // Ambiguity band gate
        val isAmbiguousBand = metadata.confidence in 0.45f..0.7199f
        val isConsensusConflict = metadata.flagReason == "TEMPORAL_CONFLICT"

        if (!isAmbiguousBand && !isConsensusConflict) {
            return false // Reject confident plates and background noise
        }

        pruneOldestIfQuotaExceeded()

        val sampleId = "hardcase_${metadata.timestamp}_${metadata.regionCode}"
        val imgFile = File(storageDir, "$sampleId.jpg")
        val jsonFile = File(storageDir, "$sampleId.json")

        imgFile.writeBytes(cropJpegBytes)

        val jsonObj = JSONObject().apply {
            put("sample_id", sampleId)
            put("raw_ocr_text", metadata.rawOcrText)
            put("confidence", metadata.confidence.toDouble())
            put("region_code", metadata.regionCode)
            put("timestamp", metadata.timestamp)
            put("flag_reason", metadata.flagReason)
            if (metadata.corners != null && metadata.corners.size == 4) {
                val cornersArr = org.json.JSONArray()
                for (pt in metadata.corners) {
                    val pObj = JSONObject()
                    pObj.put("x", pt.x)
                    pObj.put("y", pt.y)
                    cornersArr.put(pObj)
                }
                put("corners", cornersArr)
            }
        }

        FileWriter(jsonFile).use { it.write(jsonObj.toString(2)) }
        return true
    }

    @Synchronized
    fun getCollectedCount(): Int {
        return storageDir.listFiles { _, name -> name.endsWith(".json") }?.size ?: 0
    }

    @Synchronized
    fun clearCollectedSamples() {
        storageDir.listFiles()?.forEach { it.delete() }
    }

    private fun pruneOldestIfQuotaExceeded() {
        val jsonFiles = storageDir.listFiles { _, name -> name.endsWith(".json") } ?: return
        if (jsonFiles.size >= maxSamples) {
            // Sort by lastModified to evict oldest (FIFO)
            val sorted = jsonFiles.sortedBy { it.lastModified() }
            val toRemoveCount = (jsonFiles.size - maxSamples) + 1
            for (i in 0 until toRemoveCount) {
                val jf = sorted[i]
                val base = jf.name.removeSuffix(".json")
                jf.delete()
                File(storageDir, "$base.jpg").delete()
            }
        }
    }
}

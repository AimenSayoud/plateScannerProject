package com.example.alpr.featurehistory.export

import com.example.alpr.database.entity.ScanRecordEntity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Utility helper to export ALPR scan history records into standard RFC 4180 CSV and JSON formats.
 */
object ExportHelper {

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    /**
     * Converts a list of ScanRecordEntity records to an RFC 4180 compliant CSV string.
     */
    fun exportToCsv(records: List<ScanRecordEntity>): String {
        val sb = StringBuilder()
        sb.append("id,plate_number,region_code,confidence,timestamp_iso,latitude,longitude,crop_image_path\n")

        for (r in records) {
            val isoDate = isoDateFormat.format(Date(r.timestamp))
            val escapedPlate = escapeCsv(r.plateNumber)
            val escapedRegion = escapeCsv(r.regionCode)
            val latStr = r.latitude?.toString() ?: ""
            val lonStr = r.longitude?.toString() ?: ""
            val escapedPath = escapeCsv(r.cropImagePath)

            sb.append("${r.id},$escapedPlate,$escapedRegion,${String.format(Locale.US, "%.4f", r.confidence)},$isoDate,$latStr,$lonStr,$escapedPath\n")
        }

        return sb.toString()
    }

    /**
     * Converts a list of ScanRecordEntity records to a structured JSON string.
     */
    fun exportToJson(records: List<ScanRecordEntity>): String {
        val jsonArray = JSONArray()

        for (r in records) {
            val obj = JSONObject().apply {
                put("id", r.id)
                put("plate_number", r.plateNumber)
                put("region_code", r.regionCode)
                put("confidence", r.confidence.toDouble())
                put("timestamp", r.timestamp)
                put("timestamp_iso", isoDateFormat.format(Date(r.timestamp)))
                put("latitude", r.latitude ?: JSONObject.NULL)
                put("longitude", r.longitude ?: JSONObject.NULL)
                put("crop_image_path", r.cropImagePath)
            }
            jsonArray.put(obj)
        }

        return jsonArray.toString(2)
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }
    }
}

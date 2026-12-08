package com.example.alpr.featurehistory.export

import com.example.alpr.database.entity.ScanRecordEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** CSV export of scan history (RFC 4180: CRLF line breaks, quoted fields when needed). */
object ExportHelper {

    private const val CRLF = "\r\n"

    fun exportToCsv(records: List<ScanRecordEntity>): String {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val sb = StringBuilder("id,plate_number,region_code,confidence,timestamp_utc").append(CRLF)
        for (r in records) {
            sb.append(r.id).append(',')
                .append(escape(r.plateNumber)).append(',')
                .append(escape(r.regionCode)).append(',')
                .append(String.format(Locale.US, "%.4f", r.confidence)).append(',')
                .append(iso.format(Date(r.timestamp)))
                .append(CRLF)
        }
        return sb.toString()
    }

    internal fun escape(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}

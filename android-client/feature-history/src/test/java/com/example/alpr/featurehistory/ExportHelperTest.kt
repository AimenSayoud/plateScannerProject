package com.example.alpr.featurehistory

import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.featurehistory.export.ExportHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportHelperTest {

    @Test
    fun csvUsesCrlfAndUtcTimestamps() {
        val csv = ExportHelper.exportToCsv(listOf(ScanRecordEntity(7, "AB123CD", "FR", 0.9123f, null, timestamp = 0)))
        assertEquals("id,plate_number,region_code,confidence,timestamp_utc\r\n7,AB123CD,FR,0.9123,1970-01-01T00:00:00Z\r\n", csv)
    }

    @Test
    fun fieldsWithSeparatorsAreQuoted() {
        assertEquals("\"a,b\"", ExportHelper.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", ExportHelper.escape("say \"hi\""))
        assertEquals("plain", ExportHelper.escape("plain"))
    }
}

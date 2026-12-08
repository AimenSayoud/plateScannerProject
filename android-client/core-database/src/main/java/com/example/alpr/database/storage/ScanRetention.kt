package com.example.alpr.database.storage

import com.example.alpr.database.dao.ScanHistoryDao
import java.util.concurrent.TimeUnit

/** Deletes scan records older than the retention window together with their crop files. */
class ScanRetention(private val dao: ScanHistoryDao, private val crops: PlateCropStore) {

    /** Returns the number of records removed. [retentionDays] = 0 keeps everything. */
    suspend fun purgeExpired(retentionDays: Int, nowMs: Long = System.currentTimeMillis()): Int {
        if (retentionDays <= 0) return 0
        val cutoff = nowMs - TimeUnit.DAYS.toMillis(retentionDays.toLong())
        dao.findOlderThan(cutoff).forEach { crops.delete(it.cropImagePath) }
        return dao.deleteOlderThan(cutoff)
    }

    suspend fun deleteEverything() {
        dao.clearAll()
        crops.deleteAll()
    }
}

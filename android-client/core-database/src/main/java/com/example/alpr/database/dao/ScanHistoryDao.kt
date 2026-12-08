package com.example.alpr.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.example.alpr.database.entity.ScanRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanHistoryDao {

    @Insert
    suspend fun insertScan(record: ScanRecordEntity): Long

    @Query("SELECT * FROM scan_records ORDER BY timestamp DESC")
    fun getAllScans(): Flow<List<ScanRecordEntity>>

    @Query("SELECT * FROM scan_records WHERE plate_number LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchScans(query: String): Flow<List<ScanRecordEntity>>

    /** Most recent record of [plate] at or after [sinceMs]; used to suppress duplicate saves. */
    @Query("SELECT * FROM scan_records WHERE plate_number = :plate AND timestamp >= :sinceMs ORDER BY timestamp DESC LIMIT 1")
    suspend fun findRecent(plate: String, sinceMs: Long): ScanRecordEntity?

    /** Records older than [cutoffMs], so their crop files can be deleted with them. */
    @Query("SELECT * FROM scan_records WHERE timestamp < :cutoffMs")
    suspend fun findOlderThan(cutoffMs: Long): List<ScanRecordEntity>

    @Query("DELETE FROM scan_records WHERE timestamp < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int

    @Query("SELECT * FROM scan_records")
    suspend fun getAllOnce(): List<ScanRecordEntity>

    @Delete
    suspend fun deleteScan(record: ScanRecordEntity)

    @Query("DELETE FROM scan_records")
    suspend fun clearAll()
}

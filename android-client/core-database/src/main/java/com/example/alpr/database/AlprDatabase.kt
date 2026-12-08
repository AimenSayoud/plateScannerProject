package com.example.alpr.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity

/**
 * Offline scan history. Schemas are exported to core-database/schemas so every future version
 * change needs an explicit, tested Migration; there is no destructive fallback.
 */
@Database(entities = [ScanRecordEntity::class], version = 1, exportSchema = true)
abstract class AlprDatabase : RoomDatabase() {

    abstract fun scanHistoryDao(): ScanHistoryDao

    companion object {
        const val DATABASE_NAME = "alpr_offline.db"

        fun build(context: Context): AlprDatabase =
            Room.databaseBuilder(context.applicationContext, AlprDatabase::class.java, DATABASE_NAME).build()
    }
}

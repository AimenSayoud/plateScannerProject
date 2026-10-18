package com.example.alpr.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity

/**
 * Embedded offline Room Database for ALPR history.
 */
@Database(
    entities = [ScanRecordEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AlprDatabase : RoomDatabase() {

    abstract fun scanHistoryDao(): ScanHistoryDao

    companion object {
        const val DATABASE_NAME = "alpr_offline.db"

        @Volatile
        private var INSTANCE: AlprDatabase? = null

        fun getInstance(context: Context): AlprDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AlprDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

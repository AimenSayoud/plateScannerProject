package com.example.alpr.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One locked plate reading. Location is never collected by this app; the columns stay nullable. */
@Entity(
    tableName = "scan_records",
    indices = [Index(value = ["plate_number"]), Index(value = ["timestamp"])]
)
data class ScanRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    @ColumnInfo(name = "plate_number")
    val plateNumber: String,

    @ColumnInfo(name = "region_code")
    val regionCode: String,

    @ColumnInfo(name = "confidence")
    val confidence: Float,

    /** Absolute path of the JPEG crop in app-private storage, or null when none was kept. */
    @ColumnInfo(name = "crop_image_path")
    val cropImagePath: String?,

    @ColumnInfo(name = "latitude")
    val latitude: Double? = null,

    @ColumnInfo(name = "longitude")
    val longitude: Double? = null,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long
)

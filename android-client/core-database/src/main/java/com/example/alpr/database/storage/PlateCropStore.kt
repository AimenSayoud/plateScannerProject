package com.example.alpr.database.storage

import java.io.File

/**
 * Stores rectified plate crops as JPEG files in app-private storage (not backed up, not visible
 * to other apps). Records in Room reference them by absolute path.
 */
class PlateCropStore(private val dir: File) {

    init {
        dir.mkdirs()
    }

    fun save(jpeg: ByteArray, timestampMs: Long, plate: String): File {
        val safePlate = plate.filter { it.isLetterOrDigit() }.take(16)
        val file = File(dir, "${timestampMs}_$safePlate.jpg")
        file.writeBytes(jpeg)
        return file
    }

    fun delete(path: String?) {
        if (path == null) return
        val file = File(path)
        // Only ever delete inside our own directory
        if (file.canonicalFile.parentFile == dir.canonicalFile) file.delete()
    }

    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }
}

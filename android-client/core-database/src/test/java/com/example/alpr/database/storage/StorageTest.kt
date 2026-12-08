package com.example.alpr.database.storage

import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

class StorageTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val corners = floatArrayOf(0f, 0f, 10f, 0f, 10f, 5f, 0f, 5f)

    @Test
    fun collectorKeepsOnlyTheAmbiguityBand() {
        val c = ActiveLearningCollector(tmp.newFolder("hard"))
        assertFalse(c.collect(byteArrayOf(1), "AB123CD", 0.90f, "FR", corners, 1))
        assertFalse(c.collect(byteArrayOf(1), "AB123CD", 0.30f, "FR", corners, 2))
        assertTrue(c.collect(byteArrayOf(1), "AB123CD", 0.60f, "FR", corners, 3))
        assertEquals(1, c.count())
    }

    @Test
    fun collectorWritesSidecarAndHonoursQuota() {
        val dir = tmp.newFolder("hard")
        val c = ActiveLearningCollector(dir, maxSamples = 3)
        for (i in 1..5) {
            c.collect(byteArrayOf(i.toByte()), "AB12$i", 0.5f, "FR", corners, i.toLong())
            File(dir, "hardcase_${i}_FR.json").setLastModified(i * 1000L)
        }
        assertEquals(3, c.count())
        val meta = JSONObject(File(dir, "hardcase_5_FR.json").readText())
        assertEquals("AB125", meta.getString("raw_ocr_text"))
        assertEquals(8, meta.getJSONArray("corners").length())
    }

    @Test
    fun cropStoreRefusesToDeleteOutsideItsDirectory() {
        val store = PlateCropStore(tmp.newFolder("crops"))
        val outside = tmp.newFile("keep.txt")
        store.delete(outside.absolutePath)
        assertTrue(outside.exists())
        val saved = store.save(byteArrayOf(1, 2), 42, "AB-123 CD")
        assertEquals("42_AB123CD.jpg", saved.name)
        store.delete(saved.absolutePath)
        assertFalse(saved.exists())
    }

    @Test
    fun retentionDeletesOldRecordsAndTheirCrops() = runBlocking {
        val store = PlateCropStore(tmp.newFolder("crops"))
        val now = TimeUnit.DAYS.toMillis(100)
        val oldCrop = store.save(byteArrayOf(1), 1, "OLD")
        val newCrop = store.save(byteArrayOf(1), 2, "NEW")
        val dao = FakeDao(mutableListOf(
            ScanRecordEntity(1, "OLD", "FR", 0.9f, oldCrop.absolutePath, timestamp = now - TimeUnit.DAYS.toMillis(40)),
            ScanRecordEntity(2, "NEW", "FR", 0.9f, newCrop.absolutePath, timestamp = now - TimeUnit.DAYS.toMillis(5))
        ))
        assertEquals(1, ScanRetention(dao, store).purgeExpired(30, now))
        assertEquals(listOf("NEW"), dao.rows.map { it.plateNumber })
        assertFalse(oldCrop.exists())
        assertTrue(newCrop.exists())
        assertEquals(0, ScanRetention(dao, store).purgeExpired(0, now))
    }

    private class FakeDao(val rows: MutableList<ScanRecordEntity>) : ScanHistoryDao {
        override suspend fun insertScan(record: ScanRecordEntity) = record.id.also { rows += record }
        override fun getAllScans(): Flow<List<ScanRecordEntity>> = flowOf(rows)
        override fun searchScans(query: String): Flow<List<ScanRecordEntity>> = flowOf(rows.filter { query in it.plateNumber })
        override suspend fun findRecent(plate: String, sinceMs: Long) = rows.lastOrNull { it.plateNumber == plate && it.timestamp >= sinceMs }
        override suspend fun findOlderThan(cutoffMs: Long) = rows.filter { it.timestamp < cutoffMs }
        override suspend fun deleteOlderThan(cutoffMs: Long): Int {
            val before = rows.size
            rows.removeAll { it.timestamp < cutoffMs }
            return before - rows.size
        }
        override suspend fun getAllOnce() = rows.toList()
        override suspend fun deleteScan(record: ScanRecordEntity) { rows.remove(record) }
        override suspend fun clearAll() = rows.clear()
    }
}

class LabelledSampleStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun sample(text: String = "1234511816", skip: Boolean = false) = LabelledSample(
        imageJpeg = byteArrayOf(1, 2, 3), imageWidth = 1600, imageHeight = 1200,
        corners = floatArrayOf(10f, 20f, 110f, 22f, 108f, 50f, 9f, 48f),
        text = text, regionCode = "DZ", layoutLines = 1, plateColor = "yellow", skip = skip,
        cropJpeg = byteArrayOf(4, 5), prediction = ModelPrediction(0.9f, null, "123451181", null), createdMs = 42
    )

    @Test
    fun savesImageCropAndLabel() {
        val store = LabelledSampleStore(tmp.newFolder("samples"))
        val dir = store.save(sample())
        val label = JSONObject(File(dir, "label.json").readText())
        assertEquals("1234511816", label.getString("text"))
        assertEquals(4, label.getJSONArray("corners").length())
        assertEquals("123451181", label.getJSONObject("model").getString("raw_text"))
        assertTrue(File(dir, "image.jpg").exists() && File(dir, "crop.jpg").exists())
        assertEquals(1, store.count())
    }

    @Test(expected = IllegalArgumentException::class)
    fun textIsRequiredUnlessSkipped() {
        LabelledSampleStore(tmp.newFolder("samples")).save(sample(text = ""))
    }

    @Test
    fun exportZipContainsSamplesAndExtraFolders() {
        val samples = tmp.newFolder("samples")
        val hard = tmp.newFolder("hard_cases").also { File(it, "h.json").writeText("{}") }
        val store = LabelledSampleStore(samples)
        store.save(sample())
        store.save(sample(text = "", skip = true).let { s -> LabelledSample(s.imageJpeg, s.imageWidth, s.imageHeight, s.corners, "", "DZ", 2, "white", true, null, null, 43) })
        val zip = store.exportZip(File(tmp.root, "out/export.zip"), listOf(hard))
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().toList().map { it.name } }
        assertTrue(names.contains("samples/42_DZ/label.json"))
        assertTrue(names.contains("samples/43_DZ/image.jpg"))
        assertTrue(names.contains("hard_cases/h.json"))
    }
}

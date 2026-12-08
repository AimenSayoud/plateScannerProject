package com.example.alpr.modelmanager

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelAssetManagerTest {

    private val model = "not really a model".toByteArray()

    private fun manifest(sha: String = ModelAssetManager.sha256Hex(model), size: Int = model.size) = JSONObject()
        .put("schema_version", 1)
        .put("models", JSONObject().put("ocr", JSONObject()
            .put("file", "ocr.onnx").put("sha256", sha).put("bytes", size)
            .put("quality", "candidate").put("license", "MIT")
            .put("contract", JSONObject().put("input_name", "input"))))
        .toString().toByteArray()

    private fun assets(files: Map<String, ByteArray>) = ModelAssetManager { name -> files.getValue(name) }

    @Test
    fun loadsModelWhoseChecksumMatches() {
        val m = assets(mapOf("manifest.json" to manifest(), "ocr.onnx" to model)).load("ocr")
        assertArrayEquals(model, m.bytes)
        assertEquals("candidate", m.quality)
        assertEquals("input", m.contract.getString("input_name"))
    }

    @Test(expected = ModelIntegrityException::class)
    fun rejectsTamperedModel() {
        val tampered = model.copyOf().also { it[0] = (it[0] + 1).toByte() }
        assets(mapOf("manifest.json" to manifest(), "ocr.onnx" to tampered)).load("ocr")
    }

    @Test(expected = ModelIntegrityException::class)
    fun rejectsTruncatedModel() {
        assets(mapOf("manifest.json" to manifest(), "ocr.onnx" to model.copyOf(5))).load("ocr")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownRole() {
        assets(mapOf("manifest.json" to manifest(), "ocr.onnx" to model)).load("detector")
    }

    @Test
    fun sha256MatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ModelAssetManager.sha256Hex("abc".toByteArray()))
    }
}

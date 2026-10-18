package com.example.alpr.modelmanager

import android.content.Context
import java.io.File
import java.io.InputStream

/**
 * Manages loading, caching, and cryptographic verification of neural network model assets.
 * Supports dynamic regional script resolution (Latin 37, MENA Arabic, etc.).
 */
class ModelAssetManager(
    private val context: Context? = null,
    private val externalModelsDir: File? = null
) {

    /**
     * Maps an active region code (e.g. "FR", "DZ", "PL") to the corresponding OCR model ID.
     */
    fun resolveOcrModelIdForRegion(regionCode: String): String {
        return when (regionCode.uppercase()) {
            "DZ", "EG", "MA", "TN", "SA", "AE" -> "cct_xs_mena_ocr"
            else -> "cct_xs_latin37_ocr"
        }
    }

    /**
     * Resolves and verifies model bytes for a specified modelId.
     * Checks in order:
     * 1. External models directory (if dynamic pack was downloaded).
     * 2. Embedded APK assets (default fallback).
     *
     * Validates SHA-256 against ModelChecksumCatalog before returning.
     * Throws SecurityException if checksum verification fails.
     */
    fun loadAndVerifyModelBytes(modelId: String, customBytesProvider: (() -> ByteArray)? = null): ByteArray {
        val metadata = ModelChecksumCatalog.CATALOG[modelId]
            ?: throw IllegalArgumentException("Unknown model ID: $modelId")

        val rawBytes = when {
            customBytesProvider != null -> customBytesProvider()
            externalModelsDir != null && File(externalModelsDir, metadata.fileName).exists() -> {
                File(externalModelsDir, metadata.fileName).readBytes()
            }
            context != null -> {
                context.assets.open(metadata.fileName).use { it.readBytes() }
            }
            else -> {
                throw IllegalStateException("No valid context or bytes provider available to load ${metadata.fileName}")
            }
        }

        // Budget check: ensure model does not exceed maximum allowable memory footprint
        if (rawBytes.size > metadata.maxSizeBytes) {
            throw IllegalStateException(
                "Model ${metadata.fileName} size ${rawBytes.size} bytes exceeds maximum allowed budget ${metadata.maxSizeBytes} bytes!"
            )
        }

        // Integrity check
        if (!ModelChecksumCatalog.verifyChecksum(rawBytes, metadata.expectedSha256)) {
            val actual = ModelChecksumCatalog.computeSha256(rawBytes)
            throw SecurityException(
                "Cryptographic checksum verification failed for ${metadata.fileName}! Expected ${metadata.expectedSha256}, got $actual"
            )
        }

        return rawBytes
    }
}

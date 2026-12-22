package com.example.mapping

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * App-private storage helper for user-selected floor-plan images.
 * Uses Android Photo Picker URIs copied into filesDir/floor_plans/ so no broad storage
 * permission is ever requested and images are never uploaded or stored as Room BLOBs.
 */
class FloorPlanImageStorage(private val context: Context) {

    private val storageDir: File
        get() = File(context.filesDir, "floor_plans").apply {
            if (!exists()) mkdirs()
        }

    // Small in-memory LRU cache keyed by absolute file path to avoid repeated decoding during recompositions
    private val maxCacheKb = (Runtime.getRuntime().maxMemory() / 1024L / 12L)
        .toInt()
        .coerceIn(4 * 1024, 24 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    /**
     * Copies a picked image URI into app-private storage, validating that Android can decode it.
     * Returns the saved absolute file path, or null if copy/validation failed.
     */
    suspend fun importFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val tempFile = File(storageDir, "fp_${UUID.randomUUID()}.tmp")
        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            } ?: return@withContext null

            if (tempFile.length() == 0L) {
                tempFile.delete()
                return@withContext null
            }

            // Validate image bounds before committing
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                tempFile.delete()
                return@withContext null
            }

            val finalFile = File(storageDir, "fp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.img")
            if (tempFile.renameTo(finalFile)) {
                finalFile.absolutePath
            } else {
                tempFile.copyTo(finalFile, overwrite = true)
                tempFile.delete()
                finalFile.absolutePath
            }
        } catch (_: Exception) {
            runCatching { tempFile.delete() }
            null
        }
    }

    /**
     * Safely decodes a downsampled bitmap (max dimension [maxDimensionPx]) from app-private storage.
     * Returns null if missing, deleted, or unreadable so UI cleanly falls back to blueprint grid.
     */
    suspend fun loadDownsampled(path: String?, maxDimensionPx: Int = 1600): Bitmap? =
        withContext(Dispatchers.IO) {
            if (path.isNullOrBlank()) return@withContext null
            bitmapCache.get(path)?.takeIf { !it.isRecycled }?.let { return@withContext it }

            val file = File(path)
            if (!file.exists() || !file.isFile || file.length() == 0L) {
                bitmapCache.remove(path)
                return@withContext null
            }

            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

                val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(path, decodeOptions)?.also { bmp ->
                    bitmapCache.put(path, bmp)
                }
            }.getOrNull()
        }

    /**
     * Removes a floor-plan image from app-private storage and evicts it from memory cache.
     */
    suspend fun deleteImage(path: String?) = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext
        bitmapCache.remove(path)
        runCatching {
            val file = File(path)
            // Guard against deleting files outside our private floor_plans directory
            if (file.canonicalPath.startsWith(storageDir.canonicalPath) && file.exists()) {
                file.delete()
            }
        }
    }

    fun evictAll() {
        bitmapCache.evictAll()
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w > maxDim || h > maxDim) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }
}

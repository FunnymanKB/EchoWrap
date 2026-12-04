package com.echowrap.app.util

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Caches downscaled album artwork once per track/album key and provides fast
 * pixel signatures to reject stale bitmaps carried over during track switches.
 */
object ArtCache {
    private const val MAX_DIMENSION_PX = 512
    private const val CACHE_DIR_NAME = "art_cache_v2"
    private val GENERIC_ALBUMS = setOf("", "unknown", "unknown album", "single")

    fun migrateLegacyCacheIfNeeded(context: Context): Boolean {
        val legacyDir = File(context.filesDir, "art_cache")
        if (legacyDir.exists()) {
            legacyDir.deleteRecursively()
            return true
        }
        return false
    }

    fun computeSignature(bitmap: Bitmap?): Long? {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return null
        }
        val sample = Bitmap.createScaledBitmap(bitmap, 16, 16, false)
        return try {
            val pixels = IntArray(256)
            sample.getPixels(pixels, 0, 16, 0, 0, 16, 16)
            var hash = -3750763034362895579L // FNV-1a 64-bit offset
            for (px in pixels) {
                hash = hash xor px.toLong()
                hash *= 1099511628211L
            }
            hash
        } finally {
            if (sample !== bitmap) {
                sample.recycle()
            }
        }
    }

    fun saveArt(
        context: Context,
        artist: String,
        album: String,
        title: String,
        bitmap: Bitmap?,
        overwrite: Boolean = false
    ): String? {
        if (bitmap == null || bitmap.isRecycled) return null
        val normAlbum = album.trim().lowercase()
        val keySource = if (normAlbum !in GENERIC_ALBUMS) {
            "${artist.trim().lowercase()}|$normAlbum"
        } else {
            "${artist.trim().lowercase()}|title|${title.trim().lowercase()}"
        }
        val hash = sha256Short(keySource)
        val dir = File(context.filesDir, CACHE_DIR_NAME).apply { if (!exists()) mkdirs() }
        val target = File(dir, "$hash.webp")
        if (!target.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
            return null
        }
        if (!overwrite && target.exists() && target.length() > 0L) {
            return target.absolutePath
        }

        val scaled = scaleDownIfNeeded(bitmap, MAX_DIMENSION_PX)
        return try {
            FileOutputStream(target).use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                scaled.compress(format, 82, out)
            }
            target.absolutePath
        } catch (_: Exception) {
            target.delete()
            null
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= maxDim || maxSide <= 0) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).roundToInt().coerceAtLeast(1)
        val h = (src.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }
}

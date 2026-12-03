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
 * Caches downscaled album artwork once per (artist + album/title) key so SQLite stays tiny
 * and repeated plays never re-encode or duplicate image bytes.
 */
object ArtCache {
    private const val MAX_DIMENSION_PX = 512

    fun saveArtIfAbsent(
        context: Context,
        artist: String,
        album: String,
        title: String,
        bitmap: Bitmap?
    ): String? {
        if (bitmap == null || bitmap.isRecycled) return null
        val keySource = if (album.isNotBlank()) "$artist|$album" else "$artist|$title"
        val hash = sha256Short(keySource.lowercase().trim())
        val dir = File(context.filesDir, "art_cache").apply { if (!exists()) mkdirs() }
        val target = File(dir, "$hash.webp")
        if (target.exists() && target.length() > 0L) {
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

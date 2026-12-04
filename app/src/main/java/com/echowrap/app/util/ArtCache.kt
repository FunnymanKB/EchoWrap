package com.echowrap.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Caches downscaled album artwork and user-picked offline artist photos,
 * using SHA-256 hex filenames and canonical directory boundary checks.
 */
object ArtCache {
    private const val MAX_DIMENSION_PX = 512
    private const val CACHE_DIR_NAME = "art_cache_v2"
    private const val ARTIST_PHOTO_DIR_NAME = "artist_photos"
    private const val MAX_UPLOAD_BYTES = 15 * 1024 * 1024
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
            var hash = -3750763034362895579L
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
        return writeWebpToSubdir(context, CACHE_DIR_NAME, "$hash.webp", bitmap, overwrite)
    }

    fun saveArtistPhotoFromUri(
        context: Context,
        canonicalArtistKey: String,
        imageUri: Uri
    ): String? {
        val bytes = context.contentResolver.openInputStream(imageUri)?.use { input ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                if (total > MAX_UPLOAD_BYTES) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: return null

        val decoded = decodeSampledBitmap(bytes, MAX_DIMENSION_PX) ?: return null
        return try {
            val hash = sha256Short("artist|${canonicalArtistKey.trim().lowercase()}")
            writeWebpToSubdir(context, ARTIST_PHOTO_DIR_NAME, "$hash.webp", decoded, overwrite = true)
        } finally {
            decoded.recycle()
        }
    }

    fun decodeSampledBitmap(bytes: ByteArray, targetSizePx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > targetSizePx * 2 ||
            bounds.outHeight / sampleSize > targetSizePx * 2
        ) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun writeWebpToSubdir(
        context: Context,
        dirName: String,
        fileName: String,
        bitmap: Bitmap,
        overwrite: Boolean
    ): String? {
        val dir = File(context.filesDir, dirName).apply { if (!exists()) mkdirs() }
        val target = File(dir, fileName)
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
                scaled.compress(format, 84, out)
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

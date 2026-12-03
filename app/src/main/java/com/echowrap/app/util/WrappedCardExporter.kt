package com.echowrap.app.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import com.echowrap.app.wrapped.WrappedReport
import java.io.File
import java.io.FileOutputStream

/**
 * Renders a crisp 1080x1920 shareable Wrapped poster offline via Android Canvas
 * and saves it directly into Pictures/EchoWrap.
 */
object WrappedCardExporter {
    private const val WIDTH = 1080
    private const val HEIGHT = 1920

    fun saveWrappedPoster(context: Context, report: WrappedReport): Result<String> = runCatching {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            drawPoster(Canvas(bitmap), report)
            val fileName = "EchoWrap_${System.currentTimeMillis()}.png"
            savePngToGallery(context, bitmap, fileName)
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawPoster(canvas: Canvas, report: WrappedReport) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(
                    Color.parseColor("#0A2E1A"),
                    Color.parseColor("#0C0E18"),
                    Color.parseColor("#241242")
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(110, 18, 22, 34)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(140, 29, 185, 84)
        }
        val cardRect = RectF(64f, 120f, WIDTH - 64f, HEIGHT - 120f)
        canvas.drawRoundRect(cardRect, 48f, 48f, cardPaint)
        canvas.drawRoundRect(cardRect, 48f, 48f, borderPaint)

        val greenPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1DB954")
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val whiteBigPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 104f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 36f
        }
        val sectionLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22D3EE")
            textSize = 30f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        val left = 120f
        val maxTextWidth = WIDTH - 240f
        var y = 220f

        canvas.drawText("ECHOWRAP  •  ${report.periodLabel.uppercase()}", left, y, greenPaint)
        y += 130f

        canvas.drawText("${FormatUtils.formatMinutes(report.summary.totalListenedMs)} min", left, y, whiteBigPaint)
        y += 56f
        canvas.drawText(
            "${report.summary.countedPlays} songs  •  ${report.summary.uniqueArtists} artists",
            left,
            y,
            subPaint
        )
        y += 110f

        canvas.drawText("TOP SONGS", left, y, sectionLabelPaint)
        y += 56f
        report.topTracks.take(5).forEachIndexed { idx, track ->
            val line = ellipsize("${idx + 1}. ${track.title} — ${track.artist}", itemPaint, maxTextWidth)
            canvas.drawText(line, left, y, itemPaint)
            y += 58f
        }

        y += 54f
        sectionLabelPaint.color = Color.parseColor("#FBBF24")
        canvas.drawText("TOP ARTISTS", left, y, sectionLabelPaint)
        y += 56f
        report.topArtists.take(5).forEachIndexed { idx, artist ->
            val line = ellipsize(
                "${idx + 1}. ${artist.artist} (${FormatUtils.formatDurationHuman(artist.totalListenedMs)})",
                itemPaint,
                maxTextWidth
            )
            canvas.drawText(line, left, y, itemPaint)
            y += 58f
        }

        y = HEIGHT - 280f
        canvas.drawText("PERSONA: ${report.persona.title.uppercase()}", left, y, greenPaint)
        y += 54f
        canvas.drawText(
            "Peak: ${FormatUtils.formatHourLabel(report.peakHour)} • ${report.longestStreakDays}d streak • 100% Offline",
            left,
            y,
            subPaint
        )
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String =
        TextUtils.ellipsize(text, paint, maxWidth, TextUtils.TruncateAt.END).toString()

    private fun savePngToGallery(context: Context, bitmap: Bitmap, fileName: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/EchoWrap")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: error("Could not write image")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        } else {
            @Suppress("DEPRECATION")
            val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val dir = File(baseDir, "EchoWrap").apply { mkdirs() }
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            return outFile.absolutePath
        }
    }
}

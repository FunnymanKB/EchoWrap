package com.echowrap.app.util

import android.content.Context
import android.content.pm.PackageManager
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    fun formatDurationHuman(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val remMinutes = totalMinutes % 60L
        return when {
            hours > 0L -> "${hours}h ${remMinutes}m"
            totalMinutes > 0L -> "${totalMinutes}m"
            else -> "${totalSeconds}s"
        }
    }

    fun formatMinutes(ms: Long): String {
        val mins = (ms / 60_000L).coerceAtLeast(0L)
        return NumberFormat.getIntegerInstance().format(mins)
    }

    fun formatTrackClock(ms: Long): String {
        if (ms <= 0L) return "--:--"
        val totalSec = ms / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return "%d:%02d".format(mins, secs)
    }

    fun formatHourLabel(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when {
            h == 0 -> "12 AM"
            h < 12 -> "$h AM"
            h == 12 -> "12 PM"
            else -> "${h - 12} PM"
        }
    }

    fun formatTimeAgo(epochMs: Long): String {
        val diff = (System.currentTimeMillis() - epochMs).coerceAtLeast(0L)
        val mins = diff / 60_000L
        val hours = mins / 60L
        val days = hours / 24L
        return when {
            mins < 1L -> "Just now"
            mins < 60L -> "${mins}m ago"
            hours < 24L -> "${hours}h ago"
            days < 7L -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(epochMs))
        }
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }
}

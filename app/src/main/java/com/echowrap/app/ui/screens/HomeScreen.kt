package com.echowrap.app.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.RecentPlayRow
import com.echowrap.app.data.repo.NowPlayingSnapshot
import com.echowrap.app.ui.SystemStatus
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun HomeScreen(
    listenerName: String,
    nowPlaying: NowPlayingSnapshot?,
    recentPlays: List<RecentPlayRow>,
    todaySummary: RangeSummaryRow,
    systemStatus: SystemStatus,
    trackingEnabled: Boolean,
    keepAliveEnabled: Boolean,
    onReconnectMonitor: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWrappedStory: () -> Unit
) {
    val context = LocalContext.current
    val countedRecentPlays = remember(recentPlays) {
        recentPlays.filter { it.status != PlayStatus.SKIPPED }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(EchoColors.BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (listenerName.isNotBlank()) "Hey, $listenerName" else "EchoWrap",
                        style = MaterialTheme.typography.headlineMedium,
                        color = EchoColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    MonitorHealthPill(
                        trackingEnabled = trackingEnabled,
                        systemStatus = systemStatus,
                        keepAliveEnabled = keepAliveEnabled,
                        onReconnect = onReconnectMonitor
                    )
                }

                Spacer(Modifier.width(10.dp))

                Button(
                    onClick = onOpenWrappedStory,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EchoColors.AccentGreen,
                        contentColor = EchoColors.OnAccent
                    )
                ) {
                    Text("My Wrapped", fontWeight = FontWeight.Bold)
                }
            }
        }

        if (!systemStatus.notificationAccessGranted ||
            !systemStatus.ignoringBatteryOptimizations ||
            (systemStatus.notificationAccessGranted && !systemStatus.listenerConnected)
        ) {
            item {
                SetupChecklistCard(
                    systemStatus = systemStatus,
                    onReconnectMonitor = onReconnectMonitor,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onRequestBatteryOptimization = onRequestBatteryOptimization,
                    onOpenAppSettings = onOpenAppSettings
                )
            }
        }

        if (nowPlaying != null) {
            item {
                val playerLabel = remember(nowPlaying.sourcePackage) {
                    FormatUtils.resolveAppLabel(context, nowPlaying.sourcePackage)
                }
                NowMonitoringCard(nowPlaying = nowPlaying, playerLabel = playerLabel)
            }
        }

        item {
            TodaySummaryCard(todaySummary)
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recorded Listening Log",
                    style = MaterialTheme.typography.titleMedium,
                    color = EchoColors.TextPrimary
                )
                Text(
                    text = "Threshold-gated",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.TextSecondary
                )
            }
        }

        if (countedRecentPlays.isEmpty()) {
            item {
                EmptyListeningState(
                    hasPermission = systemStatus.notificationAccessGranted,
                    isConnected = systemStatus.listenerConnected
                )
            }
        } else {
            items(countedRecentPlays, key = { it.eventId }) { row ->
                val playerLabel = remember(row.sourcePackage) {
                    FormatUtils.resolveAppLabel(context, row.sourcePackage)
                }
                RecentPlayItem(row = row, playerLabel = playerLabel)
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun MonitorHealthPill(
    trackingEnabled: Boolean,
    systemStatus: SystemStatus,
    keepAliveEnabled: Boolean,
    onReconnect: () -> Unit
) {
    val (dotColor, text, clickable) = when {
        !trackingEnabled -> Triple(EchoColors.TextSecondary, "Monitor paused", false)
        !systemStatus.notificationAccessGranted -> Triple(EchoColors.AccentAmber, "Notification access needed", false)
        !systemStatus.listenerConnected -> Triple(EchoColors.AccentCoral, "Disconnected • Tap to reconnect", true)
        keepAliveEnabled -> Triple(EchoColors.AccentMint, "24/7 Keep-Alive Monitor Connected", false)
        else -> Triple(EchoColors.AccentMint, "Monitor Connected • Zero-polling", false)
    }

    Row(
        modifier = Modifier
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (clickable) {
                    Modifier
                        .background(EchoColors.AccentCoral.copy(alpha = 0.14f))
                        .clickable(onClick = onReconnect)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = dotColor
        )
    }
}

@Composable
private fun SetupChecklistCard(
    systemStatus: SystemStatus,
    onReconnectMonitor: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    var showHuaweiTip by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .border(1.dp, EchoColors.AccentAmber.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = EchoColors.AccentAmber
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "24/7 Monitor Setup",
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary
            )
        }

        if (systemStatus.notificationAccessGranted && !systemStatus.listenerConnected) {
            Text(
                text = "Huawei EMUI unbound the background listener. Tap Reconnect or toggle Notification Access off & on.",
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onReconnectMonitor,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EchoColors.AccentGreen)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reconnect Now", color = EchoColors.OnAccent, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onOpenNotificationSettings, shape = RoundedCornerShape(12.dp)) {
                    Text("Access Settings")
                }
            }
        }

        if (!systemStatus.notificationAccessGranted) {
            Text(
                text = "1. Grant Notification Access so EchoWrap detects songs from your music player (zero polling).",
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary
            )
            Button(
                onClick = onOpenNotificationSettings,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EchoColors.AccentGreen)
            ) {
                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Enable Notification Access", color = EchoColors.OnAccent, fontWeight = FontWeight.Bold)
            }
        }

        if (!systemStatus.ignoringBatteryOptimizations) {
            Text(
                text = "2. Allow unrestricted battery so Huawei doesn't kill monitoring overnight.",
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onRequestBatteryOptimization,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow Background")
                }
                TextButton(onClick = { showHuaweiTip = !showHuaweiTip }) {
                    Text(if (showHuaweiTip) "Hide Huawei Steps" else "Huawei Tip")
                }
            }
        }

        AnimatedVisibility(visible = showHuaweiTip) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(EchoColors.SurfaceElevated)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Huawei EMUI / HarmonyOS Survival Steps",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentCyan
                )
                Text(
                    text = "Open Settings -> Apps -> App launch -> EchoWrap -> turn OFF 'Manage automatically' and enable Auto-launch, Secondary launch, and Run in background. Keep the silent Keep-Alive monitor ON in EchoWrap Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary
                )
                TextButton(onClick = onOpenAppSettings) {
                    Text("Open App Info")
                }
            }
        }
    }
}

@Composable
private fun NowMonitoringCard(nowPlaying: NowPlayingSnapshot, playerLabel: String) {
    val anchorElapsed = remember(nowPlaying) { SystemClock.elapsedRealtime() }
    var liveAccumulated by remember(nowPlaying) { mutableLongStateOf(nowPlaying.accumulatedMs) }

    LaunchedEffect(nowPlaying) {
        if (!nowPlaying.isPlaying) {
            liveAccumulated = nowPlaying.accumulatedMs
            return@LaunchedEffect
        }
        while (nowPlaying.isPlaying) {
            val delta = (SystemClock.elapsedRealtime() - anchorElapsed).coerceAtLeast(0L)
            val raw = nowPlaying.accumulatedMs + delta
            liveAccumulated = if (nowPlaying.durationMs > 0L) raw.coerceAtMost(nowPlaying.durationMs) else raw
            delay(450L)
        }
    }

    val thresholdMs = nowPlaying.thresholdMs.coerceAtLeast(1L)
    val isRecordedNow = nowPlaying.isRecorded || liveAccumulated >= thresholdMs
    val isFullNow = nowPlaying.isFullListen ||
        (isRecordedNow && nowPlaying.durationMs > 0L && (liveAccumulated * 100L / nowPlaying.durationMs) >= 85L)
    val progressFrac = if (isRecordedNow && nowPlaying.durationMs > 0L) {
        (liveAccumulated.toFloat() / nowPlaying.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        (liveAccumulated.toFloat() / thresholdMs.toFloat()).coerceIn(0f, 1f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        EchoColors.AccentGreen.copy(alpha = 0.22f),
                        EchoColors.SurfaceCard
                    )
                )
            )
            .border(1.dp, EchoColors.AccentGreen.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AlbumArtThumb(artPath = nowPlaying.artPath, sizeDp = 56)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (nowPlaying.isPlaying) {
                        AnimatedEqualizerBars()
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircle,
                            contentDescription = null,
                            tint = EchoColors.TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (nowPlaying.isPlaying) "NOW MONITORING • $playerLabel" else "PAUSED • $playerLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (nowPlaying.isPlaying) EchoColors.AccentMint else EchoColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = nowPlaying.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = EchoColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = nowPlaying.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Threshold progress bar + pause-safe status pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(EchoColors.TextPrimary.copy(alpha = 0.1f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFrac)
                    .fillMaxHeight()
                    .background(if (isRecordedNow) EchoColors.AccentGreen else EchoColors.AccentCyan)
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (isRecordedNow) Icons.Rounded.CheckCircle else Icons.Rounded.Timer,
                contentDescription = null,
                tint = if (isRecordedNow) EchoColors.AccentMint else EchoColors.AccentCyan,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    isFullNow -> "Full Listen ✓ (${FormatUtils.formatTrackClock(liveAccumulated)})"
                    isRecordedNow -> "Added to record ✓ • Pause-safe (${FormatUtils.formatTrackClock(liveAccumulated)})"
                    else -> "Counting ${FormatUtils.formatTrackClock(liveAccumulated)} / ${FormatUtils.formatTrackClock(thresholdMs)} to record"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (isRecordedNow) EchoColors.AccentMint else EchoColors.AccentCyan
            )
        }
    }
}

@Composable
private fun AnimatedEqualizerBars() {
    val transition = rememberInfiniteTransition(label = "eq")
    val b1 by transition.animateFloat(
        initialValue = 0.3f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.9f, targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse), label = "b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.45f, targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "b3"
    )

    Row(
        modifier = Modifier.height(13.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(b1, b2, b3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(2.dp))
                    .background(EchoColors.AccentGreen)
            )
        }
    }
}

@Composable
private fun TodaySummaryCard(summary: RangeSummaryRow) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .border(1.dp, EchoColors.BorderSubtle, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Today's Offline Pulse",
            style = MaterialTheme.typography.titleMedium,
            color = EchoColors.TextPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MiniStat("Time", FormatUtils.formatDurationHuman(summary.totalListenedMs), EchoColors.AccentGreen)
            MiniStat("Recorded", "${summary.countedPlays}", EchoColors.TextPrimary)
            MiniStat("Full", "${summary.fullPlays}", EchoColors.AccentViolet)
            MiniStat("Artists", "${summary.uniqueArtists}", EchoColors.AccentCyan)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, valueColor: Color) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = valueColor
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.TextSecondary
        )
    }
}

@Composable
private fun RecentPlayItem(row: RecentPlayRow, playerLabel: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(EchoColors.SurfaceCard)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArtThumb(artPath = row.artPath, sizeDp = 48)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(row.artist)
                    if (row.album.isNotBlank()) {
                        append(" • ")
                        append(row.album)
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${FormatUtils.formatTrackClock(row.listenedMs)} listened • $playerLabel • ${FormatUtils.formatTimeAgo(row.startedAtMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusBadge(row.status)
    }
}

@Composable
private fun StatusBadge(status: PlayStatus) {
    val (label, color) = when (status) {
        PlayStatus.FULL -> "FULL" to EchoColors.AccentGreen
        PlayStatus.COUNTED -> "PLAY" to EchoColors.AccentCyan
        PlayStatus.SKIPPED -> "SKIP" to EchoColors.AccentCoral
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun AlbumArtThumb(artPath: String?, sizeDp: Int) {
    val shape = RoundedCornerShape(12.dp)
    if (artPath != null && File(artPath).exists()) {
        AsyncImage(
            model = File(artPath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape)
                .background(EchoColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = EchoColors.TextSecondary,
                modifier = Modifier.size((sizeDp * 0.48f).dp)
            )
        }
    }
}

@Composable
private fun EmptyListeningState(hasPermission: Boolean, isConnected: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(EchoColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = EchoColors.AccentGreen
            )
        }
        Text(
            text = "Waiting for your first song",
            style = MaterialTheme.typography.titleMedium,
            color = EchoColors.TextPrimary
        )
        Text(
            text = when {
                !hasPermission -> "Enable Notification Access above, then play music in your favorite offline player."
                !isConnected -> "Tap 'Reconnect Now' above so EchoWrap can detect your music player."
                else -> "Play any song in Huawei Music, Poweramp, Musicolet, or VLC — once it crosses the minimum length, it will appear here automatically."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = EchoColors.TextSecondary
        )
    }
}

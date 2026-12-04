package com.echowrap.app.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import java.io.File

@Composable
fun HomeScreen(
    nowPlaying: NowPlayingSnapshot?,
    recentPlays: List<RecentPlayRow>,
    todaySummary: RangeSummaryRow,
    systemStatus: SystemStatus,
    trackingEnabled: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWrappedStory: () -> Unit
) {
    val context = LocalContext.current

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
                Column {
                    Text(
                        text = "EchoWrap",
                        style = MaterialTheme.typography.headlineMedium,
                        color = EchoColors.TextPrimary
                    )
                    Text(
                        text = if (trackingEnabled && systemStatus.notificationAccessGranted) {
                            "Offline tracker active • Zero-polling"
                        } else if (!systemStatus.notificationAccessGranted) {
                            "Permission needed to detect music"
                        } else {
                            "Tracking paused"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (trackingEnabled && systemStatus.notificationAccessGranted) {
                            EchoColors.AccentMint
                        } else {
                            EchoColors.AccentAmber
                        }
                    )
                }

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

        if (!systemStatus.notificationAccessGranted || !systemStatus.ignoringBatteryOptimizations) {
            item {
                SetupChecklistCard(
                    systemStatus = systemStatus,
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
                NowPlayingCard(nowPlaying = nowPlaying, playerLabel = playerLabel)
            }
        }

        item {
            TodaySummaryCard(todaySummary)
        }

        item {
            Text(
                text = "Recent Listening Log",
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (recentPlays.isEmpty()) {
            item {
                EmptyListeningState(hasPermission = systemStatus.notificationAccessGranted)
            }
        } else {
            items(recentPlays, key = { it.eventId }) { row ->
                val playerLabel = remember(row.sourcePackage) {
                    FormatUtils.resolveAppLabel(context, row.sourcePackage)
                }
                RecentPlayItem(row = row, playerLabel = playerLabel)
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SetupChecklistCard(
    systemStatus: SystemStatus,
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
                text = "Quick Offline Setup",
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary
            )
        }

        if (!systemStatus.notificationAccessGranted) {
            Text(
                text = "1. Grant Notification Access so EchoWrap detects songs from your music player (uses zero polling).",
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
                Text("Enable Notification Access", color = Color(0xFF041209), fontWeight = FontWeight.Bold)
            }
        }

        if (!systemStatus.ignoringBatteryOptimizations) {
            Text(
                text = "2. Allow unrestricted background binding so Huawei EMUI doesn't kill the listener when the screen locks.",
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
                    text = "Huawei EMUI / HarmonyOS Tip",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentCyan
                )
                Text(
                    text = "Open Settings -> Apps -> App launch -> EchoWrap -> turn OFF 'Manage automatically' and enable Auto-launch, Secondary launch, and Run in background. Because EchoWrap is event-driven, it stays asleep unless a song changes.",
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
private fun NowPlayingCard(nowPlaying: NowPlayingSnapshot, playerLabel: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        EchoColors.AccentGreen.copy(alpha = 0.22f),
                        EchoColors.SurfaceCard
                    )
                )
            )
            .border(1.dp, EchoColors.AccentGreen.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArtThumb(artPath = nowPlaying.artPath, sizeDp = 56)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (nowPlaying.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PauseCircle,
                    contentDescription = null,
                    tint = EchoColors.AccentGreen,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (nowPlaying.isPlaying) "NOW TRACKING • $playerLabel" else "PAUSED • $playerLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentMint,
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
            MiniStat("Plays", "${summary.countedPlays}", EchoColors.TextPrimary)
            MiniStat("Full", "${summary.fullPlays}", EchoColors.AccentViolet)
            MiniStat("Skipped", "${summary.skippedPlays}", EchoColors.AccentCoral)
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
private fun EmptyListeningState(hasPermission: Boolean) {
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
            text = "No plays logged yet",
            style = MaterialTheme.typography.titleMedium,
            color = EchoColors.TextPrimary
        )
        Text(
            text = if (hasPermission) {
                "Play any song in Huawei Music, Poweramp, Musicolet, or VLC — it will appear here automatically once you listen or switch tracks."
            } else {
                "Enable Notification Access above, then play a song in your favorite offline music player."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = EchoColors.TextSecondary
        )
    }
}

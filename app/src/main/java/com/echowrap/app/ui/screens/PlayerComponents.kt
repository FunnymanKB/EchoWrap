package com.echowrap.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.echowrap.app.player.BuiltInPlayerState
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import kotlinx.coroutines.delay

@Composable
fun MiniPlayerBar(
    playerState: BuiltInPlayerState,
    readPositionMs: () -> Long,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenNowPlaying: () -> Unit
) {
    var positionMs by remember(playerState.songId) { mutableLongStateOf(readPositionMs()) }

    LaunchedEffect(playerState.songId, playerState.isPlaying) {
        positionMs = readPositionMs()
        while (playerState.isPlaying) {
            delay(500L)
            positionMs = readPositionMs()
        }
    }

    val duration = playerState.durationMs.coerceAtLeast(1L)
    val progressFraction = (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(EchoColors.SurfaceElevated)
            .border(1.dp, EchoColors.BorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenNowPlaying)
    ) {
        // Live thin timeline bar across top edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Color.White.copy(alpha = 0.1f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction)
                    .fillMaxHeight()
                    .background(if (playerState.isRecorded) EchoColors.AccentGreen else EchoColors.AccentCyan)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LocalArtImage(uri = playerState.albumArtUri, sizeDp = 42, cornerRadiusDp = 10)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playerState.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = EchoColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(playerState.artist)
                        append(" • ")
                        append(if (playerState.isRecorded) "Recorded ✓" else "Tracking...")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (playerState.isRecorded) EchoColors.AccentMint else EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(
                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play or Pause",
                    tint = EchoColors.TextPrimary
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next song",
                    tint = EchoColors.TextPrimary
                )
            }
        }
    }
}

@Composable
fun NowPlayingSheet(
    playerState: BuiltInPlayerState,
    readPositionMs: () -> Long,
    onDismiss: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    var positionMs by remember(playerState.songId) { mutableLongStateOf(readPositionMs()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(playerState.songId, playerState.isPlaying) {
        positionMs = readPositionMs()
        while (playerState.isPlaying) {
            delay(400L)
            if (!isScrubbing) {
                positionMs = readPositionMs()
            }
        }
    }

    val duration = playerState.durationMs.coerceAtLeast(1L)
    val displayPos = if (isScrubbing) scrubPositionMs else positionMs
    val anchorElapsed = remember(playerState) { SystemClock.elapsedRealtime() }
    var liveAccumulated by remember(playerState) { mutableLongStateOf(playerState.accumulatedListenedMs) }

    LaunchedEffect(playerState.songId, playerState.isPlaying, playerState.accumulatedListenedMs) {
        if (!playerState.isPlaying) {
            liveAccumulated = playerState.accumulatedListenedMs
            return@LaunchedEffect
        }
        while (playerState.isPlaying) {
            val delta = (SystemClock.elapsedRealtime() - anchorElapsed).coerceAtLeast(0L)
            val raw = playerState.accumulatedListenedMs + delta
            liveAccumulated = if (playerState.durationMs > 0L) raw.coerceAtMost(playerState.durationMs) else raw
            delay(400L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF12271D), EchoColors.BgDark)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Close player",
                    tint = EchoColors.TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text(
                text = "PLAYING OFFLINE",
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.AccentMint,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.size(48.dp))
        }

        Spacer(Modifier.weight(1f))

        LocalArtImage(uri = playerState.albumArtUri, sizeDp = 264, cornerRadiusDp = 24)

        Spacer(Modifier.height(28.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = playerState.title,
                style = MaterialTheme.typography.headlineMedium,
                color = EchoColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append(playerState.artist)
                    if (playerState.album.isNotBlank()) {
                        append(" • ")
                        append(playerState.album)
                    }
                },
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(18.dp))

        // Timeline Slider
        Slider(
            value = displayPos.toFloat().coerceIn(0f, duration.toFloat()),
            onValueChange = { newVal ->
                isScrubbing = true
                scrubPositionMs = newVal.toLong()
            },
            onValueChangeFinished = {
                onSeekTo(scrubPositionMs)
                positionMs = scrubPositionMs
                isScrubbing = false
            },
            valueRange = 0f..duration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = EchoColors.AccentGreen,
                activeTrackColor = EchoColors.AccentGreen,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = FormatUtils.formatTrackClock(displayPos),
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary
            )
            Text(
                text = FormatUtils.formatTrackClock(playerState.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary
            )
        }

        Spacer(Modifier.height(12.dp))

        // Live threshold tracking status pill
        TrackingStatusPill(playerState = playerState, liveAccumulatedMs = liveAccumulated)

        Spacer(Modifier.height(22.dp))

        // Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (playerState.shuffleEnabled) EchoColors.AccentGreen else EchoColors.TextSecondary
                )
            }

            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = EchoColors.TextPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(70.dp)
                    .clip(CircleShape)
                    .background(EchoColors.AccentGreen)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play or Pause",
                    tint = Color(0xFF041209),
                    modifier = Modifier.size(38.dp)
                )
            }

            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = EchoColors.TextPrimary,
                    modifier = Modifier.size(36.dp)
                )
            }

            IconButton(onClick = onCycleRepeat) {
                val (icon, tint) = when (playerState.repeatMode) {
                    Player.REPEAT_MODE_ONE -> Icons.Rounded.RepeatOne to EchoColors.AccentGreen
                    Player.REPEAT_MODE_ALL -> Icons.Rounded.Repeat to EchoColors.AccentGreen
                    else -> Icons.Rounded.Repeat to EchoColors.TextSecondary
                }
                Icon(imageVector = icon, contentDescription = "Repeat", tint = tint)
            }
        }

        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun TrackingStatusPill(playerState: BuiltInPlayerState, liveAccumulatedMs: Long) {
    val effectiveMs = liveAccumulatedMs.coerceAtLeast(playerState.accumulatedListenedMs)
    val isRecordedNow = playerState.isRecorded || effectiveMs >= playerState.thresholdMs
    val isFullNow = playerState.isFullListen ||
        (isRecordedNow && playerState.durationMs > 0L && (effectiveMs * 100L / playerState.durationMs) >= 85L)
    val (bg, accent, text) = when {
        isFullNow -> Triple(
            EchoColors.AccentGreen.copy(alpha = 0.18f),
            EchoColors.AccentMint,
            "Full Listen ✓ • Recorded (${FormatUtils.formatTrackClock(effectiveMs)})"
        )
        isRecordedNow -> Triple(
            EchoColors.AccentGreen.copy(alpha = 0.14f),
            EchoColors.AccentGreen,
            "Added to Record ✓ • Pause-safe (${FormatUtils.formatTrackClock(effectiveMs)})"
        )
        else -> Triple(
            EchoColors.SurfaceElevated,
            EchoColors.AccentCyan,
            "Counting ${FormatUtils.formatTrackClock(effectiveMs)} / ${FormatUtils.formatTrackClock(playerState.thresholdMs)} to record"
        )
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (playerState.isRecorded) Icons.Rounded.CheckCircle else Icons.Rounded.Timer,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            fontWeight = FontWeight.SemiBold
        )
    }
}

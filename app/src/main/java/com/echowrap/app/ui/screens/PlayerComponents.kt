package com.echowrap.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.echowrap.app.player.BuiltInPlayerState
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(EchoColors.TextPrimary.copy(alpha = 0.08f))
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
    onStop: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Prevent underlying search bar from keeping focus or receiving touch bleed-through
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
    }

    var positionMs by remember(playerState.songId) { mutableLongStateOf(readPositionMs()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    val defaultBackdrop = EchoColors.AccentGreen.copy(alpha = 0.28f)
    var extractedColor by remember(playerState.songId) { mutableStateOf(defaultBackdrop) }

    LaunchedEffect(playerState.albumArtUri) {
        val uri = playerState.albumArtUri
        if (uri != null) {
            val sampled = extractBackdropTint(context, uri)
            if (sampled != null) {
                extractedColor = sampled
            }
        }
    }

    val animatedBackdrop by animateColorAsState(
        targetValue = extractedColor,
        animationSpec = tween(550),
        label = "playerBackdrop"
    )

    val artScale by animateFloatAsState(
        targetValue = if (playerState.isPlaying) 1.0f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "artScale"
    )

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

    // Blocking full-screen surface consumes all pointer events so nothing bleeds through
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(animatedBackdrop, EchoColors.BgDark, EchoColors.BgDark)
                )
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                IconButton(
                    onClick = {
                        onStop()
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Stop,
                        contentDescription = "Stop playback",
                        tint = EchoColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Box(
                modifier = Modifier
                    .scale(artScale)
                    .shadow(24.dp, RoundedCornerShape(26.dp), ambientColor = animatedBackdrop, spotColor = animatedBackdrop)
            ) {
                LocalArtImage(uri = playerState.albumArtUri, sizeDp = 268, cornerRadiusDp = 26)
            }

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

            Spacer(Modifier.height(16.dp))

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
                    inactiveTrackColor = EchoColors.TextPrimary.copy(alpha = 0.2f)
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

            TrackingStatusPill(playerState = playerState, liveAccumulatedMs = liveAccumulated)

            Spacer(Modifier.height(22.dp))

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
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(EchoColors.AccentGreen)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play or Pause",
                        tint = EchoColors.OnAccent,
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
            imageVector = if (isRecordedNow) Icons.Rounded.CheckCircle else Icons.Rounded.Timer,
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

private suspend fun extractBackdropTint(context: Context, uri: Uri): Color? = withContext(Dispatchers.IO) {
    runCatching {
        val rawBitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(48, 48), null) }.getOrNull()
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }
        val bmp = rawBitmap ?: return@runCatching null
        try {
            val scaled = Bitmap.createScaledBitmap(bmp, 16, 16, true)
            try {
                val pixels = IntArray(256)
                scaled.getPixels(pixels, 0, 16, 0, 0, 16, 16)
                var rSum = 0L
                var gSum = 0L
                var bSum = 0L
                var count = 0
                for (px in pixels) {
                    val r = android.graphics.Color.red(px)
                    val g = android.graphics.Color.green(px)
                    val b = android.graphics.Color.blue(px)
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    // Favor colorful non-dark/non-white pixels
                    if (maxC > 40 && minC < 220) {
                        rSum += r
                        gSum += g
                        bSum += b
                        count++
                    }
                }
                if (count == 0) return@runCatching null
                Color(
                    red = (rSum / count) / 255f,
                    green = (gSum / count) / 255f,
                    blue = (bSum / count) / 255f,
                    alpha = 0.42f
                )
            } finally {
                if (scaled !== bmp) scaled.recycle()
            }
        } finally {
            bmp.recycle()
        }
    }.getOrNull()
}

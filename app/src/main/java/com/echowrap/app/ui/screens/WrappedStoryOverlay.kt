package com.echowrap.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import com.echowrap.app.wrapped.WrappedReport
import java.io.File

private const val SLIDE_COUNT = 6
private const val SLIDE_DURATION_MS = 5500

@Composable
fun WrappedStoryOverlay(
    report: WrappedReport,
    onDismiss: () -> Unit,
    onSaveCard: () -> Unit
) {
    var currentSlide by remember { mutableIntStateOf(0) }
    var isPaused by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }

    LaunchedEffect(currentSlide, isPaused) {
        if (isPaused) {
            progress.stop()
            return@LaunchedEffect
        }
        val remaining = ((1f - progress.value) * SLIDE_DURATION_MS).toInt().coerceAtLeast(100)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = remaining, easing = LinearEasing)
        )
        if (currentSlide < SLIDE_COUNT - 1) {
            progress.snapTo(0f)
            currentSlide++
        }
    }

    val slideGradient = remember(currentSlide) {
        when (currentSlide) {
            0 -> listOf(Color(0xFF0A2E1A), Color(0xFF0B0D14))
            1 -> listOf(Color(0xFF3A0E24), Color(0xFF0B0D14))
            2 -> listOf(Color(0xFF1D1342), Color(0xFF0B0D14))
            3 -> listOf(Color(0xFF342207), Color(0xFF0B0D14))
            4 -> listOf(Color(0xFF0A2A3B), Color(0xFF0B0D14))
            else -> listOf(Color(0xFF132A24), Color(0xFF1A1030))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(slideGradient))
            .statusBarsPadding()
            .pointerInput(currentSlide) {
                detectTapGestures(
                    onPress = {
                        isPaused = true
                        tryAwaitRelease()
                        isPaused = false
                    },
                    onTap = { offset ->
                        val width = size.width.toFloat()
                        if (offset.x < width * 0.32f) {
                            if (currentSlide > 0) {
                                currentSlide--
                            }
                        } else {
                            if (currentSlide < SLIDE_COUNT - 1) {
                                currentSlide++
                            } else {
                                onDismiss()
                            }
                        }
                    }
                )
            }
    ) {
        LaunchedEffect(currentSlide) {
            progress.snapTo(0f)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            // Segmented story progress bars
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                for (i in 0 until SLIDE_COUNT) {
                    val fill = when {
                        i < currentSlide -> 1f
                        i == currentSlide -> progress.value
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fill)
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = report.periodLabel.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = currentSlide,
                    transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                    label = "storySlide"
                ) { slide ->
                    when (slide) {
                        0 -> SlideTotalMinutes(report)
                        1 -> SlideTopSong(report)
                        2 -> SlideTopFiveSongs(report)
                        3 -> SlideTopArtists(report)
                        4 -> SlidePersonaAndRhythm(report)
                        else -> SlideSummaryPoster(report, onSaveCard)
                    }
                }
            }

            Text(
                text = "Tap left/right to navigate • Hold to pause",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun SlideTotalMinutes(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Your offline soundtrack\nadded up fast.",
            style = MaterialTheme.typography.headlineMedium,
            color = EchoColors.AccentMint
        )
        Text(
            text = FormatUtils.formatMinutes(report.summary.totalListenedMs),
            fontSize = 64.sp,
            fontWeight = FontWeight.Black,
            color = Color.White
        )
        Text(
            text = "minutes spent listening without internet",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = 0.85f)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "That's ${FormatUtils.formatDurationHuman(report.summary.totalListenedMs)} across ${report.activeDaysCount} active days and ${report.summary.countedPlays} counted plays.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.78f)
        )
    }
}

@Composable
private fun SlideTopSong(report: WrappedReport) {
    val top = report.topTracks.firstOrNull()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "YOUR #1 OBSESSION",
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.AccentCoral,
            fontWeight = FontWeight.Bold
        )
        if (top != null) {
            if (top.artPath != null && File(top.artPath).exists()) {
                AsyncImage(
                    model = File(top.artPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(200.dp)
                        .clip(RoundedCornerShape(24.dp))
                )
            } else {
                AlbumArtThumb(artPath = null, sizeDp = 180)
            }
            Text(
                text = top.title,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = top.artist,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White.copy(alpha = 0.8f)
            )
            Text(
                text = "Played ${top.playCount} times • ${FormatUtils.formatDurationHuman(top.totalListenedMs)} total",
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.AccentMint
            )
        } else {
            Text("No top song recorded yet.", color = Color.White)
        }
    }
}

@Composable
private fun SlideTopFiveSongs(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Your Top Songs",
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White
        )
        report.topTracks.take(5).forEachIndexed { idx, track ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${idx + 1}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (idx == 0) EchoColors.AccentGreen else EchoColors.AccentViolet,
                    modifier = Modifier.width(34.dp)
                )
                AlbumArtThumb(artPath = track.artPath, sizeDp = 44)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${track.playCount}x",
                    style = MaterialTheme.typography.titleMedium,
                    color = EchoColors.AccentMint
                )
            }
        }
    }
}

@Composable
private fun SlideTopArtists(report: WrappedReport) {
    val topArtist = report.topArtists.firstOrNull()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "YOUR TOP ARTIST",
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.AccentAmber,
            fontWeight = FontWeight.Bold
        )
        if (topArtist != null) {
            Text(
                text = topArtist.artist,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
            Text(
                text = "${report.topArtistSharePercent}% of your listening time • ${topArtist.playCount} plays",
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.AccentAmber
            )
        }
        Spacer(Modifier.height(6.dp))
        report.topArtists.take(5).forEachIndexed { idx, artist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "#${idx + 1}  ${artist.artist}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = FormatUtils.formatDurationHuman(artist.totalListenedMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun SlidePersonaAndRhythm(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "YOUR LISTENING PERSONA",
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.AccentCyan,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = report.persona.title,
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White
        )
        Text(
            text = report.persona.subtitle,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.82f)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Peak Hour: ${FormatUtils.formatHourLabel(report.peakHour)} on ${report.peakDayOfWeek}s",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
            Text(
                text = "Longest Streak: ${report.longestStreakDays} consecutive days",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White
            )
            Text(
                text = "Loyalty: ${report.fullListenRatePercent}% full listens • ${report.skipRatePercent}% skips",
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.AccentMint
            )
        }
    }
}

@Composable
private fun SlideSummaryPoster(report: WrappedReport, onSaveCard: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF12232E), Color(0xFF1E1338))
                    )
                )
                .border(1.5.dp, EchoColors.AccentGreen.copy(alpha = 0.6f), RoundedCornerShape(26.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ECHOWRAP",
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentGreen,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = report.periodLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }

            Text(
                text = "${FormatUtils.formatMinutes(report.summary.totalListenedMs)} min",
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("TOP ARTISTS", style = MaterialTheme.typography.labelMedium, color = EchoColors.AccentCyan)
                    report.topArtists.take(3).forEachIndexed { idx, artist ->
                        Text(
                            text = "${idx + 1}. ${artist.artist}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("TOP SONGS", style = MaterialTheme.typography.labelMedium, color = EchoColors.AccentCoral)
                    report.topTracks.take(3).forEachIndexed { idx, track ->
                        Text(
                            text = "${idx + 1}. ${track.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = report.persona.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = EchoColors.AccentMint,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${report.summary.countedPlays} plays",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }

        Button(
            onClick = onSaveCard,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = EchoColors.AccentGreen,
                contentColor = Color(0xFF041209)
            )
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save PNG Card to Gallery", fontWeight = FontWeight.Bold)
        }
    }
}

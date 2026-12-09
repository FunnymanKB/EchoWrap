package com.echowrap.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.echowrap.app.util.FormatUtils
import com.echowrap.app.wrapped.WrappedReport
import java.io.File
import kotlin.math.sin
import kotlin.random.Random

private sealed interface WrappedSlide {
    data object BuckleUp : WrappedSlide
    data object FirstSong : WrappedSlide
    data object TotalMinutes : WrappedSlide
    data object ChemistryIntro : WrappedSlide
    data object SoundStatus : WrappedSlide
    data object SongsIntro : WrappedSlide
    data class SongSpotlight(val index: Int) : WrappedSlide
    data object TopSongsList : WrappedSlide
    data object TopSongsPlaylist : WrappedSlide
}

@Composable
fun WrappedStoryOverlay(
    report: WrappedReport,
    onDismiss: () -> Unit,
    onSaveCard: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val slides = remember(report) {
        buildList {
            add(WrappedSlide.BuckleUp)
            if (report.firstSong != null) add(WrappedSlide.FirstSong)
            add(WrappedSlide.TotalMinutes)
            add(WrappedSlide.ChemistryIntro)
            add(WrappedSlide.SoundStatus)
            add(WrappedSlide.SongsIntro)
            val spotlightIndices = report.topSongCards.take(3).indices.reversed()
            for (idx in spotlightIndices) {
                add(WrappedSlide.SongSpotlight(idx))
            }
            if (report.topTracks.isNotEmpty()) {
                add(WrappedSlide.TopSongsList)
                add(WrappedSlide.TopSongsPlaylist)
            }
        }
    }

    var currentIndex by remember { mutableIntStateOf(0) }
    val currentSlide = slides.getOrElse(currentIndex) { WrappedSlide.BuckleUp }
    var dragDelta by remember { mutableFloatStateOf(0f) }

    val infiniteTransition = rememberInfiniteTransition(label = "thermalWaves")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(6000), RepeatMode.Restart),
        label = "phase"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF151518))
            .pointerInput(currentIndex, slides.size) {
                detectVerticalDragGestures(
                    onDragStart = { dragDelta = 0f },
                    onVerticalDrag = { _, dragAmount -> dragDelta += dragAmount },
                    onDragEnd = {
                        if (dragDelta < -90f && currentIndex < slides.lastIndex) {
                            currentIndex++
                        } else if (dragDelta > 90f && currentIndex > 0) {
                            currentIndex--
                        }
                        dragDelta = 0f
                    }
                )
            }
    ) {
        ThermalGrainBackground(slideIndex = currentIndex, phase = wavePhase)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (currentIndex > 0) currentIndex-- else onDismiss()
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }

                Text(
                    text = report.periodLabel.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "${currentIndex + 1}/${slides.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = currentSlide,
                    transitionSpec = {
                        (slideInVertically(tween(340)) { it / 4 } + fadeIn(tween(300)))
                            .togetherWith(slideOutVertically(tween(240)) { -it / 5 } + fadeOut(tween(200)))
                    },
                    label = "wrapped2026Slide"
                ) { slide ->
                    when (slide) {
                        WrappedSlide.BuckleUp -> SlideBuckleUp(report)
                        WrappedSlide.FirstSong -> SlideFirstSong(report)
                        WrappedSlide.TotalMinutes -> SlideTotalMinutes2026(report)
                        WrappedSlide.ChemistryIntro -> SlideChemistryIntro()
                        WrappedSlide.SoundStatus -> SlideSoundStatus(report)
                        WrappedSlide.SongsIntro -> SlideSongsIntro(report)
                        is WrappedSlide.SongSpotlight -> SlideSongSpotlight(report, slide.index)
                        WrappedSlide.TopSongsList -> SlideTopSongsList2026(report)
                        WrappedSlide.TopSongsPlaylist -> SlideTopSongsPoster(report)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (currentIndex < slides.lastIndex) "Next" else "Done",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Spacer(Modifier.height(4.dp))
                    IconButton(
                        onClick = {
                            if (currentIndex < slides.lastIndex) currentIndex++ else onDismiss()
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "Next slide",
                            tint = Color.White
                        )
                    }
                }

                Button(
                    onClick = onSaveCard,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF111115)
                    )
                ) {
                    Text(
                        text = "Share this story",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(Modifier.size(46.dp))
            }
        }
    }
}

@Composable
private fun ThermalGrainBackground(slideIndex: Int, phase: Float) {
    val palettes = remember {
        listOf(
            Triple(Color(0xFF6366F1), Color(0xFF84CC16), Color(0xFF22D3EE)),
            Triple(Color(0xFFFF4D6D), Color(0xFF22D3EE), Color(0xFF4ADE80)),
            Triple(Color(0xFF38BDF8), Color(0xFFF43F5E), Color(0xFF8B5CF6)),
            Triple(Color(0xFFA78BFA), Color(0xFF65A30D), Color(0xFF2DD4BF))
        )
    }
    val (c1, c2, c3) = palettes[slideIndex % palettes.size]
    val grainOffsets = remember {
        val rng = Random(42)
        List(180) { Offset(rng.nextFloat(), rng.nextFloat()) }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val shift = sin(phase) * (w * 0.08f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = 0.42f), c1.copy(alpha = 0.25f), Color.Transparent),
                center = Offset(w * 0.5f + shift, h * 0.04f),
                radius = w * 0.72f
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3.copy(alpha = 0.3f), Color.Transparent),
                center = Offset(w * 0.3f - shift, h * 0.14f),
                radius = w * 0.48f
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = 0.4f), c2.copy(alpha = 0.25f), Color.Transparent),
                center = Offset(w * 0.55f - shift, h * 0.96f),
                radius = w * 0.76f
            )
        )
        for (pt in grainOffsets) {
            drawCircle(
                color = Color.White.copy(alpha = 0.045f),
                radius = 1.4f,
                center = Offset(pt.x * w, pt.y * h)
            )
        }
    }
}

@Composable
private fun SlideBuckleUp(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Buckle up,\n${report.listenerName}",
            fontSize = 36.sp,
            lineHeight = 42.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFFA5B4FC),
            textAlign = TextAlign.Center
        )
        Text(
            text = report.periodLabel,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.72f)
        )
    }
}

@Composable
private fun SlideFirstSong(report: WrappedReport) {
    val first = report.firstSong ?: return
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (first.artPath != null && File(first.artPath).exists()) {
            AsyncImage(
                model = File(first.artPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(256.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            AlbumArtThumb(artPath = null, sizeDp = 230)
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = "On ${first.dateLabel} at ${first.timeLabel}",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFFFCA5A5),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "The first song recorded in ${first.year}",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFFCA5A5).copy(alpha = 0.85f),
            textAlign = TextAlign.Center
        )
        Text(
            text = "${first.title}\nby ${first.artist}",
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SlideTotalMinutes2026(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Good job",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFF67E8F9),
            fontWeight = FontWeight.Bold
        )
        Text(
            text = FormatUtils.formatMinutes(report.summary.totalListenedMs),
            fontSize = 74.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFF67E8F9)
        )
        Text(
            text = "minutes listened",
            fontSize = 26.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF67E8F9)
        )
        Text(
            text = "${FormatUtils.formatDurationHuman(report.summary.totalListenedMs)} • ${report.activeDaysCount} active days",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f)
        )
    }
}

@Composable
private fun SlideChemistryIntro() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = Color(0xFFF472B6),
            modifier = Modifier.size(64.dp)
        )
        Text(
            text = "You and your music\nhad chemistry",
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFFA5B4FC),
            textAlign = TextAlign.Center
        )
        Text(
            text = "So, what's your sound status?",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFA5B4FC).copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun SlideSoundStatus(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Your listening vibe",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFA5B4FC)
        )
        Text(
            text = report.persona.title,
            fontSize = 36.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFFA5B4FC),
            textAlign = TextAlign.Center
        )
        Box(
            modifier = Modifier
                .size(124.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFFFF4D6D), Color(0xFF4ADE80), Color(0xFF6366F1))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(54.dp)
            )
        }
        Text(
            text = report.persona.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFA5B4FC).copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
}

@Composable
private fun SlideSongsIntro(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "${report.summary.uniqueTracks} songs kept you\ncompany",
            fontSize = 34.sp,
            lineHeight = 40.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center
        )
        Text(
            text = "But one rose above them all. Cue the countdown.",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFFCA5A5).copy(alpha = 0.85f),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SlideSongSpotlight(report: WrappedReport, index: Int) {
    val song = report.topSongCards.getOrNull(index) ?: return
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (song.artPath != null && File(song.artPath).exists()) {
            AsyncImage(
                model = File(song.artPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(246.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            AlbumArtThumb(artPath = null, sizeDp = 225)
        }

        Text(
            text = if (song.rank == 1) "Your top song" else "#${song.rank}",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFFCA5A5),
            fontWeight = FontWeight.Bold
        )
        Text(
            text = song.title,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = song.artist,
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFFCA5A5).copy(alpha = 0.9f),
            textAlign = TextAlign.Center
        )
        Text(
            text = song.narrative,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFFCA5A5).copy(alpha = 0.88f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
}

@Composable
private fun SlideTopSongsList2026(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Your top songs",
            style = MaterialTheme.typography.headlineMedium,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        report.topTracks.take(5).forEachIndexed { idx, track ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${idx + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFFCA5A5),
                    modifier = Modifier.width(24.dp)
                )
                AlbumArtThumb(artPath = track.artPath, sizeDp = 58)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color(0xFFFCA5A5),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFCA5A5).copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideTopSongsPoster(report: WrappedReport) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier
                .size(250.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1F2937), Color(0xFF38BDF8), Color(0xFFF43F5E))
                    )
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Your Top\nSongs",
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFFFCA5A5),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = report.periodLabel.take(4).ifBlank { "2026" },
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF141418)
                )
            }
        }

        Text(
            text = "Peak hour: ${FormatUtils.formatHourLabel(report.peakHour)} on ${report.peakDayOfWeek}s\n${report.longestStreakDays} day listening streak",
            style = MaterialTheme.typography.titleMedium,
            color = Color(0xFFFCA5A5),
            textAlign = TextAlign.Center
        )
    }
}

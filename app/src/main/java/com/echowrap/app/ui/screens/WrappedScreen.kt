package com.echowrap.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.echowrap.app.data.db.TopAlbumRow
import com.echowrap.app.data.db.TopTrackRow
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import com.echowrap.app.wrapped.ArtistHierarchyNode
import com.echowrap.app.wrapped.WrappedPeriod
import com.echowrap.app.wrapped.WrappedReport

@Composable
fun WrappedScreen(
    selectedPeriod: WrappedPeriod,
    report: WrappedReport?,
    isLoading: Boolean,
    onSelectPeriod: (WrappedPeriod) -> Unit,
    onLaunchStory: () -> Unit,
    onSavePngCard: () -> Unit,
    onPlayTopSongs: () -> Unit
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(EchoColors.BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = "Your Wrapped",
                style = MaterialTheme.typography.headlineMedium,
                color = EchoColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WrappedPeriod.entries.forEach { period ->
                    FilterChip(
                        selected = period == selectedPeriod,
                        onClick = { onSelectPeriod(period) },
                        label = { Text(period.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EchoColors.AccentGreen,
                            selectedLabelColor = EchoColors.OnAccent
                        )
                    )
                }
            }
        }

        if (isLoading && report == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = EchoColors.AccentGreen)
                }
            }
        } else if (report == null || report.isEmpty) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(EchoColors.SurfaceCard)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Not enough plays yet for ${report?.periodLabel ?: selectedPeriod.label}",
                        style = MaterialTheme.typography.titleMedium,
                        color = EchoColors.TextPrimary
                    )
                    Text(
                        text = "Play songs in the Library tab to unlock your 2026 Wrapped Story, Listening Age, Top Genres, and Artist Hierarchy.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EchoColors.TextSecondary
                    )
                }
            }
        } else {
            item {
                StoryHeroCard(
                    report = report,
                    onLaunchStory = onLaunchStory,
                    onSavePngCard = onSavePngCard
                )
            }

            item {
                SoundStatusAndPersonaCard(report)
            }

            item {
                StatsGrid(report)
            }

            if (report.clusteredArtists.isNotEmpty()) {
                item {
                    val maxMs = report.clusteredArtists.first().totalListenedMs.coerceAtLeast(1L)
                    SectionCard(title = "Artists Hierarchy (Listening Hours)") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            report.clusteredArtists.take(7).forEachIndexed { index, artist ->
                                ClusteredArtistItem(rank = index + 1, artist = artist, maxMs = maxMs)
                            }
                        }
                    }
                }
            }

            if (report.topTracks.isNotEmpty()) {
                item {
                    SectionCard(title = "Top Songs") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            report.topTracks.take(5).forEachIndexed { index, track ->
                                TopTrackItem(rank = index + 1, track = track)
                            }
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onPlayTopSongs,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play Your Top Songs Playlist")
                            }
                        }
                    }
                }
            }

            if (report.topGenres.isNotEmpty()) {
                item {
                    SectionCard(title = "Top Genres (${report.totalGenresCount} explored)") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            report.topGenres.forEachIndexed { idx, genre ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "#${idx + 1}  ${genre.name}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = EchoColors.TextPrimary
                                    )
                                    Text(
                                        text = FormatUtils.formatDurationHuman(genre.totalMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EchoColors.AccentMint
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (report.topAlbums.isNotEmpty()) {
                item {
                    SectionCard(title = "Top Albums") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            report.topAlbums.take(5).forEachIndexed { index, album ->
                                TopAlbumItem(rank = index + 1, album = album)
                            }
                        }
                    }
                }
            }

            item {
                ListeningClockCard(report)
            }

            if (report.monthlyMinutes.isNotEmpty()) {
                item {
                    MonthlyEvolutionCard(report)
                }
            }

            if (report.playerBreakdown.isNotEmpty()) {
                item {
                    SectionCard(title = "Sources Tracked") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            report.playerBreakdown.forEach { row ->
                                val label = remember(row.sourcePackage) {
                                    FormatUtils.resolveAppLabel(context, row.sourcePackage)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = EchoColors.TextPrimary
                                    )
                                    Text(
                                        text = "${row.playCount} plays • ${FormatUtils.formatDurationHuman(row.totalListenedMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EchoColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(78.dp)) }
        }
    }
}

@Composable
private fun StoryHeroCard(
    report: WrappedReport,
    onLaunchStory: () -> Unit,
    onSavePngCard: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        EchoColors.AccentGreen.copy(alpha = 0.35f),
                        EchoColors.AccentViolet.copy(alpha = 0.35f),
                        EchoColors.SurfaceCard
                    )
                )
            )
            .border(1.dp, EchoColors.AccentGreen.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "${report.listenerName.uppercase()} • ${report.periodLabel.uppercase()}",
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.AccentMint,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "${FormatUtils.formatMinutes(report.summary.totalListenedMs)} minutes offline",
            style = MaterialTheme.typography.headlineLarge,
            color = EchoColors.TextPrimary
        )
        Text(
            text = "${report.summary.countedPlays} songs played across ${report.clusteredArtists.size} clustered artists",
            style = MaterialTheme.typography.bodyMedium,
            color = EchoColors.TextSecondary
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onLaunchStory,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EchoColors.AccentGreen,
                    contentColor = EchoColors.OnAccent
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Play 2026 Story", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onSavePngCard,
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Card")
            }
        }
    }
}

@Composable
private fun SoundStatusAndPersonaCard(report: WrappedReport) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .border(1.dp, EchoColors.AccentViolet.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(EchoColors.AccentViolet.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EchoColors.AccentViolet)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "SOUND STATUS • ${report.soundStatus.title.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.AccentViolet,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = report.persona.title,
                style = MaterialTheme.typography.titleLarge,
                color = EchoColors.TextPrimary
            )
            Text(
                text = report.soundStatus.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary
            )
        }
    }
}

@Composable
private fun StatsGrid(report: WrappedReport) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("Listening Age", "${report.listeningAge}", EchoColors.AccentViolet, Modifier.weight(1f))
            StatTile("Full Listens", "${report.fullListenRatePercent}%", EchoColors.AccentGreen, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            StatTile("Best Streak", "${report.longestStreakDays} days", EchoColors.AccentAmber, Modifier.weight(1f))
            StatTile("Peak Hour", FormatUtils.formatHourLabel(report.peakHour), EchoColors.AccentCyan, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, accent: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(EchoColors.SurfaceCard)
            .padding(14.dp)
    ) {
        Text(text = value, style = MaterialTheme.typography.headlineMedium, color = accent)
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = EchoColors.TextSecondary)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(EchoColors.SurfaceCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = EchoColors.TextPrimary)
        content()
    }
}

@Composable
private fun TopTrackItem(rank: Int, track: TopTrackRow) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "#$rank",
            style = MaterialTheme.typography.titleMedium,
            color = if (rank == 1) EchoColors.AccentGreen else EchoColors.TextSecondary,
            modifier = Modifier.width(32.dp)
        )
        AlbumArtThumb(artPath = track.artPath, sizeDp = 44)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${track.playCount} plays",
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = FormatUtils.formatDurationHuman(track.totalListenedMs),
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ClusteredArtistItem(rank: Int, artist: ArtistHierarchyNode, maxMs: Long) {
    val fraction = (artist.totalListenedMs.toFloat() / maxMs.toFloat()).coerceIn(0.08f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#$rank",
                style = MaterialTheme.typography.titleMedium,
                color = if (rank <= 3) EchoColors.AccentGreen else EchoColors.TextSecondary,
                modifier = Modifier.width(30.dp)
            )
            ArtistAvatar(
                customPhotoPath = artist.customPhotoPath,
                fallbackArtPath = artist.fallbackArtPath,
                sizeDp = 36
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = artist.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${FormatUtils.formatDurationHuman(artist.totalListenedMs)} • ${artist.playCount}p",
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50))
                .background(EchoColors.SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(if (rank == 1) EchoColors.AccentGreen else EchoColors.AccentViolet)
            )
        }
    }
}

@Composable
private fun TopAlbumItem(rank: Int, album: TopAlbumRow) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "#$rank",
            style = MaterialTheme.typography.titleMedium,
            color = EchoColors.TextSecondary,
            modifier = Modifier.width(32.dp)
        )
        AlbumArtThumb(artPath = album.artPath, sizeDp = 42)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.album,
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = album.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "${album.playCount} plays",
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.AccentMint
        )
    }
}

@Composable
private fun ListeningClockCard(report: WrappedReport) {
    val maxVal = (report.hourlyMinutes.maxOrNull() ?: 1L).coerceAtLeast(1L)
    SectionCard(title = "Listening Clock • Peak on ${report.peakDayOfWeek}") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            report.hourlyMinutes.forEachIndexed { hour, mins ->
                val hFrac = (mins.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                val barColor = if (hour == report.peakHour) EchoColors.AccentGreen else EchoColors.AccentCyan.copy(alpha = 0.55f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(hFrac)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(barColor)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("12 AM", style = MaterialTheme.typography.labelMedium, color = EchoColors.TextSecondary)
            Text("Peak: ${FormatUtils.formatHourLabel(report.peakHour)}", style = MaterialTheme.typography.labelMedium, color = EchoColors.AccentGreen)
            Text("11 PM", style = MaterialTheme.typography.labelMedium, color = EchoColors.TextSecondary)
        }
    }
}

@Composable
private fun MonthlyEvolutionCard(report: WrappedReport) {
    val maxVal = (report.monthlyMinutes.maxOfOrNull { it.minutes } ?: 1L).coerceAtLeast(1L)
    SectionCard(title = "Monthly Minutes") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            report.monthlyMinutes.forEach { stat ->
                val frac = (stat.minutes.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(frac)
                                .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                .background(EchoColors.AccentViolet)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stat.label.take(1),
                        style = MaterialTheme.typography.labelMedium,
                        color = EchoColors.TextSecondary
                    )
                }
            }
        }
    }
}

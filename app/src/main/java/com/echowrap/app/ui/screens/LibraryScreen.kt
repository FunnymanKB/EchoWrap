package com.echowrap.app.ui.screens

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.echowrap.app.player.BuiltInPlayerState
import com.echowrap.app.player.LocalSong
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils

@Composable
fun LibraryScreen(
    songs: List<LocalSong>,
    hasAudioPermission: Boolean,
    isScanning: Boolean,
    playerState: BuiltInPlayerState,
    onRequestAudioPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onPlaySong: (List<LocalSong>, Int) -> Unit,
    onShuffleAll: (List<LocalSong>) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    val filteredSongs = remember(songs, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) songs
        else songs.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(EchoColors.BgDark),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Local Library",
                        style = MaterialTheme.typography.headlineMedium,
                        color = EchoColors.TextPrimary
                    )
                    Text(
                        text = if (hasAudioPermission) "${songs.size} offline songs" else "Audio permission needed",
                        style = MaterialTheme.typography.labelMedium,
                        color = EchoColors.TextSecondary
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasAudioPermission) {
                        IconButton(onClick = onRefreshLibrary) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Rescan songs",
                                tint = EchoColors.TextSecondary
                            )
                        }
                        if (filteredSongs.isNotEmpty()) {
                            Button(
                                onClick = { onShuffleAll(filteredSongs) },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EchoColors.AccentGreen,
                                    contentColor = Color(0xFF041209)
                                )
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (!hasAudioPermission) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(EchoColors.SurfaceCard)
                        .border(1.dp, EchoColors.AccentGreen.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = EchoColors.AccentGreen,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Play Local Songs Directly in EchoWrap",
                        style = MaterialTheme.typography.titleLarge,
                        color = EchoColors.TextPrimary
                    )
                    Text(
                        text = "Grant audio access to browse and play your offline music with an exact timeline tracker: songs only record once you cross the minimum length, and pausing never resets your progress.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EchoColors.TextSecondary
                    )
                    Button(
                        onClick = onRequestAudioPermission,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EchoColors.AccentGreen,
                            contentColor = Color(0xFF041209)
                        )
                    ) {
                        Text("Allow Audio Access", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search songs, artists, albums") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EchoColors.AccentGreen,
                        unfocusedBorderColor = EchoColors.BorderSubtle,
                        focusedContainerColor = EchoColors.SurfaceCard,
                        unfocusedContainerColor = EchoColors.SurfaceCard
                    )
                )
            }

            if (isScanning && songs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = EchoColors.AccentGreen)
                    }
                }
            } else if (filteredSongs.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(EchoColors.SurfaceCard)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (songs.isEmpty()) "No local audio files found" else "No matching songs",
                            style = MaterialTheme.typography.titleMedium,
                            color = EchoColors.TextPrimary
                        )
                        Text(
                            text = if (songs.isEmpty()) {
                                "Add .mp3, .flac, .m4a, or .wav files to your phone's Music folder and tap Refresh."
                            } else {
                                "Try a different search term."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = EchoColors.TextSecondary
                        )
                    }
                }
            } else {
                itemsIndexed(filteredSongs, key = { _, song -> song.id }) { index, song ->
                    val isCurrent = playerState.songId == song.id
                    LocalSongRow(
                        song = song,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && playerState.isPlaying,
                        onClick = { onPlaySong(filteredSongs, index) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun LocalSongRow(
    song: LocalSong,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) EchoColors.AccentGreen.copy(alpha = 0.14f) else EchoColors.SurfaceCard)
            .border(
                width = 1.dp,
                color = if (isCurrent) EchoColors.AccentGreen.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LocalArtImage(uri = song.albumArtUri, sizeDp = 48)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isCurrent) EchoColors.AccentMint else EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(song.artist)
                    if (song.album.isNotBlank()) {
                        append(" • ")
                        append(song.album)
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        if (isCurrent) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = if (isPlaying) EchoColors.AccentGreen else EchoColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = FormatUtils.formatTrackClock(song.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = EchoColors.TextSecondary
        )
    }
}

@Composable
fun LocalArtImage(uri: Uri?, sizeDp: Int, cornerRadiusDp: Int = 12) {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    if (uri != null) {
        SubcomposeAsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape),
            error = {
                ArtFallbackBox(sizeDp, shape)
            },
            loading = {
                ArtFallbackBox(sizeDp, shape)
            }
        )
    } else {
        ArtFallbackBox(sizeDp, shape)
    }
}

@Composable
private fun ArtFallbackBox(sizeDp: Int, shape: RoundedCornerShape) {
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
            modifier = Modifier.size((sizeDp * 0.45f).dp)
        )
    }
}

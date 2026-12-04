package com.echowrap.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.player.AudioFolderInfo
import com.echowrap.app.player.BuiltInPlayerState
import com.echowrap.app.player.LocalSong
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.util.FormatUtils
import com.echowrap.app.wrapped.ArtistClusterEngine
import com.echowrap.app.wrapped.ArtistHierarchyNode
import com.echowrap.app.wrapped.ArtistMergeSuggestion
import java.io.File

private enum class LibrarySubTab(val label: String) {
    SONGS("Songs"),
    ARTISTS("Artists"),
    FOLDERS("Folders")
}

@Composable
fun LibraryScreen(
    songs: List<LocalSong>,
    allFolders: List<AudioFolderInfo>,
    artistHierarchy: List<ArtistHierarchyNode>,
    mergeSuggestions: List<ArtistMergeSuggestion>,
    config: TrackerConfig,
    hasAudioPermission: Boolean,
    isScanning: Boolean,
    playerState: BuiltInPlayerState,
    onRequestAudioPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onPlaySong: (List<LocalSong>, Int) -> Unit,
    onShuffleAll: (List<LocalSong>) -> Unit,
    onToggleFolder: (String, Boolean) -> Unit,
    onResetFolders: () -> Unit,
    onPickArtistPhoto: (canonicalKey: String) -> Unit,
    onClearArtistPhoto: (canonicalKey: String) -> Unit,
    onAcceptMergeSuggestion: (sourceVariant: String, targetCanonical: String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var subTab by rememberSaveable { mutableStateOf(LibrarySubTab.SONGS) }
    var selectedArtistKey by rememberSaveable { mutableStateOf<String?>(null) }

    val filteredSongs = remember(songs, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) songs
        else songs.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }

    val selectedArtistNode = remember(selectedArtistKey, artistHierarchy) {
        artistHierarchy.firstOrNull { it.canonicalKey == selectedArtistKey }
    }

    if (selectedArtistNode != null) {
        BackHandler { selectedArtistKey = null }
        ArtistDetailView(
            artist = selectedArtistNode,
            songs = songs,
            config = config,
            playerState = playerState,
            onBack = { selectedArtistKey = null },
            onPickPhoto = { onPickArtistPhoto(selectedArtistNode.canonicalKey) },
            onClearPhoto = { onClearArtistPhoto(selectedArtistNode.canonicalKey) },
            onPlaySong = onPlaySong
        )
        return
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
                        text = if (hasAudioPermission) {
                            "${songs.size} songs • ${artistHierarchy.size} clustered artists"
                        } else {
                            "Audio permission needed"
                        },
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
                                    contentColor = EchoColors.OnAccent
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
                        text = "Scan Your Offline Music Folders",
                        style = MaterialTheme.typography.titleLarge,
                        color = EchoColors.TextPrimary
                    )
                    Text(
                        text = "EchoWrap automatically skips WhatsApp audio, voice notes, and recordings, and lets you choose the exact folders to play.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EchoColors.TextSecondary
                    )
                    Button(
                        onClick = onRequestAudioPermission,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EchoColors.AccentGreen,
                            contentColor = EchoColors.OnAccent
                        )
                    ) {
                        Text("Allow Audio Access", fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibrarySubTab.entries.forEach { tab ->
                        FilterChip(
                            selected = subTab == tab,
                            onClick = { subTab = tab },
                            label = { Text(tab.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = EchoColors.AccentGreen,
                                selectedLabelColor = EchoColors.OnAccent
                            )
                        )
                    }
                }
            }

            when (subTab) {
                LibrarySubTab.SONGS -> {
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
                                    text = if (songs.isEmpty()) "No songs in selected folders" else "No matching songs",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EchoColors.TextPrimary
                                )
                                Text(
                                    text = "Check the Folders tab to toggle which folders EchoWrap reads.",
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

                LibrarySubTab.ARTISTS -> {
                    if (mergeSuggestions.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(EchoColors.SurfaceCard)
                                    .border(1.dp, EchoColors.AccentViolet.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EchoColors.AccentViolet, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Smart Artist Merge Suggestions",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = EchoColors.TextPrimary
                                    )
                                }
                                mergeSuggestions.take(3).forEach { sug ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "\"${sug.sourceVariant}\" -> \"${sug.targetCanonical}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = EchoColors.TextSecondary,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        TextButton(
                                            onClick = { onAcceptMergeSuggestion(sug.sourceVariant, sug.targetCanonical) }
                                        ) {
                                            Text("Merge", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (artistHierarchy.isEmpty()) {
                        item {
                            Text(
                                text = "Listen to songs or scan your music folders to build your Artist Listening Hours Hierarchy.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EchoColors.TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        itemsIndexed(artistHierarchy, key = { _, a -> a.canonicalKey }) { idx, artist ->
                            ArtistHierarchyRow(
                                rank = idx + 1,
                                artist = artist,
                                onClick = { selectedArtistKey = artist.canonicalKey },
                                onPickPhoto = { onPickArtistPhoto(artist.canonicalKey) }
                            )
                        }
                    }
                }

                LibrarySubTab.FOLDERS -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Only enabled folders appear in Songs & Queue",
                                style = MaterialTheme.typography.bodyMedium,
                                color = EchoColors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onResetFolders) {
                                Text("Reset Defaults")
                            }
                        }
                    }

                    items(allFolders, key = { it.folderPath }) { folder ->
                        val isIncluded = config.isFolderIncluded(folder.folderPath)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(EchoColors.SurfaceCard)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isIncluded) EchoColors.AccentGreen else EchoColors.TextSecondary
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = EchoColors.TextPrimary
                                )
                                Text(
                                    text = buildString {
                                        append("${folder.songCount} files • ${folder.folderPath}")
                                        if (folder.isJunkDefault) append(" • Auto-filtered")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = EchoColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Switch(
                                checked = isIncluded,
                                onCheckedChange = { onToggleFolder(folder.folderPath, it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = EchoColors.AccentGreen)
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(78.dp)) }
    }
}

@Composable
private fun ArtistHierarchyRow(
    rank: Int,
    artist: ArtistHierarchyNode,
    onClick: () -> Unit,
    onPickPhoto: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(EchoColors.SurfaceCard)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "#$rank",
            style = MaterialTheme.typography.titleMedium,
            color = if (rank <= 3) EchoColors.AccentGreen else EchoColors.TextSecondary,
            modifier = Modifier.width(34.dp)
        )
        ArtistAvatar(
            customPhotoPath = artist.customPhotoPath,
            fallbackArtPath = artist.fallbackArtPath,
            sizeDp = 48
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.displayName,
                style = MaterialTheme.typography.titleMedium,
                color = EchoColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val timeStr = if (artist.totalListenedMs > 0L) {
                FormatUtils.formatDurationHuman(artist.totalListenedMs)
            } else {
                "0m listened"
            }
            Text(
                text = buildString {
                    append("$timeStr • ${artist.playCount} plays")
                    if (artist.variants.size > 1) {
                        append(" • ${artist.variants.size} merged")
                    }
                },
                style = MaterialTheme.typography.labelMedium,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onPickPhoto) {
            Icon(
                imageVector = Icons.Rounded.AddAPhoto,
                contentDescription = "Set artist photo",
                tint = if (artist.customPhotoPath != null) EchoColors.AccentGreen else EchoColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ArtistDetailView(
    artist: ArtistHierarchyNode,
    songs: List<LocalSong>,
    config: TrackerConfig,
    playerState: BuiltInPlayerState,
    onBack: () -> Unit,
    onPickPhoto: () -> Unit,
    onClearPhoto: () -> Unit,
    onPlaySong: (List<LocalSong>, Int) -> Unit
) {
    val artistSongs = remember(artist, songs, config) {
        songs.filter { song ->
            val parts = ArtistClusterEngine.splitArtists(song.artist)
            parts.any { part ->
                val aliased = config.artistAliases[part.lowercase()] ?: part
                aliased.equals(artist.displayName, ignoreCase = true) ||
                    artist.variants.any { it.equals(part, ignoreCase = true) } ||
                    ArtistClusterEngine.compactKey(part) == ArtistClusterEngine.compactKey(artist.displayName)
            }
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
                TextButton(onClick = onBack) {
                    Text("< Back to Artists")
                }
                if (artist.customPhotoPath != null) {
                    TextButton(onClick = onClearPhoto) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove Photo", color = EchoColors.AccentCoral)
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(EchoColors.SurfaceCard)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArtistAvatar(
                    customPhotoPath = artist.customPhotoPath,
                    fallbackArtPath = artist.fallbackArtPath,
                    sizeDp = 112
                )
                Text(
                    text = artist.displayName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = EchoColors.TextPrimary
                )
                Text(
                    text = "${FormatUtils.formatDurationHuman(artist.totalListenedMs)} • ${artist.playCount} plays • ${artistSongs.size} local tracks",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EchoColors.AccentMint
                )
                if (artist.variants.size > 1) {
                    Text(
                        text = "Grouped tags: ${artist.variants.joinToString(" • ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EchoColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = onPickPhoto, shape = RoundedCornerShape(50)) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (artist.customPhotoPath != null) "Change Artist Photo" else "Upload Artist Photo (Offline)")
                }
            }
        }

        itemsIndexed(artistSongs, key = { _, s -> s.id }) { idx, song ->
            val isCurrent = playerState.songId == song.id
            LocalSongRow(
                song = song,
                isCurrent = isCurrent,
                isPlaying = isCurrent && playerState.isPlaying,
                onClick = { onPlaySong(artistSongs, idx) }
            )
        }

        item { Spacer(Modifier.height(78.dp)) }
    }
}

@Composable
fun ArtistAvatar(customPhotoPath: String?, fallbackArtPath: String?, sizeDp: Int) {
    val activePath = when {
        customPhotoPath != null && File(customPhotoPath).exists() -> customPhotoPath
        fallbackArtPath != null && File(fallbackArtPath).exists() -> fallbackArtPath
        else -> null
    }
    if (activePath != null) {
        AsyncImage(
            model = File(activePath),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(EchoColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = EchoColors.TextSecondary,
                modifier = Modifier.size((sizeDp * 0.5f).dp)
            )
        }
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

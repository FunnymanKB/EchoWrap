package com.echowrap.app.player

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.util.ArtCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class LocalSong(
    val id: Long,
    val contentUri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUri: Uri,
    val durationMs: Long,
    val folderPath: String,
    val genre: String = "",
    val releaseYear: Int = 0
)

@Immutable
data class AudioFolderInfo(
    val folderPath: String,
    val displayName: String,
    val songCount: Int,
    val isJunkDefault: Boolean
)

data class LocalScanResult(
    val songs: List<LocalSong>,
    val allFolders: List<AudioFolderInfo>
)

data class ExtractedAudioExtras(
    val artPath: String?,
    val genre: String,
    val releaseYear: Int
)

class LocalMusicRepository(private val context: Context) {

    fun hasAudioPermission(): Boolean {
        val perm = requiredAudioPermission()
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    fun requiredAudioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    suspend fun scanLibrary(config: TrackerConfig): LocalScanResult = withContext(Dispatchers.IO) {
        if (!hasAudioPermission()) return@withContext LocalScanResult(emptyList(), emptyList())

        val allSongs = mutableListOf<LocalSong>()
        val folderCounts = linkedMapOf<String, Int>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.IS_MUSIC,
            MediaStore.Audio.Media.YEAR
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Audio.Media.DATA)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Audio.Media.GENRE)
        }

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 10000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        context.contentResolver.query(
            collection,
            projectionList.toTypedArray(),
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            @Suppress("DEPRECATION")
            val dataCol = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            } else -1
            val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val title = cursor.getString(titleCol)?.trim().orEmpty()
                if (title.isEmpty()) continue
                val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
                val artist = if (rawArtist.isEmpty() || rawArtist.equals("<unknown>", ignoreCase = true)) {
                    "Unknown Artist"
                } else {
                    rawArtist
                }
                val rawAlbum = cursor.getString(albumCol)?.trim().orEmpty()
                val album = if (rawAlbum.equals("<unknown>", ignoreCase = true)) "" else rawAlbum
                val albumId = cursor.getLong(albumIdCol)
                val durationMs = cursor.getLong(durCol).coerceAtLeast(0L)
                val year = if (yearCol >= 0) cursor.getInt(yearCol).takeIf { it in 1920..2035 } ?: 0 else 0
                val genre = if (genreCol >= 0) cleanGenre(cursor.getString(genreCol).orEmpty()) else ""

                val folderPath = extractFolderPath(
                    relativePath = if (relPathCol >= 0) cursor.getString(relPathCol) else null,
                    legacyDataPath = if (dataCol >= 0) cursor.getString(dataCol) else null
                )
                folderCounts[folderPath] = (folderCounts[folderPath] ?: 0) + 1

                if (!config.isFolderIncluded(folderPath)) {
                    continue
                }

                val contentUri = ContentUris.withAppendedId(collection, id)
                val artUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"),
                    albumId
                )

                allSongs.add(
                    LocalSong(
                        id = id,
                        contentUri = contentUri,
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = albumId,
                        albumArtUri = artUri,
                        durationMs = durationMs,
                        folderPath = folderPath,
                        genre = genre,
                        releaseYear = year
                    )
                )
            }
        }

        val folders = folderCounts.entries.map { (path, count) ->
            val shortName = path.trimEnd('/').substringAfterLast('/').ifBlank { "Root Storage" }
            AudioFolderInfo(
                folderPath = path,
                displayName = shortName,
                songCount = count,
                isJunkDefault = TrackerConfig.isJunkFolder(path)
            )
        }.sortedWith(compareBy<AudioFolderInfo> { it.isJunkDefault }.thenByDescending { it.songCount })

        LocalScanResult(songs = allSongs, allFolders = folders)
    }

    /**
     * Extracts exact artwork plus missing ID3 genre/releaseYear for the playing song
     * without slowing down the initial library scan.
     */
    suspend fun extractExtrasForSong(
        contentUri: Uri,
        artist: String,
        album: String,
        title: String,
        existingGenre: String,
        existingYear: Int
    ): ExtractedAudioExtras = withContext(Dispatchers.IO) {
        var bitmap: Bitmap? = null
        var genre = existingGenre
        var year = existingYear

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bitmap = runCatching {
                    context.contentResolver.loadThumbnail(contentUri, Size(512, 512), null)
                }.getOrNull()
            }

            if (bitmap == null || genre.isBlank() || year <= 0) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, contentUri)
                    if (bitmap == null) {
                        val bytes = retriever.embeddedPicture
                        if (bytes != null) {
                            bitmap = ArtCache.decodeSampledBitmap(bytes, 512)
                        }
                    }
                    if (genre.isBlank()) {
                        genre = cleanGenre(
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
                        )
                    }
                    if (year <= 0) {
                        val rawYear = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                            ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                        year = parseYear(rawYear)
                    }
                } finally {
                    runCatching { retriever.release() }
                }
            }

            val artPath = ArtCache.saveArt(
                context = context,
                artist = artist,
                album = album,
                title = title,
                bitmap = bitmap,
                overwrite = false
            )
            ExtractedAudioExtras(artPath = artPath, genre = genre, releaseYear = year)
        } finally {
            bitmap?.recycle()
        }
    }

    private fun extractFolderPath(relativePath: String?, legacyDataPath: String?): String {
        if (!relativePath.isNullOrBlank()) {
            return relativePath.trim().trimEnd('/').ifEmpty { "Root" }
        }
        if (!legacyDataPath.isNullOrBlank()) {
            val parent = File(legacyDataPath).parentFile?.absolutePath ?: "Root"
            return parent.substringAfter("/0/", parent).trimEnd('/').ifEmpty { "Root" }
        }
        return "Music"
    }

    private fun cleanGenre(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.equals("unknown", ignoreCase = true) ||
            trimmed.startsWith("(") && trimmed.endsWith(")")
        ) {
            return ""
        }
        return trimmed.take(40)
    }

    private fun parseYear(raw: String?): Int {
        if (raw.isNullOrBlank()) return 0
        val match = Regex("(19\\d{2}|20[0-3]\\d)").find(raw) ?: return 0
        return match.value.toIntOrNull()?.takeIf { it in 1920..2035 } ?: 0
    }
}

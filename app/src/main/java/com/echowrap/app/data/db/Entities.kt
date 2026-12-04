package com.echowrap.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

enum class PlayStatus {
    FULL,
    COUNTED,
    SKIPPED
}

class Converters {
    @TypeConverter
    fun fromPlayStatus(status: PlayStatus): String = status.name

    @TypeConverter
    fun toPlayStatus(value: String): PlayStatus =
        PlayStatus.entries.firstOrNull { it.name == value } ?: PlayStatus.COUNTED
}

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["track_key"], unique = true),
        Index(value = ["artist"]),
        Index(value = ["album"])
    ]
)
data class TrackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "track_key")
    val trackKey: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "artist")
    val artist: String,
    @ColumnInfo(name = "album")
    val album: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "art_path")
    val artPath: String? = null,
    @ColumnInfo(name = "first_heard_at")
    val firstHeardAt: Long,
    @ColumnInfo(name = "genre", defaultValue = "")
    val genre: String = "",
    @ColumnInfo(name = "release_year", defaultValue = "0")
    val releaseYear: Int = 0
)

@Entity(
    tableName = "play_events",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["track_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["track_id"]),
        Index(value = ["started_at_ms"]),
        Index(value = ["status"])
    ]
)
data class PlayEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "track_id")
    val trackId: Long,
    @ColumnInfo(name = "started_at_ms")
    val startedAtMs: Long,
    @ColumnInfo(name = "listened_ms")
    val listenedMs: Long,
    @ColumnInfo(name = "track_duration_ms")
    val trackDurationMs: Long,
    @ColumnInfo(name = "status")
    val status: PlayStatus,
    @ColumnInfo(name = "source_package")
    val sourcePackage: String
)

data class RecentPlayRow(
    val eventId: Long,
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artPath: String?,
    val startedAtMs: Long,
    val listenedMs: Long,
    val trackDurationMs: Long,
    val status: PlayStatus,
    val sourcePackage: String
)

data class RangeSummaryRow(
    val countedPlays: Int,
    val fullPlays: Int,
    val skippedPlays: Int,
    val totalListenedMs: Long,
    val uniqueTracks: Int,
    val uniqueArtists: Int,
    val uniqueAlbums: Int
)

data class TopTrackRow(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val artPath: String?,
    val playCount: Int,
    val fullCount: Int,
    val skipCount: Int,
    val totalListenedMs: Long,
    val firstHeardAt: Long
)

data class TopArtistRow(
    val artist: String,
    val artPath: String?,
    val playCount: Int,
    val totalListenedMs: Long,
    val uniqueTracks: Int
)

data class TopAlbumRow(
    val album: String,
    val artist: String,
    val artPath: String?,
    val playCount: Int,
    val totalListenedMs: Long
)

data class PlayerBreakdownRow(
    val sourcePackage: String,
    val playCount: Int,
    val totalListenedMs: Long
)

data class PlayTimestampRow(
    val startedAtMs: Long,
    val listenedMs: Long,
    val status: PlayStatus
)

data class TrackWrappedStatRow(
    val trackId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val releaseYear: Int,
    val artPath: String?,
    val playCount: Int,
    val totalListenedMs: Long,
    val firstHeardInRangeMs: Long
)

data class TrackEventDetailRow(
    val trackId: Long,
    val startedAtMs: Long,
    val listenedMs: Long,
    val status: PlayStatus
)

package com.echowrap.app.data.repo

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import com.echowrap.app.data.db.EchoWrapDatabase
import com.echowrap.app.data.db.PlayEventEntity
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.RecentPlayRow
import com.echowrap.app.data.db.TrackEntity
import com.echowrap.app.util.ArtCache
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NowPlayingSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val sourcePackage: String,
    val isPlaying: Boolean,
    val artPath: String?,
    val durationMs: Long
)

class TrackingRepository(
    private val context: Context,
    private val db: EchoWrapDatabase
) {
    private val trackDao = db.trackDao()
    private val playEventDao = db.playEventDao()

    private val _nowPlaying = MutableStateFlow<NowPlayingSnapshot?>(null)
    val nowPlaying: StateFlow<NowPlayingSnapshot?> = _nowPlaying.asStateFlow()

    fun updateNowPlaying(snapshot: NowPlayingSnapshot?) {
        _nowPlaying.value = snapshot
    }

    fun observeRecentPlays(limit: Int = 60): Flow<List<RecentPlayRow>> =
        playEventDao.observeRecentPlays(limit)

    fun observeSummaryInRange(startMs: Long, endMs: Long): Flow<RangeSummaryRow> =
        playEventDao.observeSummaryInRange(startMs, endMs)

    fun cacheArtwork(artist: String, album: String, title: String, bitmap: Bitmap?): String? =
        ArtCache.saveArtIfAbsent(context, artist, album, title, bitmap)

    suspend fun recordPlay(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        artPath: String?,
        startedAtMs: Long,
        listenedMs: Long,
        status: PlayStatus,
        sourcePackage: String
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val cleanArtist = artist.trim().ifEmpty { "Unknown Artist" }
        val cleanAlbum = album.trim()
        val key = buildTrackKey(cleanArtist, cleanTitle)

        db.withTransaction {
            val existing = trackDao.getByKey(key)
            val trackId = if (existing != null) {
                trackDao.enrichMetadata(
                    id = existing.id,
                    album = cleanAlbum,
                    durationMs = durationMs,
                    artPath = artPath
                )
                existing.id
            } else {
                val insertedId = trackDao.insertIgnore(
                    TrackEntity(
                        trackKey = key,
                        title = cleanTitle,
                        artist = cleanArtist,
                        album = cleanAlbum,
                        durationMs = durationMs,
                        artPath = artPath,
                        firstHeardAt = startedAtMs
                    )
                )
                if (insertedId > 0L) insertedId else trackDao.getByKey(key)?.id ?: return@withTransaction
            }

            playEventDao.insert(
                PlayEventEntity(
                    trackId = trackId,
                    startedAtMs = startedAtMs,
                    listenedMs = listenedMs,
                    trackDurationMs = durationMs,
                    status = status,
                    sourcePackage = sourcePackage
                )
            )
        }
    }

    suspend fun clearAllHistory() {
        db.withTransaction {
            playEventDao.deleteAllEvents()
            playEventDao.deleteAllTracks()
        }
    }

    companion object {
        fun buildTrackKey(artist: String, title: String): String {
            val normArtist = artist.trim().lowercase().replace(Regex("\\s+"), " ")
            val normTitle = title.trim().lowercase().replace(Regex("\\s+"), " ")
            return "$normArtist|$normTitle"
        }
    }
}

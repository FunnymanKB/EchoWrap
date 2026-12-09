package com.echowrap.app.data.repo

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import com.echowrap.app.data.db.EchoWrapDatabase
import com.echowrap.app.data.db.PlayEventEntity
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.RecentPlayRow
import com.echowrap.app.data.db.TrackEntity
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.util.ArtCache
import com.echowrap.app.util.TagCleaner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.min

@Immutable
data class NowPlayingSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val sourcePackage: String,
    val isPlaying: Boolean,
    val artPath: String?,
    val durationMs: Long,
    val accumulatedMs: Long = 0L,
    val thresholdMs: Long = 30_000L,
    val isRecorded: Boolean = false,
    val isFullListen: Boolean = false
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

    fun observeRecentPlays(limit: Int = 80): Flow<List<RecentPlayRow>> =
        playEventDao.observeRecentPlays(limit)

    fun observeSummaryInRange(startMs: Long, endMs: Long): Flow<RangeSummaryRow> =
        playEventDao.observeSummaryInRange(startMs, endMs)

    fun cacheArtwork(
        artist: String,
        album: String,
        title: String,
        bitmap: Bitmap?,
        overwrite: Boolean = false
    ): String? = ArtCache.saveArt(context, artist, album, title, bitmap, overwrite)

    suspend fun migrateLegacyArtIfNeeded() {
        if (ArtCache.migrateLegacyCacheIfNeeded(context)) {
            trackDao.clearLegacyArtPaths()
        }
    }

    suspend fun updateTrackArtwork(artist: String, title: String, artPath: String?) {
        val cleanTitle = TagCleaner.cleanTitle(title)
        if (cleanTitle.isBlank() || artPath == null) return
        val cleanArtist = TagCleaner.cleanArtist(artist)
        val key = buildTrackKey(cleanArtist, cleanTitle)
        trackDao.updateArtPath(key, artPath)
    }

    suspend fun insertTrackedPlay(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        artPath: String?,
        startedAtMs: Long,
        listenedMs: Long,
        status: PlayStatus,
        sourcePackage: String,
        config: TrackerConfig = TrackerConfig()
    ): Long? {
        val cleanTitle = TagCleaner.cleanTitle(title)
        if (cleanTitle.isEmpty()) return null
        val cleanArtist = TagCleaner.cleanArtist(artist)
        val cleanAlbum = TagCleaner.cleanAlbum(album)
        val key = buildTrackKey(cleanArtist, cleanTitle)
        val safeListenedMs = if (durationMs > 0L) min(listenedMs, durationMs) else listenedMs

        return db.withTransaction {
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
                if (insertedId > 0L) insertedId else trackDao.getByKey(key)?.id ?: return@withTransaction null
            }

            // Coalesce accidental split plays if same track resumed within 2 min inside one play duration
            val latest = playEventDao.getLatestEvent()
            val effectiveDuration = if (durationMs > 0L) durationMs else (latest?.trackDurationMs ?: 0L)
            if (latest != null && latest.trackId == trackId && latest.sourcePackage == sourcePackage) {
                val gapMs = startedAtMs - (latest.startedAtMs + latest.listenedMs)
                val combined = latest.listenedMs + safeListenedMs
                val fitsSinglePlay = effectiveDuration <= 0L || combined <= (effectiveDuration + 5_000L)
                if (gapMs in -2_000L..120_000L && fitsSinglePlay) {
                    val mergedMs = if (effectiveDuration > 0L) min(combined, effectiveDuration) else combined
                    val mergedStatus = if (effectiveDuration > 0L && (mergedMs * 100L / effectiveDuration) >= config.fullListenPercent) {
                        PlayStatus.FULL
                    } else {
                        PlayStatus.COUNTED
                    }
                    playEventDao.updateEventProgress(
                        id = latest.id,
                        listenedMs = mergedMs,
                        trackDurationMs = effectiveDuration,
                        status = mergedStatus
                    )
                    return@withTransaction latest.id
                }
            }

            playEventDao.insert(
                PlayEventEntity(
                    trackId = trackId,
                    startedAtMs = startedAtMs,
                    listenedMs = safeListenedMs,
                    trackDurationMs = durationMs,
                    status = status,
                    sourcePackage = sourcePackage
                )
            )
        }
    }

    suspend fun updateTrackedPlayProgress(
        eventId: Long,
        listenedMs: Long,
        durationMs: Long,
        status: PlayStatus
    ) {
        val safeListenedMs = if (durationMs > 0L) min(listenedMs, durationMs) else listenedMs
        playEventDao.updateEventProgress(
            id = eventId,
            listenedMs = safeListenedMs,
            trackDurationMs = durationMs,
            status = status
        )
    }

    suspend fun clearAllHistory() {
        db.withTransaction {
            playEventDao.deleteAllEvents()
            playEventDao.deleteAllTracks()
        }
    }

    companion object {
        fun buildTrackKey(artist: String, title: String): String {
            val normArtist = TagCleaner.cleanArtist(artist).lowercase().replace(Regex("\\s+"), " ")
            val normTitle = TagCleaner.cleanTitle(title).lowercase().replace(Regex("\\s+"), " ")
            return "$normArtist|$normTitle"
        }
    }
}

package com.echowrap.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlayEventDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: PlayEventEntity): Long

    @Query("SELECT * FROM play_events ORDER BY started_at_ms ASC")
    suspend fun getAllEvents(): List<PlayEventEntity>

    @Query("SELECT * FROM play_events ORDER BY started_at_ms DESC LIMIT 1")
    suspend fun getLatestEvent(): PlayEventEntity?

    @Query("UPDATE play_events SET listened_ms = :listenedMs, track_duration_ms = :trackDurationMs, status = :status WHERE id = :id")
    suspend fun updateEventProgress(id: Long, listenedMs: Long, trackDurationMs: Long, status: PlayStatus)

    @Query("SELECT COUNT(*) FROM play_events WHERE track_id = :trackId AND started_at_ms = :startedAtMs")
    suspend fun existsEvent(trackId: Long, startedAtMs: Long): Int

    @Query("DELETE FROM play_events")
    suspend fun deleteAllEvents()

    @Query("DELETE FROM tracks")
    suspend fun deleteAllTracks()

    @Query(
        """
        SELECT pe.id AS eventId,
               t.id AS trackId,
               t.title AS title,
               t.artist AS artist,
               t.album AS album,
               t.art_path AS artPath,
               pe.started_at_ms AS startedAtMs,
               pe.listened_ms AS listenedMs,
               pe.track_duration_ms AS trackDurationMs,
               pe.status AS status,
               pe.source_package AS sourcePackage
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        ORDER BY pe.started_at_ms DESC
        LIMIT :limit
        """
    )
    fun observeRecentPlays(limit: Int = 50): Flow<List<RecentPlayRow>>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN status != 'SKIPPED' THEN 1 ELSE 0 END), 0) AS countedPlays,
               COALESCE(SUM(CASE WHEN status = 'FULL' THEN 1 ELSE 0 END), 0) AS fullPlays,
               COALESCE(SUM(CASE WHEN status = 'SKIPPED' THEN 1 ELSE 0 END), 0) AS skippedPlays,
               COALESCE(SUM(listened_ms), 0) AS totalListenedMs,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' THEN pe.track_id END) AS uniqueTracks,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' THEN t.artist END) AS uniqueArtists,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' AND t.album != '' THEN t.album END) AS uniqueAlbums
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs AND pe.started_at_ms <= :endMs
        """
    )
    fun observeSummaryInRange(startMs: Long, endMs: Long): Flow<RangeSummaryRow>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN status != 'SKIPPED' THEN 1 ELSE 0 END), 0) AS countedPlays,
               COALESCE(SUM(CASE WHEN status = 'FULL' THEN 1 ELSE 0 END), 0) AS fullPlays,
               COALESCE(SUM(CASE WHEN status = 'SKIPPED' THEN 1 ELSE 0 END), 0) AS skippedPlays,
               COALESCE(SUM(listened_ms), 0) AS totalListenedMs,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' THEN pe.track_id END) AS uniqueTracks,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' THEN t.artist END) AS uniqueArtists,
               COUNT(DISTINCT CASE WHEN status != 'SKIPPED' AND t.album != '' THEN t.album END) AS uniqueAlbums
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs AND pe.started_at_ms <= :endMs
        """
    )
    suspend fun getSummaryInRange(startMs: Long, endMs: Long): RangeSummaryRow

    @Query(
        """
        SELECT t.id AS trackId,
               t.title AS title,
               t.artist AS artist,
               t.album AS album,
               t.art_path AS artPath,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN 1 ELSE 0 END) AS playCount,
               SUM(CASE WHEN pe.status = 'FULL' THEN 1 ELSE 0 END) AS fullCount,
               SUM(CASE WHEN pe.status = 'SKIPPED' THEN 1 ELSE 0 END) AS skipCount,
               SUM(pe.listened_ms) AS totalListenedMs,
               t.first_heard_at AS firstHeardAt
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs AND pe.started_at_ms <= :endMs
        GROUP BY t.id
        HAVING playCount > 0
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
        """
    )
    suspend fun getTopTracksInRange(startMs: Long, endMs: Long, limit: Int = 10): List<TopTrackRow>

    @Query(
        """
        SELECT t.id AS trackId,
               t.title AS title,
               t.artist AS artist,
               t.album AS album,
               t.art_path AS artPath,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN 1 ELSE 0 END) AS playCount,
               SUM(CASE WHEN pe.status = 'FULL' THEN 1 ELSE 0 END) AS fullCount,
               SUM(CASE WHEN pe.status = 'SKIPPED' THEN 1 ELSE 0 END) AS skipCount,
               SUM(pe.listened_ms) AS totalListenedMs,
               t.first_heard_at AS firstHeardAt
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs AND pe.started_at_ms <= :endMs
        GROUP BY t.id
        HAVING skipCount > 0
        ORDER BY skipCount DESC, playCount ASC
        LIMIT :limit
        """
    )
    suspend fun getMostSkippedInRange(startMs: Long, endMs: Long, limit: Int = 5): List<TopTrackRow>

    @Query(
        """
        SELECT t.artist AS artist,
               MAX(t.art_path) AS artPath,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN 1 ELSE 0 END) AS playCount,
               SUM(pe.listened_ms) AS totalListenedMs,
               COUNT(DISTINCT t.id) AS uniqueTracks
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
          AND t.artist != ''
        GROUP BY t.artist
        ORDER BY totalListenedMs DESC, playCount DESC
        LIMIT :limit
        """
    )
    suspend fun getTopArtistsInRange(startMs: Long, endMs: Long, limit: Int = 10): List<TopArtistRow>

    @Query(
        """
        SELECT t.album AS album,
               t.artist AS artist,
               MAX(t.art_path) AS artPath,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN 1 ELSE 0 END) AS playCount,
               SUM(pe.listened_ms) AS totalListenedMs
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
          AND t.album != ''
        GROUP BY t.album, t.artist
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
        """
    )
    suspend fun getTopAlbumsInRange(startMs: Long, endMs: Long, limit: Int = 10): List<TopAlbumRow>

    @Query(
        """
        SELECT pe.source_package AS sourcePackage,
               COUNT(*) AS playCount,
               SUM(pe.listened_ms) AS totalListenedMs
        FROM play_events pe
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
        GROUP BY pe.source_package
        ORDER BY totalListenedMs DESC
        """
    )
    suspend fun getPlayerBreakdownInRange(startMs: Long, endMs: Long): List<PlayerBreakdownRow>

    @Query(
        """
        SELECT started_at_ms AS startedAtMs,
               listened_ms AS listenedMs,
               status AS status
        FROM play_events
        WHERE started_at_ms >= :startMs AND started_at_ms <= :endMs
        ORDER BY started_at_ms ASC
        """
    )
    suspend fun getPlayTimestampsInRange(startMs: Long, endMs: Long): List<PlayTimestampRow>

    @Query(
        """
        SELECT MIN(started_at_ms) FROM play_events
        """
    )
    suspend fun getEarliestPlayMs(): Long?

    @Query(
        """
        SELECT pe.id AS eventId,
               t.id AS trackId,
               t.title AS title,
               t.artist AS artist,
               t.album AS album,
               t.art_path AS artPath,
               pe.started_at_ms AS startedAtMs,
               pe.listened_ms AS listenedMs,
               pe.track_duration_ms AS trackDurationMs,
               pe.status AS status,
               pe.source_package AS sourcePackage
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
        ORDER BY pe.started_at_ms ASC
        LIMIT 1
        """
    )
    suspend fun getFirstCountedPlayInRange(startMs: Long, endMs: Long): RecentPlayRow?

    @Query(
        """
        SELECT t.id AS trackId,
               t.title AS title,
               t.artist AS artist,
               t.album AS album,
               t.genre AS genre,
               t.release_year AS releaseYear,
               t.art_path AS artPath,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN 1 ELSE 0 END) AS playCount,
               SUM(CASE WHEN pe.status != 'SKIPPED' THEN pe.listened_ms ELSE 0 END) AS totalListenedMs,
               MIN(pe.started_at_ms) AS firstHeardInRangeMs
        FROM play_events pe
        INNER JOIN tracks t ON t.id = pe.track_id
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
        GROUP BY t.id
        ORDER BY totalListenedMs DESC, playCount DESC
        """
    )
    suspend fun getTrackWrappedStatsInRange(startMs: Long, endMs: Long): List<TrackWrappedStatRow>

    @Query(
        """
        SELECT pe.track_id AS trackId,
               pe.started_at_ms AS startedAtMs,
               pe.listened_ms AS listenedMs,
               pe.status AS status
        FROM play_events pe
        WHERE pe.started_at_ms >= :startMs
          AND pe.started_at_ms <= :endMs
          AND pe.status != 'SKIPPED'
          AND pe.track_id IN (:trackIds)
        ORDER BY pe.started_at_ms ASC
        """
    )
    suspend fun getEventsForTracksInRange(
        startMs: Long,
        endMs: Long,
        trackIds: List<Long>
    ): List<TrackEventDetailRow>
}

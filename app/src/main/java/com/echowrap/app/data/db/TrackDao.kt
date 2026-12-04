package com.echowrap.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks WHERE track_key = :trackKey LIMIT 1")
    suspend fun getByKey(trackKey: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(track: TrackEntity): Long

    @Query(
        """
        UPDATE tracks
        SET album = CASE WHEN album = '' AND :album != '' THEN :album ELSE album END,
            duration_ms = CASE WHEN duration_ms <= 0 AND :durationMs > 0 THEN :durationMs ELSE duration_ms END,
            art_path = COALESCE(:artPath, art_path)
        WHERE id = :id
        """
    )
    suspend fun enrichMetadata(id: Long, album: String, durationMs: Long, artPath: String?)

    @Query("UPDATE tracks SET art_path = :artPath WHERE track_key = :trackKey")
    suspend fun updateArtPath(trackKey: String, artPath: String?)

    @Query(
        """
        UPDATE tracks
        SET genre = CASE WHEN genre = '' AND :genre != '' THEN :genre ELSE genre END,
            release_year = CASE WHEN release_year <= 0 AND :releaseYear > 0 THEN :releaseYear ELSE release_year END
        WHERE track_key = :trackKey
        """
    )
    suspend fun enrichAudioTags(trackKey: String, genre: String, releaseYear: Int)

    @Query("UPDATE tracks SET art_path = NULL WHERE art_path LIKE '%/art_cache/%'")
    suspend fun clearLegacyArtPaths()

    @Query("SELECT * FROM tracks")
    suspend fun getAllTracks(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun countTracks(): Int
}

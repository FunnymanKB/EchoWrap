package com.echowrap.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.echowrap.app.data.db.EchoWrapDatabase
import com.echowrap.app.data.db.PlayEventEntity
import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.db.TrackEntity
import com.echowrap.app.data.repo.TrackingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long,
    val events: List<BackupEvent>
)

@Serializable
data class BackupEvent(
    val title: String,
    val artist: String,
    val album: String = "",
    val trackDurationMs: Long = 0L,
    val startedAtMs: Long,
    val listenedMs: Long,
    val status: String,
    val sourcePackage: String
)

object BackupManager {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    suspend fun exportToUri(
        context: Context,
        db: EchoWrapDatabase,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tracksById = db.trackDao().getAllTracks().associateBy { it.id }
            val events = db.playEventDao().getAllEvents().mapNotNull { ev ->
                val track = tracksById[ev.trackId] ?: return@mapNotNull null
                BackupEvent(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    trackDurationMs = ev.trackDurationMs,
                    startedAtMs = ev.startedAtMs,
                    listenedMs = ev.listenedMs,
                    status = ev.status.name,
                    sourcePackage = ev.sourcePackage
                )
            }
            val payload = BackupPayload(
                exportedAtMs = System.currentTimeMillis(),
                events = events
            )
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                writer.write(json.encodeToString(payload))
            } ?: error("Unable to open output stream")
            events.size
        }
    }

    suspend fun importFromUri(
        context: Context,
        db: EchoWrapDatabase,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                it.readText()
            } ?: error("Unable to open backup file")

            val payload = json.decodeFromString<BackupPayload>(raw)
            val trackDao = db.trackDao()
            val eventDao = db.playEventDao()
            var importedCount = 0

            db.withTransaction {
                for (ev in payload.events) {
                    val cleanTitle = ev.title.trim()
                    if (cleanTitle.isEmpty()) continue
                    val cleanArtist = ev.artist.trim().ifEmpty { "Unknown Artist" }
                    val key = TrackingRepository.buildTrackKey(cleanArtist, cleanTitle)

                    val existing = trackDao.getByKey(key)
                    val trackId = if (existing != null) {
                        trackDao.enrichMetadata(
                            id = existing.id,
                            album = ev.album.trim(),
                            durationMs = ev.trackDurationMs,
                            artPath = null
                        )
                        existing.id
                    } else {
                        val id = trackDao.insertIgnore(
                            TrackEntity(
                                trackKey = key,
                                title = cleanTitle,
                                artist = cleanArtist,
                                album = ev.album.trim(),
                                durationMs = ev.trackDurationMs,
                                artPath = null,
                                firstHeardAt = ev.startedAtMs
                            )
                        )
                        if (id > 0L) id else trackDao.getByKey(key)?.id ?: continue
                    }

                    if (eventDao.existsEvent(trackId, ev.startedAtMs) == 0) {
                        val status = PlayStatus.entries.firstOrNull { it.name == ev.status }
                            ?: PlayStatus.COUNTED
                        eventDao.insert(
                            PlayEventEntity(
                                trackId = trackId,
                                startedAtMs = ev.startedAtMs,
                                listenedMs = ev.listenedMs,
                                trackDurationMs = ev.trackDurationMs,
                                status = status,
                                sourcePackage = ev.sourcePackage
                            )
                        )
                        importedCount++
                    }
                }
            }

            importedCount
        }
    }
}

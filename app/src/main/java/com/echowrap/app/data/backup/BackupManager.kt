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
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.min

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

data class SanitizedBackupEvent(
    val title: String,
    val artist: String,
    val album: String,
    val trackDurationMs: Long,
    val startedAtMs: Long,
    val listenedMs: Long,
    val status: PlayStatus,
    val sourcePackage: String
)

object BackupManager {
    private const val CURRENT_SCHEMA_VERSION = 1
    private const val MAX_BACKUP_BYTES = 25 * 1024 * 1024 // 25 MB safety limit
    private const val MAX_EVENTS_PER_IMPORT = 250_000
    private const val MAX_TEXT_LEN = 300
    private const val MAX_PACKAGE_LEN = 150
    private const val MAX_UNKNOWN_DURATION_MS = 15 * 60_000L
    private const val FUTURE_TOLERANCE_MS = 24 * 60 * 60_000L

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
                schemaVersion = CURRENT_SCHEMA_VERSION,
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
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                readTextBounded(stream, MAX_BACKUP_BYTES)
            } ?: error("Unable to open backup file")

            val payload = json.decodeFromString<BackupPayload>(raw)
            require(payload.schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
                "Unsupported backup version: ${payload.schemaVersion}"
            }
            require(payload.events.size <= MAX_EVENTS_PER_IMPORT) {
                "Backup exceeds maximum allowed events"
            }

            val nowMs = System.currentTimeMillis()
            val trackDao = db.trackDao()
            val eventDao = db.playEventDao()
            var importedCount = 0

            db.withTransaction {
                for (rawEv in payload.events) {
                    val ev = sanitizeEvent(rawEv, nowMs) ?: continue
                    val key = TrackingRepository.buildTrackKey(ev.artist, ev.title)

                    val existing = trackDao.getByKey(key)
                    val trackId = if (existing != null) {
                        trackDao.enrichMetadata(
                            id = existing.id,
                            album = ev.album,
                            durationMs = ev.trackDurationMs,
                            artPath = null
                        )
                        existing.id
                    } else {
                        val id = trackDao.insertIgnore(
                            TrackEntity(
                                trackKey = key,
                                title = ev.title,
                                artist = ev.artist,
                                album = ev.album,
                                durationMs = ev.trackDurationMs,
                                artPath = null,
                                firstHeardAt = ev.startedAtMs
                            )
                        )
                        if (id > 0L) id else trackDao.getByKey(key)?.id ?: continue
                    }

                    if (eventDao.existsEvent(trackId, ev.startedAtMs) == 0) {
                        eventDao.insert(
                            PlayEventEntity(
                                trackId = trackId,
                                startedAtMs = ev.startedAtMs,
                                listenedMs = ev.listenedMs,
                                trackDurationMs = ev.trackDurationMs,
                                status = ev.status,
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

    fun sanitizeEvent(ev: BackupEvent, nowMs: Long = System.currentTimeMillis()): SanitizedBackupEvent? {
        val cleanTitle = cleanField(ev.title, MAX_TEXT_LEN)
        if (cleanTitle.isEmpty()) return null

        val cleanArtist = cleanField(ev.artist, MAX_TEXT_LEN).ifEmpty { "Unknown Artist" }
        val cleanAlbum = cleanField(ev.album, MAX_TEXT_LEN)
        val cleanPackage = cleanField(ev.sourcePackage, MAX_PACKAGE_LEN)
            .filter { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
            .replace(Regex("\\.{2,}"), ".")
            .trim('.')
            .ifEmpty { "unknown" }

        if (ev.startedAtMs <= 0L || ev.startedAtMs > nowMs + FUTURE_TOLERANCE_MS) {
            return null
        }
        if (ev.listenedMs <= 0L) {
            return null
        }

        val safeDuration = ev.trackDurationMs.coerceIn(0L, 6 * 60 * 60_000L)
        val safeListened = if (safeDuration > 0L) {
            min(ev.listenedMs, safeDuration)
        } else {
            min(ev.listenedMs, MAX_UNKNOWN_DURATION_MS)
        }
        val status = PlayStatus.entries.firstOrNull { it.name == ev.status } ?: PlayStatus.COUNTED

        return SanitizedBackupEvent(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            trackDurationMs = safeDuration,
            startedAtMs = ev.startedAtMs,
            listenedMs = safeListened,
            status = status,
            sourcePackage = cleanPackage
        )
    }

    private fun cleanField(value: String, maxLen: Int): String =
        value.replace(Regex("[\\p{Cntrl}&&[^\\t]]"), " ")
            .trim()
            .take(maxLen)

    private fun readTextBounded(input: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            require(total <= maxBytes) { "Backup file exceeds 25 MB limit" }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}

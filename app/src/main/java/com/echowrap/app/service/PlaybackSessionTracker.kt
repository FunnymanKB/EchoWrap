package com.echowrap.app.service

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.TrackingRepository
import kotlin.math.min

data class TrackMetadataSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artPath: String?
)

data class CompletedPlay(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artPath: String?,
    val startedAtMs: Long,
    val listenedMs: Long,
    val status: PlayStatus,
    val sourcePackage: String
)

/**
 * Pure, zero-timer state machine that computes exact active listening time using
 * monotonic elapsed timestamps. No background threads or polling loops required.
 */
class PlaybackSessionTracker(
    private val elapsedClock: () -> Long,
    private val wallClock: () -> Long
) {
    private data class ActiveSession(
        val trackKey: String,
        var title: String,
        var artist: String,
        var album: String,
        var durationMs: Long,
        var artPath: String?,
        val sourcePackage: String,
        val startedAtWallMs: Long,
        var accumulatedPlayMs: Long = 0L,
        var segmentStartElapsedMs: Long? = null,
        var lastPositionMs: Long = 0L
    )

    private var active: ActiveSession? = null

    fun onMetadataOrPlaybackUpdate(
        sourcePackage: String,
        metadata: TrackMetadataSnapshot?,
        isPlaying: Boolean,
        positionMs: Long,
        config: TrackerConfig
    ): CompletedPlay? {
        val elapsedNow = elapsedClock()
        val wallNow = wallClock()

        if (metadata == null || metadata.title.isBlank()) {
            // Pause accumulation if metadata momentarily blanks out while paused, without splitting
            val current = active
            if (!isPlaying && current != null && current.sourcePackage == sourcePackage && current.segmentStartElapsedMs != null) {
                current.accumulatedPlayMs += (elapsedNow - current.segmentStartElapsedMs!!).coerceAtLeast(0L)
                current.segmentStartElapsedMs = null
            }
            return null
        }

        val cleanArtist = metadata.artist.trim().ifEmpty { "Unknown Artist" }
        val newKey = TrackingRepository.buildTrackKey(cleanArtist, metadata.title)
        val current = active

        if (current == null) {
            if (isPlaying) {
                active = ActiveSession(
                    trackKey = newKey,
                    title = metadata.title.trim(),
                    artist = cleanArtist,
                    album = metadata.album.trim(),
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    startedAtWallMs = wallNow,
                    segmentStartElapsedMs = elapsedNow,
                    lastPositionMs = positionMs.coerceAtLeast(0L)
                )
            }
            return null
        }

        // Different song or different player took over -> finalize previous session
        if (current.trackKey != newKey || current.sourcePackage != sourcePackage) {
            val completed = flushInternal(elapsedNow, config)
            if (isPlaying) {
                active = ActiveSession(
                    trackKey = newKey,
                    title = metadata.title.trim(),
                    artist = cleanArtist,
                    album = metadata.album.trim(),
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    startedAtWallMs = wallNow,
                    segmentStartElapsedMs = elapsedNow,
                    lastPositionMs = positionMs.coerceAtLeast(0L)
                )
            }
            return completed
        }

        // Same track: enrich metadata or replace art when corrected artwork arrives
        if (current.album.isBlank() && metadata.album.isNotBlank()) {
            current.album = metadata.album.trim()
        }
        if (current.durationMs <= 0L && metadata.durationMs > 0L) {
            current.durationMs = metadata.durationMs
        }
        if (metadata.artPath != null) {
            current.artPath = metadata.artPath
        }

        // Detect Repeat-One loop: position jumped back near 0 after passing threshold
        val loopThresholdMs = computeThresholdMs(current.durationMs, config)
        val currentAccumulated = currentAccumulatedMs(current, elapsedNow)
        val jumpedBackToStart =
            current.lastPositionMs > 15_000L &&
                positionMs in 0L..4_000L &&
                currentAccumulated >= loopThresholdMs

        if (jumpedBackToStart) {
            val completed = flushInternal(elapsedNow, config)
            if (isPlaying) {
                active = ActiveSession(
                    trackKey = newKey,
                    title = metadata.title.trim(),
                    artist = cleanArtist,
                    album = metadata.album.trim(),
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    startedAtWallMs = wallNow,
                    segmentStartElapsedMs = elapsedNow,
                    lastPositionMs = positionMs.coerceAtLeast(0L)
                )
            }
            return completed
        }

        if (positionMs >= 0L) {
            current.lastPositionMs = positionMs
        }

        // Normal play/pause toggle on same track
        if (isPlaying && current.segmentStartElapsedMs == null) {
            current.segmentStartElapsedMs = elapsedNow
        } else if (!isPlaying && current.segmentStartElapsedMs != null) {
            current.accumulatedPlayMs += (elapsedNow - current.segmentStartElapsedMs!!).coerceAtLeast(0L)
            current.segmentStartElapsedMs = null
        }

        return null
    }

    fun flushActiveSession(config: TrackerConfig): CompletedPlay? {
        return flushInternal(elapsedClock(), config)
    }

    private fun currentAccumulatedMs(session: ActiveSession, elapsedNow: Long): Long {
        val running = session.segmentStartElapsedMs?.let { (elapsedNow - it).coerceAtLeast(0L) } ?: 0L
        return session.accumulatedPlayMs + running
    }

    private fun flushInternal(elapsedNow: Long, config: TrackerConfig): CompletedPlay? {
        val session = active ?: return null
        active = null

        val rawListenedMs = currentAccumulatedMs(session, elapsedNow)
        val ignoreUnderMs = config.ignoreUnderSeconds * 1000L
        if (rawListenedMs < ignoreUnderMs) {
            return null
        }

        // Cap a single play event at track duration (or 15 min if duration is unknown)
        // so stale/stuck MediaSession states never inflate listening minutes
        val totalListenedMs = if (session.durationMs > 0L) {
            min(rawListenedMs, session.durationMs)
        } else {
            min(rawListenedMs, MAX_UNKNOWN_DURATION_PLAY_MS)
        }

        val thresholdMs = computeThresholdMs(session.durationMs, config)
        val status = when {
            totalListenedMs < thresholdMs -> PlayStatus.SKIPPED
            session.durationMs > 0L &&
                (totalListenedMs * 100L / session.durationMs) >= config.fullListenPercent -> PlayStatus.FULL
            else -> PlayStatus.COUNTED
        }

        return CompletedPlay(
            title = session.title,
            artist = session.artist,
            album = session.album,
            durationMs = session.durationMs,
            artPath = session.artPath,
            startedAtMs = session.startedAtWallMs,
            listenedMs = totalListenedMs,
            status = status,
            sourcePackage = session.sourcePackage
        )
    }

    companion object {
        private const val MAX_UNKNOWN_DURATION_PLAY_MS = 15 * 60_000L

        fun computeThresholdMs(durationMs: Long, config: TrackerConfig): Long {
            val minSecondsMs = config.minPlaySeconds * 1000L
            if (durationMs <= 0L) return minSecondsMs
            val percentMs = (durationMs * config.minPlayPercent) / 100L
            val floorMs = config.ignoreUnderSeconds * 1000L
            return min(minSecondsMs, percentMs).coerceAtLeast(floorMs)
        }
    }
}

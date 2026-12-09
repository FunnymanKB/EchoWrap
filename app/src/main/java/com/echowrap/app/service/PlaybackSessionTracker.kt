package com.echowrap.app.service

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.TrackingRepository
import com.echowrap.app.util.TagCleaner
import kotlin.math.max
import kotlin.math.min

data class TrackMetadataSnapshot(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artPath: String?
)

sealed interface MonitorAction {
    data class InsertPlay(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val artPath: String?,
        val startedAtMs: Long,
        val listenedMs: Long,
        val status: PlayStatus,
        val sourcePackage: String
    ) : MonitorAction

    data class UpdatePlay(
        val eventId: Long,
        val listenedMs: Long,
        val durationMs: Long,
        val status: PlayStatus
    ) : MonitorAction
}

data class ActiveSessionProgress(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artPath: String?,
    val sourcePackage: String,
    val isPlaying: Boolean,
    val accumulatedMs: Long,
    val thresholdMs: Long,
    val isRecorded: Boolean,
    val isFullListen: Boolean
)

/**
 * Threshold-gated, pause-safe, zero-polling state machine for monitoring external players.
 * - Nothing is recorded into history until active listening crosses [thresholdMs].
 * - Pausing freezes progress without resetting or splitting the song.
 * - Remembers briefly suspended sessions (e.g. if Huawei Music drops/recreates its MediaSession
 *   during pause/lock) for up to 15 minutes so resuming continues from where you left off.
 * - Cross-checks PlaybackState.position against elapsed wall-clock time to recover progress
 *   if EMUI throttled intermediate callbacks.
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
        var startPositionMs: Long = 0L,
        var accumulatedPlayMs: Long = 0L,
        var segmentStartElapsedMs: Long? = null,
        var lastPositionMs: Long = 0L,
        var recordedEventId: Long? = null,
        var lastPersistedMs: Long = 0L,
        var lastPersistedStatus: PlayStatus? = null
    )

    private data class SuspendedSession(
        val session: ActiveSession,
        val suspendedAtElapsedMs: Long
    )

    private var active: ActiveSession? = null
    private var suspended: SuspendedSession? = null

    fun setRecordedEventId(eventId: Long) {
        active?.recordedEventId = eventId
    }

    fun onMetadataOrPlaybackUpdate(
        sourcePackage: String,
        metadata: TrackMetadataSnapshot?,
        isPlaying: Boolean,
        positionMs: Long,
        config: TrackerConfig
    ): List<MonitorAction> {
        val elapsedNow = elapsedClock()
        val wallNow = wallClock()

        if (metadata == null || metadata.title.isBlank()) {
            val current = active
            if (!isPlaying && current != null && current.sourcePackage == sourcePackage) {
                bankRunningSegment(current, elapsedNow, positionMs, wallNow)
                val update = evaluateProgressInternal(current, elapsedNow, config, forceUpdate = false)
                return listOfNotNull(update)
            }
            return emptyList()
        }

        val cleanTitle = TagCleaner.cleanTitle(metadata.title)
        if (cleanTitle.isEmpty()) return emptyList()
        val cleanArtist = TagCleaner.cleanArtist(metadata.artist)
        val cleanAlbum = TagCleaner.cleanAlbum(metadata.album)
        val newKey = TrackingRepository.buildTrackKey(cleanArtist, cleanTitle)
        val current = active

        if (current == null) {
            if (isPlaying) {
                active = restoreOrCreateSession(
                    newKey = newKey,
                    title = cleanTitle,
                    artist = cleanArtist,
                    album = cleanAlbum,
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    elapsedNow = elapsedNow,
                    wallNow = wallNow,
                    positionMs = positionMs
                )
            }
            return emptyList()
        }

        // Different song or different player took over -> finalize previous session
        if (current.trackKey != newKey || current.sourcePackage != sourcePackage) {
            val actions = mutableListOf<MonitorAction>()
            finalizeInternal(elapsedNow, wallNow, config, saveSuspended = false)?.let { actions.add(it) }
            if (isPlaying) {
                active = restoreOrCreateSession(
                    newKey = newKey,
                    title = cleanTitle,
                    artist = cleanArtist,
                    album = cleanAlbum,
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    elapsedNow = elapsedNow,
                    wallNow = wallNow,
                    positionMs = positionMs
                )
            }
            return actions
        }

        // Same track: enrich metadata or update corrected artwork
        if (current.album.isBlank() && cleanAlbum.isNotBlank()) {
            current.album = cleanAlbum
        }
        if (current.durationMs <= 0L && metadata.durationMs > 0L) {
            current.durationMs = metadata.durationMs
        }
        if (metadata.artPath != null) {
            current.artPath = metadata.artPath
        }

        // Detect Repeat-One loop: position jumped back near 0 after passing threshold
        val loopThresholdMs = computeThresholdMs(current.durationMs, config)
        val currentAcc = currentAccumulatedMs(current, elapsedNow)
        val jumpedBackToStart =
            current.lastPositionMs > 15_000L &&
                positionMs in 0L..4_000L &&
                currentAcc >= loopThresholdMs

        if (jumpedBackToStart) {
            val actions = mutableListOf<MonitorAction>()
            finalizeInternal(elapsedNow, wallNow, config, saveSuspended = false)?.let { actions.add(it) }
            if (isPlaying) {
                active = ActiveSession(
                    trackKey = newKey,
                    title = cleanTitle,
                    artist = cleanArtist,
                    album = cleanAlbum,
                    durationMs = metadata.durationMs,
                    artPath = metadata.artPath,
                    sourcePackage = sourcePackage,
                    startedAtWallMs = wallNow,
                    startPositionMs = positionMs.coerceAtLeast(0L),
                    segmentStartElapsedMs = elapsedNow,
                    lastPositionMs = positionMs.coerceAtLeast(0L)
                )
            }
            return actions
        }

        if (isPlaying && current.segmentStartElapsedMs == null) {
            current.segmentStartElapsedMs = elapsedNow
            if (positionMs >= 0L) {
                current.lastPositionMs = positionMs
            }
            return emptyList()
        } else if (!isPlaying && current.segmentStartElapsedMs != null) {
            bankRunningSegment(current, elapsedNow, positionMs, wallNow)
            val update = evaluateProgressInternal(current, elapsedNow, config, forceUpdate = true)
            return listOfNotNull(update)
        }

        if (positionMs >= 0L) {
            // Assist recovery if player advanced further than elapsed callbacks caught
            if (isPlaying && positionMs > current.lastPositionMs) {
                recoverFromPosition(current, positionMs, elapsedNow, wallNow)
            }
            current.lastPositionMs = positionMs
        }

        val action = evaluateProgressInternal(current, elapsedNow, config, forceUpdate = false)
        return listOfNotNull(action)
    }

    fun evaluateThresholdTick(config: TrackerConfig): MonitorAction? {
        val current = active ?: return null
        return evaluateProgressInternal(current, elapsedClock(), config, forceUpdate = true)
    }

    fun flushActiveSession(config: TrackerConfig, allowResumeLater: Boolean = false): MonitorAction? {
        return finalizeInternal(elapsedClock(), wallClock(), config, saveSuspended = allowResumeLater)
    }

    fun currentProgressSnapshot(config: TrackerConfig): ActiveSessionProgress? {
        val s = active ?: return null
        val acc = currentAccumulatedMs(s, elapsedClock())
        val threshold = computeThresholdMs(s.durationMs, config)
        val isFull = s.durationMs > 0L && (acc * 100L / s.durationMs) >= config.fullListenPercent
        return ActiveSessionProgress(
            title = s.title,
            artist = s.artist,
            album = s.album,
            durationMs = s.durationMs,
            artPath = s.artPath,
            sourcePackage = s.sourcePackage,
            isPlaying = s.segmentStartElapsedMs != null,
            accumulatedMs = acc,
            thresholdMs = threshold,
            isRecorded = s.recordedEventId != null,
            isFullListen = s.recordedEventId != null && isFull
        )
    }

    fun nextWakeDelayMs(config: TrackerConfig): Long? {
        val s = active ?: return null
        if (s.segmentStartElapsedMs == null) return null
        val acc = currentAccumulatedMs(s, elapsedClock())
        val threshold = computeThresholdMs(s.durationMs, config)
        if (s.recordedEventId == null && acc < threshold) {
            return (threshold - acc).coerceAtLeast(50L)
        }
        if (s.durationMs > 0L) {
            val fullAt = (s.durationMs * config.fullListenPercent) / 100L
            if (acc < fullAt) {
                return (fullAt - acc).coerceAtLeast(50L)
            }
        }
        return null
    }

    private fun restoreOrCreateSession(
        newKey: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        artPath: String?,
        sourcePackage: String,
        elapsedNow: Long,
        wallNow: Long,
        positionMs: Long
    ): ActiveSession {
        val prev = suspended
        suspended = null
        if (prev != null &&
            prev.session.trackKey == newKey &&
            prev.session.sourcePackage == sourcePackage &&
            (elapsedNow - prev.suspendedAtElapsedMs) <= RESUME_WINDOW_MS
        ) {
            val old = prev.session
            val wasFinished = old.durationMs > 0L && old.accumulatedPlayMs >= (old.durationMs * 85L / 100L)
            val restartedFromBeginning = wasFinished && positionMs in 0L..4_000L
            if (!restartedFromBeginning) {
                old.segmentStartElapsedMs = elapsedNow
                if (artPath != null) old.artPath = artPath
                if (durationMs > 0L && old.durationMs <= 0L) old.durationMs = durationMs
                if (positionMs >= 0L) old.lastPositionMs = positionMs
                return old
            }
        }

        return ActiveSession(
            trackKey = newKey,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artPath = artPath,
            sourcePackage = sourcePackage,
            startedAtWallMs = wallNow,
            startPositionMs = positionMs.coerceAtLeast(0L),
            segmentStartElapsedMs = elapsedNow,
            lastPositionMs = positionMs.coerceAtLeast(0L)
        )
    }

    private fun bankRunningSegment(
        session: ActiveSession,
        elapsedNow: Long,
        positionMs: Long,
        wallNow: Long
    ) {
        val start = session.segmentStartElapsedMs
        if (start != null) {
            session.accumulatedPlayMs += (elapsedNow - start).coerceAtLeast(0L)
            session.segmentStartElapsedMs = null
        }
        if (positionMs >= 0L) {
            recoverFromPosition(session, positionMs, elapsedNow, wallNow)
            session.lastPositionMs = positionMs
        }
    }

    private fun recoverFromPosition(
        session: ActiveSession,
        positionMs: Long,
        elapsedNow: Long,
        wallNow: Long
    ) {
        if (session.startPositionMs <= 5_000L) {
            val currentTotal = currentAccumulatedMs(session, elapsedNow)
            val posDelta = (positionMs - session.startPositionMs).coerceAtLeast(0L)
            val wallElapsed = (wallNow - session.startedAtWallMs).coerceAtLeast(0L)
            val cap = if (session.durationMs > 0L) session.durationMs else MAX_UNKNOWN_DURATION_PLAY_MS
            // Only recover up to real wall-clock elapsed time so scrubbing cannot fake listens
            val safeRecovered = min(min(posDelta, wallElapsed), cap)
            if (safeRecovered > currentTotal) {
                session.accumulatedPlayMs += (safeRecovered - currentTotal)
            }
        }
    }

    private fun currentAccumulatedMs(session: ActiveSession, elapsedNow: Long): Long {
        val running = session.segmentStartElapsedMs?.let { (elapsedNow - it).coerceAtLeast(0L) } ?: 0L
        val raw = session.accumulatedPlayMs + running
        val cap = if (session.durationMs > 0L) session.durationMs else MAX_UNKNOWN_DURATION_PLAY_MS
        return min(raw, cap)
    }

    private fun evaluateProgressInternal(
        session: ActiveSession,
        elapsedNow: Long,
        config: TrackerConfig,
        forceUpdate: Boolean
    ): MonitorAction? {
        val listened = currentAccumulatedMs(session, elapsedNow)
        val threshold = computeThresholdMs(session.durationMs, config)
        if (listened < threshold) {
            // Threshold not crossed yet -> do NOT add to record
            return null
        }

        val status = if (session.durationMs > 0L && (listened * 100L / session.durationMs) >= config.fullListenPercent) {
            PlayStatus.FULL
        } else {
            PlayStatus.COUNTED
        }

        val eventId = session.recordedEventId
        return if (eventId == null) {
            session.lastPersistedMs = listened
            session.lastPersistedStatus = status
            MonitorAction.InsertPlay(
                title = session.title,
                artist = session.artist,
                album = session.album,
                durationMs = session.durationMs,
                artPath = session.artPath,
                startedAtMs = session.startedAtWallMs,
                listenedMs = listened,
                status = status,
                sourcePackage = session.sourcePackage
            )
        } else if (forceUpdate || status != session.lastPersistedStatus || (listened - session.lastPersistedMs) >= 5_000L) {
            session.lastPersistedMs = listened
            session.lastPersistedStatus = status
            MonitorAction.UpdatePlay(
                eventId = eventId,
                listenedMs = listened,
                durationMs = session.durationMs,
                status = status
            )
        } else {
            null
        }
    }

    private fun finalizeInternal(
        elapsedNow: Long,
        wallNow: Long,
        config: TrackerConfig,
        saveSuspended: Boolean
    ): MonitorAction? {
        val session = active ?: return null
        active = null
        bankRunningSegment(session, elapsedNow, session.lastPositionMs, wallNow)
        val action = evaluateProgressInternal(session, elapsedNow, config, forceUpdate = true)
        if (saveSuspended) {
            suspended = SuspendedSession(session, elapsedNow)
        }
        return action
    }

    companion object {
        private const val MAX_UNKNOWN_DURATION_PLAY_MS = 15 * 60_000L
        private const val RESUME_WINDOW_MS = 15 * 60_000L

        fun computeThresholdMs(durationMs: Long, config: TrackerConfig): Long {
            val minSecondsMs = config.minPlaySeconds * 1000L
            if (durationMs <= 0L) return minSecondsMs
            val percentMs = (durationMs * config.minPlayPercent) / 100L
            val floorMs = config.ignoreUnderSeconds * 1000L
            return min(minSecondsMs, percentMs).coerceAtLeast(floorMs)
        }
    }
}

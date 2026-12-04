package com.echowrap.app.player

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.service.PlaybackSessionTracker
import kotlin.math.min

data class BuiltInTrackSnapshot(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val artPath: String? = null
)

sealed interface TrackerAction {
    data class InsertPlay(
        val snapshot: BuiltInTrackSnapshot,
        val startedAtMs: Long,
        val listenedMs: Long,
        val status: PlayStatus
    ) : TrackerAction

    data class UpdatePlay(
        val eventId: Long,
        val listenedMs: Long,
        val durationMs: Long,
        val status: PlayStatus
    ) : TrackerAction
}

/**
 * Pure threshold-gated play tracker for the built-in EchoWrap player.
 * - Pausing freezes accumulation without resetting progress or splitting the play.
 * - Nothing is recorded until [accumulatedMs] crosses the minimum threshold.
 * - Once recorded, further playback (even after pauses) updates the same DB row up to FULL.
 */
class InternalPlayTracker(
    private val elapsedClock: () -> Long,
    private val wallClock: () -> Long
) {
    private var current: BuiltInTrackSnapshot? = null
    private var startedAtWallMs: Long = 0L
    private var accumulatedMs: Long = 0L
    private var segmentStartElapsedMs: Long? = null
    private var recordedEventId: Long? = null
    private var lastPersistedMs: Long = 0L
    private var lastPersistedStatus: PlayStatus? = null

    fun currentAccumulatedMs(): Long {
        val running = segmentStartElapsedMs?.let { (elapsedClock() - it).coerceAtLeast(0L) } ?: 0L
        val raw = accumulatedMs + running
        val dur = current?.durationMs ?: 0L
        return if (dur > 0L) min(raw, dur) else raw
    }

    fun isThresholdReached(config: TrackerConfig): Boolean {
        val track = current ?: return false
        val threshold = PlaybackSessionTracker.computeThresholdMs(track.durationMs, config)
        return currentAccumulatedMs() >= threshold
    }

    fun isRecorded(): Boolean = recordedEventId != null

    fun hasActiveTrack(): Boolean = current != null

    fun updateDurationIfMissing(durationMs: Long) {
        val cur = current ?: return
        if (cur.durationMs <= 0L && durationMs > 0L) {
            current = cur.copy(durationMs = durationMs)
        }
    }

    fun setRecordedEventId(eventId: Long) {
        recordedEventId = eventId
    }

    fun updateArtPath(artPath: String?) {
        val cur = current ?: return
        if (artPath != null) {
            current = cur.copy(artPath = artPath)
        }
    }

    fun onTrackSelected(snapshot: BuiltInTrackSnapshot, isPlaying: Boolean, config: TrackerConfig): TrackerAction? {
        val finalizeOld = finalizeCurrent(config)
        val nowElapsed = elapsedClock()
        current = snapshot
        startedAtWallMs = wallClock()
        accumulatedMs = 0L
        segmentStartElapsedMs = if (isPlaying) nowElapsed else null
        recordedEventId = null
        lastPersistedMs = 0L
        lastPersistedStatus = null
        return finalizeOld
    }

    fun onPlayStateChanged(isPlaying: Boolean, config: TrackerConfig): TrackerAction? {
        if (current == null) return null
        val nowElapsed = elapsedClock()
        return if (isPlaying) {
            if (segmentStartElapsedMs == null) {
                segmentStartElapsedMs = nowElapsed
            }
            evaluateProgress(config)
        } else {
            val start = segmentStartElapsedMs
            if (start != null) {
                accumulatedMs += (nowElapsed - start).coerceAtLeast(0L)
                segmentStartElapsedMs = null
            }
            evaluateProgress(config)
        }
    }

    fun onTrackEnded(config: TrackerConfig): TrackerAction? {
        val track = current ?: return null
        val nowElapsed = elapsedClock()
        val start = segmentStartElapsedMs
        if (start != null) {
            accumulatedMs += (nowElapsed - start).coerceAtLeast(0L)
            segmentStartElapsedMs = null
        }
        // If playback naturally reached the end of the track and crossed threshold, ensure full duration if >= 85%
        val action = evaluateProgress(config, forceUpdate = true)
        current = track
        return action
    }

    fun onRepeatLoop(config: TrackerConfig): TrackerAction? {
        val track = current ?: return null
        val finalized = finalizeCurrent(config)
        val nowElapsed = elapsedClock()
        current = track
        startedAtWallMs = wallClock()
        accumulatedMs = 0L
        segmentStartElapsedMs = nowElapsed
        recordedEventId = null
        lastPersistedMs = 0L
        lastPersistedStatus = null
        return finalized
    }

    fun evaluateProgress(config: TrackerConfig, forceUpdate: Boolean = false): TrackerAction? {
        val track = current ?: return null
        val listened = currentAccumulatedMs()
        val threshold = PlaybackSessionTracker.computeThresholdMs(track.durationMs, config)
        if (listened < threshold) {
            return null
        }

        val status = if (track.durationMs > 0L && (listened * 100L / track.durationMs) >= config.fullListenPercent) {
            PlayStatus.FULL
        } else {
            PlayStatus.COUNTED
        }

        val eventId = recordedEventId
        return if (eventId == null) {
            lastPersistedMs = listened
            lastPersistedStatus = status
            TrackerAction.InsertPlay(
                snapshot = track,
                startedAtMs = startedAtWallMs,
                listenedMs = listened,
                status = status
            )
        } else if (forceUpdate || status != lastPersistedStatus || (listened - lastPersistedMs) >= 5_000L) {
            lastPersistedMs = listened
            lastPersistedStatus = status
            TrackerAction.UpdatePlay(
                eventId = eventId,
                listenedMs = listened,
                durationMs = track.durationMs,
                status = status
            )
        } else {
            null
        }
    }

    fun finalizeCurrent(config: TrackerConfig): TrackerAction? {
        val track = current ?: return null
        val nowElapsed = elapsedClock()
        val start = segmentStartElapsedMs
        if (start != null) {
            accumulatedMs += (nowElapsed - start).coerceAtLeast(0L)
            segmentStartElapsedMs = null
        }
        val action = evaluateProgress(config, forceUpdate = true)
        current = null
        accumulatedMs = 0L
        recordedEventId = null
        lastPersistedMs = 0L
        lastPersistedStatus = null
        return action
    }

    fun nextWakeDelayMs(config: TrackerConfig): Long? {
        val track = current ?: return null
        if (segmentStartElapsedMs == null) return null
        val listened = currentAccumulatedMs()
        val threshold = PlaybackSessionTracker.computeThresholdMs(track.durationMs, config)
        if (recordedEventId == null && listened < threshold) {
            return (threshold - listened).coerceAtLeast(50L)
        }
        if (track.durationMs > 0L) {
            val fullAtMs = (track.durationMs * config.fullListenPercent) / 100L
            if (listened < fullAtMs) {
                return (fullAtMs - listened).coerceAtLeast(50L)
            }
        }
        return null
    }
}

package com.echowrap.app.player

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InternalPlayTrackerTest {

    private val config = TrackerConfig()
    private val bindaas = BuiltInTrackSnapshot("1", "Bindaas", "Anirudh", "Jailer", 240_000L)
    private val radhimaa = BuiltInTrackSnapshot("2", "Radhimaa", "Sai Abhyankkar", "Album", 220_000L)

    @Test
    fun doesNotRecordBeforeCrossingMinimumLength() {
        var elapsed = 0L
        val tracker = InternalPlayTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        assertNull(tracker.onTrackSelected(bindaas, isPlaying = true, config = config))
        elapsed += 12_000L // Under 30s
        assertNull(tracker.evaluateProgress(config))
        assertFalse(tracker.isThresholdReached(config))

        // Switching track early does not insert a skipped record
        assertNull(tracker.onTrackSelected(radhimaa, isPlaying = true, config = config))
    }

    @Test
    fun pausingDoesNotResetProgressAndRecordsOnceThresholdIsCrossed() {
        var elapsed = 0L
        val tracker = InternalPlayTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onTrackSelected(bindaas, isPlaying = true, config = config)
        elapsed += 20_000L
        // Pause at 0:20 (still under 0:30)
        assertNull(tracker.onPlayStateChanged(isPlaying = false, config = config))
        elapsed += 120_000L // Paused for 2 minutes

        // Resume and listen 15 more seconds -> 35s total active (>= 30s)
        assertNull(tracker.onPlayStateChanged(isPlaying = true, config = config))
        elapsed += 15_000L

        val insertAction = tracker.evaluateProgress(config)
        assertTrue(insertAction is TrackerAction.InsertPlay)
        val inserted = insertAction as TrackerAction.InsertPlay
        assertEquals(35_000L, inserted.listenedMs)
        assertEquals(PlayStatus.COUNTED, inserted.status)
        tracker.setRecordedEventId(42L)

        // Continue listening to near the end, pause, then finish -> updates SAME record to FULL
        elapsed += 180_000L // 215s total (~89.5% of 240s)
        val pauseUpdate = tracker.onPlayStateChanged(isPlaying = false, config = config)
        assertTrue(pauseUpdate is TrackerAction.UpdatePlay)
        val updated = pauseUpdate as TrackerAction.UpdatePlay
        assertEquals(42L, updated.eventId)
        assertEquals(215_000L, updated.listenedMs)
        assertEquals(PlayStatus.FULL, updated.status)

        // Resuming the last few seconds does NOT create a new 7s play
        elapsed += 5_000L
        tracker.onPlayStateChanged(isPlaying = true, config = config)
        elapsed += 25_000L
        val endAction = tracker.onTrackEnded(config)
        assertNotNull(endAction)
        val endUpdated = endAction as TrackerAction.UpdatePlay
        assertEquals(42L, endUpdated.eventId)
        assertEquals(240_000L, endUpdated.listenedMs) // Capped cleanly at song duration
        assertEquals(PlayStatus.FULL, endUpdated.status)
    }

    @Test
    fun repeatLoopStartsFreshRecordAfterFinishingPrevious() {
        var elapsed = 0L
        val tracker = InternalPlayTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onTrackSelected(radhimaa, isPlaying = true, config = config)
        elapsed += 40_000L
        val firstInsert = tracker.evaluateProgress(config) as TrackerAction.InsertPlay
        tracker.setRecordedEventId(7L)
        assertEquals(PlayStatus.COUNTED, firstInsert.status)

        elapsed += 180_000L
        val loopFinalize = tracker.onRepeatLoop(config) as TrackerAction.UpdatePlay
        assertEquals(7L, loopFinalize.eventId)
        assertEquals(220_000L, loopFinalize.listenedMs)
        assertEquals(PlayStatus.FULL, loopFinalize.status)

        // New play starts from 0
        assertFalse(tracker.isRecorded())
        assertEquals(0L, tracker.currentAccumulatedMs())
    }
}

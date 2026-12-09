package com.echowrap.app.service

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSessionTrackerTest {

    private val defaultConfig = TrackerConfig()
    private val songA = TrackMetadataSnapshot("Midnight City - MassTamilan.dev", "M83", "Hurry Up", 240_000L, null)
    private val songB = TrackMetadataSnapshot("Resonance", "Home", "Odyssey", 212_000L, null)
    private val shortInterlude = TrackMetadataSnapshot("Intro", "Artist", "Album", 30_000L, null)

    @Test
    fun doesNotRecordUnderThreshold() {
        var elapsed = 1_000L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 10_000L + elapsed })

        assertTrue(tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig).isEmpty())
        elapsed += 12_000L
        val actions = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songB, true, 0L, defaultConfig)
        assertTrue(actions.isEmpty())
    }

    @Test
    fun excludesPausedTimeAndUpdatesSameRecordUpToFull() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 20_000L
        // Pause before threshold -> nothing inserted yet
        assertTrue(tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, false, 20_000L, defaultConfig).isEmpty())
        elapsed += 300_000L // Paused for 5 min

        // Resume and listen 15 more seconds -> 35s total active
        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 20_000L, defaultConfig)
        elapsed += 15_000L
        val insertAction = tracker.evaluateThresholdTick(defaultConfig) as MonitorAction.InsertPlay
        assertEquals("Midnight City", insertAction.title)
        assertEquals(35_000L, insertAction.listenedMs)
        assertEquals(PlayStatus.COUNTED, insertAction.status)
        tracker.setRecordedEventId(99L)

        // Continue to 215s -> updates same eventId to FULL
        elapsed += 180_000L
        val finalAction = tracker.flushActiveSession(defaultConfig) as MonitorAction.UpdatePlay
        assertEquals(99L, finalAction.eventId)
        assertEquals(215_000L, finalAction.listenedMs)
        assertEquals(PlayStatus.FULL, finalAction.status)
    }

    @Test
    fun restoresSuspendedSessionAfterBriefMediaSessionDrop() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 20_000L
        // Session briefly drops while paused at 0:20
        assertNull(tracker.flushActiveSession(defaultConfig, allowResumeLater = true))

        elapsed += 60_000L // 1 minute later Huawei Music resumes same song at 0:20
        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 20_000L, defaultConfig)
        elapsed += 12_000L // +12s -> 32s total active (crosses 30s threshold!)
        val insert = tracker.evaluateThresholdTick(defaultConfig) as MonitorAction.InsertPlay
        assertEquals(32_000L, insert.listenedMs)
        assertEquals(PlayStatus.COUNTED, insert.status)
    }

    @Test
    fun recoversDurationFromPlaybackPositionWhenCallbacksThrottled() {
        var elapsed = 0L
        var wall = 10_000L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { wall })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songB, true, 0L, defaultConfig)
        // 3 minutes of real time pass while EMUI throttled intermediate elapsed updates
        wall += 190_000L
        elapsed += 37_000L
        val actions = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songB, false, 190_000L, defaultConfig)
        val insert = actions.single() as MonitorAction.InsertPlay
        assertEquals(190_000L, insert.listenedMs)
        assertEquals(PlayStatus.FULL, insert.status)
    }

    @Test
    fun usesFiftyPercentRuleForShortTracks() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", shortInterlude, true, 0L, defaultConfig)
        elapsed += 16_000L // > 50% of 30s
        val insert = tracker.flushActiveSession(defaultConfig) as MonitorAction.InsertPlay
        assertEquals(PlayStatus.COUNTED, insert.status)
    }

    @Test
    fun detectsRepeatOneLoopWhenPositionJumpsBackToStart() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 40_000L
        val firstInsert = tracker.evaluateThresholdTick(defaultConfig) as MonitorAction.InsertPlay
        assertEquals(PlayStatus.COUNTED, firstInsert.status)
        tracker.setRecordedEventId(11L)

        elapsed += 140_000L
        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 180_000L, defaultConfig)
        elapsed += 1_000L
        val loopActions = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 1_000L, defaultConfig)
        val finalizedFirst = loopActions.single() as MonitorAction.UpdatePlay
        assertEquals(11L, finalizedFirst.eventId)
        assertEquals(181_000L, finalizedFirst.listenedMs)

        elapsed += 215_000L
        val secondInsert = tracker.flushActiveSession(defaultConfig) as MonitorAction.InsertPlay
        assertEquals(PlayStatus.FULL, secondInsert.status)
    }
}

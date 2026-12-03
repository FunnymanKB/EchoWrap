package com.echowrap.app.service

import com.echowrap.app.data.db.PlayStatus
import com.echowrap.app.data.prefs.TrackerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackSessionTrackerTest {

    private val defaultConfig = TrackerConfig()
    private val songA = TrackMetadataSnapshot("Midnight City", "M83", "Hurry Up", 240_000L, null)
    private val songB = TrackMetadataSnapshot("Resonance", "Home", "Odyssey", 212_000L, null)
    private val shortInterlude = TrackMetadataSnapshot("Intro", "Artist", "Album", 30_000L, null)

    @Test
    fun ignoresTapUnderFiveSeconds() {
        var elapsed = 1_000L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 10_000L + elapsed })

        assertNull(tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig))
        elapsed += 3_000L
        val completed = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songB, true, 0L, defaultConfig)
        assertNull(completed)
    }

    @Test
    fun marksTrackUnderThresholdAsSkipped() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 12_000L
        val completed = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songB, true, 0L, defaultConfig)

        assertNotNull(completed)
        assertEquals(PlayStatus.SKIPPED, completed?.status)
        assertEquals(12_000L, completed?.listenedMs)
    }

    @Test
    fun excludesPausedTimeAndCountsAfterThreshold() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 20_000L
        // Pause for 5 minutes
        assertNull(tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, false, 20_000L, defaultConfig))
        elapsed += 300_000L
        // Resume and listen 25 more seconds -> 45s total active
        assertNull(tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 20_000L, defaultConfig))
        elapsed += 25_000L

        val completed = tracker.flushActiveSession(defaultConfig)
        assertNotNull(completed)
        assertEquals(45_000L, completed?.listenedMs)
        assertEquals(PlayStatus.COUNTED, completed?.status)
    }

    @Test
    fun marksFullListenAt85PercentOrMore() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 210_000L // 87.5% of 240s
        val completed = tracker.flushActiveSession(defaultConfig)

        assertNotNull(completed)
        assertEquals(PlayStatus.FULL, completed?.status)
    }

    @Test
    fun usesFiftyPercentRuleForShortTracks() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", shortInterlude, true, 0L, defaultConfig)
        elapsed += 16_000L // > 50% of 30s
        val completed = tracker.flushActiveSession(defaultConfig)

        assertNotNull(completed)
        assertEquals(PlayStatus.COUNTED, completed?.status)
    }

    @Test
    fun detectsRepeatOneLoopWhenPositionJumpsBackToStart() {
        var elapsed = 0L
        val tracker = PlaybackSessionTracker(elapsedClock = { elapsed }, wallClock = { 1_000L + elapsed })

        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 0L, defaultConfig)
        elapsed += 180_000L
        tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 180_000L, defaultConfig)

        // Track looped back to 0:01
        elapsed += 1_000L
        val firstLoop = tracker.onMetadataOrPlaybackUpdate("com.huawei.music", songA, true, 1_000L, defaultConfig)
        assertNotNull(firstLoop)
        assertEquals(PlayStatus.COUNTED, firstLoop?.status)

        elapsed += 215_000L
        val secondLoop = tracker.flushActiveSession(defaultConfig)
        assertNotNull(secondLoop)
        assertEquals(PlayStatus.FULL, secondLoop?.status)
    }
}

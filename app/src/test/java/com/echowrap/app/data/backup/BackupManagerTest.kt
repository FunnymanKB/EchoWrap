package com.echowrap.app.data.backup

import com.echowrap.app.data.db.PlayStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupManagerTest {

    private val now = 1_750_000_000_000L

    @Test
    fun rejectsMalformedOrFutureBackupEvents() {
        val blankTitle = BackupEvent("   ", "Artist", "", 200_000L, now - 10_000L, 60_000L, "FULL", "com.pkg")
        assertNull(BackupManager.sanitizeEvent(blankTitle, now))

        val negativeTime = BackupEvent("Song", "Artist", "", 200_000L, -5L, 60_000L, "FULL", "com.pkg")
        assertNull(BackupManager.sanitizeEvent(negativeTime, now))

        val farFuture = BackupEvent("Song", "Artist", "", 200_000L, now + 10 * 86_400_000L, 60_000L, "FULL", "com.pkg")
        assertNull(BackupManager.sanitizeEvent(farFuture, now))

        val zeroListened = BackupEvent("Song", "Artist", "", 200_000L, now - 10_000L, 0L, "FULL", "com.pkg")
        assertNull(BackupManager.sanitizeEvent(zeroListened, now))
    }

    @Test
    fun capsInflatedListenedMsAndSanitizesFields() {
        val dirty = BackupEvent(
            title = "  My\nSong\u0000Title  ",
            artist = "",
            album = "Album\r\n",
            trackDurationMs = 180_000L,
            startedAtMs = now - 5_000L,
            listenedMs = 9_999_999L,
            status = "UNKNOWN_STATUS",
            sourcePackage = "com.evil/../../pkg"
        )
        val clean = BackupManager.sanitizeEvent(dirty, now)
        assertNotNull(clean)
        assertEquals("My Song Title", clean?.title)
        assertEquals("Unknown Artist", clean?.artist)
        assertEquals(180_000L, clean?.listenedMs)
        assertEquals(PlayStatus.COUNTED, clean?.status)
        assertEquals("com.evil.pkg", clean?.sourcePackage)
    }
}

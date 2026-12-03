package com.echowrap.app.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.echowrap.app.EchoWrapApp
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.NowPlayingSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Event-driven MediaSession listener.
 * Uses zero polling, zero wake locks, and zero timers: Android wakes this service
 * only when a media session's state or metadata changes.
 */
class MediaTrackerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tracker = PlaybackSessionTracker(
        elapsedClock = { SystemClock.elapsedRealtime() },
        wallClock = { System.currentTimeMillis() }
    )
    private val trackerLock = Any()

    @Volatile
    private var currentConfig = TrackerConfig()

    private var sessionManager: MediaSessionManager? = null
    private val registeredCallbacks = mutableMapOf<MediaController, MediaController.Callback>()
    private var activeControllerPackage: String? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            syncControllers(controllers.orEmpty())
        }

    override fun onCreate() {
        super.onCreate()
        val app = application as EchoWrapApp
        scope.launch {
            app.preferences.configFlow.collectLatest { cfg ->
                val wasEnabled = currentConfig.trackingEnabled
                currentConfig = cfg
                if (wasEnabled && !cfg.trackingEnabled) {
                    val completed = synchronized(trackerLock) {
                        tracker.flushActiveSession(cfg)
                    }
                    persistCompleted(completed)
                    app.repository.updateNowPlaying(null)
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = manager
        val component = ComponentName(this, MediaTrackerService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            syncControllers(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            // Permission revoked mid-flight
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        cleanupSessions()
        val completed = synchronized(trackerLock) {
            tracker.flushActiveSession(currentConfig)
        }
        persistCompleted(completed)
        (application as EchoWrapApp).repository.updateNowPlaying(null)
    }

    override fun onDestroy() {
        cleanupSessions()
        val completed = synchronized(trackerLock) {
            tracker.flushActiveSession(currentConfig)
        }
        persistCompleted(completed)
        scope.cancel()
        super.onDestroy()
    }

    private fun cleanupSessions() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        synchronized(registeredCallbacks) {
            registeredCallbacks.forEach { (controller, callback) ->
                try {
                    controller.unregisterCallback(callback)
                } catch (_: Exception) {
                }
            }
            registeredCallbacks.clear()
        }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val activeSet = controllers.toSet()

        synchronized(registeredCallbacks) {
            val iterator = registeredCallbacks.entries.iterator()
            while (iterator.hasNext()) {
                val (controller, callback) = iterator.next()
                if (controller !in activeSet) {
                    try {
                        controller.unregisterCallback(callback)
                    } catch (_: Exception) {
                    }
                    iterator.remove()
                }
            }

            for (controller in controllers) {
                if (controller !in registeredCallbacks) {
                    val callback = createControllerCallback(controller)
                    registeredCallbacks[controller] = callback
                    controller.registerCallback(callback)
                    handleControllerEvent(controller)
                }
            }
        }

        // If the currently tracked player disappeared completely, flush its session
        val currentPkg = activeControllerPackage
        if (currentPkg != null && controllers.none { it.packageName == currentPkg }) {
            val completed = synchronized(trackerLock) {
                tracker.flushActiveSession(currentConfig)
            }
            persistCompleted(completed)
            activeControllerPackage = null
            (application as EchoWrapApp).repository.updateNowPlaying(null)
        }
    }

    private fun createControllerCallback(controller: MediaController): MediaController.Callback {
        return object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                handleControllerEvent(controller)
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                handleControllerEvent(controller)
            }

            override fun onSessionDestroyed() {
                val pkg = controller.packageName
                if (pkg == activeControllerPackage) {
                    val completed = synchronized(trackerLock) {
                        tracker.flushActiveSession(currentConfig)
                    }
                    persistCompleted(completed)
                    activeControllerPackage = null
                    (application as EchoWrapApp).repository.updateNowPlaying(null)
                }
            }
        }
    }

    private fun handleControllerEvent(controller: MediaController) {
        val pkg = controller.packageName ?: return
        val app = application as EchoWrapApp
        val cfg = currentConfig

        // Record package name once so user can toggle any player in Settings
        if (pkg !in cfg.discoveredPackages) {
            scope.launch { app.preferences.recordDiscoveredPackage(pkg) }
        }

        // Fast-path skip for blocked/unwhitelisted apps (allocates nothing)
        if (!cfg.shouldTrackPackage(pkg)) {
            return
        }

        val state = controller.playbackState
        val rawState = state?.state ?: PlaybackState.STATE_NONE
        val isPlaying = rawState == PlaybackState.STATE_PLAYING
        val isStopped = rawState == PlaybackState.STATE_STOPPED || rawState == PlaybackState.STATE_NONE
        val positionMs = state?.position ?: 0L
        val meta = controller.metadata

        // If another non-playing idle controller fires while our active player is playing, ignore it
        if (!isPlaying && activeControllerPackage != null && activeControllerPackage != pkg) {
            return
        }

        if (isStopped && activeControllerPackage == pkg) {
            val completed = synchronized(trackerLock) {
                tracker.flushActiveSession(cfg)
            }
            persistCompleted(completed)
            activeControllerPackage = null
            app.repository.updateNowPlaying(null)
            return
        }

        val snapshot = meta?.let { extractSnapshot(it, app) }
        if (isPlaying && snapshot != null && snapshot.title.isNotBlank()) {
            activeControllerPackage = pkg
        }

        val completed = synchronized(trackerLock) {
            tracker.onMetadataOrPlaybackUpdate(
                sourcePackage = pkg,
                metadata = snapshot,
                isPlaying = isPlaying,
                positionMs = positionMs,
                config = cfg
            )
        }
        persistCompleted(completed)

        if (snapshot != null && snapshot.title.isNotBlank()) {
            app.repository.updateNowPlaying(
                NowPlayingSnapshot(
                    title = snapshot.title,
                    artist = snapshot.artist.ifBlank { "Unknown Artist" },
                    album = snapshot.album,
                    sourcePackage = pkg,
                    isPlaying = isPlaying,
                    artPath = snapshot.artPath,
                    durationMs = snapshot.durationMs
                )
            )
        } else if (!isPlaying && activeControllerPackage == pkg) {
            app.repository.updateNowPlaying(null)
        }
    }

    private fun extractSnapshot(meta: MediaMetadata, app: EchoWrapApp): TrackMetadataSnapshot {
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_AUTHOR)
            ?: ""
        val album = meta.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)

        val bitmap = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val artPath = if (title.isNotBlank() && bitmap != null) {
            app.repository.cacheArtwork(
                artist = artist.ifBlank { "Unknown Artist" },
                album = album,
                title = title,
                bitmap = bitmap
            )
        } else {
            null
        }

        return TrackMetadataSnapshot(
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artPath = artPath
        )
    }

    private fun persistCompleted(completed: CompletedPlay?) {
        if (completed == null) return
        val app = application as EchoWrapApp
        scope.launch {
            app.repository.recordPlay(
                title = completed.title,
                artist = completed.artist,
                album = completed.album,
                durationMs = completed.durationMs,
                artPath = completed.artPath,
                startedAtMs = completed.startedAtMs,
                listenedMs = completed.listenedMs,
                status = completed.status,
                sourcePackage = completed.sourcePackage
            )
        }
    }
}

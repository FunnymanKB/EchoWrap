package com.echowrap.app.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import com.echowrap.app.EchoWrapApp
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.NowPlayingSnapshot
import com.echowrap.app.data.repo.TrackingRepository
import com.echowrap.app.util.ArtCache
import com.echowrap.app.util.TagCleaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Event-driven MediaSession listener.
 * Uses zero polling loops: Android wakes this service only on MediaSession events,
 * and a single cancellable coroutine wakes once at the threshold/full-listen boundary while playing.
 */
class MediaTrackerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dbMutex = Mutex()
    private val tracker = PlaybackSessionTracker(
        elapsedClock = { SystemClock.elapsedRealtime() },
        wallClock = { System.currentTimeMillis() }
    )
    private val trackerLock = Any()

    @Volatile
    private var currentConfig = TrackerConfig()

    private var sessionManager: MediaSessionManager? = null
    private val registeredCallbacks =
        mutableMapOf<MediaSession.Token, Pair<MediaController, MediaController.Callback>>()
    private var activeControllerPackage: String? = null
    private var thresholdJob: Job? = null

    private var lastMetaKey: String? = null
    private var lastMetaAlbum: String? = null
    private var lastArtSignature: Long? = null
    private var rejectedCarryOverSig: Long? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            syncControllers(controllers.orEmpty())
        }

    override fun onCreate() {
        super.onCreate()
        val app = application as EchoWrapApp
        scope.launch {
            app.repository.migrateLegacyArtIfNeeded()
        }
        scope.launch {
            app.preferences.configFlow.collectLatest { cfg ->
                val wasEnabled = currentConfig.trackingEnabled
                currentConfig = cfg
                if (wasEnabled && !cfg.trackingEnabled) {
                    thresholdJob?.cancel()
                    val action = synchronized(trackerLock) {
                        tracker.flushActiveSession(cfg, allowResumeLater = false)
                    }
                    dispatchAction(action)
                    app.repository.updateNowPlaying(null)
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        sessionManager = manager
        val component = ComponentName(this, MediaTrackerService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            syncControllers(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            _isConnected.value = false
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        thresholdJob?.cancel()
        cleanupSessions()
        val action = synchronized(trackerLock) {
            tracker.flushActiveSession(currentConfig, allowResumeLater = true)
        }
        dispatchAction(action)
        (application as EchoWrapApp).repository.updateNowPlaying(null)
    }

    override fun onDestroy() {
        _isConnected.value = false
        thresholdJob?.cancel()
        cleanupSessions()
        val action = synchronized(trackerLock) {
            tracker.flushActiveSession(currentConfig, allowResumeLater = true)
        }
        dispatchAction(action)
        scope.cancel()
        super.onDestroy()
    }

    private fun cleanupSessions() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        synchronized(registeredCallbacks) {
            registeredCallbacks.values.forEach { (controller, callback) ->
                try {
                    controller.unregisterCallback(callback)
                } catch (_: Exception) {
                }
            }
            registeredCallbacks.clear()
        }
    }

    private fun syncControllers(controllers: List<MediaController>) {
        val activeTokens = controllers.associateBy { it.sessionToken }

        synchronized(registeredCallbacks) {
            val iterator = registeredCallbacks.entries.iterator()
            while (iterator.hasNext()) {
                val (token, pair) = iterator.next()
                if (token !in activeTokens) {
                    try {
                        pair.first.unregisterCallback(pair.second)
                    } catch (_: Exception) {
                    }
                    iterator.remove()
                }
            }

            for (controller in controllers) {
                val token = controller.sessionToken
                if (token !in registeredCallbacks) {
                    val callback = createControllerCallback(controller)
                    registeredCallbacks[token] = controller to callback
                    runCatching { controller.registerCallback(callback) }
                }
                handleControllerEvent(controller)
            }
        }

        val currentPkg = activeControllerPackage
        if (currentPkg != null && controllers.none { it.packageName == currentPkg }) {
            thresholdJob?.cancel()
            val action = synchronized(trackerLock) {
                tracker.flushActiveSession(currentConfig, allowResumeLater = true)
            }
            dispatchAction(action)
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
                    thresholdJob?.cancel()
                    val action = synchronized(trackerLock) {
                        tracker.flushActiveSession(currentConfig, allowResumeLater = true)
                    }
                    dispatchAction(action)
                    activeControllerPackage = null
                    (application as EchoWrapApp).repository.updateNowPlaying(null)
                }
            }
        }
    }

    private fun handleControllerEvent(controller: MediaController) {
        val pkg = controller.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val app = application as EchoWrapApp
        val cfg = currentConfig

        if (pkg !in cfg.discoveredPackages) {
            scope.launch { app.preferences.recordDiscoveredPackage(pkg) }
        }
        if (!cfg.shouldTrackPackage(pkg)) {
            return
        }

        val state = runCatching { controller.playbackState }.getOrNull()
        val rawState = state?.state ?: PlaybackState.STATE_NONE
        val speed = state?.playbackSpeed ?: 1f
        val isPlaying = rawState == PlaybackState.STATE_PLAYING && speed > 0f
        val isStopped = rawState == PlaybackState.STATE_STOPPED || rawState == PlaybackState.STATE_NONE
        val positionMs = state?.position ?: 0L
        val meta = runCatching { controller.metadata }.getOrNull()

        if (!isPlaying && activeControllerPackage != null && activeControllerPackage != pkg) {
            return
        }

        if (isStopped && activeControllerPackage == pkg) {
            thresholdJob?.cancel()
            val action = synchronized(trackerLock) {
                tracker.flushActiveSession(cfg, allowResumeLater = true)
            }
            dispatchAction(action)
            activeControllerPackage = null
            app.repository.updateNowPlaying(null)
            return
        }

        val snapshot = meta?.let { extractSnapshot(pkg, it, app) }
        if (snapshot != null && isBrowserNoise(pkg, snapshot)) {
            return
        }

        if (isPlaying && snapshot != null && snapshot.title.isNotBlank()) {
            activeControllerPackage = pkg
        }

        val actions = synchronized(trackerLock) {
            tracker.onMetadataOrPlaybackUpdate(
                sourcePackage = pkg,
                metadata = snapshot,
                isPlaying = isPlaying,
                positionMs = positionMs,
                config = cfg
            )
        }
        actions.forEach { dispatchAction(it) }
        rescheduleThresholdWake()
        publishNowPlaying(app, snapshot, pkg, isPlaying)
    }

    private fun rescheduleThresholdWake() {
        thresholdJob?.cancel()
        val delayMs = synchronized(trackerLock) {
            tracker.nextWakeDelayMs(currentConfig)
        } ?: return

        thresholdJob = scope.launch {
            delay(delayMs)
            val action = synchronized(trackerLock) {
                tracker.evaluateThresholdTick(currentConfig)
            }
            dispatchAction(action)
            rescheduleThresholdWake()
        }
    }

    private fun publishNowPlaying(
        app: EchoWrapApp,
        snapshot: TrackMetadataSnapshot?,
        pkg: String,
        isPlaying: Boolean
    ) {
        val progress = synchronized(trackerLock) {
            tracker.currentProgressSnapshot(currentConfig)
        }
        if (progress != null) {
            app.repository.updateNowPlaying(
                NowPlayingSnapshot(
                    title = progress.title,
                    artist = progress.artist,
                    album = progress.album,
                    sourcePackage = progress.sourcePackage,
                    isPlaying = progress.isPlaying,
                    artPath = progress.artPath,
                    durationMs = progress.durationMs,
                    accumulatedMs = progress.accumulatedMs,
                    thresholdMs = progress.thresholdMs,
                    isRecorded = progress.isRecorded,
                    isFullListen = progress.isFullListen
                )
            )
        } else if (snapshot != null && snapshot.title.isNotBlank()) {
            app.repository.updateNowPlaying(
                NowPlayingSnapshot(
                    title = TagCleaner.cleanTitle(snapshot.title),
                    artist = TagCleaner.cleanArtist(snapshot.artist),
                    album = TagCleaner.cleanAlbum(snapshot.album),
                    sourcePackage = pkg,
                    isPlaying = isPlaying,
                    artPath = snapshot.artPath,
                    durationMs = snapshot.durationMs,
                    thresholdMs = PlaybackSessionTracker.computeThresholdMs(snapshot.durationMs, currentConfig)
                )
            )
        } else if (!isPlaying && activeControllerPackage == pkg) {
            app.repository.updateNowPlaying(null)
        }
    }

    private fun extractSnapshot(
        pkg: String,
        meta: MediaMetadata,
        app: EchoWrapApp
    ): TrackMetadataSnapshot {
        val rawTitle = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val rawArtist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_AUTHOR)
            ?: ""
        val rawAlbum = meta.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)

        val title = TagCleaner.cleanTitle(rawTitle)
        val artist = TagCleaner.cleanArtist(rawArtist)
        val album = TagCleaner.cleanAlbum(rawAlbum)
        val trackKey = if (title.isNotBlank()) TrackingRepository.buildTrackKey(artist, title) else ""

        val bitmap = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        val isNewTrack = trackKey.isNotBlank() && trackKey != lastMetaKey
        val sameAlbum = album.isNotBlank() && album.equals(lastMetaAlbum, ignoreCase = true)
        if (isNewTrack) {
            rejectedCarryOverSig = if (!sameAlbum) lastArtSignature else null
            lastMetaKey = trackKey
            lastMetaAlbum = album
        }

        var artPath: String? = null
        if (title.isNotBlank() && bitmap != null) {
            val sig = ArtCache.computeSignature(bitmap)
            val isStaleCarryOver = sig != null && sig == rejectedCarryOverSig

            if (!isStaleCarryOver) {
                val shouldOverwrite = !isNewTrack && sig != null && sig != lastArtSignature
                artPath = app.repository.cacheArtwork(
                    artist = artist,
                    album = album,
                    title = title,
                    bitmap = bitmap,
                    overwrite = shouldOverwrite
                )
                if (shouldOverwrite && artPath != null) {
                    scope.launch {
                        app.repository.updateTrackArtwork(artist, title, artPath)
                    }
                }
                if (sig != null) {
                    rejectedCarryOverSig = null
                    lastArtSignature = sig
                }
            }
        }

        return TrackMetadataSnapshot(
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artPath = artPath
        )
    }

    private fun isBrowserNoise(pkg: String, snapshot: TrackMetadataSnapshot): Boolean {
        val isBrowser = pkg in BROWSER_PACKAGES || pkg.contains("browser")
        if (!isBrowser) return false
        val titleLower = snapshot.title.trim().lowercase()
        val artistLower = snapshot.artist.trim().lowercase()
        if (titleLower.startsWith("spotify – web player") ||
            titleLower.startsWith("spotify - web player")
        ) {
            return true
        }
        return Regex("^[a-z0-9.-]+\\.[a-z]{2,}$").matches(artistLower) ||
            artistLower.startsWith("http://") ||
            artistLower.startsWith("https://")
    }

    private fun dispatchAction(action: MonitorAction?) {
        if (action == null) return
        val app = application as EchoWrapApp
        val cfg = currentConfig
        scope.launch {
            dbMutex.withLock {
                when (action) {
                    is MonitorAction.InsertPlay -> {
                        val id = app.repository.insertTrackedPlay(
                            title = action.title,
                            artist = action.artist,
                            album = action.album,
                            durationMs = action.durationMs,
                            artPath = action.artPath,
                            startedAtMs = action.startedAtMs,
                            listenedMs = action.listenedMs,
                            status = action.status,
                            sourcePackage = action.sourcePackage,
                            config = cfg
                        )
                        if (id != null) {
                            synchronized(trackerLock) {
                                tracker.setRecordedEventId(id)
                            }
                        }
                    }
                    is MonitorAction.UpdatePlay -> {
                        app.repository.updateTrackedPlayProgress(
                            eventId = action.eventId,
                            listenedMs = action.listenedMs,
                            durationMs = action.durationMs,
                            status = action.status
                        )
                    }
                }
            }
            val progress = synchronized(trackerLock) {
                tracker.currentProgressSnapshot(cfg)
            }
            if (progress != null) {
                app.repository.updateNowPlaying(
                    NowPlayingSnapshot(
                        title = progress.title,
                        artist = progress.artist,
                        album = progress.album,
                        sourcePackage = progress.sourcePackage,
                        isPlaying = progress.isPlaying,
                        artPath = progress.artPath,
                        durationMs = progress.durationMs,
                        accumulatedMs = progress.accumulatedMs,
                        thresholdMs = progress.thresholdMs,
                        isRecorded = progress.isRecorded,
                        isFullListen = progress.isFullListen
                    )
                )
            }
        }
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun requestServiceRebind(context: Context) {
            runCatching {
                requestRebind(ComponentName(context, MediaTrackerService::class.java))
            }
        }

        private val BROWSER_PACKAGES = setOf(
            "com.brave.browser",
            "com.android.chrome",
            "com.huawei.browser",
            "org.mozilla.firefox",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.sec.android.app.sbrowser"
        )
    }
}

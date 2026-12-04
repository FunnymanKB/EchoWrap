package com.echowrap.app.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.echowrap.app.EchoWrapApp
import com.echowrap.app.MainActivity
import com.echowrap.app.R
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.service.PlaybackSessionTracker
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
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

@Immutable
data class BuiltInPlayerState(
    val songId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtUri: Uri? = null,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val accumulatedListenedMs: Long = 0L,
    val thresholdMs: Long = 30_000L,
    val isRecorded: Boolean = false,
    val isFullListen: Boolean = false
)

class EchoPlayerService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dbMutex = Mutex()
    private val tracker = InternalPlayTracker(
        elapsedClock = { SystemClock.elapsedRealtime() },
        wallClock = { System.currentTimeMillis() }
    )

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var thresholdJob: Job? = null
    private var trackJustEnded = false

    @Volatile
    private var currentConfig = TrackerConfig()

    private val stopSessionCommand = SessionCommand(ACTION_STOP_PLAYBACK, Bundle.EMPTY)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val app = application as EchoWrapApp

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply { setSmallIcon(R.drawable.ic_stat_echowrap) }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(playerListener)
        player = exoPlayer

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        @Suppress("DEPRECATION")
        val stopButton = CommandButton.Builder()
            .setDisplayName("Stop")
            .setSessionCommand(stopSessionCommand)
            .setIconResId(R.drawable.ic_stop_playback)
            .build()

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(pendingIntent)
            .setCallback(sessionCallback)
            .setCustomLayout(listOf(stopButton))
            .build()

        scope.launch {
            app.preferences.configFlow.collectLatest { cfg ->
                currentConfig = cfg
                publishPlayerState()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in background with notification & lock-screen controls if music is active
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        thresholdJob?.cancel()
        val finalAction = tracker.finalizeCurrent(currentConfig)
        if (finalAction != null) {
            val app = application as EchoWrapApp
            CoroutineScope(Dispatchers.IO).launch {
                executeTrackerAction(app, finalAction)
            }
        }
        _playerState.value = BuiltInPlayerState()
        mediaSession?.run {
            player.removeListener(playerListener)
            player.release()
            release()
        }
        mediaSession = null
        player = null
        scope.cancel()
        super.onDestroy()
    }

    private val sessionCallback = object : MediaSession.Callback {
        @OptIn(UnstableApi::class)
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val isTrusted = controller.packageName == packageName ||
                controller.uid == Process.myUid() ||
                controller.uid == Process.SYSTEM_UID ||
                session.isMediaNotificationController(controller) ||
                controller.packageName in TRUSTED_SYSTEM_CONTROLLERS
            if (!isTrusted) {
                return MediaSession.ConnectionResult.reject()
            }
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(stopSessionCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_STOP_PLAYBACK) {
                stopAndDismissPlayback()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    private fun stopAndDismissPlayback() {
        thresholdJob?.cancel()
        val finalAction = tracker.finalizeCurrent(currentConfig)
        dispatchAction(finalAction)
        player?.let { p ->
            p.pause()
            p.stop()
            p.clearMediaItems()
        }
        _playerState.value = BuiltInPlayerState()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player ?: return
            trackJustEnded = false
            if (mediaItem == null) {
                val finalized = tracker.finalizeCurrent(currentConfig)
                dispatchAction(finalized)
                publishPlayerState()
                return
            }

            val snapshot = mediaItem.toSnapshot(p.duration)
            val action = if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                tracker.onRepeatLoop(currentConfig)
            } else {
                tracker.onTrackSelected(snapshot, p.isPlaying, currentConfig)
            }
            dispatchAction(action)
            cacheExtrasForCurrent(mediaItem, snapshot)
            rescheduleThresholdWake()
            publishPlayerState()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = player ?: return
            val action = if (isPlaying && trackJustEnded) {
                trackJustEnded = false
                tracker.onRepeatLoop(currentConfig)
            } else {
                tracker.onPlayStateChanged(isPlaying, currentConfig)
            }
            dispatchAction(action)
            rescheduleThresholdWake()
            publishPlayerState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            val item = p.currentMediaItem
            if (playbackState == Player.STATE_READY && item != null) {
                if (p.duration != C.TIME_UNSET && p.duration > 0L) {
                    tracker.updateDurationIfMissing(p.duration)
                }
                if (!tracker.hasActiveTrack() && p.isPlaying) {
                    val snap = item.toSnapshot(p.duration)
                    val action = tracker.onTrackSelected(snap, true, currentConfig)
                    dispatchAction(action)
                    cacheExtrasForCurrent(item, snap)
                }
                rescheduleThresholdWake()
            } else if (playbackState == Player.STATE_ENDED) {
                trackJustEnded = true
                val action = tracker.onTrackEnded(currentConfig)
                dispatchAction(action)
                thresholdJob?.cancel()
            }
            publishPlayerState()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            publishPlayerState()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            publishPlayerState()
        }
    }

    private fun rescheduleThresholdWake() {
        thresholdJob?.cancel()
        val delayMs = tracker.nextWakeDelayMs(currentConfig) ?: return
        thresholdJob = scope.launch {
            delay(delayMs)
            val action = tracker.evaluateProgress(currentConfig, forceUpdate = true)
            dispatchAction(action)
            publishPlayerState()
            rescheduleThresholdWake()
        }
    }

    private fun cacheExtrasForCurrent(mediaItem: MediaItem, snapshot: BuiltInTrackSnapshot) {
        val uri = mediaItem.localConfiguration?.uri ?: return
        val extrasBundle = mediaItem.mediaMetadata.extras
        val initialGenre = extrasBundle?.getString(EXTRA_GENRE).orEmpty()
        val initialYear = extrasBundle?.getInt(EXTRA_RELEASE_YEAR) ?: 0
        val app = application as EchoWrapApp
        scope.launch(Dispatchers.IO) {
            val extracted = app.localMusicRepository.extractExtrasForSong(
                contentUri = uri,
                artist = snapshot.artist,
                album = snapshot.album,
                title = snapshot.title,
                existingGenre = initialGenre,
                existingYear = initialYear
            )
            tracker.updateArtPath(extracted.artPath)
            if (extracted.artPath != null) {
                app.repository.updateTrackArtwork(snapshot.artist, snapshot.title, extracted.artPath)
            }
            if (extracted.genre.isNotBlank() || extracted.releaseYear > 0) {
                app.repository.enrichAudioTags(
                    artist = snapshot.artist,
                    title = snapshot.title,
                    genre = extracted.genre,
                    releaseYear = extracted.releaseYear
                )
            }
        }
    }

    private fun dispatchAction(action: TrackerAction?) {
        if (action == null) return
        val app = application as EchoWrapApp
        scope.launch(Dispatchers.IO) {
            executeTrackerAction(app, action)
            publishPlayerState()
        }
    }

    private suspend fun executeTrackerAction(app: EchoWrapApp, action: TrackerAction) {
        dbMutex.withLock {
            when (action) {
                is TrackerAction.InsertPlay -> {
                    val id = app.repository.insertBuiltInPlay(
                        title = action.snapshot.title,
                        artist = action.snapshot.artist,
                        album = action.snapshot.album,
                        durationMs = action.snapshot.durationMs,
                        artPath = action.snapshot.artPath,
                        startedAtMs = action.startedAtMs,
                        listenedMs = action.listenedMs,
                        status = action.status
                    )
                    if (id != null) {
                        tracker.setRecordedEventId(id)
                    }
                }
                is TrackerAction.UpdatePlay -> {
                    app.repository.updateBuiltInPlayProgress(
                        eventId = action.eventId,
                        listenedMs = action.listenedMs,
                        durationMs = action.durationMs,
                        status = action.status
                    )
                }
            }
        }
    }

    private fun publishPlayerState() {
        val p = player ?: return
        val item = p.currentMediaItem
        if (item == null) {
            _playerState.value = BuiltInPlayerState()
            return
        }
        val meta = item.mediaMetadata
        val extras = meta.extras
        val songId = extras?.getLong(EXTRA_SONG_ID)
        val durationMs = extras?.getLong(EXTRA_DURATION_MS)?.takeIf { it > 0L }
            ?: p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: 0L
        val accumulated = tracker.currentAccumulatedMs()
        val threshold = PlaybackSessionTracker.computeThresholdMs(durationMs, currentConfig)
        val isFull = durationMs > 0L && (accumulated * 100L / durationMs) >= currentConfig.fullListenPercent

        _playerState.value = BuiltInPlayerState(
            songId = songId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            album = meta.albumTitle?.toString().orEmpty(),
            albumArtUri = meta.artworkUri,
            durationMs = durationMs,
            isPlaying = p.isPlaying,
            shuffleEnabled = p.shuffleModeEnabled,
            repeatMode = p.repeatMode,
            accumulatedListenedMs = accumulated,
            thresholdMs = threshold,
            isRecorded = tracker.isRecorded(),
            isFullListen = tracker.isRecorded() && isFull
        )
    }

    private fun MediaItem.toSnapshot(exoDuration: Long): BuiltInTrackSnapshot {
        val meta = mediaMetadata
        val extras = meta.extras
        val durationMs = extras?.getLong(EXTRA_DURATION_MS)?.takeIf { it > 0L }
            ?: exoDuration.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: 0L
        return BuiltInTrackSnapshot(
            songId = mediaId,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            album = meta.albumTitle?.toString().orEmpty(),
            durationMs = durationMs
        )
    }

    companion object {
        const val EXTRA_SONG_ID = "song_id"
        const val EXTRA_DURATION_MS = "duration_ms"
        const val EXTRA_GENRE = "song_genre"
        const val EXTRA_RELEASE_YEAR = "song_year"
        const val ACTION_STOP_PLAYBACK = "com.echowrap.app.ACTION_STOP_PLAYBACK"

        private val TRUSTED_SYSTEM_CONTROLLERS = setOf(
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.bluetooth",
            "com.huawei.systemui",
            "android"
        )

        private val _playerState = MutableStateFlow(BuiltInPlayerState())
        val playerState: StateFlow<BuiltInPlayerState> = _playerState.asStateFlow()

        fun LocalSong.toMediaItem(): MediaItem {
            val extras = Bundle().apply {
                putLong(EXTRA_SONG_ID, id)
                putLong(EXTRA_DURATION_MS, durationMs)
                putString(EXTRA_GENRE, genre)
                putInt(EXTRA_RELEASE_YEAR, releaseYear)
            }
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(albumArtUri)
                .setExtras(extras)
                .build()

            return MediaItem.Builder()
                .setMediaId(id.toString())
                .setUri(contentUri)
                .setMediaMetadata(metadata)
                .build()
        }
    }
}

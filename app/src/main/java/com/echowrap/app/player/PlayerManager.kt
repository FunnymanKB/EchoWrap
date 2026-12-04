package com.echowrap.app.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.echowrap.app.player.EchoPlayerService.Companion.toMediaItem
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.StateFlow

/**
 * Lightweight client wrapper around Media3's MediaController for EchoPlayerService.
 */
class PlayerManager(private val context: Context) {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    val playerState: StateFlow<BuiltInPlayerState> = EchoPlayerService.playerState

    fun connect(onConnected: (() -> Unit)? = null) {
        if (controller != null) {
            onConnected?.invoke()
            return
        }
        if (controllerFuture != null) return

        val token = SessionToken(context, ComponentName(context, EchoPlayerService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching {
                    controller = future.get()
                    onConnected?.invoke()
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun playQueue(songs: List<LocalSong>, startIndex: Int, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        withController { ctrl ->
            val mediaItems = songs.map { it.toMediaItem() }
            ctrl.shuffleModeEnabled = shuffle
            ctrl.setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), 0L)
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun togglePlayPause() {
        withController { ctrl ->
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }
    }

    fun stopPlayback() {
        withController { ctrl ->
            ctrl.sendCustomCommand(
                SessionCommand(EchoPlayerService.ACTION_STOP_PLAYBACK, Bundle.EMPTY),
                Bundle.EMPTY
            )
        }
    }

    fun seekTo(positionMs: Long) {
        withController { ctrl ->
            ctrl.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    fun skipNext() {
        withController { ctrl ->
            if (ctrl.hasNextMediaItem()) ctrl.seekToNextMediaItem()
        }
    }

    fun skipPrevious() {
        withController { ctrl ->
            if (ctrl.currentPosition > 3_000L || !ctrl.hasPreviousMediaItem()) {
                ctrl.seekTo(0L)
            } else {
                ctrl.seekToPreviousMediaItem()
            }
        }
    }

    fun toggleShuffle() {
        withController { ctrl ->
            ctrl.shuffleModeEnabled = !ctrl.shuffleModeEnabled
        }
    }

    fun cycleRepeatMode() {
        withController { ctrl ->
            ctrl.repeatMode = when (ctrl.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun currentPositionMs(): Long = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun release() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    private fun withController(block: (MediaController) -> Unit) {
        val current = controller
        if (current != null) {
            block(current)
        } else {
            connect { controller?.let(block) }
        }
    }
}

@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.fossify.gallery.helpers

import android.content.Context
import android.net.Uri
import android.view.SurfaceView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource

object SharedExoPlayerHolder {
    private var currentPlayer: ExoPlayer? = null
    private var currentOwner: Any? = null
    private var currentListener: Player.Listener? = null
    private var currentSurfaceView: SurfaceView? = null
    private var currentEvictionCallback: (() -> Unit)? = null

    fun buildLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                EXOPLAYER_MIN_BUFFER_MS,
                EXOPLAYER_MAX_BUFFER_MS,
                EXOPLAYER_PLAYBACK_BUFFER_MS,
                EXOPLAYER_REBUFFER_MS
            )
            .setTargetBufferBytes(EXOPLAYER_TARGET_BUFFER_BYTES)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    fun buildMediaSource(context: Context, uri: Uri): MediaSource {
        val dataSourceFactory = DefaultDataSource.Factory(context.applicationContext)
        return ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(uri))
    }

    fun acquire(context: Context, owner: Any, onEvicted: (() -> Unit)? = null): ExoPlayer {
        val existingOwner = currentOwner
        if (currentPlayer != null && existingOwner === owner) {
            currentEvictionCallback = onEvicted
            return currentPlayer!!
        }
        val evicted = currentEvictionCallback
        releaseAll()
        evicted?.invoke()

        val appContext = context.applicationContext
        val dataSourceFactory = DefaultDataSource.Factory(appContext)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setSeekParameters(SeekParameters.EXACT)
            .setLoadControl(buildLoadControl())
            .build()
            .apply {
                setAudioAttributes(audioAttributes, false)
            }

        currentPlayer = player
        currentOwner = owner
        currentEvictionCallback = onEvicted
        return player
    }

    fun attachListener(owner: Any, listener: Player.Listener) {
        if (currentOwner !== owner) {
            return
        }
        val player = currentPlayer ?: return
        currentListener?.let { player.removeListener(it) }
        currentListener = listener
        player.addListener(listener)
    }

    fun attachSurfaceView(owner: Any, surfaceView: SurfaceView) {
        if (currentOwner !== owner) {
            return
        }
        currentSurfaceView = surfaceView
        currentPlayer?.setVideoSurfaceView(surfaceView)
    }

    fun clearSurfaceView(owner: Any, surfaceView: SurfaceView) {
        if (currentOwner !== owner) {
            return
        }
        currentPlayer?.clearVideoSurfaceView(surfaceView)
        if (currentSurfaceView === surfaceView) {
            currentSurfaceView = null
        }
    }

    fun release(owner: Any) {
        if (currentOwner !== owner) {
            return
        }
        releaseAll()
    }

    fun releaseAll() {
        val player = currentPlayer
        val listener = currentListener
        val surfaceView = currentSurfaceView
        currentPlayer = null
        currentOwner = null
        currentListener = null
        currentSurfaceView = null
        currentEvictionCallback = null

        if (player != null) {
            listener?.let { player.removeListener(it) }
            surfaceView?.let { player.clearVideoSurfaceView(it) }
            player.stop()
            player.release()
        }
    }
}

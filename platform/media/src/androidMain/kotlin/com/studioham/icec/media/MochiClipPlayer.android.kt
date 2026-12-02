package com.studioham.icec.media

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
actual fun MochiClipPlayer(
    playback: MochiClipPlayback,
    modifier: Modifier,
) {
    val playing = playback.state.isPlaying
    key(playback) {
        AndroidView(
            factory = { LocalMochiVideoView(it, playback) },
            modifier = modifier,
            onReset = null,
            onRelease = { playback.detach(it.release) },
            update = { it.setPlaying(playing) },
        )
    }
}

private class LocalMochiVideoView(
    context: Context,
    private val playback: MochiClipPlayback,
) : TextureView(context),
    TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var released = false
    private var requestedPlaying = false
    private var replay = false
    private val reportPosition =
        object : Runnable {
            override fun run() {
                val media = player ?: return
                if (!prepared || !requestedPlaying) return
                playback.positionChanged(media.currentPosition.toLong())
                postDelayed(this, 250)
            }
        }
    val release: () -> Unit = {
        released = true
        surfaceTextureListener = null
        releaseSurfacePlayer()
    }

    init {
        if (playback.attach(release)) surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        if (released) return
        val output = Surface(texture)
        surface = output
        try {
            val media = MediaPlayer()
            player = media
            media.setSurface(output)
            media.setDataSource(playback.path)
            media.setOnPreparedListener {
                prepared = true
                media.setVolume(0f, 0f)
                fitVideo(media)
                val position = playback.state.positionMillis
                playback.prepared(media.duration.toLong())
                // A prepared seek displays a frame without starting playback.
                media.seekTo(position.toInt())
                if (requestedPlaying) startPlayback(media)
            }
            media.setOnVideoSizeChangedListener { _, _, _ -> fitVideo(media) }
            media.setOnErrorListener { _, _, _ ->
                failPlayback()
                true
            }
            media.setOnCompletionListener {
                replay = true
                removeCallbacks(reportPosition)
                playback.ended()
            }
            media.prepareAsync()
        } catch (_: Exception) {
            failPlayback()
        }
    }

    override fun onSurfaceTextureSizeChanged(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
    ) {
        player?.let { fitVideo(it) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        releaseSurfacePlayer()
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    fun setPlaying(playing: Boolean) {
        if (released || requestedPlaying == playing) return
        requestedPlaying = playing
        val media = player ?: return
        if (!prepared) return
        if (playing) {
            startPlayback(media)
        } else {
            removeCallbacks(reportPosition)
            if (!replay) media.pause()
            playback.positionChanged(media.currentPosition.toLong())
        }
    }

    private fun startPlayback(media: MediaPlayer) {
        if (replay) {
            media.seekTo(0)
            replay = false
        }
        media.start()
        post(reportPosition)
    }

    private fun fitVideo(media: MediaPlayer) {
        if (!prepared || media.videoWidth <= 0 || media.videoHeight <= 0 || width <= 0 || height <= 0) return
        val ratio = (media.videoWidth.toFloat() / media.videoHeight) / (width.toFloat() / height)
        val matrix = Matrix().apply { setScale(minOf(1f, ratio), minOf(1f, 1f / ratio), width / 2f, height / 2f) }
        setTransform(matrix)
    }

    private fun failPlayback() {
        releaseSurfacePlayer()
        playback.failed()
    }

    private fun releaseSurfacePlayer() {
        prepared = false
        removeCallbacks(reportPosition)
        val media = player
        player = null
        try {
            // release() is valid even while the asynchronous prepare is pending.
            media?.release()
        } finally {
            surface?.release()
            surface = null
        }
    }
}

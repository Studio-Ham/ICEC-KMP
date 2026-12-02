@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.readValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerItemStatusUnknown
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.cancelPendingSeeks
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.CoreGraphics.CGRectZero
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIView
import platform.darwin.NSObjectProtocol

@Composable
actual fun MochiClipPlayer(
    playback: MochiClipPlayback,
    modifier: Modifier,
) {
    key(playback) {
        val view = remember { LocalMochiPlayerView(playback) }
        DisposableEffect(view) {
            if (playback.attach(view.release)) view.open()
            onDispose { playback.detach(view.release) }
        }
        val playing = playback.state.isPlaying
        LaunchedEffect(view) { view.awaitReady() }
        LaunchedEffect(view, playing) { view.setPlaying(playing) }
        UIKitView(
            factory = { view },
            modifier = modifier,
            onRelease = { playback.detach(it.release) },
        )
    }
}

private class LocalMochiPlayerView(
    private val playback: MochiClipPlayback,
) : UIView(frame = CGRectZero.readValue()) {
    private val player = AVPlayer().apply { muted = true }
    private val videoLayer =
        AVPlayerLayer().apply {
            player = this@LocalMochiPlayerView.player
            videoGravity = AVLayerVideoGravityResizeAspect
        }
    private val notifications = NSNotificationCenter.defaultCenter
    private var completedObserver: NSObjectProtocol? = null
    private var failedObserver: NSObjectProtocol? = null
    private var replay = false
    private var released = false

    val release: () -> Unit = {
        released = true
        completedObserver?.let { notifications.removeObserver(it) }
        failedObserver?.let { notifications.removeObserver(it) }
        completedObserver = null
        failedObserver = null
        player.pause()
        player.currentItem?.cancelPendingSeeks()
        videoLayer.player = null
        player.replaceCurrentItemWithPlayerItem(null)
        videoLayer.removeFromSuperlayer()
    }

    init {
        layer.addSublayer(videoLayer)
    }

    fun open() {
        val item = AVPlayerItem(uRL = NSURL.fileURLWithPath(playback.path))
        completedObserver =
            notifications.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, item, NSOperationQueue.mainQueue) {
                if (!released) {
                    replay = true
                    playback.ended()
                }
            }
        failedObserver =
            notifications.addObserverForName(AVPlayerItemFailedToPlayToEndTimeNotification, item, NSOperationQueue.mainQueue) {
                if (!released) playback.failed()
            }
        player.replaceCurrentItemWithPlayerItem(item)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        videoLayer.frame = bounds
    }

    suspend fun awaitReady() {
        val item = player.currentItem ?: return
        withTimeoutOrNull(10_000) {
            while (!released && item.status == AVPlayerItemStatusUnknown) delay(50)
        }
        if (released) return
        if (item.status == AVPlayerItemStatusReadyToPlay) {
            playback.prepared(CMTimeGetSeconds(item.duration).millis())
        } else {
            playback.failed()
        }
    }

    suspend fun setPlaying(playing: Boolean) {
        if (released) return
        if (!playing) {
            player.pause()
            playback.positionChanged(CMTimeGetSeconds(player.currentTime()).millis())
            return
        }
        if (replay) {
            player.seekToTime(CMTimeMake(0, 1))
            replay = false
        }
        player.play()
        while (!released) {
            playback.positionChanged(CMTimeGetSeconds(player.currentTime()).millis())
            delay(250)
        }
    }
}

private fun Double.millis(): Long = if (isFinite() && this >= 0) (this * 1_000).toLong() else 0

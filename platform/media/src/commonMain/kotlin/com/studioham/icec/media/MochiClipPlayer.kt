package com.studioham.icec.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch

enum class MochiPlaybackStatus {
    Loading,
    Ready,
    Ended,
    Failed,
}

data class MochiPlaybackState(
    val status: MochiPlaybackStatus = MochiPlaybackStatus.Loading,
    val isPlaying: Boolean = false,
    val positionMillis: Long = 0,
    val durationMillis: Long = 0,
)

/** UI-thread owner of one finalized in-app clip. Platform views only receive its app-private path. */
class MochiClipPlayback(
    private val clip: MochiRecordingClip,
) {
    /** App-private MP4 path; valid until [close]. */
    val path get() = clip.path
    private var closed = false
    private var releasePlayer: (() -> Unit)? = null

    var state by mutableStateOf(MochiPlaybackState())
        private set

    fun pause() {
        if (state.isPlaying) state = state.copy(isPlaying = false)
    }

    fun toggle() {
        when (state.status) {
            MochiPlaybackStatus.Ready -> state = state.copy(isPlaying = !state.isPlaying)
            MochiPlaybackStatus.Ended -> state = state.copy(status = MochiPlaybackStatus.Ready, isPlaying = true, positionMillis = 0)
            else -> Unit
        }
    }

    internal fun attach(release: () -> Unit): Boolean {
        if (closed || !clip.isAvailable) {
            release()
            return false
        }
        check(releasePlayer == null)
        releasePlayer = release
        return true
    }

    internal fun detach(release: () -> Unit) {
        if (releasePlayer !== release) return
        releasePlayer = null
        release()
    }

    internal fun prepared(durationMillis: Long) {
        if (!closed && state.status == MochiPlaybackStatus.Loading) {
            state = MochiPlaybackState(status = MochiPlaybackStatus.Ready, durationMillis = durationMillis.coerceAtLeast(0))
        }
    }

    internal fun positionChanged(positionMillis: Long) {
        if (!closed && state.status == MochiPlaybackStatus.Ready) {
            state = state.copy(positionMillis = positionMillis.coerceIn(0, state.durationMillis))
        }
    }

    internal fun ended() {
        if (!closed && state.status == MochiPlaybackStatus.Ready) {
            state = state.copy(status = MochiPlaybackStatus.Ended, isPlaying = false, positionMillis = state.durationMillis)
        }
    }

    internal fun failed() {
        if (!closed) state = state.copy(status = MochiPlaybackStatus.Failed, isPlaying = false)
    }

    /** Runs native release synchronously, then schedules deletion independently of composition. */
    fun close() {
        if (closed) return
        closed = true
        val release = releasePlayer
        releasePlayer = null
        try {
            release?.invoke()
        } finally {
            CoroutineScope(Dispatchers.IO).launch { runCatching { clip.delete() } }
        }
    }
}

@Composable
expect fun MochiClipPlayer(
    playback: MochiClipPlayback,
    modifier: Modifier = Modifier,
)

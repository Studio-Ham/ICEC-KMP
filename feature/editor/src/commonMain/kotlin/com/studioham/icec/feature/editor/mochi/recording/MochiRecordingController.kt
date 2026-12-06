package com.studioham.icec.feature.editor.mochi.recording

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.studioham.icec.media.MochiClipExporter
import com.studioham.icec.media.MochiClipPlayback
import com.studioham.icec.media.MochiRecorder
import com.studioham.icec.media.MochiRecordingSession
import com.studioham.icec.media.MochiRecordingStatus
import com.studioham.icec.media.rememberMochiClipExporter
import com.studioham.icec.media.rememberMochiRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal enum class MochiRecordingPhase {
    Idle,
    Preparing,
    Recording,
    Finalizing,
    Preview,
}

internal enum class MochiRecordingIssue {
    StartFailed,
    Interrupted,
    InsufficientStorage,
}

@Composable
internal fun rememberMochiRecordingController(onIssue: (MochiRecordingIssue) -> Unit): MochiRecordingController {
    val recorder = rememberMochiRecorder()
    val exporter = rememberMochiClipExporter()
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val latestOnIssue by rememberUpdatedState(onIssue)
    val controller =
        remember(recorder, exporter, layer, scope) {
            MochiRecordingController(recorder, layer, scope, exporter) { latestOnIssue(it) }
        }
    // Register after the recorder's effect so disposal releases playback before the recorder can remove its file.
    DisposableEffect(controller) { onDispose { controller.interrupt() } }
    // Pause stops only an active attempt: a share sheet or a permission prompt can pause the app over the result.
    LifecycleResumeEffect(controller) {
        controller.onResume()
        onPauseOrDispose { controller.onPause() }
    }
    return controller
}

/**
 * Draws the photo content on [shown], the on-screen photo rect. [content] draws in photo pixels, from (0, 0) to
 * [photoSize]: the mesh, and the brush overlay in Mask mode. Draw the checker and the frame lines outside this call.
 * While [recording] records, the clip shows what is on screen inside [fit], the 1x photo rect, with the current zoom and
 * pan, at the fixed photo size: the output size and the photo-only framing do not change.
 */
internal fun DrawScope.drawMochiPhoto(
    recording: MochiRecordingController?,
    shown: Rect,
    fit: Rect,
    photoSize: IntSize,
    content: DrawScope.() -> Unit,
) {
    if (photoSize.width <= 0 || photoSize.height <= 0) return
    withTransform({
        translate(shown.left, shown.top)
        scale(shown.width / photoSize.width, shown.height / photoSize.height, Offset.Zero)
    }) {
        if (recording == null) {
            content()
        } else {
            val target = recordedPhotoRect(shown, fit, photoSize)
            recording.drawPhoto(this, photoSize, content) {
                clipRect(0f, 0f, photoSize.width.toFloat(), photoSize.height.toFloat()) {
                    withTransform({
                        translate(target.left, target.top)
                        scale(target.width / photoSize.width, target.height / photoSize.height, Offset.Zero)
                    }) { content() }
                }
            }
        }
    }
}

/**
 * Where the photo content lands in the recorded frame ([photoSize] pixels): the zoomed on-screen photo rect [shown],
 * relative to the 1x rect [fit], scaled from [fit] to the frame. At 1x it is the whole frame.
 */
internal fun recordedPhotoRect(
    shown: Rect,
    fit: Rect,
    photoSize: IntSize,
): Rect {
    val frame = Rect(0f, 0f, photoSize.width.toFloat(), photoSize.height.toFloat())
    if (fit.width <= 0f || fit.height <= 0f) return frame
    val sx = frame.width / fit.width
    val sy = frame.height / fit.height
    return Rect((shown.left - fit.left) * sx, (shown.top - fit.top) * sy, (shown.right - fit.left) * sx, (shown.bottom - fit.top) * sy)
}

/** Main-thread owner of a single photo layer, recording attempt and local preview. */
internal class MochiRecordingController(
    private val recorder: MochiRecorder,
    private val layer: GraphicsLayer,
    private val scope: CoroutineScope,
    private val exporter: MochiClipExporter,
    private val onIssue: (MochiRecordingIssue) -> Unit,
) {
    var phase by mutableStateOf(MochiRecordingPhase.Idle)
        private set
    var preview by mutableStateOf<MochiClipPlayback?>(null)
        private set

    /** Save and share for [preview]; set and cleared with it. */
    var clipActions by mutableStateOf<MochiClipActions?>(null)
        private set
    var elapsedSeconds by mutableLongStateOf(0)
        private set

    private var resumed by mutableStateOf(false)
    private var photoSize by mutableStateOf(IntSize.Zero)
    private var attempt: MochiRecordingSession? = null
    private var captureSession by mutableStateOf<MochiRecordingSession?>(null)
    private var drawnSession: MochiRecordingSession? = null
    private var watch: Job? = null
    private var capture: Job? = null

    val canStart: Boolean
        get() = resumed && phase == MochiRecordingPhase.Idle && photoSize.width > 0 && photoSize.height > 0

    /**
     * Called by [drawMochiPhoto] in photo pixels. [content] draws on screen; while recording, [recorded] (the zoomed and
     * panned frame) also goes into the recorded layer.
     */
    internal fun drawPhoto(
        scope: DrawScope,
        photoSize: IntSize,
        content: DrawScope.() -> Unit,
        recorded: DrawScope.() -> Unit,
    ) {
        if (this.photoSize != photoSize) this.photoSize = photoSize
        val recording = captureSession
        if (recording == null) {
            scope.content()
            drawnSession = null
            return
        }
        with(scope) { layer.record(photoSize) { recorded() } }
        scope.content()
        drawnSession = recording
    }

    fun start() {
        if (!canStart) return
        val session = recorder.start(photoSize.width, photoSize.height)
        attempt = session
        phase = MochiRecordingPhase.Preparing
        elapsedSeconds = 0
        watch =
            scope.launch {
                session.status.collect { status ->
                    if (attempt !== session) return@collect
                    when (status) {
                        MochiRecordingStatus.Recording -> {
                            if (phase == MochiRecordingPhase.Preparing) beginCapture(session)
                        }

                        MochiRecordingStatus.InsufficientStorage -> {
                            fail(MochiRecordingIssue.InsufficientStorage)
                        }

                        MochiRecordingStatus.Failed -> {
                            fail(currentFailure())
                        }

                        else -> {
                            Unit
                        }
                    }
                }
            }
    }

    /** Ends a running recording and opens the preview once the clip is finalized. Does nothing in other phases. */
    fun stop() {
        val session = attempt ?: return
        if (phase != MochiRecordingPhase.Recording) return
        phase = MochiRecordingPhase.Finalizing
        stopCapture()
        scope.launch {
            val clip = session.stop()
            if (attempt !== session) return@launch
            if (clip == null) {
                fail(
                    if (session.status.value ==
                        MochiRecordingStatus.InsufficientStorage
                    ) {
                        MochiRecordingIssue.InsufficientStorage
                    } else {
                        currentFailure()
                    },
                )
            } else {
                forgetAttempt()
                preview = MochiClipPlayback(clip)
                clipActions = MochiClipActions(clip.path, exporter, scope)
                phase = MochiRecordingPhase.Preview
            }
        }
    }

    /** True while the clip saves to the photo library; Close and back wait for it (UX-057). */
    val savingClip get() = clipActions?.save == MochiClipSave.Saving

    /** Android back on an unsaved clip asks before it deletes the clip (UX-059). */
    var askingDiscard by mutableStateOf(false)
        private set

    /**
     * Android back on the result (UX-059): a saved clip closes at once, a clip that saves waits, and an unsaved clip asks
     * first. Back while it asks only closes the question.
     */
    fun requestClosePreview() {
        when (resultBack(askingDiscard, clipActions?.save)) {
            ResultBack.CloseQuestion -> {
                askingDiscard = false
            }

            ResultBack.Close -> {
                closePreview()
            }

            ResultBack.Wait -> {
                Unit
            }

            ResultBack.Ask -> {
                // The clip does not play on under the question.
                preview?.pause()
                askingDiscard = true
            }
        }
    }

    fun confirmDiscard() {
        askingDiscard = false
        closePreview()
    }

    fun keepPreview() {
        askingDiscard = false
    }

    /**
     * Close and back: releases the player and deletes the temporary clip. A saved copy stays in the photo library.
     * Does nothing while the clip saves (UX-057).
     */
    fun closePreview() {
        if (!savingClip) releasePreview()
    }

    private fun releasePreview() {
        val playback = preview ?: return
        playback.close()
        preview = null
        clipActions = null
        askingDiscard = false
        phase = MochiRecordingPhase.Idle
    }

    fun saveClip() {
        clipActions?.save()
    }

    /** Pauses playback first, so the clip does not play on under the share sheet. */
    fun shareClip() {
        preview?.pause()
        clipActions?.share()
    }

    /** Call before any explicit route exit (Close, Leave). Composition disposal also calls this. */
    fun interrupt() {
        releasePreview()
        cancelAttempt()
        phase = MochiRecordingPhase.Idle
        elapsedSeconds = 0
    }

    fun onResume() {
        resumed = true
    }

    /** Stops only an active attempt (Preparing, Recording, Finalizing). An open result stays, with playback paused. */
    fun onPause() {
        resumed = false
        preview?.pause()
        if (cancelAttempt()) onIssue(MochiRecordingIssue.Interrupted)
    }

    /** Cancels the active attempt and deletes its file. Returns false when no attempt was active. */
    private fun cancelAttempt(): Boolean {
        val session = attempt ?: return false
        forgetAttempt()
        session.cancel()
        phase = MochiRecordingPhase.Idle
        elapsedSeconds = 0
        return true
    }

    private fun beginCapture(session: MochiRecordingSession) {
        phase = MochiRecordingPhase.Recording
        captureSession = session
        capture =
            scope.launch {
                var startedAt: Long? = null
                while (isActive && captureSession === session) {
                    // The layer holds the photo drawn in the previous frame; every frame lags by the same one vsync.
                    val timestamp = withFrameNanos { it }
                    if (drawnSession !== session) continue
                    if (session.tryAppend(layer, timestamp) && startedAt == null) startedAt = timestamp
                    val start = startedAt ?: continue
                    elapsedSeconds = (timestamp - start) / 1_000_000_000L
                }
            }
    }

    private fun currentFailure(): MochiRecordingIssue =
        if (phase == MochiRecordingPhase.Preparing) MochiRecordingIssue.StartFailed else MochiRecordingIssue.Interrupted

    private fun fail(issue: MochiRecordingIssue) {
        interrupt()
        onIssue(issue)
    }

    private fun forgetAttempt() {
        attempt = null
        watch?.cancel()
        watch = null
        stopCapture()
    }

    private fun stopCapture() {
        captureSession = null
        drawnSession = null
        capture?.cancel()
        capture = null
    }
}

/** What Android back does on the recording result (UX-059). */
internal enum class ResultBack { CloseQuestion, Close, Wait, Ask }

/** A question that shows closes; a saved clip closes; a clip that saves waits; an unsaved clip asks first. */
internal fun resultBack(
    asking: Boolean,
    save: MochiClipSave?,
): ResultBack =
    when {
        asking -> ResultBack.CloseQuestion
        save == MochiClipSave.Saved -> ResultBack.Close
        save == MochiClipSave.Saving -> ResultBack.Wait
        else -> ResultBack.Ask
    }

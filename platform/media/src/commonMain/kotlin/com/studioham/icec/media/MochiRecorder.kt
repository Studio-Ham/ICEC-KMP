package com.studioham.icec.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.layer.GraphicsLayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
expect fun rememberMochiRecorder(): MochiRecorder

enum class MochiRecordingStatus {
    Preparing,
    Recording,
    Finalizing,
    Completed,
    Cancelled,
    Failed,
    InsufficientStorage,
}

class MochiRecorder internal constructor(
    private val backend: RecordingBackend,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val current = MutableStateFlow<MochiRecordingSession?>(null)
    private val encoderAccess = Mutex()

    /**
     * Starts an asynchronous, silent recording of the photo. [sourceWidth] x [sourceHeight] is the photo's pixel size.
     * The output keeps its ratio for the whole clip.
     */
    fun start(
        sourceWidth: Int,
        sourceHeight: Int,
    ): MochiRecordingSession {
        val session = MochiRecordingSession(backend, RecordingSize.fit(sourceWidth, sourceHeight), dispatcher, encoderAccess)
        current.getAndUpdate { session }?.cancel()
        session.start()
        return session
    }

    internal fun dispose() {
        current.getAndUpdate { null }?.cancel()
    }
}

@Composable
internal fun rememberOwnedMochiRecorder(backend: RecordingBackend): MochiRecorder {
    val recorder = remember(backend) { MochiRecorder(backend) }
    DisposableEffect(recorder) { onDispose { recorder.dispose() } }
    return recorder
}

class MochiRecordingClip internal constructor(
    private val file: RecordingFile,
    private val dispatcher: CoroutineDispatcher,
) {
    private val available = MutableStateFlow(true)
    internal val isAvailable: Boolean get() = available.value

    /** App-private local MP4 path. Release the player before deleting the clip. */
    val path: String get() = file.path

    suspend fun delete() {
        available.value = false
        withContext(NonCancellable + dispatcher) { file.delete() }
    }
}

class MochiRecordingSession internal constructor(
    private val backend: RecordingBackend,
    private val size: RecordingSize,
    private val dispatcher: CoroutineDispatcher,
    private val encoderAccess: Mutex,
) {
    private val statusFlow = MutableStateFlow(MochiRecordingStatus.Preparing)
    val status: StateFlow<MochiRecordingStatus> = statusFlow.asStateFlow()

    /** Encoded frame size in pixels. */
    val width: Int get() = size.width
    val height: Int get() = size.height

    // The encoder owns at most one frame while the channel holds at most one more.
    private val frames = Channel<QueuedFrame>(capacity = 1) { it.frame.release() }
    private val activeEncoder = MutableStateFlow<RecordingEncoder?>(null)
    private val timeline = RecordingTimeline()
    private val result = CompletableDeferred<MochiRecordingClip?>()
    private val scope = CoroutineScope(dispatcher)

    internal fun start() {
        scope.launch { encoderAccess.withLock { encode() } }
    }

    /**
     * Renders [layer] into the next video frame. Call from the main thread with a monotonic frame-clock timestamp.
     * [layer] holds only the photo in photo pixels, so its size is the source size; the encoder scales it to [width] x
     * [height] without a CPU readback. A frame in the same 60 fps slot as the last one, a busy encoder or a stopped
     * session drops the frame.
     */
    fun tryAppend(
        layer: GraphicsLayer,
        timestampNanos: Long,
    ): Boolean = offer(timestampNanos) { render(layer) }

    internal fun offer(
        timestampNanos: Long,
        render: RecordingEncoder.() -> RecordingFrame?,
    ): Boolean {
        if (statusFlow.value != MochiRecordingStatus.Recording) return false
        val writer = activeEncoder.value ?: return false
        val slot = timeline.next(timestampNanos) ?: return false
        val frame =
            try {
                writer.render() ?: return false
            } catch (error: Exception) {
                frames.close(error)
                return false
            }
        if (!frames.trySend(QueuedFrame(frame, slot)).isSuccess) {
            frame.release()
            return false
        }
        timeline.accept(slot, timestampNanos)
        return true
    }

    /** Closes intake once. Concurrent stop callers share the same result. */
    suspend fun stop(): MochiRecordingClip? {
        while (true) {
            val state = statusFlow.value
            if (state != MochiRecordingStatus.Preparing && state != MochiRecordingStatus.Recording) break
            if (statusFlow.compareAndSet(state, MochiRecordingStatus.Finalizing)) {
                frames.close()
                break
            }
        }
        return result.await()?.takeIf { it.isAvailable && statusFlow.value == MochiRecordingStatus.Completed }
    }

    /** Stops intake and schedules cleanup, including a clip finalized just before interruption. */
    fun cancel() {
        while (true) {
            val state = statusFlow.value
            when (state) {
                MochiRecordingStatus.Cancelled,
                MochiRecordingStatus.Failed,
                MochiRecordingStatus.InsufficientStorage,
                -> return

                else -> Unit
            }
            if (!statusFlow.compareAndSet(state, MochiRecordingStatus.Cancelled)) continue
            frames.cancel()
            if (state == MochiRecordingStatus.Completed) {
                scope.launch { runCatching { result.await()?.delete() } }
            }
            return
        }
    }

    private suspend fun encode() {
        var file: RecordingFile? = null
        var encoder: RecordingEncoder? = null
        var clip: MochiRecordingClip? = null
        var failure: MochiRecordingStatus? = null
        try {
            if (statusFlow.value == MochiRecordingStatus.Cancelled) return
            check(statusFlow.value == MochiRecordingStatus.Preparing)
            val output = backend.newFile()
            file = output
            if (statusFlow.value == MochiRecordingStatus.Cancelled) return
            val writer = backend.open(output.path, size) { statusFlow.value == MochiRecordingStatus.Cancelled }
            encoder = writer
            activeEncoder.value = writer
            statusFlow.compareAndSet(MochiRecordingStatus.Preparing, MochiRecordingStatus.Recording)

            var lastSlot = -1L
            var nextSpaceCheckMicros = 0L
            for ((frame, slot) in frames) {
                try {
                    if (statusFlow.value == MochiRecordingStatus.Cancelled) return
                    check(slot > lastSlot)
                    val micros = slotMicros(slot)
                    if (micros >= nextSpaceCheckMicros) {
                        output.checkSpace()
                        nextSpaceCheckMicros = micros + 1_000_000
                    }
                    writer.append(frame, micros)
                    lastSlot = slot
                } finally {
                    frame.release()
                }
            }
            if (statusFlow.value == MochiRecordingStatus.Cancelled) return
            check(lastSlot >= 0) { "Recording contains no frames" }
            output.checkSpace()
            writer.finish(slotMicros(lastSlot + 1))
            encoder = null
            writer.close()
            val completedClip = MochiRecordingClip(output, dispatcher)
            if (statusFlow.compareAndSet(MochiRecordingStatus.Finalizing, MochiRecordingStatus.Completed)) {
                clip = completedClip
            }
        } catch (error: Exception) {
            failure =
                if (error is RecordingStorageException ||
                    file?.let { runCatching { it.checkSpace() }.exceptionOrNull() is RecordingStorageException } == true
                ) {
                    MochiRecordingStatus.InsufficientStorage
                } else {
                    MochiRecordingStatus.Failed
                }
        } finally {
            activeEncoder.value = null
            frames.cancel()
            runCatching { encoder?.close() }
            if (clip == null) runCatching { file?.delete() }
            failure?.let { setFailure(it) }
            result.complete(clip)
        }
    }

    private fun setFailure(failure: MochiRecordingStatus) {
        while (true) {
            val state = statusFlow.value
            if (state == MochiRecordingStatus.Cancelled || statusFlow.compareAndSet(state, failure)) return
        }
    }

    companion object {
        const val FRAME_INTERVAL_NANOS = 1_000_000_000L / RECORDING_FRAME_RATE
    }
}

private fun slotMicros(slot: Long): Long = slot * 1_000_000 / RECORDING_FRAME_RATE

private data class QueuedFrame(
    val frame: RecordingFrame,
    val slot: Long,
)

/**
 * Maps frame-clock timestamps onto a fixed 60 fps grid from the first accepted frame. Each slot takes the first frame
 * whose timestamp rounds to it, so 60, 90 and 120 Hz displays all give one frame per slot, and the clip gets exact
 * slot timestamps. Single producer.
 */
internal class RecordingTimeline {
    private var origin = 0L
    private var last = -1L

    /** The slot for [timestampNanos], or null when that slot already has a frame or time ran backwards. */
    fun next(timestampNanos: Long): Long? {
        if (last < 0) return 0
        val elapsed = timestampNanos - origin
        if (elapsed < 0) return null
        val interval = MochiRecordingSession.FRAME_INTERVAL_NANOS
        return ((elapsed + interval / 2) / interval).takeIf { it > last }
    }

    fun accept(
        slot: Long,
        timestampNanos: Long,
    ) {
        if (last < 0) origin = timestampNanos
        last = slot
    }
}

internal data class RecordingSize(
    val width: Int,
    val height: Int,
) {
    /** About 0.07 bits per pixel at 60 fps: 11.8 Mbps at 1920 x 1440. */
    val bitrate: Int get() = maxOf(RECORDING_MIN_BITRATE, (width.toLong() * height * RECORDING_FRAME_RATE / 14).toInt())

    companion object {
        /**
         * Keeps the source ratio with a long edge of at most [RECORDING_LONG_EDGE]. Both sides round down to even
         * numbers for the encoder; the frame is scaled to fill them, so the ratio error stays under one pixel.
         */
        fun fit(
            width: Int,
            height: Int,
        ): RecordingSize {
            require(width > 0 && height > 0)
            val scale = minOf(1.0, RECORDING_LONG_EDGE.toDouble() / maxOf(width, height))
            return RecordingSize(
                (width * scale).toInt().coerceAtLeast(16) / 2 * 2,
                (height * scale).toInt().coerceAtLeast(16) / 2 * 2,
            )
        }
    }
}

internal interface RecordingBackend {
    fun newFile(): RecordingFile

    fun open(
        path: String,
        size: RecordingSize,
        cancelled: () -> Boolean,
    ): RecordingEncoder
}

internal interface RecordingFile {
    val path: String

    fun checkSpace()

    fun delete()
}

internal interface RecordingEncoder {
    /**
     * Main thread. Draws [layer] scaled to the output size into a new encoder frame, with an opaque black fill under
     * transparent pixels. Returns null when no frame is free or the encoder is closed. Must be safe against a
     * concurrent [close].
     */
    fun render(layer: GraphicsLayer): RecordingFrame?

    /** Encoder thread. The caller releases [frame] after this returns. */
    suspend fun append(
        frame: RecordingFrame,
        timestampMicros: Long,
    )

    suspend fun finish(endMicros: Long)

    fun close()
}

/** A rendered frame that the encoder has not yet consumed. [release] is idempotent and thread-safe. */
internal interface RecordingFrame {
    fun release()
}

internal class RecordingStorageException : Exception("Not enough space for a Mochi recording")

internal const val RECORDING_MIN_FREE_BYTES = 8L * 1024 * 1024
internal const val RECORDING_DIRECTORY_NAME = "mochi-recordings"
internal const val RECORDING_MIN_BITRATE = 1_500_000
internal const val RECORDING_FRAME_RATE = 60
internal const val RECORDING_LONG_EDGE = 1920

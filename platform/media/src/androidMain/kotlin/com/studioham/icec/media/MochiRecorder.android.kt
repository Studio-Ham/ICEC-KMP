package com.studioham.icec.media

import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.StatFs
import android.os.Trace
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

@Composable
actual fun rememberMochiRecorder(): MochiRecorder {
    val context = LocalContext.current.applicationContext
    val backend = remember(context) { AndroidRecordingBackend({ File(context.cacheDir, RECORDING_DIRECTORY_NAME) }) }
    return rememberOwnedMochiRecorder(backend)
}

internal class AndroidRecordingBackend(
    private val cacheDirectory: () -> File,
    private val verifySpace: (File) -> Unit = ::checkRecordingSpace,
    private val encoderOpener: (String, RecordingSize, () -> Boolean) -> RecordingEncoder = AndroidRecordingEncoder::open,
) : RecordingBackend {
    override fun newFile(): RecordingFile {
        val directory = cacheDirectory()
        verifySpace(checkNotNull(directory.parentFile))
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
        synchronized(cleanedDirectories) {
            if (cleanedDirectories.add(directory.canonicalFile)) {
                directory.listFiles()?.filter { it.name.startsWith("clip-") && it.extension == "mp4" }?.forEach { it.delete() }
            }
        }
        verifySpace(directory)
        val file =
            try {
                File.createTempFile("clip-", ".mp4", directory)
            } catch (error: Exception) {
                if (generateSequence<Throwable>(error) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }) {
                    throw RecordingStorageException()
                }
                verifySpace(directory)
                throw error
            }
        return object : RecordingFile {
            override val path: String = file.absolutePath

            override fun checkSpace() = verifySpace(directory)

            override fun delete() {
                check(file.delete() || !file.exists()) { "Could not remove the temporary Mochi clip" }
            }
        }
    }

    override fun open(
        path: String,
        size: RecordingSize,
        cancelled: () -> Boolean,
    ): RecordingEncoder = encoderOpener(path, size, cancelled)

    private companion object {
        val cleanedDirectories = mutableSetOf<File>()
    }
}

private fun checkRecordingSpace(directory: File) {
    if (StatFs(directory.absolutePath).availableBytes < RECORDING_MIN_FREE_BYTES) throw RecordingStorageException()
}

internal data class AvcEncoderCandidate(
    val name: String,
    val hardwareAccelerated: Boolean,
    val widthAlignment: Int,
    val heightAlignment: Int,
    val minWidth: Int,
    val maxWidth: Int,
    val minHeight: Int,
    val maxHeight: Int,
    val supportsExactSize: Boolean,
    val supportsExactSizeAndRate: Boolean,
    val supportsSize: (Int, Int) -> Boolean,
)

internal data class SelectedAvcEncoder(
    val name: String,
    val width: Int,
    val height: Int,
    val hardwareAccelerated: Boolean,
    val supportsTargetRate: Boolean,
    val exactMatch: Boolean,
)

internal fun fitAlignedSize(
    requestedWidth: Int,
    requestedHeight: Int,
    candidate: AvcEncoderCandidate,
): Pair<Int, Int>? {
    if (requestedWidth <= 0 || requestedHeight <= 0) return null
    val widthAlign = candidate.widthAlignment.coerceAtLeast(2)
    val heightAlign = candidate.heightAlignment.coerceAtLeast(2)

    fun alignedAt(scale: Double): Pair<Int, Int>? {
        val width = alignDown((requestedWidth * scale).toInt(), widthAlign)
        val height = alignDown((requestedHeight * scale).toInt(), heightAlign)
        if (width < candidate.minWidth || width > candidate.maxWidth) return null
        if (height < candidate.minHeight || height > candidate.maxHeight) return null
        return width to height
    }

    val maxScale =
        minOf(
            1.0,
            candidate.maxWidth.toDouble() / requestedWidth,
            candidate.maxHeight.toDouble() / requestedHeight,
        )
    alignedAt(maxScale)?.let { (w, h) ->
        if (candidate.supportsSize(w, h)) return w to h
    }

    // Some encoders cap total macroblocks below maxWidth * maxHeight (e.g. Level 4.1/4.2 on portrait or square photos).
    var low = 0.0
    var high = maxScale
    var best: Pair<Int, Int>? = null
    repeat(14) {
        val mid = (low + high) / 2.0
        val pair = alignedAt(mid)
        if (pair != null && candidate.supportsSize(pair.first, pair.second)) {
            best = pair
            low = mid
        } else {
            high = mid
        }
    }
    return best
}

private fun alignDown(
    value: Int,
    alignment: Int,
): Int = value / alignment * alignment

internal fun rankAvcEncoders(
    requested: RecordingSize,
    candidates: List<AvcEncoderCandidate>,
): List<SelectedAvcEncoder> {
    val selected =
        candidates.mapNotNull { candidate ->
            if (candidate.supportsExactSize) {
                SelectedAvcEncoder(
                    name = candidate.name,
                    width = requested.width,
                    height = requested.height,
                    hardwareAccelerated = candidate.hardwareAccelerated,
                    supportsTargetRate = candidate.supportsExactSizeAndRate,
                    exactMatch = true,
                )
            } else {
                val fitted = fitAlignedSize(requested.width, requested.height, candidate) ?: return@mapNotNull null
                SelectedAvcEncoder(
                    name = candidate.name,
                    width = fitted.first,
                    height = fitted.second,
                    hardwareAccelerated = candidate.hardwareAccelerated,
                    supportsTargetRate = false,
                    exactMatch = false,
                )
            }
        }
    return selected.sortedWith(
        compareByDescending<SelectedAvcEncoder> { it.exactMatch }
            .thenByDescending { it.hardwareAccelerated }
            .thenByDescending { it.supportsTargetRate }
            .thenByDescending { it.width.toLong() * it.height },
    )
}

internal fun isHardwareCodecName(name: String): Boolean =
    !name.startsWith("OMX.google.", ignoreCase = true) &&
        !name.startsWith("c2.android.", ignoreCase = true) &&
        !name.startsWith("OMX.ffmpeg.", ignoreCase = true)

private fun collectAvcCandidates(requested: RecordingSize): List<AvcEncoderCandidate> {
    val result = mutableListOf<AvcEncoderCandidate>()
    for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
        if (!info.isEncoder) continue
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isAlias) continue
        val mime = info.supportedTypes.firstOrNull { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } ?: continue
        val capabilities = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
        if (!capabilities.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) continue
        val video = capabilities.videoCapabilities ?: continue
        val hardware =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated && !info.isSoftwareOnly
            } else {
                isHardwareCodecName(info.name)
            }
        val exact = video.isSizeSupported(requested.width, requested.height)
        val exactRate = exact && video.areSizeAndRateSupported(requested.width, requested.height, RECORDING_FRAME_RATE.toDouble())
        result +=
            AvcEncoderCandidate(
                name = info.name,
                hardwareAccelerated = hardware,
                widthAlignment = video.widthAlignment,
                heightAlignment = video.heightAlignment,
                minWidth = video.supportedWidths.lower,
                maxWidth = video.supportedWidths.upper,
                minHeight = video.supportedHeights.lower,
                maxHeight = video.supportedHeights.upper,
                supportsExactSize = exact,
                supportsExactSizeAndRate = exactRate,
                supportsSize = { w, h -> video.isSizeSupported(w, h) },
            )
    }
    return result
}

/**
 * Hardware GPU-to-GPU recording pipeline:
 * 1. Main thread [render] draws Compose [GraphicsLayer] scaled onto a pooled [Surface] via `lockHardwareCanvas` (no CPU readback).
 * 2. Dedicated single EGL thread [append] samples the [SurfaceTexture] via `GL_TEXTURE_EXTERNAL_OES`, stamps exact
 *    `slotMicros` with `eglPresentationTimeANDROID`, swaps directly into `MediaCodec.createInputSurface()`, and drains
 *    encoded AVC samples into [MediaMuxer].
 */
private class AndroidRecordingEncoder private constructor(
    private val selected: SelectedAvcEncoder,
    private val codec: MediaCodec,
    private val inputSurface: Surface,
    private val muxer: MediaMuxer,
    private val encoderExecutor: ExecutorService,
    private val encoderDispatcher: ExecutorCoroutineDispatcher,
    private val encoderThread: Thread,
    private val callbackThread: HandlerThread,
    private val blitter: EglSurfaceBlitter,
    private val cancelled: () -> Boolean,
) : RecordingEncoder {
    private val renderLock = ReentrantLock()
    private val slotLock = Any()
    private val freeSlots = ArrayDeque<FrameSlot>(blitter.slots)
    private val discardedSlots = ArrayDeque<FrameSlot>()
    private val drawScope = CanvasDrawScope()
    private val bufferInfo = MediaCodec.BufferInfo()
    private val endBuffer = ByteBuffer.allocateDirect(0)
    private val stats = AndroidRecordingStats()

    @Volatile
    private var closed = false
    private var track = -1
    private var samples = 0

    override fun render(layer: GraphicsLayer): RecordingFrame? =
        traceSection("MochiRecorder.render") {
            val started = System.nanoTime()
            renderLock.lock()
            try {
                if (closed) return@traceSection null
                val slot = synchronized(slotLock) { freeSlots.removeFirstOrNull() } ?: return@traceSection null
                val nativeCanvas =
                    try {
                        slot.surface.lockHardwareCanvas()
                    } catch (error: Throwable) {
                        returnSlot(slot, consumed = true)
                        throw error
                    }
                var posted = false
                try {
                    nativeCanvas.drawColor(Color.BLACK)
                    val layerSize = layer.size
                    val frameSize = Size(selected.width.toFloat(), selected.height.toFloat())
                    drawScope.draw(Density(1f), LayoutDirection.Ltr, ComposeCanvas(nativeCanvas), frameSize) {
                        if (layerSize.width > 0 && layerSize.height > 0) {
                            scale(frameSize.width / layerSize.width, frameSize.height / layerSize.height, Offset.Zero) {
                                drawLayer(layer)
                            }
                        }
                    }
                    slot.surface.unlockCanvasAndPost(nativeCanvas)
                    posted = true
                } finally {
                    if (!posted) {
                        runCatching { slot.surface.unlockCanvasAndPost(nativeCanvas) }
                        returnSlot(slot, consumed = false)
                    }
                }
                stats.rendered((System.nanoTime() - started) / 1_000)
                AndroidFrame(slot) { releasedSlot, consumed -> returnSlot(releasedSlot, consumed) }
            } finally {
                renderLock.unlock()
            }
        }

    override suspend fun append(
        frame: RecordingFrame,
        timestampMicros: Long,
    ) {
        val androidFrame = frame as AndroidFrame
        withContext(encoderDispatcher) {
            checkActive()
            val started = System.nanoTime()
            drainDiscardedSlots()
            traceSection("MochiRecorder.waitFrame") {
                androidFrame.slot.awaitAvailableFrame(CODEC_TIMEOUT_NANOS, ::checkActive)
            }
            // Free ready output buffers before submitting another GPU frame to the input surface.
            traceSection("MochiRecorder.drain") { drain() }
            traceSection("MochiRecorder.blit") {
                blitter.blit(androidFrame.slot, timestampMicros) {
                    androidFrame.consumed = true
                }
            }
            traceSection("MochiRecorder.drain") { drain() }
            stats.appended(timestampMicros, (System.nanoTime() - started) / 1_000)
        }
    }

    override suspend fun finish(endMicros: Long) {
        withContext(encoderDispatcher) {
            traceSection("MochiRecorder.finish") {
                checkActive()
                codec.signalEndOfInputStream()
                drain(endMicros)
                muxer.stop()
                Log.i(
                    LOG_TAG,
                    "MochiRecorder ${selected.name} hw=${selected.hardwareAccelerated} ${selected.width}x${selected.height} " +
                        stats.summary(samples),
                )
            }
        }
    }

    override fun close() {
        renderLock.lock()
        try {
            if (closed) return
            closed = true
        } finally {
            renderLock.unlock()
        }
        blitter.slots.forEach { it.wake() }
        try {
            if (Thread.currentThread() === encoderThread) {
                releaseOnEncoderThread()
            } else {
                runCatching { encoderExecutor.submit { releaseOnEncoderThread() }.get() }
            }
        } finally {
            runCatching { callbackThread.quitSafely() }
            runCatching { encoderDispatcher.close() }
        }
    }

    private fun releaseOnEncoderThread() {
        try {
            blitter.release()
        } finally {
            try {
                inputSurface.release()
            } finally {
                try {
                    codec.release()
                } finally {
                    muxer.release()
                }
            }
        }
    }

    private fun returnSlot(
        slot: FrameSlot,
        consumed: Boolean,
    ) {
        synchronized(slotLock) {
            if (closed) return
            if (consumed) {
                freeSlots.addLast(slot)
            } else {
                discardedSlots.addLast(slot)
            }
        }
    }

    private fun drainDiscardedSlots() {
        val pending =
            synchronized(slotLock) {
                if (discardedSlots.isEmpty()) return
                discardedSlots.toList().also { discardedSlots.clear() }
            }
        for (slot in pending) {
            if (slot.tryTakeAvailableFrame()) {
                runCatching { slot.surfaceTexture.updateTexImage() }
                synchronized(slotLock) {
                    if (!closed) freeSlots.addLast(slot)
                }
            } else {
                synchronized(slotLock) {
                    if (!closed) discardedSlots.addLast(slot)
                }
            }
        }
    }

    private fun drain(endMicros: Long? = null) {
        val start = System.nanoTime()
        while (System.nanoTime() - start < CODEC_TIMEOUT_NANOS) {
            checkActive()
            val index = codec.dequeueOutputBuffer(bufferInfo, if (endMicros == null) 0 else CODEC_WAIT_MICROS)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER && endMicros == null -> {
                    return
                }

                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(track == -1)
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }

                index >= 0 -> {
                    val eos = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    try {
                        val configuration = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!configuration && bufferInfo.size > 0) {
                            bufferInfo.flags = bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
                            muxer.writeSampleData(track, checkNotNull(codec.getOutputBuffer(index)), bufferInfo)
                            samples++
                        }
                        if (eos) {
                            check(samples > 0 && endMicros != null)
                            bufferInfo.set(0, 0, endMicros, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            muxer.writeSampleData(track, endBuffer, bufferInfo)
                            return
                        }
                    } finally {
                        codec.releaseOutputBuffer(index, false)
                    }
                }
            }
        }
        error("Timed out waiting for Mochi encoder output")
    }

    private fun checkActive() {
        if (cancelled()) throw CancellationException("Mochi recording cancelled")
    }

    companion object {
        private const val LOG_TAG = "MochiRecorder"
        private const val POOL_FRAMES = 2
        private const val CODEC_WAIT_MICROS = 10_000L
        private const val CODEC_TIMEOUT_NANOS = 10_000_000_000L

        fun open(
            path: String,
            size: RecordingSize,
            cancelled: () -> Boolean,
        ): AndroidRecordingEncoder {
            val ranked = rankAvcEncoders(size, collectAvcCandidates(size))
            check(ranked.isNotEmpty()) { "No AVC surface encoder supports ${size.width}x${size.height}" }
            val (selected, codec, inputSurface) = openCodec(ranked)
            val muxer =
                try {
                    MediaMuxer(path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                } catch (error: Throwable) {
                    runCatching { inputSurface.release() }
                    runCatching { codec.release() }
                    throw error
                }
            val callbackThread = HandlerThread("mochi-surface-cb")
            val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "mochi-encoder") }
            val dispatcher = executor.asCoroutineDispatcher()
            try {
                callbackThread.start()
                val callbackHandler = Handler(callbackThread.looper)
                lateinit var encoderThread: Thread
                val blitter =
                    executor
                        .submit<EglSurfaceBlitter> {
                            encoderThread = Thread.currentThread()
                            EglSurfaceBlitter(
                                inputSurface = inputSurface,
                                width = selected.width,
                                height = selected.height,
                                poolCount = POOL_FRAMES,
                                callbackHandler = callbackHandler,
                                checkActive = { if (cancelled()) throw CancellationException("Mochi recording cancelled") },
                            )
                        }.get()
                return AndroidRecordingEncoder(
                    selected = selected,
                    codec = codec,
                    inputSurface = inputSurface,
                    muxer = muxer,
                    encoderExecutor = executor,
                    encoderDispatcher = dispatcher,
                    encoderThread = encoderThread,
                    callbackThread = callbackThread,
                    blitter = blitter,
                    cancelled = cancelled,
                )
            } catch (error: Throwable) {
                runCatching { callbackThread.quitSafely() }
                runCatching { dispatcher.close() }
                runCatching { inputSurface.release() }
                runCatching { codec.release() }
                runCatching { muxer.release() }
                throw error
            }
        }

        private fun openCodec(ranked: List<SelectedAvcEncoder>): Triple<SelectedAvcEncoder, MediaCodec, Surface> {
            var lastError: Throwable? = null
            for (candidate in ranked) {
                val operatingRates =
                    if (candidate.hardwareAccelerated && candidate.supportsTargetRate) {
                        listOf(true, false)
                    } else {
                        listOf(false)
                    }
                for (setOperatingRate in operatingRates) {
                    var codec: MediaCodec? = null
                    var surface: Surface? = null
                    try {
                        val format = createVideoFormat(candidate, setOperatingRate)
                        val instance = MediaCodec.createByCodecName(candidate.name)
                        codec = instance
                        instance.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        val input = instance.createInputSurface()
                        surface = input
                        instance.start()
                        return Triple(candidate, instance, input)
                    } catch (error: Throwable) {
                        lastError = error
                        runCatching { surface?.release() }
                        runCatching { codec?.release() }
                    }
                }
            }
            throw IllegalStateException("Could not configure a Mochi AVC surface encoder", lastError)
        }

        private fun createVideoFormat(
            selected: SelectedAvcEncoder,
            setOperatingRate: Boolean,
        ): MediaFormat =
            MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, selected.width, selected.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, RecordingSize(selected.width, selected.height).bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, RECORDING_FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
                if (setOperatingRate) {
                    setInteger(MediaFormat.KEY_OPERATING_RATE, RECORDING_FRAME_RATE)
                }
            }
    }
}

private class AndroidFrame(
    val slot: FrameSlot,
    private val onRelease: (FrameSlot, Boolean) -> Unit,
) : RecordingFrame {
    private val released = AtomicBoolean(false)

    @Volatile
    var consumed: Boolean = false

    override fun release() {
        if (released.compareAndSet(false, true)) onRelease(slot, consumed)
    }
}

private class FrameSlot(
    val textureId: Int,
    val surfaceTexture: SurfaceTexture,
    val surface: Surface,
) {
    private val frameLock = ReentrantLock()
    private val frameReady = frameLock.newCondition()
    private var availableCount = 0

    fun onFrameAvailable() {
        frameLock.lock()
        try {
            availableCount++
            frameReady.signalAll()
        } finally {
            frameLock.unlock()
        }
    }

    fun tryTakeAvailableFrame(): Boolean {
        frameLock.lock()
        return try {
            if (availableCount > 0) {
                availableCount--
                true
            } else {
                false
            }
        } finally {
            frameLock.unlock()
        }
    }

    fun awaitAvailableFrame(
        timeoutNanos: Long,
        checkActive: () -> Unit,
    ) {
        val deadline = System.nanoTime() + timeoutNanos
        frameLock.lock()
        try {
            while (availableCount == 0) {
                checkActive()
                val remainingNs = deadline - System.nanoTime()
                if (remainingNs <= 0L) error("Timed out waiting for rendered Mochi frame")
                frameReady.await(minOf(remainingNs, 5_000_000L), TimeUnit.NANOSECONDS)
            }
            availableCount--
        } finally {
            frameLock.unlock()
        }
    }

    fun wake() {
        frameLock.lock()
        try {
            frameReady.signalAll()
        } finally {
            frameLock.unlock()
        }
    }

    fun release() {
        runCatching { surface.release() }
        runCatching { surfaceTexture.setOnFrameAvailableListener(null) }
        runCatching { surfaceTexture.release() }
    }
}

/** Owns the EGL context, external-OES shader program and [FrameSlot] textures on the single encoder thread. */
private class EglSurfaceBlitter(
    inputSurface: Surface,
    private val width: Int,
    private val height: Int,
    poolCount: Int,
    callbackHandler: Handler,
    checkActive: () -> Unit,
) {
    private val eglDisplay: EGLDisplay
    private val eglContext: EGLContext
    private val eglSurface: EGLSurface
    private val program: Int
    private val aPosition: Int
    private val aTextureCoord: Int
    private val uTexMatrix: Int
    private val uTexture: Int
    private val textureIds: IntArray
    private val vertexBuffer: FloatBuffer = directFloatBuffer(FULLSCREEN_POSITIONS)
    private val texCoordBuffer: FloatBuffer = directFloatBuffer(FULLSCREEN_TEX_COORDS)
    private val texMatrix = FloatArray(16)
    val slots: List<FrameSlot>

    init {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "Unable to get EGL display" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "Unable to initialize EGL14" }
        eglDisplay = display

        var context: EGLContext = EGL14.EGL_NO_CONTEXT
        var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        var shaderProgram = 0
        val createdTextures = IntArray(poolCount)
        val createdSlots = mutableListOf<FrameSlot>()
        try {
            val config = chooseEglConfig(display)
            context =
                EGL14.eglCreateContext(
                    display,
                    config,
                    EGL14.EGL_NO_CONTEXT,
                    intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                    0,
                )
            check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed: 0x${EGL14.eglGetError().toString(16)}" }
            surface = EGL14.eglCreateWindowSurface(display, config, inputSurface, intArrayOf(EGL14.EGL_NONE), 0)
            check(surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed: 0x${EGL14.eglGetError().toString(16)}" }
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) {
                "eglMakeCurrent failed: 0x${EGL14.eglGetError().toString(16)}"
            }

            GLES20.glDisable(GLES20.GL_DEPTH_TEST)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glDisable(GLES20.GL_BLEND)

            shaderProgram = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            aPosition = GLES20.glGetAttribLocation(shaderProgram, "aPosition")
            aTextureCoord = GLES20.glGetAttribLocation(shaderProgram, "aTextureCoord")
            uTexMatrix = GLES20.glGetUniformLocation(shaderProgram, "uTexMatrix")
            uTexture = GLES20.glGetUniformLocation(shaderProgram, "sTexture")
            check(aPosition >= 0 && aTextureCoord >= 0 && uTexMatrix >= 0 && uTexture >= 0) { "Missing GL shader attribute/uniform" }

            GLES20.glGenTextures(poolCount, createdTextures, 0)
            for (texId in createdTextures) {
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texId)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                val st = SurfaceTexture(texId).apply { setDefaultBufferSize(width, height) }
                val slot = FrameSlot(texId, st, Surface(st))
                createdSlots += slot
                st.setOnFrameAvailableListener({ slot.onFrameAvailable() }, callbackHandler)
                // Warm up HwuiContext and RenderThread off the main thread during Preparing to avoid first-frame stalls.
                val warmupCanvas = slot.surface.lockHardwareCanvas()
                try {
                    warmupCanvas.drawColor(Color.BLACK)
                } finally {
                    slot.surface.unlockCanvasAndPost(warmupCanvas)
                }
                slot.awaitAvailableFrame(WARMUP_TIMEOUT_NANOS, checkActive)
                st.updateTexImage()
            }
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

            eglContext = context
            eglSurface = surface
            program = shaderProgram
            textureIds = createdTextures
            slots = createdSlots
        } catch (error: Throwable) {
            createdSlots.forEach { it.release() }
            if (createdTextures.any { it != 0 }) runCatching { GLES20.glDeleteTextures(createdTextures.size, createdTextures, 0) }
            if (shaderProgram != 0) runCatching { GLES20.glDeleteProgram(shaderProgram) }
            runCatching { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
            if (surface != EGL14.EGL_NO_SURFACE) runCatching { EGL14.eglDestroySurface(display, surface) }
            if (context != EGL14.EGL_NO_CONTEXT) runCatching { EGL14.eglDestroyContext(display, context) }
            runCatching { EGL14.eglTerminate(display) }
            throw error
        }
    }

    fun blit(
        slot: FrameSlot,
        timestampMicros: Long,
        onConsumed: () -> Unit,
    ) {
        slot.surfaceTexture.updateTexImage()
        onConsumed()
        slot.surfaceTexture.getTransformMatrix(texMatrix)

        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, slot.textureId)
        GLES20.glUniform1i(uTexture, 0)
        GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0)

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(aTextureCoord)
        GLES20.glVertexAttribPointer(aTextureCoord, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTextureCoord)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, timestampMicros * 1_000L)
        check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
            "eglSwapBuffers failed: 0x${EGL14.eglGetError().toString(16)}"
        }
    }

    fun release() {
        slots.forEach { it.release() }
        runCatching { GLES20.glDeleteTextures(textureIds.size, textureIds, 0) }
        runCatching { GLES20.glDeleteProgram(program) }
        runCatching { EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
        runCatching { EGL14.eglDestroySurface(eglDisplay, eglSurface) }
        runCatching { EGL14.eglDestroyContext(eglDisplay, eglContext) }
        runCatching { EGL14.eglTerminate(eglDisplay) }
    }

    private companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142
        private const val WARMUP_TIMEOUT_NANOS = 5_000_000_000L

        private val FULLSCREEN_POSITIONS =
            floatArrayOf(
                -1f,
                -1f,
                1f,
                -1f,
                -1f,
                1f,
                1f,
                1f,
            )

        private val FULLSCREEN_TEX_COORDS =
            floatArrayOf(
                0f,
                0f,
                1f,
                0f,
                0f,
                1f,
                1f,
                1f,
            )

        private const val VERTEX_SHADER =
            """
            attribute vec4 aPosition;
            attribute vec4 aTextureCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTextureCoord;
            void main() {
                gl_Position = aPosition;
                vTextureCoord = (uTexMatrix * aTextureCoord).xy;
            }
            """

        private const val FRAGMENT_SHADER =
            """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTextureCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTextureCoord);
            }
            """

        private fun chooseEglConfig(display: EGLDisplay): EGLConfig {
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            val recordable =
                intArrayOf(
                    EGL14.EGL_RED_SIZE,
                    8,
                    EGL14.EGL_GREEN_SIZE,
                    8,
                    EGL14.EGL_BLUE_SIZE,
                    8,
                    EGL14.EGL_ALPHA_SIZE,
                    8,
                    EGL14.EGL_SURFACE_TYPE,
                    EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RENDERABLE_TYPE,
                    EGL14.EGL_OPENGL_ES2_BIT,
                    EGL_RECORDABLE_ANDROID,
                    1,
                    EGL14.EGL_NONE,
                )
            if (EGL14.eglChooseConfig(display, recordable, 0, configs, 0, 1, count, 0) && count[0] > 0 && configs[0] != null) {
                return checkNotNull(configs[0])
            }
            val fallback =
                intArrayOf(
                    EGL14.EGL_RED_SIZE,
                    8,
                    EGL14.EGL_GREEN_SIZE,
                    8,
                    EGL14.EGL_BLUE_SIZE,
                    8,
                    EGL14.EGL_ALPHA_SIZE,
                    8,
                    EGL14.EGL_SURFACE_TYPE,
                    EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_RENDERABLE_TYPE,
                    EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_NONE,
                )
            check(EGL14.eglChooseConfig(display, fallback, 0, configs, 0, 1, count, 0) && count[0] > 0 && configs[0] != null) {
                "Unable to choose an RGB8888 ES2 EGLConfig"
            }
            return checkNotNull(configs[0])
        }

        private fun createProgram(
            vertexSource: String,
            fragmentSource: String,
        ): Int {
            val vertexShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSource)
            val fragmentShader =
                try {
                    compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
                } catch (error: Throwable) {
                    GLES20.glDeleteShader(vertexShader)
                    throw error
                }
            val program = GLES20.glCreateProgram()
            try {
                check(program != 0) { "glCreateProgram failed" }
                GLES20.glAttachShader(program, vertexShader)
                GLES20.glAttachShader(program, fragmentShader)
                GLES20.glLinkProgram(program)
                val status = IntArray(1)
                GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
                check(status[0] == GLES20.GL_TRUE) { "glLinkProgram failed: ${GLES20.glGetProgramInfoLog(program)}" }
                return program
            } catch (error: Throwable) {
                if (program != 0) GLES20.glDeleteProgram(program)
                throw error
            } finally {
                GLES20.glDeleteShader(vertexShader)
                GLES20.glDeleteShader(fragmentShader)
            }
        }

        private fun compileShader(
            type: Int,
            source: String,
        ): Int {
            val shader = GLES20.glCreateShader(type)
            check(shader != 0) { "glCreateShader failed for $type" }
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] != GLES20.GL_TRUE) {
                val info = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                error("glCompileShader failed: $info")
            }
            return shader
        }

        private fun directFloatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer
                .allocateDirect(values.size * Float.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(values)
                    position(0)
                }
    }
}

/** One log line per clip for device measurement: render/append cost, output sample count, and encoded slot gaps. */
internal class AndroidRecordingStats {
    private var renders = 0
    private var renderTotal = 0L
    private var renderMax = 0L
    private var appends = 0
    private var appendTotal = 0L
    private var appendMax = 0L
    private var lastMicros = -1L
    private var gaps = 0
    private var firstMicros = -1L

    @Synchronized
    fun rendered(micros: Long) {
        renders++
        renderTotal += micros
        renderMax = maxOf(renderMax, micros)
    }

    @Synchronized
    fun appended(
        timestampMicros: Long,
        micros: Long,
    ) {
        if (firstMicros < 0) firstMicros = timestampMicros
        if (lastMicros >= 0 && timestampMicros - lastMicros > 1_000_000 / RECORDING_FRAME_RATE + 1) gaps++
        lastMicros = timestampMicros
        appends++
        appendTotal += micros
        appendMax = maxOf(appendMax, micros)
    }

    @Synchronized
    fun summary(samples: Int): String {
        val seconds = if (firstMicros >= 0 && lastMicros > firstMicros) (lastMicros - firstMicros) / 1e6 else 0.0
        val fps = if (seconds > 0.0) (appends - 1) / seconds else 0.0
        return "renders=$renders renderAvgUs=${renderTotal / maxOf(renders, 1)} renderMaxUs=$renderMax " +
            "appends=$appends appendAvgUs=${appendTotal / maxOf(appends, 1)} appendMaxUs=$appendMax " +
            "samples=$samples durationS=$seconds encodedFps=$fps slotGaps=$gaps"
    }
}

private inline fun <T> traceSection(
    label: String,
    block: () -> T,
): T {
    Trace.beginSection(label)
    return try {
        block()
    } finally {
        Trace.endSection()
    }
}

@file:OptIn(kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.media

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.studioham.icec.media.graphics.createLinearImageShader
import com.studioham.icec.media.graphics.drawMeshGrid
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cValue
import kotlinx.cinterop.interpretObjCPointer
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.objcPtr
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterInputPixelBufferAdaptor
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVAssetWriterStatusWriting
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVVideoAllowFrameReorderingKey
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoExpectedSourceFrameRateKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoMaxKeyFrameIntervalKey
import platform.AVFoundation.AVVideoProfileLevelH264HighAutoLevel
import platform.AVFoundation.AVVideoProfileLevelKey
import platform.AVFoundation.AVVideoWidthKey
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringRef
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.CVMetalTextureCacheCreate
import platform.CoreVideo.CVMetalTextureCacheCreateTextureFromImage
import platform.CoreVideo.CVMetalTextureCacheRef
import platform.CoreVideo.CVMetalTextureCacheRefVar
import platform.CoreVideo.CVMetalTextureGetTexture
import platform.CoreVideo.CVMetalTextureRef
import platform.CoreVideo.CVMetalTextureRefVar
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferPoolCreatePixelBufferWithAuxAttributes
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferHeightKey
import platform.CoreVideo.kCVPixelBufferIOSurfacePropertiesKey
import platform.CoreVideo.kCVPixelBufferMetalCompatibilityKey
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelBufferPoolAllocationThresholdKey
import platform.CoreVideo.kCVPixelBufferWidthKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.CoreVideo.kCVReturnSuccess
import platform.CoreVideo.kCVReturnWouldExceedAllocationThreshold
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSFileWriteOutOfSpaceError
import platform.Foundation.NSLock
import platform.Foundation.NSNumber
import platform.Foundation.NSPOSIXErrorDomain
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUnderlyingErrorKey
import platform.Metal.MTLBufferProtocol
import platform.Metal.MTLCommandBufferProtocol
import platform.Metal.MTLCommandBufferStatusCompleted
import platform.Metal.MTLCommandBufferStatusError
import platform.Metal.MTLCommandQueueProtocol
import platform.Metal.MTLCreateSystemDefaultDevice
import platform.Metal.MTLDeviceProtocol
import platform.Metal.MTLOrigin
import platform.Metal.MTLPixelFormatBGRA8Unorm
import platform.Metal.MTLResourceStorageModeShared
import platform.Metal.MTLSize
import platform.Metal.MTLTextureProtocol
import platform.posix.ENOSPC
import platform.posix.usleep
import kotlin.concurrent.AtomicInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Composable
actual fun rememberMochiRecorder(): MochiRecorder = rememberOwnedMochiRecorder(IosRecordingBackend)

internal object IosRecordingBackend : RecordingBackend {
    private val files = NSFileManager.defaultManager
    private val directoryLock = NSLock()
    private var cleaned = false

    override fun newFile(): RecordingFile {
        val temp = NSTemporaryDirectory().trimEnd('/')
        checkRecordingSpace(temp)
        val directory = "$temp/$RECORDING_DIRECTORY_NAME"
        directoryLock.lock()
        try {
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                if (!files.createDirectoryAtPath(directory, true, null, error.ptr)) {
                    throw recordingWriteError(error.value)
                }
            }
            if (!cleaned) {
                files
                    .contentsOfDirectoryAtPath(directory, null)
                    ?.filterIsInstance<String>()
                    ?.filter { it.startsWith("clip-") && it.endsWith(".mp4") }
                    ?.forEach { files.removeItemAtPath("$directory/$it", null) }
                cleaned = true
            }
        } finally {
            directoryLock.unlock()
        }
        return object : RecordingFile {
            override val path = "$directory/clip-${NSUUID().UUIDString}.mp4"

            override fun checkSpace() = checkRecordingSpace(directory)

            override fun delete() {
                check(files.removeItemAtPath(path, null) || !files.fileExistsAtPath(path)) { "Could not remove the temporary Mochi clip" }
            }
        }
    }

    override fun open(
        path: String,
        size: RecordingSize,
        cancelled: () -> Boolean,
    ): RecordingEncoder = IosRecordingEncoder.open(path, size, cancelled)
}

private fun checkRecordingSpace(directory: String) {
    val value = NSFileManager.defaultManager.attributesOfFileSystemForPath(directory, null)?.get(NSFileSystemFreeSize)
    val bytes =
        when (value) {
            is NSNumber -> value.longLongValue
            is Number -> value.toLong()
            else -> error("Could not read temporary recording space")
        }
    if (bytes < RECORDING_MIN_FREE_BYTES) throw RecordingStorageException()
}

private fun recordingWriteError(error: NSError?): Exception {
    val outOfSpace =
        generateSequence(error) { it.userInfo[NSUnderlyingErrorKey] as? NSError }.any {
            (it.domain == NSCocoaErrorDomain && it.code == NSFileWriteOutOfSpaceError) ||
                (it.domain == NSPOSIXErrorDomain && it.code == ENOSPC.toLong())
        }
    return if (outOfSpace) {
        RecordingStorageException()
    } else {
        IllegalStateException(error?.localizedDescription ?: "Mochi recording write failed")
    }
}

/**
 * Renders each photo layer with a Skia Metal context straight into an IOSurface pixel buffer from the writer's pool,
 * so no frame passes through the CPU. Skia and the pool are used under [lock] by the main-thread renderer and the
 * encoder thread.
 */
private class IosRecordingEncoder(
    private val writer: AVAssetWriter,
    private val input: AVAssetWriterInput,
    private val adaptor: AVAssetWriterInputPixelBufferAdaptor,
    private val size: RecordingSize,
    private val cancelled: () -> Boolean,
) : RecordingEncoder {
    private val lock = NSLock()
    private var closed = false
    private val gpu = MetalFrames.create()
    private val drawScope = CanvasDrawScope()
    private val poolLimit: CFDictionaryRef =
        checkNotNull(CFBridgingRetain(mapOf(cfKey(kCVPixelBufferPoolAllocationThresholdKey) to POOL_FRAMES))).reinterpret()
    private val stats = RecordingStats()

    override fun render(layer: GraphicsLayer): RecordingFrame? {
        val started = TimeSource.Monotonic.markNow()
        lock.lock()
        try {
            if (closed || writer.status != AVAssetWriterStatusWriting || !input.readyForMoreMediaData) return null
            val buffer = poolBuffer() ?: return null
            val texture =
                try {
                    draw(buffer) { paint(it, layer) }
                } catch (error: Throwable) {
                    CVPixelBufferRelease(buffer)
                    throw error
                }
            stats.rendered(started.elapsedNow().inWholeMicroseconds)
            return IosFrame(buffer, texture)
        } finally {
            lock.unlock()
        }
    }

    /**
     * Encoder thread, during Preparing. Draws the renderer's kinds of operations once into a pool frame, so the first
     * captured frame does not pay Metal pipeline compiling and IOSurface allocation on the main thread. Best effort:
     * a failure here leaves the first real frame to pay the cost.
     */
    fun warmUp() {
        val started = TimeSource.Monotonic.markNow()
        lock.lock()
        try {
            if (closed) return
            val buffer = poolBuffer() ?: return
            try {
                val texture = draw(buffer) { warmUpScene(it) }
                try {
                    if (texture != null) gpu?.fence(texture)?.awaitBlocking(WARM_UP_WAIT_MILLIS)
                } finally {
                    texture?.let { CFRelease(it) }
                }
            } finally {
                CVPixelBufferRelease(buffer)
            }
        } catch (_: Exception) {
            return
        } finally {
            lock.unlock()
        }
        stats.warmed(started.elapsedNow().inWholeMicroseconds)
    }

    private fun warmUpScene(surface: Surface) {
        surface.canvas.clear(OPAQUE_BLACK)
        val image = ImageBitmap(WARM_UP_PIXELS, WARM_UP_PIXELS)
        val shader = createLinearImageShader(image)
        val edge = WARM_UP_PIXELS.toFloat()
        val vertices =
            Vertices(
                VertexMode.Triangles,
                listOf(Offset.Zero, Offset(edge, 0f), Offset(0f, edge)),
                listOf(Offset.Zero, Offset(edge, 0f), Offset(0f, edge)),
                List(3) { Color.White },
                listOf(0, 1, 2),
            )
        val canvas = surface.canvas.asComposeCanvas()
        val bounds = Rect(0f, 0f, edge, edge)
        // The same operation kinds as MochiRenderer and the Mask overlay: clip, image, layer, image rect, two meshes.
        canvas.save()
        canvas.clipRect(bounds)
        canvas.drawImage(image, Offset.Zero, Paint())
        canvas.saveLayer(bounds, Paint())
        canvas.drawImageRect(image, IntOffset.Zero, IntSize(WARM_UP_PIXELS, WARM_UP_PIXELS), IntOffset.Zero, IntSize(8, 8), Paint())
        canvas.drawMeshGrid(image, 1, 1, FloatArray(0), Paint(), { vertices }, { shader })
        canvas.drawMeshGrid(image, 1, 1, FloatArray(0), Paint().apply { blendMode = BlendMode.SrcIn }, { vertices }, { shader })
        canvas.restore()
        canvas.restore()
    }

    private fun poolBuffer(): CVPixelBufferRef? =
        memScoped {
            val output = alloc<CVPixelBufferRefVar>()
            val pool = adaptor.pixelBufferPool ?: return null
            when (CVPixelBufferPoolCreatePixelBufferWithAuxAttributes(null, pool, poolLimit, output.ptr)) {
                kCVReturnSuccess -> checkNotNull(output.value)
                kCVReturnWouldExceedAllocationThreshold -> null
                else -> error("Could not allocate a Mochi video frame")
            }
        }

    /** Returns the frame's CoreVideo Metal texture, held until the GPU finished it, or null for the CPU path. */
    private fun draw(
        buffer: CVPixelBufferRef,
        paint: (Surface) -> Unit,
    ): CVMetalTextureRef? {
        if (gpu != null) return gpu.draw(buffer, size, paint)
        drawOnCpu(buffer, paint)
        return null
    }

    /** Only where Metal is missing, such as a simulator test process: Skia draws straight into the locked buffer. */
    private fun drawOnCpu(
        buffer: CVPixelBufferRef,
        paint: (Surface) -> Unit,
    ) {
        check(CVPixelBufferLockBaseAddress(buffer, 0uL) == kCVReturnSuccess)
        try {
            val info = ImageInfo(size.width, size.height, ColorType.BGRA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB)
            val pixels = checkNotNull(CVPixelBufferGetBaseAddress(buffer)).rawValue
            val surface = Surface.makeRasterDirect(info, pixels, CVPixelBufferGetBytesPerRow(buffer).toInt())
            try {
                paint(surface)
            } finally {
                surface.close()
            }
        } finally {
            CVPixelBufferUnlockBaseAddress(buffer, 0uL)
        }
    }

    private fun paint(
        surface: Surface,
        layer: GraphicsLayer,
    ) {
        // MP4 frames are opaque: transparent photo pixels become black.
        surface.canvas.clear(OPAQUE_BLACK)
        val layerSize = layer.size
        if (layerSize.width <= 0 || layerSize.height <= 0) return
        val frameSize = Size(size.width.toFloat(), size.height.toFloat())
        drawScope.draw(Density(1f), LayoutDirection.Ltr, surface.canvas.asComposeCanvas(), frameSize) {
            scale(frameSize.width / layerSize.width, frameSize.height / layerSize.height, Offset.Zero) {
                drawLayer(layer)
            }
        }
    }

    override suspend fun append(
        frame: RecordingFrame,
        timestampMicros: Long,
    ) {
        frame as IosFrame
        val buffer = frame.buffer
        val started = TimeSource.Monotonic.markNow()
        while (!input.readyForMoreMediaData) {
            checkActive()
            if (writer.status != AVAssetWriterStatusWriting) throw recordingWriteError(writer.error)
            check(started.elapsedNow() < encoderTimeout) { "Timed out waiting for the Mochi video writer" }
            delay(2)
        }
        checkActive()
        val texture = frame.texture
        if (gpu != null && texture != null) {
            // The main thread submitted this frame without waiting. Suspend, never block, until its GPU work is done:
            // a thread blocked inside a Skiko call cannot reach a Kotlin GC safepoint (simulator P0 deadlock).
            val waitStarted = TimeSource.Monotonic.markNow()
            val fence = gpu.fence(texture)
            while (!fence.done) {
                checkActive()
                check(waitStarted.elapsedNow() < encoderTimeout) { "Timed out waiting for a Mochi video frame on the GPU" }
                delay(1)
            }
            stats.waited(waitStarted.elapsedNow().inWholeMicroseconds)
        }
        if (!adaptor.appendPixelBuffer(buffer, CMTimeMake(timestampMicros, 1_000_000))) {
            throw recordingWriteError(writer.error)
        }
        stats.appended(timestampMicros, started.elapsedNow().inWholeMicroseconds)
    }

    override suspend fun finish(endMicros: Long) {
        checkActive()
        writer.endSessionAtSourceTime(CMTimeMake(endMicros, 1_000_000))
        input.markAsFinished()
        val finished = CompletableDeferred<Unit>()
        writer.finishWritingWithCompletionHandler { finished.complete(Unit) }
        val start = TimeSource.Monotonic.markNow()
        while (!finished.isCompleted && start.elapsedNow() < encoderTimeout) {
            checkActive()
            delay(5)
        }
        check(finished.isCompleted) { "Timed out finalizing the Mochi clip" }
        if (writer.status != AVAssetWriterStatusCompleted) throw recordingWriteError(writer.error)
        println("MochiRecorder ${size.width}x${size.height} metal=${gpu != null} ${stats.summary()}")
    }

    override fun close() {
        lock.lock()
        try {
            if (closed) return
            closed = true
            try {
                if (writer.status == AVAssetWriterStatusWriting) writer.cancelWriting()
            } finally {
                // Waits safely for submitted frames, so no GPU work outlives the context.
                gpu?.close()
                CFRelease(poolLimit)
            }
        } finally {
            lock.unlock()
        }
    }

    private fun checkActive() {
        if (cancelled()) throw CancellationException("Mochi recording cancelled")
    }

    companion object {
        private val encoderTimeout = 10.seconds
        private const val POOL_FRAMES = 4
        private const val WARM_UP_PIXELS = 16
        private const val WARM_UP_WAIT_MILLIS = 2_000L
        private const val OPAQUE_BLACK = 0xFF000000.toInt()

        fun open(
            path: String,
            size: RecordingSize,
            cancelled: () -> Boolean,
        ): IosRecordingEncoder {
            val writer =
                memScoped {
                    val error = alloc<ObjCObjectVar<NSError?>>()
                    runCatching { AVAssetWriter(NSURL.fileURLWithPath(path), AVFileTypeMPEG4, error.ptr) }
                        .getOrElse { throw recordingWriteError(error.value) }
                }
            val settings =
                mapOf<Any?, Any?>(
                    AVVideoCodecKey to AVVideoCodecTypeH264,
                    AVVideoWidthKey to size.width,
                    AVVideoHeightKey to size.height,
                    AVVideoCompressionPropertiesKey to
                        mapOf(
                            AVVideoAverageBitRateKey to size.bitrate,
                            AVVideoExpectedSourceFrameRateKey to RECORDING_FRAME_RATE,
                            AVVideoMaxKeyFrameIntervalKey to RECORDING_FRAME_RATE,
                            AVVideoProfileLevelKey to AVVideoProfileLevelH264HighAutoLevel,
                            AVVideoAllowFrameReorderingKey to false,
                        ),
                )
            val input = AVAssetWriterInput(AVMediaTypeVideo, settings).apply { expectsMediaDataInRealTime = true }
            val adaptor =
                AVAssetWriterInputPixelBufferAdaptor(
                    input,
                    mapOf(
                        cfKey(kCVPixelBufferPixelFormatTypeKey) to kCVPixelFormatType_32BGRA.toLong(),
                        cfKey(kCVPixelBufferWidthKey) to size.width,
                        cfKey(kCVPixelBufferHeightKey) to size.height,
                        cfKey(kCVPixelBufferMetalCompatibilityKey) to true,
                        cfKey(kCVPixelBufferIOSurfacePropertiesKey) to emptyMap<Any?, Any?>(),
                    ),
                )
            try {
                check(writer.canAddInput(input))
                writer.addInput(input)
                if (!writer.startWriting()) throw recordingWriteError(writer.error)
                writer.startSessionAtSourceTime(CMTimeMake(0, 1_000_000))
                return IosRecordingEncoder(writer, input, adaptor, size, cancelled).also { it.warmUp() }
            } catch (error: Throwable) {
                if (writer.status == AVAssetWriterStatusWriting) writer.cancelWriting()
                throw error
            }
        }
    }
}

/** A Skia Metal context that draws into IOSurface pixel buffers through a CoreVideo texture cache. */
private class MetalFrames(
    device: MTLDeviceProtocol,
    private val queue: MTLCommandQueueProtocol,
) {
    private val probe: MTLBufferProtocol = checkNotNull(device.newBufferWithLength(4uL, MTLResourceStorageModeShared))
    private var lastTexture: CVMetalTextureRef? = null
    private val context = DirectContext.makeMetal(device.objcPtr(), queue.objcPtr())
    private val textureCache: CVMetalTextureCacheRef =
        memScoped {
            val cache = alloc<CVMetalTextureCacheRefVar>()
            // CoreVideo takes the forward-declared protocol type for the same device object.
            val cvDevice = interpretObjCPointer<objcnames.protocols.MTLDeviceProtocol>(device.objcPtr())
            check(CVMetalTextureCacheCreate(null, null, cvDevice, null, cache.ptr) == kCVReturnSuccess)
            checkNotNull(cache.value)
        }

    /** Draws and submits without waiting. The caller owns the returned texture until a [fence] on it is done. */
    fun draw(
        buffer: CVPixelBufferRef,
        size: RecordingSize,
        paint: (Surface) -> Unit,
    ): CVMetalTextureRef {
        val texture =
            memScoped {
                val output = alloc<CVMetalTextureRefVar>()
                val result =
                    CVMetalTextureCacheCreateTextureFromImage(
                        null,
                        textureCache,
                        buffer,
                        null,
                        MTLPixelFormatBGRA8Unorm,
                        size.width.toULong(),
                        size.height.toULong(),
                        0uL,
                        output.ptr,
                    )
                check(result == kCVReturnSuccess) { "Could not map a Mochi video frame" }
                checkNotNull(output.value)
            }
        try {
            val metalTexture = checkNotNull(CVMetalTextureGetTexture(texture))
            val target = BackendRenderTarget.makeMetal(size.width, size.height, metalTexture.objcPtr())
            try {
                val surface =
                    checkNotNull(
                        Surface.makeFromBackendRenderTarget(
                            context,
                            target,
                            SurfaceOrigin.TOP_LEFT,
                            SurfaceColorFormat.BGRA_8888,
                            ColorSpace.sRGB,
                            null,
                        ),
                    ) { "Could not wrap a Mochi video frame" }
                try {
                    paint(surface)
                    context.flushAndSubmit(surface, false)
                    lastTexture?.let { CFRelease(it) }
                    lastTexture = texture.also { CFRetain(it) }
                } finally {
                    surface.close()
                }
            } finally {
                target.close()
            }
        } catch (error: Throwable) {
            // The Metal command buffer keeps its own reference to the texture until the GPU finishes.
            CFRelease(texture)
            throw error
        }
        return texture
    }

    /**
     * Commits a one-pixel copy that reads [texture] on the same queue. Metal hazard tracking runs it after the draw
     * that wrote the texture, and each fence also writes the same probe after the previous one, so its completion
     * means that frame and every earlier fence are finished. Only plain cinterop calls here: unlike a blocking Skiko
     * DirectContext.submit(true), polling it never holds a Kotlin thread outside a GC safepoint.
     */
    fun fence(texture: CVMetalTextureRef): GpuFence {
        val metalTexture = interpretObjCPointer<MTLTextureProtocol>(checkNotNull(CVMetalTextureGetTexture(texture)).objcPtr())
        val commands = checkNotNull(queue.commandBuffer())
        val blit = checkNotNull(commands.blitCommandEncoder())
        blit.copyFromTexture(
            metalTexture,
            0uL,
            0uL,
            cValue<MTLOrigin>(),
            cValue<MTLSize> {
                width = 1uL
                height = 1uL
                depth = 1uL
            },
            probe,
            0uL,
            4uL,
            4uL,
        )
        blit.endEncoding()
        commands.commit()
        return GpuFence(commands)
    }

    /** Waits safely for the last drawn frame, then frees the context; abandons it if the GPU never finished. */
    fun close() {
        val last = lastTexture
        val finished = last == null || fence(last).awaitBlocking(CLOSE_WAIT_MILLIS)
        if (!finished) context.abandon()
        context.close()
        last?.let { CFRelease(it) }
        CFRelease(textureCache)
    }

    companion object {
        private const val CLOSE_WAIT_MILLIS = 2_000L

        fun create(): MetalFrames? {
            val device = MTLCreateSystemDefaultDevice() ?: return null
            return MetalFrames(device, checkNotNull(device.newCommandQueue()))
        }
    }
}

/** A committed Metal command buffer, polled without blocking inside native code. */
private class GpuFence(
    private val commands: MTLCommandBufferProtocol,
) {
    val done: Boolean
        get() =
            when (commands.status) {
                MTLCommandBufferStatusCompleted -> true
                MTLCommandBufferStatusError -> error("Mochi video frame failed on the GPU: ${commands.error?.localizedDescription}")
                else -> false
            }

    /** Polls with usleep, a native call, so the Kotlin GC can suspend this thread between polls. */
    fun awaitBlocking(timeoutMillis: Long): Boolean {
        val started = TimeSource.Monotonic.markNow()
        while (!done) {
            if (started.elapsedNow().inWholeMilliseconds >= timeoutMillis) return false
            usleep(500u)
        }
        return true
    }
}

/**
 * A frame waiting for the encoder. The Metal command buffer retains the IOSurface texture, and the GPU queue orders
 * a reused buffer's next draw after this one, so releasing a dropped frame early is safe.
 */
private class IosFrame(
    val buffer: CVPixelBufferRef,
    val texture: CVMetalTextureRef?,
) : RecordingFrame {
    private val released = AtomicInt(0)

    override fun release() {
        if (!released.compareAndSet(0, 1)) return
        texture?.let { CFRelease(it) }
        CVPixelBufferRelease(buffer)
    }
}

/** One log line per clip for device measurement: render and append cost and the encoded slot gaps. */
private class RecordingStats {
    private var renders = 0
    private var renderTotal = 0L
    private var renderMax = 0L
    private var appends = 0
    private var appendTotal = 0L
    private var appendMax = 0L
    private var lastMicros = -1L
    private var gaps = 0
    private var firstMicros = -1L
    private var warmMicros = -1L
    private var firstRender = -1L
    private var waits = 0
    private var waitTotal = 0L
    private var waitMax = 0L

    fun warmed(micros: Long) {
        warmMicros = micros
    }

    fun waited(micros: Long) {
        waits++
        waitTotal += micros
        waitMax = maxOf(waitMax, micros)
    }

    fun rendered(micros: Long) {
        if (renders == 0) firstRender = micros
        renders++
        renderTotal += micros
        renderMax = maxOf(renderMax, micros)
    }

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

    fun summary(): String {
        val seconds = (lastMicros - firstMicros) / 1e6
        val fps = if (seconds > 0) (appends - 1) / seconds else 0.0
        return "warmUpUs=$warmMicros firstRenderUs=$firstRender renders=$renders " +
            "renderAvgUs=${renderTotal / maxOf(renders, 1)} renderMaxUs=$renderMax " +
            "gpuWaitAvgUs=${waitTotal / maxOf(waits, 1)} gpuWaitMaxUs=$waitMax " +
            "appends=$appends appendAvgUs=${appendTotal / maxOf(appends, 1)} appendMaxUs=$appendMax " +
            "durationS=$seconds encodedFps=$fps slotGaps=$gaps"
    }
}

private fun cfKey(key: CFStringRef?): String = CFBridgingRelease(CFRetain(key)) as String

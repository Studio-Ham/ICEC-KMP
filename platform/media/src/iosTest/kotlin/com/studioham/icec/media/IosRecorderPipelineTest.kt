@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlinx.cinterop.BetaInteropApi::class,
    androidx.compose.ui.InternalComposeUiApi::class,
)

package com.studioham.icec.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SkiaGraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.naturalSize
import platform.AVFoundation.tracksWithMediaType
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Runs the real iOS backend: Skia render (Metal in an app process, raster-direct in a simulator test process),
 * AVAssetWriter H.264, then decodes the clip with AVAssetReader. Synthetic content only, no Photos access.
 */
class IosRecorderPipelineTest {
    /** Deterministic: synthetic 60 Hz timestamps, so file timing and colors are exact on any host. */
    @Test
    fun realEncoderWritesAPhotoOnlySilentSixtyFpsClipWithItsColors() =
        runBlocking {
            withTimeout(60_000) {
                val fixture = Fixture.start()
                val base = 10_000_000_000L
                var accepted = 0
                for (frame in 0 until FRAMES) {
                    fixture.draw(frame)
                    if (fixture.session.tryAppend(fixture.layer, base + frame * 16_666_667L)) accepted++
                    delay(17)
                }
                val clip = fixture.stop()
                val decoded = decode(clip.path)
                println("MochiRecorderPipeline deterministic accepted=$accepted/$FRAMES ${decoded.summary()}")
                assertEquals(0, decoded.audioTracks)
                assertEquals(1920 to 1440, decoded.size)
                assertEquals(accepted, decoded.frames)
                assertTrue(accepted >= FRAMES * 9 / 10, "accepted $accepted of $FRAMES")
                assertTrue(decoded.ptsMicros.zipWithNext().all { (a, b) -> b - a in 16_666..16_667 }, "gaps ${decoded.ptsMicros}")
                assertTrue(decoded.band.all { it < 24 }, "transparent band ${decoded.band}")
                assertTrue(decoded.red.let { (b, g, r) -> r > 200 && g < 50 && b < 50 }, "red ${decoded.red}")
                assertTrue(decoded.blue.let { (b, g, r) -> b > 200 && g < 50 && r < 50 }, "blue ${decoded.blue}")
                assertEquals(decoded.frames, decoded.distinct, "each frame shows a new fixture index")
                if (KEEP_CLIP == null) clip.delete()
            }
        }

    /**
     * Benchmark: absolute 60 Hz wall-clock deadlines and monotonic elapsed timestamps, like the frame clock. It draws
     * fixture index k at deadline k, so the decoded indexes show which deadlines reached the file. Reports cadence;
     * asserts only file integrity, since a slow host legitimately misses deadlines.
     */
    @Test
    fun pacedSixtyHzWallClockBenchmark() =
        runBlocking {
            withTimeout(60_000) {
                val fixture = Fixture.start()
                val clock = TimeSource.Monotonic.markNow()
                var deadline = 0L
                var offered = 0
                var accepted = 0
                var missed = 0L
                while (deadline < PACED_FRAMES) {
                    fixture.draw(deadline.toInt())
                    offered++
                    if (fixture.session.tryAppend(fixture.layer, clock.elapsedNow().inWholeNanoseconds)) accepted++
                    val now = clock.elapsedNow().inWholeNanoseconds
                    val next = now / PERIOD_NANOS + 1
                    missed += next - (deadline + 1)
                    deadline = next
                    delay((next * PERIOD_NANOS - now) / 1_000_000)
                    while (clock.elapsedNow().inWholeNanoseconds < next * PERIOD_NANOS) yield()
                }
                val wall = clock.elapsedNow()
                val clip = fixture.stop()
                val decoded = decode(clip.path)
                val spanSeconds = (decoded.ptsMicros.last() - decoded.ptsMicros.first()) / 1e6 + 1.0 / 60
                val gaps =
                    decoded.ptsMicros
                        .zipWithNext { a, b -> ((b - a + 8_333) / 16_667).toInt() }
                        .groupingBy { it }
                        .eachCount()
                println(
                    "MochiRecorderPipeline paced wallS=${wall.inWholeMilliseconds / 1e3} deadlines=$PACED_FRAMES offered=$offered " +
                        "accepted=$accepted missedDeadlines=$missed uniqueFps=${decoded.distinct / spanSeconds} " +
                        "slotGapCounts=$gaps ${decoded.summary()}",
                )
                assertEquals(0, decoded.audioTracks)
                assertEquals(1920 to 1440, decoded.size)
                assertEquals(accepted, decoded.frames)
                assertTrue(decoded.ptsMicros.zipWithNext().all { (a, b) -> b > a }, "PTS must rise")
                assertTrue(
                    decoded.indexes
                        .filterNotNull()
                        .zipWithNext()
                        .all { (a, b) -> b > a },
                    "indexes ${decoded.indexes}",
                )
                assertEquals(decoded.frames, decoded.distinct, "every encoded frame is a new deadline")
                if (KEEP_CLIP == null) clip.delete()
            }
        }

    /** Device cleanup after the host copied kept clips: the backend's first file removes old clips. */
    @Test
    fun removeKeptClipsWhenAsked() {
        if (platform.posix.getenv("MOCHI_CLEAN_CLIPS") == null) return
        val file = IosRecordingBackend.newFile()
        file.delete()
        val directory = file.path.substringBeforeLast('/')
        val left = NSFileManager.defaultManager.contentsOfDirectoryAtPath(directory, null).orEmpty()
        println("MochiRecorderPipeline cleanup left=$left")
        assertTrue(left.isEmpty(), "clips left $left")
    }

    private class Fixture(
        val graphics: SkiaGraphicsContext,
        val layer: GraphicsLayer,
        val session: MochiRecordingSession,
    ) {
        // A photo-sized texture drawn every frame like the Mochi mesh image.
        private val photo =
            ImageBitmap(SOURCE.width, SOURCE.height).also {
                Canvas(it).drawRect(0f, 0f, SOURCE.width.toFloat(), SOURCE.height.toFloat(), Paint().apply { color = Color.Green })
            }

        /** Draws fixture index [frame]: fine square at frame % STEPS, coarse square at frame / STEPS. */
        fun draw(frame: Int) {
            layer.record(Density(1f), LayoutDirection.Ltr, SOURCE) {
                // Top band left transparent: the clip must show it as opaque black.
                drawRect(Color.Red, Offset(0f, BAND), Size(SOURCE.width / 2f, SOURCE.height - BAND))
                drawRect(Color.Blue, Offset(SOURCE.width / 2f, BAND), Size(SOURCE.width / 2f, SOURCE.height - BAND))
                val strip = IntSize(SOURCE.width, 200)
                drawImage(photo, IntOffset(0, 400), strip, dstOffset = IntOffset(0, 400), dstSize = strip)
                drawRect(Color.White, Offset(squareX(frame % STEPS), FINE_Y), Size(SQUARE, SQUARE))
                drawRect(Color.White, Offset(squareX(frame / STEPS), COARSE_Y), Size(SQUARE, SQUARE))
            }
        }

        suspend fun stop(): MochiRecordingClip {
            val clip = checkNotNull(session.stop()) { "No clip, status ${session.status.value}" }
            graphics.releaseGraphicsLayer(layer)
            return clip
        }

        companion object {
            suspend fun start(): Fixture {
                val graphics = SkiaGraphicsContext(false)
                val session = MochiRecorder(IosRecordingBackend).start(SOURCE.width, SOURCE.height)
                assertEquals(MochiRecordingStatus.Recording, session.status.first { it != MochiRecordingStatus.Preparing })
                assertEquals(1920 to 1440, session.width to session.height)
                return Fixture(graphics, graphics.createGraphicsLayer(), session)
            }
        }
    }

    private data class Decoded(
        val audioTracks: Int,
        val size: Pair<Int, Int>,
        val ptsMicros: List<Long>,
        val band: List<Int>,
        val red: List<Int>,
        val blue: List<Int>,
        val indexes: List<Int?>,
        val bytes: Long,
    ) {
        val frames get() = ptsMicros.size
        val distinct get() = indexes.filterNotNull().toSet().size

        fun summary(): String =
            "frames=$frames distinct=$distinct size=${size.first}x${size.second} audio=$audioTracks bytes=$bytes " +
                "firstPts=${ptsMicros.firstOrNull()} lastPts=${ptsMicros.lastOrNull()} band=$band red=$red blue=$blue"
    }

    private fun decode(path: String): Decoded {
        val asset = AVURLAsset(NSURL.fileURLWithPath(path), null)
        val track = asset.tracksWithMediaType(AVMediaTypeVideo).single() as AVAssetTrack
        val size = track.naturalSize.useContents { width.toInt() to height.toInt() }
        val reader =
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                checkNotNull(AVAssetReader(asset, error.ptr))
            }
        val bgra = CFBridgingRelease(CFRetain(kCVPixelBufferPixelFormatTypeKey)) as String
        val output = AVAssetReaderTrackOutput(track, mapOf(bgra to kCVPixelFormatType_32BGRA.toLong()))
        reader.addOutput(output)
        check(reader.startReading())
        val pts = mutableListOf<Long>()
        var band = emptyList<Int>()
        var red = emptyList<Int>()
        var blue = emptyList<Int>()
        val indexes = mutableListOf<Int?>()
        val scale = 1920.0 / SOURCE.width
        while (true) {
            val sample = output.copyNextSampleBuffer() ?: break
            try {
                pts += CMSampleBufferGetPresentationTimeStamp(sample).useContents { value * 1_000_000 / timescale }
                val image = checkNotNull(CMSampleBufferGetImageBuffer(sample))
                CVPixelBufferLockBaseAddress(image, 1uL)
                try {
                    val base = checkNotNull(CVPixelBufferGetBaseAddress(image)).reinterpret<UByteVar>()
                    val stride = CVPixelBufferGetBytesPerRow(image).toInt()
                    check(CVPixelBufferGetWidth(image).toInt() == 1920 && CVPixelBufferGetHeight(image).toInt() == 1440)

                    fun pixel(
                        x: Double,
                        y: Double,
                    ): List<Int> {
                        val offset = (y * scale).toInt() * stride + (x * scale).toInt() * 4
                        return (0..2).map { base[offset + it].toInt() }
                    }

                    // The first white column on a square's row, back in source pixels, gives its step.
                    fun step(y: Float): Int? {
                        val row = y + SQUARE / 2.0
                        val left = (0 until 1920).firstOrNull { x -> pixel(x / scale, row).all { it > 200 } } ?: return null
                        return ((left / scale - SQUARE_X0) / SQUARE_STEP).roundToInt()
                    }
                    if (pts.size == 1) {
                        band = pixel(1024.0, 60.0)
                        red = pixel(300.0, 1200.0)
                        blue = pixel(1700.0, 1200.0)
                    }
                    val fine = step(FINE_Y)
                    val coarse = step(COARSE_Y)
                    indexes += if (fine != null && coarse != null) coarse * STEPS + fine else null
                } finally {
                    CVPixelBufferUnlockBaseAddress(image, 1uL)
                }
            } finally {
                CFRelease(sample)
            }
        }
        val audio = asset.tracksWithMediaType(AVMediaTypeAudio).size
        val bytes = (NSFileManager.defaultManager.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: -1
        return Decoded(audio, size, pts, band, red, blue, indexes, bytes)
    }

    private companion object {
        val SOURCE = IntSize(2048, 1536)
        const val FRAMES = 90
        const val PACED_FRAMES = 180L
        const val PERIOD_NANOS = 1_000_000_000L / 60
        const val BAND = 120f
        const val SQUARE = 96f
        const val SQUARE_X0 = 64f
        const val SQUARE_STEP = 16f
        const val STEPS = 118
        const val FINE_Y = 700f
        const val COARSE_Y = 900f

        /** Each step moves 16 source pixels: 15 output pixels, well apart after H.264. */
        fun squareX(step: Int): Float = SQUARE_X0 + step * SQUARE_STEP

        /** Set to keep the clip on disk for host inspection. */
        val KEEP_CLIP: String? = platform.posix.getenv("MOCHI_KEEP_CLIP")?.let { "1" }
    }
}

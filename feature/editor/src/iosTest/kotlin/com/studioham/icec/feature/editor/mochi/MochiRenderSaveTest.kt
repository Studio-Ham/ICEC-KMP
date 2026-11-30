package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.media.SaveResolutionCap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The saved photo: a real engine snapshot through [renderMochiOffscreen] (Skia `drawVertices`, `SamplingMode.LINEAR`).
 * AC-12 (moved and fixed pixels, JPEG 95), AC-14 (transparent PNG on `#FFFFFF`), AC-15 (pre-downscaled save).
 */
class MochiRenderSaveTest {
    private val white = Color.White.toArgb()

    @Test
    fun theDeformedAreaMovesAndTheRestSavesUnchanged() {
        val source = gradient(WIDTH, HEIGHT)
        val original = source.argb()
        val snapshot = deform()

        val saved = renderMochiOffscreen(source, snapshot).argb()

        val fixed = snapshot.fixedPixels(WIDTH, HEIGHT)
        assertTrue(fixed.count { it } in WIDTH * HEIGHT / 2 until WIDTH * HEIGHT, "One pin moves part of the photo")
        assertTrue(saved.indices.count { !fixed[it] && saved[it] != original[it] } > 100, "Deformed pixels must move")
        for (i in saved.indices) if (fixed[i]) assertEquals(original[i], saved[i], "Fixed pixel ${i % WIDTH},${i / WIDTH}")
        assertContentEquals(original, source.argb(), "The source stays unchanged")
    }

    @Test
    fun theMaskFixedAreaSavesUnchangedAndWithinJpeg95Error() {
        val source = gradient(WIDTH, HEIGHT)
        val original = source.argb()
        val masked = deform(faces = listOf(FaceBounds(0.25f, 0.3f, 0.45f, 0.7f)))
        val free = deform()
        // The pin reaches past the painted area; the mask must hold those vertices still (D4).
        assertTrue(masked.displacementUv.indices.any { free.displacementUv[it] != 0f && masked.displacementUv[it] == 0f })

        val image = renderMochiOffscreen(source, masked)
        val saved = image.argb()
        val jpeg = image.jpeg95().argb()
        // JPEG 95 alone moves this gradient by up to 3/255, so the reference is the untouched photo saved the same way.
        val originalJpeg = source.jpeg95().argb()

        val fixed = masked.fixedPixels(WIDTH, HEIGHT)
        assertTrue(saved.indices.count { !fixed[it] && saved[it] != original[it] } > 100, "Painted pixels must move")
        for (i in saved.indices) {
            if (!fixed[i]) continue
            assertEquals(original[i], saved[i], "Fixed pixel ${i % WIDTH},${i / WIDTH}")
            assertRgbNear(originalJpeg[i], jpeg[i], tolerance = 2, "JPEG fixed pixel ${i % WIDTH},${i / WIDTH}")
        }
    }

    @Test
    fun everyPixelTheMaskFixesSavesUnchanged() {
        // AC-12: a cell triangle across the mask edge moves its weight-0 pixels too; the save must keep them.
        // A busy texture, so a shift under a pixel changes the color.
        val source = image(WIDTH, HEIGHT) { x, y -> Color(x * 37 % 256, y * 53 % 256, x * y % 256) }
        val original = source.argb()
        val physics = MochiPhysicsEngine(WIDTH, HEIGHT)
        physics.restore(listOf(PinnedDeformPoint(0.35f, 0.5f, rawDeltaX = 0.08f, rawDeltaY = 0.04f)))
        val deformer = MochiMeshDeformer(physics)
        val mask =
            MochiMaskBuffer(WIDTH, HEIGHT, deformer.mesh).apply {
                assertTrue(fillFaces(listOf(FaceBounds(0.25f, 0.3f, 0.45f, 0.7f))))
                assertTrue(flush())
            }
        deformer.update(mask)
        val snapshot = deformer.snapshot()

        val saved = renderMochiOffscreen(source, snapshot).argb()

        val fixed = BooleanArray(WIDTH * HEIGHT) { mask.weightAt((it % WIDTH + 0.5f) / WIDTH, (it / WIDTH + 0.5f) / HEIGHT) == 0f }
        val stillCells = snapshot.fixedPixels(WIDTH, HEIGHT)
        assertTrue(fixed.indices.count { fixed[it] && !stillCells[it] } > 0, "Some weight-0 pixels sit in moving cells")
        assertTrue(saved.indices.count { !fixed[it] && saved[it] != original[it] } > 100, "Painted pixels must move")
        val changed = saved.indices.filter { fixed[it] && saved[it] != original[it] }
        assertEquals(emptyList(), changed.map { "${it % WIDTH},${it / WIDTH}" }, "Weight-0 pixels changed")
    }

    @Test
    fun transparentPixelsSaveWhite() {
        // Transparent left half, a 50% blue band, then opaque gradient; the pin sits in the opaque part.
        val source =
            image(WIDTH, HEIGHT) { x, y ->
                when {
                    x < 120 -> Color.Transparent
                    x < 150 -> Color(0, 0, 255, 128)
                    else -> Color(x, y, 128)
                }
            }
        val snapshot = deform(pinU = 0.8f)
        val unpremultiplied = source.argb()

        val image = renderMochiOffscreen(source, snapshot)
        val saved = image.argb()
        val jpeg = image.jpeg95().argb()

        val fixed = snapshot.fixedPixels(WIDTH, HEIGHT)
        for (i in saved.indices) {
            val x = i % WIDTH
            if (!fixed[i] || x >= 150) continue
            if (x < 120) {
                assertEquals(white, saved[i], "Transparent pixel $x,${i / WIDTH}")
                // 16px from the band: no JPEG block or chroma sample there holds a non-white pixel.
                if (x < 104) assertRgbNear(white, jpeg[i], tolerance = 2, "JPEG transparent pixel $x,${i / WIDTH}")
            } else {
                assertRgbNear(overWhite(unpremultiplied[i]), saved[i], tolerance = 2, "Translucent pixel $x,${i / WIDTH}")
            }
        }
    }

    @Test
    fun aPreDownscaledSourceSavesAtTheCappedResolution() {
        // 240 x 160 = 38,400 px over a 9,600 px cap: half each side.
        val resolution = SaveResolutionPolicy.resolve(IntSize(WIDTH, HEIGHT), SaveResolutionCap(maxPixels = 9_600L))
        assertEquals(SaveResolutionPolicy.Resolution(saveMaxSidePx = 120, willDownscale = true), resolution)
        // PhotoLibrary.decode(id, 120) returns the photo with its long side at 120.
        val source = ImageBitmap(120, 80)
        Canvas(source).drawImageRect(gradient(WIDTH, HEIGHT), dstSize = IntSize(120, 80), paint = Paint())
        val original = source.argb()
        val snapshot = deform()

        val result = renderMochiOffscreen(source, snapshot)

        assertEquals(IntSize(120, 80), IntSize(result.width, result.height))
        val saved = result.argb()
        val fixed = snapshot.fixedPixels(120, 80)
        assertTrue(saved.indices.count { !fixed[it] && saved[it] != original[it] } > 25, "Deformed pixels must move")
        for (i in saved.indices) if (fixed[i]) assertEquals(original[i], saved[i], "Fixed pixel ${i % 120},${i / 120}")
    }

    /** One settled pin at ([pinU], 0.5) through the real engine and mesh, optionally limited to a mask of [faces]. */
    private fun deform(
        pinU: Float = 0.35f,
        faces: List<FaceBounds> = emptyList(),
    ): MochiSaveSnapshot {
        val physics = MochiPhysicsEngine(WIDTH, HEIGHT)
        physics.restore(listOf(PinnedDeformPoint(pinU, 0.5f, rawDeltaX = 0.08f, rawDeltaY = 0.04f)))
        val deformer = MochiMeshDeformer(physics)
        val mask =
            faces.takeIf { it.isNotEmpty() }?.let {
                MochiMaskBuffer(WIDTH, HEIGHT, deformer.mesh).apply {
                    assertTrue(fillFaces(it))
                    assertTrue(flush())
                }
            }
        deformer.update(mask)
        return deformer.snapshot()
    }

    /** Pixels whose mesh cell keeps all 4 vertices on their texels; drawn as the identity, they save unchanged. */
    private fun MochiSaveSnapshot.fixedPixels(
        width: Int,
        height: Int,
    ): BooleanArray {
        val stride = mesh.cols + 1

        fun still(k: Int) = displacementUv[2 * k] == 0f && displacementUv[2 * k + 1] == 0f
        return BooleanArray(width * height) { i ->
            val c = ((i % width + 0.5f) * mesh.cols / width).toInt()
            val r = ((i / width + 0.5f) * mesh.rows / height).toInt()
            val k = r * stride + c
            still(k) && still(k + 1) && still(k + stride) && still(k + stride + 1)
        }
    }

    private fun gradient(
        width: Int,
        height: Int,
    ) = image(width, height) { x, y -> Color(x, y * 3 / 2, 128) }

    private fun image(
        width: Int,
        height: Int,
        color: (x: Int, y: Int) -> Color,
    ): ImageBitmap {
        val image = ImageBitmap(width, height)
        val canvas = Canvas(image)
        // Src writes transparent pixels too, whatever the new bitmap held.
        val paint = Paint().apply { blendMode = BlendMode.Src }
        for (y in 0 until height) {
            for (x in 0 until width) {
                paint.color = color(x, y)
                canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
            }
        }
        return image
    }

    /** The `IosPhotoLibrary.save` encoding (Skia JPEG, quality 95), decoded back. */
    private fun ImageBitmap.jpeg95(): ImageBitmap {
        val data = assertNotNull(Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.JPEG, 95))
        return Image.makeFromEncoded(data.bytes).toComposeImageBitmap()
    }

    private fun ImageBitmap.argb() = IntArray(width * height).also { readPixels(it) }

    /** Unpremultiplied [argb] over `#FFFFFF`. */
    private fun overWhite(argb: Int): Int {
        val alpha = (argb ushr 24) / 255f
        val channels = intArrayOf(16, 8, 0).map { ((argb shr it and 0xFF) * alpha + 255 * (1 - alpha)).roundToInt() }
        return (0xFF shl 24) or (channels[0] shl 16) or (channels[1] shl 8) or channels[2]
    }

    private fun assertRgbNear(
        expected: Int,
        actual: Int,
        tolerance: Int,
        message: String,
    ) {
        for (shift in intArrayOf(16, 8, 0)) {
            val e = expected shr shift and 0xFF
            val a = actual shr shift and 0xFF
            assertTrue(abs(e - a) <= tolerance, "$message: channel>>$shift expected $e, got $a")
        }
    }

    private companion object {
        const val WIDTH = 240
        const val HEIGHT = 160
    }
}

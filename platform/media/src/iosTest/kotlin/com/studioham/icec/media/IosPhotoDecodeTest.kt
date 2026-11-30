package com.studioham.icec.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.unit.IntSize
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AC-14 · D12: decode() keeps PNG alpha (PREMUL) and marks an image without alpha OPAQUE, both as RGBA_8888. */
@OptIn(ExperimentalForeignApi::class)
class IosPhotoDecodeTest {
    /** A [width] x [height] sRGB image of 8-bit [rgba] values, row by row, stored with [alpha] and shown with [orientation]. */
    private fun image(
        width: Int,
        height: Int,
        alpha: CGImageAlphaInfo,
        orientation: UIImageOrientation,
        vararg rgba: Int,
    ): UIImage {
        val colorSpace = assertNotNull(CGColorSpaceCreateWithName(kCGColorSpaceSRGB))
        val context = CGBitmapContextCreate(null, width.toULong(), height.toULong(), 8u, (width * 4).toULong(), colorSpace, alpha.value)
        CGColorSpaceRelease(colorSpace)
        assertNotNull(context)
        val data = assertNotNull(CGBitmapContextGetData(context)).reinterpret<UByteVar>()
        rgba.forEachIndexed { index, value -> data[index] = value.toUByte() }
        val cgImage = CGBitmapContextCreateImage(context)
        CGContextRelease(context)
        assertNotNull(cgImage)
        return try {
            UIImage.imageWithCGImage(cgImage, scale = 1.0, orientation = orientation)
        } finally {
            CGImageRelease(cgImage)
        }
    }

    /** The stored bytes: RGBA, premultiplied by alpha. */
    private fun ImageBitmap.rgba(): List<Int> = assertNotNull(asSkiaBitmap().readPixels()).map { it.toInt() and 0xFF }

    private fun assertClose(
        expected: List<Int>,
        actual: List<Int>,
    ) {
        assertEquals(expected.size, actual.size)
        assertTrue(expected.zip(actual).all { (e, a) -> abs(e - a) <= 2 }, "expected $expected but was $actual")
    }

    private fun ImageBitmap.alphaType() = asSkiaBitmap().imageInfo.colorAlphaType

    @Test
    fun keepsPartialAlphaAsPremultipliedRgba() {
        // Opaque red, half-transparent blue (premultiplied), clear, opaque green.
        val pixels = intArrayOf(255, 0, 0, 255, 0, 0, 128, 128, 0, 0, 0, 0, 0, 255, 0, 255)
        val source = image(2, 2, CGImageAlphaInfo.kCGImageAlphaPremultipliedLast, UIImageOrientation.UIImageOrientationUp, *pixels)

        val result = assertNotNull(source.toAlphaPreservingImageBitmap())

        assertEquals(2, result.width)
        assertEquals(2, result.height)
        assertEquals(ColorType.RGBA_8888, result.asSkiaBitmap().imageInfo.colorType)
        assertEquals(ColorAlphaType.PREMUL, result.alphaType())
        assertTrue(result.hasAlpha)
        assertEquals(pixels.toList(), result.rgba())
    }

    @Test
    fun turnsAnOpaqueImageUprightAndStillMarksItOpaque() {
        // Stored 2 x 1 (red, green) and shown turned a quarter clockwise: upright it is 1 x 2 with red on top. The upright
        // copy has an alpha channel, so this fails if alpha is judged after turning.
        val source =
            image(
                2,
                1,
                CGImageAlphaInfo.kCGImageAlphaNoneSkipLast,
                UIImageOrientation.UIImageOrientationRight,
                255,
                0,
                0,
                255,
                0,
                255,
                0,
                255,
            )

        val result = assertNotNull(source.toAlphaPreservingImageBitmap())

        assertEquals(1, result.width)
        assertEquals(2, result.height)
        assertEquals(ColorType.RGBA_8888, result.asSkiaBitmap().imageInfo.colorType)
        assertEquals(ColorAlphaType.OPAQUE, result.alphaType())
        assertFalse(result.hasAlpha)
        assertClose(listOf(255, 0, 0, 255, 0, 255, 0, 255), result.rgba())
    }

    @Test
    fun keepsAlphaThroughTheUprightCopy() {
        val source =
            image(
                2,
                1,
                CGImageAlphaInfo.kCGImageAlphaPremultipliedLast,
                UIImageOrientation.UIImageOrientationRight,
                255,
                0,
                0,
                255,
                0,
                0,
                0,
                0,
            )

        val result = assertNotNull(source.toAlphaPreservingImageBitmap())

        assertEquals(1, result.width)
        assertEquals(2, result.height)
        assertEquals(ColorAlphaType.PREMUL, result.alphaType())
        assertClose(listOf(255, 0, 0, 255, 0, 0, 0, 0), result.rgba())
    }

    @Test
    fun returnsNullWithoutACgImage() {
        assertNull(UIImage().toAlphaPreservingImageBitmap())
    }

    @Test
    fun requestsTheFullSizeOnlyWhenTheCapDoesNotShrinkThePhoto() {
        assertTrue(requestsFullSize(Int.MAX_VALUE, null)) // decode(id, Int.MAX_VALUE)
        assertTrue(requestsFullSize(4096, IntSize(4032, 3024)))
        assertTrue(requestsFullSize(4032, IntSize(3024, 4032)))
        assertFalse(requestsFullSize(2048, IntSize(4032, 3024)))
        assertFalse(requestsFullSize(4096, null)) // dimensions == null: the cap still holds
    }
}

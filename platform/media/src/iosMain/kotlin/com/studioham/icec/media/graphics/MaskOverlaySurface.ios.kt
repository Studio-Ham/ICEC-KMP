package com.studioham.icec.media.graphics

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

/**
 * One reused Skia Bitmap and ByteArray (docs/specs/mochi-elastic.md 5절). Skia `installPixels` cannot upload a part, so an update writes the
 * dirty rect into the ByteArray as premultiplied `[B, G, R, A]`, then installs the whole ByteArray again.
 */
actual class MaskOverlaySurface actual constructor(
    private val width: Int,
    height: Int,
) {
    private val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
    private val pixels = ByteArray(width * height * 4)
    private val bitmap = Bitmap()

    init {
        install()
    }

    actual val image: ImageBitmap = bitmap.asComposeImageBitmap()

    actual fun update(
        mask: ByteArray,
        color: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        if (left >= right || top >= bottom) return
        val argb = color.toArgb()
        val red = argb shr 16 and 0xFF
        val green = argb shr 8 and 0xFF
        val blue = argb and 0xFF
        val colorAlpha = argb ushr 24
        for (y in top until bottom) {
            for (i in y * width + left until y * width + right) {
                val alpha = (colorAlpha * (mask[i].toInt() and 0xFF) + 127) / 255
                val o = i * 4
                pixels[o] = ((blue * alpha + 127) / 255).toByte()
                pixels[o + 1] = ((green * alpha + 127) / 255).toByte()
                pixels[o + 2] = ((red * alpha + 127) / 255).toByte()
                pixels[o + 3] = alpha.toByte()
            }
        }
        install()
    }

    private fun install() {
        check(bitmap.installPixels(info, pixels, width * 4)) { "MaskOverlaySurface installPixels failed" }
    }
}

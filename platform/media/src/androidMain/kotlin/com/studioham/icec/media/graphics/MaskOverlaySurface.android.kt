package com.studioham.icec.media.graphics

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb

/** One reused `ARGB_8888` Bitmap and IntArray; an update writes the dirty rect with `setPixels` (docs/specs/mochi-elastic.md 5절). */
actual class MaskOverlaySurface actual constructor(
    private val width: Int,
    height: Int,
) {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(width * height)

    actual val image: ImageBitmap = bitmap.asImageBitmap()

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
        val rgb = argb and 0xFFFFFF
        val colorAlpha = argb ushr 24
        for (y in top until bottom) {
            for (i in y * width + left until y * width + right) {
                // setPixels takes unpremultiplied colors; the Bitmap premultiplies them.
                pixels[i] = ((colorAlpha * (mask[i].toInt() and 0xFF) + 127) / 255 shl 24) or rgb
            }
        }
        bitmap.setPixels(pixels, top * width + left, width, left, top, right - left, bottom - top)
    }
}

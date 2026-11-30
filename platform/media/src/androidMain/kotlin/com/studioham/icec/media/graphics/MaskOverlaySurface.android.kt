package com.studioham.icec.media.graphics

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/** P5-T1 contract stub. P5-T4 replaces it: one reused `ARGB_8888` Bitmap and IntArray, dirty-rect `setPixels`. */
actual class MaskOverlaySurface actual constructor(
    width: Int,
    height: Int,
) {
    init {
        throw NotImplementedError("MaskOverlaySurface(${width}x$height): P5-T4 implements it (spec 4절)")
    }

    actual val image: ImageBitmap get() = throw NotImplementedError("MaskOverlaySurface: P5-T4")

    actual fun update(
        mask: ByteArray,
        color: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Unit = throw NotImplementedError("MaskOverlaySurface: P5-T4")
}

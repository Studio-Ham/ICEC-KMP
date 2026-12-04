package com.studioham.icec.media.graphics

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * A reused `width × height` mask overlay (docs/specs/mochi-elastic.md 5절): one image and one pixel buffer, allocated once.
 * An update allocates nothing.
 */
expect class MaskOverlaySurface(
    width: Int,
    height: Int,
) {
    /** The overlay to draw after [update]. */
    val image: ImageBitmap

    /**
     * Rewrites the pixels in the dirty rect `[left, right) × [top, bottom)` from [mask].
     * [mask] is row-major `width * height` unsigned bytes. A pixel gets [color] with alpha
     * `color.alpha * mask / 255`.
     */
    fun update(
        mask: ByteArray,
        color: Color,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    )
}

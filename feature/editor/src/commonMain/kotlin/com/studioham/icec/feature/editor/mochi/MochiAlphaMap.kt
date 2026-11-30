package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.graphics.ImageBitmap

// Transparent PNG support: docs/specs/mochi-deformation.md 6절-6, AC-14.

/** 13/255 (~0.05): the least alpha that counts as something to deform. */
private const val MIN_OPAQUE_ALPHA = 13

/** The preview alpha at [MAP_MAX_SIDE] and its transparency flags. */
internal class MochiAlphaMap(
    val width: Int,
    val height: Int,
    /** Row-major unsigned alpha. */
    val alpha: ByteArray,
    /** Some pixel has alpha < 255: show the checkerboard, save on white. */
    val hasTransparency: Boolean,
    /** No pixel reaches alpha 13: nothing to grab or save. */
    val isFullyTransparent: Boolean,
) {
    /** The alpha at photo point (u, v), 0..1. A grab needs [MIN_WEIGHT]. */
    fun alphaAt(
        u: Float,
        v: Float,
    ) = alpha.sample(width, height, u, v)
}

/** Scans this preview one row at a time; null when it has no alpha channel. Run it on `Dispatchers.Default`. */
internal fun ImageBitmap.scanAlpha(): MochiAlphaMap? =
    if (hasAlpha) scanAlpha(width, height) { y, row -> readPixels(row, startY = y, height = 1) } else null

/** The scan behind [ImageBitmap.scanAlpha]: [readRow] fills `row` with the ARGB pixels of row `y`. */
internal fun scanAlpha(
    width: Int,
    height: Int,
    readRow: (y: Int, row: IntArray) -> Unit,
): MochiAlphaMap {
    val size = mapSize(width, height)
    val map = ByteArray(size.width * size.height)
    val row = IntArray(width)
    var transparent = false
    var opaque = false
    var mapRow = 0
    for (y in 0 until height) {
        readRow(y, row)
        for (pixel in row) {
            val a = pixel ushr 24
            if (a < 255) transparent = true
            if (a >= MIN_OPAQUE_ALPHA) opaque = true
        }
        // Nearest sampling: each map pixel takes the source pixel under its center.
        while (mapRow < size.height && ((mapRow + 0.5f) * height / size.height).toInt() == y) {
            for (mx in 0 until size.width) {
                map[mapRow * size.width + mx] = (row[((mx + 0.5f) * width / size.width).toInt()] ushr 24).toByte()
            }
            mapRow++
        }
    }
    return MochiAlphaMap(size.width, size.height, map, hasTransparency = transparent, isFullyTransparent = !opaque)
}

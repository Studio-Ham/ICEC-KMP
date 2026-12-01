package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap

// Transparent PNG support: docs/specs/mochi-elastic.md 4.2절 (공통 좌표 판정), 4.7절, AC-12.

/** 13/255 (~0.05): the least alpha that grabs or paints. */
internal const val MIN_ALPHA = 13

/**
 * One bit per preview pixel, set where alpha >= [MIN_ALPHA], and the transparency flags of a [width] x [height] preview.
 * The grab predicate reads these real pixels; a downscaled map would miss thin opaque areas.
 */
internal class MochiAlphaMap(
    val width: Int,
    val height: Int,
    /** Row-major bits, 64 pixels per Long. */
    private val bits: LongArray,
    /** Some pixel has alpha < 255: draw the checkerboard. */
    val hasTransparency: Boolean,
    /** No pixel reaches alpha 13: nothing to paint or pull. */
    val isFullyTransparent: Boolean,
    /** `중앙 영역 칠하기`: the photo center when its pixel passes, else the nearest passing pixel center; null if none. */
    val paintCenter: Offset?,
) {
    fun isOpaque(
        x: Int,
        y: Int,
    ): Boolean {
        val i = y * width + x
        return bits[i ushr 6] and (1L shl (i and 63)) != 0L
    }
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
    val bits = LongArray((width * height + 63) / 64)
    val row = IntArray(width)
    // Distances in short-side units, like the accessibility pull (spec 4.7절).
    val short = minOf(width, height).toFloat()
    var transparent = false
    var opaque = false
    var nearest: Offset? = null
    var nearestDistance = Float.MAX_VALUE
    for (y in 0 until height) {
        readRow(y, row)
        val dy = (y + 0.5f - height * 0.5f) / short
        for (x in 0 until width) {
            val a = row[x] ushr 24
            if (a < 255) transparent = true
            if (a < MIN_ALPHA) continue
            opaque = true
            val i = y * width + x
            bits[i ushr 6] = bits[i ushr 6] or (1L shl (i and 63))
            val dx = (x + 0.5f - width * 0.5f) / short
            val distance = dx * dx + dy * dy
            if (distance < nearestDistance) {
                nearestDistance = distance
                nearest = Offset((x + 0.5f) / width, (y + 0.5f) / height)
            }
        }
    }
    val center = (height / 2) * width + width / 2
    val centerPasses = bits[center ushr 6] and (1L shl (center and 63)) != 0L
    return MochiAlphaMap(width, height, bits, transparent, !opaque, if (centerPasses) Offset(0.5f, 0.5f) else nearest)
}
